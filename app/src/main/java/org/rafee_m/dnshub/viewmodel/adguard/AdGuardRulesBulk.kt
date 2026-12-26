package org.rafee_m.dnshub.viewmodel.adguard

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.rafee_m.dnshub.data.adguard.account.AdGuardRulesUsage
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEdit
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.domain.adguard.ADGUARD_RULE_FILE_MAX
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleFile
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleImport
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleImportMode
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleLines
import org.rafee_m.dnshub.domain.adguard.adGuardRuleFile
import org.rafee_m.dnshub.domain.adguard.adGuardRuleImport
import org.rafee_m.dnshub.domain.adguard.adGuardRuleLines
import org.rafee_m.dnshub.domain.adguard.countedUserRules
import org.rafee_m.dnshub.domain.adguard.replaceAllUserRules

/** What a change of the rules was, for its message. */
enum class AdGuardRulesDone { Imported, Replaced, Saved, Deleted, Undone }

/** A one-off message of User rules and its editor, cleared by `consumeMessage`. */
sealed interface AdGuardRulesMessage {
    data class Done(val what: AdGuardRulesDone, val canUndo: Boolean) : AdGuardRulesMessage
    data object Exported : AdGuardRulesMessage
    data object NotExported : AdGuardRulesMessage

    /** The chosen file can't be used; [file] says why, `null` when it couldn't be read at all. */
    data class NoRules(val file: AdGuardRuleFile?) : AdGuardRulesMessage

    /** A file has taken the place of the editor's text; "Undo" brings that back. */
    data object TextReplaced : AdGuardRulesMessage

    /** This phone has no app to choose files with. */
    data object NoFileApp : AdGuardRulesMessage
}

/**
 * The question before an import, with its real numbers.
 *
 * @param current the rules it was worked out for. *Replace* is refused when AdGuard has others by then.
 * @param usage the plan's counter; `null` when it isn't known: then AdGuard decides.
 */
class AdGuardImportQuestion(val lines: AdGuardRuleLines, val current: List<String>, private val usage: AdGuardRulesUsage?) {
    /** How many rules fit once [current] is gone. */
    val free: Long? = freeRulePlaces(usage, current)
    val add: AdGuardRuleImport = adGuardRuleImport(current, lines.rules, AdGuardRuleImportMode.Add)
    val replace: AdGuardRuleImport = adGuardRuleImport(current, lines.rules, AdGuardRuleImportMode.Replace)

    fun of(mode: AdGuardRuleImportMode): AdGuardRuleImport = when (mode) {
        AdGuardRuleImportMode.Add -> add
        AdGuardRuleImportMode.Replace -> replace
    }

    /** How many rules are over the plan's limit: nothing is imported then (RI2). */
    fun tooMany(mode: AdGuardRuleImportMode): Long = rulesOverLimit(of(mode).after, free)

    /** Whether [mode] can be done: something changes, it fits, and the file holds at least one usable line to put there. */
    fun possible(mode: AdGuardRuleImportMode): Boolean = lines.rules.isNotEmpty() && of(mode).changes && tooMany(mode) == 0L

    /** The plan's counter as it would be afterwards. */
    fun usageAfter(mode: AdGuardRuleImportMode): AdGuardUsage? = ruleUsageWith(of(mode).after, current, usage)
}

/**
 * How many rules fit on this server in place of [current]. The plan's limit is for all servers of the account together, so what
 * the others use is taken off. `null` when the counter couldn't be read.
 */
fun freeRulePlaces(usage: AdGuardRulesUsage?, current: List<String>): Long? =
    usage?.let { (it.rules.limit - it.rules.used + countedUserRules(current)).coerceAtLeast(0) }

/** The plan's counter with [rules] on this server in place of [current]; `null` when it isn't known. */
fun ruleUsageWith(rules: List<String>, current: List<String>, usage: AdGuardRulesUsage?): AdGuardUsage? =
    usage?.rules?.let { it.copy(used = it.used - countedUserRules(current) + countedUserRules(rules)) }

/** How many of [rules] are over [free] places; 0 when that isn't known. */
fun rulesOverLimit(rules: List<String>, free: Long?): Long = if (free == null) 0 else (countedUserRules(rules) - free).coerceAtLeast(0)

/**
 * @param reading a chosen file is being read.
 * @param file the lines of the file the question is about.
 * @param importError why the import that was confirmed didn't happen; shown in the question, which stays open.
 */
data class AdGuardRulesBulkState(
    val reading: Boolean = false,
    val file: AdGuardRuleLines? = null,
    val importError: AdGuardSettingWriteError? = null,
    val message: AdGuardRulesMessage? = null,
)

/**
 * Changes of many rules at once, files, and the way back (plan 2026-12-26-adguard-rules-import-export, Task 3). A plain class run
 * in its ViewModel's [scope], like [AdGuardRulesCounter].
 *
 * @param onChanged runs after every change AdGuard answered (the counter is read again).
 * @param free [freeRulePlaces] with the counter as the page knows it.
 * @param cpu where a file's text is worked through: a big one would hold up the screen on the main thread.
 */
class AdGuardRulesBulk(
    private val scope: CoroutineScope,
    private val page: AdGuardServerSettingsPage<Nothing>,
    private val files: AdGuardDocuments,
    private val cpu: CoroutineDispatcher,
    private val free: (List<String>) -> Long?,
    private val onChanged: () -> Unit,
) {
    private val _state = MutableStateFlow(AdGuardRulesBulkState())
    val state: StateFlow<AdGuardRulesBulkState> = _state.asStateFlow()

    /** What "Undo" does: put [before] back, but only while AdGuard still has [after]. */
    private class Undo(val after: List<String>, val before: List<String>, val done: AdGuardRulesMessage.Done)

    private var undo: Undo? = null
    private var readJob: Job? = null

    /**
     * Makes [edit] through the page (see [AdGuardServerSettingsPage.editList]); `false` when it can't run now. With [what], a
     * change that worked has a message and can be undone. [then] runs once the outcome is on the page.
     */
    fun change(what: AdGuardRulesDone?, edit: (List<String>) -> List<String>?, then: (AdGuardListEditDone<String>) -> Unit = {}): Boolean {
        val last = undo
        val shown = _state.value.message
        // The way back leads from the newest change only. Taken away first, for the answer can be there at once.
        undo = null
        _state.update { it.copy(message = null) }
        val started = page.editList(
            AdGuardSettingRegistry.userRules,
            edit,
            explain = { error, before, after ->
                if (error == AdGuardSettingWriteError.LimitReached) userRulesLimitError(before, after, free(before)) else error
            },
            onDone = { done ->
                if (done.applied && what != null) {
                    remember(what, done)
                } else if (done.outcome is AdGuardListEdit.Unchanged && what != null) {
                    // AdGuard had it already. What was there before isn't known, so there is no way back.
                    say(AdGuardRulesMessage.Done(what, canUndo = false))
                } else if (what == AdGuardRulesDone.Undone && last != null && done.outcome !is AdGuardListEdit.Refused) {
                    // Offline, for example: the way back stays open.
                    undo = last
                    _state.update { it.copy(message = last.done) }
                }
                onChanged()
                then(done)
            },
        )
        if (!started) {
            undo = last
            _state.update { it.copy(message = shown) }
        }
        return started
    }

    private fun remember(what: AdGuardRulesDone, done: AdGuardListEditDone<String>) {
        val message = AdGuardRulesMessage.Done(what, canUndo = what != AdGuardRulesDone.Undone)
        val before = done.before
        // What AdGuard has now is the measure, not what was sent: only that can be compared with a later read.
        val after = page.state.value.shownList(AdGuardSettingRegistry.userRules) ?: done.after
        undo = if (message.canUndo && before != null && after != null) Undo(after, before, message) else null
        _state.update { it.copy(message = message.copy(canUndo = undo != null)) }
    }

    /** The rules "Undo" would put back; `null` when there is nothing to undo. */
    fun undoRules(): List<String>? = undo?.before

    /** Ends "Undo" and its message: the editor opens with the rules as they are, and they mustn't change underneath it. */
    fun forgetUndo() {
        undo = null
        _state.update { if (it.message is AdGuardRulesMessage.Done) it.copy(message = null) else it }
    }

    /** Takes the last change back, unless something changed since: then it is refused, and the page says so. */
    fun undo() {
        val last = undo ?: return
        change(AdGuardRulesDone.Undone, replaceAllUserRules(expected = last.after, new = last.before))
    }

    /** A file was chosen in Android's picker ([source] is `null` when the user went back). The question opens once it is read. */
    fun fileChosen(source: String?) = read(source) { text ->
        val lines = withContext(cpu) { adGuardRuleLines(text, freeComments = true) }
        _state.update { it.copy(file = lines, importError = null) }
    }

    /** Reads [source] and hands its text on; a file that can't be used leaves a message. */
    fun read(source: String?, use: suspend (String) -> Unit) {
        if (source == null) return
        readJob?.cancel()
        _state.update { it.copy(reading = true, message = null) }
        readJob = scope.launch {
            val content = files.read(source, ADGUARD_RULE_FILE_MAX)
            when (val file = content?.let { withContext(cpu) { adGuardRuleFile(it) } }) {
                is AdGuardRuleFile.Text -> use(file.text)
                AdGuardRuleFile.Empty, AdGuardRuleFile.NotText, AdGuardRuleFile.TooBig, null ->
                    _state.update { it.copy(message = AdGuardRulesMessage.NoRules(file)) }
            }
            _state.update { it.copy(reading = false) }
        }
    }

    /** Whoever waited for a file has gone. */
    fun stopReading() {
        readJob?.cancel()
        _state.update { it.copy(reading = false) }
    }

    fun closeImport() = _state.update { it.copy(file = null, importError = null) }

    /** Does what [question] asked about; it stays open until AdGuard has answered, and longer when that was a refusal. */
    fun importRules(question: AdGuardImportQuestion, mode: AdGuardRuleImportMode): Boolean {
        _state.update { it.copy(importError = null) }
        return when (mode) {
            // Worked out again on AdGuard's list: a rule the website added meanwhile stays.
            AdGuardRuleImportMode.Add -> change(
                AdGuardRulesDone.Imported,
                { list -> adGuardRuleImport(list, question.lines.rules, mode).after },
                ::importAnswered,
            )
            AdGuardRuleImportMode.Replace -> change(
                AdGuardRulesDone.Replaced,
                replaceAllUserRules(expected = question.current, new = question.replace.after),
                ::importAnswered,
            )
        }
    }

    private fun importAnswered(done: AdGuardListEditDone<String>) {
        if (done.applied || done.outcome is AdGuardListEdit.Unchanged) return closeImport()
        // The question covers the page's own message, so it says it itself. Signed out has none: there the page takes over.
        val error = takeError() ?: return closeImport()
        _state.update { it.copy(importError = error) }
    }

    /** The page's message about a change that failed, taken over by a dialog or the editor. */
    fun takeError(): AdGuardSettingWriteError? =
        (page.state.value.notice as? AdGuardSettingsNotice.Failed)?.error.also { page.consumeNotice() }

    /** "Save as" gave back [destination]; [text] is `null` when there is nothing to save any more. */
    fun export(destination: String?, text: String?) {
        if (destination == null) return
        scope.launch {
            val saved = text != null && files.write(destination, text.toByteArray())
            // Android has created the file already: without its content it goes again.
            if (!saved) files.discard(destination)
            say(if (saved) AdGuardRulesMessage.Exported else AdGuardRulesMessage.NotExported)
        }
    }

    fun say(message: AdGuardRulesMessage) = _state.update { it.copy(message = message) }

    /** After the page showed [shown]; a newer message stays. */
    fun consumeMessage(shown: AdGuardRulesMessage) = _state.update { if (it.message === shown) it.copy(message = null) else it }

    /** Another account or server is shown: nothing of the last one may be left. */
    fun reset() {
        readJob?.cancel()
        undo = null
        _state.value = AdGuardRulesBulkState()
    }
}
