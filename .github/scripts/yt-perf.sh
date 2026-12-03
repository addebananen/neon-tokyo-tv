#!/usr/bin/env bash
# Where YouTube mode lags: opens and leaves the app, videos, a channel and the tabs on the
# emulator with the main-thread watch on (MainWatch: every stall of 50 ms or more, and where the
# main thread was stuck), and the frame stats of each step. Not a pass/fail test: numbers to read.
set -u
APK="$1"; OUT="$2"
PKG=com.neontokyo.tv
YT="$PKG/com.lumera.app.youtube.YouTubeActivity"
HOME_ACT="$PKG/com.lumera.app.launcher.NeonHomeActivity"
mkdir -p "$OUT"
LOG="$OUT/logcat.txt"
REPORT="$OUT/perf.txt"
key() { for k in "$@"; do adb shell input keyevent "$k"; sleep 0.9; done; }
from=1
mark() { from=$(($(wc -l < "$LOG") + 1)); }
wait_log() {
  local t=0
  while [ "$t" -lt "$2" ]; do
    tail -n +"$from" "$LOG" | grep -q "$1" && return 0
    sleep 2; t=$((t + 2))
  done
  echo "(no '$1' after $2 s)"; return 1
}
tap_text() {
  timeout 20 adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  adb pull /sdcard/ui.xml "$OUT/tap.xml" > /dev/null 2>&1
  local xy
  xy=$(python3 - "$1" "$OUT/tap.xml" <<'P'
import re, sys, xml.etree.ElementTree as ET
want, path = sys.argv[1], sys.argv[2]
try:
    root = ET.parse(path).getroot()
except Exception:
    sys.exit(0)
for node in root.iter('node'):
    if node.get('text') == want or node.get('content-desc') == want:
        a, b, c, d = map(int, re.findall(r'\d+', node.get('bounds')))
        print((a + c) // 2, (b + d) // 2)
        break
P
)
  if [ -n "$xy" ]; then adb shell input tap $xy; sleep 1.2; else echo "(no '$1' on screen)"; fi
}
# step <name>: frame stats since the last step, and the stalls the watch logged meanwhile
step_from=1
gfx_reset() { adb shell dumpsys gfxinfo "$PKG" reset > /dev/null 2>&1; step_from=$(($(wc -l < "$LOG") + 1)); }
step() {
  sleep 1
  {
    echo "== $1"
    adb shell dumpsys gfxinfo "$PKG" | grep -E "^(Total frames rendered|Janky frames|50th|90th|95th|99th|Number Slow UI thread|Number Slow bitmap|Number Slow issue|Number Frame deadline missed)" | sed 's/^/   /'
    tail -n +"$step_from" "$LOG" | grep "NeonLag" | grep -E "slow main|stuck|took" | sed 's/^[^:]*: /   /' | cut -c1-900
  } >> "$REPORT"
  gfx_reset
}
open_timed() { # <name> <am extras...>: how long the TV took to show YouTube
  local name=$1; shift
  local t
  t=$(adb shell am start -W -n "$YT" --ez watch_main true "$@" 2>/dev/null | tr -d '\r' | grep -E "TotalTime|WaitTime" | tr '\n' ' ')
  echo "== $name: $t" >> "$REPORT"
}

adb install -r -g "$APK" > "$OUT/install.txt" 2>&1 || { cat "$OUT/install.txt"; exit 1; }
adb logcat -c
adb logcat -v time > "$LOG" 2>&1 &
LOGCAT=$!
adb shell settings put system screen_off_timeout 1800000
: > "$REPORT"

# Neon Home first, as on the TV, so leaving YouTube lands on it
adb shell am start -n "$HOME_ACT" > /dev/null 2>&1
sleep 25
gfx_reset
mark
open_timed "open YouTube (first time)"
wait_log "feed rows=[1-9]" 120
sleep 6
step "open YouTube, home feed loads"

for round in 1 2 3; do
  key KEYCODE_DPAD_RIGHT
  sleep 1.5
  gfx_reset
  key KEYCODE_DPAD_CENTER
  sleep 4
  step "into a video ($round)"
  key KEYCODE_BACK
  sleep 4
  step "out of the video ($round)"
done

key KEYCODE_DPAD_CENTER; sleep 6
gfx_reset
tap_text "Kanal"; sleep 7
step "into a channel"
key KEYCODE_BACK; sleep 4
step "out of the channel"
key KEYCODE_BACK; sleep 4
step "out of the video"

for r in 1 2; do
  adb shell input tap 71 532; sleep 4
  step "to the music tab ($r)"
  adb shell input tap 71 340; sleep 4
  step "to the home tab ($r)"
done
key KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN; sleep 2
step "scroll the feed"

# Leaving with Back lands on Neon Home: the shared main thread must not stall as it comes back
# (focus on the feed, not the menu: Back in the menu only closes it)
key KEYCODE_DPAD_UP KEYCODE_DPAD_UP KEYCODE_DPAD_UP; sleep 1.5
gfx_reset
adb shell input keyevent KEYCODE_BACK; sleep 1.5
adb shell dumpsys activity activities 2>/dev/null | grep -E "ResumedActivity" | head -2 | sed 's/^ */   /' >> "$REPORT"
sleep 6
step "leave YouTube with Back (to Neon Home)"

open_timed "open YouTube again (app warm)"
sleep 6
step "open again, feed shown"
adb shell input keyevent KEYCODE_HOME; sleep 6
step "leave with Home"
open_timed "back to YouTube from the background"
sleep 5
step "back from the background"

kill "$LOGCAT" 2>/dev/null
grep "NeonLag" "$LOG" > "$OUT/lag-log.txt" || true
rm -f "$OUT/tap.xml"
echo "perf done"; cat "$REPORT"
