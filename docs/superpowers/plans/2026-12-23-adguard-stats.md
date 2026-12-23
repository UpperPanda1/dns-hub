# AdGuard Slice 9a: the Stats tab — implementation plan

> **For agentic workers:** superpowers:executing-plans (inline, no subagents: CLAUDE.md §3). Tests first per task; the gate once
> after the implementation (owner, 2026-12-23). Before Task 5: `ui-consistency:finding-patterns` for the two Stats screens and the
> Logs tab, then `ui-consistency:implementing` / `verifying` (AdGuard plan §9.4).
>
> **Status: written 2026-12-23, T1, T2 and T3: yes, build it (owner, 2026-12-23).**
>
> **Built 2026-12-23.** Found and changed while building:
> - **F4 needs no detour:** with a second country that never occurs (`ZZ`) the website's call is right, so every question of a password sign-in goes there.
> - The filter **is** the log's `AdGuardLogFilter` (servers, devices, countries); only the period is a type of its own. The sheet's pages, the chips and the way to
>   Logs work without new types, and Task 2 was smaller than planned.
> - The period menu stands under the title, beside the filter button (as in Logs), not in the first card: it is there too while nothing could be read.
> - An empty card is left out instead of repeating "Not enough data"; a card that couldn't be read says so.
> - A company AdGuard has no name for opens Logs with a search for its site (its id), instead of being a dead row.
> - Percentages are rounded once; the website rounds twice (219 of 932: 24 % there, 23 % here).
> - "Last hour" with an API key says "Requests since 16:00" (F6).
> - A second, independent review (Sonnet, owner's request) found no critical defect; six points fixed, each with a test that failed first or a measurement (CHANGES).
>   Among them: a company tapped in Stats now reaches the website's log even if that log had failed before.
> - Statistics switched off is `retention: NONE` in the website's code. Not tried live: it deletes the account's statistics.
> - Seen in the rendered pictures and fixed: the old chart stood under the new period's times while loading; badges and times broke at 200 % font.
> - Still not seen live: rows of "Top categories blocked" (it would have needed changes to the server the owner's phone uses).

**Goal:** an AdGuard account gets a Stats tab with everything the website's Statistics page shows, for the same period, servers, devices and
countries, and a tap on a number opens exactly those requests in Logs.

**Architecture:** one plain model (`AdGuardStats`) filled from two sources: the website's single call for e-mail/password sign-ins, seven official
calls for API keys and as fallback (D23, the pattern of `AdGuardLogReads.kt`). Period and filter rules are pure functions. The screen reuses
ADNS's cards, first freed from NextDNS types, and the filter pages of the Logs tab, first freed from the Logs state.

**Tech stack:** what is there. No new library, no new host. One new private path (`/api/v1/stats/general`, already in the snapshot
`tools/adguard-api/private-api-paths.txt`).

## What was checked, and what it changed

Throwaway account, reads only [live 2026-12-23]; the website's page used signed in. Facts are in `docs/API.md` §3.3 "Statistics, measured".

| # | The plan said | Measured | So |
|---|---|---|---|
| F1 | Stats shows the change against the previous period | The website's Statistics page has none; `stats/general` always sends `prev_overall_stats: null`. It is on the website's **Home** ("+ 60 %"), from `stats/dashboard`, which **ignores server and device filters** (same totals with and without) | Not in 9a. Slice 6 shows it, only beside the **account's** total (**T2**) |
| F2 | — | It can't be rebuilt from the official call either: buckets are cut at day borders, so the week before gave 4,242 or 4,011, the website says 4,118 | No own calculation |
| F3 | a tap opens Logs with that filter | The website's links carry server, device and country but **drop the period**: "Google 190, last 24 hours" opens the log of all time | Ours takes the period along; every Stats period exists in the log's filter (`AdGuardLogRange`) |
| F4 (solved: `ZZ`) | country filter as on the website | `stats/general` with **only** "Unknown destination" answers with nearly everything (6,729 of 7,494 instead of 435). Together with another country, and in the official calls, it works | That one case reads the official calls. The website's own number is wrong there |
| F5 | — | The website's row link for "Unknown destination" sends an empty country, which filters nothing | `""` becomes `UNKNOWN_COUNTRY`, as `logCountries` already does |
| F6 | both sources give the same | "Last hour": website 11 requests in 61 one-minute points, official **20 in 2 points**: it counts from the start of the clock hour before. All official cards agree with each other | Accepted for API keys; the note under the title says "since 16:00" |
| F7 | — | Official company rows have a name but no id, and the log can't filter by name | With an API key, company rows aren't tappable |
| F8 | — | Day buckets start at midnight of the **AdGuard account's** time zone (18:00Z for Dhaka) | A day's label is taken from the middle of its bucket, so a phone in a neighbouring zone doesn't show the day before |
| F9 | — | Statistics have their own retention setting (`account/settings.statistics_settings`), which can be "None" | An empty tab says so, as Logs does for logging (Task 4) |
| F10 | — | Stats and log agree: 932 requests of a device in 7 days, 932 rows | The numbers of a tap can be checked in the live test. Logs **groups** a visit, so it shows fewer rows than requests |
| F11 | cost | one call of 7–35 KB in 1–2.4 s; seven official calls of 0.4–0.9 s, in parallel | Fine without prefetching. `StatsViewModel`'s prefetch of every other period is **not** copied (§0.15) |

Also seen: several values per filter, repeated or comma-separated; an unknown server, device or country gives zeros, not an error; an unknown
parameter (`companies=`) is ignored. **Not seen:** rows of "Top categories blocked" (this account has none); shape from the website's code: `{category, blocked, share}`.

## Decisions for the owner

| # | Question | Recommendation |
|---|---|---|
| **T1** | The tab opens with the **server being configured**, as Logs does. The website opens with all servers. | **yes**: both tabs then speak about the same thing; "All servers" is one filter away |
| **T2** | No comparison with the previous period in Stats; it comes with Home (F1) | **yes**: 1:1 with the website, and a wrong comparison is worse than none |
| **T3** | A tap on a row opens Logs at once. The design (§7.12) had a details sheet in between | **yes**: one tap, as on the website |

## Session's choices (change any)

| # | Choice | Why |
|---|---|---|
| S1 | Period as a dropdown in the first card, as in the NextDNS tab; servers, devices, countries behind the Filters button known from Logs, with the same chips | nothing new to learn; period is what changes most |
| S2 | Default: last 24 hours | the website's; a server without requests that day says "Not enough data" with a **Last 90 days** button (Logs' N1) |
| S3 | A row shows requests at the end and "5 blocked (3%)" under the name; the tap opens all of its requests, the All / Blocked chips there do the rest | the website's two small links per row are under 48 dp |
| S4 | The first card's blocked pill opens Logs with Blocked | the most frequent question |
| S5 | ADNS's wavy line stays (D4), with the first and last time and the highest value as text; TalkBack hears one sentence | the website's bars have an axis, ADNS's line has none |
| S6 | Changing a filter keeps the old numbers, dimmed, until the new ones are there; the answers of this visit are kept in memory per question | no jumping page; going back to a period is instant |
| S7 | Companies and Destinations have no "See all" yet | the pages are 9b; a dead link would be worse |

## Screen

```text
 Stats
 Server: Main
 [Last 24 hours ▾]                          [Filters (1)]
 (Pixel 9 ✕)
 ┌ Requests, last 24 hours ──────────────────┐
 │ 932                                        │   → Logs, same filters and period
 │ ( 5 (1%) blocked )                         │   → Logs, Blocked
 │ ~~~~ line ~~~~                    max 189  │
 │ 17:00                               17:00  │
 └────────────────────────────────────────────┘
 ┌ Requests types ───────────────────────────┐   Advertising 219 · 24% …
 ┌ Top companies ────────────────────────────┐   (M) Meta Platforms, Inc.  0 blocked (0%)   238
 ┌ Top destinations ─ Top domains ─ Top categories blocked
 ┌ Top clients ─ Top blocklists ─ Encrypted requests
```

Order and titles are the website's (D15; keys: `requests_types_title`, `top_companies_title`, `top_destinations_title`, `top_domains_title`,
`top_categories_title`, `top_clients_title`, `top_blocklists_title`, `encrypted_requests`, `retention_hours_requests`, `retention_days_requests`,
`empty_data_keep_using_title`). Letter badges and flags, never `icon_url` (AG-22). Blocklist rows aren't tappable (the log has no such filter,
nor has the website a link). With an API key, one line replaces *Top clients* and *Encrypted requests*: "Only after signing in with e-mail and
password, not with an API key" (exists: `adguard_logs_website_only`).

**What a tap asks the log** (period, servers, devices and countries always go along)

| Card | Log filter | API key |
|---|---|---|
| Requests types | content | yes |
| Companies | company id + name | not tappable (F7); nor is a company without a name (both logs ignore its id) |
| Destinations | country (replaces a country filter) | yes |
| Domains | search | yes |
| Categories blocked | parental category | not tappable (the official log ignores it) |
| Clients | search `AS7565` | card not there |

## Tasks

Each task is one commit with its CHANGES entry, checked with the unit tests of its classes; the full gate runs once, before the last commit.

### Task 1 — Free the shared cards from NextDNS (refactor, nothing changes on screen)
**Files:** `ui/components/StatsCards.kt`, `ui/screens/StatsScreen.kt`, new `ui/components/TotalQueriesCard.kt`.
- `TotalQueriesCard` takes texts, points and a slot for its buttons instead of `NextDnsDeviceItem`; the NextDNS device menu stays in `StatsScreen`.
- `StatCardShell`, `StatCardEmpty`, `StatCardLoading` become `internal` (they already take plain text).
- *Check:* `StatsParsingTest` untouched; both NextDNS cards rendered before and after in the throwaway copy (CLAUDE.md §12) and compared.

### Task 2 — Free the filter pages from the Logs state (refactor)
**Files:** `ui/screens/adguard/AdGuardLogFiltersSheet.kt` (507 lines, over the limit of 400), new `AdGuardFilterChoicePage.kt`.
- `ChoicePage` and its rows take choices, chosen ids and lambdas. Logs behaves the same; its tests stay as they are.

### Task 3 — Rules and both sources
**Files:** new `domain/adguard/AdGuardStats.kt`, `data/adguard/stats/AdGuardStatsReads.kt`, `data/adguard/web/AdGuardWebStatsDtos.kt`; `AdGuardWebApi.kt`.
- `AdGuardStatsSpan` (five periods: API value, `AdGuardLogRange`), `AdGuardStatsFilter`, `AdGuardStatsQuery`, `AdGuardStats` (counters `Long`; a card
  that couldn't be read is `null`, an empty one an empty list; clients and encrypted `null` for the official source).
- `logFilter(…)`: the table above. Percent as the website rounds (5 of 932 → 1 %, 1 of 932 → 0 %), 0 requests → no division.
- Website: one call. Official: seven in parallel; the time series is required, any other failed call only loses its card. A query whose only country is
  `UNKNOWN_COUNTRY` always takes the official way (F4).
- *Tests (MockWebServer, real clients):* exact path and repeated parameters of both sources; no `X-Api-Key`/API key on the private path; the 24-hour fixture
  mapped; `null` rows, missing blocks, malformed and empty body, 400, 401, offline; one official card failing; F4 and F5; every row of the tap table for
  both kinds of sign-in; labels at bucket middle in three zones (F8); fallback decision through the existing `logFallback`, renamed `webFallback`.
- *Mutation checks:* drop F4; `""` not translated; period left out of the tap; unnamed company tappable; failed card shown as empty.

### Task 4 — ViewModel
**Files:** new `viewmodel/adguard/AdGuardStatsViewModel.kt`, `AdGuardStatsUiState.kt`; `AdGuardLogsViewModel.kt`.
- `open`, `refresh`, `setSpan`, `setFilter`, sheet draft and choices (reads `logCountries`, `allServers`, `devicesOf`). Every read names its account (CLAUDE.md §8 "Several
  calls, one account"); a late answer for another account, server or question is dropped. Period stays on an account change, ids don't.
- Blocklist names from the catalog, asked only when a row needs one.
- Zero requests over 90 days with a password sign-in: ask `account/settings` once whether statistics are kept (F9). **First** look live at what "None" answers;
  put the setting back.
- `AdGuardLogsViewModel.show(filter)`: used by Stats. **Trap:** its `reset()` drops the filter when the tab last showed another account or server, so `show` must bind to
  the active key first.
- *Tests:* two quick filter changes (last one wins); account switched mid-request; refresh failure keeps the numbers; fallback `Once` / `Always`; `show` on a fresh ViewModel,
  after an account change, and with a search still waiting.

### Task 5 — Screen
**Files:** new `ui/screens/adguard/AdGuardStatsScreen.kt`, `AdGuardStatsCards.kt`; `strings.xml`.
- `SettingsScreenScaffold` header as Logs, pull to refresh, `adGuardLoadStateItems` for errors, stable keys and content types. Rows without a tap use a plain row
  (`ResourceSettingRow` is always clickable).
- Numbers with `NumberFormat.getIntegerInstance()`, as on the other AdGuard pages. API key + "Last hour": the title says since when it counts (F6).
- Previews light and dark: full, API key, empty, one failed card, 200 % font. Then rendered and looked at.

### Task 6 — Tab and way to Logs
**Files:** `domain/AppCapabilities.kt`, `MainActivity.kt`, `AppCapabilitiesTest.kt`.
- `showStats` → `statsService: DnsService?`, like `logsService`; `needsNextDnsSession(Stats)` only for NextDNS.
- A tap in Stats sets the log's filter and selects the Logs tab. **Back** then returns to Stats, not to the default tab; choosing a tab by hand forgets that.
- The NextDNS card animation's `isStatsCardExpanded` isn't touched by the AdGuard tab.

### Task 7 — Live check, gate, docs
- Live with the app's own code: each period and filter against the website's page at the same minute; three taps of the table compared with the log's row count (ungrouped);
  "Top categories blocked" on a throwaway server or device; token revoked **and checked** (401).
- Self-review (CLAUDE.md §4 step 4), then the gate from a clean build; APK size; R8 mapping keeps the new DTOs.
- CHANGES, `docs/phone-test.md` new section Q, PROJECT.md, design §7.12, inventory §7, AdGuard plan §0.17, handoff.

## Acceptance

1. An AdGuard account shows the tabs Home, Stats, Logs, Settings; a NextDNS account's Stats tab looks and works as before.
2. With the same filters every card has the website's numbers (password sign-in); an API key shows the same cards but two.
3. A tap opens Logs with the same period and filters; Back returns to Stats at the same place.
4. Opening the tab sends one statistics request (seven with an API key), nothing before, and only GETs.
5. Offline, expired sign-in, no data, statistics off: each says what it is and what to do.

**Out of scope:** Companies and Destinations pages, blocked-first sort (9b); Home and the previous period (6); clearing statistics (8b.4).
