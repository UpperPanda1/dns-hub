package org.rafee_m.dnshub.data.adguard.settings

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import org.rafee_m.dnshub.domain.adguard.AdGuardPause
import org.rafee_m.dnshub.domain.adguard.AdGuardScheduleDay
import org.rafee_m.dnshub.domain.adguard.AdGuardTimeOfDay

// The AdGuard server settings the app reads and writes, as data (CLAUDE.md §8 "Data-driven settings"): one registry
// row per switch, saying where the value lives in AdGuard's settings object and how to read it. Pages and Home take
// their rows from here instead of each knowing field names (plan 2026-12-17-adguard-settings-foundation-and-security).

/** Names one AdGuard server setting inside the app, e.g. `safebrowsing.block_nrd`. Never sent to AdGuard. */
@JvmInline
value class AdGuardSettingId(val value: String)

/**
 * One on/off setting of an AdGuard DNS server.
 *
 * @param section the nested object in `/oapi/v1/dns_servers/{id}/settings` that holds it, e.g.
 *   `safebrowsing_settings`, or `null` when the field is at the top level.
 * @param field the field's JSON name inside [section].
 * @param reader reads the value from one settings read; `null` when the app doesn't know it.
 */
class AdGuardBooleanSetting(
    val id: AdGuardSettingId,
    val section: String?,
    val field: String,
    private val reader: (AdGuardServerSettingsSnapshot) -> Boolean?,
) {
    fun read(settings: AdGuardServerSettingsSnapshot): Boolean? = reader(settings)

    /**
     * The write body: `{"<section>":{"<field>":value}}`, or `{"<field>":value}` at the top level, and nothing else.
     * AdGuard's settings `PUT` is partial, also inside nested objects (docs/API.md §3.5, live 2026-11-28), so any
     * other key would overwrite a value the website or another screen changed meanwhile.
     */
    fun body(value: Boolean): JsonObject {
        val leaf = JsonObject().apply { addProperty(field, value) }
        return if (section == null) leaf else JsonObject().apply { add(section, leaf) }
    }

    override fun toString(): String = "AdGuardBooleanSetting(${id.value})"
}

/**
 * One setting of an AdGuard DNS server that is neither a switch nor a list: a number, or a small object that is written whole.
 *
 * @param reader reads the value from one settings read; `null` when the app doesn't know it.
 * @param change the same settings read with another value in it, so a page can show a change before AdGuard has answered.
 * @param body the write body: this one field and nothing else, as for [AdGuardBooleanSetting.body].
 */
class AdGuardValueSetting<V : Any>(
    val id: AdGuardSettingId,
    private val reader: (AdGuardServerSettingsSnapshot) -> V?,
    val change: (AdGuardServerSettingsSnapshot, V) -> AdGuardServerSettingsSnapshot,
    val body: (V) -> JsonObject,
) {
    fun read(settings: AdGuardServerSettingsSnapshot): V? = reader(settings)
}

/** Every AdGuard server setting the app knows, grouped by the page that shows it. */
object AdGuardSettingRegistry {

    private const val SAFEBROWSING = "safebrowsing_settings"
    private const val ACCESS = "access_settings"
    private const val PARENTAL = "parental_control_settings"

    /** The server's own protection switch (website: Home, on each server; plan 2026-12-24-adguard-home-switches). */
    val serverProtection = AdGuardBooleanSetting(AdGuardSettingId("protection"), section = null, field = "protection_enabled") {
        it.protectionEnabled
    }

    // Security page (website: Server settings → Security; read live 2026-12-17).
    val securityEnabled = AdGuardBooleanSetting(AdGuardSettingId("safebrowsing.enabled"), SAFEBROWSING, "enabled") {
        it.safebrowsing?.enabled
    }
    val blockDangerousDomains = AdGuardBooleanSetting(
        AdGuardSettingId("safebrowsing.block_dangerous_domains"),
        SAFEBROWSING,
        "block_dangerous_domains",
    ) { it.safebrowsing?.blockDangerousDomains }
    val blockNewlyRegisteredDomains = AdGuardBooleanSetting(
        AdGuardSettingId("safebrowsing.block_nrd"),
        SAFEBROWSING,
        "block_nrd",
    ) { it.safebrowsing?.blockNewlyRegisteredDomains }
    val typosquatting = AdGuardBooleanSetting(
        AdGuardSettingId("safebrowsing.typosquatting_protection_enabled"),
        SAFEBROWSING,
        "typosquatting_protection_enabled",
    ) { it.safebrowsing?.typosquatting }
    val homoglyph = AdGuardBooleanSetting(
        AdGuardSettingId("safebrowsing.homoglyph_protection_enabled"),
        SAFEBROWSING,
        "homoglyph_protection_enabled",
    ) { it.safebrowsing?.homoglyph }

    /** The Security page: its switch first, then the four protections in the website's order. */
    val security: List<AdGuardBooleanSetting> =
        listOf(securityEnabled, blockDangerousDomains, blockNewlyRegisteredDomains, typosquatting, homoglyph)

    // Blocklists page (website: Server settings → Blocklists; read live 2026-12-18): its switch. The lists themselves
    // are `filterLists` below, changed through `editServerList` (plan 2026-12-18-adguard-blocklists).
    val filterListsEnabled = AdGuardBooleanSetting(
        AdGuardSettingId("filter_lists.enabled"),
        "filter_lists_settings",
        "enabled",
    ) { it.filterLists?.enabled }

    /** The Blocklists page's switches: only its master switch. */
    val blocklists: List<AdGuardBooleanSetting> = listOf(filterListsEnabled)


    // User rules page (website: Server settings → User rules): its switch for all rules (plan 2026-12-18, Task 4).
    val userRulesEnabled = AdGuardBooleanSetting(AdGuardSettingId("user_rules.enabled"), "user_rules_settings", "enabled") {
        it.userRules?.enabled
    }


    // Parental control page (website: Server settings → Parental control; read live 2026-12-19): its switch, then the
    // three protections in the website's order (plan 2026-12-19-adguard-parental, Task 3).
    val parentalEnabled = AdGuardBooleanSetting(AdGuardSettingId("parental_control.enabled"), PARENTAL, "enabled") {
        it.parental?.enabled
    }
    val blockAdultWebsites = AdGuardBooleanSetting(
        AdGuardSettingId("parental_control.block_adult_websites_enabled"),
        PARENTAL,
        "block_adult_websites_enabled",
    ) { it.parental?.blockAdultWebsites }
    val safeSearch = AdGuardBooleanSetting(
        AdGuardSettingId("parental_control.engines_safe_search_enabled"),
        PARENTAL,
        "engines_safe_search_enabled",
    ) { it.parental?.safeSearch }
    val youtubeRestricted = AdGuardBooleanSetting(
        AdGuardSettingId("parental_control.youtube_safe_search_enabled"),
        PARENTAL,
        "youtube_safe_search_enabled",
    ) { it.parental?.youtubeRestricted }

    /** The Parental control page's switches: its switch first, then the three protections. */
    val parental: List<AdGuardBooleanSetting> = listOf(parentalEnabled, blockAdultWebsites, safeSearch, youtubeRestricted)

    // Access page (website: Server settings → Access settings; read live 2026-12-24): the switch in its title, then the scanners
    // (plan 2026-12-24-adguard-access, Task 2). Its three lists are below.
    val accessEnabled = AdGuardBooleanSetting(AdGuardSettingId("access.enabled"), ACCESS, "enabled") { it.access?.enabled }
    val blockKnownScanners = AdGuardBooleanSetting(
        AdGuardSettingId("access.block_known_scanners"),
        ACCESS,
        "block_known_scanners",
    ) { it.access?.blockKnownScanners }

    /** The Access page's switches: its own first, then "Block known scanners". */
    val access: List<AdGuardBooleanSetting> = listOf(accessEnabled, blockKnownScanners)

    // Advanced page (website: Server settings → Advanced; measured live 2026-12-25, plan 2026-12-25-adguard-advanced): its five
    // switches in the page's order. The first three also work while the server's protection is off.
    val blockPrivateRelay = AdGuardBooleanSetting(AdGuardSettingId("advanced.private_relay"), section = null, field = "block_private_relay") {
        it.blockPrivateRelay
    }
    val blockFirefoxCanary = AdGuardBooleanSetting(AdGuardSettingId("advanced.firefox_canary"), section = null, field = "block_firefox_canary") {
        it.blockFirefoxCanary
    }
    val blockChromePrefetch = AdGuardBooleanSetting(AdGuardSettingId("advanced.chrome_prefetch"), section = null, field = "block_chrome_prefetch") {
        it.blockChromePrefetch
    }
    val logIpAddresses = AdGuardBooleanSetting(AdGuardSettingId("advanced.log_ip"), section = null, field = "ip_log_enabled") {
        it.ipLogEnabled
    }
    val autoConnectDevices = AdGuardBooleanSetting(AdGuardSettingId("advanced.auto_connect"), section = null, field = "auto_connect_devices_enabled") {
        it.autoConnectDevicesEnabled
    }

    val advanced: List<AdGuardBooleanSetting> =
        listOf(blockPrivateRelay, blockFirefoxCanary, blockChromePrefetch, logIpAddresses, autoConnectDevices)

    /** How long, in seconds, a device keeps the answer to a blocked request: 0 to 3600. */
    val blockTtl = AdGuardValueSetting(
        AdGuardSettingId("advanced.block_ttl"),
        reader = { it.blockTtlSeconds },
        change = { settings, seconds -> settings.copy(blockTtlSeconds = seconds) },
        body = { JsonObject().apply { addProperty("block_ttl_seconds", it) } },
    )

    /**
     * How blocked domains are answered. AdGuard wants `blocking_mode` in every write and refuses an empty address, so the
     * object is written whole and an address that isn't there is left out. Any mode but `CUSTOM_IP` deletes the addresses.
     */
    val blockingAnswer = AdGuardValueSetting(
        AdGuardSettingId("advanced.blocking_mode"),
        reader = { it.blockingMode },
        change = { settings, mode -> settings.copy(blockingMode = mode) },
        body = { mode ->
            JsonObject().apply {
                add(
                    "blocking_mode_settings",
                    JsonObject().apply {
                        addProperty("blocking_mode", mode.mode)
                        mode.ipv4?.let { addProperty("ipv4_blocking_address", it) }
                        mode.ipv6?.let { addProperty("ipv6_blocking_address", it) }
                    },
                )
            }
        },
    )

    /** The settings that are neither a switch nor a list. */
    val values: List<AdGuardValueSetting<*>> = listOf(blockTtl, blockingAnswer)

    /** The switch of each page, in the website's order (its *Server settings* page; plan 2026-12-26-adguard-server-group). */
    val pageSwitches: List<AdGuardBooleanSetting> =
        listOf(filterListsEnabled, securityEnabled, parentalEnabled, userRulesEnabled, accessEnabled)

    val all: List<AdGuardBooleanSetting> =
        listOf(serverProtection) + security + blocklists + userRulesEnabled + parental + access + advanced

    // Lists, changed only through `editServerList` (plan 2026-12-18-adguard-settings-snapshot-and-list-writes).
    // Field names from the spec (v1.17.4); every one checked live on a throwaway server on 2026-12-18.

    val userRules = stringList(AdGuardSettingId("user_rules.rules"), "user_rules_settings", "rules") {
        it.userRules?.rules
    }
    val filterLists = entryList(
        AdGuardSettingId("filter_lists.filter_list"),
        "filter_lists_settings",
        "filter_list",
        key = "filter_id",
    ) { it.filterLists?.lists }
    val blockedServices = entryList(
        AdGuardSettingId("parental_control.blocked_services"),
        PARENTAL,
        "blocked_services",
        key = "id",
    ) { it.parental?.blockedServices }
    val allowedClients = stringList(AdGuardSettingId("access.allowed_clients"), ACCESS, "allowed_clients") {
        it.access?.allowedClients
    }
    val blockedClients = stringList(AdGuardSettingId("access.blocked_clients"), ACCESS, "blocked_clients") {
        it.access?.blockedClients
    }
    val blockedDomainRules = stringList(
        AdGuardSettingId("access.blocked_domain_rules"),
        ACCESS,
        "blocked_domain_rules",
    ) { it.access?.blockedDomainRules }

    /**
     * The pause schedule: one entry per day with pauses, `{"day_of_week":"MONDAY","periods":[{"start":{"hours":9,
     * "minutes":0},"end":{…}}]}`. AdGuard replaces the whole list on every write (live 2026-12-19), so it changes only
     * through `editServerList` with an edit from `domain/adguard/AdGuardSchedule.kt`. Only `periods` is sent, never
     * the deprecated `enabled`/`from_time`/`to_time`.
     */
    val pauseSchedule = AdGuardListSetting<AdGuardScheduleDay>(
        AdGuardSettingId("parental_control.screen_time_schedule"),
        listOf(PARENTAL, "screen_time_schedule", "daily_schedule"),
        reader = { it.parental?.schedule },
    ) { day ->
        JsonObject().apply {
            addProperty("day_of_week", day.day.name)
            add("periods", JsonArray().apply { day.pauses.forEach { add(it.toJson()) } })
        }
    }

    val lists: List<AdGuardListSetting<*>> =
        listOf(userRules, filterLists, blockedServices, allowedClients, blockedClients, blockedDomainRules, pauseSchedule)

    private fun stringList(
        id: AdGuardSettingId,
        section: String,
        field: String,
        reader: (AdGuardServerSettingsSnapshot) -> List<String>?,
    ) = AdGuardListSetting(id, listOf(section, field), reader) { JsonPrimitive(it) }

    /** A list of switchable entries, each written as `{"<key>":id,"enabled":…}`. */
    private fun entryList(
        id: AdGuardSettingId,
        section: String,
        field: String,
        key: String,
        reader: (AdGuardServerSettingsSnapshot) -> List<AdGuardListEntry>?,
    ) = AdGuardListSetting(id, listOf(section, field), reader) { entry ->
        JsonObject().apply {
            addProperty(key, entry.id)
            addProperty("enabled", entry.enabled)
        }
    }

    /** The value of every known setting in one settings read; `null` where the app doesn't know it. */
    fun read(settings: AdGuardServerSettingsSnapshot): Map<AdGuardSettingId, Boolean?> =
        all.associate { it.id to it.read(settings) }
}

private fun AdGuardPause.toJson() = JsonObject().apply {
    add("start", start.toJson())
    add("end", end.toJson())
}

private fun AdGuardTimeOfDay.toJson() = JsonObject().apply {
    addProperty("hours", hours)
    addProperty("minutes", minutes)
}
