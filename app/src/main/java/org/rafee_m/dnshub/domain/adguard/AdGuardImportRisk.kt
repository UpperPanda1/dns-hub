package org.rafee_m.dnshub.domain.adguard

/**
 * What can keep a device, or the app, from getting through a server, with whether it is in force.
 *
 * @param protectionOn the server's protection. While it is off, user rules, blocked categories and blocklists sleep; Access refuses all the same.
 * @param ownLists the account's own blocklists that are switched on, with the Blocklists page on too.
 */
data class AdGuardGuardedServer(val gate: AdGuardServerGate, val protectionOn: Boolean, val ownLists: Set<String> = emptySet()) {
    internal fun blocks(apiHost: String, unknown: Boolean) = protectionOn && gate.filtersOut(apiHost, unknown)
    internal val ownListsInForce: Set<String> get() = if (protectionOn) ownLists else emptySet()
}

/** Why a server's settings, replaced all at once, could lock this phone or the app out. */
sealed interface AdGuardImportRisk {
    /** @param byCategory it is the blocked category "Software" and nothing else. */
    data class LocksOut(val risk: AdGuardAccessRisk, val byCategory: Boolean = false) : AdGuardImportRisk

    /** An own blocklist goes on, and nobody can say what is in it. */
    data class OwnList(val offer: AdGuardExceptionOffer) : AdGuardImportRisk
}

/**
 * The same trap as [accessRisk] and [userRulesRisk], for all settings at once: an import, or taking one back. Only what is **new** counts, and
 * what slept until now is new when the server's protection goes on with it.
 */
fun importRisk(before: AdGuardGuardedServer, after: AdGuardGuardedServer, apiHost: String): AdGuardImportRisk? {
    accessRisk(before.gate.access, after.gate.access, apiHost)?.let { return AdGuardImportRisk.LocksOut(it) }
    if (after.blocks(apiHost, unknown = true) && !before.blocks(apiHost, unknown = false)) {
        return AdGuardImportRisk.LocksOut(AdGuardAccessRisk.AdGuardItself, byCategory = after.gate.softwareAloneBlocks(apiHost))
    }
    // The same lists as before, and no exception lost: whoever has them on already was asked then.
    val keptOpen = before.protectionOn && keepsOpen(before.gate.rulesOn, before.gate.rules, apiHost)
    val nothingNew = !keptOpen && before.ownListsInForce.containsAll(after.ownListsInForce)
    if (after.ownListsInForce.isEmpty() || nothingNew) return null
    return exceptionOffer(after.gate, apiHost)?.let(AdGuardImportRisk::OwnList)
}
