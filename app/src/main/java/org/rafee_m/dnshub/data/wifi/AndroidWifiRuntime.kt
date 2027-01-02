package org.rafee_m.dnshub.data.wifi

import android.content.Context
import org.rafee_m.dnshub.data.dns.AndroidPrivateDnsSettings
import org.rafee_m.dnshub.data.dns.DnsDisableBehaviorRepositories
import org.rafee_m.dnshub.data.dns.PrivateDnsController
import org.rafee_m.dnshub.data.provider.ProviderSelectionRepositories

object WifiRuleCoordinators {
    @Volatile
    private var instance: WifiRuleCoordinator? = null

    fun getInstance(context: Context): WifiRuleCoordinator = instance ?: synchronized(this) {
        val disableBehaviorRepository = DnsDisableBehaviorRepositories.getInstance(context)
        instance ?: WifiRuleCoordinator(
            repository = WifiRulesRepositories.getInstance(context),
            privateDnsControl = PrivateDnsController(
                AndroidPrivateDnsSettings(context.applicationContext.contentResolver)
            ),
            disableBehavior = { disableBehaviorRepository.behavior.value },
            selectedHostname = { ProviderSelectionRepositories.getInstance(context).resolvedHostname.value },
        ).also { instance = it }
    }
}

object ConnectedWifiObservers {
    @Volatile
    private var instance: ConnectedWifiObserver? = null

    fun getInstance(context: Context): ConnectedWifiObserver = instance ?: synchronized(this) {
        instance ?: AndroidConnectedWifiObserver(context.applicationContext)
            .also { instance = it }
    }
}
