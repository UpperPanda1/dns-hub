package org.rafee_m.dnshub.data.adguard.settings

import com.google.gson.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.rafee_m.dnshub.data.adguard.api.adGuardApiCall
import org.rafee_m.dnshub.data.adguard.api.toAdGuardEmptyResult
import org.rafee_m.dnshub.data.adguard.api.toAdGuardResult
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.domain.ApiResult

// All of a server's settings as one file: the website's Export, Import and Reset (plan 2026-12-29-adguard-server-actions, Task 1). Private calls,
// so only for a sign-in with e-mail and password. What may be sent is decided in AdGuardSettingsFiles.kt.

private val EXPORT_LINK = Regex("/public_api/v1/settings/export/([A-Za-z0-9-]+)")

/**
 * All settings of server [serverId], as the website's *Export settings* saves them. AdGuard first says where the file is; that link is opened at
 * once and forgotten (see `AdGuardWebExportLinkDto`), and only when it is exactly the address expected.
 */
suspend fun AdGuardWebApi.serverSettingsFile(serverId: String): ApiResult<JsonObject> =
    when (val prepared = adGuardApiCall { exportSettings(serverId).toAdGuardResult() }) {
        is ApiResult.Success -> {
            val token = prepared.value.link?.let(EXPORT_LINK::matchEntire)?.groupValues?.get(1)
            if (token == null) {
                ApiResult.SerializationFailure(IllegalStateException("settings/export without a link the app knows"))
            } else {
                adGuardApiCall { getSettingsExport(token).toAdGuardResult() }
            }
        }
        is ApiResult.ServerFailure -> prepared
        is ApiResult.NetworkFailure -> prepared
        is ApiResult.SerializationFailure -> prepared
    }

/** Puts [file] in force on server [serverId]. It has to be complete: see [AdGuardWebApi.importSettings]. */
suspend fun AdGuardWebApi.putServerSettingsFile(serverId: String, file: JsonObject): ApiResult<Unit> = adGuardApiCall {
    // `toString` keeps empty values, which a Gson converter would leave out; an address left out isn't an address taken away.
    val content = file.toString().toRequestBody("application/json".toMediaType())
    importSettings(serverId, MultipartBody.Part.createFormData("settings_file", "settings.json", content)).toAdGuardEmptyResult()
}

/** Gives server [serverId] the settings of a new one. */
suspend fun AdGuardWebApi.resetServerSettings(serverId: String): ApiResult<Unit> = adGuardApiCall { resetSettings(serverId).toAdGuardEmptyResult() }
