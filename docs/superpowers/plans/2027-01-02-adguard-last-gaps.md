# W: the last gaps to AdGuard's website (W4, W5, W8, W9) — Implementation Plan

> **For agentic workers:** superpowers:executing-plans, inline (CLAUDE.md §3). Owner, 2027-01-02: "replicate all website features in integrated manner".

**Goal:** what AdGuard's website still shows and the app doesn't, each where the app already speaks of it: no new page.

## Facts [live 2027-01-02, signed in, read only, tokens refused afterwards; bundle `8793a4e9…`]

| # | Fact | What follows |
|---|---|---|
| F1 | The website calls a device silent after **6 hours**: "No data for the last … hours", "you may need to reconfigure AdGuard DNS", *Reconnect device*, and "open the test page on it" (`https://adguard.com/test.html`) | The same limit. The hint stands where its remedy is, on *Set up this device* |
| F2 | The last activity comes from the **statistics**. With "Log DNS requests" off, or the statistics kept for an hour or not at all, every device looks silent. Our page then said "No requests in the last 90 days", which was false (the website has the same fault) | No hint then, and "Not known". Without knowing the settings (API key) only "nothing **recorded**" |
| F3 | `GET dns_servers/{id}/devices_detailed?timespan=&limit=` → `{devices: [{device, activity: {queries, blocked, last_activity_time, dns_proto_type, client_country}}], pages, all_items_count}`; `timespan` is required (400). **A device that never sent anything has a protocol too** ("DOH", 0 requests, no time) | One request for the list; a protocol is shown only beside a last activity. `device` holds secrets (link for the IP address): only `id` is declared |
| F4 | `GET account` → `license.request_limits.daily_average_requests_count` (1,537; not the month's number divided by its days) | Shown as AdGuard gives it, under the month's requests |
| F5 | `account/settings` → `rate_limit_settings`: `null` is "Default", else `{requests_per_second, prefixes}`; only Team and Enterprise can ask for more | A row without an arrow: there is nothing to do |
| F6 | "AdGuard account settings: notifications, password, language, purchases" opens `https://adguardaccount.com/account/` | A row that opens the browser, also with an API key |
| F7 | In a request's details the website explains A, AAAA, HTTPS and TXT, and links a page for the rest | Ours explains twelve types in our own words (DD3) |

F3 to F5 need the sign-in with e-mail and password; with an API key the parts are left out.

## Tasks

- [x] **Task 1: a silent device (W4).** `adGuardDeviceSilent` in `domain/adguard/`, tests first; the device's page reads the account's settings with the request it made anyway for the protection switch.
- [x] **Task 2: the protocol in the list (W5).** `deviceProtocols`; asked beside the list, which doesn't wait for it.
- [x] **Task 3: the account page (W8, PP1).**
- [x] **Task 4: record types (W9).**
- [x] Gate, pictures, docs, `docs/phone-test.md`.
