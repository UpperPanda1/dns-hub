# AdGuard Slice 10.3: block or unblock a site from the log — implementation plan

> **For agentic workers:** superpowers:executing-plans (inline, no subagents: CLAUDE.md §3). Tests first per task; the
> gate once after the implementation (owner, 2026-12-23).
>
> **Status: written 2026-12-23 (AdGuard plan §0.17). R1 and R2: yes, build it (owner, 2026-12-23).**
>
> **Built 2026-12-23.** Found and changed while building:
> - A log row decided by an own rule that is gone turns round: "The rule that decided this request is no longer active", and the button is the opposite one.
> - While user rules are off, only **Enable** and **Create rule** are offered: no other button would do what it says. After Enable the right one appears.
> - An `…$important` block rule beats exceptions, so "Unblock domain" isn't offered under one.
> - The details are split: what happened, the buttons, then the rest, so the main button is in sight in the half-open sheet, always at the same place.
> - The message has its own place: the scaffold's is behind the tab bar on this tab. It waits while other details are open and survives a rotation.
> - "Create rule" asks about a dangerous site too (R2). Undo works from the difference the change made, so it keeps what was changed elsewhere meanwhile.
> - A second, independent review found seven more defects; all fixed, four of them with a test that failed first (CHANGES).
> - Categories: an unblocking rule beats them too (measured with and without the rule).

**Goal:** from a request's details, block or unblock the site with one tap, see which of your own rules decides about it, remove
that rule, or create a rule with another domain level; every change can be undone.

**Architecture:** what to offer and which list change to make are pure functions in `domain/adguard/AdGuardLogRules.kt`. A new small
`AdGuardLogRuleViewModel` reads the settings of the **row's** server when the details open and writes through `editServerList`. The
details sheet gets a card and the buttons; "Create rule" reuses the User rules dialog. `AdGuardLogsViewModel` (489 lines) stays as it is.

**Tech stack:** what is there. No new library, no new host, no new endpoint (official settings `GET` / `PUT` only, so it works with an API
key too).

**Facts:** `docs/API.md` §3.5 "Which rule wins" [live 2026-12-23]; website code read in build `959f1d2b…`.

## What the website does, and where copying it would be wrong

| Website [bundle + live 2026-12-23] | Problem | Here |
|---|---|---|
| Details and the row menu have **Block domain** or **Unblock domain**, the details also **Create rule** | — | the same buttons in the details (one tap on the row away) |
| Own rules that match the site win over the log's status; the button then **deletes the matching rule** | Unblock on `store.steampowered.com` deleted the user's `\|\|steampowered.com^`: the whole site family is open, and the button said something else | the rule is **shown**, "Remove rule" removes it; "Unblock domain" only touches this site (**R1**) |
| Without an own rule it adds `\|\|x^` or `@@\|\|x^`, at the end of the list it has in memory | after a change it re-reads before its own write is done: the row still says "Block domain", a second tap adds a duplicate, and the old list can undo another device's change | `editServerList`: fresh read, one change, re-read |
| "Unblock domain" also for sites AdGuard blocks as dangerous, for adult sites, services, categories | it works: an unblocking rule beat every protection tried (blocklist, adult sites, service, safe search, YouTube). Nothing says so | one line says what stops applying; dangerous sites ask first (**R2**) |
| The same button for a site that only got **safe search** or YouTube's restricted mode | that site isn't blocked; the rule switches safe search off for it | same button, the line says "Safe search will no longer apply to this site" |
| Rules switched off on the server: adds the rule, then "User rules are disabled on this server" | the rule does nothing | said **before**, with **Enable** |
| "Select domain level" offers every level but the last | for `www.bbc.co.uk` it offers `co.uk`: one tap blocks every British company site | public suffixes are left out (OkHttp's own list, already in the APK) |
| Never says when a rule works | measured: not yet after 3 s, always after 12 s; the phone also keeps old answers for a while | "Applies to new requests in a few seconds" |
| A dot on every row that matches an own rule | needs the rules on every opening of the tab | not in the list; the details show it. Looked at again in 12a |
| "Report blocking issue" (a link) | was in no plan | 8b.2 (needs the custom lists) |

## Decisions for the owner

| # | Question | Recommendation |
|---|---|---|
| **R1** | Your rule `\|\|steampowered.com^` blocks `store.steampowered.com` and you tap Unblock. The website deletes your rule for **all** of steampowered.com. Instead: "Unblock domain" adds an exception for this site only, and "Remove rule" beside it does what the website does? | **yes**: the button does what it says; both ways stay one tap |
| **R2** | Ask once before unblocking a site that AdGuard blocks as **dangerous** (Browsing Security, lookalike or misspelt names)? The website doesn't ask | **yes**, only for these |

## Session's choices (change any)

| # | Choice | Why |
|---|---|---|
| S1 | The rule goes to the server **in the row**, and its name is on screen | with "All servers" the row can belong to another server than the one being configured |
| S2 | The rules are read when the details open, not with the tab | no request before it is needed (D22) |
| S3 | On success the sheet closes and a message with **Undo** appears; on failure it stays open and says why | the website's order; nothing to look for after a mistake |
| S4 | A rule switched off (`!rule…`) that would do the job is switched on, not added a second time | I7; the limit is 100 rules for the whole account |
| S5 | **Every** copy of a rule is removed | the website itself makes duplicates; one left over would go on blocking |
| S7 | No button while user rules are off, only Enable and Create rule | any other would promise something that doesn't happen |
| S6 | A row's status isn't changed after a tap | it says what happened then |

## What is offered

"Own rule" = an active rule of the row's server that decides about this site **now**. The log can be days old, so its status only counts
when no own rule decides.

| Now | Card "Related rules" | Buttons |
|---|---|---|
| no own rule; Processed or Unblocked | — | **Block domain** → adds `\|\|x^` |
| no own rule; Blocked or Modified | — (the reason is in the details already) | **Unblock domain** → adds `@@\|\|x^` |
| own rule for exactly this site | "Blocked by: User rule" (or "Unblocked by") + the rule | **Remove rule** |
| own **blocking** rule for a parent domain | the same + "Also applies to all of steampowered.com" | **Unblock domain** (this site only) · **Remove rule** |
| own **unblocking** rule for a parent domain | the same; "It wins over any blocking rule" | **Remove rule** (a block rule would do nothing) |
| own custom rule the log names and that is still there (`…$important`, a pattern, a rule that hit the CNAME) | the same, the rule as text | **Remove rule**; for a CNAME hit also **Unblock domain** (works, live) |
| rules not read yet / read failed | spinner in the button / message with **Retry** | none |

**Create rule** is always there, unless the name can't be a rule (`ß`, joiners: `adGuardAsciiDomain` = `null`); then no button and a line says why.
Order when several own rules match: `$important` named by the log, then any unblocking rule, then the closest blocking rule.
**Known limit:** a custom rule (pattern, `$important`) that was added after the request is not recognised; the next request shows it.

## Screen

```text
 (g) store.steampowered.com
 ┌ Status: Blocked … (as today) ─────────────┐
 ┌ Related rules ────────────────────────────┐
 │ Blocked by: User rule                      │
 │ ||steampowered.com^                        │   monospace, selectable
 │ Also applies to all of steampowered.com    │
 │                             [Remove rule]  │
 └────────────────────────────────────────────┘
 (i) User rules are disabled on this server. [Enable]     only when off
 [ Unblock domain ]                                       filled; error colour for Block
   Adds @@||store.steampowered.com^ to Main. Applies to new requests in a few seconds.
 [ Create rule ]            [ Copy domain ]               outlined

 then, on the tab:  "Rule added to Main"      [Undo]
```

Create rule: `AdGuardUserRuleDialog` with a new optional start (type, domain, levels). Types: Block domain, Unblock domain, Add custom rule (no
comment here, as on the website); under the domain field "Select domain level" as `RadioSettingRow`s; the rule as it will be stored is shown.

## Tasks

### Task 1 — Rules (pure Kotlin)

**Files:** `domain/adguard/AdGuardLogRules.kt`, `AdGuardLogRulesTest.kt`; `AdGuardUserRules.kt` (`removeUserRuleCopies`).

```kotlin
/** An active rule of the server that decides about a site now. */
data class AdGuardOwnRule(val stored: String, val blocks: Boolean, val reach: Reach) { enum class Reach { Exact, Parent, Custom } }

/** What the details offer. toString() without rule and domain. */
data class AdGuardLogRuleOptions(val own: AdGuardOwnRule?, val action: Action?, val warning: Warning?)

fun adGuardLogRuleOptions(entry: AdGuardLogEntry, rules: List<String>): AdGuardLogRuleOptions
fun blockDomainEdit(domain: String): (List<String>) -> List<String>?     // for editServerList: decides on the FRESH list
fun unblockDomainEdit(domain: String): (List<String>) -> List<String>?
fun domainLevels(domain: String, isPublicSuffix: (String) -> Boolean): List<String>
```

- [x] A rule covers `x` and everything ending in `.x`, never `notx`; compared lower-case and in ASCII (`xn--`).
- [x] The table above, one test per line; plus: allow beats block (parent allow over exact block); an off rule and a comment never decide; the
      log's rule only while it is still stored; `RESPONSE_BLOCKED` by a rule for another name.
- [x] Edits: nothing to do → the same list (nothing is sent); an off twin is switched on; block under a parent unblocking rule → `null`
      (refused); a rule added elsewhere meanwhile survives.
- [x] `domainLevels`: `www.bbc.co.uk` → itself, `bbc.co.uk`; `a.b.example.com` → 3 levels; one label → itself; an unreadable suffix list → every level
      with a dot. An IP address has none.
- [x] Warnings: Security, Typosquatting, Homoglyph → dangerous (asks, R2); Adult, Service, Category, Schedule, NewDomain, SafeSearch, YouTube → a line.
- [x] Mutations: `endsWith(x)` without the dot; block before allow; off rule counts as active; remove one copy only.

### Task 2 — ViewModel

**Files:** `viewmodel/adguard/AdGuardLogRuleViewModel.kt`, test. Constructor: `accounts`, `AdGuardServerSettingsCalls`, the shared
`ApiClient.adGuardServerWrites`.

- [x] `open(entry)`: reads the settings of `entry.serverId` for the account in use (named once, CLAUDE.md §8); `close()` cancels the read, **never a
      write**. No server id → no buttons.
- [x] `act()`, `removeRule()`, `create(type, text)`, `enableRules()`, `undo()`; one at a time; a second tap while saving does nothing.
- [x] The answer is the re-read (`applied`), not the status. `Refused` → read again, "changed elsewhere". 100 rules reached →
      the existing "Rule limit reached" text. Expired sign-in → the existing "Sign in".
- [x] `undo()` is one more `editServerList` on the same account and server: an added rule is removed, a removed one comes back, a switched-on one goes off
      again. It is gone once another account is in use.
- [x] Tests: opening sends one GET and no write; account changed during the read and during the write; offline; 400 limit; 401; write 500 but
      applied; close during a write; two quick taps; undo after a change on the website. Mutation: use the configured server instead of the row's.

### Task 3 — Details: card, buttons, message

**Files:** `AdGuardLogRuleCard.kt` (new), `AdGuardLogDetailsSheet.kt`, `AdGuardLogsScreen.kt`, `strings.xml`.

- [x] First `ui-consistency:finding-patterns` / `adjusting` for the sheet; `ExpressiveCard`, `AdGuardNoticeCard`, `ConfirmationDialog` reused.
- [x] Website wording with its key: `related_rules`, `query_log_table_block_domain`, `query_log_table_unblock_domain`, `create_rule`,
      `query_log_rule_modal_title`, `query_log_rule_modal_checkbox_label`, `query_log_table_modal_filter_rule_blocked` / `_unblocked`, `user_rules_disabled`.
- [x] The message is on the tab, not in the sheet (a sheet covers it); it sits above the tab bar and stays long enough for TalkBack.
- [x] Buttons stay in reach on a small phone: they come right after the status card, before the folded requests and the network.
- [x] Previews light, dark, 200 % font: each line of the table, saving, failed, rules off.

### Task 4 — Create rule

**Files:** `AdGuardUserRuleDialog.kt` (optional start values and levels; the User rules page unchanged), the suffix check in `data/adguard/settings/`.

- [x] Suffix check: OkHttp's `HttpUrl.topPrivateDomain()` on the IO dispatcher (its list is 133 KB in the APK already, `assets/PublicSuffixDatabase.list` in
      OkHttp 5.4.0's AAR); any failure → levels without the check. Whether the list loads in the release build is checked in Task 5.
- [x] A duplicate, an empty field and an invalid name are refused by the existing check, against the row's server.

### Task 5 — Close

- [x] Render the sheet and the dialog on the JVM in a throwaway copy (CLAUDE.md §12) and look at them; drive block → message → undo.
- [x] Re-read the diff adversarially; CLAUDE.md §11 (no domain or rule in logs or `toString()`).
- [x] Live through the app's own code on a throwaway device: block, undo, unblock a blocklist hit, exception under a parent rule, CNAME hit, limit; a category with and without the rule; what
      the log's `filter_rule` looks like for an `xn--` rule. Settings compared before and after; token revoked.
- [x] The gate from a clean build; APK size; `CHANGES.md`, `docs/phone-test.md` section P3, handoff, this status.

**Commits:** 1 · 2 · 3 · 4 · 5 (docs). Each compiles and passes the unit tests; the buttons appear only with Task 3.

## Left out, and where it goes

"Report blocking issue" → 8b.2. The device name as a link to its page, "Do not block this category" → 12c (links between pages) and 8b.1. The dot on list rows →
12a. Clear log → C4.
