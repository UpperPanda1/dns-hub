package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.rafee_m.dnshub.data.AppRuntimeRepositories
import org.rafee_m.dnshub.data.account.AccountCredential
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountOverview
import org.rafee_m.dnshub.data.adguard.account.AdGuardServer
import org.rafee_m.dnshub.data.adguard.account.accountOverview
import org.rafee_m.dnshub.data.adguard.account.allServers
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

/** The account reads these pages need, for one stored account (production: `ApiClient.adGuardApiFor`). */
interface AdGuardAccountReads {
    suspend fun overview(account: AccountId): ApiResult<AdGuardAccountOverview>
    suspend fun servers(account: AccountId): ApiResult<List<AdGuardServer>>
}

/** Why a page couldn't load; each has its own message (screens design §4.2). */
enum class AdGuardLoadError { Offline, SignedOut, Unknown }

/**
 * @param account the active account when it is an AdGuard account, else `null` (the pages then show nothing).
 * @param method how it signed in; an API-key account can't use AdGuard's private features (screens design §4.3).
 * @param signedOut set once the user signed out here: the page closes itself.
 */
data class AdGuardAccountUiState(
    val account: Account? = null,
    val method: AdGuardSignInMode? = null,
    val overview: AdGuardAccountOverview? = null,
    val servers: List<AdGuardServer> = emptyList(),
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: AdGuardLoadError? = null,
    val signedOut: Boolean = false,
)

/**
 * The AdGuard account page and the servers page (screens design §7.4, §7.14). One ViewModel serves both, because
 * both show the same two answers (overview and servers).
 *
 * **Battery and speed:** nothing loads until a page is opened ([open]); then the overview and the server list are
 * requested **at the same time**, once per account. Opening the page again shows the kept answers without a request;
 * pull-to-refresh ([refresh]) asks again. No polling, no background work.
 *
 * @param revoke ends a password sign-in's token pair at AdGuard; it runs in [appScope] so leaving the page can't
 *   cancel it half-way.
 */
class AdGuardAccountViewModel(
    private val accounts: AccountRepository,
    private val reads: AdGuardAccountReads,
    private val revoke: suspend (refreshToken: String) -> ApiResult<Unit>,
    private val appScope: CoroutineScope,
) : ViewModel() {

    private val _state = MutableStateFlow(AdGuardAccountUiState())
    val state: StateFlow<AdGuardAccountUiState> = _state.asStateFlow()

    /** The account the kept answers belong to; another active account means they are stale. */
    private var loadedFor: AccountId? = null
    private var loadJob: Job? = null

    /** Called when a page appears: loads only if nothing is kept for the active account yet. */
    fun open() {
        val account = activeAdGuardAccount()
        if (account == null) {
            loadJob?.cancel()
            loadedFor = null
            _state.value = AdGuardAccountUiState()
            return
        }
        if (account.id == loadedFor && _state.value.error == null) {
            // Same account, last load fine: refresh only what the account store knows (e.g. the server chosen
            // elsewhere). After an error, opening the page again tries again.
            _state.update { it.copy(account = account) }
            return
        }
        loadedFor = account.id
        _state.value = AdGuardAccountUiState(account = account, method = methodOf(account.id), loading = true)
        load(account.id)
    }

    /** Pull-to-refresh: asks AdGuard again, keeping what is shown until the answers arrive. */
    fun refresh() {
        val id = loadedFor ?: return
        if (_state.value.loading || _state.value.refreshing) return
        _state.update { it.copy(refreshing = true, error = null) }
        load(id)
    }

    private fun load(id: AccountId) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            // `coroutineScope` + `async`: both requests run at once and are cancelled together.
            val (overview, servers) = coroutineScope {
                val overview = async { reads.overview(id) }
                val servers = async { reads.servers(id) }
                overview.await() to servers.await()
            }
            if (loadedFor != id) return@launch
            _state.update { state ->
                state.copy(
                    loading = false,
                    refreshing = false,
                    overview = (overview as? ApiResult.Success)?.value ?: state.overview,
                    servers = (servers as? ApiResult.Success)?.value ?: state.servers,
                    error = loadError(overview) ?: loadError(servers),
                )
            }
        }
    }

    /** Remembers [server] as the one to configure. Never touches the phone's Private DNS (S2). */
    fun selectServer(server: AdGuardServer) {
        val id = loadedFor ?: return
        viewModelScope.launch {
            accounts.setProfile(id, server.id, server.name)
            _state.update { it.copy(account = accounts.accounts.value.firstOrNull { account -> account.id == id }) }
        }
    }

    /**
     * Signs the account out on this phone. A password sign-in's token pair is also revoked at AdGuard, so the
     * sign-in can't be used again (docs/API.md §3.2); an API key is the user's and stays valid until they delete it
     * on the website. The local copy is deleted whatever the revoke answers.
     */
    fun signOut() {
        val id = loadedFor ?: return
        val credential = (accounts.credential(id) as? AccountCredential.AdGuard)?.value
        if (credential is AdGuardCredential.OAuth) {
            appScope.launch { revoke(credential.refreshToken) }
        }
        viewModelScope.launch {
            accounts.signOut(id)
            loadJob?.cancel()
            loadedFor = null
            _state.value = AdGuardAccountUiState(signedOut = true)
        }
    }

    /** After the page reacted to [AdGuardAccountUiState.signedOut]. */
    fun consumeSignedOut() = _state.update { it.copy(signedOut = false) }

    private fun activeAdGuardAccount(): Account? =
        accounts.active.value?.takeIf { it.service == DnsService.ADGUARD && it.signedIn }

    private fun methodOf(id: AccountId): AdGuardSignInMode? =
        when ((accounts.credential(id) as? AccountCredential.AdGuard)?.value) {
            is AdGuardCredential.ApiKey -> AdGuardSignInMode.ApiKey
            is AdGuardCredential.OAuth -> AdGuardSignInMode.Password
            null -> null
        }

    private fun loadError(result: ApiResult<*>): AdGuardLoadError? = when (result) {
        is ApiResult.Success -> null
        is ApiResult.NetworkFailure -> AdGuardLoadError.Offline
        // The token authenticator already signed the account out after a refused credential (CLAUDE.md §11).
        is ApiResult.ServerFailure ->
            if (result.status == 401 || result.status == 403) AdGuardLoadError.SignedOut else AdGuardLoadError.Unknown
        is ApiResult.SerializationFailure -> AdGuardLoadError.Unknown
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "AdGuardAccountViewModel needs the Application"
                }
                AdGuardAccountViewModel(
                    accounts = AccountRepositories.getInstance(application),
                    reads = object : AdGuardAccountReads {
                        override suspend fun overview(account: AccountId) =
                            ApiClient.adGuardApiFor(account).accountOverview()

                        override suspend fun servers(account: AccountId) =
                            ApiClient.adGuardApiFor(account).allServers()
                    },
                    revoke = ApiClient.adGuardAuthRepository::revoke,
                    appScope = AppRuntimeRepositories.appScope,
                )
            }
        }
    }
}
