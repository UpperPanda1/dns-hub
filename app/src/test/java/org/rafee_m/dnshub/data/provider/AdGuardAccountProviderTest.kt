package org.rafee_m.dnshub.data.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Task 2 (plan 2026-12-13, D19 = own slot): an AdGuard device on this phone is the account-based provider
 * `adguard_account`. It is never offered in the provider lists (only a device page puts it on the phone) and keeps
 * its hostname apart from NextDNS's and the custom one.
 */
class AdGuardAccountProviderTest {
    private val catalog = DnsProviderCatalog.default
    private val adGuardAccount = DnsProviderCatalog.ADGUARD_ACCOUNT

    @Test
    fun `the AdGuard account provider is account-based and not listed`() {
        val provider = catalog.enhancedProviders.single { it.id == adGuardAccount }

        assertFalse(provider.listed)
        assertFalse(catalog.listedProviders.any { it.id == adGuardAccount })
    }

    @Test
    fun `the lists keep every other provider in order`() {
        assertEquals(catalog.providers.filterNot { it.id == adGuardAccount }, catalog.listedProviders)
        assertTrue(catalog.listedProviders.any { it.id == DnsProviderCatalog.NEXTDNS })
    }

    @Test
    fun `it is told apart from the public AdGuard server`() {
        assertTrue(adGuardAccount != DnsProviderCatalog.ADGUARD)
        assertTrue(catalog.standardProvider(DnsProviderCatalog.ADGUARD) != null)
        assertTrue(catalog.standardProvider(adGuardAccount) == null)
    }

    @Test
    fun `NextDNS, an AdGuard device and a custom hostname are kept side by side`() {
        val store = InMemoryStore()
        val repository = ProviderSelectionRepository(store, catalog)
        repository.save(DnsProviderSelection.Custom("dns.example.org"))
        repository.setEnhancedHostname(DnsProviderCatalog.NEXTDNS, "My--Phone-abc123.dns.nextdns.io")
        repository.setEnhancedHostname(adGuardAccount, "1a2b3c4d.d.adguard-dns.com")

        repository.save(DnsProviderSelection.Enhanced(adGuardAccount))
        assertEquals("1a2b3c4d.d.adguard-dns.com", repository.resolveHostname())
        repository.save(DnsProviderSelection.Enhanced(DnsProviderCatalog.NEXTDNS))
        assertEquals("My--Phone-abc123.dns.nextdns.io", repository.resolveHostname())
        repository.save(DnsProviderSelection.Custom("dns.example.org"))
        assertEquals("dns.example.org", repository.resolveHostname())

        val restarted = ProviderSelectionRepository(store, catalog)
        assertEquals("1a2b3c4d.d.adguard-dns.com", restarted.enhancedHostname(adGuardAccount))
        assertEquals("My--Phone-abc123.dns.nextdns.io", restarted.enhancedHostname(DnsProviderCatalog.NEXTDNS))
        assertEquals(
            mapOf(
                "enhanced_url" to "My--Phone-abc123.dns.nextdns.io",
                "enhanced_url.adguard_account" to "1a2b3c4d.d.adguard-dns.com",
                "custom_url" to "dns.example.org",
            ),
            store.values.filterKeys { it.endsWith("_url") || it.startsWith("enhanced_url") },
        )
    }

    private class InMemoryStore(val values: MutableMap<String, Any?> = mutableMapOf()) : ProviderSelectionStore {
        override fun read(): LegacyProviderSnapshot = ProviderSelectionSnapshotCodec.decode(values)

        override fun write(result: ProviderSelectionMigrationResult) {
            ProviderSelectionSnapshotCodec.encode(result, values.keys.toSet()).forEach { (key, value) ->
                if (value == null) values.remove(key) else values[key] = value
            }
        }
    }
}
