package org.rafee_m.dnshub.viewmodel.adguard

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBooleanSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEdit
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerSettingsSnapshot
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingId
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.data.adguard.settings.AdGuardValueSetting
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardProblem
import org.rafee_m.dnshub.domain.adguard.adGuardProblem

// The logic every AdGuard server-settings page shares (plan 2026-12-18-adguard-user-rules, Task 1; AdGuard plan §0.11
// I4): which account and server the page shows, loading and quiet refreshes, one write at a time, and dropping any
// answer for a server that is no longer shown. Used by Security, User rules, Blocklists and Parental; Access next. Since
// Slice 8.7 Task 1 (AdGuard plan §0.13 K8) it can also read a catalog with the settings (Blocklists' lists, Parental's
// services) and show a list change at once, before AdGuard's re-read arrives.

/** The AdGuard calls a settings page makes, for one stored account (production: `ApiClient.adGuardApiFor`). */
interface AdGuardServerSettingsCalls {
    /** One read of all of the server's settings. */
    suspend fun read(account: AccountId, serverId: String): ApiResult<AdGuardServerSettingsSnapshot>
    suspend fun write(account: AccountId, serverId: String, setting: AdGuardBooleanSetting, value: Boolean): ApiResult<Unit>

    /** Writes one setting that is neither a switch nor a list. */
    suspend fun <V : Any> writeValue(account: AccountId, serverId: String, setting: AdGuardValueSetting<V>, value: V): ApiResult<Unit>

    /** Changes one list of the server's settings, safely (production: `editServerList`, CLAUDE.md §9). */
    suspend fun <E> editList(
        account: AccountId,
        serverId: String,
        list: AdGuardListSetting<E>,
        edit: (List<E>) -> List<E>?,
    ): AdGuardListEdit<E>
}

/**
 * Why a change didn't happen; each has its own message (screens design §4.2). [LimitReached]: the plan's limit (e.g.
 * user rules, counted over the whole account); [CommentLimitReached]: the server's own limit for comments and switched-off
 * rules; [Invalid]: AdGuard refused a value (e.g. a rule over 1024 characters);
 * [ChangedElsewhere]: what the change was about was changed on the website or another phone meanwhile.
 */
enum class AdGuardSettingWriteError {
    Offline, NotAllowed, Gone, TooManyRequests, LimitReached, CommentLimitReached, Invalid, ChangedElsewhere, Unknown
}

/** A one-off message for the snackbar, cleared by `consumeNotice()`. */
sealed interface AdGuardSettingsNotice {
    data class Failed(val error: AdGuardSettingWriteError) : AdGuardSettingsNotice
}

/**
 * @param values what each switch shows: AdGuard's last answer, or the value just tapped until the re-read arrives;
 *   `null` when AdGuard sent nothing for it (the switch is then off and can't be changed).
 * @param settings the last settings read shown (lists included); `null` until one read worked.
 * @param loaded set once one read worked for the server shown; until then the page shows its spinner or error.
 * @param gone AdGuard says the server doesn't exist (deleted on the website or another phone).
 * @param saving the setting being written now; only one at a time.
 * @param pending the list changes AdGuard's last read doesn't show yet, oldest first, applied by [shownList]: the one that
 *   was tapped, until its answer arrives, and those AdGuard accepted while the re-read failed, so the page doesn't jump back
 *   to what is no longer stored. The next read that works ends them.
 * @param outdated the last attempt to read the settings failed, so what is shown may no longer be what AdGuard has.
 */
data class AdGuardSettingsPageUiState(
    val account: Account? = null,
    val values: Map<AdGuardSettingId, Boolean?> = emptyMap(),
    val settings: AdGuardServerSettingsSnapshot? = null,
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: AdGuardLoadError? = null,
    val gone: Boolean = false,
    val saving: AdGuardSettingId? = null,
    val notice: AdGuardSettingsNotice? = null,
    val pending: List<AdGuardPendingListEdit<*>> = emptyList(),
    val outdated: Boolean = false,
) {
    /**
     * Whether a link for automatic connection can be handed out. Without the switch AdGuard answers such a link too, but
     * unfiltered and without an error, so an "on" counts only when AdGuard itself said so in the last read: not a tap still on
     * its way, and not an old value after a read that failed.
     */
    val linkState: AdGuardLinkState
        get() {
            val setting = AdGuardSettingRegistry.autoConnectDevices.id
            val on = values[setting]
            return when {
                on == false || saving == setting -> AdGuardLinkState.SwitchOff
                on == null || outdated -> AdGuardLinkState.Unknown
                else -> AdGuardLinkState.Ready
            }
        }

    /** The chosen server's name, for the page's "Server: …" line; `null` while no server is chosen. */
    val serverName: String? get() = account?.takeIf { it.profileId != null }?.profileName

    /**
     * [list] as the page shows it: the last read, with the [pending] changes applied. `null`
     * while unknown (not read yet, or the read lacked the list: never shown as an empty list).
     */
    fun <E> shownList(list: AdGuardListSetting<E>): List<E>? {
        val stored = settings?.let(list::read) ?: return null
        return pending.filter { it.list === list }.fold(stored) { shown, change ->
            // Safe: a pending edit is created only together with its own list (`AdGuardPendingListEdit(list, edit)`), so
            // the same list object means the same entry type E. Kotlin can't see that through the star projection.
            @Suppress("UNCHECKED_CAST")
            (change as AdGuardPendingListEdit<E>).edit(shown) ?: shown
        }
    }
}

/** [Ready]: a new device with a link is added and filtered. [SwitchOff]: it would get unfiltered answers. */
enum class AdGuardLinkState { Ready, SwitchOff, Unknown }

/**
 * What became of a list change. [before] and [after] are AdGuard's own list as the change found it and as it was to become; `null`
 * when it never got that far.
 */
class AdGuardListEditDone<E>(val outcome: AdGuardListEdit<E>, val before: List<E>?, val after: List<E>?) {
    /** Whether AdGuard has the change now. */
    val applied: Boolean get() = (outcome as? AdGuardListEdit.Written)?.applied == true
}

/** A list change being saved: [edit] is the same pure function `editServerList` applies to AdGuard's fresh list. */
class AdGuardPendingListEdit<E>(val list: AdGuardListSetting<E>, val edit: (List<E>) -> List<E>?)

/**
 * One AdGuard server-settings page's state and actions, for the page's [rows] (its switches) and, when the page needs
 * one, a catalog read with the settings ([catalogRead], e.g. AdGuard's blocklists or web services; its answer is
 * [catalog]). With a catalog the page counts as loaded only once **both** reads worked, and either failing shows the
 * page's error: a page with settings but no names (or names but no settings) is never shown half.
 *
 * A plain class, not a `ViewModel`, so several pages' ViewModels can each own one: the ViewModel passes its
 * `viewModelScope` as [scope], so every request is cancelled when the page's ViewModel is cleared
 * (structured concurrency: https://kotlinlang.org/docs/coroutines-basics.html#structured-concurrency).
 *
 * **Loading:** one read of the chosen server's settings per (account, server); opening it again shows what is kept
 * and reads again quietly. Opening a page never writes (AG-24).
 *
 * **Writes** run only on a tap, one at a time on the page. The switch shows the new value at once; then the write and
 * a re-read run together under [writes]' lock for (account, server), so a write from another screen to the same server
 * waits and can't land in between. **The re-read wins** over the write's status (docs/API.md §3.5: a write answered
 * 500 and applied), and also brings whatever changed elsewhere meanwhile. Only when the re-read fails does the status
 * decide. A switch that didn't change goes back, with a message. A page's own reading takes the same lock: opened while another page of this
 * server saves, it waits and shows what was saved.
 *
 * Every answer is checked against the (account, server) it was asked for; an answer for a server no longer shown is
 * dropped, so another server's or account's values can never appear here.
 */
class AdGuardServerSettingsPage<R : Any>(
    private val scope: CoroutineScope,
    private val rows: List<AdGuardBooleanSetting>,
    private val accounts: AccountRepository,
    private val calls: AdGuardServerSettingsCalls,
    private val writes: AdGuardServerWrites,
    private val catalogRead: (suspend (AccountId) -> ApiResult<R>)? = null,
) {

    private val _state = MutableStateFlow(AdGuardSettingsPageUiState())
    val state: StateFlow<AdGuardSettingsPageUiState> = _state.asStateFlow()

    private val _catalog = MutableStateFlow<R?>(null)

    /** The last catalog read for the account shown; `null` without [catalogRead] or until a read worked. */
    val catalog: StateFlow<R?> = _catalog.asStateFlow()

    private data class Key(val account: AccountId, val serverId: String)

    private var loadedFor: Key? = null
    private var loadJob: Job? = null
    private var writeJob: Job? = null

    /** Called when the page appears: loads only if nothing is kept for this account and server. */
    fun open() {
        val account = accounts.active.value?.takeIf { it.service == DnsService.ADGUARD && it.signedIn }
        val serverId = account?.profileId
        if (account == null || serverId == null) {
            reset()
            _state.update { it.copy(account = account) }
            return
        }
        val key = Key(account.id, serverId)
        val kept = _state.value
        if (key == loadedFor && kept.error == null && !kept.gone) {
            _state.update { it.copy(account = account) }
            // Shown again (back from another page, or changed on the website meanwhile): read again, quietly.
            refresh()
            return
        }
        if (key != loadedFor) reset()
        loadedFor = key
        _state.update { it.copy(account = account, loading = true, error = null, gone = false) }
        load(key)
    }

    /** Pull-to-refresh: asks again, keeping what is shown until the answer arrives. Ignored while a write runs. */
    fun refresh() {
        val key = loadedFor ?: return
        val shown = _state.value
        if (shown.loading || shown.refreshing || shown.saving != null) return
        _state.update { it.copy(refreshing = true, error = null) }
        load(key)
    }

    /** Reads only the catalog again and shows it, without a sign of it: for entries that change by themselves. A failure changes nothing. */
    suspend fun rereadCatalog() {
        val key = loadedFor ?: return
        val result = catalogRead?.invoke(key.account)
        if (loadedFor == key && result is ApiResult.Success) _catalog.value = result.value
    }

    /**
     * Sets [setting] to [value]; ignored for a row of another page, an unknown value, or while a write runs. [onDone] hears whether AdGuard
     * has it now, once that is shown; never for an answer dropped because another server or account is shown meanwhile.
     */
    fun set(setting: AdGuardBooleanSetting, value: Boolean, onDone: (applied: Boolean) -> Unit = {}) {
        val key = loadedFor ?: return
        val shown = _state.value
        if (setting !in rows || shown.saving != null || shown.loading || !shown.loaded) return
        val before = shown.values[setting.id] ?: return
        if (before == value) return
        change(
            key, setting.id, before, value,
            read = setting::read,
            show = { copy(values = values + (setting.id to it)) },
            write = { calls.write(key.account, key.serverId, setting, value) },
            onDone = onDone,
        )
    }

    /**
     * Sets [setting] to [value], like a switch: shown at once, then AdGuard's re-read decides. `false`, doing nothing, while the
     * page hasn't loaded, another change runs or the value is unknown: a dialog then stays open. The value already shown is done.
     */
    fun <V : Any> setValue(setting: AdGuardValueSetting<V>, value: V): Boolean {
        val key = loadedFor ?: return false
        val shown = _state.value
        if (shown.saving != null || shown.loading || !shown.loaded) return false
        val before = shown.settings?.let(setting::read) ?: return false
        if (before == value) return true
        change(
            key, setting.id, before, value,
            read = setting::read,
            show = { copy(settings = settings?.let { settings -> setting.change(settings, it) }) },
            write = { calls.writeValue(key.account, key.serverId, setting, value) },
        )
        return true
    }

    /**
     * Changes one setting from [before] to [value]: shown at once, then [write] and a re-read under the lock, and the re-read
     * wins. [show] puts a value into the page's state, both the new one and, when the change didn't happen, the old one.
     */
    private fun <V : Any> change(
        key: Key,
        id: AdGuardSettingId,
        before: V,
        value: V,
        read: (AdGuardServerSettingsSnapshot) -> V?,
        show: AdGuardSettingsPageUiState.(V) -> AdGuardSettingsPageUiState,
        write: suspend () -> ApiResult<Unit>,
        onDone: (applied: Boolean) -> Unit = {},
    ) {
        loadJob?.cancel()
        _state.update { it.show(value).copy(saving = id, refreshing = false) }
        writeJob = scope.launch {
            val (result, reread) = writes.run(key.account, key.serverId) {
                val result = write()
                result to calls.read(key.account, key.serverId)
            }
            if (loadedFor != key) return@launch
            val fresh = (reread as? ApiResult.Success)?.value
            val applied = fresh?.let(read)?.let { it == value } ?: (result is ApiResult.Success)
            _state.update { state ->
                val shown = if (fresh != null) {
                    state.copy(settings = fresh, values = rowValues(fresh), pending = emptyList())
                } else {
                    state.show(if (applied) value else before)
                }
                shown.copy(saving = null, outdated = fresh == null)
            }
            if (!applied) fail(result)
            onDone(applied)
        }
    }

    /**
     * Changes [list] with [edit] (a pure function of the **fresh** list, `null` to refuse; see `editServerList`).
     * Returns `false`, doing nothing, while the page hasn't loaded or another change runs. Otherwise the page shows
     * [AdGuardSettingsPageUiState.saving] = the list's id until AdGuard answers, then **the re-read**; a change that
     * didn't happen leaves a notice. [onDone] runs once the answer is shown (e.g. to read the account's limits
     * again), never for an answer dropped because another server or account is shown meanwhile. [explain] may name a refused
     * change more exactly than its status can, from the lists before and after it.
     */
    fun <E> editList(
        list: AdGuardListSetting<E>,
        edit: (List<E>) -> List<E>?,
        explain: (AdGuardSettingWriteError, before: List<E>, after: List<E>) -> AdGuardSettingWriteError = { error, _, _ -> error },
        onDone: (AdGuardListEditDone<E>) -> Unit = {},
    ): Boolean {
        val key = loadedFor ?: return false
        val shown = _state.value
        if (shown.saving != null || shown.loading || !shown.loaded) return false
        loadJob?.cancel()
        val change = AdGuardPendingListEdit(list, edit)
        _state.update { it.copy(saving = list.id, refreshing = false, pending = it.pending + change) }
        writeJob = scope.launch {
            // Remembered here and not inside `edit`: the page also applies that to the list it shows (`shownList`).
            var before: List<E>? = null
            var after: List<E>? = null
            val outcome = calls.editList(key.account, key.serverId, list) { fresh ->
                before = fresh
                edit(fresh).also { after = it }
            }
            if (loadedFor != key) return@launch
            when (outcome) {
                is AdGuardListEdit.ReadFailed -> {
                    finishEdit(change)
                    _state.update { it.copy(outdated = true) }
                    fail(outcome.result)
                }
                AdGuardListEdit.ListUnknown -> {
                    finishEdit(change)
                    notify(AdGuardSettingWriteError.Unknown)
                }
                is AdGuardListEdit.Refused -> {
                    finishEdit(change)
                    notify(AdGuardSettingWriteError.ChangedElsewhere)
                    refresh()
                }
                is AdGuardListEdit.Unchanged -> {
                    finishEdit(change)
                    refresh()
                }
                is AdGuardListEdit.Written -> {
                    val fresh = (outcome.reread as? ApiResult.Success)?.value
                    // One update, so the list never flashes back to the old read between "saved" and "re-read shown".
                    _state.update {
                        it.copy(
                            saving = null,
                            settings = fresh ?: it.settings,
                            values = fresh?.let(::rowValues) ?: it.values,
                            // Accepted but the re-read failed: keep showing the change until the next read. A fresh
                            // read shows everything that was accepted before it.
                            pending = when {
                                fresh != null -> emptyList()
                                outcome.applied -> it.pending
                                else -> it.pending - change
                            },
                            outdated = fresh == null,
                        )
                    }
                    if (!outcome.applied) {
                        fail(outcome.write) { error -> before?.let { old -> after?.let { new -> explain(error, old, new) } } ?: error }
                    }
                }
            }
            onDone(AdGuardListEditDone(outcome, before, after))
        }
        return true
    }

    /** After the page showed [AdGuardSettingsPageUiState.notice]. */
    fun consumeNotice() = _state.update { it.copy(notice = null) }

    /** [change] didn't happen; what AdGuard accepted before it stays on screen. */
    private fun finishEdit(change: AdGuardPendingListEdit<*>) = _state.update { it.copy(saving = null, pending = it.pending - change) }

    private fun rowValues(settings: AdGuardServerSettingsSnapshot): Map<AdGuardSettingId, Boolean?> =
        rows.associate { it.id to it.read(settings) }

    private fun load(key: Key) {
        loadJob?.cancel()
        loadJob = scope.launch {
            // Both reads at once (structured concurrency: `coroutineScope` waits for both and cancels both together).
            val (result, catalogResult) = coroutineScope {
                // Under the lock of the writes: another page of this server may be saving, and an answer from before that would stay on screen.
                val settings = async { writes.run(key.account, key.serverId) { calls.read(key.account, key.serverId) } }
                val catalog = catalogRead?.let { read -> async { read(key.account) } }
                settings.await() to catalog?.await()
            }
            if (loadedFor != key) return@launch
            val gone = result.adGuardProblem() == AdGuardProblem.NotFound
            val fresh = (result as? ApiResult.Success)?.value
            val freshCatalog = (catalogResult as? ApiResult.Success)?.value
            // Shown only when everything the page needs arrived; otherwise what is shown stays, with the error.
            val complete = fresh != null && (catalogRead == null || freshCatalog != null)
            // The catalog first, so a page that sees `loaded` always finds its names.
            if (gone) _catalog.value = null else if (complete && freshCatalog != null) _catalog.value = freshCatalog
            _state.update { state ->
                state.copy(
                    loading = false,
                    refreshing = false,
                    settings = (if (complete) fresh else state.settings).takeUnless { gone },
                    values = (if (complete) fresh?.let(::rowValues) else state.values).takeUnless { gone }.orEmpty(),
                    loaded = (state.loaded || complete) && !gone,
                    gone = gone,
                    error = if (gone) null else result.settingsLoadError() ?: catalogResult?.settingsLoadError(),
                    pending = if (complete || gone) emptyList() else state.pending,
                    outdated = !complete && !gone,
                )
            }
        }
    }

    /** Forget everything kept for the previous account or server. */
    private fun reset() {
        loadJob?.cancel()
        writeJob?.cancel()
        loadedFor = null
        _catalog.value = null
        _state.update { AdGuardSettingsPageUiState() }
    }

    private fun fail(result: ApiResult<*>, explain: (AdGuardSettingWriteError) -> AdGuardSettingWriteError = { it }) {
        // The token authenticator already signed the account out (CLAUDE.md §11): the page offers "Sign in".
        if (result.adGuardProblem() == AdGuardProblem.Expired) {
            return _state.update { it.copy(error = AdGuardLoadError.SignedOut) }
        }
        notify(explain(result.settingsWriteError()))
    }

    private fun notify(error: AdGuardSettingWriteError) =
        _state.update { it.copy(notice = AdGuardSettingsNotice.Failed(error)) }
}
