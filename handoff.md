# Handoff

Read this first; CLAUDE.md is loaded automatically. Updated when the owner asks.

## 1. State right now (2026-12-18)

| | |
|---|---|
| App | **DNS Hub** (working name) 0.1.0, `org.rafee_m.dnshub`: native NextDNS manager + Private DNS switch (from ADNS); several accounts (up to 20, both services); dashboards follow the active account. **AdGuard DNS built so far:** Add account → "NextDNS or AdGuard DNS" → sign-in (e-mail + password + 2FA, or API key) → choose server; Settings → "AdGuard DNS Settings" (account page: plan, usage bars, website link, Logout), "Server" (choose the server to configure), **"Devices"** (list with last activity, Add device) and **each device's page** (protection, **Use on this phone**, type, name, server, addresses, remove; 2026-12-15); Change Provider shows the AdGuard device as the phone's current choice; **"Security"** (the Security switch and its four protections, on the settings write path later pages reuse; 2026-12-17, Slice 8.1); underneath, the settings read keeps every value and lists change through one safe path (2026-12-18, Slice 8.1b, no UI); **"User rules"** (2026-12-18, Slice 8.5: page switch, account-wide counter, the rules as the website labels them, add with the website's four types, edit, delete, a switch per rule written as the website does, `!rule<rule>`); **"Blocklists"** (2026-12-19, Slice 8.6: the switch, the server's lists with an on/off switch each, "Manage blocklists" with the catalog by category, search, add/remove, a warning before problematic lists; custom lists open the website). **Not yet for AdGuard:** the other server settings pages, Home, Stats, Logs (tabs hidden). Kotlin/Compose, GPL-3.0 |
| Branch | `claude/magical-noether-4po977`: **30 code and docs commits** up to `2b612a3` on top of `main` `76217a2` (141 files, +11,577 / −835), then on 2026-12-17 the plan review `36d622c`, D20/D21 and the phone script (docs), and **Slice 8.1** (three code commits + docs): **38 commits** up to `7501ce5`, 152 files, +13,523 / −851 on top of `main`; pushed; **no pull request** (#1 and #2 were merged in November) [run 2026-12-18]. 2026-12-18: the second plan review (docs) and **Slice 8.1b** (two code commits + docs): **42 commits** up to `84d3fb1`; then the third plan review `1b5af73` (docs) and **Slice 8.5** (six code commits + docs): **50 commits** [run 2026-12-18]; pushed 2026-12-18. **In parallel** (2026-12-18/19, another session from `84d3fb1`): **Slice 8.6** (one refactor, three code commits, one docs commit), merged into the branch 2026-12-19 (merge commit; conflicts in shared page code and docs resolved: one error mapping, one set of page parts) |
| Base | ADNS `eyalm2000/adns` `v2.1.9` (`76b100a`, MIT) |
| Gate | last local run: **green, 744 tests per flavor**, lint no new issues, both release APKs, instrumented tests compile [run 2026-12-19 on the merge of Slice 8.5 and 8.6; 8.5 alone: 700, each 8.5 commit gated on its own; 8.6 alone: 680 at its tip, its lower commits not gated one by one]. In this sandbox the gate needs `--max-workers=2 -Pkotlin.daemon.jvmargs=-Xmx4g` on the command line: with the defaults, four Kotlin compiles share one 2 GB compiler and run out of memory (2026-12-17; `gradle.properties` unchanged). **CI green on the tip `7501ce5`** (run 50179814534, 2026-12-17) and on `2b612a3` (run 49490652457); the runs in between were cancelled by the next push, so CI checks only each push's tip [run 2026-12-18, `gh api …/actions/runs`]. **CI green on `84d3fb1`** (run 50226494796, the 8.1b push) [run 2026-12-18]; CI for the 8.5 push: check the branch's Actions runs |
| Release APKs | foss **4,382,692** bytes (clean build 2026-12-19 after merging Slice 8.6; 8.5 alone 4,355,032, 8.6 alone 4,349,344). R8 `mapping.txt` keeps all 54 AdGuard DTO classes and their field names [run 2026-12-15] |
| CI APKs | `ci.yml` attaches **signed** copies (`apks-<commit>` → `DNS-Hub-ci-<commit>-foss.apk`). Until the owner sets the four `CI_*` secrets (RELEASE.md §3b) they use a throw-away key: uninstall before installing the next one |
| Fresh installs only | the account migration and ADNS's old-format readers were removed (owner, 2026-12-01): no data is carried over from ADNS or earlier test builds |
| AdGuard facts | `docs/API.md` §3 (live checks 2026-11-28, 2026-12-01, 2026-12-15; spec **v1.17.4**): the private `/api/v1/` refuses API keys (only e-mail/password tokens work); `user.email` is null with an API key (`accounts[].owner_email` has it); v2 `dns_servers.device_ids` is always empty; the settings PUT is partial, lists are replaced (all four kinds; rules stored verbatim, an unknown blocklist id fails the whole write, 2026-12-18). Live checks are allowed (D18) only with credentials the owner gives in that session; tokens are revoked at the end |
| Phone test | **none** of anything, after 56 code and docs commits (both 8.5 and 8.6 unrun) (still the biggest open risk, AdGuard plan §0.10 H1). The "What to test" items in CHANGES since 2026-11-28 are now one script, `docs/phone-test.md` (2026-12-17; AdGuard plan §0.9 G1) |
| Sandbox | 2026-12-17: `api.adguard-dns.io`, `adguard-dns.io` and `dl.google.com` first refused by the session's network settings (proxy 403); after the owner allowed full access the same day, all three (and `services.gradle.org`, `maven.google.com`) answered. Whether a session can reach them depends on its network settings, so check before relying on them. `repo.gradle.org` is refused (proxy 403) but the gate doesn't need it. **2026-12-18:** `api.adguard-dns.io` and `adguard-dns.io` answered (spec v1.17.4, changelog unchanged since v1.17.4 of 2026-10-30); the SDK came from the repo's session-start hook; `repo.gradle.org` still refused, harmless |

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
| `docs/superpowers/plans/` | **Overall: `2026-11-26-adguard-dns-integration.md` — read its §0.12 first** (Blocklists review, parallel session: J1–J9; merge note), then §0.11 (third review 2026-12-18: live website check of User rules, findings I1–I9), then §0.10 (second review 2026-12-18: H1–H9, Slice 8.1b, pages reordered, Logs split), then §0.9 (2026-12-17), §0.8 (2026-12-13), §0.7 (2026-12-01), §0 (2026-11-28); `2026-11-23-roadmap-after-bootstrap.md` (phases); done: `2026-11-23-bootstrap-from-adns.md`, `2026-11-28-several-accounts.md`, `2026-12-01-service-aware-dashboards.md`, `2026-12-01-adguard-sign-in-and-account.md`, `2026-12-13-adguard-devices-and-phone-use.md` (Tasks 0–5, 2026-12-15), `2026-12-17-adguard-settings-foundation-and-security.md` (Slice 8.1, 2026-12-17), `2026-12-18-adguard-settings-snapshot-and-list-writes.md` (Slice 8.1b, 2026-12-18), `2026-12-18-adguard-user-rules.md` (Slice 8.5, 2026-12-18), `2026-12-18-adguard-blocklists.md` (Slice 8.6, 2026-12-19). **Next plan to write: Slice 8.7 Parental** (§0.12 order) | while a plan runs |
| `docs/doc-audit-2026-11-23.md` | why each old doc was kept/dropped | never (historical) |

## 3. Open tasks

Current design: **`docs/superpowers/specs/2026-12-01-adguard-screens-design.md`** (approved): every AdGuard screen, its
data, the API-key limits (§4.3), the UI checklist (§5). Order: AdGuard plan
`2026-11-26-adguard-dns-integration.md` **§0.12** (Blocklists review, parallel session, 2026-12-18/19), then §0.11 (third review 2026-12-18), then §0.10, then §0.9; they win over the screens design's §9.

**Screen progress**

| Design § | Screen | State |
|---|---|---|
| 7.1, 7.2 | Add account → service choice; AdGuard sign-in (password + 2FA, API key), server choice | **built** 2026-12-01 |
| 7.14 | Account page (official part) | **built** 2026-12-01; private parts open (Slice 8b) |
| 7.4 | Servers: choose | **built**; create / rename / delete open (Slice 8.8) |
| 7.11 | Devices list (with last activity), add, device page (protection, Use on this phone, type, name, server, addresses, remove) | **built** 2026-12-13 / 12-15; DoH password, IPv4 *Assign*, linked IP open (Slice 8.9) |
| 7.0 | Settings server group | **partly**: "Server", "Devices", "Blocklists", "Security", "User rules"; summaries and master switches with Slice 8.3 |
| 7.7 | Blocklists (built-in) | **built** 2026-12-19 (Slice 8.6, parallel session, merged); details sheet and custom lists open (8b) |
| 7.6 | Security | **built** 2026-12-17 (Slice 8.1, with the settings write path) |
| 7.8 | User rules | **built** 2026-12-18 (Slice 8.5; Import/Export/editor → 8.5b after M1, Check a domain → 8b) |
| 7.5, 7.9, 7.10 | Advanced, Parental, Access | open (Parental 8.7, Access 8.4, Advanced 8.2; custom blocklists, categories, groups: 8b) |
| 7.13 | Logs (tab hidden for AdGuard accounts) | open (Slice 10 as 10.1–10.3, in M1) |
| 7.3 | Home (Connected card, honest headline, server switches) | open (Slice 6, in M1, after 8.1) |
| 7.12 | Stats (tab hidden for AdGuard accounts) | open (Slice 9, after M1) |

Everything built is tested on the JVM, has previews (not seen) and has **never run on a phone**.

**Review 2026-12-18, evening (AdGuard plan §0.11; evidence there; live on the owner's throwaway account, throwaway
server deleted, token revoked)**
- **I1:** the website has an **on/off switch per rule** and stores an off rule as `!rule<rule>`; our design lacked it
  (the app would have shown it as a strange comment). Added to §7.8 and the 8.5 plan.
- **I2:** the official API **doesn't check rule syntax** (anything ≤ 1024 characters is stored); §4.6's "the server is
  the judge" was wrong. The app checks the Block/Unblock helpers' domain or IP itself.
- **I3:** the rule limit is **account-wide**; `rules_count` skips only `!` lines (`""` counts; API.md was wrong).
- **I4:** each list page would copy the Security page's ViewModel; 8.5 first moves that logic into a shared class
  (refactor only).
- **I5/I6:** 8.5 cut to list, switch, per-rule on/off, add (four types, new rules first), edit, delete, counter;
  Import/Export/editor → 8.5b after M1, Check a domain → 8b. **I7:** Logs' Allow/Block must switch off rules on.
- **I8:** doc drift fixed. **I9 (*owner*):** make the phone run blocking before 8.6 (recommended).

**Review 2026-12-18 (AdGuard plan §0.10; evidence there)**
- **H1:** the phone run (G1) is still the biggest risk: 38 commits, none run on a phone; M1 would put the next run
  nine slices away (8.2–8.7, 10, 6, 11). The script and the tip's CI APK are ready.
- **H2:** 8.1's foundation carries only on/off values (`Map<AdGuardSettingId, Boolean?>`); TTL, the blocking answer,
  counts and lists are dropped at the data layer. Fix: a settings snapshot (Slice 8.1b Task 1, refactor only).
  **Done 2026-12-18.**
- **H3:** list writes (AdGuard replaces the whole list) are the riskiest step left and aren't built; one mistake
  deletes a user's rules or blocklists. Fix: one list-edit path, read fresh → refuse a missing list → one edit →
  complete list → re-read (8.1b Task 2), used by every list page and Logs. **Done 2026-12-18** (`editServerList`).
- **H4 (*owner*):** pages by risk and value: 8.5 Rules → 8.6 Blocklists → 8.7 Parental → 8.4 Access → 8.3 server
  group → 8.2 Advanced. M1's content (D21) unchanged.
- **H5 (*owner*):** D15 shouldn't block the pages: labels live only in `strings.xml`, so a later rewrite is strings
  only. Recommended: keep the dashboard wording and ask AdGuard in parallel.
- **H6:** the VIEWER item can't happen in this version (no `X-Account-Id` is ever sent, D17): moved to team accounts.
- **H7:** Logs split into 10.1 (list, detail), 10.2 (Allow / Block), 10.3 (filters, clear). **H8:** doc drift fixed.
  **H9:** AdGuard hosts reachable, spec v1.17.4; the blocking answer is written as a whole object.

**Review 2026-12-17 (AdGuard plan §0.9; evidence there)**
- **G1 phone gate:** 30 commits, never run on a phone, never merged; earlier "phone run before merge" conditions never
  applied because nothing is merged. Fix: one phone script, owner's phone run, draft pull request, merge after the run.
- **G2 / D20 (decided yes, owner 2026-12-17):** Slice 8 before Slice 6. Home's server switches would be the first server-settings write, and
  its foundation (body builders, one writer per account and server, re-read wins) doesn't exist yet; an AdGuard user
  can't yet change any filtering setting.
- **G3:** Slice 8 split into 8.1–8.9 (≤ ~400 code lines each, foundation + Security first).
- **G4:** docs had drifted (this handoff, CLAUDE.md §6/§12, API.md §3.2/§3.9/§5, PROJECT.md §5.4/§8/§10): fixed.
- **G5 network**, **G6 D15 licence** before Slice 8's pages, **G7** v1-list removal in January 2027: checked, no risk
  (the app uses only v2 lists), **G8 / D21 (decided yes, owner 2026-12-17):** milestone M1, **G9** optional CI emulator job.

**Next tasks, in order** (AdGuard plan §0.12, §0.11 and §0.10, 2026-12-18/19; D20 and D21 decided yes, 2026-12-17)
1. **Owner:** ~~R1–R6~~ yes (2026-12-18). Yes or no to I9 (phone run blocking before 8.6), the page order (H4) and a D15 option (H5). Run
   `docs/phone-test.md` on the tip's CI APK (`apks-84d3fb1`, fresh install), report failures, open a draft pull
   request to `main`; merge after the run passes, fixes first (G1, H1, I9). Change the throwaway account's password
   (it was pasted in chat on 2026-12-18). Still open: allow each plan's closing docs task to update handoff §1 and §3 (G4);
   change the AdGuard password and delete the API key that were sent in chat (open since 2026-12-01); set the
   `CI_*` secrets (RELEASE.md §3b).
2. ~~Slice 8.1b~~ **done 2026-12-18**: settings snapshot and `editServerList` (CHANGES.md of that date).
3. ~~8.5 User rules~~ **done 2026-12-18** (plan `2026-12-18-adguard-user-rules.md`, Tasks 1–5 + review fixes; phone
   checks in section L of `docs/phone-test.md`). ~~8.6 Blocklists~~ **done 2026-12-19** (plan
   `2026-12-18-adguard-blocklists.md`, built in a parallel session and merged; phone checks in section M). **Next for
   the session:** (phone run first, if I9: now 8.5 **and** 8.6 are unrun) **8.7 Parental**, starting with a refactor-only
   step that moves `AdGuardBlocklistsViewModel` onto `AdGuardServerSettingsPage` (§0.12 merge note), then **8.4 Access
   → 8.3 server group → 8.2 Advanced** (each: plan, tests first, D15 wording per the owner's
   H5 choice). 8.2 checks the blocking-answer write first (H9).
4. **Slice 10** as 10.1 → 10.2 → 10.3, then **Slice 6** Home on 8.1's write path (D4 question in its plan), then
   **Slice 11** wording = **M1**: phone run, merge, test release (roadmap Phase 1: release dry run, key).
5. After M1: 8.5b (Import/Export/editor), 8.8, 8.9, 8b (with Check a domain), 9 / 9b, 10b, 12. Still open decisions: D5, D6 + D15 licence, D9; roadmap 2.4.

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
Goal: Slice 8.6 of the AdGuard plan: Settings → Blocklists (built-in) for the chosen server (AdGuard plan §0.11
  order; screens design §7.7; handoff §3 item 3). If the owner answered yes to I9, only after the phone run.
Acceptance: first a live check on a throwaway server (D18; owner's credentials in that session): the blocklists page
  on the website (what it shows, its wording keys, what it sends), the catalog `GET /oapi/v2/filter_lists`; then a plan
  in docs/superpowers/plans/ (superpowers:writing-plans), approved before code. The page reuses
  AdGuardServerSettingsPage (its switch: a new `filter_lists_settings.enabled` row) and changes the list only through
  its editList with AdGuardSettingRegistry.filterLists (an entry switched off stays in the list with enabled:false;
  an unknown filter_id fails the whole write, docs/API.md §3.5). Tests first, mutation checks recorded; previews
  light and dark; gate passes; CHANGES, docs/phone-test.md and docs updated.
Out of scope: custom blocklists (8b, private API), the other pages, Logs, Home.
Notes: D15 wording per the owner's H5 answer (recommended (a)). No new library, no new host. Commit and push when the
  owner asks.
```
