package org.rafee_m.dnshub.domain.adguard

import java.net.IDN

// AdGuard DNS user rules as the website shows and writes them (plan 2026-12-18-adguard-user-rules, Task 3; facts
// [live 2026-12-18] in docs/API.md §3.5). Pure Kotlin, no Android: the User rules page and the Logs tab's
// "Block / Unblock domain" (AdGuardLogRules.kt) use the same rules.
//
// AdGuard stores rules as plain text and checks only their length, so everything here is about what the *website*
// does, so that the app and the website read and write the same list the same way:
// - `||example.org^` blocks example.org and its subdomains; `@@||example.org^` unblocks them;
// - a line starting with `!` or `#` is a comment;
// - a rule switched off with the website's checkbox is stored as `!rule<rule>` (its bundle: `/^[!#]rule/`).
// The website parses rules with AdGuard's full rule library; the app only needs to tell these shapes apart and calls
// everything else "Custom", as the website does for rules with extra options.

/** The longest rule AdGuard stores (`UserRulesSettingsUpdate.rules[]`, maxLength 1024; live 2026-12-18). */
const val ADGUARD_RULE_MAX_LENGTH = 1024

/** How the website labels a rule: *Blocked*, *Unblocked*, *Custom*, or a comment (no label, no switch). */
enum class AdGuardRuleKind { Blocked, Unblocked, Custom, Comment }

/**
 * One stored rule as the page shows it.
 *
 * @param stored the text exactly as AdGuard stores it; every change finds the rule by this text.
 * @param shown the domain for Blocked/Unblocked, the text without its mark for a comment, the whole rule otherwise.
 * @param on `false` for a rule switched off (`!rule…`); comments are always `true` and have no switch.
 */
data class AdGuardUserRuleRow(val stored: String, val kind: AdGuardRuleKind, val shown: String, val on: Boolean)

/** The four choices of the website's "Add user rule" dialog, in its order. */
enum class AdGuardRuleType { BlockDomain, UnblockDomain, Custom, Comment }

/**
 * Why the dialog can't save what was typed. [LineBreak]: AdGuard stores one rule per list entry, so text with a line
 * break (e.g. pasted) would be one entry holding two lines, which the website shows and edits as two. [NoAsciiForm]: a custom
 * rule holds a name the app can't write safely in the form DNS carries ([adGuardAsciiDomain]).
 */
enum class AdGuardRuleInputError { Empty, NotDomainOrIp, TooLong, Duplicate, LineBreak, NoAsciiForm }

/** What the dialog would store: [Valid.rule] is the exact text to write, or why it can't. */
sealed interface AdGuardRuleInput {
    data class Valid(val rule: String) : AdGuardRuleInput
    data class Invalid(val error: AdGuardRuleInputError) : AdGuardRuleInput
}

private val OFF = Regex("^[!#]rule")
private const val OFF_MARK = "!rule"
private val BLOCK = Regex("""^\|\|(.+)\^$""")
private val UNBLOCK = Regex("""^@@\|\|(.+)\^$""")

/**
 * How many of [rules] count towards the plan's limit for rules: all but the lines with `!`, so comments and switched-off rules are
 * free. `#` comments and blank entries count [live 2026-12-18]. The free ones have a limit of their own, per server, that no
 * call shows: 199 on the free plan [live 2026-12-26].
 */
fun countedUserRules(rules: List<String>): Int = rules.count { !it.startsWith("!") }

/**
 * Whether the account's counter ([used]) holds more than this server's [rules]: those of other servers, or those of custom blocklists,
 * which share the limit [live 2026-12-27, docs/API.md §3.5 "Custom blocklists, measured"]. Without a word about them "6 of 100" above
 * two rules looks like a mistake. `false` while the rules aren't known.
 */
fun rulesCountedElsewhere(used: Long, rules: List<String>?): Boolean = rules != null && used > countedUserRules(rules)

/** Reads one stored rule. */
fun adGuardUserRuleRow(stored: String): AdGuardUserRuleRow {
    val off = OFF.containsMatchIn(stored)
    val active = activeForm(stored)
    val row = activeRow(active)
    // Switched off, the rest is shown as a rule even when it looks like a comment: it has a switch, as on the website.
    if (off && row.kind == AdGuardRuleKind.Comment) return AdGuardUserRuleRow(stored, AdGuardRuleKind.Custom, active, on = false)
    return row.copy(stored = stored, on = !off)
}

private fun activeRow(text: String): AdGuardUserRuleRow {
    if (text.startsWith("!") || text.startsWith("#")) {
        return AdGuardUserRuleRow(text, AdGuardRuleKind.Comment, text.drop(1).trim(), on = true)
    }
    BLOCK.matchEntire(text)?.groupValues?.get(1)?.takeIf(::isDomainOrIp)?.let {
        return AdGuardUserRuleRow(text, AdGuardRuleKind.Blocked, it, on = true)
    }
    UNBLOCK.matchEntire(text)?.groupValues?.get(1)?.takeIf(::isDomainOrIp)?.let {
        return AdGuardUserRuleRow(text, AdGuardRuleKind.Unblocked, it, on = true)
    }
    return AdGuardUserRuleRow(text, AdGuardRuleKind.Custom, text, on = true)
}

/** The rule without the website's "switched off" mark: what it does when it is on. */
internal fun activeForm(stored: String): String = stored.replaceFirst(OFF, "")

/** The rule as the delete question names it: what it does, without the mark of a switched-off one (the list says "Off"). */
fun AdGuardUserRuleRow.ruleText(): String = activeForm(stored).ifBlank { stored }

/** The dialog type an edit of this row opens with. */
fun AdGuardUserRuleRow.editType(): AdGuardRuleType = when (kind) {
    AdGuardRuleKind.Blocked -> AdGuardRuleType.BlockDomain
    AdGuardRuleKind.Unblocked -> AdGuardRuleType.UnblockDomain
    AdGuardRuleKind.Custom -> AdGuardRuleType.Custom
    AdGuardRuleKind.Comment -> AdGuardRuleType.Comment
}

/** The text an edit of this row opens with (the domain, the comment's text, or the rule). */
fun AdGuardUserRuleRow.editText(): String = shown

/**
 * What the dialog stores for [typed] (trimmed) as [type]: `||x^`, `@@||x^`, the rule itself, or `!text`. A domain is
 * written in the form DNS carries ([adGuardAsciiDomain]).
 *
 * [existing] is the list as the page shows it; a rule that is already there, on or off, is a [AdGuardRuleInputError.
 * Duplicate] (it would do nothing and use up the account's limit). When editing, [replacing] is the stored rule being
 * changed: it doesn't count as a duplicate, and a rule that was off stays off.
 */
fun buildAdGuardRule(
    type: AdGuardRuleType,
    typed: String,
    existing: List<String>,
    replacing: String? = null,
): AdGuardRuleInput {
    val text = typed.trim()
    if (text.isEmpty()) return AdGuardRuleInput.Invalid(AdGuardRuleInputError.Empty)
    if ('\n' in text || '\r' in text) return AdGuardRuleInput.Invalid(AdGuardRuleInputError.LineBreak)
    val rule = when (type) {
        AdGuardRuleType.BlockDomain, AdGuardRuleType.UnblockDomain -> {
            if (!isDomainOrIp(text)) return AdGuardRuleInput.Invalid(AdGuardRuleInputError.NotDomainOrIp)
            val name = adGuardAsciiDomain(text)
                ?: return AdGuardRuleInput.Invalid(AdGuardRuleInputError.NotDomainOrIp)
            if (type == AdGuardRuleType.BlockDomain) "||$name^" else "@@||$name^"
        }
        AdGuardRuleType.Custom ->
            adGuardAsciiRule(text) ?: return AdGuardRuleInput.Invalid(AdGuardRuleInputError.NoAsciiForm)
        // "!rule of thumb" would read as a switched-off rule " of thumb", so such a comment gets a space.
        AdGuardRuleType.Comment -> ("!$text").let { if (OFF.containsMatchIn(it)) "! $text" else it }
    }
    val stored = if (replacing != null && OFF.containsMatchIn(replacing)) OFF_MARK + rule else rule
    if (stored.length > ADGUARD_RULE_MAX_LENGTH) return AdGuardRuleInput.Invalid(AdGuardRuleInputError.TooLong)
    val others = existing.toMutableList().apply { replacing?.let(::remove) }
    if (others.any { activeForm(it) == activeForm(stored) }) {
        return AdGuardRuleInput.Invalid(AdGuardRuleInputError.Duplicate)
    }
    return AdGuardRuleInput.Valid(stored)
}

// The list edits below go to `editServerList`, which hands each the list **as AdGuard stores it now** (not the page's
// copy). Each finds its rule by text, never by position, and returns `null` to refuse when the rule isn't there any
// more, or is already there, so a change made on the website meanwhile is never overwritten.

/** Adds [rule] at the top, as the website does; refuses when it (or its switched-off form) is already there. */
fun addUserRule(rule: String): (List<String>) -> List<String>? = { list ->
    if (list.any { activeForm(it) == activeForm(rule) }) null else listOf(rule) + list
}

/**
 * Makes sure that [KEEP_ADGUARD_OPEN] is there and on. Nothing changes when a rule keeps [apiHost] open already, this one or a wider one; one
 * that is there but switched off is switched on, for adding it once more would be refused.
 */
fun keepAdGuardOpenRule(apiHost: String): (List<String>) -> List<String>? = { rules ->
    val asleep = rules.firstOrNull { activeForm(it) == KEEP_ADGUARD_OPEN }
    when {
        keepsOpen(rulesOn = true, rules, apiHost) -> rules
        asleep != null -> setUserRuleOn(asleep, on = true)(rules)
        else -> addUserRule(KEEP_ADGUARD_OPEN)(rules)
    }
}

/** Replaces [old] with [new] in place; refuses when [old] is gone or [new] is already another entry. */
fun replaceUserRule(old: String, new: String): (List<String>) -> List<String>? = { list ->
    val index = list.indexOf(old)
    when {
        index < 0 -> null
        list.filterIndexed { i, it -> i != index && activeForm(it) == activeForm(new) }.isNotEmpty() -> null
        else -> list.toMutableList().also { it[index] = new }
    }
}

/** Removes one entry equal to [old]; refuses when there is none. */
fun removeUserRule(old: String): (List<String>) -> List<String>? = { list ->
    val index = list.indexOf(old)
    if (index < 0) null else list.toMutableList().also { it.removeAt(index) }
}

/** Switches [old] on (strips the website's `!rule` mark) or off (adds it); refuses when [old] is gone. */
fun setUserRuleOn(old: String, on: Boolean): (List<String>) -> List<String>? = { list ->
    val index = list.indexOf(old)
    if (index < 0) {
        null
    } else {
        val isOff = OFF.containsMatchIn(old)
        val new = when {
            on && isOff -> activeForm(old)
            !on && !isOff -> OFF_MARK + old
            else -> old
        }
        list.toMutableList().also { it[index] = new }
    }
}

/**
 * Whether [text] is a domain name or an IPv4/IPv6 address, as the website's "Domain name or IP address" field asks.
 * Plain string checks: `android.util.Patterns` is only a stub in JVM tests, and `InetAddress.getByName` would look a
 * name up on the network.
 */
fun isDomainOrIp(text: String): Boolean = isIpv4(text) || isIpv6(text) || isDomain(text)

/**
 * [domain] as DNS carries it: international names in their ASCII form (`münchen.de` → `xn--mnchen-3ya.de`), anything
 * already ASCII exactly as given. `null` when there is no safe conversion.
 *
 * Why: a DNS request can only hold ASCII letters, so AdGuard compares rules with the `xn--` form. It stores
 * `||münchen.de^` without complaint, and the rule then never matches [live 2026-12-23].
 *
 * `java.net.IDN` follows the older IDNA 2003 standard. For four characters it gives **another domain** than browsers
 * do today: `ß` becomes `ss`, the Greek final `ς` becomes `σ`, and the two invisible joiners disappear. Such a name is
 * refused rather than blocked under the wrong name; its `xn--` form can still be typed.
 * https://unicode.org/reports/tr46/#Deviations
 */
fun adGuardAsciiDomain(domain: String): String? {
    if (domain.all { it.code < 0x80 }) return domain
    if (domain.any { it in IDNA_DEVIATIONS }) return null
    // IDN throws IllegalArgumentException for a label that is too long or holds a forbidden character.
    val ascii = try {
        IDN.toASCII(domain)
    } catch (_: IllegalArgumentException) {
        return null
    }
    return ascii.takeIf(::isDomain)
}

/**
 * [rule] with every international name in it as DNS carries it ([adGuardAsciiDomain]), else unchanged; `null` when a name has
 * no safe form. Without this a rule like `||münchen.de^$important` is stored, counted and never applies.
 *
 * The name can stand anywhere (`||name^`, `0.0.0.0 name`, `$denyallow=name`), so every word with such letters is converted, as
 * the website does. Not in a comment, where words are only words, nor in a `/pattern/` or `$client=name` (a device's name as the
 * user wrote it): there it would change the meaning.
 */
fun adGuardAsciiRule(rule: String): String? {
    if (rule.all { it.code < 0x80 }) return rule
    val active = activeForm(rule).trimStart()
    if (active.startsWith("!") || active.startsWith("#") || active.removePrefix("@@").startsWith("/")) return rule
    var safe = true
    // Either something to leave alone, taken whole, or a word that may be a name.
    val ascii = KEPT_OR_WORD.replace(rule) { found ->
        if (found.groups[1] != null) found.value else adGuardAsciiDomain(found.value) ?: found.value.also { safe = false }
    }
    return ascii.takeIf { safe }
}

/** A note behind a rule of a hosts file (` # …`), or the value of `$client`, which ends at a comma outside of quotes. */
private const val KEPT = """\s#.*|(?<=[$,])client=(?:'[^']*'|"[^"]*"|[^,'"])*"""

/** Letters, digits, marks and hyphens of any script, and the two invisible joiners a name may hold. */
private val KEPT_OR_WORD = Regex("($KEPT)|[\\p{L}\\p{N}\\p{M}\\u200C\\u200D-]+")

private const val IDNA_DEVIATIONS = "ßς\u200C\u200D"

private fun isIpv4(text: String): Boolean {
    val parts = text.split('.')
    return parts.size == 4 && parts.all { part ->
        // ASCII digits only: Char.isDigit also accepts other scripts' digits, which toInt() would read.
        part.length in 1..3 && part.all { it in '0'..'9' } && part.toInt() <= 255
    }
}

internal fun isIpv6(text: String): Boolean {
    if (':' !in text || text.any { !(it == ':' || it in '0'..'9' || it.lowercaseChar() in 'a'..'f') }) return false
    val compressed = text.split("::")
    if (compressed.size > 2) return false
    val groups = compressed.filter(String::isNotEmpty).flatMap { it.split(':') }
    if (groups.any { it.isEmpty() || it.length > 4 }) return false
    return if (compressed.size == 2) groups.size <= 7 else groups.size == 8
}

internal fun isDomain(text: String): Boolean {
    if (text.isEmpty() || text.length > 253 || text.endsWith('.')) return false
    val labels = text.split('.')
    val wellFormed = labels.all { label ->
        label.length in 1..63 &&
            label.all { it.isLetterOrDigit() || it == '-' || it == '_' } &&
            !label.startsWith('-') && !label.endsWith('-')
    }
    // All-digit labels are an IPv4 address, checked above; "1.2.3" is neither.
    return wellFormed && !labels.all { label -> label.all(Char::isDigit) }
}
