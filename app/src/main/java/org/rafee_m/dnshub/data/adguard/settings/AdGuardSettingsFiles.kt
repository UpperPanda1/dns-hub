package org.rafee_m.dnshub.data.adguard.settings

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import java.time.Instant
import java.time.format.DateTimeParseException
import org.rafee_m.dnshub.data.adguard.api.AdGuardDnsServerSettingsDto
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessKind
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessList
import org.rafee_m.dnshub.domain.adguard.AdGuardGuardedServer
import org.rafee_m.dnshub.domain.adguard.AdGuardParentalCategory
import org.rafee_m.dnshub.domain.adguard.adGuardAccessRow
import org.rafee_m.dnshub.domain.adguard.countedUserRules

// A server's settings as AdGuard's own file (plan 2026-12-29-adguard-server-actions, Task 2): is a chosen file one, what would it change, and what
// has to be put right before it is sent. The file is kept as AdGuard wrote it, so that a setting the app has never heard of isn't lost; to
// understand it, it is read into the same [AdGuardServerSettingsSnapshot] as every other answer about a server.

/** The most a file may have: 900 KB went through, 1.2 MB didn't [live 2026-12-29], and the form around it counts too. */
const val ADGUARD_SETTINGS_FILE_MAX = 900_000

/** Why a chosen file can't be used. */
enum class AdGuardSettingsFileProblem { Unreadable, TooBig, NotSettings }

/** A server's settings as a file. Never prints itself: it holds the user's rules and Access lists. */
class AdGuardSettingsFile private constructor(internal val json: JsonObject, val settings: AdGuardServerSettingsSnapshot) {

    /** When AdGuard wrote it; `null` when it doesn't say. */
    val created: Instant?
        get() = try {
            json.text("time_created")?.let(Instant::parse)
        } catch (_: DateTimeParseException) {
            null
        }

    /** What "Save as" writes. */
    fun content(): String = json.toString()

    /** The same file with other user rules. */
    fun withUserRules(rules: List<String>): AdGuardSettingsFile {
        val changed = json.deepCopy().apply { add(USER_RULES, JsonArray().apply { rules.forEach(::add) }) }
        return AdGuardSettingsFile(changed, settings.copy(userRules = settings.userRules?.copy(rules = rules)))
    }

    /** An Access entry that AdGuard stores although its DNS servers then take over no change to this server any more; `null` without one. */
    fun stoppingEntry(): String? = listOf(
        AdGuardAccessList.AllowedClients to settings.access?.allowedClients,
        AdGuardAccessList.DisallowedClients to settings.access?.blockedClients,
    ).firstNotNullOfOrNull { (list, entries) -> entries?.firstOrNull { adGuardAccessRow(list, it).kind == AdGuardAccessKind.StopsServer } }

    /** What could keep the app out; `null` when the Access lists or the rules can't be read. A switch that isn't known counts as on. */
    fun guarded(): AdGuardGuardedServer? = settings.gate(seesCategories = true)?.let { gate ->
        AdGuardGuardedServer(
            gate = gate,
            protectionOn = settings.protectionEnabled ?: true,
            ownLists = settings.filterLists?.takeIf { it.enabled != false }?.lists.orEmpty()
                .filter { it.enabled && isCustomBlocklist(it.id) }.map { it.id }.toSet(),
        )
    }

    override fun toString(): String = "AdGuardSettingsFile(****)"

    companion object {
        /** `null` when AdGuard's settings can't be read from [json]. */
        fun of(json: JsonObject): AdGuardSettingsFile? = json.toSettings()?.let { AdGuardSettingsFile(json, it) }
    }
}

/** The file [content] holds, as it is; `null` when it isn't AdGuard's settings. That it may lack something is for [completeSettingsFile]. */
fun readSettingsFile(content: ByteArray): JsonObject? {
    val json = try {
        JsonParser.parseString(content.decodeToString().removePrefix("\uFEFF"))
    } catch (_: JsonParseException) {
        return null
    }
    // One of AdGuard's names is enough: a file somebody wrote by hand can hold just the rules.
    return (json as? JsonObject)?.takeIf { file -> file.keySet().any { it in PLACES || it == CATEGORIES } }
}

/** The ids AdGuard knows for this account. Another account's own blocklists aren't among them. */
class AdGuardKnownIds(val blocklists: Set<String>, val services: Set<String>, val categories: Set<String>)

/** What a file holds that AdGuard wouldn't take. */
enum class AdGuardLeftOut { Blocklists, Services, Categories, Settings }

/** @param leftOut how many of each kind were left out; without them AdGuard would refuse the whole file, or do worse. */
class AdGuardCompleteFile(val file: AdGuardSettingsFile, val leftOut: Map<AdGuardLeftOut, Int>)

/** Whether [file] names a blocklist, service or category that [current] doesn't, so that [AdGuardKnownIds] have to be read. */
fun needsKnownIds(current: AdGuardSettingsFile, file: JsonObject): Boolean =
    ENTRY_LISTS.any { (field, id, _) -> (file.ids(field, id) - current.json.ids(field, id)).isNotEmpty() }

/**
 * [file] laid over [current], the server's settings of this moment, so that what is sent is always whole: AdGuard takes a switch the file
 * doesn't mention for "off", and an empty file would leave the server without protection [live 2026-12-29, docs/API.md §3.5].
 *
 * Left out, and counted, is what AdGuard would refuse the whole file for (a setting, blocklist or service it doesn't know) and a category it doesn't
 * know, for which it would switch off all of them.
 *
 * @param known `null` when nothing had to be looked up.
 * @return `null` when a value isn't of the kind AdGuard uses there: the file is damaged.
 */
fun completeSettingsFile(current: AdGuardSettingsFile, file: JsonObject, known: AdGuardKnownIds?): AdGuardCompleteFile? {
    val now = current.json
    val whole = JsonObject()
    val leftOut = mutableMapOf<AdGuardLeftOut, Int>()
    for ((name, value) in now.entrySet()) {
        val given = file.get(name)?.takeUnless { it.isJsonNull }
        if (given != null && !value.isJsonNull && !given.isSameKindAs(value)) return null
        whole.add(name, given ?: value)
    }
    // The answer for blocked domains and its addresses are one setting: with an answer, an address that isn't there is one that goes.
    for (page in listOf("", "parental_", "safebrowsing_")) {
        val answered = file.get("${page}blocking_mode")?.isJsonNull == false
        for (address in listOf("${page}ipv4_blocking_address", "${page}ipv6_blocking_address")) {
            if (now.has(address)) whole.add(address, if (answered) file.get(address) ?: JsonNull.INSTANCE else now.get(address))
        }
    }
    for ((field, id, kind) in ENTRY_LISTS) {
        val entries = whole.get(field) as? JsonArray ?: continue
        val allowed = now.ids(field, id) + known?.of(kind).orEmpty()
        val (good, bad) = entries.partition { (it as? JsonObject)?.text(id) in allowed }
        if (bad.isEmpty()) continue
        leftOut[kind] = bad.size
        whole.add(field, JsonArray().apply { good.forEach(::add) })
    }
    (file.keySet() - now.keySet()).size.takeIf { it > 0 }?.let { leftOut[AdGuardLeftOut.Settings] = it }
    return AdGuardSettingsFile.of(whole)?.let { AdGuardCompleteFile(it, leftOut) }
}

/** What [settingsChanges] counts. */
enum class AdGuardSettingsPart { UserRules, Blocklists, Services, Categories, AccessEntries, Pauses }

/** One line of "What changes". */
sealed interface AdGuardSettingsChange {
    data class Switched(val setting: AdGuardBooleanSetting, val on: Boolean) : AdGuardSettingsChange

    /** How many are on, before and after; the same number twice: others than before. */
    data class Entries(val part: AdGuardSettingsPart, val before: Int, val after: Int) : AdGuardSettingsChange
    data class Answer(val after: AdGuardBlockingMode) : AdGuardSettingsChange
    data class Ttl(val seconds: Int) : AdGuardSettingsChange

    /** Something the app has no page for. */
    data object Other : AdGuardSettingsChange
}

/** What would be different; empty when both say the same, whenever they were written. */
fun settingsChanges(before: AdGuardSettingsFile, after: AdGuardSettingsFile): List<AdGuardSettingsChange> = buildList {
    val old = before.settings
    val new = after.settings
    for (setting in AdGuardSettingRegistry.all) {
        val on = setting.read(new) ?: continue
        if (on != setting.read(old)) add(AdGuardSettingsChange.Switched(setting, on))
    }
    for (part in AdGuardSettingsPart.entries) {
        if (part.entries(old) != part.entries(new)) add(AdGuardSettingsChange.Entries(part, part.count(old), part.count(new)))
    }
    new.blockingMode?.let { if (it != old.blockingMode) add(AdGuardSettingsChange.Answer(it)) }
    new.blockTtlSeconds?.let { if (it != old.blockTtlSeconds) add(AdGuardSettingsChange.Ttl(it)) }
    if (before.json.unread() != after.json.unread()) add(AdGuardSettingsChange.Other)
}

/** What a reset takes away for certain: a new server has none of these. (Which blocklist it starts with is AdGuard's choice.) */
fun resetLosses(now: AdGuardSettingsFile): List<AdGuardSettingsChange.Entries> = AdGuardSettingsPart.entries
    .filter { it != AdGuardSettingsPart.Blocklists && it.entries(now.settings).isNotEmpty() }
    .map { AdGuardSettingsChange.Entries(it, it.count(now.settings), 0) }

/** The entries as they are compared: in order where the order means something, and without what AdGuard drops by itself. */
private fun AdGuardSettingsPart.entries(settings: AdGuardServerSettingsSnapshot): Collection<Any> = when (this) {
    // Empty lines at the end are gone when AdGuard has stored the rules.
    AdGuardSettingsPart.UserRules -> settings.userRules?.rules.orEmpty().dropLastWhile(String::isEmpty)
    // One that is there but off counts: AdGuard keeps it, unlike a service that is off [live 2026-12-29].
    AdGuardSettingsPart.Blocklists -> settings.filterLists?.lists.orEmpty().toSet()
    AdGuardSettingsPart.Services -> settings.parental?.blockedServices.on()
    AdGuardSettingsPart.Categories -> settings.parental?.blockedCategories.on()
    AdGuardSettingsPart.AccessEntries -> settings.access?.run {
        allowedClients.orEmpty().map { "allowed" to it } + blockedClients.orEmpty().map { "client" to it } + blockedDomainRules.orEmpty().map { "domain" to it }
    }.orEmpty().toSet()
    AdGuardSettingsPart.Pauses -> settings.parental?.schedule.orEmpty().toSet()
}

private fun AdGuardSettingsPart.count(settings: AdGuardServerSettingsSnapshot): Int = when (this) {
    AdGuardSettingsPart.UserRules -> countedUserRules(settings.userRules?.rules.orEmpty())
    AdGuardSettingsPart.Blocklists -> settings.filterLists?.lists.orEmpty().count { it.enabled }
    AdGuardSettingsPart.Pauses -> settings.parental?.schedule.orEmpty().sumOf { it.pauses.size }
    AdGuardSettingsPart.Services, AdGuardSettingsPart.Categories, AdGuardSettingsPart.AccessEntries -> entries(settings).size
}

private fun List<AdGuardListEntry>?.on(): Set<String> = orEmpty().filter { it.enabled }.map { it.id }.toSet()

private const val USER_RULES = "user_rules"
private const val CATEGORIES = "blocked_filtering_categories"
private const val SCHEDULE = "screen_time_schedule"

/** Where each field of the file stands in the settings the official API sends: its section (`null`: at the top) and its name there. */
private val PLACES: Map<String, Pair<String?, String>> = buildMap {
    fun section(name: String, vararg fields: Pair<String, String>) = fields.forEach { (file, api) -> put(file, name to api) }
    section("user_rules_settings", "user_rules_enabled" to "enabled", USER_RULES to "rules")
    section("filter_lists_settings", "filter_lists_enabled" to "enabled", "filter_list" to "filter_list")
    section("blocking_mode_settings", *listOf("blocking_mode", "ipv4_blocking_address", "ipv6_blocking_address").map { it to it }.toTypedArray())
    section(
        "safebrowsing_settings",
        "safebrowsing_enabled" to "enabled",
        *listOf("block_dangerous_domains", "block_nrd", "typosquatting_protection_enabled", "homoglyph_protection_enabled").map { it to it }.toTypedArray(),
    )
    section(
        "parental_control_settings",
        "parental_enabled" to "enabled",
        *listOf("block_adult_websites_enabled", "engines_safe_search_enabled", "youtube_safe_search_enabled", "blocked_services", SCHEDULE).map { it to it }.toTypedArray(),
    )
    section(
        "access_settings",
        "access_settings_enabled" to "enabled",
        *listOf("allowed_clients", "blocked_clients", "blocked_domain_rules", "block_known_scanners").map { it to it }.toTypedArray(),
    )
    for (field in listOf(
        "protection_enabled", "block_ttl_seconds", "block_private_relay", "block_firefox_canary", "block_chrome_prefetch", "ip_log_enabled",
        "auto_connect_devices_enabled",
    )) put(field, null to field)
}

/** The lists whose entries AdGuard has to know: field, name of the id in an entry, kind. */
private val ENTRY_LISTS = listOf(
    Triple("filter_list", "filter_id", AdGuardLeftOut.Blocklists),
    Triple("blocked_services", "id", AdGuardLeftOut.Services),
    Triple(CATEGORIES, "id", AdGuardLeftOut.Categories),
)

private fun AdGuardKnownIds.of(kind: AdGuardLeftOut): Set<String> = when (kind) {
    AdGuardLeftOut.Blocklists -> blocklists
    AdGuardLeftOut.Services -> services
    AdGuardLeftOut.Categories -> categories
    AdGuardLeftOut.Settings -> emptySet()
}

/** The flat file, put into the shape of the official answer and read like one; `null` when a value is of another kind than AdGuard's. */
private fun JsonObject.toSettings(): AdGuardServerSettingsSnapshot? {
    val nested = JsonObject()
    for ((field, place) in PLACES) {
        val value = get(field) ?: continue
        val (section, name) = place
        val parent = if (section == null) nested else nested.getAsJsonObject(section) ?: JsonObject().also { nested.add(section, it) }
        parent.add(name, value)
    }
    val settings = try {
        Gson().fromJson(nested, AdGuardDnsServerSettingsDto::class.java).toSnapshot()
    } catch (_: JsonParseException) {
        return null
    }
    // The file names only the blocked ones. The others are off, "Software" above all: "not known" would mean a question.
    val blocked = onIds(CATEGORIES, "id") ?: return settings
    val categories = (AdGuardParentalCategory.entries.map { it.apiValue } + blocked).distinct().map { AdGuardListEntry(it, it in blocked) }
    return settings.copy(parental = (settings.parental ?: AdGuardServerSettingsSnapshot.Parental()).copy(blockedCategories = categories))
}

/** What the app doesn't read into the settings: fields it doesn't know, and a schedule it can't read whole. */
private fun JsonObject.unread(): Map<String, JsonElement> = entrySet()
    .filter { (name, _) -> name !in PLACES && name != CATEGORIES && name != "version" && name != "time_created" }
    .associate { it.key to it.value }
    .let { rest -> if (toSettings()?.parental?.schedule == null) rest + (SCHEDULE to (get(SCHEDULE) ?: JsonNull.INSTANCE)) else rest }

private fun JsonObject.ids(field: String, id: String): Set<String> =
    (get(field) as? JsonArray)?.mapNotNull { (it as? JsonObject)?.text(id) }.orEmpty().toSet()

private fun JsonObject.onIds(field: String, id: String): Set<String>? =
    (get(field) as? JsonArray)?.mapNotNull { it as? JsonObject }
        ?.filter { (it.get("enabled") as? JsonPrimitive)?.let { on -> on.isBoolean && on.asBoolean } == true }?.mapNotNull { it.text(id) }?.toSet()

private fun JsonObject.text(name: String): String? = (get(name) as? JsonPrimitive)?.takeIf { it.isString }?.asString

private fun JsonElement.isSameKindAs(other: JsonElement): Boolean = when (this) {
    is JsonPrimitive -> other is JsonPrimitive && isBoolean == other.isBoolean && isNumber == other.isNumber && isString == other.isString
    is JsonArray -> other is JsonArray
    is JsonObject -> other is JsonObject
    else -> true
}
