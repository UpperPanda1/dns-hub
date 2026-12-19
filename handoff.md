# Handoff

Read this first; CLAUDE.md is loaded automatically. Updated when the owner asks.

## 1. State right now (2026-12-19)

| | |
|---|---|
| App | **DNS Hub** (working name) 0.1.0, `org.rafee_m.dnshub`: native NextDNS manager + Private DNS switch (from ADNS); several accounts (up to 20, both services); dashboards follow the active account. **AdGuard DNS built so far:** Add account → "NextDNS or AdGuard DNS" → sign-in (e-mail + password + 2FA, or API key) → choose server; Settings → "AdGuard DNS Settings" (account page: plan, usage bars, website link, Logout), "Server" (choose the server to configure), **"Devices"** (list with last activity, Add device) and **each device's page** (protection, **Use on this phone**, type, name, server, addresses, remove; 2026-12-15); Change Provider shows the AdGuard device as the phone's current choice; **"Security"** (the Security switch and its four protections, on the settings write path later pages reuse; 2026-12-17, Slice 8.1); underneath, the settings read keeps every value and lists change through one safe path (2026-12-18, Slice 8.1b, no UI); **"User rules"** (2026-12-18, Slice 8.5: page switch, account-wide counter, the rules as the website labels them, add with the website's four types, edit, delete, a switch per rule written as the website does, `!rule<rule>`); **"Blocklists"** (2026-12-19, Slice 8.6: the switch, the server's lists with an on/off switch each, "Manage blocklists" with the catalog by category, search, add/remove, a warning before problematic lists; custom lists open the website); **"Parental control"** (2026-12-19, Slice 8.7: the switch and its three protections, **Services** with search and a switch per service, **Pause schedule** with add/edit/remove, All day and pauses across midnight; categories open the website). **Not yet for AdGuard:** the other server settings pages, Home, Stats, Logs (tabs hidden). Kotlin/Compose, GPL-3.0 |
| Branch | `claude/magical-noether-4po977`: **57 commits** on top of `main` `76217a2` up to `99b3f43` (177 files, +19,720 / −860), pushed; **no pull request** (#1 and #2 were merged in November) [run 2026-12-19]. Slices since the last merge: several accounts, AdGuard sign-in, devices, Use on this phone, settings foundation (8.1, 8.1b), Security, User rules (8.5), Blocklists (8.6, built in a parallel session and merged 2026-12-19). 2026-12-19, later: the fourth plan review and the 8.7 plan (docs, `9f86406`), then **Slice 8.7**: seven code commits (`5283ab3` to `f52035b`), the review fixes `6e547a5` and a docs commit: **67 commits** on top of `main` |
| Base | ADNS `eyalm2000/adns` `v2.1.9` (`76b100a`, MIT) |
| Gate | last local run: **green, 826 tests per flavor** (744 before 8.7), lint no new issues, both release APKs, instrumented tests compile, from a clean build [run 2026-12-19 on `6e547a5`, Slice 8.7 with its review fixes]. In this sandbox the gate needs `--max-workers=2 -Pkotlin.daemon.jvmargs=-Xmx4g` (four Kotlin compiles in one 2 GB compiler run out of memory; `gradle.properties` unchanged). **CI green on the tip `99b3f43`** (run 50430460832); CI checks only each push's tip [run 2026-12-19, `gh api …/actions/runs`] |
| Release APKs | foss **4,417,608** bytes (clean build 2026-12-19, Slice 8.7 with its review fixes, +34,916); before: 4,382,692 (after merging Slice 8.6; 8.5 alone 4,355,032, 8.6 alone 4,349,344). R8 `mapping.txt` keeps all 54 AdGuard DTO classes and their field names [run 2026-12-15] |
| CI APKs | `ci.yml` attaches **signed** copies (`apks-<commit>` → `DNS-Hub-ci-<commit>-foss.apk`). Until the owner sets the four `CI_*` secrets (RELEASE.md §3b) they use a throw-away key: uninstall before installing the next one |
| Fresh installs only | the account migration and ADNS's old-format readers were removed (owner, 2026-12-01): no data is carried over from ADNS or earlier test builds |
| AdGuard facts | `docs/API.md` §3 (live checks 2026-11-28, 2026-12-01, 2026-12-15; spec **v1.17.4**): the private `/api/v1/` refuses API keys (only e-mail/password tokens work); `user.email` is null with an API key (`accounts[].owner_email` has it); v2 `dns_servers.device_ids` is always empty; the settings PUT is partial, lists are replaced (all four kinds; rules stored verbatim, an unknown blocklist id fails the whole write, 2026-12-18). Live checks are allowed (D18) only with credentials the owner gives in that session; tokens are revoked at the end **2026-12-19:** the pause schedule (`daily_schedule`) is replaced whole too; a repeated day is silently collapsed to its first entry; the website lets a pause cross midnight (two periods); the service-group chips only filter (`docs/API.md` §3.4, AdGuard plan §0.13) |
| Phone test | **none** of anything, after 67 commits (still the biggest open risk, AdGuard plan §0.13 K9). Script: `docs/phone-test.md` (sections up to N = Parental control); the tip's CI APK once pushed. This sandbox has no KVM, so no emulator here either |
| Sandbox | Reachability depends on the session's network settings (refused 2026-12-13 and 2026-12-17, fine 2026-12-15, 12-18, 12-19); check before relying on it. **2026-12-19:** `api.adguard-dns.io`, `adguard-dns.io`, `auth.adguardaccount.com` answered; headless Chromium signed in to the dashboard (two-step form: e-mail, Enter, then password). `repo.gradle.org` refused earlier, not needed. **A token pair from 2026-12-19 was not revoked** (AdGuard plan §0.13 K12): change the throwaway password |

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
| `docs/superpowers/plans/` | **Overall: `2026-11-26-adguard-dns-integration.md` — read its §0.13 first** (fourth review 2026-12-19: K1–K12, order from here); the earlier reviews §0.12 → §0 are history. **Next plan to write: Slice 8.4 Access.** Done: bootstrap, several accounts, service-aware dashboards, AdGuard sign-in, devices and phone use, 8.1, 8.1b, 8.5 (`2026-12-18-adguard-user-rules.md`), 8.6 (`2026-12-18-adguard-blocklists.md`), 8.7 (`2026-12-19-adguard-parental.md`); phases: `2026-11-23-roadmap-after-bootstrap.md` | while a plan runs |
| `docs/doc-audit-2026-11-23.md` | why each old doc was kept/dropped | never (historical) |

## 3. Open tasks

The order lives in **AdGuard plan §0.13 "Order from here"**; this section only mirrors it (K10: the reviews are not
copied here any more).

**Screen progress** (design `docs/superpowers/specs/2026-12-01-adguard-screens-design.md`)

| Design § | Screen | State |
|---|---|---|
| 7.1, 7.2 | Add account → service choice; AdGuard sign-in (password + 2FA, API key), server choice | **built** 2026-12-01 |
| 7.14 | Account page (official part) | **built** 2026-12-01; private parts open (8b) |
| 7.4 | Servers: choose | **built**; create / rename / delete open (8.8) |
| 7.11 | Devices list, add, device page (protection, Use on this phone, type, name, server, addresses, remove) | **built** 2026-12-13 / 12-15; DoH password, IPv4 *Assign*, linked IP open (8.9) |
| 7.0 | Settings server group | **partly**: Server, Devices, Blocklists, Security, Parental control, User rules; summaries and master switches with 8.3 |
| 7.6 | Security | **built** 2026-12-17 (8.1) |
| 7.8 | User rules | **built** 2026-12-18 (8.5; Import/Export/editor → 8.5b, Check a domain → 8b) |
| 7.7 | Blocklists (built-in) | **built** 2026-12-19 (8.6; details sheet and custom lists → 8b) |
| 7.9 | Parental control | **built** 2026-12-19 (8.7: switches, Services, Pause schedule; categories page and service-group chips → 8b) |
| 7.10, 7.5 | Access, Advanced | open (8.4; 8.2, possibly after M1: K11) |
| 7.13 | Logs (tab hidden for AdGuard accounts) | open (Slice 10 as 10.1–10.3, in M1) |
| 7.3 | Home (Connected card, honest headline, server switches) | open (Slice 6, in M1) |
| 7.12 | Stats (tab hidden for AdGuard accounts) | open (Slice 9, after M1) |

Everything built is tested on the JVM, has previews (not seen) and has **never run on a phone**.

**Owner (open items)**
1. **Phone run (K9):** choose (a) run `docs/phone-test.md` on `apks-99b3f43` now and open a draft pull request to
   `main` (recommended), (b) allow a CI emulator smoke job (new GitHub Action), or (c) no slice after 8.7 until (a).
2. ~~8.7 plan P1–P6~~ yes (2026-12-19).
3. **K11:** move 8.2 Advanced after M1 (recommended). **H5:** D15 option (recommended (a): dashboard wording now, ask
   AdGuard in parallel).
4. **Credentials:** change the throwaway account's password (pasted in chat 2026-12-18 and 2026-12-19; one token pair
   not revoked, K12); the AdGuard password and API key sent in chat on 2026-12-01; set the `CI_*` secrets
   (RELEASE.md §3b). Allow each plan's closing docs task to update handoff §1 and §3 (G4).

**Next tasks for sessions, in order** (AdGuard plan §0.13)
1. ~~Slice 8.7 Parental~~ **done 2026-12-19** (plan `2026-12-19-adguard-parental.md`; phone checks in section N).
2. **8.4 Access → 8.3 server group** (→ 8.2 Advanced unless K11). Next plan to write: 8.4 Access (live website check
   first, as for 8.5–8.7).
3. **Slice 10** as 10.1 → 10.2 → 10.3; **Slice 6** Home; **Slice 11** wording = **M1**: phone run, merge, test release.
4. After M1: (8.2,) 8.5b, 8.8, 8.9, 8b, 9 / 9b, 10b, 12. Still open decisions: D5, D6 + D15 licence, D9; roadmap 2.4.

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
Goal: Slice 8.4 of the AdGuard plan: Settings → Access settings for the chosen server (AdGuard plan §0.13 order;
  screens design §7.10).
Acceptance: first a live check on a throwaway server (D18; credentials only from me in that session): the website's
  Access page (what it shows, its wording keys, what it sends, how it validates IPs, CIDRs, ASNs and domains), then a
  plan in docs/superpowers/plans/ approved before code. The page runs on AdGuardServerSettingsPage; its three lists
  change only through editServerList (allowedClients, blockedClients, blockedDomainRules); "Block known scanners" is a
  registry row; the access-rule limit is account-wide (account/limits access_rules). Tests first, mutation checks
  recorded; previews light and dark; gate passes; CHANGES, docs/phone-test.md section O and docs updated.
Out of scope: Advanced (8.2), the server group page (8.3), Logs, Home.
Notes: D15 wording per my H5 answer. No new library, no new host. Commit and push when I ask.
```
