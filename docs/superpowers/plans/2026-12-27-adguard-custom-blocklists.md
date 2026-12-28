# AdGuard Slice 8b.2: custom blocklists, a list's details, Report blocking issue — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans (CLAUDE.md §3: no subagents unless the owner asks). Steps use checkbox (`- [ ]`) syntax.
>
> **Status: built 2026-12-28** (CB1–CB3: yes to all three; see "Built: what came out differently"). Proposed 2026-12-27, revised 2026-12-28. After 8b.3 (`2026-12-27-adguard-check-domain.md`, done 2026-12-28); Task 1 also lets *Check a domain* lead to the Blocklists page for an own list (`AdGuardCheckWay.CustomBlocklists` goes away). Each task: tests first, single test classes while working, one commit with its CHANGES entry. The gate (CLAUDE.md §6) runs once, after the last task; then the new build runs on the emulator (`docs/emulator.md`).

**Goal:** Settings → Blocklists shows, adds, edits, updates and removes the account's own lists as the website does; a list that does nothing is never counted as protection; and a list the app can't look into can't lock the app out unasked.

**Architecture:** The official catalog (`GET /oapi/v2/filter_lists`) already brings custom lists with their state, so showing and switching them works with both kinds of sign-in, through the page and the list edit that exist. Only adding, editing, removing and "Update all" are private calls. What a server refuses stays one type, `AdGuardServerGate`.

**Tech Stack:** unchanged. No new library, no new host: AdGuard fetches the lists, the app never does. Six private operations, all in the snapshot of 128.

**Spec:** AdGuard plan §0.17 row C2 and the nineteenth review; screens design §7.7; inventory §3.9; facts `docs/API.md` §3.5 "Custom blocklists, measured".

## Built: what came out differently (2026-12-28)

- **CB1 is a checkbox, not a third button:** "Keep AdGuard’s address open", ticked from the start. Every question here has two buttons, and the safe choice is the one already made.
- **"Private DNS is off" became "not switched on"** (Task 0): the app knows only that Android doesn't use the chosen address; it may be off or set to something else.
- **No number of servers in "Remove blocklist?"** (Task 5): "from every server that uses it" is always true and costs no request; the website says nothing about servers.
- **No `AdGuardExceptionLoss`** (R4): `AdGuardAccessRisk` got a fourth value, and the pages' `cutsOff: Boolean` became `risk: AdGuardAccessRisk?`.
- **`lists` and `reread` are official:** `GET filters/custom` isn't needed, the catalog has everything. Five private calls, not six.
- **The details sheet is for every list**, on *Manage blocklists* by an "i" beside the box: there a tap on the row ticks the list.
- **The report leaves out the user's own lists.** The website passes on their names and addresses without a word.
- **The independent review found one real trap:** the exception there but switched off. Adding it was refused every time, and only the unsafe way was left. Each part was tested, their meeting wasn't.

## What the revision changed (2026-12-28, plan checked against the code and AdGuard once more)

| # | The plan said | Now |
|---|---|---|
| R1 | Nothing about it | **Task 0**, a false sentence found by the first run on Android: "This phone uses this device" while Private DNS is off |
| R2 | A list whose state isn't known "doesn't prove protected" (constraint), but the test step made Home say "protected" | `filtersNothing` gets a third answer, `null`; "protected" needs a known `false`, as CLAUDE.md §9 asks |
| R3 | Home reads the catalog "only when" nothing but custom lists is on, for its 44 KB | They are **8 KB** on the wire. Read it whenever a server has a custom list on: one rule, one place (`allServers`), and Settings is right too, at the next read, after another page was switched off |
| R4 | CB2: read the server before an exception goes, to say "cuts" or "may cut" | **No read.** Whoever removes the rule that keeps AdGuard's address open is asked, always. The check stays pure, like the one these pages have; an extra read would have turned some ten calls on two pages into waiting ones. It also works with an API key |
| R5 | CB1: asked "when a custom list goes on" | It goes on in **four** ways: its own switch, the Blocklists page's switch, the same switch in Settings, and *Undo* there. The code in Settings says "the other pages hold nothing that could block AdGuard's address": no longer true |
| R6 | Task 2 was both questions | Two tasks, two commits (2 and 3); 3 doesn't need custom lists and closes a gap that exists today |
| R7 | `…_FORBIDDEN` = wrong login or a private address | **Also a plain typo in the path** (404 at the source). AdGuard's sentence covers all three; never write "wrong password" |
| R8 | Two things "to measure first" | Measured: F15, F16 |

## What was measured [live 2026-12-27: a server and a device made for it, DoH answers, small lists of our own; website used signed in, every write aborted; all deleted, account compared equal, token refused (401)]

| # | Fact | Consequence |
|---|---|---|
| F1 | A custom list belongs to the **account**: `POST filters/custom {name, description?, source: {source_url, username?, password?}}` → 200 without a body; no server uses it until it is switched on there | Adding and switching on are two steps, as on the website |
| F2 | `GET filters/custom` → `{custom_filters: [{filter_id "custom_5113", name, description, status, sync_status, rules_count, time_updated, source}], limits}`. A new one is `NOT_READY` for 1–3 s, then `AVAILABLE` or `OVER_LIMIT` | A short wait after adding, at most five reads |
| F3 | The official `GET /oapi/v2/filter_lists` has the same lists, with `custom {availability_status, sync_status, source}`; 44 KB, 8 KB compressed [2026-12-28] | An API key can see and switch them. Task 1 |
| F4 | **Their rules count in the user-rule limit:** 100 (Starter), 1,000 (Personal), 5,000 and more (Team), over all servers. Of AdGuard's own 66 lists 5 have at most 100 rules and 28 at most 1,000; the middle one has 1,637 | On a free plan a downloaded list hardly ever fits. Said **before** adding, with what is left |
| F5 | **A list over the limit can be switched on, is stored as `enabled: true`, and blocks nothing.** A server with only that list lets every advert through | A false "protected", the **third** time (CC2, EE1). Task 1 |
| F6 | **A list with `\|\|adguard-dns.io^` cuts the app off** after about 25 s | Task 2 |
| F7 | An own exception `@@\|\|adguard-dns.io^` keeps the way open, also against `$important` in the list | The app can offer it |
| F8 | `POST filters/custom/preview` answers `{legible, content, illegitimacy_reason}`; `content` is only the **first 512 characters** | The app can't know what a longer list holds |
| F9 | A new list isn't in force everywhere at once: 2 minutes after it was added half of AdGuard's servers used it, after 3 minutes 22 of 24 answers | The page says "a few minutes" |
| F10 | AdGuard masks the login in what it sends back: `https://***@…`, in both APIs | No secret comes in. What the user types goes to AdGuard once and is dropped |
| F11 | Refused: the same URL twice (`ALREADY_EXISTS`), no such host (`CUSTOM_FILTER_SOURCE_UNREACHABLE`, under `fields`), wrong login, a private address **or a page that doesn't exist** (`…_FORBIDDEN`, at the top level) [2026-12-28], a `?` or `#` in the URL (`FIELD_WRONG_VALUE`), name blank or over 128. Not a text file: preview says `INVALID_CONTENT_TYPE`, though adding isn't refused by it | Each has its sentence |
| F12 | Deleting takes the list out of **every** server at once; switching a deleted one on answers 200 and does nothing | The question says how many servers use it. The re-read decides, as always |
| F13 | "Update all" (`POST …/sync`): once an hour, then 429 `TOO_MANY_REQUESTS` | AdGuard's sentence |
| F15 | Editing is **partial** [2026-12-28]: `{name}` alone keeps the description, also for a list with a login; `{description}` alone keeps the name; `""` empties the description; a blank name 400; an unknown id 404 | Task 5 sends what changed |
| F16 | The report form is `https://reports.adguard.com/new_issue.html?_plc=en` [2026-12-28, signed-in page]: it **has a query already** | Task 6 adds to it with OkHttp's `HttpUrl`, never with `+ "?"` |
| F17 | **First come, first served** [2026-12-28]: with 100 rules, 18 + 34 working, a list of 86 or 92 is `OVER_LIMIT` and the two go on working; when a list goes, those that fit now are `AVAILABLE` at once. The same name twice is allowed | Adding never breaks a working list: no question needed. After *Remove* the page reads the states again |
| F14 | [src] Settings counts custom lists ("Enabled: 2 of 2"), the Blocklists page leaves them out ("Blocklists: 1") | Task 1 |

## Decisions (owner)

| # | Question | Recommended |
|---|---|---|
| **CB1** | A custom list goes on: the app can't see what is in it. Ask? | **Yes, once, with a way out for good:** "DNS Hub can’t see what is in this list. If it holds AdGuard’s own address, the app can’t switch it off again." → **Add an exception and switch on** (writes `@@\|\|adguard-dns.io^`) · **Switch on without** · Cancel. With the exception there is never a question again. Without it the app asks only when a custom list goes on, in each of the four ways (R5), not at every switch of protection: a "maybe" each time teaches people to tap it away (as PC2) |
| **CB2** | The exception goes away (User rules, Logs, *Undo*, import, editor, User rules switched off) while "Software" is blocked or a custom list is on? | **Ask, always when it is the last one that keeps AdGuard's address open** (R4): "This rule keeps AdGuard’s own address open. Without it a blocked category or a custom blocklist can cut the app off." Nobody writes that rule for another reason, so the question comes rarely, and it is always true. Closes what 8b.1 left open |
| **CB3** | With an API key? | **Show and switch them** (F3), more than for categories; *Add*, *Edit*, *Remove*, *Update all* open the website |

My own calls, said here so they can be corrected: one page, custom lists below AdGuard's, as on the website; a new list is off until it is switched on (F1); AdGuard's plan table isn't rebuilt, the page says "5 of 100 rules" and links to the website for upgrading.

**Everything the website has here, and where it is:** list, tick, source link, edit, remove, "Update all", rule limit, add with preview and login → this slice; homepage and source of AdGuard's lists (left open in 8.6) → this slice; "Report blocking issue" in the log's menu (Q7) → this slice; plan table, "Upgrade" → website.

## Global Constraints

- CLAUDE.md §8–§11. Private calls only when `Account.hasAdGuardWebApi`; every DTO field nullable.
- User name and password of a list: `remember` only, never saved state, a log or an error text; gone after *Add* and when the dialog closes. Request DTOs hide them in `toString()`. A URL with a login inside is refused before it is sent.
- The app never opens a list's URL itself; "Source" opens the browser.
- A list whose state isn't known proves neither "protected" nor "nothing filtered" (R2).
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

1. **A list over the limit, unreachable or still being checked, switched on** → its row says why it does nothing; Home doesn't count on it, and says neither "protected" nor "filters nothing" while it can't know. Task 1.
2. **The exception can't be written (rule limit reached, User rules off)** → the list isn't switched on, and the message says why. Task 2.
3. **Dialog closed, account switched or app in the background between preview and *Add*** → nothing is added, the password is gone. Task 4.
4. **A list removed on the website while it is being switched on here** → "changed elsewhere", never shown as on. Task 1.
5. **An address with `?` in it, with spaces, or with a login** → a sentence at the field, no request. Task 4.

---

### Task 0: "This phone uses this device" only while it does

**Why:** found on Android 11 on 2026-12-28, the first time the app ran on Android. With Private DNS off, **Use on this phone** only remembers the device. The passing message says so ("Chosen for this phone. Turn on protection on Home to use it."), Home too, but the page goes on
saying "This phone uses this device." with a tick, though nothing is filtered. Android's setting was empty. The NextDNS row next door (`PhoneProfileUseRow`, "This phone uses this profile.") reads the same kind of saved choice.

**Files:** `domain/adguard/AdGuardPhoneDeviceUse.kt` (its KDoc says "The phone's Private DNS is set to this device"), `AdGuardDeviceScreen.kt` (`PhoneCard`), `PhoneProfileUseRow.kt`, their callers up to where Home's `privateDnsOn` comes from, `strings.xml`; tests beside the rules

**Interfaces:** the value Home already uses is handed on: `privateDnsOn: Boolean?`, `null` in dashboard-only mode, where the app doesn't know. No second reader of Android's setting. The label "This phone" in the devices list and in *Check a domain* stays: it names the chosen device and promises nothing.

- [x] **Step 1: Failing test** of a pure rule `phoneCard(use, closed, privateDnsOn, …)` that names the sentence: this device and Private DNS on → "uses this device"; off → "This phone is set to this device, but Private DNS is off." with a warning sign and the way to Home; unknown → the saved choice without a promise. Today's other sentences unchanged.
- [x] **Step 2: Implement** for AdGuard, then NextDNS; previews. **Mutation:** `privateDnsOn` ignored. **Step 3: Commit** "Fix: say when Private DNS is off for the chosen device".
- [x] `docs/phone-test.md`, short run 5: what comes when Private DNS was off is written there since 2026-12-28; adapt the sentence.

### Task 1: Custom lists on the page, and no protection by a list that does nothing

**Files:**
- Modify: `data/adguard/settings/AdGuardBlocklists.kt` (`AdGuardBlocklist.customState`; the statuses are in `AdGuardStatsDtos.kt` already), `viewmodel/adguard/AdGuardBlocklistsFlow.kt`, `AdGuardBlocklistsViewModel.kt`, `AdGuardBlocklistsScreen.kt`, `AdGuardServerSettingsSnapshot.kt` (`filtersNothing`), `AdGuardAccountReads.kt` (`allServers`), `AdGuardAccountModels.kt`, `AdGuardProtection.kt`, `AdGuardServerGroupViewModel.kt`, `AdGuardDomainCheck.kt`, `strings.xml`
- Test: `AdGuardBlocklistsTest`, `AdGuardBlocklistsFlowTest`, `AdGuardBlocklistsViewModelTest`, the snapshot, account-read, protection and server-group tests

**Interfaces (produces):**
- `enum class AdGuardCustomListState { Working, Checking, OverLimit, Outdated, Broken, TooLarge, Unknown }` from `availability_status` + `sync_status` (`FAILING` → `Outdated`: the old rules still apply; `DISABLED` → `Broken`), `val filters: Boolean?` (`true` for `Working`, `Outdated`; `null` for `Checking`, `Unknown`; else `false`)
- `fun customBlocklists(catalog, entries): List<AddedBlocklist>`: **every** custom list of the account, on or off here, in AdGuard's order
- `fun AdGuardServerSettingsSnapshot.filtersNothing(customLists: Map<String, AdGuardCustomListState> = emptyMap()): Boolean?`; `null` only when everything else is off and the lists that are on are custom ones of which none is known to work and one isn't known
- `AdGuardServer.filtersNothing: Boolean?`, `AdGuardServer.customLists` (what `allServers` read)

- [x] **Step 1: Failing tests, states:** each pair of statuses, a status AdGuard adds later → `Unknown`; fixture = the official answer of 2026-12-27.
- [x] **Step 2: Failing tests, protection:** all pages off but one `OverLimit` list on → `true`; `Working` beside it → `false`; `Checking`, `Unknown` or no answer from the catalog → `null`, and then Home, the device page and Settings neither say "protected" nor "filters nothing"; a built-in list on → `false`, whatever the custom ones do.
- [x] **Step 3: Implement.** `allServers` reads the catalog only when a server has a `custom_…` list on (test: no such list, no request); a failed read leaves the servers as they are, with `null`.
- [x] **Step 4: Failing tests, page:** a custom list the server doesn't have yet is added switched on (`AdGuardBlocklistEdits.add`), one it has goes on and off in place; summary = AdGuard's and custom lists that are on, as in Settings; with an API key the same.
- [x] **Step 5: Implement;** section "Custom" below the built-in lists, a state that isn't `Working` in words under the name (AdGuard's `blocklist_custom_disabled`, `…_processing`, `…_failed_to_update`, `…_broken`, `…_too_large`). **Mutations:** over the limit counted as filtering; `null` shown as "protected"; the catalog read every time.
- [x] **Step 6: Commit** "Show custom blocklists and count only those that work".

### Task 2: The question before a list the app can't see into

**Files:** Modify `domain/adguard/AdGuardAccess.kt`, `AdGuardServerGroupViewModel.kt` (`mayCutOff`, `lookFirst` and its comment), `AdGuardBlocklistsViewModel.kt`, `AdGuardBlocklistsScreen.kt`, `AdGuardAccessDialog.kt`; test `AdGuardAccessTest` and the two ViewModel tests

**Interfaces:** produces `const val KEEP_ADGUARD_OPEN = "@@||adguard-dns.io^"`; `fun keepsOpen(rulesOn: Boolean, rules: List<String>, host: String): Boolean` (made from `isExceptionFor`); `fun customListMayCutOff(gate: AdGuardServerGate?, apiHost: String): Boolean`

- [x] **Step 1: Failing tests:** exception on and User rules on → no question; exception switched off, or User rules off → question; gate unreadable → question; a wider exception (`@@||io^`) → none.
- [x] **Step 2: Implement; Step 3: Failing tests, callers:** the four ways of R5 ask from a fresh read under the write lock (`lookFirst`, as Settings does for User rules), the two page switches only when a custom list is on; "Add an exception" writes the rule through `editServerList`, reads it back, then switches the list on; rule refused → list stays off with the limit's message; User rules off → that button isn't offered and the text says why.
- [x] **Step 4: Implement; mutations:** list switched on although the rule failed; the switch in Settings past the question; switched-off exception counted.
- [x] **Step 5: Commit** "Ask before a custom blocklist can cut the app off".

### Task 3: The question when the exception goes

**Files:** Modify `AdGuardUserRulesViewModel.kt` (`cutsOff`, `undoCutsOff`), `AdGuardLogRuleViewModel.kt` (the same two), `AdGuardServerGroupViewModel.kt` (User rules **off**), `AdGuardAccessDialog.kt`; test `AdGuardAccessTest` and the three ViewModel tests

**Interfaces:** produces `fun exceptionGoes(beforeOn: Boolean, before: List<String>, afterOn: Boolean, after: List<String>, host: String): Boolean` = `keepsOpen` before and not after. The two pages' `cutsOff` answers which of the two questions, not only whether.

- [x] **Step 1: Failing tests:** the last copy goes, is switched off, is replaced by an import or in the editor, or User rules go off → question; one of two copies, a wider one that stays, or one that did nothing because User rules were off → none.
- [x] **Step 2: Implement; Step 3: Failing tests, callers:** Delete, switch, edit, import, editor, *Undo* on User rules; "Remove rule" and *Undo* in Logs; the User rules switch on its page and in Settings.
- [x] **Step 4: Implement; mutations:** *Undo* past the question; every deleted rule asks. **Step 5: Commit** "Ask before the rule goes that keeps AdGuard reachable".

### Task 4: Add a list

**Files:** Create `data/adguard/web/AdGuardWebCustomListDtos.kt`, `data/adguard/settings/AdGuardCustomLists.kt`, `domain/adguard/AdGuardListAddress.kt`, `viewmodel/adguard/AdGuardCustomListForm.kt`, `ui/screens/adguard/AdGuardCustomListDialog.kt`; modify `AdGuardWebApi.kt`, `AdGuardBlocklistsViewModel.kt`, `AdGuardBlocklistsScreen.kt`, `strings.xml`; tests beside each, `AdGuardWebApiPathsTest`

**Interfaces (produces):**
- `sealed interface AdGuardListAddress { data class Good(val url: String); data class Bad(val why: Why) }`, `Why { Empty, NotWeb, HasLogin, HasQuery, AlreadyAdded }`; `fun listAddress(typed: String, existing: List<String>): AdGuardListAddress`
- `class AdGuardListSource(val url: String, val user: String?, val password: String?)` (`toString()` shows nothing)
- `suspend fun AdGuardWebApi.previewList(source): ApiResult<AdGuardListPreview>`, `AdGuardListPreview(start: String, complete: Boolean, problem: AdGuardListProblem?)` with `complete = content.length < 512`; `suspend fun AdGuardWebApi.addList(name, description, source): ApiResult<Unit>`

- [x] **Step 1: Failing tests:** address rules of F11; exact bodies, user name and password left out when blank; every refusal of F11 to its own error, `FORBIDDEN` with AdGuard's sentence (`blocklist_custom_url_access_blocked`: "Can’t access the blocklist. Verify the URL and access credentials"), for it is also what a typo gets; 100 lists reached → the limit's message; `toString()` of source, request and form without URL login and password.
- [x] **Step 2: Implement; Step 3: Failing tests, form:** *Next* previews, *Add* only after a readable preview; back keeps the fields; closing, another account or a finished *Add* clears the password; an answer for a closed form is dropped; after *Add* the page reads until the list isn't `Checking`, at most five times, 1.5 s apart, and stops when it is left.
- [x] **Step 4: Dialog:** name (128), URL, description (512), "Use HTTP Basic Authentication" opens two fields; above *Next*: "Rules: 5 of 100 …", so nobody adds a list that can't fit without having read it; the preview in monospace with AdGuard's sentence, and "This is only the beginning of the list" when it isn't complete. Previews of each step, 200 % font.
- [x] **Step 5: Mutations:** password kept after *Add*; login in the URL let through. **Step 6: Commit** "Add custom blocklists".

### Task 5: Edit, remove, update

**Files:** `AdGuardWebApi.kt`, `AdGuardCustomLists.kt`, `AdGuardBlocklistsViewModel.kt`, `AdGuardBlocklistsScreen.kt`, tests

- [x] **Step 1: Measured 2026-12-28:** F15, F17.
- [x] **Step 2: Failing tests, then implement** `editList(id, name, description)`, `removeList(id)`, `updateLists()`: exact method, path and body; 404 → "changed elsewhere" and a new read; 429 → `blocklist_custom_update_rate_limit`. Removing asks with the name and, when more than this server uses it, their number (`v2/dns_servers`; unknown → "all servers").
- [x] **Step 3: Mutation:** 429 shown as done. **Step 4: Commit** "Edit, remove and update custom blocklists".

### Task 6: A list's details, and Report blocking issue

**Files:** `AdGuardBlocklistsScreen.kt` (sheet), `AdGuardBlocklists.kt` (`homepage`, `source`), `domain/adguard/AdGuardReport.kt`, `AdGuardLogDetailsSheet.kt`; tests

**Interfaces:** produces `fun blockingReportUrl(base: String, entry: AdGuardLogEntry, listName: String?, lists: List<String>, customUrls: List<String>): String?`

- [x] **Step 1: Read 2026-12-28:** F16, `docs/API.md` §3.9. It is opened in the browser, the app sends nothing to it.
- [x] **Step 2: Failing tests:** the query the address has already (`_plc`) stays; only for a **blocked** request, by a list of AdGuard's (not a custom one) or by typosquatting; parameters as the website: `scheme_version=4`, `product_type=dns`, `dns_setup=router`, `dns_server=private`, `problem_type=incorrectBlocking`, `dns_report_source`, `dns_report_domain`, `dns_report_filter_name`, `dns_report_rule` or `dns_report_matched_domain`. The addresses of the user's **own lists are left out** (`custom_filters`): the website puts them in without a word, and they can hold a secret path.
- [x] **Step 3: Implement;** sheet with description, homepage, source, rules, updated; `OpenInNew` where the browser opens. **Step 4: Commit** "Show a blocklist's details and report wrong blocking".

### Task 7: Check it live, look at it on Android, write it down

- [ ] *(Open: the owner tests it on the phone instead, 2026-12-28; the instrumented tests ran.)* **On the emulator** (`docs/emulator.md`) with the CI build of the slice: add a list with the keyboard open, the question, back from the browser, 200 % font, dark; the instrumented tests of this slice once, the first time any run on Android.
- [ ] *(Partly: what working and over-limit lists and the exception do was asked of real DNS on 2026-12-28, set up by script and not through the app.)* **Live** through the app's own code (password and API key; add, switch on, exception, over the limit, remove; F6 and F7 again **with the app's question**), **docs** (`PROJECT.md`, `docs/API.md` §3.9, inventory §7, design §7.7, `docs/phone-test.md`, AdGuard plan row C2) and the **gate** from a clean build, as in every slice (CLAUDE.md §4, §6, §12). Allow a new list 5 minutes before judging a DNS answer.

## Known, left as it is

- A custom list switched on **on the website** without the exception: protection going on, or this phone moving to that server, doesn't ask (CB1). Way back: Private DNS off, list off, on again.
- AdGuard updates lists by itself: a harmless list can hold AdGuard's address tomorrow. The exception covers that too, one more reason to offer it.

## Not verified

A real password-protected list (only that the login is used for the preview); the states `FAILING`, `TOO_LARGE`, `DISABLED` (from the spec and AdGuard's sentences); anything on a phone.

## Self-review

F1, F2, F8, F10, F11 → Task 4; F3, F5, F9, F14 → Task 1; F4 → Task 4 step 4; F6, F7 → Tasks 2 and 3; F12, F13, F15, F17 → Task 5; F16 → Task 6. Review Focus 1, 4 → Task 1; 2 → Task 2 step 3; 3, 5 → Task 4. Tasks 0 to 3 stand alone: after each the app is right and could be released.
