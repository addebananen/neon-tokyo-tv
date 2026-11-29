#!/usr/bin/env python3
"""SmartTube's engine is written against OkHttp 3 (response.body(), HttpUrl.parse()...). Neon Tokyo
ships OkHttp 4, which keeps those calls working but marks them deprecated at error level for Kotlin.
This lets the engine's Kotlin files use them: it adds DEPRECATION_ERROR to each file's suppressions."""
import pathlib, re, sys

root = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else "third_party/smarttube")
for f in root.rglob("*.kt"):
    s = f.read_text(encoding="utf-8")
    if "DEPRECATION_ERROR" in s:
        continue
    m = re.search(r'@file:Suppress\(([^)]*)\)', s)
    if m:
        s = s[:m.start(1)] + m.group(1).rstrip() + ', "DEPRECATION_ERROR"' + s[m.end(1):]
    else:
        s = '@file:Suppress("DEPRECATION_ERROR")\n' + s
    f.write_text(s, encoding="utf-8")
