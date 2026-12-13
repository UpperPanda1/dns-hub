package org.rafee_m.dnshub.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.database.ContentObserver
import android.graphics.drawable.Icon
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.quicksettings.TileService
import android.util.Log
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.activation.ActivationRepositories
import org.rafee_m.dnshub.data.dns.AndroidPrivateDnsSettings
import org.rafee_m.dnshub.data.dns.DnsConfigurationRepository
import org.rafee_m.dnshub.data.dns.DnsConfigurationResult
import org.rafee_m.dnshub.data.dns.DnsDisableBehaviorRepositories
import org.rafee_m.dnshub.data.dns.DnsWriteResult
import org.rafee_m.dnshub.data.dns.PrivateDnsController
import org.rafee_m.dnshub.data.provider.DnsProviderSelection
import org.rafee_m.dnshub.data.provider.ProviderId
import org.rafee_m.dnshub.data.provider.ProviderSelectionRepositories
import org.rafee_m.dnshub.data.provider.ProviderSelectionUpdateResult
import org.rafee_m.dnshub.data.runtime.RuntimeServiceController
import org.rafee_m.dnshub.data.wifi.WifiRuleCoordinators
import org.rafee_m.dnshub.services.AdnsTileService
import org.rafee_m.dnshub.services.ShortcutToggleActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

class DnsRepository(rawContext: Context) {
    private val context: Context = org.rafee_m.dnshub.data.localization.localizedContext(rawContext)
    private val resolver = context.contentResolver
    private val sharedPrefs = context.getSharedPreferences("adns_settings", Context.MODE_PRIVATE)
    private val repositoryScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val activationRepository = ActivationRepositories.getInstance(context)
    private val providerSelectionRepository =
        ProviderSelectionRepositories.getInstance(context)
    private val privateDnsController = PrivateDnsController(
        AndroidPrivateDnsSettings(resolver)
    )
    private val disableBehaviorRepository =
        DnsDisableBehaviorRepositories.getInstance(context)
    private val configurationRepository = DnsConfigurationRepository(
        selectionRepository = providerSelectionRepository,
        privateDnsControl = privateDnsController,
        disableBehavior = { disableBehaviorRepository.behavior.value },
    )

    fun isAdBlockingActive(): Boolean {
        return isSelectedPrivateDnsActive(readPrivateDnsObservation(), getDnsUrl())
    }

    private fun observePrivateDns(): Flow<PrivateDnsObservation> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(readPrivateDnsObservation())
            }
        }

        resolver.registerContentObserver(
            Settings.Global.getUriFor(AndroidPrivateDnsSettings.MODE_KEY),
            false,
            observer,
        )
        resolver.registerContentObserver(
            Settings.Global.getUriFor(AndroidPrivateDnsSettings.SPECIFIER_KEY),
            false,
            observer,
        )

        trySend(readPrivateDnsObservation())

        awaitClose {
            resolver.unregisterContentObserver(observer)
        }

    }.distinctUntilChanged()

    data class RuntimeDnsState(
        val observation: PrivateDnsObservation,
        val selectedHostname: String,
        val selectedResolverActive: Boolean,
    )

    fun getDnsRuntimeStateFlow(): Flow<RuntimeDnsState> = combine(
        observePrivateDns(),
        getDnsUrlFlow(),
    ) { observation, selectedHostname ->
        RuntimeDnsState(
            observation = observation,
            selectedHostname = selectedHostname,
            selectedResolverActive = isSelectedPrivateDnsActive(
                observation,
                selectedHostname,
            ),
        )
    }.distinctUntilChanged().onEach { state ->
        val isActive = state.selectedResolverActive
        if (!isActive) {
            saveStartTime(0L)
        } else if (getStartTime() == 0L) {
            saveStartTime(System.currentTimeMillis())
        }
        repositoryScope.launch {
            updateShortcuts()
        }
    }

    fun getDnsStatusFlow(): Flow<Boolean> = getDnsRuntimeStateFlow()
        .map { it.selectedResolverActive }
        .distinctUntilChanged()

    fun readPrivateDnsObservation(): PrivateDnsObservation =
        privateDnsController.observe().also { observation ->
            if (observation == PrivateDnsObservation.PermissionMissing) {
                activationRepository.refreshPermission()
            }
        }

    suspend fun toggle(): DnsConfigurationResult {
        if (!canControlPrivateDns()) return DnsConfigurationResult.PermissionMissing
        return configurationRepository.toggle().also(::onConfigurationResult)
    }

    suspend fun setEnabled(enabled: Boolean): DnsConfigurationResult {
        if (!canControlPrivateDns()) return DnsConfigurationResult.PermissionMissing
        val result = if (enabled) {
            when (val write = privateDnsController.enable(getDnsUrl())) {
                is DnsWriteResult.Success -> DnsConfigurationResult.StateChanged(write.observation)
                DnsWriteResult.PermissionMissing -> DnsConfigurationResult.PermissionMissing
                DnsWriteResult.MissingHostname -> DnsConfigurationResult.MissingHostname
                is DnsWriteResult.Failure,
                is DnsWriteResult.Rejected,
                -> DnsConfigurationResult.WriteFailed(write)
            }
        } else {
            when (
                val write = privateDnsController.disable(disableBehaviorRepository.behavior.value)
            ) {
                is DnsWriteResult.Success -> DnsConfigurationResult.StateChanged(write.observation)
                DnsWriteResult.PermissionMissing -> DnsConfigurationResult.PermissionMissing
                DnsWriteResult.MissingHostname -> DnsConfigurationResult.MissingHostname
                is DnsWriteResult.Failure,
                is DnsWriteResult.Rejected,
                -> DnsConfigurationResult.WriteFailed(write)
            }
        }
        onConfigurationResult(result)
        return result
    }

    suspend fun changeSelection(
        selection: DnsProviderSelection,
    ): DnsConfigurationResult {
        if (!canControlPrivateDns()) return DnsConfigurationResult.PermissionMissing
        return configurationRepository
            .changeSelection(selection)
            .also(::onConfigurationResult)
    }

    /**
     * Selects the account-based provider [providerId] with [hostname] (e.g. a NextDNS profile or an AdGuard device)
     * and writes it to Private DNS when DNS Hub's resolver is on. Only [providerId]'s saved hostname changes (D19).
     */
    suspend fun changeEnhancedSelection(providerId: ProviderId, hostname: String): DnsConfigurationResult {
        if (!canControlPrivateDns()) return DnsConfigurationResult.PermissionMissing
        return configurationRepository.changeEnhancedSelection(
            providerId = providerId,
            hostname = hostname,
        ).also(::onConfigurationResult)
    }

    /** As [changeEnhancedSelection], but only saved (no permission to write Private DNS: dashboard-only mode). */
    fun stageEnhancedSelection(providerId: ProviderId, hostname: String): ProviderSelectionUpdateResult {
        val hostnameResult = providerSelectionRepository.setEnhancedHostname(providerId, hostname)
        if (hostnameResult !is ProviderSelectionUpdateResult.Saved) return hostnameResult
        return providerSelectionRepository.save(DnsProviderSelection.Enhanced(providerId))
    }

    fun stageSelection(selection: DnsProviderSelection): ProviderSelectionUpdateResult =
        providerSelectionRepository.save(selection)

    /** Saves [providerId]'s hostname (`null` clears it) without changing the selection or Private DNS. */
    fun saveEnhancedHostname(providerId: ProviderId, hostname: String?): ProviderSelectionUpdateResult =
        providerSelectionRepository.setEnhancedHostname(providerId, hostname)

    /** [providerId]'s saved hostname, whether or not that provider is selected now. */
    fun enhancedHostname(providerId: ProviderId): String? =
        providerSelectionRepository.enhancedHostname(providerId)

    fun currentSelection(): DnsProviderSelection =
        providerSelectionRepository.selection.value

    fun getSelectionFlow() = providerSelectionRepository.selection

    fun getDisableBehaviorFlow() = disableBehaviorRepository.behavior

    fun setDisableBehavior(value: org.rafee_m.dnshub.data.dns.DnsDisableBehavior) {
        disableBehaviorRepository.set(value)
    }

    private fun canControlPrivateDns(): Boolean {
        activationRepository.refreshPermission()
        return activationRepository.state.value.canControlPrivateDns
    }

    fun getDnsUrl(): String? {
        return providerSelectionRepository.resolvedHostname.value
    }

    fun getDnsUrlFlow(): Flow<String> = providerSelectionRepository
        .resolvedHostname
        .filterNotNull()
        .distinctUntilChanged()

    private fun onConfigurationResult(result: DnsConfigurationResult) {
        if (result == DnsConfigurationResult.PermissionMissing) {
            activationRepository.refreshPermission()
            updateShortcuts()
            RuntimeServiceController.sync(context)
            return
        }
        if (
            result is DnsConfigurationResult.StateChanged ||
            result is DnsConfigurationResult.Changed
        ) {
            if (result is DnsConfigurationResult.Changed) {
                repositoryScope.launch {
                    WifiRuleCoordinators.getInstance(context)
                        .updateRestoreHostname(getDnsUrl())
                }
            }
            val active = isAdBlockingActive()
            if (!active) {
                saveStartTime(0L)
            } else if (sharedPrefs.getLong("start_time", 0L) == 0L) {
                saveStartTime(System.currentTimeMillis())
            }
            updateShortcuts()
            TileService.requestListeningState(
                context,
                ComponentName(context, AdnsTileService::class.java),
            )
        }
    }

    fun saveStartTime(time: Long) {
        sharedPrefs.edit().putLong("start_time", time).apply()
    }

    fun getStartTime(): Long {
        val startTime = sharedPrefs.getLong("start_time", 0L)
        if (isAdBlockingActive() && startTime == 0L) {
            val now = System.currentTimeMillis()
            saveStartTime(now)
            return now
        }

        return startTime
    }

    fun updateShortcuts() {
        val isActive = isAdBlockingActive()
        val shortcutManager = context.getSystemService(ShortcutManager::class.java) ?: return
        val shortcutId = "toggle_dns"
        if (!AppRuntimeRepositories.capabilities(context).current().canUseDnsToggleSurfaces) {
            runCatching {
                shortcutManager.disableShortcuts(
                    listOf(shortcutId),
                    context.getString(R.string.activation_required),
                )
            }.onFailure {
                Log.e("DnsRepository", "Failed to disable DNS shortcut", it)
            }
            return
        }
        runCatching { shortcutManager.enableShortcuts(listOf(shortcutId)) }

        val toggleShortcut = ShortcutInfo.Builder(context, shortcutId)
            .setShortLabel(if (isActive) context.getString(R.string.disable_blocker) else context.getString(R.string.enable_blocker))
            .setLongLabel(if (isActive) context.getString(R.string.disable_blocker) else context.getString(R.string.enable_blocker))
            .setIcon(Icon.createWithResource(context, R.drawable.ic_launcher_monochrome))
            // The non-exported ShortcutToggleActivity, never the exported MainActivity (C10).
            .setIntent(
                Intent(context, ShortcutToggleActivity::class.java)
                    .setAction(ShortcutToggleActivity.ACTION_TOGGLE)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            .build()

        try {
            shortcutManager.dynamicShortcuts = listOf(toggleShortcut)
        } catch (e: Exception) {
            Log.e("DnsRepository", "Failed to update shortcuts")
        }
    }

}
