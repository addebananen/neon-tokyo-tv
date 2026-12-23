#!/usr/bin/env python3
"""Neon Tokyo's change to SmartTube's LoungeService: a name of our own for the screen that phones
see under Cast and in "Link with TV code" ("Neon Tokyo" on the OS box instead of "device (app)").
Run by tools/sync-smarttube.sh after each copy; does nothing when the change is already there."""
import sys
from pathlib import Path

root = Path(sys.argv[1] if len(sys.argv) > 1 else "third_party/smarttube")
p = root / "youtubeapi/src/main/java/com/liskovsoft/youtubeapi/lounge/LoungeService.java"
raw = p.read_bytes().decode("utf-8")
crlf = "\r\n" in raw
s = raw.replace("\r\n", "\n")
if "sScreenName" in s:
    sys.exit(0)
old = """    private void initConstants() {
        if (mScreenName == null) {"""
new = """    /**
     * Neon Tokyo: the name phones show for this screen ("Neon Tokyo" on the OS box) instead of
     * "device (app label)". Set before the first pairing code or listening session.
     */
    private static volatile String sScreenName;

    public static void setScreenName(String name) {
        sScreenName = name;
        if (sInstance != null && name != null) {
            sInstance.mScreenName = name;
        }
    }

    private void initConstants() {
        if (mScreenName == null && sScreenName != null) {
            mScreenName = sScreenName;
        }

        if (mScreenName == null) {"""
if old not in s:
    sys.exit("LoungeService changed upstream: the screen-name change no longer fits")
s = s.replace(old, new, 1)
p.write_bytes((s.replace("\n", "\r\n") if crlf else s).encode("utf-8"))
