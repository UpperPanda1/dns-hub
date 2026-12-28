# Running DNS Hub on Android inside a cloud session

First done 2026-12-28 [run]. Until then the docs said "no KVM, so no emulator". An emulator can also compute every instruction itself ("software emulation"): slow, but it is real Android running the real release
APK. It needs no build (CI attaches signed APKs), no phone and no new library, and nothing of it goes into the repository.

**Measured** (4 cores, 15 GB memory, Android 11): download 4 GB; start 5 to 6 minutes; installing about 2 minutes; the app's first start 9 s, a tap 1 to 8 s. So it shows whether something **works** and how it **looks**, never whether it is fast.

## What it can and can't show

| Yes | No, that takes a phone |
|---|---|
| Start, crashes, R8 faults, first run, sign-in with the real API, Keystore/Tink | Whether names really resolve through AdGuard: Android asks over port 853, which this sandbox can't reach |
| Every screen with real data: dark, 200 % font, sideways, Back | TalkBack as people use it, a manufacturer's own Android, speed, battery |
| **Private DNS writes** (read back with `settings get global private_dns_mode`) | What Android does when a server refuses it, or when its address is gone |
| Instrumented tests (`app/src/androidTest`), which the gate only compiles: all 49 ran on 2026-12-28, in about 8 minutes | Shizuku: not tried; ADB grants the same permission |

## Recipe

Everything goes into the session's scratchpad (`$S`), never into the repository or the build's SDK. Start long steps in the background.

```bash
S=<scratchpad>/emu; mkdir -p $S/sdk $S/avd/t.avd $S/apk; cp -r ~/android-sdk/licenses $S/sdk/
~/android-sdk/cmdline-tools/latest/bin/sdkmanager --sdk_root=$S/sdk "emulator" "platform-tools" "system-images;android-30;default;x86_64"
```

`$S/avd/t.ini` holds two lines, `path=$S/avd/t.avd` and `target=android-30` (paths written out). `$S/avd/t.avd/config.ini`:

```text
abi.type=x86_64
hw.cpu.arch=x86_64
hw.cpu.ncore=4
hw.ramSize=3072
hw.lcd.width=720
hw.lcd.height=1280
hw.lcd.density=280
hw.gpu.enabled=yes
hw.gpu.mode=swiftshader_indirect
disk.dataPartition.size=2G
image.sysdir.1=system-images/android-30/default/x86_64/
tag.id=default
```

The start needs `ANDROID_I_WANT_MY_TCG=yes`; without it the emulator refuses to run without KVM (its own message names the variable):

```bash
ANDROID_I_WANT_MY_TCG=yes ANDROID_SDK_ROOT=$S/sdk ANDROID_AVD_HOME=$S/avd $S/sdk/emulator/emulator -avd t -accel off \
  -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -writable-system -no-metrics
```

1. Wait until `adb shell getprop sys.boot_completed` says `1`. "System UI isn't responding" is only the slowness: tap **Wait**; `settings put global hide_error_dialogs 1` keeps further ones away.
2. **Network:** `adb shell settings put global http_proxy 10.0.2.2:<port of $HTTPS_PROXY>`. The proxy signs with its own certificate (`/root/.ccr/README.md`), so this throwaway Android has to trust it: `adb root`, mount a `tmpfs` over
   `/system/etc/security/cacerts`, copy the old files and `/root/.ccr/agent-proxy-ca.crt` into it under the name `<openssl x509 -subject_hash_old>.0`, mode 644, `chcon u:object_r:system_file:s0`. The app stays as it is.
3. **APK:** `gh api repos/UpperPanda1/dns-hub/actions/artifacts/<id>/zip > a.zip` from the CI run of the tip. `adb install`, wait for "Success", **then** start it: a start while Android still installs ends in "currently frozen", which isn't the app's fault.
4. **Permission** as a user grants it by ADB: `adb shell pm grant org.rafee_m.dnshub android.permission.WRITE_SECURE_SETTINGS`.
5. **Look and tap:** `adb exec-out screencap -p > x.png`; `adb exec-out uiautomator dump /dev/tty` lists every text with its place, which is also what TalkBack gets; `adb shell input tap x y`; `adb logcat -d -b crash` after each step.
   Sideways: `settings put system accelerometer_rotation 0`, `user_rotation 1`. Dark: `cmd uimode night yes`. Large font: `settings put system font_scale 2.0`.
6. **At the end** log out **in the app** (it ends the sign-in at AdGuard), then stop the emulator. Credentials: CLAUDE.md §14, D18; screenshots of a signed-in app aren't committed.

**Instrumented tests:** `./gradlew assembleFossDebug assembleFossDebugAndroidTest`, install both APKs, then `adb shell am instrument -w -r org.rafee_m.dnshub.debug.test/androidx.test.runner.AndroidJUnitRunner > log` in the background; `STATUS_CODE: 0` is a passed test, `-2` a failed one. One class: `-e class <full name>`.

**An APK of your own:** use the **release** build, not the debug one (that is several times slower here, and loses typed characters): `apksigner sign --ks ~/.android/debug.keystore --ks-pass pass:android --out x.apk app/build/outputs/apk/foss/release/<name>.apk`. And before every tap wait until its text is on screen.

A restart of the emulated phone loses step 2's certificate: do it again.
