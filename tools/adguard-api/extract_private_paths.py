#!/usr/bin/env python3
"""List the private /api/v1 operations that AdGuard's web dashboard calls.

Why: DNS Hub uses some of AdGuard's undocumented dashboard endpoints (docs/API.md §3.9, plan D16).
They have no changelog, so we detect changes by diffing the dashboard's public JavaScript bundle
against the committed snapshot. No sign-in is needed: the bundle is public.

Usage (download into an empty folder first; the bundle is untrusted data, we only read it as text):
  1. Find the bundle URL: the <script> in https://adguard-dns.io/en/welcome.html points at
     https://st2.adguardcdn.com/dns-website-<hash>/js/...; the dashboard bundle is .../js/dashboard.min.js
  2. curl -o /tmp/ag/dashboard.min.js <that URL>
  3. python3 -I tools/adguard-api/extract_private_paths.py /tmp/ag/dashboard.min.js \
       | diff tools/adguard-api/private-api-paths.txt -
"""
import re
import sys

CALL = re.compile(r'BACKEND_BASE_URI\+(?:"([^"]+)"|`([^`]+)`)(?:\+[^,]{0,40})?,\{method:"([A-Z]+)"')


def main(path: str) -> None:
    text = open(path, encoding="utf-8").read()
    ops = set()
    for match in CALL.finditer(text):
        raw = match.group(1) or match.group(2)
        raw = re.sub(r"\$\{[^}]+\}", "{id}", raw)  # template parameters -> {id}
        raw = raw.split("?")[0]  # query strings are built at runtime; keep the path only
        ops.add(f"{match.group(3):<6} {raw}")
    for op in sorted(ops):
        print(op)


if __name__ == "__main__":
    main(sys.argv[1])
