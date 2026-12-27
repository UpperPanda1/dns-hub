# AdGuard Slice 8b.1: parental categories and service groups, and a fix it needs first — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans (CLAUDE.md §3: no subagents unless the owner asks). Steps use checkbox (`- [x]`) syntax.
>
> **Status: approved 2026-12-27** (owner: yes to PC1, PC2 and PC3). **Done 2026-12-27**, see "Built" at the end. Each task: tests first, single test classes while working, one commit with its CHANGES entry. The gate (CLAUDE.md §6) runs once, after the last task.

**Goal:** Parental control → *Block websites by category* is a page of the app, the Services page has the website's group chips, a request blocked by a category leads to that category; and no switch wakes the category "Software", which blocks AdGuard's own address, without a question.

**Architecture:** What a server refuses is one type, `AdGuardServerGate`; it learns the category, so every place that already asks before a lockout asks about this too. The Categories page is one more `AdGuardServerSettingsPage`, given calls that read and write the website's own endpoints. Group chips are a field on the services catalog and a pure filter.

**Tech Stack:** unchanged. No new library, no new host. Three private operations are new in `AdGuardWebApi`, all in the snapshot of 128.

**Spec:** AdGuard plan §0.17 row C1 and the eighteenth review (FF1–FF9); screens design §7.9 (corrected 2026-12-27); inventory §3.11; facts `docs/API.md` §3.5 "Parental categories, measured".

## What was measured [live 2026-12-27: a server and a device made for it, DoH answers; website used signed in, every write aborted; both deleted, account compared equal, tokens refused (401)]

| # | Fact | Consequence |
|---|---|---|
| F1 | **"Software" blocks `api.adguard-dns.io`** (after 9 s), and `adguard-dns.io`, `connectivitycheck.gstatic.com`, `connectivitycheck.android.com`, `time.android.com`, `api.nextdns.io`. With the other 24 on, all of those are open | One tap cuts the app off from undoing it, and Android may say "no internet". Ask first; the row says so |
| F2 | It sleeps while Parental control or protection is off: Parental control on wakes it after about 2 s, the server's protection after about 7 s | **Built screens don't ask** [src]: Home, device page, "Use on this phone", moving, Parental control, the server group. Task 1 |
| F3 | An own rule `@@\|\|adguard-dns.io^` opens the address again (11 s) | With it there is nothing to ask |
| F4 | **The official write replaces the list:** two categories on, then `[games]` sent → only games is on. With an **unknown id it answers 200 and switches all of them off** | Never used for categories |
| F5 | The private `PUT …/parental/filtering_categories {id, enabled}` changes one entry, keeps the others, refuses an unknown id (400). Without `enabled` it answers 200 and changes nothing | This one, with a non-null `enabled` |
| F6 | The official read has no categories, neither in `…/settings` nor in the list of servers. The private `GET …/settings/parental` has `enabled` and all 25 (7 KB, 0.4 s) | One private read feeds the page. An API key can't see them |
| F7 | The app's official writes to Parental control (services, a switch, the schedule) keep the categories | Nothing to repair on the built pages |
| F8 | **No button of the website calls `…/filtering_categories/all` or `…/web_service_groups`** [bundle]; a chip only filters (several at once: either) | Not built. No write for groups |
| F9 | None of the services blocks AdGuard's or Android's addresses | No question on the Services page. The catalog grew from 141 to 147 since 2026-12-19: nothing may count on a number |
| F10 | A deleted server: private read 404, as the official one | 404 alone doesn't say whether the server or AdGuard's private call is gone. Task 2 |
| F11 | "Do not block this category" in the website's log changes nothing: it opens the Categories page of the row's server and scrolls to the category | Task 4 |

## Decisions (owner)

| # | Question | Recommended |
|---|---|---|
| **PC1** | Task 1 first, as a fix of its own? | **Yes.** It is about built screens; who set "Software" on the website meets it today |
| **PC2** | With an **API key** the app can never see the categories. Ask before every switch-on, just in case? | **No question.** It would come each time, nearly always for nothing, and teach people to tap it away. The row *Block websites by category* says that they are only visible on the website. With e-mail and password, a read that **failed** still counts as the worse case |
| **PC3** | "Software": leave it out, or allow it with a question? | **Allow it with a question**, as for Access and user rules (A1). It is the user's server, and other devices may want it |

My own calls, said here so they can be corrected: the private write for categories, though D16 prefers the official one (F4); a search field, as the website; a category AdGuard adds later is shown by its id; chips scroll sideways like the status chips in Logs.

**Everything the website has on these pages, and where it is:** switches, services, schedule → built (8.7); categories, search, "N categories blocked", "Enable" while off, group chips, the link from the log → this slice; "Respond to blocked domains" → C7.

## Global Constraints

- CLAUDE.md §8–§11. A write changes one entry and is followed by a re-read under the server's lock; the re-read wins.
- Private calls only when `Account.hasAdGuardWebApi`; declared only in `AdGuardWebApi`; every DTO field nullable, every request field non-null.
- A list that isn't known is never shown as "nothing blocked".
- Opening a page sends only GETs. The question is decided from a read at that moment, never from what is shown.
- Wording: AdGuard's own with its key in a comment (D15). New sentences are ours.

## How the siblings do it (UI)

| Position | Taken from |
|---|---|
| Categories page: scaffold, server line, search, "Enable" notice, rows, nothing found | `AdGuardParentalServicesContent`, without the letter badges (the website has no icons here) |
| Names of the categories | `AdGuardParentalCategory.label()` (Logs filter) |
| Row on the Parental page | *Block popular services*: arrow and "N … blocked"; for an API key as today, `OpenInNew` |
| Chips | the status chips of `AdGuardLogFilterBar`: `FilterChip` with a check mark, fading edge. Several may be on, so they stay checkboxes for TalkBack |
| The question | `AdGuardLockoutDialog(AdGuardAccessRisk.AdGuardItself, …)` |
| Button in the request's details | `LogSheetButton` |

## Review Focus

1. **"Enable" on a sub-page, or Undo in the server group, wakes "Software"** → asks like the switch itself. Task 1.
2. **The user has the exception rule, but User rules is off** → it doesn't help, so ask. Task 1.
3. **AdGuard changes the private call** → "Open on the website", never "server is gone" or an empty list. Task 2.
4. **A log row of another server than the one being configured** → never opens the wrong server's page. Task 4.
5. **Chip and search together find nothing** → "nothing found", and both can still be changed. Task 3.

---

### Task 1: Fix: a sleeping category can cut the app off

**Files:**
- Create: `data/adguard/web/AdGuardWebParentalDtos.kt`, `data/adguard/settings/AdGuardCategories.kt`
- Modify: `data/adguard/web/AdGuardWebApi.kt`, `data/adguard/settings/AdGuardServerSettingsCalls.kt` (`serverGate`), `data/adguard/settings/AdGuardServerSettingsSnapshot.kt` (`gate`), `domain/adguard/AdGuardAccess.kt`, `AdGuardHomeUiState.kt`/`AdGuardHomeViewModel.kt`, `AdGuardServersUiState.kt`/`AdGuardServersViewModel.kt`, `AdGuardDeviceViewModel.kt`, `AdGuardServerGroupViewModel.kt`, `AdGuardParentalViewModel.kt`, `AdGuardParentalScreen.kt`, `AdGuardPauseScheduleScreen.kt`
- Test: `AdGuardAccessTest`, `AdGuardServerSettingsCallsTest`, new `AdGuardCategoriesTest`, `AdGuardWebApiPathsTest`, and the ViewModel tests of the five callers

**Interfaces (produces):**
- `AdGuardWebApi.getParental(serverId): Response<AdGuardWebParentalDto>` (`GET api/v1/dns_servers/{id}/settings/parental`)
- `data class AdGuardCategories(val parentalOn: Boolean?, val list: List<AdGuardListEntry>?)`; `suspend fun AdGuardWebApi.serverCategories(serverId: String): ApiResult<AdGuardCategories>` (not named like the Retrofit function, CLAUDE.md §12)
- `AdGuardServerGate(access, rulesOn, rules, parentalOn: Boolean = false, softwareBlocked: Boolean? = false)`; `null` = couldn't be read
- `suspend fun AdGuardApi.serverGate(serverId: String, web: AdGuardWebApi?): ApiResult<AdGuardServerGate?>`; `web = null` for an API key. Both reads at once, so nothing gets slower
- `fun parentalCutsOff(gate: AdGuardServerGate?, apiHost: String): Boolean`; `protectionCutsOff` and `movingCutsOff` keep their signatures
- Every caller's `gate(account: AccountId, serverId: String, website: Boolean)`, with `website = account.hasAdGuardWebApi`

- [x] **Step 1: Failing tests, domain** (`AdGuardAccessTest`)

```kotlin
private fun category(parentalOn: Boolean = true, blocked: Boolean? = true, rulesOn: Boolean = true, vararg rules: String) =
    AdGuardServerGate(AdGuardAccessState(true, emptyList(), emptyList(), emptyList()), rulesOn, rules.toList(), parentalOn, blocked)

@Test fun `protection wakes the software category`() = assertTrue(protectionCutsOff(category(), API))
@Test fun `it sleeps while Parental control is off`() = assertFalse(protectionCutsOff(category(parentalOn = false), API))
@Test fun `switching Parental control on wakes it`() = assertTrue(parentalCutsOff(category(parentalOn = false), API))
@Test fun `the exception rule keeps the way open`() = assertFalse(parentalCutsOff(category(false, true, true, "@@||adguard-dns.io^"), API))
@Test fun `an exception that is switched off doesn't help`() = assertTrue(parentalCutsOff(category(false, true, false, "@@||adguard-dns.io^"), API))
@Test fun `categories that couldn't be read count as the worse case`() = assertTrue(parentalCutsOff(category(false, null), API))
@Test fun `a move between two servers that both block it is nothing new`() = assertFalse(movingCutsOff(category(), category(), API))
@Test fun `unknown on the old server isn't an excuse for the new one`() = assertTrue(movingCutsOff(category(blocked = null), category(), API))
```

- [x] **Step 2: Run, see them fail:** `./gradlew testFossDebugUnitTest --tests '*AdGuardAccessTest'` → unresolved `parentalCutsOff`.
- [x] **Step 3: Implement.** One private function decides whether a gate's rules or category block the host; its parameter says what "unknown" counts as (blocked for the new state, open for the old one). `AdGuardParentalCategory.Software` is named once, with F1 and its date in the KDoc.
- [x] **Step 4: Failing tests, data** (MockWebServer): both requests sent, private path exact; with `web = null` **only** the official one; private 404, 500, malformed, network failure → `softwareBlocked == null`; the list without `software` → `null`; official failure → failure.
- [x] **Step 5: Implement; add the DTOs to `AdGuardWebApiPathsTest`'s icon check.**
- [x] **Step 6: Failing tests, callers.** Parental page: master switch on and "Enable" ask, confirm sends once, dismiss sends nothing, off never asks, API key never asks. Server group: Parental control on and *Undo* ask. Home and device page: one test each that the category reaches the question that exists. The read is under the lock (`writes.run`); only a read that was **never sent** (offline) skips the question.
- [x] **Step 7: Implement.** The Parental ViewModel gets `lookFirst` as `AdGuardServerGroupViewModel` has it; `set(parentalEnabled, true)` and `enable()` both go through it. The dialog sits in all three pages that can switch it on (Parental, Services, Pause schedule).
- [x] **Step 8: Mutations:** "Enable" past the question; `null` harmless; the exception counted while rules are off; the private call made for an API key. Each must fail a test.
- [x] **Step 9: Commit** (when the owner has asked for commits) "Fix: a blocked category can cut the app off".

### Task 2: The Categories page

**Files:**
- Create: `viewmodel/adguard/AdGuardCategoriesViewModel.kt`, `ui/screens/adguard/AdGuardCategoriesScreen.kt`
- Modify: `AdGuardWebApi.kt`, `AdGuardWebParentalDtos.kt`, `AdGuardCategories.kt`, `AdGuardServerSettingsSnapshot.kt` (`Parental.blockedCategories: List<AdGuardListEntry>? = null`), `AdGuardParentalScreen.kt`, `SettingsTabRouter.kt`, `SettingsViewModel.kt` (`Page.ADGUARD_PARENTAL_CATEGORIES`), `strings.xml`
- Test: `AdGuardCategoriesTest`, new `AdGuardCategoriesViewModelTest`; `androidTest` `AdGuardCategoriesScreenTest` (switch role and name of a row)

**Interfaces:**
- Consumes: `serverCategories`, `parentalCutsOff`, the `gate` call of Task 1
- Produces: `suspend fun AdGuardWebApi.blockCategory(serverId: String, id: String, blocked: Boolean): ApiResult<Unit>`; `fun categorySetting(id: String): AdGuardValueSetting<Boolean>` (its `body` is `{"id":…,"enabled":…}`); `data class AdGuardCategoryRow(val id: String, val category: AdGuardParentalCategory?, val blocked: Boolean)`; `AdGuardCategoriesUiState(page, rows: List<AdGuardCategoryRow>?, blockedCount: Int?, savingCategory: String?, asking, unavailable: Boolean)`; ViewModel `open()`, `refresh()`, `set(id, blocked)`, `enable()`, `confirm()`, `dismiss()`

- [x] **Step 1: Failing tests, data:** exact body `{"id":"news","enabled":true}` and path; 400 for an unknown id → failure; duplicate or blank ids in the answer; a list with an entry without `enabled` is unknown, not "off".
- [x] **Step 2: Implement** the calls object for `AdGuardServerSettingsPage`: `read` = the private read, put into a snapshot with only `parental.enabled` and `blockedCategories`; `write` = the official switch; `writeValue` = the private write; `editList` = `ListUnknown` (this page has no list to replace).
- [x] **Step 3: Failing test, then implement:** a private 404 while the official `GET …/settings` answers → `unavailable` with "Open on the website" (Review Focus 3); 404 from both → the server is gone, as on every page.
- [x] **Step 4: Failing tests, ViewModel:** a tap shows at once, the re-read wins, a refused change goes back with a message; "Software" on asks when Parental control is on, not when it is off, not with the exception rule; "Enable" with "Software" blocked asks; an answer for another server is dropped; rows in the website's order (`AdGuardParentalCategory.entries`), unknown ids last.
- [x] **Step 5: Implement ViewModel and screen.** One read when the Parental page opens too (its row needs the count), only with e-mail and password. New strings: AdGuard's `parental_categories_blocked`; ours under "Software": "Also blocks AdGuard itself and the address Android checks for an internet connection"; ours for an API key: "Restrict access to selected website categories. They can only be seen and changed on the AdGuard DNS website." Previews: light, dark, off, unavailable, nothing found, 200 % font.
- [x] **Step 6: Mutations:** count from the shown list while unknown; 404 always "gone"; no question for "Software". **Run** the three classes: pass.
- [x] **Step 7: Commit** "Add AdGuard parental categories".

### Task 3: Group chips on Services

**Files:**
- Modify: `AdGuardWebApi.kt` (`getWebServicesWithGroups()`, `GET api/v1/dns_servers/settings/web_services`), `AdGuardWebServices.kt` (`AdGuardWebService.group: String? = null`), `AdGuardParentalFlow.kt`, `AdGuardParentalViewModel.kt`, `AdGuardParentalScreen.kt`, `strings.xml`
- Create: `domain/adguard/AdGuardServiceGroup.kt` (enum with the 12 ids: `ai cdn dating gambling gaming hosting messenger privacy shopping social_network software streaming`)
- Also: `fadeWhereMoreFollows` in `AdGuardLogFilterBar.kt` becomes `internal`
- Test: `AdGuardWebServicesTest`, `AdGuardParentalFlowTest`, `AdGuardParentalViewModelTest`

**Interfaces:** produces `fun filterServiceRows(rows: List<AdGuardServiceRow>, query: String, groups: Set<String> = emptySet())`; `AdGuardServiceRow.group: String?`; `AdGuardParentalUiState.groups: List<String>`, empty for an API key.

- [x] **Step 1: Failing tests:** two groups show the services of either; group and search narrow together; no group = all; a blocked service the catalog doesn't know has no group; the private catalog failing for good (`webFallback() == Always`) → the official one, without chips; an API key never asks for the private one.
- [x] **Step 2: Implement.** Chips sorted by label, chosen ones in `rememberSaveable`, between search and list; a chosen chip that the catalog no longer has is dropped. `icon_svg` isn't declared.
- [x] **Step 3: Mutation:** groups joined with "and". **Run; Step 4: Commit** "Add group chips to AdGuard services".

### Task 4: From a blocked request to its category

**Files:** Modify `AdGuardLogDetailsSheet.kt`, `AdGuardLogsScreen.kt`, `MainActivity.kt`, `AdGuardCategoriesViewModel.kt` (`scrollTo(id)`), `AdGuardSettingsPageParts.kt`, `domain/adguard/AdGuardLogRules.kt`; test `AdGuardLogRulesTest`, `AdGuardCategoriesViewModelTest`

**Interfaces:** produces `sealed interface AdGuardCategoryLink { data class InApp(val category: String); data class Website(val serverId: String, val category: String) }` and `fun categoryLink(source: AdGuardLogSource?, categoryId: String?, rowServer: String?, configuredServer: String?, website: Boolean): AdGuardCategoryLink?`

- [x] **Step 1: Failing tests:** row of the configured server with e-mail and password → `InApp`; another server's row → `Website` with the **row's** server; API key → `Website`; another reason than a category, or no id → `null`.
- [x] **Step 2: Implement** the button "Do not block this category" (`parental_do_not_block_category`). In the app: tell the categories ViewModel first, then select the tab (CLAUDE.md §9 "From one tab to another"); the list scrolls once and **changes nothing**, as on the website. Address: `…/settings/parental/categories?server_id=…&parental_category=…`, both encoded.
- [x] **Step 3: Run; mutation:** the configured server used for the website's link. **Step 4: Commit** "Lead from a blocked request to its category".

### Task 5: Check it live, look at it, write it down

- [x] **Screens on the computer** (CLAUDE.md §12): light, dark, 320 dp, 200 % font; the walk Parental → Categories → "Software" → question → back.
- [x] **Live**, through the app's own code, on a server and a device made for it, password and API key, real DNS with a control name: a category on and off; "Software" with Parental control on and off; "Enable" with it; the exception rule. Put back in a `finally`, account compared, tokens refused (401) **before** their copy is deleted.
- [x] **Docs:** `PROJECT.md`, `docs/API.md` §3.9, inventory §7, design §7.9, `docs/phone-test.md` section Z, AdGuard plan §0.17 row C1, handoff when asked.
- [x] **Gate** from a clean build, APK size into CHANGES.

## Known, left as it is

- *(Wider than written here, see "Built":)* **User rules page:** removing the rule `@@||adguard-dns.io^`, or switching User rules off, while "Software" is blocked cuts the app off without a question. It takes three deliberate steps; the page would need the private read for it.
- **A pause that ends** wakes the categories again. "Software" was asked about when it was switched on.
- AdGuard can move its address to another category any day. The live check of a later slice repeats F1.

## Not verified

DNS-over-TLS, the way Android asks (port 853 can't be used from here); what Android shows when `connectivitycheck.gstatic.com` answers `0.0.0.0`; anything on a phone.

## Self-review

Every row of "everything the website has" has a task or a reason. Review Focus 1, 2 → Task 1 steps 1 and 6; 3 → Task 2 step 3; 4 → Task 4 step 1; 5 → Task 3 step 1. Names used in Tasks 2–4 are the ones Tasks 1–3 produce.

## Built (2026-12-27), and what came out differently

- **No ViewModel of its own for the categories.** All Parental pages share one, so that a change on one is on the others at once; a second one would have shown an old switch on the way back. The categories are part of the settings snapshot (`Parental.blockedCategories`), so loading, the lock, "the re-read wins" and dropping late answers
  cover them without new code. `editServerList` takes its read as a parameter for that: the read after a service or a pause was changed brings the categories too.
- **Task 2, step 3** (404 of the private call taken for a deleted server) fell away with it: the official read decides whether the server is there, a failed private one only makes the categories unknown.
- **Task 1:** with an API key nothing is even read before Parental control goes on. The question gives its reason ("The category “Software” in Parental control includes AdGuard’s own address."), on Home and the device page too.
- **Task 3:** the fallback asks the official catalog after any failure; an early exit for "offline" changed nothing and is gone.
- **Task 4:** a row with an arrow, not a button: it changes nothing. For another server's request it opens the website at that server.
- **Found on the way:** the note under *Respond to blocked domains* left the categories out; measured and completed.
- **Independent review** (a separate reviewer, owner's request): three important findings and four small ones, checked against the code and corrected, except one half: a question still pending when the page is left comes up on the next visit, for dropping it would drop the user's tap without a word.
  The one that mattered most: **ending a pause wakes the categories too**, and nothing asked. Measured afterwards: right.
- **Left as it is:** nothing asks when the exception rule `@@||adguard-dns.io^` goes away while "Software" is blocked: on the User rules page, with "Remove rule" in Logs, or by switching User rules off in Settings. All three belong to the question at C2 whether the app offers to write that rule itself (FF4).
- **Live**, through the app's own code, password and API key, 41 steps with real DNS. Account compared equal, keys and tokens refused before their copies were deleted.
- Gate: 1,687 tests per flavor; foss APK 5,195,645 bytes (+24,008).
