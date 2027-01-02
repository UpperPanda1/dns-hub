# Handoff

Read this first; CLAUDE.md is loaded automatically. Updated when the owner asks. It holds the state, the open questions and the next tasks; facts are in
`docs/API.md`, what was done in `CHANGES.md` (shortened 2026-12-31: older versions are in git).

## 1. State right now (2027-01-02, after P1 and the twenty-eighth plan review)

**Next for a session, if the owner agrees: P2,** now read and planned (`docs/superpowers/plans/2027-01-02-android-parts.md`): after a Wi-Fi rule Private DNS can stay off without a sign. Then N1, NextDNS's used-up month. **Next for the owner:** the questions in §3, and sections AI (checks 1 to 5) and AJ of `docs/phone-test.md`, on a phone.

| | |
|---|---|
| App | **DNS Hub** (working name) 0.1.0, `org.rafee_m.dnshub`, Kotlin/Compose, GPL-3.0: native manager for NextDNS and AdGuard DNS plus Private DNS switch (from ADNS `v2.1.9`, `76b100a`, MIT). Up to 20 accounts of both services; the screens follow the active one |
| AdGuard | Every page of the website has its counterpart but Setup ID and the Team pages. **Not built:** API keys (on purpose, D26), Setup ID (C6b), what needs a paid plan (C7); of the walkthrough's smaller gaps W4, the protocol of W5, W8, W9. Page by page: `docs/adguard-dashboard-inventory.md` §7 |
| Parity | **AdGuard: 86 of the 90** website operations a free plan can use and the owner wants (without the four for API keys); the other four are Setup ID, after the release. With paid plans 112, with payment and adverts 128. **NextDNS: never compared with its website** (QQ3); known gaps: `docs/API.md` §2.5, above all the used-up month |
| Branch | `claude/magical-noether-4po977`: **263 commits ahead of `main`** (`76217a2`) at `6ed9a99`, 0 behind (so a merge is a plain fast-forward), no open pull request [counted 2027-01-02]. A new session's checkout can be many commits old, with an old CLAUDE.md: fetch, merge, read again (CLAUDE.md §1). A cloud clone is shallow: `git fetch --unshallow origin` before counting commits |
| Gate | last run **green, 2,158 tests per flavor** (2,144 before), lint no new issues, both release APKs, instrumented tests compile [clean build 2027-01-02, with P1]. CI green on `6ed9a99`, with P1 |
| Gate, tips | Single classes with the daemon take seconds. If the full gate runs out of memory (2 GB heap, second daemon around), run it in two parts (tests and `assemble…`, then lint and the instrumented tests' compilation) with `-Dorg.gradle.jvmargs=-Xmx5g`: 6 to 12 minutes. **One part after the other:** run at the same time, both use one Kotlin compiler process, and it runs out of memory (2027-01-01). **Don't edit sources while lint runs**, it crashes ("fir is null") |
| Release APK | foss **5,544,649** bytes (clean build 2027-01-02, +15,864). Older sizes: CHANGES |
| CI APKs | signed copies as `apks-<commit>` on each run, kept 90 days. Until the owner sets the four `CI_*` secrets (RELEASE.md §3b) the key is a throw-away one: uninstall before installing the next build |
| Release workflow | `release.yml` has **never run** (0 runs, GitHub 2027-01-01) |
| Android | Ran on an **Android 11 emulator** on 2026-12-28 (`docs/emulator.md`): start, AdGuard sign-in, four tabs, Private DNS on and off, logout; 48 of 49 instrumented tests, the 49th corrected since. Slices 8b.2, 8b.4a, 8b.4b, C6.1, F1, C6.2, C6c, W1 and the work of 2027-01-01 (W3, W6, W7, colours, the new start) and of 2027-01-02 weren't tried there; **Shizuku never, anywhere**. **Emulator only when the owner asks. On a real phone:** the owner's own findings led to F1 (LL1), but no check of the script has been reported |
| ADNS | looked at up to `f1bd078` (2026-12-30), 7 commits after our import. Ported: its NextDNS settings and texts, and the translations. **Not ported:** its library upgrades (`11b1411`, `4e1934e`: AGP 9.5.3, Gradle 9.9.3, SDK 37.1, Kotlin 2.5.0), a step of its own because of the reproducible build |
| Fresh installs only | nothing is carried over from ADNS or earlier test builds (owner, 2026-12-01) |
| Known, left as it is | An own blocklist switched on **on the website** without the exception: protection going on, or this phone moving to that server, doesn't ask. User rules and Access judge their own switch by the list they show, not by a fresh read. The account's switch together with rules and Access was never tried. All three are decided in D2 (NN7) |
| Sandbox | All hosts answered on 2027-01-01; it depends on the session's network settings. **Port 53 is answered by the sandbox itself**, port 853 is closed: DNS checks go over DoH |
| The services' APIs | AdGuard: spec v1.17.4, 48 operations; the website's build `8793a4e9…` calls the same 128 [2027-01-02]. It removes its old lists in **January 2027**; on 2 January they were still there. The app doesn't use them, a test guards it. NextDNS: website `main.ecee70a5.js`, unchanged since 2027-01-01 |
| Throwaway account | AdGuard, free plan. On 2027-01-02, read only, every token refused afterwards (401): **two servers** (`Temp`, not made by a session, without devices; `Default`), so no server is free; two devices, three free: "Android 1", in daily use over DNS-over-TLS, and "Browser", from which nothing has come in 90 days. 4,836 of 300,000 requests this month. "Android 1" is linked to `160.79.106.123`, an address of cloud sessions [2027-01-01]; harmless. The API key "claude" of 2026-12-01 is **still active**. Older sign-ins to the website and two token pairs (2026-12-19, 2026-12-26) end with a **change of the password**. What was made and removed there earlier: CHANGES |

## 2. The documents

| File | Read it for | Update when |
|---|---|---|
| `CLAUDE.md` | rules, the gate, constraints, architecture, coding and testing practices, security, facts, decisions | rules, facts or status change |
| `PROJECT.md` | architecture, file map, features, how to change things, porting from ADNS, roadmap | files, features or recipes change |
| `docs/API.md` | every endpoint of both services (AdGuard official §3.1–3.8, private §3.9), everything measured, the AdGuard rules with their reasons (§3.10), open API questions (§5) | an endpoint is added or a fact re-read |
| `docs/adguard-dashboard-inventory.md` | every page of AdGuard's web dashboard; **§7: all 128 operations and their slice; §8: the walkthrough of 2027-01-01 and what is still missing** | the website changes, a slice is built |
| `docs/superpowers/plans/2026-11-26-adguard-dns-integration.md` | **only the two tables at the top of its §0.17:** the complete order, and what the release waits for. Rules for every slice and performance targets: §0.15. The rest is history | a step is done, a review changes the order |
| `docs/superpowers/plans/` | one plan per slice; the order table names each. The next one: `2027-01-02-android-parts.md`. Release and what comes after: `2026-11-23-roadmap-after-bootstrap.md` | while a plan runs |
| `docs/superpowers/specs/2026-12-01-adguard-screens-design.md` | the approved AdGuard screens design | a screen is built or the design changes |
| `CHANGES.md` | each change, how verified, phone checklist | every commit that changes something |
| `docs/phone-test.md` | the one phone script: short run first, then sections A–AJ | every slice adds its checks |
| `docs/emulator.md` | how to run the app on Android in a cloud session | the recipe changes |
| `BUILDING.md` / `RELEASE.md` | build from source / sign, publish, F-Droid | build or release facts change |

## 3. Open tasks

### Questions for the owner (a word each is enough)

**Before the next slices**

| # | Question | Recommended | Holds up |
|---|---|---|---|
| **P2** | Repair the parts that only run on Android, as planned? If the app can't see any more which Wi-Fi the phone is in, Private DNS comes back **at once**, rather than waiting until the Wi-Fi is left? | yes; at once | the next slice |
| **N1** | NextDNS's used-up month: Home stops saying "Goooodbye ads", with a warning before, as for AdGuard? | yes, straight after P2 | that slice |
| **N** | A **free NextDNS account only for testing**? No session has ever had one, so every NextDNS change is untried. Its API key goes through the session's secure form, not the chat | yes | N1 (in part), N2 |
| **W** | The last small gaps to AdGuard's website, in one slice: a device nothing has come from, with AdGuard's test page (W4); the protocol in the list (W5); rows on the account page (W8); record types explained (W9)? | yes, but after N1 | that slice |
| **Q** | Everyday features. Before the release: **Pause** for 15 minutes, 1 hour or until tomorrow? After it: NextDNS's log refreshing itself, a widget, another provider per Wi-Fi? | Pause before, the rest after | that slice |

**App lock** (before the release, GG6)

| # | Question | Recommended |
|---|---|---|
| **D9** | On Android 8.1 and 9: the phone's own lock, without a new library? | yes (roadmap Phase 5) |
| **L1** | Should switching the filter **off** from the tile, the shortcut and the notification ask as well? Today the tile even works on the locked phone | yes for off, no for on |
| **L2** | When does the app ask again after you leave it? | after 1 minute, to be changed in Settings |

**Before the release**

| # | Question | Recommended |
|---|---|---|
| **DD3** | AdGuard and NextDNS aren't asked (N9). So their texts: our own words (step T), or release with theirs? ADNS is in IzzyOnDroid with NextDNS's texts, but not in F-Droid: a precedent, no permission | our own words, in two parts: AdGuard's 103 sentences first (labels of a few words stay); then NextDNS's catalog, which costs its 42 languages |
| **Lang** | 41 languages are at most 28 % translated, AdGuard's pages are English everywhere. Release so? | yes, said in the store's text; Weblate once the texts are settled |
| **D1** | The final name and the id `org.rafee_m.dnshub`: both are frozen with the first release | decide before the screenshots |
| **C7** | The Team features don't hold up the release? And is there a Team account for testing them? | they don't |
| **D5** | Close this one: ADNS's Private DNS client stays? Everything since December is built on it | yes, keep |
| **Libs** | The library upgrades after the release? | yes: F-Droid's tools know today's versions |

**Small**

| # | Question | Recommended |
|---|---|---|
| **P1b** | First set-up: drop "(Recommended)" beside NextDNS there too? | yes, the app stands for both |
| **W7b** | The VPN card can't be put away. Should it? | wait for your phone check |
| — | Delete the API key "claude", and the link of "Android 1" to a cloud address, on the website? | yes |

**Answered 2027-01-02:** no API keys page (D26); one row for both services in Change Provider (D27). Both done.

**Answered 2027-01-01, second round:** W3 yes; W6 yes, for every kind of device; W7 yes, with what Android itself tells; the app's start and battery looked at now and not at D3; blue for NextDNS and green for AdGuard DNS (D25). All done.

**Answered 2027-01-01:** **N9 no** (AdGuard and NextDNS aren't asked about their texts now; what that means for the release, DD3, is open); **DD4 no** (no merge to `main` yet); **NN6** only once the app is complete from top to bottom: no split and no emulator run before that.

**Answered 2026-12-31:** LI1 yes (new host); LI2: linking over mobile data or a VPN is asked about, not refused; JJ7 yes (Setup ID after the release); **GG6 no: the app lock comes before the release**; DD6 yes, done; `lifecycle-runtime-compose` yes, for D3. DD3: later.

### Only the owner can do

1. **Phone:** sections AI (checks 1 to 5) and AJ of `docs/phone-test.md`, then AF (F1 changed how every page scrolls), then the **short run** at its top (13 checks, about 20 minutes), later the rest of AI (an iPhone, iPad or Mac shows what nobody has seen yet), AH (the same with a TV or second phone), AG and AB to AE. Findings go before the next slice.
2. **Release dry run:** GitHub → Actions → Release → Run workflow → this branch, key `test`. Publishes nothing. Or say "dry run", and a session tries to start it.
3. **Before the release:** the signing key and the `CI_*` secrets (RELEASE.md §3), the final name.
4. **When the live checks are over:** change the throwaway account's password (it was sent in chat several times, last on 2027-01-02), and that of the account whose password and API key were sent on 2026-12-01.

### Next tasks for sessions, in order (AdGuard plan §0.17)

1. **P2**, if you say yes: plan `2027-01-02-android-parts.md`, Tasks 1 to 5.
2. **N1**, NextDNS's used-up month, and with the test account **N2**, NextDNS compared with its website once.
3. **W**, then **Q** (Pause), if you say yes.
4. **L**, app lock (roadmap Phase 5, with D9, L1, L2 and the nine entrances): brainstorm, then a plan.
5. **T**, our own words: only if DD3 says so.
6. **D1** wording → **D2** parity check → **D3** the rest of performance → **D4** ease of use → **D5** release.

If time gets short: P2, N1, L and D; the rest can wait (QQ10).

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
Goal: P2, plan docs/superpowers/plans/2027-01-02-android-parts.md, Tasks 1 to 5: after a Wi-Fi rule Private DNS always comes back, also without Location, after a reboot and after an update of the app, and with the server that was there before.
Acceptance: each fault B1 to B7 has a test that failed first, where the JVM can show it; one commit per task; mutation checks for B1 to B4; then the gate; a section in docs/phone-test.md for what only a phone shows.
Out of scope: new features, app lock (the tile on a locked phone belongs there), wording of tile and notification except B7.
Notes: P2 <yes/no; at once / when the Wi-Fi is left>, N1, N, W, Q, D9, L1, L2, DD3, Lang, D1, C7, D5, Libs, P1b: <a word each>. Findings of my phone check, sections AI and AJ, come first: <check number, what I did, what I saw>. No emulator run unless I ask. Commit and push when I ask.
```
