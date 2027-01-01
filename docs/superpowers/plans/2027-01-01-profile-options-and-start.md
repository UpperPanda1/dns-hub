# The Apple profile's options, a VPN on Home, a lighter start, two colours — Implementation Plan

> **Status: built 2027-01-01**, all five parts (owner's order: W3, W6 yes, W7 "only Android's setting check", how the app loads, blue and green). See "What came out differently".

**Goal:** the website's whole way to set up an Apple device is in the app; the app says when a VPN or something left behind makes it useless; it starts and rests without needless work; its colour says whose account is shown.

**No new library and no new host.** `lifecycle-runtime-compose` is declared now (owner, 2026-12-31); it was in the app already through Compose, in the same version.

## Facts [live 2027-01-01, a device made for it and removed; bundle `8793a4e9…`; spec v1.17.4]

| # | Fact | Consequence |
|---|---|---|
| F1 | Official `GET devices/{id}/doh.mobileconfig` and `dot.mobileconfig` take `exclude_wifi_networks` and `exclude_domain`, each repeated | The file works with an API key too |
| F2 | **A parameter that comes only once is split at its commas:** the one network "Café, 2nd floor" becomes "Café" and "2nd floor". Sent twice it stays whole. The website's own field splits at commas too, so such a network can't be entered there | A single name with a comma is sent twice |
| F3 | Nothing is checked: an empty name, `not a domain`, `https://x.com/y`, `münchen.de` go into the profile as they are | The app checks and converts |
| F4 | About 7,300 characters of address, then **414** | "Too many exceptions for a file" |
| F5 | The website's "Copy profile link" is `POST /api/v1/devices/{id}/mobile_config/download_link {dns_proto_type, filtering_type, bootstrap_ips, exclude_…}` → `/public_api/v1/settings/<uuid>/doh_mobileconfig.xml` (`dot_…`). It opens without a sign-in, again and again, **also after the device was removed**. No limit at 400 domains. Each call makes a new one. How long it lives: not known | For password sign-ins. The row says what the link does |
| F6 | An **Apple TV** takes a profile only as an address (the website's own steps) | Device type *Smart TV* offers the page too, with the link only |
| F7 | `bootstrap_ips: false`, which the website sends, leaves the servers' IP addresses out; the official file always has them | The app sends `true`: file and link are the same |
| F8 | Always the normal address, also for a device with "Deny other protocols": it would be online unfiltered | No profile then, as before |
| F9 | Apple's reference doesn't say whether `example.com` covers its subdomains; AdGuard's website says so. Apple marks this kind of profile as deprecated from iOS 27 on, in favour of another one [developer.apple.com, read 2027-01-01] | The text follows AdGuard. To watch: AdGuard has to change its file one day |
| F10 | The AdGuard DNS website is blue; `--green-50: #3dab48` is the green of AdGuard's palette there. ADNS's blue is what Material's "tonal spot" makes of `#3C6090` (every role within one step, but the two inverse ones) | The green scheme is made the same way |

## Tasks

- [x] **W6.** One sentence in both questions (a device, all devices of a server): delete the address, the profile or the app on the device itself. Not for this phone, whose own sentence stays.
- [x] **Colours.** `serviceColorScheme`; `AdnsTheme(service)` follows the active account, the two sign-in activities name theirs. Errors stay red in both. A test measures the contrast (4.5 : 1).
- [x] **W7.** `phoneUsesVpn`: Android calls back when the default network changes, only while Home is on screen; no polling, no request. A card on Home for **every** provider, with the way to Android's VPN settings. "Protected" isn't said then; what is certainly off is.
- [x] **Start and rest.** See the next table.
- [x] **W3.** Rules (`AdGuardAppleProfile.kt`), calls, `AdGuardProfileViewModel`, the page; the saving moved out of the device's page, so there is one way and not two.

| What the app did | Now |
|---|---|
| The shield on Home asked for a new frame for as long as Home was open | Two turns when it goes on, then it rests (LL2) |
| The uptime read Android's settings four times a second, on the main thread | It counts; the start is read once each time Private DNS goes on |
| Uptime, Private DNS watcher and accounts went on in the background, for `collectAsState` doesn't know the lifecycle | `collectAsStateWithLifecycle` for the flows that do work |
| NextDNS's texts (57 KB of JSON, twice for another language) read on the main thread before the first frame, also when the process starts for the tile or after a reboot | Read on first use, prepared in the background by `MainActivity` |
| All network clients built on the main thread in `Application.onCreate` | The same |
| Launcher shortcut: several calls into Android on the main thread at start; a `DnsRepository` built in composition | In the background; gone |

Measured on the computer's JVM, not a phone: 76 ms of reading and 120 ms of building left the main thread.

**Left for D3:** NextDNS's Logs rows have no key; NextDNS's Stats loads the graph of every other period in advance (`prefetchGraphs`); `DnsRepository` is still built in nine places; the time of a cold start, scrolling and the battery, which only a phone shows. Looked at and fine: the background service and the Wi-Fi rules wait for Android's events, nothing polls.

## What came out differently

- **W3 was more than options.** The link (F5) and the Apple TV (F6) stood in no list; the comma (F2) would have been our bug.
- **"Android's setting check" (W7)** is read as: only what Android itself tells, no test request. So a **browser's own DNS** (Chrome's "secure DNS") and a VPN that leaves DNS Hub out aren't noticed. AdGuard's test page would notice them, for a request each time.
- **Making the clients late would have changed nothing** as long as a repository of the first frame asked for them in its constructor: `NextDnsProfileRepository` takes them lazily now.
- **A mutation survived** (leaving the page didn't cancel): the test's answer came before the page was left. It holds the answer back now.
- **Entries can be corrected by a tap**: the shared row is always a button, and one that does nothing is a lie to TalkBack.
