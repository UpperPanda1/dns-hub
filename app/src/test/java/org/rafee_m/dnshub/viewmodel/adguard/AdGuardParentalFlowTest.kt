package org.rafee_m.dnshub.viewmodel.adguard

import org.junit.Assert.assertEquals
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEntry
import org.rafee_m.dnshub.data.adguard.settings.AdGuardWebService
import org.rafee_m.dnshub.domain.adguard.AdGuardParentalCategory

/** The Services page's pure model (plan 2026-12-19-adguard-parental, Task 4): rows, search, the blocked count. */
class AdGuardParentalFlowTest {

    @Test
    fun `categories stand in the website's order, new ones last and by their id`() {
        val entries = listOf("weapons", "zebra", "adult", "drugs", "alpaca", "adult").map { AdGuardListEntry(it, it == "drugs") }
        val rows = parentalCategoryRows(entries)
        assertEquals(listOf("adult", "drugs", "weapons", "alpaca", "zebra"), rows.map { it.id })
        assertEquals(listOf(AdGuardParentalCategory.Adult, AdGuardParentalCategory.Drugs, AdGuardParentalCategory.Weapons, null, null), rows.map { it.category })
        assertEquals(listOf("drugs"), rows.filter { it.blocked }.map { it.id })
        assertEquals("only what AdGuard has", 0, parentalCategoryRows(emptyList()).size)
    }

    @Test
    fun `categories are found by the name shown and by id`() {
        val rows = parentalCategoryRows(listOf("adult", "anon", "social").map { AdGuardListEntry(it, false) })
        val names = mapOf("adult" to "Adult content", "anon" to "Anonymizers, VPN, proxies", "social" to "Social networks")
        fun find(query: String) = filterCategoryRows(rows, query) { names.getValue(it.id) }.map { it.id }
        assertEquals(listOf("anon"), find(" vpn "))
        assertEquals(listOf("social"), find("NETW"))
        assertEquals("by id", listOf("anon"), find("anon"))
        assertEquals(listOf("adult", "anon", "social"), find("  "))
        assertEquals(emptyList<String>(), find("zzz"))
    }

    private val catalog = listOf(
        AdGuardWebService("youtube", "YouTube"),
        AdGuardWebService("4chan", "4chan"),
        AdGuardWebService("chatgpt", "ChatGPT"),
        AdGuardWebService("9gag", "9GAG"),
    )

    private val entries = listOf(
        AdGuardListEntry("4chan", false),
        AdGuardListEntry("9gag", true),
        AdGuardListEntry("chatgpt", false),
        AdGuardListEntry("youtube", true),
    )

    @Test
    fun `rows are the catalog in name order, each blocked as the server says`() {
        assertEquals(
            listOf(
                AdGuardServiceRow("4chan", "4chan", false),
                AdGuardServiceRow("9gag", "9GAG", true),
                AdGuardServiceRow("chatgpt", "ChatGPT", false),
                AdGuardServiceRow("youtube", "YouTube", true),
            ),
            parentalServiceRows(catalog, entries),
        )
    }

    private val grouped = listOf(
        AdGuardWebService("youtube", "YouTube", "streaming"),
        AdGuardWebService("chatgpt", "ChatGPT", "ai"),
        AdGuardWebService("claude", "Claude", "ai"),
        AdGuardWebService("tiktok", "TikTok", "social_network"),
        AdGuardWebService("odd", "Odd one"),
    )

    @Test
    fun `chosen groups show the services of either, and the search narrows them`() {
        val rows = parentalServiceRows(grouped, listOf(AdGuardListEntry("retired", true)))
        fun find(query: String, vararg groups: String) = filterServiceRows(rows, query, groups.toSet()).map { it.id }
        assertEquals("no group is no filter", listOf("chatgpt", "claude", "odd", "tiktok", "youtube", "retired"), find(""))
        assertEquals(listOf("chatgpt", "claude"), find("", "ai"))
        assertEquals(listOf("chatgpt", "claude", "tiktok"), find("", "ai", "social_network"))
        assertEquals(listOf("claude"), find("cl", "ai", "streaming"))
        assertEquals(emptyList<String>(), find("youtube", "ai"))
    }

    @Test
    fun `the groups are those the catalog has, each once`() {
        assertEquals(setOf("streaming", "ai", "social_network"), serviceGroups(grouped).toSet())
        assertEquals(3, serviceGroups(grouped).size)
        assertEquals(emptyList<String>(), serviceGroups(catalog))
    }

    @Test
    fun `a catalog service the server doesn't list shows as not blocked`() {
        val rows = parentalServiceRows(catalog, entries.filterNot { it.id == "youtube" })

        assertEquals(AdGuardServiceRow("youtube", "YouTube", false), rows.last())
    }

    @Test
    fun `a blocked service the catalog doesn't know shows by its id at the end, so it can be unblocked`() {
        val rows = parentalServiceRows(catalog, entries + AdGuardListEntry("retired", true) + AdGuardListEntry("gone", false))

        assertEquals(AdGuardServiceRow("retired", null, true), rows.last())
        assertEquals(5, rows.size)
    }

    @Test
    fun `a repeated id shows once, so the list never has two rows with one key`() {
        // Review finding 2: Compose refuses two lazy-list items with the same key.
        val rows = parentalServiceRows(
            catalog + AdGuardWebService("youtube", "YouTube again"),
            entries + AdGuardListEntry("retired", true) + AdGuardListEntry("retired", true),
        )

        assertEquals(rows.map { it.id }.distinct(), rows.map { it.id })
        assertEquals("YouTube", rows.single { it.id == "youtube" }.name)
    }

    @Test
    fun `search matches names and ids, ignoring case and spaces around`() {
        val rows = parentalServiceRows(catalog, entries)

        assertEquals(listOf("chatgpt"), filterServiceRows(rows, " chat ").map { it.id })
        assertEquals(listOf("9gag"), filterServiceRows(rows, "9GAG").map { it.id })
        assertEquals(rows, filterServiceRows(rows, ""))
        assertEquals(emptyList<AdGuardServiceRow>(), filterServiceRows(rows, "zzz"))
    }

    @Test
    fun `the blocked count counts every blocked entry`() {
        assertEquals(2, blockedServiceCount(entries))
        assertEquals(0, blockedServiceCount(emptyList()))
    }
}
