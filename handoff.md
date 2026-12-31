# Handoff

Read this first; CLAUDE.md is loaded automatically. Updated when the owner asks.

## 1. State right now (2026-12-31, after Slice F1: gentle lists, *Reduce animations*, changing accounts with an arrow, their order. Next: for the owner the check on a phone, `docs/phone-test.md` AF first, then AB to AE, and the merge to `main` (DD4); for a session C6.2, the log as a file, whose plan is ready)

| | |
|---|---|
| App | **DNS Hub** (working name) 0.1.0, `org.rafee_m.dnshub`, Kotlin/Compose, GPL-3.0: native NextDNS manager + Private DNS switch (from ADNS); up to 20 accounts of both services; the dashboards follow the active account. **AdGuard DNS built so far** (screen by screen in §3): first run and sign-in (password + 2FA, or API key), dashboard-only mode, account page, server choice, devices and **Use on this phone**, Security, User rules, Blocklists, Parental control, **Logs** (all of the website's filters, block / unblock, undo), **Stats** (the website's Statistics page and its two others, **Companies** and **Traffic destination**; a tap opens those requests in Logs). **Home** (is this phone protected, **protection switches** for the account and each server, usage, numbers with the change; also in dashboard-only mode). **Access settings** (who may use a server, which domains it refuses; a question before a change that locks this phone or the app out, on User rules and in Logs too). **Advanced settings** (answer for blocked domains, TTL, five switches) and the **link generator** (a new device adds itself; no link while it would be unfiltered). **Servers** (numbers, create, rename, delete; the question names the devices that would stay online unfiltered; a chosen server deleted elsewhere makes room for the default one). **Device extras** (requests, blocked and protocol per device with a way to Logs; DNS-over-HTTPS with a password, "Deny other protocols"; "Set up this device" with steps per kind of device and the profile for iPhone, iPad and Mac). **Server group** (Settings: what is on per page, five page switches with Undo; Home says when a server filters nothing). **User rules as text** (import with a question that knows the file, export, an editor with line numbers, Undo). **Website categories** (Parental control: 25 categories, group chips on Services, the way from a blocked request to its category; a question before "Software", which holds AdGuard's own address). **Check a domain** (User rules: is a site blocked for a device, by what, and the way there and back). **Your own blocklists** (Settings → Blocklists: add with a preview, edit, remove, update all, details of every list; a question before one goes on; Logs: Report blocking issue). **Server actions** (export, import with a question that says what changes, reset; both with *Undo*). **Clear and remove** (logs and statistics of a device, a server or the account, all devices of a server). **What AdGuard keeps** (account page: log requests or not, two retentions, time zone, e-mail reports; Logs, Stats and Home say when less is kept than they show, with the way to the setting and back). **Changing accounts** from Home and from NextDNS Settings with an arrow, in an order of your choice; **Reduce animations** (2026-12-31). **Not yet:** export of the log, API keys, the other private-API features (§3) |
| Parity | **79 of the 94 website operations a free plan can use are covered** (112 with the paid ones, 128 with payment and adverts, which stay on the website) [2026-12-30, counted from inventory §7; the e-mail reports were filed under paid plans until then]. Open: log export (C6.2) 3, API keys (C6.3) 4, Setup ID (C6b) 4, linked IP and DDNS (C6c) 4; with a paid plan 18 more (C7) |
| Branch | `claude/magical-noether-4po977`: **235 commits ahead of `main`** `76217a2` with Slice C6.1 [229 counted in a full clone on 2026-12-29, and six since]; 0 behind, `main` is a direct ancestor; **no open pull request**. A cloud clone is shallow: counts are wrong, and a normal update can look like a **forced** one with "50 ahead, 50 behind" (2026-12-26). `git fetch --unshallow origin` first, then compare. **A new session's checkout can be old** (30 commits on 2026-12-23, 37 and 16 on 2026-12-24, 38 on 2026-12-25, 55, 9 and 21 on 2026-12-26, 30 on 2026-12-27, each time with an old CLAUDE.md that named the wrong next step): fetch, merge and read CLAUDE.md again first (its §1) |
| Base | ADNS `eyalm2000/adns` `v2.1.9` (`76b100a`, MIT) |
| Gate | last local run: **green, 2,003 tests per flavor** (1,968 before Slice F1), lint no new issues, both release APKs, instrumented tests compile, clean build [run 2026-12-31 on Slice F1]. No extra flags needed (`gradle.properties` gives the Kotlin compiler up to 4 GB). While working, `./gradlew testFossDebugUnitTest --tests …` with the daemon takes seconds. CI checks only each push's tip; green on `b43b469` (Slice 9b, run 51622354234); and on `75b78a5` (Slice 8.4, run 51696727330); and on `0df4004` (Slice 8.2, run 51705421994); on `49f9dee` (Slice 8.8, run 51716468559); on `65e4b14` (walkthrough, run 51876784073); and on `5311e50` (Slice 8.9); on `fbc8a24` (Slice 8.5b, run 51901823455); and on `7572240` (Slice 8.3, run 52032419097); and on `99bdcb5` (Slice 8b.3, run 52193140682); and on `99d7ca1` (Slice 8b.2); and on `3d3851e` (Slice 8b.4a, run 52426350933); on `4e61d09` (Slice 8b.4b). **Out of memory (2026-12-29):** with a second Gradle daemon around, lint and R8 together filled the 2 GB heap and the gate stood still; run it in two parts (tests and `assemble…`, then lint and the instrumented tests' compilation) with `-Dorg.gradle.jvmargs=-Xmx5g`: 6 minutes. **Don't edit sources while lint runs:** it then crashes inside itself ("fir is null") |
| Release APKs | foss **5,439,637** bytes (clean build 2026-12-31, Slice F1, +38,380); before 5,401,257 (C6.1), 5,372,113 (8b.4b), 5,340,593 (8b.4a), 5,302,465 (8b.2), 5,242,453 (8b.3), 5,195,645 (8b.1), 5,171,637 (8.3), 5,168,025 (8.5b), 5,045,597 (8.9), 4,988,189 (8.8), 4,954,745 (8.2), 4,914,433 (8.4), 4,858,969 (9b), 4,834,572 (6.2). Older sizes: CHANGES. R8 `mapping.txt` keeps the AdGuard DTO classes, the new ones of the statistics too [run 2026-12-23] |
| CI APKs | `ci.yml` attaches **signed** copies (`apks-<commit>` → `DNS-Hub-ci-<commit>-foss.apk`). Until the owner sets the four `CI_*` secrets (RELEASE.md §3b; not set on 2026-12-24, the run warns) they use a throw-away key: uninstall before installing the next one |
| Fresh installs only | the account migration and ADNS's old-format readers were removed (owner, 2026-12-01): no data is carried over from ADNS or earlier test builds |
| Release workflow | `release.yml` has **never run** (0 runs, GitHub 2026-12-27); a dry run publishes nothing and needs no secret (AdGuard plan §0.17, row R2) |
| Known, left as it is | An own blocklist switched on **on the website** without the exception: protection going on, or this phone moving to that server, doesn't ask (C2 plan). The User rules and Access pages judge their own switch by the list they show (read again when they open), not by a read at that moment as the server group does. `docs/API.md` §3.5: the account's switch together with rules and Access was never tried |
| AdGuard facts | `docs/API.md` §3 (spec **v1.17.4**, unchanged 2026-12-30; the website's new build `aa636a6d…` calls the same 128 operations). **New 2026-12-30:** logging off stops the statistics too; a shorter retention deletes at once and for good; the pause schedule follows the account's time zone; the log can be downloaded without an e-mail, with times wrongly marked as UTC (§3.9 "Account settings, measured"). **New 2026-12-29:** importing a settings file switches **off** whatever switch the file doesn't mention, `{}` everything; the export link needs no sign-in and shows the settings live; export, reset, import brings everything back; *Clear statistics* leaves the current hour alone (§3.5 "Server actions, measured"). **New 2026-12-28:** a typo in a list's address gives the same error as a wrong login; editing a list is partial; a list that doesn't fit never pushes a working one out. **New 2026-12-27, evening:** custom blocklists share the user rules' limit (100 on a free plan); one over the limit is "on" and blocks nothing; a list can hold AdGuard's address, an own exception beats it; the website's preview shows 512 characters; the domain check says `NONE` while protection is off (§3.5 "Custom blocklists, measured", "Check a domain, measured"). **New 2026-12-27, categories:** "Software" blocks AdGuard's own address and Android's connectivity check; the official write replaces the list, and an unknown id empties it with a 200; no button of the website writes service groups; a pause puts categories to sleep too (§3.5 "Parental categories, measured"). **New 2026-12-26, page switches:** rules sleep while protection is off, Access doesn't; the settings answer has no number of devices (§3.5 "Page switches and protection, measured"). **New 2026-12-26, rules:** comments and switched-off rules have a limit of their own (199 per server); the list calls show no rules; a byte order mark kills the first rule (§3.5 "Import, export and editor, measured"). **New 2026-12-26:** "Deny other protocols" denies nothing, the other addresses go on unfiltered; so does an old or wrong DoH password; the profiles for Apple devices always hold the normal address (§3.5 "DNS-over-HTTPS with a password, measured"). The others that surprise: the private `/api/v1/` refuses API keys; the settings PUT is partial but **lists are replaced whole**; an unblocking rule beats every protection tried; a new rule works after 3–12 s; an unknown filter is ignored without an error. **New 2026-12-25, Servers:** deleting a server **deletes** the devices that were added by a link; those AdGuard moves itself stay **unfiltered** though the API calls them protected (so the app moves them first); and an address AdGuard doesn't know any more goes on answering **unfiltered, without an error** (§3.5 "Servers, measured"). **Advanced settings:** a link for automatic connection works **unfiltered and without an error** while its switch is off; "Respond to blocked domains" doesn't cover dangerous and adult sites; three of the switches work while protection is off (§3.5 "Advanced settings, measured", "Servers, measured"). **"Saved" isn't "in force":** an AS number above 2147483647 in an Access list freezes the whole server. **Access:** a wrong entry can cut the app off from undoing it, a user rule too; `example.com` covers only that name; what Access refuses is in no log (§3.5 "Access facts"). **Companies and destinations:** all rows fit in one answer; two of the website's own lists leave rows out (§3.3 "Companies and destinations, measured"). **Switches:** a 200 doesn't prove a write; DNS follows a switch 4–15 s later; the website asks before none (§3.3 "Protection switches, measured"). **Home:** the account-wide protection switch is invisible in the official API; numbers per server need no private call; the website's change compares blocked with blocked (§3.3 "Home, measured"). **2026-12-23, statistics:** both sources agree except for "Last hour"; the previous period exists only for the whole account; "Unknown destination" alone is broken in the website's call (§3.3 "Statistics, measured") |
| Android | **An emulator run only when the owner asks** (2026-12-29). **Runs, since 2026-12-28, on an Android 11 emulator** in the cloud session, without KVM and without a build (`docs/emulator.md`). CI build `22358a9`: starts, AdGuard sign-in, four tabs with real data, sideways, dark, 200 % font, still signed in after closing, Private DNS on / off / on with the right hostname, logout; no crash. The tip `99bdcb5`: starts. The false sentence found there is fixed. **All 49 instrumented tests ran there on 2026-12-28:** 48 passed, the 49th (Android Studio's template, a wrong id) is corrected and not run again. **Slices 8b.2, 8b.4a, 8b.4b, C6.1 and F1 were not walked through there** (owner). Not tried: NextDNS, restart, tile, Shizuku, *Check a domain*. **On a real phone still nothing.** Since 8.4 there is something only a phone can show: what Android does when the server refuses this phone (section S, 9 and 10), and since 8.2 how sites behave with REFUSED and NXDOMAIN and whether a link works over DNS-over-TLS (section T, 2 and 9), and whether a phone whose device was removed stays online unfiltered (short run, 13; section U, 10 and 11), what "Deny other protocols" does to it (V, 5), and Android's file picker and the editor above the keyboard (X, 1 and 9), whether adverts really come through once the four pages are off (Y, 10), and what Android does when its own connectivity check is blocked (Z, 11). The full script has 365 checks, so first comes a **short run** (13 checks, about 20 minutes) on the newest CI run's APK (kept 90 days). The emulator job in CI was skipped (owner, 2026-12-23). Screens can also be rendered on the JVM (CLAUDE.md §12) |
| Sandbox | Reachability depends on the session's network settings; **2026-12-24 to 2026-12-30: all hosts answered**. Live checks only with credentials the owner gives in that session (D18). **Revoking a token:** the endpoint answers 200 to anything, a stray newline is enough to revoke nothing (happened 2026-12-23, caught by the check; 9a's two tokens are revoked and checked): afterwards the token must get 401. A website session can't be ended by signing out, only by a password change; several from 2026-12-23, five from 2026-12-24, two from 2026-12-25, at least three from 2026-12-26 two from 2026-12-27, one or two from 2026-12-28, one from 2026-12-29 and one from 2026-12-30 are still valid (one of them from the seventeenth review, one more from the nineteenth on 2026-12-27; none was made for building 8.5b or 8.3; their keys and tokens are refused, checked) (the tokens and keys since 2026-12-24 are revoked and checked, **except one token pair of 2026-12-26**: AdGuard answered 502 to revoking it and the script deleted the copy, so it stays valid for up to 7 days or until the password changes), and one API token pair of 2026-12-19 was never revoked. The API tokens of 2026-12-28 to 2026-12-30 are revoked and checked (401); the one the app got on the emulator was ended with the app's own *Logout* (not checked separately). **Throwaway account (2026-12-30, settings, servers, devices and keys compared equal after the checks; its log and statistics up to that night were deleted by the retention test, and the app's own code changed every account setting and put it back; an API key "claude" of 2026-12-01 is still active there: delete it if nobody uses it; its phone sends requests, about 3,200 since 2026-12-29; its log and its statistics before that day were cleared for 8b.4b, owner's yes):** one server, `Default`, with the owner's "Android 1" and "Browser"; `probe-logs` is deleted (owner's yes, Z6), so **one server is free** for tests: create one, delete it afterwards. "Android 1" kept its address; the phone needs no change. Port 853 (DNS-over-TLS) can't be used from here |

## 2. The documents

| File | Read it for | Update when |
|---|---|---|
| `CLAUDE.md` | rules, the gate, constraints, architecture, coding and testing practices, security, facts, decisions | rules, facts or status change |
| `PROJECT.md` | architecture, file map, features, how to change things, porting from ADNS, roadmap | files, features or recipes change |
| `docs/API.md` | every endpoint of both services (AdGuard official §3.1–3.8, private dashboard API §3.9); auth flows; concept mapping; open API questions (§5) | an endpoint is added or a fact re-read |
| `docs/adguard-dashboard-inventory.md` | every page of AdGuard's web dashboard and its native counterpart (the parity reference); **§7: all 128 operations and their slice**, and the links that call nothing | the website changes |
| `BUILDING.md` / `RELEASE.md` | build from source / sign, publish, F-Droid | build or release facts change |
| `CHANGES.md` | each change, how verified, phone checklist | every commit that changes something |
| `docs/emulator.md` | how to run the app on Android in a cloud session; what that can show | the recipe changes |
| `docs/phone-test.md` | the one phone script: short run first, then sections A–AF | every slice adds its checks |
| `docs/superpowers/specs/2026-12-01-adguard-screens-design.md` | **the AdGuard screens design (approved): every screen, its data, API-key limits, UI checklist** (§7.9 corrected 2026-12-19) | a screen is built or the design changes |
| `docs/superpowers/plans/` | **Overall: `2026-11-26-adguard-dns-integration.md` — read only the table at the top of its §0.17, the complete order** (below it the reviews, seventh to twenty-third, Q1–Q10 to LL1–LL6: history); rules for every slice and performance targets: §0.15; the rest is history. **Done last: F1, `2026-12-31-feel-and-account-switcher.md`. Next: C6.2 and C6.3, `2026-12-30-adguard-account-settings.md` (measured; its part C6.1 is built).** M1 needs no plan. Done last: 8b.4b Clear and remove (`2026-12-29-adguard-clear-and-remove.md`), 8b.4a Server actions (`2026-12-29-adguard-server-actions.md`), 8b.2 Custom blocklists (`2026-12-27-adguard-custom-blocklists.md`), 8b.3 Check a domain (`2026-12-27-adguard-check-domain.md`), 8b.1 Parental categories (`2026-12-27-adguard-parental-categories.md`), 8.3 Server group (`2026-12-26-adguard-server-group.md`), 8.5b Rules import, export and editor (`2026-12-26-adguard-rules-import-export.md`), 8.9 Device extras (`2026-12-26-adguard-device-extras.md`), the screen walkthrough (`2026-12-26-screen-walkthrough.md`, with "Checked again"), 8.8 Servers (`2026-12-25-adguard-servers.md`), 8.2 Advanced (`2026-12-25-adguard-advanced.md`), 8.4 Access (`2026-12-24-adguard-access.md`), 9b Companies and Destinations (`2026-12-24-adguard-companies-destinations.md`), 6.2 switches (`2026-12-24-adguard-home-switches.md`), 6.1 Home (`2026-12-24-adguard-home.md`), 9a Stats (`2026-12-23-adguard-stats.md`), 10.3 block / unblock (`2026-12-23-adguard-log-rules.md`), 10.2 log filters (`2026-12-23-adguard-log-filters.md`), 10.1 Logs (`2026-12-23-adguard-logs.md`). Done: account parity (7c, `2026-12-23-account-parity.md`), bootstrap, several accounts, service-aware dashboards, AdGuard sign-in, devices and phone use, 8.1, 8.1b, 8.5 (`2026-12-18-adguard-user-rules.md`), 8.6 (`2026-12-18-adguard-blocklists.md`), 8.7 (`2026-12-19-adguard-parental.md`); phases: `2026-11-23-roadmap-after-bootstrap.md` | while a plan runs |
| `docs/doc-audit-2026-11-23.md` | why each old doc was kept/dropped | never (historical) |

## 3. Open tasks

The order lives in **AdGuard plan §0.17 "Order from here (complete)"**; this section only mirrors it (K10: the reviews are not
copied here any more).

**Screen progress** (design `docs/superpowers/specs/2026-12-01-adguard-screens-design.md`)

| Design § | Screen | State |
|---|---|---|
| — | First run with AdGuard; dashboard only without the permission; expired sign-in notice; removing a signed-out account | **built** 2026-12-23 (Slice 7c) |
| 7.1, 7.2 | Add account → service choice; AdGuard sign-in (password + 2FA, API key), server choice | **built** 2026-12-01 |
| 7.14 | Account page | **built** 2026-12-01 (official part), 2026-12-29 (clear) and 2026-12-30 (C6.1: what is kept, time zone, reports); export C6.2, API keys C6.3 |
| 7.4 | Servers: choose | **built** 2026-12-25 (8.8, plan `2026-12-25-adguard-servers.md`): choose, numbers, create, rename, delete; search with 12a |
| 7.11 | Devices list, add, device page (protection, Use on this phone, type, name, server, addresses, remove) | **built** 2026-12-13 / 12-15, corrected 2026-12-25 (what removing and moving really do); numbers, protocol, DoH password, "Set up this device" **built** 2026-12-26 (8.9); clear logs and statistics **built** 2026-12-29 (8b.4b); IPv4 *Assign* C7, linked IP C6c, Setup ID C6b |
| 7.0 | Settings server group | **built** 2026-12-26 (8.3, plan `2026-12-26-adguard-server-group.md`): numbers, five page switches, Undo, questions; the actions at the bottom of the website's page: **built** 2026-12-29 (8b.4a, 8b.4b), Setup ID → C6b |
| 7.6 | Security | **built** 2026-12-17 (8.1) |
| 7.8 | User rules | **built** 2026-12-18 (8.5) and 2026-12-26 (8.5b: import, export, editor, undo); Check a domain **built** 2026-12-28 (8b.3) |
| 7.7 | Blocklists (built-in) | **built** 2026-12-19 (8.6) and 2026-12-28 (8b.2: own lists, details sheet) |
| 7.9 | Parental control | **built** 2026-12-19 (8.7: switches, Services, Pause schedule) and 2026-12-27 (8b.1: categories, group chips, the link from the log); "Respond to blocked domains" C7 |
| 7.10 | Access settings | **built** 2026-12-25 (8.4, plan `2026-12-24-adguard-access.md`) |
| 7.5 | Advanced | **built** 2026-12-25 (8.2, plan `2026-12-25-adguard-advanced.md`) |
| 7.13 | Logs | **built** 2026-12-23 (10.1 list and details, 10.2 all filters, 10.3 block / unblock and rules) and 2026-12-29 (8b.4b: Clear logs) |
| 7.3 | Home (Connected card, honest headline, server switches) | **built** 2026-12-24 (6.1 reading, `2026-12-24-adguard-home.md`; 6.2 switches, `2026-12-24-adguard-home-switches.md`) |
| 7.12 | Stats | **built** 2026-12-23 (9a, plan `2026-12-23-adguard-stats.md`) and 2026-12-24 (9b, Companies and Destinations) |

Everything built is tested on the JVM and has previews. Seen on the emulator: first run, sign-in, the four tabs, account page, devices, device page, Activation. The rest was never seen on Android, and nothing on a **phone**.

**Owner (open items)**
~~C6, two answers~~ yes to both (2026-12-31; plan `2026-12-30-adguard-account-settings.md`): **AS1** the log is saved as a file on the phone instead of e-mailed; **AS2** API keys are managed in the app, as the last part.
~~SA1–SA4~~ yes to all four (2026-12-29): a page of its own for the server actions, what a file doesn't mention stays, *Undo*, the website for API keys. Built.
~~JJ5~~ yes (2026-12-29): tried, "Remove all devices" takes only its own server's devices. **JJ7**, answered in part (2026-12-31): **linked IP and DDNS come into the app** before the release, as NextDNS has them. **Still open: Setup ID** after the first release? (recommended: yes; only AdGuard's own app uses it)
~~8.3, SG1 and SG2~~ built, yes to both (2026-12-26).
~~8b.1, PC1–PC3~~ built, yes to all three (2026-12-27).
~~8b.3, CD1 and CD2~~ built, yes to both (2026-12-28).
~~8b.2, CB1–CB3~~ built, yes to all three (2026-12-28).
**The last five slices on your phone:** section AF of `docs/phone-test.md` first (it touches every page), then AB to AE, with the APK of the newest CI run. Findings go before C6.2.
~~LL2~~ yes (2026-12-31), to be done and measured in 12b: the shield on Home turns, and draws, for as long as Home is open. It comes to rest after some turns for everybody, not only with *Reduce animations*.
**Two things only you can do:** the **short run** in `docs/phone-test.md` (the first five minutes passed on the emulator); the **release dry run** (GitHub → Actions → Release → Run workflow → this branch, key `test`): it publishes nothing.
**GG6** the app lock comes after the first release: yes or no. ~~GG5, an emulator job in CI~~: not needed, sessions can do it.
**Open for three reviews, a yes is enough** (recommended: yes to all three):
**DD3** Team-only features (C7) don't hold up the release, and without an answer from AdGuard and NextDNS about their texts by the time D1 begins, we write our own. **DD4** merge to `main` now, without waiting for the phone run: more reason than before, the app has started on Android. **DD6** move the measured facts out of CLAUDE.md into `docs/API.md`, in a commit of its own.
~~8.5b, RI1–RI4~~ built, yes to all four (2026-12-26), with every function the website has on this page.
~~8.9 Device extras, DE1–DE5~~ yes to all (2026-12-26): correct the false "protected" first; "Deny other protocols" with an honest question, not for this phone; IPv4 *Assign* only with a paid account; Setup ID later, on its own; save a profile for iPhone and Mac.
~~8.8 Servers, SV1–SV4~~ built, yes to all four (2026-12-25).
0. ~~8.4 Access, A1–A3~~ built, yes to all three (2026-12-24).
   ~~**Z6**~~ yes (2026-12-25), done: "Android 1" is on `Default`, `probe-logs` is deleted.
   ~~8.2 Advanced, AD1–AD3~~ built, yes to all three (2026-12-25).
   ~~9b, Y1–Y4~~ built, yes to all four (2026-12-24): the two Stats cards show the true five; destinations as a list from the official call; a row on the new pages opens a sheet; with an API key a named company can't open Logs.
   **M1:** the short phone run, then the merge to `main` (your yes). Sessions no longer wait for it (X1). ~~6.2, P1–P4~~ yes to all four (2026-12-24): the account's switch asks before it goes off, a server's has an undo, it stands under the account's name, the device page is corrected too; the short phone
   run is enough for M1, the full script comes before the release.
   ~~Home (6.1), H1–H3~~ yes to all three (2026-12-24). **V7:** a GitHub pre-release at M1? **No longer recommended** (X5): it needs the real signing key, a change of `release.yml` and the
   repaired update check first; the signed CI APK does the same once the `CI_*` secrets are set.
   ~~9a plan, T1–T3~~ built; ~~N10 emulator job~~ skipped (owner, 2026-12-23). **N9** (ask AdGuard and
   NextDNS about their texts now, D15 and D6).
1. **Phone run (K9, L10, W4, GG5):** still useful, and it needs no session: the emulator can't show whether names resolve through AdGuard, nor Shizuku. Install the newest CI run's
   `apks-<commit>` fresh and do the **short run** at the top of `docs/phone-test.md` (about 20 minutes). It is what M1 waits for.
2. **Parity (D23):** every website operation has a place (inventory §7). Members and custom domains (8c) need a Team
   account for testing: can one be used?
3. **`lifecycle-runtime-compose`** (a small AndroidX library) for the performance check: yes or no, before step D3.
4. **H5:** D15 option (recommended (a): dashboard wording now, ask AdGuard in parallel). Must be settled before release.
5. **Credentials:** change the throwaway account's password when the live checks are over (it also ends the website
   sessions of 2026-12-23 and 2026-12-24 and the token of 2026-12-19; it was sent in chat again on 2026-12-24, 2026-12-25 twice on 2026-12-26 and on 2026-12-27); the AdGuard password and API key sent in chat on 2026-12-01; set
   the `CI_*` secrets (RELEASE.md §3b).

**Next tasks for sessions, in order** (AdGuard plan §0.17; no release before all of them, D22)
1. **A, the missing tabs:** ~~10.1 Logs, 10.2 filters, 10.3 block / unblock~~ done → ~~9a Stats~~ done → ~~6.1 Home, reading~~ done → ~~6.2 switches~~ done. Checkpoint M1 is the owner's (short phone run, merge to `main`); its findings go before the next slice.
2. **B, the other official pages:** ~~9b Companies and Destinations~~ done → ~~8.4 Access~~ done → ~~8.2 Advanced~~ done → ~~8.8 Servers~~ done → ~~8.9 device extras~~ done →
   ~~8.5b rules import, export, editor~~ done → ~~two fixes, 8.3 server group~~ done. **B is complete.**
3. **C, private-API features:** ~~C0 (fix), 8b.1, 8b.3, 8b.2, 8b.4a, 8b.4b~~ done → ~~C6.1 what the account keeps~~ done → ~~F1 movement and accounts (owner's request)~~ done → **next: C6.2** the log as a file → **C6.3** API keys (one plan, `2026-12-30-adguard-account-settings.md`) → **C6c** (8b.4c) linked IP and DDNS (measure and plan first) → D1; 8.9b Setup ID when the owner says so (JJ7). No emulator run unless the owner asks (row E).
4. **D, finish:** 11 wording → 12a parity check → 12b performance → 12c ease of use → release readiness → release.
5. ~~R1, the update check~~ done 2026-12-25.

Still open decisions: D5, D6 + D15 licence, D9; whether the app lock (Phase 5) comes before the release (proposed: after, GG6).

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
Goal: Slice C6.2: the account page saves the log as a file (CSV or JSON); then C6.3: API keys (create, rename, delete).
Acceptance: plan docs/superpowers/plans/2026-12-30-adguard-account-settings.md, Tasks 4 to 6, each with its tests and its commit; then the gate; tried live with the app's own code, a second independent review.
Out of scope: Setup ID (C6b), Team features (C7); linked IP and DDNS (C6c) are the slice after this one, with a plan of their own.
Notes: AS1 (file instead of the website's e-mail): yes. AS2 (API keys in the app): yes. Setup ID after the release: <yes/no>. Findings of my phone check, sections AB to AF, come first: <check number, what I did, what I saw>. No emulator run unless I ask. Credentials only from me in that session. Commit and push when I ask.
```
