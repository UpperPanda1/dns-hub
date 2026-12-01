# Handoff

Read this first; CLAUDE.md is loaded automatically. Updated when the owner asks.

## 1. State right now (2026-12-01)

| | |
|---|---|
| App | **DNS Hub** (working name) 0.1.0, `org.rafee_m.dnshub`: native NextDNS manager + Private DNS switch (from ADNS); **several NextDNS accounts built** (up to 20, Settings → Change Account); AdGuard DNS: API layer, sign-in logic and credential storage built, **not wired and no screens**. Kotlin/Compose, GPL-3.0 |
| Repository | `UpperPanda1/dns-hub`. `main` = `76217a2`: ADNS `v2.1.9` history + our commits, **AdGuard work and several accounts merged** (pull requests, 2026-11-28/30) |
| Base | ADNS `eyalm2000/adns` `v2.1.9` (`76b100a`, MIT); ADNS sha last looked at: `76b100a` |
| Gate | **394 tests per flavor** per the newest CHANGES entry (224 ADNS + 170 ours), lint clean (baseline 34 + 1 hint), both release APKs, instrumented tests compile [run 2026-11-28]; the gate passes on GitHub too (owner, 2026-12-01). 2026-12-01: 394 `@Test`s counted statically, gate **not** re-run (docs-only session) |
| Release APKs | foss 4,167,796 bytes (clean build 2026-11-28, after several accounts) |
| AdGuard facts | owner's account read and written (throwaway server) on 2026-11-28: `docs/API.md` §3, `docs/adguard-dashboard-inventory.md`. A new session has **no** AdGuard access unless the owner provides it |
| Reproducible | yes: two fresh clones → identical APKs (commit `1e90e86`) |
| Parity with ADNS | unchanged import = ADNS's official v2.1.9 APK in all 436 app files |
| CI | `ci.yml` (gate on every push) passes (owner); `release.yml` (tag → signed, F-Droid-checked APKs) not run yet |
| Phone test | **none** — including the several-accounts migration of an existing sign-in (plan §0.7 C9) |
| Old app | NextDNS Manager+ (Java/WebView), `UpperPanda1/nextdnsmanager-plus`, frozen at `b1ef396` |

## 2. The documents

| File | Read it for | Update when |
|---|---|---|
| `CLAUDE.md` | rules, the gate, constraints, architecture, coding and testing practices, security, facts, decisions | rules, facts or status change |
| `PROJECT.md` | architecture, file map, features, how to change things, porting from ADNS, roadmap | files, features or recipes change |
| `docs/API.md` | every endpoint of both services (AdGuard official §3.1–3.8, private dashboard API §3.9); auth flows; concept mapping; open API questions (§5) | an endpoint is added or a fact re-read |
| `docs/adguard-dashboard-inventory.md` | every page of AdGuard's web dashboard and its native counterpart (the parity reference) | the website changes |
| `BUILDING.md` / `RELEASE.md` | build from source / sign, publish, F-Droid | build or release facts change |
| `CHANGES.md` | each change, how verified, phone checklist | every commit that changes something |
| `docs/superpowers/plans/` | **current: `2026-11-26-adguard-dns-integration.md` — read its §0.7 first** (critical review 2026-12-01, order from here), then §0 (revision 2026-11-28: facts, decisions D10–D16, parity table, review resolutions); `2026-11-23-roadmap-after-bootstrap.md` (phases); done: `2026-11-23-bootstrap-from-adns.md`, `2026-11-28-several-accounts.md` (Tasks 1–6) | while a plan runs |
| `docs/doc-audit-2026-11-23.md` | why each old doc was kept/dropped | never (historical) |

## 3. Open tasks

Plans: **`2026-11-26-adguard-dns-integration.md` §0.7** (critical review 2026-12-01, order from here) and
`2026-11-23-roadmap-after-bootstrap.md` (phases).

1. **Next (session): AdGuard Slice 3e — client wiring**, no UI (plan §0.7 C1, C2): per-account AdGuard clients in
   `ApiClient` (tag → headers → credential network interceptor → token authenticator, one `AdGuardRefreshLocks`), the
   auth client, AdGuard `User-Agent` and `Accept-Language`; a private-path 401 refreshes only a time-expired token.
   Two commits, tests first.
2. **Then:** Slice 5 (service-aware capabilities; Change Account for both services) → Slice 7 (AdGuard sign-in,
   "use on this phone") → Slice 6 reduced → Slices 8–10 with just-in-time shared models and private reads → 11, 12
   (§0.7 "Order from here").
3. **Owner decisions needed** (§0.7): **C3** one DNS Hub account per AdGuard login, team accounts (`X-Account-Id`)
   later — yes/no; **C4** no context chip/account sheet for AdGuard either (A2 wins over that part of D12) — yes/no;
   **C10** take roadmap Task 2.1 (exported toggle, security) off hold. Still open: D5, D6 + D15 licence, D9;
   Phase 2 questions on 2.3 (self-recovering `TokenManager`) and 2.4 (per-version dismissal).
4. **Owner phone check** (§0.7 C9) of the several-accounts build, **over an existing install** (migration): CHANGES
   2026-11-28 "What to test" lists. Session work on 3e and 5 can go on meanwhile; AdGuard screens should wait for it.
5. **Phase 1, release readiness:** release dry run (test key, then real key); owner: release key + secrets, D6, final
   name, screenshots; tag `v0.1.0`; F-Droid recipe. Phase 2: 2.2 and 2.3 done (several-accounts Tasks 3 and 1);
   2.1, 2.4 on hold. Phase 5 app lock later.
6. **Owner checks:** change the AdGuard password (it was sent in chat); confirm only the "Default" server exists.

## 4. Prompt for a new session

Copy the box and fill in the TASK part. Keep the rest: CLAUDE.md is loaded automatically, so the prompt only points
at the state, sets what "done" means, and states the task precisely.

```text
DNS Hub: Android app (Kotlin, Jetpack Compose), repository UpperPanda1/dns-hub. Work on the branch the session
instructions name.

START
1. Read handoff.md §1 and §3 and the newest CHANGES.md entry. Follow CLAUDE.md (already loaded; don't re-read it).
   Open PROJECT.md, docs/API.md and the current plan only at the sections this task needs.
2. Start the gate (CLAUDE.md §6) in the background while you read. If the Android SDK is missing, the session hook
   didn't run: CLAUDE_CODE_REMOTE=true .claude/hooks/session-start.sh. If the gate's result (tests, lint) differs
   from handoff §1, report it and wait for my answer.
3. If the permission system, network or sandbox blocks a step, stop and tell me exactly what was blocked. Don't work
   around it and don't change settings.
4. If the task is unclear or can be read two ways, ask me before building. For a feature, brainstorm and write a plan
   first (CLAUDE.md §4).

DONE MEANS
- The smallest correct change, following CLAUDE.md §8–§11 (architecture, coding, testing, security).
- For rules and API calls you add or change: tests first, failure paths included, important rules mutation-checked
  (CLAUDE.md §10).
- The gate passes; UI changes have @Previews and are reported as not seen on a phone.
- One commit per feature or fix, each with its CHANGES.md entry and doc updates (CLAUDE.md §5). Author Rafee-M, no
  Co-Authored-By or Claude-Session lines. Commit and push only when I ask.
- No new library and no new network host without my yes. Facts about NextDNS, AdGuard or libraries come from the
  live docs/API or the library source. Never ask me for keys or passwords in chat.
- The final report says: what was done; how it was verified (commands, results); what is not verified (no phone);
  the next step.

TASK
Goal: <one sentence: what should be true when this is done>
Acceptance: <observable checks, e.g. "tapping X shows Y", "test Z passes", "plan Task 2.1 done">
Out of scope: <what not to touch>
Notes: <links, screenshots, decisions already made>
```

### Example TASK (the next one)

```text
TASK
Goal: AdGuard plan Slice 3e (plan §0.7, C1 + C2): the AdGuard HTTP stack is wired per account in ApiClient, so
  later slices can call AdGuard for a stored account. No UI.
Acceptance: adGuardAccountClient factory + ApiClient.adGuardApiFor(id) + the auth client; User-Agent
  "DNSHub/<version> (Android)" and Accept-Language on AdGuard requests, never the Chrome UA; one AdGuardRefreshLocks
  for the app; a private-path 401 refreshes only when the token is past expiresAtMillis and never signs out;
  MockWebServer tests through the same factory, tests first, mutation checks recorded; gate green after each commit.
Out of scope: UI, sign-in screens, private-API reads, X-Account-Id team accounts (C3), new libraries or hosts.
Notes: owner answers on C3/C4/C10: <...>. Commit, but don't push until I say so.
```
