# One row for both account services, and a sound activation — Implementation Plan

> **For agentic workers:** superpowers:executing-plans, inline (CLAUDE.md §3). Owner's request of 2027-01-02, built without a further question: the two readings of it (only the words, or also where the row leads) are both covered.

> **Status: complete 2027-01-02.** Gate green; Shizuku itself not tried.

**Goal:** Change Provider offers the user's accounts of **both** services in one row, which leads to them in the chosen order; and the permission to change Private DNS is obtained without a frozen or stuck page.

## Facts

| # | Fact | Evidence |
|---|---|---|
| A1 | The row "NextDNS (Recommended)" opened a **new sign-in** whenever an AdGuard account was the active one, also with a NextDNS account in the app | src: `isLoggedIn` asks the active account only |
| A2 | With a NextDNS account active, it put the **saved** NextDNS hostname on the phone, which can belong to another account | src: `setProvider(Enhanced(NEXTDNS))` resolves the saved slot (D19) |
| A3 | AdGuard stood in the list only while the phone used it, and the row did nothing | src: `currentUnlistedProvider` |
| A4 | The order of the accounts is right everywhere: one `AccountsViewModel` sorts for Change Account and for the arrows | src, `AccountsViewModelTest`, `AccountOrderTest` |
| S1 | ADB: `pm grant` of `WRITE_SECURE_SETTINGS` is right and lasts: it is a *development* permission, which `pm grant` may give; it takes effect in the running app | AOSP 14 `PackageManagerShellCommand.runGrantRevokePermission`, `PermissionManagerServiceImpl`; emulator, 2026-12-28 |
| S2 | The ADB page asked once a second, also while the app was in the background | src |
| S3 | Shizuku calls `onServiceConnected` on the **main thread**; the app waited there for `pm grant` to end. The page froze, and its progress bar was never drawn | Shizuku-API `ShizukuServiceConnection` (`MAIN_HANDLER.post`); src |
| S4 | Leaving or rotating the page while Shizuku asked left the state at "requesting", and every later attempt returned at once | src: `requestShizukuActivation`, `stopPermissionCheck` |
| S5 | The helper process with shell rights **stayed alive** afterwards: Shizuku ends it only through a `destroy` method, which we didn't have | Shizuku-API README, "UserService" |
| S6 | A failure showed `pm`'s raw output or "login failed"; no way to try again on the page | src; CLAUDE.md §9 "Errors" |
| S7 | Xiaomi/POCO need "USB debugging (Security settings)", OPPO/OnePlus "Permission monitoring" off, or ADB may not grant | shizuku.rikka.app/guide/setup, FAQ |
| S8 | Writing is cheap and checked: two settings, read back, `ContentObserver` instead of asking. Nothing to change | src `PrivateDnsController`, `DnsRepository.observePrivateDns` |
| S9 | `pm grant` means the phone's main user. In a second user or work profile the command doesn't reach the app | AOSP 14: `userId = USER_SYSTEM`; left as it is |

## Rules

- Only "Use on this phone" writes Private DNS for an account (S3 of Slice 5). Choosing an account on the way from Change Provider leads to the page with that button: NextDNS settings, or AdGuard's Devices.
- Back goes the same way in reverse: page → accounts → Change Provider → Settings.
- Whether the permission was granted is read from Android, never concluded from what the helper returned.

## Tasks

- [x] **Task 1: Shizuku** as one cancellable sequence (`viewmodel/ShizukuActivationFlow.kt`, `data/activation/ShizukuGateway.kt`), tests first; "Try again"; `destroy`.
- [x] **Task 2: ADB page:** asks only while it is visible; says what has to be switched on first.
- [x] **Task 3: one row** in Change Provider; `domain/account/PhoneAccountChoice.kt`, tests first; the way there and back.
- [x] **Task 4:** the set-up guide's steps, which named a row that no longer exists.
- [x] Gate, docs.

**Not done:** first-run set-up keeps its two rows: each starts its own sign-in there.
