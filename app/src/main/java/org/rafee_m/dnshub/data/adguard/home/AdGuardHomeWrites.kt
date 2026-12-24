package org.rafee_m.dnshub.data.adguard.home

import org.rafee_m.dnshub.data.adguard.api.adGuardApiCall
import org.rafee_m.dnshub.data.adguard.api.toAdGuardEmptyResult
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebAccountSettingsUpdateDto
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.domain.ApiResult

/**
 * Turns protection on or off for the whole account; password sign-ins only, the official API has no such switch. Success only means
 * that AdGuard answered 200, which it also does when nothing changed: read [isAccountProtected] afterwards.
 */
suspend fun AdGuardWebApi.setAccountProtected(on: Boolean): ApiResult<Unit> =
    adGuardApiCall { updateAccountSettings(AdGuardWebAccountSettingsUpdateDto(protectionEnabled = on)).toAdGuardEmptyResult() }
