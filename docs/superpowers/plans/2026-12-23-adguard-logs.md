# AdGuard Slice 10.1: the Logs tab — implementation plan

> **For agentic workers:** superpowers:executing-plans (inline, no subagents: CLAUDE.md §3). Tests first per task; the
> gate once after the implementation (owner, 2026-12-23); one commit per task with its CHANGES entry when the owner asks.
>
> **Status: written 2026-12-23 (AdGuard plan §0.16). Revised the same night for complete
> parity (D23, both sources). P1–P7 approved by the owner (2026-12-23).**
>
> **Built 2026-12-23.** Changed from the plan while building:
> - A **401** on the website's call tries the official log once (the authenticator refreshes only on official paths), then the
>   website's again; the plan called it an ordinary error.
> - Device names are read only for the official log: the website's rows carry them.
> - Coming back to the tab reads the newest page again, unless the user had scrolled into older pages.
> - The private API lives in `data/adguard/web/` (the package `proguard-rules.pro` already kept), not in `api/`.
> - Seen for the first time: the screens were rendered on the JVM in a throwaway copy (Robolectric, not in the project). That
>   changed four things: long names are cut at their start, the badge ignores `www.`, "Adult websites" as the reason, and a colon.
> - Not in the row: the company (it is in the details; the row was full with result, device and time).

**Goal:** with an AdGuard account in use, a **Logs** tab shows the chosen server's requests: what was asked, what
happened to it and why, by which device and when; a tap opens the details. Read only.

**Architecture:** two sources behind one model (D23): the website's own call (`query_log/scrollable`) for e-mail/password
sign-ins, the official `query_log` for API keys and as fallback. Pages are turned into app models in `data/`, folded into rows by pure
functions in `domain/adguard/`, held by a plain `ViewModel`, shown by a new screen. Names (devices, blocklists,
services) come from reads that already exist. NextDNS's Logs screen stays as it is.

**Tech stack:** what is there (Kotlin, Compose, Retrofit + Gson, coroutines-test, MockWebServer). No new library, no
new host (`api.adguard-dns.io` only; the private paths are on it too).

**Spec:** AdGuard plan §0.16 (N1–N14) and §0.15's rules for every slice; screens design §7.13; `docs/API.md` §3.3 "Query
log, measured".

## Decisions for the owner (yes / no each; recommendation first)

| # | Question | Recommendation |
|---|---|---|
| P1 | Show the newest requests **whatever their age** (`LAST_DAYS_90`, the longest period), as the website does, not the last 24 hours? | **yes** (N1: with 24 hours the test account's tab would be empty although it has 16,100 requests) |
| P2 | Put **All / Blocked** chips into 10.1 already? | **yes** (N4: only 3 % of rows are blocked; "why is this blocked?" is what the tab is for) |
| P3 | Call a request "Blocked" when AdGuard replaced the answer because of *Block adult websites*, threats or new domains, although its log says "Modified"? | **yes** (N3: the site didn't open; "Modified" would hide that) |
| P4 | Fold repeated lookups of one visit into one row ("3 requests"), the details listing the types? | **yes** (N5: 38 % fewer rows; never folds different results or devices) |
| P5 | Fix the User rules bug for names with non-Latin letters first (Task 0)? | **yes** (N2: such a rule is saved but does nothing) |
| P6 | Stop the once-a-second redraw of the whole app now (Task 1), not in 12b? | **yes** (N7: it also redraws the new tab; no library needed) |

| P7 | Read the log the way the **website** does for e-mail/password sign-ins, the official way for API keys (D23, N11)? | **yes**: your 1:1 request; it also gives company names, the client's IP address and real row ids |

## Parity with the website's page

| Website | Here |
|---|---|
| Status, domain, company, device, date, client | row: status, domain, reason, device, time, company; client in the details |
| Every technical lookup is a row | folded (P4), each request listed in the details; 10.2 adds a "Group requests" switch, so the exact view is there too |
| Request details | the same fields, plus the reason with its blocklist and rule |
| All filters, period, auto refresh (5, 10, 30 s), "New events available" | 10.2 |
| Block domain, Create rule with the domain level | 10.3 |

## What is better than the website (D22)

- One row per visit, not one per technical lookup. The reason stands in the row ("AdGuard DNS filter"), not in a tooltip.
- An adult or dangerous site that was stopped says "Blocked".
- A lookalike name shows its real form (`xn--…`) in the details: `еріс.com` in Cyrillic looks exactly like `epic.com`.
- Street-level network data stays hidden until asked for.

## Global constraints

- Opening the tab sends only GETs (AG-24). No polling. No request before the tab is opened. No remote icon: `LetterBadge`
  (AG-22, D13); never `nextDnsFaviconUrl`.
- Domains, client network, ASN and country are never logged or saved, and are not in any `toString()`.
- Labels: dashboard wording (D15) with the `window.LOCALES.en` key in a comment: `processed`, `blocked`, `unblocked`,
  `filtering_action_status_modified`, `filtering_action_source_*`, `query_log_modal_title` "Request details", `device`,
  `dns_server`, `type`, `country`, `request_type`, `company`, `response_code`, `secured_request`, `client`,
  `query_log_nothing_found`. Our own texts are marked "our wording".
- Lint `warningsAsErrors`; every new string used; previews light and dark; about 400 code lines per commit at most.

## Task 0 — Fix: rules for names with non-Latin letters (bug in 8.5)

**Files:** `domain/adguard/AdGuardUserRules.kt`, `AdGuardUserRulesTest.kt`.

**Cause.** `isDomain` accepts any letter, and the dialog writes `||münchen.de^` as typed. DNS only carries the ASCII form
(`xn--mnchen-3ya.de`), and AdGuard compares the rule with that: the Unicode rule never matches, the `xn--` rule does
[live 2026-12-23].

- [x] Failing tests: Block / Unblock with `münchen.de` build `||xn--mnchen-3ya.de^` / `@@||xn--mnchen-3ya.de^`; ASCII input
      is unchanged, including case and `_`; an `xn--` rule already stored makes the Unicode input a duplicate; a name that
      can't be converted, or whose label gets too long, is `NotDomainOrIp`; `straße.de` is refused (see below); IPs unchanged.
- [x] `adGuardAsciiDomain(text): String?` with `java.net.IDN.toASCII` (in the JDK and Android, no library). It follows the
      older IDNA 2003 rules, which turn `ß` into `ss` and Greek final `ς` into `σ`: **another domain**. Names with those
      letters, or with the invisible joiners U+200C/U+200D, are refused; the `xn--` form can still be typed.
- [x] Custom rules and comments stay as typed. Stored Unicode rules are not rewritten by themselves; editing one saves the
      ASCII form.
- [x] Mutation: return the text unconverted → a named test fails.

## Task 1 — The uptime text redraws only itself

**Files:** `MainActivity.kt`, `ui/screens/HomeScreen.kt`.

- [x] `MainActivity` stops collecting `runningTimeFlow` at the root; Home gets the flow's value through a lambda or a small
      composable that collects it itself, so only the text recomposes, and nothing ticks on other tabs (`WhileSubscribed`
      then ends the loop after 5 s).
- [x] No behaviour change. There is no JVM test for recomposition: say so in CHANGES. In the background Home still
      collects (`collectAsState`); that part stays in 12b, because it needs `lifecycle-runtime-compose` (*owner*).

## Task 1b — `AdGuardWebApi`: the private API's one door

**Files:** `data/adguard/api/AdGuardWebApi.kt` (+ `AdGuardWebLogDtos.kt`), `data/network/ApiClient.kt`, tests.

The HTTP layer is ready: `AdGuardCredentialInterceptor` sends private paths only a Bearer token, never an API key, and the token
authenticator treats their 401 separately (CLAUDE.md §11). Missing are the interface and the rules around it.

- [x] `ApiClient.adGuardWebApiFor(account)`, built by `adGuardAccountClient` with the app's one `AdGuardRefreshLocks`, same host.
- [x] `Account` tells the UI whether private features exist (`hasWebApi`: signed in with e-mail and password), without exposing
      the credential.
- [x] A test lists every private path the app uses and checks it against `tools/adguard-api/private-api-paths.txt`.
- [x] `icon_url` is in no DTO (AG-22). A DTO holding a client address hides it in `toString()`.
- [x] Fallback rule, pure and tested: 400, 404 or an unreadable answer → use the official call (for the rest of the session); 401, 403,
      429, 5xx and offline → an ordinary error, no second request.

## Task 2 — Rules: result, reason, folding (pure Kotlin)

**Files:** `domain/adguard/AdGuardLog.kt`, `AdGuardLogTest.kt`.

```kotlin
enum class AdGuardLogResult { Processed, Blocked, Unblocked, Modified }

enum class AdGuardLogSource {
    Blocklist, UserRule, Security, SafeSearch, YouTube, Adult, Service, Category, Schedule,
    NewDomain, Typosquatting, Homoglyph,
}

data class AdGuardLogEntry(          // one request; toString() without domain and client data
    val timeMillis: Long, val domain: String, val deviceId: String?, val result: AdGuardLogResult,
    val source: AdGuardLogSource?, val blocklistId: String?, val rule: String?, val serviceId: String?,
    val categoryId: String?, val type: String?, /* … response, protocol, company, contentType, dnssec, client */
)

data class AdGuardLogRow(val key: String, val entries: List<AdGuardLogEntry>)

fun List<AdGuardLogRow>.plusLogEntries(next: List<AdGuardLogEntry>): List<AdGuardLogRow>
```

- [x] **Result.** `REQUEST_BLOCKED`, `RESPONSE_BLOCKED` → Blocked; `*_ALLOWED` → Unblocked; `MODIFIED` → **Blocked** when the
      source is Adult, Security, NewDomain, Typosquatting or Homoglyph (P3), else Modified; anything else → Processed.
      A table test covers all 7 statuses × 12 sources, plus `null` and unknown values.
- [x] **Folding.** A request joins the row above when device, domain, result, source, blocklist, rule, service and category are
      all equal and it is at most **2 s** older than the row's newest request. Only neighbours fold; order never changes.
      Tests: A + HTTPS + AAAA → one row; 2,000 ms folds, 2,001 ms doesn't; blocked and processed don't; two devices don't; a
      visit split over two pages folds to the same rows as in one page; adding `n` requests looks only at the last row and
      the `n` new ones.
- [x] **Key.** The website's `unique_id` of the row's newest request when there is one; else `device|domain|newest time|result`,
      plus a counter when the same key exists already: the log has exact
      duplicates (187 of 16,100), and `LazyColumn` doesn't allow a repeated key. A `String`, so it can be saved. Test: two equal
      rows with another between them get different keys, and a row keeps its key when a page is added.
- [x] Mutations: 2 s → 0; drop "result" from the comparison; drop the counter; Adult → Modified. Each must fail a named test.

## Task 3 — Read one page

**Files:** `data/adguard/logs/AdGuardLogReads.kt`, `AdGuardLogReadsTest.kt` (MockWebServer),
`test/resources/adguard/official/query_log_reasons.json` (the 2026-12-23 probe rows, ids replaced).

```kotlin
data class AdGuardLogPage(val entries: List<AdGuardLogEntry>, val nextCursor: String?, val source: AdGuardLogOrigin)
enum class AdGuardLogOrigin { Website, Official }   // a cursor is only valid for the source that gave it
enum class AdGuardLogFilter(val statuses: List<String>?) { All(null), Blocked(listOf("REQUEST_BLOCKED", "RESPONSE_BLOCKED", "MODIFIED")) }

suspend fun AdGuardApi.logPage(serverId: String, filter: AdGuardLogFilter, cursor: String? = null): ApiResult<AdGuardLogPage>
suspend fun AdGuardWebApi.logPage(serverId: String, filter: AdGuardLogFilter, cursor: String? = null): ApiResult<AdGuardLogPage>
```

- [x] Website: `query_log/scrollable?limit=100&dns_servers=<id>[&statuses=…][&cursor=…]`; next = `older_data_cursor` while
      `has_older_data`. Fixture `test/resources/adguard/web/query_log_scrollable.json` (scrubbed).
- [x] A failure on a **later** page never changes the source: the cursors don't fit each other.
- [x] Both sources map to the same `AdGuardLogEntry`; the same requests give the same rows (test with one pair of fixtures).
- [x] Official: `timespan=LAST_DAYS_90&dns_servers=<id>&limit=100[&statuses=…][&cursor=…]`. `timespan` and the filters are
      sent **with** the cursor too: a cursor alone gets 400 [live].
- [x] Next page = the entry after `current: true`, never "the last of `pages`" or "page 11": the list is a sliding window. No
      `current`, or a blank cursor → no next page.
- [x] `Blocked` also asks for `MODIFIED` (P3) and then drops entries whose result isn't Blocked. A page can so become empty
      while `nextCursor` is set; that is not the end (Task 4).
- [x] Rows without a domain or time are skipped. Failures: 400 "Invalid cursor", 401 empty body, 403, 500, malformed JSON,
      empty body, network failure.
- [x] Mutations: take the last page entry; send the cursor without `timespan`.

## Task 4 — ViewModel

**Files:** `viewmodel/adguard/AdGuardLogsViewModel.kt`, `AdGuardLogsViewModelTest.kt`.

State: account, filter, rows, `loading`, `refreshing`, `loadingMore`, `moreFailed`, `endReached`, `error`, device names,
blocklist names, service names. Calls behind an `AdGuardLogCalls` interface, as `AdGuardDeviceCalls`.

- [x] Follows `accounts.active`: another account or server clears the rows and names, and answers for the old one are
      dropped (generation check). Every call names its account (CLAUDE.md §8).
- [x] `open()` loads the first page and `devicesOf(serverId)` at the same time, only if nothing is kept. Pull to refresh keeps
      the rows until the answer is there. A failed names read costs only the names.
- [x] The blocklist and service catalogs are read **once and only when a row needs them** (first Blocklist or Service source).
- [x] `loadMore()`: one at a time; ignored while the first page loads or after the end. If a page adds **no new row** (all
      folded or filtered out) it goes on by itself, at most 5 pages, then shows "Load more". A failure shows "Retry" at the end of
      the list and never repeats by itself.
- [x] Folding runs on an injected `Dispatchers.Default`.
- [x] Tests: switch of account mid-request, switch of filter mid-request, refresh during `loadMore`, failure on page 2 keeps
      page 1, a page that only folds, 5 empty pages, the last page, offline, 401, account removed. Mutation: drop the
      generation check.

## Task 5 — The tab

**Files:** `domain/AppCapabilities.kt`, `AppCapabilityRepository.kt`, `MainActivity.kt`, their tests.

- [x] New input `adGuardServerSelected`: the active account is AdGuard, **signed in**, with a server. `showLogs` =
      NextDNS as today **or** that. `showStats` stays NextDNS only until 9a.
- [x] `logsService: DnsService?` says which screen the tab shows, so `MainActivity` decides nothing itself.
- [x] The tab gate `requestFeatureAccess()` (`MainActivity.kt:386`) asks for a NextDNS session on **every** tap on Logs: it
      applies only when `logsService` is NextDNS. The rule is a tested function in `domain/`.
- [x] Tests: AdGuard account in both modes; signed out → no tab; switching to it while on Stats lands on an existing tab;
      every NextDNS case as before. Mutation: drop "signed in".

## Task 6 — Screen and details

**Files:** `ui/screens/adguard/AdGuardLogsScreen.kt`, `AdGuardLogDetailsSheet.kt`, `strings.xml`.

```text
[ All ] [ Blocked ]                               Server: Main

(a)  app-measurement.com              ▌red bar
     Blocked · AdGuard DNS filter
     Pixel 8 · 2 minutes ago · 3 requests
(g)  github.com
     Pixel 8 · 3 minutes ago
```

- [x] Rows: `ResourceSettingRow`, `LetterBadge`, `key = row.key` with a `contentType`. The result is always **written** too, not
      only coloured; "Processed" isn't written (97 % of rows). A device that is not in the list any more shows its id.
- [x] Loading more: triggered near the end, keyed on the **cursor**, not on the number of rows. ADNS's screen keys on the
      number; with folding a page may add no row, and the list would stop for good.
- [x] Sheet, in the website's order: result, date and time (exact), reason with blocklist / service / rule, device, DNS server,
      type(s), destination country, content type, company (name; AdGuard's id with an API key, the official API has no name), encryption, response
      code; for a non-ASCII name "Real name: xn--…"; **Show network details** → client IP address and city when logged, country, network, ASN. **Copy domain**
      copies the ASCII form. Scrolls at 200 % font.
- [x] States: first load (spinner), error card with Retry / Sign in (`adGuardLoadStateItems`), nothing logged yet ("No requests
      yet. They appear here a few seconds after a device uses this server. Logging can be turned off on the website."),
      nothing blocked, loading more, retry.
- [x] Previews light and dark: list, blocked only, empty, error, sheet, sheet with long names. TalkBack: a row reads as one
      sentence; chips are `selectable` with a `Role`.

## Task 7 — Close

- [x] Re-read the whole diff adversarially (CLAUDE.md §4.4), §11 point by point (client data, no logging).
- [x] The gate from a clean build; APK size; R8 `mapping.txt` still keeps the AdGuard DTOs.
- [x] Live: page through a throwaway account's log with the app's exact parameters; compare rows and reasons with the
      website; revoke the token.
- [x] `CHANGES.md`, `docs/phone-test.md` section P, `PROJECT.md` (files, tabs), handoff §1 and §3, this status.

**Order and commits:** 0, 1, 1b, 2 + 3, 4, 5 + 6 (the tab appears only with its screen), 7.

## Left out, and where it goes

Every filter of the website, auto refresh, new requests (`…/update`), the grouping switch → 10.2. Block / Unblock domain → 10.3. Clear log (deletes the **whole account's** log) →
C4 with the other destructive actions. Export → C6.
