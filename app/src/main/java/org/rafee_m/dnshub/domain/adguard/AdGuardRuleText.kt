package org.rafee_m.dnshub.domain.adguard

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

// AdGuard user rules as text: a file to import, a file to export, and the editor (plan
// 2026-12-26-adguard-rules-import-export, Task 2). Pure Kotlin, no Android.
//
// A text file looks simple and isn't. Windows ends a line with two characters (`\r\n`), Linux with one, and some programs put
// an invisible "byte order mark" in front of the first letter. AdGuard stores all of that as part of the rule: with the mark a
// rule never applies, with a `\r` it is another rule than the same one without [live 2026-12-26, docs/API.md §3.5]. So there is
// one way from text to rules, `adGuardRuleLines`, and everything uses it.

/** Why a line can't be stored: over [ADGUARD_RULE_MAX_LENGTH], or with a name that has no safe `xn--` form ([adGuardAsciiRule]). */
enum class AdGuardRuleLineProblem { TooLong, NoAsciiForm }

/**
 * @param rules the lines that can be stored, in their order, ready to send.
 * @param problems the lines that can't, by their number in the text (the first line is 1).
 * @param freedComments how many `#` lines were written with `!`.
 */
class AdGuardRuleLines(
    val rules: List<String>,
    val problems: Map<Int, AdGuardRuleLineProblem>,
    val freedComments: Int,
) {
    // A user's rules say which sites matter to them: never in a log.
    override fun toString(): String = "AdGuardRuleLines(${rules.size} rules, ${problems.size} problems)"
}

/**
 * [text] as rules, one per line, without blank lines and outer spaces, names as DNS carries them.
 *
 * @param freeComments write `# comment` as `! comment`: it means the same, but AdGuard counts `#` lines as rules and `!` lines
 *   not ([countedUserRules]). For files (a hosts file starts with many); in the editor the user sees what is stored, so there
 *   nothing is changed.
 */
fun adGuardRuleLines(text: String, freeComments: Boolean): AdGuardRuleLines {
    val rules = mutableListOf<String>()
    val problems = mutableMapOf<Int, AdGuardRuleLineProblem>()
    var freed = 0
    // lineSequence knows all three line ends.
    text.removePrefix(BYTE_ORDER_MARK).lineSequence().forEachIndexed { index, line ->
        var rule = line.trim()
        if (rule.isEmpty()) return@forEachIndexed
        if (freeComments && rule.startsWith("#")) {
            rule = "!" + rule.drop(1)
            freed++
        }
        val ascii = adGuardAsciiRule(rule)
        when {
            ascii == null -> problems[index + 1] = AdGuardRuleLineProblem.NoAsciiForm
            ascii.length > ADGUARD_RULE_MAX_LENGTH -> problems[index + 1] = AdGuardRuleLineProblem.TooLong
            else -> rules += ascii
        }
    }
    return AdGuardRuleLines(rules, problems, freed)
}

/** [rules] as the text of a file or of the editor, exactly as stored (also what the website exports). */
fun adGuardRulesText(rules: List<String>): String = rules.joinToString("\n")

private const val BYTE_ORDER_MARK = "\uFEFF"

/** The biggest file that is read: AdGuard refuses a request between 900 KB and 1.1 MB [live 2026-12-26]. */
const val ADGUARD_RULE_FILE_MAX = 1_000_000

/** What a chosen file holds. */
sealed interface AdGuardRuleFile {
    class Text(val text: String) : AdGuardRuleFile {
        override fun toString(): String = "Text(${text.length})"
    }

    /** A photo, a PDF, or text in an old encoding: guessing at it would store broken rules. */
    data object NotText : AdGuardRuleFile
    data object Empty : AdGuardRuleFile
    data object TooBig : AdGuardRuleFile
}

/**
 * Reads the bytes of a chosen file as UTF-8 text. `String(bytes)` would quietly put a replacement character for every byte it
 * can't read; a decoder told to REPORT says that this is no such text.
 * https://docs.oracle.com/javase/8/docs/api/java/nio/charset/CharsetDecoder.html
 */
fun adGuardRuleFile(bytes: ByteArray): AdGuardRuleFile {
    if (bytes.size > ADGUARD_RULE_FILE_MAX) return AdGuardRuleFile.TooBig
    // No text holds a zero byte, and AdGuard drops an entry with one without a word [live 2026-12-26].
    if (bytes.any { it == 0.toByte() }) return AdGuardRuleFile.NotText
    val text = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    } catch (_: CharacterCodingException) {
        return AdGuardRuleFile.NotText
    }
    return if (text.removePrefix(BYTE_ORDER_MARK).isBlank()) AdGuardRuleFile.Empty else AdGuardRuleFile.Text(text)
}

/** The website's two ways to import. */
enum class AdGuardRuleImportMode { Add, Replace }

/**
 * What an import would do, for the question before it.
 *
 * @param after the list as it would be.
 * @param addedRules new rules (switched-off ones too); [addedComments] new comments.
 * @param alreadyThere lines of the file that change nothing: the rule is there already, on or off, or twice in the file.
 * @param removed entries of the list that would go.
 * @param unblocking how many rules would newly unblock something: they win over blocklists and parental control.
 */
class AdGuardRuleImport(
    val after: List<String>,
    val addedRules: Int,
    val addedComments: Int,
    val alreadyThere: Int,
    val removed: Int,
    val unblocking: Int,
    val changes: Boolean,
) {
    override fun toString(): String = "AdGuardRuleImport($addedRules, $addedComments, $alreadyThere, $removed, $unblocking)"
}

/** What importing the lines [imported] into [current] would do. New ones go to the end, as on the website. */
fun adGuardRuleImport(current: List<String>, imported: List<String>, mode: AdGuardRuleImportMode): AdGuardRuleImport {
    val base = if (mode == AdGuardRuleImportMode.Add) current else emptyList()
    val stored = base.toHashSet()
    val seen = base.mapTo(HashSet(), ::activeForm)
    // A rule counts once, whether it is on or off. A comment may repeat inside the file ("!" between two parts).
    val new = imported.filter { line ->
        if (isRuleComment(line)) line !in stored else seen.add(activeForm(line))
    }
    val after = base + new
    val before = current.toHashSet()
    val kept = after.toHashSet()
    val added = new.filter { it !in before }
    return AdGuardRuleImport(
        after = after,
        addedRules = added.count { !isRuleComment(it) },
        addedComments = added.count(::isRuleComment),
        alreadyThere = imported.size - added.size,
        removed = current.count { it !in kept },
        unblocking = added.count { it.startsWith("@@") },
        changes = after != current,
    )
}

/** `! note` or `# note`, but not a switched-off rule. */
private fun isRuleComment(line: String): Boolean = adGuardUserRuleRow(line).kind == AdGuardRuleKind.Comment

/**
 * Replaces all rules, for `editServerList`: only while AdGuard's list is still exactly [expected], what the user saw when they
 * decided. Otherwise something was changed on the website or another phone, and replacing would delete it without a word: refused.
 * A list that is [new] already is fine too: AdGuard took an earlier try whose answer got lost.
 * Used for *Replace*, for saving the editor and for *Undo* (back from what the change made to what was there).
 */
fun replaceAllUserRules(expected: List<String>, new: List<String>): (List<String>) -> List<String>? =
    { list -> if (list == expected || list == new) new else null }
