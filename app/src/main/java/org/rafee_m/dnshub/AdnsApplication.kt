package org.rafee_m.dnshub

import android.app.Application
import org.rafee_m.dnshub.data.Locales
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.data.runtime.RuntimeMonitoringRepositories
import org.rafee_m.dnshub.data.wifi.WifiRulesRepositories

class AdnsApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        ApiClient.init(this)
        Locales.init(this)
        RuntimeMonitoringRepositories.getInstance(this)
        WifiRulesRepositories.getInstance(this)
    }
}
