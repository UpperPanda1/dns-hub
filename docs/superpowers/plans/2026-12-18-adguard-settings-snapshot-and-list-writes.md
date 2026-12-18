# AdGuard Slice 8.1b: settings snapshot and safe list writes

> Plan for AdGuard plan §0.10 Slice 8.1b (findings H2, H3; owner's yes 2026-12-18). Each task: tests first, then the
> code, then the gate (CLAUDE.md §6), one commit with its CHANGES entry. No strings, no screen change, so nothing to
> see on a phone.
>
> **Status: done 2026-12-18** (Tasks 1–3; CHANGES.md entries of that date).

**Goal.** Two things every later settings page needs, built once before any of them:
1. The server's settings read keeps **every** value, not only the on/off ones (H2). Today `serverSettings` maps the
   answer to `Map<AdGuardSettingId, Boolean?>`, so TTL, the blocking answer, rule counts and every list are dropped
   at the data layer.
2. **One** way to change a list (rules, blocklists, blocked services, access lists) that can't wipe what the user has
   (H3): AdGuard replaces a list with what is sent, so a list sent from an old copy, or from a read that lacked the
   list, deletes entries on the user's real account with no undo.

**Facts this rests on.**
- Spec v1.17.4 [live 2026-12-18, `swagger/openapi.json`]: list entries are `FilterListItem {filter_id, enabled}` and
  `BlockedWebService {id, enabled}`, both required, no other fields, so an entry the app reads can be sent back
  whole. Rules are strings, at most 1024 characters each (`UserRulesSettingsUpdate`). Access lists are strings.
- Live on a throwaway server the session created and deleted (D18) [live 2026-12-18]:
  - **rules** come back in the order sent and **verbatim**: no trimming, duplicates and `""` kept; `rules_count`
    skips `""` and `!` comment lines. So any clean-up is the app's job (the 8.5 page), not AdGuard's.
  - `rules: []` clears every rule.
  - **filter_list** is replaced by what is sent: an entry left out is gone; an entry sent with `enabled:false` stays,
    switched off. An unknown `filter_id` → 400 `FIELD_WRONG_VALUE` on `filter_lists_settings.filter_list[1].filter_id`
    and **nothing** is applied (the write is all or nothing).
  - **blocked_services**: the read always lists the whole catalog (141 services, each with `enabled`); a write with
    one entry leaves only that one on and switches every other one off (replace).
  - **access_settings**: writing `blocked_clients` and then `blocked_domain_rules` in two writes kept both, and kept
    `enabled` and `block_known_scanners` (partial also inside this object, as docs/API.md §3.5 recorded for
    `safebrowsing_settings` on 2026-11-28).
- Gson leaves a missing field `null` and can put `null` *inside* a list (CLAUDE.md §9); the DTO types don't stop it.
- Unchanged from 8.1: the write answers 200 with no body; its status alone is not trusted; the re-read wins.

**Out of scope.** Any page or string (8.5 is the first user of Task 2); validating rule or client text (each page
does its own); the parental schedule (8.7 reads it from the DTO when it is built); writing the blocking answer (8.2);
the server group's summaries (8.3).

## Design

`data/adguard/settings/`:

| Piece | What it is |
|---|---|
| `AdGuardServerSettingsSnapshot` (new file, Task 1) | a plain data class: the 13 values of one settings read, nested like the API (`safebrowsing`, `filterLists`, `userRules`, `parental`, `access`, `blockingMode`, and the top-level scalars), with **`null` = unknown** everywhere. Named "snapshot" because it is one read at one moment; the existing `AdGuardServerSettings.kt` keeps the registry, so no file moves |
| `AdGuardListEntry(id, enabled)` | one entry of `filter_list` (`filter_id`) or `blocked_services` (`id`) |
| `AdGuardDnsServerSettingsDto.toSnapshot()` | the only place the DTO is read. A list with a `null` element, or an entry without its id or `enabled`, becomes **`null` (unknown)**, never a shorter list, so nothing downstream can send a list that silently lost an entry |
| `AdGuardBooleanSetting` reader | reads the snapshot instead of the DTO; rows and ids unchanged |
| `AdGuardApi.serverSettings(serverId)` | returns `ApiResult<AdGuardServerSettingsSnapshot>`; the Security ViewModel's factory maps it with `AdGuardSettingRegistry.read(snapshot)`, so the ViewModel, its interface and its 18 tests don't change |
| `AdGuardListSetting<E>(id, section, field, reader, encode)` (Task 2) | one list row: where the list lives and how one entry is written. `body(list)` = `{"<section>":{"<field>":[…complete list…]}}` and nothing else |
| `AdGuardSettingRegistry.lists` | `userRules`, `filterLists`, `blockedServices`, `allowedClients`, `blockedClients`, `blockedDomainRules`; ids unique across booleans and lists |
| `AdGuardApi.editServerList(writes, account, serverId, list, edit)` | the one list write, below |
| `AdGuardListEdit<E>` | sealed outcome: `ReadFailed(result)` · `ListUnknown` · `Refused(list)` · `Unchanged(list)` · `Written(write, reread, applied)` |

**`editServerList`, step by step**, all inside `writes.run(account, serverId)` so no other write to that server,
from any screen, lands between the read and the write:
1. **Read fresh** (`serverSettings`). A failure → `ReadFailed`, nothing sent.
2. Take the list from that read. `null` (missing, or an entry that couldn't be read) → `ListUnknown`, nothing sent.
3. Apply `edit` (a pure function of the fresh list) once. `null` (the edit can't apply to this list, e.g. the rule
   it would change is gone) → `Refused(fresh)`, nothing sent. Same list → `Unchanged`, nothing sent.
4. **Send the complete edited list** with `list.body(...)`.
5. **Re-read**, whatever the write answered.
6. `applied`: when the re-read worked and holds the list, true when it contains every entry the edit added and none
   it removed (set comparison, so a catalog that grew between the reads, or AdGuard's own order, doesn't count as a
   failure); an edit that only reorders or changes duplicates has no such entries, so there the re-read must equal
   what was sent. When the re-read failed or lacks the list, the write's status decides. The caller shows the
   re-read.

The caller never passes a list it holds, only the edit, so "edit the page's old copy" can't be written. `edit` must
not call `editServerList` or `writes.run` for the same server (the lock is not reentrant). The steps live in an
internal `editList` that takes the read and the write as functions, so a test can hold a write open without a real
clock; `editServerList` passes `serverSettings` and the settings PUT (`updateDnsServerSettings`).

## Tasks

### Task 1: the snapshot (refactor only; Security unchanged)

Tests first, in `AdGuardServerSettingsSnapshotTest`:
1. The settings fixture (`official/dns_server_settings.json`) maps to the expected snapshot, every field.
2. An empty object maps to a snapshot of `null`s (every value unknown).
3. Lists read: `rules`, the three access lists, `filter_list` by `filter_id`, `blocked_services` by `id`, order kept.
4. A list with a `null` element → that list `null`; its siblings in the same section still read.
5. An entry without its id, or without `enabled` → that list `null`.
6. Each list row reads its own key (`filter_list` ignores `id`, `blocked_services` ignores `filter_id`).

Then: the snapshot, `toSnapshot()`, registry readers on the snapshot, `serverSettings` returns the snapshot, the
ViewModel factory maps it. Existing tests change only where a type changes (`AdGuardServerSettingsTest` maps the
fixture first; `AdGuardServerSettingsCallsTest` reads values through the registry), none in what they expect.

Mutation (recorded in CHANGES): read a list with `filterNotNull` (drops the bad entry instead of making the list
unknown) → tests 4–5 must fail.

### Task 2: the list-edit path (data only)

Tests first, in `AdGuardServerListEditTest` (18; 1–12 and 16–18 against MockWebServer):
1. Rules: read `[a,b,c]`, edit "add d" → exactly GET, PUT, GET; the PUT body is exactly
   `{"user_rules_settings":{"rules":["a","b","c","d"]}}`; the edit received the server's list (`[a,b,c]`), not one
   the caller held (it can't pass one); `Written(applied = true)`.
2. A read without the list (section missing, or `rules` missing) → `ListUnknown`, one request, edit never called.
3. A read with a bad entry (`"rules":["a",null]`, a `filter_list` entry without `filter_id`) → `ListUnknown`, no PUT.
4. An edit that changes nothing → `Unchanged`, no PUT.
5. Read failures (401, 404, bad JSON, dropped connection) → `ReadFailed` carrying that result, no PUT.
6. Entry lists: `filter_list` body uses `filter_id`, `blocked_services` uses `id`; entries the edit didn't touch go
   back exactly as read, `enabled:false` ones and custom list ids included.
7. Access lists: the body carries only `access_settings.<that list>`, no sibling list, no `enabled`.
8. The write fails (400) and the re-read shows the old list → `applied = false`, re-read kept.
9. The write fails (500) but the re-read shows the change → `applied = true` (the re-read wins).
10. The re-read fails → `applied` follows the write's status; the failed re-read is kept. Also when the re-read
    lacks the list: write 200 → applied (test 7), write 400 → not applied (16).
11. `blocked_services`: the re-read's catalog has one more service than the read → still `applied = true`.
12. An edit that only reorders, or drops one of two equal rules, counts as applied only when the re-read equals
    what was sent (a set comparison can't see either change).
13. Two edits on the same server at once (rules "add x", "add y"), against `editList` with fake calls and
    `runTest`, the first edit's write and then its re-read each held open by a `CompletableDeferred`: the second
    edit doesn't read until the first's re-read is done; the stored list ends `[x, y]`.
14. Registry: every list row's body has only its section and field and, parsed as the DTO and mapped, reads back
    the same list; the six rows are exactly `lists`.
15. Ids unique across on/off settings and lists.
16. The write fails (400) and the re-read lacks the list → `applied = false`.
17. The write's answer is lost (dropped connection) but the re-read shows the change → `applied = true`.
18. An edit that returns `null` → `Refused` with the fresh list, no PUT.

Mutations (recorded in CHANGES): a missing list read as empty (sends `[]`) → tests 2–3; send only the added entries →
tests 1, 6, 7, 13; fresh read, or the first edit's re-read, outside the lock → test 13; `applied` from the write's
status alone → tests 9, 12, 17; a refusing edit taken as "no change" → test 18; `applied` always true when the re-read
lacks the list → tests 10, 16.

### Task 3: docs

PROJECT.md (§5.4 and file list), `docs/API.md` §3.5 (the live list facts above), CLAUDE.md §15 and the §9 list-write
rule pointing at `editServerList`, AdGuard plan §0.10 (8.1b done), handoff §1 and §3, this plan's status line.

## Phone checks

None: no screen, string or behaviour a user can see changes. The Security page must behave exactly as in 8.1; its
section K checks in `docs/phone-test.md` cover that.
