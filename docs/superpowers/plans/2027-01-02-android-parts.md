# P2: the parts that only run on Android — Implementation Plan

> **For agentic workers:** superpowers:executing-plans, inline (CLAUDE.md §3). Tests first (CLAUDE.md §10). One commit per task.

> **Status: read and planned 2027-01-02, nothing built.** Waits for the owner's yes (handoff §3, P2).

**Goal:** Wi-Fi rules, the notification's service, the tile and the shortcut never leave Private DNS off without the user knowing, and never crash the app.

**Architecture:** no new component and no new library. The decisions stay in the pure functions that have tests already (`deriveRuntimeServicePlan`, `WifiRuleEngine`, `WifiRulesRepository`); the service and the controller only carry them out.

**How it was read:** every way in and out of `DnsRuntimeService`, `RuntimeServiceController`, `BootReceiver`, `ToggleReceiver`, `ShortcutToggleActivity`, `AdnsTileService` and `data/wifi/`, compared with Android's documentation and the source of Android 14. **No test or emulator run has reproduced the faults yet**; the failing test of each task does that first.

## Facts

| # | Fault | What the user sees | Evidence |
|---|---|---|---|
| **B1** | **Bringing Private DNS back needs Location.** `recoveryRequired` asks for `canUseWifiRules`, which the callers set to "permission **and** Location switched on", and for `wifiReasonAllowed` | In a chosen Wi-Fi Private DNS is paused. Location is switched off, or its permission taken away, and the app is opened (every start calls `sync`): the service ends. Leaving the Wi-Fi then brings nothing back: **Private DNS stays off everywhere** until Location is on and the app is opened. The same after a reboot without "Allow all the time" | src `RuntimeMonitoringModels.kt` `deriveRuntimeServicePlan`, `RuntimeServiceController.sync`, `DnsRuntimeService.canUseLocationRuntime` |
| **B2** | **After an update of the app nothing starts again.** Android ends the services of an updated app and doesn't bring them back; only `BOOT_COMPLETED` is listened to | The notification is gone and Wi-Fi rules don't run until the app is opened. Updated in a chosen Wi-Fi: **Private DNS stays off** after leaving it | AOSP 14: `ACTION_PACKAGE_REMOVED` with "replacing" → `forceStopPackageLocked` → `bringDownDisabledPackageServicesLocked`; manifest. Android allows the start from `ACTION_MY_PACKAGE_REPLACED` [developer.android.com, "Restrictions on starting a foreground service from the background"] |
| **B3** | **A rule brings back another server than the one it took away.** The service overwrites the remembered hostname with the one chosen in DNS Hub, each time Private DNS changes, so also right after the rule's own change | Somebody set `dns.example` in Android's settings; after the chosen Wi-Fi the phone uses DNS Hub's provider | src `DnsRuntimeService.startCollectors` → `updateRestoreHostname(state.selectedHostname)`; the repository only asks whether the target is a hostname. The right case (the provider was changed meanwhile) has a test |
| **B4** | **Stopping the service before it has started crashes the app.** `sync` calls `stopService` at once; `onStartCommand` ends without `startForeground` when the plan has changed meanwhile | "DNS Hub keeps stopping", when something is switched on and off quickly. Narrow: some tens of milliseconds, more on a slow phone | AOSP 14 `ActiveServices.bringDownServiceLocked`: `if (r.fgRequired)` → `SERVICE_FOREGROUND_CRASH_MSG` |
| **B5** | **The notification's button can't open the app** when the permission is gone: a receiver behind a notification may not start an activity (Android 12 and newer) | A tap does nothing, and the notification goes | [developer.android.com, Android 12, "Notification trampoline restrictions"]; src `ToggleReceiver.openActivation` |
| **B6** | `TileService.requestListeningState` does nothing for a tile that isn't an "active tile", and ours isn't | Nothing: dead code. The tile reads the state each time the panel opens | [Android reference, `TileService`] |
| B7 | The text "Private DNS was changed outside DNS Hub" also appears after a tap on DNS Hub's **own** switch in a chosen Wi-Fi | A false sentence | src `WifiRuleEngine` (`RelinquishOwnership`), `strings.xml` |

**Checked, and sound:** rules match whole names, never parts; the identity waits 1.5 s before it believes that the Wi-Fi is gone; each change is written down before it is made, so a killed process finds its way (`Applying`, `Restoring`); a VPN doesn't hide the Wi-Fi; the shortcut toggles once per tap and no other app can; the receiver stays alive until the write is done; nothing asks again and again.

**Can't be told by reading (phone):** whether Android restarts the service with its type *location* after it was ended for memory; what Xiaomi, Oppo or Samsung do to it overnight.

**Not here:** the tile works on the locked phone without unlocking, so anyone holding it can switch the filter off. Belongs to the app lock (L). Names and texts of tile and notification: D1, except B7.

## Rules

- **To bring Private DNS back, only the permission to write it is needed.** Location is needed to know a network's name, never to restore.
- **If the app can't see any more where it is, protection comes back**, at once. The other way round nobody would notice. (*Owner:* say so if it should rather wait until the Wi-Fi is left.)
- What is restored is what was there, unless the user chose another provider in DNS Hub meanwhile.

## Tasks

- [ ] **Task 1: B1.** `RuntimeServicePlanTest` first: a pending suspension recovers without location, and from a boot where location isn't allowed; not without the permission to write; not while the rules themselves run. `deriveRuntimeServicePlan`: `recoveryRequired = hasPendingWifiSuspension && canRunRuntimeMonitor && WifiRules !in activeReasons`. `foregroundServiceType`: *location* only for the rules, never for a recovery. The test `control only mode cannot run requested or recovery work` stays. Mutation: ask for location again → a test fails.
- [ ] **Task 2: B2.** `BootReceiver` listens to `MY_PACKAGE_REPLACED` too, with the same way as after a boot; which actions count is a small function with a test. `ManifestExportContractTest` still holds: no new component. CLAUDE.md §11: both actions are protected, only the system can send them.
- [ ] **Task 3: B3.** `WifiRulesRepository.updateRestoreHostname(previous, selected)` changes the target only when it was `previous`; the service hands over both when the choice changes, not each time Private DNS does. Tests: a foreign hostname stays; the provider changed meanwhile is followed; the rule's own change changes nothing.
- [ ] **Task 4: B4.** `onStartCommand` always calls `startForeground` first and ends afterwards if there is nothing to do. `sync` stops only a service that runs; one that is just starting looks at the plan itself. The order is a small function with a test. When type *location* is refused but the notification is wanted, it goes on without the rules instead of ending.
- [ ] **Task 5: B5, B6, B7.** A short message ("Activation required") instead of the activity that Android refuses; the dead call goes; the sentence says "Private DNS was changed while this rule was active".
- [ ] **Gate** once at the end (CLAUDE.md §6), mutation checks in one copy, docs, a section in `docs/phone-test.md`: each fault as the user would meet it, with the steps of the table above.

**Size:** small, about 150 lines of code without tests.
