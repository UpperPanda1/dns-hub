package org.rafee_m.dnshub.domain.account

import org.junit.Assert.assertEquals
import org.junit.Test

class AccountOrderTest {

    private fun account(id: String, email: String?, service: DnsService = DnsService.NEXTDNS) =
        Account(AccountId(id), service, email, null, null, signedIn = true)

    private fun List<Account>.ids() = map { it.id.value }

    private val accounts = listOf(
        account("carol", "carol@example.com"),
        account("key1", null),
        account("alice", "Alice@example.com"),
        account("bob", "bob@example.com", DnsService.ADGUARD),
        account("key2", null, DnsService.ADGUARD),
    )

    @Test
    fun `alphabetical ignores upper and lower case and mixes the services`() {
        assertEquals(listOf("alice", "bob", "carol", "key1", "key2"), accounts.inOrder(AccountOrder.NameAscending).ids())
    }

    @Test
    fun `the other way round, accounts without an e-mail still come last`() {
        assertEquals(listOf("carol", "bob", "alice", "key1", "key2"), accounts.inOrder(AccountOrder.NameDescending).ids())
    }

    @Test
    fun `the same e-mail at both services keeps the order they have`() {
        val twins = listOf(account("adguard", "a@example.com", DnsService.ADGUARD), account("nextdns", "a@example.com"))

        assertEquals(listOf("adguard", "nextdns"), twins.inOrder(AccountOrder.NameAscending).ids())
        assertEquals(listOf("adguard", "nextdns"), twins.inOrder(AccountOrder.NameDescending).ids())
    }

    @Test
    fun `custom is the order as it is stored`() {
        assertEquals(accounts, accounts.inOrder(AccountOrder.Custom))
    }

    @Test
    fun `nothing stored, or something unknown, is the custom order`() {
        assertEquals(AccountOrder.Custom, AccountOrder.fromStored(null))
        assertEquals(AccountOrder.Custom, AccountOrder.fromStored("BySize"))
        AccountOrder.entries.forEach { assertEquals(it, AccountOrder.fromStored(it.name)) }
    }

    @Test
    fun `an entry moves to its new place and the others close up`() {
        val letters = listOf("a", "b", "c", "d")

        assertEquals(listOf("b", "c", "a", "d"), letters.moved(from = 0, to = 2))
        assertEquals(listOf("d", "a", "b", "c"), letters.moved(from = 3, to = 0))
        assertEquals(letters, letters.moved(from = 1, to = 1))
        assertEquals("beyond the ends nothing happens", letters, letters.moved(from = 0, to = -1))
        assertEquals(letters, letters.moved(from = 3, to = 4))
    }
}
