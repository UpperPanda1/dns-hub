# AdGuard Slice C6 (8b.5, 10b): the account's settings, export of the log, API keys — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans (CLAUDE.md §3: no subagents unless the owner asks). Steps use checkbox (`- [ ]`) syntax.
>
> **2027-01-02: complete. C6.3, Tasks 5 and 6 (API keys), is dropped by the owner (D26).**
> **Status: Parts C6.1 (Tasks 1–3) and C6.2 (Task 4) built 2026-12-30 and 2026-12-31** (see "Built: what came out differently"). C6.3 comes after the linked IP address (C6c): the owner said yes to AS1 and AS2 (2026-12-31). Each task: tests first, single test classes while working, one commit with its CHANGES entry. The gate (CLAUDE.md §6) runs once, after the last task that is built. No emulator run unless the owner asks.

**Goal:** On the AdGuard account page the user decides what AdGuard keeps about them (log, statistics, for how long, time zone, reports), saves the log as a file and manages API keys; and the pages that are built already say the truth when less is kept.

**Architecture:** One read and one partial write of `account/settings`; what a value means (which periods exist, what is lost by a change) is pure code in `domain/adguard/`. Export and API keys are independent of it. Three parts, **C6.1** settings (Tasks 1–3), **C6.2** export (Task 4), **C6.3** API keys (Tasks 5–6): each can be the last one built.

**Tech Stack:** unchanged. No new library, no new host.

**Spec:** AdGuard plan §0.17 rows C6.1–C6.3 and the twenty-second review; screens design §7.14; inventory §3.16; facts `docs/API.md` §3.9 "Account settings, measured".

**Not in this slice:** Setup ID (C6b), linked IP and DDNS (C6c), members, custom domains, rate limit (C7), "Account type" (a survey).

## Built: what came out differently (C6.1, 2026-12-30)

- **The plan had missed a danger:** another time zone can end a pause that runs now, and the blocked category "Software" then cuts the app off from AdGuard. So the time zone is looked at first, on the server this phone is behind (`adGuardPhoneBehind`, taken out of Home's state), and only when that server has pauses.
- **The notices lead to the setting and back:** *Change* on Logs, Stats and Home opens the account page; Back returns to the tab (`accountFrom` in `MainActivity`), also when a number in Stats had led to Logs.
- **Logs keeps a period that is too long** and says so, for a number in Stats may ask for it; Stats and Home take the longest one kept.
- **The pause schedule has a row "Time zone"**, not only a sentence.
- **No call for `account/member_settings`** (F9), and the retentions stay usable while logging is off, unlike on the website.
- **The independent review** (a separate reviewer, owner's request) found four real faults: a question that would have opened on a later visit, whose button deletes; Logs and Stats going on with the old retention when a number led to them; the lost way back to Stats; "statistics go on" said while logging is off. All fixed. It found no way to delete anything unasked.
- **Two tests proved nothing at first:** a second account with the same token is the same account to the app. A test about switching accounts needs another token.

## Built: what came out differently (C6.2, 2026-12-31)

- **G6 was half wrong:** only the retention "None" gives an empty file. With logging switched off, what was logged before is still there. The dialog says "empty" for "None" only.
- **A bare 429 had the wrong words.** Elsewhere it means a limit of the plan, and the shared rule says so; here it is "Too many requests". A test found it before it was on a screen.
- **Who is to blame is decided where the stream is read.** The writer catches every error of a file, so a connection that broke would have been "The file couldn't be saved. Try another place." `exportLog` watches the stream and calls it a network failure.
- **The first two bytes have to be those of a ZIP file** before the place is opened: a 200 with something else in it doesn't replace an older log either.
- **Cancelling needed care twice:** Kotlin's `CancellationException` is a `RuntimeException`, which the file code catches; and tidying up needs `NonCancellable`.
- **Changing the account doesn't stop the file** (the plan had only the switch *before* it begins). Its message waits on the page of its account.
- **Not in the Logs tab:** AdGuard's file is the whole account's, whatever that tab shows.
- **The independent review** (a separate reviewer, owner's request) found nothing critical and confirmed that every failure before the first byte leaves an older file alone. Fixed after it: a refused export said nothing; turning the phone dropped the message; the test of the tidying up would have passed without it; the rule "the file will be empty" stood untested in the screen (now `AdGuardKeeping.logIsEmpty`); an answer could stay open when cancelled at the wrong moment.
- **Known, left as it is:** (1) a connection that breaks **after** the file has begun to arrive costs the older file; the alternative would be a second copy of the log on the phone. (2) When Android closes the whole app during "Save as", Settings opens on its first page, and the export begins only when the account page is opened again; the same for every "Save as" of the app (→ D4). (3) When the app is killed in the middle, a part of the file stays; programs for ZIP files refuse it.

## What was measured [live 2026-12-30: a server and a device made for it, DoH; website read signed in, every write aborted; bundle `aa636a6d…`]

| # | Fact | Consequence |
|---|---|---|
| F1 | `PUT account/settings` is partial, down to the nested field. Unknown retention: 400 without a reason. Unknown time zone: 400 with the field. **A `null` or a field AdGuard doesn't know: 200, nothing changes**, also `{"timezone": {"id": …}}`, the form the *read* has | The time zone is written as `timezone_id`. One non-null field per request, then a re-read that decides |
| F2 | **"Log DNS requests" off also stops the statistics.** Requests of that time are in neither, for good. What is there stays readable. In force after up to 15 s, both ways. The website's label doesn't say it | Said under the switch. Nothing is deleted, so no question |
| F3 | **A shorter log retention deletes at once and for good:** 3,178 rows → 160 within 2 s; set back 2 s later: still 160. Statistics stay | A question before, with what goes. **No *Undo*:** there is none |
| F4 | **Log retention "None": the log is empty at once, new requests aren't logged, statistics go on.** The switch still says "on" | The way to have numbers without a log; the website doesn't explain it. The built Logs tab would say "No requests yet. They appear here a few seconds after …": false |
| F5 | **Statistics "None": all gone but the running hour, which goes on counting** (3,216 → 18, then 21) | The built Stats tab would show that hour under "Last 90 days" without a word: it says "off" only at zero requests |
| F6 | The website offers only periods that fit the retention, in every period menu | The app offers all five, and "Last 90 days" shows seven |
| F7 | **The pause schedule of Parental control follows the account's time zone** [DNS answers]: a pause for "now" in Dhaka ended when the account moved to New York, and came back with it. The days of the statistics are cut by it too, the old ones again; the app's times are the phone's | Said where the time zone is chosen and on the built page, which names no clock |
| F8 | 518 time zones, `{id, label, offset}`, sorted by offset, today's offset; `Asia/Kolkata` and `Asia/Calcutta`, but not `CET` | A list with search; the phone's own zone first, when AdGuard has it |
| F9 | Reports: the website writes `account/member_settings` (inventory: "Team plans"; it works on a free plan). `account/settings.statistics_notifications_enabled` is the same switch: either write shows in both | No extra call |
| F10 | **`POST query_log/download_link?format=JSON\|CSV`**, which no button of the website uses → `{"download_link": "/public_api/v1/query_log/download/<uuid>?format=…"}`; `GET` of it → a ZIP with one file, at once (3,168 requests: 0.8 s, 24 KB; as text 711 KB). **It needs no sign-in and is live**: after the log was cleared it was empty. About three downloads in a row, then 429 (plain text) | The log can be saved without an e-mail. The link is a secret like the one of the settings (CLAUDE.md §9) |
| F11 | The file has device, site, company, status, protocol, countries, but **not the server and not the reason**. **Its times are the account's time zone marked `Z`**, so off by six hours here | Said when saving. The file stays AdGuard's own |
| F12 | The website's own export: `POST query_log/download` → `GET …/download` says `PROCESSING`, after 22 s `READY` with `ttl_hours: 48`; the next one after an hour (429) | See AS1 |
| F13 | API keys: `POST api_tokens {name}` → the key (43 characters) once; the list shows stars and its last four. Name 1–64, not blank; **AdGuard takes the same name twice** (the website's page doesn't). No limit up to 22. Works at once, also after renaming; refused at once after `DELETE` (unknown id: 404) | The app checks the name. The website's warning that renaming "may break connections" isn't taken over |
| F14 | All of it refuses API keys (401) | One row to the website, as for *Clear statistics* |

## Checked again before building C6.2 (2026-12-31)

| # | Finding | Evidence | Change |
|---|---|---|---|
| G1 | **The plan didn't say when the chosen file is opened**, but that it is emptied "on a failure". Built that way, a 429 or no connection could cost the user an older log they had chosen to replace | [src] `AndroidAdGuardDocuments.write` opens with `"wt"`, which empties the file | The file is opened only when AdGuard has answered 200 and its first bytes are there. Broken off after that: emptied and discarded, as planned |
| G2 | **How long a big log takes was open**, and the app gives up after 15 s without an answer | [live] first byte: 0.4 s for 3,200 requests, 0.7 s for 12,200, 1.0–1.2 s for 52,000; the file comes in pieces | No longer wait needed; no change to the client. Several 100,000 requests weren't tried |
| G3 | No length is sent, so there is no "42 %" | [live] `Transfer-Encoding: chunked` | A turning sign, no percentage. A file cut short is noticed by OkHttp, and a test pins it |
| G4 | The second request needs nothing for "no sign-in": the interceptor adds the credential to `/oapi/` and `/api/` only | [src] `AdGuardCredentialInterceptor` | A test only |
| G5 | `POST …/download_link` is in the snapshot of the website's calls; only the `GET` needs the named exception | [src] `AdGuardWebApiPathsTest` | — |
| G6 | An empty log gives a file with nothing in it | [live 2026-12-30] | With `logsNothing` (Task 1) the dialog says so before |
| G7 | **C6.3: the list of keys is inside an object**, `{"tokens": […]}` | [live] | Task 5 reads it so |

## Decisions (owner)

| # | Question | Recommended |
|---|---|---|
| **AS1** | The website e-mails the log. Save it as a file instead (F10)? | **Yes, the file only.** Quicker, no e-mail with your browsing history, and no wait of an hour. It does what the e-mail does, as with the profile for iPhone (8.9) |
| **AS2** | API keys in the app, or a link to the website? | **In the app** (D22, D23). It is the part fewest people need, so it comes last and can wait if time is short |

My own calls, said here so they can be corrected: everything stands on the account page, as on the website, and only the lists (time zone, API keys) are pages; the log switch asks nothing, for nothing is deleted.

## Global Constraints

- CLAUDE.md §8–§11. Private calls only when `Account.hasAdGuardWebApi`, declared in `AdGuardWebApi` only.
- A re-read decides, never the 200. After an unclear answer the setting is unknown and read again.
- **Whether something is deleted is judged by a fresh read** at the moment of the tap, never by what the page shows: the website may have made the retention longer since. No answer, or a value the app doesn't know: ask.
- The export link and a new key: hidden in `toString()`, never in saved state, a log or a message. The key lives in memory until its dialog closes.
- Wording: AdGuard's keys `account_settings_*`, `retention_*`, `api_keys_*` in a comment (D15), except where F2, F3 and F13 show it to be wrong or silent.

## Review Focus

1. **The page says "Last hour", the website has set 90 days since; the user picks 24 hours** → that deletes 89 days: asked. Task 3.
2. **Logging off or retention "None" set long ago on the website** → Logs, Stats and Home say so and don't promise requests. Task 1.
3. **Account switched while the time zones, a question or a new key are on the screen** → they close; an answer for the old account isn't shown. Tasks 3, 6.
4. **The connection breaks in the middle of saving the log** → no half ZIP stays behind. Task 4.
5. **No answer to "Create"** → a key may exist that nobody has seen: said, with the way to delete it. Task 6.

---

## Part C6.1: what AdGuard keeps

### Task 1: Built pages say what is kept (a fix)

**Files:** new `domain/adguard/AdGuardKeeping.kt` + `AdGuardKeepingTest`; `AdGuardWebLogDtos.kt` (`retention` of the log); new `data/adguard/account/AdGuardAccountSettings.kt` + test; `AdGuardLogsUiState/ViewModel`, `AdGuardStatsUiState/ViewModel`, `AdGuardHomeUiState/ViewModel` and their tests; `AdGuardLogsScreen`, `AdGuardLogPeriodPage`, `AdGuardStatsScreen`, `AdGuardHomeBlock`, `AdGuardPauseScheduleScreen`; `strings.xml`

**Produces:**
- `enum class AdGuardRetention(val apiValue: String, val millis: Long) { None, Hour1, Hours24, Days7, Days30, Days90 }` (`NONE`, `HOUR_1`, `HOURS_24`, `DAYS_7`, `DAYS_30`, `DAYS_90`; `None.millis = 0`)
- `data class AdGuardKeeping(val logging: Boolean?, val log: AdGuardRetention?, val statistics: AdGuardRetention?)`; `null` = unknown, a value AdGuard adds later included
- `val AdGuardKeeping.logsNothing: Boolean` (`logging == false || log == None`); `enum class AdGuardCounting { Stopped, RunningHour }` and `fun AdGuardKeeping.counting(): AdGuardCounting?` (`logging == false` → `Stopped`, else `statistics == None` → `RunningHour`)
- `fun AdGuardRetention?.spans(): List<AdGuardStatsSpan>` and `ranges(): List<AdGuardLogRange>`: what fits; unknown → all; `None` → the first only
- `data class AdGuardAccountSettings(val protected: Boolean?, val keeping: AdGuardKeeping, val timezone: AdGuardTimezone?, val reports: Boolean?)`, `data class AdGuardTimezone(val id: String, val label: String)`, `suspend fun AdGuardWebApi.accountSettings(): ApiResult<AdGuardAccountSettings>`; `isLoggingOn` and `areStatisticsKept` go

What the pages do: **Logs:** empty and `logsNothing` → `LoggingOff`; **Stats and Home:** a line above the numbers for `counting()`, whatever the numbers are; period menus take `spans()`; a chosen period that doesn't fit becomes the longest that does. **Pause schedule:** a line "Times are in the time zone of your AdGuard account"; with a password sign-in its name behind it. Stats and Logs read the settings once beside their first read and with every refresh, as a side job: no page waits for it, and without an answer everything is as today. Servers and Devices keep all five periods (left as it is: they would need a call for a menu).

- [x] **Step 1: Failing tests.** `AdGuardKeepingTest`: the six values; `"DAYS_365"` → `null` → all spans; `logging=true, log=None` → `logsNothing`, `counting()==null`; `logging=false` → `Stopped` also with `statistics=None`; `Days7.spans() == [Hour1, Hours24, Days7]`; `Hours24.ranges()` ends with `Hours24`. ViewModels: `an empty log with retention None says that nothing is logged`; `statistics None with 18 requests in the running hour says so`; `logging off is said although there are numbers`; `a period longer than kept becomes the longest`; `without an answer nothing changes`; `an API key never asks`.
- [x] **Step 2:** run `--tests '*AdGuardKeepingTest' --tests '*AdGuardLogsViewModelTest' --tests '*AdGuardStatsViewModelTest' --tests '*AdGuardHomeViewModelTest'`; the new ones fail. **Implement**, run again: pass.
- [x] **Step 3: Mutations:** `logsNothing` without `log == None`; `counting()` only at zero requests. Each fails a test.
- [x] **Step 4: Commit** "Say what AdGuard keeps on Logs, Stats and Home".

### Task 2: The writes

**Files:** `AdGuardWebApi.kt` (`updateAccountSettings(@Body JsonObject)`, `getTimezones()`), new `AdGuardWebAccountDtos.kt`, `AdGuardAccountSettings.kt`, `AdGuardHomeWrites.kt` (its own body class goes); tests `AdGuardAccountSettingsTest`

**Produces:**
- `sealed interface AdGuardAccountChange { Protection(on); Logging(on); LogRetention(value); StatisticsRetention(value); Timezone(id); Reports(on) }` and `internal fun AdGuardAccountChange.toBody(): JsonObject` with exactly one leaf
- `suspend fun AdGuardWebApi.changeAccount(change: AdGuardAccountChange): ApiResult<Unit>`
- `suspend fun AdGuardWebApi.timezones(): ApiResult<List<AdGuardTimezone>>`

- [x] **Step 1: Failing tests** with `MockWebServer`: the exact body of each of the six, e.g. `{"query_log_settings":{"retention":"HOURS_24"}}`, `{"timezone_id":"Europe/Berlin"}`; 400 with and without fields, 401, empty body, malformed list, network failure; a time zone without an id is left out.
- [x] **Step 2: Implement; pass.** The existing tests of the protection switch stay unchanged and green.
- [x] **Step 3: Commit** "Add changing AdGuard account settings (calls)".

### Task 3: The group on the account page

**Files:** new `viewmodel/adguard/AdGuardAccountSettingsViewModel.kt` + test; new `ui/screens/adguard/AdGuardAccountSettingsPart.kt`, `AdGuardTimezoneScreen.kt`; `AdGuardAccountScreens.kt`; `SettingsViewModel.Page`, `SettingsTabRouter` (page and `onAdGuardPage`); `strings.xml`

**Consumes:** Tasks 1 and 2. **Produces:** `fun AdGuardRetention?.deletes(new: AdGuardRetention): Boolean` in `AdGuardKeeping.kt` (`null` → `true`)

- State: `settings`, `saving: AdGuardAccountChange?`, `question: AdGuardRetentionQuestion?` (what, from, to), `notice`. One change at a time; the page's other switches wait.
- Retention: tap → dialog with the six values → fresh read → `deletes` → question, else write → re-read → message. Logging off: both retention rows stay usable (the website locks them; F3 works all the same), the switch's description says "Statistics stop too. What is there stays."
- After a shorter retention or "None" the Logs and Stats tabs must not go on showing what is gone. Logs reads again whenever it is shown [src `AdGuardLogsViewModel.open`]; check the same for Stats and Home, with a test each.

```text
 Logs and Statistics                        Reduce log retention period?
 ┌────────────────────────────────────┐     Requests older than 29 December, 06:10
 │ Log DNS requests                [●]│     are deleted at once, for all servers and
 │ Without it, statistics stop too    │     devices. This can’t be undone. Statistics
 ├────────────────────────────────────┤     stay.
 │ Log retention                     ›│
 │ Last 90 days                       │                        Cancel   Reduce
 ├────────────────────────────────────┤
 │ Statistics retention              ›│     ←  Time zone
 │ Last 90 days                       │        Days in Stats and the pause schedule
 ├────────────────────────────────────┤        of Parental control follow it.
 │ Time zone                         ›│        [ Search                        ]
 │ (UTC+06:00) Asia/Dhaka             │        ◉ This phone: (UTC+01:00) Europe/Berlin
 ├────────────────────────────────────┤        ○ (UTC-11:00) Pacific/Midway
 │ Receive stats reports by email  [●]│        …
 └────────────────────────────────────┘
```

| Position | Taken from |
|---|---|
| Group, rows, switches | `AdGuardGroup`, `ToggleSettingRow`, `NavigationSettingRow` as on Advanced |
| Retention dialog | `AdGuardAnswerDialog` / `AdGuardRadioRows` |
| Question | `DestructiveConfirmationDialog` |
| Time zone page | `AdGuardSearchField` + `RadioSettingRow`, lazy with keys |
| API key account | `AdGuardClearOnWebsiteRow`'s pattern |

- [x] **Step 1:** `ui-consistency:finding-patterns` once for this page.
- [x] **Step 2: Failing tests:** `deletes`: `Days90→Days7` yes, `Days7→Days90` no, `Hour1→None` yes, `null→Days90` yes. ViewModel: `the fresh read decides whether to ask` (page `Hour1`, fresh `Days90`, picked `Hours24` → question, no write); `longer asks nothing`; `a failed fresh read asks`; `a lost answer is read again`; `200 without a change is a failure`; `another account closes the question`; `two taps write once`.
- [x] **Step 3: Implement; pass. Mutation:** the fresh read replaced by the shown value fails.
- [x] **Step 4:** previews (light, dark, API key, 200 % font); rendered on the JVM (CLAUDE.md §12). `ui-consistency:verifying` done inline. **Live**, the app's own code: each setting and back, in a `finally`.
- [x] **Step 5: Commit** "Add AdGuard's log and statistics settings". **C6.1 can stop here.**

## Part C6.2: the log as a file

### Task 4: Export logs

**Files:** `AdGuardWebApi.kt` (`getLogExportLink(format)`, `@Streaming getLogExport(token, format): Response<ResponseBody>`), `AdGuardWebLogDtos.kt`; new `data/adguard/logs/AdGuardLogExport.kt` + test; `AdGuardDocuments` and `AndroidAdGuardDocuments`; new `viewmodel/adguard/AdGuardLogExportViewModel.kt` + test; `AdGuardAccountScreens.kt`; `AdGuardWebApiPathsTest` (the download comes from an answer: its second named exception)

**Produces:**
- `enum class AdGuardLogFormat { Csv, Json }`
- `suspend fun AdGuardWebApi.exportLog(format, write: suspend (InputStream) -> Boolean): ApiResult<Boolean>`; the link must be exactly `/public_api/v1/query_log/download/<letters, digits, hyphens>?format=<format>`, or `SerializationFailure` and no second request
- `AdGuardDocuments.write(destination: String, content: InputStream): Boolean`: streamed, for a full log can be many megabytes. It is called only after a 200, and reads the first bytes **before** it opens the file (G1); on a later failure the file is emptied, so that `discard` (which only removes empty files) takes it away

Flow: *Export logs* → dialog: CSV or JSON, "All servers and devices, as a ZIP. The file's times are in your AdGuard time zone, Asia/Dhaka, though it calls them UTC." → "Save as" (`dns_query_logs.zip`) → message. 429 → "Try again in a few minutes".

- [x] **Step 1: Failing tests:** both requests and no `Authorization` on the second; a link to another host, with `..`, another format, empty → no second request; 429 as plain text; **a 429, no connection or an unknown link → the chosen file was never opened** (G1); a body cut off half-way → failure and an emptied, discarded file; `toString()` without the link; account switched while "Save as" is open → nothing written; `logsNothing` → the dialog says that the file will be empty (G6).
- [x] **Step 2: Implement; pass. Mutations:** the link check; opening the file before the answer. **Live:** a file of the throwaway account opened and counted.
- [x] **Step 3: Commit** "Export AdGuard's log as a file".

## Part C6.3: API keys

### Task 5: The calls

**Files:** `AdGuardWebApi.kt`, new `AdGuardWebKeyDtos.kt`, new `data/adguard/account/AdGuardApiKeys.kt`, `domain/adguard/AdGuardKeyNames.kt`, tests for both

**Produces:** `data class AdGuardApiKey(val id: String, val name: String, val ending: String?, val addedMillis: Long?, val active: Boolean)`; `class AdGuardNewKey(val name: String, …)` with `reveal()`, hidden in `toString()`; `apiKeys()`, `createApiKey(name)`, `renameApiKey(id, name)`, `deleteApiKey(id)` on `AdGuardWebApi`; `fun checkKeyName(name, others): AdGuardKeyNameProblem?` (`Blank`, `TooLong` over 64, `Taken` whatever the case)

- [ ] **Step 1: Failing tests** (requests, the list inside `{"tokens": […]}` (G7), 400 with `FIELD_REQUIRED` / `FIELD_WRONG_VALUE`, 404, an entry without an id left out, no stars in `ending`). **Implement; pass. Commit** "Add AdGuard API keys (calls)".

### Task 6: The page

**Files:** new `AdGuardApiKeysViewModel.kt` + test, `AdGuardApiKeysScreen.kt`; router as in Task 3

- List: name, "…a1B2 · added 1 December"; *Create*, *Rename*, *Delete*. New key: shown once with *Copy* (as `copySecret`, marked sensitive), "You will see the API key only once".
- **Delete names what stops:** an account on this phone that signs in with the key (its last four characters are the same) is named in the question: it will be signed out.
- No answer to *Create*: read the list; a new entry with this name → "The key exists, but it couldn't be shown. Delete it and create another."

- [ ] **Step 1: Failing tests:** `a key without an answer is named as unseen`; `the question names this phone's account`; `the key is gone after the dialog closes` and `after another account`; `a taken name asks nothing of AdGuard`.
- [ ] **Step 2: Implement; pass;** previews; **live:** create, use once, rename, delete, 401. **Commit** "Manage AdGuard API keys".

### Afterwards

- [ ] The gate, once, from a clean build. Review the diff adversarially (CLAUDE.md §4). Docs: CHANGES, handoff, PROJECT.md §2 and §5.4, `docs/API.md`, inventory §7, design §7.14, `docs/phone-test.md` section AE; AdGuard plan §0.17. Commit and push when the owner asks.
