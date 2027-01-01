# AdGuard DNS screens — design (every screen, every field, every action)

Status: **approved by the owner** (2026-12-01), with the recommended answers to Q1–Q5 (§10). Implementation plans,
one per slice: first `docs/superpowers/plans/2026-12-01-adguard-sign-in-and-account.md` (§7.0 server row, §7.1,
§7.2, §7.4 choose, §7.14 official part; built 2026-12-01). Recorded deviation: §7.2 step 1 follows the NextDNS
sign-in page (one form with a "Log in with an API key instead…" link) instead of two method cards.

Builds on: AdGuard plan `docs/superpowers/plans/2026-11-26-adguard-dns-integration.md` (§0.7 order, §2, §4; D10–D18),
the dashboard inventory `docs/adguard-dashboard-inventory.md` (what each web page shows, 2026-11-28), the API catalog
`docs/API.md` §3, and the service-aware dashboards design `2026-12-01-service-aware-dashboards-design.md` (S1–S3).
**Where this document and the AdGuard plan §2/§4 disagree, this document wins** (it is newer and checked against the
code and the live API of 2026-12-01).

## Contents

1. [Intent](#1-intent)
2. [What was checked today](#2-what-was-checked-today-2026-12-01)
3. [Approaches](#3-approaches)
4. [Rules every AdGuard screen follows](#4-rules-every-adguard-screen-follows)
5. [UI checklist (from the existing screens)](#5-ui-checklist-from-the-existing-screens)
6. [Navigation map](#6-navigation-map)
7. [Screens](#7-screens)
8. [What is deliberately not in the app](#8-what-is-deliberately-not-in-the-app)
9. [Build order](#9-build-order)
10. [Decisions for the owner](#10-decisions-for-the-owner)

---

## 1. Intent

**Why:** DNS Hub manages DNS accounts natively, without loading the providers' web dashboards (PROJECT.md §1). AdGuard
DNS is the second service. The owner wants **parity with AdGuard's web dashboard** (D14): every piece of information
and every action a user has there, shown the way DNS Hub already shows NextDNS (ADNS's look is the standard, D4).

**Goals**
- Every web-dashboard page has a native counterpart, or is listed in §8 with the reason it isn't in the app.
- An AdGuard user feels at home: same tabs, same settings rhythm, same dialogs and sheets as NextDNS.
- "Configure" and "use on this phone" stay separate actions for AdGuard too (S1–S3).
- Works with what the login can do: e-mail/password logins get everything; API-key logins get everything the
  official API offers and a clear note for the rest (§2, F-B).

**Non-goals (now):** team accounts and members (D17), billing, AdGuard's survey/trial/promo, the DNS-over-HTTPS
`.mobileconfig` files (iOS/macOS only), setup IDs for AdGuard's own apps (§8).

**Anti-goals** (failure even if it "works"):
- Opening a screen changes something on the account (the website does this on three pages; AG-24).
- A switch shows a state the app couldn't read (write-only switches; AG-23).
- A secret from a response (DoH password URL, IP-link token) on screen without a tap, in a log, or saved (AG-21).
- Any request to a host other than `api.adguard-dns.io` for AdGuard data (no `icons.adguard.org`, AG-22).
- Raw server text in the UI; any text claiming the schedule "blocks" (it **pauses**, F8).

## 2. What was checked today (2026-12-01)

All read-only, with the owner's account (D18). Credentials were used only inside single commands; the session's
OAuth token is revoked at the end of the session.

| # | Fact | Label | Consequence |
|---|---|---|---|
| F-A | OpenAPI still **v1.17.4** (36 paths, 48 operations); changelog unchanged | [live] | `docs/API.md` §3 stays valid |
| F-B | The **private API (`/api/v1/…`) answers 401 to an API key**; it accepts the Bearer token of an e-mail/password login | [live] | R15 settled: API-key accounts get official-API features only (§4.3 matrix) |
| F-C | `GET /oapi/v1/user` returns `{"email": null}` with an API key, the e-mail with a Bearer token | [live] | C8 answer: label API-key accounts from `GET /oapi/v1/accounts[].owner_email` (own account = `access_level` `OWNER`) |
| F-D | `GET /oapi/v2/dns_servers` returns `device_ids: []` while v1 lists the ids; `devices_count` is right in both | [live] | count from `devices_count`, list from `/oapi/v2/devices?dns_servers=` |
| F-E | Private API: no drift — today's dashboard bundle (`dns-website-49c8ad62…`) calls exactly the 128 operations of `tools/adguard-api/private-api-paths.txt`; `stats/general`, `stats/dashboard`, `dashboard/dns_servers`, `settings/parental` (141 services, 12 groups, 25 categories), `web_services` (with inline `icon_svg`) and `account/settings` have the 2026-11-28 shapes | [live-private] | inventory §3 stays the UI reference |
| F-F | The web sign-in (`auth.adguardaccount.com`) does not submit the password from a headless browser (no request is sent; likely bot protection), and the dashboard gets its token from a server-rendered `AUTH_TOKEN`. A fresh UI crawl was **not** possible; not worked around | [run] | UI layout facts come from the 2026-11-28 crawl; the bundle changed since then (routes now `/settings/:server_id/:tab`), so labels are re-checked when each screen is built (§4.7) |
| F-G | `GET /oapi/v1/account/license` works with an API key (`license_type`, `status` `VALID`, `expiration_date` null on the free plan); `account/limits` has `requests`, `devices`, `dns_servers`, `dedicated_ipv4`, `access_rules`, `user_rules` (`used`/`limit`) | [live] | Account page and Home usage strip |

## 3. Approaches

| | Approach | Trade-off | |
|---|---|---|---|
| **A** | **Same app, per-service pages on shared components.** AdGuard pages are built from the existing pieces (`SettingsScreenScaffold`, `SegmentedSettingRows`, dialogs, `AdnsPullToRefresh`, Stats/Logs cards) with an **AdGuard registry** like `NextDnsSettingRegistry`, AdGuard ViewModels in `viewmodel/adguard/`, and shared models extracted just in time (C6). The bottom tabs and Settings work the same for both services; what a page shows follows the active account | consistent with D4 and CLAUDE.md §8 ("a new toggle is a registry row"); more pages to write than a generic renderer, but each is plain | **recommended** |
| B | Refactor every NextDNS screen onto service-neutral screens first, then plug AdGuard in | one code path per screen; the biggest refactor of the plan before any AdGuard value, and abstractions designed for one user (C6 rejected this) | rejected |
| C | A separate "AdGuard dashboard" area that mirrors the website's sidebar (Dashboard, Statistics, Companies, Query log, Servers, Settings) | closest to the website; a second app inside the app, unlike NextDNS, breaks D4 and S1 | rejected |

The rest of this document is approach A. **Owner: confirm A** (§10, Q1).

## 4. Rules every AdGuard screen follows

### 4.1 Context: which account, which server
- Screens follow the **active account** (S1). For AdGuard, "profile" = **server** (`dns_server`). The account
  remembers the **server being configured** (`StoredAccount.profileId` holds the server id; same field as NextDNS).
- The server being configured is shown in the page header (description line: "Server: Main") on every server page,
  and is chosen on the Servers screen (§7.4). Changing it **never** writes Private DNS (S2).
- The phone uses AdGuard when Private DNS points at one of the account's **devices** (`dns_over_tls_url` host);
  "Use on this phone" (§7.11) is the only action that writes Private DNS (S3).

### 4.2 Loading, errors, empty, refresh
- First load: `CircularWavyProgressIndicator` centred (as `GenericCategoryScreen`); errors: `LoadingError` with retry;
  pull-to-refresh everywhere (`SettingsScreenLayout(refreshing, onRefresh)` / `AdnsPullToRefresh`).
- Writes: switch moves at once, request runs, the **re-read wins** (AdGuard semantics, CLAUDE.md §9); on failure the
  control goes back and a snackbar explains ("Couldn't save. Check the connection and try again."). One write at a
  time per (account, server).
- Error text from `AdGuardProblem` → string resources: offline, signed out (expired), limit reached
  (`FIELD_REACHED_LIMIT`, 429), not in your plan (`INSUFFICIENT_LICENSE_TYPE`), not found (deleted elsewhere → back to
  the list), unknown. Never `message`.
- Empty states say what to do ("No devices yet. Add one to connect this phone.").

### 4.3 What each login can do (F-B)

| Feature | Official API | Private API (e-mail/password only) | API-key account shows |
|---|---|---|---|
| Servers, server settings, security, blocklists (built-in), user rules, access, advanced, devices, addresses, DoH password, stats per dimension, query log, clear log, account limits/licence | ✔ | — | full feature |
| Parental **categories** (read), service **groups** | write only / none | ✔ | categories: "Set categories on the website"; services list without group chips |
| Home: previous-period change, companies, account protection switch and its state (numbers per server and device are official, 2026-12-24) | — | ✔ | Home without the change and the companies; no account switch, and never "protected": the app can't know (server switches stay) |
| Stats in one request, top clients (ASN), encrypted share, traffic geography, companies "blocked first" | partly (per dimension) | ✔ | cards built from official calls; "Clients" and "Encrypted" cards hidden; companies sorted by requests only |
| Custom blocklists (add/sync/remove), "Check a domain", clear stats, export/import/reset settings, remove all devices, linked IP, DDNS, account log/statistics settings, API keys | — | ✔ | row shows "Available when signed in with e-mail and password" + "Open on the website" |

The sign-in screen says so before the user picks (R15). A hidden feature never leaves a dead control behind.

### 4.4 Read-only access
v1 has one AdGuard account per login, its own account (`OWNER`, D17), so every control is editable. The ViewModels
still take `editable` (as NextDNS's `canEditSettings`) so `VIEWER` access can be added with team accounts.

### 4.5 Privacy and secrets
- No remote icons: services and companies get **letter badges** (D13); flags from the existing `countryFlag`.
- DoH-with-auth URL, `linked_ip_bind_url`, `ddns_domain_bind_url`: wrapped types whose `toString()` hides them;
  shown only after "Show" with a copy button; never in saved state or logs (AG-21).
- Client IP / ASN / network in logs: behind "Show network details" (personal data).

### 4.6 Writes that create or destroy
Create only on an explicit tap (AG-24). Destructive actions use `DestructiveConfirmationDialog` naming the scope
("Clears the query log of **the whole account**, not just this server").

### 4.7 Strings
AdGuard labels are `R.string` entries with **AdGuard's own dashboard wording** (D15; the AdGuard locale key in an XML
comment; licence check before release). Each screen's slice re-reads the labels from the dashboard's string table
(`window.LOCALES.en` in the live page or the bundle) because the bundle changed since 2026-11-28 (F-F). Brand names
`translatable="false"`; `…` not `...`.

## 5. UI checklist (from the existing screens)

Settings pages against **settings page** (they render through the shared settings scaffold and live in
`ui/screens/settings/`) — from `GenericCategoryScreen`, the NextDNS category page other pages reuse; members: the 9
files using `SettingsScreenScaffold`/`SettingsScreenLayout` in `ui/screens` (read 2026-12-01).

- [ ] page holder — `SettingsScreenLayout` (custom content) or `SettingsScreenScaffold` (plain list): large page
      title (`typography.pageTitle`) in the list, the top bar shows it after scrolling — the shared piece, 9 files
- [ ] description under the title — `description` parameter; for AdGuard server pages: "Server: <name>" — the shared
      piece's own parameter
- [ ] group label — `typography.settingsLabel` in `colorScheme.primary`, 8 dp start padding — as
      `GenericCategoryScreen`'s "Lists" label (the reference)
- [ ] switch rows — `ToggleSettingRow` with `segmentPosition(index, size)` — 14 uses, 6 files
- [ ] rows that open a page — `NavigationSettingRow` + `KeyboardArrowRight` trailing icon — 8 uses, 4 files
- [ ] list items (rules, lists, devices, services) — `ResourceSettingRow` — 27 uses, 14 files
- [ ] choice of one option — `RadioSettingRow` in a dialog or page — 20 uses, 8 files
- [ ] add / edit — `FormDialog`; confirm — `ConfirmationDialog`; destroy — `DestructiveConfirmationDialog` — 23 / 22 /
      15 uses
- [ ] loading — `CircularWavyProgressIndicator` (64 dp, centred) first, then the page; error — `LoadingError` with
      retry — the reference / the shared piece (3 files)
- [ ] write feedback — `SnackbarHostState` passed to the layout — the reference
- [ ] cards on Home/Stats — `ExpressiveCard` + `ExpressiveCardHeader` (15 uses, 10 files); stats lists —
      `GenericStatsListCard`/`GenericStatsPercentCard`, details — `StatItemDetailsBottomSheet` +
      `BottomSheetDetailRow`
- [ ] every new component: `@Preview` light and dark; `stringResource`; switches/rows with merged semantics and a
      `Role`; 200 % font scale; no colour-only meaning (CLAUDE.md §9)
- [ ] not copied from `GenericCategoryScreen`: NextDNS's `Locales.getString` labels (D6; AdGuard uses `R.string`,
      D15), the "unreleased feature" sheet, and its literal paddings beyond the theme's 4/8/12/16/20/24 rhythm

## 6. Navigation map

```
Bottom tabs (unchanged): Home · Stats · Logs · Settings          (Stats/Logs when the active account has a server)

Settings (active account = AdGuard)
 ├ Change Provider / Change Account (both services; Add account → "NextDNS or AdGuard DNS")   §7.1, §7.2
 ├ AdGuard account          → Account page                                                    §7.14
 ├ Server: Main ▸           → Servers (choose the server to configure, create, rename, delete) §7.4
 ├ group "Main" (server pages)
 │   ├ Devices              → Devices → Device → Add device                                   §7.11
 │   ├ Blocklists           → Blocklists → All blocklists / Custom blocklist                  §7.7
 │   ├ Security                                                                               §7.6
 │   ├ Parental control     → Pause schedule · Services · Categories                          §7.9
 │   ├ User rules           → Check a domain                                                  §7.8
 │   ├ Access                                                                                 §7.10
 │   └ Advanced (blocking answer, TTL, toggles, automatic connection, actions)                §7.5
 ├ This phone (Private DNS link, toggling mode, notifications, Wi-Fi rules, tile)   unchanged
 └ App (activation, language, appearance) · About                                   unchanged
Home (AdGuard linked)        Connected card, usage strip, server cards                        §7.3
Stats (AdGuard)              overview cards → see all · Companies · Destinations              §7.12
Logs (AdGuard)               list → detail sheet; filters                                    §7.13
```

The server pages sit in the Settings main page as one group titled with the server's name, like NextDNS's "profile
settings" group (D12 / §2.4 of the plan without the chip, C4).

## 7. Screens

Each: **Entry · Shows · Actions · Data** (O = official, P = private, with the operation) **· States · Notes**.
"Web" = the dashboard page in the inventory.

### 7.0 Settings main page: the server group — web: Server settings (General)
- **Shows:** group label = the server's name; rows in the web's order, each a `NavigationSettingRow` with a summary
  line and, where the web has one, a trailing switch for the page's master setting: Devices "Connected: 2" ·
  Blocklists "Enabled: 1 of 1" + switch · Security "Fine-tune your DNS security" + switch · Parental control + switch
  · User rules "Enabled: 0 of 0" + switch · Access "Configure clients and domains" + switch · Advanced.
- **Data (corrected 2026-12-26):** O `dns_servers/{id}/settings` for the switches, the blocklists ("1 of 2" = on, of those added) and the rules; O `v2/dns_servers` for the number of devices, which the settings don't have. `v2/filter_lists` isn't needed. Rules are counted without notes; the website counts them.
- **Notes:** a row with both "open" and a switch needs two touch targets with their own semantics. **Settled 2026-12-26:** User rules has such a row (`UserRuleRow`: the row opens, the `Switch` in `trailing` has its own name), so no new component. **Built 2026-12-26.** Plan: `docs/superpowers/plans/2026-12-26-adguard-server-group.md`.

### 7.1 Add account: choose the service (Change Account → Add account)
- **Shows:** a small sheet or page: "NextDNS" / "AdGuard DNS", each a `NavigationSettingRow` with the service shape
  badge (D12) and one line ("Sign in with your NextDNS account" / "…AdGuard DNS account").
- **Actions:** NextDNS → today's sign-in; AdGuard → §7.2. **Data:** none.

### 7.2 AdGuard sign-in (Slice 7) — web: auth.adguardaccount.com (not used, D11)
- **Step 1, method:** two `SelectableCard`s: **E-mail and password** ("All features") and **API key** ("For accounts
  that sign in with Google, Apple or Facebook. Some features need e-mail sign-in" — lists them, §4.3) + "Get an API
  key" (opens `https://adguard-dns.io/en/dashboard/` → user preferences in the browser).
- **Step 2a, e-mail + password:** fields (e-mail keyboard; password with show/hide); Sign in.
  O `POST /oauth_token` (`grant_type=password`). `bad_credentials` → "E-mail or password is wrong";
  `2fa_required` → step 3; offline → message + retry.
- **Step 3, two-factor code:** 6-digit numeric field, auto-submit once (R3), "Resend" is not possible (TOTP) — text
  says "Enter the code from your authenticator app"; wrong code → "Code is wrong".
- **Step 2b, API key:** masked field + paste button; check with O `GET /oapi/v1/accounts` (label from `owner_email`,
  F-C) and `GET /account/limits`; 401 → "This key isn't valid".
- **Step 4, done:** label (default: e-mail), "Choose a server" (§7.4 list, default server first) → optional "Use on
  this phone" (§7.11 flow); "Not now" keeps the phone's Private DNS unchanged.
- **States:** password/code only in ViewModel memory, cleared after each attempt, never `rememberSaveable`
  (CLAUDE.md §11); process death → back to step 1. Admission: duplicate login (same e-mail) → "This account is
  already added"; 20-account limit (existing `admission`).
- **Notes:** `ProviderId("adguard_account")` named apart from the public "AdGuard" preset (plan §0.7, Slice 7).

### 7.3 Home (AdGuard linked) — web: Dashboard
**Built 2026-12-24 (6.1 and the switches, 6.2). The plans `2026-12-24-adguard-home.md` and `2026-12-24-adguard-home-switches.md` win over this section** (status line instead of the verification line, numbers of the whole account, numbers per
server from official calls also for API keys, change at the blocked count, no private `dashboard/dns_servers`).
**Corrected 2026-12-23** (AdGuard plan §0.17 U1, U4): the previous period exists only for the **whole account** (`stats/dashboard` ignores server filters), so the change
must not stand beside one server's number. Built as 6.1 (reading) and 6.2 (switches).
- **Shows** (below ADNS's switch and headline, D12):
  1. **Connected card** (`ExpressiveCard`): service badge · account label; "Server: Main · Device: Pixel 8"; "Last 24
     hours: 829 requests · 0 % blocked" (O `stats/time?timespan=LAST_HOUR_24&dns_servers=`) with the **change against
     the previous period** (P `stats/dashboard.time_stats.prev_overall_stats`, password logins); verification line
     "Private DNS points at this device" / "…at another address" (system hostname vs device `dns_over_tls_url`).
     Tap → Stats.
  2. **Usage strip** (O `account/limits`): Requests 829 of 300 K · Devices 2 of 5 · Servers 1 of 2, each a
     `LinearWavyProgressIndicator` (D12 #5); plan name (O `account/license`). No "Buy".
  3. **Servers** (one card per server, P `dashboard/dns_servers?timespan&limit&devices_per_server_limit`; API key: O
     `v2/dns_servers` + `stats/devices`): name, "Blocked 0 of 164 requests", protection switch (O `PUT
     /dns_servers/{id}/settings {protection_enabled}`), "All devices" → §7.11. Device rows with per-device switches
     (O `PUT /devices/{id}/settings`), as on the web, only if the owner picks that in Q5; recommended: devices stay
     on the Devices page.
- **Actions** (corrected 2026-12-24, plan `2026-12-24-adguard-home-switches.md`): the switch moves at once, every text waits for AdGuard's answer; account-wide protection (P
  `account/settings.protection_enabled`, password logins) right under the account's name, asks before switching off; a server's switch has an undo.
- **States:** card hidden when the phone isn't linked to an AdGuard device; usage strip and servers still show for
  the active AdGuard account. Each block loads and fails on its own.
- **Notes:** the website's "This device is not protected" banner = our verification line (no web probe).

### 7.4 Servers — web: Servers, server name in Server settings
- **Corrected 2026-12-25** (measured; screen and wording: plan `2026-12-25-adguard-servers.md`; where this list differs, the plan wins): numbers from the official `stats/devices` for both kinds of sign-in; deleting a server **deletes** the devices that were added by a link, and their link goes on unfiltered; the
  devices go to a server of your choice, moved by the app before it deletes (AdGuard leaves those it moves itself unfiltered); search later. **Built 2026-12-25.**
- **Entry:** Settings → "Server: Main ▸"; sign-in step 4.
- **Shows:** time-range chips (Last hour … Last 90 days); list of servers: name, "Default" chip, "2 devices",
  requests / blocked for the range (P `dns_servers/detailed?timespan`; API key: O `stats/time` per server, loaded
  lazily), protection state; the server being configured has a check mark.
- **Actions:** tap = configure this server (remembered on the account; never writes Private DNS); "New server"
  (FormDialog, name 1–64, limit pre-check from `account/limits.dns_servers`; O `POST /dns_servers`); overflow per
  row: Rename (O `PUT /dns_servers/{id}`), Delete (hidden for the default; destructive dialog "Its devices move to
  <default server>"; O `DELETE`).
- **States:** search field when more than 8 servers (web has search); empty impossible (default server always exists).

### 7.5 Server settings: Advanced and Actions — web: Server settings (Advanced, Actions)
- **Corrected 2026-12-25** (measured; screen and wording: plan `2026-12-25-adguard-advanced.md`).
- **Shows:** *Blocked requests:* Respond to blocked domains › (dialog: Zero IP address · REFUSED · NXDOMAIN · Custom IP → IPv4 and/or IPv6; a server has no "Default", and dangerous and adult sites always get AdGuard's
  page), TTL › (0–3600 s). *Ways around the server* (work while protection is off too): iCloud Private Relay, Firefox canary, Chrome preflight. *Privacy:* Log IP addresses (off doesn't erase). *Devices:* Connect devices
  automatically, Link generator › (only while that switch is on: otherwise a link works unfiltered). Setup ID comes with 8.9b.
- **Built 2026-12-29 (Slices 8b.4a and 8b.4b),** the clearing rows also on the device and account pages and in the Logs tab's *Filters* sheet (of the server shown, not always of the account; plan `2026-12-29-adguard-clear-and-remove.md`). Changed (plan `2026-12-29-adguard-server-actions.md`; where this list differs, the plan wins): one row "Server actions" leading to a page, not a group on the tab; the export is saved with "Save as"; import and reset have an *Undo*.
- **Group "Actions" (password logins, P):** Export settings (share a file via the system share sheet), Import
  settings (system file picker → confirm), Clear statistics, Clear logs (O `DELETE /query_log` = **whole account**,
  says so), Reset settings, Remove all devices — the last four with `DestructiveConfirmationDialog`. API-key
  accounts: Clear logs only (O); the others show the §4.3 note.
- **Data:** O `GET/PUT /dns_servers/{id}/settings` (nested field only, `blocking_mode_settings`, `block_ttl_seconds`,
  `block_private_relay`, `block_firefox_canary`, `block_chrome_prefetch`, `ip_log_enabled`,
  `auto_connect_devices_enabled`).
- **Notes:** the website has "Respond to blocked domains" on Security and Parental too, for paid plans only (400 `INSUFFICIENT_LICENSE_TYPE` on Starter): C7. "Delete server" is among the website's actions too: 8.8.

### 7.6 Security — web: Security
- **Shows:** master switch "Security" (`safebrowsing_settings.enabled`); switches with AdGuard's descriptions: Block
  malicious, phishing and scam domains · Block newly registered domains · Protection against typosquatting · Protect
  against IDN homograph attacks (disabled while the master is off, with the web's banner text).
- **Data:** O settings PUT `{"safebrowsing_settings":{…one field…}}`. Registry rows (CLAUDE.md §8).
- **Built 2026-12-17 (Slice 8.1):** as above, except the hint: the dashboard was read live 2026-12-17 with Security
  on and nothing changed, so its look and text while Security is off were not seen. The app keeps the four visible
  and disabled with its own hint ("These protections work only while Security is on."); compare on the phone run
  (docs/phone-test.md K4). "Respond to blocked domains" (Team/Enterprise) is left to §7.5.

### 7.7 Blocklists — web: Blocklists (+ Manage blocklists picker, Custom)
- **Shows:** master switch; summary "196 K rules · 1 blocklist"; **Enabled** section: each enabled list
  (`ResourceSettingRow`: name, "196 K rules · updated 1 hour ago", switch); "All blocklists ›" → catalog page grouped by
  category (General, Security, Regional, Other) with search, switch per list; row tap → sheet (description, homepage
  → browser, source URL → copy, tags). **Custom** section: list with status chip (Normal / Failing / Too large /
  Disabled), "Update all", "Rules 0 of 100", "Add custom blocklist" (URL → preview → add), remove, sync.
- **Data:** O `v2/filter_lists` (+ `Accept-Language` for names) joined with `filter_lists_settings`; write O settings
  PUT with the **complete** `filter_list` (AdGuard replaces it), then re-read. Custom lists: P (`filters/custom…`,
  password logins; API key → §4.3 note).
- **Corrected 2026-12-18 (AdGuard plan §0.12 J1–J5, live website):** a list is *not added*, *added and on* or *added
  and off*. The page shows every **added** list (on or off) in AdGuard's order with a **switch**; "Manage blocklists"
  shows the catalog with a **checkbox** = added (Add appends the list switched on; Remove leaves it out). Lists tagged
  `problematic` ask first ("This blocklist may cause issues"). With the master switch off the lists stay changeable.
  Slice 8.6 builds built-in lists only; custom lists: a row that opens the website (Slice 8b). The details sheet
  (homepage, source) is left for later.
- **Corrected 2026-12-27** (plan `2026-12-27-adguard-custom-blocklists.md`): custom lists are read **and switched officially**, so an API key gets them too; only add, edit, remove and "Update all" are private. Their rules share the user rules' limit; one over the limit can be on and blocks nothing. Switching one on asks, for the app can't see what is in it.
- **Built 2026-12-28 (Slice 8b.2):** one page, own lists below AdGuard's; every row has its switch and, with a tap, a sheet (description, homepage, source; for own lists Edit and Remove); "Add custom blocklist" in two steps (fields, preview); "Update all"; "Rules: 5 of 100" and which lists don't fit.

### 7.8 User rules — web: User rules
*Revised 2026-12-18 after reading the signed-in website and its bundle (AdGuard plan §0.11 I1–I6; build plan
`docs/superpowers/plans/2026-12-18-adguard-user-rules.md`).*
- **Shows:** master switch; "Rules added: 12 of 100" (**account-wide**: `account/limits.user_rules`, the sum over all
  servers; with more than one server a note says so); description; "Add new rule"; the rules in stored order, each
  a `ResourceSettingRow` in monospace with a status word: **Blocked** (`||x^`, shows `x`), **Unblocked** (`@@||x^`,
  shows `x`), **Custom** (anything else, shown whole), or a **comment** (`!`/`#` line, shown without the mark, no
  switch). Every rule (not comments) has its own **on/off switch**: off is stored as `!rule<rule>`, as the website
  does. Tap = edit; delete through `DestructiveConfirmationDialog` ("Delete user rule"). Empty state with AdGuard's
  hint.
- **Add / edit dialog** (`FormDialog`): type **Block domain** / **Unblock domain** (field "Domain name or IP address",
  checked on the phone; builds `||x^` / `@@||x^`, case kept), **Add custom rule** (trimmed, ≤ 1024), **Add comment**
  (`!text`). New rules go first. Blank input, exact duplicates (on or off) and line breaks refused; editing keeps the
  rule's type (built 2026-12-18: no type picker when editing). The API stores any text ≤ 1024 characters, so the
  phone's check is the only one (§0.11 I2).
- **Data:** O settings read; every change through `editServerList` (complete `rules` list from a fresh read), re-read;
  the switch writes only `user_rules_settings.enabled`. `FIELD_REACHED_LIMIT` (on `user_rules_settings.rules`) →
  "Rule limit reached", counter re-read.
- **Import, export, editor (8.5b, built 2026-12-26):** three rows under the counter; the file is chosen first, then one question with its numbers (*Add* / *Replace*), Undo afterwards; the editor is a page of its own that never overwrites a change made elsewhere. Plan `2026-12-26-adguard-rules-import-export.md`.
- **Check a domain** (8b.3, **built 2026-12-27**, `2026-12-27-adguard-check-domain.md`; password logins, an API key opens the website): a page behind a row here: device, name, *Check*; the answer in the log's words with the name of the list, service or category and the way there; says when Access refuses the name or protection is off. The row stands beside the rule counter, as on the website; Back from the page an answer leads to returns to the check.
- **Notes:** Logs' "Block/Allow domain" use the same helpers and switch an off rule on instead of adding a second
  one (§0.11 I7).

### 7.9 Parental control — web: Parental control (+ schedule, services, categories)
*Corrected 2026-12-19 after a live website check (AdGuard plan §0.13 K1–K7; Slice 8.7 plan
`2026-12-19-adguard-parental.md`).*
- **Shows:** master switch ("Block unwanted content, enforce safe search, and set a schedule for Parental control");
  **Pause schedule ›** "Set when to pause Parental control"; switches with descriptions: Block adult websites, Safe
  search, YouTube restricted mode; **Block popular services and websites ›** ("N services blocked", our touch with the
  dashboard's string); **Block websites by category** (its own page for password logins since 8b.1, with "N categories blocked"; an API key opens the website).
  While Parental control is off the switches stay changeable and the page shows no banner (as the website); the
  sub-pages show "This setting isn't applied because Parental control is disabled" with **Enable**. "Respond to
  blocked domains" (Team/Enterprise) is not shown.
- **Pause schedule page:** Monday … Sunday, each "No pauses" or its pauses ("09:00 – 12:00", "All day"), each with
  Edit and Remove ("Remove pause?"); Add pause per day (≤ 5, then "You've reached the limit of 5 periods per day…";
  hidden on an all-day day). Dialog: Start, End (24 h `TimePicker`, ADNS's), All day ("This will remove all existing
  pauses for this day"); End ≤ Start → "This pause goes into the next day. It will be saved as: …" (two periods, one
  write); End 00:00 refused; overlaps named ("This pause overlaps with: Monday (09:00 – 12:00)"). No "copy to other
  days" (the website has none). Rules: `AdGuardSchedule` (pure). Wording **pause**, never "block" (F8). A schedule the
  app can't send back whole is read-only with "Edit on the website".
- **Services page:** search; 141 services, alphabetical, letter badge (D13) + switch. Write: official settings PUT
  with the complete `blocked_services` list through `editServerList`, re-read. Group chips (12) only **filter** on the
  website and need the private catalog: 8b, password logins; nothing writes groups.
- **Categories page** (8b.1, **built 2026-12-27**, password logins; *corrected 2026-12-27*, plan `2026-12-27-adguard-parental-categories.md`): search, 25 switches with the dashboard's
  labels for AdGuard's ids (`adult` … `weapons`), read P `settings/parental`, write **P, one entry** (the official write replaces the list and empties it on an unknown
  id). "Software" says that it also blocks AdGuard itself, and asks before it goes on. The row on the main page: "N categories blocked"; API key → the website.
- **Data:** O settings (`parental_control_settings`, schedule as a replaced list), O `web_services`; P
  `dns_servers/{id}/settings/parental` and P `settings/web_services` (groups) only in 8b.

### 7.10 Access — web: Access settings
- **Built 2026-12-25 (plan `2026-12-24-adguard-access.md`; where the lines below differ, the plan wins):** a master switch on top; allowed clients are no exception to disallowed **domains**; each entry says what it covers; the question before a
  lockout says how to get back, and also comes before an entry that covers AdGuard's own API; several entries at once.
- **Corrected 2026-12-23 (plan §0.14 L7, L8; after M1 if the owner agrees):** allowed clients are **exceptions** to the
  disallowed ones, not an allow-list, so the page says under Allowed clients "These clients can always use the server,
  even if a rule below disallows them". Before adding a disallowed `/0` range, a dialog warns that this phone loses
  the server too. A bare number is written as `AS<number>`; blank and duplicate entries are refused.
- **Shows:** explanation (the dashboard's `access_settings_desc`); switch Block known scanners; three list sections: **Allowed clients**, **Disallowed clients** (IP, CIDR,
  `AS1234`), **Disallowed domains** (domains, wildcards, rules); "Access rules added: 0 of 100"; add (FormDialog with
  the web's examples as hint), delete.
- **Data:** O settings PUT `access_settings` (complete lists), validation `AccessClientValidation` (pure, tested).

### 7.11 Devices — web: Devices, Device settings, Connect device
- **Devices list:** time chips; rows: type icon (`ListIconView`), name, protocol ("DNS-over-TLS"), last activity,
  requests / blocked (P `devices_detailed`; API key: O `stats/devices`), "This phone" chip when its DoT host equals the
  system Private DNS host; FAB "Add device".
- **Add device:** FormDialog → name (1–64), type (radio list: Android preselected … Other), server (default = the one
  being configured); limit pre-check (`account/limits.devices`); O `POST /devices`; then the device page with "Use on
  this phone" highlighted.
- **Device page:** protection switch (O `PUT /devices/{id}/settings`); name ✎, type, server (move: O `PUT
  /devices/{id}`); **Use on this phone** (writes Private DNS with the host of `dns_over_tls_url`, never built from the
  id; disabled without the permission; same pattern as NextDNS `PhoneProfileUseRow`); **Connection:** latest activity,
  protocol; **Encrypted addresses:** DNS-over-TLS (Private DNS), DNS-over-HTTPS, DNS-over-QUIC, each with copy/share;
  **DNS-over-HTTPS with password:** switch (O `POST`/`DELETE …/doh_password`), "Show address" (secret, §4.5),
  "New password" (O `PUT …/doh_password/reset`), "Deny other protocols" (`detect_doh_auth_only`); **Plain DNS:**
  IPv4/IPv6 addresses + bootstrap (copy); dedicated IPv4 (O `devices/{id}/dedicated_addresses`; Starter: "Not in your
  plan" + website link); linked IP (P, password logins); **Actions:** Clear logs / Clear statistics (P), Remove device
  (destructive; if it is this phone's device: ~~"Private DNS on this phone will stop working"~~ wrong: it may stay online **unfiltered**, corrected 2026-12-25).
- **Notes:** AdGuard's "Connect device" wizard for other platforms → "Set up another device" page with the addresses and
  the automatic-link generator (inventory §3.15); no setup ID (§8).
- **Revision 2026-12-13 (AdGuard plan §0.8):** how "Use on this phone" stores the device's hostname is decision
  **D19**, decided 2026-12-13 by the owner: an unlisted enhanced provider `adguard_account` with its own hostname
  slot, so the stored NextDNS and custom hostnames stay untouched (built: plan Tasks 1–2). New state
  (`AdGuardPhoneDeviceUse.UnknownDevice`): **the phone points at an AdGuard device that this account doesn't have**
  (deleted on the website, or another login's device; one account's list can't tell them apart) → a line on the
  Devices list, no write. Slice 7
  part 2 builds the list, add, and the device page **core** (protection switch, addresses with copy, Use on this
  phone, remove); everything else on this page is Slice 8. Plan: `2026-12-13-adguard-devices-and-phone-use.md`.
- **Progress 2026-12-13 (plan Task 3):** the Devices list (type, "This phone", "Protection off", the unknown-device
  line, "N of M devices on your plan") and **Add device** (name + type) are built, with the Settings row. Two
  differences from this section: the add dialog has **no server picker** (the device goes to the server the page shows;
  the dialog names it), and rows show **no last activity or protocol** yet (needs `stats/devices`, Slice 8). After
  adding, the new device is shown in the list; opening it waits for the device page (Task 4). Not seen on a phone.
- **Progress 2026-12-15 (plan Task 4c):** the **device page** is built, in the website's order (read live, signed in):
  protection switch; **Use on this phone** card (or the way to Activation without the permission); Device type, name and
  server (dialogs; server only with two or more servers); Connection information (last activity, 90 days); Encrypted
  DNS server addresses (Private DNS hostname, DoT, DoH, DoQ; a tap copies); Plain DNS server addresses (dedicated IPv4
  or "No dedicated IPv4 addresses available", dedicated IPv6); Actions → Remove device (the website's warning, plus the
  Private DNS warning when it is this phone's device). A Devices row opens its page. Not here (plan Task 4 revision,
  "Left for later"): DoH with authentication, linked IP, clear logs/statistics, connection protocol, dedicated IPv4
  Assign. Not seen on a phone.

- **Revision and built 2026-12-26 (Slice 8.9, plan `2026-12-26-adguard-device-extras.md`):** numbers per device with a period menu, protocol, a way to Logs, the DoH password, "Set up this device" with the Apple profile. "Deny other protocols" doesn't deny: the device's other addresses go on **unfiltered**. So the app asks with that sentence, doesn't offer it for this phone's device, and Home and this page stop saying "protected" when it is on. A new password leaves the
  old address unfiltered as well. Assign for dedicated IPv4 → C7 (a paid plan is needed); Setup ID → 8.9b.
- **Built 2027-01-01 (Slice C6c, plan `2026-12-31-adguard-linked-ip.md`):** "Linked IPv4 address", a page of its own behind the last row of Plain DNS server addresses, and behind a row of "Set up this device" for TVs, consoles and routers. In the order of what is to be done: the address with one button, the two DNS servers, DDNS, the link for scripts, Unlink.

### 7.12 Stats tab (AdGuard) — web: Statistics, Traffic destination, Companies
**Built 2026-12-23 (9a); corrected the same day:** plan `2026-12-23-adguard-stats.md` wins for the tab itself: a row tap opens Logs directly with the same period and filters, no details sheet;
no comparison with the previous period (that is Home's); "See all" comes with the Companies and Destinations pages (9b).
  **Both pages below: built 2026-12-24 (9b); plan `2026-12-24-adguard-companies-destinations.md` wins** (all rows in one read, both sorts for API keys too, destinations from the official call, a sheet per row).
- **Header:** time chips (Last hour · 24 hours · 7 days · 30 days · 90 days); filter row: Server (the one being
  configured, changeable), Device, Country (sheets).
- **Cards, in the web's order:** Requests chart (`TotalQueriesCard` + `WavyLineChart`: requests and blocked; "Blocked
  12 (0.4 %) of 3,120") · Request types (percent card: Advertising, Trackers, Social media, CDN, Other) · Top companies
  · Top destinations (flags) · Top domains · Top blocked categories (when parental control is on) · Top blocklists ·
  Top clients (ASN; password logins) · Encrypted requests (password logins). Each list card: 5 rows + "See all".
- **Data:** password logins: one P `stats/general?timespan&dns_servers&devices&countries` for all cards; API key: O
  `stats/time`, `categories`, `companies`, `countries`, `domains`, `blocked_parental_categories`, `filter_lists` in
  parallel. "See all": O per-dimension endpoint with cursor paging (both logins).
- **Companies page** (from the companies card): highlight cards "Top requested" / "Top blocked"; sort toggle
  (requests / blocked — blocked only with password logins); rows expand to domains count, top domain, top blocked
  domain (O `stats/companies/detailed`).
- **Destinations page:** ranked country list with share bars (no map: no map library, CLAUDE.md §7).
- **Actions:** a row tap opens the details sheet (`StatItemDetailsBottomSheet`) with "Show in Logs" (pre-filtered).
- **States:** "Not enough data yet. Keep using your devices to see statistics here." per card; per-card loading/error;
  cache per (account, server, device, country, range) as `StatsViewModel`.

### 7.13 Logs tab (AdGuard) — web: Query log
**Built 2026-12-23 (10.1 list and details, 10.2 all filters: plan `2026-12-23-adguard-log-filters.md`); corrected the same day** (plan §0.16; `2026-12-23-adguard-logs.md` wins): no 24-hour default; adult sites and threats
that AdGuard logs as "Modified" show as **Blocked**; lookups of one visit are one row; All / Blocked chips with the list
(10.1), search, device and period next (10.2), then Block / Unblock (10.3); Clear log with the destructive actions (C4).
**10.3 (built 2026-12-23):** plan `2026-12-23-adguard-log-rules.md` wins over the actions below: "Related rules" with **Remove rule**, **Block** / **Unblock
domain** for this site only, **Create rule** with the domain level, Undo.

- **List:** status icon (blocked / allowed by rule / modified / processed), domain, time, device, reason line
  ("Blocklist: AdGuard DNS filter", "Your rule", "Security: phishing", "Parental: YouTube", "Paused by schedule"…);
  infinite scroll (cursor), pull to refresh, optional auto-refresh every 30 s while visible (switch in the filter
  sheet; off by default to save battery and requests).
- **Filters** (sheet): search (debounced 300 ms), time range, status, device, server, country, company, category.
- **Detail sheet** (`BottomSheetDetailRow`s): domain, time, device, server, company, request type, response, protocol,
  DNSSEC, blocklist + rule; "Show network details" → client IP, ASN, network, countries; actions **Block domain** /
  **Allow domain** (adds a user rule, §7.8), Copy domain, Copy rule.
- **Toolbar:** "Clear log" (whole account, destructive dialog says so; O `DELETE /query_log`).
- **Data:** O `query_log?timespan|time_from…&cursor&limit=50&…` joined with device/server names from the cached lists
  (or P `query_log/scrollable` with inline names for password logins — decided in the Logs slice by measuring both).

### 7.14 AdGuard account page — web: Account, Billing (read), User preferences (API keys)
- **Shows:** label ✎; e-mail; sign-in method ("E-mail and password" / "API key"); plan "Starter (free)" + expiry
  (O `account/license`); usage bars for all six limits (O `account/limits`); **Logs and statistics** (password
  logins, P `account/settings`): Log DNS requests switch, Log retention (radio: 24 hours … 90 days), Statistics
  retention, Time zone (list, P `account/timezones`), Weekly statistics e-mails switch; **Custom domains** and
  **Dedicated IPv4** (read-only lists; Starter: "Not in your plan" + website link); **API keys** (password logins: list,
  create — shown once with copy, delete); "Manage plan on the website"; **Sign out** (password: O `revoke_token` then
  local delete; API key: local delete + "The key stays valid until you delete it on the website").
- **Actions:** Export logs (P `query_log/download` = e-mailed ZIP; text says it goes to the e-mail address) — password
  logins.
- **Corrected 2026-12-30** (measured; plan `2026-12-30-adguard-account-settings.md`): six retention values, from None over the last hour to 90 days. A shorter one deletes at once: a question, no *Undo*. The website doesn't say how often the reports come, so neither does the app. The log is saved as a file (P `query_log/download_link`), if the owner agrees (AS1). **Built 2026-12-30 (C6.1):** the settings, with the time zones on a page of their own; "Actions" holds what clears. **Built 2026-12-31 (C6.2):** *Export logs* above it (AS1: yes): a dialog with the format, Android's "Save as", the row shows that it is saving. Only here, not in the Logs tab, whose filters it wouldn't follow.

## 8. What is deliberately not in the app

| Web feature | Why not | Instead |
|---|---|---|
| Billing, Buy, promo, trial, survey | not DNS management; payment belongs on the website | "Manage plan on the website" link |
| Theme, language (website preferences) | the app has its own | — |
| DNS accounts list, account switcher of a login | team accounts later (D17). Members and custom domains: planned since D23 (slice 8c) | — |
| ~~Setup ID (AdGuard's own apps)~~ planned since D23 (slice 8.9b), created only on a tap | — | "Set up another device" addresses |
| `.mobileconfig` downloads | iOS/macOS only | addresses + share |
| World map | no map library (CLAUDE.md §7) | Destinations list |
| Rate limit settings | Team/Enterprise only, `null` on Starter (F-E) | revisit with team accounts |

## 9. Build order

**Order: plan §0.16 (2026-12-23), then §0.15 (2026-12-23, D22), then §0.14, then §0.13 (2026-12-19), then §0.12, §0.11 and §0.10 (2026-12-18), then §0.9 (2026-12-17), win over the rows below.** §0.10 adds Slice 8.1b
(settings snapshot and list-edit path) and builds the pages as 8.5, 8.6, 8.7, 8.4, 8.3, 8.2. §0.9: row 1 is done (2026-12-15); recommended next is row 3
split into 8.1–8.9, then Logs (row 6), then Home (row 2, its account-page part was built 2026-12-01), as milestone
M1 (D20, D21, decided by the owner 2026-12-17). Slices follow plan §0.8 (2026-12-13; it replaces §0.7's order and splits row 1's
devices work, see §7.11's revision note); each slice = its own plan task list, tests first, gate, CHANGES, previews, "not seen on a
phone". Shared models are extracted just in time (C6), private reads added with the screen that needs them (C7),
`tools/adguard-api` drift check before each private read.

| # | Slice | Screens | New data |
|---|---|---|---|
| 1 | **7 — sign-in and use on this phone** | §7.1, §7.2, §7.4 (list + choose), §7.11 device page core ("Use on this phone", addresses), Change Account for both services | `adGuardPrivateDnsHostname`, `PrivateDnsLink`, account label from `accounts` (F-C) |
| 2 | **6 (reduced) — shell** | Settings main page AdGuard groups, §7.3 Home (O parts), §7.14 account page (O parts), service badge | — |
| 3 | **8 — settings pages** | §7.6 security, §7.5 advanced, §7.10 access, §7.8 rules, §7.7 blocklists (built-in), §7.9 parental (switches, schedule, services), §7.11 devices list/add/edit, §7.4 create/rename/delete | AdGuard settings registry; `AdGuardSchedule` (2026-12-19; was `AdGuardScheduleValidation`), `AccessClientValidation` |
| 4 | **8b — private settings** | parental categories + service groups, custom blocklists, check a domain, server/device actions, account log settings, API keys | `AdGuardWebApi` (private, password logins only) |
| 5 | **9 / 9b — Stats** | §7.12 (O first, then P one-call + extra cards), Companies, Destinations, Home private parts | `StatsRow`/period models just in time |
| 6 | **10 / 10b — Logs** | §7.13 | `LogItem` model just in time |
| 7 | **11, 12** | tile/notification wording, release readiness (R8 check of every AdGuard DTO in a release build) | — |

## 10. Decisions for the owner

| # | Question | Recommendation |
|---|---|---|
| Q1 | Approach A (same app, per-service pages on shared components)? | **A** |
| Q2 | API-key accounts: keep them with official-only features and a note (§4.3), or only offer e-mail/password? | **keep both** (Google/Apple/Facebook users have no password) |
| Q3 | Server Actions export/import/reset/remove-all and account API keys are powerful private writes. In v1, or website link only? | **v1: export, clear statistics, API keys; reset/import/remove-all as website links** (rarely needed, highest risk). **Changed 2026-12-23 (D22): all of them are built in the app**, plan §0.15 C4 |
| Q4 | Logs auto-refresh (web: 30 s) — offer it (off by default) or leave it out? | **offer, off by default** |
| Q5 | Home server cards with per-device switches (web Dashboard) — on Home, or only on the Devices page? | **Home shows servers with their switch; device switches on the Devices page** (keeps Home short) |
