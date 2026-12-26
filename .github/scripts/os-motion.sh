#!/usr/bin/env bash
# Neon Tokyo OS motion pass: the OS app's new Apple-style movement recorded as clips, on the
# Android TV image at 1080p (YouTube plays there; the plain 4K image has no working WebView for
# YouTube's sign of life). Clips: switcher.mp4, app-zoom.mp4, film-focus.mp4, yt-motion.mp4, plus stills.
set -u
APK="$1"
OUT="$2"
PKG=${NT_PKG:-com.neontokyo.os}
# Which part of the pass this runner takes (the workflow runs the parts side by side on runners of
# their own, so the whole pass takes as long as its longest part): all, or a, b, c
PART="${3:-all}"
want() { [ "$PART" = all ] || [ "$PART" = "$1" ]; }
mkdir -p "$OUT"
: > "$OUT/FAILURES.txt"
step=0
# (each part numbers its shots from its own place, so the parts' shots sort together)
case "$PART" in b) step=20 ;; c) step=70 ;; esac
fail() { echo "FAIL: $*" | tee -a "$OUT/FAILURES.txt"; }
# One uiautomator dump at a time: the ANR watcher's and a step's ran at once and the second
# crashed the first ("already registered", the speed critic, round 7)
# (the last dump is taken away first: uiautomator says 0 also when it "could not get idle state",
# and the screen before was then read as the one now)
ui_dump() { flock -w 25 /tmp/neon-uidump.lock timeout 25 adb shell "rm -f $1; timeout 20 uiautomator dump $1"; }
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
wait_for() { local i; for i in $(seq 1 "$2"); do screen_has "$1" && return 0; sleep 1; done; return 1; }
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
anr_watch &
ANR_WATCH=$!
trap 'kill $ANR_WATCH ${FAULTS_PID:-} 2>/dev/null' EXIT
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
# The app switcher: the newest card shrinks out of the whole screen, cards glide, Up throws one
# away, holding Up throws them all away (made-up apps: the preview never closes real ones)
# The Top Shelf: the Neon Tokyo tile in focus turns the picture behind Home into what you were
# watching (three well-known films stand in for a history here)
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es shelf demo > /dev/null 2>&1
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
  adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es shelf demo > /dev/null 2>&1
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
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es shelf music > /dev/null 2>&1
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
key DPAD_CENTER
wait_for "Continue\\|Popular\\|Trending\\|Top" 60 || fail "the film app never showed catalog rows"
sleep 8
shot film-home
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

# --- Film and series pages ---------------------------------------------------------------------
# A film's page, the rows under it, a series' page with its seasons and episodes, and the sources
# a held OK on Play opens. Opened the way Neon Home's Continue watching opens them (the profile
# made above is the first, id 1)
open_title() {
  adb shell am start -n "$PKG/com.lumera.app.MainActivity" --ei nt_open_profile 1 \
    --es nt_open_type "$1" --es nt_open_id "$2" --es nt_open_name "'$3'" > /dev/null 2>&1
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
(cd /tmp/addon && python3 -m http.server 8092 --bind 127.0.0.1 > /dev/null 2>&1) & ADDON=$!
adb reverse tcp:8092 tcp:8092 > /dev/null
sleep 1
adb logcat -c
adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_addon "http://localhost:8092/manifest.json" > /dev/null 2>&1
for i in $(seq 1 15); do adb logcat -d -s NeonTokyoCI:I | grep -q "addon " && break; sleep 1; done
adb logcat -d -s NeonTokyoCI:I | grep "addon " | tail -n 1 > "$OUT/addon-log.txt"
grep -q "addon installed" "$OUT/addon-log.txt" || echo "::warning::the made-up sources addon never installed"
open_title movie tt15239678 "Dune: Part Two"
wait_for "Play\\|Resume" 30 || echo "::warning::the film's page never showed its Play button"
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
wait_for "Play\\|Resume" 30 || echo "::warning::the film's page never came back"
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
key BACK; sleep 2
open_title series tt2788316 "Shogun"
wait_for "Play\\|Resume" 30 || echo "::warning::the series' page never showed its Play button"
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

# Live TV as a guide: made-up channels and programmes around now, served from the runner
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
(cd /tmp/iptv && python3 -m http.server 8091 --bind 127.0.0.1 > /dev/null 2>&1) & IPTV=$!
adb reverse tcp:8091 tcp:8091 > /dev/null
sleep 1
adb logcat -c
adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_iptv "http://localhost:8091/demo.m3u" --es nt_epg "http://localhost:8091/guide.xml" --ei nt_remind_lead 240 --es nt_score "'Lulea 2-1 Frolunda'" > /dev/null 2>&1
sleep 14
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
# Down to the hockey channel; resting there, its picture starts live and silent in the window
# beside the guide's hero
key DPAD_DOWN DPAD_DOWN DPAD_DOWN; sleep 5
lshot live-guide-hockey
adb logcat -d -s NeonLive:* | grep "preview" | tail -n 3 > "$OUT/live-preview-log.txt"
# Right moves the guide's time line on: two hours later, then Left twice back to now
key DPAD_RIGHT DPAD_RIGHT; sleep 2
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
key DPAD_LEFT DPAD_LEFT; sleep 6
lshot live-guide-reminder
adb logcat -d -s NeonLive:* | grep "reminder" | tail -n 4 > "$OUT/live-reminder-log.txt"
grep -q "reminder due" "$OUT/live-reminder-log.txt" || echo "::warning::A Live TV reminder never came up"
[ -s /tmp/iptv/hockey.ts ] && { grep -q "preview: playing" "$OUT/live-preview-log.txt" || echo "::warning::The guide's live window never showed a picture"; }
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
  adb logcat -c
  adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_score "'Lulea 3-1 Frolunda'" --ei nt_remind_lead 240 > /dev/null 2>&1
  for i in $(seq 1 40); do adb logcat -d -s NeonLive:* | grep -q "score: Goal" && break; sleep 0.25; done
  # (a moment for the frame after the log: the chip turns GOAL one frame after the new score,
  # run 674 shot the frame between; it stays 8 s)
  # (run 689 shot bare picture at 0.9 s: 1.4 s, well inside the chip's 8 s)
  sleep 1.4
  adb exec-out screencap -p > "$OUT/live-score-goal.png"
  adb logcat -d -s NeonLive:* | grep "score: " | tail -n 2 >> "$OUT/live-score-log.txt"
  grep -q "score: SHL: Luleå – Frölunda 2 – 1 live" "$OUT/live-score-log.txt" || echo "::warning::The hockey match on now never showed its score on the banner"
  grep -q "score: Goal for Luleå" "$OUT/live-score-log.txt" || echo "::warning::A goal while watching never said so"
  sleep 6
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
  key DPAD_LEFT; sleep 0.4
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
  key KEYCODE_0; sleep 2
  adb logcat -d -s NeonLive:* | tail -n 10 > "$OUT/live-list-log.txt"
  grep -q "digits: 4 -> " "$OUT/live-list-log.txt" || echo "::warning::Live TV never tuned a typed channel number"
  grep -q "list: tune" "$OUT/live-list-log.txt" || echo "::warning::The Live TV channel list never tuned a channel"
  key BACK; sleep 3
  # Back in the guide, the channel watched last plays on in the guide's window at once, with its
  # sound (a speaker beside LIVE), the focus on its row
  adb exec-out screencap -p > "$OUT/live-guide-playing-on.png"
  adb logcat -d -s NeonLive:* | grep "preview: \|back in the guide" | tail -n 4 > "$OUT/live-playing-on-log.txt"
  grep -q "preview: playing .* with sound" "$OUT/live-playing-on-log.txt" || echo "::warning::Back in the guide, the channel watched never played on in its window"
  # Back in the guide: the top row, then down to the hockey channel; OK held opens its menu, where
  # "Earlier on Hockey Live" (under "Watch from the start") lists what it showed before off its
  # archive; OK plays the latest of them from its start (logged, no shot), Back leaves it
  quick DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP; sleep 1
  key DPAD_DOWN DPAD_DOWN DPAD_DOWN; sleep 2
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
  # place in the menu moves with the programme's lines); Up to the channel above, OK held,
  # "Open multiview · 2 channels": the two side by side, the sound from the framed one; Right moves the
  # frame and the sound (bare caps, logged); Back leaves
  adb logcat -c
  hold_keys 23 1.4; sleep 1.5
  if tap_seek "Add to multiview"; then
    sleep 1.2
    key DPAD_UP; sleep 1.5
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
      for _ in $(seq 1 40); do [ "$(adb logcat -d -s NeonLive:* | grep -c "player rests")" -ge 2 ] && break; sleep 0.5; done
      rests=$(adb logcat -d -s NeonLive:* | grep -c "player rests")
      sleep 2
      adb shell dumpsys audio 2>/dev/null | tr -d '\r' | grep -E "AudioPlaybackConfiguration.*state:started" > "$OUT/live-multiview-behind.txt" || true
      echo "players that rested behind Home: $rests" | tee -a "$OUT/live-multiview-behind.txt"
      [ "$rests" -ge 2 ] || fail "Live TV's multiview kept playing behind Home ($rests of 2 players let go)"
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
    adb logcat -c
    key DPAD_CENTER
    ended() { adb logcat -d -s NeonLive:I | grep -c "the stream ended, asked for again"; }
    for _ in $(seq 1 45); do [ "$(ended)" -ge 2 ] && break; sleep 1; done
    adb logcat -d | grep -E "LiveTvPlayer: tuned|NeonLive" | tail -n 30 > "$OUT/live-ended-log.txt"
    if ! grep -q "tuned to" "$OUT/live-ended-log.txt"; then echo "::warning::no channel opened for its stream to end"
    elif [ "$(ended)" -lt 2 ]; then echo "::warning::a live channel whose stream ended was not asked for again twice ($(ended))"; fi
    key BACK; sleep 2
  fi
  # A team followed: up to the top row and down to the hockey channel (its match on now, "SHL:
  # Luleå – Frölunda"), OK held, "Remind me of every Luleå match" (tapped by its words): every
  # match of theirs in the guide gets a reminder (logged); the menu again, the focus on the line
  # now "Stop reminding me of every Luleå match" (a bare cap), which OK takes back with its reminders
  # (so none comes up over the walk's later steps)
  quick DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP; sleep 1
  key DPAD_DOWN DPAD_DOWN DPAD_DOWN; sleep 2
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
  (cd /tmp/addon && python3 -m http.server 8092 --bind 127.0.0.1 > /dev/null 2>&1) & ADDON=$!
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
      if wait_for "Play\\|Resume" 30; then sleep 3; adb exec-out screencap -p > "$OUT/page-from-live.png"; fi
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
key BACK; sleep 1
# A film of the catalog on a channel later (the guide's last airing on Cinema Blue): its page
# says so beside Play, "On TV ... · Cinema Blue" (a bare cap with the button in focus)
adb logcat -c
open_title movie tt15239678 "Dune: Part Two"
if wait_for "Play\\|Resume" 30; then
  sleep 4
  if focus_seek "On TV" DPAD_RIGHT 6; then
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
grep -q "on tv: Dune" "$OUT/on-tv-log.txt" || echo "::warning::Dune's page never said it is on TV"
grep -q "on tv: recording Dune" "$OUT/on-tv-log.txt" || echo "::warning::holding On TV recorded nothing"
key BACK; sleep 1.5
kill "$IPTV" 2> /dev/null
adb reverse --remove tcp:8091 > /dev/null 2>&1

# The film player as Neon Tokyo OS draws it (tvOS 26): a test film from the runner, the controls
# coming up, the glass buttons, a scrub with its picture, and the subtitle and audio panels.
# Plain screencaps: a uiautomator dump waits for an idle screen that a playing film never gives
pshot() { step=$((step + 1)); adb exec-out screencap -p > "$OUT/$(printf "%02d-%s" "$step" "$1").png"; echo "step $1"; }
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
  sleep 1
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
  adb shell input keyevent DPAD_CENTER; sleep 12
  pshot player-pause-info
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
  sleep 1.5
  pshot player-start-over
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
  # Back into the app after a film (Adrian 26 Dec, the TCL: a film played, Home, the app opened
  # again from its tile, and the screen stayed dark): a film playing, Home, then the app's own
  # launcher intent as a tile sends it, twice (a few seconds later, and past the 2 min that bring the intro back)
  reenter() {
    adb logcat -c
    adb shell am start -n "$PKG/com.lumera.app.MainActivity" --es nt_play "'http://localhost:8090/Tokyo%20Nights.mp4'" > /dev/null 2>&1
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
    timeout 20 adb shell uiautomator dump /sdcard/re.xml > /dev/null 2>&1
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
      timeout 20 adb shell uiautomator dump /sdcard/re.xml > /dev/null 2>&1
      adb shell cat /sdcard/re.xml 2>/dev/null > "$OUT/reenter-$1-picked.xml"
      texts=$(grep -o 'text="[^"]\+"' "$OUT/reenter-$1-picked.xml" | head -n 12 | tr '\n' ' ')
      echo "after the pick: $texts" >> "$OUT/reenter-$1.txt"
    fi
    [ -n "$texts" ] || echo "::warning::back into the app after a film ($1): nothing on the screen ($(head -n 2 "$OUT/reenter-$1.txt" | tr '\n' ' '))"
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
  grep -q "coming up: [1-9]" "$OUT/coming-up-log.txt" || echo "::warning::the Watchlist showed nothing coming up"
  for i in 1 2 3 4; do key DPAD_DOWN; sleep 0.7; done
  sleep 1.2
  adb exec-out screencap -p > "$OUT/film-watched.png"
  hold_keys 23 1.4; sleep 2
  adb exec-out screencap -p > "$OUT/film-watched-forgot.png"
  adb logcat -d -s NeonWatched:* | tail -n 3 > "$OUT/watched-log.txt"
  grep -q "forgot " "$OUT/watched-log.txt" || echo "::warning::OK held in Watched lately took nothing off the list"
  # ... and OK while its notice stands (6 s) puts it back: Undo (a bare cap, and the log)
  key DPAD_CENTER; sleep 2
  adb exec-out screencap -p > "$OUT/film-watched-undo.png"
  adb logcat -d -s NeonWatched:* | grep "undo:" | tail -n 1 >> "$OUT/watched-log.txt"
  grep -q "undo: " "$OUT/watched-log.txt" || echo "::warning::OK on the Watched lately notice undid nothing"
  # The film home's "On TV now": after its first row, what is on across the test channels (the
  # match first), a tile in focus and the hero saying the programme; OK tunes the channel (bare
  # caps, and the log). Down from the first row, or Up from a row further down
  # (the test channels' streams again for this step, so the hero's live window has a picture:
  # the server stopped after the Live TV steps, and run 684's window said No picture)
  (cd /tmp/iptv && python3 -m http.server 8091 --bind 127.0.0.1 > /dev/null 2>&1) & IPTV=$!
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
  grep -q "playing in the corner" "$OUT/corner-log.txt" || echo "::warning::the player's In the corner button never put the film in the corner"
  grep -q "corner film: full screen" "$OUT/corner-log.txt" || echo "::warning::Play/Pause never brought the corner film back full screen"
  grep -q "stopped (Back held)" "$OUT/corner-log.txt" || echo "::warning::Back held never stopped the corner film"
  grep -q "notice stopped at" "$OUT/corner-log.txt" || echo "::warning::the stopped corner film said nothing of where it stood"
  key BACK; sleep 1
  adb reverse --remove tcp:8090 > /dev/null 2>&1
  kill "$SRV" 2> /dev/null
else
  echo "no test film" > "$OUT/player-log.txt"
fi
key HOME; sleep 2
fi

if want c; then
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
else
  echo "::warning::no YouTube stand-in: the player shots show the cloud's problem page"
fi
# A larger log ring for this part: run 352's player logs pushed the earlier lines out within
# minutes, so counts of "stand-in for" fell back and the Shorts and live steps waited on nothing
adb logcat -G 16M > /dev/null 2>&1 || true
# Plain screencaps while something plays (a uiautomator dump waits for an idle screen that a playing
# video never gives, up to 20 s, and the controls are gone by then)
yshot() { step=$((step + 1)); timeout 30 adb exec-out screencap -p > "$OUT/$(printf "%02d-%s" "$step" "$1").png"; echo "step $1"; ycrash "$1"; }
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
yt_live_on() { kill -0 "$YT_LIVE_PID" 2> /dev/null && return 0; adb logcat -T 1 -s NeonYouTube:I >> "$YT_LIVE" 2> /dev/null & YT_LIVE_PID=$!; echo "the YouTube steps' live log started again"; }
yt_seen() { grep -c 'stand-in for' "$YT_LIVE" 2> /dev/null || true; }
# (and the steps' own checks read it too, each at once where a dump of the ring took seconds)
yt_log() { cat "$YT_LIVE" 2> /dev/null || true; }
# Waits until the stand-in plays the [n]th time (its log line), then a moment for the first frames
standin_wait() { local i; yt_live_on; for i in $(seq 1 40); do [ "$(yt_seen)" -ge "$1" ] && { sleep "${2:-3}"; return 0; }; sleep 1; done; echo "::warning::the YouTube stand-in never played ($1)"; return 1; }
ytn=$(yt_seen)

# YouTube: cards in focus, a tab change out of depth, and a video shrinking into the corner
# while you browse (Back), then growing back (Up from the top of the page)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" ${YTS[@]+"${YTS[@]}"} > /dev/null 2>&1
sleep 12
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
  # the controls come up with the video, over it while it plays
  yshot yt-playing
  # left alone they go after five seconds: the video and nothing over it
  sleep 7
  yshot yt-clear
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
  # The remote's subtitles button opens the subtitles; English on, then the controls go and the
  # words run over the video
  adb shell input keyevent 175; sleep 2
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
    adb shell input keyevent 175; sleep 2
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
    adb shell input keyevent 175; sleep 2
    if ! screen_has "Text size"; then adb shell input keyevent 175; sleep 2; fi
    key DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN
  }
  capsize; key DPAD_CENTER; sleep 1.5
  yshot yt-caption-size
  key BACK; sleep 7
  yshot yt-subtitles-large
  capsize; key DPAD_CENTER DPAD_CENTER DPAD_CENTER; sleep 1
  key BACK; sleep 2
  yt_log | grep -E "caption size" | tail -n 4 > "$OUT/yt-caption-size.txt" 2>&1 || true
  grep -q "caption size Large" "$OUT/yt-caption-size.txt" || echo "::warning::The subtitles' Text size row did not step to Large"
  grep -q "caption size Standard" "$OUT/yt-caption-size.txt" || echo "::warning::The subtitles' size did not go round to Standard again"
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
key BACK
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
done
[ "$(adb logcat -d -s YtPlayer:I | grep -c "mini: grows back")" -gt "$grow_base" ] || echo "::warning::Up never brought the corner video back to the whole screen"
sleep 3
yshot yt-grown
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
  if [ "$(yt_log | grep -c "end card: " || true)" -gt "${ecb:-0}" ]; then
    key MEDIA_PLAY; sleep 2.5
    yt_log | grep -q "end card: .* played again" || echo "::warning::The remote's Play on the end card did not play the video again"
  else
    echo "::warning::No end card over a video that ended with Autoplay off"
  fi
  yt_log | grep -E "end card: |autoplay (on|off)" | tail -n 6 > "$OUT/yt-end-card.txt" 2>&1 || true
  adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez autoplay true > /dev/null 2>&1
fi
record_end yt-motion

# Shorts (step 5): three as a row of them plays them, the upright stand-in looping in the middle,
# the Short's words beside it; Down goes to the next one
ytn=$(yt_seen)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es shorts "'jNQXAC9IVRw|9bZkp7q19f0|kJQP7kiw5Fk'" > /dev/null 2>&1
if [ ${#YTS[@]} -gt 0 ]; then ytn=$((ytn + 1)); standin_wait "$ytn" 6; else sleep 12; fi
yshot yt-shorts
key DPAD_DOWN
if [ ${#YTS[@]} -gt 0 ]; then ytn=$((ytn + 1)); standin_wait "$ytn" 6; else sleep 10; fi
yshot yt-shorts-next
key BACK; sleep 1.5
yt_log | grep -E "shorts" | tail -n 8 > "$OUT/yt-shorts.txt" 2>&1 || true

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
# Shorts in the menu down the left (started afresh on Home): the menu opens on Home, Down is
# Shorts, OK goes straight into the Shorts player as YouTube's TV app does
adb shell am start -S -n "$PKG/com.lumera.app.youtube.YouTubeActivity" ${YTS[@]+"${YTS[@]}"} > /dev/null 2>&1
ytn=$(yt_seen)
sleep 12
quick DPAD_LEFT DPAD_LEFT DPAD_LEFT
sleep 1.2
key DPAD_DOWN; sleep 1.2
yshot yt-rail-shorts
key DPAD_CENTER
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
key BACK; sleep 1
key BACK; sleep 1
key BACK; sleep 1.5

# A second video watched past half a minute, so History on this TV holds two and its library row
# ends in See all (run 636's held one, and the tile shows from two); paused by its media key, which
# keeps the place at once
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es video aqz-KE-bpKQ --es title "'Big Buck Bunny 60fps 4K - Official Blender Foundation Short Film'" --es channel "'Blender'" > /dev/null 2>&1
sleep 40
key MEDIA_PAUSE; sleep 1.5
key BACK; sleep 1
key BACK; sleep 1.5

# Explore: YouTube's Trending, Gaming, News and Sports pages in one tab of the menu, each under
# its own name, what streams live now at its end
adb shell am start -S -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es tab explore > /dev/null 2>&1
sleep 16
yshot yt-explore
yt_log | grep -E "explore: " | tail -n 6 > "$OUT/yt-explore.txt" 2>&1 || true
# (YouTube took its Trending page away in 2025 and run 557's came back empty: any of the four counts)
grep -qE "explore: [A-Za-z]+ [1-9]" "$OUT/yt-explore.txt" || echo "::warning::Explore found no rows on any of its pages"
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
  screen_has "Play all" || echo "::warning::The library row's See all page showed no Play all"
  # (given time to land: run 643's BACK came after the account tab's start below and closed it,
  # the account shots showing Home; function critic round 24)
  key BACK; sleep 3
else
  echo "::warning::The library's first row ended in no See all"
fi
# The account page: what the TV keeps, paused or cleared there (function critic round 21)
# (the tab opens with the rail in focus, open over the page: Right goes into the page first, as
# run 628's shots showed the rail moving instead; four Downs reach Clear History, never pressed:
# a slip onto the switch above it would pause what the later steps count on)
acc_before=$(yt_log | grep -c "account page shown" || true)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es tab account > /dev/null 2>&1
sleep 4
# (asked once more when the tab didn't change: run 658 stayed on the Library)
# (the page's own log line counts too: run 669 showed the page while the screen's text dump failed)
account_up() { [ "$(yt_log | grep -c "account page shown" || true)" -gt "${acc_before:-0}" ] || screen_has "YOUR PHONE"; }
if ! account_up; then
  sleep 3
  if ! account_up; then
    adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es tab account > /dev/null 2>&1
    sleep 5
    account_up || echo "::warning::The account tab never opened from its intent"
  fi
fi
key DPAD_RIGHT; sleep 1.5
yshot yt-account
key DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN; sleep 1.5
yshot yt-account-tv
screen_has "ON THIS TV" || echo "::warning::The YouTube account page showed no ON THIS TV settings"
key BACK; sleep 1

# YouTube Music: the music tab, then a song in Now Playing (playing the stand-in's sound, its clock
# running, YouTube's own up next beside it), then its words
# (started afresh: the video player above stays open over a plain new intent; a fresh start forgets
# the stand-in, so it is handed over again)
adb shell am start -S -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es tab music ${YTS[@]+"${YTS[@]}"} > /dev/null 2>&1
ytn=$(yt_seen)
sleep 12
shot ytm-home; ycrash ytm-home
# (the emoji font the OS carries, loaded half a second after the first screen of the process just
# started: the chat's newer emoji drew as boxes without it; looks critic round 24)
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
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es ytm_album "'a night at the opera queen'" > /dev/null 2>&1
sleep 9
shot ytm-album; ycrash ytm-album
key DPAD_DOWN DPAD_DOWN DPAD_DOWN; sleep 1.5
shot ytm-album-songs; ycrash ytm-album-songs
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
key BACK; sleep 1.5
key DPAD_DOWN; sleep 1.5
shot ytm-artist-down; ycrash ytm-artist-down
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
key DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_CENTER; sleep 2
yshot ytm-more
# The song's Share (second from the foot, above "Clear your queue" while songs are queued by hand):
# its link as a code for a phone, in the menu's own place (function critic round 13)
# (found by its name in the menu's own list of rows: which rows show depends on the queue and the song)
rows=$(yt_log | grep "card menu rows:" | tail -n 1 | sed 's/.*card menu rows: //' | tr -d '\r' | tr '|' '\n')
shn=$(printf '%s\n' "$rows" | grep -n -x "Share" | head -n 1 | cut -d: -f1)
# (first the sleep timer just above it, function critic round 14: OK once is 15 min, shown under
# the bar; five more go round to off again, so it never pauses a later step)
sln=$(printf '%s\n' "$rows" | grep -n "^Sleep timer" | head -n 1 | cut -d: -f1)
at=1
if [ -n "$sln" ]; then
  for _ in $(seq 2 "$sln"); do key DPAD_DOWN; done
  at=$sln
  key DPAD_CENTER; sleep 1.5
  yshot ytm-sleep
  yt_log | grep -q "sleep timer: 15 min" || echo "::warning::Now Playing's sleep timer did not start at 15 min"
  for _ in 1 2 3 4 5; do key DPAD_CENTER; sleep 0.4; done
  sleep 1
  yt_log | grep "sleep timer:" | tail -n 1 | grep -q "sleep timer: off" || echo "::warning::The sleep timer did not go round to off"
else
  echo "::warning::Now Playing's More has no Sleep timer row"
fi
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
key BACK; sleep 1.5
yt_log | grep -E "repeat|shuffle|card menu|radio|fade between songs|end card" | tail -n 16 > "$OUT/ytm-modes.txt" 2>&1 || true
# Step 6: a party with three guests (their phones' messages handed to the TV by a hook, as if they
# came over the brokers): the host's sheet with the night's rules and the guests, then a guest's
# skip taking the song away at once (no votes, no reactions: Adrian 2026-12-22)
pg() { adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es party_guest "'$1'" > /dev/null 2>&1; }
# (real songs, as a phone's search finds them: invented ids had no pictures, and the queue's guest
# rows were empty squares in every run's shot)
pg '{"op":"hello","g":"gsara00001","n":"Sara","l":"en"}'; sleep 1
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
# Back puts the host's sheet away (counted from here: run 387's Back was taken by the music tab's
# rows under Now Playing, and the sheet stayed over the skip and the words)
psb=$(yt_log | grep -c "party sheet: closed by Back" || true)
key BACK; sleep 2
psa=$(yt_log | grep -c "party sheet: closed by Back" || true)
if [ "${psa:-0}" -le "${psb:-0}" ]; then echo "::warning::Back did not close the party's sheet (run 369 and 387: it stayed over the music)"; fi
pg '{"op":"skip","g":"gerik00002","n":"Erik"}'; sleep 3
yshot ytm-party-skipped
yt_log | grep -E "party" | tail -n 24 > "$OUT/ytm-party.txt" 2>&1 || true
yt_log | grep -q "party knock from Lea: in" || echo "::warning::A typed code's knock was not let in (party lobby)"
yt_log | grep -q "party skip by Erik" || echo "::warning::A guest's skip did not skip the song at once"
yt_log | grep -q "party: Moa's play-next waits its turn" || echo "::warning::A guest's Play next jumped the turns"
yt_log | grep -q "party unqueue by Sara" || echo "::warning::A guest could not take back their own song"
yt_log | grep -q "party unqueue by Erik" && echo "::warning::A guest took back someone else's song"
yt_log | grep -qE "party search \"plastic love\": [1-9]" || echo "::warning::A guest's search found no songs on YouTube Music"
# The song's words (the pane's choice is kept; the hook picks it for the shot); a sheet Back
# left up gets one more Back first (run 352's words and rest shots were of the sheet)
if [ "${psa:-0}" -le "${psb:-0}" ]; then key BACK; sleep 1.5; fi
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez lyrics true > /dev/null 2>&1
sleep 8
yshot ytm-lyrics
adb logcat -d -s NeonLyrics:I | tail -n 3 > "$OUT/ytm-lyrics.txt" 2>&1 || true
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
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez rest true > /dev/null 2>&1
sleep 3.5
yshot ytm-rest
key DPAD_LEFT; sleep 1.5
yshot ytm-rest-woken
# Gapless music: in a song's last seconds the next one waits in the player behind it, and the
# music runs into it with no pause (the log says so; the shot shows the next song playing)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --ez seek_end true > /dev/null 2>&1
sleep 7
yshot ytm-gapless
yt_log | grep -E "gapless|stand-in for" | tail -n 6 > "$OUT/ytm-gapless.txt" 2>&1 || true
key BACK; sleep 1; key BACK; sleep 1
# This box's own Listen again: the songs heard above as music (30 s each) stand in the music tab
# after YouTube Music's first shelf (YouTube Music no longer lets the TV account into its own home)
yt_log | grep -E "listen again" | tail -n 4 > "$OUT/ytm-listen-again.txt" 2>&1 || true
if grep -q "listen again" "$OUT/ytm-listen-again.txt"; then
  # (the box's Quick picks come a little after the tab: waited for, so the step down doesn't
  # land on a row they then push away; function critic round 20, m-138)
  qp=$(yt_log | grep -c "quick picks:" || true)
  adb shell am start -S -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es tab music > /dev/null 2>&1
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
  key BACK; sleep 1; key BACK; sleep 1
else
  echo "::warning::No song was kept for Listen again (a song heard 30 s as music)"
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
[ -s "$OUT/FAILURES.txt" ] && exit 1 || exit 0
