# App feel and account switcher — Implementation Plan (Slice F1)

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans (CLAUDE.md §3: no subagents unless the owner asks). Steps use checkbox (`- [ ]`) syntax.
>
> Tests first, single test classes while working; the gate (CLAUDE.md §6) runs once, after the last task. No emulator run unless the owner asks. Commit only when the owner asks, one commit per task.

**Goal:** Lists come to rest gently, all movement can be switched off, and another account is two taps away, in the order the owner likes.

**Architecture:** Nothing service-specific and no network call. Movement is decided in one place, `ui/motion/` (one animation speed for the app, one effect for the end of lists). The order of accounts is a pure function in `domain/account/`; the custom order is the order `AccountRepository` stores already.

**Tech Stack:** unchanged. No new library (dragging is written with Compose's own gestures), no new host.

**Request (owner, 2026-12-31):** (1) a fast swipe overshoots and comes back at once instead of gently; (2) an arrow for the account list on NextDNS's home/settings screen; (3) the same beside "AdGuard DNS" on Home; (4) Appearance: reduce animations, all of them, the overshoot too, for the battery; (5) the order of the accounts: alphabetical up or down, or custom by dragging, new accounts at the bottom.

**Status: built 2026-12-31**, all five tasks.

## Built: what came out differently

- **Reproduced first:** with the real `SettingsScreenScaffold`, a fast swipe leaves the last row at rest for about 350 ms and then moves it by the bar's whole height in one frame. After Task 1 it stays where it is in all 120 frames.
- **Messages at the bottom of a tab stay above the bar's place** while the bar is hidden; before, they moved down with it. The same step, the same cause.
- **Dragging starts at once.** The first version waited for the few pixels Android wants before it calls something a drag; the row then lagged behind the finger by them (32 px, found by the simulation with real touches).
- **Android's "Remove animations" now stops the shield on Home too**; until now it went on turning.
- **`setAppContent` watches Android's own animation speed itself**, because our scale takes the place of Compose's, which did that.
- **Two linear loading bars stand still as an empty line** with *Reduce animations*: Material's own look at speed 0. Left as it is.

## What was found [src: Compose foundation/ui 1.11.0-beta02, material3 1.5.0-alpha16, AOSP `EdgeEffect.java`; 2026-12-31]

| # | Fact | Consequence |
|---|---|---|
| F1 | **Android's stretch is fast by design:** a spring of 24.7 rad/s, peak after 40 ms, back after about 250 ms. Its speed can't be set | An effect of our own with the same size and a slower spring (`LocalOverscrollFactory`, public API) |
| F2 | **A second jump is our own bug.** The tab bar's height is the padding at the end of every tab's list. The bar slides out for some 400 ms and keeps its height until the last frame; a fast swipe is at the end before that, and then the list falls down by the bar's height in one frame | The room for the bar stays, whether the bar is there or not |
| F3 | Compose takes its animation speed from a `MotionDurationScale` in the window's recomposer; 0 ends every animation in one frame, spinners stand still. Android's own "Remove animations" works like this. Dialogs, sheets and menus inherit it | One switch for the whole app instead of a hundred conditions |
| F4 | **Not reached by F3:** the big switch on Home. It asks for a new frame for ever while DNS is on (`withFrameNanos` in a loop), also with Android's "Remove animations". It is the only endless movement of the app, so it is what costs battery | It looks at the scale itself |
| F5 | Also outside: the loading sign with changing shapes (a jump every 650 ms), Android's own window animations (activities, dialogs) | A still sign; window animations off |
| F6 | `_events` of `AccountsViewModel` is lost when its collector leaves the screen, and choosing an account makes the header with the arrow leave | One collector, in `MainActivity` |
| F7 | NextDNS's pages stay open when an AdGuard account becomes active; until now nothing could switch there | They go back to the list, as AdGuard's pages do |

## Decisions (mine, to be corrected)

- **Where the NextDNS arrow is.** "Home/settings screen" can be read as the tab Home or as the page "NextDNS Settings". Both get it: on Home a row "NextDNS / e-mail / arrow" under the server, built like the rows above it; on the page the arrow stands beside the title.
- **With one account there is no arrow:** nothing to change to. Adding stays on Change Account.
- **D12 is changed by the request:** it said no account menu outside Settings (2026-12-01). New decision D24.
- **The order counts everywhere** the accounts are listed. The start is "Custom", which is the order of today.
- **Accounts without an e-mail** (API key) stand after the others, up and down.
- **Reduce animations keeps** scrolling itself and the short touch feedback (ripple): both answer a finger. Loading signs stay, but stand still.
- Android before 14 has no documented way for an app to switch off the change between two activities beforehand: there it stays.

## Review Focus

1. The user drags an account while another one expires or is added → nothing lost, no wrong order. Task 5.
2. An account whose entry can't be read right now (Keystore) → keeps its place when the others are moved. Task 5.
3. A signed-out account chosen from the arrow → the sign-in opens although the header is gone. Task 4.
4. Reduce animations switched on and off while something moves; Android's own setting at the same time. Task 3.
5. A finger catches the list while it comes back. Task 2.
6. TalkBack: the arrow has a name, the chosen account is said, moving works without dragging. Tasks 4, 5.

---

### Task 1: The list doesn't jump when the tab bar goes

**Files:** new `ui/components/SteadyTabPadding.kt` + `SteadyTabPaddingTest`; `MainActivity.kt`, `StatsScreen.kt`, `AdGuardStatsScreen.kt` (their sub-pages have no bar, so no room for one), `TabSnackbarHost.kt` (KDoc)

- [x] Reproduce on the JVM (scratchpad copy, CLAUDE.md §12): the last row's place, frame by frame, after a fast swipe
- [x] Failing test: the room grows with the bar and never shrinks
- [x] Implement; the reproduction is still

### Task 2: A gentle return from the end of a list

**Files:** new `ui/motion/GentleOverscroll.kt` + `GentleOverscrollTest`; `ui/theme/Theme.kt`

- `class GentleOverscrollEffect : OverscrollEffect`, `data object GentleOverscrollFactory : OverscrollFactory`, `internal fun stretchOf(distance: Float): Float` (Android's own formula, at most 3.2 %)
- [x] Failing tests: a fling into the end stretches and returns to exactly 0; it is slower than Android's and never swings to the other side; a drag back takes the stretch away before the list scrolls; a new touch ends the return; `performFling` runs exactly once
- [x] Implement, provide it in `AdnsTheme`; mutation: Android's spring instead of ours

### Task 3: Reduce animations

**Files:** `data/appearance/*`; new `ui/motion/AppMotion.kt` + test; the four activities (`setAdnsContent`); `DnsSwitch.kt`, `AccountSettingsScreen.kt` and `AdbActivationScreen.kt` (loading sign), `BaseDialog.kt`, `AppearanceScreen.kt`, `strings.xml`, `styles`

- [x] Failing tests: the scale is 0 when reduced, else Android's; an animation under scale 0 is done in one frame
- [x] Implement. On the JVM with a real activity: switch on Home still, dialog window without animation, switching back works

### Task 4: The arrow with the accounts

**Files:** new `ui/components/AccountSwitcher.kt`; `AccountsScreen.kt` (names shared, collector out), `SettingsTabRouter.kt`, `MainActivity.kt`, `HomeScreen.kt`, `AdGuardHomeBlock.kt`, `AdGuardHomePart.kt`, `AccountSettingsScreen.kt`, `strings.xml`

| Position | Taken from |
|---|---|
| Arrow and menu | `StatsMenu` (`ArrowDropDown`, `DropdownMenu`, tick on the chosen one, `selected`) |
| Row on Home | the rows "Private DNS" and "Server" of `PhonePart` |
| Names in the menu | `accountName`, `accountDescription` of Change Account |

- [x] Implement; rendered light, dark, 200 % font; taps on the JVM

### Task 5: The order of the accounts

**Files:** new `domain/account/AccountOrder.kt` + test; `AccountRepository.reorder` + tests; `AppearanceModels/Repository`; `AccountsViewModel` + tests; `AccountsScreen.kt`; new `ui/screens/settings/AccountOrderScreen.kt`; `SettingsViewModel.Page.ACCOUNT_ORDER`, router; `strings.xml`

```text
 ORDER                                     ←  Custom order
 ┌──────────────────────────────────┐         Drag an account by its handle. New
 │ ○  Alphabetical, A to Z       ↑  │         accounts are added at the bottom.
 │ ○  Alphabetical, Z to A       ↓  │         [ alice@example.com            ≡ ]
 │ ●  Custom                     ›  │         [ bob@example.com              ≡ ]
 └──────────────────────────────────┘         [ API Key Account              ≡ ]
```

- [x] Failing tests: both directions, case, no e-mail last, custom untouched; `reorder` keeps unreadable accounts in their place, adds what the list didn't know at the end, ignores unknown ids, survives a restart, changes nothing when the disk fails; a new account is last after a reorder
- [x] Implement; mutations: unreadable ids dropped; unknown accounts dropped
- [x] Dragging, the edge scrolling and TalkBack's "Move up / down" tried on the JVM

### Afterwards

- [x] Own adversarial review; the gate, once; CHANGES, PROJECT.md, CLAUDE.md (D24, facts), handoff, AdGuard plan §0.17 (twenty-third review), `docs/phone-test.md` section AF
