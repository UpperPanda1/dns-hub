# AdGuard Slice 6.2: Home, switches — implementation plan

> **For agentic workers:** superpowers:executing-plans (inline, no subagents: CLAUDE.md §3). Tests first per task; the gate once, after the implementation
> (owner). Before Task 3: `ui-consistency:finding-patterns` for Home, the device page and the Security page, then `ui-consistency:implementing` / `verifying`.
>
> **Status: written 2026-12-24. P1, P2 and P3: yes, build it (owner, 2026-12-24).**
>
> **Built 2026-12-24.** Found and changed while building:
> - **The account's switch names its scope** ("Protection is enabled for the whole account"): right under a red "disabled on the server Main" the website's bare "Protection is enabled" contradicted it [rendered].
> - An independent review (Sonnet, owner's request) found no critical defect; six of its seven points and its last remark are fixed, each with a test that failed first. The important ones: an old answer arriving
>   during a change could show the old period's numbers under the new period's name (S4's "drop the read" had been taken out because no test missed it: the test was missing, not the need); switching **on** combined
>   the fresh "on" with switches kept from up to five minutes ago, now all three are read again before anything is said; the device page still spoke before AdGuard had answered.
> - `protectionAfterChange(false, wanted = true, accepted = true, reread = null)` is `false`, not `null`: known to be off stays off until AdGuard says otherwise.
> - A server changed while the account is off says "Saved. It has no effect …", not the website's "Protection is disabled. This change won't affect system operation", which reads like a failure.
> - Without a connection nothing was sent, so the switch goes back as before the tap (`wasNeverSent`); only a connection that breaks in the middle leaves it unknown.
> - The device page says "Protection is switched on for this device" when the server or account is off or not known.
> - A message left on Home is gone after a visit to Settings, where the same switch may have changed.
> - **Left for 12c:** a settings row with a switch is two stops for TalkBack (row and switch), on every settings page (`ToggleSettingRow`), so also the account's switch here. A server's line is one.

**Goal:** an AdGuard user switches protection off and on from Home, for the whole account and per server, and Home never says "protected" or "enabled" before AdGuard has confirmed it.

**Architecture:** the change under way is one field in Home's state. A switch shows that change at once; the stored values (and with them the headline and the status card) change only when
AdGuard was read again. So a failed change needs no undoing: the field is cleared and the switch is back where it was. What is known after an unclear answer is one pure function.

**Tech stack:** what is there. No new library, no new host. One new private call, `PUT /api/v1/account/settings` (in the snapshot already): **the app's first private write**.

**Spec:** `docs/superpowers/specs/2026-12-01-adguard-screens-design.md` §7.3; AdGuard plan §0.17 (row A6, V1, W1–W8); rules for every slice: its §0.15; facts: `docs/API.md` §3.3 "Protection switches, measured".

## What was checked, and what it changed

Throwaway account, temporary devices, real DNS requests over DoH, the website's Home signed in and its code [live 2026-12-24]. Everything put back and compared equal.

| # | The plan said | Measured | So |
|---|---|---|---|
| F1 | "First a check of what the website asks" | **It asks nothing**, not even for the whole account: one click, one `PUT` | Asking is our own addition: P1 |
| F2 | "Each write is read again and the re-read wins" | Needed more than thought: `PUT account/settings` with `{}` or `{"protection_enabled":null}` answers **200 and changes nothing** (`"x"` → 400, empty body) | A 200 never proves a change. Gson leaves out `null`, so the request object has a non-null field |
| F3 | — | A read right after the write shows the new value. **DNS answers follow 4 to 15 seconds later** (measured once or twice per switch, both directions) | The message says it takes a moment; no waiting, no polling |
| F4 | — | With the account off a server's switch **still works and is saved** (200, read back). The website dims it, warns "Protection is disabled. This change won't affect system operation", and goes on writing "Protection is enabled" beside it | Switch stays usable, same warning; but we write "off for the whole account" beside it |
| F5 | The status card's button becomes "Enable protection" | The website offers it for account and device; a server that is off isn't among its warnings | We offer it for all three: same button, one tap less than the website |
| F6 | V1: "a line for API keys" | Private calls refuse API keys, writing too | No account switch with an API key; the line says so. Server and device switches work there |
| F7 | — | The device page says "Protection is enabled" from the device's own switch only [src `AdGuardDeviceScreen.kt:235`] | From 6.2 on the app itself can make that sentence wrong: Task 4 |

## Decisions for the owner

| # | Question | Recommendation |
|---|---|---|
| **P1** | Ask before switching off? The website never does | **Whole account: ask** (one dialog). **One server: no dialog, but "Undo"** in the message. Switching on never asks. One wrong tap on the account's switch ends the filtering, parental control included, on every device of the family |
| **P2** | Where does the account's switch stand? | **Right under "AdGuard DNS · e-mail"**, above usage: it rules over everything below. Not beside the big switch: that one is this phone's Private DNS, and two big switches would be mixed up |
| **P3** | Also correct the device page (F7) in this slice? | **yes**, Task 4: one line under its switch when the server or the account is off. One more request on that page for password sign-ins |

## Session's choices (change any)

| # | Choice | Why |
|---|---|---|
| S1 | One change at a time on Home; all its switches wait | as on every settings page; two overlapping changes can't be read apart |
| S2 | No per-device switches on Home | decided before (design Q5); the device this phone uses has the status card's button |
| S3 | No "pause for 10 minutes" | the website has none; switching on again by itself would need background work |
| S4 | A change drops a read under way and reads everything again afterwards | the older answer would put the old value back on screen |
| S5 | Where the app can't tell, it says so and offers no switch until the next read (pull down) | a switch that may be wrong is worse than none |

## Screen

```text
 Goooodbye, Ads!   …   [ big switch ]          unchanged
 ⚠ No devices are protected — protection is
   disabled globally        (Enable protection)       ← was "Open website"
 AdGuard DNS · me@example.org
 ┌ Protection is enabled                  [ ●] ┐      ← new; password sign-ins only
 │ When disabled, no domains will be blocked.  │
 └ Statistics will remain available.           ┘
 Usage … Period … Requests …
 DNS servers
 ┌ Main                                        ┐
 │ Blocked 5 of 1,090 requests · 1 device      │
 │ Protection is enabled                  [ ●] │      ← new
 │        (Blocked) (Stats) (Settings)         │
 └                                             ┘
```

**A server's line**

| `AdGuardServerProtection` | When | Text | Switch |
|---|---|---|---|
| `On` | account on, server on | "Protection is enabled" (`dashboard_protection_enabled`) | on |
| `OnHere` | server on, account not known (API key) | "Protection is switched on for this server" (ours: no promise) | on |
| `Off` | server off | "Protection is disabled" (`dashboard_protection_disabled`), error colour | off |
| `AccountOff` | account off | "Protection is disabled for the whole account" (ours), error colour | the server's own value, dimmed, usable |
| `null` | server not known | no line, no switch | — |

**Messages** (snackbar on Home; ours unless a key is named)

| After | Text | Action |
|---|---|---|
| server off | "Protection is disabled on Main. Devices notice it within a few seconds." | Undo |
| server, account or device on; account off | "Protection is enabled / disabled. Devices notice it within a few seconds." | — |
| a server changed while the account is off | "Saved. It has no effect while protection is disabled for the whole account." (ours) | — |
| refused, offline | the texts of `adGuardSettingsNoticeText` | "Open website" when AdGuard refused the **account's** switch (AG-23) |
| not known | "AdGuard didn't confirm the change. Pull down to check." | — |

**Dialog** (P1): "Disable protection for the whole account?" · "No domains will be blocked on any server or device. Statistics will remain available." · **Disable** / Cancel.

## Global constraints

- A write happens only on a tap, sends only its one field, and is followed by a read of that same value. Opening Home still sends only GETs (AG-24).
- `"Protected"`, `"Protection is enabled"` and the headline come from answers, never from a tap.
- `PUT account/settings` lives in `AdGuardWebApi` only and is offered only when `Account.hasAdGuardWebApi`.
- Server writes go through `AdGuardServerWrites` (the app's one lock per account and server), registry row and `setServerSetting`, never a body built here.
- Every change names its account; its answer is dropped, and its message too, when another account is active.
- NextDNS accounts see Home as today. Texts in `strings.xml`, the website's key in a comment.

## Review focus

1. A pull-to-refresh or the first read is under way while the user switches: the old answer must not flip the switch back. (Task 2)
2. AdGuard answers 500 but applied it, or 200 and didn't: the screen shows what a read says. (Tasks 1, 2)
3. Offline in the middle: "off" sent, no answer, no read: Home must not go on saying "protected". (Tasks 1, 2)
4. Account changed while the change runs, or while "Undo" is on screen: nothing is written to the other account. (Task 2)
5. Rotation, or another tab, while the dialog or the message is open: the question stays, the message comes once. (Tasks 2, 3)

## Tasks

One commit each with its CHANGES entry, checked with the tests of its classes; the gate runs before the last commit.

### Task 1 — Rules and writes
**Files:** create `domain/adguard/AdGuardProtection.kt`, `data/adguard/home/AdGuardHomeWrites.kt`; modify `data/adguard/web/AdGuardWebApi.kt`, `AdGuardWebLogDtos.kt` (request object),
`data/adguard/settings/AdGuardServerSettings.kt` (registry); tests: `domain/adguard/AdGuardProtectionTest.kt`, `data/adguard/home/AdGuardHomeWritesTest.kt`, `AdGuardServerSettingsTest.kt`, `AdGuardAuthNetworkTest.kt`.
**Produces:**
```kotlin
sealed interface AdGuardProtectionTarget {
    data object Account : AdGuardProtectionTarget
    data class Server(val id: String) : AdGuardProtectionTarget
    data class Device(val id: String) : AdGuardProtectionTarget
}
data class AdGuardProtectionChange(val target: AdGuardProtectionTarget, val on: Boolean)
/** What is known after a change: the re-read if there is one, else only what is careful to say. */
fun protectionAfterChange(before: Boolean?, wanted: Boolean, accepted: Boolean, reread: Boolean?): Boolean?
enum class AdGuardServerProtection { On, OnHere, Off, AccountOff }
fun adGuardServerProtection(accountOn: Boolean?, serverOn: Boolean?): AdGuardServerProtection?

val AdGuardSettingRegistry.serverProtection: AdGuardBooleanSetting   // id "protection", section null, field "protection_enabled"; also in `all`
@PUT("api/v1/account/settings") suspend fun updateAccountSettings(@Body body: AdGuardWebAccountSettingsUpdateDto): Response<Unit>
data class AdGuardWebAccountSettingsUpdateDto(@SerializedName("protection_enabled") val protectionEnabled: Boolean)
suspend fun AdGuardWebApi.setAccountProtected(on: Boolean): ApiResult<Unit>
```
- [ ] Failing tests, `protectionAfterChange(before, wanted, accepted, reread)`:
  - the re-read wins, whatever the status: `(true, false, false, false) → false`; `(true, false, true, true) → true`; `(false, true, false, true) → true`.
  - without one: `(true, false, true, null) → false`; `(true, false, false, null) → null`; `(false, true, true, null) → false`; `(false, true, false, null) → false`; `(null, true, true, null) → null`.
- [ ] Failing tests, `adGuardServerProtection`: each row of the table; `(false, false) → AccountOff`; `(null, false) → Off`; `(false, null) → null`.
- [ ] Failing tests with MockWebServer and the real clients: `PUT /api/v1/account/settings` with exactly `{"protection_enabled":false}` and `…true}`; 200 with an empty body → success; 400 with an empty body,
  403, 500 and offline → their failures; an API key is never sent there; a token past its time is refreshed and the **same body** sent again, once; a 401 with a valid token neither refreshes nor signs out.
  The registry row writes `{"protection_enabled":false}` at the top level.
- [ ] Implement; tests pass, `AdGuardWebApiPathsTest` too.
- [ ] Mutation checks: status before re-read; "on" accepted without a re-read counted as on; `AccountOff` after `Off`.
- [ ] Commit "AdGuard protection: rules and the account's switch".

### Task 2 — ViewModel
**Files:** modify `viewmodel/adguard/AdGuardHomeViewModel.kt`, `AdGuardHomeUiState.kt`; test: `AdGuardHomeViewModelTest.kt`.
**Consumes:** Task 1; `setDeviceProtection`, `deviceDetail`, `setServerSetting`, `serverSettings`, `AdGuardServerWrites.run`.
**Produces:**
```kotlin
// AdGuardHomeCalls
suspend fun setProtection(account: AccountId, change: AdGuardProtectionChange): ApiResult<Unit>
suspend fun isProtected(account: AccountId, target: AdGuardProtectionTarget): ApiResult<Boolean?>
// AdGuardHomeViewModel(accounts, calls, phoneSetting, writes: AdGuardServerWrites, clock)
fun setProtection(target: AdGuardProtectionTarget, on: Boolean)   // Account off only opens the question
fun confirmAccountOff(); fun dismissAccountOff(); fun undo(); fun consumeNotice()
// AdGuardHomeUiState
val saving: AdGuardProtectionChange? ; val askingAccountOff: Boolean ; val notice: AdGuardProtectionNotice?
val accountSwitch: Boolean? ; AdGuardHomeServer(server, counts, protection: AdGuardServerProtection?, switch: Boolean?)   // `off` goes
sealed interface AdGuardProtectionNotice {
    data class Changed(val change: AdGuardProtectionChange, val name: String?, val canUndo: Boolean, val noEffect: Boolean) : AdGuardProtectionNotice
    data class Failed(val error: AdGuardSettingWriteError, val offerWebsite: Boolean) : AdGuardProtectionNotice
    data object Unsure : AdGuardProtectionNotice
}
```
`accountSwitch` and `switch` = `saving`'s value for that target, else the stored one. `Changed` when the value known afterwards is the wanted one, `Unsure` when it is `null`, else `Failed`.
- [ ] Failing tests:
  - Server off: the switch moves before any answer; status and headline (`blocksNothing`) only after the re-read; order of calls `set`, `read`; `Changed(canUndo = true)`; `undo()` switches it on and offers no second undo.
  - Account off: nothing sent before `confirmAccountOff`; `dismissAccountOff` sends nothing; on is sent at once. With an API key `setProtection(Account, …)` does nothing.
  - 500 and applied → `Changed`; 200 and not applied → `Failed(Unknown)`; refused → the old value and the message, `offerWebsite` only for the account; offline both times: account on → off wanted → `accountOn == null`, status `Connected`, `Unsure`.
  - A read under way when the user switches: its late answer changes nothing, and everything is read once after the change; the same for `open()`, `refresh()` and `setSpan()` during the change.
  - A second tap during a change does nothing; tapping the value it already has does nothing.
  - Another account during the change, during the question and with "Undo" on screen: no message, no question, no write.
  - A server changed while the account is off → `noEffect = true`, no undo.
  - Only the changed server's or device's value differs afterwards.
  - The account switched on after a read whose device or server list failed: not "protected" from the old list; everything is read again.
- [ ] Implement; tests pass. Mutation checks: running read not dropped; tap value stored before the answer; undo without the account check; the question skipped.
- [ ] Commit "AdGuard Home: switch protection (ViewModel)".

### Task 3 — On screen
**Files:** modify `ui/screens/adguard/AdGuardHomeBlock.kt`, `AdGuardHomePart.kt`, `ui/screens/HomeScreen.kt`, `ui/screens/adguard/AdGuardLogsScreen.kt`, `MainActivity.kt`, `strings.xml`; create `ui/components/TabSnackbarHost.kt`.
- [ ] `TabSnackbarHost(hostState, innerPadding, modifier)`: the Logs tab's `SnackbarHost` moved out, used by Logs and Home. Own commit first ("Refactor: one snackbar place for the tabs").
- [ ] Account row after `AccountHeader`: `ToggleSettingRow` as on the device page. Server row: name and numbers as now, then text and `Switch` as one toggleable element whose spoken label names the server.
- [ ] Status card: `AccountOff`, `DeviceOff`, `ServerOff` → "Enable protection" (`enable_protection_btn`), disabled while a change runs. `DeviceOff` loses "Open device"; remove what nobody uses any more.
- [ ] Dialog `DestructiveConfirmationDialog`; messages as in the table, shown as `RuleMessage` does (Long, `consumeNotice` only once it was really over).
- [ ] API key: the line `adguard_home_api_key` stands where the account's switch would be; it leaves the status card, or it is there twice.
- [ ] Previews light and dark: all on; account off; server off; saving; API key; dialog; 200 % font. Render them (CLAUDE.md §12) and look; TalkBack order and one stop per switch; targets ≥ 48 dp.
- [ ] Commit "AdGuard Home: protection switches".

### Task 4 — The device page doesn't promise too much (P3)
**Files:** modify `viewmodel/adguard/AdGuardDeviceViewModel.kt`, `ui/screens/adguard/AdGuardDeviceScreen.kt`, `strings.xml`; test: `AdGuardDeviceViewModelTest.kt`.
**Produces:** `AdGuardDeviceUiState.accountOn: Boolean?` (read with the others for password sign-ins), `overruledBy: AdGuardProtectionTarget?` (`Account` before `Server`; `null` when nothing is known to be off).
- [ ] Failing tests: account off → `Account`; server off → `Server`; both → `Account`; not known → `null`; API key → no private call; that read failing doesn't fail the page.
- [ ] One line under the switch: "Protection is disabled for the whole account" / "Protection is disabled on the server <name>", so this switch has no effect now.
- [ ] Commit "AdGuard device: say when the server or account is off".

### Task 5 — Live check, gate, docs
- [ ] Through the app's own code, on the throwaway account: each switch off and on with a password; server and device with an API key; the account's with it → not offered. Compare with the website after each; one DNS request per state.
  Put back what was changed **even when a step fails** (`finally`), and compare with a copy that is written once, before the first change; token revoked and checked (401).
- [ ] Self-review (CLAUDE.md §4 step 4 and §11: first private write), then the gate from a clean build; APK size; R8 mapping keeps the request object's field name.
- [ ] CHANGES, `docs/phone-test.md` section R (switches; "Open website" steps change), PROJECT.md §5.4, design §7.3, inventory §7, AdGuard plan §0.17, handoff.

## Acceptance

1. Every switch of the website's Home works in the app except the per-device list (S2), in no more taps; the account's asks first.
2. After every change the app shows what AdGuard answers when asked again, also when the write failed or lied.
3. No text starts to say "protected" or "Protection is enabled" before AdGuard was read again, nor after an unclear answer, nor with an API key. Until the answer the texts stay as they were.
4. The status card puts right with one tap whatever switch is off.
5. The phone's own switch and a NextDNS account's Home are unchanged.

**Out of scope:** per-device switches on Home; a timer; the server group's own protection row (8.3 reuses this registry row); the other account settings (8b.5 extends this request object).
