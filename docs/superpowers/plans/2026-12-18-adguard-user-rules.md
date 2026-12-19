# AdGuard Slice 8.5: User rules Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans (CLAUDE.md §3: no subagents unless the
> owner asks). Steps use checkbox (`- [ ]`) syntax for tracking.
>
> **Status: approved 2026-12-18** (owner: yes to R1–R6 as recommended; AdGuard plan §0.11). **Done 2026-12-18**
> (Tasks 1–5 and the independent review's fixes; CHANGES.md entries of that date; gate 700 tests per flavor). Deviations, each said in its CHANGES entry:
> `editList` returns `Boolean` (started or refused) plus an `onDone` callback instead of a result enum (the dialog
> closes when a change starts; failures show in the snackbar); the pure edits are named `addUserRule`,
> `replaceUserRule`, `removeUserRule`, `setUserRuleOn`; editing keeps the rule's type (no type picker), so a comment
> can't silently become a rule; a comment starting with "rule" is stored as `! rule…` so it isn't read as an off
> rule; delete is a visible button (TalkBack), not swipe-only.
> Each task: tests first, then the code, then the gate (CLAUDE.md §6), one commit with its CHANGES entry.

**Goal:** Settings → User rules for the chosen AdGuard server: the rules as the website shows them (Blocked / Unblocked
/ Custom / comment, each switchable), add, edit, delete, the page's switch and the account's rule counter. Every list
change goes through `editServerList`.

**Architecture:** Task 1 pulls the page logic of `AdGuardSettingsPageViewModel` (load, refresh, one write at a time,
answers checked against (account, server)) into a plain class `AdGuardServerSettingsPage`, so every settings page
(Security now; Rules, Blocklists, Parental, Access next) shares it instead of copying it (AdGuard plan §0.11 I4).
Task 2 gives that class list edits. Task 3 is the pure rule logic (what a rule is, what the dialog builds). Task 4 is
the Rules ViewModel and the account counter; Task 5 the screen.

**Tech Stack:** Kotlin, Compose Material 3, coroutines/`StateFlow`, Retrofit + Gson; JUnit 4, MockWebServer,
coroutines-test. No new library, no new host.

**Spec:** screens design `docs/superpowers/specs/2026-12-01-adguard-screens-design.md` §7.8 (revised 2026-12-18),
§4.2, §5; AdGuard plan `2026-11-26-adguard-dns-integration.md` §0.11 (facts F1–F8, decisions R1–R6);
`docs/API.md` §3.4 (limits), §3.5 (rules).

## Facts this rests on (all [live 2026-12-18], throwaway server on the owner's throwaway account, deleted afterwards; website read signed in with headless Chromium; bundle = the dashboard's public `dashboard.min.js`)

- **F1** Rules are stored **verbatim** in the order sent; the official API checks only the length: anything up to
  1024 characters is stored, garbage included (`not a rule at all !!`, `/(unclosed/` → 200). Over 1024 → 400
  `FIELD_WRONG_VALUE` on `user_rules_settings.rules[<i>]`, nothing applied.
- **F2** **Off rules:** the website's per-rule checkbox writes `!rule<rule>` (e.g. `!rule||ads.example^`) and checking
  it again strips the prefix. Bundle: `uP=/^[!#]/` (comment), `uU=/^[!#]rule/` (off rule).
- **F3** `rules_count` and the limit skip only lines starting with `!` (so off rules and comments are free). `""`,
  whitespace-only and `#` lines **count**. (docs/API.md said `""` was skipped: wrong, fixed.)
- **F4** The limit is **account-wide**: `GET /oapi/v1/account/limits` `user_rules.used` = the sum over all servers
  (1 + 2 rules on two servers → 3); the website's "Rules added: 3 of 100" shows that sum. Over the limit → 400
  `BAD_REQUEST` with `fields[{field:"user_rules_settings.rules", error_code:"FIELD_REACHED_LIMIT"}]`, nothing applied.
- **F5** Website "Add user rule" types: **Block domain** → `||<input>^`, **Unblock domain** → `@@||<input>^` (input
  "Domain name or IP address", placeholder `example.org, 192.168.1.0`; case kept; an invalid domain/IP greys out
  the button and nothing is sent), **Add custom rule** → sent exactly as typed (not trimmed), **Add comment** →
  `!<text>`. New rules go **first**. Duplicates are allowed by the website.
- **F6** The website writes the whole `user_rules_settings` (`enabled` + `rules`) through the private
  `PUT /api/v1/dns_servers/{id}/settings`; we keep the official PUT with only the changed field (D16, §9).
- **F7** The website lists each rule as text + status: `||x^` → "x · Blocked", `@@||x^` → "x · Unblocked", `! note`
  → "note" (comment icon, no checkbox), anything else → full text · "Custom". It parses with AdGuard's rule library
  (tsurlfilter); we use a small pattern match (no new library), which can only differ on what we call Custom.
- **F8** Wording, `window.LOCALES.en` (D15 keys in comments): `user_rules_title` "User rules",
  `user_rules_add_button` "Add new rule", `user_rules_modal_add` "Add user rule", `user_rules_modal_edit` "Edit user
  rule", `user_rules_modal_edit_comment` "Edit comment", `user_rules_modal_edit_custom` "Edit custom rule",
  `user_rules_modal_delete` "Delete user rule", `block_domain` "Block domain", `unblock_domain` "Unblock domain",
  `add_custom_rule` "Add custom rule", `add_comment` "Add comment", `user_rules_modal_rule_input_label` "Domain name or
  IP address", `blocked` "Blocked", `unblocked` "Unblocked", `custom` "Custom" (the website's own string has a
  Cyrillic "С"; ours uses a Latin C), `user_rules_save_fail` "Failed to save rules", `user_rules_description`
  (without its link), "Rules added: %1$d of %2$d" (page text; key to look up in the bundle when the strings are added).

## Decisions (owner: yes to all six as recommended, 2026-12-18)

| # | Decision | Recommended |
|---|---|---|
| R1 | Per-rule on/off (F2) | **yes, in 8.5**: website parity (D14), and without it an `!rule…` line shows as a strange comment |
| R2 | Import, Export, the text editor, "Check a domain" | **not in 8.5.** Check a domain = private API, password logins only → 8b. Import/Export/editor → "8.5b" after M1 (file picker, share sheet, merge-or-replace with limit maths) |
| R3 | Where a new rule goes | **first**, as on the website (F5) |
| R4 | Duplicates | **refused** on add and edit (an exact duplicate does nothing in AdGuard but uses up the limit); existing duplicates are shown and can be deleted one at a time |
| R5 | Counter | account-wide "Rules added: N of M" from `account/limits` (F4), read with the settings and after each write; plus our own one-line note "Counts the rules of all your servers" when the account has more than one server |
| R6 | Search | **none** in 8.5 (the website has none; Starter allows 100 rules); add when a paid plan's list needs it |

## Global Constraints

- CLAUDE.md §8–§11. Every list write: `editServerList` with `AdGuardSettingRegistry.userRules`; the edit is a pure
  function of the **fresh** list, finds entries by value, returns `null` to refuse.
- The page's switch: a new `AdGuardBooleanSetting` `user_rules.enabled` (`user_rules_settings`, `enabled`).
- Rules are trimmed (both ends) before they are sent; a blank rule is refused; > 1024 characters refused (F1).
- Off form exactly `!rule` + rule (F2); a rule is "off" when it matches `^[!#]rule`, a comment when it matches
  `^[!#]` otherwise (bundle regexes).
- Strings: `R.string.adguard_user_rules_*`, dashboard wording with the key in an XML comment (D15, owner's H5 choice);
  `…` not `...`; no `Locales.getString`.
- Rule text in monospace; status not by colour alone (the status word is shown).
- No new library, no new host; opening the page sends only GETs (AG-24).

## Review Focus

1. **A rule changed on the website while the page is open** (edited, deleted, switched off): the edit finds its rule
   by value in the fresh list; not found → `Refused`, the page re-reads and says so. Test in Task 2 and Task 3.
2. **The limit is reached by rules on another server**: the write answers `FIELD_REACHED_LIMIT`; the page shows the
   limit message and the counter from a fresh `account/limits`. Test in Task 4.
3. **Switching an off rule back on at the limit** (off rules are free, on rules count, F3): same answer as 2. Test in
   Task 4.
4. **An `!rule` line whose rest is itself a comment or empty** (`!rule`, `!rule! x`): shown as an off rule with its
   text; switching it on writes the rest exactly. Test in Task 3.
5. **Account or server switched while a write runs**: the answer is dropped (existing check, kept by Task 1's
   extraction). Test kept in Task 1, added for `editList` in Task 2.

---

### Task 1: Extract the settings-page logic into `AdGuardServerSettingsPage` (refactor only)

**Files:**
- Create: `app/src/main/java/org/rafee_m/dnshub/viewmodel/adguard/AdGuardServerSettingsPage.kt`
- Modify: `app/src/main/java/org/rafee_m/dnshub/viewmodel/adguard/AdGuardSettingsPageViewModel.kt`
- Test: `app/src/test/java/org/rafee_m/dnshub/viewmodel/adguard/AdGuardSettingsPageViewModelTest.kt` (unchanged in
  what it expects)

**Interfaces:**
- Produces: `class AdGuardServerSettingsPage(scope: CoroutineScope, rows: List<AdGuardBooleanSetting>, accounts:
  AccountRepository, calls: AdGuardServerSettingsCalls, writes: AdGuardServerWrites)` with `val state:
  StateFlow<AdGuardSettingsPageUiState>`, `fun open()`, `fun refresh()`, `fun set(setting, value)`,
  `fun consumeNotice()`. `AdGuardServerSettingsCalls.read` now returns `ApiResult<AdGuardServerSettingsSnapshot>`;
  `AdGuardSettingsPageUiState` gains `val settings: AdGuardServerSettingsSnapshot? = null` (the last snapshot shown).
  `AdGuardSettingsPageViewModel` keeps its public API and delegates to a page built with `viewModelScope`.

- [ ] **Step 1:** Run `AdGuardSettingsPageViewModelTest` and note the count (baseline).
- [ ] **Step 2:** Move the bodies of `open/refresh/set/load/reset/fail` into `AdGuardServerSettingsPage` unchanged;
  `values` is computed from the snapshot with `AdGuardSettingRegistry` rows as today (`row.read(snapshot)`), and the
  fake in the test returns a snapshot built from its map (only the fake changes).
- [ ] **Step 3:** Run the same tests: same count, all pass, no assertion changed. Gate. Commit "Share AdGuard settings
  page logic (refactor)".

### Task 2: List edits on the settings page

**Files:**
- Modify: `AdGuardServerSettingsPage.kt`, `AdGuardSettingsPageViewModel.kt` (the `calls` factory)
- Test: `app/src/test/java/org/rafee_m/dnshub/viewmodel/adguard/AdGuardServerSettingsPageListTest.kt`

**Interfaces:**
- Consumes: `editServerList`, `AdGuardListEdit<E>` (Slice 8.1b).
- Produces: `AdGuardServerSettingsCalls.editList(account, serverId, list: AdGuardListSetting<E>, edit: (List<E>) ->
  List<E>?): AdGuardListEdit<E>`; `fun <E> AdGuardServerSettingsPage.editList(list: AdGuardListSetting<E>, edit:
  (List<E>) -> List<E>?, onDone: (AdGuardListEditResult) -> Unit = {})` where `enum class AdGuardListEditResult {
  Applied, NotApplied, ChangedElsewhere, Ignored }`. New `AdGuardSettingWriteError` cases `LimitReached`,
  `Invalid`, `ChangedElsewhere` (screens must handle them: `when` without `else`).

- [ ] **Step 1: failing tests** (fake calls, `StandardTestDispatcher`, `advanceUntilIdle()`):
  `` `a list edit shows the re-read and reports Applied` ``; `` `a refused edit re-reads and says ChangedElsewhere` ``;
  `` `a limit answer shows LimitReached and keeps the re-read list` `` (fake `Written(write = ServerFailure 400
  FIELD_REACHED_LIMIT, reread = Success(old), applied = false)`); `` `ListUnknown shows Unknown and sends nothing
  more` ``; `` `a list edit while another write runs is Ignored` ``; `` `an answer for a server no longer shown is
  dropped` ``; `` `an expired login shows SignedOut` ``.
- [ ] **Step 2:** run, see them fail (no `editList`).
- [ ] **Step 3:** implement: `saving = list.id` while it runs; `Written` with a successful re-read → `settings` =
  re-read; `applied == false` → notice from the write's problem (`LimitReached`, `Invalid`, else as `set`);
  `Refused` → notice `ChangedElsewhere` + quiet refresh; `Unchanged` → refresh; `ReadFailed` → as a failed load.
- [ ] **Step 4:** tests pass; mutation: take `settings` from the write instead of the re-read → a test fails;
  record it. Gate. Commit "AdGuard settings pages: list edits".

### Task 3: What a user rule is (pure)

**Files:**
- Create: `app/src/main/java/org/rafee_m/dnshub/domain/adguard/AdGuardUserRules.kt`
- Test: `app/src/test/java/org/rafee_m/dnshub/domain/adguard/AdGuardUserRulesTest.kt`

**Interfaces:**
- Produces:
  - `enum class AdGuardRuleKind { Blocked, Unblocked, Custom, Comment }`
  - `data class AdGuardUserRuleRow(val stored: String, val kind: AdGuardRuleKind, val shown: String, val on: Boolean)`
    and `fun adGuardUserRuleRow(stored: String): AdGuardUserRuleRow` (`shown` = the domain for Blocked/Unblocked,
    the text after `!`/`#` for Comment, the whole rule otherwise; `on = false` only for off rules, comments are
    `on = true` and have no switch).
  - `enum class AdGuardRuleType { BlockDomain, UnblockDomain, Custom, Comment }`
  - `sealed interface AdGuardRuleInput { data class Valid(val rule: String); data class Invalid(val error:
    AdGuardRuleInputError) }`, `enum class AdGuardRuleInputError { Empty, NotDomainOrIp, TooLong, Duplicate }`
  - `fun buildAdGuardRule(type: AdGuardRuleType, typed: String, existing: List<String>, replacing: String? = null):
    AdGuardRuleInput`
  - Pure list edits for `editServerList`: `addRule(rule)`, `replaceRule(old, new)`, `removeRule(old)`,
    `setRuleOn(old, on)`, each `(List<String>) -> List<String>?`.
  - `fun isDomainOrIp(text: String): Boolean` (pure Kotlin: no `android.util.Patterns`, which is a stub in JVM tests,
    and no `InetAddress.getByName`, which looks a name up on the network).

- [ ] **Step 1: failing tests**, one behaviour each, e.g.:
  `` `classifies ||x^ as Blocked x` ``, `` `@@||x^ as Unblocked x` ``, `` `!rule||x^ as Blocked x and off` ``,
  `` `#rule@@||x^ as Unblocked x and off` ``, `` `! note as Comment note` ``, `` `# note as Comment` ``,
  `` `||x^$important as Custom` ``, `` `!rule alone is an off Custom rule with empty text` ``;
  `` `Block domain example.org builds ||example.org^` ``, `` `Unblock domain keeps case` ``,
  `` `Block domain accepts 192.168.1.7 and an IPv6 address` ``, `` `Block domain refuses "not a domain!!"` ``,
  `` `custom rule is trimmed` ``, `` `comment builds !text` ``, `` `blank is Empty` ``,
  `` `1025 characters is TooLong, 1024 is Valid` `` (length after building), `` `an existing rule is Duplicate` ``,
  `` `editing a rule to itself is not Duplicate` ``;
  `` `addRule puts the rule first` ``, `` `addRule refuses when the rule is already there` ``,
  `` `replaceRule refuses when the old rule is gone` ``, `` `removeRule removes one of two equal rules` ``,
  `` `setRuleOn false writes !rule + rule; true strips the prefix exactly` ``,
  `` `setRuleOn refuses when the rule is gone` ``.
- [ ] **Step 2:** run, see them fail.
- [ ] **Step 3:** implement. Classification order: `^[!#]rule` (off; classify the rest) → `^[!#]` (comment) →
  `^\|\|(host)\^$` → `^@@\|\|(host)\^$` → Custom, where `host` = what `isDomainOrIp` accepts. `isDomainOrIp`: IPv4
  dotted quad 0–255; IPv6 = hex groups with `:` (one `::` at most); domain = labels of 1–63 letters (any script),
  digits or `-` (not at a label's ends), total ≤ 253, a trailing dot refused.
- [ ] **Step 4:** pass; mutations: make off-detection `^!rule` only → the `#rule` test fails; drop the
  "already there" check in `addRule` → a test fails; record both. Gate. Commit "AdGuard user rules: rule model and
  input".

### Task 4: User rules ViewModel and the account counter

**Files:**
- Create: `app/src/main/java/org/rafee_m/dnshub/viewmodel/adguard/AdGuardUserRulesViewModel.kt`
- Modify: `data/adguard/settings/AdGuardServerSettings.kt` (row `userRulesEnabled`), `data/adguard/account/AdGuardAccountReads.kt`
  (`suspend fun AdGuardApi.userRulesUsage(): ApiResult<AdGuardUsage>`)
- Test: `AdGuardUserRulesViewModelTest.kt`, `AdGuardAccountReadsTest` (MockWebServer: path, success, missing
  `user_rules`, 401, network failure)

**Interfaces:**
- Consumes: Task 1–3.
- Produces: `AdGuardUserRulesUiState(page: AdGuardSettingsPageUiState, rows: List<AdGuardUserRuleRow>, usage:
  AdGuardUsage?, serverCount: Int?)`; functions `open()`, `refresh()`, `setEnabled(Boolean)`, `add(type, typed):
  AdGuardRuleInput`, `edit(stored, type, typed): AdGuardRuleInput`, `delete(stored)`, `setOn(stored, Boolean)`,
  `consumeNotice()`. `add`/`edit` return the input check so the dialog can show the error without a network call.

- [ ] **Step 1: failing tests:** `` `rows come from the snapshot's rules in stored order` ``;
  `` `unknown rules (null list) show the error, never an empty list` ``; `` `add sends addRule and closes on
  Applied` ``; `` `an invalid input returns Invalid and sends nothing` ``; `` `usage is read on open and again after
  each write` ``; `` `limit answer shows LimitReached and the fresh usage` `` (Review Focus 2, 3);
  `` `a rule deleted on the website refuses the edit and re-reads` `` (Review Focus 1); `` `the page switch writes
  only user_rules_settings.enabled` ``; `` `a rule added on the website meanwhile survives an add` `` (the fake's
  fresh read holds one more rule than the page shows).
- [ ] **Step 2:** run, fail. **Step 3:** implement (usage read with `allServers`' count once per open; a usage
  failure hides the counter, never blocks the page). **Step 4:** pass; mutations: make the add edit ignore its
  argument and return the shown rows + the new rule → "survives an add" fails; drop the usage re-read → the usage
  test fails; record both. Gate. Commit "AdGuard user rules: ViewModel and counter".

### Task 5: User rules screen

**Files:**
- Create: `ui/screens/adguard/AdGuardUserRulesScreen.kt`, `ui/screens/adguard/AdGuardUserRuleDialog.kt`
- Modify: `SettingsViewModel` (`Page.ADGUARD_USER_RULES`), `SettingsTabRouter.kt`, `MainSettingsScreen.kt` (row in
  the AdGuard server group, after Security), `res/values/strings.xml`, `docs/phone-test.md` (section for 8.5)
- Test: `StringResourceContractTest` (existing) passes; previews compile.

Pattern: `GenericListScreen` (`SettingsScreenLayout` + `LazyColumn`, `AdnsPullToRefresh`), `AdGuardSecurityScreen`
(loading, `LoadingError`, signed-out, gone, snackbar). Checklist: screens design §5.

- [ ] **Step 1:** screen: title "User rules", "Server: <name>", description (F8), the page switch
  (`ToggleSettingRow`), counter row (R5), "Add new rule" (FAB or first row, as `GenericListScreen` does), rows
  (`ResourceSettingRow`: monospace text, status word, a `Switch` for rules — not comments — with
  `Modifier.toggleable(role = Role.Switch)`; tap opens the edit dialog; overflow/long-press → delete with
  `DestructiveConfirmationDialog` "Delete user rule"); empty state.
- [ ] **Step 2:** dialog (`FormDialog`): type picker (`RadioSettingRow`s or an exposed dropdown already used in
  `ui/components/`; no new component without the owner's yes), one text field (label per type, F8), the error from
  `AdGuardRuleInput.Invalid` under the field, confirm disabled while invalid; `remember` (not saveable: not a secret,
  but dialogs in this codebase don't survive process death either).
- [ ] **Step 3:** previews light and dark (list with each kind, empty, error, dialog per type); 200 % font scale
  check in a preview with `fontScale = 2f`.
- [ ] **Step 4:** strings with D15 comments; `docs/phone-test.md` checks (add each type, edit, switch off/on and see
  `!rule` on the website, delete, limit, website edit meanwhile). Gate. Commit "AdGuard: Settings -> User rules".
- [ ] **Step 5:** docs commit: CHANGES entry per task (already in each commit), PROJECT.md §5.4 and file map,
  handoff §1/§3 (if the owner allows, G4), AdGuard plan §0.11 order item ticked, CLAUDE.md §15.

## Self-review (2026-12-18)

- Spec coverage: screens design §7.8 (revised): switch ✔ T4/T5, counter ✔ T4, list with kinds ✔ T3/T5, per-rule
  on/off ✔ T3–T5, add types ✔ T3/T5, edit/delete ✔ T3–T5, limit message ✔ T2/T4; Import/Export/editor/Check a domain
  deferred by R2.
- Types: `AdGuardListEditResult`, `AdGuardRuleInput`, `AdGuardUserRuleRow` named the same in every task.
- Size: Task 1 ≈ moved code; Tasks 2–4 ≈ 150–250 lines each; Task 5 the largest (≈ 400 with previews), split into
  screen and dialog files.
