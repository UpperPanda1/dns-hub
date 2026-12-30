package org.rafee_m.dnshub.viewmodel.adguard

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import org.rafee_m.dnshub.data.adguard.account.AdGuardServer
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogChoice
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklist
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.adguard.AdGuardCompanies
import org.rafee_m.dnshub.domain.adguard.AdGuardCompany
import org.rafee_m.dnshub.domain.adguard.AdGuardDestinations
import org.rafee_m.dnshub.domain.adguard.AdGuardKeeping
import org.rafee_m.dnshub.domain.adguard.AdGuardRetention
import org.rafee_m.dnshub.domain.adguard.AdGuardStats
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsBlocked
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsPoint
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsQuery
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsRow
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan

internal fun stats(requests: Long, blocklist: String? = null) = AdGuardStats(
    span = AdGuardStatsSpan.Hours24,
    points = listOf(AdGuardStatsPoint(1, requests, 0)),
    blocklists = listOfNotNull(blocklist?.let { AdGuardStatsBlocked(it, 1) }),
)

/** An account that keeps everything, unless a test says otherwise. */
internal fun keptFor(statistics: AdGuardRetention? = AdGuardRetention.Days90, logging: Boolean? = true, log: AdGuardRetention? = AdGuardRetention.Days90) =
    AdGuardKeeping(logging, log, statistics)

internal fun <T> ok(value: T): ApiResult<T> = ApiResult.Success(value, 200)
internal fun failure(status: Int): ApiResult<Nothing> = ApiResult.ServerFailure(status, emptyList())
internal val offline: ApiResult<Nothing> = ApiResult.NetworkFailure(IOException("offline"))

/** Remembers what was asked, as "source account servers period countries". */
internal class FakeStatsCalls : AdGuardStatsCalls {
    val calls = mutableListOf<String>()
    var website: (AdGuardStatsQuery) -> ApiResult<AdGuardStats> = { ok(stats(7)) }
    var official: (AdGuardStatsQuery) -> ApiResult<AdGuardStats> = { ok(stats(3)) }
    var gate: CompletableDeferred<Unit>? = null

    /** What the account keeps; asked beside the numbers, so it is counted apart from [calls]. */
    var keeping: ApiResult<AdGuardKeeping> = ok(keptFor())
    var keepingAsked = 0
    var keepingGate: CompletableDeferred<Unit>? = null
    var blocklists: ApiResult<List<AdGuardBlocklist>> = ok(listOf(AdGuardBlocklist("f1", "AdGuard DNS filter")))
    var countries: ApiResult<List<AdGuardLogChoice>> = ok(listOf(AdGuardLogChoice("US", requests = 9)))

    private fun name(source: String, account: AccountId, query: AdGuardStatsQuery) =
        "$source ${account.value} ${query.serverIds.joinToString("+")} ${query.span}" +
            query.countries.joinToString("") { " $it" }

    override suspend fun website(account: AccountId, query: AdGuardStatsQuery): ApiResult<AdGuardStats> {
        calls += name("web", account, query)
        val answer = website(query)
        gate?.await()
        return answer
    }

    override suspend fun official(account: AccountId, query: AdGuardStatsQuery): ApiResult<AdGuardStats> {
        calls += name("official", account, query)
        return official(query)
    }

    override suspend fun blocklists(account: AccountId) = blocklists.also { calls += "blocklists" }
    override suspend fun keeping(account: AccountId): ApiResult<AdGuardKeeping> {
        keepingAsked++
        val answer = keeping
        keepingGate?.await()
        return answer
    }

    override suspend fun servers(account: AccountId) = ok(emptyList<AdGuardServer>()).also { calls += "servers" }
    override suspend fun devices(account: AccountId, serverIds: List<String>) =
        ok(emptyList<AdGuardDevice>()).also { calls += "devices of $serverIds" }
    override suspend fun countries(account: AccountId, serverIds: List<String>) = countries.also { calls += "countries of $serverIds" }

    // --- the pages ---
    var webCompanies: (AdGuardStatsQuery) -> ApiResult<AdGuardCompanies> = { ok(companies("google" to 9L, "meta" to 4L)) }
    var keyCompanies: (AdGuardStatsQuery) -> ApiResult<AdGuardCompanies> = { ok(companies(null to 2L)) }
    var places: (AdGuardStatsQuery) -> ApiResult<AdGuardDestinations> = { ok(AdGuardDestinations(listOf(AdGuardStatsRow("DE", null, 5, 0)))) }
    var pageGate: CompletableDeferred<Unit>? = null

    override suspend fun websiteCompanies(account: AccountId, query: AdGuardStatsQuery): ApiResult<AdGuardCompanies> {
        calls += name("web-companies", account, query)
        val answer = webCompanies(query)
        pageGate?.await()
        return answer
    }

    override suspend fun officialCompanies(account: AccountId, query: AdGuardStatsQuery) =
        keyCompanies(query).also { calls += name("key-companies", account, query) }

    override suspend fun destinations(account: AccountId, query: AdGuardStatsQuery) =
        places(query).also { calls += name("destinations", account, query) }
}

/** Companies by id and requests; each has one more blocked request than the one before it. */
internal fun companies(vararg rows: Pair<String?, Long>) = AdGuardCompanies(
    rows.mapIndexed { i, (id, requests) -> AdGuardCompany(id, id ?: "Named", requests, i.toLong(), 1, "a.example", null) },
)
