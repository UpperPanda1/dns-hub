package org.rafee_m.dnshub.viewmodel.adguard

import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.account.AdGuardServer
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.adguard.AdGuardChosen
import org.rafee_m.dnshub.domain.adguard.AdGuardChosenServer
import org.rafee_m.dnshub.domain.adguard.AdGuardServerName
import org.rafee_m.dnshub.domain.adguard.chosenServerAfter

/** The server [id] configures, as remembered. Take it **before** asking for the list, for [checkChosenServer]. */
internal fun AccountRepository.chosenServer(id: AccountId): AdGuardChosen? =
    accounts.value.firstOrNull { it.id == id }?.let { account -> account.profileId?.let { AdGuardChosen(it, account.profileName) } }

/**
 * After a list of the account's servers was read: is the server being configured still there, under the same name? A new name is
 * remembered; for a deleted server the default one is configured, because Logs and Stats would only look empty (AdGuard answers 200
 * for a server that is gone, live 2026-12-25). Used by Home and the Servers page, which read the list anyway.
 *
 * @param atStart [chosenServer] when the read began.
 * @return what was done; [AdGuardChosenServer.Keep] also when the user chose another server meanwhile.
 */
internal suspend fun AccountRepository.checkChosenServer(
    id: AccountId,
    atStart: AdGuardChosen?,
    servers: List<AdGuardServer>,
): AdGuardChosenServer {
    val now = chosenServer(id) ?: return AdGuardChosenServer.Keep
    val change = chosenServerAfter(atStart, now, servers.map { AdGuardServerName(it.id, it.name, it.isDefault) })
    val done = when (change) {
        AdGuardChosenServer.Keep -> true
        is AdGuardChosenServer.Renamed -> replaceProfile(id, now.id, now.name, now.id, change.name)
        is AdGuardChosenServer.Gone -> replaceProfile(id, now.id, now.name, change.fallbackId, change.fallbackName)
    }
    return if (done) change else AdGuardChosenServer.Keep
}
