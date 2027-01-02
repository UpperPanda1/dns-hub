package org.rafee_m.dnshub.data.runtime

data class RuntimeMonitoringPreferences(
    val stateNotificationEnabled: Boolean = false,
    val wifiRulesEnabled: Boolean = false,
)

enum class RuntimeMonitorReason {
    StateNotification,
    WifiRules,
}

enum class NotificationPermissionState {
    NotRequired,
    Granted,
    Denied,
}

enum class NotificationChannelState {
    Missing,
    Enabled,
    Disabled,
}

enum class RuntimeServiceFailure {
    StartNotAllowed,
    MissingPermission,
    Unknown,
}

data class RuntimeMonitoringSystemState(
    val notificationPermission: NotificationPermissionState =
        NotificationPermissionState.NotRequired,
    val appNotificationsEnabled: Boolean = true,
    val stateChannel: NotificationChannelState = NotificationChannelState.Missing,
    val batteryOptimizationIgnored: Boolean = false,
    val serviceRunning: Boolean = false,
    val serviceFailure: RuntimeServiceFailure? = null,
)

data class RuntimeMonitoringState(
    val stateNotificationEnabled: Boolean,
    val wifiRulesEnabled: Boolean,
    val notificationPermission: NotificationPermissionState,
    val appNotificationsEnabled: Boolean,
    val stateChannel: NotificationChannelState,
    val batteryOptimizationIgnored: Boolean,
    val requestedReasons: Set<RuntimeMonitorReason>,
    val activeReasons: Set<RuntimeMonitorReason>,
    val serviceRunning: Boolean,
    val serviceFailure: RuntimeServiceFailure?,
)

fun deriveRuntimeMonitoringState(
    preferences: RuntimeMonitoringPreferences,
    system: RuntimeMonitoringSystemState,
    canRunRuntimeMonitor: Boolean,
    canUseWifiRules: Boolean,
): RuntimeMonitoringState {
    val requestedReasons = buildSet {
        if (preferences.stateNotificationEnabled) {
            add(RuntimeMonitorReason.StateNotification)
        }
        if (preferences.wifiRulesEnabled) {
            add(RuntimeMonitorReason.WifiRules)
        }
    }
    val activeReasons = buildSet {
        if (
            RuntimeMonitorReason.StateNotification in requestedReasons &&
            canRunRuntimeMonitor
        ) {
            add(RuntimeMonitorReason.StateNotification)
        }
        if (RuntimeMonitorReason.WifiRules in requestedReasons && canUseWifiRules) {
            add(RuntimeMonitorReason.WifiRules)
        }
    }
    return RuntimeMonitoringState(
        stateNotificationEnabled = preferences.stateNotificationEnabled,
        wifiRulesEnabled = preferences.wifiRulesEnabled,
        notificationPermission = system.notificationPermission,
        appNotificationsEnabled = system.appNotificationsEnabled,
        stateChannel = system.stateChannel,
        batteryOptimizationIgnored = system.batteryOptimizationIgnored,
        requestedReasons = requestedReasons,
        activeReasons = activeReasons,
        serviceRunning = system.serviceRunning,
        serviceFailure = system.serviceFailure,
    )
}

/**
 * What the background service has to do right now.
 *
 * @param recoveryRequired a Wi-Fi rule has switched Private DNS off, and the rules can't look after it any more: bring it back, then stop.
 */
data class RuntimeServicePlan(
    val activeReasons: Set<RuntimeMonitorReason>,
    val recoveryRequired: Boolean,
) {
    val shouldRun: Boolean
        get() = activeReasons.isNotEmpty() || recoveryRequired
}

/**
 * Why the service runs, if at all.
 *
 * **Bringing Private DNS back needs only the permission to write it** ([canRunRuntimeMonitor]). Location is needed to *read the name* of a
 * Wi-Fi, never to restore. Until 2027-01-02 both asked for location: with Location switched off in a chosen Wi-Fi the service ended, and
 * Private DNS stayed off everywhere without a word.
 *
 * @param canUseWifiRules the permission to write Private DNS **and** the one for the precise location. Not the switch for Location itself:
 *   with that off the rules keep waiting, so they work again as soon as it is on.
 * @param wifiReasonAllowed `false` when Android started the app itself and the location permission is only for an open app.
 */
fun deriveRuntimeServicePlan(
    preferences: RuntimeMonitoringPreferences,
    canRunRuntimeMonitor: Boolean,
    canUseWifiRules: Boolean,
    wifiReasonAllowed: Boolean,
    hasPendingWifiSuspension: Boolean,
): RuntimeServicePlan {
    val activeReasons = buildSet {
        if (preferences.stateNotificationEnabled && canRunRuntimeMonitor) {
            add(RuntimeMonitorReason.StateNotification)
        }
        if (
            preferences.wifiRulesEnabled &&
            canUseWifiRules &&
            wifiReasonAllowed
        ) {
            add(RuntimeMonitorReason.WifiRules)
        }
    }
    return RuntimeServicePlan(
        activeReasons = activeReasons,
        recoveryRequired = hasPendingWifiSuspension &&
            canRunRuntimeMonitor &&
            RuntimeMonitorReason.WifiRules !in activeReasons,
    )
}

/**
 * Whether the rules may run when Android, not the user, starts the app (after a reboot or an update): Android 10 and newer then ask for
 * "Allow all the time". Location itself may be switched off: the rules wait until it is on again.
 */
fun canResumeWifiRulesFromBoot(
    sdkInt: Int,
    hasFineLocation: Boolean,
    hasBackgroundLocation: Boolean,
): Boolean = hasFineLocation && (
    sdkInt < BACKGROUND_LOCATION_MIN_SDK || hasBackgroundLocation
)

private const val BACKGROUND_LOCATION_MIN_SDK = 29
