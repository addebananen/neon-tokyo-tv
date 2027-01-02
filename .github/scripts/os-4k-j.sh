# Neon Tokyo OS 4K pass, part j: the bass & guitar mode (com.lumera.app.jam) and Bass Dojo (the
# bass thread's own part). os-4k.sh sources this for part j after its setup (the emulator at
# 3840x2160 and density 640, the app installed with its permissions, the log cleared); its helpers
# (shot, fail, glass_caught_up) and $OUT/$PKG are set.
# The emulator has no sound card and no sound (-noaudio): the engine runs on its own clock
# (`--es jam sim`) with its test bass as the instrument, through the same amps, pedals and guard.
step=200
j_log="$OUT/jam.txt"
: > "$j_log"
# (every press timed by the app itself, OsAnswer: read by j_answers)
adb shell setprop debug.neon.health answers > /dev/null 2>&1 || true
adb shell am force-stop "$PKG" > /dev/null 2>&1
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" > /dev/null 2>&1
sleep 14
adb shell settings put secure enabled_accessibility_services "$PKG/com.lumera.app.overlay.NeonOverlayService"
adb shell settings put secure accessibility_enabled 1
for _ in $(seq 1 30); do adb logcat -d -s NeonOverlay:I | grep -q Connected && break; sleep 1; done
sleep 3

jam() { adb shell am broadcast -a com.neontokyo.os.JAM "$@" > /dev/null 2>&1; }
j_drawn() { adb logcat -d -s JamPanel:I | grep -c "drawn"; }
# Plain screencaps (a uiautomator dump takes Accessibility over and drops the overlay service)
# (never over the "isn't responding" dialog the slow software GPU brings now and then: the watcher
# answers it with Wait, the shot waits for that and for the screen to draw again)
j_anr() { adb shell dumpsys window windows 2>/dev/null | grep -q "Application Not Responding"; }
j_shot() {
  step=$((step + 1))
  if j_anr; then for _ in $(seq 1 30); do j_anr || break; sleep 2; done; sleep 5; echo "step $1 waited for an ANR dialog"; fi
  adb exec-out screencap -p > "$OUT/$(printf "%02d-%s" "$step" "$1").png"; echo "step $1"
}
# a shot at once, no ANR check first (for what lasts only a moment: a banner, a wrong note)
j_now() { step=$((step + 1)); adb exec-out screencap -p > "$OUT/$(printf "%02d-%s" "$step" "$1").png"; echo "step $1"; }
# the panel opened fresh, then shot once drawn and the glass caught up
j_open() { local d0; d0=$(j_drawn); jam --es jam panel "$@"; for _ in $(seq 1 40); do [ "$(j_drawn)" -gt "$d0" ] && break; sleep 0.5; done; sleep 8; glass_caught_up 20 > /dev/null || true; }
j_close() { jam --es jam close; sleep 3; }
# a page or a line in focus inside the open panel; the software GPU takes a while to draw it
j_show() { jam "$@"; sleep 7; }
# the song line in a new state (focus, the switch): until the panel says it is drawn so
j_song() { local want=$1 d0; shift; d0=$(adb logcat -d -s JamPanel:I | grep -c "drawn song $want"); jam "$@"; for _ in $(seq 1 40); do [ "$(adb logcat -d -s JamPanel:I | grep -c "drawn song $want")" -gt "$d0" ] && break; sleep 0.5; done; sleep 2; glass_caught_up 20 > /dev/null || true; }
# another page: until the panel says that page is drawn, then the glass
j_page() {
  local want=$1 d0; shift; d0=$(adb logcat -d -s JamPanel:I | grep -c "drawn $want"); jam "$@"
  for _ in $(seq 1 40); do [ "$(adb logcat -d -s JamPanel:I | grep -c "drawn $want")" -gt "$d0" ] && break; sleep 0.5; done
  # (asked again when it never said so: run 816 shot the Amp page where Output was asked)
  if [ "$(adb logcat -d -s JamPanel:I | grep -c "drawn $want")" -le "$d0" ]; then
    echo "  ($want not drawn: asked again)"; jam "$@"
    for _ in $(seq 1 40); do [ "$(adb logcat -d -s JamPanel:I | grep -c "drawn $want")" -gt "$d0" ] && break; sleep 0.5; done
  fi
  sleep 8; glass_caught_up 20 > /dev/null || true
}
# the panel's keys, as the remote sends them (adb's own never pass the overlay's filter)
j_keys() { for k in "$@"; do jam --es key "$k"; sleep 0.9; done; }
# how fast the presses since the last asking were answered, and how many changed nothing on the
# screen (a dead or a waiting button): said in answers-j.md
j_answers() {
  adb shell am broadcast -a com.neontokyo.os.HEALTH --es do answers --es label "$1" > /dev/null 2>&1; sleep 1
  { echo; echo "### $2"; echo; adb logcat -d -s NeonHealth:I | tr -d '\r' | grep "answers $1:" | sed 's/.*answers [^:]*: /- /'; } >> "$OUT/answers-j.md"
  j_answers_from
}
j_answers_from() { adb shell am broadcast -a com.neontokyo.os.HEALTH --es do answers --es label from > /dev/null 2>&1; sleep 1; }
cc_drawn() { adb logcat -d -s ControlCenter:I | grep -c "drawn"; }
# the Control Center's front page, asked again if a broadcast came while the service was binding
cc_open() {
  local d0; d0=$(cc_drawn)
  adb shell am broadcast -a com.neontokyo.tv.OVERLAY --es show control:main > /dev/null 2>&1
  for _ in $(seq 1 40); do [ "$(cc_drawn)" -gt "$d0" ] && break; sleep 0.5; done
  if [ "$(cc_drawn)" -le "$d0" ]; then
    adb shell am broadcast -a com.neontokyo.tv.OVERLAY --es show control:main > /dev/null 2>&1
    for _ in $(seq 1 40); do [ "$(cc_drawn)" -gt "$d0" ] && break; sleep 0.5; done
  fi
}

# The engine is there (the library loaded, the modes read from it)
for _ in $(seq 1 20); do adb logcat -d -s NeonJam:* | grep -q . && break; sleep 1; done
adb logcat -d -s NeonJam:* | head -n 20 >> "$j_log"
grep -q "no engine" "$j_log" && fail "bass mode: the engine's library didn't load: $(grep "no engine" "$j_log" | head -1)"

# (in two since run 1096, where a slow machine ran out of its hour in the middle of the Dojo: j1 the
# mode, its panel and the first question, j2 Bass Dojo)
if piece j1; then
# Plays (the demo bass): a banner says so (the mode, briefly), Home's Today row gets the bass card
b_drawn() { adb logcat -d -s OsBanner:I | grep -c "drawn"; }
# (a banner is shot once the OS says it is drawn all the way in)
# (shot ($2) the moment it is drawn: a banner holds 3.4 s, and the ANR check and the log dump
# before a shot took longer than that on the 4K emulator: run 401 drew it and shot Home alone)
b_wait() {
  local b0=$1
  for _ in $(seq 1 120); do [ "$(b_drawn)" -gt "$b0" ] && break; sleep 0.25; done
  # (the 4K emulator puts a frame on the screen seconds after it is drawn: the Home & Control
  # Center part shoots its banners 5 s after "drawn", and catches them)
  sleep 5
  [ -n "${2:-}" ] && j_shot "$2"
  # (what the banner did, for the record: shown, drawn, waiting its turn, or a failure)
  { echo "=== $(date +%T)"; adb logcat -d -s OsBanner:* JamWidgets:* OverlayWindow:* | tail -n 12; } >> "$OUT/jam-banner.txt"
  [ "$(b_drawn)" -gt "$b0" ] || echo "::warning::a bass banner was never drawn"
}
b0=$(b_drawn)
# (the banners hold 25 s for these pictures: reading the log took longer than their 2-3 s)
jam --ei bannerhold 25000 --es mode bass:2 --es jam sim
b_wait "$b0" jam-banner-live
# (until the long-held banner has gone again)
sleep 20
# (plain screencaps all through: a uiautomator dump would drop the overlay service)
j_shot jam-home-today
# The song's chords (the music app's chord view): a demo song (C Am F G, 2 s each) in the ear YouTube's
# sound reaches; its chord in a corner card over the screen, on Home's card and the Control Center's tile
# (Home's Today card says the chord itself; the corner card shows over an app, here YouTube)
jam --es song demo
for _ in $(seq 1 40); do adb logcat -d -s JamSong:I | grep -q "chord" && break; sleep 0.5; done
sleep 8
j_shot jam-home-chord
# (on the box the card keeps off YouTube's own pages and shows over a video or Now Playing; this
# emulator plays no video, so the card is asked over YouTube's home page for the picture)
jam --es song pages
sleep 1
adb shell am start -n "$PKG/com.lumera.app.youtube.YouTubeActivity" > /dev/null 2>&1
for _ in $(seq 1 40); do adb logcat -d -s JamSongHud:I | grep -q "shown" && break; sleep 0.5; done
sleep 10
j_shot jam-song-hud
sleep 4
j_shot jam-song-hud2
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" > /dev/null 2>&1
sleep 8
# the banner when a sound card is plugged in
b0=$(b_drawn)
jam --es banner card
b_wait "$b0" jam-banner-card
jam --ei bannerhold 0
sleep 5
adb logcat -d -s NeonJam:I | grep -q "simulated" || fail "bass mode: the demo never started"

# The Control Center: the bass tile under Now Playing, live (one opening unshot first, as the
# main pass does: the first can say drawn and still not be on the screen)
cc_open; sleep 4
adb shell am broadcast -a com.neontokyo.tv.OVERLAY --es show off > /dev/null 2>&1
sleep 3
cc_open
sleep 13
glass_caught_up 20 > /dev/null || true
j_shot jam-cc-tile
adb shell am broadcast -a com.neontokyo.tv.OVERLAY --es show off > /dev/null 2>&1
sleep 3

# The panel: the modes with their number keys, the meter, the tuner, the pedals, the levels
j_open
j_shot jam-panel-bass
# the song line in focus (its chord, the key, the root on the neck), then its switch off: the tuner again
j_song "focused chords on" --es page main --ei focus 1
j_shot jam-panel-song
j_song "focused chords off" --es chords off
j_shot jam-panel-chords-off
j_song "focused chords on" --es chords on
# (Fuzz chosen and in focus: until it has turned into the plate)
f0=$(adb logcat -d -s JamPanel:I | grep -c "drawn mode Fuzz")
jam --es mode bass:7 --es page main --ei focus 2
for _ in $(seq 1 40); do [ "$(adb logcat -d -s JamPanel:I | grep -c "drawn mode Fuzz")" -gt "$f0" ] && break; sleep 0.5; done
# (asked again when it never said so: run 816 shot the grid still on Warm under a Fuzz header)
if [ "$(adb logcat -d -s JamPanel:I | grep -c "drawn mode Fuzz")" -le "$f0" ]; then
  echo "  (Fuzz not drawn: asked again)"; jam --es page main --ei focus 2
  for _ in $(seq 1 40); do [ "$(adb logcat -d -s JamPanel:I | grep -c "drawn mode Fuzz")" -gt "$f0" ] && break; sleep 0.5; done
fi
# (the white plate is glass: it lags the drawing a moment, so until the glass has caught up;
# runs 816 and 818 still shot the grid a step behind the header, so a longer settle)
sleep 2; glass_caught_up 20 > /dev/null || true
sleep 8
j_shot jam-panel-bass-fuzz
# (the line of pedals in focus, then the board it opens: a pedal in focus, one switched on under
# the foot, and a knob in hand, the others stepped back)
p_drawn() { adb logcat -d -s JamPanel:I | grep -c "drawn pedal"; }
p_wait() { for _ in $(seq 1 40); do [ "$(p_drawn)" -gt "$1" ] && break; sleep 0.5; done; sleep 2; glass_caught_up 20 > /dev/null || true; sleep 8; }
jam --es mode bass:2
j_show --es page main --ei focus 3
sleep 8
j_shot jam-panel-pedals
# (the music's line: how loud it is, and who plays its bass)
jam --es lead turns; j_show --es page main --ei focus 4
j_shot jam-panel-lead
jam --es lead record
p0=$(p_drawn); jam --es page board --ei focus 0; p_wait "$p0"
j_shot jam-board
p0=$(p_drawn); jam --es key DPAD_RIGHT; sleep 1; jam --es key DPAD_CENTER; p_wait "$p0"
j_shot jam-board-on
jam --es key DPAD_CENTER; sleep 1
jam --es page board --ei focus 5; sleep 2
p0=$(p_drawn); jam --es key DPAD_CENTER; sleep 1; jam --es keydown DPAD_CENTER; sleep 2; jam --es keyup DPAD_CENTER
jam --es key DPAD_RIGHT; jam --es key DPAD_UP; p_wait "$p0"
j_shot jam-board-knob
# (OK lets go of the knob, OK again switches the echo off as it was)
jam --es key DPAD_CENTER; sleep 1; jam --es key DPAD_CENTER; sleep 1
adb logcat -d -s JamPanel:I | grep -q "drawn pedal Echo knob" || echo "::warning::the pedalboard never said a knob is in hand"
j_page Amp --es page amp --ei focus 1
j_shot jam-panel-amp
j_page Output --es page output --ei focus 1
j_shot jam-panel-output
# The player's own bass: Bass in focus (OK again opens it), its page, another coat and five strings
j_page Main --es page main --ei focus 0
j_shot jam-panel-own
j_page Axe --es page axe --ei focus 0
j_shot jam-axe
jam --es axe "'bass:sunburst,0,rosewood,5'"; sleep 6; glass_caught_up 20 > /dev/null || true
j_shot jam-axe-five
# tuned down a whole step with old strings on it, then OK held: a new set is wound on
jam --es axe "'bass:sunburst,0,rosewood,4,whole'" --ei strung 46
j_page Axe --es page axe --ei focus 4
j_shot jam-axe-tuned
jam --es keydown DPAD_CENTER; sleep 4; jam --es keyup DPAD_CENTER; sleep 6; glass_caught_up 30 > /dev/null || true
j_shot jam-axe-strung
jam --es axe "'bass:neon,0,ebony,4,std'" --ei strung 12; sleep 2
# A warning: the guard caught a loop (the panel says what it did, in the tuner's place)
j_page Main --es page main --ei focus 2 --es problem feedback
j_shot jam-panel-feedback
j_show --es problem off
# The drummer who waits, in the song's place once nothing else plays: his four rings, then the tempo
# he took from the demo bass (even eighths at 100) and his bar going by
jam --es song off; sleep 3
j_page "drummer focused Waiting" --es drummer waits --es page main --ei focus 1
j_shot jam-drummer-waits
j_page "drummer focused Playing" --es drummer on
adb logcat -d -s Drummer:I | grep -qE "Playing at (9[89]|10[0-2])$" || fail "the drummer did not take the demo bass's tempo: $(adb logcat -d -s Drummer:I | tail -2)"
j_page "drummer rest Playing" --es page main --ei focus 2
j_shot jam-drummer
j_show --es page main --ei focus 4
j_shot jam-drummer-level
# (OK held on his line: half time from the next bar, and he says so)
j_page "drummer focused Playing" --es page main --ei focus 1
jam --es keydown DPAD_CENTER; sleep 1; jam --es keyheld DPAD_CENTER; sleep 1; jam --es keyup DPAD_CENTER; sleep 4
adb logcat -d -s Drummer:I | grep -qE "turned to (49|5[01])$" || fail "OK held did not ask for half time: $(adb logcat -d -s Drummer:I | tail -2)"
j_shot jam-drummer-half
jam --es drummer off; jam --es song demo; sleep 6
# The remote on it: along the modes, a mode, the board (a pedal on and off), the music, where it plays
# and back; then OK held down on a mode (it gives under the thumb), let go
j_page Main --es page main --ei focus 2
j_answers_from
j_keys DPAD_LEFT DPAD_CENTER DPAD_RIGHT DPAD_CENTER DPAD_DOWN DPAD_CENTER DPAD_DOWN DPAD_CENTER
sleep 2
j_keys DPAD_RIGHT DPAD_CENTER DPAD_CENTER DPAD_DOWN DPAD_UP BACK
sleep 2
j_keys DPAD_DOWN DPAD_RIGHT DPAD_LEFT DPAD_DOWN DPAD_RIGHT DPAD_LEFT DPAD_CENTER
sleep 2
j_keys DPAD_DOWN DPAD_DOWN BACK
sleep 2
j_answers jampanel "The bass panel"
jam --es page main --ei focus 2; sleep 3
jam --es keydown DPAD_CENTER; sleep 2
# (the software GPU shows a frame many seconds late: until the glass stands still)
glass_caught_up 20 > /dev/null || true; sleep 6
j_shot jam-panel-pressed
jam --es keyup DPAD_CENTER
j_close

# The guitar: its own ten modes and pedals
jam --es mode guitar:8 --es jam guitar-sim
sleep 4
j_open
# (run 895 shot Home here, the panel drawn by the log but not on the screen yet)
sleep 14; glass_caught_up 20 > /dev/null || true
j_shot jam-panel-guitar
p0=$(p_drawn); jam --es page board --ei focus 2; p_wait "$p0"
j_shot jam-board-guitar
jam --es axe "'guitar:surf,1,maple,6'"
j_page Axe --es page axe --ei focus 1
j_shot jam-axe-guitar
jam --es axe "'guitar:neonpink,0,ebony,6'"
j_close

# Stopped: the card and the tile say it is ready, not live (and the song's ear stops listening)
jam --es song off
# (the song's lines kept now, before the Dojo's long run pushes them out of the log)
adb logcat -d -s JamSong:* JamSongHud:* > "$OUT/jam-song.txt"
jam --es jam stop
sleep 4
jam --es mode bass:2
# Play pressed, the sound card still opening (up to a second on the box): said from the press
j_open
jam --es jam waking
sleep 4
j_shot jam-panel-starting
jam --es jam stop
j_close
# The first time: what the OS says before Android asks about the "microphone"
jam --es jam allow
sleep 9
j_shot jam-allow
adb shell input keyevent 4; sleep 3

fi
if piece j2; then
# (the bass as j1 leaves it)
if [ "$PART" = j2 ]; then step=229; jam --es mode bass:2; jam --es axe "'bass:neon,0,ebony,4,std'" --ei strung 12; sleep 2; fi
# Bass Dojo: its own app on Home's row, then the app itself, every lesson kind played by the demo
# bass (no sound card here: the engine's own clock, the test source playing the notes asked)
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" > /dev/null 2>&1
sleep 8
# (alone, this part meets a Home that has never been drawn: its first frames take half a minute, and
# the presses waited behind them; run 1099 shot YT Music in focus and the Dojo never opened)
[ "$PART" = j2 ] && sleep 35
# (its tile is the row's last, after the four favourites: the focus walks to it, a press or two
# more stay on it; slow enough that the tiles passed have settled back, and the focus lands)
for _ in 1 2 3 4 5 6 7; do adb shell input keyevent 22; sleep 2.5; done
sleep 16
j_shot dojo-home-tile
# (OK: it grows out of its tile, in its own night from the first frame. The bass was left on a D
# yesterday: the day's first sight of it gives the note back)
jam --es left 38:1; sleep 1
adb shell input keyevent 23; sleep 0.4
j_now dojo-opening
for _ in $(seq 1 90); do adb logcat -d -s BassDojo:I | grep -q "left on" && break; sleep 0.5; done
if adb logcat -d -s BassDojo:I | grep -q "left on"; then sleep 0.6; j_now dojo-left-on; else echo "::warning::Bass Dojo: the note from the day before never rang"; fi
sleep 6
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" > /dev/null 2>&1; sleep 4
dojo() { adb shell am start -n "$PKG/com.lumera.app.dojo.DojoActivity" "$@" > /dev/null 2>&1; }
# a Dojo in use: some stars, 240 XP (the first lesson's XP takes it to the yellow belt)
# (through the DUMP-protected debug broadcast; "saves": the demo's results are kept for these pictures)
jam --es dojo "'fresh;saves;xp:240;stars:notes:0:3,notes:1:2,groove:0:3,groove:1:1,echo:0:2,echo:1:1;neck;best:notes:2:0.8:2600:8;best:groove:2:0.8:88:16:32;best:scales:0:0.8:900:32'"
sleep 2
# (its card in Home's Today row, as its player adds it: the day's lessons, the next one on OK)
jam --es dojocard on
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" > /dev/null 2>&1
sleep 8
j_shot dojo-today
# (the last note played dies away on the card and on the Dojo's tile once the Dojo is left)
# (the row first stands still: the card was caught halfway through its change, run 1068)
glass_caught_up 30 > /dev/null || true; sleep 6
jam --es echo 38:on; sleep 18
j_now dojo-today-echo
jam --es echo 38:off
jam --es dojocard off
# (it opens on Continue: the next lesson, one press away)
dojo --es open home --ei focus -1
sleep 12
# (the emulator is up to a minute behind after Home: runs 1008 and 1044 shot a black screen here. A
# black one is under 100 kB; how long it stayed so is said)
b0=$(date +%s)
for _ in $(seq 1 40); do [ "$(adb exec-out screencap -p | wc -c)" -gt 200000 ] && break; sleep 1.5; done
echo "dojo home drawn after 12 + $(( $(date +%s) - b0 )) s" | tee -a "$j_log"
j_shot dojo-home
dojo --es open home --ei focus 2
sleep 6
j_shot dojo-home-groove
# (the player's own bass at the head of the page, and its own page: as it comes, then another)
dojo --es open home --ei focus -2
sleep 6
j_shot dojo-home-bass
jam --ei played 860
dojo --es open bass
sleep 8
j_shot dojo-bass
jam --es axe "'bass:sunburst,0,rosewood,5'"; sleep 8
j_shot dojo-bass-five
# (its knock: asked for, then known. Then for real: played on the demo bass from Home, and Bass Dojo
# has to open by itself)
jam --es knock learn
for _ in 1 2 3 4 5 6; do adb shell input keyevent 20; sleep 0.7; done
sleep 7
j_shot dojo-knock-teach
jam --es knock "'again:28:0,31:300,33:620'"; sleep 6
j_shot dojo-knock-again
jam --es knock "'dojo:28:0,31:300,33:620'"; sleep 6
j_shot dojo-knock-known
adb shell input keyevent 4; sleep 2
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" > /dev/null 2>&1; sleep 10
# (the demo bass has to sound for it, as a bass left plugged in does)
jam --es jam notes; sleep 8
for _ in 1 2 3 4; do
  jam --es knock play
  for _ in $(seq 1 12); do adb logcat -d -s JamKnock:I | grep -q "known: dojo" && break 2; sleep 0.5; done
done
if adb logcat -d -s JamKnock:I | grep -q "known: dojo"; then
  for _ in $(seq 1 40); do adb shell dumpsys window 2>/dev/null | grep -m1 mCurrentFocus | grep -q DojoActivity && break; sleep 1; done
  adb shell dumpsys window 2>/dev/null | grep -m1 mCurrentFocus | grep -q DojoActivity || fail "Bass Dojo: the knock was known and the Dojo never opened"
else fail "Bass Dojo: the knock played on the demo bass was never known"; fi
adb logcat -d -s JamKnock:I | tail -n 8 >> "$j_log"
jam --es knock off; jam --es jam stop
# The songs played along to: the door on the Dojo's home, and the page behind it
jam --es songs "'dQw4w9WgXcQ~Never Gonna Give You Up~Rick Astley~42~8~10:1,3:0,8:0,5:1~10,3,8|fJ9rUzIMcZQ~Bohemian Rhapsody~Queen~96~13~10:0,7:1,0:1,5:0~10,7,0,5|9bZkp7q19f0~Gangnam Style~PSY~11~1~11:1~|kJQP7kiw5Fk~Despacito~Luis Fonsi~7~4~11:1,7:0,2:0,9:0~11'"
sleep 2
dojo --es open home --ei focus -4
sleep 8
j_shot dojo-home-songs
dojo --es open songs
sleep 14
j_shot dojo-songs
adb shell input keyevent 22; sleep 7
j_shot dojo-songs-heart
# (Down from the records: who plays their bass. Right: the record and the player in turns)
adb shell input keyevent 20; sleep 1; adb shell input keyevent 22; sleep 6
j_shot dojo-songs-lead
adb logcat -d -s TheirBass:I | grep -q "the record's bass: Turns" || fail "Bass Dojo: who plays the bass did not go over to Turns"
jam --es lead record
jam --es songs none
dojo --es open levels --es skill notes --ei level 2
sleep 6
j_shot dojo-levels-five
dojo --es open tuner
sleep 6
j_now dojo-tuner-five
jam --es axe "'bass:neon,0,ebony,4'"
dojo --es open home --ei focus 2
sleep 6
# (the remote along the skills and into one and back)
j_answers_from
# (from Groove on the neck: along it, up to the doors, down again to where it came from, in and out)
for k in DPAD_RIGHT DPAD_LEFT DPAD_LEFT DPAD_UP DPAD_RIGHT DPAD_LEFT DPAD_DOWN DPAD_CENTER DPAD_DOWN DPAD_UP BACK DPAD_RIGHT; do timeout 20 adb shell input keyevent "$k"; sleep 1; done
j_answers dojo "Bass Dojo"
dojo --es open levels --es skill notes --ei level 2
sleep 6
j_shot dojo-levels
# the Dojo's log lines so far that say $1 (the waits below count from them)
d_count() { adb logcat -d -s BassDojo:I | grep -c "$1"; }
# wait (up to $2 s) for one more log line saying $1 than there were ($3)
d_wait() { for _ in $(seq 1 $(( $2 * 4 ))); do [ "$(d_count "$1")" -gt "$3" ] && return 0; sleep 0.25; done; echo "WARN: no '$1' from the Dojo" >> "$j_log"; return 1; }
# Find the note, level 3 (all four strings): the question, a hit, a wrong note, the result
w0=$(d_count "wrong ")
# (the wrong note held 7 s for its picture: a frame a second, and the log read takes seconds)
jam --ei bannerhold 7000
dojo --es open lesson --es skill notes --ei level 2
sleep 3
j_shot dojo-note-ready
j_shot dojo-note-play
# (the demo slips on the third note: the wrong one, said on the neck and under it for 2.4 s)
d_wait "wrong " 25 "$w0" && sleep 2.5
j_now dojo-note-wrong
jam --ei bannerhold 0
for _ in $(seq 1 40); do adb logcat -d -s BassDojo:I | grep -q "result" && break; sleep 1; done
# (once its stars have all landed: the software GPU draws slowly)
for _ in $(seq 1 30); do adb logcat -d -s BassDojo:I | grep -q "stars landed" && break; sleep 0.5; done
sleep 3
j_shot dojo-note-result
# (what went wrong, a press away: Right to "Practise ..", OK, the note shown on the neck)
adb shell input keyevent 22; sleep 3
j_shot dojo-note-practise
p0=$(d_count "play notes 3: Practise")
adb shell input keyevent 23
d_wait "play notes 3: Practise" 15 "$p0" || fail "Bass Dojo: Practise after a run started nothing"
sleep 4
j_shot dojo-practise-shown
# Groove, the rock groove at 90: the count-in, the highway mid-bar, the result
# (first at a slow click, for the count-in's picture: at 90 it was over before the screen showed it)
c2=$(d_count "groove count 2"); jam --ei bannerhold 1000
dojo --es open lesson --es skill groove --ei level 2
d_wait "groove count 2" 40 "$c2" && sleep 2
j_now dojo-groove-count
jam --ei bannerhold 0
dojo --es open home
sleep 5
b2=$(d_count "groove bar 2"); b4=$(d_count "groove bar 4")
dojo --es open lesson --es skill groove --ei level 2
# (one frame a second here: the count's beats can skip one, so the first that comes; the screen
# shows a frame or two late)
d_wait "groove bar 2" 20 "$b2" && sleep 1
j_shot dojo-groove-play
d_wait "groove bar 4" 20 "$b4" && sleep 0.5
j_shot dojo-groove-play2
for _ in $(seq 1 30); do adb logcat -d -s BassDojo:I | grep -c "result" | grep -q 2 && break; sleep 1; done
for _ in $(seq 1 30); do [ "$(adb logcat -d -s BassDojo:I | grep -c "stars landed")" -ge 2 ] && break; sleep 0.5; done
sleep 3
j_shot dojo-groove-result
# Root grooves: the chord, the root, in time
dojo --es open lesson --es skill roots --ei level 0
sleep 9
j_shot dojo-roots-play
# Scales: the map first, the degrees and the steps
dojo --es open lesson --es skill scales --ei level 0
sleep 9
j_shot dojo-scale-play
# a number key picks another bass sound: the Dojo says it at the bottom (not the OS banner over its score)
# (held 10 s for the picture; the 4K emulator's screen shows a frame or two late)
jam --ei bannerhold 10000
t0=$(adb logcat -d -s BassDojo:I | grep -c "tone said")
adb shell input keyevent 10
for _ in $(seq 1 30); do [ "$(adb logcat -d -s BassDojo:I | grep -c "tone said")" -gt "$t0" ] && break; sleep 0.3; done
sleep 2
j_shot dojo-tone
jam --ei bannerhold 0
# Echo the bass: listen, then play it back
dojo --es open lesson --es skill echo --ei level 2
sleep 10
j_shot dojo-echo-play
# Tune up: the needle, then every string in tune
t0=$(d_count "all in tune")
dojo --es open tuner
sleep 2
j_now dojo-tuner-wait
sleep 5
j_shot dojo-tuner
# (the demo tunes the four strings in about 18 s: then the next step, said under it)
d_wait "all in tune" 35 "$t0" && sleep 4
adb logcat -d -s BassDojo:I | grep "tuned " | tail -4 >> "$j_log"
j_shot dojo-tuner-done
# Play in sync: Home's last card, the clicks plucked (the demo bass about 90 ms late, as a TV
# would let it be heard), then the delay measured
dojo --es open home --ei focus 9
sleep 6
j_shot dojo-home-sync
dojo --es open sync
sleep 8
j_shot dojo-sync-play
sleep 10
j_shot dojo-sync-done
# The other player: somebody waited overnight (on a sunburst bass, where today's is neon blue),
# the demo bass answers their eight bars, and the answer is kept for tomorrow
jam --es dojo "'saves;other:1'"; sleep 2
jam --es axe "'bass:neon,0,ebony,4'"; sleep 1
dojo --es open home --ei focus -3
sleep 6
j_shot dojo-home-other
dojo --es open other
sleep 6
j_shot dojo-other-ready
u2=$(d_count "duet bar 2"); u4=$(d_count "duet bar 4"); u9=$(d_count "duet done")
adb shell input keyevent KEYCODE_DPAD_CENTER
d_wait "duet bar 2" 40 "$u2" && sleep 0.5
j_now dojo-other-play
d_wait "duet bar 4" 20 "$u4" && sleep 0.8
j_now dojo-other-play2
d_wait "duet done" 60 "$u9" || fail "Bass Dojo: the eight bars with the other player never ended"
sleep 4
j_shot dojo-other-done
u0=$(d_count "duet kept")
adb shell input keyevent KEYCODE_DPAD_CENTER
d_wait "duet kept" 15 "$u0" || fail "Bass Dojo: the answer was not kept for tomorrow"
sleep 5
j_shot dojo-other-kept
adb logcat -d -s BassDojo:I | grep "duet" | tail -4 >> "$j_log"
jam --es dojo other:-1
# Let it ring: with a bass in, an open string chooses. Held on its way for the pictures, then for
# real: the low E plucked on the Dojo's home, and Continue's lesson has to start by itself
jam --es ring 0:0.6
dojo --es open home --ei focus -1
sleep 8
j_shot dojo-ring-home
jam --es ring on; sleep 3
u1=$(d_count "let ring"); up=$(d_count "play ")
for _ in 1 2 3 4; do
  jam --es ring note:28
  d_wait "let ring" 9 "$u1" && break
done
if d_wait "play " 6 "$up"; then
  echo "let it ring: the low E played Continue" >> "$j_log"
  sleep 4
  j_shot dojo-ring-lesson
else fail "Bass Dojo: the low E rang and chose nothing"; fi
jam --es ring off
adb logcat -d -s BassDojo:* | tail -n 30 >> "$j_log"
adb logcat -d -s BassDojo:I | grep -q "play notes 3" || fail "Bass Dojo: the note lesson never started"
adb logcat -d -s BassDojo:I | grep -q "result" || fail "Bass Dojo: no lesson reached its result"
adb logcat -d -s BassDojo:I | grep -q "sync" || fail "Bass Dojo: Play in sync never opened"

# A groove left in the middle is silent: its page's last frames started the click again, and it
# ticked on through every app until the bass was stopped (speed critic, round 23)
c0=$(d_count "groove bar 1")
dojo --es open lesson --es skill groove --ei level 0
if d_wait "groove bar 1" 40 "$c0"; then
  # (past the 1.5 s after which a groove with no click starts it again)
  sleep 2
  adb shell input keyevent KEYCODE_BACK
  sleep 6
  jam --es ask click
  sleep 2
  said=$(adb logcat -d -s JamDebug:I | grep -o "click o[nf]*" | tail -1)
  echo "left a groove: ${said:-no answer}" >> "$j_log"
  [ "$said" = "click on" ] && fail "Bass Dojo: the click went on after the groove was left"
  [ -z "$said" ] && echo "::warning::the engine never said whether its click is on"
else
  echo "::warning::the groove to leave never came to its first bar"
fi

fi
if piece j1; then
[ "$PART" = j1 ] && step=274
adb logcat -d -s NeonJam:* JamPanel:* JamWidgets:* JamDebug:* | tail -n 60 >> "$j_log"
tail -n 24 "$OUT/jam-song.txt" >> "$j_log"
grep -q "JamPanel.*open" "$j_log" || fail "bass mode: the panel never opened"
grep -q "JamPanel.*drawn" "$j_log" || fail "bass mode: the panel was never drawn"
# the demo song is C Am F G: its chords heard, and the switch turned them off and on
for want in "chord C" "chord Am" "chord F" "chord G"; do
  grep -q "JamSong.*$want\b" "$OUT/jam-song.txt" || fail "song chords: never heard $want in the demo song"
done
grep -q "JamSong.*chords off" "$OUT/jam-song.txt" || fail "song chords: the switch never turned them off"
grep -q "JamSongHud.*shown" "$OUT/jam-song.txt" || fail "song chords: the corner card never showed"

# The first play on a new box: Android asks for the cable input (to it a microphone). The panel
# covers every window and takes every key, so it steps aside for the question and comes back with
# the answer. (Last: taking the permission away ends the app.)
adb shell pm revoke "$PKG" android.permission.RECORD_AUDIO > /dev/null 2>&1
sleep 3
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" > /dev/null 2>&1
sleep 16
for _ in $(seq 1 30); do [ -n "$(adb shell pidof "$PKG" | tr -d '\r')" ] && adb logcat -d --pid="$(adb shell pidof "$PKG" | tr -d '\r')" -s NeonOverlay:I | grep -q Connected && break; sleep 1; done
sleep 3
j_open
p_open() { adb logcat -d -s JamPanel:I | grep -c ": open"; }
j_focus() { adb shell dumpsys window 2>/dev/null | grep -m1 mCurrentFocus | tr -d '\r'; }
o0=$(p_open)
jam --es jam start
# (the OS says first, in its own look, what Android is about to ask: OK goes on to the question.
# This waited for Android's own page behind it, which never came by itself: run 1056)
for _ in $(seq 1 20); do j_focus | grep -q "JamAllowActivity" && break; sleep 1; done
sleep 3
j_shot jam-permission-first
adb shell input keyevent KEYCODE_DPAD_CENTER
for _ in $(seq 1 20); do j_focus | grep -qi "permission" && break; sleep 1; done
sleep 4
j_shot jam-permission
if j_focus | grep -qi "permission"; then
  # Back is no for now: the question goes, the panel is there again
  adb shell input keyevent KEYCODE_BACK
  # (a slow machine: an "isn't responding" dialog had the focus as the question went, and the panel
  # waited behind it, run 1125. The watcher presses Wait on it; the panel has its time after that)
  for _ in $(seq 1 90); do [ "$(p_open)" -gt "$o0" ] && break; sleep 1; done
  echo "permission asked, then $(j_focus)" >> "$j_log"
  [ "$(p_open)" -gt "$o0" ] || fail "bass mode: the panel never came back after the question about the cable input"
else
  echo "::warning::the question about the cable input never showed: $(j_focus)"
fi
fi
cat "$OUT/answers-j.md" 2>/dev/null
cat "$j_log" | tail -n 30
