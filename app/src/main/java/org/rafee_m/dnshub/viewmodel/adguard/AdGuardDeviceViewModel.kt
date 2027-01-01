package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.time.LocalDate
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.rafee_m.dnshub.data.DnsRepository
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.account.AdGuardServer
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.data.adguard.account.allServers
import org.rafee_m.dnshub.data.adguard.account.month
import org.rafee_m.dnshub.data.adguard.account.requestUsage
import org.rafee_m.dnshub.data.adguard.device.AdGuardDedicatedAddresses
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceChange
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceDetail
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceType
import org.rafee_m.dnshub.data.adguard.device.appleProfile
import org.rafee_m.dnshub.data.adguard.device.changeDevice
import org.rafee_m.dnshub.data.adguard.device.dedicatedAddresses
import org.rafee_m.dnshub.data.adguard.device.deviceDetail
import org.rafee_m.dnshub.data.adguard.device.deviceLastActivity
import org.rafee_m.dnshub.data.adguard.device.turnDohPasswordOff
import org.rafee_m.dnshub.data.adguard.device.turnDohPasswordOn
import org.rafee_m.dnshub.data.adguard.device.removeDevice
import org.rafee_m.dnshub.data.adguard.device.renewDohPassword
import org.rafee_m.dnshub.data.adguard.device.setDeviceProtection
import org.rafee_m.dnshub.data.adguard.device.setDohPasswordOnly
import org.rafee_m.dnshub.data.adguard.home.deviceCounts
import org.rafee_m.dnshub.data.adguard.logs.lastProtocol
import org.rafee_m.dnshub.data.dns.DnsConfigurationResult
import org.rafee_m.dnshub.data.network.ADGUARD_API_HOST
import org.rafee_m.dnshub.data.adguard.home.isAccountProtected
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.data.provider.DnsProviderCatalog
import org.rafee_m.dnshub.data.provider.PrivateDnsHostname
import org.rafee_m.dnshub.data.provider.ProviderSelectionRepositories
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardCounts
import org.rafee_m.dnshub.domain.adguard.AdGuardLogFilter
import org.rafee_m.dnshub.domain.adguard.AdGuardLogPeriod
import org.rafee_m.dnshub.domain.adguard.AdGuardLogServers
import org.rafee_m.dnshub.domain.adguard.AdGuardMonth
import org.rafee_m.dnshub.domain.adguard.AdGuardNameError
import org.rafee_m.dnshub.domain.adguard.AdGuardPhoneDeviceUse
import org.rafee_m.dnshub.domain.adguard.AdGuardProblem
import org.rafee_m.dnshub.domain.adguard.AdGuardProtectionTarget
import org.rafee_m.dnshub.domain.adguard.AdGuardServerGate
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan
import org.rafee_m.dnshub.domain.adguard.adGuardNameError
import org.rafee_m.dnshub.domain.adguard.adGuardPhoneDeviceUse
import org.rafee_m.dnshub.domain.adguard.adGuardProblem
import org.rafee_m.dnshub.domain.adguard.monthAfterRead
import org.rafee_m.dnshub.domain.adguard.movingCutsOff
import org.rafee_m.dnshub.domain.adguard.protectionAfterChange
import org.rafee_m.dnshub.domain.adguard.protectionCutsOff

/** The AdGuard calls one device's page makes, for one stored account (production: `ApiClient.adGuardApiFor`). */
interface AdGuardDevicePageCalls {
    suspend fun detail(account: AccountId, deviceId: String): ApiResult<AdGuardDeviceDetail>
    suspend fun dedicatedAddresses(account: AccountId, deviceId: String): ApiResult<AdGuardDedicatedAddresses>
    /** Of all devices: this one may be on another server than the configured one. */
    suspend fun lastActivity(account: AccountId): ApiResult<Map<String, Long>>

    /** Requests and blocked of every device of the account in the last 24 hours, by device id. */
    suspend fun counts(account: AccountId): ApiResult<Map<String, AdGuardCounts>>

    /** The protocol of the device's newest request, as AdGuard names it ("DOT"). */
    suspend fun lastProtocol(account: AccountId, deviceId: String): ApiResult<String?>
    suspend fun servers(account: AccountId): ApiResult<List<AdGuardServer>>

    /** AdGuard's switch for the whole account; password sign-ins only. */
    suspend fun isAccountProtected(account: AccountId): ApiResult<Boolean?>

    /** The month's requests: once they are used up nothing is filtered, whatever the switches say. */
    suspend fun requestUsage(account: AccountId): ApiResult<AdGuardUsage?>
    suspend fun setProtection(account: AccountId, deviceId: String, enabled: Boolean): ApiResult<Unit>
    suspend fun setDohPasswordOnly(account: AccountId, deviceId: String, only: Boolean): ApiResult<Unit>
    suspend fun enableDohPassword(account: AccountId, deviceId: String): ApiResult<Unit>
    suspend fun disableDohPassword(account: AccountId, deviceId: String): ApiResult<Unit>
    suspend fun resetDohPassword(account: AccountId, deviceId: String): ApiResult<Unit>
    suspend fun appleProfile(account: AccountId, deviceId: String): ApiResult<ByteArray>
    suspend fun change(account: AccountId, deviceId: String, change: AdGuardDeviceChange): ApiResult<Unit>
    suspend fun remove(account: AccountId, deviceId: String): ApiResult<Unit>

    /**
     * What a server refuses, before this phone moves to it.
     *
     * @param website whether the blocked categories can be read too: signed in with e-mail and password.
     */
    suspend fun gate(account: AccountId, serverId: String, website: Boolean): ApiResult<AdGuardServerGate?>
}

/**
 * Points this phone's Private DNS at an AdGuard device (production: `DnsRepository.changeEnhancedSelection` with the
 * unlisted provider `ADGUARD_ACCOUNT`, D19). A `fun interface` (a Kotlin SAM interface) so a test can pass a fake.
 */
fun interface AdGuardPhoneDnsWriter {
    suspend fun useOnThisPhone(host: PrivateDnsHostname): DnsConfigurationResult
}

/** Saving the profile: it is read **before** the user chooses a place, so a failed read leaves no empty file behind. */
enum class AdGuardProfileStep { Loading, AskWhere }

/** What puts this phone behind its server's Access settings and user rules, though neither is changed. */
enum class AdGuardDeviceLockoutAction { Protection, UseOnPhone, AllowOthers }

/**
 * The question before [action], when the server may then refuse this phone, or refuse AdGuard's own address.
 *
 * @param certain a user rule does block AdGuard's address; otherwise "may", also when the settings couldn't be read, or while the server or
 *   the account is off and holds the rules back.
 * @param byCategory it is the blocked category "Software" and nothing else.
 */
data class AdGuardDeviceLockout(val action: AdGuardDeviceLockoutAction, val certain: Boolean, val byCategory: Boolean = false)

/** The device fields changed through a dialog (website: Device type, Device name, Connected to … server). */
enum class AdGuardDeviceField { Name, Type, Server }

/** The open edit dialog; [submitting] while AdGuard is asked, [failure] when it refused. */
sealed interface AdGuardDeviceEdit {
    val submitting: Boolean
    val failure: AdGuardDeviceActionError?

    data class Name(
        val text: String,
        val error: AdGuardNameError? = null,
        override val submitting: Boolean = false,
        override val failure: AdGuardDeviceActionError? = null,
    ) : AdGuardDeviceEdit

    data class Type(
        val selected: AdGuardDeviceType,
        override val submitting: Boolean = false,
        override val failure: AdGuardDeviceActionError? = null,
    ) : AdGuardDeviceEdit

    /** @param mayCutOff [selected] may refuse this phone or DNS Hub: the dialog says so, and the next "Save" moves it all the same. */
    data class Server(
        val selected: String,
        val mayCutOff: Boolean = false,
        override val submitting: Boolean = false,
        override val failure: AdGuardDeviceActionError? = null,
    ) : AdGuardDeviceEdit
}

/** The AdGuard write running now; only one at a time (CLAUDE.md §9 "AdGuard code"). */
enum class AdGuardDeviceAction { Protection, Doh, Edit, Remove }

/** Why an action didn't work; each has its own message (screens design §4.2). */
enum class AdGuardDeviceActionError {
    Offline,
    NotAllowed,
    Gone,
    NameRefused,
    TooManyRequests,
    PermissionNeeded,

    /** Android didn't take the new Private DNS setting. */
    PrivateDnsFailed,
    Unknown,
}

/** A one-off message for the snackbar, cleared by [AdGuardDeviceViewModel.consumeNotice]. */
sealed interface AdGuardDeviceNotice {
    data object Saved : AdGuardDeviceNotice
    data object UsedOnPhone : AdGuardDeviceNotice

    /** The device recognises its other addresses again, Android's Private DNS among them. */
    data object OthersAllowed : AdGuardDeviceNotice
    data object OthersDenied : AdGuardDeviceNotice

    /** Devices with the address from before lose their filtering soon. */
    data object NewPassword : AdGuardDeviceNotice
    data object ProfileSaved : AdGuardDeviceNotice
    data object ProfileNotSaved : AdGuardDeviceNotice

    /** Sent, but AdGuard couldn't be asked whether it happened. */
    data object NotConfirmed : AdGuardDeviceNotice

    /** Saved as this phone's choice, but DNS Hub's Private DNS is off right now (Home turns it on). */
    data object SelectedNotApplied : AdGuardDeviceNotice
    data class Failed(val error: AdGuardDeviceActionError) : AdGuardDeviceNotice
}

/**
 * @param detail the device as AdGuard last answered.
 * @param savingProtection what Protection is being switched to: only the switch shows it, the words wait for the answer.
 * @param dohChange what is being changed about the DoH password; [dohQuestion] what is asked before.
 * @param dedicated the device's own plain addresses; `null` when unknown (the section then shows nothing).
 * @param lastActivityMillis when the device last sent a request in the last 90 days; meaningful once [activityKnown].
 * @param counts its requests in the last 24 hours, [protocol] that of its newest one; `null` when unknown.
 * @param servers the account's servers, for "Connected to … server"; empty when unknown (no move then).
 * @param lockout the question before something that may cut this phone or the app off.
 * @param gone AdGuard says the device doesn't exist (removed on the website or another phone).
 * @param removed set once "Remove device" worked: the page goes back to the list.
 */
data class AdGuardDeviceUiState(
    val account: Account? = null,
    val deviceId: String? = null,
    val detail: AdGuardDeviceDetail? = null,
    val dedicated: AdGuardDedicatedAddresses? = null,
    val lastActivityMillis: Long? = null,
    val activityKnown: Boolean = false,
    val counts: AdGuardCounts? = null,
    val protocol: String? = null,
    val servers: List<AdGuardServer> = emptyList(),
    val accountOn: Boolean? = null,
    val month: AdGuardMonth? = null,
    val phone: AdGuardPhoneSetting = AdGuardPhoneSetting(providerIsAdGuardAccount = false, savedHost = null),
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: AdGuardLoadError? = null,
    val gone: Boolean = false,
    val working: AdGuardDeviceAction? = null,
    val savingProtection: Boolean? = null,
    val dohChange: AdGuardDohChange? = null,
    val dohQuestion: AdGuardDohQuestion? = null,
    val profileStep: AdGuardProfileStep? = null,
    val applyingPhone: Boolean = false,
    val edit: AdGuardDeviceEdit? = null,
    val confirmingRemove: Boolean = false,
    val lockout: AdGuardDeviceLockout? = null,
    val removed: Boolean = false,
    val notice: AdGuardDeviceNotice? = null,
) {
    /** Task 2's rule for this one device: is the phone's Private DNS set to it? */
    val phoneUse: AdGuardPhoneDeviceUse
        get() {
            val host = detail?.device?.privateDnsHost?.ascii
            return adGuardPhoneDeviceUse(host, phone.providerIsAdGuardAccount, phone.savedHost, listOfNotNull(host))
        }

    /** The name of the server the device is on; the account's chosen server name until the list is known. */
    val serverName: String?
        get() {
            val id = detail?.device?.serverId ?: return null
            return servers.firstOrNull { it.id == id }?.name ?: account?.profileName?.takeIf { account.profileId == id }
        }

    /**
     * The switch above the device's own that is known to be off, so that the device's own does nothing now; `null` when none is. AdGuard
     * goes on calling the device "enabled" then.
     */
    val overruledBy: AdGuardProtectionTarget?
        get() {
            if (accountOn == false) return AdGuardProtectionTarget.Account
            val serverId = detail?.device?.serverId ?: return null
            val server = servers.firstOrNull { it.id == serverId } ?: return null
            return AdGuardProtectionTarget.Server(serverId).takeIf { server.protectionEnabled == false }
        }

    /** Until this day nothing is filtered: the account's requests are used up, and no switch changes that. */
    val usedUpUntil: LocalDate? get() = month?.usedUpUntil

    /** Where the protection switch stands, a change under way included; `null` = AdGuard didn't say. */
    val protectionSwitch: Boolean? get() = savingProtection ?: detail?.device?.protectionEnabled

    /**
     * The device recognises only its DoH address with a password, which Android's Private DNS can't use. A phone set to it stays online
     * (or doesn't: only a phone can show it), but unfiltered in either case.
     */
    val closedToPrivateDns: Boolean get() = detail?.device?.dohPasswordOnly == true

    /** AdGuard refuses a password for a device that was added by a link. */
    val offersDohPassword: Boolean get() = detail?.device?.addedByLink == false

    /** Where the switch "Use a password" stands, a change under way included; `null` = AdGuard didn't say. */
    val dohPasswordSwitch: Boolean?
        get() = when (dohChange) {
            AdGuardDohChange.PasswordOn -> true
            AdGuardDohChange.PasswordOff -> false
            AdGuardDohChange.NewPassword, AdGuardDohChange.DenyOthers, AdGuardDohChange.AllowOthers, null -> detail?.device?.dohPassword
        }

    /** Where "Deny other protocols" stands, a change under way included. */
    val denyOthersSwitch: Boolean?
        get() = when (dohChange) {
            AdGuardDohChange.DenyOthers -> true
            AdGuardDohChange.AllowOthers -> false
            AdGuardDohChange.PasswordOn, AdGuardDohChange.PasswordOff, AdGuardDohChange.NewPassword, null -> detail?.device?.dohPasswordOnly
        }

    /** Not for this phone's device: Android's Private DNS can't send a password, so the phone would be online unfiltered. */
    val canDenyOthers: Boolean
        get() = detail?.device?.let { it.dohPassword == true && it.dohPasswordOnly == false } == true &&
            phoneUse != AdGuardPhoneDeviceUse.ThisDevice

    /**
     * The device's switch and both above it are known to be on, its server filters something, and the month's requests aren't used up. With an API key the account's never is. For the device this phone uses,
     * AdGuard must also recognise Private DNS.
     */
    val isProtected: Boolean
        get() {
            val device = detail?.device ?: return false
            if (phoneUse == AdGuardPhoneDeviceUse.ThisDevice && device.dohPasswordOnly != false) return false
            val server = servers.firstOrNull { it.id == device.serverId }
            return device.protectionEnabled == true && server?.protectionEnabled == true && server.filtersNothing == false && accountOn == true &&
                month != null && usedUpUntil == null
        }

    /** The requests [counts] counts, for the Logs tab. */
    val logFilter: AdGuardLogFilter?
        get() {
            val device = detail?.device ?: return null
            return AdGuardLogFilter(
                period = AdGuardLogPeriod.Last(AdGuardStatsSpan.Hours24.logRange),
                // The number counts the device wherever it was: it may have been moved to another server since.
                servers = AdGuardLogServers.All,
                devices = mapOf(device.id to device.name),
            )
        }

    /** "Connected to … server" can be changed only when there is another server to move to. */
    val canMove: Boolean get() = servers.size > 1
}

/**
 * One AdGuard device's page (screens design §7.11, plan 2026-12-13 Task 4b), the website's *Device settings* page.
 *
 * **Loading:** the device, its dedicated addresses, the server's device activity, the account's servers and (password
 * sign-ins) the account's protection switch are asked **at the same time** (`async` in a `coroutineScope`: structured
 * concurrency, so leaving cancels all of them),
 * per (account, device); opening it again shows what is kept and reads again quietly. Only the device read decides
 * the page; the others only hide their part when they
 * fail. Opening a page never writes (AG-24).
 *
 * **Writes** (protection, name, type, server, remove) run one at a time and only on a tap. After each, the device is
 * read again and **the re-read wins** over the write's status (CLAUDE.md §9). The protection switch shows the new
 * value at once (an "optimistic" update), the words beside it wait. A load on its way when a write starts is dropped,
 * because its answer could be from before, and done again afterwards.
 *
 * **This phone to another server:** its Access settings or user rules may refuse the phone, or AdGuard's API, which this app needs to
 * undo it. So both servers' settings are read first, and the dialog asks when something new would be refused.
 *
 * The same is asked before three things that put this phone behind its server's rules without moving it: its protection going on, *Use on
 * this phone*, and allowing other protocols again ([AdGuardDeviceLockoutAction]).
 *
 * **Use on this phone** writes this phone's Private DNS with the device's own DoT hostname (never built from the id),
 * once however often tapped. It runs in `viewModelScope`, so leaving the page doesn't cancel it halfway.
 *
 * Every answer is checked against the (account, device) it was asked for; an answer for a page no longer shown is
 * dropped, so another account's device can never appear here.
 */
class AdGuardDeviceViewModel(
    private val accounts: AccountRepository,
    private val calls: AdGuardDevicePageCalls,
    phoneSetting: Flow<AdGuardPhoneSetting>,
    private val phoneDns: AdGuardPhoneDnsWriter,
    private val files: AdGuardDocuments,
    private val apiHost: String,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val _state = MutableStateFlow(AdGuardDeviceUiState())
    val state: StateFlow<AdGuardDeviceUiState> = _state.asStateFlow()

    private data class Key(val account: AccountId, val deviceId: String)

    private var loadedFor: Key? = null
    private var loadJob: Job? = null
    private var writeJob: Job? = null
    private var profile: ByteArray? = null
    private var profileJob: Job? = null

    init {
        viewModelScope.launch { phoneSetting.collect { phone -> _state.update { it.copy(phone = phone) } } }
        // Another account: nothing of this one stays, least of all an address with a password.
        viewModelScope.launch { accounts.active.collect { active -> if (loadedFor != null && active?.id != loadedFor?.account) reset() } }
    }

    /** Called when the page appears for [deviceId]: loads only if nothing is kept for this account and device. */
    fun open(deviceId: String) {
        val account = accounts.active.value?.takeIf { it.service == DnsService.ADGUARD && it.signedIn }
        if (account == null) {
            reset()
            return
        }
        val key = Key(account.id, deviceId)
        val kept = _state.value
        if (key == loadedFor && kept.error == null && !kept.gone && !kept.removed) {
            _state.update { it.copy(account = account) }
            // Shown again (back from another page, or the website changed it): read again, quietly.
            refresh()
            return
        }
        if (key != loadedFor || kept.removed) reset()
        loadedFor = key
        _state.update { it.copy(account = account, deviceId = deviceId, loading = true, error = null, gone = false) }
        load(key)
    }

    /** Pull-to-refresh: asks again, keeping what is shown until the answers arrive. */
    fun refresh() {
        val key = loadedFor ?: return
        // A write reads the device again itself.
        if (_state.value.loading || _state.value.refreshing || _state.value.working != null) return
        _state.update { it.copy(refreshing = true, error = null) }
        load(key)
    }

    fun setProtection(enabled: Boolean) {
        val shown = _state.value.detail ?: return
        if (_state.value.working != null || shown.device.protectionEnabled == enabled) return
        if (enabled && _state.value.phoneUse == AdGuardPhoneDeviceUse.ThisDevice) lookFirst(AdGuardDeviceLockoutAction.Protection) else sendProtection(enabled)
    }

    private fun sendProtection(enabled: Boolean) {
        val key = loadedFor ?: return
        val shown = _state.value.detail ?: return
        val before = shown.device.protectionEnabled
        val loadAgain = dropLoading()
        _state.update { it.copy(working = AdGuardDeviceAction.Protection, savingProtection = enabled) }
        writeJob = viewModelScope.launch {
            val result = calls.setProtection(key.account, key.deviceId, enabled)
            if (loadedFor != key) return@launch
            val reread = calls.detail(key.account, key.deviceId)
            if (loadedFor != key) return@launch
            val fresh = (reread as? ApiResult.Success)?.value
            val confirmed = fresh?.device?.protectionEnabled
            val known = if (confirmed == null && result.wasNeverSent()) {
                before
            } else {
                protectionAfterChange(before, enabled, accepted = result is ApiResult.Success, reread = confirmed)
            }
            _state.update { state ->
                state.copy(
                    working = null,
                    savingProtection = null,
                    detail = (fresh ?: state.detail)?.withProtection(known),
                )
            }
            when {
                known == enabled -> Unit
                confirmed == null && (known == null || result is ApiResult.Success) ->
                    _state.update { it.copy(notice = AdGuardDeviceNotice.NotConfirmed) }
                else -> fail(result)
            }
            if (loadAgain) load(key)
        }
    }

    /** Switches "Deny other protocols" off, so that Android's Private DNS is recognised again. */
    fun allowOtherProtocols() = setDenyOthers(false)

    /** Needs no question in either direction: the other addresses keep working, and those with a password too (measured). */
    fun setDohPassword(on: Boolean) {
        if (!_state.value.offersDohPassword || _state.value.detail?.device?.dohPassword != !on) return
        changeDoh(if (on) AdGuardDohChange.PasswordOn else AdGuardDohChange.PasswordOff)
    }

    fun askNewPassword() {
        val state = _state.value
        if (state.working != null || state.detail?.dohWithPassword == null) return
        _state.update { it.copy(dohQuestion = AdGuardDohQuestion.NewPassword) }
    }

    fun setDenyOthers(on: Boolean) {
        val state = _state.value
        if (state.working != null) return
        if (!on) {
            if (!state.closedToPrivateDns) return
            if (state.phoneUse == AdGuardPhoneDeviceUse.ThisDevice) lookFirst(AdGuardDeviceLockoutAction.AllowOthers) else changeDoh(AdGuardDohChange.AllowOthers)
        } else if (state.canDenyOthers) {
            _state.update { it.copy(dohQuestion = AdGuardDohQuestion.DenyOthers) }
        }
    }

    fun dismissDoh() = _state.update { it.copy(dohQuestion = null) }

    fun confirmDoh() {
        val question = _state.value.dohQuestion ?: return
        _state.update { it.copy(dohQuestion = null) }
        // This phone may have been pointed at the device while the question was open.
        if (question == AdGuardDohQuestion.DenyOthers && !_state.value.canDenyOthers) return
        changeDoh(question.change)
    }

    private fun changeDoh(change: AdGuardDohChange) {
        val key = loadedFor ?: return
        val before = _state.value.detail ?: return
        if (_state.value.working != null) return
        val loadAgain = dropLoading()
        _state.update { it.copy(working = AdGuardDeviceAction.Doh, dohChange = change, notice = null) }
        writeJob = viewModelScope.launch {
            val result = when (change) {
                AdGuardDohChange.PasswordOn -> calls.enableDohPassword(key.account, key.deviceId)
                AdGuardDohChange.PasswordOff -> calls.disableDohPassword(key.account, key.deviceId)
                AdGuardDohChange.NewPassword -> calls.resetDohPassword(key.account, key.deviceId)
                AdGuardDohChange.DenyOthers -> calls.setDohPasswordOnly(key.account, key.deviceId, true)
                AdGuardDohChange.AllowOthers -> calls.setDohPasswordOnly(key.account, key.deviceId, false)
            }
            if (loadedFor != key) return@launch
            val reread = calls.detail(key.account, key.deviceId)
            if (loadedFor != key) return@launch
            if (result.adGuardProblem() == AdGuardProblem.Expired || reread.adGuardProblem() == AdGuardProblem.Expired) {
                _state.update { it.copy(working = null, dohChange = null) }
                return@launch signedOut()
            }
            val fresh = (reread as? ApiResult.Success)?.value
            // Without the read it isn't known any more, unless nothing was sent.
            val unsure = fresh == null && !result.wasNeverSent()
            val notice = when {
                fresh != null && change.isShownBy(before, fresh) -> change.done()
                unsure -> AdGuardDeviceNotice.NotConfirmed
                else -> null
            }
            _state.update { state ->
                state.copy(
                    working = null,
                    dohChange = null,
                    detail = fresh ?: if (unsure) state.detail?.afterUnclear(change) else state.detail,
                    notice = notice,
                )
            }
            if (notice == null) fail(result)
            if (loadAgain) load(key)
        }
    }

    private fun AdGuardDohChange.done(): AdGuardDeviceNotice = when (this) {
        AdGuardDohChange.PasswordOn, AdGuardDohChange.PasswordOff -> AdGuardDeviceNotice.Saved
        AdGuardDohChange.NewPassword -> AdGuardDeviceNotice.NewPassword
        AdGuardDohChange.DenyOthers -> AdGuardDeviceNotice.OthersDenied
        AdGuardDohChange.AllowOthers -> AdGuardDeviceNotice.OthersAllowed
    }

    // --- the profile for iPhone, iPad and Mac ---

    fun loadProfile() {
        val key = loadedFor ?: return
        if (_state.value.profileStep != null || _state.value.closedToPrivateDns) return
        _state.update { it.copy(profileStep = AdGuardProfileStep.Loading) }
        profileJob = viewModelScope.launch {
            val result = calls.appleProfile(key.account, key.deviceId)
            if (loadedFor != key) return@launch
            profile = (result as? ApiResult.Success)?.value
            _state.update { it.copy(profileStep = AdGuardProfileStep.AskWhere.takeIf { profile != null }) }
            if (profile == null) fail(result)
        }
    }

    /** After the page opened Android's "Save as". */
    fun profileAsked() = _state.update { it.copy(profileStep = null) }

    /** The user went away from the page: a profile still on its way must not ask for a place when they come back later. */
    fun pageLeft() {
        profileJob?.cancel()
        profile = null
        _state.update { it.copy(profileStep = null) }
    }

    /** @param destination `null` when the user went back without choosing a place. */
    fun saveProfile(destination: String?) {
        val bytes = profile
        profile = null
        if (destination == null) return
        viewModelScope.launch {
            val saved = bytes != null && files.write(destination, bytes)
            if (!saved) files.discard(destination)
            _state.update { it.copy(notice = if (saved) AdGuardDeviceNotice.ProfileSaved else AdGuardDeviceNotice.ProfileNotSaved) }
        }
    }

    fun startEdit(field: AdGuardDeviceField) {
        val device = _state.value.detail?.device ?: return
        if (_state.value.working != null || _state.value.edit != null) return
        if (device.addedByLink && field != AdGuardDeviceField.Name) return
        val edit = when (field) {
            AdGuardDeviceField.Name -> AdGuardDeviceEdit.Name(device.name)
            AdGuardDeviceField.Type -> AdGuardDeviceEdit.Type(device.type)
            AdGuardDeviceField.Server -> AdGuardDeviceEdit.Server(device.serverId ?: return)
        }
        _state.update { it.copy(edit = edit) }
    }

    fun setEditName(text: String) = updateEdit { (it as? AdGuardDeviceEdit.Name)?.copy(text = text, error = null, failure = null) }

    fun setEditType(type: AdGuardDeviceType) = updateEdit { (it as? AdGuardDeviceEdit.Type)?.copy(selected = type, failure = null) }

    fun setEditServer(serverId: String) = updateEdit { 
        (it as? AdGuardDeviceEdit.Server)?.copy(selected = serverId, mayCutOff = false, failure = null)
    }

    /** Closes the dialog; ignored while AdGuard is being asked, so the answer can't be lost. */
    fun dismissEdit() {
        if (_state.value.edit?.submitting == true) return
        _state.update { it.copy(edit = null) }
    }

    fun confirmEdit() {
        val key = loadedFor ?: return
        val edit = _state.value.edit ?: return
        val device = _state.value.detail?.device ?: return
        if (edit.submitting || _state.value.working != null) return
        val change = when (edit) {
            is AdGuardDeviceEdit.Name -> {
                val error = adGuardNameError(edit.text)
                if (error != null) return _state.update { it.copy(edit = edit.copy(error = error)) }
                AdGuardDeviceChange.Name(edit.text.trim()).takeIf { it.name != device.name }
            }
            is AdGuardDeviceEdit.Type -> AdGuardDeviceChange.Type(edit.selected).takeIf { it.type != device.type }
            is AdGuardDeviceEdit.Server ->
                AdGuardDeviceChange.Server(edit.selected).takeIf { it.serverId != device.serverId }
        }
        if (change == null) return _state.update { it.copy(edit = null) }
        val loadAgain = dropLoading()
        _state.update { it.copy(working = AdGuardDeviceAction.Edit, edit = edit.submitting(true)) }
        val moveTo = (change as? AdGuardDeviceChange.Server)?.serverId
        val asksFirst = edit is AdGuardDeviceEdit.Server && !edit.mayCutOff && _state.value.phoneUse == AdGuardPhoneDeviceUse.ThisDevice
        writeJob = viewModelScope.launch {
            if (asksFirst && moveTo != null && mayCutOff(key.account, device.serverId, moveTo)) {
                if (loadedFor != key) return@launch
                _state.update { it.copy(working = null, edit = AdGuardDeviceEdit.Server(moveTo, mayCutOff = true)) }
                if (loadAgain) load(key)
                return@launch
            }
            if (loadedFor != key) return@launch
            val result = calls.change(key.account, key.deviceId, change)
            if (loadedFor != key) return@launch
            val reread = calls.detail(key.account, key.deviceId)
            if (loadedFor != key) return@launch
            val fresh = (reread as? ApiResult.Success)?.value
            val applied = fresh?.device?.let { change.isShownBy(it) } ?: (result is ApiResult.Success)
            _state.update { state ->
                state.copy(
                    working = null,
                    detail = fresh ?: state.detail,
                    edit = if (applied) null else state.edit?.let { failed(it, result) },
                    notice = if (applied) AdGuardDeviceNotice.Saved else state.notice,
                )
            }
            if (!applied && result.adGuardProblem() == AdGuardProblem.Expired) signedOut()
            if (loadAgain) load(key)
        }
    }

    private suspend fun mayCutOff(account: AccountId, from: String?, to: String): Boolean = coroutineScope {
        val before = async { from?.let { calls.gate(account, it, website()) } }
        val after = async { calls.gate(account, to, website()) }
        movingCutsOff(before.await().gateOrNull(), after.await().gateOrNull(), apiHost)
    }

    private fun ApiResult<AdGuardServerGate?>?.gateOrNull() = (this as? ApiResult.Success)?.value

    private fun website() = _state.value.account?.hasAdGuardWebApi == true

    fun askRemove() {
        if (_state.value.detail == null || _state.value.working != null) return
        _state.update { it.copy(confirmingRemove = true) }
    }

    fun dismissRemove() {
        if (_state.value.working == AdGuardDeviceAction.Remove) return
        _state.update { it.copy(confirmingRemove = false) }
    }

    fun confirmRemove() {
        val key = loadedFor ?: return
        if (!_state.value.confirmingRemove || _state.value.working != null) return
        _state.update { it.copy(working = AdGuardDeviceAction.Remove) }
        writeJob = viewModelScope.launch {
            val result = calls.remove(key.account, key.deviceId)
            if (loadedFor != key) return@launch
            // Already gone (removed elsewhere) is what the user asked for, too.
            val removed = result is ApiResult.Success || result.adGuardProblem() == AdGuardProblem.NotFound
            _state.update { it.copy(working = null, confirmingRemove = false, removed = removed) }
            if (!removed) fail(result)
        }
    }

    fun useOnThisPhone() {
        val host = _state.value.detail?.device?.privateDnsHost
        if (host == null || _state.value.applyingPhone || _state.value.closedToPrivateDns) return
        lookFirst(AdGuardDeviceLockoutAction.UseOnPhone)
    }

    /**
     * Reads what this device's server refuses, and asks when [action] would let it refuse this phone, or AdGuard's address, which the app
     * needs to take it back. Meanwhile the page shows [action] as if it were under way.
     */
    private fun lookFirst(action: AdGuardDeviceLockoutAction) {
        val key = loadedFor ?: return
        val serverId = _state.value.detail?.device?.serverId
        _state.update { it.looking(action, true) }
        val look = viewModelScope.launch {
            val read = serverId?.let { calls.gate(key.account, it, website()) }
            _state.update { it.looking(action, false) }
            if (loadedFor != key) return@launch
            // Moved to another server meanwhile: that one's answer counts.
            if (_state.value.detail?.device?.serverId != serverId) return@launch lookFirst(action)
            val gate = read.gateOrNull()
            val cutsOff = when (action) {
                AdGuardDeviceLockoutAction.Protection -> protectionCutsOff(gate, apiHost)
                // The phone comes from somewhere else, where the app reaches AdGuard now: whatever this server refuses is new.
                AdGuardDeviceLockoutAction.UseOnPhone, AdGuardDeviceLockoutAction.AllowOthers -> movingCutsOff(null, gate, apiHost)
            }
            // Without any connection a change can't be sent either, and says so. The phone's own setting needs none.
            val hopeless = action != AdGuardDeviceLockoutAction.UseOnPhone && read?.wasNeverSent() == true
            if (cutsOff && !hopeless) {
                val certain = action == AdGuardDeviceLockoutAction.Protection && gate?.softwareBlocked != null && _state.value.overruledBy == null
                _state.update { it.copy(lockout = AdGuardDeviceLockout(action, certain, gate?.softwareAloneBlocks(apiHost) == true)) }
            } else {
                carryOut(action)
            }
        }
        // Another device's page ends it, as it ends a change. Not the phone's setting, whose mark has to be taken off again.
        if (action != AdGuardDeviceLockoutAction.UseOnPhone) writeJob = look
    }

    private fun AdGuardDeviceUiState.looking(action: AdGuardDeviceLockoutAction, now: Boolean) = when (action) {
        AdGuardDeviceLockoutAction.Protection ->
            copy(working = AdGuardDeviceAction.Protection.takeIf { now }, savingProtection = true.takeIf { now })
        AdGuardDeviceLockoutAction.AllowOthers ->
            copy(working = AdGuardDeviceAction.Doh.takeIf { now }, dohChange = AdGuardDohChange.AllowOthers.takeIf { now })
        AdGuardDeviceLockoutAction.UseOnPhone -> copy(applyingPhone = now)
    }

    fun dismissLockout() = _state.update { it.copy(lockout = null) }

    fun confirmLockout() {
        val asked = _state.value.lockout ?: return
        dismissLockout()
        carryOut(asked.action)
    }

    /** Checks again what the tap checked: a read may have come while the question was open. */
    private fun carryOut(action: AdGuardDeviceLockoutAction) {
        val state = _state.value
        when (action) {
            AdGuardDeviceLockoutAction.Protection ->
                if (state.working == null && state.detail?.device?.protectionEnabled != true) sendProtection(true)
            AdGuardDeviceLockoutAction.AllowOthers -> if (state.closedToPrivateDns) changeDoh(AdGuardDohChange.AllowOthers)
            AdGuardDeviceLockoutAction.UseOnPhone -> if (!state.applyingPhone && !state.closedToPrivateDns) applyToPhone()
        }
    }

    private fun applyToPhone() {
        val key = loadedFor ?: return
        val host = _state.value.detail?.device?.privateDnsHost ?: return
        _state.update { it.copy(applyingPhone = true) }
        viewModelScope.launch {
            val notice = when (val result = phoneDns.useOnThisPhone(host)) {
                is DnsConfigurationResult.Changed ->
                    if (result.appliedToDevice) AdGuardDeviceNotice.UsedOnPhone else AdGuardDeviceNotice.SelectedNotApplied
                is DnsConfigurationResult.StateChanged -> AdGuardDeviceNotice.UsedOnPhone
                DnsConfigurationResult.PermissionMissing ->
                    AdGuardDeviceNotice.Failed(AdGuardDeviceActionError.PermissionNeeded)
                DnsConfigurationResult.MissingHostname,
                DnsConfigurationResult.InvalidSelection,
                is DnsConfigurationResult.WriteFailed,
                -> AdGuardDeviceNotice.Failed(AdGuardDeviceActionError.PrivateDnsFailed)
            }
            _state.update { it.copy(applyingPhone = false, notice = notice.takeIf { loadedFor == key } ?: it.notice) }
        }
    }

    /** After the page showed [AdGuardDeviceUiState.notice]. */
    fun consumeNotice() = _state.update { it.copy(notice = null) }

    /** Stops a load on its way, whose answer may be from before the write about to start. Returns whether to load again after it. */
    private fun dropLoading(): Boolean {
        val active = loadJob?.isActive == true
        loadJob?.cancel()
        return active
    }

    private fun load(key: Key) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val answers = coroutineScope {
                val detail = async { calls.detail(key.account, key.deviceId) }
                val dedicated = async { calls.dedicatedAddresses(key.account, key.deviceId) }
                val activity = async { calls.lastActivity(key.account) }
                val counts = async { calls.counts(key.account) }
                val protocol = async { calls.lastProtocol(key.account, key.deviceId) }
                val servers = async { calls.servers(key.account) }
                val accountOn = async { if (_state.value.account?.hasAdGuardWebApi == true) calls.isAccountProtected(key.account) else null }
                val requests = async { calls.requestUsage(key.account) }
                Answers(
                    detail.await(), dedicated.await(), activity.await(), counts.await(), protocol.await(), servers.await(), accountOn.await(), requests.await(),
                )
            }
            if (loadedFor != key) return@launch
            val activity = (answers.activity as? ApiResult.Success)?.value
            _state.update { state ->
                state.copy(
                    loading = false,
                    refreshing = false,
                    detail = (answers.detail as? ApiResult.Success)?.value ?: state.detail.takeUnless { answers.goneDevice },
                    gone = answers.goneDevice,
                    dohQuestion = state.dohQuestion.takeUnless { answers.goneDevice },
                    error = loadError(answers.detail),
                    dedicated = (answers.dedicated as? ApiResult.Success)?.value ?: state.dedicated,
                    lastActivityMillis = activity?.get(key.deviceId) ?: state.lastActivityMillis.takeIf { activity == null },
                    activityKnown = activity != null || state.activityKnown,
                    counts = (answers.counts as? ApiResult.Success)?.value?.let { it[key.deviceId] ?: AdGuardCounts(0, 0) } ?: state.counts,
                    protocol = (answers.protocol as? ApiResult.Success)?.value ?: state.protocol,
                    servers = (answers.servers as? ApiResult.Success)?.value ?: state.servers,
                    // As on Home: known to be off stays off until AdGuard says otherwise.
                    accountOn = (answers.accountOn as? ApiResult.Success)?.value ?: state.accountOn?.takeIf { on -> !on },
                    month = monthAfterRead((answers.requests as? ApiResult.Success)?.value?.month(clock()), state.month),
                )
            }
        }
    }

    private class Answers(
        val detail: ApiResult<AdGuardDeviceDetail>,
        val dedicated: ApiResult<AdGuardDedicatedAddresses>,
        val activity: ApiResult<Map<String, Long>>,
        val counts: ApiResult<Map<String, AdGuardCounts>>,
        val protocol: ApiResult<String?>,
        val servers: ApiResult<List<AdGuardServer>>,
        val accountOn: ApiResult<Boolean?>?,
        val requests: ApiResult<AdGuardUsage?>,
    ) {
        val goneDevice: Boolean get() = detail.adGuardProblem() == AdGuardProblem.NotFound
    }

    /** Forget everything kept for the previous account or device. The phone setting stays: it isn't theirs. */
    private fun reset() {
        loadJob?.cancel()
        writeJob?.cancel()
        profileJob?.cancel()
        profile = null
        loadedFor = null
        _state.update { AdGuardDeviceUiState(phone = it.phone, applyingPhone = it.applyingPhone) }
    }

    private fun updateEdit(change: (AdGuardDeviceEdit) -> AdGuardDeviceEdit?) {
        val edit = _state.value.edit ?: return
        if (edit.submitting) return
        change(edit)?.let { changed -> _state.update { it.copy(edit = changed) } }
    }

    private fun fail(result: ApiResult<*>) {
        if (result.adGuardProblem() == AdGuardProblem.Expired) return signedOut()
        _state.update { it.copy(notice = AdGuardDeviceNotice.Failed(result.actionError())) }
    }

    /** The token authenticator already signed the account out (CLAUDE.md §11): the page offers "Sign in". */
    private fun signedOut() = _state.update {
        it.copy(edit = null, confirmingRemove = false, error = AdGuardLoadError.SignedOut)
    }

    private fun failed(edit: AdGuardDeviceEdit, result: ApiResult<*>): AdGuardDeviceEdit {
        val error = result.actionError()
        return when (edit) {
            is AdGuardDeviceEdit.Name -> edit.copy(submitting = false, failure = error)
            is AdGuardDeviceEdit.Type -> edit.copy(submitting = false, failure = error)
            is AdGuardDeviceEdit.Server -> edit.copy(submitting = false, failure = error)
        }
    }

    private fun AdGuardDeviceEdit.submitting(value: Boolean): AdGuardDeviceEdit = when (this) {
        is AdGuardDeviceEdit.Name -> copy(submitting = value, failure = null)
        is AdGuardDeviceEdit.Type -> copy(submitting = value, failure = null)
        is AdGuardDeviceEdit.Server -> copy(submitting = value, failure = null)
    }

    private fun AdGuardDeviceChange.isShownBy(device: AdGuardDevice): Boolean =
        when (this) {
            is AdGuardDeviceChange.Name -> device.name == name
            is AdGuardDeviceChange.Type -> device.type == type
            is AdGuardDeviceChange.Server -> device.serverId == serverId
        }

    private fun AdGuardDeviceDetail.withProtection(enabled: Boolean?) =
        copy(device = device.copy(protectionEnabled = enabled))

    private fun ApiResult<*>.actionError(): AdGuardDeviceActionError = when (val problem = adGuardProblem()) {
        AdGuardProblem.Offline -> AdGuardDeviceActionError.Offline
        AdGuardProblem.Expired, AdGuardProblem.Forbidden, AdGuardProblem.PlanRequired ->
            AdGuardDeviceActionError.NotAllowed
        AdGuardProblem.NotFound -> AdGuardDeviceActionError.Gone
        AdGuardProblem.TooManyRequests -> AdGuardDeviceActionError.TooManyRequests
        is AdGuardProblem.Invalid ->
            if ("name" in problem.fields) AdGuardDeviceActionError.NameRefused else AdGuardDeviceActionError.Unknown
        is AdGuardProblem.LimitReached, AdGuardProblem.Unknown, null -> AdGuardDeviceActionError.Unknown
    }

    private fun loadError(result: ApiResult<*>): AdGuardLoadError? = when (result.adGuardProblem()) {
        null, AdGuardProblem.NotFound -> null
        AdGuardProblem.Offline -> AdGuardLoadError.Offline
        AdGuardProblem.Expired, AdGuardProblem.Forbidden -> AdGuardLoadError.SignedOut
        else -> AdGuardLoadError.Unknown
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "AdGuardDeviceViewModel needs the Application"
                }
                // As the other ViewModels that write Private DNS do (SettingsViewModel, OnboardingViewModel).
                val dns = DnsRepository(application)
                AdGuardDeviceViewModel(
                    accounts = AccountRepositories.getInstance(application),
                    calls = object : AdGuardDevicePageCalls {
                        override suspend fun detail(account: AccountId, deviceId: String) =
                            ApiClient.adGuardApiFor(account).deviceDetail(deviceId)

                        override suspend fun dedicatedAddresses(account: AccountId, deviceId: String) =
                            ApiClient.adGuardApiFor(account).dedicatedAddresses(deviceId)

                        override suspend fun lastActivity(account: AccountId) =
                            ApiClient.adGuardApiFor(account).deviceLastActivity(serverId = null)

                        override suspend fun counts(account: AccountId) =
                            ApiClient.adGuardApiFor(account).deviceCounts(AdGuardStatsSpan.Hours24)

                        override suspend fun lastProtocol(account: AccountId, deviceId: String) =
                            ApiClient.adGuardApiFor(account).lastProtocol(deviceId)

                        override suspend fun servers(account: AccountId) =
                            ApiClient.adGuardApiFor(account).allServers()

                        override suspend fun requestUsage(account: AccountId) = ApiClient.adGuardApiFor(account).requestUsage()

                        override suspend fun isAccountProtected(account: AccountId) =
                            ApiClient.adGuardWebApiFor(account).isAccountProtected()

                        override suspend fun setProtection(account: AccountId, deviceId: String, enabled: Boolean) =
                            ApiClient.adGuardApiFor(account).setDeviceProtection(deviceId, enabled)

                        override suspend fun setDohPasswordOnly(account: AccountId, deviceId: String, only: Boolean) =
                            ApiClient.adGuardApiFor(account).setDohPasswordOnly(deviceId, only)

                        override suspend fun enableDohPassword(account: AccountId, deviceId: String) =
                            ApiClient.adGuardApiFor(account).turnDohPasswordOn(deviceId)

                        override suspend fun disableDohPassword(account: AccountId, deviceId: String) =
                            ApiClient.adGuardApiFor(account).turnDohPasswordOff(deviceId)

                        override suspend fun resetDohPassword(account: AccountId, deviceId: String) =
                            ApiClient.adGuardApiFor(account).renewDohPassword(deviceId)

                        override suspend fun appleProfile(account: AccountId, deviceId: String) =
                            ApiClient.adGuardApiFor(account).appleProfile(deviceId)

                        override suspend fun change(account: AccountId, deviceId: String, change: AdGuardDeviceChange) =
                            ApiClient.adGuardApiFor(account).changeDevice(deviceId, change)

                        override suspend fun remove(account: AccountId, deviceId: String) =
                            ApiClient.adGuardApiFor(account).removeDevice(deviceId)

                        override suspend fun gate(account: AccountId, serverId: String, website: Boolean) =
                            productionGate(account, serverId, website)
                    },
                    phoneSetting = adGuardPhoneSettings(ProviderSelectionRepositories.getInstance(application)),
                    phoneDns = AdGuardPhoneDnsWriter { host ->
                        dns.changeEnhancedSelection(DnsProviderCatalog.ADGUARD_ACCOUNT, host.ascii)
                    },
                    files = AndroidAdGuardDocuments(application),
                    apiHost = ADGUARD_API_HOST,
                )
            }
        }
    }
}
