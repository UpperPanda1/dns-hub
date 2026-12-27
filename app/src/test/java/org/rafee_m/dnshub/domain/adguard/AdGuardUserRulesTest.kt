package org.rafee_m.dnshub.domain.adguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a user rule is and what the "Add user rule" dialog builds (plan 2026-12-18-adguard-user-rules, Task 3). The
 * expected forms are the website's, read live on 2026-12-18 (docs/API.md §3.5): `||x^`, `@@||x^`, `!comment`, and
 * `!rule<rule>` for a rule switched off.
 */
class AdGuardUserRulesTest {

    private fun row(stored: String) = adGuardUserRuleRow(stored)

    // --- reading a stored rule ---

    @Test
    fun `classifies a block rule and shows its domain`() {
        assertEquals(AdGuardUserRuleRow("||ads.example^", AdGuardRuleKind.Blocked, "ads.example", on = true), row("||ads.example^"))
    }

    @Test
    fun `classifies an unblock rule and shows its domain`() {
        assertEquals(AdGuardRuleKind.Unblocked, row("@@||good.example^").kind)
        assertEquals("good.example", row("@@||good.example^").shown)
    }

    @Test
    fun `a block rule for an IP address is a block rule`() {
        assertEquals(AdGuardRuleKind.Blocked, row("||192.168.1.7^").kind)
    }

    @Test
    fun `a rule switched off on the website is shown as that rule, off`() {
        assertEquals(AdGuardUserRuleRow("!rule||ads.example^", AdGuardRuleKind.Blocked, "ads.example", on = false), row("!rule||ads.example^"))
    }

    @Test
    fun `the website's hash form of an off rule is off too`() {
        val off = row("#rule@@||x.example^")
        assertEquals(AdGuardRuleKind.Unblocked, off.kind)
        assertFalse(off.on)
    }

    @Test
    fun `a comment shows its text without the mark`() {
        assertEquals(AdGuardUserRuleRow("! my note", AdGuardRuleKind.Comment, "my note", on = true), row("! my note"))
        assertEquals(AdGuardRuleKind.Comment, row("# hash note").kind)
    }

    @Test
    fun `anything else is a custom rule shown whole`() {
        assertEquals(AdGuardRuleKind.Custom, row("||x.example^\$important").kind)
        assertEquals("not a rule at all !!", row("not a rule at all !!").shown)
        assertEquals(AdGuardRuleKind.Custom, row("||not a domain^").kind)
    }

    @Test
    fun `an off rule whose rest is a comment or empty is an off custom rule with that text`() {
        assertEquals(AdGuardUserRuleRow("!rule! x", AdGuardRuleKind.Custom, "! x", on = false), row("!rule! x"))
        assertEquals(AdGuardUserRuleRow("!rule", AdGuardRuleKind.Custom, "", on = false), row("!rule"))
    }

    // --- what the dialog builds ---

    @Test
    fun `Block domain builds a block rule, keeping case and trimming`() {
        assertEquals(AdGuardRuleInput.Valid("||Ads.Example^"), buildAdGuardRule(AdGuardRuleType.BlockDomain, "  Ads.Example ", emptyList()))
    }

    @Test
    fun `Unblock domain builds an unblock rule`() {
        assertEquals(AdGuardRuleInput.Valid("@@||good.example^"), buildAdGuardRule(AdGuardRuleType.UnblockDomain, "good.example", emptyList()))
    }

    @Test
    fun `Block domain accepts IPv4 and IPv6 addresses`() {
        assertEquals(AdGuardRuleInput.Valid("||192.168.1.7^"), buildAdGuardRule(AdGuardRuleType.BlockDomain, "192.168.1.7", emptyList()))
        assertEquals(AdGuardRuleInput.Valid("||2001:db8::1^"), buildAdGuardRule(AdGuardRuleType.BlockDomain, "2001:db8::1", emptyList()))
    }

    @Test
    fun `Block domain refuses what is no domain or address`() {
        for (typed in listOf("not a domain!!", "https://example.org/", "||example.org^", "example..org", "-x.example", "example.org.", "1.2.3.256")) {
            assertEquals(typed, AdGuardRuleInput.Invalid(AdGuardRuleInputError.NotDomainOrIp), buildAdGuardRule(AdGuardRuleType.BlockDomain, typed, emptyList()))
        }
    }

    @Test
    fun `a custom rule is trimmed and otherwise kept`() {
        assertEquals(AdGuardRuleInput.Valid("||x^\$important"), buildAdGuardRule(AdGuardRuleType.Custom, "  ||x^\$important  ", emptyList()))
    }

    @Test
    fun `a custom rule gets its names in the form DNS carries`() {
        val built = buildAdGuardRule(AdGuardRuleType.Custom, "||münchen.de^\$important", emptyList())
        assertEquals(AdGuardRuleInput.Valid("||xn--mnchen-3ya.de^\$important"), built)
        assertEquals("0.0.0.0 xn--mnchen-3ya.de", adGuardAsciiRule("0.0.0.0 münchen.de"))
        assertEquals("!rule@@||xn--mnchen-3ya.de^", adGuardAsciiRule("!rule@@||münchen.de^"))
        // One wrong conversion would block another site, so the four doubtful letters are refused as in "Block domain".
        assertEquals(AdGuardRuleInput.Invalid(AdGuardRuleInputError.NoAsciiForm), buildAdGuardRule(AdGuardRuleType.Custom, "||straße.de^\$important", emptyList()))
    }

    @Test
    fun `comments and patterns keep their letters`() {
        for (rule in listOf("! münchen", "# münchen", "/мир/", "@@/мир/\$important", "||example.org^")) assertEquals(rule, adGuardAsciiRule(rule))
    }

    @Test
    fun `only names are converted, not a note behind a rule nor the name of a device`() {
        assertEquals("0.0.0.0 xn--mnchen-3ya.de # große Werbung", adGuardAsciiRule("0.0.0.0 münchen.de # große Werbung"))
        assertEquals("||xn--mnchen-3ya.de^\$client='Jürgens Größe, PC',important", adGuardAsciiRule("||münchen.de^\$client='Jürgens Größe, PC',important"))
        assertEquals("||a.de^\$client=Büro,denyallow=xn--mnchen-3ya.de", adGuardAsciiRule("||a.de^\$client=Büro,denyallow=münchen.de"))
    }

    @Test
    fun `a comment gets the comment mark`() {
        assertEquals(AdGuardRuleInput.Valid("!hello note"), buildAdGuardRule(AdGuardRuleType.Comment, "hello note", emptyList()))
    }

    @Test
    fun `a comment starting with rule gets a space so it isn't read as an off rule`() {
        val built = buildAdGuardRule(AdGuardRuleType.Comment, "rule of thumb", emptyList())
        assertEquals(AdGuardRuleInput.Valid("! rule of thumb"), built)
        assertEquals(AdGuardRuleKind.Comment, row((built as AdGuardRuleInput.Valid).rule).kind)
    }

    @Test
    fun `blank input is Empty for every type`() {
        for (type in AdGuardRuleType.entries) {
            assertEquals(AdGuardRuleInput.Invalid(AdGuardRuleInputError.Empty), buildAdGuardRule(type, "   ", emptyList()))
        }
    }

    @Test
    fun `a rule over 1024 characters is TooLong, 1024 is fine`() {
        assertTrue(buildAdGuardRule(AdGuardRuleType.Custom, "x".repeat(1024), emptyList()) is AdGuardRuleInput.Valid)
        assertEquals(AdGuardRuleInput.Invalid(AdGuardRuleInputError.TooLong), buildAdGuardRule(AdGuardRuleType.Custom, "x".repeat(1025), emptyList()))
    }

    @Test
    fun `an off rule's edit counts the off mark in the length`() {
        val edited = buildAdGuardRule(AdGuardRuleType.Custom, "x".repeat(1020), listOf("!rule||a^"), replacing = "!rule||a^")
        assertEquals(AdGuardRuleInput.Invalid(AdGuardRuleInputError.TooLong), edited)
    }

    @Test
    fun `a rule already there is a Duplicate, also when it is switched off`() {
        val existing = listOf("||a.example^", "!rule||b.example^")
        assertEquals(AdGuardRuleInput.Invalid(AdGuardRuleInputError.Duplicate), buildAdGuardRule(AdGuardRuleType.BlockDomain, "a.example", existing))
        assertEquals(AdGuardRuleInput.Invalid(AdGuardRuleInputError.Duplicate), buildAdGuardRule(AdGuardRuleType.BlockDomain, "b.example", existing))
    }

    @Test
    fun `editing a rule into itself is not a Duplicate, and an off rule stays off`() {
        val existing = listOf("!rule||a.example^")
        assertEquals(
            AdGuardRuleInput.Valid("!rule||A.example^"),
            buildAdGuardRule(AdGuardRuleType.BlockDomain, "A.example", existing, replacing = "!rule||a.example^"),
        )
        assertEquals(
            AdGuardRuleInput.Valid("!rule||a.example^"),
            buildAdGuardRule(AdGuardRuleType.BlockDomain, "a.example", existing, replacing = "!rule||a.example^"),
        )
    }

    @Test
    fun `the edit dialog opens with the row's type and text`() {
        assertEquals(AdGuardRuleType.BlockDomain to "ads.example", row("!rule||ads.example^").let { it.editType() to it.editText() })
        assertEquals(AdGuardRuleType.UnblockDomain to "x.example", row("@@||x.example^").let { it.editType() to it.editText() })
        assertEquals(AdGuardRuleType.Custom to "/re/", row("/re/").let { it.editType() to it.editText() })
        assertEquals(AdGuardRuleType.Comment to "note", row("! note").let { it.editType() to it.editText() })
    }

    // --- list edits (each gets the fresh list; null = refuse) ---

    @Test
    fun `the delete question names the rule itself, without the mark of a switched-off one`() {
        assertEquals("||ads.example^", adGuardUserRuleRow("||ads.example^").ruleText())
        assertEquals("||ads.example^", adGuardUserRuleRow("!rule||ads.example^").ruleText())
        assertEquals("@@||ok.example^", adGuardUserRuleRow("#rule@@||ok.example^").ruleText())
        assertEquals("! my note", adGuardUserRuleRow("! my note").ruleText())
        // Nothing but the mark: better the stored text than an empty question.
        assertEquals("!rule", adGuardUserRuleRow("!rule").ruleText())
    }

    @Test
    fun `adding puts the rule first`() {
        assertEquals(listOf("||new^", "||a^", "||b^"), addUserRule("||new^")(listOf("||a^", "||b^")))
    }

    @Test
    fun `adding refuses a rule that arrived meanwhile, on or off`() {
        assertNull(addUserRule("||a^")(listOf("||a^")))
        assertNull(addUserRule("||a^")(listOf("!rule||a^")))
    }

    @Test
    fun `replacing changes that rule in place`() {
        assertEquals(listOf("||a^", "||c^", "||d^"), replaceUserRule("||b^", "||c^")(listOf("||a^", "||b^", "||d^")))
    }

    @Test
    fun `replacing refuses when the rule is gone or the new one is already there`() {
        assertNull(replaceUserRule("||b^", "||c^")(listOf("||a^")))
        assertNull(replaceUserRule("||b^", "||a^")(listOf("||a^", "||b^")))
    }

    @Test
    fun `removing takes one of two equal rules and refuses a rule that is gone`() {
        assertEquals(listOf("||a^", "||b^"), removeUserRule("||a^")(listOf("||a^", "||a^", "||b^")))
        assertNull(removeUserRule("||z^")(listOf("||a^")))
    }

    @Test
    fun `switching off writes the website's mark, switching on strips exactly it`() {
        assertEquals(listOf("||a^", "!rule||b^"), setUserRuleOn("||b^", on = false)(listOf("||a^", "||b^")))
        assertEquals(listOf("||b^"), setUserRuleOn("!rule||b^", on = true)(listOf("!rule||b^")))
        assertEquals(listOf("! x"), setUserRuleOn("!rule! x", on = true)(listOf("!rule! x")))
        assertEquals(listOf(""), setUserRuleOn("#rule", on = true)(listOf("#rule")))
    }

    @Test
    fun `switching refuses a rule that is gone`() {
        assertNull(setUserRuleOn("||b^", on = false)(listOf("||a^")))
    }

    // --- domain or address ---

    @Test
    fun `domains and addresses`() {
        for (ok in listOf("example.org", "a-b.example", "com", "ünïcode.example", "_dmarc.example.org", "1.2.3.4", "::1", "fe80::1")) {
            assertTrue(ok, isDomainOrIp(ok))
        }
        for (bad in listOf("", "a b", "1.2.3", "1.2.3.4.5", "example.org.", ".example", "a..b", "-a.b", "a-.b", "2001:db8::1::2", "12345::1", "x".repeat(64) + ".org")) {
            assertFalse(bad, isDomainOrIp(bad))
        }
    }

    // --- added after the independent review (2026-12-18) ---

    @Test
    fun `a rule or comment with a line break is refused`() {
        for (type in listOf(AdGuardRuleType.Custom, AdGuardRuleType.Comment)) {
            for (typed in listOf("||a^\n||b^", "a\r\nb", "a\rb")) {
                assertEquals(AdGuardRuleInput.Invalid(AdGuardRuleInputError.LineBreak), buildAdGuardRule(type, typed, emptyList()))
            }
        }
    }

    @Test
    fun `digits of other scripts are no IPv4 address`() {
        assertFalse(isDomainOrIp("\u0661.\u0662.\u0663.\u0664"))
    }

    // --- international names (bug found 2026-12-23: AdGuard stores `||münchen.de^` but never matches it) ---

    private fun built(type: AdGuardRuleType, typed: String, existing: List<String> = emptyList()) =
        buildAdGuardRule(type, typed, existing)

    @Test
    fun `an international name is written in the form DNS carries`() {
        assertEquals(AdGuardRuleInput.Valid("||xn--mnchen-3ya.de^"), built(AdGuardRuleType.BlockDomain, "münchen.de"))
        assertEquals(AdGuardRuleInput.Valid("@@||xn--mnchen-3ya.de^"), built(AdGuardRuleType.UnblockDomain, "München.de"))
        // Cyrillic letters that look like "epic".
        assertEquals("xn--e1awd7f.com", adGuardAsciiDomain("еріс.com"))
    }

    @Test
    fun `a name that is ASCII already is kept as typed`() {
        listOf("Ads.Example", "_dmarc.example.org", "xn--mnchen-3ya.de", "a--b.example").forEach {
            assertEquals(it, adGuardAsciiDomain(it))
        }
    }

    @Test
    fun `the ASCII rule already there makes the international name a duplicate`() {
        assertEquals(
            AdGuardRuleInput.Invalid(AdGuardRuleInputError.Duplicate),
            built(AdGuardRuleType.BlockDomain, "münchen.de", existing = listOf("||xn--mnchen-3ya.de^")),
        )
    }

    @Test
    fun `a name whose old-style conversion is another domain is refused, not changed`() {
        // IDNA 2003 (java.net.IDN) turns these into strasse.de, βολοσ.com and a name without the joiner.
        listOf("straße.de", "βόλος.com", "a\u200Db.de", "a\u200Cb.de").forEach {
            assertNull(it, adGuardAsciiDomain(it))
            assertEquals(
                it,
                AdGuardRuleInput.Invalid(AdGuardRuleInputError.NotDomainOrIp),
                built(AdGuardRuleType.BlockDomain, it),
            )
        }
    }

    @Test
    fun `a name that gets too long for DNS is refused`() {
        // 60 letters fit a label as typed, but not as xn--….
        assertEquals(
            AdGuardRuleInput.Invalid(AdGuardRuleInputError.NotDomainOrIp),
            built(AdGuardRuleType.BlockDomain, "ü".repeat(60) + "x.de"),
        )
    }

    @Test
    fun `a comment stays as typed`() {
        assertEquals(AdGuardRuleInput.Valid("!münchen"), built(AdGuardRuleType.Comment, "münchen"))
    }

    // --- the counter (plan 2026-12-27-adguard-check-domain, Task 1) ---

    private val twoRulesAndANote = listOf("||a.example^", "@@||b.example^", "!a note")

    @Test
    fun `more rules counted than this server has come from other servers or custom blocklists`() =
        assertTrue(rulesCountedElsewhere(used = 6, rules = twoRulesAndANote))

    @Test
    fun `a count of only this server's rules needs no note`() =
        assertFalse(rulesCountedElsewhere(used = 2, rules = twoRulesAndANote))

    @Test
    fun `nothing is said about the count while the rules aren't known`() =
        assertFalse(rulesCountedElsewhere(used = 6, rules = null))
}
