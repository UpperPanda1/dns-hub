# Handoff

Read this first; CLAUDE.md is loaded automatically. Updated when the owner asks.

## 1. State right now (2026-12-17)

| | |
|---|---|
| App | **DNS Hub** (working name) 0.1.0, `org.rafee_m.dnshub`: native NextDNS manager + Private DNS switch (from ADNS); several accounts (up to 20, both services); dashboards follow the active account. **AdGuard DNS built so far:** Add account → "NextDNS or AdGuard DNS" → sign-in (e-mail + password + 2FA, or API key) → choose server; Settings → "AdGuard DNS Settings" (account page: plan, usage bars, website link, Logout), "Server" (choose the server to configure), **"Devices"** (list with last activity, Add device) and **each device's page** (protection, **Use on this phone**, type, name, server, addresses, remove; 2026-12-15); Change Provider shows the AdGuard device as the phone's current choice; **"Security"** (the Security switch and its four protections, on the settings write path later pages reuse; 2026-12-17, Slice 8.1). **Not yet for AdGuard:** the other server settings pages, Home, Stats, Logs (tabs hidden). Kotlin/Compose, GPL-3.0 |
| Branch | `claude/magical-noether-4po977`: **30 code and docs commits** up to `2b612a3` on top of `main` `76217a2` (141 files, +11,577 / −835), then on 2026-12-17 the plan review `36d622c`, D20/D21 and the phone script (docs), and **Slice 8.1** (three code commits + docs; 38 commits, 152+ files on top of `main`); pushed; **no pull request** (#1 and #2 were merged in November) |
| Base | ADNS `eyalm2000/adns` `v2.1.9` (`76b100a`, MIT) |
| Gate | last local run: **green, 612 tests per flavor**, lint no new issues (baseline 34 + 1 hint), both release APKs, instrumented tests compile [run 2026-12-17 on the Slice 8.1 code; each of its three commits gated on its own]. In this sandbox the gate needs `--max-workers=2 -Pkotlin.daemon.jvmargs=-Xmx4g` on the command line: with the defaults, four Kotlin compiles share one 2 GB compiler and run out of memory (2026-12-17; `gradle.properties` unchanged). **CI green on the tip `2b612a3`** (run 49490652457); the runs of `a833673` … `31b0f57` were cancelled by the next push, so CI checked only the tip. Not run on 2026-12-17 (owner: gate after the implementation) |
| Release APKs | foss **4,305,272** bytes (clean build 2026-12-17; 2026-12-15: 4,299,152). R8 `mapping.txt` keeps all 54 AdGuard DTO classes and their field names [run 2026-12-15] |
| CI APKs | `ci.yml` attaches **signed** copies (`apks-<commit>` → `DNS-Hub-ci-<commit>-foss.apk`). Until the owner sets the four `CI_*` secrets (RELEASE.md §3b) they use a throw-away key: uninstall before installing the next one |
| Fresh installs only | the account migration and ADNS's old-format readers were removed (owner, 2026-12-01): no data is carried over from ADNS or earlier test builds |
| AdGuard facts | `docs/API.md` §3 (live checks 2026-11-28, 2026-12-01, 2026-12-15; spec **v1.17.4**): the private `/api/v1/` refuses API keys (only e-mail/password tokens work); `user.email` is null with an API key (`accounts[].owner_email` has it); v2 `dns_servers.device_ids` is always empty; the settings PUT is partial, lists are replaced. Live checks are allowed (D18) only with credentials the owner gives in that session; tokens are revoked at the end |
| Phone test | **none** of anything, after 38 code and docs commits. The "What to test" items in CHANGES since 2026-11-28 are now one script, `docs/phone-test.md` (2026-12-17; AdGuard plan §0.9 G1) |
| Sandbox | 2026-12-17: `api.adguard-dns.io`, `adguard-dns.io` and `dl.google.com` first refused by the session's network settings (proxy 403); after the owner allowed full access the same day, all three (and `services.gradle.org`, `maven.google.com`) answered. Whether a session can reach them depends on its network settings, so check before relying on them. `repo.gradle.org` is refused (proxy 403) but the gate doesn't need it |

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
| `docs/superpowers/plans/` | **Overall: `2026-11-26-adguard-dns-integration.md` — read its §0.9 first** (critical review 2026-12-17: findings G1–G9, Slice 8 split into 8.1–8.9, milestone M1, order from here), then §0.8 (2026-12-13), §0.7 (2026-12-01), §0 (2026-11-28); `2026-11-23-roadmap-after-bootstrap.md` (phases); done: `2026-11-23-bootstrap-from-adns.md`, `2026-11-28-several-accounts.md`, `2026-12-01-service-aware-dashboards.md`, `2026-12-01-adguard-sign-in-and-account.md`, `2026-12-13-adguard-devices-and-phone-use.md` (Tasks 0–5, 2026-12-15). **Next plan to write: Slice 8.1** | while a plan runs |
| `docs/doc-audit-2026-11-23.md` | why each old doc was kept/dropped | never (historical) |

## 3. Open tasks

Current design: **`docs/superpowers/specs/2026-12-01-adguard-screens-design.md`** (approved): every AdGuard screen, its
data, the API-key limits (§4.3), the UI checklist (§5). Order: AdGuard plan
`2026-11-26-adguard-dns-integration.md` **§0.9** (critical review 2026-12-17); it wins over the screens design's §9.

**Screen progress**

| Design § | Screen | State |
|---|---|---|
| 7.1, 7.2 | Add account → service choice; AdGuard sign-in (password + 2FA, API key), server choice | **built** 2026-12-01 |
| 7.14 | Account page (official part) | **built** 2026-12-01; private parts open (Slice 8b) |
| 7.4 | Servers: choose | **built**; create / rename / delete open (Slice 8.8) |
| 7.11 | Devices list (with last activity), add, device page (protection, Use on this phone, type, name, server, addresses, remove) | **built** 2026-12-13 / 12-15; DoH password, IPv4 *Assign*, linked IP open (Slice 8.9) |
| 7.0 | Settings server group | **partly**: "Server" and "Devices"; summaries and master switches with Slice 8.3 |
| 7.6 | Security | **built** 2026-12-17 (Slice 8.1, with the settings write path) |
| 7.5, 7.7–7.10 | Advanced, Blocklists, Rules, Parental, Access | open (Slices 8.2–8.7; custom blocklists, categories, groups: 8b) |
| 7.13 | Logs (tab hidden for AdGuard accounts) | open (Slice 10, in M1) |
| 7.3 | Home (Connected card, honest headline, server switches) | open (Slice 6, in M1, after 8.1) |
| 7.12 | Stats (tab hidden for AdGuard accounts) | open (Slice 9, after M1) |

Everything built is tested on the JVM, has previews (not seen) and has **never run on a phone**.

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

**Next tasks, in order** (D20 and D21 decided yes, 2026-12-17)
1. **Owner, in parallel:** allow each plan's closing docs task to update handoff §1 and §3 (G4);
   allow `api.adguard-dns.io` / `adguard-dns.io` for the session that builds Slice 8 (G5); settle D15's licence
   question before Slice 8's pages (G6); change the AdGuard password and delete the API key that were sent in chat
   (open since 2026-12-01); set the `CI_*` secrets (RELEASE.md §3b).
2. **Phone gate (G1):** `docs/phone-test.md` is written (2026-12-17: one ordered script from the CHANGES lists since
   2026-11-28, superseded items listed at its end). The owner installs the tip's CI APK as a fresh install,
   runs it, reports failures, and opens a draft pull request to `main` (merge after the run passes). Fixes for what
   fails come first.
3. **Slice 8.1: done 2026-12-17** (plan `docs/superpowers/plans/2026-12-17-adguard-settings-foundation-and-security.md`;
   phone checks in `docs/phone-test.md` section K). Open from it: a VIEWER account isn't shown read-only yet
   (PROJECT.md §10).
4. **Slices 8.2 → 8.7** (Advanced, server group summaries, Access, User rules, Blocklists, Parental). **Next: 8.2
   Advanced** (plan first; it reuses `AdGuardSettingsPageViewModel` for its switches and adds the blocking-answer
   dialog and TTL; D15 still open, G6).
5. **Slice 10** Logs, then **Slice 6** Home on 8.1's write path, then **Slice 11** wording = **M1**: phone run, merge,
   test release (roadmap Phase 1: release dry run, key).
6. After M1: 8.8, 8.9, 8b, 9 / 9b, 10b, 12. Still open decisions: D5, D6 + D15 licence, D9; roadmap 2.4.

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
Goal: Slice 8.1 of the AdGuard plan: the server-settings write foundation and the Security page (AdGuard plan §0.9,
  handoff §3 item 3).
Acceptance: a plan in docs/superpowers/plans/ (superpowers:writing-plans); one read of dns_servers/{id}/settings for
  every settings page; body builders that send only the changed field; one write at a time per (account, server)
  across screens; the re-read wins; errors mapped as the device pages map them; the Security page (screens design
  §7.6) on top; tests first with failure paths and mutation checks; previews light and dark; gate passes; CHANGES and
  docs updated; one commit per part.
Out of scope: other settings pages (8.2 on), Home, server create/rename/delete.
Notes: AdGuard labels per D15 (dashboard wording, key in an XML comment). Commit and push when the owner asks.
```
