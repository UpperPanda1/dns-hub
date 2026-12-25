# AdGuard Slice 8.4: Access settings — implementation plan

> **For agentic workers:** superpowers:executing-plans (inline, no subagents: CLAUDE.md §3). Tests first per task; the gate once, after the implementation (owner). Before Task 4:
> `ui-consistency:finding-patterns` for User rules, Pause schedule and Security, then `ui-consistency:implementing` / `verifying`.
>
> **Status: written 2026-12-24, A1, A2 and A3: yes, build it (owner, 2026-12-24).**

> **Checked again before building, corrected (2026-12-24):**
> - **A risk is a change, not an entry.** Asking only when a risky entry is *added* missed: switching Access **on** with such an entry stored; deleting or editing an **allowed** client while everybody else is disallowed (AdGuard's own
>   documented set-up); and on User rules switching a rule or the page's switch on, or deleting the exception that kept the API reachable. So the pure function compares the state **before and after**. While Access is off nothing is asked, because
>   nothing applies; switching it on asks then.
> - A paste may contain entries that are stored already: they are skipped. `Duplicate` only when nothing new is left.
> - The counter's reading (`AdGuardUserRulesViewModel`) moves into a small class both pages use, with the rename of Task 2, as a refactor commit first.

> **Built 2026-12-25.** Found and changed while building:
> - **An AS number above 2147483647 freezes the whole server** (stored with a 200, then no change to it takes effect, user rules included). Found only because the live check asked DNS and not just the API. Refused now, and a stored one is named on top of the page
>   (`StopsServer`; facts in `docs/API.md` §3.5).
> - **A saved change could vanish from the page** once the phone was cut off (shared page: `pending` is a list now), and User rules never showed such a change at all. Review focus 5 had asked only about the first change.
> - A paste beyond the plan's limit is stopped in the dialog (`roomFor`), because AdGuard refuses the whole list and the text would be gone.
> - Dialogs that only show a text scroll now (`BaseDialog`): at 200 % font the question lost its way back.
> - An independent review (Sonnet, owner's request) found nothing critical; nine of its ten points are fixed. Left: "Undo" in Logs doesn't ask, it only goes back to a moment ago.
> - Not taken over from the website: the link to the article about filtering rules, "Upgrade".
> - **For 12c:** the floating "Add" buttons (User rules, Devices, ADNS's lists) have no name for TalkBack.
> - **Seeing it without a phone:** Compose's test rule never gets idle with a text field in a dialog. What works: `Robolectric.buildActivity`, every window through `WindowInspector.getGlobalWindowViews()`, and the semantics actions called directly
>   (`SetText`, `OnClick`), with `Snapshot.sendApplyNotifications()`, a layout and a draw after each.

**Goal:** an AdGuard user decides on the phone who may use a server and which domains it refuses, understands what each entry really does, and is asked before an entry that would cut this app off from undoing it.

**Architecture:** one more page on `AdGuardServerSettingsPage` (the logic Security, User rules, Blocklists and Parental share). Every list change is a pure edit through `editServerList`. What an entry means, whether it is valid and
whether it is risky are pure functions in `domain/adguard/`.

**Tech stack:** what is there. No new library, no new host, no new endpoint: official settings `GET`/`PUT` and `account/limits`, so everything works with an API key too. The DTO, the snapshot and the three list rows exist since 8.1b.

**Spec:** screens design §7.10; AdGuard plan §0.17 (row B1, Z1–Z8), §0.14 L7, L8; rules for every slice: its §0.15; facts: `docs/API.md` §3.5 "Access facts".

## What was checked, and what it changed

Throwaway account, a temporary device on `Default`, real DNS requests over DoH, the website's page signed in (writes aborted) and its code [live 2026-12-24]. Everything put back and compared equal.

| # | The plan said | Measured | So |
|---|---|---|---|
| F1 | Warn before `/0`: "this phone loses the server too" | More than that: **the phone can't undo it.** DNS Hub finds `api.adguard-dns.io` through the same server. AdGuard's own article says the network is gone and to "disconnect from the DNS server" first [docs]. Denied requests get HTTP 500 (DoH) after 4–13 s | The question says how to get back: Private DNS off, remove the entry, on again. A1 |
| F2 | — | **A disallowed domain can do the same to the app alone:** with `\|\|adguard-dns.io^` the API host is refused, for allowed clients too | The same question for an entry that covers the API host. A1 |
| F3 | — | **The pages already built have this trap:** the user rule `\|\|adguard-dns.io^` answers the API host with `0.0.0.0`. The app's own requests stand in the log, one tap from "Block domain" | Task 5, a fix of its own. A2 |
| F4 | "Disallowed domains (domains, wildcards, rules)" | **The three forms differ, and the website doesn't say so:** `example.com` refuses only that name (not `www.`), `*.example.com` only the names below it (not itself), `\|\|example.com^` both. `@@\|\|…^`, `/regex/` and `$dnstype=AAAA` work | Every row and the dialog say in words what an entry covers |
| F5 | "stored unchecked" | These are stored, count towards the limit and **do nothing**: `*`, `münchen.de` (only `xn--…` works), `example.com.`, `https://…/`, `! …`, `!rule…`. The website accepts the first, second, third and fourth without a word | Unicode is written as `xn--…`; a final dot is dropped; the others are refused with the reason. Entries already stored are shown as they are |
| F6 | "Allowed clients can always use the server" | Yes for clients. **Not for domains:** a disallowed domain is refused for allowed clients too | The text under Allowed clients speaks of clients only |
| F7 | Design: switch "Block known scanners" and three lists | The page has a **master switch** in its title (`access_settings.enabled`); off, nothing applies, and the lists stay stored | Master switch on top, "off" hint as on User rules |
| F8 | "Access rules added: 0 of 100" | The limit is for **all servers together** (an entry on another server: 4 → 5). Disallowed clients and domains count, allowed ones don't | Same note as on User rules |
| F9 | AG-24, D23 | **The website's Save sends all three lists from the browser's memory**, so it overwrites what was changed elsewhere meanwhile | `editServerList` per list: better than the website, nothing to do |
| F10 | "`AS1234` is the form to write" | `AS01234` and `10.0.0.0/08` are stored as typed; `01.2.3.4`, `1.2.3` and `AS4294967295` → 400; `::ffff:1.2.3.4` is accepted | The app writes one spelling: `AS` + number, prefix without zeros. The IPv4 check here is stricter than `isIpv4` |
| F11 | — | The log names the phone's network (`asn`, a name), never its address. So the app can't know whether an IP or a range is this phone's | The dialog for disallowed clients always carries AdGuard's warning (S2) |

**Denied isn't blocked:** the request gets an error instead of an answer, is in no log and no statistics. What Android shows then is **not measured**: Private DNS uses DNS-over-TLS on port 853, which this sandbox can't use.

## Approaches

| | Page | Trade-off |
|---|---|---|
| **1 (chosen)** | One page: two switches, three lists, each with "+" in its title row, as on Pause schedule | Everything on one screen like the website; most people have none or a few entries. A long list pushes the next one down |
| 2 | Three sub-pages behind rows with a count, as Parental → Services | Better for a hundred entries; two taps more for everybody |
| 3 | Three text fields and Save, as the website | Closest to 1:1, but brings back F9, and one typing mistake holds up everything |

## Decisions for the owner

| # | Question | Recommendation |
|---|---|---|
| **A1** | Ask before an entry that cuts this phone or the app off (F1, F2)? The website never does | **yes.** One question, only for a range wider than any single network (`/0` to `/7`, IPv6 `/0` to `/15`) and for a domain entry that covers AdGuard's API |
| **A2** | Ask the same on User rules and in Logs, where it can already happen (F3)? | **yes**, as a fix of its own (Task 5) |
| **A3** | Several entries at once (one per line), as the website's text fields allow? | **yes**: pasting a list is what this page is for. All or nothing: a wrong line is named and nothing is sent |

## Session's choices (change any)

| # | Choice | Why |
|---|---|---|
| S1 | `example.com` is stored as typed, not turned into `\|\|example.com^`; the dialog says what it covers and offers the wider form | parity, and both are legitimate |
| S2 | For an ordinary IP, range or AS number: a line in the dialog, no question | the app can't know the phone's address (F11). Comparing the AS number with the log needs two more requests and knows only the last network; a third-party "what is my IP" service would be a new host |
| S3 | Tap = edit, bin = delete with a confirmation, new entries on top | as on User rules |
| S4 | One change at a time | shared page logic |
| S5 | A risky entry already stored isn't marked | the page is read through the server in question, so whoever sees it isn't cut off |

## Screen

```text
 ← Access settings
   Server: Main
 ┌ Access settings                        [ ●] ┐   access_settings, access_settings_desc
 │ Your DNS server will only accept a request  │
 │ if it is allowed by the rules below. …      │
 ├ Block known scanners                   [ ●] ┤   block_scanners, block_scanners_desc
 └ There are many automated DNS scanners …     ┘
 ⓘ Access settings are off. Turn them on to apply the entries below.        ← only while off
 ⓘ Access rules added: 3 of 100 · Counts the entries of all your servers.
 ┌ Allowed clients                          +  ┐
 │ Can use the server even if a rule below     │
 │ disallows them. Not needed otherwise.       │
 ├ 203.0.113.7                              🗑 ┤
 └ IP address                                  ┘
 ┌ Disallowed clients                       +  ┐
 ├ AS1234                                   🗑 ┤
 └ Provider or company network                 ┘
 ┌ Disallowed domains                       +  ┐
 ├ ||example.com^                           🗑 ┤
 │ This domain and everything below it         │
 ├ example.org                              🗑 ┤
 └ Only this name, not www.example.org         ┘
```

**What a row says** (ours)

| Kind | Example | Text |
|---|---|---|
| `Address` | `203.0.113.7` | IP address |
| `Range` | `192.168.0.0/24` | Range of addresses |
| `Network` | `AS1234` | Provider or company network |
| `NameOnly` | `example.org` | Only this name, not names below it |
| `BelowOnly` | `*.example.org` | Only names below it, not the domain itself |
| `NameAndBelow` | `\|\|example.org^` | This domain and everything below it |
| `NoEffect` | `*`, `! note`, `münchen.de` | Has no effect |
| `Custom` | `/regex/`, `@@…`, `…$…` | Custom rule |

**Dialog** (`FormDialog`, a field with several lines): the website's hint and examples (`access_settings_clients_desc`, `access_settings_domains_desc`, `access_settings_form_example`). Below the field, for a single domain entry,
its row text; for `NameOnly` and `BelowOnly` a button "Use ||example.com^ instead". For Disallowed clients always: "Make sure this isn't your own address." Errors: "Invalid rule: <value>" (`access_settings_invalid_rule`) plus the reason.

**The question** (A1; ours)

| Risk | Title | Text |
|---|---|---|
| `Everybody` | "Disallow all clients?" / "Disallow this many clients?" | "If this phone uses this server, it loses the internet, and DNS Hub can't undo it from here. To get back: switch Private DNS off, remove the entry, switch it on again. Clients under Allowed clients can still use the server." |
| `AllowedRemoved` | "Remove this allowed client?" | "All other clients are disallowed. If this phone uses this server through this entry, it loses the internet, and DNS Hub can't undo it from here. To get back: …" (as above) |
| `AdGuardItself` | "Cut DNS Hub off from AdGuard?" | "This covers api.adguard-dns.io. While this phone uses this server, DNS Hub can't reach your AdGuard account. To get back: switch Private DNS off, remove the entry, switch it on again." |

## Global constraints

- Lists change only through `page.editList` → `editServerList`; switches through registry rows. A page never builds a body.
- An unknown list is unknown, never "empty": no "+", no rows, the notice of User rules.
- Pure functions in `domain/adguard/` don't import `data`: the API host is a parameter (`ADGUARD_API_HOST` is passed in).
- Clients and domains are personal: `toString()` of every new type hides them; nothing is logged or kept in saved state.
- AdGuard's wording from `window.LOCALES.en`, key in a comment (D15); everything else marked "ours".

## Review focus

1. A paste with 60 lines, blank ones, duplicates, one wrong: named, nothing sent. (Tasks 1, 3)
2. The website adds an entry while the dialog is open: it survives; a duplicate made that way refuses with "changed elsewhere". (Tasks 1, 3)
3. The limit is reached in the middle of a paste: AdGuard refuses the whole list, the page goes back to what is stored. (Task 3)
4. Account or server switched while a change or the question is open: nothing is written elsewhere. (Task 3)
5. The entry cut the phone off: the write worked, the **re-read** may fail. The change stays on screen (`pending`), no "failed". (Task 3)

## Tasks

One commit each with its CHANGES entry, checked with the tests of its classes; the gate runs before the last commit.

### Task 1 — What an entry means (domain, no UI)
**Files:** create `domain/adguard/AdGuardAccess.kt`, `domain/adguard/AdGuardAccessTest.kt`; `AdGuardUserRules.kt`: `isIpv6`, `isDomain` become `internal`.
**Produces:**
```kotlin
enum class AdGuardAccessList { AllowedClients, DisallowedClients, DisallowedDomains }
enum class AdGuardAccessKind { Address, Range, Network, NameOnly, BelowOnly, NameAndBelow, NoEffect, Custom }
data class AdGuardAccessRow(val stored: String, val kind: AdGuardAccessKind)
fun adGuardAccessRow(list: AdGuardAccessList, stored: String): AdGuardAccessRow

enum class AdGuardAccessError { NotClient, WebAddress, NoEffect, TooLong, Duplicate }
sealed interface AdGuardAccessInput {
    data object Empty : AdGuardAccessInput
    data class Valid(val entries: List<String>) : AdGuardAccessInput
    data class Invalid(val value: String, val error: AdGuardAccessError) : AdGuardAccessInput
}
fun buildAccessEntries(list: AdGuardAccessList, typed: String, existing: List<String>, replacing: String? = null): AdGuardAccessInput

data class AdGuardAccessState(val enabled: Boolean, val allowed: List<String>, val disallowed: List<String>, val domains: List<String>)
sealed interface AdGuardAccessChange { Enable(on); Save(list, entries, replacing); Remove(list, stored) }
enum class AdGuardAccessRisk { Everybody, AllowedRemoved, AdGuardItself }
fun AdGuardAccessState.after(change: AdGuardAccessChange): AdGuardAccessState
fun accessRisk(before: AdGuardAccessState, after: AdGuardAccessState, apiHost: String): AdGuardAccessRisk?
/** Task 5: whether a change of the user rules newly blocks [host]. */
fun userRulesCutOff(beforeOn: Boolean, before: List<String>, afterOn: Boolean, after: List<String>, host: String): Boolean
/** Whether a domain entry or blocking rule covers [host]: the name itself, `*.` above it, or `||…^`. A regex: unknown, so `false`. */
fun ruleCoversHost(rule: String, host: String): Boolean

fun saveAccessEntries(new: List<String>, replacing: String?): (List<String>) -> List<String>?
fun removeAccessEntry(old: String): (List<String>) -> List<String>?
```
- [ ] Failing tests, clients: `1234`, `as1234`, `AS 1234`, `AS01234` → `AS1234`; `AS0`, `AS4294967295` → `NotClient`; `10.0.0.0/08` → `10.0.0.0/8`; `/33`, `/129`, `01.2.3.4`, `1.2.3`, `fe80::1%eth0`, `example.com` → `NotClient`;
  `192.168.1.5/24` and `2001:DB8::/32` kept as typed; `::ffff:1.2.3.4` accepted.
- [ ] Failing tests, domains: `münchen.de`, `*.münchen.de`, `||münchen.de^` → `xn--mnchen-3ya.de` in each form; `straße.de` → `NoEffect`; `example.com.` → `example.com`; `https://a.example/` → `WebAddress`; `*`, `! note`, `# note`, `!rule||x^` → `NoEffect`;
  `/regex/`, `@@||x^`, `||x^$dnstype=AAAA` verbatim; 1024 characters accepted, 1025 → `TooLong`.
- [ ] Failing tests, several lines: `\r\n`, blank lines and spaces ignored; the same entry twice in one paste kept once; those already stored are skipped, only stored ones → `Duplicate`; the first wrong line is named; only blanks → `Empty`; editing an entry to itself is valid.
- [ ] Failing tests, kinds: each row of the table; `münchen.de` and `*` already stored → `NoEffect`; for a client list an unreadable entry → `Custom`.
- [ ] Failing tests, risk: `0.0.0.0/0`, `::/0`, `10.0.0.0/7`, `::/15` → `Everybody`; `/8`, `/16`, an address, an AS number → none; the same range in **Allowed** → none. `api.adguard-dns.io`, `*.adguard-dns.io`, `||adguard-dns.io^`, `||io^` (any case) → `AdGuardItself`;
  `adguard-dns.io`, `||my-adguard-dns.io^`, `@@||adguard-dns.io^`, `*.api.adguard-dns.io` → none. Both at once can't happen: one dialog, one list.
- [ ] Failing tests, edits: add puts the new ones on top, keeps the rest and refuses when all are there already; replace keeps the place, refuses when the old is gone or the new is there; remove takes one copy, refuses when gone.
- [ ] Mutations: `NameOnly` ↔ `NameAndBelow`; the AS form; the `/8` border; `ruleCoversHost` without the dot (`my-adguard-dns.io`); risk for Allowed.

### Task 2 — Registry and counter
**Files:** `data/adguard/settings/AdGuardServerSettings.kt`, `data/adguard/account/AdGuardAccountReads.kt`, `AdGuardAccountModels.kt` and their tests.
- [ ] Rename `AdGuardUserRulesUsage` → `AdGuardRulesUsage` (**own commit**, no change in behaviour).
- [ ] Failing tests: rows `accessEnabled` (`access_settings.enabled`) and `blockKnownScanners`, list `access`, both in `all`; body exactly `{"access_settings":{"enabled":false}}`; `accessRulesUsage()` from `account/limits`: value, missing `access_rules` → `SerializationFailure`, 403, offline.
- [ ] MockWebServer, `editServerList` with the three access rows: the body holds only its own list; 400 `FIELD_REACHED_LIMIT` → `LimitReached`; 400 `FIELD_WRONG_VALUE` → `Invalid`; a read without the list sends nothing.

### Task 3 — ViewModel
**Files:** create `viewmodel/adguard/AdGuardAccessViewModel.kt` and its test; the page's shape is `AdGuardUserRulesViewModel`.
**Produces:** `AdGuardAccessUiState(page, allowed, disallowed, domains, usage)` with lists as `List<AdGuardAccessRow>?` (`null` = unknown, from `page.shownList`), and
```kotlin
fun open(); fun refresh(); fun setBlockScanners(on: Boolean)
fun check(list: AdGuardAccessList, typed: String, replacing: String? = null): AdGuardAccessInput
fun risk(change: AdGuardAccessChange): AdGuardAccessRisk?
/** `false`: another change runs or the list is unknown; the dialog stays open. */
fun apply(change: AdGuardAccessChange): Boolean
```
- [ ] Failing tests: the five points of "Review focus"; each list edits only its own setting; the counter is read again after a change to Disallowed, and never shown for another account; both switches; signed out → "Sign in".
- [ ] Mutations: the counter's account check; `pending` kept when the re-read fails.

### Task 4 — Page and navigation
**Files:** create `ui/screens/adguard/AdGuardAccessScreen.kt`, `AdGuardAccessDialog.kt`; modify `SettingsViewModel.kt` (`Page.ADGUARD_ACCESS`, both lists), `SettingsTabRouter.kt` (`onAdGuardPage`, the page), `MainSettingsScreen.kt` (row "Access settings",
"Configure clients and domains", after User rules), `strings.xml`.
- [ ] Patterns first (`ui-consistency:finding-patterns`), then the page, the dialog and the question; the question is the log's (`AdGuardLogRuleHost`: dialog stays open under it).
- [ ] "+" ≥ 48 dp, named "Add to Allowed clients"; the bin names its entry; list titles are headings; the row text is a word, never colour alone.
- [ ] Previews, light and dark: filled, empty, off, unknown list, offline, saving, 200 % font; dialog with hint, error, warning; both questions.
- [ ] Rendered in a throwaway copy (CLAUDE.md §12), with taps: add three lines, wrong line, edit, delete, question → Cancel keeps the text, rotation.

### Task 5 — Fix: User rules and Logs could cut the app off (A2)
**Files:** `AdGuardUserRulesViewModel.kt`, `AdGuardUserRulesScreen.kt`, `AdGuardLogRuleViewModel.kt`, `AdGuardLogRuleHost.kt`, tests. Own commit with its own CHANGES entry.
- [ ] Failing tests: "Block domain" on `api.adguard-dns.io` in Logs, and `adguard-dns.io` blocked or the custom rule `||adguard-dns.io^` typed on User rules or in "Create rule", are asked about first; switching such a stored rule **on** too; unblocking, other sites, `my-adguard-dns.io` aren't.
- [ ] The question is Task 4's `AdGuardItself`, with "rule" for "entry".

### Task 6 — Check and documents
- [ ] Live through the app's own code, password and API key: add, edit and delete in each list, several at once, a parallel change from outside, both switches, the limit; what each kind covers, asked over DoH. Put back in a `finally`; key deleted, token revoked and checked (401).
- [ ] Own review of the diff (CLAUDE.md §4 step 4, §11), then the **gate** from a clean build; release APK size.
- [ ] `docs/phone-test.md`: section S (Access), with the one thing only a phone can show: what Android does when this phone is denied, and that Private DNS off → remove → on brings it back. CHANGES, PROJECT.md, inventory §3.12, design §7.10, plan §0.17, handoff.

## Not in this slice

Dedicated IPv4 (8.9), "Log IP addresses" (8.2), the switch on the server group's row (8.3), and telling why a site fails when Access refuses it: "Check a domain" (8b.3) should look at these lists too, because the log can't show it.
