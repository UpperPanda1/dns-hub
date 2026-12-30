package org.rafee_m.dnshub.data.adguard.home

import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountChange
import org.rafee_m.dnshub.data.adguard.account.changeAccount
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.domain.ApiResult

/**
 * Turns protection on or off for the whole account; password sign-ins only, the official API has no such switch. Success only means
 * that AdGuard answered 200, which it also does when nothing changed: read [isAccountProtected] afterwards.
 */
suspend fun AdGuardWebApi.setAccountProtected(on: Boolean): ApiResult<Unit> = changeAccount(AdGuardAccountChange.Protection(on))
