package org.rafee_m.dnshub.domain.adguard

// What Settings says and asks about the pages of one AdGuard server (plan 2026-12-26-adguard-server-group, Task 4). Pure Kotlin.

/** "Enabled: [on] of [all]". */
data class AdGuardOnOf(val on: Int, val all: Int)

/**
 * The rules among [rules], and how many of them are on. Notes aren't rules, a rule switched off is one: what the User rules page shows
 * with a switch. The website counts lines instead and says "3 of 5" for two rules on, one off and two notes [live 2026-12-26].
 */
fun adGuardRulesOnOf(rules: List<String>): AdGuardOnOf {
    val rows = rules.filter(String::isNotBlank).map(::adGuardUserRuleRow).filter { it.kind != AdGuardRuleKind.Comment }
    return AdGuardOnOf(on = rows.count { it.on }, all = rows.size)
}

/**
 * What switching the Access page **on**, with the entries it has, could lock out; `null` when there is nothing to ask.
 *
 * @param gate `null` when it isn't known what the server refuses: then rather one question too many.
 */
fun accessOnRisk(gate: AdGuardServerGate?, apiHost: String): AdGuardAccessRisk? {
    val access = gate?.access ?: return AdGuardAccessRisk.AdGuardItself
    return accessRisk(access.copy(enabled = false), access.copy(enabled = true), apiHost)
}

/** The same for Parental control, whose blocked categories sleep while it is off and work again after about 2 seconds [live 2026-12-27]. */
fun parentalOnRisk(gate: AdGuardServerGate?, apiHost: String): AdGuardAccessRisk? {
    val cutsOff = gate == null ||
        (gate.copy(parentalOn = true).filtersOut(apiHost, unknown = true) && !gate.copy(parentalOn = false).filtersOut(apiHost, unknown = false))
    return if (cutsOff) AdGuardAccessRisk.AdGuardItself else null
}

/** The same for blocking the category "Software" itself. While Parental control is off it would sleep: then switching that on asks. */
fun softwareRisk(gate: AdGuardServerGate?, apiHost: String): AdGuardAccessRisk? {
    val cutsOff = gate == null ||
        (gate.copy(softwareBlocked = true).filtersOut(apiHost, unknown = true) && !gate.copy(softwareBlocked = false).filtersOut(apiHost, unknown = false))
    return if (cutsOff) AdGuardAccessRisk.AdGuardItself else null
}

/** The same for ending a pause of Parental control. A category that already blocks AdGuard's address without the pause is all it needs. */
fun pauseEndRisk(gate: AdGuardServerGate?, apiHost: String): AdGuardAccessRisk? =
    if (gate?.parentalOn == false) null else parentalOnRisk(gate, apiHost)

/** The same for the User rules page, with the rules it has. */
fun userRulesOnRisk(gate: AdGuardServerGate?, apiHost: String): AdGuardAccessRisk? {
    val cutsOff = gate == null || userRulesCutOff(beforeOn = false, before = gate.rules, afterOn = true, after = gate.rules, host = apiHost)
    return if (cutsOff) AdGuardAccessRisk.AdGuardItself else null
}
