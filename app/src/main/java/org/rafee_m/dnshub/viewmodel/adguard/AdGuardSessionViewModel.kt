package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

/**
 * Tells the user that AdGuard ended the sign-in of the account in use (Slice 7c, Task 4), as the NextDNS "session
 * expired" dialog does for NextDNS.
 *
 * AdGuard's token authenticator signs an account out deep in the HTTP layer. That is visible in the account store as
 * one change: the **same** account went from signed in to signed out. Nothing else looks like that: signing out by
 * hand removes the account, and choosing an account that is already signed out changes the id.
 */
class AdGuardSessionViewModel(private val accounts: AccountRepository) : ViewModel() {

    private val _expired = MutableStateFlow<AccountId?>(null)

    /** The account to sign in again while the dialog is up, else `null`. */
    val expired: StateFlow<AccountId?> = _expired.asStateFlow()

    init {
        viewModelScope.launch {
            var previous: Account? = null
            accounts.active.collect { current ->
                when {
                    justExpired(previous, current) -> _expired.value = current?.id
                    // Signed in again, or another account is in use now: the notice has nothing left to say.
                    current?.id != _expired.value || current?.signedIn == true -> _expired.value = null
                }
                previous = current
            }
        }
    }

    fun dismiss() {
        _expired.value = null
    }

    private fun justExpired(previous: Account?, current: Account?): Boolean =
        current?.service == DnsService.ADGUARD && !current.signedIn &&
            previous?.id == current.id && previous.signedIn

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "AdGuardSessionViewModel needs the Application"
                }
                AdGuardSessionViewModel(AccountRepositories.getInstance(application))
            }
        }
    }
}
