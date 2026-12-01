package org.rafee_m.dnshub.data

import android.content.Context
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.activation.ActivationRepositories
import org.rafee_m.dnshub.data.nextdns.auth.NextDnsSessionManager
import org.rafee_m.dnshub.data.provider.ProviderSelectionRepositories
import org.rafee_m.dnshub.domain.AppCapabilityRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

object AppRuntimeRepositories {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * The app's one long-lived coroutine scope (CLAUDE.md §8): for short work that must finish even when the screen
     * that started it is gone, e.g. revoking an AdGuard token after the user cancelled a sign-in. A `SupervisorJob`
     * keeps one failed job from cancelling the others.
     */
    val appScope: CoroutineScope get() = scope

    @Volatile
    private var capabilities: AppCapabilityRepository? = null

    fun capabilities(context: Context): AppCapabilityRepository {
        val appContext = context.applicationContext
        return capabilities ?: synchronized(this) {
            capabilities ?: AppCapabilityRepository(
                activation = ActivationRepositories.getInstance(appContext).state,
                provider = ProviderSelectionRepositories.getInstance(appContext).selection,
                activeAccount = AccountRepositories.getInstance(appContext).active,
                nextDnsSession = NextDnsSessionManager.getInstance(appContext).state,
                scope = scope,
            ).also { capabilities = it }
        }
    }
}
