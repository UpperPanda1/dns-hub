# Handoff

Read this first; CLAUDE.md is loaded automatically. Updated when the owner asks.

## 1. State right now (2026-11-23)

| | |
|---|---|
| App | **DNS Hub** (working name): NextDNS + AdGuard DNS manager on Android, Kotlin/Compose, GPL-3.0 |
| Repository | `UpperPanda1/dns-hub` `main`: ADNS `v2.1.9` with full history (304 commits) + our docs, `LICENSE`, `NOTICE`. Not built yet |
| Base | ADNS `eyalm2000/adns` `v2.1.9` (`76b100a`, MIT), history is the base of `main`; ADNS sha last looked at: `76b100a` |
| Build / tests / lint | none yet. After import, expect 224 unit tests per flavor; lint result unknown |
| CI | none yet (plan Task 4) |
| Phone test | none |
| Old app | NextDNS Manager+ (Java/WebView), `UpperPanda1/nextdnsmanager-plus`, frozen at `b1ef396` |

## 2. The documents

| File | Read it for | Update when |
|---|---|---|
| `CLAUDE.md` | rules, the gate, constraints, architecture, coding and testing practices, security, facts, decisions | rules, facts or status change |
| `PROJECT.md` | architecture, file map, features, how to change things, porting from ADNS, roadmap | files, features or recipes change |
| `docs/API.md` | every endpoint of both services; auth flows; concept mapping; open API questions | an endpoint is added or a fact re-read |
| `BUILDING.md` / `RELEASE.md` | build from source / sign, publish, stores | build or release facts change |
| `CHANGES.md` | each change, how verified, phone checklist | every commit that changes something |
| `docs/superpowers/plans/` | plans; current: `2026-11-23-bootstrap-from-adns.md` | while a plan runs |
| `docs/doc-audit-2026-11-23.md` | why each old doc was kept/dropped | never (historical) |

## 3. Open tasks

1. **Bootstrap plan**, Tasks 1–7, in order (import → sandbox + first gate → rename → CI → lint gate → identity →
   release workflow).
2. Then PROJECT.md §8 step 7 onwards: fixes found in review, several accounts, AdGuard DNS, app lock, stores.
3. **Owner:** D5–D9 (CLAUDE.md §14) when they come up; release key + secrets before the first release.

## 4. Prompt for a new session

Copy the box and fill in the TASK part. Keep the rest: CLAUDE.md is loaded automatically, so the prompt only points
at the state, sets what "done" means, and states the task precisely.

```text
DNS Hub: Android app (Kotlin, Jetpack Compose), repository UpperPanda1/dns-hub. Work on the branch the session
instructions name.

START
1. Read handoff.md §1 and §3 and the newest CHANGES.md entry. Follow CLAUDE.md (already loaded; don't re-read it).
   Open PROJECT.md and docs/API.md only at the sections this task needs.
2. If the app code is present, start the gate (CLAUDE.md §6) in the background while you read. Report any mismatch
   with handoff §1 (tests, lint).
3. If the gate result differs from handoff §1, report it and wait for my answer.
4. If the permission system, network or sandbox blocks a step, stop and tell me exactly what was blocked. Don't work
   around it and don't change settings.
5. If the task is unclear or can be read two ways, ask me before building. For anything beyond a small fix, brainstorm
   and write a plan first (CLAUDE.md §4).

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
Acceptance: <observable checks, e.g. "tapping X shows Y", "test Z passes", "plan Task 3 done">
Out of scope: <what not to touch>
Notes: <links, screenshots, decisions already made>
```

### Example TASK (the next one)

```text
TASK
Goal: Bootstrap plan Tasks 1–3: ADNS-only files removed, the app building, and renamed to org.rafee_m.dnshub.
Acceptance: three commits as the plan describes (the Task 1 commit is exempt from the gate, which can't run yet:
  say so in its message); the gate passes after Tasks 2 and 3 with the same test count;
  grep finds no com.eyalm.adns; CLAUDE.md §6 and handoff §1 updated with the real numbers.
Out of scope: identity (Task 6), CI, any behaviour change.
Notes: commit, but don't push until I say so.
```
