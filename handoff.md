# Handoff

Read this first; CLAUDE.md is loaded automatically. Updated when the owner asks. It holds the state, the open questions and the next tasks; facts are in
`docs/API.md`, what was done in `CHANGES.md` (shortened 2026-12-31: older versions are in git).

## 1. State right now (2027-01-02, after P1: one row for both services, the permission)

**Next for a session, if the owner agrees: P2,** the other parts that only run on Android (§3). API keys (C6.3) are dropped (D26). **Next for the owner:** sections AI (checks 1 to 5) and AJ of `docs/phone-test.md`, on a phone, then the questions in §3.

| | |
|---|---|
| App | **DNS Hub** (working name) 0.1.0, `org.rafee_m.dnshub`, Kotlin/Compose, GPL-3.0: native manager for NextDNS and AdGuard DNS plus Private DNS switch (from ADNS `v2.1.9`, `76b100a`, MIT). Up to 20 accounts of both services; the screens follow the active one |
| AdGuard | Every page of the website has its counterpart but Setup ID and the Team pages. **Not built:** API keys (on purpose, D26), Setup ID (C6b), what needs a paid plan (C7); of the walkthrough's smaller gaps W4, W5, W8, W9. Page by page: `docs/adguard-dashboard-inventory.md` §7 |
| Parity | **86 of the 90** website operations a free plan can use and the owner wants (without the four for API keys); the other four are Setup ID, after the release. Fields compared too on 2027-01-02: two small things (PP1). With paid plans 112, with payment and adverts 128 |
| Branch | `claude/magical-noether-4po977`: **245 commits ahead of `main`** (`76217a2`) at `f1ea06a`, 0 behind (so a merge is a plain fast-forward), no open pull request [counted 2027-01-01]. A new session's checkout can be many commits old, with an old CLAUDE.md: fetch, merge, read again (CLAUDE.md §1). A cloud clone is shallow: `git fetch --unshallow origin` before counting commits |
| Gate | last run **green, 2,158 tests per flavor** (2,144 before), lint no new issues, both release APKs, instrumented tests compile [clean build 2027-01-02, with P1]. CI green on `1b52b5b`, the tip before P1 |
| Gate, tips | Single classes with the daemon take seconds. If the full gate runs out of memory (2 GB heap, second daemon around), run it in two parts (tests and `assemble…`, then lint and the instrumented tests' compilation) with `-Dorg.gradle.jvmargs=-Xmx5g`: 6 to 12 minutes. **One part after the other:** run at the same time, both use one Kotlin compiler process, and it runs out of memory (2027-01-01). **Don't edit sources while lint runs**, it crashes ("fir is null") |
| Release APK | foss **5,544,649** bytes (clean build 2027-01-02, +15,864). Older sizes: CHANGES |
| CI APKs | signed copies as `apks-<commit>` on each run, kept 90 days. Until the owner sets the four `CI_*` secrets (RELEASE.md §3b) the key is a throw-away one: uninstall before installing the next build |
| Release workflow | `release.yml` has **never run** (0 runs, GitHub 2027-01-01) |
| Android | Ran on an **Android 11 emulator** on 2026-12-28 (`docs/emulator.md`): start, AdGuard sign-in, four tabs, Private DNS on and off, logout; 48 of 49 instrumented tests, the 49th corrected since. Slices 8b.2, 8b.4a, 8b.4b, C6.1, F1, C6.2, C6c, W1 and the work of 2027-01-01 (W3, W6, W7, colours, the new start) and of 2027-01-02 weren't tried there; **Shizuku never, anywhere**. **Emulator only when the owner asks. On a real phone:** the owner's own findings led to F1 (LL1), but no check of the script has been reported |
| ADNS | looked at up to `f1bd078` (2026-12-30), 7 commits after our import. Ported: its NextDNS settings and texts, and the translations. **Not ported:** its library upgrades (`11b1411`, `4e1934e`: AGP 9.5.3, Gradle 9.9.3, SDK 37.1, Kotlin 2.5.0), a step of its own because of the reproducible build |
| Fresh installs only | nothing is carried over from ADNS or earlier test builds (owner, 2026-12-01) |
| Known, left as it is | An own blocklist switched on **on the website** without the exception: protection going on, or this phone moving to that server, doesn't ask. User rules and Access judge their own switch by the list they show, not by a fresh read. The account's switch together with rules and Access was never tried. All three are decided in D2 (NN7) |
| Sandbox | All hosts answered on 2027-01-01; it depends on the session's network settings. **Port 53 is answered by the sandbox itself**, port 853 is closed: DNS checks go over DoH |
| AdGuard's API | spec v1.17.4, 48 operations; the website's build `8793a4e9…` calls the same 128 [2027-01-01]. AdGuard removes its old lists in **January 2027**; on 1 January they were still there. The app doesn't use them, a test guards it. The request limit counts by calendar month (156 on 1 January after 76,798 the day before) |
| Throwaway account | Since 2027-01-02 **two servers** (`Temp` is new, not made by a session), so no server is free; two devices, three free. Read only that day, the token refused (401). Until then: one server `Default`, the owner's devices "Android 1" (a phone that uses it) and "Browser". After the review of 2026-12-31 devices and settings were as before, its token refused (401); its 50,000 test requests are gone from the log, but count in the statistics of that hour, perhaps. On 2027-01-01 eight devices were made and removed; both devices and the link of "Android 1" are as before, the tokens refused (401). Later that day four devices were made and removed for the Apple profile; all as before, the token refused (401). **Found:** "Android 1" is linked to `160.79.106.123`, an address of cloud sessions; harmless, left as it was. An API key "claude" of 2026-12-01 is active: delete it if nobody uses it. Older sign-ins to the website (the last on 2027-01-01) and two token pairs (2026-12-19, 2026-12-26) end with a **change of the password** |

## 2. The documents

| File | Read it for | Update when |
|---|---|---|
| `CLAUDE.md` | rules, the gate, constraints, architecture, coding and testing practices, security, facts, decisions | rules, facts or status change |
| `PROJECT.md` | architecture, file map, features, how to change things, porting from ADNS, roadmap | files, features or recipes change |
| `docs/API.md` | every endpoint of both services (AdGuard official §3.1–3.8, private §3.9), everything measured, the AdGuard rules with their reasons (§3.10), open API questions (§5) | an endpoint is added or a fact re-read |
| `docs/adguard-dashboard-inventory.md` | every page of AdGuard's web dashboard; **§7: all 128 operations and their slice; §8: the walkthrough of 2027-01-01 and what is still missing** | the website changes, a slice is built |
| `docs/superpowers/plans/2026-11-26-adguard-dns-integration.md` | **only the two tables at the top of its §0.17:** the complete order, and what the release waits for. Rules for every slice and performance targets: §0.15. The rest is history | a step is done, a review changes the order |
| `docs/superpowers/plans/` | one plan per slice; the order table names each. The last one: `2027-01-02-provider-row-and-activation.md`. Release and what comes after: `2026-11-23-roadmap-after-bootstrap.md` | while a plan runs |
| `docs/superpowers/specs/2026-12-01-adguard-screens-design.md` | the approved AdGuard screens design | a screen is built or the design changes |
| `CHANGES.md` | each change, how verified, phone checklist | every commit that changes something |
| `docs/phone-test.md` | the one phone script: short run first, then sections A–AJ | every slice adds its checks |
| `docs/emulator.md` | how to run the app on Android in a cloud session | the recipe changes |
| `BUILDING.md` / `RELEASE.md` | build from source / sign, publish, F-Droid | build or release facts change |

## 3. Open tasks

### Questions for the owner (a word each is enough)

| # | Question | Recommended | Holds up |
|---|---|---|---|
| **DD3** | AdGuard and NextDNS aren't asked (N9), so at D1: our own words instead of theirs (step T: about 340 labels, and 165 places in 42 languages), or release with theirs? And Team features (C7) don't hold up the release? | our own words before anything is published; yes | D1, release |
| **D9** | App lock on Android 8.1 and 9: the phone's own lock, without a new library? | yes: Android's reference has a way for every version (roadmap Phase 5) | the app lock's plan |
| **P2** | Read the other parts that only run on Android (Wi-Fi rules, notification, tile, shortcut, start after a reboot) as Shizuku was read on 2027-01-02, and fix what turns up, before anything new? | yes: Shizuku had four faults that no test had seen | the next slice |
| **W** | The smaller gaps still open: a device nothing has come from, with AdGuard's test page (W4), together with protocol and last activity in the list (W5); then two rows on the account page (W8) and record types explained (W9)? | yes, W4 and W5 in one slice | that slice |
| **P1b** | First set-up: drop "(Recommended)" beside NextDNS there too? | yes, the app stands for both | — |
| **W7b** | The VPN card can't be put away. Should it, for somebody who always uses a VPN? | wait for your phone check: if it disturbs, a "Don't show again" | — |
| — | The API key "claude" of 2026-12-01 is still active at AdGuard: delete it on the website? | yes, if nobody uses it | — |
| — | Can a Team account be used for testing (members, custom domains)? | — | C7 |
| — | "Android 1" is linked to a cloud address: remove the link? | yes | — |

Also open, decided with its step: D5 (keep ADNS's Private DNS client).

**Answered 2027-01-02:** no API keys page (D26); one row for both services in Change Provider (D27). Both done.

**Answered 2027-01-01, second round:** W3 yes; W6 yes, for every kind of device; W7 yes, with what Android itself tells; the app's start and battery looked at now and not at D3; blue for NextDNS and green for AdGuard DNS (D25). All done.

**Answered 2027-01-01:** **N9 no** (AdGuard and NextDNS aren't asked about their texts now; what that means for the release, DD3, is open); **DD4 no** (no merge to `main` yet); **NN6** only once the app is complete from top to bottom: no split and no emulator run before that.

**Answered 2026-12-31:** LI1 yes (new host); LI2: linking over mobile data or a VPN is asked about, not refused; JJ7 yes (Setup ID after the release); **GG6 no: the app lock comes before the release**; DD6 yes, done; `lifecycle-runtime-compose` yes, for D3. DD3: later.

### Only the owner can do

1. **Phone:** sections AI (checks 1 to 5) and AJ of `docs/phone-test.md`, then AF (F1 changed how every page scrolls), then the **short run** at its top (13 checks, about 20 minutes), later the rest of AI (an iPhone, iPad or Mac shows what nobody has seen yet), AH (the same with a TV or second phone), AG and AB to AE. Findings go before the next slice.
2. **Release dry run:** GitHub → Actions → Release → Run workflow → this branch, key `test`. Publishes nothing. Or say "dry run", and a session tries to start it.
3. **Before the release:** the signing key and the `CI_*` secrets (RELEASE.md §3), the final name.
4. **When the live checks are over:** change the throwaway account's password (it was sent in chat several times, last on 2027-01-01), and that of the account whose password and API key were sent on 2026-12-01.

### Next tasks for sessions, in order (AdGuard plan §0.17)

1. **P2**, if you say yes: the parts that only run on Android, read and repaired.
2. **W4 with W5**, then W8, W9: if you say yes to W.
3. **App lock** (roadmap Phase 5, with what Android offers and the nine entrances): brainstorm, then a plan.
4. **T**, our own words instead of AdGuard's and NextDNS's: only if DD3 says so.
5. **D1** wording → **D2** parity check → **D3** the rest of performance (D3a is done) → **D4** ease of use → **D5** release.

## 4. Prompt for a new session

Copy the box and fill in the TASK part. Keep the rest: CLAUDE.md is loaded automatically, so the prompt only points
at the state, sets what "done" means, and states the task precisely.

```text
DNS Hub: Android app (Kotlin, Jetpack Compose), repository UpperPanda1/dns-hub. Work on the branch the session
instructions name.

START
1. First: git fetch origin <branch>, merge if the checkout is behind, then read CLAUDE.md again (the loaded copy may be
   old). Then read handoff.md §1 and §3 and the newest CHANGES.md entry. Open PROJECT.md, docs/API.md and the current
   plan only at the sections this task needs.
2. Don't run the gate yet: check that CI is green on the branch's tip and tell me if it isn't. Run single test classes
   while working, and the full gate (CLAUDE.md §6) once the implementation is done. If the Android SDK is missing, the
   session hook didn't run: CLAUDE_CODE_REMOTE=true .claude/hooks/session-start.sh.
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
Goal: P2: Wi-Fi rules, the notification's service, the tile, the shortcut and the start after a reboot do what they say, and leave nothing running.
Acceptance: each of them read in the code from every way in to every way out (main thread, rotation, process killed, permission taken away, second tap), checked against Android's documentation; each fault fixed with a test that failed first and its own commit; then the gate; a section in docs/phone-test.md for what only a phone shows.
Out of scope: new features, app lock, Setup ID (C6b), Team features (C7).
Notes: P2, W, DD3, D9: <yes/no each>. Findings of my phone check, sections AI and AJ, come first: <check number, what I did, what I saw>. No emulator run unless I ask. Commit and push when I ask.
```
