# Several accounts Implementation Plan

> **For agentic workers:** Use superpowers:executing-plans (CLAUDE.md §3: no subagents). Steps use checkbox
> (`- [ ]`) syntax for tracking.

**Goal:** Up to 20 NextDNS accounts, switched from Settings → Change Account, stored encrypted per account, with
AdGuard credentials storable through the same store.

**Architecture:** An `AccountRepository` (data/account) owns an encrypted per-account store and publishes the
account list, the active account and the active NextDNS session as `StateFlow`s. Every NextDNS request is tagged with
an `AccountId` (approach A); the key interceptor and the expiry interceptor look the credential up by that tag.
Screens keep their ViewModels; they follow the active account through `NextDnsProfileRepository.currentProfileId()`
and the session flow.

**Tech Stack:** Kotlin, Compose/Material 3, OkHttp 5.4 / Retrofit 3, Gson tree API, Tink AEAD, JUnit 4,
MockWebServer, coroutines-test. No new library.

**Spec:** `docs/superpowers/specs/2026-11-28-several-accounts-design.md`

## Global Constraints

- Limit: `MAX_ACCOUNTS = 20`.
- Switching, adding or signing in again never writes Private DNS; only `SetUp` sign-ins and picking a profile do.
- Secrets (keys, tokens, e-mail) only inside AEAD-encrypted entries; never in logs, `toString()`, saved state.
- Credential header only for exact hosts `api.nextdns.io`, `ipv4.api.nextdns.io` (unchanged).
- Expiry only for the tagged account and only if `keySent == currentKey`.
- CLAUDE.md §5: one commit per task, author Rafee-M, no Co-Authored-By/Claude-Session lines, each passes the gate.
- No `!!`, sealed `when` without `else`, blocking work on `ioDispatcher`, KDoc that teaches (CLAUDE.md §3, §9).

## Review Focus

1. A late 401 from the old key arrives after "Sign in again" stored a new key → the new key stays (Task 3 test).
2. One entry can't be decrypted (Keystore change, corrupt prefs) → the others load, no crash (Task 2 test).
3. Process killed after the migration commit but before the legacy clear → no second account on restart (Task 2).
4. 21st account: refused before the network; signing in again to an existing account at 20 still works (Task 2, 4).
5. Switching account while the profile list loads → the old result is dropped (SettingsViewModel generation;
   AndroidViewModel, not JVM-testable: checked in the Task 5 self-review and listed as not verified).

---

### Task 1: Keep credentials out of backup and device transfer (roadmap 2.3)

**Files:** Modify `app/src/main/res/xml/data_extraction_rules.xml`, `app/src/main/res/xml/backup_rules.xml`,
`data/TokenManager.kt` (file names → `internal const val SECURE_PREFS_FILE = "secure_prefs"`,
`TINK_PREFS_FILE = "tink_prefs_internal"` in its companion). Test:
`app/src/test/java/org/rafee_m/dnshub/data/BackupRulesContractTest.kt`.

- [ ] Failing test `` `credential files are excluded from cloud backup, device transfer and old backup` ``: parses
  both XML files (`javax.xml.parsers`), asserts an `<exclude domain="sharedpref" path="<name>.xml"/>` for each file
  in `CredentialFiles.ALL` under `cloud-backup`, `device-transfer` and `full-backup-content`.
- [ ] Add `object CredentialFiles { val ALL = listOf(SECURE_PREFS_FILE, TINK_PREFS_FILE) }` in `data/TokenManager.kt`
  (Task 2 adds `accounts`); XML excludes; test passes; gate; mutation (delete one exclude → test fails); CHANGES;
  CLAUDE.md §11/§12 fact with link; commit `Keep encrypted credentials out of backup and device transfer`.

### Task 2: Account model, encrypted store, migration

**Files:** Create `domain/account/Account.kt` (`DnsService`, `Account`), `data/account/AccountCredential.kt`,
`data/account/StoredAccount.kt`, `data/account/AccountEntryCodec.kt`, `data/account/AccountStorage.kt`
(`KeyValueStorage`, `SecretCipher` interfaces + Android implementations), `data/account/AccountRepository.kt`,
`data/account/AccountMatching.kt`; modify `data/TokenManager.kt` (shared AEAD; legacy reader), `CredentialFiles`.
Tests: `data/account/AccountEntryCodecTest.kt`, `AccountMatchingTest.kt`, `AccountRepositoryTest.kt` (in-memory
`FakeStorage`, `FakeCipher` that XORs and checks associated data).

**Interfaces (produces):**
- `enum class DnsService(val storageValue: String) { NEXTDNS("nextdns"), ADGUARD("adguard") }`
- `data class Account(val id: AccountId, val service: DnsService, val email: String?, val profileId: String?,
  val profileName: String?, val signedIn: Boolean)` (no secret)
- `sealed interface AccountCredential { data class NextDnsApiKey(val key: String); data class AdGuard(val value:
  AdGuardCredential) }` — `toString()` hides secrets
- `internal data class StoredAccount(id, service, email, profileId, profileName, adGuardAccountId: Long?,
  credential: AccountCredential?)` — `toString()` hides e-mail and credential
- `AccountEntryCodec.encode(StoredAccount): String`, `decode(id: AccountId, json: String): StoredAccount?`
- `sealed interface AccountAdmission { data class Existing(val id: AccountId); data object New; data object
  LimitReached }`; `fun admitSignIn(accounts: List<StoredAccount>, service, email: String?, credential,
  target: AccountId?): AccountAdmission`
- `sealed interface SaveSignInResult { data class Saved(val id: AccountId); data object LimitReached; data object
  StorageFailed }`
- `class AccountRepository(storage, cipher, legacy: LegacyCredentialSource?, legacyProfileId: () -> String?,
  newId: () -> String, ioDispatcher)`:
  `accounts: StateFlow<List<Account>>`, `active: StateFlow<Account?>`, `nextDnsSession:
  StateFlow<NextDnsManagementSession>`; `fun credential(id): AccountCredential?`, `fun nextDnsKey(id): String?`,
  `fun activeId(): AccountId?`; `fun admission(service, email, credential, target): AccountAdmission`;
  `suspend fun saveSignIn(service, email, credential, activate: Boolean, target: AccountId?): SaveSignInResult`;
  `suspend fun activate(id): Boolean`; `suspend fun setProfile(id, profileId: String?, profileName: String?)`;
  `suspend fun signOut(id)`; `fun expireBlocking(id, sent: AccountCredential): Boolean`;
  `fun replaceCredentialBlocking(id, new: AccountCredential): Boolean`; `getInstance(context)`.
- `const val MAX_ACCOUNTS = 20`

**Tests (names and the assertion that matters):**
- codec: round-trip for each credential type; unknown `v`, unknown service, missing credential type, malformed
  JSON → `null`; `toString` of `StoredAccount`/credentials contains no secret.
- matching: same e-mail (case-insensitive) → `Existing`; same NextDNS key → `Existing`; API-key sign-in with target
  that has no e-mail → `Existing(target)`; password sign-in with a different e-mail than target → `New`; 20 accounts
  + new → `LimitReached`; 20 accounts + existing e-mail → `Existing`; AdGuard accounts never match a NextDNS sign-in.
- repository: save → reload from the same storage gives the same accounts and active id; entries are stored
  encrypted with associated data = id (fake cipher records it; plain storage never contains the e-mail); undecodable
  entry skipped, others load; first saved account becomes active; `signOut(active)` → first remaining active, entry
  key removed; `activate(unknown)` → false; migration: legacy key + e-mail + profile → one active account, legacy
  cleared; migration flag set → legacy present again is ignored (no second account); legacy e-mail without `@` →
  `email = null`; failed storage write → `StorageFailed`, state unchanged.
- [ ] Each group: write tests, see them fail (compile errors count only until stubs exist; then assertion
  failures), implement, pass. Mutation: break the case-insensitive compare; drop the migration flag.
- [ ] `CredentialFiles.ALL += ACCOUNTS_FILE`, XML excludes; gate; CHANGES; PROJECT.md §5.3 storage rows; commit
  `Add encrypted account store with migration of the NextDNS key`.

### Task 3: Tag NextDNS requests by account; expire only the failing account (roadmap 2.2)

**Files:** Create `data/nextdns/api/NextDnsAccountTagInterceptor.kt`, `data/network/NextDnsClients.kt`
(`internal fun nextDnsAccountClient(base: OkHttpClient, account: () -> AccountId?, apiKey: (AccountId) -> String?,
onUnauthorized: (AccountId, String) -> Unit, allowedHosts: Set<String>): OkHttpClient` — interceptor order: tag,
expiry, network key); modify `NextDnsApiKeyInterceptor` (provider `(AccountId) -> String?`, key only when tagged),
`NextDnsSessionExpiryInterceptor` (`onUnauthorized(accountId, keySent)`, key from
`response.networkResponse?.request?.header("X-Api-Key")`), `ApiClient` (active client + `fun nextDnsApiFor(id):
NextDnsApi`), `NextDnsSessionManager` (state = `accounts.nextDnsSession`, `unauthorized(id, keySent)`; drop
`SessionInvalidationGate` — the key rule makes repeat 401s no-ops), consumers of `TokenManager`
(`NextDnsProfileRepository`, `SetupRepository`, `AndroidActivationAdapters`), `NextDnsProfileRepository`
(`currentProfileId()` = active account's profile; `privateDnsProfileId()` = parsed `enhanced_url` for the device
name; `selectProfileId` also stores the profile on the active account; `clearSelectedProfile` clears it;
`signOut()` = `accounts.signOut(active)`), `data/AppRuntimeRepositories.kt` (session flow source).
Tests: extend `NextDnsApiKeyInterceptorTest`, `NextDnsSessionExpiryInterceptorTest`; new
`data/network/NextDnsClientsTest.kt` (MockWebServer, `allowedHosts = setOf(server.hostName)`); pure
`nextDnsProfileIdFromHostname` tests in `data/nextdns/profile/`.

- [ ] Failing tests: `` `401 for an old key does not expire the current key` `` (two keys, the first request sent
  with key A, key replaced by B before the 401 arrives → `expireBlocking` returns false, B kept);
  `` `each request carries the key of the account that was active when it started` ``;
  `` `a fixed-account client sends that account's key while another account is active` ``;
  `` `untagged requests get no key` ``; `` `repeated 401s for one key expire the account once` ``;
  `` `expiring an inactive account keeps the active session` ``; hostname parser: `dev-abc123.dns.nextdns.io` →
  `abc123`, `abc123.dns.nextdns.io` → `abc123`, `My--Phone-abc123…` → `abc123`, blank → null.
- [ ] Implement; gate; mutation: make the key compare always true → first test fails. CHANGES (2.2 absorbed);
  commit `Tag NextDNS requests by account and expire only that account`.

### Task 4: Sign-in stores accounts; purposes decide activation and Private DNS

**Files:** modify `data/nextdns/auth/NextDnsAuthModels.kt` (`Authenticated(profiles, apiKey: String, email:
String?)`, `toString` hides the key), `NextDnsAuthRepository` (no persisting), `viewmodel/ProviderLoginFlow.kt`
(`enum class ProviderLoginPurpose(val storageValue) { SetUp, AddAccount, SignInAgain }` + rules:
`activatesOnSignIn`, `writesPrivateDns`, `showsSuccessStep`, `ProviderLoginFlow(purpose)`;
`authenticated(rememberedProfileId: String?, profileIds: List<String>): String?` returns the profile id to complete
with at once for `SignInAgain`), `ProviderLoginViewModel` (takes `SavedStateHandle`; purpose from extra
`ProviderLoginActivity.EXTRA_PURPOSE`; e-mail prefill for `SignInAgain`; admission check before submit;
`saveSignIn` after `Authenticated`; profile step uses `NextDnsProfileRepository(…, accountId)` for create; commit per
purpose), `NextDnsProfileRepository` (optional `accountId` constructor parameter → `ApiClient.nextDnsApiFor`),
`ProviderLoginActivity` (`EXTRA_PURPOSE`, `intent(context, purpose)`), `MainActivity` (expiry dialog →
`SignInAgain`), strings `account_limit_reached`, `account_storage_failed`. Tests: `ProviderLoginFlowTest` additions.

- [ ] Failing tests: `SetUp` activates on sign-in, writes Private DNS, shows success; `AddAccount` activates on
  commit, never writes Private DNS, no success step; `SignInAgain` completes at once with the remembered profile when
  it is in the list and shows the profile step when it isn't; purpose decoding: unknown/missing extra → `SetUp`.
- [ ] Implement; gate; mutation (make `AddAccount.writesPrivateDns` true → test fails); CHANGES; commit
  `Store each NextDNS sign-in as an account`.

### Task 5: Change Account screen

Run `ui-consistency:finding-patterns` → checklist from `ProvidersScreen`/`MainSettingsScreen` before UI code.

**Files:** create `viewmodel/AccountsViewModel.kt` (plain `ViewModel(accounts: AccountRepository)` + `factory`;
`AccountsUiState(accounts: List<Account>, activeId: AccountId?, canAddAccount: Boolean)`; `select(id)` →
`AccountSelection.Switched | SignInNeeded`), `ui/screens/settings/AccountsScreen.kt` (stateless `AccountsContent` +
light/dark previews); modify `SettingsViewModel` (`Page.ACCOUNTS` after `PROVIDERS`; follow the active account:
reset and reload the profile session, update `email`), `MainSettingsScreen` (entry), `SettingsTabRouter` (route),
`MainActivity` (launch purposes), `StatsViewModel` (reload on active account change), `strings.xml`.
Tests: `viewmodel/AccountsViewModelTest.kt` (real repository on fake storage; `Dispatchers.setMain`).

- [ ] Failing tests: state lists accounts with the active id; `select(signed-in)` → `Switched`, active changes;
  `select(signed-out)` → `SignInNeeded` and becomes active; `canAddAccount` false at 20.
- [ ] Implement; previews; gate; inline review of the five Review Focus lines + §11; CHANGES with phone checklist;
  PROJECT.md §5.3 → built; commit `Add the Change Account screen`.

### Task 6: AdGuard credential source on the account store

**Files:** create `data/account/AccountAdGuardCredentialSource.kt` (`: AdGuardCredentialSource`); test
`AccountAdGuardCredentialSourceTest.kt`.

- [ ] Failing tests: returns the stored OAuth/API-key credential; `adGuardAccountId` from the entry; `replaceToken`
  persists (reload sees it); `expire` signs out only that account; NextDNS accounts give `null`.
- [ ] Implement; gate; CHANGES; plan §3.3 note (per-account clients for AdGuard, active-account tag for NextDNS);
  CLAUDE.md §15; commit `Store AdGuard credentials in the account store`.
