# AdGuard Slice 8.7: Parental control — implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans (inline, no subagents: CLAUDE.md §3).
> Steps use checkbox (`- [ ]`) syntax. Each task: tests first, then the code; the gate once after the implementation
> (owner, 2026-12-18 and 2026-12-19); one commit per task with its CHANGES entry when the owner asks.
>
> **Status: written 2026-12-19 (AdGuard plan §0.13); P1–P6 approved by the owner as recommended (2026-12-19).**
>
> **Status: done 2026-12-19** (Tasks 1–6, seven commits: Task 4 split into 4a refactor and 4b feature; then the
> independent review's fixes `6e547a5`; CHANGES.md entries of that date). Gate green from a clean build: 826 tests per flavor, lint no new issues, both release APKs,
> instrumented tests compile [run 2026-12-19]. Mutation checks: six, each caught (CHANGES). Live end-to-end check of
> the bodies the app sends (throwaway server, deleted; token revoked and checked). Changes from the plan: dialogs keep
> their state in plain `remember` like the other AdGuard pages (not `rememberSaveable`); the overlap check looks at
> the day and the next day (stored pauses never cross midnight); the services page's group chips, the categories page
> and "Respond to blocked domains" stay for 8b as planned; ADNS's letter badge was extracted rather than copied.
> Commit 4b holds ~600 lines of app code (previews included), over the ~400 guide. Pages not seen on a phone.

**Goal:** Settings → Parental control for the AdGuard server being configured, as the website has it for every
login: the master switch, Block adult websites, Safe search, YouTube restricted mode, **Block popular services and
websites** (search, a switch per service) and **Pause schedule** (Monday … Sunday, add / edit / remove pauses, All
day, pauses across midnight). "Block websites by category" opens the website (categories need the private API: 8b).

**Architecture:** One settings read (8.1b snapshot, now with the schedule) plus, for the services page, one read of
the official services catalog, both through `AdGuardServerSettingsPage` (which learns that second read in Task 1 and
takes over Blocklists). Switches are registry rows written like Security. `blocked_services` and the schedule's
`daily_schedule` are lists that AdGuard replaces whole, so both change only through `editServerList` with a pure
edit. The schedule's rules (split at midnight, overlaps, limits) are one pure, tested file.

**Tech stack:** Kotlin, Compose (Material 3 Expressive components from `ui/components/`; Material 3 `TimePicker` as
ADNS already uses it), Retrofit + Gson, JUnit 4, MockWebServer, coroutines-test. No new library, no new network host
(`api.adguard-dns.io` only; the website link opens in the browser).

**Spec:** AdGuard plan §0.13 K1–K8 and §4.5 (corrected 2026-12-19); screens design §7.9 (corrected 2026-12-19);
`docs/API.md` §3.4–§3.5 (schedule facts of 2026-12-19); inventory §3.11.

## Decisions for the owner (yes / no each; recommended answers first)

| # | Question | Recommendation |
|---|---|---|
| P1 | Pauses across midnight, as the website (saved as two periods, one write)? | **yes** (K3; a "school night" 21:00–07:00 is the common case) |
| P2 | Drop "copy to other days" from 8.7 (the website has none)? | **yes** (K4; can return later as our own touch) |
| P3 | Services page without group chips for now (chips need the private catalog, password logins only: 8b)? | **yes** (K5) |
| P4 | "Block websites by category" as a row that opens the website until 8b? | **yes** (K6) |
| P5 | Read the deprecated per-day `enabled` only to detect a day the app must not touch (never written)? | **yes** (K1; otherwise a write could delete hidden periods) |
| P6 | Strings in the dashboard's wording (D15, H5 option a)? | **yes**, as for 8.5/8.6 |

## Global constraints

- Labels: `R.string` with the dashboard's wording and its `window.LOCALES.en` key in a comment (read 2026-12-19:
  `parental_*`, `parental_pause_*`, `parental_control_checkbox_*`, `parental_control_disabled_warning`,
  `parental_enable`, `parental_services_blocked`). Our own texts marked "our wording". `…` not `...`.
- Every list write: `editServerList` only, edit by value (service id; day and period), never a list the page holds
  (CLAUDE.md §9). Opening a page sends only GETs (AG-24). No remote icons: `icon_svg` is never shown (AG-22, D13
  letter badge). Wording never says the schedule "blocks" (F8).
- Lint `warningsAsErrors`; every new string used; previews light and dark; ≤ ~400 code lines per commit.

## Facts this rests on [live 2026-12-19, throwaway server `probe-8.7`, deleted; website and bundle read signed in]

- `parental_control_settings` = `{enabled, block_adult_websites_enabled, engines_safe_search_enabled,
  youtube_safe_search_enabled, blocked_services: [141 × {id, enabled}], screen_time_schedule: {daily_schedule: […]}}`.
  A new server: parental off, the three switches on, no service blocked, `daily_schedule: []`.
- `GET /oapi/v1/web_services` → 141 `{id, name, icon_svg}`, the same ids as `blocked_services`; no group.
- `daily_schedule` is **replaced** by what is sent; a day not sent is gone; a day with `periods: []` is dropped; a
  repeated day keeps only its first entry (200, silent); 6 periods → 400 `FIELD_REACHED_LIMIT` on
  `…daily_schedule[0].periods`; `hours: 24` → 400 `FIELD_WRONG_VALUE`; `start == end` accepted; overlapping or
  touching periods → 400 (2026-11-28). The read adds deprecated `from_time`/`to_time` (= first period) and
  `enabled: true` to each day; days without pauses are absent.
- Website: per-day writes through the private `PUT …/parental/schedule/{DAY} {periods}` (not used here); End ≤ Start
  → two periods on two days; End 00:00 not selectable; inclusive overlap over the day, the next day and the previous
  day's spill-over (in practice only stored start = end pauses spill; Task 3 checks the day and the next day); 0–23 hours, 0–59 minutes; All day = 00:00–23:59 and replaces the day; + hidden on an all-day day,
  disabled at 5. Services: alphabetical by name, search, chips filter only. Off state: main page unchanged, sub-pages
  show the "isn't applied" notice with Enable.

## Review focus (inputs no ordinary test would think of)

1. **The schedule changed on the website between showing and saving** (a day added or a pause removed): the edit
   works on the fresh list, finds its pause by value, refuses when it's gone (`Refused` → "changed elsewhere"), never
   brings back what was removed. → Task 3, Task 5.
2. **A day the app can't send back whole** (repeated day, broken period, deprecated `enabled:false`): schedule shown
   read-only with the website link; no write possible. → Task 3.
3. **Across midnight**: Sunday 22:00–07:00 continues into Monday; the overlap check looks at Monday's pauses and
   the Monday part counts against Monday's limit of 5. → Task 3.
4. **Stored oddities the app wouldn't create** (05:00–05:00, an all-day pause next to others written by an old
   client): shown as they are, removable, never rewritten unasked. → Task 3, Task 5.
5. **Services catalog read fails but settings work** (or the reverse): error with retry, never a half page. A service
   in `blocked_services` that the catalog lacks: shown by id, switchable, never dropped. → Task 1, Task 4.
6. **Account or server switched while a write runs; process killed with the pause dialog open; rotation; 200 % font;
   TalkBack** reads "Edit pause, Monday, 09:00 – 12:00". → Tasks 4–5.

---

## Task 1 — The page class reads a catalog too; Blocklists moves onto it (refactor only)

Why: AdGuard plan §0.13 K8. Blocklists and Parental's services page both need "settings + a catalog, both before the
page shows"; today only Blocklists has it, in its own copy of the page logic.

- [ ] Read `AdGuardServerSettingsPage.kt`, `AdGuardBlocklistsViewModel.kt` and both test files in full first.
- [ ] Give `AdGuardServerSettingsPage` an optional reference read (e.g. a type parameter `R` and a
  `reference: (suspend (AccountId) -> ApiResult<R>)?`, read together with the settings on open and refresh, kept in
  the state; `loaded` only once both worked; an error from either shows the page's error; writes never re-read it).
  Names are the implementer's choice; the contract above is fixed.
- [ ] Tests first in `AdGuardServerSettingsPageListTest` (or a new `…ReferenceTest`): both reads needed; one failing
  → error and no rows; refresh reads both; an answer for another (account, server) is dropped; a write doesn't read
  the catalog again.
- [ ] Move `AdGuardBlocklistsViewModel` onto the page class (its master switch through `set`, list edits through
  `editList`); its public state and actions keep their behaviour. `AdGuardBlocklistsViewModelTest` changes only where
  a type moved, never in what it expects (CHANGES says which lines changed and why).
- [ ] Mutation check: let the page show when only the settings read worked → a test fails.

## Task 2 — ADNS's time picker dialog into `ui/components/` (refactor only)

- [ ] Move the private `TimePickerDialog` (and `TimeSelectionButton` if it fits) out of
  `ui/screens/settings/RecreationSection.kt` (ADNS) into `ui/components/dialogs/`, unchanged in behaviour (24 h,
  `rememberTimePickerState`); `RecreationSection` uses it. Previews light and dark. No string changes.

## Task 3 — Data: registry rows, schedule rules, services catalog (no UI)

Files: `data/adguard/settings/AdGuardServerSettingsSnapshot.kt` (schedule), `AdGuardServerSettings.kt` (rows),
`AdGuardServerListEdit.kt` (nested path), new `domain/adguard/AdGuardSchedule.kt` (pure rules) and
`data/adguard/settings/AdGuardWebServices.kt` (catalog read), `AdGuardScheduleDayDto` (+ read-only `enabled`, P5).

- [ ] **Registry:** `parentalEnabled`, `blockAdultWebsites`, `safeSearch`, `youtubeRestricted` rows
  (`parental_control_settings`), `parental` list of rows; `all` extended. Tests: body of each is exactly one field.
- [ ] **Nested list path:** `AdGuardListSetting` takes a path (`listOf(section, …, field)`); existing rows keep
  two-element paths and identical bodies (existing body tests unchanged). New row `pauseSchedule` with path
  `parental_control_settings` → `screen_time_schedule` → `daily_schedule`. Test: exact JSON
  `{"parental_control_settings":{"screen_time_schedule":{"daily_schedule":[{"day_of_week":"MONDAY","periods":[{"start":{"hours":9,"minutes":0},"end":{"hours":12,"minutes":0}}]}]}}}`.
- [ ] **Snapshot:** `Parental.schedule: List<AdGuardScheduleDay>?`, `null` (unknown) when any day lacks a known
  `day_of_week`, any period lacks a field or is out of range, a day repeats, or a day has `enabled == false`. Days
  without periods are left out. Tests for each case.
- [ ] **`AdGuardSchedule` (pure):** time of day as minutes; `isAllDay`; `split(day, start, end)` → one or two
  (day, period) pieces (End ≤ Start → next day; End 00:00 refused); `overlaps(fresh, day, pieces, editing)` inclusive
  over the day and the next day (returns what it overlaps, for the message); limit 5 per day (the
  next-day piece counts there); edits `add(day, start, end)`, `edit(day, old, start, end)`, `remove(day, period)`,
  `setAllDay(day)` as `(List<AdGuardScheduleDay>) -> List<AdGuardScheduleDay>?` (null = refused: target gone, over
  the limit, overlap); output sorted Monday → Sunday, each day's periods by start, no empty or repeated day.
  Tests: every K2/K3/K4 rule, the website's own examples, Sunday → Monday, an edit that keeps its own slot, removing a
  stored 05:00–05:00. **Mutation checks:** make overlap exclusive at the boundary; skip the next-day piece in the
  limit; send an empty day → a test fails each time.
- [ ] **Services catalog:** `GET /oapi/v1/web_services` (already in `AdGuardApi`) mapped to
  `AdGuardWebService(id, name)` (entries without id or name dropped: reference data, §0.12 J7; `icon_svg` never
  kept). MockWebServer tests: path, parse, 401 empty body, malformed JSON, empty body, network failure.
- [ ] **Service edit (pure):** `setBlocked(id, on)` on the fresh `blockedServices` (entry by id; absent id → added;
  untouched entries returned as they are). Mutation: rebuild the list from the catalog → test fails.

## Task 4 — Parental page and Services page

- [ ] `AdGuardParentalViewModel` (plain `ViewModel`, factory, as Blocklists) on `AdGuardServerSettingsPage` with the
  `parental` rows and the services catalog as reference read (one ViewModel serves the main, services and schedule
  pages, as Blocklists serves two). Tests with fakes: switches, service switch through `editList`, search filter
  (pure function, by name, case-insensitive), sort by name, unknown id row, off-state flag.
- [ ] Router pages `ADGUARD_PARENTAL`, `ADGUARD_PARENTAL_SERVICES`, `ADGUARD_PARENTAL_SCHEDULE` (back goes to
  Parental), in the guard that leaves AdGuard pages when the account changes; Settings row "Parental control"
  between Security and User rules (website order [bundle 2026-12-19]: Devices, Blocklists, Security, Parental
  control, User rules, Access, Setup ID).
- [ ] Main page: master switch with the description, "Pause schedule ›", the three switches with descriptions,
  "Block popular services and websites ›" with "N services blocked" (our touch, dashboard string), "Block websites
  by category" opening `…/settings/parental/categories?server_id=…` (share the Blocklists screen's URL builder).
- [ ] Services page: search, letter badge (new `ui/components` piece, D13) + name + switch, the off notice with
  Enable (K7), loading / error / gone / offline as Blocklists.
- [ ] Previews light and dark: page, off, saving, offline; services, search with nothing found.

## Task 5 — Pause schedule page and pause dialog

- [ ] ViewModel actions call `AdGuardSchedule` edits through the page's `editList(pauseSchedule, …)`; the dialog's
  draft (day, times, all-day) is plain UI state and survives rotation (`rememberSaveable`: not a secret).
- [ ] Page: off notice with Enable; seven day rows ("No pauses" or each pause "09:00 – 12:00" / "All day" with Edit
  and Remove; Add pause hidden on an all-day day, disabled at 5 with the limit text); unknown schedule → read-only
  rows and "Edit on the website".
- [ ] Dialog: day, Start and End (Task 2's picker), All day with its warning, the next-day notice ("This pause goes
  into the next day. It will be saved as: …"), the overlap message naming days and times, Save disabled while
  invalid. Remove asks "Remove pause?" with "This will remove the pause on %day% (%time%)".
- [ ] Previews light and dark: week, all-day day, limit reached, unknown schedule; dialog normal, across midnight,
  overlap.

## Task 6 — Docs

- [ ] CHANGES (one entry per task, mutation checks named), `docs/phone-test.md` section N (Parental), PROJECT.md
  (file map, §5.4, roadmap), screens design §7.9 if anything changed, CLAUDE.md §15, handoff §1 and §3 (if the owner
  allows, G4), this plan's status. A live end-to-end check of the data code on a throwaway server (D18), as for 8.6,
  if the owner gives credentials in that session; it also tries to produce a deprecated `enabled:false` day (P5).
