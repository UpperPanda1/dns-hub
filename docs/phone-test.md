# Phone test: everything since 2026-11-28

One ordered script for the phone run that AdGuard plan §0.9 G1 asks for before the branch is merged to `main`. It
gathers the "What to test on your phone" lists in CHANGES.md since 2026-11-28, without duplicates, drops
the checks that later changes replaced (the ADNS migration, updating over an old signed-in install), and orders them so
that each step leaves the phone ready for the next.

**Build:** the foss APK from the CI run of the branch tip (Actions → the run → Artifacts → `apks-<commit>`). Write the
commit here before you start: `________`.

**How to report:** for each check that fails or surprises you, note its number (e.g. "F4"), what you did and what you
saw; a screenshot helps. Checks that pass need no note. A check marked *optional* can be skipped.

## First five minutes (start here)

Added 2026-12-27. No Shizuku, no computer, no change to your phone's DNS. **All four passed on an Android 11 emulator** on 2026-12-28 (CI build `22358a9`, `docs/emulator.md`), so they are no longer the big question; if you do the short run below, skip them.

1. On GitHub: Actions → the newest green **CI** run of the branch → Artifacts → `apks-<commit>`; unpack it and install the `foss` APK (uninstall an older test build first). Open it. *Expected:* no crash, the first-run pages.
2. Choose AdGuard DNS; sign in with e-mail and password, choose the server; where the app asks how to use it, tap **Dashboard only**. *Expected:* the app opens with your account's numbers.
3. Tap Home, Stats, Logs, Settings; scroll each one, turn the phone sideways once. *Expected:* nothing crashes, nothing is cut off, Logs shows requests.
4. Close the app completely and open it again. *Expected:* still signed in.

Write down the commit, the phone and its Android version, and send a screenshot of each tab, also when all is well: nobody has seen them on a phone yet.

## Short run (about 20 minutes, next)

Added 2026-12-24. The full script below has 425 checks (counted 2027-01-01; it is to be split before the release, AdGuard plan NN6); these 13 cover what only a phone can show: that the app starts, keeps your sign-in, and really switches Private DNS. If one
fails, stop and report it; the rest can wait. **Passed on the emulator 2026-12-28:** 1, 2 (with ADB), 3, 8 and the four tabs of 11; everything else, and Shizuku, still needs a phone. You need the AdGuard account with one device to spare, and Shizuku or ADB. Letters in brackets name the full check.

1. Uninstall any older test build, install the newest CI APK, open it. *Expected:* no crash, the first-run pages (A1).
2. Allow changing Private DNS (Shizuku or ADB), choose AdGuard DNS, sign in with e-mail and password, choose a server. *Expected:* the app opens on Home with your e-mail below the switch (F1).
3. Close the app completely, open it again. *Expected:* still signed in, the same numbers after a moment.
4. Restart the phone, open the app. *Expected:* still signed in.
5. Settings → Devices → **Add device** → its page → **Use on this phone**. *Expected:* "This phone now uses …"; Android's Settings → Network → Private DNS shows that device's hostname (G5, H7).
   If Private DNS was off, the message is "Chosen for this phone. Turn on protection on Home to use it.", and Android's setting changes only with the big switch on Home. The page then says "Chosen for this phone, but not switched on." with a button to Home.
6. Home. *Expected:* "Your device … is protected through … server" (R1).
7. Open two or three sites in the browser, wait 15 seconds, open **Logs**. *Expected:* they are there, on this device (P2).
8. The big switch on Home off, then on. *Expected:* Android's Private DNS goes off and comes back with the same hostname; the internet works both times (R8).
9. The same with the Quick Settings tile (E4).
10. The device's page → **Protection** off, back to Home; then on again. *Expected:* Home's headline and card change both times (R5).
11. Turn the phone sideways on Home, Stats, Logs and Settings; then the largest font. *Expected:* everything can be read and reached (R13, R15).
12. If you have a NextDNS account: Change Account → add it, choose a profile, look at Home, Stats and Logs. *Expected:* its own numbers, never AdGuard's (B1, R13).

13. Last (added 2026-12-25): the device this phone uses → **Remove device**, wait one minute, then open two sites you haven't visited today. *Nobody knows the result:* please write down whether they open. If they do, this phone is online without AdGuard's filters, and the app has to say so
    (over DNS-over-HTTPS that is what happens). Afterwards add a device again and tap **Use on this phone**.

**Before the next build:** set the `CI_*` secrets once (RELEASE.md §3b). Without them every build has another key, so each one has to be uninstalled first and you sign in again.

## What you need

- An Android phone with Private DNS (Android 9 or newer) and Shizuku or ADB permission, as for ADNS.
- Two NextDNS accounts; the first with two profiles (**A** and **B**) you may delete and recreate.
- An AdGuard DNS account (Starter plan is fine) with two servers, and one spare device on it that may be removed.
  Have the AdGuard dashboard open on a computer to compare.
- Optional: a second phone (check J2), and the CI signing secrets (RELEASE.md §3b) for check A3.

## A. Install

1. Uninstall any earlier DNS Hub test build. Install the CI APK. *Expected:* it installs and opens without a crash.
2. *Optional, if the `CI_*` secrets are not set:* the CI run shows the warning "CI_* secrets not set".
3. *Optional, if the secrets are set:* the run's summary says "CI testing key". After section B, install the next
   run's APK over this one. *Expected:* it installs and you are still signed in.

## B. NextDNS: first sign-in and profiles

1. Onboarding → NextDNS → sign in with the first account (password) → pick profile A → Finish. *Expected:* Android's
   Private DNS (Settings → Network → Private DNS) shows A's hostname; Home shows A; Stats and Logs load.
2. Settings → NextDNS settings. *Expected:* your e-mail and profile A; the settings pages load.
3. Change the device name in NextDNS settings. *Expected:* the Private DNS hostname changes; the profile stays A.
4. In NextDNS settings tap profile B. *Expected:* the pages show B, Private DNS is unchanged, and the card says
   "This phone uses another profile." with **Use on this phone**. The device-name field is not shown.
5. Tap **Use on this phone** twice quickly. *Expected:* Private DNS changes to B once; the card says "This phone uses
   this profile."; the connection status turns green after its check; the device-name field appears.
6. Change Provider → Cloudflare. *Expected:* Stats and Logs still show your NextDNS profile; Settings still has
   "NextDNS settings" and "Change Account"; NextDNS settings offers **Use on this phone** again.
7. Switch NextDNS → Cloudflare → NextDNS in Change Provider. *Expected:* the same profile and device name come back.

## C. NextDNS: several accounts

1. Settings. *Expected:* "Change Account" sits right below "Change Provider"; it opens "Accounts" with your account
   selected and its profile name.
2. **Add account** → sign in with the second NextDNS account (try the API key way) → pick a profile. *Expected:* back
   on Accounts with the new account selected; Private DNS (Home, Android's settings) still uses the old profile.
3. Switch between the two accounts. *Expected:* NextDNS settings, Stats and Logs show the selected account's profile;
   Private DNS never changes; for the other account's profile the card says this phone isn't using it.
4. Add the same account again. *Expected:* no duplicate row.
5. Rotate the phone on Accounts and during Add account. *Expected:* nothing lost or duplicated.
6. With the first account selected, revoke the second account's API key on the NextDNS website. *Expected:* after its
   next request its row shows "Signed out · tap to sign in"; tapping it opens the sign-in with the e-mail filled in.
7. Let the selected account's session expire (or revoke its key), open the app, tap "Sign in" in the dialog.
   *Expected:* e-mail filled in; after signing in the screen closes by itself and Stats and Logs work.
8. Change Account → Add account (NextDNS) → create a new profile there. *Expected:* it is created and listed.
9. NextDNS settings → Log out on the second account. *Expected:* it disappears, the next one is selected, Private DNS
   unchanged.

## D. NextDNS: removing a profile

Use the first account with profiles A and B (recreate one if needed).

1. Phone on A. Change Provider → Cloudflare. Delete A in DNS Hub. *Expected:* the phone stays on Cloudflare. Then
   choose NextDNS: the phone uses B.
2. Phone on A (NextDNS). Delete A. *Expected:* the phone moves to B; Home shows B.
3. Phone on A, account showing B. Delete B. *Expected:* Private DNS stays on A; the account now shows A.
4. Delete the last profile while the phone uses it. *Expected:* the phone moves to the public AdGuard server.
5. Sign out of every account. *Expected:* "NextDNS settings" disappears.
6. Change Provider → NextDNS while signed out: sign in, pick a profile, Finish. *Expected:* Private DNS uses that
   profile. (Change Account → Add account also signs in.)
7. *Optional:* dashboard-only mode (no Shizuku/ADB) with a preset provider and an account. *Expected:* the app opens
   normally, not on Activation; NextDNS settings shows no **Use on this phone** button and no "this phone" line, but
   the live status still shows.

## E. Toggles: shortcut, tile, notification

1. Long-press the DNS Hub icon → "Disable blocker" (or "Enable blocker"). *Expected:* Private DNS switches once; the
   app opens with the new state; no extra window in Recents.
2. Tap the shortcut, then rotate the phone. *Expected:* Private DNS does not switch again.
3. Tap the shortcut twice quickly. *Expected:* it switches twice (on → off → on).
4. The notification's toggle button and the Quick Settings tile. *Expected:* they work as before.

## F. AdGuard: sign-in, account page, server

1. Change Account → Add account → AdGuard DNS → e-mail and password (and the 2FA code if enabled) → Server → Finish.
   *Expected:* the account is listed and active; Android's Private DNS is unchanged.
2. Rotate the phone on each sign-in page. *Expected:* what you typed stays.
3. Sign in, then press Back on the Server page. *Expected:* back on the form; signing in again works. Close the
   sign-in from the form: nothing is added.
4. Settings. *Expected:* "AdGuard DNS Settings" (your e-mail), "Server" (its name) and "Devices".
5. Open AdGuard DNS Settings. *Expected:* plan name and status, usage bars matching the dashboard. Go back and open it
   again: it appears at once. Pull down: it reloads.
6. Airplane mode, pull down on the account page. *Expected:* an error card with Retry; the old numbers stay.
7. Settings → Server: pick the other server. *Expected:* "Server" shows its name; Android's Private DNS is unchanged.
   Pick the first server again.
8. Logout → confirm, then add the account again with "Log in with an API key instead…", pasting a key with a trailing
   space. *Expected:* the account disappears and comes back; a wrong key says "invalid API key". *Delete the API key
   on the AdGuard website after this check.*

## G. AdGuard: devices list and adding

1. With no server chosen (if you can get there), Settings shows no "Devices"; with one chosen it does.
2. Open Devices. *Expected:* a spinner, then the server's devices in name order, matching the dashboard for that
   server only. The top says "Server: <name>". A recently used device says e.g. "Android · 2 hours ago"; one unused for
   90 days shows only its type. Pull down to refresh.
3. Tap "Add device". *Expected:* the name is the phone's model, the type Android. Clear the name and tap Add: "Enter a
   name." Type 65 characters: "Use 64 characters or fewer." Nothing is added either time.
4. Airplane mode, then Add. *Expected:* the connection message; the name is kept. Connection on, Add again.
5. Add a device with a real name. *Expected:* the new device's page opens and "<name> added" shows; Back returns to
   the list, which has it; the usage count is one more; the dashboard shows it on the same server.
6. With the plan's device limit reached (Settings → AdGuard DNS Settings → Usage), tap Add. *Expected:* the limit
   message in the dialog, mentioning removing a device; nothing new on the dashboard.
7. Settings → Server → the other server → Devices. *Expected:* that server's devices load. Switch back.
8. *Optional, with a NextDNS account still added:* switch to it while Devices is open. *Expected:* the app goes back
   to Settings.

## H. AdGuard: device page and "Use on this phone"

Use the device added in G5 (or the spare device).

1. Tap a device row (each has an arrow). *Expected:* its page opens with the name as title and "Server: <name>" under
   it.
2. Turn **Protection** off. *Expected:* the switch moves at once, the title reads "Protection is disabled", the
   dashboard shows it off. Turn it on. In airplane mode the switch goes back and a message says to check the
   connection.
3. **Device name**: clear it, Save. *Expected:* "Enter a name." Type a new name, Save: "Saved", the title changes, the
   dashboard shows it. Same for **Device type**.
4. Rename the device on the dashboard, open it in the app again. *Expected:* the new name after a moment.
5. **Server**: choose the other server, Save. *Expected:* "Saved"; back on Devices the device is gone from this
   server's list. Move it back.
6. Tap an address. *Expected:* "Copied to clipboard."; pasting elsewhere gives the address.
7. **Use on this phone**. *Expected:* "This phone now uses <name>."; the card says "This phone uses this device";
   Android's Private DNS shows the device's hostname; Home shows protection on; on the Devices list the row says
   "This phone".
8. Settings → Change Provider. *Expected:* the top row "AdGuard DNS account" is selected with its explanation.
   Choose Cloudflare: the phone switches; the "AdGuard DNS account" row is gone from the list. Choose NextDNS, a
   public server and a custom hostname in turn: each works as before.
9. *Optional:* on a fresh install that skipped activation, open a device page. *Expected:* the button reads "Allow
   changing Private DNS" and opens Settings → Activation.
10. **Remove device** on the spare device. *Expected:* the dialog shows the website's warning; Remove returns to the
    list without it; the dashboard agrees. On the device this phone uses (after H7 again), the dialog also says
    that it may stay online without any filtering; cancel it.

## I. Look and accessibility

Run once in light and once in dark theme, and once with the largest font size.

1. Devices list, the add dialog (its type list scrolls on a small screen), device page, account page, Accounts.
   *Expected:* they look like the other Settings pages; long addresses wrap; nothing is cut off; the last row of
   Devices is not hidden under the add button; the **Use on this phone** text on NextDNS settings wraps at 200 %.
2. TalkBack on Accounts, NextDNS settings' card and the device page. *Expected:* each account row reads its e-mail,
   description and selection; the card reads its line and button; each address row reads with "Copy".

## J. Optional

1. Kill the app in the background during the AdGuard sign-in, reopen. *Expected:* no crash (typed text may be gone).
2. Two phones: move the app with Android's "copy apps and data" setup. *Expected:* on the new phone DNS Hub opens
   without a crash and asks you to sign in again.

## K. AdGuard: Security (added 2026-12-17, Slice 8.1)

Use the server chosen in F; keep the dashboard's Security page open on the computer.

1. Settings, server group. *Expected:* a **Security** row under Devices, only once a server is chosen. Tap it: the
   page opens with "Security" as title and "Server: <name>" under it.
2. *Expected:* the Security switch and the four switches under it (malicious domains, newly registered domains,
   typosquatting, IDN homograph attacks) match the dashboard, with the dashboard's descriptions.
3. Change one of the four. *Expected:* it moves at once, no other switch can be
   changed meanwhile; reload the dashboard: it shows the change. Change it back.
4. Turn **Security** off. *Expected:* the four stay visible with their values but greyed out, and a note says they
   work only while Security is on; the dashboard shows Security off. Turn it on: the four can be changed again,
   with the same values as before.
5. Change a switch on the dashboard, then pull down on the app's page. *Expected:* the app shows the change.
6. Airplane mode, change a switch. *Expected:* it goes back and a message says to check the connection.
7. *Optional, with a server you may delete:* choose it in Settings → Server, open Security, delete the server on the
   dashboard, change a switch. *Expected:* it goes back with "This server no longer exists. Pull down to refresh.";
   pulling down shows "This server no longer exists. Choose another one in Settings → Server."
8. Light, dark, largest font, TalkBack. *Expected:* the page looks like the other Settings pages, descriptions wrap,
   nothing is cut off; TalkBack reads each row's title, description and on/off state, and "disabled" for the four
   while Security is off.

## L. AdGuard: User rules (added 2026-12-18, Slice 8.5)

Use the server chosen in F; keep the dashboard's User rules page of that server open on the computer. Use a server
whose rules you may change (a throwaway server is best).

1. Settings, server group. *Expected:* a **User rules** row under Security. Tap it: "User rules", "Server: <name>",
   the page switch, "Rules added: N of M" (the dashboard shows the same N), then the rules in the dashboard's order,
   each with *Blocked*, *Unblocked*, *Custom* or *Comment*.
2. **Add new rule** → Block domain → `test-block.example` → Add. *Expected:* the dialog closes, the rule appears
   first as "test-block.example · Blocked", the counter goes up by one; the dashboard shows it first too.
3. Add one of each other type: Unblock domain `test-ok.example`, custom rule `||x.example^$important`, comment
   `hello`. *Expected:* *Unblocked*, *Custom* (in monospace) and a comment without a switch; the counter doesn't count
   the comment.
4. In the dialog type `not a domain` as Block domain. *Expected:* "Enter a domain name (example.org) or an IP
   address." and Add stays off. Type `test-block.example` again. *Expected:* "This rule is already in the list."
5. Switch `test-block.example` off. *Expected:* it shows "Blocked · Off"; on the dashboard its checkbox is
   unchecked. Check it on the dashboard, pull down in the app: it is on again.
6. Tap a rule, change it, Save. *Expected:* it changes in place, same position, on the dashboard too.
7. The bin on a rule → Delete. *Expected:* a confirmation naming the rule; after Delete it is gone on both sides.
8. Delete a rule on the dashboard, then (without pulling down) switch or delete it in the app. *Expected:* "This
   changed on the website or another device meanwhile. The page now shows the latest." and the list is up to date.
9. Turn the page switch off. *Expected:* a note says the rules are off; the dashboard's switch is off; the rules stay.
   Turn it on again.
10. *Optional, with a second server:* add a rule there on the dashboard. *Expected:* this page's counter counts it
    too and says it counts the rules of all servers.
11. Airplane mode, add a rule. *Expected:* the dialog closes, a message says to check the connection, nothing is
    added. Light, dark, largest font, TalkBack: rows wrap, TalkBack reads each rule, its status, "Toggle rule …" and
    "Remove rule".
12. Paste two lines as a custom rule. *Expected:* "One rule per line: remove the line breaks." While a rule is
    being saved, open "Add new rule". *Expected:* Add waits until the save ends; Cancel works.
13. (2026-12-23) Add new rule → Block domain → `münchen.de`. *Expected:* the list shows `xn--mnchen-3ya.de`, the website
    too. Turn on Private DNS for this server's device and open `münchen.de`: it is blocked. Then try `straße.de`: the
    dialog doesn't accept it (its old-style form is another domain); `xn--strae-oqa.de` works.
14. Clean up: delete the test rules (or the throwaway server).

## M. AdGuard: Blocklists (added 2026-12-19, Slice 8.6)

Use the server chosen in F; keep the dashboard's Blocklists page open on the computer.

1. Settings, server group. *Expected:* a **Blocklists** row between Devices and Security. Tap it: title "Blocklists",
   "Server: <name>" under it, the Blocklists switch, "Rules: … · Blocklists: …" matching the dashboard's numbers, a
   "Manage blocklists" row, then each list the server has with its rules count and "Updated … ago".
2. Switch a list off. *Expected:* it moves at once with a small spinner; the counts drop; the dashboard (reloaded)
   shows the list unticked but still there. Switch it on again.
3. Tap **Manage blocklists**. *Expected:* AdGuard's lists under General, Security, Regional and Other, each group
   with the dashboard's description; the server's lists are ticked. Type "hagezi" in the search: only HaGeZi lists
   show; type "zzz": "Nothing found".
4. Tick a list that isn't added. *Expected:* it is ticked at once; back on Blocklists it is listed, switched on, at
   the end; the dashboard shows it. Untick it in Manage: it disappears from both.
5. Tick **HaGeZi's Ultimate Blocklist**. *Expected:* a dialog "This blocklist may cause issues" with "Add anyway";
   Cancel adds nothing. (Untick it again if you added it.)
6. Turn the **Blocklists** switch off. *Expected:* a note "Blocklists are disabled"; the lists can still be switched;
   the dashboard shows the switch off. Turn it on again.
7. Remove a list on the dashboard, then switch it in the app without pulling down first. *Expected:* nothing is sent,
   the app shows the current list and says the blocklists were changed on another device.
8. **Custom blocklists** row. *Expected:* the browser opens the server's Blocklists page on the AdGuard DNS website.
9. Airplane mode, switch a list. *Expected:* it goes back and a message says to check the connection.
10. Back button on Manage returns to Blocklists; on Blocklists to Settings. Rotate on Manage with a search typed:
    the search stays.
11. Light, dark, largest font, TalkBack: long list names and descriptions wrap; TalkBack reads each list's name,
    rules, update time and its switch or checkbox state.

## N. AdGuard: Parental control (added 2026-12-19, Slice 8.7)

Use the server chosen in F; keep the dashboard's Parental control page open on the computer.

1. Settings, server group. *Expected:* a **Parental control** row between Security and User rules. Tap it: title
   "Parental control", "Server: <name>", the Parental control switch with the dashboard's description, then Block adult
   websites, Safe search and YouTube restricted mode (each with its description), then "Block popular services and
   websites" with "N services blocked" and "Block websites by category".
2. With Parental control **off**: a note "Parental control is off…"; the three switches can still be changed. Change
   Safe search. *Expected:* it moves at once with a small spinner; the dashboard (reloaded) shows the change. Change it
   back.
3. Turn the **Parental control** switch on. *Expected:* the note goes away; the dashboard shows it on.
4. Tap **Block popular services and websites**. *Expected:* about 141 services in name order, each with a coloured
   letter and a switch; the ones the dashboard blocks are on. Type "chat": only matching services; "zzz": "Nothing
   found".
5. Switch **ChatGPT** on. *Expected:* it moves at once; back on Parental control the count went up by one; the
   dashboard shows ChatGPT blocked. Switch it off again.
6. Turn Parental control off on the dashboard, pull down on the Services page. *Expected:* "This setting isn't applied
   because Parental control is disabled" with **Enable**; tapping Enable turns it on (dashboard too) and the note goes.
7. **Block websites by category**. *Expected:* the browser opens the server's categories page on the AdGuard DNS
   website.
8. Airplane mode, switch a service. *Expected:* it goes back and a message says to check the connection.
9. Back on Services returns to Parental control; on Parental control to Settings. Rotate on Services with a search
   typed: the search stays.
10. Light, dark, largest font, TalkBack: long descriptions wrap; TalkBack reads each service's name and switch state.
11. **Pause schedule** (row right under the switch). *Expected:* Monday … Sunday, each "No pauses" or its pauses as on
    the dashboard, a + per day.
12. Monday +: Start 09:00, End 12:00, Save. *Expected:* "09:00 – 12:00" under Monday at once; the dashboard shows it.
    Add 12:00–13:00 on Monday: Save stays off and the dialog says "This pause overlaps with: Monday (09:00 – 12:00)".
13. Sunday +: Start 22:00, End 07:00. *Expected:* the dialog says "This pause goes into the next day. It will be saved
    as: Sunday 22:00 – 23:59 and Monday 00:00 – 07:00"; after Save both days show their part, and so does the
    dashboard. An End of 00:00 shows "A pause can't end at 00:00…".
14. Tap a pause: Edit pause with its times; change it and save. Tick **All day** on a day with pauses. *Expected:* the
    day shows only "All day" and has no + any more.
15. Remove a pause (bin icon). *Expected:* "Remove pause?" with the day and time; after Remove it is gone in the app
    and on the dashboard. Add five pauses to one day: the + turns off and "You've reached the limit of 5 periods per
    day…" shows.
16. Delete a pause on the dashboard, then edit it in the app without pulling down. *Expected:* nothing is sent; the
    app shows the current schedule and says it changed on another device.
17. Back on Pause schedule returns to Parental control. Rotate with the time picker open: no crash. TalkBack reads
    "Add pause, Monday" and "Remove pause, Monday, 09:00 – 12:00" on the icons.

## O. Accounts: first run with AdGuard, expired sign-in, removing (added 2026-12-23, Slice 7c)

1. Two NextDNS accounts. On the first, NextDNS settings → **Create new profile**, and at once go back → Change
   Account → the second. *Expected:* the second account shows only its own profiles; back on the first, the new profile
   is there.
2. Delete the profile the first account configures, and switch accounts at once. *Expected:* the second account's
   profile is unchanged; the first now shows one of its remaining profiles.
3. Make an account "Signed out": delete its API key on my.nextdns.io (or change the AdGuard password on the website), then
   open one of its pages. Change Account → that account shows a bin; signed-in accounts don't. TalkBack reads "Remove
   account, <e-mail>".
4. Tap the bin → the dialog names the account and says that Private DNS stays → **Remove account**. *Expected:* it leaves
   the list; if it was the active one, the next account becomes active; Home and Private DNS are unchanged.
5. AdGuard account in use, a page such as Blocklists open. Change the password on the AdGuard website, wait until the
   sign-in is refused (up to 7 days, or revoke it), pull to refresh. *Expected:* Settings opens with the dialog "AdGuard DNS
   session expired". **Cancel** → the "AdGuard DNS settings" row stays and says "Signed out · tap to sign in"; the server
   group is gone. The dialog doesn't come back by itself.
6. Choose a second AdGuard server ("Server") first, then let the sign-in expire as in 5 and tap **Sign in** (or the row).
   *Expected:* the e-mail is filled in; after the password the sign-in closes by itself; the same server is still chosen
   (not the default one).
7. AdGuard account in use, permission taken away (`adb shell pm revoke org.rafee_m.dnshub
   android.permission.WRITE_SECURE_SETTINGS`), app restarted. *Expected:* "Activation required" offers **Use dashboard
   only**; after it the app opens on Settings with the AdGuard pages, without Home.
8. In dashboard-only mode, log out of the only account and restart the app. *Expected:* it opens on Settings, not on
   Activation, and Change Account → Add account works.
9. **Fresh install, AdGuard only, no Shizuku/ADB.** Welcome → "AdGuard DNS account" (right below NextDNS) → sign in,
   choose a server → "Choose how to use DNS Hub" → **Dashboard only** → Finish. *Expected:* the app opens on Settings
   with "AdGuard DNS settings" and the server's pages; no Home tab; Android's Private DNS is unchanged.
10. **Fresh install, AdGuard with Shizuku or ADB.** The same, with **Device DNS control**. *Expected:* the last page says
    that the device is chosen next; **Finish** opens Settings → Devices; a device's page → **Use on this phone** → Home
    shows its hostname. Back from Devices goes to Settings. Rotate on Devices: the page stays.
11. On the provider list, open the AdGuard sign-in and go back. *Expected:* the list, nothing chosen. Sign in, go back
    twice to the list, tap the row again: it goes on without a second sign-in. Then choose Cloudflare instead: normal
    set-up.
12. Rotate on the AdGuard sign-in opened from set-up, then finish it. *Expected:* set-up goes on to "Choose how to use DNS
    Hub".
13. After 10, leave the app with Back until the home screen, then open it from Recents and from its icon. *Expected:* it
    opens on Home, not on Devices again.
14. If you skip choosing a device in 10, Home's switch turns on the *public* AdGuard server (its name is shown on Home),
    not your account. Say whether that is confusing.

## P. AdGuard: Logs (added 2026-12-23, Slice 10.1)

Use an account signed in with e-mail and password, and a server this phone uses ("Use on this phone"), so new requests appear.
Keep the website's Query log open on the computer.

1. *Expected:* a **Logs** tab beside Home, Stats and Settings. Tap it: "Logs", "Server: <name>", the chips **All**
   and **Blocked**, then the newest requests. No NextDNS sign-in dialog appears.
2. Open a few sites, wait 5 seconds, pull down. *Expected:* they are on top. The same times and names as on the website, but
   its repeated lines are one row here with "3 requests".
3. Scroll down for a while. *Expected:* it goes on without stopping or jumping; a small spinner at most. Scroll up: the tab bar
   comes back.
4. Tap **Blocked**. *Expected:* only rows with a red edge, each saying "Blocked · <blocklist>". Turn on Parental control →
   Block adult websites, open such a site, pull down. *Expected:* it is there as "Blocked · Adult websites" (the website says
   "Modified").
5. Tap a row. *Expected:* the details as on the website's "Request details", the reason and the rule. For a folded row a list of
   its requests. **Show network details** shows country and network only then. **Copy domain** copies the name.
6. A very long name. *Expected:* its start is cut in the list, not its end; the details show all of it.
7. Go to Settings and back to Logs. *Expected:* the list is there at once and updates quietly. After scrolling far down, coming
   back keeps the older rows; pull down to see the newest.
8. Settings → Server → another server, back to Logs. *Expected:* only the other server's requests. Change Account → a NextDNS
   account: Logs shows the NextDNS log. And back.
9. Airplane mode, pull down. *Expected:* a message with **Retry**; the rows stay. Scroll to the end: "Older requests
   couldn’t be loaded." with **Retry**; after airplane mode is off, Retry works.
10. The same with an account signed in with an **API key**. *Expected:* the same list; no company for some sites.
11. Dashboard-only mode with AdGuard. *Expected:* the tabs Settings and Logs.
12. Light, dark, OLED, largest font, rotation. TalkBack: the chips say "selected"; a row reads name, result, device, time.
13. Move a device to another server ("Devices" → device → Server). *Expected:* its **old** requests move with it (AdGuard does
    that, §0.16 N8). Say whether that is confusing.

### P2. The log's filters (added 2026-12-23, Slice 10.2)

Same account and server as in P; keep the website's Query log open and set the same filters there.

1. Type `goo` in the search. *Expected:* half a second after the last letter only matching sites; the ✕ in the field clears it. Copy a
   name with `xn--` from the details and paste it: it is found.
2. Swipe the status chips sideways. *Expected:* they fade at the edge; Blocked, Unblocked, Modified, Processed each show only their kind.
3. The filter button → Period → **1 hour** → Show results. *Expected:* the sheet slides away, a chip "1 hour ✕", a **1** on the button, the same
   requests as on the website. Tap the chip: it is gone.
4. Period → Start date → a day → Next → a time → Apply, then an End date. *Expected:* both are shown; ✕ removes one. Choose a start after the end: the list
   still shows what is between them.
5. Country: tick two, Back. *Expected:* "United States +1"; nothing loads until the sheet closes. Search for a country on that page.
6. DNS server → **All servers**. *Expected:* the title says "Server: All servers"; a row's details name its server; Device offers all devices.
7. Company, Request type, Parental category: compare with the website. With an **API key** account, Company, Parental category and Auto
   refresh are grey and say why.
8. Turn **Group requests** off. *Expected:* as many rows as on the website, at once and without loading.
9. Auto refresh → 5 s. *Expected:* "Auto refresh: 5 s · Last refreshed: …"; new requests appear on top. Scroll down and use another app's
   network: the row you read stays in place, **New requests** appears, a tap goes up.
10. Leave the app for a minute, come back. *Expected:* it goes on. Airplane mode: an error, "Auto refresh is paused"; after Retry it goes on.
11. In the sheet: rotate on the Country page; Back; Back again. *Expected:* the page and ticks stay; the first Back shows Filters, the second closes and
    applies.
12. Set filters that find nothing. *Expected:* "Nothing found with these filter settings" with **Reset filters**.
13. Light, dark, OLED, largest font. TalkBack: "Filters, 2 set", "Remove filter: 7 days", ticks say checked, grey rows say disabled.
14. *Optional:* turn off "Log DNS requests" on the website and use a new server: the empty log says so.

### P3. Block, unblock, rules (added 2026-12-23, Slice 10.3)

Same account and server as in P; keep the website's **User rules** page of that server open. A new rule needs up to 15 seconds, and a browser keeps old answers
for a while: use another site or a private tab if a change doesn't show.

1. Tap a processed site (e.g. `example.com`, open it in the browser first). *Expected:* status, then a red **Block domain** with the rule it adds and the server's name, then
   Create rule, then the rest of the details.
2. **Block domain**. *Expected:* the sheet slides away, "A new blocking rule was added to User rules" with **Undo** just above the tab bar; the rule is on the website; the site
   stops opening on every device of the server.
3. Tap the same row again. *Expected:* "Related rules – Blocked by: User rule" with the rule, only **Remove rule** (and Create rule). Remove it: "Rule was deleted…".
4. Block again, then **Undo**. *Expected:* "The change was undone"; the rule is gone on the website.
5. Tap a site a blocklist stopped → **Unblock domain**. *Expected:* it opens after a few seconds; the newest requests say Unblocked · User rule.
6. On the website add `||wikipedia.org^`, open `en.wikipedia.org`, find it in the log. *Expected:* the rule with "This rule covers all of wikipedia.org." **Unblock domain** adds
   `@@||en.wikipedia.org^` and leaves the other rule; **Remove rule** takes the other one away.
7. A site stopped by Block adult websites, a blocked service or a category. *Expected:* under the button "Parental control will no longer apply to this site."
8. *Optional:* a site Security calls dangerous (`Reason: Browsing Security`). *Expected:* it asks "Unblock a dangerous site?" first, **in front of** the sheet; Create rule → Unblock domain asks too.
9. **Create rule** on `www.bbc.co.uk`. *Expected:* levels `www.bbc.co.uk` and `bbc.co.uk`, **not** `co.uk`; the rule below the field changes with the choice; "Add custom rule" starts with
   that rule.
10. Turn User rules off for the server, tap a site. *Expected:* "User rules are disabled on this server" with **Enable** and no red or blue button; after Enable the right one appears without leaving the sheet.
11. Filter → All servers, tap a row of the server that isn't being configured. *Expected:* its name under the button; the rule lands on **that** server.
12. Airplane mode, tap a row; then with the sheet open tap Block. *Expected:* a message with Retry; an error above the button, nothing lost.
13. Rotate with the sheet open and while the message shows. *Expected:* the sheet stays; the message shows again with **Undo**; nothing is sent twice.
14. Light, dark, OLED, largest font, TalkBack: buttons read as buttons; an error is read out when it appears; the message stays long enough to reach Undo.

## Q. AdGuard: Stats (added 2026-12-23, Slice 9a)

The account of section P, with the website's Statistics page open on the computer. Choose the same server there: the app starts with the one it configures.

1. *Expected:* the tabs Home, **Stats**, Logs, Settings. Tap Stats: "Server: <name>", "Last 24 hours", then the cards. No NextDNS sign-in dialog appears.
2. Compare with the website: requests, blocked, and the cards in its order. *Expected:* the same numbers (a percent can differ by 1). A card without anything is missing here. **Top companies and Top destinations can differ on purpose:** the website leaves out companies without a name and isn't exact with countries; compare them with the website's *Companies* page.
3. Period → **Last 7 days**. *Expected:* the old cards stay, pale, with a thin moving line above; then the new numbers. Back to 24 hours: at once.
4. Under the line: the first and last time and "Peak". For 7 days the dates are today's and the one a week ago, as on the website.
5. Filter button → DNS server → **All servers** → Show results. *Expected:* the website's numbers for all servers, a chip "All servers"; its ✕ goes back.
6. The same with one device, then with Country → **Unknown destination** alone. *Expected:* a small number, not nearly everything.
7. Tap **Google** under Top companies. *Expected:* Logs opens with the chips "7 days" and "Google" and only Google's requests. **Back** returns to Stats at the same place.
8. Tap the red "… blocked" in the first card. *Expected:* Logs with Blocked chosen. Then tap Settings below and press Back. *Expected:* Home, not Stats.
9. Tap a destination, a domain, a type, a client. *Expected:* the matching requests each time; for a domain also longer names that contain it. A blocklist row does nothing.
10. Scroll down and up. *Expected:* smooth; the tab bar hides and comes back, as in the NextDNS tab.
11. Airplane mode, pull down. *Expected:* the numbers stay, an error with Retry above. Choose a period not looked at yet: only the error, no old numbers.
12. A server without requests that day. *Expected:* "Not enough data …" with **Last 90 days**.
13. An account signed in with an **API key**. *Expected:* the same cards without Top clients and Encrypted requests, and a line that says why; companies with a name do nothing when tapped, one that is a web address opens Logs.
14. Rotate on a filter page and while numbers load; switch to another account and back. *Expected:* nothing lost, never the other account's numbers.
15. A **NextDNS** account's Stats tab. *Expected:* as before this version, also its period and device menus.
16. Light, dark, OLED, largest font, TalkBack: rows that lead somewhere are buttons, blocklists aren't; "Requests, 932" opens Logs.

**Companies and Traffic destination (added 2026-12-24, Slice 9b).** With the website's *Companies* page open on the computer: same server, same period.

17. Stats → Last 90 days → **See all companies**, the last line of *Top companies*. *Expected:* a page with a back arrow, no tab bar; the first five rows are the card's five; the website's numbers.
18. **Top requested companies first** → **Top blocked companies first**. *Expected:* at once, no loading; the website's order; the card on top now shows the top blocked company.
19. Scroll far down, tap a company. *Expected:* a sheet: Requests, Blocked, Domains, Top requested domain, and for some Top blocked domain. Tap **Blocked**. *Expected:* Logs with "90 days", the company and Blocked. **Back** returns to the page at the same place.
20. Tap a company whose name is a web address (`signal.org`) → **Requests**. *Expected:* Logs searches for that address, not every request.
21. Choose another period on the page, then Back. *Expected:* the tab shows the same period, first pale, then the new numbers.
22. **See all destinations**, the last line of *Top destinations*. *Expected:* every country with a flag, its share and a bar; "Not applicable" and "Unknown destination" are rows too, and their sheets explain the words.
23. A destination → **View all companies**. *Expected:* "Destination: Germany" under the title, only that country's companies; Back → the destinations where you were, Back → the tab.
24. "Last hour" on the destinations page. *Expected:* a line "Requests since 16:00": it counts from a full hour, so more than the tab. A row's Requests open Logs with "From … 16:00" and as many requests.
25. Turn the phone with a sheet open; largest font; dark; airplane mode and pull down. *Expected:* the sheet stays; everything readable; the rows stay with an error above.
26. With an **API key**: no card on top; a company with a name shows its numbers without arrows and a line that says why; its domains open Logs.

## R. Home (added 2026-12-24, Slice 6.1)

The AdGuard account of sections P and Q, signed in with e-mail and password, this phone on one of its devices, and the website's Home open on the computer.

1. Open the app. *Expected:* the headline and the switch as always; right below, without scrolling, "Your device … is protected through … server"; then "AdGuard DNS" and your e-mail.
2. Scroll down. *Expected:* Usage, the period, Requests with the line, a card per server; the tab bar hides and comes back. The switch and the uptime scroll away too.
3. Compare with the website for 24 hours, 7, 30 and 90 days: requests, blocked, companies, each server's "Blocked … of …". *Expected:* the same numbers. "… more blocked than in the period before" only where the website shows "+ … %".
   *Last hour* says "Requests since …" and may be a little higher than the website.
4. On the website switch **Protection** off at the top of Home; here pull down. *Expected:* the headline says "Protection is disabled", a red card says why, the switch under your e-mail is off, every server says it too. Switch it on again, pull down.
5. Switch off only this device (its page here → Protection). *Expected:* back on Home the headline has changed and the card says "Protection is disabled for this device", without pulling. Tap **Enable protection** there: the headline comes back.
6. Tap the big number, then Back. *Expected:* Stats with "All servers" and the same period; Back returns to Home at the same place. The same with the red "… blocked" (Logs) and a server's **Stats** and **Blocked**.
7. Tap **Settings** on the server that isn't configured. *Expected:* Settings opens with that server's name; Private DNS hasn't changed.
8. Switch Private DNS off with the big switch. *Expected:* at once "Blocker Disabled" and "Private DNS is off …". Switch it on.
9. Change Provider → Cloudflare, back to Home. *Expected:* "This phone doesn’t use your AdGuard DNS account …" with **Devices**, which opens the device list. Put the phone back on its device.
10. Airplane mode, start the app. *Expected:* the switch works at once; below it one "Network error" with **Retry**, nothing else.
11. Leave the app open on Home for ten minutes in the background, use the phone, return. *Expected:* new numbers without a spinner.
12. An account signed in with an **API key**. *Expected:* "This phone uses the device …" and under the account "With an API key, DNS Hub can’t see or change protection for the whole account", no switch there, never "protected"; servers say "Protection is switched on for this server"; no comparison and no companies; the servers' numbers are there.
13. Change Account → NextDNS, Home. *Expected:* exactly as before this version, nothing below the switch, and nothing moves when you drag. Turn the phone sideways: the texts are free, the page scrolls.
14. *Dashboard-only mode* (first run without the permission) with the AdGuard account. *Expected:* the tabs Home, Stats, Logs, Settings; Home without the switch. In Settings change to a NextDNS account: you stay in Settings and Home is gone.
15. Light, dark, OLED, largest font. TalkBack: each button under a server names the server ("Stats, Kids").

**Switches (added 2026-12-24, Slice 6.2).** The same account and phone; keep the website's Home open.

16. Tap the switch under your e-mail. *Expected:* "Disable protection for the whole account?". **Cancel**: nothing changed, also not on the website. Again, **Disable**: the switch, the headline, the red card and every
    server change together; a message above the tab bar says that it can take half a minute.
17. Wait half a minute, open a page with adverts. *Expected:* adverts. Then **Enable protection** on the red card, wait again, reload. *Expected:* no adverts, "Your device … is protected …".
18. Switch off the server this phone uses, on its card. *Expected:* no question, "Protection is disabled for …" with **Undo**; Undo switches it on again. The website agrees both times (reload it).
19. With the server off open Settings → Devices → this phone's device. *Expected:* "Protection is switched on for this device · Has no effect now: protection is disabled on the server …". Switch the server on again.
20. With the whole account off change a server's switch. *Expected:* it is paler but moves; "Saved. It has no effect while protection is disabled for the whole account." Put both back.
21. Airplane mode, switch a server off. *Expected:* the switch goes back and a message says "Network error". (Only when the connection breaks in the middle: "AdGuard didn’t confirm the change", and no switch until you pull down.)
22. Switch a server off and turn the phone sideways while the message shows. *Expected:* the message with **Undo** is still there. TalkBack on a server's line: one switch, "Protection is enabled, Main".

*Added 2027-01-01 (W1):* Home → Usage → Requests. *Expected:* below the bar "This month. Starts again on …" with the first of next month.

## S. AdGuard: Access settings (added 2026-12-25, Slice 8.4)

Best with a **spare server** without devices you need; checks 9 and 10 cut this phone off on purpose. Keep the website's page (Server settings → Access settings) open. AdGuard needs up to about 15 seconds to take a change over.

1. Settings, AdGuard server group → **Access settings**. *Expected:* the server's name, two switches as on the website, "Access rules added: … of …", three lists with "+".
2. **Disallowed domains** → "+", type `example.com`. *Expected:* "Only this name, not its subdomains" and "Use ||example.com^ instead"; tap that: "This domain and all its subdomains". **Add**. *Expected:* on top of the list at once, also on the website after a reload.
3. With this phone on that server, wait 15 seconds and open `example.com` in the browser. *Expected:* it can't be found, and **Logs** shows nothing about it.
4. "+" again, paste three lines, one of them `https://a.example/`. *Expected:* "Invalid rule: https://a.example/" and the reason, **Add** is off. Correct it: "3 new entries", all three are added.
5. Try `*`, `münchen.de`, `AS4200000000` (in a client list). *Expected:* the first and the last are refused with a reason; the second is stored as `xn--mnchen-3ya.de`.
6. Add an entry on the website, then one here without refreshing. *Expected:* both are there. Tap an entry: edit it. The bin asks before it deletes.
7. Switch **Access settings** off. *Expected:* a hint that the entries don't apply. The site of check 3 opens again after 15 seconds.
8. Switch it on again. Airplane mode, add an entry. *Expected:* "Network error", the list is as before.
9. **The way back.** With this phone on that server: Disallowed domains → `||adguard-dns.io^`. *Expected:* "Cut DNS Hub off from AdGuard?" with the way back. **Cancel**: your text is still there. Again, **Continue anyway**, wait 15 seconds, pull down. *Expected:* "Network error", the entry is still in the list, other
   sites still open. Now Home → big switch off, Access settings → delete the entry, big switch on. *Expected:* everything works. **Please note exactly what you saw: only a phone can show this.**
10. The same with Disallowed clients `0.0.0.0/0` and `::/0`. *Expected:* "Disallow nearly everyone?"; then no internet at all, until the big switch is off. Delete both entries, switch on.
11. **Logs** → a request to `api.adguard-dns.io` → **Block domain**. *Expected:* the same question; **Cancel**. Settings → User rules → Add new rule → `adguard-dns.io`: the same.
12. Light, dark, largest font. TalkBack: "Add to Disallowed clients", "Delete AS1234", the three lists are headings.
13. An account signed in with an **API key**. *Expected:* the same page, everything works.

## T. AdGuard: Advanced settings (added 2026-12-25, Slice 8.2)

The account signed in with e-mail and password; keep the website's page (Server settings, "Advanced") open. AdGuard needs up to 20 seconds to take a change over, and its servers can give old and new answers side by side meanwhile.

1. Settings, AdGuard server group → **Advanced**. *Expected:* the server's name and the same values as on the website.
2. **Respond to blocked domains** → REFUSED → **Save**. *Expected:* the row says REFUSED, the website too after a reload. Wait 20 seconds, open a page with adverts and a site that is blocked. *Expected:* still blocked. **Please note what the browser says, and whether anything feels slower: only a phone can show this.**
3. The same with NXDOMAIN, then back to Zero IP address.
4. Custom IP. *Expected:* **Save** is off until there is an address; `1.2.3` → "IPv4 address is invalid". Type `203.0.113.9`, turn the phone: the dialog and the text are still there. **Cancel**: nothing changed.
5. **TTL** → `3601`. *Expected:* red, **Save** is off. `60` → **Save**: the row says 60. Put 10 back.
6. Switch **Log IP addresses** on, open a site, wait 15 seconds, Logs → that request → "Show network details". *Expected:* an IP address. Switch it off again.
7. With **Connect devices automatically** off. *Expected:* **Link generator** is paler, can't be tapped and says why.
8. Switch it on, tap **Link generator**, type "Test phone". *Expected:* "Private DNS hostname (Android)" and a `tls://…` address; a tap copies. Choose Smart TV: the hostname line goes. Name `Büro`: a reason, no link.
9. Wait half a minute, then enter the copied hostname by hand in Android's Private DNS (a second phone is best). *Expected:* the internet works, adverts are blocked, and **Devices** shows "Test phone". **This is the first try of such a link over DNS-over-TLS.** Afterwards put your own Private DNS back (Home → big switch off
   and on) and remove the device "Test phone".
10. Leave the link generator open, switch "Connect devices automatically" off on the website, press Home and come back to the app. *Expected:* the sheet closes, the switch is off. Then airplane mode, pull down: **Link generator** says "Couldn't be read".
11. Light, dark, largest font. TalkBack: the group titles are headings; the paler Link generator is announced as disabled.
12. An account signed in with an **API key**. *Expected:* the same page; "Log IP addresses" says that DNS Hub can't show them with an API key.

## U. AdGuard: Servers (added 2026-12-25, Slice 8.8)

You need room for one more server in the plan, and a spare device. Keep the website's Servers page open.

1. Settings → **Server**. *Expected:* each server with its devices and "Blocked … of … requests", the same as on the website (up to a few requests). Another period: a thin line runs, then new numbers.
2. **Create server** → an empty name. *Expected:* "Enter a name." Type "Test", turn the phone: the text is still there. **Save**. *Expected:* "Test created" with **Configure**; the old server is still chosen.
3. Tap **Configure** (or the row). *Expected:* Test is chosen; Settings, Stats and Logs say Test.
4. With the plan full: **Create server**. *Expected:* "You are out of server limit."
5. The ⋮ of Test → **Rename** → "Test 2". *Expected:* the new name here, in Settings and on the website.
6. The ⋮ of the default server. *Expected:* only **Rename**.
7. Devices → add a device "Spare" to Test 2. Advanced → switch **Connect devices automatically** on, make a link "Linked", enter it on a second phone (or as Private DNS here), open a page.
8. The ⋮ of Test 2 → **Delete server**. *Expected:* "Linked" stands in red (deleted with the server, online without any filtering), "Spare" moves to the default server. **Cancel**: nothing happened.
9. Again → **Delete**. *Expected:* a moment's wait, "Server Test 2 has been removed. DNS Hub now configures …"; "Spare" is on the default server.
10. On the phone with the link: wait a minute, open pages with adverts. **Nobody knows the result over DNS-over-TLS: please write down whether pages open, and whether adverts are blocked.** Then put its Private DNS back.
11. **This phone on a server that is deleted:** create a server, move this phone's device to it (its page → Server), then delete the server. *Expected:* "This phone moves too"; two minutes later adverts are still blocked and Logs shows this phone's requests on the default server.
12. Choose a second server, delete it **on the website**, open Home (or pull down). *Expected:* "The server you were configuring was deleted. DNS Hub now configures …"; Logs and Stats show the default server.
13. The page of a device added by a link. *Expected:* "Added by a link" in the list; its type and server have no arrow and can't be tapped, the reason stands above.
14. Airplane mode, Delete server. *Expected:* the devices can't be read, **Delete** is off, **Retry** works once you are online.
15. Light, dark, largest font. TalkBack: "Actions for Kids", "Create server", the long question can be read to its end.
16. An account signed in with an **API key**. *Expected:* everything works the same.

## V. Screens: small fixes (added 2026-12-26)

1. Switch TalkBack on. Home: move to the big switch. *Expected:* "Private DNS", "switch", "on" or "off"; a double tap changes it. Settings → move to **Devices**. *Expected:* no "radio button". Security → any switch row (corrected 2026-12-26): one stop, its name, "switch", "on" or "off"; the drawn switch isn't a second stop. Blocklists → "checkbox". Settings → Change Account: here "radio button" and "selected" are right.
2. Settings → **Security**, then **Parental control**. *Expected:* a thin gap between the rows, as on Settings.
3. User rules → add `ads.example.com`, switch it off, tap the bin. *Expected:* the question shows `||ads.example.com^`, without `!rule`. **Cancel** or delete it.
4. Android's font size at the largest, User rules → **Add new rule**. *Expected:* the dialog opens at once and typing is smooth. If you know Developer options: with "Show surface updates" on, the screen doesn't flash while nothing happens.

5. (Added 2026-12-26.) *Nobody knows the result:* on AdGuard's website, on the page of the device this phone uses, switch **DNS-over-HTTPS with authentication** on, then **Deny other protocols**. Wait one minute, open two sites you haven't visited today, then look at Home and Logs. *Please write down:* do the sites open? Are they in Logs?
   *Expected in the app* (since 2026-12-26): Home says "Protection is disabled" and why; **Open device** → **Allow other protocols** puts it right within half a minute.

## W. AdGuard: Device extras (added 2026-12-26, Slice 8.9)

You need a spare device in the plan. Keep the website's page of that device open.

1. Settings → **Devices**. *Expected:* a period menu above the list; each device with "Blocked … of … requests", the same as on the website (up to a few). Another period: a thin line runs, then new numbers.
2. This phone's device. *Expected:* "Connection protocol: DNS-over-TLS", "Requests in the last 24 hours". Tap that row: Logs shows this device's requests, about as many. **Back**: the device's page again; Back once more: Devices.
3. Another device → **Use a password** on. *Expected:* three more rows. **Address with password** says "Tap to show"; a tap shows it, another hides it. Leave the page and return: hidden again.
4. Show it, copy it. *Expected on Android 13 and newer:* the little preview after copying shows dots, not the address. **Share** opens Android's share sheet.
5. **Regenerate address** → read the question → **Regenerate**. *Expected:* "Here is the new address…", hidden; tapped, it differs from the old one.
6. **Deny other protocols** → **Deny**. *Expected:* the switch is on, "Set up this device" can't be tapped, "Use on this phone" is replaced by **Allow other protocols**, and Devices says "DoH with password only". Tap **Allow other protocols**: all back within a moment.
7. This phone's device, with a password on. *Expected:* **Deny other protocols** can't be switched, and says why.
8. **Use a password** off: the three rows go, without a question.
9. A device of type iOS or Mac → **Set up this device** → **Save the profile**. *Expected:* Android asks where; save it to Downloads. "Profile saved…". The file ends in `.mobileconfig` and has about 12 KB. Again, but go back without saving: nothing happens, no file.
10. If you have an iPhone, iPad or Mac: send it the file and install it. *Nobody knows the result:* please write down whether its requests show up in Logs on this device.
11. **Set up this device** for Windows, Android, a TV. *Expected:* other steps each; **Step-by-step guide** opens AdGuard's page in the browser.
12. Devices → **Let devices add themselves**: Advanced settings opens; **Back** leads to Devices. Settings → Advanced settings → **Back** leads to Settings.
13. Home while this phone's device is closed (section V, step 5): **Open device** leads to its page.
14. TalkBack: "Use a password, switch, off"; the hidden address isn't read out. Light, dark, largest font, sideways.
15. An account signed in with an **API key**. *Expected:* everything works the same.

## X. AdGuard: rules from a file and as text (added 2026-12-26, Slice 8.5b)

Use a server with a few rules, among them one that is switched off and a comment; keep its **User rules** page open on the computer. Write a small text file on the computer, in Windows Notepad if you can: a line `# test`, a line `||ads.example.com^`, a rule you have already, and `@@||example.org^`. Put it on the phone.

1. Settings → User rules → **Import**. *Expected:* Android's file picker. Go back without choosing: nothing happens. Again, choose the file: "Import user rules" with what is new, what is there already, and that one rule unblocks a site.
2. **Add**. *Expected:* "Rules imported" with **Undo**; the website (reload) shows the new rules at the end and `! test`. Tap **Undo**: they are gone there too.
3. Import again → **Replace existing rules**. *Expected:* it says how many lines of yours are deleted; after **Replace** only the file's rules are left. **Undo** brings all back, the switched-off one still off.
4. Import a photo. *Expected:* "This isn't a text file (UTF-8)."
5. **Export**. *Expected:* "Save as" with "<server> rules.txt"; "Rules saved to the file". Open the file: one rule per line. Import it: "These are the rules you have."
6. Delete a rule. *Expected:* "You have deleted 1 user rule." with **Undo**, which works.
7. Add new rule → Add custom rule → `/adguard-dns\.io$/`. *Expected:* the question that this would cut the app off. **Cancel**.
8. Add new rule → Add custom rule → `||münchen.de^$important`. *Expected:* the list shows `xn--mnchen-3ya.de`; after 15 seconds the site doesn't open. Delete the rule.
9. **Open editor**, tap into the text. *Expected:* the keyboard takes its room from the page: title, text and **Save** can all be seen. *Only a phone shows this.*
10. Type a rule at the end, **Save**. *Expected:* back on User rules, "Rules saved" with **Undo**, the rule is in the list.
11. Open editor, change something, **Back**. *Expected:* "Discard changes?"; **Cancel** keeps the text. Turn the phone: the text is still there.
12. Open editor, add a rule on the website, change something here, **Save**. *Expected:* "The rules have changed", nothing saved; **Copy my text**, then **Load again** shows the website's rule.
13. **Wrap lines** off, with a long rule. *Expected:* the text scrolls sideways and follows the cursor; the line numbers stay.
14. In the editor: **Import** replaces the text ("It isn't saved yet", **Undo**), **Export** saves what is on the screen, the question mark shows examples, **Learn more** opens the browser.
15. TalkBack in the editor: the rules are read, "Wrap lines" is a checkbox. Dark, largest font, sideways.
16. An account signed in with an **API key**. *Expected:* everything works the same.

## Y. AdGuard: the server's rows in Settings (added 2026-12-26, Slice 8.3)

You need the AdGuard account and a second server on it that this phone doesn't use (Settings → Server → create one, configure it). Do 1 to 9 there, 10 to 13 with the server of this phone.

1. Settings, group *AdGuard DNS server*. *Expected:* "Connected: …" at Devices and "Enabled: … of …" at Blocklists, as on the website's server settings; a switch at Blocklists, Security, Parental control, User rules and Access settings that stands as on the website.
2. Tap the **words** of a row with a switch. *Expected:* its page opens, nothing is switched. Back: the row is where it was.
3. Tap the switch of Security. *Expected:* it goes off at once; "Switched off: Security" with **Undo**, above the tab bar. The website (reload) shows it off. **Undo**: on again there too.
4. Switch Security off, open the Security page, switch it on there, go back **at once**. *Expected:* the switch in Settings is on, and no old message comes back.
5. User rules: add two rules and a comment, switch one rule off, go back. *Expected:* "Enabled: 1 of 2" (the website counts the comment too).
6. User rules: switch the **page** off, add `||adguard-dns.io^`, go back and switch User rules on in Settings. *Expected:* "Cut DNS Hub off from AdGuard?"; **Cancel** leaves it off. Delete the rule.
7. Switch Blocklists, Security, Parental control and User rules off. *Expected:* below the group "Nothing is filtered on this server …"; on Home, that server's card says "Protection is on, but nothing is filtered". Switch them on again.
8. Flight mode on, open Settings. *Expected:* no error, every row can be opened; tapping a switch says that there is no connection. Flight mode off, come back: right again.
9. Largest font, sideways, dark. *Expected:* everything can be read, switches and arrows are there. TalkBack: row and switch are two stops, and the switch says its page's name.
10. The server of **this phone**: switch the four pages off, go to Home. *Expected:* the big line and the card say that this phone isn't protected and nothing is filtered; **Settings** on the card leads to the switches. *Please check:* does a page with adverts show them now? Switch the pages on again.
11. This phone's server: Home → switch its protection off, then on. *Expected:* no question (no rule against AdGuard).
12. Protection of this phone's server off; User rules → add `||adguard-dns.io^`, **Continue anyway**; Home → protection on. *Expected:* "Cut DNS Hub off from AdGuard?"; **Cancel**, delete the rule, protection on.
13. A device on the second server, where Access disallows `0.0.0.0/0`: its page → **Use on this phone**. *Expected:* "Continue with this server?"; **Cancel**, and Android's Private DNS hasn't changed. Take the entry out again.

## Z. AdGuard: website categories (added 2026-12-27, Slice 8b.1)

You need the AdGuard account signed in with **e-mail and password** and a second server that this phone doesn't use (Settings → Server → create one, configure it). Do 1 to 9 there, 10 to 12 with the server of this phone.

1. Settings → Parental control. *Expected:* **Block websites by category** says how many categories are blocked and ends in an arrow. Tap it: a search and 25 switches, in the website's order.
2. With Parental control off: "This setting isn’t applied …" with **Enable**, as on Services. The switches can be changed all the same.
3. Switch **News media** on. *Expected:* it moves at once; the website (reload) shows it on and no other category changed. Back: the number went up by one.
4. Search "vpn", then "zzz". *Expected:* "Anonymizers, VPN, proxies"; then "nothing found".
5. Parental control off, switch **Software** on. *Expected:* no question, for it sleeps. Now **Enable**: "Cut DNS Hub off from AdGuard?" with the reason first; **Cancel** leaves Parental control off. The same question from Services, Pause schedule, the Parental control page and its switch in Settings.
6. Parental control on, Software off, then on again. *Expected:* the same question; **Cancel** leaves it off.
7. User rules → add `@@||adguard-dns.io^`; Software on. *Expected:* no question. Remove the rule and switch Software off again.
8. Services: tap the chip **AI**, then **Streaming** too. *Expected:* only services of these two; the search looks among them; the chips scroll sideways and survive turning the phone. Tap both again: all services.
9. Flight mode on, pull down on the categories. *Expected:* a message about the connection, never "0 categories". Largest font, sideways, dark, TalkBack: each row is one switch with the category's name.
10. This phone's server: block **News media**, Parental control on, wait 15 seconds, open a news site, then Logs → that request. *Expected:* "Blocked", "Reason: News media" and the row **Do not block this category**; a tap opens the categories at News media. Switch it off there; after 15 seconds the site opens.
11. *Only if you know the way back:* Software on, **Continue anyway**. *Expected:* after about 10 seconds the app can't reach AdGuard any more. **What does Android say?** (Wi-Fi without internet? A switch to mobile data?) Way back: Home → big switch off, Software off, big switch on. Please write down what you saw: nobody has seen this yet.
12. An account signed in with an **API key**: *Expected:* the row Block websites by category opens the website and says why; no chips on Services; switching Parental control on asks nothing.

## AA. AdGuard: Check a domain (added 2026-12-27, Slice 8b.3)

You need the AdGuard account signed in with **e-mail and password**. Use the server of this phone; nothing here can cut it off.

1. Settings → User rules. *Expected:* below "Rules added: …" the row **Check a domain** with an arrow. If you have a custom blocklist, or rules on another server, the note says that they count too.
2. Tap it. *Expected:* this phone's device is chosen already ("… · This phone"), the button waits for a name.
3. Type `doubleclick.net`, tap the magnifier on the **keyboard**. *Expected:* the keyboard goes away; "Domain is blocked", the list's name, the rule; below it **Blocklists**.
4. Tap **Blocklists**, then Back. *Expected:* you are on the check again, the name is still there, the old answer is gone. Back again: User rules. Open the check once more: the field is empty.
5. Paste a whole address from the browser, such as `https://www.wikipedia.org/wiki/DNS`. *Expected:* the answer is for `www.wikipedia.org`: "Domain is processed. Nothing on this server blocks it for this device."
6. Type `a b`. *Expected:* "Invalid domain name" at the field; it goes with the next letter.
7. User rules: block `example.org`, wait 20 seconds, check it. *Expected:* "User rule" and the rule; the row leads to User rules. Delete the rule.
8. Block a service (such as TikTok) and a category (News media) on a server with Parental control on, wait 20 seconds, check `tiktok.com` and `cnn.com`. *Expected:* "TikTok" and "News media" as reasons; the second row opens the categories at News media. Undo both.
9. The device's page → Protection off, wait 20 seconds, check `doubleclick.net`. *Expected:* "Protection is off … for this device" with the device's name as the way there. On again. The same with this server's switch on Home: the row says **Home**. Tap it, then Back: you are on the check again.
10. Access settings: disallow the **domain** `example.org`, wait 20 seconds, check `example.org`. *Expected:* after about 4 seconds "Domain is refused", with the way to Access settings. Remove the entry.
11. Flight mode on, check something. *Expected:* a message about the connection at once, the name stays. Flight mode off.
12. Largest font, then the phone sideways: tap **Check**. *Expected:* the page moves to the answer by itself. Dark. TalkBack: the answer is read out when it comes; the row, the clear button and the device have names.
13. Choose another device in the list. *Expected:* the old answer goes. With only one device the list has one entry.
14. An account signed in with an **API key**: the row says that this is only possible on the website, and opens it.

## AB. AdGuard: custom blocklists (added 2026-12-28, Slice 8b.2)

You need a sign-in with e-mail and password, and the address of a small list (at most 100 rules on a free plan), for example `https://adguardteam.github.io/HostlistsRegistry/assets/filter_6.txt` (18 rules). Use a server this phone doesn't use, except for 5.

1. Private DNS off (Home), then the page of the device this phone uses. *Expected:* "Chosen for this phone, but not switched on. The switch is on Home." and **Open Home**; Back returns to the page. Switched on: "This phone uses this device." The same on the NextDNS page with its profile.
2. Settings → Blocklists. *Expected:* AdGuard's lists, then "Custom blocklists" with "Rules: 0 of 100" and **Add custom blocklist**. A tap on a list opens its details, the switch only switches.
3. **Add custom blocklist**: type a name and `https://example.com/`, **Next**. *Expected:* the beginning of a web page, "Unsupported file type", **Add** is grey. **Back**: the fields are as they were. Change the last letter of the small list's address: "Can’t access the blocklist. …" at the address.
4. The right address, **Next**, **Add**. *Expected:* a message, the list below the others, switched off, for a moment "Processing…", then its rules; "Rules: 18 of 100".
5. Switch it on. *Expected:* "Switch on your own blocklist?" with "Keep AdGuard’s address open" ticked. **Switch on**: the list goes on, and User rules has `@@||adguard-dns.io^`. Off and on again: no question any more.
6. User rules: delete `@@||adguard-dns.io^`. *Expected:* "Give up AdGuard’s exception?". Cancel. Settings, the switch of User rules off: the same question.
7. Add a list with more rules than are left (`…/filter_35.txt`, 92). *Expected:* it says why it does nothing, above the lists "Rule limit reached. Disabled lists: …". Switch every other page of the server off and only this list on: Settings and Home say that the server filters nothing.
8. A tap on your list → **Edit**, another name; **Source** opens the browser; **Remove**. *Expected:* each does what it says; removing asks.
9. **Update all**, then once more. *Expected:* "Updates will be applied shortly…", then "You can update blocklists again in 1 hour".
10. Open the "Add" dialog, fill it in with a login, turn the phone. *Expected:* everything is still there. Leave the page and come back: nothing is left of it.
11. *Manage blocklists* → the "i" beside a list. *Expected:* its details with Homepage and Source.
12. Logs → a request blocked by one of AdGuard's lists. *Expected:* **Report blocking issue** opens AdGuard's form in the browser, filled in. Don't send it. A request blocked by your own list doesn't have the row.
13. Largest font, dark, sideways with the keyboard open in the "Add" dialog. *Expected:* everything can be reached by scrolling. TalkBack: row and switch are two stops, both with the list's name.
14. An account signed in with an **API key**: the lists are there and can be switched; "Add custom blocklist" opens the website; no "Update all", no Edit, no Remove.

## AC. AdGuard: Server actions (added 2026-12-29, Slice 8b.4a)

You need a sign-in with e-mail and password. Create a server for this (Settings → Server → Create server, "Test"), choose it, and give it two user rules, one Access entry and Parental control with a blocked service. This phone doesn't use it, so nothing here can cut it off, except in 9.

1. Settings → the last row of "AdGuard DNS server": **Server actions**. *Expected:* a page with Export, Import and Reset settings, "Server: Test"; Back leads to Settings.
2. **Export settings**. *Expected:* Android's "Save as" with "Test settings.json"; then "Settings saved to the file".
3. **Import settings**, choose that file. *Expected:* for a moment a small circle on the row, then "Import settings?" with the file's date and "The server Test has these settings already."; **Import** is grey. Cancel.
4. User rules: delete one rule. Import the file again. *Expected:* "User rules: 2 instead of 1", nothing else. **Import**: "Settings imported…" with **Undo**; the rule is back on the User rules page.
5. Back on Server actions. *Expected:* a fourth row **Undo import**. Tap it: "The change was undone", the row goes, the rule is gone again.
6. **Reset settings**. *Expected:* "Reset settings?" with what goes (rules, blocked services, entries). **Reset**: "Settings reset…"; the pages are empty, Blocklists has AdGuard DNS filter, the server keeps its name. **Undo reset**: everything is back.
7. Reset again, then add a user rule by hand, then **Undo reset**. *Expected:* "Nothing was undone: the server’s settings were changed since."; your new rule stays.
8. Choose a photo and a text file with rules as "settings file". *Expected:* "This isn’t a file with AdGuard DNS settings, or it is damaged." No question.
9. A text file `test.json` with `{"user_rules":["||adguard-dns.io^"]}`: import it into the test server. *Expected:* one line, "User rules: 1 instead of …", and Protection isn't mentioned (it stays on). **Import**: "Cut DNS Hub off from AdGuard?". Cancel, Cancel.
10. Turn the phone while a question is open. *Expected:* it stays, with the same text. Flight mode on, **Reset settings**: a message about the connection, no question.
11. Import a file that was exported on AdGuard's website, and on the website one that was exported here. *Expected:* both work.
12. Largest font, dark, TalkBack: each row is one stop with its name and description; in the questions everything can be reached by scrolling.
13. An account signed in with an **API key**: the row says that this is only possible on the website, and opens the server's page there.
14. Delete the server "Test".

## AD. AdGuard: clear and remove (added 2026-12-29, Slice 8b.4b)

You need a sign-in with e-mail and password. **Nothing here can be undone**, so create a server "Test" with two devices, choose it (Settings → Server), and use one of the devices for a few minutes, or let a browser use its DNS-over-HTTPS address.

1. Settings → Server actions. *Expected:* two groups, "Settings" and "Logs, statistics, and devices"; the three lower rows are red.
2. **Clear logs**. *Expected:* "All logs for the server Test will be deleted…". Cancel: nothing happens. Again, **Clear**: a circle for about 2 seconds, "Logs were deleted"; the Logs tab is empty, Stats still has its numbers.
3. **Clear statistics**. *Expected:* the question says that the current hour stays. Afterwards Stats shows only this hour's requests.
4. A device's page, at the bottom. *Expected:* Clear logs and Clear statistics above Remove device; the question names the device; the other device's requests stay in Logs.
5. Logs tab → the Filters button, last row. *Expected:* "Clear logs – Of the server Test, whatever is filtered". Choose "All servers" above: now it says "Of the whole account". Go back without clearing.
6. Settings → AdGuard DNS account. *Expected:* both rows under "Actions" (until 2026-12-30: under "Logs and statistics"); their questions speak of all servers and devices.
7. Server actions → **Remove all devices**. *Expected:* both names, "stay online, but without any filtering". If this phone uses one of them, a red sentence says so first. **Remove**: "All devices were removed"; the Devices page is empty; the devices of your other server are all there.
8. Remove all devices once more. *Expected:* "No device uses it.", no question.
9. Flight mode on, Clear logs → **Clear**. *Expected:* the message about the connection stands in the question, which stays; flight mode off, **Clear** again works.
10. Turn the phone with a question open. *Expected:* it stays. Largest font, dark, TalkBack: each row is one stop.
11. An account signed in with an **API key**: on the account page *Clear logs* works, *Clear statistics* opens the website; a device's page has one row that leads to the website; the Logs tab says "Of the whole account".
12. Delete the server "Test".

## AE. AdGuard: what the account keeps (added 2026-12-30, Slice C6.1)

You need a sign-in with e-mail and password. **A shorter retention deletes for good**, for all servers and devices: use an account whose log you can lose.

1. Settings → AdGuard DNS account. *Expected:* "Logs and statistics" with *Log DNS requests*, two retentions, *Time zone*, *Receive stats reports by email*, as on the website (Settings → Account there).
2. Switch **Log DNS requests** off. *Expected:* no question; the switch stays off. Wait half a minute, open a few sites. Logs: "“Log DNS requests” is off, so new requests don’t appear here", above the old ones. Stats and Home: "… nothing new is counted. What you see is from before."
3. Stats → **Change**. *Expected:* the account page. Back: Stats again, not Settings. The same from Logs and from Home. Switch it on there; back in Stats the line is gone.
4. **Log retention** → Last 7 days → Save. *Expected:* "Reduce log retention period?" with date and time. Cancel: still "Last 90 days". Again, **Reduce**: "Last 7 days"; Logs → Filters → Period offers nothing longer than 7 days.
5. Log retention → Last 90 days. *Expected:* no question.
6. Set the log retention to 7 days again, then Stats → Last 90 days → tap the number of requests. *Expected:* Logs says that the log goes back less far than this period. **Change**, Back, Back: you are in Stats again.
7. Log retention → **None**. *Expected:* the question says that the whole log goes. Afterwards Logs says why it is empty; Stats goes on counting.
8. Statistics retention → Last 24 hours, with Stats on "Last 30 days". *Expected:* a question; then Stats and Home show "Last 24 hours" and offer nothing longer.
9. Change the retention on the website to 90 days while the app's page still says "Last hour"; in the app choose "Last 24 hours". *Expected:* the app asks: it would delete 89 days.
10. **Time zone**. *Expected:* your phone's own on top; "new york" finds America/New_York; a tap saves at once; Back leads to the account page.
11. Parental control → Pause schedule → **Time zone**. *Expected:* the same page; Back leads to the pause schedule. A pause that covers "now" only in one of two time zones: blocked and open follow the choice after some seconds.
12. "Software" blocked, a pause running now, this phone on that server: choose a time zone in which the pause isn’t now. *Expected:* a question that names the pause and the category. Cancel.
13. Choose a time zone or a shorter retention and go back at once, before anything else appears; open the account page again. *Expected:* no question, nothing changed. Flight mode on, tap a switch. *Expected:* it goes back, with a message about the connection. Turn the phone with the list of retentions and with a question open: both stay.
14. Largest font, dark, TalkBack: each row is one stop; the switches say on or off.
15. An account signed in with an **API key**: one row that opens the website; Stats, Home and Logs offer all periods.
16. Put back what you want to keep: log on, both retentions, your time zone.

## AF. Movement, and changing accounts (added 2026-12-31, Slice F1)

You need two accounts, better three, one of them with NextDNS. Checks 1 to 5 are about how it **feels**: only a real phone shows that.

1. Settings tab, one very fast swipe to the end. *Expected:* the page stretches a little and eases back within about half a second. It doesn't jump, and the last card keeps its place when the tab bar has gone. The same on Logs, Stats, Home with an AdGuard account, and swiping back to the top.
2. Pull a list slowly beyond its end and let go; touch it again while it goes back. *Expected:* it follows the finger, eases back, and stays under the finger when caught.
3. Scroll to the end of a tab and then a little up. *Expected:* the tab bar comes back over the empty room below the last row; nothing jumps.
4. Settings → Appearance → **Reduce animations**. *Expected:* tabs, pages, the tab bar and dialogs change at once; the shield on Home stands still; the end of a list is a hard stop; loading signs stand still. Scrolling itself is as smooth as before.
5. Open and close a sign-in with it (Change Account → Add account → NextDNS → Next). *Expected:* on Android 14 or newer without sliding. Older: Android's own sliding stays, that is known. Switch it off again: everything moves, without a restart.
6. Android's settings → Accessibility → "Remove animations", with the app's own switch off. *Expected:* the same as 4; the shield stands still too.
7. Home with a NextDNS account. *Expected:* a row "NextDNS", your e-mail and an arrow. The arrow opens the list; the account in use has a tick. Choose an AdGuard account: Home shows its part, "AdGuard DNS" with an arrow beside it. The switch and "Server" are as before: the phone's DNS doesn't change.
8. The arrow beside "AdGuard DNS", back to NextDNS. Then Settings → NextDNS Settings: the arrow beside the title. Choose the other NextDNS account: the page stays and shows its e-mail and profiles. Choose an AdGuard account: Settings.
9. Choose a signed-out account from the arrow. *Expected:* its sign-in opens. Go back: Home has a row with an arrow, so you can change to another one.
10. With only one account: no arrow anywhere, no "Order" on Change Account.
11. Settings → Change Account → Order: A to Z, then Z to A. *Expected:* the list above and the list behind the arrow follow; accounts with an API key come last both times.
12. **Custom**: drag an account by its handle. *Expected:* it follows the finger at once, the others make room. With many accounts, hold it at the edge: the list scrolls. Back, close the app, open it: the order is kept.
13. Add an account. *Expected:* at the bottom of the custom order.
14. TalkBack on the custom order: each row says "1 of 3" and offers "Move up" / "Move down" (actions menu). On Home the arrow is "Change Account". Largest font and dark: nothing is cut off.

## AG. AdGuard: the log as a file (added 2026-12-31, Slice C6.2)

You need a sign-in with e-mail and password, and an app that opens ZIP files (Android's *Files* does).

1. Settings → AdGuard DNS account → **Export logs**. *Expected:* the choice between CSV and JSON, and a line about the time zone with the name of yours. **Save**: Android's "Save as" with `dns_query_logs.zip`.
2. Save it in Downloads. *Expected:* the row says "Saving the log…", then "Log saved to the file". Open the ZIP: one file, the newest request first; its times are those of the time zone named before.
3. The same with JSON, and choose the file from check 2 to replace it. *Expected:* the ZIP now holds a `.json` file.
4. "Save as", then Back without saving. *Expected:* nothing, no message, no file.
5. Flight mode on, export and choose the file from check 3 to replace it. *Expected:* a message about the connection; **the older file still opens**. With a new name instead: no empty file stays behind.
6. Export four or five times in a row. *Expected:* at some point "Too many requests"; the file chosen then is as it was, or gone if it was new.
7. Save to Google Drive or another place that isn't on the phone, if you have one. *Expected:* the same as in check 2.
8. With "Save as" open, turn the phone, then save. *Expected:* it saves, in the format you chose.
9. Developer options → "Don’t keep activities" on, then checks 1 and 2 again; switch it off afterwards. *Expected:* Settings opens on its first page (known); once you open the account page again, it saves. Tell me if it doesn’t: this can’t be seen here.
10. Start an export and go to another tab or account at once. *Expected:* the file is complete; the message stands on the page of the account it belongs to.
11. Log retention "None" (only with a log you can lose): the dialog says that the file will be empty.
12. An account with an **API key**: the row opens the website. Largest font, dark, TalkBack: the choice says which one is selected.

## AH. AdGuard: linked IPv4 address and DDNS (added 2027-01-01, Slice C6c)

You need a sign-in with e-mail and password and one device to spare. Checks 1 to 6 at home on Wi-Fi, without a VPN. With a TV, a console or a second phone you can do 4 and 5, **which nobody has seen yet**.

1. Settings → Devices → a spare device → **Linked IPv4 address** (last row of "Plain DNS server addresses"). *Expected:* "Nothing is linked. This connection has the address …", your home's address (compare with a "what is my IP" website).
2. **Link …**. *Expected:* no question; "Linked to …", and the card says that it is the address of this connection. AdGuard's website shows the same address on the device's page.
3. Back, twice. *Expected:* the device's page, then the list.
4. On the TV, console or second phone set the DNS servers by hand to the two addresses of the page (a phone: Wi-Fi → the network → IP settings → Static; Private DNS off). Open a few sites. *Expected:* after 15 seconds Logs shows them on this device, and what your server blocks is blocked.
5. **Unlink IP address** → confirm, wait a minute, open two sites on the TV that you haven't visited today. *Nobody knows the result:* please write down whether they open, and whether ads are back. Afterwards set the TV's DNS back.
6. Link again, then open the same page of a **second** device → **Link …**. *Expected:* a question that names the first device. **Cancel**: nothing changes. Again, **Link anyway**: the first device's page now says "Nothing is linked".
7. Wi-Fi off, mobile data on, pull down. *Expected:* another address. **Link …**: the question says that this phone isn't on Wi-Fi. **Cancel**.
8. Back on Wi-Fi with a VPN on: the question speaks of the VPN, or the card says that AdGuard doesn't link this address.
9. Tap **Link …**, and while the question is open switch from Wi-Fi to mobile data; then **Link anyway**. *Expected:* asked again, about mobile data.
10. Device's page → "Use a password" on, "Deny other protocols" on → Linked IPv4 address. *Expected:* a warning at the top, and a question before linking. Switch both off afterwards.
11. *Optional, with a DDNS name (many routers offer one):* **Configure DDNS**, the name, **Save**. *Expected:* the name with "Updated … ago". **Fetch IP address**: the time is new. A wrong name: "AdGuard can't use this name…" in the dialog. **Remove DDNS**: the address stays linked.
12. **Copy the link that updates the address**, paste it into a note. *Expected:* Android 13 and newer shows dots instead of the link after copying. Delete the note: the link is a secret.
13. A device of the type *Smart TV*, *Game console* or *Router* → **Set up this device** → **Linked IPv4 address**. *Expected:* the page opens; Back leads to the device's page.
14. An account with an **API key**: the row opens the website. Flight mode: a message, nothing changes. Largest font, dark, TalkBack.

## AI. Colours, VPN, start, and the profile for Apple devices (added 2027-01-01, W3, W6, W7, D3a)

Checks 1 to 5 need only the phone and take five minutes. **Do them first: the start of the app itself has changed.**

1. Close the app completely (swipe it away), open it. *Expected:* it opens as fast as before or faster, straight to Home. Once more with flight mode on.
2. Look at Home for a minute with Private DNS on. *Expected:* the shield turns twice, then stands still; the uptime goes on second by second without skipping. Press the home button, wait two minutes, come back: the uptime is right at once.
3. Settings → Appearance. *Expected:* "DNS Hub colors: Blue for NextDNS, green for AdGuard DNS" (Android 12 and newer). Chosen: with a NextDNS account in use everything is blue, with an AdGuard account green, and it changes at once when you choose the other account with the arrow on Home. Light, dark and OLED. With "System colors" nothing changes with the account.
4. Turn on any VPN while Home is open. *Expected:* within a second a card "A VPN is on" above the switch; with AdGuard the card below no longer says "protected". **VPN settings** opens Android's page. Turn the VPN off: the card goes. The same with a NextDNS account or another provider.
5. Toggle Private DNS with the Quick Settings tile, with the app closed, and after restarting the phone. *Expected:* as before.
6. Settings → Devices → a device of the type *iPhone or iPad* → Set up this device → **Profile for Apple devices**. *Expected:* "Save the profile" opens "Save as"; the message says that it is saved.
7. **Share a link** → send it to yourself. Open it on an iPhone, iPad or Mac (in Safari). *Nobody has seen this yet:* the device offers the profile; after installing it, its requests show up in Logs.
8. Add the name of your Wi-Fi under "Wi-Fi networks without AdGuard DNS" and one site under "Domains…", share again, install. *Nobody knows the result:* in that Wi-Fi nothing is filtered; the site, **and its subdomains**, aren't in Logs. Please write down what you see.
9. Type `not a domain` under Domains: it is refused and named. Tap an entry: it can be corrected. The cross removes it.
10. A device of the type *Smart TV* → Set up this device: the row "Only for an Apple TV"; its page offers only the link. With an API key that row opens the website.
11. A device → **Remove device** (one you can lose). *Expected:* the question also says to delete the address, the profile or the app on the device itself.
12. Largest font, dark, TalkBack: on the profile's page the cross says "Remove" with the name of the entry.

## AJ. One row for both services, and the permission (added 2027-01-02, P1)

1 to 4 need an AdGuard and a NextDNS account in the app. 5 to 7 are the **first** check of Shizuku ever; take the permission away first: `adb shell pm revoke org.rafee_m.dnshub android.permission.WRITE_SECURE_SETTINGS`.

1. Settings → Change Provider. *Expected:* the first row is "NextDNS or AdGuard DNS"; no "NextDNS (Recommended)". With the phone on an account it is selected and says whose.
2. Tap it → the AdGuard account. *Expected:* Devices opens by itself. This phone's device → Use on this phone. Back three times: device list, accounts, Change Provider. *(After "Use on this phone" the first Back leaves the device's page.)*
3. Tap it → the NextDNS account. *Expected:* NextDNS settings opens, with Use on this phone; until you tap that, the server on Home is the old one.
4. Settings → Change Account → choose an account. *Expected:* as before, it only switches, and Back leads to Settings.
5. Activation → Shizuku, with Shizuku running. *Expected:* it asks, a bar moves, done. In a computer's terminal `adb shell ps -A | grep dnshub` shows no `…:service` afterwards.
6. Again with Shizuku stopped: "Shizuku is not running", **Retry** after starting it.
7. Again, turning the phone while Shizuku asks. *Expected:* never stuck.
8. Activation → ADB Shell. *Expected:* the page names USB debugging first; after the command it goes on by itself. Largest font: everything can be scrolled to.

## AK. Wi-Fi rules, notification, and the last gaps to AdGuard's website (added 2027-01-02, P2 and W)

1 to 5 need Settings → Wi-Fi rules with the name of your Wi-Fi, allowed all the time, and Private DNS on. In that Wi-Fi Home then says "Blocker Disabled"; **every check asks the same: is Private DNS on again afterwards?**

1. In your Wi-Fi, paused: switch **Location off** (quick settings). *Expected:* within seconds Private DNS is on again; the notification says that Location is needed. Switch Location on: paused again, without opening the app.
2. Paused: take the location permission away (Android's settings → Apps → DNS Hub). Open DNS Hub. *Expected:* Private DNS is on.
3. Location permission "Only while using the app", in your Wi-Fi, paused (open the app once); restart the phone. *Expected:* Private DNS is on.
4. Paused; install the next CI build over this one (same key) and **don't open it**. *Expected:* the notification comes back by itself. Leave the Wi-Fi: Private DNS is on.
5. In Android's own settings set another Private DNS server, e.g. `dns.quad9.net`. Join your Wi-Fi, leave it. *Expected:* `dns.quad9.net` again, not DNS Hub's provider.
6. Settings → State notifications: on, off, on, off as fast as you can. *Expected:* no crash; the notification is where the switch is.
7. In your Wi-Fi, paused: switch Private DNS on in Home. *Expected:* it stays on; the notification says "You or another app changed Private DNS".
8. AdGuard → Devices. *Expected:* each used device with its protocol, e.g. "DNS-over-TLS"; one that was never used without (with an API key none has it).
9. A device you haven't used for a day → *Set up this device* says that no requests were recorded for a while. A device you just added says "No requests recorded from it", not that it should be set up *again*.
10. This phone's device → **Check the connection**: AdGuard's test page opens and says whether AdGuard DNS is in use. Another device: the address is shared instead. *Nobody has seen yet what the page says with a private server: please write it down.*
11. Account page: "Rate limit: Default", "About … requests a day on average" under Requests, **AdGuard account settings** opens the browser.
12. Logs → a request: below "Type" it says what each record type is. Largest font: nothing is cut off.

## Left out, and why

- 2026-11-28 "Update over an existing signed-in install: the app stays signed in": no data is carried over from older
  builds since 2026-12-01 (fresh installs only). A3 checks updating between two CI builds instead.
- 2026-12-13 "Onboarding and Change Provider list the same providers as before (no 'AdGuard DNS account' row)":
  replaced by H8, since 2026-12-15 the row shows while the phone uses an AdGuard device.
- 2026-12-13 #5 and 2026-12-15 #4 (adding a device with the plan full) are one check, G6.
- Entries whose list says "Nothing", "Nothing yet" or "Nothing new" add no check.

## After the run

Change the AdGuard password used for these checks, and delete any API key created on the AdGuard or NextDNS website.
If everything passed: open a draft pull request from the branch to `main`, and merge it (plan §0.9 G1).
