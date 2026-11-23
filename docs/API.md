# DNS service APIs: NextDNS and AdGuard DNS

Everything the app sends to a DNS service, in one place. Sources: NextDNS's public docs
(https://nextdns.github.io/api/), AdGuard's overview (https://adguard-dns.io/kb/private-dns/api/overview/) and
OpenAPI spec (https://api.adguard-dns.io/swagger/openapi.json, version 1.17.4), all **[live 2026-11-23]**; ADNS's
Retrofit interfaces **[src, v2.1.9]**. Re-read the live docs before relying on a row older than a few months.

**Rule:** every endpoint the app calls is listed here, labelled **documented** (in the service's public docs) or
**undocumented** (seen only in ADNS or the web dashboard). A new endpoint gets its row in the same commit as its code.

## Contents

1. [Hosts the app may contact](#1-hosts-the-app-may-contact)
2. [NextDNS](#2-nextdns)
3. [AdGuard DNS](#3-adguard-dns)
4. [Concept mapping](#4-concept-mapping)
5. [Open questions](#5-open-questions)

## 1. Hosts the app may contact

| Host | Why | Credential sent |
|---|---|---|
| `api.nextdns.io` | NextDNS API, login | `X-Api-Key` (or the login cookie, once) |
| `ipv4.api.nextdns.io` | update the linked IP over IPv4 | `X-Api-Key` |
| `link-ip.nextdns.io` | link current IP via the profile's update token | the token is in the URL path (treat the URL as secret) |
| `<12 random>-<profileId>.test.nextdns.io` | "am I using NextDNS?" probe (`nextDnsProbeUrl`) | none (profile id in the name) |
| `favicons.nextdns.io` | domain icons on NextDNS screens (`NextDnsFavicon.kt:32`, `ListIconView.kt`) | none, but **every shown domain is sent**; NextDNS screens only |
| `api.adguard-dns.io` | AdGuard DNS API | `Authorization: ApiKey …` or `Bearer …` |
| `api.github.com` | update check, **`normal` flavor only**, our repository | none |

Any other host is a bug: add a row here first. Credentials are attached by an interceptor that checks the **exact**
host (CLAUDE.md §11). All of `ApiClient`'s clients send a desktop-Chrome User-Agent (set on `baseClient`); the update
check uses its own plain `OkHttpClient()` (`MainViewModel.kt:88`) [src].

## 2. NextDNS

### 2.1 Basics [live]

- Base URL `https://api.nextdns.io`; header `X-Api-Key: <key>` (key at the bottom of https://my.nextdns.io/account).
- The API "is currently in beta and is subject to breaking changes without notice".
- Bad input → **400** with `{"errors":[…]}`; some user errors → **200 with an `errors` array**. ADNS's
  `NextDnsErrorParser` reads both shapes: array items `{code, source.pointer}` and object form `{field: code}` [src].
- Pagination: `cursor` + `limit` (logs: default 100, max 1000; analytics: default 10, max 500).
- Limits: 5,000 denylist and 5,000 allowlist entries per profile; 500 rewrites; 50 shared people.
- Rate limits: **not stated**.

### 2.2 Documented endpoints used by ADNS

| Method + path | ADNS function [src] | Notes |
|---|---|---|
| `GET /profiles` | `getProfilesRaw`, `verifyApiKey` | `data` array |
| `POST /profiles` | `createProfile`, `duplicateProfile` | duplicate = POST with the copied body |
| `GET / PATCH / DELETE /profiles/{id}` | `getProfileDetail`, `renameProfile`, `deleteOrLeaveProfile` | DELETE on a shared profile = leave |
| `GET / PATCH /profiles/{id}/{page}` | `getPageSettings`, `patchPageSettings` | page ∈ `security`, `privacy`, `parentalControl`, `settings`; PATCH body = nested object of the changed path |
| `GET /profiles/{id}/{page}/{feat}` | `getActiveListItems` | arrays, e.g. `privacy/blocklists`, `privacy/natives`, `security/tlds` (deprecated) |
| `POST /profiles/{id}/{page}/{feat}` · `DELETE …/{hexId}` | `addListItem`, `removeListItem` | |
| `POST /profiles/{id}/{page}` · `PATCH / DELETE …/{hexId}` | `addCustomItem`, `patchCustomItem`, `removeCustomItem` | deny/allow lists (`active` flag via PATCH) |
| `PATCH /profiles/{id}/parentalControl[/{collection}/{hexId}]` | `updateRecreationSchedule`, `updateParentalResource` | recreation time |
| `GET /profiles/{id}/analytics/{feature}[;series]` | `getAnalyticsFeature(Series)`, `getStatsGraph`, `getDevices` | features: `status`, `domains`, `reasons`, `ips`, `devices`, `protocols`, `queryTypes`, `ipVersions`, `dnssec`, `encryption`, `destinations` |
| `GET /profiles/{id}/logs` | `getLogs` | `cursor`, `device`, `status` (`blocked`/`allowed`/`default`/`error`), `search`, `raw=1`, `limit` |
| `GET /profiles/{id}/logs/download` · `DELETE /profiles/{id}/logs` | `downloadLogs` (streaming), `clearLogs` | `logs/stream` (SSE) exists, not used |

### 2.3 Undocumented endpoints used by ADNS

These have **no path in the public docs** [live]. They work in ADNS today [src] but can change silently. Each must
fail soft (show an error, never crash or log out other features).

| Method + path | ADNS function | Purpose |
|---|---|---|
| `POST /accounts/@login` `{email, password, code?}` | `NextDnsCookieAuthApi.login` | password login → `{"requiresCode":true}` or 200 + `Set-Cookie` (body may be `OK`) |
| `POST /account/apiKeys` + `Cookie` | `exchangeCookieForApiKey` | create an API key from the login session → `{key}` |
| `GET /{page}/{feat}` | `getAvailableCatalog` | catalogs (blocklists, natives, services…) |
| `GET / POST / DELETE /profiles/{id}/rewrites[/{id}]` | `getRewrites`, `createRewrite`, `deleteRewrite` | rewrites (docs mention only the 500 limit) |
| `GET / POST / PATCH / DELETE /profiles/{id}/access[/{email}]` | `getAccess`, `inviteAccess`, `updateAccessRole`, `deleteAccess` | sharing (docs mention only the 50 limit) |
| `GET /profiles/{id}/setup` | `getSetup` | setup guide data, linked IP, update token |
| `PATCH /profiles/{id}/setup/linkedIp` (on `ipv4.api.nextdns.io`) | `NextDnsIpv4Api.updateLinkedIp` | |
| `GET https://link-ip.nextdns.io/{id}/{token}[?touchOnly=1]` | `NextDnsLinkIpApi` | |
| `GET /trackers/{trackerId}` | `getTrackerInfo` | tracker details in stats |
| `GET https://<12 random>-<profileId>.test.nextdns.io/` → JSON | `NextDnsConnectionApi.probe` | `status` (`ok` / `mismatch` / `unconfigured`), `protocol`, `profile`, `deviceName`, … |
| `GET /resolver/{resolver}` | `NextDnsConnectionApi.resolver` | resolver name for the status screen |

Login requests add `Origin` / `Referer: https://my.nextdns.io` (`ApiClient` `cookieAuthClient`) [src].

**Side effects of a password login** [src]: each one creates a **new API key** on the NextDNS account
(`NextDnsAuthRepository.kt:79`); sign-out and expiry delete it only on the phone (`NextDnsSessionManager.kt:47-52`);
the dashboard cookie is never logged out. With several accounts and re-logins, keys pile up on the account: tell the
user, and prefer reusing a stored key over a new login.

### 2.4 Session expiry [src]

401, or 403 whose `errors[].code` is `authRequired` (body peeked up to 8 KiB) → `NextDnsSessionManager.unauthorized()`
once → key and e-mail deleted → the UI asks to sign in again. **Race:** `authenticated()` resets the once-gate and
`unauthorized()` deletes whatever key is current, so a late 401 from a request sent with the old key deletes a new key.
Our rule: invalidate only if the request's `X-Api-Key` (or its account tag) is still the current credential.

## 3. AdGuard DNS

### 3.1 Basics [live]

- Base URL `https://api.adguard-dns.io`, paths under `/oapi/v1/` (some lists under `/oapi/v2/`; several v1 list
  endpoints are deprecated: "Scheduled for removal in January 2027" — use v2 where it exists).
- Auth: `Authorization: ApiKey <key>` (keys made in the dashboard: User preferences → API keys) **or**
  `Authorization: Bearer <access_token>`.
- Several accounts behind one login: optional header `X-Account-Id`; `GET /oapi/v1/accounts` lists them.
- Errors: `ErrorResponse {error_code, fields[], message}`; `FieldError {error_code, field, message}`. Codes include
  `BAD_REQUEST`, `FIELD_REQUIRED`, `FIELD_WRONG_VALUE`, `FIELD_REACHED_LIMIT`, `ALREADY_EXISTS`,
  `INSUFFICIENT_LICENSE_TYPE`, `RESOURCE_REACHED_LIMIT`, `TOO_MANY_REQUESTS`, `ACCESS_FORBIDDEN`, `UNKNOWN`.
- Rate limits: **not stated** (`TOO_MANY_REQUESTS` exists without a description; 429 is documented for resource caps
  such as "Devices count reached the limit").
- Licence types `STARTER`, `PERSONAL`, `TEAM`, `ENTERPRISE`; status `VALID`, `EXPIRED`, `BLOCKED`. Which may use the
  API: **not stated**. `INSUFFICIENT_LICENSE_TYPE` suggests some calls are plan-gated.

### 3.2 Sign-in

| Flow | Request | Result |
|---|---|---|
| API key | none: the user pastes it; verify with `GET /oapi/v1/user` or `/oapi/v1/account/limits` | store Tink-encrypted |
| Password | `POST /oapi/v1/oauth_token`, form-encoded: `grant_type=password`, `username` (e-mail), `password`, `mfa_token` (if 2FA on); optional `client_id` (spec example `dns_ios`) | `{access_token, token_type, refresh_token, expires_in}`; 401 `AccessTokenErrorResponse {error, error_code, error_description}` |
| Refresh | `POST /oapi/v1/oauth_token`: `grant_type=refresh_token`, `refresh_token` | new access token; refresh token "is permanent" |
| Sign out | `POST /oapi/v1/revoke_token` | spec: `refresh_token` as **query** parameter; overview's curl sends `token=` — test which works |
| Auth code + PKCE | `/oapi/v1/oauth_authorize` | needs a `client_id` from b2b@adguard.com — not for us |

**2FA:** the spec has no dedicated error code. Its only hint is the example `error_code: "2fa_required"`,
`error_description: "2FA is required"`. Detect it from a live 401, then ask for the code and resend with `mfa_token`.
**Google/Apple-only accounts** have no password: they must use an API key.

Store: refresh token + access token + expiry (Tink). Refresh on a 401 and shortly before expiry; `expires_in` is
advisory (spec example 2,620,978 s ≈ 30 days). **Single-flight:** parallel 401s must share one refresh (per-account
`Mutex`, e.g. an OkHttp `Authenticator`), and the `oauth_token` call uses a client without the auth
interceptor/authenticator (no recursion). Send `Authorization: Bearer …` whatever case `token_type` has (spec example
`"bearer"`). A failed refresh marks the account expired.

### 3.3 Endpoints (OpenAPI tags)

| Area | Endpoints |
|---|---|
| Account | `GET /oapi/v1/account/license`, `/account/limits` (`{limit, used}` for access_rules, dedicated_ipv4, devices, dns_servers, requests, user_rules), `/accounts`; `GET /oapi/v1/user` |
| DNS servers (≈ NextDNS profile) | `GET /oapi/v2/dns_servers`; `GET/PUT/DELETE /oapi/v1/dns_servers/{id}` (PUT: "Only the specified fields will be modified"); `GET/PUT …/{id}/settings` |
| Devices | `GET /oapi/v2/devices`; `GET/PUT/DELETE /oapi/v1/devices/{id}`; `GET/PUT …/{id}/settings`; DoH password `POST/DELETE …/doh_password`, `PUT …/doh_password/reset`; `…/doh.mobileconfig`, `…/dot.mobileconfig` |
| Filter lists | `GET /oapi/v2/filter_lists` (`FilterListV2 {filter_id, name, type: INTERNAL|CUSTOM, custom, description, internal, rules_count, time_updated}`) |
| Reference data | `GET /oapi/v1/parental_control_categories`, `/oapi/v1/web_services` |
| Query log | `GET /oapi/v1/query_log` (`timespan` or `time_from_millis`+`time_to_millis`; `dns_servers`, `devices`, `countries`, `companies`, `categories`, `statuses`, `search`, `limit` ≤ 1000 default 20, `cursor`) → `{items, pages[{current, page_cursor, page_number}]}`; `DELETE` clears |
| Statistics | `GET /oapi/v1/stats/{time, domains, devices, countries, companies, companies/detailed, categories, filter_lists, blocked_parental_categories}`; `stats/time` → `{stats: [{time_millis, value}]}` |
| Dedicated IPs | `GET/POST /oapi/v1/dedicated_addresses/ipv4`, link/unlink to devices (paid feature, likely) |

**Server settings** (`DNSServerSettings`, 13 fields): `access_settings`, `auto_connect_devices_enabled`,
`block_chrome_prefetch`, `block_firefox_canary`, `block_private_relay`, `block_ttl_seconds` (0–3600),
`blocking_mode_settings`, `filter_lists_settings`, `ip_log_enabled`, `parental_control_settings`,
`protection_enabled`, `safebrowsing_settings`, `user_rules_settings`. The update type has the same fields and no
required list (partial update implied, not stated — test it). Filter lists on/off: `filter_list: [{filter_id,
enabled}]`. User rules: `{enabled, rules: [string ≤ 1024]}`, e.g. `||example.org^`.

**Device** `{id, name, device_type, dns_server_id, dns_addresses, settings}`; `dns_addresses.dns_over_tls_url` e.g.
`tls://b3e82cd1.adguard-dns.com` → Android Private DNS hostname = the part after `tls://` (to confirm on a phone).

## 4. Concept mapping

| Concept | NextDNS | AdGuard DNS | Shared UI possible? |
|---|---|---|---|
| Account credential | API key (or password → key) | API key, or access + refresh token | login screen: partly |
| Configuration unit | **profile** | **DNS server** | profile/server picker: yes |
| Device identity | name inside the hostname (`<name>-<id>.dns.nextdns.io`) | **device** object with its own DoT URL | no (different models) |
| On/off settings | `security` / `privacy` / `parentalControl` / `settings` booleans | `DNSServerSettings` sub-objects | generic toggle list: yes, with a per-service registry |
| Blocklists | `privacy/blocklists` (catalog + add/remove) | `filter_lists_settings.filter_list` (enable flags) | list screen: yes |
| Custom rules | denylist / allowlist (domains) | user rules (AdGuard syntax strings) | no: different syntax |
| Parental | categories, services, recreation schedule, safe search | `parental_control_settings`, categories, web services | partly |
| Rewrites | `/rewrites` | user rules (`$dnsrewrite`) [unverified] | no |
| Stats | `analytics/*` (+ `;series`) | `stats/*` (`stats/time`) | cards and chart: yes, but **icon source per service** (ADNS's cards build `favicons.nextdns.io` URLs: `StatsParsing.kt:35`, `ResourceListViewModel.kt:267`, `TrackerInsightsCard.kt:117`) |
| Logs | `/logs` (cursor) | `/query_log` (pages/cursor) | log list: yes |
| Sharing | `/access` (undocumented) | not in the API | NextDNS only |
| Expired session | 401 / 403 `authRequired` | 401 → refresh once → expired | same handling |

## 5. Open questions

1. AdGuard: can free (`STARTER`?) accounts use the API? Which calls return `INSUFFICIENT_LICENSE_TYPE`?
2. AdGuard: rate limits; exact 2FA error on `oauth_token`; `revoke_token` parameter name.
3. AdGuard: is the settings PUT really partial? (send one field, read back all.)
4. NextDNS: how stable are the undocumented endpoints? Partial answer [src, git history]: `NextDnsCookieAuthApi.kt`
   (login) last changed 2026-07-08 (`322bced`) and `NextDnsApi.kt` 2026-08-16 (`979ae39`, additions). So there was
   no login change in ADNS for ~4.5 months up to 2026-11-23. That shows ADNS didn't need to change; it doesn't
   promise anything from NextDNS.
5. Both: what happens to a session/key when the user changes the password on the web?
