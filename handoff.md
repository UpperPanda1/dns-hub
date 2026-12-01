# Handoff

Read this first; CLAUDE.md is loaded automatically. Updated when the owner asks.

## 1. State right now (2026-12-01, end of session)

| | |
|---|---|
| App | **DNS Hub** (working name) 0.1.0, `org.rafee_m.dnshub`: native NextDNS manager + Private DNS switch (from ADNS); several NextDNS accounts (up to 20); dashboards follow the active account. **AdGuard DNS: first screens built** (2026-12-01): Add account → "NextDNS or AdGuard DNS" → AdGuard sign-in (e-mail + password + 2FA, or API key) → choose server; Settings → "AdGuard DNS Settings" (account page: plan, usage bars, website link, Logout) and "Server" (choose the server to configure). Kotlin/Compose, GPL-3.0 |
| Branch | `claude/magical-noether-4po977` (pushed 2026-12-01), on top of `main` `76217a2`; no pull request yet |
| Base | ADNS `eyalm2000/adns` `v2.1.9` (`76b100a`, MIT) |
| Gate | **green, 453 tests per flavor (224 ADNS + 229 ours)**, lint clean (baseline 34 + 1 hint), both release APKs, instrumented tests compile [run 2026-12-01]; CI on GitHub green for `eca8496` (run 46622956277, incl. the new signing step) |
| Release APKs | foss 4,220,436 bytes (clean build 2026-12-01) |
| CI APKs | `ci.yml` attaches **signed** copies (`apks-<commit>` → `DNS-Hub-ci-<commit>-foss.apk`). Until the owner sets the four `CI_*` secrets (RELEASE.md §3b) they use a throw-away key: uninstall before installing the next one |
| Fresh installs only | the account migration and ADNS's old-format readers were removed (owner, 2026-12-01): no data is carried over from ADNS or earlier test builds |
| AdGuard facts | `docs/API.md` §3 (live checks 2026-11-28 and 2026-12-01): the private `/api/v1/` refuses API keys (only e-mail/password tokens work); `user.email` is null with an API key (`accounts[].owner_email` has it); v2 `dns_servers.device_ids` is always empty. Live checks are allowed (D18) only with credentials the owner gives in that session; tokens are revoked at the end |
| Phone test | **none** of anything; CHANGES "What to test" lists are the checklist |

## 2. The documents

| File | Read it for | Update when |
|---|---|---|
| `CLAUDE.md` | rules, the gate, constraints, architecture, coding and testing practices, security, facts, decisions | rules, facts or status change |
| `PROJECT.md` | architecture, file map, features, how to change things, porting from ADNS, roadmap | files, features or recipes change |
| `docs/API.md` | every endpoint of both services (AdGuard official §3.1–3.8, private dashboard API §3.9); auth flows; concept mapping; open API questions (§5) | an endpoint is added or a fact re-read |
| `docs/adguard-dashboard-inventory.md` | every page of AdGuard's web dashboard and its native counterpart (the parity reference) | the website changes |
| `BUILDING.md` / `RELEASE.md` | build from source / sign, publish, F-Droid | build or release facts change |
| `CHANGES.md` | each change, how verified, phone checklist | every commit that changes something |
| `docs/superpowers/specs/2026-12-01-adguard-screens-design.md` | **the AdGuard screens design (approved): every screen, its data, API-key limits, UI checklist, build order** | a screen is built or the design changes |
| `docs/superpowers/plans/` | **current: `2026-11-26-adguard-dns-integration.md` — read its §0.7 first** (critical review 2026-12-01, order from here), then §0 (revision 2026-11-28: facts, decisions D10–D16, parity table, review resolutions); `2026-11-23-roadmap-after-bootstrap.md` (phases); done: `2026-11-23-bootstrap-from-adns.md`, `2026-11-28-several-accounts.md` (Tasks 1–6) | while a plan runs |
| `docs/doc-audit-2026-11-23.md` | why each old doc was kept/dropped | never (historical) |

## 3. Open tasks

Current design: **`docs/superpowers/specs/2026-12-01-adguard-screens-design.md`** (approved, with the recommended
answers to Q1–Q5): every AdGuard screen, its data, the API-key limits (§4.3), the UI checklist (§5) and the build
order (§9). Done plan: `docs/superpowers/plans/2026-12-01-adguard-sign-in-and-account.md`. Overall order: AdGuard plan
`2026-11-26-adguard-dns-integration.md` §0.7.

**Screen progress (critical review, end of 2026-12-01)**

| Design § | Screen | State |
|---|---|---|
| 7.1, 7.2 | Add account → service choice; AdGuard sign-in (password + 2FA, API key), server choice | **built** (tests, previews; not seen on a phone; never run against the live API from the app) |
| 7.14 | Account page (official part: e-mail, method, plan, usage bars, website link, Logout + revoke) | **built**; private parts (log settings, API keys, custom domains) open (Slice 8b) |
| 7.4 | Servers: choose | **built**; create / rename / delete open (Slice 8) |
| 7.0 | Settings server group | **partly**: only "Server"; Devices, Blocklists, Security, Parental, Rules, Access, Advanced rows come with their pages |
| 7.11 | Devices + device page + **Use on this phone** | **open — next** (needs one design decision, below) |
| 7.3 | Home (Connected card, usage strip, server cards) | open (Slice 6 reduced) |
| 7.5–7.10 | Advanced, Security, Blocklists, Rules, Parental, Access | open (Slice 8 / 8b) |
| 7.12, 7.13 | Stats, Logs (tabs hidden for AdGuard accounts today) | open (Slices 9, 10) |

**Gaps and risks found in the review**
- **"Use on this phone" needs a design decision first:** the Private DNS side knows one "enhanced" provider
  (`nextdns`) and **one** stored enhanced hostname (`ProviderSelectionRepository`). An AdGuard device needs either a
  second enhanced provider `adguard_account` with its own hostname slot (plus the Change Provider / onboarding
  entries) or the existing **Custom hostname** selection. Brainstorm with the owner before building (design §7.11,
  AdGuard plan Slice 7 "`PrivateDnsLink`").
- **D15 wording not checked:** the new AdGuard labels are in our own words; the dashboard's string table could not be
  re-read (a headless web sign-in sends no password, design §2 F-F). Check the labels when the next pages are built.
- **R8:** AdGuard DTOs are now used by app code in release builds. The keep rules cover `data.adguard.api.**`; a
  real sign-in in a release APK on a phone is the only proof.
- **Phone:** nothing has been tested on a device (CHANGES lists for C10, fresh-install, AdGuard sign-in, account
  page).

**Next tasks, in order**
1. **Owner:** set the `CI_*` secrets (RELEASE.md §3b), install the CI APK, run the CHANGES "What to test" lists
   (2026-12-01 entries). Change the AdGuard password and delete the API key that were sent in chat.
2. **Slice 7 part 2:** brainstorm "Use on this phone" for AdGuard (above), then devices list, add device, device
   page (addresses, protection switch, Use on this phone).
3. **Slice 6 reduced:** AdGuard Home (Connected card, usage strip, server protection switches; Q5: device switches
   stay on the Devices page).
4. **Slice 8:** server create/rename/delete, Security, Advanced, Access, Rules, Blocklists, Parental (official API).
5. Slices 8b (private features, password logins only), 9 (Stats), 10 (Logs), 11, 12.
6. Still open decisions: D5, D6 + D15 licence, D9; roadmap 2.4; Phase 1 release readiness (release dry run, key).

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
Goal: AdGuard plan Slice 7 part 2: an AdGuard device can be added, inspected and put on this phone.
Acceptance: brainstorm first how an AdGuard device's hostname fits the Private DNS provider model (enhanced provider
  "adguard_account" vs Custom hostname; handoff §3) and get my choice; then Settings → AdGuard server group →
  Devices (list, add with name/type/server and the limit pre-check) → device page (protection switch, DoT/DoH/DoQ
  addresses with copy, "Use on this phone" with the hostname from dns_over_tls_url, delete with confirmation); tests
  first, previews light/dark, gate green after each commit.
Out of scope: Home, settings pages, Stats, Logs; private API; new libraries or hosts.
Notes: design docs/superpowers/specs/2026-12-01-adguard-screens-design.md §7.11, §4. Commit and push when done.
```
