package org.rafee_m.dnshub.viewmodel.adguard

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.rafee_m.dnshub.data.adguard.account.AdGuardServer
import org.rafee_m.dnshub.data.adguard.account.keeping
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogChoice
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklist
import org.rafee_m.dnshub.data.adguard.stats.companies
import org.rafee_m.dnshub.data.adguard.stats.destinations
import org.rafee_m.dnshub.data.adguard.stats.stats
import org.rafee_m.dnshub.data.adguard.stats.websiteStats
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.data.network.siteOf
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.adguard.AdGuardCompanies
import org.rafee_m.dnshub.domain.adguard.AdGuardCompanySort
import org.rafee_m.dnshub.domain.adguard.AdGuardDestinations
import org.rafee_m.dnshub.domain.adguard.AdGuardCounting
import org.rafee_m.dnshub.domain.adguard.AdGuardKeeping
import org.rafee_m.dnshub.domain.adguard.AdGuardLogFilter
import org.rafee_m.dnshub.domain.adguard.AdGuardStats
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsQuery
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan
import org.rafee_m.dnshub.domain.adguard.spans

// What the Stats tab knows and asks (AdGuardStatsViewModel); plan 2026-12-23-adguard-stats, Task 4.

/** The AdGuard calls of the Stats tab, for one stored account. All of them only read. */
interface AdGuardStatsCalls {
    /** The website's page with its two lists; password sign-ins only. */
    suspend fun website(account: AccountId, query: AdGuardStatsQuery): ApiResult<AdGuardStats>
    suspend fun official(account: AccountId, query: AdGuardStatsQuery): ApiResult<AdGuardStats>

    /** Every company, for the Companies page: from the website (password sign-ins only) or without ids from the official API. */
    suspend fun websiteCompanies(account: AccountId, query: AdGuardStatsQuery): ApiResult<AdGuardCompanies>
    suspend fun officialCompanies(account: AccountId, query: AdGuardStatsQuery): ApiResult<AdGuardCompanies>

    /** Every destination country; the same call for both kinds of sign-in. */
    suspend fun destinations(account: AccountId, query: AdGuardStatsQuery): ApiResult<AdGuardDestinations>

    /** Names for the ids of the blocklists card. */
    suspend fun blocklists(account: AccountId): ApiResult<List<AdGuardBlocklist>>

    /** What AdGuard keeps of this account; password sign-ins only. */
    suspend fun keeping(account: AccountId): ApiResult<AdGuardKeeping>

    // What the filters offer. An empty server list means all servers.
    suspend fun servers(account: AccountId): ApiResult<List<AdGuardServer>>
    suspend fun devices(account: AccountId, serverIds: List<String>): ApiResult<List<AdGuardDevice>>
    suspend fun countries(account: AccountId, serverIds: List<String>): ApiResult<List<AdGuardLogChoice>>
}

/** Why there are no numbers, once that is certain. That none are counted is said by [AdGuardStatsUiState.counting]. */
enum class AdGuardStatsEmpty { NothingInPeriod, NothingYet, NothingFound }

/**
 * @param account the active AdGuard account; its `profileId` is the server being configured.
 * @param filter which servers, devices and countries are counted: the same type as in Logs, of which only these three are used.
 * @param draft the filter as it is being changed in the open Filters sheet; `null` while the sheet is closed.
 * @param stats the numbers on screen.
 * @param outdated [stats] still answer the **previous** question: another period or filter was chosen and is being read. They are
 *   shown dimmed, so the page doesn't jump, and go away if the new question fails.
 * @param loading the question on screen is being read for the first time.
 * @param refreshing it is being read again.
 * @param blocklists names by id; a missing one is no error, the row then shows the id.
 * @param keeping what AdGuard keeps of this account; `null` while that isn't known, as always with an API key.
 * @param page the page open on top of the tab; `null` shows the tab itself.
 * @param list the open page's rows.
 * @param companySort the order of the Companies page; kept while the tab lives.
 */
data class AdGuardStatsUiState(
    val account: Account? = null,
    val span: AdGuardStatsSpan = AdGuardStatsSpan.Hours24,
    val filter: AdGuardLogFilter = AdGuardLogFilter(),
    val draft: AdGuardLogFilter? = null,
    val stats: AdGuardStats? = null,
    val outdated: Boolean = false,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: AdGuardLoadError? = null,
    val choices: Map<AdGuardLogChoiceKind, AdGuardLogChoices> = emptyMap(),
    val blocklists: Map<String, String> = emptyMap(),
    val keeping: AdGuardKeeping? = null,
    val page: AdGuardStatsPage? = null,
    val list: AdGuardStatsListState = AdGuardStatsListState(),
    val companySort: AdGuardCompanySort = AdGuardCompanySort.Requests,
) {
    /** The account can use the website's calls: only then do companies and parental categories lead to Logs. */
    val website: Boolean get() = account?.hasAdGuardWebApi == true

    /** Why the numbers aren't what they look like; said whether there are any or not. */
    val counting: AdGuardCounting? get() = keeping?.counting

    /** The periods worth offering. */
    val spans: List<AdGuardStatsSpan> get() = keeping?.statistics.spans

    val empty: AdGuardStatsEmpty? get() = if (stats == null || outdated || stats.requests > 0) null else whyEmpty(filtered = filter.isSet)

    /** The same for the open page. One country's companies are empty because of the period: resetting the filters wouldn't help. */
    val listEmpty: AdGuardStatsEmpty?
        get() = if (list.list?.isEmpty != true || list.outdated) null else whyEmpty(filtered = filter.isSet && page?.parent == null)

    private fun whyEmpty(filtered: Boolean): AdGuardStatsEmpty? = when {
        filtered -> AdGuardStatsEmpty.NothingFound
        // The reason is on the page already.
        counting != null -> null
        span != spans.last() -> AdGuardStatsEmpty.NothingInPeriod
        else -> AdGuardStatsEmpty.NothingYet
    }
}

internal fun productionStatsCalls(): AdGuardStatsCalls = object : AdGuardStatsCalls {
    private val logs = productionLogCalls()

    override suspend fun website(account: AccountId, query: AdGuardStatsQuery) =
        websiteStats(ApiClient.adGuardWebApiFor(account), ApiClient.adGuardApiFor(account), query)

    // `siteOf` reads a file the first time.
    override suspend fun official(account: AccountId, query: AdGuardStatsQuery) =
        withContext(Dispatchers.IO) { ApiClient.adGuardApiFor(account).stats(query, ::siteOf) }

    override suspend fun websiteCompanies(account: AccountId, query: AdGuardStatsQuery) = ApiClient.adGuardWebApiFor(account).companies(query)
    override suspend fun officialCompanies(account: AccountId, query: AdGuardStatsQuery) =
        withContext(Dispatchers.IO) { ApiClient.adGuardApiFor(account).companies(query, ::siteOf) }
    override suspend fun destinations(account: AccountId, query: AdGuardStatsQuery) = ApiClient.adGuardApiFor(account).destinations(query)

    override suspend fun keeping(account: AccountId) = ApiClient.adGuardWebApiFor(account).keeping()

    // The same lists as in the Logs tab's filters.
    override suspend fun blocklists(account: AccountId) = logs.blocklists(account)
    override suspend fun servers(account: AccountId) = logs.servers(account)
    override suspend fun devices(account: AccountId, serverIds: List<String>) = logs.devices(account, serverIds)
    override suspend fun countries(account: AccountId, serverIds: List<String>) = logs.countries(account, serverIds)
}
