package org.rafee_m.dnshub.domain.adguard

import java.util.regex.PatternSyntaxException

// Access settings of an AdGuard server: who may use it and which domains it refuses (plan 2026-12-24-adguard-access, Task 1).
// Pure Kotlin, no Android. Every rule here was measured with real DNS requests [live 2026-12-24, docs/API.md §3.5].
//
// Access isn't filtering. A *blocked* site gets a proper answer and a row in the log; a request that Access *refuses* gets
// an error and is in no log. And AdGuard checks almost nothing: `*` or `münchen.de` is stored, counts towards the limit and
// does nothing. So the app says what each entry covers, refuses what would do nothing, and asks before a change that would
// lock this phone out: with Private DNS on, the app itself finds AdGuard through the server it is changing.

/** The page's three lists, in the website's order. */
enum class AdGuardAccessList { AllowedClients, DisallowedClients, DisallowedDomains }

/**
 * What an entry covers. [Custom] is anything only AdGuard can judge (a pattern, an exception, extra options). [StopsServer] is
 * a network number that AdGuard stores but can't use; see [MAX_NETWORK_NUMBER].
 */
enum class AdGuardAccessKind { Address, Range, Network, NameOnly, BelowOnly, NameAndBelow, NoEffect, StopsServer, Custom }

/** One stored entry; [stored] is the text exactly as AdGuard keeps it, and every change finds the entry by it. */
data class AdGuardAccessRow(val stored: String, val kind: AdGuardAccessKind) {
    /** Addresses and sites are personal: never in a log line or crash report. */
    override fun toString(): String = "AdGuardAccessRow($kind)"
}

/** Why a typed entry can't be saved. */
enum class AdGuardAccessError { NotClient, StopsServer, NotDomain, WebAddress, NoEffect, TooLong, Duplicate }

/** What the dialog would store: every entry typed (one per line), or the first line that can't be stored. */
sealed interface AdGuardAccessInput {
    data object Empty : AdGuardAccessInput
    data class Valid(val entries: List<String>) : AdGuardAccessInput {
        override fun toString(): String = "Valid(${entries.size})"
    }
    data class Invalid(val value: String, val error: AdGuardAccessError) : AdGuardAccessInput {
        override fun toString(): String = "Invalid($error)"
    }
}

fun adGuardAccessRow(list: AdGuardAccessList, stored: String): AdGuardAccessRow =
    AdGuardAccessRow(stored, if (list == AdGuardAccessList.DisallowedDomains) domainKind(stored) else clientKind(stored))

private fun clientKind(stored: String): AdGuardAccessKind = when {
    NETWORK_NUMBER.matches(stored) ->
        if (networkNumber(stored) in 1..MAX_NETWORK_NUMBER) AdGuardAccessKind.Network else AdGuardAccessKind.StopsServer
    '/' in stored -> AdGuardAccessKind.Range
    isIpv4Strict(stored) || isIpv6Strict(stored) -> AdGuardAccessKind.Address
    else -> AdGuardAccessKind.Custom
}

private fun domainKind(stored: String): AdGuardAccessKind {
    if (hasNoEffect(stored) || "://" in stored) return AdGuardAccessKind.NoEffect
    val form = DomainForm.of(stored) ?: return if (isUnmatchable(stored)) AdGuardAccessKind.NoEffect else AdGuardAccessKind.Custom
    return when {
        // DNS carries only ASCII, and AdGuard compares the text: `münchen.de` and `example.com.` never match.
        !isAscii(form.domain) || form.domain.endsWith('.') -> AdGuardAccessKind.NoEffect
        !isDomain(form.domain) || form.rest.isNotEmpty() -> AdGuardAccessKind.Custom
        else -> when (form.prefix) {
            "" -> AdGuardAccessKind.NameOnly
            "*." -> AdGuardAccessKind.BelowOnly
            "||" -> AdGuardAccessKind.NameAndBelow
            else -> AdGuardAccessKind.Custom
        }
    }
}

/** `||example.org^` for an entry that covers only the name, or only the names below it; `null` for every other. */
fun widerAccessEntry(entry: String): String? = when (domainKind(entry)) {
    AdGuardAccessKind.NameOnly -> "||$entry^"
    AdGuardAccessKind.BelowOnly -> "||${entry.removePrefix("*.")}^"
    else -> null
}

/**
 * Reads what was typed or pasted for [list], one entry per line as in the website's text fields.
 *
 * All or nothing: the first line that can't be stored is named, and nothing is sent, so nobody has to find out which of
 * thirty pasted lines went in. An entry that is stored already is skipped (it would do nothing and use up the limit); only
 * when nothing new is left is that a [AdGuardAccessError.Duplicate].
 *
 * @param existing the list as the page shows it.
 * @param replacing the stored entry being edited; it is no duplicate of itself.
 */
fun buildAccessEntries(list: AdGuardAccessList, typed: String, existing: List<String>, replacing: String? = null): AdGuardAccessInput {
    val lines = typed.lines().map(String::trim).filter(String::isNotEmpty)
    if (lines.isEmpty()) return AdGuardAccessInput.Empty
    val entries = lines.map { line ->
        when (val entry = if (list == AdGuardAccessList.DisallowedDomains) domainEntry(line) else clientEntry(line)) {
            is Entry.Good -> entry.text
            is Entry.Bad -> return AdGuardAccessInput.Invalid(line, entry.error)
        }
    }.distinctBy(String::lowercase)
    val others = existing.toMutableList().apply { replacing?.let(::remove) }
    val new = entries.filterNot { entry -> others.any { it.equals(entry, ignoreCase = true) } }
    return if (new.isEmpty()) AdGuardAccessInput.Invalid(entries.first(), AdGuardAccessError.Duplicate) else AdGuardAccessInput.Valid(new)
}

private sealed interface Entry {
    class Good(val text: String) : Entry
    class Bad(val error: AdGuardAccessError) : Entry
}

// --- clients ---

/** `1234`, `AS1234`, `as 1234`: the number of a provider's or company's network (https://en.wikipedia.org/wiki/Autonomous_system_(Internet)). */
private val NETWORK_NUMBER = Regex("""(?:ASN? ?)?0*([0-9]{1,10})""", RegexOption.IGNORE_CASE)

/**
 * The highest network number AdGuard's DNS servers can use: 2^31 - 1 [live 2026-12-25]. The API also stores the ones up to
 * 4294967294, which real private networks have, but from then on the DNS servers take over **no change at all** to this server,
 * not even a user rule, until the entry is gone. Neither AdGuard's API nor its website says so.
 */
private const val MAX_NETWORK_NUMBER = 2_147_483_647L

/** The highest number AdGuard's API stores; it refuses 0 and 4294967295, both reserved [live 2026-12-24]. */
private const val MAX_STORED_NETWORK_NUMBER = 4_294_967_294L

private fun networkNumber(text: String): Long? = NETWORK_NUMBER.matchEntire(text)?.groupValues?.get(1)?.toLong()

/** AdGuard stores `1234` as `AS1234`, so that is what is written: the re-read is compared with it (AdGuard plan §0.14 L8). */
private fun clientEntry(text: String): Entry {
    networkNumber(text)?.let { number ->
        return when (number) {
            in 1..MAX_NETWORK_NUMBER -> Entry.Good("AS$number")
            in MAX_NETWORK_NUMBER..MAX_STORED_NETWORK_NUMBER -> Entry.Bad(AdGuardAccessError.StopsServer)
            else -> Entry.Bad(AdGuardAccessError.NotClient)
        }
    }
    val range = clientRange(text) ?: return Entry.Bad(AdGuardAccessError.NotClient)
    return Entry.Good(if ('/' in text) "${range.address}/${range.prefix}" else range.address)
}

private class ClientRange(val address: String, val prefix: Int, val ipv6: Boolean)

/** An address (a range of one) or a range `address/prefix`; `null` when it is neither. */
private fun clientRange(text: String): ClientRange? {
    val address = text.substringBefore('/')
    val ipv6 = ':' in address
    if (if (ipv6) !isIpv6Strict(address) else !isIpv4Strict(address)) return null
    val bits = if (ipv6) 128 else 32
    if ('/' !in text) return ClientRange(address, bits, ipv6)
    val prefix = text.substringAfter('/').takeIf { it.length in 1..3 && it.all { c -> c in '0'..'9' } }?.toInt() ?: return null
    return if (prefix <= bits) ClientRange(address, prefix, ipv6) else null
}

/** AdGuard refuses `01.2.3.4` [live 2026-12-24]: in some notations a leading zero means octal. */
internal fun isIpv4Strict(text: String): Boolean {
    val parts = text.split('.')
    return parts.size == 4 && parts.all { part ->
        part.length in 1..3 && part.all { it in '0'..'9' } && part.toInt() <= 255 && (part == "0" || !part.startsWith('0'))
    }
}

/** IPv6, also with an IPv4 address in its last 32 bits (`::ffff:1.2.3.4`), which stands for two groups. */
internal fun isIpv6Strict(text: String): Boolean {
    val last = text.substringAfterLast(':')
    if ('.' !in last) return isIpv6(text)
    return isIpv4Strict(last) && isIpv6(text.dropLast(last.length) + "0:0")
}

// --- domains ---

/** The four forms AdGuard's examples use, taken apart: `@@||` + `example.com` + `^$dnstype=A`. */
private class DomainForm(val prefix: String, val domain: String, val rest: String) {
    companion object {
        private val RULE = Regex("""((?:@@)?\|\|)([^/^$*|\s]+)\^(\$.*)?""")
        private val NAME = Regex("""(\*\.)?([^/^$*|\s@!#=,]+)""")

        fun of(text: String): DomainForm? =
            RULE.matchEntire(text)?.let { DomainForm(it.groupValues[1], it.groupValues[2], it.groupValues[3]) }
                ?: NAME.matchEntire(text)?.let { DomainForm(it.groupValues[1], it.groupValues[2], "") }
    }
}

/** Stored, counted and never matched [live 2026-12-24]: `*`, a comment, the website's "switched off" mark, a blank line. */
private fun hasNoEffect(text: String) = text.isBlank() || text == "*" || text.startsWith("!") || text.startsWith("#")

/** A rule, not a pattern, with letters DNS never carries: AdGuard compares it with the `xn--` form, so it can't match. */
private fun isUnmatchable(rule: String) = !rule.startsWith("/") && !isAscii(rule)

private fun isAscii(text: String) = text.all { it.code < 0x80 }

private fun domainEntry(text: String): Entry {
    if (text.length > ADGUARD_RULE_MAX_LENGTH) return Entry.Bad(AdGuardAccessError.TooLong)
    if (hasNoEffect(text)) return Entry.Bad(AdGuardAccessError.NoEffect)
    if ("://" in text) return Entry.Bad(AdGuardAccessError.WebAddress)
    val form = DomainForm.of(text)
    if (form == null) {
        return when {
            // Written like a rule: only AdGuard can judge it, so it is stored as typed.
            text.startsWith("/") || text.any { it in "|^$*@" } ->
                if (isUnmatchable(text)) Entry.Bad(AdGuardAccessError.NoEffect) else Entry.Good(text)
            '/' in text && isDomain(text.substringBefore('/')) -> Entry.Bad(AdGuardAccessError.WebAddress)
            else -> Entry.Bad(AdGuardAccessError.NotDomain)
        }
    }
    val rule = form.prefix.endsWith("||")
    val typedName = form.domain.removeSuffix(".")
    if (!isDomain(typedName)) return if (rule) Entry.Good(text) else Entry.Bad(AdGuardAccessError.NotDomain)
    val name = adGuardAsciiDomain(typedName) ?: return Entry.Bad(AdGuardAccessError.NoEffect)
    return Entry.Good(form.prefix + name + (if (rule) "^" else "") + form.rest)
}

// --- edits for `editServerList`: made on the list as AdGuard stores it now, `null` to refuse ---

/**
 * Adds [new] on top, or puts it in the place of [replacing]. What somebody added meanwhile isn't added twice; refuses when
 * nothing new is left or [replacing] is gone.
 */
fun saveAccessEntries(new: List<String>, replacing: String?): (List<String>) -> List<String>? = { list ->
    val place = if (replacing == null) 0 else list.indexOf(replacing)
    val others = if (replacing == null || place < 0) list else list.filterIndexed { index, _ -> index != place }
    val missing = new.filterNot { entry -> others.any { it.equals(entry, ignoreCase = true) } }
    if (place < 0 || missing.isEmpty()) null else others.take(place) + missing + others.drop(place)
}

/** Removes one entry equal to [stored]; refuses when there is none. */
fun removeAccessEntry(stored: String): (List<String>) -> List<String>? = { list ->
    val index = list.indexOf(stored)
    if (index < 0) null else list.filterIndexed { i, _ -> i != index }
}

// --- what locks out ---

/** What Access does now, as far as the lists say; an unknown list counts as empty. */
data class AdGuardAccessState(
    val enabled: Boolean,
    val allowed: List<String>,
    val disallowed: List<String>,
    val domains: List<String>,
) {
    override fun toString(): String = "AdGuardAccessState(enabled=$enabled, ${allowed.size}, ${disallowed.size}, ${domains.size})"
}

/** One change the page can make. */
sealed interface AdGuardAccessChange {
    data class Enable(val on: Boolean) : AdGuardAccessChange
    data class Save(val list: AdGuardAccessList, val entries: List<String>, val replacing: String?) : AdGuardAccessChange {
        override fun toString(): String = "Save($list, ${entries.size})"
    }
    data class Remove(val list: AdGuardAccessList, val stored: String) : AdGuardAccessChange {
        override fun toString(): String = "Remove($list)"
    }
}

/** What Access does after [change]; a change that would be refused changes nothing. */
fun AdGuardAccessState.after(change: AdGuardAccessChange): AdGuardAccessState = when (change) {
    is AdGuardAccessChange.Enable -> copy(enabled = change.on)
    is AdGuardAccessChange.Save -> edited(change.list, saveAccessEntries(change.entries, change.replacing))
    is AdGuardAccessChange.Remove -> edited(change.list, removeAccessEntry(change.stored))
}

private fun AdGuardAccessState.edited(list: AdGuardAccessList, edit: (List<String>) -> List<String>?) = when (list) {
    AdGuardAccessList.AllowedClients -> copy(allowed = edit(allowed) ?: allowed)
    AdGuardAccessList.DisallowedClients -> copy(disallowed = edit(disallowed) ?: disallowed)
    AdGuardAccessList.DisallowedDomains -> copy(domains = edit(domains) ?: domains)
}

/**
 * Why a change is asked about first. [Everybody]: it disallows more clients than any one network has. [AllowedRemoved]:
 * everybody else is disallowed, and one of the exceptions goes. [AdGuardItself]: the server would refuse the address the
 * app needs to undo it. [ExceptionGoes]: an own rule that kept that address open goes, so a blocked category or an own blocklist may.
 */
enum class AdGuardAccessRisk { Everybody, AllowedRemoved, AdGuardItself, ExceptionGoes }

/**
 * What the change from [before] to [after] could lock out; `null` when there is nothing to ask. Only what is **new** counts:
 * who sees the page isn't locked out by what applies already.
 *
 * The app can't know this phone's own address (the log names its network, never the address), so an ordinary address, range
 * or network isn't a risk here; the dialog reminds the user instead.
 *
 * @param apiHost the host the app's own requests go to (`ADGUARD_API_HOST`).
 */
fun accessRisk(before: AdGuardAccessState, after: AdGuardAccessState, apiHost: String): AdGuardAccessRisk? {
    if (!after.enabled) return null
    val wideBefore = if (before.enabled) before.disallowed.filter(::isWiderThanANetwork) else emptyList()
    val wide = after.disallowed.filter(::isWiderThanANetwork)
    return when {
        (wide - wideBefore.toSet()).isNotEmpty() -> AdGuardAccessRisk.Everybody
        wide.isNotEmpty() && (before.allowed - after.allowed.toSet()).isNotEmpty() -> AdGuardAccessRisk.AllowedRemoved
        accessRefuses(after, apiHost) && !accessRefuses(before, apiHost) -> AdGuardAccessRisk.AdGuardItself
        else -> null
    }
}

/** The largest blocks ever given to one organisation are `/8` (IPv4) and `/16` (IPv6): anything wider means "nearly everybody". */
private fun isWiderThanANetwork(client: String): Boolean =
    clientRange(client)?.let { it.prefix < if (it.ipv6) 16 else 8 } ?: false

/** Whether a disallowed entry covers most of the internet: everybody who isn't on the allowed list is refused. */
internal fun refusesNearlyEverybody(state: AdGuardAccessState): Boolean = state.enabled && state.disallowed.any(::isWiderThanANetwork)

/** Whether Access settings refuse [host] itself, whoever asks: the request then gets an error and is in no log. */
internal fun accessRefuses(state: AdGuardAccessState, host: String): Boolean =
    state.enabled && state.domains.any { ruleCoversHost(it, host) } && state.domains.none { isExceptionFor(it, host) }

/**
 * Whether [stored] covers [host]: the name itself, a name with `*` in it, `||…` for it or a domain above it, a line of a hosts
 * file (`0.0.0.0 name`), or a `/pattern/` that matches it. Options (`$…`) could still spare it: then the question was one too
 * many. `false` for an exception and a comment.
 */
private fun ruleCoversHost(stored: String, host: String): Boolean {
    // Spaces around a rule don't stop AdGuard from applying it [live 2026-12-26].
    val rule = stored.trim()
    if (rule.isEmpty() || rule[0] in "@!#") return false
    if (rule[0] == '/') return patternMatches(rule, host)
    val words = rule.split(' ', '\t').filter(String::isNotEmpty)
    if (words.size > 1) return isDomainOrIp(words[0]) && words.drop(1).any { it.equals(host, ignoreCase = true) }
    val name = rule.removePrefix("||").removePrefix("|").takeWhile { it !in "^$|" }
    // `*` alone does nothing in Access [live 2026-12-24].
    if (name.isEmpty() || name == "*") return false
    val above = if (rule.startsWith("||")) "(.*\\.)?" else ""
    return Regex(above + name.split('*').joinToString(".*") { Regex.escape(it) }, RegexOption.IGNORE_CASE).matches(host)
}

/**
 * `/pattern/`, with or without options after it, tried on [host]: `/adguard-dns\.io$/` as a user rule does block the API
 * [live 2026-12-26]. What isn't a pattern AdGuard stores and ignores, so it covers nothing here either.
 */
private fun patternMatches(rule: String, host: String): Boolean {
    val pattern = rule.drop(1).substringBeforeLast('/', "")
    if (pattern.isEmpty()) return false
    return try {
        Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(host)
    } catch (_: PatternSyntaxException) {
        false
    }
}

private fun isExceptionFor(rule: String, host: String) = rule.startsWith("@@||") && rule.endsWith("^") && ruleCoversHost(rule.drop(2), host)

/**
 * The same trap on the pages for **user rules**: whether a change newly blocks [host]. A blocking rule wins over an exception
 * only with `$important` [live 2026-12-23, docs/API.md §3.5].
 */
fun userRulesCutOff(beforeOn: Boolean, before: List<String>, afterOn: Boolean, after: List<String>, host: String): Boolean =
    userRulesBlock(afterOn, after, host) && !userRulesBlock(beforeOn, before, host)

/**
 * What a change of the user rules, or of their switch, could lock out; `null` when there is nothing to ask. That the last rule goes which
 * keeps [host] open is asked about without looking what else may block it: whoever wrote it wanted exactly that, so the question comes rarely
 * and is always true, and the pages needn't wait for a read (plan 2026-12-27-adguard-custom-blocklists, CB2).
 */
fun userRulesRisk(beforeOn: Boolean, before: List<String>, afterOn: Boolean, after: List<String>, host: String): AdGuardAccessRisk? = when {
    userRulesCutOff(beforeOn, before, afterOn, after, host) -> AdGuardAccessRisk.AdGuardItself
    keepsOpen(beforeOn, before, host) && !keepsOpen(afterOn, after, host) -> AdGuardAccessRisk.ExceptionGoes
    else -> null
}

private fun userRulesBlock(on: Boolean, rules: List<String>, host: String): Boolean {
    if (!on) return false
    val blocking = rules.filter { ruleCoversHost(it, host) }
    return blocking.any(::isImportant) || (blocking.isNotEmpty() && rules.none { isExceptionFor(it, host) })
}

/**
 * The same trap without a new rule: protection goes **on** for this phone, and with it the user rules and the blocked categories that slept
 * while it was off (they work again after 5 to 7 seconds). Access isn't asked about: it refuses with protection off too, so nothing about it is new
 * [both live 2026-12-26, docs/API.md §3.5].
 *
 * @param gate `null` when it couldn't be read: then a rule may be there, so the user is asked.
 */
fun protectionCutsOff(gate: AdGuardServerGate?, apiHost: String): Boolean =
    gate == null || gate.filtersOut(apiHost, unknown = true)

/**
 * Everything on a server that can keep a device, or the app, from getting through. Whatever else turns out to block AdGuard's own address
 * belongs in here, so that every question in front of a change knows about it.
 *
 * @param parentalOn Parental control. While it is off, blocked categories do nothing.
 * @param softwareBlocked whether the category "Software" is blocked, the one that holds AdGuard's own addresses, `api.adguard-dns.io` too,
 *   and those Android asks to see whether there is internet [live 2026-12-27, docs/API.md §3.5]. `null`: it couldn't be read.
 * @param customListOn one of the account's own blocklists is switched on. What is in it nobody can say, so it doesn't count in [filtersOut]; see
 *   [exceptionOffer].
 */
data class AdGuardServerGate(
    val access: AdGuardAccessState,
    val rulesOn: Boolean,
    val rules: List<String>,
    val parentalOn: Boolean = true,
    val softwareBlocked: Boolean? = false,
    val customListOn: Boolean = false,
) {
    override fun toString(): String =
        "AdGuardServerGate(access=$access, rulesOn=$rulesOn, ${rules.size}, parentalOn=$parentalOn, softwareBlocked=$softwareBlocked, customListOn=$customListOn)"

    /** Whether nothing but the category blocks [apiHost]: then a question can say so, for the user may never have heard of it. */
    fun softwareAloneBlocks(apiHost: String): Boolean =
        filtersOut(apiHost, unknown = false) && !copy(softwareBlocked = false).filtersOut(apiHost, unknown = false)
}

/**
 * Whether a user rule or the blocked category stops [apiHost], an address of AdGuard. An own exception rule beats the category, as long
 * as the user rules are on [live 2026-12-27].
 *
 * @param unknown what a category counts as that couldn't be read.
 */
internal fun AdGuardServerGate.filtersOut(apiHost: String, unknown: Boolean): Boolean {
    if (userRulesBlock(rulesOn, rules, apiHost)) return true
    return parentalOn && (softwareBlocked ?: unknown) && !keepsOpen(rulesOn, rules, apiHost)
}

/**
 * The rule the app offers to add: it unblocks AdGuard's own addresses, `api.adguard-dns.io` with them, and beats own blocklists and blocked
 * categories, `$important` in a list included [live 2026-12-27, docs/API.md §3.5 "Custom blocklists, measured"].
 */
const val KEEP_ADGUARD_OPEN = "@@||adguard-dns.io^"

/** Whether an own rule keeps [host] open whatever a blocklist or a category says. */
fun keepsOpen(rulesOn: Boolean, rules: List<String>, host: String): Boolean = rulesOn && rules.any { isExceptionFor(it, host) }

/** What the question before an own blocklist goes on can offer. */
enum class AdGuardExceptionOffer {
    /** To add [KEEP_ADGUARD_OPEN]. */
    Offered,

    /** The User rules are off, so a rule wouldn't help. */
    RulesOff,

    /** The rules couldn't be read. */
    Unknown,
}

/**
 * Whether switching on an own blocklist needs a question, and what that can offer; `null`: no question. AdGuard shows only the first 512
 * characters of a list, so whether one blocks AdGuard's own address can't be known: with it, the app couldn't switch the list off again
 * [live 2026-12-27]. With an exception rule there is nothing to ask, now or ever.
 *
 * @param gate `null` when it couldn't be read.
 */
fun exceptionOffer(gate: AdGuardServerGate?, apiHost: String): AdGuardExceptionOffer? = when {
    gate == null -> AdGuardExceptionOffer.Unknown
    keepsOpen(gate.rulesOn, gate.rules, apiHost) || gate.filtersOut(apiHost, unknown = false) -> null
    gate.rulesOn -> AdGuardExceptionOffer.Offered
    else -> AdGuardExceptionOffer.RulesOff
}

/**
 * The same trap once more, without any entry being written: this phone's device moves from one server to another (or its server is
 * deleted), and the new one refuses what the old one let through. As in [accessRisk], only what is **new** counts.
 *
 * @param from `null` when it couldn't be read: then everything the new server refuses counts as new.
 * @param to `null` when it couldn't be read: then it may refuse, so the user is asked.
 */
fun movingCutsOff(from: AdGuardServerGate?, to: AdGuardServerGate?, apiHost: String): Boolean {
    if (to == null) return true
    val before = from ?: AdGuardServerGate(AdGuardAccessState(false, emptyList(), emptyList(), emptyList()), false, emptyList())
    return accessRisk(before.access, to.access, apiHost) != null ||
        (to.filtersOut(apiHost, unknown = true) && !before.filtersOut(apiHost, unknown = false))
}
