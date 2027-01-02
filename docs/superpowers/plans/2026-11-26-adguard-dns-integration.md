# AdGuard DNS integration and a service-neutral DNS Hub — plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans (inline, no subagents: CLAUDE.md §3).
> Work slice by slice, in order; every commit passes the gate (CLAUDE.md §6) and follows CLAUDE.md §5 and §8–§11.
> Before the first commit of any slice that changes what the user sees, run `ui-consistency:finding-patterns` once
> for that screen family and follow `ui-consistency:implementing` / `verifying` (§9.4).

**Status (2027-01-02, after P1; every page the official API covers is built; the app has run on Android 11): read only the table at the top of §0.17, the whole order from here
with each finished slice and its plan; §0.1–§0.16 are history, opened when a row points there.** The table names what comes next, for the owner and for a session; neither waits for the other.
**Since 2026-11-28 (§0):** decisions D10–D14 taken by the owner, D15–D16 added; Slice 0 done
read-only; the goal is now **parity with AdGuard's web dashboard** (`docs/adguard-dashboard-inventory.md`). A ready
plan is not permission to commit or push (CLAUDE.md §3).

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

0. [Revision 2026-11-28](#0-revision-2026-11-28)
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

## 0. Revision 2026-11-28

**Why revised.** The owner asked for **parity with AdGuard's web dashboard** (every page, its data, filters, sorting
and statistics), a NextDNS-like password sign-in, and allowed the dashboard's private API. Slice 0 was run read-only
against the owner's account on 2026-11-28; the web dashboard was crawled page by page
(`docs/adguard-dashboard-inventory.md`); `docs/API.md` §3 now carries the live facts and a private-API section
(§3.9). Where §1–§12 below disagree with this section, **this section wins**.

### 0.1 Facts that changed the plan [live 2026-11-28 unless marked]

| # | Fact | Changes |
|---|---|---|
| F1 | The Bearer token from the official password grant also works on the private `/api/v1/` on `api.adguard-dns.io` | private features need no second sign-in and **no new host** |
| F2 | A free Starter account can use both APIs | the top risk in §8 is gone |
| F3 | Password grant → `2fa_required` → same request with `mfa_token` → 200; token lives **7 days** | sign-in flow §4.1 confirmed; refresh is weekly, not monthly |
| F4 | Refresh returns the same refresh token and **invalidates the old access token immediately** | the authenticator's "retry with the newer stored token" path is required (AG-4), not an optimisation |
| F5 | Three error body shapes (ErrorResponse, 404 `{message,status}`, 400 `{success,error}`) and empty 401s, on both APIs | `AdGuardErrorParser` accepts all three; unknown → `Unknown` |
| F6 | `dns_proto_type` is a string (`"DOH"`), `dns_request_type` is `"A"`; `time_millis` is ms; `stats/time` 25 hourly / 31 daily points | DTOs use `String?`; mapper tests pin these |
| F7 | DoT hostname is `<id>.d.adguard-dns.com` (from `dns_over_tls_url`) | AG-10 rule confirmed |
| F8 | Parental **schedule = pause** parental control (website: "Pause schedule", "Add pause") | §4.5 wording corrected (below) |
| F9 | Parental categories and service groups are **readable** through the private API; per-item writes exist for filter lists, services, categories, groups [bundle] | Categories screen is buildable; no read-modify-write of whole lists for those four |
| F10 | Private responses contain **secrets** (DoH auth password, IP-link/DDNS bind tokens) and **remote icon URLs** (`icons.adguard.org`) | new AG-21, AG-22 |
| F11 | The website **creates** objects when some pages open (`setup_id`, `auto_connect_address`) | new AG-24: no write on navigation |
| F12 | `Accept-Language` localises filter list names | send the app language on AdGuard requests |
| F13 | Starter limits: 300 K requests, 5 devices, 2 servers, 100 user rules, 100 access rules, 0 dedicated IPs | usage bars, limit pre-checks |
| F14 | Write tests on a throwaway server (owner's yes, 2026-11-28): settings PUT is **partial**; official `filter_list` and `rules` are **replaced** by what is sent; private per-item writes work; private `web_service_groups` answers **500 yet applies**; touching schedule periods → 400; foreign `X-Account-Id` → 403 on both APIs; `revoke_token` (query) kills exactly one token pair | official list writes send the complete list; every write is followed by a re-read whose result wins over the write's status (AG-7); R8 resolved for the four per-item endpoints |

### 0.2 Decisions: basis and what each one affects

| # | Decision (owner, 2026-11-28 unless marked) | Basis (verified 2026-11-28) | Affects |
|---|---|---|---|
| D10 | **A**: account foundation (Slice 3) before AdGuard UI | `TokenManager` stores one `api_key` + one `email` (`data/TokenManager.kt:43-99`); `ApiClient` is one `object` with one `init` (`data/network/ApiClient.kt:19,42`); a second service needs a second credential, so a single-account AdGuard store would be thrown away | order of slices (3 before 6–10); `CredentialStore`, `AccountStore`, migration of today's key (AG-17); every AdGuard ViewModel takes an `AccountId` |
| D11 | Sign-in: **API key and e-mail + password (+2FA)** through the official `POST /oapi/v1/oauth_token`; no website login | F3 (flow works without `client_id`); the website login is a browser flow at `auth.adguardaccount.com` (another host, Apple/Google/Facebook, e-mail codes) | Slice 2 (classifier, repository), Slice 7 (screens: method choice, key field, e-mail/password, 6-digit code step); password never stored (CLAUDE.md §11); Google/Apple-only users must use an API key |
| D12 | Signature touches as §2.7: service shape badges, context chip, Home "Connected" card, status headline with ADNS's playful line as subtitle, usage bars | `MaterialShapes.Cookie9Sided`/`Clover4Leaf` and `LinearWavyProgressIndicator` exist in `material3-android 1.5.0-alpha16` (read in the AAR's `classes.jar`), which the app declares (`app/build.gradle.kts:118`) | Slice 6 (`ServiceBadge`, `ContextChip`, `AccountSheet`, `ConnectedCard`, `UsageBar`); Home headline strings; alpha API risk kept inside two components (§8) |
| D13 | Web-service icons: **letter badge** first; drawing `icon_svg` later as its own tested step | `ListIcon.Text` exists; Compose `PathParser` exists (`ui-graphics-android`); `icon_svg` is inline SVG with `<path d=…>` (sample read) | Services screen (Slice 8) and Stats rows: letter badges; no remote icons anywhere on AdGuard screens (AG-13, AG-22) |
| D14 | Scope: **parity with the web dashboard** (inventory §3) instead of the v1 subset; website-only: billing, promo, trial, survey, theme, language, members/invitations, custom-domain certificates, setup ID | owner's goal ("Parity with web dashboard"); inventory lists what each page shows | adds Slices 8b, 9b, 10b (§0.4) and the parity table (§0.3) |
| D15 | **Strings: AdGuard's own wording** (owner, 2026-11-28): AdGuard screens use the dashboard's English labels and descriptions (inventory §3–§4), as our `strings.xml` entries | owner's choice; the text has no stated licence (like D6 for NextDNS's catalog), so it is listed with D6 for the pre-release licence check | every AdGuard string comes from the captured string table (scratchpad, 2026-11-28; re-captured with the read-only crawler when needed); only the strings a screen uses are copied, with the AdGuard key in a comment; translations later |
| D16 | **Official API first; the private API only where the official one doesn't give complete parity** (owner, 2026-11-28; this also accepts R21, the risk that AdGuard changes the private API without notice); private calls isolated in `AdGuardWebApi`; a private failure degrades that one feature (AG-23) | F1, F9, F14; the private API has no version or changelog (API.md §3.9), the official one is versioned with a changelog | packages (`data/adguard/web/`), Slice 1 (1e), error handling (AG-23), the parity table's Source column; API-key accounts: private features shown as "Sign in with your password to use this" until API-key access to `/api/v1/` is verified |

### 0.3 Parity table (web page → DNS Hub screen)

Source: **O** official, **P** private. Slice numbers from §7 and §0.4.

Status: **planned** (in a slice) · **later** (planned, after the first AdGuard release) · **web** (website link
only). "P-only" names the field that justifies the private API (R10); without one, the screen uses O.

| Website page (inventory §) | DNS Hub screen | Primary source (P-only field) · fallback | Slice · status |
|---|---|---|---|
| Dashboard (3.1) | Home: Connected card + usage strip + change vs previous period + server cards with devices and switches; account protection switch | P `stats/dashboard` (`prev_overall_stats`), P `dashboard/dns_servers` (per-device activity in one call), P `account/settings` (`protection_enabled`, account-wide) · O `stats/time` + `v2/dns_servers` + `v2/devices` + `stats/devices`, no change %, no account switch | 6, 9 · planned |
| Statistics (3.2) | Stats tab: filters period/server/device/country; requests chart; Requests types; Top companies; Top destinations; Top domains; Top categories blocked; Top clients; Top blocklists; Encrypted requests | P `stats/general` (`clients_stats`, `queries_encrypted_stats`) · O `stats/time`, `stats/categories`, `stats/companies`, `stats/countries`, `stats/domains`, `stats/blocked_parental_categories`, `stats/filter_lists` (no clients, no encrypted card) | 9 · planned |
| Traffic destination (3.3) | Stats → Destinations: ranked country list (no map) | O `stats/countries` (P `traffic_geo` adds the client location only for the map: not needed) | 9b · planned |
| Companies (3.4) | Stats → Companies: top requested / top blocked cards, sortable list | P `stats/companies` (`sort=BLOCKED`, per-company request types) · O `stats/companies/detailed` (requested order only) | 9b · planned |
| Query log (3.5) | Logs tab: rows, detail sheet, filters (search, period/date range, status, type, device, server, country, company, category), block/allow, copy; opt-in auto refresh (R19) | O `query_log` + name joins (from lists already loaded); P `query_log/scrollable` only if Slice 10 finds an O gap (e.g. `parental_filtering_categories` filter) | 10, 10b · planned |
| Servers (3.6) | Server list/sheet with requests, blocked, devices; create, rename, delete | O `v2/dns_servers` + `stats/*?dns_servers=` per server; CRUD O | 8 · planned |
| Server settings (3.7) | Settings → server group: General / Advanced / Actions in the website's order; "not applied, Enable" banner for groups that are off | O settings; P export/import/reset/clear/remove-all (no O) | 8, 8b · planned (P writes after R8) |
| Security (3.8) | registry page; paid "Respond to blocked domains" shown with plan note | O | 8 · planned |
| Blocklists (3.9) | Filter lists + Custom blocklists | O v2 lists + settings; P per-list toggle and custom lists (no O write for custom lists) | 8, 8b · planned (P writes after R8) |
| User rules (3.10) | Rules (add, edit, delete, search) + "Check a domain"; import/export of a rules file, "Open editor" (multi-line edit) | O rules; P `filtering_info` (no O) | 8, 8b · planned; import/export · later |
| Parental (3.11) | Parental page; Pause schedule; Services (group chips); Categories | O toggles/schedule/services; P `settings/parental` (`blocked_filtering_categories`, `blocked_groups`: no O read) | 8 · planned (P writes after R8) |
| Access (3.12) | Access page | O | 8 · planned |
| Setup ID (3.13) | — | P (creates on open on the website) | — · web |
| Devices / Device (3.14) | Devices list with requests, blocked, protocol, last activity; device detail with addresses, DoH auth (regenerate, deny other protocols), dedicated/linked IP, reconnect hint, clear, remove | O `v2/devices` + `stats/devices` (`last_activity_time_millis`); P `devices_detailed` only for the **protocol** column (`activity.dns_proto_type`) · without it: no protocol column; O DoH password endpoints; P linked IP, clear | 8, 8b · planned; dedicated IPs · web (Team plans) |
| Connect device (3.15) | "Use on this phone" + "Set up other devices" (addresses, auto-connect link generator) | O | 7, 8b · planned |
| Account (3.16) | Account page: e-mail, plan, usage bars (R22 wording), logs & statistics settings, time zone, API keys, export logs (e-mail ZIP), clear account logs/stats, sign out | O user/license/limits; P `account/settings`, `account/timezones`, `api_tokens`, `query_log/download`, `account/clear_log_stats` (no O) | 8b · planned; rate limit, custom domains, members, dedicated IPs · web |
| Billing, user preferences, account type, survey, trial | not built: "Manage plan on the website" link | — | — · web |

### 0.4 Slices, revised

- **Slice 0** — done read-only 2026-11-28 (F1–F13). Remaining, **only with the owner's yes**: write checks on a
  throwaway second server (the Starter limit allows one more): settings PUT partial, list replace vs merge, private
  per-item answers, schedule write, then delete the server. Also: API key on the private API (owner creates a key in
  the dashboard and gives it through the secure form).
- **Slice 1** — API layer, data only. Commits: (1a) refactor: move `ApiResult` to `domain/`; (1b) `adGuardApiCall` +
  `AdGuardErrorParser` (3 shapes) + `AdGuardProblem` mapping; (1c) official account + servers + settings + devices;
  (1d) official reference + stats + query log; (1e) private `AdGuardWebApi` reads used by the parity table. Fixtures
  scrubbed from the 2026-11-28 answers.
- **Slice 2** — auth: token classifier, password/2FA/refresh/revoke repository, exact-host credential interceptor
  for both `/oapi/` and `/api/`, single-flight authenticator with retry-with-newer-token (F4). Storage stays behind an
  interface until Slice 3.
- **Slices 3–7** as §7.
- **Slice 8** settings screens as §7 plus parental categories and groups (F9).
- **Slice 8b** (new) server actions (export, import, reset, clear, remove all), custom blocklists, "Check a domain",
  device extras (DoH auth, linked IP, clear), account logs & statistics settings, API keys.
- **Slice 9** Stats tab from P `stats/general`; **9b** Destinations and Companies screens.
- **Slice 10** Logs; **10b** server/country/company/category filters and auto refresh.
- **Slices 11–12** as §7.

### 0.5 New acceptance criteria

| ID | Criterion | Basis |
|---|---|---|
| AG-21 | DoH-with-auth URLs and IP-link/DDNS bind URLs are wrapped in a type whose `toString()` hides the value; never logged, never in saved state; shown only after a tap | F10, CLAUDE.md §11 |
| AG-22 | No AdGuard DTO declares `icon_url`; no request goes to `icons.adguard.org` | F10, API.md §1 |
| AG-23 | A private-API failure (404, 400, parse error) degrades only that feature to "Open on the website"; other cards and screens keep working | D16 |
| AG-24 | Opening any AdGuard screen sends only GET requests; creating, generating or clearing happens only on an explicit tap (with confirmation for destructive actions) | F11 |
| AG-25 | Every row of the parity table (§0.3) is either built or shown as a website link; the inventory's option lists (§4) are complete in the app's enums, with an "unknown" case | D14 |
| AG-26 | The parental schedule editor says "pause" (times when parental control is off), never "block" | F8 |

### 0.6 Critical review (Sonnet sub-agent, owner's request, 2026-11-28) and resolutions

Each finding was checked before it was accepted. "Accepted" changes this plan; the rule wins over older text.

| # | Finding | Check | Resolution |
|---|---|---|---|
| R1 | An OkHttp `Authenticator` can't see headers a **network** interceptor added, so "was the failed token still current?" has nothing to compare | **Confirmed** in OkHttp 5.4.0 bytecode: `BridgeInterceptor` builds the response with `.request(chain.request())` (the user request) | Every AdGuard request carries a mutable tag `CredentialStamp`; the credential interceptor writes the token it attached into it; the authenticator compares the stamp with the store. Slice 2 test: A in flight → refresh by B → A's 401 retries with the new token, **no second refresh** |
| R2 | An API-key account would send `ApiKey` to `/api/v1/`, and a private 401 would expire the account | accepted (API key on `/api/v1/` is unverified) | Private paths get only a Bearer token; for API-key accounts the interceptor sends **no** credential there and the repository doesn't call them. A 401/403 on a private path **never** expires an account. AG-3 covers it |
| R3 | 2FA needs the password a second time, but §4.1 says "cleared after each attempt" | accepted | Password stays in ViewModel memory only between the password step and the code step; wiped on success, cancel, back, `onCleared` and after 5 minutes; process death restarts at "Choose method"; the 6-digit auto-submit is single-flight (`AdGuardLoginFlow` tests) |
| R4 | No R8 keep rule for `data/adguard/web/` | accepted | keep rule `org.rafee_m.dnshub.data.adguard.**` DTO packages (`api`, `web`); release build in the gate (already) |
| R5 | Slice 2 needs `AccountId`, which Slice 3 introduces; where does the per-account lock live? | accepted | `AccountId` (value class) moves to Slice 2; the lock map is a class (`AdGuardRefreshLocks`) created by the app-level owner and passed in, never an `object` |
| R6 | Slice 3 too large and mixes refactor with behaviour; Slices 8/9 need sub-commits; §7 vs §0.4 commit lists | accepted | Slice 3 = (3a) stores + migration, (3b) tag-based credential lookup (refactor), (3c) per-account expiry fix (test fails first), (3d) backup/transfer rules. Slices 8/8b/9: one commit per screen/card group. **§0.4 wins over §7** |
| R7 | Slice 1a looks stale (`ApiResult` already moved) | that is this session's own work in progress | no change |
| R8 | Private **writes** were never tried live (only [bundle]) | accepted | **Done 2026-11-28 (F14)** for filters, services, categories, groups; other private writes are still checked on a throwaway server before they are coded |
| R9 | `X-Account-Id` on the private API is assumed | accepted | [unverified]. Private features run **only for the login's own account** until a team account proves the header works there; for other accounts they fall back to official data or a website link |
| R10 | D16 applied inconsistently (Devices, Servers, Stats use P where O has an alternative) | partly accepted: some P-only fields exist (device connection protocol, previous-period totals, top clients, encrypted share) | Rule refined: **one primary source per screen**; P is primary only when the screen shows a P-only field, named in the parity table; otherwise O |
| R11 | "Open on the website" is too weak for core screens | accepted | Home, Stats, Devices and Logs have an **official fallback** (fewer cards/columns, never a blank screen); AG-23 updated |
| R12 | Numbers would disagree between screens (Home's 24 h line O vs P; AG-11 assumes O) | accepted | Home and Stats both use P `stats/general`/`stats/dashboard` when available and O `stats/time` in fallback, never mixed on one screen; AG-11: "totals equal the sum of the series points of the same source" |
| R13 | Stale text in §4.4, §4.5, §5.17, §9.2, §11, §12 | accepted | fixed in place (2026-11-28) |
| R14 | API.md §4 still says "blocked time" and "write-only categories"; §3 intro; §3.9 before §3.8 | accepted | fixed |
| R15 | "API key (recommended)" contradicts parity (key accounts lose private features; **confirmed 2026-12-01: the private API answers 401 to an API key**, screens design F-B) | accepted | sign-in recommends **e-mail and password** (full features); API key stays for Google/Apple accounts; sign-out text mentions the stored refresh token |
| R16 | AG-21 too narrow (official `v2/devices` also returns `*_with_auth_url`; DTO `toString`; clipboard; share) | accepted | AG-21 widened (below) |
| R17 | Private-API evidence lives in the scratchpad only | accepted | committed: `tools/adguard-api/private-api-paths.txt` (method + path from the public bundle) and `tools/adguard-api/extract_private_paths.py` (no sign-in needed) to diff a new bundle against it |
| R18 | Parity gaps (Setup ID, rules import/export/editor, export logs, rate limit, account clear, reconnect, regenerate DoH, deny other protocols, log types filter, date range, "not applied" banner, paid blocking mode) | accepted | added to the parity table as rows with status "built later" or "website link"; AG-25 needs an explicit status per row |
| R19 | 30 s auto refresh vs "no polling" | accepted | auto refresh is **off by default**, opt-in on the Logs screen, only while visible, minimum 30 s, stops on any error |
| R20 | `baseClient` sets a Chrome User-Agent | accepted | AdGuard clients replace it with `DNSHub/<version> (Android)` (Slice 2) |
| R21 | Terms-of-service / suspension risk of the private API not stated | accepted | **owner accepted** (D16, 2026-11-28) |
| R22 | `requests` limit period unverified | accepted | usage bar shows "829 of 300,000 requests" without "per month" until verified |

**AG-21 (widened):** every `*_with_auth_url` field (official and private), `linked_ip_*_url` and `ddns_domain_bind_url`
is mapped from the DTO straight into `SecretUrl` (a class whose `toString()` returns `"SecretUrl(****)"`); DTO data
classes holding them override `toString()` the same way; never logged, never in saved state; revealed only on tap;
copy uses `ClipDescription.EXTRA_IS_SENSITIVE` (API 33+); no share action for them.

**AG-23 (widened):** a private-API failure (404, 400, 401, 403, 5xx, timeout, parse error) degrades only that
feature; Home, Stats, Devices and Logs fall back to official data; other private features show "Open on the website".

### 0.7 Revision 2026-12-01: critical review after the several-accounts work, revised order

**Why.** Slices 0, 1a–1d, 2 and the NextDNS part of Slice 3 are built and merged into `main` (`76217a2`; 394 tests
per flavor per CHANGES). This review checked the plan against that code (read 2026-12-01). Where §0.4, §2, §3 or §7
disagree with this section, **this section wins**. Items marked *owner* need the owner's yes before they are built.

**Findings** (each checked in the code or the docs named):

| # | Finding | Evidence | Resolution |
|---|---|---|---|
| C1 | The AdGuard HTTP stack is built but **nothing constructs it**: no `AdGuardApi`, `AdGuardAuthApi`, interceptor or authenticator in production code; the AdGuard `User-Agent` (R20) and `Accept-Language` (F12) don't exist | `grep` 2026-12-01: only tests build them (`AdGuardAuthNetworkTest`, `AdGuardApiTest`); `ApiClient.kt` is NextDNS-only | new **Slice 3e** (next) |
| C2 | Private-path 401s never refresh (R2), but Home and Stats use private endpoints as primary source (§0.3). Access tokens live 7 days (F3): after a week, a screen whose **first** call is private degrades to the fallback instead of refreshing, and stays degraded until some official call happens to refresh | `AdGuardTokenAuthenticator`: `!official -> null` | Slice 3e: on a private path, refresh **only when the stored token is past `expiresAtMillis`** (clock injected; time-expired tokens are safe to refresh); a private 401 itself never signs out, but a refresh
the official token endpoint **refuses** does (as on official paths). **Built 2026-12-01.** This replaces "proactive refresh" (§3.3), which is dropped: reactive refresh plus this rule covers it without a scheduler |
| C3 | §3.2 models several `X-Account-Id` accounts of one login as separate accounts **sharing one credential entry**; the built store has one credential **per entry**. Copying an OAuth pair into several entries breaks: a refresh kills the old access token at once (F4), so the siblings get 401, refresh under **their own** lock and kill each other's token in turn | `AccountRepository` (`StoredAccount.credential`), `AdGuardRefreshLocks.forAccount`, F4 | v1: **one DNS Hub account per AdGuard login**, using the login's own account (no `X-Account-Id`); `adGuardAccountId` stays `null`. Team accounts (several reachable accounts) later, with a shared credential reference and a lock per credential. Fits R9 (private features only for the login's own account) and D14 (members are web-only). **Decided (owner, 2026-12-01): yes (D17)** |
| C4 | D12 lists a **context chip and account sheet** (§2.1, §2.2, Slice 6), but the owner's later several-accounts decision **A2** says "No chip switcher": accounts are switched in Settings → Change Account | `docs/superpowers/specs/2026-11-28-several-accounts-design.md` A2 | A2 (newer) wins: Slice 6 drops `ContextChip` and `AccountSheet`; Change Account becomes the switcher for **both** services. The other D12 touches (service badge, Connected card, status headline, usage bars) stay. **Decided (owner, 2026-12-01): no chip; native UI elements** (the Change Account screen's Material 3 list) |
| C5 | The account UI is NextDNS-only: Change Account appears only when the provider is NextDNS, Add account opens the NextDNS sign-in, and with an AdGuard account active `nextDnsSession` is `SignedOut`, so NextDNS screens would say "signed out". Creating AdGuard accounts before the app is service-aware would produce broken states | `AccountsScreen`, `MainSettingsScreen`, `nextDnsSessionOf` | **Slice 5 before Slice 7** (as §7 already orders) and Slice 5 also covers: Change Account shown whenever accounts exist; Add account asks "NextDNS or AdGuard DNS"; screens of the other service hidden for the active account |
| C6 | Slice 4 refactors **every** NextDNS screen family onto plain models before any AdGuard screen exists: abstractions designed with one user, the largest refactor of the plan, no visible gain, risk to working NextDNS screens | §7 Slice 4 | **Just in time:** each shared model is extracted (refactor-only commit, CLAUDE.md §5) right before the AdGuard screen that needs it: settings rows with Slice 8, `StatsRow`/periods with 9, `LogItem` with 10. Same end state, less dead design |
| C7 | Slice 1e (all private reads) before any screen uses them: same problem as C6, and the private API can change unnoticed meanwhile (R21) | §0.4 | each private read is added with the screen that needs it (Home/Stats with 9, devices protocol with 8, …); `tools/adguard-api` drift check before each |
| C8 | API-key sign-ins have no e-mail, so the account list can't label or de-duplicate them except by the key itself | `admitSignIn` (e-mail first, then credential) | Slice 7: after an API-key sign-in read `GET /oapi/v1/user` (already in `AdGuardApi`) for the e-mail [verify that the field is there]. **Checked 2026-12-01:** `user.email` is `null` with an API key; use `GET /oapi/v1/accounts[].owner_email` of the `OWNER` entry (screens design F-C) |
| C9 | Nothing of the several-accounts work has run on a phone, and it **migrates the existing user's key** on first start (the riskiest path: an upgrade) | CHANGES 2026-11-28 entries, "What to test" | *owner:* install a debug build over an existing install and run the several-accounts phone list **before** AdGuard screens are stacked on it. Session work on Slices 3e and 5 (no UI) can continue meanwhile |
| C10 | Roadmap Task 2.1 (exported `MainActivity` toggles Private DNS for any app) is a security bug marked "fix before release" and still on hold | roadmap Phase 2, CLAUDE.md §11 | small, independent: *owner:* take it off hold and fit it in before the first release. **Done 2026-12-01** (owner took it off hold): non-exported `ShortcutToggleActivity` |

**Order from here** (replaces §0.4's order for what is left):

1. **Slice 3e — AdGuard client wiring** (no UI). **(a) and (b) built 2026-12-01** (factory, headers,
   `ApiClient`; C2 rule). Slice 3e done. `data/network/AdGuardClients.kt`: `internal fun
   adGuardAccountClient(base, account: AccountId, credentials: AdGuardCredentialSource, locks: AdGuardRefreshLocks,
   refresh, userAgent: String, language: () -> String, allowedHost)` = base + `AdGuardRequestTagInterceptor`
   (application) + header interceptor (`User-Agent: DNSHub/<versionName> (Android)` replacing the Chrome string,
   `Accept-Language`) + `AdGuardCredentialInterceptor` (**network**) + `AdGuardTokenAuthenticator`; an auth client
   without credential interceptor or authenticator; `ApiClient.adGuardApiFor(id)` (and the auth repository) built on
   them with **one** `AdGuardRefreshLocks` and `AccountAdGuardCredentialSource`. C2 rule in the authenticator with
   `clock: () -> Long`. Tests first, MockWebServer through the same factory (`allowedHosts`-style parameters, as
   `NextDnsClientsTest`): UA and `Accept-Language` sent and the Chrome UA not; tag + stamp present so a 401 refreshes
   once; private 401 with a time-expired token refreshes, with a valid token doesn't, never signs out; requests of
   two accounts never cross credentials. Mutation: drop the expiry-time check; build without the tag interceptor.
   Commits: (a) factory + headers, (b) C2 rule (behaviour change, test fails first).
2. **Slice 5 — service-aware app** — **done 2026-12-01** as `docs/superpowers/plans/2026-12-01-service-aware-dashboards.md`
   (spec `docs/superpowers/specs/2026-12-01-service-aware-dashboards-design.md`): dashboards follow the active account,
   choosing a profile only configures, "Use on this phone" applies. Moved to Slice 7: `ProviderId("adguard_account")`,
   `PrivateDnsLink`, `adGuardPrivateDnsHostname`, Change Account's service choice, the `DashboardOnly` rename. Original
   scope (logic first, then the small UI changes of C5): `deriveAppCapabilities` with the
   active account's service, `ActivationMode.DashboardOnly`, provider id `adguard_account`, `PrivateDnsLink`,
   `adGuardPrivateDnsHostname`; Change Account for both services. Test table first.
Screen-by-screen design for everything below: `docs/superpowers/specs/2026-12-01-adguard-screens-design.md`
(approved by the owner 2026-12-01; it wins over §2 and §4 where they differ).

3. **Slice 7 — AdGuard sign-in** — **part 1 built 2026-12-01** (plan `2026-12-01-adguard-sign-in-and-account.md`:
   sign-in, Add account service choice, account page, servers page; official API only). **Still open:** devices,
   `PrivateDnsLink`, `adGuardPrivateDnsHostname`, "Use on this phone". (key, password, 2FA per R3; C8) and "use on this phone" (server, device pick/create,
   hostname from `dns_over_tls_url`). First AdGuard UI the owner can try.
4. **Slice 6, reduced by C4** — service badge, Connected card, status headline, usage bar, regrouped settings.
5. **Slices 8 → 8b, 9 → 9b, 10 → 10b**, each screen preceded by its just-in-time shared model (C6) and the private
   reads it needs (C7).
6. **Slices 11, 12.**

### 0.8 Revision 2026-12-13: critical review before Slice 7 part 2, revised order

**Why.** The owner asked for a critical look at the plan before more is built. Checked against the branch
`claude/magical-noether-4po977` at `2413f44` (17 commits, ~5,560 added lines on top of `main` `76217a2`, no pull
request) and the docs, read 2026-12-13. Nothing was built or run (owner: gate and build after the implementation).
Where §0.7 and this section disagree, **this section wins**. *Owner* marks items that need the owner.

**Findings**

| # | Finding | Evidence | Resolution |
|---|---|---|---|
| E1 | **"Use on this phone" cannot share the stored NextDNS hostname.** The Private DNS side has one enhanced hostname (`enhanced_url`), and NextDNS code reads that key directly (`privateDnsProfileId()`, `deviceName()`); Change Provider's "NextDNS" row resolves to it. An AdGuard device written there would show as NextDNS and be parsed as a NextDNS profile; writing it as a **Custom** hostname overwrites the user's own custom hostname | [src] `ProviderSelectionRepository`, `NextDnsProfileRepository:68,168`, `ProviderSelection.kt:197` | **D19** (*owner*): recommended **A′**, one hostname slot per enhanced provider and an unlisted provider `adguard_account`. Replaces §3.7's `PrivateDnsLink` (no extra abstraction needed): plan `2026-12-13-adguard-devices-and-phone-use.md` Tasks 1–2. **2026-12-13: owner decided A′; Tasks 1–2 built (committed, not gated)** |
| E2 | **Likely bug in the current NextDNS code:** removing a NextDNS profile treats it as "on this phone" when only the *stored* hostname names it, without checking that the phone's provider is NextDNS, and then writes Private DNS back to NextDNS | [src] `SettingsViewModel.onProfileRemoved` (`wasOnThisPhone = privateDnsProfileId() == removedProfileId`); `phoneProfileUse` documents why the provider check is needed. Not run | fix first, test first (new plan Task 0): small, independent, and Task 1 touches the same code. **2026-12-13: confirmed by a test and fixed (plan Task 0; committed, not gated)** |
| E3 | **Slice 7 part 2 is too big for one step:** the handoff bundles the decision, the Private DNS model, the devices list, add device and the whole device page (§7.11 also has DoH password, dedicated IPs, linked IP, private actions). That is well over CLAUDE.md §5's ~400 code lines per commit and mixes a refactor with features | handoff §3 item 2; screens design §7.11 | split into Tasks 0–5 of the new plan (fix → refactor → logic → list/add → page); the rest of §7.11 moves to Slice 8, as the screens design §9 row 3 already says for list/add/edit. **2026-12-13: Tasks 0–3 built (3 = list, add and the Settings row), one commit each; Task 4 next** |
| E4 | **The stack keeps growing without a phone test.** C9 asked for a phone run of the several-accounts work **before** AdGuard screens are stacked on it; since then three AdGuard screen commits were added; nothing has run on a device, and the next slice adds the first AdGuard write to the phone's Private DNS | handoff §1 "Phone test: none"; CHANGES 2026-11-28 → 2026-12-01 | *owner, parallel:* install the CI APK and run the 2026-12-01 "What to test" lists (sign-in, account page, C10, fresh install) **before Task 2 is merged**; a **draft pull request** to `main` (owner's call) would run CI and give one place to review 17 commits. Session work on Tasks 0–1 (no new UI) can go on meanwhile |
| E5 | **Docs disagree with each other**, so a new session can follow the wrong text: §0.7 said the screens design was "draft, owner review pending" (approved 2026-12-01; fixed above); CLAUDE.md §6 says 228 ADNS tests and "the gate runs 456" while handoff §1 says 453 = 224 + 229 (a static count of `@Test` in `app/src/test` gives 453, read 2026-12-13, not run); handoff §3 puts the devices list and add in Slice 7 part 2, screens design §9 puts them in Slice 8; §0.7 item 2 still lists `ActivationMode.DashboardOnly` (code still says `NextDnsControlOnly`, 14 uses) | `grep` 2026-12-13 | fixed in this revision (CLAUDE.md §6, handoff §3, screens design §9 note); the `DashboardOnly` rename moves to Slice 11 (wording), it changes no behaviour |
| E6 | **Live checks are blocked in today's sandbox.** `api.adguard-dns.io` and `adguard-dns.io` were refused by the session's network settings (proxy HTTP 403, 2026-12-13). CLAUDE.md §9 requires a changelog re-read at the start of every AdGuard task, and D15 needs the dashboard's labels | [run] `curl` 2026-12-13 | *owner:* allow those two hosts for sessions, or accept **[live 2026-12-01]** facts for this slice. New strings carry `<!-- D15: not re-checked -->` until then |
| E7 | **R8 proof needn't wait for a phone.** Handoff names a real release sign-in as the only proof that AdGuard DTOs survive R8; the release build's `mapping.txt` already shows whether DTO fields keep their names | CLAUDE.md §9 "JSON models" | add a `mapping.txt` check to the verification of each slice that adds DTO use (new plan Task 5); the phone test stays the final proof |

**Order from here** (replaces §0.7's list for what is left):

0. *Owner, in parallel:* D19; phone run of the current CI APK (E4); network decision (E6); credential hygiene from
   2026-12-01 (change the AdGuard password, delete the API key that was sent in chat).
1. **Slice 7 part 2** = plan `docs/superpowers/plans/2026-12-13-adguard-devices-and-phone-use.md`:
   Task 0 fix (E2) → Task 1 hostname slots (refactor) → Task 2 AdGuard device as Private DNS (logic) → Task 3 devices
   list + add → Task 4 device page core + Settings row → Task 5 verification and docs. Gate and build after the
   implementation, as the owner asked, then once per commit before it is made.
2. **Slice 6, reduced** (Home: Connected card, usage strip, server switches; Q5), as §0.7 item 4.
3. **Slice 8** (now also the rest of §7.11: rename/move, DoH password with `SecretUrl`, dedicated IPs, per-device
   stats), then **8b, 9, 10, 11, 12** as §0.7 items 5–6.

**Progress 2026-12-15:** item 1 is **done**: plan `2026-12-13-adguard-devices-and-phone-use.md` Tasks 0–5, with Task 4
revised against the live website (device page with protection, Use on this phone, type/name/server, last activity,
encrypted and dedicated addresses, remove; list activity; Change Provider's current AdGuard row). From Slice 8's
§7.11 part, rename/type/move, dedicated addresses and last activity are therefore done too. E6 resolved for that
session (both AdGuard hosts reachable; spec v1.17.4 unchanged). Next: item 2, Slice 6 reduced. **§0.9
(2026-12-17) recommends Slice 8 first and Slice 6 later; the owner agreed (D20, decided 2026-12-17).**

### 0.9 Revision 2026-12-17: critical review after Slice 7 part 2, revised order

**Why.** The owner asked for a critical look at the plan and the next steps before more is built. Checked against the
branch `claude/magical-noether-4po977` at `2b612a3` (30 commits, 141 files, +11,577 / −835 lines on top of `main`
`76217a2`; no open pull request, #1 and #2 were merged in November) and the docs, read 2026-12-17. Nothing was built
or run (owner: gate and build after the implementation). Where §0.8 and this section disagree, **this section wins**.
*Owner* marks items that need the owner.

**Findings**

| # | Finding | Evidence | Resolution |
|---|---|---|---|
| G1 | **The untested, unmerged stack keeps growing, and the phone-test conditions had no teeth.** C9 and E4 asked for a phone run "before Task 2 is merged", but nothing on this branch is ever merged, so the condition was never reached. The branch now writes the phone's Private DNS for AdGuard devices under a new stored key (D19), the riskiest path, never run. CI proves only the tip: runs for `a833673` … `31b0f57` were cancelled by the next push; the per-commit gate claims rest on local runs | `git rev-list --count 76217a2..HEAD` = 30; handoff §1 "Phone test: none"; ~90 numbered "What to test" items in the CHANGES entries since 2026-11-28, some superseded (the ADNS migration was removed); `gh api …/actions/runs` 2026-12-17: tip `2b612a3` green (run 49490652457), four earlier runs cancelled | Make the phone run a real gate. (a) Session, docs only: **one ordered phone script** `docs/phone-test.md` (deduplicated, superseded items dropped, grouped by flow, each check with its expected result). (b) *Owner:* install the tip's CI APK as a fresh install and run the script. (c) *Owner:* a **draft pull request** to `main` now (CI and one place to review); merge it after the phone run passes, so later slices build on a tested base. **No further slice is merged to `main` before that run**; session work may go on meanwhile on the branch |
| G2 | **"Slice 6 reduced" next is the wrong order, and it has no single definition.** Its parts differ by document. Its server protection switches would be the app's first `PUT dns_servers/{id}/settings`, whose foundation doesn't exist yet. The usage strip repeats the account page. The Connected card (§2.3) changes ADNS's Home for every user (NextDNS and presets too, D4). Meanwhile an AdGuard user cannot change a single filtering setting, and the Stats and Logs tabs are hidden for AdGuard accounts | §0.8 item 2 (Connected card, usage strip, server switches) vs screens design §9 row 2 (settings groups, Home, account page — built 2026-12-01 —, badge) vs §7 Slice 6 (chip and sheet, dropped by C4). [src 2026-12-17]: `AdGuardApi.updateDnsServerSettings` has no caller; no body builders; device writes are one-at-a-time only inside one ViewModel (`AdGuardDeviceViewModel`, `working != null`), not per (account, server) across screens as CLAUDE.md §9 asks | **D20** (*owner*): **Slice 8 before Slice 6.** Slice 8.1 builds the settings write path once; Slice 6 later reuses it and keeps only what Home adds (Connected card, honest headline, server switches). The usage strip stays on the account page. Recommended: yes. **Decided: yes (owner, 2026-12-17)** |
| G3 | **Slice 8 is the largest slice and has no task split**: seven pages, server create/rename/delete, the rest of §7.11, a settings registry and the write path. Blocklists and Parental alone exceed CLAUDE.md §5's ~400 code lines | §7 Slice 8, §0.8 item 3, screens design §7.5–§7.11 | Split into **8.1–8.9** (order below), each a plan task of ≤ ~400 code lines, foundation first, one commit each |
| G4 | **Docs disagree again** (E5 repeats). A new session reading handoff §3 would start on work that is already done | handoff §1/§3 at 2026-12-13 (device page "next", 453 / 532 tests) while CHANGES and CLAUDE.md §15 are at 2026-12-15 (581 per flavor); CLAUDE.md §6 "453 [run 2026-12-01]"; CLAUDE.md §12 "settings-PUT semantics: still open" vs `docs/API.md` §5 (answered 2026-11-28: partial); `docs/API.md` §3.2, §3.9, §5 "API key on the private API [verify]" vs screens design F-B ([live 2026-12-01]: 401); PROJECT.md §5.4 ("not yet: devices"), §8 ("order: plan §0.7"), §10 ("write semantics not checked") | Fixed in this revision. Cause: the same fact is copied into several files, and the handoff changes only when asked. *Owner:* allow each plan's closing docs task to update handoff §1 and §3 (CLAUDE.md §3 now says "when the owner asks"); test counts live only in handoff §1 |
| G5 | **Network refused again.** `api.adguard-dns.io` and `adguard-dns.io` answered the session's proxy with HTTP 403 (E6 recurs; on 2026-12-15 both were reachable). The start-of-task changelog re-read (CLAUDE.md §9) and the D15 label check need them | [run 2026-12-17] `curl` of `swagger/openapi.json` and `api/CHANGELOG.md`: "CONNECT tunnel failed, response 403"; not worked around. Last read: spec v1.17.4 [live 2026-12-15] | *Owner:* allow both hosts for the session that builds Slice 8 (it adds the most labels), or accept [live 2026-12-15] facts with `<!-- D15: not re-checked -->` on new strings |
| G6 | **The D15 licence risk grows with every page.** All AdGuard labels copy the dashboard's wording; the licence is to be checked "before release". If it fails then, every label of Slices 7–10 is rewritten | CLAUDE.md §14 D15; Slice 8 adds most of the labels | *Owner:* settle D15 (ask AdGuard, or choose our own wording) **before Slice 8's pages** (8.2 on). 8.1 adds almost no strings, so it isn't blocked |
| G7 | **Deadline checked: no risk.** AdGuard removes the deprecated v1 lists in January 2027 | [src 2026-12-17] `AdGuardApi.kt` lists only through `oapi/v2/dns_servers`, `oapi/v2/devices`, `oapi/v2/filter_lists`; `AdGuardApiDeprecationTest` guards it | none |
| G8 | **No milestone before full parity.** D14 leaves 8, 8b, 9, 9b, 10, 10b, 11 and 12 before AdGuard support can be released or handed to testers, which keeps G1's stack growing | §0.4, §0.8 order | **D21** (*owner*): a first milestone **M1 "AdGuard everyday use"** = 8.1–8.7, 10 (Logs, with Allow/Block through 8.5's user rules), 6 (Home), 11 (tile and notification wording); then phone run, merge, test release (roadmap Phase 1). Logs before Stats: "why is this site blocked? allow it" is the everyday task and builds on 8.5; Stats has nothing to act on. D14 stays the end goal. Recommended: yes. **Decided: yes (owner, 2026-12-17)** |
| G9 | **No UI is ever seen here**, and the instrumented tests only compile | CLAUDE.md §6, §10 | Optional, *owner*: a CI job that runs the instrumented tests on an emulator (a new GitHub Action, so the owner's yes first). Not needed for M1 |

**Slice 8, split (G3).** Each part: plan task, tests first, gate, CHANGES, previews light/dark, "not seen on a phone".

| Part | What | Notes |
|---|---|---|
| 8.1 | **Settings foundation + Security page.** `data/adguard/settings/`: one read of `dns_servers/{id}/settings` feeding every page; pure body builders that send only the changed nested field; **one writer per (account, server)** shared by every screen (a registry of coroutine `Mutex`es keyed by account and server, holding no account data, shaped like `AdGuardRefreshLocks`; created once in the `Application`); re-read wins over the status code; errors from `AdGuardProblem` as the device pages map them. The shared setting-row model is extracted just in time (C6, refactor-only commit first). Security (§7.6) as its first user: plain switches | the foundation that Home's switches (Slice 6) and every later page reuse; MockWebServer tests for each failure shape; mutation: send the whole settings object; two writes to one server at once |
| 8.2 | Advanced (§7.5: blocking answer, TTL, toggles; Actions → website links) | radio dialog, TTL validation |
| 8.3 | Settings main page server group (§7.0): summaries and master switches | ask the owner before a new shared row component (§7.0 note) |
| 8.4 | Access (§7.10) | `AccessClientValidation` |
| 8.5 | User rules (§7.8) | complete-list write (CLAUDE.md §9) |
| 8.6 | Blocklists, built-in (§7.7) | complete-list write |
| 8.7 | Parental control (§7.9): switches, pause schedule, services | `AdGuardSchedule` (plan `2026-12-19-adguard-parental.md`, §0.13); "pause", never "block" (AG-26) |
| 8.8 | Servers: create, rename, delete (§7.4) | after M1 |
| 8.9 | Device extras (§7.11 rest): DoH password (`SecretUrl`, AG-21), dedicated IPv4 *Assign*, linked IP | after M1 |

**Order from here** (replaces §0.8's list for what is left; the owner said yes to D20 and D21 on 2026-12-17):

0. *Owner, in parallel:* G4's handoff rule; network for Slice 8 (G5); D15 licence (G6); credential hygiene
   from 2026-12-01 (change the AdGuard password, delete the API key that was sent in chat); `CI_*` secrets
   (RELEASE.md §3b).
1. **Phone gate (G1):** `docs/phone-test.md` written 2026-12-17 (docs only, one commit); owner runs it on the tip's CI
   APK and opens a draft pull request to `main`; merge after the run passes.
2. **Slice 8.1** (plan with `superpowers:writing-plans`, owner's yes, then test-first). **Done 2026-12-17** (plan
   `2026-12-17-adguard-settings-foundation-and-security.md`; two changes from the table above: `AdGuardServerWrites`
   lives in `ApiClient` beside the other shared AdGuard state instead of the `Application`, and no shared row model
   was extracted, because the page reuses `ToggleSettingRow` as it is). Then **8.2 → 8.7**.
3. **Slice 10** Logs (10b filters later).
4. **Slice 6** Home on 8.1's write path.
5. **Slice 11** wording → **M1**: phone run, merge, test release.
6. After M1: 8.8, 8.9, 8b, 9 / 9b, 10b, 12.

### 0.10 Revision 2026-12-18: second critical review after Slice 8.1, revised order

**Why.** The owner asked for a critical look at the plan and the next steps before 8.2 is built. Checked against the
branch at `7501ce5` (38 commits, 152 files, +13,523 / −851 on top of `main` `76217a2`; no pull request; CI green on
the tip, run 50179814534 [run 2026-12-18, `gh api …/actions/runs`]), the 8.1 code and the live AdGuard spec. Nothing
was built or run (owner: gate and build after the implementation). Where §0.9 and this section disagree, **this
section wins**. *Owner* marks items that need the owner.

**Findings**

| # | Finding | Evidence | Resolution |
|---|---|---|---|
| H1 | **The phone gate (G1) still hasn't happened, and M1 puts the next phone run nine slices away (8.2–8.7, 10, 6, 11).** The stack grew from 30 to 38 commits since G1 was written; it now also writes AdGuard server settings. The script exists | handoff §1 "Phone test: none"; `docs/phone-test.md` (2026-12-17); no pull request [run 2026-12-18]; tip CI APK built (run 50179814534) | Unchanged from G1, made explicit: *owner* runs `docs/phone-test.md` on the tip's CI APK and opens the draft pull request. It is the single step that lowers risk most. Session work goes on meanwhile, but each slice adds its checks to the script, so the run gets longer the longer it waits |
| H2 | **The 8.1 "foundation" carries only on/off values.** Its plan scoped the page ViewModel as "generic for a page of boolean rows"; `serverSettings` maps the answer to `Map<AdGuardSettingId, Boolean?>`, so TTL, the blocking answer, rule counts and every list are dropped at the data layer. Each later page needs one of those: 8.2 a number and an object, 8.3 counts for its summaries, 8.4–8.7 lists. Handoff §3's "8.2 reuses the ViewModel for its switches and adds the dialog and TTL" would grow a second read and write path beside the first | [src 2026-12-18] `data/adguard/settings/AdGuardServerSettingsCalls.kt`, `AdGuardServerSettings.kt`; 8.1 plan line 43 | **Slice 8.1b, Task 1 (refactor only, own commit):** one plain snapshot `AdGuardServerSettings` (all 13 fields, lists included, nulls kept as "unknown"), mapped once from the DTO in `data/adguard/settings/`; registry rows read from it (the existing file `AdGuardServerSettings.kt` holds the registry, so the plan picks the names). Security behaves exactly as before: existing tests change only where a type changes, none in what they expect; new mapper tests |
| H3 | **List writes are the riskiest operation left, and none is built.** AdGuard *replaces* a list with what is sent. One mistake (a list taken from a read that lacked the field, read as empty; or the page's older copy instead of a fresh read) deletes a user's rules, blocklists or blocked services on their real account, with no undo. Four pages (8.4–8.7) and Logs' Allow/Block (Slice 10) need it; if each page writes its own, the mistake can be made four times | `docs/API.md` §3.5 [live 2026-11-28]: `filter_list` and `rules` replaced; DTO lists are nullable (`AdGuardServerDtos.kt`), and Gson leaves a missing field null (CLAUDE.md §9) | **Slice 8.1b, Task 2:** one list-edit path in `data/adguard/settings/`, callable from any ViewModel (the Rules page and the Logs tab alike): under the (account, server) lock, **read fresh → refuse when the list is missing → apply one edit to that fresh list → send the complete list → re-read** (the re-read wins). Tests first: exact bodies, a missing list sends nothing, entries the edit doesn't touch go back unchanged (custom filter lists included), every failure shape. Mutation checks: edit the page's copy instead of the fresh read; send when the list is missing; drop an untouched entry |
| H4 | **The page order 8.2 → 8.7 follows the numbering, not risk or value.** Advanced (8.2) is the page an everyday user needs least and the only one that needs a live semantics check first (H9). User rules (8.5) is the simplest list (strings), the first user of H3's path, and Logs' Allow/Block depends on it. The server group page (8.3) shows a summary of every other page and waits on the owner's answer about a new row component (screens design §7.0), so it fits after them | screens design §7.0, §7.5, §7.8; §0.9 G8 (Logs builds on 8.5) | New order inside M1 (**M1's content, D21, is unchanged**): **8.1b → 8.5 User rules → 8.6 Blocklists → 8.7 Parental → 8.4 Access → 8.3 server group → 8.2 Advanced**. *Owner:* yes or no |
| H5 | **D15 is still open, and §0.9 G6 makes it block every page from here.** Waiting costs more than the risk it guards: every AdGuard label is already an `R.string`, so a rewrite at release changes `strings.xml` only (no code, no tests); today that is 126 `adguard_*` strings, some of them already in our own words | CLAUDE.md §14 D15; [src 2026-12-18] `grep -c 'name="adguard' app/src/main/res/values/strings.xml` = 126, under four D15 comments | *Owner*, one of: **(a)** keep the dashboard wording now and ask AdGuard in parallel, rewrite only if they say no (recommended: users recognise the website's words, and nothing waits); (b) our own wording from 8.5 on; (c) wait for AdGuard's answer before any page. 8.1b adds no strings, so it doesn't wait either way |
| H6 | **The "VIEWER isn't shown read-only" item can't happen in this version.** The app never sends `X-Account-Id` (it stores `null` for every account, D17), and without it AdGuard works on the login's own account, where the user is the owner | [src 2026-12-18] `AccountRepository.kt:137` (`adGuardAccountId = null`), `AdGuardCredentialInterceptor.kt:91`; `docs/API.md` §3.1 | Moved from "open from 8.1" to team accounts (D17, later). PROJECT.md §10 and `docs/API.md` §3.5 corrected |
| H7 | **Slices 10 and 6 are unsplit, as 8 was (G3 repeats).** Logs has paging, a reason table (12 sources × 7 statuses), filters, a detail sheet, actions and a whole-account clear. Home's Connected card changes ADNS's Home for every user (D4), still unsettled | §7 Slice 10; screens design §7.3, §7.13; §0.9 G2 | Split Logs before it is built: **10.1** list + detail (read only), **10.2** Allow / Block through H3's path, **10.3** filters and Clear log. Slice 6 settles the D4 question in its own plan, with the owner |
| H8 | **Small doc drift (G4 again).** Handoff §1 says CI checked only `2b612a3` (the tip is green too); handoff §2 "Next plan to write: Slice 8.1" and §4's example task are for work already done; `docs/API.md` §3.5 calls list replace-or-merge "[verify]" one bullet below the bullet that verified it | the files at `7501ce5` | Fixed in this revision |
| H9 | **Network and spec today.** Both AdGuard hosts answered; spec **v1.17.4**, newest changelog entry v1.17.4 (2026-10-30): no API change since 2026-12-15. The spec requires `blocking_mode` in `BlockingModeSettingsUpdate`, so the blocking answer is written as the whole `blocking_mode_settings` object, not one field; whether leaving `CUSTOM_IP` keeps the stored addresses is not stated | [live 2026-12-18] `swagger/openapi.json`, `api/CHANGELOG.md` | 8.2's plan either checks it live on a throwaway server (D18, owner's credentials in that session) or sends the addresses only with `CUSTOM_IP` and re-reads |

**Slice 8.1b — settings foundation, part 2** (one plan, two tasks, one commit each, ≤ ~400 code lines together, no
strings, no screen change): Task 1 the snapshot (H2, refactor only); Task 2 the list-edit path (H3, data only, used
first by 8.5). Then each list page is UI plus its own validation. **Done 2026-12-18** (plan
`2026-12-18-adguard-settings-snapshot-and-list-writes.md`). Names differ from H2: the snapshot is
`AdGuardServerSettingsSnapshot` (one read at one moment; `AdGuardServerSettings.kt` keeps the registry), the list path
is `editServerList` with list rows in `AdGuardSettingRegistry.lists`. Live checks that day settled what H3 left open:
`blocked_services` is replaced too, `rules` are stored verbatim (a page cleans its input), and an unknown
`filter_id` makes the whole write fail (docs/API.md §3.5).

**Order from here** (replaces §0.9's list for what is left):

0. *Owner, in parallel:* phone run + draft pull request (H1, G1); D15 option (H5); the reorder (H4); still open
   from §0.9: G4's handoff rule, credential hygiene from 2026-12-01, `CI_*` secrets.
1. **Slice 8.1b** (plan with `superpowers:writing-plans`, owner's yes, then test-first). **Done 2026-12-18.**
2. **8.5 User rules → 8.6 Blocklists → 8.7 Parental → 8.4 Access → 8.3 server group → 8.2 Advanced.** **Next: 8.5.**
3. **Slice 10** as 10.1 → 10.2 → 10.3.
4. **Slice 6** Home on 8.1's write path (D4 question in its plan).
5. **Slice 11** wording → **M1**: phone run, merge, test release.
6. After M1: 8.8, 8.9, 8b, 9 / 9b, 10b, 12.

### 0.11 Revision 2026-12-18 (evening): third critical review, before Slice 8.5

**Why.** The owner asked again for a critical look at the plan and the next step before 8.5 is built, and allowed
live checks on a throwaway account. Checked against the branch at `84d3fb1` (42 commits on top of `main` `76217a2`;
CI green on the tip, run 50226494796 [run 2026-12-18, `gh api …/actions/runs`]), the 8.1/8.1b code, the live API
(spec v1.17.4, changelog unchanged since 2026-10-30) and, for the first time for this page, the **signed-in website's
User rules page and its JavaScript bundle**. Probes ran on a throwaway server that was deleted afterwards; the other
server's rules were restored to what they were (empty); the token was revoked (401 afterwards). Nothing was built or
run (owner: gate and build after the implementation). Where §0.10 and this section disagree, **this section wins**.

**Findings**

| # | Finding | Evidence | Resolution |
|---|---|---|---|
| I1 | **Our User rules design misses the website's per-rule on/off.** The website shows a checkbox on every rule and writes a switched-off rule as **`!rule<rule>`**; checking it again strips the prefix. Built as designed (§7.8), the app would show `!rule\|\|ads.example^` as a comment reading "rule\|\|ads.example^", and could not switch it back on | [live] the checkbox sent `…"!rule\|\|ads.example^"…`, then `"\|\|ads.example^"`; bundle `uU=/^[!#]rule/`, `` `!rule${t}` `` | 8.5 shows off rules as rules with a switch and writes the same prefix (8.5 plan R1). Screens design §7.8 revised |
| I2 | **"The server is the judge" (§4.6) is wrong: the official API stores any text up to 1024 characters as a rule**, garbage included; only the length and the limit are refused. A typo'd rule is stored and silently does nothing | [live] `not a rule at all !!`, `/(unclosed/`, `\|\|exa mple^$$$foo=` → 200, stored; 1025 characters → 400 `FIELD_WRONG_VALUE` on `user_rules_settings.rules[1]`; the website validates the Block/Unblock input (domain or IP) on the page and takes custom rules unchecked | 8.5 checks the Block/Unblock input itself (pure `isDomainOrIp`, no `android.util.Patterns`, which is a stub in JVM tests, and no `InetAddress.getByName`, which looks the name up on the network) and labels anything it can't read as **Custom**, as the website does. No rule parser (AdGuard's own is a JS library; no new library). §4.6 corrected |
| I3 | **The rule limit is account-wide, and `rules_count` was documented wrong.** `account/limits.user_rules.used` is the sum over all servers, and the website's "Rules added: N of 100" shows that sum; `rules_count` skips only `!` lines, so `""`, blanks and `#` lines count and off rules are free | [live] 1 + 2 rules on two servers → used 3, page "Rules added: 3 of 100"; `["! c1","! c2"]` → 0, `["#"]` → 1, `[""]` → 1; 100 + `""` → 400 `FIELD_REACHED_LIMIT` on `user_rules_settings.rules`, 100 + `! c` → 200 | Counter from `account/limits` (one GET on open and after each write); a blank rule is refused; `docs/API.md` §3.4/§3.5 fixed (they said `""` was skipped) |
| I4 | **Every list page would copy the Security page's ViewModel.** `AdGuardSettingsPageViewModel` holds load, quiet refresh, one-write-at-a-time and the (account, server) checks (≈150 lines), but only for on/off rows; Rules, Blocklists, Parental and Access each need the same plus a list. Four copies is the duplication H2 removed one layer down | [src 2026-12-18] `viewmodel/adguard/AdGuardSettingsPageViewModel.kt`; its `calls.read` still returns `Map<…, Boolean?>` | 8.5 Task 1 (refactor only): the logic moves into a plain class `AdGuardServerSettingsPage` that keeps the snapshot; Security's ViewModel delegates to it, its tests unchanged. Task 2 adds list edits there once |
| I5 | **8.5 as designed was too big and half of it needs other slices.** "Check a domain" is a private, password-only call (8b); Import/Export need a file picker, the share sheet and a merge-or-replace dialog with limit maths; the website also has a whole-list text editor, which sends a list the user typed (outside `editServerList`'s "only the change" rule) | screens design §7.8; [live] website: Add new rule · Open editor · Import · Export · Check a domain | 8.5 = list, switch, per-rule on/off, add (four types), edit, delete, counter. Import/Export/editor → **8.5b after M1**; Check a domain → 8b (8.5 plan R2) |
| I6 | **Small website behaviours the design didn't state.** Four rule types: Block domain `\|\|x^`, Unblock domain `@@\|\|x^`, Add custom rule (as typed), Add comment `!x`; new rules go **first**; duplicates allowed; case kept | [live] request bodies captured from the website | Adopted in 8.5's plan (R3, R4: we refuse exact duplicates, which only use up the limit) |
| I7 | **Logs' Allow/Block (10.2) must know about off rules.** "Block x" while `!rule\|\|x^` exists should switch it on, not add a second rule; the website's log dialog also offers "Select domain level" | I1; bundle strings `query_log_rule_modal_checkbox_label` "Select domain level" | Noted for 10.2's plan; 8.5's pure edits (`setRuleOn`, `addRule`) are what 10.2 calls |
| I8 | **Doc drift (G4 again):** handoff §1 says CI for the 8.1b push hadn't run (it is green); `docs/API.md` said `rules_count` skips `""`; §4.6 said the server judges rule syntax; the inventory's §3.10 lacked the per-rule switch and the rule types | the files at `84d3fb1`; I1–I3 | Fixed in this revision |
| I9 | **The phone run (G1, H1) still hasn't happened; the stack is 42 commits.** From 8.5 on, every slice writes lists that AdGuard replaces whole; 8.6 (Blocklists) is the first where one write can switch off many entries. JVM tests and the live probes cover the API side; nothing covers the app on a device | handoff §1 "Phone test: none"; tip CI APK `apks-84d3fb1` | *Owner:* recommended to make the phone run **blocking before 8.6** (8.5 may be built meanwhile; its checks go into `docs/phone-test.md`). Yes or no |

**Order from here** (replaces §0.10's list for what is left; M1's content, D21, unchanged):

0. *Owner:* 8.5 plan's R1–R6: **yes (2026-12-18)**; H4 (page order) and H5 (D15 option), still open; I9 (phone run blocking
   before 8.6); still open from §0.9/§0.10: phone run + draft pull request, G4's handoff rule, credential hygiene
   (change the throwaway account's password after this session too), `CI_*` secrets.
1. **8.5 User rules** as plan `2026-12-18-adguard-user-rules.md` (Tasks 1–5). **Done 2026-12-18.**
2. **Next:** *(phone run, if I9 is yes)* → **8.6 Blocklists → 8.7 Parental → 8.4 Access → 8.3 server group → 8.2 Advanced**
   (each reuses Task 1–2's page class).
3. **Slice 10** as 10.1 → 10.2 (I7) → 10.3.
4. **Slice 6** Home on 8.1's write path (D4 question in its plan).
5. **Slice 11** wording → **M1**: phone run, merge, test release.
6. After M1: 8.5b (Import/Export/editor), 8.8, 8.9, 8b (with Check a domain), 9 / 9b, 10b, 12.

### 0.12 Revision 2026-12-18/19 (parallel session): Blocklists review, Slice 8.6 built

**Why.** The owner asked for another critical look and named **8.6** as the next step. Checked against the branch at
`84d3fb1` (42 commits on top of `main`), the 8.1b code, the live API and the **live web dashboard** (headless
Chromium, the owner's throwaway account, D18; every change made there was undone and checked by a read). Nothing was
built or run before the plan (owner: gate after the implementation). Where §0.11 and this section disagree, **this
section wins**.

**Merged 2026-12-19.** This review and Slice 8.6 were written in a session that ran **in parallel** with §0.11 and
Slice 8.5 (both started from `84d3fb1`); the branches were merged on 2026-12-19. So J4 ("8.6 before 8.5") is moot —
both are built — and J8 (shared error mapping) now sits beside §0.11 I4's shared page class: both pages use one
mapping (`AdGuardSettingsErrors.kt`) and one set of page parts (`AdGuardSettingsPageParts.kt`). Not done in the
merge: moving `AdGuardBlocklistsViewModel` onto I4's `AdGuardServerSettingsPage` (it needs the catalog as a second
read); a follow-up for 8.7, which builds on that class anyway.

**Findings**

| # | Finding | Evidence | Resolution |
|---|---|---|---|
| J1 | **The Blocklists design has two states where AdGuard has three.** Screens design §7.7 and §4.4 above give each list one switch. AdGuard's lists are **not added**, **added and on**, or **added and off**: the website's page shows the added lists with a checkbox (on/off), and its "Manage blocklists" dialog has **Add / Remove** per catalog list. One switch would have to turn "off" into either "remove" (losing the user's choice to keep a list switched off) or "off" (then nothing could remove a list) | [live 2026-12-18, website requests] untick → the list stays with `enabled:false`, the page counts only lists that are on ("Blocklists: 0"); Add → `PUT …/settings {"filter_lists_settings":{"enabled":true,"filter_list":[…every entry…,{"filter_id":"adguard_popup_filter","enabled":true}]}}` (appended, the complete list); Remove → the entry is left out of the complete list (also when it was off) | 8.6 follows the website: the page lists the **added** lists in AdGuard's order, each with a **switch** (on/off); **Manage blocklists** opens the catalog by category, each list with a **checkbox** (added). The app's own conventions settle the controls: a `Switch` is an on/off setting (`ToggleSettingRow`, as on Security), a `Checkbox` is "in my list" (ADNS's NextDNS blocklists, `GenericListScreen`). Screens design §7.7 corrected |
| J2 | **Four lists warn before they are added.** The catalog tags `1hosts_xtra`, `hagezi_pro++`, `hagezi_ultimate` and `hagezi_the_worlds_most_abused_tlds` as `problematic`; the website asks "This blocklist may cause issues" / "Add anyway" first | [live 2026-12-18] `v2/filter_lists` tags; `window.LOCALES.en` keys `manage_blocklists.issues_modal.*` | 8.6 asks the same in a `ConfirmationDialog` |
| J3 | **With the master switch off, the website keeps the lists changeable** and shows no banner (unlike Security's protections, which are shown but disabled) | [live 2026-12-18] `filter_lists_settings.enabled:false` written, page loaded: both checkboxes enabled; switched back on, read back | Rows stay changeable while the switch is off; the page adds a small hint in the dashboard's words ("Blocklists are disabled") |
| J4 | **8.6 before 8.5 is sound.** Nothing in 8.5 is needed by 8.6 or the reverse; Logs' Allow/Block (10.2) needs 8.5, but Logs comes after every 8.x page either way. 8.6 is the main ad-blocking control, its writes are on/off and add/remove by id (no free text to validate), and its catalog read is what 8.3's "Enabled: 1 of 1" summary needs | §0.9 G8, §0.10 H4; screens design §7.0, §7.7, §7.8 | New order: **8.6 Blocklists → 8.5 User rules → 8.7 Parental → 8.4 Access → 8.3 server group → 8.2 Advanced** (owner, 2026-12-18: "8.6") |
| J5 | **Custom blocklists can't be managed with the official API** (add, sync, remove are private, password logins only, Slice 8b), but they share the `filter_id` space with built-in lists and are in the v2 catalog as `type: CUSTOM` | spec v1.17.4 `FilterListV2.filter_id`; screens design §4.3 | 8.6 shows built-in lists only and a "Custom blocklists" row that opens the server's page on the website. A custom entry in `filter_list` is never shown as a built-in list and is always sent back untouched (`editServerList` edits by id) |
| J6 | **An unknown `filter_id` makes every blocklist write fail**: AdGuard refuses the whole write (400 `FIELD_WRONG_VALUE`). If AdGuard ever retires a list that a user still has, every later change would fail until that entry is removed. Dropping it in the app would delete user data silently, so the app must not | [live 2026-12-18] docs/API.md §3.5 | An added id missing from the catalog shows as its own row ("Unknown blocklist", the id underneath) that can be removed from the page; a refused write shows "Couldn't save" and the re-read |
| J7 | **The catalog is reference data, never sent back**, so the opposite rule from the settings lists applies: a malformed catalog entry (no id or name) can simply be left out | §0.10 H3; `editServerList` takes the list only from the settings read | The catalog mapper drops such entries; the settings mapper keeps refusing partial lists |
| J8 | **The Security page's error mapping is private** to its ViewModel; 8.6 needs the same mapping | [src 2026-12-18] `AdGuardSettingsPageViewModel.writeError/loadError` | Moved to top-level `internal` functions in its own refactor-only step (8.6 Task 1) |
| J9 | **H1 still stands:** no phone run, no pull request, 42 commits | handoff §1 | Unchanged: the owner's phone run of `docs/phone-test.md` remains the most useful single step; 8.6 adds its checks to the script |

**Order from here** (after the merge; replaces §0.11's list for what is left):

0. *Owner:* phone run + draft pull request (H1, I9, J9: 8.5 and 8.6 are now both unrun on a phone); H5 (D15
   option); G4's handoff rule, credential hygiene, `CI_*` secrets.
1. ~~8.5 User rules~~ **done 2026-12-18**; ~~8.6 Blocklists~~ **done 2026-12-19** (plan
   `2026-12-18-adguard-blocklists.md`).
2. **Next: 8.7 Parental** (on `AdGuardServerSettingsPage`; first move `AdGuardBlocklistsViewModel` onto it, refactor
   only) → **8.4 Access → 8.3 server group → 8.2 Advanced**.
3. **Slice 10** as 10.1 → 10.2 (I7) → 10.3.
4. **Slice 6** Home on 8.1's write path (D4 question in its plan).
5. **Slice 11** wording → **M1**: phone run, merge, test release.
6. After M1: 8.5b, 8.8, 8.9, 8b, 9 / 9b, 10b, 12.

### 0.13 Revision 2026-12-19: fourth critical review, before Slice 8.7 (Parental)

**Why.** The owner asked for a critical look at the plan and the next step, and allowed live checks on a throwaway
account. Checked against the branch at `99b3f43` (57 commits, 177 files, +19,720 / −860 on top of `main`; no pull
request; **CI green on the tip**, run 50430460832 [run 2026-12-19, `gh api …/actions/runs`]), the 8.1–8.6 code, the
live API (official and private reads and writes on a throwaway server `probe-8.7`, created and deleted) and, for the
first time for this page, the **signed-in website's Parental pages and their JavaScript** (headless Chromium). The
owner's real server `Default` was only read (parental off, empty schedule, no service blocked, unchanged). Nothing was
built or run (owner: gate and build after the implementation). Where §0.12 and this section disagree, **this section
wins**. *Owner* marks items that need the owner.

**Findings**

| # | Finding | Evidence | Resolution |
|---|---|---|---|
| K1 | **The pause schedule is a list that AdGuard replaces whole**, so §4.5's rule "keep a day whose deprecated `enabled` is `false` out of the write" is wrong: a day left out is deleted too. Days without pauses are not returned at all (not 7 entries) | [live] `daily_schedule:[MONDAY 09–12]`, then `[TUESDAY 18–20:30]` → only Tuesday stored; a write of only `parental_control_settings.enabled` kept the schedule (the settings PUT is partial down to `screen_time_schedule`) | The schedule goes through `editServerList` like every list (fresh read, refuse unknown, one edit, complete list, re-read). `AdGuardListSetting` gets a nested path (`parental_control_settings` → `screen_time_schedule` → `daily_schedule`) instead of section + field. A day the app can't send back whole makes the schedule **unknown** (no edit, website link): a broken period, a repeated day, or a day whose deprecated `enabled` is `false` (its stored periods are hidden, so sending anything would delete them; read-only use of that field, never written) [the `enabled:false` case not reproduced live: unverified] |
| K2 | **AdGuard's own checks, and two traps.** Six periods → 400 `FIELD_REACHED_LIMIT` ("maximum number of periods per day: 5"); `hours: 24` → 400 `FIELD_WRONG_VALUE`; `start == end` is **accepted** (05:00–05:00 stored and shown by the website); a day sent with `periods: []` is dropped; **a day sent twice is collapsed to the first, silently, 200** | [live] each write and its re-read on `probe-8.7` | The app never sends a repeated day or an empty day (the codec builds one entry per day with pauses, Monday → Sunday). Stored periods the app wouldn't create itself (05:00–05:00) are shown as they are and can be deleted or edited, never "fixed" silently |
| K3 | **The website allows a pause across midnight**, which §4.5 and §7.9 forbid: when End ≤ Start it says "This pause goes into the next day. It will be saved as: Mon 22:00 – 23:59 and Tue 00:00 – 07:00" and stores two periods. End 00:00 is not offered (minute 00 disabled when the hour is 00). Overlaps are checked inclusively against the same day and the next day (the after-midnight part; the code also looks at the previous day, which matters only for stored pauses with start = end), and the warning names them ("This pause overlaps with: Monday (09:00 – 12:00)"). The website saves such a pause with **two separate private PUTs** (`…/parental/schedule/{DAY}`), so one can fail alone | [bundle 2026-12-19] functions around `AR=e=>{…beforeMidnight…afterMidnight}`, `AO` (inclusive overlap), `isOptionDisabled: end hour 0 && minute 0`; `LOCALES.en` `parental_pause_next_day_*`, `parental_pause_overlap_*` | Same behaviour in a pure, tested `AdGuardSchedule` (split, inclusive overlap over the day and the next day, ≤ 5 per day on each, End ≠ 00:00), saved with **one official write that holds both days** (atomic, better than the website). Wording from the dashboard (D15) |
| K4 | **No "copy to other days" on the website; "All day" replaces the day.** Per day: + (hidden once the day has an all-day pause, disabled at 5, "You've reached the limit of 5 periods per day…"), each pause with Edit and Remove ("Remove pause?" / "This will remove the pause on %day% (%time%)"); All day = 00:00–23:59, "This will remove all existing pauses for this day". Minutes in 1-minute steps | [site 2026-12-19] the schedule page and the Add pause dialog | 8.7 follows the website; "copy to other days" leaves the design (could come later as our own touch). Time entry reuses ADNS's Material 3 `TimePicker` dialog from `RecreationSection.kt` (24 h), moved to `ui/components/` first (refactor only) |
| K5 | **The service group chips are a filter, not a switch.** Tapping "AI" sent nothing and showed the AI services; a service switch sends private `PUT …/parental/web_services {id, enabled}`. Which service is in which group comes **only** from the private catalog `GET /api/v1/dns_servers/settings/web_services` (`group_name`); the official `web_services` has `{id, name, icon_svg}` (141, the same ids as `blocked_services`) | [site 2026-12-19] request log of the chip tap; [live] both catalogs | §7.9's "group switch, P per item `{group_name, enabled}`" is dropped: nothing in the app writes groups. 8.7's Services page: official catalog, search, a switch per service through `editServerList(blockedServices)`. Chips (filter) are 8b, password logins only |
| K6 | **Categories and "Respond to blocked domains" stay out of 8.7.** Categories can't be read officially (§0.1); the private parental read also carries its own `blocking_mode_settings`, which the website offers only on Team/Enterprise ("Upgrade to Team or Enterprise to use this feature") | [live] private `settings/parental` keys; [site] the main page | 8.7's main page has a "Block websites by category" row that opens the server's page on the website (as Blocklists' custom lists do); the categories page is 8b. "Respond to blocked domains" is not shown |
| K7 | **While Parental control is off**, the main page's switches stay changeable with no banner; the Services and Pause schedule pages show "This setting isn't applied because Parental control is disabled" with **Enable** and stay usable | [site 2026-12-19] parental switched off on `probe-8.7`, three pages read | Adopted (`parental_control_disabled_warning`, `parental_enable`) |
| K8 | **A third copy of the page logic is one step away.** `AdGuardBlocklistsViewModel` (328 lines) repeats `AdGuardServerSettingsPage`'s load, quiet refresh, one-write-at-a-time and (account, server) checks because it needs a second read (the catalog); Parental's Services page needs exactly that too (the services catalog) | [src 2026-12-19] the two files; §0.12 merge note | 8.7 Task 1 (refactor only): the page class learns an optional **reference read** (a catalog read with the settings, both needed before the page shows); Blocklists moves onto it with its tests' expectations unchanged; Parental uses it |
| K9 | **The phone run still hasn't happened (G1, H1, I9, J9): 57 commits, +19,720 lines, never run on a device, never merged.** Four reviews recommended it; it has not moved, while every slice adds checks to `docs/phone-test.md` (255 lines now). This sandbox has no KVM, so it can't run an emulator either | handoff §1; `ls /dev/kvm` → missing [run 2026-12-19]; tip CI APK `apks-99b3f43` (run 50430460832) | *Owner*, one of: **(a)** run `docs/phone-test.md` on `apks-99b3f43` now and open the draft pull request (recommended; nothing else lowers risk as much); **(b)** allow a CI emulator smoke job (G9: a GitHub Action that starts an emulator and runs the instrumented tests on every push; a new third-party Action, not an app library); **(c)** a hard stop: no slice after 8.7 until (a). (b) helps whatever is chosen, since the instrumented tests already compile |
| K10 | **Doc drift keeps coming back (G4, H8, I8) because the same state lives in five places** (handoff §1 and §3, CLAUDE.md §6 and §15, PROJECT.md §8, this plan's §0.x), and handoff §3 had grown into a copy of four reviews | the files at `99b3f43` | Handoff §3 keeps screen progress, the next tasks and the owner's open items; the reviews live only here. CLAUDE.md §15 keeps one line per phase |
| K11 | **M1 is still ~10 slices away** (8.7 in four tasks, 8.4, 8.3, 8.2, 10.1–10.3, 6, 11) | §0.12 order | *Owner:* move **8.2 Advanced** after M1 (recommended: the page an everyday user needs least, and the only one that needs another live check first, H9). M1's other content (D21) unchanged |
| K12 | **This session left one token pair unrevoked.** The first revoke call used the wrong parameter (400) and the token file was deleted before the documented `POST /oapi/v1/revoke_token?refresh_token=…` was used, so a 7-day token and the headless website session stay valid until they expire or the password changes | [run 2026-12-19] | *Owner:* change the throwaway account's password (already on the list). Rule for sessions: revoke with the query form and check for 401 **before** deleting the token |

**Slice 8.7 — Parental control**, plan `docs/superpowers/plans/2026-12-19-adguard-parental.md` (written 2026-12-19,
P1–P6 approved by the owner the same day): Task 1 page class reference read + Blocklists onto it (refactor); Task 2 `TimePicker`
dialog to `ui/components/` (refactor); Task 3 data (registry rows, nested list path, schedule codec and rules, services
catalog); Task 4 Parental page + Services page; Task 5 Pause schedule page + pause dialog; Task 6 docs. Categories,
chips, blocking answer: 8b. **Done 2026-12-19** (gate 826 per flavor, independent review: no critical finding; not run on a phone). **Next: 8.4 Access.**

**Order from here** (replaces §0.12's list for what is left):

0. *Owner:* K9 (a/b/c), K11, H5 (D15 option); the 8.7 plan; password change (K12); `CI_*` secrets; G4's handoff rule.
1. ~~**Slice 8.7** as its plan (Tasks 1–6).~~ **Done 2026-12-19.**
2. **8.4 Access → 8.3 server group** (→ 8.2 Advanced, unless K11 moves it after M1).
3. **Slice 10** as 10.1 → 10.2 (I7) → 10.3.
4. **Slice 6** Home on 8.1's write path (D4 question in its plan).
5. **Slice 11** wording → **M1**: phone run, merge, test release.
6. After M1: (8.2,) 8.5b, 8.8, 8.9, 8b (categories, service-group chips, custom blocklists, Check a domain), 9 / 9b,
   10b, 12.

### 0.14 Revision 2026-12-23: fifth critical review: parity and several accounts, new order

**Why.** The owner asked three things: is AdGuard integrated as seamlessly as NextDNS, are several accounts handled
correctly for both, and what comes next. Checked at `4ffe5cb` (GitHub: 66 commits ahead of `main`, 194 files; no
open pull request; **CI green on the tip**, run 50468931959) by reading the account, sign-in, first-run,
capability and settings code, plus live checks on the owner's throwaway account: a probe server and device, both
deleted; API token revoked and checked (401, `invalid_grant`). The server `Default` was only read. No gate, no build
(owner). Where §0.13 and this section disagree, **this section wins**.

**Answers**

- **Several accounts: the core is right for both services.** Each request is tagged with its account when it starts;
  the key or token is looked up by that tag and sent only to the exact host; a late 401 expires only the credential it
  was sent with; AdGuard refreshes once per account at a time; pages drop answers for an account or server no longer
  shown; switching never writes Private DNS. The gaps are around the core: L2–L5.
- **AdGuard as a native app: the settings pages are, the app around them isn't yet.** The seven areas built follow the
  website closely. But first run doesn't know AdGuard (L1), an expired sign-in is silent (L2), and two of the four
  tabs (Stats, Logs) are missing (L6).

**Findings**

| # | Finding | Evidence | Resolution |
|---|---|---|---|
| L1 | **An AdGuard-only user can't get into the app without Shizuku/ADB.** First run offers NextDNS sign-in, or a preset/custom hostname that needs the permission. A NextDNS user can choose "control-only"; an AdGuard user can't, and if the permission is lost later the Activation screen has no exit for them. §7 Slice 7 and §3.6 planned both; Slice 7 closed without them and no later slice had them | [src] `OnboardingFlow.selectProvider`; `controlOnlyEligible = capabilities.canManageNextDns` in `MainActivity` and `SettingsTabRouter` | **Slice 7c**, Tasks 5a, 5b, 6 |
| L2 | **An expired AdGuard sign-in is silent.** After a refused refresh the open page closes and every AdGuard row disappears; NextDNS shows a dialog and keeps its row. The pages' own "Sign in" button is not reached on this path | [src] `SettingsTabRouter`: `adGuardAccount = … && it.signedIn` | 7c Task 4 |
| L3 | **A signed-out account can't be removed**, for either service, and counts towards the 20 | [src] the only `signOut` callers are the two account pages, both closed to a signed-out account | 7c Task 3 |
| L4 | **Two NextDNS profile actions can mix accounts**: create and remove make several calls on "the active account" without the generation check; a switch in between can show A's profiles under B | [src] `SettingsViewModel.createProfile`, `onProfileRemoved` | 7c Task 2 |
| L5 | **A temporary Keystore failure can lose accounts**: an entry that can't be decrypted is left out, and the next write drops its id from `order`. Also, signing in to a still signed-in AdGuard account leaves the replaced token pair valid | [src] `AccountRepository.load`/`write`; `AdGuardSignInViewModel.finish`. Not reproduced on a device | 7c Tasks 1 and 4 |
| L6 | **The order still puts rarely used settings before the missing tabs.** Access (8.4) says who may use a server; most home users never open it. Logs answers "why is this blocked? allow it" and Stats is the first thing users look for; both exist for NextDNS. All data for a first Stats tab is official | [live] `query_log` and seven of the eight `stats/*` reads answered 200 with data (parental categories: none yet) | **M1 changes (*owner*, D21):** in: 7c, 9a. Out, after M1: 8.4, 8.3, 8.2 (K11) |
| L7 | **Access works differently from the design.** `allowed_clients` is **not** an allow-list: with one allowed client every other client is still answered; it is only the exception to `blocked_clients`. Blocking `0.0.0.0/0` + `::/0` does cut everybody off, this phone included | [live] DoH queries to the probe device: answered with `allowed_clients:["10.0.0.9"]`; HTTP 500 from about 4 s after blocking everything, mixed answers while it spread; [docs] adguard-dns.io/kb "access" | Screens design §7.10 corrected; 8.4 must warn before an entry that covers everyone |
| L8 | **AdGuard rewrites a client:** `1234` is stored as `AS1234`, so `editServerList`'s check "is my entry in the re-read?" would report a successful save as failed. `as1234`, `AS 1234`, `AS0`, a zone id and outer spaces → 400. `blocked_domain_rules` are stored unchecked | [live] 18 client values, 11 domain values | Facts in `docs/API.md` §3.5; 8.4 writes `AS<n>` itself |
| L9 | **Logs rows need grouping.** Of the latest 1,000 rows, 367 repeat the previous row's domain within 2 s (A, HTTPS and AAAA lookups of one visit). `network` can hold a street address | [live] 716 A, 258 HTTPS, 26 AAAA | 10.1 merges such rows; `network` stays behind "Show network details" (§4.5) |
| L10 | **The phone run still hasn't happened** (G1, H1, I9, J9, K9). Slice 7c changes first run, which every new install goes through | handoff §1 | *Owner:* K9 stands. Recommended moment: right after 7c, on its CI APK, as one fresh install from first run |

**Order from here** (replaces §0.13's list)

0. *Owner:* ~~Slice 7c (P1–P5)~~ yes (2026-12-23); yes/no to the **new M1** (L6); still open: K9 phone run, H5 (D15), password
   change, `CI_*` secrets.
1. ~~**Slice 7c account parity**, plan `2026-12-23-account-parity.md`~~ **done 2026-12-23** → **phone run** (L10), one
   fresh install from first run (`docs/phone-test.md` sections A and O).
2. **Slice 10** Logs: 10.1 list and detail (L9; the tab gate in `MainActivity` still asks for a NextDNS session) →
   10.2 Allow / Block (I7) → 10.3 filters and Clear log.
3. **Slice 9a** Stats tab from official calls: chart, domains, companies, destinations, request types, blocklists.
4. **Slice 6** Home → **Slice 11** wording → **M1**: phone run, merge, test release.
5. After M1: 8.4 Access (facts ready: L7, L8), 8.3, 8.2, 8.5b, 8.8, 8.9, 8b, 9 (private cards), 9b, 10b, 12.

If the owner keeps D21 as it is: 8.4 → 8.3 → 10 → 6 → 11.

### 0.15 Revision 2026-12-23 (evening): every AdGuard page before the release

**Why.** The owner decided (2026-12-23): Stats before Access, server group and Advanced (§0.14 L6: yes); **all AdGuard
pages are built before the release**; parity with the web dashboard as close to 1:1 as possible; the app must be fast and
efficient, and easier to use than the dashboard. Recorded as **D22**; it replaces D21's "test release after M1". Where
§0.14 and this section disagree, **this section wins**. Checked against the inventory, the screens design and the code at
`84a4521`; nothing was built.

**What changes**

- **M1 is a checkpoint, not a release:** phone run and merge to `main`, so the rest is built on something tried on a
  phone. Leaving the first phone run to the end would be the biggest risk of this decision (L10).
- **Q3 (screens design §10) is overruled by D22:** import, reset and remove-all are built in the app too, not linked.
- **The rest had no fixed order** (8b was one line for seven features). Split below, with an owner for every open item.
- **Speed and ease of use are rules for every slice**, plus a check of the whole app at the end (12b, 12c).

**Order from here** (replaces §0.14's list)

| Step | Slice | What | Why here |
|---|---|---|---|
| — | *Owner* | Phone run on the newest CI APK (`docs/phone-test.md`, A and O first) | any time; findings go before new slices |
| A1 | 10.1 | Logs: list and detail, read only (L9) | missing tab |
| A2 | 10.2 | Logs: Allow / Block (I7) | uses 8.5's rules |
| A3 | 10.3 | Logs: filters (search, period, status, device) and Clear log | |
| A4 | 9a | Stats tab from official calls, with period and device filter; a tap opens Logs filtered | needs 10.3's filters |
| A5 | 6 | Home: Connected card, usage, servers with switches | shows Stats numbers, so after 9a |
| **M1** | | **Checkpoint: phone run, merge to `main`** | |
| B1 | 8.4 | Access (facts ready: L7, L8) | |
| B2 | 8.2 | Advanced; first a live check of the blocking answer (H9) | |
| B3 | 8.8 | Servers: create, rename, delete, numbers per server | |
| B4 | 8.9 | Device extras: DoH password, dedicated IPv4, requests and blocked per device; "Set up another device" with the link generator | |
| B5 | 8.5b | User rules: import, export, text editor | |
| B6 | 9b | Companies and Destinations pages | official data; the blocked-first sort comes with C5 |
| B7 | 8.3 | Server group: summaries and master switches | sums up every page, so last of B |
| C1 | 8b.1 | `AdGuardWebApi` (private API) with its fallback, then parental categories and service chips | foundation for C2–C6 |
| C2 | 8b.2 | Custom blocklists; blocklist details sheet | |
| C3 | 8b.3 | Check a domain | |
| **next, session: C4** | 8b.4 | Server actions (export, import, reset, clear statistics, remove all devices); device clear logs/statistics, protocol, linked IP | the most destructive, so late |
| C5 | 9c | Stats and Home extras: change against the previous period, top clients, encrypted share, blocked-first sort, account protection switch | |
| C6 | 10b, 8b.5 | Logs: other filters, auto refresh (off by default); account: log and statistics retention, time zone, e-mail reports, export logs, API keys | |
| D1 | 11 | Tile, notification and wording | names every feature, so after them |
| D2 | 12a | **Parity check:** every inventory page against the app, live | |
| D3 | 12b | **Performance check** (targets below) | |
| D4 | 12c | **Ease-of-use and accessibility check** (criteria below) | |
| D5 | 12 | Release readiness: D15 and D6 licences, store texts, full phone run, **release** | |

**Limits of 1:1 parity** (*owner:* say if one should be built anyway)

- **Changed by D23 (§0.16 N12): team members, custom domains and Setup ID are in the plan.**
- **Stays on the website:** billing, trial, promo, survey, website theme and
  language. The world map becomes a ranked country list (no map library).
- **C1–C6 use AdGuard's private API** (D16): only for e-mail/password sign-ins (an API key gets 401), and AdGuard can
  change it without notice. Each feature then falls back to "Open on the website" (AG-23).
- **Paid features** (dedicated IPv4, custom domains, "Respond to blocked domains", rate limit) can't be tried on the
  Starter test account: shown read-only or as "Not in your plan" until a paid account is available.

**Rules for every slice (D22)**

- *Efficient:* no request before a page opens; one read feeds a whole page; lists page and have stable keys; no polling;
  parsing and sorting off the main thread, never in composition; kept data shows at once, then refreshes quietly.
- *Native, and better than the dashboard:* the same task takes no more taps than on the website; saved at once with
  undo or a clear message (no Save button); related pages link to each other (Stats → Logs → Allow/Block); one-handed
  reach, 48 dp targets, 200 % font, TalkBack; the plan of each slice says what is better than the website and how.

**Performance targets for 12b** [src `84a4521`, read, not measured]

| Finding | Where | Direction |
|---|---|---|
| The uptime text ticks every second and is collected at the root of `MainActivity`, so on every tab, and `collectAsState` isn't tied to the lifecycle, so probably in the background too | `MainViewModel.runningTimeFlow` | collect it only in Home's text; lifecycle-aware collection needs `lifecycle-runtime-compose` (*owner's yes*, §9) |
| Logs rows have no key: new or merged rows make visible rows compose again | `LogsScreen.kt:329` | stable key; 10.1 must not copy this |
| `DnsRepository` is built in at least nine places, each with its own scope that is never cancelled | `DnsRepository.kt` | one instance on the app scope |
| Opening NextDNS Stats loads every card and then the graph of every other period | `StatsViewModel.prefetchGraphs` | measure; drop the prefetch if it isn't felt |
| The language catalog is read and parsed on the main thread when an activity starts | `Locales.sync` | measure at cold start first |

Start-up time, scrolling and battery can only be **measured on a phone**; here only the code can be checked. Slices A–C
follow the rules from the start, so 12b is mostly ADNS's older code.

---

### 0.16 Revision 2026-12-23 (night): sixth critical review, before Slice 10.1 (Logs)

**Why.** The owner asked for a critical look at the plan and the next step. Checked at `746b31b` (79 commits ahead of
`main`, no open pull request, CI green on the tip, run 51250821524): the code Logs touches, the spec (still v1.17.4), the
whole query log of the owner's throwaway account (16,100 rows), a throwaway server and device with one request per
filtering reason, and the website's Query log page and its strings. No gate, no build (owner). §0.15's order and rules
stay; where they disagree, **this section wins**.

**Update the same night:** the owner asked for **complete 1:1 parity, by the official API or by the call the website makes**
(D23), so the whole website was read again: inventory §7 gives each of its 128 operations a place. Result: N11–N14.

**Answer.** The next step is right: **Slice 10.1 Logs** (plan `2026-12-23-adguard-logs.md`; approved and built the same day). Its
assumptions were not: built as described, the tab would often be empty (N1), could stop loading (N5), could crash (N6)
and would mislabel blocked sites (N3).

**Findings**

| # | Finding | Evidence | Resolution |
|---|---|---|---|
| N1 | **"Last 24 hours" as the default period shows an empty tab** to anyone who didn't use the server that day. The website asks for no period | [live] `LAST_HOUR_24`: 0 rows, `LAST_DAYS_90`: 16,100; [site] first request `query_log/scrollable?limit=20` | 10.1 asks for `LAST_DAYS_90` (about 1 s, 100 rows); a period becomes a filter. §4.11 corrected |
| N2 | **Bug in the User rules page (8.5):** a rule for a name with non-Latin letters is saved as typed and never works | [live] `\|\|münchen.de^` → answered normally; `\|\|xn--e1awd7f.com^` → blocked. [src] `isDomain` accepts any letter, `buildAdGuardRule` doesn't convert | Task 0 of the Logs plan. 10.3 and 8.4 (blocked domains) use the same function |
| N3 | **"Blocked" is not only the two blocked statuses.** *Block adult websites* logs `MODIFIED` + `PARENTAL_ADULT`; safe search and YouTube mode log `MODIFIED` too, but those sites work | [live] probe; the website has own labels for modified "Adult", "Safebrowsing" and "NRD" | Status **and** source decide (P3). Threats and new domains: from the website's strings, not seen live |
| N4 | **Filters come too late.** Only 3 % of the rows (476 of 16,100) are blocked: one in 34. Allow/Block (10.2) without a way to find those rows is hard to use | [live] | All/Blocked chips in 10.1; search, device and period (old 10.3) become **10.2**; Allow/Block becomes **10.3**. Clear log deletes the whole account's log, so it moves to C4 |
| N5 | **Folding can stop endless scrolling.** ADNS loads more when the *number of rows* changes; a page that folds completely changes nothing | [src] `LogsScreen.kt`, `LaunchedEffect(state.query, index, items.size)`; [live] folding neighbours within 2 s: 16,100 → 9,992 rows (−38 %) | Trigger on the cursor; go on by itself when a page adds no row |
| N6 | **The log has exact duplicates** (187 of 16,100), and Compose doesn't allow a repeated list key (it throws). §0.15 only said "stable row keys" | [live]; [docs] `LazyListScope`: "Using the same key for multiple items in the list is not allowed"; that it throws is not tried here | Key with a counter, tested |
| N7 | **The once-a-second uptime tick reaches every tab**, so Logs would redraw under the user's finger. No library is needed to fix that part | [src] `MainActivity.kt:141` collects `runningTimeFlow` at the root | Task 1 now instead of 12b; only the background part waits for `lifecycle-runtime-compose` |
| N8 | **The log belongs to the device.** Moving a device to another server takes its whole history along; deleting it makes its rows disappear | [live] a device's 1,658 old rows were listed under its new server after a move; a deleted device's rows were gone 2 s later | Says so in 8.8/8.9's dialogs; phone test section P. Facts in `docs/API.md` §3.3 |
| N9 | **The release has steps that wait for other people**, planned last: AdGuard's and NextDNS's answer about their texts (D15/H5, D6), F-Droid's review | §0.15 D5; roadmap plan, Phase 1 | *Owner:* send both questions **now**; they block nothing until D5, but only if asked early |
| N10 | **79 commits, still nothing run on Android** (L10 and five reviews before it). The plan relies on one person finding time | handoff §1 | *Owner:* the phone run stands. New, cheaper than K9 (b): a CI job that starts the **release** APK in GitHub's own emulator, with no third-party action (below) |

| N11 | **"Official first, private later" means building Logs, Stats and Home twice**, and the first version isn't 1:1. The website's log shows company names, the client's IP address and city (when logged) and finds new requests by itself; the official log has none of it | [live] `query_log/scrollable`: 16,100 rows, 16,100 different `unique_id`s, company names on 80 % of rows, `…/update` returns only what is new; `stats/general` fills the whole Statistics page in one call instead of seven | **D23.** `AdGuardWebApi` moves from C1 to A0. Logs, Stats and Home get two sources behind one model: the website's call for e-mail/password sign-ins, the official one for API keys and as fallback |
| N12 | **Three things had no slice:** Setup ID, DDNS for the home IP address, Team features (members, custom domains) | inventory §7, checked by script against all 128 operations | 8.9b, 8b.4, 8c. Only payment, adverts, survey, contract and the website's own theme and language stay out |
| N13 | **"Deny other protocols" can cut this phone off:** Android's Private DNS is DoT, the switch allows only DoH | [site] dialog "Allow DoH only? … All other protocols will be blocked" | 8.9: refuse or warn for "This phone" |
| N14 | **Android fills the log itself:** each Private DNS check asks for `<random>-dnsotls-ds.metric.gstatic.com`, shown as *Unblocked* | [live] the owner's phone on the test server | Nothing hidden (1:1); a hint in the details |

**N10, the emulator job (*owner*: yes or no).** GitHub's Linux runners support a hardware-accelerated Android emulator
([changelog 2024-04-02](https://github.blog/changelog/2024-04-02-github-actions-hardware-accelerated-android-virtualization-now-available/));
the SDK's own `sdkmanager`, `avdmanager`, `emulator` and `adb` are enough. The job would install the signed foss release
APK, go through first run, open Settings, take screenshots (light, dark, 200 % font) and fail on a crash. That would show
start-up and R8 crashes and give the first pictures of our screens. It can't replace the phone: no real Private DNS use,
no Shizuku, no signed-in pages without credentials in CI (never: D18). Not tried yet; one commit, separate from Logs.

**Order from here** (changes to §0.15's table; everything else stays)

| Step | Slice | What |
|---|---|---|
| — | *Owner* | ~~P1–P7 of the Logs plan~~ yes; phone run; N9's two questions; yes/no to N10 |
| ~~A0~~ | 8b.0 | **done 2026-12-23:** N2 fix, N7 fix, `AdGuardWebApi` with its rules. Open: the emulator job if yes |
| ~~A1~~ | 10.1 | **done 2026-12-23:** Logs: list, details, All / Blocked, both sources |
| ~~A2~~ | 10.2 | **done 2026-12-23:** Logs filters, all of the website's, auto refresh, new requests, group switch (was 10.3) |
| A3 | 10.3 | Logs: Allow / Block (was 10.2) |
| A4, A5 | 9a, 6 | with both sources from the start: 9a takes top clients and encrypted requests, 6 the change against the previous period and the account switch from **C5, which is then empty** |
| **M1** | | unchanged |
| B4 | 8.9, 8.9b | also N13; Setup ID |
| B6 | 9b | with the blocked-first sort |
| C1 | 8b.1 | only categories and service groups are left |
| C4 | 8b.4 | also **Clear log** and DDNS |
| C6 | 8b.5 | the log's other filters and auto refresh go to 10.2 |
| C7 | 8c | Members and custom domains, when a Team account can be used for testing (*owner*) |

**Suggestion to think about, not decided:** merge to `main` after the phone run even if that is before M1. 79 commits on
one branch make every later problem harder to find.

---

### 0.17 Revision 2026-12-23 (seventh critical review, before Slice 10.3): one order, the rule buttons

**Order from here (complete; replaces every earlier list)**

| Step | Slice | What |
|---|---|---|
| ~~10.3~~ | 10.3 | **done 2026-12-23:** Logs: block, unblock, remove rule, create rule, undo (plan `2026-12-23-adguard-log-rules.md`) |
| ~~A4~~ | 9a | **done 2026-12-23:** Stats tab, both sources from the start: chart, request types, companies, destinations, domains, parental categories, top clients, blocklists, encrypted share; period, server, device and country filter; a tap opens Logs with the same period and filters (plan `2026-12-23-adguard-stats.md`) |
| ~~A5~~ | 6.1 | **done 2026-12-24:** Home, reading: is this phone protected, usage, requests and blocked with the change (account total only, U1, V3), servers with their numbers; dashboard-only mode (H1). Plan `2026-12-24-adguard-home.md` |
| ~~A6~~ | 6.2 | **done 2026-12-24:** Home, switches: protection per server and for the account, "Enable protection" on the status card, the device page's claim (U4, V1, W1–W5). Plan `2026-12-24-adguard-home-switches.md` |
| later, owner: M1 | | **Checkpoint: merge to `main` (DD4: not yet, owner 2027-01-01).** The reason to wait is gone: the release APK starts, signs in, shows its four tabs and switches Private DNS on Android 11 (HH1, 2026-12-28). **The short phone run (W4, P4)** stays: its checks marked "phone" need a real one. Sessions don't wait for it (X1); its findings go before the next slice. No pre-release (X5; *owner*) |
| **any time, owner: R2** | — | **Release dry run** (roadmap 1.2): Actions → Release → Run workflow → branch `claude/magical-noether-4po977`, key `test`. Publishes nothing, needs no secret. `release.yml` has **never run** (GG4) |
| ~~B0~~ | 9b | **done 2026-12-24:** two Stats cards fixed (X3), Companies and Traffic destination pages for both kinds of sign-in, a sheet per row with its ways to Logs; "Last hour" opens as many requests as it counts, on Home too. Plan `2026-12-24-adguard-companies-destinations.md` |
| ~~B1~~ | 8.4 | **done 2026-12-25:** Access settings; the question before a lockout, on User rules and in Logs too (Z1–Z5). Plan `2026-12-24-adguard-access.md` |
| ~~R1~~ | — | **done 2026-12-25:** update check: only a really newer version, never a crash (roadmap 2.4; X5, AA8) |
| ~~B2~~ | 8.2 | **done 2026-12-25:** Advanced settings and the link generator, which opens only while a link would be filtered (AA1–AA6). Plan `2026-12-25-adguard-advanced.md` |
| ~~B3~~ | 8.8 | **done 2026-12-25:** Servers: numbers, create, rename, delete with the app moving the devices first; a chosen server that is gone; the device page corrected (BB1–BB5, BB8). Plan `2026-12-25-adguard-servers.md` |
| ~~B4~~ | 8.9 | **done 2026-12-26:** switch rows for TalkBack (CC3), "protected" only when AdGuard recognizes the phone (CC2), numbers and protocol per device, DoH with a password, "Set up this device" with the Apple profile. Plan `2026-12-26-adguard-device-extras.md` |
| ~~B5~~ | 8.5b | **done 2026-12-26:** User rules: import (the file first, then a question with its numbers), export, the text editor, undo; the lockout question sees patterns; custom rules with international names; the limit for comments (DD1, DD2). Plan `2026-12-26-adguard-rules-import-export.md` |
| ~~B6b~~ | — | **done 2026-12-26:** two fixes to built screens: the question before protection goes on (EE2), no "protected" by a server that filters nothing (EE1) |
| ~~B7~~ | 8.3 | **done 2026-12-26:** server group in Settings: numbers, the switch of each page, Undo, questions. **B is complete.** Plan `2026-12-26-adguard-server-group.md` |
| ~~C0~~ | — | **done 2026-12-27.** **Fix:** switching something on, or ending a pause, wakes the blocked category "Software", which holds AdGuard's own address; no built screen asked (FF2, FF3). Task 1 of C1's plan |
| ~~C1~~ | 8b.1 | **done 2026-12-27:** Parental categories, group chips, the way from the log to a category. One private write; no write for groups (FF1). An API key keeps the link to the website. Plan `2026-12-27-adguard-parental-categories.md` |
| E | — | **A run on the emulator only when the owner asks** (owner, 2026-12-29; until then every slice ended with one). How: `docs/emulator.md`, about half an hour with CI's finished APK. Until then a slice's screens count as "not seen on Android", and its checks are in `docs/phone-test.md` |
| ~~C3~~ | 8b.3 | **done 2026-12-28:** Check a domain: blocked or not, by what, and the way there and back; "protection is off" and "refused by Access" told apart; the rule counter names custom blocklists. Before C2 (GG1, CD1: yes). Plan `2026-12-27-adguard-check-domain.md` |
| ~~C2~~ | 8b.2 | **done 2026-12-28:** custom blocklists (see and switch with every sign-in; add with preview and login, edit, remove, update all), a list's details, Report blocking issue (Q7); three corrections to built pages (HH2, GG3, the exception `@@\|\|adguard-dns.io^`). Plan `2026-12-27-adguard-custom-blocklists.md` |
| ~~C4a~~ | 8b.4a | **done 2026-12-29:** Server actions: export, import, reset, with Undo; a file is laid over the server's settings before it is sent, for a missing switch would turn protection off (JJ1). Plan `2026-12-29-adguard-server-actions.md` |
| ~~C4b~~ | 8b.4b | **done 2026-12-29:** clear logs and statistics (device, server, account, Logs tab), remove all devices of a server, with what becomes of them. Plan `2026-12-29-adguard-clear-and-remove.md` |
| ~~C6.1~~ | 8b.5 | **done 2026-12-30:** Logs, Stats, Home and the pause schedule say what is kept and whose clock counts (KK1, KK4), with the way to the setting and back; the account page has log requests or not, both retentions, time zone, e-mail reports. Plan `2026-12-30-adguard-account-settings.md` |
| ~~F1~~ | — | **done 2026-12-31 (owner's request):** lists come to rest gently and don't jump, *Reduce animations*, the arrow with the accounts, their order (LL1). Plan `2026-12-31-feel-and-account-switcher.md` |
| ~~C6.2~~ | 10b | **done 2026-12-31:** the log as a file, CSV or JSON, instead of the website's e-mail (KK5, MM1). Plan `2026-12-30-adguard-account-settings.md`, Task 4 |
| ~~C6c~~ | 8b.4c | **done 2027-01-01:** linked IPv4 address and DDNS, for routers, consoles and TVs without encrypted DNS, asked first where AdGuard links without a word (NN2, NN3); opened from the device's page and from "Set up this device". Plan `2026-12-31-adguard-linked-ip.md`. The new host `linkip.adguard-dns.com` (MM3) is allowed (LI1: yes, 2026-12-31) |
| ~~W1~~ | — | **done 2027-01-01:** above the month's request limit AdGuard filters nothing; Home, the device's page and *Check a domain* say so instead of "protected" or "blocked". Plan `2027-01-01-adguard-used-up-month.md` |
| ~~W3, W6, W7~~ | — | **done 2027-01-01 (owner):** the Apple profile with its options, as a file and as a link; what to delete on a device after removing it; a VPN named on Home. With it *DNS Hub colors*: blue for NextDNS, green for AdGuard DNS. Plan `2027-01-01-profile-options-and-start.md` |
| ~~D3a~~ | 12b | **done 2027-01-01 (owner):** how the app starts and rests: the shield comes to rest, nothing is read each second or in the background, texts and network clients are prepared beside the first frame (OO2). Same plan |
| ~~C6.3~~ | 8b.5 | **Dropped (owner, 2027-01-02, D26):** no API keys page; they are made and deleted on the website |
| ~~P1~~ | — | **done 2027-01-02 (owner):** Change Provider has one row for the accounts of both services; getting the permission through Shizuku repaired, the ADB page clearer. Plan `2027-01-02-provider-row-and-activation.md` |
| **next, session: P2** | — | *Proposed (owner):* **the other parts that only run on Android, read as P1 read Shizuku** (PP2): Wi-Fi rules, the notification's service, tile, shortcut, start after a reboot. Each way in and out, what the main thread does, what stays running. No new feature; findings become fixes with tests |
| W4, W5, then W8, W9 | — | *Proposed (owner):* the last things the website has and the app hasn't: "nothing has come from this device" with the test page (W4) and protocol and last activity in the list (W5), which need the same numbers, so together; two rows on the account page (W8), with the average requests per day (PP1), record types explained (W9) |
| C7 | 8c | Members and custom domains, when a Team account can be used for testing (*owner*) |

**Suggestion to think about, not decided:** merge to `main` after the phone run even if that is before M1. 79 commits on
one branch make every later problem harder to find.

---

### 0.17 Revision 2026-12-23 (seventh critical review, before Slice 10.3): one order, the rule buttons

**Order from here (complete; replaces every earlier list)**

| Step | Slice | What |
|---|---|---|
| ~~10.3~~ | 10.3 | **done 2026-12-23:** Logs: block, unblock, remove rule, create rule, undo (plan `2026-12-23-adguard-log-rules.md`) |
| ~~A4~~ | 9a | **done 2026-12-23:** Stats tab, both sources from the start: chart, request types, companies, destinations, domains, parental categories, top clients, blocklists, encrypted share; period, server, device and country filter; a tap opens Logs with the same period and filters (plan `2026-12-23-adguard-stats.md`) |
| ~~A5~~ | 6.1 | **done 2026-12-24:** Home, reading: is this phone protected, usage, requests and blocked with the change (account total only, U1, V3), servers with their numbers; dashboard-only mode (H1). Plan `2026-12-24-adguard-home.md` |
| ~~A6~~ | 6.2 | **done 2026-12-24:** Home, switches: protection per server and for the account, "Enable protection" on the status card, the device page's claim (U4, V1, W1–W5). Plan `2026-12-24-adguard-home-switches.md` |
| later, owner: M1 | | **Checkpoint: merge to `main` (DD4: not yet, owner 2027-01-01).** The reason to wait is gone: the release APK starts, signs in, shows its four tabs and switches Private DNS on Android 11 (HH1, 2026-12-28). **The short phone run (W4, P4)** stays: its checks marked "phone" need a real one. Sessions don't wait for it (X1); its findings go before the next slice. No pre-release (X5; *owner*) |
| **any time, owner: R2** | — | **Release dry run** (roadmap 1.2): Actions → Release → Run workflow → branch `claude/magical-noether-4po977`, key `test`. Publishes nothing, needs no secret. `release.yml` has **never run** (GG4) |
| ~~B0~~ | 9b | **done 2026-12-24:** two Stats cards fixed (X3), Companies and Traffic destination pages for both kinds of sign-in, a sheet per row with its ways to Logs; "Last hour" opens as many requests as it counts, on Home too. Plan `2026-12-24-adguard-companies-destinations.md` |
| ~~B1~~ | 8.4 | **done 2026-12-25:** Access settings; the question before a lockout, on User rules and in Logs too (Z1–Z5). Plan `2026-12-24-adguard-access.md` |
| ~~R1~~ | — | **done 2026-12-25:** update check: only a really newer version, never a crash (roadmap 2.4; X5, AA8) |
| ~~B2~~ | 8.2 | **done 2026-12-25:** Advanced settings and the link generator, which opens only while a link would be filtered (AA1–AA6). Plan `2026-12-25-adguard-advanced.md` |
| ~~B3~~ | 8.8 | **done 2026-12-25:** Servers: numbers, create, rename, delete with the app moving the devices first; a chosen server that is gone; the device page corrected (BB1–BB5, BB8). Plan `2026-12-25-adguard-servers.md` |
| ~~B4~~ | 8.9 | **done 2026-12-26:** switch rows for TalkBack (CC3), "protected" only when AdGuard recognizes the phone (CC2), numbers and protocol per device, DoH with a password, "Set up this device" with the Apple profile. Plan `2026-12-26-adguard-device-extras.md` |
| ~~B5~~ | 8.5b | **done 2026-12-26:** User rules: import (the file first, then a question with its numbers), export, the text editor, undo; the lockout question sees patterns; custom rules with international names; the limit for comments (DD1, DD2). Plan `2026-12-26-adguard-rules-import-export.md` |
| ~~B6b~~ | — | **done 2026-12-26:** two fixes to built screens: the question before protection goes on (EE2), no "protected" by a server that filters nothing (EE1) |
| ~~B7~~ | 8.3 | **done 2026-12-26:** server group in Settings: numbers, the switch of each page, Undo, questions. **B is complete.** Plan `2026-12-26-adguard-server-group.md` |
| ~~C0~~ | — | **done 2026-12-27.** **Fix:** switching something on, or ending a pause, wakes the blocked category "Software", which holds AdGuard's own address; no built screen asked (FF2, FF3). Task 1 of C1's plan |
| ~~C1~~ | 8b.1 | **done 2026-12-27:** Parental categories, group chips, the way from the log to a category. One private write; no write for groups (FF1). An API key keeps the link to the website. Plan `2026-12-27-adguard-parental-categories.md` |
| E | — | **A run on the emulator only when the owner asks** (owner, 2026-12-29; until then every slice ended with one). How: `docs/emulator.md`, about half an hour with CI's finished APK. Until then a slice's screens count as "not seen on Android", and its checks are in `docs/phone-test.md` |
| ~~C3~~ | 8b.3 | **done 2026-12-28:** Check a domain: blocked or not, by what, and the way there and back; "protection is off" and "refused by Access" told apart; the rule counter names custom blocklists. Before C2 (GG1, CD1: yes). Plan `2026-12-27-adguard-check-domain.md` |
| ~~C2~~ | 8b.2 | **done 2026-12-28:** custom blocklists (see and switch with every sign-in; add with preview and login, edit, remove, update all), a list's details, Report blocking issue (Q7); three corrections to built pages (HH2, GG3, the exception `@@\|\|adguard-dns.io^`). Plan `2026-12-27-adguard-custom-blocklists.md` |
| ~~C4a~~ | 8b.4a | **done 2026-12-29:** Server actions: export, import, reset, with Undo; a file is laid over the server's settings before it is sent, for a missing switch would turn protection off (JJ1). Plan `2026-12-29-adguard-server-actions.md` |
| ~~C4b~~ | 8b.4b | **done 2026-12-29:** clear logs and statistics (device, server, account, Logs tab), remove all devices of a server, with what becomes of them. Plan `2026-12-29-adguard-clear-and-remove.md` |
| ~~C6.1~~ | 8b.5 | **done 2026-12-30:** Logs, Stats, Home and the pause schedule say what is kept and whose clock counts (KK1, KK4), with the way to the setting and back; the account page has log requests or not, both retentions, time zone, e-mail reports. Plan `2026-12-30-adguard-account-settings.md` |
| ~~F1~~ | — | **done 2026-12-31 (owner's request):** lists come to rest gently and don't jump, *Reduce animations*, the arrow with the accounts, their order (LL1). Plan `2026-12-31-feel-and-account-switcher.md` |
| ~~C6.2~~ | 10b | **done 2026-12-31:** the log as a file, CSV or JSON, instead of the website's e-mail (KK5, MM1). Plan `2026-12-30-adguard-account-settings.md`, Task 4 |
| ~~C6c~~ | 8b.4c | **done 2027-01-01:** linked IPv4 address and DDNS, for routers, consoles and TVs without encrypted DNS, asked first where AdGuard links without a word (NN2, NN3); opened from the device's page and from "Set up this device". Plan `2026-12-31-adguard-linked-ip.md`. The new host `linkip.adguard-dns.com` (MM3) is allowed (LI1: yes, 2026-12-31) |
| ~~W1~~ | — | **done 2027-01-01:** above the month's request limit AdGuard filters nothing; Home, the device's page and *Check a domain* say so instead of "protected" or "blocked". Plan `2027-01-01-adguard-used-up-month.md` |
| ~~W3, W6, W7~~ | — | **done 2027-01-01 (owner):** the Apple profile with its options, as a file and as a link; what to delete on a device after removing it; a VPN named on Home. With it *DNS Hub colors*: blue for NextDNS, green for AdGuard DNS. Plan `2027-01-01-profile-options-and-start.md` |
| ~~D3a~~ | 12b | **done 2027-01-01 (owner):** how the app starts and rests: the shield comes to rest, nothing is read each second or in the background, texts and network clients are prepared beside the first frame (OO2). Same plan |
| W4, W5, W8, W9 | — | *Proposed (owner):* after C6.3, W4 first: "nothing has come from this device" with the test page (W4), protocol and last activity in the list (W5), two rows on the account page (W8), record types explained (W9) |
| **next, session: C6.3** | 8b.5 | API keys: create, rename, delete (AS2: yes, 2026-12-31). Plan `2026-12-30-adguard-account-settings.md`, Tasks 5–6. The part fewest people need |
| C7 | 8c | Members and custom domains, the account IP address ("White-label endpoint", W11), assigning a dedicated IPv4 address (CC4), "Respond to blocked domains" on Security and Parental (AA6), when a Team account can be used (*owner*). Proposed: doesn't hold up the release (DD3; *owner*) |
| L | Phase 5 | **App lock, before the first release** (GG6, owner 2026-12-31; until then proposed for after it). Needs a brainstorm and a plan first. Its library question (D9) no longer waits for that: none is needed (NN5; *owner:* yes?). Before D1, for it adds words and pages the checks have to see |
| T | — | **Only if the owner decides so (DD3): our own words** for what is AdGuard's and NextDNS's (DD3). A slice of its own, with a plan: about 340 AdGuard labels, and NextDNS's catalog, read in 165 places, which brings 42 languages (NN4). Before D1 and D2, which check words |
| D1 | 11 | Wording of the Quick Settings tile and the notification |
| D2 | 12a | Parity check (Q7): every page, link and menu of the website; every promise the app makes against real DNS (EE7); every built page with each state of the account (KK1): logging off, both retentions "None" and "Last hour", protection off, API key. **And the lockout questions left open**, which stood in no step (NN7): an own blocklist switched on on the website, then protection going on or this phone moving there; User rules and Access judging their own switch by the list they show; the account's switch together with both. Each: closed, or left with a reason. **Then**, with the app complete, the phone script is split (NN6, owner 2027-01-01) |
| D3 | 12b | Performance, the rest (targets: §0.15; D3a is done): NextDNS's Logs rows without a key, its Stats loading every period's graph in advance, `DnsRepository` built in nine places; then a cold start, scrolling and the battery measured on a phone |
| D4 | 12c | Ease of use and accessibility: the floating "Add" buttons have no name for TalkBack (User rules, Devices, ADNS's lists; found 2026-12-25), nor have a few NextDNS icon buttons (`2026-12-26-screen-walkthrough.md`). Rows with a switch and with the chosen colour are done (8.9). Android closing the app while its file picker is open: Settings then opens on its first page, and the file chosen waits (C6.2). "Requests" in Usage may say "this month" now (NN1) |
| D5 | 12 | Release readiness (D6 and D15: not asked for now, owner 2027-01-01, N9); from the roadmap's Phase 1, which stood in no table (GG6): release key and `CI_*` secrets (1.3), final name and screenshots (1.5), F-Droid recipe (1.6); D5; the phone run, cut to what only a phone can show (NN6), **release** |
| after the release | 8.9b | C6b, Setup ID, for a device and for the server, only on a tap (CC4; JJ7: yes, 2026-12-31). Only AdGuard's own app uses it |

The rules for every slice, the limits of parity and the performance targets stay in §0.15.

**What the release waits for** (MM5; none of it needs a session, and some of it takes other people's time, so it starts now, beside the slices)

| Who | What | Holds up |
|---|---|---|
| *Not now* (owner, 2027-01-01) | N9: asking AdGuard and NextDNS whether the app may ship their texts (D15, D6). When D1 begins the owner decides: our own words, or not (DD3) | F-Droid, and strictly any release: a GitHub APK ships the same texts. The fallback is step T, a slice of its own (NN4) |
| Owner, with a phone | The short run, and section AF | everything built since 2026-11-28 is unproven on a phone |
| Owner | Merge to `main` (DD4: not yet), the dry run (R2), the release key and `CI_*` secrets (1.3), the final name (1.5) | D5 |

*What follows are the reviews that led to this order (seventh to twenty-seventh): history, opened when a row names a finding.*

**Why.** The owner asked again for a critical look at the plan and the next step. Checked at `f816fd7` (GitHub: 90 commits ahead of `main`, 0 behind, no open
pull request; **CI green on the tip**, run 51272087545): the code 10.3 touches, the website's own code (new build `959f1d2b…`: still the same 128
operations), its log page used signed in, and rule tests with a throwaway device on the test server `probe-logs` (device deleted, settings compared equal).
Spec still v1.17.4. No gate, no build (owner).

**Answer.** The next step is right: **10.3**. Its description wasn't: copied 1:1 from the website, the "Unblock" button could open far more than the site it
names (Q1), and the tasks missed what an unblocking rule switches off (Q2). Plan: `2026-12-23-adguard-log-rules.md`.

| # | Finding | Evidence | Resolution |
|---|---|---|---|
| Q1 | **The website's button deletes whatever own rule matches**, a parent's too. "Unblock domain" on `store.steampowered.com` removed `\|\|steampowered.com^` | [live] | The rule is shown with "Remove rule"; "Unblock domain" touches this site only (R1: yes) |
| Q2 | **An unblocking rule beats every protection tried**: a blocklist, adult sites, a blocked service, safe search, YouTube's restricted mode. So one tap in the log can undo parental control for a site | [live] | One line says what stops applying; dangerous sites ask first (R2: yes) |
| Q3 | **A block rule under an own unblocking rule does nothing**, also when it is more exact | [live] | "Block domain" isn't offered there, "Remove rule" is |
| Q4 | **"Select domain level" offers `co.uk`** for a British site | [bundle] it only drops the last label | Public suffixes left out, with the list OkHttp already ships |
| Q5 | **The website's log page can add duplicates and lose rules**: it writes the list from its memory and re-reads before its write is done | [live] row unchanged after a successful block; [bundle] `updateServerRule` | `editServerList` already avoids it. Remove **all** copies of a rule |
| Q6 | **`filtering_info` ("Check a domain") is cached and misses CNAME hits** | [live] old rule named 12 s after the change | Fine for 8b.3 with a note; not for 10.3's buttons |
| Q7 | **The parity table can't see links.** It lists operations; "Report blocking issue" calls none and was in no plan | inventory §7 | → 8b.2. The parity check 12a walks every link and menu too, not only the operations |
| Q8 | **The order was spread over two sections** and a stack of nine status lines; every session had to merge them | §0.15, §0.16 | One table below, one status line at the top. The next review edits **this table** instead of adding a section with changes to it |
| Q9 | **Still nothing run on Android after 90 commits** (seventh time). Each slice adds screens nobody has seen on a device | handoff §1 | *Owner:* N10 (emulator job, one commit, no third-party action) is the cheapest first proof; recommended **before 9a**, so Stats and Home are built on something that has started once |
| Q10 | AdGuard removes the deprecated v1 lists in **January 2027**, days away | changelog; [src] the app reads `/oapi/v2/` for servers, devices and blocklists, `AdGuardApiDeprecationTest` guards it | Nothing to do; re-read the spec at the first session in January |

**Eighth review, 2026-12-23 (after 10.3, at `0cbcc60`).** GitHub: 96 commits ahead of `main`, 0 behind, no open pull request, CI green on the tip (run
51373661540); spec still v1.17.4. Statistics measured live, both sources, and the website's page used signed in. No gate, no build (owner). The next step stays **9a**; its
description was wrong in three places. As Q8 asks, the table below is edited, no new section.

| # | Finding | Resolution |
|---|---|---|
| U1 | **"Change against the previous period" isn't on the website's Statistics page** but on its Home, and its call (`stats/dashboard`) ignores server and device filters | Moved from 9a to 6. Slice 6 may show it **only beside the account's total**, never beside a server's (design §7.3 had them together) |
| U2 | "A tap opens Logs filtered" copied 1:1 would lose the period: the website's links drop it | 9a takes it along |
| U3 | Two traps in the private call: "Unknown destination" alone filters almost nothing; the official "Last hour" covers up to two | 9a plan, F4 and F6 |
| U4 | **Slice 6 is two things**: reading (Connected card, usage, change) and writing (server and account protection switches). Switching protection off for a whole account is the riskiest button so far | Split into 6.1 and 6.2, each with its own plan and commits; M1 after both |
| U5 | **9b so late (B6) leaves the Stats cards without "See all"** for five slices, and it reuses exactly what 9a builds | *Proposed:* 9b first after M1 (now B0) |
| U6 | The shared parts need freeing first: `TotalQueriesCard` takes a NextDNS type, the Logs filter pages take the Logs state (507 lines) | Two refactor commits at the start of 9a; 6 and 9b need the same parts |
| U7 | **Still nothing run on Android, now 96 commits** (eighth time). Reviews can't fix this, only a run can | The emulator job (N10) is **skipped** (owner, 2026-12-23). The phone run stays the only proof, at the latest at M1 |

**Ninth review, 2026-12-24 (after 9a, at `2ceb7ea`).** GitHub: 103 commits ahead of `main`, 0 behind, no open pull request, CI green on the tip; spec still v1.17.4,
the website still calls the same 128 operations. The three calls of the website's Home measured, its page used signed in, the account-wide switch tried and put
back. No gate, no build (owner). The next step stays **6.1**; its description was wrong in four places. Plan: `2026-12-24-adguard-home.md`.

| # | Finding | Resolution |
|---|---|---|
| V1 | **The official API can't see the account-wide switch:** with it off, every server and device still says `protection_enabled: true` [live] | 6.1 reads the private `account/settings`; with an API key the app never says "protected". 6.2 needs a plan for API keys: server and device switches only, with a line that the account's switch isn't visible |
| V2 | **No private call is needed for numbers per server or device.** Official `stats/devices` added up by server equals `dashboard/dns_servers` in every period but "Last hour" [live]; the private answer also carries device passwords | 6.1 uses the official one. 8.8 and 8.9 reuse its `deviceCounts` instead of `dns_servers/detailed` and `devices_detailed`; API keys get the numbers too |
| V3 | U1 was half right: the change compares **blocked** with blocked, not requests, and is hidden when either is 0 or both are equal [live, bundle] | Home plan G3, G4 |
| V4 | **Dashboard-only users have no Home**, so a page of the website would be missing for them | *Owner:* H1 |
| V5 | ADNS's Home can't scroll; and after set-up the phone uses public AdGuard DNS without a word | Home plan, Task 1 and the status line |
| V6 | **A new session starts with an old checkout, so also with an old CLAUDE.md:** this one was 37 commits behind and was told that 8.4 comes next. "Fetch before anything else" stood fourth, after "read the handoff" and "start the gate" | Now first in CLAUDE.md §1 and in the handoff's prompt, with "read CLAUDE.md again". The prompt also says when the gate runs (at the end) |
| V7 | **About twenty slices lie between here and anything a user can install** (D22), and nothing has run on a phone (ninth time) | *Owner:* (a) phone run of sections A, O, P, Q **before 6.1 changes the first screen**; (b) proposed: a GitHub **pre-release** at M1. It doesn't change D22, and gives real use months earlier. The licence questions (N9) have the longest wait and block the release: ask now |

**Tenth review, 2026-12-24 (after 6.1, at `3c9737a`).** GitHub: 112 commits ahead of `main`, 0 behind, no open pull request, CI green on the tip (run 51496618371); spec still
v1.17.4, the website's build and its 128 operations unchanged. The three switches measured with real DNS requests, the website's Home used signed in with the account off. No gate, no build
(owner). The next step stays **6.2**; its description was wrong or silent in five places. Plan: `2026-12-24-adguard-home-switches.md`.

| # | Finding | Resolution |
|---|---|---|
| W1 | **The website asks nothing before any switch**, not even the account's [live] | Asking is ours: P1 (account: ask; server: undo) |
| W2 | **A 200 proves nothing:** `PUT account/settings` with `{}` or `null` answers 200 and changes nothing [live] | Request object with a non-null field, and always a re-read. It is the app's first **private write**: the same holds for every one in C1–C6 |
| W3 | **After a switch DNS answers follow 4–15 s later**, though a read shows the new value at once [live] | The message says so |
| W4 | **"Phone run" has never happened because the script can't be done:** 196 checks in 18 sections, hours of work, and each new CI build needs an uninstall (the `CI_*` secrets aren't set, the run warns) | `docs/phone-test.md` starts with a **short run**: 12 checks, about 20 minutes, only what a phone alone can prove. The short run is enough for M1, the full script belongs to D5 (P4: yes, owner, 2026-12-24) |
| W5 | The device page says "Protection is enabled" while its server or account is off [src]; with 6.2 the app itself can cause that | Task 4 of the 6.2 plan (P3) |
| W6 | **January 2027 is a week away:** three official operations and `device_ids` go | Checked against today's spec: the app declares 35 official operations, none of them deprecated. Nothing to do |
| W7 | The state of the slices was copied into CLAUDE.md §15 too, which every session loads | It only points here now. A finished slice is recorded in the table below and in the handoff |
| W8 | The live check of this review left the account switched off for about a minute: a step failed before the one that puts it back | Rule for every live check, now in CLAUDE.md §12: put back in a `finally`, and never overwrite the copy to compare with |

**Eleventh review, 2026-12-24 (after 6.2, at `1c4a9ec`).** GitHub: 120 commits ahead of `main`, 0 behind, no open pull request, CI green on the tip (run 51592933668); spec still v1.17.4, 48
official operations. Both statistics pages of the website used signed in, their calls measured in both sources, reads only. No gate, no build (owner). The next step for a session is **9b**; its description was wrong
in four places. Plan: `2026-12-24-adguard-companies-destinations.md`.

| # | Finding | Resolution |
|---|---|---|
| X1 | **"Next: M1" is no task for a session.** Only the owner can do it, and it has stood in the way of nothing: 9b touches one tab and needs no phone | Two lines in the table below, one for the owner and one for sessions; neither waits for the other. The short run uses the newest CI APK, whatever it contains |
| X2 | **9b as described would have been worse than possible:** paging, a sort denied to API keys, and destinations from the private `traffic_geo`, which knows 12,262 of 18,689 requests [live] | One read of all rows, sorted on the phone; destinations from the official call, for everybody (9b plan E1–E3) |
| X3 | **Two cards of the built Stats tab show wrong rows** [live]: *Top companies* leaves out companies without a name (917 of 1,737 requests of a day, among them the third and fourth biggest), *Top destinations* takes over the website's inexact five and can name a wrong country. 9a compared totals and saw nothing | First commit of 9b, a test that fails first (*owner:* Y1) |
| X4 | **9c is empty:** change against the previous period → 6.1, top clients and encrypted share → 9a, blocked-first sort → 9b, account switch → 6.2. The handoff and PROJECT.md still listed it | Removed there |
| X5 | **The pre-release at M1 (V7) isn't free**, which no review said: it needs the real signing key (owner, roadmap 1.3); `release.yml` can only make a **full** release, tagged `v<versionName>`; and the update check takes the newest entry of GitHub's list, pre-releases included, and calls every other tag "new" (roadmap 2.4, open since 2026-11-23) [src] | Recommended now: **no pre-release at M1**. The signed CI APK does the same job once the four `CI_*` secrets are set. Roadmap 2.4 gets a place in the order (R1): before anything is published |
| X6 | **"1:1" has met pages of the website that contradict each other** (X3), and links that show the wrong thing (a company without a name opens the whole log) | Proposed rule: where the website disagrees with itself, the app shows the rows that add up to the total (Y1) |

**Twelfth review, 2026-12-24 (after 9b, at `b43b469`).** GitHub: 128 commits ahead of `main`, 0 behind, no open pull request, CI green on the tip (run 51622354234); spec still v1.17.4, 48 official operations, the website's build unchanged
(`959f1d2b…`). Access measured with real DNS requests on a temporary device, the website's page used signed in with every write aborted. No gate, no build (owner). The next step for a session stays **8.4**; its description was
wrong or silent in five places. Plan: `2026-12-24-adguard-access.md`.

| # | Finding | Resolution |
|---|---|---|
| Z1 | **A wrong Access entry can't be undone from the phone.** DNS Hub finds AdGuard's API through the server it configures. "Warn before `/0`" (L7) didn't say so, nor how to get back | The question names the way back: Private DNS off, remove, on again (*owner:* A1) |
| Z2 | **The built pages have the same trap:** a user rule `\|\|adguard-dns.io^` answers the API host with `0.0.0.0` [live], and the app's own requests stand in Logs, one tap from "Block domain" | Task 5 of the 8.4 plan, a fix of its own (*owner:* A2) |
| Z3 | **The three forms of a disallowed domain differ and nobody says so:** `example.com` is only that name, `*.example.com` only the names below it, `\|\|example.com^` both; `*`, `münchen.de` and `example.com.` are stored, counted and do nothing [live] | Every entry says in words what it covers; what does nothing is refused or corrected |
| Z4 | L7 was half right: allowed clients are exempt from disallowed **clients**, not from disallowed **domains** [live] | Design §7.10 corrected |
| Z5 | **Denied isn't blocked:** the request gets an error, and no log or statistic knows it. A forgotten entry looks like a broken site | "Check a domain" (C3) looks at the Access lists too |
| Z6 | **B3 and C4 can't be tested live as things are:** the throwaway account has 2 of 2 servers, one holds the owner's "Android 1" | *Owner:* may a session move "Android 1" to `Default` and delete `probe-logs` before B3? |
| Z7 | A new session's checkout was old again (16 commits), with 6.2 named as the next step. Fetching first caught it | The rule works; nothing to change |
| Z8 | **Is the order still right?** B1–B7 don't depend on each other except B7 (sums the pages up). 8.4 comes cheapest: data layer built since 8.1b, no private call. What a phone run finds still weighs more than any of them | Order unchanged |

**Thirteenth review, 2026-12-25 (after 8.4, at `75b78a5`).** GitHub: 139 commits ahead of `main`, 0 behind, no open pull request, CI green on the tip (run 51696727330); spec still v1.17.4, 48 official operations, the website's build unchanged (`959f1d2b…`).
The seven Advanced settings measured with real DNS requests on a server made for it, the website's page used signed in with every write aborted. No gate, no build (owner). The next step for a session stays **8.2**; its description was wrong or silent in six places. Plan: `2026-12-25-adguard-advanced.md`.

| # | Finding | Resolution |
|---|---|---|
| AA1 | **The answer "Default: AdGuard's block page" doesn't exist for a server** (400 "NONE value is not allowed") [live, bundle], and the setting doesn't cover dangerous and adult sites: they always get AdGuard's own page [live] | Four answers; the dialog says what they cover. Design §7.5 corrected |
| AA2 | **A link for automatic connection fails silently:** with the switch off, AdGuard's default, the device gets unfiltered answers without an error; over the plan's device limit it gets none at all [live] | The app shows a link only while the switch is known to be on. B4's "Set up another device" keeps that rule |
| AA3 | **The link generator was planned twice** (8.2 in design §7.5, 8.9 in §0.15 B4) | 8.2, next to its switch (*owner:* AD2) |
| AA4 | Private Relay, Firefox and Chrome switches **go on working while the server's protection is off** [live] | The page says so |
| AA5 | H9 answered: leaving Custom IP deletes its addresses. "Log IP addresses" off doesn't erase logged ones, and the official log has no field for them [live] | Said on the page; "Clear log" (C4) is the way to erase |
| AA6 | "Respond to blocked domains" on Security and Parental needs a paid plan (400 `INSUFFICIENT_LICENSE_TYPE`), so 8.2 can't test it | Moved to C7 |
| AA7 | **Z6 is settled** (owner: yes): "Android 1" is on `Default` with the same address, `probe-logs` is deleted, one of two servers is free. What B3 needs is measured (`docs/API.md` §3.5 "Servers, measured"), a trap too: the name `" "` is accepted and stored as an empty one | B3 has its facts; its plan still reads the website's dialogs |
| AA8 | **"Any time" means never:** R1 (a crash, and a wrong "new version") has waited since 2026-11-23, passed by every review | First commit of the 8.2 session (*owner:* AD3) |
| AA9 | Is the order still right? B3 and B4 aren't blocked any more and matter more to most people than Advanced. But 8.2 is measured, small, and needs no private call; swapping now would only make the facts old | Order unchanged. The phone run (139 commits, none run) still weighs more than any slice |

**Fourteenth review, 2026-12-25 (after 8.2, at `0df4004`).** GitHub: 150 commits ahead of `main`, 0 behind, no open pull request, CI green on the tip (run 51705421994); spec still v1.17.4, 48 official operations, changelog unchanged.
Six servers made, renamed and deleted with devices of both kinds and real DNS requests, the website's Servers page and its three dialogs used signed in with every write aborted. No gate, no build (owner). The next step for a session stays **8.8**; what the plan and our notes said about deleting was wrong.
Plan: `2026-12-25-adguard-servers.md`.

| # | Finding | Resolution |
|---|---|---|
| BB1 | **Deleting a server doesn't move every device.** Those that added themselves with a link are deleted, and their link then answers unfiltered without an error [live]. The spec, the website's dialog and our own "measured" note all say "moved": the thirteenth review had tried it with a device of the other kind only | The question names those devices (8.8 plan F1). Notes corrected |
| BB2 | **The built device page promises things AdGuard refuses or doesn't do:** type and server of a link device can't be changed (400), and "Private DNS on this phone will stop working" after removing its device is wrong over DoH: the address goes on answering, unfiltered [live] | Task 1 of the 8.8 plan, a fix of its own (*owner:* SV4) |
| BB3 | **The website lets you choose where the devices go**, with a parameter only the private call has; no document of ours had it | 8.8 plan (*owner:* SV2) |
| BB4 | **A chosen server that was deleted elsewhere looks like "no requests":** log and statistics answer 200 and empty [live]; only the settings pages say so | The app configures the default server and says it (*owner:* SV3) |
| BB5 | Moving this phone to another server can lock it out as an Access entry can; 8.4 asked only on the pages where entries are written | `serverMoveRisk`, for deleting a server and for "Server" on the device page |
| BB6 | **Three times now silence was the failure** (AA2, BB1, BB2): AdGuard answers an address it doesn't know like a public server without filters. Whatever removes or replaces an address can leave a device online and unfiltered | A rule in CLAUDE.md §9. It applies to B4 (new DoH password, "Deny other protocols"), C4 (remove all devices, import, reset) and account sign-out texts; each measures it first |
| BB7 | Is the order still right? B3 to B7 don't depend on each other except B7. 8.8 is measured and corrects something untrue on a built page; 15 steps remain before the release | Order unchanged. The phone run weighs more than before: what a removed address does over DNS-over-TLS, the way Android asks, can be seen **only** there. One check added to the short run |
| BB8 | *Found while building 8.8:* **devices AdGuard moves itself when their server is deleted stay unfiltered**, while every API answer calls them protected [live, 4 of 4; still so after 200 s] | The app moves them first, checks, then deletes. SV2 needed no private call any more. For C4: ask real DNS, not the API. *Idea for later:* the app could offer to assign such a device again (it cured it within 9 s) |

**Fifteenth review, 2026-12-26 (after the screen walkthrough, at `65e4b14`).** GitHub: 167 commits ahead of `main`, 0 behind, no open pull request, CI green on the tip (run 51876784073); spec still v1.17.4, 48 official operations. The walkthrough's five fixes checked again; the password for DoH, "Deny other protocols", the Apple
profiles and Setup ID measured with real DNS requests on devices made for it. No gate, no build (owner). The next step for a session stays **8.9**; its description was wrong in four places. Plan: `2026-12-26-adguard-device-extras.md`.

| # | Finding | Resolution |
|---|---|---|
| CC1 | **"Deny other protocols" denies nothing** (N13 and the website are wrong): the device's normal addresses go on answering, unfiltered, without an error, in no log [live, DoH] | The question says so; not offered for this phone's device (*owner:* DE2) |
| CC2 | **A built screen makes a false promise:** with that switch on (set on the website), Home and the device page call this phone protected; the app receives the setting and ignores it [src, live] | Its own fix, before anything new (*owner:* DE1). For every slice: a field about protection that AdGuard sends and the app doesn't use is a finding |
| CC3 | **One of the walkthrough's five fixes is half done:** rows with a switch are still "radio button" for TalkBack, 24 places. The other four are right (`2026-12-26-screen-walkthrough.md`, "Checked again") | Task 1 of the 8.9 plan; it also settles most of 12c's list, because it is the same place in the code |
| CC4 | **8.9 was six things.** Assigning an IPv4 address can't be tested (limit 0; the read-only row is built); Setup ID is a private call that creates a secret and serves only AdGuard's own app | Assign → C7 (DE3), Setup ID → after C1 (DE4). What stays needs no private call |
| CC5 | Fourth time that silence was the failure (AA2, BB1, BB2, CC1): it is AdGuard's normal way | A plan starts from "AdGuard answers unfiltered, without an error" and looks for the exceptions |
| CC6 | This review's first run said "a new password never works while the switch is on": the check had not decoded a `%` in the password | Repeated and corrected before it was written down. A surprising result is measured twice, the check's own code suspected first |
| CC7 | **Still nothing run on Android, 167 commits** (tenth time). What a phone does with such an address can be seen **only** there | *Owner:* the short run, and phone test V, 5. It weighs more than 8.9 |
| CC8 | Is the order still right? 8.5b and 8.3 don't depend on 8.9, but CC2 is wrong today and lives on the same pages | Order unchanged; Tasks 1 and 2 of the 8.9 plan are fixes and can go first, alone, whatever is decided about the rest |

**Sixteenth review, 2026-12-26 (after 8.9, at `5311e50`).** GitHub: 176 commits ahead of `main`, 0 behind, no open pull request, CI green on the tip; spec still v1.17.4, 48 official operations, the website's build unchanged (`959f1d2b…`). Rules of every odd kind measured with real DNS requests on a server and a device made for it, the
website's import and editor used signed in with every write aborted. No gate, no build (owner). The next step for a session stays **8.5b**; plan: `2026-12-26-adguard-rules-import-export.md`.

| # | Finding | Resolution |
|---|---|---|
| DD1 | **Copied 1:1, the website's import would damage lists:** a Windows file adds every rule twice, over the limit the end of the list is cut off, and comments, which are free, are counted there; its editor overwrites what was changed elsewhere [live, bundle]. And there is a **second limit** in no document: 199 comments and switched-off rules per server [live] | 8.5b plan F1–F9, RI1–RI4 |
| DD2 | **Three flaws in built code**, found on the way: a rule `/adguard-dns\.io$/` cuts the app off without the question of 8.4 [live, src]; a custom rule with an international name is stored and does nothing [src, live 2026-12-23]; a refused switching-off says "delete rules" when the comments are too many [src, live] | Task 1 of the 8.5b plan, three commits, first |
| DD3 | **The order has a dead end:** "no release before every row is done" (D22), but C7 waits for a Team account nobody has, and D5 for answers about the texts of AdGuard and NextDNS (N9, open since 2026-12-23) that may never come | *Proposed, owner:* C7 doesn't hold up the release (its pages say "on the website"). If there is no answer when D1 begins, our own wording replaces theirs |
| DD4 | **M1 ties two things together that aren't:** the phone run, which only the owner can do, and the merge. So nothing has reached `main` since 2026-11-30. `main` is a direct ancestor of the branch, a merge publishes nothing (`release.yml` runs on tags only) and CI is green | *Proposed, owner:* merge now; the phone run stays what it is, before the release at the latest |
| DD5 | 14 steps are left. C4 is six dangerous things in one | Split when planned: server export, import, reset; then what clears and removes |
| DD6 | **A session had to read nine reviews to reach the order**, and CLAUDE.md (57 KB, loaded every time) repeats many facts of `docs/API.md` §3 | The order stands first now, the reviews below it are history. *Proposed, owner:* a commit of its own that moves the measured facts from CLAUDE.md §9 to `docs/API.md` and keeps the rules |
| DD7 | **`GET dns_servers` (v1 and v2) shows `rules: []` for a server that has rules** [live]. The app reads rules only from `…/settings` [src] | A rule in CLAUDE.md §9; matters for B7 and C4 |
| DD8 | **Still nothing run on Android, 176 commits** (eleventh time). 8.5b adds Android's file picker and a page-high text field above the keyboard, which only a phone shows | *Owner:* the short run. Findings go first |
| DD9 | Is the order still right? B7 sums up the pages, so it stays last of B; C needs none of it. The first session in January reads spec and changelog again (AdGuard removes the old v1 lists, Q10) | Order unchanged |

**Seventeenth review, 2026-12-26 (after 8.5b, at `fbc8a24`).** GitHub: 188 commits ahead of `main`, 0 behind, no open pull request, CI green on the tip; spec still v1.17.4, 48 official operations. The website's server settings page used signed in with every write aborted; page switches and protection measured with real DNS requests on a
server and two devices made for it. No gate, no build (owner). The next step for a session stays **8.3**, but two fixes go first (B6b), and its description was wrong in three places. Plan: `2026-12-26-adguard-server-group.md`.

| # | Finding | Resolution |
|---|---|---|
| EE1 | **A built screen makes a false promise, the second time** (CC2): with Blocklists, Security, Parental control and User rules off a server filters nothing, but all three protection switches say "on", so Home says "protected" [live, src]. The list Home reads has the fields; the app drops them. 8.3 would put these switches side by side | Its own fix, first (SG1: yes) |
| EE2 | **Switching protection *on* can cut the app off:** a user rule against AdGuard's address sleeps while protection is off and works again 5–7 s after it goes on [live]. Home (with its Undo) and the device page don't ask [src] | Its own fix, first (SG1: yes) |
| EE3 | **Access refuses with protection off too** [live]; no document had it | `docs/API.md` §3.5. Nothing to ask there |
| EE4 | **8.3's description was wrong three times:** one read isn't enough (the settings have no number of devices), `v2/filter_lists` isn't needed, and a row with two touch targets isn't new (User rules has one) | Design §7.0 and handoff corrected |
| EE5 | Copied 1:1, "User rules · Enabled: 3 of 5" counts notes: two rules on, one off, two notes [live] | "2 of 3" |
| EE6 | A page can read the settings while another page's write is under way, and keep the old value [src] | Task 3 of the 8.3 plan; every page gains |
| EE7 | **What else puts sleeping rules in force again?** Custom blocklists (C2: a list of one's own can hold `adguard-dns.io`), the server's import (C4). And three times now (BB2, CC2, EE1) a sentence of the app was untrue, found by chance | Notes in C2 and C4; 12a gets a part of its own: **every sentence that promises something** ("protected", "saved", "removed") against real DNS |
| EE8 | **Still nothing run on Android, 188 commits** (twelfth time), and three answers are open: DD3, DD4, DD6. Seventeen reviews found flaws by reading and measuring; none can show whether the app starts on a phone | *Owner:* the short run (20 minutes) weighs more than 8.3; DD4 needs only a yes |
| EE9 | Is the order still right? 8.3 closes B; nothing in C depends on it, and nothing in C is untrue today | Order unchanged. The first session in January reads spec and changelog again (Q10) |

**Eighteenth review, 2026-12-27 (after 8.3, at `7572240`).** GitHub: 197 commits ahead of `main`, 0 behind, no open pull request, CI green on the tip (run 52032419097); spec still v1.17.4, 48 official operations, the website's build unchanged (`959f1d2b…`, 128 operations). Categories and services measured with real DNS requests on
a server and a device made for it, the website's three Parental pages used signed in with every write aborted. No gate, no build (owner). The next step for a session stays **8b.1**, but a fix goes first (C0), and its description was wrong in four places. Plan: `2026-12-27-adguard-parental-categories.md`.

| # | Finding | Resolution |
|---|---|---|
| FF1 | **C1's description was wrong four times.** The official write for categories (design §7.9, D16) replaces the list, and with one unknown id it answers 200 and switches **all** off [live]; groups are never written, for no button of the website calls that operation, nor "all categories" [bundle]; so it is one private write, not several; and an API key gets nothing here, for it could write what it can't read | The private write for one entry, which refuses an unknown id. Design, inventory and `docs/API.md` corrected |
| FF2 | **The category "Software" blocks `api.adguard-dns.io`** and the address Android checks for an internet connection [live]. The website doesn't say so. Built as described, C1 would have put a switch in the app that it can't take back | The row says it, the switch asks (*owner:* PC3) |
| FF3 | **Built screens have the trap already** for whoever set it on the website: Parental control on wakes it in 2 s, protection in 7 s [live], and no question comes [src] | C0, first (*owner:* PC1) |
| FF4 | The same trap for the **fifth** time (Access, user rules, patterns, protection, now a category), each found while planning something else. The checks lie in one type (`AdGuardServerGate`), but each new reason had to be remembered | C0 puts the category into that type, so all callers gain it. For C2 and C4: the first question of the plan is "can this make the server refuse `api.adguard-dns.io`?". An own exception rule beats a category [live]; whether the app offers to write it is decided at C2, where the app can't look into a list |
| FF5 | The services catalog grew from 141 to 147 in eight days | The app reads it live; no test or text counts on a number |
| FF6 | C1b (Setup ID) stood second in C, but serves only AdGuard's own app, creates a secret by looking at it, and nobody waits for it; custom blocklists and *Check a domain* are what people look for | Behind C6 |
| FF7 | **The status line at the top of this plan still said that 8.5b comes next**, one slice after the table had moved on | Rewritten without a list of its own; the table is the only place |
| FF8 | **Three answers have been open for two reviews** (DD3, DD4, DD6), and nothing has run on Android after 197 commits (thirteenth time). DD4, the merge, costs nothing and ends the risk that everything lies on one branch | *Owner:* DD4 first. The short run still weighs more than C1 |
| FF9 | Is the order still right? C0 is wrong today, so first. After it C1 is small and measured | Order otherwise unchanged. The first session in January reads spec and changelog again (Q10) |

**Nineteenth review, 2026-12-27, evening (after 8b.1, at `22358a9`).** GitHub: 205 commits ahead of `main`, 0 behind, no open pull request, CI green on the tip (run 52039823346); spec still v1.17.4, 48 official operations, the website's build unchanged (`959f1d2b…`). Custom lists and the website's domain check measured with real DNS requests on a server and a
device made for it, both website pages used signed in with every write aborted, the rules of all 66 built-in lists read. No gate, no build (owner). The next step for a session changes: **8b.3 before 8b.2**. Plans: `2026-12-27-adguard-check-domain.md`, `2026-12-27-adguard-custom-blocklists.md`.

| # | Finding | Resolution |
|---|---|---|
| GG1 | **C2 is worth less than its place, C3 more.** The rules of custom lists share the user rules' limit: 100 on a free plan, 1,000 on Personal [live]. Of AdGuard's own 66 lists 5 and 28 would fit. *Check a domain* works on every plan, writes nothing, can lock nobody out, and is what explains later what a custom list blocked | C3 first (*owner:* CD1). Both stay before the release (D22) |
| GG2 | **"The app can't look into a list" (FF4) is nearly right:** the website's preview call shows the first 512 characters [live]. And a list that blocks AdGuard's address does cut the app off, after 25 s; an own exception beats it, `$important` included [live] | One question with an exception that settles it for good (*owner:* CB1), and one when the exception goes away (*owner:* CB2) |
| GG3 | **A false "protected", the third time** (CC2, EE1): a custom list over the limit can be switched on, is stored as on, and blocks nothing [live]. The app counts it as filtering [src]. Rare: only when nothing else filters | Task 1 of the C2 plan |
| GG4 | **The release workflow has never run**, not even as a dry run [GitHub: 0 runs], though it is task 1.2 of the roadmap since 2026-11-23, is on `main` and needs no secret. Everything known about signing and F-Droid comes from this sandbox. What it finds is found now or on the release day | New row R2, *owner:* one tap |
| GG5 | **The phone run asks too much to begin with**: even the short one needs Shizuku or ADB in its second step. It has been asked for fourteen times, 205 commits have none | A **first five minutes** in front of it: install, open, sign in without the permission, look at four tabs. It answers the biggest question, whether the app starts. The emulator job (N10) was skipped at 96 commits; it would answer the same without anybody's phone (*owner:* still no?) |
| GG6 | **"The complete order" wasn't complete:** the release key, the name and screenshots, the F-Droid recipe, D5 and the app lock stood only in the roadmap | In the table now. App lock after the first release: it needs a decision about a library (D9), and nothing that is built depends on it |
| GG7 | A built sentence is wrong: "Counts the rules of all your servers" leaves out the custom blocklists [live, src] | Task 1 of the C3 plan. And Settings counts custom lists where the Blocklists page leaves them out [src]: C2, Task 1 |
| GG8 | Checked, and nothing to do: none of the 66 built-in lists holds AdGuard's address, so the built page needs no question. "No Google" blocks Android's connectivity check (`gstatic.com`, `android.com`), as its name says; what Android does then is phone check Z, 11 | — |
| GG9 | **The reviews repeat themselves.** This plan has 190 KB. What found things was the measuring for the next slice; the rest mostly repeated the state and the open questions | From now on the measuring belongs to the slice's plan, written **right after** the slice before it, and a review of the whole order comes only at M1, before D1, or when something contradicts the table |

**Twentieth review, 2026-12-28 (after 8b.3, at `99bdcb5`; the owner asked).** GitHub: 211 commits ahead of `main`, 0 behind, CI green on the tip (run 52193140682); spec still v1.17.4, 48 official operations. Short, as GG9 asks: only what contradicted the table. No gate, no build (owner). The next step for a session stays **C2**, with a revised plan.

| # | Finding | Resolution |
|---|---|---|
| HH1 | **"No KVM here, so no emulator" was never tried, and wrong.** Review after review called "nothing run on Android" the biggest risk and waited for a phone or a CI job. An emulator in software mode starts here in 5 to 6 minutes, with CI's finished APK [run]. Result on Android 11 with `22358a9`: starts, signs in with the real API, four tabs with real data, sideways, dark, 200 % font, still signed in after closing, **Private DNS on, off and on with the right hostname**, logs out; no crash. The tip `99bdcb5` starts too | `docs/emulator.md`; row E: part of every slice from now on. GG5's question about a CI job is settled: not needed |
| HH2 | **A false sentence, found within twenty minutes of the first run:** the device page says "This phone uses this device" while Private DNS is off and nothing is filtered. Every JVM test passes, for there Android's setting is a fake | Task 0 of the C2 plan |
| HH3 | **The C2 plan had five weak places**: a contradiction about lists in an unknown state, a question that would have made two pages wait for a read they don't need, three of four ways a list goes on left out, a wrong size, and an error text that would have blamed the password for a typo [src, live] | Plan, "What the revision changed" |
| HH4 | Is the order still right? Custom blocklists are worth little on a free plan (GG1), but Tasks 0 to 3 correct built pages, so C2 stays next. If time is short, stop after Task 3 and take C4 | Order unchanged |

**Twenty-first review, 2026-12-29 (after 8b.2, at `99d7ca1`; the owner asked).** GitHub: 221 commits ahead of `main`, 0 behind, no open pull request, CI green on the tip; spec still v1.17.4, 48 official operations, the website's build unchanged (`959f1d2b…`, 128 operations). The server actions measured on a server and two
devices made for it, with real DNS requests; the website's dialogs read signed in, every write aborted. No gate, no build, no emulator (owner). The next step stays **C4**, its first half; its description was wrong or silent in five places. Plan: `2026-12-29-adguard-server-actions.md`.

**How far parity is** (inventory §7, counted by operation): of the website's 128 operations 16 are left out on purpose (payment, adverts, the website's own theme). Of the other 112 the app covers **65**. Open: C4a and C4b 9, C6 10, C6b 4, C6c 4, C7 20. Without C7, which needs a paid plan: **65 of 92**. "Covers" means
that the app does the same job, often through another call; every page of the website has its counterpart but the account's settings, Setup ID and the Team pages.

| # | Finding | Resolution |
|---|---|---|
| *After 8b.4b (2026-12-29)* | 74 of 112, 74 of 92 without C7 | C6 10, C6b 4, C6c 4 open |
| JJ1 | **EE7 looked at the wrong danger.** It warned that an import can cut the app off (it can). Worse and more likely: **a switch the file doesn't mention goes off.** `{}` is answered with 200 and leaves the server without protection [live]. The website imports as soon as the file is chosen | The app lays the file over the server's current settings and sends a whole one (*owner:* SA2) |
| JJ2 | **The export link needs no sign-in and shows the settings live**, not as they were [live]. No document had it | A secret (CLAUDE.md §11): opened at once, never shown or kept |
| JJ3 | "Destructive, so late" was half true: **import and reset can be undone completely**, for an export brings everything back, field by field [live] | *Undo* for both (*owner:* SA3) |
| JJ4 | **"Clear statistics" doesn't clear the current hour**, though AdGuard says it is done [live] | C4b says so under the button; otherwise it looks broken to everyone who tries it right after using the server |
| JJ5 | The website says of *Remove all devices*: "All devices will be removed from your **account**"; the call names one server. Not tried: were the sentence true, the owner's own device would go, and its address can't be had back | *Owner:* yes (2026-12-29). Tried: **only that server's devices go**; the website's sentence is wrong |
| JJ6 | Is the order right? C6 is worth more to people than C4: how long AdGuard keeps your requests, or whether at all, is what a privacy app is asked for. But C4a is measured and planned, and its *export* is the safety net for everything that follows | C4a, C4b, C6. If time gets short: C6 before C4b |
| JJ7 | **Two items can't be proven here and hold up the release (D22):** linked IP and DDNS need a home connection, Setup ID only serves AdGuard's own app. None of them is needed on an Android phone that uses Private DNS | *Owner:* both after the first release? D22 says every page before it, so only a yes changes that |
| JJ8 | **Five answers have been open for up to six reviews** (DD3, DD4, DD6, GG6, N9), and `main` is 221 commits old. Nothing technical waits for DD4 | *Owner:* DD4 first, it costs one word |

**Twenty-second review, 2026-12-30 (after 8b.4b, at `4e61d09`; the owner asked).** GitHub: CI green on the tip, no code change since; spec still v1.17.4, 48 official operations. The website has a new build (`aa636a6d…`) with the same 128 operations. The account's settings, the export of the log, API keys and the time zone measured with a server and a device made for it
and real DNS answers; the account pages used signed in, every write aborted. No gate, no build, no emulator (owner). The next step stays **C6**, in three parts. Plan: `2026-12-30-adguard-account-settings.md`.

| # | Finding | Resolution |
|---|---|---|
| KK1 | **Built pages were only ever measured with a default account.** With log retention "None" the Logs tab promises requests "a few seconds after a device uses this server"; with statistics "None" the Stats tab shows one hour under "Last 90 days"; with logging off it doesn't say that the counting has stopped too [live, src] | Task 1 of C6.1, a fix before anything new. And D2 (12a) walks every built page with each **state of the account**, not only every page: logging off, both retentions "None" and "Last hour", protection off, API key |
| KK2 | **A shorter retention deletes at once, for good**; set back two seconds later nothing returned [live] | Asked, after a fresh read; no *Undo* is offered, for there is none |
| KK3 | **"Log DNS requests" off stops the statistics as well, log retention "None" doesn't** [live]. Neither is explained on the website, and the second is what someone wants who wants numbers without a log | The app says both |
| KK4 | **The pause schedule of Parental control runs on the account's time zone** [DNS]. The page built on 2026-12-19 names no clock, and nobody had asked which | Said there (Task 1) and where the time zone is chosen |
| KK5 | **The log can be downloaded directly**, by a call no button of the website uses; the website sends an e-mail, once an hour [live] | A file instead of the e-mail (*owner:* AS1) |
| KK6 | The count was off by two: the e-mail reports are written through `account/member_settings`, filed under "Team plans", but every plan has them | 12 operations open in C6, 18 in C7: **74 of 94** without a paid plan (of 112 in all); 79 after C6.1. After C6 86; the last eight are C6b and C6c |
| KK7 | "C6" was one line for three things that don't need each other | C6.1 settings, C6.2 export, C6.3 API keys; each part can be the last one built |
| KK8 | Checked, and right: members need a Team or Enterprise plan (the website says so on the page), so C7 can't be tried here | — |
| KK9 | Is the rest of the order right? **After C6 a session can't add parity it could also prove:** what remains needs a home connection, AdGuard's own app or a paid plan. What makes the release good is then D, not C | With JJ7 "yes" the step after C6 is D1. Without an answer D22 holds and C6b comes first |

**Twenty-third review, 2026-12-31 (after C6.1, at `e9398b7`; the owner asked, with five requests of their own).** CI green on the tip; AdGuard's spec still v1.17.4, its changelog unchanged since 2026-10-30. No live check with an account was needed: nothing here calls an API. The next step stays **C6.2**, after the five requests.

| # | Finding | Resolution |
|---|---|---|
| LL1 | **The first findings from somebody using the app**, and 1,968 tests had not seen them. One was a real fault in every tab: the room for the tab bar vanished in one frame when the bar had slid away, and a fast swipe showed it [reproduced on the JVM] | Slice F1, before C6.2, as findings always go first. For lists there is now a way to test it: the last row's place, frame by frame (CLAUDE.md §12) |
| LL2 | **The shield on Home never stops drawing** while DNS is on: a new frame for as long as Home is open, on every phone [src `DnsSwitch.kt`]. It is the app's only endless movement | *Reduce animations* stops it. For everybody else: measure in 12b, and it comes to rest after some turns for everybody (*owner:* yes, 2026-12-31) |
| LL3 | **January 2027 begins tomorrow**, when AdGuard removes its old lists. The app uses the new ones only, and a test guards it (Q10) | Read the spec again in the first session of January, before anything else |
| LL4 | **Is C6.2 still the right next step?** Yes: 3 operations, measured and planned, and it waited for one word (AS1). C6.3 is the part fewest people need | *Owner*, 2026-12-31: AS1 yes, AS2 yes; linked IP and DDNS come into the app (C6c after C6.3), Setup ID is open |
| LL5 | **What limits the release is no longer code.** After C6 no page is left that can be built and proven here (KK9). Open are answers (DD3, DD4, DD6, GG6, N9, Setup ID), the phone run and the merge of a branch with some 240 commits | *Owner:* DD4 first. Findings like LL1 show that a phone run finds more now than another slice adds |
| LL6 | F1 changes something every page has: how it scrolls and how it appears. If it went wrong it would go wrong everywhere | Section AF first on the phone; *Reduce animations* is also the way out |

**Twenty-fourth review, 2026-12-31 (after F1, at `e266b5c`; the owner asked).** GitHub: CI green on the tip, 241 commits ahead of `main`, 0 behind, no open pull request, `release.yml` still with 0 runs. AdGuard's spec still v1.17.4, its changelog unchanged since 2026-10-30; the website has a new build (`8793a4e9…`) with the same 128 operations. Export, linked IP and DDNS measured on devices made for it; they, their
requests and the token are gone again. No gate, no build, no emulator (owner). The next step stays **C6.2**; its plan left one thing open that could cost a user a file, and the reason why the linked IP address came last was wrong.

| # | Finding | Resolution |
|---|---|---|
| MM1 | **C6.2 could have cost a user an older saved log.** The plan said that the chosen file is emptied "on a failure", but not when it is opened; opening it empties it already [src `AndroidAdGuardDocuments`]. A 429 or no connection would have been enough | The file is opened only when the first bytes are there. A test and a mutation check of it (C6 plan, G1) |
| MM2 | The open question of C6.2, how long a big log takes, is answered: 1.0–1.2 s to the first byte at 52,000 requests, then it streams [live]. Several 100,000 weren't tried | No change to the 15 s the app waits |
| MM3 | **Linking an address goes to a host nobody had written down**, `linkip.adguard-dns.com` [live, bundle]. The rule is: no new host without the owner's yes | *Owner:* LI1, asked now so that C6c doesn't stand still later |
| MM4 | **"AdGuard links only addresses of home connections, so it can't be tried from here" (JJ7, KK9) was wrong.** It came from a help page and carried no evidence label; tried, linking, unlinking and DDNS all work from a session [live]. It had put C6c last. Only the DNS answers of a linked device need a home | C6c before C6.3: more people have a TV than an API key, and the owner asked for it. Rule in CLAUDE.md §12: "can't be tried here" is a claim too, and needs the attempt |
| MM5 | **The critical path isn't in the table's order.** Of what is left, C6.2, C6c, C6.3 and D1–D4 are sessions' work; the answers of AdGuard and NextDNS, the phone run and the key have waiting times nobody here can shorten, and stood under D5 as if they came last | A table of its own above. N9 first, it waits for strangers |
| MM6 | Four steps shared one row (D1–D4), with findings of three weeks in brackets | One row each |
| MM7 | **The handoff had become a second archive:** 31 KB, table cells of up to 4 KB, facts copied from `docs/API.md`, the green CI runs of a week, and the answered questions, struck through but still there. Each session reads it first | Cut down to state, open questions, next tasks and prompt. What was removed stands in `docs/API.md`, CHANGES and the plans; git keeps the rest |
| MM8 | CLAUDE.md is 66 KB and loaded in every session; a quarter of it is the block "AdGuard code" in §9, mostly measured facts that stand in `docs/API.md` too | **Done 2026-12-31** (DD6: yes): the block's full text stands in `docs/API.md` §3.10, a short form in CLAUDE.md, now 56 KB |
| MM9 | Parity after each step, of the 94 operations a free plan can use | now 79; C6.2: 82, C6c: 86, C6.3: 90; the last four are Setup ID |

**Twenty-fifth review, 2027-01-01 (after C6.2, at `f1ea06a`; the owner asked).** GitHub: CI green on the tip, 245 commits ahead of `main`, 0 behind, no open pull request, `release.yml` still with 0 runs. The first session of January: AdGuard's spec is still v1.17.4 with 48 operations; its three old lists are still there, marked as deprecated, and the app uses none of them.
The website's build is unchanged (`8793a4e9…`, 128 operations). C6c measured further on a device made for it and removed; the token is refused (401). No gate, no build, no emulator (owner). **The next step stays C6c**; its plan had gaps, and the order lacked one step and the release a phone test that can be done.

| # | Finding | Resolution |
|---|---|---|
| NN1 | **The limit of 300,000 requests counts by calendar month:** 76,798 on 31 December, 156 on 1 January at 05:15 UTC [live]. Not in the account's time zone (349 requests since midnight there); by the hourly numbers about midnight UTC | `docs/API.md` §3.3 and §5. The app may say "this month" (D4) |
| NN2 | **C6c would have said "linked" about a device that filters nothing:** AdGuard links a device with "Deny other protocols" on without a word [live], though it recognizes that one by its DoH password only. One more false "protected" (after CC2, EE1, GG3), this time found before it was built | Plan F11 |
| NN3 | **The address linked can differ from the address shown a second before** [live] | Plan F12: only the device read again counts. Also new in the plan: the whole home counts as one device, and a café's Wi-Fi isn't the home (F14) |
| NN4 | **"Without an answer: our own words" (DD3) was treated as an answer, but it is work**, and it stood in no row: some 340 AdGuard labels taken from the website, and NextDNS's catalog in 165 places and 42 languages [counted in the code] | Row T, only if needed. It makes N9 worth more than any slice: one e-mail each can save it |
| NN5 | **The app lock waited for a library question that the reference pages answer.** Android 11 and newer: `setAllowedAuthenticators`; Android 10: `setDeviceCredentialAllowed`; Android 8.1 and 9: `KeyguardManager.createConfirmDeviceCredentialIntent`, deprecated since Android 10, but not missing on those two [Android reference] | *Owner:* D9, recommended: the phone's own lock, no new library. Roadmap Phase 5 lists the nine entrances the lock has to look at |
| NN6 | **The release waits for a "full phone run" of 411 checks** (`docs/phone-test.md`, A to AG). The short one of 13 has been asked for since 2026-12-24 and never reported; the full one won't happen either (W4 said so) | *Owner:* split it at D2: a session does on the emulator what an emulator can show (HH1: four of the first five minutes' checks passed there), and the phone script keeps the rest. Needs your yes, for the emulator runs only when you ask |
| NN7 | The lockout questions "known, left as it is" stood in the handoff and in the slices' plans, but in no step | D2 |
| NN8 | **Two rows marked *owner* need one word, not a hand:** the merge is a plain fast-forward (0 behind), and the dry run publishes nothing | Handoff §3: say "merge" or "dry run" and a session tries it |
| *Owner, 2027-01-01* | N9: **no**, not asked now. DD4: **no**, not merged yet. NN6: only once the app is complete from top to bottom | Table and handoff changed |
| NN9 | F-Droid's tools know our versions: its Gradle wrapper pairs AGP 9.2 with Gradle 9.4.1, and its list of checksums has that file [gitlab.com/fdroid, read 2027-01-01]. Platform 36.1 isn't installed beforehand, but the build may fetch it | RELEASE.md §5 and §6: a smaller risk; `fdroid build` still decides |


**Twenty-sixth review, 2027-01-01 (after W1, at `0ebe54d`; the owner asked for W3, W6, W7, the app's start and two colours).** CI green on the tip, run read before anything else. AdGuard's spec v1.17.4, 48 operations, its three old lists still there; the website's build and its 128 operations unchanged. Measured with two devices made for it and removed; the token is refused (401).

| # | Finding | Resolution |
|---|---|---|
| OO1 | **W3 was listed as "options", but two whole ways were missing:** the link, the only way for an Apple TV, and for everybody the way without a file manager. And AdGuard splits a single Wi-Fi name at its comma | Plan F2, F5, F6; built |
| OO2 | **Performance stood second to last, though its worst parts don't depend on any page still to come** and cost every user battery each day: an endless animation, a clock that asked Android four times a second and went on in the background, 200 ms of work before the first frame | D3 split: D3a done now, the rest stays at the end |
| OO3 | **"Built" in the parity table hides options** (W3), as it hid links (Q7) and hints (§8) | D2 compares the **fields** of every call the website makes with what the app sends, not only the calls |
| OO4 | W4 weighs more than W5, W8 and W9 together: a device set up wrongly looks exactly like a silent one | Proposed order changed: W4 first (*owner*) |
| OO5 | **The app's colour now says whose account this is.** Colour alone may say nothing (CLAUDE.md §9): every page names its service too, and "System colors" stays | Checked; a rule for new pages |
| OO6 | Apple marks this kind of profile as deprecated from iOS 27 on [Apple's reference] | Nothing to do until AdGuard changes its file; looked at again at D2 |
| OO7 | **The greatest risk is unchanged: no real phone has run any of this.** Since the last run on an emulator (2026-12-28) eight slices were added, now also the start of the app itself | *Owner:* the first five minutes of `docs/phone-test.md` and section AI **before** the next slice. If no phone is at hand: say "emulator" |
| *Next step* | C6.3, API keys, stays next for a session; then L (app lock) | — |

**Twenty-seventh review, 2027-01-02 (after W3, W6, W7, at `1b52b5b`; the owner asked what is left for AdGuard, for one row for both services, and whether getting the permission by ADB works well).** CI green on the tip. AdGuard's spec v1.17.4, 48 operations; the website's build `8793a4e9…` and its 128 operations unchanged. Read only; the token is refused (401).

| # | Finding | Resolution |
|---|---|---|
| PP1 | **AdGuard parity is nearly complete.** Without API keys (owner: not wanted) 86 of the 90 operations a free plan can use are built; the other four are Setup ID, planned for after the release. What OO3 asked for, comparing **fields** and not only calls, was done for the names: of 341 fields the website's code knows, 146 occur nowhere in the app's. Looked through one by one: payment, trial, Team plans, custom domains, e-mails, Setup ID, addresses for AdGuard's own apps, other spellings of what the official API gives, and the rate limit (W8). **Two small things are new:** the website shows the average requests per day beside the month's number; and it reads the size limit of an own blocklist from the plan, where the app's text always says 5 MB | D2 still compares how each field is **used**; a name that occurs isn't proof |
| PP2 | **The one way to the permission that was never tried had four faults** (Shizuku: frozen page, stuck for ever after a rotation, a process with shell rights left running, raw error texts). 2,144 tests and 26 reviews hadn't seen them, for no slice had touched that code since the import. Wi-Fi rules, the service behind the notification, tile and start after a reboot are in the same position | P2, before new features (*owner*) |
| PP3 | The ADB way itself is sound: the command is right, lasts, and takes effect at once; writing Private DNS is two settings and a check | Only the page changed: it says what to switch on first, and rests in the background |
| PP4 | "NextDNS (Recommended)" in Change Provider opened a new sign-in whenever an AdGuard account was in use | One row for both (D27) |
| PP5 | W4 and W5 read the same numbers; separately, the list's request would be written twice | One slice |
| PP6 | **The greatest risk is still the same** (OO7): no real phone. P1 adds the only part an emulator can't easily show, Shizuku | *Owner:* section AJ, five minutes, with AI |
| *Next step* | P2, then W4 with W5, then L (app lock) | *Owner:* yes? |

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
data/adguard/web/      AdGuardWebApi (Retrofit, private /api/v1/ — D16), its DTOs (all nullable, no icon_url
                       fields), mappers into the same models the official adapters produce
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
  `ReentrantLock`: compare the token the request carried (`CredentialStamp`, R1) with the stored one; if it changed,
  retry with it; else refresh with `AdGuardAuthApi` (a client **without** the interceptor/authenticator), store,
  retry. Give up (return `null`) if the previous answer of the call was already a 401 (at most one refresh per call),
  the refresh fails, or the account is gone. **Built 2026-11-28.** Wiring (Slice 3): one OkHttp client per account
  via `newBuilder()` with `AdGuardRequestTagInterceptor(accountId)` (adds the `AccountId` and a fresh stamp), one
  `AdGuardApi` per client; so API methods carry no `@Tag`. Proactive refresh before `expiresAtMillis` is **dropped**
  (§0.7 C2: a private-path 401 refreshes when the token is past `expiresAtMillis` instead). API-key accounts: no
  refresh; 401 → expire the account **if the key that was sent is still the current one** (same rule as roadmap
  Task 2.2).
- NextDNS keeps its interceptors; Slice 3 moves its key lookup to the account tag as well. **Done 2026-11-28**
  (several-accounts plan): NextDNS uses one client whose calls are tagged with the account **active when the call
  starts** (`NextDnsAccountTagInterceptor`), plus `ApiClient.nextDnsApiFor(id)` for a fixed account; AdGuard keeps
  per-account clients as above. Both use the same `AccountId` tag.
- **User-Agent for AdGuard:** `DNSHub/<version> (Android)` instead of the desktop-Chrome string NextDNS needs for
  its dashboard login (my call: the official API has no reason for a browser UA; no personal data in it).
- `Accept-Language` from the app language on AdGuard requests (filter list names are localised) [verify that the
  header is read].

### 3.4 Results and errors

`adGuardApiCall { }` = the NextDNS twin: rethrow `CancellationException`, `IOException` → `NetworkFailure`, other →
`SerializationFailure`. `AdGuardErrorParser` turns `ErrorResponse` into `ApiResult.ServerFailure(status,
problems = [ApiProblem(code, field)])`; empty 401 → `ServerFailure(401, [])`; the 404 `{message,status}` and 400
`{success,error}` shapes (F5) → `ServerFailure(status, [])`; anything unreadable → `ServerFailure(status, [])`. The
mapper is `ApiResult.adGuardProblem()` (built 2026-11-28). A pure function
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
| Choose method | — | "E-mail and password (recommended: all features)" / "API key" (needed for Google/Apple/Facebook sign-in accounts; private-API features unavailable until verified, R15); link to the API keys page (browser) |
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
  `OTHER`); search; each row = `ToggleSettingRow` with rules count and "updated 3 days ago". Custom lists: status
  chip (Normal / Failing / Too large / Disabled; Not ready / Over limit); add, sync, remove through the private API
  (Slice 8b, after the R8 write check; until then "Manage custom lists on the website").
- Write (D16, F14): official settings PUT with the **complete** `filter_list` (AdGuard replaces the list with what is
  sent), then re-read. The private per-item endpoint is not used: the official API covers this write.
- Row tap → sheet with description, homepage (browser), source URL (copy).

### 4.5 Parental control

- Toggles: `enabled` (group), adult sites, search engines safe search, YouTube safe search.
- **Blocked services:** `GET /oapi/v1/web_services` (id, name, svg) joined with `blocked_services`; searchable list,
  toggle per service. Icons: D13.
- **Blocked categories:** `GET /parental_control_categories` (ids) + our strings for known ids, id as fallback.
  **Read through the private API** (`GET /api/v1/dns_servers/{id}/settings/parental` → `blocked_filtering_categories`,
  F9); write one item at a time (`PUT …/parental/filtering_categories {id, enabled}`). If the private read fails, the
  screen shows "Set categories on the website" (no write-only switches that might show the wrong state, AG-23).
- **Service groups** (private catalog's `group_name`, 12 groups): **filter chips** above the services list, as on the
  website; tapping one writes nothing (corrected 2026-12-19, §0.13 K5). Password logins only (8b).
- **Schedule** (`screen_time_schedule`; corrected 2026-12-19, §0.13 K1–K4): a list of days that AdGuard **replaces
  whole**, so it is written through `editServerList` (complete list from a fresh read, one edit, re-read). Monday …
  Sunday rows, each "No pauses" or its pauses; per day: Add pause (≤ 5; hidden when the day has an all-day pause),
  Edit, Remove; "All day" (00:00–23:59) replaces the day's pauses. A pause whose End ≤ Start goes into the next day
  and is stored as two periods (`start`–23:59 and 00:00–`end` on the next day), both in one write; End 00:00 is not
  allowed. Overlaps are inclusive and checked against the same day and, for the after-midnight piece, the next day
  (stored pauses never cross midnight, so the previous day can't reach in; corrected while building 8.7).
  The app never sends a repeated or empty day (AdGuard drops an empty day and silently keeps only the first of a
  repeated one). A day it can't send back whole (broken period, repeated day, deprecated `enabled:false`) makes the
  schedule unknown: shown read-only with a website link. Wording: **"Pause schedule" / "Set when to pause Parental
  control"** (F8: AdGuard's periods are pauses). Rules in a pure, tested `AdGuardSchedule`. Send `periods` only.

### 4.6 Rules (`user_rules_settings`)

- Screen: master switch; count and limit (`rules_count` / `account/limits.user_rules`); list of rules (monospace),
  search; add/edit/delete; "Block domain" and "Allow domain" helpers that turn `example.org` into `||example.org^` /
  `@@||example.org^`; free-form rules allowed (≤ 1024 chars; trimmed; duplicates refused; empty refused).
- Write: the full `rules` list (`{"user_rules_settings":{"rules":[…]}}`), then re-read. Optimistic UI with
  rollback. `FIELD_REACHED_LIMIT` → "Rule limit reached (N)".
- From Logs: "Block/Allow this domain" uses the same helpers.
- Validation is light by design: AdGuard's rule syntax is large. ~~The server is the judge~~ **Corrected
  2026-12-18 (§0.11 I2):** the official API stores any text up to 1024 characters; it refuses only the length
  (`FIELD_WRONG_VALUE` on `rules[i]`) and the limit. The app checks the Block/Unblock helpers' domain or IP and labels
  what it can't read as Custom. Off rules are stored as `!rule<rule>` (I1).

### 4.7 Access (`access_settings`)

Master switch; "Allowed clients" and "Blocked clients" (IP, CIDR or ASN, one per row, validated by a pure
`AccessClientValidation`: IPv4/IPv6, CIDR prefix ranges, `AS12345`/`12345` [verify the accepted ASN form]); "Blocked
domains" (≤ 1024 chars each); "Block known scanners" toggle. Note text: "Allowed clients win over blocked clients".
**Corrected 2026-12-23 (§0.14 L7, L8):** allowed clients are only exceptions to the blocked ones; the ASN form to write is
`AS1234`.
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

**Corrected 2026-12-23 (§0.16); the plan `2026-12-23-adguard-logs.md` wins over this section.**

- `GET /query_log` with `timespan` (default `LAST_DAYS_90`: N1), `dns_servers=<id>`, optional `devices`, `statuses`,
  `categories`, `search`; `limit=100`; next page = the `pages` entry after the current one. Infinite scroll, pull to
  refresh.
- Row: result (`REQUEST_BLOCKED`/`RESPONSE_BLOCKED` = blocked; `*_ALLOWED` = unblocked by a rule; `MODIFIED` = blocked
  for adult sites and threats, else modified: N3; `NONE`/`UNKNOWN` = processed), domain, relative time, device name, reason.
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
17. **Undocumented dashboard endpoints**: used under D16 (§0.2, R9–R11): only for data the official API lacks,
    isolated in `AdGuardWebApi`, with fallbacks. Sign-in always uses the official endpoint; no website scraping.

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
| AG-11 | Stats show the AdGuard periods only; the total equals the sum of the series points **of the same source** (P `stats/general` or, in fallback, O `stats/time`; never mixed on one screen, R12) | API.md §3.3, §3.9 |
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

**Status 2026-11-28:** done for NextDNS by `docs/superpowers/plans/2026-11-28-several-accounts.md` (3a stores +
migration, 3b tag-based lookup, 3c per-account expiry, 3d backup/transfer rules), with one store for both services
(`AccountRepository`, not separate `AccountStore`/`CredentialStore` files) and `AccountAdGuardCredentialSource` for
the AdGuard interceptor/authenticator. **Left for AdGuard:** per-account AdGuard clients in `ApiClient`, proactive
refresh, saving the `X-Account-Id` accounts of a login (`GET /accounts`), AdGuard sign-in screens (Slice 7).
**2026-12-01 (§0.7):** the clients become **Slice 3e** (next); proactive refresh is replaced by the C2 rule; several
`X-Account-Id` accounts per login are deferred (C3).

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
| Free accounts can't use the API | **disproved 2026-11-28** (F2) | — |
| Private API changes or disappears (D16) | private use limited to data the official API lacks; isolated in `AdGuardWebApi`; failure degrades one feature (AG-23) | a source test lists the private paths in use; re-run the read-only crawl script at the start of each AdGuard task |
| API keys don't work on the private API | password accounts get every feature; key accounts see "Sign in with your password to use this" | Slice 0 write-free check once the owner has a key |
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

- **No phone** here (since 2026-12-28 an emulator, `docs/emulator.md`): rendering, TalkBack, Private DNS writes and the tile stay unverified until the
  owner tests (CHANGES "What to test on your phone" in each entry).
- Password + 2FA sign-in was tested live on 2026-11-28 with the owner's account (§0.1 F3); the app's own sign-in
  screens are still tested by the owner on a phone.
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

Decided 2026-11-28; basis and effects in **§0.2**.

| # | Decision | Status |
|---|---|---|
| D10 | Account foundation (Slice 3) before AdGuard UI | **A** (owner, 2026-11-28) |
| D11 | AdGuard sign-in methods | **API key + password (+2FA)**, official OAuth endpoint (owner, 2026-11-28) |
| D12 | Signature touches and Home headline | **as §2.7** (owner, 2026-11-28) |
| D13 | Web-service icons | **letter badge** first (owner, 2026-11-28) |
| D14 | AdGuard scope | **parity with the web dashboard** (owner, 2026-11-28; §0.3) |
| D15 | Strings | **AdGuard's own wording** (owner, 2026-11-28) |
| D16 | Private dashboard API | **official first, private only for parity gaps** (owner, 2026-11-28) |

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
- Decided 2026-11-28: D10–D16 and the R21 risk (owner).
