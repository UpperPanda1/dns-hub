# AdGuard Slice 8.1: settings foundation and the Security page

> Plan for AdGuard plan §0.9 Slice 8.1 (D20, D21 decided 2026-12-17). Each task: tests first, then the code, then the
> gate (CLAUDE.md §6), one commit with its CHANGES entry. UI is reported as not seen on a phone.
>
> **Status: done 2026-12-17** (Tasks 1–4; CHANGES.md entries of that date). Not seen on a phone yet.

**Goal.** An AdGuard user can open *Settings → Security* for the chosen server and change the five Security switches,
the way the dashboard's Security page does. Underneath, the app gets the write path every later settings page
(8.2–8.7) and Home's server switches (Slice 6) reuse: one read of the server's settings, a body that carries only the
changed field, one write at a time per (account, server) across screens, and the re-read deciding what is shown.

**Facts this rests on** (docs/API.md §3.5, live 2026-11-28 on a throwaway server; no new live check needed):
- `GET /oapi/v1/dns_servers/{id}/settings` returns the whole settings object (`AdGuardDnsServerSettingsDto`).
- `PUT /oapi/v1/dns_servers/{id}/settings` is **partial, also inside nested objects**: `{"safebrowsing_settings":
  {"block_nrd":true}}` changed only that field. It answers 200 with no body; a failed write changes nothing.
- A write's status alone is not trusted (a private write answered 500 and applied): the app always re-reads.
- 404 = the server no longer exists; 401/403/400/429 map through `AdGuardProblem` as on the device pages.
- The dashboard's Security page (read live 2026-12-17, signed in to the owner's throwaway account, nothing changed):
  a "Security" switch with "Fine-tune your DNS security settings", then four checkboxes — "Block malicious, phishing,
  and scam domains", "Block newly registered domains", "Protection against typosquatting", "Protect against IDN
  homograph attacks" — each with a one-line description, then "Respond to blocked domains" (Team or Enterprise only).
  The page doesn't show what the four do while the switch is off, so the app's choice (shown, disabled) is ours.

**Out of scope.** Other settings pages and their list writes (8.2–8.7), the server group's summary rows and master
switches (8.3, needs the owner's yes for a row with two touch targets), Home (Slice 6), "Respond to blocked domains"
(paid; with Advanced, 8.2).

## Design

`data/adguard/settings/` (new package):

| Piece | What it is |
|---|---|
| `AdGuardSettingId` | `@JvmInline value class` naming one setting, e.g. `safebrowsing.block_nrd` |
| `AdGuardBooleanSetting(id, section, field, read)` | one registry row: where the value lives in the API (`section` = nested object or `null` for top level, `field`) and how to read it from the DTO |
| `AdGuardSettingRegistry` | an `object` holding the rows, grouped by page; `security` is the first page (5 rows). Same shape as `NextDnsSettingRegistry` (CLAUDE.md §8 "Data-driven settings") |
| `AdGuardSettingRegistry.read(dto)` | the values the app shows: `Map<AdGuardSettingId, Boolean?>` built from one read; `null` = AdGuard sent nothing (no separate type: a map is enough until a page needs more) |
| `AdGuardBooleanSetting.body(value)` | pure: `{"<section>":{"<field>":value}}` or `{"<field>":value}`; nothing else |
| `AdGuardApi.serverSettings(serverId)` / `.setServerSetting(serverId, setting, value)` | the two calls, through `adGuardApiCall` |
| `AdGuardServerWrites` | one coroutine `Mutex` per (account, server); `run(account, server) { … }` runs a write and its re-read under it. Created once in `ApiClient` and shared, as `AdGuardRefreshLocks` is; holds no account data beyond the key |

`viewmodel/adguard/AdGuardSettingsPageViewModel` (new): generic for a page of boolean rows; takes the page's rows,
`AccountRepository`, a calls interface and `AdGuardServerWrites`. `open()` loads for the active AdGuard account and its
chosen server (`profileId`); `set(setting, value)` shows the value at once, runs write + re-read under the server's
lock, lets the re-read win, and on failure puts the old value back with a notice. One write at a time on the page;
a write from another screen on the same server waits for the lock. Answers for an (account, server) no longer shown
are dropped. Expired → the page's "Sign in again" error (the authenticator already signed the account out).

`ui/screens/adguard/AdGuardSecurityScreen.kt` (new): `SettingsScreenScaffold` with title "Security", description
"Server: <name>"; the master switch row, then a group of four switch rows with AdGuard's descriptions, disabled
while the master is off, with a hint in our own words (the dashboard's look while off was not seen);
spinner, `LoadingError`, pull to refresh, snackbar. New
`Page.ADGUARD_SECURITY`, routed like `ADGUARD_DEVICES`; a "Security" row in the server group of Settings (shown once a
server is chosen, like Devices).

## Tasks

### Task 1: registry, body builder, the two calls, the write locks (data, no UI)

Files: `data/adguard/settings/AdGuardServerSettings.kt`, `data/adguard/settings/AdGuardServerSettingsCalls.kt`,
`data/adguard/settings/AdGuardServerWrites.kt`; `ApiClient` gets `adGuardServerWrites`.
Tests first (`app/src/test/.../data/adguard/settings/`):
1. Body: each Security row's body is exactly `{"safebrowsing_settings":{"<field>":true}}`; a top-level row (test row)
   gives `{"<field>":false}`; no other key. **Mutation:** build the body from the whole settings object → fails.
2. Registry read: the fixture `dns_servers_v2.json` settings give the expected five values; missing section → `null`s.
3. Ids are unique across the registry.
4. MockWebServer: `serverSettings` sends `GET /oapi/v1/dns_servers/s1/settings` and maps the answer; 404, 401, 500,
   offline (`SocketPolicy.DISCONNECT_AT_START`) and malformed JSON give the matching `ApiResult`, never an exception.
5. MockWebServer: `setServerSetting` sends `PUT` with exactly the one-field JSON body; 200 with empty body → success;
   400 `FIELD_WRONG_VALUE` → `ServerFailure` with the field.
6. Locks: two `run` on the same (account, server) never overlap (a test write suspends inside; the second starts only
   after the first ends); different servers or accounts run at once. **Mutation:** one lock per account only, or no
   lock → the matching test fails.

### Task 2: the page ViewModel

File: `viewmodel/adguard/AdGuardSettingsPageViewModel.kt`. Tests first with fakes and `StandardTestDispatcher`:
1. `open()` without an active signed-in AdGuard account, or without a chosen server: empty state, no call.
2. Load: values shown; error mapping offline / signed out / gone (404) / unknown.
3. `set`: value shown at once; write and re-read happen under `AdGuardServerWrites` for (account, server); the re-read
   wins (write 500 but re-read shows the new value → kept, no failure notice; write 200 but re-read shows the old value
   → old value, failure notice).
4. Failure without re-read (offline): the old value comes back, notice "offline".
5. One write at a time: a second `set` while one runs is ignored.
6. Another screen holding the server's lock: this page's write waits for it (no overlap).
7. Switching account or server while a write runs: its answer is dropped.
8. Expired on write → signed-out error; NotFound → gone.
**Mutation:** remove the re-read (trust the status) → test 3 fails; take the lock off → test 6 fails.

### Task 3: Security page, route, Settings row, strings, previews

Files: `ui/screens/adguard/AdGuardSecurityScreen.kt`, `SettingsViewModel.Page.ADGUARD_SECURITY`, `SettingsTabRouter`,
`MainSettingsScreen` (row under Devices), `strings.xml` (D15: the dashboard's wording with its key in a comment where
it was read live; otherwise `<!-- D15: not re-checked -->`). Previews light and dark: loaded, master off, saving,
offline error. Not seen on a phone.

### Task 4: docs

CHANGES entries (one per task), PROJECT.md §5.4 and file list, CLAUDE.md §15, AdGuard plan §0.9 (8.1 done), screens
design §7.6 note, docs/API.md §3.5 (the app's write path now exists), handoff §1 and §3, phone-test.md section for
Security.

## Phone checks (for the CHANGES entry)
1. Settings shows "Security" under Devices once a server is chosen; it opens with "Server: <name>".
2. Each switch matches the dashboard's Security page; change one: it moves at once and the dashboard shows the change.
3. Master off: the four switches are disabled with the hint; master on again: they come back with their values.
4. Airplane mode, change a switch: it goes back and the connection message shows.
5. Delete the server on the dashboard, then change a switch: the "no longer exists" message.
6. Light, dark, largest font, TalkBack: each row reads its title, description and state.
