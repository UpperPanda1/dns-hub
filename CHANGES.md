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

## 2026-11-23 — Repository start: docs, licence and notice

**What.** The first commit of DNS Hub:
- **Docs:** `CLAUDE.md` (working rules, the gate, coding and testing practices), `PROJECT.md` (ADNS's architecture,
  file map, how features work, roadmap), `docs/API.md` (NextDNS and AdGuard DNS APIs), `BUILDING.md`, `RELEASE.md`,
  `handoff.md`, this file, `docs/doc-audit-2026-11-23.md`, and the bootstrap plan.
- **Licence:** `LICENSE` = GPL-3.0. `NOTICE` = ADNS's MIT notice (its code will be imported) plus a note on NextDNS's
  bundled strings.

No app code yet: plan Task 1 imports ADNS `v2.1.9` (`76b100a`) once, without its history.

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
