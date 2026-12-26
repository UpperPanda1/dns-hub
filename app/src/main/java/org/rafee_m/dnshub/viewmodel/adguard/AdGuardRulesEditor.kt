package org.rafee_m.dnshub.viewmodel.adguard

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEdit
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleLines
import org.rafee_m.dnshub.domain.adguard.adGuardRuleLines
import org.rafee_m.dnshub.domain.adguard.adGuardRulesText
import org.rafee_m.dnshub.domain.adguard.replaceAllUserRules

/**
 * The open editor.
 *
 * @param text what is written there now.
 * @param revision goes up when the app itself puts another text there (a file, "Load again"), so the text field starts afresh.
 * @param base AdGuard's rules when the editor opened: saving is refused when they are others by then (RI4).
 * @param check [text] as rules, worked out shortly after the last key; `null` until the first time.
 * @param conflict AdGuard's rules now, after a save was refused because they had changed.
 */
data class AdGuardRulesEditorState(
    val text: String,
    val revision: Int,
    val base: List<String>,
    val check: AdGuardRuleLines? = null,
    val conflict: List<String>? = null,
) {
    /** Whether there is something to lose. Works through the whole text, so not for every key. */
    val changed: Boolean get() = text != adGuardRulesText(base)

    override fun toString(): String = "AdGuardRulesEditorState(${text.length}, $revision)"
}

/**
 * All rules of a server as one text (plan 2026-12-26-adguard-rules-import-export, Task 5). A plain class in the ViewModel's [scope].
 *
 * The text lives here and not in the saved state of the screen: it survives turning the phone, and a long list would be more than
 * Android takes there (https://developer.android.com/topic/libraries/architecture/saving-states).
 *
 * @param rules the rules the page shows; `null` while unknown.
 */
class AdGuardRulesEditor(
    private val scope: CoroutineScope,
    private val bulk: AdGuardRulesBulk,
    private val cpu: CoroutineDispatcher,
    private val rules: () -> List<String>?,
) {
    private val _state = MutableStateFlow<AdGuardRulesEditorState?>(null)

    /** `null` while the editor is closed. */
    val state: StateFlow<AdGuardRulesEditorState?> = _state.asStateFlow()

    private var checkJob: Job? = null
    private var textBeforeFile: String? = null
    private var revisions = 0

    /**
     * Opens with AdGuard's rules, or with [text] (an import that was too long). `false` while the rules aren't known. Text that was
     * never saved nor given up is still there: the page can close without the user, when the sign-in ends.
     */
    fun open(text: String? = null): Boolean {
        if (text == null && _state.value?.changed == true) return true
        val base = rules() ?: return false
        bulk.forgetUndo()
        textBeforeFile = null
        _state.value = AdGuardRulesEditorState(text ?: adGuardRulesText(base), ++revisions, base)
        check(wait = false)
        return true
    }

    fun close() {
        checkJob?.cancel()
        if (_state.value != null) bulk.stopReading()
        textBeforeFile = null
        _state.value = null
    }

    /** The field with [revision] holds [text]; one that has been replaced since has no say any more. */
    fun type(text: String, revision: Int) {
        val open = _state.value ?: return
        if (open.revision != revision || open.text == text) return
        _state.value = open.copy(text = text)
        check(wait = true)
    }

    /** Counts the rules and finds lines that can't be stored; while typing only once the keys rest, for a list can be long. */
    private fun check(wait: Boolean) {
        checkJob?.cancel()
        checkJob = scope.launch {
            if (wait) delay(TYPING_PAUSE_MILLIS)
            val text = _state.value?.text ?: return@launch
            val lines = withContext(cpu) { adGuardRuleLines(text, freeComments = false) }
            _state.update { if (it?.text == text) it.copy(check = lines) else it }
        }
    }

    /** Import inside the editor: the file takes the place of the text, as on the website, but with a way back. */
    fun fileChosen(source: String?) = bulk.read(source) { file ->
        // Lines as they are stored, so that nothing invisible gets into the field.
        val text = withContext(cpu) { adGuardRulesText(file.removePrefix("\uFEFF").lines()) }
        val open = _state.value ?: return@read
        textBeforeFile = open.text
        put(open, text)
        bulk.say(AdGuardRulesMessage.TextReplaced)
    }

    fun undoFile() {
        val open = _state.value ?: return
        put(open, textBeforeFile ?: return)
        textBeforeFile = null
    }

    private fun put(open: AdGuardRulesEditorState, text: String) {
        _state.value = open.copy(text = text, revision = ++revisions, check = null)
        check(wait = false)
    }

    /** The rules the text holds now, without waiting for the count; `null` when a line can't be stored (then it is shown). */
    fun rulesNow(): List<String>? {
        val open = _state.value ?: return null
        val lines = adGuardRuleLines(open.text, freeComments = false)
        _state.value = open.copy(check = lines)
        return lines.rules.takeIf { lines.problems.isEmpty() }
    }

    /**
     * Saves. The editor closes once AdGuard has the rules; when it hasn't, the text stays, whatever the reason. `false` when it
     * can't be saved now.
     */
    fun save(): Boolean {
        val open = _state.value ?: return false
        // Rules from the website may look other than the app would write them (spaces, blank lines): no key, no change.
        val new = if (open.changed) rulesNow() ?: return false else open.base
        if (new == open.base) {
            close()
            return true
        }
        return bulk.change(AdGuardRulesDone.Saved, replaceAllUserRules(expected = open.base, new = new)) { done ->
            val outcome = done.outcome
            when {
                done.applied || outcome is AdGuardListEdit.Unchanged -> close()
                outcome is AdGuardListEdit.Refused -> {
                    // Its own question says it better than the page's message.
                    bulk.takeError()
                    _state.update { it?.copy(conflict = outcome.list) }
                }
            }
        }
    }

    /** The rules changed elsewhere: take those and give up the text. */
    fun loadAgain() {
        val open = _state.value ?: return
        val now = open.conflict ?: return
        put(open.copy(base = now, conflict = null), adGuardRulesText(now))
    }

    fun keepText() = _state.update { it?.copy(conflict = null) }

    private companion object {
        const val TYPING_PAUSE_MILLIS = 300L
    }
}
