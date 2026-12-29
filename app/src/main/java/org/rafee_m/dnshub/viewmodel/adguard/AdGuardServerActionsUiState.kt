package org.rafee_m.dnshub.viewmodel.adguard

import com.google.gson.JsonObject
import java.time.Instant
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.devicesOf
import org.rafee_m.dnshub.data.adguard.settings.AdGuardKnownIds
import org.rafee_m.dnshub.data.adguard.settings.AdGuardLeftOut
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingsChange
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingsFile
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingsFileProblem
import org.rafee_m.dnshub.data.adguard.settings.blocklistCatalog
import org.rafee_m.dnshub.data.adguard.settings.putServerSettingsFile
import org.rafee_m.dnshub.data.adguard.settings.removeAllDevices
import org.rafee_m.dnshub.data.adguard.settings.resetServerSettings
import org.rafee_m.dnshub.data.adguard.settings.serverSettingsFile
import org.rafee_m.dnshub.data.adguard.settings.settingsWithCategories
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.adguard.AdGuardImportRisk
import org.rafee_m.dnshub.domain.adguard.AdGuardProblem
import org.rafee_m.dnshub.domain.adguard.adGuardProblem

// What the Server actions page asks, shows and calls (AdGuardServerActionsViewModel); plan 2026-12-29-adguard-server-actions, Task 3.

/** The AdGuard calls of the page, for one stored account that is signed in with e-mail and password. */
interface AdGuardServerActionsCalls {
    /** All settings of the server, as they are now. */
    suspend fun file(account: AccountId, serverId: String): ApiResult<AdGuardSettingsFile>
    suspend fun import(account: AccountId, serverId: String, file: AdGuardSettingsFile): ApiResult<Unit>
    suspend fun reset(account: AccountId, serverId: String): ApiResult<Unit>

    suspend fun devices(account: AccountId, serverId: String): ApiResult<List<AdGuardDevice>>

    /** Every device of the server, and none of another. */
    suspend fun removeDevices(account: AccountId, serverId: String): ApiResult<Unit>

    /** What AdGuard knows for this account; only asked when a file names something the server doesn't have. */
    suspend fun known(account: AccountId, serverId: String): ApiResult<AdGuardKnownIds>
}

internal fun productionServerActionsCalls() = object : AdGuardServerActionsCalls {
    private fun web(account: AccountId) = ApiClient.adGuardWebApiFor(account)
    override suspend fun file(account: AccountId, serverId: String) = web(account).settingsFile(serverId)
    override suspend fun import(account: AccountId, serverId: String, file: AdGuardSettingsFile) = web(account).putServerSettingsFile(serverId, file.json)
    override suspend fun reset(account: AccountId, serverId: String) = web(account).resetServerSettings(serverId)
    override suspend fun devices(account: AccountId, serverId: String) = ApiClient.adGuardApiFor(account).devicesOf(serverId)
    override suspend fun removeDevices(account: AccountId, serverId: String) = web(account).removeAllDevices(serverId)
    override suspend fun known(account: AccountId, serverId: String) = ApiClient.adGuardApiFor(account).knownIds(serverId, web(account))
}

/** The server's settings now; a file the app can't read is a broken answer. */
internal suspend fun AdGuardWebApi.settingsFile(serverId: String): ApiResult<AdGuardSettingsFile> = when (val result = serverSettingsFile(serverId)) {
    is ApiResult.Success -> AdGuardSettingsFile.of(result.value)?.let { ApiResult.Success(it, result.status) }
        ?: ApiResult.SerializationFailure(IllegalStateException("a settings file the app can't read"))
    is ApiResult.ServerFailure -> result
    is ApiResult.NetworkFailure -> result
    is ApiResult.SerializationFailure -> result
}

/** Blocklists from the catalog, which has the account's own ones too; services and categories from the server's settings, which name them all. */
internal suspend fun AdGuardApi.knownIds(serverId: String, web: AdGuardWebApi): ApiResult<AdGuardKnownIds> = coroutineScope {
    val catalog = async { blocklistCatalog() }
    val settings = settingsWithCategories(serverId, web)
    val lists = catalog.await()
    if (settings !is ApiResult.Success) return@coroutineScope settings.asFailure()
    if (lists !is ApiResult.Success) return@coroutineScope lists.asFailure()
    val services = settings.value.parental?.blockedServices
    val categories = settings.value.parental?.blockedCategories
    if (services == null || categories == null) {
        ApiResult.SerializationFailure(IllegalStateException("services or categories missing"))
    } else {
        ApiResult.Success(AdGuardKnownIds(lists.value.map { it.id }.toSet(), services.map { it.id }.toSet(), categories.map { it.id }.toSet()), settings.status)
    }
}

private fun ApiResult<*>.asFailure(): ApiResult<Nothing> = when (this) {
    is ApiResult.Success -> error("not a failure")
    is ApiResult.ServerFailure -> this
    is ApiResult.NetworkFailure -> this
    is ApiResult.SerializationFailure -> this
}

enum class AdGuardServerAction { Export, Import, Reset, Undo, RemoveDevices }

/** Why an action didn't happen; each has its own sentence. [BadFile]: AdGuard didn't accept something in it. */
enum class AdGuardServerActionError {
    Offline, NotAllowed, Gone, TooManyRequests, RuleLimit, CommentLimit, AccessLimit, PlanRequired, BadFile, ChangedElsewhere, Unknown
}

/** The question before a change. The files in it are what was read and what will be sent; they don't print themselves. */
sealed interface AdGuardServerActionsDialog {
    val error: AdGuardServerActionError?

    /** Automatic connection goes off: a device that hasn't connected with its link yet will be answered without filters. */
    val linksStop: Boolean

    /**
     * @param created when the file was written; `null` when it doesn't say.
     * @param stops an Access entry in the file that would freeze the server: then it can't be imported.
     */
    data class Import(
        val created: Instant?,
        val changes: List<AdGuardSettingsChange>,
        val leftOut: Map<AdGuardLeftOut, Int>,
        val stops: String? = null,
        override val error: AdGuardServerActionError? = null,
        internal val given: JsonObject,
        internal val now: AdGuardSettingsFile,
        internal val target: AdGuardSettingsFile,
    ) : AdGuardServerActionsDialog {
        val canConfirm: Boolean get() = changes.isNotEmpty() && stops == null
        override val linksStop: Boolean get() = AdGuardSettingsChange.Switched(AdGuardSettingRegistry.autoConnectDevices, on = false) in changes
        override fun toString(): String = "Import(${changes.size} changes, $leftOut, $error)"
    }

    data class Reset(
        val losses: List<AdGuardSettingsChange.Entries>,
        override val linksStop: Boolean,
        override val error: AdGuardServerActionError? = null,
        internal val now: AdGuardSettingsFile,
    ) : AdGuardServerActionsDialog

    /**
     * @param phone the device this phone uses, when it is one of them and doesn't come back by itself.
     * @param comeBack some were added by a link while automatic connection is on: they are back with their next request.
     */
    data class RemoveDevices(
        val names: List<String>,
        val phone: String?,
        val comeBack: Boolean,
        override val error: AdGuardServerActionError? = null,
        internal val ids: Set<String>,
    ) : AdGuardServerActionsDialog {
        override val linksStop: Boolean get() = false
        override fun toString(): String = "RemoveDevices(${names.size}, phone=${phone != null}, $comeBack, $error)"
    }

    fun failed(error: AdGuardServerActionError): AdGuardServerActionsDialog = when (this) {
        is RemoveDevices -> copy(error = error)
        is Import -> copy(error = error)
        is Reset -> copy(error = error)
    }
}

/** A one-off message, cleared by `consumeMessage`. */
sealed interface AdGuardServerActionsMessage {
    data class Done(val action: AdGuardServerAction) : AdGuardServerActionsMessage
    data class Failed(val action: AdGuardServerAction, val error: AdGuardServerActionError) : AdGuardServerActionsMessage

    /** AdGuard may have made the change, or not. */
    data object Unsure : AdGuardServerActionsMessage
    data class CantUse(val problem: AdGuardSettingsFileProblem) : AdGuardServerActionsMessage

    /** The settings were read, but couldn't be written into the file. */
    data object NotSaved : AdGuardServerActionsMessage

    /** This phone has no app to choose files with. */
    data object NoFileApp : AdGuardServerActionsMessage

    /** There is nothing to remove. */
    data object NoDevices : AdGuardServerActionsMessage

    /** The devices may be gone, or not. */
    data object UnsureRemoved : AdGuardServerActionsMessage
}

/**
 * @param account the AdGuard account shown, signed in; its `profileName` is the server.
 * @param busy what is running; the rows wait. With a question open it is the answer to that question.
 * @param asking the second question, before a change that could lock this phone or the app out.
 * @param canUndo the import or reset that can still be taken back. Longer than the message about it: whoever reset a server by mistake may take a while to notice.
 */
data class AdGuardServerActionsUiState(
    val account: Account? = null,
    val busy: AdGuardServerAction? = null,
    val dialog: AdGuardServerActionsDialog? = null,
    val asking: AdGuardImportRisk? = null,
    val message: AdGuardServerActionsMessage? = null,
    val canUndo: AdGuardServerAction? = null,
) {
    val canStart: Boolean get() = busy == null && account?.profileId != null && account.hasAdGuardWebApi
}

/** @param before [target] the settings before and as they were sent: of a limit AdGuard only says that it was reached. */
internal fun ApiResult<*>.actionError(before: AdGuardSettingsFile? = null, target: AdGuardSettingsFile? = null): AdGuardServerActionError =
    when (val problem = adGuardProblem()) {
        AdGuardProblem.Offline -> AdGuardServerActionError.Offline
        AdGuardProblem.Expired, AdGuardProblem.Forbidden -> AdGuardServerActionError.NotAllowed
        AdGuardProblem.NotFound -> AdGuardServerActionError.Gone
        AdGuardProblem.TooManyRequests -> AdGuardServerActionError.TooManyRequests
        AdGuardProblem.PlanRequired -> AdGuardServerActionError.PlanRequired
        is AdGuardProblem.LimitReached -> when {
            problem.field == null -> AdGuardServerActionError.TooManyRequests
            problem.field.startsWith("access_settings") -> AdGuardServerActionError.AccessLimit
            userRulesLimitError(before.rules(), target.rules()) == AdGuardSettingWriteError.CommentLimitReached -> AdGuardServerActionError.CommentLimit
            else -> AdGuardServerActionError.RuleLimit
        }
        is AdGuardProblem.Invalid -> AdGuardServerActionError.BadFile
        // AdGuard gives no reason when it doesn't like a file; 413 is one that is too big.
        AdGuardProblem.Unknown, null ->
            if (target != null && (this as? ApiResult.ServerFailure)?.status in setOf(400, 413)) AdGuardServerActionError.BadFile else AdGuardServerActionError.Unknown
    }

private fun AdGuardSettingsFile?.rules(): List<String> = this?.settings?.userRules?.rules.orEmpty()
