package org.rafee_m.dnshub.viewmodel

import android.app.Application
import android.app.StatusBarManager
import android.content.ComponentName
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.AppRuntimeRepositories
import org.rafee_m.dnshub.data.DnsRepository
import org.rafee_m.dnshub.data.dns.DnsConfigurationResult
import org.rafee_m.dnshub.data.dns.DnsDisableBehavior
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.data.nextdns.api.NextDnsProfile
import org.rafee_m.dnshub.data.nextdns.auth.NextDnsManagementSession
import org.rafee_m.dnshub.data.nextdns.auth.NextDnsSessionManager
import org.rafee_m.dnshub.data.nextdns.profile.DEFAULT_NEXTDNS_DEVICE_NAME
import org.rafee_m.dnshub.data.nextdns.profile.NextDnsProfileRepository
import org.rafee_m.dnshub.data.nextdns.resources.NextDnsResourceSpec
import org.rafee_m.dnshub.data.provider.DnsProviderSelection
import org.rafee_m.dnshub.data.provider.isNextDns
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.account.PhoneAccountChoice
import org.rafee_m.dnshub.domain.account.isMade
import org.rafee_m.dnshub.domain.nextdns.PhoneProfileUse
import org.rafee_m.dnshub.domain.nextdns.phoneProfileUse
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.nextdns.ProfileCapabilities
import org.rafee_m.dnshub.domain.nextdns.ProfileRole
import org.rafee_m.dnshub.domain.nextdns.capabilities
import org.rafee_m.dnshub.domain.nextdns.profileRoleFromWire
import org.rafee_m.dnshub.viewmodel.nextdns.NextDnsPhoneProfile
import org.rafee_m.dnshub.viewmodel.nextdns.ProfileListActions
import org.rafee_m.dnshub.viewmodel.nextdns.ProfileListCalls
import org.rafee_m.dnshub.viewmodel.nextdns.ProfileListChange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.rafee_m.dnshub.data.account.AccountRepositories
import kotlinx.coroutines.yield
import org.rafee_m.dnshub.domain.adguard.AdGuardCheckWay

data class ProfileSessionState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val profiles: List<NextDnsProfile> = emptyList(),
    /** The locally configured profile, available even before the profile list can be refreshed. */
    val selectedProfileId: String? = null,
    val selected: NextDnsProfile? = null,
    val capabilities: ProfileCapabilities = ProfileRole.Unknown.capabilities(),
    val logsRevision: Long = 0,
    val error: ApiResult<*>? = null,
)

/**
 * The profile session right after another account became active: nothing of the old account's profiles is kept,
 * the logs reload ([ProfileSessionState.logsRevision]), and `loading` stays false until a load really starts
 * (`refreshProfileSession` sets it; for a signed-out account none starts, and a spinner would never stop).
 */
internal fun profileSessionAfterAccountSwitch(
    previous: ProfileSessionState,
    selectedProfileId: String?,
): ProfileSessionState = ProfileSessionState(
    loading = false,
    selectedProfileId = selectedProfileId,
    logsRevision = previous.logsRevision + 1,
)

class SettingsViewModel(application: Application) : AndroidViewModel(application) {

    enum class Page {
        MAIN,
        ACTIVATION,
        NOTIFICATIONS,
        WIFI_RULES,
        PROVIDERS,
        ACCOUNTS,
        ACCOUNT_ORDER,
        ACCOUNT_SETTINGS,
        SETUP,
        SECURITY,
        PRIVACY,
        PARENTAL_CONTROL,
        SETTINGS_PAGE,
        GENERIC_LIST,
        LANGUAGE,
        APPEARANCE,
        ADGUARD_ACCOUNT,
        ADGUARD_TIMEZONE,
        ADGUARD_SERVERS,
        ADGUARD_DEVICES,
        ADGUARD_DEVICE,
        ADGUARD_LINKED_IP,
        ADGUARD_PROFILE,
        ADGUARD_SECURITY,
        ADGUARD_BLOCKLISTS,
        ADGUARD_BLOCKLIST_CATALOG,
        ADGUARD_USER_RULES,
        ADGUARD_USER_RULES_EDITOR,
        ADGUARD_CHECK_DOMAIN,
        ADGUARD_ACCESS,
        ADGUARD_ADVANCED,
        ADGUARD_SERVER_ACTIONS,
        ADGUARD_PARENTAL,
        ADGUARD_PARENTAL_SERVICES,
        ADGUARD_PARENTAL_CATEGORIES,
        ADGUARD_PARENTAL_SCHEDULE,
    }

    private val repository = DnsRepository(application)
    private val profileRepository = NextDnsProfileRepository(application)
    private val nextDnsSessionManager = NextDnsSessionManager.getInstance(application)

    private val profileListActions = ProfileListActions(
        accounts = AccountRepositories.getInstance(application),
        calls = object : ProfileListCalls {
            override suspend fun profiles(account: AccountId) = repositoryFor(account).profiles()
            override suspend fun create(account: AccountId, name: String) = repositoryFor(account).createProfile(name)

            /** Its requests use [account]'s key, whichever account is active when they are sent. */
            private fun repositoryFor(account: AccountId) =
                NextDnsProfileRepository(application, { ApiClient.nextDnsApiFor(account) }, accountId = account)
        },
        phone = object : NextDnsPhoneProfile {
            override fun usesNextDns() = repository.currentSelection().isNextDns()
            override fun savedProfileId() = profileRepository.privateDnsProfileId()
            override suspend fun moveTo(profileId: String?) {
                if (profileId == null) {
                    profileRepository.clearPhoneProfile()
                } else {
                    profileRepository.useOnThisPhone(profileId, profileRepository.deviceName())
                }
            }

            override fun saveOnly(profileId: String?) =
                profileRepository.saveProfileHostname(profileId, profileRepository.deviceName())
        },
    )

    private val _profileSessionState = MutableStateFlow(
        ProfileSessionState(
            selectedProfileId = profileRepository.currentProfileId(),
        )
    )
    val profileSessionState = _profileSessionState.asStateFlow()
    private var profileLoadGeneration = 0L

    init {
        viewModelScope.launch {
            // Several accounts: when another account becomes active (Change Account, signing out of one), forget
            // the old account's profiles and load the new one's. Keyed on the id only: choosing a profile within
            // the same account is already handled by setProfile. drop(1): the first value is the account the
            // ViewModel started with.
            AccountRepositories.getInstance(application).active
                .map { it?.id }
                .distinctUntilChanged()
                .drop(1)
                .collect { onActiveAccountChanged() }
        }
        viewModelScope.launch {
            // Defer the first StateFlow emission until all ViewModel properties are initialized.
            yield()
            nextDnsSessionManager.state.collect { session ->
                if (session == NextDnsManagementSession.Expired) {
                    profileLoadGeneration++
                    invalidateProfileScopedState()
                    email = null
                    // Away from the pages of that account. The list of accounts isn't one: a signed-out account was just chosen there.
                    if (_page.value != Page.ACCOUNTS) setPage(Page.MAIN)
                    val previous = _profileSessionState.value
                    _profileSessionState.value = previous.copy(
                        loading = false,
                        profiles = emptyList(),
                        selected = null,
                        capabilities = ProfileRole.Unknown.capabilities(),
                        error = ApiResult.ServerFailure(
                            status = 401,
                            problems = emptyList(),
                        ),
                    )
                }
            }
        }
    }

    fun refreshProfileSession(force: Boolean = false) {
        if (nextDnsSessionManager.state.value != NextDnsManagementSession.Active) return
        val generation = ++profileLoadGeneration
        val previous = _profileSessionState.value
        val selectedProfileId = profileRepository.currentProfileId()
        val selected = previous.selected?.takeIf { it.id == selectedProfileId }
        val profileChanged = previous.selectedProfileId != selectedProfileId
        if (profileChanged) {
            invalidateProfileScopedState()
            if (_page.value == Page.GENERIC_LIST) {
                setPage(Page.MAIN)
            }
        }
        _profileSessionState.value = previous.copy(
            loading = previous.profiles.isEmpty(),
            refreshing = force && previous.profiles.isNotEmpty(),
            selectedProfileId = selectedProfileId,
            selected = selected,
            capabilities = profileRoleFromWire(selected?.role).capabilities(),
            logsRevision = previous.logsRevision + if (profileChanged) 1 else 0,
            error = null,
        )
        viewModelScope.launch {
            val result = profileRepository.profiles()
            if (generation != profileLoadGeneration) return@launch
            when (result) {
                is ApiResult.Success -> publishProfileSession(result.value)
                else -> {
                    _profileSessionState.value = _profileSessionState.value.copy(
                        loading = false,
                        refreshing = false,
                        error = result,
                    )
                }
            }
        }
    }

    /**
     * After a profile was deleted or left. The steps, and what a switch of accounts in between does, are in the
     * tested [ProfileListActions]; `null` means another account is on screen now, so nothing is shown or opened.
     */
    fun onProfileRemoved(
        removedProfileId: String,
        onComplete: () -> Unit = {},
    ) {
        viewModelScope.launch {
            val change = profileListActions.removed(removedProfileId, _profileSessionState.value.profiles)
                ?: return@launch
            showProfileList(change)
            setPage(Page.MAIN)
            onComplete()
        }
    }

    private fun showProfileList(change: ProfileListChange) {
        change.profiles?.let {
            // A profile list still loading from before this change is older: it must not replace this one.
            profileLoadGeneration++
            invalidateProfileScopedState()
            publishProfileSession(it)
        }
        change.error?.let { _profileSessionState.value = _profileSessionState.value.copy(error = it) }
    }

    fun onProfileRenamed() = refreshProfileSession()

    /**
     * The generation counter makes any profile list still loading for the previous account land nowhere
     * (`refreshProfileSession` drops results whose generation is old), so the new account never shows the old one's
     * profiles.
     */
    private suspend fun onActiveAccountChanged() {
        profileLoadGeneration++
        invalidateProfileScopedState()
        if (_page.value == Page.GENERIC_LIST) setPage(Page.MAIN)
        _profileSessionState.value = profileSessionAfterAccountSwitch(
            previous = _profileSessionState.value,
            selectedProfileId = profileRepository.currentProfileId(),
        )
        email = profileRepository.email()
        refreshProfileSession()
    }

    private fun publishProfileSession(availableProfiles: List<NextDnsProfile>) {
        val previous = _profileSessionState.value
        val locallySelectedId = profileRepository.currentProfileId()
        val selected = availableProfiles.firstOrNull { it.id == locallySelectedId }
        val selectedProfileId = selected?.id
        val profileChanged = previous.selectedProfileId != selectedProfileId
        if (profileChanged) {
            invalidateProfileScopedState()
            if (_page.value == Page.GENERIC_LIST) {
                setPage(Page.MAIN)
            }
        }
        // Keeps the name shown in the account list current (writes only when it changed).
        selected?.let { viewModelScope.launch { profileRepository.rememberProfile(it.id, it.name) } }
        _profileSessionState.value = ProfileSessionState(
            loading = false,
            refreshing = false,
            profiles = availableProfiles,
            selectedProfileId = selectedProfileId,
            selected = selected,
            capabilities = profileRoleFromWire(selected?.role).capabilities(),
            logsRevision = previous.logsRevision + if (profileChanged) 1 else 0,
        )
    }

    private fun invalidateProfileScopedState() {
        currentListSetting = null
    }

    fun invalidateLogs() {
        _profileSessionState.value = _profileSessionState.value.copy(
            logsRevision = _profileSessionState.value.logsRevision + 1,
        )
    }

    private val _page = MutableStateFlow(Page.MAIN)
    val page = _page.asStateFlow()

    fun addQuickTile() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            val statusBarManager =
                getApplication<Application>().getSystemService(StatusBarManager::class.java)
            statusBarManager?.requestAddTileService(
                ComponentName(
                    getApplication(),
                    org.rafee_m.dnshub.services.AdnsTileService::class.java
                ),
                getApplication<Application>().getString(R.string.app_name),
                android.graphics.drawable.Icon.createWithResource(
                    getApplication(),
                    R.drawable.ic_launcher_foreground
                ),
                getApplication<Application>().mainExecutor
            ) { result ->
                val message = when (result) {
                    1 -> getApplication<Application>().getString(R.string.tile_already_added)
                    2 -> getApplication<Application>().getString(R.string.tile_added)
                    else -> ""
                }
                if (message.isNotEmpty())
                    Toast.makeText(getApplication(), message, Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(
                getApplication(),
                getApplication<Application>().getString(R.string.feature_not_supported_on_this_version),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val selectedProvider = repository.getSelectionFlow()

    /**
     * Does this phone use the NextDNS profile being configured (Slice 5, owner decisions S2/S3)? Decides the
     * "Use on this phone" button on the NextDNS settings page. Recomputed when the provider, the Private DNS hostname
     * or the active account changes; the rule itself is the pure, tested [phoneProfileUse].
     *
     * `onStart { emit("") }`: `combine` waits until every input has emitted once, and the hostname flow skips empty
     * values, so it gets a first value to start from (the hostname itself is read from the saved setting below).
     * `flowOn(Dispatchers.IO)`: that read is a SharedPreferences access (CLAUDE.md §9).
     * `WhileSubscribed(5_000)`: work only while the page is on screen, kept through a rotation.
     */
    val phoneProfileUse: StateFlow<PhoneProfileUse> = combine(
        selectedProvider,
        repository.getDnsUrlFlow().onStart { emit("") },
        AccountRepositories.getInstance(application).active,
    ) { provider, _, account ->
        phoneProfileUse(
            configuredProfileId = account?.takeIf { it.service == DnsService.NEXTDNS }?.profileId,
            providerIsNextDns = provider.isNextDns(),
            phoneProfileId = profileRepository.privateDnsProfileId(),
        )
    }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PhoneProfileUse.NoConfiguredProfile)

    private val _applyingProfile = MutableStateFlow(false)

    /** True while "Use on this phone" runs; the button is disabled meanwhile, so two taps apply once. */
    val applyingProfile: StateFlow<Boolean> = _applyingProfile.asStateFlow()
    val disableBehavior = repository.getDisableBehaviorFlow()
    private val _providerChangeResult = MutableStateFlow<DnsConfigurationResult?>(null)
    val providerChangeResult = _providerChangeResult.asStateFlow()

    fun setProvider(selection: DnsProviderSelection) {
        viewModelScope.launch {
            val result = repository.changeSelection(selection)
            _providerChangeResult.value = result
            if (result == DnsConfigurationResult.PermissionMissing) {
                setPage(Page.ACTIVATION)
            }
        }
    }

    fun setDisableBehavior(value: DnsDisableBehavior) {
        repository.setDisableBehavior(value)
    }

    fun refreshProvider() = Unit

    suspend fun getEmail(): String {
        return profileRepository.email()
    }

    fun setPage(page: Page): Boolean {
        if (!requestPageAccess(page)) return false
        if (page == Page.ADGUARD_ADVANCED) adGuardAdvancedParent = Page.MAIN
        if (page == Page.ADGUARD_TIMEZONE) adGuardTimezoneParent = Page.ADGUARD_ACCOUNT
        adGuardCategory = null
        if (page != Page.ACCOUNTS && page != Page.ACCOUNT_ORDER) phoneAccountJob?.cancel()
        if (page == Page.MAIN || page == Page.PROVIDERS) _accountsForPhone.value = false
        detour.arrived(page)
        _page.value = page
        return true
    }

    private val _accountsForPhone = MutableStateFlow(false)

    /** Change Provider led to the accounts: Back leads there again, and choosing one leads on to "Use on this phone". */
    val accountsForPhone: StateFlow<Boolean> = _accountsForPhone.asStateFlow()
    private var phoneAccountJob: Job? = null

    /** From Change Provider to the accounts of both services; without the permission to Activation, as with every other provider there. */
    fun openAccountsForPhone() {
        if (!AppRuntimeRepositories.capabilities(getApplication()).current().canControlPrivateDns) {
            setPage(Page.ACTIVATION)
            return
        }
        setPage(Page.ACCOUNTS)
        _accountsForPhone.value = true
    }

    /**
     * The user chose an account, or adds one, to put it on this phone: opens the page with "Use on this phone" as soon as that account is
     * the active one and signed in ([isMade]). Private DNS is not touched here (owner decision S3). Leaving the accounts ends the waiting.
     */
    fun leadToUseOnPhone(choice: PhoneAccountChoice) {
        phoneAccountJob?.cancel()
        phoneAccountJob = viewModelScope.launch {
            val account = AccountRepositories.getInstance(getApplication()).active.first { choice.isMade(it) } ?: return@launch
            val page = when (account.service) {
                DnsService.NEXTDNS -> {
                    // Written right after the active account; without it `setPage` would ask to sign in.
                    nextDnsSessionManager.state.first { it == NextDnsManagementSession.Active }
                    Page.ACCOUNT_SETTINGS
                }

                DnsService.ADGUARD -> Page.ADGUARD_DEVICES
            }
            // A way that doesn't go through `setPage`, for instance from the log to a category, has led elsewhere meanwhile.
            if (_page.value != Page.ACCOUNTS) return@launch
            setPage(page)
            detour.start(from = Page.ACCOUNTS, to = page)
        }
    }

    private val detour = SettingsDetour(home = Page.MAIN)

    /** Back from an AdGuard page, or NextDNS settings: to [usual], or to what led here ("Check a domain", or the accounts from Change Provider). */
    fun backFromAdGuardPage(page: Page, usual: Page) {
        setPage(detour.backFrom(page, usual))
    }

    /** From "Check a domain" to the place where what it found is set; Back then leads back to the check. */
    fun openFromDomainCheck(way: AdGuardCheckWay) {
        val to = when (way) {
            // The page the check belongs to: going there is going back.
            AdGuardCheckWay.UserRules -> {
                setPage(Page.ADGUARD_USER_RULES)
                return
            }
            AdGuardCheckWay.Blocklists -> Page.ADGUARD_BLOCKLISTS
            AdGuardCheckWay.Services -> Page.ADGUARD_PARENTAL_SERVICES
            is AdGuardCheckWay.Category -> Page.ADGUARD_PARENTAL_CATEGORIES
            AdGuardCheckWay.Security -> Page.ADGUARD_SECURITY
            AdGuardCheckWay.Parental -> Page.ADGUARD_PARENTAL
            AdGuardCheckWay.Access -> Page.ADGUARD_ACCESS
            is AdGuardCheckWay.Device -> Page.ADGUARD_DEVICE
            // Another tab: this one stays on the check.
            AdGuardCheckWay.Home -> return
        }
        when (way) {
            is AdGuardCheckWay.Category -> openAdGuardCategory(way.id)
            is AdGuardCheckWay.Device -> openAdGuardDevice(way.id)
            else -> setPage(to)
        }
        detour.start(from = Page.ADGUARD_CHECK_DOMAIN, to = to)
    }

    /** The Devices page from "Check a domain", for a server that has none. */
    fun openDevicesFromDomainCheck() {
        setPage(Page.ADGUARD_DEVICES)
        detour.start(from = Page.ADGUARD_CHECK_DOMAIN, to = Page.ADGUARD_DEVICES)
    }

    private fun requestPageAccess(page: Page): Boolean = when (page) {
        Page.ACCOUNT_SETTINGS,
        Page.SETUP,
        Page.SECURITY,
        Page.PRIVACY,
        Page.PARENTAL_CONTROL,
        Page.SETTINGS_PAGE,
        Page.GENERIC_LIST,
        -> nextDnsSessionManager.requestFeatureAccess()

        Page.MAIN,
        Page.ACTIVATION,
        Page.NOTIFICATIONS,
        Page.WIFI_RULES,
        Page.PROVIDERS,
        Page.ACCOUNTS,
        Page.ACCOUNT_ORDER,
        Page.LANGUAGE,
        Page.APPEARANCE,
        // AdGuard pages need no NextDNS session; the router leaves them when no AdGuard account is active.
        Page.ADGUARD_ACCOUNT,
        Page.ADGUARD_TIMEZONE,
        Page.ADGUARD_SERVERS,
        Page.ADGUARD_DEVICES,
        Page.ADGUARD_DEVICE,
        Page.ADGUARD_LINKED_IP,
        Page.ADGUARD_PROFILE,
        Page.ADGUARD_SECURITY,
        Page.ADGUARD_BLOCKLISTS,
        Page.ADGUARD_BLOCKLIST_CATALOG,
        Page.ADGUARD_USER_RULES,
        Page.ADGUARD_USER_RULES_EDITOR,
        Page.ADGUARD_CHECK_DOMAIN,
        Page.ADGUARD_ACCESS,
        Page.ADGUARD_ADVANCED,
        Page.ADGUARD_SERVER_ACTIONS,
        Page.ADGUARD_PARENTAL,
        Page.ADGUARD_PARENTAL_SERVICES,
        Page.ADGUARD_PARENTAL_CATEGORIES,
        Page.ADGUARD_PARENTAL_SCHEDULE,
        -> true
    }



    var email by mutableStateOf<String?>(null)
    var nextDnsDeviceName by mutableStateOf(profileRepository.deviceName())
        private set

    /**
     * Chooses [profile] as the one this account **configures**: the NextDNS pages, Stats and Logs follow it. It does
     * **not** change this phone's Private DNS any more (owner decision S2, 2026-12-01): that is
     * [useProfileOnThisPhone], a separate button.
     */
    fun setProfile(profile: NextDnsProfile) {
        viewModelScope.launch {
            val accounts = AccountRepositories.getInstance(getApplication())
            val account = accounts.activeId()
            profileRepository.rememberProfile(profile.id, profile.name)
            if (accounts.activeId() != account) return@launch // switched meanwhile: another account is on screen
            val knownProfiles = _profileSessionState.value.profiles
            val updatedProfiles = if (knownProfiles.any { it.id == profile.id }) {
                knownProfiles.map { if (it.id == profile.id) profile else it }
            } else {
                knownProfiles + profile
            }
            publishProfileSession(updatedProfiles)
            refreshProvider()
            refreshProfileSession()
        }
    }

    /**
     * Puts the configured profile on this phone (writes Private DNS). Keeps the device name already in the hostname.
     * Offered only with the permission to change Private DNS (`shouldShowPhoneProfileRow` in the screen).
     * Runs in `viewModelScope`, so leaving the page or rotating doesn't cancel it halfway.
     */
    fun useProfileOnThisPhone() {
        val profile = _profileSessionState.value.selected ?: return
        if (_applyingProfile.value) return
        _applyingProfile.value = true
        viewModelScope.launch {
            try {
                val nameToSet = profileRepository.deviceName().ifEmpty { DEFAULT_NEXTDNS_DEVICE_NAME }
                profileRepository.useOnThisPhone(profile.id, nameToSet)
                nextDnsDeviceName = profileRepository.deviceName()
                refreshProvider()
            } finally {
                _applyingProfile.value = false
            }
        }
    }

    fun updateDeviceName(name: String) {
        viewModelScope.launch {
            profileRepository.setDeviceName(name)
            nextDnsDeviceName = profileRepository.deviceName()
            Toast.makeText(
                getApplication(),
                getApplication<Application>().getString(R.string.done),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    fun createProfile(name: String) {
        viewModelScope.launch { profileListActions.create(name)?.let(::showProfileList) }
    }

    fun logout() {
        profileLoadGeneration++
        viewModelScope.launch {
            profileRepository.signOut()
            invalidateProfileScopedState()
            _profileSessionState.value = ProfileSessionState(
                loading = false,
                selectedProfileId = profileRepository.currentProfileId(),
            )
            setPage(Page.MAIN)
            refreshProvider()
        }
    }

    var currentListSetting: NextDnsResourceSpec? = null
        private set

    private var listParentPage: Page = Page.MAIN

    fun openListScreen(listSetting: NextDnsResourceSpec) {
        if (!requestPageAccess(Page.GENERIC_LIST)) return
        currentListSetting = listSetting
        listParentPage = when (listSetting.parentPage) {
            NextDnsResourceSpec.ParentPage.SECURITY -> Page.SECURITY
            NextDnsResourceSpec.ParentPage.PRIVACY -> Page.PRIVACY
            NextDnsResourceSpec.ParentPage.PARENTAL_CONTROL -> Page.PARENTAL_CONTROL
            null -> Page.MAIN
        }
        _page.value = Page.GENERIC_LIST
    }

    fun getListParentPage(): Page = listParentPage

    /** The AdGuard device [Page.ADGUARD_DEVICE] and its sub-pages show; set by [openAdGuardDevice] (as [currentListSetting] is). */
    var adGuardDeviceId: String? = null
        private set

    /** The name of the device [Page.ADGUARD_DEVICE] shows when it was just added, for a one-off "added" message. */
    var adGuardDeviceAddedName: String? = null
        private set

    /** Opens one AdGuard device's page from the Devices list; [addedName] when the device was just added. */
    fun openAdGuardDevice(deviceId: String, addedName: String? = null) {
        detour.opened(Page.ADGUARD_DEVICE)
        adGuardDeviceId = deviceId
        adGuardDeviceAddedName = addedName
        _page.value = Page.ADGUARD_DEVICE
    }

    /** The category [Page.ADGUARD_PARENTAL_CATEGORIES] scrolls to once, when the log led there. */
    var adGuardCategory: String? = null
        private set

    /** Opens the Categories page at [category], from a request in the log that it blocked. */
    fun openAdGuardCategory(category: String) {
        detour.opened(Page.ADGUARD_PARENTAL_CATEGORIES)
        adGuardCategory = category
        _page.value = Page.ADGUARD_PARENTAL_CATEGORIES
    }

    fun clearAdGuardCategory() {
        adGuardCategory = null
    }

    /** Where Back leads from [Page.ADGUARD_ADVANCED]: to the page that opened it. */
    var adGuardAdvancedParent: Page = Page.MAIN
        private set

    /** Opens Advanced settings, with its link generator, from Settings or from the Devices page. */
    fun openAdGuardAdvanced(from: Page) {
        adGuardAdvancedParent = from
        _page.value = Page.ADGUARD_ADVANCED
    }

    /** Where Back leads from [Page.ADGUARD_TIMEZONE]: to the account page, or to the pause schedule, which goes by it. */
    var adGuardTimezoneParent: Page = Page.ADGUARD_ACCOUNT
        private set

    fun openAdGuardTimezone(from: Page) {
        adGuardTimezoneParent = from
        _page.value = Page.ADGUARD_TIMEZONE
    }

    fun clearAdGuardDeviceAddedName() {
        adGuardDeviceAddedName = null
    }
}
