package org.rafee_m.dnshub.data.account

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

class AccountEntryCodecTest {

    private val id = AccountId("a1")

    @Test
    fun `a NextDNS account survives encode and decode`() {
        val account = storedNextDns("a1").copy(profileId = "abc123", profileName = "Home")

        assertEquals(account, AccountEntryCodec.decode(id, AccountEntryCodec.encode(account)))
    }

    @Test
    fun `an account without e-mail, profile or credential survives encode and decode`() {
        val account = storedNextDns("a1", email = null, key = null)

        assertEquals(account, AccountEntryCodec.decode(id, AccountEntryCodec.encode(account)))
    }

    @Test
    fun `an AdGuard OAuth account survives encode and decode`() {
        val account = StoredAccount(
            id = id,
            service = DnsService.ADGUARD,
            email = "family@example.com",
            profileId = "server-1",
            profileName = "Main",
            adGuardAccountId = 42L,
            credential = AccountCredential.AdGuard(
                AdGuardCredential.OAuth("access", "refresh", expiresAtMillis = 1_800_000_000_000L),
            ),
        )

        assertEquals(account, AccountEntryCodec.decode(id, AccountEntryCodec.encode(account)))
    }

    @Test
    fun `an AdGuard API key account survives encode and decode`() {
        val account = storedNextDns("a1").copy(
            service = DnsService.ADGUARD,
            credential = AccountCredential.AdGuard(AdGuardCredential.ApiKey("ag-key")),
        )

        assertEquals(account, AccountEntryCodec.decode(id, AccountEntryCodec.encode(account)))
    }

    @Test
    fun `malformed JSON decodes to null`() {
        assertNull(AccountEntryCodec.decode(id, "{not json"))
    }

    @Test
    fun `an unknown format version decodes to null`() {
        assertNull(AccountEntryCodec.decode(id, """{"v":2,"service":"nextdns"}"""))
    }

    @Test
    fun `an unknown service decodes to null`() {
        assertNull(AccountEntryCodec.decode(id, """{"v":1,"service":"quad9"}"""))
    }

    @Test
    fun `an unknown credential type decodes to null`() {
        assertNull(
            AccountEntryCodec.decode(id, """{"v":1,"service":"nextdns","credential":{"type":"cookie"}}"""),
        )
    }

    @Test
    fun `a credential without its secret decodes to null`() {
        assertNull(
            AccountEntryCodec.decode(id, """{"v":1,"service":"nextdns","credential":{"type":"nextdns_api_key"}}"""),
        )
    }

    @Test
    fun `toString of a stored account shows neither e-mail nor key`() {
        val text = storedNextDns("a1", email = "alice@example.com", key = "secret-key").toString()

        assertFalse(text, "alice" in text)
        assertFalse(text, "secret-key" in text)
    }

    @Test
    fun `toString of an account summary shows no e-mail`() {
        val text = storedNextDns("a1", email = "alice@example.com").toAccount().toString()

        assertFalse(text, "alice" in text)
    }
}
