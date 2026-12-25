#!/usr/bin/env bash
# Neon Tokyo OS motion pass: the OS app's new Apple-style movement recorded as clips, on the
# Android TV image at 1080p (YouTube plays there; the plain 4K image has no working WebView for
# YouTube's sign of life). Clips: switcher.mp4, app-zoom.mp4, film-focus.mp4, yt-motion.mp4, plus stills.
set -u
APK="$1"
OUT="$2"
PKG=com.neontokyo.os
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
shot() {
  step=$((step + 1))
  local name w; name=$(printf "%02d-%s" "$step" "$1")
  # (never a shot of the system's "isn't responding" dialog: the watcher answers it with Wait, and
  # the shot waits for it to go, then for the screen under it to be drawn again)
  for w in $(seq 1 12); do adb shell dumpsys window windows 2>/dev/null | grep -q "Application Not Responding" || break; sleep 2; done
  [ "$w" -gt 1 ] && sleep 3
  adb exec-out screencap -p > "$OUT/$name.png"
  timeout 20 adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 && adb pull /sdcard/ui.xml "$OUT/$name.xml" >/dev/null 2>&1
  echo "step $name"
}
key() { for k in "$@"; do adb shell input keyevent "$k"; sleep 0.8; done; }
quick() { for k in "$@"; do adb shell input keyevent "$k"; sleep 0.45; done; }
screen_has() { timeout 20 adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml 2>/dev/null | grep -qi "$1"; }
wait_for() { local i; for i in $(seq 1 "$2"); do screen_has "$1" && return 0; sleep 1; done; return 1; }
# A line on the screen tapped by its words (a uiautomator dump: only what is on the screen)
tap_text() {
  timeout 20 adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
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
    timeout 20 adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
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
    timeout 20 adb shell uiautomator dump /sdcard/anr.xml > /dev/null 2>&1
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
trap 'kill $ANR_WATCH 2>/dev/null' EXIT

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

# Aurora (an OS-only style) with the OS's default focus, Depth: the glass tips in from the side
# the focus came from and floats, the icon hovers over it and slides against the tilt
adb shell am force-stop "$PKG"
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es style aurora > /dev/null 2>&1
sleep 15
record aurora-depth 26
for k in DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_LEFT; do adb shell input keyevent $k; sleep 1.6; done
sleep 3
shot aurora-depth
sleep 12
record_end aurora-depth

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
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es switcher "com.android.tv.settings,com.android.vending,com.google.android.youtube.tv,com.neontokyo.os" > /dev/null 2>&1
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
  for i in $(seq 1 10); do
    adb shell input keyevent DPAD_DOWN; sleep 1.6
    # (the old dump taken away first, and a second try when none came: a dump that found no idle
    # screen left nothing new, the walk read on past the row and missed it, run 640)
    adb shell rm -f /sdcard/ui.xml
    timeout 12 adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb shell test -s /sdcard/ui.xml || { sleep 1.5; timeout 12 adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; }
    if adb shell cat /sdcard/ui.xml 2>/dev/null | grep -q 'text="\(Out\|In cinemas\) \(tomorrow\|on \|[0-9]\)'; then
      sleep 2; adb exec-out screencap -p > "$OUT/home-coming-soon.png"
      key DPAD_CENTER
      if wait_for "Remind me" 20; then
        sleep 2.5; adb exec-out screencap -p > "$OUT/page-film-coming.png"
        key DPAD_CENTER; sleep 1.5
        adb exec-out screencap -p > "$OUT/page-film-coming-on.png"
        key DPAD_CENTER; sleep 0.8
        adb logcat -d -s NeonComing:I | grep "notify\|forget" | tail -n 2 >> "$OUT/coming-log.txt"
      else echo "::warning::a Coming soon film's page showed no Remind me"; fi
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
  # (its later lines sit below the card's foot: brought up with Down until on the screen)
  if tap_seek "Hide stories"; then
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
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" > /dev/null 2>&1
sleep 5
adb shell input keyevent SEARCH
sleep 7
shot search-from-home
adb logcat -d -s NeonHome:I | grep "search: OS search" | tail -n 2 > "$OUT/search-home.txt"
[ -s "$OUT/search-home.txt" ] || echo "::warning::the search key on Home never opened the OS search"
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
# (plain screencaps from here: the banner stands 5 s after a key, and a uiautomator dump of a
# playing picture, the guide's live window too, can take 20 s)
lshot() { step=$((step + 1)); adb exec-out screencap -p > "$OUT/$(printf "%02d-%s" "$step" "$1").png"; echo "step $1"; }
# Channel down turns the guide a page (the rows seen whole) and channel up back (no shot: logged);
# then Up to the top row whatever happened (the top is a wall), so the steps below start there
key CHANNEL_DOWN; sleep 1.5
key CHANNEL_UP; sleep 1.5
adb logcat -d -s NeonGuide:* | grep "page " | tail -n 2 > "$OUT/guide-page-log.txt"
grep -q "page down: " "$OUT/guide-page-log.txt" && grep -q "page up: Neon One" "$OUT/guide-page-log.txt" \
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
# YouTube: cards in focus, a tab change out of depth, and a video shrinking into the corner
# while you browse (Back), then growing back (Up from the top of the page)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" > /dev/null 2>&1
sleep 12
record yt-motion 150
key DPAD_DOWN
quick DPAD_RIGHT DPAD_RIGHT
sleep 1.5
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es video dQw4w9WgXcQ --es title "'Rick Astley - Never Gonna Give You Up (Official Video)'" --es channel "'Rick Astley'" > /dev/null 2>&1
sleep 16
for i in 1 2 3; do
  screen_has "Hoppsan" || break
  echo "YouTube did not answer, try $i"
  key DPAD_CENTER; sleep 16
done
shot yt-playing
# Scrubbing: the first press shows the bar on its line, the next two scrub on, and YouTube's own
# picture of that moment stands over the bar (only once the video has played: its storyboard)
key DPAD_RIGHT; sleep 1.5
quick DPAD_RIGHT DPAD_RIGHT
shot yt-scrub
sleep 6
key BACK
sleep 2.5
shot yt-mini
quick DPAD_RIGHT DPAD_DOWN DPAD_RIGHT
sleep 2
shot yt-mini-browse
key DPAD_UP DPAD_UP DPAD_UP DPAD_UP
sleep 3
shot yt-grown
# More videos while it plays (Adrian 2026-12-19): Down past the controls, the video glides into a
# frame at the top right and the rows to browse come under it; further down the frame grows smaller
for i in 1 2 3 4 5; do
  adb logcat -d -s YtPlayer:I | grep -q "browse: more videos" && break
  key DPAD_DOWN; sleep 1.2
done
sleep 2.5
adb logcat -d -s YtPlayer:I | grep -q "browse: more videos" || echo "::warning::Down from the player's controls never opened the rows to browse"
shot yt-browse
key DPAD_DOWN; sleep 2.5
shot yt-browse-deep
key BACK; sleep 2.5
shot yt-browse-back
adb logcat -d -s YtPlayer:I | grep "browse" > "$OUT/yt-browse.txt" 2>&1 || true
record_end yt-motion

# YouTube Music: the music tab, then a song in Now Playing (CI has no video servers, so the
# song may not play; its page, cover and queue are what is looked at)
# (started afresh: the video player above stays open over a plain new intent)
adb shell am start -S -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es tab music > /dev/null 2>&1
sleep 12
shot ytm-home
key DPAD_DOWN; sleep 2
shot ytm-focus
# (with the name a song card hands over, so the page shows it rather than the loading bars)
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" --es music fJ9rUzIMcZQ --es title "'Bohemian Rhapsody'" --es channel "'Queen'" > /dev/null 2>&1
sleep 14
shot ytm-now-playing
key DPAD_DOWN; sleep 2
shot ytm-now-playing-down
key BACK; sleep 1; key BACK; sleep 1
adb shell settings put global animator_duration_scale 0
fi


# Only a crash of the OS app itself fails the run (the emulator's own Google services crash now and then)
if adb logcat -d | grep -q "AndroidRuntime: Process: com.neontokyo.os"; then
  adb logcat -d | grep -B1 -A20 "AndroidRuntime: Process: com.neontokyo.os" | head -40 > "$OUT/crash.txt"
  fail "the OS app crashed: $(head -3 "$OUT/crash.txt" | tr '\n' ' ')"
fi
[ -s "$OUT/FAILURES.txt" ] && exit 1 || exit 0
