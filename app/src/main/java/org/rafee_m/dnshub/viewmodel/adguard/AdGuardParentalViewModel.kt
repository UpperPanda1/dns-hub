package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBooleanSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.data.adguard.settings.AdGuardWebService
import org.rafee_m.dnshub.data.adguard.settings.setServiceBlocked as serviceBlockedEdit
import org.rafee_m.dnshub.data.adguard.settings.webServiceCatalog
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId

/** AdGuard's services catalog for one stored account (production: `ApiClient.adGuardApiFor(account)`). */
interface AdGuardWebServiceCalls {
    suspend fun catalog(account: AccountId): ApiResult<List<AdGuardWebService>>
}

/**
 * @param page the shared settings-page state (account, server, loading, the four switches, saving, notices).
 * @param services the Services page's rows (catalog joined with `blocked_services`, name order); `null` while unknown
 *   (not loaded, or the read lacked the list: never shown as "nothing blocked").
 * @param blockedCount how many services are blocked, for the Parental page's row; `null` while unknown.
 * @param savingService the service whose switch is being saved, for that row's progress.
 */
data class AdGuardParentalUiState(
    val page: AdGuardSettingsPageUiState = AdGuardSettingsPageUiState(),
    val services: List<AdGuardServiceRow>? = null,
    val blockedCount: Int? = null,
    val savingService: String? = null,
) {
    /** The Parental control switch; `null` when AdGuard didn't send it. */
    val enabled: Boolean? get() = page.values[AdGuardSettingRegistry.parentalEnabled.id]

    /** Loaded, but the services list couldn't be read whole: the Services page shows an error, never an empty list. */
    val servicesUnknown: Boolean get() = page.loaded && services == null
}

/**
 * Settings → Parental control and its Services page (plan 2026-12-19-adguard-parental, Task 4; screens design §7.9).
 * One instance serves the pages (same `viewModel` key), so a change on a sub-page is on the main page when the user
 * goes back.
 *
 * The page logic is the shared [AdGuardServerSettingsPage], with AdGuard's services catalog as its second read: the
 * switches are its rows, and a service switch is a list edit on AdGuard's **fresh** `blocked_services` (AdGuard
 * replaces the list with what is sent). [state] is derived with `combine` + `stateIn`, as on User rules.
 */
class AdGuardParentalViewModel(
    accounts: AccountRepository,
    calls: AdGuardServerSettingsCalls,
    serviceCalls: AdGuardWebServiceCalls,
    writes: AdGuardServerWrites,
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

    val state: StateFlow<AdGuardParentalUiState> = combine(page.state, page.catalog, savingService) { page, catalog, saving ->
        // Built here, once per change, not in composition (CLAUDE.md §9): 141 services sorted by name.
        val entries = page.shownList(AdGuardSettingRegistry.blockedServices)
        AdGuardParentalUiState(
            page = page,
            services = if (catalog != null && entries != null) parentalServiceRows(catalog, entries) else null,
            blockedCount = entries?.let(::blockedServiceCount),
            savingService = saving.takeIf { page.saving == AdGuardSettingRegistry.blockedServices.id },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AdGuardParentalUiState())

    /** Called when any of the pages appears: loads, or reads again quietly. */
    fun open() = page.open()

    /** Pull-to-refresh. */
    fun refresh() = page.refresh()

    /** One of the page's four switches (the Parental control switch, or one of the three protections). */
    fun set(setting: AdGuardBooleanSetting, value: Boolean) = page.set(setting, value)

    /** "Enable" on a sub-page's notice: switches Parental control on. */
    fun enable() = page.set(AdGuardSettingRegistry.parentalEnabled, true)

    /** Blocks or unblocks one service; ignored while another change runs. */
    fun setServiceBlocked(id: String, blocked: Boolean) {
        val started = page.editList(
            AdGuardSettingRegistry.blockedServices,
            serviceBlockedEdit(id, blocked),
            onDone = { savingService.value = null },
        )
        if (started) savingService.value = id
    }

    /** After the page showed the notice. */
    fun consumeNotice() = page.consumeNotice()

    companion object {
        /** The Parental pages use this with the same `viewModel(key = …)`, so they share one instance. */
        const val KEY = "adguard-parental"

        val factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "AdGuardParentalViewModel needs the Application"
                }
                AdGuardParentalViewModel(
                    accounts = AccountRepositories.getInstance(application),
                    calls = productionSettingsCalls(),
                    serviceCalls = object : AdGuardWebServiceCalls {
                        override suspend fun catalog(account: AccountId) = ApiClient.adGuardApiFor(account).webServiceCatalog()
                    },
                    writes = ApiClient.adGuardServerWrites,
                )
            }
        }
    }
}
