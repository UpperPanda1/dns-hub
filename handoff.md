# Handoff

Read this first; CLAUDE.md is loaded automatically. Updated when the owner asks.

## 1. State right now (2026-12-01)

| | |
|---|---|
| App | **DNS Hub** (working name) 0.1.0, `org.rafee_m.dnshub`: native NextDNS manager + Private DNS switch (from ADNS); **several NextDNS accounts built** (up to 20, Settings → Change Account); AdGuard DNS: API layer, sign-in logic, credential storage and per-account clients built (`ApiClient.adGuardApiFor`), **no screens**. Kotlin/Compose, GPL-3.0 |
| Repository | `UpperPanda1/dns-hub`. `main` = `76217a2`: ADNS `v2.1.9` history + our commits, **AdGuard work and several accounts merged** (pull requests, 2026-11-28/30) |
| Base | ADNS `eyalm2000/adns` `v2.1.9` (`76b100a`, MIT); ADNS sha last looked at: `76b100a` |
| Gate | **green, 403 tests per flavor** (224 ADNS + 179 ours), lint clean (baseline 34 + 1 hint), both release APKs, instrumented tests compile [run 2026-12-01, ~7½ min]; the gate passes on GitHub too (owner, 2026-12-01) |
| Release APKs | foss 4,167,796 bytes (clean build 2026-12-01, after Slice 3e; unchanged since 2026-11-28) |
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

1. **Done 2026-12-01: AdGuard Slice 3e** (plan §0.7 C1, C2): per-account AdGuard clients in `ApiClient`, AdGuard
   `User-Agent`/`Accept-Language`, private-path refresh of an expired token. No UI.
2. **Next (session): Slice 5 — service-aware app** (plan §0.7 order, C5): `deriveAppCapabilities` knows the active
   account's service; `ActivationMode.DashboardOnly`; provider id `adguard_account`; `PrivateDnsLink`;
   `adGuardPrivateDnsHostname`; Change Account for both services. Logic first (test table), then the small UI
   changes. Brainstorm briefly first (it changes what screens show). Then Slice 7 (AdGuard sign-in).
3. **Owner decisions** (§0.7): decided 2026-12-01: **C3** yes, one DNS Hub account per AdGuard login (D17); **C4**
   no chip, native UI elements (D12 updated). Open: **C10** take roadmap Task 2.1 (exported toggle, security) off
   hold (explained to the owner 2026-12-01). Still open: D5, D6 + D15 licence, D9;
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
Goal: AdGuard plan Slice 5 (§0.7 order, C5): the app is service-aware, so an AdGuard account can be active without
  NextDNS screens claiming "signed out", ready for the AdGuard sign-in (Slice 7).
Acceptance: deriveAppCapabilities takes the active account's service (test table first); ActivationMode
  DashboardOnly (storageValue unchanged); ProviderId("adguard_account"); PrivateDnsLink store;
  adGuardPrivateDnsHostname(device) pure + tests (".d." hosts, malformed URLs); Change Account shown whenever accounts
  exist; Add account asks "NextDNS or AdGuard DNS" (AdGuard sign-in itself is Slice 7); previews light/dark;
  NextDNS behaviour unchanged; gate green after each commit.
Out of scope: AdGuard sign-in screens, AdGuard dashboards, new libraries or hosts.
Notes: C3 = one account per AdGuard login (D17); C4 = no chip, native UI (D12); C10: <...>. Commit and push when done.
```
