package org.rafee_m.dnshub.data.provider

import org.junit.Assert.assertEquals
import org.junit.Test

class ProviderSelectionMigrationTest {
    private val migration = ProviderSelectionMigration(DnsProviderCatalog.default)

    @Test
    fun `nextdns selection and profile hostname remain independent`() {
        val result = migration.migrate(
            LegacyProviderSnapshot(
                selectedProviderId = "nextdns",
                enhancedHostnames = mapOf(DnsProviderCatalog.NEXTDNS to "profile.dns.nextdns.io"),
            )
        )

        assertEquals(
            DnsProviderSelection.Enhanced(ProviderId("nextdns")),
            result.selection,
        )
        assertEquals("profile.dns.nextdns.io", result.enhancedHostnames[DnsProviderCatalog.NEXTDNS])
    }

    @Test
    fun `missing or invalid stored state uses the catalog default`() {
        val expected = DnsProviderSelection.Standard(
            ProviderId("adguard"),
            ResolverPresetId("default"),
        )

        assertEquals(expected, migration.migrate(LegacyProviderSnapshot()).selection)
        assertEquals(
            expected,
            migration.migrate(
                LegacyProviderSnapshot(
                    selectedProviderId = "unknown",
                    customHostname = "not a hostname",
                )
            ).selection,
        )
    }

    @Test
    fun `current typed selection is read as stored`() {
        val result = migration.migrate(
            LegacyProviderSnapshot(
                migrationVersion = ProviderSelectionMigration.CURRENT_VERSION,
                selectedProviderId = "cloudflare",
                selectedPresetId = "family",
                customHostname = "cloudflare-dns.com",
            )
        )

        assertEquals(
            DnsProviderSelection.Standard(
                ProviderId("cloudflare"),
                ResolverPresetId("family"),
            ),
            result.selection,
        )
        assertEquals(ProviderSelectionMigration.CURRENT_VERSION, result.migrationVersion)
    }
}
