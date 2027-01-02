# Changes

Newest first. Each entry: **What** changed, **Why**, **How verified** (and what was not), **Size** (release APK,
clean build), and **What to test on your phone** (numbered). Code ported from ADNS says "Ported from ADNS `<sha>`".

Template:

```markdown
## YYYY-MM-DD — <short title>

**What.** …
**Why.** …
**Verified.** gate passed (N tests per flavor, lint clean); mutation check: …; **not verified:** … (no phone).
**Size.** foss release APK A → B bytes (±Δ; clean builds).

**What to test on your phone**
1. …
```

---

## 2027-01-02 — The last gaps to AdGuard's website

**What.** Each on a page that was there already:
- **A device nothing has come from** for more than six hours says so on *Set up this device*, where you can do something about it; one that was never used has other words. **Check the connection** leads to AdGuard's test page: for this phone it opens, for another device you send it there.
- **The list of devices** shows how each one is connected ("DNS-over-TLS", or "Plain DNS, not encrypted").
- **The account page** has the average requests per day under the month's number, the rate limit, and the way to the settings of the AdGuard account (password, notifications, purchases) in the browser.
- **A request in Logs** explains its record types: "A: the site's IPv4 address".
**Also repaired:** the device's page said "No requests in the last 90 days" also when the account doesn't count requests at all. It says now that it isn't known, and nothing claims that the device is silent.
**Why.** Your request: everything the website has, where it belongs in the app. With this every gap of the walkthrough of 2027-01-01 is closed.
**How it is built.** `adGuardDeviceSilent` decides with what the account keeps (the time of the last request comes from the statistics). The protocols come in one request beside the list, which doesn't wait for them. AdGuard names a protocol also for a device that never sent anything; the app leaves that out. These calls need the sign-in with e-mail and password; with an API key the parts are missing, and the rest is the same.
**Verified.** Gate in two parts from a clean build, on all six entries of this day's second round together: **2,186 tests per flavor**, none failed (2,158 before; the last one, on record types, was added after the gate and run by itself); lint no new issues; both release APKs build; the instrumented tests compile. Mutation checks for this and the five fixes below, nine rules broken at once: each made its test fail. **Live**, the app's own code, read only: protocol, average and rate limit as on the website; every token refused afterwards (401). Drawn and looked at: light, dark, 200 % font.
**Not verified:** phone, emulator; what AdGuard's test page says with a private server; a raised rate limit (Team plans) was only read in the website's code.
**Size.** foss release APK 5,544,649 → 5,548,421 bytes (+3,772; clean build, all six entries together).

**What to test on your phone**
Section AK of `docs/phone-test.md`, 8 to 12.

---

## 2027-01-02 — Fix: the notification's button says what is missing; a sentence that wasn't true

**What.** Without the permission for Private DNS the button in the notification now says "Activation required". In a Wi-Fi with a rule, after you switched Private DNS on yourself, the app said that it "was changed outside DNS Hub"; it says now that you or another app changed it.
**Why.** The button tried to open the app, which Android has refused since version 12: nothing happened at all.
**How it is built.** `ToggleReceiver` shows a short message. The two sentences are English for now in every language, because the translations said the wrong thing too. A call to the Quick Settings tile that never did anything is gone; the tile reads the state whenever the panel opens.
**Verified.** Run on the computer as in the entry below. Gate: see the newest entry of this day. **Not verified:** phone.

**What to test on your phone**
Section AK of `docs/phone-test.md`, 7.

---

## 2027-01-02 — Fix: switching the notification or the rules on and off quickly can't crash the app

**What.** Android ends an app whose background service is stopped before it has shown its notification. Switched on and off again within a moment, the app could run into that. It can't any more. And if Android refuses the Wi-Fi rules their right to run, for example after it has started the service again by itself, the notification goes on without them, and a pause is brought to its end.
**How it is built.** `startForegroundService` is a promise to show a notification. `RuntimeServiceController` no longer stops the service from outside; the service watches the same settings and ends itself, and only if no newer request is on its way (`stopSelf(startId)`).
**Verified.** The real service was run on the computer (Robolectric, outside the repository), eight ways in and out, with this day's fixes: all pass. The same eight with the code from before: seven fail, each with its fault; the eighth, plain on and off, passes with both. Gate: see the newest entry of this day. **Not verified:** the crash itself was never seen; that Android does it was read in its source (Android 14, `ActiveServices`).

**What to test on your phone**
Section AK of `docs/phone-test.md`, 6.

---

## 2027-01-02 — Fix: a Wi-Fi rule brings back the server that was there before

**What.** If Private DNS used a server that wasn't set in DNS Hub, for example one typed into Android's settings, a Wi-Fi rule now brings back that one after the pause. Before, the phone had DNS Hub's own provider afterwards.
**Why.** During a pause the app kept the server to come back up to date with the provider chosen in DNS Hub, so that another choice made meanwhile counts. It didn't ask whether the server had been DNS Hub's choice in the first place.
**How it is built.** The pause remembers that (`WifiRuleSuspension.followsSelection`), also over the end of the process.
**Verified.** Tests of the whole way, there and back; the first seen failing before. Gate: see the newest entry of this day. **Not verified:** phone.

**What to test on your phone**
Section AK of `docs/phone-test.md`, 5.

---

## 2027-01-02 — Fix: the notification and the Wi-Fi rules go on after an update of the app

**What.** After installing a newer version of DNS Hub the notification and the Wi-Fi rules start again by themselves, as they do after a reboot. If a rule had paused Private DNS, it is looked after or brought back.
**Why.** An update ends an app's services, and Android doesn't start them again. Until the app was opened nothing ran, and a pause lasted for ever.
**How it is built.** `BootReceiver` listens to `MY_PACKAGE_REPLACED` too, a message only Android itself may send. No new way into the app (CLAUDE.md §11).
**Verified.** A test that compares the manifest with the code, seen failing before. Gate: see the newest entry of this day. **Not verified:** a real update on a phone.

**What to test on your phone**
Section AK of `docs/phone-test.md`, 4.

---

## 2027-01-02 — Fix: a Wi-Fi rule brings Private DNS back without Location too

**What.** In a Wi-Fi you chose, a rule pauses Private DNS. Switch Location off there, take its permission away, or restart the phone without "Allow all the time", and the app can't see any more which Wi-Fi it is. Private DNS now comes back at once (your answer to P2). When Location is on again, the rules go on by themselves, without opening the app. The notification says that the rules wait for Location, instead of that they watch the network.
**Why.** Until now the service ended in that moment, and after leaving the Wi-Fi Private DNS stayed off everywhere, without a word.
**How it is built.** Reading a Wi-Fi's *name* needs location; switching Private DNS on needs only its own permission. The code asked for location for both (`deriveRuntimeServicePlan`). `WifiRuleEngine` restores when it can't see the name for good; a name that is only missing for a moment changes nothing, as before. `AndroidConnectedWifiObserver` listens to Android's message that Location was switched.
**Verified.** Five new tests, four of them seen failing before. Gate and mutation checks: see the newest entry of this day. **Not verified:** phone, emulator; Android's message about the Location switch was never received here.

**What to test on your phone**
Section AK of `docs/phone-test.md`, 1 to 3.

---

## 2027-01-02 — Docs: twenty-eighth plan review

**What.** A critical look at the plan (AdGuard plan §0.17, QQ1–QQ10) and a plan for the next slice, `2027-01-02-android-parts.md`. No app code changed.
**Why.** Owner's request: what is left for AdGuard, which everyday features are missing, which decisions are open.
**Found.**
- After a Wi-Fi rule Private DNS can stay off without a sign: when Location is switched off meanwhile, after a reboot without "Allow all the time", and after an update of the app. Three smaller faults beside it. Concept: a *foreground service* is work Android lets go on without an open page, as long as it shows a notification; an update of the app ends it (https://developer.android.com/develop/background-work/services/fgs).
- NextDNS filters nothing either once a free account has used up its 300,000 requests, and Home goes on with "Goooodbye ads". For AdGuard that was repaired on 2027-01-01. Nobody had ever compared NextDNS's website with the app.
- The plan had two order tables since the commit before, one of them with the dropped step C6.3 as "next". There is one again, and nothing was lost.
- The list of AdGuard devices already shows the last activity; the walkthrough of 2027-01-01 said it didn't.
**Verified.** CI green on `6ed9a99`. AdGuard's spec v1.17.4, changelog and the website's 128 operations read again: unchanged. Two read-only sign-ins with the throwaway account, both tokens refused afterwards (401). Android's rules read in its documentation and in the source of Android 14.
**Not verified:** the faults of the Android parts were read in the code, not reproduced; nothing was tried with a NextDNS account. No gate, no build, no emulator (owner).
**Size.** Unchanged.

**What to test on your phone**
Nothing new. Sections AI (1 to 5) and AJ of `docs/phone-test.md` are still open.

---

## 2027-01-02 — Change Provider: one row for NextDNS and AdGuard DNS accounts

**What.** Settings → Change Provider begins with "NextDNS or AdGuard DNS: Use one of your accounts, or add one", instead of "NextDNS (Recommended)". It opens your accounts, of both services, in the order you chose under Change Account. Choosing or adding one leads on to the page with **Use on this phone**: NextDNS settings, or AdGuard's Devices. Back goes the same way in reverse. While the phone is set to an account, the row is selected and says whose it is.
**Why.** Owner's request. The old row also did the wrong thing: with an AdGuard account in use it opened a new NextDNS sign-in, even with a NextDNS account in the app; and AdGuard only appeared while the phone already used it.
**How it is built.** `PhoneAccountChoice` (a tested rule) says when the chosen account is ready; a signed-out one opens its sign-in first. Nothing is written to Private DNS on the way: that is still only "Use on this phone". Without the permission the row leads to Activation, as every row there does.
**Also:** choosing a signed-out NextDNS account under Change Account no longer throws you back to the first page of Settings. The guide "DNS Hub + Shizuku" named the old row; its steps are new, in English for now.
**Left as it is:** the first set-up keeps a row for each service, NextDNS's with "(Recommended)".
**Verified.** Gate in two parts from a clean build: **2,158 tests per flavor**, none failed (2,144 before, with both entries of this day); lint no new issues; both release APKs build; the instrumented tests compile. The way was walked with the real pages on the JVM (Robolectric, outside the repository): both services there and back, a signed-out account of each, leaving while it waits, no permission, and the usual Change Account. Mutation checks: an account that is signed out, or was there before, counts as chosen → a test fails; no way back, or AdGuard not recognized → a walk or test fails.
**Not verified:** not seen on a phone or emulator; an added account was simulated, no real sign-in was made.
**Size.** foss release APK 5,528,785 → 5,544,649 bytes (+15,864; clean build, both entries of this day together).

**What to test on your phone**
1. Change Provider → "NextDNS or AdGuard DNS" → an AdGuard account. *Expected:* Devices opens; choose this phone's device → Use on this phone. Back, back, back: device list, accounts, Change Provider, where the row is selected and names AdGuard DNS.
2. The same with a NextDNS account: NextDNS settings opens.
3. Change the order (A to Z, Z to A, custom) and open the row again: the same order.

---

## 2027-01-02 — Fix: getting the permission through Shizuku; the ADB page says what to switch on

**What.** Shizuku: the page no longer freezes while the permission is given; turning the phone or going back while Shizuku asks no longer leaves it waiting for ever; **Retry** when something went wrong; and the helper that Shizuku starts for us ends when it is done. ADB: the page says to turn on USB debugging first, and what to change on Xiaomi, POCO, OPPO and OnePlus phones, where ADB may not give permissions otherwise. It looks for the permission only while you see it.
**Why.** The owner asked whether this works as intended. The ADB command does: it is right, lasts, and counts at once. The Shizuku way had four faults, all from before our import. The helper had the rights of the ADB shell and went on running.
**How it is built.** One coroutine from the question to the result (`shizukuActivation`), which is cancelled when the page goes, instead of callbacks that note in fields how far they are. Whether it worked is read from Android, not from the helper. `pm`'s own error text is no longer shown.
**Verified.** The gate, run with the change of Change Provider of the same day: 2,158 tests per flavor, lint no new issues. New tests for each step and each way it can fail, leaving the page included. Mutation checks: believing the helper instead of Android, and another time limit, each made a test fail. Passing the cancellation on can be removed without a test failing, for Kotlin's `flow` stops by itself; it stays because the rule asks for it. `destroy` is in the release APK (R8 kept it). Both pages looked at as pictures, also with the largest font.
**Not verified:** **Shizuku itself was never run**, neither before nor now; there is none here. ADB was tried on the emulator on 2026-12-28, not with the new page.

**What to test on your phone**
1. With Shizuku running: Activation → Shizuku. *Expected:* a moving bar, then "done", without the page freezing.
2. Stop Shizuku first: "Shizuku is not running"; start it, come back, **Retry**.
3. Turn the phone while Shizuku asks, then allow. *Expected:* it goes on, or asks once more; it never waits for ever.

---

## 2027-01-01 — NextDNS's settings and texts as they are today

**What.** NextDNS has changed its settings, and the app follows. Security: *Google Safe Browsing*, *DGA domains* and the list of top-level domains are gone; *Algorithmically Generated Domains* is new; the order is the website's, and the "Early Access" marks are gone. The switch against child sexual abuse material (CSAM) stands in Settings now. Parental control knows *Mixed-Content Platforms*. NextDNS's own blocklists against YouTube and Reddit ads have their names. All 42 languages of NextDNS's texts are new, and Swedish and Traditional Chinese have 32 more texts of the app itself.
**Why.** The app showed switches that NextDNS no longer has. Ported from ADNS `509c92a`, `366f272`, `799fe9d`, `4e91389` and `f1bd078` (MIT), and compared with the code of NextDNS's website.
Where ADNS and the website differ, the website counts: a copy of a profile keeps the CSAM switch and the one for rotating ad domains (ADNS loses them) and doesn't send what the website takes out; a new profile gets exactly what the website gives it; "beta" on *Access* is gone, whose text no longer exists.
**How it is built.** Rows in `NextDnsSettingRegistry`, no new screen. The code for top-level domains is removed.
**Verified.** Gate in two parts, from a clean build: **2,144 tests per flavor**, none failed (2,143 before: two new, one on the order of top-level domains removed with its code); lint no new issues; both release APKs build; the instrumented tests compile. New tests: what a new profile and a copy send, and that each switch has its name and description in the texts.
**Not verified:** nothing was tried with a NextDNS account, neither a switch nor a new or copied profile; phone.
**Not ported:** ADNS's new libraries (Gradle, Android SDK 37.1, Kotlin); that is a step of its own.
**Size.** foss release APK 5,539,809 → 5,528,785 bytes (−11,024; clean build, with the fix below).

**What to test on your phone**
1. NextDNS → Security: the list as on the website; switch one on and off and look at it there.
2. NextDNS → Settings: the CSAM switch, as on the website.
3. Duplicate a profile, compare both on the website; create a new one. Delete both.
4. Privacy → Blocklists → Add: the YouTube and Reddit lists have names.

---

## 2027-01-01 — Fix: a long name in NextDNS's log details goes on in the next line

**What.** NextDNS → Logs → a request: the name at the top is shown whole, over as many lines as it needs. It was cut off after one line.
**Why.** Your request: the same as in AdGuard's request details. The end of a name is what tells a real site from a fake one. In the list itself the names stay on one line.
**How it is built.** One parameter of the component both pages share (`DomainTitleText`, `maxLines`).
**Verified.** It compiles, and the 136 tests of the NextDNS code pass. The full gate ran with the entry above. **Not verified:** not drawn for this page (AdGuard's sheet uses the same component with the same value); phone.
**Size.** Not measured.

**What to test on your phone**
NextDNS → Logs → tap a request with a long name: the whole name is there.

---

## 2027-01-01 — Docs: twenty-sixth plan review

**What.** A critical look at the plan (AdGuard plan §0.17, OO1–OO7). W3, W6, W7 and the first half of the performance step are done, out of their order. C6.3, API keys, stays the next step for a session. Of the gaps still open, W4 ("nothing has come from this device") should come first.
**Why.** Owner's request. Performance stood second to last, though its worst parts didn't depend on anything still to come.
**Verified.** AdGuard's spec v1.17.4 and changelog and the website's build read again: unchanged. CI green on `0ebe54d`.
**Size.** Unchanged.

**What to test on your phone**
Nothing.

---

## 2027-01-01 — The Apple profile with its options, and as a link (W3)

**What.** A device → *Set up this device* → **Profile for Apple devices** is a page of its own now. It saves the profile as a file, as before, or shares a **link** that opens it on the other device. Below are the options the website calls "Profile constructor": DNS-over-HTTPS or DNS-over-TLS, Wi-Fi networks in which AdGuard DNS is off, and domains that don't use it. A *Smart TV* has the page too, for an Apple TV takes a profile only as a link. With an API key there is the file; the link opens the website.
**Why.** The website can do all this (gap W3). The link was in none of our lists: for an iPhone it is the easiest way, for an Apple TV the only one.
Trying it live showed what the documentation doesn't say. AdGuard checks nothing: `not a domain` or an empty name go into the profile, and the exception never works. So the app checks, turns `münchen.de` into the form DNS uses, and names the wrong one. And AdGuard cuts a single network called "Café, 2nd floor" in two at the comma; sent twice, it stays whole. The app does that for you. The website can't take such a name at all.
The link opens without a sign-in and still works after the device was removed. The page says so.
**How it is built.** What an entry may be is a plain function with tests (`addProfileEntries`); a ViewModel holds the page's state; the page only draws it. The saving moved here from the device's page, so there is one way and not two.
**Verified.** Gate in two parts, from a clean build, on all five changes together: **2,143 tests per flavor**, none failed (2,104 in the last gate); lint no new issues; both release APKs build; the instrumented tests compile. Three mutation checks here (the comma, a device with "Deny other protocols", a link to another address), and one on leaving the page: it survived at first, for the test didn't look at the right moment; now it fails. **Live**, the app's own code with a device made for it: file and link, plain and with options, hold the same address and the same exceptions; 400 domains are refused as a file (said so) and fine as a link; the device removed, the token refused (401). Drawn and looked at: light, dark, 200 % font, TV, API key.
**Not verified:** an iPhone, Mac or Apple TV has never opened one; whether a domain covers its subdomains is AdGuard's word, Apple's reference doesn't say; how long a link lives; emulator, phone.
**Size.** foss release APK 5,506,885 → 5,539,809 bytes (+32,924 for all five changes and the second half of W1; clean build).

**What to test on your phone**
Section AI of `docs/phone-test.md`, 6 to 10 and 12.

---

## 2027-01-01 — Home says when a VPN is on (W7)

**What.** While Private DNS and a VPN are both on, Home shows a card: the VPN may use its own DNS servers, and then nothing you set up here applies. A button opens Android's VPN settings. With AdGuard, Home doesn't say "protected" meanwhile. It is there for every provider.
**Why.** Android goes on saying "Private DNS: on", and nothing else shows that the filter may be passed by. Your answer: only what Android itself can tell. So nothing is asked over and over, and no request is sent: Android tells the app when the network changes, and only while Home is open.
**Verified.** Gate as above. Mutation check: "protected" with a VPN failed its test. Android's message played through on the computer: on, off, and the listening ends with the page. Drawn and looked at.
**Not verified:** a real VPN; phone. **Not noticed:** a browser with its own DNS (Chrome's "Use secure DNS") and a VPN that leaves DNS Hub out. Android doesn't tell.
**Size.** See above.

**What to test on your phone**
Section AI, 4.

---

## 2027-01-01 — A lighter start, and nothing runs for nothing (D3a)

**What.** Six things the app did without need are gone. The shield on Home turned for as long as Home was open; it turns twice now and rests. The uptime asked Android's settings four times a second; it only counts now. It, the watcher of Private DNS and the account list went on in the background; they stop. The texts of NextDNS's pages and the network clients were prepared before the first picture, also when Android started the app only for its tile; that happens beside it now, in the background. The launcher shortcut is updated in the background too.
**Why.** Your question whether anything slows the app down or costs battery. A phone draws each new picture of a turning shield up to 120 times a second; that was the biggest waste.
Concept: a *flow* delivers values for as long as somebody **collects** it. `collectAsState` goes on collecting while the app is in the background, `collectAsStateWithLifecycle` stops and starts again with the screen (https://developer.android.com/develop/ui/compose/state#use-other-types-of-state-in-jetpack-compose).
Checked and fine: the background service and the Wi-Fi rules wait for Android's events, nothing asks again and again, and Home reads from the network only when it is shown.
**How it is built.** `uptime()` and `LazyCatalog` are small and have their own tests. `lifecycle-runtime-compose` is declared now (you allowed it on 2026-12-31); it was in the app already, same version.
**Verified.** Gate as above. Two mutation checks (reading twice at the same time, the clock falling behind). On the computer, not a phone: 76 ms of reading and 120 ms of building left the main thread, and the shield comes to rest.
**Not verified:** how much faster the start is and what it does for the battery: only a phone can show that.
**Size.** See above.

**What to test on your phone**
Section AI, 1, 2 and 5. Please first of all: the start itself has changed.

---

## 2027-01-01 — DNS Hub colors: blue for NextDNS, green for AdGuard DNS

**What.** With "DNS Hub colors" (Settings → Appearance) the app is blue while a NextDNS account is in use, and green with an AdGuard DNS account. The sign-in pages have the colour of their service. Without an account it is blue, as before. Red stays red. "System colors" is as it was.
**Why.** Your request. One sees at a glance whose settings these are.
**How it is built.** The green is from AdGuard's own palette (`#3dab48`). Material makes a whole set of colours out of one, each with a fixed lightness, so that text stays readable; ADNS's blue was made that way, and the green is its twin.
**Verified.** Gate as above. Tests first: the contrast of nine pairs of colours in light and dark is at least 4.5 : 1 for both. Mutation check: blue for AdGuard failed. Drawn and looked at, light and dark.
**Not verified:** phone.
**Size.** See above.

**What to test on your phone**
Section AI, 3.

---

## 2027-01-01 — Say what to delete on a device after removing it (W6)

**What.** The question before *Remove device*, and that before *Remove all devices*, also says: delete the DNS address, the profile or the app on the device itself, or it may stay online without any filtering.
**Why.** A removed device goes on getting answers, only unfiltered, and nobody tells it. The website says this for profiles only; your wish was every kind of device. For this phone the sentence of its own stays.
**Verified.** Gate as above. Texts only.
**Not verified:** phone.
**Size.** See above.

**What to test on your phone**
Section AI, 11.

---

## 2027-01-01 — Fix: the device's page and "Check a domain" know the used-up month too (W1, second half)

**What.** With the month's requests used up, a device's page no longer says "Protection is enabled" but that its switch has no effect until the month starts again. *Check a domain* says "Nothing is filtered this month" instead of AdGuard's answer, which judges by rules that don't apply then. What Access settings refuse stays refused.
**Why.** The same false promise as on Home.
**Cost.** One small request. The device's page sends it beside its other reads; *Check a domain* once for a visit, not for each check. No page and no check waits for it.
**Verified.** The affected test classes (device, check, Home, limits), written first; two mutation checks; the other flavor and the instrumented tests compile. **No full gate here** (owner); CI runs it after the push.
**Not verified:** AdGuard above the limit, as before; the two new texts weren't drawn; emulator, phone.
**Size.** Not measured.

**What to test on your phone**
Nothing new: it only shows once 300,000 requests are used.

---

## 2027-01-01 — Fix: Home said "protected" with the month's requests used up (W1)

**What.** When your AdGuard plan's DNS requests for the month are used up, Home says so: "No devices are protected … filters nothing until February 1", the headline changes and each server says that nothing is filtered. From 90 % on, the line under *Requests* warns. Otherwise it names the day on which the counting starts again. With a large font the numbers no longer break the word beside them.
**Why.** AdGuard goes on answering above the limit but stops filtering. Home decided "protected" from the switches alone and would have been wrong exactly when it matters. The website comparison found it.
It is said before every switch: turning one on wouldn't help. And when the limit can't be read, Home says only that the phone *uses* the device: not knowing isn't "protected".
One trap on the way: AdGuard writes "no limit" as -1, and our app makes 0 of it. A simple comparison would have told every customer without a limit that theirs is used up.
**How it is built.** One small file of plain rules (`AdGuardRequestLimit.kt`). No new request: Home already read the limits for its bars.
**Verified.** Gate in two parts, from a clean build: **2,104 tests per flavor**, none failed (2,093 before); lint no new issues; both release APKs build; the instrumented tests compile. Tests first; five rules broken on purpose, each failed a test. Drawn and looked at: used up, nearly (dark), normal, 200 % font.
**Not verified:** what AdGuard really does above the limit (its own text; it would take 300,000 requests); emulator, phone. The device's page and *Check a domain*: the entry above.
**Size.** foss release APK 5,504,529 → 5,506,885 bytes (+2,356; clean build).

**What to test on your phone**
Home → Usage → Requests: below the bar "This month. Starts again on …" with the first of next month.

---

## 2027-01-01 — Docs: the website walked through and compared with the app

**What.** `docs/adguard-dashboard-inventory.md` §8: all 30 pages of AdGuard's website opened, their buttons too, and its 1,734 texts compared with ours. Every page has its counterpart. Eleven things are missing or smaller, in the order of their weight (W1–W11).
**Why.** Owner's request. Until now we compared the calls the website makes; hints and warnings call nothing and so were in no list.
The most important one isn't a missing feature but a wrong sentence: when the month's 300,000 requests are used up, AdGuard stops filtering, and our Home would go on saying that the phone is protected. It is the next step.
**Verified.** Every write was blocked while walking (eleven were tried by buttons), and the account read afterwards: as before. Each gap was looked up in the app's code. No code changed, so no gate.
**Not verified:** how AdGuard behaves above the limit; that is its own text. Pages that need a paid plan.
**Size.** Unchanged.

**What to test on your phone**
Nothing.

---

## 2027-01-01 — Link your home's IP address to an AdGuard device, with DDNS (Slice C6c)

**What.** A device's page → *Linked IPv4 address* (also in *Set up this device* for TVs, consoles and routers): one button links the address of your home, below it the two DNS servers to enter on the TV. *DDNS* keeps the address up to date when your provider changes it; a secret link does the same from a router or script. *Unlink* takes it back. With an API key the row opens the website.
**Why.** Many TVs, consoles and routers take nothing but a plain DNS address, so this is the only way to filter them (your request: "NextDNS has it"). It is four more of the website's operations: 86 of 94.
AdGuard links whatever it is given and says "linked" each time. So the app asks first when you aren't on Wi-Fi or a VPN is on (it would link the wrong address), when another device loses the address (and its DDNS name, which the website doesn't say), and when the device accepts only a password (then nothing would be filtered). After your yes it looks once more, for the phone may have left the Wi-Fi meanwhile.
What the message names is what AdGuard has afterwards, not the address shown before: trying it live, the two differed.
**How it is built.** Linking goes to a host of its own, `linkip.adguard-dns.com` (you allowed it). It gets no sign-in, and the app follows no redirect there, for the path holds a token. `linkDoubts` (what is asked) and the ViewModel (when) are plain Kotlin with tests.
**Verified.** Gate in two parts, from a clean build: **2,093 tests per flavor**, none failed (2,022 before); lint no new issues; both release APKs build; the instrumented tests compile. Mutation checks: twelve rules broken on purpose, each failed a test. **Live**, the app's own code against AdGuard with devices made for it: link, take over from another device, DDNS set, refused, fetched and removed, unlink; all removed again, the token refused (401). The ways through the page with taps on the JVM (before the last fixes, which have tests of their own); page and dialogs drawn and looked at in light, dark and with 200 % font. A separate reviewer read the slice (owner's request): one thing was important, "Linked to …" could name the old address; it and the smaller ones are fixed, each rule with a test that failed before.
**Not verified:** Android, on neither emulator (owner: only when asked) nor phone; **whether a linked TV is really filtered**, and what it gets after unlinking: this computer's network answers plain DNS itself. Hence "may" in the texts.
**Size.** foss release APK 5,461,321 → 5,504,529 bytes (+43,208; clean build).

**What to test on your phone**
Section AH of `docs/phone-test.md`. Checks 4 and 5 need a TV, a console or a second phone; nobody has seen them yet.

---

## 2027-01-01 — What linking asks and says (Slice C6c, logic)

**What.** `AdGuardLinkedIpViewModel` with its state, and `PhoneNetworkSource`: whether the phone is on Wi-Fi or a cable, on a VPN or on something else. No screen yet.
**Why.** A ViewModel holds what a screen shows and decides; the screen only draws it. So all questions, lost answers and account changes can be tested without Android.
**Verified.** 45 tests, written first; eleven of them failed on my own first versions, for real faults. See the entry above.
**Size.** See above.

**What to test on your phone**
Nothing yet.

---

## 2027-01-01 — Add AdGuard linked IP and DDNS (Slice C6c, calls)

**What.** The calls: one device with its linked address, link, unlink, DDNS set, fetched, removed; and the rules for what a status means and what is asked. Nothing on the screen yet.
**Why.** Calls and rules can be tested by themselves. A link from AdGuard's answer is used only when it is exactly the one expected for this device: the app sends something that changes things to whatever it says.
**Verified.** Tests first, against a stand-in server: exact requests, no credential on the second host, no redirect followed, each refusal, nothing printed that holds the token. See the entry above.
**Size.** See above.

**What to test on your phone**
Nothing yet.

---

## 2027-01-01 — Docs: twenty-fifth plan review, the linked IP plan revised

**What.** A critical look at the plan (AdGuard plan §0.17, NN1–NN9). The next step stays C6c, linking a home address for TVs and routers; its plan got five new facts and the tests for them. The order has a new step T, only needed if AdGuard and NextDNS don't allow their texts. The open lockout questions have a place now (D2). One more question to you: the app lock without a new library (D9). Your answers are written in: AdGuard and NextDNS aren't asked now (N9), no merge yet (DD4), the phone script is split only once the app is complete (NN6).
**Why.** Owner's request. Trying the next slice before building it showed what the plan didn't know: AdGuard says "has been linked" also for a device that it then won't recognize, and the address it links needn't be the one it showed a second earlier. The page would have promised a filter that isn't there. And "then we use our own words" was written down like an answer, but is work nobody had counted: about 340 labels and 165 places with 42 languages.
**Verified.** Live on the throwaway account: one device made, linked, unlinked and removed; the other two as before; the token refused (401). The first look of January: AdGuard's spec v1.17.4, its changelog and the website's 128 operations unchanged; its request limit counts by calendar month. Android's reference pages and F-Droid's sources read. CI green on `f1ea06a`.
**Not verified:** no code changed, so no gate, no build and no emulator (owner). Whether a linked device with "Deny other protocols" really stays unfiltered over plain DNS (the sandbox answers port 53 itself); whether F-Droid's server can fetch Android platform 36.1.
**Size.** Unchanged.

**What to test on your phone**
Nothing new. Section AF of `docs/phone-test.md` is still the next one.

---

## 2026-12-31 — Docs: the measured AdGuard facts move out of CLAUDE.md

**What.** The block "AdGuard code" in CLAUDE.md (17 KB) is now a list of short rules (6 KB). Its full text, with what was measured and why each rule exists, stands word for word in `docs/API.md` §3.10.
**Why.** Every session loads CLAUDE.md whole, but needs the reasons only for the area it touches (your answer DD6).
**Verified.** By a script that the old text is in `docs/API.md` unchanged; the short rules compared with it by hand. No code changed, so no gate.
**Not verified:** whether a session works as well with the short form; the pointer to the full text is there for that.
**Size.** Unchanged.

**What to test on your phone**
Nothing.

---

## 2026-12-31 — Export AdGuard's log as a file (Slice C6.2)

**What.** AdGuard DNS account → Actions → *Export logs* saves the log of all servers and devices as a ZIP file, with a table (CSV) or JSON in it, where you choose. The dialog says beforehand what the file doesn't: its times are those of your AdGuard time zone although it calls them UTC, and with the log retention "None" it will be empty. It goes on when you leave the page or change the
account. With an API key the row opens the website.
**Why.** Parity (three of the website's operations). The website sends an e-mail, at most once an hour; a file needs no mailbox with all your requests in it (your answer AS1).
Opening a file for writing empties it. So if you choose to replace an older log, the app opens it only when AdGuard's file has begun to arrive and looks like a ZIP file: "too many requests" or no connection can't cost you the old one. (A connection that breaks after that can.) A big log isn't kept in memory: it goes from the network into the file in small parts.
Two mistakes were caught by tests before they were on a screen: AdGuard's "too many requests" would have been shown as "limit of your plan", and a broken connection as "the file couldn't be saved".
**Verified.** Gate in two parts, from a clean build: **2,022 tests per flavor**, none failed (2,003 before); lint no new issues; both release APKs build; the instrumented tests compile. Mutation checks: thirteen rules broken on purpose (the link not checked, the file opened too early, half a file left, a cancelled export not tidied up, another account's page, and others): each failed a test. **Live**, the app's own code writing through Android's file code (Robolectric): both formats whole, 3,275 requests each, over a larger older file; the
fourth in a row was refused by AdGuard (429), and the older file was untouched; the token refused afterwards (401). The whole way with taps on the JVM, the page rebuilt in between; page and dialog drawn and looked at in light, dark, 200 % font, with an API key and while saving. A separate reviewer read the slice (owner's request): nothing critical, five smaller things fixed.
**Not verified:** Android's real file picker, on neither emulator (owner: only when asked) nor phone; Google Drive and the like as the place; TalkBack; a log of several 100,000 requests.
**Size.** foss release APK 5,439,637 → 5,461,321 bytes (+21,684; clean build).

**What to test on your phone**
Section AG of `docs/phone-test.md`.

---

## 2026-12-31 — Docs: twenty-fourth plan review, a shorter handoff

**What.** A critical look at the plan before the next step (AdGuard plan §0.17, MM1–MM9). The next step stays C6.2, the log as a file. Its plan now says when the file may be opened: only once AdGuard has answered, or a failed try could cost you the older log you wanted to replace. Linking a home address (C6c) comes before API keys and has a plan of its own,
`docs/superpowers/plans/2026-12-31-adguard-linked-ip.md`. What the release waits for outside the code has a table of its own. Your answers are written in: the new host is allowed, linking over mobile data asks instead of refusing, Setup ID comes after the release, the **app lock before it**. `handoff.md` is cut from 31 to 13 KB.
**Why.** Owner's request. The plan said that linking an address "can't be tried from here"; nobody had tried. It can, and trying showed two things no document had: it needs a host the app has never contacted (so it needed your yes), and a second device takes the address from the first without a word. The handoff had grown into an archive that every session read first.
**Verified.** Live on the throwaway account, with temporary devices: export with 3,200, 12,200 and 52,000 requests, linking, status, unlinking, DDNS. Afterwards the devices were removed, their log cleared, the token refused (401). AdGuard's spec v1.17.4 and changelog unchanged; the website's new build calls the same 128 operations. CI green on `e266b5c`.
**Not verified:** no code changed, so no gate and no build (owner). What a linked device's DNS answers are (the sandbox answers port 53 itself); an export with several 100,000 requests.
**Size.** Unchanged.

**What to test on your phone**
Nothing new. Section AF of `docs/phone-test.md` is still the next one.

---

## 2026-12-31 — Docs: Slice F1 done; twenty-third plan review

**What.** The plan of this slice (`docs/superpowers/plans/2026-12-31-feel-and-account-switcher.md`), the review of the whole order (AdGuard plan §0.17, LL1–LL6), decision D24, new rules and facts in CLAUDE.md, PROJECT.md, handoff, section AF of the phone test. The owner's answers are written down: the log as a file and API keys in the app (AS1, AS2), linked IP and DDNS before the release, the shield on Home comes to rest (LL2). The next step stays C6.2, the log as a file.
**Verified.** Gate in two parts, from a clean build: **2,003 tests per flavor**, none failed (1,968 before); lint no new issues; both release APKs build; the instrumented tests compile. AdGuard's spec v1.17.4 and changelog read again: unchanged.
**Not verified:** everything here on Android, neither emulator (owner: only when asked) nor phone; how the movements **feel** is something only a phone can tell.
**Size.** foss release APK 5,401,257 → 5,439,637 bytes (+38,380; clean build).

**What to test on your phone**
Section AF of `docs/phone-test.md`.

---

## 2026-12-31 — Order the accounts (Slice F1)

**What.** Settings → Change Account has "Order": alphabetical A to Z, Z to A, or *Custom*. *Custom* opens a page where the accounts are dragged by a handle. The order counts everywhere accounts are listed. New accounts come at the bottom of the custom order.
**Why.** Owner's request. The custom order needed no new storage: the account store has kept the accounts in an order from the start, and now it can be changed (`AccountRepository.reorder`). One trap was there: an account whose secret can't be read for a moment isn't listed, and simply writing the dragged list would have deleted it for good. It keeps its place now.
Accounts with an API key have no e-mail to sort by and come last both ways. Dragging is written with Compose's own gestures (`RowDrag.kt`), without a library: the row is held by where the **finger** is, so it stays under it while the list swaps rows or scrolls. TalkBack users get "Move up" and "Move down" instead.
**Verified.** 20 tests first; mutation checks: unreadable accounts dropped, accounts unknown to the page dropped, an id twice, swapping by edge instead of middle, a failed write kept quiet: each failed a test. On the JVM with real touches: down, up, 20 accounts with the list scrolling along, TalkBack's actions, a disk that fails (the old order comes back, with a message). **Not verified:** Android, TalkBack itself.
**Size.** See "Docs: Slice F1 done".

**What to test on your phone**
Section AF of `docs/phone-test.md`, 11 to 14.

---

## 2026-12-31 — Change accounts with an arrow on Home and on the NextDNS page (Slice F1)

**What.** An arrow opens the list of your accounts: beside "AdGuard DNS" on Home, in a new row "NextDNS" with your e-mail on Home when a NextDNS account is in use, and beside the title of NextDNS Settings. The account in use has a tick. With a single account there is no arrow.
**Why.** Owner's request; until now it took three taps through Settings. Choosing does exactly what Change Account does: the app shows the other account, the phone's Private DNS stays as it is, a signed-out account opens its sign-in.
Two things would have gone wrong unnoticed. Choosing an account can make the very header with the arrow go away, and what was listening there for "open the sign-in" with it; so one place, `MainActivity`, listens now for all of them. And the NextDNS page would have stayed open for an AdGuard account; it goes back to the list, as AdGuard's pages do.
**Verified.** On the JVM: opened, chosen and closed with real taps, the tick, no arrow with one account; drawn and looked at in light, dark and with 200 % font. **Not verified:** Android; the way through the sign-in of a signed-out account (needs a real Keystore).
**Size.** See "Docs: Slice F1 done".

**What to test on your phone**
Section AF of `docs/phone-test.md`, 7 to 10.

---

## 2026-12-31 — Add "Reduce animations" (Slice F1)

**What.** Settings → Appearance → *Reduce animations*: tabs, pages, dialogs, the tab bar and the stretch at the end of lists change at once, loading signs and the shield on Home stand still. Scrolling itself and the short touch feedback stay, for they answer your finger.
**Why.** Owner's request, for the battery. It isn't a condition at each of the hundred animations: Compose asks one place for the speed of all of them, and the app now answers there (0 when reduced, else Android's own setting). Three things don't ask and were done by hand: Android's window animations, the loading sign that changes its shape, and above all the shield on Home. That one asked the
phone for a new picture for as long as Home was open and DNS was on, even with Android's "Remove animations". It is the only movement in the app without an end, so it is where the battery went.
**Verified.** Tests of the speed (reduced, Android's own, back again) and an animation that is done in one step; mutation check. On the JVM with a real activity: an animation of half a second is at its end at once, **no** redrawing in 60 frames without a touch, two pictures a second apart are identical, switched off again everything moves without a restart, also after going to the background and in a new activity; Android's own setting still counts.
**Not verified:** how much battery it saves (needs a phone); before Android 14 the sliding between two activities stays, because an app can't switch it off beforehand there.
**Size.** See "Docs: Slice F1 done".

**What to test on your phone**
Section AF of `docs/phone-test.md`, 4 to 6.

---

## 2026-12-31 — Return gently from the end of a list (Slice F1)

**What.** After a fast swipe into the end, a list stretches as much as before but takes about half a second to ease back instead of a quarter. It is the same on every Android version (before Android 12 there was only a glow).
**Why.** Owner: it "comes back instantly". Android's own stretch hangs on a very stiff spring that no app can adjust; Compose lets an app bring its own effect, which is what `GentleOverscroll.kt` does, with Android's formula for the size.
**Verified.** Nine tests first: it returns to exactly 0, never swings to the other side, stays small however fast the swipe, a finger can catch it, the list underneath gets its swipe exactly once. Mutation checks: Android's spring, and a return that ignores the finger, failed a test each. **Not verified:** how it feels; that is a matter of taste and one number (`STIFFNESS`).
**Size.** See "Docs: Slice F1 done".

**What to test on your phone**
Section AF of `docs/phone-test.md`, 1 and 2.

---

## 2026-12-31 — Fix lists jumping when the tab bar goes (Slice F1)

**What.** A fast swipe to the end of a tab no longer ends with the whole list falling down a little a moment later.
**Why.** A fault of ours in every tab, part of what the owner saw. The tab bar slides away while you scroll down, and the list keeps room for it below its last row. The bar's **picture** left smoothly, but its **room** vanished in a single step when the slide was over. A slow swipe arrives after that, a fast one before it. Now the room simply stays: it is needed again as soon as the bar comes back.
Messages at the bottom of a tab therefore stay where they are, too.
**Verified.** Reproduced first, frame by frame: at rest for 350 ms, then 100 dp in one frame. With the fix: not a pixel in 120 frames. Two tests, one mutation check. **Not verified:** Android.
**Size.** See "Docs: Slice F1 done".

**What to test on your phone**
Section AF of `docs/phone-test.md`, 1 and 3.

---

## 2026-12-30 — Docs: Slice C6.1 done

**What.** Handoff with the prompt for the next session, AdGuard plan §0.17, the slice's plan (what came out differently), `docs/API.md`, PROJECT.md, inventory, screens design, and three rules in CLAUDE.md. The app covers 79 of the 94 website operations a free plan can use (74 before). Next: the log as a file, and API keys.
**Verified.** Gate from a clean build, in two parts: **1,968 tests per flavor**, none failed (1,924 before); lint no new issues; both release APKs build; the instrumented tests compile. The session's tokens are refused (401), the account compared equal.
**Not verified:** the pages on Android, neither emulator (owner: only when asked) nor phone; TalkBack.
**Size.** foss release APK 5,372,113 → 5,401,257 bytes (+29,144; clean build).

**What to test on your phone**
Section AE of `docs/phone-test.md`.

---

## 2026-12-30 — Fix the independent review's findings about account settings (Slice C6.1)

**What.** (1) Going back while the app still looks whether a change deletes something ends that look, and an open question goes with its page. Before, the question would have opened on the next visit, perhaps days later, and its button deletes. A change that was sent already goes on. (2) A number tapped on Home or in Stats asks again what AdGuard keeps; before, Logs and Stats went on with the
retention from before a change. (3) From a number in Stats to Logs, from there to the account page and back: Back leads to Stats again. (4) Three texts said "statistics go on", which isn't true while logging is off. (5) A time zone shows a circle while the app looks first, and a refresh that failed says so.
**Why.** A separate reviewer read the finished slice (owner's request). (1) and (3) were found by walking the way back, (2) also by my own second reading. The reviewer found no way to delete anything without a question.
**Verified.** Three tests that failed first, one that keeps (1) from going too far, and a mutation check of it. (3) and the texts have no test: read again by hand.
**Size.** See "Docs: Slice C6.1 done".

**What to test on your phone**
Section AE of `docs/phone-test.md`, 6 and 13.

---

## 2026-12-30 — Add AdGuard's log and statistics settings (Slice C6.1)

**What.** The AdGuard account page has the website's "Logs and Statistics": log DNS requests or not, how long the log and the statistics are kept, the time zone, and the reports by e-mail. The clearing buttons stand below under "Actions", as on the website. The time zones have a page of their own with a search and the phone's own on top; the pause schedule of Parental control leads there too, for it
goes by that clock. With an API key one row opens the website.
**Why.** It decides what AdGuard keeps about you, and until now only the website could change it. Better than there: the app says that switching the log off stops the statistics too, and that the log retention "None" doesn't; it judges by what AdGuard has at that moment whether a change deletes something, and only then asks. There is no *Undo*, because nothing brings the requests back.
A time zone moves the pauses of Parental control. If one ends by it, the blocked category "Software" can cut the app off from AdGuard: then the app asks first, as everywhere else. The plan had missed that; reading the code against it before building found it.
The page's logic is `AdGuardAccountSettingsViewModel.kt`. It never believes AdGuard's answer to a change, but reads the settings again; if that fails too, it shows neither the old nor the new value.
**Verified.** 18 tests of the page's logic with a pretend AdGuard; seven mutation checks (judging by what is shown, believing the 200, an old read arriving late, the pauses not looked at, another account's answer, and others) failed eight tests. **Live**, the app's own code on the throwaway account: every setting changed and put back, a longer retention without and a shorter one with a question, an unknown time zone
reported as failed; compared equal afterwards, token refused (401). Pages and dialogs drawn on the JVM and looked at: light, dark, 200 % font, API key, no connection. **Not verified:** on Android, neither emulator (owner: only when asked) nor phone; TalkBack; the question about the pause live (its parts are).
**Size.** See "Docs: Slice C6.1 done".

**What to test on your phone**
Section AE of `docs/phone-test.md`.

---

## 2026-12-30 — Add changing AdGuard account settings (calls)

**What.** The calls behind the website's account settings: log requests or not, both retentions, time zone, reports by e-mail, and the list of time zones. The protection switch on Home, which has used the same call since 2026-12-24, goes through them now. No screen uses the new ones yet.
**Why.** Slice C6.1, Task 2 (plan `docs/superpowers/plans/2026-12-30-adguard-account-settings.md`). AdGuard says 200 to a change it doesn't understand and does nothing: the time zone sent in the form it is read in, for example. So each change sends exactly one field with a value, and `AdGuardAccountChange.isIn` tells from a fresh read whether it happened.
**Verified.** Against a local server: the exact request of each change, refusals with and without a reason, no connection. Mutation checks: the time zone in its read form, and a change believed without looking, failed two tests.
**Size.** See "Docs: Slice C6.1 done".

**What to test on your phone**
Nothing yet.

---

## 2026-12-30 — Say what AdGuard keeps on Logs, Stats and Home (Slice C6.1)

**What.** When the account logs nothing, or keeps its log or statistics only briefly, the pages say so above what they show, with a button *Change* that leads to the account page; Back leads to the page again. The period menus of Stats, Home and Logs offer only periods AdGuard keeps, as on the website. On Stats and Home a period that is too long becomes the longest one kept; Logs says that it goes back less far. The pause schedule of Parental control says whose clock it goes by.
**Why.** A fix. These settings belong to the account and could only be changed on the website, and the app had been tried only with an account that keeps everything. With the log retention "None", Logs promised requests "a few seconds after a device uses this server"; they never came. With the statistics retention "None", Stats showed one hour under "Last 90 days". With logging off, nothing said
that the numbers were old: that switch stops the statistics too, which the website doesn't mention.
All of it is decided in `domain/adguard/AdGuardKeeping.kt`, plain functions without Android. The three pages ask AdGuard beside their first read and with every refresh; no page waits for the answer, and without one everything is as before (an API key can't see these settings).
**Verified.** Tests first; three mutation checks (retention "None" not counted as "logs nothing", the notice only without numbers, no shorter period on Home) failed six tests. **Not verified:** on Android, neither emulator (owner: only when asked) nor phone; TalkBack.
**Size.** See "Docs: Slice C6.1 done".

**What to test on your phone**
Section AE of `docs/phone-test.md`.

---

## 2026-12-30 — Docs: twenty-second plan review; plan for the account's settings

**What.** No code changed. The owner asked how far AdGuard is from the website, what is missing and whether the plan is right. New: a plan for the next slice, `docs/superpowers/plans/2026-12-30-adguard-account-settings.md` (what AdGuard keeps and for how long, time zone, e-mail reports; the log as a file; API keys), in three parts; the facts behind it in
`docs/API.md` §3.9 "Account settings, measured"; the review in the AdGuard plan §0.17 (KK1–KK9). The count is corrected: 74 of the 94 website operations a free plan can use, not of 92. Handoff, inventory, screens design and one rule in CLAUDE.md follow.
**Why.** Measuring first paid off again. Keeping the log for a shorter time deletes the rest at once, and nothing brings it back, so an *Undo* would have been a false promise. And three pages that are built say something wrong when these settings were changed on the website: the Logs tab promises requests that are never logged, for example. They had only been
tried with an account that keeps everything. Correcting them is the plan's first task.
**Verified.** Live, on a server and a device made for it, with real DNS answers: each setting changed, its effect read in both APIs, and put back. The website's account pages read signed in, no write sent. Spec v1.17.4 and the website's 128 operations unchanged. CI is green on `4e61d09`. The test server is deleted; settings, servers, devices and keys compared equal; the token is refused (401).
The retention test deleted the throwaway account's log and statistics up to that night. **Not verified:** the gate wasn't run (only documents changed; owner: not yet); how long a very big log takes to download, and how long its link lives.
**Size.** Unchanged.

**What to test on your phone**
Nothing new.

---

## 2026-12-29 — Clear AdGuard logs and statistics, remove all devices (Slice 8b.4b)

**What.** *Clear logs* and *Clear statistics* on three pages: for a server (Settings → Server actions), a device (its page, below *Actions*) and the whole account (AdGuard DNS account). The Logs tab has *Clear logs* at the end of its Filters sheet, for the server it shows. Server actions also has *Remove all devices*. Each asks first and names whose data goes. With an API key
the account's log can be cleared here; the rest leads to the website.
**Why.** The website has all of these, and nothing of it can be undone, so the questions say what the website leaves out or gets wrong. AdGuard keeps the statistics of the current hour, although it says "done". *Remove all devices* takes the devices of this server only, not "of your account". And removed devices stay online **without any filtering and without an error**: the
question says so, and names this phone in red if it is one of them. A device added since the question isn't removed unnamed.
One small ViewModel (`AdGuardClearViewModel`) with its question serves all four pages; a page only says what and whose.
**Verified.** Gate from a clean build: **1,924 tests per flavor**, none failed (1,902 before); lint no new issues; both release APKs build; the instrumented tests compile. New tests for the calls, the questions, lost answers, two taps, another server chosen meanwhile, API keys; four mutation checks fail as they should (an unnamed device removed, AdGuard's answer believed, an API key allowed everything, a late answer shown elsewhere). **Live**, the app's own code on a server made for it with three
devices: a device's log, a server's log and statistics, all devices removed, the other server's two devices still there and filtered. The pages and questions were rendered on the JVM (light, dark, 200 % font, API key) and looked at. Account compared equal afterwards, token refused (401). My own review of the diff found three faults, all fixed (plan, "Built").
**Not verified:** on Android, neither emulator (owner: only when asked) nor phone; TalkBack; devices with a dedicated IPv4 address (paid plans).
**Size.** foss release APK 5,340,593 → 5,372,113 bytes (+31,520; clean build).

**What to test on your phone**
Section AD of `docs/phone-test.md`.

---

## 2026-12-29 — Docs: Slice 8b.4a done

**What.** Handoff with the prompt for the next session, AdGuard plan §0.17, the slice's plan (what came out differently), `docs/API.md`, PROJECT.md, inventory, screens design, one rule in CLAUDE.md about *Undo*, and section AC of `docs/phone-test.md` with 14 checks. The app covers 68 of the 92 website operations a free plan can use.
**Verified.** Gate from a clean build, in two parts because one ran out of memory (handoff §1, Gate): **1,902 tests per flavor**, none failed (1,835 before); lint no new issues; both release APKs build; the instrumented tests compile. The session's token is refused (401), the test servers are deleted, the account compared equal.
**Not verified:** the page on Android, neither emulator (owner: only when asked) nor phone; TalkBack; Android's file picker with this page; a file exported on the website and imported here by hand (the format is the same: the app's export is AdGuard's own file).
**Size.** foss release APK 5,302,465 → 5,340,593 bytes (+38,128; clean build).

**What to test on your phone**
Section AC of `docs/phone-test.md`.

---

## 2026-12-29 — Fix the independent review's findings about server actions (Slice 8b.4a)

**What.** (1) *Undo* that brings an own blocklist back adds the exception for AdGuard's address when that was ticked; before, the tick was ignored. (2) *Undo* never replaces a later change, also when the app couldn't read the server right after the import or reset; before, it then skipped the comparison. (3) *Undo* that can't look at the server first changes nothing,
instead of skipping the question about a lockout. (4) The reset question no longer promises more than it can: *Undo* is for right afterwards, an export for later. (5) An import that switches "Connect devices automatically" off says what that means for links not used yet, as the reset does.
**Why.** A separate reviewer read the finished slice (owner's request). (1) was the same kind of mistake as in 8b.2: two right parts, the question and *Undo*, met wrongly. Two of its seven findings were not taken over: AdGuard keeps blocklists that are switched off, so they do count as a difference (measured the same day); and an import that takes the exception away
asks only while an own blocklist or the category "Software" makes it matter, for whatever switches one of those on later asks by itself.
**Verified.** Five tests that failed first; mutation checks of the new comparison, both halves, fail.
**Size.** See "Docs: Slice 8b.4a done".

**What to test on your phone**
Section AC of `docs/phone-test.md`, 5 to 7.

---

## 2026-12-29 — Add AdGuard server actions

**What.** Settings → **Server actions**, the last row of the server group: *Export settings* saves everything the server is set to as a file, *Import settings* puts such a file in force, *Reset settings* goes back to a new server's. Before an import a question says what would change ("Switched off: Parental control", "User rules: 3 instead of 12") and what is left out; before a
reset it says what goes. Both can be undone: in the message, and with a row that stays as long as it is possible. With an API key the row opens the website.
**Why.** Slice 8b.4a, Task 4 (owner, SA1–SA4: yes). The website has the same three, but imports as soon as a file is chosen, without a question, and can't undo. Files are AdGuard's own: one exported here works on the website, and the other way round. A page of its own, and not rows on the Settings tab: what clears and removes comes there next (C4b).
**Verified.** The app's own code against AdGuard, on a server made for it: export, its own file back ("has these settings already"), a file with only rules, a list, a service and three things AdGuard doesn't know, a file that would freeze the server, one that locks the app out (asked, *Cancel*, nothing sent), 101 rules (refused, nothing changed), *Undo* of
import and reset, each time back to exactly the same settings; DNS answers followed the import. Account compared equal afterwards. The page and its questions were rendered on the JVM: light, dark, 200 % font. **Not verified:** on Android, the emulator included (owner: only when asked); TalkBack; Android's file picker with this page.
**Size.** See the entry above, "Docs: Slice 8b.4a done".

**What to test on your phone**
Section AC of `docs/phone-test.md`.

---

## 2026-12-29 — Add AdGuard server actions (logic of the page)

**What.** What *Export settings*, *Import settings*, *Reset settings* and *Undo* do, step by step, in `AdGuardServerActionsViewModel.kt`. The screen comes with the next entry.
**Why.** Slice 8b.4a, Task 3. Replacing all settings of a server at once is the biggest change the app can make, so it never trusts a single answer: it reads the server again right before writing (did the website change it since the question?), writes, and reads once more; only that last read says what happened. What was read first is the way back: *Undo* puts
it in place, unless someone has changed the server since. The page shares one lock with all other pages, so none of them writes in between.
**Verified.** 30 tests against a pretend AdGuard that remembers what it was sent: files that can't be used, refusals, lost answers, a server or account switched while something runs, two taps at once. Mutation checks: no comparison before writing failed three tests; believing AdGuard's 200, forgetting the exception for an own blocklist, and showing an
answer on another server failed one each. For the last one the test was missing at first: a question about resetting one server could have opened over another.
**Size.** Measured after the last task.

**What to test on your phone**
Nothing yet.

---

## 2026-12-29 — Add checking an AdGuard settings file (logic)

**What.** Before a settings file may be sent, the app now can say whether it is one, what it would change, what AdGuard wouldn't take, and whether it could lock this phone or the app out (`AdGuardSettingsFiles.kt`, `AdGuardImportRisk.kt`). No screen uses it yet.
**Why.** Slice 8b.4a, Task 2. AdGuard's import reads a missing switch as "off": a file with nothing but rules in it would switch protection off, without an error. So the file is laid over the server's settings of that moment, and only the complete result is sent. A blocklist of another account would make AdGuard refuse the whole file, and an unknown
category would switch all categories off: both are left out and counted. An AS number that would freeze the server (known from Access) is found.
The file is read into the same `AdGuardServerSettingsSnapshot` as every other answer about a server, so the existing questions about a lockout work on it unchanged. The rule that keeps AdGuard's address open is now one function, `keepAdGuardOpenRule`, used here and by Blocklists.
**Verified.** 23 tests, with AdGuard's own export of 2026-12-29 as the example. Mutation checks: sending the file as it came failed three tests, keeping unknown categories one, counting sleeping rules as known one.
**Size.** Measured after the last task.

**What to test on your phone**
Nothing yet.

---

## 2026-12-29 — Add AdGuard settings export, import and reset (calls)

**What.** The three calls behind the website's *Export settings*, *Import settings* and *Reset settings*, in `AdGuardSettingsFileCalls.kt`. No screen uses them yet.
**Why.** Slice 8b.4a, Task 1 (plan `docs/superpowers/plans/2026-12-29-adguard-server-actions.md`). AdGuard's answer to an export is not the file but a link to it. That link needs no sign-in: whoever has it can read the server's rules. So the app opens it at once, forgets it, never prints it, and opens it only when it is exactly the
address AdGuard uses: an odd answer can't send the app somewhere else.
**Verified.** Against a local server, through the same client the app builds for an account: the exact requests, the file's form, no sign-in sent with the link, refusals with and without a reason, no connection. Mutation check: a link that only *contains* the right address was opened, and `a link that isn't exactly AdGuard's is never opened` failed. **Not verified:**
the app's own code against AdGuard (Task 5).
**Size.** Measured after the last task.

**What to test on your phone**
Nothing yet.

---

## 2026-12-29 — Docs: twenty-first plan review; plan for the server's actions

**What.** No code changed. The owner asked how far AdGuard is from the website and whether the plan is right. New: a plan for the next slice, `docs/superpowers/plans/2026-12-29-adguard-server-actions.md` (save a server's settings as a file, put them back, reset); the facts behind it in `docs/API.md` §3.5 "Server actions, measured"; the review with its count in the AdGuard plan §0.17 (JJ1–JJ8); the order there is
C4a, C4b, C6 now, with linked IP and DDNS in a row of their own. Handoff, inventory, screens design and one rule in CLAUDE.md follow. The emulator is used only when the owner asks.
**Why.** The plan warned that an imported file could lock the app out. Measuring showed something worse: AdGuard switches **off** whatever switch the file doesn't mention. An almost empty file is accepted without an error and leaves the server without any protection. Built as the website does it, our import would have done that too.
**Verified.** Live, on a server and two devices made for it, with real DNS answers beside AdGuard's own: some fifty imports of whole, partial and broken files, reset, the way back, the clear actions; the website's dialogs read signed in, every write aborted. Spec v1.17.4 and the website's 128 operations unchanged. CI is green on `99d7ca1`. The test server is deleted and the account compared equal.
**Not verified:** the gate wasn't run (only documents changed; owner: not yet). *Remove all devices* wasn't tried: the website says it empties the whole account, and the owner's own device is in it.
**Size.** Unchanged.

**What to test on your phone**
Nothing new.

---

## 2026-12-28 — Docs: Slice 8b.2 done; the server's actions are next

**What.** Handoff with the prompt for the next session, AdGuard plan §0.17, the 8b.2 plan (what came out differently), PROJECT.md, inventory, screens design, two rules and two facts in CLAUDE.md, `docs/emulator.md`, and section AB of `docs/phone-test.md` with 14 checks. The template test `useAppContext` expects the right id now.
**Verified.** Gate from a clean build: passed, **1,835 tests per flavor**, none failed (1,748 before); lint no new issues; both release APKs build. **The instrumented tests ran on Android for the first time** (Android 11 emulator, debug build): 48 of 49 passed, the 9 new ones among them; the failing one was the template test corrected here. **Live**, a throwaway server filtering with own lists only: a small list blocked its site in 8 of 8 DNS answers, one over the rule limit, stored as "on", in 0 of 8, and `api.adguard-dns.io` stayed open. Account compared equal, token refused (401) before its copy was deleted.
**Not verified:** the new pages in the running app, on the emulator or a phone (the owner tests them on the phone); the corrected template test wasn't run again; a list behind a real login; AdGuard's report form with the app's fields.
**Size.** foss release APK 5,242,453 → 5,302,465 bytes (+60,012; clean build).

**What to test on your phone**
Section AB of `docs/phone-test.md`.

---

## 2026-12-28 — Fix the independent review's findings about custom blocklists (Slice 8b.2)

**What.** (1) With the rule `@@||adguard-dns.io^` there but **switched off**, "Keep AdGuard's address open" failed every time with "This changed on the website…", so only the unsafe way was left. Now that rule is switched on again. (2) If the connection breaks right after a list was added, the page reads itself again; before, the message said "added" and the list wasn't there. (3) The question stays open while the page can't take a change, instead of closing without a word. (4) Leaving the page ends an open "Add" form, and the password in it; turning the phone doesn't.
**Why.** A separate reviewer (owner's request) found (1) to (3); (4) came from reading it once more.
**How (for a beginner).** (1) is the classic gap between two right parts: the rule that adds a line refuses one that exists already, switched off or not, and the check "is it in force?" says no to one that is switched off. Each was tested; the case where both are true wasn't.
**Verified.** 2 new tests that failed before the fix; 9 instrumented tests of the page and its dialogs. **Reviewed and left as it is:** the question before *Remove* says "every server that uses it" and not how many (the website says neither, and the number would cost a request); rows show no progress while saving (they never did).
**Size.** measured after the slice.

**What to test on your phone**
Section AB of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-28 — AdGuard Logs: Report blocking issue (Slice 8b.2, Task 6)

**What.** The details of a request that one of AdGuard's blocklists blocked, or its search for lookalike names, have the website's row **Report blocking issue**. It opens AdGuard's form in the browser, filled in with the site, the rule, the list and which of AdGuard's lists you use.
**Why.** The last link of the website's log page that the app didn't have (found as Q7: a link calls no operation, so the table of operations couldn't show it).
**How (for a beginner).** The address is built with OkHttp's `HttpUrl`, piece by piece. A rule can hold `&`, `=` or `#`, which mean something in an address; glued together as text, half the rule would be lost. The website also passes on the names and addresses of your **own** lists without a word. The app leaves them out: such an address can be as good as a password.
**Verified.** 5 new tests against the website's own code of today; two mutations, both caught (an own list reported; a request that wasn't blocked). **Not verified:** gate and emulator (last entry of the slice); the form itself was not sent; on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section AB of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-28 — AdGuard: a blocklist's details; edit, remove and update your own (Slice 8b.2, Tasks 5 and 6)

**What.** (1) A tap on a blocklist opens its details: description, rules, when it was updated, homepage and source. On *Manage blocklists* the "i" beside the box does the same. The switch keeps its own place, as in Settings. (2) For your own lists the sheet has **Edit** (name and description) and **Remove**, which says that every server loses the list. (3) **Update all** below them; AdGuard allows it once an hour, and the app says so.
**Why.** What the website puts on every row as small links and icons. Homepage and source of AdGuard's own lists had been missing since the page was built.
**How (for a beginner).** (1) Only what changed is sent. AdGuard keeps a field that is left out, so a description somebody changed on the website meanwhile survives when you only correct the name here. (2) A list that is gone already counts as removed: that is what was asked for. (3) Three kinds of requests can run side by side, so each has its own `Job`; with one shared `Job`, closing the "Add" dialog would have cancelled a running update, and the row would have said "Updating…" for ever.
**Verified.** 12 new tests; four mutations, all caught ("too soon" shown as done, a request that changes nothing, a missing answer taken for a yes, a removed list shown as unknown). **Not verified:** gate, live and emulator (last entry of the slice); on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section AB of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-28 — AdGuard: add a blocklist of your own (Slice 8b.2, Task 4)

**What.** Settings → Blocklists → **Add custom blocklist**: name, address, description and, if the list needs it, user name and password. **Next** shows what AdGuard found there, **Back** returns to the fields, **Add** adds it, switched off as on the website. The page then follows the list until AdGuard has checked it. Above the lists stands "Rules: 5 of 100", and which lists don't fit. With an API key the row opens the website.
**Why.** The website's page, 1:1, with two things it lacks: how much room the plan still has is said **before** a list is added, and a list that can't be used names its reason at the place where it can be changed.
**How (for a beginner).** (1) The list's password lives in one object, the open form, and nowhere else. The form is no `data class`, because Kotlin gives those a `toString()` that prints every field, into a log or a crash report too. Closing the form forgets everything. (2) No answer isn't "no": if the connection breaks after *Add*, the app looks whether the list is there before it says that it failed. (3) A typo in the path gets the same answer from AdGuard as a wrong password, so the message names both. (4) The follow-up asks at most five times, and only while the page is on screen: a `LaunchedEffect` is cancelled when its composable goes.
**Verified.** 27 new tests with AdGuard's own answers (exact bodies, every refusal, no secret in any printed text); five mutations, all caught (login in the address let through; form or login kept; an unusable list added; the unclear answer taken for a no). **Not verified:** gate, live and emulator (last entry of the slice); on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section AB of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-28 — AdGuard: a question before the rule goes that keeps AdGuard reachable (Slice 8b.2, Task 3; CB2)

**What.** Deleting, switching off or changing the last user rule that keeps AdGuard's own address open now asks first; so do an import or the editor that would drop it, "Remove rule" and *Undo* in Logs, and User rules going off, on their page or in Settings.
**Why.** That rule is what keeps the blocked category "Software", and since Task 2 a blocklist of your own, from cutting the app off. Taking it away switches nothing on and has the same effect: the gap that 8b.1 left open.
**How (for a beginner).** The plan first wanted to read the server before asking, to say "cuts off" or "may cut off". That would have made about ten taps on two pages wait for the network. But nobody writes this rule for any other reason, so the question can simply come every time: it is rare, and always true. The check stayed a pure function, and the old answer "yes or no" became "which question, or none".
**Verified.** 5 new tests and the older ones about lockouts, which now name the question they expect; three mutations, all caught. **Not verified:** gate and emulator (last entry of the slice); on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section AB of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-28 — AdGuard: a question before a blocklist of your own goes on (Slice 8b.2, Task 2; CB1)

**What.** Switching on one of the account's own blocklists asks first, because nobody can see everything in it: if it blocks AdGuard's own address, the app couldn't switch it off again. The question offers what settles it: **Keep AdGuard's address open** (ticked from the start) adds the user rule `@@||adguard-dns.io^`, and the question never comes again. It comes in all four ways a list goes on: its own switch, the Blocklists page's switch, the same switch in Settings, and *Undo* there. While User rules are off the rule wouldn't help; then the question says so.
**Why.** Measured with real DNS requests: a list with that address cuts the app off after about 25 seconds, and the exception beats the list, `$important` included.
**How (for a beginner).** Two writes that belong together: first the rule, and only when AdGuard's own answer shows that it is there, the list. The other way round there would be half a minute in which the app may already be locked out; and a rule that can't be added (the limit is reached) leaves the list off, with the reason. The exception is a checkbox and not a third button: two buttons are what every other question here has, and the safe choice is the one already made.
**Verified.** 19 new tests (rule refused, *Cancel*, another server chosen meanwhile, offline, rules that can't be read); five mutations, all caught (list switched on although the rule failed; the switch in Settings or on the page past the question; an exception that is asleep or switched off counted). **Not verified:** gate, live and emulator (last entry of the slice); on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section AB of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-28 — AdGuard: custom blocklists on the Blocklists page, and only lists that work count (Slice 8b.2, Task 1)

**What.** Settings → Blocklists shows the account's own lists below AdGuard's, each with its switch for this server, also with an API key. A list that doesn't work says why (over the plan's rule limit, still being checked, can't be updated, broken, too large). **Fix:** Home, the device page and Settings no longer count a list that does nothing as protection; while nobody knows whether the only list works they promise nothing. *Check a domain* now leads to this page for an own list too, no longer to the website. Adding a list still opens the website (Task 4).
**Why.** AdGuard lets you switch on a list that is over the limit, says that it is on, and uses none of its rules. A server with only such a list let every advert through, and the app called the phone protected.
**How (for a beginner).** (1) The answer to "does this server filter anything?" was yes or no; it has a third value now, `null`, for "nobody knows". Kotlin makes every place that reads a `Boolean?` say what it does with `null`, so none could be forgotten. (2) The second question costs a request (8 KB), so `allServers` asks it only when a server really uses an own list. (3) The website leaves these lists out of its counter while Settings counts them; the app counts them in both places, but not the rules of a list that does nothing.
**Verified.** 16 new tests with AdGuard's own answers of 2026-12-27; six mutations, all caught (over the limit counted as working; unknown shown as "protected" on Home, for a server and on the device page; the extra request sent every time; a deleted list without its message). **Not verified:** gate, live and emulator (last entry of the slice); on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section AB of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-28 — Fix: say when the chosen device isn't switched on (Slice 8b.2, Task 0)

**What.** The page of an AdGuard device said "This phone uses this device." with a tick, and the NextDNS card "This phone uses this profile.", also while Private DNS was off. Now they say "Chosen for this phone, but not switched on. The switch is on Home.", with **Open Home**; Back leads back to the page. In dashboard-only mode, where the app can't know, only "Chosen for this phone."
**Why.** Found on the first run on Android: the tick promised a filter that wasn't there.
**How (for a beginner).** "Chosen" and "in use" are two facts from two places: the first is saved by the app, the second belongs to Android. The page knew only the first. Home already reads the second, so that value is handed on (a parameter called `privateDnsOn`) instead of being read a second time somewhere else.
**Verified.** 5 new tests; two mutations, both caught ("not on" shown as "uses"). **Not verified:** gate and emulator (last entry of the slice); on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section AB of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-28 — Docs: the app's first run on Android; custom blocklists plan revised

**What.** No code changed. (1) `docs/emulator.md`: how a cloud session runs the app on real Android without a phone, and what that can't show. (2) The plan for custom blocklists (C2) revised: a new first task, eight tasks instead of six, one question simpler. (3) The order (AdGuard plan §0.17, HH1–HH4): every slice now ends with a run on the emulator. (4) New facts in `docs/API.md` §3.5 and §3.9; phone test, CLAUDE.md, PROJECT.md, handoff.
**Why.** The owner asked for a critical look before the next step. The biggest open risk was that the app had never run on Android, and the docs said that no emulator was possible here. Nobody had tried.
**How (for a beginner).** An emulator is a phone made of software. Usually the computer's processor helps it (KVM); without that help it calculates every step itself, which is slow but works. **Found within minutes:** with Private DNS off, a device's page says "This phone uses this device" though nothing is filtered. The unit tests couldn't see it, because in them Android's setting is a stand-in that does what the test says. It gets fixed first in the next slice.
**Verified.** Android 11, the signed release APK of CI (`22358a9`), throwaway account: first run, sign-in, Home, Stats, Logs, Settings, sideways, dark, 200 % font, closed and opened again, Private DNS on, off and on again (read from Android's own setting), logout; no crash. The newest build (`99bdcb5`) installs and starts. CI green on it (run 52193140682). Live: small lists added five times, edited and deleted; account compared equal, token refused (401) before its copy was deleted.
**Not verified:** gate and build (not run, owner; documents only); real name resolution over DNS-over-TLS, Shizuku, the tile, NextDNS, a restart, a real phone; the instrumented tests on the emulator.
**Size.** unchanged.

**What to test on your phone**
The short run of `docs/phone-test.md`; its first five minutes passed on the emulator.

---

## 2026-12-28 — Docs: Slice 8b.3 done; custom blocklists are next

**What.** Handoff with the prompt for the next session, AdGuard plan §0.17, the 8b.3 plan (what came out differently), PROJECT.md, two rules in CLAUDE.md (measure how long an answer takes; walk every way there and back). Section AA of `docs/phone-test.md` with 14 checks came with the entry below.
**Verified.** Gate from a clean build: passed, **1,748 tests per flavor**, none failed (1,687 before); lint no new issues; both release APKs build, and R8 keeps the new JSON class; the instrumented tests compile. The 9 tests of the new screen passed on the computer with Robolectric.
**Not verified:** on a phone, as everything so far.
**Size.** foss release APK 5,195,645 → 5,242,453 bytes (+46,808; clean build).

**What to test on your phone**
The first five minutes at the top of `docs/phone-test.md`, then section AA.

---

## 2026-12-27 — Fix the independent review's findings about Check a domain (Slice 8b.3)

**What.** (1) "Protection is off" leads to the switches on Home; Back from there now returns to the check, before it closed the app. (2) For a site that one of your **own** blocklists blocks, the row opens AdGuard's website: the app's Blocklists page doesn't show those lists yet, so it led to a page without the list it had just named. (3) When the sign-in ends while the page is open, the name and its answer go too. (4) A device opened from Home after a detour leads back to Devices again and not to the check. (5) If a protection switch couldn't be read, "nothing blocks it" now says so. (6) An answer that has come no longer waits for the Access settings.
**Why.** A separate reviewer (owner's request) looked for what the author doesn't see. No test had shown any of the six.
**How (for a beginner).** (1) and (2) are of one kind: the row was right, but nobody had walked the whole way there and back. On Android the first tab is where Back leaves the app, so a way that ends there needs its own rule.
**Verified.** 5 new tests, five mutations, all caught. (1) has no test of its own (it is in the activity), it was checked by reading. The reviewer's open question was measured: with the **account's** switch off AdGuard's check says "nothing" too, so "protection is off" is right for all three switches; the switch was put back and read again.
**Left as it is:** whether TalkBack reads the answer aloud when it appears can only be tried on a phone (AA, 12). **Not verified:** gate (last entry of the slice); on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section AA of `docs/phone-test.md`.

---

## 2026-12-27 — AdGuard: Check a domain (Slice 8b.3, Task 3)

**What.** User rules → **Check a domain**, beside the rule counter as on the website: choose a device (this phone's is chosen already), type or paste a domain, **Check**. The answer says whether it is blocked and names the list, service or category (the website says only "Filter rule"); a row below leads to the page where that is set, and Back from there leads back to the check. It also says when nothing is blocked only because protection is off, with the way to the switch, and when Access settings refuse the domain. With an API key the row opens the website and says why.
**Why.** "Why doesn't this site open?" is what people ask most about a DNS filter. Until now the answer meant opening the site and searching the log.
**How (for a beginner).** (1) An answer belongs to one name and one device. The check runs in one `Job`; typing another letter cancels it and takes the old answer away, so an answer can never stand beside another name. (2) Back normally leads to a fixed page. `SettingsDetour` remembers that the check sent you somewhere else; it is a small class of its own because `SettingsViewModel` can't be built in a test. (3) If the answer comes in below the screen (large font, phone held sideways), the page moves to it.
**Found by the live check:** for a domain that Access refuses AdGuard gives up only after **30 seconds**, but the app stops waiting after 15 and said "offline". No unit test could know that, for each had assumed a quick answer. Now the app looks at the Access settings itself when no answer has come after 3 seconds. The same for a server that refuses every client: there AdGuard's own check is refused too, and the app says so.
**Verified.** 31 new tests and 9 for the screen (the gate only compiles those; they passed on the computer with Robolectric); 13 mutations, all caught in the end: one survived because its test tapped twice before the first request had started, and was made stricter. Screens drawn on the computer: light, dark, 320 dp with 200 % font. **Live** through the app's own code: last entry of the slice. **Not verified:** gate (last entry of the slice); on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section AA of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-27 — AdGuard: checking a domain, the logic (Slice 8b.3, Task 2)

**What.** Nothing to see yet. The app can ask AdGuard what a server does with a name for one device, and knows what the answer means: blocked or not and by what, "protection is off", or "Access settings refuse it"; and which page of the app that is set on.
**Why.** The website's *Check a domain* is the only place that answers "is this site blocked, and by what?" without opening the site and searching the log.
**How (for a beginner).** Three answers of AdGuard can't be taken as they come. "Nothing blocks it" is also what it says while protection is off, so the app then looks at the switches. For a name that Access refuses it answers with a plain server error, so the app looks whether the name is on that list. And to a name with a space in front it says "nothing blocks it", so the app cleans what was typed before it asks. A status the app doesn't know is an error and never "not blocked".
**Verified.** 22 new tests with AdGuard's own answers of 2026-12-27; seven mutations, all caught (unknown status as "not blocked", every server error as "refused by Access", no trimming, …). **Not verified:** gate (last entry of the slice).
**Size.** measured after the slice.

**What to test on your phone**
Nothing of its own.

---

## 2026-12-27 — Fix: the rule counter also counts custom blocklists (Slice 8b.3, Task 1)

**What.** The note under "Rules added: 6 of 100" on User rules now says that the rules of your other servers **and of your custom blocklists** count too. It also shows with a single server, as soon as AdGuard counts more than the rules on the page.
**Why.** AdGuard has one limit for both. With two rules on the page and "6 of 100" above them, the old note named only the other servers, and with one server there was no note at all.
**How (for a beginner).** The page has two numbers from two places: the rules it lists, and AdGuard's own count. When they differ the app doesn't have to know why, only that something else counts too. The message "Rule limit exceeded" stays as it was: the Access page uses it too, and there blocklists don't count.
**Verified.** 3 new tests; mutation (`>=` instead of `>`) failed `a count of only this server's rules needs no note`. **Not verified:** gate (last entry of the slice); on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section AA of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-27 — Docs: nineteenth review of the plan; Check a domain before custom blocklists, both planned

**What.** No code changed. (1) Two plans: `2026-12-27-adguard-check-domain.md` (8b.3, next) and `2026-12-27-adguard-custom-blocklists.md` (8b.2, after it); they wait for the owner's answers CD1–CD2 and CB1–CB3. (2) The nineteenth review in the AdGuard plan (§0.17, GG1–GG9): the two slices change places, a dry run of the release workflow and the open tasks of the roadmap
stand in the order now. (3) `docs/phone-test.md` starts with five minutes that need no Shizuku. (4) New facts in `docs/API.md` §3.5; inventory, screens design §7.7 and §7.8, one rule in CLAUDE.md, PROJECT.md, roadmap, handoff with the prompt for the next session.
**Why.** The owner asked for a critical look before the next step. Custom blocklists came next, but on a free plan they may hold 100 rules together with the user rules, and most lists people know have thousands. *Check a domain* helps everybody and can break nothing. And the release workflow, on which the release day depends, had never run once.
**How (for a beginner).** "On" and "works" are two things. AdGuard lets you switch on a list that is too big, answers that it is on, and uses none of it. An app that reads only the switch would tell you that you are protected. So for everything that carries a promise the plans ask what a real DNS request says, not what the settings say.
**Verified.** Measured with real DNS requests on a server and a device made for it: lists that work, that are too big and that block AdGuard itself; the exception rule; every kind of answer of the domain check; the website's two pages used with every write aborted; the rules of all 66 built-in lists read. Afterwards everything deleted, all settings compared equal, the token refused (401) before its copy was deleted.
CI green on the tip (run 52039823346).
**Not verified:** gate and build (not run, owner; documents only); a list behind a real login; the states "fails to update", "too large" and "broken" of a list; on a phone.
**Size.** unchanged.

**What to test on your phone**
The first five minutes at the top of `docs/phone-test.md`.

---

## 2026-12-27 — Docs: Slice 8b.1 done; custom blocklists are next

**What.** Handoff with the prompt for the next session, AdGuard plan §0.17, the 8b.1 plan (what came out differently), PROJECT.md, `docs/API.md` §3.5 and §3.9, inventory, screens design, two rules in CLAUDE.md, and section Z of `docs/phone-test.md` with 12 checks.
**Verified.** Gate from a clean build: passed, **1,687 tests per flavor**, none failed (1,637 before); lint no new issues; both release APKs build, and R8 keeps the new JSON classes; the instrumented tests compile. The 7 tests of the Categories screen passed on the computer with Robolectric.
**Not verified:** on a phone, as everything so far. New there: what Android does when its own connectivity check is blocked (Z, 11).
**Size.** foss release APK 5,171,637 → 5,195,645 bytes (+24,008; clean build).

**What to test on your phone**
The short run of `docs/phone-test.md`, then section Z.

---

## 2026-12-27 — Fix the independent review's findings about parental categories (Slice 8b.1)

**What.** (1) Removing or moving a pause asks when "Software" is blocked: the category sleeps during a pause and wakes when it ends. (2) After "Do not block this category" the page jumps to the category once; it had jumped again while typing in the search. (3) When the AdGuard sign-in ends or another account becomes active, the Categories page closes like the other AdGuard pages. (4) "Continue anyway" tapped while the page is loading again keeps the question; the change had been dropped without a word. (5) The question names "Software" also when the settings couldn't be read.
**Why.** A separate reviewer (owner's request) looked for what the author doesn't see and found all five, none of which a test had shown.
**How (for a beginner).** (1) is the interesting one: the app asked wherever something is switched *on*. Deleting a pause switches nothing on, but the effect is the same. The better question is not "what does this button do?" but "what works afterwards that didn't before?".
**Verified.** 6 new tests and one for the screen; six mutations, all caught. (3) has no test of its own: it is one line in the list of AdGuard pages, checked by reading. **Live**, through the app's own code with a password and with an API key, 41 steps: with a pause for the whole week AdGuard's address stays open although "Software" is blocked, each removed pause asks, and after the last one the address is gone. Account compared equal, key and tokens refused (401) before their copies were deleted.
**Left as it is:** the app doesn't ask when the rule `@@||adguard-dns.io^`, which keeps AdGuard open, is what goes: deleted on the User rules page or in Logs, or User rules switched off in Settings. Decided with the custom blocklists (C2), where the app may offer to write that rule itself. **Not verified:** gate (last entry of the slice); on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section Z of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-27 — AdGuard Advanced: the answer for blocked domains covers categories too

**What.** The note under *Respond to blocked domains* now names blocked categories beside blocklists, user rules and blocked services.
**Why.** Now that categories can be blocked in the app, its sentence about them has to be complete.
**Verified.** Live: with "REFUSED" a site of a blocked category, one of a user rule and one of a blocked service all got REFUSED. **Not verified:** gate (last entry of the slice); on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Nothing of its own.

---

## 2026-12-27 — AdGuard Logs: from a blocked request to its category (Slice 8b.1, Task 4)

**What.** The details of a request that a category blocked have the website's **Do not block this category**: it opens the Categories page at that category. For a request on another server than the one being configured, and with an API key, it opens the website at the right server and category.
**Why.** "Blocked: News media" tells why a site doesn't open, but not where to change it.
**How (for a beginner).** As on the website this changes nothing by itself, it only leads there. That is why it is a row with an arrow and not a button like "Unblock domain" above it. The app shows the settings of one server at a time, so for another server's request its own page would be the wrong one.
**Verified.** 4 new tests; three mutations, all caught. The screens of Tasks 1 to 4 were drawn on the computer (light, dark, 320 dp, 200 % font) and the 6 screen tests run there; they found a wrong expectation in one of the tests, nothing in the app. **Not verified:** gate (last entry of the slice); on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section Z of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-27 — AdGuard: groups of services (Slice 8b.1, Task 3)

**What.** Parental control → Block popular services and websites has the website's twelve chips (AI, Streaming, Social networks, …) under the search. They narrow the list: several at once show the services of either, and the search looks only among those. Not with an API key, for only the website's own list of services knows the groups.
**Why.** 147 services are a long list on a phone.
**How (for a beginner).** A chip switches nothing on the server, as on the website: it is a filter on the list the phone already has. The plan had expected a way to block a whole group at once; the website's code has such a call, but no button uses it. If the website's list can't be read, the official one takes its place and only the chips are missing.
**Verified.** 6 new tests; four mutations: three caught, the fourth showed that a line did nothing, so the line is gone. Preview (not seen). **Not verified:** gate (last entry of the slice); on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section Z of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-27 — AdGuard: block websites by category (Slice 8b.1, Task 2)

**What.** Settings → Parental control → **Block websites by category** is a page of the app now: a search and the 25 categories, each with its switch. The row says how many are blocked. While Parental control is off the page says so and offers **Enable**, as Services does. "Software" says that it also blocks AdGuard's own address and the ones Android asks to see whether there is internet, and asks before it goes on. With an API key the row still opens the website, and now says why.
**Why.** It was the last part of Parental control that sent the user to the website. The website's page doesn't warn about "Software".
**How (for a beginner).** AdGuard has two ways to save a category. The official one takes the whole list: forget one and it is switched off, and with one wrong name AdGuard empties the list and still answers "OK". The website's own way changes one category and refuses a name it doesn't know. The app uses that one. The page needed no new machinery: a category is one more setting of the server, so tapping, waiting, reading again and undoing a failed change work as on every other page. If AdGuard ever changes the website's call, only this page says that it can't load, with a button to the website.
**Verified.** 12 new tests and 4 for the screen (the gate only compiles those); eight mutations: seven caught at once, the eighth after its test was made stricter (a change could have shown on another category too). **Not verified:** gate (last entry of the slice); on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section Z of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-27 — Fix: a blocked category can cut the app off without a question (Slice 8b.1, Task 1)

**What.** Whoever blocked the category "Software" on AdGuard's website is now asked before the app wakes that block: when Parental control goes on (its page, "Enable" on Services and Pause schedule, the switch in Settings and its *Undo*), when protection goes on (Home, the device page), and before this phone moves to such a server (*Use on this phone*, another server for the device, deleting a server). The question names the reason.
**Why.** "Software" holds AdGuard's own address, `api.adguard-dns.io`. The block sleeps while Parental control or protection is off and works again 2 to 7 seconds after it goes on [live 2026-12-27]. With Private DNS on, the app finds AdGuard through this very server and couldn't switch anything back.
**How (for a beginner).** All questions of this kind already asked one small object, `AdGuardServerGate`: "what does this server refuse?". It didn't know about categories. Teaching it was enough for every place that asks; only Parental control had to learn to ask at all. The categories come from a call only a password sign-in may make, at the same time as the settings, so nothing gets slower. If that call fails, the app asks, for "unknown" isn't "fine". An API key can never see the categories, so there it doesn't ask (PC2).
**Verified.** 22 new tests; twelve mutations, all caught ("Enable" past the question, unknown taken as harmless, an exception rule counted while the rules are off, the private call made for an API key, …). Preview of the new question, light and dark (not seen). **Not verified:** gate (last entry of the slice); on a phone.
**Left as it is:** the User rules page doesn't ask when the rule `@@||adguard-dns.io^` is removed while "Software" is blocked.
**Size.** measured after the slice.

**What to test on your phone**
Section Z of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-27 — Docs: eighteenth review of the plan; plan for parental categories (8b.1) and a fix before it

**What.** No code changed. (1) A plan, `docs/superpowers/plans/2026-12-27-adguard-parental-categories.md`; it waits for the owner's answers PC1–PC3. (2) The eighteenth review in the AdGuard plan (§0.17, FF1–FF9): a fix (C0) goes before 8b.1, Setup ID moves behind the account settings, the outdated status line at its top is gone. (3) New facts in `docs/API.md` §3.5; the screens
design §7.9, the inventory, one rule in CLAUDE.md, PROJECT.md and the handoff with the prompt for the next session.
**Why.** The owner asked for a critical look before the next step. The step stays; what we had written about it was wrong. The design would have saved categories in a way that can empty the whole list without an error. And the category "Software" also blocks AdGuard's own address: one tap, and the app can't switch it back.
**How (for a beginner).** An app that configures a DNS server through that same server can saw off the branch it sits on. This branch is well hidden: the block "sleeps" while Parental control is off, and wakes when something else is switched on. So the plan asks not only at the category's own switch but at everything that can wake it.
**Verified.** Measured with real DNS requests on a server and a device made for it: all 25 categories, all 147 services, each write read back; the website's pages used with every write aborted, its code read for who calls what. Afterwards both deleted, all settings compared equal, both tokens refused (401) before their copy was deleted. CI green on the tip (run 52032419097).
**Not verified:** gate and build (not run, owner; documents only); DNS-over-TLS; what Android shows when its connectivity check is blocked; on a phone.
**Size.** unchanged.

**What to test on your phone**
Nothing new. The short run of `docs/phone-test.md` is still the most useful step.

---

## 2026-12-26 — Docs: Slice 8.3 done; every page the official API covers is built; 8b.1 is next

**What.** Handoff with the prompt for the next session, AdGuard plan §0.17, the 8.3 plan (what came out differently), PROJECT.md, `docs/API.md` §3.5, inventory, screens design, two rules in CLAUDE.md (decide from a fresh read; the arrow), and section Y of `docs/phone-test.md` with 13 checks.
**Verified.** Gate from a clean build: passed, **1,637 tests per flavor**, none failed (1,583 before); lint no new issues; both release APKs build; the instrumented tests compile.
**Not verified:** on a phone, as everything so far.
**Size.** foss release APK 5,168,025 → 5,171,637 bytes (+3,612; clean build).

**What to test on your phone**
The short run of `docs/phone-test.md`, then section Y.

---

## 2026-12-26 — The arrow on every row that opens a page (Slice 8.3)

**What.** The server's rows in Settings keep their arrow at every font size, also beside a switch (Task 5 below had left it out for very large fonts). User rules → **Open editor** gets the arrow it lacked.
**Why.** The arrow says "this opens something". ADNS has it on every such row, so a row without it looks as if a tap did nothing more (owner).
**How it was checked.** All rows of all screens were listed with what a tap does. Every other AdGuard row that opens a page or a dialog has the arrow; rows that open the browser have the "open in browser" icon; rows that act at once (copy, import, export) and choices with a radio button have none, as in ADNS.
**Verified.** Both screens drawn on the computer, one also with a 130 % font at 360 dp. **Not verified:** gate (last entry of the slice); on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section Y of `docs/phone-test.md`, 9.

---

## 2026-12-26 — Fix the independent review's findings about the server group (Slice 8.3)

**What.** (1) Switching **User rules** or **Access settings** on from Settings now asks AdGuard for the entries at that moment, not the ones the row was drawn from. (2) Home asks before the account's protection goes on also when it couldn't read which server this phone is on. (3) The switches are grey while they would ignore a tap. (4) The card "Nothing is filtered" isn't shown from settings older than the switches beside it. (5) While another protection switch is still off, the question says "may", not "will". (6) **Use on this phone** looks again if the device was moved to another server meanwhile.
**Why.** A separate reviewer (owner's request) looked for what the author doesn't see. (1) mattered most: add a rule on the User rules page while that page is off (nothing asks, because the rule does nothing), go back, switch the page on at once, and the app could be cut off without a question.
**How (for a beginner).** What a screen shows is always a little old. For showing that is fine. For a decision that can't be taken back it isn't: ask again at the moment of deciding, and if there is no answer, treat it as the worse case.
**Verified.** Nine new tests; eight mutations, all caught. The screen walks again. **Live**, through the app's own code with a password and with an API key, 28 steps each: the numbers, each of the five switches off, undone and read again, the questions on User rules, on a server's and on a device's protection, "Nothing is filtered" in Settings and on Home. Real DNS requests show that pages that are on but empty filter nothing either. Account compared equal, key and tokens refused (401) before their copies were deleted.
**Left as it is:** the User rules and Access pages themselves judge a switch by the list they show, which is read again when they open. **Not verified:** gate (last entry of the slice); on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section Y of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-26 — AdGuard: numbers and switches on the server's rows in Settings (Slice 8.3, Task 5)

**What.** Settings → *AdGuard DNS server* now says "Connected: 2" for Devices, "Enabled: 1 of 2" for Blocklists and User rules, and has the switch of the page beside Blocklists, Security, Parental control, User rules and Access settings. A tap on the row still opens the page.
**Better than the website, on purpose.** A page switched off offers **Undo**. Switching User rules or Access on asks first when a stored entry would cut the app off from AdGuard; the website switches it on without a word. When nothing is filtered any more, a card says so. Rules are counted without notes (the website says "3 of 5" for two rules on, one off and two notes).
**How (for a beginner).** One row, two targets: the row opens, the switch switches. For TalkBack they are two stops, and the switch carries the page's name, or it would only say "on". Messages and questions live outside the scrolling list, for a row that is scrolled away takes everything in it along. Without a connection the rows look as before: Settings must work offline.
**Verified.** Five screen tests (run with Robolectric; the gate only compiles them) and eight walks on the computer with a stand-in for AdGuard: undo, question, failure, offline, message gone after a page was opened. Pictures in light, dark, 320 dp and 200 % font; at 200 % on 320 dp "Blocklists" breaks inside the word (what was done about it was taken back, see the entry about the arrow above).
**Not verified:** gate (last entry of the slice); on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section Y of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-26 — AdGuard: the server's rows in Settings, the logic (Slice 8.3, Task 4)

**What.** No change on the screen yet. `AdGuardServerGroupViewModel` reads what the server has switched on, switches a whole page on or off, asks before that locks the app out, and offers *Undo*.
**Why.** The website's *Server settings* page shows all pages of a server at a glance, each with its switch. The app had only the names.
**How (for a beginner).** Security, Blocklists and the others already share one class that loads settings, shows a tapped switch at once, sends one change at a time and drops answers that come too late. This is one more user of that class, with five switches and, as its "catalog", the list of servers, which knows the number of devices. So the difficult part needed no new code.
**Verified.** 18 new tests; six mutations, all caught (Undo past the question, notes counted as rules, unknown lists taken as harmless, a message kept for another server, …). **Not verified:** gate (last entry of the slice).
**Size.** measured after the slice.

**What to test on your phone**
Section Y of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-26 — AdGuard settings: a page waits for a change that is still being saved (Slice 8.3, Task 3)

**What.** Tap a switch on one page of a server and open another page of the same server at once: the second page now shows what was saved, not what was there before.
**Why.** Changes to a server wait for each other, but reading didn't wait for a change. The answer from before the change could arrive and stay on the screen. The server group, next in this slice, makes "tap, then go back" the normal way to use these pages.
**How (for a beginner).** A `Mutex` is a door with one key. Saving already took the key; now a page's reading takes it too. If the user taps while the page still waits to read, the read is dropped and gives the key back by itself: that is what structured concurrency is for.
**Verified.** 3 new tests, all tests of the settings pages; one mutation (read without the key), caught. **Not verified:** gate (last entry of the slice); on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section Y of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-26 — Fix: a server that filters nothing was called protected (Slice 8.3, Task 2)

**What.** With Blocklists, Security, Parental control and User rules all off (or on, but empty), Home now says "This phone isn’t protected. Nothing is filtered on the server …", in the warning colour, and the big line no longer says goodbye to the ads. A button **Settings** opens that server's pages. The server's card and the device page make no promise either.
**Why.** AdGuard's protection switch stays "on" when every page that does the work is off. Measured with real DNS requests: a blocked site opens, and AdGuard still answers `protection_enabled: true`. The app believed the switch.
**How (for a beginner).** The list of servers, which Home reads anyway, says which pages are on; the app had thrown that away. One pure function, `filtersNothing()`, decides. It takes a promise away, so it must be sure: anything AdGuard left out counts as "may filter", and so does Parental control whenever it is on, because it can block categories that the official API doesn't show.
**Verified.** 8 new tests (one old one now names five cases instead of four); five mutations, all caught. Light and dark preview (not seen). **Not verified:** gate (last entry of the slice); on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section Y of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-26 — Fix: switching protection on can cut the app off without a question (Slice 8.3, Task 1)

**What.** Home (server, whole account, "Enable protection", **Undo**) and the device page now look at the server's user rules before this phone's protection goes on. If one of them blocks `api.adguard-dns.io`, the app asks first, as User rules does. The same question comes before two other things that put this phone behind a server without changing it: **Use on this phone** and "Allow other protocols".
**Why.** A user rule sleeps while protection is off and works again 5–7 seconds after it goes on. If it covers AdGuard's own address, the app can't switch anything back while this phone uses the server. Moving a device to another server already asked; these ways didn't.
**How (for a beginner).** All ways to change protection on Home end in one function, so the look sits there and *Undo* can't forget it. Reading the rules happens under the same lock as saving them: a rule being saved on another page at that moment is seen. If the rules can't be read, the app asks too, for "unknown" isn't "fine"; only without any connection it doesn't, because then the change itself fails and says so.
**Verified.** 15 new tests; eight mutations, all caught (Undo past the look, no lock, `null` harmless, every device treated as this phone's, Access asked too, …). **Not verified:** gate (last entry of the slice); on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section Y of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-26 — Docs: seventeenth review of the plan; plan for the server group (8.3)

**What.** No code changed. (1) A plan for the next slice, `docs/superpowers/plans/2026-12-26-adguard-server-group.md`; the owner said yes to its two questions. (2) The seventeenth review in the AdGuard plan (§0.17, EE1–EE9); the order has one new row, two fixes before 8.3. (3) New facts in `docs/API.md` §3.5; the screens design §7.0, the inventory, one rule in CLAUDE.md, PROJECT.md and the handoff.
**Why.** The owner asked for a critical look before the next step. The step stays the same. But it would have put five switches side by side of which four together turn off all filtering, and looking at that showed that Home would go on saying "protected". The second flaw: switching protection on can cut the app off from AdGuard, and nothing asks.
**How (for a beginner).** AdGuard has a main switch, "protection", and four pages that do the work. The app looked only at the main switch. That is like calling a house locked because the alarm is on while every door stands open. The plan makes "protected" depend on both.
**Verified.** Measured with real DNS requests on a server and two devices made for it, with a control name beside each; the website's page used with every write aborted. Afterwards all three deleted, the settings of `Default` compared equal, both tokens refused (401) before their copy was deleted. CI green on the tip before.
**Not verified:** gate and build (not run, owner; documents only); the account's switch together with rules and Access; DNS-over-TLS; on a phone.
**Size.** unchanged.

**What to test on your phone**
Nothing new. The short run of `docs/phone-test.md` is still the most useful step.

---

## 2026-12-26 — Docs: Slice 8.5b done; 8.3 Server group is next

**What.** (Two commits: the first one, `4a0b2cf`, by mistake held only this entry and a part of the plan.) Handoff with the prompt for the next session, AdGuard plan §0.17, the 8.5b plan (what came out differently), PROJECT.md, `docs/API.md` §3.5, inventory, screens design, CLAUDE.md (writing many rules at once), and section X of `docs/phone-test.md` with 16 checks.
**Verified.** Gate from a clean build: passed, **1,583 tests per flavor**, none failed (1,524 before); lint no new issues; both release APKs build. The first run was refused by lint: it wanted a dash for the two hyphens in `xn--`; the two texts are marked as meant that way.
**Not verified:** on a phone, as everything so far.
**Size.** foss release APK 5,045,597 → 5,168,025 bytes (+122,428; clean build). More than other slices; probably Compose's newer text field, which the editor is the first to use (not measured apart).

**What to test on your phone**
The short run of `docs/phone-test.md`, then section X.

---

## 2026-12-26 — Fix the second review's findings about rules as text (Slice 8.5b)

**What.** (1) *Undo* can bring back a rule that cuts the app off from AdGuard: it now asks first, like every other change. (2) Opening the editor ends the *Undo* of the change before; tapped inside the editor it left old rules there. (3) A note behind a rule (`0.0.0.0 ads.example # große Werbung`) and a device's name (`$client='Jürgen'`) aren't taken for domain names any more. (4) A file without one usable line can't replace your rules. (5) When a file can't be written, only an empty one is removed,
never a file that was there before. (6) A save whose answer got lost isn't called somebody else's change. (7) *Save* without a change leaves the rules as they are. (8) A file that is read slowly can't land in an editor that was closed. (9) The keyboard takes its room from the editor instead of pushing the page up. (10) TalkBack reads the rules, not only the field's name.
**Why.** A separate reviewer (owner's request) looked for what the author doesn't see. (1) and (3) would have hurt most: one locks the app out, the other changes a rule without a word.
**How (for a beginner).** Every way to write needs the same guard. "Undo" doesn't feel like a change, but it is one: it writes the old list, and the old list can hold the very rule one has just got rid of.
**Verified.** Eight new tests; four mutations, all caught. Afterwards all 16 walks through the real screens again, and the **live** check through the app's own code with a password and with an API key: Windows file, replace, undo, both limits, a conflict in the editor, export and import again; real DNS requests followed after 1 to 14 seconds. Account compared equal, key and token refused (401) before their copies were deleted.
**Left as it is:** if Android ends the app while its file picker is in front, the choice is lost, and an export leaves an empty file. **Not verified:** (9) and (10) need a phone.
**Size.** see the last entry of the slice.

**What to test on your phone**
Section X of `docs/phone-test.md`.

---

## 2026-12-26 — Fix: "Undo" in Logs can cut the app off without a question

**What.** Logs → remove a rule that blocked `api.adguard-dns.io` → **Undo**: the app now asks first, as before any change that blocks its own way to AdGuard.
**Why.** The second review found the gap in the new undo of User rules; Logs has had the same one since 2026-12-25.
**How (for a beginner).** The app compares the rules before and after the change once more, the other way round, at the moment the change is made, and remembers the answer with the undo.
**Verified.** Test first; mutation (never asks), caught. **Not verified:** on a phone.
**Size.** see the last entry of the slice.

**What to test on your phone**
Nothing new.

---

## 2026-12-26 — AdGuard: import and export user rules, and edit them as text (Slice 8.5b, Tasks 4 and 5)

**What.** Settings → User rules has three new rows, as the website: **Open editor**, **Import**, **Export**. The editor shows all rules as text with line numbers, *Wrap lines*, its own Import and Export, and the website's examples.
**Better than the website, on purpose.** Import asks *after* the file is chosen, with numbers: what is new, what is there already, what would be deleted, how many rules unblock a site, which lines are left out. Too many rules: nothing is imported, the editor opens with all of them (the website cuts off the end). After an import, a save or a deletion there is **Undo**. The editor never overwrites a change made elsewhere, names the line that can't be saved and finds it, asks before
unsaved text is thrown away, and exports what is on the screen. A change that would cut the app off from AdGuard asks first, here too.
**How (for a beginner).** Files are chosen in Android's own file picker, which hands the app just this one file, so no permission is needed. The line numbers are drawn beside the text and share its scroll position; only those in sight are drawn.
**Verified.** Four screen tests (Robolectric; the gate only compiles them). Both real screens walked on the computer with a stand-in for AdGuard and for the file picker: 15 ways through, among them import and undo, too many rules, a photo as file, a conflict, back with unsaved text, turning the phone. Pictures in light, dark and with a 200 % font. They showed four flaws, corrected: the editor's message
covered Save; a long line ran into the numbers; a row out of line; "These are the rules you have" for a file with only some of them. Typing one letter took 23 ms with 1,000 rules and 106 ms with 5,000 (on the computer). **Not verified:** the file picker, the keyboard and the speed on a phone; gate (last entry of the slice).
**Size.** measured after the slice.

**What to test on your phone**
Section X of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-26 — AdGuard rules: import, export, editor and undo, the logic (Slice 8.5b, Tasks 3 and 5)

**What.** The User rules page's ViewModel can read a file and work out what an import would do, import, replace, save a text, export, and take the last such change back; deleting one rule can be undone too. The screens follow in the next entry.
**Why.** The website's import and editor can lose rules: they write the list from their own memory. Here nothing is written over a change made elsewhere.
**How (for a beginner).** *Replace*, *Save* and *Undo* are one function: "write B, but only if AdGuard still has A", A being what the user saw. If it has something else, nothing is sent and the page says so. An *Add* is worked out again on AdGuard's own list, so a rule the website added in between stays. The editor's text lives in the ViewModel: it survives turning the phone, and isn't written into Android's saved state, which has little room.
**Verified.** 28 new tests on a real account store and page; five mutations, all caught (undo remembering the page's list instead of AdGuard's; a failed undo lost; late keys from a text field that was replaced; saving without comparing; the question changing while its import runs). One old test showed that the plan's counter can be too old to tell the two limits apart, so it only decides when a change adds both kinds. **Not verified:** gate (last entry of the slice).
**Size.** measured after the slice.

**What to test on your phone**
Section X of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-26 — AdGuard: one way to write files (Slice 8.5b, Task 4, refactor)

**What.** The class that saves the profile for iPhone and Mac is now called `AdGuardDocuments` and has a file of its own. Nothing else changed.
**Why.** Exported rules are saved the same way, so the name "profile writer" no longer fits.
**Verified.** `AdGuardDeviceViewModelTest`, 72 tests, unchanged but for the names.
**Size.** measured after the slice.

**What to test on your phone**
Nothing.

---

## 2026-12-26 — AdGuard rules: from text to rules and back (Slice 8.5b, Task 2)

**What.** No change on the screen yet. `domain/adguard/AdGuardRuleText.kt` turns a text file, or the text of the coming editor, into clean rules, says which lines can't be stored, and works out what an import would do.
**Why.** Copied from the website, a file from Windows would add every rule twice, and over the limit the end of the list would be cut off (AdGuard plan §0.17, DD1).
**How (for a beginner).** Windows ends a line with two invisible characters, Linux with one, and some programs put an invisible mark in front of the first letter. AdGuard stores all of it. One function removes it, and everything else uses that function. A file is decoded strictly: a photo chosen by mistake is "not a text file" instead of a list of nonsense rules.
**Verified.** 16 tests; six mutations, all caught (the mark kept; replacing without comparing; the length before converting; a switched-off rule not recognised as the same; all unblocking rules counted; zero bytes accepted). **Not verified:** gate (last entry of the slice).
**Size.** measured after the slice.

**What to test on your phone**
Section X of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-26 — Fix: "Rule limit exceeded" when it was the comments (Slice 8.5b, Task 1)

**What.** AdGuard has a second limit: comments and switched-off rules together, 199 per server on the free plan. If a change runs into that one, User rules and Logs now say so.
**Why.** Switching a rule **off** can fail because of it. The app then said "Rule limit exceeded. Delete unnecessary rules", though not one rule was too many.
**How (for a beginner).** AdGuard's answer is the same for both limits. But the app knows the list before and after the change: if no more rules count than before, it can't have been the limit for rules. The page class remembers both lists around the real request. Not inside the edit function: the page also applies that one to the list on the screen, so it would remember the wrong list.
**Verified.** Tests first; a mutation (always the old message), caught. **Not verified:** gate (last entry of the slice); on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Nothing: it takes 200 comments.

---

## 2026-12-26 — Fix: a custom rule with an international name did nothing (Slice 8.5b, Task 1)

**What.** "Add custom rule" with `||münchen.de^$important` now stores `||xn--mnchen-3ya.de^$important`. Comments and `/patterns/` keep their letters. A name that can't be converted safely (`straße.de`) is refused with a hint.
**Why.** DNS carries only plain letters, so AdGuard compares rules with the `xn--…` form. "Block domain" converted already, a custom rule was stored as typed: saved, counted and without any effect. The website converts it too.
**How (for a beginner).** The name can stand anywhere in a rule, so every word with such letters is converted, one by one, with the function "Block domain" already used.
**Verified.** Tests first; one old test had written the wrong behaviour down and is replaced; two mutations (an unsafe name let through, comments converted), both caught. **Not verified:** gate (last entry of the slice); on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section X of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-26 — Fix: a pattern can cut the app off without a question (Slice 8.5b, Task 1)

**What.** Before a change that would block the address the app needs to reach AdGuard, the app asks. It now also notices a rule written as a pattern, such as `/adguard-dns\.io$/`, on User rules, in Logs and in Access; and one with spaces around it.
**Why.** Such a rule really blocks `api.adguard-dns.io` (measured with a real DNS request), and then the app can't undo it on a phone that uses this server. The code said "only AdGuard can judge" a pattern, and asked nothing.
**How (for a beginner).** A pattern ("regular expression") describes many names at once. Kotlin can try one on a name with `Regex(pattern).containsMatchIn(name)`. What isn't a valid pattern throws an exception; AdGuard stores such a line and ignores it, so the app treats it as harmless.
**Verified.** Test first; mutation: "never matches" failed `a pattern that matches AdGuard's API is noticed`. One older expectation changed: `/io/` in Access counted as harmless, but patterns work there too (measured 2026-12-24). **Not verified:** gate (last entry of the slice); on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section X of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-26 — Docs: sixteenth review of the plan; plan for importing, exporting and editing rules (8.5b)

**What.** No code changed. (1) A plan for the next slice, `docs/superpowers/plans/2026-12-26-adguard-rules-import-export.md`, with four questions for the owner. (2) The sixteenth review in the AdGuard plan (§0.17, DD1–DD9), and the order of what is left now stands at the top of that section instead of below nine reviews. (3) New facts in `docs/API.md` §3.5, the
inventory and the screens design; one rule in CLAUDE.md; the handoff.
**Why.** The owner asked for a critical look before the next step. The step stays the same, but copied from the website it would have damaged lists. Looking for the reasons also found three flaws in screens that are already built; the plan corrects them first.
**How (for a beginner).** A text file looks simple and isn't: Windows ends a line with two characters, Linux with one, and Notepad can put an invisible mark in front of the first letter. A program that doesn't know this sees `||ads.example^` and `||ads.example^` as two different rules. So the plan has one function that turns a file into clean lines, tested alone, and
everything else uses it.
**Verified.** Measured on a server and a device made for it, with real DNS requests and a control rule beside each; the website's import and editor used with every write aborted. Afterwards both deleted, the account compared equal, the token revoked and checked (401) before its copy was deleted. AdGuard answered 502 once to creating the device; it had not been created.
CI green on the tip before. **Not verified:** gate and build (not run, owner; documents only); the limits of paid plans; DNS-over-TLS; on a phone.
**Size.** unchanged.

**What to test on your phone**
Nothing new. The short run of `docs/phone-test.md` is still the most useful step.

---

## 2026-12-26 — Docs: Slice 8.9 done; 8.5b rules import and export is next

**What.** Handoff, AdGuard plan §0.17, the 8.9 plan (what changed while building), PROJECT.md, `docs/API.md` §3.5, inventory, screens design, `docs/phone-test.md` (new section W), CLAUDE.md (after an unclear answer the worse case counts; a wrapper's name). Three things lint refused in the first gate run are fixed: an example address in a preview that looked like a real login, and two calls that Android's KTX library writes shorter.
**Verified.** Gate from a clean build: passed, **1,524 tests per flavor**, none failed (1,476 before); lint no new issues; both release APKs build. All previews drawn before and after the change of the rows: identical but for the time of day.
**Not clean:** AdGuard answered 502 when the token of the live check was to be revoked, and the script deleted its copy all the same. It stays valid for up to 7 days, or until the throwaway account's password changes.
**Not verified:** on a phone, as everything so far.
**Size.** foss release APK 4,988,189 → 5,045,597 bytes (+57,408; clean build).

**What to test on your phone**
The short run of `docs/phone-test.md`, then section V step 5 and section W.

---

## 2026-12-26 — Fix the review's findings about device extras (Slice 8.9)

**What.** (1) If AdGuard couldn't be asked whether "Deny other protocols" was really switched on, the device now counts as closed: before, "Use on this phone" and "Set up this device" went on offering addresses that may be unfiltered. (2) A device on another server than the configured one showed "No requests in the last 90 days" beside its real numbers; "Last activity" is now asked for the whole account.
(3) The requests of a device open in Logs whatever server it was on. (4) A sign-in that ended during such a change offers "Sign in" instead of "AdGuard didn't confirm". (5) Whoever leaves the page while the profile is on its way isn't asked for a place later, and a profile that couldn't be written leaves no empty file. (6) The plain addresses don't look usable while "Deny" is on, and the set-up sheet doesn't say "enter this name" when there is none.
**Why.** An independent review (a separate reviewer, owner's request) looked for what the author doesn't see. (1) was the same mistake Task 2 corrected, one step further: "not known" had been treated as "fine".
**How (for a beginner).** After an unclear answer there are two ways to be wrong. Saying "closed" for a device that is open costs a tap on "Allow"; saying "open" for one that is closed leaves somebody unfiltered without knowing. So the worse case counts until a read says otherwise.
**Left as it is:** a limit for the profile's size (its bytes are in memory before the app could refuse them); "Saved" after renaming a device when the read afterwards fails (older than this slice, noted in the plan).
**Verified.** A test for each; four mutations, all caught. **Live through the app's own code, with a password and with an API key**, on devices made for it, a control device beside them, real DNS requests: password on, new, deny, allow, off; the old address was unfiltered 3 seconds later, the device's other addresses 15 seconds after "Deny" and filtered again 13–14 seconds after "Allow", and the page said so each time. Requests, blocked and protocol were
the website's, and Logs had as many rows as the number counted. Account compared equal, key and token checked (401). **Not verified:** on a phone; the profile on an Apple device.
**Size.** see the last entry of the slice.

**What to test on your phone**
Section W of `docs/phone-test.md`.

---

## 2026-12-26 — AdGuard device: how to set it up elsewhere (Slice 8.9, Task 5)

**What.** A device's page has "Set up this device": what to enter on that kind of device and where, with copy and share, and a link to AdGuard's guide for it. For iPhone, iPad and Mac the app saves AdGuard's configuration profile to a place you choose. Devices has a way to the link generator ("Let devices add themselves"), and Back returns to Devices.
**Why.** After "Add device" the app only helped with this phone. The website's second step covers every other device.
**How (for a beginner).** Android's "Save as" creates the file before the app has anything to put into it. So the app reads the profile first and only then asks for a place: a failed read leaves no empty file. The place comes back as an address that is writable for this one file, so no permission is needed. While "Deny other protocols" is on nothing is offered, because the profile and the other addresses would leave the device unfiltered.
**Verified.** Tests first for the choice of ways, the file's name, the call, cancelling, a failed read or write; three mutations, all caught; pictures. The steps come from AdGuard's guides, read the same day; a search showed that Android TV mostly has no menu for Private DNS, so TVs get IP addresses, not a menu that isn't there. **Not verified:** the profile on an Apple device; Android's "Save as" (needs a phone); gate (last entry of the slice).
**Not built, on purpose:** QR codes (a library), sending the profile by e-mail (AdGuard's private calls).
**Size.** measured after the slice.

**What to test on your phone**
Section W of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-26 — AdGuard device: DNS-over-HTTPS with a password (Slice 8.9, Task 4)

**What.** A device's page has the website's "DNS-over-HTTPS with authentication": use a password, show the address (hidden until you tap), copy and share it, regenerate it, and "Deny other protocols".
**Better than the website, on purpose.** AdGuard's texts say that other protocols are blocked and a device with the old address is disconnected. Measured, both stay online without any filtering and without an error, so the app says that before it changes anything. "Deny other protocols" can't be switched on for the device this phone uses, because Android's Private DNS can't send a password. A device added by a link has no password (AdGuard refuses it), so the group isn't there.
**How (for a beginner).** The address is a class of its own, `AdGuardSecretAddress`, whose `toString()` is only asterisks: whatever prints it by accident prints no password. "Shown" is remembered with `remember`, not `rememberSaveable`, because the latter is written to a file. The password in the clipboard is marked as sensitive, so Android 13 and newer don't show it in their preview.
After a change the device is read again, and only that read counts; if it fails, the old address disappears instead of looking valid.
**Verified.** Tests first for the calls, the questions, this phone, a device removed meanwhile, another account; four mutations, all caught; two screen tests (Robolectric; the gate only compiles them); pictures, also with a 200 % font. The pictures showed that the section above still promised filtering for the other addresses while "Deny" is on: corrected. **Not verified:** gate (last entry of the slice), live through the app's own code (same), on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section W of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-26 — AdGuard devices: requests, blocked and protocol (Slice 8.9, Task 3)

**What.** Devices has the period menu of Servers and Home, and each row says "Blocked 17 of 2,412 requests". A device's page shows its connection protocol ("DNS-over-TLS") and its requests of the last 24 hours; a tap on them opens exactly those in Logs, and Back returns to the device.
**Why.** The website's Devices page has these columns. Here the number also leads somewhere.
**How (for a beginner).** All reads start at the same time when the page opens. Another period asks for the numbers only; the old ones are dimmed until the new ones are there, and a late answer of the period before is dropped, because its coroutine was cancelled. The numbers come from AdGuard's official statistics, the protocol from the newest line of the log, so both work with an API key too.
**Verified.** New tests for the period, missing numbers, the log's filter and Back; four mutations, all caught. Pictures of Devices beside Servers and of the device page. **Not verified:** gate (last entry of the slice); on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section W of `docs/phone-test.md` (added with the last entry of the slice).

---

## 2026-12-26 — Fix: a phone AdGuard doesn't recognize was called protected (Slice 8.9, Task 2)

**What.** If "Deny other protocols" is switched on for the device this phone uses (on AdGuard's website, or here once Task 4 is built), Home now says "Protection is disabled" and why, with a way to the device's page. There one button, **Allow other protocols**, puts it right. "Use on this phone" isn't offered for such a device, and Devices marks it "DoH with password only".
**Why.** With that switch on, only the address with a password is recognized. Android's Private DNS can't send a password, so AdGuard treats this phone like a stranger: online, but without any filtering (measured over DNS-over-HTTPS). Home went on saying "Your device … is protected".
**How (for a beginner).** AdGuard sent the setting all the time; nobody looked at it. The rule that decides what Home may say (`adGuardPhoneStatus`) now takes it as one more input. If AdGuard doesn't send it, Home doesn't promise anything: "unknown" is never "fine".
**Verified.** Tests first (three failed on the old rule); five mutations, all caught (unknown counted as fine; the account's switch looked at first; the device page ignoring it; the phone pointed at such a device; a 200 believed without reading again). Pictures of Home and the device page, light, dark and with a 200 % font.
**Not verified:** what a phone does in that state (offline or unfiltered: phone test V, 5); gate (last entry of the slice).
**Size.** measured after the slice.

**What to test on your phone**
Section V, step 5 of `docs/phone-test.md`.

---

## 2026-12-26 — Fix: rows with a switch are switches for screen readers (Slice 8.9, Task 1)

**What.** Every settings row with a switch was read out as "radio button, selected", and the drawn switch in it was a second stop without a name. Now the row is one stop: "Safe search, switch, on". Rows to tick in a list say "checkbox". Rows that only have the colour of a chosen row (this phone in Devices, the lists on Stats, rewrites, shared access)
say nothing about being chosen, and the days of the recreation time say "collapsed" or "expanded". In a NextDNS parental list, where a tap opens the item, the box to tick is named after it.
**Why.** The fix of this morning looked at rows without a state and at choices. Rows with a switch, the most frequent kind, use the same component and stayed wrong.
**How (for a beginner).** Material's list item comes in three kinds that look the same: plain, `selected` (a radio button) and `checked` (a checkbox). `ToggleSettingRow` used the second. `Modifier.semantics { role = … }` on the outside turns "checkbox" into "switch", and `clearAndSetSemantics {}` hides the drawn switch from the screen reader only: a finger still finds it.
**Verified.** Five new screen tests; three failed on the old code for the right reason (run on the computer with Robolectric; the gate only compiles them). Mutation: leaving out `clearAndSetSemantics` failed `rowWithASwitchIsOneSwitch` and `rowOfAListToTickIsACheckbox`. Pictures of 276 previews before and after: identical, except for seven that show the time of day.
**Not verified:** real TalkBack on a phone; gate (last entry of the slice).
**Size.** measured after the slice.

**What to test on your phone**
Section V, step 1 of `docs/phone-test.md`.

---

## 2026-12-26 — Docs: the last fixes checked again; plan for Device extras (8.9)

**What.** No code changed. (1) The five fixes of this day were checked against the source of the libraries and of Android (`2026-12-26-screen-walkthrough.md`, "Checked again"): four are right, one is **half done**: rows with a switch are still read out as "radio button". The entry below that says "now only rows of a choice are" promised too much.
(2) A plan for the next slice, `docs/superpowers/plans/2026-12-26-adguard-device-extras.md`, with five questions for the owner. (3) The fifteenth review in the AdGuard plan (§0.17), new facts in `docs/API.md` §3.5, two rules in CLAUDE.md, one check in the phone test.
**Why.** The owner asked for a critical look before the next step. It found something untrue in the app as it is: if "Deny other protocols" is switched on on AdGuard's website, Home goes on saying "protected", but this phone's requests are no longer filtered (measured over DNS-over-HTTPS). The plan corrects that first.
**How (for a beginner).** A fix can be right and still not enough: the test of the "radio button" fix looked at one kind of row, but three kinds use the same component. And a setting that arrives in an answer but is never looked at is easy to miss: the code compiles, nothing fails, and the screen says something wrong.
**Verified.** Measured with real DNS requests on a server and devices made for it, a control device beside each, the surprising result twice; everything deleted, the account compared equal, the token revoked and checked (401). CI green on the tip before. **Not verified:** gate and build (not run, owner; documents only); DNS-over-TLS, which Android uses; on a phone.
**Size.** unchanged.

**What to test on your phone**
Section V, step 5 of `docs/phone-test.md`.

---

## 2026-12-26 — Docs: every built screen walked through and compared with its dashboard

**What.** `docs/superpowers/plans/2026-12-26-screen-walkthrough.md`: how each screen was checked, a verdict per screen, what real DNS answered, what is missing, what nobody could check here. A new section V in `docs/phone-test.md`. Two new facts in CLAUDE.md §12.
**Why.** The owner asked for proof that the app works as intended before going on.
**Verified.** AdGuard's dashboard read page by page; test rules, parental control and a blocked service tried on a server of our own with real DNS requests, then deleted. The app's real code walked on the computer against stand-in servers. **Not verified:** on a phone; the app's code against the live API; NextDNS beside its dashboard (no sign-in, `my.nextdns.io` closed here).
**Gate** (once, after all five fixes of this day): passed, **1,476 tests per flavor**, none failed (1,475 before); lint no new issues; both release APKs build.
**Size.** foss release APK 4,988,189 → 4,988,189 bytes (±0; clean build; the new code is in it, checked in the R8 mapping; most likely the few bytes fit into the alignment padding).

**What to test on your phone**
Section V of `docs/phone-test.md`.

---

## 2026-12-26 — Fix: dialogs with a long label come to rest

**What.** With a large font (150 % and more), "Add user rule" worked without a pause for as long as it was open. It now measures itself once and rests.
**Why.** You see nothing wrong, but a phone that draws a still picture 60 times a second gets warm and loses battery.
**How (for a beginner).** Compose draws only when a *state* changes. Android measures a dialog twice for each layout: with 320 dp, then with its real width. A label that doesn't fit into 320 dp got another size each time, the text field stored the size as state, and a changed state asks for a new layout: an endless loop. `sameWidthInEveryPass` in `BaseDialog.kt` measures with the
same width both times, so the size no longer changes. All dialogs built on `BaseDialog` get it.
**Verified.** New screen test `dialogWithALongLabelComesToRest`: before the fix it failed with "Compose did not get idle" after 100,000 tries, now it passes (run on the computer with Robolectric; the gate only compiles it). Pictures of all previews before and after: the dialogs are the same to the pixel. New preview at 200 % font. **Not verified:** on a phone, the battery use included.
**Size.** see the first entry of this day.

**What to test on your phone**
Section V, step 4.

---

## 2026-12-26 — Fix: the question before deleting a rule shows the rule only

**What.** A switched-off user rule was named as `!rule||ads.example^` in the question; now `||ads.example^`.
**Why.** `!rule` is how AdGuard stores "switched off". Nobody typed it, so nobody should have to read it.
**Verified.** Test first (failed with the stored text), then the fix; walked on the computer. Deleting still sends the stored text. **Not verified:** on a phone.
**Size.** see the first entry of this day.

**What to test on your phone**
Section V, step 3.

---

## 2026-12-26 — Fix: gaps between the rows of Security and Parental control

**What.** The rows of these two pages touched each other. They now have the 4 dp gap of all other pages.
**Why.** ADNS's look is the standard (D4), and the pages should look like one app.
**Verified.** Pictures before and after; only these two pages changed (251 of 272 pictures are identical; 13 are these two pages, the other 8 only show another time of day). No unit test: it is a distance. **Not verified:** on a phone.
**Size.** see the first entry of this day.

**What to test on your phone**
Section V, step 2.

---

## 2026-12-26 — Fix: rows that open a page are no radio buttons for screen readers

**What.** Rows like "Devices ›" were read out as "radio button, not selected"; now only rows of a choice are.
**Why.** The wrong word promises a choice where there is a page.
**How (for a beginner).** Material's list item comes in several kinds that look the same: the one with `selected` is a radio button for the *semantics*. `selected = null` (the new default of our rows) takes the plain one.
**Verified.** Two new screen tests: `rowThatOpensSomethingIsNoRadioButton` failed on the old code and passes now; `rowOfAChoiceSaysWhetherItIsChosen` holds the other side (run on the computer with Robolectric; the gate only compiles them). No picture changed. **Not verified:** real TalkBack on a phone.
**Left as it is (12c):** a row with a switch is still two stops; a few NextDNS cards use the "selected" colour only for looks and are still read out as chosen.
**Size.** see the first entry of this day.

**What to test on your phone**
Section V, step 1.

---

## 2026-12-26 — Fix: the big switch on Home has a name for screen readers

**What.** The big switch on Home had no name for TalkBack; it now says "Private DNS, switch, on".
**Why.** Someone who can't see the screen couldn't tell what the most important button of the app does.
**How (for a beginner).** Compose keeps a second description of the screen, the *semantics*, for screen readers. `clickable` only says "can be tapped"; `toggleable` with `Role.Switch` also says what it is and whether it is on.
**Verified.** New screen test `mainSwitchHasANameARoleAndAState`: failed on the old code, passes now (run on the computer with Robolectric; the gate only compiles it). No picture changed. **Not verified:** real TalkBack on a phone.
**Size.** see the first entry of this day.

**What to test on your phone**
Section V, step 1.

---

## 2026-12-25 — Docs: Slice 8.8 done; 8.9 Device extras is next

**What.** Handoff, AdGuard plan §0.17, the 8.8 plan (what changed while building), PROJECT.md, `docs/API.md` §3.5, inventory, screens design, `docs/phone-test.md` (new section U), CLAUDE.md (never leave a move to AdGuard).
**Verified.** 1,475 tests per flavor, none failed (1392 before). **Lint of the second gate run had not finished when this was pushed** (owner asked to push at once); the first run had failed there, fixed in the entry before.
**Size.** foss release APK 4,954,745 → 4,988,189 bytes (+33,444; clean build).

**What to test on your phone**
The short run of `docs/phone-test.md`, then section U.

---

## 2026-12-25 — Fix: "and N more" is a plural (Slice 8.8)

**What.** "Tablet, Laptop, PC and 2 more" in the question before deleting a server is a plural now. In English nothing looks different.
**Why.** The gate's lint check refused it: other languages have different forms for 2 and for 5, and a translator could not have written them.
**Verified.** Gate: next entry.
**Size.** measured after the slice.

**What to test on your phone**
Nothing.

---

## 2026-12-25 — Fix the review's findings about Servers (Slice 8.8)

**What.** (1) A device that connects by a link **while the question is open** is named first: the server isn't deleted, the list is read again. (2) After a failure the old list of devices no longer counts: "Delete" stays off until it was read again. (3) If something fails after devices were moved, the question says which ones, where to, and whether this phone
is one of them. (4) "The server you were configuring was deleted" can't get lost any more when you choose another period at that moment, on Home either. (5) "Its Private DNS keeps working" isn't said while the new server's settings are still being read.
**Why.** An independent review (a separate reviewer, owner's request) looked for what the author doesn't see. The first two would have broken the promise this slice is about.
**How (for a beginner).** (4) is a typical trap with coroutines: a job can be cancelled wherever it waits. Here the change was stored, then the job waited for other answers, and the message would have come last. Now both happen together in `NonCancellable`, a block that finishes even if the job is cancelled.
**Left as it is:** if you typed a server's link into Android's settings yourself, the app doesn't know that this phone uses it (as everywhere in the app); the device is still named in red.
**Verified.** Six new tests; each fix was taken out once, and its test failed. All 1,100 AdGuard tests. The new states rendered. **Not verified:** gate (next entry), on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section U of `docs/phone-test.md`.

---

## 2026-12-25 — AdGuard servers: move the devices before deleting (Slice 8.8, found live)

**What.** Before a server is deleted, DNS Hub now moves its devices to the other server itself, checks that none is left, and only then deletes it. If one can't be moved, nothing is deleted. You can choose the server with an API key too, and the website's private call for it isn't needed any more.
**Why.** Found in the live check of this slice: a device that **AdGuard** moves when its server is deleted is **unfiltered** about 15 seconds later, without an error, while AdGuard shows it on the other server with protection on. It was still so after 200 seconds. Devices that were moved first stayed filtered all the time. The website has the same problem.
**If it happened to you on the website:** assigning the device to its server once more ended it within 9 seconds in the test.
**How (for a beginner).** "Move, then check, then delete" is a loop: read which devices are still there, move them, read again. Only an empty answer counts as done, because AdGuard also answers 200 to changes it doesn't make, and a device could have been added in between.
**Verified.** Tests first (a move refused, a move answered with 200 but not made, a device added or removed meanwhile, devices that can't be read); three mutation checks, all caught. **Live through the app's own code** with a password and with an API key: create, configure, rename, limit, the question, delete; for 35 seconds the moved device stayed
filtered, the link device went unfiltered as the question says, a control device beside them stayed filtered. Account compared equal, token and key checked (401). **Not verified:** gate (next entry), DNS-over-TLS, on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section U of `docs/phone-test.md`.

---

## 2026-12-25 — AdGuard: when the chosen server is gone (Slice 8.8 Task 5)

**What.** If the server you are configuring was deleted on the website or on another phone, DNS Hub configures the default server from then on and says so, on Home and on the Servers page. If it was only renamed, the new name is taken over quietly.
**Why.** AdGuard answers questions about a deleted server's log and statistics with "nothing", not with an error. So Logs and Stats just looked empty, and only the settings pages said that the server was gone.
**How (for a beginner).** Home and Servers read the list of servers anyway, so this costs no extra request. The choice is noted before the list is asked for and compared again when it arrives: if you chose another server meanwhile, the old list has no say.
**Verified.** Tests written first, on both pages, with a list that arrives late; one mutation check each, both caught. **Not verified:** gate (after the slice), on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section U of `docs/phone-test.md`.

---

## 2026-12-25 — AdGuard: create, rename and delete servers (Slice 8.8 Task 4)

**What.** Settings → **Server** can now do what the website's Servers page does: requests and blocked for each server in a period you choose, **Create server**, and a menu (⋮) on each server with **Rename** and **Delete server**. With an API key too.
**Better than the website, on purpose:** the website says "All devices will be moved to another DNS server". That isn't true for devices added by a link: they are deleted, and stay online without any filtering. The app names them, in red, before you confirm, and says it when this phone is one of them. If the new server would refuse this phone, it says so too.
**Move devices to this server:** with an e-mail sign-in and at least three servers you choose where the devices go, as on the website.
**Also:** a link device's page no longer shows arrows on the rows that can't be changed; the account page reads its numbers again when you come back to it (it would have gone on saying "1 of 2 servers"); the "Create server" button has a name for TalkBack.
**How (for a beginner).** The dialog's "Delete" button has no rule of its own. `canConfirm` is worked out from what is known: as long as the devices weren't read, there is nothing to confirm. A screen can't forget a rule that is part of the data.
**Verified.** In a throwaway copy: 22 checks, among them taps through the real page logic with a stand-in for AdGuard (delete, cancel, refused, devices unreadable and Retry, choose, create, limit, period), rendered light, dark and with 200 % font. The pictures showed two sentences that contradicted each other and a button TalkBack couldn't name: fixed.
**Not verified:** gate (after the slice), on a phone, TalkBack itself.
**Size.** measured after the slice.

**What to test on your phone**
Section U of `docs/phone-test.md`.

---

## 2026-12-25 — AdGuard servers: create, rename and delete, page logic (Slice 8.8 Task 3)

**What.** The app can now create, rename and delete an AdGuard server, add up the numbers of each, and notice that the server being configured was deleted or renamed elsewhere. Nothing visible yet.
**Why.** Three things AdGuard does decide how this is built. It answers 200 to a change that did nothing, so the list read afterwards decides. An answer can get lost although the change was made, so a new server is also found by looking for one that wasn't there before. And deleting a server deletes the devices added by a link,
so nothing can be confirmed before the devices were read.
**Where the devices go:** to the default server with AdGuard's official call, or to a server of your choice with the website's own call (e-mail sign-in only). If AdGuard refuses that one, the app deletes nothing: the official call would send the devices somewhere else.
**How (for a beginner).** `replaceProfile` is a "compare and set": it changes the remembered server only if it is still the one we looked at. Without it, a slow answer could overwrite what you chose while it was on its way.
**Verified.** 45 new tests, written first (calls against MockWebServer, the page logic with stand-ins). Six mutation checks: five caught; the sixth removed the account check after a deletion, which is a second barrier: switching accounts already cancels the job. It stays, as on every AdGuard page. **Not verified:** gate (after the slice), live.
**Size.** measured after the slice.

**What to test on your phone**
Nothing yet.

---

## 2026-12-25 — AdGuard servers: rules for names, deleting and the chosen server (Slice 8.8 Task 2)

**What.** The rules behind the coming Servers page: which names AdGuard accepts, what deleting a server does to each of its devices and to this phone, and what to do when the server being configured is gone or has a new name. Nothing visible yet.
**Why.** AdGuard says that all devices move when their server is deleted. Those added by a link are deleted, and their link goes on without filtering.
**How (for a beginner).** A list of servers takes a moment to arrive. If you choose a new server meanwhile, the old list doesn't have it, and "not in the list" would wrongly mean "deleted". So `chosenServerAfter` gets the choice twice, when the read began and now, and says nothing when they differ.
**Verified.** 13 tests, written first; three mutation checks, all caught. **Not verified:** gate (after the slice).
**Size.** measured after the slice.

**What to test on your phone**
Nothing yet.

---

## 2026-12-25 — Refactor: one name check for AdGuard devices and servers (Slice 8.8, before Task 2)

**What.** The check for a device's name (1–64 characters) moved to a place where servers can use it too, and lost "Device" from its name. Nothing looks or behaves differently.
**Why.** AdGuard has the same rule for the names of servers.
**Verified.** The 112 tests of the device pages, unchanged except for the name. **Not verified:** gate (after the slice).
**Size.** measured after the slice.

**What to test on your phone**
Nothing.

---

## 2026-12-25 — Fix: what the AdGuard device page says about removing and moving (Slice 8.8 Task 1)

**What.** (1) **Remove device** says what is true for the phone's own device: it may stay online **without any filtering**. Before, the app promised that Private DNS "will stop working". The notices for a phone whose device is gone say it too. (2) A device that **added itself with a link** is marked in the list, and its page no longer
offers to change its type or server: AdGuard refuses both. (3) Moving the device **this phone** uses to another server asks first when that server's Access settings or user rules would refuse the phone or DNS Hub, and says the way back.
**Why.** Measured live today: AdGuard answers an address it doesn't know any more like a public server without filters, and without an error.
**How (for a beginner).** AdGuard's official API doesn't say how a device was added, but such a device keeps the link as its address (`tls://adr-<server>-<name>…` instead of `tls://<id>…`), so the app can tell. The question about the server is a pure function, `movingCutsOff(from, to)`: it compares what both servers refuse, and only what is new counts.
If a server's settings can't be read, the app asks too.
**Verified.** Tests written first (13 new); three mutation checks, all caught. **Not verified:** gate (after the slice), on a phone; what a removed address does over DNS-over-TLS, which Android uses (check 13 of the short run).
**Size.** measured after the slice.

**What to test on your phone**
Section U of `docs/phone-test.md` (added with the slice's last commit).

---

## 2026-12-25 — Docs: fourteenth plan review; plan for Servers (8.8)

**What.** A critical look at the plan before the next slice, and the plan for it: `docs/superpowers/plans/2026-12-25-adguard-servers.md` (create, rename and delete AdGuard servers, numbers per server). It waits for the owner's answers SV1–SV4. No code changed.
**Why.** The next step was right, but what our notes said about deleting a server was wrong. AdGuard's documentation, its website and our own "measured" note say that the devices move to another server. Devices that added themselves with a link are **deleted** instead, and their link goes on answering
**without any filtering and without an error**. The same happens to the address of a removed device, where the app says today that Private DNS "will stop working".
**Also found:** the device page offers to change the type and server of a device added by a link, which AdGuard refuses; the website lets you choose where the devices go; a server deleted elsewhere just looks like "no requests" in Logs and Stats.
**How (for a beginner).** To see whether an address is filtered, ask it for a name that a filter answers differently (`mask.icloud.com`), and ask a second address, known to be filtered, at the same moment. Without that second one, the control, a wrong test looks like a result: the first name tried here is refused with and without filters.
**Docs.** AdGuard plan §0.17 (fourteenth review, order), `docs/API.md` §3.5, inventory §3.6 and §7, screens design §7.4 and §7.11, CLAUDE.md §9, handoff, `docs/phone-test.md` (one check more in the short run).
**Verified.** Live on the owner's throwaway account with real DNS requests: six servers made and deleted, devices of both kinds, password and API key; the website used signed in with every write aborted. The account compared equal to the copy made before; token and key are revoked and checked (401). **Not verified:** DNS-over-TLS, the way
Android asks (port 853 is closed here). Gate not run (owner; no code changed).
**Size.** unchanged.

**What to test on your phone**
Check 13 of the short run in `docs/phone-test.md`: nobody knows its result yet.

---

## 2026-12-25 — Docs: Slice 8.2 done; 8.8 Servers is next

**What.** Handoff (state, next: M1 for the owner, 8.8 Servers for a session), AdGuard plan §0.17, the 8.2 plan (what changed while building), PROJECT.md (how to add a setting that is neither a switch nor a list), `docs/API.md` §3.5, the inventory, `docs/phone-test.md` (new section T, 12 checks), CLAUDE.md (after adding a
function to an interface compile once with `--rerun`).
**Verified.** Gate from a clean build on the code of the entries before [run 2026-12-25, 16 min 49 s]: **1392 tests per flavor** (1350 before), none failed, lint no new issues, both release APKs, instrumented tests compile; R8's mapping keeps the settings DTO; the `foss` APK still contains nothing of the update check.
**Live through the app's own code** (page logic, registry and API calls) on a server made for it, with a password and with an API key: every answer, the TTL, all five switches, a refused value; then DNS requests: each answer and the TTL showed after 11–20 s, and a generated link was filtered from its first request, with the right name and type.
Server, devices and key deleted, `Default` compared equal, tokens and key checked (401).
**Size.** foss release APK 4,914,433 → **4,954,745** bytes (+40,312 for Slice 8.2 and the update check; clean builds).

**What to test on your phone**
The short run at the top of `docs/phone-test.md`, then section T. Checks 2 and 9 show something nobody knows yet: how a phone behaves when blocked sites answer REFUSED or NXDOMAIN, and whether a link works as Android's Private DNS.

---

## 2026-12-25 — Fix the review's findings about Advanced settings (Slice 8.2)

**What.** (1) **A link could still be handed out on an old "on":** after a refresh that failed, or when switching off got an unclear answer. Now a link needs AdGuard's own "on" from the last read; otherwise the row says "Couldn't be read". (2) The switch is asked again when the link generator
opens and when you come back to the app; the sheet closes if it is off. (3) A switch the app couldn't read says so instead of looking like "off". (4) A dialog can't pop up later by itself. (5) The TTL dialog says that adult websites keep their hour. (6) An IPv6 address with digits of another script
is refused in the dialog, not by AdGuard afterwards. (7) Group titles in the link generator and on Home are headings for TalkBack.
**Why.** An independent review (a separate reviewer, owner's request) looked for what the author doesn't see. Its two most important points were holes in the one rule this slice is about.
**How (for a beginner).** The page now remembers that its last read failed (`outdated`), and `linkState` has three answers: ready, off, unknown. It is a plain property of the page's state, so tests can check it without a screen.
**Left as it is:** a row doesn't show a spinner while it is saved; no AdGuard page does (for the ease-of-use check, 12c).
**Verified.** Five new tests; four mutation checks on the link rule, all caught. Ten tap-throughs on the final code in a throwaway copy, among them: offline with the sheet open, off elsewhere while the app was in the background, unknown switches. **Not verified:** gate (next entry), phone, TalkBack itself.
**Size.** measured after the slice.

**What to test on your phone**
Section T of `docs/phone-test.md`.

---

## 2026-12-25 — Fix: TalkBack offered rows that can't be tapped

**What.** A settings row that is switched off for now is announced as disabled. Before, TalkBack said "double-tap to activate", and nothing happened.
**Why.** The shared row ignores the tap itself, so nothing told Android about it. That goes for every page built from these rows, NextDNS's too: for example while another change is being saved.
**Verified.** In a throwaway copy the row's description for TalkBack was read before (not disabled) and after (disabled). Found by an independent review. **Not verified:** gate (after the slice), TalkBack itself.
**Size.** measured after the slice.

**What to test on your phone**
Section T of `docs/phone-test.md`, 11.

---

## 2026-12-25 — AdGuard: link generator (Slice 8.2 Task 4)

**What.** Settings → Advanced → **Link generator**: choose the type of a new device, the protocol and a name, and copy the link (for Android also the hostname that its Private DNS setting wants). The device adds itself to the server with its first request; nobody has to create it first.
**Why it can't be opened while "Connect devices automatically" is off:** AdGuard answers such a link then too, but without any filtering and without an error [live 2026-12-25]. The website hands it out all the same. If the switch is turned off elsewhere while the sheet is open, the sheet closes.
**Also different from the website:** the link is there while you type, without a "Generate" button and without asking AdGuard; the sheet says that a new device gets no answers at all when the plan has no room for it.
**How (for a beginner).** The sheet doesn't decide anything. `autoConnectLink` gets the switch, type, protocol and name and returns one of four outcomes (a sealed interface), and the sheet draws the one it gets.
**Verified.** In a throwaway copy, taps went through the real page and ViewModel with a stand-in for AdGuard: every answer, a wrong address, Cancel, turning the phone with a half-filled dialog, TTL 3601 and an empty field, Save while another change runs, the generator with the switch off, on,
and turned off meanwhile, copying. Rendered light, dark and with 200 % font. The pictures showed the Android hostname for every device type: fixed. **Not verified:** gate (after the slice), on a phone, TalkBack.
**Size.** measured after the slice.

**What to test on your phone**
Section T of `docs/phone-test.md`.

---

## 2026-12-25 — AdGuard: Advanced settings (Slice 8.2 Task 3)

**What.** Settings → **Advanced** for the AdGuard server you chose: how blocked domains are answered, how long devices remember that answer (TTL), three switches against ways around the server (iCloud Private Relay, Firefox, Chrome), **Log IP addresses**, and **Connect devices automatically**. With an API key too.
**Better than the website, on purpose:** it says that dangerous and adult sites always get AdGuard's own block page, whatever is chosen; that the three switches go on working while protection is off; that switching the address log off doesn't erase anything; and that an API key can't show the addresses.
**How (for a beginner).** What is open over the page is one value, an enum in `rememberSaveable`. Android can keep an enum when the phone is turned, so a dialog stays open with what was typed. The dialog closes only when the change was really started: `setValue` answers `false` while another one runs.
**Also:** group titles on the account and device pages are headings for TalkBack now.
**Verified.** Compiles; rendered in a throwaway copy: light, dark, API key, unknown values, 200 % font on a narrow phone. **Not verified:** the dialogs' taps (with the next entry), gate (after the slice), on a phone, TalkBack.
**Size.** measured after the slice.

**What to test on your phone**
Section T of `docs/phone-test.md`.

---

## 2026-12-25 — Refactor: shared pieces of the AdGuard pages (Slice 8.2, before Task 3)

**What.** A group with an explanation, a radio list, a chip for "one of a few" and an address with a copy icon moved from the screens that had them to the shared AdGuard parts. One copied group and one copied radio list are gone. Nothing looks or behaves differently.
**Why.** The Advanced page and its link generator need all four.
**Verified.** Compiles; rendered with the next entry. **Not verified:** gate (after the slice).
**Size.** measured after the slice.

**What to test on your phone**
Nothing.

---

## 2026-12-25 — AdGuard Advanced: the settings behind the page (Slice 8.2 Task 2)

**What.** The app can now change all seven Advanced settings of a server: five switches, the TTL (a number) and the answer for blocked domains (an answer with up to two addresses). Nothing visible yet.
**Why.** Until now a settings page knew only switches and lists. `AdGuardValueSetting` is the third kind, with the same promises: shown at once, only the changed field is sent, and what AdGuard says when it is read again decides.
**How (for a beginner).** The page keeps AdGuard's settings as one immutable object. A change makes a **copy** with one other value (`settings.copy(blockTtlSeconds = 60)`), and going back means putting the old value into it again. So no separate list of "changes on their way" is needed.
**Verified.** 15 tests, written first. Four mutation checks: three caught at once, the fourth showed a missing test (an answer that arrives after another server was chosen), now there. The other AdGuard settings tests unchanged. **Not verified:** gate (after the slice).
**Size.** measured after the slice.

**What to test on your phone**
Nothing yet.

---

## 2026-12-25 — Refactor: one way to change a single AdGuard setting (Slice 8.2, before Task 2)

**What.** "Show at once, write, read again, go back if it didn't happen" moved out of the switches' function into one of its own (`AdGuardServerSettingsPage.change`). Nothing behaves differently.
**Why.** Advanced has settings that aren't switches (a number, an answer with addresses). They need exactly the same steps, and two copies would drift apart.
**Verified.** The 705 AdGuard tests, unchanged. **Not verified:** gate (after the slice).
**Size.** measured after the slice.

**What to test on your phone**
Nothing.

---

## 2026-12-25 — AdGuard Advanced: rules for answers, TTL and links (Slice 8.2 Task 1)

**What.** The rules behind the coming **Advanced** page: which answers for blocked domains AdGuard accepts, which TTL, and how the link is written with which a new device adds itself to a server. Nothing visible yet.
**Why.** AdGuard refuses an empty address, stores `1.5` seconds as 1 and cuts a long name off, each without saying so in a way the app could show. So the app checks first.
**The rule that matters most:** no link unless "Connect devices automatically" is **known** to be on. While it is off, such a link still works, but without any filtering and without an error [live 2026-12-25].
**How (for a beginner).** `autoConnectLink` takes the switch as `Boolean?`: on, off, or not known. Kotlin makes the third case visible, and `autoConnect != true` treats it like off.
**Verified.** 14 tests, written first; six mutation checks, all caught. **Not verified:** gate (after the slice).
**Size.** measured after the slice.

**What to test on your phone**
Nothing yet.

---

## 2026-12-25 — Fix: the update check called any other version "new"

**What.** The `normal` version of the app reports an update only when GitHub has a really higher version. Drafts, pre-releases and tags like `nightly` don't count, and an answer the app can't read means "no update".
**Why.** Every tag that wasn't exactly the installed version was announced, an older one too, and only the newest entry of GitHub's list was looked at. An empty tag would have crashed the app (roadmap 2.4, open since 2026-11-23).
**How (for a beginner).** Versions are compared as three numbers. As text, "0.10.0" comes before "0.9.0", because "1" comes before "9". The rule is a plain function without Android in it (`newerReleaseVersion`), so tests can feed it every odd answer.
**Also:** an error answer, such as GitHub's "too many requests", no longer counts as an answer about versions.
**Left as it is:** the dialog shows once and not again until the app is up to date, so somebody who skips 0.2.0 isn't told about 0.3.0. The `foss` version still never asks.
**Verified.** Seven tests, written first; four mutation checks, all caught. **Not verified:** gate (after Slice 8.2), a real release (there is none yet), phone.
**Size.** measured after the slice.

**What to test on your phone**
Nothing yet: it needs a published release.

---

## 2026-12-25 — Docs: thirteenth plan review; plan for Advanced (8.2)

**What.** A plan for the next AdGuard page, **Advanced** (`docs/superpowers/plans/2026-12-25-adguard-advanced.md`), the review it came from (AdGuard plan §0.17, AA1–AA9), the measured facts (`docs/API.md` §3.5 "Advanced settings, measured" and "Servers, measured"), and corrections in the
screens design §7.5, the inventory, CLAUDE.md, PROJECT.md and the handoff. No code.
**Why.** The design was wrong or silent in six places. The two that matter: a server has no answer "AdGuard's block page"; and a link for automatic connection, used while its switch is off (AdGuard's default), gives a device normal but **unfiltered** answers without any error. The update check
(roadmap 2.4) is no longer "any time" but the first commit of the next session.
**Verified.** Live on the throwaway account: a server and devices made for it, answers read with real DNS requests, the website's page used with every write stopped. Afterwards: made server and devices deleted, the settings of `Default` equal to the copy from before, tokens revoked and checked (401).
"Android 1" was moved to `Default` and `probe-logs` deleted, as the owner allowed. CI green on `75b78a5`. **Not verified:** links over DNS-over-TLS (port 853 is closed here); what Android does with REFUSED or NXDOMAIN; gate not run (owner; no code changed).
**Size.** unchanged.

**What to test on your phone**
Nothing new.

---

## 2026-12-25 — Docs: Slice 8.4 done; 8.2 Advanced is next

**What.** Handoff (state, next: M1 for the owner, 8.2 Advanced for a session), AdGuard plan §0.17, the 8.4 plan (what changed while building), PROJECT.md (how to ask before a risky change), `docs/API.md` §3.5 (the number that freezes a server), the inventory, the screens
design, `docs/phone-test.md` (new section S, 13 checks), CLAUDE.md (stored isn't in force: a live check ends with a real DNS request).
**Verified.** Gate from a clean build on the code of the entry before [run 2026-12-25, 10 min 53 s]: **1350 tests per flavor** (1295 before Slice 8.4), none failed, lint no new issues, both release APKs, instrumented tests compile; R8's mapping keeps the DTO class.
**Size.** foss release APK 4,858,969 → **4,914,433** bytes (+55,464 for Slice 8.4; clean builds).

**What to test on your phone**
The short run at the top of `docs/phone-test.md`, then section S. Checks 9 and 10 show something nobody knows yet: what Android does when the server refuses this phone.

---

## 2026-12-25 — Fix the review's findings about Access settings (Slice 8.4)

**What.** (1) A paste with more entries than your plan has room for is stopped in the dialog, with the number that fits; before, AdGuard refused it and the text was gone. (2) The question before a lockout names the entry or rule that would be deleted. (3) `||münchen.de` and
the like are refused instead of stored without effect; `||example.com.^` loses its final dot. (4) More ways to write a rule for AdGuard's API are recognised: `|api…^`, `api…$important`, names with `*`, lines of a hosts file. (5) TalkBack reads the reason with the field.
**Why.** An independent review (a separate reviewer, owner's request) looked for what the author doesn't see. It found nothing critical; ten points, each checked in the code first. Nine are fixed, two of them in the entries before.
**Left as it is:** "Undo" in Logs doesn't ask about a lockout: it goes back to how it was a moment ago. Rotation closes an open dialog, as on the other AdGuard pages.
**Verified.** Tests first; mutation checks caught. One test proved less than its name (the late answer it was about never arrived): now it does. All tap-throughs again on the final code, two new ones. **Not verified:** that AdGuard matches each of the forms in (4) (then the question
is one too many); gate (after the slice), phone.
**Size.** measured after the slice.

**What to test on your phone**
Section S of `docs/phone-test.md`.

---

## 2026-12-25 — Fix: a saved change could vanish from an AdGuard settings page

**What.** When AdGuard accepted a change to a list but couldn't be read afterwards, the change stays on screen until the next read that works, also when another change fails or is saved in between. **User rules** shows it now too: before, the page went back to the old list without
a word. A side effect there: a new or deleted rule shows at once, as on Blocklists and Access settings.
**Why.** That is exactly what happens when a change cuts this phone off: AdGuard has it, but doesn't answer any more. The page must not pretend that nothing is stored, or nobody finds the entry to delete.
**How (for a beginner).** The page keeps AdGuard's last answer and, beside it, the changes that answer doesn't know yet (`pending`). It was one change, now it is a list; `fold` applies them one after the other to the last answer. A fresh answer empties the list.
**Verified.** Four tests, written first; four mutation checks that put the old behaviour back, all caught. In a throwaway copy through the real page: cut off, the entry is there, and it can be deleted. **Not verified:** gate (after the slice), phone.
**Size.** measured after the slice.

**What to test on your phone**
Section S of `docs/phone-test.md`, 9.

---

## 2026-12-25 — Fix: long dialog texts were cut off with a large font

**What.** A dialog that only shows a text scrolls when the text doesn't fit.
**Why.** Material's `AlertDialog` cuts off what doesn't fit. On a small phone with 200 % font the question before a lockout lost its last sentence, the one that says how to get back. ADNS's shared `BaseDialog` is behind every confirmation, so all of them gain.
**How (for a beginner).** Only dialogs without their own content get the scroll: forms scroll their fields themselves, and Compose doesn't allow a scrolling column inside another one that scrolls the same way (it would have no height to work with).
**Verified.** Rendered before and after at 360 × 640 dp and 200 % font; found by an independent review. **Not verified:** gate (after the slice), phone.
**Size.** measured after the slice.

**What to test on your phone**
Largest font: Settings → User rules → the bin. The whole text can be reached.

---

## 2026-12-25 — AdGuard Access: refuse network numbers that freeze the server (Slice 8.4, found in the live check)

**What.** An AS number above 2147483647 can't be added, with the reason; one that is stored already (from the website) is named on top of the Access page, with "Delete the entry".
**Why.** AdGuard's API and website accept such a number and say "saved". But from then on AdGuard's DNS servers take over **no change at all** to this server: not the Access settings, and not a new user rule either, until the entry is deleted [live 2026-12-25]. Private
networks really use numbers above 4.2 billion, so somebody could type one.
**How (for a beginner).** 2147483647 is 2³¹ − 1, the largest value of a signed 32-bit number (`Int.MAX_VALUE`). AS numbers go up to twice that. The likely cause is that somewhere behind the API a number is kept in a type that is too small (a guess: only AdGuard can know).
**Found by** checking twice: every step through the app's own code had worked, the entries were stored, the page showed them; only the DNS requests that should have been refused were still answered.
**Verified.** Boundary measured with real requests: 2147483647 works, 2147483648, 4200000000, 4294967293 and 4294967294 don't; malformed domain rules have no such effect. Test and two mutation checks. **Live through the app's own code**, with a password and with an API
key: entries in each list, five at once, changes from outside that survive, edit, delete, both switches, the limit (nothing of a paste of 100 stays); then DNS requests for what the forms cover. Everything put back and compared equal, device and key deleted, tokens revoked and
checked (401). **Not verified:** gate (after the slice), phone.
**Size.** measured after the slice.

**What to test on your phone**
Section S of `docs/phone-test.md`.

---

## 2026-12-25 — Fix: a user rule could cut DNS Hub off from AdGuard (Slice 8.4 Task 5)

**What.** On **User rules** and in the details of a request in **Logs**, a change that would block `api.adguard-dns.io` is asked about first, with the way back: "Cut DNS Hub off from AdGuard?". That goes for a new or edited rule, switching a rule or all user rules on, "Block
domain", "Create rule", and deleting the exception that kept the address reachable. Everything else works as before, without a question.
**Why.** With Private DNS on, DNS Hub finds AdGuard through the very server it configures. Its own requests stand in Logs, so "Block domain" on `api.adguard-dns.io` was one tap away, and afterwards the app couldn't undo it [live 2026-12-24].
**How (for a beginner).** The check runs the same pure function that would change the list (`addUserRule`, `removeUserRule`, …) on a copy and compares: could the address be reached before, and after? So the check can't disagree with what is really done.
**Known limits.** A pattern (`/adguard/`) or a line in hosts format isn't recognised: only AdGuard can tell what it matches. "Undo" in Logs doesn't ask: it only goes back to how it was.
**Verified.** Five tests written first; four mutation checks, three caught at once, the fourth showed a missing test (the exception is edited into something else), now there. In a throwaway copy, taps went through both real screens: Cancel keeps the dialog and the text,
Continue saves and closes both. **Not verified:** gate (after the slice), on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section S of `docs/phone-test.md`, the last checks.

---

## 2026-12-25 — AdGuard: Access settings (Slice 8.4 Task 4)

**What.** Settings → **Access settings**, the website's page of that name for the server you chose: its switch, "Block known scanners", "Access rules added: 3 of 100", and the three lists **Allowed clients**, **Disallowed clients** and **Disallowed domains**. "+" adds one
entry or a pasted list, a tap edits, the bin deletes. With an API key too.
**Better than the website, on purpose:** every entry says what it covers ("Only this name, not its subdomains"), with the wider form one tap away; entries that would do nothing are refused with the reason; each change is saved at once on the list as AdGuard
has it now, so nothing added elsewhere is lost; and before a change that would lock out this phone or DNS Hub itself, the app asks and says how to get back.
**Not taken over:** the link to AdGuard's article about filtering rules, and "Upgrade" beside the counter (payment stays on the website).
**How (for a beginner).** Two dialogs can be open at once: the one you type in, and the question above it. The screen keeps the change as a **value** (`asking`) while the question is open. "Cancel" only forgets that value, so the dialog below is still there
with your text; "Continue anyway" makes exactly that change and closes both.
**Verified.** Rendered in a throwaway copy: light, dark, 200 % font on a narrow phone, empty, off, unknown lists, and each dialog. There, taps went through the real screen and ViewModel: three lines at once (one already stored), a wrong line, the wider
form, edit, delete, the question with Cancel (the text stays) and Continue, an allowed client while everybody else is disallowed (one question, not two), switching on with a risky entry stored, the limit. **Not verified:** gate (after the slice), on a phone, TalkBack.
**Size.** measured after the slice.

**What to test on your phone**
Section S of `docs/phone-test.md`.

---

## 2026-12-25 — AdGuard Access: switches, counter and the page's state (Slice 8.4 Tasks 2 and 3)

**What.** Two rows in `AdGuardSettingRegistry` (Access settings on or off, Block known scanners), `accessRulesUsage()` for "Access rules added: 3 of 100", and `AdGuardAccessViewModel`: the three lists, checking what is typed, whether a change is
risky, and making it. Works with an API key too. Nothing visible yet.
**Why.** See Task 1.
**How (for a beginner).** A risky change needs a question in between, so the ViewModel offers two steps: `risk(change)` looks and changes nothing, `apply(change)` does it. The change itself is a value (`AdGuardAccessChange`), so the screen can keep
it while the question is open and hand over exactly the same one after "yes".
**Verified.** Tests first: 13 for the ViewModel, 3 for the rows and the counter. Five mutation checks: four caught at once, the fifth showed a missing test (state of the switch unknown), now there. **Not verified:** gate (after the slice), phone.
**Size.** measured after the slice.

**What to test on your phone**
Nothing yet.

---

## 2026-12-25 — AdGuard Access: what an entry means, and what locks out (Slice 8.4 Task 1)

**What.** `domain/adguard/AdGuardAccess.kt`: reads one entry or a pasted list, writes it the way AdGuard understands it (`1234` → `AS1234`, `münchen.de` → `xn--mnchen-3ya.de`, no final dot), refuses what would do nothing (`*`, `https://…/`), says what
a stored entry covers, and recognises a change that would lock out this phone or DNS Hub itself. Nothing visible yet.
**Why.** AdGuard stores nearly anything without a word, and the website doesn't say that `example.com` doesn't cover `www.example.com`. And one wrong entry can cut the app off from undoing it.
**How (for a beginner).** The check for "locks out" doesn't look at the entry you add, but at the state **before and after** (`accessRisk(before, after, …)`). That way it also notices switching Access on with such an entry already stored, or deleting the
exception that kept your phone in, without a rule for each button. All of it is plain Kotlin without Android, so 27 tests run in a fraction of a second.
**Verified.** Tests written first; 11 mutation checks, ten caught at once, the eleventh (comparing names without the dot between them) showed a missing test, now there. **Not verified:** the highest allowed network number (4294967294); gate (after the slice), phone.
**Size.** measured after the slice.

**What to test on your phone**
Nothing yet.

---

## 2026-12-25 — Refactor: the rule counter in one place

**What.** The "Rules added: 7 of 100" of User rules is read by its own small class, `AdGuardRulesCounter`, and its types are no longer named after User rules (`AdGuardRulesUsage`). Nothing changes on screen.
**Why.** The Access page (Slice 8.4) has the same counter with the same traps: never another account's number, never "0 of 0" when it can't be read. One copy means one place to get that right.
**How (for a beginner).** The class gets its ViewModel's `CoroutineScope` instead of making one, so its request is cancelled together with the page (*structured concurrency*).
**Verified.** `AdGuardUserRulesViewModelTest` and `AdGuardAccountReadsTest` pass unchanged but for the names. **Not verified:** gate (after the slice), phone.
**Size.** measured after the slice.

**What to test on your phone**
Nothing new.

---

## 2026-12-24 — Docs: twelfth plan review; plan for Access (8.4)

**What.** `docs/superpowers/plans/2026-12-24-adguard-access.md` (Slice 8.4), AdGuard plan §0.17 (findings Z1–Z8, its order table edited), `docs/API.md` §3.5 (what Access entries really do), corrections in the inventory (§3.12) and the screens
design (§7.10), CLAUDE.md (the app sits behind the server it configures), handoff. No code.
**Why.** The next step, 8.4, was right, its description wasn't. The most important finding also concerns pages that are already built: a user rule for `adguard-dns.io`, one tap away in Logs, cuts DNS Hub off from AdGuard.
**How (for a beginner).** With Private DNS on, every app on the phone asks **your AdGuard server** where a name lives, DNS Hub included. If that server is told to refuse `api.adguard-dns.io`, the app can't find AdGuard any more, so it can't take the
rule back either: like locking the door with the key inside. The way out is to switch Private DNS off, remove the rule and switch it on again, and the app should say so **before** the door closes.
**Verified.** Live, throwaway account, a temporary device on `Default`, real DNS requests over DoH [run 2026-12-24]: 13 domain entries against 22 names, twice; clients by network and by range, with and without exceptions; the master switch; ten
spellings; the limit across two servers. The website's page used signed in, every write aborted. Both servers put back and compared equal, device deleted, token revoked and checked (401). CI green on `b43b469`; spec still v1.17.4.
**Not run:** gate and build (docs only; the owner wants them after the implementation). **Not verified:** what Android shows when this phone is refused (Private DNS uses port 853, which the sandbox can't use).
**Size.** no code change.

**What to test on your phone**
The short run at the top of `docs/phone-test.md`. Until the fix, don't block `adguard-dns.io`; if it happened, switch Private DNS off, remove the rule, switch it on.

---

## 2026-12-24 — Docs: Slice 9b done; 8.4 Access is next

**What.** Handoff (state, next: M1 for the owner, 8.4 Access for a session), AdGuard plan §0.17, the 9b plan (what changed while building), PROJECT.md, the screens design, the inventory, `docs/API.md` (the website's top companies skip those without a
name; the log since the full hour has exactly as many requests), CLAUDE.md (gate numbers; a number and its way to Logs count the same time).
**Verified.** Gate from a clean build on the code of the entry before [run 2026-12-24, 13 min 49 s]: **1295 tests per flavor** (1235 before Slice 9b), none failed, lint no new issues, both release APKs, instrumented tests compile; R8's mapping keeps the
new DTO classes.
**Size.** foss release APK 4,834,572 → **4,858,969** bytes (+24,397 for Slice 9b; clean builds).

**What to test on your phone**
The short run at the top of `docs/phone-test.md`; then section Q, 17–26, and **Last hour** on Home.

---

## 2026-12-24 — Fix: Home's "Last hour" opened too few requests in Logs

**What.** On an AdGuard account's Home with "Last hour", **Blocked** opens Logs from the full hour on that the number counts from, not only the last sixty minutes.
**Why.** Home's last hour is AdGuard's official one, which starts at a full clock hour. The log was asked for sixty minutes, so it showed fewer requests than the number tapped. Found while fixing the same on the Stats pages.
**Verified.** Test first (failed, then passed). The same rule live on the Stats pages: a row of 87 opens 87 requests, before it 42. **Not verified:** on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section R of `docs/phone-test.md`: choose **Last hour**, tap **Blocked**: Logs says "From …" with a full hour and shows as many blocked requests.

---

## 2026-12-24 — Fix the findings of the review and the live check (Slice 9b)

**What.** (1) Pulling the Stats tab down, or coming back to it, also forgets the rows kept for its pages: they could open hours old under a card with new numbers. After a refresh on a page no other period shows older numbers. (2) Back from a country's
companies the destinations are there at once, at the same place, and are refreshed quietly. (3) "Last hour" from the official API counts since a full hour, but its numbers opened only the last sixty minutes in Logs: now since then, on the tab too
(API key). (4) "Top requested / blocked company" is left out when it isn't the first of the list below. (5) Without a company's id the sheet blames the API key only if there is one. (6) Two `toString()` could have printed visited sites.
**Why.** Four of them break the promise of these pages: the number you tap is the number you get.
**How (for a beginner).** A **cache** keeps answers so that going back is instant. The hard part is to know when they are too old. Here: throw them away when the tab is read anew; but when only a page was refreshed, mark the others as `old`, show them at once and
read them again behind the scenes. Throwing them away there would have emptied the list, and with it the place you had scrolled to.
**Verified.** (1), (2), (3), (5), (6) come from an independent review (a separate reviewer, owner's request), each checked in the code first; (4) from the live check: the website said "Google" (5 blocked) above `tiktok.com` (10). Eight tests failed
first (the wording of (5) has none). Nine mutation checks: eight caught at once, the ninth showed a missing test, now there. **Live through the app's own code** [run 2026-12-24], with a password and with an API key: for seven questions (periods, a server, a country, "Unknown destination") companies and
destinations add up to the tab's total (18,756 requests of 90 days in 316 and 26 rows), and the cards are the first five rows; twelve taps compared with the log, counted request by request: ten equal, two off by 1 and 4 of 353 and 167 (the period moves
between two calls). For (3): a "Last hour" row of 87 opens 87 requests, before it 42. Key deleted, token revoked, both checked (401).
**Not verified:** on a phone, TalkBack.
**Size.** measured after the slice.

**What to test on your phone**
Section Q of `docs/phone-test.md`, 17–26.

---

## 2026-12-24 — AdGuard Stats: Companies and Traffic destination pages (Slice 9b Task 4)

**What.** In the Stats tab, *Top companies* and *Top destinations* end with "See all companies" and "See all destinations". They open the website's two other statistics pages: every company, most requests or most blocked first, with the kinds of requests of
the first one; every destination with its share. A tap on a row opens a sheet: requests, blocked, the domains asked for and blocked most, each leading to exactly those requests in Logs; for a destination also its companies. Period and
filters are the tab's. With an API key too, except the card on top; there the sheet says why a company with a name can't open Logs.
**Why.** Parity with the website (D23), and the way back from a surprising number to its cause.
**Different from the website, on purpose:** a list instead of a map; one sheet instead of six small links per row; the period isn't lost on the way to Logs; a company without a name opens its own requests, not the whole log; "See all destinations"
says what the website's "Traffic destination" link does.
**How (for a beginner).** While one page slides away and the next comes in, Compose draws **both** for a moment, but there is only one state. So each page keeps the last state that was its own (`remember { arrayOf(state) }`), or the old page would
flash the new one's rows. And the open sheet remembers its row's **key**, a `String`: that survives a rotation, and if the row is gone after a refresh, the sheet closes.
**Verified.** Rendered in a throwaway copy: both pages, light, dark, 200 % font, loading, offline, empty, cut, old numbers on their way, API key, all sheets. That showed five things no test had: bars of different length for equal shares, a stray dot
at their end, "Blocke-d" and "Advertisin-g" at 200 %, a button without room for two lines. Fixed. There, taps went through the real screen and ViewModels: sort (no request), sheet → Logs → back to the same row, Back sheet → page → tab,
rotation, API key. The site of a company without a name, checked with OkHttp's real list. **Not verified:** on a phone, TalkBack, the real tab bar.
**Size.** measured after the slice.

**What to test on your phone**
Section Q of `docs/phone-test.md`, 17–26.

---

## 2026-12-24 — AdGuard Stats: state of the two pages (Slice 9b Task 3)

**What.** The Stats tab's ViewModel can open a page on top of the tab: *Companies*, *Traffic destination*, or the companies of one destination. A page shares the tab's period and filters; only what is on screen is asked. Nothing visible yet.
**Why.** See Task 2.
**How (for a beginner).** Page and tab have one question but two answers, so each can be older than the other. The ViewModel remembers what the tab asked last (`asked`). When the page closes it compares: another question → ask; the same → do
nothing; the page was pulled down meanwhile → refresh quietly. The reading of the pages is a plain class (`AdGuardStatsPages`) that writes into the same `StateFlow`, so the ViewModel stays readable and the tests go through it.
**Verified.** 21 new tests. 16 mutation checks: 13 caught at once. One survivor showed a missing test: without it, rows kept for one account could have been shown for another one with the same server id. The other two showed
lines that weren't needed; they are gone. Both rules checked again: caught. **Not verified:** gate (after the slice), phone.
**Size.** measured after the slice.

**What to test on your phone**
Nothing yet.

---

## 2026-12-24 — AdGuard Stats: the complete lists of companies and destinations (Slice 9b Task 2)

**What.** `AdGuardStatsLists.kt` (rows, the two orders of the website) and `AdGuardStatsListReads.kt`: every company from the website or, with an API key, from the official API; every destination from the official API for everybody. A row
can now also lead to only its blocked requests (`forStatsPick(…, onlyBlocked)`). Nothing visible yet.
**Why.** The pages behind the two cards. AdGuard gives up to 1,000 rows at once and 90 days had 316 companies, so a list is read completely: sorting then asks nothing and works for every sign-in.
**How (for a beginner).** Above 1,000 rows AdGuard sends a **cursor**, a bookmark for the next page. The app follows at most five, because a server that kept sending bookmarks would keep it busy forever. If a later page
fails, the rows so far stay, and `complete = false` remembers that some are missing: a list that is cut must never look finished.
**Verified.** 17 tests written first; nine mutation checks, all caught. The rule that finds the next page is shared with the log now. **Not verified:** more than 1,000 real companies; gate (after the slice), phone.
**Size.** measured after the slice.

**What to test on your phone**
Nothing yet.

---

## 2026-12-24 — Fix: AdGuard Stats showed wrong companies and destinations (Slice 9b Task 1)

**What.** *Top companies* now has the companies AdGuard has no name for too, by their site (`signal.org`), with an API key as well; there a tap on such a row now opens Logs. *Top destinations* has the right countries and numbers.
"Last hour" keeps the website's destinations.
**Why.** The website's own Statistics page is wrong in these two cards, and the app copied it (built 2026-12-23). In one day 917 of 1,737 requests were in no row, the third and fourth biggest company among them; Bangladesh (478) stood
where India (553) belongs.
**How (for a beginner).** The page still comes in one request; two small ones are now sent **at the same time** (`coroutineScope { async { … } }`), so nobody waits longer. If one of the two fails, the website's own card stays: an extra
request may make a page better, never worse. A company without a name is recognised by the part of its address somebody registered; which part that is (`bbc.co.uk`, not `co.uk`) says a public list that OkHttp already brings along.
**Verified.** Nine tests failed first, then passed; seven mutation checks, all caught. **Not verified:** gate (after the slice), phone.
**Size.** measured after the slice.

**What to test on your phone**
Section Q of `docs/phone-test.md`, 2 and 13.

---

## 2026-12-24 — Docs: eleventh plan review; plan for Companies and Destinations (9b)

**What.** `docs/superpowers/plans/2026-12-24-adguard-companies-destinations.md` (Slice 9b), AdGuard plan §0.17 (findings X1–X6, its order table edited), `docs/API.md` §3.3 "Companies and destinations, measured",
corrections in the inventory (§3.3, §3.4, §7) and the screens design (§7.12), CLAUDE.md (equal totals don't make equal rows), PROJECT.md, handoff. No code.
**Why.** The next step was "checkpoint M1", which only the owner can do; the next step for a session is 9b. Its description was wrong: it planned page-by-page loading, no "blocked first" for API keys, and destinations from a
call that misses a third of the requests. And the check found a **defect in the Stats tab** built the day before: *Top companies* leaves out companies AdGuard has no name for, *Top destinations* can name a wrong country.
**How (for a beginner).** The tab was tested by comparing totals: 1,737 requests here, 1,737 there. But a list can be wrong while the total next to it is right, because the two come from different places. The test that finds it
adds up the **rows**: 820 is not 1,737.
**Verified.** Live, throwaway account, reads only [run 2026-12-24]: both sources for five periods, a server, a device and countries; paging with 50 and 200 rows; the website's two pages used signed in, every request but GET
aborted. The site of a company without a name, derived with OkHttp's own suffix list: right for 264 of 269. Both tokens revoked and checked (401). CI green on `1c4a9ec`; spec still v1.17.4. The
throwaway account's e-mail and password are in no file and in none of the 458 commits. **Not run:** gate and build (docs only; the owner wants them after the implementation). **Not verified:** more than 1,000 companies.
**Size.** no code change.

**What to test on your phone**
The short run at the top of `docs/phone-test.md`. It needs no new build. The two wrong cards are known; no need to report them.

---

## 2026-12-24 — Docs: Slice 6.2 done; checkpoint M1 is next

**What.** Handoff (state, next: the short phone run, then the merge), AdGuard plan §0.17, PROJECT.md, the screens design, the inventory, `docs/API.md` (measured delays, API keys), CLAUDE.md (gate numbers; what a surviving
mutation means; how a change and a read may overlap).
**Verified.** Numbers from the gate of the entry before.
**Size.** no code change.

**What to test on your phone**
The short run at the top of `docs/phone-test.md`: checkpoint M1 waits for it.

---

## 2026-12-24 — Fix the review's findings about protection (Slice 6.2)

**What.** On Home: an old answer that arrives during a change is dropped; switching something **on** reads all switches again before anything is said; known to be off stays off after an unclear answer; "Saved. It has no
effect …" instead of the website's sentence that sounds like a failure. On a device's page: the switch moves at once but the words wait, an old answer can't undo a change (name, type and server too), and "Protection is enabled"
is said only when device, server and account are known to be on. In airplane mode a switch simply goes back: what was never sent can't have changed anything.
**Why.** An independent review (a separate reviewer, owner's request) and the promise of this slice: never say "protected" without knowing it.
**How (for a beginner).** A **race** is when two things run at the same time and the result depends on which one ends last. Here a slow read from before a change could end after it. The cure: cancel the old read and read again
later. And a lesson: a line was removed because no test failed without it. The line was needed; the test was missing.
**Verified.** Thirteen new tests; ten of them, and one changed one, failed first, the other three pin what already worked. Nine mutation checks, all caught. **Live through the app's own code** [run 2026-12-24]: server, device and account off and on with a password, server and
device with an API key; after each step the state equals what AdGuard has stored (read separately); real DNS requests followed after 12 s (off) and 15 s (on); the account's switch isn't offered with a key. Everything put back and
compared equal, key deleted, token revoked, both checked (401). Rendered and clicked through again. Gate from a clean build: **1235 tests per flavor** (1188 before Slice 6.2), lint no new issues, both release APKs, instrumented tests compile.
**Not verified:** on a phone, TalkBack.
**Accepted:** a settings row with a switch is two stops for TalkBack on every settings page, also the account's switch here (step 12c).
**Size.** foss release APK 4,809,760 → **4,834,572** bytes (+24,812 for Slice 6.2; clean builds).

**What to test on your phone**
Section R of `docs/phone-test.md`, 16–22.

---

## 2026-12-24 — AdGuard device page: say when the server or account is off (Slice 6.2 Task 4)

**What.** Under a device's Protection switch the page says "Has no effect now: protection is disabled for the whole account" or "… on the server Kids".
**Why.** AdGuard goes on calling a device "enabled" while its server or the whole account is off, and the page repeated that. Since Home has those switches, the app itself can cause it.
**How (for a beginner).** The servers were read by this page anyway; only the account's switch is one more request, sent together with the others, and never with an API key (AdGuard's private calls refuse keys).
**Verified.** Four new tests written first; three mutation checks caught; rendered. **Not verified:** on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Section R of `docs/phone-test.md`, 19.

---

## 2026-12-24 — AdGuard Home: protection switches (Slice 6.2 Task 3)

**What.** Home switches AdGuard's protection: for the **whole account** right under its name, for **each server** on its card, and "Enable protection" on the red status card for whichever switch is off (it led to the
website or the device page before). The account asks first, a server offers "Undo". With an API key there is no account switch, and a line says why. If AdGuard refuses the account's switch, the message offers its website.
**Why.** The website's Home has these switches. It asks nothing, though: one wrong tap there ends the filtering on every device of the family.
**How (for a beginner).** `Modifier.toggleable` turns a whole line into one switch: a finger may hit the text too, and TalkBack reads one thing, "Protection is enabled, Main, switch, on", instead of a text and a nameless switch.
**Verified.** Rendered in a throwaway copy: on, account off, server off, API key, not known, dashboard-only, sideways, dark, 200 % font, dialog, both messages. There, taps went through the real screen and ViewModel: question,
cancel, disable, "Enable protection", undo, refused. Looking at it changed one thing: "Protection is enabled" under a red "disabled on the server Main" contradicted it, so the account's switch names its scope. A message
left on Home is gone after a visit to Settings, where the switch may have changed (test failed first). **Not verified:** on a phone, TalkBack.
**Size.** measured after the slice.

**What to test on your phone**
Section R of `docs/phone-test.md`, 16–21.

---

## 2026-12-24 — Refactor: one snackbar place for the tabs (Slice 6.2 Task 3)

**What.** The Logs tab's place for messages, above the floating tab bar, is `ui/components/TabSnackbarHost.kt` now. Behaviour unchanged.
**Why.** Home needs the same place for "Undo".
**Verified.** Moved without a change; compiled. **Not verified:** on a phone.
**Size.** measured after the slice.

**What to test on your phone**
Nothing new.

---

## 2026-12-24 — AdGuard Home: switch protection (ViewModel, Slice 6.2 Task 2)

**What.** `AdGuardHomeViewModel` changes protection: account (asks before off), server (with an undo), the phone's device. One change at a time; the switch moves at once, everything that is *said* waits until AdGuard was
asked again. Messages: changed, failed (for the account with the way to the website), not confirmed. Nothing visible yet.
**Why.** See Task 1.
**How (for a beginner).** The state has one field, `saving`, for the change under way. A switch shows `saving` if there is one, else the stored value; sentences use only the stored value. When the answer comes, `saving` is
cleared and the stored value updated. A failed change has nothing to undo, because the stored value never changed.
**Verified.** 19 new tests against a small fake AdGuard that remembers what it was told, so "accepted but nothing happened" and "error but it happened" can be tried; the 32 older Home tests still pass. 13 mutation checks caught; one
more showed that cancelling an old read was never needed (it is read again anyway), so that line is gone. **Not verified:** gate (after the slice), phone.
**Size.** measured after the slice.

**What to test on your phone**
Nothing yet.

---

## 2026-12-24 — AdGuard protection: rules and the account's switch (Slice 6.2 Task 1)

**What.** `AdGuardProtection.kt`: the three switches as targets, what is known after a change (`protectionAfterChange`), what is said about a server (`adGuardServerProtection`). `PUT account/settings` with only
`protection_enabled` (`setAccountProtected`): the app's **first write to the website's private API**. The server's switch is a registry row. Nothing visible yet.
**Why.** Home needs to switch protection without ever promising more than AdGuard confirmed.
**How (for a beginner).** Gson, the library that turns Kotlin objects into JSON, leaves out fields that are `null`. AdGuard answers "200 OK" to a change without fields. Together a mistake would look like a success, so
the field is a `Boolean`, not a `Boolean?`: the compiler then refuses to forget it.
**Verified.** Tests first; the exact body and path, refused and offline answers, and a write repeated unchanged after a token refresh. Four mutation checks, all caught. **Not verified:** gate (after the slice), phone.
**Size.** measured after the slice.

**What to test on your phone**
Nothing yet.

---

## 2026-12-24 — Docs: tenth plan review; plan for the switches on Home (6.2)

**What.** `docs/superpowers/plans/2026-12-24-adguard-home-switches.md` (Slice 6.2), AdGuard plan §0.17 (findings W1–W8, its order table edited), `docs/API.md` §3.3 "Protection switches, measured",
corrections in the inventory and the screens design (§7.3), a **short run** at the top of `docs/phone-test.md`, handoff. CLAUDE.md: a 200 is no proof of a write, live checks put things back in a
`finally`, §15 points to the plan instead of repeating it. No code.
**Why.** The next step was right, its description had gaps: the website asks nothing before switching a whole account off, AdGuard answers 200 to a change it didn't make, and the device page would claim
"Protection is enabled" while the account is off. And the phone run never happened: its script has 196 checks.
**How (for a beginner).** A switch should move at once when tapped, but "protected" must wait for the answer. So the app keeps two things apart: what was tapped (one change under way) and what AdGuard said (the
stored values). The switch shows the first, every sentence the second. If the change fails, the first is thrown away and nothing has to be undone.
**Verified.** Live, throwaway account [run 2026-12-24]: each switch off and on with real DNS requests from temporary devices (deleted); wrong request bodies; the website's Home used signed in with the account off,
its requests recorded; its code read. Settings of account, servers and devices compared equal afterwards; token revoked and checked (401). CI green on `3c9737a`; spec still v1.17.4, still 128 operations; none
of the app's 35 official operations is deprecated. **Not run:** gate and build (docs only; the owner wants them after the implementation). **Not verified:** the delay beyond one or two measurements per
switch; the short run itself (no phone).
**Went wrong:** a failed step left the throwaway account's protection off for about a minute, "Android 1" included; switched on again and checked.
**Size.** no code change.

**What to test on your phone**
The short run at the top of `docs/phone-test.md`. It needs no new build.

---

## 2026-12-24 — Docs: Slice 6.1 done

**What.** Handoff (state, next task: 6.2 the switches on Home), AdGuard plan §0.17, PROJECT.md, the screens design, the inventory, CLAUDE.md (gate numbers, what may be called "protected").
**Verified.** Numbers from the gate of the entry before.
**Size.** no code change.

**What to test on your phone**
Nothing new.

---

## 2026-12-24 — Fix Home's review findings (Slice 6.1)

**What.** Six fixes: a known "protection off" no longer turns into "Goooodbye, Ads!" when the next read fails; "protected" needs all three switches from the same read; back from the website Home asks again at once; numbers of the
old period are always marked; "Last hour" and its servers add up; nothing scrolls under the clock, and Home's title stands where the other tabs' do. The status is right under the switch now, above the tab bar.
**Why.** The first five come from an independent review (a separate reviewer, owner's request) and the live check. Two of them broke the very promise of this page: never to say "protected" without knowing it.
**How (for a beginner).** "Not known" isn't the same in both directions. If we knew "off" and can't read again, "off" is still the careful answer; if we knew "on", it isn't. So `accountOn` keeps `false` and
forgets `true`.
**Verified.** Each fix with a test that failed first, except the layout, which was rendered with a simulated status bar of 40 dp (title at the same height as in Stats: 122). Six mutation checks, all caught. **Live through the
app's own code** [run 2026-12-24]: 24 hours to 90 days equal to the website's Home for the account and both servers, the same with an API key; account, device and server switched off one by one and back: each recognised,
the account's not with an API key, which never says "protected"; settings compared equal; API key deleted, token revoked, both checked (401).
Gate from a clean build: **1188 tests per flavor** (1129 before Slice 6.1), lint no new issues (one old baseline issue is gone), both release APKs, instrumented tests compile.
**Not verified:** on a phone, TalkBack, the navigation between the real tabs.
**Accepted:** while Home reads again after a visit to Settings (about a second) the old status is still shown; Back from "Open device" leads to the device list, not to Home.
**Size.** foss release APK 4,784,232 → **4,809,760** bytes (+25,528 for Slice 6.1; clean builds).

**What to test on your phone**
Section R of `docs/phone-test.md`.

---

## 2026-12-24 — Dashboard-only mode has a Home for AdGuard accounts (Slice 6.1 Task 6)

**What.** Without the permission to change Private DNS, an AdGuard account's app now opens on Home: usage, numbers and servers, without the switch. NextDNS accounts and signed-out ones open on Settings as before.
**Why.** Otherwise these users would never see a page of the website (owner, H1).
**How (for a beginner).** The chosen tab is kept with `rememberSaveable(inputs = …)`, which forgets it when an input changes. The input was the **first tab**, and that now depends on the account: switching accounts in Settings would have
thrown the user out of Settings. The input is the mode now.
**Verified.** Tests first; four mutation checks, all caught. Rendered; taps, scrolling and the tab bar driven on the JVM in a throwaway copy. **Not verified:** on a phone.

**What to test on your phone**
Section R of `docs/phone-test.md`.

---

## 2026-12-24 — Home shows the AdGuard account (Slice 6.1 Task 5)

**What.** With an AdGuard account active, Home has its part below the switch. Pull down to refresh. A number opens Stats or Logs with the same servers and period, **Settings** on a server makes it the configured one and opens its
settings, and Back returns to Home where it was.
**Why.** The website's Home, and one look answers "am I protected?".
**How (for a beginner).** `repeatOnLifecycle(RESUMED)` runs its block each time the app comes to the front and stops it when it leaves. So numbers from this morning are read again when you open the app in the evening,
although Home was "still open".
**Verified.** Unit tests of the ViewModel and the headline; taps driven on the JVM in a throwaway copy. **Not verified:** on a phone; the navigation between the real tabs.

**What to test on your phone**
Section R of `docs/phone-test.md`.

---

## 2026-12-24 — AdGuard Home: status, usage, numbers and servers (Slice 6.1 Task 4)

**What.** Home's part of an AdGuard account: whether this phone is protected, the plan's usage, the account's requests with how much more or less was blocked, and a card per server with
**Blocked**, **Stats** and **Settings**. The big line says "Protection is disabled" when AdGuard is known to let everything through. Not on the tab yet.
**Why.** What the website's Home shows, but the most important answer first and in words.
**Different from the website, on purpose:** "9% more blocked than in the period before" instead of "+ 9 %" beside other numbers; it also says when only the **server's** protection is off (the website doesn't); device rows stay
on the Devices page.
**How (for a beginner).** A `LazyListScope` function (`adGuardHomeBlock`) adds items to somebody else's list. So the whole of Home scrolls as one page although two files describe it.
**Verified.** Rendered on the JVM in a throwaway copy: all states, light, dark, 200 % font. That showed a lonely period menu under "Network error", now gone. A NextDNS account's Home: still no pixel different.
**Not verified:** on a phone, TalkBack.

**What to test on your phone**
Nothing yet.

---

## 2026-12-24 — AdGuard Home: the ViewModel (Slice 6.1 Task 3)

**What.** `AdGuardHomeViewModel` reads Home's part and keeps it for five minutes; `AdGuardStatsViewModel.show` opens the Stats tab on the servers and period of a tapped number.
**Why.** Home opens at every start, often only to flip the switch: asking everything each time would cost battery and data. But after a visit to Settings a kept "protected" could be wrong, so then it asks again.
**How (for a beginner).** `coroutineScope { async { … } }` starts six reads at the same time and goes on when all are back, so the page changes once instead of six times. The clock is a parameter
(`clock: () -> Long`): a test can let five minutes pass without waiting.
**Verified.** Tests first; 13 mutation checks: 10 caught, two more after better tests (a slow first answer that comes last; the account's switch lost by another period). One can't be caught:
`show` forgets another account's numbers, which the account listener has always done by then. **Not verified:** on a phone.

**What to test on your phone**
Nothing yet.

---

## 2026-12-24 — AdGuard Home: what may be said about this phone, and the reads (Slice 6.1 Task 2)

**What.** `adGuardPhoneStatus` decides whether AdGuard protects this phone; `changePercent` is the website's "+ 7 %"; `homeTotals`, `isAccountProtected` and `deviceCounts` read the numbers.
**Why.** AdGuard has a switch for the account, one per server and one per device. Any of them off means nothing is blocked, and an API key can't see the first one.
**How (for a beginner).** The switches are `Boolean?`. `null` means "AdGuard didn't tell us". Only `true` three times gives `Protected`; with a `null` the answer is `Connected`, which promises nothing.
**Also.** A server whose answer has no switch was read as "off"; it is "not known" now. The last activity of devices uses the same paging as the new numbers, and an answer without a list is an error
there instead of "no activity".
**Verified.** Tests first; six mutation checks, all caught (among them: account switch ignored, unknown read as on, change taken from all requests, second page dropped). **Not verified:** on a phone.

**What to test on your phone**
Nothing yet.

---

## 2026-12-24 — Home scrolls when it doesn't fit (Slice 6.1 Task 1)

**What.** The Home tab is a list that can scroll. Sideways and on tablets the big switch has a largest size; a long server name wraps instead of squeezing the pencil button.
**Why.** An AdGuard account gets its own part below the switch. And ADNS's Home had a fixed height: with the phone held sideways the switch grew over the texts and the
settings button.
**How (for a beginner).** A `Column` that fills the screen can only show what fits. A `LazyColumn` scrolls. So that nothing moves on a normal phone, its one item is **at least** as high as the
screen (`heightIn(min = …)`) and centres its content, as the `Column` did.
**Verified.** Old and new Home rendered on the JVM in a throwaway copy: on, off, dark and a small phone **don't differ in one pixel**; with the largest font and sideways the texts and buttons
are free. **Not verified:** on a phone.

**What to test on your phone**
Section R of `docs/phone-test.md`.

---

## 2026-12-24 — Docs: ninth plan review; plan for Home (6.1)

**What.** `docs/superpowers/plans/2026-12-24-adguard-home.md` (Slice 6.1), AdGuard plan §0.17 (findings V1–V7, its order table edited), `docs/API.md` §3.3 "Home, measured",
corrections in the screens design (§4.3, §7.3), the inventory and PROJECT.md. CLAUDE.md §1 and the handoff's prompt: fetch first, then read CLAUDE.md again; the gate runs after
the implementation. No code.
**Why.** The next step was right, its description wasn't: Home would have said "protected" while AdGuard blocks nothing, compared the wrong numbers, and fetched device passwords
it doesn't need.
**How (for a beginner).** AdGuard has three switches: account, server, device. Its official API shows only the last two, and they keep saying "on" when the first is off. An app that
can't see something should say so. In Kotlin that is `Boolean?`: `null` means "not known", which is neither on nor off.
**Verified.** Live, throwaway account [run 2026-12-24]: both sources for both servers in all five periods (equal); the account's switch turned off for some seconds and on again, all
settings compared equal; the website's Home signed in, in headless Chromium, with every write blocked; its code for the change and the warnings. Token revoked and checked
(401). CI green on `2ceb7ea`; spec still v1.17.4, still 128 operations. **Not run:** gate and build (docs only; the owner wants them after the implementation). **Not verified:** which
period AdGuard's request limit covers.
**Size.** no code change.

**What to test on your phone**
Nothing new.

---

## 2026-12-23 — Docs: Slice 9a done

**What.** Handoff (state, next task: 6.1 Home), AdGuard plan §0.17, CLAUDE.md (gate numbers, statistics, how one tab opens another).
**Verified.** Numbers from the gate of the entry before.
**Size.** no code change.

**What to test on your phone**
Nothing new.

---

## 2026-12-23 — AdGuard: Stats tab (Slice 9a)

**What.** AdGuard accounts have a **Stats** tab: requests and blocked over time, request types, top companies, destinations, domains, blocked categories, clients, blocklists and the encrypted share, for a period, servers, devices and countries. A tap on a number opens exactly those requests in Logs; Back returns to the same place.
**Why.** Every page of AdGuard's website before the release (D22, D23).
**Different from the website, on purpose:** it starts with the server you configure (as Logs does); a tap keeps the period; empty cards are left out; percentages are rounded once, so they can differ by 1. With an API key, clients and encryption are missing (AdGuard's official API has neither) and a line says so.
**How (for a beginner).** Both tabs' ViewModels belong to the activity, not to the screen. So Stats can tell the Logs ViewModel what to show **before** the Logs tab appears.
**Verified.** Gate from a clean build [run 2026-12-23]: **1129 tests per flavor** (1079 before), lint no new issues, both release APKs, instrumented tests compile. Screens rendered on the JVM in a throwaway copy: light, dark, 200 % font, API key, empty, offline, loading; every kind of row tapped. That showed and fixed: the old chart under the new period's times, letters cut off at 200 %, half domain names, and cards that would have jumped by a few dp while loading.
**Second review** (a separate reviewer, owner's request): no critical finding; six points fixed: "last hour" with an API key didn't say that it covers more; a company could lead to an error page after the website's log had failed once; two official cards had no limit of five rows; "no statistics kept" could stay after switching them on; pale cards were still buttons; two rules sat untested in the screen. **Not verified:** on a phone, TalkBack.
**Size.** foss release APK 4,725,236 → **4,784,232** bytes (+58,996; clean builds).

**What to test on your phone**
Section Q of `docs/phone-test.md`.

---

## 2026-12-23 — AdGuard Stats: the ViewModel, and the way to Logs (Slice 9a Task 4)

**What.** `AdGuardStatsViewModel` reads what the tab asks and keeps the answers of this visit; `AdGuardLogsViewModel.show(filter)` shows exactly the requests of a tapped number.
**Why.** Going back to a period should be instant, and numbers of one period or account must never stand under another.
**How (for a beginner).** Each new question cancels the coroutine of the one before. So a slow old answer can't arrive later and overwrite the new one.
**Verified.** `AdGuardStatsViewModelTest` and five new tests in `AdGuardLogsViewModelTest`; eleven mutation checks, all caught (among them: old read not cancelled, `show` without forgetting the other account, API key asking the website). **Not verified:** on a phone; what AdGuard answers once statistics are switched off (`NONE` is from the website's code).

**What to test on your phone**
Nothing yet.

---

## 2026-12-23 — AdGuard statistics: both sources, and where a tap leads (Slice 9a Task 3)

**What.** `stats()` reads the website's Statistics page in one call, or seven official calls at the same time; both become one `AdGuardStats`. `forStatsPick` says which log filter shows the requests behind a number.
**Why.** An API key can't use the website's call; and a tap must open the same period, which the website's own links forget.
**How (for a beginner).** `coroutineScope { async { … } }` starts the seven calls together and waits for all. If one fails only its card is missing, but without the requests over time there is nothing to show, so that failure counts for the whole page.
**Found.** The website's call answers wrongly when "Unknown destination" is the only country; a second country that never occurs (`ZZ`) makes it right. The official "last hour" counts from a full hour on, so it says "Requests since 16:00".
**Verified.** Tests first (`AdGuardStatsTest`, `AdGuardStatsReadsTest`); eight mutation checks, all caught (among them: period lost, failed card shown as empty, `ZZ` left out). **Live through the app's own code** [run 2026-12-23]: requests, blocked, types, domains and blocklists equal in both sources from 24 hours to 90 days; 25 numbers of one device compared with the real log: all equal, except two domains, where the log also finds longer names (177 → 195). **Not verified:** rows of "Top categories blocked" (none in the test account).

**What to test on your phone**
Nothing yet.

---

## 2026-12-23 — Refactor: filter pages usable by more than Logs (Slice 9a Task 2)

**What.** `AdGuardFilterChoicePage` (the ticked lists of the Filters sheet) in its own file, without knowing the Logs tab.
**Why.** Stats has the same filters. The old file was too long (507 lines).
**Verified.** Moved, not rewritten; the Logs tests pass unchanged. **Not verified:** on a phone.

**What to test on your phone**
Nothing yet.

---

## 2026-12-23 — Refactor: the Stats cards know no service (Slice 9a Task 1)

**What.** `TotalQueriesCard` has its own file and takes texts, points and a slot for its menus instead of a NextDNS device list; the empty, loading and frame pieces of the cards are shared.
**Why.** AdGuard's Stats tab uses the same cards. Its optional tap, caption and `enabled` are for that tab.
**Verified.** The old and the new card rendered in a throwaway copy: **not one pixel differs**. **Not verified:** on a phone.

**What to test on your phone**
Nothing yet.

---

## 2026-12-23 — Docs: eighth plan review; plan for the Stats tab (9a)

**What.** `docs/superpowers/plans/2026-12-23-adguard-stats.md` (Slice 9a), AdGuard plan §0.17 (findings U1–U7, its order table edited: Home split into 6.1 and 6.2, 9b
proposed right after M1), `docs/API.md` §3.3 "Statistics, measured", corrections in the screens design (§7.3, §7.12), the inventory, PROJECT.md and CLAUDE.md; handoff §1
shortened to the current state. No code.
**Why.** The next step was described from the documentation. Trying it showed three mistakes: the website's Statistics page has no comparison with the previous
period; that number exists only for the whole account; and the website's links to the log forget the chosen period.
**How (for a beginner).** Two calls can have a field with the same name and still mean different things. `prev_overall_stats` is in both answers, but one always sends
`null` and the other ignores the server filter without saying so. The way to notice is to ask the same question with and without the filter and compare the totals.
**Verified.** Live, reads only, throwaway account [run 2026-12-23]: both sources in all five periods; filters by server, device and country, also unknown and combined; explicit
time bounds; a device's number against its log rows (932 = 932); the website's page, its links and its dropdowns in headless Chromium. Token revoked and checked (401);
the first try had answered 200 without revoking anything. CI green on `0cbcc60`; spec still v1.17.4. **Not run:** gate and build (docs only; the owner wants them after the
implementation). **Not verified:** rows of "Top categories blocked" (none in this account); what AdGuard answers when statistics are switched off.
**Size.** no code change.

**What to test on your phone**
Nothing new.

---

## 2026-12-23 — Docs: Slice 10.3 done

**What.** The 10.3 plan marked built with what changed, AdGuard plan §0.17 (next: 9a Stats), handoff (state, next task), CLAUDE.md §6, §12 (rendering dialogs) and §15.
**Verified.** Numbers from the full gate on the finished slice (previous entry). The three commits before it were each checked with the foss unit tests in a separate clone, not
with the full gate.
**Size.** no code change.

**What to test on your phone**
Section P3 of `docs/phone-test.md`.

---

## 2026-12-23 — AdGuard Logs: block and unblock from a request (Slice 10.3)

**What.** A request's details now show **Related rules** (your own rule that decides about the site, with **Remove rule**), **Block domain** or **Unblock domain**, and **Create rule**. Each says which rule it adds, to
which server, and what stops applying ("Parental control will no longer apply to this site."). After a change the sheet slides away and a message offers **Undo**. A site AdGuard calls dangerous is asked about first.
**Why.** "Why is this blocked? Let it through" is what the log is opened for.
**Different from the website, on purpose** (plan, R1 and R2): its "Unblock domain" deletes a rule for the whole site family; ours opens only this site, and "Remove rule" stands beside it. It offers `co.uk` as a level; ours
doesn't. While user rules are off, only "Enable" and "Create rule" are offered.
**How (for a beginner).** Which details are open is kept in the ViewModel, not in the screen, so a rotation doesn't close them. The message has its own place above the tab bar, because this tab draws under the bar.
**Verified.** Gate from a clean build [run 2026-12-23]: **1079 tests per flavor** (1008 before), lint no new issues in either flavor, both release APKs, instrumented tests compile. The screens were rendered (light, dark, 200 % font) and driven on
the JVM in a throwaway copy: unblock → message → undo → remove, the dangerous question, rules off → Enable, details opened again while sliding away, account change, a message that waits for other details. **Live through the
app's own code** on a throwaway device: block, undo, unblock, a custom rule, `münchen.de`, a rule that hit the name behind a site, the 101st rule; settings compared equal afterwards, device deleted, token revoked (401).
**Second review** (a separate reviewer, owner's request): no critical finding; seven defects fixed, four with a test that failed first: buttons without effect while rules are off; undo losing a rule with a switched-off twin; the dangerous question
missing in Create rule and under an own rule; a message lost behind other details or on rotation; the progress on the wrong button; an undo of an older change after a failed Enable. **Not verified:** on a phone, TalkBack; that the question stands in front of the sheet
(both are windows of the same kind and it opens later, so it should; the renderer draws them the other way round).
**Size.** foss release APK 4,696,864 → **4,725,236** bytes (+28,372; clean builds).

**What to test on your phone**
Section P3 of `docs/phone-test.md`.

---

## 2026-12-23 — User rule dialog can start from a logged site (Slice 10.3 Task 4)

**What.** `AdGuardUserRuleDialog` takes an optional start: a site filled in, the website's "Select domain level", the rule as it will be stored, and a note (e.g. "Your rule … wins over this one"). The User
rules page is unchanged; nothing uses the start yet.
**Why.** One dialog for both places, so both check a rule the same way.
**Verified.** Compiles; previews light and dark; the dialog was rendered and looked at in a throwaway copy (also at 150 % font). **Not verified:** on a phone.

**What to test on your phone**
Nothing yet.

---

## 2026-12-23 — AdGuard log: block, unblock, remove, undo (ViewModel, Slice 10.3 Task 2)

**What.** `AdGuardLogRuleViewModel`: reads the rules of the **request's** server when its details open, makes one change at a time through `editServerList`, and can undo the last
one. `isPublicSuffix` asks the list that OkHttp ships anyway (no new library).
**Why.** With the filter "All servers" a row can belong to another server than the one being configured; the shared settings page only knows that one.
**How (for a beginner).** Closing the details cancels the *read* but never the *write*: you asked for the change, so it ends and the tab tells you how.
**Verified.** `AdGuardLogRuleViewModelTest` (32), running the real `editList` against a fake server. Eight mutation checks: seven caught at once (among them: the configured server used instead of the
row's; a second tap allowed; the status code trusted over the re-read); "undo survives an account change" survived at first and got a test. `co.uk` and `github.io` are recognised in a throwaway Robolectric copy;
the gate's own test covers only a list that can't be read. **Not verified:** on a phone.

**What to test on your phone**
Nothing yet.

---

## 2026-12-23 — AdGuard log: which rule decides, and what to offer (rules, Slice 10.3 Task 1)

**What.** Pure rules in `domain/adguard/AdGuardLogRules.kt`: which of the server's own rules decides about a site now; whether "Block domain" or "Unblock domain" would
work; the list changes and their undo; the domain levels of "Create rule".
**Why.** In AdGuard an unblocking rule wins over a block rule, even a more exact one, and over parental control and safe search. A button that ignores this does nothing, or more
than it says.
**How (for a beginner).** A change is a function from "the list as AdGuard stores it now" to "the list to store"; `null` means "refuse". Undo compares the list before and after,
so it takes back only its own difference.
**Verified.** Tests first: `AdGuardLogRulesTest` (37). Seven mutation checks, each caught: `endsWith` without the dot; block before unblock; an off rule counted as active; one copy
removed instead of all; `$important` ignored; public suffixes offered; block accepted under an unblocking rule. **Not verified:** nothing on a phone. Known limit: a pattern added after the
request isn't recognised until the site's next request.

**What to test on your phone**
Nothing yet.

---

## 2026-12-23 — Docs: seventh plan review; plan for block / unblock from the log (10.3)

**What.** `docs/superpowers/plans/2026-12-23-adguard-log-rules.md` (Slice 10.3), AdGuard plan **§0.17** (findings Q1–Q10 and the complete order in one table; the
stack of status lines at its top is one line now), `docs/API.md` §3.5 "Which rule wins", inventory §7 (Create rule, Related rules, links), handoff, and the
pointers in CLAUDE.md, PROJECT.md and the screens design. No code.
**Why.** The next step was described as "1:1 with the website". Trying the website showed that its "Unblock domain" deletes a rule for a whole site family
when a parent rule matched, and that an unblocking rule also switches off adult blocking, blocked services and safe search for that name.
**How (for a beginner).** A user rule is one line of text. `||example.com^` blocks the name and everything under it; `@@||example.com^` is an exception, and exceptions
win. So "block" can silently do nothing, and "unblock" can do more than the button says. The plan's button texts come from that.
**Verified.** Live on a throwaway device [run 2026-12-23]: 9 rule combinations, 4 parental protections against an unblocking rule, the rule limit,
the website's own buttons (their requests recorded). Settings compared equal afterwards, device deleted, token revoked and checked (401). Website build `959f1d2b…`:
the same 128 operations. CI green on `f816fd7`. **Not run:** gate and build (docs only; the owner wants them after the implementation). **Not verified:** whether an
unblocking rule beats Browsing Security, new domains, categories and the schedule.
**Size.** no code change.

**What to test on your phone**
Nothing new.

---

## 2026-12-23 — AdGuard: all filters of the query log (Slice 10.2)

**What.** The Logs tab gets a search field, chips for Blocked / Unblocked / Modified / Processed, and a **Filters** sheet: period (12 shortcuts or your own dates), DNS server, device,
country, request type, company, parental category, "Group requests" and auto refresh. Set filters stand above the list as chips with a ✕. New requests appear
on top without moving the row you read; a **New requests** button goes up.
**Why.** One to one with the website (D23), and easier: several types at once, no 1,000-row limit, one request for all changes of the sheet.
**How (for a beginner).** The sheet changes a *draft*; closing it applies the draft, so ten taps are one request. Auto refresh runs inside
`repeatOnLifecycle`: Android cancels it when the app leaves the screen, so nothing is asked in the background. It is off until you turn it on. AdGuard's
"what is new?" call silently knows nothing about older gaps, so after 45 minutes the newest page is read instead.
**Verified.** Gate from a clean build [run 2026-12-23]: **1008 tests per flavor** (950 before), lint no new issues in either flavor, both release APKs, instrumented tests
compile; R8 keeps every AdGuard answer class. 24 new ViewModel tests, 9 for the reads. 13 mutation checks (4 of them named in the entry below): 9 caught at once; four races survived at first,
got tests in the dangerous order, and are caught now. The screens were rendered (light, dark, 200 % font) and driven on the JVM in a throwaway copy: choosing, rotation, Back, the
date dialogs, auto refresh while reading and in the background. Live through the app's own code: 13 filters give the same requests from both
logs. **Not verified:** on a phone, TalkBack; parental categories with data (the test account has none).
**Size.** foss release APK 4,463,948 → **4,696,864** bytes (+232,916; clean builds).

**What to test on your phone**
Section P2 of `docs/phone-test.md`.

---

## 2026-12-23 — AdGuard log filters: rules and choices

**What.** What the user chose (`AdGuardLogFilter`) and what is asked (`AdGuardLogQuery`); the unfolded list; new requests on top of a list; what the filters offer
(countries, types, companies with their counts); is logging on.
**Why.** AdGuard answers a filter it doesn't know with **every request and no error**. The official log does that for parental categories, both logs for
a company without a name. A wrong list would look right, so these rules stand in one tested place.
**How (for a beginner).** "The last 7 days" is a choice; "from 14:03:12 on" is a question. The choice becomes a question once per list, so all its pages mean the same
time. New requests that belong to a visit already shown join its row, and the row keeps its **key**: Compose holds the list's place by that key, so
the list doesn't jump under your finger.
**Verified.** Tests first: `AdGuardLogFilterTest` (13), `AdGuardLogChoicesTest` (6), 5 more in `AdGuardLogTest`. Mutation checks, each caught: no swap of start and end; a
nameless company offered; the unknown country not renamed; the joined row with a new key. **Not verified:** on a phone.

**What to test on your phone**
Nothing yet.

---

## 2026-12-23 — Docs: plan for the log's filters (10.2)

**What.** `docs/superpowers/plans/2026-12-23-adguard-log-filters.md`: every filter and refresh control of the website's Query log against ours, eight traps,
the design choices F1–F8, screens and tasks. The measured facts are in `docs/API.md` §3.3; CLAUDE.md §9 has a new rule about filters.
**Why.** The owner asked for a careful cross-check with the web dashboard before building.
**Verified.** Read from the website's own code and measured live: 25 filters, row counts of both logs compared. API tokens revoked and checked
(401). **Not verified:** how far back AdGuard's `update` call reaches exactly (complete after 90 minutes, empty after two days).

**What to test on your phone**
Nothing.

---

## 2026-12-23 — Docs: Logs tab done; full gate

**What.** The Logs plan marked built with its changes, AdGuard plan §0.16 (next: 10.2, the log's filters), handoff, CLAUDE.md §6, §9, §12
(how to look at a screen without a phone) and §15, `docs/API.md` §3.3, screens design §7.13.
**Verified.** Full gate from a clean build on the finished slice [run 2026-12-23]: **950 tests per flavor** (869 before), lint no new
issues in either flavor, both release APKs, instrumented tests compile. R8 keeps all 60 AdGuard answer classes. The slice's earlier
commits were each checked with the foss unit tests in a separate clone, not with the full gate. **Not verified:** nothing on a phone.
**Size.** no code change.

**What to test on your phone**
Section P, and the last new step of section L.

---

## 2026-12-23 — AdGuard: Logs tab (Slice 10.1)

**What.** With an AdGuard account in use, a **Logs** tab shows the chosen server's requests, newest first: the site, what happened
and why ("Blocked · AdGuard DNS filter"), the device, when, and how many lookups. Chips **All** / **Blocked**. A tap opens the
details the website shows, with the rule, the real `xn--` name of a lookalike site, and the client's network only after "Show
network details". NextDNS's Logs tab is unchanged.
**Why.** "Why is this blocked?" is the most common question, and NextDNS accounts already had the tab.
**How (for a beginner).** Which tabs exist is a rule in `AppCapabilities`, now with `logsService` (whose log the tab shows). Opening the
tab used to ask for a NextDNS sign-in; that check is a tested function now and skips AdGuard.
**Verified.** Tests for the tab rule (6) and the labels (4), two mutation checks. **The screens were seen for the first time:** rendered on the
JVM in a throwaway copy of the project (light, dark, 200 % font), with taps, scrolling, rotation, leaving the tab and
changing the account while it is open. That changed five things: long names are cut at their start, not their end; the badge ignores
`www.`; "Adult websites" as the reason; a missing colon; opening asked twice. An independent review (a separate reviewer, owner's
request) found no leak and nothing that mixes accounts; seven findings fixed before this commit: an old list after coming back, "nothing
blocked" shown during a refresh, device names never read again, a second request after a failed refresh, an empty tab after
signing in to another account, sites in `toString()`, one test that couldn't fail. **Not verified:** on a phone, TalkBack.
**Size.** foss release APK 4,413,060 → **4,463,948** bytes (+50,888; clean builds; includes the entries below).

**What to test on your phone**
Section P of `docs/phone-test.md`.

---

## 2026-12-23 — AdGuard Logs: the ViewModel

**What.** `AdGuardLogsViewModel`: the newest page, older pages while scrolling, All / Blocked, refresh, names for devices,
blocklists and services.
**Why.** Everything that decides something on the Logs tab lives here, where it can be tested without a phone.
**How (for a beginner).** Three traps it avoids. (1) A page can fold completely into the last row, so nothing new appears and a list that
waits for "more rows" would wait forever: it reads on by itself, at most five pages, then offers "Load more". (2) When you change the
account, the running request is *cancelled*: its coroutine never reaches the line that would show the old account's sites. (3) If
the website's call stops working, the official log takes over; the two are never mixed in one list.
**Verified.** `AdGuardLogsViewModelTest` (28). Mutation checks, each caught: rows kept after an account change; no cancelling; only
one page at once; no official log after a 401; and four for the review's findings (next entry).

**What to test on your phone**
Nothing yet.

---

## 2026-12-23 — AdGuard query log: reading, reasons, folding

**What.** The rules and reads behind the Logs tab: a page of the log from the website's call or the official one, both as
`AdGuardLogEntry`; what happened and why (`adGuardLogResult`); the lookups of one visit as one row (`plusLogEntries`).
The answer classes no longer print sites or networks in `toString()`.
**Why.** Measured on 16,100 real rows (AdGuard plan §0.16): sites stopped by "Block adult websites" are logged as "Modified"; 38 %
of the rows only repeat the one above; 187 rows are exact copies, and Compose doesn't allow two list items with one key.
**How (for a beginner).** Folding is a pure function: "the rows so far" plus "the next page" gives the new rows. So a visit cut in
two by a page end can be tested without a screen: cut anywhere, the result must be the same.
**Verified.** Tests first: `AdGuardLogTest` (16), `AdGuardLogReadsTest` (17), with one real request per reason. Mutation checks, each
caught by a named test: no folding time; result or device ignored; no counter in the key; the last page entry taken as the next one; the
period left out beside the cursor; "Blocked" unfiltered. Live, through the app's own client: the newest 1,000 rows of both logs are
equal in every shared field. **Not verified:** security, new-domain, typosquatting, homograph, category and schedule reasons were
never seen live.

**What to test on your phone**
Nothing yet.

---

## 2026-12-23 — AdGuard: one place for the calls of AdGuard's own website

**What.** `AdGuardWebApi` (`data/adguard/web/`), so far with one read: the website's query log. `ApiClient.adGuardWebApiFor(account)`
builds it on the account's existing client. `Account.hasAdGuardWebApi` says whether an account can use it. Nothing uses it yet.
**Why.** The owner's rule D23: complete parity, through the official API or through the call the website makes.
**How (for a beginner).** AdGuard documents these calls nowhere and can change them any day. So they stand in one interface; a test
compares each path with the list taken from the website's code (`tools/adguard-api/`); every field may be missing. AdGuard
refuses an API key there, and our network layer never sends one to such a path (tested since 2026-12-01).
**Verified.** `AdGuardWebApiPathsTest` (3), a new test in `AccountRepositoryTest`. **Not verified:** on a phone.

**What to test on your phone**
Nothing yet.

---

## 2026-12-23 — The uptime text redraws only itself

**What.** Home's uptime is collected in its own small composable instead of at the top of `MainActivity`. Nothing looks
different.
**Why.** The text changes every second. Collected at the top, each second ran the whole app's UI again, on every tab, and the
new Logs tab would have redrawn while scrolling (AdGuard plan §0.16 N7).
**How (for a beginner).** Compose runs a composable again when a value it read changes ("recomposition"). The smaller the
composable that reads the value, the less is redrawn. On other tabs nobody reads the uptime any more, so its once-a-second loop stops
after five seconds (`WhileSubscribed(5000)`).
**Verified.** Compiles; read in the code. Recomposition can't be tested on the JVM. **Not verified:** on a phone. While Home is
open and the app is in the background it still ticks: that needs `lifecycle-runtime-compose` (*owner*, step D3).

**What to test on your phone**
Home with Private DNS on: the uptime counts every second. Go to Settings for a minute and back: it shows the right time.

---

## 2026-12-23 — Fix: AdGuard rules for names with non-Latin letters

**What.** Settings → User rules: "Block domain" and "Unblock domain" now store an international name the way DNS carries
it: `münchen.de` becomes `||xn--mnchen-3ya.de^`. Names with `ß`, the Greek final `ς` or an invisible joiner are refused.
**Why.** A DNS request can only hold ASCII letters, so AdGuard compares rules with the `xn--` form. It accepted
`||münchen.de^` without complaint, and the rule never worked (found live on 2026-12-23, AdGuard plan §0.16 N2).
**How (for a beginner).** Java's `IDN.toASCII` does the conversion. It follows an older standard that turns `straße.de` into
`strasse.de`, which is another website, so those few letters are refused instead of guessed. Custom rules and comments stay
exactly as typed. Rules already stored are not changed; editing one saves the working form.
**Verified.** Tests first; `AdGuardUserRulesTest` passes (37 tests, 6 new). Mutation checks: writing the name unconverted failed
2 tests; dropping the refusal failed `a name whose old-style conversion is another domain is refused, not changed`. That an
`xn--` rule blocks and a Unicode one doesn't was seen live. **Not verified:** on a phone.

**What to test on your phone**
The last step of section L in `docs/phone-test.md`.

---

## 2026-12-23 — Docs: sixth plan review, Logs plan (10.1)

**What.** No app code. AdGuard plan §0.16 (findings N1–N14, changed order), the plan for the Logs tab
(`docs/superpowers/plans/2026-12-23-adguard-logs.md`, waiting for the owner's answers P1–P7), query log facts in `docs/API.md`
§3.3, two rules in CLAUDE.md §9, corrections in the screens design §7.13 and the inventory §3.5, handoff. **D23** (complete 1:1 parity, by the official API or the website's own
call) and the inventory's new §7: each of the website's 128 operations with its slice.
**Why.** The Logs slice was next, but its description rested on assumptions. Measured on the real log, four of them would have
shown on the phone as an empty tab, a list that stops loading, a crash, and blocked sites labelled "Modified".
**Found on the way.** A bug in the User rules page (Slice 8.5): a rule for a name like `münchen.de` is saved but never works.
Not fixed yet: Task 0 of the Logs plan.
**Verified.** Live on 2026-12-23 (spec v1.17.4): all 16,100 rows of the throwaway account's log, a throwaway server and
device, the whole website read again (30 pages, 24 buttons; writes blocked), no
change in its operations; the matrix was checked by script against all 128. API tokens revoked and checked (401). **Not verified:** nothing was built or run (the
owner's request); the emulator idea (N10) was not tried; security, new-domain, category and schedule reasons were not seen.
**Size.** no code change.

**What to test on your phone**
Nothing new.

---

## 2026-12-23 — Docs: every AdGuard page before the release (D22), new order

**What.** No app code. AdGuard plan §0.15: the order for everything that is left, limits of 1:1 parity, rules for speed and
ease of use in every slice, and performance targets. CLAUDE.md §14 (D21 changed, D22 new) and §15, PROJECT.md §8, screens
design §9 and §10, and handoff §1–§4 follow.
**Why.** The owner's decision: Stats before the rarely used settings pages, no release until every AdGuard page is there, as
close to the web dashboard as possible, and faster and easier to use.
**Verified.** Every open row of the screens design and the parity table has a step in the new order. The performance
findings were read in the code at `84a4521`. **Not verified:** nothing was measured (that needs a phone).
**Size.** no code change.

**What to test on your phone**
Nothing new.

---

## 2026-12-23 — Fix CI: more memory for the Kotlin compiler

**What.** `gradle.properties` lets the Kotlin compiler use up to 4 GB. No app change.
**Why.** CI failed on `c3cc72e` (run 51221303171) with "Not enough memory to run compilation" after 49 minutes, most of
them spent collecting garbage. The gate compiles four variants of the app at once in one compiler process that had
2 GB; the app has outgrown that. The cloud sandbox had the same problem and got extra flags by hand, so CI and the
release workflow, which run the plain command, were still at risk.
**How (for a beginner).** Gradle starts the Kotlin compiler as a separate process (the "Kotlin daemon"). Without a setting
of its own it inherits Gradle's memory limit. The number is a maximum: small builds still use less.
**Verified.** CI's exact command, without extra flags, from a clean build in the sandbox (4 cores, 15 GB): passes in 13 min
42 s, 869 tests per flavor, lint no new issues; the compiler process peaked at about 4.2 GB. Both release APKs have the
same size as before to the byte. **Not verified here:** GitHub's own runner; see the run of this commit.
**Size.** unchanged (foss 4,413,060 bytes).

**What to test on your phone**
Nothing.

---

## 2026-12-23 — Docs: Slice 7c (account parity) done; full gate

**What.** The Slice 7c plan marked done with its changes from the plan, AdGuard plan §0.14 (next: phone run, then Logs),
handoff §1–§4, CLAUDE.md §6, §8 (new rule: an action with several calls names one account) and §15.
**Verified.** Full gate from a clean build on `08a2905` [run 2026-12-23]: **869 tests per flavor** (826 before the
slice), lint no new issues in either flavor, both release APKs, instrumented tests compile. The slice's earlier commits
were each checked with the foss unit tests; lint was run on the first-run commit and on `08a2905`; the full gate only on
`08a2905`. Independent review (a separate reviewer agent, owner's request): no critical finding; four fixed (previous
entry), two left with reasons. **Not verified:** nothing on a phone; no screen seen.
**Size.** foss release APK 4,417,608 → **4,413,060** bytes (−4,548; clean builds): the NextDNS-only texts left 20
languages.

**What to test on your phone**
Section O of `docs/phone-test.md`, with a fresh install (first run changed for everybody).

---

## 2026-12-23 — Fix Slice 7c review findings

**What.** An independent review (a separate reviewer agent, at the owner's request; no critical finding) found four things
fixed here. (1) After a failed Keystore start, a sign-in first tries the unreadable accounts again, so they are back in
the list at once; signing in again to one of them replaces it. Before, it was stored twice, and signing out of the copy
let the old one, still signed in, come back at the next start. (2) Back during the moment an AdGuard account is saved no
longer ends the sign-in being saved. (3) "Use dashboard only" is offered as soon as there is an account, signed in or
not: with a missing permission *and* an expired sign-in there was still no way past the Activation screen. (4) What the
set-up writes as Private DNS is now a pure function with tests (`OnboardingDraft.dnsToSave`): never anything for an
AdGuard account.
**Left as they are (with reasons):** set-up doesn't name the AdGuard account it goes on with (it can be changed in Change
Account; noted in PROJECT.md §10). The reviewer wondered whether reopening from Recents could show Devices again; Android
reopens a task with the intent that started it (the launcher's), so this isn't expected: a phone check was added.
**Verified.** Tests first: 7 failed before the fixes (5 new, 2 changed to the new rule). Mutations: no second try, no
guard on back, a provider written for AdGuard: each fails its test. All unit tests pass (869, foss). **Not verified:** on
a phone.
**Size.** see the gate entry of this slice.

**What to test on your phone**
`docs/phone-test.md` section O, item 13.

---

## 2026-12-23 — First run offers "AdGuard DNS account" (Slice 7c Task 6)

**What.** The first-run provider list has a new row right below NextDNS: **AdGuard DNS account**. It opens the AdGuard
sign-in; after it the user chooses **Device DNS control** (Shizuku or ADB) or **Dashboard only**. With device control the
set-up ends on Settings → Devices, where "Use on this phone" and "Add device" are, and the last page says so.
**Why.** Someone with only an AdGuard account couldn't get into the app without Shizuku/ADB, and with them had to choose
some other provider first.
**How (for a beginner).** The sign-in is a separate activity (its own screen with its own lifecycle). The set-up starts it
with Android's *activity result* API and goes on when it answers "OK"; that answer arrives even if the phone was rotated
or Android killed the app meanwhile. The set-up never picks a device or a Private DNS provider by itself (owner, P2).
`MainActivity` gets the wish "open Devices" as an intent extra. Any app could send that extra to an exported activity,
so it only chooses which page is shown first and changes nothing.
**Verified.** `OnboardingFlowTest` +7, `OnboardingStateCodecTest` +2 (6 failed first): forward, back, both modes, choosing
another provider after all, process death, a state saved by the old version. Mutations: wrong way back, everyone sent to
Devices: 3 fail. All unit tests pass (864, foss); lint no new issues. Previews (list, mode, last page; light, dark,
200 % font) compile. **Not verified:** nothing seen or run on a phone; the activities' wiring and "no provider is
written" (`OnboardingViewModel.finish`) were only read.
**Size.** see the gate entry of this slice.

**What to test on your phone**
`docs/phone-test.md` section O, items 9–13.

---

## 2026-12-23 — "Dashboard only" works with an AdGuard account (Slice 7c Task 5b)

**What.** Using DNS Hub without Shizuku/ADB, until now "NextDNS control-only", is called **Dashboard only** and is offered
to every signed-in account with a profile or server. Without any account the app opens on Settings in this mode instead
of on the Activation screen.
**Why.** An AdGuard user whose permission was missing stood in front of the Activation screen with no way past it. And
the old rule had a trap this change would have opened: in dashboard-only mode, signing out of the last AdGuard account
forced that same screen, so no account could be added again.
**How (for a beginner).** `deriveAppCapabilities` is one pure function that decides which tabs and screens exist. The
phone's DNS provider no longer decides anything there, so it isn't an input any more.
**Strings.** Five new texts replace the five NextDNS ones, which were translated in 20 languages; those show English
until translated again.
**Verified.** `AppCapabilitiesTest`, `AppCapabilityRepositoryTest`: both services × signed in × chosen, no account, missing
permission. One test was changed because it pinned the old forced Activation, one removed because it became the same
check. Mutation: the NextDNS-only rule fails 2 tests. All unit tests pass (855, foss). **Not verified:** not seen on a
phone.
**Size.** see the gate entry of this slice.

**What to test on your phone**
`docs/phone-test.md` section O, items 7–8.

---

## 2026-12-23 — Rename "NextDNS control-only" to "dashboard only" in the code (refactor, Slice 7c Task 5a)

**What.** No visible change. `ActivationMode.NextDnsControlOnly` is now `DashboardOnly`, and every name built from it
follows (`dashboardOnlyEligible`, …). The value written to disk stays `nextdns_control_only`.
**Why.** The next change opens the mode to AdGuard accounts; the old name would be wrong.
**How (for a beginner).** A name in the code can change freely; a value on users' phones can't. An enum that is stored
therefore carries its own `storageValue`, and a new test pins it.
**Verified.** All unit tests pass (854, foss), with one new test for the stored names. **Not verified:** on a phone.
**Size.** no visible change.

**What to test on your phone**
Nothing.

---

## 2026-12-23 — AdGuard: signing in again keeps the server, ends the old sign-in (Slice 7c Task 4b)

**What.** "Sign in again" for an AdGuard account fills in its e-mail and, if the server you were configuring still
exists, finishes without asking for one. Adding an account that is already on the phone preselects its server. If the
account was still signed in, its old token pair is ended at AdGuard once the new one is saved.
**Why.** Found while checking the plan: the sign-in always preselected the *default* server, so signing in again and
tapping Finish silently switched your settings pages to another server. NextDNS keeps the profile. And a replaced token
pair kept working at AdGuard for up to a week.
**How (for a beginner).** Order matters for the old token: save the new one first, then end the old one. If saving
fails, the old sign-in still works. AdGuard's other token pairs aren't affected by ending one (docs/API.md §3.2).
**Verified.** `AdGuardSignInViewModelTest` +6: e-mail and server kept; server gone → asks; adding again → asks with the
right preselection; another person's sign-in → default; old pair ended only after a successful save; never an API key
or the same pair. Mutations: forgetting the server (2 fail), always ending the old pair (1 fails). All unit tests pass.
**Not verified:** on a phone; the revoke of a replaced pair was not tried live (the call itself was, 2026-12-23).
**Size.** see the gate entry of this slice.

**What to test on your phone**
`docs/phone-test.md` section O, item 6.

---

## 2026-12-23 — AdGuard: say when the sign-in expired (Slice 7c Task 4a)

**What.** When AdGuard refuses the sign-in of the account in use, a dialog says "AdGuard DNS session expired" with
**Sign in**, as NextDNS's does. Settings keeps the "AdGuard DNS settings" row, now saying "Signed out · tap to sign in".
**Why.** Before, the open page closed and every AdGuard row disappeared without a word: it looked as if the app had lost
the account.
**How (for a beginner).** The refusal happens deep in the network code (OkHttp's authenticator), which can't show a
dialog. It marks the account as signed out in the account store; `AdGuardSessionViewModel` watches that store and looks
for exactly one change: the *same* account went from signed in to signed out. Signing out by hand removes the account,
and choosing another account changes the id, so neither is mistaken for an expiry.
**Verified.** `AdGuardSessionViewModelTest` (5): announced once; not for a switch, a sign-out by hand or a NextDNS
account; gone after signing in again. Mutation: ignoring the id fails the switch test. **Not verified:** not seen on a
phone; the wiring in `MainActivity` and `SettingsTabRouter` only compiles here.
**Size.** see the gate entry of this slice.

**What to test on your phone**
`docs/phone-test.md` section O, item 5.

---

## 2026-12-23 — Change Account: remove a signed-out account (Slice 7c Task 3)

**What.** An account whose sign-in ended ("Signed out · tap to sign in") now has a bin icon in Change Account. After a
confirmation it is removed from the phone. Signed-in accounts have no bin: they keep Logout on their own page.
**Why.** Both services' account pages need a working sign-in, and Logout is only there. So an account you couldn't sign
in to any more stayed in the list for good and counted towards the 20.
**How (for a beginner).** The rule "only signed-out accounts" is in `AccountsViewModel.remove`, not in the button, so no
screen can get it wrong. A signed-out account has no key or token left, so nothing has to be ended at the service.
**Verified.** `AccountsViewModelTest` +2 (removal, and the next account becomes active: failed first; a signed-in or
unknown id is refused). Mutation: without the signed-out rule the second fails. Previews (list, dialog, 200 % font;
light and dark) compile. **Not verified:** not seen on a phone; TalkBack label set, not heard.
**Size.** see the gate entry of this slice.

**What to test on your phone**
`docs/phone-test.md` section O, items 3–4.

---

## 2026-12-23 — Fix: creating or removing a NextDNS profile stays with its account (Slice 7c Task 2)

**What.** If you switch accounts while a profile is being created or removed, the other account is no longer affected:
its list doesn't show the first account's profiles, and its chosen profile isn't changed. The first account still gets
the result (after a removal it moves to a profile that exists).
**Why.** Both actions take several network calls, and each call asked "which account is active?" again.
**How (for a beginner).** The new class `ProfileListActions` asks once, at the start, and passes that account to every
step. At the end it shows the result only if the same account is still on screen. It lives outside `SettingsViewModel`
because that class needs a real Android `Application`, so it can't be tested on the JVM. `clearSelectedProfile` became
`clearPhoneProfile`: it only changes the phone, no longer "the active account's" choice.
**Verified.** `ProfileListActionsTest` (11): switch during create, during the reload and during a removal; last profile;
phone on another provider; offline; no account. Mutations that bring the old behaviour back fail: no "still active"
check (3 tests), asking for the active account again (2 tests). All unit tests pass (840, foss). **Not verified:** on a
phone. Known and unchanged: if you leave the settings page while the *delete* request itself runs, the clean-up after
it doesn't run; the account then shows "no profile" until you choose one.
**Size.** see the gate entry of this slice.

**What to test on your phone**
`docs/phone-test.md` section O, items 1–2.

---

## 2026-12-23 — Fix: a short Keystore failure no longer loses accounts (Slice 7c Task 1)

**What.** If an account's encrypted entry can't be read when the app starts, DNS Hub now remembers that the account
exists. It isn't listed until it can be read again, but no later change removes it.
**Why.** The accounts are encrypted with a key in Android's Keystore, a protected chip or service that can fail for a
moment. Before, an account that failed to decrypt at start was left out of the list, and the next change (for example
signing in again, the natural reaction to an empty list) saved the list without it: gone for good.
**How (for a beginner).** On disk there is a list of ids (`order`) and one encrypted entry per id. The list is now
written as "the ids that were stored, minus what was removed, plus what is new" instead of "the ids I could read".
**Verified.** Tests first (2 of the 3 new ones failed before the fix): all accounts are back after a failed start with a
sign-in in between; an unreadable account keeps its place through switching, choosing a profile and signing out of
another; an id without an entry is dropped. Mutation: writing only the readable ids fails both. **Not verified:** a real
Keystore failure (no phone). If the user signs in again to the *same* account while it is unreadable, it is listed
twice once it reads again; one of them can be signed out.
**Size.** see the gate entry of this slice.

**What to test on your phone**
Nothing special: accounts are still there after restarting the app and the phone.

---

## 2026-12-23 — Docs: fifth plan review (account parity), Slice 7c plan

**What.** No app code. AdGuard plan §0.14: a review of how well AdGuard matches NextDNS and how several accounts are
handled, with a new recommended order. New plan `docs/superpowers/plans/2026-12-23-account-parity.md` (Slice 7c,
waiting for the owner's yes). `docs/API.md` §3.5 has the facts about AdGuard's Access settings; screens design §7.10
said the opposite about "Allowed clients" and is corrected. Handoff, CLAUDE.md §9 and §15, PROJECT.md §8 and §10
follow.
**Why.** The account core is right for both services, but the app around it was still built for NextDNS: someone with
only an AdGuard account can't finish first run without Shizuku/ADB, isn't told when the sign-in expires, and can't
remove a signed-out account. That matters more than the next settings page.
**How (for a beginner).** "Which account is active?" can change between two network calls. Code that asks twice can
get two answers; code that asks once and carries the account along can't. The network layer already does the second;
two NextDNS profile actions still do the first.
**Verified.** Findings read in the code at `4ffe5cb`. Live [run 2026-12-23, throwaway account]: Access values written
to a probe server and read back, DNS queries to a probe device with clients allowed and blocked, the website's Access
page; server and device deleted, `Default` unchanged, API token revoked and refused afterwards. CI green on `4ffe5cb`.
**Not verified:** the gate was not run (docs only, owner's request); the account findings were not reproduced on a
device; the headless website session could not be signed out.
**Size.** no code change.

**What to test on your phone**
Nothing new.

---

## 2026-12-19 — Docs: Slice 8.7 done; gate; live end-to-end check

**What.** The Slice 8.7 plan marked done (with what changed from the plan), AdGuard plan §0.13 (8.7 done, next 8.4
Access), `docs/API.md` §3.4 (the app's own bodies checked live), handoff §1–§4 (state, screen progress, next task),
CLAUDE.md §6 and §15.
**Live check [run 2026-12-19, second throwaway server, deleted; token revoked with `?refresh_token=` and checked: 401
and `invalid_grant` before the token file was deleted]:** the request bodies the Slice 8.7 tests pin (a pause across
midnight as one write of both days, the Parental switch alone, the complete services list with one change, All day,
an empty schedule) were each accepted and read back as sent; schedule, switch and services left each other alone.
The owner's real server was only read.
**Verified.** Full gate from a clean build on `6e547a5`: **826 tests per flavor** (744 before Slice 8.7), lint no new
issues, both release APKs, instrumented tests compile [run 2026-12-19]. Foss release APK **4,417,608** bytes (+34,916
since 4,382,692 after Slice 8.6). Independent review of the slice (a separate reviewer agent, owner's request): no
critical finding; five minor ones fixed (previous entry), three left with reasons. **Not verified:** nothing on a
phone; no page seen.
**Size.** no code change.

**What to test on your phone**
Section N of `docs/phone-test.md` (Parental control), with everything since section A still unrun.

---

## 2026-12-19 — Fix Slice 8.7 review findings

**What.** An independent review (a separate reviewer agent, at the owner's request; no critical finding) found five
small things, fixed here. (1) The pause schedule is read with each day's pauses sorted by start and days Monday first,
the order the app sends; a write's re-read is then compared in the same order (AdGuard kept the order sent in today's
live checks, but nothing promises it). (2) A service id the catalog or the server repeats shows once: two list rows
with one key would crash the Services page. (3) The pause dialog re-runs its check when the schedule shown changes
(a quiet refresh). (6) The + and bin icons' TalkBack labels are whole strings ("Add pause, %1$s", "Remove pause,
%1$s, %2$s"), so translations can order the words. (7) The letter badge picks its colour with the absolute value of
the remainder, never negative, and the same colour as before for every name.
**Left as they are (with reasons):** All day replacing a day's pauses already shows the website's warning under the
box; a stale "saving" service id is never shown; a second change can hide a first one whose re-read failed until the
next read, and every write is built from AdGuard's fresh list anyway.
**Verified.** Tests first: "pauses read in another order come out sorted…" and "a repeated id shows once…" failed
before the fix and pass after. Foss unit tests 826 pass, lint no new issues [run 2026-12-19]. **Not verified:**
nothing on a phone; TalkBack labels set, not heard.
**Size.** no visible change except the TalkBack labels.

**What to test on your phone**
`docs/phone-test.md` section N, item 17 (the labels now read "Add pause, Monday" and "Remove pause, Monday, 09:00 –
12:00").

---

## 2026-12-19 — AdGuard: Parental control → Pause schedule (Slice 8.7 Task 5)

**What.** A **Pause schedule** row right under the Parental control switch (website order) opens the schedule: Monday
… Sunday, each "No pauses" or its pauses ("09:00 – 12:00", "All day"); a + per day (hidden on an all-day day, off at 5
pauses with the website's limit text); tap a pause to edit it, the bin to remove it ("Remove pause?"). The dialog has
Start and End (ADNS's 24-hour time picker, Task 2) and **All day**; it says what will be saved for a pause into the
next day ("This pause goes into the next day. It will be saved as: Sunday 22:00 – 23:59 and Monday 00:00 – 07:00") and
why a pause can't be saved (overlap with the days and times named, a full day, End 00:00); Save waits while another
change runs. When AdGuard sends a schedule the app can't send back whole, the page says so and opens the website
instead. While Parental control is off, the page says so with **Enable**. The ViewModel's new actions (`checkPause`,
`addPause`, `editPause`, `removePause`) run Task 3's rules on the schedule shown, then again on AdGuard's fresh copy
inside the write.
**Why.** AdGuard plan §0.13 K1–K4, screens design §7.9.
**How (for a beginner).** A pause across midnight is two pauses on two days in AdGuard's data; the app sends both in
**one** write (the website sends two, so one could fail alone).
**Verified.** `AdGuardParentalViewModelTest` +7 (week Monday first; unknown schedule; a pause across midnight sends both
days in one write with periods only; an overlap is refused before anything is sent; edit and remove by value; a pause
removed on the website meanwhile isn't brought back and the page says so; nothing added while another change runs or
the schedule is unknown). Foss unit tests 824 pass, lint no new issues [run 2026-12-19]. Previews (week, off, unknown,
200 % font; dialog, next day, overlap; light and dark) compile. **Not verified:** **not seen** (no phone); TalkBack
reads the icons' labels (set, not heard); the time picker on a phone.
**Size.** see the final gate entry.

**What to test on your phone**
`docs/phone-test.md` section N, items 11–17.

---

## 2026-12-19 — AdGuard: Settings → Parental control and its Services page (Slice 8.7 Task 4b)

**What.** A **Parental control** row in Settings (server group, between Security and User rules, as on the website).
Its page: the Parental control switch, Block adult websites, Safe search, YouTube restricted mode (the dashboard's
words and descriptions), "Block popular services and websites" with "N services blocked", and "Block websites by
category", which opens the server's categories page on the AdGuard DNS website (the official API can't read
categories; their own page comes with Slice 8b). While Parental control is off, a note says so and the switches stay
changeable, as on the website. The **Services** page: search, every service AdGuard offers in name order with a
coloured letter (no remote icons) and a switch; while Parental control is off it says "This setting isn't applied
because Parental control is disabled" with **Enable**. Under the hood: `AdGuardParentalViewModel` on the shared page
class (services catalog as its second read, service switches as list edits on AdGuard's fresh list),
`AdGuardParentalFlow.kt` (rows, search, count); it uses the shared pieces of Task 4a (letter badge, search field,
website link, the notice card's button).
**Why.** AdGuard plan §0.13, screens design §7.9: an AdGuard user could not change any Parental control setting.
**How (for a beginner).** Both pages share one ViewModel through the same `viewModel(key = …)`, so a change on
Services is already on the main page when you go back. The service list (141 entries) is sorted once in the
ViewModel and filtered in a `remember`, never on every recomposition.
**UI decisions** (ui-consistency, reference: the Blocklists pages): holder, load/error items, master switch, off note,
segmented switch rows and navigation rows as on Blocklists and Security; dialogs' state in plain `remember` like the
other AdGuard pages (the plan had said `rememberSaveable`). Strings: the dashboard's wording with its key (D15); four
are ours (marked).
**Verified.** `AdGuardParentalFlowTest` (5), `AdGuardParentalViewModelTest` (8: one read each on open, no write; catalog
failure; list missing = unknown, never empty; a switch writes its own field; Enable; a service switch sends the
complete list with one entry changed and shows the re-read; a refused write goes back with a message; one change at
a time). Foss unit tests 817 pass, lint no new issues [run 2026-12-19]. Previews (page, off, saving, offline, 200 %
font; services, off, nothing found; light and dark) compile. **Not verified:** the pages were **not seen** (no phone,
previews not rendered here); TalkBack, 200 % font on a device.
**Size.** see the final gate entry.

**What to test on your phone**
`docs/phone-test.md` section N, items 1–10.

---

## 2026-12-19 — Shared pieces for the Parental pages (refactor, Slice 8.7 Task 4a)

**What.** No visible change. ADNS's letter badge (the favicon fallback inside `ListIconView`) moved to
`ui/components/LetterBadge.kt`, drawn exactly as before (first letter, one of three theme colour pairs chosen by the
name), so AdGuard's service list can use it (D13). The Blocklists page's private search field became
`AdGuardSearchField` and its website link `adGuardServerSettingsUrl(page, serverId)`, both in the AdGuard page parts;
`AdGuardNoticeCard` got an optional button (unused until Task 4b).
**Why.** Parental's Services page needs the same pieces; a second copy of each would drift.
**Verified.** `compileFossDebugKotlin` on this commit alone [run 2026-12-19]; previews compile. **Not verified:**
nothing on a phone.
**Size.** no visible change.

**What to test on your phone**
NextDNS lists whose favicon doesn't load still show a coloured letter; Blocklists → Manage search works as before.

---

## 2026-12-19 — AdGuard Parental: switches, pause schedule rules, services catalog (Slice 8.7 Task 3, data only)

**What.** The data side of Parental control, no screen yet. Registry rows for the Parental switch, Block adult
websites, Safe search and YouTube restricted mode (each writes only its own field). The pause schedule is read into
the settings snapshot and written as a list row (`pauseSchedule`, three levels deep, so `AdGuardListSetting` now
takes a path); it is **unknown** (no edit possible) when AdGuard sends a day the app couldn't send back exactly: a
repeated day, a broken period, or a day an old client switched off with the deprecated `enabled:false` (read only for
this, never sent). The schedule's rules live in `domain/adguard/AdGuardSchedule.kt`: End ≤ Start goes into the next
day as two pauses (as the website saves it), End 00:00 refused, touching pauses overlap, at most 5 a day (the
next-day piece counts on the next day, which the website doesn't check), All day replaces the day; the edits add,
change and remove pauses on AdGuard's **fresh** schedule and never produce an empty or repeated day. The official
services catalog (`web_services`) is read as id + name (icons never kept); a service switch changes only its entry.
**Why.** AdGuard plan §0.13 K1–K5: the schedule is a list AdGuard replaces whole, so it needs the same safe path as
the other lists, and the website's rules (midnight, overlaps) had to be pinned in tests before a screen uses them.
**How (for a beginner).** The rules are plain functions in `domain/` with no Android imports, so JVM tests run them
directly. Each edit is a function from the fresh list to the new list (`null` = refuse), which `editServerList` calls
inside its lock.
**Verified.** New tests: `AdGuardScheduleTest` (28), `AdGuardParentalSettingsTest` (10, with AdGuard's live answer of
2026-12-19), `AdGuardWebServicesTest` (10, MockWebServer: method, path, parse, bad entries, 401, malformed JSON, empty
body, no connection); the snapshot fixture test gained `schedule = emptyList()`, the list-rows test the new row.
Settings and schedule tests: 104 pass [run 2026-12-19]. **Mutation checks** (each caught, then restored): overlap
exclusive at the boundary → "a pause that touches another is an overlap…"; next-day piece not counted →
"the next-day piece counts against the next day's limit"; an empty day sent → 7 tests; `enabled:false` ignored →
"a schedule the app can't send back whole is unknown"; service edit not in place → "blocking a service changes only
that entry, in place". Docs: the overlap check looks at the day and the next day (corrected from "and the previous
day's spill-over" in today's earlier docs: stored pauses never cross midnight). **Not verified:** nothing on a phone;
no live write of a schedule from the app (end-to-end check pending, Task 6).
**Size.** no visible change.

**What to test on your phone**
Nothing yet (Tasks 4–5 add the screens).

---

## 2026-12-19 — Time picker dialog shared (refactor, Slice 8.7 Task 2)

**What.** ADNS's `TimePickerDialog` and `TimeSelectionButton` moved from the NextDNS Recreation time screen
(`RecreationSection.kt`, private) to `ui/components/dialogs/TimePickerDialog.kt`, unchanged except that the dialog's
Save/Cancel labels are now parameters (Recreation passes NextDNS's own words as before). Previews light and dark.
**Why.** The AdGuard pause schedule (Task 5) uses the same controls (D4); AdGuard screens must not take words from
NextDNS's catalog (`Locales`, CLAUDE.md §9), so the labels can't stay hard-wired.
**Verified.** `compileFossDebugKotlin` [run 2026-12-19]; the Recreation code paths are the same calls with the same
values. **Not verified:** nothing on a phone; previews compiled, not seen.
**Size.** no visible change.

**What to test on your phone**
NextDNS → Parental control → Recreation time: pick a start and an end time; the dialog looks and saves as before.

---

## 2026-12-19 — AdGuard settings pages read a catalog; Blocklists on the shared page logic (refactor, Slice 8.7 Task 1)

**What.** `AdGuardServerSettingsPage` (the logic every AdGuard server-settings page shares) can now read a catalog
together with the settings (`catalogRead`, answer in `catalog`) and shows a tapped list change at once
(`pending` + `shownList`) until AdGuard's re-read replaces it; an accepted change whose re-read failed stays shown
until the next read. `AdGuardBlocklistsViewModel` now runs on it (328 → 248 lines): its own copy of load, refresh,
one-write-at-a-time and the (account, server) checks is gone; its state is derived from the page's
(`combine` + `stateIn`, as on User rules). The page class takes a type for its catalog
(`AdGuardServerSettingsPage<Nothing>` where there is none: Security, User rules).
**Why.** AdGuard plan §0.13 K8: Parental's services page needs the same "settings + catalog" logic; without this it
would have been a third copy.
**How (for a beginner).** Both reads run inside `coroutineScope { async { … } }`, so they run at the same time and the
page waits for both (structured concurrency). The page counts as loaded only once both worked: a page with settings
but no names is never shown.
**Verified.** New `AdGuardServerSettingsPageCatalogTest` (12 tests: both reads needed, either failing shows the
error, refresh reads both, a catalog answer for a server no longer shown is dropped, writes don't re-read the
catalog, pending change shown, replaced, kept, dropped). `AdGuardBlocklistsViewModelTest`'s expectations unchanged; two
of its tests now hold the write open (`writeGate`, as another test there does) and call `runCurrent()` to look at
the moment between tap and answer, because the derived state arrives one dispatch later. Foss unit tests: 756, all
pass [run 2026-12-19]. **Mutation check:** treating the page as loaded when only the settings read worked failed
2 tests ("a failed catalog read shows the error…", "a refresh reads both…"); restored. **Not verified:** nothing on a
phone; the Blocklists pages were not seen.
**Size.** no visible change.

**What to test on your phone**
`docs/phone-test.md` section M (Blocklists) still applies unchanged.

---

## 2026-12-19 — Docs: fourth plan review; Slice 8.7 (Parental) plan; live Parental check

**What.** AdGuard plan §0.13 (findings K1–K12, order from here) and §4.5 corrected; new plan
`docs/superpowers/plans/2026-12-19-adguard-parental.md` (Slice 8.7, six tasks, decisions P1–P6 for the owner);
`docs/API.md` §3.4 (schedule facts) and §3.9; screens design §7.9 and §9; inventory §3.11; handoff §1–§4 (§3 now
mirrors the plan's order instead of copying every review, K10); CLAUDE.md §6 (gate status 744), §9 (schedule rule),
§12 (2026-12-19 sandbox, how to revoke), §15 (Phase 4 compacted); PROJECT.md §8.
**Why.** The owner asked for a critical look at the plan and the next step before 8.7, with live checks allowed.
**Live facts (2026-12-19, the owner's throwaway account, D18; throwaway server created and deleted; the real server
only read):** the pause schedule (`daily_schedule`) is **replaced whole** (a day left out is deleted), a repeated day
is silently collapsed to its first entry, an empty day is dropped, 6 periods → 400, `start == end` accepted; the
website lets a pause cross midnight (saved as two periods, two private PUTs), refuses End 00:00, checks overlaps over
neighbouring days, has no "copy to other days"; the service-group chips only filter (group membership is in the
private catalog only); with Parental control off, the sub-pages show "This setting isn't applied…" with Enable. These
correct the design (it had "no cross-midnight", "copy to other days", "group switches" and "leave a disabled day out
of the write", which would have deleted it).
**Not done right.** One token pair was not revoked: the first revoke call used the wrong form (400) and the token
file was deleted before the documented call (§0.13 K12). The owner's password change ends it; CLAUDE.md §12 now says
how to revoke.
**Verified.** Every named file, section and code fact checked against the tree at `99b3f43` and the live answers
above; CI green on `99b3f43` (run 50430460832). **Not verified:** nothing on a phone; the gate was not run (docs
only; owner: gate after implementation); a day with the deprecated `enabled:false` could not be produced live.
**Size.** no code change.

**What to test on your phone**
Nothing new.

---

## 2026-12-19 — Docs: fetch rule; live end-to-end check of Blocklists

**What.** CLAUDE.md §1 step 4 (owner): fetch and check ahead/behind before work, when resuming, before commits and
pushes (§4 step 6 points to it). `docs/API.md` §3.5: the app's own Blocklists code run against the live API.
**Why.** Two sessions built 8.5 and 8.6 in parallel unnoticed because nobody fetched; and 8.6's data code had not run
against the real API.
**Live check [run 2026-12-19, throwaway server created and deleted, token revoked; temporary JUnit test with the
app's real AdGuard client, not committed]:** catalog 66 lists (15/17/17/17), 4 problematic; add → appended, on;
switch off → kept in place with `enabled:false`; remove of an off list → gone; switch of an absent list → `Refused`,
nothing sent; add twice → `Unchanged`; problematic list accepted; unknown id → 400 `FIELD_WRONG_VALUE`, nothing
applied, mapped to `Invalid`; master switch off keeps the lists and lists stay changeable. Account left as before.
**not verified:** the UI (owner checks later; phone section M).

**What to test on your phone**
Nothing new.

---

## 2026-12-19 — Merge: Slice 8.5 (User rules) and Slice 8.6 (Blocklists), built in parallel

**What.** Two sessions worked on the branch from `84d3fb1` at the same time: one built Slice 8.5 (User rules, with a
shared page class `AdGuardServerSettingsPage` and shared page parts), the other Slice 8.6 (Blocklists, with a shared
error mapping). This merge keeps both. Code: both pages' page enums, router cases and Settings rows (website order:
Devices, Blocklists, Security, User rules); both registry rows (`all = security + blocklists + userRulesEnabled`); one
error mapping, `AdGuardSettingsErrors.kt`, now also used by `AdGuardServerSettingsPage` and given its `LimitReached`
and `Invalid` cases (the page class's private copy removed); one set of page parts, `AdGuardSettingsPageParts.kt`
(Blocklists uses it; a `(loading, error)` form of `adGuardLoadStateItems` added, the state form delegates to it); the
Blocklists "changed elsewhere" message now uses the shared string (its own string removed). Docs: the AdGuard plan
keeps 8.5's review as §0.11 and the Blocklists review as §0.12 (merge note: next 8.7, first moving
`AdGuardBlocklistsViewModel` onto `AdGuardServerSettingsPage`); `docs/phone-test.md` User rules = L, Blocklists = M;
handoff, PROJECT.md, CLAUDE.md, `docs/API.md` carry both.
**Why.** A push of 8.6 was refused because the remote branch had 8.5; merged rather than force-pushed.
**Verified.** Gate on the merged tree: 744 tests per flavor (700 + 44), lint no new issues, both release APKs,
instrumented tests compile; foss release APK **4,382,692** bytes from a clean build [run 2026-12-19]. **not verified:** nothing on
a phone; neither page has been seen.

**What to test on your phone**
Sections L and M of `docs/phone-test.md`.

---

## 2026-12-19 — Docs: Slice 8.6 done; Blocklists review

**What.** The Blocklists review (AdGuard plan §0.12, findings J1–J9: blocklists have three states, problematic lists warn,
lists stay changeable while the switch is off, custom lists stay on the website, unknown ids are kept; the owner chose
8.6 before 8.5), the Slice 8.6 plan `docs/superpowers/plans/2026-12-18-adguard-blocklists.md` (marked done), screens
design §7.7 corrected, `docs/API.md` §3.5 (the website's blocklist writes), PROJECT.md (file map, §5.4, roadmap),
CLAUDE.md §15, `docs/phone-test.md` section M, handoff §1–§3.
**Why.** The docs must say what the code does and what was checked live before 8.5 builds on the same pages.
**Live facts (2026-12-18, the owner's throwaway account, D18; every change undone and read back; token revoked):**
the dashboard's Blocklists page shows the lists the server has with a checkbox; its "Manage blocklists" dialog has
Add/Remove per catalog list. Untick → the entry stays with `enabled:false` and the page counts only lists that are on;
Add → a `PUT …/settings` with the complete `filter_list` and the new entry appended, switched on; Remove → the entry is
left out (also when it was off). With `filter_lists_settings.enabled:false` the checkboxes stay enabled and no banner
shows. The v2 catalog has 66 built-in lists (General 15, Security 17, Regional 17, Other 17); 4 are tagged
`problematic`, for which the website asks "This blocklist may cause issues". Spec still v1.17.4.
**Verified.** Every named file, class and section checked against the tree. **not verified:** nothing on a phone.
**Size.** no code change.

**What to test on your phone**
`docs/phone-test.md` section M (below).

---

## 2026-12-19 — AdGuard: Settings → Blocklists and Manage blocklists (Slice 8.6, Task 5)

**What.** Two new Settings pages for the AdGuard server being configured. **Blocklists**: the Blocklists switch (with
"Blocklists are disabled" while off), "Rules: … · Blocklists: …" (lists that are on), "Manage blocklists", every list
the server has with an on/off switch and "207,344 rules · Updated 2 hours ago", and a "Custom blocklists" row that
opens the server's page on the AdGuard DNS website. **Manage blocklists**: search, AdGuard's catalog under General,
Security, Regional and Other (each with the dashboard's description), a checkbox per list (ticked = added; tick adds
it switched on at the end, untick removes it), a confirmation before adding a list AdGuard tags problematic, lists the
server has that the catalog doesn't know (removable), "Nothing found". Both pages share one ViewModel. A row "Blocklists"
sits between Devices and Security; pages `ADGUARD_BLOCKLISTS` and `ADGUARD_BLOCKLIST_CATALOG` (back from Manage goes to
Blocklists) are also in the router's guard that leaves AdGuard pages when the account changes. Strings use the
dashboard's wording with its key in a comment (D15), except six in our own words (marked).
**Why.** Blocklists are the main ad-blocking control; until now an AdGuard user couldn't change them in the app.
**How (for a beginner).** A `Switch` means "on/off" and a `Checkbox` means "in my list", as elsewhere in the app; the
composables only draw state and call the ViewModel (state hoisting), and the catalog grouping is `remember`ed so it is
not rebuilt on every recomposition.
**Verified.** Gate green (680 tests per flavor, lint no new issues, both release APKs, instrumented tests compile)
[run 2026-12-19]. Previews (page, off, saving, empty, offline; Manage, nothing found; light and dark) compile.
**not verified:** the pages were **not seen** (no phone, previews not rendered here); TalkBack, 200 % font scale.
**Size.** foss release APK **4,349,344** bytes from a clean build (+44,072 since 2026-12-18) [run 2026-12-19].

**What to test on your phone**
`docs/phone-test.md` section M.

---

## 2026-12-19 — AdGuard Blocklists: page model and ViewModel (Slice 8.6, Tasks 3–4)

**What.** `AdGuardBlocklistsFlow.kt` (pure: the lists the server has in AdGuard's order with their catalog entry, an
id the catalog doesn't know kept as "unknown", custom lists left out, the summary of lists that are on, the catalog in
groups with search, unknown ids for Manage) and `AdGuardBlocklistsViewModel` (settings and catalog read together; the
page loads only when both worked **and** the settings hold the list, so a missing list is never shown as "nothing
added"; the switch and each list change one at a time; the control moves at once, then the re-read wins; a list
removed elsewhere meanwhile → nothing sent, the fresh list shown with a message; answers for another account or server
dropped).
**Why.** The rules are tested on the JVM, so the screens only draw them (CLAUDE.md §8).
**Verified.** 9 flow tests and 17 ViewModel tests; the ViewModel tests run the real `editList` steps against a fake
AdGuard. Mutation checks [run 2026-12-19]: showing the page's own list instead of the re-read failed `switching a list
off sends the complete list and shows the re-read`; treating a missing list as empty failed `settings without the list
show an error, never an empty list` (and two more). **not verified:** nothing on a phone.

**What to test on your phone**
Nothing on its own (used by the pages above).

---

## 2026-12-19 — AdGuard Blocklists: catalog read, switch row, edits (Slice 8.6, Task 2)

**What.** `data/adguard/settings/AdGuardBlocklists.kt`: `blocklistCatalog()` reads `GET /oapi/v2/filter_lists` into
`AdGuardBlocklist` (name, description, rules count, update time, category, custom, problematic); an entry without id
or name is left out (the catalog is never sent back), an answer without `items` is a failure, not an empty catalog.
`AdGuardBlocklistEdits` (switch on/off in place — refused when the list is gone —, add at the end switched on, remove)
as pure edits for `editServerList`. Registry row `filterListsEnabled` (`{"filter_lists_settings":{"enabled":…}}`).
**Why.** The same three changes the website makes (live 2026-12-18), each on AdGuard's fresh list by `filter_id`.
**Verified.** 18 tests (MockWebServer: path, full item from the live answer, problematic, categories, missing time,
custom, broken entries, no `items`, 500, malformed JSON; the switch's body and read; every edit). Mutation checks
[run 2026-12-19]: adding at the front failed `adding appends the list switched on, as the website does`; switching an
absent list by appending it failed `switching a list that is no longer there refuses`. **not verified:** nothing on a
phone.

**What to test on your phone**
Nothing on its own.

---

## 2026-12-19 — Share the AdGuard settings pages' error mapping and load items (refactor)

**What.** `settingsWriteError()` / `settingsLoadError()` moved unchanged from `AdGuardSettingsPageViewModel` to
`viewmodel/adguard/AdGuardSettingsErrors.kt`; the Security screen's spinner/error items and hint card became
`adGuardLoadStateItems(…)` and `AdGuardNoticeCard(…)` (internal) for the other server pages.
**Why.** Blocklists needs the same; one copy keeps every page saying the same thing (AdGuard plan §0.12 J8).
**Verified.** Behaviour unchanged: `AdGuardSettingsPageViewModelTest` (18) passes unchanged; gate green at the tip.
**not verified:** nothing on a phone.
## 2026-12-18 — Docs: Slice 8.5 done

**What.** Slice 8.5 marked done in its plan (status, and the deviations from the plan, each also in its CHANGES
entry), the AdGuard plan (§0.11 order: 8.5 done, next the phone run if I9, then 8.6 Blocklists), the screens design
(§7.8: line breaks refused, editing keeps the rule's type), CLAUDE.md §15 and handoff.md §1–§4 (state: 50 commits,
gate 700 per flavor, APK 4,355,032 bytes; User rules built; the example task is now Slice 8.6 Blocklists). PROJECT.md
was updated with the page (Task 5 commit).
**Why.** The docs must say what the code does before the next slice builds on it.
**Verified.** Every named file, class, number and commit checked against the tree (`git rev-list --count 76217a2..HEAD`
= 50 with this commit); docs only. **not verified:** nothing on a phone.
**Size.** no code change.

**What to test on your phone**
Nothing new (section L of `docs/phone-test.md` lists the User rules checks).

---

## 2026-12-18 — AdGuard User rules: fixes from the independent review

**What.** An independent review of Slice 8.5 (a Sonnet subagent, owner's request) found no blocker: no path sends a
list that isn't derived from AdGuard's fresh read. Fixed from its findings: (1) a custom rule or comment with a line
break (e.g. pasted) is refused ("One rule per line: remove the line breaks."; new `AdGuardRuleInputError.LineBreak`),
since it would be one entry holding two lines, which the website shows as two; the comment field is single-line
now; (2) TalkBack: a rule's switch no longer replaces its own on/off announcement with the rule's kind; (3) while
another change runs, the dialogs' Add / Save / Delete buttons wait (disabled) instead of doing nothing silently;
Cancel always works (`submitting` was not used because it would lock Cancel); "Add new rule" always opens the
dialog; (4) an IPv4 address must use ASCII digits (`Char.isDigit` also accepts other scripts' digits); (5) missing
tests added: deleting removes exactly that rule; the dialog's check uses the page's rules; an off rule edited into
another type stays off; another account's counter is never shown, also while its own is still loading. Kept as they
are, with reasons: switching off a rule of 1020–1024 characters makes it 1025+, which AdGuard refuses with the
message "AdGuard didn't accept this…" (rare, true); the dialog's live check can be stale while the list changes
(Save checks again); list keys include the position (rules may repeat); dialogs close on rotation, as on the other
AdGuard pages.
**Why.** Owner's request: a second critical, independent review after finishing.
**Verified.** gate passed (700 tests per flavor, +6). Mutation checks: showing the counter without checking its
account → "another account's counter is never shown…" failed; IPv4 with `isDigit` → "digits of other scripts are no
IPv4 address" failed. **not verified:** UI not seen; nothing on a phone.
**Size.** not measured (a few lines; the Slice 8.5 size is in the Task 5 entry).

**What to test on your phone**
In section L of `docs/phone-test.md`: while a rule is being saved, open "Add new rule": Add waits until the save ends.

---

## 2026-12-18 — AdGuard: Settings → User rules (Slice 8.5 Task 5)

**What.** A new page in the AdGuard server group, under Security: **User rules** (`AdGuardUserRulesScreen.kt`,
`AdGuardUserRuleDialog.kt`, Settings page `ADGUARD_USER_RULES`). It shows the page switch with the dashboard's
description, a note while the rules are off, the account's counter "Rules added: N of M" (with "Counts the rules of
all your servers." when there are several), then the rules in AdGuard's order: each in monospace with an icon and a
status word (*Blocked*, *Unblocked*, *Custom*, *Comment*; "· Off" for a rule switched off), a switch (not on
comments) and a bin button. Tap a rule to edit it; the bin asks "Delete user rule" with the rule's text. "Add new
rule" opens the dialog with the website's four types (Block domain, Unblock domain, Add custom rule, Add comment) as
radio rows, one field labelled per type, the website's hint under custom rules and comments, and the input error
under the field once something is typed (Add stays off until the input is valid). Editing keeps the rule's type and
uses the website's titles (Edit user rule / Edit custom rule / Edit comment). While a change runs every control
waits; the dialog closes when the change starts, and a change that didn't happen leaves a snackbar message. An
unreadable list says so instead of "no rules". Wording: the dashboard's string table, each key in a comment
(`strings.xml`, D15); our own texts have none. Choices made here: the bin is a visible button rather than
swipe-only (as on the NextDNS lists) so TalkBack users can reach it; a rule's switch reads "Toggle rule <rule>" with
its status. `docs/phone-test.md` gains section L.
**Why.** Slice 8.5, the first page on the list-write path (AdGuard plan §0.11; screens design §7.8 revised).
**Verified.** gate passed (694 tests per flavor, no new tests: the page logic is tested in Tasks 2–4; lint no new
issues, so every new string is used; both release APKs; instrumented tests compile); no Kotlin warnings in the
changed files. Previews (light and dark: list with every kind, off + empty, unknown list, saving, offline; 200 %
font for the page and the comment dialog) compile. **not verified:** the page and dialog are **not seen** (previews
are only compiled here) and nothing ran on a phone.
**Size.** foss release APK 4,305,272 → 4,355,032 bytes (+49,760, clean builds; all of Slice 8.5, Tasks 1–5).

**What to test on your phone**
Section L of `docs/phone-test.md` (12 checks: each rule type, switching a rule off and seeing `!rule…`'s checkbox
unchecked on the dashboard, edit, delete, a rule changed on the dashboard meanwhile, the page switch, the counter
across servers, offline, light/dark/large font/TalkBack).

---

## 2026-12-18 — AdGuard user rules: ViewModel and the rule counter (Slice 8.5 Task 4)

**What.** `AdGuardUserRulesViewModel` (new): the User rules page's state = the shared settings page
(`AdGuardServerSettingsPage`) + the server's rules read as the website shows them (`rows`, `null` while unknown, never
"no rules") + the account's rule counter. Actions: `add` (rule first), `edit` (in place; an off rule stays off; an
edit that changes nothing the page shows sends nothing), `delete`, `setOn` (switch one rule), `setEnabled` (the page
switch, writing only `user_rules_settings.enabled`), and `check` (the dialog's live input check, no request). What
was typed is checked first (`AdGuardRuleSubmit.Invalid`); a change while another runs, or while the rules are unknown,
is `Busy`. Every list change goes through the page's `editList`, so it is made on the list as AdGuard stores it now.
The counter: `AdGuardApi.userRulesUsage()` (new) reads `GET /oapi/v1/account/limits` once for `user_rules` and the
server count (`dns_servers.used`); read on open, on refresh and after every change; a failure hides the counter and
never blocks the page; a count read for another account is never shown. `AdGuardSettingRegistry.userRulesEnabled`
(new row, in `all`).
**Why.** The User rules page (screens design §7.8 revised; AdGuard plan §0.11): the limit is account-wide, so the
counter must be re-read after a change and must not be built from one server's list.
**Verified.** gate passed (694 tests per flavor, +19: 14 in `AdGuardUserRulesViewModelTest`, 4 MockWebServer tests
for `userRulesUsage` in `AdGuardAccountReadsTest` — path, success from the real limits fixture, missing
`user_rules`, missing server count, 401 / malformed JSON / network failure — and 1 registry test). Mutation checks:
the add edit built from the page's copy instead of the fresh list → "a rule added on the website meanwhile survives an
add" failed; no counter re-read after a change → "the counter is read on open and again after each change" and "the
limit answer says so…" failed. **not verified:** nothing on a phone (no screen yet).
**Size.** not measured (recorded with the screen, Task 5).

**What to test on your phone**
Nothing new yet.

---

## 2026-12-18 — AdGuard user rules: what a rule is, what the dialog builds (Slice 8.5 Task 3)

**What.** `domain/adguard/AdGuardUserRules.kt` (new, pure Kotlin): reading a stored rule the way the website does
(`||x^` → *Blocked* x, `@@||x^` → *Unblocked* x, `!`/`#` line → comment, anything else → *Custom*; a rule switched
off on the website, `!rule<rule>` or `#rule<rule>`, is that rule, off); what the "Add user rule" dialog stores for
each of the website's four types (Block domain `||x^`, Unblock domain `@@||x^`, custom rule as typed, comment
`!text`), trimmed, with the errors Empty / not a domain or IP / over 1024 characters / already there (on or off);
and the four list edits handed to `editServerList` (`addUserRule` puts a rule first, `replaceUserRule`,
`removeUserRule`, `setUserRuleOn`), each finding its rule by text and refusing when it is gone or already there.
`isDomainOrIp` is plain string checks (no `android.util.Patterns`, a stub in JVM tests; no `InetAddress.getByName`,
which looks a name up on the network). Two cases found while writing the tests: a comment typed as "rule of thumb"
would be stored as `!rule of thumb`, which the website reads as an off rule, so it is stored as `! rule of thumb`;
editing an off rule keeps it off and counts the 5-character mark in the 1024 limit.
**Why.** AdGuard stores any text up to 1024 characters as a rule and checks nothing else (AdGuard plan §0.11 I2), so
the phone must check what it can and read the list exactly as the website writes it (I1).
**Verified.** gate passed (675 tests per flavor, +29 in `AdGuardUserRulesTest`; lint no new issues). Mutation checks:
off rules only as `^!rule` → "the website's hash form…" and "switching off writes…" failed; `addUserRule` without the
already-there check → "adding refuses a rule that arrived meanwhile…" failed; the comment without the `!rule` guard →
"a comment starting with rule gets a space…" failed. **not verified:** nothing on a phone (no page uses it yet); the
classification can differ from the website's full rule parser only in what it calls Custom.
**Size.** not measured (recorded with the screen, Task 5).

**What to test on your phone**
Nothing new yet.

---

## 2026-12-18 — AdGuard settings pages: list edits (Slice 8.5 Task 2)

**What.** `AdGuardServerSettingsPage.editList(list, edit, onDone)`: a settings page changes one list through
`editServerList` (fresh read, complete list, re-read; CLAUDE.md §9). While it runs the page shows the list's id as
`saving` and refuses other changes; then it shows **the re-read**. Each outcome has its message: refused because the
entry changed on the website meanwhile → "This changed on the website or another device meanwhile…" and a quiet
re-read; the plan's limit (`FIELD_REACHED_LIMIT`) → AdGuard's "Rule limit exceeded…" (D15 key
`access_settings_limit`); a value AdGuard refused (`FIELD_WRONG_VALUE`) → "AdGuard didn't accept this…"; a list the
app can't read whole → "unknown error"; offline and signed out as for switches. `onDone` runs once the answer is
shown (the User rules page re-reads the account's rule counter there). Three new `AdGuardSettingWriteError` cases
(`LimitReached`, `Invalid`, `ChangedElsewhere`); a switch write's limit/invalid answers now get these messages too
instead of "unknown error". Deviation from the 8.5 plan: `editList` returns `Boolean` (started or refused) plus
`onDone`, no result enum: the dialog closes when the change starts and failures show in the snackbar, so nothing
needs the result.
**Why.** Every list page (User rules now; Blocklists, Parental, Access next) needs this once (AdGuard plan §0.11 I4).
**Verified.** gate passed (646 tests per flavor, +10 in `AdGuardServerSettingsPageListTest`; lint no new issues).
Mutation checks: a refused edit without the re-read → "a refused edit says it changed elsewhere and reads again"
failed; the limit mapped to "unknown" → "a limit answer says so…" failed. **not verified:** nothing on a phone (no
page uses it yet).
**Size.** not measured (recorded with the screen, Task 5).

**What to test on your phone**
Nothing new yet.

---

## 2026-12-18 — AdGuard settings pages share one page class (Slice 8.5 Task 1, refactor)

**What.** The logic of the Security page's ViewModel (which account and server it shows, loading and quiet refresh,
one write at a time, dropping answers for a server no longer shown) moved unchanged into a plain class
`AdGuardServerSettingsPage` (`viewmodel/adguard/AdGuardServerSettingsPage.kt`), which the ViewModel runs in its
`viewModelScope`. Its read now returns the whole settings snapshot (`AdGuardServerSettingsCalls.read`), kept in the
page state as `settings`; the switches' `values` are derived from it as before. The Security screen's loading/error
items, notice card and failure text moved to `ui/screens/adguard/AdGuardSettingsPageParts.kt` so the next pages show
them the same way. No behaviour change.
**Why.** User rules, Blocklists, Parental and Access each need the same page logic plus a list; without this each
would copy about 150 lines (AdGuard plan §0.11 I4).
**Verified.** gate passed (636 tests per flavor, unchanged; lint no new issues; both release APKs; instrumented tests
compile). `AdGuardSettingsPageViewModelTest`: only its fake changed (it returns a snapshot built from its values);
no assertion changed. **not verified:** nothing on a phone (no visible change).
**Size.** not measured for this refactor (no new code paths); the clean-build size is recorded with the screen
(Task 5).

**What to test on your phone**
Nothing new; Settings → Security behaves as in section K of `docs/phone-test.md`.

---

## 2026-12-18 — Docs: third plan review, live User rules check, Slice 8.5 plan drafted

**What.** AdGuard plan **§0.11** (findings I1–I9, order from here); a new plan
`docs/superpowers/plans/2026-12-18-adguard-user-rules.md` for Slice 8.5 (five tasks; the owner said yes to
decisions R1–R6 the same day); screens design §7.8 rewritten; `docs/API.md` §3.4/§3.5, `docs/adguard-dashboard-inventory.md` §3.10,
CLAUDE.md §9/§12/§15 and handoff.md §1–§4 brought in line; the AdGuard plan's §4.6 corrected.
Live facts, checked on the owner's throwaway account (a throwaway server created and deleted; the other server's
rules restored to empty; the token revoked, 401 afterwards) and on the signed-in website with headless Chromium:
- the website has an **on/off switch per rule** and stores an off rule as **`!rule<rule>`** (bundle: `/^[!#]rule/`);
- the official API **does not check rule syntax**: any text up to 1024 characters is stored; 1025 → 400
  `FIELD_WRONG_VALUE` on `user_rules_settings.rules[<index>]`;
- the rule limit is **account-wide** (`account/limits.user_rules.used` = the sum over servers; the website's "Rules
  added" too); `rules_count` skips **only** `!` lines (`""` counts: the earlier note in API.md was wrong); over the
  limit → 400 `FIELD_REACHED_LIMIT` on `user_rules_settings.rules`, nothing applied;
- the website's four rule types (`||x^`, `@@||x^`, custom as typed, `!comment`), new rules first, duplicates allowed.
**Why.** The owner asked for a critical review before 8.5. Built as designed, 8.5 would have shown switched-off
rules as odd comments, trusted AdGuard to reject bad rules (it doesn't), shown a per-server counter for an
account-wide limit, and copied the Security page's ViewModel into every list page.
**Verified.** Every fact above from the live API, the website's own requests or its public bundle on 2026-12-18
(commands in the session; spec v1.17.4, changelog unchanged since 2026-10-30); CI green on `84d3fb1` (run
50226494796). Named files, classes and sections checked against the tree. **not verified:** nothing built or run
(owner: gate after the implementation); nothing on a phone (docs only).
**Size.** no code change.

**What to test on your phone**
Nothing new.

---

## 2026-12-18 — Docs: Slice 8.1b done

**What.** Slice 8.1b marked done in its plan (status line, the 18 tests and the mutations as run), the AdGuard plan
(§0.10 order item 1 done, a "Done 2026-12-18" note under Slice 8.1b; next is 8.5 User rules), PROJECT.md (§5.4, the
roadmap line and the `data/adguard/settings/` row), CLAUDE.md (§9: list writes go through `editServerList`, whose
edit may refuse; rules are stored verbatim; §15 next step), `docs/API.md` §3.5 (the live list facts below and what
the app now does) and handoff.md (§1 to §4; the example task is now Slice 8.5).
Live facts, checked 2026-12-18 on a throwaway server of a throwaway account (deleted afterwards): rules keep the order
sent and are stored verbatim (no trimming; duplicates and empty rules kept; `rules_count` skips empty rules and `!`
comments); `rules: []` clears all rules; `access_settings` is partial inside, so sibling lists survive; a
`blocked_services` write replaces the list (one entry sent leaves only that one on), and a read always lists the whole
catalog (141 services); `filter_list` is replaced, an entry sent with `enabled:false` stays, and an unknown
`filter_id` is refused with 400 `FIELD_WRONG_VALUE` with nothing applied.
**Why.** The docs must say what the code does and what was checked live before 8.5 builds on it.
**Verified.** Every named file, class and plan section checked against the tree; no line over 120 characters added.
**not verified:** nothing on a phone (docs only).
**Size.** no code change.

**What to test on your phone**
Nothing new.

---

## 2026-12-18 — AdGuard list edits: fresh read, complete list, re-read (Slice 8.1b Task 2)

**What.** `AdGuardServerListEdit.kt` (new): `editServerList(writes, account, serverId, list, edit)` is the one way to
change a server's list (user rules, blocklists, blocked services, the three access lists). Under the server's write
lock it reads the settings fresh, stops when that read lacks the list (`ListUnknown`; a missing list is never taken
as empty), applies the edit once to the fresh list, sends nothing when the edit refuses (`Refused`, the edit returns
`null`) or changes nothing (`Unchanged`), sends the **complete** edited list, then re-reads. `applied` says whether
the change is in the re-read (entries added present, entries removed absent, so a grown service catalog or AdGuard's
order isn't a failure; a reorder or a duplicate change must read back exactly); when the re-read fails or lacks the
list, the write's status decides. `AdGuardSettingRegistry` gains the six list rows (`lists`), each knowing its
section, field and how one entry is written. No page uses it yet (8.5 is first); no strings, no screen change.
**Why.** AdGuard replaces a whole list with what is sent, so a write from a page's old copy, or from a list read
short, would delete the user's entries (AdGuard plan §0.10 H3). One path, built and tested once, keeps every page
from getting this wrong.
**Verified.** gate passed (636 tests per flavor, +18; lint no new issues). 18 new tests in `AdGuardServerListEditTest`
(15 against MockWebServer; the two-edits-at-once test runs the internal core with fake calls under `runTest`, the first
edit's write and re-read each held open by a `CompletableDeferred`, no real clock; two check the registry rows).
Mutation checks, each caught: a missing list read as empty → 2 tests failed; sending only the added entries → 4; the
fresh read outside the lock → 1 (the two-edits test); the re-read outside the lock → the same test failed; `applied`
from the write's status alone → 3; a refusing edit taken as "no change" → 1; `applied` always true when the re-read
lacks the list → 2. An independent code review (subagent) found no blockers; its points fixed here: the two-edits test
used real threads and `Thread.sleep` (now deterministic), two branches were untested (re-read without the list; write
answer lost but re-read shows the change), and the edit couldn't refuse (now `Refused`). A second look at the fixes
found the two-edits test couldn't tell the first edit's re-read from the second edit's read; it now holds that re-read
open too and tags each call. Deferred: comparing `rules_count` with the re-read. Note for tests: MockWebServer's
`DISCONNECT_AT_START` on a reused connection came back as an empty 200, so the dropped-connection cases use
`DISCONNECT_AFTER_REQUEST` and a client without connection retry. **not verified:** nothing on a phone (no visible
change); no page calls this yet.
**Size.** foss release APK 4,305,272 → 4,305,272 bytes (±0; clean builds; no caller yet).

**What to test on your phone**
Nothing new; Settings → Security behaves as in section K of `docs/phone-test.md`.

---

## 2026-12-18 — AdGuard settings read keeps every value (Slice 8.1b Task 1)

**What.** New plan `docs/superpowers/plans/2026-12-18-adguard-settings-snapshot-and-list-writes.md` (Slice 8.1b,
AdGuard plan §0.10 H2 and H3). Task 1, a refactor: `AdGuardServerSettingsSnapshot` (new) holds all 13 values of one
settings read (lists, the blocking answer, TTL and the top-level switches), with `null` meaning "unknown"; the DTO is
mapped once (`toSnapshot()`), and a list with a `null` element or an entry without its id or `enabled` becomes unknown
instead of shorter. `serverSettings` returns the snapshot; the registry's on/off rows read from it; the Security
page's ViewModel factory keeps the registry's values, so the page behaves exactly as before. The parental schedule is
not read yet (8.7).
**Why.** 8.1's read kept only on/off values, so every later page would have needed a second read path (H2); and a
list read short would be sent back short by the list writes of Task 2, deleting entries on the user's account.
**Verified.** gate passed (618 tests per flavor, +6; lint clean). The 6 new tests in
`AdGuardServerSettingsSnapshotTest`; existing tests changed only where a type changed (two lines map to the snapshot
first), none in what they expect. Mutation checks: reading string lists with `filterNotNull` → 1 test failed;
skipping entries without id or `enabled` (`mapNotNull`) → 2 tests failed. **not verified:** nothing on a phone (no
visible change).
**Size.** foss release APK 4,305,272 → 4,305,272 bytes (±0; clean builds).

**What to test on your phone**
1. Settings → Security still shows and changes the five switches as in section K of `docs/phone-test.md`.

---

## 2026-12-18 — Docs: second plan review, Slice 8.1b next, pages reordered

**What.** AdGuard plan `2026-11-26-adguard-dns-integration.md` **§0.10**: a second critical review after Slice 8.1
(findings H1–H9) and the order from here. In short: the phone run is still the step that lowers risk most; before
more pages, **Slice 8.1b** finishes the settings foundation (a snapshot of all of a server's settings, because 8.1's
data layer keeps only on/off values; and one safe list-edit path, because AdGuard replaces a whole list with what is
sent, so a mistake would delete a user's rules or blocklists); the pages then follow risk and value (User rules,
Blocklists, Parental, Access, server group, Advanced); Logs is split into three parts. Docs corrected to match:
handoff §1–§4 (CI green on the tip, next plan 8.1b, example task), CLAUDE.md §9 (a list write starts from a fresh
read and never sends a missing list), §12 (network today), §15; `docs/API.md` §3.5 (a stale "[verify]" on lists; the
VIEWER case can't happen while no `X-Account-Id` is sent; the blocking answer is written as a whole object);
PROJECT.md §5.4, §8, §10; screens design §9 (order note). No code.
**Why.** The owner asked for a critical look at the plan and the next step before 8.2 is built.
**Verified.** Docs only, no gate (owner: gate after the implementation). Claims checked against the code at
`7501ce5` (`AdGuardServerSettingsCalls.kt`, `AdGuardServerSettings.kt`, `AccountRepository.kt:137`,
`AdGuardCredentialInterceptor.kt:91`), `gh api …/pulls` and `…/actions/runs` (no pull request; tip CI run
50179814534 green), and the live AdGuard spec and changelog (v1.17.4, read 2026-12-18). **not verified:** nothing on
a phone.
**Size.** unchanged (no code).

**What to test on your phone**
1. Nothing new; `docs/phone-test.md` is still waiting to be run (H1).

---

## 2026-12-17 — Docs: Slice 8.1 done

**What.** Slice 8.1 Task 4, docs only. PROJECT.md §5.4 (Security built), the file list (`data/adguard/settings/`, the
page ViewModel and screen) and §10 (a VIEWER account isn't shown read-only yet: its writes go out and AdGuard's 403
undoes them with a message); CLAUDE.md §15; AdGuard plan §0.9 (8.1 done, with its two changes from the split table:
the write locks live in `ApiClient`, no shared row model was needed); screens design §7.6 (the off hint is our wording,
the dashboard's look while Security is off was not seen); docs/API.md §3.5 (the app's write path); the 8.1 plan marked
done; `docs/phone-test.md` section K (Security); handoff §1 (612 tests, 4,305,272 bytes, the gate's memory flags in
this sandbox) and §3 (next: 8.2 Advanced).
**Why.** The user asked for all relevant docs to be updated with the work (CLAUDE.md §5; plan §0.9 G4).
**Verified.** read back against the code and the gate results of the three entries above. **not verified:** nothing
on a phone.
**Size.** no change (docs only).

**What to test on your phone**
docs/phone-test.md section K.

---

## 2026-12-17 — AdGuard: Settings → Security

**What.** Slice 8.1 Task 3: the website's Security page in the app. Settings shows a **Security** row in the AdGuard
server group, under Devices, once a server is chosen. The page (`ui/screens/adguard/AdGuardSecurityScreen.kt`,
`Page.ADGUARD_SECURITY`) has "Server: <name>" under its title, the **Security** switch, and the four protections
under it with AdGuard's descriptions: malicious, phishing and scam domains; newly registered domains; typosquatting;
IDN homograph attacks. While Security is off the four stay visible with their values, greyed out, with the note "These
protections work only while Security is on." Pull to refresh, the loading spinner, the error card with Retry or Sign
in, and a note when the server no longer exists, as on the device pages. Titles and descriptions copy the dashboard's
wording, read live 2026-12-17 (D15 comments in `strings.xml`); the off note and the error messages are ours.
**Why.** First page on the new write path (AdGuard plan §0.9 Slice 8.1); until now an AdGuard user could change no
filtering setting in the app.
**Verified.** gate passed (612 tests per flavor, lint no new issues, both release APKs, instrumented tests compile).
The page's logic is tested in the previous entry; the screen itself has no JVM test. Previews light and dark: loaded,
Security off, saving, offline, server gone. No new compiler warnings: this commit also adds the coroutine opt-in that
`AdGuardServerWritesTest` (two entries down) lacked. **not verified:** the page has **not been seen on a phone** or
rendered here (previews are not rendered in this environment); TalkBack and the largest font are unchecked.
**Size.** foss release APK 4,299,152 → 4,305,272 bytes (+6,120; clean builds; the previous two entries added nothing
until this page used them).

**What to test on your phone** (also docs/phone-test.md section K)
1. Settings shows "Security" under Devices once a server is chosen; it opens with "Server: <name>".
2. The five switches match the dashboard's Security page, with its descriptions.
3. Change one of the four: it moves at once with a spinner; the dashboard shows the change after a reload.
4. Security off: the four are greyed out with the note; on again: they can be changed, with their old values.
5. Change a switch on the dashboard, pull down in the app: the app shows it.
6. Airplane mode, change a switch: it goes back and the connection message shows.
7. *Optional:* delete the chosen server on the dashboard, change a switch: "This server no longer exists. Pull down
   to refresh."; pull down: the note to choose another server.
8. Light, dark, largest font, TalkBack: rows read title, description and state; nothing is cut off.

---

## 2026-12-17 — AdGuard settings page logic: the switch moves at once, the re-read decides

**What.** Slice 8.1 Task 2: `viewmodel/adguard/AdGuardSettingsPageViewModel`, the logic for any AdGuard page made of
on/off server settings (Security first; Advanced and the others reuse it). It loads the settings of the active AdGuard
account's chosen server, and again quietly when the page is opened again. A change shows at once with a spinner on
its row; the write and its re-read run under `AdGuardServerWrites` for that account and server, so another screen's
write to the same server waits. What AdGuard reads back is shown, whatever the write's status said; only when the
re-read fails too does the status decide. A failed change goes back with a message (offline, not allowed, server
gone, too many requests, unknown); an expired sign-in shows "Sign in". One change at a time on a page; answers for an
account or server no longer shown are dropped.
**Why.** The write path every settings page and Home's switches share (AdGuard plan §0.9, D20). AdGuard once answered
500 to a write it had applied (docs/API.md §3.5), so the status alone can't decide.
**Verified.** gate passed on this commit's files (612 tests per flavor, lint no new issues, both release APKs, instrumented
tests compile). 18 new tests with fakes and a test
dispatcher: no account or no server (no call), load, quiet refresh, read errors, server gone, switching server, the
order read → write → read, the re-read winning over a failed and over a successful status, a change made elsewhere
arriving with the re-read, offline undo with message, 403/404/429 messages, expired → Sign in, one change at a time,
no write for the same value, an unknown value or another page's row, waiting for another screen's lock, an answer
dropped after the server changed. Mutation checks, each caught: trusting the status only (3 tests fail), no lock (1),
no stale-answer check and no cancel on reset together (1). Either of those last two alone is not caught, because each
covers the other.
**not verified:** nothing on a phone (the page is the next entry).
**Size.** foss release APK 4,299,152 → 4,299,152 bytes (±0): R8 removes it while no screen uses it.

**What to test on your phone**
See the next entry (docs/phone-test.md section K).

---

## 2026-12-17 — AdGuard settings: registry, one-field writes, one write per server

**What.** Slice 8.1 Task 1 (plan `2026-12-17-adguard-settings-foundation-and-security.md`), data only, no screen yet.
New package `data/adguard/settings/`: `AdGuardSettingRegistry` (the Security page's five switches as data: where
each lives in AdGuard's settings and how to read it), `AdGuardBooleanSetting.body(value)` (a write body with only
the one changed field), `AdGuardApi.serverSettings` / `setServerSetting` (the existing `GET`/`PUT
/oapi/v1/dns_servers/{id}/settings`, now called), and `AdGuardServerWrites` (one coroutine lock per account and
server, shared app-wide through `ApiClient.adGuardServerWrites`). The plan itself is added too.
**Why.** Every AdGuard settings page (8.1–8.7) and Home's switches (Slice 6) write through this. AdGuard's `PUT` is
partial also inside nested objects (docs/API.md §3.5), so a one-field body can't undo a change made on the website
meanwhile; the lock keeps two screens from writing the same server between a write and its re-read.
**Verified.** gate passed on this commit's files (594 tests per flavor, lint no new issues, both release APKs, instrumented tests
compile). 13 new tests: exact bodies, a round trip from
each row's body back through its reader, registry reads (missing section reads as unknown), unique ids,
MockWebServer `GET`/`PUT` with 404, 401, 500, broken body, no connection and a refused field, and the lock (same
server waits, another server or account doesn't, a failed write frees it). Mutation checks, each caught: an extra key
in the body (3 tests fail), a row reading another field (2), one lock per account (1), no lock (1).
**not verified:** nothing on a phone (no screen uses it yet).
**Size.** foss release APK 4,299,152 → 4,299,152 bytes (±0; clean builds): R8 removes the new code while nothing
calls it.

**What to test on your phone**
Nothing yet; the Security page (next entries) uses this.

---

## 2026-12-17 — Docs: one phone-test script for everything since 2026-11-28

**What.** New `docs/phone-test.md`: the "What to test on your phone" lists of every CHANGES entry from 2026-11-28 to
2026-12-17 as one ordered script in ten sections (install, NextDNS first sign-in and profiles, several accounts,
removing a profile, shortcut and tile, AdGuard sign-in and account page, devices list, device page and "Use on this
phone", look and accessibility, optional). Each check says what to do and what should happen; duplicates are merged and
superseded checks are listed at the end with the reason. Handoff §1 and §3 (its example task is now Slice 8.1) and
AdGuard plan §0.9 point to it.
**Why.** AdGuard plan §0.9 G1: the branch's 30 commits never ran on a phone, and the checks were spread over 40 entries.
**Verified.** Docs only, no gate. Each list was extracted from CHANGES.md by a script and checked off by hand against the
new file; the Change Provider check (H8) was compared with `currentUnlistedProvider` in `ProviderSelection.kt` (the AdGuard
row shows only while it is the current provider).
**Size.** unchanged (no code).

**What to test on your phone**
1. Run `docs/phone-test.md` on the tip's CI APK.

---

## 2026-12-17 — Docs: D20 and D21 decided

**What.** The owner said yes to **D20** (Slice 8, settings, before Slice 6, Home) and **D21** (milestone **M1** before
full parity). Recorded as decided in CLAUDE.md §14 and §15, AdGuard plan §0.8's tail and §0.9 (G2, G8, order from
here), screens design §9, PROJECT.md §5.4 and §8, handoff §3. Handoff §1 also notes that this session's network
first refused `dl.google.com` and the AdGuard hosts (proxy 403) and reached them after the owner allowed full access.
No code.
**Why.** The decisions were open in every doc that names them; a new session would otherwise ask again.
**Verified.** Docs only, no gate. `grep -n "D20\|D21"` over the five files shows no "open" left for either.
**Size.** unchanged (no code).

**What to test on your phone**
Nothing new.

## 2026-12-17 — Docs: critical review of the plan, Slice 8 split, phone gate first

**What.** AdGuard plan `2026-11-26-adguard-dns-integration.md` **§0.9**: a critical review after the devices work
(findings G1–G9) and the order from here. In short: run the phone test before more is stacked (one script, then a draft
pull request and a merge); build **Slice 8 (settings) before Slice 6 (Home)**, split into **8.1–8.9**, starting with
the settings write foundation and the Security page; a first milestone **M1** (8.1–8.7, Logs, Home, wording) before
the rest of parity. Two new open decisions for the owner: **D20** (Slice 8 before 6) and **D21** (M1), CLAUDE.md §14.
Docs that had drifted were corrected: handoff §1–§4 (was at 2026-12-13), CLAUDE.md §6 (test count), §12 (settings PUT
is partial; API keys get 401 on the private API; today's network refusal), §15; `docs/API.md` §3.2, §3.9, §5 (API-key
answer of 2026-12-01; private per-item writes of 2026-11-28); PROJECT.md §5.4, §8, §10; screens design §9 (order
note). No code.
**Why.** The owner asked for a critical look at the plan before more is built. The branch holds 30 commits that never
ran on a phone, and the planned next slice (Home's server switches) would have been the first server-settings write
without the foundation that every settings page needs.
**Verified.** Read only, no gate (owner: gate after the implementation). Evidence for each finding is in §0.9:
`git rev-list --count 76217a2..HEAD` = 30 and `git diff --shortstat` (141 files, +11,577 / −835); `gh api` workflow
runs (tip `2b612a3` green, run 49490652457; four earlier runs cancelled); `grep` of the app code
(`updateDnsServerSettings` has no caller; only v2 list paths in `AdGuardApi.kt`); a count of the "What to test" items
since 2026-11-28 (~90). `curl` of the AdGuard spec and changelog was refused by the session's network settings (proxy
403), so the spec version is the one read on 2026-12-15 (v1.17.4). **Not verified:** no phone; no build.
**Size.** unchanged (no code).

**What to test on your phone**
1. Nothing new. The next step is one phone-test script for everything since 2026-11-28 (handoff §3 item 2).

---

## 2026-12-15 — Docs and verification: AdGuard devices plan complete

**What.** Plan `2026-12-13-adguard-devices-and-phone-use.md` Task 5: every box ticked with its result; "Deferred to
Slice 8" shortened to what is really left; AdGuard plan §0.8 progress (Slice 7 part 2 done; next Slice 6 reduced);
CLAUDE.md §12 (the AdGuard hosts and `dl.google.com` were reachable today; the dashboard string table) and §15. No code.
**Verified.** Clean `assembleFossRelease`: **4,299,152 bytes** (last clean measurement 2026-12-01: 4,220,436; the
2026-12-13 work had none, so +78,716 covers both days). R8, without a phone: the release `mapping.txt` keeps all 54
AdGuard DTO classes under their names and renames no field (the new `AdGuardDedicatedAddressesDto` and the newly used
update DTOs included). Gate on the last code commit `31b0f57`: 581 tests per flavor, lint no new issues. Live access
ended: the API token used today was revoked (`revoke_token` → 200; the token then gets 401), the throwaway device and
server were deleted, the headless browser's saved session deleted. **Not verified:** no phone; the R8 check shows
names are kept, only a real sign-in on a phone proves the requests parse.
**Size.** foss release APK 4,220,436 → 4,299,152 bytes (+78,716; clean builds, 2026-12-01 → 2026-12-15).

---

## 2026-12-15 — AdGuard devices: last activity, add opens the device, current device in Change Provider

**What.** (plan Task 4d)
- **Devices list:** each row also says when the device was last active ("2 hours ago"), the website's *Last activity*
  column (official `stats/devices`, 90 days, read with the list; if that read fails only this part is left out).
- **Add device** now opens the new device's page, where "<name> added" shows and **Use on this phone** is right there
  (the website also goes on to its "connect" step after adding).
- **Settings → Change Provider:** when this phone uses an AdGuard device (chosen with "Use on this phone"), a selected
  row "AdGuard DNS account" is on top, saying to change it on the device's page or choose another provider below.
  Before, no row looked selected. New pure rule `currentUnlistedProvider` (`ProviderSelection.kt`).
- The "device limit reached" message now says a device can be removed in the app (open it, then Remove device).
**Why.** The website's list shows last activity; the add flow should end where the device is put to use; Change
Provider must show what the phone uses (left over from plan Task 2).
**Verified.** Tests first: `AdGuardDevicesViewModelTest` +2 (27; one existing test now counts list reads instead of all
calls, because a load also reads activity), `ProviderSelectionBehaviorTest` +2 (6). Mutations, each caught and restored: activity not put on
the rows; an unlisted provider never found. Gate passed: 581 tests per flavor (577 + 4), lint no new issues, both
release APKs, instrumented tests compile. **Not verified:** previews not seen; nothing tried on a phone.
**Size.** measured at the end of this work (Task 5).

**What to test on your phone**
1. Settings → Devices: a device that was used recently says e.g. "Android · 2 hours ago"; one unused for 90 days says
   only its type.
2. Add device: after Add, the new device's page opens and "<name> added" shows; Back returns to the list, which has it.
3. Use on this phone on a device, then Settings → Change Provider: the top row "AdGuard DNS account" is selected with
   the explanation; tapping NextDNS or another provider switches away as before.
4. With the plan full, Add device: the message mentions removing a device in the app.

---

## 2026-12-15 — AdGuard device page

**What.** Settings → Devices → tap a device: its own page (`ui/screens/adguard/AdGuardDeviceScreen.kt`, Settings page
`ADGUARD_DEVICE`), laid out like the AdGuard website's *Device settings* page, which was read live today:
- **Protection is enabled / disabled** switch.
- **Use on this phone** (our Android part): "This phone uses this device." or a button that sets this phone's Private
  DNS to the device. Without the permission to change Private DNS, the button leads to Settings → Activation instead.
- **Device**: type, name and server, each changed in a dialog (the server row shows only with two or more servers).
- **Connection information**: last activity ("5 minutes ago", or "No requests in the last 90 days").
- **Encrypted DNS server addresses**: the Private DNS hostname to type into Android, DNS-over-TLS, -HTTPS, -QUIC.
- **Plain DNS server addresses**: dedicated IPv4 ("No dedicated IPv4 addresses available" on Starter) and IPv6.
- **Actions → Remove device**, with the website's warning, plus "Private DNS on this phone will stop working" when
  this phone uses the device.
Tapping an address copies it. Devices list rows now open their page (with an arrow). Showing the Devices list or a
device again reads it again quietly, so a rename, move or removal (here or on the website) shows up. Labels use the
website's own wording where it has one (D15; the dashboard key is in a comment next to each string).
**Why.** Plan Task 4c: parity with the website's device page, plus the Android-only "Use on this phone".
**Verified.** `AdGuardDeviceViewModelTest` +2 (26) and `AdGuardDevicesViewModelTest` +1 (25), tests first: the same
device opened again is read again while the page stays; after a removal the page starts afresh instead of leaving
again; the Devices list re-reads quietly when shown again (one existing test no longer opens twice: that was the old
"load once" rule). Mutations, each caught and restored: no re-read on a second open (device page, list); a removed
state kept for the same device. The screen follows the settings-page checklist (screens design §5): scaffold with
"Server: <name>", group labels, `ToggleSettingRow`, `NavigationSettingRow` + arrow, `ResourceSettingRow`,
`RadioSettingRow` in `FormDialog`, `DestructiveConfirmationDialog`, the wavy spinner and `LoadingError`, snackbar for
results; copying works like the NextDNS Setup page (clipboard + toast). Previews light and dark: other device, this
phone, no permission, rename with an error, remove dialog, offline. Gate passed: 577 tests per flavor (574 + 3),
lint no new issues, both release APKs, instrumented tests compile. **Not verified:** previews
not seen (no Android Studio here); nothing tried on a phone.
**Size.** measured at the end of this work (Task 5).

**What to test on your phone**
1. Settings → Devices: each row has an arrow; tap one: its page opens with the name as the title and "Server: <name>"
   under it, then the sections listed above.
2. Turn **Protection** off: the switch moves at once and the title reads "Protection is disabled"; the AdGuard website
   shows it off. Turn it on again. In airplane mode the switch goes back and a message says to check the connection.
3. **Use on this phone** on a device: "This phone now uses <name>." shows, the card says "This phone uses this device",
   Android's Private DNS (Settings → Network → Private DNS) shows the device's hostname, and Home shows protection on.
   Back on the Devices list, that row says "This phone".
4. Without the permission (a fresh install that skipped activation): the button reads "Allow changing Private DNS" and
   opens Settings → Activation.
5. Tap **Device name**, clear it, Save: "Enter a name." Type a new name, Save: "Saved", the title changes, and the
   website shows the new name. Same for **Device type**.
6. With two servers on the account: tap **Server**, choose the other one, Save: "Saved"; back on Devices the device is
   gone from this server's list (it moved).
7. Tap an address: it is in the clipboard (paste it somewhere) and "Copied to clipboard." shows.
8. **Remove device** on a spare device: the dialog shows the website's warning; Remove: back on the list without that
   device; the website agrees. On the device this phone uses, the dialog also warns about Private DNS.
9. Rename a device on the website, then open it in the app again: the new name shows after a moment.
10. Light and dark theme, and font size at the largest: long addresses wrap, nothing is cut off; TalkBack reads each
    address row with "Copy".

---

## 2026-12-15 — AdGuard device page: the ViewModel (no screen yet)

**What.** New `viewmodel/adguard/AdGuardDeviceViewModel.kt` (plan Task 4b): the state and rules of one AdGuard
device's page. Opening reads the device, its dedicated addresses, the server's device activity and the account's
servers **at the same time**, once per account and device. The protection switch shows the new value at once and
goes back if AdGuard didn't apply it; name, type and server are changed through a dialog (the name is checked and
trimmed first; an unchanged value sends nothing); Remove asks first. Only one AdGuard write runs at a time, and after
each the device is **read again and the re-read wins** over the write's status. **Use on this phone** writes this
phone's Private DNS with the device's own DoT hostname, once however often tapped; without the permission nothing is
written and the page says so. Answers for another account or device are dropped. The production wiring writes through
`DnsRepository.changeEnhancedSelection(ADGUARD_ACCOUNT, …)` (D19's own slot).
**Why.** Plan Task 4b; the screen comes next.
**Verified.** Tests first: `AdGuardDeviceViewModelTest` (24, fakes for the AdGuard calls, the phone setting and the
Private DNS writer). Mutations, each caught and restored: second "Use on this phone" tap not ignored; two writes at once;
name not checked; a 404 on remove not treated as removed; missing permission reported as success; the re-read
ignored (this one first survived: the test now also checks that no failure message appears); the stale-answer guards
(layered: `reset()` cancels, `load()` cancels, then the key check; removing all three fails the test). Gate passed: 574 tests per flavor (550 + 24),
lint no new issues, both release APKs, instrumented tests compile. **Not verified:** no phone (no visible change yet).
**Size.** not measured.

---

## 2026-12-15 — Share the AdGuard "phone setting" flow (refactor, no behaviour change)

**What.** The flow that tells the Devices page whether this phone uses an AdGuard device (provider + saved AdGuard
hostname) moved out of `AdGuardDevicesViewModel.Factory` into `adGuardPhoneSettings(selections)` in the same file,
unchanged, so the device page's ViewModel (next commit) uses the same code.
**Why.** One rule for "this phone" on both pages; a refactor in its own commit (CLAUDE.md §5).
**Verified.** Gate passed: 550 tests per flavor (unchanged), lint no new issues, both release APKs, instrumented
tests compile. **Not verified:** no phone (no visible change).
**Size.** unchanged in behaviour; not measured.

---

## 2026-12-15 — AdGuard device page: the calls it needs (no screen yet)

**What.** New `data/adguard/device/AdGuardDeviceDetailCalls.kt` with the official AdGuard calls the device page uses
(plan `2026-12-13-adguard-devices-and-phone-use.md`, Task 4a): `deviceDetail` (one device with its DNS-over-TLS,
-HTTPS and -QUIC addresses), `dedicatedAddresses` (the device's own IPv4/IPv6; new endpoint in `AdGuardApi`),
`deviceLastActivity` (when each device of a server last sent a request, last 90 days), `setDeviceProtection`,
`changeDevice` (name, type or server, one field per request) and `removeDevice`. New models in
`AdGuardDeviceModels.kt`: `AdGuardDeviceAddresses`, `AdGuardDeviceDetail`, `AdGuardDedicatedAddresses`,
`AdGuardDeviceChange`. Nothing calls them yet: the ViewModel and screen are the next commits.
**Why.** The device page shows and changes these, as the website's *Device settings* page does.
**Safety.** An address is kept only if it is a plain `tls://`, `https://` or `quic://` address **without a login
inside**, so the DoH-with-password address can't reach the screen or the clipboard (AG-21). A blank or 65-character
name is never sent: AdGuard itself **accepts a blank name** and stores `""` (tried live today), so this check is the
only guard.
**Verified.** Tests first: `AdGuardDeviceDetailCallsTest` (18, MockWebServer): exact method, path, query and body;
parsing of the real answers (a new scrubbed fixture `device_dedicated_addresses.json`, recorded today); 404 in both
shapes, 401 empty, 400 with a field error, malformed JSON, empty body, offline, and a failing second stats page.
Mutations, each caught and restored: login inside an address kept; scheme not checked; name check dropped; stats cursor
not followed; a zero time kept as activity. Live (throwaway device and server, deleted again): every call and answer
shape above. Gate passed: 550 tests per flavor (532 + 18), lint no new issues, both release APKs, instrumented tests compile. **Not verified:** no phone (nothing visible changes).
**Size.** not measured (no screen change; measured at the end of the device page work).

---

## 2026-12-15 — Docs: the AdGuard device page planned against the live website

**What.** Plan `2026-12-13-adguard-devices-and-phone-use.md`, Task 4 revised: the device page follows the AdGuard
website's *Device settings* page section by section (protection, type, name, server, connection information,
encrypted and plain addresses, remove), with "Use on this phone" under the protection switch; the Devices list rows
open their device and show the last activity; four steps (4a data, 4b ViewModel, 4c screen, 4d list and Change
Provider). What is left for later is listed with the reason (DoH password needs secret handling; linked IP, clear
logs/statistics and the connection protocol exist only in the private API). No code.
**Why.** Owner, 2026-12-15: parity with the website "as close as possible", with a throwaway account and the website
login allowed for checking.
**Verified.** Gate on `8d59253`: 532 tests per flavor, lint no new issues [run]. OpenAPI v1.17.4 and changelog
unchanged [live]. The website's Devices and Device settings pages read signed in (screenshots and text, the
dashboard's string table) and the device calls tried on a throwaway device and server, both deleted again [live]:
results in the plan. **Not verified:** no phone.
**Size.** unchanged (docs only).

---

## 2026-12-13 — AdGuard devices list and "Add device"

**What.** Settings → AdGuard DNS server → **Devices** (the row shows once a server is chosen): the devices of the
server being configured, sorted by name, each with its type icon, type, "This phone" when the phone's Private DNS is
set to it (Task 2's rule; marked and written, not colour alone) and "Protection off" when it is off. A line says when
the phone uses an AdGuard device this server doesn't list. "N of M devices on your plan" under the list. **Add
device**: name (starts with this phone's model) and type (nine, as on the AdGuard dashboard); the device is added to
the server the page shows. Before adding, the plan's device limit is read; a full plan gets its message without a
refused request. Each AdGuard refusal has its own message (limit, name, not allowed, server gone, not in plan, too
many requests, offline). After adding: "<name> added", the new row, and the list and usage read again. Pull to
refresh; nothing loads until the page opens, and only once per account and server. New:
`data/adguard/device/AdGuardDeviceModels.kt`, `AdGuardDeviceReads.kt` (`devicesOf` follows the v2 cursor, max 20
pages of 100; skips devices without id or of another server; `createDevice`; `deviceUsage`),
`viewmodel/adguard/AdGuardDevicesViewModel.kt`, `ui/screens/adguard/AdGuardDevicesScreen.kt`; page
`ADGUARD_DEVICES`. Plan `2026-12-13-adguard-devices-and-phone-use.md` Task 3 (with the list page and Settings row
moved in from Task 4; differences listed there). A device's own page ("Use on this phone", protection, addresses,
remove) is Task 4: tapping a row does nothing yet.
**Why.** First step of using an AdGuard device on this phone: see the account's devices and add this phone as one.
**Verified.** CI's gate green on `c03c4e3` (GitHub run 49076846716: unit tests of both flavors, lint with no new
issues, both release APKs, instrumented tests compile; this also compiles Tasks 0–2's Android files). Before that, a
local harness (CLAUDE.md §12: no Android SDK in the session), with the project's
versions (Kotlin 2.2.10, Retrofit 3.0.0, OkHttp/MockWebServer 5.4.0, coroutines 1.11.0; from Maven Central, local
only): 83 tests OK (41 new: `AdGuardDeviceReadsTest` 17 with MockWebServer, `AdGuardDevicesViewModelTest` 24);
the first harness still 68 OK. Mutations, each caught and restored: limit pre-check skipped, cursor not followed,
device without id kept, name check dropped (reads, ViewModel), other server's device kept, second "Add" while the
first runs, stale answers kept (all three guards removed together; each alone is a backup of the others).
**Not verified:** the test count and APK size (CI prints neither in its log); previews not seen; no phone. The AdGuard API was not tried live: the
session's network settings refused `api.adguard-dns.io` (API facts as read 2026-12-01).
**Size.** not measured (no build in this session).

**What to test on your phone**
1. With an AdGuard account active and a server chosen, Settings shows "Devices" under the server row; with no server
   chosen it doesn't.
2. Open Devices: a spinner, then the server's devices in name order, matching the AdGuard dashboard for that server
   (another server's devices are not listed). The top says "Server: <name>". Pull down to refresh.
3. Tap "Add device": the name is the phone's model and the type is Android. Clear the name and tap Add: "Enter a
   name." Type 65 characters: "Use 64 characters or fewer." Nothing is added in either case.
4. Add a device with a real name: the dialog closes, "<name> added" shows, the row appears, and the usage line counts
   one more. The dashboard shows the device on the same server.
5. With the plan's device limit reached (Starter plan: check Settings → AdGuard account → Usage), tap Add: the limit
   message shows in the dialog, and the dashboard shows no new device.
6. Airplane mode, then Add: the connection message shows and the name is kept; turn the connection on and Add again.
7. Choose another server in Settings → Server, open Devices again: that server's devices load.
8. Switch to a NextDNS account while on Devices: the app goes back to Settings.
9. Light and dark theme: rows, the dialog's type list (scrolls on a small screen) and the add button look like the
   other Settings pages; the last row is not hidden under the add button.

---

## 2026-12-13 — AdGuard device as the phone's Private DNS (logic, no screen yet)

**What.** New unlisted account provider `adguard_account` ("AdGuard DNS account", `DnsProviderCatalog.ADGUARD_ACCOUNT`):
not offered in onboarding or Change Provider (`EnhancedProviderDefinition.listed = false`,
`DnsProviderCatalog.listedProviders`; `OnboardingFlow` refuses it), kept apart from the public "AdGuard" server.
`adGuardPrivateDnsHostname(dnsOverTlsUrl)` takes a device's Private DNS hostname from its `dns_over_tls_url` (only
`tls://host` or `tls://host:853`; never built from the device id). `adGuardPhoneDeviceUse(...)` says whether the phone
uses this device, another device of the account, another provider, or a device this account doesn't list
(`UnknownDevice`: removed on the website, or another AdGuard login's). Onboarding's "choose the mode" shortcut now
checks for NextDNS rather than any account provider. Plan `2026-12-13-adguard-devices-and-phone-use.md` Task 2, D19.
**Why.** "Use on this phone" (next tasks) needs a place for the device's hostname that never overwrites the NextDNS or
custom one, and the rules for the "This phone" chip and button.
**Verified.** Local harness, not the gate (CLAUDE.md §12: no Android SDK in the session): 68 tests OK, 18 new
(`AdGuardPrivateDnsHostnameTest` 5, `AdGuardPhoneDeviceUseTest` 7, `AdGuardAccountProviderTest` 4, +1
`OnboardingFlowTest`, +1 `DnsConfigurationRepositoryTest`: NextDNS's saved hostname survives an AdGuard device and
comes back). Mutations, each caught and restored: any scheme accepted, any port accepted, provider check dropped,
`OtherDevice` dropped, `listed` filter dropped, onboarding guard dropped, AdGuard resolved from NextDNS's slot.
**Not verified:** the gate, lint, compile of `ProviderSelection.kt` and `OnboardingViewModel` (Android files); no phone.
**Size.** not measured (no build in this session).

**What to test on your phone**
1. Onboarding and Settings → Change Provider list the same providers as before (no "AdGuard DNS account" row).
2. Choosing NextDNS, a public server or a custom hostname works as before.

---

## 2026-12-13 — One saved Private DNS hostname per account provider (refactor, no behaviour change)

**What.** The saved hostname of an account-based provider is now kept per provider: NextDNS stays on the old key
`enhanced_url`, another provider `x` uses `enhanced_url.x` (no migration, no version bump; a key no longer set is
removed). `ProviderSelectionRepository.enhancedHostname(providerId)` / `setEnhancedHostname(providerId, hostname)`;
`DnsRepository.changeEnhancedSelection` / `stageEnhancedSelection` / `saveEnhancedHostname` / `enhancedHostname`
take the provider id. `NextDnsProfileRepository` reads its hostname through `DnsRepository` instead of the prefs key,
and "forget the profile" moves the phone off NextDNS only when the phone's provider is NextDNS. Plan
`2026-12-13-adguard-devices-and-phone-use.md` Task 1 (D19 = A′, owner 2026-12-13).
**Why.** An AdGuard device on the phone must not overwrite the saved NextDNS hostname (AdGuard plan §0.8 E1).
**Verified.** Local harness, not the gate: 12 new tests (`EnhancedHostnameSlotsTest`: the old key is read and written
as before, a second provider gets its own key, neither overwrites the other, restart keeps both, a removed slot's key
is deleted, unknown providers and bad hostnames are dropped, a non-account provider is refused); the existing codec,
migration, repository and configuration tests moved to the per-provider API with the same assertions. Mutations
caught: every slot written to `enhanced_url` (3 failures), resolve always reads NextDNS's slot (2), no removal of an
unset slot (2). **Not verified:** the gate, lint, compile of `DnsRepository`, `NextDnsProfileRepository` and
`SharedPreferencesProviderSelectionStore` (Android files, read by hand); no phone.
**Size.** not measured (no build in this session).

**What to test on your phone**
1. Install over the previous CI build (no reinstall). The phone keeps its NextDNS profile; Home shows the same hostname.
2. Switch NextDNS → Cloudflare → NextDNS: the same profile and device name come back.
3. Rename the device in NextDNS settings: the hostname changes, the profile stays.

---

## 2026-12-13 — Fix: removing a NextDNS profile no longer switches the phone back to NextDNS

**What.** `SettingsViewModel.onProfileRemoved` now uses the pure, tested `profileRemovalEffect(...)`
(`domain/nextdns/PhoneProfileUse.kt`). Private DNS changes only when the phone's provider is NextDNS **and** it uses
the removed profile; then it moves to the profile the account configures (if that remains) or the first remaining
one. When the removed profile is only in the saved NextDNS hostname (the phone uses another provider), only that saved
hostname moves to the fallback profile (or is cleared), so choosing NextDNS later doesn't use a deleted profile. The
configured profile is forgotten before the slow Private DNS write. Plan `2026-12-13-adguard-devices-and-phone-use.md`
Task 0.
**Why.** The old check compared only the saved hostname, which stays after the phone switches provider: deleting
that profile wrote Private DNS back to NextDNS without being asked (AdGuard plan §0.8 E2; owner decision S3: only
"Use on this phone" writes Private DNS).
**Verified.** Local harness, not the gate: 8 new tests (`ProfileRemovalEffectTest`). Mutations caught: provider check
dropped → only the bug test fails (the old behaviour); fallback ignores the configured profile → its test fails.
**Not verified:** the gate, lint, compile of `SettingsViewModel` and `NextDnsProfileRepository` (Android files, read
by hand); no phone.
**Size.** not measured (no build in this session).

**What to test on your phone**
1. NextDNS account with two profiles A and B, phone on A. Switch the phone to Cloudflare. Delete A in DNS Hub: the phone
   stays on Cloudflare. Then choose NextDNS: the phone uses B.
2. Phone on A (NextDNS). Delete A: the phone moves to B, Home shows B.
3. Phone on A, account configures B. Delete B: Private DNS stays on A; the account now configures A.
4. Delete the last profile while the phone uses it: the phone moves to the public AdGuard server, as before.

---

## 2026-12-13 — Docs: critical review of the AdGuard plan and the devices plan

**What.** AdGuard plan `2026-11-26-adguard-dns-integration.md` gained **§0.8** (findings E1–E7, order from here; it
wins over §0.7). New plan `docs/superpowers/plans/2026-12-13-adguard-devices-and-phone-use.md` for Slice 7 part 2,
split into Tasks 0–5, with the owner decision **D19** (how "Use on this phone" stores an AdGuard device's hostname;
recommended: its own hostname slot, so the stored NextDNS and custom hostnames stay untouched). Screens design §7.11
and §9 got a revision note; CLAUDE.md §6 (test count was stale: 228 → 453 per flavor, from handoff §1), §12 (sandbox
fact), §14 (D19 open), §15; handoff §1–§4. No code.
**Why.** Owner, 2026-12-13: review the plan critically before building. The review found that the Private DNS side has
one stored NextDNS hostname that an AdGuard device can't share (E1), a likely bug in removing a NextDNS profile (E2,
read in the code, not run), a next step too big for one commit (E3), and docs that disagreed with each other (E5).
**Verified.** Read the code at `2413f44` and the docs; `grep`: 453 `@Test` in `app/src/test` (matches handoff §1),
0 uses of `DashboardOnly`, 14 of `NextDnsControlOnly`. **Not verified:** the gate was not run (owner: after the
implementation); E2 is a reading of the code, not a failing test yet (plan Task 0 writes it); no live AdGuard check:
the session's network settings refused `api.adguard-dns.io` and `adguard-dns.io` (proxy HTTP 403).
**Size.** unchanged (docs only).

---

## 2026-12-01 — AdGuard DNS account page and server choice in Settings

**What.** When the active account is an AdGuard DNS account, Settings shows **"AdGuard DNS Settings"** (in the
provider group, with the account's e-mail) and a group **"AdGuard DNS server"** with **Server** (the chosen server's
name). The account page shows the e-mail and how it signed in, the plan and its status, **usage bars** for requests,
devices, servers, user rules, access rules and dedicated IPv4 addresses (D12), a link "Manage on the AdGuard DNS
website" and **Logout** (confirmation; a password sign-in's token pair is also revoked at AdGuard, an API key stays
valid and the text says so). The Servers page lists the servers (default marked, device count) and remembers the
one to configure; it never changes the phone's Private DNS (S2). New: `AdGuardAccountViewModel`,
`AdGuardAccountScreens.kt` (previews light/dark), `LoadingError(message, onAction, actionLabel)` overload (the old one
delegates to it, unchanged look), pages `ADGUARD_ACCOUNT`/`ADGUARD_SERVERS`.
**Why.** Screens design §7.0, §7.4, §7.14 (approved 2026-12-01); the owner asked for the main screen first.
**Battery and speed.** Nothing loads until a page opens; then the overview (limits + licence) and the server list are
requested **in parallel**, once per account; reopening shows the kept answers with no request (only after an error
does reopening try again); pull-to-refresh asks again. The main Settings page needs no request (e-mail and server
name come from the account store in memory).
**Verified.** gate passed (453 tests per flavor, +10; lint clean; the gate first caught a `RedundantLabel` lint error on the new activity's manifest entry, fixed). `AdGuardAccountViewModelTest` (10).
Mutation: dropping the "already loaded for this account" check failed `opening loads the overview and the servers
once`. Found in my own review and fixed test-first: after an error, reopening the page never tried again
(`opening again after a failed load tries again` failed before the fix). **Not verified:** the pages on a phone
(previews only compiled), TalkBack reading of the usage rows.
**Size.** foss release APK 4,167,588 → 4,220,436 bytes (+52,848; clean builds) for the series (account reads, sign-in, account pages).

**What to test on your phone**
1. With an AdGuard account active: Settings shows "AdGuard DNS Settings" (your e-mail) and "Server" (Default).
2. Open AdGuard DNS Settings: plan "Starter plan (free) · Active", usage bars (Requests 829 of 300,000 …). Go back and
   open it again: it appears at once (no spinner). Pull down: it reloads.
3. Server: pick another server; back on Settings, "Server" shows its name; Android's Private DNS is unchanged.
4. Logout → confirm: the account disappears from Change Account; sign in with the password again works.
5. Airplane mode, pull down on the account page: an error card with Retry; the old numbers stay.

---

## 2026-12-01 — Add an AdGuard DNS account (sign-in with password, 2FA or API key)

**What.** Settings → Change Account → **Add account** now asks **NextDNS or AdGuard DNS**. The new AdGuard sign-in
(`AdGuardSignInActivity`, not exported) has the NextDNS sign-in's layout: e-mail + password (a 6-digit code field
appears when AdGuard asks for 2FA) or "Log in with an API key instead…" (with a note on what needs e-mail sign-in
and a link to create a key), then **Server**: choose which server to configure (default preselected), **Finish**.
The account is stored encrypted and becomes the active one; Private DNS is not touched. A signed-out AdGuard
account chosen in Change Account opens the AdGuard sign-in for that account (`AccountsEvent.SignInAgain(service,
id)`). New: `AdGuardSignInViewModel` (plain ViewModel, ports `AdGuardSignInAuth`, `AdGuardAccountStore`,
`AdGuardSignInProbe`), `AdGuardSignInPages.kt` (previews light/dark), `ServiceChoiceDialog`,
`AppRuntimeRepositories.appScope` (the app's one long-lived scope, now readable).
**Why.** Screens design §7.1–7.2 (approved); without it no AdGuard account can exist, so every other AdGuard screen
depends on it.
**Security.** Password and code live only in ViewModel memory: cleared after every failed attempt (kept only between
the password and the 2FA step, plan R3), after success, cancel and when the ViewModel is destroyed; never saved
state. A token pair the app won't store (cancel, back, account limit, refused) is **revoked** at AdGuard, in the app
scope so leaving the screen can't cancel it. A pasted key is stripped of spaces/line breaks; nothing is stored until
**Finish**.
**Verified.** gate passed (443 tests per flavor at this step, +14; lint clean). `AdGuardSignInViewModelTest` (13:
success, 2FA, wrong code, wrong password, double tap, API key trim + probe, refused key, offline server list with
retry, finish saves + remembers the server, account limit, cancel revokes, back revokes, API key never revoked),
`AccountsViewModelTest` (+1). Mutations: dropping the single-flight guard failed `two submits while one runs send one
request`; always routing "sign in again" to NextDNS failed `a signed-out AdGuard account asks for the AdGuard
sign-in`. **Not verified:** the screens on a phone, the keyboard actions, TalkBack; a live sign-in through the app
(the same endpoints were checked live with curl today).
**Size.** measured once for the series: see "AdGuard DNS account page and server choice in Settings".

**What to test on your phone**
1. Change Account → Add account → AdGuard DNS → e-mail + password → (2FA code if enabled) → Server → Finish: the
   account is listed and active; Android's Private DNS is unchanged.
2. Same with "Log in with an API key instead…": paste a key with a trailing space; it works. A wrong key says
   "invalid API key".
3. Sign in, then press back on the Server page: you are back on the form (sign in again works). Close the sign-in
   from the form: nothing is added.
4. Rotate the phone on each page: what you typed stays (except after the app was killed in the background).

---

## 2026-12-01 — AdGuard account reads and a probe for unsaved credentials

**What.** `data/adguard/account/`: app models `AdGuardServer`, `AdGuardAccountOverview` (`AdGuardUsage`,
`AdGuardPlan`) and three reads on `AdGuardApi`: `signInEmail()` (the user e-mail; with an API key AdGuard sends
`null`, so the `OWNER` entry of `accounts` is used), `allServers()` (follows the v2 cursor, at most 20 pages, a failing
page fails the list, default first), `accountOverview()` (limits and licence **in parallel**; a missing licence only
leaves the plan unknown). `ApiClient.adGuardProbeApi(FixedAdGuardCredentialSource)`: the same client factory as a
stored account (host allow-list, headers, refresh), but the credential comes from memory, so a sign-in can check a
key before anything is stored.
**Why.** Plan `2026-12-01-adguard-sign-in-and-account.md` Tasks 1–2; the e-mail fallback is the live finding F-C of
the screens design.
**Verified.** gate passed (429 tests per flavor at this step, +14; lint clean). `AdGuardAccountReadsTest` (11, all
failed against `TODO()` stubs first), `FixedAdGuardCredentialSourceTest` (3). Mutations: taking the first `accounts`
entry instead of the `OWNER` one failed `falls back to the owner e-mail…`; a source that returns no credential failed
both header tests. **Not verified:** nothing on a phone needed (no UI).
**Size.** measured once for the series: see "AdGuard DNS account page and server choice in Settings".

---

## 2026-12-01 — Docs: AdGuard screens design (draft) and today's live API checks

**What.** New `docs/superpowers/specs/2026-12-01-adguard-screens-design.md`: every AdGuard web-dashboard page mapped
to a DNS Hub screen (fields, actions, data source, states, what API-key sign-ins can't do), the UI checklist taken
from the existing settings screens, the build order and five owner questions. `docs/API.md` §3.1/§3.9 and the AdGuard
plan (C8, R15, §0.7) gained the facts checked today. No code.
**Why.** Owner, 2026-12-01: plan every AdGuard screen before building, with the live API and dashboard.
**Verified.** Read-only checks with the owner's account [live 2026-12-01]: spec still v1.17.4; the private API
refuses API keys (401) and accepts the password-login token; `user.email` is null with an API key
(`accounts[].owner_email` has it); `v2/dns_servers` returns empty `device_ids`; no private-API drift
(`tools/adguard-api`, 128 operations). **Not verified:** the dashboard's current layout: a headless sign-in sends no
password request (likely bot protection), so the 2026-11-28 crawl stays the UI reference (design §2 F-F).
**Size.** unchanged (docs only).

---

## 2026-12-01 — Stop translating ADNS's stored data (fresh installs only)

**What.** Removed the code that read settings in **ADNS's older formats**; a store without a format version now
simply means a fresh install and gets the defaults. Kept: each store's format version (`…migration_version`), so a
future format change of ours can migrate from it, and the typed decoders and validation.
- **Activation** (`ActivationMigration`): no more guessing an old install's state from the permission, the NextDNS
  sign-in and `enhanced_url`. `ActivationMigrationContext` is gone, and with it the activation store's start-up call
  into the account store (a Keystore decryption on first read).
- **Provider selection** (`ProviderSelectionMigration`): ADNS's old provider ids (`adguard_default`, `cloudflare` as
  a hostname, …) are no longer translated; the typed reader (with the catalog default) is the only path.
- **Monitoring** (`RuntimeMonitoringMigration`, its store): ADNS's `state_notifications_enabled` key is no longer read
  or deleted. **Wi-Fi rules store**: no longer deletes ADNS's `wifi_rules.disable_behavior` key.
- Tests: 7 legacy tests removed, 1 added (`a fresh install starts onboarding even when the permission is already
  granted`), 2 renamed, 1 rewritten (`a fresh install persists the default selection once`). Docs: PROJECT.md §3.
**Why.** Owner, 2026-12-01: "We are a new app. No need to adapt data from an older ADNS install." Evaluation (this
session): each path only translated data ADNS wrote; on a fresh install it found nothing (or, in one case, skipped
onboarding when the permission had been granted with `adb` before the first start). `LegacyNetworkCallback` (Wi-Fi)
stays: it is Android-version compatibility, not data. The class names keep "Migration" (renaming in the same commit
would mix a rename with a behaviour change, CLAUDE.md §5).
**Verified.** gate passed (415 tests per flavor, −6; lint clean). Mutation check: making a fresh install with the
permission granted count as "onboarding done" again failed `a fresh install starts onboarding even when the
permission is already granted`. No remaining code writes the old keys (`grep`). **Not verified:** on a phone
(first start, onboarding, provider choice, notification and Wi-Fi settings).
**Size.** foss release APK 4,167,588 → 4,167,588 bytes (±0; clean builds; checked that the build is new: the removed keys, e.g. `adguard_default`, are gone from `classes.dex`).

**What to test on your phone** (fresh install)
1. First start shows onboarding; finish it with Shizuku or ADB: the Home tab appears.
2. Grant the permission with `adb` **before** the first start, then open the app: onboarding still shows and finds
   the permission already granted.
3. Change Provider: the default (AdGuard DNS public) is selected; choose another, restart the app: it is kept.
4. Settings → Notifications and Wi-Fi rules: both off at first; turn one on, restart: it is kept.

---

## 2026-12-01 — Remove the migration of ADNS's single NextDNS sign-in

**What.** Removed the one-time move of the old single sign-in into the account store: `AccountRepository.migrateLegacy`
(and its "migrated" flag), `LegacyCredentialSource`/`LegacyNextDnsCredential`, `AndroidLegacyCredentialSource`, and
ADNS's `TokenManager` (nothing else used it). The list of secret files moved to the new `data/CredentialFiles.kt`
(Tink's keyset file + the account store); the backup rules no longer list the old `secure_prefs.xml`. Tests: the four
migration tests and their fake were removed. Docs: CLAUDE.md §11, PROJECT.md §3, §5.
**Why.** Owner, 2026-12-01: DNS Hub is a new app and is installed fresh; no data is carried over from ADNS (another
app id) or from earlier test builds. On a fresh install the migration found nothing and did nothing, but it ran on
every start, kept a second credential store in the code, and needed a phone test of its own (plan §0.7 C9).
**Verified.** gate passed (421 tests per flavor, −4: the removed migration tests; lint clean). Mutation check:
deleting the Tink keyset's line from `backup_rules.xml` failed `BackupRulesContractTest` ("full-backup-content must
exclude tink_prefs_internal.xml"), so the moved list still guards the backup rules. **Not verified:** on a phone
(sign-in, account switch and sign-out on a fresh install).
**Size.** foss release APK 4,167,644 → 4,167,588 bytes (−56; clean builds).

**What to test on your phone** (fresh install: uninstall any earlier DNS Hub build first)
1. Sign in to NextDNS: the account appears in Settings → Change Account and the dashboards load.
2. Close the app from Recents and open it again: still signed in.

---

## 2026-12-01 — Only our own shortcut can toggle Private DNS (C10)

**What.** The launcher shortcut "Enable/Disable blocker" now opens the new **non-exported**, invisible
`services/ShortcutToggleActivity`: it hands the toggle to `ToggleReceiver` (the same non-exported receiver the
notification button uses), opens the app as before, and closes itself at once. `MainActivity` no longer reacts to any
intent action. New `ManifestExportContractTest` pins the list of exported components (a new one fails the gate until
someone reviews it). Docs: CLAUDE.md §11 and §12 (new fact), PROJECT.md §5.1, roadmap Task 2.1 and AdGuard plan C10
marked done.
**Why.** Security bug inherited from ADNS (roadmap Task 2.1, plan §0.7 C10; owner took it off hold 2026-12-01).
`MainActivity` must be exported (the launcher starts it), and it toggled Private DNS for the action `…TOGGLE_ACTION`,
so **any installed app** could switch the user's Private DNS off; it also toggled a second time when the activity was
recreated (rotation), because Android delivers the same `Intent` again. A shortcut may start a non-exported activity:
"A shortcut can launch any intent that the publisher app has permission to launch. For example, a shortcut can launch
an unexported activity within the publisher app" [live 2026-12-01, `ShortcutInfo.Builder.setIntent` reference]. The
toggle runs in the receiver because it keeps the process alive with `goAsync()`; the activity finishes in `onCreate`.
Battery: no service, no polling, no wakelock: one explicit broadcast per tap.
**Verified.** gate passed (425 tests per flavor, +5; lint clean). `ShortcutToggleTest` (3) and
`ManifestExportContractTest` (2): against a stub, `toggles once…` and `the shortcut toggle activity is not exported`
failed first. Mutation checks: dropping the `restoredFromState` check failed `ignores the action after recreation`;
`exported="true"` on the new activity failed both manifest tests. **Not verified:** on a phone (shortcut, the
activity's invisible theme, the app opening after the toggle); `BootReceiver`'s safety rests on `BOOT_COMPLETED` being
a system-only broadcast [unverified here].
**Size.** foss release APK 4,167,644 bytes (clean build; Slice 5 was not measured, so no exact delta for this change).

**What to test on your phone**
1. Long-press the DNS Hub icon → "Disable blocker" (or "Enable blocker"): Private DNS switches **once**, the app
   opens showing the new state, and no extra window appears in Recents.
2. Tap the shortcut, then rotate the phone: Private DNS does **not** switch again.
3. Tap the shortcut twice quickly: it switches twice (on → off → on), like two taps on the tile.
4. The notification's toggle button and the Quick Settings tile still work as before.

---

## 2026-12-01 — CI attaches APKs you can install (signed with a CI testing key)

**What.** `ci.yml` now signs **copies** of the two release APKs after the gate and attaches those
(`apks-<commit>` → `DNS-Hub-ci-<commit>-foss.apk` / `-normal.apk`) instead of the unsigned files. It signs with the
**CI testing key** from four new repository secrets (`CI_KEYSTORE_BASE64`, `CI_KEYSTORE_PASSWORD`, `CI_KEY_ALIAS`,
`CI_KEY_PASSWORD`; set-up in RELEASE.md §3b), the same scheme as releases (v2 + v3, v1 off). Without the secrets
(not set up yet, or a pull request from a fork) it signs with a throw-away key and warns. Docs: RELEASE.md §3b (new),
BUILDING.md (troubleshooting row), PROJECT.md §9.
**Why.** Installing a CI artifact failed with "no certificates" (owner, 2026-12-01). Cause: the release build type has
no signing config on purpose (F-Droid needs unsigned builds, `release.yml` signs releases), and CI uploaded those
unsigned APKs; `apksigner verify` on one says `DOES NOT VERIFY — Missing META-INF/MANIFEST.MF`. A **stable** key was
chosen (owner, option A) so each CI build installs over the previous one and keeps the app's data; a debug build or a
key made per run can't do that, and a debug build would hide R8 problems. The release build itself is unchanged.
**Verified.** The new step's script, taken from `ci.yml` with PyYAML, run locally three times on the gate's APKs:
twice with one stable keystore given as the four "secrets" → both runs' APKs carry the **same** certificate
(SHA-256 `a70fbe…`), and once with no secrets → a different, throw-away certificate plus the `::warning::`. All six
APKs: `apksigner verify --min-sdk-version 27` → verifies, v2 + v3, no v1; the step's keystore file was deleted by its
`trap`. **Not verified:** a real GitHub Actions run (secrets and the runner's build-tools), installing on a phone.
**Size.** unchanged (release build not touched).

**What to test on your phone**
1. Before setting the secrets: open the next CI run → Artifacts → `apks-<commit>`, unzip, install
   `DNS-Hub-ci-<commit>-foss.apk`: it installs (uninstall any earlier DNS Hub test build first). The run shows a
   warning "CI_* secrets not set".
2. Create the testing key and the four secrets (RELEASE.md §3b). The next run's summary says "CI testing key".
3. Install that run's APK, sign in; push anything, install the next run's APK **over it**: it installs and you are
   still signed in.

---

## 2026-12-01 — Choosing a NextDNS profile configures it; "Use on this phone" applies it

**What.** AdGuard plan Slice 5, Task 2 of `docs/superpowers/plans/2026-12-01-service-aware-dashboards.md`.
- In NextDNS settings, **tapping a profile only chooses which profile you configure** (the pages, Stats and Logs
  follow it). Your phone's Private DNS doesn't change any more.
- The connection card gains a **"Use on this phone"** button when the phone uses another profile (or another
  provider); when it already uses this one, it says "This phone uses this profile". New stateless
  `PhoneProfileUseRow` with light/dark previews; the decision is the pure `phoneProfileUse` (`domain/nextdns/`).
- "Uses this profile" needs the phone's provider to be NextDNS **and** the saved hostname to name this profile (the
  old NextDNS hostname stays saved after switching to e.g. Cloudflare).
- The button applies through the new `NextDnsProfileRepository.useOnThisPhone`, which doesn't touch the account's
  remembered profile, and is disabled while it runs (two taps apply once).
- Shown only with the permission to change Private DNS: without it the app can't put anything on the phone, and a
  "uses this profile" line would be false.
- The device-name editor shows only on the page of the profile the phone uses (it edits that hostname).
- Unchanged: setup and sign-in from Change Provider apply at once; Change Provider → NextDNS applies; deleting the
  profile the phone uses still moves the phone to another one.
**Why.** Owner decisions S2 and S3 (2026-12-01): configuring and using on the phone are separate actions, for both
services, with one button on the connection card.
**Verified.** gate passed (420 tests per flavor, +7; lint clean). `PhoneProfileUseTest` (5; 4 failed against a stub
first), `AccountSettingsVisibilityTest` (+2; both failed first). Mutation check: dropping the provider check in
`phoneProfileUse` failed `a saved hostname under another provider is not using it`. Found in my own review and fixed
before committing: (1) applying through `selectProfile` would have remembered the profile on whichever account was
active when the write finished, so an account switch during a slow apply could change the wrong account (fixed with
`useOnThisPhone`; not JVM-testable, the repository needs a `Context`); (2) in dashboard-only mode the card would have
claimed "This phone uses this profile" after a button tap that only saved the choice (row hidden there; test first).
**Not verified:** the screen (previews only compiled); nothing on a phone.

**What to test on your phone**
1. NextDNS settings: tap another profile. The pages show it, but Android's Private DNS (Settings → Network → Private
   DNS) is unchanged; the card says "This phone uses another profile." with **Use on this phone**.
2. Tap **Use on this phone**: Private DNS changes to that profile; the card says "This phone uses this profile." and
   the connection status turns green after its check. Tap twice quickly: it applies once.
3. Change Provider → Cloudflare, back to NextDNS settings: the button is offered again.
4. The device-name field appears only on the profile your phone uses.
5. Dashboard-only mode (no Shizuku/ADB): no button and no "this phone" line; the live status still shows.
6. TalkBack reads the line and the button; at 200 % font size the button text wraps instead of being cut off.

---

## 2026-12-01 — Stats, Logs and NextDNS settings follow the account, not the phone's DNS

**What.** AdGuard plan Slice 5, Task 1 of `docs/superpowers/plans/2026-12-01-service-aware-dashboards.md`. What the
app shows now depends on the **active account in DNS Hub**, not on what the phone's Private DNS uses:
- Stats and Logs show the active NextDNS account's profile even when the phone uses e.g. Cloudflare.
- Settings: **Change Account** is always there (add a first account whatever the phone uses); "NextDNS settings"
  and the NextDNS profile pages appear when the active account is a NextDNS account. The entry is now always titled
  "NextDNS settings" (before it took the phone provider's name).
- Dashboard-only mode (no permission to change Private DNS) no longer sends you to the Activation screen when the
  phone's provider isn't NextDNS but you have an account. It is never stricter than before.
- `deriveAppCapabilities` gets the active account's service and a new `showNextDnsSettings`; `StatsViewModel`,
  `MainActivity.onResume` and the Settings router no longer check the provider. The string `custom_dns_hostname`
  (only used by the old title) is removed in all languages (lint `UnusedResources`).
**Why.** Owner decision S1 (2026-12-01): DNS Hub is mainly for configuring accounts; using a profile on this phone
is a separate action (next change). Also needed before AdGuard accounts can be active (plan §0.7 C5).
**Verified.** gate passed (413 tests per flavor, +7; lint clean). New tests: 6 in `AppCapabilitiesTest`, 1 in
`AppCapabilityRepositoryTest`; the 4 new behaviours failed before the change, the 3 others pin what must not change
(an AdGuard account shows no NextDNS pages; dashboard-only with the NextDNS provider and no account stays; another
provider and no account still asks to activate). Mutation checks: putting the provider check back into
`canManageNextDns` failed 2 tests; making dashboard-only need an account failed 2 (incl. an ADNS test). **Not
verified:** the screens (no phone; previews only compiled).

**What to test on your phone**
1. Change Provider → Cloudflare (or another preset). Stats and Logs still show your NextDNS profile; Settings still
   has "NextDNS settings" and Change Account.
2. Sign out of every account: "NextDNS settings" disappears; Change Account → Add account signs in again.
3. Dashboard-only mode with a preset provider and an account: the app opens normally, not on the Activation screen.

---

## 2026-12-01 — Per-account API objects are kept for the account in use (refactor, no behaviour change)

**What.** New `data/network/SingleSlotCache.kt`: remembers the object made for the most recently asked key, and only
that one. `ApiClient.adGuardApiFor(id)` and `ApiClient.nextDnsApiFor(id)` use it: screens of the account in use share
one API object; asking for another account builds a new one and drops the old (the owner's "one client for the
account in use" idea, done without a listener on account switches).
**Why.** Owner's review of the clients' overhead. Before, both functions built a new client, Retrofit object and
method cache on **every** call; Retrofit's method cache lives inside each Retrofit object (`serviceMethodCache`,
read in retrofit 3.0.0 bytecode), so it was rebuilt each time. One slot, not one per account: the app works with one
account at a time (the active one, or the one being added during sign-in), so memory stays at one object whatever
the number of accounts, and an object of a removed account lives only until another account is asked for. It holds
no secret: credentials are read from the encrypted store on every request. NextDNS's main client (follows the active
account) is unchanged.
**Verified.** gate passed (406 tests per flavor, +3; lint clean). `SingleSlotCacheTest` (3): same key → same object,
built once; another key replaces the slot; 8 threads asking at once → one object. Two failed against a stub that
always builds (the third pins the one-slot rule). Mutation checks: removing `@Synchronized` failed the threads test;
a many-slot map failed the replacement test. **Not verified:** the saving (not measured); nothing on a phone.

**What to test on your phone**
1. Change Account → Add account (NextDNS): creating a profile for the new account still works.

---

## 2026-12-01 — One JSON converter for all API objects (refactor, no behaviour change)

**What.** `ApiClient` builds every Retrofit object with one shared `GsonConverterFactory` instead of a new one each
time. **Why.** Owner's review of the HTTP clients' overhead. `GsonConverterFactory.create()` makes a new `Gson` per call
(read in converter-gson 3.0.0 bytecode), and each `Gson` learns every DTO by reflection and caches that per instance
(`typeTokenCache`, gson 2.11.0). Before: 6 `Gson`s at start-up plus one per `nextDnsApiFor`/`adGuardApiFor` call; now
one per app run. Same default configuration; `Gson` is thread-safe.
**Verified.** gate passed (403 tests per flavor, unchanged; lint clean; both release builds). No new test: `ApiClient`
needs an Android `Context`, and nothing observable changes. **Not verified:** the saving itself (not measured); nothing
on a phone.

**What to test on your phone**
1. NextDNS screens load as before (settings, stats, logs).

---

## 2026-12-01 — A week-old AdGuard token is refreshed on private-API screens too

**What.** AdGuard plan Slice 3e (b), §0.7 C2. `AdGuardTokenAuthenticator` takes a `clock` and has one new rule: a 401
on a private dashboard path (`/api/…`) **refreshes the token when it is past its expiry time** (`expiresAtMillis`,
from `expires_in`); before that time it still gives up without refreshing (plan R2: the 401 may only mean the private
API changed). If the official token endpoint refuses the refresh, the account is signed out, as on official paths;
the private 401 itself never signs anyone out. This replaces the planned "proactive refresh" (no timer needed).
**Why.** AdGuard access tokens last 7 days, and Home and Stats will start with a private call. Before this change,
after a week those screens would have fallen back to official data without ever refreshing the token.
**Verified.** gate passed (403 tests per flavor, +3; lint clean). New tests in `AdGuardAuthNetworkTest`: an expired
token on a private path refreshes once and retries with the new token; an unexpired one neither refreshes nor signs
out; a refused refresh signs out. The first and third failed before the change (the first test was corrected once:
my first version let the server accept the old token, so it failed for the wrong reason). Mutation checks: refreshing
on every private 401 failed 2 tests (incl. the existing R2 test); `<=` instead of `<` at the expiry time failed the
boundary test. **Size.** foss release APK 4,167,796 bytes, unchanged (clean build, measured for both Slice 3e
commits; R8 removes the AdGuard call chain until a screen uses it). **Not verified:** a real token older than 7 days;
nothing on a phone.

**What to test on your phone**
1. Nothing yet (no AdGuard screen).

---

## 2026-12-01 — AdGuard requests get a client per account (wiring, no UI)

**What.** AdGuard plan Slice 3e (a), §0.7 C1. Until now the AdGuard network pieces were built and tested but nothing
in the app created them. New `data/network/AdGuardClients.kt`:
- `adGuardAccountClient(…)` builds the client for one account, in this order: account tag + stamp
  (`AdGuardRequestTagInterceptor`) → `AdGuardHeadersInterceptor` → credential (**network** interceptor, exact host)
  → token authenticator. It is the one way AdGuard clients are built, so tests use exactly what the app uses.
- `AdGuardHeadersInterceptor`: `User-Agent: DNSHub/<version> (Android)` **replaces** the desktop-Chrome string the
  shared client sets for NextDNS (plan R20); `Accept-Language` = the app's language (the one chosen in DNS Hub's
  language setting, else the phone's), so AdGuard names filter lists in it (F12); left out when empty.
- `adGuardAuthClient(…)`: for sign-in/refresh/sign-out: headers only, no credential, no authenticator, so a refresh
  can never start another refresh.
- `ApiClient` gains `adGuardApiFor(id)` and `adGuardAuthRepository`, built in `init` with **one** `AdGuardRefreshLocks`,
  one `AccountAdGuardCredentialSource` and one `AdGuardAuthRepository` for the whole app (a lock set per client would
  let two screens refresh the same account at once, and every refresh kills the previous token).
**Why.** Slices 5 and 7 need to call AdGuard for a stored account.
**Verified.** gate passed (400 tests per flavor, +6; lint clean). Baseline before the change: 394 per flavor, gate green
[run 2026-12-01]. `AdGuardClientsTest` (6, MockWebServer, the same factory functions): DNS Hub User-Agent instead of
the base client's; `Accept-Language` sent, and absent when blank; two accounts' clients each send only their own
credential; a 401 refreshes once, stores the token and retries; a redirect to another host loses the credential; the
auth client sends no credential and doesn't retry a 401. All six failed against a stub first. Mutation checks:
dropping the tag interceptor failed 3 tests; adding the credential interceptor as an *application* interceptor failed
the refresh test (the redirect test alone does **not** catch it: OkHttp's redirect step also drops `Authorization`
across hosts); giving the auth client a retrying authenticator failed the auth-client test; sending an empty
`Accept-Language` failed the language test. **Not verified:** a real AdGuard call (none is made; no screen uses the
client yet). R8: the release APK keeps the headers code, but R8 removes the AdGuard API methods because nothing calls
them yet, so their release behaviour is first proven when Slice 7 uses them. `Accept-Language` follows an in-app
language change on API 27–32 [unverified: AppCompat per-app language, needs a phone]. Nothing on a phone.

**What to test on your phone**
1. Nothing yet (no AdGuard screen).

---

## 2026-12-01 — Docs: critical review of the plan and a revised order

**What.** Docs only. The AdGuard plan gets §0.7: the plan checked against the code merged into `main` (`76217a2`).
Ten findings, among them: the AdGuard HTTP stack is built but nothing in the app creates it (C1); after the 7-day
token lifetime, screens that start with a private-API call would never refresh the token (C2); several AdGuard
accounts sharing one sign-in would keep killing each other's token (C3); the planned account chip contradicts the
owner's later "no chip switcher" decision (C4); the big "move every NextDNS screen onto shared models" refactor is
replaced by extracting each shared model right before the AdGuard screen that needs it (C6). New order: Slice 3e
(AdGuard client wiring) → 5 → 7 → 6 (reduced) → 8–10 → 11, 12. `handoff.md` §1/§3/§4, `PROJECT.md` §8, the roadmap
plan, CLAUDE.md §14 (D12 note) and §15 brought up to date (they still described the state before the merges).
**Why.** The owner asked for a critical review of the plan and the next step.
**Verified.** Each finding names the code or doc it was checked in (read 2026-12-01). No code changed, gate not run
(owner: build only after implementation); 394 `@Test`s counted statically. **Not verified:** the C2 behaviour live
(needs a token older than 7 days); nothing on a phone.

**What to test on your phone**
1. Nothing new; the several-accounts list of 2026-11-28 is still open (§0.7 C9).

---

## 2026-11-28 — AdGuard credentials live in the account store

**What.** Several-accounts plan Task 6. `AccountAdGuardCredentialSource` (`data/account/`) implements the interface
the AdGuard credential interceptor and token authenticator already use (`AdGuardCredentialSource`): it reads an
account's AdGuard key or OAuth pair and its `X-Account-Id` from the account store, stores a refreshed token pair
(only for AdGuard accounts), and signs one account out when AdGuard refuses it. `AccountRepository` gains
`adGuardAccountId` and `replaceCredentialBlocking`. Nothing creates AdGuard accounts yet (their sign-in screens are
AdGuard plan Slice 7); AdGuard plan §3.3 and Slice 3 now say what is done and what is left.
**Why.** The owner wants multi-account support "compatible with both NextDNS and AdGuard DNS": both services now keep
their secrets in the same encrypted per-account store and use the same `AccountId` request tag.
**Verified.** gate passed (394 tests per flavor, +6; lint clean). `AccountAdGuardCredentialSourceTest` (6) on the real
store with fakes, including a refreshed pair that survives a restart and an entry written in the stored format
carrying `X-Account-Id` 42. Mutation check: dropping the "only AdGuard accounts" check in `replaceToken` failed
`replacing the token of a NextDNS account changes nothing`. **Not verified:** nothing on a phone (no AdGuard UI).
**Size.** foss release APK 4,146,456 → 4,167,796 bytes (+21,340; clean builds) for the whole several-accounts series
(the earlier entries of today say "not measured").

**What to test on your phone**
1. Nothing for AdGuard yet.

---

## 2026-11-28 — Change Account: switch between NextDNS accounts and add more

**What.** Several-accounts plan Task 5: the screen the owner asked for.
- **Settings → Provider settings → Change Account** ("Change the account to use"), directly below Change Provider,
  shown when the provider is NextDNS (like "NextDNS settings").
- **Accounts screen** (`ui/screens/settings/AccountsScreen.kt`), built from the Change Provider screen's parts (same
  layout, title, explanation line, segmented radio rows `ResourceSettingRow`): one row per account — the e-mail (or
  "API Key Account") and "NextDNS · <profile>", "NextDNS · No profile chosen" or "Signed out · tap to sign in"; the
  active account's radio is on. The explanation says "Switching accounts doesn't change this phone's Private DNS."
  At the bottom **Add account** (styled like "Create new profile") opens the NextDNS sign-in as `AddAccount`; with 20
  accounts it is disabled and says why.
- Tapping an account makes it active; Private DNS is not touched. Tapping a signed-out account also opens the
  sign-in (`SignInAgain`, e-mail filled in).
- `AccountsViewModel` (new, plain `ViewModel` with a factory, CLAUDE.md §8) combines the account list and the active
  account; `select` switches and asks the screen to open the sign-in for a signed-out account.
- `SettingsViewModel` follows the active account: on a switch it forgets the old account's profiles (a load still
  running for it is dropped by the generation counter), reloads the new account's and its e-mail, and refreshes the
  logs. The reset is the pure `profileSessionAfterAccountSwitch`. Stats followed already (previous change).
- Previews (light, dark, limit reached) for the stateless `AccountsContent`.
**Why.** Owner decisions A1–A4 (2026-11-28).
**Verified.** gate passed (388 tests per flavor, +7; lint clean). `AccountsViewModelTest` (4: list and active,
switching asks nothing, a signed-out account asks to sign in, Add offered until 20) runs the ViewModel on the real
account store with fakes; `ProfileSessionSwitchTest` (3). Bug found in my own review before committing: after
switching to a signed-out account the profile state said "loading" and nothing would ever load (endless spinner
in NextDNS settings); test `a switched-to account doesn't claim to be loading before its load starts` was written
first and failed, then fixed. Mutation checks: making the reset say "loading" failed that test; asking to sign in for
signed-in accounts failed `choosing a signed-in account makes it active and asks for nothing`. The
`Icons.Filled.SwitchAccount` icon was checked in the material-icons-extended 1.7.8 jar. **Not seen:** the screen
(previews are only compiled here) — nothing was run on a phone. Accessibility as on Change Provider: the shared
`SegmentedSettingRow` sets no `selectable`/`Role` semantics (CLAUDE.md §9 asks for them); not changed here because it
is shared by every settings row — proposal below.
**Size.** measured once for the series: see "AdGuard credentials live in the account store".

**What to test on your phone**
1. Settings: "Change Account" sits right below "Change Provider" (provider NextDNS). It opens "Accounts" with your
   account selected and its profile name.
2. **Add account** → sign in with a second NextDNS account (password, then API key) → pick a profile: you're back on
   Accounts with the new account selected. Private DNS (Home, Android's settings) still uses the old profile.
3. Switch between the two: NextDNS settings, Stats and Logs show the selected account's profile; Private DNS never
   changes. In NextDNS settings the connection card says this device isn't using the profile when it's the other
   account's; tapping a profile there applies it to the phone (as before).
4. Sign in to the same account twice: no duplicate row.
5. NextDNS settings → Log out: that account disappears, the next one is selected, Private DNS unchanged.
6. Revoke the second account's API key on the NextDNS website while the first is selected: its row shows "Signed out ·
   tap to sign in" after its next request; tapping it opens the sign-in with the e-mail filled in.
7. TalkBack on the Accounts screen: each row reads its e-mail, description and the radio state.
8. Rotate the phone on Accounts and during Add account: nothing is lost or duplicated.

---

## 2026-11-28 — Each NextDNS sign-in is stored as an account; what finishing it does depends on why it opened

**What.** Several-accounts plan Task 4. `ProviderLoginPurpose` (new, `viewmodel/ProviderLoginFlow.kt`) says why the
sign-in screen was opened; `ProviderLoginActivity.intent(context, purpose)` passes it as an extra and the ViewModel
reads it from its `SavedStateHandle` (Android hands intent extras to it as default arguments: read in the
androidx.activity 1.8.2 bytecode, `getDefaultViewModelCreationExtras`).
- `SetUp` — Change Provider → NextDNS and onboarding: as before (account active at once, the chosen profile is
  applied to Private DNS, "settings updated" screen).
- `AddAccount` — for the next change's "Add account" button: the account is stored but becomes active only when its
  profile is chosen; creating a profile in that step goes to the new account (`ApiClient.nextDnsApiFor`); **Private
  DNS is not touched** and there is no success screen.
- `SignInAgain` — the "session expired" dialog now uses it: the e-mail is filled in (API-key accounts open on the key
  tab), the new key replaces the refused one, and if the account's remembered profile still exists the screen closes
  at once without asking for a profile again. Private DNS is not touched.
- The key no longer reaches the ViewModel: `NextDnsAuthRepository.login` stores it and returns the `AccountId`.
- A 21st account is refused **before** the network (a password sign-in would otherwise create a key on the NextDNS
  account first): "You can add up to 20 accounts. Remove one to add another." A failed save says "Couldn't save the
  account on this phone. Please try again." (new `NextDnsLoginFailure` cases).
**Why.** Owner decision A3 (switching or adding accounts never writes Private DNS) and A1 (20 accounts).
**Verified.** gate passed (381 tests per flavor, +9; lint clean). New `ProviderLoginFlowTest` cases (purpose rules,
no success step, sign-in-again shortcut, unknown extra → `SetUp`) and `AccountRepositoryTest` `the admission check
before sign-in sees the stored accounts`. Mutation checks: letting `AddAccount` write Private DNS failed `adding an
account activates it only when saved and never writes Private DNS`; skipping the "remembered profile still exists"
check failed `signing in again asks for a profile when the remembered one is gone`. **Not verified:** the
ViewModel itself (an `AndroidViewModel`, not constructible in JVM tests) and anything on a phone.
**Size.** not measured.

**What to test on your phone**
1. Let the session expire (or revoke the API key on the NextDNS website), open the app, tap "Sign in" in the dialog:
   your e-mail is filled in; after signing in the screen closes by itself and Stats/Logs work again.
2. Change Provider → NextDNS while signed out: sign in, pick a profile, "Finish": Private DNS uses that profile (as
   before).

---

## 2026-11-28 — The app uses the account store; a refused key signs out only its own account

**What.** Several-accounts plan Task 3, part 2. The app now reads keys and e-mails from the account store instead of
`TokenManager`, so on the first start after this update today's sign-in moves into it (migration of the previous
change):
- `ApiClient`: every NextDNS call is tagged with the account that is **active when the call starts** and sends that
  account's key; `ApiClient.nextDnsApiFor(id)` makes an API fixed to one account (used when adding accounts).
- `NextDnsSessionManager` no longer keeps its own state: `state` is the active account's session from the store.
  `unauthorized(account, keySent)` signs out that account only if the refused key is **still** its key (roadmap
  Task 2.2: in ADNS a late 401 for an old key deleted a newly saved one), and the "session expired" dialog appears only
  for the active account. `SessionInvalidationGate` is gone: the key rule already makes repeated 401s a no-op.
- `NextDnsProfileRepository`: `currentProfileId()` = the profile the **active account** remembers;
  `privateDnsProfileId()` = the profile in the Private DNS hostname (device-name editor, deleting the profile the
  phone uses). Choosing a profile writes Private DNS as before and then remembers it for the account; sign-out
  removes the active account (phone only, as ADNS). Sign-ins are stored in the account store (same e-mail or key →
  same account).
- Stats/Logs (capabilities) need a profile remembered for the active account; `StatsViewModel` reloads when the
  active account or its profile changes. The account list keeps each profile's name current.
- `SetupRepository` and the activation migration ask the account store whether NextDNS is signed in.
**Why.** Owner decisions A3–A6; CLAUDE.md §11 "Expiry".
**Verified.** gate passed (372 tests per flavor, +6; `SessionInvalidationGate`'s test removed with the class, its
"only once" behaviour is now `repeated 401s for one key ask to sign in again only once`; lint clean). New
`NextDnsSessionManagerTest` (5) on the real store with fakes, `NextDnsClientsTest` `a late 401 for the old key keeps
the key saved by signing in again` (MockWebServer: the user signs in again while the old request is answered 401),
capability test `stats and logs need a profile remembered for the active account`. Mutation checks: showing the
dialog for an inactive account failed `expiring an inactive account…`; expiring with the stored key instead of the
sent one failed the late-401 tests; ignoring the profile in the capability rule failed the new capability test.
**Not verified:** on a phone (migration of a real Keystore-encrypted key, Private DNS writes).
**Size.** not measured.

**What to test on your phone**
1. Update over an existing signed-in install: the app stays signed in, Settings → NextDNS settings shows the same
   e-mail and profile, Stats and Logs load.
2. Log out and sign in again (password and API key): profiles load; choosing a profile changes Private DNS as before.
3. Change the device name in NextDNS settings: the Private DNS hostname changes, the profile stays.

---

## 2026-11-28 — NextDNS requests carry their account (refactor, no behaviour change)

**What.** Several-accounts plan Task 3, part 1. Every authenticated NextDNS request is now labelled with an
`AccountId` by the new `NextDnsAccountTagInterceptor` (an OkHttp *request tag*: travels with the request, never sent).
`NextDnsApiKeyInterceptor` asks for the key **of the tagged account** (no tag → no key), and
`NextDnsSessionExpiryInterceptor` reports **which account and which key** NextDNS refused. The three are put together
in one place, `nextDnsAccountClient` (`data/network/NextDnsClients.kt`). `ApiClient` still passes one fixed account
and `TokenManager`'s key, so the app behaves exactly as before; the next change feeds them from the account store.
**Why.** So each request keeps the account it started with even if the user switches meanwhile, and a 401 can expire
only the account and key it belongs to (CLAUDE.md §11, roadmap Task 2.2). Refactor first, behaviour next (CLAUDE.md
§5).
**Verified.** gate passed (366 tests per flavor, +8; lint clean). New `NextDnsClientsTest` (MockWebServer, the real
interceptor chain): key per active account, fixed-account client, no key without an account or for another host, a
401 reports the key that was **sent** even when the stored key changed while the request was on the way. Mutation
checks: reading the key from the interceptor's own request instead of `networkResponse.request` failed the expiry
tests; sending a key for an untagged request failed `a request that belongs to no account gets no key`.
`NextDnsSessionExpiryInterceptorTest` now builds its client through the factory (its first test was renamed: "once
per session" moves to the account store in the next change). **Not verified:** nothing changes on a phone.
**Size.** not measured (refactor).

**What to test on your phone**
1. Nothing new: signing in, browsing settings, Stats and Logs work as before.

---

## 2026-11-28 — Encrypted account store, with migration of today's NextDNS sign-in

**What.** New package `data/account/` (several-accounts plan, Task 2; nothing uses it yet, Task 3 wires it in):
- `AccountRepository` keeps up to **20** accounts (`MAX_ACCOUNTS`) and which one is active, and publishes the list,
  the active account and the active NextDNS session as `StateFlow`s (a `StateFlow` is an observable value: screens
  re-draw when it changes). It saves sign-ins, switches, remembers each account's profile, signs out (ADNS-style:
  only on the phone) and expires an account **only if the refused key is still its current key**.
- On disk: SharedPreferences file `accounts` with `order`, `active` and one `entry.<id>` per account. Each entry is
  the account's JSON (`AccountEntryCodec`) encrypted with Tink **AEAD**; the
  account id is the "associated data", so an entry copied under another id doesn't decrypt. The e-mail stays
  encrypted (owner, 2026-11-28). Ids are random UUIDs.
- Uses the account model, entry format and `admitSignIn` rule of the previous change.
- **Migration:** on first start the old `TokenManager` key + e-mail + the profile in the saved Private DNS hostname
  become account #1 (active). The "migrated" flag is written in the same commit, and the old store is cleared only
  after that commit, so a killed process can neither lose the key nor migrate it twice. ADNS saved the translated
  "API Key Account" as the e-mail of API-key sign-ins: an e-mail without `@` becomes "no e-mail".
- `KeystoreAead`: one Keystore-backed Tink AEAD for the whole app (`TokenManager` uses it too), so two builders can
  never create two keysets. Keystore errors become `GeneralSecurityException` and an unreadable entry is skipped:
  nothing crashes. `getPrimitive(RegistryConfiguration.get(), …)` replaces Tink's deprecated one-argument call.
- `accounts.xml` joins `CredentialFiles.ALL`, so it is excluded from backup and device transfer.
- `nextDnsProfileIdFromHostname` (pure) reads the profile id out of a NextDNS hostname.
**Why.** Several accounts (owner decisions A1–A6 in `docs/superpowers/specs/2026-11-28-several-accounts-design.md`).
**Verified.** gate passed (358 tests per flavor, +24; lint clean). Mutation checks: comparing e-mails with case
failed the matching tests (previous change); dropping the "migrated" flag check failed `the legacy key is migrated only once…`; making
the expiry compare always "current" failed `expiring with an old key keeps the current key`; clearing the legacy
store before the write failed `the legacy store is kept when…`; `>` instead of `>=` for the limit failed the limit
tests. Lint `UseKtx` is suppressed at one call with the reason (the KTX `edit {}` drops `commit()`'s result).
**Not verified:** real Keystore/Tink behaviour and the migration on a phone (JVM tests use a fake cipher).
**Size.** not measured (no screen uses it yet).

**What to test on your phone**
1. Nothing yet: the store is wired in by the next change.

---

## 2026-11-28 — Account model, stored entry format and the sign-in matching rule

**What.** First part of several-accounts plan Task 2, pure Kotlin only (no Android, nothing calls it yet):
`domain/account/Account.kt` (`Account` without secrets, `DnsService`, `MAX_ACCOUNTS = 20`),
`data/account/AccountCredential.kt` (`AccountCredential`: NextDNS key, AdGuard key or OAuth pair; `StoredAccount`),
`AccountEntryCodec` (the JSON inside one encrypted entry, written with Gson's tree API so R8 can't break it; anything
unknown decodes to `null`) and `admitSignIn` (same e-mail ignoring case, same key, or "sign in again" of an API-key
account → that account; else new, refused at 20). Every `toString()` hides e-mail and secrets.
**Why.** Owner decisions A1, A5 (design doc of 2026-11-28); split from the store so each commit stays reviewable.
**Verified.** gate passed (334 tests per flavor, +18: codec 11, matching 7). Mutation checks: see the next entry. **Not verified:** nothing to see on a phone.
**Size.** not measured (unused code).

**What to test on your phone**
1. Nothing.

---

## 2026-11-28 — Keep encrypted credentials out of backup and device transfer

**What.** `data_extraction_rules.xml` (Android 12+) now excludes `secure_prefs.xml` and `tink_prefs_internal.xml`
from both **cloud backup** and **device-to-device transfer**; `backup_rules.xml` (Android 11 and lower) excludes them
too. The file names are constants (`TokenManager.SECURE_PREFS_FILE`, `TINK_PREFS_FILE`) collected in
`CredentialFiles.ALL`, and the new `BackupRulesContractTest` checks that every file in that list is excluded in all
three places. `app/build.gradle.kts` declares `src/main/res` as an input of the unit-test tasks.
**Why.** Roadmap Task 2.3. Android's docs [live 2026-11-28]: on some devices `allowBackup="false"` doesn't stop
device transfer. The copied files would arrive without the Android Keystore key that unlocks them (that key never
leaves the old phone), and Tink would then throw on every sign-in. The Gradle input fixes a trap found while
testing: Gradle didn't know the test reads resource files, so after an XML-only edit it reported the old result as
"up-to-date" instead of re-running the test (StringResourceContractTest had the same blind spot).
**Verified.** gate passed (316 tests per flavor, lint clean); mutation check: deleting the `<device-transfer>` exclude
of `tink_prefs_internal.xml` failed the test with "device-transfer must exclude tink_prefs_internal.xml" (before the
Gradle input was declared, the same mutation passed because the test task was skipped); **not verified:** an actual
transfer between two phones (no phone).
**Size.** not measured (two small XML files).

**What to test on your phone**
1. Optional, needs two phones: move the app with Android's "copy apps and data" setup. On the new phone DNS Hub opens
   without a crash and asks you to sign in again.

---

## 2026-11-28 — Fix AdGuard API/auth findings of the adversarial code review

**What.** Owner asked for a critical review by a Sonnet sub-agent of the AdGuard code (commits `c1b2671`,
`689cd8a`). Each finding was checked before it was accepted; fixes, test first:
- `AccountId` is a plain `data class`, not a `value class`: a value class is erased to `String` in JVM signatures,
  so a request tag keyed by `AccountId::class.java` could silently be missing and no credential would be sent.
- New `AdGuardRequestTagInterceptor`: the per-account client's application interceptor adds the `AccountId` and a
  fresh `CredentialStamp` to every call (before review, nothing in app code created the stamp, which silently
  disabled refresh). End-to-end test through `Retrofit.create(AdGuardApi)`.
- The authenticator refreshes **at most once per call** (gives up when the previous answer was already a 401);
  before, a persistent 401 could refresh twice.
- The credential interceptor also checks scheme `https` and port 443, and turns a stored secret that can't be a
  header value (e.g. a pasted key with a line break) into an `IOException` instead of a crash.
- A refresh answered 400 signs out only for `invalid_grant`; a huge `expires_in` saturates instead of wrapping.
- `AdGuardApi` + 4 operations (now 34): `stats/companies`; DoH password on/reset/off; every stats call also takes
  a custom range (`time_from_millis`/`time_to_millis`, `timespan` optional); v2 lists take their id filters.
- KDoc: one stamp per call; credential sources must not throw; revoke puts the token in the URL (no logging
  interceptor on the auth client); private-path 401s never sign out; bare 429 = limit.

**Why.** The review found a broken wiring contract (#1), a double refresh (#2), a crash path (#3) and parity gaps
(#4); the rest were small.

**Verified.** gate passed (315 tests per flavor, lint clean). 15 new tests. Mutation checks: removing the
once-per-call rule failed `a persistent 401 after a refresh refreshes only once…`; removing the scheme/port check
failed `another port or scheme…`; removing the header check failed `a credential that can't be a header value…`;
removing the stamp reset failed `a stamp from an earlier attempt is cleared…`; removing the 400 `invalid_grant` rule
failed `a 400 refresh answer signs out only for invalid_grant`. Not changed (documented instead): the deprecated
schedule `enabled` flag (plan §4.5), a truncated body classed as "unknown". **Not verified:** nothing on a phone; the
wiring itself is Slice 3.
**Size.** not measured (no screen uses the code; R8 keeps only the DTO classes).

**What to test on your phone**
1. Nothing yet: no screen uses this code.

---

## 2026-11-28 — Docs: AdGuard write tests, owner decisions D15/D16

**What.**
- Write tests on a **throwaway server** (owner's yes; created, tested, deleted; the Default server was only read):
  settings PUT is partial; the official `filter_list` and `rules` are **replaced** by what is sent (one entry removed
  the AdGuard DNS filter on the test server); private per-item writes work, and `web_service_groups` answers 500 yet
  applies; touching schedule periods → 400 "Periods must not overlap"; foreign `X-Account-Id` → 403 on both APIs;
  `revoke_token` (query form) ends exactly one token pair. Recorded in `docs/API.md` §3.1/§3.2/§3.5/§3.9/§5.
- Owner decisions: **D15** AdGuard's own dashboard wording; **D16** official API first, private API only for parity
  gaps (R21 risk accepted). Plan §0.2/§0.6/§11, `CLAUDE.md` §9/§14 updated; the per-item private writes are no longer
  the default for lists the official API can write.

**Why.** Owner's answers and "test as you need".

**Verified.** Every write went to the temporary server; it was deleted and the server list re-read (1 server).
The wrong-2FA-code answer could not be measured: shortly after a verified sign-in AdGuard accepted a fake code and
issued a token, which was revoked at once (its access and refresh tokens then failed; the kept token still works).
**Not verified:** API key on the private API; team accounts (`X-Account-Id` switching, VIEWER writes).
**Size.** no app change.

**What to test on your phone**
1. Nothing: docs only.

---

## 2026-11-28 — AdGuard sign-in and token handling (plan Slice 2, no UI)

**What.**
- `data/adguard/auth/`: `AdGuardAuthApi` (password grant with optional 2FA code, refresh grant, revoke),
  `AdGuardAuthRepository`, `classifyPasswordGrant` (every answer → `Success`, `TwoFactorRequired`,
  `InvalidCredentials`, `InvalidCode`, `TooManyAttempts`, `Offline`, `Unknown`), `AdGuardCredential` (API key or
  OAuth pair; `toString()` hides the secrets).
- `data/network/AdGuardCredentialInterceptor`: adds `ApiKey …`/`Bearer …` and `X-Account-Id` only for the exact host
  `api.adguard-dns.io`, only to requests tagged with an `AccountId`; API keys only on `/oapi/…`, tokens on `/oapi/…`
  and the private `/api/…`; strips any preset header; records what it sent in a `CredentialStamp` tag.
- `data/network/AdGuardTokenAuthenticator` (+ `AdGuardRefreshLocks`): on a 401, under a per-account lock, retries
  with the newer token if another request already refreshed; otherwise refreshes once; a refused refresh signs the
  account out, a failed one doesn't; a 401 on a private path never refreshes or signs out.
- `domain/account/AccountId` (introduced early, plan R5). R8 keep rule for the token DTO.
- Not wired into `ApiClient` yet: the account store that supplies credentials is Slice 3.

**Why.** Owner's request (AdGuard as a provider with a NextDNS-like sign-in, D11) and plan Slice 2. Two facts measured
today shaped it: AdGuard **invalidates the old access token the moment a refresh succeeds**, so requests already on
their way fail and must be retried with the new token, not trigger a second refresh; and OkHttp's `Authenticator`
can't see headers added by a network interceptor (checked in OkHttp 5.4.0's `BridgeInterceptor` bytecode), hence the
`CredentialStamp`.

**Verified.** gate passed (300 tests per flavor, lint clean). 26 new tests here: classifier table; exact form bodies
(MockWebServer); exact host, path rules, header stripping, cross-host redirect; 5 parallel 401s → 1 refresh; in-flight
401 after a refresh → retry without refresh; refused/failed refresh; late 401 for an old API key doesn't sign out.
Mutation checks: removing the host check failed `other paths, other hosts…` and `a redirect to another host…`;
removing the lock failed `parallel 401s refresh exactly once…`; removing the "token changed" re-read failed
`parallel 401s…` and `a 401 for a token already replaced…`. Two test bugs were found by these checks and fixed: the
redirect test first used a non-API path (the path rule hid a missing host rule), and the parallel test passed
without the lock by timing luck (now it forces the overlap). **Not verified:** a wrong-2FA-code answer (not
documented, not tried), `revoke_token` against a real token (not tried: it would sign the owner out), whether an
API key works on the private API; nothing on a phone.
**Size.** foss release APK 4,113,688 → 4,146,456 bytes (+32,768, both entries of today together; clean builds). The
new code isn't called yet; the growth is mostly the DTO classes R8 must keep.

**What to test on your phone**
1. Nothing yet: no screen uses this code.

---

## 2026-11-28 — AdGuard official API layer (plan Slice 1b–1d, no UI)

**What.**
- `data/adguard/api/AdGuardApi`: 30 official operations (account, servers + settings, devices, filter lists v2,
  web services, parental categories, all stats endpoints, query log + clear) with nullable DTOs
  (`AdGuardAccountDtos.kt`, `AdGuardServerDtos.kt`, `AdGuardStatsDtos.kt`).
- `adGuardApiCall` + `toAdGuardResult`/`toAdGuardEmptyResult` (the NextDNS twin) and `AdGuardErrorParser`, which reads
  all three error body shapes AdGuard uses (and empty 401s).
- `domain/adguard/AdGuardProblem` + `adGuardProblem()`: every failure → Offline, Expired, Forbidden, NotFound,
  PlanRequired, LimitReached, TooManyRequests, Invalid or Unknown (AG-6).
- Scrubbed real answers as fixtures: `app/src/test/resources/adguard/official/` (+ README). R8 keep rules for
  `data/adguard/api/**` and `data/adguard/web/**`.

**Why.** Plan Slice 1. Built against what AdGuard really sends, which differs from its spec in places: v2 filter
lists nest details under `internal`/`custom`, `dns_proto_type` is a string, `time_millis` is milliseconds.

**Verified.** gate passed (300 tests per flavor, lint clean). 46 new tests: exact method/path/query/body per call;
parsing of every fixture; failure shapes (401 empty, 404 shape, 429, malformed JSON, empty body, server down); AG-5
(no deprecated endpoint, read from the Retrofit annotations); AG-21 (`toString` of device addresses hides the DoH
password). Test-first caught three real bugs before they shipped: the v2 filter-list shape, the
`blocked_parental_categories` key (`category`), and Gson's `MalformedJsonException`/`EOFException` being
`IOException`s, which would have shown "you're offline" for a broken server answer (`adGuardApiCall` now maps them
to `SerializationFailure`; **NextDNS's `nextDnsApiCall` has the same flaw**, left unchanged: separate fix). Mutation
checks: making the parser read `"error"` next to `"success"` failed `400 parameter shape yields no problems`; making
401 not map to Expired failed `401 is Expired`; adding `oapi/v1/devices` failed `no deprecated endpoint is
declared`. **Not verified:** any write against the live API (owner's yes needed, plan R8); nothing on a phone.
**Size.** see the entry above (measured once for both).

**What to test on your phone**
1. Nothing yet: no screen uses this code.

---

## 2026-11-28 — Refactor: `ApiResult` moves to `domain/` (no behaviour change)

**What.** `domain/nextdns/ApiResult.kt` → `domain/ApiResult.kt` (package `org.rafee_m.dnshub.domain`); imports in 39
NextDNS files updated. Nothing else.
**Why.** Both services use it now (plan §3.4, Slice 1a).
**Verified.** gate passed; the existing 228 tests per flavor pass unchanged; `grep` finds no reference to the old
package. **Not verified:** nothing on a phone (no behaviour change).
**Size.** included in the entries above.

**What to test on your phone**
1. Nothing: refactor only.

---

## 2026-11-28 — Docs: AdGuard web dashboard inventory, live API facts, plan revised for dashboard parity

**What.**
- New `docs/adguard-dashboard-inventory.md`: every page of AdGuard's web dashboard (what it shows, controls,
  filters, sort options, the requests it makes) and how DNS Hub will show it.
- `docs/API.md` §1, §3, §4, §5: facts measured on the owner's account (free Starter plan) and a new §3.9 on the
  dashboard's **private** API (`/api/v1/…`, 126 operations; the official sign-in token works there).
- Plan `2026-11-26-adguard-dns-integration.md`: new §0 (facts F1–F13; decisions D10–D16 with their basis and what they
  affect; parity table; revised slices; AG-21–AG-26; the Sonnet review's 22 findings and how each was resolved).
  Stale passages fixed.
- `CLAUDE.md` §9 (AdGuard rules), §12 (facts), §13, §14 (D10–D16); `PROJECT.md` §3 and §5.4.
- New `tools/adguard-api/`: `extract_private_paths.py` + `private-api-paths.txt`, to see what AdGuard changed in its
  private API by diffing the public dashboard bundle (no sign-in needed).

**Why.** Owner asked for parity with AdGuard's web dashboard, a NextDNS-like sign-in, and allowed the private API.

**Verified.** All facts are labelled with their source: [live 2026-11-28] = the owner's account read with an OAuth
token from the password grant + 2FA; every official read-only operation answered 200; 45 private GETs answered 200.
[site] = the signed-in dashboard, crawled in a headless browser that **blocked every non-GET request**. It blocked
three POSTs that the website sends just from opening a page. [bundle] = AdGuard's public dashboard JavaScript.
Library facts behind D12/D13 were re-read in the jars. The Sonnet review's critical finding R1 was checked in
OkHttp's bytecode before it was accepted. **Not verified:** any write (no write was sent to the owner's account);
private API with an API key or another account (`X-Account-Id`); AdGuard's terms for the private API (owner
question).
**Size.** no app change.

**What to test on your phone**
1. Nothing: docs only.

---

## 2026-11-26 — Docs: AdGuard DNS API researched, integration plan

**What.**
- `docs/API.md` §3–§5 rewritten from AdGuard's live sources: all 48 operations of the OpenAPI spec v1.17.4 with
  request, response, access level and whether DNS Hub will use them; every data shape the app reads or writes; the
  three pagination styles; time windows; deprecations (v1 lists removed January 2027); sign-in and token rules;
  what exists only on the website; the changelog v1.0 → v1.17.4; a larger NextDNS ↔ AdGuard concept table; the
  open questions that need a real account.
- New plan `docs/superpowers/plans/2026-11-26-adguard-dns-integration.md`: today's layout and every place the app is
  tied to NextDNS (with file:line); the target UI (context chip, account sheet, Home "Connected" card, regrouped
  Settings, service shapes, usage bars); the architecture (accounts, credentials, one HTTP client with account tags,
  AdGuard API layer, plain dashboard models, new capability rules, Private DNS link); each AdGuard feature screen by
  screen (requests, display, edits, validation); avenues not in the request; acceptance criteria AG-1…AG-20;
  Slices 0–12; risks; verification gaps; open decisions D10–D14.
- `PROJECT.md` §5.4/§8/§10, `CLAUDE.md` §9 (new "AdGuard code" rules), §12, §13, §14 (D10–D14), §15, `handoff.md`
  §1–§4, and the roadmap plan's Phase 4 now point at the new plan.

**Why.** Owner asked for a complete AdGuard DNS plan, cohesive with NextDNS, with the app made less NextDNS-bound,
and docs that future sessions can work from.

**Verified.**
- Sources read 2026-11-26: the overview page; the OpenAPI file (the two published copies are byte-identical); the
  changelog file the changelog page loads (`https://adguard-dns.io/api/CHANGELOG.md`); AdGuard's Android setup guide
  in their knowledge-base repository. The spec was dumped by a script (48 operations, 104 schemas) and every
  table row checked against the dump.
- Unauthenticated probes of `api.adguard-dns.io` (no account, fake e-mail on the `.invalid` domain): 401 bodies,
  400 `ErrorResponse`, password grant without `client_id`, `revoke_token` answer (recorded as [probe]).
- Library facts read from the jars in the Gradle cache: material3 1.5.0-alpha16 has `MaterialShapes`
  (`Cookie9Sided`, `Clover4Leaf`) and `LinearWavyProgressIndicator`; Retrofit 3.0.0 has `@Tag`; Compose
  `ui-graphics` has `PathParser`.
- The gate ran on the unchanged code at the start of the session: green, 228 tests per flavor, lint clean.
- Every `file.md §N` reference and relative link in the changed docs resolves (script check).
- **Not verified:** anything that needs a real AdGuard account (marked [verify] in `docs/API.md` §5); no app code
  changed, so nothing on a phone.

**Size.** No app change.

**What to test on your phone**
1. Nothing: docs only.

---

## 2026-11-23 — Docs: bootstrap results, owner decisions, next-steps plan

**What.**
- Docs now match what was built and verified: `CLAUDE.md` (status, facts, D6–D8, TODO), `PROJECT.md` (file map,
  versions, recipes, roadmap), `BUILDING.md` (verified versions, signing, reproducibility), `RELEASE.md` (to-do, store
  files, F-Droid first with a recipe draft, risks), `handoff.md` (state, open tasks, start prompt), `NOTICE`.
- The bootstrap plan is marked done, with where the execution differed.
- New plan: `docs/superpowers/plans/2026-11-23-roadmap-after-bootstrap.md`. Phase 1 is release readiness, Phase 2
  the four fixes found in review (ready to execute), Phases 3–5 several accounts, AdGuard DNS and the app lock (each
  starts with brainstorming).

**Owner decisions recorded.** D7: GitHub and F-Droid first, reproducible builds. D8: minSdk 27. D6 explained:
`app/src/main/assets/locales/nextdns/` holds NextDNS's dashboard texts (42 languages, 2.4 MB, licence unknown);
still open.

**Why.** CLAUDE.md §4 step 5: docs change with the work.

**Verified.** Every `file.md §N` reference, relative link and heading anchor resolves (script check). No doc still says
"not built".

**Size.** No app change.

**What to test on your phone**
1. Nothing: docs only.

---

## 2026-11-23 — Release workflow: signed, F-Droid-checked APKs

**What.** `.github/workflows/release.yml` (ported from NextDNS Manager+, adapted to two flavors): on a tag
`v<versionName>` it checks the tag and the changelog, runs the gate, builds unsigned foss and normal APKs, signs them
with apksigner 34 (v1 off), runs F-Droid's signature check on each, and publishes `DNS-Hub-<version>-foss.apk` and
`DNS-Hub-<version>-normal.apk` with their SHA-256s. A manual run is a dry run (throw-away key or your real key) and
publishes nothing.

**Why.** Plan Task 7; owner D7 (GitHub and F-Droid first, reproducible).

**Verified.**
- Signing retest on this app's APK: only apksigner 34 with v1 off passes `apksigcopier compare` 1.1.1 (34 default,
  36 v1-off and 36 default fail). The passing APK carries v2 + v3 signatures, verified for minSdk 27.
- Reproducible: two fresh clones at different paths built byte-identical unsigned APKs, both flavors (commit
  `1e90e86`).
- The workflow's scripts were run locally: version check (right tag passes, wrong tag fails), signing with a test key,
  F-Droid's check (both flavors pass), summary.
- The foss APK contains no update-check code (no GitHub URL in its dex; R8 removed it). The normal APK does.
**Not verified:** a run on GitHub (secrets, runner image): do the dry run first (RELEASE.md §4).

**Size.** foss and normal unsigned release APKs 4,113,688 bytes each (the WebP icons are gone; equal size by chance,
the contents differ).

**What to test on your phone**
1. After the first dry run: install `DNS-Hub-0.1.0-foss.apk` from the run's artifact; it installs and starts.

---

## 2026-11-23 — ADNS credit in the app; README and store texts

**What.**
- Settings' app card said "Created by Eyal Meirom"; it now says "Version 0.1.0 · Based on ADNS by Eyal Meirom (MIT
  licence)". The old string and its 19 translations were removed (they made the wrong claim); the new one is English
  until translators add it.
- `README.md` (replacing ADNS's `readme.md`): what the app does today, what's planned, how to build, credits, licence.
- F-Droid store texts in `fastlane/metadata/android/en-US/`: `title.txt`, `short_description.txt` (68 characters),
  `full_description.txt` (1,331), `changelogs/1.txt` (207). They say what Shizuku/ADB and location are used for.

**Why.** Plan Task 6, step 6: MIT asks for ADNS's notice to stay with its code (it's in `NOTICE`; the app now says so
too), and F-Droid needs store texts.

**Verified.** Gate: 228 tests per flavor, lint clean, release builds pass. `grep -rniE 'eyalm|adns\.eyalm|/adns' app
settings.gradle.kts` finds nothing (plan Task 6, step 7). Text lengths within F-Droid's limits (50/80/4000/500).
**Not verified:** the card on a phone.

**Size.** Not measured for this step.

**What to test on your phone**
1. Settings → bottom card: "DNS Hub", "Version 0.1.0", "Based on ADNS by Eyal Meirom (MIT licence)".

---

## 2026-11-23 — DNS Hub icon (working icon)

**What.** A new icon replaces ADNS's purple shield: a white shield with a small hub cut out of it (one central node,
three linked ones) on teal `#2E6B5E`. It is drawn once, in `artwork/icon.svg`. `tools/icon/generate.mjs` (adapted from
the old app) writes every icon file from it: launcher foreground and background, themed icon (Android 13+), splash
icon, Quick Settings tile / notification icon, the large icon in Settings, and the 512 px store icon. ADNS's WebP
launcher icons are deleted: with minSdk 27 every phone uses the adaptive icon.

**Why.** Plan Task 6, step 5: a fork needs its own icon (F-Droid), and ADNS's must not appear anywhere.

**Verified.** The generator checks that the drawing stays in its 24 × 24 box and in the launcher safe zone (it spans
31.5–76.5 × 26.5–81.5 of 21–87). `tools/icon/preview.png` (circle, rounded square, themed, tile) was looked at. Gate
passes (228 tests per flavor, lint clean). **Not verified:** the icon on a phone (launcher, tile, notification, splash).

**Size.** Not measured for this step.

**What to test on your phone**
1. Launcher: teal icon with the shield and four dots, in round and square launcher shapes.
2. Android 13+ themed icons on: the shield follows the wallpaper colour.
3. Quick Settings tile and the status notification show the white shield.
4. App start: the splash shows the shield.

---

## 2026-11-23 — Our links instead of ADNS's

**What.** New `AppLinks` holds the app's own web addresses. The Settings app card (was adns.eyalm.dev) and the setup
guide's "Download" link (was ADNS's GitHub) now open `github.com/UpperPanda1/dns-hub`. The Language screen's "Help
translate" card is hidden while DNS Hub has no translation project of its own (`AppLinks.TRANSLATIONS = null`); it
pointed at ADNS's Weblate project.

**Why.** Plan Task 6, step 4: no link may send our users to the ADNS project.

**Verified.** New `AppLinksTest` (2 tests). The instrumented `LanguageScreenTest` now expects the card to be absent
(compiled, not run: needs a device). `grep` finds no `eyalm`, `adns.eyalm` or `weblate.org` in the Kotlin code. Gate:
228 tests per flavor, lint clean, release builds pass.

**Size.** Not measured for this step.

**What to test on your phone**
1. Settings → the app card at the bottom opens github.com/UpperPanda1/dns-hub.
2. Settings → Language: no "Help translate" card.
3. NextDNS setup guide → "DNS Hub + Shizuku" → the download link opens our repository.

---

## 2026-11-23 — The app is called DNS Hub; ADB command names this app

**What.**
- App name "DNS Hub" (launcher, About, all texts): every "ADNS" in `strings.xml` and its 23 translations became
  "DNS Hub" (brand names aren't translated). Some languages attach grammar to the name (e.g. French `d'DNS Hub`,
  Turkish suffixes); translators can polish that later.
- The NextDNS device name the app sets by default is "DNS Hub" (hostname `DNS--Hub-<id>.dns.nextdns.io`; NextDNS shows
  `--` as a space).
- The ADB instruction is filled with the app's real package name (`%1$s` ← `packageName`), so it's right for the
  release build (`org.rafee_m.dnshub`) and the debug build (`….debug`).
- Version restarts: `versionCode 1`, `versionName 0.1.0` (new app id = new app; RELEASE.md §1 #2).

**Why.** Plan Task 6, step 3.

**Verified.** `NextDnsProfileHostnameTest` updated first (failed against the old name, then passed). Gate: 226 tests per
flavor, lint clean, release builds pass, instrumented tests compile. `aapt2 dump badging`: `application-label:'DNS Hub'`,
`versionCode='1' versionName='0.1.0'`. **Not verified:** how translations read; the ADB screen on a phone.

**Size.** Not measured for this step.

**What to test on your phone**
1. Launcher and app title say "DNS Hub".
2. Onboarding → ADB: the command shows `org.rafee_m.dnshub` (release) or `org.rafee_m.dnshub.debug` (debug); running it
   from a computer grants the permission.
3. NextDNS logs show the device as "DNS Hub" after linking a profile.

---

## 2026-11-23 — Update check asks this repository; foss never asks

**What.** The "new version available" check (normal flavor only) now asks `UpperPanda1/dns-hub` instead of ADNS's
repository, and the dialog's Download button opens our releases page. The rule "the foss flavor never checks" moved
from the screen into `shouldCheckForUpdates(isFoss)` next to `MainViewModel.checkForUpdate`, which returns at once in
foss builds.

**Why.** Plan Task 6, step 1–2: users must be pointed at our releases, and the F-Droid (foss) build must make no
request other than to DNS services.

**Verified.** New `UpdateCheckTest` (2 tests): written first, failed (symbols missing), then passed. Mutation: making
`shouldCheckForUpdates` always `true` failed `foss builds never check for updates`; restored. Gate: 226 tests per flavor,
lint clean, release builds pass. **Not verified:** the dialog on a phone. (Known, unchanged: any release tag other than
our version counts as "newer"; fixed later, PROJECT.md §8 step 7.)

**Size.** Not measured for this step (no clean build).

**What to test on your phone**
1. Normal build, once a release exists on GitHub with a different version: the dialog appears; Download opens
   github.com/UpperPanda1/dns-hub/releases.
2. Foss build: no dialog, ever.

---

## 2026-11-23 — Lint gate with a baseline

**What.** `app/build.gradle.kts` gets a `lint {}` block: every lint warning fails the build (`warningsAsErrors`).
The 34 issues (+1 hint) that ADNS's code already had are listed in `app/lint-baseline.xml` and ignored. Switched off,
with the reason next to each: `MissingTranslation` (translations come later through Weblate) and the three "a newer
version exists" checks (their result changes whenever a library publishes a release, which would break the build
without any change by us; versions are pinned for reproducible builds).

**Why.** Plan Task 5: new code must stay lint-clean; old warnings mustn't block us.

**Verified.** `lintFossDebug` and `lintNormalDebug`: "no new issues". Mutation check: an unused
`<string name="lint_probe">` made `lintFossDebug` fail with `UnusedResources`; removed, lint passed again.

**Parity with ADNS (checked in this round).** The unchanged import (commit `5b22fca`) built here is byte-identical to
ADNS's official v2.1.9 release APK in all 436 app files, for both flavors. Only ADNS's signature files and
`META-INF/version-control-info.textproto` (which commit it was built from) differ.

**Size.** No app change.

**What to test on your phone**
1. Nothing: no app change.

---

## 2026-11-23 — CI: the gate on every push

**What.** `.github/workflows/ci.yml`: on every push and pull request, GitHub runs the gate (CLAUDE.md §6) on
Ubuntu with JDK 21, after installing SDK platform 36.1. Release APK sizes go on the run's summary page; the APKs are
attached as artifacts; test and lint reports are attached when something fails.

**Why.** Plan Task 4: every commit is checked the same way, on a clean machine.

**Verified.** The YAML parses (Python `yaml`); job and step structure checked by reading. `actionlint` couldn't be
installed here (blocked by the sandbox). **Not verified:** a run on GitHub: the first push shows it. Until plan Task 5
the run fails at lint, on purpose (imported code's 430 `MissingTranslation` errors).

**Size.** No app change.

**What to test on your phone**
1. Nothing: no app change.

---

## 2026-11-23 — Own package and app id: org.rafee_m.dnshub

**What.** The Kotlin package, Gradle `namespace` and `applicationId` change from `com.eyalm.adns` to
`org.rafee_m.dnshub` (253 files moved: main, test, androidTest, AIDL), with `proguard-rules.pro`, the ADB grant
command in `strings.xml` and `rootProject.name` (`dns-hub`). Nothing else.

**Why.** Plan Task 3: DNS Hub is a separate app. It now installs **beside** ADNS; nothing carries over from an
installed ADNS (settings, sign-in).

**Verified.** `grep` finds no `com.eyalm.adns` in `app/` or the Gradle files. Gate after a clean build: tests 224/224
per flavor (same as before the rename); both release builds pass; instrumented tests compile; lint unchanged (430
errors, 54 warnings, 1 hint: Task 5). `aapt2 dump badging` on the foss release APK: `package: name='org.rafee_m.dnshub'`.

**Size.** foss 4,145,562 → 4,145,578 bytes (+16); normal 4,149,066 → 4,149,082 (+16).

**What to test on your phone**
1. Install the debug build next to ADNS: both apps appear and run independently.
2. Onboarding starts fresh (no ADNS settings carried over).

---

## 2026-11-23 — Cloud-session set-up and the first build

**What.** `.claude/hooks/session-start.sh` (from the old app, adapted) prepares a cloud session: Android SDK platform
36.1, build-tools 36.0.0, platform-tools, `local.properties`, the Maven mirror for Gradle, and a warm-up of the unit
tests. `gradlew` is now executable in git (ADNS stored it without the executable bit; its workflow worked around it).

**Why.** Plan Task 2: the app must build and test in every session and in CI.

**Verified.** First build of the unchanged ADNS code (Gradle 9.4.1, AGP 9.2.1, JDK 21): unit tests **224 passed, 0
failed** in each flavor; both release APKs built; `compileFossDebugAndroidTestKotlin` passes. Lint fails on the
imported code (430 `MissingTranslation`, 54 warnings, 1 hint): plan Task 5. The hook's syntax was checked
(`bash -n`); a full fresh-container run of the hook was not done.

**Size.** foss release APK 4,145,562 bytes; normal 4,149,066 bytes (unsigned, first build).

**What to test on your phone**
1. Nothing yet: no app change.

---

## 2026-11-23 — Remove ADNS-only files

**What.** Deleted files that belong to the ADNS project, not to our app: its release workflow
(`.github/workflows/release.yml`, which could publish a release on a manual run), its sponsor link
(`.github/FUNDING.yml`), its release notes (`latest.md`), Android Studio settings (`.idea/`, recreated by Studio),
its banner and screenshots (top-level `assets/`) and its store texts (`fastlane/`; ours come later).

**Why.** Plan Task 1: DNS Hub is a separate app.

**Verified.** `git status` lists only those paths; `app/src/main/assets/locales/nextdns/en.json` is still there. The
gate can't run until Task 2.

**Size.** No build yet.

**What to test on your phone**
1. Nothing: no app change.

---

## 2026-11-23 — ADNS history as the base; subagent model rule

**What.** `main` was rebuilt (owner's request): ADNS's full history up to `v2.1.9` (`76b100a`, 304 commits, original
authors) is now the base, and our two commits sit on top, unchanged except that `LICENSE` is GPL-3.0 (ADNS's MIT text
is in `NOTICE`). The model rule is corrected: the owner picks the main session's model; subagents the owner asks for
use Sonnet. `.claude/settings.json` no longer sets a model. The bootstrap plan's Task 1 is now "remove ADNS-only
files".

**Why.** Owner, 2026-11-23: keep ADNS's history; the earlier Sonnet rule meant subagents, not the main session.

**Verified.** `git rev-list --count 76b100a` = 304; `git diff` of our files between the old and the new `main`
shows no change; no ADNS tag was pushed. **Not verified:** the build (plan Task 2).

**Size.** No build yet.

**What to test on your phone**
1. Nothing yet.

---

## 2026-11-23 — Repository start: docs, licence and notice

**What.** The first commit of DNS Hub:
- **Docs:** `CLAUDE.md` (working rules, the gate, coding and testing practices), `PROJECT.md` (ADNS's architecture,
  file map, how features work, roadmap), `docs/API.md` (NextDNS and AdGuard DNS APIs), `BUILDING.md`, `RELEASE.md`,
  `handoff.md`, this file, `docs/doc-audit-2026-11-23.md`, and the bootstrap plan.
- **Licence:** `LICENSE` = GPL-3.0. `NOTICE` = ADNS's MIT notice (its code will be imported) plus a note on NextDNS's
  bundled strings.

No app code yet in this commit (see the entry above for how ADNS's code arrived).

**Why.** DNS Hub is a separate, native, API-based app that starts from ADNS's source (decisions D1–D4, owner,
2026-11-23). It replaces the WebView app NextDNS Manager+, whose Java/WebView docs no longer applied.

**Licence, in short.** MIT code may be included in a GPL-3.0 app as long as its copyright and permission notice stay
with it. That is what `NOTICE` (and, later, the About screen) does, so nothing else is needed.

**Verified.**
- Every ADNS fact was read in its source at `v2.1.9`; the API facts come from the NextDNS and AdGuard docs, read live
  on 2026-11-23.
- The docs were revised twice and then reviewed adversarially by an independent agent. All 25 findings were applied,
  and the main ones were re-checked in the source.
- Every `file.md §N` reference and relative link resolves (script check).
- The plan's import command was run into a scratch folder and copied exactly the expected 383 files.

**Not verified:** the build. ADNS hasn't been built by us yet (plan Task 2).

**Size.** No app yet.

**What to test on your phone**
1. Nothing yet: no app.
