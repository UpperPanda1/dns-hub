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
import org.rafee_m.dnshub.domain.adguard.AdGuardPhoneFate
import org.rafee_m.dnshub.domain.adguard.AdGuardProblem
import org.rafee_m.dnshub.domain.adguard.AdGuardServerDevice
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan
import org.rafee_m.dnshub.domain.adguard.adGuardNameError
import org.rafee_m.dnshub.domain.adguard.adGuardProblem
import org.rafee_m.dnshub.domain.adguard.cleanAdGuardName
import org.rafee_m.dnshub.domain.adguard.movingCutsOff
import org.rafee_m.dnshub.domain.adguard.serverDeletion

/**
 * Settings → Server (screens design §7.4, plan 2026-12-25-adguard-servers): choose the server to configure, see each server's numbers,
 * create, rename and delete.
 *
 * **Battery and speed:** nothing loads until the page opens ([open]); then the servers, all devices, the numbers and the plan's limit
 * are asked **at the same time**. Opening it again shows what is kept and reads again quietly. No polling.
 *
 * **Changes** run one at a time, and the list read right after each decides what became of it: AdGuard also answers 200 to a change that
 * did nothing, and an answer can get lost on the way although the change was made.
 *
 * **Deleting** asks first, and only from a fresh read, because of two things AdGuard doesn't say (live 2026-12-25). Devices that were added
 * by a link are deleted with their server, and their link goes on answering without any filtering: the question names them. And devices
 * that AdGuard moves itself end up unfiltered too, although it shows them as protected: so the app moves them, checks that none is left,
 * and only then deletes the server. If this phone moves along, the settings of its new server are read too (`movingCutsOff`).
 *
 * Every answer is checked against the account it was asked for; another account closes the dialog and forgets everything.
 *
 * @param phoneSetting the phone's Private DNS setting, as it changes.
 * @param writes the app's one set of locks for changes to a server: no change to its settings is on its way while it is deleted.
 * @param apiHost where the app's own requests to AdGuard go; a server that refuses it can't be repaired from this phone.
 */
class AdGuardServersViewModel(
    private val accounts: AccountRepository,
    private val calls: AdGuardServersCalls,
    phoneSetting: Flow<AdGuardPhoneSetting>,
    private val writes: AdGuardServerWrites,
    private val apiHost: String,
) : ViewModel() {

    private val _state = MutableStateFlow(AdGuardServersUiState())
    val state: StateFlow<AdGuardServersUiState> = _state.asStateFlow()

    private var loadedFor: AccountId? = null
    private var loadJob: Job? = null

    /** [loadJob] reads everything, not only a period's numbers. */
    private var readingAll = false

    /** What the open dialog is reading or writing. */
    private var dialogJob: Job? = null

    /** The hostname of the AdGuard device this phone is set to; `null` with another provider. */
    private var phoneHost: String? = null

    init {
        viewModelScope.launch {
            phoneSetting.collect { phone -> phoneHost = phone.savedHost.takeIf { phone.providerIsAdGuardAccount } }
        }
        viewModelScope.launch {
            accounts.active.collect { account ->
                if (loadedFor != null && account.key() != loadedFor) reset()
                _state.update { it.copy(account = account.takeIf { account.key() != null }) }
            }
        }
    }

    /** Called when the page appears. */
    fun open() {
        val account = accounts.active.value
        val key = account.key()
        if (key == null) {
            reset()
            _state.update { it.copy(account = null) }
            return
        }
        if (key != loadedFor) reset()
        loadedFor = key
        _state.update { it.copy(account = account) }
        if (!busy()) load(key)
    }

    /** Pull-to-refresh, and "Retry". */
    fun refresh() {
        val key = loadedFor ?: return
        if (_state.value.refreshing || busy()) return
        _state.update { it.copy(refreshing = it.servers.isNotEmpty()) }
        load(key)
    }

    fun setSpan(span: AdGuardStatsSpan) {
        val key = loadedFor ?: return
        if (span == _state.value.span) return
        _state.update { it.copy(span = span, outdated = it.counts != null) }
        // A full read on its way would be cancelled for good: then everything is read again.
        val all = loadJob?.isActive == true && readingAll
        if (all || _state.value.error != null) load(key) else loadCounts(key, span)
    }

    /** Makes [server] the one Settings, Stats and Logs are about. Never touches the phone's Private DNS (S2). */
    fun select(server: AdGuardServer) {
        val key = loadedFor ?: return
        viewModelScope.launch { accounts.setProfile(key, server.id, server.name) }
    }

    // --- create and rename ---

    fun startCreating() {
        val shown = _state.value
        if (loadedFor == null || shown.dialog != null || shown.servers.isEmpty()) return
        val dialog = if (shown.limitReached) AdGuardServersDialog.LimitReached else AdGuardServersDialog.Name(server = null, text = "")
        _state.update { it.copy(dialog = dialog, notice = null) }
    }

    fun startRenaming(server: AdGuardServer) {
        if (loadedFor == null || _state.value.dialog != null) return
        _state.update { it.copy(dialog = AdGuardServersDialog.Name(server, server.name), notice = null) }
    }

    fun setName(text: String) = updateName { if (it.submitting) it else it.copy(text = text, error = null, failure = null) }

    fun confirmName() {
        val key = loadedFor ?: return
        val dialog = _state.value.dialog as? AdGuardServersDialog.Name ?: return
        if (dialog.submitting) return
        val name = cleanAdGuardName(dialog.text)
        val error = adGuardNameError(name)
        when {
            error != null -> updateName { it.copy(error = error) }
            name == dialog.server?.name -> dismiss()
            else -> {
                updateName { it.copy(submitting = true, failure = null) }
                loadJob?.cancel()
                dialogJob = viewModelScope.launch {
                    if (dialog.server == null) create(key, name) else rename(key, dialog.server, name)
                }
            }
        }
    }

    private suspend fun create(key: AccountId, name: String) {
        val before = _state.value.servers.map { it.id }.toSet()
        val result = calls.create(key, name)
        val list = calls.servers(key).valueOrNull()
        if (loadedFor != key) return
        val answered = result.valueOrNull()
        val created = when {
            list == null -> answered
            answered != null -> list.firstOrNull { it.id == answered.id }
            // The answer got lost: a server that wasn't there before, with this name, is the new one.
            else -> list.firstOrNull { it.id !in before && it.name == name }
        }
        when {
            created != null -> done(key, AdGuardServersNotice.Created(created), list ?: (_state.value.servers + created))
            list == null && !result.wasNeverSent() && result is ApiResult.NetworkFailure -> done(key, AdGuardServersNotice.Unsure, null)
            result.adGuardProblem() is AdGuardProblem.LimitReached ->
                _state.update { it.copy(dialog = AdGuardServersDialog.LimitReached, servers = list ?: it.servers) }
            else -> failName(key, result)
        }
    }

    private suspend fun rename(key: AccountId, server: AdGuardServer, name: String) {
        val chosen = accounts.chosenServer(key)
        val (result, list) = writes.run(key, server.id) { calls.rename(key, server.id, name) to calls.servers(key).valueOrNull() }
        if (loadedFor != key) return
        val stored = list?.firstOrNull { it.id == server.id }?.name
        when {
            // Another name than before is a change too, should AdGuard store it in a form of its own.
            stored == name || (result is ApiResult.Success && stored != null && stored != server.name) -> {
                if (chosen?.id == server.id) accounts.replaceProfile(key, chosen.id, chosen.name, server.id, stored)
                done(key, AdGuardServersNotice.Saved, list)
            }
            list == null && !result.wasNeverSent() && result.mayHaveHappened() -> done(key, AdGuardServersNotice.Unsure, null)
            else -> failName(key, result)
        }
    }

    // --- delete ---

    fun askDelete(server: AdGuardServer) {
        val key = loadedFor ?: return
        val shown = _state.value
        if (shown.dialog != null || !shown.canDelete(server)) return
        _state.update { it.copy(dialog = AdGuardServersDialog.Delete(server), notice = null) }
        readDeletion(key, server)
    }

    /** "Try again" in the question, after the devices couldn't be read. */
    fun retryDelete() {
        val key = loadedFor ?: return
        val dialog = _state.value.dialog as? AdGuardServersDialog.Delete ?: return
        if (!dialog.readFailed) return
        updateDelete { it.copy(reading = true) }
        readDeletion(key, dialog.server)
    }

    private fun readDeletion(key: AccountId, server: AdGuardServer) {
        dialogJob = viewModelScope.launch {
            val (servers, devices) = coroutineScope {
                val servers = async { calls.servers(key) }
                val devices = async { calls.devices(key) }
                servers.await() to devices.await()
            }
            if (loadedFor != key) return@launch
            val list = servers.valueOrNull()
            val target = list?.firstOrNull { it.isDefault }
            val found = devices.valueOrNull()
            when {
                servers.adGuardProblem() == AdGuardProblem.Expired -> signedOut()
                list == null || target == null || found == null -> updateDelete { it.copy(reading = false) }
                // Deleted on the website or another phone while the question was opening.
                list.none { it.id == server.id } -> deleted(key, server, target, list)
                else -> {
                    val deletion = serverDeletion(server.id, found.map { it.toServerDevice() }, phoneHost)
                    val targets = list.filterNot { it.id == server.id }
                    // Read again after a failure: the user's choice stays.
                    val before = (_state.value.dialog as? AdGuardServersDialog.Delete)?.moveTo
                    val moveTo = targets.firstOrNull { it.id == before?.id } ?: target
                    val cutsOff = deletion.phone == AdGuardPhoneFate.Moves && mayCutOff(key, server, moveTo)
                    updateDelete {
                        it.copy(
                            reading = false,
                            deletion = deletion,
                            targets = targets,
                            moveTo = moveTo,
                            mayCutOff = cutsOff,
                        )
                    }
                }
            }
        }
    }

    /** Where the devices go. If this phone is one of them, what the new server refuses is read first. */
    fun setMoveTo(serverId: String) {
        val key = loadedFor ?: return
        val dialog = _state.value.dialog as? AdGuardServersDialog.Delete ?: return
        val target = dialog.targets.firstOrNull { it.id == serverId } ?: return
        if (!dialog.canChoose || target.id == dialog.moveTo?.id) return
        dialogJob?.cancel()
        val moves = dialog.deletion?.phone == AdGuardPhoneFate.Moves
        updateDelete { it.copy(moveTo = target, reading = moves, mayCutOff = false, failure = null) }
        if (!moves) return
        dialogJob = viewModelScope.launch {
            val cutsOff = mayCutOff(key, dialog.server, target)
            if (loadedFor == key) updateDelete { it.copy(reading = false, mayCutOff = cutsOff) }
        }
    }

    private suspend fun mayCutOff(key: AccountId, from: AdGuardServer, to: AdGuardServer): Boolean = coroutineScope {
        val website = accounts.account(key)?.hasAdGuardWebApi == true
        val before = async { calls.gate(key, from.id, website).valueOrNull() }
        val after = async { calls.gate(key, to.id, website).valueOrNull() }
        movingCutsOff(before.await(), after.await(), apiHost)
    }

    fun confirmDelete() {
        val key = loadedFor ?: return
        val dialog = _state.value.dialog as? AdGuardServersDialog.Delete ?: return
        val target = dialog.moveTo ?: return
        if (!dialog.canConfirm) return
        updateDelete { it.copy(submitting = true, failure = null) }
        loadJob?.cancel()
        val server = dialog.server
        dialogJob = viewModelScope.launch {
            val attempt = Attempt()
            val list = writes.run(key, server.id) {
                moveDevices(key, server.id, target.id, dialog.deletion?.lost.orEmpty(), attempt)
                if (attempt.failure == null) {
                    attempt.deleted = calls.delete(key, server.id)
                    calls.servers(key).valueOrNull()
                } else {
                    null
                }
            }
            if (loadedFor != key) return@launch
            val result = attempt.deleted
            when {
                attempt.expired || result?.adGuardProblem() == AdGuardProblem.Expired -> signedOut()
                result == null -> failDelete(key, dialog, attempt, attempt.failure ?: AdGuardServerDeleteFailure.Changed)
                list != null && list.none { it.id == server.id } -> deleted(key, server, target, list)
                list == null && result.mayHaveHappened() && !result.wasNeverSent() -> done(key, AdGuardServersNotice.Unsure, null)
                else -> failDelete(key, dialog, attempt, AdGuardServerDeleteFailure.NotDeleted(result.settingsWriteError()))
            }
        }
    }

    /** What happened between "Delete" and the end, for the words afterwards. */
    private class Attempt {
        val moved = mutableListOf<AdGuardDevice>()

        /** Why the server must not be deleted. */
        var failure: AdGuardServerDeleteFailure? = null
        var expired = false

        /** The answer to the deletion itself; `null` when it was never asked for. */
        var deleted: ApiResult<Unit>? = null
    }

    /**
     * Moves every device that can be moved from [from] to [to], one after the other. Without a failure only once a read shows none left
     * there: a device could have been added while the others were moved, and a 200 alone proves nothing.
     *
     * @param named the devices added by a link that the question named. Another one stops everything: it would go online unfiltered
     *   without a word.
     */
    private suspend fun moveDevices(key: AccountId, from: String, to: String, named: List<String>, attempt: Attempt) {
        repeat(MOVE_ROUNDS) {
            val read = calls.devices(key)
            val devices = read.valueOrNull() ?: return attempt.stop(read)
            val (byLink, left) = devices.filter { it.serverId == from }.partition { it.addedByLink }
            if (byLink.any { it.name !in named }) {
                attempt.failure = AdGuardServerDeleteFailure.Changed
                return
            }
            if (left.isEmpty()) return
            left.forEach { device ->
                val result = calls.move(key, device.id, to)
                // Removed elsewhere meanwhile is as good as moved; the next read decides anyway.
                if (result !is ApiResult.Success && result.adGuardProblem() != AdGuardProblem.NotFound) return attempt.stop(result)
                if (result is ApiResult.Success && attempt.moved.none { it.id == device.id }) attempt.moved += device
            }
        }
        attempt.failure = AdGuardServerDeleteFailure.NotMoved(AdGuardSettingWriteError.Unknown)
    }

    private fun Attempt.stop(result: ApiResult<*>) {
        expired = result.adGuardProblem() == AdGuardProblem.Expired
        failure = AdGuardServerDeleteFailure.NotMoved(result.settingsWriteError())
    }

    /** The question stays open and is read again: devices may have been moved, or new ones added, so the old answer no longer counts. */
    private fun failDelete(key: AccountId, asked: AdGuardServersDialog.Delete, attempt: Attempt, failure: AdGuardServerDeleteFailure) {
        val moved = attempt.moved.takeIf { it.isNotEmpty() }?.let { devices ->
            AdGuardAlreadyMoved(
                names = devices.map { it.name },
                server = asked.moveTo?.name.orEmpty(),
                withPhone = devices.any { device -> phoneHost?.equals(device.privateDnsHost?.ascii, ignoreCase = true) == true },
                mayCutOff = asked.mayCutOff,
            )
        }
        updateDelete {
            it.copy(submitting = false, reading = true, deletion = null, failure = failure, alreadyMoved = it.alreadyMoved + listOfNotNull(moved))
        }
        load(key)
        readDeletion(key, asked.server)
    }

    private suspend fun deleted(key: AccountId, server: AdGuardServer, target: AdGuardServer, list: List<AdGuardServer>) {
        val chosen = accounts.chosenServer(key)
        val replaced = chosen?.id == server.id && accounts.replaceProfile(key, chosen.id, chosen.name, target.id, target.name)
        done(key, AdGuardServersNotice.Deleted(server.name, nowConfigured = target.name.takeIf { replaced }), list)
    }

    // --- both ---

    /** Closes the dialog; ignored while AdGuard is being asked, so the answer can't be lost. */
    fun dismiss() {
        val submitting = when (val dialog = _state.value.dialog) {
            is AdGuardServersDialog.Name -> dialog.submitting
            is AdGuardServersDialog.Delete -> dialog.submitting
            AdGuardServersDialog.LimitReached, null -> false
        }
        if (submitting) return
        dialogJob?.cancel()
        _state.update { it.copy(dialog = null) }
    }

    /** "Configure" in the message about a new server. */
    fun configureCreated() {
        val created = _state.value.notice as? AdGuardServersNotice.Created ?: return
        consumeNotice()
        select(created.server)
    }

    /** After the page showed the message. */
    fun consumeNotice() = _state.update { it.copy(notice = null) }

    /** The dialog closes with a message, [list] shows at once, and everything else is read again. */
    private fun done(key: AccountId, notice: AdGuardServersNotice, list: List<AdGuardServer>?) {
        if (loadedFor != key) return
        _state.update { it.copy(dialog = null, notice = notice, servers = list ?: it.servers) }
        load(key)
    }

    private fun failName(key: AccountId, result: ApiResult<*>) {
        if (result.adGuardProblem() == AdGuardProblem.Expired) return signedOut()
        updateName { it.copy(submitting = false, failure = result.settingsWriteError()) }
        load(key)
    }

    /** AdGuard took it, or the answer got lost: it may have happened. A refusal didn't. */
    private fun ApiResult<*>.mayHaveHappened(): Boolean = this !is ApiResult.ServerFailure

    /** The token authenticator already signed the account out (CLAUDE.md §11): the page offers "Sign in". */
    private fun signedOut() = _state.update { it.copy(dialog = null, error = AdGuardLoadError.SignedOut) }

    private fun busy(): Boolean = when (val dialog = _state.value.dialog) {
        is AdGuardServersDialog.Name -> dialog.submitting
        is AdGuardServersDialog.Delete -> dialog.submitting
        AdGuardServersDialog.LimitReached, null -> false
    }

    private fun updateName(change: (AdGuardServersDialog.Name) -> AdGuardServersDialog) =
        _state.update { state -> (state.dialog as? AdGuardServersDialog.Name)?.let { state.copy(dialog = change(it)) } ?: state }

    private fun updateDelete(change: (AdGuardServersDialog.Delete) -> AdGuardServersDialog) =
        _state.update { state -> (state.dialog as? AdGuardServersDialog.Delete)?.let { state.copy(dialog = change(it)) } ?: state }

    // --- reading ---

    private fun load(key: AccountId) {
        loadJob?.cancel()
        val span = _state.value.span
        val chosen = accounts.chosenServer(key)
        _state.update { it.copy(loading = it.servers.isEmpty(), error = null) }
        readingAll = true
        loadJob = viewModelScope.launch {
            coroutineScope {
                val servers = async { calls.servers(key) }
                val devices = async { calls.devices(key).valueOrNull() }
                val counts = async { calls.counts(key, span).valueOrNull() }
                val usage = async { calls.usage(key).valueOrNull() }

                val list = servers.await()
                list.valueOrNull()?.let { followChosen(key, chosen, it) }
                val newDevices = devices.await()
                val newCounts = counts.await()
                val newUsage = usage.await()
                if (loadedFor != key) return@coroutineScope
                _state.update { state ->
                    state.copy(
                        servers = list.valueOrNull() ?: state.servers,
                        devices = newDevices ?: state.devices,
                        // Numbers of another period must not stand under this one's name.
                        counts = newCounts ?: state.counts.takeUnless { state.outdated },
                        outdated = false,
                        usage = newUsage ?: state.usage,
                        loading = false,
                        refreshing = false,
                        error = list.adGuardProblem()?.let { list.settingsLoadError() ?: AdGuardLoadError.Unknown },
                    )
                }
            }
        }
    }

    /** The change and its message belong together: another period cancels this read, and nobody would learn of the new server. */
    private suspend fun followChosen(key: AccountId, atStart: AdGuardChosen?, list: List<AdGuardServer>) = withContext(NonCancellable) {
        val gone = accounts.checkChosenServer(key, atStart, list) as? AdGuardChosenServer.Gone
        if (gone != null && loadedFor == key) _state.update { it.copy(notice = AdGuardServersNotice.ChosenGone(gone.fallbackName)) }
    }

    private fun loadCounts(key: AccountId, span: AdGuardStatsSpan) {
        loadJob?.cancel()
        readingAll = false
        loadJob = viewModelScope.launch {
            val counts = calls.counts(key, span).valueOrNull()
            if (loadedFor == key) _state.update { it.copy(counts = counts, outdated = false, refreshing = false) }
        }
    }

    private fun <T> ApiResult<T>.valueOrNull(): T? = (this as? ApiResult.Success)?.value

    private fun AdGuardDevice.toServerDevice() = AdGuardServerDevice(name, privateDnsHost?.ascii, serverId)

    /** Forget everything of the previous account. The period stays, it is the user's way of reading. */
    private fun reset() {
        loadJob?.cancel()
        dialogJob?.cancel()
        loadedFor = null
        _state.update { AdGuardServersUiState(account = it.account, span = it.span) }
    }

    private fun Account?.key(): AccountId? = this?.takeIf { it.service == DnsService.ADGUARD && it.signedIn }?.id

    companion object {
        /** Read and move, read again and move what came in between, read once more. */
        private const val MOVE_ROUNDS = 3

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "AdGuardServersViewModel needs the Application"
                }
                AdGuardServersViewModel(
                    accounts = AccountRepositories.getInstance(application),
                    calls = productionServersCalls(),
                    phoneSetting = adGuardPhoneSettings(ProviderSelectionRepositories.getInstance(application)),
                    writes = ApiClient.adGuardServerWrites,
                    apiHost = ADGUARD_API_HOST,
                )
            }
        }
    }
}
