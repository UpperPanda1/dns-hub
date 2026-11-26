# DNS service APIs: NextDNS and AdGuard DNS

Everything the app sends to a DNS service, in one place. Sources: NextDNS's public docs
(https://nextdns.github.io/api/), AdGuard's overview (https://adguard-dns.io/kb/private-dns/api/overview/) and
OpenAPI spec (https://api.adguard-dns.io/swagger/openapi.json, version 1.17.4) and changelog, **[live 2026-11-23]**, AdGuard re-read in full **[live 2026-11-26]** (§3); ADNS's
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

Sources, all **[live 2026-11-26]** unless marked: the overview page
(https://adguard-dns.io/kb/private-dns/api/overview/); the OpenAPI spec **v1.17.4**
(https://api.adguard-dns.io/swagger/openapi.json, byte-identical to https://adguard-dns.io/api/swagger/openapi.json;
OpenAPI 3.0.1, 48 operations, 104 schemas); the changelog (https://adguard-dns.io/api/CHANGELOG.md, v1.0 2022-02-22
→ v1.17.4 2026-10-30). The reference and changelog **pages** are empty HTML shells filled in by JavaScript ("Loading
API reference…"): read the two files above instead. AdGuard's Android guide:
https://raw.githubusercontent.com/AdguardTeam/KnowledgeBaseDNS/master/docs/private-dns/connect-devices/mobile-and-desktop/android.md.
**[probe]** = an unauthenticated request we sent on 2026-11-26 (no account, no personal data). Nothing here was tried
with a real account yet: rows marked **[verify]** need the owner's test API key (plan Slice 0).

### 3.1 Basics

- Base URL `https://api.adguard-dns.io`; paths `/oapi/v1/…`, some lists `/oapi/v2/…`.
- **Two ways to authenticate**, both in the `Authorization` header (spec `securitySchemes`):
  `Authorization: ApiKey <key>` (key made by the user at https://adguard-dns.io/en/dashboard/user-settings/api-keys,
  since API v1.11, 2025-11-05) or `Authorization: Bearer <access_token>` (from `/oauth_token`, §3.2).
- `X-Account-Id` header (int32, optional, v1.17.2): which account to operate on. Omitted → the user's **own**
  account. `GET /oapi/v1/accounts` lists every account the login can reach (own + memberships). Each operation
  carries `x-required-account-access-level`: `VIEWER` (read), `ADMIN` (write), `OWNER` (only `account/license`).
- Responses: JSON. Some list endpoints declare `*/*` instead of `application/json` (v1 lists, reference data); parse
  them as JSON anyway.
- **No authentication** = 401 with an **empty body** and
  `www-authenticate: Bearer resource_metadata="https://api.adguard-dns.io/.well-known/oauth-protected-resource"`
  [probe]; that URL answers 404 [probe]. A wrong API key → the same empty 401 [probe]. So a 401 never has a body to
  parse.
- Errors (`ErrorResponse`): `{"error_code": ErrorCodes, "message": string|null, "fields": [{"field", "error_code",
  "message"}]}`. Real example [probe]: `POST /oauth_token` with no username → **400**
  `{"error_code":"BAD_REQUEST","message":null,"fields":[{"field":"username","error_code":"FIELD_WRONG_VALUE","message":"username is required"}]}`.
  Note `message` **is null** in practice, and the spec's "required" field list (`error_code`, `fields`) is the only
  thing to rely on.
- `ErrorCodes` (20): `BAD_REQUEST`, `FIELD_REQUIRED`, `FIELD_WRONG_VALUE`, `FIELD_REACHED_LIMIT`, `ALREADY_EXISTS`,
  `INSUFFICIENT_LICENSE_TYPE`, `RESOURCE_REACHED_LIMIT`, `TOO_MANY_REQUESTS`, `UNKNOWN`, `CERT_DOMAIN_NAME`,
  `CERT_SELF_SIGNED`, `CERT_VALIDITY_DATE`, `CUSTOM_DOMAIN_VERIFICATION_NO_DNS_RECORD`,
  `CUSTOM_DOMAIN_VERIFICATION_INVALID_DNS_RECORD`, `ACCESS_FORBIDDEN`, `INVITATION_ALREADY_ADDED`,
  `INVITATION_FOR_ACTIVE_MEMBER`, `INVITATION_FOR_OWNER`, `CUSTOM_FILTER_SOURCE_FORBIDDEN`,
  `CUSTOM_FILTER_SOURCE_UNREACHABLE`. The mapper must accept **unknown** codes (map to "unknown", never crash).
- **HTTP 429** is documented only for **resource caps** ("Devices count reached the limit", "DNS servers count
  reached the limit", dedicated IPv4) with no body schema. `TOO_MANY_REQUESTS` exists as a code. A real rate limit is
  **not stated**. Treat 429 as "limit reached or too many requests": show the limit message, never retry in a loop.
- **No 403 is documented.** `ACCESS_FORBIDDEN` exists as a code; a VIEWER writing probably gets it [verify].
- Licences (`LicenseInfo`): `license_type` `STARTER`/`PERSONAL`/`TEAM`/`ENTERPRISE`, `status`
  `VALID`/`EXPIRED`/`BLOCKED`, `expiration_date`. Whether a free account may use the API: **not stated** [verify].
- Localisation: `/oapi/v2/filter_lists` "INTERNAL filters are localized according to the request locale"; the header
  is not named (probably `Accept-Language`) [verify].
- Pagination, three shapes (all cursor-based):
  1. **v2 lists** (`/v2/devices`, `/v2/dns_servers`) and **stats lists** (countries, domains, devices, companies,
     companies/detailed): query `limit` (1–1000, default 10) + `cursor`; response `navigation {next?, prev?}`, each
     `{page_cursor, page_number}`. Next page = `navigation.next.page_cursor`; none = last page. "Filtering
     parameters, if specified for the initial request, must be provided on each page request as well."
  2. **Query log**: `limit` (≤ 1000, default 20) + `cursor`; response `pages: [{current, page_cursor, page_number}]`.
     Next page = the entry after the one with `current: true` [verify the exact meaning].
  3. Deprecated `pages` on `CompanyDetailedQueriesStatsList` (removal January 2027): ignore.
- **Time windows** (stats + query log, v1.17.4): `timespan` = `LAST_HOUR_1`, `LAST_HOUR_24`, `LAST_DAYS_7`,
  `LAST_DAYS_30`, `LAST_DAYS_90`; when given, `time_from_millis`/`time_to_millis` are ignored; otherwise **both**
  are required (inclusive; from > to → 400). Cursor + timespan keep the first request's window.
- Deprecated, **removed January 2027**: `GET /oapi/v1/devices`, `GET /oapi/v1/dns_servers`, field
  `DNSServer.device_ids`, stats `pages`. Deprecated without a date: `GET /oapi/v1/filter_lists` (use v2), schedule
  day fields `from_time`/`to_time`/`enabled` (use `periods`), protocol types `PLAIN_TCP`, `PLAIN_UDP`,
  `DNSCRYPT_TCP`, `DNSCRYPT_UDP`. **The app never calls a deprecated endpoint or writes a deprecated field.**

### 3.2 Sign-in and tokens

| Flow | Request | Answer |
|---|---|---|
| **API key** | user pastes the key; verify with `GET /oapi/v1/user` (`Authorization: ApiKey …`) | 200 `{email}`; bad key → 401, empty body [probe] |
| **Password** | `POST /oapi/v1/oauth_token`, `application/x-www-form-urlencoded`: `grant_type=password`, `username` (e-mail), `password`, `mfa_token` (only if 2FA is on). **No `client_id` needed:** without one the server checks the credentials [probe] | 200 `AccessTokenResponse {access_token, token_type: "bearer", refresh_token, expires_in}` (overview example `expires_in` 2,620,978 s ≈ 30 days) |
| Wrong password | same | **401** `{"error":"unauthorized","error_code":"bad_credentials","error_description":"Sorry, unrecognized username or password"}` [probe] |
| Missing field | same | **400** `ErrorResponse` (`fields[].field` = `username`) [probe] |
| 2FA needed | same, without `mfa_token` | spec example only: 401 `error_code` **`2fa_required`**, `error_description` "2FA is required" [verify] |
| Wrong 2FA code | same, with `mfa_token` | not documented [verify]; classify every other 401 `error_code` as "invalid code" only when a code was sent |
| **Refresh** | `POST /oapi/v1/oauth_token`: `grant_type=refresh_token`, `refresh_token` | 200 new `access_token` (the overview example returns the **same** `refresh_token`); refresh token "is permanent" |
| Bad refresh token | same | **401** `{"error":"invalid_grant","error_code":null,"error_description":"Invalid refresh token"}` [probe] → account expired |
| **Sign out** | `POST /oapi/v1/revoke_token` | spec: **query** parameter `refresh_token`; overview: form field `token=`. Our probe with `?refresh_token=invalid` → **200, empty body** [probe], so a 200 proves nothing. Send both forms? No: send the spec form; treat any answer as done (local deletion happens regardless) |
| Auth code + PKCE, Implicit | `GET /oapi/v1/oauth_authorize` | need a `client_id` from b2b@adguard.com: **not for us** (would also need a browser redirect back to the app) |

**Rules for our implementation**
- API key and password both reach the same end state: an account with a credential in the encrypted store.
  An API key **cannot be revoked by the app** (no endpoint): sign-out text says "revoke it in the AdGuard dashboard".
- Google/Apple sign-in accounts have no password: they must use an API key.
- Store `access_token`, `refresh_token`, `expiresAt = now + expires_in` (advisory). Send
  `Authorization: Bearer <token>` whatever case `token_type` has.
- Refresh **before** a request when `expiresAt` is within 5 minutes, and **once** after a 401 (OkHttp
  `Authenticator`), single-flight per account (CLAUDE.md §11). The refresh call uses a client **without** the auth
  interceptor/authenticator. If the refresh answers 401/400 → the account is expired (only if the failed refresh
  token is still the stored one).
- The password, 2FA code and tokens never reach logs, saved state or error text.

### 3.3 Endpoint catalog (all 48 operations)

Columns: **Lvl** = required access level; **Use** = how DNS Hub uses it (**v1** first AdGuard release, **later**,
**no** = not planned, with the reason). Request and response types are spec schema names (§3.4).

**Account and user**

| Method + path | Lvl | Request | 200 response | Use |
|---|---|---|---|---|
| `GET /oapi/v1/user` | — | — | `UserInfo {email}` | v1: verify a key, label the account |
| `GET /oapi/v1/accounts` | — | — | `[AccessibleAccount {account_id, access_level, account_type HOME/BUSINESS, owner_email, organization_name?}]` | v1: pick the account behind one login (team accounts) |
| `GET /oapi/v1/account/limits` | VIEWER | — | `AccountLimits {access_rules, dedicated_ipv4, devices, dns_servers, requests, user_rules}`, each `Limit {limit, used}` | v1: usage bars; check before "create" |
| `GET /oapi/v1/account/license` | OWNER | — | `LicenseInfo` | v1: plan badge; skip for non-owners |

**DNS servers** (≈ NextDNS profiles)

| Method + path | Lvl | Request | Response | Use |
|---|---|---|---|---|
| `GET /oapi/v2/dns_servers` | VIEWER | `limit`, `cursor`, `dns_servers[]`, `search` | `DnsServersResponse {items: [DNSServer], navigation}`; "at least one default server"; newest first | v1: server list (follow `navigation.next`) |
| `GET /oapi/v1/dns_servers` | VIEWER | — | `[DNSServer]` | **no**: deprecated, removed Jan 2027 |
| `POST /oapi/v1/dns_servers` | ADMIN | `DNSServerCreate {name 1–64, settings?: DNSServerSettingsUpdate}` | `DNSServer`; 400 `ErrorResponse`; 429 limit | v1: create server |
| `GET /oapi/v1/dns_servers/{id}` | VIEWER | — | `DNSServer`; 404 | v1 (refresh one server) |
| `PUT /oapi/v1/dns_servers/{id}` | ADMIN | `DNSServerUpdate {name}`; "Only the specified fields will be modified" | 200 empty; 400; 404 | v1: rename |
| `DELETE /oapi/v1/dns_servers/{id}` | ADMIN | — | 200; 404. "All devices … moved to the default DNS server. Deleting the default DNS server is forbidden." | v1: delete (hide for `default`) |
| `GET /oapi/v1/dns_servers/{id}/settings` | VIEWER | — | `DNSServerSettings` (13 fields, §3.4) | v1: settings screens |
| `PUT /oapi/v1/dns_servers/{id}/settings` | ADMIN | `DNSServerSettingsUpdate` (all optional) | 200 empty; 400; 404 | v1: every toggle (send only the changed part, §3.5) |

**Devices** (one per phone/computer; each has its own DNS addresses)

| Method + path | Lvl | Request | Response | Use |
|---|---|---|---|---|
| `GET /oapi/v2/devices` | VIEWER | `limit`, `cursor`, `dns_servers[]`, `devices[]`, `search` | `DevicesResponse {items: [Device], navigation}` | v1 |
| `GET /oapi/v1/devices` | VIEWER | — | `[Device]` | **no**: deprecated |
| `POST /oapi/v1/devices` | ADMIN | `DeviceCreate {name 1–64, device_type, dns_server_id}` | `Device`; 400; 429 limit | v1: "add this phone" |
| `GET /oapi/v1/devices/{id}` | VIEWER | — | `Device`; 404 | v1 |
| `PUT /oapi/v1/devices/{id}` | ADMIN | `DeviceUpdate {name?, device_type?, dns_server_id?}` ("only the specified fields") | 200; 400; 404 | v1: rename, move to another server |
| `DELETE /oapi/v1/devices/{id}` | ADMIN | — | 200; 404 | v1 |
| `GET /oapi/v1/devices/{id}/settings` | VIEWER | — | `DeviceSettings {protection_enabled, detect_doh_auth_only, doh_auth_enabled}` | v1 |
| `PUT /oapi/v1/devices/{id}/settings` | ADMIN | `DeviceSettingsUpdate {protection_enabled?, detect_doh_auth_only?}` | 200; 400 (auth-only without a DoH password → 400, v1.17.1) | v1: per-device protection switch |
| `POST /oapi/v1/devices/{id}/doh_password` | ADMIN | — | 200 ("refetch the device to obtain the authenticated address"); 400; 404 | later (DoH is not usable for Android Private DNS) |
| `DELETE /oapi/v1/devices/{id}/doh_password` | ADMIN | — | 200; 404 | later |
| `PUT /oapi/v1/devices/{id}/doh_password/reset` | ADMIN | — | 200; 400; 404 | later |
| `GET /oapi/v1/devices/{id}/doh.mobileconfig`, `…/dot.mobileconfig` | VIEWER | `exclude_wifi_networks[]`, `exclude_domain[]` | file (Apple profile) | later: "share setup with an iPhone/Mac" via the share sheet |
| `GET /oapi/v1/devices/{id}/dedicated_addresses` | VIEWER | — | `DedicatedIps {ipv4[], ipv6[], ipv4_limit}` | later |
| `POST /oapi/v1/devices/{id}/dedicated_addresses/ipv4` | ADMIN | `LinkDedicatedIPv4 {ip}` | 200; 400; 404; 429 | later |
| `DELETE /oapi/v1/devices/{id}/dedicated_addresses/ipv4?ip=` | ADMIN | query `ip` | 200; 404 | later |

**Dedicated IPv4** (static plain-DNS addresses; probably paid)

| Method + path | Lvl | Request | Response | Use |
|---|---|---|---|---|
| `GET /oapi/v1/dedicated_addresses/ipv4` | VIEWER | — | `[DedicatedIPv4Address {ip, device_id?}]` | later |
| `POST /oapi/v1/dedicated_addresses/ipv4` | ADMIN | — | `DedicatedIPv4Address`; 429 limit | later |

**Reference data** (catalogs)

| Method + path | Lvl | Response | Use |
|---|---|---|---|
| `GET /oapi/v2/filter_lists` | VIEWER | `FilterListsResponse {items: [FilterListV2 {filter_id, name, type INTERNAL/CUSTOM, description?, rules_count?, time_updated?, internal?: {categories[], tags[], homepage_url, source_url, download_url}, custom?: {source.source_url, availability_status NOT_READY/AVAILABLE/OVER_LIMIT, sync_status NORMAL/FAILING/TOO_LARGE/DISABLED}}]}` | v1: filter list screen; also resolves `filter_id` in logs and stats |
| `GET /oapi/v1/filter_lists` | — | `[FilterList]` | **no**: deprecated |
| `GET /oapi/v1/web_services` | — | `[WebService {id, name, icon_svg}]` | v1: blocked services list (icons: §3.6) |
| `GET /oapi/v1/parental_control_categories` | — | `[ParentalControlFilteringCategory {id}]` (ids only, e.g. `adult`, `gambling`; **no names**) | v1: categories, labels are our strings with an id fallback |

**Statistics** (all VIEWER; filters `dns_servers[]`, `devices[]`, `countries[]`; time window §3.1; 400 on bad input)

| Path | Response | Paginated | Use |
|---|---|---|---|
| `/oapi/v1/stats/time` | `TimeQueriesStatsList {stats: [{time_millis, value: QueriesStats}]}` | no | v1: chart + totals (sum of points). Spec example `time_millis: 1655804673` looks like **seconds** [verify]; bucket size not stated [verify] |
| `/oapi/v1/stats/domains` | `{stats: [{domain, value}], navigation}` | yes | v1: "Top domains" (sorted by **queries**; there is no "top blocked domains" endpoint) |
| `/oapi/v1/stats/companies` | `{stats: [{company_name, value}], navigation}` | yes | v1: "Top companies" |
| `/oapi/v1/stats/companies/detailed` | `{stats: [{company_name, domains_count, top_queries_domain, top_blocked_domain?, value}], navigation}` | yes | v1: company detail sheet |
| `/oapi/v1/stats/devices` | `{stats: [{device_id, last_activity_time_millis?, value}], navigation}` | yes | v1: "Devices" card (names from the device list) |
| `/oapi/v1/stats/countries` | `{stats: [{country, value}], navigation}` | yes | v1: "Countries" card (flags as today) |
| `/oapi/v1/stats/categories` | `{stats: [{category_type ADS/TRACKERS/SOCIAL_MEDIA/CDN/OTHERS, queries}]}` | no | v1: "Categories" percentage card |
| `/oapi/v1/stats/filter_lists` | `{stats: [{filter_id, blocked}]}` | no | v1: "Blocked by filter list" (names from v2 filter lists) |
| `/oapi/v1/stats/blocked_parental_categories` | `{stats: [{category, blocked}]}` | no | v1 (shown only when parental control is on) |

`QueriesStats {queries, blocked, companies}` (`queries`, `blocked` are 64-bit since v1.9: use `Long`).

**Query log**

| Method + path | Lvl | Request | Response | Use |
|---|---|---|---|---|
| `GET /oapi/v1/query_log` | VIEWER | time window; `dns_servers[]`, `devices[]`, `countries[]`, `companies[]`, `statuses[]` (`FilteringActionStatus`), `categories[]` (`CategoryType`), `search` (domain), `limit`, `cursor` | `QueryLogResponse {items: [QueryLogItem], pages}` | v1 |
| `DELETE /oapi/v1/query_log` | ADMIN | — | **202** "cleared" (whole account, all servers) | v1 with a destructive confirmation |

`QueryLogItem`: `domain`, `time_millis`, `time_iso`, `device_id`, `dns_server_id`, `company_id`, `category_type`,
`dnssec`, `filtering_info {filtering_status, filtering_type, filter_id?, filter_rule?, blocked_service_id?,
filtering_category_id?}`, optional `asn`, `network`, `client_country`, `response_country`, `dns_request_type`
(e.g. `TypeA`), `dns_response_type` (`RcodeSuccess`, `RcodeNameError`, …), `dns_proto_type {value: int}` (int
value; meaning not documented [verify]). Status values: `UNKNOWN`, `NONE`, `REQUEST_BLOCKED`, `RESPONSE_BLOCKED`,
`REQUEST_ALLOWED`, `RESPONSE_ALLOWED`, `MODIFIED`. Reason values (`FilteringActionSource`): `FILTERS`,
`USER_FILTER`, `SAFEBROWSING`, `PARENTAL_SAFE_SEARCH`, `PARENTAL_YOUTUBE`, `PARENTAL_ADULT`,
`PARENTAL_BLOCKED_SERVICE`, `PARENTAL_FILTERING_CATEGORY`, `PARENTAL_SCHEDULE`, `NEWLY_REGISTERED_DOMAINS`,
`TYPOSQUATTING`, `HOMOGLYPH`. **Personal data:** client network, ASN and country are in every item: never log them.

**Authentication** (no `Authorization` header: `security: []`): `POST /oauth_token`, `POST /revoke_token`,
`GET /oauth_authorize` (§3.2).

### 3.4 Data shapes the app reads and writes

**`DNSServer`** `{id, name, default, devices_count, settings: DNSServerSettings, device_ids (deprecated)}`.

**`DNSServerSettings`** (response; all 13 fields required) → **`DNSServerSettingsUpdate`** (request; every field
optional, extra limits in brackets):

| Field | Shape | Meaning (spec) |
|---|---|---|
| `protection_enabled` | bool | master switch for the server |
| `safebrowsing_settings` | `{enabled, block_dangerous_domains, block_nrd, typosquatting_protection_enabled, homoglyph_protection_enabled, blocking_mode_settings}` | Security group; `enabled` controls the whole group (v1.5) |
| `filter_lists_settings` | `{enabled, filter_list: [{filter_id, enabled}]}` | blocklists |
| `user_rules_settings` | response `{enabled, rules[], rules_count}`; update `{enabled?, rules?: [string ≤ 1024]}` | custom rules (AdGuard syntax, e.g. `\|\|example.org^`, `@@\|\|example.org^`) |
| `parental_control_settings` | response `{enabled, block_adult_websites_enabled, engines_safe_search_enabled, youtube_safe_search_enabled, blocked_services: [{id, enabled}], screen_time_schedule}`; update adds **`blocked_filtering_categories: [{id ≤ 64, enabled}]`** | parental control. **The response has no `blocked_filtering_categories`**: the app cannot read which categories are blocked [verify: maybe in `blocked_services`] |
| `access_settings` | `{enabled, allowed_clients[], blocked_clients[], blocked_domain_rules[≤1024], block_known_scanners}` | who may use the server: IPs, CIDRs, ASNs; `allowed_clients` wins over `blocked_clients` |
| `blocking_mode_settings` | `{blocking_mode NONE/NULL_IP/REFUSED/NXDOMAIN/CUSTOM_IP, ipv4_blocking_address?, ipv6_blocking_address?}` | answer for blocked domains |
| `block_ttl_seconds` | int (update 0–3600) | TTL of blocked answers |
| `block_chrome_prefetch` | bool | Chrome private prefetch proxy |
| `block_firefox_canary` | bool | Firefox's DoH canary domain |
| `block_private_relay` | bool | iCloud Private Relay |
| `ip_log_enabled` | bool | log client IPs and domains |
| `auto_connect_devices_enabled` | bool | allow automatic device connection by link |

**Schedule** (`screen_time_schedule`, v1.17): `{daily_schedule: [{day_of_week MONDAY…SUNDAY, periods:
[{start {hours 0–23, minutes 0–59}, end}]}]}`. Periods are **inactivity (blocked) times**; up to **5 per day**;
boundaries inclusive, so adjacent periods count as overlapping and are rejected; `start ≤ end`; no period crosses
midnight; "all day" = one period 00:00–23:59; empty list = no schedule that day. Don't send the deprecated
`enabled`/`from_time`/`to_time`. A day disabled through the old `enabled` flag is returned with an empty list
while its periods stay stored; sending that day with an empty list deletes them.

**`Device`** `{id, name, device_type WINDOWS/ANDROID/MAC/IOS/LINUX/ROUTER/SMART_TV/GAME_CONSOLE/UNKNOWN,
dns_server_id, settings: DeviceSettings, dns_addresses: DNSAddresses}`; `auto_device` (v1.9 changelog) is **not**
in the v1.17.4 schema. `DNSAddresses`: `dns_over_tls_url` (e.g. `tls://b3e82cd1.adguard-dns.com`),
`dns_over_https_url`, `dns_over_quic_url`, `dns_over_https_with_auth_url` (null until DoH auth is on, v1.17.1),
`ip_addresses [{ip_address, type V4/V6}]`, `bootstrap_addresses[]`, and eight `adguard_*`/`adguard_vpn_*` links
(`adguard:add_dns_server?address=…` deep links into AdGuard's own apps).

**Android Private DNS hostname for a device.** AdGuard's Android guide says: enter
**`{Your_Device_ID}.d.adguard-dns.com`** ("Android devices only support DNS-over-TLS"). The spec's example
`dns_over_tls_url` is `tls://b3e82cd1.adguard-dns.com` (no `.d.`). **Rule:** derive the hostname from the device's
own `dns_over_tls_url` (strip `tls://`, validate with `PrivateDnsHostname.parse`), never build it from the id
[verify the real value with the test account].

**Limits** (`AccountLimits`): `devices`, `dns_servers`, `user_rules`, `access_rules` (= blocked clients + blocked
domain rules), `dedicated_ipv4`, `requests` (monthly queries? unit not stated [verify]). Going over → 400
`FIELD_REACHED_LIMIT` (rules) or 429 (devices, servers, IPs).

### 3.5 How the app changes a setting (write semantics)

- **Send only what changed**, nested: turning on NRD blocking = `PUT /oapi/v1/dns_servers/{id}/settings` with
  `{"safebrowsing_settings":{"block_nrd":true}}`. The update type has no required fields; "partial" is stated only
  for server/device PUT, **not** for settings [verify: send one field, read back all].
- **Lists inside settings** (`filter_list`, `blocked_services`, `blocked_filtering_categories`, `rules`,
  `allowed_clients`…): whether an update **replaces** the whole list or **merges** items by id is **not stated**
  [verify]. Until verified, the app does **read → change one item → send the complete list** for every list, so both
  meanings give the same result. Two editors at once can still overwrite each other: re-read after each write.
- Every write is followed by re-reading the settings (`GET …/settings`): the 200 answer has **no body**.
- A VIEWER (`AccessibleAccount.access_level`) sees settings read-only; no write request is sent.

### 3.6 Icons and privacy

- AdGuard sends icons only for web services (`icon_svg`, inline SVG text). It sends **no** domain or company icon
  URLs. AdGuard screens therefore **never** use `favicons.nextdns.io` (that would send AdGuard users' domains to
  NextDNS) and fetch no icons from anywhere: they show the existing `ListIcon.Text` letter badge, flags for countries
  and built-in icons for device types; web-service SVGs are drawn only if a tested, bounded parser can read them
  (plan, open decision D13), otherwise the letter badge.
- The only AdGuard host is `api.adguard-dns.io` (§1). Links to features that exist only on the website open in the
  browser: `https://adguard-dns.io/en/dashboard/` (API keys page: `…/user-settings/api-keys`).

### 3.7 Not in the API (website only)

Adding/removing **custom filter lists** (v2 only lists them), **linked IP** (the website gives a
`https://linkip.adguard-dns.com/linkip/{ServerID}/{UniqueKey}` URL; not in the API), API key management, account
members/invitations (error codes exist, endpoints don't), custom domains/certificates (error codes only), query log
export, a live query stream, reading back blocked parental categories (§3.4). DNS rewrites exist only as user-rule
syntax (`$dnsrewrite`) [unverified: AdGuard rule syntax docs]. The app links to the website for these, without a
WebView.

### 3.8 Changelog highlights (why some fields exist)

v1.0 CRUD, query log, filter lists, web services · v1.1 stats, device settings · v1.2/1.4 protocol types, blocking
mode · v1.5 safebrowsing group, `block_nrd` · v1.6 access settings, `ip_log_enabled`, `FIELD_REACHED_LIMIT` ·
v1.7 dedicated IPv4 · v1.8 DoH with auth · v1.9 auto-connect, 64-bit counters · v1.10 `block_chrome_prefetch` ·
v1.11 **API keys** · v1.12 safebrowsing blocking mode, typosquatting · v1.13 PKCE · v1.14 homoglyph · v1.15 **v2
paginated lists**, v1 lists deprecated · v1.16 `GET /user`, `GET /account/license` · v1.17 multi-period schedule ·
v1.17.1 DoH password endpoints, `doh_auth_enabled` · v1.17.2 **`/accounts`, `X-Account-Id`**, access levels ·
v1.17.3 `stats/filter_lists`, **v2 filter lists** · v1.17.4 `timespan`. The API changes about monthly: re-read the
changelog at the start of every AdGuard task and record the version here.

## 4. Concept mapping

How the same idea looks in each service, and how DNS Hub shows it (plan
`docs/superpowers/plans/2026-11-26-adguard-dns-integration.md`, §4).

| Concept | NextDNS | AdGuard DNS | DNS Hub |
|---|---|---|---|
| Credential | API key (or password → new key) | API key, or password (+2FA) → access + refresh token | one "Add account" flow, service chosen first |
| Team access | profile roles (`ProfileRole`) | `X-Account-Id` + `access_level` | both → "read-only" flag on the UI |
| Configuration unit | **profile** | **DNS server** | shared "profile" picker; label from the service ("Profile" / "DNS server") |
| What Private DNS points at | profile hostname `<device>-<profile>.dns.nextdns.io` | a **device**'s DoT hostname | "Use on this phone": NextDNS → profile; AdGuard → profile, then device (pick or create) |
| Protection master switch | none (Private DNS on/off only) | `protection_enabled` (server) and per device | AdGuard: switch on the profile header and on each device |
| Security | `security` page (threat feeds, NRD, typosquatting, …) | `safebrowsing_settings` | "Security" page from each service's registry |
| Blocklists | `privacy/blocklists` (add/remove from catalog) | `filter_lists_settings` (enable flags; catalog = v2 filter lists) | shared list screen, toggle per list |
| Native trackers, TLDs | `privacy/natives`, `security/tlds` | none | NextDNS only |
| Custom rules | denylist / allowlist (domains) | user rules (AdGuard syntax) | NextDNS: two domain lists. AdGuard: one "Rules" screen with "Block domain"/"Allow domain" helpers that write `\|\|d^` / `@@\|\|d^` |
| Rewrites | `/rewrites` | user rules `$dnsrewrite` | NextDNS only (AdGuard: later, via rules) |
| Parental | safe search, YouTube, services, categories, recreation time (= allowed time) | safe search, YouTube, adult sites, services, categories (write-only), schedule (= **blocked** time) | shared toggles and service list; two schedule editors with opposite wording |
| Access control | none | `access_settings` | AdGuard only |
| Blocking answer | `settings` (block page) | `blocking_mode_settings`, `block_ttl_seconds` | "Advanced" page per service |
| Devices | names inside the hostname, seen in analytics | device objects with own addresses and protection | AdGuard: "Devices" page; both: device filter in Stats/Logs |
| Stats | `analytics/*`, `;series` | `stats/*` | shared Stats tab: total card, chart, list cards; cards per service registry |
| Stats periods | 30m, 6h, 24h, 7d, 30d, 3M | 1h, 24h, 7d, 30d, 90d | shared period chips showing only the service's periods |
| Logs | `/logs` (cursor), status blocked/allowed/default/error, download | `/query_log` (pages), 7 statuses, 12 reasons, clear | shared Logs tab; per-service status filter; download NextDNS only |
| Account usage | none | `account/limits`, `account/license` | AdGuard: usage card on the account page |
| Setup on other devices | `/setup` (undocumented) | device `dns_addresses`, `.mobileconfig` | per service: copy/share addresses |
| Sharing | `/access` (undocumented) | not in the API | NextDNS only |
| Icons | `favicons.nextdns.io` | `icon_svg` for web services only | NextDNS screens only use favicons |
| Expired session | 401 / 403 `authRequired` | 401 → refresh once → expired | same handling, per account |

## 5. Open questions

1. AdGuard [verify with the test key, plan Slice 0]: free-account access; the real `dns_over_tls_url` (`.d.` or
   not); `stats/time` seconds vs milliseconds and bucket size; settings PUT partial, lists replaced or merged;
   `blocked_filtering_categories` read-back; query-log `pages` meaning; `requests` limit unit; locale header;
   `ACCESS_FORBIDDEN` for VIEWERs; `dns_proto_type` values.
2. AdGuard [needs a password test on a phone or by the owner]: the exact 2FA-required and wrong-code answers; what
   `revoke_token` really expects.
3. AdGuard: rate limits (not stated anywhere; watch for 429 `TOO_MANY_REQUESTS`).
4. NextDNS: how stable are the undocumented endpoints? Partial answer [src, git history]: `NextDnsCookieAuthApi.kt`
   (login) last changed 2026-07-08 (`322bced`) and `NextDnsApi.kt` 2026-08-16 (`979ae39`, additions). So there was
   no login change in ADNS for ~4.5 months up to 2026-11-23. That shows ADNS didn't need to change; it doesn't
   promise anything from NextDNS.
5. Both: what happens to a session/key when the user changes the password on the web?
