# AdGuard Slice 8.8: Servers — implementation plan

> **For agentic workers:** superpowers:executing-plans (inline, no subagents: CLAUDE.md §3). Tests first per task; the gate once, after the implementation (owner). Before Task 4:
> `ui-consistency:finding-patterns` for Servers and Devices, then `ui-consistency:implementing` / `verifying`.
>
> **Status: written 2026-12-25. SV1–SV4: yes to all, build it (owner, 2026-12-25).**

> **Built 2026-12-25.** Found and changed while building:
> - **The live check overturned the way of deleting.** Devices that AdGuard moves itself are unfiltered from about 15 s on, while its API calls them protected (F1 says "follow the default server": wrong). So the app moves them first with the official call, checks that none is left, and only then deletes. SV2 therefore needs no private call and
>   works with an API key too. My first measurements had missed it: they compared the moved device only with a rule the default server doesn't have, so "open" looked right. The control must be asked for the **same name**.
> - `serverMoveRisk` became `movingCutsOff`, yes or no; the warning stands in the "Server" dialog and its button says "Move anyway".
> - `chosenServerAfter` compares id **and** name, so a rename during a read isn't undone; the result is stored with a compare-and-set (`replaceProfile`).
> - The account page reads again when it is opened again: it would have gone on saying "1 of 2 servers".
> - The pictures showed two sentences that contradicted each other, arrows on rows that can't be opened, and that the "Create server" button had no name for TalkBack.
> - An independent review (Sonnet, owner's request) found four real holes, all fixed with a test that fails without the fix: a link device connecting while the question is open, an old device list after a failure, devices moved before a failure that nobody mentioned, a message lost when a read is interrupted. Left: a server's link typed into Android's settings isn't
>   recognised as "this phone" (the app-wide rule `adGuardPhoneDeviceUse`).
> - Not done: search (S5).

**Goal:** an AdGuard user creates, renames and deletes servers on the phone, sees each server's numbers, and before deleting one learns what really happens to its devices, this phone first.

**Architecture:** the Servers page gets a ViewModel of its own (`AdGuardServersViewModel`); today it borrows the account page's. What a deletion does to each device is decided by a pure function from one fresh read. Every write is followed by a read of the server list, and the list decides.

**Tech stack:** what is there. No new library, no new host. One private call (`DELETE /api/v1/dns_servers/{id}?to_dns_server_id=`), only with SV2.

**Spec:** screens design §7.4 (corrected with this plan); AdGuard plan §0.17 row B3 and the fourteenth review; rules for every slice: its §0.15; facts: `docs/API.md` §3.5 "Servers, measured".

## What was checked, and what it changed

Throwaway account, six servers and their devices made for this and deleted again, real DNS requests over DoH, the website used signed in with every write aborted [live 2026-12-25]. Afterwards the account compared equal to the copy made before.

| # | The plan said | Measured | So |
|---|---|---|---|
| F1 | "Deleting moves the devices to the default server" (spec, website, our notes) | **Only those that were added by hand. A device that added itself with a link is deleted**, every time (six devices on five servers), by the official call and by the website's own. Its link then answers **unfiltered, without an error**: `mask.icloud.com` was open there and NXDOMAIN on a device of the same default server | The question names these devices and says so. The most important sentence of this slice |
| F2 | — | **Such a device can't be saved first:** moving it → 400 "Can't change DNS server for auto devices"; its type can't be changed either; its name can. The built device page offers both | Task 1 |
| F3 | — | The official API has no field for it (private: `auto_device`), but its addresses differ: `tls://adr-<serverId>-tv.d.adguard-dns.com` instead of `tls://<deviceId>.…` | Recognised by that, with an API key too |
| F4 | "Private DNS on this phone will stop working" (built, "Remove device") | **Wrong over DoH:** about 17 s after a device was removed its address answers **unfiltered, without an error**. A device with a link was back in the list at once, while "Connect devices automatically" was on | Task 1 corrects the text |
| F5 | Delete → default server | The website lets you **choose** the server: "Move devices to this server", private `DELETE dns_servers/{id}?to_dns_server_id=…`. The official call has no such choice | SV2 |
| F6 | — | A deleted server's log and statistics answer **200 and empty**, not 404; its devices' requests move with them, those of deleted devices leave the per-device numbers | A chosen server that is gone looks like "no requests" in Logs and Stats: Task 5 |
| F7 | Name 1–64, spaces dropped after the check | Counted in UTF-16 units (33 emoji → 400), like `adGuardDeviceNameError` counts. A tab is stored as an empty name, a line break stays in the name, `{}` and `{"name":null}` answer 200 and change nothing. The default server can be renamed | Same rule as for devices; line breaks become spaces |
| F8 | — | An API key can create, rename and delete. At the limit: 400 `RESOURCE_REACHED_LIMIT`. Gone already: 404 on read, rename and delete | 404 on delete counts as done |
| F9 | Numbers from the private `dns_servers/detailed` | Not needed (V2): `stats/devices` added up by server, as on Home. The website's page adds a period menu | `deviceCounts`, `countsByServer`, Home's period menu |

**Not measured:** everything over DNS-over-TLS, which is what Android uses (port 853 is closed here): F1 and F4 for a phone are for the phone test. Deleting the default server was not tried (the spec forbids it; the app never offers it). A target other than the default server: the test account has room for two servers only.

## Approaches

| | Where the actions live | Trade-off |
|---|---|---|
| **1 (chosen)** | On **Settings → Server**: "Create server" button below, a menu (⋮) per row with Rename and Delete | The approved design; all servers in one place; two taps |
| 2 | As on the website: name and "Delete server" on the server's settings page | One must first *configure* a server to delete it, then the app has to leave it again |
| 3 | A page per server | Room for later actions (C4), but today it would hold two rows |

## Decisions for the owner

| # | Question | Recommendation |
|---|---|---|
| **SV1** | Build the page as below? | **yes** |
| **SV2** | "Move devices to …" as on the website, when there are at least two other servers? It needs the private call, so only with an e-mail sign-in; with an API key the devices go to the default server, and the dialog says so. It can't be tried live with the test account's two servers beyond "to the default one" | **yes** (D23). Small: one row in the dialog. If AdGuard refuses the call, the app deletes nothing and never falls back to the official call, which would send the devices somewhere else |
| **SV3** | If the server being configured is gone (deleted here, on the website or on another phone): configure the default server and say so? | **yes.** Today Logs and Stats just look empty (F6) |
| **SV4** | Correct the built device page first (F2, F4), as a commit of its own? | **yes.** It says something untrue about this phone's protection today |

## Session's choices (change any)

| # | Choice | Why |
|---|---|---|
| S1 | A new server isn't configured by itself; the message offers "Configure" | otherwise Stats and Logs would suddenly be empty |
| S2 | "Delete server" can only be confirmed after a fresh read of servers and devices worked | F1 can't be said from an old list |
| S3 | No undo for deleting | settings, rules and link devices can't be brought back |
| S4 | At the plan's limit the button stays and explains the limit instead of opening the dialog | the website does the same; a missing button explains nothing |
| S5 | No search field yet | the website has one; plans with many servers are Team plans (C7). Noted for the parity check 12a |
| S6 | An empty server name is shown as the server's id, as today | F7 |

## Screen

```text
 ← Servers
   Choose the server to configure. This doesn't change this phone's Private DNS.
 [ Last 24 hours                                        ▾ ]        as on Home
 ┌ (●) Default                                          ⋮ ┐       default: only Rename
 │     Default server · 2 devices                         │
 │     2,412 requests · 17 blocked                        │
 ├ ( ) Kids                                             ⋮ ┤       Rename · Delete server
 │     1 device                                           │
 └     120 requests · 31 blocked                          ┘
 Servers: 2 of 2
                                          [ + Create server ]      servers_create

 Delete server?                                                    server_settings_delete_server_title
 The server Kids will be deleted along with its settings,          server_settings_delete_server_info, first sentence
 user rules, and blocklists.
 1 device moves to Default and follows its rules: Tablet.          ours (F1)
 1 device was added by a link and is deleted with the server:      ours (F1)
 Living Room TV. Its link keeps working, but without any
 filtering. Set it up again first.
 This phone is one of them. It would be online without             ours, only when true
 any filtering.
 Move devices to this server   (●) Default  ( ) Office             server_settings_select_label (SV2)
                                   [ Cancel ]  [ Delete ]
```

More than three devices of a kind: the first three names, then "and 4 more". At the limit: "You are out of server limit." / "Upgrade your plan to create more servers for your needs." (`limit_server_title`, `limit_server_text`).

**Better than the website, on purpose:** it doesn't promise that every device is moved; it names the devices; it warns for this phone.

## Global constraints

- The list read after a write decides, never the status code (F7: `{}` answers 200). A result that can't be read is "couldn't be checked", not "done".
- One write at a time on this page; deleting holds the server's lock (`AdGuardServerWrites`), so no settings change is on its way to a server being deleted.
- Never delete the default server, nor one whose `default` flag is unknown.
- Nothing here writes Private DNS. `domain/adguard/` doesn't import `data`. No names or ids in logs.
- AdGuard's wording from `window.LOCALES.en`, key in a comment (D15).

## Review focus

1. A list read that started **before** a server was created and chosen arrives after it: the new server must not be taken for "gone". (Tasks 2, 5)
2. The deletion's answer is lost on the way and the server is gone in the re-read: reported as deleted, not as failed. (Task 3)
3. The server was deleted on the website while the question was open: AdGuard answers 404, the page says it is deleted, and nothing fails. (Task 3)
4. Account switched while a dialog is open or a write runs: the dialog closes, nothing is sent to or shown for the other account. (Task 3)
5. This phone's device moves to a server whose Access settings or user rules refuse it or AdGuard: the same question as on those pages comes first. (Tasks 1, 3)

## Tasks

One commit each with its CHANGES entry, checked with the tests of its classes; the gate runs before the last commit.

### Task 1 — The device page says what is true (SV4)
**Files:** `domain/adguard/AdGuardAdvanced.kt`, `data/adguard/device/AdGuardDeviceModels.kt`, `viewmodel/adguard/AdGuardDeviceViewModel.kt`, `ui/screens/adguard/AdGuardDeviceScreen.kt`, `AdGuardDevicesScreen.kt`, `strings.xml`, tests.
```kotlin
/** Whether [privateDnsHost] is a link's (`<type>-<serverId>-<name>.…`), not a device's own (`<id>.…`). */
fun isLinkHost(privateDnsHost: String?, serverId: String?): Boolean
// AdGuardDevice: val addedByLink: Boolean get() = isLinkHost(privateDnsHost?.ascii, serverId)

enum class AdGuardServerMoveRisk { Access, UserRules }
/** What a phone that moves from one server to another could be cut off by; `null`: nothing new. Built on `accessRisk` and `userRulesCutOff`. */
fun serverMoveRisk(from: AdGuardServerGate, to: AdGuardServerGate, apiHost: String): AdGuardServerMoveRisk?
data class AdGuardServerGate(val access: AdGuardAccessState, val rulesOn: Boolean, val rules: List<String>)
```
- [ ] Failing tests, link host: `adr-45295d9c-tv.d.adguard-dns.com` with server `45295d9c` → true; all nine type codes; `d1f8a114.d.adguard-dns.com`, another server's id, an unknown type code, `null` → false; upper case → true.
- [ ] Failing tests, move risk: the target disallows everybody → `Access`; the old server did so already → `null`; a rule `||adguard-dns.io^` only on the target → `UserRules`; Access switched off on the target → `null`.
- [ ] Failing tests, ViewModel: `startEdit(Type)` and `startEdit(Server)` do nothing for a link device, `startEdit(Name)` works; moving this phone's device reads both servers' settings and asks on a risk; another device moves without a question; settings unreadable → asks too.
- [ ] Page: both rows dimmed with "AdGuard doesn't allow this for a device that was added by a link."; the Devices list says "Added by a link".
- [ ] "Remove device" for this phone: "This phone uses this device. It may stay online without any filtering until you choose another device or provider." For a link device while the server adds devices: "It comes back with its next request while Connect devices automatically is on."
- [ ] Mutations: the server id not compared; the risk taken from the target alone.

### Task 2 — Rules (domain, no UI)
**Files:** create `domain/adguard/AdGuardServers.kt` and its test; `adGuardDeviceNameError` moves there as `adGuardNameError` (**own commit**, no change in behaviour).
```kotlin
/** What was typed as AdGuard will store it: line breaks and tabs become spaces, ends trimmed. */
fun cleanAdGuardName(typed: String): String

data class AdGuardDeviceFate(val name: String, val isThisPhone: Boolean)
/** What deleting a server does to its devices. */
data class AdGuardServerDeletion(val moved: List<AdGuardDeviceFate>, val lost: List<AdGuardDeviceFate>)
{ val phone: AdGuardPhoneFate }              // NotHere, Moves, Lost
data class AdGuardServerDevice(val name: String, val host: String?, val serverId: String?)
fun serverDeletion(serverId: String, devices: List<AdGuardServerDevice>, phoneHost: String?): AdGuardServerDeletion

sealed interface AdGuardChosenServer { data object Keep; data class Renamed(val name: String); data class Gone(val fallbackId: String, val fallbackName: String) }
/** [chosenAtStart]: the choice when the read began; another one now means the list is too old to judge it. */
fun chosenServerAfter(chosenAtStart: String?, chosenNow: String?, nameNow: String?, servers: List<AdGuardServerName>): AdGuardChosenServer
data class AdGuardServerName(val id: String, val name: String, val isDefault: Boolean)
```
- [ ] Failing tests, names: `a\nb` → `a b`; `\t`, `\u00a0`, `   ` → `Required`; 64 characters ok, 65 not; 32 emoji ok, 33 not.
- [ ] Failing tests, deletion: a mix of both kinds; a device of another server ignored; the phone by hostname without case; the phone on a link device → `Lost`; phone on another provider (`phoneHost = null`) → `NotHere`; a device without a host counts as moved, never as "lost".
- [ ] Failing tests, chosen server: same name → `Keep`; new name → `Renamed`; missing → `Gone` with the default server; missing but chosen after the read began → `Keep` (review focus 1); empty list or no default in it → `Keep`.
- [ ] Mutations: `chosenAtStart` ignored; a link device counted as moved.

### Task 3 — Calls and ViewModel
**Files:** create `data/adguard/account/AdGuardServerCalls.kt`, `viewmodel/adguard/AdGuardServersViewModel.kt` with its state and tests; `AdGuardWebApi.kt` (SV2); `AdGuardAccountViewModel.kt` loses `servers` and `selectServer` (**own commit** first: move, no change in behaviour).
```kotlin
interface AdGuardServersCalls {
    suspend fun servers(account: AccountId): ApiResult<List<AdGuardServer>>
    suspend fun devices(account: AccountId): ApiResult<List<AdGuardDevice>>
    suspend fun counts(account: AccountId, span: AdGuardStatsSpan): ApiResult<Map<String, AdGuardCounts>>
    suspend fun usage(account: AccountId): ApiResult<AdGuardUsage?>
    suspend fun gate(account: AccountId, serverId: String): ApiResult<AdGuardServerGate?>
    suspend fun create(account: AccountId, name: String): ApiResult<AdGuardServer>
    suspend fun rename(account: AccountId, serverId: String, name: String): ApiResult<Unit>
    /** [moveTo] `null`: the official call, devices go to the default server. */
    suspend fun delete(account: AccountId, serverId: String, moveTo: String?): ApiResult<Unit>
}
// AdGuardServersViewModel: open(), refresh(), setSpan(span), select(server), startCreating(), startRenaming(server), setName(text),
//   confirmName(), askDelete(server), setMoveTo(serverId), confirmDelete(), dismiss(), configureCreated(), consumeNotice()
```
- [ ] MockWebServer: `POST oapi/v1/dns_servers` `{"name":"Kids"}`; `PUT …/{id}` `{"name":…}`; `DELETE oapi/v1/dns_servers/{id}`; `DELETE api/v1/dns_servers/{id}?to_dns_server_id=…`; 400 `RESOURCE_REACHED_LIMIT`, 401, 403, 404, malformed, empty, offline.
- [ ] Failing tests, reading: servers, devices, counts and usage start together, once per account; no numbers → rows without numbers, not zeros; a slow answer of the previous period is dropped.
- [ ] Failing tests, create: re-read shows it → `Created`, not configured, "Configure" does it; the answer lost but the re-read has a new id with that name → `Created`; never sent → failed, text kept in the dialog; at the limit → the explanation, nothing sent.
- [ ] Failing tests, rename: the configured server's name changes in the account too; the same name sends nothing; 200 but the old name in the re-read → failed.
- [ ] Failing tests, delete: read first, "Delete" disabled until then, a failed read offers "Try again"; review focus 2, 3, 4; 404 → done; refused and still there → failed, everything as before; the configured server → `moveTo` or the default is configured; the private call refused → nothing else is sent.
- [ ] Failing test, this phone: it moves and `serverMoveRisk` isn't `null`, or the target's settings can't be read → one more line in the question, naming the way back (as in Access settings).
- [ ] Mutations: trusting the 200; the official call as fallback after a refused private one; the default server deletable; the account check after the answer.

### Task 4 — Page and dialogs
**Files:** create `ui/screens/adguard/AdGuardServersScreen.kt`, `AdGuardServerDialogs.kt`; `AdGuardAccountScreens.kt` loses the servers part; `SettingsTabRouter.kt`, `strings.xml` (plurals for devices and requests).
- [ ] Patterns first. Row menu: 48 dp, `contentDescription` "Actions for Kids"; the radio row stays one TalkBack stop, the menu a second. The button's icon gets a name for TalkBack (the known gap of the other three "Add" buttons stays with 12c).
- [ ] The delete dialog scrolls with a 200 % font and three warnings; "Lost" devices and this phone stand above the choice of a server.
- [ ] Typed text survives rotation; dialogs close when the account changes.
- [ ] Previews, light and dark: two servers, one server at the limit, no numbers, offline, API key; dialogs: create with an error, rename, delete with nothing / moved / lost / this phone / a choice / reading / failed read.
- [ ] Rendered in a throwaway copy (CLAUDE.md §12) with taps: create, configure, rename, delete the configured server, Cancel.

### Task 5 — A chosen server that is gone or renamed (SV3)
**Files:** `AdGuardServersViewModel.kt`, `AdGuardHomeViewModel.kt` and tests; one function next to `AccountRepository.setProfile`'s callers, used by both.
- [ ] Failing tests: after a **successful** read of the list, `chosenServerAfter` decides: `Renamed` stores the name; `Gone` configures the default server and one message says "The server you were configuring was deleted. DNS Hub now shows Default."; a failed read changes nothing; review focus 1 with a delayed answer, on Home and on Servers.
- [ ] Stats and Logs start again with the new server (they already do when the key changes; one test each).

### Task 6 — Check and documents
- [ ] Live through the app's own code on servers made for it, password and API key: create, rename, delete with one device of each kind; `mask.icloud.com` asked at both addresses before and after, with a device on `Default` as control (polled for 20 s); the private call with the default server as target. Put back in a `finally`, account compared, tokens and keys checked (401).
- [ ] Own review of the diff (CLAUDE.md §4 step 4, §11), then the **gate** from a clean build; release APK size.
- [ ] `docs/phone-test.md`: section U (Servers), and what only a phone shows: this phone as a device added by a link, its server deleted: does Android stay online unfiltered (F1, F4)? CHANGES, PROJECT.md, inventory §3.6 and §7, plan §0.17, handoff.

## Not in this slice

Export, import, reset, clear statistics and logs, remove all devices (C4; F1 and F4 apply there too); a custom server's settings at creation (the API allows it, the website doesn't offer it); a Logs or Stats filter that names a deleted server keeps its chip and shows nothing until it is removed; search (S5).
