# Neon Tokyo OS 4K pass, part t (the themes & settings thread): the theme picker's tabs, the quiet
# clock's faces, the wake intros (with the greeting by name and Who's watching? as the box wakes),
# the welcome, accessibility (Reduce motion, Increase contrast, Bold text) and Settings (Screen
# saver & sleep, Profiles, Look & feel, the value lists), all on one emulator.
# Sourced by os-4k.sh when its part is t: its helpers (shot, key, quick, fail) and PKG, OUT.

# (this part's shots numbered from 300, clear of the other parts')
step=300
t_home() { adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" "$@" > /dev/null 2>&1; }
# t_count TAG PATTERN: how many of the tag's lines say it
t_count() { adb logcat -d -s "$1:I" 2>/dev/null | grep -c "$2" || true; }
# t_wait TAG PATTERN BEFORE SECONDS: until the tag has said it more times than BEFORE
t_wait() {
  local i
  for i in $(seq 1 $(($4 * 2))); do [ "$(t_count "$1" "$2")" -gt "$3" ] && return 0; sleep 0.5; done
  return 1
}

# As on the box, the OS app may write the system's settings (a privileged system app there)
adb shell pm grant "$PKG" android.permission.WRITE_SECURE_SETTINGS > /dev/null 2>&1 || echo "::warning::WRITE_SECURE_SETTINGS not granted"
# (Home takes the screensaver as it starts: started again if it began before the grant)
adb shell settings get secure screensaver_components 2>/dev/null | grep -q NeonDreamService || { adb shell am force-stop "$PKG"; sleep 2; }
# (with the Today cards on, as part a has them: on a new profile's defaults the row was empty and
# the shots read as the Today row gone after a wake, round 58; a second start, as the hook is read
# by a Home already running, round 59)
t_home
sleep 10
t_home --es os_today all
sleep 6
[ "${T_HALF:-themes}" = settings ] && step=400
shot home
# (Home's first start on the box makes Neon's screensaver the system's)
{ adb shell settings get secure screensaver_components; adb shell settings get secure screensaver_enabled; adb shell settings get system screen_off_timeout; adb shell settings get secure sleep_timeout; adb logcat -d -s OsRest:I | tail -n 4; } > "$OUT/rest-start.txt" 2>&1
grep -q "NeonDreamService" "$OUT/rest-start.txt" || fail "Home's start didn't make Neon's screensaver the system's: $(tr '\n' ' ' < "$OUT/rest-start.txt")"

# Two halves, each on an emulator of its own (round t4: the whole part ran past the job's 52
# minutes): t = the picker, the quiet clock, the wakes, the welcome and accessibility; u (os-4k-u.sh)
# = Settings and Day & night
T_HALF=${T_HALF:-themes}
# ---- Settings: opened, walked and closed (by both halves: defined before either) ----
t_settings() {
  local n0 v0
  n0=$(t_count OsSettings "in focus"); v0=$(t_count NeonHome "veiled$")
  t_home --es panel "$1"
  # (one drawn frame of the emulator's can take 14 s at 4K)
  t_wait OsSettings "in focus" "$n0" 40 || echo "::warning::Settings ($1) opened with nothing in focus"
  t_wait NeonHome "veiled$" "$v0" 20
  sleep 7
}
t_close() {
  local c0 u0; c0=$(t_count OsSettings "closed"); u0=$(t_count NeonHome "unveiled")
  for _ in 1 2 3 4; do
    key BACK
    # (given ten seconds before it is pressed again: a second Back on Home leaves it where it isn't
    # the box's own Home, and run 952's 434 was the emulator's launcher)
    t_wait OsSettings "closed" "$c0" 10
    # (and Home back in full: the slow emulator shot it as light alone, run 947's 434 and 450)
    [ "$(t_count OsSettings "closed")" -gt "$c0" ] && { t_wait NeonHome "unveiled" "$u0" 20; return 0; }
  done
  echo "::warning::Settings never closed"
}
# Down a press at a time until the row $1 has the focus (at most $2 presses)
t_to_row() {
  local i
  for i in $(seq 1 "${2:-10}"); do
    adb logcat -d -s OsSettings:I | grep "in focus" | tail -n 1 | grep -q " $1\$" && return 0
    key DPAD_DOWN; sleep 2
  done
  adb logcat -d -s OsSettings:I | grep "in focus" | tail -n 1 | grep -q " $1\$" || echo "::warning::Settings never reached the row $1"
}
# OK on the row in focus, until Settings says it shows $1 ("page rest", "values rest:saver")
t_ok_until() {
  local p0 a
  p0=$(t_count OsSettings "$1")
  for a in 1 2; do
    key DPAD_CENTER
    t_wait OsSettings "$1" "$p0" 12 && return 0
  done
  echo "::warning::Settings never showed $1"
}

# (New Year's Eve has fireworks over the sea from dusk, which the emulator draws so slowly that its keys
# are lost (runs 1021, 1028, 1035): those two days are walked by their own hours in a plain November)
TIDE_CLOCK=clock
case "$(date -u +%m%d)" in 1231|0101) TIDE_CLOCK=now@330; t_home --es tide "$TIDE_CLOCK"; sleep 4 ;; esac
if [ "$T_HALF" = settings ]; then
  # (what the first half set up for Settings: the profile named, a second one)
  t_home --es os_profile_name Adrian; sleep 3
  t_home --es os_profiles two; sleep 3
  t_home --es bold on; sleep 3
fi

if [ "$T_HALF" = themes ]; then
# Right a press at a time until the picker says it tries $1
# ($3: another key than Right)
t_walk() {
  local i n
  for i in $(seq 1 "${2:-10}"); do
    adb logcat -d -s OsThemes:I | grep "trying" | tail -n 1 | grep -qw "trying $1" && return 0
    adb shell dumpsys window windows 2>/dev/null | grep -qE "Application Not Responding|isn't responding" && { sleep 4; continue; }
    n=$(t_count OsThemes "trying")
    key "${3:-DPAD_RIGHT}"
    for _ in $(seq 1 24); do [ "$(t_count OsThemes "trying")" -gt "$n" ] && break; sleep 0.5; done
  done
  adb logcat -d -s OsThemes:I | grep "trying" | tail -n 1 | grep -qw "trying $1" || echo "::warning::the theme picker never tried $1"
}
t_open_tab() {
  local w0 a
  for a in 1 2; do
    key BACK; sleep 4
    w0=$(t_count OsThemes "shown")
    t_home --es panel "themes:$1"
    t_wait OsThemes "shown" "$w0" 45 && break
    [ "$a" = 2 ] && echo "::warning::the picker never opened on its $1 tab"
  done
  sleep 6
}
# (in five pieces: t5 the guided start and the welcome, t1 the picker's tabs, t4 its Films and Looks, t2 the quiet clock, the wakes and accessibility, t3 looks of photos)
if piece t1; then
# ---- The theme picker: every tab, the card in focus tried on Home behind it ----
n0=$(t_count OsThemes "shown")
t_home --es panel themes
t_wait OsThemes "shown" "$n0" 30 || echo "::warning::the theme picker never said it stood"
sleep 3
shot themes
# A whole day over Deep Blue (Hold OK on its card, the one in use): the picker out of the way, the
# sea going through its hours with Home's clock. Eight times slower here than on the box, or the
# emulator's few frames would jump from night to night
adb shell settings put global animator_duration_scale 8; sleep 2
d0=$(t_count OsThemes "the day passes"); d1=$(t_count OsThemes "the day is back at now")
adb shell input keyevent --longpress DPAD_CENTER
if t_wait OsThemes "the day passes" "$d0" 25; then
  for i in 1 2 3 4; do sleep 3; SHOT_NOW=1 shot "themes-day-passes-$i"; done
  t_wait OsThemes "the day is back at now" "$d1" 60 || echo "::warning::the passing day never came back to now"
else
  echo "::warning::Hold OK on Deep Blue showed no day passing"
fi
adb shell settings put global animator_duration_scale 1; sleep 4
shot themes-day-back
t_walk deepblue:golden 8
sleep 6
shot themes-golden
t_walk deepblue:aurora 10
sleep 7
shot themes-aurora
# The SK3's own films (2026-12-24), each tried on Home behind the picker; then back left to the
# Northern Lights card, so the tabs after it stand as before
t_walk falls 4
sleep 9
shot themes-falls
t_walk synthwave 4
sleep 9
shot themes-synthwave
quick DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT
sleep 4
# Each tab in turn: Up to the tabs, Right opens the next, Down lands on its card in use, Right tries
# the next card; waited for by the picker's own word that it tried a card of that kind (round t1:
# a tab switch lost under the playing Old TV card left every shot after it one tab behind)
t_tab() {
  local n a
  n=$(t_count OsThemes "trying $3:")
  for a in 1 2; do
    key DPAD_UP DPAD_RIGHT
    sleep 4
    key DPAD_DOWN DPAD_RIGHT
    t_wait OsThemes "trying $3:" "$((n + 1))" 25 && break
    echo "::warning::the $1 tab tried no second card (try $a)"
    n=$(t_count OsThemes "trying $3:")
  done
  sleep "$2"
  shot "themes-$1"
}
t_tab glass 8 glass
t_tab icons 7 icons
t_tab motion 2 motion
t_tab clock 6 clock
t_tab screensaver 3 dream
# Play on a screensaver's card shows it full screen before it is chosen; any key ends it
w0=$(t_count OsThemes "watching screensaver")
adb shell input keyevent KEYCODE_MEDIA_PLAY
if t_wait OsThemes "watching screensaver" "$w0" 10; then
  sleep 8
  shot themes-screensaver-watch
  # (run 809's was black: the dream's first frame comes late on the slow emulator. A black 4K
  # picture packs into a few kilobytes, a screensaver's into megabytes: taken again while small)
  f="$OUT/$(printf "%02d" "$step")-themes-screensaver-watch.png"
  for _ in 1 2 3; do
    [ "$(stat -c %s "$f" 2>/dev/null || echo 0)" -gt 400000 ] && break
    sleep 6
    adb exec-out screencap -p > "$f"
  done
  key DPAD_LEFT
  # (until Home is in front again: on the slow emulator the screensaver took 45 s to let go of its
  # last frame, run 738, and every key and tab after it came a step too early)
  for _ in $(seq 1 45); do
    adb shell dumpsys activity activities 2>/dev/null | grep -m1 "ResumedActivity" | grep -q NeonHomeActivity && break
    sleep 2
  done
  sleep 5
else
  echo "::warning::Play never showed the screensaver full screen"
fi
# (back from the screensaver the picker's focus is not where the tab walk expects it: run 51079084501
# walked on to Sound, so the picker is closed and opened again on its Wake tab, as Look & feel opens
# it, the focus on the card in use; asked for while it still stood, it never turned, runs 759 and 764)
# (closed and asked for once more where the first Back was lost on a screen still held by the
# screensaver's last frame, run 773)
for a in 1 2; do
  key BACK; sleep 4
  w0=$(t_count OsThemes "shown")
  t_home --es panel themes:wake
  t_wait OsThemes "shown" "$w0" 45 && break
  [ "$a" = 2 ] && echo "::warning::the picker never opened on its Wake tab"
done
sleep 5
# The Old TV's card playing, then on to the still "Straight to Home" before the next tab (the slow
# emulator draws a playing sample frame by frame)
t_walk wake:crt 3
sleep 6
shot themes-wake-crt
# Play on its card plays the wake full screen over Home, the picker out of the way; any key ends it
p0=$(t_count OsThemes "playing wake crt")
adb shell input keyevent KEYCODE_MEDIA_PLAY
t_wait OsThemes "playing wake crt" "$p0" 15 || echo "::warning::Play never played the old TV wake full screen"
# (run 809 shot the picker still there 1.5 s in: the slow emulator's first frames of it come late)
sleep 3
shot themes-wake-played
# (left to end by itself: a key that ends it went on to move the picker's focus, run 51129730792)
sleep 8
shot themes-wake-played-back
t_walk wake:day 5
sleep 4
shot themes-wake-day
t_walk wake:off 3
sleep 2
t_tab sound 3 sound
t_tab youtube 3 youtube
quick DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT
sleep 5
shot themes-youtube-ambient
for kind in glass motion clock dream icons sound wake youtube; do
  adb logcat -d -s OsThemes:I | grep "trying $kind:" > /dev/null || echo "::warning::the picker's $kind tab never tried a card"
done
fi

# (Films and Looks on an emulator of their own: with the tabs before them they took an hour on a slow
# machine, runs 1021 and 1028, and its last shots were never taken)
if piece t4; then
[ "$PART" = t4 ] && step=319
# Films and Looks each opened on their own tab, as Look & feel's rows open them (the tab walk lost
# its way after YouTube in runs 806 and 809: 320 and 323 caught the YouTube tab, 322 the Screensaver tab)
t_open_tab films
n0=$(t_count OsThemes "trying films:")
quick DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT
t_wait OsThemes "trying films:" "$n0" 20 || echo "::warning::the Films tab never tried a card"
sleep 3
shot themes-films
quick DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT
sleep 5
shot themes-films-day
# The Looks tab: Right tries the next look on Home
t_open_tab looks
key DPAD_RIGHT
sleep 8
shot themes-looks
# That look beside the one worn (Hold OK): the water line in the middle, and moved to the left
n0=$(t_count OsThemes "beside ")
adb shell input keyevent --longpress DPAD_CENTER
t_wait OsThemes "beside " "$n0" 60 || echo "::warning::the look never stood beside the one worn"
# (said as the line sets off from the right, since run 1159: it has to come to the middle)
sleep 10
shot themes-look-beside
quick DPAD_LEFT DPAD_LEFT DPAD_LEFT
sleep 4
shot themes-look-beside-left
key BACK; sleep 4
# Day & night, the look that turns with the sun (in focus the sun crosses its arc)
t_walk look:daynight 4
sleep 8
shot themes-looks-daynight
# Looks of one's own: Mix me a look deals (OK), the card beside it is what it dealt; that card's own
# menu (Hold OK) keeps one half and deals the other, or names it (it goes on); then the kept look's menu
t_open_tab looks
# (left of the looks: the way to one made of a photo, what was dealt, and the card that deals)
key DPAD_LEFT; sleep 5
shot themes-look-photo-none
key DPAD_LEFT; sleep 5
key DPAD_LEFT; sleep 5
shot themes-look-mix
n0=$(t_count OsThemes "dealt ")
key DPAD_CENTER
t_wait OsThemes "dealt " "$n0" 12 || echo "::warning::OK on Mix me a look dealt nothing"
sleep 4
key DPAD_RIGHT; sleep 8
shot themes-look-dealt
adb shell input keyevent --longpress DPAD_CENTER; sleep 9
shot themes-look-dealt-menu
n0=$(t_count OsThemes "dealt again")
key DPAD_RIGHT DPAD_CENTER
t_wait OsThemes "dealt again" "$n0" 12 || echo "::warning::New colours dealt nothing"
sleep 8
shot themes-look-new-colours
key DPAD_RIGHT DPAD_CENTER; sleep 8
shot themes-look-name
n0=$(t_count OsThemes "chose mine:")
adb shell input keyevent ENTER; sleep 3
t_wait OsThemes "chose mine:" "$n0" 12 || echo "::warning::the mix was never kept and put on"
sleep 8
shot home-look-own
t_open_tab looks
shot themes-look-own
adb shell input keyevent --longpress DPAD_CENTER; sleep 9
shot themes-look-own-menu
key BACK; sleep 2
t_open_tab looks
t_walk look:neontokyo 6; key DPAD_CENTER; sleep 6
key BACK
sleep 4
# Opened on a tab of its own, as Settings' Look & feel rows open it (the CI's themes:wake)
n0=$(t_count OsThemes "shown")
t_home --es panel themes:wake
t_wait OsThemes "shown" "$n0" 30 || echo "::warning::the picker never stood when asked for its Wake tab"
sleep 5
shot themes-opened-on-wake
key BACK
sleep 4
adb logcat -d -s OsThemes:I ScreenStill:I > "$OUT/themes.txt" 2>&1
for kind in look films; do
  grep -q "trying $kind:" "$OUT/themes.txt" || echo "::warning::the picker's $kind tab never tried a card"
done
fi

# ---- Looks made of one's own photos: a few sent to the album as a phone sends them, then the Looks tab
# has a look of each light; one press puts it on, and the photo has its evening by the hour ----
# (on an emulator of its own since run 1021, where one that drew slowly never came this far in an hour)
if piece t3; then
[ "$PART" = t3 ] && step=383
t_photos() {
  local pd address port token f n
  python3 -c 'import PIL' 2> /dev/null || timeout 120 pip install -q --break-system-packages pillow || true
  pd=$(mktemp -d); timeout 200 python3 "$(dirname "$0")/album-photos.py" "$pd" 9 > "$OUT/themes-photos.txt" 2>&1
  n0=$(t_count AlbumPage "adding")
  adb shell am start -n "$PKG/com.lumera.app.album.AlbumActivity" > /dev/null 2>&1
  t_wait AlbumPage "adding" "$n0" 120 || true
  for _ in $(seq 1 30); do
    ui_dump /sdcard/ui.xml > /dev/null 2>&1
    address=$(adb shell cat /sdcard/ui.xml 2>/dev/null | grep -oE '[0-9.]+:80[89][0-9]/[A-Za-z0-9]+' | head -n 1)
    [ -n "$address" ] && break; sleep 2
  done
  [ -n "$address" ] || { echo "::warning::the album never showed its address, no looks of photos"; return 1; }
  port=$(echo "$address" | sed -E 's/.*:([0-9]+)\/.*/\1/'); token=${address##*/}
  adb forward tcp:18091 tcp:"$port" > /dev/null
  n=$(ls "$pd"/*.jpg | wc -l)
  for f in "$pd"/*.jpg; do n=$((n - 1)); curl -s -m 90 -H "Expect:" -H "Content-Type: application/octet-stream" -H "X-Name: $(basename "$f")" -H "X-Left: $n" --data-binary @"$f" "http://127.0.0.1:18091/$token/photo" >> "$OUT/themes-photos.txt"; echo >> "$OUT/themes-photos.txt"; done
  sleep 8; key BACK; sleep 3; key BACK; sleep 3
}
# The look of a photo left of the card in focus, once the picker says it is on Home behind
t_photo_look() {
  local n; n=$(t_count OsThemes "trying photo:")
  for _ in 1 2 3 4; do
    key DPAD_LEFT
    t_wait OsThemes "trying photo:" "$n" 15 && break
  done
  [ "$(t_count OsThemes "trying photo:")" -gt "$n" ] || echo "::warning::no look of a photo was tried: $1"
  # (the photo at 4K behind, read and drawn in software)
  sleep 14; shot "$1"
}
t_open_tab looks
shot themes-look-photo-none
if t_photos; then
  n0=$(t_count OsPhotoLooks "made ")
  t_open_tab looks
  for _ in $(seq 1 90); do [ "$(t_count OsPhotoLooks "made ")" -ge $((n0 + 3)) ] && break; sleep 1; done
  t_open_tab looks
  t_photo_look themes-look-photo-3
  t_photo_look themes-look-photo-2
  t_photo_look themes-look-photo-1
  adb shell input keyevent --longpress DPAD_CENTER; sleep 9
  shot themes-look-photo-menu
  # (another photo in its place, tried on Home at once)
  n0=$(t_count OsThemes "trying photo:"); key DPAD_CENTER
  t_wait OsThemes "trying photo:" "$n0" 30 || echo "::warning::another photo never came"
  sleep 14; shot themes-look-photo-another
  key BACK; sleep 4
  n0=$(t_count OsThemes "chose photo:"); n1=$(t_count LookSign "lit")
  # (its name lights once under Home's clock: held eight times as long, or the emulator never draws it)
  adb shell settings put global animator_duration_scale 8; sleep 2
  key DPAD_CENTER
  t_wait OsThemes "chose photo:" "$n0" 30 || echo "::warning::the look made of a photo was never put on"
  t_wait LookSign "lit" "$n1" 30 || echo "::warning::a look put on never signed itself"
  sleep 13; SHOT_NOW=1 shot home-look-signs
  # (on the real glass, or the panes over it are only painted and no weather comes on them)
  [ "$(t_count PlaneSurface "the photo is on the glass")" != 0 ] || echo "::warning::the photo never went on the glass"
  adb shell settings put global animator_duration_scale 1
  sleep 20
  shot home-photo-look
  # Its evening: midday, as the sun goes down, after dark, and late at night, on a day in May
  for at in 12@140 21.0@140 23.9@140; do
    t_home --es tide "$at"; sleep 12
    shot "home-photo-at-${at%%@*}"
  done
  t_home --es tide "$TIDE_CLOCK"; sleep 2
  # (two presses with time between: the emulator's glass is drawn again at a press alone, and the first
  # of them went before the weather was there, run 1155)
  t_home --es glassweather rain; sleep 8; key DPAD_RIGHT; sleep 20; key DPAD_LEFT; sleep 4; key DPAD_RIGHT; sleep 22
  shot home-photo-rain
  t_home --es glassweather off; key DPAD_LEFT; sleep 3
  # The quiet Home over it, in the look's own clock
  n0=$(t_count HomeAmbient "quiet"); t_home --es ambient now
  t_wait HomeAmbient "quiet" "$n0" 30 || true
  sleep 10; shot home-photo-quiet
  key BACK; sleep 3
  t_open_tab looks
  shot themes-look-photo-worn
  key BACK; sleep 4
  t_settings settings:look; sleep 5
  shot settings-look-photo
  key BACK; sleep 3
  # After sunset's own list: the looks of one's photos first in it
  t_home --es os_daynight on; sleep 6
  t_settings settings:daynight
  t_to_row look:night 6
  t_ok_until "values look:night"
  sleep 6; for _ in 1 2 3 4; do key DPAD_UP; sleep 1; done
  sleep 5; shot settings-daynight-photos
  # (the list, its page, Look & feel, the main list: all the way out, or the page asked for again never said it stood)
  for _ in 1 2 3 4; do key BACK; sleep 2; done
  # See the evening come: Home by day, then in its evening look, Settings back after it
  t_settings settings:daynight
  t_to_row look:see 8
  n0=$(t_count OsDayNight "shows the day"); n1=$(t_count OsDayNight "shows the evening")
  key DPAD_CENTER
  t_wait OsDayNight "shows the day" "$n0" 20 || echo "::warning::the day's look was never shown"
  t_wait OsDayNight "shows the evening" "$n1" 30 || echo "::warning::the evening's look was never shown"
  sleep 3; SHOT_NOW=1 shot home-evening-comes
  sleep 14; shot settings-evening-after
  key BACK; sleep 2; key BACK; sleep 2
  t_home --es os_daynight off; sleep 2
  # The welcome's look step, with a look of the person's own photo beside the three
  t_welcome_photo() { t_home --es welcome 3; sleep 8; key DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT; sleep 9; shot welcome-look-photo; t_home --es welcome off; sleep 3; }
  t_welcome_photo
  adb logcat -d -s OsPhotoLooks:I PhotoEvening:I PictureStill:I OsThemes:I PlaneSurface:I NeonGlass:I > "$OUT/photo-looks.txt" 2>&1
fi
fi

# ---- The guided start: a new profile made as Settings makes one, gone through as its person does,
# press by press, then the box's own first start and the page of all it can do ----
# (on an emulator of its own: nobody has to wait for it, and it makes a profile)
if piece t5; then
[ "$PART" = t5 ] && step=800
t_welcome() {
  local n0; n0=$(t_count OsWelcome "in focus $2")
  t_home --es welcome "$1"
  t_wait OsWelcome "in focus $2" "$n0" 20 || echo "::warning::the welcome's $2 step never had the focus"
}
# t_focus NAME BEFORE: the step NAME has the focus (again)
t_focus() { t_wait OsWelcome "in focus $1" "$2" 30 || echo "::warning::the guide's $1 step never had the focus"; }
g0=$(t_count OsWelcome "in focus person"); t_home --es guide new; t_focus person "$g0"; sleep 16
shot guide-hello
sleep 7; shot guide-hello-widgets
g0=$(t_count OsWelcome "in focus you"); key DPAD_CENTER; t_focus you "$g0"; sleep 3
t_home --es os_profile_name Sara; sleep 3
shot guide-you
g0=$(t_count OsWelcome "in focus look"); t_home --es welcome person:look; t_focus look "$g0"; sleep 7
shot guide-look
g0=$(t_count OsWelcome "in focus motion"); key DPAD_RIGHT; sleep 5; key DPAD_CENTER; t_focus motion "$g0"; sleep 4
shot guide-motion
key DPAD_RIGHT; sleep 4; shot guide-motion-playful
key DPAD_LEFT DPAD_LEFT; sleep 4; shot guide-motion-calm
g0=$(t_count OsWelcome "in focus rest"); key DPAD_RIGHT; sleep 2; key DPAD_CENTER; t_focus rest "$g0"; sleep 2
shot guide-rest
key DPAD_RIGHT; sleep 5; shot guide-rest-skyline
key DPAD_DOWN; sleep 5; shot guide-rest-album
g0=$(t_count OsWelcome "in focus apps"); key DPAD_LEFT; sleep 4; shot guide-rest-drive; key DPAD_CENTER; t_focus apps "$g0"; sleep 6
shot guide-apps
# (one taken away, another put there; the row on the TV makes room)
n0=$(t_count OsGuide "apps: "); key DPAD_RIGHT DPAD_RIGHT DPAD_CENTER; t_wait OsGuide "apps: " "$n0" 10 || fail "the guide never took an app off Home"
sleep 3; n0=$(t_count OsGuide "apps: "); key DPAD_DOWN DPAD_CENTER; t_wait OsGuide "apps: " "$n0" 10 || fail "the guide never changed the other app"
sleep 4; key DPAD_RIGHT; sleep 1; key DPAD_CENTER; sleep 4; shot guide-apps-chosen
g0=$(t_count OsWelcome "in focus widgets"); key DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN; sleep 2; key DPAD_CENTER; t_focus widgets "$g0"; sleep 4
shot guide-widgets
key DPAD_CENTER; sleep 4; shot guide-widgets-one
# (a day and a city ask which one: the first answer to one, the one under it to the other)
n0=$(t_count OsGuide "asks Countdown"); key DPAD_RIGHT DPAD_CENTER; t_wait OsGuide "asks Countdown" "$n0" 15 || fail "the guide never asked which day"
sleep 2; key DPAD_RIGHT; sleep 4; shot guide-widgets-day
# (a day of one's own: its page opens right here; left again, and the day above it taken)
n0=$(t_count OsGuide "a day of one's own"); key DPAD_DOWN DPAD_DOWN DPAD_RIGHT DPAD_CENTER
if t_wait OsGuide "a day of one's own" "$n0" 15; then sleep 7; shot guide-widgets-own-day; key BACK; sleep 5; shot guide-widgets-own-dials; key BACK; sleep 4; else fail "the guide never let one set up a day of one's own"; fi
key DPAD_UP; sleep 3; key DPAD_CENTER; sleep 3
n0=$(t_count OsGuide "asks City"); key DPAD_DOWN DPAD_CENTER; t_wait OsGuide "asks City" "$n0" 15 || fail "the guide never asked which city"
sleep 4; shot guide-widgets-city; key DPAD_CENTER; sleep 4; shot guide-widgets-three
g0=$(t_count OsWelcome "in focus voice"); key DPAD_DOWN; sleep 3; shot guide-widgets-on; key DPAD_CENTER; t_focus voice "$g0"; sleep 5
shot guide-voice
key DPAD_RIGHT; sleep 4; shot guide-voice-hana
n0=$(t_count OsGuide "answers: Bluey"); key DPAD_LEFT; sleep 1; key DPAD_CENTER; t_wait OsGuide "answers: Bluey" "$n0" 10 || fail "the guide never took Bluey"
sleep 2; SHOT_NOW=1 shot guide-voice-says-hello; sleep 6; shot guide-voice-onward
# (nothing is fetched here: Later, the one beside it)
g0=$(t_count OsWelcome "in focus tour"); key DPAD_RIGHT; sleep 1; key DPAD_CENTER; t_focus tour "$g0"; sleep 4
SHOT_NOW=1 shot guide-tour
n0=$(t_count OsGuide "shows Widgets"); t_wait OsGuide "shows Widgets" "$n0" 30 || echo "::warning::the tour of Home never came to the widgets"
sleep 2; SHOT_NOW=1 shot guide-tour-widgets
key DPAD_UP; sleep 4; shot guide-tour-settings
g0=$(t_count OsWelcome "in focus practice"); key DPAD_DOWN; sleep 2; key DPAD_CENTER; t_focus practice "$g0"; sleep 2
shot guide-practice
n0=$(t_count OsGuide "did Arrow"); key DPAD_RIGHT; t_wait OsGuide "did Arrow" "$n0" 6 || fail "the guide never heard Right"
sleep 1; SHOT_NOW=1 shot guide-practice-right; sleep 4
# (OK held and Down for real; the emulator's own Home key opens its own launcher, so Home's two come by hand)
n0=$(t_count OsGuide "did HoldOk"); adb shell input keyevent --longpress DPAD_CENTER; t_wait OsGuide "did HoldOk" "$n0" 6 || fail "the guide never heard OK held"
sleep 1; SHOT_NOW=1 shot guide-practice-held
sleep 3; n0=$(t_count OsGuide "did Down"); key DPAD_DOWN; t_wait OsGuide "did Down" "$n0" 6 || fail "the guide never heard Down"
sleep 1; SHOT_NOW=1 shot guide-practice-down
sleep 3; n0=$(t_count OsGuide "did HomeTwice"); t_home --es guide HomeTwice
t_wait OsGuide "did HomeTwice" "$n0" 10 || fail "the guide never heard Home twice"
sleep 1; SHOT_NOW=1 shot guide-practice-switcher
sleep 3; n0=$(t_count OsGuide "did HoldHome"); t_home --es guide HoldHome; t_wait OsGuide "did HoldHome" "$n0" 10 || fail "the guide never took a held Home"
sleep 1; SHOT_NOW=1 shot guide-practice-control
sleep 4; shot guide-practice-done
g0=$(t_count OsWelcome "in focus ready"); key DPAD_CENTER; t_focus ready "$g0"; sleep 4
shot guide-ready
key DPAD_RIGHT; sleep 1; g0=$(t_count OsWelcome "in focus more"); key DPAD_CENTER; t_focus more "$g0"; sleep 5
shot guide-more
key DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN; sleep 5; shot guide-more-phone
key DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN; sleep 6; shot guide-more-beside
key DPAD_DOWN DPAD_DOWN; sleep 5; shot guide-more-games
g0=$(t_count OsWelcome "in focus ready"); key BACK; t_focus ready "$g0"; sleep 2
u0=$(t_count NeonHome "unveiled"); d0=$(t_count OsWelcome "done"); key DPAD_CENTER; t_wait OsWelcome "done" "$d0" 20 || fail "the guide never let go of Home"
t_wait NeonHome "unveiled" "$u0" 20; sleep 20
shot guide-home
# (a new profile thought better of: Back on its first page, and who was there before is back)
g0=$(t_count OsWelcome "in focus person"); t_home --es guide new; t_focus person "$g0"; sleep 2
# (the plug pulled on its second page: it goes on there, and Home pressed in it doesn't end it; started
# as the box starts Home, since without the category it is only a preview, which begins no guide, run 1159)
g0=$(t_count OsWelcome "in focus you"); key DPAD_CENTER; t_focus you "$g0"; sleep 3
adb shell am force-stop "$PKG"; sleep 2; g0=$(t_count OsWelcome "in focus you")
n0=$(t_count OsWelcome "begins: Person, at .* again"); adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es guide resume > /dev/null 2>&1
t_wait OsWelcome "begins: Person, at .* again" "$n0" 30 || fail "a guide cut off didn't go on where it was"
t_focus you "$g0"; sleep 4; shot guide-resumed
n0=$(t_count OsWelcome "stays: not finished"); adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" > /dev/null 2>&1; t_wait OsWelcome "stays: not finished" "$n0" 15 || echo "::warning::Home in the unfinished guide was not heard"
sleep 4; shot guide-home-pressed
# (asked: go on, and the step is there again with its focus)
key DPAD_CENTER; sleep 3
g0=$(t_count OsWelcome "in focus person"); key BACK; t_focus person "$g0"; sleep 2
n0=$(t_count OsWelcome "never mind"); key BACK; t_wait OsWelcome "never mind" "$n0" 15 || fail "Back didn't take the new profile away again"
sleep 24; shot guide-never
t_settings settings:profiles; shot guide-settings-profiles; t_close
t_settings settings:general; t_to_row general:more; sleep 5; shot guide-settings-more; t_close
# (and with Reduce motion on: nothing moves, each choice still told apart)
t_home --es access still; sleep 2; t_welcome person:motion motion; sleep 14; shot guide-motion-still; t_home --es access off; sleep 2
adb logcat -d -s OsWelcome:I OsGuide:I HomeVeil:I NeonHome:I NeonGlass:I PlaneSurface:I > "$OUT/guide.txt" 2>&1
t_welcome 0 hello; sleep 4
shot welcome-hello
t_welcome 1 network; sleep 4
shot welcome-network
# (the phone as the remote: its code to scan, as the connect sheet's)
p0=$(t_count OsWelcome "phone code drawn")
t_welcome phone phone
t_wait OsWelcome "phone code drawn" "$p0" 15 || echo "::warning::the welcome's phone step drew no code"
sleep 3
shot welcome-phone
# (the name the first profile goes by, typed on the keys at the right; asked for by name: the
# numbers stay the steps they were before it came)
t_welcome you you; sleep 4
shot welcome-you
# (two letters more, each a new piece of the tube)
key DPAD_CENTER; sleep 1; key DPAD_DOWN DPAD_CENTER; sleep 3
shot welcome-you-typed
t_welcome 3 look; sleep 7
shot welcome-look
key DPAD_RIGHT DPAD_DOWN; sleep 7
shot welcome-look-yours
# (the cat of the room: its coat, its name)
t_welcome cat cat; sleep 5
shot welcome-cat
key DPAD_RIGHT DPAD_RIGHT; sleep 5
shot welcome-cat-ginger
t_home --es welcome off; sleep 3

fi

if piece t2; then
[ "$PART" = t2 ] && step=342
# ---- The weather outside on the glass: drops on the tile in focus, and frost ----
# (the tile's drops take 14 s to gather, the software renderer a while more to draw them)
# (a press first the emulator surely draws: the first after the start was lost, run 1067)
key DPAD_RIGHT; sleep 4; t_home --es glassweather rain; sleep 8; key DPAD_RIGHT; sleep 20; key DPAD_LEFT; sleep 4; key DPAD_RIGHT; sleep 22
shot home-rain
t_home --es glassweather snow; sleep 8; key DPAD_RIGHT; sleep 20; key DPAD_LEFT; sleep 4; key DPAD_RIGHT; sleep 22
shot home-frost
t_home --es glassweather off; key DPAD_LEFT DPAD_LEFT DPAD_LEFT; sleep 3
# ---- The quiet Home and its clock faces ----
q0=$(t_count HomeAmbient "quiet"); t_home --es ambient now
t_wait HomeAmbient "quiet" "$q0" 20 || echo "::warning::Home never went quiet"
sleep 10
shot home-quiet
for face in neon stacked centre dial flip; do
  seen=$(t_count QuietClock "face $face")
  t_home --es ambient now --es clock "$face"
  t_wait QuietClock "face $face" "$seen" 20 || echo "::warning::the quiet Home never showed the $face face"
  if [ "$face" = neon ]; then sleep 14; else sleep 4; fi
  shot "home-quiet-$face"
done
# A full hour: the fish gather into its figure (held there for the shot)
seen=$(t_count QuietClock "face classic")
t_home --es ambient now --es clock classic
t_wait QuietClock "face classic" "$seen" 20 || true
sleep 4
h0=$(t_count HourShow "gathers"); h1=$(t_count HourShow "stands")
t_home --es hourshow hold
t_wait HourShow "gathers" "$h0" 20 || echo "::warning::the full hour showed nothing"
sleep 1
shot home-quiet-hour-coming
t_wait HourShow "stands" "$h1" 40 || echo "::warning::the hour's figure never stood"
shot home-quiet-hour
sleep 12
# (and the school that comes after it, writing the days left to the day waited for on Home's board)
h0=$(t_count HourShow "gathers"); h1=$(t_count HourShow "stands")
t_home --es os_board family; sleep 6
t_home --es ambient now --es clock classic; sleep 6
t_home --es hourshow days
t_wait HourShow "stands" "$h1" 50 || echo "::warning::the days left were never written"
shot home-quiet-days
adb logcat -d -s HourShow:I > "$OUT/hourshow.txt" 2>&1
sleep 12
t_home --es os_board default; sleep 3
t_home --es ambient now --es clock chosen
sleep 3
key DPAD_DOWN
sleep 4

# ---- Waking: the neon sign and the rising tide, greeting the profile on Home by name ----
t_home --es os_profile_name Adrian
sleep 2
t_neon() {
  local n0 s0
  n0=$(t_count NeonStart "done held"); s0=$(t_count NeonHome "os intro: neon")
  t_home --es intro "neon@$1"
  t_wait NeonHome "os intro: neon" "$s0" 25
  # (3 s, not 6: round t4's slow emulator saw the log late and shot Home after the 11 s hold)
  sleep 2
  SHOT_NOW=1 shot "$2"
  t_wait NeonStart "done held" "$n0" 30
  sleep 2
}
t_neon 0.5 wake-intro
t_neon 1.5 wake-intro-title
t_tide() {
  local n0 d0
  n0=$(t_count NeonHome "os intro drawn"); d0=$(t_count NeonHome "os intro done")
  t_home --es intro "tide@$1"
  # (once it is drawn, and at once then: run 979's quicker emulator let every held moment go before its
  # picture, run 1189's slower one had Home on the screen still, five seconds after it had begun)
  t_wait NeonHome "os intro drawn" "$n0" 20
  sleep 2
  SHOT_NOW=1 shot "$2"
  t_wait NeonHome "os intro done" "$d0" 30
  sleep 2
}
t_tide 0.2 wake-tide-greeting
t_tide 0.5 wake-tide
# The old set warming up: the line of light, the picture opening out of it, then settled with the greeting
t_crt() {
  local n0 d0
  n0=$(t_count NeonHome "os intro drawn"); d0=$(t_count NeonHome "os intro done")
  t_home --es intro "crt@$1"
  t_wait NeonHome "os intro drawn" "$n0" 20 || echo "::warning::the old TV wake never played"
  # (the greeting's glow is slow to draw at 4K in software: run 51079084501 shot Home before it came)
  sleep "${3:-2}"
  SHOT_NOW=1 shot "$2"
  t_wait NeonHome "os intro done" "$d0" 30
  sleep 2
}
t_crt 0.12 wake-crt-line
t_crt 0.24 wake-crt-open
t_crt 0.55 wake-crt-greeting 3
# (the greeting gone, Home's clock and rows coming up under the set as it settles)
t_crt 0.9 wake-crt-home
adb logcat -d -s NeonHome:I | grep "os intro" > "$OUT/intro.txt" 2>&1
grep -q "ADRIAN" "$OUT/intro.txt" || echo "::warning::the wake never greeted Adrian by name"

# ---- Who's watching? as the box wakes: a second profile, the setting on, a wake played through ----
t_home --es os_board family; sleep 3
t_home --es os_profiles two
sleep 2
t_home --es os_ask_wake on
sleep 2
p0=$(t_count HomeProfiles "open")
d0=$(t_count NeonHome "os intro done")
t_home --es intro tide
t_wait NeonHome "os intro done" "$d0" 120 || echo "::warning::the wake played for Who's watching? never ended"
f0=$(t_count HomeProfiles "face in focus")
t_wait HomeProfiles "open" "$p0" 30 || fail "Who's watching? didn't come up as the box woke with two profiles"
# (the sheet fades in over the blurred Home: run 51129730792 shot the blur before it came; round
# t4's shot came before any face had the focus, so it waits for one, then for its lift)
t_wait HomeProfiles "face in focus" "$f0" 40 || echo "::warning::Who's watching? came up with no face in focus"
# (run 809's sheet said its face was lifted a few seconds before the shot, and the shot still had
# the frame before it: the 4K emulator draws the blurred sheet slowly)
sleep 12
shot wake-whos-watching
{ adb logcat -d -s HomeProfiles:I | tail -n 30; adb shell dumpsys window 2>/dev/null | grep -E "mCurrentFocus|mFocusedApp|mFocusedWindow"; } > "$OUT/whos-watching.txt" 2>&1
# (the next face: the light behind turns to that Home's)
key DPAD_RIGHT; sleep 8
shot wake-whos-watching-other
t_home --es os_board default; sleep 2
key BACK
sleep 3
t_home --es os_ask_wake off
sleep 2

# ---- Accessibility: how Home moves (a page of Settings), Reduce motion + Increase contrast, Bold text ----
t_access() { t_home --es access "$1"; sleep 2; }
t_access off
t_settings motion
shot motion-panel
# (a list of its values: the room's TV shows the one in focus)
t_to_row motion:lean 4
t_ok_until "values motion:lean"; sleep 5
key DPAD_DOWN; sleep 4
shot motion-lean
key BACK; sleep 3; t_to_row motion:icons 4; t_ok_until "values motion:icons"; sleep 5; shot motion-icons
key BACK; sleep 4
t_settings settings:access; sleep 6
shot settings-access-motion
t_to_row access:contrast; sleep 5; shot settings-access-contrast-off
a0=$(t_count OsAccess "reduce motion on, contrast on")
t_access both
t_wait OsAccess "reduce motion on, contrast on" "$a0" 15
sleep 6
shot motion-panel-access
t_to_row access:text; t_ok_until "values access:text"; sleep 3; key DPAD_DOWN DPAD_DOWN; sleep 5
shot settings-access-text
key BACK; sleep 3
# (round 61 shot it while Home was still blurred under the panel going; run 1178 again: its own unveiling
# counted, not the last one there was)
u0=$(t_count NeonHome "unveiled")
t_close
t_wait NeonHome "unveiled" "$u0" 30
for _ in $(seq 1 40); do [ "$(adb logcat -d -s NeonHome:I | grep -o "unveiled\|veiled" | tail -n 1)" = unveiled ] && break; sleep 0.5; done
sleep 12
shot home-contrast
t_access off; sleep 2
# Home in each of the SK3's own films, as Settings previews a style (the film needs a few seconds
# to show its first frame on the emulator's software decoder)
for film in falls sakuratree blocksunset synthwave; do
  t_home --es style "$film"
  sleep 11
  shot "home-film-$film"
done
t_home --es style deepblue; sleep 5
# (round t4's Home stood unchanged: the hook was sent and never taken, so it is sent again until
# the box says Bold text is on)
b0=$(t_count OsAccess "bold text on")
for b in 1 2 3; do
  t_home --es bold on
  t_wait OsAccess "bold text on" "$b0" 10 && break
done
[ "$(t_count OsAccess "bold text on")" -gt "$b0" ] || echo "::warning::Bold text never came on for Home's shot"
sleep 6
shot home-bold

fi
fi
if [ "$T_HALF" = settings ]; then
t_settings settings
shot settings-main-bold
t_close
t_home --es bold off
sleep 3
t_settings settings
shot settings-main
# Find a setting: the main list's first row, above where it opens
key DPAD_UP; sleep 3
shot settings-main-find
t_close
# ...and what it finds for "sleep" (the hook stands in for the keys), OK opening the page on the row
t_home --es os_find sleep; sleep 2
n0=$(t_count OsSettings "finding")
t_settings settings
t_wait OsSettings "finding" "$n0" 10 || echo "::warning::Find a setting showed nothing for sleep"
sleep 3
shot settings-find
n0=$(t_count OsSettings "found ")
key DPAD_CENTER
t_wait OsSettings "found " "$n0" 10 || echo "::warning::a row Find a setting found opened nothing"
sleep 5
shot settings-find-opened
t_close
# General, and its Screen saver & sleep page
t_settings settings:general
shot settings-general
t_to_row page:Rest 8
t_ok_until "page rest"
sleep 6
shot settings-rest
# The screen saver's start, as a list of values with the one chosen ticked; the next one chosen
t_to_row rest:saver 6
t_ok_until "values rest:saver"
sleep 6
shot settings-rest-values
r0=$(t_count OsRest "screensaver after")
# (Up: a new emulator's screensaver is Never, the list's last value, where Down stays: round t4's
# Undo then had nothing to put back)
key DPAD_UP
sleep 2
key DPAD_CENTER
t_wait OsRest "screensaver after" "$r0" 12 || echo "::warning::choosing a screensaver time wrote nothing"
sleep 6
shot settings-rest-chosen
{ adb logcat -d -s OsRest:I | tail -n 6; adb shell settings get system screen_off_timeout; adb shell settings get secure screensaver_enabled; } > "$OUT/rest-chosen.txt" 2>&1
t_close
# The main list then offers that change back for a while: Up onto Undo, OK puts it back
t_settings settings
t_up_to() {
  local i
  for i in $(seq 1 "${2:-3}"); do
    adb logcat -d -s OsSettings:I | grep "in focus" | tail -n 1 | grep -q " $1\$" && return 0
    key DPAD_UP; sleep 2
  done
  adb logcat -d -s OsSettings:I | grep "in focus" | tail -n 1 | grep -q " $1\$"
}
if t_up_to undo; then
  sleep 2
  shot settings-main-undo
  n0=$(t_count OsSettings "undid")
  key DPAD_CENTER
  t_wait OsSettings "undid" "$n0" 10 || echo "::warning::Undo put nothing back"
  # (shot while the undone row still says so: it goes six seconds after)
  sleep 2.5
  shot settings-main-undone
else
  echo "::warning::the main list had no Undo row in focus ($(adb logcat -d -s OsSettings:I | grep 'in focus' | tail -n 1))"
  shot settings-main-undo
fi
adb logcat -d -s OsRest:I | tail -n 3 >> "$OUT/rest-chosen.txt" 2>&1
t_close
# Profiles: each profile with its face, Add, how the box wakes, greeting by name
t_settings settings:profiles
shot settings-profiles
t_to_row profiles:wake 6
t_ok_until "values profiles:wake"
sleep 6
shot settings-profiles-wake
key BACK; sleep 4
# A profile's own page (round t1: a page of Settings in place of the chip editor): its rows, the
# picker's own cards as value lists, the name typed with the remote, then Back to Profiles
key DPAD_UP DPAD_UP DPAD_UP
sleep 2
t_ok_until "page profile"
sleep 6
shot settings-profile
t_to_row profile:glass 6
t_ok_until "values profile:glass"
sleep 6
shot settings-profile-glass
key BACK; sleep 4
t_to_row profile:motion 4
t_ok_until "values profile:motion"
sleep 6
shot settings-profile-motion
key BACK; sleep 4
key DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP
sleep 2
n0=$(t_count OsName "open")
key DPAD_CENTER
t_wait OsName "open" "$n0" 12 || echo "::warning::the name sheet never opened"
sleep 5
key DPAD_RIGHT DPAD_DOWN
sleep 3
shot settings-profile-name
key BACK; sleep 4
key BACK; sleep 5
shot settings-profile-back
t_close
# Look & feel: a row for each of the picker's tabs, by what is worn there now
t_settings settings:look
shot settings-look
# (the cat: its page, its coats as a list, the name sheet with the cat on the room's TV)
t_to_row page:Cat 16
t_ok_until "page cat"
sleep 5
shot settings-cat
t_to_row cat:coat 3
t_ok_until "values cat:coat"
sleep 3
key DPAD_DOWN DPAD_DOWN; sleep 5
shot settings-cat-coats
key DPAD_CENTER; sleep 5
t_up_to cat:name 3 || true
n0=$(t_count OsName "open")
key DPAD_CENTER
t_wait OsName "open" "$n0" 12 || echo "::warning::the cat's name sheet never opened"
sleep 4
quick DPAD_CENTER DPAD_RIGHT DPAD_CENTER DPAD_DOWN DPAD_CENTER; sleep 4
shot settings-cat-name
key BACK; sleep 3
t_close
t_settings settings:look
t_to_row look:wake 16
n0=$(t_count OsThemes "shown")
key DPAD_CENTER
t_wait OsThemes "shown" "$n0" 30 || echo "::warning::Look & feel's Wake row never opened the picker"
sleep 5
shot settings-look-wake-picker
key BACK; sleep 4
# Late at night: the calm tide, or straight to Home, from 10 at night to 6
t_to_row look:wakelate 18
t_ok_until "values look:wakelate"
sleep 4
shot settings-look-wakelate
key BACK; sleep 3
# (Settings closed first: asked for the page it already stood on, it had no new focus to tell of)
t_close
# An own look: what is worn kept under a name (the hook stands in for the name sheet), named by
# Look & feel's Look row and first among the picker's looks, then forgotten again
t_home --es os_my_look save:Evenings; sleep 3
t_settings settings:look
# (Look & feel opens on the row last left, Late at night: up to the Look row that names the look)
t_up_to look:themes 16 || echo "::warning::Look & feel never came up to its Look row"
sleep 2
shot settings-look-mine
t_close
n0=$(t_count OsThemes "shown")
t_home --es panel themes:looks
t_wait OsThemes "shown" "$n0" 30 || echo "::warning::the picker never stood on its Look tab"
sleep 6
shot themes-looks-mine
key BACK; sleep 4
t_home --es os_my_look forget; sleep 2
# Accessibility: Bold text and the text sizes
t_settings settings:access
t_to_row access:text 6
shot settings-access
t_ok_until "values access:text"
sleep 5
shot settings-access-text
key BACK; sleep 3
# Colour filters: the list, Down onto Green weak (seen, not chosen: the colours it draws apart)
t_to_row access:colour 3
t_ok_until "values access:colour"
sleep 3
key DPAD_DOWN; sleep 4
shot settings-access-colour
key BACK; sleep 3
t_close
t_settings settings:system
shot settings-system
t_close
adb logcat -d -s OsSettings:I OsRest:I OsProfiles:I OsCiHooks:I HomeProfiles:I | tail -n 120 > "$OUT/settings-t.txt" 2>&1

# ---- Day & night: put on, then the evening (the sea held at night stands in for sunset) ----
# (the sea held at day first: run after sunset, run 759, the night look went on with the switch itself)
t_home --es tide day; sleep 3
t_home --es os_daynight on; sleep 4
# (counted before the sea is held at night: Home puts the look for now on as it comes back up, so
# the night look was already on when this was counted after it, runs 729 and 738)
n0=$(t_count OsDayNight "put on the night look")
t_home --es tide night; sleep 3
t_home --es os_daynight follow
t_wait OsDayNight "put on the night look" "$n0" 15 || echo "::warning::Day & night never put on the night look"
sleep 12
shot home-daynight-night
# Its own page behind Look & feel: By day, After sunset
t_settings settings:daynight
t_to_row look:night 6
shot settings-look-daynight
t_ok_until "values look:night"
sleep 5
shot settings-look-daynight-night
key BACK; sleep 3
# When the evening look comes: by the sun, an hour after, or a fixed hour
t_to_row look:turn 3
t_ok_until "values look:turn"
sleep 4
shot settings-look-turn
key BACK; sleep 3
# Keep the day look tonight: the evening given back to the day look, then to the sun again
t_to_row look:tonight 3
n0=$(t_count OsDayNight "put on the day look")
key DPAD_CENTER
t_wait OsDayNight "put on the day look" "$n0" 15 || echo "::warning::keeping the day look tonight put nothing on"
sleep 6
shot settings-look-tonight
t_close
sleep 6
shot home-daynight-kept
t_settings settings:daynight
t_to_row look:tonight 6
key DPAD_CENTER; sleep 4
t_close
t_home --es tide "$TIDE_CLOCK"; sleep 2
t_home --es os_daynight follow; sleep 6
t_home --es os_daynight off; sleep 2
adb logcat -d -s OsDayNight:I > "$OUT/daynight.txt" 2>&1

# ---- The room on Settings' left: a row of each kind acted out, and a switch as it is pressed ----
# (each twice, a second or two apart: it plays)
t_room() { sleep 3; SHOT_NOW=1 shot "room-$1"; sleep 1; SHOT_NOW=1 shot "room-$1-later"; }
t_settings settings:access
t_to_row access:bold 4
t_room bold-off
n0=$(t_count OsAccess "bold text on")
key DPAD_CENTER; t_wait OsAccess "bold text on" "$n0" 10 || echo "::warning::the Bold text switch turned nothing on"
sleep 5; shot room-bold-on
key DPAD_CENTER; sleep 3
t_close
t_settings settings:video
t_to_row video:eq 8
t_room eq
t_close
t_settings settings:phone
t_to_row phone:sharenow 4
t_room share
t_to_row phone:watch 6
t_room watch
t_close
t_settings settings:rest
t_to_row rest:hour 6
t_room hour
t_to_row rest:sleep 4
t_room sleep
t_close
t_settings settings:system
t_to_row system:updates 5
t_room update
t_close
# ---- A word in passing, in the OS's one place for it ----
sleep 3
# (in the overlay service's own window, as on the box)
adb shell settings put secure enabled_accessibility_services "$PKG/com.lumera.app.overlay.NeonOverlayService"
# (the service is there when Android says so: asked before that the word went the plain way and none stood, run 991)
for _ in $(seq 1 40); do adb shell dumpsys accessibility 2>/dev/null | grep -A3 -i "bound services" | grep -q "Neon" && break; sleep 1; done
sleep 3
t_note() { local n0 a; n0=$(t_count OsNote "stands"); for a in 1 2; do t_home --es say "$1"; t_wait OsNote "stands" "$n0" 15 && break; done; [ "$(t_count OsNote "stands")" -gt "$n0" ] || echo "::warning::no note stood: $1"; sleep 2; SHOT_NOW=1 shot "$2"; }
t_note "'Do Not Disturb on'" note
sleep 8
sleep 6
t_note "'The kitchen lamp didn’t answer'" note-refused
adb shell settings delete secure enabled_accessibility_services > /dev/null 2>&1
fi
