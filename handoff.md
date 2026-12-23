# Handoff

Read this first; CLAUDE.md is loaded automatically. Updated when the owner asks.

## 1. State right now (2026-12-23; app code unchanged since 2026-12-19)

| | |
|---|---|
| App | **DNS Hub** (working name) 0.1.0, `org.rafee_m.dnshub`: native NextDNS manager + Private DNS switch (from ADNS); several accounts (up to 20, both services); dashboards follow the active account. **AdGuard DNS built so far:** Add account → "NextDNS or AdGuard DNS" → sign-in (e-mail + password + 2FA, or API key) → choose server; Settings → "AdGuard DNS Settings" (account page: plan, usage bars, website link, Logout), "Server" (choose the server to configure), **"Devices"** (list with last activity, Add device) and **each device's page** (protection, **Use on this phone**, type, name, server, addresses, remove; 2026-12-15); Change Provider shows the AdGuard device as the phone's current choice; **"Security"** (the Security switch and its four protections, on the settings write path later pages reuse; 2026-12-17, Slice 8.1); underneath, the settings read keeps every value and lists change through one safe path (2026-12-18, Slice 8.1b, no UI); **"User rules"** (2026-12-18, Slice 8.5: page switch, account-wide counter, the rules as the website labels them, add with the website's four types, edit, delete, a switch per rule written as the website does, `!rule<rule>`); **"Blocklists"** (2026-12-19, Slice 8.6: the switch, the server's lists with an on/off switch each, "Manage blocklists" with the catalog by category, search, add/remove, a warning before problematic lists; custom lists open the website); **"Parental control"** (2026-12-19, Slice 8.7: the switch and its three protections, **Services** with search and a switch per service, **Pause schedule** with add/edit/remove, All day and pauses across midnight; categories open the website). **Not yet for AdGuard:** first run (an AdGuard-only user without Shizuku/ADB can't get in), a notice when the sign-in expires, the other server settings pages, Home, Stats, Logs (tabs hidden). Kotlin/Compose, GPL-3.0 |
| Branch | `claude/magical-noether-4po977`, tip `4ffe5cb` pushed: **66 commits ahead of `main`** `76217a2`, 194 files (GitHub compare, 2026-12-23; a cloud clone is shallow, so local counts are wrong); **no open pull request** (#1 and #2 are closed). The docs of the fifth review (2026-12-23) come on top |
| Base | ADNS `eyalm2000/adns` `v2.1.9` (`76b100a`, MIT) |
| Gate | last local run: **green, 826 tests per flavor** (744 before 8.7), lint no new issues, both release APKs, instrumented tests compile, from a clean build [run 2026-12-19 on `6e547a5`, Slice 8.7 with its review fixes]. In this sandbox the gate needs `--max-workers=2 -Pkotlin.daemon.jvmargs=-Xmx4g` (four Kotlin compiles in one 2 GB compiler run out of memory; `gradle.properties` unchanged). **CI green on the tip `4ffe5cb`** (run 50468931959); CI checks only each push's tip [run 2026-12-23, `gh api …/actions/runs`]. Not run on 2026-12-23 (docs only, owner) |
| Release APKs | foss **4,417,608** bytes (clean build 2026-12-19, Slice 8.7 with its review fixes, +34,916); before: 4,382,692 (after merging Slice 8.6; 8.5 alone 4,355,032, 8.6 alone 4,349,344). R8 `mapping.txt` keeps all 54 AdGuard DTO classes and their field names [run 2026-12-15] |
| CI APKs | `ci.yml` attaches **signed** copies (`apks-<commit>` → `DNS-Hub-ci-<commit>-foss.apk`). Until the owner sets the four `CI_*` secrets (RELEASE.md §3b) they use a throw-away key: uninstall before installing the next one |
| Fresh installs only | the account migration and ADNS's old-format readers were removed (owner, 2026-12-01): no data is carried over from ADNS or earlier test builds |
| AdGuard facts | `docs/API.md` §3 (live checks 2026-11-28, 2026-12-01, 2026-12-15; spec **v1.17.4**): the private `/api/v1/` refuses API keys (only e-mail/password tokens work); `user.email` is null with an API key (`accounts[].owner_email` has it); v2 `dns_servers.device_ids` is always empty; the settings PUT is partial, lists are replaced (all four kinds; rules stored verbatim, an unknown blocklist id fails the whole write, 2026-12-18). Live checks are allowed (D18) only with credentials the owner gives in that session; tokens are revoked at the end **2026-12-19:** the pause schedule (`daily_schedule`) is replaced whole too; a repeated day is silently collapsed to its first entry; the website lets a pause cross midnight (two periods); the service-group chips only filter (`docs/API.md` §3.4, AdGuard plan §0.13). **2026-12-23:** Access: allowed clients are only exceptions to the blocked ones, `1234` is stored as `AS1234` (`docs/API.md` §3.5) |
| Phone test | **none** of anything, after 66 commits (still the biggest open risk, AdGuard plan §0.14 L10). Script: `docs/phone-test.md` (sections up to N = Parental control); the tip's CI APK once pushed. This sandbox has no KVM, so no emulator here either |
| Sandbox | Reachability depends on the session's network settings (refused 2026-12-13 and 2026-12-17, fine 2026-12-15, 12-18, 12-19); check before relying on it. **2026-12-19:** `api.adguard-dns.io`, `adguard-dns.io`, `auth.adguardaccount.com` answered; headless Chromium signed in to the dashboard (two-step form: e-mail, Enter, then password). `repo.gradle.org` refused earlier, not needed. **A token pair from 2026-12-19 was not revoked** (AdGuard plan §0.13 K12): change the throwaway password. **2026-12-23:** all hosts answered; the API token was revoked and checked (401). The dashboard shows an empty password field again after the e-mail step: wait for "Enter the password for …", then type it. The headless **website session could not be signed out** and stays valid until it expires or the password changes |

## 2. The documents

| File | Read it for | Update when |
|---|---|---|
| `CLAUDE.md` | rules, the gate, constraints, architecture, coding and testing practices, security, facts, decisions | rules, facts or status change |
| `PROJECT.md` | architecture, file map, features, how to change things, porting from ADNS, roadmap | files, features or recipes change |
| `docs/API.md` | every endpoint of both services (AdGuard official §3.1–3.8, private dashboard API §3.9); auth flows; concept mapping; open API questions (§5) | an endpoint is added or a fact re-read |
| `docs/adguard-dashboard-inventory.md` | every page of AdGuard's web dashboard and its native counterpart (the parity reference) | the website changes |
| `BUILDING.md` / `RELEASE.md` | build from source / sign, publish, F-Droid | build or release facts change |
| `CHANGES.md` | each change, how verified, phone checklist | every commit that changes something |
| `docs/phone-test.md` | the one phone script (sections A–N) | every slice adds its checks |
| `docs/superpowers/specs/2026-12-01-adguard-screens-design.md` | **the AdGuard screens design (approved): every screen, its data, API-key limits, UI checklist** (§7.9 corrected 2026-12-19) | a screen is built or the design changes |
| `docs/superpowers/plans/` | **Overall: `2026-11-26-adguard-dns-integration.md` — read its §0.14 first** (fifth review 2026-12-23: L1–L10, order from here); the earlier reviews §0.13 → §0 are history. **Next: Slice 7c, plan `2026-12-23-account-parity.md`, written, waiting for the owner's yes.** Done: bootstrap, several accounts, service-aware dashboards, AdGuard sign-in, devices and phone use, 8.1, 8.1b, 8.5 (`2026-12-18-adguard-user-rules.md`), 8.6 (`2026-12-18-adguard-blocklists.md`), 8.7 (`2026-12-19-adguard-parental.md`); phases: `2026-11-23-roadmap-after-bootstrap.md` | while a plan runs |
| `docs/doc-audit-2026-11-23.md` | why each old doc was kept/dropped | never (historical) |

## 3. Open tasks

The order lives in **AdGuard plan §0.14 "Order from here"**; this section only mirrors it (K10: the reviews are not
copied here any more).

**Screen progress** (design `docs/superpowers/specs/2026-12-01-adguard-screens-design.md`)

| Design § | Screen | State |
|---|---|---|
| — | First run with AdGuard; dashboard only without the permission; expired sign-in notice; removing a signed-out account | **missing** (Slice 7c, next) |
| 7.1, 7.2 | Add account → service choice; AdGuard sign-in (password + 2FA, API key), server choice | **built** 2026-12-01 |
| 7.14 | Account page (official part) | **built** 2026-12-01; private parts open (8b) |
| 7.4 | Servers: choose | **built**; create / rename / delete open (8.8) |
| 7.11 | Devices list, add, device page (protection, Use on this phone, type, name, server, addresses, remove) | **built** 2026-12-13 / 12-15; DoH password, IPv4 *Assign*, linked IP open (8.9) |
| 7.0 | Settings server group | **partly**: Server, Devices, Blocklists, Security, Parental control, User rules; summaries and master switches with 8.3 |
| 7.6 | Security | **built** 2026-12-17 (8.1) |
| 7.8 | User rules | **built** 2026-12-18 (8.5; Import/Export/editor → 8.5b, Check a domain → 8b) |
| 7.7 | Blocklists (built-in) | **built** 2026-12-19 (8.6; details sheet and custom lists → 8b) |
| 7.9 | Parental control | **built** 2026-12-19 (8.7: switches, Services, Pause schedule; categories page and service-group chips → 8b) |
| 7.10, 7.5 | Access, Advanced | open (8.4, 8.2; after M1 if the owner agrees: L6) |
| 7.13 | Logs (tab hidden for AdGuard accounts) | open (Slice 10 as 10.1–10.3, in M1) |
| 7.3 | Home (Connected card, honest headline, server switches) | open (Slice 6, in M1) |
| 7.12 | Stats (tab hidden for AdGuard accounts) | open (Slice 9a from official calls, in M1 if the owner agrees: L6; the rest after) |

Everything built is tested on the JVM, has previews (not seen) and has **never run on a phone**.

**Owner (open items)**
1. **Slice 7c:** yes/no to P1–P5 (plan `2026-12-23-account-parity.md`).
2. **New M1 (L6, changes D21; settles K11):** Slice 7c and a first Stats tab in; Access, server group and Advanced after M1. Recommended: yes.
3. **Phone run (K9, L10):** recommended right after 7c, as a fresh install from first run; then a pull request to `main`.
4. **H5:** D15 option (recommended (a): dashboard wording now, ask AdGuard in parallel).
5. **Credentials:** change the throwaway account's password before anything real depends on it (it also ends the
   website session of 2026-12-23 and the token of 2026-12-19); the AdGuard password and API key sent in chat on
   2026-12-01; set the `CI_*` secrets (RELEASE.md §3b).

**Next tasks for sessions, in order** (AdGuard plan §0.14)
1. **Slice 7c Account parity**, Tasks 1–7 → phone run.
2. **Slice 10** Logs (10.1 → 10.2 → 10.3) → **9a** Stats → **6** Home → **11** wording = **M1**: phone run, merge, test
   release.
3. After M1: 8.4, 8.3, 8.2, 8.5b, 8.8, 8.9, 8b, 9, 9b, 10b, 12. Still open decisions: D5, D6 + D15 licence, D9;
   roadmap 2.4.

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
Goal: Slice 7c, account parity: an AdGuard-only user can set up and use DNS Hub like a NextDNS user (plan
  docs/superpowers/plans/2026-12-23-account-parity.md, P1–P5 approved).
Acceptance: Tasks 1–7 of the plan, one commit each (5a and 5b separate): accounts survive an unreadable entry; profile
  actions stay with their account; a signed-out account can be removed; an expired AdGuard sign-in is announced;
  "Dashboard only" works for any account; first run offers "AdGuard DNS account". Tests first, mutation checks recorded;
  previews light and dark; gate passes; CHANGES, docs/phone-test.md section O and docs updated.
Out of scope: Home, Logs, Stats, Access, team accounts.
Notes: the stored value "nextdns_control_only" must not change. No new library, no new host. Commit and push when I ask.
```
