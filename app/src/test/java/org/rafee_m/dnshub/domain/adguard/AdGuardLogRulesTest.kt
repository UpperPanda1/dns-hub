package org.rafee_m.dnshub.domain.adguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a request's details offer to do about its site, and what that does to the server's rules (plan
 * 2026-12-23-adguard-log-rules, Task 1). Which rule wins was measured live on 2026-12-23 (docs/API.md §3.5).
 */
class AdGuardLogRulesTest {

    private fun entry(
        domain: String = "store.shop.example",
        result: AdGuardLogResult = AdGuardLogResult.Processed,
        source: AdGuardLogSource? = null,
        rule: String? = null,
    ) = AdGuardLogEntry(timeMillis = 1, domain = domain, result = result, source = source, rule = rule)

    private fun options(entry: AdGuardLogEntry, vararg rules: String, rulesOn: Boolean = true) =
        adGuardLogRuleOptions(entry, rules.toList(), rulesOn)

    private val blockedByList = entry(result = AdGuardLogResult.Blocked, source = AdGuardLogSource.Blocklist, rule = "||shop.example^")

    // --- no own rule decides ---

    @Test
    fun `a processed site can be blocked`() {
        val options = options(entry())
        assertNull(options.own)
        assertEquals(AdGuardLogRuleAction.Block, options.action)
        assertNull(options.warning)
    }

    @Test
    fun `a site a blocklist stopped can be unblocked, without a warning`() {
        val options = options(blockedByList)
        assertNull(options.own)
        assertEquals(AdGuardLogRuleAction.Unblock, options.action)
        assertNull(options.warning)
    }

    @Test
    fun `unblocking says which protection stops applying`() {
        val expected = mapOf(
            AdGuardLogSource.Security to AdGuardLogRuleWarning.Dangerous,
            AdGuardLogSource.Typosquatting to AdGuardLogRuleWarning.Dangerous,
            AdGuardLogSource.Homoglyph to AdGuardLogRuleWarning.Dangerous,
            AdGuardLogSource.NewDomain to AdGuardLogRuleWarning.NewDomain,
            AdGuardLogSource.Adult to AdGuardLogRuleWarning.Parental,
            AdGuardLogSource.Service to AdGuardLogRuleWarning.Parental,
            AdGuardLogSource.Category to AdGuardLogRuleWarning.Parental,
            AdGuardLogSource.Schedule to AdGuardLogRuleWarning.Parental,
            AdGuardLogSource.Blocklist to null,
        )
        expected.forEach { (source, warning) ->
            val options = options(entry(result = AdGuardLogResult.Blocked, source = source))
            assertEquals("$source", AdGuardLogRuleAction.Unblock, options.action)
            assertEquals("$source", warning, options.warning)
        }
    }

    @Test
    fun `a site with safe search or restricted mode can be unblocked, which switches that off for it`() {
        val search = options(entry(result = AdGuardLogResult.Modified, source = AdGuardLogSource.SafeSearch, rule = "store.shop.example"))
        assertEquals(AdGuardLogRuleAction.Unblock, search.action)
        assertEquals(AdGuardLogRuleWarning.SafeSearch, search.warning)
        val video = options(entry(result = AdGuardLogResult.Modified, source = AdGuardLogSource.YouTube))
        assertEquals(AdGuardLogRuleWarning.YouTube, video.warning)
    }

    // --- an own rule decides ---

    @Test
    fun `an own block rule for exactly this site is shown and only removed`() {
        val options = options(entry(result = AdGuardLogResult.Processed), "||store.shop.example^")
        assertEquals(AdGuardOwnRule("||store.shop.example^", AdGuardLogResult.Blocked, AdGuardRuleReach.Exact, "store.shop.example"), options.own)
        assertNull(options.action)
    }

    @Test
    fun `an own block rule for the parent leaves unblocking only this site`() {
        val options = options(entry(), "||shop.example^")
        assertEquals(AdGuardOwnRule("||shop.example^", AdGuardLogResult.Blocked, AdGuardRuleReach.Parent, "shop.example"), options.own)
        assertEquals(AdGuardLogRuleAction.Unblock, options.action)
    }

    @Test
    fun `under an own unblocking rule nothing is offered but removing it`() {
        listOf("@@||store.shop.example^" to AdGuardRuleReach.Exact, "@@||shop.example^" to AdGuardRuleReach.Parent).forEach { (rule, reach) ->
            val options = options(entry(result = AdGuardLogResult.Unblocked, source = AdGuardLogSource.UserRule, rule = rule), rule)
            assertEquals(AdGuardLogResult.Unblocked, options.own?.effect)
            assertEquals(reach, options.own?.reach)
            assertNull(options.action)
        }
    }

    @Test
    fun `an unblocking rule wins over a block rule, even a parent's over an exact one`() {
        val options = options(entry(), "||store.shop.example^", "@@||shop.example^")
        assertEquals("@@||shop.example^", options.own?.stored)
    }

    @Test
    fun `of several block rules the closest one is shown`() {
        assertEquals("||store.shop.example^", options(entry(), "||shop.example^", "||store.shop.example^").own?.stored)
    }

    @Test
    fun `a rule covers a site and what is under it, never a name that only ends alike`() {
        assertNull(options(entry("notshop.example"), "||shop.example^").own)
        assertNull(options(entry("shop.example"), "||store.shop.example^").own)
        assertEquals("||SHOP.example^", options(entry("Store.Shop.Example"), "||SHOP.example^").own?.stored)
    }

    @Test
    fun `rules switched off and comments decide nothing`() {
        val options = options(entry(), "!rule||shop.example^", "#rule@@||shop.example^", "! ||shop.example^")
        assertNull(options.own)
        assertEquals(AdGuardLogRuleAction.Block, options.action)
    }

    @Test
    fun `the log's own words count only while that rule is still there`() {
        val pattern = "/^store/"
        val blocked = entry(result = AdGuardLogResult.Blocked, source = AdGuardLogSource.UserRule, rule = pattern)
        val there = options(blocked, pattern)
        assertEquals(AdGuardOwnRule(pattern, AdGuardLogResult.Blocked, AdGuardRuleReach.Other, null), there.own)
        assertEquals(AdGuardLogRuleAction.Unblock, there.action)
        assertFalse(there.ruleGone)

        val gone = options(blocked)
        assertNull(gone.own)
        assertTrue(gone.ruleGone)
        // It was blocked by that rule; without it, it isn't any more.
        assertEquals(AdGuardLogRuleAction.Block, gone.action)
        assertTrue(options(blocked, "!rule$pattern").ruleGone)
    }

    @Test
    fun `a site whose unblocking rule is gone can be unblocked again`() {
        val options = options(entry(result = AdGuardLogResult.Unblocked, source = AdGuardLogSource.UserRule, rule = "@@||shop.example^"))
        assertTrue(options.ruleGone)
        assertEquals(AdGuardLogRuleAction.Unblock, options.action)
        assertNull(options.warning)
    }

    @Test
    fun `an important block rule beats exceptions, so unblocking isn't offered`() {
        val rule = "||shop.example^\$important"
        val blocked = entry(result = AdGuardLogResult.Blocked, source = AdGuardLogSource.UserRule, rule = rule)
        val options = options(blocked, "@@||shop.example^", rule)
        assertEquals(rule, options.own?.stored)
        assertNull(options.action)
        val more = "||shop.example^\$dnstype=A,important"
        assertNull(options(blocked.copy(rule = more), more).action)
    }

    @Test
    fun `a rule that hit the name behind the site can be removed or excepted`() {
        // www.microsoft.com is an alias of a name under edgekey.net [live 2026-12-23].
        val rule = "||edgekey.example^"
        val options = options(entry(result = AdGuardLogResult.Blocked, source = AdGuardLogSource.UserRule, rule = rule), rule)
        assertEquals(AdGuardRuleReach.Other, options.own?.reach)
        assertEquals(AdGuardLogRuleAction.Unblock, options.action)
    }

    @Test
    fun `an own rewrite is shown and only removed`() {
        val rule = "||shop.example^\$dnsrewrite=1.2.3.4"
        val options = options(entry(result = AdGuardLogResult.Modified, source = AdGuardLogSource.UserRule, rule = rule), rule)
        assertEquals(AdGuardLogResult.Modified, options.own?.effect)
        assertNull(options.action)
    }

    @Test
    fun `with user rules off no rule decides and none would work, so nothing is offered but its name`() {
        val blocked = entry(result = AdGuardLogResult.Blocked, source = AdGuardLogSource.UserRule, rule = "||shop.example^")
        listOf(options(blocked, "||shop.example^", rulesOn = false), options(blockedByList, rulesOn = false), options(entry(), rulesOn = false))
            .forEach { options ->
                assertNull(options.own)
                assertFalse(options.ruleGone)
                assertNull(options.action)
                assertEquals("store.shop.example", options.name)
            }
    }

    @Test
    fun `a dangerous site keeps its warning under an own rule too`() {
        val dangerous = entry(result = AdGuardLogResult.Blocked, source = AdGuardLogSource.Security)
        val parent = options(dangerous, "||shop.example^")
        assertEquals(AdGuardLogRuleAction.Unblock, parent.action)
        assertEquals(AdGuardLogRuleWarning.Dangerous, parent.warning)
        // Only "Remove rule" there, but "Create rule" can still unblock it.
        assertEquals(AdGuardLogRuleWarning.Dangerous, options(dangerous, "||store.shop.example^").warning)
    }

    // --- names ---

    @Test
    fun `an international name is written the way DNS carries it, and compared that way`() {
        val options = options(entry("www.münchen.example"), "||xn--mnchen-3ya.example^")
        assertEquals("www.xn--mnchen-3ya.example", options.name)
        assertEquals(AdGuardRuleReach.Parent, options.own?.reach)
        // AdGuard stores this one but never matches it [live 2026-12-23].
        assertNull(options(entry("www.münchen.example"), "||münchen.example^").own)
    }

    @Test
    fun `a name that can't be a rule offers nothing`() {
        val options = options(entry("straße.example"))
        assertNull(options.name)
        assertNull(options.action)
    }

    @Test
    fun `neither a rule nor a site is in toString`() {
        val text = options(entry(), "||shop.example^").toString()
        assertFalse(text, "shop" in text)
    }

    // --- the changes, made on AdGuard's fresh list ---

    private val name = "store.shop.example"

    @Test
    fun `blocking adds the rule on top and keeps everything else`() {
        assertEquals(listOf("||store.shop.example^", "! note", "||x^"), blockDomainEdit(name)(listOf("! note", "||x^")))
    }

    @Test
    fun `blocking changes nothing when the site is blocked already`() {
        listOf(listOf("||store.shop.example^"), listOf("||shop.example^")).forEach { assertEquals(it, blockDomainEdit(name)(it)) }
    }

    @Test
    fun `blocking is refused under an unblocking rule, where it would do nothing`() {
        assertNull(blockDomainEdit(name)(listOf("@@||shop.example^")))
        assertNull(blockDomainEdit(name)(listOf("||store.shop.example^", "@@||store.shop.example^")))
    }

    @Test
    fun `a rule that is there but off is switched on, not added again`() {
        assertEquals(listOf("||a^", "||store.shop.example^"), blockDomainEdit(name)(listOf("||a^", "!rule||store.shop.example^")))
        assertEquals(listOf("@@||store.shop.example^", "||a^"), unblockDomainEdit(name)(listOf("#rule@@||store.shop.example^", "||a^")))
    }

    @Test
    fun `unblocking under a parent rule adds an exception and leaves that rule alone`() {
        assertEquals(listOf("@@||store.shop.example^", "||shop.example^"), unblockDomainEdit(name)(listOf("||shop.example^")))
    }

    @Test
    fun `unblocking takes every active block rule for exactly this site out`() {
        assertEquals(
            listOf("@@||store.shop.example^", "||a^", "!rule||store.shop.example^"),
            unblockDomainEdit(name)(listOf("||store.shop.example^", "||a^", "||store.shop.example^", "!rule||store.shop.example^")),
        )
    }

    @Test
    fun `unblocking changes nothing when the site is unblocked already`() {
        val list = listOf("@@||shop.example^", "||b^")
        assertEquals(list, unblockDomainEdit(name)(list))
    }

    @Test
    fun `removing a rule takes all its copies, or refuses when none is left`() {
        assertEquals(listOf("||b^", "!rule||a^"), removeUserRuleCopies("||a^")(listOf("||a^", "||b^", "||a^", "!rule||a^")))
        assertNull(removeUserRuleCopies("||a^")(listOf("||b^")))
    }

    // --- undo ---

    private fun undone(before: List<String>, edit: (List<String>) -> List<String>?): List<String>? {
        val after = requireNotNull(edit(before))
        return undoUserRulesEdit(userRulesChange(before, after))(after)
    }

    @Test
    fun `undo brings the list back, in its order`() {
        val before = listOf("||a^", "!rule||store.shop.example^", "||shop.example^", "! note")
        assertEquals(before, undone(before, blockDomainEdit("new.example")))
        assertEquals(before, undone(before, unblockDomainEdit(name)))
        assertEquals(before, undone(before, removeUserRuleCopies("||shop.example^")))
        val offTwin = listOf("||a^", "!rule||store.shop.example^")
        assertEquals(offTwin, undone(offTwin, blockDomainEdit(name)))
    }

    @Test
    fun `undo brings one copy of a repeated rule back`() {
        assertEquals(listOf("||a^", "||b^"), undone(listOf("||a^", "||b^", "||a^"), removeUserRuleCopies("||a^")))
    }

    @Test
    fun `undo brings a rule back although its switched-off twin is there`() {
        val before = listOf("||store.shop.example^", "!rule||store.shop.example^")
        assertEquals(before, undone(before, removeUserRuleCopies("||store.shop.example^")))
        assertEquals(before, undone(before, unblockDomainEdit(name)))
    }

    @Test
    fun `undo leaves what was changed elsewhere meanwhile`() {
        val change = userRulesChange(listOf("||a^"), listOf("||new^", "||a^"))
        assertEquals(listOf("||web^", "||a^"), undoUserRulesEdit(change)(listOf("||web^", "||new^", "||a^")))
        // Removed there already: nothing left to undo.
        assertEquals(listOf("||a^"), undoUserRulesEdit(change)(listOf("||a^")))
        val removal = userRulesChange(listOf("||a^", "||b^", "||c^"), listOf("||a^", "||b^"))
        assertEquals(listOf("||c^"), undoUserRulesEdit(removal)(emptyList()))
        assertEquals(listOf("||c^", "||a^"), undoUserRulesEdit(removal)(listOf("||c^", "||a^")))
    }

    // --- domain levels ---

    private val suffixes = setOf("com", "uk", "co.uk", "example")

    @Test
    fun `the levels stop before a public suffix`() {
        assertEquals(listOf("www.bbc.co.uk", "bbc.co.uk"), domainLevels("www.bbc.co.uk", suffixes::contains))
        assertEquals(listOf("a.b.shop.com", "b.shop.com", "shop.com"), domainLevels("a.b.shop.com", suffixes::contains))
    }

    @Test
    fun `the site itself is always a level`() {
        assertEquals(listOf("co.uk"), domainLevels("co.uk", suffixes::contains))
        assertEquals(listOf("printer"), domainLevels("printer", suffixes::contains))
        assertEquals(listOf("192.168.1.7"), domainLevels("192.168.1.7") { false })
    }

    @Test
    fun `without a suffix list every level with a dot is offered, as on the website`() {
        assertEquals(listOf("www.bbc.co.uk", "bbc.co.uk", "co.uk"), domainLevels("www.bbc.co.uk") { false })
    }

    // --- the dialog's hint ---

    @Test
    fun `a new block rule names the unblocking rule that wins over it`() {
        val rules = listOf("@@||shop.example^", "!rule@@||other.example^")
        assertEquals("@@||shop.example^", ruleWinningOver(AdGuardRuleType.BlockDomain, " store.shop.example ", rules))
        assertNull(ruleWinningOver(AdGuardRuleType.BlockDomain, "other.example", rules))
        assertNull(ruleWinningOver(AdGuardRuleType.UnblockDomain, "store.shop.example", rules))
        assertNull(ruleWinningOver(AdGuardRuleType.BlockDomain, "", rules))
    }

    // --- from a blocked request to its category (plan 2026-12-27-adguard-parental-categories, Task 4) ---

    private val byCategory = entry(result = AdGuardLogResult.Blocked, source = AdGuardLogSource.Category).copy(categoryId = "news", serverId = "s1")

    @Test
    fun `a request blocked by a category leads to it`() {
        assertEquals(AdGuardCategoryLink.InApp("news"), adGuardCategoryLink(byCategory, configuredServer = "s1", website = true))
        assertEquals("the log doesn't always say", AdGuardCategoryLink.InApp("news"), adGuardCategoryLink(byCategory.copy(serverId = null), "s1", true))
    }

    @Test
    fun `another server's category is on the website, never on the page of the configured one`() {
        assertEquals(AdGuardCategoryLink.Website("s2", "news"), adGuardCategoryLink(byCategory.copy(serverId = "s2"), "s1", true))
        assertEquals(AdGuardCategoryLink.Website("s2", "news"), adGuardCategoryLink(byCategory.copy(serverId = "s2"), null, true))
    }

    @Test
    fun `an API key sees the categories only on the website`() {
        assertEquals(AdGuardCategoryLink.Website("s1", "news"), adGuardCategoryLink(byCategory, "s1", website = false))
    }

    @Test
    fun `no other reason leads to a category`() {
        AdGuardLogSource.entries.filter { it != AdGuardLogSource.Category }.forEach {
            assertNull(it.name, adGuardCategoryLink(byCategory.copy(source = it), "s1", true))
        }
        assertNull("AdGuard didn't say which", adGuardCategoryLink(byCategory.copy(categoryId = null), "s1", true))
        assertNull("nor where", adGuardCategoryLink(byCategory.copy(serverId = null), null, true))
    }
}
