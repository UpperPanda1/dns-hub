# AdGuard Slice 8.3: the server group in Settings, and two fixes it needs first — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans (CLAUDE.md §3: no subagents unless the owner asks). Steps use checkbox (`- [x]`) syntax.
>
> **Status: approved 2026-12-26** (owner: yes to SG1 and SG2). **Done 2026-12-26**, see "Built" at the end. Each task: tests first, single test classes while working, one commit with its CHANGES entry. The gate (CLAUDE.md §6) runs once, after the last task.

**Goal:** Settings shows, for the server being configured, what is on and how much of it, with the switch of each page beside its row; and the app no longer says "protected" about a server that filters nothing, nor switches protection on without a question when that cuts the app off.

**Architecture:** The group is one more `AdGuardServerSettingsPage` (the class behind Security, Blocklists, …) with the five page switches as its rows and the list of servers as its catalog. Its state and questions live in a new `AdGuardServerGroupViewModel`; the rows stay `NavigationSettingRow`s in `MainSettingsScreen`. What
"filters nothing" and "cuts the app off" mean are pure functions beside the ones that exist.

**Tech Stack:** unchanged. No new library, no new host, official API only (so the same with an API key), **no new shared component**.

**Spec:** AdGuard plan §0.17 rows B6b and B7 and the seventeenth review (EE1–EE9); screens design §7.0 (corrected 2026-12-26); inventory §3.7; facts `docs/API.md` §3.5 "Page switches and protection, measured".

## What was measured [live 2026-12-26: a server and two devices made for it, DoH answers; website used signed in, every write aborted; all deleted, account compared equal, token refused (401)]

| # | Fact | Consequence |
|---|---|---|
| F1 | **A user rule `\|\|adguard-dns.io^` does nothing while the server's or the device's protection is off, and blocks `api.adguard-dns.io` 5–7 s after protection goes on** | Switching protection **on** can cut the app off. Home (server, account, "Enable protection", *Undo*) and the device page don't ask [src]. Task 1 |
| F2 | **Access refuses also while protection is off**, for the server and for the device | Nothing to ask about Access when protection changes. The account's switch: not tried |
| F3 | **With Blocklists, Security, Parental control and User rules all off, a blocked site opens, while server and device still say `protection_enabled: true`** | Home says "Your device … is protected". Untrue, and this slice puts those switches side by side. Task 2 |
| F4 | `GET /oapi/v2/dns_servers` has every page's `enabled`, the blocklists with their on/off, `rules_count` and `devices_count`; only the rules' text is missing (`rules: []`, DD7) | Home has all it needs for F3 without a new request |
| F5 | `GET …/{id}/settings` has **no number of devices** (6 KB, 0.2–0.5 s; the list is 6 KB per server) | Two reads, not one as the handoff said. `v2/filter_lists` (44 KB), which design §7.0 named, isn't needed |
| F6 | The website writes "User rules · Enabled: **3 of 5**" for two rules that are on, one that is off and two notes: a `#` line counts as a rule that is on, and every note in the "5" | Not copied: rules only, "2 of 3" |
| F7 | Its switches are "Toggle blocklists", "Toggle security", … for screen readers, send only `{"<section>":{"enabled":…}}`, and **never ask**, not even when a stored entry then refuses AdGuard itself | Same body (`AdGuardBooleanSetting.body`). The app asks |
| F8 | [src] A page reads the settings **without** the lock its writes take. Tap a switch on Security, go back at once: the group could read the old value and keep showing it | `load` waits for the write. Task 3 |

## Decisions (owner)

| # | Question | Recommended |
|---|---|---|
| **SG1** | Tasks 1 and 2 first, as fixes of their own? | **Yes.** Both are about screens that are built, and one is a false "protected" |
| **SG2** | A page switched off from the group? | **At once, with a message and *Undo***, as a server's switch on Home (P2). The website has neither; the switch sits where a thumb scrolls |

My own calls, said here so they can be corrected: rules are counted without notes (F6); the switches stand beside the arrow, not instead of it, because the row still opens a page; while nothing is known yet, or offline, the rows look as they do today, without switches and without an error, for Settings must work offline; Security, Parental control and
Access keep their sentence, the switch says the rest; the website's order stays.

**Everything the website has on this page, and where it is:** name → Server; Devices, Blocklists, Security, Parental control, User rules, Access → this slice; Setup ID → 8.9b; automatic connection, blocked responses, TTL, the four ticks → Advanced (built); Delete → Servers (built); Export, Import, Clear, Reset, Remove all devices → C4.

## Global Constraints

- CLAUDE.md §8–§11. A write sends one field and is followed by a re-read under the lock; the re-read wins.
- One write at a time in the group; its other switches wait.
- A list or a switch that isn't known is never shown as empty or off; before a change it counts as the worse case.
- No request while a NextDNS account is active, or before the Settings tab is open. Opening sends only GETs.
- `api.adguard-dns.io` only as `ADGUARD_API_HOST`.
- Wording: AdGuard's own with its key in a comment (D15): "Connected: %1$d", "Enabled: %1$d of %2$d". New sentences are ours; `…` not `...`.

## How the siblings do it (UI)

| Position | Taken from |
|---|---|
| A row that opens a page and has a switch of its own | `UserRuleRow` (`AdGuardUserRulesScreen.kt`): the row is tapped, `Switch` in `trailing` with its own `contentDescription`. Design §7.0's question about a new component is settled: there is one |
| Row, icon, arrow, group label | `SettingsNavigationGroup` in `MainSettingsScreen`; `SettingsNavigationEntry` gets one optional field |
| Messages and questions outside the list, so scrolling can't drop them | `AdGuardHomeOverlay` with `TabSnackbarHost` |
| The question before a lockout | `AdGuardLockoutDialog` |
| A line that says something is off | `AdGuardNoticeCard` |

## Review Focus

1. **A phone on another provider or another account's device** → never asked about a lockout: it can't happen. Task 1.
2. **Undo switches something on again** → asks like every change (forgotten three times so far). Tasks 1, 4.
3. **A field AdGuard leaves out** → never "filters nothing", never "0 of 0". Tasks 2, 4.
4. **Tap, then leave the page at once; tap on a page, then go back at once** → the group shows what AdGuard has. Task 3.
5. **Largest font on a narrow phone:** icon, text, switch and arrow in one row. Task 5.

---

### Task 1: Fix: switching protection on can cut the app off

**Files:**
- Modify: `domain/adguard/AdGuardAccess.kt`, `viewmodel/adguard/AdGuardHomeUiState.kt`, `viewmodel/adguard/AdGuardHomeViewModel.kt`, `viewmodel/adguard/AdGuardDeviceViewModel.kt`, `ui/screens/adguard/AdGuardHomeProtection.kt`, `ui/screens/adguard/AdGuardDeviceScreen.kt`
- Test: `AdGuardAccessTest`, `AdGuardHomeProtectionTest`, `AdGuardDeviceViewModelTest`

**Interfaces:**
- Produces: `fun protectionCutsOff(gate: AdGuardServerGate?, apiHost: String): Boolean`; `AdGuardHomeCalls.gate(account: AccountId, serverId: String): ApiResult<AdGuardServerGate?>` and the same on the device page's calls (`AdGuardDevicePageCalls`; production: as `AdGuardServersCalls.gate`); `AdGuardHomeUiState.askingLockout: AdGuardProtectionChange?`, `confirmLockout()`, `dismissLockout()`; on the device page `askingLockout: Boolean`.

- [x] **Step 1: Failing tests, domain**

```kotlin
private val rule = "||adguard-dns.io^"
private fun gate(rulesOn: Boolean, vararg rules: String, domains: List<String> = emptyList()) =
    AdGuardServerGate(AdGuardAccessState(true, emptyList(), emptyList(), domains), rulesOn, rules.toList())

@Test fun `protection that wakes a rule against AdGuard cuts off`() = assertTrue(protectionCutsOff(gate(true, rule), API))
@Test fun `rules that are switched off stay asleep`() = assertFalse(protectionCutsOff(gate(false, rule), API))
@Test fun `an exception for AdGuard keeps the way open`() = assertFalse(protectionCutsOff(gate(true, rule, "@@$rule"), API))
// Access refuses with protection off too [live 2026-12-26], so nothing about it is new.
@Test fun `an Access entry isn't woken by protection`() = assertFalse(protectionCutsOff(gate(true, domains = listOf(rule)), API))
@Test fun `settings that couldn't be read count as the worse case`() = assertTrue(protectionCutsOff(null, API))
```

- [x] **Step 2: Run, see them fail:** `./gradlew testFossDebugUnitTest --tests '*AdGuardAccessTest'` → unresolved reference `protectionCutsOff`.
- [x] **Step 3: Implement** with `userRulesCutOff(beforeOn = false, before = emptyList(), …)`; KDoc says why Access isn't in it (F2).
- [x] **Step 4: Failing tests, Home and device page.** The question comes for: this phone's server on; the account on; "Enable protection"; this phone's device on; **Undo** of a server switched off. It doesn't come, and no settings are read, for: switching anything off; another server or device than this phone's; a phone whose provider isn't this account. Names:
  `switching this phone's server on asks when a rule would block AdGuard`, `undo asks too`, `another server is switched on without a question`, `a phone on another provider isn't asked about`, `confirming sends the change once`, `an answer for an account no longer shown is dropped`.
  Assert the fake's recorded calls: exactly one `gate("s1")`, then no `setProtection` until `confirmLockout()`.
- [x] **Step 5: Implement.** In Home the check belongs into the one private `change(…)` that every way goes through, only for `on == true` and only when the target is `phoneServer`, `phoneDevice` or the account with a `phoneServer`; `saving` is set while the settings are read, so a second tap waits. `AdGuardLockoutDialog(AdGuardAccessRisk.AdGuardItself, …)` in `AdGuardHomeOverlay` and on the device page.
- [x] **Step 6: Mutations:** leave out the check for undo; ask Access too; treat `null` as harmless. Each must fail a test. Run the three classes: pass.
- [x] **Step 7: Commit** (when the owner has asked for commits) "Fix: protection switched on can cut the app off".

### Task 2: Fix: "protected" by a server that filters nothing

**Files:**
- Modify: `data/adguard/settings/AdGuardServerSettingsSnapshot.kt`, `data/adguard/account/AdGuardAccountModels.kt` (`AdGuardServer`), `data/adguard/account/AdGuardAccountReads.kt` (`toServer`), `domain/adguard/AdGuardHome.kt`, `viewmodel/adguard/AdGuardHomeUiState.kt`, `viewmodel/adguard/AdGuardDeviceViewModel.kt` (`isProtected`), `ui/screens/adguard/AdGuardHomeBlock.kt`, `res/values/strings.xml`
- Test: `AdGuardServerSettingsSnapshotTest`, `HomeHeadlineTest`, `AdGuardHomeTest`, `AdGuardHomeViewModelTest`, `AdGuardDeviceViewModelTest`

**Interfaces:**
- Produces: `fun AdGuardServerSettingsSnapshot.filtersNothing(): Boolean`; `AdGuardServer.filtersNothing: Boolean = false` (last parameter, default so previews and fakes stay); `AdGuardPhoneStatus.NothingOn` after `ServerOff`, with `blocksNothing == true`; `adGuardPhoneStatus(…, serverFiltersNothing: Boolean)`.

- [x] **Step 1: Failing tests.** `filtersNothing()` is true only when **each** of these is known:

| Page | Filters nothing when |
|---|---|
| Blocklists | `enabled == false`, or its list is known and no entry is on |
| Security | `enabled == false`, or all four protections are known to be off |
| Parental control | `enabled == false` only: categories are blocked there too, and the official answer doesn't show them |
| User rules | `enabled == false`, or `rulesCount == 0` (the list call has the count, not the rules) |

  One test per row that flips just that page on; one per page with the value missing (`null` → `false`). Status: account, device and server on + `filtersNothing` → `NothingOn`; the same with the account unknown (API key) → `NothingOn`; `ServerOff` still comes first; one test in `HomeHeadlineTest`.
- [x] **Step 2: Run, see them fail. Step 3: Implement;** `toServer` uses `settings?.toSnapshot()?.filtersNothing() == true`. Card text (ours): "This phone isn’t protected. On its server %1$s, Blocklists, Security, Parental control and User rules are all off or empty." No button: which one to switch on is the user's choice. Light and dark preview.
- [x] **Step 4:** The device page: `isProtected` needs `server.filtersNothing == false`; the sentence for "switched on, but not known to be protected" exists already.
- [x] **Step 5: Mutations:** `all` → `any`; `null` counted as off; status order swapped with `Protected`. Run the classes: pass. **Step 6: Commit** "Fix: a server that filters nothing was called protected".

### Task 3: A page's read waits for a write to the same server

**Files:** Modify `viewmodel/adguard/AdGuardServerSettingsPage.kt`; Test `AdGuardSettingsPageViewModelTest`

**Interfaces:** Produces: `set(setting, value, onDone: (applied: Boolean) -> Unit = {})`, called once AdGuard's answer is shown, never for a dropped one (as `editList`'s `onDone`).

- [x] **Step 1: Failing tests:** two pages on one `AdGuardServerWrites`; the first one's write hangs on a `CompletableDeferred`; the second opens → the fake has recorded **no** read by it; the write completes → the second reads and shows the new value. And: `a page that is left while waiting for the lock doesn't keep it` (cancel the waiting read, a third page still loads).
- [x] **Step 2: Implement:** in `load`, `writes.run(key.account, key.serverId) { calls.read(…) }`; the catalog stays outside the lock. Nothing inside `run` calls `load` (it isn't reentrant): check `editServerList`.
- [x] **Step 3: Mutation** (read outside the lock) fails the test; run every `AdGuard*ViewModelTest` of the settings pages: pass. **Step 4: Commit.**

### Task 4: The group's rules and ViewModel

**Files:**
- Create: `domain/adguard/AdGuardServerGroup.kt`, `viewmodel/adguard/AdGuardServerGroupViewModel.kt`
- Modify: `data/adguard/settings/AdGuardServerSettings.kt`; Test: `AdGuardServerGroupTest`, `AdGuardServerGroupViewModelTest`

**Interfaces:**
- Produces:

```kotlin
/** "Enabled: [on] of [all]". */
data class AdGuardOnOf(val on: Int, val all: Int)

/** Rules as User rules counts its rows; notes (`!…`, `#…`) aren't rules, a rule switched off is one. */
fun adGuardRulesOnOf(rules: List<String>): AdGuardOnOf

// AdGuardSettingRegistry: the five switches in the website's order
val pageSwitches: List<AdGuardBooleanSetting>   // filterListsEnabled, securityEnabled, parentalEnabled, userRulesEnabled, accessEnabled

data class AdGuardServerGroupUiState(
    val page: AdGuardSettingsPageUiState = AdGuardSettingsPageUiState(),
    val devices: Int? = null,
    val blocklists: AdGuardOnOf? = null,
    val userRules: AdGuardOnOf? = null,
    val filtersNothing: Boolean = false,
    val asking: AdGuardLockoutQuestion? = null,
    val message: AdGuardServerGroupMessage? = null,
)
data class AdGuardLockoutQuestion(val setting: AdGuardBooleanSetting, val risk: AdGuardAccessRisk)
sealed interface AdGuardServerGroupMessage {
    data class SwitchedOff(val setting: AdGuardBooleanSetting) : AdGuardServerGroupMessage   // with Undo
    data class ChosenGone(val nowConfigured: String) : AdGuardServerGroupMessage
}

class AdGuardServerGroupViewModel(
    private val accounts: AccountRepository,
    calls: AdGuardServerSettingsCalls,
    private val readServers: suspend (AccountId) -> ApiResult<List<AdGuardServer>>,
    writes: AdGuardServerWrites,
    private val apiHost: String,
    cpu: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    val state: StateFlow<AdGuardServerGroupUiState>
    fun open()
    fun set(setting: AdGuardBooleanSetting, on: Boolean)
    fun confirm(); fun dismiss(); fun undo(); fun consumeMessage(); fun consumeNotice()
}
```

- [x] **Step 1: Failing tests, domain:** `listOf("||a^", "@@||b^", "! note", "# note", "!rule||c^")` → `AdGuardOnOf(2, 3)`; empty → `(0, 0)`. (The website says 3 of 5.)
- [x] **Step 2: Failing tests, ViewModel** (fakes of `AdGuardUserRulesFakes.kt`):
  `opening reads the settings and the servers once each and writes nothing`; `the numbers come from the settings and the list`; `a list AdGuard left out has no number`; `nothing is shown as off before AdGuard answered`; `offline keeps what was shown and reports nothing`;
  `switching User rules on asks when a rule covers AdGuard`; `switching Access on asks when an entry covers AdGuard`; `… and when the lists aren't known`; `Blocklists, Security and Parental control never ask`; `dismissing sends nothing`;
  `switching off offers Undo, and Undo asks as well`; `a change that failed offers no Undo`; `a chosen server deleted elsewhere: the default one is shown and named`; `another account while a change runs: nothing of the old one appears`.
- [x] **Step 3: Implement.** `AdGuardServerSettingsPage(viewModelScope, pageSwitches, accounts, calls, writes, catalogRead = ::servers)`, where `servers` takes `accounts.chosenServer(id)` first, reads, and runs `accounts.checkChosenServer` in `NonCancellable`, as Home's `followChosen`. The question: from `settings.gate()`, for Access `accessRisk(access.copy(enabled = false), access.copy(enabled = true), apiHost)`,
  for User rules `userRulesCutOff(false, rules, true, rules, apiHost)`; no gate → `AdGuardItself`. Counting on `cpu`. `undo()` goes through `set`.
- [x] **Step 4: Mutations:** undo past the question; `null` gate harmless; notes counted. **Step 5:** run both classes: pass. **Step 6: Commit.**

### Task 5: The rows

**Files:**
- Create: `ui/screens/adguard/AdGuardServerGroup.kt` (the entries from the state, `AdGuardServerGroupOverlay`, previews)
- Modify: `ui/screens/settings/MainSettingsScreen.kt` (the entries move out; `SettingsNavigationEntry` gets `switch: SettingsEntrySwitch? = null`; `trailing` draws it before the arrow; the comment "needs no network request" is no longer true), `res/values/strings.xml`
- Test: `androidTest` `AdGuardServerGroupTest` (compiled by the gate; run with Robolectric in the scratchpad copy, CLAUDE.md §12)

**Interfaces:** `internal data class SettingsEntrySwitch(val on: Boolean, val enabled: Boolean, val label: String, val onChange: (Boolean) -> Unit)`

- [x] **Step 1:** Semantics test: the row "Blocklists" has a click action and **no** toggle state; its switch is a node of its own, named "Blocklists", `Role.Switch`, with on/off; tapping the switch doesn't open the page and tapping the text doesn't switch; without values there is no switch node.
- [x] **Step 2:** Implement. Texts: Devices "Connected: 2", Blocklists "Enabled: 1 of 2", User rules "Enabled: 2 of 3"; the others keep their sentence. `filtersNothing` → an `AdGuardNoticeCard` under the group's rows. `LaunchedEffect(account.id, account.profileId) { viewModel.open() }`, so coming back from a page reads again.
- [x] **Step 3:** Render light, dark, 200 % font at 320 dp, sideways; if switch and arrow leave the text under about 120 dp, the arrow goes, not the switch. Walk: tap, undo, question, open and back, scroll while the message shows.
- [x] **Step 4:** `ui-consistency:verifying` inline (no subagent). **Step 5: Commit.**

### Task 6: Gate, live check, documents

- [x] Gate from a clean build (CLAUDE.md §6); APK size.
- [x] Live through the app's own code on a server made for it, password **and** API key: each of the five switches off and on, with DNS answers where they show; the numbers against the website's page; `filtersNothing` also for "on but empty" (only "all off" is measured so far). Put back in a `finally`; revoke, check 401, then delete the copy.
- [x] Adversarial re-read of the diff (CLAUDE.md §4 step 4). `docs/phone-test.md` section Y; handoff, AdGuard plan §0.17, PROJECT.md, design §7.0, inventory §3.7.

## Left out, and why

Security's and Parental control's own numbers ("2 of 4"): not on the website, and the switch answers the question people have. A row for the server's protection: it is on Home, next to its numbers. Sharing one settings read between pages: five pages would have to agree on when it is old; two reads of a few KB are cheaper than that.

## Built (2026-12-26), and what came out differently

- **Task 1** also asks before *Use on this phone* and "Allow other protocols": both put this phone behind a server without changing it, and only moving a device asked. Settings that couldn't be read are asked about with "may", except without any connection: then the change fails and says so.
- **Task 2:** the server's own card on Home gets its own line; the card about this phone has a button to the server's settings after all, for the group is exactly where the four switches are.
- **Task 3** as planned. **Task 4:** six mutations; a message is only shown while its page really is off, and opening a page ends it.
- **Task 5:** at 200 % font and 320 dp the arrow was left out for a while; the owner wants it on every row that opens a page, at every size (2026-12-26), and a check of all rows found one more without it: User rules → *Open editor*. User rules without a rule keep their sentence instead of "0 of 0".
- **Independent review** (a separate reviewer, owner's request): two important findings, four small ones, all corrected with a test. The one that mattered most: the group judged a switch by the entries it had read before, so a rule added while the page was off could go through unasked. Now it asks AdGuard at that moment.
- **Left as it is:** the User rules and Access pages judge their own switch by the list they show, which is read again when they open. Home's big switch and the tile put the phone behind the server's rules too, but switching Private DNS off again is all it takes to get back.
- **Live**, through the app's own code, with a password and with an API key, 28 steps each; "on but empty" measured with real DNS requests: it filters nothing. Account compared equal, key and tokens refused before their copies were deleted.
- Gate: 1,637 tests per flavor; foss APK 5,171,637 bytes (+3,612).
