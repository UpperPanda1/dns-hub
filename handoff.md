# Handoff

Read this first; CLAUDE.md is loaded automatically. Updated when the owner asks.

## 1. State right now (2026-12-13)

| | |
|---|---|
| App | **DNS Hub** (working name) 0.1.0, `org.rafee_m.dnshub`: native NextDNS manager + Private DNS switch (from ADNS); several NextDNS accounts (up to 20); dashboards follow the active account. **AdGuard DNS: first screens built** (2026-12-01): Add account → "NextDNS or AdGuard DNS" → AdGuard sign-in (e-mail + password + 2FA, or API key) → choose server; Settings → "AdGuard DNS Settings" (account page: plan, usage bars, website link, Logout) and "Server" (choose the server to configure); **2026-12-13: Settings → "Devices"** (the server's devices, "This phone" mark, Add device; a device's own page is next). Kotlin/Compose, GPL-3.0 |
| Branch | `claude/magical-noether-4po977`, 22 commits on top of `main` `76217a2`; no pull request yet. **5 commits on 2026-12-13, pushed with the last one**: the docs review (plan §0.8, devices plan), then plan `2026-12-13-adguard-devices-and-phone-use.md` **Tasks 0–3** (profile-removal fix; one saved hostname per account provider; the AdGuard device provider and its rules; the devices list and "Add device"), each with its CHANGES entry; **CI's gate is green on `c03c4e3`** (run 49076846716) |
| Base | ADNS `eyalm2000/adns` `v2.1.9` (`76b100a`, MIT) |
| Gate | last run: **green, 453 tests per flavor (224 ADNS + 229 ours)**, lint clean (baseline 34 + 1 hint), both release APKs, instrumented tests compile [run 2026-12-01]. **2026-12-13 code: CI's gate green on `c03c4e3`** (run 49076846716: unit tests of both flavors, lint with no new issues, both release APKs, instrumented tests compile; CI prints no test count, 532 `@Test` in the source; APK sizes are only in the run's summary page); CI on GitHub green for `eca8496` (run 46622956277, incl. the new signing step) |
| Release APKs | foss 4,220,436 bytes (clean build 2026-12-01) |
| CI APKs | `ci.yml` attaches **signed** copies (`apks-<commit>` → `DNS-Hub-ci-<commit>-foss.apk`). Until the owner sets the four `CI_*` secrets (RELEASE.md §3b) they use a throw-away key: uninstall before installing the next one |
| Fresh installs only | the account migration and ADNS's old-format readers were removed (owner, 2026-12-01): no data is carried over from ADNS or earlier test builds |
| AdGuard facts | `docs/API.md` §3 (live checks 2026-11-28 and 2026-12-01): the private `/api/v1/` refuses API keys (only e-mail/password tokens work); `user.email` is null with an API key (`accounts[].owner_email` has it); v2 `dns_servers.device_ids` is always empty. Live checks are allowed (D18) only with credentials the owner gives in that session; tokens are revoked at the end |
| Phone test | **none** of anything; CHANGES "What to test" lists are the checklist |
| Sandbox | 2026-12-13: `api.adguard-dns.io`, `adguard-dns.io` and `dl.google.com` refused by the session's network settings (proxy 403): no live AdGuard check, no D15 label check, no Android SDK, so no gate that day (the owner wanted it after the implementation anyway) |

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
| `docs/superpowers/plans/` | **next to build: `2026-12-13-adguard-devices-and-phone-use.md`** (Slice 7 part 2, Tasks 0–5; D19 = A′; Tasks 0–3 built 2026-12-13). **Overall: `2026-11-26-adguard-dns-integration.md` — read its §0.8 first** (critical review 2026-12-13, order from here), then §0.7 (review 2026-12-01), then §0 (revision 2026-11-28: facts, decisions D10–D16, parity table, review resolutions); `2026-11-23-roadmap-after-bootstrap.md` (phases); done: `2026-11-23-bootstrap-from-adns.md`, `2026-11-28-several-accounts.md` (Tasks 1–6) | while a plan runs |
| `docs/doc-audit-2026-11-23.md` | why each old doc was kept/dropped | never (historical) |

## 3. Open tasks

Current design: **`docs/superpowers/specs/2026-12-01-adguard-screens-design.md`** (approved, with the recommended
answers to Q1–Q5): every AdGuard screen, its data, the API-key limits (§4.3), the UI checklist (§5) and the build
order (§9). Done plan: `docs/superpowers/plans/2026-12-01-adguard-sign-in-and-account.md`. Next plan:
`docs/superpowers/plans/2026-12-13-adguard-devices-and-phone-use.md`. Overall order: AdGuard plan
`2026-11-26-adguard-dns-integration.md` **§0.8** (critical review 2026-12-13, findings E1–E7).

**Screen progress (unchanged since the end of 2026-12-01)**

| Design § | Screen | State |
|---|---|---|
| 7.1, 7.2 | Add account → service choice; AdGuard sign-in (password + 2FA, API key), server choice | **built** (tests, previews; not seen on a phone; never run against the live API from the app) |
| 7.14 | Account page (official part: e-mail, method, plan, usage bars, website link, Logout + revoke) | **built**; private parts (log settings, API keys, custom domains) open (Slice 8b) |
| 7.4 | Servers: choose | **built**; create / rename / delete open (Slice 8) |
| 7.0 | Settings server group | **partly**: "Server" and "Devices" (2026-12-13); Blocklists, Security, Parental, Rules, Access, Advanced rows come with their pages |
| 7.11 | Devices list, add, device page **core** + **Use on this phone** | **list + add built** (plan 2026-12-13 Task 3; no server picker in the dialog, no last activity on rows: see the plan); **device page core + Use on this phone open — next** (Task 4); the rest of the device page is Slice 8 |
| 7.3 | Home (Connected card, usage strip, server cards) | open (Slice 6 reduced) |
| 7.5–7.10 | Advanced, Security, Blocklists, Rules, Parental, Access | open (Slice 8 / 8b) |
| 7.12, 7.13 | Stats, Logs (tabs hidden for AdGuard accounts today) | open (Slices 9, 10) |

**Gaps and risks (review 2026-12-13, AdGuard plan §0.8; read there for evidence)**
- **E1 — done (committed, not gated):** the owner chose **A′** (D19): each account provider keeps its own saved hostname
  (NextDNS `enhanced_url`, AdGuard device `enhanced_url.adguard_account`), and `adguard_account` is not listed in
  onboarding or Change Provider.
- **E2 — done (committed, not gated):** removing a NextDNS profile now changes Private DNS only when the phone's provider is
  NextDNS and uses that profile; otherwise only the saved NextDNS hostname moves to another profile (plan Task 0).
- **E3:** Slice 7 part 2 split into Tasks 0–5 (each ≤ ~400 code lines); the rest of the device page moves to Slice 8.
- **E4 — phone:** nothing has run on a device; the next slice adds the first AdGuard write to Private DNS. Run the
  CI APK through the 2026-12-01 "What to test" lists before Task 2 is merged.
- **E6 — network:** on 2026-12-13 the sandbox refused `api.adguard-dns.io` and `adguard-dns.io` (proxy 403): no
  changelog re-read (CLAUDE.md §9) and no D15 label check. New labels carry `<!-- D15: not re-checked -->`.
- **E7 — R8:** check `mapping.txt` of the release build for AdGuard DTO names (no phone needed); the phone sign-in
  stays the final proof.

**Next tasks, in order**
1. **Owner:** the five 2026-12-13 commits are pushed and CI's gate is green on them; a local gate run would add the test count and APK sizes. In parallel: set the
   `CI_*` secrets (RELEASE.md §3b), install the CI APK and run the 2026-12-01 "What to test" lists; decide whether
   sessions may reach `api.adguard-dns.io` / `adguard-dns.io` (E6); change the AdGuard password and delete the API
   key that were sent in chat (open since 2026-12-01). Optional: a draft pull request to `main` for CI and review.
2. **Slice 7 part 2** = that plan: Tasks 0–3 built 2026-12-13 (3 = devices list + add + Settings row) → 4 (device page core, Use on this phone) → 5 (gate, R8 mapping check, docs). The owner asked
   for the gate and the build after the implementation.
3. **Slice 6 reduced:** AdGuard Home (Connected card, usage strip, server protection switches; Q5: device switches
   stay on the Devices page).
4. **Slice 8:** server create/rename/delete, Security, Advanced, Access, Rules, Blocklists, Parental, the rest of the
   device page (official API).
5. Slices 8b (private features, password logins only), 9 (Stats), 10 (Logs), 11 (incl. the `DashboardOnly` rename),
   12.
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
Goal: AdGuard plan Slice 7 part 2 (plan docs/superpowers/plans/2026-12-13-adguard-devices-and-phone-use.md): an
  AdGuard device can be listed, added, inspected and put on this phone.
Acceptance: Tasks 0–3 are built (D19 = A′; Task 3 = devices list + add + Settings row); Task 4 built test-first,
  one commit (device page core, Use on this phone, a row and a new device open it); Task 5: gate green,
  R8 mapping check, APK size, docs; previews light/dark, not seen on a phone.
Out of scope: Home, other settings pages, device rename/move/DoH password/dedicated IPs (Slice 8), Stats, Logs,
  private API; new libraries or hosts.
Notes: screens design §7.11 (+ its 2026-12-13 revision note), §4; AdGuard plan §0.8. Commit and push when done.
```
