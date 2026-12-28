package org.rafee_m.dnshub.domain.adguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Adding an own blocklist: what can be said about it before AdGuard is asked (measured live 2026-12-27 and 2026-12-28). */
class AdGuardCustomListsTest {

    private fun problem(typed: String, vararg existing: String) = listAddressProblem(typed, existing.toList())

    @Test
    fun `a web address is fine, with or without https and with spaces around it`() {
        assertNull(problem("https://example.org/list.txt"))
        assertNull(problem("http://example.org/list.txt"))
        assertNull(problem("  https://example.org/list.txt\n"))
        assertNull(problem("HTTPS://Example.org"))
    }

    @Test
    fun `what isn't a web address is said before it is sent`() {
        for (typed in listOf("", "example.org/list.txt", "ftp://example.org/list.txt", "https://", "https://example.org/my list.txt", "content://x/1"))
            assertEquals(typed, AdGuardListProblem.NotWeb, problem(typed))
    }

    @Test
    fun `a login or a question mark in the address is refused`() {
        assertEquals(AdGuardListProblem.HasLogin, problem("https://me:secret@example.org/list.txt"))
        assertEquals(AdGuardListProblem.HasLogin, problem("https://me@example.org/list.txt"))
        assertEquals(AdGuardListProblem.HasQuery, problem("https://example.org/list.txt?token=1"))
        assertEquals(AdGuardListProblem.HasQuery, problem("https://example.org/list.txt?"))
        assertEquals(AdGuardListProblem.HasQuery, problem("https://example.org/list.txt#part"))
    }

    @Test
    fun `the same address is found again, also when AdGuard hides its login`() {
        assertEquals(AdGuardListProblem.AlreadyAdded, problem("https://EXAMPLE.org/list.txt", "https://example.org/list.txt"))
        assertEquals(AdGuardListProblem.AlreadyAdded, problem("https://example.org/list.txt", "https://***@example.org/list.txt"))
        assertNull("paths are case-sensitive", problem("https://example.org/LIST.txt", "https://example.org/list.txt"))
        assertNull("an address the app can't read is no match", problem("https://example.org/list.txt", "", "nonsense"))
        assertTrue(sameListAddress("https://***@example.org/list.txt", " https://example.org/list.txt "))
        assertFalse(sameListAddress("https://example.org/list.txt", "https://example.org/other.txt"))
    }

    @Test
    fun `a preview of 512 characters is only the beginning`() {
        assertTrue(AdGuardListPreview("a".repeat(511)).complete)
        assertFalse(AdGuardListPreview("a".repeat(512)).complete)
    }

    @Test
    fun `address and login never print themselves`() {
        assertEquals("AdGuardListSource(****)", AdGuardListSource("https://example.org/secret-path", "me", "secret").toString())
    }
}
