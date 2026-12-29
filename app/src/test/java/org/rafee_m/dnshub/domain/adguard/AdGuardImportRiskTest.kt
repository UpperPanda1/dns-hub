package org.rafee_m.dnshub.domain.adguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Replacing all settings of a server at once: what could lock this phone or the app out (plan 2026-12-29-adguard-server-actions, Task 2). */
class AdGuardImportRiskTest {

    private val host = "api.adguard-dns.io"
    private val blocks = "||adguard-dns.io^"

    private fun server(
        rules: List<String> = emptyList(), rulesOn: Boolean = true, protection: Boolean = true, software: Boolean = false, parental: Boolean = true,
        clients: List<String> = emptyList(), domains: List<String> = emptyList(), accessOn: Boolean = true, own: Set<String> = emptySet(),
    ) = AdGuardGuardedServer(
        AdGuardServerGate(AdGuardAccessState(accessOn, emptyList(), clients, domains), rulesOn, rules, parental, software, own.isNotEmpty()), protection, own,
    )

    private fun risk(before: AdGuardGuardedServer, after: AdGuardGuardedServer) = importRisk(before, after, host)
    private val itself = AdGuardImportRisk.LocksOut(AdGuardAccessRisk.AdGuardItself)

    @Test
    fun `ordinary settings ask nothing`() {
        assertNull(risk(server(), server(rules = listOf("||ads.example^"), clients = listOf("192.0.2.1"), domains = listOf("x.example"))))
    }

    @Test
    fun `a rule against AdGuard's address asks, unless the file keeps it open or it was so before`() {
        assertEquals(itself, risk(server(), server(rules = listOf(blocks))))
        assertNull(risk(server(), server(rules = listOf(blocks, KEEP_ADGUARD_OPEN))))
        assertNull(risk(server(), server(rules = listOf(blocks), rulesOn = false)))
        assertNull("nothing new", risk(server(rules = listOf(blocks)), server(rules = listOf(blocks, "||ads.example^"))))
    }

    @Test
    fun `what sleeps while protection is off counts only when it wakes`() {
        val asleep = server(rules = listOf(blocks), protection = false)
        assertNull(risk(server(), asleep))
        assertEquals("the same rules, but protection goes on", itself, risk(asleep, server(rules = listOf(blocks))))
    }

    @Test
    fun `the category Software is named as the reason`() {
        assertEquals(AdGuardImportRisk.LocksOut(AdGuardAccessRisk.AdGuardItself, byCategory = true), risk(server(), server(software = true)))
        assertNull(risk(server(), server(software = true, parental = false)))
        assertEquals("a rule blocks it too", itself, risk(server(), server(software = true, rules = listOf("$blocks\$important", KEEP_ADGUARD_OPEN))))
    }

    @Test
    fun `Access refuses with protection off too`() {
        assertEquals(AdGuardImportRisk.LocksOut(AdGuardAccessRisk.Everybody), risk(server(), server(clients = listOf("0.0.0.0/0"), protection = false)))
        assertEquals(itself, risk(server(), server(domains = listOf(host), protection = false)))
        assertNull(risk(server(), server(domains = listOf(host), accessOn = false)))
    }

    @Test
    fun `an own blocklist that goes on brings the offer`() {
        val offered = AdGuardImportRisk.OwnList(AdGuardExceptionOffer.Offered)
        assertEquals(offered, risk(server(), server(own = setOf("custom_1"))))
        assertEquals("another one", offered, risk(server(own = setOf("custom_1")), server(own = setOf("custom_1", "custom_2"))))
        assertEquals("protection wakes it", offered, risk(server(own = setOf("custom_1"), protection = false), server(own = setOf("custom_1"))))
        assertEquals(AdGuardImportRisk.OwnList(AdGuardExceptionOffer.RulesOff), risk(server(), server(own = setOf("custom_1"), rulesOn = false)))
        assertNull("the file keeps AdGuard open", risk(server(), server(own = setOf("custom_1"), rules = listOf(KEEP_ADGUARD_OPEN))))
        assertNull("it was on before", risk(server(own = setOf("custom_1")), server(own = setOf("custom_1"))))
        assertNull(risk(server(), server(own = setOf("custom_1"), protection = false)))
    }

    @Test
    fun `an own blocklist that stays on asks when its exception goes`() {
        val kept = server(own = setOf("custom_1"), rules = listOf(KEEP_ADGUARD_OPEN))
        assertEquals(AdGuardImportRisk.OwnList(AdGuardExceptionOffer.Offered), risk(kept, server(own = setOf("custom_1"))))
        assertNull(risk(kept, server()))
    }

    @Test
    fun `the exception is added once, or switched on where it sleeps`() {
        val keep = keepAdGuardOpenRule(host)
        assertEquals(listOf(KEEP_ADGUARD_OPEN, "||a^"), keep(listOf("||a^")))
        assertEquals(listOf("||a^", KEEP_ADGUARD_OPEN), keep(listOf("||a^", "!rule$KEEP_ADGUARD_OPEN")))
        assertEquals(listOf(KEEP_ADGUARD_OPEN), keep(listOf(KEEP_ADGUARD_OPEN)))
    }
}
