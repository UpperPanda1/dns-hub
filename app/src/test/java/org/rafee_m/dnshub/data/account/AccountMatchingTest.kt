package org.rafee_m.dnshub.data.account

import org.junit.Assert.assertEquals
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.account.MAX_ACCOUNTS

class AccountMatchingTest {

    @Test
    fun `a password sign-in with a known e-mail updates that account, ignoring case and spaces`() {
        val accounts = listOf(storedNextDns("a"), storedNextDns("b", email = "Bob@Example.com"))

        val result = admitSignIn(accounts, DnsService.NEXTDNS, " bob@example.COM ", nextDnsKey("new"), target = null)

        assertEquals(AccountAdmission.Existing(AccountId("b")), result)
    }

    @Test
    fun `an API-key sign-in with a key that is already stored updates that account`() {
        val accounts = listOf(storedNextDns("a", email = null, key = "same-key"))

        val result = admitSignIn(accounts, DnsService.NEXTDNS, null, nextDnsKey("same-key"), target = null)

        assertEquals(AccountAdmission.Existing(AccountId("a")), result)
    }

    @Test
    fun `signing in again with a new API key updates the target account that has no e-mail`() {
        val accounts = listOf(storedNextDns("a", email = null, key = null))

        val result = admitSignIn(accounts, DnsService.NEXTDNS, null, nextDnsKey("fresh"), target = AccountId("a"))

        assertEquals(AccountAdmission.Existing(AccountId("a")), result)
    }

    @Test
    fun `a password sign-in with another e-mail than the target is a new account`() {
        val accounts = listOf(storedNextDns("a", email = "alice@example.com", key = null))

        val result = admitSignIn(
            accounts, DnsService.NEXTDNS, "bob@example.com", nextDnsKey("k"), target = AccountId("a"),
        )

        assertEquals(AccountAdmission.New, result)
    }

    @Test
    fun `a new account is refused when the limit is reached`() {
        val accounts = (1..MAX_ACCOUNTS).map { storedNextDns("a$it") }

        val result = admitSignIn(accounts, DnsService.NEXTDNS, "new@example.com", nextDnsKey("k"), target = null)

        assertEquals(AccountAdmission.LimitReached, result)
    }

    @Test
    fun `an existing account can sign in again when the limit is reached`() {
        val accounts = (1..MAX_ACCOUNTS).map { storedNextDns("a$it") }

        val result = admitSignIn(accounts, DnsService.NEXTDNS, "a7@example.com", nextDnsKey("k"), target = null)

        assertEquals(AccountAdmission.Existing(AccountId("a7")), result)
    }

    @Test
    fun `an AdGuard account never matches a NextDNS sign-in with the same e-mail`() {
        val adGuard = storedNextDns("ag", email = "same@example.com").copy(
            service = DnsService.ADGUARD,
            credential = AccountCredential.AdGuard(AdGuardCredential.ApiKey("x")),
        )

        val result = admitSignIn(listOf(adGuard), DnsService.NEXTDNS, "same@example.com", nextDnsKey("k"), null)

        assertEquals(AccountAdmission.New, result)
    }
}
