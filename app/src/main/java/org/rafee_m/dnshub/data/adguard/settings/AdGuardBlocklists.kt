package org.rafee_m.dnshub.data.adguard.settings

import java.time.Instant
import java.time.format.DateTimeParseException
import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.api.AdGuardFilterListDto
import org.rafee_m.dnshub.data.adguard.api.AdGuardFilterListPageDto
import org.rafee_m.dnshub.data.adguard.api.adGuardApiCall
import org.rafee_m.dnshub.data.adguard.api.toAdGuardResult
import org.rafee_m.dnshub.domain.ApiResult

// The blocklists of an AdGuard server (plan 2026-12-18-adguard-blocklists, Task 2; AdGuard plan §0.12 J1–J7).
//
// Two reads make the page: the **catalog** (`GET /oapi/v2/filter_lists`, every list AdGuard offers) and the server's
// `filter_lists_settings.filter_list` (which lists the server has, each on or off). A catalog list is in one of three
// states on a server: not added, added and on, added and off (live 2026-12-18, the website's requests).

/** The catalog's four groups, in the website's order. A group AdGuard adds later shows under [Other]. */
enum class AdGuardBlocklistCategory { General, Security, Regional, Other }

/**
 * One list of AdGuard's catalog, as the app shows it.
 *
 * @param rulesCount how many rules the list has; `null` when AdGuard didn't say.
 * @param updatedAtMillis when AdGuard last updated the list (epoch milliseconds); `null` when unknown.
 * @param custom a list the account added itself by URL (`type: CUSTOM`); the official API can't manage those (8b).
 * @param problematic AdGuard tags it `problematic`: the website warns before adding it (J2).
 */
data class AdGuardBlocklist(
    val id: String,
    val name: String,
    val description: String? = null,
    val rulesCount: Long? = null,
    val updatedAtMillis: Long? = null,
    val category: AdGuardBlocklistCategory = AdGuardBlocklistCategory.Other,
    val custom: Boolean = false,
    val problematic: Boolean = false,
)

/**
 * AdGuard's blocklist catalog, names in the app's language (the AdGuard client sends `Accept-Language`).
 *
 * The catalog is **reference data that is never sent back** (J7), so an entry the app can't use (no id or no name) is
 * simply left out; that is the opposite of the server's own lists, where a dropped entry would delete user data. An
 * answer without `items` at all is broken, not an empty catalog.
 */
suspend fun AdGuardApi.blocklistCatalog(): ApiResult<List<AdGuardBlocklist>> =
    when (val result = adGuardApiCall { getFilterLists().toAdGuardResult() }) {
        is ApiResult.Success -> result.value.toBlocklists()
            ?.let { ApiResult.Success(it, result.status) }
            ?: ApiResult.SerializationFailure(IllegalStateException("filter_lists without items"))
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }

// Gson can put null inside a list whatever the Kotlin type says (CLAUDE.md §9), hence the nullable element type.
internal fun AdGuardFilterListPageDto.toBlocklists(): List<AdGuardBlocklist>? = items.usable()

private fun List<AdGuardFilterListDto?>?.usable(): List<AdGuardBlocklist>? = this?.mapNotNull { it?.toBlocklist() }

private fun AdGuardFilterListDto.toBlocklist(): AdGuardBlocklist? {
    val id = filterId?.takeIf { it.isNotBlank() } ?: return null
    val name = name?.takeIf { it.isNotBlank() } ?: return null
    return AdGuardBlocklist(
        id = id,
        name = name,
        description = description?.takeIf { it.isNotBlank() },
        rulesCount = rulesCount,
        updatedAtMillis = timeUpdated?.toEpochMillisOrNull(),
        category = when (internal?.categories?.firstOrNull()?.category) {
            "GENERAL" -> AdGuardBlocklistCategory.General
            "SECURITY" -> AdGuardBlocklistCategory.Security
            "REGIONAL" -> AdGuardBlocklistCategory.Regional
            else -> AdGuardBlocklistCategory.Other
        },
        custom = type == "CUSTOM",
        problematic = internal?.tags?.contains(PROBLEMATIC_TAG) == true,
    )
}

private const val PROBLEMATIC_TAG = "problematic"

/** AdGuard sends ISO-8601 instants (`2026-12-18T16:10:58Z`); anything else is "unknown", not a failure. */
private fun String.toEpochMillisOrNull(): Long? = try {
    Instant.parse(this).toEpochMilli()
} catch (_: DateTimeParseException) {
    null
}

/**
 * The changes the Blocklists pages make, each a pure edit for `editServerList` (CLAUDE.md §9): it gets the list as
 * AdGuard stores it **now** and finds entries by `filter_id`, never by position, so a list added or removed on the
 * website meanwhile is kept as it is. Every entry the edit doesn't name, custom lists included, goes back unchanged.
 */
object AdGuardBlocklistEdits {

    /** Switches list [id] on or off where it stands; refuses (`null`) when it is no longer on the server. */
    fun setEnabled(id: String, enabled: Boolean): (List<AdGuardListEntry>) -> List<AdGuardListEntry>? = { lists ->
        if (lists.none { it.id == id }) null else lists.map { if (it.id == id) it.copy(enabled = enabled) else it }
    }

    /** Adds list [id] at the end, switched on, as the website's "Add" does; a list already there stays as it is. */
    fun add(id: String): (List<AdGuardListEntry>) -> List<AdGuardListEntry> = { lists ->
        if (lists.any { it.id == id }) lists else lists + AdGuardListEntry(id, enabled = true)
    }

    /** Removes list [id] (on or off), as the website's "Remove" does; a list already gone changes nothing. */
    fun remove(id: String): (List<AdGuardListEntry>) -> List<AdGuardListEntry> = { lists ->
        lists.filterNot { it.id == id }
    }
}
