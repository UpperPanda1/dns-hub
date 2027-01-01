# Roadmap after the bootstrap — plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans (inline, no subagents: CLAUDE.md §3).
> Phases 1–2 are ready to execute task by task. Phases 3–5 are features: each starts with
> `superpowers:brainstorming` and gets its own detailed plan file before any code (CLAUDE.md §4).

**Goal:** From the bootstrapped app (2026-11-23: ADNS v2.1.9 as DNS Hub, gate green, release workflow ready) to a
first public release on GitHub and F-Droid, then the features that make DNS Hub its own: several accounts, AdGuard
DNS, app lock.

**Architecture:** Keep ADNS's layering (CLAUDE.md §8). Fixes and features add pure, unit-tested rules and keep
Android at the edges. Every step is a commit that passes the gate.

**Tech Stack:** as CLAUDE.md §7 (no new library without the owner's yes).

**Spec:** `PROJECT.md` §5.3 (several accounts), §5.4 (AdGuard), §5.11 (app lock), §8 (roadmap); `CLAUDE.md` §11
(security rules these fixes implement); `RELEASE.md` §1 and §5 (release and F-Droid); `docs/API.md` §3 (AdGuard).

## Global Constraints

- Author Rafee-M, no co-author lines; one commit per fix/feature with its CHANGES entry (CLAUDE.md §5).
- Tests first; every fixed bug starts with a failing test (CLAUDE.md §10). Mutation-check each security rule.
- `minSdk 27`; GPL-3.0; ADNS's UI is the standard (D4); no WebView; no analytics.
- Push only when the owner asks; never `git push --tags`.

## Review Focus

1. **Shortcut toggle after the fix:** the launcher shortcut must still toggle Private DNS exactly once per tap, and
   another app must not be able to toggle it. Expected: unit test of the decision function; phone check in the CHANGES list.
2. **Expiry with a stale key:** a 401 answering a request sent with an old key must not delete a newer key. Expected:
   a MockWebServer test with two keys.
3. **Update check with odd answers:** empty body, `[]`, a tag like `nightly`, an older version. Expected: no crash, no
   dialog except for a genuinely newer version.
4. **Device transfer rules:** the excludes must name the files the code really writes (`secure_prefs`,
   `tink_prefs_internal`). Expected: a test reads the XML and the names in `TokenManager`.
5. **F-Droid build server:** Gradle 9.4.1 / AGP 9.2.1 / SDK 36.1 may be newer than it offers. Expected: `fdroid build`
   run locally before the merge request.

---

## Phase 1 — Release readiness (GitHub + F-Droid, D7)

### Task 1.1: First CI run on GitHub (session, after the owner says "push")
- [ ] Push `main`; read the `CI` run (GitHub Actions) until it finishes. Expected: green, both APKs as artifacts,
  sizes on the summary. If red: read the log, fix in its own commit, push again only when asked.
- [ ] Record the result (run number, duration) in `handoff.md` §1.

### Task 1.2: Release dry run with the test key (owner or session)
*2026-12-27: never done, `release.yml` has 0 runs. Needs nothing any more, it is on `main`: row R2 of the AdGuard plan's order (§0.17).*
- [ ] Actions → Release → Run workflow → key `test`. Expected: both APKs signed, "apksigcopier compare (foss/normal):
  passed" on the summary, **no release and no tag created**. Compare the summary's unsigned SHA-256s with a local
  build of the same commit (from a normal clone): they must match (reproducibility across machines).

### Task 1.3: Release key (owner)
- [ ] Create the key and the four secrets (RELEASE.md §3); run the dry run with key `real`; copy the fingerprint into
  the F-Droid recipe draft (RELEASE.md §5).

### Task 1.4: NextDNS string catalog (owner decision D6)
- [ ] Option A: ask NextDNS for permission to ship their dashboard strings (record the answer in CLAUDE.md §14).
  Option B: replace the `Locales` lookups with our own `strings.xml` entries (needs its own plan: 164
  `Locales.getString` uses; the catalog also supplies 42 languages, which we would lose until Weblate fills them).
  Decide before the F-Droid merge request.

### Task 1.5: Final name and screenshots (owner)
- [ ] Final app name (the applicationId `org.rafee_m.dnshub` can stay); if the name changes: `app_name`, every
  "DNS Hub" string, README, store texts, NOTICE, the default NextDNS device name (one commit).
- [ ] Phone screenshots → `fastlane/metadata/android/en-US/images/phoneScreenshots/1.png …`.

### Task 1.6: Tag v0.1.0 and submit to F-Droid
- [ ] Tag `v0.1.0` on a clean, green commit; push that tag by name; the Release workflow publishes both APKs.
- [ ] Fork `gitlab.com/fdroid/fdroiddata`, add `metadata/org.rafee_m.dnshub.yml` (draft in RELEASE.md §5), run
  `fdroid readmeta`, `rewritemeta`, `lint`, `build`, `scanner` locally; fix what they report; open the merge request.

## Phase 2 — Fixes found in review (one commit each, tests first)

### Task 2.1: Shortcut toggle only from our own shortcut, once — done 2026-12-01 (CHANGES; fact check: shortcuts may start non-exported activities)
**Why:** `MainActivity` is exported (launcher) and toggles Private DNS for the action `org.rafee_m.dnshub.TOGGLE_ACTION`
from **any** app, and again on recreation (`handleShortcutIntent` in `onCreate` without a `savedInstanceState` check).
**Files:** `MainActivity.kt`; new `ShortcutToggleActivity.kt` (not exported, no UI: toggles via `DnsRepository`, then
finishes); `AndroidManifest.xml`; `data/DnsRepository.kt` (`updateShortcuts`: the shortcut's intent targets the new
activity). Test: `app/src/test/java/org/rafee_m/dnshub/ShortcutToggleTest.kt`.
**Interfaces:** `internal fun shouldToggleFromIntent(action: String?, restoredFromState: Boolean): Boolean` (true only
for our action and a fresh start).
- [ ] **First, a fact check:** read the Android reference for `ShortcutInfo.Builder.setIntent` /
  `ShortcutManager`. Can a dynamic shortcut start a **non-exported** activity? Record the answer with a link in
  CLAUDE.md §12. If not: keep `MainActivity` as the target and add a per-install random token as an intent extra
  (stored in prefs, compared in the decision function) instead of the new activity.
- [ ] Failing tests: `` `toggles once for our action on a fresh start` ``, `` `ignores the action after recreation` ``,
  `` `ignores other actions` ``. Then implement; gate; mutation (drop the `restoredFromState` check → a test fails).
- [ ] Phone list: tapping the shortcut toggles once; rotating afterwards doesn't toggle again.

### Task 2.2: Expiry only for the credential that failed — done 2026-11-28 (several-accounts plan, Task 3)
**Why:** a late 401 from a request sent with an old key deletes a newly saved key (`NextDnsSessionManager.unauthorized`
destroys whatever key is current).
**Files:** `data/nextdns/api/NextDnsSessionExpiryInterceptor.kt`, `data/nextdns/auth/NextDnsSessionManager.kt`. Test:
extend `NextDnsSessionExpiryInterceptorTest`.
**Interfaces:** `onUnauthorized: (credentialUsed: String?) -> Unit`; `NextDnsSessionManager.unauthorized(credentialUsed:
String?)`; `internal fun shouldExpire(credentialUsed: String?, current: String?): Boolean` (true only if both are non-null
and equal).
- [ ] Note: the expiry interceptor is an *application* interceptor and the key is added later by a *network*
  interceptor, so read the key that was really sent from `response.networkResponse?.request?.header("X-Api-Key")`.
- [ ] Failing test: `` `401 for an old key does not expire the current key` `` (MockWebServer, two keys). Implement; gate;
  mutation (make `shouldExpire` return true → the test fails).

### Task 2.3: Keep encrypted credentials out of device transfer — done 2026-11-28 (several-accounts plan, Task 1)
**Why:** for apps targeting Android 12+, `allowBackup="false"` doesn't stop device-to-device transfer; the encrypted
prefs would arrive without their Keystore key.
**Files:** `res/xml/data_extraction_rules.xml` (`<device-transfer>` and `<cloud-backup>` excludes for `sharedpref`
`secure_prefs.xml` and `tink_prefs_internal.xml`), `res/xml/backup_rules.xml` (same, for older Android). Test:
`app/src/test/java/org/rafee_m/dnshub/data/BackupRulesContractTest.kt` (reads both XML files; asserts both pref files
are excluded). `TokenManager` uses the names as literals today (`"secure_prefs"`, `"tink_prefs_internal"`): move them
into `internal const val`s first, so the test and the code share one source.
- [ ] First read Android's current "Back up user data" / data extraction rules documentation; record the rule with its
  link in CLAUDE.md §12 (replacing "[Android docs per review]").
- [ ] Failing test, then the XML; gate. Phone list: transfer to a new phone → the app asks to sign in again, no crash.

### Task 2.4: Update check that only reports newer versions and never crashes
**Done 2026-12-25** (`newerReleaseVersion`).
**Why:** any release tag different from ours counts as an update; a `null` body (`JSONArray(null)`) or an empty
`tag_name` crashes the coroutine.
**Files:** `viewmodel/MainViewModel.kt`. Test: extend `UpdateCheckTest`.
**Interfaces:** `internal fun newerReleaseVersion(current: String, releasesJson: String?): String?` (the newest release
tag without the leading `v` if it's numerically greater than `current`, otherwise `null`; ignores drafts/pre-releases
and tags that aren't `x.y.z`).
- [ ] Failing tests: `null`, `""`, `[]`, `[{"tag_name":""}]`, `[{"tag_name":"nightly"}]`, older `v0.0.9`, equal `v0.1.0`,
  newer `v0.2.0` → `"0.2.0"`, `v0.10.0` vs `0.9.0` (numeric, not text). Implement; gate; mutation.

## Phase 3 — Several accounts (feature: brainstorm first)

**Done 2026-11-28 for NextDNS:** `docs/superpowers/plans/2026-11-28-several-accounts.md` (Tasks 1–6). AdGuard
accounts continue in the AdGuard plan (§0.7, Slices 3e, 5, 7). The notes below are the original brief.

Known design (PROJECT.md §5.3): `AccountStore` (list + active id, plain prefs), `CredentialStore` (Tink, one entry per
`AccountId`), sign-in returns a credential instead of writing the global store, per-request account tag on one shared
OkHttp client, per-account session state, capabilities no longer tied to the system Private DNS, switching accounts
never writes Private DNS, migration of today's single account. Open questions for the brainstorm: account limit, how
the switcher looks inside ADNS's design (D4), what "linked to Private DNS" means with several accounts, sign-out of one
account. Output: `docs/superpowers/plans/<date>-several-accounts.md`.

## Phase 4 — AdGuard DNS (feature: brainstorm first)

**Detailed plan (2026-11-26): `docs/superpowers/plans/2026-11-26-adguard-dns-integration.md`.** It supersedes the
notes below where they differ (e.g. the API was re-read in full on 2026-11-26: `docs/API.md` §3) and, with decision
D10 = A, includes the account foundation of Phase 3 as its Slice 3.

Known (docs/API.md §3, PROJECT.md §5.4): official API, API key or OAuth password grant with 2FA, single-flight token
refresh, DNS servers ≈ NextDNS profiles, devices with their own DoT hostname, distinct provider id (not `adguard`, which
is the public resolver preset), no NextDNS favicons for AdGuard data. **Step 0:** confirm with the owner's account that
the API works for their plan (free accounts aren't documented) and look at real responses; keys go through the
environment's secret mechanism, never chat. Output: `docs/superpowers/plans/<date>-adguard-dns.md`.

## Phase 5 — App lock (feature: brainstorm first)

Known (PROJECT.md §5.11, CLAUDE.md §12): biometric/device credential on start and after a grace time; the lock screen
replaces the content (TalkBack lesson); it also gates the tile, the shortcut and `ToggleReceiver`; API 27–28 have no
PIN fallback in the framework prompt (D9: `KeyguardManager` path vs `androidx.biometric`). Output:
`docs/superpowers/plans/<date>-app-lock.md`.

**Read 2027-01-01** [Android reference: `BiometricPrompt.Builder`, `KeyguardManager`], so that D9 can be answered before the brainstorm:

| Android | API for "fingerprint, face or the phone's PIN" |
|---|---|
| 11 and newer (API 30) | `BiometricPrompt`, `setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)` |
| 10 (API 29) | `BiometricPrompt`, `setDeviceCredentialAllowed(true)` (only deprecated from 30 on) |
| 8.1 and 9 (API 27, 28) | `KeyguardManager.createConfirmDeviceCredentialIntent` (since API 21, deprecated from 29 on); `null` when the phone has no lock |

Recommended for D9: these, no new library.

**Entrances to look at, one by one** [src `AndroidManifest.xml`]: `MainActivity`, `OnboardingActivity`, `ProviderLoginActivity`, `AdGuardSignInActivity`; `ShortcutToggleActivity`, `AdnsTileService`, `ToggleReceiver`. `BootReceiver` and `DnsRuntimeService` (Wi-Fi rules) have to go on working while the app is locked.
For the brainstorm (*owner*): does the lock also guard switching Private DNS from the tile, the shortcut and the notification (CLAUDE.md §11 says yes), and how long after leaving the app does it ask again?

---

## Self-review (2026-11-23)

- Spec coverage: RELEASE.md §1 open items → Phase 1; CLAUDE.md §11 known issues → Tasks 2.1–2.4; PROJECT.md §5.3/§5.4/§5.11 →
  Phases 3–5 (each gets its own plan after brainstorming).
- Names defined here and used only in their own task: `shouldToggleFromIntent`, `shouldExpire`, `newerReleaseVersion`,
  `BackupRulesContractTest`, `ShortcutToggleActivity`.
- Task 2.1 has a fact check that can change its design; the alternative is written down.
