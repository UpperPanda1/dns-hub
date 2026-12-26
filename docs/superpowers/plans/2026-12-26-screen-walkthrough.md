# Screen walkthrough: does every built screen work, and does it match its web dashboard? (2026-12-26)

**Goal (owner):** go through each screen and its dashboard page, do test actions, check them on the dashboard, and prove that the app
works as intended. Started from commit `49f9dee` (CI green). No new features here: faults get the smallest correct change; gaps are listed.

## How each screen was checked

Five kinds of evidence, never mixed. **None of them is a phone.**

| Mark | What was done | What it proves | What it can't prove |
|---|---|---|---|
| **S** | The dashboard page opened in a browser, signed in to the throwaway account, read beside the app's screen | what AdGuard shows and calls things | the app itself |
| **D** | Test entries made on a server of our own ("Walk test") with a device of our own ("Walk box"), in exactly the form the app writes them; then real DNS requests over HTTPS as that device, with a control name beside each; then the dashboard's log | that such an entry has the effect the app promises | that the app sent it |
| **J** | The real app code (activities, ViewModels, Retrofit) run on the computer with Robolectric, tapped and typed into, against a stand-in server that remembers changes; every screen's texts read, pictures taken | the screens, their logic, what they send, error cases, rotation | the real server, a real phone |
| **R** | The `@Preview`s rendered (272 of 278; 5 need parameters the renderer can't give, 1 needs a real ViewModel), light, dark and 200 % font | how it looks | touch, animation |
| **T** | the unit tests of the gate | the rules | the look |

The app's own code never talked to the live API with a credential: that needs a key or password in the sandbox, which the rules forbid.
Tools (scratch only, not in this repository): a copy of the project with Robolectric and Roborazzi (CLAUDE.md §12), two stand-ins.

## Verdict per screen

### AdGuard DNS

| Screen | Dashboard shows | Verdict | Evidence | Not in the app |
|---|---|---|---|---|
| Home | protection switch, "This device is not protected", usage strip, blocked of requests, companies, servers with devices | matches | S J R T | device rows with switches (planned) |
| Stats | period, filters, requests, types, companies, destinations | matches; a tap opens Logs with the same period and filter | S J R T | |
| Companies | table with sorting | matches; top domains of a company are in its sheet | S J R T | |
| Traffic destination | map and table | same numbers as a list | S J R T | the map |
| Logs | nine filters, auto refresh, statuses | same nine filters; search "google" + Blocked + Default gives what the website gives | S D J R T | "Report blocking issue" |
| Log: Block, Unblock, Create rule | menu of a row | the rule is written as the website writes it | S D J R T | |
| Servers | table, create, rename, delete, limit | matches; the app also says which devices would lose filtering | S J R T | |
| Devices, one device | list; type, name, server, last activity, addresses, remove | same fields, same warning before removing | S J R T | requests per device, DoH password, dedicated and linked IP (8.9) |
| Add device | type, name, server | matches; the app adds to the chosen server and says so | S J R T | |
| Blocklists | switch, rule count, catalogue | matches (209K rules, 1 list) | S J R T | custom lists (8b) |
| Security | main switch, four protections | matches, same texts | S J R T | |
| Parental control | main switch, adult websites, safe search, YouTube | matches | S D J R T | categories (opens the website) |
| Block popular services | search, groups, list | matches | S D J R T | the group chips |
| Pause schedule | seven days, pauses | matches; a pause over midnight is split and said so | S J R T | |
| User rules | switch, count, list, editor | matches; count agrees with the website (comments and switched-off rules are free) | S D J R T | import, export, "Check a domain" (8.5b) |
| Access settings | switch, scanners, clients, domains | matches; asks before locking out this phone | S J R T | |
| Advanced | answer, TTL, bypass, IP logging, automatic connection | matches | S J R T | Setup ID (8.9b) |
| Account | plan, limits, account settings | plan and limits match | S J R T | log settings, retention, export, clear (10b) |
| Sign-in | | wrong password, 2FA, API key, no network: each says what happened; the password field is emptied | J R T | |

### NextDNS

**No dashboard to compare with:** there is no NextDNS sign-in for this task, and `my.nextdns.io` is closed from this session. Checked:
**J** and **T** for every screen (Home, Stats and their details, Logs, Settings, Security, Privacy, Blocklists, TLDs, Parental control, Categories,
Denylist with adding, Allowlist entry, general settings with rewrites, Setup, account page, sign-in), against a stand-in that answers with
NextDNS's own public lists, read live from `api.nextdns.io` (57 blocklists, 9 native trackers, 43 services, 11 categories, TLDs).
Without a key, `GET /profiles` answers 403 `authRequired` and a wrong login 200 `{"errors":{"password":"invalidCombination"}}` [live]: what the app expects.

### The app's own pages

Accounts, providers, onboarding (first pages), Activation, Toggling mode, Wi-Fi rules, Notifications, Appearance, Language: **J R T**. The Private DNS setting itself, Shizuku,
the tile and notifications can only be proven on a phone.

## Effects measured with real DNS (server "Walk test", 2026-12-26)

| Entry | Asked | Answer |
|---|---|---|
| `\|\|example.org^` | example.org, sub.example.org | `0.0.0.0`, TTL 10 |
| `@@\|\|www.example.org^` | www.example.org | resolves |
| `\|\|example.com^$dnsrewrite=192.0.2.7` | example.com | `192.0.2.7` |
| a switched-off rule (`!rule\|\|example.net^`) | example.net | resolves |
| the default blocklist | doubleclick.net | `0.0.0.0` |
| parental control on | an adult site | AdGuard's block page, TTL 3600 |
| safe search, YouTube restricted | google.com, duckduckgo.com, youtube.com | redirected (CNAME) |
| Discord blocked | discord.com, gateway.discord.gg | `0.0.0.0` |
| controls | wikipedia.org, telegram.org | resolve |

The dashboard's log showed each as Blocked, Unblocked, Modified, Adult or Processed, as expected. Device and server were deleted afterwards; the
owner's server `Default` has its two devices and its settings as before.

## Faults found and fixed (one entry each in CHANGES)

1. The big switch on Home had no name, role or state for a screen reader.
2. Rows that open something were read out as "radio button, not selected".
3. The rows of Security and Parental control touched each other; all other pages have a 4 dp gap.
4. The question before deleting a switched-off user rule showed AdGuard's internal mark (`!rule||…`).
5. A dialog with a long field label at a large font measured itself again on every frame for as long as it was open.

## Checked again (2026-12-26, next session)

Each fix read against the code around it and the source of the libraries (material3 1.5.0-alpha16, ui 1.11.0-beta02, Android 14's `ViewRootImpl` and `DecorView`), and the other pages searched for the same fault. Nothing was broken by them.

| Fix | Verdict | Evidence |
|---|---|---|
| 1 Home's switch | right | one node with name, role and state; the icon has no text of its own; `enabled` is passed on. The only use of `DnsSwitch` |
| 2 Radio button | **right, but only half** | Rows without `selected` are fixed. **Every row with a switch (24 places), the blocklist rows and this phone's row in Devices still say "radio button"**: they pass `selected`, and Material's list item with it always is one. "Now only rows of a choice are" (CHANGES) is wrong. The new tests looked at a plain row and a choice, not at a switch. Fix: 8.9 plan, Task 1 |
| 3 Gaps | right and complete | every other group of rows has its 4 dp, from the group or from each row |
| 4 Rule in the question | right and complete | deleting still sends the stored text; the lockout question can't meet a switched-off rule, because removing one changes nothing |
| 5 Dialog | right, and it happens on real phones | Not a fault of the test tool: `measureHierarchy` measures at 320 dp and `DecorView.onMeasure` again with the theme's minimum width, in the same pass. The last pass is always the widest, so nothing shown changes; a new window size resets the stored width |

Also read again: deleting a server (8.8 and its review fixes). It reads, moves, reads that none is left, then deletes, and a device the question didn't name stops it. No fault found.

## For the owner to decide

- **NextDNS has a category the app doesn't show:** `mixed-content-platforms` is in the live list, not in the bundled texts (D6). The blocklists `nextdns-youtube` and
  `nextdns-reddit` show their id as name for the same reason. NextDNS's own wording is only on its dashboard, which is closed here.

## Known, already planned (not faults)

Per TalkBack: a row with a switch is two stops, and the floating "Add" buttons have no name (12c); a few NextDNS icon buttons have no name; cards that use the "selected" colour only for looks
(`StatsCards`, `RewritesSection`, `AccessSection`) are still read out as chosen (12c). A failed read says "Unknown error" for 500 and 429 alike (wording, 11).
Slices 8.3, 8.5b, 8.9, 8b, 10b, C4.

## Not verified

Anything on a phone (section V of `docs/phone-test.md`); the app's code against the live API with a credential; NextDNS screens beside a live dashboard.
