# AdGuard Slice 8.9: Device extras — implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans (inline, no subagents: CLAUDE.md §3). Tests first per task; the gate once, after the implementation (owner). Before Task 3:
> `ui-consistency:finding-patterns` for Devices and Device, then `ui-consistency:implementing` / `verifying`. Steps use checkboxes.
>
> **Status: written 2026-12-26. DE1–DE5: yes to all, build it (owner, 2026-12-26).**

> **Built 2026-12-26**, Tasks 1–6. Found and changed while building:
> - Home's card opens the **device's own page**, not the list: the way back is one tap away there.
> - The group's question for the password uses AdGuard's word "Regenerate address" (D15), the text is ours (F4).
> - The section "Encrypted DNS server addresses" went on promising filtering while "Deny" was on: seen in the pictures, corrected; the plain addresses too.
> - **TVs:** Android TV and Google TV mostly have no menu for Private DNS (web search, community guides; no page of Google's found), so they get IP addresses, not a hostname. AdGuard has no guide for TVs.
> - Two traps of Kotlin and Retrofit: an extension with the name of an interface's own function is never called (`turnDohPasswordOn` and not `enableDohPassword`); and an open `profileStep` survived leaving the page.
> - **Independent review** (Sonnet, owner's request): no critical fault, no leak of the password; two important ones and six smaller ones fixed with a test each. The important ones: "unknown" after an unclear answer to "Deny" was treated as "open" (the same mistake as F2, one step further), and "Last activity" asked only the configured server.
> - Not done: the 1 MB limit for the profile (its bytes are in memory before the app could refuse them). Left for later: `confirmEdit` says "Saved" after a 200 whose read failed (2026-12-13, older than this slice).
> - Measuring numbers with `mask.icloud.com` shows zero: AdGuard doesn't count what a server answers itself (`docs/API.md` §3.5).

**Goal:** on a device's page an AdGuard user sees what the device does, can use DNS-over-HTTPS with a password and set the device up elsewhere, and the app never calls a phone protected whose address AdGuard no longer recognises.

**Architecture:** the slice extends the built Devices and Device pages; no new page except one sheet. Whether this phone's address still counts is one more input of the pure rule `adGuardPhoneStatus`. The address with the password is a type of its own that can't be printed.

**Tech stack:** what is there. No new library, no new host, no private call.

**Spec:** screens design §7.11 (revised with this plan); AdGuard plan §0.17 row B4 and the fifteenth review; rules for every slice: its §0.15; facts: `docs/API.md` §3.5 "DNS-over-HTTPS with a password, measured".

## What was checked, and what it changed

Throwaway account, a server, three devices and a link device made for this and deleted again; real DNS requests over DoH for `mask.icloud.com`, a control device beside each [live 2026-12-26]. Afterwards the account compared equal to the copy made before; the token is revoked and checked (401).

| # | The plan said | Measured | So |
|---|---|---|---|
| F1 | "Deny other protocols" blocks every other protocol; on this phone it "would cut Private DNS off" (website's text, N13) | **It blocks nothing.** 8–14 s later the device's normal addresses (`…/dns-query/<id>` and `<id>.d.adguard-dns.com`) answer **unfiltered, without an error**, and those requests are in no log. Only the address with the password stays filtered | The question says this, not the website's sentence |
| F2 | — | **The built app is wrong about it:** the setting (`detect_doh_auth_only`) arrives with every device, the app reads it into the DTO and never looks at it. Switched on on the website, Home says "protected" for a phone whose Private DNS isn't filtered [src `adGuardPhoneStatus`] | Task 2, before anything new |
| F3 | "Previously shared authenticated addresses stop working" (spec, password off) | **They go on working, filtered**, with any password; "deny" is switched off with it | Switching off is safe and needs no question |
| F4 | "New password": the old address "will be disconnected" (website) | After up to 15 s the old address answers **unfiltered, without an error**, and so does any wrong password. The new one needs up to 15 s as well: in between neither is filtered for certain | A question before, and a line afterwards |
| F5 | — | Switching on again gives the **same** password while it is on; after off and on it is a new one. "Deny" without a password → 400; reset without a password → 400; `DELETE` without one → 200 | The three rows depend on each other in the state |
| F6 | — | A device added by a link can't have a password: 400 "Unable to enable DoH authorization for auto device" | The group isn't shown there |
| F7 | — | 8 characters, letters, digits and `% * - . _ ~`; AdGuard percent-encodes `%` in the address (7 of 25) | The address is passed on exactly as AdGuard sent it, never put together from its parts |
| F8 | — | The profile for iPhone and Mac (official `GET devices/{id}/doh.mobileconfig`, signed, 11.6 KB) contains the **normal** address, also while "deny" is on: installed then, it is unfiltered | No profile while "deny" is on |
| F9 | Dedicated IPv4: *Assign* | The plan's limit is 0; the read-only row has been built since 2026-12-15 | Assign can't be tested: moved to C7 (DE3) |
| F10 | Setup ID | `POST devices/{id}/setup_id` and `…/dns_servers/{id}/setup_id` answer a 16-character ID, the same one each time; `DELETE` ends it; there is no way to only look (`GET` → 405). It works only in AdGuard's own DNS apps, and the server's ID lets **anyone** who has it add devices | A step of its own, 8.9b (DE4) |
| F11 | Numbers from the private `devices_detailed` | Not needed: `stats/devices` (built, `deviceCounts`) has requests and blocked, the newest log row has the protocol | API keys get them too |

**Not measured:** everything over DNS-over-TLS, which Android uses (port 853 is closed here): with "deny" on a phone is either unfiltered (as F1) or offline (as the website says). **Neither is protected**, so the wording below is right in both cases; phone test V, 5 shows which. What the profile does on a real iPhone.

**No promise about the password.** The app says what it does (only devices that know the address are recognised by it), never that it makes a device "secure" or "private". The reason was given to the owner directly.

## What the previous round's fixes need

The five fixes of 2026-12-26 were checked against the library's and Android's source. Four are right as they are (`2026-12-26-screen-walkthrough.md`, "Checked again"). One is half done: **rows with a switch are still read out as "radio button"**, because `ToggleSettingRow` passes `selected = checked`, and Material's list item with `selected` is always `Role.RadioButton` [src material3 1.5.0-alpha16 `ListItem.kt`]. That is 24 places, more than the rows that were fixed. Task 1.

## Approaches

| | "Deny other protocols" | Trade-off |
|---|---|---|
| **1 (chosen)** | Built with a question that says what really happens; can't be switched on for the device this phone uses; can always be switched off | Parity (D23) without a trap |
| 2 | Not built, "Open on the website" | Less code, but the website's sentence is wrong and nobody would warn |
| 3 | As on the website | The app would repeat something measured as untrue |

## Decisions for the owner

| # | Question | Recommendation |
|---|---|---|
| **DE1** | Correct the claim "protected" first (F2), a commit of its own before anything new? | **yes.** It is a false promise in a built screen |
| **DE2** | "Deny other protocols" as in approach 1? | **yes** |
| **DE3** | *Assign* a dedicated IPv4 address → C7, when a paid account can be used? | **yes.** Untested code for something the plan doesn't have |
| **DE4** | Setup ID (8.9b) as a step of its own among the private features (after C1)? | **yes.** It serves only people who use AdGuard's own app, and it creates a secret |
| **DE5** | "Save profile" for iPhone and Mac: the file is saved where the user chooses (Android's file dialog, no permission, no library)? | **yes.** Without it an iPhone can't be set up from here without AdGuard's app |

## Session's choices (change any)

| # | Choice | Why |
|---|---|---|
| S1 | The address with the password shows only after "Show address", and hides again when the page is left | AG-21; plain `remember`, never saved state |
| S2 | Copying it marks the clipboard entry as sensitive (`ClipDescription.EXTRA_IS_SENSITIVE`) | Android 13+ then hides it in its preview. The constant is API 33 and minSdk is 27: lint's `InlinedApi` may ask for a version check, never for a baseline entry |
| S3 | The period of the Devices list is its own, starting at 24 hours | as Servers and Home |
| S4 | The device page has no period menu; it shows the last 24 hours and says so | one page, one read; other periods are a tap away in Stats |
| S5 | No undo for "New password" | the old one can't be brought back |

## Screen

```text
 ← Devices                                        ← Living Room PC
 [ Last 24 hours                       ▾ ]         …protection, this phone, device: as built
 ┌ Pixel 9                              › ┐        Connection information
 │ Android · This phone · 5 minutes ago   │         Latest activity       5 minutes ago
 │ 2,412 requests · 17 blocked            │         Connection protocol   DNS-over-TLS
 ├ Living Room PC                       › ┤         Requests              2,412 · 17 blocked   ›   (last 24 hours; opens Logs)
 │ Windows · DoH with password only       │        DNS-over-HTTPS with authentication          key doh_authentication
 └ 120 requests · 31 blocked              ┘         [switch] Use a password
                                                     Address               Show address        →  Copy · Share
 This phone uses this device, but it accepts         New password                              key regenerate_address
 only DNS-over-HTTPS with a password, which          [switch] Deny other protocols             key deny_other_protocols
 Android's Private DNS can't send. This phone       Set up this device                    ›
 isn't protected.
              [ Allow other protocols ]            key allow_other_protocols

 Deny other protocols?                             New password?
 Only the address with the password will be        The address you use now stops being recognised within
 recognised. Whatever uses another address of      about 15 seconds. A device that still uses it stays
 this device stays online without any filtering,   online without any filtering, until you enter the new
 and AdGuard shows no error.                       address there.
        [ Cancel ]  [ Deny ]                              [ Cancel ]  [ New password ]
```

**Better than the website, on purpose:** it says what happens to the other addresses; it can't lock this phone out; it notices when it already happened; a tap on the requests opens exactly those in Logs.

## Global constraints

- Only on a tap: `POST`, `PUT`, `DELETE` (AG-24). One write at a time on the device page; every write is followed by `deviceDetail`, and that read decides.
- The address with the password: in no log, no `toString()`, no saved state, no error text; passed on verbatim (F7).
- "Protected" needs `detect_doh_auth_only == false`; `null` is unknown, never "off".
- `domain/adguard/` doesn't import `data`. AdGuard's wording from `window.LOCALES.en`, key in a comment (D15), except where F1 and F4 show that it is untrue: then ours, with the reason in the comment.

## Review Focus

1. "Deny" is switched on on the website while the page or Home is open: the next read shows it, and Home stops saying "protected". (Task 2)
2. "New password" is answered 200 but the read afterwards fails: the page must not go on showing the old address as valid. (Task 4)
3. The account is switched while the address is visible: it disappears at once and never shows under the other account. (Task 4)
4. The device is moved, removed or becomes this phone's device while the "Deny" question is open: nothing is sent. (Task 4)
5. An answer without `settings`, or `doh_auth_enabled: true` without an address: the group says it couldn't be read, no switch is offered. (Task 4)

## Tasks

One commit each with its CHANGES entry, checked with the tests of its classes; the gate runs before the last commit.

### Task 1 — A row with a switch is a switch for TalkBack

**Files:** `ui/components/SegmentedSettingRows.kt`; `ui/screens/adguard/AdGuardBlocklistsScreen.kt:372`, `AdGuardDevicesScreen.kt:165`; `ui/components/StatsCards.kt:166`, `ui/screens/settings/RewritesSection.kt:190`, `AccessSection.kt:233`, `GenericListScreen.kt:546` (a checkbox row) and `:489` (a tap edits, only the checkbox toggles); test `androidTest/…/SettingRowSemanticsTest.kt`.

**Interfaces, produces:** `SegmentedSettingRow(…, highlighted: Boolean = false, toggle: Role? = null, checked: Boolean = false)`: `highlighted` gives the chosen colour without a word for screen readers; `toggle` is `Role.Switch` or `Role.Checkbox`. `ResourceSettingRow` passes both on. `ToggleSettingRow` keeps its parameters.

- [ ] Failing tests: `rowWithASwitchIsOneSwitch` (`ToggleSettingRow("Safe search", checked = true, …)`: exactly one node with a click action, `Role.Switch`, `ToggleableState.On`, no `Selected`; a click calls `onCheckedChange(false)` once); `switchedOffRowCannotBeToggled` (`enabled = false` → `Disabled`, a click calls nothing); `highlightedRowIsNoChoice` (no `Selected`, not `Role.RadioButton`); `blocklistRowIsACheckbox`.
- [ ] Run them in the scratch copy with Robolectric (CLAUDE.md §12). Expected: the first fails with `RadioButton`.
- [ ] Implement: Material's `SegmentedListItem(checked, onCheckedChange, …)` for a toggle, the role set in the row's own `semantics`; the control inside `trailing` is wrapped in `Modifier.clearAndSetSemantics {}`, so the row is one stop. Constant `selected = true` for looks → `highlighted = true`; so also the parental row (`GenericListScreen.kt:489`) and this phone's row in Devices, where a tap opens something. That parental checkbox stays a stop of its own and gets the item's name.
- [ ] Pictures of all previews before and after: identical.
- [ ] Mutation: leave out `clearAndSetSemantics` → `rowWithASwitchIsOneSwitch` fails (two nodes).
- [ ] CHANGES says that the entry of 2026-12-26 promised too much. Commit "Read rows with a switch as switches".

### Task 2 — Not "protected" when AdGuard doesn't recognise this phone (DE1)

**Files:** `data/adguard/device/AdGuardDeviceModels.kt`, `AdGuardDeviceReads.kt` (`toDevice`), `domain/adguard/AdGuardHome.kt`, `viewmodel/adguard/AdGuardHomeUiState.kt:150`, `AdGuardDeviceViewModel.kt`, `ui/screens/adguard/AdGuardHomeBlock.kt`, `AdGuardDeviceScreen.kt` (`PhoneCard`), `AdGuardDevicesScreen.kt` (`deviceDescription`), `strings.xml`; tests `AdGuardHomeTest`, `AdGuardHomeViewModelTest`, `AdGuardDeviceViewModelTest`, `AdGuardDeviceDetailTest`.

**Interfaces, produces:**
```kotlin
// AdGuardDevice: two more values, null when AdGuard didn't say
val dohPassword: Boolean?        // doh_auth_enabled
val dohPasswordOnly: Boolean?    // detect_doh_auth_only
// AdGuardPhoneStatus: DohPasswordOnly, after UnknownDevice; blocksNothing == true
fun adGuardPhoneStatus(use, privateDnsOn, accountOn, serverOn, deviceOn, deviceDohPasswordOnly: Boolean?): AdGuardPhoneStatus
suspend fun AdGuardApi.setDohPasswordOnly(id: String, only: Boolean): ApiResult<Unit>   // PUT {"detect_doh_auth_only":…}
// AdGuardDeviceViewModel: fun allowOtherProtocols()
```
- [ ] Failing tests, rule: all switches on and `true` → `DohPasswordOnly`; `true` and the account off → `DohPasswordOnly` (nothing else counts while the phone isn't recognised); `null` and all on → `Connected`, not `Protected`; `false` and all on → `Protected`; another provider or Private DNS off → as today.
- [ ] Failing tests, reading: `settings` with `true`, `false`, missing, `settings: null`; both `GET devices/{id}` and `GET v2/devices`.
- [ ] Failing tests, ViewModels: Home with this phone's device denied → `DohPasswordOnly`, headline changes; another device denied → nothing changes; review focus 1 (second read differs). Device page: `isProtected` is `false` for this phone, unchanged for other devices; `useOnThisPhone()` writes no Private DNS while the device denies; `allowOtherProtocols()` sends exactly `{"detect_doh_auth_only":false}`, reads again, and the read wins over the 200.
- [ ] Home's card: the text of "Screen" and the way to the Devices page (`AdGuardHomeActions.onOpenDevices`, built); the device's page has the button "Allow other protocols" in the phone's card, also where "Use on this phone" stands otherwise.
- [ ] Previews: Home and device page in that state, light and dark.
- [ ] Mutations: `null` counted as `false`; the new status after `AccountOff`.
- [ ] Commit "Fix: a phone AdGuard doesn't recognise was called protected".

### Task 3 — Numbers and protocol

**Files:** `viewmodel/adguard/AdGuardDevicesViewModel.kt`, `AdGuardDeviceViewModel.kt`, `ui/screens/adguard/AdGuardDevicesScreen.kt`, `AdGuardDeviceScreen.kt`, `data/adguard/logs/AdGuardLogReads.kt`, `SettingsTabRouter.kt`, `strings.xml`; their tests.

**Interfaces:** consumes `deviceCounts(span): ApiResult<Map<String, AdGuardCounts>>`, `AdGuardSpanMenu(span, onSpan)`, `AdGuardLogsViewModel.show(filter)`. Produces:
```kotlin
// AdGuardDevicesUiState: span: AdGuardStatsSpan = Hours24, counts: Map<String, AdGuardCounts>?, outdated: Boolean; fun setSpan(span)
/** The protocol of the device's newest request in 90 days, as AdGuard names it ("DOT"); null: none. */
suspend fun AdGuardApi.lastProtocol(deviceId: String): ApiResult<String?>
fun adGuardProtocolName(apiValue: String?): AdGuardProtocolName?   // DoT, DoH, DoQ, DoH3, DNSCrypt, Plain; unknown → null
```
- [ ] MockWebServer: `GET oapi/v1/query_log` with this device, `limit=1`, `LAST_DAYS_90`; empty list → `null`; 401, 403, malformed, offline.
- [ ] Failing tests: devices, activity and counts start together; a failed count leaves rows without numbers, not with zeros; a device without a row has 0 only when the read worked; a slow answer of the previous period is dropped; an unknown protocol shows no row.
- [ ] A tap on "Requests" sets the Logs filter first (this device, last 24 hours), then the tab (CLAUDE.md §9 "From one tab to another"); as many requests as counted.
- [ ] Previews: numbers, none, offline. Commit "AdGuard devices: requests, blocked and protocol".

### Task 4 — DNS-over-HTTPS with a password (DE2)

**Files:** create `data/adguard/device/AdGuardSecretAddress.kt`, `data/adguard/device/AdGuardDohPasswordCalls.kt`, `ui/screens/adguard/AdGuardDohPasswordGroup.kt`; modify `data/adguard/api/AdGuardApi.kt`, `AdGuardDeviceDetailCalls.kt`, `viewmodel/adguard/AdGuardDeviceViewModel.kt`, `strings.xml`; their tests.

**Interfaces, consumes:** Task 2's `dohPassword`, `dohPasswordOnly`, `setDohPasswordOnly`. **Produces:**
```kotlin
/** An address with a password in it. Printing it never shows it (AG-21). */
class AdGuardSecretAddress(private val value: String) { fun reveal(): String = value; override fun toString() = "AdGuardSecretAddress(****)" }   // equals and hashCode by value
// AdGuardDeviceDetail: val dohWithPassword: AdGuardSecretAddress?   (https, with a user name; anything else → null)
suspend fun AdGuardApi.enableDohPassword(id: String): ApiResult<Unit>    // POST   oapi/v1/devices/{id}/doh_password
suspend fun AdGuardApi.disableDohPassword(id: String): ApiResult<Unit>   // DELETE oapi/v1/devices/{id}/doh_password
suspend fun AdGuardApi.resetDohPassword(id: String): ApiResult<Unit>     // PUT    oapi/v1/devices/{id}/doh_password/reset
enum class AdGuardDohQuestion { DenyOthers, NewPassword }
// AdGuardDeviceViewModel: setDohPassword(on), askDenyOthers(), askNewPassword(), confirmDoh(), dismissDoh(); state: dohQuestion, AdGuardDeviceAction.Doh
```
- [ ] MockWebServer: the three calls with exact method, path and empty body; 400, 401, 403, 404, empty answer, offline; `dns_over_https_with_auth_url` with `%25` arrives unchanged; `AdGuardDeviceDetail(...).toString()` and the UI state's contain neither user name nor password.
- [ ] Failing tests, ViewModel: on → re-read shows the address; off → "deny" is off too, no question; new password → question, then the new address shows; answered 200 but the same address in the read → failed; review focus 2: the address is dropped and "couldn't be checked" is said; 3; 4; 5.
- [ ] Failing tests, "deny": offered only with a password; for this phone's device it can't be switched on and the row says why; off works without a question everywhere; 400 → the read decides.
- [ ] The group isn't shown for a device added by a link (F6).
- [ ] Copy: `ClipData` with `EXTRA_IS_SENSITIVE`; share: `ACTION_SEND`, plain text. "Show address" uses `remember`, gone after leaving the page or an account switch.
- [ ] TalkBack: the hidden address isn't read out; both questions scroll at 200 % font (`BaseDialog`).
- [ ] Previews, light and dark: off, on, shown, deny on, this phone, both questions, failed.
- [ ] Mutations: `toString` prints the value; the read after "new password" ignored; "deny" allowed for this phone.
- [ ] Commit "AdGuard device: DNS-over-HTTPS with a password".

### Task 5 — Set up this device (DE5)

**Files:** create `ui/screens/adguard/AdGuardSetUpSheet.kt`, `domain/adguard/AdGuardSetUp.kt`; modify `AdGuardApi.kt` (`GET oapi/v1/devices/{id}/doh.mobileconfig`), `AdGuardDeviceScreen.kt`, `strings.xml`; their tests.

**Interfaces, produces:**
```kotlin
enum class AdGuardSetUpWay { PrivateDnsHostname, DohAddress, DotAddress, AppleProfile, PlainAddresses }
/** Which ways suit a device type, the best first. [dohPasswordOnly]: only the address with the password is left, so an empty list. */
fun setUpWays(type: AdGuardLinkDeviceType, dohPasswordOnly: Boolean): List<AdGuardSetUpWay>
suspend fun AdGuardApi.appleProfile(id: String): ApiResult<ByteArray>
```
- [ ] Failing tests: Android → hostname first; iPhone and Mac → profile first; Windows, Linux → DoH; router → DoT, then plain addresses; TV, console → plain addresses; "deny" on → empty, for every type, and the sheet says to use the address with the password (F8).
- [ ] MockWebServer: the profile's bytes arrive unchanged; an answer over 1 MB or empty → failed; 401, 404, offline.
- [ ] Sheet: two or three steps per way, copy and share; "Save profile" through `ActivityResultContracts.CreateDocument("application/x-apple-aspen-config")`; cancelled → nothing happens; writing off the main thread; a write error is said.
- [ ] A line leads to the built link generator ("Add a device without its page"), dimmed while `linkState` isn't `Ready`.
- [ ] Previews: Android, iPhone, router, "deny" on. Commit "AdGuard device: how to set it up elsewhere".

### Task 6 — Check and documents

- [ ] Live through the app's own code, password and API key, on a device made for it: password on, new, deny, allow, off; after each a DNS request at the normal, the password and a control address for 20 s; numbers and protocol against the website. Put back in a `finally`, account compared, token and key checked (401).
- [ ] Own review of the diff (CLAUDE.md §4 step 4, §11), then the **gate** from a clean build; release APK size.
- [ ] `docs/phone-test.md`: section W (device extras): with "Deny" switched on on the website, does this phone go offline or unfiltered? TalkBack on a switch row. A saved profile on an iPhone, if there is one.
- [ ] CHANGES, PROJECT.md, inventory §3.14 and §7, plan §0.17, handoff.

## Not in this slice

Setup ID (8.9b), Assign and Unlink of dedicated IPv4 (C7), linked IP and DDNS, clear a device's log and statistics (C4), sending a profile by e-mail and AdGuard's download link (private calls that create something; the saved file does the same), QR codes (would need a library).
