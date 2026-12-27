package org.rafee_m.dnshub.data.adguard.settings

import com.google.gson.JsonObject
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.api.adGuardApiCall
import org.rafee_m.dnshub.data.adguard.api.toAdGuardEmptyResult
import org.rafee_m.dnshub.data.adguard.api.toAdGuardResult
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.domain.ApiResult

// The website categories Parental control blocks (plan 2026-12-27-adguard-parental-categories). AdGuard's official settings never show
// them, neither the settings of a server nor the list of servers, so they come from the website's own call, and only for a sign-in with
// e-mail and password (docs/API.md §3.5 "Parental categories, measured").

/**
 * [serverSettings] with the categories, `Parental.blockedCategories`. The two reads run at the same time, so this takes no longer than the
 * slower one.
 *
 * The official answer decides: when it fails, this fails. When only the categories can't be read they are `null`, unknown, and everything
 * else is there; the website's call has no promise to last.
 *
 * @param web `null` for an API key, which AdGuard refuses there: then only the official API is asked.
 */
suspend fun AdGuardApi.settingsWithCategories(serverId: String, web: AdGuardWebApi?): ApiResult<AdGuardServerSettingsSnapshot> = coroutineScope {
    val categories = web?.let { async { it.blockedCategories(serverId) } }
    when (val settings = serverSettings(serverId)) {
        is ApiResult.Success -> {
            val parental = settings.value.parental ?: AdGuardServerSettingsSnapshot.Parental()
            ApiResult.Success(settings.value.copy(parental = parental.copy(blockedCategories = categories?.await())), settings.status)
        }
        is ApiResult.ServerFailure, is ApiResult.NetworkFailure, is ApiResult.SerializationFailure -> settings.also { categories?.cancel() }
    }
}

/** `null` when they couldn't be read whole: an entry the app can't read could be the one that matters. */
private suspend fun AdGuardWebApi.blockedCategories(serverId: String): List<AdGuardListEntry>? =
    (adGuardApiCall { getParentalSettings(serverId).toAdGuardResult() } as? ApiResult.Success)
        ?.value?.blockedCategories.wholeEntries { it.id }

/**
 * One category as a setting of the server, so a settings page changes it like any other: shown at once, then the write and a re-read under
 * the server's lock, and the re-read wins. Written with [writeCategory] and never through the official settings, which know only the
 * whole list and empty it when one id is wrong.
 */
fun parentalCategorySetting(id: String): AdGuardValueSetting<Boolean> = AdGuardValueSetting(
    AdGuardSettingId("parental_control.category.$id"),
    reader = { settings -> settings.parental?.blockedCategories?.firstOrNull { it.id == id }?.enabled },
    change = { settings, blocked ->
        val shown = settings.parental?.blockedCategories?.map { if (it.id == id) it.copy(enabled = blocked) else it }
        settings.copy(parental = settings.parental?.copy(blockedCategories = shown))
    },
    body = { blocked ->
        JsonObject().apply {
            addProperty("id", id)
            addProperty("enabled", blocked)
        }
    },
)

/** Sends one change of a [parentalCategorySetting]. */
suspend fun <V : Any> AdGuardWebApi.writeCategory(serverId: String, category: AdGuardValueSetting<V>, value: V): ApiResult<Unit> =
    adGuardApiCall { setBlockedCategory(serverId, category.body(value)).toAdGuardEmptyResult() }
