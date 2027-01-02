package org.rafee_m.dnshub.ui.screens.settings


import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.AppRuntimeRepositories
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.activation.ActivationMode
import org.rafee_m.dnshub.data.activation.ActivationRepositories
import org.rafee_m.dnshub.data.nextdns.resources.NextDnsResourceRegistry
import org.rafee_m.dnshub.data.nextdns.settings.NextDnsSettingRegistry
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardCheckWay
import org.rafee_m.dnshub.ui.screens.ActivationExitPolicy
import org.rafee_m.dnshub.ui.screens.ActivationScreen
import org.rafee_m.dnshub.ui.screens.adguard.AdGuardAccessScreen
import org.rafee_m.dnshub.ui.screens.adguard.AdGuardAdvancedScreen
import org.rafee_m.dnshub.ui.screens.adguard.AdGuardAccountScreen
import org.rafee_m.dnshub.ui.screens.adguard.AdGuardDeviceScreen
import org.rafee_m.dnshub.ui.screens.adguard.AdGuardDevicesScreen
import org.rafee_m.dnshub.ui.screens.adguard.AdGuardBlocklistCatalogScreen
import org.rafee_m.dnshub.ui.screens.adguard.AdGuardBlocklistsScreen
import org.rafee_m.dnshub.ui.screens.adguard.AdGuardCategoriesScreen
import org.rafee_m.dnshub.ui.screens.adguard.AdGuardDomainCheckScreen
import org.rafee_m.dnshub.ui.screens.adguard.AdGuardRulesEditorScreen
import org.rafee_m.dnshub.ui.screens.adguard.AdGuardSecurityScreen
import org.rafee_m.dnshub.ui.screens.adguard.AdGuardServerActionsScreen
import org.rafee_m.dnshub.ui.screens.adguard.AdGuardLinkedIpScreen
import org.rafee_m.dnshub.ui.screens.adguard.AdGuardParentalScreen
import org.rafee_m.dnshub.ui.screens.adguard.AdGuardProfileScreen
import org.rafee_m.dnshub.ui.screens.adguard.AdGuardPauseScheduleScreen
import org.rafee_m.dnshub.ui.screens.adguard.AdGuardParentalServicesScreen
import org.rafee_m.dnshub.ui.screens.adguard.AdGuardTimezoneScreen
import org.rafee_m.dnshub.ui.screens.adguard.AdGuardUserRulesScreen
import org.rafee_m.dnshub.ui.screens.adguard.AdGuardServersScreen
import org.rafee_m.dnshub.viewmodel.OnboardingViewModel
import org.rafee_m.dnshub.viewmodel.ProviderLoginPurpose
import org.rafee_m.dnshub.viewmodel.SettingsViewModel

@Composable
fun SettingsTabRouter(
    modifier: Modifier = Modifier,
    onOpenSignIn: (ProviderLoginPurpose) -> Unit,
    onOpenAdGuardSignIn: (target: AccountId?) -> Unit,
    onOpenAdGuardLogs: () -> Unit,
    onOpenHome: () -> Unit,
    onLeaveAdGuardAccount: (() -> Unit)? = null,
    privateDnsOn: Boolean?,
    accounts: AccountChoices = AccountChoices.None,
    innerPadding: PaddingValues,
    onScrollVisibilityChange: (Boolean) -> Unit = {},

) {
    val viewModel: SettingsViewModel = viewModel()
    val page by viewModel.page.collectAsState()
    val profileSession by viewModel.profileSessionState.collectAsState()
    val context = LocalContext.current
    val activationRepository = remember(context) {
        ActivationRepositories.getInstance(context.applicationContext)
    }
    val activationState by activationRepository.state.collectAsState()
    val capabilityRepository = remember(context) { AppRuntimeRepositories.capabilities(context.applicationContext) }
    val capabilities by capabilityRepository.state.collectAsState()
    val permissionViewModel: OnboardingViewModel = viewModel()
    val permissionAcquisitionState by permissionViewModel.permissionState.collectAsState()

    val mainListState = rememberLazyListState()

    // The active account, when it is an AdGuard account (screens design §7.0); `adGuardAccount` only while it is signed
    // in. The account store keeps its list in memory, so this is a read of a StateFlow, not a disk or network access.
    val accountRepository = remember(context) { AccountRepositories.getInstance(context.applicationContext) }
    val activeAccount by accountRepository.active.collectAsState()
    val activeAdGuardAccount = activeAccount?.takeIf { it.service == DnsService.ADGUARD }
    val adGuardAccount = activeAdGuardAccount?.takeIf { it.signedIn }
    val onAdGuardPage = page == SettingsViewModel.Page.ADGUARD_ACCOUNT ||
        page == SettingsViewModel.Page.ADGUARD_TIMEZONE ||
        page == SettingsViewModel.Page.ADGUARD_SERVERS ||
        page == SettingsViewModel.Page.ADGUARD_DEVICES ||
        page == SettingsViewModel.Page.ADGUARD_DEVICE ||
        page == SettingsViewModel.Page.ADGUARD_LINKED_IP ||
        page == SettingsViewModel.Page.ADGUARD_PROFILE ||
        page == SettingsViewModel.Page.ADGUARD_SECURITY ||
        page == SettingsViewModel.Page.ADGUARD_BLOCKLISTS ||
        page == SettingsViewModel.Page.ADGUARD_BLOCKLIST_CATALOG ||
        page == SettingsViewModel.Page.ADGUARD_USER_RULES ||
        page == SettingsViewModel.Page.ADGUARD_USER_RULES_EDITOR ||
        page == SettingsViewModel.Page.ADGUARD_CHECK_DOMAIN ||
        page == SettingsViewModel.Page.ADGUARD_ACCESS ||
        page == SettingsViewModel.Page.ADGUARD_ADVANCED ||
        page == SettingsViewModel.Page.ADGUARD_SERVER_ACTIONS ||
        page == SettingsViewModel.Page.ADGUARD_PARENTAL ||
        page == SettingsViewModel.Page.ADGUARD_PARENTAL_SERVICES ||
        page == SettingsViewModel.Page.ADGUARD_PARENTAL_CATEGORIES ||
        page == SettingsViewModel.Page.ADGUARD_PARENTAL_SCHEDULE
    // Another account became active (or this one was signed out) while an AdGuard page was open: back to the list.
    // Both effects ask for the account as it is now: what was collected above can be a moment behind, and a page opened together with a
    // change of the account (from Change Provider) would be closed again at once.
    LaunchedEffect(adGuardAccount == null, onAdGuardPage) {
        val gone = accountRepository.active.value?.takeIf { it.service == DnsService.ADGUARD && it.signedIn } == null
        if (gone && onAdGuardPage) viewModel.setPage(SettingsViewModel.Page.MAIN)
    }

    // The same the other way round: the arrow on the NextDNS page can choose an AdGuard account, whose page this isn't.
    LaunchedEffect(capabilities.showNextDnsSettings, page) {
        if (!capabilityRepository.current().showNextDnsSettings && page == SettingsViewModel.Page.ACCOUNT_SETTINGS) {
            viewModel.setPage(SettingsViewModel.Page.MAIN)
        }
    }

    // Load the profile list when the active account is a NextDNS one, whatever the phone uses (Slice 5).
    LaunchedEffect(capabilities.showNextDnsSettings) {
        if (capabilities.showNextDnsSettings) {
            viewModel.refreshProfileSession()
        }
    }


    AnimatedContent(
        targetState = page,
        transitionSpec = {
            if (opensForward(initialState, targetState)) {
                (fadeIn(animationSpec = tween(220, delayMillis = 90)) +
                        scaleIn(
                            initialScale = 0.92f,
                            animationSpec = tween(300)
                        ) +
                        slideIntoContainer(
                            towards = AnimatedContentTransitionScope.SlideDirection.Up,
                            animationSpec = tween(300, easing = FastOutSlowInEasing),
                            initialOffset = { it / 8 }
                        )) togetherWith
                        (fadeOut(animationSpec = tween(90)) +
                                scaleOut(
                                    targetScale = 1.08f,
                                    animationSpec = tween(300)
                                ))
            } else {
                (fadeIn(animationSpec = tween(220, delayMillis = 90)) +
                        scaleIn(
                            initialScale = 1.08f,
                            animationSpec = tween(300)
                        )) togetherWith
                        (fadeOut(animationSpec = tween(90)) +
                                scaleOut(
                                    targetScale = 0.92f,
                                    animationSpec = tween(300)
                                ) +
                                slideOutOfContainer(
                                    towards = AnimatedContentTransitionScope.SlideDirection.Down,
                                    animationSpec = tween(
                                        300,
                                        easing = FastOutSlowInEasing
                                    ),
                                    targetOffset = { it / 8 }
                                ))
            }.using(
                SizeTransform(clip = false)
            )
        },
    ) { step ->
        when (step) {
            SettingsViewModel.Page.MAIN -> {
                MainSettingsScreen(
                    modifier = modifier,
                    onAddQuickTile = { viewModel.addQuickTile() },
                    currentPage = page,
                    onPageChange = viewModel::setPage,
                    innerPadding = innerPadding,
                    state = mainListState,
                    onScrollVisibilityChange = onScrollVisibilityChange,
                    showNextDnsSettings = capabilities.showNextDnsSettings,
                    adGuardAccount = activeAdGuardAccount,
                    onAdGuardSignInAgain = onOpenAdGuardSignIn,
                )
            }
            SettingsViewModel.Page.PROVIDERS -> {
                BackHandler { viewModel.setPage(SettingsViewModel.Page.MAIN) }
                ProvidersScreen(
                    onBack = { viewModel.setPage(SettingsViewModel.Page.MAIN) },
                    onAccounts = viewModel::openAccountsForPhone,
                )
            }
            SettingsViewModel.Page.ACCOUNTS -> {
                val forPhone by viewModel.accountsForPhone.collectAsState()
                val back = { viewModel.setPage(if (forPhone) SettingsViewModel.Page.PROVIDERS else SettingsViewModel.Page.MAIN) }
                BackHandler { back() }
                AccountsScreen(
                    onBack = { back() },
                    onChoiceForPhone = if (forPhone) viewModel::leadToUseOnPhone else null,
                    onAddAccount = { service ->
                        when (service) {
                            DnsService.NEXTDNS -> onOpenSignIn(ProviderLoginPurpose.AddAccount)
                            DnsService.ADGUARD -> onOpenAdGuardSignIn(null)
                        }
                    },
                    onCustomOrder = { viewModel.setPage(SettingsViewModel.Page.ACCOUNT_ORDER) },
                )
            }
            SettingsViewModel.Page.ACCOUNT_ORDER -> {
                BackHandler { viewModel.setPage(SettingsViewModel.Page.ACCOUNTS) }
                AccountOrderScreen(onBack = { viewModel.setPage(SettingsViewModel.Page.ACCOUNTS) })
            }
            SettingsViewModel.Page.ACTIVATION -> {
                BackHandler { viewModel.setPage(SettingsViewModel.Page.MAIN) }
                ActivationScreen(
                    state = activationState,
                    permissionAcquisitionState = permissionAcquisitionState,
                    dashboardOnlyEligible = capabilities.canUseDashboardOnly,
                    exitPolicy = ActivationExitPolicy.Allowed,
                    onStartPermissionMonitoring =
                        permissionViewModel::startPermissionCheck,
                    onRequestShizuku = permissionViewModel::requestShizukuActivation,
                    onExit = {
                        viewModel.setPage(SettingsViewModel.Page.MAIN)
                    },
                    onUseDashboardOnly = {
                        activationRepository.changeMode(
                            ActivationMode.DashboardOnly
                        )
                    },
                    onUsePrivileged = {
                        activationRepository.changeMode(
                            ActivationMode.PrivilegedDnsControl
                        )
                    },
                    onStopPermissionAcquisition =
                        permissionViewModel::stopPermissionAcquisition,
                )
            }
            SettingsViewModel.Page.NOTIFICATIONS -> {
                BackHandler { viewModel.setPage(SettingsViewModel.Page.MAIN) }
                NotificationSettingsScreen(
                    onBack = { viewModel.setPage(SettingsViewModel.Page.MAIN) },
                )
            }
            SettingsViewModel.Page.WIFI_RULES -> {
                BackHandler { viewModel.setPage(SettingsViewModel.Page.MAIN) }
                WifiRulesScreen(
                    onBack = { viewModel.setPage(SettingsViewModel.Page.MAIN) },
                )
            }
            SettingsViewModel.Page.ACCOUNT_SETTINGS -> {
                val back = { viewModel.backFromAdGuardPage(SettingsViewModel.Page.ACCOUNT_SETTINGS, usual = SettingsViewModel.Page.MAIN) }
                BackHandler(onBack = back)
                AccountSettingsScreen(
                    onBack = back,
                    canControlPrivateDns = capabilities.canControlPrivateDns,
                    privateDnsOn = privateDnsOn,
                    onOpenHome = onOpenHome,
                    accounts = accounts,
                )
            }
            SettingsViewModel.Page.SETUP -> {
                BackHandler { viewModel.setPage(SettingsViewModel.Page.MAIN) }
                SetupScreen(
                    profileId = profileSession.selectedProfileId,
                    canManageLinkedIp = profileSession.capabilities.canEditSettings,
                    onBack = { viewModel.setPage(SettingsViewModel.Page.MAIN) },
                    onSelectProfile = {
                        viewModel.setPage(SettingsViewModel.Page.ACCOUNT_SETTINGS)
                    },
                )
            }
            SettingsViewModel.Page.SECURITY -> {
                BackHandler { viewModel.setPage(SettingsViewModel.Page.MAIN) }
                GenericCategoryScreen(
                    title = stringResource(R.string.security),
                    settingsPage = NextDnsSettingRegistry.security,
                    profileState = profileSession,
                    lists = NextDnsResourceRegistry.security,
                    onBack = { viewModel.setPage(SettingsViewModel.Page.MAIN) }
                )
            }

            SettingsViewModel.Page.PRIVACY -> {
                BackHandler { viewModel.setPage(SettingsViewModel.Page.MAIN) }
                GenericCategoryScreen(
                    title = stringResource(R.string.privacy),
                    settingsPage = NextDnsSettingRegistry.privacy,
                    profileState = profileSession,
                    lists = NextDnsResourceRegistry.privacy,
                    onBack = { viewModel.setPage(SettingsViewModel.Page.MAIN) }
                )
            }

            SettingsViewModel.Page.PARENTAL_CONTROL -> {
                BackHandler { viewModel.setPage(SettingsViewModel.Page.MAIN) }
                GenericCategoryScreen(
                    title = stringResource(R.string.parental_control),
                    settingsPage = NextDnsSettingRegistry.parentalControl,
                    profileState = profileSession,
                    lists = NextDnsResourceRegistry.parentalControl,
                    extraContent = { profile, refreshRevision ->
                        profile.selected?.let { selected ->
                            RecreationSection(
                                profileId = selected.id,
                                canEdit = profile.capabilities.canEditSettings,
                                refreshRevision = refreshRevision,
                            )
                        }
                    },
                    onBack = { viewModel.setPage(SettingsViewModel.Page.MAIN) }
                )
            }

            SettingsViewModel.Page.SETTINGS_PAGE -> {
                BackHandler { viewModel.setPage(SettingsViewModel.Page.MAIN) }
                GenericCategoryScreen(
                    title = stringResource(R.string.settings),
                    settingsPage = NextDnsSettingRegistry.settings,
                    profileState = profileSession,
                    extraContent = { profile, refreshRevision ->
                        profile.selected?.let { selected ->
                            RewritesSection(
                                profileId = selected.id,
                                canEdit = profile.capabilities.canEditSettings,
                                refreshRevision = refreshRevision,
                            )
                            if (profile.capabilities.canManageAccess) {
                                Spacer(Modifier.height(20.dp))
                                AccessSection(
                                    profileId = selected.id,
                                    refreshRevision = refreshRevision,
                                )
                            }
                            Spacer(Modifier.height(20.dp))
                            ProfileActionsSection(
                                profile = selected,
                                capabilities = profile.capabilities,
                                onProfileRemoved = { removedProfileId ->
                                    viewModel.onProfileRemoved(
                                        removedProfileId,
                                        onComplete = {
                                            viewModel.setPage(SettingsViewModel.Page.ACCOUNT_SETTINGS)
                                        },
                                    )
                                },
                                onProfileListChanged = viewModel::onProfileRenamed,
                                onOpenProfileSettings = {
                                    viewModel.setPage(SettingsViewModel.Page.ACCOUNT_SETTINGS)
                                },
                            )
                        }
                    },
                    onBack = { viewModel.setPage(SettingsViewModel.Page.MAIN) },
                    onLogsCleared = viewModel::invalidateLogs,
                )
            }
            SettingsViewModel.Page.GENERIC_LIST -> {
                // Back goes to the parent category, NOT to MAIN
                val parentPage = viewModel.getListParentPage()
                BackHandler { viewModel.setPage(parentPage) }
                GenericListScreen(
                    onBack = { viewModel.setPage(parentPage) },
                    profileState = profileSession,
                )
            }
            SettingsViewModel.Page.LANGUAGE -> {
                BackHandler { viewModel.setPage(SettingsViewModel.Page.MAIN) }
                LanguageScreen(onBack = { viewModel.setPage(SettingsViewModel.Page.MAIN) })
            }
            SettingsViewModel.Page.APPEARANCE -> {
                BackHandler { viewModel.setPage(SettingsViewModel.Page.MAIN) }
                AppearanceScreen(onBack = { viewModel.setPage(SettingsViewModel.Page.MAIN) })
            }
            SettingsViewModel.Page.ADGUARD_ACCOUNT -> {
                // To the tab whose notice led here, else to the list.
                val back = onLeaveAdGuardAccount ?: { viewModel.setPage(SettingsViewModel.Page.MAIN) }
                BackHandler { back() }
                AdGuardAccountScreen(
                    onBack = { back() },
                    onTimezone = { viewModel.openAdGuardTimezone(from = SettingsViewModel.Page.ADGUARD_ACCOUNT) },
                    onSignInAgain = onOpenAdGuardSignIn,
                )
            }
            SettingsViewModel.Page.ADGUARD_TIMEZONE -> {
                val back = { viewModel.setPage(viewModel.adGuardTimezoneParent) }
                BackHandler { back() }
                AdGuardTimezoneScreen(onBack = { back() })
            }
            SettingsViewModel.Page.ADGUARD_SERVERS -> {
                BackHandler { viewModel.setPage(SettingsViewModel.Page.MAIN) }
                AdGuardServersScreen(
                    onBack = { viewModel.setPage(SettingsViewModel.Page.MAIN) },
                    onSignInAgain = onOpenAdGuardSignIn,
                )
            }
            SettingsViewModel.Page.ADGUARD_DEVICES -> {
                val back = { viewModel.backFromAdGuardPage(SettingsViewModel.Page.ADGUARD_DEVICES, usual = SettingsViewModel.Page.MAIN) }
                BackHandler(onBack = back)
                AdGuardDevicesScreen(
                    onBack = back,
                    onSignInAgain = onOpenAdGuardSignIn,
                    onOpenDevice = viewModel::openAdGuardDevice,
                    onOpenLinks = { viewModel.openAdGuardAdvanced(from = SettingsViewModel.Page.ADGUARD_DEVICES) },
                )
            }
            SettingsViewModel.Page.ADGUARD_DEVICE -> {
                val backToList = { viewModel.backFromAdGuardPage(SettingsViewModel.Page.ADGUARD_DEVICE, usual = SettingsViewModel.Page.ADGUARD_DEVICES) }
                BackHandler { backToList() }
                val deviceId = viewModel.adGuardDeviceId
                if (deviceId == null) {
                    // Nothing chosen (should not happen): the list is the only way in.
                    LaunchedEffect(Unit) { backToList() }
                } else {
                    AdGuardDeviceScreen(
                        deviceId = deviceId,
                        canControlPrivateDns = capabilities.canControlPrivateDns,
                        privateDnsOn = privateDnsOn,
                        onOpenHome = onOpenHome,
                        onBack = { backToList() },
                        onRemoved = { backToList() },
                        onSignInAgain = onOpenAdGuardSignIn,
                        onOpenActivation = { viewModel.setPage(SettingsViewModel.Page.ACTIVATION) },
                        onOpenLogs = onOpenAdGuardLogs,
                        onOpenLinkedIp = { viewModel.setPage(SettingsViewModel.Page.ADGUARD_LINKED_IP) },
                        onOpenProfile = { viewModel.setPage(SettingsViewModel.Page.ADGUARD_PROFILE) },
                        addedName = viewModel.adGuardDeviceAddedName,
                        onAddedShown = viewModel::clearAdGuardDeviceAddedName,
                    )
                }
            }
            SettingsViewModel.Page.ADGUARD_LINKED_IP -> {
                // A sub-page of the device's: back returns there, and from there to wherever the device was opened.
                val back = { viewModel.setPage(SettingsViewModel.Page.ADGUARD_DEVICE) }
                BackHandler { back() }
                val deviceId = viewModel.adGuardDeviceId
                if (deviceId == null) {
                    LaunchedEffect(Unit) { back() }
                } else {
                    AdGuardLinkedIpScreen(deviceId = deviceId, onBack = { back() })
                }
            }
            SettingsViewModel.Page.ADGUARD_PROFILE -> {
                // A sub-page of the device's, as the one above.
                val back = { viewModel.setPage(SettingsViewModel.Page.ADGUARD_DEVICE) }
                BackHandler { back() }
                val deviceId = viewModel.adGuardDeviceId
                if (deviceId == null) {
                    LaunchedEffect(Unit) { back() }
                } else {
                    AdGuardProfileScreen(deviceId = deviceId, onBack = { back() }, onSignInAgain = onOpenAdGuardSignIn)
                }
            }
            SettingsViewModel.Page.ADGUARD_SECURITY -> {
                val back = { viewModel.backFromAdGuardPage(SettingsViewModel.Page.ADGUARD_SECURITY, usual = SettingsViewModel.Page.MAIN) }
                BackHandler(onBack = back)
                AdGuardSecurityScreen(
                    onBack = back,
                    onSignInAgain = onOpenAdGuardSignIn,
                )
            }
            SettingsViewModel.Page.ADGUARD_BLOCKLISTS -> {
                val back = { viewModel.backFromAdGuardPage(SettingsViewModel.Page.ADGUARD_BLOCKLISTS, usual = SettingsViewModel.Page.MAIN) }
                BackHandler(onBack = back)
                AdGuardBlocklistsScreen(
                    onBack = back,
                    onManage = { viewModel.setPage(SettingsViewModel.Page.ADGUARD_BLOCKLIST_CATALOG) },
                    onSignInAgain = onOpenAdGuardSignIn,
                )
            }
            SettingsViewModel.Page.ADGUARD_BLOCKLIST_CATALOG -> {
                // Manage blocklists is a sub-page of Blocklists: back returns there, not to Settings.
                BackHandler { viewModel.setPage(SettingsViewModel.Page.ADGUARD_BLOCKLISTS) }
                AdGuardBlocklistCatalogScreen(
                    onBack = { viewModel.setPage(SettingsViewModel.Page.ADGUARD_BLOCKLISTS) },
                    onSignInAgain = onOpenAdGuardSignIn,
                )
            }
            SettingsViewModel.Page.ADGUARD_USER_RULES -> {
                BackHandler { viewModel.setPage(SettingsViewModel.Page.MAIN) }
                AdGuardUserRulesScreen(
                    onBack = { viewModel.setPage(SettingsViewModel.Page.MAIN) },
                    onOpenEditor = { viewModel.setPage(SettingsViewModel.Page.ADGUARD_USER_RULES_EDITOR) },
                    onCheckDomain = { viewModel.setPage(SettingsViewModel.Page.ADGUARD_CHECK_DOMAIN) },
                    onSignInAgain = onOpenAdGuardSignIn,
                )
            }
            SettingsViewModel.Page.ADGUARD_USER_RULES_EDITOR -> {
                // Back is the screen's own: it asks first when the text isn't saved.
                AdGuardRulesEditorScreen(onClose = { viewModel.setPage(SettingsViewModel.Page.ADGUARD_USER_RULES) })
            }
            SettingsViewModel.Page.ADGUARD_CHECK_DOMAIN -> {
                // Back is the screen's own: it also forgets which site was looked up.
                AdGuardDomainCheckScreen(
                    onBack = { viewModel.setPage(SettingsViewModel.Page.ADGUARD_USER_RULES) },
                    onOpen = { way -> if (way == AdGuardCheckWay.Home) onOpenHome() else viewModel.openFromDomainCheck(way) },
                    onOpenDevices = viewModel::openDevicesFromDomainCheck,
                    onSignInAgain = onOpenAdGuardSignIn,
                )
            }
            SettingsViewModel.Page.ADGUARD_ACCESS -> {
                val back = { viewModel.backFromAdGuardPage(SettingsViewModel.Page.ADGUARD_ACCESS, usual = SettingsViewModel.Page.MAIN) }
                BackHandler(onBack = back)
                AdGuardAccessScreen(
                    onBack = back,
                    onSignInAgain = onOpenAdGuardSignIn,
                )
            }
            SettingsViewModel.Page.ADGUARD_ADVANCED -> {
                val back = { viewModel.setPage(viewModel.adGuardAdvancedParent) }
                BackHandler { back() }
                AdGuardAdvancedScreen(
                    onBack = { back() },
                    onSignInAgain = onOpenAdGuardSignIn,
                )
            }
            SettingsViewModel.Page.ADGUARD_SERVER_ACTIONS -> {
                val back = { viewModel.setPage(SettingsViewModel.Page.MAIN) }
                BackHandler { back() }
                AdGuardServerActionsScreen(onBack = { back() })
            }
            SettingsViewModel.Page.ADGUARD_PARENTAL -> {
                val back = { viewModel.backFromAdGuardPage(SettingsViewModel.Page.ADGUARD_PARENTAL, usual = SettingsViewModel.Page.MAIN) }
                BackHandler(onBack = back)
                AdGuardParentalScreen(
                    onBack = back,
                    onSchedule = { viewModel.setPage(SettingsViewModel.Page.ADGUARD_PARENTAL_SCHEDULE) },
                    onServices = { viewModel.setPage(SettingsViewModel.Page.ADGUARD_PARENTAL_SERVICES) },
                    onCategories = { viewModel.setPage(SettingsViewModel.Page.ADGUARD_PARENTAL_CATEGORIES) },
                    onSignInAgain = onOpenAdGuardSignIn,
                )
            }
            SettingsViewModel.Page.ADGUARD_PARENTAL_SERVICES -> {
                // A sub-page of Parental control: back returns there, not to Settings.
                val back = { viewModel.backFromAdGuardPage(SettingsViewModel.Page.ADGUARD_PARENTAL_SERVICES, usual = SettingsViewModel.Page.ADGUARD_PARENTAL) }
                BackHandler(onBack = back)
                AdGuardParentalServicesScreen(
                    onBack = back,
                    onSignInAgain = onOpenAdGuardSignIn,
                )
            }
            SettingsViewModel.Page.ADGUARD_PARENTAL_CATEGORIES -> {
                val back = { viewModel.backFromAdGuardPage(SettingsViewModel.Page.ADGUARD_PARENTAL_CATEGORIES, usual = SettingsViewModel.Page.ADGUARD_PARENTAL) }
                BackHandler(onBack = back)
                AdGuardCategoriesScreen(
                    scrollTo = viewModel.adGuardCategory,
                    onScrolled = viewModel::clearAdGuardCategory,
                    onBack = back,
                    onSignInAgain = onOpenAdGuardSignIn,
                )
            }
            SettingsViewModel.Page.ADGUARD_PARENTAL_SCHEDULE -> {
                BackHandler { viewModel.setPage(SettingsViewModel.Page.ADGUARD_PARENTAL) }
                AdGuardPauseScheduleScreen(
                    onBack = { viewModel.setPage(SettingsViewModel.Page.ADGUARD_PARENTAL) },
                    onTimezone = { viewModel.openAdGuardTimezone(from = SettingsViewModel.Page.ADGUARD_PARENTAL_SCHEDULE) },
                    onSignInAgain = onOpenAdGuardSignIn,
                )
            }
        }
    }
}

/**
 * Whether going from one page to the other looks like opening something or like going back. The pages stand in the order in which they lie
 * behind each other; only *Check a domain* and the pause schedule lead to pages that stand before them.
 */
private fun opensForward(from: SettingsViewModel.Page, to: SettingsViewModel.Page): Boolean = when {
    from == SettingsViewModel.Page.ADGUARD_CHECK_DOMAIN -> to != SettingsViewModel.Page.ADGUARD_USER_RULES
    from == SettingsViewModel.Page.ADGUARD_PARENTAL_SCHEDULE && to == SettingsViewModel.Page.ADGUARD_TIMEZONE -> true
    from == SettingsViewModel.Page.ADGUARD_TIMEZONE -> false
    to == SettingsViewModel.Page.ADGUARD_CHECK_DOMAIN -> from == SettingsViewModel.Page.ADGUARD_USER_RULES
    else -> to.ordinal > from.ordinal
}
