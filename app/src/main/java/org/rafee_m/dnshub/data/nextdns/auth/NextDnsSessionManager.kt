package org.rafee_m.dnshub.data.nextdns.auth

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.rafee_m.dnshub.data.account.AccountCredential
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.domain.account.AccountId

sealed interface NextDnsManagementSession {
    data object SignedOut : NextDnsManagementSession
    data object Active : NextDnsManagementSession
    data object Expired : NextDnsManagementSession
}

/**
 * The NextDNS session of the **active** account, as the NextDNS screens see it.
 *
 * Since several accounts exist, the state is not kept here but derived by [AccountRepository.nextDnsSession]:
 * `Active` when the active account has a key, `Expired` when NextDNS refused it, `SignedOut` when there is no
 * active NextDNS account. Switching accounts therefore changes [state] at once. This class adds the one piece of
 * UI state on top: whether to show the "session expired, sign in again" dialog.
 */
class NextDnsSessionManager internal constructor(
    private val accounts: AccountRepository,
) {
    val state: StateFlow<NextDnsManagementSession> = accounts.nextDnsSession

    private val _reauthenticationRequested = MutableStateFlow(false)
    val reauthenticationRequested = _reauthenticationRequested.asStateFlow()

    /**
     * NextDNS refused [keySent] for [account] (called by the expiry interceptor on an OkHttp thread). The account
     * is signed out only if that key is still its current key, so a late 401 for a key that was already replaced
     * changes nothing, and repeated 401s expire it once. The dialog is shown only for the active account: an
     * inactive one just shows "Signed out" in the account list.
     */
    fun unauthorized(account: AccountId, keySent: String) {
        val expired = accounts.expireBlocking(account, AccountCredential.NextDnsApiKey(keySent))
        if (expired && accounts.activeId() == account) _reauthenticationRequested.value = true
    }

    /** True if the NextDNS screens may load; otherwise asks for the sign-in dialog. */
    fun requestFeatureAccess(): Boolean {
        if (state.value == NextDnsManagementSession.Active) return true
        _reauthenticationRequested.value = true
        return false
    }

    fun dismissReauthenticationRequest() {
        _reauthenticationRequested.value = false
    }

    companion object {
        @Volatile
        private var instance: NextDnsSessionManager? = null

        fun getInstance(context: Context): NextDnsSessionManager =
            instance ?: synchronized(this) {
                instance ?: NextDnsSessionManager(AccountRepositories.getInstance(context)).also {
                    instance = it
                }
            }
    }
}
