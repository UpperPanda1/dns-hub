# Several accounts — design (approved by the owner, 2026-11-28)

## Intent

Several DNS-service accounts in one app (the old app's core feature), starting with NextDNS, with storage and request
wiring that AdGuard DNS plugs into later. The owner switches accounts from **Settings → Change Account**, a screen
built like "Change Provider".

## Owner decisions (2026-11-28)

| # | Decision |
|---|---|
| A1 | Up to **20 accounts** |
| A2 | No chip switcher. Settings → "Provider settings": **Change Account** ("Change the account to use") directly below Change Provider. The screen lists the accounts like the provider screen; an **Add account** button at the bottom opens the NextDNS sign-in |
| A3 | **Switching accounts never changes Private DNS** |
| A4 | Signing out of one account: **ADNS's behaviour** (the key is deleted on the phone only; nothing on NextDNS) |
| A5 | The e-mail stays **encrypted** |
| A6 | Request wiring **A** (tag each request with its account), storage = one encrypted entry per account |
| A7 | Local commits per step allowed (no push) |

## Goals / non-goals

- Goals: add, switch, sign in again, sign out of NextDNS accounts; each account remembers the profile it manages;
  a late 401 never signs out the wrong account; today's single account becomes account #1 without the user noticing;
  credentials never leave the phone through backup or device transfer; AdGuard credentials storable through the
  same store (`AdGuardCredentialSource`).
- Non-goals now: AdGuard sign-in screens (plan Slice 7), shared dashboard models (Slice 4), dashboards that work
  without NextDNS as the Private DNS provider (Slice 5), per-account ViewModels (approach B, later).
- Anti-goals: switching writes Private DNS; a 21st account; a duplicate account for the same e-mail; a crash when
  stored data can't be decrypted; any secret in plain prefs, logs or saved state.

## Approaches (chosen: A)

- **A (chosen):** every NextDNS request is tagged with an `AccountId` (the active account when the call starts, or a
  fixed account for clients made with `ApiClient.nextDnsApiFor(id)`); the key interceptor and the expiry check look
  the credential up by the tag. The 12 repositories stay unchanged. Same tag type as the built AdGuard code.
- B: pass `AccountId` through every repository and ViewModel. Cleanest, but rewrites most ADNS code; can follow A.
- C: copy the active key into the old single slot on switch. Rejected: a late 401 still deletes the wrong key; no
  AdGuard path.

## Behaviour

- **Active account** = whose data the NextDNS pages, Stats and Logs show. Its **remembered profile** is the profile
  they manage (before: parsed from the Private DNS hostname; after migration both are equal).
- **Private DNS** is written only when the user picks a profile in NextDNS settings (as ADNS) or finishes a sign-in
  started from Change Provider or onboarding (purpose `SetUp`). Never on switching, adding, or signing in again.
  The device-name editor keeps editing the hostname that is in Private DNS.
- **Sign-in purposes:** `SetUp` (Change Provider, onboarding: as ADNS, activates at sign-in, writes Private DNS, shows
  the success screen); `AddAccount` (Change Account → Add account: account stored inactive, activated when the
  profile is chosen, no Private DNS write, no success screen); `SignInAgain` (session-expired dialog, tapping a
  signed-out account: the active account gets a new key; if its remembered profile still exists it completes at
  once, else the profile step; no Private DNS write).
- **Matching:** a password sign-in with an e-mail already in the list updates that account (case-insensitive); an
  API-key sign-in with a key already stored updates that account; `SignInAgain` of an API-key account updates the
  active one. Otherwise a new account — refused before any network call when 20 exist.
- **Sign out** (NextDNS settings → Log out): removes the active account and its key; the first remaining account
  becomes active; Private DNS untouched.
- **Expiry:** 401 or 403 `authRequired` signs out only the tagged account, and only if the key sent is still its
  current key. The account stays listed as "Signed out"; the session-expired dialog shows only for the active one.
- **Change Account screen:** title "Accounts", a line of explanation, one selectable card per account (title: e-mail
  or "API Key Account"; description: "NextDNS · <profile>" or "Signed out · tap to sign in"), the note "Switching
  accounts doesn't change this phone's Private DNS.", and an **Add account** button (disabled with "You can add up to
  20 accounts." at the limit). Shown when the provider is NextDNS (like "NextDNS settings").

## Storage

- Prefs file `accounts`: `order` (comma-separated ids), `active` (id), `migrated_legacy` (`true`), and one
  `entry.<id>` per account = Base64(Tink AEAD(JSON, associated data = id)). The JSON holds service, e-mail, profile
  id and name, AdGuard account id, credential. Ids are random UUIDs (no personal data).
- One shared Keystore-backed AEAD (the existing keyset `tink_keyset` in `tink_prefs_internal`), also used by
  `TokenManager`, so two builders can never create two keysets.
- Migration (once, idempotent): legacy `secure_prefs` key + e-mail + the profile in `enhanced_url` → account #1,
  active; the legacy entries are removed after the new data is committed. A legacy e-mail without `@` (ADNS stored
  the translated "API Key Account") becomes "no e-mail".
- An entry that can't be decrypted or parsed is skipped; nothing crashes; a save that fails is reported as a failed
  sign-in.
- `secure_prefs.xml`, `tink_prefs_internal.xml`, `accounts.xml` are excluded from cloud backup and device transfer
  (`data_extraction_rules.xml`) and from old-Android backup (`backup_rules.xml`) [live 2026-11-28,
  developer.android.com/identity/data/autobackup: on some devices `allowBackup="false"` doesn't stop D2D].

## Left to the builder

Names of internal helpers, exact string wording beyond the copy above, the card icon (existing `AccountCircle`).
