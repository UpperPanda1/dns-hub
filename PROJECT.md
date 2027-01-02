# DNS Hub — project guide

The map of the code: what the app is, how ADNS (our base) is built, where everything lives, how each feature works,
how to change things, and what we are going to build. Facts carry an evidence label (CLAUDE.md §12 legend). ADNS
facts were read at tag `v2.1.9` (`76b100a`) on 2026-11-23. File paths are relative to the Kotlin package root
unless they start with `app/`: **`app/src/main/java/org/rafee_m/dnshub/`** (in ADNS: `com/eyalm/adns/`; same
sub-paths). Line numbers refer to ADNS `v2.1.9` and drift as we edit:
search for the named symbol.

## Contents

1. [The app in one page](#1-the-app-in-one-page)
2. [Architecture](#2-architecture)
3. [File map](#3-file-map)
4. [Versions and build settings](#4-versions-and-build-settings)
5. [Features: how each one works](#5-features-how-each-one-works)
6. [How to change things](#6-how-to-change-things)
7. [Porting a fix from ADNS](#7-porting-a-fix-from-adns)
8. [Roadmap](#8-roadmap)
9. [Testing and CI](#9-testing-and-ci)
10. [Known limitations and what is not verified](#10-known-limitations-and-what-is-not-verified)

---

## 1. The app in one page

ADNS has three uses (README) [src]:

| Use | Needs | What it does |
|---|---|---|
| **Private DNS client** | one-time Shizuku or ADB grant of `WRITE_SECURE_SETTINGS` | one-tap on/off of Android's Private DNS (DNS-over-TLS, no VPN), provider presets (AdGuard, Cloudflare, Google, Quad9, OpenDNS, DNSForge, HaGeZi, NextDNS, custom), Wi-Fi rules, state notification, Quick Settings tile |
| **NextDNS dashboard** | a NextDNS account | every profile setting, lists, rewrites, sharing, parental schedule, analytics, logs, setup guides — natively, through the API |
| **Both together** | both | the selected NextDNS profile *is* the Private DNS hostname (`<device>-<profileId>.dns.nextdns.io`); switching profile switches the system DNS |

**What we add** (§8): own identity; CI; **several accounts** (old app's main feature); **AdGuard DNS** as a second
managed service; app lock; our own design touches.

**What we don't add:** a VPN or DoH engine, root mode (ADNS FAQ: by design), web dashboards in WebViews, telemetry.

---

## 2. Architecture

### 2.1 Layers [src]

```
 ┌──────────────── ui/ (Jetpack Compose) ────────────────┐
 │ screens/  components/  theme/        reads StateFlow,  │
 │                                      calls VM methods  │
 └───────────────▲────────────────────────────┬───────────┘
                 │ StateFlow<XUiState>        │ fun onX()
 ┌───────────────┴──── viewmodel/ ────────────▼───────────┐
 │ AndroidViewModel, _state.update { it.copy(..) }        │
 └───────────────▲────────────────────────────┬───────────┘
                 │ ApiResult<T> / Flow        │ suspend fun
 ┌───────────────┴──── data/ ─────────────────▼───────────┐
 │ <feature>/…Repository   validation   models            │
 │ nextdns/api/ Retrofit interfaces + DTOs + interceptors │
 │ Android*Adapters.kt  (the only code touching Settings, │
 │                       Wi-Fi, prefs, notifications)     │
 └───────────────▲────────────────────────────────────────┘
                 │ pure functions, no android.* (ADNS: some data imports)
 ┌───────────────┴──── domain/ ───────────────────────────┐
 │ AppCapabilities (which tabs/screens), ApiResult,       │
 │ ProfileRole                                            │
 └────────────────────────────────────────────────────────┘
```

- **Wiring without a DI library:** `AdnsApplication.onCreate` calls `ApiClient.init(this)` (which only remembers the context) and
  creates the runtime/Wi-Fi repositories. Everything else is reached through `getInstance(context)` singletons or
  `object`s (`AppRuntimeRepositories.capabilities(context)` combines activation, provider, hostname and NextDNS
  session into one `StateFlow<AppCapabilities>`).
- **Navigation without a navigation library:** three activities — `OnboardingActivity` (first run, activation),
  `ProviderLoginActivity` (NextDNS sign-in, profile choice), `MainActivity` (tabs `MainTab.Home/Stats/Logs/Settings`;
  the Settings tab switches on `SettingsViewModel.Page`, 14 values from `MAIN` to `APPEARANCE`). The visible tabs and
  start screen come from `deriveAppCapabilities(inputs)` (`domain/AppCapabilities.kt`), a pure, tested function.
- **Ports and adapters:** logic depends on small interfaces (`PrivateDnsSettings`, `PrivateDnsControl`, Wi-Fi
  observers), implemented in `Android*Adapters.kt`. That is why `PrivateDnsController` and `WifiRuleEngine` are unit
  tested without a phone.

### 2.2 One request, end to end: flipping "Block NRDs" [src]

1. `GenericSettingsScreen` shows the rows of `NextDnsSettingRegistry.security`; each row is a
   `BooleanSettingSpec(api = ApiBinding("security", ["nrd"]), locale = …)`.
2. Tap → `ScalarSettingsViewModel` → `NextDnsSettingsRepository.patchScalarSetting(profileId, binding, value)`.
3. The repository builds the nested body from the path (`{"nrd":true}`) and calls
   `NextDnsApi.patchPageSettings(profileId, "security", body)` → `PATCH https://api.nextdns.io/profiles/<id>/security`.
4. OkHttp chain: base interceptor (User-Agent, `Accept`) → `NextDnsSessionExpiryInterceptor` (401 / 403
   `authRequired` → session expired once) → network interceptor `NextDnsApiKeyInterceptor` (adds `X-Api-Key` only for
   the two API hosts).
5. Response → `toJsonApiResult()` → `ApiResult` (an HTTP 200 carrying `errors` becomes `ServerFailure`) → state update
   → recomposition. A test (`NextDnsFeatureRepositoriesTest`) asserts the exact path and body.

### 2.3 Sign-in [src]

```
email + password (+ 2FA code)                 or      API key pasted by the user
  POST /accounts/@login  ── {"requiresCode":true} → ask for code, resend
     │ 200 + Set-Cookie
  POST /account/apiKeys (Cookie) → {key}
     └──────────────┬─────────────────────────────────────┘
          GET /profiles (X-Api-Key)  — proves the key works, lists profiles
          AccountRepository.signIn (Tink AES-256-GCM, Keystore master key: key + e-mail in the account entry)
          → the new account becomes active (ADNS: TokenManager + NextDnsSessionManager)
```

The password is never stored; `pendingKey` keeps a fresh key in memory only, so a failed verification can be retried
without logging in again. Failure kinds: `InvalidCredentials`, `InvalidTwoFactorCode`, `InvalidApiKey`, `Offline`,
`ServerUnavailable`, `Unknown` — all classified by pure, tested functions (`classifyPasswordLoginResponse`,
`mapLoginFailure`).

---

## 3. File map

Packages under `com/eyalm/adns/` [src]. Lines ≈ size.

| Package | What lives there | Key files |
|---|---|---|
| (root) | Application, 3 activities, Shizuku user service | `AdnsApplication`, `MainActivity` (467), `OnboardingActivity`, `ProviderLoginActivity`, `PrivilegedService` (AIDL `IPrivilegedService`) |
| (root, ours) | the app's own web addresses | `AppLinks` (repository; translation project = `null` for now) |
| `data/` | cross-cutting repositories | `CredentialFiles` (secret files excluded from backup), `DnsRepository` (302 lines: DNS on/off, shortcuts), `Locales` (NextDNS catalog), `AppRuntimeRepositories` |
| `data/account/` (ours) | several accounts: list, active account, encrypted per-account secrets | `AccountRepository` (list + active id + NextDNS session as `StateFlow`s; save/activate/sign out/expire; ids whose entry can't be read keep their place in `order` and are tried again at the next sign-in, 2026-12-23), `AccountEntryCodec` (entry JSON), `admitSignIn` (duplicate + limit rule), `AccountCredential`/`StoredAccount`, `AccountStorage` (`KeyValueStorage`, `SecretCipher`, `LegacyCredentialSource`), `AndroidAccountAdapters` (`AccountRepositories.getInstance`, prefs, `KeystoreAead`, `TinkSecretCipher`, legacy reader) |
| `data/network/` | HTTP clients | `ApiClient` (OkHttp clients, Retrofit instances, hosts); `nextDnsAccountClient` (`NextDnsClients.kt`: account tag → expiry check → key, the one way NextDNS clients are built); AdGuard: `adGuardAccountClient` / `adGuardAuthClient` (`AdGuardClients.kt`: account tag → `AdGuardHeadersInterceptor` (User-Agent `DNSHub/<version> (Android)`, `Accept-Language`) → credential network interceptor → token authenticator, the one way AdGuard clients are built), `AdGuardCredentialInterceptor` (+ `AdGuardCredentialSource`, `CredentialStamp`), `AdGuardTokenAuthenticator` (+ `AdGuardRefreshLocks`), `AdGuardRequestTagInterceptor`; wired 2026-12-01: `ApiClient.adGuardApiFor(id)`, `ApiClient.adGuardAuthRepository` (one lock set, one credential source for the app); `SingleSlotCache` keeps the per-account API object of the **last account asked for** (`adGuardApiFor`, `nextDnsApiFor`); all Retrofit objects share one Gson converter |
| `data/adguard/api/` (ours) | official AdGuard API (Slice 1) | `AdGuardApi` (35 operations: account, servers, settings, devices, reference lists, stats, query log), DTO files `AdGuard*Dtos.kt`, `adGuardApiCall` + `toAdGuardResult`, `AdGuardErrorParser` |
| `data/adguard/account/` (ours) | AdGuard account reads and sign-in ports (2026-12-01) | `AdGuardServer`, `AdGuardAccountOverview`/`AdGuardUsage`/`AdGuardPlan`; `signInEmail()` (user e-mail, else the `OWNER` entry of `accounts`), `allServers()` (v2 cursor paging, default first, max 20 pages), `accountOverview()` (limits + licence in parallel); `AdGuardSignInAuth`/`AdGuardAccountStore`/`AdGuardSignInProbe` ports |
| `data/adguard/device/` (ours) | AdGuard devices (2026-12-13) | `AdGuardDevice`/`AdGuardDeviceType` (nine types, unknown → `Other`; no auth URLs kept), `adGuardDeviceNameError` (trimmed, 1–64), `devicesOf(serverId)` (v2 cursor, 100 a page, max 20 pages; skips devices without id or of another server), `createDevice`, `deviceUsage` (`account/limits.devices`), `adGuardPrivateDnsHostname` (Private DNS host from `dns_over_tls_url` only); device page (2026-12-15, `AdGuardDeviceDetailCalls.kt`): `deviceDetail` (device + DoT/DoH/DoQ, only plain addresses without a login), `dedicatedAddresses`, `deviceLastActivity(serverId)` (`stats/devices`, 90 days, cursor), `setDeviceProtection`, `changeDevice` (`AdGuardDeviceChange` name/type/server: one field per PUT; names checked first), `removeDevice` |
| `data/adguard/settings/` (ours) | AdGuard server settings (2026-12-17, Slice 8.1; 2026-12-18, Slice 8.1b) | `AdGuardServerSettingsSnapshot` (every value of one read, `null` = unknown; a list with an entry the app can't read is unknown, never shorter; `toSnapshot()` is the only reader of the DTO), `AdGuardSettingRegistry` (on/off rows per page, `security` = the Security switch + four protections under `safebrowsing_settings`, `read(snapshot)` → `Map<AdGuardSettingId, Boolean?>`; list rows `lists`: user rules, blocklists, blocked services, three access lists), `AdGuardBooleanSetting.body(value)` (only the changed field, nested: the PUT is partial), `serverSettings` / `setServerSetting` (`AdGuardServerSettingsCalls.kt`), `editServerList` (`AdGuardServerListEdit.kt`: the only list write; fresh read under the lock, unknown list refused, complete list sent, re-read; outcome `AdGuardListEdit`), `AdGuardServerWrites` (one `Mutex` per account and server, in `ApiClient`, shared by every screen that writes server settings); `userRulesEnabled` row (2026-12-18). Rule logic: `domain/adguard/AdGuardUserRules.kt` (2026-12-18, Slice 8.5: a stored rule read as the website shows it, `!rule<rule>` = switched off; the dialog's four types and checks; the list edits `addUserRule` / `replaceUserRule` / `removeUserRule` / `setUserRuleOn` for `editServerList`); counter `userRulesUsage()` in `data/adguard/account/AdGuardAccountReads.kt`; Blocklists (2026-12-19, Slice 8.6): `AdGuardBlocklists.kt` (`blocklistCatalog()` reads `v2/filter_lists` into `AdGuardBlocklist`, entries without id or name left out; `AdGuardBlocklistEdits` setEnabled/add/remove by `filter_id` for `editServerList`), registry row `filterListsEnabled` (`blocklists`); Parental (2026-12-19, Slice 8.7 Task 3): registry rows `parental` (switch + adult sites, safe search, YouTube), list row `pauseSchedule` (three-level path; `AdGuardListSetting` takes a `path` since then), snapshot `Parental.schedule` (unknown when a day can't be sent back whole), `AdGuardWebServices.kt` (`webServiceCatalog()`: official `web_services` → `AdGuardWebService(id, name)`, icons dropped; `setServiceBlocked` for `editServerList`); schedule rules `domain/adguard/AdGuardSchedule.kt` (pure: `checkPause` with the split at midnight, inclusive overlap, 5 a day; edits `addPause` / `editPause` / `removePause`; `adGuardWeek`, `canAddPause`) |
| `viewmodel/adguard/`, `ui/screens/adguard/`, `AdGuardSignInActivity` (ours) | AdGuard sign-in, account page, servers page (2026-12-01), devices page (2026-12-13), device page (2026-12-15), Security page (2026-12-17) | `AdGuardSignInViewModel` (password + 2FA or API key → probe → choose server → save; signing in again keeps the server and finishes by itself, a replaced token pair is revoked, 2026-12-23), `AdGuardSessionViewModel` (2026-12-23: the "session expired" dialog in `MainActivity`; the active account went from signed in to signed out), `AdGuardAccountViewModel` (overview + servers, loaded once per account when a page opens), `AdGuardDevicesViewModel` (devices + usage + last activity per account and server, read again quietly when the page is shown again; "This phone" from the phone's setting; Add device with a fresh limit check, one at a time), `AdGuardDeviceViewModel` (2026-12-15: one device's page; device, dedicated addresses, activity and servers read at once per account and device, again quietly when shown again; protection/name/type/server/remove one write at a time, the re-read wins; Use on this phone through `AdGuardPhoneDnsWriter`, once however often tapped), `AdGuardSignInPages.kt`, `AdGuardAccountScreens.kt`, `AdGuardDevicesScreen.kt` (a row opens its device), `AdGuardDeviceScreen.kt` (Settings page `ADGUARD_DEVICE`, the device id in `SettingsViewModel.adGuardDeviceId`); `AdGuardServerSettingsPage` (2026-12-18: the logic every server-settings page shares, a plain class run in its ViewModel's `viewModelScope`: one read per account and server, quiet refresh, one change at a time, the switch moves at once, write and re-read under `AdGuardServerWrites`, the re-read wins, answers for another account or server dropped; `editList` for list changes through `editServerList`, with a message per outcome), `AdGuardSettingsPageViewModel` (the Security page on it), `AdGuardSecurityScreen.kt` (Settings page `ADGUARD_SECURITY`), `AdGuardSettingsPageParts.kt` (spinner/error items, notice card and failure messages shared by the settings pages), `AdGuardUserRulesViewModel` + `AdGuardUserRulesScreen.kt` + `AdGuardUserRuleDialog.kt` (2026-12-18, Settings page `ADGUARD_USER_RULES`); `AdGuardSettingsErrors.kt` (what a failed settings read or write shows, shared by every settings page); `AdGuardBlocklistsViewModel` + `AdGuardBlocklistsFlow.kt` (2026-12-19: settings and catalog read together, master switch and list edits one at a time, the re-read wins; pure page model: added lists, summary, catalog sections, unknown ids; on `AdGuardServerSettingsPage` since 2026-12-19, Slice 8.7 Task 1, whose optional catalog read and pending list edit (`shownList`) it uses), `AdGuardBlocklistsScreen.kt` (pages `ADGUARD_BLOCKLISTS` and `ADGUARD_BLOCKLIST_CATALOG`, one shared ViewModel); `AdGuardParentalViewModel` + `AdGuardParentalFlow.kt` (2026-12-19, Slice 8.7: on `AdGuardServerSettingsPage` with the services catalog as second read; four switches, service switches through `editServerList`; pure rows, search, count) + `AdGuardParentalScreen.kt` (pages `ADGUARD_PARENTAL`, `ADGUARD_PARENTAL_SERVICES`; categories open the website) + `AdGuardPauseScheduleScreen.kt` (page `ADGUARD_PARENTAL_SCHEDULE`: week, pause dialog with ADNS's time picker, remove; read-only with a website link when the schedule is unknown); shared page parts gained `AdGuardSearchField`, the notice card's optional action and `adGuardServerSettingsUrl`; `ui/components/LetterBadge.kt` (ADNS's letter fallback from `ListIconView`, now shared; D13); `ApiClient.adGuardProbeApi` + `FixedAdGuardCredentialSource` check a credential before it is stored |
| `data/adguard/web/` (ours) | the calls of AdGuard's own website (2026-12-23, D23): undocumented, password sign-ins only (`Account.hasAdGuardWebApi`) | `AdGuardWebApi` (the only place a `/api/v1/` path may stand; `AdGuardWebApiPathsTest` checks each against `tools/adguard-api/`), its DTOs without icon addresses; `ApiClient.adGuardWebApiFor(id)` |
| `domain/adguard/AdGuardServerGroup.kt`, `viewmodel/adguard/AdGuardServerGroupViewModel.kt`, `ui/screens/adguard/AdGuardServerGroup.kt` (ours) | The server's rows on the Settings tab (2026-12-26, Slice 8.3) | One more `AdGuardServerSettingsPage`: rows = `AdGuardSettingRegistry.pageSwitches`, catalog = the account's servers (number of devices). A page's switch: `SettingsNavigationEntry.switch` in `MainSettingsScreen`. Whether a server filters anything: `AdGuardServerSettingsSnapshot.filtersNothing()`, also used by Home and the device page. Switching User rules or Access on reads their entries first |
| `domain/adguard/AdGuardAccess.kt`, `viewmodel/adguard/AdGuardAccessViewModel.kt`, `ui/screens/adguard/AdGuardAccess{Screen,Dialog}.kt` (ours) | Access settings (2026-12-25, Slice 8.4) | Pure rules: `buildAccessEntries` (typed or pasted lines → what is stored, or the first wrong line), `adGuardAccessRow` (what an entry covers), `accessRisk(before, after, host)` and `userRulesCutOff(…)` (does a change lock out? always the state before and after, never one entry). The ViewModel offers `risk(change)` and `apply(change)`, the screen asks in between with `AdGuardLockoutDialog`, which User rules (`cutsOff`) and the log's details use too. `AdGuardRulesCounter`: the "7 of 100" of Access and User rules. **To ask before another change:** describe it as a change, compare the state before and after with one of the two functions, show the dialog |
| `domain/adguard/AdGuardRuleText.kt`, `viewmodel/adguard/AdGuardRules{Bulk,Editor}.kt`, `viewmodel/adguard/{,Android}AdGuardDocuments.kt`, `ui/screens/adguard/AdGuardRules{FileParts,ImportDialog,EditorScreen,TextField}.kt` (ours) | User rules as text (2026-12-26, Slice 8.5b) | `adGuardRuleLines` (any text → clean rules and the lines that can't be stored), `adGuardRuleImport` (what an import would do), `replaceAllUserRules` (the whole list, only while AdGuard has the one the user saw: *Replace*, *Save*, *Undo*). `AdGuardDocuments` reads and writes files chosen in Android's picker |
| `domain/adguard/AdGuardAdvanced.kt`, `ui/screens/adguard/AdGuardAdvanced{Screen,Dialogs}.kt`, `AdGuardLinkSheet.kt` (ours) | Advanced settings and link generator (2026-12-25, Slice 8.2) | Pure rules: `checkBlockingAnswer`, `parseBlockTtl`, `autoConnectLink` (off, empty, invalid or the link). No ViewModel of its own: `AdGuardSettingsPageViewModel` with the rows `AdGuardSettingRegistry.advanced`. **A setting that is neither a switch nor a list** is an `AdGuardValueSetting` (how to read it, how a copy of the settings with another value looks, the body), changed with `page.setValue`. **Whether a link may be shown:** only `AdGuardSettingsPageUiState.linkState`, never the switch's value (it may be just tapped, or old: `outdated`) |
| `domain/adguard/AdGuardServers.kt`, `AdGuardNames.kt`, `data/adguard/account/AdGuardServerCalls.kt`, `viewmodel/adguard/AdGuardServers{ViewModel,UiState}.kt`, `AdGuardChosenServerCheck.kt`, `ui/screens/adguard/AdGuardServersScreen.kt`, `AdGuardServerDialogs.kt` (ours) | Servers: numbers, create, rename, delete (2026-12-25, Slice 8.8) | Pure rules: `serverDeletion` (which devices move, which are lost, what happens to this phone), `chosenServerAfter` (is the configured server gone or renamed; a list older than the choice has no say), `adGuardNameError`. `moveDevices` moves the devices **before** a server is deleted, because AdGuard leaves those it moves itself unfiltered. `checkChosenServer` is used by Home and Servers after every read of the list |
| `domain/adguard/AdGuardAppleProfile.kt`, `viewmodel/adguard/AdGuardProfileViewModel.kt`, `ui/screens/adguard/AdGuardProfileScreen.kt` (ours) | The profile for iPhone, iPad, Mac and Apple TV (2027-01-01, W3) | Encryption type, excluded Wi-Fi networks and domains (`addProfileEntries` checks what AdGuard doesn't), as a file (official, read before "Save as" opens) or as a link (private). `AdGuardProfileReady`: what the page opens once |
| `domain/adguard/AdGuardSetUp.kt`, `data/adguard/device/AdGuardSecretAddress.kt`, `viewmodel/adguard/AdGuardDohPassword.kt`, `AndroidAdGuardDocuments.kt`, `ui/screens/adguard/AdGuardDohPasswordGroup.kt`, `AdGuardSetUpSheet.kt` (ours) | Device extras (2026-12-26, Slice 8.9) | `AdGuardSecretAddress`: an address with a password that prints as asterisks. `AdGuardDohChange` with `isShownBy` (did the read after it show it?) and `afterUnclear` (the worse case). `setUpWays` (which address suits which device; nothing while "Deny other protocols" is on). `AdGuardDeviceViewModel` and the Devices page have the numbers (`deviceCounts`) and `lastProtocol` |
| `domain/adguard/AdGuardDomainCheck.kt`, `data/adguard/settings/AdGuardDomainChecks.kt`, `data/adguard/web/AdGuardWebFilteringDtos.kt`, `viewmodel/adguard/AdGuardDomainCheckViewModel.kt`, `ui/screens/adguard/AdGuardDomainCheckScreen.kt`, `viewmodel/SettingsDetour.kt` (ours) | Check a domain (2026-12-27, Slice 8b.3) | Pure rules: `checkableDomain` (typed or pasted text → the name to ask), `adGuardDomainVerdict` and `adGuardAccessVerdict` (what an answer, or none, means), `adGuardCheckWay` (which page holds the reason; a new `AdGuardLogSource` must be added there). One request in the usual case; switches and Access are read only when the answer needs them. `SettingsDetour` lets Back return to the page that sent the user somewhere: `SettingsViewModel.backFromAdGuardPage`; a new page the check leads to needs it too |
| `domain/adguard/AdGuardCustomLists.kt`, `AdGuardReport.kt`, `data/adguard/settings/AdGuardCustomListCalls.kt`, `data/adguard/web/AdGuardWebCustomListDtos.kt`, `viewmodel/adguard/AdGuardCustomLists.kt`, `AdGuardOwnLists.kt`, `ui/screens/adguard/AdGuardCustomListDialog.kt`, `AdGuardBlocklistSheet.kt`, `AdGuardOwnListDialog.kt` (ours) | The account's own blocklists (2026-12-28, Slice 8b.2) | Pure rules: `listAddressProblem`, `exceptionOffer`, `keepsOpen`, `userRulesRisk`, `blockingReportUrl`. `AdGuardCustomLists` holds the "Add" form with its login (never saved or printed), edit, remove, update; `keepAdGuardOpen` writes the exception before a list goes on. Whether a list works: `AdGuardCustomListState`, read with the catalog |
| `data/adguard/settings/AdGuardSettingsFileCalls.kt`, `AdGuardSettingsFiles.kt`, `data/adguard/web/AdGuardWebSettingsDtos.kt`, `domain/adguard/AdGuardImportRisk.kt`, `viewmodel/adguard/AdGuardServerActionsViewModel.kt`, `AdGuardServerActionsUiState.kt`, `ui/screens/adguard/AdGuardServerActionsScreen.kt`, `AdGuardServerActionsDialogs.kt` (ours) | Server actions (2026-12-29, Slice 8b.4a) | Export, import, reset, undo. `completeSettingsFile` lays a file over the server's current export, because AdGuard takes a missing switch for "off"; the file is read into the same `AdGuardServerSettingsSnapshot` as every settings answer, so gates and registry work on it. Every change: read, compare with what the question was about, write, read again. A new switch in the registry needs a name in `SWITCH_TITLES` (a test says so) |
| `domain/adguard/AdGuardKeeping.kt`, `data/adguard/account/AdGuardAccountSettings.kt`, `viewmodel/adguard/AdGuardAccountSettingsViewModel.kt`, `AdGuardAccountSettingsUiState.kt`, `ui/screens/adguard/AdGuardAccountSettingsPart.kt`, `AdGuardTimezoneScreen.kt`, `AdGuardKeepingNotice.kt` (ours) | What the account keeps (2026-12-30, Slice C6.1) | `AdGuardKeeping` answers what every page needs: `logsNothing`, `counting`, `spans`, `ranges`, `losesWith`. Logs, Stats and Home read it beside their numbers and show `AdGuardKeepingNotice`. A new account setting is a case of `AdGuardAccountChange` with its body and `isIn`; `send` believes only the settings read again. `pageLeft` ends a look or a question, never a change that was sent |
| `data/adguard/logs/AdGuardLogExport.kt`, `viewmodel/adguard/AdGuardLogExportViewModel.kt`, `ui/screens/adguard/AdGuardLogExportPart.kt` (ours) | The log as a file (2026-12-31, Slice C6.2) | `exportLog` hands the file on while it arrives (`@Streaming`), and only once it has begun to: opening a file empties it, and an older one mustn't be lost for a failed try. `AdGuardDocuments.write(…, InputStream)` leaves a whole file or an empty one (`copyWholeOrEmpty`). Kept by account, so it goes on when another one is chosen |
| `domain/adguard/AdGuardRequestLimit.kt` (ours) | The month's requests (2027-01-01, W1) | Fine, nearly or used up, and the day it starts again. `adGuardPhoneStatus` and `adGuardServerProtection` ask for it: used up comes before the switches, unknown promises nothing |
| `domain/adguard/AdGuardLinking.kt`, `data/adguard/web/AdGuardLinkIpApi.kt`, `AdGuardWebDeviceDtos.kt`, `data/adguard/device/AdGuardLinkedIp.kt`, `data/network/PhoneNetworkSource.kt`, `viewmodel/adguard/AdGuardLinkedIpViewModel.kt`, `AdGuardLinkedIpUiState.kt`, `ui/screens/adguard/AdGuardLinkedIpScreen.kt`, `AdGuardLinkedIpDialogs.kt` (ours) | Linked IPv4 address and DDNS (2027-01-01, Slice C6c) | For a TV or router without encrypted DNS. Linking goes to a host of its own, `linkip.adguard-dns.com`, through `adGuardLinkClient`: no credential, no redirect. `linkDoubts` says what is asked before (not at home, another device loses the address, the device wants a password); `lookAndLink` looks again after every yes. What was linked comes from the device read again. Opened from the device's page and from "Set up this device" |
| `domain/adguard/AdGuardClear.kt`, `data/adguard/settings/AdGuardClearCalls.kt`, `data/adguard/web/AdGuardWebOperationDtos.kt`, `viewmodel/adguard/AdGuardClearViewModel.kt`, `ui/screens/adguard/AdGuardClearHost.kt` (ours) | Clear logs and statistics (2026-12-29, Slice 8b.4b) | One question for four pages: a page takes `adGuardClearViewModel("place")`, calls `ask(what, scope)` and puts `AdGuardClearHost` beside its content. `canClear` says what an API key can do. AdGuard clears on the side; the call asks until the job is done. *Remove all devices* is in `AdGuardServerActionsViewModel`. `AdGuardIrreversibleRow` is the red row for what can't be undone |
| `ui/motion/AppMotion.kt`, `ui/motion/GentleOverscroll.kt`, `ui/components/SteadyTabPadding.kt`, `ui/components/LoadingSign.kt` (ours) | How the app moves (2026-12-31, Slice F1) | `setAppContent` (in place of `setContent`) makes the window's recomposer with `AppMotionScale`: 0 with *Reduce animations*, else Android's own speed; dialogs, sheets and menus inherit it. `LocalReduceAnimations` for what isn't a Compose animation, `allowsMotion` for loops of one's own (`DnsSwitch`). `GentleOverscrollEffect`: the stretch at the end of every list, Android's size with a softer spring, provided by `AdnsTheme`. `steadyTabPadding`: the room for the tab bar stays while the bar is hidden |
| `domain/account/AccountOrder.kt`, `ui/screens/settings/AccountSwitcher.kt`, `AccountOrderScreen.kt`, `RowDrag.kt` (ours) | Changing accounts and their order (2026-12-31, Slice F1) | `inOrder` sorts; the custom order is the order `AccountRepository` stores (`reorder`; unreadable accounts keep their place, new ones come last); which order counts is in `AppearancePreferences`. `AccountSwitcher` hangs the list from whatever is drawn as its anchor, with `AccountChoices` from `MainActivity`, which also answers `AccountsEvent.SignInAgain`. `RowDrag` drags rows of a `LazyColumn` without a library: `dropTarget` and `edgeScroll` are its rules |
| `data/adguard/logs/`, `domain/adguard/AdGuardLog.kt` (ours) | AdGuard query log (2026-12-23, Slice 10.1) | `logPage()` twice, for the website's log and the official one, both → `AdGuardLogEntry`; `adGuardLogResult` (status **and** source decide "Blocked"), `plusLogEntries` (folds the lookups of one visit into an `AdGuardLogRow` with a unique key). Slice 10.2: `domain/adguard/AdGuardLogFilter.kt` (what the user chose → `AdGuardLogQuery`, what is asked), `newerLogEntries` (new requests), `AdGuardLogChoices.kt` (what the filters offer). Slice 10.3: `domain/adguard/AdGuardLogRules.kt` (which own rule decides about a site **now**, what to offer, the list edits and their undo, domain levels), `AdGuardLogRuleViewModel` (always the **row's** server, writes through `editServerList`), `AdGuardLogRuleHost` / `AdGuardLogRuleParts` (details, Create rule, message with Undo), `data/network/PublicSuffix.kt` (OkHttp's own suffix list) |
| `data/adguard/stats/`, `domain/adguard/AdGuardStats.kt` (ours) | AdGuard statistics (2026-12-23, Slice 9a) | `stats()` twice: the website's `stats/general` in one call, or seven official calls in parallel (one that fails costs only its card), both → `AdGuardStats`; `forStatsPick` (which log filter shows the requests behind a number, `null` = not tappable), `labelMillis` (the account's days in the phone's time zone). The filter is the log's own `AdGuardLogFilter`. Shared pieces: `AdGuardFilterChoicePage` (both sheets), `TotalQueriesCard` and `StatCardShell` (both Stats tabs), `webFallback()` (both ViewModels). Slice 9b (2026-12-24): `websiteStats()` = the website's page plus its two lists from where they are complete; `AdGuardStatsLists.kt` and `AdGuardStatsListReads.kt` (**all** companies and destinations, at most five pages of 1,000, `complete = false` when cut; `sortedFor`), `siteOf` (`data/network/PublicSuffix.kt`: the id of a company without a name) |
| `data/adguard/auth/` (ours) | AdGuard sign-in (Slice 2) | `AdGuardAuthApi` (password/2FA, refresh, revoke), `AdGuardAuthRepository`, `classifyPasswordGrant`, `AdGuardCredential`, `AdGuardSignInOutcome`, `AdGuardRefreshResult` |
| `data/nextdns/api/` | NextDNS endpoints and DTOs | `NextDnsApi` (main), `NextDnsCookieAuthApi`, `NextDnsApiKeyAuthApi`, `NextDnsIpv4Api`, `NextDnsLinkIpApi`, interceptors, `NextDnsErrorParser`, `NextDnsResponseMapper`, `NextDnsApiCall` |
| `data/nextdns/<feature>/` | one folder per NextDNS area | `auth/`, `settings/` (registry), `resources/` (lists), `analytics/`, `logs/`, `rewrites/`, `access/`, `recreation/` (parental schedule), `setup/`, `profile/`, `trackers/`, `connection/` (test.nextdns.io), `model/` (flags, favicons) |
| `data/provider/` | DNS provider presets and selection | `DnsProviderCatalog`, `PrivateDnsHostname`, `ProviderSelectionRepository` (+ `ProviderSelectionMigration`: decoder with a format version; ADNS's old ids are no longer translated, 2026-12-01) |
| `data/dns/` | Private DNS control | `PrivateDnsController` (write + verify), `DnsConfigurationRepository`, `DnsDisableBehaviorRepository` |
| `data/activation/` | onboarding / permission state | `ActivationModels` (`ActivationMode`, `ActivationState`), repository, `ActivationMigration` (format version only: no version = fresh install, 2026-12-01) |
| `data/wifi/` | Wi-Fi rules | `WifiRuleEngine` (pure decisions), `WifiRuleCoordinator`, store, observer |
| `data/runtime/` | notification + foreground service plan | `RuntimeMonitoringRepository`, `RuntimeServicePlan`, notification factory |
| `data/appearance/`, `data/localization/` | theme and language prefs | `DarkModePreference` (system/light/dark/OLED), `ColorSchemePreference` (incl. dynamic), `LocaleCatalog` |
| `domain/` | pure rules | `AppCapabilities`, `AppCapabilityRepository`, `ApiResult` (shared by both services; moved from `nextdns/` 2026-11-28), `nextdns/ProfileRole`, `adguard/AdGuardProblem`, `account/AccountId` |
| `services/` | Android components | `AdnsTileService`, `BootReceiver`, `DnsRuntimeService`, `ToggleReceiver` |
| `viewmodel/`, `viewmodel/nextdns/` | state holders | `MainViewModel` (update check), `SettingsViewModel` (pages; follows the active account), `AccountsViewModel` (Change Account), `ProviderLoginViewModel` + `ProviderLoginFlow` (`ProviderLoginPurpose`), one VM per NextDNS screen; `nextdns/ProfileListActions` (2026-12-23: creating and removing a profile, tied to the account the action started on) |
| `ui/screens/`, `ui/screens/settings/`, `ui/screens/onboarding/`, `ui/screens/providerLogin/` | screens | `HomeScreen`, `StatsScreen`, `LogsScreen` (727), `GenericSettingsScreen` (539), `GenericListScreen` (807), `SetupScreen` (864), `AccountsScreen` (Change Account) |
| `ui/components/` | reusable composables | `ExpressiveCard`, `DnsSwitch`, `WavyLineChart`, `SegmentedSettingRows` (`selected` = one of several, `checked` = switch or tick, `highlighted` = colour only: this decides what TalkBack says), `AdnsPullToRefresh`, `TabSnackbarHost` (a main tab's messages, above the tab bar), dialogs (`dialogs/TimePickerDialog.kt`: ADNS's 24-hour `TimePickerDialog` and `TimeSelectionButton`, shared by NextDNS Recreation time and the AdGuard pause schedule, 2026-12-19) |
| `ui/theme/` | colours, typography | `Color.kt` (107 lines), `Theme.kt` (`AdnsTheme`), `Type.kt` |

Other paths: `app/src/main/assets/locales/nextdns/*.json` (NextDNS's strings, 2.5 MB) · `app/src/main/res/values*/`
(our strings; 42 `values-*` folders incl. `values-night`) · `app/src/test/java/…` (224 tests) · `app/src/test/resources/nextdns/` (fixtures) ·
`app/proguard-rules.pro` · `fastlane/metadata/android/en-US/` · `.github/workflows/release.yml` · `latest.md` (release
notes; pushing a change to it on `master` releases).

---

## 4. Versions and build settings

| Setting | Value [src] | Note |
|---|---|---|
| Gradle / AGP / Kotlin | 9.4.1 / 9.2.1 / 2.2.10 | `gradle/wrapper/gradle-wrapper.properties`, `gradle/libs.versions.toml` |
| compileSdk / minSdk / targetSdk | 36.1 / 27 / 36 | `compileSdk { version = release(36) { minorApiLevel = 1 } }` |
| Java | source/target 11; JDK 21 in ADNS's release workflow | |
| Flavors | `normal` (update check), `foss` (none) | dimension `version`, `BuildConfig.IS_FOSS` |
| Release | R8 + resource shrinking; `dependenciesInfo` excluded (reproducible) | |
| applicationId / package | **`org.rafee_m.dnshub`** (debug `.debug`); ADNS: `com.eyalm.adns` | renamed 2026-11-23 |
| Version | **`versionCode 1`, `versionName "0.1.0"`** (ADNS was 23 / 2.1.9) | new app id = new app |
| Lint | **gate**: `warningsAsErrors` + `app/lint-baseline.xml` (34 + 1 hint from ADNS) | CLAUDE.md §6 |

---

## 5. Features: how each one works

### 5.1 Activation and Private DNS control [src]

- `ActivationMode.PrivilegedDnsControl`: Shizuku runs `PrivilegedService.grantWriteSecureSettings(ourPackage)` → `pm
  grant <pkg> android.permission.WRITE_SECURE_SETTINGS` (refuses any other package). The steps are one cancellable sequence,
  `shizukuActivation` (`viewmodel/ShizukuActivationFlow.kt`, tested), over `ShizukuGateway`/`AndroidShizukuGateway` (`data/activation/`); the
  result is read from Android. ADB alternative: the user runs
  the same `pm grant`. Afterwards no Shizuku is needed.
- `ActivationMode.DashboardOnly` (stored as ADNS's `nextdns_control_only`): no permission; Settings first and no Home tab, except with a signed-in AdGuard
  account: Home first, with the account's part only (`homeShowsPhone = false`).
- `PrivateDnsController.enable(hostname)` normalises the hostname, writes `private_dns_specifier` then mode
  `hostname`, then **reads back** and returns `Success` / `Rejected` / `PermissionMissing` / `MissingHostname` /
  `Failure`.
- Shortcut/tile/receiver toggles: the launcher shortcut starts the **non-exported** `services/ShortcutToggleActivity`
  (no UI), which hands the toggle to `ToggleReceiver` (also non-exported; the notification button uses it too) and
  opens the app; `AdnsTileService` toggles itself. `MainActivity` reacts to no action (fixed 2026-12-01, C10; ADNS let
  any app toggle through it). `ManifestExportContractTest` pins the exported components. See CLAUDE.md §11.
- Disable behaviour: `Automatic` (opportunistic) or `Off`.

### 5.2 NextDNS session and profiles [src]

- Keys and e-mails live in the account store (§5.3). ADNS's single-key `TokenManager` and its one-time migration were
  removed 2026-12-01 (DNS Hub is a new app: fresh installs only).
- `NextDnsSessionManager.state` = `AccountRepository.nextDnsSession` (the **active** account): `SignedOut` / `Active`
  / `Expired`. A refused key expires only its own account, and only if it is still that account's key.
- Two "current profiles": the profile the active account **manages** (`currentProfileId()`, remembered per account;
  Settings, Stats, Logs and the capabilities follow it) and the profile **this phone uses**
  (`privateDnsProfileId()`, parsed from `adns_settings` → `enhanced_url`; the device-name editor edits it).
  **Choosing vs using (Slice 5, owner 2026-12-01):** tapping a profile in NextDNS settings only chooses what the
  account **configures** (`SettingsViewModel.setProfile` → `rememberProfile`); Private DNS is untouched. The
  connection card's **"Use on this phone"** button (`PhoneProfileUseRow`, decided by the pure `phoneProfileUse` in
  `domain/nextdns/`) puts it on the phone (`useProfileOnThisPhone` → `NextDnsProfileRepository.useOnThisPhone`); it is
  shown only with the permission to change Private DNS. "The phone uses this profile" = provider NextDNS **and** the
  saved hostname's profile matches. The device-name editor shows only on the page of the profile the phone uses.
  Setup and sign-in (`selectProfile`) still apply at once; deleting the profile the phone uses picks a fallback. Device name in the hostname shows in NextDNS logs. Roles (`ProfileRole`) limit editing on shared
  profiles (`editable` flags in ViewModels).
- Sign-in runs in **two** places sharing `ProviderLoginViewModel`: `ProviderLoginActivity` and `OnboardingActivity`'s
  `OnboardingStep.ProviderLogin`. `NextDnsAuthRepository.persistSession` stores the verified key in the account store
  (matching e-mail or key → that account) **before the profile is chosen** and returns only the `AccountId`; the key
  never reaches the ViewModel. API-key accounts have no e-mail; the UI shows `R.string.api_key_account`.
- **Purposes** (`ProviderLoginPurpose`, intent extra `ProviderLoginPurpose.EXTRA`, read from the `SavedStateHandle`):
  `SetUp` (onboarding; until 2027-01-02 Change Provider too; activates at sign-in, the profile is applied to Private DNS, success screen),
  `AddAccount` (stored inactive, activated when the profile is chosen; profile step uses
  `ApiClient.nextDnsApiFor(id)`; no Private DNS write, no success screen), `SignInAgain` (session-expired dialog;
  e-mail prefilled; completes at once if the remembered profile still exists; no Private DNS write). A 21st account
  is refused **before** any network call (`AccountRepository.admission`).
- Tabs and settings pages follow the **active account**, not the phone's Private DNS (Slice 5, owner 2026-12-01):
  Stats/Logs exist while the active NextDNS account is signed in and has a profile, or the active AdGuard account is signed
  in and has a server (`AppCapabilities.statsService` / `logsService` say whose; Slices 9a, 10.1); "NextDNS settings" and its
  pages while the active account is a NextDNS account (`AppCapabilities.showNextDnsSettings`); Change Account is
  always shown. `DashboardOnly` is offered as soon as there is an account of **either** service, signed in or not
  (`AppCapabilities.canUseDashboardOnly`) and never forces the Activation screen, even without an account
  (`deriveAppCapabilities`, 2026-12-23).

### 5.3 Several accounts (NextDNS built 2026-11-28; design `docs/superpowers/specs/2026-11-28-several-accounts-design.md`)

Up to **20** accounts (`MAX_ACCOUNTS`). In ADNS three things assumed one account: `TokenManager` (one key),
`NextDnsSessionManager` (one state), `ApiClient` (one `apiKeyProvider`). What each is now:

| Piece | Today | Target |
|---|---|---|
| Account model | implicit | **built 2026-11-28:** `Account(id, service, email, profileId, profileName, signedIn)` (`domain/account/`, no secret, `toString()` hides the e-mail); the list and the active id live in `AccountRepository`. No separate label: the row shows the e-mail, or "API Key Account" |
| Sign-in | auth repository writes the global store before the profile step | **built 2026-11-28:** the auth repository stores the key as an account (matching e-mail or key → that account) and returns its `AccountId`; `ProviderLoginPurpose` decides activation and whether Private DNS is written |
| Secrets | `TokenManager` one key | **built 2026-11-28:** `AccountRepository` (`data/account/`), prefs file `accounts`: `order`, `active`, one `entry.<id>` = Base64(Tink AEAD(JSON), associated data = id) holding e-mail, profile, AdGuard account id and credential (NextDNS key, AdGuard key or OAuth pair). One shared Keystore AEAD (`KeystoreAead`). No migration from ADNS's single key (removed 2026-12-01: fresh installs only) |
| Session | singleton; a late 401 can delete a new key | **built 2026-11-28:** `NextDnsSessionManager.state` = the active account's session from the store; `unauthorized(account, keySent)` expires that account only if `keySent` is still its key; the "sign in again" dialog only for the active account |
| HTTP | one client, global key provider | **built 2026-11-28:** `ApiClient`'s client tags every call with the account active when it starts (`NextDnsAccountTagInterceptor`); key and expiry look the account up by the tag; `ApiClient.nextDnsApiFor(id)` gives a client fixed to one account. AdGuard uses per-account clients (`AdGuardRequestTagInterceptor`) with the same tag type |
| Capabilities | tabs depend on Private DNS = NextDNS | **partly built 2026-11-28:** Stats/Logs need the NextDNS provider **and** a profile remembered for the active account. Dashboards without NextDNS as provider: AdGuard plan Slice 5 |
| Profile selection | from Private DNS hostname, writes system DNS | **built 2026-11-28:** per account: last chosen profile (`currentProfileId`), separate from the phone's Private DNS profile (`privateDnsProfileId`). Choosing a profile only configures it; **"Use on this phone"** writes Private DNS (2026-12-01); **switching accounts never does** |
| UI | — | **built 2026-11-28:** Settings → "Provider settings" → **Change Account** ("Change the account to use"), right below Change Provider, always shown (since 2026-12-01; before: only with the NextDNS provider). `AccountsScreen` (`ui/screens/settings/`, built like Change Provider: title, explanation, one radio row per account with "NextDNS · <profile>" or "Signed out · tap to sign in", **Add account** button, disabled at 20 with the reason). `AccountsViewModel` (plain `ViewModel` + factory). Tapping a signed-out account makes it active and opens `SignInAgain`; its bin removes it from the phone (2026-12-23; signed-in accounts log out on their own page); Add account opens `AddAccount` |

Backup and device transfer exclude `accounts.xml` with the other credential files (`CredentialFiles.ALL`).

Races (old app's lessons) and how they are handled: a request keeps the account it started with (tag), and
`SettingsViewModel` drops profile lists of the previous account (generation counter, `profileSessionAfterAccountSwitch`);
profile actions with several calls name the account they started on (`ProfileListActions`, 2026-12-23);
signing out of the active account activates the next one, and every screen follows `AccountRepository.active`;
account A's expiry while B is active only marks A "Signed out" (no dialog, B untouched).

### 5.4 AdGuard DNS (in progress; plan `docs/superpowers/plans/2026-11-26-adguard-dns-integration.md`, revised 2026-11-28)

**Built 2026-12-01 (first screens):** Settings → Change Account → Add account → "NextDNS or AdGuard DNS" → AdGuard
sign-in (e-mail + password + 2FA, or API key) → choose the server to configure; Settings shows "AdGuard DNS
Settings" (account page: e-mail, sign-in method, plan, usage bars, website link, Logout that revokes a password
sign-in's token) and "Server" (choose the server; never writes Private DNS). **Built 2026-12-13 / 12-15:** Settings →
Devices (list with last activity, requests and blocked, Add device) and each device's page (protection, "Use on this phone", "Set up this device", numbers, DoH with a password, type, name,
server, addresses, remove). **Built 2026-12-17 (Slice 8.1):** Settings → Security (the Security switch and its four
protections) on the settings write path every later page reuses (`data/adguard/settings/`: registry rows, one-field
bodies, one write at a time per account and server across screens, the re-read wins; plan
`docs/superpowers/plans/2026-12-17-adguard-settings-foundation-and-security.md`). **Built 2026-12-18 (Slice 8.1b, no
UI):** the read keeps every server setting (a snapshot), and lists change through one safe path that reads fresh
under the lock and sends the complete list (plan `docs/superpowers/plans/2026-12-18-adguard-settings-snapshot-and-
list-writes.md`). **Built 2026-12-18 (Slice 8.5):** Settings → User rules (the page switch, the account-wide rule
counter, the rules as the website labels them, add with the website's four types, edit, delete, a switch per rule
written as the website does, `!rule<rule>`; plan `docs/superpowers/plans/2026-12-18-adguard-user-rules.md`; since 2026-12-26 (Slice 8.5b) also import, export, a text editor and undo, plan `docs/superpowers/plans/2026-12-26-adguard-rules-import-export.md`). **Built
2026-12-19 (Slice 8.6):** Settings → Blocklists (the switch, the server's lists with an on/off switch each, "Manage
blocklists" with AdGuard's catalog by category, search, add/remove, a warning before lists AdGuard tags problematic;
since 2026-12-28 also the account's own lists, see Slice 8b.2 below; plan `docs/superpowers/plans/2026-12-18-adguard-blocklists.md`). **Built 2026-12-19 (Slice 8.7):** Settings →
Parental control with Services and Pause schedule. **Built 2026-12-23 (Slice 7c, account parity):** first run offers
"AdGuard DNS account" (sign-in → device control or dashboard only → with device control Settings → Devices; no Private DNS
provider is chosen for the user: `OnboardingDraft.adGuardAccount`, `afterOnboarding()`); dashboard-only mode for either
service; an expired sign-in is announced and its settings row stays; plan
`docs/superpowers/plans/2026-12-23-account-parity.md`. **Built 2026-12-23 (Slice 10.1):** the **Logs** tab: the server's
requests newest first, All / Blocked, folded by visit, details with a tap (`AdGuardLogsViewModel`, `AdGuardLogsScreen`,
`AdGuardLogDetailsSheet`; the website's log for password sign-ins, the official one for API keys and as fallback; plan
`docs/superpowers/plans/2026-12-23-adguard-logs.md`). **Built 2026-12-23
(Slice 10.2):** every filter of the website's log: search, status, period, server, device, country, type, company, parental category, in one
sheet (`AdGuardLogFiltersSheet`, a draft applied when it closes), auto refresh while the tab is visible (`keepFresh()`), "Group requests";
plan `docs/superpowers/plans/2026-12-23-adguard-log-filters.md`. **Built 2026-12-23 (Slice 10.3):** from a request's details: the own rule that decides
("Related rules", Remove rule), Block / Unblock domain for this site only, Create rule with the domain level, Undo; plan
`docs/superpowers/plans/2026-12-23-adguard-log-rules.md`. **Built 2026-12-23 (Slice 9a):** the **Stats** tab: the website's Statistics page for a period, servers, devices
and countries (`AdGuardStatsViewModel`, `AdGuardStatsScreen`, `AdGuardStatsCards`, `AdGuardStatsFiltersSheet`); a tap sets the log's filter
(`forStatsPick` → `AdGuardLogsViewModel.show`) and opens Logs, Back returns; plan `docs/superpowers/plans/2026-12-23-adguard-stats.md`. **Built 2026-12-24 (Slice 9b):** the **Companies** and **Traffic destination**
pages on top of that tab (`AdGuardStatsPages` in the ViewModel: one shared question, two answers; `AdGuardStatsPager`, `AdGuardStatsPagesScreen`, `AdGuardStatsRowSheet`: a row's numbers, each a way to Logs); plan `docs/superpowers/plans/2026-12-24-adguard-companies-destinations.md`. **Built 2026-12-24 (Slice 6.1):**
**Home** for an AdGuard account, below the switch: is this phone protected (`adGuardPhoneStatus`: three switches and whether its device recognizes Private DNS at all, each on, off or not known), usage, the account's requests with the change, a card per server
(`AdGuardHomeViewModel`, `AdGuardHomePart`, `AdGuardHomeBlock`; `HomeScreen` takes it as `belowSwitch`); also in dashboard-only mode, without the switch; plan `docs/superpowers/plans/2026-12-24-adguard-home.md`. **Built 2026-12-24
(Slice 6.2):** its **protection switches**: whole account (asks first; private `PUT account/settings`), each server (undo), "Enable protection" on the status card. A switch shows the change under way
(`AdGuardHomeUiState.saving`), every text only what AdGuard said when asked again (`protectionAfterChange`; "on" reads all switches again) (`AdGuardProtection.kt`, `AdGuardHomeWrites.kt`,
`AdGuardHomeProtection.kt`); plan `docs/superpowers/plans/2026-12-24-adguard-home-switches.md`. **Built 2026-12-25 (Slice 8.4):** Settings → **Access settings** (switch, known scanners, counter, allowed and
disallowed clients, disallowed domains; several entries at once; each entry says what it covers), and a **question before a change that locks this phone or the app out**, here, on User rules and in Logs; plan `docs/superpowers/plans/2026-12-24-adguard-access.md`. **Built 2026-12-25 (Slice 8.2):** Settings → **Advanced** (answer for blocked domains, TTL, five switches, link generator); plan `docs/superpowers/plans/2026-12-25-adguard-advanced.md`. **Built 2026-12-25 (Slice 8.8):** Settings → **Server**: numbers per server and period, create, rename, delete (the app moves the devices first; the question names those that would stay online unfiltered, and this phone); a chosen server that was deleted
elsewhere makes room for the default one; plan `docs/superpowers/plans/2026-12-25-adguard-servers.md`. **Built 2026-12-27 (Slice 8b.1):** Parental control → **Block websites by category** (`AdGuardCategoriesScreen`; the categories are part of the settings snapshot,
`Parental.blockedCategories`, read with `settingsWithCategories` and written one at a time with `writeCategory`, both `AdGuardCategories.kt`; no ViewModel of its own), group chips on Services, the way from a blocked request in Logs to its category (`adGuardCategoryLink`), and the question before the category
"Software", which holds AdGuard's own address, goes on or wakes (`AdGuardServerGate.softwareBlocked`); plan `docs/superpowers/plans/2026-12-27-adguard-parental-categories.md`. **Built 2026-12-31 (Slice C6.2):** *Export logs* on the account page. **Built 2026-12-30 (Slice C6.1):** the account page's "Logs and statistics" (log requests, two retentions, time zone, reports by e-mail), and Logs, Stats and Home say when less is kept than they show; plan `docs/superpowers/plans/2026-12-30-adguard-account-settings.md`. **Built 2026-12-29 (Slice 8b.4b):** Clear logs and Clear statistics for a device, a server and the account, *Clear logs* in the Logs tab's Filters sheet, *Remove all devices* of a server; plan `docs/superpowers/plans/2026-12-29-adguard-clear-and-remove.md`. **Built 2026-12-29 (Slice 8b.4a):** Settings → Server actions: export, import (with a question that says what changes) and reset of a server's settings, both with *Undo*; plan `docs/superpowers/plans/2026-12-29-adguard-server-actions.md`. **Built 2026-12-28 (Slice 8b.2):** Settings → Blocklists shows the account's own lists (add with a preview and an optional login, edit, remove, update all: e-mail and password only; seeing and switching them: every sign-in). A list that is on may do nothing (over the rule limit): `AdGuardServer.filtersNothing` is `null` while nobody knows, and then nothing is promised. Before one goes on, and before the rule `@@||adguard-dns.io^` goes, the app asks. Logs: **Report blocking issue**; plan `docs/superpowers/plans/2026-12-27-adguard-custom-blocklists.md`. **Built 2026-12-27 (Slice 8b.3):** User rules → **Check a domain**: what the server does with a name for one device, by whom it was decided, and the way there; e-mail and password only, an API key opens the website; plan
`docs/superpowers/plans/2026-12-27-adguard-check-domain.md`. Not yet:
the other server settings pages (design `docs/superpowers/specs/2026-12-01-adguard-screens-design.md`
§9; order: plan §0.17).

**Built (2026-11-28, no UI yet):** the official API layer (`data/adguard/api/`) and sign-in/token handling
(`data/adguard/auth/`, `data/network/AdGuard*`); the encrypted account store with AdGuard credentials and
`AccountAdGuardCredentialSource` (Slice 3 storage part, 2026-11-28, §5.3); per-account clients in `ApiClient`
(Slice 3e, 2026-12-01, with the private-path refresh rule C2); the screens above use them. Not built yet: the private-API layer (added per screen, plan §0.7
C7). **Goal now:** parity with
AdGuard's web dashboard (`docs/adguard-dashboard-inventory.md`, plan §0.3), using the official API first and the
dashboard's private API (`docs/API.md` §3.9) only for data the official API lacks (D16). No website scraping; sign-in
uses the official OAuth endpoint. Summary of the plan (details and reasons there):

- **Model:** an AdGuard **DNS server** ≈ a NextDNS profile; a **device** (own DoT hostname, own protection switch)
  is what Android's Private DNS points at. One login can reach several accounts (`X-Account-Id`, access levels
  VIEWER/ADMIN/OWNER).
- **Sign-in:** API key (verify with `GET /oapi/v1/user`) or e-mail + password (+2FA) → access + refresh token
  (single-flight refresh in an OkHttp `Authenticator`). API keys can't be revoked by the app.
- **Code shape:** `data/adguard/api/` (Retrofit `AdGuardApi`, nullable DTOs, `adGuardApiCall`, error parser),
  `data/adguard/auth/`, `data/adguard/<area>/` (servers, settings registry, devices, filters, parental + schedule
  validation, rules, access, stats registry, logs, account), `viewmodel/adguard/`, `ui/screens/adguard/`.
- **Shared with NextDNS:** accounts and credentials (§5.3; the plan's Slice 3), plain dashboard models in
  `domain/dashboard/` (profile summary, setting rows, list entries, stats, log items) that the shared screens take
  instead of NextDNS types, and capabilities that depend on "an account with a selected profile" instead of
  "Private DNS = NextDNS".
- **Private DNS link:** distinct provider id `adguard_account` (`adguard` is the public resolver preset,
  `DnsProviderCatalog.kt:88`); hostname from the chosen device's `dns_over_tls_url` minus `tls://` (AdGuard's
  Android guide says `{device_id}.d.adguard-dns.com`; the spec example has no `.d.`: verified live, it is
  `<id>.d.adguard-dns.com`). **Built 2026-12-15:** the device page's "Use on this phone" selects `adguard_account` with
  that host in its own slot (`enhanced_url.adguard_account`, D19); Change Provider has one row for the accounts of
  both services (D27, `accountServiceOf`): it opens Change Account, and the account chosen or added there leads on to *NextDNS settings* or *Devices*
  (`SettingsViewModel.openAccountsForPhone`, `leadToUseOnPhone`, `PhoneAccountChoice`). Only "Use on this phone" there writes Private DNS.
- **Writes:** `PUT …/dns_servers/{id}/settings` with only the changed nested field (the PUT is partial [live
  2026-11-28]); lists are **replaced** by what is sent [live 2026-11-28], so they are always sent complete
  (read-modify-write); re-read after each write (200 has no body), and the re-read wins.
- **Privacy:** AdGuard screens load no remote icons (never `favicons.nextdns.io`); client network/ASN hidden by
  default; nothing from the query log is logged.
- **UI:** Home "Connected" card, regrouped Settings, service shape badges (material3 `MaterialShapes`), usage bars
  for account limits (plan §2; the context chip and account sheet were dropped, §0.7 C4: accounts are switched in
  Settings → Change Account).
- **Decided 2026-12-17:** D20 (settings before Home), D21 (milestone M1) (CLAUDE.md §14, plan §0.9).
- **Open:** the "still open" list in `docs/API.md` §5.

### 5.5 NextDNS settings registry [src]

`data/nextdns/settings/NextDnsSettingRegistry.kt`: pages `security`, `privacy`, `parentalControl`, `settings`; each
entry binds a JSON path to a label path in the NextDNS catalog, optionally `inverted`, `visibleWhen`, a
`FeatureMaturity` (`STABLE`, `BETA`, `EARLY_ACCESS`, `UNRELEASED`) and confirmation dialogs. `SettingsPageSpec`
`require`s that all entries of a page use that page.

### 5.6 Lists (blocklists, natives, parental categories/services, deny/allow) [src]

`NextDnsResourceRegistry`: each `NextDnsResourceSpec` says where items come from (`SERVER` catalog or `LOCALE`
catalog) and which parent page it belongs to. `ResourceMembership` computes which catalog items are active; add/remove
go through `addListItem` / `removeListItem` (hex ids) or the custom-item endpoints for deny/allow lists.

### 5.7 Analytics and logs [src]

`StatsRegistry` (in `AnalyticsRegistry.kt`) defines the Stats cards (feature + query params, e.g. `status=blocked`, `limit=6`); time series use
the `;series` variant. Logs: `GET /profiles/{id}/logs` with `cursor`, `device`, `status`, `search`, `raw`, `limit`;
download (streaming body) and clear. ADNS does not use the SSE stream.

### 5.8 Runtime: tile, notification, Wi-Fi rules, boot [src]

`DnsRuntimeService` (foreground, `location|specialUse`) runs only when the user enabled the state notification or
Wi-Fi rules (`RuntimeServicePlan`). `WifiRuleEngine.evaluate` decides `BeginSuspension` / `Restore` / … when the
connected SSID matches a rule (Private DNS paused on chosen networks, restored after). Exact SSIDs need location
permission (incl. background). `BootReceiver` re-syncs after a reboot and after an update of the app; `AdnsTileService` toggles.
**Rules of 2027-01-02** (plan `docs/superpowers/plans/2027-01-02-android-parts.md`): bringing Private DNS back needs only the permission to write it
(`RuntimeServicePlan.recoveryRequired`); without sight of the Wi-Fi's name it comes back at once; a pause remembers whether the server was DNS Hub's own choice
(`followsSelection`); `RuntimeServiceController` never stops the service, which ends itself by its start number and always shows its notification first.

### 5.9 Languages [src]

Two catalogs: our `strings.xml` (Weblate component `adns-xml-strings`) and NextDNS's (`assets/locales/nextdns`,
`nextdns-strings`). `Locales.select` only names the language; the texts, merged over English, are read when somebody first asks (`LazyCatalog`) or by `Locales.prepare`; a missing key shows
`[missing:a.b.c]` in debug builds and the last path segment in release.

### 5.10 Theme [src]

`AdnsTheme`: dark mode system/light/dark/**OLED** (pure black surfaces), colour scheme app or **dynamic** (Android
12+). Colours in `ui/theme/Color.kt`: with the app's own, `serviceColorScheme` gives blue while a NextDNS account is in use and without one, green for AdGuard DNS (owner, 2027-01-01). This is our standard too (D4): change it only deliberately, for the whole app.

### 5.10b Start and rest (ours, 2027-01-01)

What the first frame needs is read on the main thread: the accounts (Keystore) and the preferences. Everything else waits or is prepared beside it: `MainActivity.onCreate` starts `ApiClient.prepare()` and `Locales.prepare()` in the background; whoever asks earlier waits for the same lock, so nothing is
built twice. **Don't ask `ApiClient` in the constructor of something the first frame creates**: take it lazily, as `NextDnsProfileRepository` does. Flows that do work while observed (uptime, the watcher of Private DNS, `phoneUsesVpn`) are collected with `collectAsStateWithLifecycle`, so they stop five seconds after the app has left the screen.

### 5.11 App lock (planned, from the old app)

Biometric / device credential on start and after a grace time. Compose version must **replace** the content while
locked (CLAUDE.md §12, TalkBack lesson). `FLAG_SECURE` while locked-capable screens show secrets. Must also gate the
DNS toggles outside the screens (tile, shortcut, `ToggleReceiver`). API 27–28: CLAUDE.md §12 / D9.

---

## 6. How to change things

**Add a NextDNS on/off setting:** one `booleanSetting(page, apiKey, localeCategory, localeKey[, maturity])` line in
`NextDnsSettingRegistry` (JSON path = `[apiKey]`); its labels `<localeCategory>.<localeKey>.name` and `.description`
must exist in `assets/locales/nextdns/en.json`. Test: extend `NextDnsSettingsTest`.

**Add a NextDNS endpoint:** method in `data/nextdns/api/NextDnsApi.kt` (Retrofit annotations, `Response<JsonObject>`
or a DTO with `@SerializedName` on every field) → repository function returning `ApiResult<T>` inside
`nextDnsApiCall { }` → `MockWebServer` test asserting path, method and body → ViewModel state → screen. Check
`proguard-rules.pro` keeps the DTO; build a **release** APK. Record the endpoint in `docs/API.md` §2 with its label
(documented / undocumented).

**Add a screen in Settings:** a value in `SettingsViewModel.Page`, a branch in `SettingsTabRouter`, the composable in
`ui/screens/settings/`, a ViewModel if it loads data.

**Add a UI string:** `res/values/strings.xml` only (Weblate fills the rest); use `…` not `...`; mark brand names
`translatable="false"`.

**Add a DNS provider preset:** `DnsProviderCatalog` (`ProviderId`, hostname presets, string resources); test in
`ProviderCatalogTest`.

**Change colours:** `ui/theme/Color.kt` (light and dark schemes, for each service); `ColorSchemesTest` measures the contrast; OLED overrides are in `Theme.kt`.

**Change the app icon:** edit `artwork/icon.svg` (rules at its top: a 24 × 24 glyph inside a 108 × 108 adaptive
icon), run `tools/icon` (BUILDING.md, "Development tools"), look at `tools/icon/preview.png`, commit the generated
files (six resource files + the store icon; the generator lists them). The drawables `ic_qs_adns` and
`ic_adns_filled` keep ADNS's names so no code had to change.

**Change one of the app's own links:** `AppLinks.kt`. Setting `AppLinks.TRANSLATIONS` to a project URL brings back
the "Help translate" card on the Language screen (and update `LanguageScreenTest`).

**Our identity: done 2026-11-23** (plan Tasks 3 and 6). For reference, where ADNS named itself [src]: `applicationId` and `rootProject.name = "adns"`; `app_name`;
`adb_grant_command` (use `%1$s` filled from `context.packageName`, so `.debug` works too); update check
`MainViewModel.kt:90` (move the `IS_FOSS` guard from `MainActivity.kt:296` into the ViewModel so it's testable);
`HomeScreen.kt:156`; `SetupGuideCatalog.kt:326` (github.com/eyalm2000/adns); `MainSettingsScreen.kt:294`
(adns.eyalm.dev); `LanguageScreen.kt:22` (Weblate project); icons: launcher (`mipmap-anydpi-v26/ic_launcher*.xml`
use `@color/ic_launcher_background` `#6D65D0` and `@drawable/ic_launcher_monochrome`), PNG mipmaps,
`ic_qs_adns` (tile + notification), `ic_splash_icon` (`values/` and `values-night/themes.xml`), `ic_adns_filled`
(`MainSettingsScreen.kt:309`). Check with `grep -rniE 'eyalm|adns\.|/adns|ic_adns|ic_qs_adns' app settings.gradle.kts`.

**When an undocumented NextDNS endpoint breaks:**
1. Check whether ADNS has already fixed it (its commits touching `data/nextdns/` on GitHub); if so, port it (§7).
2. Otherwise read the dashboard's current bundle (curl `https://my.nextdns.io/`, find `main.*.js`, search for the path).
   That needs no key. The old app did this for its facts.
3. Fix with a `MockWebServer` test of the new shape; record the change and its date in `docs/API.md` §2.3.
4. Never ask for the owner's key or password in chat; live calls with a key go through the environment's secret
   mechanism or the owner's own test.

---

## 7. Porting a fix from ADNS

DNS Hub is a **separate app** (D3): no `upstream` remote, no merges, no cherry-picks. ADNS stays useful as a source
of **NextDNS API fixes** (its undocumented endpoints change when NextDNS changes the dashboard). When the owner asks,
or when a NextDNS call breaks:

1. Read ADNS's releases/commits on GitHub (or a throw-away clone **outside** our repository) for the area that broke.
2. Re-implement the change **by hand** in our code: our package and our structure. Test first (CLAUDE.md §10).
3. One commit per port; its `CHANGES.md` entry says "Ported from ADNS `<sha>` (MIT)". `NOTICE` already covers MIT code;
   nothing else is needed.
4. Record the ADNS sha last looked at in `handoff.md` §1.

Don't port branding, release workflow, Weblate runs or features we don't want.

---

## 8. Roadmap

Each step = one or more commits, each passing the gate.

**Done (2026-11-23)**, plan `docs/superpowers/plans/2026-11-23-bootstrap-from-adns.md`:
repository with ADNS's history; docs, `LICENSE` (GPL-3.0), `NOTICE`; ADNS-only files removed; cloud-session set-up;
package/app id `org.rafee_m.dnshub`; CI; lint gate; identity (name, links, icon, update check, credit, README, store
texts); release workflow (signing retested, builds reproducible).

**Next**, plan `docs/superpowers/plans/2026-11-23-roadmap-after-bootstrap.md`:

1. **Release readiness:** first CI run on GitHub, release dry run, release key, 0.1.0 tag, F-Droid recipe (D7).
2. ~~**Fixes found in review**~~: exported toggle, expiry race, device-transfer excludes, update-check robustness. All done
   (2026-11-28 to 2026-12-25).
3. **Several accounts** (§5.3): **built for NextDNS 2026-11-28** (plan
   `docs/superpowers/plans/2026-11-28-several-accounts.md`); phone test pending.
4. **AdGuard DNS** (§5.4): plan `docs/superpowers/plans/2026-11-26-adguard-dns-integration.md`; done Slices 0, 1a–1d,
   2, 3 (NextDNS part), 3e, 5, 7 part 1 (2026-12-01), 7 part 2 (devices, 2026-12-15), 8.1 (2026-12-17), 8.1b,
   8.5 (2026-12-18), 8.6, 8.7 (2026-12-19), 7c Account parity (2026-12-23). **Order from here: plan §0.17** (D22, 2026-12-23:
   every AdGuard page before the release): ~~Logs: list, details, filters, block / unblock (10.1–10.3)~~, ~~Stats (9a)~~ done 2026-12-23, ~~Home (6.1, 6.2)~~ done 2026-12-24 → **checkpoint M1** (owner: short phone run, merge; sessions don't wait for it) →
   the other official pages (~~9b~~ done 2026-12-24, ~~8.4~~ done 2026-12-25, ~~8.2~~ done 2026-12-25, ~~8.8~~ done 2026-12-25, ~~8.9~~ done 2026-12-26, ~~8.5b~~ done 2026-12-26, ~~8.3~~ done 2026-12-26) → private-API features (~~8b.1~~ done 2026-12-27, ~~8b.3~~ done 2026-12-28, ~~8b.2~~ done 2026-12-28; ~~8b.4a, 8b.4b~~ done 2026-12-29; ~~C6.1~~ done 2026-12-30; ~~C6.2~~ done 2026-12-31; ~~C6c~~ done 2027-01-01; C6.3 dropped, D26) → ~~repairs of the parts that only run on Android (P2), last gaps (W)~~ done 2027-01-02, NextDNS's used-up month (N1) → app lock (GG6) → wording,
   parity, performance and ease-of-use checks (11, 12a–12c) → release.
   Shared models extracted just in time.
5. **App lock** (§5.11), covering the tile, shortcut and receiver toggles.

UI: ADNS's design stays (D4); our small touches go into the steps above, consistently across screens, not in a
separate redesign.

---

## 9. Testing and CI

| Layer | What | Command |
|---|---|---|
| Unit tests | 224 imported `@Test`s per flavor: parsers, validation, registries, capability rules, Wi-Fi engine, Private DNS controller, codecs, string contract; repositories against `MockWebServer` | CLAUDE.md §6 |
| Instrumented | 4 files in `app/src/androidTest` (Compose UI) | the gate compiles them; running needs a device |
| Lint | Android lint per flavor | CLAUDE.md §6 |
| CI | `.github/workflows/ci.yml`: the gate on every push/PR, plus copies of the release APKs signed with the CI testing key (installable on a phone); `release.yml`: tag → signed, F-Droid-checked APKs | RELEASE.md §3b, §4 |

Mutation checks are ours to add: for each important rule we touch (key-to-host, expiry, login classification,
capabilities), break it once and record which test failed in the CHANGES entry.

---

## 10. Known limitations and what is not verified

- Built, tested, linted and checked for reproducibility here (2026-11-23), but **never run on a phone**.
- NextDNS API is beta; password login and several endpoints are **undocumented** (`docs/API.md` §2.3).
- AdGuard: rate limits are **not stated** anywhere; free accounts, the device DoT hostname and the settings write
  semantics were checked live (`docs/API.md` §5).
- Set-up with an AdGuard account chooses no Private DNS provider: until a device is put on the phone, Home's switch uses
  the app's default, the public AdGuard server (its name is shown on Home). Home says so below the switch ("This phone doesn’t use your AdGuard DNS account").
- Set-up resumes an AdGuard account that is already signed in without naming it; another one can be added in Change
  Account afterwards.
- NextDNS: leaving the settings page while a profile's *delete* request runs skips the clean-up after it; the account
  then shows no profile until one is chosen.
- AdGuard VIEWER access (read-only shared accounts): can't happen in this version. The app never sends
  `X-Account-Id` (D17), so it works on the login's own account, where the user is the owner; read-only pages come
  with team accounts (`docs/API.md` §3.5, AdGuard plan §0.10 H6). Not checked live (no VIEWER account).
- NextDNS: a used-up month (300,000 requests on a free account) isn't noticed; Home goes on saying "Goooodbye ads" (`docs/API.md` §2.5).
- Languages: the fullest translation has 421 of 1,513 texts; every AdGuard text is English (2027-01-02).
- NextDNS string catalog: licence unknown (CLAUDE.md §14 D6); may need an answer before F-Droid accepts the app.
- Device transfer: the files with secrets are excluded since 2026-11-28 (CLAUDE.md §11); never tried with two phones.
- No phone: Shizuku, tile, Wi-Fi rules, notifications and real DNS-over-TLS are unverified by us. On an emulator (Android 11, 2026-12-28, `docs/emulator.md`) start, AdGuard sign-in, the four tabs and Private DNS writes work.
