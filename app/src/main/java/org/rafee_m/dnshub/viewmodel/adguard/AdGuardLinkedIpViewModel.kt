package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.device.AdGuardDdns
import org.rafee_m.dnshub.data.adguard.device.AdGuardIpLink
import org.rafee_m.dnshub.data.adguard.device.AdGuardLinkedDevice
import org.rafee_m.dnshub.data.adguard.device.isDdnsNameRefused
import org.rafee_m.dnshub.data.network.AndroidPhoneNetworkSource
import org.rafee_m.dnshub.data.network.PhoneNetworkSource
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardAddressUse
import org.rafee_m.dnshub.domain.adguard.AdGuardConnection
import org.rafee_m.dnshub.domain.adguard.AdGuardLinkDoubts
import org.rafee_m.dnshub.domain.adguard.AdGuardProblem
import org.rafee_m.dnshub.domain.adguard.PhoneNetwork
import org.rafee_m.dnshub.domain.adguard.adGuardProblem
import org.rafee_m.dnshub.domain.adguard.checkableDomain
import org.rafee_m.dnshub.domain.adguard.isCoveredBy
import org.rafee_m.dnshub.domain.adguard.linkDoubts

/**
 * One device's linked IP address and its DDNS name (plan 2026-12-31-adguard-linked-ip, Tasks 2 and 3): how AdGuard recognizes a TV, a console or a
 * router that only takes a plain DNS address.
 *
 * **AdGuard asks nothing and warns of nothing:** it takes the address from another device, and links a device that it then doesn't recognize. So the app
 * looks at the phone's network, the address and the device again when the button is tapped, and asks when one of them is in doubt ([linkDoubts]). After
 * a yes it looks once more: the phone may have left the Wi-Fi while the question was open.
 *
 * **What was linked comes from the device read again,** never from the address shown before: the two can differ. When that read fails, nothing is
 * claimed and the page asks again.
 *
 * Opening the page changes nothing. No polling, no background work.
 */
class AdGuardLinkedIpViewModel(
    private val accounts: AccountRepository,
    private val calls: AdGuardLinkedIpCalls,
    private val network: PhoneNetworkSource,
) : ViewModel() {

    private val _state = MutableStateFlow(AdGuardLinkedIpUiState())
    val state: StateFlow<AdGuardLinkedIpUiState> = _state.asStateFlow()

    private data class Key(val account: AccountId, val deviceId: String)

    /** All the page shows, read together. */
    private class Page(val device: AdGuardLinkedDevice, val connection: AdGuardConnection?, val ddns: AdGuardDdns?)

    private var loadedFor: Key? = null
    private var readJob: Job? = null
    private var changeJob: Job? = null

    /** The change under way has gone to AdGuard; before that the app only looks. */
    private var sent = false

    init {
        // Another account, or this one signed out: nothing of it stays, least of all its links.
        viewModelScope.launch { accounts.active.collect { active -> if (loadedFor != null && active.key() != loadedFor?.account) reset() } }
    }

    /** Called when the page appears: reads, quietly when there is something to show already. */
    fun open(deviceId: String) {
        val account = accounts.active.value
        val key = account.key()?.let { Key(it, deviceId) }
        if (key != loadedFor) reset()
        loadedFor = key
        _state.update { it.copy(account = account.takeIf { key != null }) }
        if (key != null) read(key)
    }

    /** Pull-to-refresh, and "Try again". */
    fun refresh() {
        val key = loadedFor ?: return
        _state.update { it.copy(refreshing = it.device != null) }
        read(key)
    }

    private fun read(key: Key) {
        // What a change leaves behind is read by the change itself.
        if (_state.value.working != null) return _state.update { it.copy(refreshing = false) }
        readJob?.cancel()
        _state.update { it.copy(loading = it.device == null, error = null, gone = false) }
        readJob = viewModelScope.launch { show(readPage(key)) }
    }

    /** The device first, for it holds the link; then where this phone is and the name, at the same time. */
    private suspend fun readPage(key: Key): ApiResult<Page> = when (val result = calls.device(key.account, key.deviceId)) {
        is ApiResult.Success -> coroutineScope {
            val device = result.value
            val connection = async { device.link?.let { calls.connection(it).valueOrNull() } }
            val ddns = async { device.ddnsId?.let { calls.ddns(key.account, it).valueOrNull() } }
            ApiResult.Success(Page(device, connection.await(), ddns.await()), result.status)
        }
        is ApiResult.ServerFailure -> result
        is ApiResult.NetworkFailure -> result
        is ApiResult.SerializationFailure -> result
    }

    /** A device that is gone takes everything with it, a dialog and a change under way too. */
    private fun show(result: ApiResult<Page>) = _state.update {
        when {
            result is ApiResult.Success -> it.with(result.value)
            result.adGuardProblem() == AdGuardProblem.NotFound -> AdGuardLinkedIpUiState(account = it.account, gone = true)
            else -> it.copy(loading = false, refreshing = false, error = result.loadError())
        }
    }

    private fun AdGuardLinkedIpUiState.with(page: Page) =
        copy(device = page.device, connection = page.connection, ddns = page.ddns, loading = false, refreshing = false, error = null, gone = false)

    // --- linking ---

    fun link() = lookAndLink(asked = null)

    /** "Link anyway", "Unlink" or "Remove". */
    fun confirm() {
        when (val question = _state.value.question) {
            is AdGuardLinkQuestion.Link -> lookAndLink(question.doubts)
            is AdGuardLinkQuestion.Unlink -> change(AdGuardLinkAction.Unlink, { calls.unlink(it.account, it.deviceId) }) { page, _ ->
                AdGuardLinkNotice.Unlinked.takeIf { page.device.address == null }
            }
            AdGuardLinkQuestion.RemoveDdns -> change(AdGuardLinkAction.RemoveDdns, { calls.removeDdns(it.account, it.deviceId) }) { page, _ ->
                AdGuardLinkNotice.DdnsRemoved.takeIf { page.device.ddnsId == null }
            }
            null -> Unit
        }
    }

    fun dismiss() = _state.update { it.copy(question = null) }

    fun askUnlink() = ask { AdGuardLinkQuestion.Unlink(hasDdns = it.device?.ddnsId != null, ddnsName = it.ddns?.name) }

    fun askRemoveDdns() = ask { AdGuardLinkQuestion.RemoveDdns }

    private fun ask(question: (AdGuardLinkedIpUiState) -> AdGuardLinkQuestion) =
        _state.update { if (it.working != null || it.device == null) it else it.copy(question = question(it)) }

    private fun lookAndLink(asked: AdGuardLinkDoubts?) = begin(AdGuardLinkAction.Link) { key ->
        val page = look(key) ?: return@begin
        val here = page.connection
        val link = page.device.link
        // Shown by the card now: somebody else's address, or nobody knows.
        if (link == null || here == null || !here.canBeLinked) return@begin done(null)
        val doubts = linkDoubts(here.use, network.current(), page.device.dohPasswordOnly)
        if (doubts != null && !doubts.isCoveredBy(asked)) {
            return@begin _state.update { it.copy(working = null, question = AdGuardLinkQuestion.Link(here.address, doubts)) }
        }
        val before = page.device.address
        send(key, { calls.link(link) }) { now, _ ->
            // AdGuard's 200 isn't asked: the address it had before proves nothing, and a lost answer may have been a yes.
            val isHere = now.connection?.use == AdGuardAddressUse.ThisDevice
            now.device.address?.takeIf { it != before || it == here.address || isHere }?.let(AdGuardLinkNotice::Linked)
        }
    }

    /** The page as it is at this moment; `null` when it couldn't be read, which is said. */
    private suspend fun look(key: Key): Page? {
        val result = readPage(key)
        if (result is ApiResult.Success) {
            _state.update { it.with(result.value) }
            return result.value
        }
        if (result.adGuardProblem() == AdGuardProblem.NotFound) show(result) else done(AdGuardLinkNotice.Failed(result.linkError()))
        return null
    }

    // --- DDNS ---

    fun editDdns() = _state.update { if (it.working != null || it.device?.ddnsLink == null) it else it.copy(ddnsForm = AdGuardDdnsForm(it.ddns?.name.orEmpty())) }

    /** Another name is another question. */
    fun setDdnsText(text: String) = _state.update { it.copy(ddnsForm = it.ddnsForm?.copy(text = text, error = null, doubts = null)) }

    fun dismissDdns() = _state.update { if (it.ddnsForm?.submitting == true) it else it.copy(ddnsForm = null) }

    /**
     * "Save". The name's address is linked at once, so the same is asked as before linking; in the dialog, where the next "Save" means yes. The phone's
     * network isn't in question here: AdGuard takes only a name that points to the address this phone has.
     */
    fun saveDdns() {
        val form = _state.value.ddnsForm ?: return
        val name = checkableDomain(form.text) ?: return updateForm { it.copy(error = AdGuardDdnsError.Invalid) }
        begin(AdGuardLinkAction.SetDdns, keepForm = true) { key ->
            val page = readPage(key)
            val now = page.valueOrNull() ?: return@begin if (page.adGuardProblem() == AdGuardProblem.NotFound) show(page) else formFailed(page)
            _state.update { it.with(now) }
            val link = now.device.ddnsLink ?: return@begin formFailed(page)
            // Nobody knows whose address it is, so nobody can be asked; and the name would go to the host that just didn't answer.
            val here = now.connection ?: return@begin formFailed(AdGuardDdnsError.Offline)
            val doubts = linkDoubts(here.use, PhoneNetwork.Home, now.device.dohPasswordOnly)
            if (!doubts.isCoveredBy(form.doubts)) {
                _state.update { it.copy(working = null) }
                return@begin updateForm { it.copy(submitting = false, doubts = doubts) }
            }
            val result = sendWhole { calls.setDdns(link, name) }
            val after = readPage(key)
            val stored = after.valueOrNull()
            if (stored != null) _state.update { it.with(stored) }
            val isStored = stored?.ddns?.name.equals(name, ignoreCase = true)
            // The name it had before proves nothing when AdGuard refused it now.
            val isNew = now.device.ddnsId == null || (now.ddns != null && !now.ddns.name.equals(name, ignoreCase = true))
            when {
                isStored && (result is ApiResult.Success || isNew) -> _state.update { it.copy(working = null, ddnsForm = null, notice = AdGuardLinkNotice.DdnsSet(name)) }
                result is ApiResult.ServerFailure || result.wasNeverSent() -> formFailed(result)
                // It has a name now; only which one couldn't be read.
                stored?.device?.ddnsId != null && stored.ddns == null -> _state.update { it.copy(working = null, ddnsForm = null, notice = AdGuardLinkNotice.NotConfirmed) }
                else -> unsure(after)
            }
        }
    }

    private fun formFailed(result: ApiResult<*>) {
        val error = when {
            result.isDdnsNameRefused() -> AdGuardDdnsError.Refused
            else -> when (result.linkError()) {
                AdGuardSettingWriteError.Offline -> AdGuardDdnsError.Offline
                AdGuardSettingWriteError.TooManyRequests -> AdGuardDdnsError.TooManyRequests
                else -> AdGuardDdnsError.Unknown
            }
        }
        formFailed(error)
    }

    /** In the dialog, or as a message when the user left the page meanwhile: the dialog mustn't wait there for the next visit. */
    private fun formFailed(error: AdGuardDdnsError) = _state.update {
        val form = it.ddnsForm
        if (form != null) it.copy(working = null, ddnsForm = form.copy(submitting = false, error = error)) else it.copy(working = null, notice = error.notice())
    }

    private fun AdGuardDdnsError.notice(): AdGuardLinkNotice = when (this) {
        AdGuardDdnsError.Invalid, AdGuardDdnsError.Refused -> AdGuardLinkNotice.DdnsRefused
        AdGuardDdnsError.Offline -> AdGuardLinkNotice.Failed(AdGuardSettingWriteError.Offline)
        AdGuardDdnsError.TooManyRequests -> AdGuardLinkNotice.Failed(AdGuardSettingWriteError.TooManyRequests)
        AdGuardDdnsError.Unknown -> AdGuardLinkNotice.Failed(AdGuardSettingWriteError.Unknown)
    }

    private fun updateForm(change: (AdGuardDdnsForm) -> AdGuardDdnsForm) = _state.update { it.copy(ddnsForm = it.ddnsForm?.let(change)) }

    /** "Fetch IP address": AdGuard looks the name up now. That it did is seen by the new time it gives at once [live 2027-01-01]. */
    fun updateDdns() {
        val before = _state.value.ddns?.updatedMillis
        change(AdGuardLinkAction.UpdateDdns, { calls.updateDdns(it.account, it.deviceId) }) { page, result ->
            val ddns = page.ddns
            when {
                result !is ApiResult.Success || ddns == null -> null
                ddns.failed -> AdGuardLinkNotice.DdnsNotUpdated
                else -> AdGuardLinkNotice.DdnsUpdated.takeIf { ddns.updatedMillis != null && ddns.updatedMillis != before }
            }
        }
    }

    // --- changing ---

    fun consumeNotice() = _state.update { it.copy(notice = null) }

    /**
     * The user went back while the app was still looking, or without answering: nothing was sent, and nothing will be. A change that is on its way
     * goes on.
     */
    fun pageLeft() {
        _state.update { it.copy(question = null, ddnsForm = null) }
        if (_state.value.working == null || sent) return
        changeJob?.cancel()
        _state.update { it.copy(working = null) }
    }

    private fun begin(action: AdGuardLinkAction, keepForm: Boolean = false, block: suspend (Key) -> Unit) {
        val key = loadedFor ?: return
        val shown = _state.value
        if (shown.working != null || shown.device == null) return
        // Its answer may be from before the change.
        readJob?.cancel()
        sent = false
        _state.update {
            it.copy(
                working = action, question = null, notice = null, loading = false, refreshing = false,
                ddnsForm = it.ddnsForm?.takeIf { keepForm }?.copy(submitting = true, error = null),
            )
        }
        changeJob = viewModelScope.launch { block(key) }
    }

    private fun done(notice: AdGuardLinkNotice?) = _state.update { it.copy(working = null, notice = notice) }

    private fun change(action: AdGuardLinkAction, call: suspend (Key) -> ApiResult<Unit>, happened: (Page, ApiResult<Unit>) -> AdGuardLinkNotice?) =
        begin(action) { key -> send(key, { call(key) }, happened) }

    /**
     * Once sent, a change is finished, also when the user opens another device or account meanwhile: cancelled half-way, nobody would know whether AdGuard
     * got it. Only what comes after it is dropped then, for it belongs to a page that is gone.
     * https://kotlinlang.org/docs/cancellation-and-timeouts.html#run-non-cancellable-block
     */
    private suspend fun sendWhole(call: suspend () -> ApiResult<Unit>): ApiResult<Unit> {
        sent = true
        val result = withContext(NonCancellable) { call() }
        currentCoroutineContext().ensureActive()
        return result
    }

    /** @param happened what to say when the page, read again, shows that it worked; `null` when it doesn't. */
    private suspend fun send(key: Key, call: suspend () -> ApiResult<Unit>, happened: (Page, ApiResult<Unit>) -> AdGuardLinkNotice?) {
        val result = sendWhole(call)
        val after = readPage(key)
        val page = after.valueOrNull()
        when {
            page != null -> {
                _state.update { it.with(page) }
                done(happened(page, result) ?: result.failure())
            }
            result.wasNeverSent() -> done(AdGuardLinkNotice.Failed(AdGuardSettingWriteError.Offline))
            else -> unsure(after)
        }
    }

    /** It may have happened or not: the page asks again instead of showing one of the two. */
    private fun unsure(read: ApiResult<Page>) {
        _state.update { it.copy(device = null, working = null, ddnsForm = null, error = read.loadError() ?: AdGuardLoadError.Unknown) }
        if (read.adGuardProblem() == AdGuardProblem.NotFound) show(read)
    }

    private fun ApiResult<Unit>.failure(): AdGuardLinkNotice =
        if (_state.value.working == AdGuardLinkAction.Link && this is ApiResult.ServerFailure && status == 400) {
            AdGuardLinkNotice.Refused
        } else {
            AdGuardLinkNotice.Failed(linkError())
        }

    /** No plan limits how often one links, so a bare 429 isn't one here; and "no longer exists" is said only of what was read. */
    private fun ApiResult<*>.linkError(): AdGuardSettingWriteError = when (adGuardProblem()) {
        AdGuardProblem.Offline -> AdGuardSettingWriteError.Offline
        AdGuardProblem.TooManyRequests, is AdGuardProblem.LimitReached -> AdGuardSettingWriteError.TooManyRequests
        AdGuardProblem.Expired, AdGuardProblem.Forbidden, AdGuardProblem.PlanRequired, AdGuardProblem.NotFound,
        is AdGuardProblem.Invalid, AdGuardProblem.Unknown, null -> AdGuardSettingWriteError.Unknown
    }

    /** A private call that is refused doesn't mean that the account is signed out (CLAUDE.md §11), and signing in again wouldn't help. */
    private fun ApiResult<*>.loadError(): AdGuardLoadError? = when {
        this is ApiResult.Success -> null
        settingsLoadError() == AdGuardLoadError.Offline -> AdGuardLoadError.Offline
        else -> AdGuardLoadError.Unknown
    }

    private fun <T> ApiResult<T>.valueOrNull(): T? = (this as? ApiResult.Success)?.value

    /** Forget everything of the previous device or account; what is on its way for it is dropped with its coroutine. */
    private fun reset() {
        readJob?.cancel()
        changeJob?.cancel()
        loadedFor = null
        _state.value = AdGuardLinkedIpUiState()
    }

    /** The website's own calls, which refuse an API key. */
    private fun Account?.key(): AccountId? = this?.takeIf { it.service == DnsService.ADGUARD && it.signedIn && it.hasAdGuardWebApi }?.id

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "AdGuardLinkedIpViewModel needs the Application"
                }
                AdGuardLinkedIpViewModel(AccountRepositories.getInstance(application), productionLinkedIpCalls(), AndroidPhoneNetworkSource(application))
            }
        }
    }
}
