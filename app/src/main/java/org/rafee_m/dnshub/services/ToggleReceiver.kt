package org.rafee_m.dnshub.services

import android.content.BroadcastReceiver
import android.widget.Toast
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.AppRuntimeRepositories
import org.rafee_m.dnshub.data.DnsRepository
import org.rafee_m.dnshub.data.activation.ActivationRepositories
import org.rafee_m.dnshub.data.dns.DnsConfigurationResult
import org.rafee_m.dnshub.data.localization.localizedContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Switches Private DNS for the notification's button and the launcher shortcut.
 *
 * Without the permission it only says so. It can't open the app: since Android 12 a receiver behind a notification may not start an activity
 * (https://developer.android.com/about/versions/12/behavior-changes-12#notification-trampolines), and the attempt did nothing at all.
 */
class ToggleReceiver : BroadcastReceiver() {
    override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) {
        if (intent?.action == ACTION_TOGGLE_DNS) {
            val safeContext = context ?: return
            ActivationRepositories.getInstance(safeContext).refreshPermission()
            if (!AppRuntimeRepositories.capabilities(safeContext).current().canUseDnsToggleSurfaces) {
                sayActivationRequired(safeContext)
                return
            }

            val pendingResult = goAsync()
            val repository = DnsRepository(safeContext)

            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    if (repository.toggle() == DnsConfigurationResult.PermissionMissing) {
                        withContext(Dispatchers.Main) { sayActivationRequired(safeContext) }
                    }
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    companion object {
        const val ACTION_TOGGLE_DNS = "org.rafee_m.dnshub.action.TOGGLE_DNS"

        private fun sayActivationRequired(context: android.content.Context) {
            Toast.makeText(context, localizedContext(context).getString(R.string.activation_required), Toast.LENGTH_LONG).show()
        }
    }
}
