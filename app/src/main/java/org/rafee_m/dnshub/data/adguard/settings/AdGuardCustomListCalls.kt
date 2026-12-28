package org.rafee_m.dnshub.data.adguard.settings

import org.rafee_m.dnshub.data.adguard.api.adGuardApiCall
import org.rafee_m.dnshub.data.adguard.api.toAdGuardEmptyResult
import org.rafee_m.dnshub.data.adguard.api.toAdGuardResult
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebListChangeDto
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebListPreviewDto
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebListSourceDto
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebNewListDto
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.adguard.AdGuardListPreview
import org.rafee_m.dnshub.domain.adguard.AdGuardListProblem
import org.rafee_m.dnshub.domain.adguard.AdGuardListSource
import org.rafee_m.dnshub.domain.adguard.AdGuardProblem
import org.rafee_m.dnshub.domain.adguard.adGuardProblem

// The account's own blocklists, as the website manages them. Only for a sign-in with e-mail and password: the official API shows these lists
// (`AdGuardApi.blocklistCatalog`) and can't add, change or remove one (docs/API.md §3.5 "Custom blocklists, measured").

/** What AdGuard sees at [source]. A list it can't use is a success with the reason in it; an address it can't open is a failure. */
suspend fun AdGuardWebApi.previewList(source: AdGuardListSource): ApiResult<AdGuardListPreview> =
    when (val result = adGuardApiCall { previewCustomList(source.toDto()).toAdGuardResult() }) {
        is ApiResult.Success -> result.value.toPreview()
            ?.let { ApiResult.Success(it, result.status) }
            ?: ApiResult.SerializationFailure(IllegalStateException("custom/preview without legible"))
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }

/** Adds a list to the account, switched off on every server. AdGuard then needs some seconds to read it ([AdGuardCustomListState.Checking]). */
suspend fun AdGuardWebApi.addList(name: String, description: String?, source: AdGuardListSource): ApiResult<Unit> =
    adGuardApiCall { addCustomList(AdGuardWebNewListDto(name, description?.ifBlank { null }, source.toDto())).toAdGuardEmptyResult() }

/** Changes only what isn't `null`. An empty [description] takes the old one away. */
suspend fun AdGuardWebApi.changeList(id: String, name: String?, description: String?): ApiResult<Unit> =
    adGuardApiCall { changeCustomList(id, AdGuardWebListChangeDto(name, description)).toAdGuardEmptyResult() }

/** Removes the list from the account and from every server that uses it. */
suspend fun AdGuardWebApi.removeList(id: String): ApiResult<Unit> = adGuardApiCall { removeCustomList(id).toAdGuardEmptyResult() }

/** Asks AdGuard to fetch every own list again. AdGuard allows it once an hour. */
suspend fun AdGuardWebApi.updateLists(): ApiResult<Unit> = adGuardApiCall { updateCustomLists().toAdGuardEmptyResult() }

private fun AdGuardListSource.toDto() = AdGuardWebListSourceDto(url, user?.ifBlank { null }, password?.ifBlank { null })

private fun AdGuardWebListPreviewDto.toPreview(): AdGuardListPreview? {
    val legible = legible ?: return null
    return AdGuardListPreview(
        start = content.orEmpty(),
        problem = if (legible) null else when (reason) {
            "INVALID_CONTENT_TYPE" -> AdGuardListProblem.NotText
            "INVALID_CONTENT" -> AdGuardListProblem.NoRules
            "CONTENT_TOO_LARGE" -> AdGuardListProblem.TooLarge
            else -> AdGuardListProblem.Unknown
        },
    )
}

/** Why AdGuard refused a list or its address; `null` for a success. The code stands sometimes at the top and sometimes at the field. */
fun ApiResult<*>.listProblem(): AdGuardListProblem? {
    if (this is ApiResult.Success) return null
    val codes = (this as? ApiResult.ServerFailure)?.problems.orEmpty().map { it.code }.toSet()
    return when {
        "ALREADY_EXISTS" in codes -> AdGuardListProblem.AlreadyAdded
        "CUSTOM_FILTER_SOURCE_UNREACHABLE" in codes -> AdGuardListProblem.NotFound
        "CUSTOM_FILTER_SOURCE_FORBIDDEN" in codes -> AdGuardListProblem.NoAccess
        else -> when (adGuardProblem()) {
            AdGuardProblem.Offline -> AdGuardListProblem.NoAnswer
            is AdGuardProblem.LimitReached -> AdGuardListProblem.TooMany
            else -> AdGuardListProblem.Unknown
        }
    }
}
