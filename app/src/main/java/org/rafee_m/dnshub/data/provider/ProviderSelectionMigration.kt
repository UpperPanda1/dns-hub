package org.rafee_m.dnshub.data.provider

data class LegacyProviderSnapshot(
    val migrationVersion: Int = 0,
    val selectedProviderId: String? = null,
    val selectedPresetId: String? = null,
    val customHostname: String? = null,
    /** The saved Private DNS hostname of each account-based provider, as stored (not validated yet). */
    val enhancedHostnames: Map<ProviderId, String> = emptyMap(),
)

data class ProviderSelectionMigrationResult(
    val selection: DnsProviderSelection,
    val customHostname: String?,
    /**
     * The saved Private DNS hostname of each account-based provider (D19, plan 2026-12-13): one slot per provider, so
     * NextDNS's hostname and an AdGuard device's never overwrite each other.
     */
    val enhancedHostnames: Map<ProviderId, String>,
    val migrationVersion: Int,
)

class ProviderSelectionMigration(
    private val catalog: DnsProviderCatalog,
) {
    /**
     * Decodes and validates the stored selection; anything missing or invalid falls back to the catalog default.
     * ADNS's old provider ids ("adguard_default", "cloudflare" as a hostname, …) are no longer translated (removed
     * 2026-12-01: DNS Hub is installed fresh, never over ADNS). The class keeps its historical name.
     */
    fun migrate(snapshot: LegacyProviderSnapshot): ProviderSelectionMigrationResult {
        val selection = readTypedSelection(snapshot) ?: defaultSelection()

        return ProviderSelectionMigrationResult(
            selection = selection,
            customHostname = (selection as? DnsProviderSelection.Custom)?.hostname
                ?: PrivateDnsHostname.parse(snapshot.customHostname)?.ascii,
            enhancedHostnames = snapshot.enhancedHostnames
                .filterKeys { providerId -> catalog.enhancedProviders.any { it.id == providerId } }
                .mapNotNull { (providerId, hostname) ->
                    PrivateDnsHostname.parsePreservingCase(hostname)?.ascii?.let { providerId to it }
                }
                .toMap(),
            migrationVersion = CURRENT_VERSION,
        )
    }

    private fun readTypedSelection(snapshot: LegacyProviderSnapshot): DnsProviderSelection? {
        val providerId = snapshot.selectedProviderId?.let(::ProviderId) ?: return null
        if (providerId.value == CUSTOM_PROVIDER_ID) {
            return PrivateDnsHostname.parse(snapshot.customHostname)?.let {
                DnsProviderSelection.Custom(it.ascii)
            }
        }

        catalog.enhancedProviders.firstOrNull { it.id == providerId }?.let {
            return DnsProviderSelection.Enhanced(providerId)
        }

        val provider = catalog.standardProvider(providerId) ?: return null
        val presetId = snapshot.selectedPresetId?.let(::ResolverPresetId)
            ?: provider.defaultPresetId
        return provider.presets
            .firstOrNull { it.id == presetId }
            ?.let { DnsProviderSelection.Standard(providerId, presetId) }
    }

    private fun defaultSelection(): DnsProviderSelection.Standard {
        val provider = catalog.standardProviders.first()
        return DnsProviderSelection.Standard(provider.id, provider.defaultPresetId)
    }

    companion object {
        const val CURRENT_VERSION = 1
        const val CUSTOM_PROVIDER_ID = "custom"
    }
}
