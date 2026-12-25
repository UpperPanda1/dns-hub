# AdGuard Slice 8.2: Advanced settings — implementation plan

> **For agentic workers:** superpowers:executing-plans (inline, no subagents: CLAUDE.md §3). Tests first per task; the gate once, after the implementation (owner). Before Task 3:
> `ui-consistency:finding-patterns` for Security and Access settings, then `ui-consistency:implementing` / `verifying`.
>
> **Status: written 2026-12-25. AD1, AD2 and AD3: yes, build it (owner, 2026-12-25).**

> **Built 2026-12-25.** Found and changed while building:
> - **"Known to be on" needed more than the switch's value.** An independent review (Sonnet, owner's request) found two holes: a refresh that failed, or an unclear answer to switching off, left an old "on", and with it the link. Now `linkState` needs AdGuard's "on" from the last read (`outdated`), and the switch is read again when the sheet
>   opens and when the app comes back. Review focus 4 had asked only about a read that works.
> - `autoConnectLink` returns why there is no link (`SwitchOff`, `Empty`, `Invalid`), not just `null`.
> - Device types and protocols are chips, not twelve radio rows, so the name and the link stay in view.
> - The hostname line shows for Android only: its label names Android's setting.
> - A disabled settings row was never announced as disabled, anywhere in the app: fixed in the shared row.
> - An unknown switch says so instead of looking like "off". The other AdGuard pages still show it as "off" (for 12c).
> - Not done: a preview "saving", because it looks like the page itself; no AdGuard page shows a spinner in the row (12c).
> - The update check (Task 0) parses with Gson: `org.json` is an empty stub in JVM tests.
> - **A new function in an interface:** Gradle's incremental build missed an implementation in another file and the tests ran green. After such a change compile once with `--rerun`.

**Goal:** an AdGuard user decides on the phone how the server answers blocked requests and which ways around it are closed, reads what each choice really does, and can connect another device with a link that is filtered from its first request.

**Architecture:** one more page on `AdGuardServerSettingsPage`, with the ViewModel Security uses. New: a setting that isn't a switch or a list (a number, an object), written like a switch: one field, then the re-read decides.

**Tech stack:** what is there. No new library, host or endpoint: official settings `GET`/`PUT`, so everything works with an API key too. The DTO and the snapshot read all seven fields since 8.1b.

**Spec:** screens design §7.5 (corrected with this plan); AdGuard plan §0.17 row B2, thirteenth review; rules for every slice: its §0.15; facts: `docs/API.md` §3.5 "Advanced settings, measured".

## What was checked, and what it changed

Throwaway account, a server and devices made for this and deleted again, real DNS requests over DoH, the website's page signed in with every write aborted, and its code [live 2026-12-25]. `Default` compared equal afterwards.

| # | The plan said | Measured | So |
|---|---|---|---|
| F1 | Five answers, first "Default: show AdGuard DNS block page" | **A server can't have it:** `NONE` → 400 "NONE value is not allowed"; the website leaves it out for servers. A new server has `NULL_IP` | Four choices |
| F2 | "How blocked domains are answered" | **Not all of them.** It covers blocklists, user rules and blocked services. Dangerous and adult sites get AdGuard's own block page (`94.140.14.33`, `.35`) with every choice | The dialog says so |
| F3 | H9: are the addresses kept when leaving `CUSTOM_IP`? | **No, AdGuard deletes them.** One address is enough; the other record type then gets an empty answer. None, or `""` for one: 400. `0.0.0.0` and private addresses are accepted | Leave out an empty address, never send `""`; at least one is needed |
| F4 | TTL 0–3600 | Right, checked by AdGuard; `1.5` is stored as `1`, `null` answers 200 and does nothing. Works for dangerous sites too, **not for adult sites** (always 3600) | Whole numbers only |
| F5 | Four switches | iCloud Private Relay, Firefox canary and Chrome preflight have **answers of their own** (NXDOMAIN, REFUSED, NXDOMAIN), whatever F1 says, and **go on working while the server's protection is off** | One line above them says so |
| F6 | "Connect devices automatically": a switch, and the link generator twice: here (design §7.5) and in 8.9 (§0.15 B4) | **Off, a link still answers, but unfiltered and without any error**, the same with a wrong server ID. Devices the link had already added stay filtered. **On, over the plan's device limit: SERVFAIL**, no internet on that device. Neither is on the website or in AdGuard's help | Switch and generator belong together, in this slice; no link is shown while the switch is off (AD2) |
| F7 | Names ≤ 64 characters | **50**, the rest is cut off [live, docs]: a DNS label holds 63, `adr-<server ID>-` takes 13. `my--box-2` became "my-box 2" | 50, counted after hyphens are doubled |
| F8 | "Log IP addresses" | Only for new requests; **switching it off doesn't erase** what is logged. The official log has no field for the address, so an API key never shows it | Said on the row |
| F9 | A change works after 4–15 s | Up to 17 s, and **meanwhile AdGuard's servers disagree**: one answered REFUSED, the next still `0.0.0.0` | The live check polls until the answers agree |
| F10 | "Respond to blocked domains" on Security and Parental too | 400 `INSUFFICIENT_LICENSE_TYPE` on this account | Not here: moved to C7 (needs a Team account) |

**Not measured:** what Android or an app does with REFUSED or NXDOMAIN; the switches while the *account's* protection is off; links over DNS-over-TLS (port 853 is closed here), so the DoT form is from the website's code and AdGuard's help.
A user rule in hosts form (`1.2.3.4 example.com`) answers with its own address instead [docs, not tried].

## Approaches

| | Page | Trade-off |
|---|---|---|
| **1 (chosen)** | One page **Advanced**; the answer and the TTL are rows showing their value and open a dialog, the rest are switches | Looks like the other pages; two taps to change the answer |
| 2 | The four answers as radio rows on the page, address fields below | One tap less, but half a screen for something set once, and a half-typed address on a page that saves at once |
| 3 | The rows directly in the Settings tab's server group, as on the website | No extra page, but the group would grow from 8 rows to 15 |

## Decisions for the owner

| # | Question | Recommendation |
|---|---|---|
| **AD1** | Build the page as below? | **yes** |
| **AD2** | Link generator here, next to its switch, instead of in 8.9 (F6)? | **yes.** It needs no request, and only here can the app make sure that a link is never handed out while it would be unfiltered |
| **AD3** | The update check (R1) as the first commit of the same session? It is "any time" since 2026-11-23, so it never comes. It can crash the app, and calls any other tag "new", older ones too | **yes**, a small commit of its own |

## Session's choices (change any)

| # | Choice | Why |
|---|---|---|
| S1 | No question before any change here | nothing on this page can cut the phone or the app off; every change can be put back |
| S2 | Leaving Custom IP: one line in the dialog, "AdGuard doesn't keep the addresses" | F3; remembering them on the phone would be one more thing to keep per server |
| S3 | An answer this version doesn't know is shown as "Unknown", and can be changed | AdGuard may add one |
| S4 | The website's button calls a private endpoint to build a link; the app builds it itself | the format is documented; it works with an API key, offline, and creates nothing (AG-24) |
| S5 | A hyphen next to a space, or at the start or end of a name, is refused | `a - b` becomes `a----b`, which can't be read back for certain |
| S6 | Export, import, reset and the other actions come with C4, "Delete server" with 8.8 | as planned; the page leaves room at the end |

## Screen

```text
 ← Advanced
   Server: Main
 Blocked requests                                                 ours
 ┌ Respond to blocked domains                  › ┐   server_settings_blocking_mode_label
 │ Zero IP address                               │
 ├ TTL of the blocked request (seconds)        › ┤   device_settings_input_label
 └ 10                                            ┘
 Ways around the server                                           ours
 These also work while this server's protection is off.           ours (F5)
 ┌ Block access to iCloud Private Relay     [ ●] ┐   device_settings_apple_relay, …_faq
 ├ Block Firefox canary domain              [ ●] ┤   device_settings_firefox_canary, …_faq
 └ Force preflight mode for prefetching …   [ ●] ┘   settings_block_prefetch_proxy, …_faq
 Privacy                                                          ours
 ┌ Log IP addresses                         [  ] ┐   device_settings_log_ip, …_faq
 │ … Addresses already logged stay until you     │   ours (F8)
 └ clear the logs.                               ┘
 Devices
 ┌ Connect devices automatically            [ ●] ┐   devices_connect_title, devices_connect_desc
 ├ Link generator                              › ┤   auto_connect_device_generator, …_desc
 └                                               ┘   while off: not tappable, "Turn on Connect devices automatically first.
                                                     Until then a link works without any filtering." (ours)
```

**Respond to blocked domains** (`FormDialog`, four radio rows; saved with "Save", because Custom IP needs input): Zero IP address "Respond with zero IP address (0.0.0.0 for A; :: for AAAA)" · REFUSED "Respond with REFUSED code" · NXDOMAIN "Respond with
NXDOMAIN code" · Custom IP "Respond with a manually set IP address" → fields IPv4, IPv6 ("Enter one or both"). Error: "IPv4 address is invalid". Below: "Dangerous and adult websites always show AdGuard's own block page." (ours, F2).

**TTL** (`FormDialog`, number field): "0 to 3600" and AdGuard's text ("… recently unblocked requests may still look blocked for a while. If TTL is 0, the device does not cache responses.").

**Link generator** (bottom sheet): protocol (DNS-over-TLS first, DNS-over-HTTPS, DNS-over-QUIC), device type (nine, as on Devices), name. The link appears while typing, with "Copy link"; for DNS-over-TLS also the host name alone, which is what
Android's Private DNS wants. Always: "The first time you connect, the device will appear in the dashboard" (AdGuard's) and "If your plan has no device left, the new device gets no answers at all." (ours, F6).

**Better than the website, on purpose:** it says what the answer covers (F2), what works while protection is off (F5), that logged addresses stay (F8), and gives no link that wouldn't be filtered (F6).

## Global constraints

- Every write sends one top-level field and nothing else; the re-read decides, not the 200 (F4: `null` answers 200 too).
- `blocking_mode_settings` is always a whole object with `blocking_mode`; an empty address is left out.
- Unknown is unknown: a missing value shows "Unknown" and its row can't be tapped. (An unknown *answer*, S3, can.)
- `domain/adguard/` doesn't import `data`. Nothing typed is logged. AdGuard's wording from `window.LOCALES.en`, key in a comment (D15).

## Review focus

1. The write is accepted and the re-read fails: the new value stays on screen; refused and the re-read fails: the old one is back. (Task 2)
2. Account or server switched while a dialog or the sheet is open: nothing is written elsewhere, and the sheet never shows a link with the old server's ID. (Tasks 2, 4)
3. The website changes the answer while the dialog is open: "Save" writes what is in the dialog, the page shows the re-read. (Task 2)
4. "Connect devices automatically" is switched off elsewhere while the sheet is open: the next read closes it. (Task 4)
5. 200 % font and a small phone: the dialog with four radio rows, two fields and the keyboard scrolls to "Save". (Task 3)

## Tasks

One commit each with its CHANGES entry, checked with the tests of its classes; the gate runs before the last commit.

### Task 0 — Update check (only with AD3)
Roadmap Task 2.4 as written there: `internal fun newerReleaseVersion(current: String, releasesJson: String?): String?`, tests first, one mutation. Today [src 2026-12-25]: a missing body (`JSONArray(null)`) and an empty tag throw exceptions nothing catches.

### Task 1 — Rules (domain, no UI)
**Files:** create `domain/adguard/AdGuardAdvanced.kt` and its test; `AdGuardAccess.kt`: `isIpv4Strict`, `isIpv6Strict` become `internal`.
```kotlin
enum class AdGuardBlockingAnswer { ZeroIp, Refused, NxDomain, CustomIp }
sealed interface AdGuardAnswerInput {
    data class Valid(val answer: AdGuardBlockingAnswer, val ipv4: String?, val ipv6: String?) : AdGuardAnswerInput
    data class Invalid(val ipv4Wrong: Boolean, val ipv6Wrong: Boolean) : AdGuardAnswerInput
    data object AddressMissing : AdGuardAnswerInput
}
fun checkBlockingAnswer(answer: AdGuardBlockingAnswer, ipv4: String, ipv6: String): AdGuardAnswerInput
/** `null`: not a whole number from 0 to 3600. */
fun parseBlockTtl(typed: String): Int?

enum class AdGuardLinkProtocol { DoT, DoH, DoQ }
/** `null` when the name can't be written in a link, or [autoConnect] isn't known to be on (a link would be unfiltered). */
fun autoConnectLink(autoConnect: Boolean?, protocol: AdGuardLinkProtocol, type: AdGuardLinkDeviceType, serverId: String, name: String): AdGuardLink?
```
- [ ] Failing tests, answer: spaces around an address are dropped; only IPv4, only IPv6, both; none → `AddressMissing`; `1.2.3`, `01.2.3.4`, a domain, the two swapped, `fe80::1%eth0` → `Invalid` naming the field; `0.0.0.0`, `::`, `2001:DB8:0::9`, `::ffff:1.2.3.4` accepted; addresses typed before another
  answer was chosen are ignored.
- [ ] Failing tests, TTL: `0`, `3600`, ` 60 ` → ok; ``, `-1`, `3601`, `1.5`, `99999999999`, `٣` → `null`.
- [ ] Failing tests, link: `my-box 2` → `my--box-2`; the three forms exactly as AdGuard's help writes them, all nine types; 50 characters accepted, 51 refused, and 49 letters with one hyphen refused (doubled); `ü`, `_`, empty, `-a`, `a-`, `a -b` refused; `autoConnect` `false` and `null` → `null`.
- [ ] Mutations: the limit counted before doubling; `autoConnect == null` treated as on; `""` instead of a missing address.

### Task 2 — Registry and the shared page
**Files:** `AdGuardServerSettings.kt`, `AdGuardServerSettingsCalls.kt`, `AdGuardServerSettingsPage.kt`, `AdGuardSettingsPageViewModel.kt` and their tests; the six test fakes of `AdGuardServerSettingsCalls` get the new function.
```kotlin
/** One setting that is neither a switch nor a list. [change] puts a value into a settings read, so the page can show it before AdGuard answers. */
class AdGuardValueSetting<V : Any>(val id: AdGuardSettingId, private val reader: (AdGuardServerSettingsSnapshot) -> V?,
    val change: (AdGuardServerSettingsSnapshot, V) -> AdGuardServerSettingsSnapshot, val body: (V) -> JsonObject)
// AdGuardServerSettingsCalls: suspend fun <V : Any> writeValue(account, serverId, setting: AdGuardValueSetting<V>, value: V): ApiResult<Unit>
// AdGuardServerSettingsPage:  fun <V : Any> setValue(setting: AdGuardValueSetting<V>, value: V): Boolean   // false: busy or not loaded
```
The page shows `change(settings, value)` at once and keeps the read from before, to go back to; so there is no second kind of `pending` and no cast.
- [ ] Failing tests: rows `blockPrivateRelay`, `blockFirefoxCanary`, `blockChromePrefetch`, `ipLog`, `autoConnect` (top level) in `all`, and a list `advanced`; bodies exactly `{"block_ttl_seconds":60}`, `{"blocking_mode_settings":{"blocking_mode":"REFUSED"}}`,
  `{"blocking_mode_settings":{"blocking_mode":"CUSTOM_IP","ipv4_blocking_address":"203.0.113.9"}}`.
- [ ] MockWebServer: method, path and body; 400 `FIELD_WRONG_VALUE` → `Invalid`; 401, 403, 404, offline.
- [ ] Failing tests, page: review focus 1 to 3; a 200 whose re-read has another value → back, with a message; one change at a time, with switches and lists too; the same value sends nothing.
- [ ] Mutations: trusting the 200; keeping the new value after a refusal; the account check after the answer.

### Task 3 — Page and navigation
**Files:** create `ui/screens/adguard/AdGuardAdvancedScreen.kt`, `AdGuardAdvancedDialogs.kt`; modify `SettingsViewModel.kt` (`Page.ADGUARD_ADVANCED`, both lists), `SettingsTabRouter.kt`, `MainSettingsScreen.kt` (row "Advanced" after Access settings), `strings.xml`.
- [ ] Patterns first, then the page; the radio list is the one of the device page (`Choices`), moved to the shared parts instead of copied (**own commit**, no change in behaviour).
- [ ] Group names are headings; the two rows read as "Respond to blocked domains, Zero IP address"; typed text survives rotation (`rememberSaveable`, nothing secret).
- [ ] Previews, light and dark: filled, unknown values, saving, offline, 200 % font; each dialog, with an error too.
- [ ] Rendered in a throwaway copy (CLAUDE.md §12) with taps: each answer, a wrong address, Cancel, TTL 3601.

### Task 4 — Link generator
**Files:** create `ui/screens/adguard/AdGuardLinkSheet.kt`; the device types' names are those of Devices.
- [ ] The row is dimmed with its reason while the switch is off or unknown; the sheet closes when that happens while it is open (review focus 4).
- [ ] Copy with a short confirmation, as on the device page; previews and taps as in Task 3.

### Task 5 — Check and documents
- [ ] Live through the app's own code on a throwaway server, password and API key: every answer and the TTL, seen in DNS answers (polled for 20 s, a control beside it, F9); the switches; a link from the generator: filtered, the device appears with the right name and type; names with a hyphen, capitals and 50 characters.
  Put back in a `finally`; server, devices and key deleted, tokens revoked and checked (401).
- [ ] Own review of the diff (CLAUDE.md §4 step 4, §11), then the **gate** from a clean build; release APK size.
- [ ] `docs/phone-test.md`: section T (Advanced), with what only a phone shows: a blocked site with each answer, and a DoT link as Private DNS. CHANGES, PROJECT.md, inventory §3.7 and §7, plan §0.17, handoff.

## Not in this slice

Setup ID (8.9b), the actions at the bottom of the website's page (C4; "Delete server" 8.8), "Respond to blocked domains" on Security and Parental (C7), the switch on the server group's rows (8.3).
