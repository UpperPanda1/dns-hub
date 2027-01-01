# W1: a used-up month — Implementation Plan

> **Status: Home built 2027-01-01** (owner: "fix the monthly request limit on Home first"). The device's page and *Check a domain* are next, Task 2.

**Goal:** once the month's DNS requests are used up, Home doesn't say "protected"; the user learns it before and after, and when it starts again.

## Facts

| # | Fact | Evidence |
|---|---|---|
| F1 | Above the limit "User rules do not apply to new requests, the service is working like a regular DNS server with no filtering" | the website's own text (`account_subscription_requests_desc_exceeded`); **not tried**, it takes 300,000 requests |
| F2 | The website calls it exceeded from 100 %, so at `used == limit` already | bundle `8793a4e9…`, `percent >= 100` |
| F3 | It starts again on the first of next month, on every plan | bundle: `add(1,"month").startOf("month")`; the counter did so on 2027-01-01, about midnight UTC (`docs/API.md` §3.3) |
| F4 | **No limit is `-1`** (Enterprise); our mapper makes `0` of it | bundle, private call; the official one not seen. So 0 means "no limit" here, never "used up" |
| F5 | The official `account/limits` tells it, with an API key too, and Home reads it already | src |

## Rules

- **Used up comes before every switch:** switching something on wouldn't help, so no button offers it. Only what comes before AdGuard's filtering (another provider, Private DNS off, an unknown device, a device that wants a password) is said first.
- **Not known is no promise:** without the limit the phone "uses the device", it isn't "protected". Used up stays said when a later read fails, as with a switch that is off.
- The warning begins at 90 %. That is our own number; AdGuard has none.

## Tasks

- [x] **Task 1: Home.** `domain/adguard/AdGuardRequestLimit.kt`; `adGuardPhoneStatus`, `adGuardServerProtection`; `AdGuardHomeUiState.month`, read by the ViewModel; status card, server cards, the line under "Requests".
- [ ] **Task 2: the device's page and *Check a domain*.** `AdGuardDeviceUiState.isProtected` and `adGuardDomainVerdict` don't know the limit; both need `account/limits`, one more request each.

Left as it is: the account page shows "Not in your plan" for requests without a limit (F4); only an Enterprise account would see it.
