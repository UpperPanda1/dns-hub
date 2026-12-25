package org.rafee_m.dnshub.domain.adguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** The rules of the Servers page (plan 2026-12-25-adguard-servers, Task 2); what AdGuard does was measured live 2026-12-25. */
class AdGuardServersTest {

    // --- names ---

    @Test
    fun `a name is cleaned the way it can be shown`() {
        assertEquals("a b", cleanAdGuardName("a\nb"))
        assertEquals("a b", cleanAdGuardName(" a\tb "))
        assertEquals("Kids", cleanAdGuardName("Kids"))
    }

    @Test
    fun `a name AdGuard would store as an empty one is refused`() {
        listOf("", "   ", "\t", "\n", "\u00a0").forEach {
            assertEquals(AdGuardNameError.Required, adGuardNameError(cleanAdGuardName(it)))
        }
    }

    @Test
    fun `64 characters fit, counted as AdGuard counts them`() {
        assertNull(adGuardNameError("a".repeat(64)))
        assertEquals(AdGuardNameError.TooLong, adGuardNameError("a".repeat(65)))
        assertNull(adGuardNameError("\uD83D\uDE42".repeat(32)))
        assertEquals(AdGuardNameError.TooLong, adGuardNameError("\uD83D\uDE42".repeat(33)))
    }

    // --- what deleting a server does to its devices ---

    private val tablet = AdGuardServerDevice("Tablet", "d1f8a114.d.adguard-dns.com", "kids")
    private val tv = AdGuardServerDevice("TV", "stv-kids-tv.d.adguard-dns.com", "kids")
    private val other = AdGuardServerDevice("Laptop", "aa11bb22.d.adguard-dns.com", "main")

    @Test
    fun `devices added by hand move, those added by a link are lost`() {
        val deletion = serverDeletion("kids", listOf(tablet, tv, other), phoneHost = null)
        assertEquals(listOf("Tablet"), deletion.moved)
        assertEquals(listOf("TV"), deletion.lost)
        assertEquals(AdGuardPhoneFate.NotHere, deletion.phone)
    }

    @Test
    fun `this phone is found by its hostname`() {
        val devices = listOf(tablet, tv, other)
        assertEquals(AdGuardPhoneFate.Moves, serverDeletion("kids", devices, "D1F8A114.d.adguard-dns.com").phone)
        assertEquals(AdGuardPhoneFate.Lost, serverDeletion("kids", devices, "stv-kids-tv.d.adguard-dns.com").phone)
        assertEquals(AdGuardPhoneFate.NotHere, serverDeletion("kids", devices, "aa11bb22.d.adguard-dns.com").phone)
    }

    @Test
    fun `this phone's link counts even when no device in the list has it`() {
        // Its device was removed: with the server still there, the link adds it again; without the server it answers unfiltered.
        assertEquals(AdGuardPhoneFate.Lost, serverDeletion("kids", listOf(tablet), "adr-kids-phone.d.adguard-dns.com").phone)
    }

    @Test
    fun `a device without a known address is said to move, never to be lost`() {
        val deletion = serverDeletion("kids", listOf(tablet.copy(host = null)), phoneHost = null)
        assertEquals(listOf("Tablet"), deletion.moved)
        assertEquals(emptyList<String>(), deletion.lost)
    }

    @Test
    fun `no names in a log line`() {
        assertFalse("Tablet" in serverDeletion("kids", listOf(tablet, tv), null).toString())
        assertFalse("Tablet" in tablet.toString())
    }

    // --- the server being configured, after the list was read ---

    private val main = AdGuardServerName("main", "Default", isDefault = true)
    private val kids = AdGuardServerName("kids", "Kids", isDefault = false)
    private val chosen = AdGuardChosen("kids", "Kids")

    @Test
    fun `a chosen server that is there stays`() {
        assertEquals(AdGuardChosenServer.Keep, chosenServerAfter(chosen, chosen, listOf(main, kids)))
        assertEquals(AdGuardChosenServer.Keep, chosenServerAfter(null, null, listOf(main, kids)))
    }

    @Test
    fun `a new name is taken over`() {
        assertEquals(
            AdGuardChosenServer.Renamed("Children"),
            chosenServerAfter(chosen, chosen, listOf(main, kids.copy(name = "Children"))),
        )
        assertEquals(AdGuardChosenServer.Renamed("Kids"), chosenServerAfter(chosen.copy(name = null), chosen.copy(name = null), listOf(main, kids)))
    }

    @Test
    fun `a server that is gone makes room for the default one`() {
        assertEquals(AdGuardChosenServer.Gone("main", "Default"), chosenServerAfter(chosen, chosen, listOf(main)))
    }

    @Test
    fun `a list older than the choice says nothing about it`() {
        val before = AdGuardChosen("main", "Default")
        assertEquals(AdGuardChosenServer.Keep, chosenServerAfter(before, chosen, listOf(main)))
        // Renamed while the list was on its way.
        assertEquals(AdGuardChosenServer.Keep, chosenServerAfter(chosen, chosen.copy(name = "Children"), listOf(main, kids)))
    }

    @Test
    fun `a list without a default server is not trusted`() {
        assertEquals(AdGuardChosenServer.Keep, chosenServerAfter(chosen, chosen, emptyList()))
        assertEquals(AdGuardChosenServer.Keep, chosenServerAfter(chosen, chosen, listOf(main.copy(isDefault = false))))
    }
}
