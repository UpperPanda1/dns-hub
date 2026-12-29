# AdGuard Slice 8b.4a: export, import and reset a server's settings — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans (CLAUDE.md §3: no subagents unless the owner asks). Steps use checkbox (`- [ ]`) syntax.
>
> **Status: built 2026-12-29** (SA1–SA4: yes to all four; see "Built: what came out differently"). Each task: tests first, single test classes while working, one commit with its CHANGES entry. The gate (CLAUDE.md §6) runs once, after the last task. No emulator run unless the owner asks (2026-12-29).

**Goal:** Settings → Server actions saves a server's settings as a file, puts such a file back, and resets the server, as the website does; but nothing goes off by accident, nothing locks the app out unasked, and import and reset can be undone.

**Architecture:** Three private calls, plus the download the export leads to. The file is handled as a `JsonObject`, so a field AdGuard adds later survives. Everything that decides (is this a settings file, what changes, what is dangerous) is a pure function in `domain/adguard/`; what can cut the app off is asked with the rules that exist (`AdGuardServerGate`, `AdGuardAccessKind.StopsServer`).

**Tech Stack:** unchanged. No new library, no new host.

**Spec:** AdGuard plan §0.17 row C4a and the twenty-first review; screens design §7.5; inventory §3.7; facts `docs/API.md` §3.5 "Server actions, measured".

**Not in this slice:** clear logs, clear statistics, remove all devices (C4b); linked IP and DDNS (C6c).

## Built: what came out differently (2026-12-29)

- **A row *Undo import* / *Undo reset*** besides the message: ten seconds are too short to notice that a server was reset by mistake. It stays until something else changes the server, or the app or the server is left.
- **"User rules: 3 instead of 12"**, not "12 → 3": an arrow is read out badly and hard to translate. What goes off stands first.
- **A file is judged by its fields, not by its version**; one with nothing but rules in it is fine.
- **The independent review** found two real faults in *Undo*: the exception that was ticked got lost, and with the last read missing it would have replaced later changes. Both had tests for every part and none for their meeting, as in 8b.2.
- **Left as it is:** an import that takes `@@||adguard-dns.io^` away asks only while an own blocklist or the category "Software" is on. Whatever switches one of those on later asks by itself.

## What the check against the code changed (2026-12-29, before Task 2)

| # | The plan said | Now |
|---|---|---|
| R1 | A small class of its own for the file's fields, in `domain/` | The file is read into the `AdGuardServerSettingsSnapshot` every page uses: `gate()`, the registry's switches and `filtersNothing` work on it as they are. Everything about the file is in `data/adguard/settings/AdGuardSettingsFiles.kt`; `domain/` gets only `importRisk` |
| R2 | The lockout warning stands in the import question | As on User rules: the question first, then, only when it is needed, the lockout dialog over it. Same words, same button everywhere |
| R3 | Nothing about how the exception for an own blocklist gets in | The app writes it into the file before it is sent: one request, and never the list without its exception |
| R4 | *Undo* asks nothing | It asks like every change: before the import a rule may have slept |
| R5 | A `null` stays as it is | A `null` address beside an answer for blocked domains goes [live]; `null` switches go off. Both handled in `completeSettingsFile` |
| R6 | Compare what was sent with what is there | AdGuard drops an empty last line and what is off, so the outcome is judged by "did it change", not by "is it the same text" |

## What was measured [live 2026-12-29: a server and two devices made for it, DoH answers beside the API's; website read signed in, every write aborted; bundle `959f1d2b…`]

| # | Fact | Consequence |
|---|---|---|
| F1 | `POST dns_servers/{id}/settings/export` → `{"export_link": "/public_api/v1/settings/export/<36 characters>"}`; `GET` of it → the file (1.4 KB, `version: "v1.1"`, `time_created`, 40 flat fields) | Two requests |
| F2 | **The link needs no sign-in, and it is live:** it showed the settings as they were when it was opened, not when it was made, and it still worked after 26 minutes (404 once the server was deleted). Every export makes another one | Whoever has the link can read rules, Access lists and schedule. Opened at once, never shown, kept or logged |
| F3 | **A missing on/off field means "off".** Importing `{}` answers 200 and switches off protection, Blocklists, Security, Parental control, User rules, Access, IP logging and automatic connection; a blocked site opened after 9 s. A missing list, TTL or blocking answer stays as it was | The app never sends an incomplete file (Task 2) |
| F4 | A list in the file **replaces** the server's | Said with numbers |
| F5 | Refused **as a whole**, nothing applied: a field AdGuard doesn't know, no JSON, an array, cut off, a wrong type (400 without a reason); 101 rules, 200 notes, an unknown built-in list, a custom list of **another account**, an unknown service, a bad client, TTL over 3600 (400 with the field). Over about 1 MB: 413, HTML | One unusable entry would refuse the whole file: the app leaves such entries out and says so |
| F6 | **An unknown category id: 200, and every category is off** (as with the official write) | Left out before sending |
| F7 | **An AS number above 2147483647 is taken over (200) and freezes the server**, the trap the Access page refuses since 8.4 | The same rule, `StopsServer` |
| F8 | **An import can cut the app off:** `\|\|adguard-dns.io^` in the file blocked `api.adguard-dns.io` after 5 s | Asked, in the same question |
| F9 | `version` isn't looked at (none, `v1.0`, `v9.9`: 200); a byte order mark and any file type are fine | The app looks at the fields, not at the number |
| F10 | `PUT …/settings/reset` → 200 without a body: exactly the settings of a new server (protection and AdGuard DNS filter on, all else empty). Name, devices and their addresses stay. In force after 10–14 s | Nothing left that could cut the app off. **Automatic connection goes off:** a link not used yet answers unfiltered from then on |
| F11 | **Export → reset → import gives the same settings back**, field by field: rules, notes, switched-off rules, Access, categories, services, custom lists, protection off, a schedule with three pauses | *Undo* is possible, for both |
| F12 | A custom list deleted since the export: 200, the rest is applied | An old backup of the own account goes on working |
| F13 | A server that doesn't exist: 404 for all three | "Gone", as everywhere |
| F14 | Website: *Import* writes as soon as a file is chosen, without a question, and says "Failed to import server settings. Check settings file" for everything. *Reset* asks | Where the app is better |

## Decisions (owner)

| # | Question | Recommended |
|---|---|---|
| **SA1** | Where? Six actions would stand at the end of the Settings tab, four of them destructive, once C4b is built | **One row "Server actions" that leads to a page.** As many taps as on the website, and nothing red on the tab everybody uses. Changes design §7.5, which had the group on the tab |
| **SA2** | A file that lacks something? | **What it doesn't say stays as it is** (F3), for switches as AdGuard does for lists. A file with none of AdGuard's fields is refused |
| **SA3** | *Undo* after import and reset? | **Yes** (F11), as long as nobody changed the server since. The website has none |
| **SA4** | With an API key? | The row says that this needs e-mail and password, and opens the website, as *Check a domain* does. The official API has none of the three |

My own calls, said here so they can be corrected: the file is saved with Android's "Save as", like the export of the rules, not with the share sheet (design §7.5): sharing means a `FileProvider`, one more declared component, and "Save as" reaches Drive and others too. The file is AdGuard's own, so it also works on the website.

## Global Constraints

- CLAUDE.md §8–§11. Private calls only when `Account.hasAdGuardWebApi`, declared in `AdGuardWebApi` only.
- The link: its answer class hides it in `toString()`; only its last part is used, and only when the rest is exactly `/public_api/v1/settings/export/` and the part is letters, digits and hyphens. So an answer can't send the app to another address. The interceptor adds no credential to `/public_api/`; none is needed (F1).
- Export, compare, write and the re-read run under `AdGuardServerWrites.run(account, server)`. The question is judged by a fresh read at the moment of *Import*, not by what the dialog was drawn from.
- The re-read decides, never the 200.
- The backup for *Undo* stays in memory: no file, no saved state, no log.
- Wording: AdGuard's `server_settings_export`, `server_settings_import`, `server_settings_danger_zone_reset_settings_btn`, `modal_reset_server_settings_title`, `failed_to_load_settings`, with the key in a comment (D15).

## How the siblings do it (UI)

Before Task 4: `ui-consistency:finding-patterns` once for this page.

| Position | Taken from |
|---|---|
| Row on the tab, with the arrow | the *Advanced* row of `AdGuardServerGroup` |
| Page, spinner, error, "Server: …" | `AdGuardAdvancedScreen`, `adGuardLoadStateItems` |
| Rows | `ActionSettingRow`, as "As text" on User rules |
| File picker, "Save as" | `AdGuardRulesFileParts` (its launchers get the file types as a parameter) |
| Question before an import | `FormDialog`, as `AdGuardRulesImportDialog` |
| Question before a reset | `DestructiveConfirmationDialog` |
| Message with *Undo* | `AdGuardRulesMessages` |

```text
←  Server actions                      Import settings?
   Server: Default                     From 29 December 2026, for “Default”.
                                       What changes:
 ┌───────────────────────────────┐      User rules: 12 → 3
 │ Export settings               │      Parental control: on → off
 │ Save them as a file           │      Blocklists: 2 → 1
 ├───────────────────────────────┤     Left out: 1 blocklist of another account
 │ Import settings               │     ⚠ A rule in this file blocks AdGuard’s own
 │ Replace them with a file      │       address. DNS Hub couldn’t undo this …
 ├───────────────────────────────┤
 │ Reset settings                │                       Cancel   Import
 └───────────────────────────────┘
```

## Review Focus

1. **Someone changes the server between the question and *Import*, or before *Undo*** → nothing is written; the question comes again with the new numbers, or *Undo* says that something changed. Task 3.
2. **No answer to the import or reset** (offline, timeout) → it may have happened: read again; if that fails too, say "couldn't be checked", keep the backup. Task 3.
3. **Account or server switched while the file picker is open** → the file is for the server the page shows when it comes back, and the question names it; an open question closes. Task 3.
4. **The file is an export of the rules, a picture, a 5 MB file, `{}`** → a sentence, no request. Task 2.
5. **Protection off now, on in the file, with sleeping rules** → counts as new, asked. Task 2.

---

### Task 1: The calls

**Files:** `data/adguard/web/AdGuardWebApi.kt`, new `AdGuardWebSettingsDtos.kt`; new `data/adguard/settings/AdGuardSettingsFileCalls.kt`; `AdGuardWebApiPathsTest`; new `AdGuardSettingsFileCallsTest`; fixture `app/src/test/resources/adguard/web/settings-export.json` (the export of 2026-12-29, nothing personal in it)

**Interfaces (produces):**
- `suspend fun AdGuardWebApi.exportSettings(serverId: String): ApiResult<JsonObject>` (both requests)
- `suspend fun AdGuardWebApi.importSettings(serverId: String, file: JsonObject): ApiResult<Unit>` (multipart, part `settings_file`, file name `settings.json`)
- `suspend fun AdGuardWebApi.resetSettings(serverId: String): ApiResult<Unit>`

- [x] **Step 1: Failing tests** with `MockWebServer`, built by the app's client factory: the exact three requests and the multipart body; the download without `Authorization`; a link to another host, with `..`, with a query, empty or missing → `SerializationFailure` and **no second request**; 400 with and without fields, 404, 413 with HTML, 500, an empty body, network failure; `toString()` of the answer without the link.
- [x] **Step 2: Implement.** `AdGuardWebApiPathsTest`: the download isn't among the 128 (the website builds its address from the answer), so it is the one named exception.
- [x] **Step 3: Mutation:** the check of the link removed. **Commit** "Add AdGuard settings export, import and reset (calls)".

### Task 2: What a file is, what it changes, what is dangerous

**Files:** new `domain/adguard/AdGuardSettingsFile.kt`, `data/adguard/settings/AdGuardSettingsFiles.kt`, a test for each; `AdGuardAccess.kt` only if a rule has to become `internal`

`domain/` has no Gson: the rules work on `AdGuardSettingsFile`, a small class with the fields the app understands, read from the `JsonObject` in `data/`. What the app doesn't understand is carried along there.

**Interfaces (produces):**
- `enum class AdGuardSettingsFileProblem { NotJson, NotSettings, TooBig, Unreadable }`; the limit is 900,000 bytes: that much went through, 1.2 MB didn't (F5), and the form around the file counts too
- `fun completeFile(current: JsonObject, file: JsonObject, known: AdGuardKnownIds): AdGuardCompleteFile` (in `data/adguard/settings/AdGuardSettingsFiles.kt`, with its test): the file laid over the current export; a missing or `null` switch keeps the current value (SA2); fields AdGuard's export doesn't have, unknown lists, custom lists of another account, services and categories are left out and **counted by kind**
- `AdGuardKnownIds`: lists from `blocklistCatalog()`, services from the server's official settings (they hold the whole catalog), categories from the private Parental read. Asked only when the file has an id the server's own export hasn't; if that read fails, there is no question and no import, but "try again"
- `fun settingsChanges(before, after): List<AdGuardSettingsChange>`: protection, the five pages, numbers of rules, lists, Access entries, services, categories, pauses, answer, TTL, the Advanced switches; empty = "already has these settings", nothing is sent
- `fun importRisk(before, after, apiHost): AdGuardImportRisk?`, from `accessRisk`, `userRulesRisk`, `AdGuardServerGate.filtersOut`, `exceptionOffer`; what sleeps before because protection is off counts as new when it goes on
- an entry of kind `StopsServer` → the import isn't possible, with the sentence the Access page has

- [x] **Step 1: Failing tests**, one per row of F3–F9 and each point of the review focus 4 and 5: `{}` refused; only `user_rules` in the file → only rules change and **protection stays on**; the untouched export → no change; `AS4200000000` stops it; `||adguard-dns.io^` → risk, with `@@||adguard-dns.io^` beside it → none; category "Software" in the file → risk; a custom list on → "nobody can see what is in it"; a field added by AdGuard later survives in both.
- [x] **Step 2: Implement.** **Mutations:** the laying-over (send the file as it is) and the category check must each fail a test. **Commit** "Add checking an AdGuard settings file (logic)".

### Task 3: The page's logic

**Files:** new `viewmodel/adguard/AdGuardServerActionsViewModel.kt` with its calls interface; `AdGuardServerActionsViewModelTest`

- State: account and server, `busy: AdGuardServerAction?`, `question` (import, or reset with what is lost), `message` (exported, imported, reset, undone, each with whether *Undo* is possible; failed with `AdGuardSettingWriteError`).
- **Export:** the place first (as the rules do), then the two requests, then write; if one fails, the empty file is discarded.
- **Import:** file → current export → question. *Import*: under the lock export again; not what the question was about → ask again; else send, export again, compare with what was sent; that is the outcome.
- **Reset:** the question says what goes, with numbers from a fresh export, and, when it is on, that unused links for automatic connection will go unfiltered (F10). Then the same steps.
- **Undo:** import of the backup, only while the server's export is what it was after the change. `time_created` never counts in a comparison.

- [x] **Step 1: Failing tests** for each sentence above and review focus 1–3, with fakes that change the server between the steps; account switched during each of the steps → nothing is shown on the other account; a 200 whose re-read shows nothing changed → "not applied"; two taps → one action.
- [x] **Step 2: Implement.** **Mutations:** the second export before writing left out; *Undo* without its comparison. **Commit** "Add AdGuard server actions (logic of the page)".

### Task 4: The page

**Files:** new `ui/screens/adguard/AdGuardServerActionsScreen.kt`; `AdGuardServerGroup.kt` (row), `SettingsViewModel.Page`, `SettingsTabRouter.kt` (**also `onAdGuardPage`**, forgotten in 8b.1), `AdGuardRulesFileParts.kt`, `strings.xml`; previews

- [x] **Step 1:** `ui-consistency:finding-patterns`, then build: page, both questions, messages; with an API key the row opens the website (`OpenInNew`).
- [x] **Step 2: Previews** light, dark, 200 % font, import question with every part, reset question, offline. Rendered on the JVM (CLAUDE.md §12), looked at, reported as not seen on a phone.
- [x] **Step 3: Way there and back**, rotation with an open question, the file picker without an app for it. **Commit** "Add AdGuard server actions".

### Task 5: Proof and docs

- [x] **Live**, the app's own code on a throwaway server: export, the file back, a file with one field, one that locks out (asked; *Cancel* sends nothing), reset, *Undo*; DNS answers after 20 s beside a control name. Put back in a `finally`; account compared equal; token refused (401) before its copy is deleted.
- [x] Read the whole diff adversarially (CLAUDE.md §4 step 4), §11 point by point. Then the gate from a clean build, once; APK size.
- [x] Docs: CHANGES, `docs/API.md` ("In the app"), inventory §7, design §7.5, PROJECT.md, AdGuard plan §0.17, `docs/phone-test.md` section AC; handoff when asked.

## Self-review (2026-12-29)

- Every fact has its task: F1–F2 → 1; F3–F9, F12 → 2; F10, F11, F13 → 3; F14 → 4.
- **Not measured:** a file from a server of a paid plan (it can hold a blocking answer for Security or Parental control, which a free plan refuses: 400 `INSUFFICIENT_LICENSE_TYPE` [live], nothing applied; the message must name it); `blocked_groups` with something in it (no button of the website fills it; one try with a guessed form was refused); how long an export link lives beyond 26 minutes.
