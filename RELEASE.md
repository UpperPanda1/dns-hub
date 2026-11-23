# Releasing DNS Hub (GitHub, IzzyOnDroid, F-Droid)

For a first-time Android publisher. Merged from the old app's `RELEASE.md` and `fdroid.md` (2026-11-19) and adapted
to ADNS's build. Facts marked **[old]** were proven for the old app and must be retested here.

**Contents:** [1 Before the first release](#1-before-the-first-release) · [2 Store files](#2-store-files) ·
[3 Signing key](#3-one-time-set-up-the-signing-key) · [4 Publishing on GitHub](#4-publishing-a-release-on-github) ·
[5 IzzyOnDroid and F-Droid](#5-izzyondroid-and-f-droid) · [6 Risks](#6-risks)

## 1. Before the first release

| # | What | Status |
|---|---|---|
| 1 | Name, applicationId, icon (forks must change all three) | owner (CLAUDE.md §14 D1) |
| 2 | Version: new applicationId = new app → restart at `versionCode 1`, `versionName "0.1.0"`, or continue ADNS's numbers | owner; recommended: restart |
| 3 | Update check and links point to our repository (`MainViewModel.checkForUpdate`, `HomeScreen.kt:156`); ADB instruction `adb_grant_command` uses our applicationId | to do |
| 4 | Licence: `LICENSE` (GPL-3.0) and `NOTICE` (ADNS's MIT notice) | ✅ done 2026-11-23; About-screen credit still to do (plan Task 6) |
| 5 | Store texts and screenshots (§2) | to do (phone) |
| 6 | Signing key + 4 GitHub secrets (§3) | owner, once |
| 7 | Our `release.yml` (§4) | ✅ added 2026-11-23; rehearsed locally; first GitHub dry run still to do |
| 8 | Phone test (CHANGES.md checklists) | owner |

## 2. Store files

ADNS already ships `fastlane/metadata/android/en-US/` (`title.txt`, `short_description.txt`, `full_description.txt`,
`changelogs/`, `images/`) [src]. Rewrite all of them for our app. Limits (F-Droid docs, read 2026-11-19 [old]):
title ≤ 50, short description ≤ 80 (no final "."), full ≤ 4000, changelog `<versionCode>.txt` ≤ 500 characters, icon
512×512. The full description must say: unofficial client, needs a NextDNS or AdGuard DNS account for the dashboard
part, what Shizuku/ADB is used for, why location permission is asked (Wi-Fi rules only), and that the `foss` flavor
contacts only the DNS services.

## 3. One-time set-up: the signing key

Android installs an **update** only if it is signed with the **same key**. Lose the key → no more updates, ever. Back
it up (password manager + offline copy). Never commit it.

```bash
keytool -genkeypair -v -keystore release.jks -alias <alias> -keyalg RSA -keysize 4096 -validity 10000
```

Certificate name: no `+` or `,` (keytool rejects `+`: "Incorrect AVA format" [old]). GitHub → Settings → Secrets and
variables → Actions: `RELEASE_KEYSTORE_BASE64` (`base64 -w0 release.jks`), `RELEASE_KEYSTORE_PASSWORD`,
`RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD` (same as the store password with current keytool's PKCS12 [old]). The
certificate's SHA-256 (lower case, no colons) is needed by F-Droid's `AllowedAPKSigningKeys`.

## 4. Publishing a release on GitHub

The workflow is `.github/workflows/release.yml` (ported from NextDNS Manager+, adapted to two flavors). Its scripts
were rehearsed locally on 2026-11-23 (version check with a right and a wrong tag, signing with a test key, F-Droid's
check, summary: all as intended [run]). **It has not run on GitHub yet:** start with a dry run.

**Dry run (publishes nothing):** Actions → **Release** → *Run workflow* → key `test` (throw-away key made in the run)
or `real` (your four secrets, to read **your** fingerprint before the first tag). Output: the signed APKs as a 7-day
download on the run page. A pull request that changes `release.yml` or `app/build.gradle.kts` also does a dry run.

**What a run does:** checks the tag equals `v<versionName>` and that `changelogs/<versionCode>.txt` exists (≤ 500
characters) → runs the gate → builds unsigned `foss` and `normal` APKs (no `-P` flags: exactly what F-Droid builds)
→ signs each with **apksigner 34, v1 off** → runs F-Droid's check (`apksigcopier compare`) on each → writes SHA-256s
and the key fingerprint to the summary → on a tag only: creates the release "DNS Hub <version>" with
`DNS-Hub-<version>-foss.apk` and `DNS-Hub-<version>-normal.apk`.

**Why this signing** [run 2026-11-23, this app's foss APK, apksigcopier 1.1.1]:

| Signed with | `apksigcopier compare` |
|---|---|
| apksigner 34, `--v1-signing-enabled false` | **passes**; signature schemes v2 + v3, verified for `--min-sdk-version 27` |
| apksigner 34, default options | fails |
| apksigner 36, v1 off | fails |
| apksigner 36, default options | fails |

Same result as the old app (2026-11-19). v2 is required: with minSdk 27, a v3-only signature wouldn't install on
Android 8.1 (v3 is verified from API 28).

**Reproducible** [run 2026-11-23, commit `1e90e86`]: two fresh clones at different paths built byte-identical
unsigned APKs for both flavors (foss `8714847c…`, normal `97c724b1…`). Build from a normal clone, never a
`git worktree` (CLAUDE.md §6).

**Every release:** raise `versionCode`, set `versionName` (literal values); write `changelogs/<versionCode>.txt`;
`CHANGES.md` entry; CI green; tag `v<versionName>` on a clean commit and push **that tag by name**
(`git push origin v0.1.0`, never `git push --tags`); watch Actions → Release; install the APK.

**Never reuse a versionCode** that users may have installed. **A wrong tag:** delete the release and the tag on GitHub
and locally (`git tag -d v…`), fix, tag again.

## 5. IzzyOnDroid and F-Droid

- **Two APKs per release.** Every store must take the **`foss`** APK; the `normal` one has the GitHub update check.
- **IzzyOnDroid** (ADNS is listed there [src: README]): picks up GitHub release APKs; tell it which file to take
  (`foss`). Read IzzyOnDroid's current inclusion rules before asking (not read yet).
- **F-Droid main** (old `fdroid.md` §1, [old]): you send a YAML recipe to `gitlab.com/fdroid/fdroiddata`; F-Droid builds
  from source; with `Binaries:` + `AllowedAPKSigningKeys:` it publishes **your** signed APK if its build matches. Run
  `fdroid lint`, `rewritemeta`, `build`, `scanner` locally first. Recipe changes vs the old draft: `gradle: [foss]`;
  `Binaries:` must match the **foss** asset name; `UpdateCheckMode: Tags` with `AutoUpdateMode: Version`;
  `AntiFeatures: NonFreeNet` (needs proprietary services for the dashboard part); `License: GPL-3.0-only` (CLAUDE.md §14 D2).
- **Re-signing commits with GPG** (old `re-sign.md`) rewrites history: only with the owner's explicit yes, and only
  for commits not yet pushed or for a branch nobody else uses.

## 6. Risks

| # | Risk | Action |
|---|---|---|
| 1 | NextDNS string catalog (2.5 MB of NextDNS's text) — licence unknown | D6; ask before F-Droid main |
| 2 | Trademarks in the name | neutral name (D1) |
| 3 | Release workflow never run on GitHub | dry run with the test key, then with the real key (§4) |
| 4 | Sensitive permissions (`WRITE_SECURE_SETTINGS`, background location) | explain in the description and in-app |
| 5 | Undocumented NextDNS endpoints break | fail soft; check ADNS for a fix and port it (PROJECT.md §7) |
| 6 | Release workflow never run on GitHub | dry run first |
