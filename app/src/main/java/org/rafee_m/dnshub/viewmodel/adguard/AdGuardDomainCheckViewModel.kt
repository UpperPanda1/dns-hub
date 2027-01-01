package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.net.SocketTimeoutException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.data.adguard.account.month
import org.rafee_m.dnshub.data.adguard.account.requestUsage
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.deviceDetail
import org.rafee_m.dnshub.data.adguard.device.devicesOf
import org.rafee_m.dnshub.data.adguard.home.isAccountProtected
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklist
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerSettingsSnapshot
import org.rafee_m.dnshub.data.adguard.settings.AdGuardWebService
import org.rafee_m.dnshub.data.adguard.settings.accessState
import org.rafee_m.dnshub.data.adguard.settings.blocklistCatalog
import org.rafee_m.dnshub.data.adguard.settings.checkDomain
import org.rafee_m.dnshub.data.adguard.settings.serverSettings
import org.rafee_m.dnshub.data.adguard.settings.webServiceCatalog
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.data.provider.ProviderSelectionRepositories
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardDomainCheck
import org.rafee_m.dnshub.domain.adguard.AdGuardDomainVerdict
import org.rafee_m.dnshub.domain.adguard.AdGuardLogSource
import org.rafee_m.dnshub.domain.adguard.AdGuardMonth
import org.rafee_m.dnshub.domain.adguard.AdGuardPhoneDeviceUse
import org.rafee_m.dnshub.domain.adguard.AdGuardProblem
import org.rafee_m.dnshub.domain.adguard.AdGuardProtectionState
import org.rafee_m.dnshub.domain.adguard.adGuardAccessVerdict
import org.rafee_m.dnshub.domain.adguard.adGuardDomainVerdict
import org.rafee_m.dnshub.domain.adguard.adGuardPhoneDeviceUse
import org.rafee_m.dnshub.domain.adguard.adGuardProblem
import org.rafee_m.dnshub.domain.adguard.checkableDomain
import org.rafee_m.dnshub.domain.adguard.inMonth
import org.rafee_m.dnshub.domain.adguard.monthAfterRead
import org.rafee_m.dnshub.domain.adguard.needsSettings

/** The AdGuard calls behind "Check a domain", all reads (production: `ApiClient.adGuardApiFor` and `adGuardWebApiFor`). */
interface AdGuardDomainCheckCalls {
    suspend fun devices(account: AccountId, serverId: String): ApiResult<List<AdGuardDevice>>

    /** The website's own call; only for a sign-in with e-mail and password. */
    suspend fun check(account: AccountId, deviceId: String, domain: String): ApiResult<AdGuardDomainCheck>

    /** The month's requests; read once for a visit, not for each check. */
    suspend fun requestUsage(account: AccountId): ApiResult<AdGuardUsage?>

    // Only when the answer needs them.
    suspend fun settings(account: AccountId, serverId: String): ApiResult<AdGuardServerSettingsSnapshot>
    suspend fun device(account: AccountId, deviceId: String): ApiResult<AdGuardDevice>
    suspend fun accountProtected(account: AccountId): ApiResult<Boolean?>
    suspend fun blocklists(account: AccountId): ApiResult<List<AdGuardBlocklist>>
    suspend fun services(account: AccountId): ApiResult<List<AdGuardWebService>>
}

/** Why there is no answer. */
enum class AdGuardDomainCheckError { Offline, DeviceGone, Unknown }

/** What was found for exactly this name and device. */
data class AdGuardDomainAnswer(val domain: String, val deviceId: String, val verdict: AdGuardDomainVerdict) {
    /** Which site somebody looked up is personal data: never in a log line or crash report. */
    override fun toString(): String = "AdGuardDomainAnswer($verdict)"
}

/**
 * @param devices the server's devices; `null` until they were read (never shown as "no devices").
 * @param chosen the device the user picked; `null` = none picked yet.
 * @param typed the text in the field, as typed.
 * @param invalid the text isn't a domain name; set by "Check", cleared by the next change.
 * @param names of blocklists and services, once an answer needed one.
 */
data class AdGuardDomainCheckUiState(
    val account: Account? = null,
    val devices: List<AdGuardDevice>? = null,
    val chosen: String? = null,
    val phone: AdGuardPhoneSetting = AdGuardPhoneSetting(providerIsAdGuardAccount = false, savedHost = null),
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: AdGuardLoadError? = null,
    val typed: String = "",
    val invalid: Boolean = false,
    val checking: Boolean = false,
    val answer: AdGuardDomainAnswer? = null,
    val month: AdGuardMonth? = null,
    val failure: AdGuardDomainCheckError? = null,
    val names: AdGuardLogNames = AdGuardLogNames(),
) {
    /** The id of the device this phone uses, when it is one of this server's. */
    val thisPhone: String?
        get() = devices?.firstOrNull {
            adGuardPhoneDeviceUse(it.privateDnsHost?.ascii, phone.providerIsAdGuardAccount, phone.savedHost, emptyList()) ==
                AdGuardPhoneDeviceUse.ThisDevice
        }?.id

    /** The device that is asked about: the one picked, else this phone's (what most people want to know), else the first. */
    val device: AdGuardDevice?
        get() = devices?.let { all -> all.firstOrNull { it.id == chosen } ?: all.firstOrNull { it.id == thisPhone } ?: all.firstOrNull() }

    /** [answer] as it holds in this month. Worked out here, so that it doesn't matter which of the two arrives first. */
    val shownAnswer: AdGuardDomainAnswer? get() = answer?.let { it.copy(verdict = it.verdict.inMonth(month)) }

    val canCheck: Boolean get() = device != null && typed.isNotBlank() && !checking

    override fun toString(): String =
        "AdGuardDomainCheckUiState(${devices?.size}, loading=$loading, error=$error, checking=$checking, answer=$answer, failure=$failure)"
}

/**
 * User rules → Check a domain (plan 2026-12-27-adguard-check-domain, Task 3). It only reads, and only after a tap on "Check"; opening the
 * page reads the server's devices and the month's requests, nothing else.
 *
 * An answer belongs to one name, device, server and account. The check runs in one [Job]; whatever changes one of the four cancels it and
 * takes the old answer away, so no answer can ever stand beside another name
 * (https://kotlinlang.org/docs/cancellation-and-timeouts.html).
 *
 * @param phoneSetting the phone's Private DNS setting, as it changes.
 */
class AdGuardDomainCheckViewModel(
    private val accounts: AccountRepository,
    private val calls: AdGuardDomainCheckCalls,
    phoneSetting: Flow<AdGuardPhoneSetting>,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val _state = MutableStateFlow(AdGuardDomainCheckUiState())
    val state: StateFlow<AdGuardDomainCheckUiState> = _state.asStateFlow()

    /** The account and server the page is about. */
    private var key: Pair<AccountId, String>? = null
    private var devicesJob: Job? = null
    private var checkJob: Job? = null
    private var monthJob: Job? = null

    /** How the user left the page; what is dropped for it goes with the next visit, so that nothing vanishes while the page slides away. */
    private var left: Left? = null

    private enum class Left {
        /** To the place where the answer is set: when they come back it may not be true any more. */
        ToChange,

        /** With Back: the next visit starts empty, and nobody finds which site was looked up. */
        Done,
    }

    init {
        viewModelScope.launch { phoneSetting.collect { phone -> _state.update { it.copy(phone = phone) } } }
        // The page is also left without Back, when the sign-in ends: nothing of it may be there for the next one.
        viewModelScope.launch {
            accounts.active.collect {
                if (key != null && keyOf(activeAccount()) != key) {
                    reset()
                    key = null
                }
            }
        }
    }

    /** Called when the page appears, also after turning the phone and on the way back from another page. */
    fun open() {
        val account = activeAccount()
        val now = keyOf(account)
        if (now != key) {
            reset()
            key = now
        }
        _state.update { it.copy(account = account) }
        when (left) {
            Left.ToChange -> dropAnswer()
            Left.Done -> {
                dropAnswer()
                _state.update { it.copy(typed = "", invalid = false, chosen = null) }
            }
            null -> Unit
        }
        left = null
        if (now == null) return
        val known = _state.value.devices != null
        // A device may have been renamed or removed on its page. That is read quietly; the kept list stays on screen.
        if (!known) _state.update { it.copy(loading = true, error = null) }
        loadDevices(now, quiet = known)
        readMonth(now)
    }

    /** Pull-to-refresh: the devices. A check is repeated with its button. */
    fun refresh() {
        val now = key ?: return
        if (_state.value.loading || _state.value.refreshing) return
        _state.update { it.copy(refreshing = true, error = null) }
        loadDevices(now, quiet = false)
        readMonth(now)
    }

    fun choose(deviceId: String) {
        if (deviceId == _state.value.device?.id) return
        dropAnswer()
        _state.update { it.copy(chosen = deviceId) }
    }

    fun type(text: String) {
        if (text == _state.value.typed) return
        dropAnswer()
        _state.update { it.copy(typed = text, invalid = false) }
    }

    /** "Check". */
    fun check() {
        val shown = _state.value
        val now = key ?: return
        val device = shown.device ?: return
        if (!shown.canCheck || shown.account?.hasAdGuardWebApi != true) return
        val domain = checkableDomain(shown.typed)
        if (domain == null) {
            dropAnswer()
            _state.update { it.copy(invalid = true) }
            return
        }
        dropAnswer()
        // Pinned, so that a list read again meanwhile can't change which device the answer is for.
        _state.update { it.copy(checking = true, chosen = device.id) }
        checkJob = viewModelScope.launch {
            val (account, serverId) = now
            val (result, verdict) = find(now, device.id, domain)
            if (keyOf(activeAccount()) != now) {
                _state.update { it.copy(checking = false) }
                return@launch
            }
            _state.update {
                it.copy(
                    checking = false,
                    answer = verdict?.let { found -> AdGuardDomainAnswer(domain, device.id, found) },
                    failure = if (verdict == null) result?.checkError() ?: AdGuardDomainCheckError.Unknown else null,
                )
            }
            if (verdict == null && result?.adGuardProblem() == AdGuardProblem.NotFound) loadDevices(account to serverId, quiet = true)
            if (verdict is AdGuardDomainVerdict.Answer) readName(account, verdict.check)
        }
    }

    /** The user follows the row below the answer. */
    fun leaveToChange() {
        left = Left.ToChange
    }

    /** The user leaves the page with Back. */
    fun leave() {
        checkJob?.cancel()
        left = Left.Done
    }

    /**
     * AdGuard's answer and what it means. It usually comes within a second. When it doesn't, Access settings may be the reason: AdGuard's
     * check then runs into them itself and gives up only after 30 seconds [live 2026-12-27]. So after [SLOW_MILLIS] the app looks there, while
     * it goes on waiting. The answer is `null` when the settings gave the verdict.
     */
    private suspend fun find(
        now: Pair<AccountId, String>,
        deviceId: String,
        domain: String,
    ): Pair<ApiResult<AdGuardDomainCheck>?, AdGuardDomainVerdict?> = coroutineScope {
        val check = async { calls.check(now.first, deviceId, domain) }
        // Ends only the waiting, not the request.
        val quick = withTimeoutOrNull(SLOW_MILLIS) { check.await() }
        if (quick == null) {
            val settings = async { calls.settings(now.first, now.second) }
            // Whichever comes first. An answer proves that nothing was in the way, and doesn't wait for the settings.
            val refused = select {
                check.onAwait { null }
                settings.onAwait { adGuardAccessVerdict(it.valueOrNull()?.accessState(), domain) }
            }
            settings.cancel()
            if (refused != null) {
                check.cancel()
                return@coroutineScope null to refused
            }
        }
        val result = quick ?: check.await()
        result to verdict(result, now, deviceId, domain)
    }

    /**
     * Most answers stand for themselves. "Nothing blocks it" may only be true because protection is off, and an error may mean that Access
     * refuses the name: then, and only then, the settings are read, all at the same time.
     */
    private suspend fun verdict(
        result: ApiResult<AdGuardDomainCheck>,
        now: Pair<AccountId, String>,
        deviceId: String,
        domain: String,
    ): AdGuardDomainVerdict? {
        val (account, serverId) = now
        if (!needsSettings(result)) return adGuardDomainVerdict(result, domain, access = null, AdGuardProtectionState(null, null, null))
        return coroutineScope {
            val settings = async { calls.settings(account, serverId) }
            val device = async { calls.device(account, deviceId) }
            val accountOn = async { calls.accountProtected(account) }
            val server = settings.await().valueOrNull()
            adGuardDomainVerdict(
                result,
                domain,
                access = server?.accessState(),
                protection = AdGuardProtectionState(accountOn.await().valueOrNull(), server?.protectionEnabled, device.await().valueOrNull()?.protectionEnabled),
            )
        }
    }

    /** The name of the list or service that decided, read once; until it is there, or if it can't be read, the kind of reason is shown. */
    private suspend fun readName(account: AccountId, check: AdGuardDomainCheck) {
        val names = _state.value.names
        when (check.source) {
            AdGuardLogSource.Blocklist -> if (check.blocklistId != null && check.blocklistId !in names.blocklists) {
                val lists = calls.blocklists(account).valueOrNull() ?: return
                _state.update { state -> state.copy(names = state.names.copy(blocklists = lists.associate { it.id to it.name })) }
            }
            AdGuardLogSource.Service -> if (check.serviceId != null && check.serviceId !in names.services) {
                val services = calls.services(account).valueOrNull() ?: return
                _state.update { state -> state.copy(names = state.names.copy(services = services.associate { it.id to it.name })) }
            }
            else -> Unit
        }
    }

    private fun loadDevices(now: Pair<AccountId, String>, quiet: Boolean) {
        devicesJob?.cancel()
        devicesJob = viewModelScope.launch {
            val result = calls.devices(now.first, now.second)
            if (key != now) return@launch
            val devices = result.valueOrNull()
            _state.update {
                it.copy(
                    loading = false,
                    refreshing = false,
                    devices = devices ?: it.devices,
                    error = if (devices != null || quiet) null else result.settingsLoadError() ?: AdGuardLoadError.Unknown,
                )
            }
            // The device the answer is for was removed: it says nothing about the one shown now.
            val answer = _state.value.answer
            if (devices != null && answer != null && devices.none { it.id == answer.deviceId }) dropAnswer()
        }
    }

    /** On the side: neither the page nor a check waits for it. Without a sign-in that can check there is nothing to judge. */
    private fun readMonth(now: Pair<AccountId, String>) {
        if (_state.value.account?.hasAdGuardWebApi != true) return
        monthJob?.cancel()
        monthJob = viewModelScope.launch {
            val read = calls.requestUsage(now.first).valueOrNull()?.month(clock())
            _state.update { it.copy(month = monthAfterRead(read, it.month)) }
        }
    }

    private fun dropAnswer() {
        checkJob?.cancel()
        _state.update { it.copy(checking = false, answer = null, failure = null) }
    }

    /** Forget everything of the previous account or server. The phone setting stays: it isn't theirs. */
    private fun reset() {
        devicesJob?.cancel()
        checkJob?.cancel()
        monthJob?.cancel()
        _state.update { AdGuardDomainCheckUiState(phone = it.phone) }
    }

    private fun activeAccount(): Account? = accounts.active.value?.takeIf { it.service == DnsService.ADGUARD && it.signedIn }

    private fun keyOf(account: Account?): Pair<AccountId, String>? = account?.profileId?.let { account.id to it }

    private fun <T> ApiResult<T>.valueOrNull(): T? = (this as? ApiResult.Success)?.value

    private fun ApiResult<*>.checkError(): AdGuardDomainCheckError = when (adGuardProblem()) {
        // No answer in time is AdGuard's trouble; without a connection the request fails at once.
        AdGuardProblem.Offline ->
            if ((this as? ApiResult.NetworkFailure)?.cause is SocketTimeoutException) AdGuardDomainCheckError.Unknown else AdGuardDomainCheckError.Offline
        AdGuardProblem.NotFound -> AdGuardDomainCheckError.DeviceGone
        // Also a 401: for the website's calls it can mean that AdGuard changed the call, not that the sign-in ended.
        else -> AdGuardDomainCheckError.Unknown
    }

    companion object {
        /** An answer takes 0.3 to 0.6 seconds [live 2026-12-27]. */
        private const val SLOW_MILLIS = 3_000L

        const val KEY = "adguard-domain-check"

        val factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "AdGuardDomainCheckViewModel needs the Application"
                }
                AdGuardDomainCheckViewModel(
                    accounts = AccountRepositories.getInstance(application),
                    calls = object : AdGuardDomainCheckCalls {
                        override suspend fun devices(account: AccountId, serverId: String) =
                            ApiClient.adGuardApiFor(account).devicesOf(serverId)

                        override suspend fun requestUsage(account: AccountId) = ApiClient.adGuardApiFor(account).requestUsage()

                        override suspend fun check(account: AccountId, deviceId: String, domain: String) =
                            ApiClient.adGuardWebApiFor(account).checkDomain(deviceId, domain)

                        override suspend fun settings(account: AccountId, serverId: String) =
                            ApiClient.adGuardApiFor(account).serverSettings(serverId)

                        override suspend fun device(account: AccountId, deviceId: String): ApiResult<AdGuardDevice> =
                            when (val result = ApiClient.adGuardApiFor(account).deviceDetail(deviceId)) {
                                is ApiResult.Success -> ApiResult.Success(result.value.device, result.status)
                                is ApiResult.ServerFailure -> result
                                is ApiResult.NetworkFailure -> result
                                is ApiResult.SerializationFailure -> result
                            }

                        override suspend fun accountProtected(account: AccountId) =
                            ApiClient.adGuardWebApiFor(account).isAccountProtected()

                        override suspend fun blocklists(account: AccountId) = ApiClient.adGuardApiFor(account).blocklistCatalog()

                        override suspend fun services(account: AccountId) = ApiClient.adGuardApiFor(account).webServiceCatalog()
                    },
                    phoneSetting = adGuardPhoneSettings(ProviderSelectionRepositories.getInstance(application)),
                )
            }
        }
    }
}
