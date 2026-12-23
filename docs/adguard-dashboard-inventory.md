# AdGuard DNS web dashboard: page inventory (2026-11-28)

What every page of AdGuard's web dashboard shows, how it shows it, which requests it makes, and how DNS Hub
represents it natively. This is the "parity" reference for the AdGuard plan
(`docs/superpowers/plans/2026-11-26-adguard-dns-integration.md`, revision 2026-11-28).

## Contents

1. [How this was collected](#1-how-this-was-collected)
2. [Global frame](#2-global-frame)
3. [Pages](#3-pages)
4. [Option lists (enums and their labels)](#4-option-lists-enums-and-their-labels)
5. [What we learned that changes the plan](#5-what-we-learned-that-changes-the-plan)
6. [Strings: what we may reuse](#6-strings-what-we-may-reuse)

---

## 1. How this was collected

All on **2026-11-28** with the owner's own account (free **Starter** plan, one server, two devices), owner's
permission, **read-only**:

| Source | What | Label |
|---|---|---|
| Public dashboard bundle `https://st2.adguardcdn.com/dns-website-da70305c…/js/dashboard.min.js` (1.44 MB) | route table (31 routes), every API call with its method and query parameters (128 call sites, 126 distinct operations), enums, `serialize()` bodies of writes | **[bundle]** |
| Headless Chromium, signed in to `https://adguard-dns.io/en/dashboard/` | full-page screenshot + visible text of 30 routes, the API calls each page made, the dashboard's English string table (`window.LOCALES.en`, **1,733 strings**) | **[site]** |
| Official API `https://api.adguard-dns.io/oapi/…` with an OAuth token from the password grant (+2FA) | every read-only operation of OpenAPI **v1.17.4** (unchanged since 2026-11-26) | **[live]** |
| Private dashboard API `https://api.adguard-dns.io/api/v1/…` with the **same** token | 45 read-only operations | **[live-private]** |

**Read-only guard.** After sign-in the crawler aborted every non-GET request to `/api/` and `/public_api/`. Three
were stopped: opening *Setup ID* sends `POST /api/v1/dns_servers/{id}/setup_id`, opening *Device → Edit* sends
`POST /api/v1/devices/{id}/setup_id`, opening *Automatic device connection* sends
`POST /api/v1/dns_servers/{id}/auto_connect_address`. **Merely opening those pages creates something** on the
account; DNS Hub must not copy that (open → read only; create on an explicit tap).

The raw responses, screenshots and the string table stay in the session scratchpad (personal data, AdGuard's text);
nothing of them is committed except scrubbed test fixtures (`app/src/test/resources/adguard/`).

## 2. Global frame

- **Sidebar** [site]: account switcher ("My DNS account", e-mail, ›) · Dashboard · Statistics · Traffic destination
  · Companies · Query log · Servers · Settings · Billing · promo card · All products ↗ · Support ↗.
- Every page loads [site]: `GET /api/v1/accessible_accounts`, `/account`, `/account/settings`, `/account/survey`,
  `/account/license/tariffs`, `/dns_servers`, `/user/settings`; most pages also `/account/trial`.
- **Time range** selector on Home, Statistics pages, Servers, Devices: Last hour · Last 24 hours · Last 7 days ·
  Last 30 days · Last 90 days (`LAST_HOUR_1 … LAST_DAYS_90`) [bundle]. A **refresh** button (↻) on stats pages.
- Pages for one server carry a breadcrumb `Servers › <server> › <page>` [site].
- Settings that need a paid plan show a link "Upgrade to Team or Enterprise to use this feature" [site].
- Settings under a disabled group show a banner "This setting isn't applied because Parental control is disabled"
  with an **Enable** button [site].

## 3. Pages

Each block: **Shows** (layout as seen) · **Controls** · **Requests** [site] · **Native** (how DNS Hub shows it;
"O" = official API, "P" = private API, plan D16).

### 3.1 Dashboard (`/dashboard/`)
- **Shows:** title "Home"; account protection switch "Protection is enabled"; a warning banner when *this browser's*
  device isn't using AdGuard DNS ("This device is not protected — connect it to AdGuard DNS", "Connection
  troubleshooting", **Connect device**); a usage strip *Requests 829 of 300K · Devices 2 of 5 · Servers 1 of 2* with
  progress bars, plan name ("Starter plan / Free") and **Buy**; a card with two tabs **Blocked requests "0 of 164"**
  and **Companies "7"** with the change against the previous period ("- 30 % ↓"), a bar chart per hour (per day for
  7/30/90 days) and "View all statistics"; section **DNS servers**: per server a card with name, "Blocked 0 of 164
  requests", protection switch, links *Server settings · Blocklists (1) · User rules (0) · All devices*, a device
  search box, a table *DEVICES n | REQUESTS | BLOCKED | COMPANIES* with a per-device protection switch, device type
  icon, name, numbers as links, *Statistics* and *Settings* links; a **Connect device** footer button.
- **Requests:** `stats/dashboard?timespan`, `dashboard/dns_servers?timespan&limit&devices_per_server_limit`,
  `filters?language`, `account/trial`.
- **Native:** Home tab "Connected" card (plan §2.3) gains the **usage strip** (O `account/limits`), the **change vs
  previous period** (P `stats/dashboard.time_stats.prev_overall_stats`) and the **server cards with device rows and
  switches** (P `dashboard/dns_servers`, writes O `PUT /devices/{id}/settings`). Account protection switch:
  P `account/settings.protection_enabled` (no official field). "This device is not protected" = our own check of
  the phone's Private DNS hostname against the devices' DoT names (no web probe). No Buy/promo.

### 3.2 Statistics (`/statistics/general`)
- **Shows:** filters **time · server · device · country** (dropdowns "All servers", "All devices", "All countries");
  card "Requests, last 24 hours" with bar chart and "Blocked 0 (0%) out of 164 requests"; cards, each with a ⓘ
  tooltip and a "see more" link: **Requests types** (Advertising, Trackers, Social media, CDN, Other: count link +
  %), **Top companies** (icon, name, requests, blocked (%), "See all companies"), **Top destinations** (country flag,
  "Unknown destination", "Not applicable", count, blocked (%), "Traffic destination"), **Top domains** (icon, domain,
  requests, blocked (%), "Query log"), **Top categories blocked**, **Top clients** (ASN, country, network name,
  requests, blocked), **Top blocklists**, **Encrypted requests** ("164 Encrypted / 164 All requests", bar, "100%
  encrypted"). Empty card text: "Not enough data. Keep using your device to see statistics here".
- **Requests:** `stats/general?timespan&dns_servers&devices&countries`, the four `…_filter/selector` lists,
  `filters`, `filters/custom`.
- **Native:** Stats tab for AdGuard. One P `stats/general` call feeds all cards (exact website numbers, one
  request); O per-dimension endpoints (`stats/domains`, …) for "see all" lists with cursor paging. Filters as
  chips/sheets: period, server, device, country. Cards reuse `TotalQueriesCard`/`WavyLineChart`/list cards. Icons:
  **no remote icons** (P responses carry `icons.adguard.org` URLs; we never load them, plan §3.6): letter badges and
  flags. Numbers tap → Logs pre-filtered (as the website links to the query log).

### 3.3 Traffic destination (`/statistics/traffic`)
- **Shows:** same four filters; a world map with circles sized by requests per destination country and arcs from the
  client's location (pin).
- **Requests:** `stats/traffic_geo?timespan&dns_servers&devices&countries`.
- **Native:** a **ranked list** of destination countries (flag, name, requests, blocked, share bar), not a map (no
  map library in our stack, CLAUDE.md §7; a list is also accessible). Source P `traffic_geo` (or O
  `stats/countries`).

### 3.4 Companies (`/statistics/companies`)
- **Shows:** four filters; **Top requested company** card (name link + its request types with % ) and **Top blocked
  company** card; table **Top companies** with sort "Top requested companies first / Top blocked companies first",
  columns *COMPANY · DOMAINS · REQUESTS · BLOCKED · TOP REQUESTED DOMAIN · TOP BLOCKED DOMAIN*, pager with "Rows per
  page: 10".
- **Requests:** `stats/companies?timespan&…&sort&limit&cursor` (`sort` = `QUERIES`/`BLOCKED` [bundle]).
- **Native:** Companies screen from the Stats tab: the two highlight cards, a sort toggle, an endless list (cursor
  paging) whose rows expand to domains count and top domains. O `stats/companies/detailed` has the columns; the
  **blocked-first sort** and the per-company request types exist only in P.

### 3.5 Query log (`/statistics/query`)
- **Shows:** "Auto refresh" switch + interval (30 s) + "Refresh" + "Last refreshed: 09:19:31" + "Hide filters";
  filters **Search · Period (date range picker) · All devices · All countries · All statuses · All types · All
  companies · All servers · All categories**; columns *Status* (chip PROCESSED/BLOCKED/…) · *Request* (protocol
  icon, lock = encrypted, domain) · *Company* · *Device* · *Date* (time + date) · *Client* (ⓘ + ASN) · ⋮ menu.
- **Requests:** `query_log/scrollable?time_from_millis&time_to_millis&cursor&limit&dns_servers&devices&countries&companies&statuses&categories&parental_filtering_categories&search`,
  the filter selectors, `dns_servers/settings/user_rules`, `dns_servers/settings/web_services`, `filters`.
- **Native:** Logs tab (ADNS layout): status icon + domain + time + device + reason line; detail sheet with all
  fields (company, protocol, request type, response code, DNSSEC, client network/ASN behind "Show network details");
  filters: search, period, status, device, server, country, company, category; actions **Block / Allow domain**
  (user rule), Copy. Auto refresh = pull-to-refresh plus an optional 30 s refresh while the screen is visible.
  Source: O `query_log` (documented) joined with names, or P `query_log/scrollable` (inline company and device names,
  `unique_id`, parental-category filter). Plan D16 decides.

### 3.6 Servers (`/servers`)
- **Shows:** time selector, ↻, "+ Create server", search, table *Name · Requests · Blocked · Devices* (links).
- **Requests:** `dns_servers/detailed?timespan&limit&cursor&search`.
- **Native:** server sheet/list (context chip, plan §2.1) with per-server requests/blocked/devices; create, rename,
  delete (O).

### 3.7 Server settings (`/settings/server`)
- **Shows:** breadcrumb; **General:** Server name (✎), Devices "Connected: 2" ›, Blocklists "Enabled: 1 of 1" › +
  switch, Security "Fine-tune your DNS security settings" › + switch, Parental control "Block unwanted content,
  enforce safe search, and set a schedule for Parental control" › + switch, User rules "Enabled: 0 of 0" › + switch;
  **Advanced:** Access settings "Configure clients and domains" › + switch, Setup ID "Connect devices to your DNS
  server through the AdGuard DNS app using this setup ID" ›, Connect devices automatically (switch, "Link generator
  and instructions"), "Respond to blocked domains" dropdown (Default · Zero IP address · REFUSED · NXDOMAIN · Custom
  IP), "TTL of the blocked request (seconds)", checkboxes Block access to iCloud Private Relay · Block Firefox canary
  domain · Force preflight mode for prefetching in Chrome · Log IP addresses (each with ⓘ); **Actions:** Export
  settings · Import settings · Clear statistics · Clear logs · Reset settings · Remove all devices (last four red).
- **Requests:** `dns_servers/{id}`, `dns_servers/{id}/settings`, `filters`.
- **Native:** the Settings tab's server group, same order and grouping (General / Advanced / Actions), rows from the
  AdGuard registry (O settings). Export/Import/Reset/Clear/Remove-all: P (destructive ones behind
  `DestructiveConfirmationDialog`).

### 3.8 Security (`/settings/security`)
- **Shows:** master switch; "Fine-tune your DNS security settings"; checkboxes with descriptions: Block malicious,
  phishing, and scam domains · Block newly registered domains ("…registered less than 30 days ago…") · Protection
  against typosquatting · Protect against IDN homograph attacks; "Respond to blocked domains" (paid).
- **Native:** registry page (O `safebrowsing_settings`).

### 3.9 Blocklists (`/settings/blocklist`)
- **Shows:** master switch; **General** "Rules: 196K / Blocklists: 1", "Manage blocklists" (picker of the 66
  lists by category), each enabled list: checkbox, name, "196K rules, Updated 1 hour ago", description, Homepage ·
  Source links; **Custom** "Update all", "Rules: 0 of 100", "Custom blocklists: 0", "+ Add custom blocklist".
- **Requests:** `filters?language`, `filters/custom`, settings.
- **Native:** Filter lists screen (plan §4.4): enabled lists first, "Manage" opens all lists grouped by category with
  search; per-list toggle (P `PUT settings/filters {filter_id, enabled}` [bundle] — one item, no list overwrite);
  custom lists: list, add by URL (preview), remove, sync (P).

### 3.10 User rules (`/settings/userrules`)
- **Shows:** description + "Learn more about DNS filtering rules"; "Add new rule", "Open editor", Import, Export;
  empty state "You have no user rules yet. Add a rule to block unwanted domains."; "Rules added: 0 of 100" +
  Upgrade; **Check a domain**: device picker + domain field + Check.
- **Requests:** settings, `stats/devices_filter/selector?dns_server_ids`; check = `devices/{id}/filtering_info?domain`.
- **[site 2026-12-18]:** each rule row: checkbox (on/off; off is stored as `!rule<rule>`), text, status
  *Blocked* / *Unblocked* / *Custom*; comments (`!`/`#`) with a speech-bubble icon and no checkbox. "Add user rule"
  dialog: type picker *Block domain · Unblock domain · Add custom rule · Add comment*; field "Domain name or IP
  address" (placeholder `example.org, 192.168.1.0`), invalid input greys out the button; new rules go first.
  "Open editor" = "User rules editor", a line-numbered text area with Save, Import, Export and "You can create N
  rules". "Rules added: N of 100" counts the whole account. Writes: private `PUT /api/v1/dns_servers/{id}/settings`
  with `{"user_rules_settings":{"enabled":…,"rules":[…]}}`.
- **Native:** Rules screen (screens design §7.8, revised 2026-12-18; plan `2026-12-18-adguard-user-rules.md`);
  Import/Export/editor after M1 (8.5b); "Check a domain" (P `filtering_info`, read-only) in 8b.

### 3.11 Parental control (`/settings/parental`, `/schedule`, `/services`, `/categories`)
- **Shows:** master switch; **Pause schedule** "Set when to pause Parental control" ›; **Settings:** Block adult
  websites · Safe search ("…Google, Bing, DuckDuckGo, Yandex, Pixabay, Brave, and Ecosia") · YouTube restricted mode
  (switches); Block popular services and websites ›; Block websites by category ›; Respond to blocked domains (paid).
- **Pause schedule:** Monday…Sunday, each "No pauses" and +; "Add pause" / "Edit pause".
  **The schedule says when parental control is paused** (the plan's §4.5 wording "Block during these times" was
  wrong).
- **Services:** group chips (AI · CDN · Dating · Gambling, betting · Gaming · Messaging · Privacy tools · Shopping ·
  Social networks · Software development · Streaming · Web hosting), then 141 services with icon + switch.
- **Categories:** 25 switches (Adult content … Weapons, explosives, pyrotechnics).
- **Requests:** `settings/parental` (P; includes `blocked_filtering_categories` and `blocked_groups`, which O
  cannot read), `settings/parental/schedule`, `dns_servers/settings/web_services` (P; adds `group_name`),
  `dns_servers/settings/filtering_categories`.
- **Behaviour [site and bundle 2026-12-19, throwaway server]:** the group chips only **filter** (a tap sends
  nothing); a service switch sends P `PUT …/parental/web_services {id, enabled}`; the schedule's Add pause dialog has
  Start/End (hours 0–23, minutes 0–59), All day ("This will remove all existing pauses for this day"), and End ≤ Start
  saves two periods on two days ("This pause goes into the next day…"), with one P `PUT …/parental/schedule/{DAY}
  {periods}` per day; overlaps are refused with the days named; + is hidden on an all-day day and disabled at 5. With
  Parental control off, the main page is unchanged and the sub-pages show "This setting isn't applied because
  Parental control is disabled" + Enable. Website order of the server settings: Devices, Blocklists, Security,
  Parental control, User rules, Access, Setup ID.
- **Native:** Slice 8.7 (plan `2026-12-19-adguard-parental.md`): Parental page (registry switches; categories row →
  website), Services (search + switches, letter badges, D13; official complete-list writes), Pause schedule (as the
  website, one official write per change). 8b: categories page, group chips (filter only).

### 3.12 Access settings (`/settings/access`)
- **Shows:** "Your DNS server will only accept a request if it is allowed by the rules below. Denied requests don't
  show up in the Query log, and we don't charge for them"; Block known scanners; text areas Allowed clients /
  Disallowed clients ("IP addresses, AS numbers, or CIDRs, one per line", "Examples: 1.1.1.1, AS1234,
  192.168.0.0/24") and Disallowed domains ("Domain names, wildcards, or DNS filtering rules…", "example.com,
  *.example.com, ||example.com^"); Save; "Access rules added: 0 of 100".
- URL `/settings/access?server_id=<id>`; a wrong client shows "Invalid rule: <value>" and nothing is sent; after saving:
  "Access settings updated" [site 2026-12-23].
- **Native:** Slice 8.4 (O `access_settings`; facts in `docs/API.md` §3.5); ASN form **`AS1234`**.

### 3.13 Setup ID (`/settings/setup-id`)
- **Shows:** a setup ID for the AdGuard DNS app (generated by `POST …/setup_id` on open — blocked here, so no
  content was captured).
- **Native:** later (needs a write; only on an explicit "Create setup ID" tap).

### 3.14 Devices (`/settings/devices`) and Device settings (`/settings/device`)
- **List shows:** time selector, Connect device, table *Name · Requests · Blocked · Connection protocol ·
  Last activity* ("DNS-over-HTTPS", "November 28, 2026 9:12 AM", "–").
- **Device shows:** protection switch; Device type; Device name; "Connected to Default server" (server picker);
  **Connection information** (Latest activity, Connection protocol, "Reconnect device", test page hint);
  **Encrypted DNS server addresses** (DoH; DoH with authentication + "Regenerate address" + "Deny other protocols";
  DoT; DoQ); **Plain DNS server addresses** (Dedicated IPv4 (Assign / Upgrade), Dedicated IPv6 (two addresses),
  Linked IPv4 ("Link IP address", relink note)); **Actions:** Clear logs · Clear statistics · Remove device.
- **Requests:** `dns_servers/{id}/devices_detailed?timespan&limit` (list), `…/devices_detailed/{device}` (detail),
  `public_api/v1/configure/{device}`, `dedicated_addresses/ipv4`, `devices/{id}/dedicated_addresses`,
  `devices/ddns`.
- **Native:** plan §4.9 + the per-device stats columns (P `devices_detailed`) and protocol; addresses with copy and
  share; "Use on this phone". **Secrets:** the DoH-with-auth URL contains a password and `linked_ip_bind_url`
  contains a bind token: shown only on tap, never logged or cached (plan AG-21).

### 3.15 Connect device (`/settings/device/add`, `/settings/device/edit`, `/settings/device/connect`)
- **Add:** "Step 1 of 2 · Set your device · Device type · Device name · Next".
- **Edit (after add):** "Your Android device was added. Let's connect it to AdGuard DNS" with three ways: Use
  AdGuard apps · Configure AdGuard DNS manually · Use DNS server addresses; "I've connected the device".
- **Automatic device connection:** link format `https://d.adguard-dns.com/dns-query/<type>-<serverId>-<name>`,
  `tls://<type>-<serverId>-<name>.d.adguard-dns.com`; types `win mac adr ios lnx rtr stv gam otr`; name ≤ 64 chars,
  letters/digits/hyphens, space = `-`, hyphen = `--`; a link generator.
- **Native:** for Android the relevant path is ours: create device (O) → "Use on this phone" writes Private DNS
  (plan §3.7). The auto-connect link generator is a pure function (tested) shown in "Set up other devices".

### 3.16 Account (`/account`) and sub-pages
- **Account shows:** e-mail; Account type "Home"; "Receive stats reports by email" switch; **Logs and Statistics:**
  Log DNS requests switch, Log retention ("Last 90 days"), Statistics retention, Time zone ("(UTC±hh:mm)
  <Region/City>"); **Advanced:** Rate limit ("Current rate limit: Default"), Custom domains ›, Dedicated IPv4
  addresses ›; **Actions:** Export logs ("Send a ZIP file to <e-mail>"), Clear logs, Clear statistics.
  Requests: `account/settings`, `account/timezones`, `custom_domains`, `account/member_settings`,
  `account/members`, `query_log/download`.
- **Dedicated IPv4 / Custom domains:** explanations + "Upgrade plan" on Starter.
- **Members** (Team plans), **DNS accounts** list ("Owner"), **Select DNS account** (account switcher).
- **Billing:** "Starter, free", usage lines (requests, devices, servers, rules), Buy subscription.
- **User preferences:** e-mail, Interface theme (System/Light/Dark), Language, **API keys** (list, Create API key),
  "AdGuard account settings" ↗, Log out.
- **Native:** Account page (plan §4.12) = label, e-mail, plan + expiry, usage bars, **logs & statistics settings**
  (P `account/settings`: query log on/off, retention, statistics retention, time zone, stats e-mails), custom
  domains and dedicated IPs (read-only lists + website link on Starter), account switcher (O `accounts`,
  `X-Account-Id`), API keys (P list/create/delete — useful: lets a password user create a key), sign out. Billing,
  theme, language, survey, trial and promo: **not in the app** (website link "Manage plan").

## 4. Option lists (enums and their labels)

| Enum (API) | Values → website label [site] |
|---|---|
| timespan | `LAST_HOUR_1` Last hour · `LAST_HOUR_24` Last 24 hours · `LAST_DAYS_7` Last 7 days · `LAST_DAYS_30` Last 30 days · `LAST_DAYS_90` Last 90 days |
| blocking mode | `NONE` Default ("Display AdGuard DNS block page") · `NULL_IP` Zero IP address · `REFUSED` · `NXDOMAIN` · `CUSTOM_IP` Custom IP |
| filtering status | `NONE` Processed · `REQUEST_BLOCKED`/`RESPONSE_BLOCKED` Blocked · `REQUEST_ALLOWED`/`RESPONSE_ALLOWED` (allowed by a rule) · `MODIFIED` Modified · `UNKNOWN` |
| filtering source | `FILTERS` Filter rule · `USER_FILTER` User rule · `SAFEBROWSING` Browsing Security · `PARENTAL_SAFE_SEARCH` · `PARENTAL_YOUTUBE` · `PARENTAL_ADULT` · `PARENTAL_BLOCKED_SERVICE` · `PARENTAL_FILTERING_CATEGORY` · `PARENTAL_SCHEDULE` · `NEWLY_REGISTERED_DOMAINS` · `TYPOSQUATTING` · `HOMOGLYPH` (IDN homograph) |
| category type | `ADS` Advertising · `TRACKERS` Trackers · `SOCIAL_MEDIA` Social media · `CDN` · `OTHERS` Other |
| device type | `WINDOWS` `MAC` `ANDROID` `IOS` `LINUX` `ROUTER` `SMART_TV` `GAME_CONSOLE` `UNKNOWN` (Other) |
| protocol | `DOH` DNS-over-HTTPS · `DOT` · `DOQ` · `PLAIN_UDP`/`PLAIN_TCP` Plain DNS · `DNSCRYPT_*` (deprecated) |
| retention | `HOURS_24` · `DAYS_7` · `DAYS_30` · `DAYS_90` (+ none = logging off) |
| companies sort | `QUERIES` Top requested companies first · `BLOCKED` Top blocked companies first |
| parental categories (25) | adult, anon, audio, bank, blog, comm, dating, drugs, email, finance, forum, gambling, games, job, news, payment, profanity, religion, search, social, software, store, video, violence, weapons |
| service groups (12) | `ai` `cdn` `dating` `gambling` `gaming` `hosting` `messenger` `privacy` `shopping` `social_network` `software` `streaming` [live-private `blocked_groups[].group_name`, `web_services[].group_name`] |

## 5. What we learned that changes the plan

1. **The official sign-in token also works on the private API**, on the already-allowed host
   `api.adguard-dns.io` (`/api/v1/…`) [live-private]. No new host, no second sign-in.
2. The private API holds most parity data the official one lacks: parental categories and service groups
   **readable**, per-item list writes, previous-period totals, encrypted share, top clients (ASN), traffic geo,
   blocked-first company sort, inline names in the query log, account log/statistics settings, custom filter lists,
   clear/export/import/reset, linked IP, DDNS, DoH password, API keys, members, custom domains.
3. **Schedule = pause** parental control (not block).
4. Free (Starter) accounts can use the API; limits on Starter: 300 K requests/month, 5 devices, 2 servers, 100
   user rules, 100 access rules, 0 dedicated IPv4 [live].
5. Opening three website pages creates server-side objects: DNS Hub creates only on an explicit tap.
6. Responses contain **secrets** (DoH password in `dns_over_https_with_auth_url`, IP-link token in
   `linked_ip_bind_url`/`linked_ip_status_url`/`ddns_domain_bind_url`) and **remote icon URLs**
   (`icons.adguard.org`): never logged, never loaded.

## 6. Strings: what we may reuse

AdGuard's dashboard text is AdGuard's work (same question as D6 for NextDNS). DNS Hub writes **its own** strings in
`strings.xml`: short functional labels that any app would use ("Blocked", "Last 24 hours", "Device type") can match;
descriptions and help texts are written in our words with the same meaning. Plan decision **D15**.
