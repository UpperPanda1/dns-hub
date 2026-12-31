package org.rafee_m.dnshub.viewmodel.adguard

import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.yield
import org.rafee_m.dnshub.data.adguard.account.AdGuardRulesUsage
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBooleanSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEdit
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerSettingsSnapshot
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.data.adguard.settings.AdGuardValueSetting
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId

/** AdGuard with one server whose list edits apply the page's change to the fake's own ("fresh") list, as `editServerList` does. */
internal class FakeRulesCalls : AdGuardServerSettingsCalls {
    /** What AdGuard stores for server s1. `null` = the read lacks the list. */
    var rules: List<String>? = listOf("||ads.example^", "! my note", "!rule@@||ok.example^")
    var enabled = true
    var writeFails: ApiResult.ServerFailure? = null
    var rereadFails = false
    val sent = mutableListOf<List<String>>()
    val switchWrites = mutableListOf<Pair<AdGuardBooleanSetting, Boolean>>()

    /** Holds an answer back, to look at the page while a change runs. */
    var gate: CompletableDeferred<Unit>? = null

    fun snapshot() = AdGuardServerSettingsSnapshot(
        userRules = AdGuardServerSettingsSnapshot.UserRules(enabled = enabled, rules = rules),
    )

    override suspend fun read(account: AccountId, serverId: String) = ApiResult.Success(snapshot(), 200)

    override suspend fun write(account: AccountId, serverId: String, setting: AdGuardBooleanSetting, value: Boolean): ApiResult<Unit> {
        switchWrites += setting to value
        if (setting == AdGuardSettingRegistry.userRulesEnabled) enabled = value
        return ApiResult.Success(Unit, 200)
    }

    override suspend fun <V : Any> writeValue(account: AccountId, serverId: String, setting: AdGuardValueSetting<V>, value: V) =
        error("not used here")

    @Suppress("UNCHECKED_CAST")
    override suspend fun <E> editList(
        account: AccountId,
        serverId: String,
        list: AdGuardListSetting<E>,
        edit: (List<E>) -> List<E>?,
    ): AdGuardListEdit<E> {
        val fresh = rules ?: return AdGuardListEdit.ListUnknown
        val after = edit(fresh as List<E>) ?: return AdGuardListEdit.Refused(fresh as List<E>)
        if (after == fresh) return AdGuardListEdit.Unchanged(fresh as List<E>)
        sent += after as List<String>
        gate?.await()
        val failure = writeFails
        if (failure == null) rules = after
        val reread = if (rereadFails) ApiResult.NetworkFailure(IOException("cut off")) else ApiResult.Success(snapshot(), 200)
        return AdGuardListEdit.Written(failure ?: ApiResult.Success(Unit, 200), reread, failure == null)
    }
}

internal class FakeRulesUsage : AdGuardRulesUsageCalls {
    var used = 2L
    var servers: Long? = 1
    var reads = 0
    var fails = false
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun usage(account: AccountId): ApiResult<AdGuardRulesUsage> {
        reads++
        gate?.await()
        if (fails) return ApiResult.ServerFailure(500, emptyList())
        return ApiResult.Success(AdGuardRulesUsage(AdGuardUsage(used, 100), servers), 200)
    }
}

/** Files by name; what isn't there can't be read. */
internal class FakeDocuments : AdGuardDocuments {
    val files = mutableMapOf<String, ByteArray>()
    val written = mutableMapOf<String, String>()
    val discarded = mutableListOf<String>()
    var works = true

    override suspend fun read(source: String, max: Int): ByteArray? = files[source]

    override suspend fun write(destination: String, content: ByteArray): Boolean {
        if (works) written[destination] = content.decodeToString()
        return works
    }

    override suspend fun write(destination: String, content: InputStream): Boolean = write(destination, content.readBytes())

    override suspend fun discard(destination: String) {
        // The real one changes threads, and a cancelled coroutine doesn't get past that.
        yield()
        discarded += destination
    }
}
