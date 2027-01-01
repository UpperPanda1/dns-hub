# AdGuard Slice C6c (8b.4c): linked IP address and DDNS — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans (CLAUDE.md §3: no subagents unless the owner asks). Steps use checkbox (`- [ ]`) syntax.
>
> **Status: measured and planned 2026-12-31, revised and built 2027-01-01** (F10–F14; see "Built" at the end). Not seen on Android, neither emulator nor phone. The owner answered both questions on 2026-12-31 (LI1 yes, LI2: a question, not a refusal); nothing waits. Each task: tests first, single test classes while working, one commit with its CHANGES entry. The gate (CLAUDE.md §6) runs once, after the last task.

**Goal:** A router, console or TV that only takes a plain DNS address is recognized by the address of the home connection: linked, shown, unlinked, and kept up to date by a DDNS name, from the device's page in the app.

**Why it matters:** it is the only way to filter a device without encrypted DNS. NextDNS has it in the app already (`SetupScreen`), AdGuard not (owner, 2026-12-31).

**Architecture:** The device's private read gives two links with a token. One small Retrofit interface for the other host, without any credential. What a status means is pure code in `domain/adguard/`. A page of its own with its own ViewModel (`AdGuardDeviceViewModel` has 957 lines already).

**Tech stack:** unchanged. No new library. **One new host: `linkip.adguard-dns.com`** (LI1).

**Facts:** `docs/API.md` §3.9 "Linked IP and DDNS, measured".

## What was measured, and what follows

| # | Fact [live 2026-12-31] | Consequence |
|---|---|---|
| F1 | Status, linking and DDNS are on `linkip.adguard-dns.com`, not on the API's host. No document said so | The owner's yes first (CLAUDE.md §7). A row in `docs/API.md` §1 when it is used |
| F2 | **Linking can be tried from a cloud session** (the plan had said no since 2026-12-29, from AdGuard's help page alone) | Everything but the DNS answer of a linked device is checked live here; that one is the owner's, at home |
| F3 | AdGuard links the address the request **comes from** | Over mobile data or a VPN the phone would link an address that isn't the home, on mobile often one shared with strangers. The app says which address it is and asks before linking there (LI2) |
| F4 | **A second device takes the address from the first**, answered with 200 and nothing said | The status is read first; `BUSY_SAME_USER` asks, with the other device's name |
| F5 | **A `GET` of the link links too** | Never opened, shown or previewed by accident; the app only `POST`s |
| F6 | The link needs no sign-in and stays the same after unlinking | A secret (AG-21), like the DoH address with a password. Copying it for a router's script: after a tap, marked sensitive |
| F7 | Unlinking clears the DDNS name too | Said in the question before unlinking, when there is a name |
| F8 | A DDNS name that belongs to someone else is refused with "not resolvable", though it resolves | The app's text names both reasons: it doesn't exist yet, or doesn't point to this connection |
| F9 | The account's device "Android 1" was found linked to `160.79.106.123`, the kind of address cloud sessions have; most likely an earlier session did it. Harmless, left as found | Checks afterwards compare the linked addresses too |

**Added 2027-01-01** [live, a device made for it and removed, unless marked]:

| # | Fact | Consequence |
|---|---|---|
| F10 | `GET /api/v1/devices/{id}` carries the same five fields as `devices_detailed` | Step 0 is answered: the page reads this one device, not the whole server |
| F11 | **AdGuard links a device with "Deny other protocols" on, with 200 and "has been linked"**; its status says `FREE`. Such a device is recognized by DoH with its password only (`docs/API.md` §3.5); for plain DNS that isn't measured, for the sandbox answers port 53 itself | The worse case counts: the page says "This device accepts only DNS-over-HTTPS with a password. AdGuard won't recognize it by a linked address", with the way to that switch, and asks before linking. Otherwise somebody links a TV, reads "linked" and nothing is filtered |
| F12 | **The address linked isn't always the address shown:** the status said `….99`, then `….114`, and `….118` was linked. Cloud sessions leave through several addresses; so can phones, and homes that share one address among customers (CGNAT) | What was linked comes from the device read again, never from the status before. Is it another address than the one shown: said |
| F13 | The two addresses a TV needs, `94.140.14.49` and `94.140.14.59`, are the `V4` entries of `dns_addresses.ip_addresses`, in the **official** answer the device page reads already. The same for both devices looked at; `docs/API.md` §3.4 found them the same for every device | Read from there, not written into the code; the private DTO doesn't declare `dns_addresses` at all (it holds the DoH password) |
| F14 | An address belongs to one device (F4), so **everything at home that uses the two DNS addresses counts as this one device**: one name, one server, one set of numbers. And "Wi-Fi" isn't "home": in a café the café would be linked [follows from F3, F4] | The page says both in its first lines. Who wants a TV and a console apart needs their dedicated IPv6 addresses (on the device's page, no linking), if the home has IPv6 |

## Decisions (owner)

| # | Question | Answer (2026-12-31) |
|---|---|---|
| **LI1** | May the app contact **`linkip.adguard-dns.com`**? AdGuard's own host; only when the page "Linked IP address" is opened or used, never with your sign-in | **Yes.** Without it the page can only show an address and remove it |
| **LI2** | On mobile data or with a VPN: no linking, or a question? | **Not refused** (I had recommended refusing): the app says what would be linked and why that is seldom right, and the user decides |

My own calls, to be corrected: DDNS is in the same slice, as its second part; the link for scripts can be copied but isn't shown; with an API key one row opens the website.

## Global constraints

- CLAUDE.md §8–§11. The new client is `adGuardAuthClient`'s kind: base and headers, **no** credential interceptor, no authenticator, and it follows **no redirect** (the path holds the token).
- A link from AdGuard's answer is used only when it is exactly `/linkip/<this device's id>/<letters and digits>` or `/ddns/<this device's id>/<letters and digits>/`; anything else: no request.
- After every change the device is read again; the re-read decides, never the 200.
- The DTO declares only the fields needed: the same answer holds the DoH password.

## The page

```text
 ←  Linked IP address
    For routers, consoles and TVs that can’t use encrypted DNS. Do this at home:
    everything there that uses the DNS servers below counts as this device.
 ┌────────────────────────────────────┐    Nothing linked, on Wi-Fi:
 │ Linked address                     │     [ Link 203.0.113.7 ]
 │ 203.0.113.7 · this connection      │    Another address than now:
 ├────────────────────────────────────┤     “Linked to 198.51.100.4. You are on
 │ DNS servers                      ⧉ │      203.0.113.7 now.”  [ Link this one ]
 │ 94.140.14.49, 94.140.14.59         │    On mobile data or a VPN:
 ├────────────────────────────────────┤     “You are on mobile data. This isn’t the
 │ DDNS name                        › │      address of your home, and others may
 │ home.example.org · updated 14:10   │      share it.”   Cancel   Link anyway
 ├────────────────────────────────────┤    Used by another device:
 │ Copy link for a script             │     “Living room TV is linked to this
 ├────────────────────────────────────┤      address. It will lose it.”
 │ Unlink                             │     Cancel   Link here
 └────────────────────────────────────┘
```

It opens from a row on the device's page, under its plain addresses. Rows, dialogs and the copying are those of the device page and of NextDNS's `LinkedIpCard`: `ui-consistency:finding-patterns` before Task 2.

## Review focus

1. **The phone changes from Wi-Fi to mobile data between the status and the tap** → the app looks at the network again when it links, and says afterwards which address was linked. Task 2.
2. **The account or the device changes while a status is read** → no request with the old link. Task 2.
3. **No answer to "Link"** → read again; never "not linked" by guess. Task 2.
4. **An unknown status** → nothing offered but *Try again*. Task 1.
5. **"Deny other protocols" is on** (F11) → said on the page and asked before linking; unknown counts as on. Task 2.
6. **Another address is linked than the one shown** (F12) → the page shows the one AdGuard has, and says so. Task 2.

## Tasks

### Task 1: Calls and rules

**Files:** new `data/adguard/web/AdGuardLinkIpApi.kt`, `AdGuardWebDeviceDtos.kt`, `data/adguard/device/AdGuardLinkedIp.kt`, `domain/adguard/AdGuardLinking.kt`; `AdGuardWebApi.kt` (`GET devices/{id}`, `DELETE …/linked_ip`, `GET devices/ddns`, `POST`/`DELETE …/ddns`); `ApiClient.kt`; tests for each; `docs/API.md` §1

- [x] **Step 0, live** (2027-01-01): `GET /api/v1/devices/{id}` carries the same five fields as `devices_detailed` (F10).
- [x] **Step 1: Failing tests:** exact requests, **no `Authorization`** and no `X-Account-Id` on the new host; a link with another device's id, another host, `..` or a query → no request; a redirect isn't followed; each status, an unknown one; 400 with `status`, 400 with `error_code`, empty body, network failure; `toString()` without the token.
- [x] **Step 2:** implement; pass. **Mutations:** the link check; the credential-free client replaced by the account's. **Commit** "Add AdGuard linked IP (calls)".

### Task 2: The page, linking and unlinking

**Files:** new `AdGuardLinkedIpViewModel.kt` + test, `AdGuardLinkedIpScreen.kt`; a small `HomeNetwork` interface with its Android adapter (Wi-Fi or cable, and no VPN; read `NetworkCapabilities`' reference first); `AdGuardDeviceScreen.kt` (the row); `SettingsViewModel.Page`, `SettingsTabRouter` (page **and** `onAdGuardPage`); `strings.xml`

- [x] **Step 1: Failing tests** for the points of "Review focus" given to this task and: `an address of another device is asked with its name`; `mobile data or a VPN asks before linking`; `unlinking names the DDNS name it takes along` and `unlinking says that what uses the address may stay online unfiltered` (not measured, so "may"; CLAUDE.md §9, "An unknown address isn't an error"); `an API key asks nothing`.
- The network: `NetworkCapabilities` of the active network, `TRANSPORT_WIFI` or `TRANSPORT_ETHERNET` **and** `NET_CAPABILITY_NOT_VPN` (cleared for a VPN [Android reference, read 2027-01-01]). `ACCESS_NETWORK_STATE` is in the manifest; no location permission, for the network's name isn't read.
- [x] **Step 2:** implement; pass; previews (light, dark, 200 % font); drawn on the JVM. **Live:** link, link from a second device, unlink, each in a `finally`, on devices made for it. **Commit** "Link an IP address to an AdGuard device".

### Task 3: DDNS

- [x] Name checked with the rule for domains the app has; the refusals of F8 as one honest sentence; *Update now*, *Remove*. Tests first, live, **commit** "Add DDNS for AdGuard devices".

### Afterwards

- [x] Adversarial review (CLAUDE.md §4), the gate once, docs (CHANGES, handoff, PROJECT.md, inventory §7, design §7.11, `docs/phone-test.md`: a new section with the check at home: link, set the TV's or router's DNS to the two addresses, see its requests in Logs, unlink, look again).

## Built (2027-01-01)

Measured while building [live, seven devices made for it and removed]: a second DDNS name replaces the first; the device that loses the address loses its DDNS name too; removing DDNS keeps the address; *Fetch IP address* gives a new time at once; an IP address as name is refused with another error. The website's dialog says that the other device's "stats and request history will be assigned to the current device": over DoH nothing moved.

Different from the plan, and why:

- **One read instead of two** (F13): the private answer holds the two DNS servers and "Deny other protocols" as well. The DTO declares them alone; the address with the password is not declared.
- **Linking and DDNS in one ViewModel:** both link an address, so both ask the same questions. In the dialog for the name the next *Save* is the yes, as on the device page when a device moves.
- **"Set up this device" leads here too**, for TVs, consoles and routers. Until now it sent people to AdGuard's guide for exactly this.
- **The warning about "Deny other protocols" has no button of its own:** Back leads to the page with the switch.
- **The second look after a yes:** the plan asked for the network only; the app looks at the address and the device again as well.

The independent review found six things, five of them real at that moment (two of these had been fixed meanwhile): "Linked to …" could name the **old** address after a 200 that changed nothing; a refused name could be called saved when its old value couldn't be read; a saved one could end on an error page; opening another device cancelled a link half-way; and two texts pointed at addresses that weren't shown. Each of the first four has a test that failed before.

Not measured: what a linked TV's DNS answers are, and what it gets after unlinking (`docs/phone-test.md`, AH 4 and 5).

## Left as it is

- A home network filtered this way also filters the phone's own Wi-Fi while Private DNS is off. The questions before a lockout look at Private DNS only.
