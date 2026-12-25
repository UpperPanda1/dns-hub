package org.rafee_m.dnshub.viewmodel.adguard

import org.rafee_m.dnshub.data.adguard.account.AdGuardServer
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.data.adguard.account.allServers
import org.rafee_m.dnshub.data.adguard.account.createServer
import org.rafee_m.dnshub.data.adguard.account.deleteServer
import org.rafee_m.dnshub.data.adguard.account.renameServer
import org.rafee_m.dnshub.data.adguard.account.serverUsage
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceChange
import org.rafee_m.dnshub.data.adguard.device.changeDevice
import org.rafee_m.dnshub.data.adguard.device.devicesOf
import org.rafee_m.dnshub.data.adguard.home.countsByServer
import org.rafee_m.dnshub.data.adguard.home.deviceCounts
import org.rafee_m.dnshub.data.adguard.settings.gate
import org.rafee_m.dnshub.data.adguard.settings.serverSettings
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.adguard.AdGuardCounts
import org.rafee_m.dnshub.domain.adguard.AdGuardNameError
import org.rafee_m.dnshub.domain.adguard.AdGuardServerDeletion
import org.rafee_m.dnshub.domain.adguard.AdGuardServerGate
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan

// What the Servers page knows, asks and changes (AdGuardServersViewModel); plan 2026-12-25-adguard-servers, Task 3.

/** The AdGuard calls of the Servers page, for one stored account. */
interface AdGuardServersCalls {
    suspend fun servers(account: AccountId): ApiResult<List<AdGuardServer>>

    /** The devices of all servers. */
    suspend fun devices(account: AccountId): ApiResult<List<AdGuardDevice>>

    /** Requests by device id. */
    suspend fun counts(account: AccountId, span: AdGuardStatsSpan): ApiResult<Map<String, AdGuardCounts>>

    /** How many servers the plan allows; `null` when AdGuard didn't say. */
    suspend fun usage(account: AccountId): ApiResult<AdGuardUsage?>

    /** What a server refuses at its door; `null` when AdGuard left out a part of it. */
    suspend fun gate(account: AccountId, serverId: String): ApiResult<AdGuardServerGate?>
    suspend fun create(account: AccountId, name: String): ApiResult<AdGuardServer>
    suspend fun rename(account: AccountId, serverId: String, name: String): ApiResult<Unit>

    suspend fun move(account: AccountId, deviceId: String, serverId: String): ApiResult<Unit>

    /** Only once its devices were moved away. */
    suspend fun delete(account: AccountId, serverId: String): ApiResult<Unit>
}

/** What is open over the page. */
sealed interface AdGuardServersDialog {
    /** The plan has no room for another server. */
    data object LimitReached : AdGuardServersDialog

    /** @param server the one being renamed; `null` for a new one. */
    data class Name(
        val server: AdGuardServer?,
        val text: String,
        val error: AdGuardNameError? = null,
        val submitting: Boolean = false,
        val failure: AdGuardSettingWriteError? = null,
    ) : AdGuardServersDialog

    /**
     * @param reading the devices, or what the target server refuses, are being read: nothing can be confirmed yet.
     * @param deletion what happens to the devices; `null` until it was read.
     * @param targets where the devices can go: every other server.
     * @param mayCutOff this phone moves to a server that may refuse it, or refuse DNS Hub.
     */
    data class Delete(
        val server: AdGuardServer,
        val reading: Boolean = true,
        val deletion: AdGuardServerDeletion? = null,
        val targets: List<AdGuardServer> = emptyList(),
        val moveTo: AdGuardServer? = null,
        val mayCutOff: Boolean = false,
        val submitting: Boolean = false,
        val failure: AdGuardServerDeleteFailure? = null,
        val alreadyMoved: List<AdGuardAlreadyMoved> = emptyList(),
    ) : AdGuardServersDialog {
        val canConfirm: Boolean get() = deletion != null && moveTo != null && !reading && !submitting
        val readFailed: Boolean get() = deletion == null && !reading

        /** Not while the devices are read again after a failure: some may have been moved, and the list on screen is old. */
        val canChoose: Boolean get() = !submitting && !(reading && failure != null)
    }
}

/** Why a server wasn't deleted. Whatever it was, the question is read again. */
sealed interface AdGuardServerDeleteFailure {
    /** A device couldn't be moved, or the devices couldn't be read. */
    data class NotMoved(val error: AdGuardSettingWriteError) : AdGuardServerDeleteFailure
    data class NotDeleted(val error: AdGuardSettingWriteError) : AdGuardServerDeleteFailure

    /** A device connected by a link after the question was read: it has to be named first. */
    data object Changed : AdGuardServerDeleteFailure
}

/**
 * Devices that were moved although their server wasn't deleted in the end: they follow another server's settings now.
 *
 * @param withPhone this phone is one of them.
 * @param mayCutOff the question had warned that [server] may refuse this phone or DNS Hub.
 */
data class AdGuardAlreadyMoved(val names: List<String>, val server: String, val withPhone: Boolean, val mayCutOff: Boolean)

/** A one-off message, cleared by [AdGuardServersViewModel.consumeNotice]. */
sealed interface AdGuardServersNotice {
    data class Created(val server: AdGuardServer) : AdGuardServersNotice
    data object Saved : AdGuardServersNotice

    /** @param nowConfigured the server the app configures from now on, when the deleted one was the chosen one. */
    data class Deleted(val name: String, val nowConfigured: String?) : AdGuardServersNotice

    /** The chosen server was deleted elsewhere; the app configures the default one now. */
    data class ChosenGone(val nowConfigured: String) : AdGuardServersNotice

    /** Sent, but AdGuard couldn't be asked whether it happened. */
    data object Unsure : AdGuardServersNotice
}

/**
 * One server on the page.
 *
 * @param counts `null` while they aren't known; a server without requests has zeros.
 * @param chosen the one Settings, Stats and Logs are about.
 */
data class AdGuardServerRow(val server: AdGuardServer, val counts: AdGuardCounts?, val chosen: Boolean, val canDelete: Boolean)

/**
 * @param account the active AdGuard account, signed in; `null` hides everything.
 * @param devices of all servers; `null` until they were read.
 * @param counts requests by device id in [span].
 * @param outdated [counts] are still those of the period chosen before.
 * @param usage how many servers the plan allows.
 * @param refreshing the user pulled down. Reading again on its own shows nothing.
 */
data class AdGuardServersUiState(
    val account: Account? = null,
    val servers: List<AdGuardServer> = emptyList(),
    val devices: List<AdGuardDevice>? = null,
    val span: AdGuardStatsSpan = AdGuardStatsSpan.Hours24,
    val counts: Map<String, AdGuardCounts>? = null,
    val outdated: Boolean = false,
    val usage: AdGuardUsage? = null,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: AdGuardLoadError? = null,
    val dialog: AdGuardServersDialog? = null,
    val notice: AdGuardServersNotice? = null,
) {
    val rows: List<AdGuardServerRow>
        get() {
            val byServer = devices?.let { devices -> counts?.let { countsByServer(devices, it) } }
            return servers.map { server ->
                AdGuardServerRow(
                    server = server,
                    counts = byServer?.let { it[server.id] ?: AdGuardCounts(0, 0) },
                    chosen = server.id == account?.profileId,
                    canDelete = canDelete(server),
                )
            }
        }

    /** The default server takes the others' devices and can't be deleted. If the list doesn't say which one it is, none can be. */
    fun canDelete(server: AdGuardServer): Boolean = !server.isDefault && servers.any { it.isDefault }

    /** Counted from the list: AdGuard's own counter may be from before the last change. */
    val limitReached: Boolean get() = usage?.let { servers.size >= it.limit } == true
}

internal fun productionServersCalls(): AdGuardServersCalls = object : AdGuardServersCalls {
    override suspend fun servers(account: AccountId) = ApiClient.adGuardApiFor(account).allServers()
    override suspend fun devices(account: AccountId) = ApiClient.adGuardApiFor(account).devicesOf(emptyList())
    override suspend fun counts(account: AccountId, span: AdGuardStatsSpan) = ApiClient.adGuardApiFor(account).deviceCounts(span)
    override suspend fun usage(account: AccountId) = ApiClient.adGuardApiFor(account).serverUsage()

    override suspend fun gate(account: AccountId, serverId: String): ApiResult<AdGuardServerGate?> =
        when (val result = ApiClient.adGuardApiFor(account).serverSettings(serverId)) {
            is ApiResult.Success -> ApiResult.Success(result.value.gate(), result.status)
            is ApiResult.ServerFailure -> result
            is ApiResult.NetworkFailure -> result
            is ApiResult.SerializationFailure -> result
        }

    override suspend fun create(account: AccountId, name: String) = ApiClient.adGuardApiFor(account).createServer(name)
    override suspend fun rename(account: AccountId, serverId: String, name: String) =
        ApiClient.adGuardApiFor(account).renameServer(serverId, name)

    override suspend fun move(account: AccountId, deviceId: String, serverId: String) =
        ApiClient.adGuardApiFor(account).changeDevice(deviceId, AdGuardDeviceChange.Server(serverId))

    override suspend fun delete(account: AccountId, serverId: String) = ApiClient.adGuardApiFor(account).deleteServer(serverId)
}
