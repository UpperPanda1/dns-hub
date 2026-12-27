package org.rafee_m.dnshub.domain.adguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The server group's numbers and questions (plan 2026-12-26-adguard-server-group, Task 4). */
class AdGuardServerGroupTest {

    private val host = "api.adguard-dns.io"
    private val against = "||adguard-dns.io^"
    private fun gate(domains: List<String> = emptyList(), disallowed: List<String> = emptyList(), rules: List<String> = emptyList()) =
        AdGuardServerGate(AdGuardAccessState(enabled = false, allowed = emptyList(), disallowed = disallowed, domains = domains), rulesOn = false, rules = rules)

    @Test
    fun `rules are counted without notes, a switched-off one among them`() {
        // The website says "3 of 5" for these [live 2026-12-26].
        assertEquals(AdGuardOnOf(2, 3), adGuardRulesOnOf(listOf("||ads.example^", "@@||ok.example^", "! a comment", "# hash note", "!rule||off.example^")))
        assertEquals(AdGuardOnOf(0, 0), adGuardRulesOnOf(emptyList()))
        assertEquals("a blank line is no rule", AdGuardOnOf(1, 1), adGuardRulesOnOf(listOf("", "  ", "||a.example^")))
    }

    @Test
    fun `Access switched on may refuse everybody or AdGuard itself`() {
        assertNull(accessOnRisk(gate(domains = listOf("||ads.example^"), disallowed = listOf("203.0.113.7")), host))
        assertEquals(AdGuardAccessRisk.Everybody, accessOnRisk(gate(disallowed = listOf("0.0.0.0/0")), host))
        assertEquals(AdGuardAccessRisk.AdGuardItself, accessOnRisk(gate(domains = listOf(against)), host))
        assertEquals("not known", AdGuardAccessRisk.AdGuardItself, accessOnRisk(null, host))
    }

    @Test
    fun `Parental control switched on may block AdGuard itself`() {
        fun parental(blocked: Boolean?, rulesOn: Boolean = true, rules: List<String> = emptyList()) =
            gate(rules = rules).copy(rulesOn = rulesOn, parentalOn = false, softwareBlocked = blocked)
        val exception = "@@$against"
        assertEquals(AdGuardAccessRisk.AdGuardItself, parentalOnRisk(parental(blocked = true), host))
        assertNull(parentalOnRisk(parental(blocked = false), host))
        assertEquals("not known", AdGuardAccessRisk.AdGuardItself, parentalOnRisk(parental(blocked = null), host))
        assertEquals("nothing known", AdGuardAccessRisk.AdGuardItself, parentalOnRisk(null, host))
        assertNull("excepted", parentalOnRisk(parental(blocked = true, rules = listOf(exception)), host))
        assertEquals("excepted, but the rules are off", AdGuardAccessRisk.AdGuardItself, parentalOnRisk(parental(true, false, listOf(exception)), host))
        assertNull("a rule blocks it already", parentalOnRisk(parental(blocked = true, rules = listOf(against)), host))
    }

    @Test
    fun `User rules switched on may block AdGuard itself`() {
        assertNull(userRulesOnRisk(gate(rules = listOf("||ads.example^")), host))
        assertNull("off", userRulesOnRisk(gate(rules = listOf("!rule$against")), host))
        assertEquals(AdGuardAccessRisk.AdGuardItself, userRulesOnRisk(gate(rules = listOf(against)), host))
        assertEquals("not known", AdGuardAccessRisk.AdGuardItself, userRulesOnRisk(null, host))
    }
}
