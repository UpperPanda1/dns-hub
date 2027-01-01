package org.rafee_m.dnshub.viewmodel.adguard

import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountOverview
import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountSettings
import org.rafee_m.dnshub.data.adguard.account.AdGuardServer
import org.rafee_m.dnshub.data.adguard.account.accountOverview
import org.rafee_m.dnshub.data.adguard.account.accountSettings
import org.rafee_m.dnshub.data.adguard.account.allServers
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.devicesOf
import org.rafee_m.dnshub.data.adguard.device.setDeviceProtection
import org.rafee_m.dnshub.data.adguard.home.countsByServer
import org.rafee_m.dnshub.data.adguard.home.deviceCounts
import org.rafee_m.dnshub.data.adguard.home.homeTotals
import org.rafee_m.dnshub.data.adguard.home.isAccountProtected
import org.rafee_m.dnshub.data.adguard.home.isDeviceProtected
import org.rafee_m.dnshub.data.adguard.home.isServerProtected
import org.rafee_m.dnshub.data.adguard.home.setAccountProtected
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.data.adguard.settings.setServerSetting
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.adguard.AdGuardCounting
import org.rafee_m.dnshub.domain.adguard.AdGuardCounts
import org.rafee_m.dnshub.domain.adguard.AdGuardHomeTotals
import org.rafee_m.dnshub.domain.adguard.AdGuardKeeping
import org.rafee_m.dnshub.domain.adguard.AdGuardMonth
import org.rafee_m.dnshub.domain.adguard.AdGuardPhoneStatus
import org.rafee_m.dnshub.domain.adguard.AdGuardProtectionChange
import org.rafee_m.dnshub.domain.adguard.AdGuardProtectionTarget
import org.rafee_m.dnshub.domain.adguard.AdGuardServerGate
import org.rafee_m.dnshub.domain.adguard.AdGuardRequestLimit
import org.rafee_m.dnshub.domain.adguard.AdGuardServerProtection
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan
import org.rafee_m.dnshub.domain.adguard.adGuardPhoneDeviceUse
import org.rafee_m.dnshub.domain.adguard.adGuardPhoneStatus
import org.rafee_m.dnshub.domain.adguard.adGuardServerProtection
import org.rafee_m.dnshub.domain.adguard.spans

// What Home knows, asks and changes about an AdGuard account (AdGuardHomeViewModel); plans 2026-12-24-adguard-home, Task 3, and
// 2026-12-24-adguard-home-switches, Task 2.

/** The AdGuard calls of Home, for one stored account. All of them only read, except [setProtection]. */
interface AdGuardHomeCalls {
    /** The website's totals with the period before; password sign-ins only. */
    suspend fun website(account: AccountId, span: AdGuardStatsSpan): ApiResult<AdGuardHomeTotals>
    suspend fun official(account: AccountId, span: AdGuardStatsSpan): ApiResult<AdGuardHomeTotals>

    /** Its switch for the whole account, and what it keeps; password sign-ins only. */
    suspend fun accountSettings(account: AccountId): ApiResult<AdGuardAccountSettings>
    suspend fun overview(account: AccountId): ApiResult<AdGuardAccountOverview>
    suspend fun servers(account: AccountId): ApiResult<List<AdGuardServer>>

    /** The devices of all servers. */
    suspend fun devices(account: AccountId): ApiResult<List<AdGuardDevice>>

    /** Requests by device id. */
    suspend fun counts(account: AccountId, span: AdGuardStatsSpan): ApiResult<Map<String, AdGuardCounts>>

    /** The account's switch only for password sign-ins. */
    suspend fun setProtection(account: AccountId, change: AdGuardProtectionChange): ApiResult<Unit>

    /** What a server refuses, before this phone's protection goes on; `null` when AdGuard left out a part of it. */
    /** @param website whether the blocked categories can be read too: signed in with e-mail and password. */
    suspend fun gate(account: AccountId, serverId: String, website: Boolean): ApiResult<AdGuardServerGate?>

    /** One switch alone, read again after it was changed. */
    suspend fun isProtected(account: AccountId, target: AdGuardProtectionTarget): ApiResult<Boolean?>
}

/**
 * Asked before [change] switches protection on for this phone, when a user rule of its server then blocks the address the app needs.
 *
 * @param certain `false` when it only may: the rules or this phone's server couldn't be read, or another switch is off and goes on
 *   holding the rules back.
 * @param byCategory it is the blocked category "Software" and nothing else.
 */
data class AdGuardProtectionQuestion(val change: AdGuardProtectionChange, val certain: Boolean, val byCategory: Boolean = false)

/** Whose user rules would count for this phone again if a switch went on. */
sealed interface AdGuardPhoneBehind {
    /** The switch isn't about this phone. */
    data object NoServer : AdGuardPhoneBehind
    data class Server(val id: String) : AdGuardPhoneBehind

    /** This phone uses the account, but which server it is on couldn't be read. */
    data object Unknown : AdGuardPhoneBehind
}

private fun adGuardPhoneDevice(phone: AdGuardPhoneSetting?, devices: List<AdGuardDevice>?): AdGuardDevice? =
    phone?.takeIf { it.providerIsAdGuardAccount }?.savedHost?.let { host ->
        devices?.firstOrNull { it.privateDnsHost?.ascii.equals(host, ignoreCase = true) }
    }

/** The server this phone is behind. [devices] are the account's, `null` when they couldn't be read. */
internal fun adGuardPhoneBehind(phone: AdGuardPhoneSetting?, devices: List<AdGuardDevice>?): AdGuardPhoneBehind = when {
    phone?.providerIsAdGuardAccount != true -> AdGuardPhoneBehind.NoServer
    devices == null -> AdGuardPhoneBehind.Unknown
    else -> when (val device = adGuardPhoneDevice(phone, devices)) {
        null -> AdGuardPhoneBehind.NoServer
        // The device itself says which server it is on: the list of servers may be missing.
        else -> device.serverId?.let(AdGuardPhoneBehind::Server) ?: AdGuardPhoneBehind.Unknown
    }
}

/** What became of a change of protection, or of the server being configured, for one message. */
sealed interface AdGuardProtectionNotice {
    /** The server being configured was deleted elsewhere; the app configures the default one now (`checkChosenServer`). */
    data class ChosenGone(val nowConfigured: String) : AdGuardProtectionNotice

    /**
     * @param name of the server or device; `null` for the account.
     * @param noEffect the account's switch is off, so this one changes nothing for now.
     */
    data class Changed(val change: AdGuardProtectionChange, val name: String?, val canUndo: Boolean, val noEffect: Boolean) :
        AdGuardProtectionNotice

    /** @param offerWebsite AdGuard didn't take the private call for the account's switch: its website still can (AG-23). */
    data class Failed(val error: AdGuardSettingWriteError, val offerWebsite: Boolean) : AdGuardProtectionNotice

    /** Sent, but AdGuard couldn't be asked whether it happened. */
    data object Unsure : AdGuardProtectionNotice
}

/**
 * One server on Home.
 *
 * @param counts `null` while they aren't known; a server without requests has zeros.
 * @param protection what may be said about it, from AdGuard's last answer; `null` when its switch isn't known.
 * @param switchOn where its own switch stands, a change under way included; `null` = no switch.
 */
data class AdGuardHomeServer(
    val server: AdGuardServer,
    val counts: AdGuardCounts?,
    val protection: AdGuardServerProtection?,
    val switchOn: Boolean?,
)

/**
 * @param account the active AdGuard account, signed in; `null` hides the whole part.
 * @param totals the whole account's numbers.
 * @param outdated [totals] and [counts] are still those of the period chosen before.
 * @param devices of all servers; `null` until they were read: then nothing is said about this phone.
 * @param counts requests by device id.
 * @param accountOn AdGuard's switch for the account; `null` when it isn't known, as always with an API key.
 * @param month how far its requests of this month are used up; `null` when it isn't known.
 * @param keeping what AdGuard keeps of this account; `null` when it isn't known, as always with an API key.
 * @param phone the phone's Private DNS setting.
 * @param loading nothing is there yet.
 * @param saving the change of protection under way. Only the switches show it already: what is said comes from [accountOn], [servers] and
 *   [devices], which change when AdGuard has answered. So a change that failed needs no undoing.
 * @param askingAccountOff the question before the whole account is switched off.
 * @param askingLockout the question before protection goes on and cuts the app off.
 * @param refreshing the user pulled down. Reading again on its own shows nothing: Home would twitch at every visit.
 */
data class AdGuardHomeUiState(
    val account: Account? = null,
    val span: AdGuardStatsSpan = AdGuardStatsSpan.Hours24,
    val totals: AdGuardHomeTotals? = null,
    val outdated: Boolean = false,
    val overview: AdGuardAccountOverview? = null,
    val servers: List<AdGuardServer>? = null,
    val devices: List<AdGuardDevice>? = null,
    val counts: Map<String, AdGuardCounts>? = null,
    val accountOn: Boolean? = null,
    val month: AdGuardMonth? = null,
    val keeping: AdGuardKeeping? = null,
    val phone: AdGuardPhoneSetting? = null,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: AdGuardLoadError? = null,
    val saving: AdGuardProtectionChange? = null,
    val askingAccountOff: Boolean = false,
    val askingLockout: AdGuardProtectionQuestion? = null,
    val notice: AdGuardProtectionNotice? = null,
) {
    /** Why the numbers aren't what they look like. */
    val counting: AdGuardCounting? get() = keeping?.counting

    /** The periods worth offering. */
    val spans: List<AdGuardStatsSpan> get() = keeping?.statistics.spans

    /** The device this phone is set to, if the account has it. */
    val phoneDevice: AdGuardDevice?
        get() = adGuardPhoneDevice(phone, devices)

    /** Whose user rules would count for this phone again if [target] went on. */
    fun phoneBehind(target: AdGuardProtectionTarget): AdGuardPhoneBehind {
        val own = adGuardPhoneBehind(phone, devices)
        if (own == AdGuardPhoneBehind.NoServer) return own
        return when (target) {
            AdGuardProtectionTarget.Account -> own
            is AdGuardProtectionTarget.Server ->
                if (own == AdGuardPhoneBehind.Unknown || own == AdGuardPhoneBehind.Server(target.id)) AdGuardPhoneBehind.Server(target.id) else AdGuardPhoneBehind.NoServer
            is AdGuardProtectionTarget.Device -> if (devices == null || target.id == phoneDevice?.id) own else AdGuardPhoneBehind.NoServer
        }
    }

    /** Another switch than [target] is known to be off, so with [target] on this phone's rules still sleep. */
    fun heldBackBeside(target: AdGuardProtectionTarget): Boolean =
        (target != AdGuardProtectionTarget.Account && accountOn == false) ||
            (target !is AdGuardProtectionTarget.Server && phoneServer?.protectionEnabled == false) ||
            (target !is AdGuardProtectionTarget.Device && phoneDevice?.protectionEnabled == false)

    val phoneServer: AdGuardServer? get() = phoneDevice?.serverId?.let { id -> servers?.firstOrNull { it.id == id } }

    /**
     * What can be said about this phone; `null` while that isn't known.
     *
     * @param privateDnsOn Android uses the phone's setting right now; `null` in dashboard-only mode, where the app doesn't manage it: then
     *   only what concerns every device is said.
     * @param vpnOn a VPN is on, so what reaches AdGuard isn't known.
     */
    fun phoneStatus(privateDnsOn: Boolean?, vpnOn: Boolean = false): AdGuardPhoneStatus? {
        if (privateDnsOn == null) {
            return when {
                month?.limit == AdGuardRequestLimit.UsedUp -> AdGuardPhoneStatus.RequestsUsedUp
                accountOn == false -> AdGuardPhoneStatus.AccountOff
                else -> null
            }
        }
        val setting = phone ?: return null
        val known = devices ?: return null
        val use = adGuardPhoneDeviceUse(
            deviceHost = null,
            providerIsAdGuardAccount = setting.providerIsAdGuardAccount,
            phoneHost = setting.savedHost,
            accountDeviceHosts = known.mapNotNull { it.privateDnsHost?.ascii },
        )
        return adGuardPhoneStatus(
            use, privateDnsOn, accountOn, phoneServer?.protectionEnabled, phoneDevice?.protectionEnabled, phoneDevice?.dohPasswordOnly,
            serverFiltersNothing = phoneServer?.filtersNothing,
            requestLimit = month?.limit,
            vpnOn = vpnOn,
        )
    }

    val serverRows: List<AdGuardHomeServer>
        get() {
            val byServer = devices?.let { devices -> counts?.let { countsByServer(devices, it) } }
            return servers.orEmpty().map { server ->
                AdGuardHomeServer(
                    server = server,
                    counts = byServer?.let { it[server.id] ?: AdGuardCounts(0, 0) },
                    protection = adGuardServerProtection(accountOn, server.protectionEnabled, server.filtersNothing, month?.limit),
                    switchOn = switchOf(AdGuardProtectionTarget.Server(server.id)),
                )
            }
        }

    /** Where the account's switch stands, a change under way included; `null` = no switch: it isn't known, as always with an API key. */
    val accountSwitch: Boolean? get() = switchOf(AdGuardProtectionTarget.Account)

    private fun switchOf(target: AdGuardProtectionTarget): Boolean? = saving?.takeIf { it.target == target }?.on ?: protectionOf(target)

    /** What AdGuard last said about a switch. */
    fun protectionOf(target: AdGuardProtectionTarget): Boolean? = when (target) {
        AdGuardProtectionTarget.Account -> accountOn
        is AdGuardProtectionTarget.Server -> servers?.firstOrNull { it.id == target.id }?.protectionEnabled
        is AdGuardProtectionTarget.Device -> devices?.firstOrNull { it.id == target.id }?.protectionEnabled
    }

    fun withProtection(target: AdGuardProtectionTarget, on: Boolean?): AdGuardHomeUiState = when (target) {
        AdGuardProtectionTarget.Account -> copy(accountOn = on)
        is AdGuardProtectionTarget.Server ->
            copy(servers = servers?.map { if (it.id == target.id) it.copy(protectionEnabled = on) else it })
        is AdGuardProtectionTarget.Device ->
            copy(devices = devices?.map { if (it.id == target.id) it.copy(protectionEnabled = on) else it })
    }

    fun nameOf(target: AdGuardProtectionTarget): String? = when (target) {
        AdGuardProtectionTarget.Account -> null
        is AdGuardProtectionTarget.Server -> servers?.firstOrNull { it.id == target.id }?.name
        is AdGuardProtectionTarget.Device -> devices?.firstOrNull { it.id == target.id }?.name
    }

    /** The Stats and Logs tabs exist only once a server is chosen to configure; until then numbers lead nowhere. */
    val hasTabs: Boolean get() = account?.profileId != null
}

internal fun productionHomeCalls(): AdGuardHomeCalls = object : AdGuardHomeCalls {
    override suspend fun website(account: AccountId, span: AdGuardStatsSpan) = ApiClient.adGuardWebApiFor(account).homeTotals(span)
    override suspend fun official(account: AccountId, span: AdGuardStatsSpan) = ApiClient.adGuardApiFor(account).homeTotals(span)
    override suspend fun accountSettings(account: AccountId) = ApiClient.adGuardWebApiFor(account).accountSettings()
    override suspend fun overview(account: AccountId) = ApiClient.adGuardApiFor(account).accountOverview()
    override suspend fun servers(account: AccountId) = ApiClient.adGuardApiFor(account).allServers()
    override suspend fun devices(account: AccountId) = ApiClient.adGuardApiFor(account).devicesOf(emptyList())
    override suspend fun counts(account: AccountId, span: AdGuardStatsSpan) = ApiClient.adGuardApiFor(account).deviceCounts(span)

    override suspend fun gate(account: AccountId, serverId: String, website: Boolean) = productionGate(account, serverId, website)

    override suspend fun setProtection(account: AccountId, change: AdGuardProtectionChange): ApiResult<Unit> =
        when (val target = change.target) {
            AdGuardProtectionTarget.Account -> ApiClient.adGuardWebApiFor(account).setAccountProtected(change.on)
            is AdGuardProtectionTarget.Server ->
                ApiClient.adGuardApiFor(account).setServerSetting(target.id, AdGuardSettingRegistry.serverProtection, change.on)
            is AdGuardProtectionTarget.Device -> ApiClient.adGuardApiFor(account).setDeviceProtection(target.id, change.on)
        }

    override suspend fun isProtected(account: AccountId, target: AdGuardProtectionTarget): ApiResult<Boolean?> = when (target) {
        AdGuardProtectionTarget.Account -> ApiClient.adGuardWebApiFor(account).isAccountProtected()
        is AdGuardProtectionTarget.Server -> ApiClient.adGuardApiFor(account).isServerProtected(target.id)
        is AdGuardProtectionTarget.Device -> ApiClient.adGuardApiFor(account).isDeviceProtected(target.id)
    }
}
