# Service-aware dashboards Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans, inline (CLAUDE.md §3: no subagents).
> Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Dashboards (Stats, Logs, NextDNS settings, Change Account) follow the active account instead of the
phone's Private DNS provider, and choosing a profile no longer changes Private DNS: a "Use on this phone" button
does (AdGuard plan Slice 5).

**Architecture:** Two pure rules carry the decisions, both table-tested on the JVM: `deriveAppCapabilities` (what
shows) and `phoneProfileUse` (does the phone use the configured profile). `SettingsViewModel` and the screens only
read them. Two behaviour commits, each passing the gate.

**Tech Stack:** Kotlin, Compose/Material 3, StateFlow, JUnit 4, coroutines-test. No new library, no new host.

**Spec:** `docs/superpowers/specs/2026-12-01-service-aware-dashboards-design.md` (approved 2026-12-01).

## Global Constraints

- Nothing changes Private DNS except: "Use on this phone", Change Provider → NextDNS, `SetUp` sign-ins/onboarding,
  deleting the profile the phone uses (spec "What stays as it is").
- Dashboard-only mode rule is **additive**: allowed when the provider is NextDNS (as today) **or** an account is
  active; never stricter than today.
- "The phone uses this profile" = provider is `Enhanced(NEXTDNS)` **and** the saved hostname's profile equals the
  configured profile (spec call 5).
- UI: reuse `ExpressiveCard`/`ExpressiveCardHeader` and a Material 3 button; strings in `strings.xml`; previews
  light and dark; report UI as not seen (CLAUDE.md §9).
- Commits: author Rafee-M, no co-author lines; one per task; gate before each (CLAUDE.md §5, §6).

## Review Focus

1. Phone on Cloudflare with an old NextDNS hostname still saved → page must say "uses another profile" and offer
   the button (Task 2 test `a saved hostname under another provider is not using it`).
2. Last NextDNS account signed out while in dashboard-only mode with provider NextDNS → app must not be forced to
   the Activation screen (Task 1 test `dashboard-only stays available with the NextDNS provider and no account`).
3. Active account has no profile yet → no button, no crash (Task 2 test `no configured profile offers nothing`).
4. Phone on a standard preset, NextDNS account active with a profile → Stats/Logs visible (Task 1 test
   `stats and logs follow the active account whatever the provider`).
5. Rotating or leaving NextDNS settings right after tapping the button → the apply still completes (it runs in
   `viewModelScope`; checked in the Task 2 self-review, not JVM-testable: `SettingsViewModel` is an
   `AndroidViewModel`).

---

### Task 1: Dashboards follow the active account

**Files:**
- Modify: `domain/AppCapabilities.kt` (inputs, outputs, rule), `domain/AppCapabilityRepository.kt`
  (`hasNextDnsProfile` without the provider check; pass the new inputs), `MainActivity.kt` (default
  `AppCapabilities` at ~:453; `onResume` refresh at :108), `viewmodel/nextdns/StatsViewModel.kt` (:89, :121),
  `ui/screens/settings/SettingsTabRouter.kt` (:69 `LaunchedEffect`), `ui/screens/settings/MainSettingsScreen.kt`
  (:190–260 gates).
- Test: `domain/AppCapabilitiesTest.kt`, `domain/AppCapabilityRepositoryTest.kt`.

**Interfaces:**
- Produces: `AppCapabilityInputs(activation, provider, nextDnsSessionActive, nextDnsProfileSelected,
  activeService: DnsService?)` (new last parameter, default `null` so ADNS tests keep compiling);
  `AppCapabilities.showNextDnsSettings: Boolean` (active account is NextDNS, signed in or not).
- Rule: `canManageNextDns = nextDnsSessionActive && nextDnsProfileSelected && activeService == NEXTDNS` (no
  provider check); control-only incompatible only if `mode == NextDnsControlOnly && !isNextDnsProvider &&
  activeService == null`.

- [ ] **Step 1: Failing tests** in `AppCapabilitiesTest`:
  `stats and logs follow the active account whatever the provider` (standard provider, NEXTDNS account, session
  active, profile → `showStats`, `showLogs`, `canManageNextDns` true);
  `an adguard account never shows nextdns dashboards` (ADGUARD, session flags true → all three false,
  `showNextDnsSettings` false);
  `nextdns settings show for a signed-out nextdns account` (NEXTDNS, session false → `showNextDnsSettings` true,
  `canManageNextDns` false);
  `dashboard-only stays available with the NextDNS provider and no account` (control-only, provider NEXTDNS,
  `activeService = null` → `startupDestination` is `Main`);
  `dashboard-only with another provider is fine once an account is active` (control-only, standard provider,
  NEXTDNS → `Main`);
  `dashboard-only with another provider and no account still asks to activate` (→ `Activation`).
  In `AppCapabilityRepositoryTest`: `stats follow the active account's profile with a standard provider`.
- [ ] **Step 2:** run `./gradlew --no-daemon testFossDebugUnitTest --tests '*AppCapabilit*'`: the new tests fail on
  assertions (the field `showNextDnsSettings` and the parameter `activeService` added first as stubs).
- [ ] **Step 3:** implement the rule; `AppCapabilityRepository` passes `activeService = account?.service`.
- [ ] **Step 4:** wire the screens: `MainSettingsScreen` shows Change Account always and the NextDNS entries/group
  when `capabilities.showNextDnsSettings` (it gets `showNextDnsSettings: Boolean` as a parameter from
  `SettingsTabRouter`); `SettingsTabRouter` refreshes the profile session keyed on
  `capabilities.showNextDnsSettings` instead of the provider; `MainActivity.onResume` refreshes when
  `capabilities.showNextDnsSettings`; `StatsViewModel` drops both `provider is Enhanced` conditions. Check the empty
  Accounts screen (no accounts) still renders Add account.
- [ ] **Step 5:** tests pass; mutation: put the provider check back into `canManageNextDns` → the first test fails;
  make control-only require an account → the NextDNS-provider test fails.
- [ ] **Step 6:** gate; CHANGES entry (phone list); PROJECT.md (§5.3 behaviour, capabilities); commit
  `Let dashboards follow the active account, not Private DNS`.

### Task 2: Choosing a profile configures; "Use on this phone" applies

**Files:**
- Create: `domain/nextdns/PhoneProfileUse.kt`; test `domain/nextdns/PhoneProfileUseTest.kt`.
- Modify: `viewmodel/SettingsViewModel.kt` (`setProfile` → configure only; new `useProfileOnThisPhone()`;
  `phoneProfileUse` state), `data/nextdns/profile/NextDnsProfileRepository.kt` (KDoc of the two "current
  profiles"), `ui/screens/settings/NextDnsConnectionStatusSection.kt` (button row + previews),
  `ui/screens/settings/AccountSettingsScreen.kt` (pass state/callback; device-name editor condition),
  `res/values/strings.xml`.

**Interfaces:**
- Produces: `enum class PhoneProfileUse { NoConfiguredProfile, UsesThisProfile, UsesOther }`;
  `fun phoneProfileUse(configuredProfileId: String?, providerIsNextDns: Boolean, phoneProfileId: String?):
  PhoneProfileUse` (pure, `domain/nextdns`); `SettingsViewModel.phoneProfileUse: StateFlow<PhoneProfileUse>`
  (from the active account, the provider flow and the hostname flow); `SettingsViewModel.useProfileOnThisPhone()`
  (the old `setProfile` body for the configured profile); `NextDnsConnectionStatusSection(…, phoneProfileUse:
  PhoneProfileUse, onUseOnThisPhone: () -> Unit, applying: Boolean)`.
- Strings: `phone_uses_this_profile` "This phone uses this profile.", `phone_uses_other_profile` "This phone uses
  another profile.", `use_on_this_phone` "Use on this phone".

- [ ] **Step 1: Failing tests** in `PhoneProfileUseTest`: `no configured profile offers nothing`;
  `the phone's own profile under the NextDNS provider is in use`;
  `a different saved profile is another profile`;
  `a saved hostname under another provider is not using it` (same id, `providerIsNextDns = false` → `UsesOther`);
  `no saved hostname is another profile`.
- [ ] **Step 2:** run `--tests '*PhoneProfileUseTest'` against a stub returning `NoConfiguredProfile`: 4 fail.
- [ ] **Step 3:** implement; `setProfile` calls `rememberProfile(profile.id, profile.name)` only (plus the existing
  publish/refresh of the profile session and the connection check for the newly configured profile);
  `useProfileOnThisPhone()` runs the previous apply path (device name, `selectProfile`, refresh); the section shows
  the line and the button for `UsesOther` (disabled while `applying`), the "uses this profile" line for
  `UsesThisProfile`, nothing extra for `NoConfiguredProfile`; device-name editor when `canControlPrivateDns &&
  phoneProfileUse == UsesThisProfile`; previews light/dark for both lines.
- [ ] **Step 4:** tests pass; mutation: drop the `providerIsNextDns` check → the "another provider" test fails.
- [ ] **Step 5:** self-review (§4 step 4): two taps on the button; switching account while applying; process death
  (nothing new is saved in UI state); TalkBack reads the line and the button text; 200 % font: button wraps below
  the text. Gate; CHANGES entry (phone list); PROJECT.md §5.2 (choosing vs applying); spec/plan status; AdGuard plan
  §0.7 (Slice 5 done); handoff §3 next step (Slice 7); commit `Separate choosing a NextDNS profile from using it
  on this phone`.
