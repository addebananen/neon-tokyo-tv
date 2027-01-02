#!/usr/bin/env bash
# Neon Tokyo OS motion pass: the OS app's new Apple-style movement recorded as clips, on the
# Android TV image at 1080p (YouTube plays there; the plain 4K image has no working WebView for
# YouTube's sign of life). Clips: switcher.mp4, app-zoom.mp4, film-focus.mp4, yt-motion.mp4, plus stills.
set -u
APK="$1"
OUT="$2"
. "$(dirname "$0")/os-clock.sh"
PKG=${NT_PKG:-com.neontokyo.os}
# The Google TV app leaves out what its TV can't run beside the rest (On TV now, the film in the
# corner, moving cards, On TV on a title's page): those steps are the box's alone
LITE=""; [ "$PKG" = com.neontokyo.tv ] && LITE=1
# Which part of the pass this runner takes (the workflow runs the parts side by side on runners of
# their own, so the whole pass takes as long as its longest part): all, or a, b, c (YouTube),
# m (YouTube Music and the party; until run 766 the end of c, which ran past its forty minutes)
PART="${3:-all}"
# (a letter may be in pieces, b1, b2, b3, b4, each on a runner of its own: "b" runs them all in one go)
want() { [ "$PART" = all ] || [ "${PART%%[0-9]*}" = "$1" ]; }
piece() { [ "$PART" = all ] || [ "$PART" = "$1" ] || [ "$PART" = "${1%%[0-9]*}" ]; }
mkdir -p "$OUT"
: > "$OUT/FAILURES.txt"
step=0
# (each part numbers its shots from its own place, so the parts' shots sort together)
case "$PART" in b) step=20 ;; c) step=70 ;; m|m1) step=179 ;; m2) step=250 ;; l) step=290 ;; esac
# Bare caps of one slowed-down move, one every half second or so (every part uses it)
slow_caps() { local i; for i in $(seq 1 "${2:-5}"); do adb exec-out screencap -p > "$OUT/$1-$i.png"; done; }
fail() { echo "FAIL: $*" | tee -a "$OUT/FAILURES.txt"; }
# (ui_dump, the look at the screen: os-dump.sh)
. "$(dirname "$0")/os-dump.sh"
shot() {
  step=$((step + 1))
  local name w; name=$(printf "%02d-%s" "$step" "$1")
  # (never a shot of the system's "isn't responding" dialog: the watcher answers it with Wait, and
  # the shot waits for it to go, then for the screen under it to be drawn again)
  for w in $(seq 1 12); do adb shell dumpsys window windows 2>/dev/null | grep -q "Application Not Responding" || break; sleep 2; done
  [ "$w" -gt 1 ] && sleep 3
  adb exec-out screencap -p > "$OUT/$name.png"
  ui_dump /sdcard/ui.xml >/dev/null 2>&1 && adb pull /sdcard/ui.xml "$OUT/$name.xml" >/dev/null 2>&1
  echo "step $name"
}
# No OK while the system's "isn't responding" dialog is up (OK there pressed Close app in run
# 51230352976); a quick run of keys or a held one waits once, before it starts (only OK is
# checked key by key here: a dumpsys before every key would sit inside the clips' motion)
# (each press given at most 20 s: run 690's walk stood still for 27 minutes after a step, the part's
# whole time, with nothing more said)
anr_up() { timeout 10 adb shell dumpsys window windows 2>/dev/null | grep -q "Application Not Responding"; }
anr_wait() { if anr_up; then for _ in $(seq 1 12); do sleep 2; anr_up || break; done; sleep 3; fi; }
key() { for k in "$@"; do
  case "$k" in DPAD_CENTER|ENTER|KEYCODE_DPAD_CENTER|KEYCODE_ENTER|23|66) anr_wait ;; esac
  timeout 20 adb shell input keyevent "$k"; sleep 0.8; done; }
quick() { anr_wait; for k in "$@"; do adb shell input keyevent "$k"; sleep 0.45; done; }
screen_has() { ui_dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml 2>/dev/null | grep -qi "$1"; }
# (a look at the screen is quick now: the seconds are three to a try, what a try used to take)
wait_for() { local end=$((SECONDS + $2 * 3)); while :; do screen_has "$1" && return 0; [ "$SECONDS" -ge "$end" ] && return 1; sleep 0.7; done; }
# A line on the screen tapped by its words (a uiautomator dump: only what is on the screen)
tap_text() {
  ui_dump /sdcard/ui.xml >/dev/null 2>&1
  local b
  b=$(adb shell cat /sdcard/ui.xml 2>/dev/null | tr '>' '\n' | grep -m1 "text=\"$1" | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ')
  [ -n "$b" ] || return 1
  set -- $b
  adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
}
# (a menu's lines scroll inside its card: a line below its foot is brought up with Down, a step
# at a time, until it is on the screen to be tapped)
tap_seek() {
  local i
  for i in $(seq 0 12); do
    tap_text "$1" && return 0
    adb shell input keyevent DPAD_DOWN; sleep 0.5
  done
  return 1
}
# focus_seek <text> <key> [presses]: presses the key (at most 14 times) until the element in focus holds the text (a TV row
# takes no tap: it answers the remote only), then leaves it in focus
focus_seek() {
  local i
  for i in $(seq 0 "${3:-14}"); do
    ui_dump /sdcard/ui.xml >/dev/null 2>&1
    adb shell cat /sdcard/ui.xml > "$OUT/.focus.xml" 2>/dev/null
    python3 - "$OUT/.focus.xml" "$1" "$OUT/focus-seek.txt" <<'PY_FOCUS' && return 0
import sys, xml.etree.ElementTree as ET
log = open(sys.argv[3], "a")
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    log.write("seek %s: no dump\n" % sys.argv[2]); sys.exit(1)
for n in root.iter("node"):
    if n.get("focused") == "true":
        words = [d.get("text", "") for d in n.iter("node")] + [d.get("content-desc", "") for d in n.iter("node")]
        # (what held the focus at each step, so a seek that never got there says where it was)
        log.write("seek %s: focus on %s\n" % (sys.argv[2], " | ".join(w for w in words if w)[:120]))
        sys.exit(0 if any(sys.argv[2] in w for w in words) else 1)
log.write("seek %s: nothing in focus\n" % sys.argv[2])
sys.exit(1)
PY_FOCUS
    adb shell input keyevent "$2"; sleep 0.4
  done
  return 1
}
# hold_keys <code> <seconds>: a key held down like a thumb on the remote (HoldKey.java injects
# the down, the repeats and the up; `input keyevent` can only tap)
hold_keys() {
  anr_wait
  if ! adb shell ls /data/local/tmp/holdkey.dex >/dev/null 2>&1; then
    local sdk="${ANDROID_HOME:-$ANDROID_SDK_ROOT}" build tools
    build=$(mktemp -d)
    tools=$(ls -d "$sdk"/build-tools/* | sort -V | tail -1)
    echo "building HoldKey" >> "$OUT/holdkey.txt"
    javac -nowarn --release 8 -cp "$sdk/platforms/android-30/android.jar" -d "$build" "$(dirname "$0")/HoldKey.java" &&
      "$tools/d8" --min-api 30 --lib "$sdk/platforms/android-30/android.jar" --output "$build" "$build/HoldKey.class" &&
      adb push "$build/classes.dex" /data/local/tmp/holdkey.dex >/dev/null || return 1
  fi
  adb shell CLASSPATH=/data/local/tmp/holdkey.dex app_process /system/bin HoldKey "$1" "$(awk -v s="$2" 'BEGIN { printf "%d", s * 1000 }')" >> "$OUT/holdkey.txt" 2>&1
}
# record <name> <seconds>: a clip of the screen at 1080p while the following steps run
record() { adb shell screenrecord --time-limit "$2" --size 1920x1080 --bit-rate 10000000 "/sdcard/$1.mp4" > /dev/null 2>&1 & REC=$!; sleep 1; }
record_end() { adb shell pkill -INT screenrecord > /dev/null 2>&1; sleep 1; wait "$REC" 2>/dev/null; adb pull "/sdcard/$1.mp4" "$OUT/$1.mp4" > /dev/null 2>&1 || fail "no clip $1"; }

# (piece l: every press timed by the app itself, asked for before it first starts)
if want l; then adb shell setprop debug.neon.health answers > /dev/null 2>&1 || true; fi
adb install -r -g "$APK" > "$OUT/install.txt" 2>&1 || { fail "install: $(cat "$OUT/install.txt")"; exit 1; }
# The slow software-drawn emulator now and then holds the main thread past Android's limit, and
# the "isn't responding" dialog then stayed over every shot after it (run 145); hiding error dialogs
# instead has the system kill the app (run 146: Home died in the middle of the theme picker). So a
# watcher answers the dialog with Wait, as someone at the TV would, and notes it in anr.txt
anr_watch() {
  while sleep 3; do
    adb shell dumpsys window windows 2>/dev/null | grep -q "Application Not Responding" || continue
    ui_dump /sdcard/anr.xml > /dev/null 2>&1
    b=$(adb shell cat /sdcard/anr.xml 2>/dev/null | grep -o 'text="Wait"[^>]*bounds="[^"]*"' | grep -o '\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]' | head -n 1)
    [ -n "$b" ] || continue
    set -- $(echo "$b" | sed 's/\]\[/ /; s/[][]//g; s/,/ /g')
    adb shell input tap $((($1 + $3) / 2)) $((($2 + $4) / 2))
    echo "$(date +%T) answered Wait" >> "$OUT/anr.txt"
    # Where the app's main thread stood when it stopped answering, for the first few (the image
    # is a debug build, so su reads the system's own record of it)
    if [ "$(grep -c answered "$OUT/anr.txt")" -le 8 ]; then
      f=$(adb shell su 0 sh -c "'ls -t /data/anr/ | head -n 1'" 2>/dev/null | tr -d '\r')
      [ -n "$f" ] && { echo "=== $(date +%T) $f"; adb shell su 0 cat "/data/anr/$f" 2>/dev/null | tr -d '\r' | awk 'NR<=4 || /^Subject/ {print} /^"main"/ {p=1} p {print; n++} n>50 {exit}'; } >> "$OUT/anr-traces.txt"
    fi
  done
}
CLOCK_OFF=1 anr_watch &
ANR_WATCH=$!
# (all of them: one server's shell left behind held the runner's own pipe, and the step hung for
# twelve minutes after its walk was done, run 877's b3)
trap 'kill $ANR_WATCH ${FAULTS_PID:-} $(jobs -p) 2>/dev/null' EXIT
. "$(dirname "$0")/os-faults.sh"
faults_follow

# --- Motion (the new Apple-style movement of the OS app), recorded at 1080p -----------------
# The same 960x540 dp layout as the SK3's 4K at a quarter of the pixels, so the emulator's
# software GPU keeps up and the clips show the motion rather than the emulator's lag.
adb shell wm density 320
adb shell settings put global animator_duration_scale 1
adb shell settings put global transition_animation_scale 1
adb shell settings put global window_animation_scale 1
adb shell am force-stop "$PKG"
sleep 2

if want a; then
# (Android never ends an app it takes to be under a debugger for being slow to take a key, as in part
# l: in runs 1040 and 1045 it ended Home in its first frames, and its own launcher stood in every shot)
adb shell am set-debug-app --persistent "$PKG" > /dev/null 2>&1 || true
# The app switcher: the newest card shrinks out of the whole screen, cards glide, Up throws one
# away, holding Up throws them all away (made-up apps: the preview never closes real ones)
# The Top Shelf: the Neon Tokyo tile in focus turns the picture behind Home into what you were
# watching (three well-known films stand in for a history here; the sea at its plain night: with New
# Year's fireworks on it Android ended the app over the emulator's slow drawing, run 1040)
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tide night --es shelf demo > /dev/null 2>&1
sleep 15
record top-shelf 40
shelf_base=$(adb logcat -d -s TopShelf:I | grep -c showing || true)
for k in DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT; do adb shell input keyevent $k; sleep 1.2; done
# Each shot waits for its title to stand still (the shelf turns every 7 s; round 38 caught
# Inception's logo half faded in and read it as grey)
shelf_wait() { local i; for i in $(seq 1 40); do adb logcat -d -s TopShelf:I | grep showing | tail -n +$((shelf_base + 1)) | grep -q "showing $1" && { sleep 1.5; return 0; }; sleep 0.5; done; echo "::warning::the Top Shelf never showed $1"; }
# (the emulator's software GL held Home's first frames past Android's limit and Android's own launcher
# stood in every shot, run 773: started once more then)
if ! adb shell dumpsys activity activities 2>/dev/null | grep -m1 "ResumedActivity" | grep -q NeonHomeActivity; then
  echo "Home is gone from the front: started again"
  adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tide night --es shelf demo > /dev/null 2>&1
  sleep 20
  for k in DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT; do adb shell input keyevent $k; sleep 1.2; done
fi
shelf_wait Interstellar
shot top-shelf
# The second title has only a poster: it stands beside the words over the home picture
shelf_wait "The Shawshank"
shot top-shelf-poster
shelf_wait Inception
shot top-shelf-inception
# What the Top Shelf made of each logo's right edge (the logos can't be fetched outside the CI)
adb logcat -d -s ShelfLogo:I | tail -12 || true
sleep 15
adb shell input keyevent DPAD_LEFT
sleep 3
record_end top-shelf

# The music shelf: YT Music in focus while it plays turns the picture into the song (a painted
# cover and a made-up song here); Spotify, which plays nothing, brings the home film back
adb shell am force-stop "$PKG"
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tide night --es shelf music > /dev/null 2>&1
sleep 15
record music-shelf 24
adb shell input keyevent DPAD_RIGHT
sleep 5
shot music-shelf
sleep 5
adb shell input keyevent DPAD_RIGHT
sleep 3
adb shell input keyevent DPAD_LEFT
sleep 5
record_end music-shelf

# Synthwave (one of the SK3's own films; Aurora is off the box since 2026-12-24) with the OS's
# default focus, Depth: the glass tips in from the side the focus came from and floats, the icon
# hovers over it and slides against the tilt
adb shell am force-stop "$PKG"
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es style synthwave > /dev/null 2>&1
sleep 15
record film-depth 26
for k in DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_LEFT; do adb shell input keyevent $k; sleep 1.6; done
sleep 3
shot film-depth
sleep 12
record_end film-depth

# Back from an app: Home settles from a touch closer into place
# (a full-screen app: TV Settings is a side panel, which leaves Home running behind it)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" > /dev/null 2>&1
sleep 6
record home-return 8
# Back out of the app, as on the remote (starting Home again would stack a second one)
adb shell input keyevent BACK
sleep 6
record_end home-return

# Pictures of the apps for their cards, taken by the overlay as on the box while each app is in
# front (the first a moment after it comes up, then every 15 s, so YouTube stays long enough to be
# past its splash); the overlay is off again before the switcher, as in the passes before
adb shell settings put secure enabled_accessibility_services "$PKG/com.lumera.app.overlay.NeonOverlayService"
adb shell settings put secure accessibility_enabled 1
sleep 3
for app in com.google.android.youtube.tv:22 com.android.vending:10 com.android.tv.settings:8; do
  adb shell monkey -p "${app%%:*}" -c android.intent.category.LEANBACK_LAUNCHER 1 > /dev/null 2>&1
  sleep "${app##*:}"
done
adb shell settings delete secure enabled_accessibility_services > /dev/null 2>&1
adb shell settings put secure accessibility_enabled 0 > /dev/null 2>&1
adb logcat -d -s SwitcherShots:* > "$OUT/switcher-shots.txt" 2>&1 || true

adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" > /dev/null 2>&1
sleep 6
# What the emulator has installed, so the switcher's stand-ins can be apps with icons of their own
adb shell pm list packages > "$OUT/packages.txt" 2>&1
record switcher 30
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es switcher "com.android.tv.settings,com.android.vending,com.google.android.youtube.tv,$PKG" > /dev/null 2>&1
sleep 3
quick DPAD_LEFT DPAD_LEFT DPAD_RIGHT
sleep 1.5
# A still of the cards at rest for the critic (a bare screencap: a UI dump would stall the clip)
adb exec-out screencap -p > "$OUT/switcher-still.png"
key DPAD_UP
sleep 1.5
hold_keys 19 1.4
sleep 2
record_end switcher
screen_has 'text="Close app"' && fail "holding Up did not close every app in the switcher"
key BACK; sleep 1

# Home over an app, as on the box: the app's last frame is Home's first, and zooms out of the
# screen; once, it steps back and melts into Home, twice, it settles into its card with Home round
# it. Neon Home answers the Home button here (the stock launcher off meanwhile, as the TV setup
# script does it), the overlay takes the frame as Home goes down. Slowed 4x, so the emulator's
# few frames a second still show the way the picture goes
resolve_home() { adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME 2>/dev/null | tr -d '\r' | tail -n 1; }
stock_home=$(resolve_home)
stock_pkg=${stock_home%%/*}
{
  echo "stock: $stock_home"
  adb shell am broadcast --include-stopped-packages -n "$PKG/com.lumera.app.launcher.NeonHomeSwitch" --es home neon 2>&1
  case "$stock_pkg" in ""|android|"$PKG") ;; *) adb shell pm disable-user --user 0 "$stock_pkg" 2>&1 ;; esac
  adb shell cmd package set-home-activity "$PKG/$PKG.NeonHome" 2>&1
  echo "home now: $(resolve_home)"
} > "$OUT/zoom-home.txt"
adb logcat -c
adb shell settings put secure enabled_accessibility_services "$PKG/com.lumera.app.overlay.NeonOverlayService"
adb shell settings put secure accessibility_enabled 1
for i in $(seq 1 30); do adb logcat -d -s NeonOverlay:I | grep -q Connected && break; sleep 1; done
sleep 2
# (no screensaver coming up over the app while it waits: the once shot caught the skyline dream)
adb shell settings put secure screensaver_enabled 0 > /dev/null 2>&1
adb shell monkey -p com.google.android.youtube.tv -c android.intent.category.LEANBACK_LAUNCHER 1 > /dev/null 2>&1
sleep 14
adb shell settings put global animator_duration_scale 4
record app-zoom 45
# Keys from adb never reach an accessibility filter: the overlay presses Home itself, the way the
# remote's press goes (the app's screen asked for first, then the system's Home)
adb shell am broadcast -a com.neontokyo.tv.OVERLAY --es show home > /dev/null 2>&1
sleep 0.9
adb exec-out screencap -p > "$OUT/zoom-once-a.png"
sleep 0.9
adb exec-out screencap -p > "$OUT/zoom-once-b.png"
sleep 6
adb exec-out screencap -p > "$OUT/zoom-once-home.png"
adb shell monkey -p com.google.android.youtube.tv -c android.intent.category.LEANBACK_LAUNCHER 1 > /dev/null 2>&1
sleep 10
adb shell am broadcast -a com.neontokyo.tv.OVERLAY --es show home:twice > /dev/null 2>&1
sleep 0.9
adb exec-out screencap -p > "$OUT/zoom-twice-a.png"
sleep 0.9
adb exec-out screencap -p > "$OUT/zoom-twice-b.png"
sleep 5
adb exec-out screencap -p > "$OUT/zoom-twice-card.png"
sleep 2
adb shell input keyevent BACK
sleep 4
record_end app-zoom
adb shell settings put global animator_duration_scale 1
# Home over an app opened from a Watch & listen tile (the fourth, Neon Tokyo: the second and
# third apps aren't installed on the emulator, so their tiles open nothing and Home was never
# covered, round 25): the focus lands back on that tile, not the first (the switcher just closed
# onto the first)
adb shell input keyevent DPAD_RIGHT; sleep 1.5
adb shell input keyevent DPAD_RIGHT; sleep 1.5
adb shell input keyevent DPAD_RIGHT; sleep 1.5
adb shell input keyevent DPAD_CENTER; sleep 12
adb shell am broadcast -a com.neontokyo.tv.OVERLAY --es show home > /dev/null 2>&1
sleep 7
adb exec-out screencap -p > "$OUT/zoom-back-tile.png"
adb logcat -d -s NeonHome:I | grep -E "focus back on|back to " > "$OUT/focus-back-why.txt" 2>&1 || true
adb logcat -d -s NeonHome:I | grep "focus back on" > "$OUT/focus-back.txt" || echo "::warning::Home over an app opened from a tile did not put the focus back on that tile (focus-back.txt)"
adb logcat -d -s AppLeave:* SwitcherShots:* NeonOverlay:* PlaneSurface:* NeonGlass:* > "$OUT/zoom-log.txt" 2>&1 || true
grep -q "Home zooms out of" "$OUT/zoom-log.txt" || fail "Home did not zoom out of the app it was pressed over (zoom-log.txt)"
grep -q "Home press two" "$OUT/zoom-log.txt" || echo "::warning::Home pressed twice did not count as two (zoom-log.txt): the switcher never opened"
adb shell settings delete secure enabled_accessibility_services > /dev/null 2>&1
adb shell settings put secure accessibility_enabled 0 > /dev/null 2>&1
{
  case "$stock_pkg" in ""|android|"$PKG") ;; *) adb shell pm enable --user 0 "$stock_pkg" 2>&1; adb shell cmd package set-home-activity "$stock_home" 2>&1 ;; esac
  adb shell am broadcast --include-stopped-packages -n "$PKG/com.lumera.app.launcher.NeonHomeSwitch" --es home off 2>&1
  echo "home after: $(resolve_home)"
} >> "$OUT/zoom-home.txt"

fi

if want b; then
# The film app: a profile first (first start), then posters in focus and a film opened
adb shell am start -n "$PKG/com.lumera.app.MainActivity" > /dev/null 2>&1
sleep 10
shot film-start
# (the box's own household is taken: nobody is asked who they are again)
adb logcat -d -s NeonProfiles:I | grep "takes a Home" | tail -n 2 > "$OUT/household.txt"
screen_has "Create First Profile\\|Create profile" && echo "::warning::the film app welcomed the household a second time"
if screen_has "Create First Profile\\|Create profile"; then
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
screen_has "watching?" && key DPAD_CENTER
wait_for "Continue\\|Popular\\|Trending\\|Top" 60 || fail "the film app never showed catalog rows"
sleep 8
shot film-home
# --- Film and series pages ---------------------------------------------------------------------
# A film's page, the rows under it, a series' page with its seasons and episodes, and the sources
# a held OK on Play opens. Opened the way Neon Home's Continue watching opens them (the profile
# made above is the first, id 1)
pages_up() { adb logcat -d -s HandoffOpen:I 2>/dev/null | grep -c "page up"; }
open_title() {
  UP0=$(pages_up)
  adb shell am start -n "$PKG/com.lumera.app.MainActivity" --ei nt_open_profile 1 \
    --es nt_open_type "$1" --es nt_open_id "$2" --es nt_open_name "'$3'" > /dev/null 2>&1
}
# The page itself, not its first look: Play and the words stand there from the card at once, the
# rows and the picture come with the answer ("page up" in the log)
page_ready() {
  local end=$((SECONDS + $1 * 3))
  while [ "$(pages_up)" -le "${UP0:-0}" ]; do [ "$SECONDS" -ge "$end" ] && return 1; sleep 0.7; done
  wait_for "Play\\|Resume\\|Look again" 10
}
# A made-up sources addon on the runner (its sources the test film, named as a service's are),
# so the page shows its best source under Play and a held Play the whole list. (Sizes in GiB as
# the services count them: "62.4 GB" in the text is 62.4 x 1024^3 bytes, as in videoSize)
mkdir -p /tmp/addon/stream/movie /tmp/addon/stream/series
python3 - /tmp/addon <<'PY'
import json, sys
out = sys.argv[1]
json.dump({"id": "neon.ci.sources", "version": "1.0.0", "name": "Neon CI Sources", "description": "Made-up sources for the OS test",
           "resources": ["stream"], "types": ["movie", "series"], "idPrefixes": ["tt"], "catalogs": []}, open(out + "/manifest.json", "w"))
url = "http://localhost:8090/Tokyo%20Nights.mp4"
rows = [("4K", "Dune Part Two 2024 2160p UHD Remux DV HDR10 HEVC TrueHD Atmos 7.1", 62.4),
        ("4K", "Dune Part Two 2024 2160p WEB-DL DV HDR DDP5.1 Atmos H.265 MULTi SDH", 18.1),
        ("1080p", "Dune Part Two 2024 1080p Remux AVC DTS-HD MA 7.1", 31.7),
        ("1080p", "Dune Part Two 2024 1080p WEB-DL DDP5.1 Atmos H.264 NORDiC", 7.9),
        ("720p", "Dune Part Two 2024 720p WEB-DL AAC2.0 H.264", 2.3)]
streams = [{"name": "Neon CI\n" + q, "title": "%s\n\U0001F4BE %.1f GB" % (t, gb), "url": url,
            "behaviorHints": {"filename": t.replace(" ", ".") + ".mkv", "videoSize": int(gb * 1024 ** 3)}} for q, t, gb in rows]
json.dump({"streams": streams}, open(out + "/stream/movie/tt15239678.json", "w"))
# (and the series' first season, so its page names the best source of the episode Play starts,
# as the film's does: the critic read the missing line as a gap of the series page)
eps = [("4K", "Shogun 2024 S01E%02d 2160p DSNP WEB-DL DV HDR10 DDP5.1 Atmos H.265", 9.6),
       ("1080p", "Shogun 2024 S01E%02d 1080p DSNP WEB-DL DDP5.1 Atmos H.264", 3.4),
       ("720p", "Shogun 2024 S01E%02d 720p DSNP WEB-DL DDP5.1 H.264", 1.2)]
for e in range(1, 11):
    rows_e = [{"name": "Neon CI\n" + q, "title": "%s\n\U0001F4BE %.1f GB" % (t % e, gb), "url": url,
               "behaviorHints": {"filename": (t % e).replace(" ", ".") + ".mkv", "videoSize": int(gb * 1024 ** 3)}} for q, t, gb in eps]
    json.dump({"streams": rows_e}, open(out + "/stream/series/tt2788316:1:%d.json" % e, "w"))
PY
if [ -f "film/Tokyo Nights.mp4" ]; then
  # A file server that answers byte ranges, so the player can seek in the film as from any server
  cat > /tmp/rangeserve.py <<'PY'
import http.server, os, re, sys
class H(http.server.SimpleHTTPRequestHandler):
    def send_head(self):
        path = self.translate_path(self.path)
        rng = self.headers.get("Range")
        if not rng or not os.path.isfile(path):
            return super().send_head()
        size = os.path.getsize(path)
        m = re.match(r"bytes=(\d*)-(\d*)", rng)
        start = int(m.group(1) or 0); end = int(m.group(2)) if m.group(2) else size - 1
        end = min(end, size - 1)
        f = open(path, "rb"); f.seek(start)
        self.send_response(206)
        self.send_header("Content-Type", self.guess_type(path))
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Content-Range", "bytes %d-%d/%d" % (start, end, size))
        self.send_header("Content-Length", str(end - start + 1))
        self.end_headers()
        self.left = end - start + 1
        return f
    def copyfile(self, src, dst):
        left = getattr(self, "left", None)
        if left is None: return super().copyfile(src, dst)
        while left > 0:
            b = src.read(min(65536, left))
            if not b: break
            try: dst.write(b)
            except (BrokenPipeError, ConnectionResetError): break
            left -= len(b)
os.chdir(sys.argv[1])
http.server.ThreadingHTTPServer(("127.0.0.1", 8090), H).serve_forever()
PY
  python3 /tmp/rangeserve.py film > /dev/null 2>&1 & SRV=$!
  adb reverse tcp:8090 tcp:8090 > /dev/null
  # (the player's shots: plain screencaps, in the clip's own pace)
  pshot() { step=$((step + 1)); adb exec-out screencap -p > "$OUT/$(printf "%02d-%s" "$step" "$1").png"; echo "step $1"; }
fi
(cd /tmp/addon && python3 -m http.server 8092 --bind 127.0.0.1) > /dev/null 2>&1 & ADDON=$!
adb reverse tcp:8092 tcp:8092 > /dev/null
sleep 1
adb logcat -c
adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_addon "http://localhost:8092/manifest.json" > /dev/null 2>&1
for i in $(seq 1 15); do adb logcat -d -s NeonTokyoCI:I | grep -q "addon " && break; sleep 1; done
adb logcat -d -s NeonTokyoCI:I | grep "addon " | tail -n 1 > "$OUT/addon-log.txt"
grep -q "addon installed" "$OUT/addon-log.txt" || echo "::warning::the made-up sources addon never installed"
# Live TV as a guide: made-up channels and programmes around now, served from the runner
iptv_make() {
mkdir -p /tmp/iptv
python3 - /tmp/iptv <<'PY'
import sys, time, random
out = sys.argv[1]
random.seed(7)
chans = [("neon1", "Neon One", "Entertainment"), ("tokyo", "Tokyo Nights", "Entertainment"), ("sport", "Nordic Sport", "Sport"),
         ("hockey", "Hockey Live", "Sport"), ("cinema", "Cinema Blue", "Film"), ("kids", "Kids Wave", "Kids"),
         ("news", "News 24", "News"), ("docs", "Deep Docs", "Documentary"), ("music", "Music Neon", "Music"), ("retro", "Retro TV", "Entertainment")]
shows = {"neon1": ["Night Kitchen", "City Lights Quiz", "The Late Desk", "Neon Stories"], "tokyo": ["Shibuya After Dark", "Ramen Roads", "Tokyo Drift Talk", "Midnight Trains"],
         "sport": ["Football Tonight", "Studio: Matchday", "Ski Jumping World Cup", "Sport News"], "hockey": ["SHL: Luleå – Frölunda", "SHL Studio", "Hockey Highlights", "Overtime"],
         "cinema": ["Blue Harbour", "The Long Winter", "Paper Moons", "Silent Coast"], "kids": ["Wave Pals", "Robot Garden", "Tiny Explorers", "Story Time"],
         "news": ["News at Eight", "World Today", "Weather", "Night News"], "docs": ["Ocean Deep", "Northern Lights", "Machines of Tokyo", "Wild Sweden"],
         "music": ["City Pop Hour", "Synthwave Live", "Charts", "Night Drive Mix"], "retro": ["Retro Sitcom", "Arcade Legends", "80s Video Hits", "Classic Cartoons"]}
with open(out + "/demo.m3u", "w") as f:
    f.write("#EXTM3U\n")
    # (the hockey channel keeps three days of its past, as a provider with catch-up does: its
    # archive address is the same test stream, the times in its query)
    extra = {"hockey": ' catchup="default" catchup-days="3" catchup-source="http://localhost:8091/hockey.ts?utc={utc}&lutc={lutc}"'}
    for n, (cid, name, group) in enumerate(chans, 1):
        f.write('#EXTINF:-1 tvg-id="%s" tvg-name="%s" tvg-chno="%d" group-title="%s"%s,%s\nhttp://localhost:8091/%s.ts\n' % (cid, name, n, group, extra.get(cid, ""), name, cid))
now = int(time.time())
def t(s): return time.strftime("%Y%m%d%H%M%S +0000", time.gmtime(s))
with open(out + "/guide.xml", "w") as f:
    f.write('<?xml version="1.0" encoding="UTF-8"?>\n<tv>\n')
    for cid, name, _ in chans:
        f.write('<channel id="%s"><display-name>%s</display-name></channel>\n' % (cid, name))
    for cid, _, _ in chans:
        at = now - random.choice([10, 25, 40, 55]) * 60
        if cid == "hockey":
            # (what it showed before, which its archive keeps: "Earlier on Hockey Live")
            for back, title in ((100, "Morning Skate"), (50, "SHL Classics")):
                f.write('<programme start="%s" stop="%s" channel="%s"><title>%s</title><desc>A made-up programme for the Neon Tokyo OS guide test.</desc></programme>\n' % (t(at - back * 60), t(at - (back - 50) * 60), cid, title))
        i = 0
        while at < now + 5 * 3600:
            length = random.choice([30, 45, 60, 60, 90, 120]) * 60
            # (the hockey match is on for the whole Live TV walk, its score on the banner: a
            # short draw ended it before the walk began, run 652; the draw itself still made, so
            # no other channel's times move)
            if cid == "hockey" and i == 0: length = max(length, now - at + 40 * 60)
            title = shows[cid][i % len(shows[cid])].replace("&", "&amp;")
            # (what comes next on Cinema Blue is a film of the catalog, so the channel menu offers
            # its page, "About the film · Dune: Part Two"; the title alone, no time moves)
            if cid == "cinema" and i == 1: title = "Dune: Part Two"
            f.write('<programme start="%s" stop="%s" channel="%s"><title>%s</title><desc>A made-up programme for the Neon Tokyo OS guide test.</desc></programme>\n' % (t(at), t(at + length), cid, title))
            at += length; i += 1
        if cid == "hockey":
            # (each of its shows once more after that, as a channel repeats them: whatever is on
            # when the walk opens its menu airs again, for "Also on"; no random draw, so the other
            # channels' times stay as they were)
            for title in shows[cid]:
                f.write('<programme start="%s" stop="%s" channel="%s"><title>%s</title><desc>A made-up programme for the Neon Tokyo OS guide test.</desc></programme>\n' % (t(at), t(at + 1800), cid, title.replace("&", "&amp;")))
                at += 1800
        if cid == "cinema":
            # (a film of the catalog later on, so its title page says "On TV ... · Cinema Blue";
            # after the drawn hours, so no other channel's times move)
            f.write('<programme start="%s" stop="%s" channel="%s"><title>Dune: Part Two</title><desc>A made-up airing for the Neon Tokyo OS guide test.</desc></programme>\n' % (t(at), t(at + 166 * 60), cid))
    f.write("</tv>\n")
PY
# A channel that really plays: a minute and a half of the test film as a transport stream
if command -v ffmpeg > /dev/null && [ -f "film/Tokyo Nights.mp4" ]; then
  for c in hockey sport; do
    ffmpeg -hide_banner -loglevel error -y -i "film/Tokyo Nights.mp4" -t 90 -c copy -bsf:v h264_mp4toannexb -f mpegts "/tmp/iptv/$c.ts" || true
  done
fi
}
iptv_up() {
(cd /tmp/iptv && python3 -m http.server 8091 --bind 127.0.0.1) > /dev/null 2>&1 & IPTV=$!
adb reverse tcp:8091 tcp:8091 > /dev/null
sleep 1
adb logcat -c
adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_iptv "http://localhost:8091/demo.m3u" --es nt_epg "http://localhost:8091/guide.xml" --ei nt_remind_lead 240 --es nt_score "'Lulea 2-1 Frolunda'" > /dev/null 2>&1
sleep 14
}

if piece b1; then
adb shell dumpsys gfxinfo "$PKG" reset > /dev/null 2>&1
record film-focus 30
# Down to the first poster row, a calm walk along it (each poster tips in from the side the
# focus came from), then one film opened and closed again
key DPAD_DOWN DPAD_DOWN
sleep 1.2
for k in DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_LEFT; do adb shell input keyevent $k; sleep 1.1; done
sleep 1.5
key DPAD_CENTER
sleep 5
key BACK
sleep 2.5
record_end film-focus
adb shell dumpsys gfxinfo "$PKG" > "$OUT/gfx-film-motion.txt"
shot film-after
# (a title opened twelve times slower than it is, five looks at the way: the poster's colours open out
# over the screen, the poster flies, the page stands; bare caps, one every half second or so)
sleep 1; adb shell settings put global animator_duration_scale 12; sleep 0.5
adb shell input keyevent DPAD_CENTER; slow_caps slow-open
adb shell settings put global animator_duration_scale 0; sleep 3
key BACK; sleep 2.5
# (what the logo reader made of each title logo: round 40 still saw The Odyssey slate)
adb logcat -d -s TitleLogo:I | tail -n 40 > "$OUT/title-logo.txt" 2>&1 || true
adb shell input keyevent DPAD_RIGHT; sleep 0.18
adb exec-out screencap -p > "$OUT/film-tilt.png"
# OK held on a poster: its menu (Play, its page, My list, Mark as watched), then Back
sleep 1.5
hold_keys 23 1.4; sleep 1.5
shot film-title-menu
adb logcat -d -s TitleMenu:I | tail -n 4 > "$OUT/title-menu-log.txt"
grep -q "open" "$OUT/title-menu-log.txt" || echo "::warning::OK held on a film home title opened no menu"
key BACK; sleep 1.5
# The film app's looks (box-wide, from the theme picker's Films tab): the same page in each, a poster
# in focus glowing in the look's colour; then back to Deep Blue
sleep 2
for look in glass_midnight glass_ice glass_aurora glass_ember glass_sakura glass_ultraviolet glass_neon_night; do
  adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_filmlook "$look" > /dev/null 2>&1
  sleep 4
  shot "film-look-${look#glass_}"
done
adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_filmlook deep_blue > /dev/null 2>&1
sleep 3
# Home's "Coming soon" (films not out yet, each with its day): walked down to, a bare cap of the
# row with a film in focus (its place depends on the profile's own rows), then that film's page
# with "Remind me" in Play's place, pressed once ("Reminder set") and once more to take it back
adb logcat -d -s NeonComing:I | tail -n 4 > "$OUT/coming-log.txt" 2>&1 || true
if grep -q "row: \([6-9]\|1[0-9]\) films" "$OUT/coming-log.txt"; then
  for i in $(seq 1 14); do
    adb shell input keyevent DPAD_DOWN; sleep 1.6
    # (a second try when none came: a dump that found no idle screen left nothing new, the walk
    # read on past the row and missed it, run 640)
    ui_dump /sdcard/ui.xml >/dev/null 2>&1
    adb shell test -s /sdcard/ui.xml || { sleep 1.5; ui_dump /sdcard/ui.xml >/dev/null 2>&1; }
    if adb shell cat /sdcard/ui.xml 2>/dev/null | grep -q 'text="\(Out\|In cinemas\) \(tomorrow\|on \|[0-9]\)'; then
      sleep 2; adb exec-out screencap -p > "$OUT/home-coming-soon.png"
      key DPAD_CENTER
      if wait_for "Remind me" 20; then
        sleep 2.5; adb exec-out screencap -p > "$OUT/page-film-coming.png"
        key DPAD_CENTER; sleep 1.5
        adb exec-out screencap -p > "$OUT/page-film-coming-on.png"
        key DPAD_CENTER; sleep 0.8
        adb logcat -d -s NeonComing:I | grep "notify\|forget" | tail -n 2 >> "$OUT/coming-log.txt"
      else
        adb exec-out screencap -p > "$OUT/page-film-coming.png"
        echo "::warning::a Coming soon film's page showed no Remind me"
      fi
      key BACK; sleep 2
      break
    fi
  done
  [ -f "$OUT/home-coming-soon.png" ] || { echo "::warning::walked down the film home and never reached Coming soon"; adb exec-out screencap -p > "$OUT/home-coming-miss.png"; adb shell cat /sdcard/ui.xml > "$OUT/home-coming-miss.xml" 2>/dev/null; }
else echo "::warning::no Coming soon row was built (see coming-log.txt)"; fi

open_title movie tt15239678 "Dune: Part Two"
page_ready 30 || echo "::warning::the film's page never showed its Play button"
sleep 6
shot page-film
# (the box: at rest on Play the trailer comes in silent behind the buttons; a bare screencap)
for i in $(seq 1 12); do adb logcat -d -s NeonFilm:I | grep -q "hero trailer" && break; sleep 1; done
sleep 1.6
adb exec-out screencap -p > "$OUT/page-film-motion.png"
adb logcat -d -s NeonFilm:I | grep "hero trailer" | tail -n 2 > "$OUT/hero-motion-log.txt"
# Up from Play: the story's "More" in focus (a soft plate behind it); OK opens the whole story on
# glass, Back closes it, Down is Play again (bare screencaps for the critic, not numbered shots)
key DPAD_UP; sleep 1.2
if adb logcat -d -s NeonMore:I | grep -q "focus Dune"; then
  adb exec-out screencap -p > "$OUT/page-film-story-focus.png"
  key DPAD_CENTER; sleep 1.6
  adb exec-out screencap -p > "$OUT/page-film-story.png"
  key BACK; sleep 1.2
  key DPAD_DOWN; sleep 1.5
else
  echo "::warning::Up from Play found no More at the end of the film's story"
fi
adb logcat -d -s NeonMore:I | tail -n 4 > "$OUT/story-more-log.txt"
key DPAD_DOWN; sleep 2.5
shot page-film-cast
# OK on the second face (the first billed actor, past the director) opens their page: photo,
# story and what they are known for; Back comes to the face again
key DPAD_RIGHT; sleep 1
key DPAD_CENTER; sleep 6
shot page-person
# Up from the posters: the end of their story, "More"; OK the whole of it, Back closes it
key DPAD_UP; sleep 1.2
if adb logcat -d -s NeonMore:I | grep -v "Dune" | grep -q "focus "; then
  key DPAD_CENTER; sleep 1.6
  adb exec-out screencap -p > "$OUT/page-person-story.png"
  key BACK; sleep 1.2
else
  echo "::warning::Up on a person's page found no More at the end of their story"
fi
adb logcat -d -s NeonMore:I | tail -n 4 >> "$OUT/story-more-log.txt"
key BACK; sleep 3
key DPAD_DOWN DPAD_DOWN; sleep 2.5
shot page-film-more
# On to the foot of the page: the trailers and extras, the rows, the Information
key DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN; sleep 2.5
shot page-film-info
# The page again from its top (Back, then opened anew) for the sources
key BACK; sleep 2
open_title movie tt15239678 "Dune: Part Two"
page_ready 30 || echo "::warning::the film's page never came back"
sleep 4
# Right along the buttons to Rate, OK: the "How was it?" menu (a bare screencap; Back closes it
# with nothing rated), then Left as many times back to Play
moved=0
for i in 1 2 3 4 5 6; do
  key DPAD_RIGHT; sleep 0.7; moved=$i
  adb logcat -d -s NeonRatings:I | grep -q "rate button in focus" && break
done
if adb logcat -d -s NeonRatings:I | grep -q "rate button in focus"; then
  key DPAD_CENTER; sleep 1.4
  adb exec-out screencap -p > "$OUT/page-film-rate.png"
  key BACK; sleep 1
else
  echo "::warning::no Rate button along the film page's buttons"
fi
adb logcat -d -s NeonRatings:I | tail -n 3 > "$OUT/rate-log.txt"
for i in $(seq 1 "$moved"); do key DPAD_LEFT; sleep 0.5; done
sleep 1
# Held OK on Play: every source to choose from (the made-up addon's five)
hold_keys 23 1.4; sleep 6
shot page-film-sources
key BACK; sleep 1.5
# OK on Play and out of the film again, twice: the lights go down before it (NeonMotion's veil)
# and must be off when the page comes back, and the page must answer the remote. 2026-12-30 the
# Google TV app's page came back black after every film until a force stop (the veil's effect
# cancelled itself before it lifted). Only at a real animation speed: at 0, as the emulator runs,
# the lift was done in the one frame it had, so no walk before this one ever saw it
focus_at() { ui_dump /sdcard/ui.xml > /dev/null 2>&1; adb shell cat /sdcard/ui.xml 2>/dev/null | tr '>' '\n' | grep 'focused="true"' | grep -o 'bounds="[^"]*"' | tail -n 1; }
light_of() { python3 - "$1" <<'PY'
import struct, sys
b = open(sys.argv[1], "rb").read()
w, h = struct.unpack("<II", b[:8])
px = b[len(b) - w * h * 4:]
t = n = 0
for i in range(0, len(px) - 3, 4 * 97):
    t += (px[i] * 299 + px[i + 1] * 587 + px[i + 2] * 114) // 1000; n += 1
print(t // max(n, 1))
PY
}
: > "$OUT/after-film-log.txt"
adb shell settings put global animator_duration_scale 1
for n in 1 2; do
  adb logcat -c
  # (round 1 also says that the sources closed back onto Play: faf344f1's run opened the story)
  key DPAD_CENTER
  for _ in $(seq 1 30); do adb logcat -d -s NeonStart:I | grep -q "done" && break; sleep 1; done
  sleep 5
  adb exec-out screencap -p > "$OUT/film-from-page-$n.png"
  adb logcat -d -s NeonStart:I | grep -q "done" || fail "OK on Play did not start the film from its page (round $n)"
  # (the picture itself: run 39 walked in and out on "This source didn't play", mean light 2)
  adb exec-out screencap > /tmp/film.raw
  [ "$(light_of /tmp/film.raw)" -ge 20 ] || fail "the film opened from its page shows no picture (round $n)"
  # (Back puts the film's controls away first when they are up)
  back=""
  for b in 1 2 3; do
    key BACK; sleep 2
    # (some seconds for the page to come: a look is quick now, and the next Back left the page itself, run 877)
    for _ in 1 2 3 4 5 6; do screen_has "Play\\|Resume" && ! adb shell cat /sdcard/ui.xml | grep -q 'content-desc="Pause"' && { back=1; break; }; sleep 1; done
    [ -n "$back" ] && break
    missed "Back $b from the film (round $n)"
  done
  [ -n "$back" ] || echo "::warning::Back from the film never came to its page (round $n)"
  sleep 1
  adb exec-out screencap > /tmp/after-film.raw
  adb exec-out screencap -p > "$OUT/page-after-film-$n.png"
  light=$(light_of /tmp/after-film.raw)
  at=$(focus_at); key DPAD_RIGHT; sleep 1; to=$(focus_at); key DPAD_LEFT; sleep 1
  down=$(adb logcat -d -s NeonMotion:I | grep -c "lights out"); up=$(adb logcat -d -s NeonMotion:I | grep -c "lights up")
  echo "round $n: page after the film mean light $light of 255, lights out $down, up again $up, focus $at -> $to" | tee -a "$OUT/after-film-log.txt"
  # (the player begins at the press, under the signs going out, and its screen takes it over)
  adb logcat -d -s NeonMotion:I | grep "film" | cut -d: -f4- | sed "s/^/round $n:/" | tee -a "$OUT/after-film-log.txt"
  adb logcat -d -s NeonMotion:I | grep -q "film ahead: its screen came" || fail "the film was not begun at the press on Play (round $n)"
  [ "${light:-0}" -ge 6 ] || fail "the film's page came back black after the film (round $n, mean light $light of 255): the lights-out veil stayed down"
  [ "$down" -eq "$up" ] || fail "the lights went down $down time(s) before the film and came up $up (round $n)"
  { [ -n "$to" ] && [ "$at" != "$to" ]; } || fail "the film's page did not answer the remote after the film (round $n, focus ${at:-nowhere} -> ${to:-nowhere})"
done
# (Play and then Back while the lights go down: the page stands, and no film opens over it)
adb shell settings put global animator_duration_scale 30; sleep 0.5; adb logcat -c
adb shell input keyevent DPAD_CENTER; sleep 0.8; adb shell input keyevent BACK; sleep 1
adb shell settings put global animator_duration_scale 0; sleep 5
if adb logcat -d -s NeonMotion:I | grep -q "called off"; then
  adb logcat -d -s NeonMotion:I | grep -q "film ahead: its screen came" && fail "Back while the lights went down, and the film opened all the same"
  screen_has "Play\\|Resume" || fail "Back while the lights went down left the film's page"
else echo "::warning::Back came too late for the lights going down: not tried (motion b1)"; for b in 1 2 3; do key BACK; sleep 2.5; screen_has "Play\\|Resume" && break; done; fi
# (how long the main thread was held as each film was let go)
adb logcat -d -s NeonMotion:I | grep "film: let go" | cut -d: -f4- | tee -a "$OUT/after-film-log.txt"
late=$(adb logcat -d -s NeonMotion:I | sed -n 's/.*film: let go in \([0-9]*\) ms.*/\1/p' | sort -n | tail -n 1)
[ "${late:-0}" -le 40 ] || echo "::warning::Leaving a film held the main thread for $late ms"
# (the way in once more, thirty times slower: the page's lights going out one by one)
adb shell settings put global animator_duration_scale 30; sleep 0.5; adb logcat -c
adb shell input keyevent DPAD_CENTER; slow_caps slow-play 8
adb shell settings put global animator_duration_scale 0
for _ in $(seq 1 40); do adb logcat -d -s NeonStart:I | grep -q "done" && break; sleep 1; done
sleep 3
for b in 1 2 3; do
  key BACK; sleep 2.5
  screen_has "Play\\|Resume" && ! adb shell cat /sdcard/ui.xml | grep -q 'content-desc="Pause"' && break
done
key BACK; sleep 2
open_title series tt2788316 "Shogun"
page_ready 30 || echo "::warning::the series' page never showed its Play button"
sleep 6
shot page-series
kill "$ADDON" 2> /dev/null
adb reverse --remove tcp:8092 > /dev/null 2>&1
key DPAD_DOWN; sleep 2.5
shot page-series-episodes
key DPAD_RIGHT DPAD_RIGHT; sleep 2
shot page-series-episode-focus
# Below the episodes: the cast and the rest of the page (the OS has no Episodes side panel
# where the page shows them itself)
key DPAD_DOWN; sleep 2.5
shot page-series-below
# One of its networks, under the cast: its page, lit by its own titles (bare caps), and back
key DPAD_DOWN; sleep 1.2; key DPAD_CENTER; sleep 8
adb exec-out screencap -p > "$OUT/page-studio.png"
key DPAD_DOWN DPAD_RIGHT DPAD_RIGHT; sleep 2.5
adb exec-out screencap -p > "$OUT/page-studio-next.png"
key BACK; sleep 3
key DPAD_UP; sleep 1.5
# Up to the episodes again, OK held on one: its menu (a source, watched, watched up to here);
# Back closes it only when it came up, so the Back after it still leaves the page
key DPAD_UP; sleep 2.5
hold_keys 23 1.4; sleep 2
adb logcat -d -s NeonFilm:* | grep "episode menu" | tail -n 2 > "$OUT/episode-menu-log.txt"
if [ -s "$OUT/episode-menu-log.txt" ]; then
  screen_has 'Mark as' >> "$OUT/episode-menu-log.txt" 2>&1 && echo "menu shows Mark as" >> "$OUT/episode-menu-log.txt"
  # "Hide stories of episodes ahead" (tapped by its words): the unseen episodes after the first
  # show a soft still and no story (a bare cap, logged), then shown again for the passes after
  # (its later lines sit below the card's foot: brought up with Down until on the screen; looked
  # for again after a wait, as a slow runner's dump of the menu can come back empty)
  if tap_seek "Hide stories" || { sleep 2; tap_text "Hide stories"; }; then
    sleep 3
    adb exec-out screencap -p > "$OUT/page-series-spoilers.png"
    hold_keys 23 1.4; sleep 2
    tap_seek "Show stories" || key BACK
    sleep 1.5
    adb logcat -d -s NeonFilm:* | grep "spoilers" | tail -n 2 >> "$OUT/episode-menu-log.txt"
    grep -q "spoilers hidden" "$OUT/episode-menu-log.txt" || echo "::warning::Hide stories of episodes ahead never took"
    # "Story so far" (critic film round 29): three on along the row, OK held, the menu's line;
    # the sheet tells the episodes before it (a bare cap, logged), Back closes it
    for k in 1 2 3; do adb shell input keyevent DPAD_RIGHT; sleep 0.6; done
    sleep 1
    hold_keys 23 1.4; sleep 2
    if tap_seek "Story so far"; then
      sleep 2.5
      adb exec-out screencap -p > "$OUT/page-series-story.png"
      adb logcat -d -s NeonFilm:* | grep "story so far" | tail -n 1 >> "$OUT/episode-menu-log.txt"
      grep -q "story so far" "$OUT/episode-menu-log.txt" || echo "::warning::Story so far did not open"
      key BACK; sleep 1.5
    else
      echo "::warning::the episode menu had no Story so far"
      key BACK; sleep 1.5
    fi
  else
    echo "::warning::the episode menu had no Hide stories of episodes ahead"
    key BACK; sleep 1.5
  fi
else
  echo "::warning::OK held on an episode did not open its menu (episode-menu-log.txt)"
fi
key BACK; sleep 2

# Search as the OS lays it out: a compact grid of keys, the best match wide, one grid of results,
# then the letters taken away again for what to watch
adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_search dune > /dev/null 2>&1
sleep 9
shot search-results
key DPAD_RIGHT; sleep 1
# (no shot of the keys alone: search-results shows them, and part b keeps to 50 shots so its
# numbers end at 70, where part c's begin)
# Right along the top row of keys and out onto the best match
for k in 1 2 3 4 5; do adb shell input keyevent DPAD_RIGHT; sleep 0.5; done
sleep 2
shot search-top-hit
key DPAD_LEFT; sleep 1
for i in 1 2 3 4; do adb shell input keyevent DEL; sleep 0.4; done
sleep 7
shot search-discover
# (the evening's own wishes over it: one of them searched for; two bare caps, logged)
key DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT; key DPAD_UP; sleep 0.5
if focus_seek "The " DPAD_RIGHT 4 || focus_seek "Need a laugh" DPAD_LEFT 4; then
  adb exec-out screencap -p > "$OUT/search-tonight.png"
  key DPAD_CENTER; sleep 5
  adb exec-out screencap -p > "$OUT/search-tonight-found.png"
  adb logcat -d -s OsSearch:I | grep -E "tonight|wish " | tail -n 4 > "$OUT/search-tonight.txt"
else
  echo "::warning::the search never offered the evening's wishes"
fi
# (afresh, the field empty and the keys with the focus)
adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_search dune > /dev/null 2>&1; sleep 6
for i in 1 2 3 4; do adb shell input keyevent DEL; sleep 0.4; done
# A person: a line of the people whose name fits (face, name, what they're known for) over the
# titles; OK opens their page. (No shot of the "nothing found" note any more: part b ends at 70)
for k in z e n d a y a; do adb shell input text "$k"; sleep 0.4; done
sleep 6
shot search-person
adb logcat -d -s OsSearch:I | grep -E "people:|known for " | tail -n 3 > "$OUT/search-people.txt"
[ -s "$OUT/search-people.txt" ] || echo "::warning::the search found no people for zendaya"
grep -q "known for " "$OUT/search-people.txt" || echo "::warning::the person first in the search got no Known for row"
for i in 1 2 3 4 5 6 7; do adb shell input keyevent DEL; sleep 0.3; done
# The apps on the box are found too, on one line over the titles
for k in y o u; do adb shell input text "$k"; sleep 0.4; done
sleep 5
# (no shot: the apps' line is logged; part b keeps to 50 shots, ending at 70)
adb logcat -d -s OsSearch:I | grep "apps:" | tail -n 3 > "$OUT/search-apps.txt"
for i in 1 2 3; do adb shell input keyevent DEL; sleep 0.3; done
# A search said as a wish, as the mic key takes one: the best known titles that fit, under a head
# saying what was understood ("Comedy · 1990s · Under 2 h · Films"); a bare cap
adb shell input text "funny%s90s%sfilms%sunder%stwo%shours"; sleep 8
adb exec-out screencap -p > "$OUT/search-wish.png"
adb logcat -d -s OsSearch:I | grep "wish " | tail -n 2 > "$OUT/search-wish.txt"
grep -q "titles" "$OUT/search-wish.txt" || echo "::warning::a search said as a wish found nothing"
# What was understood stands as chips; OK on one searches again without it: "1990s"
# goes, the field keeps the words as said; a bare cap
# (with the remote, as a viewer does: Right into the titles, Up to the chips, along them to
# "1990s", OK. A tap put the box in touch mode, where nothing holds the focus, so the shot showed
# no chip in focus and no hint, critic film round 25)
# (Right from the keyboard's top row lands on the chips themselves, which stand level with it:
# seven Rights went along them and Up then left the page, so first to "Comedy", then on)
wish_chips=no
if focus_seek "Comedy" DPAD_RIGHT 6; then wish_chips=yes
else key DPAD_UP; focus_seek "Comedy" DPAD_LEFT 6 && wish_chips=yes; fi
if [ "$wish_chips" = yes ] && focus_seek "1990s" DPAD_RIGHT 3; then
  key DPAD_CENTER
  sleep 7
  adb exec-out screencap -p > "$OUT/search-wish-less.png"
  adb logcat -d -s OsSearch:I | grep "wish " | tail -n 3 >> "$OUT/search-wish.txt"
  grep -q "wish without 1990s" "$OUT/search-wish.txt" || echo "::warning::OK on the wish's 1990s chip never left it out"
else
  echo "::warning::the wish head had no 1990s chip"
fi
# (the field emptied whole, in one adb call: 32 DELs one call each lost some and left "funny 9",
# which the search from Home then opened with, critic film round 51)
adb shell input keyevent $(printf 'DEL %.0s' $(seq 1 48)); sleep 1
key BACK; sleep 1
# The remote's search key on Home opens this same search (the OS's own, not Google's)
# (Home's first start in this part, in the film app's process: its first frame waited for (-W),
# then its main thread making a dump of its screen before the key. Runs 502, 507 and 544 pressed
# it 5 s after a bare start, while Home's first composition and shaders still held main on the
# software chip: Home's ANR, and a later key took the dialog's Close. Run 729 waited on a dumpsys
# gfxinfo, which this API 30 image answers on a binder thread, never asking main (the speed
# critic, round 12): `dumpsys activity top` is made by the activity's main thread, and Android
# gives up on it after 5 s, so a dump that came back whole means main was free)
adb shell am start -W -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" > "$OUT/search-home-start.txt" 2>&1
hs0=$(date +%s); main_ok=no
for _ in $(seq 1 12); do
  timeout 30 adb shell dumpsys activity top 2>/dev/null | tr -d '\r' | grep -q "View Hierarchy" && { main_ok=yes; break; }
  sleep 1
done
echo "Home's main made a dump of its screen ($main_ok) $(( $(date +%s) - hs0 )) s after its first frame" >> "$OUT/search-home-start.txt"
# (and its RenderThread done with Home's first frames: run 738's main was free, then waited over 5 s
# in the film app's onStop for a RenderThread still waiting on the software chip, and the key found
# no one. The thread's own processor time read 2 s apart, under a fifth of it used: at rest, 40 s at
# most)
rt_ticks() { adb shell "for t in /proc/$1/task/*; do [ \"\$(cat \$t/comm 2>/dev/null)\" = RenderThread ] && cut -d' ' -f14,15 \$t/stat; done" 2>/dev/null | tr -d '\r' | awk '{s += $1 + $2} END {print s + 0}'; }
hp=$(adb shell pidof "$PKG" 2>/dev/null | tr -d '\r' | awk '{print $1}')
rt0=$(rt_ticks "${hp:-0}"); rt_ok=no
for _ in $(seq 1 20); do
  sleep 2
  rt1=$(rt_ticks "${hp:-0}")
  [ $((rt1 - rt0)) -lt 40 ] && { rt_ok=yes; break; }
  rt0=$rt1
done
echo "its RenderThread at rest ($rt_ok, ${rt1:-?} ticks) $(( $(date +%s) - hs0 )) s after its first frame" >> "$OUT/search-home-start.txt"
sleep 1
sp0=$(adb shell pidof "$PKG" 2>/dev/null | tr -d '\r' | awk '{print $1}')
adb shell input keyevent SEARCH
sleep 7
shot search-from-home
adb logcat -d -s NeonHome:I | grep "search: OS search" | tail -n 2 > "$OUT/search-home.txt"
[ -s "$OUT/search-home.txt" ] || echo "::warning::the search key on Home never opened the OS search"
# (runs 502 and 507: the OS app's process was gone 7 s after the search key, the TV's own home in
# the shot, and every Live TV step after it began on Who's watching?, with no crash left to read
# once the guide's step cleared the log: what was in front, and why the process ended, kept here)
sp1=$(adb shell pidof "$PKG" 2>/dev/null | tr -d '\r' | awk '{print $1}')
{
  echo "pid before the search key: ${sp0:--}, after: ${sp1:--}"
  adb shell dumpsys activity activities 2>/dev/null | tr -d '\r' | grep -E "mResumedActivity|topResumedActivity" | head -n 2
} >> "$OUT/search-home.txt"
if [ "${sp0:-}" != "${sp1:-}" ]; then
  {
    echo "--- the system's word on the process"
    adb shell dumpsys activity exit-info "$PKG" 2>/dev/null | tr -d '\r' | grep -E "timestamp=|reason=|description=|status=" | head -n 8
    adb logcat -d -b events 2>/dev/null | grep -E "am_proc_died|am_kill|am_crash|am_anr|am_low_memory" | grep -i "neontokyo" | tail -n 6
    echo "--- crash buffer"
    adb logcat -d -b crash 2>/dev/null | grep -v "^-" | tail -n 60
    # (run 544: an ANR of Home 5 s after its start over the search ("Waited 5003ms for
    # KeyEvent"), and a later key took the dialog's Close: where Home's main thread and its
    # RenderThread stood, from the system's record of it)
    # (quoted twice, as anr_watch's: adb joins its words, and run 729's single quotes left the
    # device's sh -c only "ls", which listed / and found no record)
    rec=$(adb shell su 0 sh -c "'ls -t /data/anr 2>/dev/null | head -n 1'" 2>/dev/null | tr -d '\r')
    if [ -n "$rec" ]; then
      echo "--- $rec: main and RenderThread"
      adb shell su 0 cat "/data/anr/$rec" 2>/dev/null | tr -d '\r' \
        | awk '/^"main"|^"RenderThread"|^"NeonGlass"/{n=40} n>0{print; n--}' | head -n 130
    fi
    echo "--- the app's own journal (its freezes)"
    { adb shell cat "/sdcard/Android/data/$PKG/files/health/journal.txt" 2>/dev/null \
      || adb shell su 0 cat "/data/media/0/Android/data/$PKG/files/health/journal.txt" 2>/dev/null; } | tr -d '\r' | tail -n 60
    # (where no root reads /data/anr, as on this image: the app, started again, reads its own ANR
    # trace from Android's record of how it ended and logs its main thread, "EXIT ANR")
    echo "--- the app's own reading of the ANR, started again"
    adb logcat -c 2>/dev/null || true
    adb shell am start -W -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" > /dev/null 2>&1
    for _ in $(seq 1 20); do adb logcat -d -s NeonHealth:W 2>/dev/null | grep -q "EXIT ANR" && break; sleep 1; done
    adb logcat -d -s NeonHealth:W 2>/dev/null | tr -d '\r' | awk '/EXIT ANR/{n=70} n>0{print; n--}' | head -n 80
  } > "$OUT/search-home-death.txt"
  # (past Who's watching? again, which the app started anew asks: the Live TV steps after it began
  # there and none of them found its screen, run 738's eight warnings)
  open_title movie tt15239678 "Dune: Part Two"; sleep 16
  key BACK; sleep 3
  echo "::warning::the OS app's process ended as the search key on Home opened the search (${sp0:--} -> ${sp1:--}): $(grep -m1 -E "reason=|am_crash|am_kill|am_proc_died|FATAL|signal" "$OUT/search-home-death.txt" | cut -c1-200) (search-home-death.txt)"
fi
# Asked from Home, the search stands alone (no film app menu) and Back goes back to Home
key BACK; sleep 2
adb logcat -d -s OsSearch:I | grep "back to Home" | tail -n 1 >> "$OUT/search-home.txt"
grep -q "back to Home" "$OUT/search-home.txt" || echo "::warning::Back in a search from Home didn't go back to Home"
# An empty watchlist begins itself: titles out of the person's own rows, OK saves one on the spot (the
# bookmark's jump slowed down), the next beside it too, then the list they made ("See your list"),
# which they stay on: the last step of its part (bare caps, logged)
adb logcat -c
adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_tab watchlist > /dev/null 2>&1
sleep 3
# (the press may come before the page stands: it is kept and the page takes the focus when it does)
key DPAD_RIGHT
for i in $(seq 1 30); do adb logcat -d -s NeonFilm:* | grep -q "watchlist start: " && break; sleep 1; done
sleep 5
# (and out to the menu and in again: with nothing in focus yet that first press only woke the focus,
# and the OK after it met the profile, run 1023)
key DPAD_LEFT; sleep 1; key DPAD_RIGHT; sleep 1.5
adb exec-out screencap -p > "$OUT/watchlist-start.png"
adb shell settings put global animator_duration_scale 8; sleep 0.5
adb shell input keyevent DPAD_CENTER; slow_caps slow-keep 3
adb shell settings put global animator_duration_scale 0; sleep 1
key DPAD_RIGHT; sleep 1
key DPAD_CENTER; sleep 1.5
adb exec-out screencap -p > "$OUT/watchlist-start-two.png"
key DPAD_CENTER; sleep 0.6
key DPAD_CENTER; sleep 0.6
key DPAD_UP; sleep 1
key DPAD_CENTER; sleep 2.5
adb exec-out screencap -p > "$OUT/watchlist-start-list.png"
adb logcat -d -s NeonFilm:* TitleMenu:* | grep "watchlist start\|my list" | tail -n 12 > "$OUT/watchlist-start-log.txt"
grep -q "watchlist start: keep" "$OUT/watchlist-start-log.txt" || echo "::warning::an empty watchlist saved nothing out of its own row"

fi

if piece b2; then
# Live TV as a guide, its channels made up on the runner (iptv_make, above)
[ "$PART" = b2 ] && step=47
iptv_make
iptv_up
adb logcat -d -s NeonGuide:* | tail -n 3 > "$OUT/guide-log.txt"
shot live-guide
# The guide and the playlist read by the Rust core (native/neon-jni) where its library loaded
fast=$(adb logcat -d -s NeonFast:I 2>/dev/null | tr -d '\r' | grep -E "read in Rust" | tail -n 2 | sed 's/.*NeonFast: //' | tr '\n' ';')
# (the box's APK carries it for ARM alone, so only the TV app's is looked for on this x86 emulator)
if [ -n "$fast" ]; then echo "Rust core: $fast"
elif [ "$PKG" = com.neontokyo.os ]; then echo "Rust core: not in the box's APK for x86, read in Kotlin"
else echo "::warning::the guide and playlist were not read by the Rust core (no NeonFast line)"; fi
# (plain screencaps from here: the banner stands 5 s after a key, and a uiautomator dump of a
# playing picture, the guide's live window too, can take 20 s)
lshot() { step=$((step + 1)); adb exec-out screencap -p > "$OUT/$(printf "%02d-%s" "$step" "$1").png"; echo "step $1"; }
# Channel down turns the guide a page (the rows seen whole) and channel up back (no shot: logged);
# then Up to the top row whatever happened (the top is a wall), so the steps below start there
key CHANNEL_DOWN; sleep 1.5
key CHANNEL_UP; sleep 1.5
adb logcat -d -s NeonGuide:* | grep "page " | tail -n 2 > "$OUT/guide-page-log.txt"
grep -q "page down: " "$OUT/guide-page-log.txt" && grep -q "page up: " "$OUT/guide-page-log.txt" \
  || echo "::warning::The guide never turned a page on channel up/down"
quick DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP; sleep 1
# The hockey channel leads, the household's team (Luleå) being on (OsMyTeam); resting there, its picture starts live and silent in the window
# beside the guide's hero
sleep 5
lshot live-guide-hockey
adb logcat -d -s NeonLive:* | grep "preview" | tail -n 3 > "$OUT/live-preview-log.txt"
# Right lights the next programme where it stands (guideRight); fast forward moves the time line two
# hours on, and rewind brings it back to now
key DPAD_RIGHT; sleep 1.5
lshot live-guide-next
adb logcat -d -s NeonGuide:* | grep -q "next: \|later: " || echo "::warning::Right in the guide lit nothing further on"
# (the second step slowed down: the rows turn as a departure board does, caught on its way)
adb shell settings put global animator_duration_scale 14; sleep 0.5
adb shell input keyevent MEDIA_FAST_FORWARD; slow_caps slow-board 5
adb shell settings put global animator_duration_scale 0; sleep 2.5
lshot live-guide-later
adb logcat -d -s NeonGuide:* | grep "later\|earlier" | tail -n 3 >> "$OUT/guide-log.txt"
# OK held on the channel: its menu, first "Remind me" on what is on at the moved line's start;
# OK sets it. (The run's long lead, nt_remind_lead, brings it up over the guide at once, as a
# minute before its start would: Play/Pause there tunes to it, which the next steps do anyway)
hold_keys 23 1.4; sleep 1.5
lshot live-guide-remind
# (Record leads the menu since round 51: down to Remind me first)
focus_seek "Remind me" DPAD_DOWN 6 || echo "::warning::the guide's menu had no Remind me"
key DPAD_CENTER; sleep 1
key MEDIA_REWIND; sleep 6
lshot live-guide-reminder
adb logcat -d -s NeonLive:* | grep "reminder" | tail -n 4 > "$OUT/live-reminder-log.txt"
grep -q "reminder due" "$OUT/live-reminder-log.txt" || echo "::warning::A Live TV reminder never came up"
[ -s /tmp/iptv/hockey.ts ] && { grep -q "preview: playing" "$OUT/live-preview-log.txt" || echo "::warning::The guide's live window never showed a picture"; }
[ -s /tmp/iptv/hockey.ts ] || echo "::warning::No channel plays: the live channel, multiview and recordings were not walked"
# Play/Pause tunes to the reminder's channel (OK stays with the guide's rows): its banner over the
# picture (a minute of the test film as the channel's stream, when the runner made one)
if [ -s /tmp/iptv/hockey.ts ]; then
  key MEDIA_PLAY_PAUSE; sleep 6
  adb logcat -d -s NeonLive:* | grep "reminder: tune" | tail -n 1 >> "$OUT/live-reminder-log.txt"
  grep -q "reminder: tune" "$OUT/live-reminder-log.txt" || echo "::warning::Play/Pause on a due reminder never tuned its channel"
  # The match on now has its score by its name (made up by nt_score, as SHL's schedule would give
  # it: "Luleå 2–1 Frölunda"); then a goal while watching (the made-up score turned 3–1) says who
  # scored along the top and brings the banner up with the new score. Shot as soon as it is logged
  # (the notice stands 2 s), then the banner is let go so the steps below start as before
  adb logcat -d -s NeonLive:* | grep "score: " | tail -n 2 > "$OUT/live-score-log.txt"
  key DPAD_RIGHT; sleep 1.2
  lshot live-score
  # (the goal's light once round the screen, slowed down to be caught; the shots after it wait it out)
  adb shell settings put global animator_duration_scale 5; sleep 0.5
  adb logcat -c
  adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_score "'Lulea 3-1 Frolunda'" --ei nt_remind_lead 240 > /dev/null 2>&1
  for i in $(seq 1 40); do adb logcat -d -s NeonLive:* | grep -q "score: Goal" && break; sleep 0.25; done
  # (a moment for the frame after the log: the chip turns GOAL one frame after the new score,
  # run 674 shot the frame between; it stays 8 s)
  # (run 689 shot bare picture at 0.9 s: 1.4 s, well inside the chip's 8 s)
  slow_caps slow-goal 3
  adb shell settings put global animator_duration_scale 0; sleep 0.4
  adb exec-out screencap -p > "$OUT/live-score-goal.png"
  adb logcat -d -s NeonLive:* | grep "score: " | tail -n 2 >> "$OUT/live-score-log.txt"
  grep -q "score: SHL: Luleå – Frölunda 2 – 1 live" "$OUT/live-score-log.txt" || echo "::warning::The hockey match on now never showed its score on the banner"
  grep -q "score: Goal for Luleå" "$OUT/live-score-log.txt" || echo "::warning::A goal while watching never said so"
  sleep 9
  # Right brings the banner back over the running picture; Right again looks ahead: what comes
  # next on the channel, when, and "OK Remind me"
  adb logcat -c
  key DPAD_RIGHT; sleep 0.4
  key DPAD_RIGHT; sleep 1.2
  lshot live-channel
  # Held there, OK opens Record or Remind for that programme, as the title page's On TV button
  # (at once, the logs read after: with a log read and clear between, the hold came after the
  # banner's few seconds and toggled the channel's favourite, which moved every later step's
  # channel, batch 122's runs)
  hold_keys 23 1.4; sleep 1.5
  adb exec-out screencap -p > "$OUT/live-ahead-menu.png"
  adb logcat -d -s NeonLive:* | grep "ahead " | tail -n 3 > "$OUT/live-ahead-log.txt"
  grep -q "ahead 1: " "$OUT/live-ahead-log.txt" || echo "::warning::Right on the channel banner never looked ahead"
  grep -q "ahead menu: " "$OUT/live-ahead-log.txt" || echo "::warning::OK held while looking ahead never opened Record or Remind"
  key BACK; sleep 1
  # Left back to now ("OK Start over": the channel keeps its past); OK plays what is on from its
  # start, off the archive: the banner says so, with the mark where the picture is and how far
  # behind live; Right goes back to live
  # (the banner gone and called up again: on now, however far ahead it was)
  sleep 8; key INFO; sleep 0.4
  adb logcat -c
  key DPAD_CENTER; sleep 2.6
  lshot live-channel-from-start
  key DPAD_RIGHT; sleep 3
  adb logcat -d -s NeonLive:* | grep "start over\|back to live" | tail -n 4 > "$OUT/live-start-over-log.txt"
  grep -q "start over: Hockey Live from" "$OUT/live-start-over-log.txt" || echo "::warning::Start over never played the hockey channel's programme from its start"
  # Instant replay: Rewind steps 30 s back along the channel's past, twice is a minute (the
  # stream asked for on each release; the banner says REPLAY and how far behind); Fast-forward
  # steps on, and caught up with now it is live again
  adb logcat -c
  key MEDIA_REWIND; sleep 0.5
  key MEDIA_REWIND; sleep 2.8
  adb exec-out screencap -p > "$OUT/live-channel-replay.png"
  # A minute behind, OK on the banner catches up at 1.25x (the banner's key and the pill say so,
  # a bare cap); the fast-forward after it still steps on and meets live
  # (the banner goes 5 s after the last key and the cap before took some of them: an OK with it
  # gone only brings it back, so a second OK then)
  key DPAD_CENTER; sleep 1.5
  adb logcat -d -s NeonLive:* | grep -q "catch up: 1.25x" || { key DPAD_CENTER; sleep 1.5; }
  sleep 1.7
  adb exec-out screencap -p > "$OUT/live-channel-catchup.png"
  adb logcat -d -s NeonLive:* | grep "catch up" | tail -n 2 > "$OUT/live-catchup-log.txt"
  grep -q "catch up: 1.25x on Hockey Live" "$OUT/live-catchup-log.txt" || echo "::warning::OK a minute behind never caught up at 1.25x"
  key MEDIA_FAST_FORWARD; sleep 0.6
  key MEDIA_FAST_FORWARD; sleep 2.5
  adb logcat -d -s NeonLive:* | grep "replay" | tail -n 5 > "$OUT/live-replay-log.txt"
  grep -q "replay: Hockey Live [5-9][0-9] s behind live" "$OUT/live-replay-log.txt" || echo "::warning::Rewind on the hockey channel never stepped back along its past"
  grep -q "replay: caught up, back to live" "$OUT/live-replay-log.txt" || echo "::warning::Fast-forward never brought the replayed channel back to live"
  # Rewind on in the match: the steps stop just before Luleå's goal of a moment ago, the pill names
  # it in their colour; Right goes back to live
  adb logcat -c
  for i in $(seq 1 12); do
    key MEDIA_REWIND; sleep 0.5
    adb logcat -d -s NeonLive:* | grep -q "stops before" && break
  done
  sleep 2.2
  adb exec-out screencap -p > "$OUT/live-goal-stop.png"
  adb logcat -d -s NeonLive:* | grep "replay" | tail -n 4 > "$OUT/live-goal-stop-log.txt"
  grep -q "stops before" "$OUT/live-goal-stop-log.txt" || echo "::warning::Rewind in the match never stopped at the goal"
  key DPAD_RIGHT; sleep 2.5
  # OK held in the match: the goals so far, its start and now; OK on the first goes to just before it
  adb shell input keyevent --longpress DPAD_CENTER; sleep 1.6
  adb exec-out screencap -p > "$OUT/live-goals.png"
  adb logcat -d -s NeonLive:* | grep "goals so far" | tail -n 2 > "$OUT/live-goals-log.txt"
  if grep -q "goals so far" "$OUT/live-goals-log.txt"; then
    key DPAD_CENTER; sleep 3
    adb exec-out screencap -p > "$OUT/live-goals-on.png"
    adb logcat -d -s NeonLive:* | grep "goals so far" | tail -n 3 > "$OUT/live-goals-log.txt"
    grep -q "goals so far: on from" "$OUT/live-goals-log.txt" || echo "::warning::OK on a goal went nowhere"
  else echo "::warning::holding OK in the match never listed its goals"; fi
  key DPAD_RIGHT; sleep 2.5
  # Up zaps to the channel before it (Nordic Sport, the other one that plays); Play/Pause holds it
  # where it is (the pause mark and how long), Right goes back to live
  key DPAD_UP; sleep 3.5
  key MEDIA_PLAY_PAUSE; sleep 3
  adb logcat -d -s NeonLive:* | grep "pause " | tail -n 2 >> "$OUT/live-start-over-log.txt"
  grep -q "pause Nordic Sport" "$OUT/live-start-over-log.txt" || echo "::warning::Play/Pause never held the live channel"
  key DPAD_RIGHT; sleep 3
  # Left lays the channel list over the picture; Down moves its plate, OK tunes in
  key DPAD_LEFT; sleep 1.2
  lshot live-channel-list
  key DPAD_DOWN; sleep 0.8
  key DPAD_CENTER; sleep 3.5
  # The remote's digits: "4" stands in the corner with the channel it will tune, which it does
  # when the typing stops; 0 alone goes back to the channel before
  adb shell input keyevent KEYCODE_4
  lshot live-channel-digits
  sleep 3
  key KEYCODE_0; sleep 4
  adb logcat -d -s NeonLive:* | tail -n 10 > "$OUT/live-list-log.txt"
  grep -q "digits: 4 -> " "$OUT/live-list-log.txt" || echo "::warning::Live TV never tuned a typed channel number"
  grep -q "list: tune" "$OUT/live-list-log.txt" || echo "::warning::The Live TV channel list never tuned a channel"
  key BACK; sleep 3
  # Back in the guide, the channel watched last plays on in the guide's window at once, with its
  # sound (a speaker beside LIVE), the focus on its row
  adb exec-out screencap -p > "$OUT/live-guide-playing-on.png"
  adb logcat -d -s NeonLive:* | grep "preview: \|back in the guide\|handed back" | tail -n 6 > "$OUT/live-playing-on-log.txt"
  adb logcat -d -s NeonLive:* | grep -c "goes on over the whole screen" | sed "s/^/handed over: /" >> "$OUT/live-playing-on-log.txt"
  grep -qE "preview: playing .* with sound|preview: goes on" "$OUT/live-playing-on-log.txt" || echo "::warning::Back in the guide, the channel watched never played on in its window"
  grep -q "preview: goes on" "$OUT/live-playing-on-log.txt" || echo "::warning::Back in the guide, its window tuned in again rather than take the player back"
  # Back in the guide: the top row, the hockey channel (your team leads); OK held opens its menu, where
  # "Earlier on Hockey Live" (under "Watch from the start") lists what it showed before off its
  # archive; OK plays the latest of them from its start (logged, no shot), Back leaves it
  quick DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP; sleep 1
  sleep 2
  adb logcat -c
  hold_keys 23 1.4; sleep 1.5
  key DPAD_DOWN; sleep 0.5
  key DPAD_CENTER; sleep 1.5
  key DPAD_CENTER; sleep 4
  adb logcat -d -s NeonLive:* | grep "earlier\|replay" | tail -n 4 > "$OUT/live-earlier-log.txt"
  grep -q "replay: Hockey Live from" "$OUT/live-earlier-log.txt" || echo "::warning::Earlier on a channel never played a programme off its archive"
  key BACK; sleep 2
  # The box keeps a programme: OK held on the hockey channel, Down twice (past Watch from the
  # start and Earlier on, under the NOW head) to "Record", OK; some seconds of its stream go to
  # the box, then the same line, now "Stop recording", stops it (a bare cap of that menu, logged)
  adb logcat -c
  hold_keys 23 1.4; sleep 1.5
  key DPAD_DOWN DPAD_DOWN; sleep 0.5
  key DPAD_CENTER; sleep 8
  # (the guide's head says REC while it records: a bare cap of it before the menu)
  adb exec-out screencap -p > "$OUT/live-guide-rec.png"
  hold_keys 23 1.4; sleep 1.5
  adb exec-out screencap -p > "$OUT/live-recording-menu.png"
  # (a recording under way stops from that line; the CI's short stream is kept whole at once, so
  # the line plays it instead, "Play the recording": the menu only closes, the walk stays here)
  tap_text "Stop recording" || key BACK
  sleep 2
  adb logcat -d -s NeonRecord:* | tail -n 6 > "$OUT/live-record-log.txt"
  adb shell ls -l "/sdcard/Android/data/$PKG/files/Movies/recordings/" >> "$OUT/live-record-log.txt" 2>&1
  grep -q "kept: " "$OUT/live-record-log.txt" || echo "::warning::Live TV never kept a recording"
  # Scores hidden: OK held on Hockey Live (its match on), "Hide scores" (tapped by its words): the
  # guide's head says SCORE HIDDEN where the score stood (a bare cap and the log); shown again at
  # once, so the multiview below still carries them
  adb logcat -c
  hold_keys 23 1.4; sleep 1.5
  if tap_seek "Hide scores"; then
    sleep 1.5
    adb exec-out screencap -p > "$OUT/live-score-hidden.png"
    hold_keys 23 1.4; sleep 1.5
    tap_seek "Show scores" || key BACK
    sleep 1
  else
    echo "::warning::the match's channel menu had no Hide scores"
    key BACK; sleep 1
  fi
  adb logcat -d -s NeonLive:* | grep "score: scores" | tail -n 2 > "$OUT/live-score-hidden-log.txt"
  # Multiview (the box): OK held on Hockey Live, "Add to multiview" (tapped by its words, as its
  # place in the menu moves with the programme's lines); down to Nordic Sport (3), OK held,
  # "Open multiview · 2 channels": the two side by side, the sound from the framed one; Right moves the
  # frame and the sound (bare caps, logged); Back leaves
  adb logcat -c
  hold_keys 23 1.4; sleep 1.5
  if tap_seek "Add to multiview"; then
    sleep 1.2
    key DPAD_DOWN DPAD_DOWN DPAD_DOWN; sleep 1.5
    hold_keys 23 1.4; sleep 1.5
    tap_seek "Open multiview" || echo "::warning::the channel menu had no Open multiview"
    sleep 7
    adb exec-out screencap -p > "$OUT/live-multiview.png"
    key DPAD_RIGHT; sleep 2
    adb exec-out screencap -p > "$OUT/live-multiview-right.png"
    # Down from the pictures: the other channels in a strip; OK swaps the one picked in for the
    # framed picture without leaving (two bare caps)
    key DPAD_DOWN; sleep 1.5
    adb exec-out screencap -p > "$OUT/live-multiview-strip.png"
    key DPAD_CENTER; sleep 5
    adb exec-out screencap -p > "$OUT/live-multiview-swapped.png"
    # Play/Pause: the big picture, the framed channel large and the other beside it (a bare cap)
    key 85; sleep 1.8
    adb exec-out screencap -p > "$OUT/live-multiview-big.png"
    # Up: "Add a channel" over the small picture; OK opens the strip, OK again adds the first
    key DPAD_UP; sleep 1.2
    adb exec-out screencap -p > "$OUT/live-multiview-add.png"
    key DPAD_CENTER; sleep 1.5
    key DPAD_CENTER; sleep 4
    adb exec-out screencap -p > "$OUT/live-multiview-added.png"
    # Play/Pause again: the grid, three in the square and "Add a channel" in its fourth place
    key 85; sleep 1.8
    adb exec-out screencap -p > "$OUT/live-multiview-grid.png"
    adb logcat -d -s NeonLive:* | grep "multiview" | tail -n 20 > "$OUT/live-multiview-log.txt"
    grep -q "multiview: .* added" "$OUT/live-multiview-log.txt" || echo "::warning::the multiview's Add a channel added nothing"
    grep -q "multiview: big picture" "$OUT/live-multiview-log.txt" || echo "::warning::Play/Pause gave the multiview no big picture"
    grep -q "multiview: playing" "$OUT/live-multiview-log.txt" || echo "::warning::the multiview showed no picture"
    grep -q "swapped for" "$OUT/live-multiview-log.txt" || echo "::warning::the multiview's channel strip swapped nothing"
    # Home pressed over it: its players let go of their decoders and their sound (the speed critic,
    # round 13: they played on behind Home for good), and play again once it is back
    if grep -q "multiview: playing" "$OUT/live-multiview-log.txt"; then
      n0=$(adb logcat -d -s NeonLive:* | grep -c "multiview: playing")
      key HOME
      # (as many players rest as had a picture: by here the walk has swapped in and added channels
      # with no stream, so it may be one; none may still be heard behind Home)
      for _ in $(seq 1 40); do [ "$(adb logcat -d -s NeonLive:* | grep -c "player rests")" -ge 1 ] && break; sleep 0.5; done
      sleep 2
      rests=$(adb logcat -d -s NeonLive:* | grep -c "player rests")
      adb shell dumpsys audio 2>/dev/null | tr -d '\r' | grep -E "AudioPlaybackConfiguration.*state:started" > "$OUT/live-multiview-behind.txt" || true
      heard=$(grep -c "state:started" "$OUT/live-multiview-behind.txt" || true)
      echo "players that rested behind Home: $rests, still heard: $heard" | tee -a "$OUT/live-multiview-behind.txt"
      { [ "$rests" -ge 1 ] && [ "${heard:-0}" -eq 0 ]; } || fail "Live TV's multiview kept playing behind Home ($rests players let go, $heard still heard)"
      adb shell am start -W -n "$PKG/com.lumera.app.MainActivity" > /dev/null 2>&1
      for _ in $(seq 1 40); do [ "$(adb logcat -d -s NeonLive:* | grep -c "multiview: playing")" -gt "$n0" ] && break; sleep 0.5; done
      [ "$(adb logcat -d -s NeonLive:* | grep -c "multiview: playing")" -gt "$n0" ] || echo "::warning::the multiview did not play again as the film app came back"
    fi
    key BACK; sleep 2
  else
    echo "::warning::no Add to multiview in the channel menu"
    key BACK; sleep 1
  fi
  # Record every: OK held on the channel in focus, "Record every <what is on>" (tapped by its
  # words): the rule is kept and each airing in the guide set; the menu again names the rule
  # (a bare cap and the log)
  adb logcat -c
  hold_keys 23 1.4; sleep 1.5
  if tap_seek "Record every"; then
    sleep 2
    hold_keys 23 1.4; sleep 1.5
    adb exec-out screencap -p > "$OUT/live-record-every.png"
    key BACK; sleep 1
    adb logcat -d -s NeonRecord:* | tail -n 10 > "$OUT/live-record-every-log.txt"
    grep -q "every: " "$OUT/live-record-every-log.txt" || echo "::warning::Record every kept no rule"
    # The rule's own choices under it, value lines stepped by the remote with the menu open:
    # focus on "Keep · Every one", Right (the last 10), Right (the last 5), Left (the last 10
    # again); a bare cap with the line in focus and the log
    adb logcat -c
    hold_keys 23 1.4; sleep 1.5
    if focus_seek "Every one" DPAD_DOWN 16; then
      key DPAD_RIGHT; sleep 0.8
      key DPAD_RIGHT; sleep 0.8
      key DPAD_LEFT; sleep 1.2
      adb exec-out screencap -p > "$OUT/live-record-rule.png"
      adb logcat -d -s NeonLive:* | grep "keeps " | tail -n 4 > "$OUT/live-record-rule-log.txt"
      key BACK; sleep 1
      adb logcat -d -s NeonRecord:* | grep -q "keep the last" || echo "::warning::the rule took no keep-the-last choice"
      tail -n 1 "$OUT/live-record-rule-log.txt" | grep -q "keeps the last 10" || echo "::warning::Left did not step the keep line back to the last 10"
    else
      echo "::warning::no Keep · Every one under the record-every rule"
      key BACK; sleep 1
    fi
  else
    echo "::warning::no Record every in the channel menu"
    key BACK; sleep 1
  fi
  # A provider that closes the line ends the stream with no error: the channel is asked for again by
  # itself, and once more, the wait growing (its last picture stood for good; the speed critic,
  # round 17). Both channels that play are five seconds long for this
  if ffmpeg -hide_banner -loglevel error -y -i /tmp/iptv/hockey.ts -t 5 -c copy -f mpegts /tmp/iptv/short.ts; then
    cp /tmp/iptv/short.ts /tmp/iptv/hockey.ts; mv /tmp/iptv/short.ts /tmp/iptv/sport.ts
    # (off the channel and back: the guide's window had the long file open, and hands its player on)
    key DPAD_DOWN; key DPAD_UP; sleep 3
    adb logcat -c
    key DPAD_CENTER
    ended() { adb logcat -d -s NeonLive:I | grep -c "the stream ended, asked for again"; }
    for _ in $(seq 1 45); do [ "$(ended)" -ge 2 ] && break; sleep 1; done
    adb logcat -d | grep -E "LiveTvPlayer: tuned|NeonLive" | tail -n 30 > "$OUT/live-ended-log.txt"
    if ! grep -q "tuned to" "$OUT/live-ended-log.txt"; then echo "::warning::no channel opened for its stream to end"
    elif [ "$(ended)" -lt 2 ]; then echo "::warning::a live channel whose stream ended was not asked for again twice ($(ended))"; fi
    key BACK; sleep 2
  fi
  # A team followed: up to the top row, the hockey channel (its match on now, "SHL:
  # Luleå – Frölunda"), OK held, "Remind me of every Luleå match" (tapped by its words): every
  # match of theirs in the guide gets a reminder (logged); the menu again, the focus on the line
  # now "Stop reminding me of every Luleå match" (a bare cap), which OK takes back with its reminders
  # (so none comes up over the walk's later steps)
  quick DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP; sleep 1
  sleep 2
  adb logcat -c
  hold_keys 23 1.4; sleep 1.5
  if tap_seek "Remind me of every Lule"; then
    sleep 1.5
    hold_keys 23 1.4; sleep 1.5
    if focus_seek "Stop reminding me of every Lule" DPAD_DOWN 18; then
      adb exec-out screencap -p > "$OUT/live-team.png"
      key DPAD_CENTER; sleep 1.5
    else
      echo "::warning::the menu never showed Stop reminding me of every Luleå match"
      key BACK; sleep 1
    fi
    adb logcat -d -s NeonLive:* | grep "teams:" | tail -n 4 > "$OUT/live-team-log.txt"
    grep -q "teams: follow Luleå, [1-9]" "$OUT/live-team-log.txt" || echo "::warning::following Luleå set no reminder"
  else
    echo "::warning::no Remind me of every Luleå match in the hockey channel's menu"
    key BACK; sleep 1
  fi
  # A team recorded: the menu again, "Record every Luleå match" (tapped by its words), each match
  # of theirs set once, its replays left (logged); then "Stop recording every Luleå match" takes
  # the ones to come back, so none stands in the later shots
  adb logcat -c
  hold_keys 23 1.4; sleep 1.5
  if tap_seek "Record every Lule"; then
    sleep 1.5
    hold_keys 23 1.4; sleep 1.5
    tap_seek "Stop recording every Lule" || key BACK
    sleep 1.5
    adb logcat -d -s NeonLive:* | grep "teams: record\|teams: stop recording" | tail -n 3 > "$OUT/live-team-record-log.txt"
    grep -q "teams: record Luleå" "$OUT/live-team-record-log.txt" || echo "::warning::Record every Luleå match kept no rule"
  else
    echo "::warning::no Record every Luleå match in the hockey channel's menu"
    key BACK; sleep 1
  fi
  # Also on: the menu again, down to the same programme's next airing ("[OK] reminds you of this
  # one", under "Also on · <programme>"; a bare cap); OK sets that reminder (logged), and the
  # menu once more takes it back, so none comes up over the walk's later steps
  adb logcat -c
  hold_keys 23 1.4; sleep 1.5
  if focus_seek "Remind this airing" DPAD_DOWN 24; then
    adb exec-out screencap -p > "$OUT/live-also-on.png"
    key DPAD_CENTER; sleep 1.5
    hold_keys 23 1.4; sleep 1.5
    if focus_seek "Reminder set" DPAD_DOWN 24; then key DPAD_CENTER; sleep 1.5; else key BACK; sleep 1; fi
    adb logcat -d -s NeonLive:* | grep "also on:" | tail -n 3 > "$OUT/live-also-on-log.txt"
    grep -q "also on: .*reminder set" "$OUT/live-also-on-log.txt" || echo "::warning::Also on set no reminder"
  else
    echo "::warning::the hockey channel's menu showed no Also on"
    key BACK; sleep 1
  fi
  # The box's recordings: Back to the groups, Up to "Recordings" and OK: what was kept, what
  # records now, the every-time rules and the room left (a bare cap); Back closes it
  key BACK; sleep 1.5
  if focus_seek "Recordings" DPAD_UP; then
    key DPAD_CENTER; sleep 1.5
    adb exec-out screencap -p > "$OUT/live-recordings.png"
    key BACK; sleep 1
  else
    echo "::warning::no Recordings among the Live TV groups"
  fi
  # (the made-up sources addon again from here to the On TV page: killed after the series' page,
  # the pages opened from Live TV and On TV had no source line, critic film rounds 40-42)
  (cd /tmp/addon && python3 -m http.server 8092 --bind 127.0.0.1) > /dev/null 2>&1 & ADDON=$!
  adb reverse tcp:8092 tcp:8092 > /dev/null
  # The guide to the catalog: into the channels, up to the top and down to Cinema Blue (next on it,
  # "Dune: Part Two"), OK held, the focus down to "About the film · Dune: Part Two" (a bare cap),
  # OK opens the film's page (a bare cap once Play shows; logged)
  # (back down to "All channels" first: the seek for Recordings went past "Swedish hockey", which
  # a group in focus shows, and Hockey Live alone was in the list, run 646)
  adb logcat -c
  focus_seek "All channels" DPAD_DOWN 8 || echo "::warning::the focus never reached All channels"
  sleep 1; key DPAD_RIGHT; sleep 1
  quick DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP; sleep 1
  if focus_seek "Cinema Blue" DPAD_DOWN 10; then
    hold_keys 23 1.4; sleep 3
    if focus_seek "About the film" DPAD_DOWN 24; then
      adb exec-out screencap -p > "$OUT/live-about-film.png"
      key DPAD_CENTER
      if wait_for "Play\\|Resume\\|Look again" 30; then sleep 3; adb exec-out screencap -p > "$OUT/page-from-live.png"; fi
      key BACK; sleep 1.5
    else
      echo "::warning::Cinema Blue's menu offered no About the film"
      key BACK; sleep 1
    fi
  else
    echo "::warning::the focus never reached Cinema Blue"
  fi
  adb logcat -d -s NeonLive:* NeonFilm:* | grep "menu: pages\|menu: open the page\|first focus" | tail -n 4 > "$OUT/about-film-log.txt"
  grep -q "menu: open the page of Dune" "$OUT/about-film-log.txt" || echo "::warning::the channel menu never opened Dune's page"
fi
key BACK; sleep 1; key BACK; sleep 1
# The one search finds the live channels too, with what is on them now, and the programmes on
# them that fit ("News at Eight"; logged, no shot)
adb logcat -c
adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_search news > /dev/null 2>&1
sleep 6
adb logcat -d -s OsSearch:I | grep -E "channels:|programmes:" | tail -n 3 > "$OUT/search-live.txt"
grep -q "News 24" "$OUT/search-live.txt" || echo "::warning::the search never found the live channel News 24"
grep -q "programmes: .*News at Eight" "$OUT/search-live.txt" || echo "::warning::the search never found the programme News at Eight on TV"
# (a film found that is on one of the channels today says so on its poster: "On TV 21:00")
adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_search dune > /dev/null 2>&1
for i in $(seq 1 12); do sleep 2; adb logcat -d -s OsSearch:I | grep -q "on tv today" && break; done; sleep 1
adb exec-out screencap -p > "$OUT/search-on-tv.png"
adb logcat -d -s OsSearch:I | grep "on tv today" | tail -n 1 >> "$OUT/search-live.txt"
grep -q "on tv today" "$OUT/search-live.txt" || echo "::warning::no result said it is on TV today (Dune: Part Two on Cinema Blue)"
key BACK; sleep 1
# A film of the catalog on a channel later (the guide's last airing on Cinema Blue): its page
# says so beside Play, "On TV ... · Cinema Blue" (a bare cap with the button in focus)
adb logcat -c
open_title movie tt15239678 "Dune: Part Two"
if page_ready 30; then
  sleep 4
  if [ -z "$LITE" ] && focus_seek "On TV" DPAD_RIGHT 6; then
    sleep 1; adb exec-out screencap -p > "$OUT/page-film-on-tv.png"
    # Held: Record / Remind me for that airing; OK on "Record", and the button says "Will record"
    hold_keys 23 1.4; sleep 1.5
    adb exec-out screencap -p > "$OUT/page-film-on-tv-menu.png"
    key DPAD_CENTER; sleep 1.5
    adb exec-out screencap -p > "$OUT/page-film-on-tv-rec.png"
  fi
fi
adb logcat -d -s NeonFilm:I | grep "on tv:" | tail -n 6 > "$OUT/on-tv-log.txt"
kill "$ADDON" 2> /dev/null
adb reverse --remove tcp:8092 > /dev/null 2>&1
[ -n "$LITE" ] || grep -q "on tv: Dune" "$OUT/on-tv-log.txt" || echo "::warning::Dune's page never said it is on TV"
[ -n "$LITE" ] || grep -q "on tv: recording Dune" "$OUT/on-tv-log.txt" || echo "::warning::holding On TV recorded nothing"
key BACK; sleep 1.5
# A title's page with no network: it says so in the look's light, with what is recorded on the box
# to watch meanwhile (a bare cap; health's walk checks that it opens by itself afterwards)
adb shell svc wifi disable; adb shell svc data disable; sleep 4
open_title movie tt0111161 "The Shawshank Redemption"
wait_for "No network right now" 20 || echo "::warning::a title's page with no network did not say so"
sleep 1.5
adb exec-out screencap -p > "$OUT/page-offline.png"
adb shell svc wifi enable; adb shell svc data enable
sleep 8; key BACK; sleep 1
# The match of your team watched above has its ticket in Watched lately (a bare cap)
if [ -z "$LITE" ]; then
  adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_tab watchlist > /dev/null 2>&1
  sleep 7
  key DPAD_RIGHT; sleep 1
  key DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN; sleep 2
  focus_seek "Lule" DPAD_RIGHT 4 || focus_seek "Lule" DPAD_LEFT 4 || echo "::warning::the match watched on Live TV got no ticket"
  sleep 1; adb exec-out screencap -p > "$OUT/live-match-ticket.png"
  adb logcat -d -s NeonLive:I | grep "match ticket" | tail -n 3 > "$OUT/match-ticket.txt"
  # (left midway: its menu plays it on from there, behind live, the score kept to itself)
  key DPAD_CENTER; sleep 2
  if focus_seek "Play on from" DPAD_DOWN 3; then
    adb exec-out screencap -p > "$OUT/live-match-ask.png"
    adb logcat -c
    key DPAD_CENTER
    for i in $(seq 1 30); do adb logcat -d -s NeonLive:I | grep -q " on from " && break; sleep 1; done
    # (the test's archive is a few seconds long)
    sleep 2
    adb exec-out screencap -p > "$OUT/live-match-on.png"
    adb logcat -d -s NeonLive:I | grep -E "replay|start over" | tail -n 4 >> "$OUT/match-ticket.txt"
    grep -q " on from " "$OUT/match-ticket.txt" || echo "::warning::the match's ticket never played on from where it was left"
  else
    adb exec-out screencap -p > "$OUT/live-match-ask.png"
    echo "::warning::the match's ticket had no Play on from"
  fi
  key BACK; sleep 1
fi
# (the channels' server goes only now: the ticket plays on from it)
kill "$IPTV" 2> /dev/null
adb reverse --remove tcp:8091 > /dev/null 2>&1

fi

if piece b3; then
[ "$PART" = b3 ] && step=57
# The film player as Neon Tokyo OS draws it (tvOS 26): a test film from the runner, the controls
# coming up, the glass buttons, a scrub with its picture, and the subtitle and audio panels.
if [ -f "film/Tokyo Nights.mp4" ]; then
  # One clip from the opening (the neon film start tears open on the first frame) through the
  # walk: ending a screenrecord on the emulator takes its media.codec down, and with it the
  # film's decoder, so it is only stopped once the film is done with
  record player-controls 150
  adb logcat -c
  adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_play "'http://localhost:8090/Tokyo%20Nights.mp4'" > /dev/null 2>&1
  # the neon start plays in slow motion on the software GPU (scene time steps at most a 30 fps
  # frame per drawn frame) and keys during it tear it open early: wait until it says it is done
  for i in $(seq 1 60); do adb logcat -d -s NeonStart:* | grep -q "done" && break; sleep 1; done
  adb logcat -d -s NeonStart:* | grep -E "title line|done" | tail -n 4 > "$OUT/neon-start-log.txt"
  sleep 2
  adb logcat -d -s NeonSignal:* | tail -n 3 > "$OUT/player-log.txt"
  pshot player-film
  # (the age rating stands top left for its first seconds)
  adb logcat -d -s NeonMoments:* | grep "advisory" | tail -n 1 >> "$OUT/player-log.txt"
  grep -q "advisory: " "$OUT/player-log.txt" || echo "::warning::the film's start never said its age rating"
  # The emulator takes a second or two per key, longer than the controls wait while the film
  # plays: the walk through the buttons runs paused (paused, the controls stay). Controls open
  # with the focus on the line (OK plays and pauses there, as on Apple TV)
  adb shell input keyevent DPAD_UP; sleep 2.5
  pshot player-controls
  adb shell input keyevent DPAD_CENTER; sleep 2
  pshot player-paused
  adb shell input keyevent DPAD_UP; sleep 1.2
  adb shell input keyevent DPAD_RIGHT; sleep 1.5
  pshot player-button-cc
  adb shell input keyevent DPAD_CENTER; sleep 2.5
  pshot player-subtitles
  adb shell input keyevent BACK; sleep 2
  adb shell input keyevent DPAD_RIGHT; sleep 1.5
  adb shell input keyevent DPAD_CENTER; sleep 2.5
  adb shell input keyevent BACK; sleep 2
  adb shell input keyevent DPAD_DOWN; sleep 1.5
  # (the seek picture of that spot is decoded on the side meanwhile; a step back and forth
  # keeps the scrub open and lands on the picture already made. All in one shell, keys given
  # together: one adb call per key took over 2.5 s on a busy emulator, the scrub closed between
  # them and the shot showed a fresh scrub that had gone nowhere, no time pill, runs 640/646)
  adb shell 'input keyevent 22 22 22 22; sleep 1.0; input keyevent 21 22'; sleep 0.5
  pshot player-scrub
  # Playing again (OK on the line), then left alone: the controls go, and Right alone brings
  # only the bar
  adb shell input keyevent DPAD_CENTER; sleep 8
  adb shell input keyevent DPAD_RIGHT; sleep 0.8
  adb shell input keyevent DPAD_RIGHT; sleep 1
  pshot player-seekbar
  # The number keys jump through the film: 5 to its middle, said in the notice (a bare cap, so
  # the numbered shots after it keep their numbers)
  sleep 2.5
  adb shell input keyevent 12; sleep 1.4
  adb exec-out screencap -p > "$OUT/player-number-key.png"
  sleep 3
  # Paused and left alone for ten seconds: the pause screen over the dimmed frame; then the
  # Picture and sound panel (Up out of it, Up to the buttons, along to the last but one)
  adb logcat -c
  adb shell input keyevent DPAD_CENTER; sleep 6
  # (the frame it stopped on shrinks to a print, slowed down to be caught on its way)
  adb shell settings put global animator_duration_scale 9
  for i in $(seq 1 40); do adb logcat -d -s NeonFilm:* | grep -q "pause print: [0-9]" && break; sleep 0.25; done
  slow_caps slow-print 5
  adb shell settings put global animator_duration_scale 0; sleep 3
  pshot player-pause-info
  # Left standing for minutes (seconds here) it is an interval: the house lights come up over it
  adb shell am start -n "$PKG/com.lumera.app.MainActivity" --el nt_interval 4000 > /dev/null 2>&1
  for i in $(seq 1 24); do adb logcat -d -s NeonMoments:* | grep -q "interval: the house" && break; sleep 0.5; done
  sleep 3
  adb exec-out screencap -p > "$OUT/player-interval.png"
  adb logcat -d -s NeonMoments:* | grep -q "interval: the house" || echo "::warning::A long pause never became an interval"
  # Up keeps the print in the album and the pause screen stays (a bare cap, logged); Up again is the
  # controls, as ever
  adb shell input keyevent DPAD_UP; sleep 2.5
  adb exec-out screencap -p > "$OUT/player-pause-kept.png"
  adb logcat -d -s NeonFilm:* | grep "pause print" | tail -n 3 > "$OUT/pause-print-log.txt"
  grep -q "pause print: kept in the album, YES" "$OUT/pause-print-log.txt" || echo "::warning::Up on the pause screen kept no print in the album"
  adb shell input keyevent DPAD_UP; sleep 2
  adb shell input keyevent DPAD_UP; sleep 1.2
  for k in 1 2 3; do adb shell input keyevent DPAD_RIGHT; sleep 0.8; done
  adb shell input keyevent DPAD_CENTER; sleep 2.5
  pshot player-tools
  # Sound to: down to its row ("Sound to · TV") and OK: the Control Center's sound page opens
  # over the film, its devices and Pair new (a bare cap); Back closes it, as Back closed the panel
  if focus_seek "Sound to" DPAD_DOWN 6; then
    key DPAD_CENTER; sleep 2.5
    adb exec-out screencap -p > "$OUT/player-sound-to.png"
    adb logcat -d -s NeonFilm:* | grep "sound to:" | tail -n 2 > "$OUT/player-sound-to-log.txt"
    grep -q "sound to:" "$OUT/player-sound-to-log.txt" || echo "::warning::OK on Sound to did nothing"
  else
    echo "::warning::Picture & sound shows no Sound to row"
  fi
  adb shell input keyevent BACK; sleep 1.5
  # ...and played on: the lights go down and the film goes on from a few seconds before
  adb logcat -c
  adb shell settings put global animator_duration_scale 6; sleep 0.5
  adb shell input keyevent MEDIA_PLAY; slow_caps slow-interval 3
  adb shell settings put global animator_duration_scale 0
  adb logcat -d -s NeonMoments:* | grep "interval" | tail -n 2 > "$OUT/interval-log.txt"
  grep -q "interval over" "$OUT/interval-log.txt" || echo "::warning::Played on after an interval the film did not go back a little"
  adb logcat -d | grep -iE "PlaybackException|ExoPlayerImpl|MediaCodecRenderer|ExoPlayerBackend|Codec.*error|NeonSignal|SeekThumbnailer" | tail -n 60 > "$OUT/player-errors.txt"
  sleep 3
  record_end player-controls
  adb shell input keyevent BACK; sleep 1.5
  adb shell input keyevent BACK; sleep 2
  # The player's moments a loose file never has (OS test hook): Skip intro early, Up next after
  adb logcat -c
  adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_play "'http://localhost:8090/Tokyo%20Nights.mp4'" --ez nt_preview true > /dev/null 2>&1
  for i in $(seq 1 60); do adb logcat -d -s NeonStart:* | grep -q "done" && break; sleep 1; done
  sleep 3
  pshot player-skip-intro
  # Up next from 30 s into the film (the hook's own clock is the film's position)
  for i in $(seq 1 40); do adb logcat -d -s NeonPreview:I | grep -q "up next" && break; sleep 1; done
  sleep 3
  pshot player-up-next
  adb shell input keyevent BACK; sleep 1.5
  adb shell input keyevent BACK; sleep 2
  # Picked up again (the hook starts the file at 2:00, as a title with progress): Start over waits
  # bottom right for a few seconds; then "Still watching?" as at the end of a third episode in a row
  moment() { local i; for i in $(seq 1 "$2"); do adb logcat -d -s NeonMoments:I | grep -q "$1" && return 0; sleep 1; done; return 1; }
  adb logcat -c
  # (played as an episode, S2 E4, so the player's episode line shows: the series' name small over
  # the episode's own, large)
  adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_play "'http://localhost:8090/Tokyo%20Nights.mp4'" --es nt_episode "'S2:E4 - The Neon Bridge'" --el nt_resume_at 120000 > /dev/null 2>&1
  for i in $(seq 1 60); do adb logcat -d -s NeonStart:* | grep -q "done" && break; sleep 1; done
  moment "start over offered" 20 || echo "::warning::the player never offered Start over"
  # (a film picked up again is read from its minute, not from its start first)
  adb logcat -d -s NeonMotion:I | grep "film: opened at" | tail -n 1 | cut -d: -f4- | tee "$OUT/film-resumed-log.txt"
  grep -q "opened at 120 s" "$OUT/film-resumed-log.txt" || fail "a film left at two minutes was not opened there"
  sleep 1.5
  pshot player-start-over
  adb shell input keyevent BACK; sleep 1.5
  adb shell input keyevent BACK; sleep 2
  # Left days ago: its last seconds run up small in the dark with the day they were seen, then the
  # picture grows whole where it was left (slowed down to be caught); paused there, Down goes in among
  # the faces, and the one in focus says where this profile has seen them (the tickets' titles)
  adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_tab watchlist --ez nt_tickets true > /dev/null 2>&1
  for i in $(seq 1 20); do screen_has "Watched lately" && break; sleep 1; done
  sleep 2
  adb logcat -c
  adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_play "'http://localhost:8090/Tokyo%20Nights.mp4'" --el nt_resume_at 200000 --ez nt_runup true > /dev/null 2>&1
  for i in $(seq 1 60); do adb logcat -d -s NeonStart:* | grep -q "done" && break; sleep 1; done
  if moment "run-up: small till" 20; then
    sleep 3
    adb exec-out screencap -p > "$OUT/player-run-up.png"
    adb shell settings put global animator_duration_scale 8
    moment "run-up: whole from" 60 && slow_caps slow-run-up 4
    adb shell settings put global animator_duration_scale 0
    sleep 3
    adb exec-out screencap -p > "$OUT/player-run-up-whole.png"
  fi
  adb logcat -d -s NeonMoments:I | grep "run-up" | tail -n 4 > "$OUT/run-up-log.txt"
  grep -q "run-up: whole from" "$OUT/run-up-log.txt" || echo "::warning::A film left days ago took no run-up"
  adb shell input keyevent MEDIA_PAUSE; sleep 14
  adb shell input keyevent DPAD_DOWN
  moment "who is it: " 8 || echo "::warning::Down on the pause screen did not go in among the faces"
  sleep 4
  adb exec-out screencap -p > "$OUT/player-who.png"
  adb shell input keyevent DPAD_RIGHT; sleep 3
  adb exec-out screencap -p > "$OUT/player-who-next.png"
  # (OK goes on among their titles, and on one of them keeps it for later; Back is the face again)
  adb shell input keyevent DPAD_CENTER; sleep 1
  adb shell input keyevent DPAD_RIGHT; sleep 1
  adb shell input keyevent DPAD_RIGHT; sleep 2
  adb exec-out screencap -p > "$OUT/player-who-title.png"
  adb shell input keyevent DPAD_CENTER
  moment "kept for later" 8 || echo "::warning::A title met among the faces was not kept for later"
  sleep 1
  adb exec-out screencap -p > "$OUT/player-who-kept.png"
  adb shell input keyevent DPAD_CENTER
  moment "off the list" 8 || echo "::warning::A title met among the faces did not come off the Watchlist again"
  adb logcat -d -s NeonMoments:I | grep "who is it" | tail -n 8 > "$OUT/who-log.txt"
  adb shell input keyevent BACK; sleep 1.5
  adb exec-out screencap -p > "$OUT/player-who-back.png"
  adb shell input keyevent BACK; sleep 1.5
  adb exec-out screencap -p > "$OUT/player-who-left.png"
  adb shell input keyevent DPAD_CENTER; sleep 2
  adb shell input keyevent BACK; sleep 1.5
  adb shell input keyevent BACK; sleep 2
  adb logcat -c
  adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_play "'http://localhost:8090/Tokyo%20Nights.mp4'" --ez nt_still true > /dev/null 2>&1
  for i in $(seq 1 60); do adb logcat -d -s NeonStart:* | grep -q "done" && break; sleep 1; done
  moment "still watching asked" 20 || echo "::warning::the player never asked Still watching?"
  sleep 2
  pshot player-still-watching
  adb shell input keyevent BACK; sleep 2
  adb shell input keyevent BACK; sleep 2
  # A film's scenes: Down on the line opens ten stills along the film, the one playing in focus
  adb logcat -c
  adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_play "'http://localhost:8090/Tokyo%20Nights.mp4'" > /dev/null 2>&1
  for i in $(seq 1 60); do adb logcat -d -s NeonStart:* | grep -q "done" && break; sleep 1; done
  sleep 3
  adb shell input keyevent DPAD_UP; sleep 2.5
  adb shell input keyevent DPAD_DOWN
  moment "scenes opened" 8 || echo "::warning::Down on a film's line never opened its scenes"
  for i in $(seq 1 40); do adb logcat -d -s NeonMoments:I | grep -q "scenes: " && break; sleep 1; done
  sleep 1.5
  pshot player-scenes
  { adb logcat -d -s NeonMoments:I | grep "scene" | tail -n 3
    # (why a still is missing: the side decoder's own words, its stack when it gave up)
    adb logcat -d -s SeekThumbnailer:* | tail -n 30; } > "$OUT/scenes-log.txt"
  adb shell input keyevent BACK; sleep 2
  adb shell input keyevent BACK; sleep 2
  adb shell input keyevent BACK; sleep 2
  # Subtitles from a phone: the subtitle menu's "From your phone" shows its code; the runner
  # stands in for the phone and sends a file to the address the code holds (logged for the test
  # file only); the player adds it from where the film is and turns it on
  adb logcat -c
  adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_play "'http://localhost:8090/Tokyo%20Nights.mp4'" > /dev/null 2>&1
  for i in $(seq 1 60); do adb logcat -d -s NeonStart:* | grep -q "done" && break; sleep 1; done
  sleep 2
  adb shell input keyevent DPAD_UP; sleep 2.5
  adb shell input keyevent DPAD_CENTER; sleep 2
  adb shell input keyevent DPAD_UP; sleep 1.2
  adb shell input keyevent DPAD_RIGHT; sleep 1.5
  adb shell input keyevent DPAD_CENTER; sleep 2.5
  adb shell input keyevent DPAD_DOWN; sleep 1.2
  adb shell input keyevent DPAD_CENTER
  for i in $(seq 1 15); do adb logcat -d -s NeonSubs:I | grep -q "phone page" && break; sleep 1; done
  sleep 1.5
  pshot player-subtitles-phone
  page=$(adb logcat -d -s NeonSubs:I | grep -o "phone page :[0-9]*/[a-z0-9]*" | tail -n 1 | sed 's/phone page ://')
  if [ -n "$page" ]; then
    printf '1\r\n00:00:00,000 --> 01:00:00,000\r\nSent from the phone, on the TV now\r\n' > /tmp/phone-sub.srt
    adb forward tcp:18095 "tcp:${page%%/*}" > /dev/null 2>&1
    curl -s -m 15 -X POST --data-binary @/tmp/phone-sub.srt "http://127.0.0.1:18095/${page#*/}/subtitle?name=Tokyo.Nights.en.srt" > "$OUT/phone-subs-answer.txt" 2>&1
    adb forward --remove tcp:18095 > /dev/null 2>&1
    for i in $(seq 1 15); do adb logcat -d -s NeonSubs:I | grep -q "phone subtitle added" && break; sleep 1; done
    sleep 4
    pshot player-subtitles-phone-on
  else
    echo "::warning::the subtitle menu never showed the phone's code"
  fi
  { adb logcat -d -s NeonSubs:* | tail -n 8
    # (the player's own error when the file stopped it, CI film run 523's "failed runtime check")
    adb logcat -d | grep -E -A 12 "ExoPlayerImplInternal|Playback error|PlaybackException" | head -n 40; } > "$OUT/phone-subs-log.txt"
  grep -q "phone subtitle added: true" "$OUT/phone-subs-log.txt" || echo "::warning::a subtitle file from the phone never came on"
  # (and the film plays on under it: it was opened again for the file; speed critic, round 31)
  grep -q "beside the film: [1-9]" "$OUT/phone-subs-log.txt" || echo "::warning::a subtitle file from the phone opened the film again"
  adb shell input keyevent BACK; sleep 2
  adb shell input keyevent BACK; sleep 2
  # A film's credits (the hook starts the file at 5:30 of its 6:00, the end's 95 % a few seconds
  # on): the film steps into the corner over "More like this", the first poster in focus
  adb logcat -c
  adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_play "'http://localhost:8090/Tokyo%20Nights.mp4'" --el nt_resume_at 330000 > /dev/null 2>&1
  for i in $(seq 1 60); do adb logcat -d -s NeonStart:* | grep -q "done" && break; sleep 1; done
  moment "film end shown" 30 || echo "::warning::a film's end never offered More like this"
  sleep 2.5
  # Up from the row: "How was it?" beside the film; Right and OK say "Love it" (cyan, kept for
  # the profile's own rows, and Trakt's when linked)
  key DPAD_UP; sleep 0.6
  key DPAD_RIGHT; sleep 0.5
  key DPAD_CENTER; sleep 1.2
  pshot player-film-end
  adb logcat -d -s NeonMoments:I | grep "film end" | tail -n 4 > "$OUT/film-end-log.txt"
  adb logcat -d -s NeonRatings:I | tail -n 2 >> "$OUT/film-end-log.txt"
  grep -q "rated movie .*: Love it" "$OUT/film-end-log.txt" || echo "::warning::the film's end never took a rating"
  adb shell input keyevent BACK; sleep 2
  adb shell input keyevent BACK; sleep 2
  # The print kept in the pause lies on the film's page after its round buttons (the test film stands
  # in for Dune: Part Two), and OK on it plays from there (bare caps, logged)
  adb logcat -c
  open_title movie tt15239678 "Dune: Part Two"
  if page_ready 30; then
    sleep 4
    adb exec-out screencap -p > "$OUT/page-film-print.png"
    if focus_seek "Your print" DPAD_RIGHT 9; then
      sleep 1; adb exec-out screencap -p > "$OUT/page-film-print-focus.png"
      key DPAD_CENTER; sleep 9
      adb exec-out screencap -p > "$OUT/page-film-print-playing.png"
      adb logcat -d -s NeonFilm:* | grep "film print" | tail -n 3 > "$OUT/film-print-log.txt"
      grep -q "film print: play" "$OUT/film-print-log.txt" || echo "::warning::OK on the film's print played nothing"
      key BACK; sleep 1.5; key BACK; sleep 2
    else echo "::warning::the print kept in the pause was not on the film's page"; fi
  fi
else
  echo "no test film" > "$OUT/player-log.txt"
fi
fi
if piece b4; then
[ "$PART" = b4 ] && step=85
# (on a runner of its own: the channels for the film home's "On TV now", which part b2 leaves behind)
if [ "$PART" = b4 ]; then
  iptv_make; iptv_up
  kill "$IPTV" 2> /dev/null; adb reverse --remove tcp:8091 > /dev/null 2>&1
fi
if [ -f "film/Tokyo Nights.mp4" ]; then
  # Back into the app after a film (Adrian 26 Dec, the TCL: a film played, Home, the app opened
  # again from its tile, and the screen stayed dark): a film playing, Home, then the app's own
  # launcher intent as a tile sends it, twice (a few seconds later, and past the 2 min that bring the intro back)
  reenter() {
    adb logcat -c
    # (kept in the history under a test id: a loose file has none and is never kept, and the
    # Watchlist's Watched lately below shows this film)
    adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_play "'http://localhost:8090/Tokyo%20Nights.mp4'" --es nt_play_id ci:tokyo-nights > /dev/null 2>&1
    for i in $(seq 1 60); do adb logcat -d | grep -q "NeonStart.*done\|first frame\|onRenderedFirstFrame\|FIRST_FRAME" && break; sleep 1; done
    sleep 6
    pshot "reenter-$1-playing"
    # (the TV may take the app's screen down while it is away, to free memory: it comes back from its
    # saved state, Who's watching first; "Don't keep activities" does that on every leave. am kill
    # can't: on the TV Neon Home is the same process, and in CI it never killed it)
    [ "${3:-}" = kill ] && adb shell settings put global always_finish_activities 1
    adb shell input keyevent HOME; sleep "$2"
    pshot "reenter-$1-home"
    adb shell am start -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER -f 0x10200000 -n "$PKG/com.lumera.app.MainActivity" > /dev/null 2>&1
    sleep 8
    pshot "reenter-$1-back"
    [ "${3:-}" = kill ] && adb shell settings put global always_finish_activities 0
    ui_dump /sdcard/re.xml > /dev/null 2>&1
    adb shell cat /sdcard/re.xml 2>/dev/null > "$OUT/reenter-$1-back.xml"
    adb shell dumpsys activity activities 2>/dev/null | grep -E "mResumedActivity|topResumedActivity|ResumedActivity" | head -n 3 > "$OUT/reenter-$1.txt"
    local texts; texts=$(grep -o 'text="[^"]\+"' "$OUT/reenter-$1-back.xml" | head -n 12 | tr '\n' ' ')
    echo "on screen: $texts" >> "$OUT/reenter-$1.txt"
    adb logcat -d -b crash > "$OUT/reenter-$1-crash.txt" 2>&1
    adb logcat -d | grep -E "MainActivity|NeonFilms|ExoPlayer|AndroidRuntime|Profile|NeonStart|Choreographer" | tail -n 80 >> "$OUT/reenter-$1.txt"
    # the profile picker as the app comes up again: OK on the first face, then the films should show
    if grep -q "Who.s watching" "$OUT/reenter-$1-back.xml"; then
      adb shell input keyevent DPAD_CENTER; sleep 6
      pshot "reenter-$1-picked"
      ui_dump /sdcard/re.xml > /dev/null 2>&1
      adb shell cat /sdcard/re.xml 2>/dev/null > "$OUT/reenter-$1-picked.xml"
      texts=$(grep -o 'text="[^"]\+"' "$OUT/reenter-$1-picked.xml" | head -n 12 | tr '\n' ' ')
      echo "after the pick: $texts" >> "$OUT/reenter-$1.txt"
    fi
    # (no words is not yet a black screen: the box's player comes back as the film, paused, with no
    # words over it; the last shot's light tells the two apart, runs 806 and 813)
    if [ -z "$texts" ]; then
      local last yavg
      last=$(ls -t "$OUT"/*-reenter-"$1"-*.png 2>/dev/null | head -n 1)
      yavg=$(ffmpeg -hide_banner -nostdin -i "$last" -vf "scale=64:36,signalstats,metadata=print:key=lavfi.signalstats.YAVG" -f null - 2>&1 | grep -o 'YAVG=[0-9.]*' | head -n 1 | cut -d= -f2)
      if [ "${yavg%.*}" -ge 24 ] 2>/dev/null; then
        echo "back into the app after a film ($1): a picture with no words on it (YAVG $yavg): the film" | tee -a "$OUT/reenter-$1.txt"
      else
        echo "::warning::back into the app after a film ($1): a dark screen with nothing on it (YAVG ${yavg:-?}; $(head -n 2 "$OUT/reenter-$1.txt" | tr '\n' ' '))"
      fi
    fi
    adb shell input keyevent BACK; sleep 1; adb shell input keyevent BACK; sleep 1
  }
  # (with the system's animations on, as on the TV: the app's intro plays again after 2 min away,
  # and the emulator runs with them off)
  adb shell settings put global animator_duration_scale 1
  reenter killed 6 kill
  reenter soon 4
  reenter later 130
  adb shell settings put global animator_duration_scale 0
  # The watchlist's "Watched lately": the test film just seen, saying when; OK held takes it off
  # the list (a bare cap before and after, and the log)
  adb logcat -c
  adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_tab watchlist > /dev/null 2>&1
  sleep 4
  # "Coming up" over it: what records, what it reminds of, what it waits for (the recording of
  # Dune set on its page, the record-every rule's next airing), the first tile in focus
  adb exec-out screencap -p > "$OUT/film-coming-up.png"
  adb logcat -d -s NeonFilm:* | grep "coming up:" | tail -n 2 > "$OUT/coming-up-log.txt"
  # (what is to come was set in part b2, so only a walk of both can tell)
  [ "$PART" = b4 ] || grep -q "coming up: [1-9]" "$OUT/coming-up-log.txt" || echo "::warning::the Watchlist showed nothing coming up"
  # (with nothing coming up the page leaves the remote in the menu: Right is into the page)
  [ "$PART" = b4 ] && { key DPAD_RIGHT; sleep 0.7; }
  # (opened before anything on it had the focus, the first Down went to the menu, run 1057)
  focus_seek "ADMIT" DPAD_DOWN 4 || { key DPAD_RIGHT; sleep 1; focus_seek "ADMIT" DPAD_DOWN 4; }
  sleep 1.2
  adb exec-out screencap -p > "$OUT/film-watched.png"
  # (OK held on a ticket asks what about it: with whom it was seen, or off the list, the last line)
  hold_keys 23 1.4; sleep 2
  adb exec-out screencap -p > "$OUT/film-ticket-menu.png"
  focus_seek "Clear from" DPAD_DOWN 8 || echo "::warning::the ticket's menu has no Clear from Watched lately"
  key DPAD_CENTER
  adb exec-out screencap -p > "$OUT/film-watched-forgot.png"
  # ... and OK while its notice stands (6 s) puts it back: Undo (a bare cap, and the log; at once, it
  # had gone before the log was read, runs 1057 and 1060)
  adb shell input keyevent DPAD_CENTER; sleep 2
  adb logcat -d -s NeonWatched:* | tail -n 4 > "$OUT/watched-log.txt"
  grep -q "forgot " "$OUT/watched-log.txt" || echo "::warning::OK held in Watched lately took nothing off the list"
  adb exec-out screencap -p > "$OUT/film-watched-undo.png"
  adb logcat -d -s NeonWatched:* | grep "undo:" | tail -n 1 >> "$OUT/watched-log.txt"
  grep -q "undo: " "$OUT/watched-log.txt" || echo "::warning::OK on the Watched lately notice undid nothing"
  if [ -z "$LITE" ]; then
  # The film home's "On TV now": after its first row, what is on across the test channels (the
  # match first), a tile in focus and the hero saying the programme; OK tunes the channel (bare
  # caps, and the log). Down from the first row, or Up from a row further down
  # (the test channels' streams again for this step, so the hero's live window has a picture:
  # the server stopped after the Live TV steps, and run 684's window said No picture)
  (cd /tmp/iptv && python3 -m http.server 8091 --bind 127.0.0.1) > /dev/null 2>&1 & IPTV=$!
  adb reverse tcp:8091 tcp:8091 > /dev/null
  adb logcat -c
  adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_tab home > /dev/null 2>&1
  sleep 5
  for k in DPAD_DOWN DPAD_DOWN DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP; do
    adb logcat -d -s NeonFilm:* | grep -q "on tv now: focus" && break
    key "$k"; sleep 1.2
  done
  # (the hero's live window starts once the focus has rested 1.2 s on a tile: room for its frame)
  sleep 3.5
  adb exec-out screencap -p > "$OUT/film-on-tv-now.png"
  adb logcat -d -s NeonLive:* | grep "preview:" | tail -n 2 > "$OUT/on-tv-now-window.txt"
  grep -q "preview: playing" "$OUT/on-tv-now-window.txt" || echo "::warning::the On TV now hero's live window showed no picture"
  if adb logcat -d -s NeonFilm:* | grep -q "on tv now: focus"; then
    key DPAD_CENTER; sleep 4
    adb exec-out screencap -p > "$OUT/film-on-tv-tuned.png"
  fi
  adb logcat -d -s NeonFilm:* | grep "on tv now:" | tail -n 8 > "$OUT/on-tv-now-log.txt"
  grep -q "on tv now: focus" "$OUT/on-tv-now-log.txt" || echo "::warning::the film home showed no On TV now row"
  grep -q "on tv now: tune" "$OUT/on-tv-now-log.txt" || echo "::warning::the film home's On TV now never tuned a channel"
  kill "$IPTV" 2> /dev/null
  adb reverse --remove tcp:8091 > /dev/null 2>&1
  # Picture in picture: from the film app's home, the film's controls' last button, "In the
  # corner", puts it top right and the home comes back under it with the keys; Down and Right
  # walk the rows while it plays on; Play/Pause brings it back full screen; in the corner again,
  # Back held stops it, its place kept (bare caps, and the log). The walk to the button goes in
  # one shell: the controls hide while the film plays, faster than one adb call per key
  adb logcat -c
  adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_tab home > /dev/null 2>&1
  sleep 4
  adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_play "'http://localhost:8090/Tokyo%20Nights.mp4'" > /dev/null 2>&1
  for i in $(seq 1 60); do adb logcat -d -s NeonStart:* | grep -q "done" && break; sleep 1; done
  sleep 3
  corner() { adb shell 'input keyevent 19; sleep 1.5; input keyevent 19; sleep 1.0; input keyevent 22 22 22 22 22 22; sleep 1.0; input keyevent 23'; }
  corner; sleep 3.5
  adb exec-out screencap -p > "$OUT/player-corner.png"
  key DPAD_DOWN DPAD_RIGHT; sleep 1.5
  adb exec-out screencap -p > "$OUT/player-corner-browse.png"
  # (4 s without a key: the keys leave, the picture alone with its name and progress line)
  sleep 4.5
  adb exec-out screencap -p > "$OUT/player-corner-rest.png"
  key MEDIA_PLAY_PAUSE; sleep 2.5
  adb exec-out screencap -p > "$OUT/player-corner-full.png"
  sleep 5
  corner; sleep 3.5
  hold_keys 4 1.2; sleep 1.5
  adb exec-out screencap -p > "$OUT/player-corner-stopped.png"
  adb logcat -d -s NeonMoments:I | grep "corner film" | tail -n 10 > "$OUT/corner-log.txt"
  grep -q "nothing on the page took the focus" "$OUT/corner-log.txt" && echo "::warning::with the film in the corner nothing on the page took the focus"
  grep -q "playing in the corner" "$OUT/corner-log.txt" || echo "::warning::the player's In the corner button never put the film in the corner"
  grep -q "corner film: full screen" "$OUT/corner-log.txt" || echo "::warning::Play/Pause never brought the corner film back full screen"
  grep -q "stopped (Back held)" "$OUT/corner-log.txt" || echo "::warning::Back held never stopped the corner film"
  grep -q "notice stopped at" "$OUT/corner-log.txt" || echo "::warning::the stopped corner film said nothing of where it stood"
  key BACK; sleep 1
  fi
fi
# Watched lately's tickets (nt_tickets puts four titles of other days in the history: last of all,
# they would give the film home a row the steps above don't count on): the first in focus, then the
# second, one left midway with its stub on
adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_tab watchlist --ez nt_tickets true > /dev/null 2>&1
sleep 8
# (Down from the start row lands on the card under it, the year)
key DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN; sleep 2
# (the year by its name: where in the row Down lands follows what stands above it, runs 1023 and 1027)
focus_seek "Tokyo Nights" DPAD_RIGHT 3 || focus_seek "Tokyo Nights" DPAD_LEFT 3 || echo "::warning::the first ticket never had the focus"
shot watchlist-tickets
# (what OK held on one asks: a word for it, with whom it was seen; the year stands first, a step to its left)
hold_keys 23 1.4; sleep 1.5
adb exec-out screencap -p > "$OUT/watchlist-ticket-ask.png"
# (a word for it: the second one hangs over the ticket, then comes down on it)
key DPAD_CENTER; sleep 2.5
key DPAD_RIGHT; sleep 1.5
adb exec-out screencap -p > "$OUT/ticket-word-held.png"
adb shell input keyevent DPAD_CENTER; sleep 0.25
adb exec-out screencap -p > "$OUT/ticket-word-down.png"
sleep 2
adb exec-out screencap -p > "$OUT/ticket-word-on.png"
adb logcat -d -s NeonWatched:* NeonFilm:* | grep -E "stamped|a word for it|window lights" | tail -n 4 > "$OUT/ticket-word.txt"
grep -q "stamped: Funny" "$OUT/ticket-word.txt" || echo "::warning::the ticket was not stamped with its word"
focus_seek "YOUR 20" DPAD_LEFT 2 || echo "::warning::the year never had the focus"
# (the row's first card in December and January: the year, its city's lights coming on, a month, a
# title in it, then Back)
if [ "$(adb shell date +%m | tr -dc 0-9)" = 12 ] || [ "$(adb shell date +%m | tr -dc 0-9)" = 01 ]; then
  adb shell settings put global animator_duration_scale 6; sleep 0.5
  adb shell input keyevent DPAD_CENTER; slow_caps slow-year 5
  adb shell settings put global animator_duration_scale 0; sleep 2
  key DPAD_LEFT DPAD_LEFT; sleep 1.5
  shot year-month
  key DPAD_UP DPAD_RIGHT; sleep 1.5
  shot year-title
  key DPAD_CENTER; sleep 6
  shot year-title-page
  key BACK; sleep 3
  shot year-back
  key BACK; sleep 2
  focus_seek "YOUR 20" DPAD_RIGHT 0 || echo "::warning::the year put away left the focus elsewhere"
fi
focus_seek "Tokyo Nights" DPAD_RIGHT 3
shot watchlist-ticket-stub
# (its page: Resume says where it was left, in the colours of what was seen; a bare cap)
key DPAD_CENTER; sleep 9
adb exec-out screencap -p > "$OUT/page-resume-colours.png"
key BACK; sleep 3
focus_seek "Tokyo Nights" DPAD_RIGHT 0 || echo "::warning::Back from a ticket's page did not land on the ticket"
# (the match left midway: its two teams' colours, the score as it stood, and what OK asks)
if focus_seek "Lule" DPAD_RIGHT 5 || focus_seek "Lule" DPAD_LEFT 5; then
  sleep 1; adb exec-out screencap -p > "$OUT/ticket-match.png"
  key DPAD_CENTER; sleep 2
  adb exec-out screencap -p > "$OUT/ticket-match-ask.png"
  key BACK; sleep 1.5
else
  echo "::warning::the match left midway had no ticket"
fi
# (two titles Sara folded the corner of: their row on the film home, the page with its corner and whose
# hand it was, smooth the next time; then OK held on another folds one's own)
adb logcat -c
adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_tab home --ez nt_folds true > /dev/null 2>&1; sleep 9
key DPAD_RIGHT; sleep 1
# (Down keeps to its column, so the row's second title or its first)
# (the rows a moment later than the rail on a slow machine: into them once more)
# (found once it is not sought again: run 1213's second look read a dump with nothing in focus and walked past it)
if { focus_seek "The Bear" DPAD_DOWN 4 || { key DPAD_UP DPAD_UP DPAD_UP DPAD_UP; sleep 6; key DPAD_RIGHT; sleep 1.5; focus_seek "The Bear" DPAD_DOWN 4; }; } && { key DPAD_LEFT; sleep 1; focus_seek "Arrival" DPAD_LEFT 1; }; then
  sleep 1.5; adb exec-out screencap -p > "$OUT/fold-row.png"
  adb shell settings put global animator_duration_scale 5; sleep 0.5
  adb shell input keyevent DPAD_CENTER; sleep 3; slow_caps slow-fold 4
  adb shell settings put global animator_duration_scale 0; sleep 6
  adb exec-out screencap -p > "$OUT/fold-page.png"
  key BACK; sleep 4
  adb exec-out screencap -p > "$OUT/fold-row-after.png"
  key DPAD_DOWN; sleep 1.5; key DPAD_RIGHT; sleep 1.5
  hold_keys 23 1.4; sleep 2
  focus_seek "Fold its corner" DPAD_DOWN 5 || echo "::warning::the title menu had no corner to fold"
  adb exec-out screencap -p > "$OUT/fold-menu.png"
  adb shell settings put global animator_duration_scale 3; sleep 0.5
  adb shell input keyevent DPAD_CENTER; slow_caps slow-folding 3
  adb shell settings put global animator_duration_scale 0; sleep 2
  adb exec-out screencap -p > "$OUT/fold-mine.png"
else
  adb exec-out screencap -p > "$OUT/fold-row.png"
  echo "::warning::the film home had no row of folded corners"
fi
adb logcat -d -s TitleMenu:* | grep -E "fold|corner" | tail -n 6 > "$OUT/fold-log.txt"
# (one of this profile's own that Sara has answered: the corner in her colour, her word on its page)
open_title movie tt0816692 "Interstellar"
page_ready 20 || true
sleep 2.5; adb exec-out screencap -p > "$OUT/fold-answer.png"
key BACK; sleep 2
grep -q "page corner: another" "$OUT/fold-log.txt" || echo "::warning::the folded title's page never showed its corner"
grep -q "folded: " "$OUT/fold-log.txt" || echo "::warning::holding OK never folded a corner"
# (three titles called Beautiful: the search offers them, in one's own word)
adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_search dune > /dev/null 2>&1; sleep 6
for i in 1 2 3 4; do adb shell input keyevent DEL; sleep 0.4; done; sleep 5
key DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT; key DPAD_UP; sleep 0.5
if focus_seek "Beautiful" DPAD_UP 3 || focus_seek "Beautiful" DPAD_LEFT 3; then
  adb exec-out screencap -p > "$OUT/search-called.png"
  key DPAD_CENTER; sleep 4
  adb exec-out screencap -p > "$OUT/search-called-found.png"
  # (one of them: its page carries the word)
  key DPAD_RIGHT; sleep 0.8; key DPAD_CENTER; sleep 9
  adb exec-out screencap -p > "$OUT/page-stamped.png"
  key BACK; sleep 2
else
  echo "::warning::the search never offered the ones called Beautiful"
  adb exec-out screencap -p > "$OUT/search-called.png"
fi
adb logcat -d -s OsSearch:I | grep -E "tonight|called" | tail -n 4 > "$OUT/search-called.txt"
adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_tab watchlist > /dev/null 2>&1; sleep 6
key DPAD_RIGHT; sleep 1
key DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN; sleep 2
focus_seek "Tokyo Nights" DPAD_RIGHT 4 || focus_seek "Tokyo Nights" DPAD_LEFT 4
# (a film seen once, its page never open here, with no network: on what the box keeps of it)
adb shell svc wifi disable; adb shell svc data disable; sleep 4
open_title movie tt0099785 "Home Alone"
# (read ahead from its ticket it is there whole, and only its sources are missing: OK asks for them again)
wait_for "No network right now\\|Look again" 20 || echo "::warning::a film seen before did not say there is no network"
sleep 1.5
adb exec-out screencap -p > "$OUT/page-offline-own.png"
adb shell input keyevent DPAD_CENTER; sleep 0.3
adb exec-out screencap -p > "$OUT/page-offline-looking.png"
sleep 2.5
adb exec-out screencap -p > "$OUT/page-offline-looked.png"
adb logcat -d -s NeonSources:* | grep "look" | tail -n 4 > "$OUT/look-again.txt"
adb shell svc wifi enable; adb shell svc data enable; sleep 4
key BACK; sleep 2
# (a film no add-on has: OK asks them all again, then the button offers to say when it is here; it is
# asked for, a source comes, and the box finds it by itself on Home)
(cd /tmp/addon && python3 -m http.server 8092 --bind 127.0.0.1) > /dev/null 2>&1 & ADDON2=$!
adb reverse tcp:8092 tcp:8092 > /dev/null 2>&1
rm -f /tmp/addon/stream/movie/tt0325980.json
adb logcat -c
open_title movie tt0325980 "Pirates of the Caribbean"
if wait_for "Look again" 30; then
  sleep 1; key DPAD_CENTER; wait_for "Tell me when" 15 || echo "::warning::asked again and with no source, the page did not offer to tell"
  sleep 1; adb exec-out screencap -p > "$OUT/page-tell-me.png"
  key DPAD_CENTER; sleep 1.2
  adb exec-out screencap -p > "$OUT/page-tell-me-on.png"
  sed 's/Dune Part Two 2024/Pirates of the Caribbean 2003/g; s/Dune.Part.Two.2024/Pirates.of.the.Caribbean.2003/g' /tmp/addon/stream/movie/tt15239678.json > /tmp/addon/stream/movie/tt0325980.json
else
  echo "::warning::a film with no source did not say Look again"
fi
key BACK; sleep 2
# (Home's first paint stands still for many seconds on the emulator: Android is not to put the app away for it)
adb shell am set-debug-app --persistent "$PKG" > /dev/null 2>&1
# (after it: it ends the app, and what it was told to ask at once went with it, runs 1164 and 1170)
adb shell am start -n "$PKG/com.lumera.app.MainActivity" --ez nt_here true > /dev/null 2>&1; sleep 3
# The morning after: last night's ticket among Home's widgets (nt_stub: the last one seen, whatever
# the hour), then with the focus on it (two bare caps, logged)
adb shell am start -n "$PKG/com.lumera.app.MainActivity" --ez nt_stub true > /dev/null 2>&1
sleep 2
# (the box's Home itself: in this part the Home key is still the emulator's own launcher)
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" > /dev/null 2>&1
for i in $(seq 1 30); do adb logcat -d -s NeonFilm:* | grep -q "morning stub: " && break; sleep 1; done
for i in $(seq 1 30); do adb logcat -d -s NeonFilm:* | grep -q "when it's here: Pirates.* is here" && break; sleep 1; done
sleep 6
adb exec-out screencap -p > "$OUT/home-morning-stub.png"
# (the first Down lifts Home so the widgets stand whole, the next goes to them)
# (Home's first paint holds the emulator's software GL for 15 s: a key pressed into it stood unanswered
# for so long that the system put the app away, and Google's launcher took the pictures, runs 1063-1097)
for i in $(seq 1 8); do
  n=$(adb logcat -d -s NeonHealth:* | grep -c "STALL")
  sleep 6
  [ "$(adb logcat -d -s NeonHealth:* | grep -c "STALL")" = "$n" ] && [ "$i" -ge 4 ] && break
done
# (slowed down from before the first Down: with no time at all in its moves the name had lit and gone as the
# card first stood whole)
adb shell settings put global animator_duration_scale 5; sleep 0.5
key DPAD_DOWN; sleep 4
adb exec-out screencap -p > "$OUT/home-morning-stub-lifted.png"
# (the next stands on the film that came: whole for the first time, its name lights, once)
adb shell input keyevent DPAD_DOWN; sleep 0.6; slow_caps slow-here 9
adb shell settings put global animator_duration_scale 0; sleep 3
adb exec-out screencap -p > "$OUT/home-morning-stub-focus.png"
# (beside it the match left midway, its stub face down: OK turns the result over. The film that came
# stands first, so the ticket is the second and the match on the line under them)
key DPAD_DOWN; sleep 2
adb exec-out screencap -p > "$OUT/home-covered-match.png"
key DPAD_CENTER; sleep 1.5
adb exec-out screencap -p > "$OUT/home-covered-turned.png"
adb logcat -d -s NeonFilm:* | grep "covered match" | tail -n 4 > "$OUT/covered-match-log.txt"
grep -q "covered match: " "$OUT/covered-match-log.txt" || echo "::warning::the match left midway never came to Home"
# (and the film that came: the first card of them all; OK opens its page, which has a source now)
key DPAD_UP; sleep 2.5
adb exec-out screencap -p > "$OUT/home-its-here.png"
key DPAD_CENTER; sleep 24
adb exec-out screencap -p > "$OUT/home-its-here-page.png"
adb logcat -d -s NeonFilm:* | grep "when it's here" | tail -n 6 > "$OUT/its-here-log.txt"
grep -q "is here, " "$OUT/its-here-log.txt" || echo "::warning::the source that came was never found"
grep -q "here: open " "$OUT/its-here-log.txt" || echo "::warning::OK on It's here opened nothing"
adb shell am clear-debug-app > /dev/null 2>&1
kill "$ADDON2" 2> /dev/null || true
adb logcat -d -s NeonFilm:* | grep "morning stub" | tail -n 3 > "$OUT/morning-stub-log.txt"
# (what fell, if anything did: the crash log whole, the app's own and the system's)
adb logcat -d -b crash 2>/dev/null | tail -n 160 > "$OUT/crash-log.txt"
grep -qE "Process:|>>> " "$OUT/crash-log.txt" && echo "::warning::something crashed: $(grep -m1 -E "Process:|>>> " "$OUT/crash-log.txt" | cut -c1-160) (crash-log.txt)"
grep -q "morning stub: " "$OUT/morning-stub-log.txt" || echo "::warning::last night's ticket never came to Home"
fi
[ -n "${SRV:-}" ] && { adb reverse --remove tcp:8090 > /dev/null 2>&1; kill "$SRV" 2> /dev/null; }
key HOME; sleep 2
fi

if want c || want m; then
# The box is marked for the YouTube test hooks that change what plays or who is at a party (the
# app ignores them on any other box: its YouTube screen is exported)
adb shell setprop debug.neon.ci 1 > /dev/null 2>&1 || true
# (a bigger log, so the YouTube steps' last checks still find what their first steps wrote)
adb logcat -G 16M > /dev/null 2>&1 || true
# YouTube's stand-in (yt-standin.sh, made by the workflow for this part): Adrian's Ice Lake and
# Deep Blue films as one "video" with a storyboard and English subtitles, served on 8091 and handed
# to the app with its first opening, so every video and song below really plays (YouTube sends a
# cloud address no streams: every player shot used to be the problem page)
YTS=()
YSRV=""
if [ -f ytstandin/standin.mp4 ]; then
  python3 "$(dirname "$0")/yt-serve.py" ytstandin 8091 > /dev/null 2>&1 & YSRV=$!
  adb reverse tcp:8091 tcp:8091 > /dev/null
  YTS=(--es standin http://localhost:8091/standin.mp4 --es standin_board http://localhost:8091/board.jpg
       --ei standin_each "$(cat ytstandin/each.txt)" --es standin_vtt http://localhost:8091/standin.vtt)
  [ -f ytstandin/short.mp4 ] && YTS+=(--es standin_short http://localhost:8091/short.mp4)
  [ -f ytstandin/song.webm ] && YTS+=(--es standin_song http://localhost:8091/song.webm)
else
  echo "::warning::no YouTube stand-in: the player shots show the cloud's problem page"
fi
# A larger log ring for this part: run 352's player logs pushed the earlier lines out within
# minutes, so counts of "stand-in for" fell back and the Shorts and live steps waited on nothing
adb logcat -G 16M > /dev/null 2>&1 || true
# Plain screencaps while something plays (a uiautomator dump waits for an idle screen that a playing
# video never gives, up to 20 s, and the controls are gone by then)
yshot() { step=$((step + 1)); timeout 30 adb exec-out screencap -p > "$OUT/$(printf "%02d-%s" "$step" "$1").png"; echo "step $1"; ycrash "$1"; yt_wire "$1"; true; }
# (run 713: by the Explore step the box's adb link was new, the pids started low again, and every
# song after it was "Can't play this song" with the stand-in's port gone; each shot now gives the
# port back, starts the stand-in's server and the live log again if they stopped, and says so)
yt_wire() {
  local up
  up=$(timeout 10 adb shell cut -d. -f1 /proc/uptime 2> /dev/null | tr -dc '0-9')
  if [ -n "$up" ] && [ -n "${YT_UP:-}" ] && [ "$up" -lt "$YT_UP" ]; then
    echo "::warning::the box started again by the YouTube step $1 (up ${up} s)"
    # (and the test's own setting and the stand-in, kept only in the app's memory, given again,
    # or the hooks and every video after it go quiet: function critic round 36)
    timeout 10 adb shell setprop debug.neon.ci 1 > /dev/null 2>&1 || true
    timeout 10 adb reverse tcp:8091 tcp:8091 > /dev/null 2>&1 || true
    timeout 15 adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" ${YTS[@]+"${YTS[@]}"} > /dev/null 2>&1 || true
    sleep 6
  fi
  [ -n "$up" ] && YT_UP=$up
  [ -n "${YT_LIVE_PID:-}" ] && yt_live_on
  [ -n "${YSRV:-}" ] || return 0
  kill -0 "$YSRV" 2> /dev/null || { python3 "$(dirname "$0")/yt-serve.py" ytstandin 8091 > /dev/null 2>&1 & YSRV=$!; echo "the stand-in's server started again"; }
  timeout 10 adb reverse --list 2> /dev/null | grep -q "tcp:8091" || { timeout 10 adb reverse tcp:8091 tcp:8091 > /dev/null 2>&1; echo "the stand-in's port given to the box again"; }
}
# (run 615: the Library closed the app, a later step's logcat -c wiped the crash, and the run went
# green with a launcher shot; each YouTube shot now looks for a crash since the last one and fails)
ycrash() {
  local c
  c=$(timeout 20 adb logcat -d -b crash 2>/dev/null | grep -A12 "Process: com.neontokyo.os" | head -n 30)
  [ -z "$c" ] && return 0
  printf '%s\n' "$c" > "$OUT/crash-$1.txt"
  adb logcat -c -b crash > /dev/null 2>&1 || true
  fail "the OS app crashed by the YouTube step $1: $(printf '%s' "$c" | grep -m2 -E 'Exception|Error' | tr '\n' ' ' | cut -c1-240)"
}
# The stand-in's plays are counted in a live log of the app's own tag, kept from here to the end of
# the YouTube steps (run 687: even the 16 MB ring was full by the Shorts, so the count fell back,
# and two waits ran out at forty slow dumps of the whole log each, nine minutes that took the part
# past its forty; a live file never loses a line and is read at once)
YT_LIVE="$OUT/.yt-live.log"
adb logcat -T 1 -s NeonYouTube:I > "$YT_LIVE" 2> /dev/null & YT_LIVE_PID=$!
# (and started again, adding on, should it have stopped)
# (the ring's lines from while it was stopped go in first, and no line is written twice, so the
# stand-in's plays are still counted once each)
yt_live_on() {
  kill -0 "$YT_LIVE_PID" 2> /dev/null && return 0
  { cat "$YT_LIVE" 2> /dev/null; timeout 20 adb logcat -d -s NeonYouTube:I 2> /dev/null; } | awk '!seen[$0]++' > "$YT_LIVE.n" && mv "$YT_LIVE.n" "$YT_LIVE"
  adb logcat -T 1 -s NeonYouTube:I 2> /dev/null | awk -v f="$YT_LIVE" 'BEGIN { while ((getline l < f) > 0) seen[l] = 1 } !seen[$0]++ { print; fflush() }' >> "$YT_LIVE" &
  YT_LIVE_PID=$!
  echo "the YouTube steps' live log started again"
}
yt_seen() { grep -c 'stand-in for' "$YT_LIVE" 2> /dev/null || true; }
# (and the steps' own checks read it too, each at once where a dump of the ring took seconds)
# (run 713: the live reader stopped after the Explore step and every check after it read an old
# file; a stopped reader now adds a dump of the ring, each line once, in the order it came)
yt_log() {
  if kill -0 "$YT_LIVE_PID" 2> /dev/null; then cat "$YT_LIVE" 2> /dev/null || true; return 0; fi
  { cat "$YT_LIVE" 2> /dev/null; timeout 20 adb logcat -d -s NeonYouTube:I 2> /dev/null; } | awk '!seen[$0]++' || true
}
# Waits until the stand-in plays the [n]th time (its log line), then a moment for the first frames
standin_wait() { local i; yt_wire wait; for i in $(seq 1 40); do [ "$(yt_seen)" -ge "$1" ] && { sleep "${2:-3}"; return 0; }; sleep 1; done; echo "::warning::the YouTube stand-in never played ($1)"; return 1; }
ytn=$(yt_seen)

if want c; then
# (a piece on a runner of its own: YouTube opened with the stand-in, and two videos seen long
# enough to be in this box's history, which the pages after them list)
if [ "$PART" = c2 ] || [ "$PART" = c3 ]; then
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" ${YTS[@]+"${YTS[@]}"} > /dev/null 2>&1
  sleep 12
  for v in dQw4w9WgXcQ 9bZkp7q19f0; do
    ytn=$(yt_seen)
    adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es video "$v" > /dev/null 2>&1
    [ ${#YTS[@]} -gt 0 ] && standin_wait "$((ytn + 1))" 34
  done
  key BACK; sleep 1; key BACK; sleep 1
fi
if piece c1; then
# YouTube: cards in focus, a tab change out of depth, and a video shrinking into the corner
# while you browse (Back), then growing back (Up from the top of the page)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" ${YTS[@]+"${YTS[@]}"} > /dev/null 2>&1
sleep 6
# ("Hold OK for more" once a card has been rested on, the first three visits: gap critic, 25 Dec)
# (it stands in a card's own line: with a large card leading Home, one step down to the first row)
# (the large card says it too, once: the row's card's own is the one after the step down)
holdlead=0; hinted=0
for i in $(seq 1 8); do yt_log | grep -qE "home leads with (Resume|Next|Live|New|Pick)" && { holdlead=1; hinted=$(yt_log | grep -c "hold hint shown" || true); key DPAD_DOWN; break; }; yt_log | grep -q "hold hint shown" && break; sleep 1; done
for i in $(seq 1 14); do [ "$(yt_log | grep -c "hold hint shown" || true)" -gt "$hinted" ] && break; sleep 1; done
sleep 1
yshot yt-hold-hint
yt_log | grep -q "hold hint shown" || echo "::warning::The first visit's hint about holding OK never showed"
[ "$holdlead" = 1 ] && { key DPAD_UP; sleep 0.8; }
record yt-motion 175
key DPAD_DOWN
quick DPAD_RIGHT DPAD_RIGHT
sleep 1.5
# OK held on a card: what you can do with it (play, listen, queue, save, the channel)
adb shell input keyevent --longpress DPAD_CENTER; sleep 1.5
yshot yt-card-menu
# Home's row of what streams live now (YouTube's Live page in brief), after the Shorts
yt_log | grep "live now:" | tail -n 1 > "$OUT/yt-live-now.txt" || true
grep -qE "live now: [1-9]" "$OUT/yt-live-now.txt" || echo "::warning::Home found nothing streaming live"
key BACK; sleep 1
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es video dQw4w9WgXcQ --es title "'Rick Astley - Never Gonna Give You Up (Official Video)'" --es channel "'Rick Astley'" > /dev/null 2>&1
if [ ${#YTS[@]} -gt 0 ]; then
  ytn=$((ytn + 1)); standin_wait "$ytn" 3
  # (the video opens as itself, with its name for a moment; a key brings the deck: gap critic, 25 Dec)
  key DPAD_DOWN; sleep 0.8
  yshot yt-playing
  # (the frame it stands on, kept: paused, Play says so after a moment, OK held takes it; again takes it back; critic round 79)
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ei controls_hold 40 > /dev/null 2>&1; sleep 1.5
  key MEDIA_PAUSE; sleep 3.5
  yshot yt-frame-hint
  adb shell input keyevent --longpress DPAD_CENTER; sleep 0.5
  yshot yt-frame-kept
  yt_log | grep -qE "frames: .* kept," || echo "::warning::Play held did not keep the frame"
  adb shell input keyevent --longpress DPAD_CENTER; sleep 1
  yt_log | grep -qE "frames: .* let go" || echo "::warning::Play held again did not take the frame back"
  adb shell input keyevent --longpress DPAD_CENTER; sleep 3
  # (the deck let go of again: held on, the scrub's presses walked along its buttons, run 1160)
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ei controls_hold 0 > /dev/null 2>&1; sleep 1
  key MEDIA_PLAY; sleep 1
  # left alone they go after five seconds: the video and nothing over it
  sleep 7
  yshot yt-clear
  # the remote's own Play key on a playing video keeps it playing, only Play/Pause toggles (TV
  # remotes over HDMI-CEC send them apart; function critic rounds 34 and 35)
  rpb=$(yt_log | grep -c "remote play: kept playing" || true)
  adb shell input keyevent 126; sleep 2
  [ "$(yt_log | grep -c "remote play: kept playing" || true)" -gt "$rpb" ] || echo "::warning::The remote's Play key on a playing video did not keep it playing ($(yt_log | grep -E "remote (play|pause)" | tail -n 2 | tr '\n' ' ' | cut -c1-200))"
  # (the deck that key showed goes first: the next arrow is to call up the line, not walk along the buttons)
  sleep 5
else
  sleep 16
  for i in 1 2 3; do
    screen_has "Hoppsan" || break
    echo "YouTube did not answer, try $i"
    key DPAD_CENTER; sleep 16
  done
  shot yt-playing; ycrash yt-playing
fi
# The emulator takes up to nine seconds a key, longer than the controls stay up: they are held up
# (a CI hook) from here through the settings, so one step's presses meet the same controls
hold_controls() { adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ei controls_hold "$1" > /dev/null 2>&1; sleep 1.5; }
hold_controls 40
# Scrubbing: the first press shows the bar on its line, the next two scrub on, and the picture of
# that moment (the storyboard) stands over the bar
# (counted from the device's own time before the keys, not from a count of the whole log: run
# 633's log buffer turned over meanwhile, the count never grew by two, and the shot came 36 s on,
# the picture long gone)
scrub_t0=$(adb shell "date +'%m-%d %H:%M:%S.000'" 2>/dev/null | tr -d '\r')
key DPAD_RIGHT; sleep 1.5
quick DPAD_RIGHT DPAD_RIGHT
# (the shot waits for the last press to land: the picture goes 2 s after it, and with keys taking
# seconds here run 493's shot came after it had gone; looks critic round 10, m-74)
for i in $(seq 1 24); do [ "$(adb logcat -d -T "$scrub_t0" -s YtPlayer:I 2>/dev/null | grep -c "scrub: picture at")" -ge 2 ] && break; sleep 0.5; done
sleep 0.4
yshot yt-scrub
# (run 395's shot had no picture over the bar: what the bar said it showed)
adb logcat -d -s YtPlayer:I | grep -E "scrub:" | tail -n 4 > "$OUT/yt-scrub.txt" 2>&1 || true
# (runs 422 and 435: the keys went to the hidden feed under the player; the player now takes the
# remote back and says so, and the feed says when it swallowed a key)
adb logcat -d -s YtPlayer:W NeonYouTube:W | grep -E "focus:" | tail -n 6 >> "$OUT/yt-scrub.txt" 2>&1 || true
grep -q "went to the hidden feed" "$OUT/yt-scrub.txt" && echo "::warning::A key went to the feed under the player ($(grep "focus:" "$OUT/yt-scrub.txt" | tail -n 2 | tr '\n' ' ' | cut -c1-300))"
grep -q "scrub: picture at" "$OUT/yt-scrub.txt" || echo "::warning::Scrubbing showed no picture over the bar ($(tr '\n' ' ' < "$OUT/yt-scrub.txt" | cut -c1-200))"
sleep 2.5
if [ ${#YTS[@]} -gt 0 ]; then
  # The remote's subtitles button held opens the subtitles (a tap turns them on or off; run 766's
  # taps walked the settings steps on to the next video); English on, then the controls go and the
  # words run over the video
  adb shell input keyevent --longpress 175; sleep 2
  yshot yt-captions
  # (run 548 met "Can't play" here: what the player said, kept)
  adb logcat -d -s NeonYouTube:W NeonYouTube:I | grep -E "player error|captions stopped|stopped \(|problem |sound failed" | tail -n 6 > "$OUT/yt-player-errors.txt" 2>&1 || true
  # (run 601 lost its video here and every settings shot after it showed the problem page: the
  # video is opened again and the step taken again, said as a warning; function critic round 18)
  if screen_has "play this video" || screen_has "stopped playing"; then
    echo "::warning::The player stood on its problem page at the captions step: the video opened again ($(tail -n 2 "$OUT/yt-player-errors.txt" | tr '\n' ' ' | cut -c1-200))"
    adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es video dQw4w9WgXcQ --es title "'Rick Astley - Never Gonna Give You Up (Official Video)'" --es channel "'Rick Astley'" > /dev/null 2>&1
    ytn=$((ytn + 1)); standin_wait "$ytn" 4
    hold_controls 40
    adb shell input keyevent --longpress 175; sleep 2
    step=$((step - 1)); yshot yt-captions
  fi
  key DPAD_DOWN; key DPAD_CENTER; sleep 1.5
  # (back on the CC button: one to the right is the gear, its settings, the quality list)
  key DPAD_RIGHT DPAD_CENTER; sleep 1.5
  yshot yt-settings
  key DPAD_CENTER; sleep 1.5
  yshot yt-quality
  hold_controls 0
  key BACK BACK; sleep 7
  yshot yt-subtitles
  # The words' size, under the subtitles' own panel: one step up (Large) shows over the video as it
  # is picked, then at rest; three more steps go round to the standard size again
  capsize() {
    adb shell input keyevent --longpress 175; sleep 2
    if ! screen_has "Text size"; then adb shell input keyevent --longpress 175; sleep 2; fi
    key DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN
  }
  # (counted from here, the size lines alone: the sample's own "caption size sample" lines and a
  # tail of four cut the Large step off; function critic round 37)
  csb=$(yt_log | grep -cE "caption size (Small|Standard|Large|Larger|Largest|Huge)" || true)
  capsize; key DPAD_CENTER; sleep 1.5
  yshot yt-caption-size
  key BACK; sleep 7
  yshot yt-subtitles-large
  capsize; key DPAD_CENTER DPAD_CENTER DPAD_CENTER; sleep 1
  key BACK; sleep 2
  yt_log | grep -E "caption size (Small|Standard|Large|Larger|Largest|Huge)" | tail -n "+$(( ${csb:-0} + 1 ))" > "$OUT/yt-caption-size.txt" 2>&1 || true
  grep -q "caption size Large" "$OUT/yt-caption-size.txt" || echo "::warning::The subtitles' Text size row did not step to Large"
  grep -q "caption size Standard" "$OUT/yt-caption-size.txt" || echo "::warning::The subtitles' size did not go round to Standard again"
  # (OK on the subtitles' button turns them off and on again in the same language; the panel is
  # opened with the remote's key and closed with Back, which leaves the focus on the button)
  hold_controls 40
  adb shell input keyevent --longpress 175; sleep 2; key BACK; sleep 1.5
  key DPAD_CENTER; sleep 2.5; key DPAD_CENTER; sleep 2
  yshot yt-captions-on
  hold_controls 0
  yt_log | grep -E "note: .*[Cc]aptions" | tail -n 2 > "$OUT/yt-caption-toggle.txt" 2>&1 || true
  { grep -q "note: Captions off" "$OUT/yt-caption-toggle.txt" && grep -q "note: English captions" "$OUT/yt-caption-toggle.txt"; } || echo "::warning::OK on the subtitles' button did not turn them off and on ($(tr '\n' ' ' < "$OUT/yt-caption-toggle.txt" | cut -c1-160))"
  # (run 591's slower walk let the video run out during the comments step: its countdown came
  # and went there, and the countdown step later had nothing to count down. Back near the start
  # here, so the panels below and the end's countdown all come over the same playing video)
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez seek_end true --ei seek_left 200000 > /dev/null 2>&1
  sleep 1.5
  # Stats for nerds (the gear's last row; handed over here as the rows differ per video): what
  # plays, the decoders, the TV's mode and the frame rate measured from the frames
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez stats true > /dev/null 2>&1
  # (the hook puts the deck away too: the stats show only over the bare video)
  sleep 3
  yshot yt-stats
  # (run 381: the video stopped on "Can't play this video" (a runtime check) by this shot: what broke)
  perr=$(adb logcat -d -s NeonYouTube:W 2>/dev/null | grep -E "player error" | tail -n 2 | tr '\n' ' ' | cut -c1-500)
  if [ -n "$perr" ]; then echo "::warning::YouTube player error by the stats shot: $perr"; fi
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez stats false > /dev/null 2>&1
  sleep 1
  # More (the deck's last button): thumbs down with its count, the description, the comments
  # (opened by hook as its button does: run 375's walk there from the subtitles button hit Next)
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es player_menu more > /dev/null 2>&1
  sleep 2
  yshot yt-more
  adb logcat -d -s YtPlayer:I | grep -q "test hook: more" || echo "::warning::The player's More panel did not open (test hook)"
  # (Description is More's first row, Comments under it; Dislike, a switch, is last)
  key DPAD_CENTER; sleep 1.5
  yshot yt-description
  key BACK; sleep 1
  key DPAD_DOWN DPAD_CENTER; sleep 5
  yshot yt-comments
  key BACK BACK; sleep 1
  key BACK; sleep 1.5
  # Share (More's row): the link as a QR a phone opens, and a switch to start where the TV is
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es player_menu share > /dev/null 2>&1
  sleep 2.5
  yshot yt-share
  adb logcat -d -s YtPlayer:I | grep -q "share: link for" || echo "::warning::The player's Share panel did not open (test hook)"
  key BACK BACK; sleep 1
  key BACK; sleep 1.5
  # SponsorBlock's offered kinds (intros, recaps, credits): a "Skip intro" pill on the picture, a
  # key shows the deck with "Skip intro" in focus, OK skips it (the stand-in gets an intro by hook)
  # (the hook grows the video in the corner back first; the deck that comes with it goes by
  # itself after 5 s, then the pill shows)
  sk_base=$(yt_log | grep -c "offering to skip" || true)
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es sb_ask intro > /dev/null 2>&1
  sleep 6
  # (the shot waits for the offer itself: run 527's came 13 s after the hook, past the shots)
  for i in $(seq 1 15); do [ "$(yt_log | grep -c "offering to skip" || true)" -gt "$sk_base" ] && break; sleep 1; done
  sleep 6
  yshot yt-skip-intro
  # (the deck held up between the two presses: with a key taking up to 9 s here, the deck had gone
  # by itself before the second OK, which then only showed it again; runs 493 and 517)
  hold_controls 40
  key DPAD_CENTER; sleep 1.5
  yshot yt-skip-intro-deck
  key DPAD_CENTER
  # (the emulator can take seconds per key: the shot waits for the skip itself, not a set time;
  # looks critic round 10 read run 493's "done" shot as a skip that never fired, m-87)
  for i in $(seq 1 14); do yt_log | grep -q "when asked" && break; sleep 1; done
  sleep 1.2
  yshot yt-skip-intro-done
  hold_controls 0
  yt_log | grep -E "segment|offering|when asked" | tail -n 6 > "$OUT/yt-skip-intro.txt" 2>&1 || true
  # (the deck goes by itself, as it was before)
  sleep 6
  { yt_log | grep -E "stand-in|speed|quality|frame rate|sound|picture" | tail -n 14
    adb logcat -d -s NeonMode:I | tail -n 4; } > "$OUT/yt-standin.txt" 2>&1 || true
  # An upcoming live stream (hook): its card says when it starts and counts down; Check now asks
  # again (the stand-in then plays on, as a stream that has begun)
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ei upcoming_in 135 > /dev/null 2>&1
  sleep 4
  yshot yt-upcoming
  yt_log | grep -E "upcoming" | tail -n 4 > "$OUT/yt-upcoming.txt" 2>&1 || true
  grep -q "test card" "$OUT/yt-upcoming.txt" || echo "::warning::the upcoming stream's card never showed"
  # (Remind me comes first and has the focus since round 25: one Right to Check now, never a
  # reminder set, which left run 658 on this page through the corner-video steps)
  key DPAD_RIGHT; sleep 0.8
  key DPAD_CENTER; sleep 6
fi
sleep 2
# (held part of the way there for a picture; the same surface all the way to the corner and back:
# the decoder is never given another one, gap critic 2's eighth move)
pic_base=$(yt_log | grep -c "picture: a surface" || true)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ei corner_hold 45 > /dev/null 2>&1; sleep 1
key BACK
for i in $(seq 1 12); do adb logcat -d -s YtPlayer:I | grep -q "mini: held at" && break; sleep 0.5; done
sleep 1.5
yshot yt-mini-on-its-way
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ei corner_hold 100 > /dev/null 2>&1
sleep 2.5
# (the focus comes back to a card, under which the corner video tucks small at once: run 591's
# three corner shots were all the tucked one. One Up to the sort chips, off the cards, lets it out
# with its name on its pool; Down goes back to the card)
key DPAD_UP; sleep 2.5
yshot yt-mini
key DPAD_DOWN; sleep 1
quick DPAD_RIGHT DPAD_DOWN DPAD_RIGHT
sleep 2
yshot yt-mini-browse
# (a card under the corner: the window tucks small out of its way, in the same corner, and comes
# out again as the focus leaves; whole-OS critic round 55 found it hopping between corners)
quick DPAD_DOWN DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT
sleep 2
yshot yt-mini-tucked
adb logcat -d -s YtPlayer:I | grep -E "mini: (tucked|out again)" | tail -n 4 > "$OUT/yt-mini.txt" 2>&1 || true
grep -q "tucked" "$OUT/yt-mini.txt" || echo "::warning::the corner video never tucked out of a focused card's way"
# (Up until the page's top, where Up brings the whole player back: run 548's six Ups, sent while
# the slow emulator still worked through the keys before them, left it in the corner over Home,
# and every player step after it was shot over Home)
sleep 4
grow_base=$(adb logcat -d -s YtPlayer:I | grep -c "mini: grows back")
for i in $(seq 1 14); do
  [ "$(adb logcat -d -s YtPlayer:I | grep -c "mini: grows back")" -gt "$grow_base" ] && break
  key DPAD_UP; sleep 1.5
  # (run 766 sent all fourteen before it grew: what took them, in a picture)
  [ "$i" = 8 ] && yshot yt-up-stuck
done
[ "$(adb logcat -d -s YtPlayer:I | grep -c "mini: grows back")" -gt "$grow_base" ] || echo "::warning::Up never brought the corner video back to the whole screen"
sleep 3
yshot yt-grown
pic_now=$(yt_log | grep -c "picture: a surface" || true)
[ "${pic_base:-0}" -gt 0 ] && [ "${pic_now:-0}" -eq "${pic_base:-0}" ] || echo "::warning::The video got another surface on its way to the corner and back (${pic_base:-0} then ${pic_now:-0})"
# (back near the start again: run 598's walk reached the browse step with the stand-in at its end,
# "3:42 / 3:42" under Now playing and the next video loading in the deep shot)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez seek_end true --ei seek_left 200000 > /dev/null 2>&1
sleep 1.5
# More videos while it plays (Adrian 2026-12-19): Down past the controls, the video glides into a
# frame at the top right and the rows to browse come under it; further down the frame grows smaller
hold_controls 40
# (counted from here: the whole log's grep passed on a line from an earlier step, and run 596's
# browse shots showed no rows; function critic round 17)
brb=$(adb logcat -d -s YtPlayer:I | grep -c "browse: more videos" || true)
for i in 1 2 3 4 5; do
  [ "$(adb logcat -d -s YtPlayer:I | grep -c "browse: more videos" || true)" -gt "${brb:-0}" ] && break
  key DPAD_DOWN; sleep 1.2
done
sleep 2.5
[ "$(adb logcat -d -s YtPlayer:I | grep -c "browse: more videos" || true)" -gt "${brb:-0}" ] || echo "::warning::Down from the player's controls never opened the rows to browse"
yshot yt-browse
key DPAD_DOWN; sleep 2.5
yshot yt-browse-deep
key BACK; sleep 2.5
yshot yt-browse-back
adb logcat -d -s YtPlayer:I | grep "browse" > "$OUT/yt-browse.txt" 2>&1 || true
hold_controls 0
if [ ${#YTS[@]} -gt 0 ]; then
  # The video's last seconds: what comes next counts down over them as the video plays out, as
  # YouTube's end card does (OK plays it now; else it starts as the video ends)
  # (the card takes no keys and steps aside while the deck shows: no key here, the deck fades after
  # 5 s and the card shows; the video then runs out and the next one plays by itself)
  # (run 381's shot came a second before the card, which shows at ten seconds left; run 517's
  # hook landed late and the shot caught the deck at 11 s left: the shot waits for the card itself.
  # Run 557 waited by dumping the whole 16 MB log each second, so slowly that the next video was
  # already playing when the shot came: the card is now waited for in a live log of new lines only)
  cd_log="$OUT/.countdown-live.log"
  adb logcat -T 1 -s NeonYouTube:I > "$cd_log" 2> /dev/null &
  cd_pid=$!
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez seek_end true --ei seek_left 19000 > /dev/null 2>&1
  # (20 s, as the second try waits: the card comes at ten seconds left of the 19 left, and the slow
  # emulator's seek took the rest of a 12 s wait in runs 636 and 638, which then fell back)
  for i in $(seq 1 40); do grep -q "over the video's end" "$cd_log" 2> /dev/null && break; sleep 0.5; done
  # (nothing counted down: the video playing by now is one with no Up next or under a minute;
  # the walk's own video again, from its start, then its end)
  if ! grep -q "over the video's end" "$cd_log" 2> /dev/null; then
    echo "::warning::no countdown over the end of what played: the walk's video again"
    adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es video dQw4w9WgXcQ --es title "'Rick Astley - Never Gonna Give You Up (Official Video)'" --es channel "'Rick Astley'" > /dev/null 2>&1
    ytn=$((ytn + 1)); standin_wait "$ytn" 6
    adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez seek_end true --ei seek_left 19000 > /dev/null 2>&1
    for i in $(seq 1 40); do grep -q "over the video's end" "$cd_log" 2> /dev/null && break; sleep 0.5; done
  fi
  sleep 1.5
  yshot yt-countdown
  # (the deck goes after five seconds and the card stands alone over the video's end: looks critic
  # round 15 never saw the card itself, only the deck's line)
  # (run 593's card shot came after the whole log was searched and five seconds more, ten in all,
  # and caught the next video already playing: the search waits until after the shots)
  sleep 2.5
  yshot yt-countdown-card
  kill "$cd_pid" 2> /dev/null || true
  rm -f "$cd_log"
  sleep 7
  yshot yt-countdown-next
  yt_log | grep -q "over the video's end" || echo "::warning::The next video did not count down over the video's last seconds"
  # (what the countdown had to go on: run 563's video ended on Play with an empty Up next)
  adb logcat -d -s NeonYouTube:I YtEngine:W | grep -E "up next|details of|No metadata" | tail -n 8 > "$OUT/yt-countdown.txt" 2>&1 || true
  yt_log | grep -E "card menu|up next|comments|playlists|skip undone|start: " | tail -n 10 > "$OUT/yt-actions.txt" 2>&1 || true
  # The end card (function critic round 31: no step met it): Autoplay off, the video now playing run
  # to its end, the card over its last frame; the remote's Play plays it again, Autoplay back on
  ecb=$(yt_log | grep -c "end card: " || true)
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez autoplay false --ez seek_end true --ei seek_left 6000 > /dev/null 2>&1
  for i in $(seq 1 30); do [ "$(yt_log | grep -c "end card: " || true)" -gt "${ecb:-0}" ] && break; sleep 1; done
  sleep 2
  yshot yt-end-card
  # (the next video as a small card of its own, its still, channel and length: looks critic round 38)
  if screen_has "Up next" && ! yt_log | grep -q "end card: next video shown with its still"; then echo "::warning::The end card named a next video without its still"; fi
  yt_log | grep "end card: next video shown" | tail -n 1 || true
  # (the page's cards under the next video: Down to them, Up back to the buttons)
  if yt_log | grep "end card: next video shown" | tail -n 1 | grep -qE "[1-5] more under it"; then
    key DPAD_DOWN; sleep 1.5
    yshot yt-end-cards
    key DPAD_UP; sleep 0.8
  fi
  if [ "$(yt_log | grep -c "end card: " || true)" -gt "${ecb:-0}" ]; then
    # (the chip in focus is what Play presses: one step right to Play again and back to Play now, and
    # Play plays what that chip offers; function critic round 36)
    epb=$(yt_log | grep -c "end card: Play pressed the chip in focus" || true)
    eplb=$(yt_log | grep -cE "end card: (playing|.* played again)" || true)
    epn=$(yt_log | grep -c "end card: playing " || true)
    epa=$(yt_log | grep -c "end card: .* played again" || true)
    epm=$(yt_log | grep -c 'end card: Play on the "More videos" chip' || true)
    key DPAD_RIGHT; sleep 0.8
    if yt_log | grep -q "end card: next video shown with its still"; then key DPAD_LEFT; sleep 0.8; fi
    key MEDIA_PLAY; sleep 2.5
    [ "$(yt_log | grep -c "end card: Play pressed the chip in focus" || true)" -gt "$epb" ] || echo "::warning::The remote's Play on the end card did not press the chip in focus"
    yt_log | grep 'end card: Play on the ' | tail -n 1 || true
    # (with no next video the card has no Play now: one step right is More videos, and Play opening
    # more videos is right there; run 724 warned "played nothing" for it)
    if [ "$(yt_log | grep -c 'end card: Play on the "More videos" chip' || true)" -gt "${epm:-0}" ]; then
      echo "end card: no next video named, so one step right was More videos and Play opened them"
    else
    # (counted from before the press: any old "played again" line passed it; function critic round 37)
    [ "$(yt_log | grep -cE "end card: (playing|.* played again)" || true)" -gt "${eplb:-0}" ] || echo "::warning::The remote's Play on the end card played nothing"
    fi
    # (with a next video named, the first button is Play now: Play must start that video, never play
    # the ended one again; function critic round 39 found a stale chip action passing the check above)
    if yt_log | grep -q "end card: next video shown with its still"; then
      { [ "$(yt_log | grep -c "end card: playing " || true)" -gt "${epn:-0}" ] && [ "$(yt_log | grep -c "end card: .* played again" || true)" -le "${epa:-0}" ]; } || echo "::warning::The remote's Play on the end card's Play now did not start the next video"
    fi
  else
    echo "::warning::No end card over a video that ended with Autoplay off"
  fi
  yt_log | grep -E "end card: |autoplay (on|off)" | tail -n 6 > "$OUT/yt-end-card.txt" 2>&1 || true
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez autoplay true > /dev/null 2>&1
fi
record_end yt-motion
fi

if piece c2; then
# A series: an episode opened by its link alone is followed by the next one, found among its
# channel's own videos, and the countdown says so (gap critic, 25 Dec). A numbered public course.
if [ ${#YTS[@]} -gt 0 ]; then
  ytn=$(yt_seen)
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es video O5nskjZ_GoI --es title "'Early Computing: Crash Course Computer Science #1'" --es channel "'CrashCourse'" > /dev/null 2>&1
  standin_wait "$((ytn + 1))" 8
  for i in $(seq 1 12); do yt_log | grep -qE "series: [0-9]+ episodes" && break; sleep 1; done
  # (long enough to be in this TV's history: half a minute really played)
  sleep 14
  srb=$(yt_log | grep -c "over the video's end" || true)
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez seek_end true --ei seek_left 17000 > /dev/null 2>&1
  for i in $(seq 1 40); do [ "$(yt_log | grep -c "over the video's end" || true)" -gt "${srb:-0}" ] && break; sleep 0.5; done
  sleep 4
  yshot yt-series-next
  sleep 6
  yt_log | grep -E "series: " | tail -n 5 > "$OUT/yt-series.txt" 2>&1 || true
  # (found among the channel's videos, or in the video's own list, which says so as it ends)
  grep -qE "series: ([1-9][0-9]* episodes|[^ ]+ is next in Continue watching)" "$OUT/yt-series.txt" || echo "::warning::An episode's next one was not found ($(tr '\n' ' ' < "$OUT/yt-series.txt" | cut -c1-200))"
  # (and from the second episode back to the first, as the player's More offers it)
  sleep 6
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez from_first true > /dev/null 2>&1
  for i in $(seq 1 14); do yt_log | grep -q "series: the first of" && break; sleep 1; done
  yt_log | grep -E "series: the first of" | tail -n 2 >> "$OUT/yt-series.txt" 2>&1 || true
  grep -qE "series: the first of [^ ]+ is O5nskjZ_GoI" "$OUT/yt-series.txt" || echo "::warning::The first episode was not found from a later one ($(tail -n 1 "$OUT/yt-series.txt" | cut -c1-200))"
  # (and the show's own page from the player's More: every episode in order, the one to go on with
  # in focus, then Home with the show as one card and what goes with what was watched; gap critic 2)
  sleep 5
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez show_page true > /dev/null 2>&1
  for i in $(seq 1 25); do yt_log | grep -q "show: [0-9]* episodes" && break; sleep 1; done
  sleep 3
  yshot yt-show-page
  key DPAD_DOWN; key DPAD_DOWN; sleep 2
  yshot yt-show-page-down
  # (an episode's menu there: seen, and everything up to here seen; function critic round 46)
  adb shell input keyevent --longpress DPAD_CENTER; sleep 2
  yshot yt-show-page-menu
  yt_log | grep "card menu rows: " | tail -n 1 | grep -qi "watched" || echo "::warning::An episode's menu on its show's page offered no way to say it was seen ($(yt_log | grep "card menu rows: " | tail -n 1 | cut -c1-200))"
  adb shell am start -S -n "$PKG/com.lumera.app.youtube.YouTubeActivity" ${YTS[@]+"${YTS[@]}"} > /dev/null 2>&1
  sleep 9
  bwb=$(yt_log | grep -c "because you watched: " || true)
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez show_one true > /dev/null 2>&1
  sleep 6
  # (the videos' own suggestions are asked of YouTube: a slow test machine had no answer yet; run 778)
  for i in $(seq 1 35); do [ "$(yt_log | grep -c "because you watched: " || true)" -gt "${bwb:-0}" ] && break; sleep 1; done
  # (one row down at a time: whether Continue watching stands over them differs from run to run)
  key DPAD_DOWN; sleep 2
  yshot yt-home-rows-1
  key DPAD_DOWN; sleep 2
  yshot yt-home-rows-2
  key DPAD_DOWN; sleep 2
  yshot yt-home-rows-3
  yt_log | grep -E "show: |your series: |because you watched: |home leads with" | tail -n 12 > "$OUT/yt-shows.txt" 2>&1 || true
  grep -qE "show: ([5-9]|[1-9][0-9]+) episodes" "$OUT/yt-shows.txt" || echo "::warning::A show's page found fewer than five of its episodes ($(grep "show: " "$OUT/yt-shows.txt" | tail -n 1 | cut -c1-160))"
  grep -qE "your series: [1-9]" "$OUT/yt-shows.txt" || echo "::warning::A show begun and seen to an episode's end is not among Your series"
  # (YouTube's own suggestions may hold nothing about the same: no row then, on purpose)
  grep -qE "because you watched: ([1-9]|.*too few fit)" "$OUT/yt-shows.txt" || echo "::warning::Home has no row from what was watched ($(grep "because you" "$OUT/yt-shows.txt" | tail -n 1 | cut -c1-160))"
  # (Play with nothing playing starts the card in focus; held, with nothing in focus asked for, what
  # one was in the middle of goes on; function critic round 46: it did nothing at all)
  key MEDIA_PLAY_PAUSE; sleep 8
  yshot yt-play-key-card
  yt_log | grep -q "play key: the card in focus starts" || echo "::warning::Play with nothing playing did not start the card in focus"
  adb shell am start -S -n "$PKG/com.lumera.app.youtube.YouTubeActivity" ${YTS[@]+"${YTS[@]}"} > /dev/null 2>&1
  sleep 9
  adb shell input keyevent --longpress MEDIA_PLAY_PAUSE; sleep 8
  yshot yt-play-key-held
  yt_log | grep -q "play key (held): goes on with" || echo "::warning::Play held with nothing playing did not go on with what was begun"
  key BACK; sleep 1
fi

# Shorts (step 5): three as a row of them plays them, the upright stand-in looping in the middle,
# the Short's words beside it; Down goes to the next one
ytn=$(yt_seen)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es shorts "'jNQXAC9IVRw|9bZkp7q19f0|kJQP7kiw5Fk'" > /dev/null 2>&1
if [ ${#YTS[@]} -gt 0 ]; then ytn=$((ytn + 1)); standin_wait "$ytn" 6; else sleep 12; fi
yshot yt-shorts
# (the band part of the way between two of them, held for the shot; the next one's streams asked for
# while the first plays: gap critic 2's seventh move)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ei band_hold 45 --ez warm_test true > /dev/null 2>&1; sleep 1.5
key DPAD_DOWN
for i in $(seq 1 30); do yt_log | grep -q "shorts: band held at" && break; sleep 0.4; done
sleep 0.4
yshot yt-shorts-band
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ei band_hold 100 --ez warm_test false > /dev/null 2>&1
if [ ${#YTS[@]} -gt 0 ]; then ytn=$((ytn + 1)); standin_wait "$ytn" 6; else sleep 10; fi
yshot yt-shorts-next
key BACK; sleep 1.5
yt_log | grep -E "shorts" | tail -n 12 > "$OUT/yt-shorts.txt" 2>&1 || true
grep -q "shorts: band held at" "$OUT/yt-shorts.txt" || echo "::warning::Down on a Short did not turn the band ($(tr '\n' ' ' < "$OUT/yt-shorts.txt" | cut -c1-200))"
grep -q "asks for the next one's streams" "$OUT/yt-shorts.txt" || echo "::warning::The next Short's streams were not asked for ahead"

# A live video's chat (step 5): a 24/7 live stream's page and chat are YouTube's own (the stand-in
# plays in place of its picture); the chat floats at the right, each line on a pool of its own
ytn=$(yt_seen)
# (the stream is found by a search for what is live now: a fixed id stops being live when its
# stream is restarted, as jfKfPfyJRdk had by run 306, and then has no chat)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es live_search "'lofi hip hop radio'" > /dev/null 2>&1
# (run 395's search answered only after 30 s and its stream then opened over the channel's page:
# waited for here, up to 50 s)
for i in $(seq 1 25); do
  yt_log | grep -q 'live search "lofi hip hop radio"' && break
  sleep 2
done
if [ ${#YTS[@]} -gt 0 ]; then ytn=$((ytn + 1)); standin_wait "$ytn" 20; else sleep 22; fi
sleep 4
yshot yt-live-chat
yt_log | grep -E "live search|live chat" | tail -n 6 > "$OUT/yt-live-chat.txt" 2>&1 || true
# (the chat in its own column beside the picture, the deck under both; then over the picture, as
# More's "Chat's place" has it: gap critic, 25 Dec)
adb logcat -d -s YtPlayer:I | grep -q "chat: beside the picture" || echo "::warning::The live chat did not stand beside the picture"
key DPAD_DOWN; sleep 1.5
yshot yt-live-chat-deck
sleep 6
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez chat_over true > /dev/null 2>&1; sleep 3
yshot yt-live-chat-over
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez chat_over false > /dev/null 2>&1
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez chat false > /dev/null 2>&1
key BACK; sleep 1.5
# A channel's page: its head (picture, name, subscribers, Play all, Shuffle, Subscribe), then its rows
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es yt_channel "'UCuAXFkgsw1L7xaCfnd5JJOw|Rick Astley'" > /dev/null 2>&1
# (its rows, up to 60 s: run 395's came after the shots, and its search had nothing to search;
# the page asks again once after 15 s and then waits 30 s)
for i in $(seq 1 30); do
  yt_log | grep -q "channel Rick Astley: " && break
  sleep 2
done
sleep 2
yshot yt-channel
# Its videos sorted as YouTube's page offers (Latest, Popular, Oldest: chips under the head):
# Popular takes the Videos row's place (only with the chips there: else Down is the rows)
sorts=0
if yt_log | grep -E "channel UCuAXFkgsw1L7xaCfnd5JJOw: sorts" | tail -n 1 | grep -qv "sorts none"; then
  sorts=1
  key DPAD_DOWN; key DPAD_RIGHT DPAD_CENTER
  for i in $(seq 1 8); do yt_log | grep -q "sorted by" && break; sleep 1.5; done
  sleep 2
  yshot yt-channel-sorted
fi
key DPAD_DOWN; sleep 2
yshot yt-channel-down
# The channel's own search (the head's last chip): typed letters find this channel's videos alone;
# Back from its keys goes back to the channel
key DPAD_UP; sleep 1
[ "$sorts" = 1 ] && { key DPAD_UP; sleep 1; }
key DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_CENTER; sleep 2
timeout 20 adb shell input text "never"; sleep 6
yshot yt-channel-search
key BACK; sleep 1.5
yt_log | grep -E "channel" | tail -n 8 > "$OUT/yt-channel.txt" 2>&1 || true
grep -qE "channel search .*never.*: [1-9]" "$OUT/yt-channel.txt" || echo "::warning::A channel's own search found none of its videos"
grep -qE "sorted by .*: [1-9]" "$OUT/yt-channel.txt" || echo "::warning::A channel's videos did not sort ($(grep -E "sorts|sorted" "$OUT/yt-channel.txt" | tail -n 2 | tr '\n' ' ' | cut -c1-200))"
# (the channel's banner over its head, from YouTube's web client: looks critic round 25)
adb logcat -d -s NeonYtMusic:I | grep -E "channel UC.*banner" | tail -n 2 >> "$OUT/yt-channel.txt" 2>&1 || true
grep -qE "channel UC.*: banner" "$OUT/yt-channel.txt" || echo "::warning::The channel's banner never came ($(grep -E "banner" "$OUT/yt-channel.txt" | tail -n 1 | cut -c1-160))"
key BACK; sleep 1.5
# Search with its filters (step 5): the chips over the results, All and then Live (started afresh,
# so no player or page stands over the search)
adb shell am start -S -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es yt_search "'city pop'" > /dev/null 2>&1
sleep 10
yshot yt-search
# (two chips mixed: live streams, the most watched first; function critic round 11 could pick one only)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es yt_search "'lofi|Live+Most viewed'" > /dev/null 2>&1
sleep 7
yshot yt-search-live
yt_log | grep -E "search \"" | tail -n 4 > "$OUT/yt-search.txt" 2>&1 || true
# YouTube Music's own chips on a music search (function critic round 7: YouTube's video filters
# stood over it): Albums alone, as its chip lists them
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es yt_search "'queen|Albums|music'" > /dev/null 2>&1
sleep 9
yshot ytm-search-albums
adb logcat -d -s NeonYtMusic:I | grep -E "search 'queen' \(Albums\)" | tail -n 1 >> "$OUT/yt-search.txt" 2>&1 || true
if ! grep -qE "\(Albums\): [1-9]" "$OUT/yt-search.txt"; then echo "::warning::YouTube Music's Albums chip found no albums"; fi
# (and with no chip its whole answer, in its own shelves, the albums right after what the words name)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es yt_search "'queen|All|music'" > /dev/null 2>&1
sleep 9
yshot ytm-search
yt_log | grep -E "search shelves: " | tail -n 1 >> "$OUT/yt-search.txt" 2>&1 || true
adb logcat -d -s NeonYtMusic:I | grep -E "search 'queen': " | tail -n 1 >> "$OUT/yt-search.txt" 2>&1 || true
grep -qE "search shelves: Top result" "$OUT/yt-search.txt" || echo "::warning::The band searched for by its name did not stand first ($(grep -E "shelves|'queen': " "$OUT/yt-search.txt" | cut -c40-260 | tr '\n' ' '))"
grep -qE "search shelves: .*Albums" "$OUT/yt-search.txt" || echo "::warning::YouTube Music's answer did not stand in its own shelves"
# Shorts in the menu down the left (started afresh on Home): the menu opens on Home, Down is
# Shorts, OK goes straight into the Shorts player as YouTube's TV app does
# (and the restart opens on Home as it last looked, read from the disk, before YouTube has answered:
# gap critic, 25 Dec found every cold start on empty cards)
menusaid=$(yt_log | grep -cE "menu: (open|shut)" || true)
adb shell am start -S -n "$PKG/com.lumera.app.youtube.YouTubeActivity" ${YTS[@]+"${YTS[@]}"} > /dev/null 2>&1
ytn=$(yt_seen)
sleep 2.5
yshot yt-home-from-disk
sleep 9
yt_log | grep -E "from disk: |kept on disk: |kept small: |ready from disk" | tail -n 16 > "$OUT/yt-from-disk.txt" 2>&1 || true
grep "pictures in " "$OUT/yt-from-disk.txt" | tail -n 1 | grep -qE "pictures in [^,]* 0 of" && echo "::warning::Home's first row came back without its pictures ($(grep "pictures in " "$OUT/yt-from-disk.txt" | tail -n 1 | cut -c40-240))"
grep -qE "home from disk: [1-9]" "$OUT/yt-from-disk.txt" || echo "::warning::Home did not open on its last look after a restart ($(tr '\n' ' ' < "$OUT/yt-from-disk.txt" | cut -c1-200))"
# What Home leads with, large at its top, and "Play something" beside it: an evening dealt from the
# page, one video after another (gap critic, 25 Dec: a grid of equal cards gave no answer to "what now?")
yshot yt-home-lead
# (of this start only: run 776 read the word the one before it left)
yt_log | grep -E "menu: (open|shut)" | tail -n "+$((menusaid + 1))" | tail -n 1 | grep -q "menu: open" && echo "::warning::The menu lay open over Home after the start, the focus in the page"
# (a card rested on plays YouTube's own few seconds of it: gap critic, 25 Dec)
# (how long one has, asked for beside Play: it stands at the page's top from then on, the focus on it,
# and goes when it is any length again; and an evening as one's evenings usually are)
key DPAD_RIGHT; key DPAD_RIGHT; sleep 1
yshot yt-home-length
key DPAD_CENTER; sleep 5
yshot yt-home-length-set
yt_log | grep -q "home time: About 15 min" || echo "::warning::How long one has could not be asked for beside Play"
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ei usual 40 > /dev/null 2>&1; sleep 3
yshot yt-home-usual
yt_log | grep "home leads with" | tail -n 1 | cut -c1-200
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ei usual 0 > /dev/null 2>&1; sleep 1.5
key DPAD_DOWN; sleep 1
key DPAD_DOWN; sleep 6
yshot yt-preview
yt_log | grep "preview: " | tail -n 4 > "$OUT/yt-preview.txt" 2>&1 || true
[ -n "$LITE" ] || grep -q "preview: .* moves" "$OUT/yt-preview.txt" || echo "::warning::A card rested on for six seconds played no preview ($(tr '\n' ' ' < "$OUT/yt-preview.txt" | cut -c1-160))"
key DPAD_UP; sleep 1
key DPAD_RIGHT; sleep 1
yshot yt-home-something
# (three of the evening on the table first, three others with Deal again: critic, 26 Dec, round 2)
key DPAD_CENTER; sleep 4
yshot yt-hand
key DPAD_DOWN; sleep 0.8; key DPAD_CENTER; sleep 3
yshot yt-hand-again
key DPAD_UP; sleep 0.8
# (Up on one of them throws it away, another in its place: critic of finding something to watch, 27 Dec)
key DPAD_UP; sleep 2.5
yshot yt-hand-thrown
yt_log | grep -qE "play something: .* thrown away" || echo "::warning::Up on one of the three did not lay another in its place"
# (the opening's words held for the slow emulator's shot: they carry "Play something, 1 of 15")
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ei opening_hold 20 > /dev/null 2>&1; sleep 1
key DPAD_CENTER
if [ ${#YTS[@]} -gt 0 ]; then ytn=$((ytn + 1)); standin_wait "$ytn" 4; else sleep 12; fi
yshot yt-play-something
# (long enough into it to be begun, its place written down at 35 s: Home then offers to go on with the evening;
# with 34 s here it was a second or two short of it in run 853)
sleep 44
yt_log | grep -E "home leads with|play something: " | tail -n 6 > "$OUT/yt-lead.txt" 2>&1 || true
grep -qE "home leads with (Resume|Next|Live|New|Pick)" "$OUT/yt-lead.txt" || echo "::warning::Nothing led YouTube's Home"
grep -qE "play something: [0-9]+ videos dealt" "$OUT/yt-lead.txt" || echo "::warning::Play something dealt no videos"
grep -qE "play something: [^ ]+ picked" "$OUT/yt-lead.txt" || echo "::warning::None of the three videos dealt was played ($(tail -n 2 "$OUT/yt-lead.txt" | tr '\n' ' ' | cut -c1-200))"
# A card rested on asks for its video's streams; picked, its picture grows into the player (held
# part of the way for the shot), and the video opens as itself with its name over it, no panel of
# buttons until a key asks (gap critic, 25 Dec)
if [ ${#YTS[@]} -gt 0 ]; then
  adb shell am start -S -n "$PKG/com.lumera.app.youtube.YouTubeActivity" ${YTS[@]+"${YTS[@]}"} > /dev/null 2>&1
  ytn=$(yt_seen)
  sleep 9
  # (the evening dealt a moment ago, kept over the restart: "Go on: 1 of 15"; function critic round 45)
  yshot yt-home-go-on
  yt_log | grep -q "evening: goes on with" || echo "::warning::Home did not offer to go on with the evening Play something dealt"
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ei flight_hold 40 --ei opening_hold 25 --ez warm_test true > /dev/null 2>&1; sleep 1.5
  key DPAD_DOWN; sleep 4
  key DPAD_CENTER
  # (a playlist's card opens its page: then back, and the one beside it; run 1191)
  sleep 2; if screen_has "Play all"; then key BACK; sleep 1.5; key DPAD_RIGHT; sleep 4; key DPAD_CENTER; fi
  for i in $(seq 1 30); do yt_log | grep -q "opening: held at" && break; sleep 0.4; done
  # (its frame stands seconds behind on a machine that draws in software)
  sleep 2.5
  yshot yt-opening-grows
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ei flight_hold 100 > /dev/null 2>&1
  standin_wait "$((ytn + 1))" 2
  yshot yt-opening
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ei opening_hold 0 --ez warm_test false > /dev/null 2>&1
  yt_log | grep -E "opening: |warm: " | tail -n 12 > "$OUT/yt-opening.txt" 2>&1 || true
  adb logcat -d -s YtPlayer:I | grep "opening: " | tail -n 3 >> "$OUT/yt-opening.txt" 2>&1 || true
  grep -q "with its name over it" "$OUT/yt-opening.txt" || echo "::warning::The video opened without its name over it"
  grep -q "opening: .* grows from its card" "$OUT/yt-opening.txt" || echo "::warning::The picked card's picture did not grow into the player ($(tr '\n' ' ' < "$OUT/yt-opening.txt" | cut -c1-200))"
  grep -q "opening: first frame of" "$OUT/yt-opening.txt" || echo "::warning::A video's first frame was never told of ($(tr '\n' ' ' < "$OUT/yt-opening.txt" | cut -c1-200))"
  grep -q "warm: " "$OUT/yt-opening.txt" || echo "::warning::A card rested on never asked for its streams"
  # Next on a video that fills the screen: the two on one film strip (critic round 72), held part of the
  # way for the shot
  sleep 6; ytn=$(yt_seen)
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ei band_hold 45 > /dev/null 2>&1; sleep 1.5
  key MEDIA_NEXT
  for i in $(seq 1 20); do yt_log | grep -q "reel held at" && break; sleep 0.4; done
  sleep 0.4
  yshot yt-reel
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ei band_hold 100 > /dev/null 2>&1
  standin_wait "$((ytn + 1))" 4
  yshot yt-reel-next
  yt_log | grep -q "reel held at" || echo "::warning::Next on a video did not run the reel ($(yt_log | grep -E "reel|video |next" | tail -n 3 | tr '\n' ' ' | cut -c1-200))"
  # (a night YouTube answers a search and nothing else: Next goes on to what this TV knows of, at the
  # press; run 1056 had it dead for half a minute, critic round 77)
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez silent true > /dev/null 2>&1; sleep 1
  key BACK; sleep 2
  ytn=$(yt_seen)
  key DPAD_RIGHT; sleep 1; key DPAD_CENTER; sleep 1.5
  # (while one plays, a card asks first: play now, or after it)
  screen_has "Play or queue" && key DPAD_CENTER
  # (a playlist's page: its first video)
  screen_has "Play all" && { key DPAD_CENTER; sleep 1.5; screen_has "Play or queue" && key DPAD_CENTER; }
  standin_wait "$((ytn + 1))" 1
  key MEDIA_NEXT; sleep 1
  yshot yt-silent-next
  standin_wait "$((ytn + 2))" 3 || echo "::warning::With YouTube silent, Next went nowhere ($(yt_log | grep -E "up next: |reel|video " | tail -n 3 | tr '\n' ' ' | cut -c1-240))"
  yshot yt-silent-there
  yt_log | grep "up next: " | tail -n 6 > "$OUT/yt-silent.txt" 2>&1 || true
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez silent false > /dev/null 2>&1
fi
fi

if piece c3; then
adb shell am start -S -n "$PKG/com.lumera.app.youtube.YouTubeActivity" ${YTS[@]+"${YTS[@]}"} > /dev/null 2>&1
ytn=$(yt_seen)
sleep 9
quick DPAD_LEFT DPAD_LEFT DPAD_LEFT
sleep 1.2
key DPAD_DOWN; sleep 1.2
yshot yt-rail-shorts
key DPAD_CENTER
# (the player opens at the press, on an empty Short's frame, when its first isn't known yet)
sleep 0.4; yshot yt-shorts-press
yt_log | grep -q "shorts: the player opens, its first on the way" && yshot yt-shorts-opens
if [ ${#YTS[@]} -gt 0 ]; then ytn=$((ytn + 1)); standin_wait "$ytn" 6; else sleep 12; fi
yshot yt-shorts-tab
yt_log | grep -E "shorts tab" | tail -n 2 > "$OUT/yt-shorts-tab.txt" 2>&1 || true
grep -qE "shorts tab: [1-9]" "$OUT/yt-shorts-tab.txt" || echo "::warning::Shorts in the menu did not open the Shorts player"
# A key on a Short shows the Short's own buttons beside it (Like, Dislike, Comments, Channel), not
# the long video's deck (run 369's m-102 had the deck over a 20-second Short); Back puts them away
key DPAD_CENTER; sleep 1.5
yshot yt-shorts-buttons
adb logcat -d -s YtPlayer:I | grep -q "shorts: own buttons shown" || echo "::warning::A key on a Short did not show its own buttons"
# its More, the last of its buttons: Description, Share, Dislike (and Not interested signed in);
# function critic round 17 found the CI never opened it
quick DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT
sleep 0.8
key DPAD_CENTER; sleep 1.8
yshot yt-shorts-more
# "Play one after another" is its second row: on, a Short that ends goes on to the next by itself
key DPAD_DOWN DPAD_CENTER; sleep 1
# (More closed, then the Short's own buttons: while they are up a Short stays)
key BACK; sleep 1; key BACK; sleep 1
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez seek_end true --ei seek_left 4000 > /dev/null 2>&1
sleep 9
yt_log | grep -E "shorts: (one after|each loop|.* over, on by itself|next )" | tail -n 4 > "$OUT/yt-shorts-flow.txt" 2>&1 || true
grep -q "over, on by itself" "$OUT/yt-shorts-flow.txt" || echo "::warning::A Short that ended did not go on to the next by itself"
key BACK; sleep 1
key BACK; sleep 1.5

# The network away: YouTube started again still shows its last rows and says from when, and reads
# them afresh by itself once the network is back (gap critic, 25 Dec)
adb shell cmd connectivity airplane-mode enable > /dev/null 2>&1; sleep 2
adb shell am start -S -n "$PKG/com.lumera.app.youtube.YouTubeActivity" ${YTS[@]+"${YTS[@]}"} > /dev/null 2>&1
sleep 12
yshot yt-home-offline
yt_log | grep -E "no fresh answer" | tail -n 3 > "$OUT/yt-offline.txt" 2>&1 || true
grep -qE "no fresh answer, [1-9]" "$OUT/yt-offline.txt" || echo "::warning::With the network away, YouTube's Home did not keep its last rows"
adb shell cmd connectivity airplane-mode disable > /dev/null 2>&1
for i in $(seq 1 30); do adb shell dumpsys connectivity 2> /dev/null | grep -q "VALIDATED" && break; sleep 1; done
sleep 14
yshot yt-home-back-online
yt_log | grep -E "network back: " | tail -n 2 >> "$OUT/yt-offline.txt" 2>&1 || true
grep -q "network back: Home" "$OUT/yt-offline.txt" || echo "::warning::With the network back, YouTube's Home did not load again"

# A second video watched past half a minute, so History on this TV holds two and its library row
# ends in See all (run 636's held one, and the tile shows from two); paused by its media key, which
# keeps the place at once
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es video aqz-KE-bpKQ --es title "'Big Buck Bunny 60fps 4K - Official Blender Foundation Short Film'" --es channel "'Blender'" > /dev/null 2>&1
sleep 34
key MEDIA_PLAY; sleep 8
# Asleep in front of it: hours with no key ask "Still watching?", no answer fades the sound out and
# turns the screen black, and the first key after offers the place where a key was last pressed
# (gap critic, 25 Dec; the test asks at once, waits 12 s for its answer and leaves the box on)
nn=$(yt_log | grep -c "night: " || true)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez night_test true > /dev/null 2>&1
night() { for i in $(seq 1 "$2"); do yt_log | grep "night: " | tail -n +"$((nn + 1))" | grep -q "$1" && return 0; sleep 1; done; return 1; }
if night "asked after" 12; then
  sleep 1
  yshot yt-night-ask
  night "dark" 40 || echo "::warning::With no answer to Still watching, the screen did not go dark"
  sleep 3
  yshot yt-night-dark
  key DPAD_DOWN; sleep 1.5
  yshot yt-night-awake
  night "awake again" 3 || echo "::warning::A key did not bring the picture back from the dark"
  key BACK; sleep 1
else
  echo "::warning::Hours with no key did not ask Still watching"
fi
yt_log | grep "night: " | tail -n 8 > "$OUT/yt-night.txt" 2>&1 || true
# After ten in the evening the sleep timer stands among the player's buttons, left of Previous: OK
# sets 15 min, five more step it round to off (gap critic, 25 Dec)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez bedtime true > /dev/null 2>&1; sleep 1
key DPAD_CENTER; sleep 1.2
key DPAD_LEFT; sleep 0.5; key DPAD_LEFT; sleep 0.8
key DPAD_CENTER; sleep 1
yshot yt-bedtime
yt_log | grep "sleep timer: " | tail -n 1 > "$OUT/yt-bedtime.txt" 2>&1 || true
if grep -q "sleep timer: 15 min" "$OUT/yt-bedtime.txt"; then
  for i in 1 2 3 4 5; do key DPAD_CENTER; sleep 0.3; done; sleep 0.8
  yt_log | grep "sleep timer: " | tail -n 7 > "$OUT/yt-bedtime.txt" 2>&1 || true
  tail -n 1 "$OUT/yt-bedtime.txt" | grep -q "sleep timer: off" || echo "::warning::The sleep timer did not step round to off from the deck ($(sed 's/.*sleep timer: //' "$OUT/yt-bedtime.txt" | tr '\n' ',' | cut -c1-160))"
else
  echo "::warning::In the evening the sleep timer did not stand before Previous on the deck"
fi
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez bedtime false > /dev/null 2>&1
key BACK; sleep 1
key MEDIA_PAUSE; sleep 1.5
# Play from a headset or the Control Center while the video stands behind Home: YouTube comes forward
# with it, never its sound alone; and Home's YT Music tile opens the music, not the video left there
# (speed thread's critic, round 20)
key HOME; sleep 12
key MEDIA_PLAY; sleep 6
yshot yt-play-behind-home
yt_log | grep -E "stands behind Home|session play" | tail -n 3 > "$OUT/yt-play-behind-home.txt" 2>&1 || true
grep -q "stands behind Home, YouTube comes forward" "$OUT/yt-play-behind-home.txt" || echo "::warning::Play while a video stood behind Home did not bring YouTube forward"
key MEDIA_PAUSE; sleep 1; key HOME; sleep 12
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es tab music > /dev/null 2>&1; sleep 6
yshot ytm-tile-over-video
yt_log | grep -q "made way: the video .* is let go of" || echo "::warning::The YT Music tile opened over a video left behind Home did not put it away"
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es tab home > /dev/null 2>&1; sleep 3
# Hours away with nothing playing: YouTube opens on Home from its top, not where it stood
# (gap critic, 25 Dec; two seconds stand for the three hours)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ei away_anew 2 > /dev/null 2>&1; sleep 1
# (a slow box stops what was left up to ten seconds after Home came: run 780 counted from then)
key HOME; sleep 14
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" > /dev/null 2>&1; sleep 5
yshot yt-back-anew
yt_log | grep "Home from its top" | tail -n 1 > "$OUT/yt-back-anew.txt" 2>&1 || true
[ -s "$OUT/yt-back-anew.txt" ] || echo "::warning::Hours after it was left YouTube did not open on Home from its top"
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ei away_anew 10800 > /dev/null 2>&1; sleep 1
# What can't be played offers four others at once, and the way to sign in when that is what it takes
key DPAD_DOWN; sleep 0.8
ytn=$(yt_seen)
key DPAD_CENTER; standin_wait "$((ytn + 1))" 3
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es problem login > /dev/null 2>&1; sleep 10
yshot yt-problem
yt_log | grep "to watch instead" | tail -n 1 > "$OUT/yt-problem.txt" 2>&1 || true
grep -q ": [1-9] to watch instead" "$OUT/yt-problem.txt" || echo "::warning::A video that can't play offered nothing to watch instead"
key DPAD_DOWN; sleep 1.2
yshot yt-problem-instead
key BACK; sleep 1
key BACK; sleep 1.5

# Explore: YouTube's Trending, Gaming, News and Sports pages in one tab of the menu, each under
# its own name, what streams live now at its end
adb shell am start -S -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es tab explore > /dev/null 2>&1
sleep 16
yshot yt-explore
yt_log | grep -E "explore: " | tail -n 6 > "$OUT/yt-explore.txt" 2>&1 || true
# (a door to each subject first: the page behind one, and that page narrowed to long videos; critic
# of finding something to watch, 26 Dec)
key DPAD_LEFT; sleep 0.6; key DPAD_RIGHT; sleep 1
key DPAD_CENTER; sleep 7
yshot yt-subject
# (up to the chip chosen, All; Long is the next)
key DPAD_UP; sleep 0.8
key DPAD_RIGHT; sleep 0.8
key DPAD_CENTER; sleep 7
yshot yt-subject-long
yt_log | grep -E "Nature, " | tail -n 2 >> "$OUT/yt-explore.txt" 2>&1 || true
grep -qE "Nature, Long: [1-9]" "$OUT/yt-explore.txt" || echo "::warning::Explore's first door, narrowed to long videos, found none ($(tail -n 1 "$OUT/yt-explore.txt" | cut -c1-160))"
key BACK; sleep 1
# (YouTube took its Trending page away in 2025 and run 557's came back empty: any of the four counts)
grep -qE "explore: [A-Za-z]+ [1-9]" "$OUT/yt-explore.txt" || echo "::warning::Explore found no rows on any of its pages"
# (frames kept out of videos, all of them hung together; then a row of the Library; critic round 79)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es tab home > /dev/null 2>&1; sleep 5
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ei frames_seed 14 > /dev/null 2>&1
for i in $(seq 1 15); do sleep 1; yt_log | grep -q "there for the test" && break; done
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez frames_page true > /dev/null 2>&1; sleep 3
yshot yt-frames
key DPAD_DOWN; key DPAD_RIGHT; sleep 1
yshot yt-frames-second
fn=$(yt_log | grep -c "frames: .* let go" || true)
adb shell input keyevent --longpress DPAD_CENTER; sleep 1.8
yshot yt-frames-menu
key DPAD_DOWN DPAD_DOWN DPAD_CENTER; sleep 1.5
yshot yt-frames-let-go
[ "$(yt_log | grep -c "frames: .* let go" || true)" -gt "$fn" ] || echo "::warning::A kept frame could not be let go from its menu"
key BACK; sleep 1
# (what one is in the middle of keeps its last picture, for its card and for coming back; critic round 80)
yt_log | grep "its picture kept" | tail -n 4 > "$OUT/yt-left.txt" 2>&1 || true
[ -s "$OUT/yt-left.txt" ] || echo "::warning::No video begun kept the picture it was left at"
# Library signed out: what this TV kept, the videos begun here first (function critic round 18)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es tab library > /dev/null 2>&1
sleep 5
yshot yt-library
# (and its rows with the rail closed: the shot above has the rail open over them)
key DPAD_RIGHT; sleep 2
yshot yt-library-rows
yt_log | grep -E "library: " | tail -n 2 > "$OUT/yt-library.txt" 2>&1 || true
# (the videos watched here half a minute or more, seen to their end too: function critic round 19)
grep -q "History on this TV" "$OUT/yt-library.txt" || echo "::warning::Library signed out showed no History on this TV ($(tr '\n' ' ' < "$OUT/yt-library.txt" | cut -c1-200))"
# (the first row's end: See all, its own page with Play all; function critic round 22. The walk
# watched far fewer than 40 videos, so 40 Rights stop on the tile, never on a card OK would play)
adb shell input keyevent $(printf 'DPAD_RIGHT %.0s' $(seq 1 40)); sleep 3
yshot yt-library-see-all
if screen_has "See all"; then
  key DPAD_CENTER; sleep 3
  yshot yt-library-page
  screen_has "Play all" || { sleep 2; screen_has "Play all"; } || echo "::warning::The library row's See all page showed no Play all"
  # (given time to land: run 643's BACK came after the account tab's start below and closed it,
  # the account shots showing Home; function critic round 24)
  key BACK; sleep 3
else
  # (a row of four or fewer has none: all of it shows)
  echo "The library's first row ended in no See all"
fi
# (the history searched in by itself: its days, then a word typed; critic, 26 Dec, round 2)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez yt_past true > /dev/null 2>&1; sleep 5
yshot yt-past
adb shell input text "big"; sleep 3
yshot yt-past-word
yt_log | grep -E "history: .* of .* for" | tail -n 3 > "$OUT/yt-past.txt" 2>&1 || true
grep -qE 'history: [1-9][0-9]* of [1-9][0-9]* for "big"' "$OUT/yt-past.txt" || echo "::warning::The history's own search showed nothing of what was watched ($(tr '\n' ' ' < "$OUT/yt-past.txt" | cut -c1-200))"
key BACK; sleep 1; key BACK; sleep 1
# The account page: what the TV keeps, paused or cleared there (function critic round 21)
# (the tab opens with the rail in focus, open over the page: Right goes into the page first, as
# run 628's shots showed the rail moving instead; five Downs reach Clear History, never pressed:
# a slip onto the switch above it would pause what the later steps count on)
acc_before=$(yt_log | grep -c "account page shown" || true)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es tab account > /dev/null 2>&1
sleep 4
# (asked once more when the tab didn't change: run 658 stayed on the Library)
# (the page's own log line counts too: run 669 showed the page while the screen's text dump failed)
account_up() { [ "$(yt_log | grep -c "account page shown" || true)" -gt "${acc_before:-0}" ] || screen_has "Skipping"; }
if ! account_up; then
  sleep 3
  if ! account_up; then
    adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es tab account > /dev/null 2>&1
    sleep 5
    account_up || echo "::warning::The account tab never opened from its intent"
  fi
fi
# (Right goes to the chip of the part shown; each chip shows its part as it takes the focus, and
# Down goes into it: History is the third, its first Clear row two Downs in, never pressed)
# (Left first: the page may have the focus already or the rail may, by the moment the tab changed;
# from the first chip Left goes to the rail, in the rail it stays there. Run 762 was one chip off)
key DPAD_LEFT; sleep 0.6; key DPAD_RIGHT; sleep 1.5
yshot yt-account
key DPAD_RIGHT; sleep 0.6; key DPAD_RIGHT; sleep 0.6
key DPAD_DOWN DPAD_DOWN; sleep 1.5
yshot yt-account-tv
{ yt_log | grep -q "account: History" || screen_has "Keep history on this TV"; } || echo "::warning::The YouTube account page showed no History part"
key DPAD_UP; sleep 0.4; key DPAD_UP; sleep 0.8
key DPAD_RIGHT; sleep 1.5
yshot yt-account-playback
key BACK; sleep 1

# Guest mode: its row under Sign in; Home then says so beside its name, the Library is empty of
# the owner's History, and ending it brings that back (gap critic, 25 Dec: a guest's evening was
# the owner's history the morning after)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es tab account > /dev/null 2>&1
sleep 3
key DPAD_LEFT; sleep 0.6; key DPAD_RIGHT; sleep 1
key DPAD_DOWN; sleep 0.6
key DPAD_DOWN; sleep 0.8
key DPAD_CENTER
for i in $(seq 1 15); do yt_log | grep -q "guest: has the TV" && break; sleep 1; done
sleep 10
yshot yt-guest-home
if yt_log | grep -q "guest: has the TV"; then
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es tab library > /dev/null 2>&1
  sleep 4
  key DPAD_RIGHT; sleep 1.5
  yshot yt-guest-library
  screen_has "History on this TV" && echo "::warning::The owner's History on this TV showed in guest mode"
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es tab account > /dev/null 2>&1
  sleep 3
  # (from the Library's page the focus comes in on the first chip, Accounts, its Guest row the
  # first under it: one Right more went to Playback and changed the quality, run 751; and run
  # 762 had the focus in the rail, so the guest never left: Left, then Right, as above)
  key DPAD_LEFT; sleep 0.6; key DPAD_RIGHT; sleep 0.8
  key DPAD_DOWN; sleep 0.8
  yshot yt-guest-account
  key DPAD_CENTER
  for i in $(seq 1 15); do yt_log | grep -q "guest: gone" && break; sleep 1; done
  sleep 5
  key DPAD_RIGHT; sleep 1.5
  yshot yt-guest-over
  gl=$(yt_log | grep -c "library: " || true)
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es tab library > /dev/null 2>&1
  sleep 5
  { yt_log | grep -E "guest: "; yt_log | grep -E "library: " | tail -n +"$((gl + 1))"; } | tail -n 6 > "$OUT/yt-guest.txt" 2>&1 || true
  grep -q "guest: gone" "$OUT/yt-guest.txt" || echo "::warning::Guest mode did not end from its row"
  { grep -q "History on this TV" "$OUT/yt-guest.txt" || screen_has "History on this TV"; } || echo "::warning::After guest mode the owner's History on this TV did not come back"
else
  echo "::warning::Guest mode did not start from its row under Account"
fi
key BACK; sleep 1

# The search remembers this TV: the latest watched here before a letter is typed, and what the
# words find among it before YouTube's own answer (gap critic, 25 Dec)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es tab search > /dev/null 2>&1
sleep 4
key DPAD_RIGHT; sleep 1.5
yshot yt-search-remembers
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es yt_search "'big buck'" > /dev/null 2>&1
sleep 11
key DPAD_RIGHT; sleep 1.5
yshot yt-search-found-here
yt_log | grep -E "search: [0-9]+ " | tail -n 6 > "$OUT/yt-search-own.txt" 2>&1 || true
grep -q "Watched on this TV" "$OUT/yt-search-own.txt" || echo "::warning::The empty search did not show what was watched here"
grep -q "From this TV" "$OUT/yt-search-own.txt" || echo "::warning::A search for a video watched here did not find it on this TV"
key BACK; sleep 1; key BACK; sleep 1

# Asked for in words, as the remote's voice sends them: how long is the search's own filter, the rest
# its words; and a filter with nothing under it says so with the way out (critic of finding
# something to watch, 26 Dec)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es find "'long videos about trains'" > /dev/null 2>&1
sleep 11
yshot yt-find-said
yt_log | grep -E "find: " | tail -n 1 > "$OUT/yt-find.txt" 2>&1 || true
grep -qE 'find: "trains" filter [1-9]' "$OUT/yt-find.txt" || echo "::warning::Long videos about trains, said, did not become a search for trains with a length ($(cut -c1-160 "$OUT/yt-find.txt"))"
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es yt_search "'zqxv harbourlanterns 88172|Live'" > /dev/null 2>&1
sleep 9
yshot yt-search-nothing-under
key BACK; sleep 1; key BACK; sleep 1
# (something watched here before, asked for in words: the history, on what they say of it; a series named
# in a search is one card over its episodes, one episode of it by its number first; and where most of an
# answer is Shorts they have a row of their own; critic of finding something to watch, 27 Dec)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es find "'the one about big buck that we watched'" > /dev/null 2>&1
sleep 7
yshot yt-find-past
yt_log | grep -q 'find: "big buck" in the history' || echo "::warning::What was watched before, asked for in words, did not open the history"
key BACK; sleep 1; key BACK; sleep 1
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es yt_search "'crash course astronomy'" > /dev/null 2>&1
sleep 11
key DPAD_RIGHT; sleep 1.5
yshot yt-search-series
yt_log | grep -q "search: a show, " || echo "::warning::A series named in a search had no card of its own"
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es yt_search "'episode 7 of crash course astronomy'" > /dev/null 2>&1
sleep 11
yshot yt-search-episode
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es yt_search "'satisfying shorts'" > /dev/null 2>&1
sleep 11
key DPAD_RIGHT; sleep 0.8; key DPAD_DOWN; sleep 0.8; key DPAD_DOWN; sleep 1.5
yshot yt-search-shorts
key BACK; sleep 1; key BACK; sleep 1

# How long one has, chosen beside Home's name: a quarter of an hour, then what is live; and the card
# in focus said large at the top once the page's own name has gone (the same critic)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es tab home > /dev/null 2>&1
sleep 4
key DPAD_LEFT; sleep 0.6; key DPAD_RIGHT; sleep 1.2
# (asked for beside Play, the last of its buttons)
key DPAD_RIGHT; key DPAD_RIGHT; key DPAD_RIGHT; sleep 0.6
key DPAD_CENTER; sleep 11
yshot yt-time
yt_log | grep -E "home time: " | tail -n 3 > "$OUT/yt-time.txt" 2>&1 || true
grep -qE "home time: About 15 min, [1-9]" "$OUT/yt-time.txt" || echo "::warning::The time chosen beside Home's name showed nothing that fits ($(tr '\n' ' ' < "$OUT/yt-time.txt" | cut -c1-200))"
quick DPAD_CENTER DPAD_CENTER DPAD_CENTER; sleep 7
yshot yt-time-live
key DPAD_CENTER; sleep 2
quick DPAD_DOWN DPAD_DOWN DPAD_DOWN; sleep 2.5
yshot yt-reading-line
key BACK; sleep 1

fi
fi

if want m; then
if piece m1; then
# (on a runner of its own: Home seen once first, for its page on the disk and the stand-in's first play)
if [ "$PART" = m ] || [ "$PART" = m1 ]; then
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" ${YTS[@]+"${YTS[@]}"} > /dev/null 2>&1
  for i in $(seq 1 20); do yt_log | grep -q "home leads with" && break; sleep 1; done
  sleep 6
fi
# YouTube Music: the music tab, then a song in Now Playing (playing the stand-in's sound, its clock
# running, YouTube's own up next beside it), then its words
# (started afresh: the video player above stays open over a plain new intent; a fresh start forgets
# the stand-in, so it is handed over again)
adb shell am start -S -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es tab music ${YTS[@]+"${YTS[@]}"} > /dev/null 2>&1
ytn=$(yt_seen)
sleep 12
shot ytm-home; ycrash ytm-home
# (the emoji font the OS carries, loaded as YouTube opens: the chat's newer emoji drew as boxes without it; looks critic round 24)
# (one filter for the tag: a second spec for it, NeonEmoji:W, replaced the first and hid the I line)
adb logcat -d -s NeonEmoji:I | grep -v "^-" | tail -n 2 > "$OUT/ytm-emoji.txt" 2>&1 || true
grep -q "bundled emoji font loaded" "$OUT/ytm-emoji.txt" || echo "::warning::The bundled emoji font did not load ($(tail -n 1 "$OUT/ytm-emoji.txt" | cut -c1-160))"
key DPAD_DOWN; sleep 2
shot ytm-focus; ycrash ytm-focus
# YouTube Music's moods over the music tab: up to the chips, one to the right of All (New releases), OK
# shows that mood's shelves alone
# (the chips come with YouTube Music's first answer: run 381's emulator had none yet at this point,
# and the keys played a song instead; waited for here, up to 40 s)
for i in $(seq 1 20); do
  yt_log | grep -qE "music moods: [1-9]" && break
  sleep 2
done
# (Up from the first row now leads to the chips; the rows above the one in focus differ from run
# to run, so a hook puts the focus on the chips and the keys pick the mood: runs 387 and 395 went
# up a row too few and played a song or opened an album)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez moods true > /dev/null 2>&1
sleep 2
key DPAD_RIGHT DPAD_CENTER; sleep 9
shot ytm-mood; ycrash ytm-mood
adb logcat -d -s NeonYouTube:I NeonYtMusic:I 2>/dev/null | grep -E "music mood|home \(" | tail -n 4 > "$OUT/ytm-mood.txt" || true
grep -qE "home \([^)]+\): [1-9]" "$OUT/ytm-mood.txt" || echo "::warning::A YouTube Music mood chip brought no shelves"
# Step 4b: YouTube Music's own pages: an album (its songs in order beside its cover, Play and
# Shuffle) and an artist (top songs, albums, singles, videos), found by search
# (held on its way for the first shot: its card's cover and name in their places, the songs shapes)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ei page_hold 8 > /dev/null 2>&1; sleep 1
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es ytm_album "'a night at the opera queen'" > /dev/null 2>&1
for i in $(seq 1 14); do adb logcat -d -s NeonYtMusic:I | grep -q "ytm_album 'a night" && break; sleep 0.5; done
sleep 2.5
shot ytm-page-opens; ycrash ytm-page-opens
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ei page_hold 0 > /dev/null 2>&1
sleep 9
shot ytm-album; ycrash ytm-album
key DPAD_DOWN DPAD_DOWN DPAD_DOWN; sleep 1.5
shot ytm-album-songs; ycrash ytm-album-songs
# (a song from its page: Now Playing says where on the record it is, and the page marks it; critic of
# an evening with music, 26 Dec)
key DPAD_CENTER; sleep 7
shot ytm-record; ycrash ytm-record
yt_log | grep "record of " | tail -n 2 > "$OUT/ytm-record.txt" 2>&1 || true
grep -qE "record of .*song [1-9][0-9]* of [1-9]" "$OUT/ytm-record.txt" || echo "::warning::Now Playing did not find where on its record the song is"
# (Up from the bar stands on the artist and the record, each a door to its page; critic of an evening
# with music, round 4)
key DPAD_UP; sleep 0.6; key DPAD_UP; sleep 1.2
shot ytm-names; ycrash ytm-names
yt_log | grep -q "now playing: on the artist's name" || echo "::warning::Up from Now Playing's bar did not reach the artist's name"
key DPAD_DOWN; sleep 0.6; key DPAD_DOWN; sleep 0.6
# (heard there for its half minute, the record keeps the place: its page and its card say so)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez seek_end true --ei seek_left 150000 > /dev/null 2>&1; sleep 4
yt_log | grep "mark: " | tail -n 3 > "$OUT/ytm-mark.txt" 2>&1 || true
grep -qE "mark: .* at [2-9][0-9]* of [1-9]" "$OUT/ytm-mark.txt" || echo "::warning::A record left partway kept no place in it"
# (the bass in while the page is awake: the song's roots on their way along two strings under the bar,
# and the chord card that lay over the sleeve has gone)
J="adb shell am broadcast -a com.neontokyo.os.JAM"
$J --es jam notes > /dev/null 2>&1; sleep 2; $J --es song demo --es roots play > /dev/null 2>&1
sleep 22
shot ytm-score; ycrash ytm-score
sleep 1.1; shot ytm-score2
$J --es song off --es roots off --es jam stop > /dev/null 2>&1; sleep 1
# (and with no words to sing, the resting screen shows the back of the sleeve)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez no_words true --ez rest true > /dev/null 2>&1; sleep 13
shot ytm-rest-record; ycrash ytm-rest-record
yt_log | grep -q "rest: the back of the sleeve, song [1-9]" || echo "::warning::A record's song with no words did not show the back of its sleeve at rest"
# (the bass in, its roots lie along the foot of the resting screen: the demo bass plays each root of a
# demo song, C Am F G, as it comes; the line knows the round after two times through)
J="adb shell am broadcast -a com.neontokyo.os.JAM"
$J --es jam notes > /dev/null 2>&1; sleep 2; $J --es song demo --es roots play > /dev/null 2>&1
for _ in $(seq 1 30); do adb logcat -d -s JamRoots:I | grep -q "4 in a row" && break; sleep 1.5; done
shot ytm-rest-roots; ycrash ytm-rest-roots
sleep 2.7; shot ytm-rest-roots2; sleep 1.3; shot ytm-rest-roots3
# (a song known by heart: the neck has let go of everything but the two strings and what is played)
$J --ei help 3 > /dev/null 2>&1; sleep 7; shot ytm-rest-roots-heart; ycrash ytm-rest-roots-heart; $J --ei help -1 > /dev/null 2>&1
# (every other round his: the strings in his bass's colour, thin and pale in the record's)
$J --es lead turns > /dev/null 2>&1
for _ in $(seq 1 30); do adb logcat -d -s TheirBass:I | grep -q "yours in" && break; sleep 1; done
sleep 3.5; shot ytm-rest-yours; ycrash ytm-rest-yours
adb logcat -d -s TheirBass:I | tail -n 12 > "$OUT/ytm-rest-lead.txt" 2>&1 || true
grep -q "yours in" "$OUT/ytm-rest-lead.txt" || echo "::warning::In turns with the record no round was ever his"
$J --es lead record > /dev/null 2>&1
adb logcat -d -s JamRoots:I JamSong:I NeonJam:* JamDebug:I | tail -n 60 > "$OUT/ytm-rest-roots.txt" 2>&1 || true
grep -q "4 in a row" "$OUT/ytm-rest-roots.txt" || echo "::warning::The roots under the resting record were not played four in a row by the demo bass"
$J --es song off --es roots off --es jam stop > /dev/null 2>&1; sleep 2
# (and in a song's last fifteen seconds the next one is foretold)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez seek_end true --ei seek_left 14000 > /dev/null 2>&1; sleep 4.5
shot ytm-foretold; ycrash ytm-foretold
yt_log | grep -q "rest: the next song foretold" || echo "::warning::At rest the next song was not foretold in the last seconds"
# (awake, the words' own place holds the record's songs then)
key DPAD_UP; sleep 1
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez lyrics true > /dev/null 2>&1; sleep 5
shot ytm-no-words; ycrash ytm-no-words
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez no_words false --ez lyrics false > /dev/null 2>&1; sleep 1
key BACK; sleep 2
shot ytm-album-marked; ycrash ytm-album-marked
# (the record plays: its page's first button says so and leads there; and what is written about it
# opens whole from its two lines, over the buttons; critic of an evening with music, round 5)
key DPAD_UP DPAD_UP DPAD_UP DPAD_UP; sleep 0.6; key DPAD_UP; sleep 0.8
shot ytm-album-plays; ycrash ytm-album-plays
key DPAD_CENTER; sleep 1.8
if yt_log | grep -q "its notes, [1-9]"; then shot ytm-album-notes; ycrash ytm-album-notes; key DPAD_DOWN; sleep 0.8; key BACK; sleep 1.2
elif yt_log | grep -q "to what plays, song [1-9]"; then echo "::notice::The album's page had no notes to open"; key BACK; sleep 1.5
else echo "::warning::Up from an album's songs reached neither its notes nor the way to what plays"; fi
key BACK; sleep 1.5
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es ytm_artist "'queen'" > /dev/null 2>&1
sleep 9
shot ytm-artist; ycrash ytm-artist
# The artist's Shuffle plays all their songs (the songs shelf's "See all"), not the page's five
# (focus opens on the first chip, Play; Shuffle is right of it; Back from Now Playing returns here)
key DPAD_RIGHT; sleep 1.2
key DPAD_CENTER; sleep 6
yt_log | grep -E "artist shuffle" | tail -n 1 > "$OUT/ytm-artist-shuffle.txt" 2>&1 || true
grep -qE "artist shuffle .*: ([6-9]|[1-9][0-9]+) songs" "$OUT/ytm-artist-shuffle.txt" || echo "::warning::The artist's Shuffle played no more than the page's own songs"
yt_log | grep -E "artist: (a|the) wide picture" | tail -n 2 > "$OUT/ytm-artist-hero.txt" 2>&1 || true
grep -q "artist: a wide picture" "$OUT/ytm-artist-hero.txt" || echo "::warning::The artist's page has no wide picture across its top"
key BACK; sleep 2
# (Back from the music lands on the button it was started from, the page as it stood: gap critic 2's ninth move)
yt_log | grep -E "page: (back on|.* read ahead)" | tail -n 4 > "$OUT/ytm-back.txt" 2>&1 || true
grep -q "page: back on .*Shuffle" "$OUT/ytm-back.txt" || echo "::warning::Back from the artist's music did not land where it was started ($(tr '\n' ' ' < "$OUT/ytm-back.txt" | cut -c1-160))"
# (the top songs stand three beside three under the picture, which stays: Down, then Right to the fourth)
key DPAD_DOWN DPAD_RIGHT; sleep 1.5
shot ytm-artist-down; ycrash ytm-artist-down
# (the picture is the door: an album's sleeve pressed travels to where its page keeps it, held part of the
# way for the shot; looks critic round 73. The top songs are three deep, the albums under them)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ei flight_hold 35 > /dev/null 2>&1; sleep 1
key DPAD_DOWN DPAD_DOWN DPAD_DOWN; sleep 2
key DPAD_CENTER
for i in $(seq 1 16); do yt_log | grep -q "door: held at" && break; sleep 0.4; done
yt_log | grep "door: " | tail -n 3 > "$OUT/ytm-door.txt" 2>&1 || true
grep -q "door: held" "$OUT/ytm-door.txt" || echo "::warning::No sleeve travelled from its card to its page ($(tr '\n' ' ' < "$OUT/ytm-door.txt" | cut -c1-160))"
shot ytm-door; ycrash ytm-door
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ei flight_hold 100 > /dev/null 2>&1; sleep 4
shot ytm-door-in; ycrash ytm-door-in
key BACK; sleep 2
adb logcat -d -s NeonYtMusic:I | tail -n 24 > "$OUT/ytm-music.txt" 2>&1 || true
# (a search gives its songs a shelf of their own, filled from YouTube Music's Songs filter)
grep -qE "search 'queen':.*Songs ([6-9]|[1-9][0-9])" "$OUT/ytm-music.txt" || echo "::warning::YouTube Music's search for queen gave fewer than 6 songs"
# YouTube Music's own answers as they come today (home and its next part, a search, a radio), kept
# gzipped for the parser's tests: the cloud machine that writes the parser can't reach the site
mkdir -p "$OUT/ytm-raw"
python3 - "$OUT/ytm-raw" <<'PYRAW' || echo "::warning::YouTube Music's answers were not kept"
import gzip, json, sys, time, urllib.request
out = sys.argv[1]
ver = "1." + time.strftime("%Y%m%d", time.gmtime(time.time() - 4 * 86400)) + ".01.00"
visitor = None
def ask(endpoint, fields, name):
    global visitor
    client = {"clientName": "WEB_REMIX", "clientVersion": ver, "hl": "en", "gl": "SE"}
    headers = {"Content-Type": "application/json", "Origin": "https://music.youtube.com",
        "Referer": "https://music.youtube.com/", "X-YouTube-Client-Name": "67", "X-YouTube-Client-Version": ver,
        "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"}
    # (one visitor for every ask after the first, as the app does: a page's next part is the visitor's)
    if visitor:
        client["visitorData"] = visitor
        headers["X-Goog-Visitor-Id"] = visitor
    body = {"context": {"client": client, "user": {}}}
    body.update(fields)
    req = urllib.request.Request("https://music.youtube.com/youtubei/v1/" + endpoint + ("&" if "?" in endpoint else "?") + "prettyPrint=false",
        data=json.dumps(body).encode(), headers=headers)
    try:
        raw = urllib.request.urlopen(req, timeout=20).read()
    except Exception as e:
        print(name, "failed:", e); return None
    with gzip.open(f"{out}/{name}.json.gz", "wb") as f: f.write(raw)
    print(name, len(raw), "bytes")
    got = json.loads(raw)
    if not visitor: visitor = (got.get("responseContext") or {}).get("visitorData")
    return got
def find(o, key):
    if isinstance(o, dict):
        for k, v in o.items():
            if k == key: return v
            r = find(v, key)
            if r is not None: return r
    elif isinstance(o, list):
        for v in o:
            r = find(v, key)
            if r is not None: return r
    return None
home = ask("browse", {"browseId": "FEmusic_home"}, "home")
tok = (find(home, "nextContinuationData") or {}).get("continuation") or (find(home, "continuationCommand") or {}).get("token")
if tok:
    ask(f"browse?ctoken={tok}&continuation={tok}&type=next", {}, "home-next")
    ask("browse", {"continuation": tok}, "home-next-body")
ask("browse", {"browseId": "FEmusic_new_releases"}, "new-releases")
ask("browse", {"browseId": "FEmusic_charts"}, "charts")
ask("search", {"query": "queen"}, "search")
ask("next", {"videoId": "fJ9rUzIMcZQ", "playlistId": "RDAMVMfJ9rUzIMcZQ", "isAudioOnly": True, "enablePersistentPlaylistPanel": True,
    "tunerSettingValue": "AUTOMIX_SETTING_NORMAL"}, "radio")
# (a song's own radio, for its album links; an artist's page and an album's; the Songs filter)
ask("next", {"videoId": "BSTsnWoslP4", "playlistId": "RDAMVMBSTsnWoslP4", "isAudioOnly": True, "enablePersistentPlaylistPanel": True,
    "tunerSettingValue": "AUTOMIX_SETTING_NORMAL"}, "radio-song")
ask("browse", {"browseId": "UCEPMVbUzImPl4p8k4LkGevA"}, "artist")
ask("browse", {"browseId": "MPREb_eEpQf8QskKl"}, "album")
ask("search", {"query": "queen", "params": "EgWKAQIIAWoSEAUQChAEEAkQAxAQEA4QFRAR"}, "search-songs")
# (a song's Related tab, the third tab of the radio's answer)
try:
    with gzip.open(f"{out}/radio.json.gz") as f:
        rel = json.load(f)
    tabs = find(rel, "watchNextTabbedResultsRenderer") or {}
    ids = [((t.get("tabRenderer") or {}).get("endpoint") or {}).get("browseEndpoint", {}).get("browseId") for t in tabs.get("tabs", [])]
    rid = next((i for i in ids if i and i.startswith("MPTRt")), None)
    if rid: ask("browse", {"browseId": rid}, "related")
    else: print("related: no MPTRt tab")
except Exception as e:
    print("related failed:", e)
# (a playlist past its first hundred songs: the songs list's own continuation, which the app follows
# up to four more parts; kept as playlist / playlist-next to test the parser against)
try:
    seen = []
    def lists_of(o):
        if isinstance(o, dict):
            b = o.get("browseId")
            if isinstance(b, str) and b.startswith("VL") and b not in seen: seen.append(b)
            for v in o.values(): lists_of(v)
        elif isinstance(o, list):
            for v in o: lists_of(v)
    for name in ("charts", "home"):
        try:
            with gzip.open(f"{out}/{name}.json.gz") as f: lists_of(json.load(f))
        except Exception: pass
    for pid in seen[:6]:
        pl = ask("browse", {"browseId": pid}, "playlist") or {}
        shelf = find(pl, "musicPlaylistShelfRenderer") or {}
        items = shelf.get("contents") or []
        last = (items[-1] if items else {}).get("continuationItemRenderer")
        tok = ((find(last, "continuationCommand") or {}).get("token") if last else None) \
            or (find(shelf.get("continuations") or [], "nextContinuationData") or {}).get("continuation")
        print(f"playlist {pid}: {len(items)} entries, continuation {'yes' if tok else 'no'}")
        if tok:
            ask("browse", {"continuation": tok}, "playlist-next")
            break
except Exception as e:
    print("playlist failed:", e)
PYRAW
# (with the name a song card hands over, so the page shows it rather than the loading bars)
# (and four songs of one's own after it, so Up next is pictured as a queue: the cloud emulator often
# gets no radio from YouTube)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es music fJ9rUzIMcZQ --es title "'Bohemian Rhapsody'" --es channel "'Queen'" \
  --es queue "'djV11Xbc914~Take On Me~a-ha|FTQbiNvZqaY~Africa~TOTO|aQUlA8Hcv4s~Mr. Blue Sky~Electric Light Orchestra|a01QQZyl-_I~Under Pressure~Queen'" > /dev/null 2>&1
if [ ${#YTS[@]} -gt 0 ]; then ytn=$((ytn + 1)); standin_wait "$ytn" 8; else sleep 14; fi
yshot ytm-now-playing
key DPAD_DOWN; sleep 2
yshot ytm-now-playing-down
# The radio after the four songs is YouTube Music's own (its "Start radio"), not YouTube's video picks
adb logcat -d -s NeonYouTube:I NeonYtMusic:I 2>/dev/null | grep -E "radio from|music radio" | tail -n 4 > "$OUT/ytm-radio.txt" || true
grep -q "music radio from fJ9rUzIMcZQ" "$OUT/ytm-radio.txt" || echo "::warning::The music's up next is not YouTube Music's radio"
# Step 4: the music's own modes and menus. Up to the bar and down again lands on Play; two to the
# right is Repeat (once: the queue round), four to the left Shuffle (on), then More (the song's
# menu: radio, party, dislike, playlist, artist); right of More is the queue, where OK held on a
# song opens its own menu (play now, move, remove, a radio from it)
key DPAD_UP DPAD_DOWN DPAD_RIGHT DPAD_RIGHT DPAD_CENTER; sleep 1.5
yshot ytm-repeat
key DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_CENTER; sleep 1.5
# (the artist's Shuffle above left shuffle on as the mode, as YouTube Music does: then this press
# put it off, as in run 387, and one more puts it on for the shot)
if yt_log | grep -E "NeonYouTube: shuffle (on|off)" | tail -n 1 | grep -q "shuffle off"; then
  key DPAD_CENTER; sleep 1.5
fi
yshot ytm-shuffle
# (nine along: the sleep moon keeps its place before More, lit or not)
key DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_CENTER; sleep 2
yshot ytm-more
# The song's Share (second from the foot, above "Clear your queue" while songs are queued by hand):
# its link as a code for a phone, in the menu's own place (function critic round 13)
# (found by its name in the menu's own list of rows: which rows show depends on the queue and the song)
rows=$(yt_log | grep "card menu rows:" | tail -n 1 | sed 's/.*card menu rows: //' | tr -d '\r' | tr '|' '\n')
shn=$(printf '%s\n' "$rows" | grep -n -x "Share" | head -n 1 | cut -d: -f1)
printf '%s\n' "$rows" | grep -q "^Sleep timer" || echo "::warning::Now Playing's More has no Sleep timer row"
at=1
# (then the fade between songs, function critic round 26: OK once is 3 s, three more go round to
# off again, so later steps hear the songs as they are)
fdn=$(printf '%s\n' "$rows" | grep -n "^Fade between songs" | head -n 1 | cut -d: -f1)
if [ -n "$fdn" ]; then
  for _ in $(seq $((at + 1)) "$fdn"); do key DPAD_DOWN; done
  at=$fdn
  key DPAD_CENTER; sleep 1
  yt_log | grep "fade between songs:" | tail -n 1 | grep -q "fade between songs: 3 s" || echo "::warning::Now Playing's Fade between songs did not step to 3 s"
  for _ in 1 2 3; do key DPAD_CENTER; sleep 0.4; done
  sleep 0.6
  yt_log | grep "fade between songs:" | tail -n 1 | grep -q "fade between songs: off" || echo "::warning::Fade between songs did not go round to off"
else
  echo "::warning::Now Playing's More has no Fade between songs row"
fi
# (and which way the radio leans: Familiar, New to me, and as it comes again for the steps after)
rln=$(printf '%s\n' "$rows" | grep -n "^Radio plays" | head -n 1 | cut -d: -f1)
if [ -n "$rln" ] && [ "$rln" -gt "$at" ]; then
  for _ in $(seq $((at + 1)) "$rln"); do key DPAD_DOWN; done
  at=$rln
  key DPAD_CENTER; sleep 0.5; key DPAD_CENTER; sleep 5
  yshot ytm-radio-leans
  yt_log | grep -E "radio plays: |music radio: New" | tail -n 4 > "$OUT/ytm-radio-leans.txt" 2>&1 || true
  grep -q "radio plays: New to me" "$OUT/ytm-radio-leans.txt" || echo "::warning::Now Playing's Radio plays did not step to New to me"
  key DPAD_CENTER; sleep 1
else
  echo "::warning::Now Playing's More has no Radio plays row"
fi
if [ -n "$shn" ]; then
  for _ in $(seq $((at + 1)) "$shn"); do key DPAD_DOWN; done
  key DPAD_CENTER; sleep 2
  yshot ytm-share
  yt_log | grep -q "card menu: share link for" || echo "::warning::The song's Share showed no link (Now Playing's More)"
  # (the song playing can be shared from where it is, and Back goes back to the menu's rows:
  # looks critic round 26)
  key DPAD_CENTER; sleep 0.8
  yt_log | grep -q "card menu: share start at" || echo "::warning::The song's Share had no Start at switch"
  key BACK; sleep 1
  yt_log | grep -q "card menu: back to its rows" || echo "::warning::Back on the song's Share did not go back to the menu's rows"
else
  echo "::warning::Now Playing's More has no Share row"
fi
# (counted from here: run 387's check was met by a YouTube card's menu much earlier, while this
# Back was taken by the music tab's rows under Now Playing)
cmb=$(yt_log | grep -c "card menu: closed by Back" || true)
key BACK; sleep 1.5
cma=$(yt_log | grep -c "card menu: closed by Back" || true)
if [ "${cma:-0}" -le "${cmb:-0}" ]; then echo "::warning::Back did not close the song's menu over Now Playing (run 369 and 387 picked its radio instead)"; fi
key DPAD_RIGHT; sleep 1
adb shell input keyevent --longpress DPAD_CENTER; sleep 1.5
yshot ytm-queue-menu
yt_log | grep -q "card menu: .*(Queue)" || echo "::warning::OK held on a queue song did not open its menu (run 375: Back left the focus on Play, Right went to Next)"
# (Move it: the first song taken up, a step down with the arrows and put down there; then again from
# its second place, a step down and Back: put where it was; critic of an evening with music, round 4)
mvn=$(yt_log | grep "card menu rows: " | tail -n 1 | sed 's/.*card menu rows: //' | tr '|' '\n' | grep -n "Move it" | head -n 1 | cut -d: -f1 || true)
if [ -n "$mvn" ]; then
  for _ in $(seq 2 "$mvn"); do quick DPAD_DOWN; done
  key DPAD_CENTER; sleep 1.2
  key DPAD_DOWN; sleep 0.8
  yshot ytm-queue-carry
  key DPAD_CENTER; sleep 0.8
  yt_log | grep -E "queue: .* (taken up|put down|put back)" | tail -n 4 > "$OUT/ytm-queue-carry.txt" 2>&1 || true
  grep -q "put down, 2 of" "$OUT/ytm-queue-carry.txt" || echo "::warning::A song of the queue was not carried a step down with the arrows ($(tr '\n' ' ' < "$OUT/ytm-queue-carry.txt" | cut -c1-200))"
  adb shell input keyevent --longpress DPAD_CENTER; sleep 1.5
  # (in second place its menu has a row more, Play next, before Move it: read anew, or run 831 played it next)
  mvn=$(yt_log | grep "card menu rows: " | tail -n 1 | sed 's/.*card menu rows: //' | tr '|' '\n' | grep -n "Move it" | head -n 1 | cut -d: -f1 || true)
  for _ in $(seq 2 "${mvn:-3}"); do quick DPAD_DOWN; done
  key DPAD_CENTER; sleep 1.2
  key DPAD_DOWN; sleep 0.8
  key BACK; sleep 0.8
  yt_log | grep -E "queue: .* (taken up|put down|put back)" | tail -n 2 > "$OUT/ytm-queue-back.txt" 2>&1 || true
  grep -q "put back, 2 of" "$OUT/ytm-queue-back.txt" || echo "::warning::The queue's second song, carried from its menu, was not put back where it was ($(tr '\n' ' ' < "$OUT/ytm-queue-back.txt" | cut -c1-200))"
  key DPAD_UP; sleep 0.8
else
  echo "::notice::The queue had one song or none of one's own: nothing to move"
  key BACK; sleep 1.5
fi
# (the sleep timer from ten at night: its choices in one line under the song, the last one taken in
# focus; the moon on the deck after, and off again from its line; critic of an evening with music)
yts() { adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" "$@" > /dev/null 2>&1; }
yts --ez bedtime true --ez sleep_line true; sleep 2.5
yshot ytm-sleep
key DPAD_CENTER; sleep 2
yshot ytm-moon
yt_log | grep "sleep timer:" | tail -n 1 | grep -q "sleep timer: 30 min" || echo "::warning::Now Playing's sleep line did not set 30 min"
sla=$(yt_log | grep -c "sleep line: " || true)
key DPAD_CENTER
for i in 1 2 3 4 5 6; do sleep 1; [ "$(yt_log | grep -c "sleep line: " || true)" -gt "$sla" ] && break; done; sleep 1
# (Off is the last of its choices, one further along where the song's album is known; run 783)
# (its line in the log ends in a comma, which counted for a choice of its own: one Right too many
# left the line for the queue; run 799)
sl=$(yt_log | grep -oE "sleep line: [-0-9,]+" | tail -n 1 | sed 's/,$//' | tr ',' '\n' | wc -l || true)
for i in $(seq 3 "${sl:-6}"); do key DPAD_RIGHT; sleep 0.3; done
yshot ytm-sleep-off
key DPAD_CENTER
for i in 1 2 3 4; do sleep 1; yt_log | grep "sleep timer:" | tail -n 1 | grep -q "sleep timer: off" && break; done
yt_log | grep "sleep timer:" | tail -n 1 | grep -q "sleep timer: off" || echo "::warning::The sleep timer was not put off from its line ($sl choices: $(yt_log | grep -oE "sleep (line|timer): .*" | tail -n 4 | tr '\n' '|'))"
yts --ez bedtime false; sleep 1
# What the screen looks like while the music has it is one's own choice, made on the screen itself:
# the sleeve, a record that turns, a wall of the covers heard here, the artist (Adrian, 30 Dec)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez rest_look true > /dev/null 2>&1; sleep 4
key DPAD_RIGHT; sleep 2.5
yshot ytm-look-record
key DPAD_RIGHT; sleep 5
yshot ytm-look-wall
# (the wall hangs three ways, Up and Down go through them; critic round 79)
key DPAD_DOWN; sleep 3
yshot ytm-look-wall-mixed
key DPAD_DOWN; sleep 3
yshot ytm-look-wall-tilted
yt_log | grep -q "rest look: the wall hung tilted" || echo "::warning::The wall at rest did not hang another way"
key DPAD_CENTER; sleep 1.5
yt_log | grep -q "rest look: wall, kept" || echo "::warning::OK did not keep the look chosen for the resting screen"
key DPAD_DOWN; sleep 1.5
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez rest_look true > /dev/null 2>&1; sleep 4
key DPAD_RIGHT; sleep 3
yshot ytm-look-artist
key DPAD_RIGHT; sleep 2
yshot ytm-look-sleeve
# (the record on its first side, turned over by hand, no run plays half an album; and after ten at night)
yts --es rest_side a; key DPAD_RIGHT; sleep 3.5
yshot ytm-look-side-a
yts --es rest_side b; sleep 1.2
yshot ytm-look-turning
sleep 3
yshot ytm-look-side-b
yt_log | grep -q "turned over to side B" || echo "::warning::The record at rest was never turned over"
yts --ez bedtime true; key DPAD_RIGHT; sleep 34
yshot ytm-look-late
yts --ez bedtime false; key DPAD_LEFT; key DPAD_LEFT; sleep 1
key DPAD_CENTER; sleep 1; key DPAD_DOWN; sleep 1.5
yt_log | grep "rest look: " | tail -n 12 > "$OUT/ytm-look.txt" 2>&1 || true
yt_log | grep -E "repeat|shuffle|card menu|radio|fade between songs|end card" | tail -n 16 > "$OUT/ytm-modes.txt" 2>&1 || true
# Step 6: a party with three guests (their phones' messages handed to the TV by a hook, as if they
# came over the brokers): the host's sheet with the night's rules and the guests, then a guest's
# skip taking the song away at once (no votes, no reactions: Adrian 2026-12-22)
pg() { adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es party_guest "'$1'" > /dev/null 2>&1; }
# (the party lit from the sofa: the way in large while nobody has come, then the first one in, asked
# whose phone it is; party critic, 26 Dec)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez party true > /dev/null 2>&1; sleep 4
yshot ytm-party-empty
screen_has "Or type" || echo "::warning::A party nobody has joined did not show its code large"
# (real songs, as a phone's search finds them: invented ids had no pictures, and the queue's guest
# rows were empty squares in every run's shot)
pg '{"op":"hello","g":"gsara00001","n":"Sara","l":"en"}'; sleep 2.5
yshot ytm-party-first
screen_has "phone yours?" || echo "::warning::The first guest's phone was not offered to run the party"
key BACK; sleep 1
pg '{"op":"hello","g":"gerik00002","n":"Erik","l":"en"}'
pg '{"op":"hello","g":"gmoa000003","n":"Moa","l":"sv"}'
# a phone that typed the code knocks in the lobby and is handed the room's secret (the QR carries it)
pg '{"op":"knock","g":"glea000004","n":"Lea","l":"en"}'
pg '{"op":"add","g":"gsara00001","n":"Sara","id":"yZR4zH9Zy34","t":"Dream On","c":"Aerosmith"}'
pg '{"op":"add","g":"gsara00001","n":"Sara","id":"BciS5krYL80","t":"Hotel California","c":"Eagles"}'
pg '{"op":"add","g":"gerik00002","n":"Erik","id":"ufQUxoidxkM","t":"More Than a Feeling","c":"Boston"}'
# while the guests take turns a phone's "Play next" waits its turn; a guest takes back a song of
# their own, and can't take back someone else's
pg '{"op":"add","g":"gmoa000003","n":"Moa","id":"S-LO6dctBms","t":"Eye of the Tiger","c":"Survivor","next":true}'
pg '{"op":"unqueue","g":"gerik00002","n":"Erik","id":"yZR4zH9Zy34"}'
pg '{"op":"unqueue","g":"gsara00001","n":"Sara","id":"BciS5krYL80"}'
# a guest's search finds songs (YouTube Music's), not only videos
pg '{"op":"search","g":"gerik00002","n":"Erik","q":"plastic love","r":"r1"}'
sleep 2
# (knocked again once the room is surely open: run 596's one knock came 16 ms before the lobby
# opened and was never let in; function critic round 17)
yt_log | grep -q "party knock from Lea: in" || { sleep 1.5; pg '{"op":"knock","g":"glea000004","n":"Lea","l":"en"}'; sleep 1.5; }
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez party true > /dev/null 2>&1
sleep 4
yshot ytm-party-host
# (the sheet's buttons carry their words: round 36's code fitting squeezed them to empty pills, m-137)
screen_has "End party" || echo "::warning::The party sheet's buttons show no words (End party not on screen)"
# (the dump keeps a chip's words though they are clipped in a squeezed pill: the sheet's own word on
# its measure counts too; function critic round 39)
yt_log | grep -E "party sheet: left column (height not known|squeezed)" | tail -n 1 | sed 's/^/::warning::/' || true
# A guest's row opens what the host can do with them: let their phone run the party, or take them out;
# and the library's rule, hidden and shared again (party critic, 26 Dec)
# (from the sheet's foot up through the guests, to what is asked over them)
key DPAD_RIGHT; sleep 0.5; key DPAD_RIGHT; sleep 0.5; key DPAD_RIGHT; sleep 0.8
for i in 1 2 3 4 5 6 7 8 9 10 11; do key DPAD_UP; sleep 0.3; done; sleep 0.6
# (several guests and nobody's phone runs it yet: the first line asks whose does, OK on the first of
# them makes it theirs, and OK on that name again opens what the host can do; run 831)
key DPAD_CENTER; sleep 1.5
screen_has "OK on their name" || echo "::warning::Whose phone runs the party? did not ask for a name"
key DPAD_CENTER; sleep 1.5
key DPAD_CENTER; sleep 1.5
yshot ytm-party-guest
screen_has "Remove them" || echo "::warning::OK on a guest did not open what the host can do with them"
key BACK; sleep 1
host=$(yt_log | grep -oE "party host's phone: (Sara|Erik|Moa|Lea) on" | tail -n 1 | awk '{print $4}' || true)
# (the rules are behind the last line under the guests; looks critic, 27 Dec)
for i in 1 2 3 4 5 6; do key DPAD_DOWN; sleep 0.4; done; sleep 0.6
yshot ytm-party-guests
key DPAD_CENTER; sleep 1.5
screen_has "Fade between songs" || echo "::warning::The party's rules did not open from their line"
for i in 1 2 3 4 5 6 7 8 9 10; do screen_has "Guests pick from your liked songs" && break; key DPAD_DOWN; sleep 0.8; done
yshot ytm-party-library
key DPAD_CENTER; sleep 1.2; key DPAD_CENTER; sleep 1.2
yt_log | grep -q "party library hidden" || echo "::warning::The party's library rule did not turn (or the remote never got to it)"
yt_log | grep "party library" | tail -n 1 | grep -q shared || echo "::warning::The party's library was not shared again"
# (a playlist shared from Spotify: every song in it found; party critic, 26 Dec, round 3)
pg '{"op":"link","g":"gsara00001","n":"Sara","asks":true,"url":"https://open.spotify.com/playlist/37i9dQZF1DX4UtSsGT1Sbe"}'
# (and a second song of Erik's, for the last round to set aside and bring back)
pg '{"op":"add","g":"gerik00002","n":"Erik","id":"GHdj-vZQXl0","t":"Fly-Day Chinatown","c":"Yasuha"}'
# The last round planned for an hour, then its hour come (party critic, 26 Dec)
key DPAD_UP; sleep 0.8; key DPAD_CENTER; sleep 1
yt_log | grep -q "party last round planned in" || echo "::warning::The party's last round could not be planned for an hour"
yshot ytm-party-planned
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez party_due true > /dev/null 2>&1; sleep 2
yshot ytm-party-last
yt_log | grep -q "the hour planned for the last round has come" || echo "::warning::The last round did not come at its hour"
# (OK on the same line opens the party again: the host's phone has a last round of its own to call below)
key DPAD_CENTER; sleep 1
yt_log | grep "party adding" | tail -n 1 | grep -q "adding open" || echo "::warning::OK on the last round did not open the party again"
# (the ways a party takes songs, each told before it is chosen, on a list of their own; looking at them
# changes nothing: party critic, 27 Dec)
pab=$(yt_log | grep -c "party adding" || true)
key DPAD_UP; sleep 0.8; key DPAD_CENTER; sleep 1.2; key DPAD_DOWN; sleep 0.4; key DPAD_DOWN; sleep 1.8
yshot ytm-party-adding
screen_has "ADDING SONGS" || echo "::warning::The ways a party takes songs did not open"
key BACK; sleep 1
[ "$(yt_log | grep -c "party adding" || true)" = "$pab" ] || echo "::warning::Looking at the ways a party takes songs changed how it takes them"
screen_has "Fade between songs" || echo "::warning::Back from the ways a party takes songs did not come back to its rules"
# Back puts the host's sheet away (counted from here: run 387's Back was taken by the music tab's
# rows under Now Playing, and the sheet stayed over the skip and the words)
# (the first Back folds the rules, the second is the sheet's)
key BACK; sleep 1.5
screen_has "Fade between songs" && echo "::warning::Back did not fold the party's rules"
psb=$(yt_log | grep -c "party sheet: closed by Back" || true)
key BACK; sleep 2
psa=$(yt_log | grep -c "party sheet: closed by Back" || true)
if [ "${psa:-0}" -le "${psb:-0}" ]; then echo "::warning::Back did not close the party's sheet (run 369 and 387: it stayed over the music)"; fi
pg '{"op":"skip","g":"gerik00002","n":"Erik"}'; sleep 1
# (on Now Playing: the shot showed the artist's page the sheet had stood over)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez now_playing true > /dev/null 2>&1; sleep 2.5
yshot ytm-party-skipped
# The host's phone calls the last round: one song more each, the second turned away; then open again
case "$host" in Sara) hg=gsara00001 ;; Erik) hg=gerik00002 ;; Moa) hg=gmoa000003 ;; Lea) hg=glea000004 ;; *) hg="" ;; esac
if [ -n "$hg" ]; then
  lrb=$(yt_log | grep -c "party adding last round" || true)
  pg "{\"op\":\"host\",\"g\":\"$hg\",\"n\":\"$host\",\"do\":\"last\"}"; sleep 0.5
  pg '{"op":"add","g":"gmoa000003","n":"Moa","id":"fJ9rUzIMcZQ","t":"Bohemian Rhapsody","c":"Queen"}'; sleep 0.5
  pg '{"op":"add","g":"gmoa000003","n":"Moa","id":"BciS5krYL80","t":"Hotel California","c":"Eagles"}'; sleep 1.5
  lra=$(yt_log | grep -c "party adding last round" || true)
  [ "${lra:-0}" -gt "${lrb:-0}" ] || echo "::warning::The host's phone could not call the last round"
  yt_log | grep -q "the last round, Moa has had theirs" || echo "::warning::In the last round a guest's second song was not turned away"
  pg "{\"op\":\"host\",\"g\":\"$hg\",\"n\":\"$host\",\"do\":\"open\"}"; sleep 0.5
else
  echo "::warning::The party's sheet did not make a guest's phone the host's"
fi
pg '{"op":"host","g":"gnobody009","n":"Nobody","do":"end"}'; sleep 0.5
yt_log | grep -q "party ended from Nobody" && echo "::warning::A phone that is no host's ended the party"
pg '{"op":"bye","g":"gnobody009","n":"Nobody"}'; sleep 0.5
# as one types: the songs alone
pg '{"op":"search","g":"gerik00002","n":"Erik","q":"hotel cal","r":"t1","typed":true}'; sleep 2.5
yt_log | grep -qE 'party typed "hotel cal": [1-9]' || echo "::warning::A guest's search as they type found no songs"
yt_log | grep -E "spotify playlist: |party: one song each|songs back in the line" | tail -n 6 > "$OUT/ytm-party-lists.txt" 2>&1 || true
grep -qE "spotify playlist: [1-9]" "$OUT/ytm-party-lists.txt" || echo "::warning::A Spotify playlist's songs were not found from its link ($(tr '\n' ' ' < "$OUT/ytm-party-lists.txt" | cut -c1-200))"
grep -q "party: one song each" "$OUT/ytm-party-lists.txt" || echo "::warning::The last round left the queue as it was, no song set aside"
grep -q "[1-9] songs back in the line" "$OUT/ytm-party-lists.txt" || echo "::warning::The songs the last round set aside did not come back when it was called off"
# A whole album from a guest's search, its songs in the queue in the guest's own turns (function
# critic round 46: a dozen presses on the phone)
al=$(yt_log | grep 'party search "plastic love"' | grep -oE "MPREb_[A-Za-z0-9_-]+" | tail -n 1 || true)
if [ -n "$al" ]; then
  pg "{\"op\":\"addall\",\"g\":\"gerik00002\",\"n\":\"Erik\",\"id\":\"$al\"}"
  for i in $(seq 1 14); do yt_log | grep -q "party: Erik added [0-9]* songs from a list" && break; sleep 1; done
  sleep 1
  yshot ytm-party-album
  yt_log | grep -q "party: Erik added [1-9][0-9]* songs from a list" || echo "::warning::A guest's whole album did not come into the queue ($al)"
fi
yt_log | grep -E "party" | tail -n 24 > "$OUT/ytm-party.txt" 2>&1 || true
yt_log | grep -q "party knock from Lea: in" || echo "::warning::A typed code's knock was not let in (party lobby)"
yt_log | grep -q "party skip by Erik" || echo "::warning::A guest's skip did not skip the song at once"
yt_log | grep -q "party: Moa's play-next waits its turn" || echo "::warning::A guest's Play next jumped the turns"
yt_log | grep -q "party unqueue by Sara" || echo "::warning::A guest could not take back their own song"
yt_log | grep -q "party unqueue by Erik" && echo "::warning::A guest took back someone else's song"
yt_log | grep -qE "party search \"plastic love\": [1-9]" || echo "::warning::A guest's search found no songs on YouTube Music"
# a second phone named like a guest already in is told apart by a number, and goes with a goodbye
# (function critic round 42)
pg '{"op":"hello","g":"gsara00005","n":"Sara","l":"en"}'; sleep 1.5
yt_log | grep -q "party: a second Sara is Sara 2 here" || echo "::warning::A second phone named Sara was not told apart as Sara 2"
pg '{"op":"bye","g":"gsara00005","n":"Sara"}'; sleep 0.5
# The song's words (the pane's choice is kept; the hook picks it for the shot); a sheet Back
# left up gets one more Back first (run 352's words and rest shots were of the sheet)
if [ "${psa:-0}" -le "${psb:-0}" ]; then key BACK; sleep 1.5; fi
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez lyrics true > /dev/null 2>&1
sleep 8
yshot ytm-lyrics
adb logcat -d -s NeonLyrics:I | tail -n 3 > "$OUT/ytm-lyrics.txt" 2>&1 || true
# (line by line with the remote: down into the words, three lines on, and OK plays from there)
wl=$(yt_log | grep -c "words: plays from line" || true); wo=$(yt_log | grep -c "words: on line" || true)
key DPAD_DOWN; sleep 0.3; quick DPAD_DOWN DPAD_DOWN DPAD_DOWN; sleep 0.9
yshot ytm-lyrics-line
# (a line stood on is let go of after four seconds, which the shot may have taken)
quick DPAD_DOWN DPAD_CENTER; sleep 1.2
yt_log | grep "words: " | tail -n 5 > "$OUT/ytm-lyrics-line.txt" 2>&1 || true
# (only timed words have lines to stand on; the last look-up in the log can be of the song after)
if [ "$(yt_log | grep -c "words: on line" || true)" -gt "$wo" ]; then
  [ "$(yt_log | grep -c "words: plays from line" || true)" -gt "$wl" ] || echo "::warning::OK on a line of the song's words did not play from it"
else echo "::notice::The song's words had no lines to stand on (not timed, or none found)"; fi
# The song's Related (YouTube Music's third tab): songs like it, playlists, artists like this one
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez related true > /dev/null 2>&1
sleep 7
yshot ytm-related
adb logcat -d -s NeonYtMusic:I NeonYouTube:I | grep -E "related for|Related shown" | tail -n 3 > "$OUT/ytm-related.txt" 2>&1 || true
grep -qE "related for .*: [1-9][0-9]* shelves" "$OUT/ytm-related.txt" || echo "::warning::Now Playing's Related tab got no shelves from YouTube Music"
# (back to the words for the rest shot: the pane's choice of them is kept)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez lyrics true > /dev/null 2>&1
sleep 3
# Now Playing at rest (after 45 s with no key; the hook asks at once): the song has the screen,
# its words' line when they are timed; the first key only wakes it
# (the sleeve travels there from Now Playing's own place: ten times slower for one shot of its way,
# the emulator draws four frames a second; gap critic, 25 Dec)
adb shell settings put global animator_duration_scale 10; sleep 0.5
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez rest true > /dev/null 2>&1
sleep 3.5
yshot ytm-rest-travels
adb shell settings put global animator_duration_scale 1
sleep 6
yshot ytm-rest
# (the volume leaves the wall as it is; party critic, 26 Dec)
rwk=$(yt_log | grep -c "rest: woken" || true)
key VOLUME_UP; sleep 0.8; key VOLUME_DOWN; sleep 0.8
[ "$(yt_log | grep -c "rest: woken" || true)" -eq "$rwk" ] || echo "::warning::A volume key woke the resting screen"
yt_log | grep "artist picture: " | tail -n 3 > "$OUT/ytm-rest-picture.txt" 2>&1 || true
grep -q "artist picture: found" "$OUT/ytm-rest-picture.txt" || echo "::warning::The resting screen has no artist's picture behind the words"
# (a media key wakes it and acts at once: Pause pauses, the shot shows it woken; Play plays on
# for the steps after it; function critic round 36)
rpp=$(yt_log | grep -c "remote pause: paused" || true)
key MEDIA_PAUSE; sleep 1.5
yshot ytm-rest-woken
[ "$(yt_log | grep -c "remote pause: paused" || true)" -gt "$rpp" ] || echo "::warning::The remote's Pause at rest did not pause the song"
key MEDIA_PLAY; sleep 1.5
# The network away under the music: the song and the next three are read whole to the disk while it
# plays, so the next one starts from there with YouTube not asked (gap critic, 25 Dec; the hook
# takes the network from the player alone, the emulator keeps its own)
for i in $(seq 1 30); do yt_log | grep -qE "ahead: [0-9]+ of [0-9]+ songs whole" && break; sleep 2; done
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez yt_offline true > /dev/null 2>&1; sleep 2
yshot ytm-offline
key MEDIA_NEXT; sleep 5
yshot ytm-from-disk
yt_log | grep -E "ahead: |offline: " | tail -n 6 > "$OUT/ytm-ahead.txt" 2>&1 || true
grep -qE "ahead: [1-9][0-9]* of" "$OUT/ytm-ahead.txt" || echo "::warning::No songs were read ahead to the disk"
grep -q "plays from the disk" "$OUT/ytm-ahead.txt" || echo "::warning::With the network away the next song did not play from the disk"
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez yt_offline false > /dev/null 2>&1; sleep 1
# Gapless music: in a song's last seconds the next one waits in the player behind it, and the
# music runs into it with no pause (the log says so; the shot shows the next song playing)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez seek_end true --ei seek_left 12000 > /dev/null 2>&1
sleep 15
yshot ytm-gapless
yt_log | grep -E "gapless|stand-in for|join: " | tail -n 6 > "$OUT/ytm-gapless.txt" 2>&1 || true
# (two records' songs: the silence their files end and begin with is cut to a breath, and with the fade
# on they are heard at once; critic of an evening with music, 26 Dec, round 2)
grep -qE "join: ([0-9.]+ s of silence cut|it fades by itself)" "$OUT/ytm-gapless.txt" || echo "::warning::The silence between two songs was not cut ($(grep join "$OUT/ytm-gapless.txt" | tail -n 1 | cut -c1-120))"
# (two songs of the same record run into each other as they were made, with no fade: then the next two; run 853)
for i in 1 2 3; do
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ei song_fade 3 --ez seek_end true --ei seek_left 14000 > /dev/null 2>&1
  sleep 16
  yt_log | grep -E "gapless|join: " | tail -n 4 > "$OUT/ytm-join.txt" 2>&1 || true
  grep -qE "join: ([23][0-9.]* s over each other|it fades by itself)" "$OUT/ytm-join.txt" && break
done
grep -q "join: two of one record" "$OUT/ytm-join.txt" && echo "::notice::Three pairs of songs in a row were each of one record, so none was laid over another"
grep -qE "join: ([23][0-9.]* s over each other|it fades by itself|two of one record)" "$OUT/ytm-join.txt" || echo "::warning::With the fade at 3 s two songs were not heard at once ($(grep join "$OUT/ytm-join.txt" | tail -n 1 | cut -c1-120))"
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ei song_fade 0 > /dev/null 2>&1; sleep 1
# One song giving way to the next, slowed for a shot of the turn: the old sleeve going left, the new
# one coming from the right, its name behind it
adb shell settings put global animator_duration_scale 12; sleep 0.5
key MEDIA_NEXT; sleep 2.6
yshot ytm-turn
adb shell settings put global animator_duration_scale 1; sleep 3
# The party's sheet left up with the music on and the remote put down: the room's wall comes by itself
# (party critic, 26 Dec: begun from the music's tab it never came)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez party true > /dev/null 2>&1; sleep 2
key DPAD_LEFT
for i in $(seq 1 40); do yt_log | grep -q "party: the wall comes by itself" && break; sleep 2; done
sleep 9
yshot ytm-party-wall
yt_log | grep -q "party: the wall comes by itself, from the party's sheet" || echo "::warning::The party's wall did not come by itself from its sheet"
key DPAD_UP; sleep 1.5
# The party ended from its sheet: the songs it heard are offered as a playlist, one OK keeps them
# (gap critic, 25 Dec: a night's songs were gone with the party)
for w in gsara00001:Sara gerik00002:Erik gmoa000003:Moa; do pg "{\"op\":\"unqueueall\",\"g\":\"${w%%:*}\",\"n\":\"${w##*:}\"}"; sleep 0.4; done
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez party_heard true --ez party true > /dev/null 2>&1; sleep 3
key DPAD_RIGHT; sleep 0.5; key DPAD_RIGHT; sleep 0.6
key DPAD_CENTER; sleep 0.8; key DPAD_CENTER; sleep 2
yshot ytm-party-over
key DPAD_CENTER; sleep 2
yshot ytm-party-kept
# (Done; then the rest with no party on: 8 s in, a song with timed words gives its room to them, its
# name small and the line sung large; the first key only wakes it)
# (one known to have them: the party's last had none, and the rest showed what comes next; run 793)
key DPAD_CENTER; sleep 1.5
yts --es music fJ9rUzIMcZQ --es title "'Bohemian Rhapsody'" --es channel "'Queen'"; sleep 10
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez rest true > /dev/null 2>&1; sleep 14
yshot ytm-rest-words
yt_log | grep -q "rest: the words large" || echo "::warning::At rest a song with timed words did not give them the room"
key DPAD_UP; sleep 1
# (over the queue what has been played, and one of them played again with all that waited behind it)
yts --ez played true; sleep 3
yshot ytm-played
yt_log | grep -q "queue: [1-9][0-9]* songs played before this" || echo "::warning::The queue did not open on what was played before"
key DPAD_CENTER; sleep 5
yt_log | grep -q "played again: " || echo "::warning::A song played before was not played again from the queue"
yt_log | grep -E "party over: |on this TV: 'Party" | tail -n 3 > "$OUT/ytm-party-over.txt" 2>&1 || true
grep -q "party over: [1-9]" "$OUT/ytm-party-over.txt" || echo "::warning::Ending the party from its sheet offered no songs to keep"
grep -q "on this TV: 'Party" "$OUT/ytm-party-over.txt" || echo "::warning::The party's songs were not kept as a playlist on this TV"
# A new party's last round: its one song plays out and the party is over by itself, its songs offered
pg '{"op":"hello","g":"gsara00001","n":"Sara","l":"en"}'; sleep 1.5
pg '{"op":"add","g":"gsara00001","n":"Sara","id":"yZR4zH9Zy34","t":"Dream On","c":"Aerosmith"}'; sleep 1
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez party_heard true --ez party_last true > /dev/null 2>&1; sleep 0.8
# (the host's own songs from before are still queued, in turns with hers: past them, to the last one)
for i in 1 2 3 4 5 6 7 8; do key MEDIA_NEXT; sleep 2; yt_log | grep "party last round: " | tail -n 1 | grep -q ": 0 to come" && break; done
sleep 4
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez seek_end true > /dev/null 2>&1
for i in $(seq 1 12); do yt_log | grep -q "the last round has played out" && break; sleep 1; done
sleep 2
yshot ytm-party-played-out
yt_log | grep -q "the last round has played out" || echo "::warning::A party's last round did not end it when its last song had played"
key BACK; sleep 1.5
key BACK; sleep 1; key BACK; sleep 1
# This box's own Listen again: the songs heard above as music (30 s each) stand in the music tab
# after YouTube Music's first shelf (YouTube Music no longer lets the TV account into its own home)
yt_log | grep -E "listen again" | tail -n 4 > "$OUT/ytm-listen-again.txt" 2>&1 || true
if grep -q "listen again" "$OUT/ytm-listen-again.txt"; then
  # (the box's Quick picks come a little after the tab: waited for, so the step down doesn't
  # land on a row they then push away; function critic round 20, m-138)
  qp=$(yt_log | grep -c "quick picks:" || true)
  adb shell am start -S -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es tab music ${YTS[@]+"${YTS[@]}"} > /dev/null 2>&1
  sleep 8
  for i in $(seq 1 20); do [ "$(yt_log | grep -c 'quick picks:' || true)" -gt "$qp" ] && break; sleep 1; done
  sleep 2
  # (no step down: signed out, Listen again leads the tab and has the focus, the box's own Quick
  # picks under it once they come; run 643's one step passed both, function critic round 24)
  sleep 0.5
  yshot ytm-listen-again
  yt_log | grep -E "music rows=|quick picks" | tail -n 6 >> "$OUT/ytm-listen-again.txt" 2>&1 || true
  # (the radios the picks come from: run 563's YouTube Music answered "next" with 403 Forbidden)
  adb logcat -d -s NeonYtMusic:I | grep -E "radio from|next: HTTP|next failed" | tail -n 4 >> "$OUT/ytm-listen-again.txt" 2>&1 || true
  grep -qE "quick picks: [0-9]+ songs from (the radios|YouTube.s picks|YouTube Music.s search)" "$OUT/ytm-listen-again.txt" || echo "::warning::No Quick picks from the songs heard ($(grep "quick picks" "$OUT/ytm-listen-again.txt" | tail -n 1 | cut -c1-160))"
  # (the way back to the music leads the row after the restart: OK on it plays the song from its
  # place with its queue; gap critic, 25 Dec found a queue gone with every restart)
  grep -q "session from disk" "$YT_LIVE" || echo "::warning::The music last played was not kept over the restart"
  # (it leads the tab large, its Play in focus: gap critic, 25 Dec)
  if yt_log | grep -q "music leads with Session"; then
    ytn=$(yt_seen)
    key DPAD_CENTER
    if [ ${#YTS[@]} -gt 0 ]; then standin_wait "$((ytn + 1))" 5; else sleep 8; fi
    yshot ytm-go-on
    yt_log | grep -E "session" | tail -n 4 > "$OUT/ytm-session.txt" 2>&1 || true
    grep -q "session: goes on with" "$OUT/ytm-session.txt" || echo "::warning::OK on the way back to the music did not go on with it"
    key BACK; sleep 2.5
    # (with the music playing there is nothing to go back to: "Your mix" leads instead)
    yshot ytm-your-mix
    yt_log | grep "music leads with" | tail -n 3 >> "$OUT/ytm-session.txt" 2>&1 || true
    grep -q "music leads with Mix" "$OUT/ytm-session.txt" || echo "::warning::Your mix did not lead the music tab while the music played"
    # (Play/Pause held goes to what plays from the tab; left alone, Now Playing comes by itself)
    adb shell input keyevent --longpress MEDIA_PLAY_PAUSE; sleep 2.5
    yshot ytm-held-play
    yt_log | grep -q "to what plays (held): Now Playing" || echo "::warning::Play/Pause held on the music tab did not open Now Playing"
    key BACK; sleep 1.5
    adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez idle_tab true > /dev/null 2>&1; sleep 2
    yt_log | grep -q "to what plays (left alone): Now Playing" || echo "::warning::A tab left alone with music playing did not give way to Now Playing"
    key BACK; sleep 1.5
    # (with the network away the songs on the disk stand first, what needs it stands back)
    adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez yt_offline true > /dev/null 2>&1; sleep 4
    yshot ytm-offline-row
    yt_log | grep -q "offline: [1-9][0-9]* songs on this TV shown first" || echo "::warning::With the network away the music tab did not show this TV's songs first"
    # (and Home, led by the same songs; function critic round 46: "the net away")
    adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es tab home > /dev/null 2>&1; sleep 4
    yshot yt-offline-home
    adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es tab music > /dev/null 2>&1; sleep 1.5
    adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez yt_offline false > /dev/null 2>&1; sleep 1
  else
    echo "::warning::The music tab after a restart did not offer the way back to the music"
  fi
  # Evenings with music here, to play once more, under Mixed for you (gap critic, 25 Dec; three made
  # up of the tab's own songs), and a song's menu with "Less of" its artist
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez diary_test true > /dev/null 2>&1; sleep 3
  adb shell am start -S -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es tab music ${YTS[@]+"${YTS[@]}"} > /dev/null 2>&1
  sleep 14
  key DPAD_DOWN; sleep 0.8
  adb shell input keyevent --longpress DPAD_CENTER; sleep 1.8
  yshot ytm-less-of
  key BACK; sleep 1
  # (which row is which, from the tab's own list: the first is in focus now)
  mrow() { yt_log | grep "music tab: " | tail -n 1 | sed 's/.*music tab: //' | tr -d '\r' | tr '|' '\n' | grep -n -x "$1" | head -n 1 | cut -d: -f1; }
  mat=1
  mgo() { while [ "$mat" -lt "$1" ]; do key DPAD_DOWN; sleep 0.6; mat=$((mat + 1)); done; while [ "$mat" -gt "$1" ]; do key DPAD_UP; sleep 0.6; mat=$((mat - 1)); done; sleep 1.4; }
  # (what the artists played here have put out: the day's look at their pages, and one made up)
  yt_log | grep "new music: " | tail -n 3 > "$OUT/ytm-new-music.txt" 2>&1 || true
  yt_log | grep "music tab: " | tail -n 1 >> "$OUT/ytm-new-music.txt" 2>&1 || true
  nr=$(mrow "New from your artists")
  if [ -n "$nr" ]; then mgo "$nr"; yshot ytm-new-from-artists
  else echo "::warning::The music tab has no row of what is new from one's artists"; fi
  er=$(mrow "Your evenings"); mgo "${er:-4}"
  yshot ytm-evenings
  ytn=$(yt_seen)
  key DPAD_CENTER
  if [ ${#YTS[@]} -gt 0 ]; then standin_wait "$((ytn + 1))" 4; else sleep 8; fi
  yshot ytm-evening-plays
  yt_log | grep -E "diary: |evening: " | tail -n 8 > "$OUT/ytm-evenings.txt" 2>&1 || true
  grep -q "diary: [1-9][0-9]* evenings" "$OUT/ytm-evenings.txt" || echo "::warning::The music tab has no evenings to play once more"
  yt_log | grep -q "diary: .*one a year ago" || echo "::warning::The evening of a year ago is not among Your evenings"
  # A song found by a line of its words, one of those kept on the box (never written out here)
  key BACK; sleep 1
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez words_test true > /dev/null 2>&1; sleep 7
  yshot ytm-found-by-words
  adb logcat -d -s NeonLyrics:I | grep "words: " | tail -n 2 > "$OUT/ytm-found-by-words.txt" 2>&1 || true
  grep -q "words: [1-9][0-9]* songs with what was asked for" "$OUT/ytm-found-by-words.txt" || echo "::warning::A line of a song's words did not find the song"
  # What this TV has gathered of one's taste, in the Library, with a way to answer it
  key BACK; sleep 1
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es tab library > /dev/null 2>&1; sleep 5
  lrow=$(yt_log | grep "library: signed out" | tail -n 1 | sed 's/.*own: //' | tr ',' '\n' | grep -n "Artists you play most" | head -n 1 | cut -d: -f1)
  if [ -n "$lrow" ]; then
    # (into the rows from the menu, then from the first row's card down to it)
    key DPAD_LEFT; sleep 0.6; key DPAD_RIGHT; sleep 1
    for _ in $(seq 2 "$lrow"); do key DPAD_DOWN; sleep 0.3; done
    sleep 1.5
    adb shell input keyevent --longpress DPAD_CENTER; sleep 1.8
    yshot ytm-your-artists
    yt_log | grep "card menu rows: " | tail -n 1 | grep -q "Forget what was played" || echo "::warning::An artist played most has no menu of its own in the Library"
    key BACK; sleep 1
    # (the songs skipped at once twice, each with its way back in; critic of an evening with music, round 5)
    orow=$(yt_log | grep "library: signed out" | tail -n 1 | sed 's/.*own: //' | tr ',' '\n' | grep -n "Left out for now" | head -n 1 | cut -d: -f1)
    if [ -n "$orow" ]; then
      while [ "$lrow" -lt "$orow" ]; do key DPAD_DOWN; sleep 0.4; lrow=$((lrow + 1)); done
      while [ "$lrow" -gt "$orow" ]; do key DPAD_UP; sleep 0.4; lrow=$((lrow - 1)); done
      sleep 1.4; yshot ytm-left-out
    else echo "::warning::The Library has no row of the songs left out for now"; fi
    # The first evening's question on the music tab, asked here though much has been heard: three
    # faces, and the mix they make comes to lead with the focus on its Play (critic of an evening with
    # music, round 5)
    adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es tab music > /dev/null 2>&1; sleep 3
    adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez tastes_test true > /dev/null 2>&1
    for _ in $(seq 1 20); do yt_log | grep -q "tastes: asked under" && break; sleep 0.5; done
    if yt_log | grep -q "tastes: asked under"; then
      # (from the menu into the page, which is where it was left, and up to its head: what leads, then down to the faces)
      for _ in $(seq 1 14); do quick DPAD_UP; done; sleep 1
      key DPAD_LEFT; sleep 0.6; key DPAD_RIGHT; sleep 0.8; key DPAD_DOWN; sleep 1.2
      key DPAD_CENTER; sleep 0.5; key DPAD_RIGHT; sleep 0.5; key DPAD_CENTER; sleep 0.8
      yshot ytm-who
      key DPAD_RIGHT; sleep 0.5; key DPAD_CENTER; sleep 0.4
      for _ in $(seq 1 30); do yt_log | grep -qE "tastes: (the mix is made|no mix)" && break; sleep 0.5; done
      sleep 1.5; yshot ytm-who-mix
      yt_log | grep "tastes: " | tail -n 8 > "$OUT/ytm-who.txt" 2>&1 || true
      grep -q "tastes: the mix is made" "$OUT/ytm-who.txt" || echo "::warning::Three artists said to be liked did not make a mix ($(tail -n 1 "$OUT/ytm-who.txt" | cut -c1-140))"
    else
      yt_log | grep "tastes: " | tail -n 4 > "$OUT/ytm-who.txt" 2>&1 || true
      echo "::warning::Who do you like? was not asked on the music tab ($(tail -n 1 "$OUT/ytm-who.txt" | cut -c1-140))"
    fi
  else echo "::warning::The Library has no row of the artists played most"; fi
  # The night over the box: music left playing behind Home asks, and with no answer it fades out
  # (what asks is the box's own overlay, which these parts run without: runs 771 and 774 never asked)
  adb shell settings put secure enabled_accessibility_services "$PKG/com.lumera.app.overlay.NeonOverlayService"
  adb shell settings put secure accessibility_enabled 1; sleep 3
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez night_away true > /dev/null 2>&1; sleep 9
  yshot home-still-listening
  for i in $(seq 1 25); do yt_log | grep -q "night: the music fades" && break; sleep 1; done
  yt_log | grep "night: " | tail -n 5 > "$OUT/yt-night-away.txt" 2>&1 || true
  grep -q "asked over the box" "$OUT/yt-night-away.txt" || echo "::warning::Music left playing behind Home all night was not asked about"
  grep -q "the music fades" "$OUT/yt-night-away.txt" || echo "::warning::With no answer behind Home the music did not stop"
  adb shell settings delete secure enabled_accessibility_services > /dev/null 2>&1; sleep 1
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" > /dev/null 2>&1; sleep 3
  key BACK; sleep 1; key BACK; sleep 1
else
  echo "::warning::No song was kept for Listen again (a song heard 30 s as music)"
fi
fi
if piece m2; then
# An evening signed in, which no run had seen (critic of the signed-in evening, 25 Dec: 5.5, all of it
# read out of the code): an account made for the test alone, from what a signed-out search finds and
# kept in memory ([YtStandInAccount]). What can be done to its lists is done, once refused too, and
# then one that Google no longer takes.
yta() { adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" "$@" > /dev/null 2>&1; }
menus() { yt_log | grep -c "card menu rows: " || true; }
# (what is one's own about the card stands at the menu's head as marks, Up from its first row)
menu_marks() { yt_log | grep "card menu marks: " | tail -n 1 | sed 's/.*card menu marks: //'; }
menu_rows() { yt_log | grep "card menu rows: " | tail -n 1 | sed 's/.*card menu rows: //'; }
# card_menu <row's words> <tries> [key]: opens the menu of the card in focus, and of the one under it
# (or where that key goes), until one has that row
card_menu() {
  local i n
  for i in $(seq 1 "$2"); do
    n=$(menus)
    adb shell input keyevent --longpress DPAD_CENTER; sleep 1.8
    if [ "$(menus)" -gt "$n" ]; then
      { menu_rows; menu_marks; } | grep -qE "$1" && return 0
      key BACK; sleep 0.6
    fi
    key "${3:-DPAD_DOWN}"; sleep 0.6
  done
  return 1
}
# mark_pick <mark's words>: from the menu's first row up to that mark
mark_pick() {
  local at i
  at=$(menu_marks | tr '|' '\n' | grep -nE "$1" | head -n 1 | cut -d: -f1)
  [ -n "$at" ] || return 1
  key DPAD_UP; for i in $(seq 2 "$at"); do key DPAD_RIGHT; done; sleep 0.6
}
# menu_pick <row's words>: from the menu's first row down to that one (its place read from the log)
menu_pick() {
  local at i
  at=$(menu_rows | tr '|' '\n' | grep -nE "$1" | head -n 1 | cut -d: -f1)
  [ -n "$at" ] || return 1
  for i in $(seq 2 "$at"); do quick DPAD_DOWN; done
}
adb shell am start -S -n "$PKG/com.lumera.app.youtube.YouTubeActivity" ${YTS[@]+"${YTS[@]}"} > /dev/null 2>&1; sleep 8
inn=$(yt_log | grep -c "stand-in account: ready" || true)
yta --es account_test "'Mira Vale'"
for i in $(seq 1 75); do [ "$(yt_log | grep -c "stand-in account: ready" || true)" -gt "$inn" ] && break; sleep 1; done
if [ "$(yt_log | grep -c "stand-in account: ready" || true)" -gt "$inn" ]; then
  sleep 9
  yshot yt-in-home
  # (more like a card, from its menu: YouTube's own suggestions as a page to choose from)
  key DPAD_LEFT; sleep 0.6; key DPAD_RIGHT; sleep 0.8; key DPAD_DOWN; sleep 1
  if card_menu "More like this" 2 && menu_pick "More like this"; then
    sleep 0.5; key DPAD_CENTER; sleep 7
    yshot yt-more-like-this
    screen_has "MORE LIKE THIS" || echo "::warning::More like this opened no page"
  else
    echo "::warning::The card's menu had no More like this ($(menu_rows | cut -c1-200))"
  fi
  key BACK; sleep 1.2
  yta --es tab subscriptions; sleep 6
  key DPAD_LEFT; sleep 0.6; key DPAD_RIGHT; sleep 2
  yshot yt-in-subscriptions
  # (what the channels put up, laid out as an evening paper: critic of finding something, 26 Dec)
  key DPAD_DOWN; sleep 1.2
  yshot yt-in-paper
  yt_log | grep -E "subscriptions: " | tail -n 1 > "$OUT/yt-in-paper.txt" 2>&1 || true
  yt_log | grep -q "subscriptions: a pile of" || echo "::warning::A channel with many new videos had no card of its own"
  grep -qE "subscriptions: .*(New |Latest )" "$OUT/yt-in-paper.txt" || echo "::warning::Subscriptions was not laid out as a paper ($(cut -c1-160 "$OUT/yt-in-paper.txt"))"
  key DPAD_UP; sleep 1
  # (every channel followed, A to Z, behind the row's last tile)
  for i in $(seq 1 13); do quick DPAD_RIGHT; done; sleep 1
  yshot yt-in-channels-end
  key DPAD_CENTER; sleep 2.5
  yshot yt-in-channels
  if screen_has "All channels"; then key BACK; sleep 1; else
    echo "::warning::The row of the account's channels did not end in all of them"
    screen_has "Your channels" || { key BACK; sleep 1; }
  fi
  # (a channel let lead Home by hand, here where there are channels: signed out the tab has none; then
  # Home chooses again, from the card that leads it, so the steps after see Home as ever; critic round 77)
  yta --es tab subscriptions; sleep 5
  for i in $(seq 1 15); do quick DPAD_LEFT; done; sleep 1; key DPAD_RIGHT; sleep 1.5
  yshot yt-mine-lead-from
  if card_menu "Let it lead Home" 3 DPAD_RIGHT && mark_pick "Let it lead Home"; then
    yshot yt-mine-lead-menu
    key DPAD_CENTER; sleep 1.5
    yta --es tab home; sleep 8; for i in $(seq 1 12); do quick DPAD_UP; done; sleep 1.5
    yshot yt-mine-leads
    yt_log | grep -E "was let lead|home leads with" | tail -n 4
    yt_log | grep "home leads with" | tail -n 1 | grep "leads with New" | grep -qv "from your channels" || echo "::warning::A channel could not be let lead Home ($(yt_log | grep -E "home leads with|chooses what leads" | tail -n 2 | tr '\n' ' ' | cut -c1-240))"
    yta --es tab subscriptions; sleep 5
    for i in $(seq 1 15); do quick DPAD_LEFT; done; sleep 1; key DPAD_RIGHT; sleep 1
    if card_menu "Let Home choose" 3 DPAD_RIGHT && mark_pick "Let Home choose"; then key DPAD_CENTER; sleep 1; else
      echo "::warning::Home could not be given back what leads it"; fi
  else
    echo "::warning::No channel in the subscriptions could be let lead Home ($(menu_rows | cut -c1-240))"
  fi
  # (a frame kept out of a video hung over the whole of Home, then Home chooses again; critic round 80)
  yta --ei frames_seed 6; for i in $(seq 1 15); do sleep 1; yt_log | grep -q "there for the test" && break; done
  yta --ez frames_page true; sleep 3
  if card_menu "Open Home on this picture" 2 DPAD_RIGHT && mark_pick "Open Home on this picture"; then
    yshot yt-frame-lead-menu
    key DPAD_CENTER; sleep 1.5; key BACK; sleep 1
    yta --es tab home; sleep 6; for i in $(seq 1 12); do quick DPAD_UP; done; sleep 1.5
    yshot yt-frame-leads
    yt_log | grep "home leads with" | tail -n 1 | grep -q "neon-frame" || echo "::warning::A kept frame did not lead Home ($(yt_log | grep "home leads with" | tail -n 1 | cut -c1-200))"
    yta --ez frames_page true; sleep 3
    if card_menu "Let Home choose" 2 DPAD_RIGHT && mark_pick "Let Home choose"; then key DPAD_CENTER; sleep 1; else echo "::warning::Home could not be given back what leads it from a kept frame"; fi
    key BACK; sleep 1
  else
    echo "::warning::A kept frame could not be let lead Home ($({ menu_rows; menu_marks; } | tr '\n' ' ' | cut -c1-240))"
  fi
  # (and gone: the Library's steps below count its rows)
  yta --ei frames_seed 0; sleep 1.5
  yta --es tab library; sleep 7
  key DPAD_LEFT; sleep 0.6; key DPAD_RIGHT; sleep 2
  yshot yt-in-library
  # (a playlist of one's own: its card's menu, then its page, with what only its owner can do)
  key DPAD_DOWN; sleep 1
  if card_menu "Delete the playlist" 6 DPAD_RIGHT; then
    sleep 0.6; yshot yt-in-playlist-menu
    # (another name from the card: the sheet keeps the focus while it is typed, and the card has it at once)
    if menu_pick "Rename"; then
      n=$(yt_log | grep -c "focus: nothing had it" || true)
      key DPAD_CENTER; sleep 3
      adb shell input text "2" > /dev/null 2>&1; sleep 0.8
      yshot yt-in-rename
      [ "$(yt_log | grep -c "focus: nothing had it" || true)" -gt "$n" ] && echo "::warning::The page under it took the focus from the playlist's new name"
      key 66; sleep 2.5
      # (a real keyboard's Enter is Done; and Done itself, under the six rows of keys)
      yt_log | grep -q "has another name" || { for i in 1 2 3 4 5 6; do quick DPAD_DOWN; done; key DPAD_CENTER; sleep 2; }
      yt_log | grep -q "has another name" || echo "::warning::A playlist could not be given another name from its card"
      yshot yt-in-renamed
      card_menu "Delete the playlist" 3 DPAD_RIGHT || echo "::warning::The playlist's card had not the focus after its new name"
    else
      echo "::warning::A playlist of the account's own had no Rename in its card's menu ($(menu_rows | cut -c1-200))"
    fi
    key BACK; sleep 0.8; key DPAD_CENTER; sleep 5
    yshot yt-in-playlist-page
    screen_has "Rename" || { missed "the playlist's page"; false; } || echo "::warning::A playlist of the account's own had no Rename on its page"
    # (one of its videos taken out: the focus on the one that came into its place)
    n=$(yt_log | grep -c "account: " || true)
    if card_menu "Remove from" 2 && menu_pick "Remove from"; then
      key DPAD_CENTER; sleep 2.5
      yshot yt-in-playlist-removed
      [ "$(yt_log | grep -c "account: " || true)" -gt "$n" ] || echo "::warning::A video was not taken out of the account's own playlist"
    else
      echo "::warning::A video on the account's own playlist could not be taken out of it"
    fi
    # (and Back stands on the playlist's card again, not in the menu at the left)
    n=$(yt_log | grep -c "menu: open" || true)
    key BACK; sleep 2.5
    yshot yt-in-playlist-back
    [ "$(yt_log | grep -c "menu: open" || true)" -gt "$n" ] && echo "::warning::Back from a playlist's page put the focus in the menu at the left"
  else
    echo "::warning::The library's own playlist offered no Delete ($(menu_rows | cut -c1-200))"
  fi
  # (Watch later: a card's menu, then Clear watched, asked twice)
  if card_menu "Remove from Watch later" 9; then
    sleep 0.6; yshot yt-in-later-menu
    if menu_pick "Clear watched"; then
      key DPAD_CENTER; sleep 1
      yshot yt-in-later-asks
      key DPAD_CENTER; sleep 4
      yshot yt-in-later-cleared
      yt_log | grep -q "account: WL off" || echo "::warning::Clear watched took nothing out of Watch later"
    else
      echo "::warning::Watch later's menu had no Clear watched ($(menu_rows | cut -c1-200))"; key BACK; sleep 1
    fi
  else
    echo "::warning::The account's Watch later offered no way out of it ($(menu_rows | cut -c1-200))"
  fi
  # (a new playlist from a card: its name typed on the OS's own keys, or one of the names ready)
  if card_menu "Save to playlist" 3 && menu_pick "Save to playlist"; then
    key DPAD_CENTER; sleep 3
    for i in 1 2 3 4 5 6 7 8 9; do quick DPAD_DOWN; done
    key DPAD_CENTER; sleep 1.2
    key DPAD_CENTER; key DPAD_RIGHT; key DPAD_CENTER; sleep 0.6
    yshot yt-in-new-list-typed
    key DPAD_UP; sleep 0.4; key DPAD_CENTER; sleep 0.8
    yshot yt-in-new-list
    key DPAD_CENTER; sleep 3
    yshot yt-in-new-list-made
    yt_log | grep -q 'new playlist ".*" with .*: made' || echo "::warning::A new playlist could not be made from a card's Save to playlist"
    key BACK; sleep 1
  else
    echo "::warning::A video of the account's library offered no Save to playlist ($(menu_rows | cut -c1-200))"
  fi
  # (YouTube says no: the card stays, and it is said)
  yta --es account_test "'Mira Vale'" --ez account_refuses true; sleep 1.5
  if card_menu "Remove from" 3 && menu_pick "Remove from"; then
    key DPAD_CENTER; sleep 1.8
    yshot yt-in-refused
  fi
  yta --es tab account; sleep 5
  key DPAD_LEFT; sleep 0.6; key DPAD_RIGHT; sleep 1.5
  yshot yt-in-account
  # (the account's own history, paused and let go from the TV: asked twice)
  for i in 1 2 3 4; do
    yt_log | grep -oE "account: (Accounts|Phone|History|Playback|Skipping)$" | tail -n 1 | grep -q History && break
    key DPAD_RIGHT; sleep 1
  done
  key DPAD_DOWN; sleep 0.8
  yshot yt-in-history
  key DPAD_CENTER; sleep 1; key DPAD_DOWN; sleep 0.5; key DPAD_CENTER; sleep 0.8
  yshot yt-in-history-asks
  key DPAD_CENTER; sleep 1.5
  yshot yt-in-history-refused
  yt_log | grep -q "account: history paused: refused" || echo "::warning::The account's history was not asked to pause (or the test's refusal did not reach it)"
  yt_log | grep -q "account: history cleared: refused" || echo "::warning::Clearing the account's history, asked twice, was never asked of YouTube"
  # (another one signs in, with things saved on this TV before: asked where they are to be, kept here,
  # then moved from Account after all, one by one, till none is left)
  n=$(yt_log | grep -c "stand-in account: ready" || true)
  yta --es account_test "'Ola Berg'" --ez account_moves true
  for i in $(seq 1 75); do [ "$(yt_log | grep -c "stand-in account: ready" || true)" -gt "$n" ] && break; sleep 1; done
  sleep 3
  yshot yt-in-move
  if yt_log | grep -q "move in: asked"; then
    key DPAD_DOWN; sleep 0.6; key DPAD_CENTER; sleep 1.5
    yshot yt-in-move-kept
    # (back on the account's page: from the menu to the part it stands on, its History, and to the
    # first part from there, where the row stands)
    yta --es tab library; sleep 3; yta --es tab account; sleep 4
    key DPAD_LEFT; sleep 0.6; key DPAD_RIGHT; sleep 0.8
    for i in 1 2 3 4; do
      yt_log | grep -oE "account: (Accounts|Phone|History|Playback|Skipping)$" | tail -n 1 | grep -q Accounts && break
      key DPAD_LEFT; sleep 0.8
    done
    for i in 1 2 3; do key DPAD_DOWN; sleep 0.4; done
    yshot yt-in-move-row
    key DPAD_CENTER; sleep 1.6
    yshot yt-in-moving
    for i in $(seq 1 25); do yt_log | grep -q "move in: .* taken" && break; sleep 1; done
    sleep 1; yshot yt-in-moved
    m=$(yt_log | grep "move in: .* taken" | tail -n 1 | sed 's/.*move in: //')
    case "$m" in
      "") echo "::warning::What was saved on this TV was never moved to the account (the row under Account not reached?)" ;;
      *) [ "$(echo "$m" | cut -d' ' -f1)" = "$(echo "$m" | cut -d' ' -f3)" ] || echo "::warning::Not all that was saved on this TV went to the account: $m" ;;
    esac
    yta --es tab library; sleep 6
    key DPAD_LEFT; sleep 0.6; key DPAD_RIGHT; sleep 2
    yshot yt-in-moved-library
  else
    echo "::warning::Signed in with things saved on this TV before, it was not asked where they are to be"
  fi
  yta --es account_test "''"; sleep 3
  # (and one signed out by Google: said once, by the tab itself with its way to sign in again)
  yta --es account_lost "'Mira Vale'"; sleep 2
  key DPAD_LEFT; sleep 0.6; key DPAD_RIGHT; sleep 1.5
  yshot yt-in-lost
  yta --es tab library; sleep 5
  key DPAD_LEFT; sleep 0.6; key DPAD_RIGHT; sleep 1.5
  yshot yt-in-lost-library
  yta --es account_lost "''"; sleep 1
else
  echo "::warning::The account made for the test never came ($(yt_log | grep "stand-in account" | tail -n 1 | cut -c1-200))"
fi
fi
if piece m2; then
# (one's own: a row carried to another place, one left out and brought back, a thing kept by the door,
# a record hung on the wall)
yta --es tab home; sleep 7
key DPAD_LEFT; sleep 0.6; key DPAD_RIGHT; sleep 0.8; key DPAD_DOWN; sleep 1; key DPAD_DOWN; sleep 1
if card_menu "Move this row" 3; then
  mark_pick "Move this row"
  yshot yt-mine-menu
  key DPAD_CENTER; sleep 1.2
  yshot yt-mine-carry
  key DPAD_UP; sleep 1
  yshot yt-mine-carried
  key DPAD_CENTER; sleep 1.2
  yshot yt-mine-put
  yt_log | grep -q "mine: home, .* put down as row" || echo "::warning::A row of Home could not be carried"
else
  echo "::warning::A card on Home had no Move this row ($(menu_rows | cut -c1-240))"
fi
if card_menu "Leave out" 3 && menu_pick "Leave out"; then
  key DPAD_CENTER; sleep 1.2
  yshot yt-mine-out
  yt_log | grep -q "mine: home, .* left out" || echo "::warning::A row of Home could not be left out"
  sleep 6
else
  echo "::warning::A card on Home had no Leave out ($(menu_rows | cut -c1-240))"
fi
for i in $(seq 1 16); do quick DPAD_DOWN; done; sleep 1.5
yshot yt-mine-out-foot
# (a row passed over for three evenings says once what can be done with it; a row of one's own; and
# what leads Home chosen by hand: critic round 77)
yta --es tab home; sleep 5
# (up at the page's head before the rows count as passed: each row gone by on the way said it, and it is said once)
for i in $(seq 1 18); do quick DPAD_UP; done; sleep 1.5
yta --ez rows_passed true; key DPAD_DOWN; sleep 2
# (it is said once, on the first such row one comes to)
yshot yt-mine-hint
key DPAD_DOWN; sleep 1
yt_log | grep -q "mine: told that" || echo "::warning::A row passed over did not say it can be moved or left out"
yta --ez rows_passed false
if card_menu "Put in your row" 4 && mark_pick "Put in your row"; then
  key DPAD_CENTER; sleep 1.2
  yshot yt-mine-row-in
  yt_log | grep -q "mine: .* in your row" || echo "::warning::Nothing was put in a row of one's own"
  for i in 1 2 3 4 5 6; do quick DPAD_UP; done; key DPAD_DOWN; sleep 1.5
  yshot yt-mine-row
  # (a second one beside it, the first then carried past it, and the row called something of one's own; critic round 78)
  for d in 1 2 3; do
    key DPAD_DOWN; sleep 1
    card_menu "Put in your row" 2 DPAD_RIGHT && mark_pick "Put in your row" && { key DPAD_CENTER; sleep 1.2; break; }
  done
  for i in 1 2 3 4 5 6; do quick DPAD_UP; done; key DPAD_DOWN; sleep 1.5
  if card_menu "Move it along" 1 DPAD_LEFT && menu_pick "Move it along"; then
    key DPAD_CENTER; sleep 1.2; key DPAD_RIGHT; sleep 0.6
    yshot yt-mine-card-carried
    key DPAD_CENTER; sleep 1
    yshot yt-mine-card-down
    yt_log | grep -q "mine: your row in its own order" || echo "::warning::A card could not be carried along a row of one's own"
  else
    echo "::warning::No card in a row of one's own could be taken up ($(menu_rows | cut -c1-240))"
  fi
  if card_menu "Larger cards in this row" 1 DPAD_LEFT && menu_pick "Larger cards in this row"; then
    key DPAD_CENTER; sleep 1.5
    yshot yt-mine-row-large
    yt_log | grep -q "mine: your row in larger" || echo "::warning::A row of one's own did not take larger cards"
  else
    echo "::warning::A row of one's own did not offer larger cards ($(menu_rows | cut -c1-240))"
  fi
  if card_menu "Its name and colour" 1 DPAD_LEFT && menu_pick "Its name and colour"; then
    key DPAD_CENTER; sleep 1.5
    yshot yt-mine-row-naming
    for i in $(seq 1 30); do echo DEL; done | xargs adb shell input keyevent
    adb shell input text "Rainy%sevenings"; sleep 0.6; adb shell input keyevent ENTER; sleep 1.5
    yshot yt-mine-row-named
    yt_log | grep -q "mine: own-row has a name of one's own" || echo "::warning::A row of one's own could not be named"
  else
    echo "::warning::A row of one's own did not offer a name ($(menu_rows | cut -c1-240))"
  fi
else
  echo "::warning::No card on Home could be put in a row of one's own ($(menu_marks | cut -c1-240))"
fi
yta --es tab music; sleep 7
key DPAD_LEFT; sleep 0.6; key DPAD_RIGHT; sleep 0.8; key DPAD_DOWN; sleep 1; key DPAD_DOWN; sleep 1
if card_menu "Hang on your wall" 6 && mark_pick "Hang on your wall"; then
  key DPAD_CENTER; sleep 1.5
  yshot ytm-mine-hung
  yt_log | grep -q "mine: .* on the wall" || echo "::warning::No record was hung on the wall"
else
  echo "::warning::No record on the music tab could be hung on the wall ($(menu_rows | cut -c1-240))"
fi
if card_menu "Shortcut at the top right" 6 && mark_pick "Shortcut at the top right"; then
  key DPAD_CENTER; sleep 1.5
  yta --es tab home; sleep 6; key DPAD_LEFT; sleep 0.6; key DPAD_RIGHT; sleep 1.5
  yshot yt-mine-door
  yt_log | grep -q "mine: .* by the door" || echo "::warning::Nothing could be kept by the door"
  # (and in by it: up to the head of the page, along to its end)
  key DPAD_UP; key DPAD_RIGHT; key DPAD_RIGHT; key DPAD_RIGHT; sleep 1
  yshot yt-mine-door-lit
  key DPAD_CENTER; sleep 0.5
  yshot yt-mine-door-in
  sleep 3; yshot yt-mine-door-there
  yt_log | grep -q "mine: in by the door" || echo "::warning::What stands by the door could not be gone in to"
  key BACK; sleep 1.5
else
  echo "::warning::No card on the music tab could be kept by the door ($(menu_rows | cut -c1-240))"
fi
# (one's own name for a list)
yta --es tab music; sleep 5
key DPAD_LEFT; sleep 0.6; key DPAD_RIGHT; sleep 0.8; key DPAD_DOWN; sleep 1; key DPAD_DOWN; sleep 1
if card_menu "Your own name" 6 && menu_pick "Your own name"; then
  key DPAD_CENTER; sleep 1.5
  yshot ytm-mine-name
  # (its colour first, over the keys: OK on one is enough)
  key DPAD_UP; sleep 0.5; key DPAD_RIGHT; key DPAD_CENTER; sleep 1
  yshot ytm-mine-colour
  yt_log | grep -q "mine: .* has a colour of one's own" || echo "::warning::A list could not be given a colour of one's own"
  key DPAD_DOWN; sleep 0.5
  for i in $(seq 1 60); do echo DEL; done | xargs adb shell input keyevent
  adb shell input text "Slow%sSundays"; sleep 0.6; adb shell input keyevent ENTER; sleep 1.5
  yshot ytm-mine-named
  yt_log | grep -q "mine: .* has a name of one's own" || echo "::warning::A list could not be given a name of one's own"
else
  echo "::warning::No card on the music tab could be called something else ($(menu_rows | cut -c1-240))"
fi
fi
# (what YouTube Music refused this machine, and in what words)
adb logcat -d -s NeonYtMusic:W | tail -n 40 > "$OUT/ytm-refused.txt" 2>&1 || true
yt_log | grep -E "stand-in account|account: |card menu rows: |focus: |clear watched|move in: |new playlist |has another name|mine: " | tail -n 110 > "$OUT/yt-in.txt" 2>&1 || true
fi
[ -n "$YSRV" ] && { adb reverse --remove tcp:8091 > /dev/null 2>&1; kill "$YSRV" 2> /dev/null; }
[ -n "${YT_LIVE_PID:-}" ] && { kill "$YT_LIVE_PID" 2> /dev/null; rm -f "$YT_LIVE"; }
adb shell settings put global animator_duration_scale 0
# (run 422: the player took no keys for minutes while its video played on, and the app's process
# was replaced twice with no crash written: the app's own stall watch and the system's word on
# its process are kept, and said)
adb logcat -d -s NeonStall:W | grep -v "^-" | head -n 120 > "$OUT/yt-stalls.txt" 2>&1 || true
if grep -q "stalled" "$OUT/yt-stalls.txt"; then echo "::warning::The YouTube app's main thread stalled $(grep -c 'stalled' "$OUT/yt-stalls.txt") times (yt-stalls.txt): $(grep -m1 -A3 'stalled' "$OUT/yt-stalls.txt" | tr '\n' ' ' | cut -c1-240)"; fi
# (a stop the steps asked for themselves, am force-stop, reads "due to from pid": not counted)
adb logcat -d -b events 2>/dev/null | grep -E "am_anr|am_proc_died|am_kill|am_crash" | grep "neontokyo" | grep -v "due to from pid" | tail -n 20 > "$OUT/yt-process.txt" || true
if [ -s "$OUT/yt-process.txt" ]; then echo "::warning::The OS app's process was stopped during the YouTube steps: $(head -2 "$OUT/yt-process.txt" | tr '\n' ' ' | cut -c1-220)"; fi
fi

# --- How fast it answers (piece l) --------------------------------------------------------------
# Every press timed by the app itself (OsAnswer: from the key to the first frame that changed
# anything after it, and how many changed nothing at all), over Home, the Control Center, the settings, the film app, a title's and a person's
# page and YouTube, one after another and each said by itself; then what a page takes to stand when
# its card was rested on (read ahead) and when OK came at once. ANSWERS-l.md is the summary.
if want l; then
# (asked, and waited for until it is said, a minute and a half at most: the app hears it on its main
# thread, and behind a frame of twenty seconds it said nothing within the one second it had, so
# presses that were all there read as none: runs 969 and 970)
asked() {
  local n; n=$(adb logcat -d -s NeonHealth:I | grep -c "answers $1:")
  (timeout 90 adb shell am broadcast -a com.neontokyo.os.HEALTH --es do answers --es label "$1" > /dev/null 2>&1 &)
  for _ in $(seq 1 90); do sleep 1; [ "$(adb logcat -d -s NeonHealth:I | grep -c "answers $1:")" -gt "$n" ] && { sleep 0.5; return 0; }; done
  return 1
}
answers() {
  asked "$1" || true
  adb logcat -d -s NeonHealth:I | tr -d '\r' | grep "answers $1:" | sed 's/.*answers [^:]*: //' > "$OUT/answers-$1.txt"
  { echo; echo "### $2"; echo; sed 's/^/- /' "$OUT/answers-$1.txt"; } >> "$OUT/ANSWERS-l.md"
  [ -s "$OUT/answers-$1.txt" ] || echo "::warning::the app said nothing of how fast it answered on $2"
  asked from || true
}
# (keys from adb never reach the overlay's own filter: the Control Center's come as its own words)
# (the keys go to whatever window has the focus: run 921 sent Home thirteen and the app got none)
in_front() { for _ in $(seq 1 30); do adb shell dumpsys window 2>/dev/null | grep -m1 "mCurrentFocus" | grep -q "$1" && return 0; sleep 1; done
  echo "::warning::$1 never had the keys: $(adb shell dumpsys window 2>/dev/null | grep -m1 mCurrentFocus | tr -d '\r')"; return 1; }
arrows_told() { grep -oE "^arrow: [0-9]+" "$OUT/answers-$1.txt" 2>/dev/null | grep -oE "[0-9]+$" || echo 0; }
over_keys() { for k in "$@"; do adb shell am broadcast -a com.neontokyo.tv.OVERLAY --es show control:key --es key "$k" > /dev/null 2>&1; sleep 0.7; done; }
over() { adb shell am broadcast -a com.neontokyo.tv.OVERLAY --es show "$1" > /dev/null 2>&1; }
walk() { for k in "$@"; do timeout 20 adb shell input keyevent "$k"; sleep 0.6; done; }
echo "# How fast Neon Tokyo OS answers the remote (emulator, software graphics)" > "$OUT/ANSWERS-l.md"
adb logcat -G 16M > /dev/null 2>&1 || true
# (Android never ends an app it takes to be under a debugger for being slow to take a key: in run
# 970 it ended Home five times over, each before its shaders were saved, so each began anew)
adb shell am set-debug-app --persistent "$PKG" > /dev/null 2>&1 || true
adb shell settings put secure enabled_accessibility_services "$PKG/com.lumera.app.overlay.NeonOverlayService"
adb shell settings put secure accessibility_enabled 1
# Home opened, and not one key before it is up: the emulator links every shader of a new install in
# software, half a minute in one frame. A key sent meanwhile had Android end the app for not
# answering it, with the shaders unsaved, so the next start stood as long and died of the next key
# (runs 921, 928, 939, 945, 961, 966; the presses went to the emulator's own launcher and Home's
# count was 0). The app answers a word of ours on its main thread, so its answer says it is free.
home_up() {
  local n; n=$(adb logcat -d -s NeonHealth:I | grep -c "answers up:")
  adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" > /dev/null 2>&1; sleep 12
  adb shell settings put secure enabled_accessibility_services "$PKG/com.lumera.app.overlay.NeonOverlayService"
  (adb shell am broadcast -a com.neontokyo.os.HEALTH --es do answers --es label up > /dev/null 2>&1 &)
  for _ in $(seq 1 45); do [ "$(adb logcat -d -s NeonHealth:I | grep -c "answers up:")" -gt "$n" ] && break; sleep 2; done
  sleep 6; home_was=$(adb shell pidof "$PKG" | tr -d '\r')
}
home_up; in_front NeonHomeActivity || true
# (then a walk that isn't timed, until its frames come at a walking pace, at most five minutes. Its
# process is asked too, as a dead window can keep the focus: Home+CC, run 962)
settled=$((SECONDS + 300))
while [ "$SECONDS" -lt "$settled" ]; do
  anr_wait
  if [ -z "$home_was" ] || [ "$(adb shell pidof "$PKG" | tr -d '\r')" != "$home_was" ] || ! adb shell dumpsys window 2>/dev/null | grep -m1 "mCurrentFocus" | grep -q NeonHomeActivity; then
    echo "Home is not there (process ${home_was:-none}, now $(adb shell pidof "$PKG" | tr -d '\r')): opened again"; home_up
  fi
  walk DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_LEFT DPAD_LEFT DPAD_LEFT; sleep 3
  t=$(adb logcat -d --pid="$(echo "${home_was:-0}" | awk '{print $1 + 0}')" -s NeonAnswer:I | grep "arrow answered" | tail -n 4 | grep -oE "in [0-9]+ ms" | grep -oE "[0-9]+" | sort -n | tail -n 1)
  [ -n "$t" ] && [ "$t" -lt 2500 ] && in_front NeonHomeActivity && { echo "Home answers in $t ms at most, $((SECONDS - settled + 300)) s of walking after it was up"; break; }
done
home_pid=$(adb shell pidof "$PKG" | tr -d '\r')
asked from || true
record answer-home 25
walk DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_DOWN DPAD_RIGHT DPAD_RIGHT DPAD_LEFT DPAD_DOWN DPAD_UP DPAD_UP
record_end answer-home
answers home "Home"
if [ "$(arrows_told home)" -lt 4 ]; then
  echo "::warning::Home told of $(arrows_told home) of 13 arrows, walked again ($([ "$(adb shell pidof "$PKG" | tr -d '\r')" = "$home_pid" ] || echo "Android ended the app meanwhile, ")$(adb shell dumpsys window 2>/dev/null | grep -m1 mCurrentFocus | tr -d '\r'))"
  adb logcat -d -s NeonAnswer:I HomeAmbient:I NeonHome:I | tail -n 40 > "$OUT/answers-home-why.txt" 2>&1 || true
  in_front NeonHomeActivity || true
  walk DPAD_RIGHT DPAD_RIGHT DPAD_LEFT DPAD_LEFT DPAD_DOWN DPAD_RIGHT DPAD_LEFT DPAD_UP
  answers home "Home, once more"
  [ "$(arrows_told home)" -ge 4 ] || fail "Home's presses are not counted: $(arrows_told home) of 8 (answers-home-why.txt)"
fi
over control:main; sleep 5
over_keys DPAD_RIGHT DPAD_LEFT DPAD_DOWN DPAD_RIGHT DPAD_DOWN DPAD_LEFT DPAD_UP DPAD_UP DPAD_DOWN DPAD_CENTER; sleep 1; over_keys DPAD_CENTER; sleep 1
step=$((step + 1)); adb exec-out screencap -p > "$OUT/$(printf "%02d" "$step")-answer-control.png"
over_keys BACK; over off; sleep 2
answers control "The Control Center"
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es panel settings > /dev/null 2>&1; sleep 6
walk DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_UP DPAD_CENTER; sleep 1; walk DPAD_DOWN DPAD_DOWN DPAD_UP BACK; sleep 1; walk DPAD_DOWN BACK; sleep 2
answers settings "Settings"
# The film app, its first profile made
adb shell am start -n "$PKG/com.lumera.app.MainActivity" > /dev/null 2>&1; sleep 10
if screen_has "Create First Profile\\|Create profile"; then
  key DPAD_CENTER; wait_for "call you" 15; sleep 3
  for i in 1 2 3; do adb shell input text "Adrian"; sleep 2; screen_has 'text="Adrian"' && break; sleep 2; done
  key ENTER; sleep 2; screen_has "Enter Name" && { key ENTER; sleep 2; }
  key DPAD_CENTER; sleep 2; key DPAD_CENTER; sleep 4
fi
screen_has "watching?" && key DPAD_CENTER
wait_for "Continue\\|Popular\\|Trending\\|Top" 60 || fail "the film app never showed catalog rows"
sleep 8
asked from || true
walk DPAD_DOWN DPAD_DOWN DPAD_RIGHT DPAD_RIGHT DPAD_LEFT DPAD_DOWN DPAD_RIGHT DPAD_UP DPAD_LEFT DPAD_RIGHT
answers films "The film app's rows"
# (a first page opened and left, so what is timed is the page and not the app's code being read in)
key DPAD_CENTER; sleep 8; key BACK; sleep 3; walk DPAD_RIGHT
# A title rested on for four seconds, then OK; then one more to the right and OK at once
adb logcat -d -s NeonAnswer:I | tr -d '\r' | grep -v "^-" > "$OUT/answers-each.txt" || true
adb logcat -c
sleep 4
record answer-title 14
key DPAD_CENTER; sleep 6
record_end answer-title
shot answer-title
walk DPAD_RIGHT DPAD_LEFT; key BACK; sleep 3
# (both in one go, some milliseconds apart: a thumb that never rested)
adb shell input keyevent DPAD_RIGHT DPAD_CENTER
sleep 8
shot answer-title-at-once
# Down to the faces, the second one rested on, its page; Back, and the next one at once
key DPAD_DOWN DPAD_DOWN; sleep 1.5; key DPAD_RIGHT; sleep 3
key DPAD_CENTER; sleep 4
shot answer-person
key BACK; sleep 3
adb logcat -d -s NeonAhead:I | tr -d '\r' | grep -v "^-" | sed 's/.*NeonAhead: //' > "$OUT/answers-pages.txt"
answers title "A title's page and a person's"
{ echo; echo "### Pages: read ahead, and how long each took to stand"; echo; sed 's/^/- /' "$OUT/answers-pages.txt"; } >> "$OUT/ANSWERS-l.md"
grep -q "read ahead" "$OUT/answers-pages.txt" || echo "::warning::no title was read ahead while its card had the focus"
grep -q "stood after" "$OUT/answers-pages.txt" || echo "::warning::no title's page said how long it took to stand"
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" > /dev/null 2>&1; sleep 14
asked from || true
walk DPAD_DOWN DPAD_RIGHT DPAD_RIGHT DPAD_DOWN DPAD_LEFT DPAD_UP DPAD_UP DPAD_RIGHT DPAD_CENTER; sleep 3
shot answer-youtube
walk BACK
answers youtube "YouTube"
# From a press to the next window: OK on Home's first two tiles, as a thumb does it (everything above
# was opened from here, with no press to time). The app says it itself (OsWay): the new window's first
# frame, and when it is seen where a picture was held over it. (No Back first: on Home it goes back to
# the app it came from, and run 1121's OK was then pressed in YouTube's player)
adb logcat -d -s NeonAnswer:I | tr -d '\r' | grep -v "^-" >> "$OUT/answers-each.txt" || true
adb logcat -c
for to in 0 1; do
  adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" > /dev/null 2>&1; sleep 6
  in_front NeonHomeActivity || continue
  [ "$to" = 1 ] && walk DPAD_RIGHT; sleep 2
  n=$(adb logcat -d -s NeonWay:I | grep -c " > ")
  key DPAD_CENTER
  for _ in $(seq 1 40); do [ "$(adb logcat -d -s NeonWay:I | grep -c " > ")" -gt "$n" ] && break; sleep 1; done
  sleep 2
done
adb logcat -d -s NeonWay:I | tr -d '\r' | grep " > " | sed 's/.*NeonWay *: //' > "$OUT/ways.txt" || true
{ echo; echo "### From a press to the next window"; echo; sed 's/^/- /' "$OUT/ways.txt"; } >> "$OUT/ANSWERS-l.md"
[ -s "$OUT/ways.txt" ] || echo "::warning::no window said how long after the press its first frame came"
# (each press by itself, for the slowest)
adb logcat -d -s NeonAnswer:I | tr -d '\r' | grep -v "^-" >> "$OUT/answers-each.txt" || true
# (this machine draws in software, half a second a frame: judged by when the frame was begun, which
# is the app's own share, and only what is far off: half the presses of a screen later than 400 ms)
for f in "$OUT"/answers-*.txt; do
  grep "frame begun: half" "$f" 2>/dev/null | while read -r line; do
    n=$(echo "$line" | grep -oE "[0-9]+ presses" | head -n 1 | cut -d' ' -f1); h=$(echo "$line" | grep -oE "begun: half [0-9]+" | grep -oE "[0-9]+")
    [ "$n" -ge 4 ] && [ "$h" -gt 400 ] && echo "::warning::slow to answer, $(basename "$f" .txt | sed 's/answers-//'): $line"
  done
done
# (two things this machine's slow drawing has no part in, and so they fail the walk: a page whose
# presses were never counted, and the app's own work for a press, which is a millisecond or two:
# half of a screen's presses over 40 ms is a button that does its work before it answers. One late
# press in a short walk is this machine's now and then, so that is only said)
for f in "$OUT"/answers-*.txt; do
  p=$(basename "$f" .txt | sed 's/answers-//')
  case "$p" in each|pages|home-why) continue ;; esac
  grep -qE "^[A-Za-z ]+: [1-9][0-9]* presses" "$f" || { fail "not one press was counted on $p"; continue; }
  while read -r line; do
    n=$(echo "$line" | grep -oE "[0-9]+ presses" | head -n 1 | cut -d' ' -f1); o=$(echo "$line" | sed -n 's/.*its own work: half \([0-9]*\), 95 of 100 within \([0-9]*\)).*/\1 \2/p')
    [ -n "$o" ] && [ "$n" -ge 4 ] || continue
    [ "${o% *}" -gt 40 ] && fail "slow by its own work on $p: $line" && continue
    [ "${o#* }" -gt 40 ] && echo "::warning::a press with much work of its own on $p: $line"
  done < "$f"
done
cat "$OUT/answers-title.txt" "$OUT/answers-youtube.txt" | grep -q "^[1-9][0-9]* buttons gave" || fail "no button gave under a press: Compose's clickable has another name now (FocusGuard in app/build.gradle.kts)"
cat "$OUT/ANSWERS-l.md" >> "${GITHUB_STEP_SUMMARY:-/dev/null}" 2>/dev/null || true
cat "$OUT/ANSWERS-l.md"
fi

# --- shared: what every part ends with
faults_judge

# The OS app's own journal (OsHealth: its crashes and ends, which a step's logcat -c can't clear)
adb shell cat "/sdcard/Android/data/$PKG/files/health/journal.txt" > "$OUT/journal.txt" 2>/dev/null \
  || adb shell su 0 cat "/data/media/0/Android/data/$PKG/files/health/journal.txt" > "$OUT/journal.txt" 2>/dev/null || true
# (run 544's were empty on the API 30 image: the shell can't read another app's Android/data there)
[ -s "$OUT/journal.txt" ] || adb shell su 0 cat "/data/media/0/Android/data/$PKG/files/health/journal.txt" > "$OUT/journal.txt" 2>/dev/null || true
jc=$(grep -cE "^[0-9-]+ [0-9:]+ .* (CRASH|EXIT) " "$OUT/journal.txt" 2>/dev/null || true)
[ "${jc:-0}" -gt 0 ] && echo "::warning::the OS app's journal has $jc crash(es) or end(s): $(grep -m2 -E "^[0-9-]+ [0-9:]+ .* (CRASH|EXIT) " "$OUT/journal.txt" | cut -c1-200 | tr '\n' ' ') (journal.txt)"
# Only a crash of the OS app itself fails the run (the emulator's own Google services crash now and then)
if adb logcat -d | grep -q "AndroidRuntime: Process: $PKG"; then
  adb logcat -d | grep -B1 -A20 "AndroidRuntime: Process: $PKG" | head -40 > "$OUT/crash.txt"
  fail "the OS app crashed: $(head -3 "$OUT/crash.txt" | tr '\n' ' ')"
fi
clock_told "$OUT/clock.txt"
[ -s "$OUT/FAILURES.txt" ] && exit 1 || exit 0
