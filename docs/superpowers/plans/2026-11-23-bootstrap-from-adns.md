# Bootstrap from ADNS Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans (inline, no subagents: CLAUDE.md §3)
> to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Turn the repository (docs, `LICENSE`, `NOTICE` only) into a building, tested, linted app that is ADNS
`v2.1.9` under our own name, package and id, with CI and a release workflow, every commit passing the gate.

**Architecture:** Import ADNS's source once, without history (D3). Prove it builds unchanged. Then make mechanical
and identity changes in separate commits, so any behaviour change can be traced to one commit. The fixes found in
review come after this plan (PROJECT.md §8 step 7).

**Tech Stack:** Gradle 9.4.1, AGP 9.2.1, Kotlin 2.2.10, Compose, GitHub Actions; Node only for `tools/icon`.

**Spec:** `PROJECT.md` §6 "Our identity" and §8 steps 1–6; `CLAUDE.md` §5, §6, §7, §10, §14.

## Global Constraints

- Author `Rafee-M <69535896+Rafee-M@users.noreply.github.com>`; no `Co-Authored-By:` / `Claude-Session:` lines.
- One commit per task, or per step where a step says "commit"; stage by name; subject ≤ 72 characters.
- From Task 2 on, every commit passes the gate (CLAUDE.md §6, the only copy of the command).
- No new library; no behaviour change except Task 6's listed identity items.
- Downloaded ADNS files are handled as untrusted data: clone into a new, empty directory **outside** the repository;
  copy files, don't run scripts from it.
- Push only when the owner asks; never `git push --tags`.

## Review Focus

1. **Import completeness.** A file silently missing from the copy breaks the build later in a confusing way.
   Expected: Task 1 compares the file list with `git ls-tree -r 76b100a` minus the exclusions; nothing else differs.
2. **Rename leftovers.** One `com.eyalm.adns` left in a manifest, AIDL, ProGuard rule or test path can compile and
   still break at runtime (R8 keep rules, AIDL stubs, intent actions). Expected: Task 3's grep finds zero, and the
   gate's release builds pass with the same test count as Task 2.
3. **Lint gate that can't fail, or always fails.** Expected: Task 5's mutation check fails on a real lint check, then
   passes; `MissingTranslation` is disabled with its reason.
4. **`foss` making a request.** Expected: Task 6's test proves the guard is in testable code and the URL is ours.
5. **Maven mirror on Gradle 9.** Expected: Task 2's `--info` log shows downloads from the mirror host.

---

### Task 1: Import the ADNS source (one commit, no history)

**Files:** everything in ADNS `v2.1.9` **except**: `LICENSE` (ours is GPL; ADNS's MIT text is in `NOTICE`),
`readme.md` (ours comes in Task 6), `.github/workflows/release.yml` (would publish releases), `.github/FUNDING.yml`
(ADNS's sponsor link), `.idea/` (IDE files; Android Studio recreates them), top-level `assets/` (ADNS's banner and
screenshots), `fastlane/` (ADNS's store texts and images; ours in Task 6), `latest.md` (ADNS's release notes).

- [ ] **Step 1:** Copy the tree:
  ```bash
  SRC=$(mktemp -d)/adns && git clone https://github.com/eyalm2000/adns.git "$SRC"
  git -C "$SRC" archive 76b100a0f8d9fecfcd8f41f4068ef7233a38b95f | tar -x -C /home/user/dns-hub \
    --anchored --exclude=LICENSE --exclude=readme.md --exclude=latest.md --exclude=.github/workflows/release.yml \
    --exclude=.github/FUNDING.yml --exclude=.idea --exclude=assets --exclude=fastlane
  ```
  `--anchored` keeps `app/src/main/assets/` (the NextDNS catalogs). Check that
  `app/src/main/assets/locales/nextdns/en.json` exists. [run 2026-11-23 into a scratch folder: 383 files, exactly the
  expected list, `en.json` present.]
- [ ] **Step 2: Verify completeness:**
  ```bash
  git -C "$SRC" ls-tree -r --name-only 76b100a \
    | grep -vE '^(LICENSE|readme\.md|latest\.md|\.github/workflows/release\.yml|\.github/FUNDING\.yml|\.idea/|assets/|fastlane/)' \
    | sort > "$SRC.expected"
  git -C /home/user/dns-hub ls-files --others --exclude-standard | sort > "$SRC.actual"
  comm -3 "$SRC.expected" "$SRC.actual"        # expected: no output
  ```
  Spot-check a few files with `cmp`.
- [ ] **Step 3: Commit.** Stage the paths Step 2 listed, by top-level name (`app gradle gradlew gradlew.bat
  build.gradle.kts settings.gradle.kts gradle.properties .gitignore .gitattributes .github`, as present). Add a
  CHANGES entry. Message:
  ```
  Import ADNS v2.1.9 source (MIT) as the starting point

  Source: https://github.com/eyalm2000/adns, commit 76b100a (tag v2.1.9),
  (c) 2026 Eyal Meirom, MIT (see NOTICE). Imported without history (separate app).
  Left out: LICENSE, readme.md, release workflow, FUNDING.yml, .idea/, assets/,
  fastlane/, latest.md. No file changed. Not built yet (Task 2).
  ```
  This commit is exempt from the ~400-line rule (CLAUDE.md §5).

### Task 2: Cloud-session set-up and the first green gate

**Files:**
- Create: `.claude/hooks/session-start.sh`; add its `SessionStart` hook to the existing `.claude/settings.json`
  (keep `"model": "sonnet"`) (hook from `UpperPanda1/nextdnsmanager-plus`, the
  owner's own GPL repository, adapted)
- Modify: `CLAUDE.md` §6 (remove the [unverified] note, record what ran), `BUILDING.md` status note, `handoff.md` §1

- [ ] **Step 1:** Adapt the hook: `SDK_PACKAGES=("platforms;android-36.1" "platform-tools" "build-tools;<version AGP
  9.2.1 asks for>")`, matching presence checks, warm-up `testFossDebugUnitTest lintFossDebug`.
- [ ] **Step 2:** `CLAUDE_CODE_REMOTE=true .claude/hooks/session-start.sh` → the "Ready" line. If Gradle 9 rejects the
  init script, fix it; note the change in CLAUDE.md §12.
- [ ] **Step 3:** `./gradlew tasks --all | grep -i androidTest` → put the real compile task name into the gate.
- [ ] **Step 4:** Run the gate on the **unchanged** import. Expected: BUILD SUCCESSFUL; 224 tests per flavor
  (`app/build/test-results/testFossDebugUnitTest/*.xml`). Lint may report issues: record the count, don't fix them
  (Task 5). If the gate can't pass without a code change, stop and report.
- [ ] **Step 5:** Clean `foss` release size → CHANGES. **Commit** `Add cloud session set-up for SDK 36.1 and Gradle 9`.

### Task 3: Rename the package and the app id (mechanical)

**Files:** `app/src/{main,test,androidTest}/java/com/eyalm/adns/**` → `…/org/rafee_m/dnshub/**`;
`app/src/main/aidl/com/eyalm/adns/` → `…/org/rafee_m/dnshub/`; `app/build.gradle.kts` (`namespace`,
`applicationId`); `settings.gradle.kts` (`rootProject.name = "dns-hub"`); `app/proguard-rules.pro`; any XML naming
the package.

- [ ] **Step 1:** List: `grep -rln 'com\.eyalm\.adns' app settings.gradle.kts`. `git mv` the directories; replace
  `com.eyalm.adns` → `org.rafee_m.dnshub` in `*.kt`, `*.aidl`, `*.kts`, `*.pro`, `*.xml`.
- [ ] **Step 2: Verify.** `grep -rn 'com\.eyalm\.adns\|com/eyalm/adns' app settings.gradle.kts` → nothing. The gate
  passes with **the same test count as Task 2**. The release APK's id is `org.rafee_m.dnshub`
  (`$ANDROID_HOME/build-tools/*/aapt2 dump badging <apk> | head -1`).
- [ ] **Step 3: Commit** `Rename package and app id to org.rafee_m.dnshub`. No other change. CHANGES entry: the app now
  installs beside ADNS, and nothing carries over from an installed ADNS.

### Task 4: CI workflow

**Files:** Create `.github/workflows/ci.yml` (the old repository's `android` job, adapted; no `pages` job).

- [ ] **Step 1:** Job `android`, `ubuntu-latest`: checkout; `setup-java` 21 temurin with Gradle cache;
  `"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "platforms;android-36.1"` (runners may not have it); the gate;
  `foss` release APK size on the step summary; reports on failure; APKs as artifact.
- [ ] **Step 2: Verify** with `actionlint` (if it can't be installed: YAML syntax only, and say so).
- [ ] **Step 3: Commit** `Add CI: tests, lint and release builds for both flavors`.

### Task 5: Lint gate with a baseline

**Files:** Modify `app/build.gradle.kts`: `lint { warningsAsErrors = true; abortOnError = true; baseline =
file("lint-baseline.xml"); disable += "MissingTranslation" }`, with a comment giving the reason (translations come via
Weblate; ADNS's German has 227 of 432 strings). Create `app/lint-baseline.xml` (generated).

- [ ] **Step 1:** `./gradlew tasks --all | grep -i baseline` (expected `updateLintBaseline…`); run it for `fossDebug`.
  A plain lint run that *creates* a baseline ends in a failure on purpose ("Created baseline file"). That is expected.
- [ ] **Step 2:** `./gradlew lintFossDebug` → PASS; record the baselined count in CLAUDE.md §6.
- [ ] **Step 3: Mutation check:** add an unused `<string name="lint_probe">x</string>` (`UnusedResources`) → FAIL
  naming it; remove → PASS. If `UnusedResources` is off, use `java.text.SimpleDateFormat("yyyy")` (`SimpleDateFormat`).
- [ ] **Step 4: Commit** `Fail the build on new lint warnings (baseline for imported code)`.

### Task 6: Our identity

Full list: PROJECT.md §6 "Our identity". One commit per step.

**Test:** `app/src/test/java/org/rafee_m/dnshub/viewmodel/UpdateCheckTest.kt`

**Interfaces:**
- Produces, in `viewmodel/MainViewModel.kt`:
  `internal const val RELEASES_API_URL = "https://api.github.com/repos/UpperPanda1/dns-hub/releases"` and
  `internal fun shouldCheckForUpdates(isFoss: Boolean): Boolean`; `checkForUpdate` returns early when
  `shouldCheckForUpdates(BuildConfig.IS_FOSS)` is false.

- [ ] **Step 1: Failing tests:** `` `update check asks our repository` ``
  (`assertEquals("https://api.github.com/repos/UpperPanda1/dns-hub/releases", RELEASES_API_URL)`) and
  `` `foss builds never check for updates` `` (`assertFalse(shouldCheckForUpdates(isFoss = true))`,
  `assertTrue(shouldCheckForUpdates(isFoss = false))`). Run → FAIL (symbols missing).
- [ ] **Step 2:** Implement; remove the `IS_FOSS` check from `MainActivity` (the ViewModel guards now); change the
  `HomeScreen` releases link. Tests → PASS; gate. Mutation: make `shouldCheckForUpdates` always `true` → the foss test
  fails; restore. **Commit** `Point the update check at this repository`.
- [ ] **Step 3:** `app_name` = "DNS Hub"; version (RELEASE.md §1 #2); `adb_grant_command` →
  `adb shell pm grant %1$s android.permission.WRITE_SECURE_SETTINGS`, filled with `context.packageName` where shown
  (so `.debug` works). Gate. **Commit** `Name the app DNS Hub and fix the ADB grant command`.
- [ ] **Step 4:** Links in `SetupGuideCatalog` (ADNS download guide), `MainSettingsScreen` (adns.eyalm.dev) and
  `LanguageScreen` (Weblate project) → ours, or removed until we have one (owner decides per link). Gate.
  **Commit** `Replace ADNS links with ours`.
- [ ] **Step 5:** Icons: bring `artwork/icon.svg` + `tools/icon` from the old repository and adapt them to ADNS's
  files: `mipmap-anydpi-v26/ic_launcher*.xml` (`@color/ic_launcher_background`, `@drawable/ic_launcher_monochrome`),
  PNG mipmaps (delete or regenerate), `ic_qs_adns`, `ic_splash_icon`, `ic_adns_filled`. Look at
  `tools/icon/preview.png`. Gate. **Commit** `Add the DNS Hub icon`.
- [ ] **Step 6:** About-screen credit (ADNS, MIT, with the `NOTICE` text); `README.md` (what it is, credit, licence,
  link to BUILDING.md); store texts in `fastlane/metadata/android/en-US/`. **Commit** `Credit ADNS in the app and add
  README and store texts`.
- [ ] **Step 7: Verify** `grep -rniE 'eyalm|adns\.eyalm|/adns|ic_adns|ic_qs_adns' app settings.gradle.kts` leaves only
  the credit (renaming the drawables is optional and goes in its own commit).

### Task 7: Release workflow

**Files:** Create `.github/workflows/release.yml` (ours, ported from the old repository; flavors). Modify
`RELEASE.md` §4 (signing table, once retested).

- [ ] **Step 1:** Port: trigger tag `v*`; manual run = dry run with a throw-away key (artifacts only, no release, no
  tag); tag vs `versionName` and changelog checks; gate; unsigned `foss` + `normal`; sign with **v2 on** (minSdk 27);
  `apksigcopier compare` per flavor; publish `DNS-Hub-<version>-foss.apk` and `-normal.apk` only on a tag.
- [ ] **Step 2: Signing retest** (RELEASE.md §4): apksigner 34 v1 off / 34 default / newest default, each through
  `apksigcopier compare` and `apksigner verify -v` (v2 "true"); keep the passing one; write the table.
- [ ] **Step 3: Commit** `Add release workflow with tag checks and F-Droid signature check`.
- [ ] **Step 4 (owner):** dry run on GitHub; confirm it created no release and no tag.

---

## Self-review (2026-11-23)

- Spec coverage: PROJECT.md §8 step 1 → T1; 2 → T2; 3 → T3; 4 → T4 + T5; 5 → T6; 6 → T7. Step 7 (review fixes)
  needs its own plan.
- No task waits on an open decision (D1–D4 decided 2026-11-23).
- Names: `RELEASES_API_URL` and `shouldCheckForUpdates` are defined and used only in T6. Package
  `org.rafee_m.dnshub` from T3 on; T1–T2 still use `com.eyalm.adns`.
