package org.rafee_m.dnshub.viewmodel.adguard

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklist
import org.rafee_m.dnshub.data.adguard.settings.listProblem
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.adguard.ADGUARD_LIST_DESCRIPTION_MAX
import org.rafee_m.dnshub.domain.adguard.ADGUARD_LIST_NAME_MAX
import org.rafee_m.dnshub.domain.adguard.AdGuardListPreview
import org.rafee_m.dnshub.domain.adguard.AdGuardListProblem
import org.rafee_m.dnshub.domain.adguard.AdGuardListSource
import org.rafee_m.dnshub.domain.adguard.listAddressProblem
import org.rafee_m.dnshub.domain.adguard.sameListAddress

/** The website's calls for the account's own blocklists (production: `ApiClient.adGuardWebApiFor`). */
interface AdGuardCustomListCalls {
    suspend fun preview(account: AccountId, source: AdGuardListSource): ApiResult<AdGuardListPreview>
    suspend fun add(account: AccountId, name: String, description: String, source: AdGuardListSource): ApiResult<Unit>
}

/**
 * The dialog "Add custom blocklist". Not a `data class`: it holds a password, which would print itself.
 *
 * @param withLogin the two fields for the login are open.
 * @param preview what AdGuard read there: the second step.
 */
class AdGuardListForm(
    val name: String = "",
    val url: String = "",
    val description: String = "",
    val withLogin: Boolean = false,
    val user: String = "",
    val password: String = "",
    val busy: Boolean = false,
    val problem: AdGuardListProblem? = null,
    val preview: AdGuardListPreview? = null,
) {
    /** As on the website: both fields filled in; whether they are right is said after the tap. */
    val canGoOn: Boolean get() = name.isNotBlank() && url.isNotBlank() && !busy
    val canAdd: Boolean get() = preview != null && preview.problem == null && !busy

    internal fun source() = AdGuardListSource(
        url = url.trim(),
        user = user.trim().takeIf { withLogin && it.isNotEmpty() },
        password = password.takeIf { withLogin && it.isNotEmpty() },
    )

    internal fun with(
        name: String = this.name,
        url: String = this.url,
        description: String = this.description,
        withLogin: Boolean = this.withLogin,
        user: String = this.user,
        password: String = this.password,
        busy: Boolean = this.busy,
        problem: AdGuardListProblem? = this.problem,
        preview: AdGuardListPreview? = this.preview,
    ) = AdGuardListForm(name, url, description, withLogin, user, password, busy, problem, preview)

    override fun toString(): String = "AdGuardListForm(busy=$busy, problem=$problem, preview=${preview != null})"
}

/** A one-off message about the account's own lists. */
sealed interface AdGuardCustomListMessage {
    data class Added(val name: String) : AdGuardCustomListMessage
}

data class AdGuardCustomListsState(
    val form: AdGuardListForm? = null,
    val message: AdGuardCustomListMessage? = null,
)

/**
 * Adding the account's own blocklists, as part of the Blocklists page (plan 2026-12-27-adguard-custom-blocklists, Task 4). A plain class in
 * the ViewModel's [scope], as [AdGuardRulesBulk] is for the User rules.
 *
 * The login of a list lives in the open form and nowhere else: not in saved state, not in a message; it is gone with the form.
 *
 * @param shown the account on screen, if it may use the website's calls.
 * @param lists the own lists as last read.
 * @param reread reads them again and shows them.
 */
class AdGuardCustomLists(
    private val scope: CoroutineScope,
    private val calls: AdGuardCustomListCalls,
    private val shown: () -> AccountId?,
    private val lists: () -> List<AdGuardBlocklist>,
    private val reread: suspend () -> Unit,
) {
    private val _state = MutableStateFlow(AdGuardCustomListsState())
    val state: StateFlow<AdGuardCustomListsState> = _state.asStateFlow()
    private var job: Job? = null

    fun openForm() {
        if (shown() != null) _state.update { it.copy(form = AdGuardListForm()) }
    }

    /** Also when another account or server is shown: an answer on its way is dropped, and the login with it. */
    fun closeForm() {
        job?.cancel()
        _state.update { it.copy(form = null) }
    }

    fun setName(name: String) = type { it.with(name = name.take(ADGUARD_LIST_NAME_MAX)) }
    fun setUrl(url: String) = type { it.with(url = url, problem = null) }
    fun setDescription(description: String) = type { it.with(description = description.take(ADGUARD_LIST_DESCRIPTION_MAX)) }

    /** Closing the login fields forgets what was in them. */
    fun setWithLogin(on: Boolean) = type { if (on) it.with(withLogin = true) else it.with(withLogin = false, user = "", password = "", problem = null) }
    fun setUser(user: String) = type { it.with(user = user, problem = null) }
    fun setPassword(password: String) = type { it.with(password = password, problem = null) }

    private fun type(change: (AdGuardListForm) -> AdGuardListForm) =
        _state.update { state -> state.copy(form = state.form?.let { if (it.busy || it.preview != null) it else change(it) }) }

    /** "Next": AdGuard fetches the list, and the user sees whether it is the right one. */
    fun preview() {
        val account = shown() ?: return
        val form = _state.value.form?.takeIf { it.canGoOn && it.preview == null } ?: return
        val problem = listAddressProblem(form.url, lists().mapNotNull { it.source })
        if (problem != null) return show { it.with(problem = problem) }
        show { it.with(busy = true, problem = null) }
        job = scope.launch {
            val result = calls.preview(account, form.source())
            show {
                if (result is ApiResult.Success) it.with(busy = false, preview = result.value) else it.with(busy = false, problem = result.listProblem())
            }
        }
    }

    /** From the preview to the fields, which are as they were. */
    fun back() = show { if (it.busy) it else it.with(preview = null, problem = null) }

    fun add() {
        val account = shown() ?: return
        val form = _state.value.form?.takeIf { it.canAdd } ?: return
        show { it.with(busy = true, problem = null) }
        job = scope.launch {
            val result = calls.add(account, form.name.trim(), form.description.trim(), form.source())
            // No answer says nothing: the list may have been added all the same, and adding it again would be refused.
            val unsure = result is ApiResult.NetworkFailure && !result.wasNeverSent()
            if (result is ApiResult.Success || unsure) reread()
            if (result is ApiResult.Success || (unsure && lists().any { list -> list.source?.let { sameListAddress(it, form.url) } == true })) {
                _state.update { it.copy(form = null, message = AdGuardCustomListMessage.Added(form.name.trim())) }
            } else {
                // As on the website, what concerns the address is said at the address.
                val problem = result.listProblem()
                show { it.with(busy = false, problem = problem, preview = it.preview.takeUnless { problem?.atAddress == true }) }
            }
        }
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }

    private fun show(change: (AdGuardListForm) -> AdGuardListForm) = _state.update { state -> state.copy(form = state.form?.let(change)) }
}
