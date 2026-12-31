package org.rafee_m.dnshub.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.appearance.AppearancePreferences
import org.rafee_m.dnshub.data.appearance.AppearanceRepository
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.AccountOrder
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.account.MAX_ACCOUNTS
import org.rafee_m.dnshub.domain.account.inOrder

/**
 * What the Change Account screen, the page for the custom order and the arrows with the accounts show.
 *
 * @param accounts in the [order] the user chose.
 * @param customOrder the same accounts as they are stored, which is what the user drags.
 * @param failedReorders counts the dragged orders that couldn't be stored: the page then says so and shows the stored order again.
 */
data class AccountsUiState(
    val accounts: List<Account> = emptyList(),
    val activeId: AccountId? = null,
    val order: AccountOrder = AccountOrder.Custom,
    val customOrder: List<Account> = accounts,
    val failedReorders: Int = 0,
) {
    /** "Add account" is offered until [MAX_ACCOUNTS] exist (owner decision A1). */
    val canAddAccount: Boolean get() = accounts.size < MAX_ACCOUNTS
}

/** One-off things the screen must do, which don't belong in its state (opening another screen). */
sealed interface AccountsEvent {
    /** The account just chosen is signed out: open the sign-in of its [service] for it. */
    data class SignInAgain(val service: DnsService, val id: AccountId) : AccountsEvent
}

/**
 * The accounts to choose from: Settings → Change Account, its page for the custom order, and the arrows on Home and on the NextDNS page.
 * One instance per activity serves them all.
 *
 * A plain [ViewModel] that receives its repository through the constructor (CLAUDE.md §8), so the JVM test builds
 * it with fakes; the app gets it through [Factory]. Switching only changes which account is active: Private DNS is
 * never touched (owner decision A3). The screens that show NextDNS data follow the active account by themselves.
 */
class AccountsViewModel(
    private val accounts: AccountRepository,
    appearance: StateFlow<AppearancePreferences>,
    private val saveOrder: (AccountOrder) -> Unit,
) : ViewModel() {

    private val failedReorders = MutableStateFlow(0)

    /**
     * `stateIn(WhileSubscribed(5_000))`: combines the two flows only while the screen observes it, and keeps doing
     * so for 5 s after it stops (a rotation re-subscribes within that time, so nothing restarts).
     * https://developer.android.com/kotlin/flow/stateflow-and-sharedflow#stateflow
     */
    val state: StateFlow<AccountsUiState> = combine(accounts.accounts, accounts.active, appearance, failedReorders, ::uiState).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = uiState(accounts.accounts.value, accounts.active.value, appearance.value, failed = 0),
    )

    private fun uiState(list: List<Account>, active: Account?, appearance: AppearancePreferences, failed: Int) = AccountsUiState(
        accounts = list.inOrder(appearance.accountOrder),
        activeId = active?.id,
        order = appearance.accountOrder,
        customOrder = list,
        failedReorders = failed,
    )

    private val _events = MutableSharedFlow<AccountsEvent>(extraBufferCapacity = 1)
    val events: Flow<AccountsEvent> = _events.asSharedFlow()

    /** Makes [id] active; if it is signed out, asks the screen to open its sign-in. */
    fun select(id: AccountId) {
        viewModelScope.launch {
            if (!accounts.activate(id)) return@launch
            val chosen = accounts.accounts.value.firstOrNull { it.id == id } ?: return@launch
            if (!chosen.signedIn) _events.emit(AccountsEvent.SignInAgain(chosen.service, chosen.id))
        }
    }

    /** Lists the accounts this way from now on, everywhere. */
    fun setOrder(order: AccountOrder) = saveOrder(order)

    /** Stores the order the user has just dragged. */
    fun reorder(ids: List<AccountId>) {
        viewModelScope.launch { if (!accounts.reorder(ids)) failedReorders.update { it + 1 } }
    }

    /**
     * Removes a **signed-out** account from this phone. Its secret is already gone, so there is nothing to end at the
     * service; Private DNS stays as it is. A signed-in account is refused: it is signed out on its own page, which
     * also ends its sign-in at AdGuard.
     */
    fun remove(id: AccountId) {
        if (accounts.accounts.value.firstOrNull { it.id == id }?.signedIn != false) return
        viewModelScope.launch { accounts.signOut(id) }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[APPLICATION_KEY]) { "AccountsViewModel needs the Application" }
                val appearance = AppearanceRepository.getInstance(application)
                AccountsViewModel(AccountRepositories.getInstance(application), appearance.state, appearance::setAccountOrder)
            }
        }
    }
}
