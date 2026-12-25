package org.rafee_m.dnshub.domain.adguard

// What the details of a logged request offer to do about its site: block it, unblock it, or remove the user's own rule
// that decides (plan 2026-12-23-adguard-log-rules, Task 1). Pure Kotlin, no Android.
//
// Which rule wins [live 2026-12-23, docs/API.md §3.5]: a block rule with `$important`, then any unblocking rule (also a
// parent's over a block rule for exactly this name), then a block rule, and only then AdGuard's own protections. So an
// unblocking rule also switches safe search or "Block adult websites" off for its site, and a block rule under an
// unblocking one does nothing. The website says neither; this app does.

/** The website's two buttons. */
enum class AdGuardLogRuleAction { Block, Unblock }

/** What stops protecting the site when it is unblocked. [Dangerous] is asked about first (R2). */
enum class AdGuardLogRuleWarning { Dangerous, NewDomain, Parental, SafeSearch, YouTube }

/**
 * How a rule reaches the site: written for exactly it, for a domain above it, or in a way only AdGuard can match (a
 * pattern, extra options, or a rule for the name *behind* the site, its CNAME), known because the log names the rule.
 */
enum class AdGuardRuleReach { Exact, Parent, Other }

/**
 * The server's own rule that decides about a site now.
 *
 * @param stored the text exactly as AdGuard stores it; removing finds the rule by it.
 * @param effect [AdGuardLogResult.Blocked], [AdGuardLogResult.Unblocked], or [AdGuardLogResult.Modified] for a rewrite.
 * @param domain the domain the rule is written for; `null` for [AdGuardRuleReach.Other].
 */
data class AdGuardOwnRule(val stored: String, val effect: AdGuardLogResult, val reach: AdGuardRuleReach, val domain: String?) {
    /** A rule says which sites somebody uses: never in a log line or crash report. */
    override fun toString(): String = "AdGuardOwnRule($effect, $reach)"
}

/**
 * What the details offer.
 *
 * @param name the site as a rule writes it (ASCII); `null` when it can't be one (see [adGuardAsciiDomain]).
 * @param action the button besides "Remove rule"; `null` when it would do nothing.
 * @param warning what an unblocking rule would switch off for this site, whether written by the button or by "Create rule".
 * @param ruleGone the request was decided by an own rule that isn't active any more.
 */
data class AdGuardLogRuleOptions(
    val name: String?,
    val own: AdGuardOwnRule? = null,
    val action: AdGuardLogRuleAction? = null,
    val warning: AdGuardLogRuleWarning? = null,
    val ruleGone: Boolean = false,
) {
    override fun toString(): String = "AdGuardLogRuleOptions(own=$own, action=$action, warning=$warning)"
}

/**
 * What to offer for [entry], given the server's [rules] as they are **now**. The request may be days old, so what the log
 * says counts only when no own rule decides.
 *
 * Known limit: a pattern or a rule with options that was added after the request isn't recognised, because only AdGuard
 * can tell whether it matches; the site's next request names it.
 *
 * @param rulesOn the server's "User rules" switch; while it is off, no own rule decides anything and none is offered.
 */
fun adGuardLogRuleOptions(entry: AdGuardLogEntry, rules: List<String>, rulesOn: Boolean): AdGuardLogRuleOptions {
    val name = adGuardAsciiDomain(entry.domain)?.takeIf(::isDomainOrIp)?.lowercase()
    val own = if (rulesOn) ownRule(entry, name, rules) else null
    val byOwnRule = entry.source == AdGuardLogSource.UserRule
    val action = when {
        // While user rules are off no rule works, so no button may promise one does: "Enable" comes first.
        name == null || !rulesOn -> null
        own != null -> AdGuardLogRuleAction.Unblock.takeIf {
            own.effect == AdGuardLogResult.Blocked && own.reach != AdGuardRuleReach.Exact && !isImportant(own.stored)
        }
        // Decided by a rule that doesn't decide any more, so it is the other way round now.
        byOwnRule -> if (entry.result == AdGuardLogResult.Unblocked) AdGuardLogRuleAction.Unblock else AdGuardLogRuleAction.Block
        else -> when (entry.result) {
            AdGuardLogResult.Blocked, AdGuardLogResult.Modified -> AdGuardLogRuleAction.Unblock
            AdGuardLogResult.Processed, AdGuardLogResult.Unblocked -> AdGuardLogRuleAction.Block
        }
    }
    return AdGuardLogRuleOptions(
        name = name,
        own = own,
        action = action,
        warning = entry.source?.warning(),
        ruleGone = rulesOn && byOwnRule && own == null,
    )
}

private fun AdGuardLogSource.warning(): AdGuardLogRuleWarning? = when (this) {
    AdGuardLogSource.Security, AdGuardLogSource.Typosquatting, AdGuardLogSource.Homoglyph -> AdGuardLogRuleWarning.Dangerous
    AdGuardLogSource.NewDomain -> AdGuardLogRuleWarning.NewDomain
    AdGuardLogSource.Adult, AdGuardLogSource.Service, AdGuardLogSource.Category, AdGuardLogSource.Schedule ->
        AdGuardLogRuleWarning.Parental
    AdGuardLogSource.SafeSearch -> AdGuardLogRuleWarning.SafeSearch
    AdGuardLogSource.YouTube -> AdGuardLogRuleWarning.YouTube
    AdGuardLogSource.Blocklist, AdGuardLogSource.UserRule -> null
}

private fun ownRule(entry: AdGuardLogEntry, name: String?, rules: List<String>): AdGuardOwnRule? {
    val covering = if (name == null) emptyList() else activeRulesCovering(name, rules)
    val logged = entry.rule
        ?.takeIf { rule -> entry.source == AdGuardLogSource.UserRule && rule in rules && covering.none { it.stored == rule } }
        ?.let { AdGuardOwnRule(it, entry.result, AdGuardRuleReach.Other, domain = null) }
    val allow = covering.closest(AdGuardRuleKind.Unblocked)
    val block = covering.closest(AdGuardRuleKind.Blocked)
    return when {
        logged != null && isImportant(logged.stored) -> logged
        allow != null -> allow.asOwnRule(name)
        logged != null && logged.effect == AdGuardLogResult.Unblocked -> logged
        block != null -> block.asOwnRule(name)
        else -> logged
    }
}

private fun AdGuardUserRuleRow.asOwnRule(name: String?) = AdGuardOwnRule(
    stored = stored,
    effect = if (kind == AdGuardRuleKind.Unblocked) AdGuardLogResult.Unblocked else AdGuardLogResult.Blocked,
    reach = if (shown.lowercase() == name) AdGuardRuleReach.Exact else AdGuardRuleReach.Parent,
    domain = shown,
)

/** The longest domain is the one closest to the site: all of them are the site itself or above it. */
private fun List<AdGuardUserRuleRow>.closest(kind: AdGuardRuleKind) = filter { it.kind == kind }.maxByOrNull { it.shown.length }

/** The active `||x^` and `@@||x^` rules for [name] or a domain above it. [name] is ASCII and lower case. */
private fun activeRulesCovering(name: String, rules: List<String>): List<AdGuardUserRuleRow> =
    rules.map(::adGuardUserRuleRow).filter { it.isActivePlainRule && covers(it.shown.lowercase(), name) }

private val AdGuardUserRuleRow.isActivePlainRule get() = on && (kind == AdGuardRuleKind.Blocked || kind == AdGuardRuleKind.Unblocked)

/** `shop.example` covers itself and `www.shop.example`, but not `notshop.example`. */
private fun covers(ruleDomain: String, name: String): Boolean = name == ruleDomain || name.endsWith(".$ruleDomain")

private val IMPORTANT = Regex("""\$(.*,)?important(,.*)?$""")

internal fun isImportant(rule: String): Boolean = IMPORTANT.containsMatchIn(rule)

// The changes. Like the ones in AdGuardUserRules.kt they go to `editServerList`, get the list as AdGuard stores it now, and
// decide everything on that list: it may differ from the one the details were built from.

/** Blocks [name] (ASCII, lower case); refused under an unblocking rule, where a block rule would do nothing. */
fun blockDomainEdit(name: String): (List<String>) -> List<String>? = { list ->
    val covering = activeRulesCovering(name, list)
    when {
        covering.any { it.kind == AdGuardRuleKind.Unblocked } -> null
        covering.isNotEmpty() -> list
        else -> list.withRuleOn("||$name^")
    }
}

/** Unblocks [name] only: a parent's block rule stays, and gets an exception (R1). */
fun unblockDomainEdit(name: String): (List<String>) -> List<String>? = { list ->
    if (activeRulesCovering(name, list).any { it.kind == AdGuardRuleKind.Unblocked }) {
        list
    } else {
        list.filterNot { stored ->
            val row = adGuardUserRuleRow(stored)
            row.on && row.kind == AdGuardRuleKind.Blocked && row.shown.lowercase() == name
        }.withRuleOn("@@||$name^")
    }
}

/** Switches [rule] on where it is stored switched off (`!rule…`), else adds it on top, as the User rules page does. */
private fun List<String>.withRuleOn(rule: String): List<String> {
    val off = indexOfFirst { !adGuardUserRuleRow(it).on && activeForm(it).lowercase() == rule }
    return if (off < 0) listOf(rule) + this else toMutableList().also { it[off] = activeForm(it[off]) }
}

/** Removes **every** copy of [stored] (the website itself can add one twice; one left over would go on deciding). */
fun removeUserRuleCopies(stored: String): (List<String>) -> List<String>? = { list ->
    if (stored in list) list.filterNot { it == stored } else null
}

/** What an edit did to the list: enough to undo it on a list that changed since. */
class AdGuardUserRulesChange internal constructor(
    internal val added: List<String>,
    internal val removed: List<IndexedValue<String>>,
)

fun userRulesChange(before: List<String>, after: List<String>): AdGuardUserRulesChange {
    val gone = before.toMutableList().apply { after.forEach(::remove) }
    return AdGuardUserRulesChange(
        added = after.toMutableList().apply { before.forEach(::remove) },
        removed = before.withIndex().filter { gone.remove(it.value) },
    )
}

/**
 * Takes [change] back: what it added goes, what it removed returns to its old place. Only that: everything changed on the
 * website or another phone meanwhile stays, and a rule that is there again already isn't added twice.
 */
fun undoUserRulesEdit(change: AdGuardUserRulesChange): (List<String>) -> List<String>? = { list ->
    list.toMutableList().apply {
        change.added.forEach(::remove)
        change.removed.forEach { (index, rule) ->
            if (rule !in this) add(index.coerceAtMost(size), rule)
        }
    }
}

// "Create rule"

/**
 * The website's "Select domain level": [domain] and the domains above it, `www.facebook.com` → `facebook.com`.
 *
 * The website offers everything but the last label, so `co.uk` for a British site: one tap would block every British
 * company. Levels for which [isPublicSuffix] says yes are left out (https://publicsuffix.org); they can still be typed.
 */
fun domainLevels(domain: String, isPublicSuffix: (String) -> Boolean): List<String> {
    if (domain.all { it.isDigit() || it == '.' } || ':' in domain) return listOf(domain)
    val parents = generateSequence(domain.substringAfter('.', "")) { it.substringAfter('.', "") }
        .takeWhile { '.' in it }
        .filterNot(isPublicSuffix)
    return listOf(domain) + parents
}

/** The own unblocking rule that would make a new rule of [type] for [typed] do nothing; `null` when it would work. */
fun ruleWinningOver(type: AdGuardRuleType, typed: String, rules: List<String>): String? {
    if (type != AdGuardRuleType.BlockDomain) return null
    val name = adGuardAsciiDomain(typed.trim())?.lowercase() ?: return null
    return activeRulesCovering(name, rules).closest(AdGuardRuleKind.Unblocked)?.stored
}
