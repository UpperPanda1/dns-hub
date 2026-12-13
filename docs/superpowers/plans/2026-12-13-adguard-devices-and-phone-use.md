# AdGuard devices and "Use on this phone" — Implementation Plan

> **For agentic workers:** executed inline with `superpowers:executing-plans` (CLAUDE.md §3: no subagents). Steps use
> checkbox (`- [ ]`) syntax for tracking. Before Task 4's first screen, run `ui-consistency:finding-patterns` for the
> settings-page family (screens design §5 is its checklist) and follow `implementing` / `verifying`.

**Status (2026-12-13): draft, waits for the owner's decision D19** (below). Written from the critical review in the
AdGuard plan §0.8. Nothing here is built. The owner asked to run the gate and the build **after** the implementation,
so each task ends with "gate" as the last step of its commit, not before.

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

**Recommendation: A′.** If the owner picks B, Tasks 1–2 shrink to one commit (write `Custom`, rule compares the custom
hostname); Tasks 0, 3–5 stay.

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

**Files:** Modify `domain/nextdns/PhoneProfileUse.kt` (add a pure `profileRemovalEffect(removedProfileId,
configuredProfileId, providerIsNextDns, phoneProfileId): ProfileRemovalEffect` = `RepointPhone` / `ForgetConfigured` /
`Nothing`, built on `phoneProfileUse`), `viewmodel/SettingsViewModel.kt` (use it); Test
`domain/nextdns/PhoneProfileUseTest.kt` (or a new `ProfileRemovalEffectTest`).

- [ ] Tests first: `removing the profile the phone uses re-points the phone`; `removing a profile only remembered in
  the stored hostname while the phone uses another provider leaves Private DNS alone`; `removing the configured
  profile that the phone doesn't use only forgets it`; `removing an unrelated profile does nothing`. Run, see the
  second fail for the right reason.
- [ ] Implement; run; mutation: drop the provider check → the second test fails.
- [ ] CHANGES entry ("Fix …"), phone test steps; gate.

### Task 1: One stored hostname per enhanced provider (refactor, no behaviour change)

**Files:** Modify `data/provider/ProviderSelectionRepository.kt` (`enhancedHostnames: Map<ProviderId, String>`;
`setEnhancedHostname(providerId, hostname)`; `resolveHostname` picks the selected provider's slot),
`ProviderSelectionSnapshotCodec.kt` + `ProviderSelectionMigration.kt` (NextDNS stays on `enhanced_url`; another
provider `x` on `enhanced_url.x`; no version bump), `SharedPreferencesProviderSelectionStore.kt`,
`data/DnsRepository.kt` and `data/dns/DnsConfigurationRepository.kt` (pass the provider id through instead of
assuming NextDNS); Tests next to them.

- [ ] Tests first: `stored NextDNS hostname is read from enhanced_url as before`; `a second provider's hostname is
  stored under its own key`; `setting the second provider's hostname leaves NextDNS's alone`; `encode then decode
  keeps every slot`; existing provider tests pass unchanged.
- [ ] Mutation: write every provider to `enhanced_url` → `leaves NextDNS's alone` fails.
- [ ] No user-visible change (only NextDNS uses the API until Task 2); CHANGES entry says "refactor, no behaviour
  change"; gate.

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
- `enum class AdGuardPhoneDeviceUse { ThisDevice, OtherDevice, NotAdGuard, DeviceMissing }` and
  `fun adGuardPhoneDeviceUse(deviceHost, providerIsAdGuardAccount, phoneHost, accountDeviceHosts)`.
- `DnsRepository.useAdGuardDeviceOnThisPhone(host)` (permission-missing → staged as NextDNS's
  `selectProfileHostname` does; read that path first and copy its behaviour).

- [ ] Tests first: hostname table (`tls://1a2b3c4d.d.adguard-dns.com` → host; `https://…` → null; `tls://` → null;
  upper case and trailing dot normalised; a path → null); use table (each enum case, incl. "NextDNS provider with a
  stored AdGuard host is NotAdGuard"); catalog: `adguard_account` is not in the onboarding list nor in Change
  Provider's list; selecting it resolves to its own slot.
- [ ] Mutation: build the host from the device id → the hostname tests fail; drop the provider check → the
  NotAdGuard test fails.
- [ ] CHANGES entry; gate.

### Task 3: Devices list and "Add device"

**Files:** Create `data/adguard/device/AdGuardDeviceModels.kt` (`AdGuardDevice(id, name, type: AdGuardDeviceType
with Unknown, serverId, protectionEnabled, dotHost: PrivateDnsHostname?, dohUrl, doqUrl, ipv4, ipv6,
bootstrap)`), `AdGuardDeviceReads.kt` (`AdGuardApi.devicesOf(serverId, maxPages = 20)` following the v2 cursor as
`allServers` does; `createDevice(name, type, serverId)`), `AdGuardDeviceValidation.kt` (name trimmed, 1–64),
`viewmodel/adguard/AdGuardDevicesViewModel.kt`; Tests with MockWebServer fixtures scrubbed from the 2026-11-28
answers (`app/src/test/resources/adguard/official/`).

- [ ] API tests: exact `GET /oapi/v2/devices?dns_servers=<id>` (+ cursor), `POST /oapi/v1/devices` body; success
  parsing; 401, 429 (limit), 400 with `FIELD_*`, malformed JSON, empty body, offline; a device without id skipped;
  unknown `device_type` → `Unknown`; the auth URL fields are **not** in the model.
- [ ] ViewModel tests: loads once per (account, server); refresh reloads; failure keeps the old list; "This phone"
  marker from Task 2's rule; `DeviceMissing` banner; limit pre-check from `account/limits.devices` (used ≥ limit →
  no request); add success opens the new device; answers for a previous account are dropped.
- [ ] Mutation: skip the limit pre-check → `no request at the limit` fails.
- [ ] CHANGES entry; gate.

### Task 4: Device page core and the Settings row

**Files:** Create `viewmodel/adguard/AdGuardDeviceViewModel.kt`, `ui/screens/adguard/AdGuardDeviceScreens.kt`
(list page, add dialog, device page; previews light/dark); Modify `MainSettingsScreen.kt` (server group: "Devices"
row with `devicesCount`), `SettingsViewModel` pages `ADGUARD_DEVICES`/`ADGUARD_DEVICE`, `SettingsTabRouter.kt`,
`strings.xml`; Tests.

- Device page: name, type, server (read-only here); **protection switch** (optimistic; `PUT
  /oapi/v1/devices/{id}/settings {protection_enabled}`; re-read wins; failure → back + snackbar; one write at a time);
  **Use on this phone** (`PhoneProfileUseRow` pattern: one line when it is this phone, else the button; disabled
  while applying); **addresses**: DNS-over-TLS (Private DNS host), DNS-over-HTTPS, DNS-over-QUIC, plain IPv4/IPv6,
  bootstrap, each with copy; **Remove device** (`DestructiveConfirmationDialog`; when it is this phone's device the
  text says Private DNS on this phone will stop working; Private DNS is not changed by the app).
- [ ] ViewModel tests: switch success/failure/re-read; use-on-phone single-flight and permission-missing; remove
  then back to the list; account switched while a write runs.
- [ ] Previews light/dark for list, empty list, dialog, device page (this phone / other / missing); reported "not
  seen".
- [ ] CHANGES entry with phone test steps; gate.

### Task 5: Docs and verification (after the implementation, as the owner asked)

- [ ] The gate (CLAUDE.md §6); compare the test count with handoff §1 (453 + new).
- [ ] Clean `assembleFossRelease`, record the APK size.
- [ ] R8 check without a phone: in `app/build/outputs/mapping/fossRelease/mapping.txt` every `data.adguard.api.*Dto`
  field keeps its name (`grep` the class lines); write the result in CHANGES.
- [ ] PROJECT.md (files, the per-provider hostname slots), `docs/API.md` (nothing new unless a fact changed), AdGuard
  plan §0.8 progress, screens design §7.11 progress, CLAUDE.md §15; handoff when the owner asks.

**Deferred to Slice 8** (screens design §7.11, unchanged): rename / change type / move to another server, DoH
password and `SecretUrl` (AG-21), dedicated IPv4, per-device stats and time chips (`stats/devices`), linked IP, clear
logs/stats (private), "Set up another device".
