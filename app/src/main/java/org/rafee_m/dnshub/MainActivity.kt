package org.rafee_m.dnshub

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import org.rafee_m.dnshub.data.AppRuntimeRepositories
import org.rafee_m.dnshub.data.Locales
import org.rafee_m.dnshub.data.activation.ActivationMode
import org.rafee_m.dnshub.data.activation.ActivationRepositories
import org.rafee_m.dnshub.data.localization.AppLocaleRepository
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.data.nextdns.auth.NextDnsSessionManager
import org.rafee_m.dnshub.data.runtime.RuntimeServiceController
import org.rafee_m.dnshub.domain.AppCapabilities
import org.rafee_m.dnshub.domain.AppDestination
import org.rafee_m.dnshub.domain.MainTab
import org.rafee_m.dnshub.domain.backTab
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.needsNextDnsSession
import org.rafee_m.dnshub.domain.resolveAvailableMainTab
import org.rafee_m.dnshub.ui.components.ExpressiveFloatingMenu
import org.rafee_m.dnshub.ui.components.FloatingMenuItem
import org.rafee_m.dnshub.ui.components.dialogs.ConfirmationDialog
import org.rafee_m.dnshub.ui.components.steadyTabPadding
import org.rafee_m.dnshub.ui.screens.ActivationScreen
import org.rafee_m.dnshub.ui.screens.HomeScreen
import org.rafee_m.dnshub.ui.screens.StatsScreen
import org.rafee_m.dnshub.ui.screens.adguard.AdGuardLogsScreen
import org.rafee_m.dnshub.ui.screens.adguard.AdGuardStatsScreen
import org.rafee_m.dnshub.ui.screens.adguard.rememberAdGuardStatsScroll
import org.rafee_m.dnshub.ui.screens.adguard.rememberAdGuardHomePart
import org.rafee_m.dnshub.ui.screens.UpdateDialog
import org.rafee_m.dnshub.ui.screens.forcedActivationExitPolicy
import org.rafee_m.dnshub.ui.screens.settings.AccountChoices
import org.rafee_m.dnshub.ui.screens.settings.LogsScreen
import org.rafee_m.dnshub.ui.screens.settings.SettingsTabRouter
import org.rafee_m.dnshub.ui.screens.updatedForcedActivationVisibility
import org.rafee_m.dnshub.ui.motion.setAppContent
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.AccountsEvent
import org.rafee_m.dnshub.viewmodel.AccountsViewModel
import org.rafee_m.dnshub.viewmodel.ProviderLoginPurpose
import org.rafee_m.dnshub.viewmodel.MainViewModel
import org.rafee_m.dnshub.viewmodel.OnboardingViewModel
import org.rafee_m.dnshub.viewmodel.RuntimeMonitoringViewModel
import org.rafee_m.dnshub.viewmodel.SettingsViewModel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSessionViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch


class MainActivity : AppCompatActivity() {

    private val viewModel: MainViewModel by viewModels()
    private val settingsViewModel: SettingsViewModel by viewModels()
    private val runtimeMonitoringViewModel: RuntimeMonitoringViewModel by viewModels()

    // No intent action toggles anything here: this activity is exported (the launcher starts it), so any app could
    // send one. The launcher shortcut goes through the non-exported ShortcutToggleActivity instead (C10).

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            ActivationRepositories.getInstance(applicationContext).refreshPermission()
            runtimeMonitoringViewModel.refreshSystemState()
            settingsViewModel.refreshProvider()
            // The active NextDNS account's profiles, whatever the phone uses (Slice 5).
            if (AppRuntimeRepositories.capabilities(applicationContext).current().showNextDnsSettings) {
                settingsViewModel.refreshProfileSession()
                settingsViewModel.email = settingsViewModel.getEmail()
            }
        }


    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        Locales.select(this, AppLocaleRepository(this).selectedTag())
        // What the first pages will ask for, while this thread goes on building them.
        AppRuntimeRepositories.appScope.launch(Dispatchers.IO) { ApiClient.prepare() }
        AppRuntimeRepositories.appScope.launch(Dispatchers.IO) { Locales.prepare() }

        val activationRepository = ActivationRepositories.getInstance(applicationContext)
        activationRepository.refreshPermission()
        if (
            org.rafee_m.dnshub.data.AppRuntimeRepositories
                .capabilities(applicationContext)
                .current()
                .startupDestination == AppDestination.Onboarding
        ) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            finish()
            return
        }
        enableEdgeToEdge()

        // Right after an AdGuard set-up: Settings → Devices, where this phone's device is chosen. Only on the first
        // start, not when Android recreates the activity: the user may have moved on.
        val openAdGuardDevices =
            savedInstanceState == null && intent.getBooleanExtra(EXTRA_OPEN_ADGUARD_DEVICES, false)
        if (openAdGuardDevices) settingsViewModel.setPage(SettingsViewModel.Page.ADGUARD_DEVICES)

        setAppContent {
            AdnsTheme {
                // Both watch Android's settings while they are collected: not in the background.
                val isEnabled by viewModel.adBlockingState.collectAsStateWithLifecycle()
                val server by viewModel.dnsUrlFlow.collectAsStateWithLifecycle()
                val settingsPage by settingsViewModel.page.collectAsState()
                val capabilities by viewModel.capabilities.collectAsState()
                val activationState by activationRepository.state.collectAsState()
                val permissionViewModel: OnboardingViewModel = viewModel()
                val permissionAcquisitionState by
                    permissionViewModel.permissionState.collectAsState()
                var activationVisible by rememberSaveable {
                    mutableStateOf(
                        capabilities.startupDestination == AppDestination.Activation
                    )
                }
                var previousActivationWarning by remember {
                    mutableStateOf(capabilities.showActivationWarning)
                }

                LaunchedEffect(capabilities.showActivationWarning) {
                    activationVisible = updatedForcedActivationVisibility(
                        currentlyVisible = activationVisible,
                        previouslyRequired = previousActivationWarning,
                        currentlyRequired = capabilities.showActivationWarning,
                    )
                    previousActivationWarning = capabilities.showActivationWarning
                }

                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    if (activationVisible) {
                        ActivationScreen(
                            state = activationState,
                            permissionAcquisitionState = permissionAcquisitionState,
                            dashboardOnlyEligible = capabilities.canUseDashboardOnly,
                            exitPolicy = forcedActivationExitPolicy(
                                dashboardOnlyEligible = capabilities.canUseDashboardOnly,
                            ),
                            onStartPermissionMonitoring =
                                permissionViewModel::startPermissionCheck,
                            onRequestShizuku = permissionViewModel::requestShizukuActivation,
                            onExit = { activationVisible = false },
                            onUseDashboardOnly = {
                                activationRepository.changeMode(
                                    ActivationMode.DashboardOnly
                                )
                                activationVisible = false
                            },
                            onUsePrivileged = {
                                activationRepository.changeMode(
                                    ActivationMode.PrivilegedDnsControl
                                )
                            },
                            onStopPermissionAcquisition =
                                permissionViewModel::stopPermissionAcquisition,
                        )
                    } else {
                        Greeting(
                            isEnabled = isEnabled,
                            runningTime = viewModel.runningTimeFlow,
                            vpn = viewModel.vpnFlow,
                            refreshShortcuts = viewModel::refreshShortcuts,
                            onToggle = { viewModel.toggleDns() },
                            modifier = Modifier.padding(innerPadding),
                            server = server,
                            onEditClick = {
                                settingsViewModel.setPage(SettingsViewModel.Page.PROVIDERS)
                            },
                            checkForUpdate = viewModel::checkForUpdate,
                            settingsPage = settingsPage,
                            capabilities = capabilities,
                            initialTab = if (openAdGuardDevices) MainTab.Settings else null,
                        )
                    }
                }

            }
        }

    }

    companion object {
        fun intent(context: Context, openAdGuardDevices: Boolean = false): Intent =
            Intent(context, MainActivity::class.java).putExtra(EXTRA_OPEN_ADGUARD_DEVICES, openAdGuardDevices)
    }
}

/**
 * Opens the app after the first-run set-up. [MainActivity] is exported, so another app could send this extra too: it
 * only chooses which of the user's own pages is shown first and changes nothing (CLAUDE.md §11).
 */
private const val EXTRA_OPEN_ADGUARD_DEVICES = "org.rafee_m.dnshub.extra.OPEN_ADGUARD_DEVICES"

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Greeting(
    isEnabled: Boolean,
    runningTime: StateFlow<String>,
    vpn: StateFlow<Boolean>,
    refreshShortcuts: suspend () -> Unit,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    server: String,
    onEditClick: () -> Unit = {},
    checkForUpdate: ((String?) -> Unit) -> Unit = {},
    settingsPage: SettingsViewModel.Page = SettingsViewModel.Page.MAIN,
    capabilities: AppCapabilities,
    initialTab: MainTab? = null,
) {
    val settingsViewModel: SettingsViewModel = viewModel()
    val profileSession by settingsViewModel.profileSessionState.collectAsState()

    // Starts over when the mode changes. Not with the first tab: in dashboard-only mode that follows the account, and switching the
    // account in Settings must not throw the user out of Settings.
    var selectedItem by rememberSaveable(inputs = arrayOf(capabilities.homeShowsPhone)) {
        mutableStateOf(initialTab ?: capabilities.defaultTab)
    }
    val homeTab = stringResource(R.string.home)
    val statsTab = stringResource(R.string.stats)
    val logsTab = stringResource(R.string.logs)
    val settingsTab = stringResource(R.string.settings)
    val labels = remember(homeTab, statsTab, logsTab, settingsTab) {
        mapOf(
            MainTab.Home to homeTab,
            MainTab.Stats to statsTab,
            MainTab.Logs to logsTab,
            MainTab.Settings to settingsTab,
        )
    }
    val selectedIcons = remember {
        mapOf(
            MainTab.Home to Icons.Filled.Home,
            MainTab.Stats to Icons.Filled.Insights,
            MainTab.Logs to Icons.AutoMirrored.Filled.List,
            MainTab.Settings to Icons.Filled.Settings,
        )
    }
    val unselectedIcons = remember {
        mapOf(
            MainTab.Home to Icons.Outlined.Home,
            MainTab.Stats to Icons.Outlined.Insights,
            MainTab.Logs to Icons.AutoMirrored.Outlined.List,
            MainTab.Settings to Icons.Outlined.Settings,
        )
    }
    val context = LocalContext.current
    LaunchedEffect(capabilities.canUseDnsToggleSurfaces) {
        refreshShortcuts()
        RuntimeServiceController.sync(context.applicationContext)
    }
    val openSignIn = remember(context) {
        { purpose: ProviderLoginPurpose ->
            context.startActivity(ProviderLoginActivity.intent(context, purpose))
        }
    }
    // Change Provider → NextDNS without an account: ADNS's set-up flow (it applies the chosen profile).
    val onNavigateToProviders = remember(openSignIn) { { _: String -> openSignIn(ProviderLoginPurpose.SetUp) } }
    val nextDnsSessionManager = remember(context) {
        NextDnsSessionManager.getInstance(context.applicationContext)
    }
    val reauthenticationRequested by nextDnsSessionManager.reauthenticationRequested.collectAsState()

    if (reauthenticationRequested) {
        ConfirmationDialog(
            title = stringResource(R.string.nextdns_session_expired_title),
            body = stringResource(R.string.nextdns_session_expired_message),
            confirmLabel = stringResource(R.string.sign_in),
            onConfirm = {
                nextDnsSessionManager.dismissReauthenticationRequest()
                openSignIn(ProviderLoginPurpose.SignInAgain)
            },
            onDismiss = nextDnsSessionManager::dismissReauthenticationRequest,
        )
    }
    // The accounts for the arrows on Home and on the NextDNS page. What choosing a signed-out one asks for is answered here and nowhere
    // deeper: the arrow it was chosen from can be gone by then, because Home shows another account's part.
    val accountsViewModel: AccountsViewModel = viewModel(factory = AccountsViewModel.Factory)
    val accountsState by accountsViewModel.state.collectAsStateWithLifecycle()
    val accounts = AccountChoices(accountsState.accounts, accountsState.activeId, accountsViewModel::select)
    LaunchedEffect(accountsViewModel) {
        accountsViewModel.events.collect { event ->
            when (event) {
                is AccountsEvent.SignInAgain -> when (event.service) {
                    DnsService.NEXTDNS -> openSignIn(ProviderLoginPurpose.SignInAgain)
                    DnsService.ADGUARD -> context.startActivity(AdGuardSignInActivity.intent(context, event.id))
                }
            }
        }
    }
    val adGuardSession: AdGuardSessionViewModel = viewModel(factory = AdGuardSessionViewModel.Factory)
    val expiredAdGuardAccount by adGuardSession.expired.collectAsState()
    expiredAdGuardAccount?.let { account ->
        ConfirmationDialog(
            title = stringResource(R.string.adguard_session_expired_title),
            body = stringResource(R.string.adguard_session_expired_message),
            confirmLabel = stringResource(R.string.sign_in),
            onConfirm = {
                adGuardSession.dismiss()
                context.startActivity(AdGuardSignInActivity.intent(context, account))
            },
            onDismiss = adGuardSession::dismiss,
        )
    }
    val latestVersion = remember { mutableStateOf<String?>(null) }

    // checkForUpdate itself refuses in the foss flavor (shouldCheckForUpdates); the dialog only shows a result.
    LaunchedEffect(Unit) {
        checkForUpdate { version ->
            latestVersion.value = version
        }
    }

    latestVersion.value?.let { version ->
        UpdateDialog(
            version = version,
            onClose = { latestVersion.value = null }
        )
    }

    LaunchedEffect(capabilities.visibleTabs, capabilities.defaultTab) {
        selectedItem = resolveAvailableMainTab(selectedItem, capabilities)
    }

    // A number tapped in AdGuard's Stats tab or on a device's page in Settings opened Logs: Back then leads there again.
    var logsFrom by rememberSaveable { mutableStateOf<MainTab?>(null) }
    // "Check a domain" in Settings led to the switches on Home. Home is where Back leaves the app, so without this the check would be lost.
    var homeFrom by rememberSaveable { mutableStateOf<MainTab?>(null) }
    // A notice in another tab led to the account page: whoever has changed the setting there wants to see what became of the page.
    var accountFrom by rememberSaveable { mutableStateOf<MainTab?>(null) }
    val openAdGuardAccount = { from: MainTab ->
        settingsViewModel.setPage(SettingsViewModel.Page.ADGUARD_ACCOUNT)
        accountFrom = from
        selectedItem = MainTab.Settings
    }
    BackHandler(enabled = selectedItem != capabilities.defaultTab || homeFrom != null) {
        selectedItem = backTab(if (selectedItem == MainTab.Home) homeFrom else logsFrom, capabilities)
    }

    var isFloatingMenuVisible by remember { mutableStateOf(true) }
    var isStatsCardExpanded by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(selectedItem, settingsPage) {
        isFloatingMenuVisible = true
        if (selectedItem != MainTab.Stats) {
            isStatsCardExpanded = false
        }
        if (selectedItem != MainTab.Home) {
            homeFrom = null
        }
        // Anywhere else than on the way there and back, the account page is a page of Settings like the others.
        // Asked of the ViewModel itself: `settingsPage` still has the page before when this runs right after `openAdGuardAccount`.
        if (selectedItem != MainTab.Settings || settingsViewModel.page.value == SettingsViewModel.Page.MAIN) {
            accountFrom = null
        }
        // From Logs to the account page and back is still the same visit to Logs.
        if (selectedItem != MainTab.Logs && accountFrom != MainTab.Logs) {
            logsFrom = null
        }
    }

    // Servers, devices and switches can change in Settings: Home then reads them again at once.
    var settingsSeen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(selectedItem) { if (selectedItem == MainTab.Settings) settingsSeen = true }

    val homeScrollState = rememberLazyListState()
    val statsScrollState = rememberLazyListState()
    val adGuardStatsScroll = rememberAdGuardStatsScroll()

    val menuItems = remember(capabilities.visibleTabs, labels, selectedIcons, unselectedIcons) {
        capabilities.visibleTabs.map { tab ->
            FloatingMenuItem(
                id = tab,
                label = requireNotNull(labels[tab]),
                selectedIcon = requireNotNull(selectedIcons[tab]),
                unselectedIcon = requireNotNull(unselectedIcons[tab]),
            )
        }
    }

    Scaffold(
        bottomBar = {
            AnimatedVisibility(
                visible = isFloatingMenuVisible && !(
                    settingsPage != SettingsViewModel.Page.MAIN &&
                        selectedItem == MainTab.Settings
                    ) && !(
                    isStatsCardExpanded &&
                        selectedItem == MainTab.Stats
                    ),
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut()
            ) {
                ExpressiveFloatingMenu(
                    items = menuItems,
                    selectedItem = selectedItem,
                    onItemSelected = { item ->
                        if (
                            !needsNextDnsSession(item, capabilities) ||
                            nextDnsSessionManager.requestFeatureAccess()
                        ) {
                            selectedItem = item
                        }
                    }
                )
            }
        },
        contentWindowInsets = WindowInsets(0)
    ) { scaffoldPadding ->
        val innerPadding = steadyTabPadding(scaffoldPadding)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding()) // Ignore bottom padding
        ) {
            AnimatedContent(
                targetState = selectedItem,
                transitionSpec = {
                    ((fadeIn(animationSpec = tween(220)) +
                            scaleIn(
                                initialScale = 0.93f,
                                animationSpec = tween(300, easing = LinearOutSlowInEasing)
                            )) togetherWith
                            (fadeOut(animationSpec = tween(120)) +
                                    scaleOut(
                                        targetScale = 1.07f,
                                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                                    )))
                        .using(SizeTransform(clip = false))
                },
                label = "MainContentTransition"
            ) { targetIndex ->
                when (targetIndex) {
                    MainTab.Home -> {
                        val openSettings = { page: SettingsViewModel.Page ->
                            settingsViewModel.setPage(page)
                            selectedItem = MainTab.Settings
                        }
                        val vpnOn by vpn.collectAsStateWithLifecycle()
                        val adGuard = rememberAdGuardHomePart(
                            privateDnsOn = isEnabled.takeIf { capabilities.homeShowsPhone },
                            vpnOn = vpnOn,
                            takeChanged = { settingsSeen.also { settingsSeen = false } },
                            onSignInAgain = { account ->
                                context.startActivity(AdGuardSignInActivity.intent(context, account))
                            },
                            onOpenStats = { selectedItem = MainTab.Stats },
                            onOpenLogs = { selectedItem = MainTab.Logs },
                            onOpenServer = { openSettings(SettingsViewModel.Page.MAIN) },
                            onOpenAccount = { openAdGuardAccount(MainTab.Home) },
                            onOpenDevices = { hasServer, deviceId ->
                                // The Devices page lists one server's devices, so without a server that is chosen first.
                                openSettings(
                                    if (hasServer) SettingsViewModel.Page.ADGUARD_DEVICES else SettingsViewModel.Page.ADGUARD_SERVERS,
                                )
                                if (hasServer && deviceId != null) settingsViewModel.openAdGuardDevice(deviceId)
                            },
                            accounts = accounts,
                        )
                        HomeScreen(
                            isEnabled = isEnabled,
                            runningTime = runningTime,
                            onToggle = onToggle,
                            controlsEnabled = capabilities.canUseDnsToggleSurfaces,
                            server = server,
                            onEditClick = {
                                selectedItem = MainTab.Settings
                                onEditClick()
                            },
                            innerPadding = innerPadding,
                            onSettingsClick = {
                                selectedItem = MainTab.Settings
                            },
                            showPhone = capabilities.homeShowsPhone,
                            blocksNothing = adGuard?.blocksNothing == true,
                            vpnOn = vpnOn,
                            scrollState = homeScrollState,
                            onScrollVisibilityChange = { isVisible -> isFloatingMenuVisible = isVisible },
                            refreshing = adGuard?.refreshing == true,
                            onRefresh = adGuard?.onRefresh,
                            belowSwitch = adGuard?.items,
                            snackbarHostState = adGuard?.snackbar,
                            accounts = accounts,
                        )
                        adGuard?.overlay?.invoke()

                    }

                    MainTab.Stats -> when (capabilities.statsService) {
                        DnsService.ADGUARD -> AdGuardStatsScreen(
                            onSignInAgain = { account ->
                                context.startActivity(AdGuardSignInActivity.intent(context, account))
                            },
                            onOpenLogs = {
                                logsFrom = MainTab.Stats
                                selectedItem = MainTab.Logs
                            },
                            onOpenAccount = { openAdGuardAccount(MainTab.Stats) },
                            innerPadding = innerPadding,
                            scroll = adGuardStatsScroll,
                            onScrollVisibilityChange = { isVisible -> isFloatingMenuVisible = isVisible },
                            onExpandedChange = { isExpanded -> isStatsCardExpanded = isExpanded },
                        )
                        DnsService.NEXTDNS, null -> StatsScreen(
                            innerPadding = innerPadding,
                            scrollState = statsScrollState,
                            onScrollVisibilityChange = { isVisible -> isFloatingMenuVisible = isVisible },
                            onExpandedChange = { isExpanded -> isStatsCardExpanded = isExpanded }
                        )
                    }

                    MainTab.Logs -> when (capabilities.logsService) {
                        DnsService.ADGUARD -> AdGuardLogsScreen(
                            onSignInAgain = { account ->
                                context.startActivity(AdGuardSignInActivity.intent(context, account))
                            },
                            onOpenCategory = { category ->
                                settingsViewModel.openAdGuardCategory(category)
                                selectedItem = MainTab.Settings
                            },
                            onOpenAccount = { openAdGuardAccount(MainTab.Logs) },
                            innerPadding = innerPadding,
                            onScrollVisibilityChange = { isVisible -> isFloatingMenuVisible = isVisible },
                        )
                        DnsService.NEXTDNS, null -> LogsScreen(
                            onBack = null,
                            profileState = profileSession,
                            innerPadding = innerPadding,
                            onScrollVisibilityChange = { isVisible -> isFloatingMenuVisible = isVisible }
                        )
                    }

                    MainTab.Settings -> {
                        SettingsTabRouter(
                            onNavigateToProvidersActivity = onNavigateToProviders,
                            onOpenSignIn = openSignIn,
                            onOpenAdGuardSignIn = { target ->
                                context.startActivity(AdGuardSignInActivity.intent(context, target))
                            },
                            onOpenAdGuardLogs = {
                                logsFrom = MainTab.Settings
                                selectedItem = MainTab.Logs
                            },
                            onOpenHome = {
                                homeFrom = MainTab.Settings
                                selectedItem = MainTab.Home
                            },
                            onLeaveAdGuardAccount = accountFrom?.let { from ->
                                {
                                    settingsViewModel.setPage(SettingsViewModel.Page.MAIN)
                                    selectedItem = backTab(from, capabilities)
                                }
                            },
                            privateDnsOn = isEnabled.takeIf { capabilities.homeShowsPhone },
                            accounts = accounts,
                            innerPadding = innerPadding,
                            onScrollVisibilityChange = { isVisible -> isFloatingMenuVisible = isVisible }
                        )
                    }
                }
            }
        }

    }
}


@Preview(showBackground = true)
@Composable
fun GreetingPreview() {
    AdnsTheme {
        Greeting(
            isEnabled = true,
            runningTime = MutableStateFlow("00:05:23"),
            vpn = MutableStateFlow(false),
            refreshShortcuts = {},
            onToggle = {},
            server = "dns.example",
            capabilities = AppCapabilities(
                canControlPrivateDns = true,
                canUseDnsToggleSurfaces = true,
                canManageNextDns = false,
                canUseDashboardOnly = false,
                showNextDnsSettings = false,
                showHome = true,
                homeShowsPhone = true,
                showStats = false,
                showLogs = false,
                statsService = null,
                logsService = null,
                showActivationWarning = false,
                canRunRuntimeMonitor = true,
                canUseWifiRules = true,
                defaultTab = MainTab.Home,
                visibleTabs = listOf(MainTab.Home, MainTab.Settings),
                startupDestination = AppDestination.Main(MainTab.Home),
            ),
        )
    }
}
