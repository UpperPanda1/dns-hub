package org.rafee_m.dnshub.data.provider

object ProviderSelectionSnapshotCodec {
    const val SELECTED_PROVIDER_ID = "selected_provider_id"
    const val SELECTED_PRESET_ID = "selected_provider_preset_id"
    const val CUSTOM_HOSTNAME = "custom_url"

    /** NextDNS's saved hostname: the key ADNS used, kept so nothing moves on an update. */
    const val ENHANCED_HOSTNAME = "enhanced_url"

    /** Every other account-based provider `x` keeps its saved hostname under `enhanced_url.x` (D19). */
    const val ENHANCED_HOSTNAME_PREFIX = "enhanced_url."
    const val MIGRATION_VERSION = "provider_selection_migration_version"

    fun decode(values: Map<String, *>): LegacyProviderSnapshot = LegacyProviderSnapshot(
        migrationVersion = values[MIGRATION_VERSION] as? Int ?: 0,
        selectedProviderId = values[SELECTED_PROVIDER_ID] as? String,
        selectedPresetId = values[SELECTED_PRESET_ID] as? String,
        customHostname = values[CUSTOM_HOSTNAME] as? String,
        enhancedHostnames = buildMap {
            values.forEach { (key, value) ->
                val providerId = enhancedProviderIdForKey(key) ?: return@forEach
                (value as? String)?.let { put(providerId, it) }
            }
        },
    )

    /**
     * @param storedKeys the keys stored now: a saved hostname slot among them that [result] no longer has is written
     *   as `null` (removed), so a cleared slot doesn't come back on the next start.
     */
    fun encode(
        result: ProviderSelectionMigrationResult,
        storedKeys: Set<String> = emptySet(),
    ): Map<String, Any?> = buildMap {
        put(
            SELECTED_PROVIDER_ID,
            when (val selection = result.selection) {
                is DnsProviderSelection.Standard -> selection.providerId.value
                is DnsProviderSelection.Enhanced -> selection.providerId.value
                is DnsProviderSelection.Custom -> ProviderSelectionMigration.CUSTOM_PROVIDER_ID
            },
        )
        put(
            SELECTED_PRESET_ID,
            (result.selection as? DnsProviderSelection.Standard)?.presetId?.value,
        )
        put(CUSTOM_HOSTNAME, result.customHostname)
        put(ENHANCED_HOSTNAME, null)
        storedKeys.filter { enhancedProviderIdForKey(it) != null }.forEach { put(it, null) }
        result.enhancedHostnames.forEach { (providerId, hostname) -> put(enhancedHostnameKey(providerId), hostname) }
        put(MIGRATION_VERSION, result.migrationVersion)
    }

    fun enhancedHostnameKey(providerId: ProviderId): String =
        if (providerId == DnsProviderCatalog.NEXTDNS) {
            ENHANCED_HOSTNAME
        } else {
            ENHANCED_HOSTNAME_PREFIX + providerId.value
        }

    /** The provider whose saved hostname [key] holds, or `null` for any other key. */
    private fun enhancedProviderIdForKey(key: String): ProviderId? = when {
        key == ENHANCED_HOSTNAME -> DnsProviderCatalog.NEXTDNS
        key.startsWith(ENHANCED_HOSTNAME_PREFIX) ->
            ProviderId(key.removePrefix(ENHANCED_HOSTNAME_PREFIX))
                .takeIf { it.value.isNotEmpty() && it != DnsProviderCatalog.NEXTDNS }

        else -> null
    }
}
