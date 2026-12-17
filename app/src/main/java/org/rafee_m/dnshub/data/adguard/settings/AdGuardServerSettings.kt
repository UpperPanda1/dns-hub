package org.rafee_m.dnshub.data.adguard.settings

import com.google.gson.JsonObject
import org.rafee_m.dnshub.data.adguard.api.AdGuardDnsServerSettingsDto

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
 * @param reader reads the value from AdGuard's answer; `null` when AdGuard sent nothing for it.
 */
class AdGuardBooleanSetting(
    val id: AdGuardSettingId,
    val section: String?,
    val field: String,
    private val reader: (AdGuardDnsServerSettingsDto) -> Boolean?,
) {
    fun read(settings: AdGuardDnsServerSettingsDto): Boolean? = reader(settings)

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

/** Every AdGuard server setting the app knows, grouped by the page that shows it. */
object AdGuardSettingRegistry {

    private const val SAFEBROWSING = "safebrowsing_settings"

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

    val all: List<AdGuardBooleanSetting> = security

    /** The value of every known setting in one settings answer; `null` where AdGuard sent nothing. */
    fun read(settings: AdGuardDnsServerSettingsDto): Map<AdGuardSettingId, Boolean?> =
        all.associate { it.id to it.read(settings) }
}
