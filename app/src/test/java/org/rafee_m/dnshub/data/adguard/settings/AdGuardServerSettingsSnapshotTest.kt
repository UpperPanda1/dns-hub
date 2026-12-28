package org.rafee_m.dnshub.data.adguard.settings

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.api.AdGuardDnsServerSettingsDto
import org.rafee_m.dnshub.data.adguard.api.adGuardFixture
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessState
import org.rafee_m.dnshub.domain.adguard.AdGuardServerGate

/**
 * The settings snapshot (plan 2026-12-18-adguard-settings-snapshot-and-list-writes, Task 1): one read of a server's
 * settings with every value kept, and `null` wherever the app doesn't know a value. A list the app can't read whole is
 * unknown, never shorter: the list writes send what was read back to AdGuard, which replaces the list with it.
 */
class AdGuardServerSettingsSnapshotTest {

    private fun snapshotOf(json: String): AdGuardServerSettingsSnapshot =
        Gson().fromJson(json, AdGuardDnsServerSettingsDto::class.java).toSnapshot()

    @Test
    fun `the settings fixture maps to every value`() {
        val snapshot = snapshotOf(adGuardFixture("official/dns_server_settings.json"))

        val expected = AdGuardServerSettingsSnapshot(
            protectionEnabled = true,
            safebrowsing = AdGuardServerSettingsSnapshot.Safebrowsing(
                enabled = true,
                blockDangerousDomains = true,
                blockNewlyRegisteredDomains = false,
                typosquatting = false,
                homoglyph = false,
                blockingMode = AdGuardBlockingMode(mode = "NONE", ipv4 = null, ipv6 = null),
            ),
            filterLists = AdGuardServerSettingsSnapshot.FilterLists(
                enabled = true,
                lists = listOf(AdGuardListEntry("adguard_dns_filter", enabled = true)),
            ),
            userRules = AdGuardServerSettingsSnapshot.UserRules(enabled = true, rules = emptyList(), rulesCount = 0),
            parental = AdGuardServerSettingsSnapshot.Parental(
                enabled = false,
                blockAdultWebsites = true,
                safeSearch = true,
                youtubeRestricted = true,
                blockedServices = listOf(
                    AdGuardListEntry("4chan", enabled = false),
                    AdGuardListEntry("500px", enabled = false),
                    AdGuardListEntry("9gag", enabled = false),
                ),
                schedule = emptyList(),
            ),
            access = AdGuardServerSettingsSnapshot.Access(
                enabled = true,
                allowedClients = emptyList(),
                blockedClients = emptyList(),
                blockedDomainRules = emptyList(),
                blockKnownScanners = true,
            ),
            blockingMode = AdGuardBlockingMode(mode = "NULL_IP", ipv4 = null, ipv6 = null),
            blockTtlSeconds = 10,
            blockChromePrefetch = true,
            blockFirefoxCanary = true,
            blockPrivateRelay = true,
            ipLogEnabled = false,
            autoConnectDevicesEnabled = false,
        )
        assertEquals(expected, snapshot)
    }

    @Test
    fun `an empty answer knows nothing`() {
        assertEquals(AdGuardServerSettingsSnapshot(), snapshotOf("{}"))
    }

    @Test
    fun `lists keep AdGuard's order and each entry list reads its own key`() {
        val snapshot = snapshotOf(
            """{"user_rules_settings":{"rules":["||b.example^","||a.example^"]},
               "access_settings":{"allowed_clients":["10.0.0.0/8"],"blocked_clients":["1.2.3.4","AS123"],
                                  "blocked_domain_rules":["x.example"]},
               "filter_lists_settings":{"filter_list":[{"filter_id":"b_list","id":"ignored","enabled":false},
                                                       {"filter_id":"a_list","enabled":true}]},
               "parental_control_settings":{"blocked_services":[{"id":"tiktok","filter_id":"ignored","enabled":true},
                                                                {"id":"9gag","enabled":false}]}}""",
        )

        assertEquals(listOf("||b.example^", "||a.example^"), snapshot.userRules?.rules)
        assertEquals(listOf("10.0.0.0/8"), snapshot.access?.allowedClients)
        assertEquals(listOf("1.2.3.4", "AS123"), snapshot.access?.blockedClients)
        assertEquals(listOf("x.example"), snapshot.access?.blockedDomainRules)
        assertEquals(
            listOf(AdGuardListEntry("b_list", enabled = false), AdGuardListEntry("a_list", enabled = true)),
            snapshot.filterLists?.lists,
        )
        assertEquals(
            listOf(AdGuardListEntry("tiktok", enabled = true), AdGuardListEntry("9gag", enabled = false)),
            snapshot.parental?.blockedServices,
        )
    }

    @Test
    fun `a list with a null element is unknown, and its siblings still read`() {
        val snapshot = snapshotOf(
            """{"user_rules_settings":{"enabled":true,"rules":["a",null],"rules_count":1},
               "access_settings":{"allowed_clients":["1.1.1.1"],"blocked_clients":[null],"blocked_domain_rules":[]},
               "filter_lists_settings":{"filter_list":[{"filter_id":"a","enabled":true},null]},
               "parental_control_settings":{"blocked_services":[null]}}""",
        )

        assertNull(snapshot.userRules?.rules)
        assertEquals(true, snapshot.userRules?.enabled)
        assertEquals(1, snapshot.userRules?.rulesCount)
        assertNull(snapshot.access?.blockedClients)
        assertEquals(listOf("1.1.1.1"), snapshot.access?.allowedClients)
        assertEquals(emptyList<String>(), snapshot.access?.blockedDomainRules)
        assertNull(snapshot.filterLists?.lists)
        assertNull(snapshot.parental?.blockedServices)
    }

    @Test
    fun `an entry without its id or without enabled makes its list unknown`() {
        val noId = snapshotOf(
            """{"filter_lists_settings":{"filter_list":[{"filter_id":"a","enabled":true},{"enabled":true}]},
               "parental_control_settings":{"blocked_services":[{"id":"x","enabled":true},
                                                                {"filter_id":"y","enabled":true}]}}""",
        )
        val noEnabled = snapshotOf(
            """{"filter_lists_settings":{"filter_list":[{"filter_id":"a"}]},
               "parental_control_settings":{"blocked_services":[{"id":"x","enabled":true},{"id":"y"}]}}""",
        )

        assertNull(noId.filterLists?.lists)
        assertNull(noId.parental?.blockedServices)
        assertNull(noEnabled.filterLists?.lists)
        assertNull(noEnabled.parental?.blockedServices)
    }

    @Test
    fun `a missing list is unknown, an empty list is empty`() {
        val snapshot =
            snapshotOf("""{"user_rules_settings":{"enabled":true},"access_settings":{"allowed_clients":[]}}""")

        assertNull(snapshot.userRules?.rules)
        assertEquals(emptyList<String>(), snapshot.access?.allowedClients)
        assertNull(snapshot.access?.blockedClients)
    }

    @Test
    fun `what a server refuses is known only as a whole, and an unknown switch counts as on`() {
        val access = AdGuardServerSettingsSnapshot.Access(null, listOf("a"), listOf("b"), listOf("c"))
        val rules = AdGuardServerSettingsSnapshot.UserRules(enabled = false, rules = listOf("||x^"))
        assertEquals(
            AdGuardServerGate(AdGuardAccessState(true, listOf("a"), listOf("b"), listOf("c")), rulesOn = false, rules = listOf("||x^")),
            AdGuardServerSettingsSnapshot(userRules = rules, access = access).gate(seesCategories = false),
        )
        assertNull(AdGuardServerSettingsSnapshot(userRules = rules).gate(seesCategories = false))
        assertNull(AdGuardServerSettingsSnapshot(access = access).gate(seesCategories = false))
        assertNull(AdGuardServerSettingsSnapshot(userRules = rules, access = access.copy(blockedClients = null)).gate(seesCategories = false))
    }

    // --- a server that filters nothing (measured 2026-12-26: its protection switch still says "on") ---

    private val nothing = AdGuardServerSettingsSnapshot(
        protectionEnabled = true,
        safebrowsing = AdGuardServerSettingsSnapshot.Safebrowsing(enabled = false, blockDangerousDomains = true),
        filterLists = AdGuardServerSettingsSnapshot.FilterLists(enabled = false, lists = listOf(AdGuardListEntry("a", true))),
        userRules = AdGuardServerSettingsSnapshot.UserRules(enabled = false, rules = listOf("||a^"), rulesCount = 1),
        parental = AdGuardServerSettingsSnapshot.Parental(enabled = false, blockAdultWebsites = true),
    )

    @Test
    fun `a server filters nothing only while all four pages are off`() {
        assertEquals(true, nothing.filtersNothing())
        val oneOn = listOf(
            nothing.copy(safebrowsing = nothing.safebrowsing?.copy(enabled = true)),
            nothing.copy(filterLists = nothing.filterLists?.copy(enabled = true)),
            nothing.copy(userRules = nothing.userRules?.copy(enabled = true)),
            nothing.copy(parental = nothing.parental?.copy(enabled = true)),
        )
        oneOn.forEach { assertEquals("$it", false, it.filtersNothing()) }
    }

    @Test
    fun `a page that is on with nothing in it filters nothing either`() {
        val empty = listOf(
            nothing.copy(filterLists = AdGuardServerSettingsSnapshot.FilterLists(true, emptyList())),
            nothing.copy(filterLists = AdGuardServerSettingsSnapshot.FilterLists(true, listOf(AdGuardListEntry("a", false)))),
            nothing.copy(userRules = AdGuardServerSettingsSnapshot.UserRules(true, emptyList(), 0)),
            nothing.copy(safebrowsing = AdGuardServerSettingsSnapshot.Safebrowsing(true, false, false, false, false)),
        )
        empty.forEach { assertEquals("$it", true, it.filtersNothing()) }
        // Categories are blocked there too, and the official answer doesn't show them.
        val parental = AdGuardServerSettingsSnapshot.Parental(true, false, false, false, emptyList(), emptyList())
        assertEquals(false, nothing.copy(parental = parental).filtersNothing())
        // `GET dns_servers` leaves the rules out, but not their number.
        assertEquals(false, nothing.copy(userRules = AdGuardServerSettingsSnapshot.UserRules(true, emptyList(), 3)).filtersNothing())
    }

    @Test
    fun `what AdGuard left out may filter`() {
        val unknown = listOf(
            AdGuardServerSettingsSnapshot(),
            nothing.copy(safebrowsing = null),
            nothing.copy(filterLists = null),
            nothing.copy(userRules = null),
            nothing.copy(parental = null),
            nothing.copy(filterLists = AdGuardServerSettingsSnapshot.FilterLists(true, null)),
            nothing.copy(userRules = AdGuardServerSettingsSnapshot.UserRules(true, emptyList(), null)),
            nothing.copy(safebrowsing = AdGuardServerSettingsSnapshot.Safebrowsing(true, false, false, false, null)),
        )
        unknown.forEach { assertEquals("$it", false, it.filtersNothing()) }
    }

    // --- own lists: "on" isn't "works" (live 2026-12-27: over the rule limit a list is stored as on and blocks nothing) ---

    private fun onlyLists(vararg on: String) =
        nothing.copy(filterLists = AdGuardServerSettingsSnapshot.FilterLists(true, on.map { AdGuardListEntry(it, true) } + AdGuardListEntry("off", false)))

    @Test
    fun `an own list that doesn't work filters nothing`() {
        val states = mapOf("custom_1" to AdGuardCustomListState.OverLimit, "custom_2" to AdGuardCustomListState.Broken)

        assertEquals(true, onlyLists("custom_1", "custom_2").filtersNothing(states))
        assertEquals(false, onlyLists("custom_1", "custom_3").filtersNothing(states + ("custom_3" to AdGuardCustomListState.Working)))
        assertEquals("AdGuard's own list", false, onlyLists("custom_1", "adguard_dns_filter").filtersNothing(states))
        assertEquals("another page", false, onlyLists("custom_1").copy(parental = AdGuardServerSettingsSnapshot.Parental(enabled = true)).filtersNothing(states))
    }

    @Test
    fun `while nobody knows whether the only list works, neither is said`() {
        assertNull(onlyLists("custom_1").filtersNothing())
        assertNull(onlyLists("custom_1").filtersNothing(mapOf("custom_1" to AdGuardCustomListState.Checking)))
        assertNull(
            onlyLists("custom_1", "custom_2")
                .filtersNothing(mapOf("custom_1" to AdGuardCustomListState.OverLimit, "custom_2" to AdGuardCustomListState.Unknown)),
        )
        val off = onlyLists("custom_1").let { it.copy(filterLists = it.filterLists?.copy(enabled = false)) }
        assertEquals("the page is off, whatever the list does", true, off.filtersNothing())
    }
}
