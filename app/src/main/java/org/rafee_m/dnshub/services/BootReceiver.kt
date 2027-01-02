package org.rafee_m.dnshub.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.rafee_m.dnshub.data.runtime.RuntimeServiceController

/**
 * Starts the background service again when Android has ended it without the user's doing: after a reboot, and after an update of the app.
 *
 * An update ends every service of an app, and Android doesn't bring them back; it only sends `MY_PACKAGE_REPLACED` to the new version.
 * Without it the notification and the Wi-Fi rules were gone until the app was opened, and a pause of Private DNS lasted. Android allows
 * starting a foreground service from both messages:
 * https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start#background-start-restriction-exemptions
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (restartsService(intent.action)) RuntimeServiceController.syncFromBoot(context)
    }
}

/** Both are protected: only Android itself may send them, although the receiver has to be exported (CLAUDE.md §11). */
internal fun restartsService(action: String?): Boolean =
    action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED
