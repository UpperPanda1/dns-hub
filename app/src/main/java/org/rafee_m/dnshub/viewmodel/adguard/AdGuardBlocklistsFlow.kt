package org.rafee_m.dnshub.viewmodel.adguard

import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklist
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklistCategory
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEntry
import org.rafee_m.dnshub.data.adguard.settings.isCustomBlocklist

// What the two Blocklists pages show (plan 2026-12-18-adguard-blocklists, Task 3), as plain functions of the catalog
// and the server's `filter_list`, so the rules are tested on the JVM and the composables only draw them (CLAUDE.md §8).
// The account's own lists stand in a part of their own (plan 2026-12-27-adguard-custom-blocklists, Task 1); Manage shows AdGuard's only.

/**
 * A list the server has, on or off. [list] is `null` when the catalog doesn't know [id] (a list AdGuard retired):
 * the page still shows it, because hiding it would hide why writes fail (J6).
 */
data class AddedBlocklist(val id: String, val list: AdGuardBlocklist?, val enabled: Boolean)

/**
 * The website's "Rules: 207K / Blocklists: 1": lists that are **on**, and the rules of those with a known count. Unlike the website it
 * counts the account's own lists too, as Settings does, but not the rules of one that does nothing.
 */
data class AdGuardBlocklistsSummary(val enabledLists: Int, val enabledRules: Long)

/** One catalog list on the Manage page; [added] = the server has it (on or off). */
data class CatalogRow(val list: AdGuardBlocklist, val added: Boolean)

/** The built-in lists the server has, in AdGuard's order; an id stored twice shows once, as its first entry. */
fun addedBlocklists(catalog: List<AdGuardBlocklist>, entries: List<AdGuardListEntry>): List<AddedBlocklist> {
    val byId = catalog.associateBy { it.id }
    return entries
        .distinctBy { it.id }
        // By its id, not by the catalog: one just removed is in this list for a moment longer than in the catalog, and isn't "unknown".
        .filterNot { isCustomBlocklist(it.id) }
        .map { AddedBlocklist(it.id, byId[it.id], it.enabled) }
}

/** **Every** own list of the account, in AdGuard's order; one this server never had is simply off. */
fun customBlocklists(catalog: List<AdGuardBlocklist>, entries: List<AdGuardListEntry>): List<AddedBlocklist> =
    catalog.filter { it.custom }.map { list -> AddedBlocklist(list.id, list, entries.firstOrNull { it.id == list.id }?.enabled == true) }

fun blocklistsSummary(added: List<AddedBlocklist>): AdGuardBlocklistsSummary {
    val on = added.filter { it.enabled }
    return AdGuardBlocklistsSummary(enabledLists = on.size, enabledRules = on.filter { it.list?.customState?.filters != false }.sumOf { it.list?.rulesCount ?: 0L })
}

/**
 * The Manage page: built-in catalog lists grouped in the website's order (General, Security, Regional, Other),
 * AdGuard's order inside a group; [query] (trimmed, any case) matches the name or description; empty groups left out.
 */
fun catalogSections(
    catalog: List<AdGuardBlocklist>,
    entries: List<AdGuardListEntry>,
    query: String,
): List<Pair<AdGuardBlocklistCategory, List<CatalogRow>>> {
    val added = entries.mapTo(HashSet()) { it.id }
    val needle = query.trim()
    val shown = catalog.filter { list ->
        !list.custom && (
            needle.isEmpty() ||
                list.name.contains(needle, ignoreCase = true) ||
                list.description?.contains(needle, ignoreCase = true) == true
            )
    }
    return AdGuardBlocklistCategory.entries.mapNotNull { category ->
        shown.filter { it.category == category }
            .takeIf { it.isNotEmpty() }
            ?.let { lists -> category to lists.map { CatalogRow(it, it.id in added) } }
    }
}

/** Lists the server has that the catalog doesn't know, so Manage can still remove them (J6). */
fun unknownAdded(catalog: List<AdGuardBlocklist>, entries: List<AdGuardListEntry>): List<AdGuardListEntry> {
    val known = catalog.mapTo(HashSet()) { it.id }
    return entries.distinctBy { it.id }.filterNot { it.id in known || isCustomBlocklist(it.id) }
}
