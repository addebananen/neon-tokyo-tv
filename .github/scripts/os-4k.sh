#!/usr/bin/env bash
# Neon Tokyo OS 4K pass: the OS app on an emulator set to the SK3's UI, 3840x2160 at density 640
# (the same 960x540 dp as a 1080p Google TV at 320). Screenshots of Home (NeonGlass, Deep Blue),
# the film app and YouTube at full 4K, plus gfxinfo, to find anything blurry, cut off or misplaced.
set -u
APK="$1"
OUT="$2"
. "$(dirname "$0")/os-clock.sh"
PKG=${NT_PKG:-com.neontokyo.os}
# The Google TV app wearing the OS (NeonOs.lite): no NeonGlass GLES, no relit tide, no decoder
# report (SK3 only), so those checks are the box's alone
LITE=""; [ "$PKG" = com.neontokyo.tv ] && LITE=1
# Which part of the pass this runner takes (the workflow runs the parts side by side on runners of
# their own, so the whole pass takes as long as its longest part): all, or a, b, c
PART="${3:-all}"
# (a letter may be in pieces, b1, b2, b3, each on a runner of its own: "b" runs them all in one go)
want() { [ "$PART" = all ] || [ "${PART%%[0-9]*}" = "$1" ]; }
piece() { [ "$PART" = all ] || [ "$PART" = "$1" ] || [ "$PART" = "${1%%[0-9]*}" ]; }
mkdir -p "$OUT"
: > "$OUT/FAILURES.txt"
step=0
# (each part numbers its shots from its own place, so the parts' shots sort together)
case "$PART" in a2) step=30 ;; a3) step=18 ;; b|b1) step=50 ;; b2) step=62 ;; c|c1) step=100 ;; c2) step=128 ;; esac
fail() { echo "FAIL: $*" | tee -a "$OUT/FAILURES.txt"; }
# (ui_dump, the look at the screen: os-dump.sh)
. "$(dirname "$0")/os-dump.sh"
shot() {
  step=$((step + 1))
  local name w; name=$(printf "%02d-%s" "$step" "$1")
  # (never a shot of the system's "isn't responding" dialog: the watcher answers it with Wait, and
  # the shot waits for it to go, then for the screen under it to be drawn again)
  # (SHOT_NOW=1: something that stays only seconds, a banner, is shot at once)
  if [ -z "${SHOT_NOW:-}" ]; then
    for w in $(seq 1 12); do adb shell dumpsys window windows 2>/dev/null | grep -q "Application Not Responding" || break; sleep 2; done
    [ "$w" -gt 1 ] && sleep 3
  fi
  adb exec-out screencap -p > "$OUT/$name.png"
  # (the dialog can come up in the moment between the look and the picture: round 55 still caught
  # it in three shots, so a shot it came up in is taken once more once it has gone)
  if [ -z "${SHOT_NOW:-}" ] && adb shell dumpsys window windows 2>/dev/null | grep -q "Application Not Responding"; then
    for w in $(seq 1 12); do sleep 2; adb shell dumpsys window windows 2>/dev/null | grep -q "Application Not Responding" || break; done
    sleep 3
    adb exec-out screencap -p > "$OUT/$name.png"
    echo "$(date +%T) $name taken again: the isn't responding dialog came up as it was taken" >> "$OUT/retaken.txt"
  fi
  # (the last dump is taken away first: uiautomator says nothing went wrong when it can't get the
  # screen still, and the shot before's words were kept as this one's; run 51381611851's 86 held
  # the pairing sheet's words under a shot of Home)
  adb shell rm -f /sdcard/ui.xml >/dev/null 2>&1
  ui_dump /sdcard/ui.xml >/dev/null 2>&1 && adb pull /sdcard/ui.xml "$OUT/$name.xml" >/dev/null 2>&1
  echo "step $name"
}
# reshoot <name> <words> <seconds>: the shot just taken again, once, when its screen doesn't have
# the words yet (the 4K emulator's RenderThread can lag a sheet seconds behind the app saying it
# was drawn: run 51381611851's game options shot caught Home alone, mid "isn't responding")
reshoot() {
  local f; f=$(printf "%02d-%s" "$step" "$1")
  grep -qE "$2" "$OUT/$f.xml" 2>/dev/null && return 0
  echo "::warning::$1 had no \"$2\" on screen; once more in $3 s"
  sleep "$3"; step=$((step - 1)); shot "$1"
}
# No key while the system's "isn't responding" dialog is up: the watcher answers it with Wait
# within seconds, and a key sent meanwhile goes to the dialog (run 51230352976: a mood picked with
# OK pressed its Close app instead, and the room's page died with the app)
anr_up() { timeout 10 adb shell dumpsys window windows 2>/dev/null | grep -q "Application Not Responding"; }
key() { for k in "$@"; do
  if anr_up; then
    for _ in $(seq 1 12); do sleep 2; anr_up || break; done
    sleep 3
  fi
  adb shell input keyevent "$k"; sleep 0.8; done; }
# Waits until the glass has drawn a frame it began after the panes last moved (the emulator's
# software GL takes 10-20 s a frame at 4K: rounds 37 and 38 shot the Games tab under the Home
# tab's panes, drawn long after the tab had changed; the box's own GPU draws one in ms). Only a
# change in how many panes there are counts as a move: a focused card's glide nudges them a pixel)
glass_caught_up() {
  local i
  for i in $(seq 1 "${1:-45}"); do
    adb logcat -d -s NeonGlassPanes:D NeonGlassDraw:D | awk '
      function t(s,  a) { split(s, a, ":"); return a[1] * 3600 + a[2] * 60 + a[3] }
      /NeonGlassPanes/ { if ($8 != n) { n = $8; p = t($2); ok = 0 } }
      /NeonGlassDraw/ { ms = 0; for (j = 1; j <= NF; j++) if ($j == "in") ms = $(j + 1); if (p > 0 && t($2) - ms / 1000.0 > p) ok = 1 }
      END { exit !(ok && p > 0) }' && return 0
    sleep 1
  done
  echo "::warning::the glass never caught up with its panes"
  return 1
}
# (a quick run of keys waits out the dialog once, before it starts: a check per key would slow it)
anr_wait() { if anr_up; then for _ in $(seq 1 12); do sleep 2; anr_up || break; done; sleep 3; fi; }
quick() { anr_wait; for k in "$@"; do adb shell input keyevent "$k"; sleep 0.45; done; }
screen_has() { ui_dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml 2>/dev/null | grep -q "$1"; }
# (a look at the screen is quick now: the seconds are three to a try, what a try used to take)
wait_for() { local end=$((SECONDS + $2 * 3)); while :; do screen_has "$1" && return 0; [ "$SECONDS" -ge "$end" ] && return 1; sleep 0.7; done; }
# hold_keys <code> <seconds>: a key held down like a thumb on the remote (HoldKey.java injects
# the down, the repeats and the up; `input keyevent` can only tap)
hold_keys() {
  anr_wait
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

# Android's own timeouts for hardware far slower than a device (ro.hw_timeout_multiplier: the
# Watchdog's minute and the 5 s a window has to take a key, times 3). This software-drawn 4K
# emulator's system was restarted three times by its Watchdog in run 507's part a, its ui thread a
# minute late drawing the isn't responding dialog. The emulator's -prop takes only qemu.* names,
# so it is set as root and Android's framework started again to read it (about half a minute)
if [ -z "$(adb shell getprop ro.hw_timeout_multiplier 2>/dev/null | tr -d '\r')" ] \
  && adb shell su 0 setprop ro.hw_timeout_multiplier 3 > /dev/null 2>&1 \
  && [ "$(adb shell getprop ro.hw_timeout_multiplier 2>/dev/null | tr -d '\r')" = 3 ]; then
  s0=$(adb shell pidof system_server 2>/dev/null | tr -d '\r')
  adb shell su 0 stop > /dev/null 2>&1; sleep 3; adb shell su 0 start > /dev/null 2>&1
  up=""
  for _ in $(seq 1 90); do
    sleep 2
    s1=$(adb shell pidof system_server 2>/dev/null | tr -d '\r')
    [ -n "$s1" ] && [ "$s1" != "$s0" ] || continue
    adb shell dumpsys activity activities 2>/dev/null | grep -qE "mResumedActivity|ResumedActivity:" && { up=1; break; }
  done
  [ -n "$up" ] || echo "::warning::Android's framework did not come back within 3 minutes after the timeout setting"
  sleep 5
fi
adb install -r -g "$APK" > "$OUT/install.txt" 2>&1 || { fail "install: $(cat "$OUT/install.txt")"; exit 1; }
# The slow software-drawn emulator now and then holds the main thread past Android's limit, and
# the "isn't responding" dialog then stayed over every shot after it (run 145); hiding error dialogs
# instead has the system kill the app (run 146: Home died in the middle of the theme picker). So a
# watcher answers the dialog with Wait, as someone at the TV would, and notes it in anr.txt
# It also notes each time the OS app's process is a new one (nothing here stops it: a new pid is
# a death, whose reason is read from the system at the end, exit-info.txt)
anr_wait_spot() { # where the dialog's Wait is: from the spot found before, else a uiautomator dump
  # (each dump unbinds the OS's own accessibility service, the overlay, while it runs: the spot is
  # looked for once a run and kept while the dialog keeps its place)
  if [ -n "${ANR_WAIT_AT:-}" ]; then echo "$ANR_WAIT_AT"; return; fi
  ui_dump /sdcard/anr.xml > /dev/null 2>&1
  local b
  b=$(adb shell cat /sdcard/anr.xml 2>/dev/null | grep -o 'text="Wait"[^>]*bounds="[^"]*"' | grep -o '\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]' | head -n 1)
  [ -n "$b" ] || return 0
  set -- $(echo "$b" | sed 's/\]\[/ /; s/[][]//g; s/,/ /g')
  echo "$((($1 + $3) / 2)) $((($2 + $4) / 2))"
}
anr_kind() { # stdin: a /data/anr record; out: draw, idle or code, for its first "main" thread
  awk '/^"main"/ && !d { m = 1; d = 1; next } m && /^$/ { exit } m && /^ *(at |native: )/ && n < 12 { print; n++ }' | awk '
    /nSyncAndDrawFrame|dequeueBuffer|eglSwapBuffers|QemuPipe|goldfish|queueBuffer|nFence|DrawFrameTask|RenderProxy|renderthread::|HardwareRenderer\.n/ { k = "draw" }
    /nativePollOnce/ && NR <= 6 && k == "" { k = "idle" }
    # (work the app itself asked of the RenderThread on its main thread, a picture read back
    # (the veil still) or copied: its own, whatever the RenderThread waits on: round 6)
    /reateHardwareBitmap|PixelCopy|toImageBitmap|nCopyLayerInto|captureToBitmap/ { c = 1 }
    END { print (c ? "code" : k == "" ? "code" : k) }'
}
anr_watch() {
  local lastpid="" p at lastsys="" s
  while sleep 3; do
    p=$(adb shell pidof "$PKG" 2>/dev/null | tr -d '\r' | awk '{print $1}')
    if [ -n "$p" ] && [ "$p" != "$lastpid" ]; then
      [ -n "$lastpid" ] && echo "$(date +%T) $lastpid -> $p" >> "$OUT/pids.txt"
      lastpid=$p
    fi
    # (and each time the emulator's own system began again: run 507's part a lost its theme walk
    # to three of them, each after its Watchdog found the system's ui thread stuck drawing)
    s=$(adb shell pidof system_server 2>/dev/null | tr -d '\r' | awk '{print $1}')
    if [ -n "$s" ] && [ "$s" != "$lastsys" ]; then
      [ -n "$lastsys" ] && echo "$(date +%T) $lastsys -> $s" >> "$OUT/system-restarts.txt"
      lastsys=$s
    fi
    adb shell dumpsys window windows 2>/dev/null | grep -q "Application Not Responding" || continue
    at=$(anr_wait_spot)
    [ -n "$at" ] || continue
    # shellcheck disable=SC2086
    adb shell input tap $at
    sleep 2
    # (a kept spot that no longer hits Wait: looked for again at the next turn)
    if [ -n "${ANR_WAIT_AT:-}" ] && adb shell dumpsys window windows 2>/dev/null | grep -q "Application Not Responding"; then
      ANR_WAIT_AT=""; continue
    fi
    ANR_WAIT_AT=$at
    # The system's own record of it (the image is a debug build, so su reads it): one ANR keeps
    # its dialog up through several answers, so each is noted with its record and whose it is,
    # and ANRs are counted by record, not by dialog (the speed critic, round 4)
    f=$(adb shell su 0 sh -c "'ls -t /data/anr/ | grep ^anr_ | head -n 1'" 2>/dev/null | tr -d '\r')
    seen=0; [ -n "$f" ] && grep -q " $f " "$OUT/anr.txt" 2>/dev/null && seen=1
    who=other
    [ -n "$f" ] && adb shell su 0 cat "/data/anr/$f" 2>/dev/null | tr -d '\r' | grep -m1 "^Subject" | grep -q "$PKG" && who=app
    # where the OS app's main thread stood: waiting on the frame's draw (the emulator's software
    # GL), idle (the system itself late), or in code of its own, the one kind that fails the run
    kind=-
    [ "$who" = app ] && kind=$(adb shell su 0 cat "/data/anr/$f" 2>/dev/null | tr -d '\r' | anr_kind)
    # (one snapshot can land in a long draw wait's last moment, or the first of the app's own
    # work after it: an ANR sorted code is looked at twice more, 1.5 s apart, from the app's own
    # thread dumps; the 7th column says how many of those saw code too, the speed critic, round 8)
    conf=-
    if [ "$kind" = code ] && [ "$seen" = 0 ]; then
      conf=0
      ap=$(adb shell pidof "$PKG" 2>/dev/null | tr -d '\r' | awk '{print $1}')
      for _ in 1 2; do
        [ -n "$ap" ] || break
        adb shell su 0 kill -3 "$ap" > /dev/null 2>&1; sleep 1.5
        t=$(adb shell su 0 sh -c "'ls -t /data/anr/ | grep ^trace_ | head -n 1'" 2>/dev/null | tr -d '\r')
        [ -n "$t" ] && [ "$(adb shell su 0 cat "/data/anr/$t" 2>/dev/null | tr -d '\r' | anr_kind)" = code ] && conf=$((conf + 1))
      done
    fi
    echo "$(date +%T) answered Wait ${f:--} $who $kind $conf" >> "$OUT/anr.txt"
    # Where the app's main thread stood when it stopped answering, for the first few records
    if [ "$seen" = 0 ] && [ "$(awk '$4 != "-" {print $4}' "$OUT/anr.txt" | sort -u | wc -l)" -le 8 ]; then
      # (the main thread, and the threads it most often waits on: hwui's RenderThread, the
      # glass's GL thread, the replay encoder; up to 45 lines each; in the system's own records
      # its ui, display and animation threads too, the ones its Watchdog looks at)
      [ -n "$f" ] && { echo "=== $(date +%T) $f"; adb shell su 0 cat "/data/anr/$f" 2>/dev/null | tr -d '\r' | awk '
        NR <= 4 || /^Subject/ { print }
        /^"/ { p = ($0 ~ /^"(main|RenderThread|NeonGlass|hwuiTask[0-9]*|replay-video|GLThread[^"]*|android[.](ui|display|anim))"/); n = 0 }
        p && n < 45 { print; n++ }'; } >> "$OUT/anr-traces.txt"
    fi
  done
}
CLOCK_OFF=1 anr_watch &
ANR_WATCH=$!
trap 'kill $ANR_WATCH ${FAULTS_PID:-} $(jobs -p) 2>/dev/null' EXIT
# The emulator runs with a 3840x2160 skin; the SK3 UI density on top (Neon Tokyo OS module sets 640)
adb shell wm size reset
adb shell wm size 3840x2160
adb shell wm density 640
sleep 3
adb shell wm size > "$OUT/display.txt"; adb shell wm density >> "$OUT/display.txt"
adb shell cmd overlay lookup android android:integer/config_maxUiWidth > "$OUT/maxuiwidth.txt" 2>&1
adb shell dumpsys display > "$OUT/dumpsys-display.txt" 2>&1
cat "$OUT/display.txt"
# Android's own timeouts on this emulator (set at the top) and the runner it runs on, for the
# run's speed
tm=$(adb shell getprop ro.hw_timeout_multiplier 2>/dev/null | tr -d '\r')
echo "Android's timeouts here: x${tm:-1} · runner: $(nproc) cores, $(lscpu 2>/dev/null | sed -n 's/^Model name: *//p' | head -n 1)" | tee "$OUT/emulator.txt"
grep -q "Override size: 3840x2160" "$OUT/display.txt" || { ! grep -q "Override size" "$OUT/display.txt" && grep -q "Physical size: 3840x2160" "$OUT/display.txt"; } || fail "the emulator is not 3840x2160: $(tr '\n' ' ' < "$OUT/display.txt")"

# The AirPlay receiver's own log at debug (a debug.* property: the product logs errors only), set
# before Home first comes up and starts the receiver, so screen-share.txt shows a request through
adb shell setprop debug.neon.airplay 2 > /dev/null 2>&1 || true
# (the glass says where its panes are only where its log tag asks for it: on the box it builds no such line)
adb shell setprop log.tag.NeonGlassPanes D > /dev/null 2>&1 || true

# Home as Neon Tokyo OS opens it: Deep Blue, NeonGlass on
adb logcat -c
. "$(dirname "$0")/os-faults.sh"
faults_follow
# A big log, so the early lines (glass, tide) are still there at the checks after many sounds and dumps
adb logcat -G 16M > /dev/null 2>&1 || true
# Deep Blue's light: the shaders compiled, the set look and the clock's looks followed
tide_checks() {
adb logcat -d -s DeepBlueTide:* > "$OUT/tide.txt" 2>&1
adb logcat -d -s NeonGlass:* | grep -iE "tide|shader|link" >> "$OUT/tide.txt" 2>&1
grep -q "tide shaders ready" "$OUT/tide.txt" || fail "the tide shaders never reported ready"
grep -q "tide shaders failed" "$OUT/tide.txt" && fail "the tide shaders did not compile: $(grep -i shader "$OUT/tide.txt" | head -3 | tr '\n' ' ')"
grep -q "look dusk (set)" "$OUT/tide.txt" || fail "Deep Blue's light never followed the set look"
grep -q "look winter -> winter\|look .* -> winter\|look winter ->" "$OUT/tide.txt" || fail "no winter by the clock"
grep -q "look newyear ->\|-> newyear" "$OUT/tide.txt" || echo "::warning::no fireworks by the clock on New Year's Eve"
return 0
}

if want a; then
# a1: Home, its panels and sheets; a2: the theme picker over Home; a3: Deep Blue through the day and the year
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" > /dev/null 2>&1
sleep 8
# (the weather and hockey cards are off on a new profile on the SK3 since 2026-12-25: turned on
# here for the Today row's shots, its sky and hockey panels; time for the row to come and the
# system bar the second start showed to go)
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es os_today all > /dev/null 2>&1
sleep 10
if piece a1; then
shot home
adb shell dumpsys gfxinfo "$PKG" reset > /dev/null 2>&1
# (the box starts with the focus on the first app, and Down from there is the widgets)
key DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT
sleep 3
shot home-row
sleep 2
adb logcat -d -s NeonGlassPanes:D | tail -n 3 > "$OUT/panes-home-row.txt"
key DPAD_DOWN
sleep 1.5
shot home-today
# Where the glass panes are once the focus has settled on the tile (does the GL pane follow its scale?)
sleep 8
shot home-today-settled
adb logcat -d -s NeonGlassPanes:D | tail -n 2 > "$OUT/panes-home-today.txt"
# The sky card's panel: the day's lights and their hours (Down from the Neon Tokyo tile lands on
# the sky card, which reaches to the tiles' edge)
s0=$(adb logcat -d -s HomeVeil:I | grep -c "still ")
key DPAD_CENTER
sleep 14
# (Home blurred out under it: round 36 shot both panels over a sharp Home, cause not known, so the
# veil's state is kept for the log)
for _ in $(seq 1 20); do adb logcat -d -s NeonHome:I | grep -q "veiled$" && break; sleep 0.5; done
# (and its first still kept, at most 20 s: run 50492835614 logged "veiled" and still shot Home
# sharp, the first blur of the pass not yet drawn on the software-drawn 4K emulator)
for _ in $(seq 1 40); do [ "$(adb logcat -d -s HomeVeil:I | grep -c "still ")" -gt "$s0" ] && break; sleep 0.5; done
sleep 2
adb logcat -d -s NeonHome:I HomeVeil:I | grep -E "sheet over|veiled|HomeVeil" | tail -n 8 > "$OUT/panel-veil-a.txt"
shot home-sky-panel
key BACK
# (the panel's window takes seconds to go on the software-drawn 4K emulator: a key sent sooner was
# lost in run 152, and the next Back left Home for the stock launcher)
sleep 7
# The hockey card's panel, with its ways to watch (Left of the sky card)
# (a bare wait, no UI dump: on the 4K emulator a dump while the panel rises once held the app past
# the five seconds Android allows, and the "isn't responding" dialog took the next keys)
key DPAD_LEFT
sleep 3
v0=$(adb logcat -d -s NeonHome:I | grep -c "veiled$")
s0=$(adb logcat -d -s HomeVeil:I | grep -c "still ")
key DPAD_CENTER
# (run 146 caught only the panel's dimmed backdrop at 7 s: its first frame on the software-drawn
# 4K emulator takes longer than that)
sleep 14
# (as the sky panel: Home veiled again and a new still of it kept before the shot; run 51352026934
# shot the hockey panel over a sharp Home, "veiled" came 27 s after the sheet opened)
for _ in $(seq 1 40); do [ "$(adb logcat -d -s NeonHome:I | grep -c "veiled$")" -gt "$v0" ] && break; sleep 0.5; done
for _ in $(seq 1 40); do [ "$(adb logcat -d -s HomeVeil:I | grep -c "still ")" -gt "$s0" ] && break; sleep 0.5; done
sleep 2
adb logcat -d -s NeonHome:I HomeVeil:I | grep -E "sheet over|veiled|HomeVeil" | tail -n 8 >> "$OUT/panel-veil-a.txt"
shot home-hockey-panel
adb logcat -d -s HockeyCrest:I | tail -n 40 > "$OUT/crests-a.txt" 2>&1
key BACK
sleep 1.5
# Home again if a lost key let Back leave it (the stock launcher stood in for Home's top in run 152)
back_home() {
  if ! adb shell dumpsys window 2>/dev/null | grep -E "mCurrentFocus|mFocusedApp" | grep -q "NeonHomeActivity"; then
    echo "$(date +%T) Home was not in front: started again" >> "$OUT/focus-walk.txt"
    adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" > /dev/null 2>&1
    sleep 10
  fi
}
back_home
# Up until the focus is in the top bar (a key lost while the panel closes left it on the tiles once)
for _ in 1 2 3 4 5 6; do
  ui_dump /sdcard/ui.xml >/dev/null 2>&1
  top=$(adb shell cat /sdcard/ui.xml 2>/dev/null | grep -o 'focused="true"[^>]*bounds="\[[0-9]*,[0-9]*\]' | head -1 | sed 's/.*,\([0-9]*\)\]$/\1/')
  echo "focus top: ${top:-none}" >> "$OUT/focus-walk.txt"
  [ -n "$top" ] && [ "$top" -lt 200 ] && break
  key DPAD_UP; sleep 1
done
sleep 1
shot home-top
adb shell dumpsys gfxinfo "$PKG" > "$OUT/gfx-home.txt"
adb logcat -d -s NeonGlass:* PlaneSurface:* > "$OUT/neonglass.txt" 2>&1
[ -n "$LITE" ] || grep -q "NeonGlass running" "$OUT/neonglass.txt" || fail "NeonGlass did not start in the OS app"
grep -q "showing" "$OUT/neonglass.txt" || fail "the Deep Blue film never showed"
# Decoder manager: the report of what the box decodes, written at the OS app's start
adb logcat -d -s NeonDecoders:* NeonMode:* > "$OUT/decoders-log.txt" 2>&1
[ -n "$LITE" ] || { grep -q "NeonDecoders: video/hevc" "$OUT/decoders-log.txt" && grep -q "NeonDecoders: hdmi owner:" "$OUT/decoders-log.txt"; } || fail "no decoder report"

# Home's menus: the profile sheet behind the N button (the focus is on it after home-top)
f_in0=$(adb logcat -d -s HomeProfiles:I | grep -c "face in focus")
key DPAD_CENTER
# The face in focus lifts over 220 ms, but the 4K emulator draws a frame only every second or two
sleep 6
# (and the sheet's window can take the focus seconds late on the 4K emulator: round 58's shot had
# the faces standing with none lifted and the blur still coming in; until a face has it, at most 20 s)
for _ in $(seq 1 40); do [ "$(adb logcat -d -s HomeProfiles:I | grep -c "face in focus")" -gt "$f_in0" ] && break; sleep 0.5; done
[ "$(adb logcat -d -s HomeProfiles:I | grep -c "face in focus")" -gt "$f_in0" ] && sleep 4 || echo "::warning::Who's watching? came up with no face in focus"
shot home-profiles
key DPAD_DOWN
# (the face's lift going takes the emulator seconds: round 21 caught the ring half gone)
sleep 8
shot home-profiles-focus
# (until the sheet says it has gone, Back again if a stalled emulator's dialog took the first:
# run 220's tide and theme shots all showed "Who's watching?")
n0=$(adb logcat -d -s HomeProfiles:I | grep -c "closed")
key BACK
for _ in $(seq 1 20); do [ "$(adb logcat -d -s HomeProfiles:I | grep -c "closed")" -gt "$n0" ] && break; sleep 0.5; done
[ "$(adb logcat -d -s HomeProfiles:I | grep -c "closed")" -gt "$n0" ] || { echo "::warning::the profiles sheet stayed after Back"; key BACK; sleep 4; }
sleep 2

fi
if piece a3; then
# Deep Blue through the day and the year: each look set by name (DeepBlueTide takes it within a second)
# (the still is drawn only while the film isn't showing: once the relit film itself covers it, as in
# run 729, its line never comes, so after the first look without one the rest wait 3 s,
# not 20 s each, and it is no warning)
tide_tries=40
no_still() { [ "$tide_tries" -lt 40 ] || echo "the $1 still never showed: the film is on the screen, relit live"; tide_tries=6; }
for look in night predawn dawn golden dusk winter sakura holiday newyear aurora moon; do
  seen0=$(adb logcat -d -s NeonHome:I | grep -c "tide still $look")
  adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tide "$look" > /dev/null 2>&1
  # Until Home says the look's still is read and drawn, at most 20 s (run 50379615568's slower
  # emulator was still reading each one at 8 s, and nine shots showed the unlit painting), then
  # the crossfade: at 4K the emulator's software GPU draws a frame every second or two
  for _ in $(seq 1 $tide_tries); do [ "$(adb logcat -d -s NeonHome:I | grep -c "tide still $look")" -gt "$seen0" ] && break; sleep 0.5; done
  [ "$(adb logcat -d -s NeonHome:I | grep -c "tide still $look")" -gt "$seen0" ] || no_still "$look"
  if [ "$look" = night ]; then sleep 8; else sleep 5; fi
  shot "tide-$look"
done
# And by the clock, waiting as above for the look's still (round 30: the New Year's shot, taken
# 7 s in, still showed the winter noon before it)
clock_shot() {
  seen0=$(adb logcat -d -s NeonHome:I | grep -c "tide still $2")
  adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tide "$1" > /dev/null 2>&1
  for _ in $(seq 1 $tide_tries); do [ "$(adb logcat -d -s NeonHome:I | grep -c "tide still $2")" -gt "$seen0" ] && break; sleep 0.5; done
  [ "$(adb logcat -d -s NeonHome:I | grep -c "tide still $2")" -gt "$seen0" ] || no_still "$2 ($1)"
  sleep 6
  shot "$3"
}
# A winter's day at noon, with its snow
clock_shot "12@350" winter tide-clock-winter-noon
# New Year's Eve by the clock: half past eleven on the year's last night takes the fireworks
clock_shot "23.5@365" newyear tide-clock-newyear
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tide clock > /dev/null 2>&1
{ [ "$PART" = a ] || [ "$PART" = a3 ]; } && [ -z "$LITE" ] && tide_checks
fi
if piece a2; then

# Themes: the picker over Home (the panel the Control Center can ask for), the card in focus
# tried on Home behind it: Deep Blue following the sun, held at golden hour, then Aurora
sleep 3
themes_n0=$(adb logcat -d -s OsThemes:I | grep -c "shown" || true)
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es panel themes > /dev/null 2>&1
sleep 6
# (waits for the picker to stand: round 38's shot came with Home hushed and nothing risen yet)
for i in $(seq 1 30); do [ "$(adb logcat -d -s OsThemes:I | grep -c "shown")" -gt "$themes_n0" ] && break; sleep 1; done
sleep 3
shot themes
# Right a press at a time until the picker says it tries $1, each press waiting for the picker
# to say what it tried before the next (run 50464032715: the system's "isn't responding" dialog
# took three presses at once; run 50471662946: presses queued behind a lagging frame came in a
# burst and walked past Aurora to the Aurora wallpaper)
theme_walk() {
  local i n0
  for i in $(seq 1 "${2:-10}"); do
    adb logcat -d -s OsThemes:I | grep "trying" | tail -n 1 | grep -qw "trying $1" && return 0
    adb shell dumpsys window windows 2>/dev/null | grep -qE "Application Not Responding|isn't responding" && { sleep 4; continue; }
    n0=$(adb logcat -d -s OsThemes:I | grep -c "trying")
    key DPAD_RIGHT
    for _ in $(seq 1 16); do [ "$(adb logcat -d -s OsThemes:I | grep -c "trying")" -gt "$n0" ] && break; sleep 0.5; done
  done
  adb logcat -d -s OsThemes:I | grep "trying" | tail -n 1 | grep -qw "trying $1" || echo "::warning::the theme picker never tried $1"
}
if [ -n "$LITE" ]; then
  # (the TV app lists Deep Blue once, as filmed, then Ice Lake and the paintings: a walk to
  # Deep Blue's lights went past the end of the row and the tabs after it all shot Films, run 2)
  theme_walk icelake 3
  sleep 6
  shot themes-golden
  theme_walk dusk 8
  sleep 7
  shot themes-aurora
else
theme_walk deepblue:golden 8
sleep 6
shot themes-golden
theme_walk deepblue:aurora 10
sleep 7
shot themes-aurora
fi
# The Glass tab: Up to the tabs, Right opens Glass, Down lands on the glass in use, Right tries Soft glass on Home
key DPAD_UP DPAD_RIGHT
sleep 4
key DPAD_DOWN DPAD_RIGHT
sleep 8
shot themes-glass
# The Icons tab: the apps' own icons, remixed into one set of colours, or neon line signs; Right tries Vivid on Home
key DPAD_UP DPAD_RIGHT
sleep 4
key DPAD_DOWN DPAD_RIGHT
sleep 7
shot themes-icons
# The Motion tab: the card in focus plays its motion on a little tile of liquid glass
key DPAD_UP DPAD_RIGHT
sleep 4
key DPAD_DOWN DPAD_RIGHT
sleep 2
shot themes-motion
# The Clock tab: each face of the quiet Home's clock drawn small on its card; Right tries Neon
key DPAD_UP DPAD_RIGHT
sleep 4
key DPAD_DOWN DPAD_RIGHT
# (the software GL's focus ring glides over seconds behind the headline: round 21 caught it mid-way)
sleep 6
shot themes-clock
# The Screensaver tab: what plays when the TV rests (Home's wallpaper, the skyline, the night drive)
key DPAD_UP DPAD_RIGHT
sleep 4
key DPAD_DOWN DPAD_RIGHT
sleep 3
shot themes-screensaver
# The Wake tab: how the TV comes on (the neon sign, the rising tide, straight to Home); Right to the tide
key DPAD_UP DPAD_RIGHT
sleep 4
key DPAD_DOWN DPAD_RIGHT
sleep 3
shot themes-wake
# off the playing sample (the slow emulator drew it frame by frame) before the tabs
key DPAD_RIGHT
sleep 2
# The Sound tab: the box's sounds in another voice (Soft, Warm, Light, Whisper, Off); Right tries Warm
key DPAD_UP DPAD_RIGHT
sleep 4
key DPAD_DOWN DPAD_RIGHT
sleep 3
shot themes-sound
# The YouTube tab: YouTube drawn small in each look (its night, the focus's light, the ambient one
# lit by the video in focus); Right to Classic
key DPAD_UP DPAD_RIGHT
sleep 4
key DPAD_DOWN DPAD_RIGHT
sleep 3
shot themes-youtube
# Right along to the ambient look, its card walking the focus along the row with the light following
quick DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT
sleep 5
shot themes-youtube-ambient
# The Films tab: the film app in each look (Deep Blue's glass in other lights); Right along to Ember
key DPAD_UP DPAD_RIGHT
sleep 4
key DPAD_DOWN
quick DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT
sleep 3
shot themes-films
# On to the last, the look that follows the day: in focus it walks through dawn, day, golden hour, dusk and night
quick DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT
sleep 5
shot themes-films-day
# The Looks tab, first of all: whole looks (wallpaper, glass, icons, motion, clock, screensaver, wake
# and sounds put on together); Left along the tabs to it, Right tries Still water on Home
key DPAD_UP
key DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT
sleep 5
key DPAD_DOWN DPAD_RIGHT
sleep 8
shot themes-looks
key BACK
sleep 3
adb logcat -d -s OsThemes:I > "$OUT/themes.txt" 2>&1
[ -n "$LITE" ] || grep -q "trying deepblue:golden" "$OUT/themes.txt" || fail "the theme picker never tried Deep Blue at golden hour"
grep -q "trying glass:" "$OUT/themes.txt" || echo "::warning::the theme picker's Glass tab never tried a glass"
grep -q "trying motion:" "$OUT/themes.txt" || echo "::warning::the theme picker's Motion tab never tried a motion"
grep -q "trying clock:" "$OUT/themes.txt" || echo "::warning::the theme picker's Clock tab never showed a face"
grep -q "trying dream:" "$OUT/themes.txt" || echo "::warning::the theme picker's Screensaver tab never showed a screensaver"
grep -q "trying icons:" "$OUT/themes.txt" || echo "::warning::the theme picker's Icons tab never tried an icon set"
grep -q "trying sound:" "$OUT/themes.txt" || echo "::warning::the theme picker's Sound tab never tried a voice"
grep -q "trying wake:" "$OUT/themes.txt" || echo "::warning::the theme picker's Wake tab never showed a wake"
grep -q "trying look:" "$OUT/themes.txt" || echo "::warning::the theme picker's Looks tab never tried a look"
grep -q "trying youtube:" "$OUT/themes.txt" || echo "::warning::the theme picker's YouTube tab never showed a look"
grep -q "trying films:" "$OUT/themes.txt" || echo "::warning::the theme picker's Films tab never showed a look"
fi
fi

if want b; then
# (on a runner of its own, this part opens Home once first, as the box does at its start)
# (and the Today cards on, as part a has them: the hook is read by a Home already running, so a
# second start; on a new profile's defaults the row was empty and the wake shots read as the
# Today row gone after a wake, rounds 58-59)
want a || { adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" > /dev/null 2>&1; sleep 10
  adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es os_today all > /dev/null 2>&1; sleep 6; }
# b1: the quiet Home, waking, the welcome, accessibility and Settings (on the SK3 parts t and u walk
# the same and more, so its full set leaves this piece out; the Google TV app has no t or u);
# b2: Games
if piece b1; then
# Home goes quiet: the rows, shelves and glass fade away over the film and a large clock comes in;
# the first key only wakes it
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es ambient now > /dev/null 2>&1
# (until Home says it went quiet, then the software-drawn glass's fade a while to catch up: round
# 27's shot caught the GL panes still whole under the clock)
for _ in $(seq 1 40); do adb logcat -d -s HomeAmbient:I | grep -q "quiet" && break; sleep 0.5; done
sleep 10
shot home-quiet
# The clock's other faces on the quiet Home (tried, not kept), then back to the one chosen
# (each waits for Home to say it shows that face: run 158's 4K Home was still busy after going
# quiet, and its neon shot caught the classic face)
for face in neon stacked centre dial; do
  # (counted, as the picker's cards in part a say each face too)
  seen=$(adb logcat -d -s QuietClock:I | grep -c "face $face")
  adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es ambient now --es clock "$face" > /dev/null 2>&1
  for _ in $(seq 1 40); do [ "$(adb logcat -d -s QuietClock:I | grep -c "face $face")" -gt "$seen" ] && break; sleep 0.5; done
  [ "$(adb logcat -d -s QuietClock:I | grep -c "face $face")" -gt "$seen" ] || echo "::warning::the quiet Home never showed the $face face"
  # (the neon tube's three blurred passes take the 4K emulator's software GPU far longer a frame
  # than the plain faces: rounds 22-30 shot the classic face still on screen 4 s after "face neon")
  if [ "$face" = neon ]; then sleep 14; else sleep 4; fi
  shot "home-quiet-$face"
done
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es ambient now --es clock chosen > /dev/null 2>&1
sleep 3
key DPAD_DOWN
sleep 4
shot home-woke
adb logcat -d -s HomeAmbient:I > "$OUT/ambient.txt" 2>&1
grep -q "quiet" "$OUT/ambient.txt" || echo "::warning::Home never went quiet"
grep -q "woke" "$OUT/ambient.txt" || echo "::warning::a key never woke the quiet Home"
# The TV wakes the way a film starts: the neon tube, "Neon Tokyo" in glass letters and a greeting,
# then the city tears open onto Home (the slow emulator plays it at about a seventh of its speed)
# (two of its moments held, as the tide's are: the 4K emulator draws this scene at a frame every
# second or more and never reached the title in round 30's 25 s; each hold ends after 12 s)
neon_held() {
  local n0 s0; n0=$(adb logcat -d -s NeonStart:I | grep -c "done held")
  s0=$(adb logcat -d -s NeonHome:I | grep -c "os intro: neon")
  adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es intro "neon@$1" > /dev/null 2>&1
  # (shot once the intro has begun, not at a fixed 7 s: run 50464032715 shot both just as it
  # began and caught Home under it)
  for _ in $(seq 1 25); do [ "$(adb logcat -d -s NeonHome:I | grep -c "os intro: neon")" -gt "$s0" ] && break; sleep 1; done
  sleep 6
  shot "$2"
  for _ in $(seq 1 30); do [ "$(adb logcat -d -s NeonStart:I | grep -c "done held")" -gt "$n0" ] && break; sleep 1; done
  sleep 2
}
# The tube lighting, then the sign lit with its greeting
neon_held 0.5 wake-intro
neon_held 1.5 wake-intro-title
intro_count() { adb logcat -d -s NeonHome:I | grep -c "$1"; }
d0=$(intro_count "os intro done")
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es intro now > /dev/null 2>&1
# The tear onto Home: at the emulator's few frames a second the whole start takes over a minute
# (counted from before it began: run 50456553880 took the held starts' "done" for this one's, shot
# the sign mid-play as Home and started the tide over it)
for i in $(seq 1 150); do [ "$(intro_count "os intro done")" -gt "$d0" ] && break; sleep 1; done
sleep 8
shot wake-intro-home
# The calm way to wake, the rising tide: the night holding with its greeting, then opening in a
# ring onto the sea (Home's rows wait under it), then Home's rows coming up as the ring goes out.
# Each moment is held; the next starts only once the one before has gone
tide_held() {
  local n0 d0
  n0=$(intro_count "os intro: tide"); d0=$(intro_count "os intro done")
  adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es intro "tide@$1" > /dev/null 2>&1
  for _ in $(seq 1 20); do [ "$(intro_count "os intro: tide")" -gt "$n0" ] && break; sleep 1; done
  sleep 4
  shot "$2"
  for _ in $(seq 1 30); do [ "$(intro_count "os intro done")" -gt "$d0" ] && break; sleep 1; done
  sleep 2
}
tide_held 0.2 wake-tide-greeting
tide_held 0.5 wake-tide
tide_held 0.75 wake-tide-late
adb logcat -d -s NeonHome:I NeonStart:I | grep -i "intro\|done\|title line\|tag line" > "$OUT/intro.txt" 2>&1
grep -q "os intro done" "$OUT/intro.txt" || echo "::warning::the wake intro never finished"
grep -q "os intro: tide" "$OUT/intro.txt" || echo "::warning::the rising tide wake never played"
# (the looks by the clock were set in part a: checked there when the parts run apart)
if [ "$PART" = all ]; then tide_checks; fi
fi

if piece b2; then
# Games (Neon Tokyo OS): the Games tab, with the owner's own controllers standing in (a DualSense
# and an 8BitDo: the emulator has none), game mode, and the ways to play that aren't on the box yet
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tab games --es games demo > /dev/null 2>&1
sleep 14
# The game played last (RetroArch stands in) on its wide card, in focus (the tab opens with the
# focus on it: run 172's extra Down had moved on to the controllers and scrolled it away)
sleep 2
glass_caught_up 50 || true
shot home-games
# (the glass's panes then and the frames it drew: run 50471662946 showed Home's panes over this tab)
adb logcat -d -s NeonGlassPanes:D NeonGlassDraw:D NeonGlass:I | tail -n 12 > "$OUT/panes-games-b.txt" 2>&1 || true
# The Play row goes on with the ways to play to get (round 36: one card, then an empty row)
key DPAD_RIGHT; sleep 3
shot home-games-play-get
key DPAD_LEFT; sleep 2
# The games and the PC from Moonlight's shortcuts (stand-ins: a game kept from it and the PC it
# plays on; the emulator's Home isn't the OS, so Android shows it no shortcuts)
# (past the street of signs: part g has its own pictures)
key DPAD_DOWN; sleep 2; key DPAD_DOWN; sleep 4
shot home-games-pc
adb logcat -d -s OsShortcuts:I | tail -n 4 > "$OUT/shortcuts.txt"
grep -q "games 1 · PCs 1 (demo)" "$OUT/shortcuts.txt" || echo "::warning::the PC row's stand-ins never came"
# The classic games one by one (RetroArch's playlists; free home-made games stand in), the
# first in focus
key DPAD_DOWN; sleep 4
shot home-games-classic
adb logcat -d -s RetroLibrary:I | grep "demo\|games" | head -n 12 > "$OUT/classic.txt"
grep -q "demo .* games" "$OUT/classic.txt" || echo "::warning::the classic games were never read"
key DPAD_DOWN; sleep 3
key DPAD_RIGHT; sleep 2
key DPAD_RIGHT; sleep 3
shot home-games-mode
key DPAD_DOWN; sleep 3
shot home-games-ways
# A controller's shoulder buttons step through Home's tabs: L1 back to All apps, R1 to Games again
key BUTTON_L1; sleep 4
# (the software glass draws the new tab's panes seconds later: round 41's shot had the Games
# tab's lit capsule still standing beside All apps' and no tile's focus drawn)
glass_caught_up 30 > /dev/null || true
sleep 2
shot home-shoulder-apps
key BUTTON_R1; sleep 3
adb logcat -d -s NeonHome:I | grep "shoulder" | tail -n 2 > "$OUT/shoulder.txt"
grep -q "shoulder: Apps" "$OUT/shoulder.txt" || echo "::warning::L1 never stepped to the All apps tab"
# The whole classic library over Home: every console's games as boxes, then one console alone
# (Left onto the list, Down twice), then OK on a game starts it and the sheet goes (the stand-in
# only says so); the wide card then names the game
v0=$(adb logcat -d -s NeonHome:I | grep -c "veiled$")
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tab games --es games demo --es classic 1 > /dev/null 2>&1
for _ in $(seq 1 40); do adb logcat -d -s ClassicGames:I | grep -q "in focus" && break; sleep 0.5; done
# (and Home faded right out under it, at most 20 s: round 36's shot caught Home's words still there)
for _ in $(seq 1 40); do [ "$(adb logcat -d -s NeonHome:I | grep -c "veiled$")" -gt "$v0" ] && break; sleep 0.5; done
adb logcat -d -s ClassicGames:I | grep -q "in focus" || echo "::warning::the classic library never had the focus"
for _ in $(seq 1 40); do adb logcat -d -s ClassicGames:I | grep -q "drawn" && break; sleep 0.5; done
sleep 4
shot games-classic-library
key DPAD_LEFT; sleep 2
key DPAD_DOWN; sleep 2
key DPAD_DOWN; sleep 4
shot games-classic-console
# (and one that has been played: its games' screens over their boxes; then one in focus, and the empty place at the end)
for _ in 1 2 3 4; do key DPAD_DOWN; sleep 1; done; sleep 5
shot games-classic-console-played
key DPAD_RIGHT; sleep 5
shot games-classic-console-focus
# (OK opens the game's channel, OK there starts it: part g has the channel's own shots)
ch_ok() { local c0 _; c0=$(adb logcat -d -s GameChannel:I | grep -c "showing "); key DPAD_CENTER; for _ in $(seq 1 60); do [ "$(adb logcat -d -s GameChannel:I | grep -c "showing ")" -gt "$c0" ] && break; sleep 0.5; done; sleep 2; key DPAD_CENTER; sleep 6; }
ch_ok
adb logcat -d -s ClassicGames:I RetroLibrary:I | tail -n 12 > "$OUT/classic-library.txt"
grep -q "play .*demo" "$OUT/classic-library.txt" || echo "::warning::OK on a classic game never started it"
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tab games --es games demo > /dev/null 2>&1
sleep 6
# (and Home whole again after the start: shot half unveiled in run 972)
for _ in $(seq 1 60); do [ "$(adb logcat -d -s NeonHome:I | grep -c "unveiled$")" -ge "$(adb logcat -d -s NeonHome:I | grep -c " veiled$")" ] && break; sleep 0.5; done
sleep 4
shot home-games-classic-continue
# The game view: every game in one place, the PC's (Steam's art found by name), the classic games
# (libretro's boxes by name, Super Mario World among the stand-ins) and the box's own; the game in
# focus fills the top. Each shot waits for the view to say the game's frame has gone to the screen
# ("showing"): the 4K emulator's frames are seconds late, and the first shot had the top empty
gv_count() { adb logcat -d -s AllGames:I | grep -c "showing "; }
gv_wait() { local i; for i in $(seq 1 60); do [ "$(gv_count)" -gt "$1" ] && break; sleep 0.5; done; sleep 4; }
v0=$(adb logcat -d -s NeonHome:I | grep -c "veiled$")
g0=$(gv_count)
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tab games --es games demo --es allgames all > /dev/null 2>&1
for _ in $(seq 1 40); do adb logcat -d -s AllGames:I | grep -q "in focus" && break; sleep 0.5; done
for _ in $(seq 1 40); do [ "$(adb logcat -d -s NeonHome:I | grep -c "veiled$")" -gt "$v0" ] && break; sleep 0.5; done
for _ in $(seq 1 40); do adb logcat -d -s AllGames:I | grep -q "drawn" && break; sleep 0.5; done
adb logcat -d -s AllGames:I | grep -q "in focus" || echo "::warning::the game view never had the focus"
# (Steam's art for the PC games and libretro's boxes come over the emulator's network: up to 30 s each)
for _ in $(seq 1 60); do [ "$(adb logcat -d -s SteamArt:I | grep -c " -> ")" -ge 4 ] && break; sleep 0.5; done
for _ in $(seq 1 60); do adb logcat -d -s RetroLibrary:I | grep -q "art for [1-9]" && break; sleep 0.5; done
gv_wait "$g0"
# The All shelf opens on the games played last, wherever they play; Right to Super Mario World:
# its box (found by its name) in its console's light
g0=$(gv_count); key DPAD_RIGHT; gv_wait "$g0"
shot games-all
# Up to the shelves (the one shown), Right to PC, Down into its covers: a PC game's own picture
key DPAD_UP; sleep 2
key DPAD_RIGHT; sleep 3
g0=$(gv_count); key DPAD_DOWN; gv_wait "$g0"
shot games-all-pc
g0=$(gv_count); key DPAD_RIGHT; gv_wait "$g0"
shot games-all-next
# and the Classic shelf: the consoles' games by console; down a group, the grid brings the row in
# focus up under the shelves
# (Up until the shelves: the PC shelf has its Favourites row first now, so the covers stand a row
# deeper; run 51128455804 stayed in them and shot the PC shelf as the Classic one)
key DPAD_UP; sleep 1; key DPAD_UP; sleep 1; key DPAD_UP; sleep 2
key DPAD_RIGHT; sleep 3
# (one Down: the shelf opens on its own Continue playing and Favourites now, visual critic 3)
g0=$(gv_count); key DPAD_DOWN; gv_wait "$g0"
shot games-all-classic
# (and the shelf under it: boxes of every console's shape side by side)
g0=$(gv_count); key DPAD_DOWN; gv_wait "$g0"; sleep 4
shot games-all-shelf
g0=$(gv_count); key DPAD_UP; gv_wait "$g0"
# OK held on that cover: the game's own options over the view (play, what it plays in, finding
# its cover again), its box shown whole on the left
o0=$(adb logcat -d -s GameOptions:I | grep -c "drawn")
adb shell input keyevent --longpress DPAD_CENTER
for _ in $(seq 1 40); do [ "$(adb logcat -d -s GameOptions:I | grep -c "drawn")" -gt "$o0" ] && break; sleep 0.5; done
if adb logcat -d -s GameOptions:I | grep -q "open classic"; then
  sleep 3
  shot games-all-options
  key BACK; sleep 3
else
  echo "::warning::OK held in the game view never opened a game's options"
fi
ch_ok
adb logcat -d -s AllGames:I PcLibrary:I SteamArt:I RetroLibrary:I RetroCovers:I | tail -n 90 > "$OUT/all-games.txt"
grep -q "shelf Pc" "$OUT/all-games.txt" || echo "::warning::the game view's PC shelf was never shown"
grep -q "shelf Classic" "$OUT/all-games.txt" || echo "::warning::the game view's Classic shelf was never shown"
grep -q "AllGames.*play " "$OUT/all-games.txt" || echo "::warning::OK in the game view never started a game"
grep -q "SteamArt.* -> " "$OUT/all-games.txt" || echo "::warning::no Steam art came for the PC games"
grep -q "AllGames.*showing " "$OUT/all-games.txt" || echo "::warning::the game view never said a game's frame was shown"
adb logcat -d -s RetroLibrary:I | grep -q "art for [1-9]" || echo "::warning::no box came for the classic games (libretro's by name)"
# The game view's Search, "Mar" typed: the keys on the left, the games it finds on the right (a
# name that starts so first, then one whose words do)
s0=$(adb logcat -d -s GameSearch:I | grep -c "drawn")
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tab games --es games demo --es allgames search:Mar > /dev/null 2>&1
for _ in $(seq 1 60); do [ "$(adb logcat -d -s GameSearch:I | grep -c "drawn")" -gt "$s0" ] && break; sleep 0.5; done
adb logcat -d -s GameSearch:I | grep -q " found" || echo "::warning::the game view's search found nothing for its typed name"
sleep 14
shot games-search
key BACK; sleep 3; key BACK; sleep 3
# A console's player fetched by the box from libretro's own server and unpacked (the CI's one real
# fetch, for the emulator's x86_64; the box puts it in RetroArch's data as root, which the CI has not)
adb logcat -d -s RetroCores:V > "$OUT/retro-cores.txt" 2>&1 || true
grep -q "fetched snes9x" "$OUT/retro-cores.txt" || echo "::warning::the box fetched no player for a console (RetroCores)"
# Add games: the sheet's page on the box's network, then three files sent to it as a phone's page
# would (a SNES cartridge, a zip holding a GBA game, a PlayStation BIOS), each told apart by what
# it is; the row then has the new game first
v0=$(adb logcat -d -s NeonHome:I | grep -c "veiled$")
st0=$(adb logcat -d -s HomeVeil:I | grep -c " still ")
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tab games --es games demo --es gamedrop 1 > /dev/null 2>&1
for _ in $(seq 1 40); do adb logcat -d -s GameDrop:I | grep -q "open " && break; sleep 0.5; done
for _ in $(seq 1 40); do [ "$(adb logcat -d -s NeonHome:I | grep -c "veiled$")" -gt "$v0" ] && break; sleep 0.5; done
# (round 53: shot before Home's blurred still was in, Home stood sharp under the sheet's words:
# until a new still is said, at most 20 s more)
for _ in $(seq 1 40); do [ "$(adb logcat -d -s HomeVeil:I | grep -c " still ")" -gt "$st0" ] && break; sleep 0.5; done
sleep 3
shot games-add
drop_url=$(adb logcat -d -s GameDrop:I | grep -o "open http://[^ ]*" | tail -n 1 | sed 's/^open //')
if [ -n "$drop_url" ]; then
  drop_port=$(echo "$drop_url" | sed -E 's#http://[^:]+:([0-9]+)/.*#\1#')
  drop_token=$(echo "$drop_url" | sed -E 's#http://[^/]+/##')
  adb forward "tcp:$drop_port" "tcp:$drop_port" > /dev/null
  mkdir -p /tmp/drop
  python3 - <<'PY'
import os, zipfile
os.makedirs('/tmp/drop', exist_ok=True)
open('/tmp/drop/Neon Test Cart (World).sfc', 'wb').write(os.urandom(512 * 1024))
with zipfile.ZipFile('/tmp/drop/Pocket Demo (World).zip', 'w') as z:
    z.writestr('Pocket Demo (World).gba', os.urandom(256 * 1024))
open('/tmp/drop/scph5501.bin', 'wb').write(os.urandom(512 * 1024))
PY
  curl -s "http://127.0.0.1:$drop_port/$drop_token" -o /dev/null || true
  for f in "/tmp/drop/Pocket Demo (World).zip" "/tmp/drop/scph5501.bin" "/tmp/drop/Neon Test Cart (World).sfc"; do
    name=$(python3 -c 'import sys, urllib.parse; print(urllib.parse.quote(sys.argv[1].split("/")[-1]))' "$f")
    curl -s -X POST -H "x-name: $name" --data-binary "@$f" "http://127.0.0.1:$drop_port/$drop_token/game" >> "$OUT/game-drop.txt"
    echo >> "$OUT/game-drop.txt"
  done
  # (until the sheet has drawn all three: round 39 shot one row of three)
  for _ in $(seq 1 40); do adb logcat -d -s GameDrop:I | grep -q "sheet: 3 arriving, 3 in" && break; sleep 0.5; done
  sleep 2
  shot games-add-arrived
  adb logcat -d -s GameDrop:I RetroLibrary:I | tail -n 12 >> "$OUT/game-drop.txt"
  grep -q '"console":"SNES"' "$OUT/game-drop.txt" || echo "::warning::the SNES game sent to Add games was not kept as SNES"
  grep -q '"console":"GBA"' "$OUT/game-drop.txt" || echo "::warning::the zipped GBA game was not told apart"
  grep -q '"console":"BIOS"' "$OUT/game-drop.txt" || echo "::warning::the PlayStation BIOS was not kept as BIOS"
  # A send cut in two (the phone's Wi-Fi lost at 5 of 6 MB) goes on from where it stopped: the
  # page asks /have where, and sends only the rest. The test cart's own name, so the library
  # shows no extra game; the file on the box must be the file sent, byte for byte
  cut_name="Neon Test Cart (World).sfc"
  head -c 6291456 /dev/urandom > /tmp/drop/cut.sfc
  python3 - "$drop_port" "/$drop_token/game" "$cut_name" /tmp/drop/cut.sfc <<'PY2' >> "$OUT/game-drop.txt" 2>&1 || true
import socket, sys, time, urllib.parse
port, path, name, f = int(sys.argv[1]), sys.argv[2], sys.argv[3], sys.argv[4]
data = open(f, 'rb').read()
s = socket.create_connection(('127.0.0.1', port))
s.sendall(('POST %s HTTP/1.1\r\nHost: tv\r\nx-name: %s\r\nContent-Length: %d\r\n\r\n' % (path, urllib.parse.quote(name), len(data))).encode())
s.sendall(data[:5 * 1024 * 1024])
time.sleep(1)
s.close()
print('cut the send at 5 MB')
PY2
  sleep 4
  # (half way: its box filled as far as it has come)
  shot games-add-coming
  # (the whole one of that name from before stands until the new one is in: it went first, and a phone
  # that left the Wi-Fi half way took the game with it)
  old_box=$(adb shell md5sum "'/sdcard/Download/Neon Tokyo Games/SNES/$cut_name'" 2>/dev/null | awk '{print $1}')
  [ "$old_box" = "$(md5sum "/tmp/drop/$cut_name" | awk '{print $1}')" ] || echo "::warning::a send cut half way took the game of that name with it"
  cut_q=$(python3 -c 'import sys, urllib.parse; print(urllib.parse.quote(sys.argv[1]))' "$cut_name")
  cut_have=$(curl -s "http://127.0.0.1:$drop_port/$drop_token/have?name=$cut_q&size=6291456")
  echo "have after the cut: $cut_have" >> "$OUT/game-drop.txt"
  cut_from=$(echo "$cut_have" | grep -o '"from":[0-9]*' | grep -o '[0-9]*$')
  if [ -n "$cut_from" ] && [ "$cut_from" -gt 0 ]; then
    tail -c +"$((cut_from + 1))" /tmp/drop/cut.sfc | curl -s -X POST -H "x-name: $cut_q" -H "x-from: $cut_from" -H "x-total: 6291456" \
      --data-binary @- "http://127.0.0.1:$drop_port/$drop_token/game" >> "$OUT/game-drop.txt"
    echo >> "$OUT/game-drop.txt"
    sleep 1
    cut_box=$(adb shell md5sum "'/sdcard/Download/Neon Tokyo Games/SNES/$cut_name'" 2>/dev/null | awk '{print $1}')
    cut_here=$(md5sum /tmp/drop/cut.sfc | awk '{print $1}')
    echo "md5 box $cut_box here $cut_here" >> "$OUT/game-drop.txt"
    [ "$cut_box" = "$cut_here" ] || echo "::warning::a send cut at 5 MB went on from ${cut_from} but the file on the box is not the file sent"
  else
    echo "::warning::a send cut at 5 MB did not go on from where it stopped ($cut_have)"
  fi
  adb logcat -d -s GameDrop:I | grep -E "kept [0-9]+ KB of|going on with|no part of" | tail -n 4 >> "$OUT/game-drop.txt"
else
  echo "::warning::Add games never said where its page is"
fi
u0=$(adb logcat -d -s NeonHome:I | grep -c "unveiled$" || true)
key BACK; sleep 2
# (until Home has come back in full from under the sheet, and the glass with it: round 39 shot a blur)
for _ in $(seq 1 40); do [ "$(adb logcat -d -s NeonHome:I | grep -c "unveiled$")" -gt "$u0" ] && break; sleep 0.5; done
glass_caught_up 30 || true
sleep 2
shot home-games-classic-sent
# (the page stays up a while after its sheet has closed, at the same address: a folder half sent
# from a computer goes on; function critic 10 found it gone with the sheet)
if [ -n "${drop_url:-}" ]; then
  drop_after=$(curl -s -o /dev/null -w "%{http_code}" "http://127.0.0.1:$drop_port/$drop_token" || true)
  echo "page after the sheet closed: $drop_after" >> "$OUT/game-drop.txt"
  [ "$drop_after" = "200" ] || echo "::warning::the Add games page went with its sheet ($drop_after)"
fi
# Play from your PC: the setup and the PCs found on the network (stand-ins: an Apollo PC Moonlight
# already knows, a Sunshine PC streaming), the first in focus
v0=$(adb logcat -d -s NeonHome:I | grep -c "veiled$")
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tab games --es games demo --es pcsetup 1 > /dev/null 2>&1
for _ in $(seq 1 40); do adb logcat -d -s PcSheet:I | grep -q "in focus" && break; sleep 0.5; done
for _ in $(seq 1 40); do [ "$(adb logcat -d -s NeonHome:I | grep -c "veiled$")" -gt "$v0" ] && break; sleep 0.5; done
adb logcat -d -s PcSheet:I | grep -q "in focus" || echo "::warning::Play from your PC never had the focus"
sleep 4
shot games-pc-setup
key BACK; sleep 3
# The controller test over the tab: the DualSense mid-test (Cross and R1 held, R2 most of the way
# down, the left stick pushed), as the emulator has no controller; Back on the remote leaves it
v0=$(adb logcat -d -s NeonHome:I | grep -c "veiled$")
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tab games --es games demo --es padtest 1 > /dev/null 2>&1
for _ in $(seq 1 30); do adb logcat -d -s PadTest:I | grep -q "open" && break; sleep 0.5; done
adb logcat -d -s PadTest:I | grep -q "open" || echo "::warning::the controller test never opened"
# (Home faded right out under it first, at most 20 s: round 36 shot it over Home's words mid-fade)
for _ in $(seq 1 40); do [ "$(adb logcat -d -s NeonHome:I | grep -c "veiled$")" -gt "$v0" ] && break; sleep 0.5; done
# (and Home's blur drawn under it: the slow 4K emulator draws it seconds after it says veiled, and
# whole-OS round 58 and games visual critic 8 shot Home's titles sharp under the test)
sleep 9
shot games-pad-test
key BACK; sleep 3
key BACK; sleep 3
# Pairing a controller: the DualSense's steps drawn, and three controllers in pairing mode found
# nearby (stand-ins: the emulator has no Bluetooth to find them with)
v0=$(adb logcat -d -s NeonHome:I | grep -c "veiled$")
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tab games --es games demo --es padpair 1 > /dev/null 2>&1
for _ in $(seq 1 30); do adb logcat -d -s PadPair:I | grep -q "open" && break; sleep 0.5; done
# (round 60: the ask came while Home was still taking the controller test's Back, and was lost: once more)
if ! adb logcat -d -s PadPair:I | grep -q "open"; then
  adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tab games --es games demo --es padpair 1 > /dev/null 2>&1
  for _ in $(seq 1 30); do adb logcat -d -s PadPair:I | grep -q "open" && break; sleep 0.5; done
fi
adb logcat -d -s PadPair:I | grep -q "open" || echo "::warning::the pairing sheet never opened"
# (until the first chip has the focus, at most 20 s: the slow emulator gives the sheet's window
# the focus late, and a Right before that only lands on the first chip)
for _ in $(seq 1 40); do adb logcat -d -s PadPair:I | grep -q "in focus" && break; sleep 0.5; done
adb logcat -d -s PadPair:I | grep -q "in focus" || echo "::warning::the pairing sheet never had the focus"
# (and Home stepped back under it in full: rounds 34-35's shots caught Home's words half way, the
# controller test having closed just before)
for _ in $(seq 1 40); do [ "$(adb logcat -d -s NeonHome:I | grep -c "veiled$")" -gt "$v0" ] && break; sleep 0.5; done
adb logcat -d -s NeonHome:I | grep -E "sheet over Home|veiled" | tail -n 6 > "$OUT/veil-pair.txt"
sleep 4
shot games-pair
# (round 39: the Right was lost and the 8BitDo shot showed the DualSense again: wait for the
# sheet's own word that the chip changed, press once more if it never came)
key DPAD_RIGHT
for _ in $(seq 1 16); do adb logcat -d -s PadPair:I | grep -q "showing 8BitDo" && break; sleep 0.5; done
adb logcat -d -s PadPair:I | grep -q "showing 8BitDo" || { echo "::warning::Right never reached the 8BitDo chip; again"; key DPAD_RIGHT; sleep 3; }
sleep 3
shot games-pair-8bitdo
key BACK; sleep 3
key BACK; sleep 3
# A game's own options (OK held on its card): its game mode, what the PS button does in it, the
# time played; Home blurred into light behind
v0=$(adb logcat -d -s NeonHome:I | grep -c "veiled$")
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tab games --es games demo --es gameopts 1 > /dev/null 2>&1
for _ in $(seq 1 40); do adb logcat -d -s GameOptions:I | grep -q "in focus" && break; sleep 0.5; done
adb logcat -d -s GameOptions:I | grep -q "in focus" || echo "::warning::a game's options never had the focus"
# (and drawn in full over Home, at most 20 s more)
for _ in $(seq 1 40); do adb logcat -d -s GameOptions:I | grep -q "drawn" && break; sleep 0.5; done
adb logcat -d -s GameOptions:I | grep -q "drawn" || echo "::warning::a game's options were never drawn"
for _ in $(seq 1 40); do [ "$(adb logcat -d -s NeonHome:I | grep -c "veiled$")" -gt "$v0" ] && break; sleep 0.5; done
adb logcat -d -s NeonHome:I | grep -E "sheet over Home|veiled" | tail -n 6 > "$OUT/veil-options.txt"
sleep 3
shot games-options
reshoot games-options "text=\"(Start|Play|Favourite)\"" 10
# (what the sheet and Home said about it, for a shot without the sheet in it)
adb logcat -d -s GameOptions:I NeonHome:I HomeVeil:I AndroidRuntime:E | tail -n 60 > "$OUT/gameopts-log-b.txt" 2>&1
# (the windows on screen then: round 33's shot had Home blurred and no sheet over it)
adb shell dumpsys window windows 2>/dev/null | grep -E "Window #|mViewVisibility|isOnScreen|mHasSurface|isReadyForDisplay|blur" | head -n 80 > "$OUT/gameopts-windows-b.txt" 2>&1 || true
key BACK; sleep 3
key BACK; sleep 3
# A game kept from Moonlight, its own options (OK held on its card): play it, where it plays,
# Moonlight, and taking it off the tab
v0=$(adb logcat -d -s NeonHome:I | grep -c "veiled$")
g0=$(adb logcat -d -s GameOptions:I | grep -c "drawn")
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tab games --es games demo --es pcopts 1 > /dev/null 2>&1
# (the sheet's own word that it opened, then drawn: the 4K emulator took over 20 s to bring it up
# after the box game's options, and the shot a moment later had it, so the wait was too short)
for _ in $(seq 1 60); do adb logcat -d -s GameOptions:I | grep -q "open shortcut" && break; sleep 0.5; done
for _ in $(seq 1 40); do [ "$(adb logcat -d -s GameOptions:I | grep -c "drawn")" -gt "$g0" ] && break; sleep 0.5; done
adb logcat -d -s GameOptions:I | grep -q "open shortcut" || echo "::warning::a kept game's options never opened"
for _ in $(seq 1 40); do [ "$(adb logcat -d -s NeonHome:I | grep -c "veiled$")" -gt "$v0" ] && break; sleep 0.5; done
sleep 3
shot games-pc-options
reshoot games-pc-options "Remove from Games" 10
# (round 50: after a stall the sheet stayed under the welcome and Settings shots: Back until the
# sheet says it closed, at most three presses)
c0=$(adb logcat -d -s GameOptions:I | grep -c "closed")
for _ in 1 2 3; do
  key BACK
  for _ in $(seq 1 12); do [ "$(adb logcat -d -s GameOptions:I | grep -c "closed")" -gt "$c0" ] && break; sleep 0.5; done
  [ "$(adb logcat -d -s GameOptions:I | grep -c "closed")" -gt "$c0" ] && break
  echo "::warning::the kept game's options didn't close on Back; pressing again"
done
sleep 3
# A console's sign on the street: pressed, its mark flies to the head of the room it opens
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tab games --es games demo > /dev/null 2>&1
sleep 12
lit() { adb logcat -d -s HomeGames:I | grep -c "sign lit"; }
for _ in 1 2 3 4 5; do
  s0=$(lit); key DPAD_DOWN
  for _ in $(seq 1 24); do [ "$(lit)" -gt "$s0" ] && break; sleep 0.5; done
  [ "$(lit)" -gt "$s0" ] && break
done
sleep 2; key DPAD_CENTER; SHOT_NOW=1 shot games-sign-flight
for _ in $(seq 1 40); do adb logcat -d -s ClassicGames:I | grep -q "the sign is the room" && break; sleep 0.5; done
adb logcat -d -s ClassicGames:I | grep -q "the sign is the room" || fail "a console's sign never became its room"
sleep 6; shot games-sign-room
key BACK; sleep 4
# (and off the Games tab, as before)
key BACK; sleep 3
# Any crash so far, whole (round 50 kept only the tail of one, past its cause)
adb logcat -d -b crash > "$OUT/crashes-b.txt" 2>&1 || true
fi

if piece b1; then
[ "$PART" = b1 ] && step=87
# The welcome the box opens with the first time it comes up (never on its own on the emulator):
# each step asked for in turn, shot once its first button has the focus (at most 20 s)
welcome_step() {
  local n0; n0=$(adb logcat -d -s OsWelcome:I | grep -c "in focus $2")
  adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es welcome "$1" > /dev/null 2>&1
  for _ in $(seq 1 40); do [ "$(adb logcat -d -s OsWelcome:I | grep -c "in focus $2")" -gt "$n0" ] && break; sleep 0.5; done
  [ "$(adb logcat -d -s OsWelcome:I | grep -c "in focus $2")" -gt "$n0" ] || echo "::warning::the welcome's $2 step never had the focus"
}
welcome_step 0 hello; sleep 4
shot welcome-hello
welcome_step 1 network; sleep 4
shot welcome-network
# (the look in focus is tried on Home behind: a moment for the film to change under it)
welcome_step 3 look; sleep 7
shot welcome-look
key DPAD_RIGHT; sleep 7
shot welcome-look-still
# (Still Water holds the sea at night, which the small hours of the CI already are: the next look,
# Midnight Neon, has a wallpaper of its own, so Home behind has to change)
n0=$(adb logcat -d -s NeonHome:I | grep -c "style Neon")
key DPAD_RIGHT
# (until Home has put on the look: round 30's emulator did 10 s after the welcome asked)
for _ in $(seq 1 40); do [ "$(adb logcat -d -s NeonHome:I | grep -c "style Neon")" -gt "$n0" ] && break; sleep 0.5; done
sleep 6
shot welcome-look-neon
# (what Home behind was told to try, and which style it then drew)
adb logcat -d | grep -E "OsThemes|NeonHome: style|HomeVeil" | tail -n 40 > "$OUT/welcome-veil.txt" || true
tail -n 8 "$OUT/welcome-veil.txt" || true
welcome_step 4 ready; sleep 4
shot welcome-ready
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es welcome off > /dev/null 2>&1; sleep 3

# Accessibility, beside how Home moves in the Motion panel: as it comes, then with Reduce motion
# and Increase contrast on (the panel's rows for how Home moves step aside), and Home under it
access() { adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es access "$1" > /dev/null 2>&1; sleep 2; }
motion_panel() {
  local n0; n0=$(adb logcat -d -s OsSettings:I | grep -c "in focus motion:")
  adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es panel motion > /dev/null 2>&1
  for _ in $(seq 1 20); do [ "$(adb logcat -d -s OsSettings:I | grep -c "in focus motion:")" -gt "$n0" ] && break; sleep 1; done
  sleep 5
}
access off
motion_panel
shot motion-panel
a0=$(adb logcat -d -s OsAccess:I | grep -c "reduce motion on, contrast on" || true)
access both
# (until the panel has both on: round 39's shot still showed them off on the stalled emulator)
for _ in $(seq 1 30); do [ "$(adb logcat -d -s OsAccess:I | grep -c "reduce motion on, contrast on")" -gt "$a0" ] && break; sleep 0.5; done
sleep 6
shot motion-panel-access
# (round 34's shot stood as the one before: did the setting arrive, and did the panel redraw)
adb logcat -d | grep -E "OsAccess|HomeMotion" | tail -n 8 > "$OUT/access.txt" || true
# (Home itself in Increase contrast: once the panel has gone, at most 15 s; round 28 shot the panel)
n0=$(adb logcat -d -s OsSettings:I | grep -c "closed")
u0=$(adb logcat -d -s NeonHome:I | grep -c "unveiled")
# (a page of Settings: Back to Look & feel, to the main list, and out)
for _ in 1 2 3 4; do
  key BACK
  for _ in $(seq 1 12); do [ "$(adb logcat -d -s OsSettings:I | grep -c "closed")" -gt "$n0" ] && break 2; sleep 0.5; done
done
# (and Home out from under its blur: round 41's shot stood as an empty blur)
for _ in $(seq 1 30); do [ "$(adb logcat -d -s NeonHome:I | grep -c "unveiled")" -gt "$u0" ] && break; sleep 0.5; done
sleep 4
shot home-contrast
access off; sleep 3

# The OS's own Settings (the Control Center's Settings button): the main list, the row in focus
# drawn large on the left; a page opened from it, and pages opened straight away
settings_open() {
  local n0; n0=$(adb logcat -d -s OsSettings:I | grep -c "in focus")
  local v0; v0=$(adb logcat -d -s NeonHome:I | grep -c "veiled$")
  adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es panel "$1" > /dev/null 2>&1
  for _ in $(seq 1 20); do [ "$(adb logcat -d -s OsSettings:I | grep -c "in focus")" -gt "$n0" ] && break; sleep 1; done
  [ "$(adb logcat -d -s OsSettings:I | grep -c "in focus")" -gt "$n0" ] || echo "::warning::Settings ($1) opened with nothing in focus"
  # (and Home blurred under it, at most 20 s: round 41's settings-main had the sheet's words over
  # Home still sharp, the blur a frame behind on the slow emulator)
  for _ in $(seq 1 40); do [ "$(adb logcat -d -s NeonHome:I | grep -c "veiled$")" -gt "$v0" ] && break; sleep 0.5; done
  sleep 7
}
# Back until the sheet says it closed (a Back eaten by a slow frame left Settings open on the
# page before, run 50456553880)
settings_close() {
  local c0; c0=$(adb logcat -d -s OsSettings:I | grep -c "closed")
  for _ in 1 2 3 4; do
    key BACK; sleep 3
    [ "$(adb logcat -d -s OsSettings:I | grep -c "closed")" -gt "$c0" ] && return 0
  done
  echo "::warning::Settings never closed"
}
settings_open settings
shot settings-main
# Down a press at a time to Video & audio (rows above it come and go: Profiles came in round 53)
for _ in $(seq 1 6); do
  adb logcat -d -s OsSettings:I | grep "in focus" | tail -n 1 | grep -q "page:Video$" && break
  key DPAD_DOWN; sleep 2
done
sleep 2
# (OK again if the page never came: run 50492835614's press was lost on the slow emulator, and the
# Back after it closed Settings)
p0=$(adb logcat -d -s OsSettings:I | grep -c "page video")
for attempt in 1 2; do
  key DPAD_CENTER
  for _ in $(seq 1 24); do [ "$(adb logcat -d -s OsSettings:I | grep -c "page video")" -gt "$p0" ] && break; sleep 0.5; done
  [ "$(adb logcat -d -s OsSettings:I | grep -c "page video")" -gt "$p0" ] && break
done
[ "$(adb logcat -d -s OsSettings:I | grep -c "page video")" -gt "$p0" ] || echo "::warning::Settings never opened the Video & audio page"
sleep 6
shot settings-video
m0=$(adb logcat -d -s OsSettings:I | grep -c "page main")
key BACK
for _ in $(seq 1 24); do [ "$(adb logcat -d -s OsSettings:I | grep -c "page main")" -gt "$m0" ] && break; sleep 0.5; done
sleep 4
shot settings-back-on-video
key BACK; sleep 3
settings_open settings:remotes
shot settings-remotes
settings_close
settings_open settings:system
shot settings-system
# Back up & restore (the fifth row): the phone's QR code over Settings, its list stepped away
# (a press at a time until the row says it has the focus: run 50461040925's four presses at once
# lost two to a slow frame and opened Storage)
for _ in $(seq 1 8); do
  adb logcat -d -s OsSettings:I | grep "in focus" | tail -n 1 | grep -q "system:backup" && break
  key DPAD_DOWN; sleep 2
done
key DPAD_CENTER
for _ in $(seq 1 30); do adb logcat -d -s OsBackup:I | grep -q "in focus" && break; sleep 0.5; done
adb logcat -d -s OsBackup:I | grep -q "in focus" || echo "::warning::Back up & restore never had the focus"
# (the phone's address and code come once the box's little server is up)
for _ in $(seq 1 30); do adb logcat -d -s OsBackup:I | grep -q "ready" && break; sleep 0.5; done
sleep 4
shot settings-backup
adb logcat -d -s OsBackup:* | tail -n 20 > "$OUT/backup-log-b.txt" 2>&1
key BACK; sleep 3
settings_close
# Accessibility: motion, contrast, text size, YouTube captions, interface sounds, Android's own
settings_open settings:access
key DPAD_DOWN DPAD_DOWN DPAD_DOWN; sleep 4
shot settings-access
settings_close
# (whether the system blurs behind the sheets here: a blur done by the software GPU at 4K could
# be what holds the emulator in the sheets, where it stops answering most)
{ adb shell getprop ro.surface_flinger.supports_background_blur; adb shell settings get global disable_window_blurs; adb logcat -d -s HomeVeil:I | tail -n 2; } > "$OUT/blur-b.txt" 2>&1

fi
fi

if want c; then
# (on a runner of its own, this part opens Home once first, as the box does at its start)
# (the Today cards on, as part a has them: a part on its own emulator started Home on a new profile's
# defaults, weather and hockey off, and its shots read as the Today row gone after a wake, round 58;
# a second start, as the hook is read by a Home already running, round 59)
want b || { adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" > /dev/null 2>&1; sleep 10
  adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es os_today all > /dev/null 2>&1; sleep 6; }
if piece c1; then
# The Control Center over Home at 4K: the front page, the Picture page and its modes, Sound,
# profiles. Each opened fresh by broadcast (keys from adb never reach an accessibility filter)
adb shell settings put secure enabled_accessibility_services "$PKG/com.lumera.app.overlay.NeonOverlayService"
adb shell settings put secure accessibility_enabled 1
# The first page only once the service is up (a broadcast before that opens nothing)
for i in $(seq 1 30); do adb logcat -d -s NeonOverlay:I | grep -q Connected && break; sleep 1; done
sleep 3
overlay() { adb shell am broadcast -a com.neontokyo.tv.OVERLAY --es show "$1" ${2:+--es devices "'$2'"} > /dev/null 2>&1; }
# Plain screencaps here: a uiautomator dump takes Accessibility over and drops the overlay service
cc_shot() { step=$((step + 1)); adb exec-out screencap -p > "$OUT/$(printf "%02d-%s" "$step" "$1").png"; echo "step $1"; }
# One opening first that is not shot: run 50379615568's first panel said it was drawn, yet the
# screen 17 s later showed Home alone (the pages after it were all there)
# (until that first opening has been drawn: round 39's service was still binding again and again
# as it came, and the front page then never opened)
drawn0=$(adb logcat -d -s ControlCenter:I | grep -c "drawn")
overlay control:main "AirPods Pro,Erika AirPods,JBL Flip 6"
for _ in $(seq 1 50); do [ "$(adb logcat -d -s ControlCenter:I | grep -c "drawn")" -gt "$drawn0" ] && break; sleep 0.5; done
sleep 4; overlay off; sleep 3
for page in control:main control:picture control:modes "control:audio" control:profiles control:sleep; do
  drawn0=$(adb logcat -d -s ControlCenter:I | grep -c "drawn")
  # The same stand-in headphones on every page, so the Sound tile and the Sound page agree
  overlay "$page" "AirPods Pro,Erika AirPods,JBL Flip 6"
  # Until the panel says it has been drawn all the way in (the emulator's software GPU can be slow), at most 20 s
  for _ in $(seq 1 40); do [ "$(adb logcat -d -s ControlCenter:I | grep -c "drawn")" -gt "$drawn0" ] && break; sleep 0.5; done
  # (asked once more if it never came: a broadcast while the service binds again opens nothing)
  if [ "$(adb logcat -d -s ControlCenter:I | grep -c "drawn")" -le "$drawn0" ]; then
    overlay "$page" "AirPods Pro,Erika AirPods,JBL Flip 6"
    for _ in $(seq 1 40); do [ "$(adb logcat -d -s ControlCenter:I | grep -c "drawn")" -gt "$drawn0" ] && break; sleep 0.5; done
  fi
  [ "$(adb logcat -d -s ControlCenter:I | grep -c "drawn")" -gt "$drawn0" ] || echo "$page: the panel never said it was drawn" >> "$OUT/cc-panes.txt"
  # "drawn" is said when Compose records the frame; the emulator's software GPU then takes a few
  # seconds more to put a 4K glass page on the screen (and Home's glass under it, dimmed, more)
  sleep 5
  # (the front page longer: in rounds 32 and 39 it said "drawn" yet stood off the screen 5 s on,
  # its glass blurring the 4K still under it in software)
  [ "$page" = control:main ] && sleep 8
  glass_caught_up 20 > /dev/null || true
  cc_shot "cc-${page#control:}"
  adb logcat -d -s NeonGlassPanes:D OverlayWindow:* NeonOverlay:* ControlCenter:* | tail -n 6 >> "$OUT/cc-panes.txt"
  adb shell dumpsys window windows 2>/dev/null | grep -c "NeonOverlay" | sed "s/^/$page overlay windows: /" >> "$OUT/cc-panes.txt"
  overlay off
  sleep 2
done
# The banner headphones show over whatever plays as they connect (top right, gone by itself)
shown0=$(adb logcat -d -s OsBanner:I | grep -c "drawn")
overlay banner "AirPods Pro"
# The hook holds it 15 s: once it says it is shown, the software GPU needs a few seconds to draw it
for _ in $(seq 1 40); do [ "$(adb logcat -d -s OsBanner:I | grep -c "drawn")" -gt "$shown0" ] && break; sleep 0.5; done
sleep 5
cc_shot banner-airpods
# The game mode banner (a game coming to the front) and a controller connecting, as the box shows them
sleep 4
shown0=$(adb logcat -d -s OsBanner:I | grep -c "drawn")
overlay banner:game
for _ in $(seq 1 40); do [ "$(adb logcat -d -s OsBanner:I | grep -c "drawn")" -gt "$shown0" ] && break; sleep 0.5; done
sleep 5
cc_shot banner-game-mode
shown0=$(adb logcat -d -s OsBanner:I | grep -c "drawn")
overlay banner:pad
for _ in $(seq 1 40); do [ "$(adb logcat -d -s OsBanner:I | grep -c "drawn")" -gt "$shown0" ] && break; sleep 0.5; done
sleep 5
cc_shot banner-controller
# The game bar a short press of the controller's PS button brings down over a game
sleep 4
overlay gamebar
# Until the bar says it is drawn all the way in, at most 30 s: the window is up at once, but the
# software GPU took over 10 s for its first 4K frame (run 50379615568 shot Home with no bar)
for _ in $(seq 1 60); do adb logcat -d -s GameBar:I | grep -q "drawn" && break; sleep 0.5; done
adb logcat -d -s GameBar:I | grep -q "drawn" || echo "::warning::the game bar never said it was drawn"
sleep 5
# (the bar down again where it went meanwhile: run 51075177162's closed 8 s after it was drawn, the
# ANR watcher's UI dump having taken Accessibility over, and every step after it found no bar)
bar_up() {
  adb logcat -d -s GameBar:I | grep -E "open over|closed" | tail -n 1 | grep -q "open over" && return 0
  echo "::warning::the game bar had closed ($1); opening it again"
  local d0; d0=$(adb logcat -d -s GameBar:I | grep -c "drawn")
  overlay gamebar
  for _ in $(seq 1 60); do [ "$(adb logcat -d -s GameBar:I | grep -c "drawn")" -gt "$d0" ] && break; sleep 0.5; done
  sleep 4
}
bar_up "before its shot"
cc_shot game-bar
# R1 in the bar: the volume a step up, said where "Hold PS: Home" was
bar_up "before R1"
v0=$(adb logcat -d -s GameBar:I | grep -c "volume up")
overlay gamebar:vol
# (the shot once the bar has taken the step: run 50456553880 shot the bar before it, no level shown)
for _ in $(seq 1 20); do [ "$(adb logcat -d -s GameBar:I | grep -c "volume up")" -gt "$v0" ] && break; sleep 0.5; done
sleep 4
cc_shot game-bar-volume
# R2 over a classic game: saved where it is (RetroArch takes the bar's commands; the stand-in says so)
bar_up "before R2"
overlay gamebar:save
for _ in $(seq 1 20); do adb logcat -d -s GameBar:I | grep -q "classic: SAVE_STATE" && break; sleep 0.5; done
adb logcat -d -s GameBar:I | grep -q "classic: SAVE_STATE" || echo "::warning::R2 in the game bar never saved the classic game"
sleep 4
cc_shot game-bar-saved
adb logcat -d -s GameBar:I | tail -n 6 >> "$OUT/cc-panes.txt"
# ── The game menu worked with the controller's keys (its window takes the focus, so the CI's keys
# reach it): Save opens the four slots with their pictures, Load the saves to go back to, and
# Restart asks once before it starts the game over
menu_key() { adb shell input keyevent "$1" > /dev/null 2>&1; sleep "${2:-2}"; }
menu_slots() {
  local n0; n0=$(adb logcat -d -s GameBar:I | grep -c "slots shown")
  menu_key DPAD_CENTER 1
  for _ in $(seq 1 30); do [ "$(adb logcat -d -s GameBar:I | grep -c "slots shown")" -gt "$n0" ] && break; sleep 0.5; done
  [ "$(adb logcat -d -s GameBar:I | grep -c "slots shown")" -gt "$n0" ] || echo "::warning::the game menu's $1 slots never showed"
  sleep 5
}
bar_up "before the menu's keys"
menu_key DPAD_RIGHT
menu_slots save
cc_shot game-menu-save-slots
menu_key BACK
menu_key DPAD_RIGHT
menu_slots load
cc_shot game-menu-load-slots
menu_key BACK
menu_key DPAD_RIGHT
menu_key DPAD_CENTER 5
cc_shot game-menu-restart-ask
# Right on to Speed (fast forward), at the game's own speed
menu_key DPAD_RIGHT 4
cc_shot game-menu-speed
# and Rewind beside it (the light consoles keep the last seconds)
menu_key DPAD_RIGHT 4
cc_shot game-menu-rewind
adb logcat -d -s GameBar:I RetroSaves:I | tail -n 12 > "$OUT/game-menu.txt"
grep -q "slots: save" "$OUT/game-menu.txt" || echo "::warning::the game menu never took the CI's keys (its window may not have the focus)"
overlay gamebar:off
# The game bar's Create: the screen kept as a picture (Home, here), the banner that says so, then
# the Games tab's Captures row with it and the picture opened over the whole screen
sleep 3
shown0=$(adb logcat -d -s OsBanner:I | grep -c "drawn")
overlay capture
for _ in $(seq 1 30); do adb logcat -d -s GameCapture:I | grep -q "kept" && break; sleep 0.5; done
adb logcat -d -s GameCapture:I | tail -n 2 >> "$OUT/cc-panes.txt"
adb logcat -d -s GameCapture:I | grep -q "kept Super Mario World" || echo "::warning::the game bar's capture kept nothing"
for _ in $(seq 1 40); do [ "$(adb logcat -d -s OsBanner:I | grep -c "drawn")" -gt "$shown0" ] && break; sleep 0.5; done
sleep 4
cc_shot capture-banner
sleep 3
# Instant replay: Android's yes to recording the screen comes from the emulator's own app-op here
# (no dialog), the sound allowed; it records at once, small, whatever shows. The Control Center
# opens and closes in it, then the last seconds are kept as a clip and the banner says so
adb shell pm grant "$PKG" android.permission.RECORD_AUDIO > /dev/null 2>&1 || true
adb shell appops set "$PKG" PROJECT_MEDIA allow > /dev/null 2>&1 || true
overlay replay:test
for _ in $(seq 1 40); do adb logcat -d -s GameClips:I | grep -q "recording" && break; sleep 0.5; done
adb logcat -d -s GameClips:I | grep -q "recording" || echo "::warning::Instant replay never started recording"
sleep 3
overlay control:main "AirPods Pro,Erika AirPods,JBL Flip 6"; sleep 7; overlay off; sleep 5
shown0=$(adb logcat -d -s OsBanner:I | grep -c "drawn")
overlay clip
for _ in $(seq 1 60); do adb logcat -d -s GameClips:I | grep -qE "kept|no clip" && break; sleep 0.5; done
adb logcat -d -s GameClips:I | grep -q " kept Super Mario World" || echo "::warning::Instant replay kept no clip"
for _ in $(seq 1 40); do [ "$(adb logcat -d -s OsBanner:I | grep -c "drawn")" -gt "$shown0" ] && break; sleep 0.5; done
sleep 4
cc_shot clip-banner
adb logcat -d | grep -E "GameClips|MediaProjection|ReplayService|AndroidRuntime" | tail -n 30 > "$OUT/clips.txt"
sleep 3
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tab games --es games demo > /dev/null 2>&1
sleep 12
# The wide card of the game played last now shows the screen just kept from it (in focus as the
# tab opens); then down past the controllers to the Captures row
sleep 3
cc_shot home-games-resume
# (past the street of signs, the PC's row, the classic games and the controllers)
key DPAD_DOWN; sleep 3
key DPAD_DOWN; sleep 3
key DPAD_DOWN; sleep 3
key DPAD_DOWN; sleep 3
key DPAD_DOWN; sleep 4
cc_shot home-games-captures
# The newest capture opened by asking (keys lost to a stalled emulator opened the controller
# instead, round 30)
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tab games --es games demo --es viewcapture 1 > /dev/null 2>&1
# (the newest is the clip just kept: it plays in the frame; right of it the picture)
for _ in $(seq 1 40); do adb logcat -d -s HomeCaptures:I | grep -q "clip playing" && break; sleep 0.5; done
adb logcat -d -s HomeCaptures:I | grep -q "clip playing" || echo "::warning::the clip never played in the viewer"
sleep 4
cc_shot games-clip-view
# OK pauses it: the pause mark over it, the line at its foot where it stopped (round 39: the
# press was lost to a stalled emulator and the shot showed it playing: wait for the log, press again)
# (round 49: a late log made the second press play it again: press again only while the last
# word from the viewer is not "clip paused", and wait longer for it)
clip_state() { adb logcat -d -s HomeCaptures:I | grep -oE "clip (paused|played)" | tail -1; }
toggles_before=$(adb logcat -d -s HomeCaptures:I | grep -cE "clip (paused|played)")
key DPAD_CENTER
for _ in $(seq 1 24); do [ "$(adb logcat -d -s HomeCaptures:I | grep -cE "clip (paused|played)")" -gt "$toggles_before" ] && break; sleep 0.5; done
for _ in 1 2; do
  [ "$(clip_state)" = "clip paused" ] && break
  echo "::warning::the clip is not paused ($(clip_state)); pressing OK again"
  toggles_before=$(adb logcat -d -s HomeCaptures:I | grep -cE "clip (paused|played)")
  key DPAD_CENTER
  for _ in $(seq 1 24); do [ "$(adb logcat -d -s HomeCaptures:I | grep -cE "clip (paused|played)")" -gt "$toggles_before" ] && break; sleep 0.5; done
done
sleep 3
cc_shot games-clip-paused
key DPAD_RIGHT
for _ in $(seq 1 30); do adb logcat -d -s HomeCaptures:I | grep -qE "shown 2( \(small\))?$" && break; sleep 0.5; done
# (round 52: the press was lost and the still's shots showed the clip: once more, at most)
if ! adb logcat -d -s HomeCaptures:I | grep -qE "shown 2( \(small\))?$"; then
  echo "::warning::Right never browsed to the still; pressing it again"
  key DPAD_RIGHT
  for _ in $(seq 1 30); do adb logcat -d -s HomeCaptures:I | grep -qE "shown 2( \(small\))?$" && break; sleep 0.5; done
fi
sleep 4
cc_shot games-capture-view
adb logcat -d | grep -E "HomeCaptures|MediaProvider" | tail -12 || true
# OK shows a still on the whole screen, Back frames it again
key DPAD_CENTER; sleep 3
cc_shot games-capture-full
key BACK; sleep 3
# Down the rows beside the picture to Send, which shows the code for a phone; OK puts it away
# (each press waited for: "row X" is the viewer's word that it moved)
row_at() { adb logcat -d -s HomeCaptures:I | grep -oE "row [A-Za-z]+" | tail -1; }
to_row() {
  local _ was
  for _ in $(seq 1 9); do
    was=$(adb logcat -d -s HomeCaptures:I | grep -cE "row [A-Za-z]+")
    [ "$(row_at)" = "row $1" ] && return 0
    key DPAD_DOWN
    for _ in $(seq 1 12); do [ "$(adb logcat -d -s HomeCaptures:I | grep -cE "row [A-Za-z]+")" -gt "$was" ] && break; sleep 0.5; done
  done
  [ "$(row_at)" = "row $1" ] || echo "::warning::the viewer never reached $1 ($(row_at))"
}
codes0=$(adb logcat -d -s HomeCaptures:I | grep -c "code shown")
to_row Send; key DPAD_CENTER
for _ in $(seq 1 24); do [ "$(adb logcat -d -s HomeCaptures:I | grep -c "code shown")" -gt "$codes0" ] && break; sleep 0.5; done
[ "$(adb logcat -d -s HomeCaptures:I | grep -c "code shown")" -gt "$codes0" ] || echo "::warning::Send never showed the code that sends a capture to a phone ($(adb logcat -d -s HomeCaptures:I | tail -n 1))"
# (the code on the screen, not only made: the shot caught a loading dot in its place)
for _ in $(seq 1 60); do adb logcat -d -s HomeCaptures:I | grep -q "code drawn" && break; sleep 0.5; done
sleep 4
cc_shot games-capture-send
key DPAD_CENTER; sleep 3
# Delete asks before the capture goes; Back keeps it and leaves the viewer open
asks0=$(adb logcat -d -s HomeCaptures:I | grep -c "asking to delete")
to_row Delete; key DPAD_CENTER
for _ in $(seq 1 24); do [ "$(adb logcat -d -s HomeCaptures:I | grep -c "asking to delete")" -gt "$asks0" ] && break; sleep 0.5; done
[ "$(adb logcat -d -s HomeCaptures:I | grep -c "asking to delete")" -gt "$asks0" ] || echo "::warning::Delete never asked first"
sleep 4
cc_shot games-capture-delete-ask
key BACK; sleep 3
key BACK; sleep 3
key BACK; sleep 3
# (the recording let go for the rest of the pass, once the Games tab has shown it on: the
# emulator's encoder is software)
overlay replay:off
sleep 2
adb logcat -d -s OsBanner:I | tail -n 3 >> "$OUT/cc-panes.txt"
adb logcat -d -s OsBanner:I | grep -q "shown" || echo "::warning::the connect banner never showed"
sleep 3
# The Control Center's notifications: every banner above left one (the headphones, game mode, the
# controller, the capture). The front page says the newest and how many are new; its page lists
# them, the new ones under their own heading
for page in control:main control:notices; do
  drawn0=$(adb logcat -d -s ControlCenter:I | grep -c "drawn")
  overlay "$page" "AirPods Pro,Erika AirPods,JBL Flip 6"
  for _ in $(seq 1 40); do [ "$(adb logcat -d -s ControlCenter:I | grep -c "drawn")" -gt "$drawn0" ] && break; sleep 0.5; done
  sleep 13
  glass_caught_up 20 > /dev/null || true
  cc_shot "cc-notices-${page#control:}"
  overlay off
  sleep 2
done
adb logcat -d | grep -E "ControlCenter|NeonOverlay|AndroidRuntime" | tail -n 30 > "$OUT/control-log.txt"
echo "--- Control Center log ---"; cat "$OUT/cc-panes.txt" "$OUT/control-log.txt" 2>/dev/null | tail -n 80
adb shell settings delete secure enabled_accessibility_services > /dev/null 2>&1
# (the overlay's windows take a while to leave the slow emulator: run 152 caught one as a grey
# slab over YouTube's first frame)
key BACK; sleep 6
fi

if piece c2; then
# YouTube
# (the looks below are asked through a test hook, which answers only on a box marked for tests)
adb shell setprop debug.neon.ci 1 > /dev/null 2>&1 || true
yt0=$(adb logcat -d -s NeonYouTube:I | grep -c "feed rows")
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" > /dev/null 2>&1
sleep 8
# (until the feed has come, or said it can't: round 29 shot the window before anything was drawn)
for _ in $(seq 1 40); do [ "$(adb logcat -d -s NeonYouTube:I | grep -c "feed rows")" -gt "$yt0" ] && break; adb logcat -d | grep -q "Feed failed" && break; sleep 0.5; done
sleep 5
shot youtube
key DPAD_DOWN DPAD_RIGHT; sleep 3.5
shot youtube-focus
adb shell dumpsys gfxinfo "$PKG" > "$OUT/gfx-all.txt"
# YouTube's looks (box-wide, from the theme picker's YouTube tab): the same screen in each, the focus
# where it was; the ambient look lights the night with the video in focus once a card has it
for look in classic oled tokyo_red synthwave theatre ambient; do
  l0=$(adb logcat -d -s NeonYouTube:I | grep -c "look $look drawn")
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es ytlook "$look" > /dev/null 2>&1
  # (until the look says it has been drawn: round 60 found every shot one look behind its name)
  for _ in $(seq 1 40); do [ "$(adb logcat -d -s NeonYouTube:I | grep -c "look $look drawn")" -gt "$l0" ] && break; sleep 0.5; done
  [ "$(adb logcat -d -s NeonYouTube:I | grep -c "look $look drawn")" -gt "$l0" ] || echo "::warning::YouTube's $look look never said it was drawn"
  sleep 4
  [ "$look" = ambient ] && { key DPAD_RIGHT DPAD_LEFT; sleep 4; }
  # (the first change after the frame-time dump lands seconds late on the 4K emulator: round 45 shot Classic as Deep Blue)
  [ "$look" = classic ] && sleep 6
  shot "youtube-look-$look"
  # (what Home leads with in the two looks that sink the rest: its buttons read there; themes thread, 31 Dec)
  case "$look" in theatre|tokyo_red) key DPAD_UP; sleep 2.5; shot "youtube-lead-$look"; key DPAD_DOWN; sleep 1 ;; esac
done
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es ytlook deep_blue > /dev/null 2>&1
sleep 2
grep -E "Total frames|Janky|percentile" "$OUT/gfx-all.txt" | head -8

# Send to the TV: a link shared from the phone's share menu (an iPhone Shortcut calls
# /api/send?k=KEY&url=<the link as it is>) plays in the OS's own YouTube player, and the box says
# it came from the phone (the banner needs the overlay service, on again for this)
adb shell settings put secure enabled_accessibility_services "$PKG/com.lumera.app.overlay.NeonOverlayService"
sleep 5
adb forward tcp:18765 tcp:8765 > /dev/null
R=http://127.0.0.1:18765
ps="$OUT/phone-send.txt"
pin=$(adb shell am broadcast -a com.neontokyo.tv.PHONE_REMOTE --es do pair 2>/dev/null | tr -d '\r' | sed -n 's/.*pin=\([0-9]\{4\}\).*/\1/p' | head -1)
k=$(curl -s -m 10 -X POST -H 'Content-Type: application/json' -d "{\"pin\":\"$pin\"}" "$R/api/pair" | sed -n 's/.*"k":"\([^"]*\)".*/\1/p')
# (kept apart: key() and quick() loop over $k)
rkey="$k"
if [ -z "$k" ]; then
  fail "send to the TV: pairing with the box's code gave no key"
else
  curl -s -m 10 -H "X-Neon-Key: $k" "$R/api/hello" >> "$ps"; echo >> "$ps"
  sent0=$(adb logcat -d -s PhoneRemote:I | grep -c "link opened")
  drawn0=$(adb logcat -d -s OsBanner:I | grep -c "drawn From your phone")
  r=$(curl -s -m 15 "$R/api/send?k=$k&url=https://youtu.be/dQw4w9WgXcQ?si=neon-ci")
  echo "send: $r" >> "$ps"
  echo "$r" | grep -q '"ok"' || fail "send to the TV: the shared link was not opened ($r)"
  for _ in $(seq 1 30); do [ "$(adb logcat -d -s PhoneRemote:I | grep -c "link opened")" -gt "$sent0" ] && break; sleep 0.5; done
  # (the banner is drawn seconds late on the 4K emulator and stays only a few: round 51's shot came
  # after it had gone, so the shot goes the moment it is drawn)
  for _ in $(seq 1 60); do [ "$(adb logcat -d -s OsBanner:I | grep -c "drawn From your phone")" -gt "$drawn0" ] && break; sleep 0.2; done
  SHOT_NOW=1 shot phone-sent-banner
  adb logcat -d -s OsBanner:I | tail -n 2 >> "$ps"
  sleep 10
  shot phone-sent-player
  # A channel's link by its id opens the channel's page in the OS's YouTube (no lookup needed)
  r=$(curl -s -m 15 "$R/api/send?k=$k&url=https://www.youtube.com/channel/UCBR8-60-B28hp2BmDPdntcQ")
  echo "send a channel: $r" >> "$ps"
  echo "$r" | grep -q '"did":"Opening the channel on YouTube"' || echo "::warning::send to the TV: a channel's link did not open its page ($r)"
  sleep 6
  shot phone-sent-channel
  # A film picked in the phone's search is handed over: its banner stands at the press with the
  # phone's colour and its owner's name, and the poster comes up into it
  hd0=$(adb logcat -d -s OsBanner:I | grep -c "drawn From Adrian"); hp0=$(adb logcat -d -s OsBanner:I | grep -c "picture up")
  r=$(curl -s -m 15 -X POST -H "X-Neon-Key: $k" -H 'Content-Type: application/json' -d '{"q":"stremio:///detail/movie/tt0816692","where":"smart","title":"Interstellar","art":"https://wsrv.nl/?url=images.metahub.space%2Fposter%2Fsmall%2Ftt0816692%2Fimg&w=200&output=jpg","who":"phoneadrian","name":"Adrian"}' "$R/api/search")
  echo "hand over a film: $r" >> "$ps"
  echo "$r" | grep -q '"result":"ok"' || fail "hand over a film: the box did not open it ($r)"
  for _ in $(seq 1 60); do [ "$(adb logcat -d -s OsBanner:I | grep -c "drawn From Adrian")" -gt "$hd0" ] && break; sleep 0.25; done
  for _ in $(seq 1 16); do [ "$(adb logcat -d -s OsBanner:I | grep -c "picture up")" -gt "$hp0" ] && break; sleep 0.25; done
  SHOT_NOW=1 shot phone-handed
  [ "$(adb logcat -d -s OsBanner:I | grep -c "drawn From Adrian")" -gt "$hd0" ] || echo "::warning::hand over a film: its banner never stood"
  [ "$(adb logcat -d -s OsBanner:I | grep -c "picture up")" -gt "$hp0" ] || echo "::warning::hand over a film: its poster never came up"
  adb logcat -d -s OsBanner:I | tail -n 4 >> "$ps"
  sleep 12; shot phone-handed-page
  # (a link it can't open is searched for instead, never an error)
  r=$(curl -s -m 15 -X POST -H "X-Neon-Key: $k" -H 'Content-Type: application/json' -d '{"url":"not a link at all"}' "$R/api/send")
  echo "send text: $r" >> "$ps"
  # The Search tab's results as the phone types (apps, films and series, YouTube): Cinemeta answers
  # the CI, YouTube's servers don't, so films and series are what is checked
  r=$(curl -s -m 25 -H "X-Neon-Key: $k" "$R/api/find?q=interstellar")
  echo "find: $(echo "$r" | head -c 600)" >> "$ps"
  echo "$r" | grep -q '"titles":\[{' || echo "::warning::phone search: no films or series found for interstellar ($(adb logcat -d -s PhoneFind:I | tail -n 2 | tr '\n' ' '))"
  echo "$r" | grep -q '"link":"stremio:///detail/\(movie\|series\)/tt' || echo "::warning::phone search: a title found has no link to open it with"
  # (fc5) the quick answer comes at once with no films, the page's script carries the app's
  # version, and a reminder for a programme the guide doesn't have is refused, not set
  t0=$(date +%s%N)
  rl=$(curl -s -m 10 -H "X-Neon-Key: $k" "$R/api/find?q=interstellar&local=1")
  ms=$(( ($(date +%s%N) - t0) / 1000000 ))
  echo "find quick: ${ms} ms $(echo "$rl" | head -c 200)" >> "$ps"
  echo "$rl" | grep -q '"local":true' || echo "::warning::phone search: the quick answer (local=1) didn't say it is the quick one"
  echo "$rl" | grep -q '"titles"' && echo "::warning::phone search: the quick answer waited for films"
  [ "$ms" -lt 1500 ] || echo "::warning::phone search: the quick answer took ${ms} ms"
  page=$(curl -s -m 10 "$R/")
  echo "$page" | grep -q 'remote.js?v=1"' && echo "::warning::phone page: its script is still ?v=1, a phone keeps an old page after an update"
  rr=$(curl -s -m 10 -X POST -H "X-Neon-Key: $k" -H 'Content-Type: application/json' -d '{"id":"no-such-channel","start":1}' "$R/api/remind")
  echo "remind (no such programme): $rr" >> "$ps"
  echo "$rr" | grep -q '"result":"none"' || echo "::warning::phone reminder: a programme the guide doesn't have gave $rr"
fi
adb forward --remove tcp:18765 > /dev/null 2>&1
adb logcat -d -s PhoneRemote:I | tail -n 12 >> "$ps"
cat "$ps"
adb shell settings delete secure enabled_accessibility_services > /dev/null 2>&1
key BACK; sleep 3

# (screen sharing and the DIAL TV are the SK3's: the Google TV app has Google's own Cast)
if [ -z "$LITE" ]; then
# Screen sharing, built into the box (AirPlay): the screen that says how to pick the box, the
# receiver on offer on the network (mDNS) and answering an iPhone's first question (/info) as an
# Apple TV does; then, with no phone in the emulator, the music, phone-screen and video screens
# from their demo states
ss="$OUT/screen-share.txt"
drawn() { adb logcat -d -s ScreenShare:I | grep -c "drawn $1"; }
share_open() { # demo state, what it draws
  local n; n=$(drawn "$2")
  # (the page isn't exported, so Home opens it: run 285's shell start was refused and every shot
  # was of the screen under it)
  adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es share "${1:-ready}" > /dev/null 2>&1
  for _ in $(seq 1 40); do [ "$(drawn "$2")" -gt "$n" ] && break; sleep 0.5; done
  sleep 3
}
share_open "" ""
for _ in $(seq 1 30); do adb logcat -d -s AirPlayService:I | grep -qE "Server started on port|no native receiver|Native init failed" && break; sleep 0.5; done
sleep 2
shot share-waiting
adb logcat -d -s ScreenShare:I AirPlayService:I NsdServiceManager:I | tail -n 25 >> "$ss"
port=$(adb logcat -d -s AirPlayService:I | sed -n 's/.*Server started on port \([0-9]*\).*/\1/p' | tail -1)
if [ -n "$port" ]; then
  adb logcat -d -s NsdServiceManager:I | grep -q "_airplay._tcp registered" || fail "screen sharing: the box is not on offer on the network (no _airplay._tcp)"
  adb forward tcp:17000 tcp:"$port" > /dev/null
  python3 - > "$OUT/airplay-info.bin" <<'PY' || true
import socket, sys, time
s = socket.create_connection(("127.0.0.1", 17000), timeout=8)
s.sendall(b"GET /info RTSP/1.0\r\nCSeq: 1\r\nX-Apple-ProtocolVersion: 1\r\nUser-Agent: AirPlay/690.7.1\r\n\r\n")
data, end = b"", time.time() + 4
s.settimeout(1)
while time.time() < end:
    try:
        c = s.recv(65536)
    except socket.timeout:
        if data: break
        continue
    if not c: break
    data += c
s.close()
sys.stdout.buffer.write(data)
PY
  head -c 200 "$OUT/airplay-info.bin" | tr -d '\r' | head -n 4 >> "$ss"
  # (the native receiver's own word on the request: run 285 had no answer at all)
  { echo "--- receiver log"; adb logcat -d -s AirPlayNative:V AirPlayService:V | tail -n 80; } >> "$ss"
  grep -a -q "200 OK" "$OUT/airplay-info.bin" || fail "screen sharing: the AirPlay receiver did not answer /info"
  grep -a -q "bplist00" "$OUT/airplay-info.bin" || fail "screen sharing: /info is not the property list an iPhone reads"
  strings "$OUT/airplay-info.bin" | grep -E "^(name|model|features|deviceID|Neon|AppleTV)" | head -12 >> "$ss"
  adb forward --remove tcp:17000 > /dev/null 2>&1
else
  fail "screen sharing: the AirPlay receiver did not start ($(adb logcat -d -s AirPlayService:I | tail -n 3 | tr '\n' ' '))"
fi
sleep 2
share_open music music
shot share-music
share_open mirror mirroring
sleep 2
shot share-mirror
# The phone's Share tab hears it: the box's state names what a phone shares now
if [ -n "${rkey:-}" ]; then
  adb forward tcp:18765 tcp:8765 > /dev/null
  st=$(curl -s -m 8 -H "X-Neon-Key: $rkey" "http://127.0.0.1:18765/api/state")
  adb forward --remove tcp:18765 > /dev/null 2>&1
  echo "phone's state while mirroring: $(echo "$st" | grep -o '"share":{[^}]*}')" >> "$ss"
  echo "$st" | grep -q '"share":{"state":"mirroring"' || echo "::warning::phone Share tab: the box's state did not say a phone's screen shows ($(echo "$st" | head -c 200))"
fi
share_open video video
shot share-video
share_open off ready
adb logcat -d -s ScreenShare:I | tail -n 12 >> "$ss"
# (how long the receiver's stop held the main thread, where it stopped there; 16 ms on the box,
# the speed critic, round 8: the stop was budgeted but never read)
sleep 2
if [ -n "$port" ]; then
  adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es share switch-off > /dev/null 2>&1
  for _ in $(seq 1 20); do adb logcat -d -s AirPlayService:I | grep -q "stop took" && break; sleep 0.5; done
fi
st_ms=$(adb logcat -d -s AirPlayService:I | sed -n 's/.*stop took \([0-9]*\) ms on the main thread.*/\1/p' | tail -n 1)
if [ -n "$st_ms" ]; then echo "receiver stop on the main thread: $st_ms ms" >> "$ss"; else echo "receiver stop on the main thread: no stop logged" >> "$ss"; fi
if [ -n "$port" ] && [ -z "$st_ms" ]; then echo "::warning::screen sharing: turned off in Settings, the receiver logged no stop on the main thread"; fi
[ -n "$port" ] && adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es share switch-on > /dev/null 2>&1
if [ -n "$st_ms" ] && [ "$st_ms" -gt 16 ]; then echo "::warning::screen sharing: the receiver's stop held the main thread $st_ms ms (16 ms on the box)"; fi
cat "$ss"
key BACK; sleep 3

# YouTube from the phone, nothing to install: the box answers as a DIAL TV (the YouTube app lists
# it under Cast, then launches YouTube on it with a pairing code for the box's lounge), and "Link
# with TV code" shows a code YouTube made for the box
yc="$OUT/youtube-cast.txt"
for _ in $(seq 1 20); do adb logcat -d -s DialServer:I | grep -q "HTTP listening" && break; sleep 0.5; done
adb logcat -d -s DialServer:I YtCast:I | tail -n 6 >> "$yc"
adb forward tcp:16790 tcp:56790 > /dev/null
D=http://127.0.0.1:16790
curl -s -m 8 -D "$OUT/dial-dd-head.txt" "$D/dd.xml" > "$OUT/dial-dd.xml" || true
tr -d '\r' < "$OUT/dial-dd-head.txt" | grep -i "^Application-URL" >> "$yc"
grep -o "<friendlyName>[^<]*</friendlyName>" "$OUT/dial-dd.xml" >> "$yc"
grep -qi "^Application-URL: http" "$OUT/dial-dd-head.txt" || fail "YouTube from phones: the DIAL description has no Application-URL"
grep -q "<friendlyName>[^<]" "$OUT/dial-dd.xml" || fail "YouTube from phones: the box has no name in its DIAL description"
st=$(curl -s -m 8 "$D/apps/YouTube")
echo "$st" | grep -o "<state>[a-z]*</state>" >> "$yc"
echo "$st" | grep -q "<state>stopped</state>" || fail "YouTube from phones: the YouTube app's DIAL state is not 'stopped' ($st)"
code=$(curl -s -m 8 -o /dev/null -w '%{http_code}' -X POST -H 'Content-Type: text/plain' -d 'pairingCode=neon-ci-not-a-code&theme=cl&dialLaunch=watch' "$D/apps/YouTube")
echo "launch: $code" >> "$yc"
[ "$code" = 201 ] || fail "YouTube from phones: launching YouTube over DIAL gave $code, not 201"
curl -s -m 8 "$D/apps/YouTube" | grep -o "<state>[a-z]*</state>" >> "$yc"
for _ in $(seq 1 20); do adb logcat -d -s YtCast:I | grep -qE "pairing code refused|phone joined" && break; sleep 0.5; done
adb forward --remove tcp:16790 > /dev/null 2>&1
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez linkphone true > /dev/null 2>&1
for _ in $(seq 1 40); do adb logcat -d -s YtCast:I | grep -qE "link screen drawn|No pairing code" && break; sleep 0.5; done
sleep 3
shot youtube-link-code
adb logcat -d -s YtCast:I DialServer:I LoungeService:E | tail -n 14 >> "$yc"
cat "$yc"
key BACK; sleep 2
fi

# One search for everything: the films and series, the apps, the games (the demo library's PC and
# classic games, played from the search) and what YouTube has, on one page
so="$OUT/search-everything.txt"
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tab games --es games demo > /dev/null 2>&1
sleep 4
key BACK; sleep 1
# (the film app first, past its first start and the profile choice: run 50660744445's search was
# asked for under "Create First Profile" and never came)
adb shell am start -n "$PKG/com.lumera.app.MainActivity" > /dev/null 2>&1
# (waits for the app's first screen, not a fixed 10 s: run 51020487908's intro outlasted them, the
# profile steps were skipped, and the search and the room's Watch it met the welcome instead)
wait_for "Create First Profile\\|Create profile\\|watching\\|Continue\\|Popular\\|Trending\\|Top\\|Type on your phone" 40 || echo "::warning::the film app showed neither its welcome nor its rows in 40 s"
# (the first profile through the app's welcome, as a function: the welcome can come up only
# after the first screen matched; run 51443430508's search and the room's Watch it met "What
# should we call you?" with no profile made)
first_profile() {
  # (the welcome's button takes the focus with the first key, so OK may need saying twice: run
  # 285's one press only lit it, and the rest of the steps typed into the welcome)
  screen_has "call you" || for _ in 1 2 3; do key DPAD_CENTER; wait_for "call you" 6 && break; done
  sleep 3
  for i in 1 2 3; do
    adb shell input text "Adrian"; sleep 2
    screen_has 'text="Adrian"' && break
    sleep 2
  done
  key ENTER; sleep 2
  screen_has "Enter Name" && { key ENTER; sleep 2; }
  key DPAD_CENTER; sleep 2
  key DPAD_CENTER; sleep 4
  screen_has "Create First Profile\\|Create profile\\|call you" && echo "::warning::the film app's first profile was not made: $(adb shell cat /sdcard/ui.xml 2>/dev/null | grep -o 'text="[^"]\+"' | head -n 6 | tr '\n' ' ')"

}
if screen_has "Create First Profile\\|Create profile\\|call you"; then first_profile; fi
wait_for "Create First Profile\\|Create profile\\|call you\\|Continue\\|Popular\\|Trending" 15 || true
if screen_has "Create First Profile\\|Create profile\\|call you"; then first_profile; fi
# (its search, left open by the link it couldn't open, is the app up too: OK there typed an "a")
screen_has "Continue\\|Popular\\|Trending\\|Top\\|Type on your phone" || { key DPAD_CENTER; sleep 4; }
wait_for "Continue\\|Popular\\|Trending\\|Top\\|Search" 40 || echo "::warning::the film app showed no rows before the search"
n0=$(adb logcat -d -s OsSearch:I | grep -c "youtube:")
adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_search mario > /dev/null 2>&1
for _ in $(seq 1 40); do [ "$(adb logcat -d -s OsSearch:I | grep -c "youtube:")" -gt "$n0" ] && break; sleep 0.5; done
sleep 4
shot search-everything
adb logcat -d -s OsSearch:I | grep -E "apps:|games:|youtube:" | tail -n 4 >> "$so"
adb logcat -d -s RetroLibrary:I NeonRetro:I | grep "demo " | tail -n 2 >> "$so"
grep -q "games:.*Mario" "$so" || echo "::warning::the one search found no Mario game in the demo library"
grep -qE "youtube: [1-9]" "$so" || echo "::warning::the one search showed nothing from YouTube"
# Out onto the results and down to YouTube's row
for _ in 1 2 3 4 5 6; do adb shell input keyevent DPAD_RIGHT; sleep 0.4; done
sleep 1
key DPAD_DOWN; sleep 2
shot search-everything-youtube
cat "$so"
key BACK; sleep 2

# Connect your phone: one code for the remote, typing, links and the room; a phone opening the
# remote (its live stream of the TV's state) shows as connected on the sheet
pc="$OUT/phone-connect.txt"
c0=$(adb logcat -d -s PhoneConnect:I | grep -c "drawn")
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es panel phone > /dev/null 2>&1
for _ in $(seq 1 40); do [ "$(adb logcat -d -s PhoneConnect:I | grep -c "drawn")" -gt "$c0" ] && break; sleep 0.5; done
sleep 3
shot phone-connect
# The page by name: the box answers to neontokyo.local (multicast DNS). A plain resolver's
# question from the emulator's own shell gets its answer back to it alone, with the box's address.
{ echo "--- neontokyo.local"; adb logcat -d -s LocalName:I NetChange:I | tail -n 8; } >> "$pc"
if adb logcat -d -s LocalName:I | grep -q "answering for neontokyo.local"; then
  adb exec-out sh -c "(printf '\022\064\000\000\000\001\000\000\000\000\000\000\011neontokyo\005local\000\000\001\000\001'; sleep 2) | timeout 4 nc -u 224.0.0.251 5353" > "$OUT/local-name.bin" 2>/dev/null || true
  echo "answer from the shell: $(od -An -tx1 "$OUT/local-name.bin" | tr -d '\n' | head -c 200)" >> "$pc"
  # (nc's socket belongs to the group's address, so the box's answer, sent from its own, may never
  # reach it: that the box took the question and told the asker is as good)
  adb logcat -d -s LocalName:I | grep "told .* where neontokyo" | tail -n 2 >> "$pc"
  grep -a -q neontokyo "$OUT/local-name.bin" || adb logcat -d -s LocalName:I | grep -q "told .* where neontokyo" || echo "::warning::neontokyo.local: a question from the emulator's shell got no answer (nc or multicast in the emulator, or the name)"
else
  echo "::warning::neontokyo.local: the box does not answer to its name ($(adb logcat -d -s LocalName:W | tail -n 1))"
fi
adb forward tcp:18765 tcp:8765 > /dev/null
if [ -n "$rkey" ]; then
  j0=$(adb logcat -d -s PhoneConnect:I | grep -c "a phone joined")
  (curl -s -N -m 12 -H "X-Neon-Key: $rkey" "http://127.0.0.1:18765/api/events" > /dev/null 2>&1 &)
  for _ in $(seq 1 30); do [ "$(adb logcat -d -s PhoneConnect:I | grep -c "a phone joined")" -gt "$j0" ] && break; sleep 0.5; done
  sleep 2
  shot phone-connect-joined
  adb logcat -d -s PhoneConnect:I | grep -q "a phone joined" || echo "::warning::connect your phone: a phone opening the remote did not show as connected"
fi
# The focus starts on the first row that acts (start the room); Down goes to the next (turn
# sharing on), the rows that act (the room, sharing, the TV code) being all the sheet offers
key DPAD_DOWN; sleep 2
shot phone-connect-row
adb logcat -d -s PhoneConnect:I PhoneRemote:I | tail -n 6 >> "$pc"
cat "$pc"
key BACK; sleep 3
# The phone's arrows in another app: on the box the Siri Remote's bridge (the shell user, from the
# Magisk module at boot) presses them into whatever is in front; here it runs in its simulation
# (no Bluetooth), started as the box's module starts it, and Android's Settings is in front
if [ -n "$rkey" ]; then
  apk=$(adb shell pm path "$PKG" | head -1 | cut -d: -f2 | tr -d '\r')
  # its engine as the box's module leaves it, from the test APK's emulator libraries (the box's
  # APK carries only arm64)
  if unzip -p "$APK" lib/x86_64/libneon_siri.so > "$OUT/.siri.so" 2>/dev/null && [ -s "$OUT/.siri.so" ]; then
    adb shell mkdir -p /data/local/tmp/neon-siri > /dev/null 2>&1
    adb push "$OUT/.siri.so" /data/local/tmp/neon-siri/libneon_siri.so > /dev/null 2>&1
  else
    echo "::warning::phone remote: no x86_64 Siri engine in the test APK for the bridge"
  fi
  rm -f "$OUT/.siri.so"
  adb shell "cd /data/local/tmp; CLASSPATH=$apk setsid app_process /system/bin com.lumera.app.siri.SiriBridge $PKG sim > /data/local/tmp/neon-siri.log 2>&1 < /dev/null &" > /dev/null 2>&1
  sleep 4
  # (the screen awake first: runs 806 and 813 had it asleep by here, Settings came up behind the
  # sleep, the phone's first arrow only woke the box and Home was in front for the typing)
  adb shell input keyevent KEYCODE_WAKEUP; sleep 1
  adb shell am start -a android.settings.SETTINGS > /dev/null 2>&1
  sleep 4
  adb shell dumpsys activity activities 2>/dev/null | grep -m1 -E "topResumedActivity|mResumedActivity" | tr -d '\r' | sed 's/^ */in front for the bridge: /' >> "$pc"
  # (a bridge just started on a slow emulator answers late: the first key is pressed until it does)
  for i in $(seq 1 8); do
    r=$(curl -s -m 8 -X POST -H "X-Neon-Key: $rkey" -H 'Content-Type: application/json' -d '{"key":"down"}' "http://127.0.0.1:18765/api/key"); echo "$r" >> "$pc"
    case "$r" in *'"ok"'*) break ;; esac
    sleep 3
  done
  for k in down up; do
    curl -s -m 8 -X POST -H "X-Neon-Key: $rkey" -H 'Content-Type: application/json' -d "{\"key\":\"$k\"}" "http://127.0.0.1:18765/api/key" >> "$pc"; echo >> "$pc"
    sleep 1
  done
  adb shell cat /data/local/tmp/neon-siri.log 2>/dev/null | tail -n 6 >> "$pc"
  adb shell cat /data/local/tmp/neon-siri.log 2>/dev/null | grep -q "key 20 from the phone: ok" \
    || fail "phone remote: the arrows did not reach another app through the bridge ($(adb shell cat /data/local/tmp/neon-siri.log 2>/dev/null | grep -E 'from the phone|crashed|running' | tail -n 1 | tr -d '\r'))"
  # The phone's keyboard in an app with no text field (Settings here, Netflix's letter grid on
  # the box): the bridge presses the letters, then deletes them again as the line empties
  curl -s -m 10 -X POST -H "X-Neon-Key: $rkey" -H 'Content-Type: application/json' -d '{"text":"neon","submit":false}' "http://127.0.0.1:18765/api/text" >> "$pc"; echo >> "$pc"
  sleep 1
  curl -s -m 10 -X POST -H "X-Neon-Key: $rkey" -H 'Content-Type: application/json' -d '{"text":"","submit":false}' "http://127.0.0.1:18765/api/text" >> "$pc"; echo >> "$pc"
  sleep 1
  adb shell cat /data/local/tmp/neon-siri.log 2>/dev/null | grep -E "^type from the phone" | tail -n 2 >> "$pc"
  adb shell cat /data/local/tmp/neon-siri.log 2>/dev/null | grep -q "type from the phone (4 letters, 0 deletes): ok" \
    || echo "::warning::phone keyboard: letters did not reach an app with no text field through the bridge ($(adb logcat -d -s PhoneRemote:I | grep 'typed through' | tail -n 1 | tr -d '\r'))"
  # OK held on the phone's pad reaches the app in front too (the bridge's one held key)
  curl -s -m 8 -X POST -H "X-Neon-Key: $rkey" -H 'Content-Type: application/json' -d '{"key":"okhold"}' "http://127.0.0.1:18765/api/key" >> "$pc"; echo >> "$pc"
  sleep 1
  adb shell cat /data/local/tmp/neon-siri.log 2>/dev/null | grep -q "hold 23 from the phone: ok" \
    || echo "::warning::phone remote: OK held did not reach another app through the bridge ($(adb shell cat /data/local/tmp/neon-siri.log 2>/dev/null | grep -E 'hold|crashed' | tail -n 1 | tr -d '\r'))"
  # A sleeping box wakes for the phone, as for a remote (on the box the TV comes on with it over
  # HDMI-CEC): the emulator sleeps, the phone presses a key, the bridge's Wake key wakes it
  wakefulness() { adb shell dumpsys power 2>/dev/null | tr -d '\r' | sed -n 's/.*mWakefulness=\([A-Za-z]*\).*/\1/p' | head -n 1; }
  adb shell input keyevent KEYCODE_SLEEP > /dev/null 2>&1; sleep 3
  slept=$(wakefulness)
  r=$(curl -s -m 10 -X POST -H "X-Neon-Key: $rkey" -H 'Content-Type: application/json' -d '{"key":"up"}' "http://127.0.0.1:18765/api/key")
  sleep 3
  woke=$(wakefulness)
  { echo "wake: asleep as '$slept', after a key from the phone '$woke' ($r)"; adb logcat -d -s WakeTv:I | tail -n 3; } >> "$pc"
  if [ "$slept" != Awake ] && [ "$woke" != Awake ]; then echo "::warning::phone wake: a key from the phone left the sleeping box $woke"; fi
  # (awake and unlocked again whatever happened, for the steps after)
  adb shell input keyevent KEYCODE_WAKEUP > /dev/null 2>&1; sleep 1
  adb shell wm dismiss-keyguard > /dev/null 2>&1; sleep 1
  adb shell "pkill -f com.lumera.app.siri.SiriBridge" > /dev/null 2>&1
  # The sleep timer from a phone's own button: set, told back with its minutes, and off again (the
  # Control Center keeps it, so the overlay service is on for as long as this takes; off, the phone is told so)
  ask_() { curl -s -m 15 -X POST -H "X-Neon-Key: $rkey" -H 'Content-Type: application/json' -d "$2" "http://127.0.0.1:18765/api/$1"; }
  told_() { curl -s -m 8 -H "X-Neon-Key: $rkey" "http://127.0.0.1:18765/api/state"; }
  adb shell settings put secure enabled_accessibility_services "$PKG/com.lumera.app.overlay.NeonOverlayService"; adb shell settings put secure accessibility_enabled 1
  for _ in $(seq 1 40); do told_ | grep -q '"service":true' && break; sleep 1; done; sleep 3
  tm=$(ask_ timer '{"min":30}'); ts=
  for _ in $(seq 1 20); do ts=$(told_ | grep -o '"timer":[0-9]*'); [ -n "$ts" ] && break; sleep 1; done
  echo "sleep timer from the phone: $tm, told back $ts" >> "$pc"
  [ -n "$ts" ] || fail "the phone's sleep timer was not set ($tm)"
  ask_ timer '{"min":0}' > /dev/null; ts=on
  for _ in $(seq 1 20); do ts=$(told_ | grep -o '"timer":[0-9]*'); [ -z "$ts" ] && break; sleep 1; done
  [ -z "$ts" ] || fail "the phone's sleep timer did not go off ($ts)"
  adb shell settings delete secure enabled_accessibility_services > /dev/null 2>&1; sleep 2
  # "Share my screen" from the phone: an Android phone on a box with no Miracast receiver (the
  # emulator has no com.rockchip.wfd) is told what works instead; an iPhone gets the TV's page
  ra=$(curl -s -m 15 -X POST -H "X-Neon-Key: $rkey" -H 'Content-Type: application/json' -d '{"phone":"android"}' "http://127.0.0.1:18765/api/share")
  echo "share from an Android phone: $ra" >> "$pc"
  echo "$ra" | grep -q '"result":"none"' && echo "$ra" | grep -q "YouTube" \
    || fail "share my screen: an Android phone with no receiver was not told what works ($ra)"
  # (from Home: with Android's own Settings left in front by the step before, the page came first when
  # Home did, and lay over the guest at the door: runs 1115 and 1121)
  adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tide night > /dev/null 2>&1
  for _ in $(seq 1 30); do adb shell dumpsys activity activities 2>/dev/null | grep -m 1 mResumedActivity | grep -q NeonHomeActivity && break; sleep 1; done; sleep 2
  s0=$(adb logcat -d -s ScreenShare:I | grep -c "drawn ready")
  ri=$(curl -s -m 15 -X POST -H "X-Neon-Key: $rkey" -H 'Content-Type: application/json' -d '{"phone":"iphone"}' "http://127.0.0.1:18765/api/share")
  echo "share from an iPhone: $ri" >> "$pc"
  echo "$ri" | grep -q '"result":"ok"' || fail "share my screen: an iPhone's ask did not open the TV's page ($ri)"
  for _ in $(seq 1 90); do [ "$(adb logcat -d -s ScreenShare:I | grep -c "drawn ready")" -gt "$s0" ] && break; sleep 0.5; done
  [ "$(adb logcat -d -s ScreenShare:I | grep -c "drawn ready")" -gt "$s0" ] || {
    echo "::warning::share my screen: the TV's page for an iPhone was not drawn"
    { echo "not drawn: in front $(adb shell dumpsys activity activities 2>/dev/null | grep -m 1 mResumedActivity | tr -d '\r')"; adb logcat -d -s ScreenShare:I | tail -n 8; } >> "$pc"
  }
  key BACK; sleep 2
  # (a Back given while the emulator's picture stood still went to nobody, and the page then lay
  # over Home for every picture the phone sent: run 52977254145)
  for _ in 1 2 3; do
    adb shell dumpsys activity activities 2>/dev/null | grep -m 1 mResumedActivity | grep -q "neontokyo.*NeonHomeActivity" && break
    adb shell dumpsys activity activities 2>/dev/null | grep -m 1 mResumedActivity | grep -q "$PKG" || break
    anr_wait; key BACK; sleep 4
  done
  # Neon Home back in front as the box has it (the emulator's Home key goes to its own launcher:
  # run 51073638718's room then never opened from the phone)
  adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tide night > /dev/null 2>&1; sleep 4
  # A picture from the phone for the wall: it comes up as a print while Home's picture is made of
  # it, hangs there, and Home is as it was when the phone takes it down again
  python3 -c 'import PIL' 2> /dev/null || timeout 120 pip install -q --break-system-packages pillow || true
  pd=$(mktemp -d); timeout 120 python3 "$(dirname "$0")/album-photos.py" "$pd" 8 > /dev/null 2>&1
  pic=$(python3 -c "
import glob,sys
from PIL import Image
a=[f for f in sorted(glob.glob(sys.argv[1]+'/*.jpg')) if Image.open(f).size[0]>=3840 and Image.open(f).size[0]>Image.open(f).size[1]*1.3]
print(a[0] if a else sys.argv[2])" "$pd" "$(dirname "$0")/photo-fixture.jpg"); [ -s "$pic" ] || pic="$(dirname "$0")/photo-fixture.jpg"
  rp=$(curl -s -m 60 -H "Expect:" -H "X-Neon-Key: $rkey" -H "Content-Type: application/octet-stream" -H "X-Name: $(basename "$pic")" --data-binary @"$pic" "http://127.0.0.1:18765/api/photo")
  pid_=$(echo "$rp" | sed -n 's/.*"id":"\([0-9a-f]*\)".*/\1/p')
  echo "a picture for the wall: $(basename "$pic") $rp" >> "$pc"
  if [ -z "$pid_" ]; then fail "a picture from the phone was not taken in ($rp)"; else
    curl -s -m 30 -X POST -H "X-Neon-Key: $rkey" -H 'Content-Type: application/json' -d "{\"id\":\"$pid_\",\"who\":\"phoneadrian\",\"name\":\"Adrian\"}" "http://127.0.0.1:18765/api/wall" > /tmp/wall.txt 2>&1 & wallp=$!
    sleep 2; SHOT_NOW=1 shot phone-wall-print
    SHOT_NOW=1 shot phone-wall-print-2
    wait "$wallp"; cat /tmp/wall.txt >> "$pc"; echo >> "$pc"
    grep -q '"result":"ok"' /tmp/wall.txt || fail "the phone's picture was not hung on Home ($(cat /tmp/wall.txt))"
    for _ in $(seq 1 90); do adb logcat -d -s PhotoArrival:I | grep -q "the print is gone" && break; sleep 1; done
    sleep 14; shot phone-wall-hung
    rw=$(curl -s -m 30 -X POST -H "X-Neon-Key: $rkey" -H 'Content-Type: application/json' -d '{"off":true}' "http://127.0.0.1:18765/api/wall")
    echo "taken down: $rw" >> "$pc"
    echo "$rw" | grep -q '"result":"ok"' || fail "the phone's picture could not be taken down again ($rw)"
    adb logcat -d -s PhotoArrival:I | tail -n 4 >> "$pc"
    sleep 6
  fi
  # (nothing may lie over Home here)
  for _ in 1 2 3; do
    adb shell dumpsys activity activities 2>/dev/null | grep -m 1 mResumedActivity | grep -q NeonHomeActivity && break
    adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tide night > /dev/null 2>&1; sleep 5
  done
  # A guest's phone scans tonight's code and rings: the round window at Home's edge, OK lets them in
  # and they are a small light along Home's foot; another one is let in from a phone of the house
  ask() { curl -s -m 15 -X POST -H "X-Neon-Key: $3" -H 'Content-Type: application/json' -d "$2" "http://127.0.0.1:18765/api/$1"; }
  door_log() { for _ in $(seq 1 60); do [ "$(adb logcat -d -s HomeDoor:I | grep -c "$1")" -ge "$2" ] && return 0; sleep 0.5; done; return 1; }
  g=$(curl -s -m 15 -H "X-Neon-Key: $rkey" "http://127.0.0.1:18765/api/invite?guest=1" | sed -n 's/.*#g\(=\|\\u003d\)\([a-z0-9]*\).*/\2/p')
  if [ -z "$g" ]; then fail "no code for a guest"; else
    ask knock '{"g":"yesterday","who":"emmasphone1","name":"Emma"}' "" | grep -q '"old"' || fail "the door: a wrong code rings"
    rk=$(ask knock "{\"g\":\"$g\",\"who\":\"emmasphone1\",\"name\":\"Emma\"}" ""); echo "at the door: $rk" >> "$pc"
    gid=$(echo "$rk" | sed -n 's/.*"id":"\([^"]*\)".*/\1/p')
    # (their page asks every second; one that stops asking has left the door)
    ( for _ in $(seq 1 90); do ask knock "{\"id\":\"$gid\"}" "" > /tmp/door.txt; grep -q '"in"' /tmp/door.txt && break; sleep 1; done ) & askp=$!
    door_log "the window is up" 1 || fail "the door: no window at Home's edge"
    sleep 4; SHOT_NOW=1 shot phone-door-window
    adb shell input keyevent 23
    SHOT_NOW=1 shot phone-door-in
    # (on the slow emulator the press can land in the window that is just leaving: said again once,
    # with what was in front written down; a door that won't open at all still fails)
    door_log "light is at Home" 1 || {
      echo "the door, OK not taken: $(adb shell dumpsys window 2>/dev/null | grep -m 1 mCurrentFocus | tr -d '\r')" >> "$pc"; adb logcat -d -s HomeDoor:I PhoneGuests:I | tail -n 5 >> "$pc"
      echo "::warning::the door: the first OK wasn't taken (see phone-connect.txt)"
      adb shell input keyevent 23; door_log "light is at Home" 1 || fail "the door: OK didn't let the guest in"; }
    sleep 2; SHOT_NOW=1 shot phone-door-light
    wait "$askp"; gk=$(sed -n 's/.*"k":"\([^"]*\)".*/\1/p' /tmp/door.txt)
    [ -n "$gk" ] || fail "the door: the guest never got a key ($(cat /tmp/door.txt))"
    ask wall '{"off":true}' "$gk" | grep -q '"guest"' || fail "the door: a guest may change the wall"
    ( curl -s -m 60 "http://127.0.0.1:18765/api/events?k=$gk" > /dev/null ) & evp=$!
    # (this one took a picture of himself at the door: a small square, as the phone's page makes it)
    fc=$(python3 -c "
import base64,io,sys
from PIL import Image
i=Image.open(sys.argv[1]).convert('RGB');n=min(i.size);x=(i.size[0]-n)//2
b=io.BytesIO();i.crop((x,0,x+n,n)).resize((192,192)).save(b,'JPEG',quality=55);print(base64.b64encode(b.getvalue()).decode())" "$pic")
    rk=$(ask knock "{\"g\":\"$g\",\"who\":\"johansphone\",\"name\":\"Johan\",\"pic\":\"$fc\"}" ""); gid2=$(echo "$rk" | sed -n 's/.*"id":"\([^"]*\)".*/\1/p')
    ( for _ in $(seq 1 90); do ask knock "{\"id\":\"$gid2\"}" "" | grep -q '"in"' && break; sleep 1; done ) & askp=$!
    door_log "the window is up" 2 || fail "the door: the second guest has no window"
    sleep 3; SHOT_NOW=1 shot phone-door-face; adb shell input keyevent 20
    sleep 4; SHOT_NOW=1 shot phone-door-aside
    ask door "{\"id\":\"$gid2\",\"yes\":true}" "$rkey" | grep -q '"ok"' || fail "the door: the house's phone couldn't let them in"
    door_log "light is at Home" 2; sleep 9; SHOT_NOW=1 shot phone-door-two
    kill "$askp" 2> /dev/null
    for i in "$gid" "$gid2"; do ask door "{\"bye\":\"$i\"}" "$rkey" > /dev/null; done
    kill "$evp" 2> /dev/null; adb logcat -d -s HomeDoor:I PhoneGuests:I | tail -n 12 >> "$pc"
    sleep 5; key DPAD_UP
  fi
  # The sound goes along: a film plays in the film app, a phone takes its sound with the living room
  # quiet (a stream without an end, AAC), the TV says whose it is, and volume up brings it back
  sp=/tmp/soundfilm; mkdir -p "$sp"
  command -v ffmpeg > /dev/null || timeout 200 sudo apt-get install -y -qq ffmpeg > /dev/null 2>&1 || { timeout 100 sudo apt-get update -qq > /dev/null 2>&1; timeout 200 sudo apt-get install -y -qq ffmpeg > /dev/null 2>&1; }
  # (a picture drifting by, where the test card hid what the TV says over it: critic round 68)
  still=$(ls "$pd"/*.jpg 2> /dev/null | head -n 1); look=(-f lavfi -i "testsrc2=s=960x540:r=24:d=240")
  [ -n "$still" ] && look=(-loop 1 -framerate 12 -i "$still")
  ffmpeg -hide_banner -loglevel error -y "${look[@]}" -f lavfi -i "sine=f=660:r=44100:d=240" -t 240 -vf "scale=1380:776:force_original_aspect_ratio=increase,crop=1280:720:x='(iw-1280)*min(t/240,1)'" -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a aac -ac 2 -movflags +faststart "$sp/kitchen.mp4" 2>> "$pc"
  if [ -s "$sp/kitchen.mp4" ]; then
    (cd "$sp" && exec python3 -m http.server 8094 --bind 127.0.0.1) > /dev/null 2>&1 & ksrv=$!
    adb reverse tcp:8094 tcp:8094 > /dev/null
    # (what plays is told only to an app allowed to hear it: the box's setup gives it that, this emulator had not)
    adb shell cmd notification allow_listener "$PKG/com.lumera.app.launcher.NowPlayingListener" >> "$pc" 2>&1
    n0=$(adb logcat -d -s NeonStart:I | grep -c "done")
    adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_play "http://localhost:8094/kitchen.mp4" > /dev/null 2>&1
    for _ in $(seq 1 90); do [ "$(adb logcat -d -s NeonStart:I | grep -c "done")" -gt "$n0" ] && break; sleep 1; done
    sleep 6
    st=$(curl -s -m 8 -H "X-Neon-Key: $rkey" "http://127.0.0.1:18765/api/state"); echo "a film plays: $st" >> "$pc"
    # what the phone's lock screen is told of it: the film, where it is, and its picture; a pause from there
    # is heard, and nobody without a key is told (phone/, PhoneCard)
    card_() { curl -s -N -m 4 -H "X-Neon-Key: $1" "http://127.0.0.1:18765/api/card" | grep -m1 '^data: '; }
    for _ in $(seq 1 10); do cd_=$(card_ "$rkey"); echo "$cd_" | grep -q '"on":true' && break; sleep 2; done; echo "the phone's card: $cd_" >> "$pc"
    echo "$cd_" | grep -q '"on":true' || echo "::warning::the film on the phone's card never ran"
    echo "$cd_" | grep -q '"kind":"film"' || fail "the phone's lock screen card says nothing of the film: $cd_"
    aid=$(echo "$cd_" | sed -n 's/.*"art":"\([0-9a-f]*\)".*/\1/p')
    if [ -n "$aid" ]; then
      curl -s -m 20 -H "X-Neon-Key: $rkey" "http://127.0.0.1:18765/api/art?id=$aid" > /tmp/card-art.jpg
      echo "its picture: $(file -b /tmp/card-art.jpg | cut -c1-120), $(stat -c %s /tmp/card-art.jpg) bytes" >> "$pc"
      file -b /tmp/card-art.jpg | grep -q JPEG || echo "::warning::the card's picture is no JPEG"
    else echo "::warning::the phone's card has no picture (the film's own had not come)"; fi
    card_ "nobody" | grep -q '"title"' && fail "a phone without a key was told what plays"
    curl -s -m 8 -X POST -H "X-Neon-Key: $rkey" -H 'Content-Type: application/json' -d '{"key":"pause"}' "http://127.0.0.1:18765/api/key" >/dev/null
    paused_() { for _ in $(seq 1 12); do sleep 1; cp_=$(card_ "$rkey"); echo "$cp_" | grep -q '"on":false' && { echo "paused: $cp_" >> "$pc"; return 0; }; done; echo "not paused: $cp_" >> "$pc"; return 1; }
    paused_ || fail "pause on the phone's card did not pause the film"
    curl -s -m 8 -X POST -H "X-Neon-Key: $rkey" -H 'Content-Type: application/json' -d '{"key":"play"}' "http://127.0.0.1:18765/api/key" >/dev/null; sleep 2
    echo "$st" | grep -q '"sound":true' || fail "the sound can't go along while a film plays"
    (curl -s -N -m 55 "http://127.0.0.1:18765/api/sound?k=$rkey&who=phoneadrian&name=Adrian&quiet=1" > "$sp/took.aac" 2>/dev/null &)
    # (the state first: run 1105's picture took so long that the phone had hung up before the TV was asked)
    hush=; for _ in $(seq 1 12); do st=$(curl -s -m 8 -H "X-Neon-Key: $rkey" "http://127.0.0.1:18765/api/state"); echo "$st" | grep -q '"quiet":true' && { hush=1; break; }; sleep 1; done
    echo "while the sound is out: $st" >> "$pc"; [ -n "$hush" ] || fail "the living room isn't quiet while the sound is out"
    for _ in $(seq 1 20); do adb logcat -d -s OsBanner:I | grep -q "drawn The sound went" && break; sleep 0.25; done
    SHOT_NOW=1 shot phone-sound-along
    adb shell input keyevent 24; sleep 1
    curl -s -m 8 -H "X-Neon-Key: $rkey" "http://127.0.0.1:18765/api/state" | grep -q '"quiet":true' && echo "::warning::volume up didn't bring the TV's sound back (a key from adb passes the overlay by: the phone's is tried)"
    ask key '{"key":"volup"}' "$rkey" > /dev/null; sleep 1
    curl -s -m 8 -H "X-Neon-Key: $rkey" "http://127.0.0.1:18765/api/state" | grep -q '"quiet":true' && fail "volume up on the phone didn't bring the TV's sound back"
    for _ in $(seq 1 70); do adb logcat -d -s PhoneSound:I | grep -q "the sound is back from" && break; sleep 1; done
    adb logcat -d -s PhoneSound:I | tail -n 8 >> "$pc"
    adb logcat -d -s PhoneSound:I | grep -q "the sound is back from" || fail "a phone that hung up still has the sound"
    # (what came is a sound, the film's own tone, as long as it was listened to)
    said=$(ffmpeg -hide_banner -i "$sp/took.aac" -af "highpass=f=560,lowpass=f=760,astats=metadata=0" -f null - 2>&1)
    long=$(echo "$said" | sed -n 's/.*time=00:00:\([0-9]*\).*/\1/p' | tail -1); loud=$(echo "$said" | sed -n 's/.*RMS level dB: \([-0-9a-z.]*\).*/\1/p' | tail -1)
    echo "the sound that went along: $(stat -c %s "$sp/took.aac") bytes, ${long:-0} s, the tone at ${loud:-none} dB" >> "$pc"
    [ "$((10#${long:-0}))" -ge 15 ] || fail "the sound that went along is ${long:-0} s of 55"
    awk -v d="${loud:--inf}" 'BEGIN { exit !(d + 0 > -40 && d !~ /inf/) }' || fail "the film's tone isn't in the sound that went along (${loud:-none} dB)"
    # A YouTube video a phone sends by its link alone: YouTube gives a cloud address no streams, so the
    # same film plays in their place (YouTubeActivity's stand-in); the name is found while it opens and
    # the thumbnail is YouTube's own. The phone's lock screen says both (phone/, PhoneCard)
    adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es standin http://localhost:8094/kitchen.mp4 > /dev/null 2>&1; sleep 6
    ys0=$(adb logcat -d -s NeonYouTube:I | grep -c "stand-in for")
    r=$(curl -s -m 15 "http://127.0.0.1:18765/api/send?k=$rkey&url=https://youtu.be/aqz-KE-bpKQ"); echo "a video from the phone: $r" >> "$pc"
    for _ in $(seq 1 60); do [ "$(adb logcat -d -s NeonYouTube:I | grep -c "stand-in for")" -gt "$ys0" ] && break; sleep 1; done
    for _ in $(seq 1 15); do cy=$(card_ "$rkey"); echo "$cy" | grep -q '"kind":"youtube"' && echo "$cy" | grep -q '"on":true' && break; sleep 2; done
    echo "the phone's card of the video: $cy" >> "$pc"
    SHOT_NOW=1 shot phone-card-video
    if echo "$cy" | grep -q '"kind":"youtube"'; then
      echo "$cy" | grep -q '"on":true' || echo "::warning::the video on the phone's card never ran: $cy"
      echo "$cy" | grep -qi 'Big Buck Bunny' || echo "::warning::the phone's card doesn't know the video's name: $cy"
      ay=$(echo "$cy" | sed -n 's/.*"art":"\([0-9a-f]*\)".*/\1/p')
      curl -s -m 20 -H "X-Neon-Key: $rkey" "http://127.0.0.1:18765/api/art?id=$ay" > /tmp/card-yt.jpg
      echo "its thumbnail: $(file -b /tmp/card-yt.jpg | cut -c1-160), $(stat -c %s /tmp/card-yt.jpg) bytes" | tee -a "$pc"
      if file -b /tmp/card-yt.jpg | grep -q JPEG; then cp /tmp/card-yt.jpg "$OUT/phone-card-video-thumb.jpg"; else fail "the phone's card has no thumbnail of the YouTube video"; fi
      ask key '{"key":"pause"}' "$rkey" > /dev/null
      paused_ || fail "pause on the phone's card did not pause the YouTube video"
    elif [ "$(adb logcat -d -s NeonYouTube:I | grep -c "stand-in for")" -gt "$ys0" ]; then
      adb logcat -d -s NeonYouTube:I NowPlaying:V | tail -n 30 >> "$pc"; adb shell dumpsys media_session 2> /dev/null | head -n 60 >> "$pc"
      fail "a YouTube video plays and the phone's card says nothing of it: $cy"
    else echo "::warning::the YouTube stand-in never played"; fi
    kill "$ksrv" 2> /dev/null; adb reverse --remove tcp:8094 > /dev/null 2>&1
    key BACK BACK; adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" > /dev/null 2>&1; sleep 10
  else
    echo "::warning::no test film for the sound that goes along"
  fi
  # Three phones send at once: each one's prints slide in from its own side of the TV, in its own
  # colour, and once nobody has sent for a while they find their places over the whole screen
  lay() { # who, picture
    curl -s -m 60 -H "Expect:" -H "X-Neon-Key: $rkey" -H "X-Who: $1" -H "X-Owner: ${3:-}" -H "X-Table: 1" -H "Content-Type: application/octet-stream" -H "X-Name: $(basename "$2")" --data-binary @"$2" "http://127.0.0.1:18765/api/photo"
  }
  mapfile -t pics < <(ls "$pd"/*.jpg 2> /dev/null)
  if [ "${#pics[@]}" -ge 6 ]; then
    t0=$(adb logcat -d -s PhotoTable:I | grep -c "in place")
    rt=$(lay phoneadrian "${pics[0]}" Adrian); echo "on the table: $rt" >> "$pc"
    echo "$rt" | grep -q '"table":true' || fail "a phone's picture was not laid on the table ($rt)"
    for _ in $(seq 1 60); do adb logcat -d -s PhotoTable:I | grep -q "the table is up" && break; sleep 0.5; done
    lay phonesecond "${pics[1]}" Mum > /dev/null; lay phonesthird "${pics[2]}" > /dev/null; lay phoneadrian "${pics[3]}" Adrian > /dev/null
    lay phonesecond "${pics[4]}" Mum > /dev/null
    SHOT_NOW=1 shot phone-table-prints
    for _ in $(seq 1 80); do [ "$(adb logcat -d -s PhotoTable:I | grep -c "in place")" -gt "$t0" ] && break; sleep 0.5; done
    SHOT_NOW=1 shot phone-table-moving
    sleep 10; shot phone-table-collage
    lay phonesthird "${pics[5]}" > /dev/null; sleep 4; SHOT_NOW=1 shot phone-table-one-more
    sleep 22; shot phone-table-collage-2
    adb logcat -d -s PhotoTable:I | tail -n 12 >> "$pc"
    [ "$(adb logcat -d -s PhotoTable:I | grep -c "in place")" -gt "$t0" ] || fail "the pictures on the table never found their places"
    key BACK; sleep 6
  else
    echo "::warning::the table: only ${#pics[@]} pictures to lay on it"
  fi
  rm -rf "$pd"
fi

# What should we watch?: the phone remote's button opens the room on the TV and takes the phone
# there; the box serves the phones' page; three phones (curl here) join, swipe the same pile of
# films, and the TV shows who is in, the films closest to a match, then the match; "Watch it on
# the TV" from a phone opens the film's page
wm="$OUT/watch-match.txt"
wlog() { adb logcat -d -s WatchMatch:I; }
o0=$(wlog | grep -c "sheet: open")
wv0=$(adb logcat -d -s NeonHome:I | grep -c "veiled$"); ws0=$(adb logcat -d -s HomeVeil:I | grep -c "still ")
if [ -n "$rkey" ]; then
  r=$(curl -s -m 30 -X POST -H "X-Neon-Key: $rkey" -H 'Content-Type: application/json' -d '{}' "http://127.0.0.1:18765/api/watch")
  echo "from the phone remote: $r" >> "$wm"
  if ! echo "$r" | grep -q '"url":"http'; then
    fail "what should we watch: the phone remote's button did not open the room ($r)"
    # what was in front, and whether Android held back the start
    { adb shell dumpsys activity activities 2>/dev/null | grep -E "topResumedActivity|mResumedActivity" | head -n 3
      adb logcat -d -t 600 2>/dev/null | grep -E "Background activity start|Abort background|START u0.*panel|WatchMatch|PhoneRemote" | tail -n 12; } >> "$wm"
  fi
else
  adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es panel watch > /dev/null 2>&1
fi
adb forward --remove tcp:18765 > /dev/null 2>&1
# (up to 40 s: the sheet's first 4K draw on the emulator took over 20 s in run 51131062671)
for _ in $(seq 1 80); do [ "$(wlog | grep -c "sheet: open")" -gt "$o0" ] && break; sleep 0.5; done
for _ in $(seq 1 60); do wlog | grep -q "pile: " && break; sleep 0.5; done
wport=$(wlog | sed -n 's/.*sheet: open http:\/\/[0-9.]*:\([0-9]*\)\/\([a-z0-9]*\).*/\1/p' | tail -1)
wtoken=$(wlog | sed -n 's/.*sheet: open http:\/\/[0-9.]*:\([0-9]*\)\/\([a-z0-9]*\).*/\2/p' | tail -1)
# (the room the phone was sent to, when the TV's sheet is still drawing: the box starts it for the
# phone at once and the sheet takes it as it comes up)
if [ -z "$wport" ] && [ -n "$rkey" ] && [ -n "${r:-}" ]; then
  wport=$(echo "$r" | sed -n 's/.*"url":"http:\/\/[0-9.]*:\([0-9]*\)\/\([a-z0-9]*\)".*/\1/p')
  wtoken=$(echo "$r" | sed -n 's/.*"url":"http:\/\/[0-9.]*:\([0-9]*\)\/\([a-z0-9]*\)".*/\2/p')
  [ -n "$wport" ] && echo "::warning::what should we watch: the TV's sheet had not opened yet; the phones use the room the phone was sent to"
fi
# (Home veiled under it and its still kept before the shot, as for the hockey panel: run 806 shot
# the sheet's words over a sharp Home, round 57)
for _ in $(seq 1 40); do [ "$(adb logcat -d -s NeonHome:I | grep -c "veiled$")" -gt "$wv0" ] && break; sleep 0.5; done
for _ in $(seq 1 40); do [ "$(adb logcat -d -s HomeVeil:I | grep -c "still ")" -gt "$ws0" ] && break; sleep 0.5; done
sleep 3
shot watch-match
# A mood for the pile: from Films (the focus) Down to the moods' row, Right to Comedy, OK; a new
# pile of the most watched comedies comes, and the phones below swipe that one
p0=$(wlog | grep -c "pile: ")
key DPAD_DOWN; sleep 1; key DPAD_RIGHT; sleep 1; key DPAD_CENTER
for _ in $(seq 1 40); do [ "$(wlog | grep -c "pile: ")" -gt "$p0" ] && break; sleep 0.5; done
sleep 3
shot watch-match-mood
wlog | grep -q "pile: .*Comedy" || echo "::warning::what should we watch: Comedy gave no pile of comedies ($(wlog | grep -E "mood|pile" | tail -n 2 | tr '\n' ' '))"
wlog | tail -n 4 >> "$wm"
if [ -z "$wport" ]; then
  fail "what should we watch: the sheet's page did not start ($(wlog | tail -n 2 | tr '\n' ' '))"
else
  adb forward tcp:18111 tcp:"$wport" > /dev/null
  W="http://127.0.0.1:18111/$wtoken"
  curl -s -m 8 "$W/" | grep -q "What should we watch?" || fail "what should we watch: the phones' page did not load"
  join() { curl -s -m 10 -X POST -H 'Content-Type: application/json' -d "{\"id\":\"$1\",\"name\":\"$2\"}" "$W/join"; }
  vote() { curl -s -m 10 -o /dev/null -X POST -H 'Content-Type: application/json' -d "{\"id\":\"$1\",\"title\":\"$2\",\"like\":$3}" "$W/vote"; sleep 0.4; }
  ja=$(join ciphonea1 Adrian)
  join ciphoneb2 Sara > /dev/null
  join ciphonec3 Mia > /dev/null
  ids=$(echo "$ja" | python3 -c 'import json,sys; print(" ".join(t["id"] for t in json.load(sys.stdin)["deck"][:4]))' 2>/dev/null)
  echo "pile starts: $ids" >> "$wm"
  echo "$ja" | python3 -c 'import json,sys; d=json.load(sys.stdin); [print(" ", t["name"], t["year"], t["genres"], t["rating"]) for t in d["deck"][:4]]' >> "$wm" 2>/dev/null
  read -r w1 w2 w3 _ <<< "$ids"
  if [ -z "$w3" ]; then
    fail "what should we watch: the pile has no films ($(wlog | grep -E "pile|no pile" | tail -n 1))"
  else
    pc=$(curl -s -m 15 -o "$OUT/watch-match-poster.jpg" -w '%{http_code} %{size_download}' "$W/poster/$w1")
    echo "poster through the box: $pc" >> "$wm"
    case "$pc" in 200\ *) ;; *) echo "::warning::what should we watch: no poster through the box ($pc)";; esac
    # Two films two of three liked (the TV's "closest"), then the third all three like
    vote ciphonea1 "$w1" true; vote ciphonea1 "$w2" true; vote ciphonea1 "$w3" true
    vote ciphoneb2 "$w1" true; vote ciphoneb2 "$w2" false; vote ciphoneb2 "$w3" true
    vote ciphonec3 "$w1" false; vote ciphonec3 "$w2" true
    sleep 4
    shot watch-match-room
    m0=$(wlog | grep -c "match drawn")
    # Mia's thumb slips (no), Undo gives the film back, then her yes makes the match
    vote ciphonec3 "$w3" false
    ub=$(curl -s -m 10 -X POST -H 'Content-Type: application/json' -d '{"id":"ciphonec3"}' "$W/undo" | python3 -c 'import json,sys; print((json.load(sys.stdin).get("back") or {}).get("id",""))' 2>/dev/null)
    echo "undo gave back: $ub" >> "$wm"
    [ "$ub" = "$w3" ] || fail "what should we watch: Undo did not give the last film back (got '$ub', wanted $w3)"
    l0=$(wlog | grep -c "match lit")
    vote ciphonec3 "$w3" true
    for _ in $(seq 1 30); do [ "$(wlog | grep -c "match drawn")" -gt "$m0" ] && break; sleep 0.5; done
    # (every yes flies down into the film's name as it is lit: one shot on the way, one lit)
    shot watch-match-sparks
    for _ in $(seq 1 60); do [ "$(wlog | grep -c "match lit")" -gt "$l0" ] && break; sleep 0.5; done
    [ "$(wlog | grep -c "match lit")" -gt "$l0" ] || echo "::warning::what should we watch: the match's name was never lit"
    curl -s -m 8 "$W/state?p=ciphonea1" | python3 -c 'import json,sys; d=json.load(sys.stdin); print("match for the phones:", (d.get("match") or {}).get("name"))' >> "$wm" 2>/dev/null
    wlog | grep -q "match: .*($w3)" || fail "what should we watch: three yeses to $w3 made no match"
    sleep 4
    shot watch-match-match
    p0=$(adb logcat -d -s HandoffOpen:I | grep -c "page of")
    s0=$(adb logcat -d -s HandoffOpen:I | grep -c "page of .* shown")
    curl -s -m 8 -X POST -H 'Content-Type: application/json' -d '{}' "$W/open?p=ciphoneb2" >> "$wm"; echo >> "$wm"
    for _ in $(seq 1 30); do [ "$(adb logcat -d -s HandoffOpen:I | grep -c "page of")" -gt "$p0" ] && break; sleep 0.5; done
    # (the film app logs whether it waits for a profile or shows the page: run 51006848888's shot
    # was of the app's search, not the film's page)
    # (counted from before the press: an earlier page shown, sent from the phone, is no answer)
    for _ in $(seq 1 30); do [ "$(adb logcat -d -s HandoffOpen:I | grep -c "page of .* shown")" -gt "$s0" ] && break; sleep 0.5; done
    adb logcat -d -s HandoffOpen:I | tail -n 4 >> "$wm"
    [ "$(adb logcat -d -s HandoffOpen:I | grep -c "page of .* shown")" -gt "$s0" ] || fail "what should we watch: Watch it did not show the film's page ($(adb logcat -d -s HandoffOpen:I | tail -n 2 | tr '\n' ' '))"
    # (and the page itself drawn, not the wipe to it or its loading name: round 60's shot)
    for _ in $(seq 1 40); do adb logcat -d -s HandoffOpen:I | awk '/page of .* shown/{u=0} /page up/{u=1} END{exit !u}' && break; sleep 0.5; done
    adb logcat -d -s HandoffOpen:I | awk '/page of .* shown/{u=0} /page up/{u=1} END{exit !u}' || echo "::warning::what should we watch: the film's page was not up 20 s after it was shown"
    sleep 3
    shot watch-match-opened
  fi
  adb forward --remove tcp:18111 > /dev/null 2>&1
fi
wlog | tail -n 14 >> "$wm"
cat "$wm"
key BACK; sleep 2
fi
fi


# A thread's own part of the pass, in a file of its own (2026-12-22: the OS threads work side by
# side): os-4k-<letter>.sh, run for that letter (e.g. "[os-ci 4k:h]" for os-4k-h.sh), after the
# setup above; it numbers its own shots and starts Home itself
own_part="$(dirname "$0")/os-4k-${PART%%[0-9]*}.sh"
if [ "$PART" != all ] && [ -f "$own_part" ]; then . "$own_part"; fi

faults_judge

# Only a crash of the OS app itself fails the run (the emulator's own Google services crash now and then).
# The crash buffer as well as the main log: a long pass rolls an early crash out of the main one
adb logcat -d -b crash 2>/dev/null | tr -d '\r' > "$OUT/crashes.txt" || true
if adb logcat -d | grep -q "AndroidRuntime: Process: $PKG"; then
  adb logcat -d | grep -B1 -A20 "AndroidRuntime: Process: $PKG" | head -40 > "$OUT/crash.txt"
  fail "the OS app crashed: $(head -3 "$OUT/crash.txt" | tr '\n' ' ')"
elif grep -q "Process: $PKG," "$OUT/crashes.txt"; then
  grep -B1 -A20 "Process: $PKG," "$OUT/crashes.txt" | head -40 > "$OUT/crash.txt"
  fail "the OS app crashed: $(head -3 "$OUT/crash.txt" | tr '\n' ' ')"
fi
# An ANR of the OS app with its main thread in code of its own (not waiting on the emulator's
# software draw, not idle): told here, the health pass fails on it (the speed critic, round 5)
code_anrs=$(awk '$4 != "-" && $5 == "app" && $6 == "code" {print $4}' "$OUT/anr.txt" 2>/dev/null | sort -u)
[ -n "$code_anrs" ] && echo "::warning::the OS app's own code held its main thread past Android's limit (ANR): $(echo $code_anrs) (where: anr-traces.txt; later dumps that saw code too, of 2: $(awk '$4 != "-" && $5 == "app" && $6 == "code" && $7 != "-" {print $7}' "$OUT/anr.txt" | tr '\n' ' '))"
# Why the OS app's process ended each time it did (killed for memory, for not answering, a native
# crash), and its own journal (OsHealth: crashes, exits, freezes over 1.5 s)
adb shell dumpsys activity exit-info "$PKG" 2>/dev/null | tr -d '\r' | head -n 240 > "$OUT/exit-info.txt" || true
adb shell cat "/sdcard/Android/data/$PKG/files/health/journal.txt" > "$OUT/journal.txt" 2>/dev/null \
  || adb shell su 0 cat "/data/media/0/Android/data/$PKG/files/health/journal.txt" > "$OUT/journal.txt" 2>/dev/null || true
# Freezes over 5 s with the main thread in the app or in Compose (not waiting on the emulator's
# software draw): told here, as the 4K emulator is too slow for a verdict; the health pass fails
# on them (the speed critic, round 8: the 4K parts judged no freezes at all)
# (one where main stood in plain code but was hardly on a core is the machine's, as in the health
# pass: run 768 told of 16.7 s "in Compose" with main on a core for 1 % of it)
own_stalls=$(awk '
  function out() { if (own && !draw && !starved) print head }
  /^[0-9-]+ [0-9:]+ .* STALL / { if (head != "") out(); head = $2 " " $5 " ms"; n = 0; draw = 0; own = 0; starved = 0; where = ""
    core = 100; if (match($0, /on a core [0-9]+/)) core = substr($0, RSTART + 10, RLENGTH - 10) + 0
    next }
  /^[0-9-]+ [0-9:]+ / { if (head != "") out(); head = ""; next }
  head != "" && n < 40 && /^ +at / {
    n++
    if (n <= 2 && $0 ~ /HardwareRenderer[.]n|RenderProxy|ThreadedRenderer|nativePollOnce|dequeueBuffer|eglSwapBuffers|DrawFrameTask/) draw = 1
    if (n == 1 && core < 35 && $0 !~ /Native Method|:-2|[.]wait\(|[.]park/) starved = 1
    # (in a native call that does not wait for anything, a font measured or a view drawn, and hardly
    # on a core: the machine stood still there too; run 1017 told of 14.3 s so)
    if (n == 1 && core < 35 && $0 ~ /Native Method|:-2/ && $0 !~ /Object[.]wait|[.]park|BinderProxy|sqlite|FileInputStream|FileOutputStream|[Ss]ocket|Unix[.]|Linux[.]|nativePollOnce/) starved = 1
    if ($0 ~ /at com[.]lumera[.]|at androidx[.]compose[.]/) own = 1
    if (where == "" && $0 ~ /at com[.]lumera[.]/) { where = $0; sub(/^ +at /, "", where); head = head " (" where ")" }
  }
  END { if (head != "") out() }' "$OUT/journal.txt" 2>/dev/null)
[ -n "$own_stalls" ] && echo "::warning::the main thread froze in the app or Compose (not on the draw) $(echo "$own_stalls" | grep -c .) time(s): $(echo "$own_stalls" | tr '\n' ',' | sed 's/,$//') (journal.txt)"
# (the walk's own force-stops are not the app's doing: part h stops it four times and warned of all
# four each run)
own_stops=$(adb logcat -d -b system -s ActivityManager:I 2>/dev/null | grep -c "Force stopping $PKG " || true)
# (nor is the permission part j takes away to see the question: Android ends the app for it)
own_stops=$(( ${own_stops:-0} + $(adb shell dumpsys activity exit-info "$PKG" 2>/dev/null | grep -c "permissions revoked" || true) ))
if [ -s "$OUT/pids.txt" ] && [ "$(grep -c . "$OUT/pids.txt")" -le "${own_stops:-0}" ]; then
  echo "the OS app's process began again $(grep -c . "$OUT/pids.txt") time(s), the walk's own force-stops: $own_stops"
elif [ -s "$OUT/pids.txt" ]; then
  echo "::warning::the OS app's process ended and started again $(grep -c . "$OUT/pids.txt") time(s) ($(tr '\n' ' ' < "$OUT/pids.txt")), $own_stops of them the walk's own force-stops; why: exit-info.txt"
  grep -E "reason=|description=" "$OUT/exit-info.txt" | head -n 12 | sed 's/^ */  /'
fi
# The emulator's own system starting again takes every app with it: why, in the Watchdog's words
# (what its threads were stuck on), kept in system-watchdog.txt
if [ -s "$OUT/system-restarts.txt" ]; then
  adb shell dumpsys dropbox --print system_server_watchdog 2>/dev/null | tr -d '\r' | head -n 600 > "$OUT/system-watchdog.txt" || true
  adb shell dumpsys dropbox --print system_server_crash 2>/dev/null | tr -d '\r' | head -n 120 >> "$OUT/system-watchdog.txt" || true
  why=$(grep -E "^Subject:|Blocked in|Blocked on" "$OUT/system-watchdog.txt" | sort | uniq -c | sort -rn | head -n 3 | sed 's/^ *//' | tr '\n' ';')
  echo "::warning::the emulator's own system started again $(grep -c . "$OUT/system-restarts.txt") time(s) ($(tr '\n' ' ' < "$OUT/system-restarts.txt")): ${why:-no Watchdog record} (system-watchdog.txt; Android's timeouts here: x${tm:-1})"
fi
[ -s "$OUT/retaken.txt" ] && echo "::notice::$(grep -c . "$OUT/retaken.txt") shot(s) taken again after the isn't responding dialog came up as they were taken (retaken.txt)"
adb shell wm density reset
clock_told "$OUT/clock.txt"
[ -s "$OUT/FAILURES.txt" ] && exit 1 || exit 0
