package org.rafee_m.dnshub.viewmodel.adguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklist
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklistCategory
import org.rafee_m.dnshub.data.adguard.settings.AdGuardCustomListState
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEntry

/** What the Blocklists pages show, from the catalog and the server's list (plan 2026-12-18-adguard-blocklists, Task 3). */
class AdGuardBlocklistsFlowTest {

    private val dns = AdGuardBlocklist("dns", "AdGuard DNS filter", "Ads and trackers", 207_344, null, AdGuardBlocklistCategory.General)
    private val popup = AdGuardBlocklist("popup", "Popup Hosts", "Pop-ups", 1_000, null, AdGuardBlocklistCategory.General)
    private val phishing = AdGuardBlocklist("phish", "Phishing Army", null, 50, null, AdGuardBlocklistCategory.Security)
    private val polish = AdGuardBlocklist("pl", "Polish filter", "Polish sites", null, null, AdGuardBlocklistCategory.Regional)
    private val mine = AdGuardBlocklist("custom_1", "My list", null, 5, null, AdGuardBlocklistCategory.Other, AdGuardCustomListState.Working)
    private val catalog = listOf(dns, popup, polish, phishing, mine)

    // --- the page: lists the server has ---

    @Test
    fun `added lists come in AdGuard's order, on and off alike, with their catalog entry`() {
        val added = addedBlocklists(
            catalog,
            listOf(AdGuardListEntry("pl", false), AdGuardListEntry("dns", true)),
        )

        assertEquals(listOf(AddedBlocklist("pl", polish, false), AddedBlocklist("dns", dns, true)), added)
    }

    @Test
    fun `an added id the catalog doesn't know shows as unknown, not dropped`() {
        assertEquals(
            listOf(AddedBlocklist("retired", null, true)),
            addedBlocklists(catalog, listOf(AdGuardListEntry("retired", true))),
        )
    }

    @Test
    fun `custom lists are not shown among the built-in lists`() {
        assertEquals(emptyList<AddedBlocklist>(), addedBlocklists(catalog, listOf(AdGuardListEntry("custom_1", true))))
    }

    @Test
    fun `an id stored twice shows once, as its first entry`() {
        assertEquals(
            listOf(AddedBlocklist("dns", dns, false)),
            addedBlocklists(catalog, listOf(AdGuardListEntry("dns", false), AdGuardListEntry("dns", true))),
        )
    }

    @Test
    fun `the summary counts only lists that are on, and their known rules`() {
        val summary = blocklistsSummary(
            listOf(
                AddedBlocklist("dns", dns, true),
                AddedBlocklist("popup", popup, false),
                AddedBlocklist("pl", polish, true),
                AddedBlocklist("retired", null, true),
            ),
        )

        assertEquals(AdGuardBlocklistsSummary(enabledLists = 3, enabledRules = 207_344), summary)
    }

    // --- Manage: the catalog ---

    @Test
    fun `the catalog is grouped in the website's order, built-in lists only, marking what is added`() {
        val sections = catalogSections(catalog, listOf(AdGuardListEntry("popup", false)), query = "")

        assertEquals(
            listOf(
                AdGuardBlocklistCategory.General to listOf(CatalogRow(dns, false), CatalogRow(popup, true)),
                AdGuardBlocklistCategory.Security to listOf(CatalogRow(phishing, false)),
                AdGuardBlocklistCategory.Regional to listOf(CatalogRow(polish, false)),
            ),
            sections,
        )
    }

    @Test
    fun `search matches name or description, ignoring case and outer spaces`() {
        val byName = catalogSections(catalog, emptyList(), query = "  POPUP ")
        val byDescription = catalogSections(catalog, emptyList(), query = "polish sites")

        assertEquals(listOf(AdGuardBlocklistCategory.General to listOf(CatalogRow(popup, false))), byName)
        assertEquals(listOf(AdGuardBlocklistCategory.Regional to listOf(CatalogRow(polish, false))), byDescription)
    }

    @Test
    fun `a search that matches nothing gives no sections`() {
        assertTrue(catalogSections(catalog, emptyList(), query = "zzz").isEmpty())
    }

    @Test
    fun `added ids the catalog doesn't know are listed for Manage, custom lists not`() {
        val unknown = unknownAdded(
            catalog,
            listOf(AdGuardListEntry("dns", true), AdGuardListEntry("retired", false), AdGuardListEntry("custom_1", true)),
        )

        assertEquals(listOf(AdGuardListEntry("retired", false)), unknown)
    }

    // --- the account's own lists ---

    @Test
    fun `every own list shows, whether this server has it or not`() {
        val other = mine.copy(id = "custom_2", name = "Another")
        val lists = customBlocklists(catalog + other, listOf(AdGuardListEntry("dns", true), AdGuardListEntry("custom_2", true)))

        assertEquals(listOf(AddedBlocklist("custom_1", mine, false), AddedBlocklist("custom_2", other, true)), lists)
    }

    @Test
    fun `own lists that are on count, but not the rules of one that does nothing`() {
        val big = mine.copy(id = "custom_2", rulesCount = 900, customState = AdGuardCustomListState.OverLimit)
        val summary = blocklistsSummary(listOf(AddedBlocklist("dns", dns, true), AddedBlocklist("custom_1", mine, true), AddedBlocklist("custom_2", big, true)))

        assertEquals(AdGuardBlocklistsSummary(enabledLists = 3, enabledRules = 207_349), summary)
    }

    @Test
    fun `an own list that was just removed isn't an unknown one`() {
        val entries = listOf(AdGuardListEntry("custom_9", true), AdGuardListEntry("retired", true))
        assertEquals(listOf("retired"), addedBlocklists(catalog, entries).map { it.id })
        assertEquals(listOf("retired"), unknownAdded(catalog, entries).map { it.id })
    }
}
