package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountOverview
import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountSettings
import org.rafee_m.dnshub.data.adguard.account.AdGuardServer
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.network.ADGUARD_API_HOST
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.data.provider.ProviderSelectionRepositories
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardChosen
import org.rafee_m.dnshub.domain.adguard.AdGuardChosenServer
import org.rafee_m.dnshub.domain.adguard.AdGuardHomeTotals
import org.rafee_m.dnshub.domain.adguard.AdGuardKeeping
import org.rafee_m.dnshub.domain.adguard.AdGuardLogFilter
import org.rafee_m.dnshub.domain.adguard.AdGuardLogServers
import org.rafee_m.dnshub.domain.adguard.AdGuardMonth
import org.rafee_m.dnshub.domain.adguard.AdGuardProtectionChange
import org.rafee_m.dnshub.domain.adguard.AdGuardProtectionTarget
import org.rafee_m.dnshub.domain.adguard.AdGuardRequestLimit
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsPick
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan
import org.rafee_m.dnshub.domain.adguard.adGuardRequestLimit
import org.rafee_m.dnshub.domain.adguard.forStatsPick
import org.rafee_m.dnshub.domain.adguard.protectionAfterChange
import org.rafee_m.dnshub.domain.adguard.protectionCutsOff
import org.rafee_m.dnshub.domain.adguard.requestsStartAgain
import org.rafee_m.dnshub.domain.adguard.within

/** How long Home's answers count as current. */
private const val FRESH_MILLIS = 5 * 60_000L

/**
 * Home's part of the active AdGuard account (plan 2026-12-24-adguard-home, Task 3): is this phone protected, the plan's usage, the
 * account's requests with the change, and every server with its numbers.
 *
 * **Battery and speed:** Home opens at every start of the app, often only to flip the switch. So its answers are kept for five
 * minutes; only a visit to Settings, where they can change, makes them old at once. All reads start together and arrive as one
 * change on screen. No polling.
 *
 * **Changing protection** (plan 2026-12-24-adguard-home-switches, Task 2): one change at a time, only on a tap, and AdGuard is asked
 * again right after it: its answer to the change alone proves nothing. A read on its way when a change starts is dropped, because it
 * could bring an answer from before; everything is read once more after the change.
 *
 * @param phoneSetting the phone's Private DNS setting, as it changes.
 * @param writes the app's one set of locks for changes to a server, shared with its settings pages.
 * @param clock injected so tests decide what time it is.
 */
class AdGuardHomeViewModel(
    private val accounts: AccountRepository,
    private val calls: AdGuardHomeCalls,
    phoneSetting: Flow<AdGuardPhoneSetting>,
    private val writes: AdGuardServerWrites,
    private val apiHost: String,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    // The account from the start: Home would otherwise first appear without this part and then jump.
    private val _state = MutableStateFlow(AdGuardHomeUiState(account = accounts.active.value?.takeIf { it.key() != null }))
    val state: StateFlow<AdGuardHomeUiState> = _state.asStateFlow()

    /** The account the kept answers belong to. */
    private var loadedFor: AccountId? = null
    private var readAt = 0L

    /** Something may have changed since [readAt], whatever the time. */
    private var stale = false
    private var readJob: Job? = null

    /** [readJob] reads everything, not only a period's numbers. */
    private var readingAll = false
    private var websiteBroken = false
    private var writeJob: Job? = null

    /** Something was to be read while a change was under way. */
    private var readAfterChange = false

    init {
        viewModelScope.launch {
            phoneSetting.collect { phone -> _state.update { it.copy(phone = phone) } }
        }
        viewModelScope.launch {
            accounts.active.collect { account ->
                if (loadedFor != null && account.key() != loadedFor) reset()
                _state.update { it.copy(account = account.takeIf { account.key() != null }) }
            }
        }
    }

    /**
     * Called when Home appears and when the app comes back to it.
     *
     * @param changed the user was in Settings since: servers, devices and switches may be different now.
     */
    fun open(changed: Boolean = false) {
        val account = accounts.active.value
        val key = account.key()
        if (key == null) {
            reset()
            _state.update { it.copy(account = null) }
            return
        }
        if (key != loadedFor) {
            reset()
            loadedFor = key
            _state.update { it.copy(account = account) }
            read(all = true)
            return
        }
        // Its switch may have been changed again there: neither the message nor its undo would be true any more.
        if (changed) consumeNotice()
        val reading = readJob?.isActive == true
        // A clock that was set back gives a negative age, which is no reason to keep old answers.
        val old = clock() - readAt !in 0 until FRESH_MILLIS
        if (changed || stale || (!reading && (old || _state.value.error != null))) read(all = true)
    }

    /** The website was opened from here, where the same switches are: what is kept may be wrong when the user comes back. */
    fun websiteOpened() {
        stale = true
    }

    /** Pull-to-refresh, and "Retry". */
    fun refresh() {
        if (loadedFor == null) return
        // With nothing on screen the first read's spinner says it already.
        _state.update { it.copy(refreshing = it.totals != null || it.servers != null) }
        if (readJob?.isActive != true || !readingAll) read(all = true)
    }

    fun setSpan(span: AdGuardStatsSpan) {
        if (span == _state.value.span) return
        _state.update { it.copy(span = span, outdated = it.totals != null || it.counts != null) }
        // What is missing or on its way is read too, or this would cancel it for good.
        read(all = _state.value.error != null || (readJob?.isActive == true && readingAll))
    }

    /** Makes [server] the one Settings, Stats and Logs are about. Never touches the phone's Private DNS (S2). */
    fun configure(server: AdGuardServer) {
        val key = loadedFor ?: return
        viewModelScope.launch { accounts.setProfile(key, server.id, server.name) }
    }

    /** The servers behind a number, as Stats and Logs name them; [server] `null` for the whole account. */
    fun serversOf(server: AdGuardServer?): AdGuardLogServers = when (server?.id) {
        null -> AdGuardLogServers.All
        _state.value.account?.profileId -> AdGuardLogServers.Current
        else -> AdGuardLogServers.Some(mapOf(server.id to server.name))
    }

    /** The log's filter for the requests behind a number; `null` while that number is still of the period before. */
    fun logFilter(blocked: Boolean, server: AdGuardServer?): AdGuardLogFilter? = _state.value.takeUnless { it.outdated }?.let { state ->
        AdGuardLogFilter(servers = serversOf(server)).forStatsPick(
            pick = if (blocked) AdGuardStatsPick.Blocked else AdGuardStatsPick.All,
            span = state.span,
            websiteLog = state.account?.hasAdGuardWebApi == true,
            // The servers' numbers count since the same full hour as the account's.
            sinceMillis = state.totals?.stats?.sinceMillis,
        )
    }

    // --- changing protection ---

    /** A tap on a switch, or on "Enable protection". Switching the whole account off only opens the question. */
    fun setProtection(target: AdGuardProtectionTarget, on: Boolean) {
        val shown = _state.value
        if (loadedFor == null || shown.saving != null) return
        // Unknown (`null`) can't be changed: the user wouldn't know what they are changing.
        if (shown.protectionOf(target) != !on) return
        if (target == AdGuardProtectionTarget.Account && !on) {
            _state.update { it.copy(askingAccountOff = true) }
        } else {
            change(AdGuardProtectionChange(target, on), canUndo = target is AdGuardProtectionTarget.Server && !on)
        }
    }

    fun confirmAccountOff() {
        val asked = _state.value.askingAccountOff
        dismissAccountOff()
        // Asked again because a read may have found it switched off, or unknown, while the question was open.
        if (asked && _state.value.accountOn == true && _state.value.saving == null) {
            change(AdGuardProtectionChange(AdGuardProtectionTarget.Account, on = false), canUndo = false)
        }
    }

    fun confirmLockout() {
        val asked = _state.value.askingLockout ?: return
        dismissLockout()
        // Asked again because a read may have changed it while the question was open.
        if (_state.value.saving == null && _state.value.protectionOf(asked.change.target) == false) send(asked.change, canUndo = false)
    }

    fun dismissLockout() = _state.update { it.copy(askingLockout = null) }

    fun dismissAccountOff() = _state.update { it.copy(askingAccountOff = false) }

    /** Takes back the change the message on screen is about. */
    fun undo() {
        val done = _state.value.notice as? AdGuardProtectionNotice.Changed ?: return
        consumeNotice()
        if (done.canUndo && _state.value.saving == null) change(done.change.copy(on = !done.change.on), canUndo = false)
    }

    fun consumeNotice() = _state.update { it.copy(notice = null) }

    /** Every change goes through here, Undo included, so that none forgets to look. */
    private fun change(change: AdGuardProtectionChange, canUndo: Boolean) {
        if (!change.on) return send(change, canUndo)
        when (val behind = _state.value.phoneBehind(change.target)) {
            AdGuardPhoneBehind.NoServer -> send(change, canUndo)
            is AdGuardPhoneBehind.Server -> lookFirst(change, behind.id, canUndo)
            AdGuardPhoneBehind.Unknown -> _state.update { it.copy(askingLockout = AdGuardProtectionQuestion(change, certain = false), notice = null) }
        }
    }

    /**
     * Protection wakes the user rules of this phone's server. If one of them blocks AdGuard's own address, the app couldn't take the change
     * back, so the user is asked. The switch shows the change meanwhile, as if it were under way.
     */
    private fun lookFirst(change: AdGuardProtectionChange, serverId: String, canUndo: Boolean) {
        val key = loadedFor ?: return
        _state.update { it.copy(saving = change, notice = null) }
        writeJob = viewModelScope.launch {
            // Under the lock: the rules may be being saved on another page.
            val read = writes.run(key, serverId) { calls.gate(key, serverId, website()) }
            val gate = read.valueOrNull()
            // Without any connection the change can't be sent either, and says so.
            if (read.wasNeverSent() || !protectionCutsOff(gate, apiHost)) return@launch send(change, canUndo)
            _state.update {
                val certain = gate?.softwareBlocked != null && !it.heldBackBeside(change.target)
                val byCategory = gate?.softwareAloneBlocks(apiHost) == true
                it.copy(saving = null, askingLockout = AdGuardProtectionQuestion(change, certain, byCategory))
            }
            if (readAfterChange) read(all = true)
        }
    }

    private fun send(change: AdGuardProtectionChange, canUndo: Boolean) {
        val key = loadedFor ?: return
        val before = _state.value.protectionOf(change.target)
        // Its answer may be from before this change, and of another period than the one chosen meanwhile.
        if (readJob?.isActive == true) {
            readJob?.cancel()
            readAfterChange = true
        }
        _state.update { it.copy(saving = change, notice = null) }
        writeJob = viewModelScope.launch {
            val (result, reread) = alone(key, change.target) {
                calls.setProtection(key, change) to calls.isProtected(key, change.target).valueOrNull()
            }
            val known = if (reread == null && result.wasNeverSent()) {
                before
            } else {
                protectionAfterChange(before, change.on, accepted = result is ApiResult.Success, reread = reread)
            }
            // One switch on proves nothing alone: the others may have been turned off elsewhere since Home was read. Until they are
            // known the change counts as under way, so nothing is said twice.
            val all = if (known == true) readSwitches(key) else null
            _state.update { state ->
                val now = state.withProtection(change.target, known).let { if (all == null) it else it.withSwitches(all) }
                val noEffect = change.target != AdGuardProtectionTarget.Account && now.accountOn == false
                now.copy(
                    saving = null,
                    notice = when {
                        known == change.on ->
                            AdGuardProtectionNotice.Changed(change, now.nameOf(change.target), canUndo && !noEffect, noEffect)
                        reread == null && (known == null || result is ApiResult.Success) -> AdGuardProtectionNotice.Unsure
                        else -> AdGuardProtectionNotice.Failed(
                            error = result.settingsWriteError(),
                            offerWebsite = change.target == AdGuardProtectionTarget.Account && result !is ApiResult.NetworkFailure,
                        )
                    },
                )
            }
            if (reread == null) stale = true
            if (readAfterChange) read(all = true)
        }
    }

    /** All switches of one moment; what couldn't be read is `null`. */
    private class Switches(val servers: List<AdGuardServer>?, val devices: List<AdGuardDevice>?, settings: AdGuardAccountSettings?) {
        val accountOn: Boolean? = settings?.protected
        val keeping: AdGuardKeeping? = settings?.keeping
    }

    private suspend fun readSwitches(key: AccountId): Switches = coroutineScope {
        val servers = async { calls.servers(key) }
        val devices = async { calls.devices(key) }
        val account = async { if (website()) calls.accountSettings(key) else null }
        Switches(servers.await().valueOrNull(), devices.await().valueOrNull(), account.await().valueOrNull())
    }

    private fun AdGuardHomeUiState.withSwitches(read: Switches) = copy(
        servers = read.servers ?: servers,
        devices = read.devices ?: devices,
        keeping = read.keeping ?: keeping,
        accountOn = when {
            // "Protected" needs three switches read together: one kept from before proves nothing.
            read.accountOn == true && (read.servers == null || read.devices == null) -> null
            // Known to be off stays off until AdGuard says otherwise; known to be on doesn't outlive a failed read.
            else -> read.accountOn ?: accountOn?.takeIf { on -> !on }
        },
    )

    /** The settings pages of the same server take the same lock, so nothing comes between a change and reading it again. */
    private suspend fun <T> alone(account: AccountId, target: AdGuardProtectionTarget, block: suspend () -> T): T = when (target) {
        is AdGuardProtectionTarget.Server -> writes.run(account, target.id, block)
        AdGuardProtectionTarget.Account, is AdGuardProtectionTarget.Device -> block()
    }

    // --- reading ---

    private fun read(all: Boolean) {
        val key = loadedFor ?: return
        if (_state.value.saving != null) {
            readAfterChange = true
            return
        }
        readAfterChange = false
        readJob?.cancel()
        readingAll = all
        if (all) stale = false
        val span = _state.value.span
        val chosen = accounts.chosenServer(key)
        _state.update { it.copy(loading = it.servers == null && it.totals == null, error = null) }
        readJob = viewModelScope.launch {
            // `coroutineScope` waits for all of them and cancels them together (another account, another period).
            coroutineScope {
                val totals = async { totals(key, span) }
                val counts = async { calls.counts(key, span) }
                val servers = async { if (all) calls.servers(key) else null }
                val devices = async { if (all) calls.devices(key) else null }
                val overview = async { if (all) calls.overview(key) else null }
                val settings = async { if (all && website()) calls.accountSettings(key) else null }

                servers.await().valueOrNull()?.let { followChosen(key, chosen, it) }
                val required = listOfNotNull(servers.await(), devices.await(), totals.await(), counts.await(), overview.await())
                val error = required.firstOrNull { it !is ApiResult.Success }?.let { it.settingsLoadError() ?: AdGuardLoadError.Unknown }
                val switches = Switches(servers.await().valueOrNull(), devices.await().valueOrNull(), settings.await().valueOrNull())
                if (all && error == null) readAt = clock()
                _state.update { state ->
                    val now = if (all) state.withSwitches(switches) else state
                    now.copy(
                        // Numbers of another period must not stand under this one's name.
                        totals = totals.await().valueOrNull() ?: now.totals.takeUnless { _ -> now.outdated },
                        counts = counts.await().valueOrNull() ?: now.counts.takeUnless { _ -> now.outdated },
                        overview = overview.await().valueOrNull() ?: now.overview,
                        month = if (all) monthOf(overview.await().valueOrNull(), now.month) else now.month,
                        outdated = false,
                        loading = false,
                        refreshing = false,
                        error = error,
                    )
                }
            }
            // A period that isn't kept shows the same numbers as the longest that is, under a name that promises more. Only its numbers are missing.
            readingAll = false
            setSpan(_state.value.run { this.span.within(keeping?.statistics) })
        }
    }

    /** The change and its message belong together: another period cancels this read, and nobody would learn of the new server. */
    private suspend fun followChosen(key: AccountId, atStart: AdGuardChosen?, list: List<AdGuardServer>) = withContext(NonCancellable) {
        val gone = accounts.checkChosenServer(key, atStart, list) as? AdGuardChosenServer.Gone
        if (gone != null && loadedFor == key) _state.update { it.copy(notice = AdGuardProtectionNotice.ChosenGone(gone.fallbackName)) }
    }

    private suspend fun totals(key: AccountId, span: AdGuardStatsSpan): ApiResult<AdGuardHomeTotals> {
        // AdGuard's official last hour starts at a full hour, the website's sixty minutes ago. The numbers per server are official,
        // so the total must be too, or the servers add up to more than the account (live 2026-12-24).
        if (span != AdGuardStatsSpan.Hour1 && website() && !websiteBroken) {
            val result = calls.website(key, span)
            when (result.webFallback()) {
                AdGuardWebFallback.None -> return result
                AdGuardWebFallback.Once -> Unit
                AdGuardWebFallback.Always -> websiteBroken = true
            }
        }
        return calls.official(key, span)
    }

    /** Used up stays so until AdGuard says otherwise; that there was room doesn't outlive a failed read. As with the switches ([withSwitches]). */
    private fun monthOf(read: AdGuardAccountOverview?, before: AdGuardMonth?): AdGuardMonth? =
        read?.requests?.let { AdGuardMonth(adGuardRequestLimit(it.used, it.limit), requestsStartAgain(clock())) }
            ?: before?.takeIf { it.limit == AdGuardRequestLimit.UsedUp }

    private fun website(): Boolean = accounts.active.value?.hasAdGuardWebApi == true

    private fun <T> ApiResult<T>?.valueOrNull(): T? = (this as? ApiResult.Success)?.value

    /** Forget everything of the previous account. The period stays, it is the user's way of reading. */
    private fun reset() {
        readJob?.cancel()
        writeJob?.cancel()
        readAfterChange = false
        loadedFor = null
        readAt = 0L
        stale = false
        websiteBroken = false
        _state.update { AdGuardHomeUiState(account = it.account, span = it.span, phone = it.phone) }
    }

    private fun Account?.key(): AccountId? = this?.takeIf { it.service == DnsService.ADGUARD && it.signedIn }?.id

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "AdGuardHomeViewModel needs the Application"
                }
                AdGuardHomeViewModel(
                    accounts = AccountRepositories.getInstance(application),
                    calls = productionHomeCalls(),
                    phoneSetting = adGuardPhoneSettings(ProviderSelectionRepositories.getInstance(application)),
                    writes = ApiClient.adGuardServerWrites,
                    apiHost = ADGUARD_API_HOST,
                )
            }
        }
    }
}
