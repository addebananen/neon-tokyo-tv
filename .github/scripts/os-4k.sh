#!/usr/bin/env bash
# Neon Tokyo OS 4K pass: the OS app on an emulator set to the SK3's UI, 3840x2160 at density 640
# (the same 960x540 dp as a 1080p Google TV at 320). Screenshots of Home (NeonGlass, Deep Blue),
# the film app and YouTube at full 4K, plus gfxinfo, to find anything blurry, cut off or misplaced.
set -u
APK="$1"
OUT="$2"
PKG=com.neontokyo.os
mkdir -p "$OUT"
: > "$OUT/FAILURES.txt"
step=0
fail() { echo "FAIL: $*" | tee -a "$OUT/FAILURES.txt"; }
shot() {
  step=$((step + 1))
  local name; name=$(printf "%02d-%s" "$step" "$1")
  adb exec-out screencap -p > "$OUT/$name.png"
  timeout 20 adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 && adb pull /sdcard/ui.xml "$OUT/$name.xml" >/dev/null 2>&1
  echo "step $name"
}
key() { for k in "$@"; do adb shell input keyevent "$k"; sleep 0.8; done; }

adb install -r -g "$APK" > "$OUT/install.txt" 2>&1 || { fail "install: $(cat "$OUT/install.txt")"; exit 1; }
# The emulator runs with a 3840x2160 skin; the SK3 UI density on top (Neon Tokyo OS module sets 640)
adb shell wm size reset
adb shell wm size 3840x2160
adb shell wm density 640
sleep 3
adb shell wm size > "$OUT/display.txt"; adb shell wm density >> "$OUT/display.txt"
adb shell cmd overlay lookup android android:integer/config_maxUiWidth > "$OUT/maxuiwidth.txt" 2>&1
adb shell dumpsys display > "$OUT/dumpsys-display.txt" 2>&1
cat "$OUT/display.txt"
grep -q "Override size: 3840x2160" "$OUT/display.txt" || { ! grep -q "Override size" "$OUT/display.txt" && grep -q "Physical size: 3840x2160" "$OUT/display.txt"; } || fail "the emulator is not 3840x2160: $(tr '\n' ' ' < "$OUT/display.txt")"

# Home as Neon Tokyo OS opens it: Deep Blue, NeonGlass on
adb logcat -c
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" > /dev/null 2>&1
sleep 12
shot home
adb shell dumpsys gfxinfo "$PKG" reset > /dev/null 2>&1
key DPAD_DOWN DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT
sleep 1.5
shot home-row
sleep 1.2
adb logcat -d -s NeonGlassPanes:D | tail -n 3 > "$OUT/panes-home-row.txt"
key DPAD_DOWN
sleep 1.5
shot home-today
key DPAD_UP DPAD_UP DPAD_UP
sleep 1.5
shot home-top
adb shell dumpsys gfxinfo "$PKG" > "$OUT/gfx-home.txt"
adb logcat -d -s NeonGlass:* PlaneSurface:* > "$OUT/neonglass.txt" 2>&1
grep -q "NeonGlass running" "$OUT/neonglass.txt" || fail "NeonGlass did not start in the OS app"
grep -q "showing" "$OUT/neonglass.txt" || fail "the Deep Blue film never showed"
# Decoder manager: the report of what the box decodes, written at the OS app's start
adb logcat -d -s NeonDecoders:* NeonMode:* > "$OUT/decoders-log.txt" 2>&1
grep -q "NeonDecoders: video/hevc" "$OUT/decoders-log.txt" && grep -q "NeonDecoders: hdmi owner:" "$OUT/decoders-log.txt" || fail "no decoder report"
key BACK; sleep 2

# The film app (first start: profiles)
adb shell am start -n "$PKG/com.lumera.app.MainActivity" > /dev/null 2>&1
sleep 10
shot film-start
key DPAD_CENTER; sleep 4
shot film-next
key BACK BACK; sleep 2

# YouTube
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" > /dev/null 2>&1
sleep 12
shot youtube
key DPAD_DOWN DPAD_RIGHT; sleep 1.5
shot youtube-focus
adb shell dumpsys gfxinfo "$PKG" > "$OUT/gfx-all.txt"
grep -E "Total frames|Janky|percentile" "$OUT/gfx-all.txt" | head -8

if adb logcat -d | grep -q "FATAL EXCEPTION"; then
  adb logcat -d | grep -A20 "FATAL EXCEPTION" | head -40 > "$OUT/crash.txt"
  fail "the OS app crashed: $(head -3 "$OUT/crash.txt" | tr '\n' ' ')"
fi
adb shell wm density reset
[ -s "$OUT/FAILURES.txt" ] && exit 1 || exit 0
