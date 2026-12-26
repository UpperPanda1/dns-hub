# AdGuard Slice 8.5b: import, export and editor for user rules — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans (CLAUDE.md §3: no subagents unless the owner asks). Steps use checkbox (`- [x]`) syntax.
>
> **Status: approved 2026-12-26** (owner: yes to RI1–RI4; "ensure we replicate all website features in an integrated manner", so the editor also gets line numbers, *Wrap lines*, its own Import and Export and the examples, which this plan had left out). **Done 2026-12-26**, see "Built" at the end.
> Each task: tests first, single test classes while working, one commit with its CHANGES entry. The gate (CLAUDE.md §6) runs once, after the last task.

**Goal:** Settings → User rules can read rules from a text file, save them to one, and edit all of them as text, without losing a rule, without a change nobody saw, and with a way back.

**Architecture:** The rules are pure functions in one new file, `domain/adguard/AdGuardRuleText.kt` (reading a file or the editor's text, what an import would do, replacing the whole list). Everything is written through the existing `editServerList`. The editor is a
sub-page of User rules, as "Manage blocklists" is of Blocklists, and shares the page's ViewModel. Files go through Android's file picker, with the class that already saves the Apple profile.

**Tech Stack:** unchanged. No new library, no new host, no permission, official API only (so the same with an API key).

**Spec:** AdGuard plan §0.17 row B5; inventory §3.10; screens design §7.8; facts `docs/API.md` §3.5 "Import, export and editor, measured".

## What was measured [live 2026-12-26: a server and a device made for it, real DNS requests with a control rule beside them, website read signed in with every write aborted; both deleted, account compared equal, token revoked and checked]

| # | Fact | Consequence |
|---|---|---|
| F1 | **There is a second limit nobody had seen: comments and switched-off rules together, 199 per server** on this plan (200 → 400 `FIELD_REACHED_LIMIT`, same field, "…number of user rules comments"). It isn't in `account/limits`, and it is per server; the limit for rules is per account | A list full of comments can fail although the counter says 1 of 100. The number isn't written into the app: other plans may differ |
| F2 | `#` lines count as rules, `!` lines don't | A hosts file's comments eat the limit (RI3) |
| F3 | A byte order mark (Windows Notepad) stays in front of the first rule, and **that rule does nothing**. A `\r` at the end or spaces around a rule do no harm, but make it differ from the same rule without them | Take the mark off, split at `\r\n`, `\n` and `\r`, trim |
| F4 | Lines of a hosts file (`0.0.0.0 name`, `127.0.0.1 name # note`) and plain names block. All answer `0.0.0.0`, although the website says 127.0.0.1. A plain name covers only itself | Nothing to convert |
| F5 | Nonsense (`/(unclosed/`, `example.org##.ad`, `\|\|`, 1,000 characters of pattern) is stored and does nothing; **later changes are still taken over** within 12 s | No danger like the AS number in Access. The app doesn't refuse what it can't judge |
| F6 | An entry with a line break comes back as two but counts as one; empty entries at the end disappear but count; an entry with a NUL character is dropped without a word | One line = one entry, never an empty one; a file with NUL isn't a text file |
| F7 | Between 900 KB and 1.1 MB the server refuses the request (413) | Files over 1 MB aren't read |
| F8 | **The list calls (`GET dns_servers`, v1 and v2) answer `rules: []` for a server that has rules**; only `GET dns_servers/{id}/settings` has them | The app reads the right one everywhere [src]. A trap for 8.3 and C4 |
| F9 | `/adguard-dns\.io$/` as a user rule blocks `api.adguard-dns.io` | The built lockout question doesn't see patterns: Task 1 |

**What the website does** [site, bundle `959f1d2b…`]: *Import* asks "Add imported rules to the existing ones?" **before** it knows the file, then adds at the end or replaces, at once and without a way back. Six things not to copy:
(1) it splits at `\n` only, so a Windows file adds every rule a second time as `||x^\r` (seen); (2) one line over 1,024 characters refuses the whole file, "Rules file is invalid", without saying which; (3) over the limit it cuts off the end of the list; (4) it counts comments there although they are free: 150 comments
on an account with one rule → "53 rules over the limit will be deleted"; (5) it turns `! münchen` into `! xn--mnchen-3ya`; (6) the editor writes its text over whatever was changed elsewhere since it was opened, and keeps blank lines, which count. *Export* is a file `rules.txt`, one entry per line, off rules and comments included.

## Decisions (owner)

| # | Question | Recommended |
|---|---|---|
| **RI1** | How does Import ask? | **File first, then one question with the real numbers**: "12 rules, 3 of them already there. 2 unblock a site." with *Add to my rules* / *Replace my rules*, and **Undo** afterwards. The website asks before it knows the file and has no way back |
| **RI2** | More rules than the plan allows? | **Import nothing, say how many are too many, and offer the editor** with the whole list, to choose what goes. The website cuts off the end |
| **RI3** | `# comment` lines of an imported file? | **Store them as `! comment`**: the same meaning, but free. The dialog says so. In the editor nothing is changed: there you see what you save |
| **RI4** | The list was changed elsewhere while the editor was open? | **Don't save, keep the text, say so**; *Load again* or *Copy my text*. The website overwrites |

My own calls, said here so they can be corrected: lines that can't be stored are left out **and named** (line number); new rules go at the end, as on the website; a rule that is there switched off counts as "already there" and stays off (as "Add new rule" does today); the export is named after the server; *Check a domain* stays 8b.3
(a private call, with its own row in the order).

**Everything the website has on this page, and where it is here** (owner, 2026-12-26):

| Website | Here |
|---|---|
| *Import*: Add, Replace, "Out of limit" with *Open editor* | the row *Import*, one question (RI1, RI2) |
| *Export* | the row *Export* |
| *Open editor*: text, **line numbers**, *Save*, **Wrap lines**, **Import**, **Export**, "You can create N rules", errors below | the page *User rules editor*; an error names its line |
| Import inside the editor replaces the text | the same, with *Undo* (the website has none) |
| Export inside the editor saves the **old** rules | saves the text on screen |
| "Examples" behind the question mark, "Learn more" | the same, behind a question mark in the editor; the guide opens in the browser (a link, no request of the app) |
| "You have deleted N user rule" with *Undo* | *Undo* after deleting one rule too, for there is an undo now |
| Rules per page, page numbers | not needed: the list scrolls and builds only what is seen |
| Ctrl+S saves | with a keyboard, the same |

## Global Constraints

- CLAUDE.md §8–§11. Every write: `editServerList` with `AdGuardSettingRegistry.userRules`; the edit works on the **fresh** list.
- One line = one entry; trimmed; never blank; ≤ 1,024 characters (`ADGUARD_RULE_MAX_LENGTH`). Names in ASCII (`xn--…`), comments and `/patterns/` untouched.
- Rules that count = lines not starting with `!`. Free places = `usage.rules.limit - usage.rules.used + counted(current)` (the limit is the account's). Unknown counter → send, AdGuard refuses whole.
- No rule text in logs, `toString()` or saved state. File text lives in the ViewModel only.
- Website wording with its key in a comment (D15): `import`, `export`, `text_editor`, `user_rules_modal_title`, `user_rules_import_replace`, `user_rules_modal_rule_editor_saving`. New sentences are ours; `…` not `...`.

## How the siblings do it (UI)

| Position | Taken from |
|---|---|
| Three rows under the counter, one group: *Open editor* (`NavigationSettingRow`), *Import*, *Export* (`ActionSettingRow`) | "Manage blocklists" on Blocklists; account page |
| Editor = own page, `Page.ADGUARD_USER_RULES_EDITOR`, Back → User rules | `ADGUARD_BLOCKLIST_CATALOG` in `SettingsTabRouter` |
| Editor frame `SettingsScreenLayout`; one `OutlinedTextField`, monospace, no auto-correct, filling the height above the keyboard | the text fields of the other pages; **no sibling fills a page** (new) |
| Import question `FormDialog` with two `RadioSettingRow`s | User rule dialog |
| Lockout `AdGuardLockoutDialog`; it replaces the ordinary question, never a second one after it | User rules, Logs |
| Message with *Undo* in the page's snackbar | Logs (`AdGuardLogRuleHost`) |
| *Discard changes?* `ConfirmationDialog` on Back with unsaved text | **new**: no page has unsaved text today. §0.15's "no Save button" can't hold here, half a rule would be in force |

## Review Focus

1. **Windows file, no line at the end, byte order mark** → the same rules as from Linux, none twice. Task 2.
2. **A photo or a PDF chosen by mistake** → "This isn't a text file", nothing asked, nothing sent. Task 2.
3. **An import that cuts this phone off, or unblocks sites** → asked about, with the numbers. Tasks 1, 3.
4. **The website adds a rule between the question and the tap** → *Add* keeps it; *Replace* and the editor refuse. Task 3, 5.
5. **Turning the phone, or a call, in the middle of the editor** → the text is still there. Task 5.

---

### Task 1: Three fixes of built code (three commits)

**Files:** `domain/adguard/AdGuardAccess.kt`, `domain/adguard/AdGuardUserRules.kt`, `viewmodel/adguard/AdGuardServerSettingsPage.kt`, `viewmodel/adguard/AdGuardUserRulesViewModel.kt`, `ui/screens/adguard/AdGuardSettingsPageParts.kt`, `strings.xml`; tests `AdGuardAccessTest`, `AdGuardUserRulesTest`, `AdGuardUserRulesViewModelTest`.

**Interfaces — produces:** `fun adGuardAsciiRule(rule: String): String?` (every word with a non-ASCII letter through `adGuardAsciiDomain`; `!rule…` too; a comment or a `/pattern/` unchanged; `null` when a name has no safe form); `fun countedUserRules(rules: List<String>): Int`; `AdGuardSettingWriteError.CommentLimitReached`.

- [x] **1a, a pattern can lock the app out (F9).** Test: `cutOff(emptyList(), listOf("/adguard-dns\\.io$/"))` true; `"/(unclosed/"` false, no exception; `"/^ads/"` false. Then in `ruleCoversHost`: `/…/` (options after it cut off) is tried with `Regex(…, IGNORE_CASE).containsMatchIn(host)`, a
  `PatternSyntaxException` counts as "doesn't cover". Mutation: always false → the first test fails.
- [x] **1b, a custom rule with an international name does nothing.** `||münchen.de^$important` is stored as typed today; only *Block* and *Unblock domain* convert. Tests: → `||xn--mnchen-3ya.de^$important`; `/мир/` and `! münchen` unchanged; `||straße.de^$important` → `Invalid(NotDomainOrIp)`. Then `buildAdGuardRule` uses `adGuardAsciiRule` for `Custom`.
- [x] **1c, "Rule limit exceeded" when it is the comments (F1).** Switching a rule **off** can fail with it, and the advice "delete rules" is wrong then. Pure, in `viewmodel/adguard/AdGuardSettingsErrors.kt`: `fun userRulesLimitError(before: List<String>, after: List<String>): AdGuardSettingWriteError` → `CommentLimitReached` when
  `countedUserRules(after) <= countedUserRules(before)`, else `LimitReached`. `AdGuardServerSettingsPage.editList` gets `explain: (AdGuardSettingWriteError) -> AdGuardSettingWriteError = { it }`, asked before a failure is shown; the two callers that change rules (User rules, Logs) remember `before` and `after` inside their edit, as Logs does for its undo. Tests:
  switching off refused → the new text; adding refused → the old one. Text (ours): "This server has as many comments and switched-off rules as AdGuard allows. Delete some first." In Task 3 an import with free places left counts as "the comments" too.

### Task 2: Reading rules from text (pure)

**Files:** create `domain/adguard/AdGuardRuleText.kt`, `AdGuardRuleTextTest.kt`.

**Interfaces — consumes** Task 1. **Produces:**
```kotlin
enum class AdGuardRuleLineProblem { TooLong, NoAsciiForm }
class AdGuardRuleLines(val rules: List<String>, val problems: Map<Int, AdGuardRuleLineProblem>, val hashComments: Int)  // line numbers from 1
fun adGuardRuleLines(text: String, freeComments: Boolean): AdGuardRuleLines   // freeComments: "# x" → "! x", "#rule…" → "!rule…" (RI3; import only)
sealed interface AdGuardRuleFile { class Text(val text: String); data object NotText; data object Empty; data object TooBig }
const val ADGUARD_RULE_FILE_MAX = 1_000_000
fun adGuardRuleFile(bytes: ByteArray): AdGuardRuleFile
enum class AdGuardRuleImportMode { Add, Replace }
class AdGuardRuleImport(val after: List<String>, val added: Int, val alreadyThere: Int, val removed: Int, val unblocking: Int)
fun adGuardRuleImport(current: List<String>, imported: List<String>, mode: AdGuardRuleImportMode): AdGuardRuleImport
fun replaceAllUserRules(expected: List<String>, new: List<String>): (List<String>) -> List<String>?   // null unless the fresh list == expected
```
- [x] **Tests:** `"\uFEFF||a^\r\n\r\n ||b^ \r||c^"` → `[||a^, ||b^, ||c^]`; bytes with NUL, invalid UTF-8 (decoder with `CodingErrorAction.REPORT`), UTF-16 → `NotText`; only blank lines → `Empty`; 1,000,001 bytes → `TooBig`; line 3 with 1,025 characters → `problems == {3=TooLong}` and the others kept; `"# x"` → `"! x"` with
  `freeComments`, `"# x"` without; the length is checked **after** converting; *Add* appends and skips what is there on or off, and what the file has twice; two equal comments of one file both stay; *Replace* with the same list → `added 0, removed 0`; `unblocking` counts only `@@…` that are on and new; `replaceAllUserRules` refuses a longer, a reordered and an empty fresh list.
- [x] **Round trip:** `adGuardRuleLines(current.joinToString("\n"), false).rules == current` for a list with every kind, off rules included.
- [x] Mutations: keep the byte order mark; let *Replace* ignore `expected`; count `!` lines. Each must fail a test.

### Task 3: The ViewModel

**Files:** `AdGuardServerSettingsPage.kt` (`onDone: (AdGuardListEditDone<E>) -> Unit` with the outcome and the lists before and after, captured around the **real** write: the page also applies a pending edit to the list it shows, so an edit that remembers what it saw would remember the wrong one), `AdGuardUserRulesViewModel.kt`; create `viewmodel/adguard/AdGuardRulesBulk.kt` (states below, so the ViewModel stays under 400 lines); tests beside them.

**Interfaces — produces:**
```kotlin
class AdGuardImportQuestion(val lines: AdGuardRuleLines, val add: AdGuardRuleImport, val replace: AdGuardRuleImport, val free: Int?)   // derived from the rules on screen, so it follows them
sealed interface AdGuardRulesMessage { class Changed(val added: Int, val removed: Int, val canUndo: Boolean); data object Undone; data object Exported; data object NotExported; class NotImported(val file: AdGuardRuleFile?) }
fun fileChosen(source: String?); fun closeImport(); fun importRules(mode: AdGuardRuleImportMode): AdGuardRuleSubmit; fun undo(); fun export(destination: String?)
data class All(val after: List<String>) : AdGuardUserRuleChange   // for cutsOff
```
- [x] **Tests:** *Add* applied to the fresh list keeps a rule the website added meanwhile; *Replace* then refuses → `ChangedElsewhere`, the rules are read again and the question shows the new numbers; too many → nothing sent (fake counts calls), `free` 0 and unknown; an import of nothing new sends nothing and says so; `cutsOff(All(…))`; undo restores order, doubles and off rules exactly, compares with the
  **re-read** list, refuses after a change elsewhere, is gone after another change, another server or another account; a file chosen before the rules have arrived waits for them; the counter is read again after import and undo.
- [x] Mutation: undo without comparing → a test fails.

### Task 4: Files, and the page

**Files:** rename `AdGuardProfileWriter` → `AdGuardDocuments` (own commit, no behaviour change), then add `suspend fun read(source: String, max: Int): ByteArray?` (reads at most `max + 1` bytes; IO dispatcher; `null` when it can't); `domain/adguard/AdGuardSetUp.kt` (`rulesFileName(serverName)` beside `profileFileName`, same cleaning); `AdGuardUserRulesScreen.kt`; create
`AdGuardRulesImportDialog.kt`; `strings.xml`.

- [x] Picker: `OpenDocument` with `text/*` and `application/octet-stream` (a hosts file has no ending); `CreateDocument("text/plain")`. No file app → a message (as the profile does). A failed export removes the empty file (`discard`).
- [x] Rows: *Export* off while there are no rules or the list is `outdated`; *Import* and *Open editor* off while a change runs.
- [x] Question: counts as `plurals`; "2 unblock a site. They win over blocklists and parental control." only when `unblocking > 0`; *Replace* says how many rules go; without own rules no choice is shown. Too many (RI2): what is too many, and *Open editor*.
- [x] Previews light, dark, 200 % font; pictures as in CLAUDE.md §12; screen test for the two radio rows and their order for TalkBack.

### Task 5: The editor

**Files:** create `ui/screens/adguard/AdGuardRulesEditorScreen.kt`; `SettingsViewModel.kt`, `SettingsTabRouter.kt` (page, Back, the AdGuard page list); `AdGuardRulesBulk.kt`, ViewModel.

**Interfaces — produces:** `class AdGuardRulesEditor(val text: String, val base: List<String>, val conflict: Boolean)`; `fun openEditor(text: String? = null)` (text = an import that was too long), `fun editorText(text: String)`, `fun saveEditor(): AdGuardRuleSubmit`, `fun reloadEditor()`, `fun closeEditor()`.

- [x] **Tests:** saving sends the lines, blank ones left out; unchanged → nothing sent, page closes; a changed fresh list → nothing sent, `conflict`, the text is still there; a quiet refresh while typing changes neither text nor `base`; a line with a problem → its number and why, *Save* waits; lockout asked once; account or server switched → text gone; undo after saving.
- [x] Screen: one line of help ("One rule per line. ! starts a comment, !rule is a rule that is switched off."), "67 of 100 rules" while typing (counted off the main thread when the text rests for 300 ms), *Save*, *Discard changes?* on Back and on the arrow. The text is held in the ViewModel, not in saved state: a big list would exceed what Android allows there
  (https://developer.android.com/topic/libraries/architecture/saving-states).
- [x] The field with 5,000 lines on the JVM: time to open and to type one letter, written into the CHANGES entry. If typing isn't usable, say so on the page and stop there; don't build a second editor.

### Task 6: Live, gate, documents

- [x] Through the app's own code, password and API key, on a server made for it: import a Windows file, add, replace, undo, too many, 200 comments, the editor with a change made elsewhere, a round trip export → replace → equal; real DNS requests with a control rule for one added, one removed and one undone.
- [x] Account compared equal; key and token checked (401) **before** they are deleted.
- [x] `docs/phone-test.md` section X; inventory §3.10 and §7, design §7.8, PROJECT.md §3 and §5.4, `docs/API.md` §3.5 "In the app"; AdGuard plan §0.17 row B5. Gate, APK size.

## Not in this plan

*Check a domain* (8b.3), custom blocklists (8b.2), the server's own export and import (C4; it will use `AdGuardDocuments` and `replaceAllUserRules`' idea), NextDNS lists, converting browser rules (`##`).

## Self-review (2026-12-26)

- Every measured fact has a task: F1 → 1c, 3; F2, F3, F6 → 2; F5 → nothing refused in 2; F7 → 2; F8 → documents only; F9 → 1a.
- Names: `AdGuardRuleLines` (Task 2) is what `AdGuardImportQuestion` (3) and `saveEditor` (5) use; `replaceAllUserRules` serves *Replace*, *Undo* and *Save*.
- Weakest point: a text field with thousands of lines on a phone. Starter allows about 300; the limits of the other plans are not known here.

## Built (2026-12-26), and what came out differently

- **1c:** the counter only decides when a change adds rules **and** comments; it can be older than a rule added elsewhere. The page remembers the lists around the real write, not inside the edit (the page applies a pending edit to the list on screen as well).
- **Task 3:** an outcome type `AdGuardListEditDone`; the editor is a class of its own, `AdGuardRulesEditor`, with its own state flow, or every key would build the list of rules again.
- **Task 4:** three `ActionSettingRow`s (the navigation row sets its text 4 dp further in). **Task 5:** the message stands over the text, not over *Save*; the name of the field is text inside it, for a description would be read instead of the rules.
- **Second review** (a separate reviewer, owner's request), corrected with a test each where one is possible: *Undo* could bring back a rule that cuts the app off, without the question (in Logs too, older code); an *Undo* of an earlier change inside the editor left old text there; a note behind a hosts line, or `$client='Jürgen'`, was taken for a name; a file without a usable line could replace all
  rules; a failed export could have deleted a file that was there before; a save whose answer was lost looked like somebody else's change; saving without a change could rewrite rules in the app's form; a file read slowly could land in a closed editor; the keyboard (`adjustResize` while the editor is open); a very long text and the clipboard.
- **Left as it is:** if Android ends the app while the file picker is in front, the choice is lost and an export leaves an empty file (as with the Apple profile). *Undo* tapped in the moment another switch is being saved does nothing.
- **Live**, through the app's own client, page and rules, with a password and with an API key: a Windows file with a byte order mark, a comment, an international name and a switched-off rule; replace refused after a change elsewhere, then done; undo; both limits; the editor's conflict; delete and undo; export and import again give the same rules. Real DNS requests followed after 1–14 s, a control beside them. Account
  compared equal, key and token refused (401) before their copies were deleted.
- **Typing** one letter on the computer: 23 ms with 1,000 rules, 106 ms with 5,000. Fine for the free plan (about 300 lines); on a phone unknown.
- Gate: 1,583 tests per flavor; foss APK 5,168,025 bytes (+122,428).
