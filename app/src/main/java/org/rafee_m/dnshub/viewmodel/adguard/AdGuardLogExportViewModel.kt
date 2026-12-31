package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.io.InputStream
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogFormat
import org.rafee_m.dnshub.data.adguard.logs.exportLog
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

/** The AdGuard call behind "Export logs", for an account signed in with e-mail and password; see [exportLog]. */
fun interface AdGuardLogExportCalls {
    suspend fun export(account: AccountId, format: AdGuardLogFormat, write: suspend (InputStream) -> Boolean): ApiResult<Boolean>
}

sealed interface AdGuardLogExportMessage {
    data object Saved : AdGuardLogExportMessage
    data class Failed(val error: AdGuardSettingWriteError) : AdGuardLogExportMessage

    /** AdGuard sent it, but the chosen place didn't take it. */
    data object NotSaved : AdGuardLogExportMessage
    data object NoFileApp : AdGuardLogExportMessage
}

/** Kept by account: a big log takes a while, and the user may look at another account meanwhile. */
data class AdGuardLogExportUiState(
    private val running: Set<AccountId> = emptySet(),
    private val messages: Map<AccountId, AdGuardLogExportMessage> = emptyMap(),
) {
    fun isRunning(account: AccountId): Boolean = account in running
    fun message(account: AccountId): AdGuardLogExportMessage? = messages[account]

    internal fun started(account: AccountId) = copy(running = running + account, messages = messages - account)
    internal fun ended(account: AccountId, message: AdGuardLogExportMessage) = copy(running = running - account).said(account, message)
    internal fun said(account: AccountId, message: AdGuardLogExportMessage) = copy(messages = messages + (account to message))
    internal fun told(account: AccountId) = copy(messages = messages - account)
}

/**
 * "Export logs" on the account page: AdGuard's whole log as a file on this phone (plan 2026-12-30-adguard-account-settings, Task 4). The website sends it
 * by e-mail, once an hour; nobody needs a mailbox with all their requests in it for that.
 *
 * It goes on when the page is left or another account is chosen, for the file is the same whatever is on the screen. It ends with the app's screen
 * (`viewModelScope`), and then the unfinished file is taken away. When Android kills the whole app in the middle, nobody can do that any more: then a
 * part of the file stays, which programs for ZIP files refuse, for its end is missing.
 */
class AdGuardLogExportViewModel(
    private val accounts: AccountRepository,
    private val calls: AdGuardLogExportCalls,
    private val files: AdGuardDocuments,
) : ViewModel() {

    private val _state = MutableStateFlow(AdGuardLogExportUiState())
    val state: StateFlow<AdGuardLogExportUiState> = _state.asStateFlow()

    /**
     * Saves the log of [account], the one whose page asked, at [destination], which Android's "Save as" has just created there. Another account may have
     * come since, or the sign-in may have ended: then the empty file goes again.
     *
     * @param destination `null` when the user chose no place.
     */
    fun export(account: AccountId, format: AdGuardLogFormat, destination: String?) {
        if (destination == null) return
        val shown = accounts.active.value
        val can = shown?.id == account && shown.service == DnsService.ADGUARD && shown.signedIn && shown.hasAdGuardWebApi
        val running = _state.value.isRunning(account)
        if (!can || running) {
            viewModelScope.launch { files.discard(destination) }
            // The one under way will say how it went.
            if (!running) _state.update { it.said(account, AdGuardLogExportMessage.Failed(AdGuardSettingWriteError.Unknown)) }
            return
        }
        _state.update { it.started(account) }
        viewModelScope.launch {
            var saved = false
            val result = try {
                calls.export(account, format) { content -> files.write(destination, content) }.also { saved = it is ApiResult.Success && it.value }
            } finally {
                // Also when this coroutine was cancelled, which would otherwise stop the tidying up as well.
                // https://kotlinlang.org/docs/cancellation-and-timeouts.html#run-non-cancellable-block
                if (!saved) withContext(NonCancellable) { files.discard(destination) }
            }
            _state.update {
                it.ended(
                    account,
                    when {
                        saved -> AdGuardLogExportMessage.Saved
                        result is ApiResult.Success -> AdGuardLogExportMessage.NotSaved
                        else -> AdGuardLogExportMessage.Failed(result.exportError())
                    },
                )
            }
        }
    }

    /**
     * After about three files in a row AdGuard refuses the next with a 429 without a code (live 2026-12-30). Elsewhere that means a limit of the plan;
     * there is none for this.
     */
    private fun ApiResult<*>.exportError(): AdGuardSettingWriteError =
        settingsWriteError().let { if (it == AdGuardSettingWriteError.LimitReached) AdGuardSettingWriteError.TooManyRequests else it }

    fun noFileApp(account: AccountId) = _state.update { it.said(account, AdGuardLogExportMessage.NoFileApp) }

    fun consumeMessage(account: AccountId) = _state.update { it.told(account) }

    companion object {
        val factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "AdGuardLogExportViewModel needs the Application"
                }
                AdGuardLogExportViewModel(
                    accounts = AccountRepositories.getInstance(application),
                    calls = { account, format, write -> ApiClient.adGuardWebApiFor(account).exportLog(format, write = write) },
                    files = AndroidAdGuardDocuments(application),
                )
            }
        }
    }
}
