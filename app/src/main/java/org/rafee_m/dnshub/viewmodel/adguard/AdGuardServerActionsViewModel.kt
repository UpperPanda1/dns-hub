package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.google.gson.JsonObject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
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
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.settings.ADGUARD_SETTINGS_FILE_MAX
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingsFile
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingsFileProblem
import org.rafee_m.dnshub.data.adguard.settings.completeSettingsFile
import org.rafee_m.dnshub.data.adguard.settings.needsKnownIds
import org.rafee_m.dnshub.data.adguard.settings.readSettingsFile
import org.rafee_m.dnshub.data.adguard.settings.resetLosses
import org.rafee_m.dnshub.data.adguard.settings.settingsChanges
import org.rafee_m.dnshub.data.network.ADGUARD_API_HOST
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.data.provider.ProviderSelectionRepositories
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessRisk
import org.rafee_m.dnshub.domain.adguard.AdGuardImportRisk
import org.rafee_m.dnshub.domain.adguard.importRisk
import org.rafee_m.dnshub.domain.adguard.keepAdGuardOpenRule

/**
 * Settings → Server actions: save the settings of the AdGuard server being configured as a file, put such a file in force, reset the server, and
 * take the last two back (plan 2026-12-29-adguard-server-actions, Task 3; the website's *Server settings*, Actions); and remove all of its devices,
 * which can't be taken back (plan 2026-12-29-adguard-clear-and-remove, Task 3).
 *
 * Opening the page asks AdGuard nothing. Every change goes the same way, under the lock all pages share for this server: **read → is it still what
 * the question was about? → write → read again**, and the second read says what happened, not AdGuard's 200. What was read first is the way back.
 *
 * @param phoneSetting the phone's Private DNS setting, as it changes: removing the device it uses leaves the phone without any filtering.
 * @param cpu where a file is taken apart; a big one would hold up the screen on the main thread.
 */
class AdGuardServerActionsViewModel(
    private val accounts: AccountRepository,
    private val calls: AdGuardServerActionsCalls,
    private val files: AdGuardDocuments,
    private val writes: AdGuardServerWrites,
    private val apiHost: String,
    phoneSetting: Flow<AdGuardPhoneSetting>,
    private val cpu: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private data class Key(val account: AccountId, val serverId: String)

    /**
     * @param after what AdGuard had after the change; `null` when it couldn't be read.
     * @param target what an import had sent; `null` for a reset.
     */
    private class WayBack(val before: AdGuardSettingsFile, private val after: AdGuardSettingsFile?, private val target: AdGuardSettingsFile?) {
        /** Whether nobody has changed the server since: only then may it be taken back. */
        fun isUntouched(now: AdGuardSettingsFile): Boolean {
            val left = after ?: target
            // Without a read after a reset: whatever a new server doesn't have was added since.
            return if (left != null) settingsChanges(left, now).isEmpty() else resetLosses(now).isEmpty()
        }
    }

    private var shown: Key? = null
    private var wayBack: WayBack? = null

    /** The hostname of the AdGuard device this phone is set to; `null` with another provider. */
    private var phoneHost: String? = null

    private val _state = MutableStateFlow(AdGuardServerActionsUiState())
    val state: StateFlow<AdGuardServerActionsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            phoneSetting.collect { phone -> phoneHost = phone.savedHost.takeIf { phone.providerIsAdGuardAccount } }
        }
        // Another server or account: nothing of the one before may stay, a question about it least of all.
        viewModelScope.launch {
            accounts.active.collect { active ->
                val account = active?.takeIf { it.service == DnsService.ADGUARD && it.signedIn }
                val key = account?.key()
                if (key != shown) {
                    shown = key
                    wayBack = null
                    _state.value = AdGuardServerActionsUiState(account = account)
                } else {
                    _state.update { it.copy(account = account) }
                }
            }
        }
    }

    private fun Account.key(): Key? = profileId?.takeIf { hasAdGuardWebApi }?.let { Key(id, it) }

    /** Starts [action] unless another one runs, and drops whatever it finds out about a server that isn't shown any more. */
    private fun start(action: AdGuardServerAction, work: suspend (Key) -> Unit): Boolean {
        val key = shown ?: return false
        if (_state.value.busy != null) return false
        _state.update { it.copy(busy = action, message = null) }
        viewModelScope.launch {
            work(key)
            update(key) { it.copy(busy = null) }
        }
        return true
    }

    private fun update(key: Key, change: (AdGuardServerActionsUiState) -> AdGuardServerActionsUiState) {
        if (key == shown) _state.update(change)
    }

    private fun say(key: Key, message: AdGuardServerActionsMessage) = update(key) { it.copy(message = message) }

    private suspend fun read(key: Key): ApiResult<AdGuardSettingsFile> = writes.run(key.account, key.serverId) { calls.file(key.account, key.serverId) }

    // --- Export ---

    /** "Save as" gave back [destination], a new and empty file; `null` when the user went back. */
    fun exportTo(destination: String?) {
        if (destination == null) return
        val started = start(AdGuardServerAction.Export) { key ->
            val read = read(key)
            val file = (read as? ApiResult.Success)?.value
            val saved = file != null && files.write(destination, file.content().toByteArray())
            // Android has created the file already: without its content it goes again.
            if (!saved) files.discard(destination)
            say(
                key,
                when {
                    saved -> AdGuardServerActionsMessage.Done(AdGuardServerAction.Export)
                    file == null -> AdGuardServerActionsMessage.Failed(AdGuardServerAction.Export, read.actionError())
                    else -> AdGuardServerActionsMessage.NotSaved
                },
            )
        }
        // Another action got ahead of it: the empty file mustn't be taken for a copy of the settings.
        if (!started) viewModelScope.launch { files.discard(destination) }
    }

    // --- Import ---

    /** A file was chosen in Android's picker; `null` when the user went back. The question opens once it is known what the file would change. */
    fun fileChosen(source: String?) {
        if (source == null) return
        start(AdGuardServerAction.Import) { key ->
            val content = files.read(source, ADGUARD_SETTINGS_FILE_MAX)
            val problem = when {
                content == null -> AdGuardSettingsFileProblem.Unreadable
                content.size > ADGUARD_SETTINGS_FILE_MAX -> AdGuardSettingsFileProblem.TooBig
                else -> null
            }
            val given = content?.takeIf { problem == null }?.let { withContext(cpu) { readSettingsFile(it) } }
            if (given == null) {
                say(key, AdGuardServerActionsMessage.CantUse(problem ?: AdGuardSettingsFileProblem.NotSettings))
                return@start
            }
            when (val now = read(key)) {
                is ApiResult.Success -> ask(key, given, now.value, error = null)
                is ApiResult.ServerFailure, is ApiResult.NetworkFailure, is ApiResult.SerializationFailure ->
                    say(key, AdGuardServerActionsMessage.Failed(AdGuardServerAction.Import, now.actionError()))
            }
        }
    }

    /** Opens the question about [given], worked out against [now]; again with [error] when the server isn't what the last question was about. */
    private suspend fun ask(key: Key, given: JsonObject, now: AdGuardSettingsFile, error: AdGuardServerActionError?) {
        val known = if (needsKnownIds(now, given)) calls.known(key.account, key.serverId) else null
        if (known != null && known !is ApiResult.Success) {
            update(key) { it.copy(dialog = null, message = AdGuardServerActionsMessage.Failed(AdGuardServerAction.Import, known.actionError())) }
            return
        }
        val dialog = withContext(cpu) {
            completeSettingsFile(now, given, (known as? ApiResult.Success)?.value)?.let { complete ->
                AdGuardServerActionsDialog.Import(
                    created = AdGuardSettingsFile.of(given)?.created,
                    changes = settingsChanges(now, complete.file),
                    leftOut = complete.leftOut,
                    stops = complete.file.stoppingEntry(),
                    error = error,
                    given = given,
                    now = now,
                    target = complete.file,
                )
            }
        }
        update(key) {
            if (dialog == null) {
                it.copy(dialog = null, message = AdGuardServerActionsMessage.CantUse(AdGuardSettingsFileProblem.NotSettings))
            } else {
                it.copy(dialog = dialog)
            }
        }
    }

    // --- Reset ---

    /** Reads what would be lost, then asks. */
    fun askReset() {
        start(AdGuardServerAction.Reset) { key ->
            when (val now = read(key)) {
                is ApiResult.Success -> update(key) { it.copy(dialog = resetQuestion(now.value, error = null)) }
                is ApiResult.ServerFailure, is ApiResult.NetworkFailure, is ApiResult.SerializationFailure ->
                    say(key, AdGuardServerActionsMessage.Failed(AdGuardServerAction.Reset, now.actionError()))
            }
        }
    }

    private fun resetQuestion(now: AdGuardSettingsFile, error: AdGuardServerActionError?) = AdGuardServerActionsDialog.Reset(
        losses = resetLosses(now),
        linksStop = now.settings.autoConnectDevicesEnabled == true,
        error = error,
        now = now,
    )

    // --- Both ---

    /** "Import" or "Reset" in the question. An import that could lock this phone or the app out asks once more. */
    fun confirm() {
        when (val dialog = _state.value.dialog) {
            is AdGuardServerActionsDialog.Import -> {
                if (!dialog.canConfirm || _state.value.busy != null) return
                val risk = riskOf(dialog.now, dialog.target)
                if (risk == null) import(dialog, dialog.target) else _state.update { it.copy(asking = risk) }
            }
            is AdGuardServerActionsDialog.Reset -> change(AdGuardServerAction.Reset, dialog.now, target = null) { calls.reset(it.account, it.serverId) }
            is AdGuardServerActionsDialog.RemoveDevices -> removeDevices(dialog)
            null -> Unit
        }
    }

    private fun import(dialog: AdGuardServerActionsDialog.Import, target: AdGuardSettingsFile) =
        change(AdGuardServerAction.Import, dialog.now, target) { calls.import(it.account, it.serverId, target) }

    /**
     * "Continue anyway", or the answer about an own blocklist.
     *
     * @param withException put the rule that keeps AdGuard's address open into the file: one request, so the list never goes on without it.
     */
    fun confirmRisk(withException: Boolean = false) {
        if (_state.value.asking == null || _state.value.busy != null) return
        val dialog = _state.value.dialog as? AdGuardServerActionsDialog.Import
        _state.update { it.copy(asking = null) }
        if (dialog == null) takeBack(approved = true, withException) else import(dialog, if (withException) dialog.target.keptOpen() else dialog.target)
    }

    /** With the user rule that keeps AdGuard's address open. */
    private fun AdGuardSettingsFile.keptOpen(): AdGuardSettingsFile =
        settings.userRules?.rules?.let(keepAdGuardOpenRule(apiHost))?.let(::withUserRules) ?: this

    fun dismissRisk() = _state.update { it.copy(asking = null) }

    /** Closes the question; not while AdGuard is changing the server. */
    fun dismiss() = _state.update { if (it.busy == null) it.copy(dialog = null, asking = null) else it }

    /** A server whose settings can't be read whole may lock out, so it asks. */
    private fun riskOf(before: AdGuardSettingsFile, after: AdGuardSettingsFile): AdGuardImportRisk? {
        val now = before.guarded()
        val then = after.guarded()
        return if (now == null || then == null) AdGuardImportRisk.LocksOut(AdGuardAccessRisk.AdGuardItself) else importRisk(now, then, apiHost)
    }

    private sealed interface Outcome {
        /** @param now what AdGuard has instead of what the question was about. */
        class Changed(val now: AdGuardSettingsFile) : Outcome
        class Failed(val error: AdGuardServerActionError) : Outcome

        /** @param after `null` when it couldn't be read. */
        class Applied(val after: AdGuardSettingsFile?) : Outcome

        /** Sent, but neither AdGuard's answer nor a read says whether it happened. */
        data object Unsure : Outcome
    }

    /**
     * Read, compare, write, read again.
     *
     * @param unchanged whether the server is still as it was when the user decided.
     * @param target what the server should have then; `null` for a reset.
     */
    private suspend fun run(key: Key, unchanged: (AdGuardSettingsFile) -> Boolean, target: AdGuardSettingsFile?, write: suspend (Key) -> ApiResult<Unit>): Outcome =
        writes.run(key.account, key.serverId) {
            val now = when (val read = calls.file(key.account, key.serverId)) {
                is ApiResult.Success -> read.value
                is ApiResult.ServerFailure, is ApiResult.NetworkFailure, is ApiResult.SerializationFailure -> return@run Outcome.Failed(read.actionError())
            }
            if (!unchanged(now)) return@run Outcome.Changed(now)
            val written = write(key)
            if (written.wasNeverSent()) return@run Outcome.Failed(AdGuardServerActionError.Offline)
            val after = (calls.file(key.account, key.serverId) as? ApiResult.Success)?.value
            val error = written.actionError(now, target)
            when {
                after == null -> when (written) {
                    is ApiResult.Success -> Outcome.Applied(null)
                    is ApiResult.ServerFailure -> Outcome.Failed(error)
                    is ApiResult.NetworkFailure, is ApiResult.SerializationFailure -> Outcome.Unsure
                }
                // A reset server may have had a new one's settings before; an import is only offered when it changes something.
                written is ApiResult.Success -> if (target == null || settingsChanges(now, after).isNotEmpty()) Outcome.Applied(after) else Outcome.Failed(error)
                // AdGuard's answer got lost, or was wrong: what it has now decides.
                settingsChanges(now, after).isEmpty() -> Outcome.Failed(error)
                target == null || settingsChanges(target, after).isEmpty() -> Outcome.Applied(after)
                else -> Outcome.Failed(error)
            }
        }

    private fun change(action: AdGuardServerAction, expected: AdGuardSettingsFile, target: AdGuardSettingsFile?, write: suspend (Key) -> ApiResult<Unit>) {
        val asked = _state.value.dialog
        start(action) { key ->
            when (val outcome = run(key, { settingsChanges(expected, it).isEmpty() }, target, write)) {
                is Outcome.Changed -> when (asked) {
                    is AdGuardServerActionsDialog.Import -> ask(key, asked.given, outcome.now, AdGuardServerActionError.ChangedElsewhere)
                    is AdGuardServerActionsDialog.Reset, is AdGuardServerActionsDialog.RemoveDevices, null ->
                        update(key) { it.copy(dialog = resetQuestion(outcome.now, AdGuardServerActionError.ChangedElsewhere)) }
                }
                is Outcome.Failed -> update(key) { it.copy(dialog = it.dialog?.failed(outcome.error)) }
                is Outcome.Applied -> done(key, action, WayBack(expected, outcome.after, target), AdGuardServerActionsMessage.Done(action))
                Outcome.Unsure -> done(key, action, WayBack(expected, after = null, target), AdGuardServerActionsMessage.Unsure)
            }
        }
    }

    private fun done(key: Key, action: AdGuardServerAction, back: WayBack, message: AdGuardServerActionsMessage) {
        if (key != shown) return
        wayBack = back
        _state.update { it.copy(dialog = null, message = message, canUndo = action) }
    }

    // --- Remove all devices ---

    /** Reads which devices would go, then asks. */
    fun askRemoveDevices() {
        start(AdGuardServerAction.RemoveDevices) { key ->
            // The settings say whether devices with a link come back by themselves.
            val (settings, devices) = coroutineScope {
                val settings = async { read(key) }
                val devices = async { calls.devices(key.account, key.serverId) }
                settings.await() to devices.await()
            }
            val failed = listOf(settings, devices).firstOrNull { it !is ApiResult.Success }
            if (failed != null || settings !is ApiResult.Success || devices !is ApiResult.Success) {
                say(key, AdGuardServerActionsMessage.Failed(AdGuardServerAction.RemoveDevices, (failed ?: settings).actionError()))
            } else if (devices.value.isEmpty()) {
                say(key, AdGuardServerActionsMessage.NoDevices)
            } else {
                val linksOn = settings.value.settings.autoConnectDevicesEnabled != false
                update(key) { it.copy(dialog = removeQuestion(devices.value, linksOn, error = null)) }
            }
        }
    }

    private fun removeQuestion(devices: List<AdGuardDevice>, linksOn: Boolean, error: AdGuardServerActionError?): AdGuardServerActionsDialog.RemoveDevices {
        // One with a link is back, and filtered, with the phone's next request [live 2026-12-29].
        val lost = devices.filterNot { linksOn && it.addedByLink }
        val phone = lost.firstOrNull { phoneHost != null && it.privateDnsHost?.ascii.equals(phoneHost, ignoreCase = true) }
        return AdGuardServerActionsDialog.RemoveDevices(
            names = devices.map { it.name },
            phone = phone?.name,
            comeBack = linksOn && devices.any { it.addedByLink },
            error = error,
            ids = devices.map { it.id }.toSet(),
        )
    }

    /**
     * Read, compare, remove, read again. A device the question didn't name stops it: it would go online unfiltered without a word. Whether it
     * worked is told by the ids that were there: a device with a link can be back at once, as a new one.
     */
    private fun removeDevices(asked: AdGuardServerActionsDialog.RemoveDevices) {
        start(AdGuardServerAction.RemoveDevices) { key ->
            writes.run(key.account, key.serverId) {
                val before = calls.devices(key.account, key.serverId)
                if (before !is ApiResult.Success) return@run update(key) { it.copy(dialog = asked.failed(before.actionError())) }
                if (before.value.any { it.id !in asked.ids }) {
                    // Whether links are on was read for the first question; that a device has one is new.
                    val again = removeQuestion(before.value, linksOn = true, AdGuardServerActionError.ChangedElsewhere)
                    return@run update(key) { it.copy(dialog = again) }
                }
                val removed = calls.removeDevices(key.account, key.serverId)
                val after = (calls.devices(key.account, key.serverId) as? ApiResult.Success)?.value
                val gone = after?.none { it.id in asked.ids } ?: (removed is ApiResult.Success)
                update(key) {
                    when {
                        gone -> it.copy(dialog = null, message = AdGuardServerActionsMessage.Done(AdGuardServerAction.RemoveDevices))
                        after == null && removed is ApiResult.NetworkFailure && !removed.wasNeverSent() ->
                            it.copy(dialog = null, message = AdGuardServerActionsMessage.UnsureRemoved)
                        else -> it.copy(dialog = asked.failed(removed.actionError()))
                    }
                }
            }
        }
    }

    // --- Undo ---

    /** Puts the settings from before the last import or reset back, unless someone has changed the server since. */
    fun undo() = takeBack(approved = false, withException = false)

    /** @param approved the user has answered the question about a lockout, and wants the exception with it when [withException]. */
    private fun takeBack(approved: Boolean, withException: Boolean) {
        val back = wayBack ?: return
        start(AdGuardServerAction.Undo) { key ->
            if (!approved) {
                val read = read(key)
                // Without a look at the server nobody knows whether there is something to ask.
                val now = (read as? ApiResult.Success)?.value
                    ?: return@start say(key, AdGuardServerActionsMessage.Failed(AdGuardServerAction.Undo, read.actionError()))
                // The change never got through, or somebody took it back already.
                if (settingsChanges(now, back.before).isEmpty()) {
                    forget(key, AdGuardServerActionsMessage.Done(AdGuardServerAction.Undo))
                    return@start
                }
                val risk = riskOf(now, back.before)
                if (risk != null && back.isUntouched(now)) {
                    update(key) { it.copy(asking = risk) }
                    return@start
                }
            }
            val target = if (withException) back.before.keptOpen() else back.before
            val outcome = run(key, back::isUntouched, target) { calls.import(it.account, it.serverId, target) }
            when (outcome) {
                is Outcome.Applied -> forget(key, AdGuardServerActionsMessage.Done(AdGuardServerAction.Undo))
                is Outcome.Changed -> forget(key, AdGuardServerActionsMessage.Failed(AdGuardServerAction.Undo, AdGuardServerActionError.ChangedElsewhere))
                // The way back stays open, here and below.
                is Outcome.Failed -> say(key, AdGuardServerActionsMessage.Failed(AdGuardServerAction.Undo, outcome.error))
                Outcome.Unsure -> say(key, AdGuardServerActionsMessage.Unsure)
            }
        }
    }

    private fun forget(key: Key, message: AdGuardServerActionsMessage) {
        if (key != shown) return
        wayBack = null
        _state.update { it.copy(canUndo = null, message = message) }
    }

    fun say(message: AdGuardServerActionsMessage) = _state.update { it.copy(message = message) }

    /** After the page showed [shown]; a newer message stays. */
    fun consumeMessage(shown: AdGuardServerActionsMessage) = _state.update { if (it.message === shown) it.copy(message = null) else it }

    companion object {
        val factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "AdGuardServerActionsViewModel needs the Application"
                }
                AdGuardServerActionsViewModel(
                    accounts = AccountRepositories.getInstance(application),
                    calls = productionServerActionsCalls(),
                    files = AndroidAdGuardDocuments(application),
                    writes = ApiClient.adGuardServerWrites,
                    apiHost = ADGUARD_API_HOST,
                    phoneSetting = adGuardPhoneSettings(ProviderSelectionRepositories.getInstance(application)),
                )
            }
        }
    }
}
