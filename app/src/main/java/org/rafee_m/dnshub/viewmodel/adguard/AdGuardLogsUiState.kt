package org.rafee_m.dnshub.viewmodel.adguard

import org.rafee_m.dnshub.data.adguard.account.AdGuardServer
import org.rafee_m.dnshub.data.adguard.account.allServers
import org.rafee_m.dnshub.data.adguard.account.keeping
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.devicesOf
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogChoice
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogOrigin
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogPage
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogUpdate
import org.rafee_m.dnshub.data.adguard.logs.logCompanies
import org.rafee_m.dnshub.data.adguard.logs.logContents
import org.rafee_m.dnshub.data.adguard.logs.logCountries
import org.rafee_m.dnshub.data.adguard.logs.logPage
import org.rafee_m.dnshub.data.adguard.logs.newerLogEntries
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklist
import org.rafee_m.dnshub.data.adguard.settings.AdGuardWebService
import org.rafee_m.dnshub.data.adguard.settings.blocklistCatalog
import org.rafee_m.dnshub.data.adguard.settings.webServiceCatalog
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.adguard.AdGuardKeeping
import org.rafee_m.dnshub.domain.adguard.AdGuardLogFilter
import org.rafee_m.dnshub.domain.adguard.AdGuardLogQuery
import org.rafee_m.dnshub.domain.adguard.AdGuardLogRange
import org.rafee_m.dnshub.domain.adguard.AdGuardLogResult
import org.rafee_m.dnshub.domain.adguard.AdGuardLogRow
import org.rafee_m.dnshub.domain.adguard.ranges

// What the Logs tab knows and asks (AdGuardLogsViewModel); plans 2026-12-23-adguard-logs and -log-filters.

/** The AdGuard calls of the Logs tab, for one stored account (production: `ApiClient`). All of them only read. */
interface AdGuardLogCalls {
    suspend fun page(
        account: AccountId,
        origin: AdGuardLogOrigin,
        query: AdGuardLogQuery,
        cursor: String?,
    ): ApiResult<AdGuardLogPage>

    /** What was logged since [cursor]; the website's log only. */
    suspend fun newer(account: AccountId, query: AdGuardLogQuery, cursor: String): ApiResult<AdGuardLogUpdate>

    // Names, and what the filters offer. An empty server list means all servers.
    suspend fun servers(account: AccountId): ApiResult<List<AdGuardServer>>
    suspend fun devices(account: AccountId, serverIds: List<String>): ApiResult<List<AdGuardDevice>>
    suspend fun blocklists(account: AccountId): ApiResult<List<AdGuardBlocklist>>
    suspend fun services(account: AccountId): ApiResult<List<AdGuardWebService>>
    suspend fun countries(account: AccountId, serverIds: List<String>): ApiResult<List<AdGuardLogChoice>>
    suspend fun contents(account: AccountId, serverIds: List<String>): ApiResult<List<AdGuardLogChoice>>

    /** The website's calls only. */
    suspend fun companies(account: AccountId, serverIds: List<String>): ApiResult<List<AdGuardLogChoice>>
    suspend fun keeping(account: AccountId): ApiResult<AdGuardKeeping>
}

/** Names for the ids in the log. A missing one is no error: the row then shows less. */
data class AdGuardLogNames(
    val devices: Map<String, String> = emptyMap(),
    val servers: Map<String, String> = emptyMap(),
    val blocklists: Map<String, String> = emptyMap(),
    /** AdGuard's numbers of its own lists, for "Report blocking issue". */
    val blocklistNumbers: Map<String, Int> = emptyMap(),
    val services: Map<String, String> = emptyMap(),
)

/** What the end of the list is doing. */
enum class AdGuardLogMore {
    /** Older pages exist; the list asks for the next one when the user gets near its end. */
    Idle,
    Loading,

    /** The last older page failed: a "Retry" button, never an automatic second try. */
    Failed,

    /** Several pages in a row had nothing to show: a "Load more" button, so the app doesn't read the whole log alone. */
    Paused,
    End,
}

/** Why there is no row, once that is certain. */
enum class AdGuardLogEmpty { NothingYet, NothingBlocked, NothingFound }

/** Why the log lacks requests, whether it shows some or not. */
enum class AdGuardLogGap {
    /** "Log DNS requests" is off. */
    LoggingOff,

    /** Its retention is "None": the log is empty, though the switch says on. */
    KeptForNoTime,

    /** The chosen period goes back further than the log. */
    ShorterThanPeriod,
}

/** The lists the Filters sheet reads when one of its pages is opened. */
enum class AdGuardLogChoiceKind { Servers, Devices, Countries, Contents, Companies }

sealed interface AdGuardLogChoices {
    data object Loading : AdGuardLogChoices
    data object Failed : AdGuardLogChoices
    data class Ready(val list: List<AdGuardLogChoice>) : AdGuardLogChoices
}

internal fun <T> ApiResult<List<T>>.toChoices(read: (T) -> AdGuardLogChoice): AdGuardLogChoices = when (this) {
    is ApiResult.Success -> AdGuardLogChoices.Ready(value.map(read))
    is ApiResult.ServerFailure, is ApiResult.NetworkFailure, is ApiResult.SerializationFailure -> AdGuardLogChoices.Failed
}

/** The website's seven intervals. */
enum class AdGuardLogAutoRefresh(val millis: Long) {
    Seconds5(5_000L),
    Seconds10(10_000L),
    Seconds30(30_000L),
    Minute1(60_000L),
    Minutes5(5 * 60_000L),
    Minutes15(15 * 60_000L),
    Minutes30(30 * 60_000L),
}

/**
 * @param account the active AdGuard account; its `profileId` is the server being configured.
 * @param draft the filter as it is being changed in the open Filters sheet; `null` while the sheet is closed.
 * @param grouped lookups of one visit share a row.
 * @param pages how many pages were read since the first; the list's "near the end" trigger depends on it, because a page
 *   can arrive without adding a row (its requests folded into the row above).
 * @param loaded a first page arrived for this account, server and filter: until then "nothing logged" isn't known.
 * @param websiteLog the website's log can be used: it has companies, parental categories and new requests (F3).
 * @param choices what the sheet's pages offer, for the draft's servers.
 * @param autoRefresh how often to look for new requests; `null` = off.
 * @param canGrow new requests can appear in this list (its period has no fixed end).
 * @param readAtMillis when AdGuard was last asked with success ("Last refreshed").
 * @param unseen new requests were added on top while the user was reading further down.
 * @param keeping what AdGuard keeps of this account; `null` while that isn't known, as always with an API key.
 */
data class AdGuardLogsUiState(
    val account: Account? = null,
    val filter: AdGuardLogFilter = AdGuardLogFilter(),
    val draft: AdGuardLogFilter? = null,
    val grouped: Boolean = true,
    val rows: List<AdGuardLogRow> = emptyList(),
    val names: AdGuardLogNames = AdGuardLogNames(),
    val pages: Int = 0,
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val more: AdGuardLogMore = AdGuardLogMore.End,
    val error: AdGuardLoadError? = null,
    val websiteLog: Boolean = false,
    val choices: Map<AdGuardLogChoiceKind, AdGuardLogChoices> = emptyMap(),
    val autoRefresh: AdGuardLogAutoRefresh? = null,
    val canGrow: Boolean = false,
    val readAtMillis: Long? = null,
    val unseen: Boolean = false,
    val keeping: AdGuardKeeping? = null,
) {
    val gap: AdGuardLogGap?
        get() = when {
            keeping == null -> null
            keeping.logging == false -> AdGuardLogGap.LoggingOff
            keeping.logsNothing -> AdGuardLogGap.KeptForNoTime
            keeping.logIsShorterThan(filter.period) -> AdGuardLogGap.ShorterThanPeriod
            else -> null
        }

    /** The periods worth offering. */
    val ranges: List<AdGuardLogRange> get() = keeping?.log.ranges

    /** Why the list is empty, once that is certain: read to the end, nothing running. Else `null`. */
    val empty: AdGuardLogEmpty?
        get() = when {
            !loaded || loading || refreshing || rows.isNotEmpty() || more != AdGuardLogMore.End -> null
            filter == AdGuardLogFilter(status = AdGuardLogResult.Blocked) -> AdGuardLogEmpty.NothingBlocked
            filter.isSet -> AdGuardLogEmpty.NothingFound
            // The reason is on the page already.
            keeping?.logsNothing == true -> null
            else -> AdGuardLogEmpty.NothingYet
        }

    /** The interval while auto refresh really runs: a failure pauses it until the user refreshes (F8). */
    val runningAutoRefresh: AdGuardLogAutoRefresh?
        get() = autoRefresh.takeIf { websiteLog && loaded && canGrow && error == null }
}

/** What a failed answer of the website's call means for the official one (plan 2026-12-23-adguard-logs, Task 1b); also used by Stats. */
internal enum class AdGuardWebFallback { None, Once, Always }

/**
 * - An answer the app can't use (400, 404, unreadable) means the private call changed: use the official log from now on.
 * - 401: the token authenticator never refreshes for a private path while the token looks valid (CLAUDE.md §11). The
 *   official call does, so it is tried once; the next first page asks the website again.
 * - Anything else (offline, 403, 429, server error) would fail there too, or must not be asked twice.
 */
internal fun ApiResult<*>.webFallback(): AdGuardWebFallback = when (this) {
    is ApiResult.Success, is ApiResult.NetworkFailure -> AdGuardWebFallback.None
    is ApiResult.SerializationFailure -> AdGuardWebFallback.Always
    is ApiResult.ServerFailure -> when (status) {
        400, 404 -> AdGuardWebFallback.Always
        401 -> AdGuardWebFallback.Once
        else -> AdGuardWebFallback.None
    }
}

internal fun productionLogCalls(): AdGuardLogCalls = object : AdGuardLogCalls {
    override suspend fun page(account: AccountId, origin: AdGuardLogOrigin, query: AdGuardLogQuery, cursor: String?) =
        when (origin) {
            AdGuardLogOrigin.Website -> ApiClient.adGuardWebApiFor(account).logPage(query, cursor)
            AdGuardLogOrigin.Official -> ApiClient.adGuardApiFor(account).logPage(query, cursor)
        }

    override suspend fun newer(account: AccountId, query: AdGuardLogQuery, cursor: String) =
        ApiClient.adGuardWebApiFor(account).newerLogEntries(query, cursor)

    override suspend fun servers(account: AccountId) = ApiClient.adGuardApiFor(account).allServers()

    override suspend fun devices(account: AccountId, serverIds: List<String>) =
        ApiClient.adGuardApiFor(account).devicesOf(serverIds)

    override suspend fun blocklists(account: AccountId) = ApiClient.adGuardApiFor(account).blocklistCatalog()

    override suspend fun services(account: AccountId) = ApiClient.adGuardApiFor(account).webServiceCatalog()

    override suspend fun countries(account: AccountId, serverIds: List<String>) =
        ApiClient.adGuardApiFor(account).logCountries(serverIds)

    override suspend fun contents(account: AccountId, serverIds: List<String>) =
        ApiClient.adGuardApiFor(account).logContents(serverIds)

    override suspend fun companies(account: AccountId, serverIds: List<String>) =
        ApiClient.adGuardWebApiFor(account).logCompanies(serverIds)

    override suspend fun keeping(account: AccountId) = ApiClient.adGuardWebApiFor(account).keeping()
}
