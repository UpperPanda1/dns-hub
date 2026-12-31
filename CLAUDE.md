# CLAUDE.md — working notes for Claude sessions

This file is loaded automatically in every session. It holds the rules; the other docs hold the details (§13).

**Names:** app **DNS Hub** (working name), repository `UpperPanda1/dns-hub`, applicationId and Kotlin package
**`org.rafee_m.dnshub`** (proposed; both can still change until the first public release, then the id is frozen).

## Contents

1. [Start here](#1-start-here)
2. [The project in one paragraph](#2-the-project-in-one-paragraph)
3. [Owner context and preferences](#3-owner-context-and-preferences)
4. [How a round of work goes](#4-how-a-round-of-work-goes)
5. [Commits](#5-commits)
6. [Build and verify](#6-build-and-verify)
7. [Hard constraints](#7-hard-constraints)
8. [Architecture rules](#8-architecture-rules)
9. [Coding practices](#9-coding-practices)
10. [Testing practices](#10-testing-practices)
11. [Security rules](#11-security-rules)
12. [Verified facts and gotchas](#12-verified-facts-and-gotchas)
13. [Where to find what](#13-where-to-find-what)
14. [Decisions](#14-decisions)
15. [TODO](#15-todo)

## 1. Start here

1. **Fetch before anything else** (owner, 2026-12-19): `git fetch origin <branch>`, then
   `git rev-list --left-right --count HEAD...origin/<branch>`. `git status` alone compares with the last fetched copy
   and can say "up to date" while the remote has new commits. Behind → merge the remote first, then **read this file again**
   (`git diff <old> HEAD -- CLAUDE.md`): the copy loaded at the start is the old one (2026-12-24: 37 commits old, with the wrong next step).
   Another session may be working on the same branch (on 2026-12-18 two sessions built 8.5 and 8.6 in parallel and had to be merged,
   AdGuard plan §0.12). Fetch again when resuming a session and before every commit series and push.
2. Read **`handoff.md`** §1 (state) and §3 (open tasks), and the newest **`CHANGES.md`** entry. Open **`PROJECT.md`** and
   **`docs/API.md`** only at the sections the task needs.
3. **The gate** (§6): the state before you start is the CI result of the branch's tip; compare it with handoff §1 and report a
   difference before changing anything. Run the gate yourself when the implementation is done, or at the start if the owner asks.
4. Work on the branch the session instructions name. There is **no phone** here. An **emulator without KVM works** (`docs/emulator.md`): use it **only when the owner asks** (owner,
   2026-12-29), and say "emulator" or "phone", never just "tested on Android".

## 2. The project in one paragraph

**DNS Hub** is a native Android app (Kotlin, Jetpack Compose, Material 3). It manages **NextDNS** and **AdGuard DNS**
accounts through their APIs, without loading their web dashboards, and can switch Android's Private DNS. It starts
from the source of **ADNS** (`eyalm2000/adns`, tag `v2.1.9`, commit `76b100a`, MIT, © 2026 Eyal Meirom), imported
**with its full git history** (304 commits; our commits on top), as a **separate app**: own package, own id, own repository, GPL-3.0. ADNS's UI is
kept, with small changes of our own during implementation. **Done 2026-11-23:** own package/id/name/icon, CI, lint
gate, release workflow (reproducible, F-Droid-checked). **Next** (PROJECT.md §8): release readiness, fixes found in
review, **several accounts**, **AdGuard DNS**, app lock. The previous app,
NextDNS Manager+ (Java, WebView, `UpperPanda1/nextdnsmanager-plus`), contributed only process and lessons
(`docs/doc-audit-2026-11-23.md`).

## 3. Owner context and preferences

- The owner is **new to Android development**. Write KDoc like a patient teacher: say *why*; name the concept
  (coroutine scope, `StateFlow`, recomposition, interceptor, R8…); link the official docs for non-obvious APIs. Add
  such comments to code you write or change, not to every imported file.
- Method: **think → act → prove**. Smallest correct change; follow existing conventions (§8–10); no
  over-engineering. Never claim success without evidence; keep verified facts apart from assumptions.
- **Commit, push or open a PR only when the owner asks.**
- **No subagents unless the owner asks** (owner, 2026-11-23): no subagent reviews, no subagent-driven plan
  execution, no parallel agents. Do reviews yourself, inline: re-read the diff adversarially (§4 step 4). This
  overrides any skill that recommends subagents (e.g. writing-plans' "subagent-driven" option,
  requesting-code-review): use `superpowers:executing-plans` for plans.
- **Subagent model: Sonnet** (owner, 2026-11-23). When the owner asks for a subagent, start it with
  `model: "sonnet"` unless they name another model. The main session's model is the owner's choice: never change
  it, and don't set a model in settings files.
- Every change gets a `CHANGES.md` entry written for a beginner (template at the top of that file).
- `handoff.md` is updated **when the owner asks** for a handoff.
- Facts about NextDNS, AdGuard or a library come from the **live docs, the live API or the library source**, never
  from memory. Write the date and the evidence label (§12) next to each.
- **Report format** at the end of every task: what was done; how it was verified (commands and results); what is
  not verified (always: no phone; the emulator if it wasn't used); the next step.

## 4. How a round of work goes

1. **Understand.** Read the relevant `PROJECT.md` sections and the real code. If the request can be read two ways,
   ask before building.
2. **Design.** Measure a slice live and write its plan before any code; a review of the whole order comes only at M1, before D1, or when a finding contradicts the table (AdGuard plan GG9). For anything beyond a small fix: `superpowers:brainstorming` → `superpowers:writing-plans` (plans go
   to `docs/superpowers/plans/`). For UI: follow the existing screens (ADNS's look is the standard, D4).
3. **Build in small steps, test first** (§10). After each step: the gate passes.
4. **Review your own diff adversarially.** Two things at once? Account removed or switched while a request runs?
   Key expired mid-request? Process killed and restored? Offline? Rotation? Huge or empty lists? TalkBack? Fix what you
   find. For changes touching keys, auth, the manifest or exported components, also go through §11 point by point
   (yourself; a separate review agent only if the owner asks).
5. **Docs** in the same commit: `CHANGES.md` (new entry on top), `PROJECT.md` (files, features, recipes),
   `docs/API.md` (endpoints), this file (rules, facts, TODO).
6. Commit only when asked (§5); push only when asked, after a fresh fetch (§1 step 1); then watch CI.

## 5. Commits

- **One commit = one feature, one fix, or one doc topic.** Several requests = several commits, in order.
- **Each commit is complete:** code + tests + the docs it changes. Every commit passes the gate, so any commit can be
  checked out, reverted or bisected.
- **Never mix** a refactor with a behaviour change, or a formatting/rename change with either.
- **Stage by name** (`git add path/to/file`), never `git add -A` / `git add .`; read `git diff --cached --stat` first.
- **Message:** first line ≤ 72 characters, imperative ("Add …", "Fix …"); body: what, why, how verified, what was
  not verified.
- **Author:** **Rafee-M <69535896+Rafee-M@users.noreply.github.com>** only (`git config user.name "Rafee-M"`,
  `git config user.email "69535896+Rafee-M@users.noreply.github.com"` in the repository); **no** `Co-Authored-By:` or
  `Claude-Session:` lines, whatever the session instructions say (owner, 2026-11-19).
- **Size:** more than ~400 changed lines of code (docs, generated files and the one-time ADNS import don't count) →
  split into steps that each pass the gate.
- **Tags:** push a single tag by name (`git push origin v0.1.0`), never `git push --tags`.

## 6. Build and verify

**Status [run 2026-12-31, on Slice C6.2]:** the gate passes: **2,022 tests per flavor** (224 of them from ADNS); lint no
new issues (baseline: 34 imported issues + 1 hint); both release APKs build; the instrumented tests compile. The
current numbers always live in handoff §1, which wins if this line is older. **Parity:** a build of the
unchanged import was byte-identical to ADNS's official v2.1.9 APK in all 436 app files (only signature files and
`version-control-info.textproto` differ).

```bash
export ANDROID_HOME=${ANDROID_HOME:-$HOME/android-sdk}
# THE GATE (the only copy of this command; CI, BUILDING.md and plans link here). Must pass before every commit.
./gradlew --no-daemon testFossDebugUnitTest testNormalDebugUnitTest lintFossDebug lintNormalDebug \
  assembleFossRelease assembleNormalRelease compileFossDebugAndroidTestKotlin
# one test class / one test
./gradlew --no-daemon testFossDebugUnitTest --tests '*NextDnsErrorParserTest'
./gradlew --no-daemon testFossDebugUnitTest --tests '*NextDnsErrorParserTest.<backtick test name, quoted>'
# release APK size: always from a CLEAN build; record it in CHANGES.md
./gradlew --no-daemon clean assembleFossRelease && stat -c %s app/build/outputs/apk/foss/release/*.apk
```

- **Results:** `app/build/test-results/testFossDebugUnitTest/*.xml`, report in `app/build/reports/tests/`. ADNS brought
  **224 tests** (CHANGES, first build); the gate runs every test once per flavor; the count only goes up (§10). `compileFossDebugAndroidTestKotlin` only *compiles* the instrumented
  tests, so they can't rot; they **ran for the first time on 2026-12-28**, on the emulator (`docs/emulator.md`): 48 of 49 passed, the 49th was Android Studio's template with a wrong id.
- **SDK:** `platforms;android-36.1` (`compileSdk { version = release(36) { minorApiLevel = 1 } }`), build-tools
  **36.0.0** (AGP 9.2.1 installed it by itself [run]), platform-tools. Cloud sessions:
  `.claude/hooks/session-start.sh` installs them and writes `local.properties`.
- **`gradlew` must be executable:** ADNS committed it as `100644`; we set `100755` in git [run].
- **Maven Central answers the cloud sandbox with HTTP 429** [old, 2026-10-31/11-15]. The hook writes a Gradle init
  script that redirects to Google's mirror; the first Gradle 9.4.1 build succeeded with it in place [run]; whether
  the mirror was actually needed was not checked.
- **First full gate** takes ~9 min in the cloud sandbox (downloads included) [run].
- **Lint:** `warningsAsErrors`, `abortOnError`, baseline `app/lint-baseline.xml` (34 issues + 1 hint from ADNS,
  generated from `normalDebug`, valid for both flavors). New warnings are **fixed, never baselined**; regenerate the
  baseline only in a commit that says why. Disabled, with reasons in `app/build.gradle.kts`: `MissingTranslation`
  (Weblate later; German has 227 of 432 strings) and the "newer version available" checks (`NewerVersionAvailable`,
  `GradleDependency`, `AndroidGradlePluginVersion`: their result changes with every upstream release, which would
  break the build without a code change). Mutation-checked: an unused `<string>` fails lint (`UnusedResources`) [run].
- **Reproducible builds:** build from a **normal clone**, never a `git worktree`: AGP can't read git there and writes
  `NO_VALID_GIT_FOUND` into `META-INF/version-control-info.textproto`, so the APK differs [run 2026-11-23].
- **R8 / Gson:** see §9 "JSON models". Every change to a model gets a **release** build in the gate: a debug build
  never shows R8 bugs.

## 7. Hard constraints

- **Licence: GPL-3.0-only** (`LICENSE`). ADNS's code is MIT, which allows using it inside a GPL-3.0 app as long as
  its copyright and permission notice stay with it. So: never remove or shorten `NOTICE`, and keep the credit in the
  About screen; nothing else is required. Code ported from ADNS later is covered by the same notice: name the ADNS
  commit in the CHANGES entry. Our own new files need no licence header (`LICENSE` covers the repository).
- **Stack** (owner, 2026-11-23): what ADNS uses, nothing more [src `app/build.gradle.kts`]: Kotlin, Compose (BOM; ui,
  material3 incl. `1.5.0-alpha16`, material-icons core + extended, animation), core-ktx, lifecycle (runtime,
  viewmodel-compose), activity-compose, AppCompat (per-app language), constraintlayout, graphics-shapes,
  core-splashscreen, coroutines, OkHttp, Retrofit + converter-gson, Tink, Shizuku (api + provider). Tests: JUnit 4,
  MockWebServer, coroutines-test; androidTest: androidx junit, espresso, compose ui-test. **Anything else is a new
  library:** only with the owner's yes, and only free software that F-Droid/IzzyOnDroid accept (no Google Play
  Services, Firebase, Crashlytics, Sentry, analytics, mocking frameworks).
- **No analytics, crash reporting or tracking.** Network destinations are exactly the hosts in `docs/API.md` §1. An
  AdGuard-only user's app never contacts a NextDNS host, and the reverse. The `foss` flavor makes no update check.
- **No WebView** for dashboards or sign-in; features that exist only on the web open in the browser.
- **Secrets:** keys/tokens Tink-encrypted only; passwords never stored (§11).
- **UI:** ADNS's design is the standard (D4): Material 3 Expressive components from `ui/components/`, its theme
  options (system/light/dark/OLED, dynamic colour), pull-to-refresh. Our own touches are small, deliberate, and
  consistent across screens.
- **minSdk 27**, targetSdk 36, compileSdk 36.1 (ADNS's).
- **Icon:** only `artwork/icon.svg` is edited by hand; the six icon resources and the store icon are generated by
  `tools/icon` (sandbox: `cd tools/icon && ln -sfn /opt/node-tools/node_modules node_modules &&
  CHROMIUM_PATH=/opt/pw-browsers/chromium node generate.mjs; rm node_modules`).

## 8. Architecture rules

ADNS's layering [src]; PROJECT.md §2–3 shows where each part lives. Paths below are relative to the Kotlin
package root `app/src/main/java/org/rafee_m/dnshub/` (ADNS: `com/eyalm/adns/`, renamed 2026-11-23).

- **Layers:** `ui/` (composables only) → `viewmodel/` (state holders) → `data/` (repositories, models, validation,
  Retrofit APIs, Android adapters); `domain/` holds pure rules (`AppCapabilities`, `ApiResult`) with no `android.*`
  imports. In ADNS, `domain/` does import some `data` models: don't add new domain→data imports.
- **Logic never lives in a composable or an Activity.** A composable reads state and calls ViewModel functions. A
  rule that decides something (validation, mapping, which tabs show, what a server answer means) is a plain function
  or class in `domain/` or `data/`, or a `viewmodel/*Flow.kt` next to its ViewModel, with unit tests. Examples: `deriveAppCapabilities`,
  `classifyPasswordLoginResponse`, `RewriteFormValidation`, `WifiRuleEngine`.
- **Android at the edges.** Code that touches `Settings`, Wi-Fi, prefs, notifications or `Context` sits behind a
  small interface, implemented in `Android*Adapters.kt` (e.g. `PrivateDnsSettings` → `PrivateDnsController`), so the
  logic is testable on the JVM.
- **ViewModels:** **new** ViewModels extend `ViewModel` and take repositories and dispatchers as constructor
  parameters, built with `viewModelFactory { initializer { … } }` (lifecycle-viewmodel, already in the stack), so JVM
  tests can construct them. ADNS's `AndroidViewModel`s stay as they are until a task changes them. One
  `data class XUiState` with defaults; `private val _state =
  MutableStateFlow(XUiState())`; `val state = _state.asStateFlow()`; change it only with
  `_state.update { it.copy(...) }`; launch work in `viewModelScope`.
- **Several calls, one account:** an action with more than one network call reads the active account **once** and names
  it in every call (`ApiClient.nextDnsApiFor(id)` / `adGuardApiFor(id)`, `accounts.setProfile(id, …)`), and shows its
  result only if that account is still active. Example: `ProfileListActions` (2026-12-23).
- **Repositories:** take dependencies as constructor parameters with production defaults
  (`class XRepository(private val api: NextDnsApi = ApiClient.nextDnsApi)`), so tests pass fakes.
- **Results:** every network call returns `ApiResult<T>` via `nextDnsApiCall { }` (or the AdGuard twin), or a sealed
  outcome built from it (login: `NextDnsLoginOutcome`). The helper rethrows `CancellationException`, maps
  `IOException` to `NetworkFailure` and any other exception (including NPEs from Gson nulls) to
  `SerializationFailure`. No exception reaches the UI.
- **Wiring:** no DI framework; `getInstance(context)` singletons as in ADNS. **Never add a new process-wide singleton
  that holds account data** (PROJECT.md §5.3); the one exception is the account registry `AccountRepository`, which
  keys everything by `AccountId`. Don't create a `CoroutineScope` per
  instance: `DnsRepository` does, never cancels it, and is even built in composition (`MainActivity`
  `remember(context) { DnsRepository(…) }`) [src]. Long-lived work uses **one app-level scope** created in the
  `Application` and passed in (as `AppCapabilityRepository` takes a scope). Never construct repositories in
  composition.
- **Data-driven settings:** a new NextDNS toggle is a row in `NextDnsSettingRegistry`, not a new screen. AdGuard gets
  its own registry with the same shape.
- **Service code stays apart:** `data/nextdns/…`, `data/adguard/…`, `viewmodel/nextdns/…`, `viewmodel/adguard/…`.
  Shared UI takes plain models, never a service's DTOs.

## 9. Coding practices

These are the rules for **new and changed** code. Imported code that breaks them is fixed only when a task touches
it, in its own commit.

**Kotlin**
- Style: `kotlin.code.style=official`, 4 spaces, trailing commas, imports without wildcards.
- **Null safety:** no `!!` in app code (`requireNotNull(x) { "why" }` at a boundary, otherwise `?.let` / `?:`).
  Public APIs take and return non-null types where possible.
- **Immutability:** `val` over `var`; UI state is an immutable `data class`; expose `List`/`Map`, never mutable
  collections.
- **Outcomes are types:** sealed interfaces (`ApiResult`, `DnsWriteResult`, `NextDnsLoginOutcome`). `when` over a
  sealed type has **no `else` branch**, so a new case fails compilation instead of being ignored.
- **Coroutines:** structured concurrency only: `viewModelScope` or a scope the caller owns, never `GlobalScope`.
  No `runBlocking` in app code. Suspend functions are main-safe. Inject `ioDispatcher: CoroutineDispatcher =
  Dispatchers.IO` (tests pass `StandardTestDispatcher(testScheduler)`), and wrap **blocking** work in it: Tink/Keystore,
  SharedPreferences, `Settings`/ContentResolver. Don't wrap Retrofit suspend calls; they are already main-safe. Always rethrow `CancellationException`. Catch specific exceptions,
  not `Throwable`/`Exception`, except in the one boundary helper (`nextDnsApiCall`).
- **Flows:** screens collect with `collectAsState()` as ADNS does. ViewModel flows that do work while observed use
  `stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)`. Activities collect inside
  `repeatOnLifecycle`, not a bare `lifecycleScope.launch`. (`collectAsStateWithLifecycle` needs
  `lifecycle-runtime-compose` declared: allowed by the owner 2026-12-31, comes with the performance step D3.)
- **Process death and rotation:** form input worth keeping survives via `rememberSaveable` or `SavedStateHandle`
  (ADNS: `OnboardingViewModel` + `OnboardingStateCodec`). Never secrets (§11).
- **Time and randomness** are injected (`clock: () -> Long = System::currentTimeMillis`), so tests control them.
- **Visibility:** `private` by default; `internal` for what tests need; `public` only for real API.
- **Size:** a new file over ~400 lines or a function over ~60 lines is a signal to split. Split screens into
  components.
- **Movement** (owner, 2026-12-31): use Compose's animations and nothing else, for *Reduce animations* works through their speed (`ui/motion/AppMotion.kt`). A loop of one's own (`withFrameNanos`) must ask `coroutineContext.allowsMotion` first; an endless one needs a reason. Activities use `setAppContent`, never `setContent`; a dialog of its own calls
  `StillDialogWindow()`. Don't set an overscroll effect on a list: `AdnsTheme` gives every list the gentle one.
- **Naming** as in ADNS: `XRepository`, `XViewModel`, `XUiState`, `XScreen`, `XApi`, `XRequest`/DTO, `XValidation`,
  `FakeX` in tests.

**JSON models (Gson + R8)**
- Every field and every enum constant has `@SerializedName`. Gson's bundled R8 rules keep annotated fields
  [unverified: read the rules file in the Gson jar Retrofit pulls in]; `proguard-rules.pro` also keeps
  `data/nextdns/api/**`. Add a keep rule for `data/adguard/api/**`.
- Gson ignores Kotlin constructors: a non-null Kotlin field **can still be null** at runtime, and default values are
  skipped unless *every* constructor parameter has one (only then does Kotlin generate the no-arg constructor Gson
  uses). Make response fields nullable; apply defaults and validation in the mapper.
- DTOs stay in `data/<service>/api/`; map them to app models before they leave `data/`.

**Compose**
- Composables are **stateless where possible**: take values and `onX` lambdas (state hoisting); the screen-level
  composable collects the ViewModel state. First optional parameter: `modifier: Modifier = Modifier`.
- **A row that opens a page or dialog ends in the arrow** (`KeyboardArrowRight`), also beside a switch and at every font size; one that opens the browser in `OpenInNew`; one that acts at once (copy, import) in neither (owner, 2026-12-26).
- Reuse `ui/components/` (`ExpressiveCard`, `SegmentedSettingRows`, dialogs, `AdnsPullToRefresh`) before writing new
  ones; new reusable pieces go there.
- Every new component and screen has a `@Preview` (light and dark). Previews are only **compiled** here; nobody sees
  them until the owner opens Android Studio. Report UI as "not seen".
- Text via `stringResource`; icons that mean something get a `contentDescription` (decorative: `null`); touch targets
  ≥ 48 dp (Material defaults give this); no colour-only meaning. Custom toggle/selectable rows use
  `Modifier.toggleable`/`selectable` with a `Role` and merged semantics; layouts survive a 200 % font scale.
- No work in composition: no network, no parsing, no prefs reads. `remember` derived values, `LaunchedEffect` for
  one-off effects with the right keys.

**AdGuard code** (plan `docs/superpowers/plans/2026-11-26-adguard-dns-integration.md`)
- Start every AdGuard task by re-reading the changelog (URL in §12); if the spec version changed, update
  `docs/API.md` §3 first.
- Use only `/oapi/v2/` lists and non-deprecated fields (schedule `periods`, not `from_time`/`to_time`/`enabled`); a
  test fails on a deprecated path.
- Never parse a 401 body (it is empty). Map unknown `error_code`s to "unknown"; never show `message`.
- Settings writes: only the changed nested field, through the **official** settings PUT (D16); one write at a time
  per (account, server). Private per-item endpoints only where the official API can't do it: service **groups**
  (no official field). Parental categories are written officially but **read** privately (official can't read them).
- **Private dashboard API** (`/api/v1/`, plan D16, D23): for what the official API lacks; calls live in
  `AdGuardWebApi` (`data/adguard/web/`) only, and only when `Account.hasAdGuardWebApi`; a failure falls back to the official
  call (example: `webFallback`) or to "Open on the website" (AG-23). Opening a screen sends
  only GETs (AG-24).
- **Secrets inside responses:** DoH-with-auth URLs (contain a password) and IP-link/DDNS bind URLs (contain a token)
  are wrapped so `toString()` hides them; never logged or saved (AG-21). No DTO declares `icon_url`
  (`icons.adguard.org` is never contacted, AG-22).
- The Private DNS hostname comes from the device's `dns_over_tls_url`, never from string-building with the id.
- AdGuard labels are `R.string` entries holding **AdGuard's own dashboard wording** (D15; AdGuard key in a comment),
  never `Locales.getString` (NextDNS's catalog, D6).
- Official list writes (`filter_list`, `rules`, `blocked_services`, clients) send the **complete** list: AdGuard
  replaces the list with what is sent [live 2026-11-28]. The list comes from a **fresh read inside the write lock**,
  never from a page's copy, and nothing is sent when that read lacks the list (a missing list is not an empty one;
  AdGuard plan §0.10 H3). That is `editServerList` (`data/adguard/settings/AdGuardServerListEdit.kt`, Slice 8.1b):
  every list change goes through it, with the list's `AdGuardSettingRegistry` row and the change as a function (which
  returns `null` to refuse when the fresh list no longer fits it); a page never builds a list body itself. AdGuard
  stores rules verbatim (no trimming, duplicates kept) and checks only their length (≤ 1024), not their syntax
  [live 2026-12-18], so a page cleans and checks what the user typed before it calls. A rule switched off on the
  website is stored as `!rule<rule>`: show it as an off rule, never as a comment, and switch it with the same prefix
  (AdGuard plan §0.11 I1). The user-rule limit is account-wide (`account/limits`), not per server, and the rules of custom blocklists count in it. Write Access clients in the
  form AdGuard stores (`AS1234`, never `1234`), or `editServerList` reports a saved change as failed (§0.14 L8). Every write is followed by a re-read, and the re-read wins over the write's status code (a private write
  answered 500 yet applied).
- **Rules have two limits, and one read lacks them** [live 2026-12-26, `docs/API.md` §3.5]: `!` lines (comments and switched-off rules) are free of the rule limit but have a limit of their own per server, which no call shows; so "limit reached" can mean either. The list calls `GET dns_servers` (v1, v2) answer `rules: []` for a server that has rules: read lists
  from `…/{id}/settings` only.
- **Writing many rules at once** goes through `replaceAllUserRules(expected, new)`: only while AdGuard has the list the user saw. An *Undo* writes too, so it asks about a lockout like every change (forgotten twice, found by the second review of 8.5b). A function given to `editList` must not remember what it saw: the page also applies it to the list on screen; `onDone` has the lists before and after.
- **International names:** a rule or access entry is written with the ASCII name (`xn--…`); AdGuard stores a Unicode one but
  never matches it [live 2026-12-23]. The query log shows Unicode, so a lookalike must also be shown as `xn--…`.
- **Log filters:** a filter AdGuard doesn't know is **ignored without an error** and everything comes back: never send a parental category to
  the official log, never offer a company without a name; compare row counts live before adding a filter. `…/update` only knows recent
  requests (AdGuard plan 10.2, `docs/API.md` §3.3).
- **Statistics:** both sources give the same numbers, except "Last hour"; the change against the previous period exists only for the **whole account**
  (`stats/dashboard` ignores server and device filters), so never show it beside one server's number; `UNKNOWN_COUNTRY` as the only country needs
  a second one that never occurs (`ZZ`) in the website's call (`docs/API.md` §3.3, plan `2026-12-23-adguard-stats.md`) [live 2026-12-23].
- **Equal totals don't make equal rows** [live 2026-12-24]: `stats/general` leaves out companies without a name and its five countries aren't exact. Compare the rows of a list too, and add them up. Its complete sources: private
  `stats/companies` or official `companies/detailed` (never official `stats/companies`), official `stats/countries` (never `traffic_geo`); all rows come with `limit=1000`, so sort on the phone (`docs/API.md` §3.3 "Companies and destinations, measured").
- **A number and its way to Logs count the same time:** the official "Last hour" starts at a full clock hour, so its log filter starts there too (`forStatsPick(…, sinceMillis)`; a row of 87 opened 42 requests before) [live 2026-12-24].
- **"Protected" is a claim:** the account's switch overrides every server and device, and only the private `account/settings` shows it; the official API goes on saying
  `protection_enabled: true` [live 2026-12-24]. With an API key the app never says that something is protected; a known "off" stays until a read says otherwise, a known "on" doesn't outlive a failed read. A missing `protection_enabled` is unknown, not off.
- **A 200 is not proof of a write:** `PUT account/settings` answers 200 to `{}` and to `null` and changes nothing, and Gson leaves `null` out: request fields that must be sent are non-null. After an
  unclear answer "off" may stay "off", but "on" becomes unknown (`protectionAfterChange`). A read on its way when a change starts is dropped and done again; words follow answers, only the switch follows the tap; before
  saying "protected" after switching something on, all three switches are read again. DNS answers follow a switch 4–15 s later [live 2026-12-24].
- **Protection on isn't filtering** [live 2026-12-26]: with Blocklists, Security, Parental control and User rules off, nothing is blocked and every protection switch still says on. And switching protection **on** wakes the user rules, so it can cut the app off like a new rule; Access refuses with protection off too (`docs/API.md` §3.5 "Page switches and protection, measured").
  So "protected" also needs `AdGuardServer.filtersNothing == false`, and whatever puts this phone behind a server's rules looks first (`protectionCutsOff`, `movingCutsOff`).
- **The category "Software" blocks `api.adguard-dns.io`** [live 2026-12-27] and sleeps while Parental control or protection is off, and during a pause (`docs/API.md` §3.5 "Parental categories, measured"). Of every new action ask: can the server refuse AdGuard's own address **afterwards**? Not only when something is switched
  on: ending a pause was forgotten in 8b.1 and found by the review. The answer belongs into `AdGuardServerGate`, so that all callers ask. **Never write categories officially:** the list is replaced, and an unknown id empties it with a 200.
- **A row that leads to a page with another parent** needs its way back (`SettingsDetour`, `backFromAdGuardPage`; for Home `homeFrom` in `MainActivity`): walk there **and back** when reviewing (forgotten for Home in 8b.3).
- **A new AdGuard page** also goes into `onAdGuardPage` (`SettingsTabRouter`), or it stays open after the sign-in has ended (forgotten in 8b.1).
- **Show from what is kept, decide from a fresh read** (review of 8.3): a change that can't be taken back is judged by what AdGuard has at that moment, read under the write lock, never by what the screen was drawn from; no answer counts as the worse case (`lookFirst` on Home, the device page and the server group).
- **Numbers per server or device:** official `stats/devices`, added up by server; never the private `dashboard/dns_servers`, which carries passwords (same numbers, `docs/API.md`
  §3.3 "Home, measured"); only the last hour is counted differently [live 2026-12-24].
- **From one tab to another:** set the other tab's ViewModel first (`AdGuardLogsViewModel.show(filter)`, same `viewModel` key), then select the tab; `backTab` leads back.
- **An event is collected where its screen can't take it away** (2026-12-31): choosing an account from an arrow makes the arrow leave the screen, and an event collected beside it is lost. `MainActivity` collects `AccountsViewModel.events` for every place.
- **The app sits behind the server it configures:** with Private DNS on, an Access entry or a user rule that covers this phone or `api.adguard-dns.io` cuts DNS Hub off from undoing it [live 2026-12-24]. Such a change asks first and says the way back (Private DNS off, remove,
  on again): compare the state **before and after** (`accessRisk`, `userRulesCutOff`), for a switch or a deleted exception locks out just as well. Refused by Access isn't blocked: an error, and in no log. An entry `example.com` covers only that name (`docs/API.md` §3.5).
- **Stored isn't in force:** an AS number above 2147483647 in an Access list is stored with a 200, and AdGuard's DNS servers then take over **no** change to that server any more [live 2026-12-25]. A live check of a setting ends with a real DNS request that shows its effect, polled for 20 s, with a
  control beside it; a re-read alone would have missed this.
- **Advanced settings** [live 2026-12-25, `docs/API.md` §3.5]: never show a link for automatic connection unless `auto_connect_devices_enabled` is known to be on (`linkState`, never the switch's value: that may be a tap on its way, or old after a failed read): off, the link answers **unfiltered without an error**. A server can't have the blocking answer `NONE`; leave out an empty
  address, never send `""`. After any change AdGuard's servers can disagree for up to 17 s: poll until the answers agree.
- **An unknown address isn't an error** [live 2026-12-25, DoH]: AdGuard answers a removed device, a deleted server's link or a wrong id like a public server **without filters**. So whatever removes or replaces an address (device, server, password, import, reset) first says which devices would stay online unfiltered, this phone
  above all. Deleting a server also deletes the devices added by a link (`tls://<type>-<serverId>-<name>.…`), whatever the spec and the website say; AdGuard refuses to move them (`docs/API.md` §3.5 "Servers, measured").
- **"Deny other protocols" denies nothing** [live 2026-12-26, DoH]: with `detect_doh_auth_only` on, a device's normal addresses answer unfiltered, without an error, in no log; an old or wrong DoH password does the same. So "protected" needs it known to be off, and AdGuard's own sentences about both aren't taken over.
  The address with the password is passed on exactly as AdGuard sent it (percent-encoded), and the app never calls the password a protection.
- **After an unclear answer the worse case counts:** "unknown" isn't "fine". Said for the switches (`protectionAfterChange`), forgotten twice for "Deny other protocols" (2026-12-26): once in the rule for Home, once after a write whose read failed (`afterUnclear`). For every new field ask what the page offers while it is unknown.
- **"On" isn't "works"** [live 2026-12-27]: a custom blocklist over the rule limit is stored as `enabled: true` and blocks nothing, so it is no reason to say "protected". A new list reaches all of AdGuard's servers only after some minutes: wait 5 before judging a DNS answer. And `filtering_info` answers `NONE` for everything while protection is off,
  and 503 for a name Access refuses: neither is "not blocked". That 503 comes only after 30 s, when the app has long given up: **a unit test with a prompt answer proves nothing about time**, so a live check also measures how long an answer takes (`docs/API.md` §3.5 "Custom blocklists, measured", "Check a domain, measured").
- **Own blocklists** (Slice 8b.2): nobody can see all that is in one, so whatever switches one **on** asks (`exceptionOffer`), and whatever takes the rule `@@||adguard-dns.io^` away asks too (`userRulesRisk`). A new way to do either has to call them. `AdGuardServer.filtersNothing` has three answers: `null` promises nothing.
- **Two right parts can meet wrongly** (review of 8b.2): "is the rule in force?" says no to one that is switched off, "add the rule" refuses it because it is there. For every "make sure that X" test three starts: missing, there, there but off.
- **Undo is a second way through every question** (review of 8b.4a): what a question offers (an exception, a look first) has to hold there too, and a way back whose last read failed still has to notice later changes. For every *Undo* test: with each answer of its question, and with each read around the change missing.
- **Never leave a move to AdGuard** [live 2026-12-25]: devices it moves itself when their server is deleted are unfiltered from 15 s on, though every read says "protected". Move them first (`PUT devices/{id}`), read that none is left, then delete (`AdGuardServersViewModel.moveDevices`). The same is likely for whatever
  AdGuard does to many devices at once (C4): ask real DNS for at least 30 s; no API answer shows it.
- **Live checks try every kind:** "devices are moved" was written down as measured after a test with one kind of device. A check of filtering needs a name that differs with and without a filter (`mask.icloud.com`; not `use-application-dns.net`, refused by AdGuard's unfiltered servers too) and a control beside it.
- **A settings file is never sent as it came** [live 2026-12-29]: AdGuard's import takes a missing switch for "off", so `{}` answers 200 and leaves the server without protection. Lay it over the server's fresh export; leave out unknown categories (200, all off); refuse `StopsServer` entries. Whatever a page refuses, a file can bring in past it.
  The export link needs no sign-in and shows the settings live: a secret, opened at once, never kept (`docs/API.md` §3.5 "Server actions, measured"). The same holds for the link to the log's file.
- **The account decides what every page can show** [live 2026-12-30, `docs/API.md` §3.9 "Account settings, measured"]: with "Log DNS requests" off the statistics stop too; with log retention "None" only the log stops, though the switch says on; the parental pause schedule runs on the account's time zone. A shorter retention deletes at once and for good: ask after a
  **fresh** read, and never offer *Undo*. Check a page with these states, not only with a default account: three built pages said something false.
- **A question goes with its page** (review of C6.1): one that comes after a look at AdGuard can arrive when the user has gone back, and then opens on the next visit, with a button that deletes. `pageLeft` (not on rotation) ends the look and the question, never a change that was sent.
- **Which rule wins:** an unblocking user rule beats every blocking rule without `$important` and every protection tried, safe search included [live 2026-12-23,
  `docs/API.md` §3.5]: say what stops applying before the app writes one; never offer a block rule under an own unblocking rule.
- **Query log:** status and source together say what happened (adult sites are `MODIFIED`, not blocked); rows have no unique
  id; the next page is the entry after `current` (`docs/API.md` §3.3, AdGuard plan §0.16).
- No remote icons on AdGuard screens; never `nextDnsFaviconUrl` for AdGuard data.
- The parental schedule is a **pause** schedule (times parental control is off); wording never says "block".
  `daily_schedule` is a list AdGuard **replaces whole** (a day left out is deleted, a repeated day silently keeps only
  its first entry, an empty day is dropped) [live 2026-12-19]: it changes only through `editServerList`, the app
  never sends a repeated or empty day, and a schedule it can't send back whole is read-only (AdGuard plan §0.13 K1–K3).
- Counters (`queries`, `blocked`, `used`) are `Long`.

**Strings and resources**
- UI text only in `res/values/strings.xml`; translations come via Weblate. Use `…` not `...` (enforced by
  `StringResourceContractTest`); brand names `translatable="false"`; placeholders `%1$s`.
- NextDNS setting labels come from NextDNS's catalog (`Locales.getString(path…)`); AdGuard labels are our strings.

**Errors shown to users**
- From string resources, never raw exception text or server bodies. Say what happened and what the user can do
  (retry, sign in again, check the connection).

## 10. Testing practices

**What must have a unit test**
- Every pure rule, validation, mapper, parser and codec (stored data old → new included).
- **Every API call you add or change**, against `MockWebServer` (`okhttp3.mockwebserver`, as ADNS uses; not
  `mockwebserver3`). Where the behaviour depends on interceptors (key header, expiry, User-Agent), build the client
  with the same factory as `ApiClient` (extract one if needed) and pass `allowedHosts = setOf(server.hostName)`. Use
  `server.takeRequest(1, TimeUnit.SECONDS)`: a bare `takeRequest()` waits forever. Check the exact method, path, query and body sent; parsing of a success; and
  each failure shape: 4xx with `errors`, **HTTP 200 with `errors`** (NextDNS does this), malformed JSON, empty body,
  network failure (`server.shutdown()` or `SocketPolicy`), 401/403 expiry.
- Every security rule: the key-to-host allow-list, expiry only for the current credential, single-flight refresh.
- **Every bug fix starts with a test that fails because of the bug**, then the fix.

**How**
- Test first (`superpowers:test-driven-development`): write the test, run it, see it fail **for the right reason**,
  then write the code.
- JUnit 4; backtick names that state behaviour (`` `rejects rewrite names that are IP addresses` ``); one behaviour
  per test; arrange / act / assert.
- **Fakes, not mocks:** hand-written `private class FakeX : X` implementing the interface (ADNS:
  `FakeActivationStore`, `FakePermissionObserver`). No mocking library.
- **Suspend code:** `runTest { }`. ViewModels: put decisions in pure classes and test those (`OnboardingFlow`,
  `ProviderLoginFlow`). New ViewModels (plain `ViewModel` with injected fakes, §8) are tested with
  `Dispatchers.setMain(StandardTestDispatcher())` in `@Before`, `Dispatchers.resetMain()` in `@After`, and
  `advanceUntilIdle()` before asserting. ADNS's `AndroidViewModel`s can't be built in a JVM test (no Robolectric):
  don't try.
- **Fixtures:** JSON in `app/src/test/resources/<service>/`, copied from real responses with personal data replaced;
  note the source and date in the test.
- **A second account in a test needs another token:** the same token is the same account to the app, and the test then switches nothing (happened twice, 2026-12-30).
- **Deterministic:** no real network, no real clock, no `Thread.sleep`, no dependence on test order, no Android
  framework classes in JVM tests (use the adapters' interfaces).
- **Mutation check** for every important rule you add or touch: break it on purpose, see a test fail, restore. Write
  the result in the CHANGES entry ("making X return true failed `testY`").
- **Instrumented/Compose UI tests** (`app/src/androidTest`) are compiled by the gate but can't run here. Add them only
  for UI behaviour that unit tests can't reach, and mark them unverified.
- The test count only goes up. If a test is removed, the CHANGES entry says why.

## 11. Security rules

- **A credential goes only to its exact host.** `NextDnsApiKeyInterceptor` adds `X-Api-Key` only for `api.nextdns.io`
  / `ipv4.api.nextdns.io` and strips it otherwise; the AdGuard interceptor does the same for `api.adguard-dns.io`.
  Compare host names exactly, never with `contains`/`endsWith`.
- **Passwords** are used once to get a key or token, then dropped: never in prefs, logs, saved state or error text.
  NextDNS: cookie → API key. AdGuard: OAuth password grant → access + refresh token.
- **Storage:** keys/tokens via Tink AEAD with an Android-Keystore master key (`KeystoreAead`, `AccountRepository`), one entry per
  account; deleting an account deletes its entry and cached data.
- **Logs:** never keys, tokens, cookies, e-mail addresses, update tokens, or response bodies.
- **Expiry:** a 401, or a 403 whose `errors[].code` is `authRequired`, expires **that account** once, and only if the
  request's credential is still its current one (NextDNS: `AccountRepository.expireBlocking`, fed by the expiry
  interceptor with the tagged account and the key really sent; fixed 2026-11-28, ADNS deleted whatever key was
  current). Never retry in a loop.
- **Token refresh (AdGuard):** single-flight per account. Inside an OkHttp `Authenticator` (a blocking callback) use
  a per-account `synchronized`/`ReentrantLock`, never `runBlocking`; after taking the lock, re-read the stored token
  and, if another request already refreshed it, retry with that one. The refresh call uses a client without the auth
  interceptor/authenticator; `expires_in` is advisory. A 401 on a **private** path (`/api/…`) refreshes only when
  the stored token is past `expiresAtMillis` and never signs out by itself (AdGuard plan §0.7 C2). AdGuard clients
  are built only through `adGuardAccountClient`/`adGuardAuthClient` with the app's one `AdGuardRefreshLocks`. The AdGuard credential interceptor is added with
  `addNetworkInterceptor` (as `ApiClient` does for NextDNS), so the host is re-checked on every redirect.
- **Secrets in UI state:** password and key fields use `remember` or ViewModel state, never
  `rememberSaveable`/`SavedStateHandle` (both write to the saved-state Bundle); clear the password from the UI state
  after each attempt (ADNS keeps `state.password` in `ProviderLoginViewModel`).
- **Sign-in side effects:** each NextDNS password login creates a **new API key on the user's account**, and
  sign-out deletes it only on the phone. Say so in the sign-out text; never re-login automatically.
- **Exported components** (`MainActivity`, `BootReceiver`, tile service, Shizuku provider): review on every manifest
  change; `ManifestExportContractTest` pins the list, so a new one fails the gate until reviewed. No exported component
  acts on an intent action another app could send: ADNS's `MainActivity` toggled Private DNS for `….TOGGLE_ACTION` from
  any app; fixed 2026-12-01 (C10): the shortcut targets the non-exported `ShortcutToggleActivity`. The app lock gates
  the tile, `ShortcutToggleActivity` and `ToggleReceiver` too.
- **Device transfer:** for apps targeting Android 12+, "on devices from some device manufacturers"
  `allowBackup="false"` stops cloud backup but not device-to-device transfer [live 2026-11-28,
  https://developer.android.com/identity/data/autobackup]. Every secret file is in `CredentialFiles.ALL`
  (`data/CredentialFiles.kt`) and excluded in `data_extraction_rules.xml` (`<cloud-backup>` + `<device-transfer>`) and
  `backup_rules.xml` (Android ≤ 11); `BackupRulesContractTest` checks all three.
- **`PrivilegedService`** grants only `WRITE_SECURE_SETTINGS` and only to our own package: keep that check.

## 12. Verified facts and gotchas

Legend: **[src]** ADNS source at `v2.1.9` · **[live]** live docs/API, with date · **[run]** a command run here ·
**[old]** proven for the old app only, retest first · **[unverified]**.

- **NextDNS API** [live 2026-11-23]: base `https://api.nextdns.io`, header `X-Api-Key`; "in beta and subject to
  breaking changes without notice"; some user errors arrive as **HTTP 200 with `errors`**. `docs/API.md` §2.
- **NextDNS login** [src]: `POST /accounts/@login` → `{"requiresCode":true}` or 200 + `Set-Cookie`;
  `POST /account/apiKeys` with the cookie → `{key}`. Undocumented. Every `ApiClient` request carries a
  desktop-Chrome User-Agent (set on `baseClient`); login adds `Origin/Referer: https://my.nextdns.io`.
- **AdGuard DNS API** [live 2026-11-26, spec v1.17.4]: base `https://api.adguard-dns.io` (`/oapi/v1/…`, lists
  `/oapi/v2/…`); `Authorization: ApiKey …` or `Bearer …`; optional `X-Account-Id`. The reference and changelog web
  pages are JS shells: read `https://api.adguard-dns.io/swagger/openapi.json` and
  `https://adguard-dns.io/api/CHANGELOG.md`. [probe, no account]: missing/invalid auth → **401 with an empty body**;
  wrong password → 401 `{"error":"unauthorized","error_code":"bad_credentials",…}`; bad refresh token → 401
  `invalid_grant`; missing field → 400 `ErrorResponse` with `message: null`; password grant needs **no
  `client_id`**; `revoke_token` answers 200 even for a fake token. **[live 2026-11-28, owner's Starter account]:**
  free accounts may use the API; 2FA → 401 `2fa_required`, then `mfa_token` → 200; tokens last **7 days**; refresh
  keeps the refresh token and **kills the old access token at once**; errors come in three body shapes; DoT hostname
  `<id>.d.adguard-dns.com`; `Accept-Language` localises filter names; the same Bearer token works on the web
  dashboard's **private `/api/v1/`** (same host); an **API key** gets 401 there [live 2026-12-01]. The settings PUT is
  **partial** [live 2026-11-28, throwaway server]. Rate limits: still open. Deprecated v1
  lists are removed **January 2027**. Full catalog: `docs/API.md` §3; dashboard pages:
  `docs/adguard-dashboard-inventory.md`.
- **Current NextDNS profile** [src, changed 2026-12-01]: ADNS parsed it from the saved Private DNS hostname
  `enhanced_url` and wrote Private DNS when a profile was chosen. Now each account remembers the profile it
  configures; only "Use on this phone" (and setup) writes Private DNS (PROJECT.md §5.2).
- **Probe** [src]: `https://<12 random>-<profileId>.test.nextdns.io/` → JSON `status` `ok`/`mismatch`/`unconfigured`.
- **Favicons** [src]: NextDNS screens load icons from `favicons.nextdns.io`, sending every shown domain to NextDNS.
- **Upstream names to replace** [src]: `adb_grant_command` hard-codes `com.eyalm.adns`; update check
  `MainViewModel.kt:90` and `HomeScreen.kt:156` point at ADNS; full list in PROJECT.md §6 "Our identity".
- **Shortcuts may start non-exported activities** [live 2026-12-01,
  https://developer.android.com/reference/android/content/pm/ShortcutInfo.Builder#setIntent(android.content.Intent)]:
  "A shortcut can launch any intent that the publisher app has permission to launch. For example, a shortcut can
  launch an unexported activity within the publisher app."
- **App lock APIs** [old + review; check reference pages]: framework `BiometricPrompt` from API 28;
  `setDeviceCredentialAllowed` API 29; `setAllowedAuthenticators(BIOMETRIC_WEAK | DEVICE_CREDENTIAL)` API 30. API
  27–28 need `KeyguardManager.createConfirmDeviceCredentialIntent` or `androidx.biometric` (a new library: D9).
- **A cover hides only from eyes and touches** [old]: TalkBack and keyboard focus reach views under a lock cover. In
  Compose the lock screen **replaces** the content.
- **OkHttp network headers** [run 2026-11-28, OkHttp 5.4.0, `NextDnsClientsTest`]: an application interceptor sees
  a header that a *network* interceptor added only through `response.networkResponse?.request`; its own
  `chain.request()` never has it. (AdGuard's `Authenticator` can't use this, hence `CredentialStamp`.)
- **Signing** [run 2026-11-23, this app]: only apksigner **34** with `--v1-signing-enabled false` passes F-Droid's
  `apksigcopier compare` 1.1.1 (34 default, 36 v1-off, 36 default fail); it signs v2 + v3, verified for minSdk 27.
  `release.yml` pins exactly that. RELEASE.md §4.
- **Reproducible** [run 2026-11-23]: two fresh clones at different paths → identical unsigned APKs, both flavors.
- **foss has no update-check code** [run 2026-11-23]: R8 removes it (no GitHub URL in foss's dex; normal has it).
- **Parity with ADNS** [run 2026-11-23]: the unchanged import built here = ADNS's official v2.1.9 APK in all 436 app
  files (CLAUDE.md §6).
- **keytool** rejects `+` in a certificate name [old].
- **CI runners** [old]: `ubuntu-latest` = Ubuntu 26.04; Playwright 1.56.1 refuses it, so a future icon workflow
  (Playwright) must run on `ubuntu-24.04`; Gradle jobs are fine on `ubuntu-latest`.
- **Sandbox limits** [run 2026-11-23]: the GitHub REST API (`api.github.com`) answers 403 from the cloud sandbox
  (direct `github.com/.../releases/download/...` links work); installing `actionlint` via `go install` was blocked by
  the session's permission system. **[run 2026-12-13]:** the session's network settings refused
  `api.adguard-dns.io` and `adguard-dns.io` (proxy HTTP 403), so the AdGuard spec/changelog re-read (§9) and the D15
  label check could not run that day; whether this holds in every session is not known. The same day the session's
  network settings also refused `dl.google.com` (HTTP 403), so the Android SDK could not be installed and the gate
  could not run. Pure Kotlin files and their tests can still be checked without the SDK: compile them with the Kotlin
  compiler jars that ship in Gradle's `lib/` (plus `kotlinx-coroutines-core-jvm`, stubs for `R` and `@StringRes`, and a
  `runTest` stub) and run JUnit 4 from the same folder. That is a check, not the gate: Android files don't compile there.
  **[run 2026-12-15]:** all three hosts were reachable again (SDK present, gate ran; spec and changelog read), and the
  web dashboard could be read signed in with headless Chromium (`auth.adguardaccount.com` → `adguard-dns.io/en/dashboard/`,
  owner's permission, throwaway account): so the refusals depend on the session's settings. **[run 2026-12-17]:**
  `api.adguard-dns.io` and `adguard-dns.io` refused again (proxy 403); not worked around (AdGuard plan §0.9 G5).
  **[run 2026-12-18]:** both answered (spec v1.17.4 and changelog read; no change since 2026-12-15). **[run 2026-12-19]:** both answered, and the
  dashboard's sign-in is a two-step form (e-mail, Enter, then password). Revoke a session's token with
  `POST /oapi/v1/revoke_token?refresh_token=…` and check that the token gets 401 **before** deleting it (that day a
  wrong form answered 400 and the token was deleted unrevoked, AdGuard plan §0.13 K12). It answers **200 also for a token it doesn't know**: a newline at the
  end of the value was enough to revoke nothing [run 2026-12-23], and on 2026-12-26 it answered 502 while the script went on and deleted the token: the deletion belongs **behind** the check for 401. Later the same day both answered
  again, and the signed-in web dashboard (User rules page, owner's throwaway account) and its public bundle
  (`st2.adguardcdn.com`) could be read with headless Chromium (AdGuard plan §0.11).
- **Live checks put things back in a `finally`** and compare with a copy that is written once, before the first change: on 2026-12-24 a failed step left the throwaway account switched off for
  about a minute, and a second run had overwritten the copy.
- **AdGuard web dashboard strings** [run 2026-12-15]: the signed-in dashboard exposes its English string table as
  `window.LOCALES.en` (1,733 strings, as on 2026-11-28); new AdGuard labels take their wording from it (D15) with the
  key in a comment.
- **A wrapper must not have the name of the Retrofit function it wraps** [2026-12-26]: Kotlin prefers the member, so an extension `AdGuardApi.enableDohPassword(id)` is never called and the raw `Response` comes back. Name it differently (`turnDohPasswordOn`).
- **`***@` after two slashes inside a comment opens a second comment** [run 2026-12-28]: Kotlin's comments nest, and everything below the KDoc is gone. Say it in words.
- **On the emulator use the release APK** (signed with `~/.android/debug.keystore`): the debug build is so slow in software mode that typed characters get lost [run 2026-12-28].
- **After adding a function to an interface, compile once with `--rerun`** [run 2026-12-25]: Gradle's incremental build missed an implementation in another file; 519 tests ran green on code that didn't compile from scratch.
- **A surviving mutation isn't proof that a line is useless** [2026-12-24]: twice the test was missing, not the need. Look for the sequence in which the line matters (a change **during** another one) before removing it.
- **Seeing a screen without a phone** [run 2026-12-23]: copy the project into the scratchpad, add there (never in the
  repository) Robolectric 4.16 and Roborazzi 1.50.0 as test libraries, `isIncludeAndroidResources`, the system properties
  `roborazzi.test.record=true` and `robolectric.dependency.repo.url=https://maven-central.storage-download.googleapis.com/maven2`, and
  render the `…Content` composables with `captureRoboImage` (`@GraphicsMode(NATIVE)`, SDK 34). `createComposeRule` runs taps,
  scrolling and rotation. An endless animation (a spinner) or a dialog with a text field hangs the capture
  (taps with a text field in a dialog: call the semantics actions directly, 8.4 plan "Built"; for an endless animation `mainClock.autoAdvance = false` and `advanceTimeBy`; for the rest `Robolectric.buildActivity`, `idleFor` in small steps, `captureScreenRoboImage`); it draws a dialog over a sheet in the wrong order. It found five problems in the Logs tab.
- **A dialog is measured twice per layout** [run 2026-12-26, Robolectric]: first 320 dp wide, then with the window's real width. Whatever stores a measured size as state (Material's text field label) can loop for ever; `sameWidthInEveryPass` in `BaseDialog.kt` prevents it, so build dialogs on `BaseDialog`. Real phones do the same [src Android 14, `DecorView.onMeasure`: the theme's minimum width]. A walk or test that "hangs" on a dialog may be this, not the tool.
- **`AnimatedVisibility` that only slides or fades keeps its full height until its last frame** [run 2026-12-31]: what is measured from it (a `Scaffold`'s padding) then changes in one step. For lists under the tab bar `steadyTabPadding` takes care of it; look for the same wherever a bar comes and goes.
- **Watching a movement on the JVM** [run 2026-12-31]: `mainClock.autoAdvance = false`, `advanceTimeByFrame()`, and print a node's place in every frame. That showed the jump in the tabs' lists in one line. With an endless animation or a frame loop on the page `waitForIdle` only returns with `autoAdvance = false`.
- **Android's stretch at the end of a list** [src AOSP `EdgeEffect`, 2026-12-31]: a spring of 24.7 rad/s, back after about 250 ms, not adjustable. Compose lets the app give its own (`LocalOverscrollFactory`); `null` there means none.
- **Material's list item decides what TalkBack says** [src material3 1.5.0-alpha16]: with `selected` it is a radio button, with `checked` a checkbox, with neither a plain row. They look the same, so only a semantics test shows a wrong one: test every kind of row that uses a shared component, not one.
- **NextDNS's lists are public** [live 2026-12-26]: blocklists, native trackers, services, categories, TLDs and tracker information answer without a key; compare them with the bundled texts (D6) when either changes.
- **An emulator without KVM** [run 2026-12-28]: Android 11 starts in 5 to 6 minutes in software mode (`docs/emulator.md`). The first run found in minutes what 1,748 JVM tests can't show, for there Android's own setting is a fake: a lasting sentence ("This phone uses this device") drawn from the saved choice, not from Private DNS.
- **"Can't be tried here" is a claim too** [2026-12-31]: it needs the attempt and a label. "AdGuard links only home addresses" came from a help page, stood in the plan for two days and put a wanted slice last; tried, it worked.
- **An answer on port 53 proves nothing here** [run 2026-12-31]: the sandbox answers it itself (`198.51.100.7`, where no server is, answered too). Check DNS over HTTPS.
- **Not verifiable here:** what only a real phone has (names resolved over DNS-over-TLS, a manufacturer's Android, speed, battery); Shizuku, tile, notifications and Wi-Fi rules weren't tried on the emulator yet. Live API calls need the owner's credentials (D18): never ask for them in chat.

## 13. Where to find what

| Need | Go to |
|---|---|
| State, open tasks, start prompt | `handoff.md` |
| Architecture, file map, how features work, how to change things, roadmap | `PROJECT.md` |
| Every endpoint of both services, auth flows, concept mapping | `docs/API.md` |
| What each AdGuard web-dashboard page shows (parity reference) | `docs/adguard-dashboard-inventory.md` |
| Build from source, troubleshooting | `BUILDING.md` |
| Run the app on Android in a cloud session | `docs/emulator.md` |
| Signing, GitHub release, IzzyOnDroid / F-Droid | `RELEASE.md` |
| Each change, how verified, what to test on a phone | `CHANGES.md` |
| Licence and attribution | `LICENSE` (GPL-3.0), `NOTICE` (ADNS, MIT) |
| Why each old doc was kept or dropped | `docs/doc-audit-2026-11-23.md` |
| Plans | `docs/superpowers/plans/` (AdGuard: `2026-11-26-adguard-dns-integration.md`) |

## 14. Decisions

| # | Decision | Status |
|---|---|---|
| D1 | Name / repository / id | **DNS Hub** (working name), `UpperPanda1/dns-hub`, `org.rafee_m.dnshub` proposed (owner, 2026-11-23) |
| D2 | Licence | **GPL-3.0-only**; ADNS's MIT notice kept in `NOTICE` (owner, 2026-11-23) |
| D3 | Relation to ADNS | **Separate app:** own package and id, ADNS's history kept as the base (owner, 2026-11-23), no upstream syncing; fixes ported by hand when useful (owner, 2026-11-23) |
| D4 | UI | **Keep ADNS's UI**, small own touches during implementation (owner, 2026-11-23) |
| D5 | Keep ADNS's Private DNS client (Shizuku/ADB, Wi-Fi rules, tile, notifications) | open (recommended: keep) |
| D6 | NextDNS string catalog: `app/src/main/assets/locales/nextdns/*.json`, 42 files, 2.4 MB: NextDNS's own dashboard texts (setting names and descriptions in 42 languages), read through `Locales.getString(…)` (164 uses) | open: keep for now; licence unknown, so ask NextDNS or replace with our own strings before the F-Droid submission (roadmap plan, Phase 1) |
| D7 | Distribution | **GitHub and F-Droid first, reproducible builds** (owner, 2026-11-23) |
| D8 | minSdk | **27** (owner, 2026-11-23) |
| D9 | App lock on API 27–28 | open (decide when the lock is built) |
| D10 | Order of several accounts vs AdGuard | **A**: account foundation (AdGuard plan Slice 3) before AdGuard UI (owner, 2026-11-28) |
| D11 | AdGuard sign-in methods | **API key + password (+2FA)** via the official OAuth endpoint; no website login (owner, 2026-11-28) |
| D12 | Signature UI touches (Home "Connected" card and status headline, service shapes, usage bars) | **as AdGuard plan §2.7** (owner, 2026-11-28); the headline only changes when AdGuard is known to block nothing (owner, 2026-12-24, H2); **no context chip and no account sheet** (owner, 2026-12-01, §0.7 C4): accounts of both services are switched in Settings → Change Account, built from the existing native Material 3 components. **Changed by D24** |
| D13 | AdGuard web-service icons | **letter badge** first, SVG path parsing later (owner, 2026-11-28) |
| D14 | AdGuard scope | **parity with the web dashboard** (owner, 2026-11-28; plan §0.3) |
| D15 | AdGuard strings | **AdGuard's own dashboard wording** (owner, 2026-11-28); licence checked before release, like D6 |
| D17 | AdGuard logins with several reachable accounts (`X-Account-Id`, team accounts) | **one DNS Hub account per AdGuard login**, using the login's own account; team accounts later (owner, 2026-12-01, AdGuard plan §0.7 C3) |
| D18 | Live checks against the owner's AdGuard account | **allowed** for API implementation checks (owner, 2026-12-01; the owner will change the password later). The credentials are **never written** to the repository, a file, a log, a commit or a CHANGES entry; a session gets them only from the owner in that session (secure credential form preferred: an AdGuard **API key** for `api.adguard-dns.io`, header `Authorization`, prefix `ApiKey`; or what the owner pastes). Reads freely; writes only on a throwaway server/device that the session creates and deletes again (as Slice 0); never touch the owner's real servers, devices or settings. Tokens obtained live only in the session's scratchpad and are revoked (`revoke_token`) at the end. **Throwaway account (owner, 2026-12-24): use it freely**, writes included; still put back what the owner's phone uses, and still write its credentials nowhere |
| D16 | AdGuard private dashboard API | **official API first; private only where the official one lacks parity** (owner, 2026-11-28; risk accepted) |
| D19 | How "Use on this phone" stores an AdGuard device's hostname | **A′, own slot** (owner, 2026-12-13): unlisted enhanced provider `adguard_account`; each account provider keeps its own saved hostname (NextDNS `enhanced_url`, another provider `x` `enhanced_url.x`), so the NextDNS and custom hostnames are never overwritten. AdGuard plan §0.8 E1, plan `2026-12-13-adguard-devices-and-phone-use.md` Tasks 1–2 |
| D20 | Next slice after Slice 7 part 2 | **Slice 8 (settings, split 8.1–8.9) before Slice 6 (Home)** (owner, 2026-12-17; AdGuard plan §0.9 G2), so the server-settings write path is built once and Home reuses it |
| D21 | A first AdGuard milestone before full parity (D14) | **M1** (owner, 2026-12-17; AdGuard plan §0.9 G8) = Slice 8.1–8.7, 10 (Logs), 6 (Home), 11; then phone run, merge to `main`, test release. **Changed 2026-12-23:** Stats (9a) is in, Access, server group and Advanced come after; M1 is a **checkpoint** (phone run, merge), not a release (D22) |
| D22 | What must be done before the release | **every AdGuard page**, as close to 1:1 with the web dashboard as possible, fast and efficient, and easier to use than the dashboard (owner, 2026-12-23). Order, limits, rules for every slice and performance targets: AdGuard plan §0.15 |
| D23 | How parity is reached | **complete 1:1 parity, through the official API or the call the web dashboard makes** (owner, 2026-12-23). Refines D16: where the official answer has less than the page shows, the private call is the source for e-mail/password sign-ins from the first version of a screen, the official one for API keys and as fallback. Every operation has a place: inventory §7. Not built: payment, adverts, survey, contract, website theme and language |
| D24 | Changing accounts, their order, movement | An **arrow with the list of accounts** on Home (beside "AdGuard DNS"; a row of its own for NextDNS) and beside the title of NextDNS Settings; none with a single account. **Order:** A to Z, Z to A, or custom by dragging, new accounts at the bottom. **Reduce animations** in Appearance stops all movement of the app's own (owner, 2026-12-31; plan `2026-12-31-feel-and-account-switcher.md`) |

## 15. TODO

- [x] ADNS analysed; old docs audited; docs written, revised and adversarially reviewed (2026-11-23).
- [x] Repository with ADNS's history; licence; docs + `LICENSE` + `NOTICE` (2026-11-23).
- [x] Bootstrap plan, Tasks 1–7 (2026-11-23): ADNS-only files removed, sandbox + first gate, rename, CI, lint gate,
      identity, release workflow. Gate green: 228 tests per flavor.
- [ ] Roadmap plan `docs/superpowers/plans/2026-11-23-roadmap-after-bootstrap.md`:
  - [ ] Phase 1 release readiness (first CI run, dry run, key, D6, F-Droid recipe).
  - [ ] Phase 2 fixes found in review.
  - [ ] Phase 3 several accounts: NextDNS **built 2026-11-28** (plan `docs/superpowers/plans/2026-11-28-several-accounts.md`,
        Tasks 1–5); AdGuard accounts get their sign-in screens in AdGuard plan Slice 7. Phone test pending.
  - [ ] Phase 4 AdGuard DNS: plan `docs/superpowers/plans/2026-11-26-adguard-dns-integration.md`. What is done, what is next and the complete order are **only** in
        its **§0.17** and in handoff §1 and §3; don't copy them here (2026-12-24, W7). D22: every AdGuard page before the release.
  - [ ] Phase 5 app lock.
