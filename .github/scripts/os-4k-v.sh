# Neon Tokyo OS 4K pass, part v: the assistant (com.lumera.app.assist). Its island over Home and over
# a film, timers, the calendar's widget and week, its page in Settings, and last its real ears and
# voice on a recorded sentence. Everything said and planned here is made up. Sourced by os-4k.sh
# after its setup (its helpers: shot, key, fail, wait_for).
step=800
v_log="$OUT/assistant.txt"; : > "$v_log"
v_say() { adb shell am broadcast -a com.neontokyo.tv.OVERLAY --es show "$1" ${2:+--es text "'$2'"} > /dev/null 2>&1; }
v_count() { adb logcat -d -s NeonAssist:I NeonVoice:I | grep -cE "$1" || true; }
# v_wait PATTERN BEFORE SECONDS
v_wait() { local i; for i in $(seq 1 $(($3 * 2))); do [ "$(v_count "$1")" -gt "$2" ] && return 0; sleep 0.5; done; return 1; }
# (a look with uiautomator takes the overlay service down: plain pictures here)
v_shot() { step=$((step + 1)); adb exec-out screencap -p > "$OUT/$(printf "%d-%s" "$step" "$1").png"; echo "step $step $1"; }
# v_ask WORDS KIND NAME: said as text; the kind it was taken for is in the log, the picture as it answers
v_ask() {
  local b w; b=$(v_count "$2 in "); w=$(v_count "the words stand")
  v_say assist:say "$1"
  v_wait "$2 in " "$b" 20 || fail "\"$1\" was not taken for $2: $(adb logcat -d -s NeonAssist:I | tail -n 1)"
  # (the words come after what it does first; told in the log as they stand)
  # (what opens brings itself, and what was not to be done is left alone: no words then)
  [ "$2" = Play ] || [ "$2" = Never ] || v_wait "the words stand" "$w" 12 || echo "::warning::no words stood for \"$1\""
  sleep "${4:-2}"
  [ -n "${3:-}" ] && v_shot "$3"
  return 0
}
adb logcat -G 8M > /dev/null 2>&1
adb shell pm grant "$PKG" android.permission.RECORD_AUDIO > /dev/null 2>&1
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tide night --es os_board agenda > /dev/null 2>&1
sleep 14
adb shell settings put secure enabled_accessibility_services "$PKG/com.lumera.app.overlay.NeonOverlayService"
adb shell settings put secure accessibility_enabled 1
for _ in $(seq 1 30); do adb logcat -d -s NeonOverlay:I | grep -q Connected && break; sleep 1; done
sleep 4
v_say assist:face "day 12"; sleep 9
v_shot rost-hem-med-kalender
v_say assist:face "listen"; sleep 3; v_shot rost-lyssnar-forst; v_say assist:close; sleep 1
v_say assist:face "listen Jag vill se Interst"; sleep 5; v_shot rost-lyssnar
v_say assist:close; sleep 1
v_ask "sätt en timer på tio minuter för äggen" Timer rost-timer-svar
sleep 4; v_shot rost-timer-droppen
v_ask "set a timer for five minutes for the pizza" Timer
sleep 4; v_shot rost-tva-timrar
# (run 1145: every gradient of it was black in this one picture; whether it comes again)
sleep 2; v_shot rost-tva-timrar-vila
v_ask "hur lång tid är det kvar" TimerLeft rost-hur-lange-kvar
sleep 3
v_ask "vad har jag imorgon" Agenda rost-vad-har-jag-imorgon
v_ask "och på måndag då" Agenda
v_ask "när är tandläkaren" AgendaWhen rost-nar-ar-tandlakaren
v_ask "påminn mig om att ringa hem klockan åtta" Remind rost-paminnelse
v_ask "väck mig varje vardag klockan sju" Alarm rost-vackning-varje-vardag
v_ask "pausa om tio minuter" Later rost-pausa-om-tio-minuter
v_ask "vilka påminnelser har jag" Waiting rost-paminnelser
v_ask "vad är klockan i tokyo" ClockIn rost-klockan-i-tokyo
v_ask "när är midsommar" DayOf rost-midsommar
v_ask "sätt två timrar, en på fem minuter och en på tio" Timer rost-tva-timrar-i-en-mening
# (a talk goes on: the one just set is the one that is changed)
v_ask "tio minuter för pastan" Timer
v_ask "nej jag menade tolv" Timer rost-nej-tolv
v_ask "stoppa timern för såsen" TimerStop rost-ingen-sadan-timer
v_ask "stäng inte av filmen" Never
v_ask "spara dune till senare" Save rost-sparad-till-senare
v_ask "höj volymen" Volume
v_ask "ångra" Undo
v_ask "släck i köket" Lights rost-inga-lampor-kopplade
v_ask "vad är klockan" Clock
v_ask "flurk blarg snork" Unknown rost-forstod-inte
v_ask "kasta tärning" Dice
v_say assist:face off; sleep 2
v_say assist:face "timer 31 600 ägg"; sleep 3; v_shot rost-sista-halvminuten
sleep 30; v_shot rost-aggen-ar-klara
v_say assist:close; sleep 2
v_say assist:face "fetch 0.42"; sleep 2; v_shot rost-hamtas
v_say assist:close; sleep 1

# ---- The one who answers: what it does, and how it brings the next screen in (stopped on the way) ----
for x in "LightsOut lampor-slacks" "Love alskade-filmen" "Snow snovader" "Dice tarning"; do v_say assist:face "do ${x%% *}"; sleep 3.5; v_shot "rost-maskot-${x##* }"; v_say assist:close; sleep 1.5; done
for x in "Hana lugn" "Ren djup" "Kai varm"; do v_say assist:face "voice ${x%% *}"; sleep 1; v_say assist:face "do Nod"; sleep 2.5; v_shot "rost-maskot-${x%% *}-${x##* }"; v_say assist:close; sleep 1.5; done
v_say assist:face "voice Bluey"; sleep 1
for x in "film 0.42 drar-ner-filmen" "film 1.0 filmen-framme" "game 0.84 drar-in-spelet" "app 0.5 dyker-in-i-appen"; do
  set -- $x; v_say assist:face "trip $1 $2"; sleep 5; v_shot "rost-maskot-$3"; v_say assist:face "trip over"; sleep 2
done

# ---- The film asked for opens on its page, and a timer over it goes out of the way ----
# (the made-up meeting twelve minutes in had its last minute just here, run 1200, and is rightly told over a film)
v_say assist:face "day 200"; sleep 1
v_say assist:face "timer 400 600 pasta"; sleep 1
v_ask "jag vill se interstellar" Play
sleep 24; v_shot rost-interstellar-oppnad
adb shell dumpsys activity activities | grep -qE "(mResumedActivity|topResumedActivity).*MainActivity" || fail "the film asked for did not open"
adb shell dumpsys window windows | grep -q "NeonOverlay" && echo "::warning::something of the overlay still stands over the film's page"
v_say assist:face off

# ---- The widget's week, and the page in Settings ----
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es panel settings:Voice > /dev/null 2>&1
# (right after a film the emulator's graphics stood still for 24 s, run 1206)
sleep 45; v_shot rost-installningar
adb shell input keyevent DPAD_DOWN; sleep 5; adb shell input keyevent DPAD_CENTER; sleep 4; v_shot rost-valj-rost
# (its PC stands last on the page)
adb shell input keyevent BACK; sleep 3
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es panel settings:Voice > /dev/null 2>&1; sleep 15
for _ in 1 2 3 4 5 6 7 8 9 10 11; do adb shell input keyevent DPAD_DOWN; sleep 0.4; done; sleep 15
adb shell input keyevent DPAD_CENTER; sleep 4; v_shot rost-koppla-datorn
v_say assist:face "pc 482913"; sleep 3; v_shot rost-din-dator-siffror; v_say assist:face "pc"; sleep 3; v_shot rost-din-dator; v_say assist:face off; sleep 1
adb shell input keyevent BACK; sleep 2; adb shell input keyevent BACK; sleep 3

# ---- Its real ears and voice: fetched as on the box, a recorded sentence in the microphone's place ----
# (the engine's emulator build: how fast it is says nothing of the box)
adb root > /dev/null 2>&1; sleep 4; adb wait-for-device
adb shell id | grep -q "uid=0" || { echo "::warning::no root on this emulator: the ears were not tried"; return 0; }
v_say assist:press
for _ in $(seq 1 60); do adb logcat -d -s NeonVoice:I | grep -q "the voice is here" && break; sleep 4; done
if adb logcat -d -s NeonVoice:I | grep -q "the voice is here"; then
  d=/data/data/$PKG/files; who=$(adb shell stat -c %u "$d" | tr -d '\r')
  adb push "$(dirname "$0")/voice-fixture.pcm" "$d/assist-test.pcm" > /dev/null 2>&1
  adb shell chown "$who:$who" "$d/assist-test.pcm"; adb shell restorecon "$d/assist-test.pcm" 2> /dev/null
  sleep 6; v_say assist:close; sleep 1
  b=$(v_count "Play in ")
  v_say assist:press; sleep 3; v_shot rost-hor-pa-riktigt
  v_wait "Play in " "$b" 150 || fail "a recorded sentence was not understood: $(adb logcat -d -s NeonVoice NeonAssist | tail -n 3 | tr '\n' ' ')"
  sleep 12; v_shot rost-hord-och-oppnad
  # (and it says who it is, aloud, with its lips by what is heard; the emulator has all day to make it)
  for who in Bluey Hana; do
    b=$(v_count "speaks after"); v_say assist:close; sleep 2; v_say assist:meet "$who"
    v_wait "speaks after" "$b" 90 || fail "$who never spoke: $(adb logcat -d -s NeonVoice | tail -n 3 | tr '\n' ' ')"
    v_shot "rost-$who-talar"; sleep 8
  done
  adb logcat -d -s NeonVoice:I | grep -q "sounds on its lips" || fail "no lips were found for what was said: $(adb logcat -d -s NeonVoice | tail -n 3 | tr '\n' ' ')"
  adb shell dumpsys meminfo "$PKG:voice" | grep -E "TOTAL PSS|TOTAL:" | head -n 1 >> "$v_log"
  # (held with the voice's process gone: what is said in the second it takes to come is heard beside it,
  # handed over and read; the emulator hears silence, so it says that it heard nothing)
  adb shell rm -f "$d/assist-test.pcm"; v_say assist:close; sleep 1
  adb shell kill -9 "$(adb shell pidof "$PKG:voice" | tr -d '\r')"; sleep 2
  b=$(v_count "first words: [0-9]+ ms"); v_say assist:hold
  v_wait "first words: [1-9][0-9]{3} ms" "$b" 30 || fail "the first words of a cold press were not heard: $(adb logcat -d -s NeonVoice | tail -n 3 | tr '\n' ' ')"
  sleep 1; v_shot rost-horde-inget
  adb logcat -d -s NeonVoice:I | grep "first words" | tail -n 1 >> "$v_log"
else echo "::warning::the voice's models never came: $(adb logcat -d -s NeonVoice | tail -n 2 | tr '\n' ' ')"; fi
adb logcat -d -s NeonAssist NeonVoice | tail -n 120 >> "$v_log"
