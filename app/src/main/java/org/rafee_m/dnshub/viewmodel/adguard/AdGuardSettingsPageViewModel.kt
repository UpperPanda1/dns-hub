package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.StateFlow
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBooleanSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEdit
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.adguard.settings.AdGuardValueSetting
import org.rafee_m.dnshub.data.adguard.settings.editServerList
import org.rafee_m.dnshub.data.adguard.settings.serverGate
import org.rafee_m.dnshub.data.adguard.settings.serverSettings
import org.rafee_m.dnshub.data.adguard.settings.setServerSetting
import org.rafee_m.dnshub.data.adguard.settings.setServerValue
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.adguard.AdGuardServerGate

/**
 * One page of AdGuard server switches (plan 2026-12-17-adguard-settings-foundation-and-security, Task 2): the
 * Security page and Advanced, with their [rows] from `AdGuardSettingRegistry`. Everything it does is [AdGuardServerSettingsPage]'s,
 * run in this ViewModel's `viewModelScope` (plan 2026-12-18-adguard-user-rules, Task 1).
 */
class AdGuardSettingsPageViewModel(
    rows: List<AdGuardBooleanSetting>,
    accounts: AccountRepository,
    calls: AdGuardServerSettingsCalls,
    writes: AdGuardServerWrites,
) : ViewModel() {

    private val page = AdGuardServerSettingsPage<Nothing>(viewModelScope, rows, accounts, calls, writes)

    val state: StateFlow<AdGuardSettingsPageUiState> = page.state

    /** Called when the page appears: loads only if nothing is kept for this account and server. */
    fun open() = page.open()

    /** Pull-to-refresh: asks again, keeping what is shown until the answer arrives. Ignored while a write runs. */
    fun refresh() = page.refresh()

    /** Sets [setting] to [value]; ignored for a row of another page, an unknown value, or while a write runs. */
    fun set(setting: AdGuardBooleanSetting, value: Boolean) = page.set(setting, value)

    /** Sets a number or an answer; `false`, doing nothing, while another change runs: the dialog stays open. */
    fun <V : Any> setValue(setting: AdGuardValueSetting<V>, value: V): Boolean = page.setValue(setting, value)

    /** After the page showed [AdGuardSettingsPageUiState.notice]. */
    fun consumeNotice() = page.consumeNotice()

    companion object {
        /** A factory for the page showing [rows]; give each page its own `viewModel(key = …)`. */
        fun factory(rows: List<AdGuardBooleanSetting>): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "AdGuardSettingsPageViewModel needs the Application"
                }
                AdGuardSettingsPageViewModel(
                    rows = rows,
                    accounts = AccountRepositories.getInstance(application),
                    calls = productionSettingsCalls(),
                    writes = ApiClient.adGuardServerWrites,
                )
            }
        }
    }
}

/** The real AdGuard calls behind every settings page, through the account's own client. */
/**
 * What a server refuses, before a change could put this phone behind it.
 *
 * @param website the account is signed in with e-mail and password, so the blocked categories can be read too.
 */
internal suspend fun productionGate(account: AccountId, serverId: String, website: Boolean): ApiResult<AdGuardServerGate?> =
    ApiClient.adGuardApiFor(account).serverGate(serverId, if (website) ApiClient.adGuardWebApiFor(account) else null)

internal fun productionSettingsCalls(): AdGuardServerSettingsCalls = object : AdGuardServerSettingsCalls {
    override suspend fun read(account: AccountId, serverId: String) =
        ApiClient.adGuardApiFor(account).serverSettings(serverId)

    override suspend fun write(account: AccountId, serverId: String, setting: AdGuardBooleanSetting, value: Boolean) =
        ApiClient.adGuardApiFor(account).setServerSetting(serverId, setting, value)

    override suspend fun <V : Any> writeValue(account: AccountId, serverId: String, setting: AdGuardValueSetting<V>, value: V) =
        ApiClient.adGuardApiFor(account).setServerValue(serverId, setting, value)

    override suspend fun <E> editList(
        account: AccountId,
        serverId: String,
        list: AdGuardListSetting<E>,
        edit: (List<E>) -> List<E>?,
    ): AdGuardListEdit<E> =
        ApiClient.adGuardApiFor(account).editServerList(ApiClient.adGuardServerWrites, account, serverId, list, edit)
}
