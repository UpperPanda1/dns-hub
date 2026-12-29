package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.settings.clear
import org.rafee_m.dnshub.data.adguard.settings.clearAccountLog
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardClearScope
import org.rafee_m.dnshub.domain.adguard.AdGuardClearWhat
import org.rafee_m.dnshub.domain.adguard.canClear

/** The one AdGuard call behind every "Clear …" row; `false` in a success: started, but not confirmed. */
fun interface AdGuardClearCalls {
    suspend fun clear(account: AccountId, scope: AdGuardClearScope, what: AdGuardClearWhat): ApiResult<Boolean>
}

/** @param error why the last try didn't work; the question then stays, and trying again does no harm. */
data class AdGuardClearQuestion(
    val what: AdGuardClearWhat,
    val scope: AdGuardClearScope,
    val submitting: Boolean = false,
    val error: AdGuardSettingWriteError? = null,
)

/** @param confirmed AdGuard said that it is done; otherwise it is still at it. */
data class AdGuardClearMessage(val what: AdGuardClearWhat, val confirmed: Boolean)

/** @param readAgain something was cleared: the page's numbers are old. */
data class AdGuardClearUiState(
    val question: AdGuardClearQuestion? = null,
    val message: AdGuardClearMessage? = null,
    val readAgain: Boolean = false,
)

/**
 * "Clear logs" and "Clear statistics" wherever they stand: on a device's page, for a server, for the whole account and in the Logs tab (plan
 * 2026-12-29-adguard-clear-and-remove, Task 2). The page says what and whose; the question, the call and the message are the same everywhere.
 * Nothing here can be undone, so nothing happens without the question.
 */
class AdGuardClearViewModel(private val accounts: AccountRepository, private val calls: AdGuardClearCalls) : ViewModel() {

    private data class Key(val account: AccountId, val serverId: String?)

    private var shown: Key? = null

    private val _state = MutableStateFlow(AdGuardClearUiState())
    val state: StateFlow<AdGuardClearUiState> = _state.asStateFlow()

    init {
        // Another account or server: the question was about something that isn't on the screen any more.
        viewModelScope.launch {
            accounts.active.collect { account ->
                val key = account?.key()
                if (key != shown) {
                    shown = key
                    _state.value = AdGuardClearUiState()
                }
            }
        }
    }

    private fun Account.key(): Key? = takeIf { it.service == DnsService.ADGUARD && it.signedIn }?.let { Key(it.id, it.profileId) }

    fun ask(what: AdGuardClearWhat, scope: AdGuardClearScope) {
        if (_state.value.question != null || !canClear(scope, what, website = accounts.active.value?.hasAdGuardWebApi == true)) return
        _state.update { it.copy(question = AdGuardClearQuestion(what, scope), message = null) }
    }

    fun confirm() {
        val key = shown ?: return
        val question = _state.value.question ?: return
        if (question.submitting) return
        _state.update { it.copy(question = question.copy(submitting = true, error = null)) }
        viewModelScope.launch {
            val result = calls.clear(key.account, question.scope, question.what)
            if (key != shown) return@launch
            _state.update {
                if (result is ApiResult.Success) {
                    AdGuardClearUiState(message = AdGuardClearMessage(question.what, confirmed = result.value), readAgain = true)
                } else {
                    it.copy(question = question.copy(submitting = false, error = result.settingsWriteError()))
                }
            }
        }
    }

    /** Closes the question; not while AdGuard is at it. */
    fun dismiss() = _state.update { if (it.question?.submitting == true) it else it.copy(question = null) }

    /** After the page has started reading. Otherwise it would do so at every later visit. */
    fun consumeReadAgain() = _state.update { it.copy(readAgain = false) }

    fun consumeMessage() = _state.update { it.copy(message = null) }

    companion object {
        val factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "AdGuardClearViewModel needs the Application"
                }
                AdGuardClearViewModel(
                    accounts = AccountRepositories.getInstance(application),
                    calls = { account, scope, what ->
                        // The official call first (D16), for both kinds of sign-in; its 202 says that the log is cleared.
                        if (scope == AdGuardClearScope.Account && what == AdGuardClearWhat.Logs) {
                            when (val result = ApiClient.adGuardApiFor(account).clearAccountLog()) {
                                is ApiResult.Success -> ApiResult.Success(true, result.status)
                                is ApiResult.ServerFailure -> result
                                is ApiResult.NetworkFailure -> result
                                is ApiResult.SerializationFailure -> result
                            }
                        } else {
                            ApiClient.adGuardWebApiFor(account).clear(scope, what)
                        }
                    },
                )
            }
        }
    }
}
