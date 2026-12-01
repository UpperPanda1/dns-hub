# AdGuard sign-in, account page and servers — Implementation Plan

> **For agentic workers:** executed inline with `superpowers:executing-plans` (CLAUDE.md §3: no subagents). Steps use
> checkbox (`- [x]`) syntax for tracking.

**Status:** Tasks 1–7 done 2026-12-01 (not yet committed when written).

**Goal:** a user can add an AdGuard DNS account (e-mail + password + 2FA, or API key), choose the server to
configure, see the account (plan, usage, sign out) and switch servers, from Settings — the first AdGuard screens.

**Architecture:** approach A of the screens design: AdGuard pages on the existing shared components; logic in pure
classes and plain `ViewModel`s with injected repositories (CLAUDE.md §8); official API only in this plan (no private
API). Sign-in checks a fresh credential through a **probe** `AdGuardApi` built by the same client factory, reading
the credential from memory, so nothing is stored until the user finishes.

**Tech Stack:** Kotlin, Compose Material 3 (existing components), Retrofit/OkHttp, coroutines, JUnit 4 +
MockWebServer + coroutines-test.

**Spec:** `docs/superpowers/specs/2026-12-01-adguard-screens-design.md` (approved 2026-12-01 with the recommended
answers to Q1–Q5) §7.0–7.2, §7.4, §7.14; AdGuard plan `2026-11-26-adguard-dns-integration.md` §0.7 (Slice 7).

## Global Constraints

- Official API only here; private features come in Slice 8b and later.
- AdGuard strings: our `R.string` entries in AdGuard's dashboard wording (D15); `…` not `...`; brand names
  `translatable="false"`.
- Password and 2FA code only in ViewModel memory; cleared after success, cancel, back and `onCleared`; never
  `rememberSaveable` (CLAUDE.md §11, plan R3).
- No write opens on screen entry (AG-24); switching the server being configured never writes Private DNS (S2).
- Every new screen/component: `@Preview` light and dark; reported "not seen".
- Battery/speed: no polling, no background work; each screen loads once when opened (and on pull-to-refresh);
  account overview and server list are requested in parallel; results kept in the ViewModel while it lives.

## Review Focus

1. A pasted API key with spaces/new line → trimmed before use (test in Task 3).
2. Two quick taps on "Sign in" → one request (single-flight; test in Task 3).
3. The same AdGuard login added twice → stored once (existing `admitSignIn` by e-mail; test in Task 3).
4. Cancel after a password sign-in → the token pair is revoked, nothing stored (test in Task 3).
5. An account with many servers or a server list that fails → error with retry, never an empty "no servers" state
   (test in Task 1/Task 6).

## Deviation from the spec (recorded)

§7.2 step 1 shows two method cards. The NextDNS sign-in (the existing reference page) uses one page with the
password form and a "Log in with an API key instead" link; the AdGuard sign-in follows that page (ui-consistency:
the existing page's pattern wins), with the API-key note from §4.3 on the API-key form.

---

### Task 1: AdGuard account reads (models + mapping)

**Files:** Create `data/adguard/account/AdGuardAccountModels.kt`, `data/adguard/account/AdGuardAccountReads.kt`;
Test `data/adguard/account/AdGuardAccountReadsTest.kt` (MockWebServer, fixtures `official/*.json`).

**Produces:**
- `data class AdGuardServer(val id: String, val name: String, val isDefault: Boolean, val devicesCount: Int, val protectionEnabled: Boolean)`
- `data class AdGuardUsage(val used: Long, val limit: Long)`
- `data class AdGuardAccountOverview(val plan: AdGuardPlan, val requests: AdGuardUsage?, val devices: AdGuardUsage?, val servers: AdGuardUsage?, val userRules: AdGuardUsage?, val accessRules: AdGuardUsage?, val dedicatedIpv4: AdGuardUsage?)`
- `data class AdGuardPlan(val type: String?, val status: String?)`
- `suspend fun AdGuardApi.signInEmail(): ApiResult<String?>` — `user.email`, else the `OWNER` entry's `owner_email`
  of `accounts` (F-C); a failure of `user` is returned as is.
- `suspend fun AdGuardApi.allServers(maxPages: Int = 20): ApiResult<List<AdGuardServer>>` — follows
  `navigation.next.page_cursor`; skips items without id; default first, then by name; stops at `maxPages`.
- `suspend fun AdGuardApi.accountOverview(): ApiResult<AdGuardAccountOverview>` — limits (required) + licence
  (optional: a failure gives `AdGuardPlan(null, null)`).

- [x] Tests: `uses the user e-mail when present`; `falls back to the owner e-mail of accounts when user has none`;
  `servers follow the page cursor and put the default first`; `a server without id is skipped`; `overview maps every
  limit and the licence`; `overview without licence still succeeds`; `a 401 is returned as a server failure`.
- [x] Run, see them fail; implement; run, pass.

### Task 2: Probe API for a credential not stored yet

**Files:** Create `data/network/FixedAdGuardCredentialSource.kt`; Modify `data/network/ApiClient.kt` (add
`fun adGuardProbeApi(credential: AdGuardCredential): AdGuardApi`); Test `data/network/FixedAdGuardCredentialSourceTest.kt`.

**Produces:** `class FixedAdGuardCredentialSource(initial: AdGuardCredential) : AdGuardCredentialSource` (in-memory;
`replaceToken` keeps the new pair; `expire` clears it; `current(): AdGuardCredential?`). `ApiClient.adGuardProbeApi`
builds `adGuardAccountClient` with a fresh `AccountId("probe-<uuid>")`, this source, the app's one lock set and
refresh function.

- [x] Tests (client built with `adGuardAccountClient(..., allowedHost = server.hostName, allowedScheme = "http",
  allowedPort = server.port)`): `sends the API key as ApiKey`; `sends an OAuth token as Bearer`; `expire clears the
  credential`.

### Task 3: Sign-in flow and ViewModel

**Files:** Create `viewmodel/adguard/AdGuardSignInFlow.kt`, `viewmodel/adguard/AdGuardSignInViewModel.kt`; Test
`viewmodel/adguard/AdGuardSignInViewModelTest.kt`.

**Interfaces (Produces):**
- `enum class AdGuardSignInMode { Password, ApiKey }`; `enum class AdGuardSignInStep { Credentials, Server }`
- `sealed interface AdGuardSignInError { InvalidCredentials, InvalidCode, InvalidKey, TooManyAttempts, Offline,
  NoServers, AlreadyAdded/LimitReached, StorageFailed, Unknown }`
- `data class AdGuardSignInUiState(step, mode, email, password, code, apiKey, needsCode, submitting, error,
  servers: List<AdGuardServer>, selectedServerId)` with `canSubmit`.
- `class AdGuardSignInViewModel(auth: AdGuardSignInAuth, probe: (AdGuardCredential) -> AdGuardApi, accounts:
  AdGuardAccountStore, target: AccountId?)`; `AdGuardSignInAuth` = `signInWithPassword` + `revoke` (implemented by
  `AdGuardAuthRepository`); `AdGuardAccountStore` = `admission`, `saveSignIn`, `setProfile` (implemented by
  `AccountRepository`).
- Events: `AdGuardSignInEvent.Finished`, `Cancelled`.

- [x] Tests: password success → servers loaded → step Server, default preselected; `2fa_required` → needsCode, the
  next submit sends the code; wrong code → InvalidCode and code cleared; API key trimmed and checked through the
  probe (`allServers`), 401 → InvalidKey; two submits while one runs → one request; finish saves the account
  (service ADGUARD, e-mail from `signInEmail`, activate = true) and remembers the chosen server; the same login
  twice is stored once; limit reached → LimitReached, nothing sent; cancel after a password sign-in revokes the
  refresh token; password and code are empty after success and cancel.
- Mutation: drop the single-flight guard → the double-submit test fails.

### Task 4: Sign-in screens

**Files:** Create `AdGuardSignInActivity.kt` (non-exported, `windowSoftInputMode=adjustResize`),
`ui/screens/adguard/AdGuardSignInPages.kt` (credentials page, server page); Modify `AndroidManifest.xml`,
`res/values/strings.xml`.

- Credentials page: `OnboardingTemplate` + `StandardBottomBar` like `Login`; password mode: e-mail, password
  (show/hide), code field when `needsCode` (6 digits, numeric); "Use an API key instead"; API-key mode: note
  (§4.3) + "Create a key on the AdGuard DNS website" link + key field; errors from strings.
- Server page: title "Server", "Choose the server to configure. You can change it later in Settings.", radio rows
  (`ResourceSettingRow` + `RadioButton`, name, "Default", device count), Finish.
- Previews light/dark for both pages.

### Task 5: Add account asks for the service; sign in again per service

**Files:** Modify `viewmodel/AccountsViewModel.kt` (`AccountsEvent.SignInAgain(service: DnsService)`),
`ui/screens/settings/AccountsScreen.kt` (service chooser: `BaseDialog` with two `ResourceSettingRow`s),
`ui/screens/settings/SettingsTabRouter.kt`, `MainActivity.kt` (open `AdGuardSignInActivity`); Test
`AccountsViewModelTest` (+ `a signed-out AdGuard account asks for the AdGuard sign-in`).

### Task 6: Settings main page AdGuard group, account page, servers page

**Files:** Create `viewmodel/adguard/AdGuardAccountViewModel.kt`, `ui/screens/adguard/AdGuardAccountScreen.kt`,
`ui/screens/adguard/AdGuardServersScreen.kt`; Modify `MainSettingsScreen.kt`, `SettingsViewModel` page list,
`SettingsTabRouter.kt`, strings; Test `viewmodel/adguard/AdGuardAccountViewModelTest.kt`.

- Main page, active account AdGuard: group "AdGuard DNS": "Account" (e-mail · plan) ›, "Server: <name>" ›.
- Account page: e-mail, sign-in method, plan + status, usage rows with `LinearWavyProgressIndicator` (requests,
  devices, servers, user rules, access rules), "Manage on the website", Sign out (password: revoke then local
  delete; key: local delete + note), destructive confirmation.
- Servers page: radio list (default chip, device count); tap = remember (`setProfile`), never Private DNS.
- Loading/error/refresh as the screens design §4.2; overview and servers loaded in parallel, once per open.
- Tests: loads overview and servers once; refresh reloads; failure shows the error and keeps old data; choosing a
  server calls `setProfile` only; sign-out of an OAuth account revokes then deletes; API-key sign-out deletes only.

### Task 7: Docs and verification

CHANGES entries (one per commit), PROJECT.md (files, AdGuard sign-in), AdGuard plan §0.7 (Slice 7 progress),
CLAUDE.md §15; gate; clean APK size; adversarial review (rotation, process death mid-sign-in, offline, account
removed while loading, TalkBack labels).
