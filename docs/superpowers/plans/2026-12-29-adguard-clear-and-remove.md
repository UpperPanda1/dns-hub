# AdGuard Slice 8b.4b: clear logs and statistics, remove all devices — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans (CLAUDE.md §3: no subagents unless the owner asks). Steps use checkbox (`- [ ]`) syntax.
>
> **Status: built 2026-12-29** (approved the same day: the owner saw the table below and said "Add C4b").

**Goal:** Everything on the website that clears or removes is in the app, on the page where one looks for it, and each question says exactly whose data goes and what happens to the devices.

**Architecture:** One small `AdGuardClearViewModel` with a host composable serves four pages: a page only says what to clear and for whom. *Remove all devices* belongs to the Server actions page and its ViewModel (same lock, same read, compare, write, read again). No new screen, library or host.

**Spec:** AdGuard plan §0.17 row C4b; screens design §7.5, §7.11, §7.14; facts `docs/API.md` §3.5 "Server actions, measured".

## What was measured [live 2026-12-29, a server with two devices added by hand and one by a link, DoH; besides the first half of that day]

| # | Fact | Consequence |
|---|---|---|
| F1 | `DELETE dns_servers/{id}/devices_detailed` → 200 without a body. **Only the devices of that server go**; those of the other server stayed and were filtered. The website says "from your account" | Our sentence names the server |
| F2 | Their logs and statistics are gone with them, at once; no way back, and a device added again has another address | Said before |
| F3 | After 6 to 16 s their addresses answer **unfiltered, without an error** | Said before; this phone first |
| F4 | A device added by a link is back with its next request while "Connect devices automatically" is on, and filtered from that request on | Said before |
| F5 | Again, on a server without devices: 200; unknown server: 404 | Harmless |
| F6 | Account: `DELETE account/clear_log_stats?mode=STATS` took 90 days (6,596 requests of one device) down to the 36 of the running hour. `limits.requests` (the plan's monthly count) didn't change | Both said |
| F7 | **With an API key only the account's log can be cleared:** official `DELETE /oapi/v1/query_log` → 202, empty 0.8 s later. The private calls: 401 | The other rows lead to the website |
| F8 | Clearing twice does no harm | A lost answer: the question stays open, try again |

## Where each action stands

| Page | Rows | With an API key |
|---|---|---|
| Server actions | group "Logs, statistics, and devices": Clear logs, Clear statistics, Remove all devices | the page isn't there (8b.4a) |
| A device's page, *Actions* | Clear logs, Clear statistics, above *Remove device* | one row to the website |
| AdGuard DNS settings (account) | group "Logs and statistics": Clear logs, Clear statistics | *Clear logs* works, *Clear statistics* leads to the website |
| Logs tab, *Filters* sheet, last row | Clear logs: of the server whose requests are shown, else of the whole account | of the whole account |

Red (as *Remove device*) is what can't be undone; *Reset settings* can, so it isn't.

## Review Focus

1. The scope in the question is the one that is cleared, also when the server or account is switched under an open question. Task 2.
2. AdGuard starts the job but doesn't say that it is done → "is being cleared", not "cleared" and not an error. Task 1.
3. A device is added between the question and *Remove* → it isn't removed unnamed. Task 3.
4. This phone is one of the devices → said first, in red. Task 3.
5. The pages show no old numbers afterwards. Task 4.

### Task 1: The calls
- [x] Failing tests: path and `mode` for device, server and account; the operation asked until `done`, at most 20 times; an operation that fails or never ends → started; official call for the account's log; 401, 404, no connection. Implement.
### Task 2: The question and its answer (`AdGuardClearViewModel`)
- [x] Failing tests: each scope; with an API key only the account's log; error stays in the question; switch of account or server closes it; two taps, one request. Implement; mutations.
### Task 3: Remove all devices (`AdGuardServerActionsViewModel`)
- [x] Failing tests: names, this phone, links; no devices → a message, no question; a new device → asked again; a 200 without effect; lost answers. Implement; mutations.
### Task 4: The rows
- [x] Four places, texts, previews, rendered on the JVM and looked at; pages read again afterwards.
### Task 5: Proof and docs
- [x] Live with the app's own code; own review of the diff; gate; CHANGES, API, inventory, design, PROJECT, order, phone checks, handoff.

## Built: what came out differently (2026-12-29)

- **The Logs tab clears what it shows**, the server's log, not always the account's: the design's "whole account" would have surprised whoever looks at one server. With an API key, or with several servers chosen, it is the account's, and the row says so.
- **This phone isn't warned when its device has a link** and automatic connection is on: it is back, filtered, with the next request.
- **Own review of the diff** (no separate reviewer this time): a counter would have read every page again at each visit; the account page read its limits again for nothing; the false warning above.
- **Known, left as it is:** right after clearing a log AdGuard can still answer with old rows for some seconds, so the list may show them once more until the next refresh. Devices with a dedicated IPv4 address (paid plans) couldn't be tried: the website has an error text for them; the app would say "unknown error" and remove nothing it doesn't know about.
