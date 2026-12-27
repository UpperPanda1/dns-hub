package org.rafee_m.dnshub.data.adguard.settings

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.api.adGuardApiCall
import org.rafee_m.dnshub.data.adguard.api.toAdGuardEmptyResult
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId

// Changing a list in a server's settings (plan 2026-12-18-adguard-settings-snapshot-and-list-writes, Task 2;
// CLAUDE.md §9). AdGuard replaces a list with what is sent (live 2026-11-28 and 2026-12-18): a list sent from an old
// copy, or from a read that lacked the list, deletes the user's entries with no undo. So there is one way to change a
// list, `editServerList`, and it never takes a list from the caller, only the change.

/**
 * One list of an AdGuard server's settings, changed by sending the whole list back.
 *
 * @param path where the list sits in the settings object: the section that holds it (e.g. `user_rules_settings`;
 *   every list lives in one), any objects in between, and last the list's JSON name. Most lists are two deep; the
 *   pause schedule is three (`parental_control_settings` → `screen_time_schedule` → `daily_schedule`, Slice 8.7).
 * @param reader reads the list from one settings read; `null` when the app doesn't know it whole.
 * @param encode writes one entry as AdGuard expects it.
 */
class AdGuardListSetting<E>(
    val id: AdGuardSettingId,
    val path: List<String>,
    private val reader: (AdGuardServerSettingsSnapshot) -> List<E>?,
    private val encode: (E) -> JsonElement,
) {
    init {
        require(path.size >= 2) { "A settings list sits inside a section: $path" }
    }

    /** The section that holds the list, e.g. `user_rules_settings`. */
    val section: String get() = path.first()

    /** The list's own JSON name, e.g. `rules`. */
    val field: String get() = path.last()

    fun read(settings: AdGuardServerSettingsSnapshot): List<E>? = reader(settings)

    /**
     * The write body: `{"<section>":{…{"<field>":[…]}}}` along [path], with the **complete** list and nothing else.
     * The settings `PUT` is partial inside a section too (docs/API.md §3.5; for the schedule: a write of only
     * `parental_control_settings.enabled` kept it, live 2026-12-19), so the other values and lists stay as they are.
     * Only [editServerList] (and tests) may call this: a body built from any other list can delete entries.
     */
    internal fun body(list: List<E>): JsonObject {
        var node: JsonElement = JsonArray().apply { list.forEach { add(encode(it)) } }
        path.asReversed().forEach { name -> node = JsonObject().apply { add(name, node) } }
        return node as JsonObject
    }

    override fun toString(): String = "AdGuardListSetting(${id.value})"
}

/** What [editServerList] did. Only [Written] sent anything. */
sealed interface AdGuardListEdit<out E> {

    /** The fresh read failed, so nothing was sent. */
    data class ReadFailed(val result: ApiResult<Nothing>) : AdGuardListEdit<Nothing>

    /** The fresh read lacked the list, or held an entry the app can't send back whole, so nothing was sent. */
    data object ListUnknown : AdGuardListEdit<Nothing>

    /**
     * The edit found its target missing in the fresh [list] (e.g. a rule to change was deleted on the website
     * meanwhile) and refused, so nothing was sent. The page shows [list].
     */
    data class Refused<E>(val list: List<E>) : AdGuardListEdit<E>

    /** The edit left the fresh [list] as it was, so nothing was sent. */
    data class Unchanged<E>(val list: List<E>) : AdGuardListEdit<E>

    /**
     * The edited list was sent and the settings read again. Show [reread] when it worked (it wins over [write]'s
     * status); [applied] says whether the change is in it, or, when the re-read failed or lacks the list, whether the
     * write was accepted.
     */
    data class Written(
        val write: ApiResult<Unit>,
        val reread: ApiResult<AdGuardServerSettingsSnapshot>,
        val applied: Boolean,
    ) : AdGuardListEdit<Nothing>
}

/**
 * Changes [list] on server [serverId]: under the server's write lock, **read fresh → refuse a list the read
 * doesn't hold whole → apply [edit] once to that fresh list → send the complete list → read again**. Nothing is sent
 * when the read fails, the list is unknown, or the edit refuses or changes nothing.
 *
 * [edit] gets the list exactly as AdGuard stores it now and returns the list to store, or `null` to refuse when what
 * it should change isn't there any more. It must be pure, build its result from the list it gets (never from a copy
 * the page holds, which would delete what was added elsewhere since) and find entries by value, never by position
 * (rules may repeat, and the list may have changed since the page showed it). It is deliberately not `suspend`, so it
 * can't re-enter the lock; keep it so. Checking what the user typed (a rule's syntax, an address) is the page's job,
 * before it calls this.
 *
 * [writes] must be the shared `ApiClient.adGuardServerWrites`, so writes from every screen wait for each other. [read] may bring more than
 * the server's settings, for a page that shows more.
 */
suspend fun <E> AdGuardApi.editServerList(
    writes: AdGuardServerWrites,
    account: AccountId,
    serverId: String,
    list: AdGuardListSetting<E>,
    edit: (List<E>) -> List<E>?,
    read: suspend () -> ApiResult<AdGuardServerSettingsSnapshot> = { serverSettings(serverId) },
): AdGuardListEdit<E> = editList(
    writes = writes,
    account = account,
    serverId = serverId,
    list = list,
    edit = edit,
    read = read,
    write = { body -> adGuardApiCall { updateDnsServerSettings(serverId, body).toAdGuardEmptyResult() } },
)

/** [editServerList]'s steps, with the two calls passed in so tests can hold a write open without a real clock. */
internal suspend fun <E> editList(
    writes: AdGuardServerWrites,
    account: AccountId,
    serverId: String,
    list: AdGuardListSetting<E>,
    edit: (List<E>) -> List<E>?,
    read: suspend () -> ApiResult<AdGuardServerSettingsSnapshot>,
    write: suspend (JsonObject) -> ApiResult<Unit>,
): AdGuardListEdit<E> = writes.run(account, serverId) {
    val fresh = when (val result = read()) {
        is ApiResult.Success -> result.value
        is ApiResult.ServerFailure -> return@run AdGuardListEdit.ReadFailed(result)
        is ApiResult.NetworkFailure -> return@run AdGuardListEdit.ReadFailed(result)
        is ApiResult.SerializationFailure -> return@run AdGuardListEdit.ReadFailed(result)
    }
    val before = list.read(fresh) ?: return@run AdGuardListEdit.ListUnknown
    val after = edit(before.toList()) ?: return@run AdGuardListEdit.Refused(before)
    if (after == before) return@run AdGuardListEdit.Unchanged(before)

    val written = write(list.body(after))
    val reread = read()
    val stored = (reread as? ApiResult.Success)?.value?.let(list::read)
    AdGuardListEdit.Written(
        write = written,
        reread = reread,
        applied = if (stored == null) written is ApiResult.Success else changeIsIn(stored, before, after),
    )
}

/**
 * Whether [stored] (the re-read) holds the change from [before] to [after]: every entry the edit added and none it
 * removed. Compared as sets, so a catalog that grew between the reads (blocked services list all of AdGuard's
 * services) isn't a failure. An edit that only reorders or changes duplicates has no such entries, so there the
 * re-read must equal what was sent.
 */
private fun <E> changeIsIn(stored: List<E>, before: List<E>, after: List<E>): Boolean {
    val added = after.toSet() - before.toSet()
    val removed = before.toSet() - after.toSet()
    if (added.isEmpty() && removed.isEmpty()) return stored == after
    val now = stored.toSet()
    return now.containsAll(added) && removed.none { it in now }
}
