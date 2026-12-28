# AdGuard Slice 8b.2: custom blocklists, a list's details, Report blocking issue — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans (CLAUDE.md §3: no subagents unless the owner asks). Steps use checkbox (`- [ ]`) syntax.
>
> **Status: proposed 2026-12-27, waits for the owner** (CB1–CB3). After 8b.3 (`2026-12-27-adguard-check-domain.md`, done 2026-12-28); Task 1 also lets *Check a domain* lead to the Blocklists page for an own list (`AdGuardCheckWay.CustomBlocklists` goes away). Each task: tests first, single test classes while working, one commit with its CHANGES entry. The gate (CLAUDE.md §6) runs once, after the last task.

**Goal:** Settings → Blocklists shows, adds, edits, updates and removes the account's own lists as the website does; a list that does nothing is never counted as protection; and a list the app can't look into can't lock the app out unasked.

**Architecture:** The official catalog (`GET /oapi/v2/filter_lists`) already brings custom lists with their state, so showing and switching them works with both kinds of sign-in, through the page and the list edit that exist. Only adding, editing, removing and "Update all" are private calls. What a server refuses stays one type, `AdGuardServerGate`.

**Tech Stack:** unchanged. No new library, no new host: AdGuard fetches the lists, the app never does. Six private operations, all in the snapshot of 128.

**Spec:** AdGuard plan §0.17 row C2 and the nineteenth review; screens design §7.7; inventory §3.9; facts `docs/API.md` §3.5 "Custom blocklists, measured".

## What was measured [live 2026-12-27: a server and a device made for it, DoH answers, small lists of our own; website used signed in, every write aborted; all deleted, account compared equal, token refused (401)]

| # | Fact | Consequence |
|---|---|---|
| F1 | A custom list belongs to the **account**: `POST filters/custom {name, description?, source: {source_url, username?, password?}}` → 200 without a body; no server uses it until it is switched on there | Adding and switching on are two steps, as on the website |
| F2 | `GET filters/custom` → `{custom_filters: [{filter_id "custom_5113", name, description, status, sync_status, rules_count, time_updated, source}], limits}`. A new one is `NOT_READY` for 1–3 s, then `AVAILABLE` or `OVER_LIMIT` | A short wait after adding, at most five reads |
| F3 | The official `GET /oapi/v2/filter_lists` has the same lists, with `custom {availability_status, sync_status, source}` | An API key can see and switch them. Task 1 |
| F4 | **Their rules count in the user-rule limit:** 100 (Starter), 1,000 (Personal), 5,000 and more (Team), over all servers. Of AdGuard's own 66 lists 5 have at most 100 rules and 28 at most 1,000; the middle one has 1,637 | On a free plan a downloaded list hardly ever fits. Said **before** adding, with what is left |
| F5 | **A list over the limit can be switched on, is stored as `enabled: true`, and blocks nothing.** A server with only that list lets every advert through | A false "protected", the **third** time (CC2, EE1). Task 1 |
| F6 | **A list with `\|\|adguard-dns.io^` cuts the app off** after about 25 s | Task 2 |
| F7 | An own exception `@@\|\|adguard-dns.io^` keeps the way open, also against `$important` in the list | The app can offer it |
| F8 | `POST filters/custom/preview` answers `{legible, content, illegitimacy_reason}`; `content` is only the **first 512 characters** | The app can't know what a longer list holds |
| F9 | A new list isn't in force everywhere at once: 2 minutes after it was added half of AdGuard's servers used it, after 3 minutes 22 of 24 answers | The page says "a few minutes" |
| F10 | AdGuard masks the login in what it sends back: `https://***@…`, in both APIs | No secret comes in. What the user types goes to AdGuard once and is dropped |
| F11 | Refused: the same URL twice (`ALREADY_EXISTS`), unreachable (`CUSTOM_FILTER_SOURCE_UNREACHABLE`), wrong login or a private address (`…_FORBIDDEN`), a `?` or `#` in the URL (`FIELD_WRONG_VALUE`), name blank or over 128. Not a text file: preview says `INVALID_CONTENT_TYPE`, though adding isn't refused by it | Each has its sentence |
| F12 | Deleting takes the list out of **every** server at once; switching a deleted one on answers 200 and does nothing | The question says how many servers use it. The re-read decides, as always |
| F13 | "Update all" (`POST …/sync`): once an hour, then 429 `TOO_MANY_REQUESTS` | AdGuard's sentence |
| F14 | [src] Settings counts custom lists ("Enabled: 2 of 2"), the Blocklists page leaves them out ("Blocklists: 1") | Task 1 |

## Decisions (owner)

| # | Question | Recommended |
|---|---|---|
| **CB1** | A custom list goes on: the app can't see what is in it. Ask? | **Yes, once, with a way out for good:** "DNS Hub can’t see what is in this list. If it holds AdGuard’s own address, the app can’t switch it off again." → **Add an exception and switch on** (writes `@@\|\|adguard-dns.io^`) · **Switch on without** · Cancel. With the exception there is never a question again. Without it the app asks only when a custom list goes on, not at every switch of protection: a "maybe" each time teaches people to tap it away (as PC2) |
| **CB2** | The exception goes away (User rules, Logs, *Undo*, import, editor, User rules switched off) while "Software" is blocked or a custom list is on? | **Ask.** Closes what 8b.1 left open. For "Software" the app knows, for a list it says "may" |
| **CB3** | With an API key? | **Show and switch them** (F3), more than for categories; *Add*, *Edit*, *Remove*, *Update all* open the website |

My own calls, said here so they can be corrected: one page, custom lists below AdGuard's, as on the website; a new list is off until it is switched on (F1); AdGuard's plan table isn't rebuilt, the page says "5 of 100 rules" and links to the website for upgrading.

**Everything the website has here, and where it is:** list, tick, source link, edit, remove, "Update all", rule limit, add with preview and login → this slice; homepage and source of AdGuard's lists (left open in 8.6) → this slice; "Report blocking issue" in the log's menu (Q7) → this slice; plan table, "Upgrade" → website.

## Global Constraints

- CLAUDE.md §8–§11. Private calls only when `Account.hasAdGuardWebApi`; every DTO field nullable.
- User name and password of a list: `remember` only, never saved state, a log or an error text; gone after *Add* and when the dialog closes. Request DTOs hide them in `toString()`. A URL with a login inside is refused before it is sent.
- The app never opens a list's URL itself; "Source" opens the browser.
- A list whose state isn't known counts as filtering **nothing certain**: it neither proves "protected" nor "nothing filtered".
- Wording: AdGuard's `blocklist_custom_*` with the key in a comment (D15).

## How the siblings do it (UI)

| Position | Taken from |
|---|---|
| Rows with switch, page switch, notices | `AdGuardBlocklistsScreen` |
| Row menu Edit / Remove | the rule rows of `AdGuardUserRulesScreen` |
| "Add custom blocklist" | the "Add new rule" button of User rules; `FormDialog`, second step in the same dialog |
| Counter "Rules: 5 of 100" | the counter card of User rules (`AdGuardRulesCounter`) |
| Question | `AdGuardLockoutDialog`, with a third button |
| Details of a list | the bottom sheet of the Stats rows (`AdGuardStatsRowSheet`, `BottomSheetDetailRow`) |

## Review Focus

1. **A list over the limit, unreachable or still being checked, switched on** → its row says why it does nothing; Home doesn't count on it. Task 1.
2. **The exception can't be written (rule limit reached, User rules off)** → the list isn't switched on, and the message says why. Task 2.
3. **Dialog closed, account switched or app in the background between preview and *Add*** → nothing is added, the password is gone. Task 3.
4. **A list removed on the website while it is being switched on here** → "changed elsewhere", never shown as on. Task 1.
5. **An address with `?` in it, with spaces, or with a login** → a sentence at the field, no request. Task 3.

---

### Task 1: Custom lists on the page, and no protection by a list that does nothing

**Files:**
- Modify: `data/adguard/settings/AdGuardBlocklists.kt` (`AdGuardBlocklist.customState`), `AdGuardStatsDtos.kt` (statuses, if missing), `viewmodel/adguard/AdGuardBlocklistsFlow.kt`, `AdGuardBlocklistsViewModel.kt`, `AdGuardBlocklistsScreen.kt`, `AdGuardServerSettingsSnapshot.kt` (`filtersNothing`), `AdGuardAccountReads.kt`, `AdGuardServerGroupViewModel.kt`, `strings.xml`
- Test: `AdGuardBlocklistsTest`, `AdGuardBlocklistsFlowTest`, `AdGuardBlocklistsViewModelTest`, the snapshot, account-read and server-group tests

**Interfaces (produces):**
- `enum class AdGuardCustomListState { Working, Checking, OverLimit, Outdated, Broken, TooLarge, Unknown }` from `availability_status` + `sync_status` (`FAILING` → `Outdated`: the old rules still apply; `DISABLED` → `Broken`), `val filters: Boolean?` (`true` for `Working`, `Outdated`; `null` for `Unknown`)
- `fun customBlocklists(catalog, entries): List<AddedBlocklist>`: **every** custom list of the account, on or off here, in AdGuard's order
- `AdGuardServerSettingsSnapshot.filtersNothing(customStates: Map<String, AdGuardCustomListState> = emptyMap())`

- [ ] **Step 1: Failing tests, states:** each pair of statuses, a status AdGuard adds later → `Unknown`; fixture = the official answer of 2026-12-27.
- [ ] **Step 2: Failing tests, protection:** all pages off but one `OverLimit` list on → `filtersNothing()`; `Working` → not; `Unknown` or no state at all → not (the answer takes a promise away and must be right).
- [ ] **Step 3: Implement.** Home and the group read the catalog (44 KB) **only** when a server's lists that are on are all `custom_…` and its other pages are off.
- [ ] **Step 4: Failing tests, page:** a custom list the server doesn't have yet is added switched on (`AdGuardBlocklistEdits.add`), one it has goes on and off in place; summary = AdGuard's and custom lists that are on, as in Settings; with an API key the same.
- [ ] **Step 5: Implement;** section "Custom" below the built-in lists, a state that isn't `Working` in words under the name. **Mutations:** over the limit counted as filtering; `Unknown` counted as nothing.
- [ ] **Step 6: Commit** "Show custom blocklists and count only those that work".

### Task 2: The question before a list the app can't see into

**Files:** Modify `domain/adguard/AdGuardAccess.kt`, `AdGuardServerSettingsSnapshot.kt` (`gate`), `AdGuardUserRulesViewModel.kt`, `AdGuardLogRuleViewModel.kt`, `AdGuardServerGroupViewModel.kt`, `AdGuardBlocklistsViewModel.kt`, `AdGuardAccessDialog.kt`; test `AdGuardAccessTest` and the four ViewModel tests

**Interfaces:** produces `AdGuardServerGate.customListOn: Boolean = false`; `const val KEEP_ADGUARD_OPEN = "@@||adguard-dns.io^"`; `fun customListMayCutOff(gate: AdGuardServerGate?, apiHost: String): Boolean`; `enum class AdGuardExceptionLoss { Cuts, MayCut }`; `fun exceptionLoss(before: AdGuardServerGate, after: AdGuardServerGate, apiHost: String): AdGuardExceptionLoss?`

- [ ] **Step 1: Failing tests:** exception on and User rules on → no question; exception switched off, or User rules off → question; gate unreadable → question. `exceptionLoss`: the last copy of the rule goes while "Software" works → `Cuts`, while only a custom list is on → `MayCut`; one of two copies → `null`; a wider exception (`@@||io^`) stays → `null`.
- [ ] **Step 2: Implement; Step 3: Failing tests, callers:** "Add an exception" writes the rule through `editServerList`, reads it back, then switches the list on; rule refused → list stays off with the limit's message; User rules off → that button isn't offered and the text says why; every way in CB2 asks, *Undo* included.
- [ ] **Step 4: Implement; mutations:** list switched on although the rule failed; *Undo* past the question; switched-off exception counted.
- [ ] **Step 5: Commit** "Ask before a custom blocklist can cut the app off".

### Task 3: Add a list

**Files:** Create `data/adguard/web/AdGuardWebCustomListDtos.kt`, `data/adguard/settings/AdGuardCustomLists.kt`, `domain/adguard/AdGuardListAddress.kt`, `viewmodel/adguard/AdGuardCustomListForm.kt`, `ui/screens/adguard/AdGuardCustomListDialog.kt`; modify `AdGuardWebApi.kt`, `AdGuardBlocklistsViewModel.kt`, `AdGuardBlocklistsScreen.kt`, `strings.xml`; tests beside each, `AdGuardWebApiPathsTest`

**Interfaces (produces):**
- `sealed interface AdGuardListAddress { data class Good(val url: String); data class Bad(val why: Why) }`, `Why { Empty, NotWeb, HasLogin, HasQuery, AlreadyAdded }`; `fun listAddress(typed: String, existing: List<String>): AdGuardListAddress`
- `class AdGuardListSource(val url: String, val user: String?, val password: String?)` (`toString()` shows nothing)
- `suspend fun AdGuardWebApi.previewList(source): ApiResult<AdGuardListPreview>`, `AdGuardListPreview(start: String, complete: Boolean, problem: AdGuardListProblem?)` with `complete = content.length < 512`; `suspend fun AdGuardWebApi.addList(name, description, source): ApiResult<Unit>`

- [ ] **Step 1: Failing tests:** address rules of F11; exact bodies, user name and password left out when blank; every refusal of F11 to its own error; `toString()` of source, request and form without URL login and password.
- [ ] **Step 2: Implement; Step 3: Failing tests, form:** *Next* previews, *Add* only after a readable preview; back keeps the fields; closing, another account or a finished *Add* clears the password; an answer for a closed form is dropped; after *Add* the page reads until the list isn't `Checking`, at most five times, 1.5 s apart, and stops when it is left.
- [ ] **Step 4: Dialog:** name (128), URL, description (512), "Use HTTP Basic Authentication" opens two fields; above *Next*: "Rules: 5 of 100 …", so nobody adds a list that can't fit without having read it; the preview in monospace with AdGuard's sentence, and "This is only the beginning of the list" when it isn't complete. Previews of each step, 200 % font.
- [ ] **Step 5: Mutations:** password kept after *Add*; login in the URL let through. **Step 6: Commit** "Add custom blocklists".

### Task 4: Edit, remove, update

**Files:** `AdGuardWebApi.kt`, `AdGuardCustomLists.kt`, `AdGuardBlocklistsViewModel.kt`, `AdGuardBlocklistsScreen.kt`, tests

- [ ] **Step 1: Measure first (not done yet):** does `POST filters/custom/{id} {name}` alone keep the description? For a list with a login the website sends only the name.
- [ ] **Step 2: Failing tests, then implement** `editList(id, name, description)`, `removeList(id)`, `updateLists()`: exact method, path and body; 404 → "changed elsewhere" and a new read; 429 → `blocklist_custom_update_rate_limit`. Removing asks with the name and, when more than this server uses it, their number (`v2/dns_servers`; unknown → "all servers").
- [ ] **Step 3: Mutation:** 429 shown as done. **Step 4: Commit** "Edit, remove and update custom blocklists".

### Task 5: A list's details, and Report blocking issue

**Files:** `AdGuardBlocklistsScreen.kt` (sheet), `AdGuardBlocklists.kt` (`homepage`, `source`), `domain/adguard/AdGuardReport.kt`, `AdGuardLogDetailsSheet.kt`; tests

**Interfaces:** produces `fun blockingReportUrl(base: String, entry: AdGuardLogEntry, listName: String?, lists: List<String>, customUrls: List<String>): String?`

- [ ] **Step 1: Read the form's address** from the signed-in page (`window.SITEREPORT_URL`; not in the bundle) and write it into `docs/API.md` §3.9. It is opened in the browser, the app sends nothing to it.
- [ ] **Step 2: Failing tests:** only for a **blocked** request, by a list of AdGuard's (not a custom one) or by typosquatting; parameters as the website: `scheme_version=4`, `product_type=dns`, `dns_setup=router`, `dns_server=private`, `problem_type=incorrectBlocking`, `dns_report_source`, `dns_report_domain`, `dns_report_filter_name`, `dns_report_rule` or `dns_report_matched_domain`. The addresses of the user's **own lists are left out** (`custom_filters`): the website puts them in without a word, and they can hold a secret path.
- [ ] **Step 3: Implement;** sheet with description, homepage, source, rules, updated; `OpenInNew` where the browser opens. **Step 4: Commit** "Show a blocklist's details and report wrong blocking".

### Task 6: Check it live, look at it, write it down

- [ ] **Screens on the computer**, **live** through the app's own code (password and API key; add, switch on, exception, over the limit, remove; F6 and F7 again **with the app's question**), **docs** (`PROJECT.md`, `docs/API.md` §3.9, inventory §7, design §7.7, `docs/phone-test.md`, AdGuard plan row C2) and the **gate** from a clean build, as in every slice (CLAUDE.md §4, §6, §12). Allow a new list 5 minutes before judging a DNS answer.

## Known, left as it is

- A custom list switched on **on the website** without the exception: protection going on, or this phone moving to that server, doesn't ask (CB1). Way back: Private DNS off, list off, on again.
- AdGuard updates lists by itself: a harmless list can hold AdGuard's address tomorrow. The exception covers that too, one more reason to offer it.

## Not verified

A real password-protected list (only that the login is used for the preview); the states `FAILING`, `TOO_LARGE`, `DISABLED` (from the spec and AdGuard's sentences); anything on a phone.

## Self-review

F1, F2, F8, F10, F11 → Task 3; F3, F5, F9, F14 → Task 1; F4 → Task 3 step 4; F6, F7 → Task 2; F12, F13 → Task 4. Review Focus 1, 4 → Task 1; 2 → Task 2 step 3; 3, 5 → Task 3.
