package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBooleanSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEdit
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.data.adguard.settings.AdGuardValueSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardWebService
import org.rafee_m.dnshub.data.adguard.settings.editServerList
import org.rafee_m.dnshub.data.adguard.settings.gate
import org.rafee_m.dnshub.data.adguard.settings.parentalCategorySetting
import org.rafee_m.dnshub.data.adguard.settings.setServiceBlocked as serviceBlockedEdit
import org.rafee_m.dnshub.data.adguard.settings.settingsWithCategories
import org.rafee_m.dnshub.data.adguard.settings.webServiceCatalog
import org.rafee_m.dnshub.data.adguard.settings.writeCategory
import org.rafee_m.dnshub.data.network.ADGUARD_API_HOST
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.adguard.AdGuardParentalCategory
import org.rafee_m.dnshub.domain.adguard.AdGuardPause
import org.rafee_m.dnshub.domain.adguard.AdGuardPauseCheck
import org.rafee_m.dnshub.domain.adguard.AdGuardScheduleDay
import org.rafee_m.dnshub.domain.adguard.AdGuardTimeOfDay
import org.rafee_m.dnshub.domain.adguard.AdGuardWeekday
import org.rafee_m.dnshub.domain.adguard.adGuardWeek
import org.rafee_m.dnshub.domain.adguard.addPause as addPauseEdit
import org.rafee_m.dnshub.domain.adguard.checkPause as checkPauseRule
import org.rafee_m.dnshub.domain.adguard.editPause as editPauseEdit
import org.rafee_m.dnshub.domain.adguard.parentalOnRisk
import org.rafee_m.dnshub.domain.adguard.removePause as removePauseEdit
import org.rafee_m.dnshub.domain.adguard.softwareRisk

/** AdGuard's services catalog for one stored account (production: `ApiClient.adGuardApiFor(account)`). */
interface AdGuardWebServiceCalls {
    suspend fun catalog(account: AccountId): ApiResult<List<AdGuardWebService>>
}

/** What became of a pause the user saved in the dialog. */
sealed interface AdGuardPauseSubmit {
    /** On its way; the dialog closes and the page shows AdGuard's answer. */
    data object Sent : AdGuardPauseSubmit

    /** Not now: another change runs, or the schedule is unknown. The dialog stays open. */
    data object Busy : AdGuardPauseSubmit

    /** The pause doesn't fit the schedule shown; the dialog says why. */
    data class Invalid(val check: AdGuardPauseCheck) : AdGuardPauseSubmit
}

/** A change on the Parental pages that could make the server refuse AdGuard's own address, so the app looks before it. */
sealed interface AdGuardParentalRisky {
    /** Parental control on: whatever it blocks works again. */
    data object Enable : AdGuardParentalRisky

    /** The category that holds AdGuard's own address. */
    data class Block(val category: String) : AdGuardParentalRisky
}

/** The question before such a change. [certain] `false`: the server's settings couldn't be read whole, so it only may. */
data class AdGuardParentalQuestion(val change: AdGuardParentalRisky, val certain: Boolean)

/**
 * @param page the shared settings-page state (account, server, loading, the four switches, saving, notices).
 * @param services the Services page's rows (catalog joined with `blocked_services`, name order); `null` while unknown
 *   (not loaded, or the read lacked the list: never shown as "nothing blocked").
 * @param blockedCount how many services are blocked, for the Parental page's row; `null` while unknown.
 * @param savingService the service whose switch is being saved, for that row's progress.
 * @param week the pause schedule's seven days, Monday first (a free day has no pauses), with a change being saved
 *   already applied; `null` while unknown (not loaded, or a day AdGuard sent can't be sent back whole: read-only).
 * @param serviceGroups the groups the Services page can be narrowed to; empty when the catalog has none (API key).
 * @param categories the Categories page's rows; `null` while unknown: not loaded, couldn't be read, or signed in with an API key.
 * @param looking a change about to be made, while the app reads what the server refuses; its switch shows it already.
 */
data class AdGuardParentalUiState(
    val page: AdGuardSettingsPageUiState = AdGuardSettingsPageUiState(),
    val services: List<AdGuardServiceRow>? = null,
    val blockedCount: Int? = null,
    val savingService: String? = null,
    val week: List<AdGuardScheduleDay>? = null,
    val serviceGroups: List<String> = emptyList(),
    val categories: List<AdGuardCategoryRow>? = null,
    val looking: AdGuardParentalRisky? = null,
    val asking: AdGuardParentalQuestion? = null,
) {
    /** The Parental control switch; `null` when AdGuard didn't send it. */
    val enabled: Boolean? get() = if (looking == AdGuardParentalRisky.Enable) true else page.values[AdGuardSettingRegistry.parentalEnabled.id]

    /** The Parental control switch is on its way. */
    val savingEnabled: Boolean get() = looking == AdGuardParentalRisky.Enable || page.saving == AdGuardSettingRegistry.parentalEnabled.id

    /** One change at a time: every other switch and button waits. */
    val busy: Boolean get() = page.saving != null || looking != null

    /** Loaded, but the services list couldn't be read whole: the Services page shows an error, never an empty list. */
    val servicesUnknown: Boolean get() = page.loaded && services == null

    /** The categories have a page of their own; for an API key, which AdGuard never shows them to, the row opens the website. */
    val categoriesInApp: Boolean get() = page.account?.hasAdGuardWebApi == true

    /** Loaded, but the categories couldn't be read: the page says so and offers the website, never "nothing blocked". */
    val categoriesUnknown: Boolean get() = page.loaded && categories == null

    /** For "N categories blocked"; `null` while unknown. */
    val categoriesBlocked: Int? get() = categories?.count { it.blocked }

    /** This category's switch is on its way. */
    fun isSaving(category: String): Boolean =
        looking == AdGuardParentalRisky.Block(category) || page.saving == parentalCategorySetting(category).id

    /** Loaded, but the schedule can't be changed safely here: the page shows it read-only and links the website. */
    val scheduleUnknown: Boolean get() = page.loaded && week == null

    /** A schedule change is being saved. */
    val savingSchedule: Boolean get() = page.saving == AdGuardSettingRegistry.pauseSchedule.id
}

/**
 * Settings → Parental control, its Services page and its Pause schedule page (plan 2026-12-19-adguard-parental,
 * Tasks 4–5; screens design §7.9).
 * One instance serves the pages (same `viewModel` key), so a change on a sub-page is on the main page when the user
 * goes back.
 *
 * The page logic is the shared [AdGuardServerSettingsPage], with AdGuard's services catalog as its second read: the
 * switches are its rows, and a service switch is a list edit on AdGuard's **fresh** `blocked_services` (AdGuard
 * replaces the list with what is sent). [state] is derived with `combine` + `stateIn`, as on User rules.
 */
class AdGuardParentalViewModel(
    accounts: AccountRepository,
    private val calls: AdGuardServerSettingsCalls,
    serviceCalls: AdGuardWebServiceCalls,
    private val writes: AdGuardServerWrites,
    private val apiHost: String,
) : ViewModel() {

    private val page = AdGuardServerSettingsPage(
        scope = viewModelScope,
        rows = AdGuardSettingRegistry.parental,
        accounts = accounts,
        calls = calls,
        writes = writes,
        catalogRead = serviceCalls::catalog,
    )

    private val savingService = MutableStateFlow<String?>(null)

    private data class Talk(val looking: AdGuardParentalRisky? = null, val asking: AdGuardParentalQuestion? = null)

    private val talk = MutableStateFlow(Talk())
    private var lookJob: Job? = null
    private var shownServer: Pair<AccountId?, String?>? = null

    val state: StateFlow<AdGuardParentalUiState> = combine(page.state, page.catalog, savingService, talk) { page, catalog, saving, talk ->
        // Built here, once per change, not in composition (CLAUDE.md §9): 141 services sorted by name.
        val entries = page.shownList(AdGuardSettingRegistry.blockedServices)
        AdGuardParentalUiState(
            page = page,
            services = if (catalog != null && entries != null) parentalServiceRows(catalog, entries) else null,
            blockedCount = entries?.let(::blockedServiceCount),
            serviceGroups = catalog?.let(::serviceGroups).orEmpty(),
            savingService = saving.takeIf { page.saving == AdGuardSettingRegistry.blockedServices.id },
            week = page.shownList(AdGuardSettingRegistry.pauseSchedule)?.let(::adGuardWeek),
            categories = page.settings?.parental?.blockedCategories?.let(::parentalCategoryRows)?.map {
                if (talk.looking == AdGuardParentalRisky.Block(it.id)) it.copy(blocked = true) else it
            },
            looking = talk.looking,
            asking = talk.asking,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AdGuardParentalUiState())

    /** Called when any of the pages appears: loads, or reads again quietly. */
    fun open() {
        page.open()
        val server = page.state.value.account.let { it?.id to it?.profileId }
        if (shownServer != null && shownServer != server) {
            // The look and the question are about the server before.
            lookJob?.cancel()
            talk.value = Talk()
        }
        shownServer = server
    }

    /** Pull-to-refresh. */
    fun refresh() = page.refresh()

    /** One of the page's four switches (the Parental control switch, or one of the three protections). */
    fun set(setting: AdGuardBooleanSetting, value: Boolean) {
        if (!ready()) return
        if (setting == AdGuardSettingRegistry.parentalEnabled && value) {
            if (page.state.value.values[setting.id] == false) begin(AdGuardParentalRisky.Enable)
        } else {
            page.set(setting, value)
        }
    }

    /** "Enable" on a sub-page's notice: switches Parental control on. */
    fun enable() = set(AdGuardSettingRegistry.parentalEnabled, true)

    /** One change at a time, a look before one counted: the page itself knows nothing of a look. */
    private fun ready(): Boolean = page.state.value.let { it.loaded && !it.loading && it.saving == null } && talk.value.looking == null

    /**
     * Makes [change], or asks first when the server would refuse AdGuard's own address after it: with Private DNS on, the app finds AdGuard
     * through this very server and couldn't take the change back. What the server refuses is read at this moment, under the lock of the
     * writes, not taken from the screen. An API key can't see the categories, so there is nothing to look for (PC2).
     */
    private fun begin(change: AdGuardParentalRisky) {
        val account = page.state.value.account ?: return
        val serverId = account.profileId ?: return
        if (!account.hasAdGuardWebApi) return send(change)
        talk.value = Talk(looking = change)
        lookJob = viewModelScope.launch {
            val read = writes.run(account.id, serverId) { calls.read(account.id, serverId) }
            val gate = (read as? ApiResult.Success)?.value?.gate(seesCategories = true)
            // Without any connection the change can't be sent either, and says so.
            val risk = when (change) {
                AdGuardParentalRisky.Enable -> parentalOnRisk(gate, apiHost)
                is AdGuardParentalRisky.Block -> softwareRisk(gate, apiHost)
            }
            if (risk != null && !read.wasNeverSent()) {
                val certain = gate != null && (change is AdGuardParentalRisky.Block || gate.softwareBlocked != null)
                talk.value = Talk(asking = AdGuardParentalQuestion(change, certain))
            } else {
                talk.value = Talk()
                send(change)
            }
        }
    }

    private fun send(change: AdGuardParentalRisky) {
        when (change) {
            AdGuardParentalRisky.Enable -> page.set(AdGuardSettingRegistry.parentalEnabled, true)
            is AdGuardParentalRisky.Block -> page.setValue(parentalCategorySetting(change.category), true)
        }
    }

    /** Blocks or unblocks one website category; ignored while another change runs. "Software" may ask first. */
    fun setCategoryBlocked(id: String, blocked: Boolean) {
        if (!ready()) return
        val setting = parentalCategorySetting(id)
        if (page.state.value.settings?.let(setting::read) != !blocked) return
        if (blocked && id == AdGuardParentalCategory.Software.apiValue) begin(AdGuardParentalRisky.Block(id)) else page.setValue(setting, blocked)
    }

    /** "Continue anyway". */
    fun confirm() {
        val asked = talk.value.asking ?: return
        dismiss()
        send(asked.change)
    }

    fun dismiss() = talk.update { it.copy(asking = null) }

    /** Blocks or unblocks one service; ignored while another change runs. */
    fun setServiceBlocked(id: String, blocked: Boolean) {
        if (!ready()) return
        val started = page.editList(
            AdGuardSettingRegistry.blockedServices,
            serviceBlockedEdit(id, blocked),
            onDone = { savingService.value = null },
        )
        if (started) savingService.value = id
    }

    /**
     * Whether a pause from [start] to [end] on [day] fits the schedule shown ([replacing]: the pause being edited);
     * for the dialog to show its message while the user picks times. A pure check, no request.
     */
    fun checkPause(
        day: AdGuardWeekday,
        start: AdGuardTimeOfDay,
        end: AdGuardTimeOfDay,
        allDay: Boolean,
        replacing: AdGuardPause? = null,
    ): AdGuardPauseCheck? = shownSchedule()?.let { checkPauseRule(it, day, start, end, allDay, replacing) }

    /** Adds a pause (across midnight: two pieces, one write). The edit runs again on AdGuard's fresh schedule. */
    fun addPause(day: AdGuardWeekday, start: AdGuardTimeOfDay, end: AdGuardTimeOfDay, allDay: Boolean): AdGuardPauseSubmit =
        submit(checkPause(day, start, end, allDay)) { addPauseEdit(day, start, end, allDay) }

    /** Changes the pause [old] on [day]; refused (and the page says so) when it was removed elsewhere meanwhile. */
    fun editPause(
        day: AdGuardWeekday,
        old: AdGuardPause,
        start: AdGuardTimeOfDay,
        end: AdGuardTimeOfDay,
        allDay: Boolean,
    ): AdGuardPauseSubmit = submit(checkPause(day, start, end, allDay, replacing = old)) {
        editPauseEdit(day, old, start, end, allDay)
    }

    /** Removes the pause [pause] from [day]. Returns `false` when another change runs. */
    fun removePause(day: AdGuardWeekday, pause: AdGuardPause): Boolean =
        ready() && shownSchedule() != null && page.editList(AdGuardSettingRegistry.pauseSchedule, removePauseEdit(day, pause))

    /** After the page showed the notice. */
    fun consumeNotice() = page.consumeNotice()

    private fun shownSchedule(): List<AdGuardScheduleDay>? =
        page.state.value.shownList(AdGuardSettingRegistry.pauseSchedule)

    private fun submit(
        check: AdGuardPauseCheck?,
        edit: () -> (List<AdGuardScheduleDay>) -> List<AdGuardScheduleDay>?,
    ): AdGuardPauseSubmit = when (check) {
        null -> AdGuardPauseSubmit.Busy
        is AdGuardPauseCheck.Ok ->
            if (ready() && page.editList(AdGuardSettingRegistry.pauseSchedule, edit())) AdGuardPauseSubmit.Sent else AdGuardPauseSubmit.Busy
        AdGuardPauseCheck.EndsAtMidnight, is AdGuardPauseCheck.DayFull, is AdGuardPauseCheck.Overlaps ->
            AdGuardPauseSubmit.Invalid(check)
    }

    companion object {
        /** The Parental pages use this with the same `viewModel(key = …)`, so they share one instance. */
        const val KEY = "adguard-parental"

        val factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "AdGuardParentalViewModel needs the Application"
                }
                val accounts = AccountRepositories.getInstance(application)
                AdGuardParentalViewModel(
                    accounts = accounts,
                    calls = parentalCalls { accounts.account(it)?.hasAdGuardWebApi == true },
                    serviceCalls = object : AdGuardWebServiceCalls {
                        override suspend fun catalog(account: AccountId) = ApiClient.adGuardApiFor(account)
                            .webServiceCatalog(ApiClient.adGuardWebApiFor(account).takeIf { accounts.account(account)?.hasAdGuardWebApi == true })
                    },
                    writes = ApiClient.adGuardServerWrites,
                    apiHost = ADGUARD_API_HOST,
                )
            }
        }
    }
}

/**
 * The settings calls of the Parental pages: as on every page, but each read brings the blocked categories along, the one after a list was
 * changed too. So they are never missing after a change that has nothing to do with them.
 *
 * @param website whether the account is signed in with e-mail and password.
 */
private fun parentalCalls(website: (AccountId) -> Boolean): AdGuardServerSettingsCalls {
    val official = productionSettingsCalls()
    return object : AdGuardServerSettingsCalls by official {
        override suspend fun read(account: AccountId, serverId: String) =
            ApiClient.adGuardApiFor(account).settingsWithCategories(serverId, if (website(account)) ApiClient.adGuardWebApiFor(account) else null)

        // The only values of these pages are the categories.
        override suspend fun <V : Any> writeValue(account: AccountId, serverId: String, setting: AdGuardValueSetting<V>, value: V) =
            ApiClient.adGuardWebApiFor(account).writeCategory(serverId, setting, value)

        override suspend fun <E> editList(
            account: AccountId,
            serverId: String,
            list: AdGuardListSetting<E>,
            edit: (List<E>) -> List<E>?,
        ): AdGuardListEdit<E> =
            ApiClient.adGuardApiFor(account).editServerList(ApiClient.adGuardServerWrites, account, serverId, list, edit, read = { read(account, serverId) })
    }
}
