package org.rafee_m.dnshub.domain.nextdns

import org.junit.Assert.assertEquals
import org.junit.Test

/** Slice 5 (spec calls 1, 5, 6): does this phone use the profile being configured? From the phone's setting only. */
class PhoneProfileUseTest {

    @Test
    fun `no configured profile offers nothing`() {
        assertEquals(PhoneProfileUse.NoConfiguredProfile, phoneProfileUse(null, providerIsNextDns = true, phoneProfileId = "abc123"))
    }

    @Test
    fun `the phone's own profile under the NextDNS provider is in use`() {
        assertEquals(PhoneProfileUse.UsesThisProfile, phoneProfileUse("abc123", providerIsNextDns = true, phoneProfileId = "abc123"))
    }

    @Test
    fun `a different saved profile is another profile`() {
        assertEquals(PhoneProfileUse.UsesOther, phoneProfileUse("abc123", providerIsNextDns = true, phoneProfileId = "def456"))
    }

    @Test
    fun `a saved hostname under another provider is not using it`() {
        // The NextDNS hostname stays saved after switching the phone to e.g. Cloudflare.
        assertEquals(PhoneProfileUse.UsesOther, phoneProfileUse("abc123", providerIsNextDns = false, phoneProfileId = "abc123"))
    }

    @Test
    fun `no saved hostname is another profile`() {
        assertEquals(PhoneProfileUse.UsesOther, phoneProfileUse("abc123", providerIsNextDns = true, phoneProfileId = null))
    }
}
