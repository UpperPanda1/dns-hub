# DNS Hub

**Manage your NextDNS account from Android, natively, and switch Android's Private DNS with one tap.**
AdGuard DNS and several accounts are next (see the [roadmap](PROJECT.md#8-roadmap)).

> **Status:** early development, version 0.1.0. The app is a fresh start from ADNS; nothing has been released yet.
> *DNS Hub* is a working name.

## What it does today

- **Private DNS switch** (no VPN): one tap, Quick Settings tile, Wi-Fi rules, state notification; providers such as
  AdGuard, Cloudflare, Google, Quad9, NextDNS or your own hostname. Needs a one-time grant through Shizuku or ADB.
- **NextDNS, natively**: every profile setting, block and allow lists, analytics, logs and setup guides through the
  NextDNS API, with no web page inside the app. Sign in with e-mail and password (used once, to create an API key)
  or paste an API key.
- **Private**: no analytics, no crash reporting, no tracking. The `foss` build (F-Droid) talks only to your DNS
  provider and NextDNS.

## Planned

Several isolated accounts, **AdGuard DNS** through its official API, app lock, and our own design touches on top of
the existing Material 3 interface.

## Build it yourself

See [BUILDING.md](BUILDING.md). In short: JDK 21, Android SDK platform 36.1, then

```bash
./gradlew assembleFossDebug
```

## Credits

DNS Hub is based on **[ADNS](https://github.com/eyalm2000/adns)** by **Eyal Meirom** (version 2.1.9, MIT licence):
its interface, Private DNS engine and NextDNS integration are the foundation of this app. ADNS's licence notice is
kept in [NOTICE](NOTICE). The setting texts shown for NextDNS come from NextDNS's own dashboard translations, as
bundled by ADNS.

NextDNS and AdGuard are trademarks of their owners. DNS Hub is not affiliated with either.

## Licence

[GPL-3.0](LICENSE). Code taken from ADNS stays available under its MIT licence ([NOTICE](NOTICE)).
