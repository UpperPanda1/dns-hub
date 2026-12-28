# AdGuard Slice 8b.3: Check a domain, and a wrong sentence on User rules first — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans (CLAUDE.md §3: no subagents unless the owner asks). Steps use checkbox (`- [x]`) syntax.
>
> **Status: approved 2026-12-27** (owner: yes to CD1 and CD2). **Done 2026-12-28**, see "Built" at the end. Each task: tests first, single test classes while working, one commit with its CHANGES entry. The gate (CLAUDE.md §6) runs once, after the last task.

**Goal:** User rules → *Check a domain* says for one of the server's devices whether a site is blocked, by what exactly, and leads to the place where that is changed.

**Architecture:** One private GET (`filtering_info`) becomes an `AdGuardDomainCheck` in the log's own words (`AdGuardLogResult`, `AdGuardLogSource`), so a check and a row in Logs can't name the same block differently. A pure function turns it, with the settings read at the same moment, into what the page says. The page is a small ViewModel of its own; it writes nothing.

**Tech Stack:** unchanged. No new library, no new host. One private operation is new in `AdGuardWebApi`, in the snapshot of 128.

**Spec:** AdGuard plan §0.17 row C3 and the nineteenth review (GG1–GG9); screens design §7.8; inventory §3.10; facts `docs/API.md` §3.5 "Check a domain, measured".

## What was measured [live 2026-12-27: a server and a device made for it; website used signed in, every write aborted; all deleted, account compared equal, token refused (401)]

| # | Fact | Consequence |
|---|---|---|
| F1 | `GET /api/v1/devices/{id}/filtering_info?domain=` → `{action_status, action_source, filter_id, rule_text, blocked_service_id, filtering_category_id}`, the log's values. Own rule, unblocking rule, built-in and custom list, service, category, adult site, safe search: each named rightly | One mapping, the log's |
| F2 | **A name that Access settings refuse → 503 `{"success":false}`**, slowly; the website shows no reason | Not "AdGuard is down": look at the Access list (Z5) |
| F3 | **With protection off, for the server or the device, everything is `NONE`** | "Not blocked" alone would mislead: say that protection is off |
| F4 | Capital letters, a dot at the end and a whole `https://…/path` are understood; **a space in front gives a wrong `NONE`**; `a b`, an empty name and `com` are `NONE` too, never an error | The app cleans and checks the name before it asks |
| F5 | It leaves no trace in the log and counts no request | Safe to use as often as one likes |
| F6 | It needs a device; one of another account → 404 | A server without devices: say so, with the way to Devices |
| F7 | For up to about 20 s after a change (a new custom list: minutes) it gives old and new answers in turn. It doesn't see a block through another name the site leads to (CNAME, 2026-12-23) | One sentence says both |
| F8 | "Rules added: 6 of 100" counts the rules of **custom blocklists** too; the app says "Counts the rules of all your servers." [src]. When lists use up the limit, a new user rule is refused | Task 1 |

## Decisions (owner)

| # | Question | Recommended |
|---|---|---|
| **CD1** | Do this slice before custom blocklists (8b.2)? | **Yes** (GG1): read-only, useful on every plan, and the page that explains what a custom list blocked |
| **CD2** | With an API key? | The row opens the website and says why, as *Block websites by category* does. There is no official call |

My own calls, said here so they can be corrected: the device this phone uses is preselected when it is on this server, else the first; the result names the list, service or category (the website says only "Filter rule", "Parental filtering category"); no history of checked names is kept.

**Everything the website has here, and where it is:** device, name, Check, clear, result with rule → this slice. Better than the website: the reason by name, the way there, Access and "protection is off" explained.

## Global Constraints

- CLAUDE.md §8–§11. Only GETs, and only after a tap on *Check*; opening the page reads the devices and nothing else.
- Private calls only when `Account.hasAdGuardWebApi`; every DTO field nullable; a status the app doesn't know is a failure, never "not blocked".
- The checked name never appears in a log line or in `toString()`.
- Wording: AdGuard's own with its key in a comment (D15). New sentences are ours.

## How the siblings do it (UI)

| Position | Taken from |
|---|---|
| Row on User rules | the `ActionSettingRow` group in `AsText` (`AdGuardUserRulesScreen.kt`): last row, with the arrow; for an API key `OpenInNew` |
| Page | `SettingsScreenScaffold` with the server line; loading and errors with `adGuardLoadStateItems` |
| Device choice | `AdGuardRadioRows` in a `BaseDialog`, opened by a row that shows the device's name |
| Name field, its error text | the field of `AdGuardUserRuleDialog` |
| Result | `ExpressiveCard` with the label of `AdGuardLogText.label()` and the text of `logReason`; the way there is a `NavigationSettingRow` |

## Review Focus

1. **Name pasted with a space or as a whole address** → cleaned, the answer is for the name shown. Task 2.
2. **Protection off** → "Nothing is blocked, because protection is off for …", never a bare "not blocked". Task 2.
3. **Another account or server chosen while the answer is on its way** → dropped. Task 3.
4. **Name edited after the answer** → the old answer goes away; it would stand beside another name. Task 3.
5. **503 although Access doesn't name the site** → "couldn't be checked", not "refused by Access". Task 2.

---

### Task 1: Fix: the rule counter names custom blocklists

**Files:** Modify `AdGuardUserRulesScreen.kt` (item `count`), `domain/adguard/AdGuardUserRules.kt`, `strings.xml`; test `AdGuardUserRulesTest`

**Interfaces:** produces `fun rulesCountedElsewhere(used: Int, rules: List<String>?): Boolean` (true when `used` is more than `countedUserRules(rules)`; false while the rules aren't known)

- [x] **Step 1: Failing tests:** `used = 6`, two rules and a comment → true; `used = 2`, the same → false; rules unknown → false.
- [x] **Step 2: Implement;** the note shows when it is true, instead of "more than one server". New text: "Also counts the rules of your other servers and of your custom blocklists." `adguard_settings_error_limit` becomes: "Rule limit exceeded. Delete unnecessary rules or custom blocklists, or upgrade your plan".
- [x] **Step 3: Run** `./gradlew testFossDebugUnitTest --tests '*AdGuardUserRulesTest' --tests '*StringResourceContractTest'`: pass. **Mutation:** `>=` instead of `>` → a test fails.
- [x] **Step 4: Commit** "Fix: say that custom blocklists use the rule limit".

### Task 2: The check and what it means

**Files:**
- Create: `data/adguard/web/AdGuardWebFilteringDtos.kt`, `data/adguard/settings/AdGuardDomainChecks.kt`, `domain/adguard/AdGuardDomainCheck.kt`
- Modify: `data/adguard/web/AdGuardWebApi.kt`, `domain/adguard/AdGuardAccess.kt` (`refuses` becomes `internal fun accessRefuses(state, host)`)
- Test: new `AdGuardDomainChecksTest`, `AdGuardDomainCheckTest`; `AdGuardWebApiPathsTest`

**Interfaces (produces):**
- `AdGuardWebApi.getFilteringInfo(@Path("id") deviceId: String, @Query("domain") domain: String): Response<AdGuardWebFilteringInfoDto>`
- `data class AdGuardDomainCheck(val result: AdGuardLogResult, val source: AdGuardLogSource?, val blocklistId: String?, val rule: String?, val serviceId: String?, val categoryId: String?)`; `suspend fun AdGuardWebApi.checkDomain(deviceId: String, domain: String): ApiResult<AdGuardDomainCheck>`
- `fun checkableDomain(typed: String): String?`: trimmed, scheme, path, port and end dot cut off, lower case, `adGuardAsciiDomain`; `null` when that isn't a domain name with a dot in it (`isDomain` alone accepts `com`)
- `enum class AdGuardProtectionPart { Account, Server, Device }`
- `sealed interface AdGuardDomainVerdict { data class Answer(val check: AdGuardDomainCheck); data class NothingFiltered(val offFor: AdGuardProtectionPart); data object RefusedByAccess; data object Unknown }`
- `fun domainVerdict(check: AdGuardDomainCheck?, serverError: Boolean, access: AdGuardAccessState?, domain: String, accountOn: Boolean?, serverOn: Boolean?, deviceOn: Boolean?): AdGuardDomainVerdict`

- [x] **Step 1: Failing tests, name**

```kotlin
@Test fun `a pasted address becomes its name`() = assertEquals("example.net", checkableDomain("  https://Example.net:443/a?b=c "))
@Test fun `an international name is asked in its ASCII form`() = assertEquals("xn--mnchen-3ya.de", checkableDomain("münchen.de."))
@Test fun `what isn't a name is refused`() = listOf("", " ", "a b", "com", "1.1.1.1").forEach { assertNull(it, checkableDomain(it)) }
```

- [x] **Step 2: Failing tests, meaning:** `Processed` with the server off → `NothingFiltered(Server)`; account before server before device when several are off; an unknown switch (`null`) → `Answer`; `Blocked` stays `Answer` whatever the switches say; server error with the name on the Access list → `RefusedByAccess`; server error with Access off, unknown, or without the name → `Unknown`.
- [x] **Step 3: Failing tests, data** (MockWebServer): exact path and encoded query; each kind of answer in F1 (fixtures from 2026-12-27); `action_status` missing, `UNKNOWN` or one the app doesn't know → `SerializationFailure` (`adGuardLogResult` would call it processed, which here means "not blocked"); 503, 404, malformed, empty body, network failure.
- [x] **Step 4: Implement;** a known status goes through `adGuardLogResult`, which both logs use (an adult site is `MODIFIED` and counts as blocked), the source through `AdGuardLogSource.fromApi`.
- [x] **Step 5: Run the three classes; mutations:** unknown status taken as `Processed`; every 503 "refused by Access"; no trimming. Each must fail a test.
- [x] **Step 6: Commit** "Add checking a domain (logic)".

### Task 3: The page

**Files:**
- Create: `viewmodel/adguard/AdGuardDomainCheckViewModel.kt`, `ui/screens/adguard/AdGuardDomainCheckScreen.kt`
- Modify: `AdGuardUserRulesScreen.kt` (row), `SettingsViewModel.kt` (`Page.ADGUARD_CHECK_DOMAIN`, Back → User rules), `SettingsTabRouter.kt` (route **and** `onAdGuardPage`), `strings.xml`
- Test: new `AdGuardDomainCheckViewModelTest`; `androidTest` `AdGuardDomainCheckScreenTest`

**Interfaces:** consumes Task 2, `AdGuardApi.devicesOf(serverId)`, `serverSettings(serverId)`, `blocklistCatalog()`, the services catalog, `adGuardPhoneSettings`. Produces `AdGuardDomainCheckUiState(devices: List<AdGuardDevice>?, deviceId: String?, loading, error, typed: String, invalid: Boolean, checking: Boolean, checked: String?, verdict: AdGuardDomainVerdict?, names: AdGuardLogNames, failure)` and `open()`, `choose(deviceId)`, `type(text)`, `check()`

- [x] **Step 1: Failing tests:** opening sends one read of the devices, no check; this phone's device is chosen, else the first; `check()` with a bad name sends nothing and sets `invalid`; a check reads the answer, the server's settings, the device and the account's switch (`isAccountProtected`) at the same time, the settings failing doesn't hide the answer; typing or choosing another device clears the answer; an answer for another account, server, device or name is dropped; a second tap while checking does nothing; offline → failure with the name still there; no device → `devices` empty.
- [x] **Step 2: Implement.** The names of lists and services are read after the answer and only when it needs one; until then its id's kind is shown, as in Logs.
- [x] **Step 3: Screen.** AdGuard's words: `user_rules_check_domain_title`, `…_description`, `user_rules_check_button`, `…_invalid_input`, `user_rules_device_select_label`, `domain_blocked`, `domain_unblocked`, `domain_modified`, `domain_processed`. Ours: "Protection is off for this account / server / device, so nothing is blocked."; "Access settings refuse this domain. Such requests aren’t in the log."; "A change may take a minute to show here, a new custom blocklist some minutes. A site can also be blocked through another address it leads to: then Logs shows it."
  Ways: user rule → back to User rules; list → Blocklists; service → Services; category → Categories at that category (`SettingsViewModel` has it); Security, new domains, typosquatting, homoglyph → Security; adult, safe search, YouTube, schedule → Parental control; Access → Access settings. Keyboard action *Search* = Check. The answer is announced (`liveRegion`). Name and device in `rememberSaveable`.
- [x] **Step 4: Previews:** blocked by a list, unblocked, protection off, refused by Access, no device, invalid name; light, dark, 200 % font.
- [x] **Step 5: Run; mutations:** answer kept after typing; page left out of `onAdGuardPage` (checked by reading, no test); old answer accepted after a switch of account.
- [x] **Step 6: Commit** "Add AdGuard Check a domain".

### Task 4: Check it live, look at it, write it down

- [x] **Screens on the computer** (CLAUDE.md §12): light, dark, 320 dp, 200 % font; the walk User rules → Check → result → its page → back.
- [x] **Live**, through the app's own code, on a server and a device made for it: one name per source of F1, Access, the three switches off; put back in a `finally`, account compared, token refused (401) **before** its copy is deleted.
- [x] **Docs:** `PROJECT.md`, `docs/API.md` §3.9, inventory §7, design §7.8, `docs/phone-test.md` section AA, AdGuard plan §0.17 row C3, handoff when asked.
- [x] **Gate** from a clean build, APK size into CHANGES.

## Not verified

Anything on a phone. The device's switch together with the account's. Schedule, typosquatting and homoglyph answers weren't provoked; they use the log's names.

## Self-review

F1 → Task 2 step 3; F2, F3 → Task 2 step 2; F4 → Task 2 step 1; F5 → nothing to do; F6 → Task 3 step 1; F7 → Task 3 step 3; F8 → Task 1. Review Focus 1, 2, 5 → Task 2; 3, 4 → Task 3 step 1.

## Built (2026-12-28), and what came out differently

- **F2 was only half measured:** the 503 for a name that Access refuses takes **30 seconds**, the app stops waiting after 15. As planned it would have said "offline". Found by the live check; now the app reads the Access settings when no answer has come after 3 seconds, and also knows the server that refuses every client.
- **Task 1:** the message "Rule limit exceeded" stays as it was: the Access page uses it too, and there blocklists don't count.
- **Settings only when needed:** the switches are read after an answer that nothing blocks the name, not with every check. One request in the usual case.
- **The way back:** Back from the page an answer leads to returns to the check (`SettingsDetour`); the old answer is gone then, for it may have been changed there. "Protection is off" leads to the switch.
- The row stands beside the counter, as on the website. An answer below the screen is scrolled to. The list of devices is confirmed with "Select".
- **Independent review** (a separate reviewer, owner's request): two important findings (Back from Home closed the app; an own blocklist led to a page that doesn't show it) and four small ones, all corrected. One is left for the phone: whether TalkBack reads a new answer aloud.
- **For C2:** the row for an own blocklist opens the website (`AdGuardCheckWay.CustomBlocklists`); once the Blocklists page shows those lists it leads there.
- **Live**, through the app's own code: each kind of reason, all three switches, both Access cases. Account compared equal each time, tokens refused before their copies were deleted.
- Gate: 1,748 tests per flavor; foss APK 5,242,453 bytes (+46,808).
