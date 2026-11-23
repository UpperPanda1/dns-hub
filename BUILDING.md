# Building DNS Hub

From nothing to a running build, with Android Studio or the command line.

> **Status: [unverified].** Versions come from ADNS's build files (tag `v2.1.9`, read 2026-11-23). Nobody has built
> this repository yet. The first session that builds it must correct this page and remove this note.

**Contents:** [Requirements](#requirements) · [Get the source](#get-the-source) · [Android Studio](#option-a-android-studio)
· [Command line](#option-b-command-line) · [Flavors](#flavors) · [Before you send a change](#before-you-send-a-change)
· [Development tools](#development-tools) · [Reproducible builds](#reproducible-builds) ·
[Signing](#release-builds-and-signing) · [Troubleshooting](#troubleshooting)

## Requirements

| What | Version | Where it is set |
|---|---|---|
| JDK | 21 (ADNS's release workflow); 17 may work: **untested** | Studio's bundled JDK is fine |
| Android SDK Platform | **36.1** (`platforms;android-36.1`) | `app/build.gradle.kts` `compileSdk { version = release(36) { minorApiLevel = 1 } }` |
| Build-Tools | the version AGP 9.2.1 asks for (Gradle names it in the error if missing) | — |
| Gradle | 9.4.1, downloaded by the wrapper | `gradle/wrapper/gradle-wrapper.properties` |
| AGP / Kotlin / Compose BOM | 9.2.1 / 2.2.10 / 2026.02.01 | `gradle/libs.versions.toml` |
| Node.js *(optional)* | 18+ | only for `tools/icon` |

The app runs on Android 8.1 (API 27) and newer.

## Get the source

```bash
git clone https://github.com/UpperPanda1/dns-hub.git
cd dns-hub
```

Use `git clone`, not a ZIP: the release APK records the commit it was built from.

## Option A: Android Studio

1. Install a current [Android Studio](https://developer.android.com/studio) that supports AGP 9.2.
2. **File → Open…** → the folder with `settings.gradle.kts`. The first sync downloads Gradle and the plugins.
3. If asked: **Tools → SDK Manager** → SDK Platforms: **API 36.1** (tick *Show Package Details*); SDK Tools: the Build-Tools Studio
   proposes.
4. **Build Variants** panel: pick `fossDebug` (no network extras) or `normalDebug`.
5. **Run ▶** on a phone (USB debugging) or emulator. Debug builds install as `org.rafee_m.dnshub.debug`, beside a release copy.

> Decline Studio's offers to upgrade AGP or Gradle: reproducible builds depend on pinned versions.

## Option B: Command line

```bash
<sdk>/cmdline-tools/latest/bin/sdkmanager --licenses
<sdk>/cmdline-tools/latest/bin/sdkmanager "platforms;android-36.1" "platform-tools"
export ANDROID_HOME=<sdk>        # or sdk.dir=<sdk> in the git-ignored local.properties
```

| Command | What | Output |
|---|---|---|
| `./gradlew assembleFossDebug` | debug APK, no update check | `app/build/outputs/apk/foss/debug/` |
| `./gradlew installFossDebug` | build + install on the connected phone | — |
| `./gradlew testFossDebugUnitTest` | unit tests | `app/build/reports/tests/` |
| `./gradlew lintFossDebug` | Android lint | `app/build/reports/lint-results-fossDebug.html` |
| `./gradlew assembleFossRelease` | release APK (R8), **unsigned** | `app/build/outputs/apk/foss/release/` |

Replace `Foss` with `Normal` for the other flavor. Windows: `gradlew.bat`.

## Flavors

| Flavor | Difference | Use |
|---|---|---|
| `foss` | `BuildConfig.IS_FOSS = true`: no update check; contacts only the DNS services | F-Droid, IzzyOnDroid |
| `normal` | one request at launch to GitHub's releases API of **this** repository | GitHub release APK |

## Before you send a change

Run **the gate**: the command in [CLAUDE.md §6](CLAUDE.md#6-build-and-verify), the only copy, which CI runs too.
One commit per feature or fix (CLAUDE.md §5).

## Development tools

| Tool | What | Run |
|---|---|---|
| `tools/icon/` | makes the launcher icon files and the store icon from `artwork/icon.svg` | `cd tools/icon && npm install && npx playwright install chromium && npm run generate` |

## Reproducible builds

The same commit must give the same unsigned APK on any computer (F-Droid and IzzyOnDroid compare builds):

```bash
git clone https://github.com/UpperPanda1/dns-hub.git a && git clone https://github.com/UpperPanda1/dns-hub.git b
(cd a && ./gradlew --no-daemon assembleFossRelease) && (cd b && ./gradlew --no-daemon assembleFossRelease)
cmp a/app/build/outputs/apk/foss/release/*.apk b/app/build/outputs/apk/foss/release/*.apk   # no output = identical
```

Rules: build a clean, committed tree; no `-P` flags in release builds; re-check after any AGP/Gradle/Kotlin upgrade.
ADNS reports reproducible builds on rbtlog [src: README badge]; for our builds: **not yet proven**.

## Release builds and signing

`assemble*Release` gives an unsigned APK; the release workflow signs it (RELEASE.md §4). The signing options are
**not settled**: the old app needed apksigner 34 with v1 off to pass F-Droid's `apksigcopier compare`, while ADNS
signs with the newest apksigner and default options. RELEASE.md §4 says how to retest.

## Troubleshooting

| Problem | Fix |
|---|---|
| `SDK location not found` | set `ANDROID_HOME` or `sdk.dir` in `local.properties` |
| `failed to find target android-36.1` | `sdkmanager "platforms;android-36.1"` |
| `Unsupported class file major version` / JDK errors | use JDK 21; check Studio's *Gradle JDK* |
| HTTP 429 from Maven Central (cloud sandbox) | the session hook's mirror init script (CLAUDE.md §6) |
| Release build crashes when parsing a response, debug works | R8 removed a Gson model's fields: `@SerializedName` + keep rule (CLAUDE.md §6) |
| "App not installed" | an APK signed with another key is installed; uninstall it first |
