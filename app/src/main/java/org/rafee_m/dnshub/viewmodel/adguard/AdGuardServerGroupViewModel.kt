package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.adguard.account.AdGuardServer
import org.rafee_m.dnshub.data.adguard.account.allServers
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBooleanSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.data.adguard.settings.filtersNothing
import org.rafee_m.dnshub.data.adguard.settings.hasCustomListOn
import org.rafee_m.dnshub.data.network.ADGUARD_API_HOST
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessRisk
import org.rafee_m.dnshub.domain.adguard.AdGuardChosenServer
import org.rafee_m.dnshub.domain.adguard.AdGuardExceptionOffer
import org.rafee_m.dnshub.domain.adguard.AdGuardOnOf
import org.rafee_m.dnshub.domain.adguard.AdGuardServerGate
import org.rafee_m.dnshub.domain.adguard.accessOnRisk
import org.rafee_m.dnshub.domain.adguard.adGuardRulesOnOf
import org.rafee_m.dnshub.domain.adguard.exceptionOffer
import org.rafee_m.dnshub.domain.adguard.parentalOnRisk
import org.rafee_m.dnshub.domain.adguard.userRulesOnRisk
import org.rafee_m.dnshub.domain.adguard.userRulesRisk

/**
 * The question before a page goes on whose entries would lock this phone or the app out, or User rules go off with the one that keeps AdGuard open.
 *
 * @param on what the switch was asked to do.
 * @param risk `null`: they couldn't be read, so they may.
 * @param byCategory it is the blocked category "Software" and nothing else.
 * @param ownList it is about one of the account's own blocklists, which nobody can look into: what the question can offer.
 */
data class AdGuardLockoutQuestion(
    val setting: AdGuardBooleanSetting,
    val risk: AdGuardAccessRisk?,
    val byCategory: Boolean = false,
    val ownList: AdGuardExceptionOffer? = null,
    val on: Boolean = true,
)

/** A one-off message; a change that failed is the page's own notice. */
sealed interface AdGuardServerGroupMessage {
    /** With "Undo". */
    data class SwitchedOff(val setting: AdGuardBooleanSetting) : AdGuardServerGroupMessage

    /** The server being configured was deleted elsewhere; the app configures the default one now. */
    data class ChosenGone(val nowConfigured: String) : AdGuardServerGroupMessage
}

/**
 * @param page the shared settings-page state: which switch stands where, what is being saved, a change that failed. Its load error is
 *   not for Settings, which has to work offline: the rows then look as they do without this state.
 * @param devices of the server being configured; like the two numbers `null` while it isn't known.
 * @param looking a page about to go on, while its entries are read.
 * @param filtersNothing every page that filters is off or empty, so the server's protection does nothing.
 */
data class AdGuardServerGroupUiState(
    val page: AdGuardSettingsPageUiState = AdGuardSettingsPageUiState(),
    val devices: Int? = null,
    val blocklists: AdGuardOnOf? = null,
    val userRules: AdGuardOnOf? = null,
    val filtersNothing: Boolean = false,
    val looking: AdGuardBooleanSetting? = null,
    val asking: AdGuardLockoutQuestion? = null,
    val message: AdGuardServerGroupMessage? = null,
) {
    /** Where a page's switch stands, a change under way included; `null` = no switch, because AdGuard hasn't said. */
    fun isOn(setting: AdGuardBooleanSetting): Boolean? = if (setting == looking) true else page.values[setting.id]

    /** One change at a time, and none while the page starts again after an error: it would be ignored without a word. */
    val canSwitch: Boolean get() = page.saving == null && !page.loading && looking == null
}

/**
 * The AdGuard server's rows on the Settings tab (plan 2026-12-26-adguard-server-group, Task 4; the website's *Server settings* page).
 *
 * One more [AdGuardServerSettingsPage]: its rows are the switches of the five pages, its catalog the account's servers, which have the
 * number of devices (the settings don't). Both are read each time the group appears, so it shows what was changed on a page just left.
 *
 * Switching User rules, Access or Blocklists **on** can wake entries that lock this phone or the app out. So AdGuard is asked for them at that moment
 * (what the rows show may be from before the user added one), and then the user, for *Undo* as well. Switching off happens at once and can
 * be undone; only User rules ask when they hold the exception for AdGuard's own address.
 *
 * @param cpu where the rules are counted: there can be thousands.
 */
class AdGuardServerGroupViewModel(
    private val accounts: AccountRepository,
    private val calls: AdGuardServerSettingsCalls,
    private val readServers: suspend (AccountId) -> ApiResult<List<AdGuardServer>>,
    private val readGate: suspend (account: AccountId, serverId: String, website: Boolean) -> ApiResult<AdGuardServerGate?>,
    private val writes: AdGuardServerWrites,
    private val apiHost: String,
    cpu: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val page = AdGuardServerSettingsPage(viewModelScope, AdGuardSettingRegistry.pageSwitches, accounts, calls, writes, ::servers)

    private data class Talk(
        val looking: AdGuardBooleanSetting? = null,
        val asking: AdGuardLockoutQuestion? = null,
        val message: AdGuardServerGroupMessage? = null,
    )

    private var lookJob: Job? = null

    private val talk = MutableStateFlow(Talk())

    // Apart from the rest, so that a tapped switch moves at once however many rules there are.
    private val userRules = page.state.map { it.settings?.userRules?.rules }.distinctUntilChanged().map { it?.let(::adGuardRulesOnOf) }.flowOn(cpu)

    val state: StateFlow<AdGuardServerGroupUiState> = combine(page.state, page.catalog, userRules, talk) { page, servers, rules, talk ->
        val server = servers?.firstOrNull { it.id == page.account?.profileId }
        AdGuardServerGroupUiState(
            page = page,
            devices = server?.devicesCount,
            blocklists = page.settings?.filterLists?.lists?.let { lists -> AdGuardOnOf(lists.count { it.enabled }, lists.size) },
            userRules = rules.takeIf { page.settings != null },
            // Not from settings that may be older than the switches beside them.
            filtersNothing = !page.outdated && page.settings?.filtersNothing(server?.customLists.orEmpty()) == true,
            looking = talk.looking,
            asking = talk.asking,
            // Switched on again elsewhere: then the message isn't true, and its "Undo" would undo nothing.
            message = talk.message.takeUnless { it is AdGuardServerGroupMessage.SwitchedOff && page.values[it.setting.id] != false },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AdGuardServerGroupUiState())

    private var shownServer: Pair<AccountId?, String?>? = null

    /** Called when the group appears, and when another server or account is configured. */
    fun open() {
        page.open()
        val server = page.state.value.account.let { it?.id to it?.profileId }
        if (shownServer != null && shownServer != server) {
            lookJob?.cancel()
            // The question and "Undo" are about the server before; that it is gone is what the user has to hear now.
            talk.update { Talk(message = it.message as? AdGuardServerGroupMessage.ChosenGone) }
        }
        shownServer = server
    }

    /** Switches a whole page on or off, or asks first. */
    fun set(setting: AdGuardBooleanSetting, on: Boolean) {
        val shown = page.state.value
        if (shown.saving != null || shown.loading || talk.value.looking != null || shown.values[setting.id] != !on) return
        talk.update { Talk() }
        when {
            on && setting == AdGuardSettingRegistry.filterListsEnabled -> lookAtOwnLists()
            on && mayCutOff(setting) -> lookFirst(setting)
            !on && setting == AdGuardSettingRegistry.userRulesEnabled && holdsException() ->
                talk.update { Talk(asking = AdGuardLockoutQuestion(setting, AdGuardAccessRisk.ExceptionGoes, on = false)) }
            else -> send(setting, on)
        }
    }

    /** Judged by the rules last read, as the User rules page judges its own switch. */
    private fun holdsException(): Boolean =
        page.state.value.settings?.userRules?.rules?.let { userRulesRisk(true, it, false, it, apiHost) } == AdGuardAccessRisk.ExceptionGoes

    /** Security holds nothing that could block AdGuard's address, and an API key can't see the categories: a look would tell nothing. */
    private fun mayCutOff(setting: AdGuardBooleanSetting): Boolean = when (setting) {
        AdGuardSettingRegistry.accessEnabled, AdGuardSettingRegistry.userRulesEnabled -> true
        AdGuardSettingRegistry.parentalEnabled -> page.state.value.account?.hasAdGuardWebApi == true
        else -> false
    }

    private fun lookFirst(setting: AdGuardBooleanSetting) {
        val account = page.state.value.account ?: return
        val serverId = account.profileId ?: return
        talk.update { Talk(looking = setting) }
        lookJob = viewModelScope.launch {
            // Under the lock: an entry may be being saved on a page just left.
            val parental = setting == AdGuardSettingRegistry.parentalEnabled
            val read = writes.run(account.id, serverId) { readGate(account.id, serverId, parental) }
            val gate = (read as? ApiResult.Success)?.value
            val risk = when (setting) {
                AdGuardSettingRegistry.accessEnabled -> accessOnRisk(gate, apiHost)
                AdGuardSettingRegistry.parentalEnabled -> parentalOnRisk(gate, apiHost)
                else -> userRulesOnRisk(gate, apiHost)
            }
            val certain = gate != null && !(parental && gate.softwareBlocked == null)
            // Without any connection the change can't be sent either, and says so.
            val asks = risk != null && !read.wasNeverSent()
            talk.update { Talk(asking = if (asks) AdGuardLockoutQuestion(setting, risk.takeIf { certain }, byCategory = parental && certain) else null) }
            if (!asks) send(setting, on = true)
        }
    }

    /** Blocklists going on wake the account's own lists too, and what is in those nobody can say. */
    private fun lookAtOwnLists() {
        val account = page.state.value.account ?: return
        val serverId = account.profileId ?: return
        val setting = AdGuardSettingRegistry.filterListsEnabled
        talk.update { Talk(looking = setting) }
        lookJob = viewModelScope.launch {
            val read = writes.run(account.id, serverId) { readGate(account.id, serverId, false) }
            val gate = (read as? ApiResult.Success)?.value
            // A read that failed says nothing about own lists; what the rows were drawn from does.
            val usesOwnList = gate?.customListOn ?: (page.state.value.settings?.hasCustomListOn == true)
            val offer = if (usesOwnList && !read.wasNeverSent()) exceptionOffer(gate, apiHost) else null
            talk.update { Talk(asking = offer?.let { AdGuardLockoutQuestion(setting, risk = null, ownList = it) }) }
            if (offer == null) send(setting, on = true)
        }
    }

    /** @param withException for own blocklists: add the rule that keeps AdGuard open first, and switch on only once it is there. */
    fun confirm(withException: Boolean = false) {
        val asked = talk.value.asking ?: return
        // The page couldn't take the change now: the question stays, instead of going without a word.
        if (page.state.value.let { it.loading || it.saving != null }) return
        dismiss()
        if (!withException) return send(asked.setting, asked.on)
        talk.update { it.copy(looking = asked.setting) }
        page.keepAdGuardOpen(
            apiHost,
            then = {
                talk.update { it.copy(looking = null) }
                send(asked.setting, on = true)
            },
            otherwise = { talk.update { it.copy(looking = null) } },
        )
    }

    fun dismiss() = talk.update { it.copy(asking = null) }

    /** Switches the page of the message on again; that may need the question too. */
    fun undo() {
        val done = talk.value.message as? AdGuardServerGroupMessage.SwitchedOff ?: return
        consumeMessage()
        set(done.setting, on = true)
    }

    fun consumeMessage() = talk.update { it.copy(message = null) }

    /** After a change that failed was reported. */
    fun consumeNotice() = page.consumeNotice()

    private fun send(setting: AdGuardBooleanSetting, on: Boolean) = page.set(setting, on) { applied ->
        if (applied && !on) talk.update { it.copy(message = AdGuardServerGroupMessage.SwitchedOff(setting)) }
    }

    /** The account's servers; if the one being configured isn't among them any more, the default one is configured instead. */
    private suspend fun servers(id: AccountId): ApiResult<List<AdGuardServer>> {
        val atStart = accounts.chosenServer(id)
        val result = readServers(id)
        if (result is ApiResult.Success) {
            // The change and its message belong together: choosing another server ends this read, and nobody would learn why.
            withContext(NonCancellable) {
                val gone = accounts.checkChosenServer(id, atStart, result.value) as? AdGuardChosenServer.Gone
                if (gone != null) talk.update { Talk(message = AdGuardServerGroupMessage.ChosenGone(gone.fallbackName)) }
            }
        }
        return result
    }

    companion object {
        val factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application = requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "AdGuardServerGroupViewModel needs the Application"
                }
                AdGuardServerGroupViewModel(
                    accounts = AccountRepositories.getInstance(application),
                    calls = productionSettingsCalls(),
                    readServers = { ApiClient.adGuardApiFor(it).allServers() },
                    readGate = ::productionGate,
                    writes = ApiClient.adGuardServerWrites,
                    apiHost = ADGUARD_API_HOST,
                )
            }
        }
    }
}
