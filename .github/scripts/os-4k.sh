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
quick() { for k in "$@"; do adb shell input keyevent "$k"; sleep 0.45; done; }
screen_has() { timeout 20 adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml 2>/dev/null | grep -q "$1"; }
wait_for() { local i; for i in $(seq 1 "$2"); do screen_has "$1" && return 0; sleep 1; done; return 1; }
# hold_keys <code> <seconds>: a key held down like a thumb on the remote (HoldKey.java injects
# the down, the repeats and the up; `input keyevent` can only tap)
hold_keys() {
  if ! adb shell ls /data/local/tmp/holdkey.dex >/dev/null 2>&1; then
    local sdk="${ANDROID_HOME:-$ANDROID_SDK_ROOT}" build tools
    build=$(mktemp -d)
    tools=$(ls -d "$sdk"/build-tools/* | sort -V | tail -1)
    javac -nowarn --release 8 -cp "$sdk/platforms/android-30/android.jar" -d "$build" "$(dirname "$0")/HoldKey.java" &&
      "$tools/d8" --min-api 30 --lib "$sdk/platforms/android-30/android.jar" --output "$build" "$build/HoldKey.class" &&
      adb push "$build/classes.dex" /data/local/tmp/holdkey.dex >/dev/null || return 1
  fi
  adb shell CLASSPATH=/data/local/tmp/holdkey.dex app_process /system/bin HoldKey "$1" "$(awk -v s="$2" 'BEGIN { printf "%d", s * 1000 }')" > /dev/null 2>&1
}
# record <name> <seconds>: a clip of the screen at 1080p while the following steps run
record() { adb shell screenrecord --time-limit "$2" --size 1920x1080 --bit-rate 10000000 "/sdcard/$1.mp4" > /dev/null 2>&1 & REC=$!; sleep 1; }
record_end() { adb shell pkill -INT screenrecord > /dev/null 2>&1; sleep 1; wait "$REC" 2>/dev/null; adb pull "/sdcard/$1.mp4" "$OUT/$1.mp4" > /dev/null 2>&1 || fail "no clip $1"; }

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
sleep 2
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


# YouTube
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" > /dev/null 2>&1
sleep 12
shot youtube
key DPAD_DOWN DPAD_RIGHT; sleep 1.5
shot youtube-focus
adb shell dumpsys gfxinfo "$PKG" > "$OUT/gfx-all.txt"
grep -E "Total frames|Janky|percentile" "$OUT/gfx-all.txt" | head -8

# --- Motion (the new Apple-style movement of the OS app), recorded at 1080p -----------------
# The same 960x540 dp layout as 4K at a quarter of the pixels, so the emulator's software GPU
# can keep up and the clips show the motion rather than the emulator's lag. Animations on.
adb shell wm size 1920x1080
adb shell wm density 320
adb shell settings put global animator_duration_scale 1
adb shell settings put global transition_animation_scale 1
adb shell settings put global window_animation_scale 1
adb shell am force-stop "$PKG"
sleep 2

# The app switcher: the newest card shrinks out of the whole screen, cards glide, Up throws one
# away, holding Up throws them all away (made-up apps: the preview never closes real ones)
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" > /dev/null 2>&1
sleep 15
record switcher 30
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es switcher "com.android.settings,com.android.deskclock,com.android.contacts,com.neontokyo.os" > /dev/null 2>&1
sleep 3
quick DPAD_LEFT DPAD_LEFT DPAD_RIGHT
sleep 1
key DPAD_UP
sleep 1.5
hold_keys 19 1.4
sleep 2
record_end switcher
screen_has 'text="Close app"' && fail "holding Up did not close every app in the switcher"
key BACK; sleep 1

# The film app: a profile first (first start), then posters in focus and a film opened
adb shell am start -n "$PKG/com.lumera.app.MainActivity" > /dev/null 2>&1
sleep 10
shot film-start
if screen_has "Create First Profile"; then
  key DPAD_CENTER
  wait_for "call you" 15
  sleep 3
  # The keyboard may still be coming up: type until the name is in the field
  for i in 1 2 3; do
    adb shell input text "Adrian"; sleep 2
    screen_has 'text="Adrian"' && break
    sleep 2
  done
  shot film-name
  key ENTER; sleep 2
  screen_has "Enter Name" && { key ENTER; sleep 2; }
  key DPAD_CENTER; sleep 2   # avatar
  key DPAD_CENTER; sleep 4   # theme
fi
key DPAD_CENTER
wait_for "Continue\\|Popular\\|Trending\\|Top" 60 || fail "the film app never showed catalog rows"
sleep 8
shot film-home
adb shell dumpsys gfxinfo "$PKG" reset > /dev/null 2>&1
record film-focus 30
key DPAD_DOWN
quick DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT
sleep 2.5
quick DPAD_DOWN DPAD_LEFT
sleep 1.5
key DPAD_CENTER
sleep 4
key BACK
sleep 2
record_end film-focus
adb shell dumpsys gfxinfo "$PKG" > "$OUT/gfx-film-motion.txt"
shot film-after
adb shell input keyevent DPAD_RIGHT; sleep 0.18
adb exec-out screencap -p > "$OUT/film-tilt.png"
key HOME; sleep 2

# YouTube: cards in focus, a tab change out of depth, and a video shrinking into the corner
# while you browse (Back), then growing back (Up from the top of the page)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" > /dev/null 2>&1
sleep 12
record yt-motion 150
key DPAD_DOWN
quick DPAD_RIGHT DPAD_RIGHT
sleep 1.5
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es video dQw4w9WgXcQ > /dev/null 2>&1
sleep 16
for i in 1 2 3; do
  screen_has "Hoppsan" || break
  echo "YouTube did not answer, try $i"
  key DPAD_CENTER; sleep 16
done
shot yt-playing
key BACK
sleep 2.5
shot yt-mini
quick DPAD_RIGHT DPAD_DOWN DPAD_RIGHT
sleep 2
shot yt-mini-browse
key DPAD_UP DPAD_UP DPAD_UP DPAD_UP
sleep 3
shot yt-grown
record_end yt-motion
adb shell settings put global animator_duration_scale 0


if adb logcat -d | grep -q "FATAL EXCEPTION"; then
  adb logcat -d | grep -A20 "FATAL EXCEPTION" | head -40 > "$OUT/crash.txt"
  fail "the OS app crashed: $(head -3 "$OUT/crash.txt" | tr '\n' ' ')"
fi
adb shell wm density reset
[ -s "$OUT/FAILURES.txt" ] && exit 1 || exit 0
