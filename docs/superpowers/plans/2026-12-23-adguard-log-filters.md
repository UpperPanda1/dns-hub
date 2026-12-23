# AdGuard Slice 10.2: the Logs tab's filters — implementation plan

> **For agentic workers:** superpowers:executing-plans (inline, no subagents: CLAUDE.md §3). Tests first per task; the
> gate once after the implementation.
>
> **Status: written 2026-12-23; the owner asked to build it right after checking the plan.** The design choices F1–F8
> below are the session's; the owner can change any of them.
>
> **Built 2026-12-23.** Found and changed while building:
> - Seen on the rendered screens: the title line names the servers really shown (it kept saying the configured one); the status chips fade at
>   the edge while more follow; the set filters wrap, so "Reset filters" is always in sight; unavailable rows are really greyed out and TalkBack
>   says so; "Show results" slides the sheet away.
> - Four races that no test caught at first, found by mutation checks: an old answer already queued on the main thread when another filter is
>   tapped (new requests, its failure, the regrouped rows), and the old servers' countries arriving while the new ones load. Each has a test now.
> - A new list is read instead of an update after **45** minutes, not 30: longer than any interval, half of what was seen to be complete.
> - Every filter was read live through the app's own code from both logs: the same requests at the same times (13 filters).

**Goal:** every way of narrowing and refreshing the website's Query log, on the phone: search, status, period, server, device,
country, type, company, parental category, auto refresh, new requests; plus a switch for the exact, unfolded list.

**Architecture:** one immutable `AdGuardLogFilter` (what the user chose) becomes one `AdGuardLogQuery` (what is asked, with fixed
times) by a pure function; both readers of 10.1 take the query. New rows come through the website's `…/update`. The choices
(which countries, companies …) are read only when their page is opened.

**Spec:** AdGuard plan §0.16; inventory §3.5; `docs/API.md` §3.3 "Query log, filters" (measured for this plan).

## Cross-check with the website [bundle + live 2026-12-23]

| Website | What it sends | Here |
|---|---|---|
| Search ("600 ms after typing") | `search` | search field, 500 ms; a pasted `xn--` name is searched in Unicode, as the log stores it |
| Status, one of: Processed, Unblocked, Blocked, Modified | `NONE`; `REQUEST_ALLOWED,RESPONSE_ALLOWED`; both blocked; `MODIFIED` | chips above the list. Blocked also holds adult sites logged as Modified (P3 of 10.1), Modified then doesn't |
| Period: 12 shortcuts (1 min … 90 days), or start / end with time; swapped when start is after end | `time_from_millis`, `time_to_millis` | the same |
| Servers, several | `dns_servers` | the same; starts with the server being configured (F1) |
| Devices, countries, companies, several | `devices`, `countries`, `companies` | the same |
| Type, one of 5 | `categories` | several (AdGuard accepts it: ADS + CDN = 2,248 + 3,744 rows) |
| Categories (25 parental), several | `parental_filtering_categories` | the same, password sign-ins only |
| Counts beside the choices | `…_filter/selector` | the same numbers from lighter calls (F6) |
| Number of active filters, "Reset filters", "Nothing found with these filter settings" | — | badge on the filter button, a chip per filter with ✕, Reset, the same text |
| Refresh, auto refresh (5, 10, 30 s, 1, 5, 15, 30 min), "Last refreshed" | `…/scrollable/update?cursor=<newer>` with the filters, without the period; off for an absolute period | the same (F2) |
| "New events available — View latest" when scrolled down | keeps them aside | rows go in above without moving what you read; a "New requests" button scrolls up |
| Stops at 1,000 rows ("Adjust filters") | — | no limit |
| Logging off: "Nothing available. To collect logs, edit log retention …" | `account/settings` | the same text, read only when an unfiltered log is empty |
| Shortcuts longer than the retention are greyed out | `account/settings` | **not taken over:** they show the same rows, and it would cost a request each time |
| Rows per page 20–100 | `limit` | not needed: the list goes on by itself |

## Traps found while checking (each one gets a test)

1. The **official** log ignores `parental_filtering_categories` without a word and returns **everything**. The app never sends it there.
2. **Both** logs ignore a company without a name (e.g. `proton.me`) and return everything. Such companies are not offered.
3. The official log needs **both** ends of a period (400 otherwise); the website's takes one.
4. `from > to`: official 400, website an empty list. The ends are swapped, as the website does.
5. The website's company list is **1.28 MB** (2,811 companies, most with 0 requests). `stats/companies` gives the ones that occur (70 KB for 187).
6. A page with an **end** has no `newer_data_cursor`: such a list can't be updated.
7. `…/update` returned every new row for gaps up to 90 minutes and **nothing for a gap of two days**: after 30 minutes without a read the
   app reads the newest page instead. With more new rows than `limit` it returns the **oldest** first and `has_newer_data`.
8. Unknown destinations are `""` in the rows and in `stats/countries`, but `UNKNOWN_COUNTRY` in the filter (1,160 = 1,160 rows).

## Decisions (session's; change any)

| # | Decision | Why |
|---|---|---|
| F1 | The tab starts with the server being configured; "All servers" or others are a filter | the whole app works on one chosen server |
| F2 | Auto refresh is **off** at each app start and runs only while the tab is on screen and the app in front | battery, D22; the website remembers it |
| F3 | With an API key, Company, Parental category and Auto refresh are shown greyed out with the reason | they exist only in the website's calls; hidden rows would look like a bug |
| F4 | All filters live in one sheet and are applied **together when it closes**: one request, not one per tap | speed |
| F5 | Another account or server starts with fresh filters; the status chip and "Group requests" stay | a device or server filter of another account finds nothing |
| F6 | Counts are of the last 90 days for the chosen servers, and the page says so | one rule for all lists; `stats/companies` has no exact period |
| F7 | A filter that needs the website's log never falls back to the official one: an error instead | trap 1: wrong rows are worse than none |
| F8 | A failed auto refresh pauses until the user refreshes | no repeated requests against 429 or offline |

## Screens

```text
Logs
Server: Main
[ 🔍 Search domains                   ] [ ≡ 2 ]      button: opens Filters; badge: how many are set
[✓ All] [Blocked] [Unblocked] [Modified] [Processed]  scrolls sideways
[7 days ✕] [Pixel 9 ✕] [Reset filters]                only when something is set
Auto refresh: 30 s · Last refreshed: 05:12:42         only while it is on
 rows …                          ( ↑ New requests )   only when scrolled down

Filters (bottom sheet)                 a choice page inside the sheet
  Period              Any time    ›    ‹ Country
  Server              Main        ›    [ 🔍 Search ]
  Device              All devices ›    Requests in the last 90 days
  Country             All         ›    United States   2,792   [✓]
  Request type        All types   ›    Not applicable  2,061   [ ]
  Company             All         ›    …
  Parental category   All         ›
  Group requests              [on]
  Auto refresh        Off         ›
  [ Show results ]   Reset filters
```

Reused: `SettingsScreenScaffold`, `AdGuardSearchField`'s look, `NavigationSettingRow`, `ToggleSettingRow`, `RadioSettingRow`, `segmentPosition`,
`TimePickerDialog`, `adGuardLoadStateItems`, `AdGuardNoticeCard`; new from Material 3, already in the stack: `FilterChip`/`InputChip`,
`DatePickerDialog`, `BadgedBox`. Back inside a choice page returns to Filters; Back or a swipe there closes and applies.

## Tasks

- [x] **1. Rules** (`domain/adguard/AdGuardLogFilter.kt`): the filter, 12 ranges, 25 parental categories, `query(currentServer, now)`, count
      of set filters, swap, `xn--` → Unicode, `needsWebsite`, start / end from date and time (whole minute included). `AdGuardLog.kt`: unfolded lists,
      `withNewerLogEntries` (new rows on top; a visit split between old and new becomes one row that **keeps its key**, so the list doesn't jump).
- [x] **2. Reads** (`data/adguard/logs/`, `AdGuardWebApi`): `logPage(query)` for both logs; `newerLog`; choices: countries, types, companies,
      devices, servers; is logging on.
- [x] **3. ViewModel**: filter, draft in the sheet (survives rotation), search delay, choices per page, group switch, `keepFresh()`; a generation number so
      a late update never lands in another list; one lock for every change of the rows.
- [x] **4. Screen**: header, chips, sheet, choice pages, period page, new-requests button; `SettingsScreenScaffold` gets an optional list state.
      Rendered and driven on the JVM (CLAUDE.md §12) in light, dark and at 200 % font.
- [x] **5. Close**: second review, gate, live comparison of every filter through the app's code, docs.

## Left out, and where it goes

Block / Unblock from a row → 10.3. Clear log → C4. Export → C6. Remembering filters between app starts: not planned.
