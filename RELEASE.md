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
| 7 | Our `release.yml` (§4) replacing ADNS's | to do |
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

**ADNS's workflow** [src]: on push to `master` touching `latest.md`, **or a manual run** (`workflow_dispatch`) → build
both flavors → sign with the newest build-tools `apksigner`, default options → GitHub release `v<versionName>` with
`latest.md` as notes. No tests, no tag check. It arrives with the import and would publish a real release once
secrets named `KEYSTORE_BASE64` etc. exist: **left out of the import** (plan Task 1).

**Ours** (to port from the old app's `release.yml`, adapted to flavors): trigger = tag `v*`; checks tag ==
`versionName`, changelog `<versionCode>.txt` exists and ≤ 500; runs the gate; builds unsigned `foss` and `normal`;
signs; runs `apksigcopier compare` against a second unsigned build; publishes `DNS-Hub-<version>-foss.apk` and
`-normal.apk` with SHA-256s and the key fingerprint on the summary page. Manual run = dry run with a throw-away key.

**Signing options must be retested** (the old app's table is [old]):

| Signed with | Old app's result (2026-11-19) |
|---|---|
| apksigner 34, `--v1-signing-enabled false` | passed `apksigcopier compare` 1.1.1 |
| apksigner 34, default | failed ("CHUNKED_SHA512 digest mismatch") |
| apksigner 35, v1 off | failed |

ADNS signs with the newest apksigner, default options, and its rbtlog badge reports reproducible [src]. Retest: build
the unsigned APK, sign a copy with each candidate, then run the old workflow's check on each:
`apksigcopier compare --unsigned --verify-cmd "<build-tools>/apksigner verify" signed.apk unsigned.apk`. Keep the
combination that passes and update this table.

**Keep v2 signing on.** With minSdk 27, v3-only signatures don't work: v3 is verified only from API 28. The old
app's "v3 only is enough (Android 10+)" reasoning does not carry over [old reasoning; check `apksigner verify -v`
output on the first signed APK].

**Every release:** raise `versionCode`, set `versionName` (literal values); write `changelogs/<versionCode>.txt`;
`CHANGES.md` entry; CI green; tag `v<versionName>` on a clean commit and push **that tag by name** (never
`git push --tags`: it would push ADNS's tags); watch Actions → Release; install the APK.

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
| 3 | Signing options unproven for this app | §4 retest before the first tag |
| 4 | Sensitive permissions (`WRITE_SECURE_SETTINGS`, background location) | explain in the description and in-app |
| 5 | Undocumented NextDNS endpoints break | fail soft; check ADNS for a fix and port it (PROJECT.md §7) |
| 6 | Release workflow never run on GitHub | dry run first |
