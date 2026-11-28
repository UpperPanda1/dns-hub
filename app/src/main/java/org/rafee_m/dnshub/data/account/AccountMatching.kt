package org.rafee_m.dnshub.data.account

import java.util.Locale
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.account.MAX_ACCOUNTS

/** Where a finished sign-in goes: into an account DNS Hub already has, into a new one, or nowhere (limit). */
sealed interface AccountAdmission {
    data class Existing(val id: AccountId) : AccountAdmission
    data object New : AccountAdmission
    data object LimitReached : AccountAdmission
}

/**
 * Decides whether a sign-in belongs to an account that is already in the list, so signing in twice never makes a
 * duplicate (design "Matching"). Checked in this order, only among accounts of the same [service]:
 * 1. the same e-mail, ignoring case and surrounding spaces (e-mail addresses are compared case-insensitively in
 *    practice, and NextDNS answers the same for either case);
 * 2. the same credential (an API key typed again);
 * 3. "sign in again" ([target]) of an account that has no e-mail, with a sign-in that has none either (a new API key
 *    for an API-key account).
 * Otherwise it is a new account, refused once [limit] accounts exist. Matching an existing account is allowed even
 * at the limit, so a signed-out account can always sign in again.
 *
 * A pure function: the ViewModel calls it **before** the network (so a 21st password sign-in doesn't create a key
 * on the user's NextDNS account first), and the repository calls it again when saving.
 */
internal fun admitSignIn(
    accounts: List<StoredAccount>,
    service: DnsService,
    email: String?,
    credential: AccountCredential?,
    target: AccountId?,
    limit: Int = MAX_ACCOUNTS,
): AccountAdmission {
    val candidates = accounts.filter { it.service == service }
    val normalizedEmail = email.normalizedEmail()
    val match = normalizedEmail?.let { wanted -> candidates.firstOrNull { it.email.normalizedEmail() == wanted } }
        ?: credential?.let { wanted -> candidates.firstOrNull { it.credential == wanted } }
        ?: target?.takeIf { normalizedEmail == null }?.let { wanted ->
            candidates.firstOrNull { it.id == wanted && it.email == null }
        }
    return when {
        match != null -> AccountAdmission.Existing(match.id)
        accounts.size >= limit -> AccountAdmission.LimitReached
        else -> AccountAdmission.New
    }
}

private fun String?.normalizedEmail(): String? = this?.trim()?.lowercase(Locale.ROOT)?.takeIf(String::isNotEmpty)
