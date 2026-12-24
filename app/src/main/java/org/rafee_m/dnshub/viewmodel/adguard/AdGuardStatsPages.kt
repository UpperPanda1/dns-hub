package org.rafee_m.dnshub.viewmodel.adguard

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.adguard.AdGuardCompanies
import org.rafee_m.dnshub.domain.adguard.AdGuardCompanySort
import org.rafee_m.dnshub.domain.adguard.AdGuardDestinations
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsQuery
import org.rafee_m.dnshub.domain.adguard.sortedFor

// The pages behind two cards of the Stats tab (plan 2026-12-24-adguard-companies-destinations, Task 3). They are part of the tab:
// the same period and filters, changed there or here.

sealed interface AdGuardStatsPage {
    /** @param country the page of one destination, opened from [Destinations]; it counts instead of the filter's countries. */
    data class Companies(val country: String? = null) : AdGuardStatsPage
    data object Destinations : AdGuardStatsPage
}

/** Where Back leads; `null` is the tab itself. */
internal val AdGuardStatsPage.parent: AdGuardStatsPage?
    get() = if (this is AdGuardStatsPage.Companies && country != null) AdGuardStatsPage.Destinations else null

/** What a page shows. */
sealed interface AdGuardStatsList {
    /** `false` when AdGuard has more rows than were read. */
    val complete: Boolean

    /** Since when the numbers count, if that isn't what the period says. */
    val sinceMillis: Long?
    val isEmpty: Boolean

    /** @param companies in the order chosen on the page. */
    data class Companies(val companies: AdGuardCompanies) : AdGuardStatsList {
        override val complete get() = companies.complete
        override val sinceMillis get() = companies.sinceMillis
        override val isEmpty get() = companies.rows.isEmpty()
    }

    data class Destinations(val destinations: AdGuardDestinations) : AdGuardStatsList {
        override val complete get() = destinations.complete
        override val sinceMillis get() = destinations.sinceMillis
        override val isEmpty get() = destinations.rows.isEmpty()
    }
}

/** The open page's list; [outdated], [loading] and [refreshing] mean the same as in [AdGuardStatsUiState]. */
data class AdGuardStatsListState(
    val list: AdGuardStatsList? = null,
    val outdated: Boolean = false,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: AdGuardLoadError? = null,
)

/**
 * Reads the open page's list into the tab's [state]. A plain class, so that the tab's ViewModel stays readable; it lives as long as
 * that and uses its [scope].
 *
 * @param question the page's question now; `null` when nobody is signed in.
 * @param read asks AdGuard. It knows the account.
 */
internal class AdGuardStatsPages(
    private val state: MutableStateFlow<AdGuardStatsUiState>,
    private val scope: CoroutineScope,
    private val question: (AdGuardStatsPage) -> AdGuardStatsQuery?,
    private val read: suspend (AdGuardStatsPage, AdGuardStatsQuery) -> ApiResult<AdGuardStatsList>,
) {
    private var job: Job? = null

    /** By kind of list and question, so going back to *Destinations* or to a period is instant. */
    private val answers = mutableMapOf<Pair<Boolean, AdGuardStatsQuery>, AdGuardStatsList>()

    /** The answers older than the last refresh. They still show at once, so the place in the list isn't lost, but are read again. */
    private val old = mutableSetOf<Pair<Boolean, AdGuardStatsQuery>>()

    /** Shows [page], or the tab with `null`. Nothing of the page before stays on screen. */
    fun show(page: AdGuardStatsPage?) {
        job?.cancel()
        state.update { it.copy(page = page, list = AdGuardStatsListState()) }
        ask()
    }

    /** The question changed: from the kept answers if possible, else the old rows stay, marked, until the new ones are there. */
    fun ask() {
        val (page, query) = current() ?: return
        val kept = answers[page.key(query)]
        if (kept == null) {
            state.update { it.copy(list = it.list.copy(outdated = it.list.list != null)) }
            load(page, query)
        } else {
            job?.cancel()
            state.update { it.copy(list = AdGuardStatsListState(kept.sorted(it.companySort))) }
            if (page.key(query) in old) load(page, query)
        }
    }

    /** The question on screen again. */
    fun refresh() {
        if (job?.isActive == true) return
        val (page, query) = current() ?: return
        old += answers.keys
        load(page, query)
    }

    /** The tab was read anew: rows from before must not open under its new numbers. */
    fun forget() {
        answers.clear()
        old.clear()
    }

    /** Asks nothing: every row is there already. */
    fun sort(sort: AdGuardCompanySort) =
        state.update { it.copy(companySort = sort, list = it.list.copy(list = it.list.list?.sorted(sort))) }

    /** Forgets everything of the account, without touching the state: the caller replaces that as a whole. */
    fun reset() {
        job?.cancel()
        forget()
    }

    private fun current(): Pair<AdGuardStatsPage, AdGuardStatsQuery>? {
        val page = state.value.page ?: return null
        return question(page)?.let { page to it }
    }

    private fun load(page: AdGuardStatsPage, query: AdGuardStatsQuery) {
        job?.cancel()
        state.update {
            val again = it.list.list != null && !it.list.outdated
            it.copy(list = it.list.copy(loading = !again, refreshing = again, error = null))
        }
        job = scope.launch {
            when (val result = read(page, query)) {
                is ApiResult.Success -> {
                    answers[page.key(query)] = result.value
                    old -= page.key(query)
                    // The order may have been changed meanwhile.
                    state.update { it.copy(list = AdGuardStatsListState(result.value.sorted(it.companySort))) }
                }
                is ApiResult.ServerFailure, is ApiResult.NetworkFailure, is ApiResult.SerializationFailure -> state.update {
                    // Rows of another question must not stand under this one's heading.
                    val rows = it.list.list.takeUnless { _ -> it.list.outdated }
                    it.copy(list = AdGuardStatsListState(rows, error = result.settingsLoadError() ?: AdGuardLoadError.Unknown))
                }
            }
        }
    }

    private fun AdGuardStatsPage.key(query: AdGuardStatsQuery) = (this is AdGuardStatsPage.Companies) to query

    private fun AdGuardStatsList.sorted(sort: AdGuardCompanySort): AdGuardStatsList = when (this) {
        is AdGuardStatsList.Companies -> copy(companies = companies.copy(rows = companies.rows.sortedFor(sort)))
        is AdGuardStatsList.Destinations -> this
    }
}
