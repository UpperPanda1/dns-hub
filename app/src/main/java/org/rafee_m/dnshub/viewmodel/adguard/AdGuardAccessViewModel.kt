package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.account.AdGuardRulesUsage
import org.rafee_m.dnshub.data.adguard.account.accessRulesUsage
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.data.network.ADGUARD_API_HOST
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessChange
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessInput
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessList
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessRisk
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessRow
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessState
import org.rafee_m.dnshub.domain.adguard.accessRisk
import org.rafee_m.dnshub.domain.adguard.adGuardAccessRow
import org.rafee_m.dnshub.domain.adguard.after
import org.rafee_m.dnshub.domain.adguard.buildAccessEntries
import org.rafee_m.dnshub.domain.adguard.removeAccessEntry
import org.rafee_m.dnshub.domain.adguard.saveAccessEntries

/**
 * @param page the shared settings-page state (account, server, loading, both switches, saving, notices).
 * @param lists each list's entries in AdGuard's order, a change being saved included; a list that is missing here is
 *   unknown (not loaded yet, or the read lacked it), never "empty".
 * @param usage the account's counter for disallowed clients and domains; `null` when it couldn't be read.
 */
data class AdGuardAccessUiState(
    val page: AdGuardSettingsPageUiState = AdGuardSettingsPageUiState(),
    val lists: Map<AdGuardAccessList, List<AdGuardAccessRow>> = emptyMap(),
    val usage: AdGuardRulesUsage? = null,
) {
    fun rows(list: AdGuardAccessList): List<AdGuardAccessRow>? = lists[list]

    /**
     * How many more entries [list] can take in the account's plan; `null` for allowed clients, which don't count, and while the
     * counter isn't known (then AdGuard's own answer decides).
     */
    fun roomFor(list: AdGuardAccessList): Long? =
        if (list == AdGuardAccessList.AllowedClients) null else usage?.rules?.let { (it.limit - it.used).coerceAtLeast(0) }
}

/**
 * Settings → Access settings (plan 2026-12-24-adguard-access, Task 3; screens design §7.10).
 *
 * Built like [AdGuardUserRulesViewModel] on the shared [AdGuardServerSettingsPage]: every change is made on the list as
 * AdGuard stores it at that moment, so what the website added meanwhile survives (the website's own Save doesn't do that).
 *
 * A change goes in two steps, so that the screen can ask in between: [risk] says whether it would lock this phone or the app
 * out, [apply] makes it. What an entry means and what is risky are pure rules in `domain/adguard/AdGuardAccess.kt`.
 *
 * @param apiHost where the app's own requests to AdGuard go; a server that refuses it can't be repaired from this phone.
 */
class AdGuardAccessViewModel(
    accounts: AccountRepository,
    calls: AdGuardServerSettingsCalls,
    usageCalls: AdGuardRulesUsageCalls,
    writes: AdGuardServerWrites,
    private val apiHost: String,
) : ViewModel() {

    private val page = AdGuardServerSettingsPage<Nothing>(viewModelScope, AdGuardSettingRegistry.access, accounts, calls, writes)
    private val counter = AdGuardRulesCounter(viewModelScope, accounts, usageCalls)

    val state: StateFlow<AdGuardAccessUiState> = combine(page.state, counter.last) { page, usage ->
        AdGuardAccessUiState(
            page = page,
            lists = buildMap {
                AdGuardAccessList.entries.forEach { list ->
                    page.shownList(list.setting())?.let { entries -> put(list, entries.map { adGuardAccessRow(list, it) }) }
                }
            },
            usage = usage?.of(page.account?.id),
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AdGuardAccessUiState())

    /** Called when the page appears. */
    fun open() {
        page.open()
        counter.load()
    }

    /** Pull-to-refresh. */
    fun refresh() {
        page.refresh()
        counter.load()
    }

    fun setBlockScanners(on: Boolean) = page.set(AdGuardSettingRegistry.blockKnownScanners, on)

    /** What the dialog would store for [typed]; [replacing] is the entry being edited. A pure check, no request. */
    fun check(list: AdGuardAccessList, typed: String, replacing: String? = null): AdGuardAccessInput =
        buildAccessEntries(list, typed, shown(list).orEmpty(), replacing)

    /** Whether [change] would lock this phone or the app out, so that the screen asks first; `null` when it wouldn't. */
    fun risk(change: AdGuardAccessChange): AdGuardAccessRisk? {
        val now = AdGuardAccessState(
            // Not known counts as on: then rather one question too many.
            enabled = page.state.value.values[AdGuardSettingRegistry.accessEnabled.id] ?: true,
            allowed = shown(AdGuardAccessList.AllowedClients).orEmpty(),
            disallowed = shown(AdGuardAccessList.DisallowedClients).orEmpty(),
            domains = shown(AdGuardAccessList.DisallowedDomains).orEmpty(),
        )
        return accessRisk(now, now.after(change), apiHost)
    }

    /** Makes [change]. `false`, doing nothing, while another change runs or the list is unknown. */
    fun apply(change: AdGuardAccessChange): Boolean = when (change) {
        is AdGuardAccessChange.Enable -> (page.state.value.saving == null).also { idle ->
            if (idle) page.set(AdGuardSettingRegistry.accessEnabled, change.on)
        }
        is AdGuardAccessChange.Save -> edit(change.list, saveAccessEntries(change.entries, change.replacing))
        is AdGuardAccessChange.Remove -> edit(change.list, removeAccessEntry(change.stored))
    }

    /** After the page showed the notice. */
    fun consumeNotice() = page.consumeNotice()

    private fun edit(list: AdGuardAccessList, edit: (List<String>) -> List<String>?): Boolean {
        if (shown(list) == null) return false
        // Allowed clients don't count towards the limit, so there is nothing to read again.
        val counts = list != AdGuardAccessList.AllowedClients
        return page.editList(list.setting(), edit, onDone = { if (counts) counter.load() })
    }

    private fun shown(list: AdGuardAccessList): List<String>? = page.state.value.shownList(list.setting())

    private fun AdGuardAccessList.setting(): AdGuardListSetting<String> = when (this) {
        AdGuardAccessList.AllowedClients -> AdGuardSettingRegistry.allowedClients
        AdGuardAccessList.DisallowedClients -> AdGuardSettingRegistry.blockedClients
        AdGuardAccessList.DisallowedDomains -> AdGuardSettingRegistry.blockedDomainRules
    }

    companion object {
        val factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "AdGuardAccessViewModel needs the Application"
                }
                AdGuardAccessViewModel(
                    accounts = AccountRepositories.getInstance(application),
                    calls = productionSettingsCalls(),
                    usageCalls = object : AdGuardRulesUsageCalls {
                        override suspend fun usage(account: AccountId) = ApiClient.adGuardApiFor(account).accessRulesUsage()
                    },
                    writes = ApiClient.adGuardServerWrites,
                    apiHost = ADGUARD_API_HOST,
                )
            }
        }
    }
}
