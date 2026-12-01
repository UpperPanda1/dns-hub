# Service-aware dashboards — design (AdGuard plan Slice 5)

Status: **approved by the owner**, 2026-12-01 (critical check after approval: two more provider gates found, added below). Plan: `docs/superpowers/plans/2026-11-26-adguard-dns-integration.md`
§0.7 (Slice 5, finding C5).

## Intent

DNS Hub is primarily for **configuring DNS accounts**; putting a profile on this phone is a separate, deliberate
action (owner, 2026-12-01). Today the app ties both together twice:

1. Stats, Logs, the NextDNS settings pages and Change Account appear only when the **phone's Private DNS provider**
   is NextDNS (`MainSettingsScreen.kt:190`, `AppCapabilities.kt`, `AppCapabilityRepository.hasNextDnsProfile`).
2. Choosing a profile in NextDNS settings **writes Private DNS at once** (`SettingsViewModel.setProfile` →
   `NextDnsProfileRepository.selectProfile`), ADNS's behaviour.

This slice separates them, so that an AdGuard account (Slice 7) can be active without breaking anything, and so the
two services behave the same way.

## Owner decisions (2026-12-01)

| # | Decision |
|---|---|
| S1 | **Dashboards follow the active account** in the app, whatever the phone's Private DNS uses. The app is primarily for configuring accounts/providers |
| S2 | **Applying to the phone is a separate action**, for both services (option A): choosing a profile only chooses what is being configured |
| S3 | The action is **one button on the existing connection section** of the service's settings page (option 1), not a per-row icon and not a dialog after each choice |

## Goals, non-goals, anti-goals

- **Goals:** Stats, Logs, NextDNS settings pages and Change Account depend on the active account only; Change
  Account is always reachable (to add a first account while the phone uses e.g. Cloudflare); tapping a profile in
  NextDNS settings never changes Private DNS; "Use on this phone" applies the configured profile; dashboard-only mode
  works whenever there is a usable account.
- **Non-goals now:** AdGuard sign-in, AdGuard screens, the AdGuard provider entry and the stored "which account and
  profile does the phone use" link (all Slice 7, where AdGuard "use on this phone" is built: just-in-time, §0.7 C6);
  renaming `ActivationMode.NextDnsControlOnly` (Kotlin name only; done when AdGuard first uses dashboard-only mode).
- **Anti-goals:** any path that changes Private DNS without an explicit apply (switching accounts, choosing a
  profile, adding an account); hiding a user's dashboards because the phone uses another provider; a phone-level
  action placed where it can be mistaken for "choose what to configure".

## What stays as it is

- **Change Provider → NextDNS** still applies the active account's profile (choosing a provider *is* an apply).
- **Onboarding and sign-in started from Change Provider** (purpose `SetUp`) still apply: that is what setup is for.
- **Deleting the profile this phone uses** still moves the phone to another profile (or clears it): a consequence
  of the deletion, so the phone isn't left pointing at a profile that no longer exists.
- Home tab, toggle, tile, Wi-Fi rules: unchanged (they depend on the permission to control Private DNS).

## Approaches considered (for S3)

| | Option | Trade-off | |
|---|---|---|---|
| 1 | One "Use on this phone" button in the connection section | one obvious place; reuses the existing card and its check | **chosen** |
| 2 | A "use on phone" icon on every profile row | quicker with many profiles; crowds the list and puts the phone action next to "pick what to configure" | rejected |
| 3 | Ask "Also use on this phone?" after each choice | fewest screens change; nags every time and restores the coupling | rejected |

## Behaviour

**Capabilities** (pure rule `deriveAppCapabilities`, test table first):
- `canManageNextDns` = active account is NextDNS **and** signed in **and** has a profile chosen. The provider check
  is removed.
- `showStats` = `showLogs` = `canManageNextDns` (AdGuard adds its own in Slices 9–10).
- Dashboard-only mode: instead of "provider must be NextDNS", it needs **a usable account** (`canManageNextDns` for
  now). Without one, the app opens the Activation screen as today.
- Everything else (Home, toggle surfaces, Wi-Fi rules, start-up destination rules) unchanged.

**Other provider gates that follow the active account instead** (found in the post-approval check, 2026-12-01):
- `StatsViewModel` loads only when the provider is an enhanced one (lines 89, 121): drop that condition, so Stats
  shows the active account's profile whatever the phone uses.
- `MainActivity.onResume` and `SettingsTabRouter`'s `LaunchedEffect(selectedProvider)` refresh the profile list
  only for NextDNS as provider: refresh when the active account is a NextDNS account.

**Settings main page:**
- "Change Account" is **always** shown, directly below Change Provider.
- "NextDNS settings" and the "NextDNS profile settings" group are shown when the **active account is a NextDNS
  account** (signed in or not: a signed-out account's pages already lead to "sign in again").

**NextDNS settings page:**
- Tapping a profile row **only** makes it the profile being configured (`rememberProfile` on the active account):
  the rest of the page, Stats and Logs follow it; Private DNS is untouched.
- The connection section (`NextDnsConnectionStatusSection`) gains the button, decided by a pure function from the
  **phone's setting** (the profile in the saved Private DNS hostname, `privateDnsProfileId()`) and the configured
  profile, not from the live network test (which can differ, e.g. on a VPN, and keeps its role as the status line):

  ```
  ┌ This phone ────────────────────────────┐
  │ ⟳ <live status, as today>              │
  │ This phone uses another profile.       │   ← only when the setting differs
  │                  [ Use on this phone ] │
  └────────────────────────────────────────┘
  ```
  "The phone uses this profile" means: the phone's provider is NextDNS **and** the profile in the saved hostname is
  the configured one. The saved hostname stays stored after switching the phone to another provider (e.g.
  Cloudflare), so it alone would wrongly say "uses this profile". No configured profile yet → no button.
  When the phone's setting already is this profile: "This phone uses this profile", no button. Tapping the button
  does what choosing a profile did before (the existing `selectProfile` with the device name), including the
  existing dashboard-only behaviour (saved, applied once the permission exists), then refreshes the live status.
- The **device name** editor edits the hostname this phone uses, so it is shown only when the phone uses the
  configured profile (otherwise it would rename the phone's other profile from this page). *(my call)*

## Constraints

CLAUDE.md §8 (logic in pure functions/ViewModels, not composables), §9 (stateless composables with previews light
and dark, `stringResource`, touch targets, TalkBack: the button is a normal Material button with its text), §10
(tests first, mutation checks), §5 (one commit per change; behaviour changes apart from refactors). No new library,
no new host. ADNS's look (D4): reuse `ExpressiveCard`/`ExpressiveCardHeader` and a Material 3 button.

## Left to the builder

Names of the pure functions and strings; whether the "uses another profile" line and button sit inside
`ExpressiveCard` below the header or as a second row; commit split (expected: capabilities + settings gating; then
the apply split + button); handling of the `LaunchedEffect(selectedProvider)` profile refresh in
`SettingsTabRouter.kt` (it should follow the active account, which `SettingsViewModel` already does).

## Changes during the build (2026-12-01, reviewed rulings)

- "Use on this phone" applies **without** remembering the profile (`NextDnsProfileRepository.useOnThisPhone`):
  `selectProfile` remembers on whichever account is active when the write finishes, so an account switch during a
  slow apply would have changed the wrong account.
- No phone row in dashboard-only mode (replaces "including the existing dashboard-only behaviour" above): without
  the permission the button could only save the choice, and the card would then claim the phone uses the profile.

## Calls I made (check these)

1. Device-name editor only when the phone uses the configured profile.
2. The button follows the phone's **setting**, not the live test.
3. Deleting the phone's profile still moves the phone (safety), as today.
4. Renaming `NextDnsControlOnly` and the AdGuard provider entry wait for Slice 7.
5. "The phone uses this profile" also requires the phone's provider to be NextDNS (the saved hostname outlives a
   provider change).
6. No button while the account has no profile chosen.
