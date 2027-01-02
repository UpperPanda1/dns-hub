package org.rafee_m.dnshub.services

import android.Manifest
import android.app.Notification
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import androidx.annotation.RequiresApi
import org.rafee_m.dnshub.data.AppRuntimeRepositories
import org.rafee_m.dnshub.data.DnsRepository
import org.rafee_m.dnshub.data.PrivateDnsObservation
import org.rafee_m.dnshub.data.activation.ActivationRepositories
import org.rafee_m.dnshub.data.dns.DnsDisableBehaviorRepositories
import org.rafee_m.dnshub.data.runtime.RuntimeMonitorReason
import org.rafee_m.dnshub.data.runtime.RuntimeMonitoringRepositories
import org.rafee_m.dnshub.data.runtime.RuntimeNotificationFactory
import org.rafee_m.dnshub.data.runtime.RuntimeNotifications
import org.rafee_m.dnshub.data.runtime.RuntimeServicePlan
import org.rafee_m.dnshub.data.runtime.deriveRuntimeServicePlan
import org.rafee_m.dnshub.data.runtime.classifyRuntimeServiceFailure
import org.rafee_m.dnshub.data.wifi.ConnectedWifiIdentity
import org.rafee_m.dnshub.data.wifi.ConnectedWifiObservers
import org.rafee_m.dnshub.data.wifi.WifiRuleCoordinators
import org.rafee_m.dnshub.data.wifi.WifiRuleStatus
import org.rafee_m.dnshub.data.wifi.WifiRulesRepositories
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class DnsRuntimeService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val wifiReasonAllowed = MutableStateFlow(false)
    private val dnsObservation = MutableStateFlow<PrivateDnsObservation>(
        PrivateDnsObservation.PermissionMissing
    )
    private var collectorsStarted = false
    private var stopping = false
    private var lastStartId = 0
    private var wifiWorkMode = WifiWorkMode.None
    private var wifiJob: Job? = null
    private var currentPlan = RuntimeServicePlan(emptySet(), recoveryRequired = false)
    private var selectedDnsActive = false

    private val runtimeRepository by lazy {
        RuntimeMonitoringRepositories.getInstance(applicationContext)
    }
    private val rulesRepository by lazy {
        WifiRulesRepositories.getInstance(applicationContext)
    }
    private val disableBehaviorRepository by lazy {
        DnsDisableBehaviorRepositories.getInstance(applicationContext)
    }
    private val capabilitiesRepository by lazy {
        AppRuntimeRepositories.capabilities(applicationContext)
    }
    private val wifiCoordinator by lazy {
        WifiRuleCoordinators.getInstance(applicationContext)
    }
    private val wifiObserver by lazy {
        ConnectedWifiObservers.getInstance(applicationContext)
    }
    private val dnsRepository by lazy { DnsRepository(applicationContext) }
    private val notificationFactory by lazy { RuntimeNotificationFactory(applicationContext) }

    override fun onBind(intent: Intent?): IBinder? = null

    /**
     * Every start ends in `startForeground`, also when there is nothing to do any more: the settings may have changed between the request
     * and this call, and Android ends an app whose service stops without having shown its notification
     * (https://developer.android.com/develop/background-work/services/fgs/launch).
     */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        stopping = false
        lastStartId = startId
        val explicitSync = intent?.action == ACTION_SYNC
        if (explicitSync) {
            wifiReasonAllowed.value = intent.getBooleanExtra(
                EXTRA_WIFI_REASON_ALLOWED,
                false,
            )
        }
        currentPlan = calculatePlan()
        if (!enterForeground()) return START_NOT_STICKY
        if (!currentPlan.shouldRun) {
            stopRuntime()
            return START_NOT_STICKY
        }
        startCollectors()
        updateWifiWork(currentPlan, forceRefresh = explicitSync)
        return START_REDELIVER_INTENT
    }

    override fun onDestroy() {
        runtimeRepository.setServiceRunning(false)
        wifiJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startCollectors() {
        if (collectorsStarted) return
        collectorsStarted = true

        serviceScope.launch {
            combine(
                runtimeRepository.preferences,
                capabilitiesRepository.state,
                rulesRepository.state,
                wifiReasonAllowed,
            ) { preferences, capabilities, rules, allowWifi ->
                deriveRuntimeServicePlan(
                    preferences = preferences,
                    canRunRuntimeMonitor = capabilities.canRunRuntimeMonitor,
                    canUseWifiRules = capabilities.canUseWifiRules && hasFineLocation(),
                    wifiReasonAllowed = allowWifi,
                    hasPendingWifiSuspension = rules.suspension != null,
                )
            }.collect { plan ->
                // On its way out. A request that came after that has its own `onStartCommand`.
                if (stopping) return@collect
                currentPlan = plan
                if (!plan.shouldRun) {
                    stopRuntime()
                } else if (enterForeground()) {
                    updateWifiWork(currentPlan)
                }
            }
        }

        serviceScope.launch {
            dnsRepository.getDnsRuntimeStateFlow().collect { state ->
                dnsObservation.value = state.observation
                selectedDnsActive = state.selectedResolverActive
                wifiCoordinator.updateRestoreHostname(state.selectedHostname)
                refreshNotification()
            }
        }

        serviceScope.launch {
            wifiCoordinator.status.collect {
                refreshNotification()
            }
        }
    }

    private fun updateWifiWork(
        plan: RuntimeServicePlan,
        forceRefresh: Boolean = false,
    ) {
        val wantedMode = when {
            RuntimeMonitorReason.WifiRules in plan.activeReasons -> WifiWorkMode.Monitoring
            plan.recoveryRequired -> WifiWorkMode.Recovery
            else -> WifiWorkMode.None
        }
        if (wifiWorkMode == wantedMode && !forceRefresh) return
        wifiWorkMode = wantedMode
        wifiJob?.cancel()
        wifiJob = when (wantedMode) {
            WifiWorkMode.None -> null
            WifiWorkMode.Recovery -> serviceScope.launch {
                val status = wifiCoordinator.reconcile(
                    enabled = false,
                    canControl = capabilitiesRepository.current().canUseWifiRules,
                    identity = ConnectedWifiIdentity.RedactedOrUnknown,
                )
                refreshActivationIfNeeded(status)
            }
            WifiWorkMode.Monitoring -> serviceScope.launch wifiMonitoring@ {
                val ruleChanges = combine(
                    rulesRepository.state.map { it.configuration }.distinctUntilChanged(),
                    disableBehaviorRepository.behavior,
                ) { _, _ -> Unit }
                combine(
                    wifiObserver.identity,
                    ruleChanges,
                    runtimeRepository.preferences,
                    capabilitiesRepository.state,
                    dnsObservation,
                ) { identity, _, preferences, capabilities, _ ->
                    WifiInput(
                        identity = identity,
                        enabled = preferences.wifiRulesEnabled,
                        canControl = capabilities.canUseWifiRules,
                    )
                }.collect { input ->
                    val status = wifiCoordinator.reconcile(
                        enabled = input.enabled,
                        canControl = input.canControl,
                        identity = input.identity,
                    )
                    refreshActivationIfNeeded(status)
                    if (!hasFineLocation()) {
                        val planAfterRevocation = calculatePlan()
                        currentPlan = planAfterRevocation
                        wifiWorkMode = WifiWorkMode.None
                        if (planAfterRevocation.shouldRun) {
                            if (!enterForeground()) return@collect
                        } else {
                            stopRuntime()
                        }
                        this@wifiMonitoring.cancel()
                    }
                }
            }
        }
    }

    private fun calculatePlan(): RuntimeServicePlan {
        val capabilities = capabilitiesRepository.current()
        return deriveRuntimeServicePlan(
            preferences = runtimeRepository.preferences.value,
            canRunRuntimeMonitor = capabilities.canRunRuntimeMonitor,
            canUseWifiRules = capabilities.canUseWifiRules && hasFineLocation(),
            wifiReasonAllowed = wifiReasonAllowed.value,
            hasPendingWifiSuspension = rulesRepository.state.value.suspension != null,
        )
    }

    private fun startAsForeground(plan: RuntimeServicePlan) {
        val notification = buildNotification(plan)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                RuntimeNotifications.NOTIFICATION_ID,
                notification,
                foregroundServiceType(plan),
            )
        } else {
            startForeground(RuntimeNotifications.NOTIFICATION_ID, notification)
        }
    }

    /**
     * Shows the notification for [currentPlan]. Android can refuse the type "location", for example when it has started the service again by
     * itself and location is only allowed while the app is open. Then the rest goes on without the rules: the notification, and bringing
     * back what a rule had paused.
     */
    private fun enterForeground(): Boolean {
        if (startAsForegroundSafely(currentPlan)) return true
        if (RuntimeMonitorReason.WifiRules in currentPlan.activeReasons) {
            wifiReasonAllowed.value = false
            currentPlan = calculatePlan()
            if (currentPlan.shouldRun && startAsForegroundSafely(currentPlan)) return true
        }
        stopRuntime()
        return false
    }

    private fun startAsForegroundSafely(plan: RuntimeServicePlan): Boolean = try {
        startAsForeground(plan)
        runtimeRepository.setServiceRunning(true)
        runtimeRepository.setServiceFailure(null)
        true
    } catch (error: RuntimeException) {
        runtimeRepository.setServiceFailure(classifyRuntimeServiceFailure(error))
        android.util.Log.e(TAG, "Unable to enter foreground runtime mode", error)
        false
    }

    private fun refreshNotification() {
        if (!currentPlan.shouldRun || stopping) return
        val notification = buildNotification(currentPlan)
        getSystemService(android.app.NotificationManager::class.java)?.notify(
            RuntimeNotifications.NOTIFICATION_ID,
            notification,
        )
    }

    private fun buildNotification(plan: RuntimeServicePlan): Notification =
        notificationFactory.build(
            reasons = plan.activeReasons,
            selectedDnsActive = selectedDnsActive,
            wifiStatus = wifiCoordinator.status.value,
            canToggle = capabilitiesRepository.current().canUseDnsToggleSurfaces,
        )

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun foregroundServiceType(plan: RuntimeServicePlan): Int {
        var type = 0
        // Only the rules read a Wi-Fi's name. Bringing Private DNS back doesn't, and asking for the type "location" without the right to it
        // would be refused.
        val needsLocation = RuntimeMonitorReason.WifiRules in plan.activeReasons && hasFineLocation()
        if (needsLocation) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        }
        return type
    }

    private fun hasFineLocation(): Boolean = ContextCompat.checkSelfPermission(
        this,
        Manifest.permission.ACCESS_FINE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED

    private fun refreshActivationIfNeeded(status: WifiRuleStatus) {
        if (status == WifiRuleStatus.ActivationRequired) {
            ActivationRepositories.getInstance(applicationContext).refreshPermission()
        }
    }

    private fun stopRuntime() {
        if (stopping) return
        stopping = true
        runtimeRepository.setServiceRunning(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        notificationFactory.cancel()
        // With its number: a request that is already on its way keeps the service, which then decides again.
        stopSelf(lastStartId)
    }

    private enum class WifiWorkMode {
        None,
        Monitoring,
        Recovery,
    }

    private data class WifiInput(
        val identity: ConnectedWifiIdentity,
        val enabled: Boolean,
        val canControl: Boolean,
    )

    companion object {
        private const val TAG = "DnsRuntimeService"
        const val ACTION_SYNC = "org.rafee_m.dnshub.action.SYNC_RUNTIME_MONITOR"
        const val EXTRA_WIFI_REASON_ALLOWED = "wifi_reason_allowed"
    }
}
