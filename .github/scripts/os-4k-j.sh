# Neon Tokyo OS 4K pass, part j: the bass & guitar mode (com.lumera.app.jam) and Bass Dojo (the
# bass thread's own part). os-4k.sh sources this for part j after its setup (the emulator at
# 3840x2160 and density 640, the app installed with its permissions, the log cleared); its helpers
# (shot, fail, glass_caught_up) and $OUT/$PKG are set.
# The emulator has no sound card and no sound (-noaudio): the engine runs on its own clock
# (`--es jam sim`) with its test bass as the instrument, through the same amps, pedals and guard.
step=200
j_log="$OUT/jam.txt"
: > "$j_log"
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" > /dev/null 2>&1
sleep 14
adb shell settings put secure enabled_accessibility_services "$PKG/com.lumera.app.overlay.NeonOverlayService"
adb shell settings put secure accessibility_enabled 1
for _ in $(seq 1 30); do adb logcat -d -s NeonOverlay:I | grep -q Connected && break; sleep 1; done
sleep 3

jam() { adb shell am broadcast -a com.neontokyo.os.JAM "$@" > /dev/null 2>&1; }
j_drawn() { adb logcat -d -s JamPanel:I | grep -c "drawn"; }
# Plain screencaps (a uiautomator dump takes Accessibility over and drops the overlay service)
j_shot() { step=$((step + 1)); adb exec-out screencap -p > "$OUT/$(printf "%02d-%s" "$step" "$1").png"; echo "step $1"; }
# the panel opened fresh, then shot once drawn and the glass caught up
j_open() { local d0; d0=$(j_drawn); jam --es jam panel "$@"; for _ in $(seq 1 40); do [ "$(j_drawn)" -gt "$d0" ] && break; sleep 0.5; done; sleep 8; glass_caught_up 20 > /dev/null || true; }
j_close() { jam --es jam close; sleep 3; }
# a page or a line in focus inside the open panel; the software GPU takes a while to draw it
j_show() { jam "$@"; sleep 7; }

# The engine is there (the library loaded, the modes read from it)
for _ in $(seq 1 20); do adb logcat -d -s NeonJam:* | grep -q . && break; sleep 1; done
adb logcat -d -s NeonJam:* | head -n 20 >> "$j_log"
grep -q "no engine" "$j_log" && fail "bass mode: the engine's library didn't load: $(grep "no engine" "$j_log" | head -1)"

# Plays (the demo bass): a banner says so, Home's Today row gets the bass card
SHOT_NOW=1
jam --es mode bass:2 --es jam sim
sleep 3
j_shot jam-banner-live
unset SHOT_NOW
sleep 8
shot jam-home-today
adb logcat -d -s NeonJam:I | grep -q "simulated" || fail "bass mode: the demo never started"

# The Control Center: the bass tile under Now Playing, live
adb shell am broadcast -a com.neontokyo.tv.OVERLAY --es show control:main > /dev/null 2>&1
sleep 14
glass_caught_up 20 > /dev/null || true
j_shot jam-cc-tile
adb shell am broadcast -a com.neontokyo.tv.OVERLAY --es show off > /dev/null 2>&1
sleep 3

# The panel: the modes with their number keys, the meter, the tuner, the pedals, the levels
j_open
j_shot jam-panel-bass
j_show --es mode bass:7 --es page main --ei focus 1
j_shot jam-panel-bass-fuzz
j_show --es page main --ei focus 2
j_shot jam-panel-pedals
j_show --es page amp --ei focus 1
j_shot jam-panel-amp
j_show --es page output --ei focus 1
j_shot jam-panel-output
# A warning: the guard caught a loop (the panel says what it did)
j_show --es page main --ei focus 1 --es problem feedback
j_shot jam-panel-feedback
j_show --es problem off
j_close

# The guitar: its own ten modes and pedals
jam --es mode guitar:8 --es jam guitar-sim
sleep 4
j_open
j_shot jam-panel-guitar
j_close

# Stopped: the card and the tile say it is ready, not live
jam --es jam stop
sleep 4
jam --es mode bass:2
adb logcat -d -s NeonJam:* JamPanel:* JamWidgets:* JamDebug:* | tail -n 60 >> "$j_log"
grep -q "JamPanel.*open" "$j_log" || fail "bass mode: the panel never opened"
grep -q "JamPanel.*drawn" "$j_log" || fail "bass mode: the panel was never drawn"
cat "$j_log" | tail -n 30
