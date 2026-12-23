# Slice 7c: Account parity (an AdGuard account works like a NextDNS account) — plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans (inline, CLAUDE.md §3).
>
> **Status: approved and done 2026-12-23** (owner: yes to P1–P5 as recommended). Not run on a phone. Changes from the
> plan, each in its CHANGES entry: (T1) an unreadable entry is kept whatever the reason, only an id without an entry is
> dropped, and a sign-in tries the unreadable ones again first; (T4) in two commits, and signing in again also keeps the
> chosen server and fills in the e-mail (it used to preselect the default server); (T5b) dashboard only never forces the
> Activation screen, even without an account, and is offered for a signed-out account too, otherwise signing out of the
> last AdGuard account would have locked the user out; `AppCapabilityInputs.provider` had no use left and went; (T6)
> one intent, `AdGuardSignInCompleted`, is enough: opening the sign-in is the activity's job; what is written as Private
> DNS is the pure `dnsToSave()`. Each task: tests first, then
> the code, one commit with its CHANGES entry and its lines in `docs/phone-test.md` (new section O). The gate runs
> when the implementation is done (owner, 2026-12-23), and every commit must pass it before a push.

**Goal:** someone who only has an AdGuard DNS account can install DNS Hub, sign in, and use it with or without
Shizuku/ADB, is told when the sign-in expires, and can remove an account that no longer works. The NextDNS profile
actions never act on an account the user has switched away from.

**Why now:** AdGuard plan §0.14 L1–L5. M1 ("AdGuard everyday use", D21) can't be handed to a tester without L1.

**Tech stack:** as is. No new library, host or endpoint.

## Facts this rests on [src 2026-12-23, `4ffe5cb`]

- **F1** First run offers NextDNS sign-in, a preset or a custom hostname (`OnboardingFlow.selectProvider`). Presets and
  custom require the permission (`mode = PrivilegedDnsControl`). `AdGuardSignInActivity` is opened only from
  Settings, so an AdGuard user without Shizuku/ADB never reaches it.
- **F2** `ActivationScreen` gets `controlOnlyEligible = capabilities.canManageNextDns` in `MainActivity` and
  `SettingsTabRouter`. If the permission is missing (revoked, or removed with ADB), an AdGuard user gets exit policy
  `Blocked`: no way past the screen. `deriveAppCapabilities` itself already accepts any active account.
- **F3** When AdGuard refuses a refresh, the account becomes `signedIn = false`. `SettingsTabRouter` then treats it as
  "no AdGuard account": the open page closes and every AdGuard row disappears, with no message. NextDNS shows
  "NextDNS session expired" and keeps its row.
- **F4** `AccountRepository.signOut(id)` is called only from the two account pages, which need a signed-in account. A
  signed-out account can't be removed and counts towards the 20.
- **F5** `SettingsViewModel.createProfile` and `onProfileRemoved` make several calls on "the active account" without
  the generation check that `refreshProfileSession` has. Switching accounts while one runs can publish account A's
  profiles under B, or leave A remembering a deleted profile.
- **F6** `AccountRepository.load` leaves out an entry it can't decrypt, and the next write stores `order` without it.
  A temporary Keystore failure at start plus one sign-in therefore loses the other accounts for good.
- **F7** Signing in to an AdGuard account that is still signed in replaces its token pair without revoking the old one.
- **F8** `control_only_mode` and its texts name NextDNS and are translated in 20 languages.

## Decisions (owner)

| # | Question | Recommended |
|---|---|---|
| P1 | How does first run offer AdGuard? | **One extra row, "AdGuard DNS account" ("Sign in to manage your servers and devices"), below NextDNS** on the existing provider page. It opens the existing AdGuard sign-in. The public "AdGuard" preset stays as it is |
| P2 | Which Private DNS does the phone get after that? | **None until the user picks a device.** With the permission, setup ends on **Devices**, where "Use on this phone" and "Add device" already exist. The app never creates a device by itself (AG-24) |
| P3 | What does an expired AdGuard account look like? | **Same as NextDNS:** a dialog once ("AdGuard DNS session expired", Sign in / Cancel), and the "AdGuard DNS settings" row stays with "Signed out · tap to sign in" |
| P4 | Where can a signed-out account be removed? | **Change Account:** a bin icon on signed-out rows only, with a confirmation. Signed-in accounts keep Logout on their own page |
| P5 | Name of the mode without the permission | **"Dashboard only"** ("Manage your accounts without changing this phone's Private DNS"). New string keys; translations follow through Weblate, English meanwhile |

## Tasks

Order: data safety first, then one user-visible step per commit.

- [x] **Task 1 — Accounts survive an unreadable entry (F6).** `data/account/AccountRepository.kt`: the snapshot keeps the
  ids whose entry exists but failed to decrypt; `write` keeps them in `order` at their place; they are not listed,
  not counted and never active. Entries that are missing or don't parse are dropped as today. An entry that never decrypts again (Keystore key gone) stays on disk, unseen; accepted.
  *Tests first:* cipher fails at load, then a sign-in, then a reload with a working cipher → all accounts are back,
  in order; a missing entry is still dropped; 20 readable accounts still hit the limit.
  *Mutation:* write `order` from the readable accounts only → the first test fails.
- [x] **Task 2 — Profile actions stay with their account (F5).** The account id is read once when the action starts; every
  call goes through `NextDnsProfileRepository(api = ApiClient.nextDnsApiFor(id), accountId = id)`; the remembered
  profile is written with `accounts.setProfile(id, …)`; the result is published only while `id` is still active.
  The steps move out of `SettingsViewModel` (not testable on the JVM) into a small class,
  `viewmodel/nextdns/ProfileListActions.kt`, that takes its calls as parameters.
  *Tests first:* switch during create, and during remove → B's list untouched, A's remembered profile updated; no
  switch → as today; failures keep today's error. *Mutation:* drop the "still active" check.
- [x] **Task 3 — Remove a signed-out account (F4, P4).** `AccountsViewModel.remove(id)`: only for `signedIn == false`.
  `AccountsScreen`: bin icon (48 dp, label "Remove %1$s"), `DestructiveConfirmationDialog` ("Remove this account from
  DNS Hub? Nothing changes at %1$s."). Private DNS untouched.
  *Tests first:* a signed-in id is refused; removing the active one activates the next. Previews light/dark.
- [x] **Task 4 — Expired AdGuard sign-in is announced (F3, F7, P3).** Pure `expiredAccount(previous, current)`: the same
  account id went from signed in to signed out. An expired account stays in the list, a signed-out-by-hand one leaves
  it, so the two can't be confused. The dialog and the row use it for AdGuard; NextDNS keeps its own path. "Sign in"
  opens `AdGuardSignInActivity` with the account as target. `AdGuardSignInViewModel.finish` revokes the pair it
  replaced, after the new one is stored (never an API key).
  *Tests first:* expiry fires once; switching accounts, signing out and an inactive account's expiry don't fire;
  the old pair is revoked only after a successful save. *Mutation:* ignore the id.
- [x] **Task 5a — Rename `NextDnsControlOnly` to `DashboardOnly` (refactor only).** Kotlin names only;
  `storageValue = "nextdns_control_only"` stays, pinned by a test, or existing installs lose their mode.
- [x] **Task 5b — Dashboard only for any account (F2, F8, P5).** `AppCapabilities.canUseDashboardOnly` = the active account
  is signed in and has a profile or server; both `ActivationScreen` callers use it. New neutral texts; the old
  keys go from every language (lint `UnusedResources`).
  *Tests first:* table over service × signed in × profile chosen; NextDNS results unchanged.
  *Mutation:* back to the NextDNS-only rule → the AdGuard rows fail.
- [x] **Task 6 — AdGuard in first run (F1, P1, P2).** `OnboardingFlow`: intents `AdGuardAccountSelected` and
  `AdGuardSignInCompleted`, going to the existing ActivationMode step; the draft records the service and
  `OnboardingStateCodec` reads old saved states. `OnboardingActivity` starts `AdGuardSignInActivity` with
  `registerForActivityResult` (it returns `RESULT_OK` when an account was saved). `finish()` writes no provider
  selection for AdGuard. `MainActivity` opens Devices once after a setup with the permission.
  *Tests first:* flow forward and back, cancelled sign-in stays on the provider step, codec round trip and old state,
  no provider written, dashboard-only allowed. *Mutation:* let `finish()` stage a selection.
  *UI:* `ui-consistency:adjusting` before, `verifying` after; provider page and result in light/dark and 200 % font.
- [x] **Task 7 — Docs and gate.** Full gate from a clean build, APK size, `PROJECT.md` §5.1–5.4, `docs/phone-test.md`
  section O, handoff §1 and §3.

## Checked for each task (CLAUDE.md §4 step 4)

Account switched or removed mid-request; process killed on the sign-in page and restored; rotation on the dialog;
offline; TalkBack label of the bin; permission granted, then revoked. §11: no new exported component (the sign-in
activity stays `exported="false"`, so `ManifestExportContractTest` must not change), no secret in saved state, an
AdGuard-only first run contacts no NextDNS host.

## Not in this slice

Team accounts (D17), removing signed-in accounts from the list, app lock, any Home change (Slice 6).
