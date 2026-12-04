#!/usr/bin/env bash
# A picture tour of the YouTube mode for people to look at (not a test): every screen, a few
# short films, saved under <out>. Signed out on a cloud emulator, so the feed is YouTube's public
# one and videos do not play (YouTube's bot check for cloud addresses); everything else is as on the TV.
set -u
APK="$1"; OUT="$2"
PKG=com.neontokyo.tv
YT="$PKG/com.lumera.app.youtube.YouTubeActivity"
mkdir -p "$OUT"
n=0
LOG="$OUT/logcat.txt"
shot() {
  n=$((n + 1))
  local f; f=$(printf "%02d-%s" "$n" "$1")
  adb exec-out screencap -p > "$OUT/$f.png"
  timeout 20 adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 && adb pull /sdcard/ui.xml "$OUT/$f.xml" > /dev/null 2>&1
  echo "shot $f"
}
key() { for k in "$@"; do adb shell input keyevent "$k"; sleep 0.9; done; }
from=1
mark() { from=$(($(wc -l < "$LOG") + 1)); }
wait_log() { # <pattern> <seconds>: waits for a NeonYouTube line since the last mark
  local t=0
  while [ "$t" -lt "$2" ]; do
    tail -n +"$from" "$LOG" | grep "NeonYouTube" | grep -q "$1" && return 0
    sleep 3; t=$((t + 3))
  done
  echo "(no '$1' after $2 s)"; return 1
}
tap_text() { # <text>: taps the middle of the first thing on screen with that text
  timeout 20 adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  adb pull /sdcard/ui.xml "$OUT/tap.xml" > /dev/null 2>&1
  local xy
  xy=$(python3 - "$1" "$OUT/tap.xml" <<'P'
import re, sys, xml.etree.ElementTree as ET
want, path = sys.argv[1], sys.argv[2]
try:
    root = ET.parse(path).getroot()
except Exception:
    sys.exit(0)
for node in root.iter('node'):
    if node.get('text') == want or node.get('content-desc') == want:
        a, b, c, d = map(int, re.findall(r'\d+', node.get('bounds')))
        print((a + c) // 2, (b + d) // 2)
        break
P
)
  if [ -n "$xy" ]; then adb shell input tap $xy; sleep 1.2; else echo "(no '$1' on screen)"; fi
}
type_text() { adb shell input text "$(echo "$1" | sed 's/ /%s/g')"; sleep 1; }
film() { # <name> <seconds> <steps...>
  local name=$1 secs=$2; shift 2
  adb shell screenrecord --time-limit "$secs" --size 1280x720 --bit-rate 8000000 "/sdcard/$name.mp4" > /dev/null 2>&1 &
  local rec=$!
  "$@"
  wait "$rec" 2>/dev/null || true
  adb pull "/sdcard/$name.mp4" "$OUT/$name.mp4" > /dev/null 2>&1 || true
  echo "film $name"
}
start() { mark; adb shell am start -n "$YT" "$@" > /dev/null 2>&1; }
fresh() { adb shell am force-stop "$PKG"; sleep 1; start "$@"; }
# The collapsed menu on the left: icons at x 71
RAIL_SEARCH="71 243"; RAIL_HOME="71 340"; RAIL_SUBS="71 436"; RAIL_MUSIC="71 532"; RAIL_LIB="71 628"; RAIL_ACCOUNT="71 980"
rail() { adb shell input tap $1; sleep 3; }

adb install -r -g "$APK" > "$OUT/install.txt" 2>&1 || { cat "$OUT/install.txt"; exit 1; }
adb logcat -c
adb logcat -v time > "$LOG" 2>&1 &
LOGCAT=$!
adb shell settings put system screen_off_timeout 1800000

# --- Home ---------------------------------------------------------------------------------
fresh
wait_log "feed rows=[1-9]" 120
sleep 6
shot hem
key KEYCODE_DPAD_RIGHT; sleep 1.5
shot hem-fokus
for i in 1 2 3 4 5; do key KEYCODE_DPAD_DOWN; sleep 1.8; shot "hem-rad-$((i + 1))"; done
for i in 1 2 3 4 5; do key KEYCODE_DPAD_UP; done
sleep 1
key KEYCODE_DPAD_LEFT KEYCODE_DPAD_LEFT KEYCODE_DPAD_LEFT KEYCODE_DPAD_LEFT KEYCODE_DPAD_LEFT; sleep 1.5
shot meny-utfalld
key KEYCODE_DPAD_RIGHT; sleep 1

# --- Search -------------------------------------------------------------------------------
rail "$RAIL_SEARCH"
shot sok
key KEYCODE_DPAD_CENTER; sleep 2
type_text "city pop"
sleep 3
shot sok-skriver
mark
key KEYCODE_ENTER
sleep 8
sleep 6
key KEYCODE_BACK; sleep 1
shot sok-resultat
key KEYCODE_DPAD_DOWN; sleep 1.5
shot sok-resultat-fokus

# --- Subscriptions, library, account ------------------------------------------------------
rail "$RAIL_SUBS"; sleep 2; shot prenumerationer
rail "$RAIL_LIB"; sleep 2; shot bibliotek
rail "$RAIL_ACCOUNT"; sleep 2; shot konto
key KEYCODE_DPAD_RIGHT; sleep 1
for i in 1 2 3 4 5 6; do key KEYCODE_DPAD_DOWN; done
sleep 1; shot konto-installningar
for i in 1 2 3 4 5 6 7 8; do key KEYCODE_DPAD_DOWN; done
sleep 1; shot konto-installningar-2

# --- Sign in ------------------------------------------------------------------------------
fresh --ez signin true
sleep 14
shot logga-in

# --- Video player -------------------------------------------------------------------------
fresh
wait_log "feed rows=[1-9]" 120
sleep 5
key KEYCODE_DPAD_RIGHT KEYCODE_DPAD_RIGHT
mark
# The cloud emulator never gets the streams (YouTube's bot check), so the player is pictured while
# it opens, with the video's picture behind; after the retries it shows why it could not play
key KEYCODE_DPAD_CENTER
sleep 2.5
shot videospelare-oppnar
tap_text "Härnäst ▾"; sleep 2
shot videospelare-harnast
key KEYCODE_BACK; sleep 1
tap_text "Kanal"; sleep 8
shot kanal
key KEYCODE_DPAD_DOWN; sleep 1.5
shot kanal-fokus
key KEYCODE_BACK; sleep 2
wait_log "problem " 60
sleep 2
shot videospelare-gick-inte
key KEYCODE_BACK KEYCODE_BACK

# --- Music --------------------------------------------------------------------------------
fresh --es tab music
wait_log "music rows=[1-9]" 120
sleep 6
shot musik
key KEYCODE_DPAD_DOWN; sleep 1.5
shot musik-rad-2
key KEYCODE_DPAD_UP; sleep 1
mark
key KEYCODE_DPAD_CENTER
wait_log "playing \|problem " 60
sleep 8
shot musikspelare
tap_text "Party"; sleep 10
shot musikspelare-party
tap_text "Sök & köa"; sleep 3
shot musik-sok-och-koa
key KEYCODE_DPAD_CENTER; sleep 2
type_text "plastic love"
mark
key KEYCODE_ENTER
sleep 8
sleep 6
key KEYCODE_BACK; sleep 1
key KEYCODE_DPAD_DOWN; sleep 1.5
shot musik-sokresultat
key KEYCODE_DPAD_CENTER; sleep 2.5
shot musik-var-i-kon
key KEYCODE_DPAD_CENTER; sleep 2
shot musik-lagd-i-kon
rail "$RAIL_MUSIC"; sleep 3
shot musik-med-miniSpelare
key KEYCODE_DPAD_RIGHT; key KEYCODE_DPAD_DOWN; key KEYCODE_DPAD_CENTER; sleep 2.5
shot musik-var-i-kon-2
key KEYCODE_DPAD_RIGHT; sleep 1
shot musik-spela-harnast
key KEYCODE_BACK; sleep 1.5
# back into the player: the mini player opens it
mark
fresh --es tab music
wait_log "music rows=[1-9]" 90
sleep 5
key KEYCODE_DPAD_CENTER
sleep 10
shot musikspelare-ko
# the song's words in the right pane (fetched for real; the song itself does not play here)
tap_text "Låttext"; sleep 10
shot musikspelare-lattext
tap_text "Din kö"; tap_text "Härnäst"; sleep 1
tap_text "Party på"; sleep 2
# out of the player: the music keeps its own pause button in the menu, and the music tab opens
# a party from its header
key KEYCODE_BACK; sleep 2.5
shot musik-pausknapp-i-menyn
tap_text "Lyssna tillsammans"; sleep 6
shot musik-lyssna-tillsammans
tap_text "Avsluta party"; sleep 2
shot musik-party-avslutat

# --- Video quality --------------------------------------------------------------------------
# Pictured with a typical 4K video's qualities ("demo_quality"): the cloud never gets streams
# (a video opened straight away: the feed's first card is sometimes a playlist)
fresh --ez demo_quality true --es video dQw4w9WgXcQ
wait_log "problem " 120
sleep 4
shot videospelare-kvalitetsknapp
tap_text "Auto · 4K60"; sleep 2
shot videospelare-kvalitet
key KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN; sleep 1
shot videospelare-kvalitet-fokus
key KEYCODE_DPAD_CENTER; sleep 2
shot videospelare-kvalitet-1080p
# Down from the controls opens Härnäst, Up from Härnäst comes back to the controls
# (nothing plays here, so the controls never hide: the first-press step isn't pictured)
key KEYCODE_DPAD_DOWN; sleep 2
shot videospelare-ner-till-harnast
key KEYCODE_DPAD_UP; sleep 1.5
shot videospelare-upp-tillbaka-till-tiden
# Listen and back again: the video goes on as sound, it stays one press away from the rows
# ("Spelas nu" and the mini player), and its picture comes back from the music screen
tap_text "Lyssna"; sleep 3
shot lyssna-musikskarm
key KEYCODE_BACK; sleep 2
shot lyssna-tillbaka-i-flodet
tap_text "Spelas nu"; sleep 3
shot lyssna-spelas-nu-igen
tap_text "Visa video"; sleep 3
shot lyssna-visa-video-igen
key KEYCODE_BACK; sleep 2
shot lyssna-video-stangd

# --- Films --------------------------------------------------------------------------------
home_tour() {
  sleep 3
  key KEYCODE_DPAD_RIGHT; sleep 1.2; key KEYCODE_DPAD_RIGHT; sleep 1.2; key KEYCODE_DPAD_RIGHT; sleep 1.2
  key KEYCODE_DPAD_DOWN; sleep 1.5; key KEYCODE_DPAD_DOWN; sleep 1.5; key KEYCODE_DPAD_DOWN; sleep 1.5
  key KEYCODE_DPAD_RIGHT; sleep 1.2; key KEYCODE_DPAD_RIGHT; sleep 1.2
  key KEYCODE_DPAD_UP; sleep 1.2; key KEYCODE_DPAD_UP; sleep 1.2; key KEYCODE_DPAD_UP; sleep 1.2
  key KEYCODE_DPAD_LEFT KEYCODE_DPAD_LEFT KEYCODE_DPAD_LEFT KEYCODE_DPAD_LEFT; sleep 2
  key KEYCODE_DPAD_DOWN; sleep 1.2; key KEYCODE_DPAD_DOWN; sleep 1.2; key KEYCODE_DPAD_CENTER; sleep 3
  key KEYCODE_DPAD_RIGHT; sleep 1.5; key KEYCODE_DPAD_DOWN; sleep 2
}
fresh
wait_log "feed rows=[1-9]" 120
film film-hem 40 home_tour
music_tour() {
  sleep 3
  key KEYCODE_DPAD_RIGHT; sleep 1.2; key KEYCODE_DPAD_RIGHT; sleep 1.2; key KEYCODE_DPAD_CENTER; sleep 10
  key KEYCODE_DPAD_RIGHT; sleep 1; key KEYCODE_DPAD_RIGHT; sleep 1; key KEYCODE_DPAD_RIGHT; sleep 1; key KEYCODE_DPAD_RIGHT; sleep 2
  key KEYCODE_BACK; sleep 3
  key KEYCODE_DPAD_RIGHT; sleep 1.2; key KEYCODE_DPAD_CENTER; sleep 3
  key KEYCODE_DPAD_CENTER; sleep 4
}
fresh --es tab music
wait_log "music rows=[1-9]" 120
film film-musik 40 music_tour

kill "$LOGCAT" 2>/dev/null
grep "NeonYouTube" "$LOG" > "$OUT/youtube-log.txt" || true
rm -f "$OUT/tap.xml"
echo "tour done: $n pictures"
