# AdGuard Slice 9b: Companies and Destinations — implementation plan

> **For agentic workers:** superpowers:executing-plans (inline, no subagents: CLAUDE.md §3). Tests first per task; the full gate once, after the
> implementation (owner, 2026-12-24). Before Task 4: `ui-consistency:finding-patterns` for the Stats and Logs screens, then `implementing` / `verifying`.
>
> **Status: written 2026-12-24; Y1–Y4: yes to all, build it (owner, 2026-12-24).**
>
> **Built 2026-12-24.** Found and changed while building:
> - With an API key a company **without** a name can open Logs (searched by its site), one with a name can't: better than Y4 promised.
> - The website's "Top requested / blocked company" skips companies without a name and can contradict the list under it. The card is shown only when it is the list's first row (live check).
> - A page's empty text is the tab's ("Not enough data …" with **Last 90 days**), not the website's `companies_statistic_empty_data_info_block`: the same words on the same tab.
> - "See all destinations" instead of "Traffic destination" as the card's link: under *Top destinations* the website's words don't say that it is the same list, longer. The page keeps the website's title.
> - On one destination's companies the filter button is missing and the tab's country chips aren't shown: they don't count there. Server and device chips stay.
> - The state of the pages is a class of its own (`AdGuardStatsPages`) with its own fallback flag: a broken companies call must not cost the tab the website's other cards.
> - Rendering showed: share bars must have one length for all rows; "Blocke-d" and "Advertisin-g" at 200 % font.

**Goal:** an AdGuard account's Stats tab leads to the website's two other statistics pages, *Companies* and *Traffic destination*, and its cards show the same
rows as those pages.

**Architecture:** two plain lists (`AdGuardCompanies`, `AdGuardDestinations`), each read completely in one go and sorted on the phone. They open inside the
Stats tab, share its period and filters, and a row's sheet leads to exactly those requests in Logs.

**Tech stack:** what is there. No new library, no new host, **no new private path** (`/api/v1/stats/companies` is in `AdGuardWebApi` already).

**Spec:** screens design §7.12; inventory §3.3 and §3.4.

## What was checked, and what it changed

Throwaway account, reads only [live 2026-12-24]; both pages of the website used signed in, every request but GET aborted. Facts: `docs/API.md` §3.3 "Companies and destinations, measured".

| # | The plan said | Measured | So |
|---|---|---|---|
| E1 | the blocked-first sort exists only for password sign-ins | All companies of 90 days are 316 rows: one answer (`limit=1000`; 105 KB private, 50 KB official, about 1 s). Both sources: same rows, same numbers | Read all, sort on the phone. **Works with an API key too**, and changing the sort asks nothing |
| E2 | "endless list, cursor paging" | see E1; a page's cursor keeps the period of the first one | Pages are only followed above 1,000 rows |
| E3 | *Destinations* from the private `traffic_geo` | It knows 12,262 of 18,689 requests: ten countries, no "Unknown destination", no "Not applicable". The official `stats/countries` has all 26 rows and adds up to the total | **Official for everybody.** `traffic_geo` is never called |
| E4 | the Stats card shows the five biggest companies | The card's source leaves out every company **without a name**: in 24 hours the third and fourth (`signal.org` 88, `anthropic.com` 72), together 917 of 1,737 requests. The Companies page has them | Built in 9a, wrong today: Task 1 (**Y1**) |
| E5 | the Stats card shows the five biggest destinations | The website's five are an estimate: Singapore 3,539 instead of 3,613, and Bangladesh (478) instead of India (553). The official list adds up to the total, and a filter by Singapore gives 3,613 in both sources | Same (**Y1**) |
| E6 | — | With an API key 269 of 316 companies have neither name nor id | Their site is the registrable part of the busiest domain (`grpc.chat.signal.org` → `signal.org`), by the list OkHttp ships: right for 264 of 269, else the whole domain |
| E7 | — | The website's link of a company without a name opens **every** request (1,720 instead of 88) | Ours searches for the site, as in 9a |
| E8 | — | `countries=UNKNOWN_COUNTRY` alone is wrong in `stats/companies` too (17,488 instead of 1,925); right with `ZZ` | `forWebsite()`, as in 9a |
| E9 | — | A country on the website's map opens a dialog: its companies ("View all companies", filtered by country), requests, blocked, "View query log" | The row's sheet has the same ways (**Y3**) |
| E10 | — | "Last hour": the private companies count sixty minutes (9 requests), every official call but `stats/companies` whole clock hours (69) | Official lists say "Requests since 16:00", as the tab does with an API key |

Not tried: more than 1,000 companies (the account has 316; following pages was tried with 50 and 200 rows: no row twice or missing).

## Decisions for the owner

| # | Question | Recommendation |
|---|---|---|
| **Y1** | The Stats cards *Top companies* and *Top destinations* show the true five (E4, E5), not the website's card. Two small requests more when the tab opens, at the same time as the first | **yes**: else the card and its own "See all" contradict each other |
| **Y2** | *Destinations* is a ranked list, no map; and it has more than the website's map (E3) | **yes** (design §7.12, no map library) |
| **Y3** | On both pages a tap on a row opens a **sheet** with its details and ways on, as in Logs. On the tab a tap goes on opening Logs at once | **yes**: a row has up to four ways on; as small links side by side they are under 48 dp |
| **Y4** | With an API key a *named* company can't open Logs (the log needs its id); its two domains can | **yes**: accepted, the sheet says why |

## Session's choices (change any)

| # | Choice | Why |
|---|---|---|
| S1 | The page opens with "Top requested companies first"; the website with blocked first | its first rows are then the card's five |
| S2 | One highlight card for the chosen sort ("Top requested company" **or** "Top blocked company") with its request types; password sign-ins only | the website's two cards would fill the first screen |
| S3 | The pages take the tab's period and filters, and a change there counts for the tab too | one question, one answer everywhere |
| S4 | Up to 5,000 rows; beyond that a line says the list is cut | no endless loop, honest sort |

## Screen

```text
 ← Companies                                 Bottom sheet of a row
 Server: Main                                ┌──────────────────────────────────┐
 [Last 90 days ▾]            [Filters (1)]   │ (G) Google                       │
 ┌ Top requested company ─────────────────┐  │ Requests               5,877  ›  │ → Logs
 │ (G) Google                             │  │ Blocked        434 (7%)       ›  │ → Logs, Blocked
 │ Advertising 32% · CDN 34% · Other 34% …│  │ Domains                  246     │
 └────────────────────────────────────────┘  │ Top requested domain             │
 [Top requested companies first ▾]           │   accounts.youtube.com        ›  │ → Logs, search
 (G) Google                                  │ Top blocked domain               │
     246 domains · 434 blocked (7%)  5,877   │   ogads-pa.clients6.google.com › │ → Logs, search, Blocked
 (S) signal.org                              └──────────────────────────────────┘
     2 domains · 0 blocked (0%)         88
```

*Traffic destination:* the same page without highlight and sort; a row is flag, country, "204 blocked (3%)", requests, and a bar with its share of all
requests. Its sheet: Requests, Blocked, **View all companies** (the Companies page of that country; Back returns). Under *Unknown destination* and *Not applicable*
the sheet explains the word, as the website's tooltips do.

Texts are the website's (D15): `companies_statistic_title`, `companies_statistic_request_title`, `companies_statistic_blocked_title`, `companies_statistic_sort_requested`,
`companies_statistic_sort_blocked`, `statistic_top_companies_link` ("See all companies"), `traffic` ("Traffic destination"), `view_all_companies`,
`unknown_destination.tooltip`, `not_applicable.tooltip`, `companies_statistic_empty_data_info_block`. Column names in sentence case.

## Global constraints

- A counter is `Long`; `icon_url` and `website_url` are not declared (AG-22). `toString()` of rows hides company and domain (CLAUDE.md §11).
- Every read names its account; an answer for another account, server or question is dropped (CLAUDE.md §8).
- Only GETs, and none before the page opens (AG-24, §0.15).

## Review focus

1. Two rows with the same derived name (E6 misses): both stay, with their own keys, no crash of the list.
2. More than 1,000 companies, and a second page that fails: what was read stays, marked as cut, never "that is all".
3. Period or filter changed, account switched, or Back pressed while the list is on its way: no old rows under a new heading.
4. A company without a top blocked domain (305 of 316) or without a single request in the period: no empty row, no dead arrow.
5. Rotation, and back from Logs: the same page at the same place; choosing another account closes it.

## Tasks

One commit each, with its CHANGES entry. While working: `./gradlew testFossDebugUnitTest --tests '*AdGuardStats*'`.

### Task 1 — Fix: the Stats cards show the true five (E4, E5; Y1)
**Files:** `data/adguard/stats/AdGuardStatsReads.kt`, `data/adguard/web/AdGuardWebLogDtos.kt`, `data/network/PublicSuffix.kt`, `viewmodel/adguard/AdGuardStatsUiState.kt`; tests `AdGuardStatsReadsTest`, `PublicSuffixTest`.
**Interfaces, produced:**
- `fun siteOf(domain: String): String` (`topPrivateDomain()`, else the domain itself; never throws; off the main thread). JVM tests can't read OkHttp's list, so readers take
  `siteOf: (String) -> String` as a parameter.
- `suspend fun websiteStats(web: AdGuardWebApi, official: AdGuardApi, query: AdGuardStatsQuery): ApiResult<AdGuardStats>`: `stats/general`, `stats/companies?sort=QUERIES&limit=5`
  and official `stats/countries?limit=5` at the same time. For `Hour1` the countries stay the website's (E10).
- [ ] Failing tests: `` `a company without a name is on the card` `` (fixture: Google 353, Meta 322, `signal.org` 88 without a name → third row, id `signal.org`);
  `` `destinations are the official ones` `` (general says SG 3539, BD 478; official SG 3613, IN 553 → official); `` `in the last hour destinations stay the website's` ``;
  `` `one of the two extra calls failing keeps the website's own card` ``; `` `a refused general call is the answer, whatever the others say` ``;
  API key: `` `the companies card reads the detailed list, unnamed ones by their site` `` (path `stats/companies/detailed?limit=5`, still seven calls).
- [ ] Implement; the older tests that count requests change from one to three, and the entry says why. `productionStatsCalls().website` calls `websiteStats`.
- [ ] Mutation checks: drop the `Hour1` rule; use `stats/general`'s companies; let an extra call's failure fail the page.

### Task 2 — The two lists: rules and reads
**Files:** new `domain/adguard/AdGuardStatsLists.kt`, `data/adguard/stats/AdGuardStatsListReads.kt`; `AdGuardStats.kt` (`forStatsPick`), `AdGuardWebApi.kt` (`getCompanies`: `devices`, `countries`, `cursor`), DTOs.
**Interfaces, produced:**
```kotlin
data class AdGuardCompany(val id: String?, val name: String?, val requests: Long, val blocked: Long,
    val domains: Long, val topDomain: String?, val topBlockedDomain: String?)      // id of an unnamed one: its site
data class AdGuardCompanyTypes(val id: String?, val name: String?, val contents: List<AdGuardStatsContent>)
data class AdGuardCompanies(val rows: List<AdGuardCompany>, val topRequested: AdGuardCompanyTypes?, val topBlocked: AdGuardCompanyTypes?,
    val complete: Boolean, val sinceMillis: Long?)                                  // sinceMillis: only the official last hour (E10)
data class AdGuardDestinations(val rows: List<AdGuardStatsRow>, val complete: Boolean, val sinceMillis: Long?)
enum class AdGuardCompanySort { Requests, Blocked }
fun List<AdGuardCompany>.sortedFor(sort: AdGuardCompanySort): List<AdGuardCompany>  // Blocked: blocked, then requests, as the website
suspend fun AdGuardWebApi.companies(query: AdGuardStatsQuery): ApiResult<AdGuardCompanies>
suspend fun AdGuardApi.companies(query: AdGuardStatsQuery, siteOf: (String) -> String): ApiResult<AdGuardCompanies>
suspend fun AdGuardApi.destinations(query: AdGuardStatsQuery): ApiResult<AdGuardDestinations>
fun AdGuardLogFilter.forStatsPick(pick: AdGuardStatsPick, span: AdGuardStatsSpan, websiteLog: Boolean, onlyBlocked: Boolean = false): AdGuardLogFilter?
```
- Next page: private = the `pages` entry after the one with `current`; official = `navigation.next.page_cursor`. Same filters with the cursor. At most five pages of 1,000.
  First page failed → the failure; a later one → the rows so far, `complete = false`. `sinceMillis`: first point of `stats/time`, asked along only for `Hour1`.
- [ ] Failing tests (MockWebServer, real clients): exact path and parameters of all three; `ZZ` for "Unknown destination" alone (private only, E8); two pages joined; second page 500 → `complete = false`;
  a cursor that never ends stops after five; `null` rows, missing `stats`, malformed and empty body, 400, 401, offline; no API key on the private path; unnamed official row → site; `""` → `UNKNOWN_COUNTRY`.
  Rules: the order of one device's companies, measured: 426, 28, then three with 5 blocked by requests (1,000, 188, 7), stays exactly so; `forStatsPick(…, onlyBlocked = true)` sets the status and keeps everything else.
- [ ] Mutation checks: tie rule; `complete` always true; `ZZ` dropped; `onlyBlocked` ignored.

### Task 3 — ViewModel
**Files:** `AdGuardStatsViewModel.kt` (290 lines), `AdGuardStatsUiState.kt`; new `viewmodel/adguard/AdGuardStatsPages.kt` (state of the pages and the plain class that reads them, so the ViewModel stays under 400).
**Interfaces, produced:** `sealed interface AdGuardStatsPage { data class Companies(val country: String? = null); data object Destinations }`; state `page: AdGuardStatsPage?`, `list: AdGuardStatsListState`
(rows, `outdated`, `loading`, `refreshing`, `error`), `sort`; `openPage(page)`, `closePage()`, `setSort(sort)`, `logFilter(pick, onlyBlocked)`.
- `Companies(country)` replaces the country filter for this page only, also on the way to Logs; Back returns to *Destinations*, else to the tab.
- While a page is open, a new period or filter asks only for the page; closing it then asks for the tab, if its question changed.
- Mapping and `siteOf` on an injected dispatcher (100 KB of JSON rows, and OkHttp's list is a file). Website fails → official, through the existing `webFallback`, remembered in `websiteBroken`.
- [ ] Failing tests: review focus 3 and 5; the sort asks nothing; a page opened twice asks once and refreshes when pulled; API key reads the official list; country page → Logs filter has that country, not the tab's; `show()` from Home closes an open page.
- [ ] Mutation checks: late answer accepted; country page changes the tab's filter; closing asks although nothing changed.

### Task 4 — Pages, sheet, "See all"
**Files:** new `ui/screens/adguard/AdGuardStatsPagesScreen.kt`, `AdGuardStatsRowSheet.kt`; `AdGuardStatsScreen.kt`, `AdGuardStatsCards.kt`, `MainActivity.kt`, `strings.xml`.
- `SettingsScreenScaffold` with `onBack`; `StatsFilterBar`, `AdGuardStatsFiltersSheet`, `StatsRow` and `adGuardLoadStateItems` are used again. Row keys: position-independent id, else name + top domain, made unique (review focus 1).
- "See all companies" / "Traffic destination" as the last line of the two cards, 48 dp high, also when the card couldn't be read.
- The tab bar is hidden on a page: `onExpandedChange`, as the NextDNS tab does; Back in the order sheet → page → tab.
- TalkBack: a row is one button ("Google, 246 domains, 434 blocked, 5,877 requests"); the share bar is decoration, the percentage is text.
- Previews light and dark: both pages full, API key, cut list, last hour with a key, empty, offline, 200 % font, both sheets. Rendered in a throwaway copy (CLAUDE.md §12) and looked at; taps driven there.

### Task 5 — Live check, gate, docs
- Live through the app's own code: both pages against the website at the same minute, both sorts, with a country, with an API key; four ways of a sheet compared with the log's ungrouped row count. Token revoked **and checked** (401).
- Self-review (CLAUDE.md §4 step 4), then the gate from a clean build; APK size; R8 mapping keeps the new DTOs.
- CHANGES, `docs/phone-test.md` section Q, PROJECT.md, design §7.12, inventory §7, AdGuard plan §0.17, handoff.

## Acceptance

1. "See all companies" and "Traffic destination" open the pages with the tab's period and filters; the first five rows are the card's five.
2. Companies: the website's rows, numbers and both orders; with an API key too, except the highlight card.
3. Destinations: every request is in a row, so the rows add up to the tab's total ("Last hour" says since when it counts).
4. Every arrow in a sheet opens Logs with the same period and filters and the same number of requests (a search for a domain or site may find longer names too, as in 9a); Back returns to the page at the same place.
5. Opening a page sends one request (two with "Last hour" from the official API; one more per 1,000 rows), changing the sort none.

**Out of scope:** the map; a full list of domains (AdGuard gives at most 50 and the website has no page for it); exporting.
