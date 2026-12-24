# AdGuard Slice 6.1: Home, reading — implementation plan

> **For agentic workers:** superpowers:executing-plans (inline, no subagents: CLAUDE.md §3). Tests first per task; the gate once, after the
> implementation (owner). Before Task 1: `ui-consistency:finding-patterns` for Home, the Stats tab and the account page, then
> `ui-consistency:implementing` / `verifying`.
>
> **Status: written 2026-12-24. H1, H2 and H3: yes, build it (owner, 2026-12-24).**
>
> **Built 2026-12-24.** Found and changed while building:
> - **G1 is wrong for "Last hour":** with traffic between one and two hours old the website said 44 requests and the servers added up to 46. In that period both numbers are official now ("Requests since 1:00 AM"),
>   without the comparison.
> - Home reads again after **a visit to Settings**, not only after five minutes (S3): there a device or its protection can change, and a kept "protected" would be wrong. Also when the app comes back.
> - Reading again on its own shows nothing; only pulling down shows the indicator.
> - All first answers appear together, with one spinner: placeholders weren't needed.
> - Sideways the switch covered the texts [rendered], in ADNS too: it has a largest size now.
> - Dashboard-only mode also says when protection is off for the whole account. The tab choice no longer starts over with the first tab, or switching accounts there would leave Settings.
> - "Protected" and "This phone uses …" have no button, the usage card isn't a link: nothing has to be done there.
> - The status stands above the account's name, right under the switch: below it the tab bar would have covered it [rendered].
> - A second, independent review (Sonnet, owner's request) found no critical defect; five points fixed, each with a test that failed first or a render (CHANGES). Two were about the promise itself: a known "off" was
>   forgotten when the next read failed, and "protected" could come from a fresh account switch beside an old device list.
> - The planned "unknown device → read the devices once more" isn't there: a visit to Settings, the only place in the app where that changes, reads everything again.
> - In "Last hour" Home and Stats differ a little (whole clock hours here, sixty minutes there); Home's title says since when it counts.

**Goal:** Home tells an AdGuard user whether this phone is really protected, and shows what the website's Home shows: usage, blocked requests with the
change against the period before, and every server with its numbers.

**Architecture:** ADNS's Home stays as the top of a page that can scroll; an AdGuard account adds a block below it. Small reads run at the same time and
fail one by one. What the phone's status is, and what may be claimed, is one pure function.

**Tech stack:** what is there. No new library, no new host. One new private path, `GET /api/v1/stats/dashboard` (in the snapshot already).

**Spec:** `docs/superpowers/specs/2026-12-01-adguard-screens-design.md` §7.3; inventory §3.1; rules for every slice: AdGuard plan §0.15.

## What was checked, and what it changed

Throwaway account and the website's Home, signed in [live 2026-12-24]. Facts: `docs/API.md` §3.3 "Home, measured".

| # | The plan said | Measured | So |
|---|---|---|---|
| G1 | Numbers per server need the private `dashboard/dns_servers` | Official `stats/devices` added up by server gives **the same numbers in all five periods**. The private answer is 22 KB for two servers and carries device passwords and bind links | The private call is **not used**. API keys get the numbers too |
| G2 | The website's Home has a protection switch (6.2) | With the **account** switch off, the official API still says `protection_enabled: true` for every server and device. Only the private `account/settings` knows | 6.1 must **read** it, or Home says "protected" while nothing is blocked. An API key can't know: no claim there |
| G3 | "Change against the previous period" beside the requests | The website compares **blocked** with blocked (175 after 163: + 7 %) and companies with companies. Requests rose by 41 % in the same week and it doesn't say so | The number stands at the blocked count, in words |
| G4 | — | The period before is often 0 (24 hours and 30 days here). The website then shows nothing; also when now is 0 or both are equal | Same rule |
| G5 | "Protected" / "Not protected" as headline (§2.3) | Can't be known with an API key (G2), and Home serves NextDNS and public servers too | H2 |
| G6 | Card hidden when the phone doesn't use AdGuard | After set-up the phone uses **public** AdGuard DNS until a device is put on it (PROJECT.md §10), and Home says nothing | The status line says so and leads to Devices |
| G7 | — | **Dashboard-only mode has no Home tab**: those users would never see usage or the server overview | H1 |
| G8 | — | `HomeScreen` is a fixed, centred `Column` without scrolling [src]: anything below it, a big font or landscape is cut off | Task 1 |
| G9 | — | Home opens at every start, often only to flip the switch. The Stats rule (read again at each opening) would send seven requests each time | S3: kept for five minutes |
| G10 | — | `AdGuardServer.protectionEnabled` turns a missing answer into "off" [src] | `Boolean?`: unknown is not off |

## Decisions for the owner

| # | Question | Recommendation |
|---|---|---|
| **H1** | Give dashboard-only users with an AdGuard account a Home tab too, without the Private DNS part? | **yes**: otherwise a page of the website is missing for them (D22). It becomes their first tab. Task 6, can be left out |
| **H2** | Headline: keep "Goooodbye, Ads!", and replace it by "Protection is disabled" only when AdGuard is known to block nothing for this phone? D12 wanted "Protected" / "Not protected" for everyone | **yes**: smaller, and never claims what the app can't know |
| **H3** | The numbers on Home are the **whole account's**, as on the website; Stats and Logs keep starting with the configured server | **yes**: the change exists only for the account. A tap opens Stats with "All servers", so both show the same number |

## Session's choices (change any)

| # | Choice | Why |
|---|---|---|
| S1 | The block is about the **active** account, never another one the phone may use | as Stats and Logs; asking every account would cost requests |
| S2 | Status order: other provider → Private DNS off → unknown device → account off → device off → server off → protected | the first is what the user must fix first. The website forgets "server off" |
| S3 | Read when Home appears if the answers are older than 5 minutes or of another account; pull to refresh any time. Changing the period reads two calls, not all | battery; no polling |
| S4 | Usage: Requests, Devices, Servers; the other limits stay on the account page. No "this month": the count fits the calendar month but isn't documented | as the website |
| S5 | Per server: "Statistics", "n blocked", "Settings". "Settings" makes it the configured server and opens Settings | the website's links; pages always speak about the configured server |
| S6 | No device rows on Home | decided before (design Q5) |
| S7 | "Enable protection" isn't offered yet; the line says where to switch | writing is 6.2 |

## Screen

```text
 Goooodbye, Ads!                          (H2: "Protection is disabled" when known)
 Private DNS  Running            ⚙
 Server  2ab…d.adguard-dns.com   ✎        unchanged, for every account
 Uptime  00:05:23
            [ big switch ]
 ─ AdGuard DNS · me@example.org ────────   (peeks in at the bottom: the page scrolls)
 ✓ Pixel 9 is protected through Main                        → device page
 Usage                                                       → account page
   Requests 14,527 of 300,000  ~~~~
   Devices 2 of 5 · Servers 2 of 2
 [Last 7 days ▾]
 ┌ Requests, last 7 days ─────────────┐   → Stats, all servers, same period
 │ 6,705                               │
 │ ( 175 (3%) blocked )                │   → Logs, Blocked, all servers, same period
 │ 7% more blocked than the 7 days before
 │ ~~~~ line ~~~~            26 companies
 └─────────────────────────────────────┘
 DNS servers
 ┌ Main                                ┐
 │ Blocked 5 of 1,090 requests · 1 device
 │ (5 blocked)  (Statistics)  (Settings)
 └ Kids … Protection is disabled       ┘
```

**Status lines** (AdGuard's wording with its key; ours marked)

| `AdGuardPhoneStatus` | Text | Leads to |
|---|---|---|
| `OtherProvider` | "This phone doesn't use this account. Connect it with one of its devices." (ours) | Devices |
| `PrivateDnsOff` | "Private DNS is off. Switch it on above." (ours) | — |
| `UnknownDevice` | "Your current DNS configuration points to a non-existing device." (`dns_non_existing_device`) + "Or to a device of another account." (ours) | Devices |
| `AccountOff` | "No devices are protected — protection is disabled globally" (`dns_disabled_globally`) | the website's Home |
| `DeviceOff` | "Protection is disabled for this device" (`dns_disabled_for_current_device`) | the device's page |
| `ServerOff` | "Protection is disabled on the server <name>" (ours) | the website's Home |
| `Protected` | "Your device <d> is protected through <s> server" (`dns_is_using`) | the device's page |
| `Connected` | "This phone uses the device <d> on the server <s>" (ours: API key, or an answer is missing) | the device's page |

No device at all in the account: "Welcome to AdGuard DNS! Connect your first device to start using the service" (`dns_is_unused`) → Devices.
Every status has an icon and words, never colour alone.

## Global constraints

- Opening Home sends only GETs, at most 7 (password: `stats/dashboard`, `account/settings`, `account/limits`, `account/license`, `v2/dns_servers`,
  `v2/devices`, `stats/devices`) or 6 (API key: `stats/time` for the first, no `account/settings`). None for a NextDNS account or none.
- Every read names its account; a late answer for another account or period is dropped (CLAUDE.md §8).
- The top (headline, switch) never waits for, moves with, or is hidden by an answer from the network.
- NextDNS accounts and phones without an account see Home as today, except that it can scroll.
- No DTO field for passwords, bind links or icons. Counters are `Long`. Texts in `strings.xml` with the website's key in a comment.

## Review focus

1. Offline start: the switch works at once; the block shows one error with Retry, not five. (Task 3)
2. The device list fails while the servers load: no status is claimed, and servers show no numbers instead of zeros. (Tasks 2, 3)
3. Account changed on another tab, then Home: never the old account's numbers, not even for a moment. (Task 3)
4. A device put on the phone or renamed in Settings, then back to Home within 5 minutes: the status is right. (Task 3)
5. More than 10 servers, or more than 100 devices: complete sums, not the first page's. (Task 2)

## Tasks

One commit each with its CHANGES entry, checked with the tests of its classes; the gate runs before the last commit.

### Task 1 — Home can scroll (nothing else changes)
**Files:** `ui/screens/HomeScreen.kt`, `MainActivity.kt`; test: rendered in the throwaway copy (CLAUDE.md §12).
**Produces:** `HomeScreen(…, scrollState: LazyListState, onScrollVisibilityChange: (Boolean) -> Unit, belowSwitch: (LazyListScope.() -> Unit)? = null)`.
- [ ] Render today's Home first: normal, 200 % font, landscape. Keep the pictures.
- [ ] The present content becomes the first item of a `LazyColumn`: centred in the full height when `belowSwitch` is `null`, its natural height otherwise. Room for the
  tab bar at the end; the bar hides and returns as in the Stats tab.
- [ ] Replace the commented-out `HomeScreenPreview` by working previews, light and dark.
- [ ] Render again: normal size **pixel-equal** to before; at 200 % and in landscape the switch can be reached.
- [ ] Commit "Home: scroll when it doesn't fit".

### Task 2 — Rules and reads
**Files:** create `domain/adguard/AdGuardHome.kt`, `data/adguard/home/AdGuardHomeReads.kt`; modify `data/adguard/web/AdGuardWebApi.kt`, `AdGuardWebStatsDtos.kt`,
`AdGuardWebLogDtos.kt` (`protection_enabled` in the settings DTO), `data/adguard/device/AdGuardDeviceDetailCalls.kt`, `data/adguard/account/AdGuardAccountModels.kt` and
`AdGuardAccountReads.kt` (G10); tests: `domain/adguard/AdGuardHomeTest.kt`, `data/adguard/home/AdGuardHomeReadsTest.kt`, fixture `adguard/home-dashboard.json`.
**Produces:**
```kotlin
enum class AdGuardPhoneStatus { OtherProvider, PrivateDnsOff, UnknownDevice, AccountOff, DeviceOff, ServerOff, Protected, Connected }
/** null in any of the three = AdGuard didn't say. */
fun adGuardPhoneStatus(use: AdGuardPhoneDeviceUse, privateDnsOn: Boolean, accountOn: Boolean?, serverOn: Boolean?, deviceOn: Boolean?): AdGuardPhoneStatus
/** Headline (H2): true only when it is certain that nothing is blocked. */
val AdGuardPhoneStatus.blocksNothing: Boolean            // AccountOff, DeviceOff, ServerOff
fun changePercent(before: Long?, now: Long): Int?        // 163, 175 → 7
data class AdGuardCounts(val requests: Long, val blocked: Long)
data class AdGuardHomeTotals(val stats: AdGuardStats, val companies: Long?, val blockedBefore: Long?, val companiesBefore: Long?)
fun countsByServer(devices: List<AdGuardDevice>, counts: Map<String, AdGuardCounts>): Map<String, AdGuardCounts>
suspend fun AdGuardWebApi.homeTotals(span: AdGuardStatsSpan): ApiResult<AdGuardHomeTotals>
suspend fun AdGuardApi.homeTotals(span: AdGuardStatsSpan): ApiResult<AdGuardHomeTotals>      // stats/time; the three extras null
suspend fun AdGuardWebApi.isAccountProtected(): ApiResult<Boolean?>
suspend fun AdGuardApi.deviceCounts(span: AdGuardStatsSpan, maxPages: Int = 20): ApiResult<Map<String, AdGuardCounts>>
```
`countsByServer` lives beside the reads (it takes a `data` model; CLAUDE.md §8). `deviceCounts` and `deviceLastActivity` share one private paging function.
- [ ] Failing tests for the rules:
  - `adGuardPhoneStatus`: each row of the table; the order of S2 with several things off at once; `ThisDevice`, all on → `Protected`; the same with `accountOn = null` →
    `Connected`; `accountOn = null, deviceOn = false` → `DeviceOff`.
  - `changePercent`: `(163, 175) → 7`, `(30, 26) → -13`, `(0, 5) → null`, `(5, 0) → null`, `(5, 5) → null`, `(null, 5) → null`, `(1000, 1001) → null` (rounds to 0; the
    website writes "+ 0 %").
  - `countsByServer`: two devices of one server added; a device without a server or missing in the list left out; a server without devices → no entry.
- [ ] Failing tests for the reads, with MockWebServer and the real clients: exact path and query; two pages of `stats/devices` added; second page fails → the whole read fails;
  `prev_overall_stats` missing or `null`; empty and malformed body, 400, 401, offline; `account/settings` without the field → `null`; no API key on a private path; a server
  without `protection_enabled` → `null` (G10).
- [ ] Implement; tests pass. `AdGuardWebApiPathsTest` gets the new path.
- [ ] Mutation checks: account switch ignored; `null` read as "on"; device before account; the change taken from requests; second page dropped.
- [ ] Commit "AdGuard Home: status rule and reads".

### Task 3 — ViewModel
**Files:** create `viewmodel/adguard/AdGuardHomeViewModel.kt`, `AdGuardHomeUiState.kt`; modify `AdGuardStatsViewModel.kt`; tests: `AdGuardHomeViewModelTest.kt`,
`AdGuardStatsViewModelTest.kt`.
**Produces:** `open()`, `refresh()`, `setSpan(span)`, `configure(server: AdGuardServer)` (local only: `accounts.setProfile`), `logFilter(pick, server?)`;
`AdGuardStatsViewModel.show(span: AdGuardStatsSpan, servers: AdGuardLogServers)` (binds to the active key first, like `AdGuardLogsViewModel.show`).
State: `account`, `span`, `totals`, `outdated`, `overview`, `servers`, `devices`, `counts`, `accountOn`, `phone`, `loading`, `refreshing`, `error`, and derived `status: AdGuardPhoneStatus?`
(`null` until the devices are known) and `rows`.
- [ ] Failing tests:
  - `open` reads once, all calls started before the first answer; again after 4:59 minutes nothing, after 5:01 everything (injected clock).
  - `setSpan` asks for totals and device counts only; two quick changes: the last one wins; old numbers stay, marked `outdated`.
  - An account change clears everything at once and drops the late answer; a NextDNS account sends nothing.
  - The phone's setting changes (`adGuardPhoneSettings`) → the status changes without a request; the phone uses a device the kept list doesn't have → the devices are read again, once.
  - All offline → one error; only the counts fail → servers without numbers; only `account/settings` fails → `Connected`, not `Protected`.
  - `stats/dashboard` refused → `stats/time`, once or for good (`webFallback`); a refresh that fails keeps the numbers.
  - `configure` changes the account's server and sends nothing.
  - `show` on a fresh Stats ViewModel, after an account change, and before the tab's own `open`.
- [ ] Implement; tests pass. Mutation checks: no account check on a late answer; clock ignored; error of one read counted for all.
- [ ] Commit "AdGuard Home: ViewModel".

### Task 4 — The block
**Files:** create `ui/screens/adguard/AdGuardHomeBlock.kt`; modify `AdGuardStatsCards.kt` (`AdGuardStatsTotalCard` gets an optional line under the blocked pill), `AdGuardStatsScreen.kt`
(`SpanMenu` becomes `internal`), `AdGuardAccountScreens.kt` (`UsageRow` becomes `internal`), `strings.xml`.
**Produces:** `fun LazyListScope.adGuardHomeBlock(state: AdGuardHomeUiState, actions: AdGuardHomeActions)`.
- [ ] Build the sketch from the shared pieces: `AdGuardStatsTotalCard`, `SpanMenu`, `UsageRow`, `AdGuardNoticeCard`, `ExpressiveCard`, `adGuardLoadStateItems`. Stable keys.
- [ ] The change in words ("7% more blocked than the 7 days before", "13% fewer …"), one string per direction, neutral colour: more blocked is neither good nor bad.
- [ ] Placeholders keep their size, so nothing jumps while the parts arrive.
- [ ] Previews light and dark: all well; account off; API key; other provider; no devices; error; 200 % font.
- [ ] Render and look at them; TalkBack order: status, usage, numbers, servers; each button's label names its server.
- [ ] Commit "AdGuard Home: usage, numbers and servers".

### Task 5 — On the tab
**Files:** `MainActivity.kt`, `ui/screens/HomeScreen.kt`; test: `domain/adguard/AdGuardHomeTest.kt`.
- [ ] Active AdGuard account, signed in → the block; `open()` when Home appears, pull to refresh there only.
- [ ] Headline (H2): `Private DNS on && status.blocksNothing` → `dashboard_protection_disabled`, else as today. A plain function with a test for each combination.
- [ ] Targets: Stats and Logs through `show(…)`, then the tab; Devices, device and account pages through `SettingsViewModel`. Back from Stats and Logs returns to Home at the same place.
- [ ] Commit "Home: show the AdGuard account".

### Task 6 — Home in dashboard-only mode (H1)
**Files:** `domain/AppCapabilities.kt`, `MainActivity.kt`; test: `AppCapabilitiesTest.kt`.
- [ ] Failing tests: dashboard-only + AdGuard signed in → tabs Home, Stats, Logs, Settings with Home first; + NextDNS or signed out → as today; privileged mode unchanged.
- [ ] `HomeScreen` without the phone part, the switch, and the status line: in this mode the app doesn't manage the phone's Private DNS.
- [ ] Mutation check: dashboard-only shows the switch. Commit "Dashboard-only mode: Home for AdGuard accounts".

### Task 7 — Live check, gate, docs
- [ ] Through the app's own code: every period against the website's Home in the same minute, password and API key; account, server and device switched off one by one and back; settings
  compared equal; token revoked and checked (401).
- [ ] Self-review (CLAUDE.md §4 step 4), then the gate from a clean build; APK size; R8 mapping keeps the new DTOs.
- [ ] CHANGES, `docs/phone-test.md` section R, PROJECT.md (§5.4, §10 "public AdGuard server"), design §7.3, inventory §7, AdGuard plan §0.17, handoff.

## Acceptance

1. With AdGuard protection switched off for the account, the server or the device, Home doesn't say "Goooodbye, Ads!" (password sign-in; API key: for server and device).
2. Usage, blocked, requests, companies and the numbers per server equal the website's Home in every period.
3. The change stands at the blocked count, and nowhere when the website shows none.
4. A tapped number opens Stats or Logs with the same servers and period; Back returns to Home.
5. The switch at the top works at once, also offline and while everything below loads.
6. A NextDNS account's Home looks as before.

**Out of scope:** switching protection (6.2); Companies page (9b); a Connected card for NextDNS accounts (not planned anywhere yet).
