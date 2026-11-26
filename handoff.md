# Handoff

Read this first; CLAUDE.md is loaded automatically. Updated when the owner asks.

## 1. State right now (2026-11-26)

| | |
|---|---|
| App | **DNS Hub** (working name) 0.1.0, `org.rafee_m.dnshub`: native NextDNS manager + Private DNS switch (from ADNS); AdGuard DNS and several accounts planned. Kotlin/Compose, GPL-3.0 |
| Repository | `UpperPanda1/dns-hub`, branch `main`: ADNS `v2.1.9` history (304 commits) + our commits on top |
| Base | ADNS `eyalm2000/adns` `v2.1.9` (`76b100a`, MIT); ADNS sha last looked at: `76b100a` |
| Gate | **green** [run 2026-11-26, 6 min 51 s]: 228 tests per flavor (224 ADNS + 4 ours), lint clean (baseline 34 + 1 hint), both release APKs, instrumented tests compile. First run in a fresh sandbox ~7–9 min |
| Release APKs | 4,113,688 bytes each (unsigned, foss and normal) |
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
| `docs/API.md` | every endpoint of both services; auth flows; concept mapping; open API questions | an endpoint is added or a fact re-read |
| `BUILDING.md` / `RELEASE.md` | build from source / sign, publish, F-Droid | build or release facts change |
| `CHANGES.md` | each change, how verified, phone checklist | every commit that changes something |
| `docs/superpowers/plans/` | **current: `2026-11-23-roadmap-after-bootstrap.md`** (phases) and **`2026-11-26-adguard-dns-integration.md`** (Phase 4 in detail, with the account foundation of Phase 3); done: `2026-11-23-bootstrap-from-adns.md` | while a plan runs |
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
3. **Phase 4, AdGuard DNS + service-neutral app:** plan `2026-11-26-adguard-dns-integration.md`. Waits for the owner's
   decisions **D10–D14** and a **test API key** (secure form only) for Slice 0. Slices 1–2 (API layer, auth) don't
   depend on the decisions.
4. **Phases 3 and 5:** several accounts (with D10 = A it is the AdGuard plan's Slice 3), app lock.
5. **Owner decisions** when they come up: D5, D6, D9, D10–D14 (CLAUDE.md §14).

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
Goal: AdGuard plan (docs/superpowers/plans/2026-11-26-adguard-dns-integration.md) Slice 0 and Slice 1.
Acceptance: Slice 0: every [verify] row of docs/API.md §5 (item 1) answered or marked still open, scrubbed fixtures in
  app/src/test/resources/adguard/; Slice 1: its commits, tests first against MockWebServer, AG-5 and AG-6 covered,
  gate green after each commit.
Out of scope: UI, accounts (Slice 3), writes to my AdGuard account beyond the throwaway test server.
Notes: decisions D10–D14: <answers>. Ask for the test API key with the secure credential form, never in chat.
  Commit, but don't push until I say so.
```

The Phase 2 fixes (on hold) use the same box with Goal "Roadmap plan Phase 2 (Tasks 2.1–2.4)".
