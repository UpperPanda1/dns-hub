# Handoff

Read this first; CLAUDE.md is loaded automatically. Updated when the owner asks.

## 1. State right now (2026-11-23)

| | |
|---|---|
| App | **DNS Hub** (working name) 0.1.0, `org.rafee_m.dnshub`: native NextDNS manager + Private DNS switch (from ADNS); AdGuard DNS and several accounts planned. Kotlin/Compose, GPL-3.0 |
| Repository | `UpperPanda1/dns-hub`, branch `main`: ADNS `v2.1.9` history (304 commits) + our commits on top |
| Base | ADNS `eyalm2000/adns` `v2.1.9` (`76b100a`, MIT); ADNS sha last looked at: `76b100a` |
| Gate | **green** [run 2026-11-23]: 228 tests per flavor (224 ADNS + 4 ours), lint clean (baseline 34 + 1 hint), both release APKs, instrumented tests compile. First run in a fresh sandbox ~9 min |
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
| `docs/superpowers/plans/` | **current: `2026-11-23-roadmap-after-bootstrap.md`**; done: `2026-11-23-bootstrap-from-adns.md` | while a plan runs |
| `docs/doc-audit-2026-11-23.md` | why each old doc was kept/dropped | never (historical) |

## 3. Open tasks

Plan: `docs/superpowers/plans/2026-11-23-roadmap-after-bootstrap.md`.

1. **Phase 1, release readiness:** first CI run on GitHub (after a push); release dry run (test key, then real key);
   owner: release key + secrets, D6 (NextDNS string catalog), final name, screenshots; tag `v0.1.0`; F-Droid recipe.
2. **Phase 2, fixes found in review** (ready to execute): shortcut toggle (2.1), expiry race (2.2), device transfer
   (2.3), update-check robustness (2.4).
3. **Phases 3–5:** several accounts, AdGuard DNS, app lock: each starts with brainstorming and its own plan.
4. **Owner decisions** when they come up: D5, D6, D9 (CLAUDE.md §14).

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
Goal: Roadmap plan Phase 2 (Tasks 2.1–2.4): the four fixes found in review.
Acceptance: four commits, one per task, each with failing-first tests, a mutation check and a CHANGES entry; the gate
  passes after each; the fact checks in Tasks 2.1 and 2.3 recorded with links in CLAUDE.md §12.
Out of scope: several accounts, AdGuard, UI changes beyond what the fixes need.
Notes: commit, but don't push until I say so.
```
