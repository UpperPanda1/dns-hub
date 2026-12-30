package org.rafee_m.dnshub.viewmodel.adguard

import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountChange
import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountSettings
import org.rafee_m.dnshub.data.adguard.account.AdGuardTimezone
import org.rafee_m.dnshub.data.adguard.account.accountSettings
import org.rafee_m.dnshub.data.adguard.account.changeAccount
import org.rafee_m.dnshub.data.adguard.account.timezones
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.devicesOf
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerSettingsSnapshot
import org.rafee_m.dnshub.data.adguard.settings.settingsWithCategories
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.adguard.AdGuardRetention

// What the account's settings page knows, asks and changes (AdGuardAccountSettingsViewModel); plan 2026-12-30-adguard-account-settings, Task 3.

/** The AdGuard calls behind it, for one account signed in with e-mail and password. */
interface AdGuardAccountSettingsCalls {
    suspend fun read(account: AccountId): ApiResult<AdGuardAccountSettings>
    suspend fun change(account: AccountId, change: AdGuardAccountChange): ApiResult<Unit>
    suspend fun timezones(account: AccountId): ApiResult<List<AdGuardTimezone>>

    /** All devices, to find out which server this phone is behind. */
    suspend fun devices(account: AccountId): ApiResult<List<AdGuardDevice>>

    /** What that server refuses and when it pauses, blocked categories included. */
    suspend fun server(account: AccountId, serverId: String): ApiResult<AdGuardServerSettingsSnapshot>
}

/** Asked before a change is sent. */
sealed interface AdGuardAccountQuestion {
    val change: AdGuardAccountChange

    /** It deletes requests or numbers, and nothing brings them back. */
    data class Deletes(override val change: AdGuardAccountChange) : AdGuardAccountQuestion

    /**
     * Another time zone moves the pauses of Parental control. One that ends by it can wake what blocks AdGuard's own address on this phone's server.
     *
     * @param server its name; `null` when it isn't known.
     * @param byCategory it is the blocked category "Software" that may do so.
     */
    data class Lockout(override val change: AdGuardAccountChange.Timezone, val server: String?, val byCategory: Boolean) : AdGuardAccountQuestion
}

/** The time zones to choose from; read when their page opens for the first time. */
data class AdGuardTimezones(val list: List<AdGuardTimezone>? = null, val loading: Boolean = false, val error: AdGuardLoadError? = null)

/**
 * @param account the active AdGuard account; `null` when there is none.
 * @param settings AdGuard's last answer; `null` until there is one, and again when nobody knows what became of a change.
 * @param saving the change under way: its switch or row shows it already, everything else waits.
 * @param question what the user is asked before [AdGuardAccountQuestion.change] is sent.
 */
data class AdGuardAccountSettingsUiState(
    val account: Account? = null,
    val settings: AdGuardAccountSettings? = null,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: AdGuardLoadError? = null,
    val saving: AdGuardAccountChange? = null,
    val question: AdGuardAccountQuestion? = null,
    val notice: AdGuardSettingsNotice? = null,
    val zones: AdGuardTimezones = AdGuardTimezones(),
) {
    /** The website's own calls, which refuse an API key. */
    val available: Boolean get() = account?.hasAdGuardWebApi == true

    // What the rows show; `null` when AdGuard didn't say. A retention isn't shown before AdGuard has it: until then nothing is deleted.
    val logging: Boolean? get() = (saving as? AdGuardAccountChange.Logging)?.on ?: settings?.keeping?.logging
    val reports: Boolean? get() = (saving as? AdGuardAccountChange.Reports)?.on ?: settings?.reports
    val timezone: AdGuardTimezone? get() = (saving as? AdGuardAccountChange.Timezone)?.value ?: settings?.timezone
    val logRetention: AdGuardRetention? get() = settings?.keeping?.log
    val statisticsRetention: AdGuardRetention? get() = settings?.keeping?.statistics
}

internal fun productionAccountSettingsCalls(): AdGuardAccountSettingsCalls = object : AdGuardAccountSettingsCalls {
    override suspend fun read(account: AccountId) = ApiClient.adGuardWebApiFor(account).accountSettings()
    override suspend fun change(account: AccountId, change: AdGuardAccountChange) = ApiClient.adGuardWebApiFor(account).changeAccount(change)
    override suspend fun timezones(account: AccountId) = ApiClient.adGuardWebApiFor(account).timezones()
    override suspend fun devices(account: AccountId) = ApiClient.adGuardApiFor(account).devicesOf(emptyList())
    override suspend fun server(account: AccountId, serverId: String) =
        ApiClient.adGuardApiFor(account).settingsWithCategories(serverId, ApiClient.adGuardWebApiFor(account))
}
