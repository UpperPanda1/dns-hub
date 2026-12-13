package org.rafee_m.dnshub.domain.nextdns

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Task 0 (plan 2026-12-13): what removing a NextDNS profile changes. Private DNS moves only when this phone really
 * uses the removed profile; a NextDNS hostname that is only still saved (the phone uses another provider) is
 * re-pointed without touching Private DNS.
 */
class ProfileRemovalEffectTest {

    @Test
    fun `removing the profile the phone uses moves the phone to the first remaining profile`() {
        val effect = profileRemovalEffect(
            removedProfileId = "abc123",
            configuredProfileId = "abc123",
            providerIsNextDns = true,
            savedProfileId = "abc123",
            remainingProfileIds = listOf("def456", "ghi789"),
        )

        assertEquals(ProfileRemovalEffect("def456", SavedHostnameChange.MovePhone, forgetConfigured = true), effect)
    }

    @Test
    fun `the phone moves to the profile the account configures when that one remains`() {
        val effect = profileRemovalEffect(
            removedProfileId = "abc123",
            configuredProfileId = "ghi789",
            providerIsNextDns = true,
            savedProfileId = "abc123",
            remainingProfileIds = listOf("def456", "ghi789"),
        )

        assertEquals(ProfileRemovalEffect("ghi789", SavedHostnameChange.MovePhone, forgetConfigured = false), effect)
    }

    @Test
    fun `a removed profile only remembered in the saved hostname leaves Private DNS alone`() {
        // The bug: the phone uses e.g. Cloudflare, the NextDNS hostname for abc123 is still saved. The old code
        // treated that as "on this phone" and wrote Private DNS back to NextDNS.
        val effect = profileRemovalEffect(
            removedProfileId = "abc123",
            configuredProfileId = "abc123",
            providerIsNextDns = false,
            savedProfileId = "abc123",
            remainingProfileIds = listOf("def456"),
        )

        assertEquals(
            ProfileRemovalEffect("def456", SavedHostnameChange.MoveSavedOnly, forgetConfigured = true),
            effect,
        )
    }

    @Test
    fun `removing the configured profile that the phone doesn't use only forgets it`() {
        val effect = profileRemovalEffect(
            removedProfileId = "abc123",
            configuredProfileId = "abc123",
            providerIsNextDns = true,
            savedProfileId = "def456",
            remainingProfileIds = listOf("def456", "ghi789"),
        )

        assertEquals(ProfileRemovalEffect("def456", SavedHostnameChange.Keep, forgetConfigured = true), effect)
    }

    @Test
    fun `removing an unrelated profile changes nothing`() {
        // Several accounts: the phone may use another account's profile; removing one of this account's leaves it.
        val effect = profileRemovalEffect(
            removedProfileId = "abc123",
            configuredProfileId = "ghi789",
            providerIsNextDns = true,
            savedProfileId = "zzz999",
            remainingProfileIds = listOf("ghi789"),
        )

        assertEquals(ProfileRemovalEffect("ghi789", SavedHostnameChange.Keep, forgetConfigured = false), effect)
    }

    @Test
    fun `removing the last profile while the phone uses it leaves no fallback`() {
        val effect = profileRemovalEffect(
            removedProfileId = "abc123",
            configuredProfileId = "abc123",
            providerIsNextDns = true,
            savedProfileId = "abc123",
            remainingProfileIds = emptyList(),
        )

        assertEquals(ProfileRemovalEffect(null, SavedHostnameChange.MovePhone, forgetConfigured = true), effect)
    }

    @Test
    fun `a remaining list that still holds the removed profile never falls back to it`() {
        // The list can come from the cache when the refresh failed; the caller filters it, this rule doesn't rely on it.
        val effect = profileRemovalEffect(
            removedProfileId = "abc123",
            configuredProfileId = "abc123",
            providerIsNextDns = true,
            savedProfileId = "abc123",
            remainingProfileIds = listOf("abc123", "def456"),
        )

        assertEquals("def456", effect.fallbackProfileId)
    }

    @Test
    fun `no saved NextDNS hostname keeps it that way`() {
        val effect = profileRemovalEffect(
            removedProfileId = "abc123",
            configuredProfileId = "abc123",
            providerIsNextDns = false,
            savedProfileId = null,
            remainingProfileIds = listOf("def456"),
        )

        assertEquals(SavedHostnameChange.Keep, effect.savedHostname)
    }
}
