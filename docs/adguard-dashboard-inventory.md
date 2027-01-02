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
7. [Parity matrix: every operation has a place](#7-parity-matrix-every-operation-has-a-place) (2026-12-23)
8. [Walkthrough against the app](#8-walkthrough-against-the-app-2027-01-01) (2027-01-01): what is missing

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
  request); O per-dimension endpoints (`stats/domains`, …) for "see all" lists with cursor paging. The page has **no** change against the
  previous period, and its row links to the query log drop the period [site 2026-12-23]. Filters (each takes several values) as
  chips/sheets: period, server, device, country. Cards reuse `TotalQueriesCard`/`WavyLineChart`/list cards. Icons:
  **no remote icons** (P responses carry `icons.adguard.org` URLs; we never load them, plan §3.6): letter badges and
  flags. Numbers tap → Logs pre-filtered (as the website links to the query log).

### 3.3 Traffic destination (`/statistics/traffic`)
- **Shows:** same four filters; a world map with circles sized by requests per destination country and arcs from the
  client's location (pin).
- **Requests:** `stats/traffic_geo?timespan&dns_servers&devices&countries`.
- **Native:** a **ranked list** of destination countries (flag, name, requests, blocked, share bar), not a map (no
  map library in our stack, CLAUDE.md §7; a list is also accessible). Source O `stats/countries` for everybody: `traffic_geo`
  misses a third of the requests [live 2026-12-24].
- **A country on the map opens a dialog** [site 2026-12-24]: up to two company names and "+1", *View all companies* (Companies filtered by the country),
  Requests, Blocked, *View query log*. The page chose this browser's device as filter by itself.

### 3.4 Companies (`/statistics/companies`)
- **Shows:** four filters; **Top requested company** card (name link + its request types with % ) and **Top blocked
  company** card; table **Top companies** with sort "Top requested companies first / Top blocked companies first",
  columns *COMPANY · DOMAINS · REQUESTS · BLOCKED · TOP REQUESTED DOMAIN · TOP BLOCKED DOMAIN*, pager with "Rows per
  page: 10".
- **Requests:** `stats/companies?timespan&…&sort&limit&cursor` (`sort` = `QUERIES`/`BLOCKED` [bundle]).
- **Native:** Companies screen from the Stats tab: the two highlight cards, a sort toggle, an endless list (cursor
  paging) whose rows expand to domains count and top domains. O `stats/companies/detailed` has the columns. **Corrected 2026-12-24:** all rows come
  in one answer, so the blocked-first sort works for API keys too; only the request types of the two highlight cards need P. The website opens
  with blocked first. Plan `2026-12-24-adguard-companies-destinations.md`.

### 3.5 Query log (`/statistics/query`)
- **Shows:** "Auto refresh" switch + interval (30 s) + "Refresh" + "Last refreshed: 09:19:31" + "Hide filters";
  filters **Search · Period (date range picker) · All devices · All countries · All statuses · All types · All
  companies · All servers · All categories**; columns *Status* (chip PROCESSED/BLOCKED/…) · *Request* (protocol
  icon, lock = encrypted, domain) · *Company* · *Device* · *Date* (time + date) · *Client* (ⓘ + ASN) · ⋮ menu.
- **Requests:** `query_log/scrollable?time_from_millis&time_to_millis&cursor&limit&dns_servers&devices&countries&companies&statuses&categories&parental_filtering_categories&search`,
  the filter selectors, `dns_servers/settings/user_rules`, `dns_servers/settings/web_services`, `filters`.
- **Seen 2026-12-23:** the first request has no period (`query_log/scrollable?limit=20`). A click opens "Request details":
  domain, status, date / time, *Block domain*, *Create rule*, then Device, DNS server, Type (A), Country (of the answer), Request
  type (category), Company, Security ("Secured request DNS-over-HTTPS"), Response code (NOERROR), Client (country, network, ASN).
- **Native:** Logs tab (ADNS layout): status icon + domain + time + device + reason line; detail sheet with all
  fields (company, protocol, request type, response code, DNSSEC, client network/ASN behind "Show network details");
  filters: search, period, status, device, server, country, company, category; actions **Block / Allow domain**
  (user rule), Copy. Auto refresh = pull-to-refresh plus an optional 30 s refresh while the screen is visible.
  Source: O `query_log` (documented) joined with names, or P `query_log/scrollable` (inline company and device names,
  `unique_id`, parental-category filter). Plan D16 decides.

### 3.6 Servers (`/servers`)
- **Shows:** time selector, ↻, "+ Create server", search, table *Name · Requests · Blocked · Devices* (links).
- **Requests:** `dns_servers/detailed?timespan&limit&cursor&search`.
- **Dialogs [site 2026-12-25]:** "Create server" and "Server name" (one field, Save, Cancel). "Delete server?" (on the server's settings page, not for the default one): "… will be deleted along with its settings, user rules, and blocklists. All devices will be moved to another DNS
  server", a list "Move devices to this server", Delete, Cancel. Not true for devices added by a link (`docs/API.md` §3.5 "Servers, measured").
- **Native:** Settings → Server with requests, blocked and devices per server; create, rename, delete: **built 2026-12-25** (8.8, plan `2026-12-25-adguard-servers.md`), all official; the app moves the devices itself, to the server you choose.

### 3.7 Server settings (`/settings/server`)
- **Shows:** breadcrumb; **General:** Server name (✎), Devices "Connected: 2" ›, Blocklists "Enabled: 1 of 1" › +
  switch, Security "Fine-tune your DNS security settings" › + switch, Parental control "Block unwanted content,
  enforce safe search, and set a schedule for Parental control" › + switch, User rules "Enabled: 0 of 0" › + switch;
  **Advanced:** Access settings "Configure clients and domains" › + switch, Setup ID "Connect devices to your DNS
  server through the AdGuard DNS app using this setup ID" ›, Connect devices automatically (switch, "Link generator
  and instructions"), "Respond to blocked domains" dropdown (Zero IP address · REFUSED · NXDOMAIN · Custom
  IP; no "Default" here, corrected 2026-12-25), "TTL of the blocked request (seconds)", checkboxes Block access to iCloud Private Relay · Block Firefox canary
  domain · Force preflight mode for prefetching in Chrome · Log IP addresses (each with ⓘ); **Actions:** Export
  settings · Import settings · Clear statistics · Clear logs · Reset settings · Delete server · Remove all devices (last five red).
- **Requests:** `dns_servers/{id}`, `dns_servers/{id}/settings`, `filters`.
- **[site 2026-12-26]:** each switch sends only its page's `enabled`, without a question or an undo, also when a stored rule or entry then refuses AdGuard itself. "User rules · Enabled: 3 of 5" for two rules on, one off and two notes (`docs/API.md` §3.5 "Page switches and protection, measured").
- **Native:** **numbers and switches built 2026-12-26** (8.3, plan `2026-12-26-adguard-server-group.md`), better than the website in three ways: Undo, a question before a lockout, rules counted without notes. The Settings tab's server group, same order and grouping (General / Advanced / Actions), rows from the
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
- **[site 2026-12-26], import and editor:** with own rules *Import* first asks "Add imported rules to the existing ones?" ("Current number of rules: 1", "Rule limit: 100"; **Add** · **Replace existing rules**), then opens the file picker; without rules the picker at once. Over the limit "Out of limit": "You're about to import
  108 rules", "Total rules: 109", "8 rules over the limit will be deleted", **Add** · **Open editor**. A line over 1,024 characters: "Rules file is invalid". *Export* saves `rules.txt`. The editor: line numbers, **Save**, wrap lines, Import, Export, "You can create 99 rules". No undo for any of them.
- **Native:** Rules screen (screens design §7.8, revised 2026-12-18; plan `2026-12-18-adguard-user-rules.md`);
  **Import, Export, editor: built 2026-12-26** (8.5b, plan `2026-12-26-adguard-rules-import-export.md`, with a table of every function and where it is); "Check a domain" built 2026-12-27 (8b.3).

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
- **Read again 2026-12-27** (signed in, writes aborted): 147 services; Categories has a **search field**, the "Enable" notice, 25 switches, each sending P `PUT …/parental/filtering_categories {id, enabled}`; the main page's row says "N categories blocked". Several group chips at once show the services of either.
  Nothing on the website calls `…/filtering_categories/all` or `…/web_service_groups`. Nor does it say that "Software" blocks AdGuard's own address (`docs/API.md` §3.5).
- **Native:** Slice 8.7 (plan `2026-12-19-adguard-parental.md`): Parental page (registry switches; categories row →
  website), Services (search + switches, letter badges, D13; official complete-list writes), Pause schedule (as the
  website, one official write per change). 8b.1, built 2026-12-27: categories page (with a warning at "Software" the website lacks), group chips (filter only).

### 3.12 Access settings (`/settings/access`)
- **Shows:** "Your DNS server will only accept a request if it is allowed by the rules below. Denied requests don't
  show up in the Query log, and we don't charge for them"; Block known scanners; text areas Allowed clients /
  Disallowed clients ("IP addresses, AS numbers, or CIDRs, one per line", "Examples: 1.1.1.1, AS1234,
  192.168.0.0/24") and Disallowed domains ("Domain names, wildcards, or DNS filtering rules…", "example.com,
  *.example.com, ||example.com^"); Save; "Access rules added: 0 of 100".
- URL `/settings/access?server_id=<id>`; a wrong client shows "Invalid rule: <value>" and nothing is sent; after saving:
  "Access settings updated" [site 2026-12-23].
- **Also [site, bundle 2026-12-24]:** a master switch in the title (`aria_toggle_access_settings`), an (i) beside Block known scanners (`block_scanners_desc`), "Upgrade" beside the counter. One Save for all three fields. It asks nothing
  before `0.0.0.0/0` and accepts entries that do nothing (`*`, `münchen.de`, `https://…/`).
- **Native, built 2026-12-25:** Slice 8.4, plan `2026-12-24-adguard-access.md`. Not taken over: the link to the article about filtering rules, "Upgrade".
  Data: O `access_settings`, `account/limits`; facts in `docs/API.md` §3.5; ASN form **`AS1234`**, at most 2147483647.

### 3.13 Setup ID (`/settings/setup-id`)
- **Shows:** a setup ID for the AdGuard DNS app (generated by `POST …/setup_id` on open — blocked here, so no
  content was captured).
- **Native:** 8.9b (needs a write; only on an explicit "Create setup ID" tap; measured 2026-12-26, `docs/API.md` §3.5).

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
  `tls://<type>-<serverId>-<name>.d.adguard-dns.com`; types `win mac adr ios lnx rtr stv gam otr`; name ≤ 50 chars [live 2026-12-25],
  letters/digits/hyphens, space = `-`, hyphen = `--`; a link generator.
- **Native:** for Android the relevant path is ours: create device (O) → "Use on this phone" writes Private DNS
  (plan §3.7). The auto-connect link generator is a pure function (tested) on the Advanced page (8.2), only while its switch is on: otherwise
  a link works unfiltered (`docs/API.md` §3.5).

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
| blocking mode | `NONE` Default ("Display AdGuard DNS block page"; Security and Parental only, never a server) · `NULL_IP` Zero IP address · `REFUSED` · `NXDOMAIN` · `CUSTOM_IP` Custom IP |
| filtering status | `NONE` Processed · `REQUEST_BLOCKED`/`RESPONSE_BLOCKED` Blocked · `REQUEST_ALLOWED`/`RESPONSE_ALLOWED` (allowed by a rule) · `MODIFIED` Modified · `UNKNOWN` |
| filtering source | `FILTERS` Filter rule · `USER_FILTER` User rule · `SAFEBROWSING` Browsing Security · `PARENTAL_SAFE_SEARCH` · `PARENTAL_YOUTUBE` · `PARENTAL_ADULT` · `PARENTAL_BLOCKED_SERVICE` · `PARENTAL_FILTERING_CATEGORY` · `PARENTAL_SCHEDULE` · `NEWLY_REGISTERED_DOMAINS` · `TYPOSQUATTING` · `HOMOGLYPH` (IDN homograph) |
| category type | `ADS` Advertising · `TRACKERS` Trackers · `SOCIAL_MEDIA` Social media · `CDN` · `OTHERS` Other |
| device type | `WINDOWS` `MAC` `ANDROID` `IOS` `LINUX` `ROUTER` `SMART_TV` `GAME_CONSOLE` `UNKNOWN` (Other) |
| protocol | `DOH` DNS-over-HTTPS · `DOT` · `DOQ` · `PLAIN_UDP`/`PLAIN_TCP` Plain DNS · `DNSCRYPT_*` (deprecated) |
| retention | `NONE` · `HOUR_1` · `HOURS_24` · `DAYS_7` · `DAYS_30` · `DAYS_90`; "None" isn't the same as logging off (`docs/API.md` §3.9) |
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

## 7. Parity matrix: every operation has a place

**Read again on 2026-12-23** (signed in, read-only: every write aborted; 30 routes, plus the menus and dialogs behind 24
buttons). The website has a new build (`dns-website-3f8c170b…`), but it calls **the same 128 operations** as on 2026-11-28
(`tools/adguard-api/extract_private_paths.py`, no difference). The pages match §3; what §3 lacked is in "New details".

The owner's rule (2026-12-23): **complete 1:1 parity, through the official API or through the call the website makes.**
"Built" = in the app, mostly through the official twin of the call; never run on a phone. Paths without `/api/v1/`.

| Area | Operations the website calls | In the app |
|---|---|---|
| Accounts, limits | `GET accessible_accounts` · `GET account` · `GET dns_servers` | built (official) |
| Sign-out | `POST logout` | built (official `revoke_token`) |
| Servers | `GET dns_servers/{id}` · `GET dns_servers/{id}/settings` · `PUT dns_servers/{id}/settings` · `GET filters` · `PUT dns_servers/{id}/settings/filters` · `GET dns_servers/settings/user_rules` | built: Security, Blocklists, User rules, Access, Advanced (official) |
| Servers: manage | `GET dns_servers/detailed` · `POST dns_servers` · `PUT dns_servers/{id}` · `DELETE dns_servers/{id}?to_dns_server_id` | built (official); the search field: 12a |
| Parental | `GET dns_servers/{id}/settings/parental` · `PUT dns_servers/{id}/settings/parental` · `GET dns_servers/settings/web_services` · `PUT dns_servers/{id}/settings/parental/web_services` · `PUT dns_servers/{id}/settings/services` · `GET dns_servers/{id}/settings/parental/schedule` · `PUT dns_servers/{id}/settings/parental/schedule/{id}` · `DELETE dns_servers/{id}/settings/parental/schedule/{id}` | built (official) |
| Parental: categories, groups | `GET dns_servers/settings/filtering_categories` · `PUT dns_servers/{id}/settings/parental/filtering_categories` · `PUT dns_servers/{id}/settings/parental/filtering_categories/all` · `PUT dns_servers/{id}/settings/parental/web_service_groups` | **8b.1, built 2026-12-27** (plan `2026-12-27-adguard-parental-categories.md`): the per-category write. The list of ids comes with the settings. `…/all` and `web_service_groups`: **not built**, no button of the website calls them |
| Parental: blocking answer | `PUT dns_servers/{id}/settings/parental/blocking_mode` | 8c (Team/Enterprise only) |
| Devices | `POST devices` · `GET devices/{id}` · `PUT devices/{id}` · `DELETE devices/{id}` · `PUT devices/{id}/settings` · `GET devices/{id}/dedicated_addresses` | built (official) |
| Devices: numbers | `GET dns_servers/{id}/devices_detailed` · `GET dns_servers/{id}/devices_detailed/{id}` | **8.9, built 2026-12-26** from official calls with the same numbers (`stats/devices`, newest `query_log` row for the protocol); the first one is called since 2027-01-02 for the protocol of each device in the list (W5) |
| Devices: extras | `POST devices/{id}/doh_password` · `PUT devices/{id}/doh_password/reset` · `DELETE devices/{id}/doh_password` · `GET dedicated_addresses/ipv4` · `POST dedicated_addresses/ipv4` · `POST devices/{id}/dedicated_addresses/ipv4` · `DELETE devices/{id}/dedicated_addresses/ipv4` | **8.9, built 2026-12-26**: password (official); IPv4 read-only, assigning it → 8c (needs a paid plan) |
| Devices: set up another one | `GET /public_api/v1/configure/{id}` · `POST /public_api/v1/dns/mobile_config` · `POST devices/{id}/mobile_config/download_link` · `POST devices/{id}/mobile_config/send_email` · `POST devices/{id}/app_config/send_email` · `POST dns_servers/{id}/auto_connect_address` | **8.9, built 2026-12-26**: "Set up this device"; the Apple profile from the official `GET devices/{id}/doh.mobileconfig`, saved as a file. **2027-01-01 (W3):** with its options, and the download link (`mobile_config/download_link`). Not built: the e-mails (the link can be shared by any app). The link for automatic connection is built in the app (8.2) |
| Setup ID | `POST dns_servers/{id}/setup_id` · `DELETE dns_servers/{id}/setup_id` · `POST devices/{id}/setup_id` · `DELETE devices/{id}/setup_id` | **new in the plan:** 8.9b, "Create" on a tap |
| Home IP address | `DELETE devices/{id}/linked_ip` · `GET devices/ddns` · `POST devices/{id}/ddns` · `DELETE devices/{id}/ddns` | **8b.4c (C6c), built 2027-01-01** (plan `2026-12-31-adguard-linked-ip.md`): link, relink, unlink, DDNS set, changed, fetched and removed, the link for scripts. Linking itself goes to another host, `linkip.adguard-dns.com` (`docs/API.md` §3.9), so it isn't among the 128. Besides the website's: a question on mobile data, with a VPN and for a device that accepts only a password, what the other device loses, the address AdGuard really linked |
| Home tab | `GET stats/dashboard` · `GET dashboard/dns_servers` · `GET dashboard/dns_servers/{id}/devices` | **6.1 and 6.2, built 2026-12-24** (6.2: `PUT account/settings`, protection only; the per-device switches are on the device pages); the last two from official calls with the same numbers (`docs/API.md` §3.3 "Home, measured") |
| Stats | `GET stats/general` · `GET stats/categories_filter` · `GET stats/countries_filter/selector` · `GET stats/companies_filter/selector` · `GET stats/devices_filter/selector` · `GET stats/dns_servers_filter/selector` | **9a, built 2026-12-23** (one `stats/general`; the choices of the filters from lighter calls, as in 10.2) |
| Companies, destinations | `GET stats/companies` · `GET stats/traffic_geo` | **9b, built 2026-12-24** (destinations from the official `stats/countries`, which is complete; `traffic_geo` is not called) |
| Query log | `GET query_log/scrollable` · `GET query_log/scrollable/update` · `GET query_log` | 10.1, 10.2 |
| Clear, export log | `DELETE query_log` · `DELETE account/clear_log_stats` · `DELETE dns_servers/{id}/clear_log_stats` · `DELETE devices/{id}/clear_log_stats` · `GET query_log/download` · `POST query_log/download` · `POST query_log/download_link` | **clear: 8b.4b, built 2026-12-29** (`2026-12-29-adguard-clear-and-remove.md`), the account's log through the official call; **export: C6.2, built 2026-12-31**, as a file from `download_link`, which no button of the website uses (plan `2026-12-30-adguard-account-settings.md`): no e-mail, no wait of an hour, CSV or JSON, and it says what the file doesn't: that its times aren't UTC |
| Custom blocklists | `GET filters/custom` · `POST filters/custom/preview` · `POST filters/custom` · `POST filters/custom/{id}` · `POST filters/custom/sync` · `DELETE filters/custom/{id}` | **8b.2, built 2026-12-28** (`2026-12-27-adguard-custom-blocklists.md`); the lists themselves are read officially, so `GET filters/custom` isn't called. Besides the website's: the room left before adding, a question before a list goes on, with an exception for AdGuard's own address |
| Check a domain | `GET devices/{id}/filtering_info` | **8b.3, built 2026-12-27** (`2026-12-27-adguard-check-domain.md`): device, name, clear, answer with its rule; besides the website's: the list, service or category by name, the way there, "protection is off", "refused by Access" |
| Server actions | `POST dns_servers/{id}/settings/export` · `POST dns_servers/{id}/settings/import` · `PUT dns_servers/{id}/settings/reset` · `DELETE dns_servers/{id}/devices_detailed` · `GET operations/{id}` | **8b.4a, built 2026-12-29** (`2026-12-29-adguard-server-actions.md`): export, import, reset; besides the website's: a question that says what an import changes, what is left out, *Undo* for both. **8b.4b, built 2026-12-29:** all devices, with what becomes of them; operations |
| API keys | `GET api_tokens` · `POST api_tokens` · `PUT api_tokens/{id}` · `DELETE api_tokens/{id}` | **not built, on purpose** (owner, 2027-01-02, D26): made and deleted on the website |
| Account settings | `GET account/settings` · `PUT account/settings` · `GET account/timezones` · `GET account/member_settings` · `PUT account/member_settings` | **C6.1, built 2026-12-30**, same plan. Besides the website's: what switching off and "None" really do, a question judged by what AdGuard has at that moment, the phone's own time zone on top, a question before a time zone ends a pause that keeps the app connected. The last two hold only the switch for e-mail reports, on every plan (until 2026-12-30 listed under "Team plans"); `account/settings` has the same one, which the app uses |
| Team plans | `GET account/members` · `POST account/members/invite` · `PUT account/members/invite` · `DELETE account/members/invite` · `PUT account/members/{id}` · `DELETE account/members/{id}` · `POST user/account_invitation` | **new in the plan:** 8c, once a Team account can be used for testing |
| Custom domains (Team) | `GET custom_domains` · `POST custom_domains` · `PUT custom_domains/{id}` · `DELETE custom_domains/{id}` · `POST custom_domains/{id}/verify` · `POST custom_domains/{id}/certificates/generation` · `POST custom_domains/{id}/certificates/upload` | 8c, same condition |
| Paying, sign-up, website only | `GET account/license/tariffs` · `POST account/license` · `POST account/license/trial` · `GET account/trial` · `POST account/trial` · `POST account/checkout/token` · `POST account/subscriptions/{id}/renew` · `POST account/subscriptions/{id}/upgrade` · `DELETE account/subscriptions/{id}` · `POST coupons/last_chance` · `GET account/survey` · `POST account/survey` · `POST account/eula` · `POST account/confirm_registration` · `GET user/settings` · `PUT user/settings` | **not built:** payment, adverts, survey, contract, and the website's own theme and language (the app has its own). The plan name and a link to the website are shown |

### New details (2026-12-23)

- **Home:** chart tabs *Blocked requests* and *Companies*, the change shown on the tab ("- 64 %"); each server card has its
  devices with a protection switch and four numbers.
- **Home, 2026-12-24:** one warning at the top, the first that fits: no device yet · this browser isn't connected · protection off for the account ("Enable
  protection") · off for this device · unknown device · else "Your device … is protected through … server". Server off isn't among them. A server at its
  limit gets a red bar (2 of 2). Number links go to the query log with the server but without the period; "Statistics" of a device drops the period too.
- **Home's switches, 2026-12-24:** account ("When disabled, no domains will be blocked. Statistics will remain available."), server ("… no domains processed by this server …"), device; one
  click each, no question, no undo. With the account off the others are dimmed but work, with a warning (`docs/API.md` §3.3 "Protection switches, measured").
- **Query log filters:** statuses *Processed · Unblocked · Blocked · Modified*; types (with counts); countries (counts, "Show more");
  companies (2,811, with counts); 25 parental categories; servers; devices. Status and type take one value, the others several. *Period* = shortcuts from 1 min to 90 days, or start and end with
  date and time. Auto refresh every 5, 10, 30 s or 1, 5, 15, 30 min. "New events available".
- **Create rule** (from a row; "Create user rule"): type (*Block domain · Unblock domain · Custom rule*), domain, rule preview, **"Select domain level"**
  (`www.facebook.com` or `facebook.com`; it also offers `co.uk` for a British site), the button in the type's words. Behaviour: `docs/API.md` §3.5.
- **Request details, "Related rules":** "Blocked by / Unblocked by / Modified by: …" with the rule; own rules that match the site **now** are listed too.
- **Links, which the table above can't show because they call nothing** (found 2026-12-23, in no plan until then): *Report blocking issue* (a form on AdGuard's
  site, filled in) → **built 2026-12-28 (8b.2)**, without the names and addresses of the user's own lists, which the website adds; the device name → device page; "Do not block this category" → 8b.1, built 2026-12-27.
- **Delete server:** "All devices will be moved to another DNS server", with a choice of the server.
- **Custom blocklist:** name (128), URL, description (512), **"Use HTTP Basic Authentication"** (user name and password: secrets). *Next* shows a preview of the start, then *Add*. **[site 2026-12-27]:** below "General" a section "Custom" with "Update all", "Rules: 5 of 100" (a tap: the limits of each plan), "Custom blocklists: 1"; each list with a tick,
  rules, age, description, **Source**, **Edit** (name and description), a bin; a list that does nothing says why. The count above ("Blocklists: 2") includes custom lists.
- **Check a domain [site 2026-12-27]:** answers "Domain is blocked / unblocked / processed", "Response is modified", the kind of reason ("User rule", "Filter rule", "Parental filtering category", without the list's or category's name) and "Rule: …". For a name that Access refuses it goes on loading (for 30 seconds).
- **Retention** of logs and statistics: None · Last hour · Last 24 hours · Last 7 / 30 / 90 days (§4 lacked "Last hour").
- **"Deny other protocols"** asks "Allow DoH only? … All other protocols will be blocked". **Not true** [live 2026-12-26]: the device's other addresses go on answering, unfiltered and without an error (`docs/API.md` §3.5). "Regenerate address" promises that a device
  with the old address "will be disconnected": it stays online unfiltered too. The app says what happens.
- **Blocking answer** of a new server: "Zero IP address". Destructive dialogs: Reset, Clear logs, Remove all devices, Delete server.
- **Server actions [site 2026-12-29]:** *Export* downloads `settings.json`; *Import* opens the file picker and writes at once, without a question. "Reset settings? All settings for the server … will be reset to their default values. User rules, blocklists, and Parental control settings will be permanently removed"; "Clear logs? … Statistics will remain
  available"; "Clear statistics? … Logs will remain available"; "Remove all devices? All devices will be removed from your account. Their stats will be cleared, and filtering rules won’t be applied to them" (`docs/API.md` §3.5 "Server actions, measured").
- **Account page [site 2026-12-30, build `aa636a6d…`, same 128 operations]:** "Log DNS requests" off locks both retention menus and asks nothing; a shorter retention asks "Reduce log retention period? … logs older than … will be marked for deletion and will no longer be available", with the same words for the statistics. *Export logs* sends a ZIP by e-mail, shows
  "Preparing your logs", then "Export logs (resend in 59:57)" and how long the link lives. All period menus of the website end at the retention. *API keys:* name up to 64 characters, no second one with the same name; *Delete* wants the name typed in. "Account type" (Home or Business) is a survey; Business shows *Members*, which asks for a Team or Enterprise plan.
- **`stats/traffic_geo`** has coordinates for source and destinations; **`stats/general`** feeds the whole Statistics page in one call.
- Not opened: *Link IP address*, *Assign* (IPv4), *Create server* (greyed out: both servers used), *Import settings* (file picker).
  Their dialogs are read when their slice is planned.

## 8. Walkthrough against the app, 2027-01-01

Why again: §7 compares **operations**. Links, hints, warnings and states that call nothing can't be seen there (Q7). So the site was walked page by page and compared with the app's code.

**How.** Signed in with the throwaway account, build `8793a4e9…`, all 30 pages of the site's own route table; on each page the buttons were opened one after the other (up to 40, or 38 seconds a page). Every request that isn't a `GET` was aborted, a `GET` of a link-IP address too: eleven writes were stopped, and the settings read afterwards were empty as before. Then the site's whole text table (1,734 strings) was compared with the
app's strings, because some texts only appear in states this account doesn't have. What had no match was looked up in the app's code.
**Not covered:** pages of a paid plan, members, a rotated limit; menus the crawler couldn't click (the period menu, the country filter) are known from §3; what TalkBack reads on the site.

**Result: every page has its counterpart.** Missing are, in the order of what they cost the user:

| # | On the website | In the app | Weight, proposal |
|---|---|---|---|
| **W1** (**fixed 2027-01-01**: Home, device's page, *Check a domain*) | **The month's request limit.** Above it "User rules do not apply to new requests, the service is working like a regular DNS server with no filtering"; the counter names the consequence, the day it starts again and the average per day | The bar "Requests 317 of 300,000" and nothing else. **With the limit used up Home would go on saying that the phone is protected:** `adGuardPhoneStatus` looks at five switches, not at the limit [src] | **High, a false "protected".** First of all: a state of its own on Home, on the device's page and in *Check a domain*; a warning before it is reached; "starts again on 1 February" (the limit counts by calendar month, `docs/API.md` §3.3). Can't be tried live without 300,000 requests: what AdGuard really does then is its own sentence |
| **W2** | API keys | not built | On purpose (D26, 2027-01-02) |
| **W3** (**built 2027-01-01**, with the link and the Apple TV, which stood in no list) | **The profile for iPhone and Mac with exceptions** ("Profile constructor"): DNS-over-TLS or HTTPS, Wi-Fi networks and domains for which AdGuard is off | One profile, DNS-over-HTTPS, without exceptions | Medium. **The official API has it**, `exclude_wifi_networks[]`, `exclude_domain[]` and `dot.mobileconfig`. It was listed as built in §7, for the operation is replaced; its options aren't |
| **W4** (**built 2027-01-02**) | The device's page says when nothing has come from it for hours, and offers *Reconnect device* and a **test page** to open on it | "Last activity" or "No requests in the last 90 days", without a hint; *Set up this device* stands on the same page | Medium, small work: a line that leads to *Set up this device*, and the test page (`https://adguard.com/test.html`) to share. The website counts a device as silent after **6 hours** [bundle `8793a4e9…`, 2027-01-02] |
| **W5** (**built 2027-01-02**) | The list of devices shows protocol and last activity of each | **Last activity: there since 2026-12-15** (corrected 2027-01-02). The protocol only on the device's page | Low. Officially one request per device (`query_log?devices=<id>&limit=1`, 0.8 s each); for a password sign-in one for the whole server (`devices_detailed?timespan=`, 0.3 to 1 s) [live 2027-01-02] |
| **W6** (**done 2027-01-01**, for every kind of device) | After *Remove device*: "To completely remove your device from AdGuard DNS, you have to delete the DNS profile in your device's settings" | Says so for this phone only. A removed iPhone with a profile stays online unfiltered (measured over DoH, §3.5 of `docs/API.md`) | Low to medium: one sentence in the question |
| **W7** (**done 2027-01-01**: a VPN, for every provider; not a browser's own DNS, which Android doesn't tell) | *Connection troubleshooting* on Home: not set up correctly, iCloud Private Relay, a VPN or the browser's own DNS | Home says what Android's setting is; it says nothing about a VPN or Chrome's "secure DNS", which go past it | Low to medium: worth it on a phone, and `PhoneNetworkSource` knows about a VPN |
| **W8** (**built 2027-01-02**) | Account page: rate limit ("Default"), a link to the AdGuard account (password, notifications, purchases) | neither | Low: two rows |
| **W9** (**built 2027-01-02**, for twelve types) | What a DNS record type means, in a request's details; captions of the statistic cards | the type without an explanation | Low |
| **W10** | Setup ID | not built, on purpose: after the release (JJ7) | C6b |
| **W11** | Team plans: members, roles, custom domains, **an account IP address ("White-label endpoint")**, dedicated IPv4, blocking answers of their own | not built | C7. The white-label endpoint was in no list until now |

**Looked for and there, sometimes better:** the log with all filters, own periods and automatic refresh; companies and destinations with their two "top" cards and both orders; the parental schedule with "All day"; every explanation of Advanced; rule limits; what export, import, reset, clear and remove do; the accounts.
**Left out on purpose** (D23): buying, trial, adverts, survey, theme and language of the website, step-by-step guides per router brand (the app links them), e-mails with a profile or the log (files instead), rows per page, QR codes for AdGuard's own apps.
