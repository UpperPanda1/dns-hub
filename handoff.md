# Handoff

Read this first; CLAUDE.md is loaded automatically. Updated when the owner asks.

## 1. State right now (2026-11-28)

| | |
|---|---|
| App | **DNS Hub** (working name) 0.1.0, `org.rafee_m.dnshub`: native NextDNS manager + Private DNS switch (from ADNS); AdGuard DNS in progress (API layer + sign-in code built, **no screens**), several accounts planned. Kotlin/Compose, GPL-3.0 |
| Repository | `UpperPanda1/dns-hub`. `main`: ADNS `v2.1.9` history + our commits up to `1567660`. **AdGuard work (8 commits, `35c66ad`…`6808d5b`) is only on branch `claude/gallant-volta-xeqr6y`, not merged into `main` yet** |
| Base | ADNS `eyalm2000/adns` `v2.1.9` (`76b100a`, MIT); ADNS sha last looked at: `76b100a` |
| Gate | **green** on `claude/gallant-volta-xeqr6y` [run 2026-11-28, 6 min 44 s]: **315 tests per flavor** (224 ADNS + 4 ours + 87 AdGuard), lint clean (baseline 34 + 1 hint), both release APKs, instrumented tests compile. `main` alone: 228. First run in a fresh sandbox ~7–9 min |
| Release APKs | foss 4,146,456 bytes on the branch (`main`: 4,113,688), clean build 2026-11-28 |
| AdGuard facts | owner's account read and written (throwaway server) on 2026-11-28: `docs/API.md` §3, `docs/adguard-dashboard-inventory.md`. A live OAuth token is kept in that session's scratchpad only (owner's choice); a new session has **no** AdGuard access unless the owner provides it |
| Reproducible | yes: two fresh clones → identical APKs (commit `1e90e86`) |
| Parity with ADNS | unchanged import = ADNS's official v2.1.9 APK in all 436 app files |
| CI | `ci.yml` (gate on every push) and `release.yml` (tag → signed, F-Droid-checked APKs) added; **neither has run on GitHub yet** |
| Phone test | none |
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
| `docs/superpowers/plans/` | **current: `2026-11-26-adguard-dns-integration.md` — read its §0 first** (revision 2026-11-28: facts, decisions D10–D16, parity table, revised slices, review resolutions) and `2026-11-23-roadmap-after-bootstrap.md` (phases); done: `2026-11-23-bootstrap-from-adns.md` | while a plan runs |
| `docs/doc-audit-2026-11-23.md` | why each old doc was kept/dropped | never (historical) |

## 3. Open tasks

Plan: `docs/superpowers/plans/2026-11-23-roadmap-after-bootstrap.md`.

1. **Phase 1, release readiness:** first CI run on GitHub (after a push); release dry run (test key, then real key);
   owner: release key + secrets, D6 (NextDNS string catalog), final name, screenshots; tag `v0.1.0`; F-Droid recipe.
2. **Phase 2, fixes found in review** (on hold, owner 2026-11-26): shortcut toggle (2.1), expiry race (2.2), device
   transfer (2.3), update-check robustness (2.4). Checked against the code on 2026-11-26: all four are real; 2.3 is
   worse than written (after a transfer Tink's `AndroidKeysetManager.build()` throws, so `saveApiKey` would crash
   every sign-in; read in the Tink 1.22.0 bytecode); 2.4's "`JSONArray(null)`" can't happen (OkHttp 5.4.0
   `Response.body` is `@NotNull`), but an empty `tag_name` crashes and the "dismissed" flag isn't per version. Owner
   questions still open: per-version dismissal (2.4), self-recovering `TokenManager` (2.3), order.
3. **Merge** `claude/gallant-volta-xeqr6y` into `main` (owner: pull request), or start the next session from that
   branch. Without it a new session doesn't see the AdGuard work.
4. **Phase 4, AdGuard DNS** (plan `2026-11-26-adguard-dns-integration.md`, §0.4 order): **done** Slice 0 (live
   reads + write tests), 1a–1d (official API layer, 34 operations), 2 (sign-in, token refresh, credential
   interceptor; review fixes applied). **Next, in order:** Slice 3 (account foundation = Phase 3 core: encrypted
   per-account credential store, account list, migration of today's NextDNS key, per-account clients with
   `AdGuardRequestTagInterceptor`, per-account expiry; split 3a–3d, plan R6) → 1e (private-API reads) → 4 (shared
   screens onto plain models, refactor only) → 5 (capabilities, provider id, Private DNS link) → **6 onward: screens**
   (app shell, AdGuard sign-in, settings, stats, logs).
5. **Phase 3 owner questions** (needed before Slice 3; roadmap Phase 3): maximum number of accounts; how the
   account switcher looks (plan §2.1–2.2 proposes a context chip + bottom sheet); what "linked to Private DNS" means
   with several accounts (plan §3.7 proposes: one link, switching accounts never writes Private DNS); signing out of
   one account (plan §4.12: OAuth → revoke + local delete; key → local delete + "revoke it on the website").
6. **Phases 2 and 5:** Phase 2 fixes 2.2 (expiry race) and 2.3 (device transfer) are absorbed by Slice 3 (3c, 3d);
   2.1, 2.4 still on hold. App lock later.
7. **Owner decisions** still open: D5, D6 + the licence of AdGuard's wording (D15), D9. Decided 2026-11-28: D10–D16.
8. **Owner checks:** change the AdGuard password (it was sent in chat); confirm only the "Default" server exists;
   later on the phone, per CHANGES "What to test".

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
Goal: AdGuard plan Slice 3 (account foundation = roadmap Phase 3 core), so NextDNS and AdGuard accounts can be
  stored and used side by side; then Slice 1e if time allows. No screens yet (they start at Slice 6).
Acceptance: plan §0.4 / §0.6 R6 split: 3a stores + migration of today's NextDNS key (AG-17), 3b per-account
  credential lookup (refactor only), 3c per-account expiry (test fails first; absorbs roadmap Task 2.2),
  3d backup/device-transfer exclusions (AG-18; absorbs Task 2.3); AdGuard clients built per account with
  AdGuardRequestTagInterceptor; NextDNS behaviour unchanged (AG-20); gate green after each commit.
Out of scope: UI, new libraries, writes to my AdGuard account.
Notes: Phase 3 answers: <max accounts>, <switcher: context chip + sheet as plan §2.1–2.2, yes/no>,
  <Private DNS link: as plan §3.7, yes/no>, <sign-out of one account: as plan §4.12, yes/no>.
  Branch: start from claude/gallant-volta-xeqr6y (or main after the merge). Brainstorm Phase 3 briefly first.
  Commit, but don't push until I say so.
```
