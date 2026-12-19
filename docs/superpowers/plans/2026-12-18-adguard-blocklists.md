# AdGuard Slice 8.6: Blocklists — implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans (inline, no subagents: CLAUDE.md §3).
> Steps use checkbox (`- [ ]`) syntax. Each task: tests first, then the code, then (owner, 2026-12-18) the gate once
> after the implementation; one commit per task with its CHANGES entry when the owner asks.
>
> **Status: written 2026-12-18; the owner named 8.6 as next ("if 8.6 is sound … proceed"), AdGuard plan §0.12.**
>
> **Status: done 2026-12-19** (Tasks 1–6; CHANGES.md entries of that date). Gate green at the tip: 680 tests per
> flavor, lint no new issues [run 2026-12-19]. Mutation checks: four, each caught (CHANGES). Changes from the plan:
> none in behaviour; the Security screen's spinner/error items and hint card were shared as `adGuardLoadStateItems`
> and `AdGuardNoticeCard` (Task 1), and the router's "leave AdGuard pages when the account changes" guard lists the two
> new pages. **Merged 2026-12-19** with Slice 8.5, built in parallel (AdGuard plan §0.12 merge note). Left for later: the list details sheet (homepage, source), custom lists (8b). Pages not seen on a phone.

**Goal:** Settings → Blocklists for the AdGuard server being configured: the master switch, the added lists with an
on/off switch each, and "Manage blocklists" (the catalog by category, add/remove, search), on the 8.1b write path.

**Architecture:** One read of the server's settings (8.1b snapshot) plus one read of the catalog
(`GET /oapi/v2/filter_lists`), joined by pure functions. The master switch is a registry row written like Security;
every list change goes through `editServerList` with a pure edit by `filter_id`. One ViewModel serves both pages.

**Tech stack:** Kotlin, Compose (Material 3 Expressive components from `ui/components/`), Retrofit + Gson, JUnit 4,
MockWebServer, coroutines-test. No new library, no new network host (`api.adguard-dns.io` only; the website link
opens in the browser).

**Spec:** screens design `docs/superpowers/specs/2026-12-01-adguard-screens-design.md` §7.7 (corrected 2026-12-18),
AdGuard plan §0.12 J1–J7, `docs/API.md` §3.5.

## Global constraints

- Labels: `R.string` with the dashboard's wording and its key in a comment (D15; `window.LOCALES.en`, read live
  2026-12-18). `…` not `...`. No `Locales.getString`.
- Every list write: `editServerList` only, edit by id, never a list the page holds (CLAUDE.md §9).
- Opening a page sends only GETs (AG-24). No remote icons (AG-22). Counters are `Long`.
- Lint: `warningsAsErrors`; every new string used; previews light and dark.

## Facts this rests on [live 2026-12-18, website requests and API, throwaway account; all changes undone]

- `filter_lists_settings = {enabled, filter_list: [{filter_id, enabled}]}`. Three states per catalog list: absent,
  present on, present off. The website's checkbox writes `enabled`; its Add appends `{id, enabled:true}` to the
  complete list; its Remove leaves the entry out (also when it was off).
- `GET /oapi/v2/filter_lists`: 66 lists, all `INTERNAL` on this account; `internal.categories[0].category` ∈ `GENERAL`
  (15), `SECURITY` (17), `REGIONAL` (17, `value` = language), `OTHER` (17); `internal.tags` include `problematic` on
  4 lists; `rules_count` and `time_updated` (ISO-8601, `Z`) on every list. Custom lists come as `type: CUSTOM`.
- With the master switch off the website keeps the lists changeable, no banner.
- The page counts only lists that are on: "Rules: 207K", "Blocklists: 1".

## Review focus (inputs no ordinary test would think of)

1. **An added id missing from the catalog** (retired list, or catalog read stale): shown as "Unknown blocklist" with
   its id, switchable, removable from Manage; never dropped from a write. → Task 3 tests.
2. **A custom list in `filter_list`**: never shown among built-in lists, never changed, always sent back. → Task 3.
3. **The list changed elsewhere between showing and tapping** (removed on the website): the edit refuses, the page
   shows the fresh list and says so. → Task 4.
4. **The settings read lacks `filter_list`** (or holds a broken entry): rows are not shown as "nothing added"; no
   write is possible; the page shows an error. → Task 4.
5. **Catalog read fails but settings work** (or the reverse): the page shows the error with retry, never a half page
   that could add a duplicate. → Task 4.

---

### Task 1: Share the settings pages' error mapping (refactor only)

**Files:** Create `viewmodel/adguard/AdGuardSettingsErrors.kt`; modify `viewmodel/adguard/AdGuardSettingsPageViewModel.kt`.

**Produces:** `internal fun ApiResult<*>.settingsWriteError(): AdGuardSettingWriteError` and
`internal fun ApiResult<*>.settingsLoadError(): AdGuardLoadError?` with exactly the bodies of today's private
`writeError()` / `loadError()`.

- [ ] Move the two functions; the ViewModel calls them. No test changes: `AdGuardSettingsPageViewModelTest` covers them.

### Task 2: Catalog read and the master switch row (data)

**Files:** Create `data/adguard/settings/AdGuardBlocklists.kt`; modify `data/adguard/settings/AdGuardServerSettings.kt`
(registry). Tests: `test/.../data/adguard/settings/AdGuardBlocklistsTest.kt` (MockWebServer + pure).

**Produces:**
- `enum class AdGuardBlocklistCategory { General, Security, Regional, Other }`
- `data class AdGuardBlocklist(id: String, name: String, description: String?, rulesCount: Long?,
  updatedAtMillis: Long?, category: AdGuardBlocklistCategory, custom: Boolean, problematic: Boolean)`
- `suspend fun AdGuardApi.blocklistCatalog(): ApiResult<List<AdGuardBlocklist>>` (`items` missing →
  `SerializationFailure`; an item without id or name is left out, J7; unknown category → `Other`; unparsable time →
  `null`)
- `AdGuardSettingRegistry.filterListsEnabled` (`filter_lists_settings.enabled`), `AdGuardSettingRegistry.blocklists`
  (`listOf(filterListsEnabled)`), and `all = security + blocklists`
- `object AdGuardBlocklistEdits { fun setEnabled(id, enabled); fun add(id); fun remove(id) }`, each
  `(List<AdGuardListEntry>) -> List<AdGuardListEntry>?`: `setEnabled` refuses (`null`) when the id is absent and
  changes every entry with that id; `add` appends `AdGuardListEntry(id, true)` or returns the list as it is when the
  id is there; `remove` drops every entry with that id (absent → unchanged).

Tests (first): GET path `/oapi/v2/filter_lists`; full item mapped (fixture copied from the live answer of
2026-12-18, personal data none); `problematic` tag; category mapping incl. unknown; item without `filter_id` left out;
`items` missing → `SerializationFailure`; 500 → `ServerFailure`; `{"filter_lists_settings":{"enabled":false}}` body;
registry round-trip covers the new row (existing test); each edit incl. refusal, idempotent add/remove, untouched
entries kept in order. Mutation: `add` puts the new entry first → order test fails; `setEnabled` on an absent id
appends → refusal test fails.

### Task 3: The page model (pure)

**Files:** Create `viewmodel/adguard/AdGuardBlocklistsFlow.kt`; test `AdGuardBlocklistsFlowTest.kt`.

**Produces:**
- `data class AddedBlocklist(id: String, list: AdGuardBlocklist?, enabled: Boolean)` (`list == null` = unknown id)
- `data class AdGuardBlocklistsSummary(enabledLists: Int, enabledRules: Long)`
- `data class CatalogRow(list: AdGuardBlocklist, added: Boolean)`
- `fun addedBlocklists(catalog: List<AdGuardBlocklist>, entries: List<AdGuardListEntry>): List<AddedBlocklist>` —
  AdGuard's order, custom lists left out, an id once (first entry).
- `fun blocklistsSummary(added: List<AddedBlocklist>): AdGuardBlocklistsSummary` — counts lists that are on; rules of
  those with a known count.
- `fun catalogSections(catalog, entries, query: String): List<Pair<AdGuardBlocklistCategory, List<CatalogRow>>>` —
  built-in only, category order General, Security, Regional, Other, catalog order inside, query trimmed and matched
  case-insensitively against name and description, empty sections left out.
- `fun unknownAdded(catalog, entries): List<AdGuardListEntry>` — added ids not in the catalog (Manage shows them).

### Task 4: `AdGuardBlocklistsViewModel`

**Files:** Create `viewmodel/adguard/AdGuardBlocklistsViewModel.kt`; test `AdGuardBlocklistsViewModelTest.kt` (real
`AccountRepository` with fake storage, as the Security test).

**Produces:**
- `interface AdGuardBlocklistCalls { suspend fun settings(account, serverId): ApiResult<AdGuardServerSettingsSnapshot>;
  suspend fun catalog(account): ApiResult<List<AdGuardBlocklist>>; suspend fun setMaster(account, serverId, value):
  ApiResult<Unit>; suspend fun editList(account, serverId, edit): AdGuardListEdit<AdGuardListEntry> }`
- `sealed interface AdGuardBlocklistWork { Master; Entry(id) }`
- `sealed interface AdGuardBlocklistsNotice { Failed(error: AdGuardSettingWriteError); ChangedElsewhere }`
- `data class AdGuardBlocklistsUiState(account, masterEnabled: Boolean?, entries: List<AdGuardListEntry>,
  catalog: List<AdGuardBlocklist>, loaded, loading, refreshing, error: AdGuardLoadError?, gone, saving:
  AdGuardBlocklistWork?, notice)` with `serverName`, `added`, `summary` derived.
- `fun open()`, `refresh()`, `setMaster(value)`, `setEnabled(id, value)`, `add(id)`, `remove(id)`, `consumeNotice()`.

Behaviour (same rules as Security): settings and catalog read together; `loaded` only when both worked and the
settings read holds the list (else `error = Unknown`); answers for another (account, server) dropped; one write at a
time; optimistic change, then the re-read wins (`Written.reread`); `Written` not applied → back + `Failed`;
`ReadFailed` → back + `Failed`; `ListUnknown` → back + `Failed(Unknown)`; `Refused(list)` → shows `list` +
`ChangedElsewhere`; `Unchanged(list)` → shows `list`; expiry → `SignedOut` as on Security. The master switch runs
`setMaster` + `settings` inside `writes.run`.

Tests (first): open reads both once; catalog failure → error, not loaded; settings without list → error; enable/
disable/add/remove pass the right edit (applied to a fake list) and show the re-read; refused → fresh list + notice;
write failed → value back + notice; a second tap while saving is ignored; master write and re-read; switching
account drops the late answer. Mutation: show the optimistic list instead of the re-read → re-read test fails.

### Task 5: The two pages, wiring, strings

**Files:** Create `ui/screens/adguard/AdGuardBlocklistsScreen.kt` (page + Manage); modify
`viewmodel/SettingsViewModel.kt` (`Page.ADGUARD_BLOCKLISTS`, `Page.ADGUARD_BLOCKLIST_CATALOG`, both in the
AdGuard-pages list), `ui/screens/settings/SettingsTabRouter.kt`, `ui/screens/settings/MainSettingsScreen.kt` (row
before Security, website order), `res/values/strings.xml`.

UI checklist (screens design §5; ui-consistency): `SettingsScreenScaffold` with "Server: <name>"; master =
`ToggleSettingRow` + `Switch`; off hint card as Security's; summary line "Rules: N · Blocklists: N"; "Manage
blocklists" = `NavigationSettingRow` style entry; added lists = `ToggleSettingRow`s (`segmentPosition`), description
"207,344 rules · Updated 2 hours ago" (`relativeTime`, the device pages' helper); empty: "No blocklists enabled";
"Custom blocklists" row opens `https://adguard-dns.io/en/dashboard/settings/blocklist?server_id=<id>` in the browser.
Manage: search field, category label (`settingsLabel`, primary) + the dashboard's category description, rows =
`ResourceSettingRow` + `Checkbox` (as ADNS's NextDNS blocklists), "Nothing found"; `problematic` → `ConfirmationDialog`
("This blocklist may cause issues" / "Add anyway"); unknown added ids in their own section. Both pages share one
ViewModel (`viewModel(key = "adguard-blocklists")`). Previews: page, off, saving, empty, error; Manage with search
results and nothing found; light and dark.

### Task 6: Docs

`CHANGES.md` (one entry per task commit), screens design §7.7 marked built, PROJECT.md (file map, §5.4), CLAUDE.md
§15, `docs/phone-test.md` (Blocklists checks), handoff §1/§3 (owner asked for the doc update, 2026-12-18).
