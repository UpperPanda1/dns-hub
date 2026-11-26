# AdGuard DNS integration and a service-neutral DNS Hub — plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans (inline, no subagents: CLAUDE.md §3).
> Work slice by slice, in order; every commit passes the gate (CLAUDE.md §6) and follows CLAUDE.md §5 and §8–§11.
> Before the first commit of any slice that changes what the user sees, run `ui-consistency:finding-patterns` once
> for that screen family and follow `ui-consistency:implementing` / `verifying` (§9.4).

**Status (2026-11-26): pending decisions D10–D14 (§11).** Slices 0–2 don't depend on them and are ready once the
owner says "go" (Slice 0 also needs the test API key). A ready plan is not permission to commit or push
(CLAUDE.md §3).

**Goal:** DNS Hub manages **NextDNS and AdGuard DNS** side by side, through their APIs, with one consistent
interface, and with a few deliberate touches that make it feel like its own app rather than ADNS with an extra
service.

**Architecture:** ADNS's layering (CLAUDE.md §8). A service-neutral middle (accounts, credentials, plain dashboard
models) with one adapter per service (`data/nextdns/…`, `data/adguard/…`). Shared screens take plain models.
Service-specific screens exist where the concepts differ.

**Tech stack:** unchanged (CLAUDE.md §7): no new library. Host added: none (`api.adguard-dns.io` is already in
`docs/API.md` §1).

**Spec and evidence:** `docs/API.md` §3 (AdGuard, every endpoint, **[live 2026-11-26]**), §4 (concept mapping),
§5 (open questions); `PROJECT.md` §5.3 (several accounts), §5.4 (AdGuard); CLAUDE.md §11 (security rules). The code
facts below were read on 2026-11-26 at commit `3694fa6`.

## Contents

1. [The app today](#1-the-app-today)
2. [Target experience (UI/UX)](#2-target-experience-uiux)
3. [Architecture](#3-architecture)
4. [AdGuard feature by feature](#4-adguard-feature-by-feature)
5. [Avenues the request didn't name](#5-avenues-the-request-didnt-name)
6. [Acceptance criteria](#6-acceptance-criteria)
7. [Slices](#7-slices)
8. [Risks](#8-risks)
9. [Verification](#9-verification)
10. [Documentation](#10-documentation)
11. [Decisions](#11-decisions)
12. [Self-review](#12-self-review)

---

## 1. The app today

### 1.1 Layout [src, read 2026-11-26]

```
OnboardingActivity   Welcome → Provider → (Preset | ProviderLogin) → ActivationMode → ActivationMethod → Adb|Shizuku → Success
ProviderLoginActivity  Login (password / API key / 2FA) → profile choice (ProfileOptionsPage)
MainActivity  bottom tabs (MainTab): Home · Stats · Logs · Settings
  Home       big Private DNS switch, "Goooodbye, Ads!" / "Blocker Disabled", server name, running time (HomeScreen.kt)
  Stats      period chips, device selector, TotalQueriesCard + WavyLineChart, list/percent cards (StatsScreen.kt)
  Logs       paged list, filters, detail sheet, add to allow/deny list (LogsScreen.kt, 727 lines)
  Settings   SettingsViewModel.Page (14 pages) routed by SettingsTabRouter.kt:
    MAIN       Provider settings (change provider, account) · NextDNS profile settings (setup, security, privacy,
               parental, allowlist, denylist, general) · Toggling (mode, notifications, Wi-Fi rules, tile) ·
               App (activation, language, appearance) · About (MainSettingsScreen.kt:191-330)
    ACCOUNT_SETTINGS, SETUP, SECURITY, PRIVACY, PARENTAL_CONTROL, SETTINGS_PAGE, GENERIC_LIST, PROVIDERS,
    ACTIVATION, NOTIFICATIONS, WIFI_RULES, LANGUAGE, APPEARANCE
```

Shared building blocks (`ui/components/`): `ExpressiveCard`, `SegmentedSettingRows` (`ToggleSettingRow`,
`NavigationSettingRow`, `ResourceSettingRow`, `RadioSettingRow`), `DnsSwitch`, `WavyLineChart`, `StatsCards`,
`ListIconView`, `AdnsPullToRefresh`, `FloatingMenu`, dialogs (`BaseDialog`, `FormDialog`,
`DestructiveConfirmationDialog`), `ProfilesList`. Theme: `AdnsTheme` (system/light/dark/OLED, dynamic colour),
`FontFamily.Default`, a blue static scheme (`Color.kt`).

### 1.2 Where the app is bound to NextDNS (what "less NextDNS-focused" has to change)

| Binding | Evidence | Consequence |
|---|---|---|
| Stats/Logs tabs exist only if Private DNS = NextDNS **and** a NextDNS session **and** a profile | `domain/AppCapabilities.kt:44-55` (`isNextDns`, `canManageNextDns`) | an AdGuard user would never see Stats/Logs |
| Activation mode named for NextDNS | `ActivationMode.NextDnsControlOnly` (`ActivationModels.kt:5`) | "dashboard only" must cover any service |
| Selected profile = parsed from the Private DNS hostname | PROJECT.md §5.2 (`enhanced_url` read in 4 places) | picking a profile writes system DNS; can't hold an AdGuard server/device |
| One credential, one session | `TokenManager` (one `api_key`), `NextDnsSessionManager` singleton, `ApiClient.init` with one `apiKeyProvider` | no second account, no second service |
| "Shared" screens import NextDNS types | `GenericSettingsScreen.kt:44-54` (NextDNS setting specs), `GenericListScreen.kt:76-83` (`NextDnsResourceItem`), `LogsScreen.kt:80-85` (**DTO** `NextDnsLogEntry`, `nextDnsFaviconUrl`), `StatsScreen.kt:77-81` (`AnalyticsPeriod`, `NextDnsDeviceItem` DTO), `StatsCards.kt:32-38` | breaks CLAUDE.md §9 "shared UI takes plain models"; AdGuard can't reuse them as they are |
| Labels from NextDNS's catalog | `Locales.getString(…)` (164 uses; D6) | AdGuard labels must be our strings |
| Domain icons from `favicons.nextdns.io` | 8 files (`StatsParsing.kt`, `NextDnsResourceMapping.kt`, `LogsScreen.kt`, `TrackerInsightsCard.kt`, …) | must never run for AdGuard data (privacy) |
| Sign-in screens are NextDNS-only | `LoginPage.kt` (`NextDnsLoginMode`, link to my.nextdns.io), `ProviderLoginViewModel` | AdGuard needs its own fields and 2FA step |
| Copy | 29 of 432 strings mention NextDNS; `adns_uses_your_credentials…` | wording per service |
| Provider id clash | `ProviderId("adguard")` = public AdGuard resolver preset (`DnsProviderCatalog.kt:88`) | the managed service needs its own id |

### 1.3 What already works for us

`ApiResult` + `nextDnsApiCall` (rethrows cancellation, maps IO/other errors), the registry pattern
(`NextDnsSettingRegistry`, `NextDnsResourceRegistry`, `StatsRegistry`), `ListIcon` (`Url`, `BuiltIn`, `Text`,
`None`), country flags, `PrivateDnsHostname.parse`, `PrivateDnsController` (write + verify), the per-scope card cache
in `StatsViewModel`, `ProfileRole` (read-only shared profiles). The plan reuses all of them.

---

## 2. Target experience (UI/UX)

**Principle:** ADNS's Material 3 Expressive look stays the base (D4). We change **structure and wording** so every
screen answers "which service, which account, which profile am I looking at?", and add a few signature touches
(§2.7). Everything is reported as "not seen" until the owner opens it on a phone.

### 2.1 Navigation

Bottom tabs stay **Home · Stats · Logs · Settings** (familiar, already built). What changes:
- Stats and Logs appear when the **active account has a selected profile**, for either service (not when Private
  DNS happens to be NextDNS).
- A **context chip** sits at the top of Stats, Logs and the Settings pages that belong to a profile:

```
┌─────────────────────────────────────────────┐
│ (A) Home · AdGuard DNS ▾      Main server ▾  │  ← service shape + account label · profile/server
└─────────────────────────────────────────────┘
```

  Tapping the left part opens the **account sheet**; the right part opens the **profile sheet** (servers for AdGuard,
  profiles for NextDNS). Until several accounts exist (Slice 3) the sheet lists the one account per service plus
  "Add account".

### 2.2 Account sheet

```
Accounts                                   
 (N) Personal · NextDNS            ✓ active
 (A) Family · AdGuard DNS
     Team "Acme" (viewer)                    ← extra account reachable through X-Account-Id
 ＋ Add account
```

- Each row: the service's shape badge (§2.7), the label (typed by the user, default = e-mail), the service name, a
  "read-only" chip for VIEWER/shared access.
- Switching accounts **never** writes Private DNS (PROJECT.md §5.3).

### 2.3 Home: "Protection" hub

ADNS's large switch and headline stay at the top. Below them, a new **Connected card** (an `ExpressiveCard`):

```
 Protected                         [ ● ]   ← DnsSwitch (unchanged)
 ─────────────────────────────────────────
 (A) AdGuard DNS · Family
     Server: Main · Device: Pixel 8
     Last 24 h: 12,480 queries · 18 % blocked   ›
     ✓ This phone uses this device             ← verification line
```

- Shows the account/profile/device that Private DNS is **linked** to (not the active dashboard account).
- The 24 h line is one request (`stats/time` with `LAST_HOUR_24`, AdGuard; `analytics/status`, NextDNS) and is
  cached for the session. Tap → Stats for that profile.
- Verification: NextDNS uses the existing `test.nextdns.io` probe. AdGuard has no probe in the API; the line compares
  the system Private DNS hostname with the device's DoT hostname ("Private DNS points at this device" vs "points
  elsewhere").
- With a public preset (Cloudflare, AdGuard public…) the card shows the preset name and "Not managed by an account".
- Headline text: ADNS's playful "Goooodbye, Ads!" is replaced by a status that says what is true
  ("Protected" / "Not protected"), with the playful line kept as the subtitle (D12).

### 2.4 Settings main page, regrouped

```
Settings
 Accounts            (A) Family · AdGuard DNS ›       ← account page: label, e-mail, plan & usage, sign out
 Main server         Protection, Security, Filter lists,  ← pages from the active service's registry
                     Parental control, Rules, Access,
                     Devices, Advanced, Set up other devices
 This phone          Private DNS link, Toggling mode,     ← today's "Toggling settings" + provider choice
                     Notifications, Wi-Fi rules, Tile
 App                 Activation, Language, Appearance
 About
```

For NextDNS the profile group lists today's pages (Setup, Security, Privacy, Parental, Allowlist, Denylist, General).
The group title is the profile/server name, so the user always sees what they are editing.

### 2.5 Shared screen behaviour (both services)

- **Toggle pages** come from a registry per service and render with `SegmentedSettingRows` (as today).
- **Writes are optimistic with rollback:** the switch moves, the request runs, a failure moves it back and shows a
  snackbar with a retry ("Couldn't save. Check the connection and try again."). Same for both services.
- **Read-only** profiles (NextDNS shared role, AdGuard VIEWER) show a banner and disabled controls; no write is sent.
- **Errors** come from string resources: offline, limit reached (`FIELD_REACHED_LIMIT`, 429), plan doesn't include it
  (`INSUFFICIENT_LICENSE_TYPE`), signed out (expired), unknown. Never raw server text.
- **Empty states** say what to do ("No devices yet. Add this phone.").
- **Pull-to-refresh** on every list (`AdnsPullToRefresh`).
- **Accessibility:** merged semantics on rows, `Role.Switch`, content descriptions for badges and status icons,
  200 % font scale, ≥ 48 dp targets (CLAUDE.md §9).

### 2.6 Stats and Logs, shared layout

- **Stats:** period chips show only the service's periods (NextDNS 30m/6h/24h/7d/30d/3M; AdGuard 1h/24h/7d/30d/90d);
  device filter; `TotalQueriesCard` + `WavyLineChart`; then list and percent cards from the service's stats registry.
  A tap on a row opens the existing details sheet.
- **Logs:** one row layout: status icon (blocked/allowed/modified/normal), domain, time, device, reason line
  (NextDNS reason; AdGuard filter name or rule, "Security", "Parental: service", "Schedule", …). Filters per
  service. Actions in the detail sheet: NextDNS "Add to allowlist/denylist"; AdGuard "Block domain"/"Allow domain"
  (adds a user rule) and "Copy rule".

### 2.7 Signature touches (what makes it ours) — D12

1. **Service shapes, not logos.** Each service gets a badge built from material3's `MaterialShapes` (in
   `material3:1.5.0-alpha16`, built on `graphics-shapes`; `Cookie9Sided` and `Clover4Leaf` exist [lib, read
   2026-11-26]), e.g. NextDNS = Cookie9Sided, AdGuard = Clover4Leaf, with the service's first letter.
   No trademarked logos in the app.
2. **Context chip** everywhere a profile matters (§2.1).
3. **Connected card** on Home (§2.3).
4. **Honest headline** on Home (§2.3).
5. **Usage bars** for AdGuard limits on the account page (devices 3/10, servers 1/5, rules …), using
   `LinearWavyProgressIndicator` (present in `material3:1.5.0-alpha16` [lib, read 2026-11-26]).
6. **Neutral copy:** onboarding welcome "Manage NextDNS and AdGuard DNS, and switch Android's Private DNS";
   no "ADNS uses your credentials…" (`adns_uses_your_credentials…` strings get our wording).

Colours stay the app's scheme (and dynamic colour). Service shapes use `primaryContainer`/`tertiaryContainer`, never
brand colours, so they work in all four themes.

---

## 3. Architecture

### 3.1 Packages (new and changed)

```
domain/account/        AccountId, DnsService {NEXTDNS, ADGUARD}, Account, AccessLevel
domain/dashboard/      plain models for shared UI: ProfileSummary, SettingRow, ListEntry, StatsPeriod,
                       StatsTotals, StatsSeriesPoint, StatsRow, LogItem, LogStatus, LogPage   (no android.*)
data/account/          AccountStore (plain prefs, no secrets), CredentialStore (Tink, one entry per AccountId),
                       Credential (sealed: NextDnsApiKey, AdGuardApiKey, AdGuardOAuth), migration of today's key
data/network/          ApiClient: one shared base client; per-request account tag; host-exact credential
                       interceptors (network interceptors); AdGuardTokenAuthenticator
data/adguard/api/      AdGuardApi (Retrofit), AdGuardAuthApi (form posts, no auth), DTOs (all nullable,
                       @SerializedName), adGuardApiCall, AdGuardErrorParser, AdGuardResponseMapper
data/adguard/auth/     AdGuardAuthRepository, token response classifier, AdGuardSessionState
data/adguard/<area>/   servers, settings (AdGuardSettingRegistry), devices, filters, parental (schedule
                       validation), rules, access, stats (AdGuardStatsRegistry), logs, account (limits, license)
data/nextdns/…         unchanged layout; adapters that produce domain/dashboard models
viewmodel/adguard/     one ViewModel per AdGuard screen (plain ViewModel + factory, CLAUDE.md §8)
ui/screens/adguard/    AdGuard-only screens (rules, access, devices, schedule, filter lists, advanced)
ui/components/         ServiceBadge, ContextChip, AccountSheet, ConnectedCard, UsageBar (+ previews)
```

### 3.2 Accounts and credentials (shared with Phase 3 "several accounts")

- `Account(id: AccountId, service: DnsService, label: String, email: String?, adGuardAccountId: Int?,
  accessLevel: AccessLevel)`. `AccountStore` = list + active id in plain prefs (file `accounts.xml`).
- `CredentialStore`: Tink AEAD, Keystore master key (the `TokenManager` pattern), entry key = `AccountId`; file
  `credentials.xml` + keyset file. Delete account = delete entry + cached data. **Excluded from cloud backup and
  device transfer** (CLAUDE.md §11; roadmap Task 2.3 names the files).
- Migration (one time, tested): today's `secure_prefs` `api_key` + `email` → one NextDNS `Account`, then the old
  entries are removed. Failure to decrypt → no account (user signs in again), never a crash.
- `X-Account-Id`: one AdGuard **login** can reach several AdGuard **accounts** (`GET /accounts`). DNS Hub models
  each reachable account as its own `Account` sharing one credential entry (`credentialId`), so the switcher lists
  them and each request sends its `X-Account-Id`. Sign-out of the login removes all of them (with a confirmation that
  lists them).

### 3.3 HTTP

- One `OkHttpClient` built from today's `baseClient` (User-Agent, `Accept`, timeouts, shared `Dispatcher`).
- Every authenticated request carries `tag(AccountId::class.java, id)` (Retrofit 3.0.0 `@Tag` parameter, present
  [lib, read 2026-11-26]).
- `AdGuardCredentialInterceptor` (**network** interceptor): only if `url.host == "api.adguard-dns.io"` exactly,
  reads the tagged account's credential, sets `Authorization: ApiKey …` or `Bearer …` and `X-Account-Id` when the
  account has one; otherwise strips both headers.
- `AdGuardTokenAuthenticator` (OkHttp `Authenticator`, blocking): on 401 for an OAuth account, under a per-account
  `ReentrantLock`: re-read the stored token; if it changed since the request, retry with it; else refresh with
  `AdGuardAuthApi` (a client **without** the interceptor/authenticator), store, retry once. Give up (return `null`)
  if the request already carried a retry header, the refresh fails, or the account is gone. API-key accounts: no
  refresh; 401 → expire the account **if the key that was sent is still the current one** (same rule as roadmap
  Task 2.2).
- NextDNS keeps its interceptors; Slice 3 moves its key lookup to the account tag as well.
- **User-Agent for AdGuard:** `DNSHub/<version> (Android)` instead of the desktop-Chrome string NextDNS needs for
  its dashboard login (my call: the official API has no reason for a browser UA; no personal data in it).
- `Accept-Language` from the app language on AdGuard requests (filter list names are localised) [verify that the
  header is read].

### 3.4 Results and errors

`adGuardApiCall { }` = the NextDNS twin: rethrow `CancellationException`, `IOException` → `NetworkFailure`, other →
`SerializationFailure`. `AdGuardErrorParser` turns `ErrorResponse` into `ApiResult.ServerFailure(status,
problems = [ApiProblem(code, field)])`; empty 401 → `ServerFailure(401, [])`. A pure function
`adGuardProblemKind(result): AdGuardProblem` maps to `Offline`, `Expired`, `LimitReached(field?)`,
`PlanRequired`, `Forbidden`, `Invalid(fields)`, `NotFound`, `Unknown` for the UI strings. `ApiResult` moves from
`domain/nextdns/` to `domain/` in a refactor-only commit (both services use it).

### 3.5 Dashboard models (the service-neutral middle)

| Plain model (`domain/dashboard`) | NextDNS adapter | AdGuard adapter | Used by |
|---|---|---|---|
| `ProfileSummary(id, name, isDefault, deviceCount?, readOnly)` | profiles | `DNSServer` | profile sheet, context chip, Home |
| `SettingRow` spec: `Toggle`/`Select`/`Number`/`Navigation` with `id`, `title: UiText`, `summary`, `value`, `enabled`, `visibleWhen` | `NextDnsSettingRegistry` (labels via catalog) | `AdGuardSettingRegistry` (our strings) | settings pages |
| `ListEntry(id, title, subtitle, icon: ListIcon, active, meta)` | `NextDnsResourceItem` | filter lists, web services, categories, devices | list screens |
| `StatsPeriod(id, label)` + `supportedPeriods` per service | `AnalyticsPeriod` | `StatsTimespan` | period chips |
| `StatsTotals(queries: Long, blocked: Long)`, `StatsSeriesPoint(timeMillis, queries, blocked)` | `analytics/status;series` | `stats/time` | total card, chart |
| `StatsRow(key, label, icon, value: Long, share: Float?)` | `StatRow` | domains, companies, devices, countries, categories, filter lists, parental | list cards |
| `LogItem(id, timeMillis, domain, status: LogStatus, reason: UiText?, deviceName?, protocol?, icon)` | `NextDnsLogEntry` | `QueryLogItem` | Logs list and sheet |

`UiText` = `Res(@StringRes)` | `Catalog(path)` | `Plain(String)`: resolved in the composable, so the NextDNS catalog
(D6) and our strings can share a row type.

### 3.6 Capabilities

`AppCapabilityInputs` becomes `(activation, linkedProvider: DnsProviderSelection, activeAccount: Account?,
activeProfileSelected: Boolean)`. `showStats = showLogs = activeAccount != null && activeProfileSelected`.
`ActivationMode.NextDnsControlOnly` → `DashboardOnly` (Kotlin name only; `storageValue` stays
`"nextdns_control_only"`, so no data migration). "Incompatible provider" (`AppCapabilities.kt:49-50`) is replaced by:
dashboard-only mode with no account → onboarding asks to add one. Pure function, test table first (Slice 5).

### 3.7 Private DNS link

A separate setting `PrivateDnsLink(accountId, profileId, deviceId?, hostname)` (plain prefs). New enhanced provider
`ProviderId("adguard_account")` next to `nextdns`. "Use on this phone":
- NextDNS: as today (profile hostname, optional device name).
- AdGuard: choose server → choose a device of that server **or** "Create a device for this phone" (`POST /devices`,
  `device_type: ANDROID`, name = `Build.MODEL`, editable) → hostname from `dns_over_tls_url` → `PrivateDnsController`
  writes and verifies (existing code). Moving a device to another server (`PUT /devices/{id}` `dns_server_id`) keeps
  the same hostname, so "switch server for this phone" needs no Private DNS write.

---

## 4. AdGuard feature by feature

Each row: requests (`docs/API.md` §3.3), what is shown, how it is changed, validation, edge cases. "Re-read" = `GET
…/settings` after the write.

### 4.1 Add an AdGuard account

| Step | Requests | Screen |
|---|---|---|
| Choose method | — | "API key (recommended)" / "E-mail and password". Note: Google/Apple sign-in accounts need an API key; link to the API keys page (browser) |
| API key | `GET /oapi/v1/user` | key field (masked, paste button); 401 → "This key isn't valid" |
| Password | `POST /oauth_token` (`grant_type=password`) | e-mail + password; `2fa_required` → code step (6 digits, numeric keyboard, auto-submit); `bad_credentials` → "E-mail or password is wrong"; other 401 with code sent → "Code is wrong" |
| Accounts behind the login | `GET /oapi/v1/accounts` | if more than one: checklist of accounts to add (own account preselected; VIEWER marked read-only) |
| Label | — | defaults to the e-mail / organisation name; editable |
| First server | `GET /v2/dns_servers` (all pages) | server list (default first), "New server" |
| Use on this phone (optional) | `GET /v2/devices?dns_servers=<id>`, maybe `POST /devices` | §3.7 |

Password and code live only in ViewModel state, are cleared after each attempt and never use `rememberSaveable`
(CLAUDE.md §11). Process death during sign-in → the flow restarts at "Choose method" (only non-secret choices are
saved).

### 4.2 Servers (profiles)

- **List:** `GET /v2/dns_servers` following `navigation.next` (cap 20 pages; servers per account are few). Row: name,
  "default" chip, `devices_count`, protection on/off.
- **Create:** `POST /dns_servers {name}` (1–64 chars, trimmed); check `account/limits.dns_servers` first and show
  "limit reached" instead of a failing request; 429 → same message.
- **Rename:** `PUT /dns_servers/{id} {name}`. **Delete:** `DELETE /dns_servers/{id}`, hidden for `default`; the
  confirmation says "Its devices move to <default server>".
- **Protection switch** on the server header: `{"protection_enabled": bool}`.

### 4.3 Security (`safebrowsing_settings`)

Toggles: group switch `enabled`; then (disabled while the group is off) dangerous domains, newly registered domains,
typosquatting, homoglyph protection. Plus "Blocking answer for security blocks" (`blocking_mode_settings`, same
editor as §4.8). Body example: `{"safebrowsing_settings":{"block_nrd":true}}`.

### 4.4 Filter lists

- Data: `filter_lists_settings` (enabled flags) joined with `GET /v2/filter_lists` (names, description, rules
  count, updated, tags, categories; custom lists with sync/availability status).
- Screen: master switch (`filter_lists_settings.enabled`); sections by category (`GENERAL`, `SECURITY`, `REGIONAL`,
  `OTHER`); search; each row = `ToggleSettingRow` with rules count and "updated 3 days ago". Custom lists: read-only
  status chip (Normal / Failing / Too large / Disabled; Not ready / Over limit) and "Manage custom lists on the
  website".
- Write: read-modify-write of the full `filter_list` until §3.5 of API.md is verified; then the smallest correct form.
- Row tap → sheet with description, homepage (browser), source URL (copy).

### 4.5 Parental control

- Toggles: `enabled` (group), adult sites, search engines safe search, YouTube safe search.
- **Blocked services:** `GET /oapi/v1/web_services` (id, name, svg) joined with `blocked_services`; searchable list,
  toggle per service. Icons: D13.
- **Blocked categories:** `GET /parental_control_categories` (ids) + our strings for known ids, id as fallback.
  Because the API can't read them back, the screen shows the switches **only after Slice 0 confirms a way to read
  them**; otherwise it shows "Set categories on the website" (no write-only switches that might show the wrong state).
- **Schedule** (`screen_time_schedule`): a week view, one row per day, up to 5 periods each; "All day" shortcut
  (00:00–23:59); copy a day to other days. Wording: "Block during these times" (AdGuard = blocked time; NextDNS's
  recreation = allowed time, so the two editors must never share wording). Validation (pure, tested
  `AdGuardScheduleValidation`): ≤ 5 periods, `start ≤ end`, no overlap including touching boundaries, no
  cross-midnight, hours 0–23, minutes 0–59. Send `periods` only.

### 4.6 Rules (`user_rules_settings`)

- Screen: master switch; count and limit (`rules_count` / `account/limits.user_rules`); list of rules (monospace),
  search; add/edit/delete; "Block domain" and "Allow domain" helpers that turn `example.org` into `||example.org^` /
  `@@||example.org^`; free-form rules allowed (≤ 1024 chars; trimmed; duplicates refused; empty refused).
- Write: the full `rules` list (`{"user_rules_settings":{"rules":[…]}}`), then re-read. Optimistic UI with
  rollback. `FIELD_REACHED_LIMIT` → "Rule limit reached (N)".
- From Logs: "Block/Allow this domain" uses the same helpers.
- Validation is light by design: AdGuard's rule syntax is large; the server is the judge (400 → "This rule isn't
  valid" with the field index if given).

### 4.7 Access (`access_settings`)

Master switch; "Allowed clients" and "Blocked clients" (IP, CIDR or ASN, one per row, validated by a pure
`AccessClientValidation`: IPv4/IPv6, CIDR prefix ranges, `AS12345`/`12345` [verify the accepted ASN form]); "Blocked
domains" (≤ 1024 chars each); "Block known scanners" toggle. Note text: "Allowed clients win over blocked clients".
Limit: `account/limits.access_rules` counts blocked clients + blocked domain rules.

### 4.8 Advanced

- **Blocking answer** (`blocking_mode_settings`): radio list Default (`NONE`? [verify which value the website calls
  "default"]), Null IP, REFUSED, NXDOMAIN, Custom IP (then IPv4 and IPv6 fields, validated).
- **Blocked answer TTL** (`block_ttl_seconds`, 0–3600, number field with stepper).
- Toggles: block Chrome prefetch proxy, block Firefox canary, block iCloud Private Relay, log IP addresses
  (`ip_log_enabled`), allow automatic device connection (`auto_connect_devices_enabled`).

### 4.9 Devices

- List (`GET /v2/devices?dns_servers=<id>`, all pages): name, type icon (`BuiltInListIcon`), protection state, "this
  phone" chip when its DoT hostname equals the system Private DNS hostname, last activity (from
  `stats/devices.last_activity_time_millis`, optional).
- Detail: rename, change type, move to another server, protection switch (`PUT /devices/{id}/settings
  {protection_enabled}`), addresses (DoT/DoH/DoQ, plain IPs, bootstrap) with copy and share, "Use on this phone",
  delete (destructive confirmation; if it is this phone's device, warn that Private DNS will stop resolving and offer
  to switch Private DNS off first).
- Create: name + type + server; limit pre-check.

### 4.10 Stats

| Card | Request (`timespan`, filters `dns_servers=<id>`, optional `devices=<id>`) | Display |
|---|---|---|
| Total + chart | `stats/time` | total queries, blocked, % blocked; wavy chart of queries and blocked |
| Top domains | `stats/domains?limit=6` | rows with queries; "blocked" share per row |
| Companies | `stats/companies?limit=6` (detail sheet: `companies/detailed`) | rows; sheet with top domain and top blocked domain |
| Devices | `stats/devices?limit=6` | device names via the device list; tap = filter Stats by that device |
| Countries | `stats/countries?limit=6` | flags (existing `countryFlag`) |
| Categories | `stats/categories` | percent card (Ads, Trackers, Social media, CDN, Other) |
| Blocked by list | `stats/filter_lists` | filter names via v2 filter lists |
| Parental | `stats/blocked_parental_categories` | shown when parental control is on |

Loading per card, error per card, cache per (account, server, device, period) like `StatsViewModel` today; requests
in parallel with the shared dispatcher's per-host limit. "See all" opens the existing detail screen with cursor
paging. Units: `stats/time.time_millis` checked in Slice 0 (seconds vs ms).

### 4.11 Logs

- `GET /query_log` with `timespan` (default `LAST_HOUR_24`), `dns_servers=<id>`, optional `devices`, `statuses`,
  `categories`, `search`; `limit=50`; next page from `pages` (Slice 0 confirms the rule). Infinite scroll, pull to
  refresh.
- Row: status icon (`REQUEST_BLOCKED`/`RESPONSE_BLOCKED` = blocked; `*_ALLOWED` = allowed by a rule; `MODIFIED` =
  rewritten; `NONE`/`UNKNOWN` = normal), domain, relative time, device name, reason.
- Reason text from `filtering_type`: Filters → filter name (+ rule in the sheet); User filter → "Your rule"; Safe
  browsing / NRD / Typosquatting / Homoglyph → "Security: …"; Parental (adult, safe search, YouTube, service name,
  category, schedule).
- Detail sheet: all fields except client network/ASN, which show only behind a "Show network details" tap (personal
  data); actions Block/Allow domain (rules), Copy domain, Copy rule.
- Filters: status (Blocked / Allowed / All), category, device, search box (debounced 300 ms).
- "Clear log": `DELETE /query_log` (whole **account**, not just this server: the confirmation says so), 202 →
  reload.

### 4.12 Account page

Label (editable), e-mail (`GET /user`), plan and expiry (`GET /account/license`, owners only), usage bars
(`GET /account/limits`), "Manage on the website" link, sign out (OAuth: `revoke_token`, then local delete; API key:
local delete + "revoke the key on the website").

---

## 5. Avenues the request didn't name

1. **Team accounts** (`X-Account-Id`, VIEWER/ADMIN/OWNER) → read-only UI and several accounts per login (§3.2).
2. **Limits before actions**: read `account/limits` and show "limit reached" before a failing create.
3. **Plan-gated features**: `INSUFFICIENT_LICENSE_TYPE` → "Your AdGuard DNS plan doesn't include this" + link.
4. **Device-level protection** pause: a per-device switch (AdGuard) — a possible tile action "Pause filtering on this
   phone" without touching Private DNS (later; D14).
5. **Create the phone's device automatically** from the sign-in flow (§3.7).
6. **Move this phone to another server** without rewriting Private DNS (device `dns_server_id`).
7. **Setup for other devices**: share DoT/DoH/DoQ addresses; share `.mobileconfig` files for Apple devices through
   the share sheet (later).
8. **Deprecation calendar**: v1 lists disappear in January 2027 — the app uses v2 from day one; a unit test fails if
   a deprecated path appears in `AdGuardApi` (reads the Retrofit annotations).
9. **API drift check**: a small dev-only script (`tools/adguard-api/check.py`, not shipped) that downloads the
   OpenAPI file and prints the version and the diff of operations/schemas against a committed snapshot of the
   operation list. Run at the start of each AdGuard task (CLAUDE.md §12 rule).
10. **Localised filter names** via `Accept-Language`.
11. **Privacy**: AdGuard screens never load remote icons; network/ASN hidden by default; nothing from the query log
    is logged; `ip_log_enabled` explained in its row.
12. **Offline**: last successful server list and settings are kept in memory for the session only (no disk cache of
    account data in v1); offline banners on every screen.
13. **Concurrency**: a write while another is running on the same settings object is queued per (account, server)
    so read-modify-write of lists can't interleave.
14. **Device transfer / backup** excludes for the new stores (CLAUDE.md §11).
15. **App lock** (Phase 5) gates the account sheet and the tile; plan for it in the shell (no secrets on screen).
16. **Widgets, a VPN, DoH inside the app**: out of scope (PROJECT.md §1 "What we don't add").
17. **Undocumented dashboard endpoints**: not used for AdGuard (the official API covers sign-in). Website-only
    features (§3.7 of API.md) are links, not scraping.

---

## 6. Acceptance criteria

IDs are stable; tests name them in a comment (`// AG-7`). "Phone" = checked by the owner on a device (CHANGES list).

| ID | Criterion (observable) | Basis |
|---|---|---|
| AG-1 | A valid AdGuard API key adds an account; an invalid one shows "key isn't valid" and stores nothing | API.md §3.2 [probe: 401 empty] |
| AG-2 | Password sign-in stores access + refresh token; wrong password and 2FA cases show the right message; the password is never stored | API.md §3.2, CLAUDE.md §11 |
| AG-3 | `Authorization` and `X-Account-Id` are sent only to `api.adguard-dns.io` (exact host), never to another host or after a redirect to one | CLAUDE.md §11 |
| AG-4 | Parallel 401s cause exactly one refresh per account; a stale 401 doesn't expire a newer token | CLAUDE.md §11 |
| AG-5 | No request uses a deprecated endpoint or field | API.md §3.1 |
| AG-6 | Every AdGuard call returns `ApiResult`; malformed JSON, empty body, 400 `ErrorResponse`, 401, 404, 429 and offline each map to a defined `AdGuardProblem` | CLAUDE.md §8, §10 |
| AG-7 | A toggle change sends only the changed nested field and re-reads settings; a failure restores the previous value | API.md §3.5 |
| AG-8 | List edits (filters, services, rules, clients) keep every other item unchanged | API.md §3.5 [verify semantics] |
| AG-9 | Schedule validation rejects > 5 periods, overlaps incl. touching, start > end, cross-midnight | API changelog v1.17 |
| AG-10 | "Use on this phone" writes the hostname from the device's `dns_over_tls_url` and verifies it | API.md §3.4, Android guide |
| AG-11 | Stats show the AdGuard periods only; totals equal the sum of `stats/time` points | API.md §3.3 |
| AG-12 | Logs page through the whole window without duplicates or gaps | API.md §3.1 [verify pages rule] |
| AG-13 | AdGuard screens make no request to any host but `api.adguard-dns.io` (no favicons) | API.md §3.6, CLAUDE.md §7 |
| AG-14 | Stats/Logs tabs appear for an AdGuard account with a selected server; NextDNS behaviour unchanged | §3.6 |
| AG-15 | Switching accounts never writes Private DNS | PROJECT.md §5.3 |
| AG-16 | VIEWER accounts and shared NextDNS profiles send no write requests; controls are disabled | API.md §3.1 |
| AG-17 | Existing single NextDNS sign-in migrates to an account without signing in again | §3.2 |
| AG-18 | Credential stores are excluded from cloud backup and device transfer | CLAUDE.md §11 |
| AG-19 | Every new screen/component has light and dark previews; strings in `strings.xml`; TalkBack labels present | CLAUDE.md §9 |
| AG-20 | NextDNS screens behave exactly as before each refactor commit (existing tests green, new parity tests) | CLAUDE.md §5 |

---

## 7. Slices

Each slice ends with the gate green and its CHANGES entry. Commits ≤ ~400 changed lines of code. Order assumes
**D10 = A (account foundation first)**; with D10 = B, Slice 3 moves after Slice 10 and Slices 6–10 use a single
AdGuard account store that Slice 3 later migrates (more work overall; not recommended).

### Slice 0 — Live API check (no app code)
- **Needs:** owner's go + a test **API key** through the secure credential form (never chat), host
  `api.adguard-dns.io`, header `Authorization`, prefix `ApiKey`. The key is stored on this cloud environment and sent
  only to that host.
- **Do:** a probe script in the scratchpad (curl/Python), read-only calls first (`/user`, `/accounts`,
  `/account/limits`, `/account/license`, `/v2/dns_servers`, `/dns_servers/{id}/settings`, `/v2/devices`,
  `/v2/filter_lists`, `/web_services`, `/parental_control_categories`, all `stats/*` with `LAST_HOUR_24`,
  `/query_log?limit=5`). Then, **only with the owner's yes**, writes on a throwaway server created for the test
  (create server; toggle one field; replace vs merge test on `filter_list` and `rules`; parental categories write
  and read-back; device create/delete; delete the server).
- **Output:** API.md §3/§5 rows marked [verify] become [live 2026-xx-xx] facts; fixtures in
  `app/src/test/resources/adguard/` (e-mail, ids, IPs, network names replaced; source + date noted).
- **End:** every [verify] in API.md §5 (item 1) answered or explicitly still open.

### Slice 1 — AdGuard API layer (data only)
- Files: `data/adguard/api/AdGuardApi.kt`, `AdGuardAuthApi.kt`, `AdGuardDtos*.kt` (servers/settings, devices,
  stats, logs, reference, account, errors), `AdGuardApiCall.kt`, `AdGuardErrorParser.kt`, `AdGuardResponseMapper.kt`;
  `proguard-rules.pro` keep rule for `data/adguard/api/**`; move `ApiResult` to `domain/` (separate refactor commit
  first).
- Tests first (`app/src/test/java/…/data/adguard/api/`): per endpoint method/path/query/body against MockWebServer;
  parsing of the Slice 0 fixtures; failure shapes (400 `ErrorResponse`, empty 401, 404, 429 no body, malformed JSON,
  empty body, offline); `AdGuardApiDeprecationTest` (AG-5); mapper tests for nulls (Gson ignores Kotlin
  non-null).
- Commits: (1) `ApiResult` move; (2) call helper + errors; (3) servers + settings; (4) devices; (5) reference + filter
  lists; (6) stats; (7) query log; (8) account. Each with a release build in the gate (R8).
- **End:** AG-5, AG-6 covered by tests; no UI change.

### Slice 2 — AdGuard auth
- Files: `data/adguard/auth/AdGuardAuthRepository.kt`, `AdGuardTokenClassifier.kt` (pure: token response →
  `Success | TwoFactorRequired | InvalidCredentials | InvalidCode | Expired | Offline | Unknown`),
  `data/network/AdGuardCredentialInterceptor.kt`, `AdGuardTokenAuthenticator.kt`.
- Tests: classifier table (probe bodies + spec example); interceptor exact-host + redirect (MockWebServer with two
  hosts via `allowedHosts`); authenticator single-flight with N parallel 401s (`CountDownLatch`, one refresh); stale
  401; refresh failure → expired; revoke call shape. Mutation checks: drop the host check; drop the lock; drop the
  "token changed" re-read.
- **End:** AG-2 (data part), AG-3, AG-4.

### Slice 3 — Account foundation (= Phase 3 core, shared with NextDNS)
- Files: `domain/account/*`, `data/account/AccountStore.kt`, `CredentialStore.kt`, `CredentialMigration.kt`;
  `ApiClient` account tags; NextDNS session per account; backup/transfer XML (roadmap Task 2.3 lands here or before).
- Tests: store codecs (old → new data), migration from `secure_prefs` (fake prefs + fake AEAD), per-account expiry,
  tag-based credential lookup, transfer-rules contract test.
- **End:** AG-17, AG-18; NextDNS behaviour unchanged (AG-20).

### Slice 4 — Plain dashboard models; NextDNS screens refactored onto them (refactor only)
- One commit per screen family: Stats cards + period, Logs (`LogItem`; removes the DTO import from
  `LogsScreen.kt`), settings rows (`SettingRow` + `UiText`), list screen (`ListEntry`), profile sheet
  (`ProfileSummary`). No behaviour change; tests for each NextDNS adapter (same rows as before for the existing
  fixtures).
- **End:** shared UI imports no `data.nextdns.*` type (a source test greps `ui/components` and the shared screens);
  AG-20.

### Slice 5 — Capabilities, provider id, Private DNS link
- `deriveAppCapabilities` new inputs (test table first, then code); `ActivationMode.DashboardOnly`;
  `ProviderId("adguard_account")`; `PrivateDnsLink` store; hostname from DoT URL (`adGuardPrivateDnsHostname(device)`
  pure + tests incl. `.d.` and malformed URLs).
- **End:** AG-14 (logic), AG-10 (logic), AG-15.

### Slice 6 — App shell UI
- `ServiceBadge`, `ContextChip`, `AccountSheet`, `ConnectedCard`, regrouped `MainSettingsScreen`, Home headline
  (D12), neutral copy. Previews light/dark; `ui-consistency` checklist.
- **End:** AG-19 for these components; phone list in CHANGES.

### Slice 7 — AdGuard sign-in and "use on this phone"
- `viewmodel/adguard/AdGuardLoginViewModel` (+ pure `AdGuardLoginFlow`), screens in
  `ui/screens/providerLogin/adguard/`; onboarding gets the AdGuard choice; account picker; server picker; device
  pick/create.
- **End:** AG-1, AG-2, AG-10 end to end on the JVM (flow tests); phone checks listed.

### Slice 8 — AdGuard settings screens
- Registry pages (Protection, Security, Parental toggles, Advanced) through the shared settings screen; own screens
  for Filter lists, Blocked services, Categories (if Slice 0 allows), Schedule, Rules, Access, Devices, Servers,
  Account/usage. One commit per screen.
- Tests: registry contract (every field of `DNSServerSettingsUpdate` used at most once, labels exist), body builders
  (AG-7), list edit helpers (AG-8), schedule validation (AG-9), access validation, rule helpers, write queue.
- **End:** AG-7, AG-8, AG-9, AG-16.

### Slice 9 — AdGuard Stats
- `AdGuardStatsRegistry`, `AdGuardStatsRepository`, adapter to plain stats models, Stats tab for AdGuard.
- **End:** AG-11, AG-13 (stats part).

### Slice 10 — AdGuard Logs
- `AdGuardLogsRepository` (paging), adapter to `LogItem`, reason mapping table (tested for all 12 sources and 7
  statuses), filters, actions, clear.
- **End:** AG-12, AG-13.

### Slice 11 — Runtime surfaces and wording
- Tile and notification show the linked account/profile; shortcut label; "Not managed by an account" for presets.
- **End:** phone list.

### Slice 12 — Release readiness for AdGuard
- Docs pass, store texts mention AdGuard DNS, screenshots (owner), APK size recorded, translation note.

---

## 8. Risks

| Risk | Assumption that keeps it safe | Check that could disprove it |
|---|---|---|
| Free accounts can't use the API | the API answers for the owner's test account | Slice 0 `GET /user` with a STARTER key |
| Settings PUT replaces lists | read-modify-write sends complete lists | Slice 0 replace/merge test; AG-8 tests |
| Wrong Private DNS hostname | `dns_over_tls_url` is the right DoT name | Slice 0 real device object; phone check (Private DNS shows "connected") |
| `stats/time` units | detect seconds vs ms by magnitude in the mapper, pinned by fixture | Slice 0 fixture; mapper test |
| Rate limits | few requests per screen, no polling | watch for 429 `TOO_MANY_REQUESTS` in Slice 0 and later; no retry loops |
| Token refresh race | single-flight lock + re-read | Slice 2 concurrency test + mutation |
| Refactor breaks NextDNS | refactor-only commits, adapters tested against existing fixtures | gate + parity tests (AG-20) |
| Parental categories can't be read | screen hides the switches until a read path exists | Slice 0 |
| API changes monthly | drift script + changelog re-read per task | `tools/adguard-api/check.py` |
| Material3 alpha APIs change (`MaterialShapes`, wavy progress) | both exist in 1.5.0-alpha16 [lib]; keep their use inside two components | gate compiles; re-check on each material3 bump |
| String volume (~150 new strings) | English first; German later via Weblate | lint `UnusedResources`, string contract test |
| APK size | no new library; only code and strings | clean release build size per slice in CHANGES |

## 9. Verification

### 9.1 Map

| Criteria | Route |
|---|---|
| AG-1–AG-6, AG-11, AG-12 | JVM: MockWebServer tests with fixtures (Slice 0) |
| AG-7–AG-9, AG-14, AG-15, AG-17 | JVM: pure functions + fake stores |
| AG-10 | JVM (hostname rule) + **phone** (Private DNS connects) |
| AG-13 | JVM: interceptor test fails on any other host; source test: no `nextDnsFaviconUrl` under `adguard` packages |
| AG-16 | JVM: ViewModel test with a fake repository counting writes |
| AG-18 | JVM: XML contract test |
| AG-19 | compile previews; `ui-consistency:verifying`; **phone** + TalkBack |
| AG-20 | gate (existing 228 tests/flavor) + new adapter parity tests |

### 9.2 Gaps

- **No phone or emulator** here: rendering, TalkBack, Private DNS writes and the tile stay unverified until the
  owner tests (CHANGES "What to test on your phone" in each entry).
- **No live password/2FA test** in the sandbox (the credential form injects headers, not form bodies); the owner
  tests password sign-in on a phone.
- Live API checks need the test key (Slice 0); without it, [verify] rows stay open and Slices 1–2 use the spec
  examples and probe bodies as fixtures, marked as such.

### 9.3 Mutation checks (record in CHANGES)

Host check in the credential interceptor; refresh lock; stale-token rule; schedule overlap with touching
boundaries; list edit keeps other items; capability rule `showStats` for AdGuard; deprecation test.

### 9.4 UI process

For each UI slice: `ui-consistency:finding-patterns` (once per screen family) → `implementing` → `verifying`; report
UI as "not seen".

## 10. Documentation

Updated **now** (2026-11-26, with this plan): `docs/API.md` §3–§5, `PROJECT.md` §5.4 and §8, `CLAUDE.md` §12 (AdGuard
facts), §14 (D10–D14), §15 (TODO), `handoff.md` §1/§3, `CHANGES.md`, roadmap plan Phase 4 pointer.
Per slice: CHANGES entry; `docs/API.md` rows for each endpoint used (the "Use" column becomes the implemented
function name); `PROJECT.md` file map (§3) and features (§5.4); CLAUDE.md facts when something is verified.

## 11. Decisions

| # | Decision | Options | Recommendation |
|---|---|---|---|
| D10 | Order: account foundation vs AdGuard first | **A** foundation (Slice 3) before AdGuard UI · **B** AdGuard single-account first | **A**: no throwaway credential store; Slices 0–2 run either way |
| D11 | AdGuard sign-in methods | API key only · **API key + password (+2FA)** · also website login scraping | API key + password; no scraping (official API) |
| D12 | Signature touches (§2.7) and Home headline | keep ADNS's text · **status headline + playful subtitle**; service shapes; context chip; Connected card | as §2.7 |
| D13 | Web-service icons | **letter badge** · parse `icon_svg` paths with Compose's `PathParser` (`ui-graphics`, present [lib]; bounded, tested) | letter badge in v1; SVG parsing as a later, separately tested step |
| D14 | AdGuard v1 scope | §4 "v1" items · plus dedicated IPs, DoH passwords, mobileconfig, device pause tile | §4 v1 items; the rest later |

## 12. Self-review

- Coverage of the request: (1) app structure §1, UI/UX §2, integration §3, less NextDNS-bound §1.2 + §3.5–3.6;
  (2) every AdGuard request with data and presentation §4 + API.md §3.3; (3) missed avenues §5; (4) docs §10.
- Every endpoint in API.md §3.3 has a "Use" value; every v1 one appears in §4.
- Names introduced here: `DnsService`, `AccountId`, `Account`, `AccountStore`, `CredentialStore`, `Credential`,
  `AdGuardApi`, `AdGuardAuthApi`, `adGuardApiCall`, `AdGuardErrorParser`, `AdGuardProblem`,
  `AdGuardCredentialInterceptor`, `AdGuardTokenAuthenticator`, `AdGuardTokenClassifier`, `AdGuardSettingRegistry`,
  `AdGuardStatsRegistry`, `AdGuardScheduleValidation`, `AccessClientValidation`, `PrivateDnsLink`,
  `adGuardPrivateDnsHostname`, `UiText`, `ServiceBadge`, `ContextChip`, `AccountSheet`, `ConnectedCard`.
- Facts carry labels; [verify] items are listed in API.md §5 and Slice 0.
- Not decided here: D10–D14 (owner).
