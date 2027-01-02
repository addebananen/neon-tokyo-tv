#!/bin/bash
# Neon Remote on a test phone: paired by the link the TV's page gives, locked with a film on the TV,
# the card's own buttons pressed from the lock screen, and the remote opened from it. The box is
# web/test/remote-mock.py on this machine (10.0.2.2 for the emulator). $1: the API level.
set -uo pipefail
API=$1
cd "$(dirname "$0")/../.."
mkdir -p shots
BOX=http://127.0.0.1:8231
python3 web/test/remote-mock.py 8231 os & MOCK=$!
trap 'kill $MOCK 2>/dev/null' EXIT
P=com.neontokyo.remote
bad=0
shot() { adb exec-out screencap -p > "shots/android$API-$1.png"; }
fail() { echo "::error::API $API: $1"; bad=1; shot "fail-$2"; }
pressed() { curl -s $BOX/mock/pressed; }
said() { curl -s -X POST -d "$1" $BOX/mock/card >/dev/null; }
# the middle of what carries this name on the screen, or nothing
spot() {
  ui_dump /sdcard/w.xml >/dev/null 2>&1; adb exec-out cat /sdcard/w.xml > /tmp/w.xml
  python3 - "$1" <<'PY'
import re, sys
want = sys.argv[1]
s = open('/tmp/w.xml', encoding='utf-8', errors='ignore').read()
for n in re.findall(r'<node [^>]*>', s):
    if re.search(r'(text|content-desc)="%s"' % re.escape(want), n):
        x1, y1, x2, y2 = map(int, re.search(r'bounds="\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]"', n).groups())
        if x2 > x1 and y2 > y1: print((x1 + x2) // 2, (y1 + y2) // 2); break
PY
}
tap() { local at; for _ in 1 2 3 4 5 6; do at=$(spot "$1"); [ -n "$at" ] && { adb shell input tap $at; return 0; }; sleep 2; done; echo "on the screen: $(grep -oE '(text|content-desc)="[^"]+"' /tmp/w.xml | sort -u | tr '\n' ' ' | cut -c1-900)"; return 1; }

# (the walks' own look at the screen: uiautomator waits for a stillness the card's wave never gives it)
. .github/scripts/os-dump.sh
adb install -r phone/android/build/outputs/apk/release/*.apk || exit 1
[ "$API" -ge 33 ] && adb shell pm grant $P android.permission.POST_NOTIFICATIONS
adb shell settings put secure lock_screen_show_notifications 1
adb shell settings put secure lock_screen_allow_private_notifications 1
adb shell settings put system screen_off_timeout 600000
adb shell cmd uimode night yes
# (a phone with a code, as people have them; locked at once as its screen goes dark, not 5 s later)
adb shell locksettings set-pin 1234
adb shell settings put secure lock_screen_lock_after_timeout 0
lock() { adb shell input keyevent KEYCODE_SLEEP; sleep 4; adb shell input keyevent KEYCODE_WAKEUP; sleep 5; adb shell dumpsys window | grep -E "isKeyguardShowing|mDreamingLockscreen|KeyguardShowing=" | tr '\n' ' '; echo; }
# (an emulator's Wi-Fi sometimes sleeps through its own start)
adb shell svc wifi enable
for _ in $(seq 1 30); do adb shell dumpsys wifi | grep -qE 'mWifiInfo SSID: "?AndroidWifi' && break; adb shell cmd -w wifi connect-network AndroidWifi open >/dev/null 2>&1; sleep 2; done
adb shell dumpsys wifi | grep -m1 -oE 'mWifiInfo SSID: [^,]*'
adb shell settings put global hide_error_dialogs 1
adb logcat -c
adb shell "am start -W -a android.intent.action.VIEW -d 'neonremote://join?h=10.0.2.2:8231&k=testkey' $P" | tail -3
sleep 20; shot 1-remote
# (Android's own question, asked once: may it run in the background; answered as people at home would)
A=$(spot "Allow"); [ -n "$A" ] && { shot 1b-battery; adb shell input tap $A; sleep 2; }
adb shell dumpsys notification --noredact | grep -q "pkg=$P" || fail "no card after pairing" card
# (from the home screen: this phone has no graphics chip, and with the remote's page in front its lock
# took 5 s and more of the app's main thread, and Android shut the app down for it)
adb shell input keyevent KEYCODE_HOME; sleep 8
lock
shot 2-lock-film
# the phone's own volume key is the TV's while something plays there
adb shell input keyevent KEYCODE_VOLUME_UP; sleep 2
adb shell dumpsys media_session | grep -E "volumeType=REMOTE"; { [ -n "$(spot "Living room")" ] && echo "the card names the TV" || echo "::warning::API $API: the card does not say the TV's name: $(grep -oE '(text|content-desc)="[^"]+"' /tmp/w.xml | tr '\n' ' ' | cut -c1-500)"; }
pressed | grep -q volup && echo "the volume key steers the TV" || fail "the volume key did not reach the box" volume
# (Android's own volume panel stands beside the card a while, and takes the first tap outside it for its goodbye)
sleep 6
# (a slow test phone loses a tap now and then, and Android's guard against a pocket's touches may: pressed
# again till it counts, and how many it took is said)
REMOTE=; for _ in 1 2 3 4; do REMOTE=$(spot "Remote"); [ -n "$REMOTE" ] || [ "$API" -lt 33 ] && break; sleep 2; done
for b in "Pause=pause" "On 10 seconds=fwd10"; do
  w=${b#*=}; b=${b%=*}; f=$(echo $b | tr ' ' -)
  for n in 1 2 3 4; do
    tap "$b" || { fail "no '$b' on the lock screen" "$f"; break; }
    for _ in 1 2 3 4 5; do sleep 1; pressed | grep -q "\"$w\"" && break 2; done
  done
  shot "3-$f"; echo "after $b ($n): $(pressed)"
done
shot 3-lock-paused
P1=$(pressed); echo "pressed: $P1"
if ! echo "$P1" | grep -q '"pause"'; then
  # where the app stands: its threads, and whether the presses come late
  adb root > /dev/null 2>&1; sleep 4; adb shell kill -3 $(adb shell pidof $P); sleep 4
  adb shell 'cat $(ls -t /data/anr/trace_* | head -1)' > "shots/android$API-threads.txt"
  grep -A22 -E '^"(pool-|tv-line|main)' "shots/android$API-threads.txt" | cut -c1-150 | head -90
  for i in 1 2 3 4 5 6; do sleep 5; echo "$((i * 5)) s later: $(pressed)"; done
fi
echo "$P1" | grep -q '"pause"' || fail "Pause on the card never reached the box" pause
echo "$P1" | grep -q 'fwd10' || fail "10 seconds on never reached the box" fwd
echo "Remote at $REMOTE"
# a video comes on
said '{"playing":{"title":"Midnight Pretenders","artist":"Tomoko Aran","kind":"youtube","art":"a2","on":true,"duration":265000,"position":83000,"speed":1,"seek":true,"next":true}}'
sleep 6; shot 4-lock-video
adb shell dumpsys media_session | grep -q "Midnight Pretenders" || fail "the card did not follow to the video" video
# the remote, over the lock screen
# (Android 11 shows three buttons on the lock screen; there the card itself opens the remote)
[ -z "$REMOTE" ] && [ "$API" -lt 33 ] && REMOTE=$(spot "Midnight Pretenders")
[ -n "$REMOTE" ] || fail "no Remote button on the card" remote-button
# (Android's guard against a pocket's touches may not count the first tap on the lock screen; newer ones ask for the phone's code first)
inside() { adb shell dumpsys activity activities | grep -E "ResumedActivity" | grep -q "$P"; }
opened=; [ -n "$REMOTE" ] && for n in 1 2 3 4; do
  adb shell input tap $REMOTE; sleep 7; shot 5-remote-from-card
  inside && { opened=1; echo "the remote opened over the lock, tap $n"; break; }
  if [ -n "$(spot "Enter your PIN")$(spot "Emergency")$(spot "EMERGENCY")" ]; then
    adb shell input text 1234; adb shell input keyevent KEYCODE_ENTER
    for _ in 1 2 3 4 5 6 7 8; do sleep 2; inside && { opened=1; break; }; done
    sleep 5; shot 5b-remote-after-code; echo "the phone's code first, tap $n"; break
  fi
  echo "tap $n on Remote was not counted"
done
[ -n "$opened" ] || fail "the Remote button did not open the remote" remote
# (and its page is drawn, not only its window)
if [ -n "$opened" ]; then
  page=; for n in $(seq 1 12); do [ -n "$(spot "Talk")$(spot "Home")" ] && { page=1; echo "the remote's page is drawn, look $n"; break; }; sleep 4; done; sleep 2; shot 5c-remote-page
  [ -n "$page" ] || fail "the remote's page was never drawn" remote-page
fi
adb shell input keyevent KEYCODE_HOME; sleep 8
# nothing plays: the card goes
said '{"playing":null}'; lock; shot 6-lock-rest
# the phone runs out of memory and lets the app go: the card comes back by itself
said '{"playing":{"title":"After The Rain","artist":"Neon Tokyo","kind":"film","art":"a1","on":true,"duration":6540000,"position":1523000,"speed":1,"seek":true}}'; sleep 4
PID=$(adb shell pidof $P); adb shell run-as $P true 2>/dev/null; adb root >/dev/null 2>&1; sleep 4; adb shell kill -9 $PID; 
for n in $(seq 1 20); do sleep 2; adb shell dumpsys media_session | grep -q "After The Rain" && { echo "back $((n * 2)) s after the phone let it go"; break; }; done
adb shell dumpsys media_session | grep -q "After The Rain" || fail "the card did not come back after the app was let go" back
# (and it is to be seen there, not only known to Android)
seen=; for n in $(seq 1 8); do [ -n "$(spot "After The Rain")" ] && { seen=1; echo "seen on the lock screen again, look $n"; break; }; sleep 2; done; shot 6b-back
[ -n "$seen" ] || { fail "the card came back to Android but not to the lock screen" back-unseen; adb shell dumpsys notification --noredact | grep -A25 "NotificationRecord.*$P" | cut -c1-200 | head -50; }
# unlocked, in the shade
said '{"playing":{"title":"Night Train to Hakodate","artist":"Neon Tokyo","kind":"film","art":"a1","on":true,"duration":6540000,"position":1523000,"speed":1,"seek":true}}'
adb shell wm dismiss-keyguard; sleep 3; adb shell input text 1234; adb shell input keyevent KEYCODE_ENTER; sleep 3; adb shell input keyevent KEYCODE_HOME; sleep 2; adb shell cmd statusbar expand-notifications; sleep 4; shot 7-shade
adb shell cmd statusbar collapse; sleep 1
# and by itself after a restart of the app, as after a boot: nothing opened by hand
adb shell am force-stop $P; sleep 2
adb shell am start -W -n $P/.RemoteActivity >/dev/null; sleep 15; shot 8-again
adb logcat -d > /tmp/all.log
# where the app's main thread stood, had Android called it unresponsive
if grep -q "ANR in $P" /tmp/all.log; then
  echo "::warning::API $API: Android called the app unresponsive $(grep -c "ANR in $P" /tmp/all.log) time(s)"
  adb root > /dev/null 2>&1; sleep 3
  for f in $(adb shell ls -t /data/anr/ | tr -d '\r' | grep anr_ | head -4); do
    adb shell cat /data/anr/$f > /tmp/anr.txt; grep -q "Cmd line: $P" /tmp/anr.txt || continue
    echo "== $f"; grep -A32 -E '^"(main|RenderThread)"' /tmp/anr.txt | cut -c1-170 | head -75
  done
fi
grep -E "NeonRemote|AndroidRuntime|$P" /tmp/all.log | tail -900 > "shots/android$API-log.txt"
grep -A12 "FATAL EXCEPTION" /tmp/all.log | head -40 | grep . && fail "the app crashed" crash
grep -E "NeonRemote" /tmp/all.log | grep -v MediaSessionStack | tail -15 | cut -c1-200
exit $bad
