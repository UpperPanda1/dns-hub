package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.AdGuardSecretAddress
import org.rafee_m.dnshub.data.adguard.device.appleProfile
import org.rafee_m.dnshub.data.adguard.device.appleProfileLink
import org.rafee_m.dnshub.data.adguard.device.deviceDetail
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardAppleProfile
import org.rafee_m.dnshub.domain.adguard.AdGuardProblem
import org.rafee_m.dnshub.domain.adguard.AdGuardProfileAdded
import org.rafee_m.dnshub.domain.adguard.AdGuardProfileEntryError
import org.rafee_m.dnshub.domain.adguard.AdGuardProfileList
import org.rafee_m.dnshub.domain.adguard.AdGuardProfileProtocol
import org.rafee_m.dnshub.domain.adguard.adGuardProblem
import org.rafee_m.dnshub.domain.adguard.addProfileEntries

/** The AdGuard calls behind a device's profile, for one stored account (production: `ApiClient.adGuardApiFor`). */
interface AdGuardProfileCalls {
    suspend fun device(account: AccountId, deviceId: String): ApiResult<AdGuardDevice>
    suspend fun file(account: AccountId, deviceId: String, profile: AdGuardAppleProfile): ApiResult<ByteArray>

    /** Password sign-ins only. */
    suspend fun link(account: AccountId, deviceId: String, profile: AdGuardAppleProfile): ApiResult<AdGuardSecretAddress>
}

enum class AdGuardProfileWork { File, Link }

/** What the page has to open once: Android's "Save as" or its share sheet. */
sealed interface AdGuardProfileReady {
    /** The profile is there **before** the user chooses a place, so a failed read leaves no empty file behind. */
    data object AskWhere : AdGuardProfileReady
    data class Share(val link: AdGuardSecretAddress) : AdGuardProfileReady
}

/** The open dialog: a new entry, or [replacing] one that is there. */
data class AdGuardProfileEntry(
    val list: AdGuardProfileList,
    val replacing: String? = null,
    val text: String = replacing.orEmpty(),
    val error: AdGuardProfileEntryError? = null,
    /** Which of several domains is wrong. */
    val wrong: String? = null,
) {
    /** A Wi-Fi name is personal. */
    override fun toString(): String = "AdGuardProfileEntry($list, $error)"
}

sealed interface AdGuardProfileNotice {
    data object Saved : AdGuardProfileNotice
    data object NotSaved : AdGuardProfileNotice

    /** More exceptions than fit into AdGuard's file call; the link has no such limit. */
    data object TooManyExceptions : AdGuardProfileNotice
    data class Failed(val error: AdGuardSettingWriteError) : AdGuardProfileNotice
}

data class AdGuardProfileUiState(
    val account: Account? = null,
    val device: AdGuardDevice? = null,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: AdGuardLoadError? = null,
    val gone: Boolean = false,
    val profile: AdGuardAppleProfile = AdGuardAppleProfile(),
    val entry: AdGuardProfileEntry? = null,
    val working: AdGuardProfileWork? = null,
    val ready: AdGuardProfileReady? = null,
    val notice: AdGuardProfileNotice? = null,
) {
    /** "Deny other protocols" is on: the profile's address isn't recognized then, and the device would be online unfiltered. */
    val closed: Boolean get() = device?.dohPasswordOnly == true
    val canShare: Boolean get() = account?.hasAdGuardWebApi == true
}

/**
 * A device → *Profile for Apple devices* (plan 2027-01-01-profile-options-and-start, Task W3): the website's "Download profile", "Copy profile link" and
 * "Profile constructor" in one page.
 *
 * What is chosen stays while the app runs and the device is the same, so that a second profile, or a corrected one, needn't be entered again. AdGuard doesn't
 * keep it either.
 */
class AdGuardProfileViewModel(
    private val accounts: AccountRepository,
    private val calls: AdGuardProfileCalls,
    private val files: AdGuardDocuments,
) : ViewModel() {

    private val _state = MutableStateFlow(AdGuardProfileUiState())
    val state: StateFlow<AdGuardProfileUiState> = _state.asStateFlow()

    private data class Key(val account: AccountId, val deviceId: String)

    private var loadedFor: Key? = null
    private var readJob: Job? = null
    private var workJob: Job? = null
    private var file: ByteArray? = null

    init {
        viewModelScope.launch { accounts.active.collect { active -> if (loadedFor != null && active.key() != loadedFor?.account) reset() } }
    }

    /** Called when the page appears. The device is read again each time: "Deny other protocols" may be on since. */
    fun open(deviceId: String) {
        val account = accounts.active.value
        val key = account.key()?.let { Key(it, deviceId) }
        if (key != loadedFor) reset()
        loadedFor = key
        _state.update { it.copy(account = account.takeIf { key != null }) }
        if (key != null) read(key)
    }

    fun refresh() {
        val key = loadedFor ?: return
        _state.update { it.copy(refreshing = it.device != null) }
        read(key)
    }

    private fun read(key: Key) {
        readJob?.cancel()
        _state.update { it.copy(loading = it.device == null, error = null, gone = false) }
        readJob = viewModelScope.launch {
            val result = calls.device(key.account, key.deviceId)
            _state.update {
                when {
                    result is ApiResult.Success -> it.copy(device = result.value, loading = false, refreshing = false)
                    result.adGuardProblem() == AdGuardProblem.NotFound -> AdGuardProfileUiState(account = it.account, gone = true)
                    else -> it.copy(loading = false, refreshing = false, error = result.settingsLoadError())
                }
            }
        }
    }

    // --- what the profile says ---

    fun setProtocol(protocol: AdGuardProfileProtocol) = edit { it.copy(protocol = protocol) }

    fun remove(list: AdGuardProfileList, entry: String) = edit { it.with(list, it.entries(list) - entry) }

    /** Not while a profile is on its way: it would say something else than the page then. */
    private fun edit(change: (AdGuardAppleProfile) -> AdGuardAppleProfile) =
        _state.update { if (it.working != null) it else it.copy(profile = change(it.profile)) }

    /** @param replacing the entry to correct; `null` adds one. */
    fun startEntry(list: AdGuardProfileList, replacing: String? = null) =
        _state.update { if (it.working != null) it else it.copy(entry = AdGuardProfileEntry(list, replacing)) }

    fun setEntry(text: String) = _state.update { it.copy(entry = it.entry?.copy(text = text, error = null, wrong = null)) }

    fun dismissEntry() = _state.update { it.copy(entry = null) }

    fun confirmEntry() = _state.update { state ->
        val entry = state.entry ?: return@update state
        when (val added = addProfileEntries(entry.list, entry.text, state.profile.entries(entry.list) - setOfNotNull(entry.replacing))) {
            is AdGuardProfileAdded.All -> state.copy(entry = null, profile = state.profile.with(entry.list, added.entries))
            is AdGuardProfileAdded.Refused -> state.copy(entry = entry.copy(error = added.error, wrong = added.entry))
        }
    }

    // --- the file and the link ---

    fun createFile() = work(AdGuardProfileWork.File) { key, profile ->
        val result = calls.file(key.account, key.deviceId, profile)
        file = (result as? ApiResult.Success)?.value
        finish(result, AdGuardProfileReady.AskWhere)
    }

    fun createLink() {
        if (!_state.value.canShare) return
        work(AdGuardProfileWork.Link) { key, profile ->
            val result = calls.link(key.account, key.deviceId, profile)
            finish(result, (result as? ApiResult.Success)?.value?.let(AdGuardProfileReady::Share))
        }
    }

    private fun work(what: AdGuardProfileWork, block: suspend (Key, AdGuardAppleProfile) -> Unit) {
        val key = loadedFor ?: return
        val shown = _state.value
        if (shown.working != null || shown.ready != null || shown.device == null || shown.closed) return
        _state.update { it.copy(working = what, notice = null) }
        workJob = viewModelScope.launch { block(key, shown.profile) }
    }

    private fun finish(result: ApiResult<*>, ready: AdGuardProfileReady?) = _state.update {
        if (result is ApiResult.Success) it.copy(working = null, ready = ready) else it.copy(working = null, notice = result.problemNotice())
    }

    private fun ApiResult<*>.problemNotice(): AdGuardProfileNotice =
        if (this is ApiResult.ServerFailure && status == URI_TOO_LONG) AdGuardProfileNotice.TooManyExceptions else AdGuardProfileNotice.Failed(settingsWriteError())

    /** After the page has opened "Save as" or the share sheet: not a second time after turning the phone. */
    fun readyHandled() = _state.update { it.copy(ready = null) }

    /** @param destination `null` when the user went back without choosing a place. */
    fun saveFile(destination: String?) {
        val bytes = file
        file = null
        if (destination == null) return
        viewModelScope.launch {
            val saved = bytes != null && files.write(destination, bytes)
            if (!saved) files.discard(destination)
            _state.update { it.copy(notice = if (saved) AdGuardProfileNotice.Saved else AdGuardProfileNotice.NotSaved) }
        }
    }

    fun consumeNotice() = _state.update { it.copy(notice = null) }

    /** The user went away: what is still on its way must not open anything when they come back later. */
    fun pageLeft() {
        workJob?.cancel()
        file = null
        _state.update { it.copy(working = null, ready = null, entry = null) }
    }

    private fun reset() {
        readJob?.cancel()
        workJob?.cancel()
        file = null
        loadedFor = null
        _state.value = AdGuardProfileUiState()
    }

    private fun Account?.key(): AccountId? = this?.takeIf { it.service == DnsService.ADGUARD && it.signedIn }?.id

    companion object {
        private const val URI_TOO_LONG = 414

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "AdGuardProfileViewModel needs the Application"
                }
                AdGuardProfileViewModel(AccountRepositories.getInstance(application), productionProfileCalls(), AndroidAdGuardDocuments(application))
            }
        }
    }
}

private fun productionProfileCalls() = object : AdGuardProfileCalls {
    override suspend fun device(account: AccountId, deviceId: String): ApiResult<AdGuardDevice> =
        when (val result = ApiClient.adGuardApiFor(account).deviceDetail(deviceId)) {
            is ApiResult.Success -> ApiResult.Success(result.value.device, result.status)
            is ApiResult.ServerFailure -> result
            is ApiResult.NetworkFailure -> result
            is ApiResult.SerializationFailure -> result
        }

    override suspend fun file(account: AccountId, deviceId: String, profile: AdGuardAppleProfile) =
        ApiClient.adGuardApiFor(account).appleProfile(deviceId, profile)

    override suspend fun link(account: AccountId, deviceId: String, profile: AdGuardAppleProfile) =
        ApiClient.adGuardWebApiFor(account).appleProfileLink(deviceId, profile)
}
