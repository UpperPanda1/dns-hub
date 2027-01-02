package org.rafee_m.dnshub.data.runtime

import org.rafee_m.dnshub.data.wifi.WifiRuleStatus

enum class RuntimeNotificationMessage {
    DnsEnabled,
    DnsDisabled,
    WifiMonitoring,
    WifiNeedsLocation,
    WifiSuspended,
    WifiExternalChange,
}

data class RuntimeNotificationPresentation(
    val message: RuntimeNotificationMessage,
    val showToggleAction: Boolean,
)

fun deriveRuntimeNotificationPresentation(
    reasons: Set<RuntimeMonitorReason>,
    selectedDnsActive: Boolean,
    wifiStatus: WifiRuleStatus,
    canToggle: Boolean,
): RuntimeNotificationPresentation {
    val message = when {
        wifiStatus is WifiRuleStatus.Suspended -> RuntimeNotificationMessage.WifiSuspended
        wifiStatus == WifiRuleStatus.ExternalChangeDetected ->
            RuntimeNotificationMessage.WifiExternalChange
        RuntimeMonitorReason.StateNotification in reasons -> {
            if (selectedDnsActive) {
                RuntimeNotificationMessage.DnsEnabled
            } else {
                RuntimeNotificationMessage.DnsDisabled
            }
        }
        // With Location off Android hides the Wi-Fi's name: the rules wait, they don't watch.
        wifiStatus == WifiRuleStatus.LocationServicesDisabled -> RuntimeNotificationMessage.WifiNeedsLocation
        else -> RuntimeNotificationMessage.WifiMonitoring
    }
    return RuntimeNotificationPresentation(
        message = message,
        showToggleAction = canToggle,
    )
}
