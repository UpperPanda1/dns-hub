package org.rafee_m.dnshub.viewmodel.adguard

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceType
import org.rafee_m.dnshub.data.adguard.device.createDevice
import org.rafee_m.dnshub.data.adguard.device.deviceLastActivity
import org.rafee_m.dnshub.data.adguard.device.deviceProtocols
import org.rafee_m.dnshub.data.adguard.device.deviceUsage
import org.rafee_m.dnshub.data.adguard.device.devicesOf
import org.rafee_m.dnshub.data.adguard.home.deviceCounts
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.data.provider.DnsProviderCatalog
import org.rafee_m.dnshub.data.provider.DnsProviderSelection
import org.rafee_m.dnshub.data.provider.ProviderSelectionRepositories
import org.rafee_m.dnshub.data.provider.ProviderSelectionRepository
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.ADGUARD_NAME_MAX_LENGTH
import org.rafee_m.dnshub.domain.adguard.AdGuardCounts
import org.rafee_m.dnshub.domain.adguard.AdGuardNameError
import org.rafee_m.dnshub.domain.adguard.AdGuardPhoneDeviceUse
import org.rafee_m.dnshub.domain.adguard.AdGuardProblem
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan
import org.rafee_m.dnshub.domain.adguard.adGuardNameError
import org.rafee_m.dnshub.domain.adguard.adGuardPhoneDeviceUse
import org.rafee_m.dnshub.domain.adguard.adGuardProblem

/** The AdGuard calls the Devices page makes, for one stored account (production: `ApiClient.adGuardApiFor`). */
interface AdGuardDeviceCalls {
    suspend fun devices(account: AccountId, serverId: String): ApiResult<List<AdGuardDevice>>
    suspend fun deviceUsage(account: AccountId): ApiResult<AdGuardUsage?>

    /** When each device of [serverId] last sent a request (last 90 days); only for the rows, never required. */
    suspend fun lastActivity(account: AccountId, serverId: String): ApiResult<Map<String, Long>>

    /** The protocol of each device's newest request; asked only for an account with `hasAdGuardWebApi`. */
    suspend fun protocols(account: AccountId, serverId: String): ApiResult<Map<String, String>>

    /** Requests and blocked of every device of the account, by device id. */
    suspend fun counts(account: AccountId, span: AdGuardStatsSpan): ApiResult<Map<String, AdGuardCounts>>
    suspend fun createDevice(
        account: AccountId,
        name: String,
        type: AdGuardDeviceType,
        serverId: String,
    ): ApiResult<AdGuardDevice>
}

/**
 * The phone's Private DNS **setting** as far as AdGuard devices are concerned (Task 2's rule reads the setting, not
 * what Android reports): is the AdGuard account provider selected, and which AdGuard hostname is saved.
 */
data class AdGuardPhoneSetting(val providerIsAdGuardAccount: Boolean, val savedHost: String?)

/**
 * The phone's [AdGuardPhoneSetting] as it changes, for the Devices list and a device's page. The AdGuard slot is what
 * `resolvedHostname` reads while the AdGuard provider is selected, so these two flows change whenever the answer can.
 * `flowOn(IO)`: the slot read is in memory, but the repository's first creation reads SharedPreferences
 * (CLAUDE.md §9).
 */
internal fun adGuardPhoneSettings(selections: ProviderSelectionRepository): Flow<AdGuardPhoneSetting> =
    combine(selections.selection, selections.resolvedHostname) { selection, _ ->
        AdGuardPhoneSetting(
            providerIsAdGuardAccount = (selection as? DnsProviderSelection.Enhanced)?.providerId ==
                DnsProviderCatalog.ADGUARD_ACCOUNT,
            savedHost = selections.enhancedHostname(DnsProviderCatalog.ADGUARD_ACCOUNT),
        )
    }.flowOn(Dispatchers.IO)

/**
 * @param lastActivityMillis when the device last sent a request (last 90 days); `null` when none or unknown.
 * @param protocol of its newest request (`DOT`, `DOH`, …); `null` when unknown.
 * @param counts its requests in the period on screen; `null` when they couldn't be read.
 */
data class AdGuardDeviceRow(
    val device: AdGuardDevice,
    val isThisPhone: Boolean,
    val lastActivityMillis: Long? = null,
    val protocol: String? = null,
    val counts: AdGuardCounts? = null,
)

/** Why "Add device" didn't add; each has its own message (screens design §4.2). */
enum class AdGuardAddDeviceError {
    LimitReached,
    NotInPlan,
    NameRefused,
    NotAllowed,
    ServerGone,
    TooManyRequests,
    Offline,
    Unknown,
}

/** The "Add device" dialog while it is open. */
data class AdGuardAddDeviceForm(
    val name: String,
    val type: AdGuardDeviceType = AdGuardDeviceType.Android,
    val nameError: AdGuardNameError? = null,
    val submitting: Boolean = false,
    val error: AdGuardAddDeviceError? = null,
)

/**
 * @param account the active AdGuard account; its `profileId` is the server whose devices are listed.
 * @param loaded a list arrived at least once for this account and server (until then "no devices" isn't known).
 * @param usage the plan's device usage ("2 of 5"), `null` when unknown.
 * @param span the period of [counts]; [outdated] while those of the newly chosen one are on their way.
 * @param added set once after "Add device" worked, for the confirmation; cleared by [AdGuardDevicesViewModel.consumeAdded].
 */
data class AdGuardDevicesUiState(
    val account: Account? = null,
    val devices: List<AdGuardDevice> = emptyList(),
    val loaded: Boolean = false,
    val usage: AdGuardUsage? = null,
    val activity: Map<String, Long> = emptyMap(),
    val protocols: Map<String, String> = emptyMap(),
    val span: AdGuardStatsSpan = AdGuardStatsSpan.Hours24,
    val counts: Map<String, AdGuardCounts>? = null,
    val outdated: Boolean = false,
    val phone: AdGuardPhoneSetting = AdGuardPhoneSetting(providerIsAdGuardAccount = false, savedHost = null),
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: AdGuardLoadError? = null,
    val addForm: AdGuardAddDeviceForm? = null,
    val added: AdGuardDevice? = null,
) {
    val serverId: String? get() = account?.profileId

    private val hosts: List<String> get() = devices.mapNotNull { it.privateDnsHost?.ascii }

    /** The list with the "This phone" mark from Task 2's rule ([adGuardPhoneDeviceUse]). */
    val rows: List<AdGuardDeviceRow>
        get() = devices.map { device ->
            AdGuardDeviceRow(
                device = device,
                isThisPhone = adGuardPhoneDeviceUse(
                    deviceHost = device.privateDnsHost?.ascii,
                    providerIsAdGuardAccount = phone.providerIsAdGuardAccount,
                    phoneHost = phone.savedHost,
                    accountDeviceHosts = hosts,
                ) == AdGuardPhoneDeviceUse.ThisDevice,
                lastActivityMillis = activity[device.id],
                // AdGuard names a protocol also for a device that never sent anything.
                protocol = protocols[device.id].takeIf { device.id in activity },
                // AdGuard has no row for a device without requests.
                counts = counts?.let { it[device.id] ?: AdGuardCounts(0, 0) },
            )
        }

    /**
     * The phone is set to an AdGuard device this server doesn't list (removed on the website, on another server, or
     * of another AdGuard login). Only said once the list is loaded; DNS Hub never changes Private DNS for it.
     */
    val phoneUsesUnknownDevice: Boolean
        get() = loaded && adGuardPhoneDeviceUse(
            deviceHost = null,
            providerIsAdGuardAccount = phone.providerIsAdGuardAccount,
            phoneHost = phone.savedHost,
            accountDeviceHosts = hosts,
        ) == AdGuardPhoneDeviceUse.UnknownDevice
}

/**
 * Settings → Devices for the AdGuard server being configured (screens design §7.11; plan 2026-12-13, Task 3).
 *
 * **Battery and speed:** nothing loads until the page opens ([open]); then the device list and the plan's device
 * usage, the devices' last activity and their numbers are asked **at the same time**; another period asks for the numbers only. Opening the page again shows the kept list at once and reads it again
 * quietly (a device's page may have changed it); pull-to-refresh asks again. No polling. The "This phone" mark follows the phone's setting without any request.
 *
 * **Add device** asks AdGuard only on the user's explicit "Add" (screens design §4.6): the name is checked first,
 * then the plan's device limit is read fresh (a full plan gets its message without a refused request), then the
 * device is created, once, however often "Add" is tapped. The list is read again afterwards (writes re-read, §4.2).
 *
 * @param phoneSetting the phone's Private DNS setting, as it changes.
 * @param suggestedName the name the form starts with (this phone's model), cut to the API's 64 characters.
 */
class AdGuardDevicesViewModel(
    private val accounts: AccountRepository,
    private val calls: AdGuardDeviceCalls,
    phoneSetting: Flow<AdGuardPhoneSetting>,
    suggestedName: String,
) : ViewModel() {

    private val _state = MutableStateFlow(AdGuardDevicesUiState())
    val state: StateFlow<AdGuardDevicesUiState> = _state.asStateFlow()

    private val suggestedName = suggestedName.trim().take(ADGUARD_NAME_MAX_LENGTH)

    /** The account and server the kept answers belong to; another pair means they are stale. */
    private var loadedFor: Pair<AccountId, String>? = null
    private var loadJob: Job? = null
    private var countsJob: Job? = null
    private var addJob: Job? = null

    init {
        viewModelScope.launch {
            phoneSetting.collect { phone -> _state.update { it.copy(phone = phone) } }
        }
    }

    /** Called when the page appears: loads only if nothing is kept for this account and server yet. */
    fun open() {
        val account = accounts.active.value?.takeIf { it.service == DnsService.ADGUARD && it.signedIn }
        val serverId = account?.profileId
        if (account == null || serverId == null) {
            reset()
            _state.update { it.copy(account = account) }
            return
        }
        val key = account.id to serverId
        if (key == loadedFor && _state.value.error == null) {
            _state.update { it.copy(account = account) }
            // Back from a device's page, which may have renamed, moved or removed a device: read the list again,
            // quietly (the kept list stays on screen; ignored while a load already runs).
            refresh()
            return
        }
        if (key != loadedFor) reset()
        loadedFor = key
        _state.update { it.copy(account = account, loading = true, error = null) }
        load(key)
    }

    /** Pull-to-refresh: asks again, keeping what is shown until the answers arrive. */
    fun refresh() {
        val key = loadedFor ?: return
        if (_state.value.loading || _state.value.refreshing) return
        _state.update { it.copy(refreshing = true, error = null) }
        load(key)
    }

    /** The period of the numbers. */
    fun setSpan(span: AdGuardStatsSpan) {
        if (span == _state.value.span) return
        _state.update { it.copy(span = span, outdated = it.counts != null) }
        val key = loadedFor ?: return
        // A read of the whole page brings the numbers too, but of the old period: it starts again.
        if (loadJob?.isActive == true) return load(key)
        countsJob?.cancel()
        countsJob = viewModelScope.launch {
            val counts = (calls.counts(key.first, span) as? ApiResult.Success)?.value
            if (loadedFor == key) _state.update { it.copy(counts = counts, outdated = false) }
        }
    }

    fun startAdding() {
        if (loadedFor == null || _state.value.addForm != null) return
        _state.update { it.copy(addForm = AdGuardAddDeviceForm(name = suggestedName)) }
    }

    fun setAddName(name: String) = updateForm { it.copy(name = name, nameError = null, error = null) }

    fun setAddType(type: AdGuardDeviceType) = updateForm { it.copy(type = type, error = null) }

    /** Closes the form; ignored while AdGuard is being asked, so the answer can't be lost. */
    fun dismissAdd() {
        if (_state.value.addForm?.submitting == true) return
        _state.update { it.copy(addForm = null) }
    }

    fun confirmAdd() {
        val key = loadedFor ?: return
        val form = _state.value.addForm ?: return
        if (form.submitting) return
        val nameError = adGuardNameError(form.name)
        if (nameError != null) {
            updateForm { it.copy(nameError = nameError) }
            return
        }
        updateForm { it.copy(submitting = true, nameError = null, error = null) }
        addJob = viewModelScope.launch {
            val (accountId, serverId) = key
            val usage = calls.deviceUsage(accountId)
            if (loadedFor != key) return@launch
            when (usage) {
                is ApiResult.Success -> {
                    val value = usage.value
                    if (value != null) _state.update { it.copy(usage = value) }
                    if (value != null && value.used >= value.limit) {
                        return@launch failAdd(AdGuardAddDeviceError.LimitReached)
                    }
                }
                is ApiResult.ServerFailure, is ApiResult.NetworkFailure, is ApiResult.SerializationFailure ->
                    return@launch failAdd(usage)
            }
            when (val created = calls.createDevice(accountId, form.name.trim(), form.type, serverId)) {
                is ApiResult.Success -> {
                    if (loadedFor != key) return@launch
                    val device = created.value
                    _state.update { state ->
                        state.copy(
                            addForm = null,
                            added = device,
                            devices = (state.devices.filterNot { it.id == device.id } + device).sortedByName(),
                            usage = state.usage?.let { it.copy(used = it.used + 1) },
                        )
                    }
                    refresh()
                }
                is ApiResult.ServerFailure, is ApiResult.NetworkFailure, is ApiResult.SerializationFailure ->
                    if (loadedFor == key) failAdd(created)
            }
        }
    }

    /** After the page showed the confirmation for [AdGuardDevicesUiState.added]. */
    fun consumeAdded() = _state.update { it.copy(added = null) }

    private fun load(key: Pair<AccountId, String>) {
        loadJob?.cancel()
        countsJob?.cancel()
        val span = _state.value.span
        loadJob = viewModelScope.launch {
            val (accountId, serverId) = key
            // Only an addition to the rows, and not always quick: the list doesn't wait for it.
            val protocols = if (_state.value.account?.hasAdGuardWebApi == true) async { calls.protocols(accountId, serverId) } else null
            val (lists, counts) = coroutineScope {
                val devices = async { calls.devices(accountId, serverId) }
                val usage = async { calls.deviceUsage(accountId) }
                val activity = async { calls.lastActivity(accountId, serverId) }
                val counts = async { calls.counts(accountId, span) }
                Triple(devices.await(), usage.await(), activity.await()) to counts.await()
            }
            val (devices, usage, activity) = lists
            if (loadedFor != key) return@launch
            _state.update { state ->
                state.copy(
                    loading = false,
                    refreshing = false,
                    devices = (devices as? ApiResult.Success)?.value ?: state.devices,
                    loaded = state.loaded || devices is ApiResult.Success,
                    // A failed usage read only hides "2 of 5"; the list is what the page is for.
                    usage = (usage as? ApiResult.Success)?.value ?: state.usage,
                    // Activity only adds a line to the rows: a failed read keeps what was known.
                    activity = (activity as? ApiResult.Success)?.value ?: state.activity,
                    // Numbers of another period must not stand under this one's name.
                    counts = (counts as? ApiResult.Success)?.value ?: state.counts.takeUnless { state.outdated },
                    outdated = false,
                    error = loadError(devices),
                )
            }
            val named = (protocols?.await() as? ApiResult.Success)?.value ?: return@launch
            if (loadedFor == key) _state.update { it.copy(protocols = named) }
        }
    }

    /** Forget everything kept for the previous account or server. The phone setting and the period stay: they aren't theirs. */
    private fun reset() {
        loadJob?.cancel()
        countsJob?.cancel()
        addJob?.cancel()
        loadedFor = null
        _state.update { AdGuardDevicesUiState(phone = it.phone, span = it.span) }
    }

    private fun updateForm(change: (AdGuardAddDeviceForm) -> AdGuardAddDeviceForm) {
        val form = _state.value.addForm ?: return
        if (form.submitting) return
        _state.update { it.copy(addForm = it.addForm?.let(change)) }
    }

    private fun failAdd(error: AdGuardAddDeviceError) =
        _state.update { it.copy(addForm = it.addForm?.copy(submitting = false, error = error)) }

    private fun failAdd(result: ApiResult<*>) {
        when (val problem = result.adGuardProblem()) {
            // The token authenticator already signed the account out after a refused credential (CLAUDE.md §11):
            // the form closes and the page offers "Sign in", as after a failed load.
            AdGuardProblem.Expired -> _state.update { it.copy(addForm = null, error = AdGuardLoadError.SignedOut) }
            null -> Unit
            else -> failAdd(problem.toAddError())
        }
    }

    private fun AdGuardProblem.toAddError(): AdGuardAddDeviceError = when (this) {
        AdGuardProblem.Offline -> AdGuardAddDeviceError.Offline
        AdGuardProblem.Expired, AdGuardProblem.Forbidden -> AdGuardAddDeviceError.NotAllowed
        AdGuardProblem.NotFound -> AdGuardAddDeviceError.ServerGone
        AdGuardProblem.PlanRequired -> AdGuardAddDeviceError.NotInPlan
        is AdGuardProblem.LimitReached -> AdGuardAddDeviceError.LimitReached
        AdGuardProblem.TooManyRequests -> AdGuardAddDeviceError.TooManyRequests
        is AdGuardProblem.Invalid ->
            if ("name" in fields) AdGuardAddDeviceError.NameRefused else AdGuardAddDeviceError.Unknown
        AdGuardProblem.Unknown -> AdGuardAddDeviceError.Unknown
    }

    private fun loadError(result: ApiResult<*>): AdGuardLoadError? = when (result) {
        is ApiResult.Success -> null
        is ApiResult.NetworkFailure -> AdGuardLoadError.Offline
        is ApiResult.ServerFailure ->
            if (result.status == 401 || result.status == 403) AdGuardLoadError.SignedOut else AdGuardLoadError.Unknown
        is ApiResult.SerializationFailure -> AdGuardLoadError.Unknown
    }

    private fun List<AdGuardDevice>.sortedByName() =
        sortedWith(compareBy<AdGuardDevice> { it.name.lowercase() }.thenBy { it.id })

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "AdGuardDevicesViewModel needs the Application"
                }
                val selections = ProviderSelectionRepositories.getInstance(application)
                AdGuardDevicesViewModel(
                    accounts = AccountRepositories.getInstance(application),
                    calls = object : AdGuardDeviceCalls {
                        override suspend fun devices(account: AccountId, serverId: String) =
                            ApiClient.adGuardApiFor(account).devicesOf(serverId)

                        override suspend fun deviceUsage(account: AccountId) =
                            ApiClient.adGuardApiFor(account).deviceUsage()

                        override suspend fun lastActivity(account: AccountId, serverId: String) =
                            ApiClient.adGuardApiFor(account).deviceLastActivity(serverId)

                        override suspend fun protocols(account: AccountId, serverId: String) =
                            ApiClient.adGuardWebApiFor(account).deviceProtocols(serverId)

                        override suspend fun counts(account: AccountId, span: AdGuardStatsSpan) =
                            ApiClient.adGuardApiFor(account).deviceCounts(span)

                        override suspend fun createDevice(
                            account: AccountId,
                            name: String,
                            type: AdGuardDeviceType,
                            serverId: String,
                        ) = ApiClient.adGuardApiFor(account).createDevice(name, type, serverId)
                    },
                    phoneSetting = adGuardPhoneSettings(selections),
                    suggestedName = Build.MODEL.orEmpty(),
                )
            }
        }
    }
}
