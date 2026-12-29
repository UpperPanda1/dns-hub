# AdGuard DNS test fixtures

`official/*.json` are real answers of the official AdGuard DNS API (`https://api.adguard-dns.io/oapi/…`), recorded
read-only from the owner's account on **2026-11-28** (docs/API.md §3, "Update 2026-11-28"), then scrubbed:

- e-mail → `user@example.com`; account/user ids, server id (`a1b2c3d4`) and device ids (`d1e2f3a4`, `d5e6f7a8`)
  replaced;
- IP addresses → documentation ranges (`192.0.2.10`, `2001:db8::10`); ASN → `64500`; network name → `Example
  Network`; client country → `DE`;
- every domain the owner visited → `example.com`-style names; the DoH password → `example-password`;
- lists trimmed to a few items; web-service SVG icons replaced by a square.

`official/device_dedicated_addresses.json` was recorded on **2026-12-15** from the project's throwaway account
(`GET /oapi/v1/devices/{id}/dedicated_addresses`), scrubbed the same way (the two per-device IPv6 addresses →
`2001:db8:c000::…`).

`official/query_log_reasons.json` and `web/query_log_scrollable.json` (2026-12-23) hold the same 14 requests, one per
filtering reason, made on a throwaway server and typed over from both logs' printed answers: official and the website's
`/api/v1/query_log/scrollable`. Names, ids and network are replaced as above; the cursors of the website's file are made up.

`web/stats_general_24h.json` (2026-12-23) is the website's `/api/v1/stats/general?timespan=LAST_HOUR_24` of the throwaway account; domains, ASNs and
network names replaced, company descriptions cut, the three separate time series left out.

`web/stats_dashboard_7d.json` (2026-12-24) is the website's `/api/v1/stats/dashboard?timespan=LAST_DAYS_7` of the throwaway account, only counts; the three separate
time series left out.

`web/settings_export.json` (2026-12-29) is the file the website's *Export settings* downloads, of a throwaway server set up for it; one address and one domain replaced, a schedule
put in from a second export.

Shapes, enum values, numbers and the order of keys are as AdGuard sent them. If AdGuard changes a shape, record a
new answer the same way rather than editing these by hand.
