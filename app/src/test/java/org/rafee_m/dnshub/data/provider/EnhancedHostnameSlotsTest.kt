package org.rafee_m.dnshub.data.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Task 1 (plan 2026-12-13, decision D19 = own slot): each account-based provider keeps its own saved Private DNS
 * hostname. NextDNS stays on `enhanced_url` (as ADNS stored it); another provider `x` uses `enhanced_url.x`. Setting
 * one provider's hostname never changes another's, so switching between NextDNS and an AdGuard device loses nothing.
 */
class EnhancedHostnameSlotsTest {
    private val nextDns = DnsProviderCatalog.NEXTDNS
    private val other = ProviderId("other_account")
    private val catalog = DnsProviderCatalog(
        standardProviders = DnsProviderCatalog.default.standardProviders,
        enhancedProviders = DnsProviderCatalog.default.enhancedProviders +
            EnhancedProviderDefinition(other, titleRes = 0, descriptionRes = 0),
    )

    @Test
    fun `the stored NextDNS hostname is read from enhanced_url as before`() {
        val snapshot = ProviderSelectionSnapshotCodec.decode(mapOf("enhanced_url" to "abc123.dns.nextdns.io"))

        assertEquals(mapOf(nextDns to "abc123.dns.nextdns.io"), snapshot.enhancedHostnames)
    }

    @Test
    fun `another provider's hostname is read from its own key`() {
        val snapshot = ProviderSelectionSnapshotCodec.decode(
            mapOf(
                "enhanced_url" to "abc123.dns.nextdns.io",
                "enhanced_url.other_account" to "1a2b3c4d.d.adguard-dns.com",
                "enhanced_url." to "ignored.example",
                "enhanced_url.nextdns" to "ignored.example",
                "start_time" to 5L,
            )
        )

        assertEquals(
            mapOf(nextDns to "abc123.dns.nextdns.io", other to "1a2b3c4d.d.adguard-dns.com"),
            snapshot.enhancedHostnames,
        )
    }

    @Test
    fun `encoding writes each provider under its own key`() {
        val encoded = ProviderSelectionSnapshotCodec.encode(
            result(mapOf(nextDns to "abc123.dns.nextdns.io", other to "1a2b3c4d.d.adguard-dns.com")),
        )

        assertEquals("abc123.dns.nextdns.io", encoded["enhanced_url"])
        assertEquals("1a2b3c4d.d.adguard-dns.com", encoded["enhanced_url.other_account"])
    }

    @Test
    fun `encoding removes a stored slot that is gone and leaves other keys alone`() {
        val encoded = ProviderSelectionSnapshotCodec.encode(
            result(mapOf(nextDns to "abc123.dns.nextdns.io")),
            storedKeys = setOf("enhanced_url", "enhanced_url.other_account", "start_time"),
        )

        assertTrue(encoded.containsKey("enhanced_url.other_account"))
        assertNull(encoded["enhanced_url.other_account"])
        assertEquals("abc123.dns.nextdns.io", encoded["enhanced_url"])
        assertFalse(encoded.containsKey("start_time"))
    }

    @Test
    fun `migration keeps the slots of known providers and drops the rest`() {
        val migrated = ProviderSelectionMigration(catalog).migrate(
            LegacyProviderSnapshot(
                enhancedHostnames = mapOf(
                    nextDns to "abc123.dns.nextdns.io",
                    other to "1a2b3c4d.d.adguard-dns.com",
                    ProviderId("gone") to "x.example",
                ),
            )
        )

        assertEquals(
            mapOf(nextDns to "abc123.dns.nextdns.io", other to "1a2b3c4d.d.adguard-dns.com"),
            migrated.enhancedHostnames,
        )
    }

    @Test
    fun `migration drops an invalid stored hostname`() {
        val migrated = ProviderSelectionMigration(catalog).migrate(
            LegacyProviderSnapshot(enhancedHostnames = mapOf(other to "not a hostname")),
        )

        assertEquals(emptyMap<ProviderId, String>(), migrated.enhancedHostnames)
    }

    @Test
    fun `setting the second provider's hostname leaves NextDNS's alone`() {
        val store = MapStore(mutableMapOf("selected_provider_id" to "nextdns", "enhanced_url" to "abc123.dns.nextdns.io"))
        val repository = ProviderSelectionRepository(store, catalog)

        assertTrue(repository.setEnhancedHostname(other, "1a2b3c4d.d.adguard-dns.com") is ProviderSelectionUpdateResult.Saved)

        assertEquals("abc123.dns.nextdns.io", repository.enhancedHostname(nextDns))
        assertEquals("1a2b3c4d.d.adguard-dns.com", repository.enhancedHostname(other))
        assertEquals("abc123.dns.nextdns.io", store.values["enhanced_url"])
        assertEquals("1a2b3c4d.d.adguard-dns.com", store.values["enhanced_url.other_account"])
    }

    @Test
    fun `the selected provider resolves to its own slot`() {
        val repository = ProviderSelectionRepository(MapStore(), catalog)
        repository.setEnhancedHostname(nextDns, "abc123.dns.nextdns.io")
        repository.setEnhancedHostname(other, "1a2b3c4d.d.adguard-dns.com")

        repository.save(DnsProviderSelection.Enhanced(other))
        assertEquals("1a2b3c4d.d.adguard-dns.com", repository.resolveHostname())
        assertEquals("1a2b3c4d.d.adguard-dns.com", repository.resolvedHostname.value)

        repository.save(DnsProviderSelection.Enhanced(nextDns))
        assertEquals("abc123.dns.nextdns.io", repository.resolveHostname())
    }

    @Test
    fun `clearing one provider's hostname keeps the other and removes the stored key`() {
        val store = MapStore()
        val repository = ProviderSelectionRepository(store, catalog)
        repository.setEnhancedHostname(nextDns, "abc123.dns.nextdns.io")
        repository.setEnhancedHostname(other, "1a2b3c4d.d.adguard-dns.com")

        repository.setEnhancedHostname(other, null)

        assertNull(repository.enhancedHostname(other))
        assertEquals("abc123.dns.nextdns.io", repository.enhancedHostname(nextDns))
        assertFalse(store.values.containsKey("enhanced_url.other_account"))
    }

    @Test
    fun `every slot survives a restart`() {
        val store = MapStore()
        ProviderSelectionRepository(store, catalog).apply {
            setEnhancedHostname(nextDns, "My--Phone-abc123.dns.nextdns.io")
            setEnhancedHostname(other, "1a2b3c4d.d.adguard-dns.com")
            save(DnsProviderSelection.Enhanced(other))
        }

        val restarted = ProviderSelectionRepository(store, catalog)

        assertEquals(DnsProviderSelection.Enhanced(other), restarted.selection.value)
        assertEquals("1a2b3c4d.d.adguard-dns.com", restarted.resolveHostname())
        assertEquals("My--Phone-abc123.dns.nextdns.io", restarted.enhancedHostname(nextDns))
    }

    @Test
    fun `a hostname for a provider that is not account-based is refused`() {
        val repository = ProviderSelectionRepository(MapStore(), catalog)

        val result = repository.setEnhancedHostname(DnsProviderCatalog.CLOUDFLARE, "x.example")

        assertEquals(
            ProviderSelectionUpdateResult.Invalid(ProviderSelectionUpdateResult.Invalid.Reason.Provider),
            result,
        )
        assertNull(repository.enhancedHostname(DnsProviderCatalog.CLOUDFLARE))
    }

    @Test
    fun `an invalid hostname is refused and the slot keeps its value`() {
        val repository = ProviderSelectionRepository(MapStore(), catalog)
        repository.setEnhancedHostname(other, "1a2b3c4d.d.adguard-dns.com")

        val result = repository.setEnhancedHostname(other, "not a hostname")

        assertEquals(
            ProviderSelectionUpdateResult.Invalid(ProviderSelectionUpdateResult.Invalid.Reason.Hostname),
            result,
        )
        assertEquals("1a2b3c4d.d.adguard-dns.com", repository.enhancedHostname(other))
    }

    private fun result(hostnames: Map<ProviderId, String>) = ProviderSelectionMigrationResult(
        selection = DnsProviderSelection.Enhanced(nextDns),
        customHostname = null,
        enhancedHostnames = hostnames,
        migrationVersion = ProviderSelectionMigration.CURRENT_VERSION,
    )

    /** Works like `SharedPreferencesProviderSelectionStore`: the real codec over a map of preference values. */
    private class MapStore(val values: MutableMap<String, Any?> = mutableMapOf()) : ProviderSelectionStore {
        override fun read(): LegacyProviderSnapshot = ProviderSelectionSnapshotCodec.decode(values)

        override fun write(result: ProviderSelectionMigrationResult) {
            ProviderSelectionSnapshotCodec.encode(result, values.keys.toSet()).forEach { (key, value) ->
                if (value == null) values.remove(key) else values[key] = value
            }
        }
    }
}
