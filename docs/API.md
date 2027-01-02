# DNS service APIs: NextDNS and AdGuard DNS

Everything the app sends to a DNS service, in one place. Sources: NextDNS's public docs
(https://nextdns.github.io/api/), AdGuard's overview (https://adguard-dns.io/kb/private-dns/api/overview/) and
OpenAPI spec (https://api.adguard-dns.io/swagger/openapi.json, version 1.17.4) and changelog, **[live 2026-11-23]**, AdGuard re-read in full **[live 2026-11-26]** (§3) and
checked against the owner's real account plus the web dashboard's private API **[live 2026-11-28]** (§3.9,
`docs/adguard-dashboard-inventory.md`); ADNS's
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
| `api.adguard-dns.io` | AdGuard DNS API: official `/oapi/…` (§3.1–3.8) and the web dashboard's private `/api/v1/…` (§3.9, same token, same host) | `Authorization: ApiKey …` or `Bearer …` |
| `linkip.adguard-dns.com` | linking a home address to an AdGuard device, and its DDNS name (since Slice C6c, §3.9 "Linked IP and DDNS, measured"; allowed by the owner 2026-12-31, LI1). Only when the page "Linked IPv4 address" of a device is opened or used, with an e-mail/password sign-in | none; the token is in the URL path (treat the URL as secret), so no redirect is followed |
| `icons.adguard.org` | **never contacted.** Private-API responses carry icon URLs on this host (`…/icon?domain=<domain>`); loading them would send every shown domain to AdGuard's icon service. The app ignores these fields | — |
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
| `POST /profiles` | `createProfile`, `duplicateProfile` | duplicate = POST with the copied body. The website first takes out `security.googleSafeBrowsing`, `idnHomographs`, `typosquatting`, `dga`, `csam`, `tlds` and `parentalControl.recreation`; a new profile gets what its code names (`NextDnsCreateProfileRequestTest`) [live 2027-01-01, `main.ecee70a5.js`; not tried with an account] |
| `GET / PATCH / DELETE /profiles/{id}` | `getProfileDetail`, `renameProfile`, `deleteOrLeaveProfile` | DELETE on a shared profile = leave |
| `GET / PATCH /profiles/{id}/{page}` | `getPageSettings`, `patchPageSettings` | page ∈ `security`, `privacy`, `parentalControl`, `settings`; PATCH body = nested object of the changed path |
| `GET /profiles/{id}/{page}/{feat}` | `getActiveListItems` | arrays, e.g. `privacy/blocklists`, `privacy/natives`. `security/tlds` is gone from the website (2027-01-01); CSAM is `settings.csam` now, no longer under `security` |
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

### 2.5 What NextDNS's website calls and the app doesn't [bundle `main.ecee70a5.js`, read 2027-01-02]

Read from the public code, **nothing tried with an account**. Without a valid key each `accounts/@me…` address answers 403 `Forbidden` as plain text, not with the `authRequired` of §2.4: whether an API key is enough there, or only the website's cookie, isn't known.

| Call | For | In the app |
|---|---|---|
| `GET /accounts/@me/usage` → `{monthlyQueries}` | the month's requests: the website warns from 250,000, and above **300,000** "all features are temporarily disabled until next month", while NextDNS goes on answering | **missing:** Home says "Goooodbye ads" then too (AdGuard plan QQ1, step N1) |
| `GET /accounts/@me` | e-mail, subscription (a paid plan has no limit), prices | missing; N1 needs the subscription |
| `GET /profiles/{id}/logs/stream` (SSE) | the log that refreshes itself | missing, after the release |
| `GET /profiles/{id}/@getFingerprintInfo?fingerprint=` | the name of the profile the phone uses when it isn't the chosen one | only for profiles of the same account |
| `DELETE /account/apiKeys/{key}`, `POST /accounts/@logout` | delete a key, end the website's sign-in | missing: keys pile up (§2.3) |
| password, e-mail, 2FA, payment, business, affiliation, accepting an invitation | the account itself | website only |

This list comes from a search for addresses, not from a walk through the pages: N2 does that.

## 3. AdGuard DNS

Sources, all **[live 2026-11-26]** unless marked: the overview page
(https://adguard-dns.io/kb/private-dns/api/overview/); the OpenAPI spec **v1.17.4**
(https://api.adguard-dns.io/swagger/openapi.json, byte-identical to https://adguard-dns.io/api/swagger/openapi.json;
OpenAPI 3.0.1, 48 operations, 104 schemas); the changelog (https://adguard-dns.io/api/CHANGELOG.md, v1.0 2022-02-22
→ v1.17.4 2026-10-30). The reference and changelog **pages** are empty HTML shells filled in by JavaScript ("Loading
API reference…"): read the two files above instead. AdGuard's Android guide:
https://raw.githubusercontent.com/AdguardTeam/KnowledgeBaseDNS/master/docs/private-dns/connect-devices/mobile-and-desktop/android.md.
**[probe]** = an unauthenticated request we sent on 2026-11-26 (no account, no personal data). Until 2026-11-28 nothing here was tried
with a real account yet: rows marked **[verify]** need the owner's test API key (plan Slice 0).

**Update 2026-11-28 [live]:** the owner's account (free Starter plan) was read with an OAuth token from the password
grant (+2FA). Every read-only official operation answered 200 (raw answers kept in the session scratchpad only;
scrubbed copies are test fixtures). Facts confirmed or corrected that day carry **[live 2026-11-28]**; rows still
marked [verify] need a write test.

### 3.1 Basics

- Base URL `https://api.adguard-dns.io`; paths `/oapi/v1/…`, some lists `/oapi/v2/…`.
- **Two ways to authenticate**, both in the `Authorization` header (spec `securitySchemes`):
  `Authorization: ApiKey <key>` (key made by the user at https://adguard-dns.io/en/dashboard/user-settings/api-keys,
  since API v1.11, 2025-11-05) or `Authorization: Bearer <access_token>` (from `/oauth_token`, §3.2).
- `X-Account-Id` header (int32, optional, v1.17.2): which account to operate on. Omitted → the user's **own**
  account. `GET /oapi/v1/accounts` lists every account the login can reach (own + memberships). Each operation
  carries `x-required-account-access-level`: `VIEWER` (read), `ADMIN` (write), `OWNER` (only `account/license`).
- **API key vs Bearer** [live 2026-12-01]: every official GET tried works with an API key (`account/limits`,
  `account/license`, `accounts`, v1/v2 `dns_servers`, v2 `devices`, `query_log`, `stats/*`, `web_services`,
  `parental_control_categories`, `dedicated_addresses/ipv4`), but `GET /oapi/v1/user` returns **`{"email": null}`**
  with a key (the e-mail only with a Bearer token); `GET /oapi/v1/accounts[].owner_email` has it for both
  (own account: `access_level` `OWNER`, `account_type` `HOME`). `GET /oapi/v2/dns_servers` returns
  **`device_ids: []`** while v1 lists the ids; `devices_count` is right in both.
- Responses: JSON. Some list endpoints declare `*/*` instead of `application/json` (v1 lists, reference data); parse
  them as JSON anyway.
- **No authentication** = 401 with an **empty body** and
  `www-authenticate: Bearer resource_metadata="https://api.adguard-dns.io/.well-known/oauth-protected-resource"`
  [probe]; that URL answers 404 [probe]. A wrong API key → the same empty 401 [probe]. So a 401 never has a body to
  parse. An invalid/old **Bearer** token → 401, empty body, `www-authenticate: Bearer error="invalid_token", …`
  [live 2026-11-28]; the private API answers the same empty 401.
- **Three error body shapes exist** [live 2026-11-28], so the parser must accept all and fall back to "unknown":
  1. `ErrorResponse` (below) for validation errors;
  2. **404** for an unknown id: `{"message":"Not Found","status":"404"}`;
  3. **400** for a bad query parameter (e.g. `timespan=BOGUS`): `{"success":false,"error":"Invalid request parameter"}`.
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
- **No 403 is documented, but it exists:** an `X-Account-Id` the login can't reach → **403 with an empty body**, on
  the official and the private API [live 2026-11-28]. A VIEWER writing probably gets 403 or `ACCESS_FORBIDDEN`
  [verify with a team account].
- Licences (`LicenseInfo`): `license_type` `STARTER`/`PERSONAL`/`TEAM`/`ENTERPRISE`, `status`
  `VALID`/`EXPIRED`/`BLOCKED`, `expiration_date`. **A free account may use the API**: the owner's `STARTER`
  account (`status VALID`, `expiration_date null`) got 200 on every read [live 2026-11-28].
- Localisation: `/oapi/v2/filter_lists` "INTERNAL filters are localized according to the request locale": the header
  is **`Accept-Language`** (`de` → "AdGuard DNS-Filter" and a German description) [live 2026-11-28].
- v1 lists that the spec declares as `*/*` are served as `application/json;charset=utf-8` [live 2026-11-28].
- Pagination, three shapes (all cursor-based):
  1. **v2 lists** (`/v2/devices`, `/v2/dns_servers`) and **stats lists** (countries, domains, devices, companies,
     companies/detailed): query `limit` (1–1000, default 10) + `cursor`; response `navigation {next?, prev?}`, each
     `{page_cursor, page_number}`. Next page = `navigation.next.page_cursor`; none = last page. "Filtering
     parameters, if specified for the initial request, must be provided on each page request as well."
  2. **Query log**: `limit` (≤ 1000, default 20) + `cursor`; response `pages: [{current, page_cursor, page_number}]`.
     Next page = the entry after the one with `current: true` [live 2026-11-28: 829 entries, `limit=100` → 9 pages
     numbered 1–9, page 1 `current: true`]. The cursor is readable text `<fromMillis>:<toMillis>:<page>:<limit>:<total>`
     (e.g. `…:2:100:829`); treat it as opaque anyway.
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
| **Password** | `POST /oapi/v1/oauth_token`, `application/x-www-form-urlencoded`: `grant_type=password`, `username` (e-mail), `password`, `mfa_token` (only if 2FA is on). **No `client_id` needed:** without one the server checks the credentials [probe] | 200 `AccessTokenResponse {access_token, token_type: "bearer", refresh_token, expires_in}`; real `expires_in` = **604,799 s (7 days)** [live 2026-11-28] (the overview's example says ≈ 30 days) |
| Wrong password | same | **401** `{"error":"unauthorized","error_code":"bad_credentials","error_description":"Sorry, unrecognized username or password"}` [probe] |
| Missing field | same | **400** `ErrorResponse` (`fields[].field` = `username`) [probe] |
| 2FA needed | same, without `mfa_token` | **401** `{"error":"unauthorized","error_code":"2fa_required","error_description":"2FA is required"}` [live 2026-11-28]. Then the same request **with** `mfa_token=<6 digits>` → 200 [live 2026-11-28] |
| Wrong 2FA code | same, with `mfa_token` | not documented. **Not measurable here [live 2026-11-28]:** shortly after a successful 2FA sign-in from the same IP, a grant with the fake code `000000` **succeeded** (and the website skipped 2FA too): AdGuard appears to trust a recently verified client for a while. Classify every other 401 `error_code` as "invalid code" only when a code was sent |
| **Refresh** | `POST /oapi/v1/oauth_token`: `grant_type=refresh_token`, `refresh_token` | 200 new `access_token`, the **same** `refresh_token`, `expires_in` 604,799 [live 2026-11-28]. **The previous access token stops working at once** (next request with it → 401) [live 2026-11-28]: requests already in flight with the old token fail, so the authenticator must retry them with the newer stored token instead of refreshing again |
| Bad refresh token | same | **401** `{"error":"invalid_grant","error_code":null,"error_description":"Invalid refresh token"}` [probe] → account expired |
| **Sign out** | `POST /oapi/v1/revoke_token?refresh_token=<token>` (spec form) | **200, empty body; afterwards that pair's access token → 401 and its refresh token → `invalid_grant`; other token pairs of the same login keep working** [live 2026-11-28]. A fake token also gets 200 [probe], so the answer itself proves nothing; local deletion happens regardless |
| Auth code + PKCE, Implicit | `GET /oapi/v1/oauth_authorize` | need a `client_id` from b2b@adguard.com: **not for us** (would also need a browser redirect back to the app) |

**Rules for our implementation**
- API key and password both reach the same end state: an account with a credential in the encrypted store.
  An API key **cannot be revoked by the app** (no endpoint): sign-out text says "revoke it in the AdGuard dashboard".
- Google/Apple sign-in accounts have no password: they must use an API key. (The website sign-in at
  `auth.adguardaccount.com` also offers Facebook and a one-time e-mail code [site 2026-11-28]; none of these are
  OAuth grants the app can use.)
- The same Bearer token works on the private `/api/v1/` (§3.9) [live 2026-11-28]. An **API key** does not: the
  private API answers it with 401 [live 2026-12-01, screens design F-B], so private-API features need a password
  sign-in and API-key accounts get the official features only (screens design §4.3).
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
| `DELETE /oapi/v1/dns_servers/{id}` | ADMIN | — | 200; 404. "All devices … moved to the default DNS server. Deleting the default DNS server is forbidden." **Not true for devices added by a link: they are deleted** (§3.5 "Servers, measured") | v1: delete (never for `default`), after the app moved the devices |
| `GET /oapi/v1/dns_servers/{id}/settings` | VIEWER | — | `DNSServerSettings` (13 fields, §3.4) | v1: settings screens |
| `PUT /oapi/v1/dns_servers/{id}/settings` | ADMIN | `DNSServerSettingsUpdate` (all optional) | 200 empty; 400; 404 | v1: every toggle (send only the changed part, §3.5) |

**Devices** (one per phone/computer; each has its own DNS addresses)

| Method + path | Lvl | Request | Response | Use |
|---|---|---|---|---|
| `GET /oapi/v2/devices` | VIEWER | `limit`, `cursor`, `dns_servers[]`, `devices[]`, `search` | `DevicesResponse {items: [Device], navigation}` | v1 |
| `GET /oapi/v1/devices` | VIEWER | — | `[Device]` | **no**: deprecated |
| `POST /oapi/v1/devices` | ADMIN | `DeviceCreate {name 1–64, device_type, dns_server_id}` | `Device`; 400; 429 limit | v1: "add this phone" |
| `GET /oapi/v1/devices/{id}` | VIEWER | — | `Device`; 404 `{"message":"Not Found","status":"404"}` [live 2026-12-15] | v1: device page (`deviceDetail`) |
| `PUT /oapi/v1/devices/{id}` | ADMIN | `DeviceUpdate {name?, device_type?, dns_server_id?}` ("only the specified fields") | 200 **empty body**; 400 `FIELD_WRONG_VALUE` on `name` over 64; 404 **empty** for a missing device or `dns_server_id` [live 2026-12-15]. **A blank `name` is accepted and stored as `""`** [live 2026-12-15]: the app checks names itself | v1: rename, type, move (`changeDevice`) |
| `DELETE /oapi/v1/devices/{id}` | ADMIN | — | 200 empty; a second delete → 404 empty [live 2026-12-15] | v1: Remove device (`removeDevice`) |
| `GET /oapi/v1/devices/{id}/settings` | VIEWER | — | `DeviceSettings {protection_enabled, detect_doh_auth_only, doh_auth_enabled}` | v1 |
| `PUT /oapi/v1/devices/{id}/settings` | ADMIN | `DeviceSettingsUpdate {protection_enabled?, detect_doh_auth_only?}` | 200 empty body, a re-read shows the change [live 2026-12-15]; 400 (auth-only without a DoH password → 400, v1.17.1); 404 empty | v1: per-device protection switch (`setDeviceProtection`) |
| `POST /oapi/v1/devices/{id}/doh_password` | ADMIN | — | 200 empty ("refetch the device to obtain the authenticated address"); 400 for a device added by a link; 404 | 8.9 (§3.5 "DNS-over-HTTPS with a password, measured"; Android's Private DNS can't use it) |
| `DELETE /oapi/v1/devices/{id}/doh_password` | ADMIN | — | 200 empty, also without a password; 404 | 8.9 |
| `PUT /oapi/v1/devices/{id}/doh_password/reset` | ADMIN | — | 200 empty; 400 without a password; 404 | 8.9 |
| `GET /oapi/v1/devices/{id}/doh.mobileconfig`, `…/dot.mobileconfig` | VIEWER | `exclude_wifi_networks[]`, `exclude_domain[]` | file (Apple profile); 414 above about 7,300 characters of address [live 2027-01-01] | `appleProfile` (§3.5 "Apple profile, measured") |
| `GET /oapi/v1/devices/{id}/dedicated_addresses` | VIEWER | — | `DedicatedIps {ipv4[], ipv6[], ipv4_limit}`; Starter [live 2026-12-15]: `ipv4: []`, **two per-device IPv6**, `ipv4_limit {used: 0, limit: 2}` (the account's own `dedicated_ipv4` limit is 0) | v1: device page "Plain DNS server addresses" (`dedicatedAddresses`) |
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
| `GET /oapi/v1/web_services` | — | `[WebService {id, name, icon_svg}]`: 141, the same ids as `blocked_services`, **no group** [live 2026-12-19]; the private `GET /api/v1/dns_servers/settings/web_services` adds `group_name` (the website's 12 chips, which only filter: tapping one writes nothing [site 2026-12-19]) | v1: blocked services list (icons: §3.6) |
| `GET /oapi/v1/parental_control_categories` | — | `[ParentalControlFilteringCategory {id}]` (ids only, e.g. `adult`, `gambling`; **no names**) | v1: categories, labels are our strings with an id fallback |

**Statistics** (all VIEWER; filters `dns_servers[]`, `devices[]`, `countries[]`; time window §3.1; 400 on bad input)

| Path | Response | Paginated | Use |
|---|---|---|---|
| `/oapi/v1/stats/time` | `TimeQueriesStatsList {stats: [{time_millis, value: QueriesStats}]}` | no | v1: chart + totals (sum of points). `time_millis` is **milliseconds** (the spec example looks like seconds); buckets: `LAST_HOUR_24` → 25 hourly points, `LAST_DAYS_30` → 31 daily points; the points sum to the website's total (164 / 829) [live 2026-11-28]. `value` also has `companies` |
| `/oapi/v1/stats/domains` | `{stats: [{domain, value}], navigation}` | yes | v1: "Top domains" (sorted by **queries**; there is no "top blocked domains" endpoint) |
| `/oapi/v1/stats/companies` | `{stats: [{company_name, value}], navigation}` | yes | v1: "Top companies"; **leaves out companies without a name** [live 2026-12-24] |
| `/oapi/v1/stats/companies/detailed` | `{stats: [{company_name, domains_count, top_queries_domain, top_blocked_domain?, value}], navigation}` | yes | v1: company detail sheet |
| `/oapi/v1/stats/devices` | `{stats: [{device_id, last_activity_time_millis?, value}], navigation}` | yes | v1: "Devices" card (names from the device list); **device last activity** with `timespan=LAST_DAYS_90&dns_servers=<id>` (`deviceLastActivity`; a device without requests in the window sends `null`) [live 2026-12-15] |
| `/oapi/v1/stats/countries` | `{stats: [{country, value}], navigation}` | yes | v1: "Countries" card (flags as today) |
| `/oapi/v1/stats/categories` | `{stats: [{category_type ADS/TRACKERS/SOCIAL_MEDIA/CDN/OTHERS, queries}]}` | no | v1: "Categories" percentage card |
| `/oapi/v1/stats/filter_lists` | `{stats: [{filter_id, blocked}]}` | no | v1: "Blocked by filter list" (names from v2 filter lists) |
| `/oapi/v1/stats/blocked_parental_categories` | `{stats: [{category, blocked}]}` | no | v1 (shown only when parental control is on) |

`QueriesStats {queries, blocked, companies}` (`queries`, `blocked` are 64-bit since v1.9: use `Long`).

**Statistics, measured** [live 2026-12-23, 17,032 requests of 90 days, official calls and the website's `stats/general`]
- **Same numbers in both**, and in the log: a device's 932 requests of 7 days are 932 log rows. Exception **`LAST_HOUR_1`**: `stats/general` has 61
  one-minute points (11 requests), every official call counts whole clock hours from the start of the one before (2 points, 20 requests).
- **Points:** 24 h → 25 hours, 7 / 30 / 90 days → 8 / 31 / 91 days; the first one is cut at the period's start. A day starts at midnight in the
  **account's** time zone (`account/settings.timezone`), not in UTC or the phone's.
- **`stats/general`** needs `timespan` (no exact bounds: 400) and sends the first five rows of each list, `company_id` and `company_name`, clients as
  `{asn, country, network, value}`, `queries_encrypted_stats {queries, queries_encrypted, queries_encrypted_percent}`, blocklists and parental categories as
  `{filter_id | category, blocked, share}` (the category's shape from the website's code, not seen live). Official company rows have **no id**.
- **Filters** take several values, repeated or comma-separated. Unknown server, device or country → zeros; an unknown parameter or an empty value is ignored.
  **`countries=UNKNOWN_COUNTRY` alone is wrong in `stats/general`** (6,729 of 7,494 requests instead of 435); right with a second country and in the official calls.
  The app therefore sends a code no country has along: `countries=UNKNOWN_COUNTRY&countries=ZZ` → 435 [run 2026-12-23].
- **The website's fifth country can be too low:** 222 for `IN` where the official call and a filter by `IN` say 293. The app shows what the website shows.
- **Percent:** `queries_percent` is rounded to two decimals already (23.498 → 23.5), the website rounds again (24 %). The app rounds once (23 %).
- **Statistics switched off:** `account/settings.statistics_settings.retention` = `NONE` deletes all but the running hour, which goes on counting; `query_log_enabled: false` stops the counting (§3.9 "Account settings, measured").
- **From a number to the log:** the same filters and period give the same count for types, companies (by id), countries, clients (`search=AS<number>`) and blocked, in
  both logs. A domain (`search`) can give more: the log also finds longer names that contain it.
- **Home, measured** [live 2026-12-24, both servers and the account, five periods]:
  - **Numbers per server and device need no private call:** official `stats/devices` (all devices, paged) added up by the server in `v2/devices` = official
    `stats/time?dns_servers=<id>` = private `dashboard/dns_servers`, from 24 hours on. That private answer is 22 KB for two servers (the complete settings of each) and
    carries `dns_over_https_with_auth_url` and bind links: not used.
  - **Except in `LAST_HOUR_1`** (corrected the same day with traffic between one and two hours old): the website's calls count sixty minutes, official ones whole clock
    hours: account 44 beside servers of 26 + 20. Home reads both officially for that period, so they add up.
  - **The account's switch is invisible officially.** After `PUT /api/v1/account/settings {"protection_enabled": false}` (200, partial: nothing else changed), `v2/dns_servers`,
    `v2/devices` and the private `dashboard/dns_servers` still say `protection_enabled: true`; only `GET /api/v1/account/settings` says `false`. The website warns
    then: "No devices are protected — protection is disabled globally".
  - **The website's change** compares blocked with blocked and companies with companies, never requests: `round(|now − before| / before × 100)`; nothing when
    either is 0 or both are equal [bundle; 175 after 163 → "+ 7 %"]. Its warning about this device knows account and device off, not server off [bundle].
  - `stats/dashboard` has the companies of the whole period (`combined_stats.overall.companies`, 26); the official points can't be added up for it (a company counts at
    every point).
  - `account/limits.requests.used` (14,527) = the statistics since 1 December (14,453) + 74, requests of deleted devices included. **It counts by calendar month** [live 2027-01-01, 05:15 UTC: 156, after 76,798 on 31 December, 14:20 UTC; not documented]. Not in the account's
    time zone: there (UTC+6) 349 requests had been counted since midnight, since midnight UTC 139 (158 in the limit at that moment). The website calls the month used up from 100 % on, says that nothing is filtered then, and starts it again on the first of the next month on every plan; "no limit" is `-1` there, which the app's mapper makes 0 [bundle 2027-01-01]. Home says all this since 2027-01-01 (W1).
- **Protection switches, measured** [live 2026-12-24, temporary devices on both servers, DNS over HTTPS]:
  - Writes: account `PUT /api/v1/account/settings` (private only), server `PUT /oapi/v1/dns_servers/{id}/settings`, device `PUT /oapi/v1/devices/{id}/settings`, each with only
    `{"protection_enabled": …}`: 200, and a read right after shows the new value.
  - **DNS answers follow later:** off after 8 to 12 (account), 15 (server) and 5 s (device), on after up to 15, 14 and 4 s; one or two measurements each. A new device was filtered only after 10–16 s.
  - **A 200 proves nothing:** `{}` and `{"protection_enabled": null}` → 200, nothing changed; `"x"` → 400 with an empty body.
  - With the account off, a server's switch is still saved. The website dims it, warns "Protection is disabled. This change won't affect system operation" and still writes "Protection is
    enabled" beside it. It asks before none of the switches, and offers "Enable protection" for account and device [live, bundle].
- **Companies and destinations, measured** [live 2026-12-24, 18,689 requests of 90 days, both sources]:
  - **All rows fit in one answer:** `limit` goes to 1000 (1001 → 400); 316 companies are 105 KB (private `stats/companies`) or 50 KB (official `companies/detailed`), about 1 s. Same rows and numbers in both; only
    the "top requested domain" differs when two are equally frequent. Both add up to the total.
  - **Without a name:** 269 of the 316. Private: `company_id` is the site (`signal.org`), `company_name` null. `companies/detailed`: name null and no id; the registrable part of `top_queries_domain` is that site for 264
    of 269. **Official `stats/companies` and `stats/general` leave them out**: 820 of a day's 1,737 requests are in the list, the third and fourth biggest missing.
  - **Private `stats/companies`:** `sort` = `QUERIES` (default) or `BLOCKED` (ties by requests), another value → 400. Next page: the entry after `current` in `pages`; its cursor keeps the period. `top_queries_stats` and
    `top_blocked_stats` (one company each with its request types) come with every page, `null` without data; they **skip companies without a name**, so they can contradict the list (Google, 5 blocked, above `tiktok.com`, 10) [run 2026-12-24]. `countries=UNKNOWN_COUNTRY` alone is wrong here too (17,488 instead of 1,925; right with `ZZ`).
  - **`stats/general`'s five destinations aren't exact** (why is unknown): Singapore 3,539 instead of 3,613, and `BD` (478) instead of `IN` (553). The official `stats/countries` adds up to the total.
  - **`stats/traffic_geo` is incomplete:** 12,262 of 18,689 requests, at most ten destinations per client country, never "Unknown destination" or "Not applicable"; three companies per destination. Not used.
  - **`countries_filter/selector`** ignores the server filter and has no blocked numbers; for `LAST_HOUR_1` it answered with 1,517 requests while the hour had 9.
  - **`LAST_HOUR_1`:** private companies 9 and official `stats/companies` 8 (sixty minutes); `companies/detailed`, `countries`, `time`, `domains`, `devices`, `categories` 69 (whole clock hours). Exact bounds don't
    help: AdGuard widens them to whole hours. The log filtered from that full hour on has exactly as many requests (87 and 136, both logs) [run 2026-12-24].
  - **Official `stats/domains`** gives 50 rows at most, whatever the `limit`, and no next page.
  - **The website:** opens Companies with blocked first; the link of a company without a name opens the whole log (1,720 instead of 88 requests); a country on the map opens a dialog with its companies, requests, blocked.
- **Previous period:** only `stats/dashboard` has it (`prev_overall_stats`; `null` in `stats/general`), and that call **ignores `dns_servers` and `devices`**. The
  official `stats/time` with exact bounds doesn't give the same number (buckets cut at day borders).

**Query log**

| Method + path | Lvl | Request | Response | Use |
|---|---|---|---|---|
| `GET /oapi/v1/query_log` | VIEWER | time window; `dns_servers[]`, `devices[]`, `countries[]`, `companies[]`, `statuses[]` (`FilteringActionStatus`), `categories[]` (`CategoryType`), `search` (domain), `limit`, `cursor` | `QueryLogResponse {items: [QueryLogItem], pages}` | v1 |
| `DELETE /oapi/v1/query_log` | ADMIN | — | **202** "cleared" (whole account, all servers) | v1 with a destructive confirmation |

`QueryLogItem`: `domain`, `time_millis`, `time_iso`, `device_id`, `dns_server_id`, `company_id`, `category_type`,
`dnssec`, `filtering_info {filtering_status, filtering_type, filter_id?, filter_rule?, blocked_service_id?,
filtering_category_id?}`, optional `asn`, `network`, `client_country`, `response_country`, `dns_request_type`
(spec e.g. `TypeA`; **real: `A`, `AAAA`, `HTTPS`** [live 2026-11-28]), `dns_response_type` (`RcodeSuccess`,
`RcodeNameError`, …), `dns_proto_type` (spec `{value: int}`; **real: a plain string `"DOH"`** [live 2026-11-28]; the
website's enum is `DOH DOT DOQ PLAIN_UDP PLAIN_TCP DNSCRYPT_UDP DNSCRYPT_TCP` [bundle]). Parse both fields as
strings and map unknown values to "other". `time_millis` is **milliseconds** [live 2026-11-28]. Status values: `UNKNOWN`, `NONE`, `REQUEST_BLOCKED`, `RESPONSE_BLOCKED`,
`REQUEST_ALLOWED`, `RESPONSE_ALLOWED`, `MODIFIED`. Reason values (`FilteringActionSource`): `FILTERS`,
`USER_FILTER`, `SAFEBROWSING`, `PARENTAL_SAFE_SEARCH`, `PARENTAL_YOUTUBE`, `PARENTAL_ADULT`,
`PARENTAL_BLOCKED_SERVICE`, `PARENTAL_FILTERING_CATEGORY`, `PARENTAL_SCHEDULE`, `NEWLY_REGISTERED_DOMAINS`,
`TYPOSQUATTING`, `HOMOGLYPH`. **Personal data:** client network, ASN and country are in every item: never log them.

**Query log, measured [live 2026-12-23]** (16,100 rows; a throwaway server with one request per reason):
- Newest first. A request appears about 2–5 s after it was made. `limit=100` takes about 1 s (61 KB before compression).
- `pages` is a **sliding window** (at first pages 1–11, on page 12 pages 2–…): the next page is the entry after
  `current: true`, which walked all 17 pages of 1,000. No rows → `pages: []`. A cursor **alone** → 400 "Missing request
  parameter": send `timespan` and the filters with it. A bad cursor → 400 `BAD_REQUEST` "Invalid cursor"; a page number
  past the end → 200 without rows. The window's end is fixed by the first request (it is in the cursor).
- Exact duplicates exist (187 rows with the same device, domain, type, millisecond and result): no field is a unique id.
- An unknown `dns_servers` id → 200 without rows, not 404. `search`: part of the name, case and outer spaces ignored, no
  wildcards.
- **Reasons seen:** blocklist → `REQUEST_BLOCKED`/`FILTERS` + `filter_id` + `filter_rule` (`REQUEST_ALLOWED` for a list's
  exception); own rule → `USER_FILTER` + `filter_rule` (`REQUEST_BLOCKED`, `REQUEST_ALLOWED`; `$dnsrewrite` → `MODIFIED`
  **without** the rule); blocked service → `REQUEST_BLOCKED`/`PARENTAL_BLOCKED_SERVICE` + `blocked_service_id`; adult site →
  **`MODIFIED`**/`PARENTAL_ADULT`; safe search, YouTube → `MODIFIED`/`PARENTAL_SAFE_SEARCH`, `PARENTAL_YOUTUBE` (for these
  three `filter_rule` is just the domain). Not seen: security, new domains, typosquatting, homoglyph, category, schedule.
- `dns_response_type` is `RcodeSuccess` for blocked rows too; `RcodeNameError` = the name doesn't exist.
- International names are logged in **Unicode** (`еріс.com`, Cyrillic). `company_id` is an id (`google`) or just the domain;
  the display name, the client IP and a `unique_id` exist only in the private `query_log/scrollable`.
- **The log follows the device:** after a device was moved to another server, its old rows were listed under the new server and none under the
  old one; after a device was deleted, its rows were gone (checked 2 s later).
- **The website's own log, `GET /api/v1/query_log/scrollable` [live-private 2026-12-23]:** no period needed; `limit` ≤ 1000 (more →
  400); 100 rows take about 1 s (105 KB before compression). Older rows: `older_data_cursor` while `has_older_data`. Every row has a
  `unique_id` (16,100 of 16,100 different). Rows made since: `…/scrollable/update?cursor=<newer_data_cursor>`. Lists may be repeated
  or comma-separated. Adds `company_name` (null for about 20 %), names of device and server, `ip_address` and `client_city` (null
  unless "Log IP addresses" is on). `search=xn--…` finds nothing: names are searched in Unicode.
- **Both logs compared [live 2026-12-23]:** the newest 1,000 rows of a server are the same in every shared field; only requests of the
  same millisecond may come in another order. The app's own code (`logPage`) read both, page by page and filtered.
- **Query log, filters [live 2026-12-23, row counts of both logs compared for 25 filters: equal]:** `statuses`, `categories` (`ADS` …),
  `countries`, `companies`, `devices`, `dns_servers` take several values (repeated or comma-separated) and combine. Differences and traps:
  `parental_filtering_categories` works only in `scrollable`; the **official log ignores it and returns everything**. A company AdGuard has no name
  for (`proton.me`), or an unknown id, is **ignored by both** (everything comes back). An unknown country or device → no rows; an unknown status or
  category type → 400. The official log needs both `time_from_millis` and `time_to_millis` (0 is accepted as the start), `scrollable` takes one;
  start after end → 400 / no rows. Countries: `QN` = no destination; unknown is `""` in rows and `stats/countries` but `UNKNOWN_COUNTRY` in the filter.
- **`query_log/scrollable/update`:** `cursor` = `newer_data_cursor` plus the same filters (no period) → `{items, newer_data_cursor, has_newer_data}`,
  items newest first. More than `limit` new rows: the **oldest** ones first, then ask again. Complete for gaps up to 90 minutes, **empty for a gap
  of two days** (the limit in between wasn't measured). A page read with `time_to_millis` has no `newer_data_cursor`.
- **Choices for the filters:** `stats/{countries,companies,devices,dns_servers}_filter/selector`, `stats/categories_filter` (private; companies:
  1.28 MB, all 2,811 known ones). Lighter: official `stats/countries`, `stats/categories`; private `stats/companies?timespan&dns_servers&sort=QUERIES&limit`
  (needs `timespan`, ids and names, only companies that occur; `company_name` null for the unnamed).
- Whether logging is on and for how long is readable only privately: `GET /api/v1/account/settings` →
  `query_log_settings {query_log_enabled, retention: "DAYS_90"}`.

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
| `parental_control_settings` | response `{enabled, block_adult_websites_enabled, engines_safe_search_enabled, youtube_safe_search_enabled, blocked_services: [{id, enabled}], screen_time_schedule}`; update adds **`blocked_filtering_categories: [{id ≤ 64, enabled}]`** | parental control. **The official response has no `blocked_filtering_categories`** [live 2026-11-28]; the private `GET /api/v1/dns_servers/{id}/settings/parental` has it (25 `{id, enabled}`) plus `blocked_groups` (12 `{group_name, enabled}`) (§3.9) |
| `access_settings` | `{enabled, allowed_clients[], blocked_clients[], blocked_domain_rules[≤1024], block_known_scanners}` | who may use the server: IPs, CIDRs, ASNs; `allowed_clients` are exceptions to `blocked_clients`, not an allow-list, and not to `blocked_domain_rules` (§3.5) |
| `blocking_mode_settings` | `{blocking_mode NONE/NULL_IP/REFUSED/NXDOMAIN/CUSTOM_IP, ipv4_blocking_address?, ipv6_blocking_address?}` | answer for blocked domains |
| `block_ttl_seconds` | int (update 0–3600) | TTL of blocked answers |
| `block_chrome_prefetch` | bool | Chrome private prefetch proxy |
| `block_firefox_canary` | bool | Firefox's DoH canary domain |
| `block_private_relay` | bool | iCloud Private Relay |
| `ip_log_enabled` | bool | log client IPs and domains |
| `auto_connect_devices_enabled` | bool | allow automatic device connection by link |

**Schedule** (`screen_time_schedule`, v1.17): `{daily_schedule: [{day_of_week MONDAY…SUNDAY, periods:
[{start {hours 0–23, minutes 0–59}, end}]}]}`. Periods are times when **parental control is inactive (paused)**:
the website calls the editor "Pause schedule — Set when to pause Parental control", buttons "Add pause"/"Edit pause"
[site 2026-11-28] (corrected; this row said "blocked times" until 2026-11-28). Up to **5 per day**;
boundaries inclusive, so adjacent periods count as overlapping and are rejected; `start ≤ end`; no period crosses
midnight; "all day" = one period 00:00–23:59; empty list = no schedule that day. Don't send the deprecated
`enabled`/`from_time`/`to_time`. A day disabled through the old `enabled` flag is returned with an empty list
while its periods stay stored; sending that day with an empty list deletes them.
**[live 2026-12-19, throwaway server, deleted afterwards]:** `daily_schedule` is **replaced** by what is sent (writing
only Tuesday deleted Monday), so it is written like every list: fresh read, complete list (AdGuard plan §0.13 K1).
Days without pauses are not returned (not 7 entries); a day sent with `periods: []` is dropped; **a day sent twice
keeps only its first entry, answered 200** (never send one twice); 6 periods → 400 `FIELD_REACHED_LIMIT` on
`…daily_schedule[0].periods` ("Reached maximum number of periods per day: 5"); `end.hours: 24` → 400
`FIELD_WRONG_VALUE`; **`start == end` is accepted** (05:00–05:00 stored, and the website shows it). Each returned day
also carries `enabled: true` and `from_time`/`to_time` = its first period. A write of only
`parental_control_settings.enabled` kept the schedule. **Website [bundle and site 2026-12-19]:** writes one day at a
time through the private `PUT /api/v1/dns_servers/{id}/settings/parental/schedule/{DAY} {periods}` (and `DELETE` the
same path); a pause with End ≤ Start "goes into the next day" and is saved as two periods (`start`–23:59 on the day,
00:00–`end` on the next) with two separate PUTs; End 00:00 is not selectable; overlap is inclusive and checked against
the day and the next day (the website's code also looks at the previous day, which matters only for stored
pauses with start = end); All day = 00:00–23:59 and replaces the day's pauses; hours
0–23, minutes 0–59 in 1-minute steps.
**The app's own bodies [live 2026-12-19, second throwaway server, deleted; token revoked and checked 401]:** the
Slice 8.7 writes exactly as the tests pin them all answered 200 and read back as sent: a pause across midnight as one
write of `MONDAY 00:00–07:00` + `SUNDAY 22:00–23:59`; `parental_control_settings.enabled` alone (schedule kept); the
complete 141-entry `blocked_services` with one entry switched (schedule kept); All day on Monday with Sunday kept;
`daily_schedule: []` (every pause gone, services kept).

**`Device`** `{id, name, device_type WINDOWS/ANDROID/MAC/IOS/LINUX/ROUTER/SMART_TV/GAME_CONSOLE/UNKNOWN,
dns_server_id, settings: DeviceSettings, dns_addresses: DNSAddresses}`; `auto_device` (v1.9 changelog) is **not**
in the v1.17.4 schema. `DNSAddresses`: `dns_over_tls_url` (e.g. `tls://b3e82cd1.adguard-dns.com`),
`dns_over_https_url`, `dns_over_quic_url`, `dns_over_https_with_auth_url` (null until DoH auth is on, v1.17.1),
`ip_addresses [{ip_address, type V4/V6}]`, `bootstrap_addresses[]`, and eight `adguard_*`/`adguard_vpn_*` links
(`adguard:add_dns_server?address=…` deep links into AdGuard's own apps).
**[live 2026-12-15]:** `ip_addresses` are AdGuard's **shared** public resolvers (the same two IPv4 and two IPv6 for
every device of the account); on the website they appear only under "Linked IPv4 address", i.e. they recognise a
device only after IP linking (private API). A device's **own** plain addresses come from
`devices/{id}/dedicated_addresses`. A new device starts with `doh_auth_enabled: false`. The app keeps only plain
`tls://`, `https://`, `quic://` addresses without a login inside (`deviceDetail`); the DoH-with-auth address and the
deep links are never read (AG-21).

**Android Private DNS hostname for a device.** AdGuard's Android guide says: enter
**`{Your_Device_ID}.d.adguard-dns.com`** ("Android devices only support DNS-over-TLS"). The spec's example
`dns_over_tls_url` is `tls://b3e82cd1.adguard-dns.com` (no `.d.`). **Rule:** derive the hostname from the device's
own `dns_over_tls_url` (strip `tls://`, validate with `PrivateDnsHostname.parse`), never build it from the id.
**Real value [live 2026-11-28]:** `tls://<8-hex id>.d.adguard-dns.com` (with `.d.`, as the Android guide says),
DoH `https://d.adguard-dns.com/dns-query/<id>`, DoQ `quic://<id>.d.adguard-dns.com`.
**`dns_over_https_with_auth_url` contains a password** (`https://<id>:<password>@d.adguard-dns.com/dns-query`), and
so do its `adguard_*_with_auth_url` twins [live 2026-11-28]: treat these fields as secrets (never log, never keep in
saved state, show only on tap).

**Limits** (`AccountLimits`): `devices`, `dns_servers`, `user_rules`, `access_rules` (= blocked clients + blocked
domain rules), `dedicated_ipv4`, `requests`, each `{used, limit}`. Starter [live 2026-11-28]: requests 829 / 300,000 (the website
shows "829 of 300K"; the private API adds `daily_average_requests_count`; period: monthly per AdGuard's plans page
[unverified]), devices 2/5, dns_servers 1/2, access_rules 0/100, user_rules 0/100, dedicated_ipv4 0/0. Going over → 400
`FIELD_REACHED_LIMIT` (rules) or 429 (devices, servers, IPs).
**`user_rules` is account-wide [live 2026-12-18, throwaway servers]:** `used` is the sum of every server's
`rules_count` (1 + 2 rules on two servers → `used` 3; the website's "Rules added: 3 of 100" shows the same sum).
Going over: 400 `BAD_REQUEST`, `fields[{field:"user_rules_settings.rules", error_code:"FIELD_REACHED_LIMIT"}]`,
nothing applied.

### 3.5 How the app changes a setting (write semantics)

- **Send only what changed**, nested: turning on NRD blocking = `PUT /oapi/v1/dns_servers/{id}/settings` with
  `{"safebrowsing_settings":{"block_nrd":true}}`. **Verified partial [live 2026-11-28, throwaway server]:** only
  `safebrowsing_settings.block_nrd` changed; every other field kept its value.
- **Official list fields [live 2026-11-28]:** `filter_lists_settings.filter_list` is **replaced** (sending one entry
  removed every other list, including AdGuard DNS filter); `user_rules_settings.rules` is replaced;
  `blocked_services` stayed a 141-entry catalog with only the sent id enabled (consistent with merge-by-id and with
  replace-plus-defaults, so still send it complete); `blocked_filtering_categories` written officially is readable
  through the private API. Rule: official list writes always send the **complete** list.
- **Validation answers [live 2026-11-28]:** touching schedule periods → 400 `FIELD_WRONG_VALUE` on
  `…daily_schedule[0].periods` ("Periods must not overlap"); `block_ttl_seconds: 99999` → 400 `FIELD_WRONG_VALUE`
  on `block_ttl_seconds`. A failed write changes nothing. The schedule read also returns the deprecated
  `from_time`/`to_time`/`enabled` next to `periods` (ignore them). The website itself sends
  whole sub-objects through private endpoints (`PUT /api/v1/dns_servers/{id}/settings`, `…/settings/parental`)
  [bundle 2026-11-28].
- **Per-item writes exist in the private API** [bundle 2026-11-28, `serialize()` bodies; **live 2026-11-28**: filters,
  web_services and filtering_categories answered 200 and changed exactly one item (categories merged);
  `web_service_groups` answered **500 but applied** the change (group on, its 12 services on): never trust a write's
  status alone, always re-read]: one filter list
  `PUT /api/v1/dns_servers/{id}/settings/filters {filter_id, enabled}`; one blocked service
  `PUT …/settings/parental/web_services {id, enabled}`; one category `PUT …/settings/parental/filtering_categories
  {id, enabled}`; one service group `PUT …/settings/parental/web_service_groups {group_name, enabled}`. **Corrected
  2026-12-27:** the website never calls the groups endpoint, and the app won't; for one category the app uses the private write (see
  "Parental categories, measured").
- **Lists inside settings** (`filter_list`, `blocked_services`, `blocked_filtering_categories`, `rules`,
  `allowed_clients`…): the spec doesn't say whether an update replaces or merges; the live tests above showed
  **replace** for `filter_list` and `rules`, and were inconclusive for `blocked_services` (2026-11-28). So the app does
  **read fresh → change one item → send the complete list** for every list, which is right under both meanings, and
  sends nothing when the fresh read lacks the list (a missing list must never go out as an empty one; AdGuard plan
  §0.10 H3, Slice 8.1b). Two editors at once can still overwrite each other: re-read after each write.
- **More list facts [live 2026-12-18, throwaway server, deleted afterwards]:** `rules` come back in the order sent and
  **verbatim** (no trimming; duplicates and `""` kept; `rules_count` skips **only** lines starting with `!`; corrected 2026-12-18, see below), and `rules: []`
  clears every rule. `filter_list`: an entry left out is gone, one sent with `enabled:false` stays switched off, and
  an unknown `filter_id` → 400 `FIELD_WRONG_VALUE` on `filter_lists_settings.filter_list[i].filter_id` with
  **nothing** applied. `blocked_services`: the read always lists the whole catalog with `enabled`; a write with one
  entry left only that one on and switched the others off (**replace**, settling 2026-11-28's open point).
  `access_settings` is partial inside: writing `blocked_clients`, then `blocked_domain_rules`, kept both lists and
  `enabled`/`block_known_scanners`. Spec v1.17.4: list entries are `{filter_id|id, enabled}` with no other field, and
  a rule is at most 1024 characters.
- **Access facts [live 2026-12-23, throwaway server, deleted afterwards; website read signed in]:**
  - **Allowed is not an allow-list:** with `allowed_clients: ["10.0.0.9"]` and nothing blocked, another client's DoH
    query was still answered. With `blocked_clients: ["0.0.0.0/0", "::/0"]` queries got HTTP 500, starting after about
    4 s and mixed with normal answers for the ~13 s watched. The same entry in both lists is accepted; allowed wins
    (AdGuard's knowledge base).
  - **Clients are checked:** IPv4, IPv6 (any spelling, kept as sent), CIDR (host bits kept: `192.168.1.5/24`),
    `AS1234`. **`1234` is stored as `AS1234`.** `as1234`, `AS 1234`, `ASN1234`, `AS0`, `AS4294967296`, `/33`, a zone id
    (`fe80::1%eth0`), a domain, `""` and outer spaces → 400 `FIELD_WRONG_VALUE` on `access_settings.blocked_clients[i]`,
    nothing applied. Duplicates are kept and counted.
  - **Domains are not checked:** any text up to 1024 characters is stored verbatim, `""` and outer spaces included;
    1025 → 400 `FIELD_WRONG_VALUE`.
  - **Limit:** `account/limits.access_rules.used` = blocked clients + blocked domain rules, blank ones included; allowed
    clients are free. 101 → 400 `FIELD_REACHED_LIMIT` on `access_settings.blocked_domain_rules`, nothing applied.
  - **What a domain entry covers [live 2026-12-24, DoH, temporary device]:** `example.com` only that name; `*.example.org` only the names below it, not itself; `||example.net^` both; case doesn't matter. `@@||…^` (exception), `/regex/` and
    `||…^$dnstype=AAAA` work. **No effect, though stored and counted:** `*`, `münchen.de` (write `xn--…`), `example.com.`, `https://…/`, `! …`, `!rule||…^`.
  - **Refused looks like broken:** HTTP 500 over DoH, 4–13 s after the write; no row in the log. Over DNS-over-TLS (what Android uses): not measured, port 853 can't be used from the sandbox.
  - **Disallowed domains hold for allowed clients too**; `allowed_clients` only beats `blocked_clients`. `AS<n>` of the asking network works in `blocked_clients` (in `allowed_clients` only the `/0` ranges were tried).
  - **`enabled: false`** switches all of it off and keeps the lists. The website has this switch in the page's title and on the server settings page; Save sends all three lists from the browser's memory.
  - **The app can cut itself off:** a disallowed domain or a **user rule** `||adguard-dns.io^` covers `api.adguard-dns.io` (error, or `0.0.0.0`). AdGuard's article: disconnect from the server first, then correct the entry.
  - **An AS number above 2147483647 freezes the server [live 2026-12-25]:** the API answers 200 and stores it (up to `AS4294967294`), but from then on AdGuard's DNS servers take over **no** change to this server: a new disallowed domain and a new user rule
    had no effect after 22 s, and worked 11 s after the entry was deleted. Same in `allowed_clients`. `AS2147483647` works. Malformed domain rules (`/(unclosed/`, `||x^$foo`, `||`, `/[/`) have no such effect. So an unexplained "saved but nothing happens" on a server: look here first.
  - More values: `AS01234`, `10.0.0.0/08`, `::ffff:1.2.3.4` accepted as typed; `01.2.3.4`, `1.2.3`, `AS4294967295` → 400. The limit is for all servers of the account together.
  - A new server starts with `enabled` and `block_known_scanners` on. The website checks clients on the page
    ("Invalid rule: bad value") and sends nothing while one is wrong.
- **Rules facts [live 2026-12-18, throwaway server, deleted afterwards; website and bundle read signed in]:**
  - **No syntax check:** any text up to 1024 characters is stored (`not a rule at all !!`, `/(unclosed/` → 200).
    1025 → 400 `FIELD_WRONG_VALUE` on `user_rules_settings.rules[<index>]`, nothing applied. The app checks what it
    can (the Block/Unblock helpers' domain or IP) before it sends.
  - **`rules_count` and the limit** skip only `!` lines: `""`, blank and `#` lines count (`[""]` → 1, `["#x"]` → 1,
    `["! a","! b"]` → 0). (Earlier text said `""` was skipped: wrong.)
  - **Import, export and editor, measured [live 2026-12-26, throwaway server and device, DoH, a control rule beside them; website and bundle `959f1d2b…`]:**
    - **A second limit:** `!` lines (comments and switched-off rules together) are free of the rule limit but have their own: 199 per server on Starter, 200 → 400 `FIELD_REACHED_LIMIT` on `user_rules_settings.rules` with the message "Reached maximum number of user rules comments". Not in `account/limits`; 150 on each of two servers went through. Nothing is applied.
    - **`GET /oapi/v1/dns_servers` and `/oapi/v2/dns_servers` answer `rules: []`** for a server that has rules (v1 with the right `rules_count`). Only `GET …/dns_servers/{id}/settings` has them.
    - Stored form: a line break inside an entry comes back as two entries but counts as one; empty entries at the end disappear but count; an entry with a NUL character is dropped, status 200. Spaces and `\r` around a rule stay and do no harm; a **byte order mark** in front stays and the rule then does nothing.
    - In force: `0.0.0.0 name` and `127.0.0.1 name # note` block, both with `0.0.0.0` (the website says 127.0.0.1); a plain name blocks itself, not the names below it; `/pattern/` works, on `api.adguard-dns.io` too. `/(unclosed/`, `||x^$foo`, `example.org##.ad`, `||`, a tab, `$dnsrewrite=;;;` do nothing and don't stop later changes (4–14 s).
    - Request size: 900 KB is read, 1.1 MB → 413 (HTML, not JSON).
    - Website: *Import* (`text/plain`) splits at `\n` only, drops blank lines, refuses the file when one line is over 1,024 characters, writes names in ASCII (in comments too); *Add* appends what isn't there, exact text compared; *Replace* sends the file; over the limit "Out of limit" cuts the end off and counts comments as rules. *Editor* sends its text, blank lines included,
      without looking whether the list changed. *Export* = `rules.txt`, entries joined with `\n`. All through `PUT /api/v1/dns_servers/{id}/settings`.
    - **In the app (Slice 8.5b) [run 2026-12-26, the app's own code, password and API key]:** `adGuardRuleLines` turns text into rules, `replaceAllUserRules` writes a whole list only while AdGuard has the one the user saw (official PUT, `editServerList`). `$client='name'` works in AdGuard DNS with a device's name (AdGuard's article, read 2026-12-26), so it is never converted to `xn--`.
  - **Off rules:** the website stores a rule switched off as `!rule<rule>` (`!rule||ads.example^`) and strips the
    prefix to switch it on; its bundle tests `/^[!#]rule/` (off) and `/^[!#]/` (comment). Off rules don't count.
  - **Website helpers:** Block domain → `||<input>^`, Unblock domain → `@@||<input>^` (input = domain or IP, case
    kept, checked on the page), custom rule as typed (not trimmed), comment → `!<text>`; new rules go first;
    duplicates allowed. It writes the whole `user_rules_settings` through the private
    `PUT /api/v1/dns_servers/{id}/settings`; the app keeps the official PUT.
  - `{"user_rules_settings":{"enabled":false}}` alone switches the rules off and keeps them (partial).
- **The website's blocklist writes [live 2026-12-18, website requests, throwaway account]:** untick →
  `PUT /api/v1/dns_servers/{id}/settings` with the complete `filter_list`, the entry kept with `enabled:false` (the page
  counts only lists that are on); "Manage blocklists" Add → the complete list with `{filter_id, enabled:true}`
  **appended**; Remove → the entry left out, also when it was off. So a catalog list has three states on a server: not
  added, added on, added off. With `filter_lists_settings.enabled:false` the website keeps the lists changeable. The
  app makes the same three changes through the official PUT and `editServerList` (Slice 8.6, `AdGuardBlocklistEdits`).
- **The app's Blocklists code, live [run 2026-12-19, throwaway server]:** `blocklistCatalog()` and
  `editServerList` with `AdGuardBlocklistEdits` through the app's real client behaved as above: append on add, in-place
  off, remove, refusal of an absent list, unknown id → 400 with nothing applied, master switch independent of the list.
- **International names in user rules [live 2026-12-23]:** AdGuard compares a rule with the ASCII name. `||xn--e1awd7f.com^`
  blocks, `||münchen.de^` is stored but never matches: convert to `xn--…` before writing.
- **Which rule wins [live 2026-12-23, throwaway device on the test server; DoH answers and the log compared; everything restored]:**
  - `@@||x^` beats `||x^`; a **parent** `@@||example.com^` beats even `||www.example.com^`, so that block rule does nothing. `@@||www.example.com^`
    under `||example.com^` opens only `www`. `||x^$important` beats `@@||x^`.
  - An unblocking rule beats every protection tried: a blocklist, *Block adult websites*, a blocked service, a parental category, and it switches **safe search** and YouTube's restricted mode off for that name (logged as
    `REQUEST_ALLOWED` / `USER_FILTER`). Browsing Security, new
    domains and the schedule: not tried. A new device is filtered and logged only some seconds after it was added.
  - A rule can hit the **CNAME target**: `||edgekey.net^` blocked `www.microsoft.com` (`RESPONSE_BLOCKED`, `filter_rule` = that rule).
    `@@||www.microsoft.com^` opens it again.
  - A new rule didn't work after 3 s and always did after 12 s. 101 rules → 400 `FIELD_REACHED_LIMIT` on `user_rules_settings.rules`, nothing
    applied.
  - `GET /api/v1/devices/{id}/filtering_info?domain` (the website's "Check a domain"; private) answers `{action_status, action_source, filter_id,
    rule_text, blocked_service_id, filtering_category_id}` without a DNS query. It is **cached** (12 s after a rule change it still named the old
    rule) and doesn't see CNAME hits: fine for "Check a domain", not for deciding what a button does.
- **In the app (Slice 10.3) [run 2026-12-23, the app's own code, throwaway device]:** block, undo, unblock, a custom rule and a rule for `münchen.de` were stored
  on the row's server, not the one being configured, and worked; the log names the rule as stored (`||xn--mnchen-3ya.de^`); the 101st rule → `LimitReached`.
- **The website's log buttons [bundle `959f1d2b…` + live 2026-12-23]:** *Block domain* / *Unblock domain* send the whole `rules` list from the page's memory
  (`PUT /api/v1/dns_servers/{id}/settings`), new rule **last**. When an own rule matches the site, the button deletes **that rule**, also when it is a
  parent's (`||steampowered.com^` for `store.steampowered.com`). After a change it re-reads before its own write is done, so the row can keep its
  old button and a second tap adds a duplicate. *Report blocking issue* is a link to AdGuard's report form (domain, blocklist, rule, the server's lists).
- Every write is followed by re-reading the settings (`GET …/settings`): the 200 answer has **no body**.
- **In the app (2026-12-17, Slice 8.1):** `data/adguard/settings/` builds the one-field body from a registry row
  (`AdGuardBooleanSetting.body`), and `AdGuardServerWrites` runs each write and its re-read under one lock per account
  and server, shared by every screen; the page shows the re-read's value, and the status code only when the re-read
  fails. Used by Settings → Security; later pages and Home reuse it.
- **In the app (2026-12-18, Slice 8.1b):** one read becomes an `AdGuardServerSettingsSnapshot` (every value; a list
  with any entry the app can't read is unknown, never shorter). Lists change only through `editServerList`: under the
  same lock, read fresh → stop on an unknown list → apply the change once (it may refuse) → send the complete list
  (`AdGuardListSetting.body`) → re-read; the outcome says whether the change is in the re-read.
- A VIEWER (`AccessibleAccount.access_level`) sees settings read-only; no write request is sent. **Not needed in this
  version** [src 2026-12-18]: the app never sends `X-Account-Id` (D17), so it always works on the login's own
  account, where the user is the owner. Built with team accounts; until then a 403 would undo the change with a
  message.
- **Advanced settings, measured** [live 2026-12-25, a server made for it, DoH answers; the website's page and code]:
  - **`blocking_mode_settings`** is written as a whole object; `blocking_mode` is required. For a server `NONE` → 400 "NONE value is not allowed" (the website leaves it out there); a new server has `NULL_IP`. Answers to A / AAAA / HTTPS:

    | Mode | Answer |
    |---|---|
    | `NULL_IP` | `0.0.0.0` / `::` / empty |
    | `REFUSED`, `NXDOMAIN` | that code, for all three |
    | `CUSTOM_IP` | the addresses / empty for HTTPS; a type without an address: empty |

    It covers blocklists, user rules, blocked services and blocked categories [the last: live 2026-12-27, REFUSED]. **Not** dangerous sites (A `94.140.14.33`) and adult sites (A `94.140.14.35`), which get AdGuard's page in every mode.
  - `CUSTOM_IP` needs one valid address (none → 400; `""`, `01.2.3.4`, spaces, a zone `%eth0` → 400 on that field). `0.0.0.0`, private and `::ffff:1.2.3.4` are accepted, stored as typed. **Another mode deletes the addresses**, also those sent with it.
  - **`block_ttl_seconds`** 0–3600, outside → 400 `FIELD_WRONG_VALUE`; `1.5` is stored as `1`; `null` → 200 and no change. It is the TTL of every blocked answer except adult sites (A: always 3600).
  - **`block_private_relay`** answers `mask.icloud.com` and `mask-h2.icloud.com` with NXDOMAIN, **`block_firefox_canary`** `use-application-dns.net` with REFUSED, **`block_chrome_prefetch`** `dns-tunnel-check.googlezip.net` with NXDOMAIN: whatever the
    blocking mode, and **also while the server's `protection_enabled` is false** (the account's switch: not tried). With the canary off, *Block adult websites* still answers it with its own page.
  - **`ip_log_enabled`** counts for new requests only; off doesn't erase. The address is in the private log only (`response.ip_info.ip_address`), the official log has no field for it.
  - **`auto_connect_devices_enabled`:** a link (`https://d.adguard-dns.com/dns-query/<type>-<serverId>-<name>`, `tls://` or `quic://<type>-<serverId>-<name>.d.adguard-dns.com`) adds the device at its first request. **Off: a link that hasn't added its device yet gets normal, unfiltered answers without an error**,
    the same with an unknown server ID; devices added before stay filtered. **On, with the plan's devices used up: SERVFAIL** for everything; an unknown type too. Name: 50 characters (63 of a DNS label less `adr-<8>-`), the rest is cut off; `-` = space, `--` = hyphen.
    The website builds the link with the private `POST …/auto_connect_address`; it isn't needed, the format is documented (https://adguard-dns.io/kb/private-dns/connect-devices/other-options/automatic-connection/).
  - A change is complete after up to 17 s; until then AdGuard's servers give old and new answers side by side.
  - `safebrowsing_settings.blocking_mode_settings` and the private `…/settings/parental/blocking_mode`: 400 `INSUFFICIENT_LICENSE_TYPE` on Starter.
- **In the app (2026-12-25, Slice 8.2) [run, the app's own code on a server made for it, password and API key]:** every answer, the TTL and the five switches were stored and read back; `CUSTOM_IP`, `REFUSED`, `NXDOMAIN` and `NULL_IP` with TTL 60 and the three switches
  off showed in DNS answers after 4–20 s; 3601 came back as refused with the old value; a generated link was filtered from its first request, and the device appeared as "Living Room TV-2", type `SMART_TV`.
- **Servers, measured** [live 2026-12-25]: `POST dns_servers {name}` at the plan's limit → 400 `RESOURCE_REACHED_LIMIT`; otherwise 200 with the server, which filters after about 12 s. Rename: 1–64 characters, spaces at the ends are dropped **after** that check, so `" "` is stored as an empty name;
  the same name twice is allowed. The length counts UTF-16 units (33 emoji → 400); a tab is stored as an empty name, a line break stays; `{}` and `{"name":null}` → 200, no change. The default server can be renamed. All three calls work with an API key.
  A new server has AdGuard's default settings. A device moved with `PUT devices/{id} {dns_server_id}` keeps its addresses, so a phone needs no change.
  - **`DELETE dns_servers/{id}`** (200; again → 404; the spec forbids it for the default server, not tried) moves only devices that were **added by hand** to the default server, and even those only by name: from about 15 s on their addresses answer **unfiltered, without an error**, while the API shows them on the default server with
    `protection_enabled: true` (4 of 4; still so after 200 s; assigning the server once more, `PUT devices/{id} {dns_server_id}`, ended it within 9 s). **Devices moved with that `PUT` before the server is deleted stay filtered**, also without a pause in between. **A device that added itself with a link is deleted**
    (six of six, on five servers), and after 6–14 s its link answers **unfiltered, without an error** (`mask.icloud.com` open; NXDOMAIN on a device of the same default server).
  - The website's dialog has "Move devices to this server" and sends the private `DELETE /api/v1/dns_servers/{id}?to_dns_server_id=<id>`; it deletes link devices just the same, though it says "All devices will be moved to another DNS server", and leaves the moved ones unfiltered too. The app doesn't use it: it moves the devices itself.
  - Log and statistics of a deleted server: 200 and empty, never 404. `GET`, `PUT` and settings: 404 `{"message":"Not Found","status":"404"}`.
- **In the app (2026-12-25, Slice 8.8) [run, the app's own code, password and API key]:** create, configure, rename, the plan's limit, then delete with one device of each kind: the app moved the one, AdGuard deleted the other; for 35 s the moved one stayed filtered beside a control device, the link went unfiltered.
- **Devices added by a link, measured** [live 2026-12-25]: `dns_server_id` and `device_type` can't be changed (400 `FIELD_WRONG_VALUE`, "Can't change DNS server for auto devices"); the name can, and the link stays the same. The official API has no field for them (private: `auto_device`), but
  their addresses carry the link (`tls://adr-<serverId>-tv.d.adguard-dns.com`), not the device's id. They have no plain IPv6 addresses. Removed while the server's switch is on, they are back with their next request.
- **DNS-over-HTTPS with a password, measured** [live 2026-12-26, three devices made for it, a control beside each, DoH]:
  - `POST …/doh_password` → `doh_auth_enabled: true` and `dns_over_https_with_auth_url` = `https://<id>:<password>@d.adguard-dns.com/dns-query` (HTTP Basic), in `GET devices/{id}` and `v2/devices`. Again → the same password. 8 characters, also `% * - . _ ~`; `%` is percent-encoded, so pass the address on as it is.
    The normal addresses stay filtered. A **wrong** password answers **unfiltered, without an error**.
  - `PUT …/reset` → a new password. The old one is unfiltered after 4–15 s, the new one filtered after 8–15 s; in between the servers disagree.
  - `detect_doh_auth_only: true` ("Deny other protocols"; without a password 400) **denies nothing**: after 8–14 s `…/dns-query/<id>` and `<id>.d.adguard-dns.com` answer **unfiltered, without an error**, and those requests are in no log. The website says "All other protocols will be blocked". DNS-over-TLS (Android) can't be tried from here.
  - `DELETE …/doh_password` also sets `detect_doh_auth_only: false`; the normal addresses are filtered after 4–7 s, and an address with any password is too (the spec says it stops working).
  - A device added by a link: 400 "Unable to enable DoH authorization for auto device".
  - `GET …/doh.mobileconfig` and `…/dot.mobileconfig` (signed profiles for Apple devices, 11.6 KB): always the **normal** address, also with "Deny other protocols" on; installed then, it is unfiltered.
  - **In the app (2026-12-26, Slice 8.9) [run, the app's own ViewModel and calls, password and API key]:** on, regenerate, deny, allow, off, each followed by a read that showed it and by DNS answers as above (old address unfiltered after 3 s, others after 15 s, filtered again after 13–14 s). Requests, blocked and protocol per device: official `stats/devices` and
    the newest row of the official `query_log?devices=<id>&limit=1` = the website's `devices_detailed?timespan=LAST_HOUR_24`; the log had as many rows as the number.
- **Apple profile, measured** [live 2027-01-01, a device made for it and removed]: the options are `exclude_wifi_networks` → a rule `Disconnect` with `SSIDMatch`, and `exclude_domain` → `EvaluateConnection` with `NeverConnect`, before AdGuard's own list of about 45 names (`*.local`, router pages, Wi-Fi calling).
  - **A parameter that comes once is split at its commas**, one that comes twice isn't. Nothing is checked or converted: empty names, `not a domain`, `münchen.de` go in as they are.
  - **As a link, private:** `POST /api/v1/devices/{id}/mobile_config/download_link {"dns_proto_type":"DOH"|"DOT","filtering_type":"DEFAULT","bootstrap_ips":true,"exclude_wifi_networks":[…],"exclude_domain":[…]}` (the first two required, else 400) → `{"download_link":"/public_api/v1/settings/<uuid>/doh_mobileconfig.xml"}` on the same host. It opens without a sign-in, more than once, also after the device was removed; a new one each time; 400 domains are fine. How long it lives isn't known.
  - Whether `example.com` covers its subdomains: AdGuard says so, Apple's reference doesn't. Not tried on an Apple device.
  - **In the app (W3) [run, the app's own calls]:** file and link, plain and with options, hold the same address, servers and exceptions.
- **Page switches and protection, measured** [live 2026-12-26, a server and two devices made for it, DoH, control names beside; website read signed in, writes aborted]:
  - **User rules sleep while protection is off**, on the server or on the device: `||adguard-dns.io^` stopped blocking `api.adguard-dns.io` within 13 s of switching off and blocked it again 5–7 s after switching on. The account's switch: not tried.
  - **Access goes on refusing** (HTTP 500 over DoH) with the server's protection off and with the device's off.
  - **All pages off** (Blocklists, Security, Parental control, User rules): an ordinary blocked site opens, and `protection_enabled` of server and device stays `true`. *Block access to iCloud Private Relay* still answers `mask.icloud.com` with NXDOMAIN.
  - **On but empty** is the same: a blocklist added but switched off, only a note as rule, Security with its four protections off: blocked sites open after 6–13 s, `protection_enabled: true`. (Parental control on with nothing in it: not tried, the app counts it as filtering.)
  - `GET /oapi/v2/dns_servers` has `devices_count` and each server's settings with every `enabled`, `filter_list` and the right `rules_count` (but `rules: []`); 6 KB per server. `GET …/{id}/settings` has no number of devices.
  - Website, server settings page: calls `dns_servers/{id}`, `…/settings`, `filters`. Its five switches send `{"<section>":{"enabled":…}}` and never ask. "Blocklists · Enabled: 1 of 2" = lists on, of the lists added. "User rules · Enabled: 3 of 5" = `rules_count` (a `#` line included) of **all lines**, notes and switched-off rules included.
  - **In the app (2026-12-26, Slice 8.3) [run, the app's own code, password and API key]:** each of the five switches off, undone, read again; the questions before User rules, a server's and a device's protection went on; `filtersNothing` in Settings and on Home.
- **Parental categories, measured** [live 2026-12-27, a server and a device made for it, DoH; website read signed in, writes aborted; bundle `959f1d2b…`]:
  - **Official write** `blocked_filtering_categories`: **replaces** the list (`gambling`, `news` on, then `[games]` sent → only `games`). With an **unknown id: 200, and every category is off.** The official reads (`…/settings`, `v2/dns_servers`) never show categories. So an API key could only write blindly.
  - **Private write** `PUT …/settings/parental/filtering_categories {id, enabled}`: one entry, the others stay; unknown id → 400 `FIELD_WRONG_VALUE` on `id`; without `enabled` → 200 and no change. `PUT …/filtering_categories/all?enabled=true|false` works; **no button of the website calls it, nor `web_service_groups`** (the chips only filter, several at once: either).
  - **Private read** `GET …/settings/parental`: `enabled`, all 25 categories, `blocked_groups` (12, all off), services, schedule; 7 KB, 0.4 s. A deleted server: 404, also for the write.
  - Official writes to `parental_control_settings` (services, a switch, the schedule) keep the categories.
  - **"Software" blocks AdGuard itself:** `api.adguard-dns.io`, `adguard-dns.io`, `d.adguard-dns.com`, `api.nextdns.io`, `connectivitycheck.gstatic.com`, `connectivitycheck.android.com`, `time.android.com` (→ `0.0.0.0`, 9 s after the switch; open again 8 s after it). With the other 24 on, these are open; `www.google.com`, `github.com`, `f-droid.org`, `android.clients.google.com` and
    `mtalk.google.com` (push) are in others as well. One name can be in several categories; the log and `filtering_info` name one.
  - It **sleeps** while Parental control (2 s) or the server's protection (9 s) is off and wakes after 2 s and 7 s. An own rule `@@||adguard-dns.io^` opens the address (11 s).
  - **A pause puts the categories to sleep too**, and removing it wakes them: with every day paused all day `api.adguard-dns.io` stays open although "Software" is blocked, and is gone within seconds after the last pause was removed.
  - **Services:** 147 on 2026-12-27 (141 on 2026-12-19). All on at once blocks none of the addresses above, only Cloudflare's own names.
  - Website: "Do not block this category" in the log is a link, `…/settings/parental/categories?server_id=…&parental_category=…`; the page scrolls there and changes nothing. The page has a search field.
  - **In the app (2026-12-27, Slice 8b.1) [run, the app's own code, password and API key, 41 steps]:** a category on and off with a real site beside it; "Software" asleep, woken with the question, refused by *Cancel*; the exception rule; a service that leaves the categories alone; an unknown id refused with nothing lost; with an API key the page without categories and chips.
- **Custom blocklists, measured** [live 2026-12-27, a server and a device made for it, DoH, small lists of our own; website read signed in, writes aborted; bundle `959f1d2b…`]:
  - They belong to the **account**. `POST /api/v1/filters/custom {name ≤ 128, description? ≤ 512, source: {source_url, username?, password?}}` → 200, no body; no server uses the list until its id (`custom_<number>`) is in that server's `filter_list`, which the official PUT writes too.
  - `GET /api/v1/filters/custom` → `{custom_filters: [{filter_id, name, description, status, sync_status, rules_count, time_updated, source: {source_url}}], limits: {max_custom_filter_lists_count 100, max_user_rules_count, used_…}}`. `status` `NOT_READY` for 1–3 s, then `AVAILABLE` or `OVER_LIMIT`. The official `GET /oapi/v2/filter_lists` has them too
    (`type: CUSTOM`, `custom {availability_status, sync_status, source}`). A login in the URL comes back masked, `https://***@…`, in both.
  - **Their rules count in `account/limits.user_rules`** (100 Starter, 1,000 Personal, 5,000 and more Team), together with the user rules of all servers. A list that doesn't fit is `OVER_LIMIT`: it isn't counted, **can be switched on, is stored as `enabled: true` and blocks nothing**. User rules that don't fit beside the lists: 400 `FIELD_REACHED_LIMIT`.
  - Counted as rules: `||x^`, a hosts line, a plain name; not `!` lines and blank ones. (Six of nine odd lines counted; which of the browser rule and the free text did, not looked at.)
  - `POST filters/custom/preview {source_url, username?, password?}` → `{legible, content, illegitimacy_reason}`; `content` = the **first 512 characters**; `INVALID_CONTENT_TYPE`, `INVALID_CONTENT`. Refused: `CUSTOM_FILTER_SOURCE_UNREACHABLE` (no such host; under `fields`), `CUSTOM_FILTER_SOURCE_FORBIDDEN` (wrong login, private address, **or simply a page that doesn't exist** [live 2026-12-28]; at the top level), a query or fragment in the URL (`FIELD_WRONG_VALUE`). `POST filters/custom` also: `ALREADY_EXISTS`.
  - **`||adguard-dns.io^` in a list blocks `api.adguard-dns.io`** (first answers after about 25 s). An own rule `@@||…^` beats the list, `$important` in the list included.
  - **A new list isn't in force everywhere at once:** after 2 minutes 18 of 36 answers were blocked, after 3 minutes 22 of 24. Wait 5 minutes before judging.
  - **First come, first served** [live 2026-12-28]: a list that doesn't fit is `OVER_LIMIT`, those that work go on working; when one is deleted, the others that fit now are `AVAILABLE` in the next read. One of our lists was ready at once, with a low id and yesterday's `time_updated`: probably AdGuard shares one copy of an address between accounts [inferred].
  - `POST filters/custom/{id} {name, description}` edits, and is **partial** [live 2026-12-28]: a field left out stays, also for a list with a login; `""` empties the description; a blank name 400 (unknown id 404). `DELETE filters/custom/{id}` removes it from every server's `filter_list` as well; writing a deleted id back → 200, not stored. `POST filters/custom/sync` → 200, again within the hour 429 `TOO_MANY_REQUESTS`.
  - Built-in lists: none of the 66 has a rule for `adguard-dns.io`; "No Google" has `||gstatic.com^` and `||android.com^`, Android's connectivity check. 5 have at most 100 rules, 28 at most 1,000, the middle one 1,637.
- **Check a domain, measured** [live 2026-12-27, same server; `GET /api/v1/devices/{id}/filtering_info?domain=`; replaces what 2026-12-23 said about the cache]:
  - Names the reason in the log's words: `USER_FILTER` and `FILTERS` with `rule_text` (and `filter_id`, custom lists too), `PARENTAL_BLOCKED_SERVICE`, `PARENTAL_FILTERING_CATEGORY`, `MODIFIED` for adult sites and safe search. Nothing → `NONE`.
  - **A name Access refuses → 503 `{"success":false}`, but only after 30 seconds** (30.35 s; any other answer 0.3–0.6 s): AdGuard's check runs into Access itself. The same for **every** name when Access refuses every client (`0.0.0.0/0`). The app's own limit is 15 s, so it never sees that 503: after 3 s it reads the Access settings instead. **With protection off for the account, the server or the device everything is `NONE`.** An unknown device 404.
  - Capitals, an end dot and a whole URL are understood; a space in front gives a wrong `NONE`; an empty name, `a b` and `com` give `NONE`, never an error.
  - No row in the log, no request counted. After a change old and new answers alternate, for up to about 20 s; for a new custom list minutes.
  - **In the app (2026-12-27, Slice 8b.3) [run, the app's own ViewModel and calls]:** eleven names, each kind of reason above named rightly, a pasted address and `münchen.de` asked in their real form, `a b` never sent; the server's and the device's switch off; Access refusing one name and every client.
- **Server actions, measured** [live-private 2026-12-29, a server and two devices made for it, DoH; website read signed in, writes aborted; bundle `959f1d2b…`]. All private: an API key can't.
  - **Export:** `POST /api/v1/dns_servers/{id}/settings/export` → `{"export_link": "/public_api/v1/settings/export/<36 characters>"}`; `GET` that → `dns_server_settings.json`. **The link needs no sign-in and shows the settings as they are when it is opened**, not when it was made; each export makes another one, and two still worked after
    26 minutes; after the server was deleted, and for an unknown one: 404. Treat it as a secret.
  - **The file:** 40 flat fields: `version` ("v1.1"), `time_created`, `protection_enabled`, `user_rules_enabled`, `user_rules`, `parental_enabled`, `blocked_services` and `blocked_filtering_categories` (only those that are on), `blocked_groups`, `screen_time_schedule`, `filter_lists_enabled`, `filter_list`, `access_settings_enabled`, `allowed_clients`,
    `blocked_clients`, `blocked_domain_rules`, `blocking_mode` with its two addresses, the same for `parental_…` and `safebrowsing_…`, `block_ttl_seconds`, and the switches of Security, Parental control and Advanced. No name, no devices.
  - **Import:** `POST …/settings/import`, multipart, part `settings_file` (any file name and type; a byte order mark is fine) → 200 with the settings.
    - **A missing switch goes off, a missing list stays.** `{}` → 200, and protection, Blocklists, Security, Parental control, User rules, Access, IP logging and automatic connection are off; a blocked site opened after 9 s. A missing list, TTL, blocking answer or schedule isn't changed, nor is one that is `null`; a switch that is `null` goes off. An answer for blocked domains brings its addresses: one that is `null` beside it goes. A list that is there replaces the server's.
    - `version` isn't looked at. Refused as a whole, nothing applied: 400 without a reason for a field AdGuard doesn't know, a wrong type, an array, no JSON (`null`: 500); 400 with `fields` for 101 rules, 200 notes, a rule over 1,024 characters, `Unknown filter ID` (also a custom list of another account), `Unknown web-service`, a bad client, over 100
      clients, TTL over 3600, `blocking_mode: NONE`; 400 `INSUFFICIENT_LICENSE_TYPE` for a blocking answer of Security on a free plan. Over about 1 MB: 413 with HTML.
    - **Unknown category id → 200 and every category off.** **`AS4200000000` → 200, and the server is frozen** ("Access facts"), until an import without it. A custom list deleted since the export: 200, the rest is applied.
    - `||adguard-dns.io^` in the file blocks `api.adguard-dns.io` after 5 s.
  - **Reset:** `PUT …/settings/reset` → 200 without a body: exactly the settings of a new server, protection on. Name, devices and their addresses stay. In force after 10–14 s.
  - **Export → reset → import** gives the same settings back, field by field, categories, schedule and custom lists included.
  - A server that doesn't exist: 404 for all three.
  - **In the app (2026-12-29, Slice 8b.4a) [run, the app's own code, password]:** export; the same file back (no difference found); a file with rules, a blocklist of another account, an unknown category and an unknown field (the three left out, protection stayed on, DNS followed); `AS4200000000` stopped; `||adguard-dns.io^` asked; 101 rules refused with
    nothing changed; *Undo* of import and reset, both with no difference to the start.
  - **Clear logs:** `DELETE dns_servers/{id}/clear_log_stats?mode=` and `DELETE devices/{id}/clear_log_stats?mode=`, `mode` = `QUERY_LOG`, `STATS`, `ALL` (left out: accepted; unknown: 400) → `{operation_id}`; `GET operations/{operation_id}` → `{done}`, after 1–4 s (unknown id: 500). The log was empty then, only for the server or device named; for some
    seconds a read can still bring the old rows.
  - **Clear statistics:** the numbers of the **hour that is still running stay**, although the operation says `done`: 16 requests of 00:30–00:40 were still there after three tries and 20 minutes, and gone from both APIs 2 s after a try at 01:01. Only the server or device named.
  - **Website:** *Import* writes as soon as a file is chosen, without a question. *Reset*, *Clear logs*, *Clear statistics* and *Remove all devices* ask.
  - **Remove all devices:** `DELETE dns_servers/{id}/devices_detailed` → 200 without a body. **Only the devices of that server go**, though the website says "from your account": the other server's two stayed and were filtered. Their logs and statistics are gone at once. After 6–16 s their addresses answer **unfiltered, without an error**; one added by a link is back with its next
    request while automatic connection is on, filtered from the first answer. On a server without devices: 200; unknown server: 404.
  - **The whole account:** `DELETE account/clear_log_stats?mode=STATS` took 90 days (6,596 requests of one device) down to the 36 of the running hour; `limits.requests` didn't change. Official `DELETE /oapi/v1/query_log`, **also with an API key** → 202, the log empty 0.8 s later. The private calls refuse a key (401).
  - **In the app (2026-12-29, Slice 8b.4b) [run, the app's own code, password]:** the log of one device, of a server, a server's statistics (each done after 2 s, the rest untouched), a server that doesn't exist (404, the question stays); all devices of a server, two by hand and one by a link, with this phone's named; the other server's two stayed.
- **Not counted and not logged** [live 2026-12-26]: names that a server answers by itself for *Block access to iCloud Private Relay* (`mask.icloud.com`): hundreds of requests, no statistics, no log row, no "last activity". Use ordinary names to test numbers. Statistics follow the log by up to about 15 s.
- **Setup ID, measured** [live-private 2026-12-26]: `POST /api/v1/devices/{id}/setup_id` and `…/dns_servers/{id}/setup_id` → `{"setup_id": "<16 characters>"}`, the same one until `DELETE` (200, also twice); `GET` → 405, so looking creates one. The website calls the server's one private: with it anyone can add devices.
- **A removed device's address goes on answering** [live 2026-12-25, DoH]: filtered for about 11–17 s, then **unfiltered without an error**, like any unknown id. DNS-over-TLS (Android) can't be tried from here.

### 3.6 Icons and privacy

- AdGuard sends icons only for web services (`icon_svg`, inline SVG text). It sends **no** domain or company icon
  URLs. AdGuard screens therefore **never** use `favicons.nextdns.io` (that would send AdGuard users' domains to
  NextDNS) and fetch no icons from anywhere: they show the existing `ListIcon.Text` letter badge, flags for countries
  and built-in icons for device types; web-service SVGs are drawn only if a tested, bounded parser can read them
  (plan, open decision D13), otherwise the letter badge.
- The only AdGuard host is `api.adguard-dns.io` (§1). Links to features that exist only on the website open in the
  browser: `https://adguard-dns.io/en/dashboard/` (API keys page: `…/user-settings/api-keys`).

### 3.7 Not in the official API

Adding/removing **custom filter lists** (v2 only lists them), **linked IP**, API key management, account
members/invitations, custom domains/certificates, query log export, reading back blocked parental categories
(§3.4), account log/statistics settings (retention, time zone, the account-wide protection switch), clear
logs/statistics per server or device, settings export/import/reset. **All of these exist in the private dashboard
API (§3.9)** [bundle + live-private 2026-11-28]. DNS rewrites exist only as user-rule syntax (`$dnsrewrite`)
[unverified: AdGuard rule syntax docs]. Never a WebView: features the app doesn't build open the website.

### 3.8 Changelog highlights (why some fields exist)

v1.0 CRUD, query log, filter lists, web services · v1.1 stats, device settings · v1.2/1.4 protocol types, blocking
mode · v1.5 safebrowsing group, `block_nrd` · v1.6 access settings, `ip_log_enabled`, `FIELD_REACHED_LIMIT` ·
v1.7 dedicated IPv4 · v1.8 DoH with auth · v1.9 auto-connect, 64-bit counters · v1.10 `block_chrome_prefetch` ·
v1.11 **API keys** · v1.12 safebrowsing blocking mode, typosquatting · v1.13 PKCE · v1.14 homoglyph · v1.15 **v2
paginated lists**, v1 lists deprecated · v1.16 `GET /user`, `GET /account/license` · v1.17 multi-period schedule ·
v1.17.1 DoH password endpoints, `doh_auth_enabled` · v1.17.2 **`/accounts`, `X-Account-Id`**, access levels ·
v1.17.3 `stats/filter_lists`, **v2 filter lists** · v1.17.4 `timespan`. The API changes about monthly: re-read the
changelog at the start of every AdGuard task and record the version here.

### 3.9 Private dashboard API (`/api/v1/…`) [live-private 2026-11-28]

The web dashboard (`https://adguard-dns.io/en/dashboard/`) talks to an **undocumented** API. Facts:

- **Host and auth:** `https://api.adguard-dns.io/api/v1/…` (also reachable as `https://adguard-dns.io/api/v1/…`;
  the website uses the latter); header `Authorization: Bearer <token>`; **the token from the official password
  grant works** (all 45 GETs tried answered 200). Bad token → 401, empty body. **An API key does not work here:**
  `Authorization: ApiKey …` → 401 [live 2026-12-01], so private features exist only for e-mail/password sign-ins.
  2026-12-01: no drift (today's bundle calls exactly the 128 operations in `tools/adguard-api/private-api-paths.txt`). The website gets its token through
  a browser sign-in at `auth.adguardaccount.com` (client `adguard-dns-website`): the app never uses that.
- **Size:** 126 `/api/v1/` operations plus 2 `/public_api/v1/` (the official API has 48) [bundle]. Full list with
  methods: `tools/adguard-api/private-api-paths.txt` (snapshot 2026-11-28); to see what AdGuard changed, run
  `tools/adguard-api/extract_private_paths.py` on a fresh copy of the public bundle and diff (no sign-in needed). The
  ones the plan uses are listed below. **[unverified]:** whether the private API **switches** to another account with `X-Account-Id` (it does **validate** it: a foreign id → 403 [live 2026-11-28]; plan R9),
  and private writes beyond the per-item ones tried on a throwaway server on 2026-11-28 (§5: they work; one answered
  500 yet applied; plan R8). An API key gets 401 here [live 2026-12-01].
- **No version, no changelog, no promise.** AdGuard can change or remove any of it. Rules for the app (plan D16):
  official endpoint first when it gives the same data; private only where the official API lacks the data;
  every private call is in its own Retrofit interface (`AdGuardWebApi`) and DTO set; a private feature that fails
  with 404/400/parse error shows "This feature isn't available right now. Open it on the website." and never
  crashes or blocks other screens; one source test lists every private path used, so drift is visible.
- **Response shapes differ from the official API:** e.g. account limits are flat
  (`used_devices_count`/`max_devices_count`), query-log rows nest `request`/`response`/`device`/`dns_server`
  objects with names and a `unique_id`, time series come as `{stats: [{time_iso, time_millis, count}], overall}`.
- **Secrets inside responses:** `linked_ip_bind_url`, `linked_ip_status_url`, `ddns_domain_bind_url` contain a bind
  token; DoH-with-auth URLs contain a password. **Remote icons:** `icon_url` fields point at `icons.adguard.org`
  (never loaded, §1).
- **"Report blocking issue"** opens `window.SITEREPORT_URL`, `https://reports.adguard.com/new_issue.html?_plc=en` [live 2026-12-28, signed-in page]; it has a query already, the website adds its own fields to it.
- **Side effects on GET-looking pages:** the website calls `POST …/setup_id` and `POST …/auto_connect_address` when a
  page opens; the app makes such calls only on an explicit user action.

| Area | Operation (private) | Gives the app | Official alternative |
|---|---|---|---|
| Dashboard | `GET stats/dashboard?timespan` (whole account: filters are ignored; §3.3 "Home, measured") | totals + hourly/daily series for queries, blocked, companies, and **previous-period totals** (`prev_overall_stats`) | `stats/time` (no previous period) |
| Dashboard | `GET dashboard/dns_servers?timespan&limit&cursor&devices_per_server_limit` | servers with settings, activity, and their devices with activity in one call; **not used**: carries passwords | `v2/dns_servers` + `v2/devices` + `stats/devices`: the same numbers [live 2026-12-24] |
| Stats | `GET stats/general?timespan&dns_servers&devices&countries` | everything on the Statistics page: categories with %, companies (with description), countries, domains, **top clients (ASN, network)**, **encrypted share**, blocked parental categories, blocked filter lists | 7 official stats calls, no clients/encrypted |
| Stats | `GET stats/companies?timespan&…&sort=QUERIES\|BLOCKED&limit&cursor` | company table with **blocked-first** sort and per-company request types | `stats/companies/detailed` (no sort) |
| Stats | `GET stats/traffic_geo?…` | destinations by country with client location | `stats/countries` |
| Stats/Logs | `GET stats/{countries,companies,devices,dns_servers}_filter/selector?timespan`, `stats/categories_filter` | the filter dropdown contents | build from other lists |
| Logs | `GET query_log/scrollable?time_from_millis&time_to_millis&cursor&limit&dns_servers&devices&countries&companies&statuses&categories&parental_filtering_categories&search` | rows with company/device/server names inline | `query_log` (ids only) |
| Logs | `DELETE query_log`; `DELETE dns_servers/{id}/clear_log_stats?…`; `DELETE devices/{id}/clear_log_stats?…`; `DELETE account/clear_log_stats?…` | clear logs and/or stats per account, server or device | `DELETE /oapi/v1/query_log` (account logs only) |
| Settings | **Used since Slice 8b.1:** the GET, `PUT …/filtering_categories`, and `GET dns_servers/settings/web_services` for its `group_name`. All: `GET/PUT dns_servers/{id}/settings/parental`, `PUT …/parental/{web_services,web_service_groups,filtering_categories}`, `GET …/parental/schedule`, `PUT/DELETE …/parental/schedule/{day}` | parental incl. **readable categories and groups**, per-item writes; the read also has its own `blocking_mode_settings` ("Respond to blocked domains", Team/Enterprise only on the website) [live 2026-12-19] | settings PUT (official: categories write-only; schedule replaced whole) |
| Settings | `PUT dns_servers/{id}/settings/filters {filter_id, enabled}`; `GET/POST filters/custom`, `POST filters/custom/preview`, `POST filters/custom/sync`, `DELETE filters/custom/{id}` | per-list toggle; **custom blocklists** (§3.5 "Custom blocklists, measured"; also `POST filters/custom/{id}`) | settings PUT (whole list); `v2/filter_lists` shows custom lists |
| Settings | `POST dns_servers/{id}/settings/export`, `…/import`, `PUT …/settings/reset`, `DELETE dns_servers/{id}/devices_detailed` | export/import/reset settings, remove all devices (§3.5 "Server actions, measured") | — |
| Settings | `GET devices/{id}/filtering_info?domain` | "Check a domain" (is it blocked, by what; §3.5 "Check a domain, measured"). **Used since Slice 8b.3** | — |
| Devices | `GET dns_servers/{id}/devices_detailed?timespan&limit&cursor`, `…/devices_detailed/{device}` | devices with requests, blocked, last activity, protocol; **used for the protocol in the list** (`deviceProtocols`). `timespan` is required (400). `{devices: [{device, activity: {queries, blocked, last_activity_time, dns_proto_type, client_country}}], pages, all_items_count}`. **A device that never sent anything has `dns_proto_type` "DOH" and no time** [live 2027-01-02]. `device` holds its links that need no sign-in: only `id` is declared | `v2/devices` + `stats/devices` |
| Devices | `DELETE/POST devices/{id}/doh_password`, `PUT …/doh_password/reset`; `DELETE devices/{id}/linked_ip`; `GET devices/ddns`, `POST/DELETE devices/{id}/ddns` | DoH password, linked IP, DDNS | DoH password endpoints exist officially since v1.17.1 |
| Account | `GET/PUT account/settings` | account protection switch (**nowhere in the official API**), stats e-mails, **query log on/off + retention**, statistics retention, time zone ("Account settings, measured" below) | — |
| Account | `GET account/timezones`, `GET account` (`profile`, `license.account_limits`, `license.request_limits` with **`daily_average_requests_count`**, used on the account page; not the month's number divided by its days: 1,537 beside 4,836 on 2 January [live 2027-01-02]) | time-zone picker; usage | `account/limits` |
| Account | `GET/POST api_tokens`, `PUT/DELETE api_tokens/{id}` | API keys. `POST {"name"}` → `{id, token, name, time_added, status}`; after `DELETE` the key gets 401 at once [live 2026-12-24] | — |
| Account | `GET custom_domains`, `GET dedicated_addresses/ipv4`, `GET account/members` | read-only lists (Team plans) | `dedicated_addresses/ipv4` |
| Account | `GET accessible_accounts` | same as official `accounts` | `accounts` |
| Not used | billing, checkout, trial, survey, coupons, EULA, invitations, mobile config e-mails, setup IDs, auto-connect address, custom-domain certificates | website-only | — |

**Account settings, measured** [live-private 2026-12-30, a server and a device made for it, DoH; website read signed in, writes aborted; bundle `aa636a6d…`]. All private: an API key gets 401. Settings and time zones: used since Slice C6.1; the export as a file since C6.2; API keys: not built yet (plan `docs/superpowers/plans/2026-12-30-adguard-account-settings.md`).
- **In the app (2026-12-30, Slice C6.1) [run, the app's own code, password]:** both retentions 90 → 30 (asked) → 90 days (not asked), logging, reports and time zone off or changed and back, an unknown time zone (refused, the old one stays); equal to the start afterwards.

- **`GET account/settings`** → `{protection_enabled, statistics_notifications_enabled, query_log_settings {query_log_enabled, retention}, statistics_settings {retention}, timezone {id, label, offset}, theme, rate_limit_settings}`. `rate_limit_settings`: `null` is the default, whose number AdGuard doesn't say; else `{requests_per_second, prefixes}` [bundle 2027-01-02]. Retention: `NONE`, `HOUR_1`, `HOURS_24`, `DAYS_7`, `DAYS_30`, `DAYS_90`.
- **`PUT account/settings`** is partial, down to the nested field → 200 without a body. The time zone is written as **`timezone_id`**; `{"timezone": {"id": …}}` → 200 and nothing changes, as with `null` and `{}`. Unknown retention: 400 without a reason; unknown time zone: 400 `FIELD_WRONG_VALUE` on `timezone_id`.
- **`query_log_enabled: false`** stops the log **and the statistics**, in force after up to 15 s. What was asked meanwhile is in neither, for good. What is there stays readable. (`limits.requests` goes on counting with either retention `NONE`; with logging off it wasn't read.)
- **A shorter log retention deletes at once, for good:** `HOUR_1` took 3,178 rows to 160 within 2 s, and `DAYS_90` 2 s later brought none back. Statistics stay. **Log `NONE`:** empty at once, nothing is logged, `query_log_enabled` stays `true`, statistics go on.
- **A shorter statistics retention** deletes too: `NONE` took 3,216 requests to the 18 of the running hour, which went on counting. Whether a value in between also deletes at once wasn't seen: there was nothing older than a day. A longer `timespan` than kept isn't refused: it shows what there is.
- **The time zone** cuts the days of the statistics, those before the change as well, and is the clock of **`screen_time_schedule`**: a pause for "now" in Asia/Dhaka ended after the change to America/New_York and came back with it, each within about 15 s [DNS answers].
- **`GET account/timezones`** → 518 `{id, label "(UTC+06:00) Asia/Dhaka", offset}`, by offset, `UTC` but not `CET`.
- **`GET/PUT account/member_settings`** `{statistics_notifications_enabled}`: what the website writes for the reports by e-mail. The same switch as in `account/settings`: either write shows in both.
- **Export by e-mail:** `POST query_log/download` → 200; `GET query_log/download` → `{status: NONE | PROCESSING | READY, ready_link_info {ready_at, ttl_hours: 48, request_again_after_seconds}}`, ready after 22 s; again within the hour: 429 `TOO_MANY_REQUESTS`.
- **Export as a file:** `POST query_log/download_link?format=JSON|CSV` (without: JSON; unknown: 400) → `{"download_link": "/public_api/v1/query_log/download/<uuid>?format=…"}`. `GET` of it → `application/zip` with `dns_query_logs.json` (one object per line) or `.csv`, newest first: `time_iso, device, domain, company, status, dnssec, proto, rrtype, rcode, client_country,
  response_country`; no server, no reason. 3,168 requests: 24 KB, 0.8 s. **No sign-in needed, and live**: after the log was cleared the same link gave an almost empty file. After about three downloads in a row 429, `text/plain`. **`time_iso` is the account's local time with a `Z`**, so wrong by its offset. **Size and time** [live-private 2026-12-31]: the first byte of the file came after 0.3–0.4 s
  for 3,200 requests, 0.7 s for 12,200 and 1.0–1.2 s for 52,000 (92 KB, 3 s in all); the body is sent in pieces without a length (`Transfer-Encoding: chunked`). So a wait of 15 s for each piece is enough. The same link still worked after two minutes; how long it lives isn't known. Six downloads within about ten minutes brought no 429, so the limit is about downloads in quick
  succession. **In the app** (2026-12-31, Slice C6.2) [run, the app's own code, password]: both formats whole, over a larger older file; the fourth in a row got the 429, plain text without a code (so not the plan's limit, as a bare 429 elsewhere), and the older file stayed as it was.
- **Linked IP and DDNS, measured** [live-private 2026-12-31 and 2027-01-01, devices made for it and removed; bundle `8793a4e9…`, the same 128 operations]. For routers, consoles and TVs that only take a plain DNS address: AdGuard recognizes them by the address of the home connection.
  - A device (`GET devices/{id}`, and each in `GET dns_servers/{id}/devices_detailed`) carries `linked_ip` (or `null`), `linked_ip_bind_url` `/linkip/<device>/<token>`, `linked_ip_status_url` (the same with `/status`), `ddns_domain_id`, `ddns_domain_bind_url` `/ddns/<device>/<token>/`. They are paths on **another host, `https://linkip.adguard-dns.com`** (IPv4 only), which takes no sign-in: whoever has the
    link can link *their* address. Unlinking doesn't change it. The website offers it for scripts and routers.
  - `GET …/status` → `{client_ip, busy_device_id, busy_device_name, status}`: `FREE`, `BUSY_SAME_DEVICE`, `BUSY_SAME_USER` [live]; `BUSY_ANOTHER_USER`, `NON_RESIDENT_ADDRESS` [bundle]. AdGuard's help says that only residential addresses can be linked; a cloud address was `FREE` and could be linked all the same.
  - `POST` of the bind link → 200 `{message}`; **a `GET` links too**, so it is never opened to look. A wrong token: 400. AdGuard links the address the request **comes from**: over mobile data or a VPN that isn't the home. It needn't be the `client_ip` of a status read just before (`….114` shown, `….118` linked, from a network with several addresses): read the device again.
  - **A device with "Deny other protocols" on is linked too**, 200 and not a word, though AdGuard recognizes it by its DoH password only (§3.5; for plain DNS not measured).
  - **The device that loses the address loses its DDNS name as well**, also when the other one gets it through a DDNS name. The website says that its statistics and its request history move to the new device (`link_ip_modal_second_description`): for requests over DoH nothing moved within 14 s; for plain DNS not measured. The app doesn't say it.
  - The DNS servers to enter on the TV or router are the `V4` entries of the device's official `dns_addresses.ip_addresses`.
  - **An address belongs to one device.** Linked to a second device of the account, it left the first without a word (200).
  - `DELETE devices/{id}/linked_ip` → 200, also twice; it clears the device's DDNS name as well.
  - DDNS: `POST <ddns link><name>` → 200 `{status: SUCCESS, message}`, and the address is linked at once; else 400 with `status` `IP_ADDRESS_NOT_RESOLVABLE` (also for `example.com`, which does resolve) or `IP_ADDRESS_MISMATCH` [live 2027-01-01]; an IP address as name: 400 `error_code: BAD_REQUEST`. A second name replaces the first. `GET devices/ddns` → `[{ddns_domain_id, ddns_domain_name, last_update_time, update_status}]`; `last_update_time` is `2027-01-01T05:24:38Z`. `POST devices/{id}/ddns` fetches the address now, and the time is a new one at once (without a name: 400); `DELETE` removes the name, **the address stays linked**, 200 also without a name.
  - Not measured: what a linked device's DNS answers are (port 53 is answered by the sandbox itself), and what happens to it after unlinking.
- **API keys:** `GET api_tokens` → `{"tokens": [{id, token (stars and the last four), name, time_added, status}]}`, a list **inside an object** [live 2026-12-31]. `POST api_tokens {name}` → `{id, token (43 characters), name, time_added, status: ACTIVE}`, the only time the key is shown; the list has stars and its last four. Name 1–64, not blank (400 on `name`); the same name twice is accepted. No limit up to 22 keys. Usable at once, and still after `PUT api_tokens/{id} {name}`. `DELETE` → 200, then the key gets 401 at once;
  unknown id: 404.

### 3.10 Working with AdGuard: every rule with its reason

Moved here word for word from CLAUDE.md §9 on 2026-12-31 (DD6), where the short form stays. A new finding goes here in full; CLAUDE.md gets a line only when it is a rule. "§9", "§11" and "§12" are sections of CLAUDE.md, "§0.…" of the AdGuard plan
(`docs/superpowers/plans/2026-11-26-adguard-dns-integration.md`); `docs/API.md` is this file.

- Start every AdGuard task by re-reading the changelog (URL in §12); if the spec version changed, update
  `docs/API.md` §3 first.
- Use only `/oapi/v2/` lists and non-deprecated fields (schedule `periods`, not `from_time`/`to_time`/`enabled`); a
  test fails on a deprecated path.
- Never parse a 401 body (it is empty). Map unknown `error_code`s to "unknown"; never show `message`.
- Settings writes: only the changed nested field, through the **official** settings PUT (D16); one write at a time
  per (account, server). Private per-item endpoints only where the official API can't do it: service **groups**
  (no official field). Parental categories are written officially but **read** privately (official can't read them).
- **Private dashboard API** (`/api/v1/`, plan D16, D23): for what the official API lacks; calls live in
  `AdGuardWebApi` (`data/adguard/web/`) only, and only when `Account.hasAdGuardWebApi`; a failure falls back to the official
  call (example: `webFallback`) or to "Open on the website" (AG-23). Opening a screen sends
  only GETs (AG-24).
- **Secrets inside responses:** DoH-with-auth URLs (contain a password) and IP-link/DDNS bind URLs (contain a token)
  are wrapped so `toString()` hides them; never logged or saved (AG-21). No DTO declares `icon_url`
  (`icons.adguard.org` is never contacted, AG-22).
- The Private DNS hostname comes from the device's `dns_over_tls_url`, never from string-building with the id.
- AdGuard labels are `R.string` entries holding **AdGuard's own dashboard wording** (D15; AdGuard key in a comment),
  never `Locales.getString` (NextDNS's catalog, D6).
- Official list writes (`filter_list`, `rules`, `blocked_services`, clients) send the **complete** list: AdGuard
  replaces the list with what is sent [live 2026-11-28]. The list comes from a **fresh read inside the write lock**,
  never from a page's copy, and nothing is sent when that read lacks the list (a missing list is not an empty one;
  AdGuard plan §0.10 H3). That is `editServerList` (`data/adguard/settings/AdGuardServerListEdit.kt`, Slice 8.1b):
  every list change goes through it, with the list's `AdGuardSettingRegistry` row and the change as a function (which
  returns `null` to refuse when the fresh list no longer fits it); a page never builds a list body itself. AdGuard
  stores rules verbatim (no trimming, duplicates kept) and checks only their length (≤ 1024), not their syntax
  [live 2026-12-18], so a page cleans and checks what the user typed before it calls. A rule switched off on the
  website is stored as `!rule<rule>`: show it as an off rule, never as a comment, and switch it with the same prefix
  (AdGuard plan §0.11 I1). The user-rule limit is account-wide (`account/limits`), not per server, and the rules of custom blocklists count in it. Write Access clients in the
  form AdGuard stores (`AS1234`, never `1234`), or `editServerList` reports a saved change as failed (§0.14 L8). Every write is followed by a re-read, and the re-read wins over the write's status code (a private write
  answered 500 yet applied).
- **Rules have two limits, and one read lacks them** [live 2026-12-26, `docs/API.md` §3.5]: `!` lines (comments and switched-off rules) are free of the rule limit but have a limit of their own per server, which no call shows; so "limit reached" can mean either. The list calls `GET dns_servers` (v1, v2) answer `rules: []` for a server that has rules: read lists
  from `…/{id}/settings` only.
- **Writing many rules at once** goes through `replaceAllUserRules(expected, new)`: only while AdGuard has the list the user saw. An *Undo* writes too, so it asks about a lockout like every change (forgotten twice, found by the second review of 8.5b). A function given to `editList` must not remember what it saw: the page also applies it to the list on screen; `onDone` has the lists before and after.
- **International names:** a rule or access entry is written with the ASCII name (`xn--…`); AdGuard stores a Unicode one but
  never matches it [live 2026-12-23]. The query log shows Unicode, so a lookalike must also be shown as `xn--…`.
- **Log filters:** a filter AdGuard doesn't know is **ignored without an error** and everything comes back: never send a parental category to
  the official log, never offer a company without a name; compare row counts live before adding a filter. `…/update` only knows recent
  requests (AdGuard plan 10.2, `docs/API.md` §3.3).
- **Statistics:** both sources give the same numbers, except "Last hour"; the change against the previous period exists only for the **whole account**
  (`stats/dashboard` ignores server and device filters), so never show it beside one server's number; `UNKNOWN_COUNTRY` as the only country needs
  a second one that never occurs (`ZZ`) in the website's call (`docs/API.md` §3.3, plan `2026-12-23-adguard-stats.md`) [live 2026-12-23].
- **Equal totals don't make equal rows** [live 2026-12-24]: `stats/general` leaves out companies without a name and its five countries aren't exact. Compare the rows of a list too, and add them up. Its complete sources: private
  `stats/companies` or official `companies/detailed` (never official `stats/companies`), official `stats/countries` (never `traffic_geo`); all rows come with `limit=1000`, so sort on the phone (`docs/API.md` §3.3 "Companies and destinations, measured").
- **A number and its way to Logs count the same time:** the official "Last hour" starts at a full clock hour, so its log filter starts there too (`forStatsPick(…, sinceMillis)`; a row of 87 opened 42 requests before) [live 2026-12-24].
- **"Protected" is a claim:** the account's switch overrides every server and device, and only the private `account/settings` shows it; the official API goes on saying
  `protection_enabled: true` [live 2026-12-24]. With an API key the app never says that something is protected; a known "off" stays until a read says otherwise, a known "on" doesn't outlive a failed read. A missing `protection_enabled` is unknown, not off.
- **A 200 is not proof of a write:** `PUT account/settings` answers 200 to `{}` and to `null` and changes nothing, and Gson leaves `null` out: request fields that must be sent are non-null. After an
  unclear answer "off" may stay "off", but "on" becomes unknown (`protectionAfterChange`). A read on its way when a change starts is dropped and done again; words follow answers, only the switch follows the tap; before
  saying "protected" after switching something on, all three switches are read again. DNS answers follow a switch 4–15 s later [live 2026-12-24].
- **Protection on isn't filtering** [live 2026-12-26]: with Blocklists, Security, Parental control and User rules off, nothing is blocked and every protection switch still says on. And switching protection **on** wakes the user rules, so it can cut the app off like a new rule; Access refuses with protection off too (`docs/API.md` §3.5 "Page switches and protection, measured").
  So "protected" also needs `AdGuardServer.filtersNothing == false`, and whatever puts this phone behind a server's rules looks first (`protectionCutsOff`, `movingCutsOff`).
- **The category "Software" blocks `api.adguard-dns.io`** [live 2026-12-27] and sleeps while Parental control or protection is off, and during a pause (`docs/API.md` §3.5 "Parental categories, measured"). Of every new action ask: can the server refuse AdGuard's own address **afterwards**? Not only when something is switched
  on: ending a pause was forgotten in 8b.1 and found by the review. The answer belongs into `AdGuardServerGate`, so that all callers ask. **Never write categories officially:** the list is replaced, and an unknown id empties it with a 200.
- **A row that leads to a page with another parent** needs its way back (`SettingsDetour`, `backFromAdGuardPage`; for Home `homeFrom` in `MainActivity`): walk there **and back** when reviewing (forgotten for Home in 8b.3).
- **A new AdGuard page** also goes into `onAdGuardPage` (`SettingsTabRouter`), or it stays open after the sign-in has ended (forgotten in 8b.1).
- **Show from what is kept, decide from a fresh read** (review of 8.3): a change that can't be taken back is judged by what AdGuard has at that moment, read under the write lock, never by what the screen was drawn from; no answer counts as the worse case (`lookFirst` on Home, the device page and the server group).
- **Numbers per server or device:** official `stats/devices`, added up by server; never the private `dashboard/dns_servers`, which carries passwords (same numbers, `docs/API.md`
  §3.3 "Home, measured"); only the last hour is counted differently [live 2026-12-24].
- **From one tab to another:** set the other tab's ViewModel first (`AdGuardLogsViewModel.show(filter)`, same `viewModel` key), then select the tab; `backTab` leads back.
- **An event is collected where its screen can't take it away** (2026-12-31): choosing an account from an arrow makes the arrow leave the screen, and an event collected beside it is lost. `MainActivity` collects `AccountsViewModel.events` for every place.
- **The app sits behind the server it configures:** with Private DNS on, an Access entry or a user rule that covers this phone or `api.adguard-dns.io` cuts DNS Hub off from undoing it [live 2026-12-24]. Such a change asks first and says the way back (Private DNS off, remove,
  on again): compare the state **before and after** (`accessRisk`, `userRulesCutOff`), for a switch or a deleted exception locks out just as well. Refused by Access isn't blocked: an error, and in no log. An entry `example.com` covers only that name (`docs/API.md` §3.5).
- **Stored isn't in force:** an AS number above 2147483647 in an Access list is stored with a 200, and AdGuard's DNS servers then take over **no** change to that server any more [live 2026-12-25]. A live check of a setting ends with a real DNS request that shows its effect, polled for 20 s, with a
  control beside it; a re-read alone would have missed this.
- **Advanced settings** [live 2026-12-25, `docs/API.md` §3.5]: never show a link for automatic connection unless `auto_connect_devices_enabled` is known to be on (`linkState`, never the switch's value: that may be a tap on its way, or old after a failed read): off, the link answers **unfiltered without an error**. A server can't have the blocking answer `NONE`; leave out an empty
  address, never send `""`. After any change AdGuard's servers can disagree for up to 17 s: poll until the answers agree.
- **An unknown address isn't an error** [live 2026-12-25, DoH]: AdGuard answers a removed device, a deleted server's link or a wrong id like a public server **without filters**. So whatever removes or replaces an address (device, server, password, import, reset) first says which devices would stay online unfiltered, this phone
  above all. Deleting a server also deletes the devices added by a link (`tls://<type>-<serverId>-<name>.…`), whatever the spec and the website say; AdGuard refuses to move them (`docs/API.md` §3.5 "Servers, measured").
- **"Deny other protocols" denies nothing** [live 2026-12-26, DoH]: with `detect_doh_auth_only` on, a device's normal addresses answer unfiltered, without an error, in no log; an old or wrong DoH password does the same. So "protected" needs it known to be off, and AdGuard's own sentences about both aren't taken over.
  The address with the password is passed on exactly as AdGuard sent it (percent-encoded), and the app never calls the password a protection.
- **After an unclear answer the worse case counts:** "unknown" isn't "fine". Said for the switches (`protectionAfterChange`), forgotten twice for "Deny other protocols" (2026-12-26): once in the rule for Home, once after a write whose read failed (`afterUnclear`). For every new field ask what the page offers while it is unknown.
- **"On" isn't "works"** [live 2026-12-27]: a custom blocklist over the rule limit is stored as `enabled: true` and blocks nothing, so it is no reason to say "protected". A new list reaches all of AdGuard's servers only after some minutes: wait 5 before judging a DNS answer. And `filtering_info` answers `NONE` for everything while protection is off,
  and 503 for a name Access refuses: neither is "not blocked". That 503 comes only after 30 s, when the app has long given up: **a unit test with a prompt answer proves nothing about time**, so a live check also measures how long an answer takes (`docs/API.md` §3.5 "Custom blocklists, measured", "Check a domain, measured").
- **Own blocklists** (Slice 8b.2): nobody can see all that is in one, so whatever switches one **on** asks (`exceptionOffer`), and whatever takes the rule `@@||adguard-dns.io^` away asks too (`userRulesRisk`). A new way to do either has to call them. `AdGuardServer.filtersNothing` has three answers: `null` promises nothing.
- **Two right parts can meet wrongly** (review of 8b.2): "is the rule in force?" says no to one that is switched off, "add the rule" refuses it because it is there. For every "make sure that X" test three starts: missing, there, there but off.
- **Undo is a second way through every question** (review of 8b.4a): what a question offers (an exception, a look first) has to hold there too, and a way back whose last read failed still has to notice later changes. For every *Undo* test: with each answer of its question, and with each read around the change missing.
- **Never leave a move to AdGuard** [live 2026-12-25]: devices it moves itself when their server is deleted are unfiltered from 15 s on, though every read says "protected". Move them first (`PUT devices/{id}`), read that none is left, then delete (`AdGuardServersViewModel.moveDevices`). The same is likely for whatever
  AdGuard does to many devices at once (C4): ask real DNS for at least 30 s; no API answer shows it.
- **Live checks try every kind:** "devices are moved" was written down as measured after a test with one kind of device. A check of filtering needs a name that differs with and without a filter (`mask.icloud.com`; not `use-application-dns.net`, refused by AdGuard's unfiltered servers too) and a control beside it.
- **A settings file is never sent as it came** [live 2026-12-29]: AdGuard's import takes a missing switch for "off", so `{}` answers 200 and leaves the server without protection. Lay it over the server's fresh export; leave out unknown categories (200, all off); refuse `StopsServer` entries. Whatever a page refuses, a file can bring in past it.
  The export link needs no sign-in and shows the settings live: a secret, opened at once, never kept (`docs/API.md` §3.5 "Server actions, measured"). The same holds for the link to the log's file.
- **The account decides what every page can show** [live 2026-12-30, `docs/API.md` §3.9 "Account settings, measured"]: with "Log DNS requests" off the statistics stop too; with log retention "None" only the log stops, though the switch says on; the parental pause schedule runs on the account's time zone. A shorter retention deletes at once and for good: ask after a
  **fresh** read, and never offer *Undo*. Check a page with these states, not only with a default account: three built pages said something false.
- **A question goes with its page** (review of C6.1): one that comes after a look at AdGuard can arrive when the user has gone back, and then opens on the next visit, with a button that deletes. `pageLeft` (not on rotation) ends the look and the question, never a change that was sent.
- **Which rule wins:** an unblocking user rule beats every blocking rule without `$important` and every protection tried, safe search included [live 2026-12-23,
  `docs/API.md` §3.5]: say what stops applying before the app writes one; never offer a block rule under an own unblocking rule.
- **Query log:** status and source together say what happened (adult sites are `MODIFIED`, not blocked); rows have no unique
  id; the next page is the entry after `current` (`docs/API.md` §3.3, AdGuard plan §0.16).
- No remote icons on AdGuard screens; never `nextDnsFaviconUrl` for AdGuard data.
- The parental schedule is a **pause** schedule (times parental control is off); wording never says "block".
  `daily_schedule` is a list AdGuard **replaces whole** (a day left out is deleted, a repeated day silently keeps only
  its first entry, an empty day is dropped) [live 2026-12-19]: it changes only through `editServerList`, the app
  never sends a repeated or empty day, and a schedule it can't send back whole is read-only (AdGuard plan §0.13 K1–K3).
- Counters (`queries`, `blocked`, `used`) are `Long`.

---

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
| Native trackers | `privacy/natives` | none | NextDNS only |
| Custom rules | denylist / allowlist (domains) | user rules (AdGuard syntax) | NextDNS: two domain lists. AdGuard: one "Rules" screen with "Block domain"/"Allow domain" helpers that write `\|\|d^` / `@@\|\|d^` |
| Rewrites | `/rewrites` | user rules `$dnsrewrite` | NextDNS only (AdGuard: later, via rules) |
| Parental | safe search, YouTube, services, categories, recreation time (= allowed time) | safe search, YouTube, adult sites, services (+ 12 groups), categories (readable only through the private API, §3.9), pause schedule (= parental control off = allowed time; corrected 2026-11-28) | shared toggles and service list; both schedules mean "time when blocking is relaxed", so the editors can share a layout; each keeps its service's word ("recreation" / "pause") |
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

1. AdGuard, **answered 2026-11-28** [live]: free-account access (yes); `dns_over_tls_url` (`tls://<id>.d.adguard-dns.com`);
   `stats/time` units (ms) and buckets (hourly/daily); `blocked_filtering_categories` read-back (private API only);
   query-log `pages`; locale header (`Accept-Language`); `dns_proto_type` (string); 2FA-required answer; token
   lifetime (7 days); refresh keeps the refresh token and kills the old access token.
   **Answered by write tests on a throwaway server, 2026-11-28:** settings PUT is partial; `filter_list` and `rules`
   are replaced; private per-item writes work (one answers 500 yet applies); `revoke_token` (query form) works;
   foreign `X-Account-Id` → 403. **Answered 2026-12-01** [live]: an API key gets 401 on the private API.
   **Still open:** wrong-2FA-code answer (AdGuard trusted the recently verified client); account switching via
   `X-Account-Id` and VIEWER writes (need a team account). **Answered 2027-01-01** [live]: the `requests` limit counts by calendar month (§3.3 "Home, measured").
2. AdGuard private API (§3.9): no stability promise; check the paths the app uses at the start of each AdGuard task
   (drift script, plan §5.9).
3. AdGuard: rate limits (not stated anywhere; watch for 429 `TOO_MANY_REQUESTS`).
4. NextDNS: how stable are the undocumented endpoints? Partial answer [src, git history]: `NextDnsCookieAuthApi.kt`
   (login) last changed 2026-07-08 (`322bced`) and `NextDnsApi.kt` 2026-08-16 (`979ae39`, additions). So there was
   no login change in ADNS for ~4.5 months up to 2026-11-23. That shows ADNS didn't need to change; it doesn't
   promise anything from NextDNS.
5. Both: what happens to a session/key when the user changes the password on the web?
6. NextDNS: does `GET /accounts/@me/usage` accept an API key? And do the writes ported on 2027-01-01 work (new profile, copy, CSAM switch)? Needs a NextDNS account for testing (§2.5).
