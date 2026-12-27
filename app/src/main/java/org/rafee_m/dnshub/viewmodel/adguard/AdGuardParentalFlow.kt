package org.rafee_m.dnshub.viewmodel.adguard

import java.util.Locale
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEntry
import org.rafee_m.dnshub.data.adguard.settings.AdGuardWebService
import org.rafee_m.dnshub.domain.adguard.AdGuardParentalCategory

// The Parental control Services page's model, as plain functions so JVM tests run them (plan
// 2026-12-19-adguard-parental, Task 4). The page joins AdGuard's services catalog (names) with the server's
// `blocked_services` (which are on).

/**
 * One service on the Services page.
 *
 * @param name the catalog's name; `null` for a blocked service the catalog doesn't know (shown by its [id]).
 */
data class AdGuardServiceRow(val id: String, val name: String?, val blocked: Boolean)

/**
 * The page's rows: every catalog service in name order (as the website lists them), blocked as the server says (a
 * service the server doesn't list is not blocked); then any **blocked** service the catalog doesn't know, by id, so
 * it can still be unblocked. Unknown services that aren't blocked are left out (nothing to do with them). Each id
 * shows once (the first), so the list never has two rows with one key (Compose refuses that).
 */
fun parentalServiceRows(catalog: List<AdGuardWebService>, entries: List<AdGuardListEntry>): List<AdGuardServiceRow> {
    // `associate` keeps the last entry for an id; AdGuard sends each id once, so which one wins doesn't matter there.
    val blocked = entries.associate { it.id to it.enabled }
    val known = catalog.map { it.id }.toSet()
    val rows = catalog
        .distinctBy { it.id }
        .sortedBy { it.name.lowercase(Locale.ROOT) }
        .map { AdGuardServiceRow(it.id, it.name, blocked[it.id] == true) }
    val unknown = entries
        .filter { it.enabled && it.id !in known }
        .distinctBy { it.id }
        .sortedBy { it.id }
        .map { AdGuardServiceRow(it.id, null, true) }
    return rows + unknown
}

/** The rows whose name or id contains [query] (case ignored, spaces around trimmed); all rows for a blank query. */
fun filterServiceRows(rows: List<AdGuardServiceRow>, query: String): List<AdGuardServiceRow> {
    val wanted = query.trim().lowercase(Locale.ROOT)
    if (wanted.isEmpty()) return rows
    return rows.filter { row ->
        row.id.lowercase(Locale.ROOT).contains(wanted) || row.name?.lowercase(Locale.ROOT)?.contains(wanted) == true
    }
}

/** How many services the server blocks, for "N services blocked" on the Parental page. */
fun blockedServiceCount(entries: List<AdGuardListEntry>): Int = entries.count { it.enabled }

/** One website category; [category] is `null` for one AdGuard added later, which the app can only show by its [id]. */
data class AdGuardCategoryRow(val id: String, val category: AdGuardParentalCategory?, val blocked: Boolean)

/** The Categories page's rows: in the website's order, then those the app doesn't know, by id. Each id once, as for the services. */
fun parentalCategoryRows(entries: List<AdGuardListEntry>): List<AdGuardCategoryRow> = entries
    .distinctBy { it.id }
    .map { AdGuardCategoryRow(it.id, AdGuardParentalCategory.fromApi(it.id), it.enabled) }
    .sortedWith(compareBy({ it.category?.ordinal ?: Int.MAX_VALUE }, { it.id }))

/** The rows whose [name] or id contains [query], as [filterServiceRows] does it. */
fun filterCategoryRows(rows: List<AdGuardCategoryRow>, query: String, name: (AdGuardCategoryRow) -> String): List<AdGuardCategoryRow> {
    val wanted = query.trim().lowercase(Locale.ROOT)
    if (wanted.isEmpty()) return rows
    return rows.filter { wanted in it.id.lowercase(Locale.ROOT) || wanted in name(it).lowercase(Locale.ROOT) }
}
