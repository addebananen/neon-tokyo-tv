#!/usr/bin/env bash
# Neon Tokyo OS health pass (CI part "p"): not how the OS looks but how it holds up. On an
# Android 12 emulator (the SK3's Android) at the box's 960x540 dp:
#   - cold and warm starts of Home and the film app (am start -W);
#   - a soak: Home, the Control Center, Settings, the theme picker, the film app, YouTube, the
#     Games tab, over and over, with the app's own numbers after each round (memory after two
#     collections, threads by name, open files, activities alive, activities kept after they
#     were destroyed), and a font-size change that rebuilds every screen (a leaked screen stays);
#   - idle: what the app costs in CPU with Home settled, and with another app in front (should
#     be about nothing);
#   - StrictMode (main-thread disk/network/slow calls, leaked closables and receivers), the main
#     thread's freezes, crashes and ANRs, all with readable stacks (the OS build keeps its names).
# Writes HEALTH-p.md (the summary) and the raw logs; FAILURES.txt gets crashes, leaked screens and
# a busy app behind another one. The app's side: app/src/main/java/com/lumera/app/os/OsHealth.kt.
# Usage: os-health.sh <apk> <out dir>
set -u
APK="$1"
OUT="$2"
. "$(dirname "$0")/os-clock.sh"
PKG=${NT_PKG:-com.neontokyo.os}
# The Google TV app wearing the OS (NeonOs.lite): no NeonGlass GLES and no tide depth (SK3 only)
LITE=""; [ "$PKG" = com.neontokyo.tv ] && LITE=1
HOME_ACT="$PKG/com.lumera.app.launcher.NeonHomeActivity"
FILMS_ACT="$PKG/com.lumera.app.MainActivity"
YT_ACT="$PKG/com.lumera.app.youtube.YouTubeActivity"
CYCLES="${HEALTH_CYCLES:-6}"
mkdir -p "$OUT"
: > "$OUT/FAILURES.txt"
: > "$OUT/health-samples.txt"
SUMMARY="$OUT/HEALTH-p.md"
: > "$SUMMARY"
fail() { echo "FAIL: $*" | tee -a "$OUT/FAILURES.txt"; }
# (ui_dump, the look at the screen: os-dump.sh)
. "$(dirname "$0")/os-dump.sh"
warn() { echo "::warning::$*"; echo "- WARN: $*" >> "$OUT/health-warnings.txt"; }
md() { echo "$*" >> "$SUMMARY"; }
# No key while the system's "isn't responding" dialog is up: the watcher answers it with Wait
# within seconds, and a key sent meanwhile goes to the dialog (run 51230352976: a mood picked with
# OK pressed its Close app instead, and the room's page died with the app)
anr_up() { timeout 10 adb shell dumpsys window windows 2>/dev/null | grep -q "Application Not Responding"; }
key() { for k in "$@"; do
  if anr_up; then
    for _ in $(seq 1 12); do sleep 2; anr_up || break; done
    sleep 3
  fi
  adb shell input keyevent "$k"; sleep 0.6; done; }
pid() { adb shell pidof "$PKG" 2>/dev/null | tr -d '\r' | awk '{print $1}'; }
screen_has() { ui_dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml 2>/dev/null | grep -q "$1"; }
# (a look at the screen is quick now: the seconds are three to a try, what a try used to take)
wait_for() { local end=$((SECONDS + $2 * 3)); while :; do screen_has "$1" && return 0; [ "$SECONDS" -ge "$end" ] && return 1; sleep 0.7; done; }
hlog() { adb logcat -d -s NeonHealth:I 2>/dev/null | tr -d '\r'; }
resumed() { adb shell dumpsys activity activities 2>/dev/null | grep -m 1 -E 'mResumedActivity|ResumedActivity:' | tr -d '\r'; }
overlay() { adb shell am broadcast -a com.neontokyo.tv.OVERLAY --es show "$1" > /dev/null 2>&1; }
# Whose the remote's 5 is over what is in front: the box's shortcut, or the screen's own
# (adb's own keys skip the service's filter, so a number pressed here always reached the screen)
number_key() {
  adb shell am broadcast -a com.neontokyo.tv.OVERLAY --es show digit --es key 5 > /dev/null 2>&1; sleep 1.5
  adb logcat -d -s NeonOverlay:I 2>/dev/null | tr -d '\r' | grep "number key 5" | tail -n 1 | sed 's/.*number key 5: //'
}

# The app's own numbers: a sample line (memory after two GCs, threads, files, activities, leaks)
sample() {
  local n0 i
  n0=$(hlog | grep -c "sample $1 ")
  adb shell am broadcast -a com.neontokyo.os.HEALTH --es do sample --es label "$1" > /dev/null 2>&1
  for i in $(seq 1 60); do [ "$(hlog | grep -c "sample $1 ")" -gt "$n0" ] && break; sleep 0.5; done
  local line; line=$(hlog | grep "sample $1 " | tail -n 1 | sed 's/.*NeonHealth: //')
  if [ -n "$line" ]; then
    echo "$line" | tee -a "$OUT/health-samples.txt"
    hlog | grep "parts $1:" | tail -n 1 | sed 's/.*NeonHealth: //' >> "$OUT/health-parts.txt"
    hlog | grep "threads $1:" | tail -n 1 | sed 's/.*NeonHealth: //' >> "$OUT/health-threads.txt"
    hlog | grep "files $1:" | tail -n 1 | sed 's/.*NeonHealth: //' >> "$OUT/health-files.txt"
  else
    warn "no health sample for $1 (the app's probe didn't answer)"
  fi
}
# What the process holds by mapping (libraries, fonts, dex, the heaps), the largest first: which part
# grew when the PSS does. (26 Dec: the merged OS stood 110 MB over the speed branch at the first
# sample already, 43 MB of it "code", and no line said whose.)
maps() {
  local p; p=$(pid); [ -n "$p" ] || return 0
  { echo "== $1"; adb shell su 0 cat "/proc/$p/smaps" 2>/dev/null | tr -d '\r' | awk '
      /^[0-9a-f]+-[0-9a-f]+ / { n = ""; for (i = 6; i <= NF; i++) n = n (i > 6 ? " " : "") $i
        if (n == "") n = "[anon]"; if (n ~ /^\//) sub(/.*\//, "", n); gsub(/[0-9]+/, "#", n); next }
      /^Pss:/ { pss[n] += $2 } /^Private_Dirty:/ { d[n] += $2 }
      END { for (k in pss) if (pss[k] >= 400) printf "%8d kB  dirty %8d  %s\n", pss[k], d[k], k }' | sort -rn | head -45; } >> "$OUT/health-maps.txt"
}
# How many times the app's main thread has gone to sleep and been woken so far
main_wakes() { local p; p=$(pid); adb shell cat "/proc/$p/task/$p/status" 2>/dev/null | tr -d '\r' | awk '/^voluntary_ctxt_switches/ { print $2 }'; }
# field <name> <sample line>: one number from a sample line
field() { echo "$2" | tr ' ' '\n' | sed -n "s/^$1=//p" | head -n 1; }
# A screen kept alive after it was destroyed: the app's heap, and who holds it (Shark, LeakCanary's
# heap analyser, on the runner); the dump itself is deleted after, it is large
# The app's heap, written by the app (the probe's "do heap") and pulled to $OUT/neon.hprof
heap_pull() {
  local n0 i f="/sdcard/Android/data/$PKG/files/health/heap.hprof"
  n0=$(hlog | grep -c "heap written ")
  adb shell am broadcast -a com.neontokyo.os.HEALTH --es do heap > /dev/null 2>&1
  for i in $(seq 1 120); do [ "$(hlog | grep -c "heap written ")" -gt "$n0" ] && break; sleep 1; done
  adb pull "$f" "$OUT/neon.hprof" > /dev/null 2>&1 \
    || adb exec-out su 0 cat "/data/media/0/Android/data/$PKG/files/health/heap.hprof" > "$OUT/neon.hprof" 2>/dev/null || true
  adb shell rm -f "$f" > /dev/null 2>&1; adb shell su 0 rm -f "/data/media/0/Android/data/$PKG/files/health/heap.hprof" > /dev/null 2>&1 || true
}
SHARK_HOME=/tmp/shark/shark-cli-2.14
shark_fetch() {
  [ -x "$SHARK_HOME/bin/shark-cli" ] && return 0
  mkdir -p /tmp/shark
  curl -sSL -o /tmp/shark/shark.zip https://github.com/square/leakcanary/releases/download/v2.14/shark-cli-2.14.zip \
    && unzip -q -o /tmp/shark/shark.zip -d /tmp/shark
  [ -x "$SHARK_HOME/bin/shark-cli" ]
}
# The bitmaps the app holds at the end of the soak, of 4 MB and more, with what holds each
# (HeapBitmaps.java on Shark's jars: the speed critic, round 10, saw 119.6 MB of them at 1080p,
# four bigger than the screen, and none said whose)
heap_bitmaps() {
  heap_pull
  if [ ! -s "$OUT/neon.hprof" ]; then warn "no heap dump to list the bitmaps of"; return 0; fi
  if shark_fetch && mkdir -p /tmp/heapbitmaps \
    && javac -nowarn -cp "$SHARK_HOME/lib/*" -d /tmp/heapbitmaps "$(dirname "$0")/HeapBitmaps.java" > /dev/null 2>&1; then
    timeout 600 java -cp "$SHARK_HOME/lib/*:/tmp/heapbitmaps" HeapBitmaps "$OUT/neon.hprof" 4 2>&1 | grep -v "^Picked up" > "$OUT/health-bitmaps.txt" || true
    # (a picture held bigger than the screen is never drawn bigger than it: run 729 held four
    # hockey crests, SVGs asked no size, at 1920 px square, 14 MB each, in the image cache)
    awk '/^ *[0-9.]+ MB +[0-9]+x[0-9]+/ { split($3, d, "x"); if (d[1] * d[2] > 1920 * 1080) print }' "$OUT/health-bitmaps.txt" \
      | head -n 3 | while IFS= read -r l; do fail "a picture held bigger than the screen (1920x1080): $(echo "$l" | sed 's/^ *//' | cut -c1-240)"; done
  else
    warn "the bitmap list could not be made (Shark or javac missing)"
  fi
  rm -f "$OUT/neon.hprof"
}
heap_leaks() {
  heap_pull
  if [ ! -s "$OUT/neon.hprof" ]; then warn "no heap dump to find the kept screen in"; return 0; fi
  local shark=$SHARK_HOME/bin/shark-cli
  if shark_fetch; then
    timeout 900 "$shark" --hprof "$OUT/neon.hprof" analyze > "$OUT/health-leaks.txt" 2>&1 || true
  else
    warn "Shark could not be fetched: the heap dump was not looked at"
  fi
  rm -f "$OUT/neon.hprof"
}

# Once a pass, at the first sample with a kept screen, whichever round: the heap is read at once,
# while the screen is still held (a screen held for a while only, as YouTubeActivity in the OS
# branch's run 51255076569, rounds 1-6 but not after the rebuild, was never looked at)
heaped=""
leak_heap() {
  [ -z "$heaped" ] || return 0
  [ "$(field leaked "$(tail -n 1 "$OUT/health-samples.txt")")" -gt 0 ] 2>/dev/null || return 0
  heaped="$1"
  heap_leaks
}

# CPU the app's process has used so far (clock ticks, 100 a second)
cpu_ticks() {
  local p; p=$(pid)
  [ -n "$p" ] || { echo 0; return; }
  adb shell cat "/proc/$p/stat" 2>/dev/null | tr -d '\r' | awk '{print $14 + $15}'
}

# CPU per thread so far: "tid ticks name" (the name sits in brackets and may hold spaces)
thread_ticks() {
  local p; p=$(pid)
  [ -n "$p" ] || return 0
  adb shell "for t in /proc/$p/task/*; do cat \$t/stat; echo; done" 2>/dev/null | tr -d '\r' | awk '
    /\(/ { a = index($0, "("); b = 0; for (i = length($0); i > a; i--) if (substr($0, i, 1) == ")") { b = i; break }
           if (!b) next; name = substr($0, a + 1, b - a - 1); gsub(/ /, "_", name)
           n = split(substr($0, b + 2), f, " "); if (n < 13) next
           print $1, f[12] + f[13], name }'
}
# Which threads spent a window's CPU: the top five as "name 3.1%" (60 s window, ticks of 10 ms)
top_threads() {
  awk 'NR == FNR { was[$1] = $2; next } { d = $2 - ($1 in was ? was[$1] : 0); if (d > 0) print d, $3 }' "$1" "$2" \
    | awk '{ s[$2] += $1 } END { for (k in s) print s[k], k }' | sort -rn | head -n 5 \
    | awk '{ printf "%s%s %.1f%%", (NR > 1 ? ", " : ""), $2, $1 / 60 }'
}

# The system's "isn't responding" dialog answered with Wait, as someone at the TV would; each one
# noted with where the app's main thread stood (the image is a debug build: su reads /data/anr)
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
  local at
  while sleep 3; do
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
    # (noted with the system's record of it and whose it is: one ANR keeps its dialog up through
    # several answers, and system_server's own come up too; counted by record below)
    f=$(adb shell su 0 sh -c "'ls -t /data/anr/ | grep ^anr_ | head -n 1'" 2>/dev/null | tr -d '\r')
    seen=0; [ -n "$f" ] && grep -q " $f " "$OUT/health-anr.txt" 2>/dev/null && seen=1
    who=other
    [ -n "$f" ] && adb shell su 0 cat "/data/anr/$f" 2>/dev/null | tr -d '\r' | grep -m1 "^Subject" | grep -q "$PKG" && who=app
    # where the OS app's main thread stood: waiting on the frame's draw (the emulator's software
    # GL), idle (the system itself late), or in code of its own, the one kind that fails the run
    kind=-
    [ "$who" = app ] && kind=$(adb shell su 0 cat "/data/anr/$f" 2>/dev/null | tr -d '\r' | anr_kind)
    echo "$(date +%T) answered Wait ${f:--} $who $kind" >> "$OUT/health-anr.txt"
    if [ "$seen" = 0 ] && [ "$(awk '$4 != "-" {print $4}' "$OUT/health-anr.txt" | sort -u | wc -l)" -le 6 ]; then
      [ -n "$f" ] && { echo "=== $(date +%T) $f"; adb shell su 0 cat "/data/anr/$f" 2>/dev/null | tr -d '\r' | awk 'NR<=4 || /^Subject/ {print} /^"main"/ {p=1} p {print; n++} n>60 {exit}'; } >> "$OUT/health-anr-traces.txt"
    fi
  done
}

# (installed whole and compiled ahead of time, as the box's module does on its first boot: adb's
# incremental install leaves the app without either, its code then unpacked into 29 MB of memory of
# its own and interpreted, which run 821's list of mappings showed the box never does)
adb install --no-incremental -r -g "$APK" > "$OUT/health-install.txt" 2>&1 || { fail "install: $(cat "$OUT/health-install.txt")"; exit 1; }
if [ -z "$LITE" ]; then
  t0=$(date +%s)
  echo "compiled (speed) in $(timeout 400 adb shell cmd package compile -m speed -f "$PKG" 2>&1 | tr -d '\r' | tail -n 1), $(($(date +%s) - t0)) s" | tee -a "$OUT/health-install.txt"
  grep -q "compiled (speed) in Success" "$OUT/health-install.txt" || warn "the app was not compiled ahead of time here: starts and memory are not the box's"
fi
# Before the app's first start: StrictMode and the probe on (OsHealth reads it as it starts)
adb shell setprop debug.neon.health 1
adb shell wm size 1920x1080
adb shell wm density 320
adb shell settings put system font_scale 1.0
adb logcat -G 16M > /dev/null 2>&1 || true
adb logcat -c
CLOCK_OFF=1 anr_watch &
ANR_WATCH=$!
trap 'kill $ANR_WATCH 2>/dev/null' EXIT

md "# Neon Tokyo OS health pass"
md ""
md "Android $(adb shell getprop ro.build.version.release | tr -d '\r') emulator, $(adb shell wm size | tail -n 1 | tr -d '\r'), density $(adb shell wm density | tail -n 1 | sed 's/.*: //' | tr -d '\r'). Software GPU: frame times mean nothing here; start times, memory, threads, leaks, StrictMode and CPU behind other apps do."
md ""

# --- 1. Starts ---------------------------------------------------------------------------------
start_home() { adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n "$HOME_ACT" 2>/dev/null | tr -d '\r'; }
total() { echo "$1" | sed -n 's/^TotalTime: //p' | head -n 1; }
md "## Starts (ms to the first frame, am start -W)"
md ""
cold=""
# (Android's own settings started cold just before each, as this runner's yardstick: Home's 1.0, 1.2
# and 1.4 s in runs 745, 749 and 752 could not be told from three machines of different speed)
yard=""; set_pkg=$(adb shell cmd package resolve-activity --brief -a android.settings.SETTINGS 2>/dev/null | tr -d '\r' | tail -n 1 | cut -d/ -f1)
for i in 1 2 3; do
  # (another app in front first: Home force-stopped while it is in front is started again by the
  # system at once, and the start measured would be a warm one)
  case "$set_pkg" in *.*) adb shell am force-stop "$set_pkg"; sleep 2 ;; esac
  yard="$yard $(total "$(adb shell am start -W -a android.settings.SETTINGS 2>/dev/null | tr -d '\r')")"; sleep 3
  adb shell am force-stop "$PKG"; sleep 4
  r=$(start_home); echo "$r" > "$OUT/health-start-home-$i.txt"
  cold="$cold $(total "$r")$(echo "$r" | sed -n 's/^LaunchState: \(.*\)/ (\1)/p' | tr 'A-Z' 'a-z' | head -n 1)"
  # (the first start also brings the wake intro and the glass up: settle before the next)
  sleep 16
done
# How many programs Skia has the graphics chip compile and link in Home's first 20 s: each stands in
# the way of the frame that needs it (the emulator keeps none between starts; the box compiles them
# once after each update), the freeze at a cold Home the speed critic lists first (round 12, B1)
adb shell am start -W -a android.settings.SETTINGS > /dev/null 2>&1; sleep 3
adb shell am force-stop "$PKG"; sleep 3
adb shell setprop debug.hwui.skia_atrace_enabled true > /dev/null 2>&1
adb shell "atrace --async_start -c -b 16384 gfx view" > /dev/null 2>&1
start_home > /dev/null; sleep 20
adb shell "atrace --async_stop" 2>/dev/null | tr -d '\r' | grep -E "tracing_mark_write|print" > /tmp/home-trace.txt || true
adb shell setprop debug.hwui.skia_atrace_enabled false > /dev/null 2>&1
links=$(grep -cE "B\|[0-9]+\|.*link_program" /tmp/home-trace.txt || true)
shaders=$(grep -cE "B\|[0-9]+\|.*compile_shader|B\|[0-9]+\|shader_compile" /tmp/home-trace.txt || true)
# (and where its time went, the RenderThread's and main's, by the slices' own time)
timeout 60 python3 .github/scripts/home-trace.py /tmp/home-trace.txt "$(adb shell pidof "$PKG" 2>/dev/null | tr -d '\r' | awk '{print $1}')" > "$OUT/health-home-trace.txt" 2>&1 || true
sed -n 1,16p "$OUT/health-home-trace.txt"
md "- Skia programs linked at a cold Home (first 20 s): ${links:-?} (shaders compiled: ${shaders:-?}, trace lines: $(grep -c . /tmp/home-trace.txt || true))"
adb shell am start -W -a android.settings.SETTINGS > /dev/null 2>&1; sleep 3
r=$(start_home); warm=$(total "$r")
md "- Home cold:$cold · Home from another app (running): ${warm:-?} · Android's own settings cold on this runner:$yard"
# (the emulator draws in software: these budgets catch a step back, not the box's own numbers)
# (twice the budget fails the run: the speed critic, round 5; runs on 851faba6 measured 81-120 ms)
if [ "${warm:-0}" -gt 800 ] 2>/dev/null; then fail "Home from another app took ${warm} ms (budget 400 ms on the emulator, fails past 800)"
elif [ "${warm:-0}" -gt 400 ] 2>/dev/null; then warn "Home from another app took ${warm} ms (budget 400 ms on the emulator)"; fi
echo "Home cold:$cold warm ${warm:-?}"

# (half a minute into this process: what YouTube fetched ahead came at 20 s, with a hidden web page of
# Google's in memory on every box that never opened YouTube; the speed critic, round 21)
for _ in $(seq 1 30); do [ "$(adb shell ps -o ETIMES= -p "$(pid)" 2>/dev/null | tr -dc 0-9)" -ge 32 ] 2>/dev/null && break; sleep 1; done
sample home; maps home
web_home=$(adb shell su 0 cat "/proc/$(pid)/maps" 2>/dev/null | grep -ci "libwebviewchromium\.so\|libmonochrome\|TrichromeWebView\|webview\.apk\|android\.webview" || true)
[ -z "$LITE" ] && [ "${web_home:-0}" -gt 0 ] && fail "a web view stands in Home's memory with YouTube never opened ($web_home mappings)"

# The film app: its first start, past the profile it asks for (as the 4K pass does it)
r=$(adb shell am start -W -n "$FILMS_ACT" 2>/dev/null | tr -d '\r'); films_first=$(total "$r")
sleep 10
if screen_has "Create First Profile\\|Create profile"; then
  for _ in 1 2 3; do key DPAD_CENTER; wait_for "call you" 6 && break; done
  sleep 3
  for _ in 1 2 3; do
    adb shell input text "Adrian"; sleep 2
    screen_has 'text="Adrian"' && break
    sleep 2
  done
  key ENTER; sleep 2
  screen_has "Enter Name" && { key ENTER; sleep 2; }
  key DPAD_CENTER; sleep 2
  key DPAD_CENTER; sleep 4
fi
# (and past Who's watching?, as the motion pass does: without this press every health run until 745
# measured the film app standing on that page, with no rows, no posters and no hero. Not asked on the
# box since the film round 71: it takes the household's own profile)
screen_has "watching?" && key DPAD_CENTER
if ! wait_for "Continue\\|Popular\\|Trending\\|Top\\|Search" 40; then
  adb exec-out screencap -p > "$OUT/health-films-first.png"
  fail "the film app showed no rows at its first start (health-films-first.png)"
fi
# (its screen finished behind Home, so a new one is made in the process that runs: a real warm
# start, not a task brought to the front with no time of its own, the speed critic, round 8. A
# cleared task did not do it (MainActivity is singleTask: LaunchState UNKNOWN), nor did Back,
# which the film app's menu takes and its profile page wants twice within 700 ms (round 10), nor
# "don't keep activities" put by the shell, which the system reads only as it starts (run 544):
# the health probe finishes it). Android's settings come in front first: Android times a start
# only as a switch from another process, and Home lives in the film app's own (run 559's probe did
# finish the screen, yet with Home still showing the start came back UNKNOWN, untimed)
start_home > /dev/null; sleep 3
adb shell am start -W -a android.settings.SETTINGS > /dev/null 2>&1; sleep 3
case "$(resumed)" in *"$PKG"/*) warn "Android's settings did not come in front of the OS for the film app's second start" ;; esac
adb shell am broadcast -a com.neontokyo.os.HEALTH --es do finish --es screen com.lumera.app.MainActivity > /dev/null 2>&1
still=1
for _ in 1 2 3 4 5 6 7 8; do
  sleep 1
  adb shell dumpsys activity activities 2>/dev/null | tr -d '\r' | grep -qE "Hist #[0-9]+: ActivityRecord\{[^}]*com.lumera.app.MainActivity" || { still=0; break; }
done
[ "$still" = 1 ] && warn "the film app's screen was still there 8 s after the probe finished it, before its second start"
r=$(adb shell am start -W -n "$FILMS_ACT" 2>/dev/null | tr -d '\r'); films_warm=$(total "$r")
echo "$r" > "$OUT/health-start-films-again.txt"
films_state=$(echo "$r" | sed -n 's/^LaunchState: \([A-Z]*\).*/\1/p' | head -n 1)
[ "$films_state" = "WARM" ] || warn "the film app's second start was ${films_state:-not told} (WARM wanted: its screen made again in the running process)"
# (a task only brought to the front reports no TotalTime: then its WaitTime, so marked)
[ -n "$films_warm" ] || films_warm=$(echo "$r" | sed -n 's/^WaitTime: \(.*\)/\1 (brought to the front)/p' | head -n 1)
sleep 6
sample films; maps films
r=$(adb shell am start -W -n "$YT_ACT" 2>/dev/null | tr -d '\r'); yt_first=$(total "$r")
sleep 8
sample youtube; maps youtube
md "- Film app first start: ${films_first:-?} · again (in memory, ${films_state:-?}): ${films_warm:-?} · YouTube first start: ${yt_first:-?}"
md ""

# --- 2. Soak ----------------------------------------------------------------------------------------
# The overlay service (Control Center, key filter), as on the box
adb shell settings put secure enabled_accessibility_services "$PKG/com.lumera.app.overlay.NeonOverlayService"
adb shell settings put secure accessibility_enabled 1
for _ in $(seq 1 30); do adb logcat -d -s NeonOverlay:I | grep -q Connected && break; sleep 1; done
start_home > /dev/null; sleep 8
sample base

# Past the film app's Who's watching?, where it asks (its screen made again each cycle): the soak
# walked only that page before run 745, so its rows, posters and title pages were never in the sums
films_in() { screen_has "watching?" && { key DPAD_CENTER; sleep 6; }; return 0; }
# A film played each round too (its player, decoders and picture surface come and go): until the
# speed critic's round 13 the soak played nothing at all
film_at=""
if [ -s health-film.mp4 ]; then
  mkdir -p /tmp/healthfilm && cp health-film.mp4 /tmp/healthfilm/
  (cd /tmp/healthfilm && exec python3 -m http.server 8094 --bind 127.0.0.1) > /dev/null 2>&1 &
  FILM_SRV=$!
  trap 'kill $ANR_WATCH $FILM_SRV 2>/dev/null' EXIT
  adb reverse tcp:8094 tcp:8094 > /dev/null && film_at="http://localhost:8094/health-film.mp4"
fi
films_played=0
play_film() {
  [ -n "$film_at" ] || return 0
  local n0 i
  n0=$(adb logcat -d -s NeonStart:I 2>/dev/null | grep -c "done")
  adb shell am start -n "$FILMS_ACT" --es nt_play "'$film_at'" > /dev/null 2>&1
  for i in $(seq 1 25); do [ "$(adb logcat -d -s NeonStart:I 2>/dev/null | grep -c "done")" -gt "$n0" ] && { films_played=$((films_played + 1)); break; }; sleep 1; done
  sleep 4
}
# The decoders and players the app's process holds, as Android counts them
codecs() {
  local p; p=$(pid)
  adb shell dumpsys media.resource_manager 2>/dev/null | tr -d '\r' \
    | awk -v p="$p" '/Pid: /{ on = ($0 ~ ("Pid: " p "$")) } on && /Name: /{ n++ } END { print n + 0 }'
}
cycle() {
  start_home > /dev/null; sleep 4
  key DPAD_DOWN DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_LEFT DPAD_LEFT DPAD_UP
  overlay control:main; sleep 5; overlay off; sleep 2
  adb shell am start -n "$HOME_ACT" --es panel settings > /dev/null 2>&1; sleep 5; key DPAD_DOWN DPAD_DOWN; key BACK; sleep 2
  adb shell am start -n "$HOME_ACT" --es panel themes > /dev/null 2>&1; sleep 6; key DPAD_RIGHT DPAD_RIGHT; key BACK; sleep 2
  adb shell am start -n "$FILMS_ACT" > /dev/null 2>&1; sleep 7
  films_in
  key DPAD_DOWN DPAD_RIGHT DPAD_RIGHT DPAD_DOWN; sleep 2
  # (a title's own page too: its backdrop, cast and episodes come and go with it)
  key DPAD_CENTER; sleep 6; key DPAD_DOWN; sleep 1; key BACK; sleep 2
  play_film
  # Back out of the film app all the way (its screens are finished, not only covered)
  for _ in 1 2 3 4 5 6 7 8; do case "$(resumed)" in *MainActivity*) key BACK; sleep 1.5 ;; *) break ;; esac; done
  adb shell am start -n "$YT_ACT" > /dev/null 2>&1; sleep 7
  key DPAD_RIGHT DPAD_DOWN DPAD_RIGHT; sleep 2
  for _ in 1 2 3 4; do case "$(resumed)" in *YouTubeActivity*) key BACK; sleep 1.5 ;; *) break ;; esac; done
  adb shell am start -n "$HOME_ACT" --es tab games > /dev/null 2>&1; sleep 5; key DPAD_DOWN DPAD_RIGHT; key BACK; sleep 2
  start_home > /dev/null; sleep 3
}
for i in $(seq 1 "$CYCLES"); do
  cycle
  sample "round$i"
  # (what the megabytes that come between these two rounds are: 13 of them had no name, round 24)
  case "$i" in 2|"$CYCLES") maps "round$i" ;; esac
  echo "round$i $(codecs)" >> "$OUT/health-codecs.txt"
  leak_heap "round$i"
  # Halfway: every screen rebuilt (a font-size change), so a screen something still holds stays
  if [ "$i" -eq 2 ]; then
    adb shell am start -n "$FILMS_ACT" > /dev/null 2>&1; sleep 6
    adb shell am start -n "$YT_ACT" > /dev/null 2>&1; sleep 6
    start_home > /dev/null; sleep 3
    # (sampled once the new glass has its depth in, whatever it took: round 8's 14 MB against
    # 53 MB before was only when the sample fell, the speed critic, round 8. The first change's
    # glass gets its depth in too before the second one: in run 764 the second rebuild came as the
    # first one's glass was still sending it to the emulator's GL, and Home froze 5.1 s in between)
    depth_in() {
      local _
      for _ in $(seq 1 40); do [ "$(adb logcat -d -s NeonGlass:I 2>/dev/null | grep -c "tide depth ready")" -gt "$1" ] && return 0; sleep 0.5; done
      return 1
    }
    depths() { adb logcat -d -s NeonGlass:I 2>/dev/null | grep -c "tide depth ready"; }
    d0=$(depths)
    # (the first change's glass is held up 8 s, past the 3.5 s Home waits for it: the plain surface
    # shows the film meanwhile and the glass takes over; in run 764 one slow setup left Home on the
    # plain surface for good, its film decoded for nothing at 19 % of a core)
    [ -n "$LITE" ] || adb shell am broadcast -a com.neontokyo.os.HEALTH --es do slowglass > /dev/null 2>&1
    adb shell settings put system font_scale 1.15; sleep 6
    if [ -z "$LITE" ]; then
      depth_in "$d0" || echo "::warning::the glass after the first font change had no depth in 20 s"
      [ "$(adb logcat -d -s PlaneSurface:I 2>/dev/null | grep -c "takes over from the plain surface")" -gt 0 ] \
        || fail "a glass slow to come up never took over from the plain video surface: Home is left without its glass"
    fi
    d0=$(depths)
    adb shell settings put system font_scale 1.0; sleep 8
    dok=""
    [ -n "$LITE" ] || { depth_in "$d0" && dok=1; }
    # (run 454: the depth never came in the whole soak, so this row measured a glass without it)
    [ -n "$dok" ] || [ -n "$LITE" ] || fail "the rebuilt glass had no depth 20 s after the rebuild: the rebuilt row has none of it in"
    # Back out of the rebuilt film and YouTube screens first, as every round does: left open they are
    # a third live activity the round rows never have, which alone put the row 2-11 MB over round 2 in
    # the TV app (runs 51630351819, 51809585779, 51896775734; activities=3 against 2) and 15 MB in the
    # OS (run 821, back at round 2's level a round later). A rebuilt screen something still holds
    # shows as leaked= and in the heap all the same.
    for a in "$YT_ACT" "$FILMS_ACT"; do
      adb shell am start -n "$a" > /dev/null 2>&1; sleep 3
      for _ in 1 2 3 4; do case "$(resumed)" in *"${a##*/}"*) key BACK; sleep 1.5 ;; *) break ;; esac; done
    done
    start_home > /dev/null; sleep 3
    sleep 2
    sample rebuilt
    leak_heap rebuilt
  fi
done

heap_bitmaps

# How fast the remote was answered over the whole soak: from the key to the end of the first frame
# drawn after it (OsAnswer), and what of it was the press's own work on the main thread
hlog | grep "answers round$CYCLES:" | sed 's/.*answers round[0-9]*: //' > "$OUT/health-answers.txt"
if [ -s "$OUT/health-answers.txt" ]; then
  md "- The remote answered (key to picture, on the emulator's software graphics):"
  while IFS= read -r l; do md "  - $l"; done < "$OUT/health-answers.txt"
else warn "the app said nothing of how fast it answered the remote (OsAnswer)"; fi

# (Home's own film is one; a player a page never let go of is one more each round)
md "- Films played in the soak: $films_played of $CYCLES · decoders the app held behind each round, on Home: $(awk '{ printf "%s%s", (NR > 1 ? ", " : ""), $2 }' "$OUT/health-codecs.txt" 2>/dev/null)"
c1=$(awk 'NR == 1 { print $2 }' "$OUT/health-codecs.txt" 2>/dev/null); c2=$(awk 'END { print $2 }' "$OUT/health-codecs.txt" 2>/dev/null)
[ "${c2:-0}" -gt $((${c1:-0} + 1)) ] && fail "decoders left behind: $c1 held on Home after round 1, $c2 after round $CYCLES (health-codecs.txt)"
[ -n "$film_at" ] && [ "$films_played" -eq 0 ] && warn "no film in the soak said it had started"

# --- 3. Idle ----------------------------------------------------------------------------------------
start_home > /dev/null; sleep 25
thread_ticks > "$OUT/idle-t0.txt"; glass0=$(adb logcat -d -s NeonGlass:I NeonGlassPerf:I 2>/dev/null | wc -l)
# (and the frames hwui drew meanwhile, by window: run 507's RenderThread took 1.6% of a core with
# main at 0.3%, round 9's 0.3%: whether Home still draws frames when nothing moves, and which
# window does, the speed critic, round 10)
adb shell dumpsys gfxinfo "$PKG" reset > /dev/null 2>&1
w0=$(main_wakes); t0=$(cpu_ticks); sleep 60; t1=$(cpu_ticks); w1=$(main_wakes)
home_wakes=$(awk -v a="${w0:-0}" -v b="${w1:-0}" 'BEGIN { printf "%.1f", (b - a) / 60 }')
adb shell dumpsys gfxinfo "$PKG" 2>/dev/null | tr -d '\r' > "$OUT/health-idle-gfx.txt"
thread_ticks > "$OUT/idle-t1.txt"
idle_frames=$(sed -n 's/^Total frames rendered: *//p' "$OUT/health-idle-gfx.txt" | head -n 1)
idle_windows=$(awk '/^Window: /{ w = $2 } /^Total frames rendered:/ && w != "" { n = $NF; if (n > 0) { sub(/.*\//, "", w); printf "%s%s %d", (c++ ? ", " : ""), w, n } }' "$OUT/health-idle-gfx.txt")
home_idle=$(awk -v a="$t0" -v b="$t1" 'BEGIN { printf "%.1f", (b - a) / 60 }')
home_top=$(top_threads "$OUT/idle-t0.txt" "$OUT/idle-t1.txt")
# On the Google TV app Home plays Deep Blue on the video plane (SurfaceView, the TV's own
# decoder): the emulator's software decode answers through these threads, so in the TV app's
# pass the budget is for the rest, the interface, and the film's share is reported beside it
home_video=""
if [ -n "$LITE" ]; then
  home_video=$(awk 'NR == FNR { was[$1] = $2; next } { d = $2 - ($1 in was ? was[$1] : 0); if (d > 0 && $3 ~ /^(HwBinder|ExoPlayer|MediaCodec|CodecLooper|Playback)/) s += d } END { printf "%.1f", s / 60 }' "$OUT/idle-t0.txt" "$OUT/idle-t1.txt")
  home_all=$home_idle
  home_idle=$(awk -v a="$home_all" -v v="$home_video" 'BEGIN { d = a - v; if (d < 0) d = 0; printf "%.1f", d }')
  echo "idle: Home settled ${home_all}% of a core, of it the Home film's decode ${home_video}%, the interface ${home_idle}%"
fi
# What the glass said while Home sat still (a size step or a restart would show here)
adb logcat -d -s NeonGlass:I NeonGlassPerf:I DeepBlueTide:I 2>/dev/null | tr -d '\r' > "$OUT/health-glass.txt"
home_glass=$(tail -n +"$(( ${glass0:-0} + 1 ))" "$OUT/health-glass.txt" | sed 's/.*NeonGlass[A-Za-z]*: //' | sort | uniq -c | sort -rn | head -n 3 \
  | awk '{ c = $1; $1 = ""; printf "%s%dx%s", (NR > 1 ? "; " : ""), c, $0 }')
# Another app in front (the system's Settings): the OS app should then cost about nothing
adb shell am start -a android.settings.SETTINGS > /dev/null 2>&1; sleep 25
thread_ticks > "$OUT/idle-t0.txt"
w0=$(main_wakes); t0=$(cpu_ticks); sleep 60; t1=$(cpu_ticks); w1=$(main_wakes)
behind_wakes=$(awk -v a="${w0:-0}" -v b="${w1:-0}" 'BEGIN { printf "%.1f", (b - a) / 60 }')
thread_ticks > "$OUT/idle-t1.txt"
behind_top=$(top_threads "$OUT/idle-t0.txt" "$OUT/idle-t1.txt")
rm -f "$OUT/idle-t0.txt" "$OUT/idle-t1.txt"
behind=$(awk -v a="$t0" -v b="$t1" 'BEGIN { printf "%.1f", (b - a) / 60 }')
threads_behind=$(adb shell ls "/proc/$(pid)/task" 2>/dev/null | wc -l)
start_home > /dev/null; sleep 4
echo "idle: Home settled ${home_idle}% of a core, behind another app ${behind}%; main woken $home_wakes and $behind_wakes times a second"

# --- 4. What went wrong ----------------------------------------------------------------------------
adb shell am broadcast -a com.neontokyo.os.HEALTH --es do strict > /dev/null 2>&1; sleep 3
hlog > "$OUT/health-log.txt"
adb logcat -d -s NeonStrict:W 2>/dev/null | tr -d '\r' > "$OUT/health-strict.txt"
adb logcat -d -b crash 2>/dev/null | tr -d '\r' > "$OUT/health-crashes.txt"
adb logcat -d -s NeonHealth:W 2>/dev/null | tr -d '\r' | grep -A200 "STALL" > "$OUT/health-stalls.txt" || true
adb shell cat "/sdcard/Android/data/$PKG/files/health/journal.txt" > "$OUT/health-journal.txt" 2>/dev/null \
  || adb shell su 0 cat "/data/media/0/Android/data/$PKG/files/health/journal.txt" > "$OUT/health-journal.txt" 2>/dev/null || true
adb shell dumpsys meminfo "$PKG" > "$OUT/health-meminfo.txt" 2>&1
maps end
crashes=$(grep -c "Process: $PKG," "$OUT/health-crashes.txt" || true)
anrs=$(grep -c answered "$OUT/health-anr.txt" 2>/dev/null || true)
# (by the system's record: the OS app's own, and all; a dialog answered twice is one ANR)
anrs_app=$(awk '$4 != "-" && $5 == "app" {print $4}' "$OUT/health-anr.txt" 2>/dev/null | sort -u | wc -l)
anrs_all=$(awk '$4 != "-" {print $4}' "$OUT/health-anr.txt" 2>/dev/null | sort -u | wc -l)
# (the OS app's own, by where its main thread stood: in code of its own fails the run; waiting on
# the emulator's software draw, or idle while the system was late, is the emulator's)
anrs_code=$(awk '$4 != "-" && $5 == "app" && $6 == "code" {print $4}' "$OUT/health-anr.txt" 2>/dev/null | sort -u)
anrs_draw=$(awk '$4 != "-" && $5 == "app" && ($6 == "draw" || $6 == "idle") {print $4}' "$OUT/health-anr.txt" 2>/dev/null | sort -u | wc -l)
stalls=$(grep -c "STALL" "$OUT/health-stalls.txt" || true)
# (a freeze counts against the app when its main thread stood in the app's own code: one of the
# first frames is com.lumera's and none is a wait on the draw, which on the emulator's software GL
# is the emulator's; the speed critic, round 7: freezes in app code never failed)
# (nor one where main stood in plain code but was hardly on a core: the machine was, not the code;
# a wait of the app's own, on a lock, the disk or another process, still counts)
# (the freezes in $1, a log, that are the app's own)
code_stalls() { awk '
  function out() { if (own && !draw && !starved) print head }
  /NeonHealth: STALL/ { if (head != "") out(); head = $0; n = 0; draw = 0; own = 0; starved = 0
    core = 100; if (match($0, /on a core [0-9]+/)) core = substr($0, RSTART + 10, RLENGTH - 10) + 0
    next }
  /NeonHealth: beside it:/ { n = 99; next }
  head != "" && n < 40 && /NeonHealth: +at / {
    n++
    # (a wait on the draw or an idle loop at the top is the emulator; app frames or Compose itself (its
    # layout, composition or drawing) anywhere in the first 40 lines are the app: round 8 saw 8.2 s
    # in a Compose measure pass, with nothing of the app in the top four)
    if (n <= 2 && $0 ~ /HardwareRenderer[.]n|RenderProxy|ThreadedRenderer|nativePollOnce|dequeueBuffer|eglSwapBuffers|DrawFrameTask/) draw = 1
    if (n == 1 && core < 35 && $0 !~ /Native Method|:-2|[.]wait\(|[.]park/) starved = 1
    if ($0 ~ /at com[.]lumera[.]|at androidx[.]compose[.]/) own = 1
  }
  END { if (head != "") out() }' "$1" 2>/dev/null | sed 's/.*NeonHealth: //'; }
stalls_code=$(code_stalls "$OUT/health-stalls.txt")
# Android's own dump of every thread at the first freezes, taken while the main thread was still
# stuck (OsHealth asks for it with SIGQUIT): RenderThread and the glass's GL thread with native stacks
dumped=$(adb logcat -d -s NeonHealth:W 2>/dev/null | grep -c "full thread dump asked" || true)
if [ "${dumped:-0}" -gt 0 ]; then
  for f in $(adb shell su 0 sh -c "'ls -t /data/anr/ | grep ^trace_ | head -n $dumped'" 2>/dev/null | tr -d '\r'); do
    { echo "=== $f"; adb shell su 0 cat "/data/anr/$f" 2>/dev/null | tr -d '\r' | awk '
        NR <= 3 { print }
        /^"/ { p = ($0 ~ /^"(main|RenderThread|NeonGlass|hwuiTask[0-9]*|GLThread[^"]*)"/); n = 0 }
        p && n < 45 { print; n++ }'; } >> "$OUT/health-stall-dumps.txt"
  done
fi
# What RenderThread was doing in each of those dumps (main waits on it in every boot freeze):
# Skia building a shader program (GrGLProgramBuilder, glLinkProgram, glCreateShader: the box pays
# that once per install, its shader cache keeps them, the emulator's GL every process), a texture
# upload, a buffer from the screen, or the draw itself (the speed critic, round 9: the boot
# freezes were first put on the depth's upload, the dumps had shaders in all four)
stall_kinds=""
if [ -s "$OUT/health-stall-dumps.txt" ]; then
  stall_kinds=$(awk '
    function out() { if (dump != "") { k = shader ? "shader compile" : (upload ? "texture upload" : (deq ? "waiting for a buffer" : (draw ? "drawing" : "other"))); print k } }
    /^=== / { out(); dump = $2; rt = 0; shader = 0; upload = 0; deq = 0; draw = 0; next }
    /^"/ { rt = ($0 ~ /^"RenderThread"/); next }
    rt && /GrGLProgramBuilder|glLinkProgram|glCreateShader|glCompileShader|CompileAndAttachShader/ { shader = 1 }
    rt && /glTexSubImage2D|glTexImage2D|uploadTexture|uploadBitmap/ { upload = 1 }
    rt && /dequeueBuffer/ { deq = 1 }
    rt && /CanvasContext::draw/ { draw = 1 }
    END { out() }' "$OUT/health-stall-dumps.txt" | sort | uniq -c | sed 's/^ *\([0-9]*\) \(.*\)/\2 \1/' | paste -sd ',' | sed 's/,/, /g')
fi
kinds=$(grep -c "^.*NeonHealth: strict [0-9]*x " "$OUT/health-log.txt" || true)
# (exceptions the OS's long-lived scopes caught instead of crashing: OsHealth.guard)
caught=$(grep -c "NeonHealth: CAUGHT in " "$OUT/health-log.txt" || true)

# --- 4b. The relit film drawn smaller ----------------------------------------------------------------
# On a chip that can't relight every 4K pixel 60 times a second the glass draws the relit film
# smaller and stretches it (NeonGlassRenderer TIDE_SCALES). The emulator never needs it, so the
# pass asks for half size and checks the screen still shows the film whole, not black. (After the
# logs are collected: it restarts the app, whose StrictMode counts the summary asks for.)
mean_of() {  # mean brightness 0..255 of a raw screencap (header = whatever is before w*h*4 bytes)
  python3 - "$1" <<'PY'
import struct, sys
d = open(sys.argv[1], "rb").read()
if len(d) < 16:
    print(0); sys.exit()
w, h = struct.unpack("<II", d[:8])
px = d[max(0, len(d) - w * h * 4):]
step = 4 * 97  # every 97th pixel is plenty
tot = n = 0
for i in range(0, len(px) - 3, step):
    tot += px[i] * 0.299 + px[i + 1] * 0.587 + px[i + 2] * 0.114
    n += 1
print(int(tot / max(n, 1)))
PY
}
tide_check() {
  start_home > /dev/null; sleep 8
  adb exec-out screencap > "$OUT/tide-full.raw"; adb exec-out screencap -p > "$OUT/health-tide-full.png"
  full=$(mean_of "$OUT/tide-full.raw")
  adb shell setprop debug.neon.tidescale 0.5
  local crashed0; crashed0=$(adb logcat -d -b crash 2>/dev/null | grep -c "Process: $PKG," || true)
  adb shell am force-stop "$PKG"; sleep 3
  start_home > /dev/null
  local i seen=""
  for i in $(seq 1 45); do adb logcat -d -s NeonGlassPerf:I | grep -q "of the screen (asked by the test)" && { seen=1; break; }; sleep 1; done
  sleep 8
  adb exec-out screencap > "$OUT/tide-half.raw"; adb exec-out screencap -p > "$OUT/health-tide-half.png"
  half=$(mean_of "$OUT/tide-half.raw")
  rm -f "$OUT/tide-full.raw" "$OUT/tide-half.raw"
  adb shell setprop debug.neon.tidescale 1
  adb shell am force-stop "$PKG"; sleep 3
  start_home > /dev/null; sleep 6
  local crashed1; crashed1=$(adb logcat -d -b crash 2>/dev/null | grep -c "Process: $PKG," || true)
  if [ "${crashed1:-0}" -gt "${crashed0:-0}" ]; then
    tide_note="the OS app crashed with the relit film at half size"
    fail "$tide_note: $(adb logcat -d -b crash 2>/dev/null | tr -d '\r' | grep -A12 "Process: $PKG," | tail -13 | tr '\n' ' ')"
  elif [ -z "$seen" ]; then
    tide_note="not checked: the relight was off (or the glass didn't come up) in the time given"
    warn "relit film at half size: $tide_note"
  elif [ "${half:-0}" -lt 8 ] || [ $(( ${half:-0} * 100 )) -lt $(( ${full:-0} * 60 )) ]; then
    tide_note="brightness $half against $full at full size: the stretched film is missing"
    fail "relit film at half size: $tide_note"
  else
    tide_note="whole (brightness $half against $full at full size)"
  fi
  echo "relit film at half size: $tide_note"
}
tide_note="not run"
tide_check

# --- 4c. An exception nobody caught ------------------------------------------------------------------
# On the box a fault on a background thread or in one coroutine costs that work alone, not Home and
# the film playing (OsSurvive). The probe throws a thread's, a coroutine's on main and one on IO,
# one in a queue's thread (OsLane, whose next message must run) and asks the focus of something that
# isn't on the screen (OsFocus). (After the crash buffer was read: the thread's end is written there
# as a crash.)
if [ -z "$LITE" ]; then
  start_home > /dev/null; sleep 5
  p0=$(adb shell pidof "$PKG" | tr -d '\r' | awk '{print $1}')
  adb logcat -c 2>/dev/null || true
  adb shell am broadcast -a com.neontokyo.os.HEALTH --es do throw > /dev/null 2>&1; sleep 6
  p1=$(adb shell pidof "$PKG" | tr -d '\r' | awk '{print $1}')
  lived=$(adb logcat -d -s NeonHealth:I 2>/dev/null | grep -c "lived through " || true)
  if [ -z "$p1" ] || [ "$p0" != "$p1" ]; then fail "an exception on a background thread or in a coroutine took the whole OS down (pid ${p0:-none} -> ${p1:-none})"
  elif [ "${lived:-0}" -ne 6 ]; then fail "only ${lived:-0} of the probe's 6 lines about uncaught exceptions were lived through"
  else echo "uncaught exceptions: all lived through, pid $p1"; fi
  lived_note="${lived:-0} of 6 lines: lived through"
  # A linked light hub that doesn't answer (unplugged, moved, no network yet after a boot): Home asks
  # it from its Today row every 15 s, and each ask ended the app (the speed critic, round 15)
  adb shell am broadcast -a com.neontokyo.os.HEALTH --es do hubaway > /dev/null 2>&1
  start_home > /dev/null
  for _ in $(seq 1 30); do adb logcat -d -s HomeLights:W 2>/dev/null | grep -q "doesn't answer" && break; sleep 1; done
  sleep 3
  p2=$(adb shell pidof "$PKG" | tr -d '\r' | awk '{print $1}')
  if [ "$p1" != "$p2" ]; then fail "a light hub that doesn't answer took the whole OS down (pid ${p1:-none} -> ${p2:-none})"
  elif ! adb logcat -d -s HomeLights:W 2>/dev/null | grep -q "doesn't answer"; then echo "::warning::the light hub that doesn't answer was never asked"
  else echo "a light hub that doesn't answer: Home stands, pid $p2"; fi
  adb shell am broadcast -a com.neontokyo.os.HEALTH --es do hubgone > /dev/null 2>&1; sleep 2
  # The screen's size changed under the film app (the TV set to bring films up does it, and to
  # Android a remote with letter keys waking up is the same): it is kept, not made anew in the
  # middle of a film (the speed critic, round 17)
  adb shell am start -W -n "$FILMS_ACT" > /dev/null 2>&1; sleep 5
  adb logcat -b events -c 2>/dev/null || true
  adb shell wm size 1280x720; sleep 5
  now=$(adb shell dumpsys activity activities 2>/dev/null | tr -d '\r' | grep -m1 "ResumedActivity")
  adb shell wm size 1920x1080; sleep 5
  again=$(adb logcat -b events -d 2>/dev/null | tr -d '\r' | grep "relaunch" | grep "lumera" || true)
  if [ -n "$again" ]; then fail "the film app was made anew as the screen changed its size: $(echo "$again" | head -n 1 | cut -c1-200)"
  elif ! echo "$now" | grep -q MainActivity; then warn "the film app wasn't in front as the screen changed its size ($now)"
  else echo "the screen's size changed under the film app: kept"; fi
  # The process put away by Android with a film and a video behind Home (days later, for memory),
  # and each app opened again: its page comes back, what it was once started with doesn't play by
  # itself (the speed critic, round 18)
  put_away() {
    local a; start_home > /dev/null; sleep 4
    a=$(pid); [ -n "$a" ] && adb shell su 0 kill -9 "$a"
    for _ in $(seq 1 40); do sleep 1; [ -n "$(pid)" ] && [ "$(pid)" != "$a" ] && break; done
    start_home > /dev/null; sleep 10
  }
  if [ -n "$film_at" ]; then
    n0=$(adb logcat -d -s NeonStart:I 2>/dev/null | grep -c "done")
    adb shell am start -f 0x10008000 -n "$FILMS_ACT" --es nt_play "'$film_at'" > /dev/null 2>&1
    # (a task begun anew asks who is watching first: run 781 waited there for a film)
    sleep 8; films_in
    for _ in $(seq 1 40); do [ "$(adb logcat -d -s NeonStart:I 2>/dev/null | grep -c "done")" -gt "$n0" ] && break; sleep 1; done
    if [ "$(adb logcat -d -s NeonStart:I 2>/dev/null | grep -c "done")" -le "$n0" ]; then warn "no film to put away: the old film was not tried"
    else
      # (Play for a film left behind Home, from the Control Center, a phone or the remote: its screen
      # comes back with it. It was heard with no picture until the speed critic's round 20)
      sleep 4
      five=$(number_key); [ "$five" = "the screen's own" ] || fail "5 on the remote never reaches a film that plays (${five:-nothing said})"
      start_home > /dev/null; sleep 4
      five=$(number_key); [ "$five" = "the screen's own" ] && fail "a film left behind Home kept the number keys from the box"
      # (a film left behind Home took Home's calm pace for held arrows with it, for as long as the
      # app lived: the speed critic, round 24)
      pace=$(adb logcat -d -s NeonKeys:I 2>/dev/null | tr -d '\r' | grep "held arrows" | tail -n 1 | sed 's/.*held arrows: //')
      [ "$pace" = paced ] || fail "a film left behind Home kept the held arrows' pace from Home (${pace:-nothing said})"
      adb logcat -c 2>/dev/null || true
      # (sent by the app itself, as the phone's remote sends it: `cmd media_session dispatch` got as
      # far as Android's session service and never to the film, run 796)
      adb shell am broadcast -a com.neontokyo.os.HEALTH --es do play > /dev/null 2>&1; sleep 7
      if resumed | grep -q MainActivity; then echo "Play behind Home brought the film's screen back ($(adb logcat -d -s FilmSession:I 2>/dev/null | grep -c 'play asked behind Home') ask)"
      elif adb shell dumpsys media_session 2>/dev/null | grep -A12 'neon-film' | grep -q 'state=3\|PLAYING(3)'; then fail "Play behind Home: the film was heard with no picture"
      else
        fail "Play behind Home did nothing: no session took it ($(resumed))"
        { adb logcat -d -t 1500 2>/dev/null | grep -i "session\|HomeApps\|ActivityTaskManager\|MediaKey\|AndroidRuntime"; adb shell dumpsys media_session 2>/dev/null; adb shell cmd media_session dispatch play 2>&1; } | tr -d '\r' > "$OUT/health-film-session.txt"
      fi
      put_away; adb logcat -c 2>/dev/null || true
      adb shell am start -W -n "$FILMS_ACT" > /dev/null 2>&1; sleep 14
      if adb logcat -d -s NeonStart:I NeonSignal:I 2>/dev/null | grep -q "done\|format"; then fail "the film app opened again after its process was put away played the old film by itself"
      elif ! resumed | grep -q MainActivity; then warn "the film app wasn't in front after its process was put away ($(resumed))"
      else echo "the film app put away and opened again: no old film"; fi
    fi
  fi
  adb logcat -c 2>/dev/null || true
  adb shell am start -f 0x10008000 -n "$YT_ACT" --es video jNQXAC9IVRw > /dev/null 2>&1; sleep 6
  if ! adb logcat -d -s NeonYouTube:I 2>/dev/null | grep -q "opened with a video"; then warn "YouTube wasn't opened with a video: the old one was not tried"
  else
    put_away; adb logcat -c 2>/dev/null || true
    adb shell am start -W -n "$YT_ACT" > /dev/null 2>&1; sleep 8
    if adb logcat -d -s NeonYouTube:I 2>/dev/null | grep -q "opened with a video"; then fail "YouTube opened again after its process was put away played the old video by itself"
    elif ! resumed | grep -q YouTubeActivity; then warn "YouTube wasn't in front after its process was put away ($(resumed))"
    else echo "YouTube put away and opened again: no old video"; fi
  fi
  # A media key with nothing playing: the TV starts the service of whoever played last for it, in the
  # foreground, and ten seconds later the app is ended if that was not answered (motion c2, run 927)
  start_home > /dev/null; sleep 4; adb logcat -c 2>/dev/null || true
  p0=$(adb shell pidof "$PKG" | tr -d '\r'); key MEDIA_NEXT
  # (which session the emulator gives the key is its own affair: the start itself, as Android sends it)
  sleep 2; adb shell am start-foreground-service -n "$PKG/com.lumera.app.youtube.YtPlaybackService" -a android.intent.action.MEDIA_BUTTON 2>&1 | grep -i error
  sleep 16
  if adb logcat -d 2>/dev/null | grep -q "did not then call Service.startForeground"; then fail "a media key with nothing playing ended the app"
  elif [ "$(adb shell pidof "$PKG" | tr -d '\r')" != "$p0" ]; then fail "the app's process was another one after a media key with nothing playing"
  else echo "a media key with nothing playing: the app stands ($(adb logcat -d -s NeonYouTube:I 2>/dev/null | grep -c "nothing to play: let go") let go)"; fi
  # A title's page with no network: it says so and opens by itself once the box is online (a light
  # swept over it for ever), and one with more seasons than the screen is wide: the line moves
  # along to them, and Down from it finds the episodes (the speed critic, round 19)
  open_title() { adb shell am start -n "$FILMS_ACT" --ei nt_open_profile 1 --es nt_open_type "$1" --es nt_open_id "$2" --es nt_open_name "'$3'" > /dev/null 2>&1; }
  # whether a season's name has the focus (the focused node's text, or the first text inside it)
  on_season() { tr '>' '\n' < "$1" | grep -A3 'focused="true"' | grep -q 'text="Season [0-9]'; }
  focus_top() { ui_dump /sdcard/ui.xml > /dev/null 2>&1; adb shell cat /sdcard/ui.xml 2>/dev/null | tr '>' '\n' | grep -m1 'focused="true"' | grep -o 'bounds="\[[0-9]*,[0-9]*' | sed 's/.*,//'; }
  adb shell svc wifi disable; adb shell svc data disable; sleep 4
  open_title movie tt0111161 "The Shawshank Redemption"
  if wait_for "No network right now" 40; then
    adb exec-out screencap -p > "$OUT/health-page-offline.png"
    adb shell svc wifi enable; adb shell svc data enable
    # (since film round 70 the button reads "Look again" where no source was found, as here: runs 1079
    # and 1088 failed on a page that had opened)
    # ("Shawshank" and Play stand there from the card at once: the page itself says so in the log)
    for _ in $(seq 1 60); do adb logcat -d -s HandoffOpen:I | grep -q "page up: tt0111161" && break; sleep 2; done
    if adb logcat -d -s HandoffOpen:I | grep -q "page up: tt0111161" && wait_for '"Play\|"Look again\|"Resume' 20; then echo "a page opened with no network opened by itself once online"
    else fail "a title's page opened with no network never opened once the box was online"; fi
  else
    adb exec-out screencap -p > "$OUT/health-page-offline.png"
    adb shell svc wifi enable; adb shell svc data enable
    warn "a title's page with no network didn't say so"
    sleep 10
  fi
  t0=$(date +%s)
  # (asked for while the film's page is still open, as from Home: its page has to give way)
  open_title series tt0096697 "The Simpsons"
  if wait_for 'Season 2' 60; then
    echo "a page with 30+ seasons up after $(( $(date +%s) - t0 )) s"
    # (Down from Play lands on the season's name or on the episode Play starts, then Up on the name)
    for k in DPAD_DOWN DPAD_UP DPAD_DOWN; do
      key $k; sleep 2; ui_dump /sdcard/ui.xml > /dev/null 2>&1
      adb shell cat /sdcard/ui.xml 2>/dev/null | tr -d '\r' > "$OUT/health-many-seasons.xml"
      on_season "$OUT/health-many-seasons.xml" && break
    done
    on_season "$OUT/health-many-seasons.xml" || warn "no season's name in focus on the page of many seasons"
    for _ in $(seq 1 13); do key DPAD_RIGHT; sleep 0.4; done; sleep 1.5
    adb exec-out screencap -p > "$OUT/health-many-seasons.png"
    y0=$(focus_top)
    screen_has 'Season 14' || warn "thirteen steps along the seasons and no Season 14 on the screen"
    key DPAD_DOWN; sleep 2; y1=$(focus_top)
    # (a dump taken while the row still moved comes back empty: runs 801 and 813)
    [ -n "$y1" ] || { sleep 4; y1=$(focus_top); }
    if [ -n "$y0" ] && [ -n "$y1" ]; then
      if [ "$y1" -gt "$y0" ]; then echo "Down from the seasons to the episodes: $y0 -> $y1"
      # (the page scrolls whatever has the focus to the same line, 71 dp down, so a season's name and
      # an episode both read 142, run 789: what tells them apart is whether a name still has it)
      elif ! on_season <(adb shell cat /sdcard/ui.xml 2>/dev/null | tr -d '\r'); then echo "Down from the seasons to the episodes (the line at $y1)"
      else fail "Down from the line of seasons went nowhere ($y0 -> $y1)"; fi
    else warn "no focus read on the page of many seasons (${y0:-none}, ${y1:-none})"; fi
  elif screen_has 'Shawshank'; then fail "a title asked for while another one's page was open: the old page stayed"
  else warn "the page of a series with many seasons never came up"; fi

  # --- 4d. A key held down, and a guide the size of a real service's ---------------------------------
  # Every step before this one taps. A thumb holds: along Home's rows, down the film app's and
  # YouTube's, down a guide of 15,000 channels. What it lands on still has the focus, main never
  # froze in the app's own code on the way, and the guide leaves the memory when it is asked to.
  hold_keys() { # <code> <seconds> (HoldKey.java: the down, the repeats and the up, as a remote sends them)
    if ! adb shell ls /data/local/tmp/holdkey.dex > /dev/null 2>&1; then
      local sdk="${ANDROID_HOME:-$ANDROID_SDK_ROOT}" build tools plat
      build=$(mktemp -d); tools=$(ls -d "$sdk"/build-tools/* | sort -V | tail -1); plat=$(ls -d "$sdk"/platforms/android-* | sort -V | tail -1)
      javac -nowarn --release 8 -cp "$plat/android.jar" -d "$build" "$(dirname "$0")/HoldKey.java" > /dev/null 2>&1 \
        && "$tools/d8" --min-api 30 --lib "$plat/android.jar" --output "$build" "$build/HoldKey.class" > /dev/null 2>&1 \
        && adb push "$build/classes.dex" /data/local/tmp/holdkey.dex > /dev/null || return 1
    fi
    adb shell CLASSPATH=/data/local/tmp/holdkey.dex app_process /system/bin HoldKey "$1" "$(($2 * 1000))" 2>&1 | tr -d '\r' | grep -q '^held key'
  }
  helds=0
  held() { # <where, in words> <code> <seconds>
    if ! hold_keys "$2" "$3"; then warn "no key could be held ($1)"; return; fi
    helds=$((helds + 1)); sleep 2
    local i dump=""
    for i in 1 2 3; do
      ui_dump /sdcard/ui.xml > /dev/null 2>&1; dump=$(adb shell cat /sdcard/ui.xml 2>/dev/null | tr -d '\r')
      case "$dump" in *'focused="true"'*) return ;; esac
      sleep 3
    done
    adb exec-out screencap -p > "$OUT/health-held-$(echo "$1" | tr -c 'a-zA-Z\n' '-').png"
    case "$dump" in *"$PKG"*) fail "a key held down $1: nothing had the focus after it" ;; *) warn "the screen could not be read after a key held down $1" ;; esac
  }
  start_home > /dev/null; sleep 5; adb logcat -c 2>/dev/null || true
  held "along Home" 22 4; held "back along Home" 21 4; held "down Home" 20 3; held "up Home" 19 3
  start_home > /dev/null; sleep 3
  adb shell am start -f 0x10008000 -n "$FILMS_ACT" > /dev/null 2>&1; sleep 9; films_in
  wait_for "Continue\\|Popular\\|Trending\\|Top\\|Search" 30 || warn "the film app showed no rows for the held keys"
  held "down the film app" 20 5; held "along a row of films" 22 6; held "up the film app" 19 5
  start_home > /dev/null; sleep 3
  adb shell am start -n "$YT_ACT" > /dev/null 2>&1; sleep 9
  held "down YouTube" 20 5; held "along a row of videos" 22 5; held "up YouTube" 19 5
  start_home > /dev/null; sleep 4
  mkdir -p /tmp/bigguide
  python3 - /tmp/bigguide <<'PY'
import sys, time
out, n = sys.argv[1], 15000
groups = ["SE", "NO", "DK", "UK", "US", "DE", "FR", "ES", "IT", "NL", "PL", "TR", "GR", "PT", "Sport", "Film", "Kids", "News", "Music", "24-7"]
now = int(time.time()) // 1800 * 1800
t = lambda s: time.strftime("%Y%m%d%H%M%S +0000", time.gmtime(s))
with open(out + "/big.m3u", "w") as f:
    f.write("#EXTM3U\n")
    for i in range(n):
        g = groups[i * len(groups) // n]
        f.write('#EXTINF:-1 tvg-id="c%d" tvg-name="%s: Channel %d HD" group-title="%s",%s: Channel %d HD\nhttp://localhost:8095/none/%d.ts\n' % (i, g, i, g, g, i, i))
words = ["Morning", "Evening", "Night", "Late", "World", "City", "Ocean", "Winter", "Neon", "Silent"]
with open(out + "/big.xml", "w") as f:
    f.write('<?xml version="1.0" encoding="UTF-8"?>\n<tv>\n')
    for i in range(n):
        f.write('<channel id="c%d"><display-name>Channel %d HD</display-name></channel>\n' % (i, i))
    for i in range(n):
        at = now - 3600
        for k in range(9):
            f.write('<programme start="%s" stop="%s" channel="c%d"><title>%s %s %d</title><desc>A made-up programme, as long as the text a provider sends along with each of them usually is, more or less.</desc></programme>\n' % (t(at), t(at + 3600), i, words[(i + k) % 10], words[(i * 3 + k) % 10], k))
            at += 3600
    f.write("</tv>\n")
PY
  (cd /tmp/bigguide && exec python3 -m http.server 8095 --bind 127.0.0.1) > /dev/null 2>&1 &
  BIG_SRV=$!
  trap 'kill $ANR_WATCH ${FILM_SRV:-} $BIG_SRV 2>/dev/null' EXIT
  adb reverse tcp:8095 tcp:8095 > /dev/null
  sample beforeguide
  adb shell am start -n "$FILMS_ACT" --es nt_iptv "http://localhost:8095/big.m3u" --es nt_epg "http://localhost:8095/big.xml" > /dev/null 2>&1
  for _ in $(seq 1 90); do adb logcat -d -s LiveTv:I 2>/dev/null | grep -q "Guide for " && break; sleep 2; done
  big_read=$(adb logcat -d -s LiveTv:I 2>/dev/null | tr -d '\r' | grep -E "channels in|Guide for|could not" | sed 's/.*LiveTv *: //' | paste -sd ';' | sed 's/;/ · /g')
  if ! echo "$big_read" | grep -q "Guide for"; then fail "a guide of 15,000 channels never came in (${big_read:-nothing said})"
  else
    sleep 8
    sample bigguide
    held "down a guide of 15,000 channels" 20 8
    adb exec-out screencap -p > "$OUT/health-big-guide.png"
    held "up that guide" 19 4
    # Down held in a channel goes past the others: each of them was asked of the provider and
    # dropped again, 8 a second (the speed critic, round 24). Now the one it stops at is
    key DPAD_CENTER; sleep 4
    tuned() { adb logcat -d -s LiveTvPlayer:I 2>/dev/null | grep -c "tuned to"; }
    t0=$(tuned)
    if [ "$t0" -eq 0 ]; then warn "OK in the big guide opened no channel: holding Down in one was not tried"
    else
      five=$(number_key); [ "$five" = "the screen's own" ] || fail "5 on the remote never reaches Live TV (${five:-nothing said})"
      if hold_keys 20 4; then
        helds=$((helds + 1)); sleep 2; zapped=$(( $(tuned) - t0 ))
        if [ "$zapped" -eq 0 ]; then fail "Down held for 4 s in a channel changed no channel"
        # (one as it goes down, one where it stops; a few more where the emulator itself paused)
        elif [ "$zapped" -gt 8 ]; then fail "Down held for 4 s in a channel asked for $zapped channels on the way"
        else echo "Down held for 4 s in a channel: $zapped asked for"; fi
        zap_note=", held in a channel: $zapped asked for"
      fi
      # (one press is one channel, at once)
      t0=$(tuned); key DPAD_DOWN; sleep 3
      [ "$(tuned)" -gt "$t0" ] || fail "one press of Down in a channel, after a held one, changed nothing"
    fi
    key BACK; sleep 2
    start_home > /dev/null; sleep 4
    # (half an hour behind Home, or as here the box short of memory: the guide goes)
    adb shell am send-trim-memory "$PKG" RUNNING_CRITICAL > /dev/null 2>&1; sleep 4
    gone=$(adb logcat -d -s LiveTv:I 2>/dev/null | grep -c "guide let go" || true)
    sample guidegone
    j() { field java "$(grep "^sample $1 " "$OUT/health-samples.txt" | tail -n 1)"; }
    big_mb="Java $(( $(j beforeguide || echo 0) / 1024 )) MB before, $(( $(j bigguide || echo 0) / 1024 )) with it, $(( $(j guidegone || echo 0) / 1024 )) after"
    if [ "${gone:-0}" -eq 0 ]; then warn "the guide was not let go of when the box ran short of memory ($big_mb)"
    elif [ $(( ($(j guidegone) - $(j beforeguide)) / 1024 )) -gt 45 ]; then fail "a guide let go of stayed in memory: $big_mb"; fi
  fi
  kill "$BIG_SRV" 2>/dev/null
  adb logcat -d -s NeonHealth:W 2>/dev/null | tr -d '\r' | grep -A200 "STALL" > "$OUT/health-held-stalls.txt" || true
  held_code=$(code_stalls "$OUT/health-held-stalls.txt")
  [ -n "$held_code" ] && fail "the main thread froze in the app's own code with a key held or the big guide: $(echo "$held_code" | head -n 3 | tr '\n' ' ')(where: health-held-stalls.txt)"
  held_crash=$(adb logcat -d -b crash 2>/dev/null | grep -c "Process: $PKG," || true)
  [ "${held_crash:-0}" -gt 0 ] && fail "the OS app crashed with a key held or the big guide: $(adb logcat -d -b crash 2>/dev/null | tr -d '\r' | grep -A3 "Process: $PKG," | head -4 | tr '\n' ' ')"
  held_note="$helds holds; big guide: ${big_read:-none}${zap_note:-}; ${big_mb:-not measured}; freezes: $(grep -c STALL "$OUT/health-held-stalls.txt" || true) ($(echo "$held_code" | grep -c .) in app code)"
  echo "held keys: $held_note"
fi

# --- 5. The summary ----------------------------------------------------------------------------------
md "## Memory and resources per round (after two full GCs)"
md ""
md "| round | PSS MB | Java MB | native MB | graphics MB | threads | open files | activities | leaked |"
md "|---|---|---|---|---|---|---|---|---|"
while read -r line; do
  label=$(echo "$line" | awk '{print $2}')
  mb() { awk -v k="$(field "$1" "$line")" 'BEGIN { if (k == "" || k < 0) print "?"; else printf "%.0f", k / 1024 }'; }
  md "| $label | $(mb pss) | $(mb java) | $(mb native) | $(mb graphics) | $(field threads "$line") | $(field fds "$line") | $(field activities "$line") | $(field leaked "$line") |"
done < "$OUT/health-samples.txt"
md ""
# Growth from round 2 (warmed up) to the last round
first=$(grep "^sample round2 " "$OUT/health-samples.txt" | head -n 1)
last=$(grep "^sample round$CYCLES " "$OUT/health-samples.txt" | head -n 1)
if [ -n "$first" ] && [ -n "$last" ]; then
  # (PSS too from the least of the last two rounds: a round's last burst of native work read as growth,
  # 42 MB in run 1088 whose round 5 stood 3 MB over round 2. What leaks is there in both)
  pssat() { field pss "$(grep "^sample round$1 " "$OUT/health-samples.txt" | head -n 1)"; }
  plast=$(field pss "$last"); pbefore=$(pssat $((CYCLES - 1)))
  [ -n "$pbefore" ] && [ "$pbefore" -lt "$plast" ] && plast=$pbefore
  dpss=$(( (plast - $(field pss "$first")) / 1024 ))
  # (the Java heap from its warmed-up level, the larger of rounds 1 and 2: a cache let go just
  # before one sample, as round 2 caught on the Google TV app with its catalogs online (Java 22,
  # 21, 11, then 22-27 MB and falling over rounds 4-6), read as 15 MB of growth that was never there)
  r1=$(grep "^sample round1 " "$OUT/health-samples.txt" | head -n 1)
  jwarm=$(field java "$first"); [ -n "$r1" ] && [ "$(field java "$r1")" -gt "$jwarm" ] && jwarm=$(field java "$r1")
  djava=$(( ($(field java "$last") - jwarm) / 1024 ))
  # (threads and open files stand between bounds: a connection is kept a minute or five after its
  # request, and with the film app's catalogs in the soak one round had 14 threads and 73 files
  # more than round 2 with nothing kept, run 749: 92 98 87 98 106 and 566 676 640 623 639. A leak
  # never comes down again, so it is the least of the last two rounds against the most of rounds 2-3)
  of() { grep "^sample round$2 " "$OUT/health-samples.txt" | head -n 1 | tr ' ' '\n' | sed -n "s/^$1=//p"; }
  grown() { local a b c d; a=$(of "$1" 2); b=$(of "$1" 3); c=$(of "$1" $((CYCLES - 1))); d=$(of "$1" "$CYCLES"); b=${b:-$a}; c=${c:-$d}; [ "$b" -gt "$a" ] && a=$b; [ "$d" -lt "$c" ] && c=$d; echo $((c - a)); }
  dthreads=$(grown threads)
  # (a picture on the GPU is two files on the emulator, a pipe and an address block, one buffer on
  # the box: the picture cache still filling in rounds 3-4 read as 32 files leaked, run 789, with
  # every other kind level. They are counted apart, with room for a cache but not for a leak)
  buffers() { sed -n "s/^files round$1: .*goldfish_address_space=\([0-9]*\).*/\1/p" "$OUT/health-files.txt" 2>/dev/null | head -n 1; }
  plain() { local n b; n=$(of fds "$1"); b=$(sed -n "s/^files round$1: .*goldfish_pipe=\([0-9]*\).*/\1/p" "$OUT/health-files.txt" 2>/dev/null | head -n 1); echo $(( ${n:-0} - ${b:-0} - $(buffers "$1" | grep . || echo 0) )); }
  least() { [ "$1" -lt "$2" ] && echo "$1" || echo "$2"; }
  most() { [ "$1" -gt "$2" ] && echo "$1" || echo "$2"; }
  dfds=$(( $(least "$(plain $((CYCLES - 1)))" "$(plain "$CYCLES")") - $(most "$(plain 2)" "$(plain 3)") ))
  dbuf=0
  if [ -n "$(buffers 2)" ] && [ -n "$(buffers 3)" ] && [ -n "$(buffers $((CYCLES - 1)))" ] && [ -n "$(buffers "$CYCLES")" ]; then
    dbuf=$(( $(least "$(buffers $((CYCLES - 1)))" "$(buffers "$CYCLES")") - $(most "$(buffers 2)" "$(buffers 3)") ))
  fi
  md "Growth from round 2 to round $CYCLES: PSS ${dpss} MB, Java ${djava} MB (from rounds 1-2's higher), threads ${dthreads}, open files ${dfds}, pictures' buffers ${dbuf} (the least of the last two rounds against the most of rounds 2-3)."
  for r in round2 "round$CYCLES"; do grep "^parts $r:" "$OUT/health-parts.txt" 2>/dev/null | head -n 1 | sed 's/^parts \(.*\):/- PSS in kB at \1:/' >> "$SUMMARY"; done
  [ "$dthreads" -gt 6 ] && fail "threads grew by $dthreads and stayed (a thread leak: see health-threads.txt)"
  [ "$dfds" -gt 20 ] && fail "open files grew by $dfds and stayed (a file/socket leak: see health-files.txt)"
  [ "$dbuf" -gt 60 ] && fail "pictures' buffers grew by $dbuf and stayed (see health-files.txt and health-bitmaps.txt)"
  # (the speed critic, round 7: 8dfe8830's 27 MB of kept depth bytes passed green; runs since
  # round 2 of this pass measured Java -1..+1 MB and PSS -9..0 MB)
  if [ "$djava" -gt 10 ]; then fail "the Java heap grew by $djava MB over $((CYCLES - 2)) rounds (fails past 10 MB)"
  elif [ "$djava" -gt 4 ]; then warn "the Java heap grew by $djava MB over $((CYCLES - 2)) rounds"; fi
  if [ "$dpss" -gt 40 ]; then fail "PSS grew by $dpss MB over $((CYCLES - 2)) rounds (fails past 40 MB)"
  elif [ "$dpss" -gt 16 ]; then warn "PSS grew by $dpss MB over $((CYCLES - 2)) rounds"; fi
  # (and after every screen was rebuilt: the new glass's depth bytes are let go once in)
  reb=$(grep "^sample rebuilt " "$OUT/health-samples.txt" | head -n 1)
  if [ -n "$reb" ]; then
    jreb=$(field java "$reb")
    # (or in the round after it, whichever is lower: a sample just before a collection stood 7 MB
    # over in run 1017 and 1 MB under in run 1025 with the same code. What is held is in both)
    r3=$(grep "^sample round3 " "$OUT/health-samples.txt" | head -n 1)
    [ -n "$r3" ] && [ "$(field java "$r3")" -lt "$jreb" ] && jreb=$(field java "$r3")
    drj=$(( (jreb - jwarm) / 1024 ))
    md "After every screen was rebuilt: Java ${drj} MB over the warmed-up level."
    if [ "$drj" -gt 10 ]; then fail "the Java heap stood $drj MB over round 2 after every screen was rebuilt (fails past 10 MB)"
    elif [ "$drj" -gt 4 ]; then warn "the Java heap stood $drj MB over round 2 after every screen was rebuilt"; fi
  fi
else
  warn "no round 2 / round $CYCLES samples to compare"
fi
leaks=$(grep -h "leaked " "$OUT/health-log.txt" | grep -v "leaked=0" | sed 's/.*NeonHealth: //' | sort -u)
if [ -n "$leaks" ]; then
  # (the GC root and the references Shark marks as the likely cause, in the failure itself)
  held=""
  if [ -s "$OUT/health-leaks.txt" ]; then
    root=$(grep -m1 "GC Root:" "$OUT/health-leaks.txt" | sed 's/.*GC Root: *//')
    causes=$(awk 'prev ~ /↓/ && /~~~/ { r = prev; sub(/.*↓ */, "", r); print r } { prev = $0 }' "$OUT/health-leaks.txt" \
      | sort -u | head -n 5 | tr '\n' ';' | sed 's/;$//; s/;/; /g')
    [ -n "$root" ] && held=" - held from GC root ${root}${causes:+, likely through: $causes} (heap read at the $heaped sample, health-leaks.txt)"
  elif [ -n "$heaped" ]; then
    held=" - the heap dump taken at the $heaped sample was not read (see the warnings)"
  fi
  # (Android's own list of screens just shown, kept until the main thread has a moment with nothing
  # to do: the emulator's, drawing Home all the time, had none for 24 s, run 784. Only when every
  # holder is that list and the next samples had nothing kept)
  own=$(grep -c '↓ ActivityThread$ActivityClientRecord.nextIdle' "$OUT/health-leaks.txt" 2>/dev/null || true)
  of_all=$(grep -c '^Signature: ' "$OUT/health-leaks.txt" 2>/dev/null || true)
  if [ "${of_all:-0}" -gt 0 ] && [ "${own:-0}" -ge "$of_all" ] && [ "$(echo "$leaks" | grep -c .)" = 1 ] && [ "$(field leaked "$last")" = 0 ]; then
    warn "a screen was still on Android's own list of screens just shown, and gone by the next sample: $leaks"
  else fail "screens kept alive after they were destroyed: $(echo "$leaks" | tr '\n' ' ')$held"; fi
  if [ -s "$OUT/health-leaks.txt" ]; then
    md "### Who keeps the destroyed screens (Shark, from a heap dump at the $heaped sample)"
    md ""
    md '```'
    { sed -n '/APPLICATION LEAKS/,/UNREACHABLE OBJECTS/p' "$OUT/health-leaks.txt"
      grep -A3 "^STACKTRACE" "$OUT/health-leaks.txt"; } | grep -v "^$" | head -n 90 >> "$SUMMARY"
    md '```'
    md ""
  fi
fi
md ""
md "## Idle (CPU of one core, averaged over 60 s)"
md ""
md "- Home settled: ${home_idle}% · behind another app: ${behind}% (threads then: $threads_behind)"
[ -n "$home_video" ] && md "- Google TV app: the interface ${home_idle}% of ${home_all}%; the rest, ${home_video}%, is the Home film on the video plane (the emulator decodes it in software, the TV in its own chip)"
md "- Home settled, by thread: ${home_top:-none}"
md "- Frames drawn by the app's windows in that minute: ${idle_frames:-?}${idle_windows:+ (by window: $idle_windows)}"
md "- Bitmaps held at the end of the soak: $(head -n 1 "$OUT/health-bitmaps.txt" 2>/dev/null || echo "not read")"
[ -s "$OUT/health-bitmaps.txt" ] && tail -n +2 "$OUT/health-bitmaps.txt" | head -n 6 | sed 's/^ */  - /' | while IFS= read -r l; do md "$l"; done
md "- Behind another app, by thread: ${behind_top:-none}"
md "- The main thread was woken $home_wakes times a second with Home settled, $behind_wakes behind another app (YouTube and the film app open behind it)"
awk -v b="$behind_wakes" 'BEGIN { exit !(b > 6) }' && warn "the main thread was woken $behind_wakes times a second behind another app: something of a screen nobody sees goes on (a loop with a delay)"
md "- The glass meanwhile: ${home_glass:-said nothing}"
awk -v b="$behind" 'BEGIN { exit !(b > 8) }' && fail "the OS app used ${behind}% of a core behind another app (it should be about nothing)"
awk -v b="$behind" 'BEGIN { exit !(b > 2 && b <= 8) }' && warn "the OS app used ${behind}% of a core behind another app"
# Home left alone with a tile in focus: the scenes come to rest 20 s after the last key (FocusRest),
# so a settled Home costs the glass and little else (run 51082319792 measured 7.2% before that)
# (twice the budget fails the run; 851faba6 measured 1.8%)
if awk -v b="$home_idle" 'BEGIN { exit !(b > 8) }'; then fail "Home settled used ${home_idle}% of a core with nothing moving (budget 4%, fails past 8%): ${home_top:-}"
elif awk -v b="$home_idle" 'BEGIN { exit !(b > 4) }'; then warn "Home settled used ${home_idle}% of a core with nothing moving (budget 4%): ${home_top:-}"; fi
md ""
md "## The relit film drawn smaller (what a slow chip gets)"
md ""
md "- Half size, stretched: $tide_note"
md ""
md "## Problems"
md ""
[ -z "$LITE" ] && md "- Keys held down and a guide of 15,000 channels: ${held_note:-not run}"
md "- Uncaught exceptions thrown by the probe (a thread's, a coroutine's on main and on IO, a queue's, a focus asked of nothing): ${lived_note:-not run}"
md "- Focus asked of what isn't on the screen, in the walk: $(grep -c "focus asked of what isn't on the screen" "$OUT/health-log.txt" || true) place(s) $(grep -o "isn't on the screen, at .*" "$OUT/health-log.txt" | sed 's/.*at com.lumera.app.//' | sort -u | head -8 | tr '\n' ' ')"
md "- Crashes of the OS app: $crashes · exceptions caught instead of a crash: ${caught:-0} · ANRs of the OS app: ${anrs_app:-0} (in its own code: $(echo "${anrs_code:-}" | grep -c .), waiting on the emulator's draw or idle: ${anrs_draw:-0}; all ANRs: ${anrs_all:-0}, dialogs answered: ${anrs:-0}) · main-thread freezes (> 5 s on the emulator): $stalls${stall_kinds:+ (RenderThread in the dumps: $stall_kinds)} · StrictMode kinds: $kinds"
[ "${caught:-0}" -gt 0 ] && fail "the OS caught $caught exception(s) that would have crashed it: $(grep -m 3 "NeonHealth: CAUGHT in " "$OUT/health-log.txt" | sed 's/.*NeonHealth: //' | tr '\n' ' ')"
[ "${crashes:-0}" -gt 0 ] && fail "the OS app crashed $crashes time(s): $(grep -A3 "Process: $PKG," "$OUT/health-crashes.txt" | head -4 | tr '\n' ' ')"
[ -n "${stalls_code:-}" ] && fail "the main thread froze in the OS app's own code: $(echo "$stalls_code" | head -n 3 | tr '\n' ' ')(where: health-stalls.txt)"
[ -n "${anrs_code:-}" ] && fail "the OS app's own code held its main thread past Android's limit (ANR): $(echo $anrs_code) (where: health-anr-traces.txt)"
md ""
md "### StrictMode, most frequent (count, where: main = main thread, vm = leaks)"
md ""
md '```'
grep "NeonHealth: strict [0-9]*x " "$OUT/health-log.txt" | sed 's/.*NeonHealth: strict //' | head -n 25 >> "$SUMMARY"
md '```'
md ""
md "First stack of each kind: health-strict.txt. Freezes: health-stalls.txt (Android's own dumps of the first ones, RenderThread included: health-stall-dumps.txt)."
md "Threads by name per round: health-threads.txt, open files by kind: health-files.txt. The app's own journal: health-journal.txt."
cat "$SUMMARY"
clock_told "$OUT/clock.txt"
[ -s "$OUT/FAILURES.txt" ] && exit 1 || exit 0
