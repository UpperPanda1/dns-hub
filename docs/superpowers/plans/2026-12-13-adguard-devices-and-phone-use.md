# AdGuard devices and "Use on this phone" — Implementation Plan

> **For agentic workers:** executed inline with `superpowers:executing-plans` (CLAUDE.md §3: no subagents). Steps use
> checkbox (`- [ ]`) syntax for tracking. Before Task 4's first screen, run `ui-consistency:finding-patterns` for the
> settings-page family (screens design §5 is its checklist) and follow `implementing` / `verifying`.

**Status (2026-12-13): D19 decided by the owner: A′ (own slot). Tasks 0–3 are implemented and committed** (one
commit each, 2026-12-13). Their tests and mutation checks ran in a local harness (Kotlin
compiler + JUnit outside Gradle, see Task 5 note), **not** in the gate: this session could not install the Android SDK
(`dl.google.com` refused by the session's network settings). **Pushed 2026-12-13; CI's gate is green on `c03c4e3`**
(GitHub run 49076846716: unit tests of both flavors, lint, both release APKs, instrumented tests compile).
**2026-12-15: Tasks 4 (as revised: 4a–4d) and 5 done**, one commit each plus a refactor, every commit gated
locally (from 532 to 581 tests per flavor), pushed. The plan is complete; next is Slice 6 reduced (AdGuard plan §0.8).

**Goal:** an AdGuard account's devices can be listed and added, a device page shows its addresses and protection
switch, and **"Use on this phone"** points Android's Private DNS at that device, without disturbing the NextDNS or
custom hostnames the phone already has stored.

**Architecture:** approach A of the screens design (AdGuard pages on shared components); logic in pure functions and
plain `ViewModel`s with injected fakes (CLAUDE.md §8); **official API only** (devices endpoints already exist in
`AdGuardApi`, Slice 1c). Private DNS stays behind `DnsRepository` / `ProviderSelectionRepository`.

**Spec:** screens design `docs/superpowers/specs/2026-12-01-adguard-screens-design.md` §7.11 (device page core), §4.1,
§4.2, §4.6; AdGuard plan §0.8 (this order) and §0.7; `docs/API.md` §3.3 (devices), §3.4 (`Device`, the Android
hostname rule). API facts are as last read **[live 2026-12-01]**: on 2026-12-13 the session's network settings
refused `api.adguard-dns.io` and `adguard-dns.io` (HTTP 403 from the proxy), so the changelog re-read of CLAUDE.md §9
could not be done; see §0.8 O2.

## D19 — how an AdGuard device is stored as the phone's Private DNS (owner decision)

Today the Private DNS side has **one** stored "enhanced" hostname (`ProviderSelectionRepository.enhancedHostname`,
prefs key `enhanced_url`) and it belongs to NextDNS: `NextDnsProfileRepository.privateDnsProfileId()` and
`deviceName()` parse that key directly, and Change Provider's "NextDNS" row resolves to it [src, read 2026-12-13].

| | Option | What the user sees | Cost and risk |
|---|---|---|---|
| **A′** | **Enhanced provider `adguard_account` with its own hostname slot** (prefs key `enhanced_url.adguard_account`; NextDNS keeps `enhanced_url`). Not listed in onboarding or Change Provider (entry only through "Use on this phone"); shown as the current row when selected | "This phone: AdGuard DNS account" on Change Provider; tile and notification work as today (they use the resolved hostname) | one refactor commit (slots per provider) + one feature commit; no stored-data migration (a new optional key) |
| A | Same provider, **sharing** the one slot | as A′ | **rejected:** picking "NextDNS" in Change Provider after using AdGuard would point the phone at the AdGuard device under the NextDNS name, and `privateDnsProfileId()` would parse an AdGuard host |
| B | Write a **Custom hostname** selection | Change Provider shows "Custom: 1a2b3c4d.d.adguard-dns.com" | smallest code; but it **overwrites the user's own custom hostname** (one slot) and the phone's state no longer says it is AdGuard |

**Decided 2026-12-13 (owner): A′.** Several accounts: profile ids and AdGuard device hosts are unique across
accounts, and the phone has one Private DNS at a time, so one slot **per provider** (not per account) is enough; the
"use" rules compare the provider and the saved host with the active account's data. (Was: if the owner picks B, Tasks 1–2 shrink to one commit (write `Custom`, rule compares the custom
hostname); Tasks 0, 3–5 stay.)

## Global constraints

- Official API only; no private API, no new library, no new host (CLAUDE.md §7).
- The hostname comes from the device's own `dns_over_tls_url` (strip `tls://`, validate with
  `PrivateDnsHostname.parse`), **never** built from the id (CLAUDE.md §9, API.md §3.4).
- Choosing a server or opening a device never writes Private DNS (S2); only "Use on this phone" does (S3).
- No `*_with_auth_url` value is mapped into an app model in this plan (DoH password is Slice 8, with `SecretUrl`,
  AG-21). The DTO's `toString()` already hides them.
- Opening a screen sends only GETs (AG-24); "Add device" and "Remove device" need a tap (remove: destructive dialog).
- AdGuard labels: `R.string`, AdGuard's wording where known (D15), each with a `<!-- D15: not re-checked -->` comment
  until the dashboard string table can be read again (§0.8 O2).
- One commit per task; ≤ ~400 changed code lines each (CLAUDE.md §5); CHANGES entry per commit.

## Review focus (adversarial, CLAUDE.md §4 step 4)

1. Account switched, signed out or removed while the device list or a write runs → the answer is dropped, not shown
   under the other account.
2. The phone's Private DNS points at a device that was deleted on the website → the list says so; nothing is written.
3. Two AdGuard logins: the phone's device belongs to the other login → "another device", never "this phone".
4. "Use on this phone" twice quickly → one write (as NextDNS's `applyingProfile`).
5. Device limit reached → no `POST` is sent; a 429 from a race shows the same message.
6. Rotation and process death on the add-device dialog: the typed name survives (`rememberSaveable`; not a secret).
7. TalkBack: the protection switch row and the address rows (copy) read as one item each with a role.

---

### Task 0: Removing a NextDNS profile changes Private DNS only if the phone really uses it (fix)

**Why (found 2026-12-13, [src], not run):** `SettingsViewModel.onProfileRemoved` computes
`wasOnThisPhone = privateDnsProfileId() == removedProfileId`. `privateDnsProfileId()` parses the stored NextDNS
hostname, which stays stored after the phone switches to another provider (the reason `phoneProfileUse` also checks
`providerIsNextDns`). So: phone on Cloudflare, stored NextDNS hostname still names profile P, user deletes P → the app
selects the fallback profile with `selectProfile`, which writes Private DNS back to NextDNS.

**Files (as built):** `domain/nextdns/PhoneProfileUse.kt` gained `SavedHostnameChange { Keep, MovePhone,
MoveSavedOnly }`, `ProfileRemovalEffect(fallbackProfileId, savedHostname, forgetConfigured)` and the pure
`profileRemovalEffect(removedProfileId, configuredProfileId, providerIsNextDns, savedProfileId, remainingProfileIds)`,
built on `phoneProfileUse`; `viewmodel/SettingsViewModel.kt` (`onProfileRemoved` uses it);
`data/provider/ProviderModels.kt` (`DnsProviderSelection.isNextDns()`); `NextDnsProfileRepository.saveProfileHostname`
(moves the saved NextDNS hostname without touching Private DNS); Test `domain/nextdns/ProfileRemovalEffectTest.kt`.

Rules: the fallback is the profile the account configures when it remains, else the first remaining one (never the
removed one). Phone really on the removed profile (provider NextDNS) → `MovePhone` (writes Private DNS). Removed
profile only in the saved hostname while the phone uses another provider → `MoveSavedOnly` (the saved hostname points
at the fallback, or is cleared; Private DNS untouched, so picking NextDNS later doesn't use a deleted profile).
Removed profile configured → forgotten first, before the slow Private DNS write (an account switch in between would
otherwise remember the fallback for the wrong account).

- [x] Tests (8). The bug test ("a removed profile only remembered in the saved hostname leaves Private DNS alone")
  fails when the provider check is removed, i.e. with the old rule.
- [x] Implement; run: harness OK. Mutations: drop the provider check → only the bug test fails; fallback ignores the
  configured profile → its test fails. Both restored.
- [x] CHANGES entry ("Fix …"), phone test steps.
- [x] Gate: green on `8d59253` [run 2026-12-15] (532 tests per flavor, lint no new issues).

### Task 1: One stored hostname per enhanced provider (refactor, no behaviour change)

**Files:** Modify `data/provider/ProviderSelectionRepository.kt` (`enhancedHostnames: Map<ProviderId, String>`;
`setEnhancedHostname(providerId, hostname)`; `resolveHostname` picks the selected provider's slot),
`ProviderSelectionSnapshotCodec.kt` + `ProviderSelectionMigration.kt` (NextDNS stays on `enhanced_url`; another
provider `x` on `enhanced_url.x`; no version bump), `SharedPreferencesProviderSelectionStore.kt`,
`data/DnsRepository.kt` and `data/dns/DnsConfigurationRepository.kt` (pass the provider id through instead of
assuming NextDNS); Tests next to them.

As built: `ProviderSelectionRepository.enhancedHostname(providerId)` / `setEnhancedHostname(providerId, hostname)`
(`null` removes the slot; a non-account provider → `Invalid(Provider)`); `DnsRepository.changeEnhancedSelection` /
`stageEnhancedSelection` / `saveEnhancedHostname` / `enhancedHostname` take the provider id; `NextDnsProfileRepository`
reads its slot through `DnsRepository` (no direct prefs read of `enhanced_url` any more), and `clearSelectedProfile`
only moves the phone off NextDNS when the provider **is** NextDNS. The codec removes slot keys that are no longer set
(`encode(result, storedKeys)`), and the migration drops slots of unknown providers and invalid hostnames.

- [x] Tests: `EnhancedHostnameSlotsTest` (12, with a test catalog that has a second account provider and a store
  that uses the real codec); existing codec/migration/repository tests moved to the map API, same assertions.
- [x] Mutations: every slot written to `enhanced_url` (3 failures); resolve always reads the NextDNS slot (2); no
  stale-slot removal (2). All restored.
- [x] No user-visible change; CHANGES entry says "refactor, no behaviour change".
- [x] Gate: green on `8d59253` [run 2026-12-15] (532 tests per flavor, lint no new issues).

### Task 2: AdGuard device as the phone's Private DNS (logic)

**Files:** Modify `data/provider/DnsProviderCatalog.kt` (`ADGUARD_ACCOUNT = ProviderId("adguard_account")`, an
`EnhancedProviderDefinition` with `listed = false`; `ProviderModels.kt` gains `listed: Boolean = true`),
`ui/components/settings/ProviderSelection.kt` and `ui/screens/onboarding/ProviderSelectionScreens.kt` (skip unlisted
providers in the lists; show the current one as selected), `OnboardingFlow.kt` (an unlisted enhanced provider is
never offered); Create `domain/adguard/AdGuardPhoneDeviceUse.kt`, `data/adguard/device/AdGuardPrivateDnsHostname.kt`;
Tests.

**Produces:**
- `fun adGuardPrivateDnsHostname(dnsOverTlsUrl: String?): PrivateDnsHostname?` — only `tls://host[:853]` accepted;
  path, other scheme, blank → `null`.
- `enum class AdGuardPhoneDeviceUse { ThisDevice, OtherDevice, NotAdGuard, UnknownDevice }` (renamed from
  `DeviceMissing`: from one account's list a device removed on the website and a device of **another** AdGuard login
  look the same) and `fun adGuardPhoneDeviceUse(deviceHost, providerIsAdGuardAccount, phoneHost, accountDeviceHosts)`.
- The write path needs no new function: `DnsRepository.changeEnhancedSelection(ADGUARD_ACCOUNT, host)` and
  `stageEnhancedSelection(ADGUARD_ACCOUNT, host)` (Task 1). Task 4 adds the one caller and the permission-missing
  branch, copied from NextDNS's `selectProfileHostname` (or both share one helper then).

- [x] Tests: `AdGuardPrivateDnsHostnameTest` (5), `AdGuardPhoneDeviceUseTest` (7), `AdGuardAccountProviderTest`
  (4: unlisted, the lists keep the others in order, told apart from the public AdGuard server, NextDNS + AdGuard
  device + custom kept side by side across a restart), `OnboardingFlowTest` (+1: never chosen in onboarding),
  `DnsConfigurationRepositoryTest` (+1: an AdGuard device goes on the phone, NextDNS's slot unchanged, switching back
  writes the NextDNS hostname again).
- [x] Mutations (the host is never built from the device id, so the hostname mutations were: accept any scheme; accept
  any port): each caught; drop the provider check → the NotAdGuard test fails; drop `OtherDevice` (2); drop the
  `listed` filter (2); drop the onboarding guard (1); resolve the AdGuard selection from the NextDNS slot (4). All
  restored.
- [x] Not done here, on purpose: showing the AdGuard device as the current row in Change Provider (Task 4, with the
  device page that selects it; until then nothing selects `adguard_account`).
- [x] CHANGES entry.
- [x] Gate: green on `8d59253` [run 2026-12-15] (532 tests per flavor, lint no new issues).

### Task 3: Devices list and "Add device"

**Files:** Create `data/adguard/device/AdGuardDeviceModels.kt` (`AdGuardDevice(id, name, type: AdGuardDeviceType
with Unknown, serverId, protectionEnabled, dotHost: PrivateDnsHostname?, dohUrl, doqUrl, ipv4, ipv6,
bootstrap)`), `AdGuardDeviceReads.kt` (`AdGuardApi.devicesOf(serverId, maxPages = 20)` following the v2 cursor as
`allServers` does; `createDevice(name, type, serverId)`), `AdGuardDeviceValidation.kt` (name trimmed, 1–64),
`viewmodel/adguard/AdGuardDevicesViewModel.kt`; Tests with MockWebServer fixtures scrubbed from the 2026-11-28
answers (`app/src/test/resources/adguard/official/`).

- [x] API tests: exact `GET /oapi/v2/devices?dns_servers=<id>&limit=100` (+ cursor), `POST /oapi/v1/devices` body;
  success parsing; 401, 429 (limit), 400 with `FIELD_*`, malformed JSON, empty body, offline; a device without id
  skipped; unknown `device_type` → `Other`; the auth URL fields are **not** in the model (17 tests,
  `AdGuardDeviceReadsTest`).
- [x] ViewModel tests: loads once per (account, server); refresh reloads; failure keeps the old list; "This phone"
  marker from Task 2's rule; `UnknownDevice` banner; limit pre-check from `account/limits.devices` (used ≥ limit →
  no request); answers for a previous account are dropped (24 tests, `AdGuardDevicesViewModelTest`).
- [x] Mutation: skip the limit pre-check → `at the plan's device limit nothing is added…` fails. Also killed: cursor
  not followed, id-less device kept, name check dropped (reads and ViewModel), other-server device kept, second
  "Add" while the first runs. The stale-answer guards are layered (`reset()` cancels, `load()` cancels the previous
  load, then the `loadedFor` check): removing one layer passes, removing all of them fails the two "no longer
  active" tests. That test first passed for the wrong reason (both answers behind one gate, the old one first); it now
  holds back only the old account's answer, so it arrives last.
- [x] CHANGES entry. - [ ] gate (Task 5).

**Moved here from Task 4 (2026-12-13), so the list can be used before the device page exists:** the Devices page
(`ui/screens/adguard/AdGuardDevicesScreen.kt`, previews light/dark: list with this phone, empty, add dialog, offline),
the "Devices" row in Settings' AdGuard server group (shown once a server is chosen; generic description, no count:
the count would need a request on the Settings page), `SettingsViewModel.Page.ADGUARD_DEVICES` and its router case.
Checklist from `ui-consistency:finding-patterns` with the Servers page as reference: `SettingsScreenScaffold`, the
Servers page's load/error items (copied, not shared: extracting them is a separate refactor), `ResourceSettingRow` +
`segmentPosition`, "This phone" as `selected` **and** in the description (not colour alone),
`ExtendedFloatingActionButton` and an 80 dp end spacer as in `GenericListScreen`, `FormDialog` with an
`OutlinedTextField` written like `ProfileActionsSection` and `RadioSettingRow`s for the type.

**Differences from the plan above, on purpose:**
- The model has no addresses (DoH, DoQ, IPs, bootstrap): the list needs only the Private DNS host. Task 4's device
  page reads its own device (`GET /oapi/v1/devices/{id}`).
- The unknown type is `Other` (API value `UNKNOWN`, the dashboard's label), not `Unknown`.
- The name rule lives in `AdGuardDeviceModels.kt` (`adGuardDeviceNameError`), not its own file.
- After "Add" the page shows "<name> added" and the new row; **opening the new device** waits for Task 4's page.
- "Add device" adds to the server the page shows (the dialog says which); another server is chosen in Settings →
  Server. Screens design §7.11 has a server picker in the dialog: left out to keep one way to choose the server.
- Rows show type, "This phone" and "Protection off"; no last activity or protocol (that needs `stats/devices`,
  Slice 8). A row is not tappable yet in effect: its page comes with Task 4.
- The plan's device usage is read again right before "Add" (a full plan gets its message without a refused
  request) and after it; the list is read again after an add (writes re-read, screens design §4.2).

### Task 4: Device page core and the Settings row

**Files:** Create `viewmodel/adguard/AdGuardDeviceViewModel.kt`, `ui/screens/adguard/AdGuardDeviceScreen.kt`
(device page; previews light/dark); Modify `AdGuardDevicesScreen.kt` (a row opens its device; after "Add" open the new
device), `SettingsViewModel` page `ADGUARD_DEVICE`, `SettingsTabRouter.kt`, `strings.xml`; Tests. The list page, add
dialog, Settings row and `ADGUARD_DEVICES` were done in Task 3.

- Device page: name, type, server (read-only here); **protection switch** (optimistic; `PUT
  /oapi/v1/devices/{id}/settings {protection_enabled}`; re-read wins; failure → back + snackbar; one write at a time);
  **Use on this phone** (`PhoneProfileUseRow` pattern: one line when it is this phone, else the button; disabled
  while applying); **addresses**: DNS-over-TLS (Private DNS host), DNS-over-HTTPS, DNS-over-QUIC, plain IPv4/IPv6,
  bootstrap, each with copy; **Remove device** (`DestructiveConfirmationDialog`; when it is this phone's device the
  text says Private DNS on this phone will stop working; Private DNS is not changed by the app).
- [x] ViewModel tests: switch success/failure/re-read; use-on-phone single-flight and permission-missing; remove
  then back to the list; account switched while a write runs (done as 4b, `AdGuardDeviceViewModelTest`).
- [x] Previews light/dark for the device page (this phone / other / unknown device); reported "not seen". (List,
  empty list and dialog previews were done in Task 3.)
- [x] CHANGES entry with phone test steps; gate (each of 4a–4d).

#### Task 4 revised 2026-12-15 (replaces the bullets above)

**Owner, 2026-12-15:** a throwaway AdGuard account for this project may be used as needed (reads and writes), and
signing in to the web dashboard (`auth.adguardaccount.com` → `adguard-dns.io/en/dashboard/`) to compare is allowed;
"feature parity as close as possible"; commit and push when done.

**Evidence, 2026-12-15.** Gate on `8d59253`: 532 tests per flavor, lint no new issues [run]. OpenAPI still **v1.17.4**,
changelog unchanged since 2026-10-30 [live]. Web dashboard, signed in headless (read-only guard on `/api/` writes):
the Devices table is *Name · Requests · Blocked · Connection protocol · Last activity* with a time selector (default
"Last 24 hours"); the device page **Device settings** has, in order: *Protection is enabled* switch; *Device type*;
*Device name*; *Connected to Default server* (server picker); **Connection information** (*Latest activity*,
*Connection protocol*, the "It's been a while…" hint, *Reconnect device*, test-page hint); **Encrypted DNS server
addresses** (DoH with its *Authentication* switch, *Regenerate address*, *Deny other protocols*; DoT; DoQ); **Plain DNS
server addresses** (*Dedicated IPv4 addresses* with *Assign* / "No dedicated IPv4 addresses available. Upgrade";
*Dedicated IPv6 addresses*; *Linked IPv4 address*); **Actions** (*Clear logs*, *Clear statistics*, *Remove device*)
[site]. Labels and their keys from the dashboard's string table (`window.LOCALES.en`, 1,733 strings) [site].
Official API on a throwaway device and server [live 2026-12-15]: `PUT /devices/{id}/settings` and `PUT /devices/{id}`
→ **200, empty body**; a re-read shows the change; name of 65 characters → 400 `FIELD_WRONG_VALUE` on `name`; **a
blank name is accepted and stored as `""`** (the app's own check is the only guard); a missing server in
`dns_server_id` → **404, empty body**; a missing device → 404 `{"message":"Not Found","status":"404"}` (GET) or 404
empty (PUT, DELETE); `DELETE` → 200 then 404; `GET /devices/{id}/dedicated_addresses` → `{ipv4: [], ipv6: [two
per-device addresses], ipv4_limit: {used, limit}}`; `GET /stats/devices?timespan=LAST_DAYS_90&dns_servers=<id>` →
per device `queries`, `blocked`, `last_activity_time_millis`. The `ip_addresses` in a device's `dns_addresses` are the
**shared** public resolvers (same for every device): they identify a device only after IP linking (private API), so
the app doesn't list them as the device's addresses. The connection **protocol** is only in the private
`devices_detailed` (D16: a later slice).

**Scope (official API only, works for API-key and password sign-ins):**
- Device page, the website's sections in its order: protection switch; **Use on this phone** (our Android touch,
  right under the switch); device type, name and server (each changed by a tap: radio dialog, form dialog, radio
  dialog; server only when there are two or more); **Connection information**: latest activity (official
  `stats/devices`, 90 days); **Encrypted DNS server addresses**: DoT (marked as the Private DNS hostname), DoH, DoQ,
  each copied by a tap; **Plain DNS server addresses**: dedicated IPv4 (or the website's "No dedicated IPv4 addresses
  available") and dedicated IPv6, copied by a tap; **Actions**: Remove device (website's warning text, plus "Private
  DNS on this phone will stop working" when it is this phone's device; the app doesn't change Private DNS then).
- Devices list: a row opens its device; rows add the **last activity** (same 90-day read, one request per list load);
  after "Add device" the new device's page opens (the website's "connect" step: "Use on this phone" is right there);
  returning to the list reads it again quietly (the device page may have changed or removed a device).
- Change Provider shows the AdGuard device as the current choice when "Use on this phone" selected it (left over from
  Task 2).
- **Left for later, on purpose:** DoH with authentication (switch, address, regenerate, deny other protocols: the
  address holds a password, needs `SecretUrl`, AG-21), dedicated IPv4 *Assign* (Starter plan: 0), linked IP, clear
  logs/statistics, connection protocol (all private API, Slice 8b), per-device requests/blocked and the time selector
  (Stats, Slice 9), the "connect another device" guides.

**Steps (each one commit, gate before each):**
- **4a Data:** `AdGuardDeviceDetail` (device + DoT/DoH/DoQ addresses, no `*_with_auth_url`), `AdGuardDedicatedAddresses`;
  `deviceDetail(id)`, `dedicatedAddresses(id)`, `deviceLastActivity(serverId)`, `setDeviceProtection(id, on)`,
  `updateDevice(id, name|type|serverId)`, `removeDevice(id)`. MockWebServer tests: exact method/path/body, parsing,
  401 empty, 404 both shapes, 400 field error, malformed, empty body, offline; mutation checks.
- **4b ViewModel:** `AdGuardDeviceViewModel` (plain `ViewModel`, injected calls, phone setting and Private DNS writer):
  loads detail + dedicated addresses + activity + servers at once, once per (account, device); protection switch
  shows the new value at once, the re-read wins, a failure puts the old value back with a message; one write at a
  time; name/type/server edits (name checked first, trimmed); Use on this phone once however often tapped, writes
  `ADGUARD_ACCOUNT` + the DoT host; without the permission it offers the Activation page instead; remove → back to
  the list; answers for another account or device are dropped.
- **4c Screen:** `AdGuardDeviceScreen` (previews light/dark: this phone, other, no permission, edit dialog, remove
  dialog, offline), page `ADGUARD_DEVICE` + router, strings (D15 wording from the string table, key in a comment).
- **4d List and provider:** rows open the device and show last activity; add opens the new device; quiet re-read on
  return; Change Provider's current AdGuard row.

### Task 5: Docs and verification (after the implementation, as the owner asked)

- [x] The gate (CLAUDE.md §6) [run 2026-12-15]: 532 per flavor before this work (= 453 + 79, as counted below), 581
  after 4d; lint no new issues; compare the test count with handoff §1 (453 + new; Tasks 0–2 add 38 `@Test`, Task 3
  adds 41: 532 in all).
  Note: on 2026-12-13 the gate could not run in the cloud session (the Android SDK download from `dl.google.com` was
  refused by the session's network settings). Tasks 0–2 were checked instead with a local harness: the pure Kotlin
  files and their tests compiled with the Kotlin 2.0.21 compiler and JUnit 4.13.2 that ship inside Gradle, with stubs
  for `R` and `@StringRes`. Android-only files (`SettingsViewModel`, `NextDnsProfileRepository`, `DnsRepository`,
  `SharedPreferencesProviderSelectionStore`, `ProviderSelection.kt`, `OnboardingViewModel`) were read by hand only, so
  the gate is the first compile of those.
  Task 3 used a second harness that matches the project's versions: Kotlin compiler 2.2.10, Retrofit/converter-gson
  3.0.0, Gson 2.13.1, OkHttp + MockWebServer 5.4.0, Okio 3.17.0, coroutines(-test) 1.11.0, from Maven Central
  (sha1-checked; local tests only, **no new dependency in the app**). It compiles the AdGuard API, reads and account
  files, the two AdGuard ViewModels (their Android-only factory removed by a script, `Lifecycle` stubbed) and their
  tests: 83 tests OK, and the first harness still 68 OK. The Compose page, `SettingsViewModel`, `SettingsTabRouter`
  and `MainSettingsScreen` were checked for syntax only (the Kotlin compiler reports no parse errors); the gate is
  their first full compile. The ten device-type icons were checked by name in JetBrains' build of
  `material-icons-extended` 1.7.3.
- [x] Clean `assembleFossRelease`, record the APK size: **4,299,152 bytes** [run 2026-12-15] (2026-12-01: 4,220,436;
  the 12-13 work had no clean measurement, so the +78,716 covers both days).
- [x] R8 check without a phone: in `app/build/outputs/mapping/fossRelease/mapping.txt` every `data.adguard.api.*Dto`
  field keeps its name [run 2026-12-15]: 54 AdGuard DTO classes, none renamed, no field rename line (the keep rule
  `data.adguard.api.** { *; }` lists only renamed members); the three new or newly used DTOs are present.
- [x] PROJECT.md (files, the per-provider hostname slots), `docs/API.md` (nothing new unless a fact changed), AdGuard
  plan §0.8 progress, screens design §7.11 progress, CLAUDE.md §15; handoff when the owner asks.

**Deferred to Slice 8** (screens design §7.11; revised 2026-12-15, since rename / type / move, the dedicated
addresses and last activity were built in Task 4): DoH password and `SecretUrl` (AG-21), dedicated IPv4 *Assign*,
per-device requests/blocked and time chips, connection protocol, linked IP, clear logs/stats (private), "Set up another
device".
