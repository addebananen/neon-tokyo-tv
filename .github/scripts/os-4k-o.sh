# Neon Tokyo OS 4K pass, part o: one's own pictures (com.lumera.app.album). The empty album with its
# code, pictures landing as a phone sends them, the page's three tabs, each of the views alone, a
# picture put on Home, the picker's cards, and the screensaver itself. Sourced by os-4k.sh after its
# setup (its helpers: shot, key, fail, wait_for). The pictures come from Pexels as it runs.
step=700
o_page() { adb shell am start -n "$PKG/com.lumera.app.album.AlbumActivity" "$@" > /dev/null 2>&1; }
o_count() { adb logcat -d -s "$1:I" 2>/dev/null | grep -c "$2" || true; }
# o_wait TAG PATTERN BEFORE SECONDS
o_wait() { local i; for i in $(seq 1 $(($4 * 2))); do [ "$(o_count "$1" "$2")" -gt "$3" ] && return 0; sleep 0.5; done; echo "::warning::never said: $2"; return 1; }
adb logcat -G 8M > /dev/null 2>&1

photos=$(mktemp -d)
python3 -c 'import PIL' 2> /dev/null || timeout 120 pip install -q --break-system-packages pillow || true
timeout 300 python3 "$(dirname "$0")/album-photos.py" "$photos" > "$OUT/album-photos.txt" 2>&1
echo "$(ls "$photos" | wc -l) pictures"
[ "$(ls "$photos" | wc -l)" -ge 12 ] || fail "the album's test pictures couldn't be fetched: $(tail -n 2 "$OUT/album-photos.txt" | tr '\n' ' ')"

adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" > /dev/null 2>&1
sleep 12

# ---- Nothing in it yet: the page opens on its code ----
# (Home's own first frame is still being made on a slow runner: in run 991 the page came after 100 s,
# and the walk had given up on it)
o_page --ei rest 3000
o_wait AlbumPage "adding" 0 200
address=""
for _ in $(seq 1 30); do
  ui_dump /sdcard/ui.xml > /dev/null 2>&1
  address=$(adb shell cat /sdcard/ui.xml 2>/dev/null | grep -oE '[0-9.]+:80[89][0-9]/[A-Za-z0-9]+' | head -n 1)
  [ -n "$address" ] && break; sleep 2
done
echo "address: ${address:-none}"
# (first now: the page is there once its address can be read, however slow the machine)
sleep 3
shot album-empty
if [ -z "$address" ]; then
  # (nothing after this could work: the log is kept and the machine is given back)
  fail "the album's page never showed its address"
  adb logcat -d -s Album:I AlbumPage:I AlbumUpload:W AndroidRuntime:E > "$OUT/album-log.txt" 2>&1
  return 0
fi
port=$(echo "$address" | sed -E 's/.*:([0-9]+)\/.*/\1/'); token=${address##*/}
adb forward tcp:18090 tcp:"${port:-8080}" > /dev/null
curl -s -m 20 "http://127.0.0.1:18090/$token" | grep -q "Your album" || fail "the phone's page wasn't served"
[ "$(curl -s -o /dev/null -w '%{http_code}' -m 10 "http://127.0.0.1:18090/wrong/photo" --data-binary x)" = 404 ] || fail "a picture without the code's address was let in"
o_send() { curl -s -m 90 -H "Expect:" -H "Content-Type: application/octet-stream" -H "X-Name: $(basename "$1")" -H "X-Left: $2" ${key7:+-H "X-Key: $key7"} --data-binary @"$1" "http://127.0.0.1:18090/$token/photo"; echo; }
n=0; all=$(ls "$photos" | wc -l)
for f in "$photos"/*.jpg; do
  n=$((n + 1)); key7=""; [ "$n" = 7 ] && key7=walk-7; o_send "$f" $((all - n)) >> "$OUT/album-sent.txt"
  if [ "$n" = 1 ] && ! grep -q '"ok":true' "$OUT/album-sent.txt"; then
    # (without pictures the rest would be an hour of empty pages)
    fail "the box didn't take the first picture: $(cat "$OUT/album-sent.txt")"
    adb logcat -d -s Album:I AlbumPage:I AlbumUpload:W AndroidRuntime:E > "$OUT/album-log.txt" 2>&1
    return 0
  fi
  if [ "$n" = 6 ]; then
    # (as the page does it: a small copy first, so the print lies there before the picture is in)
    next=$(ls "$photos"/*.jpg | sed -n 7p)
    python3 -c 'import sys; from PIL import Image, ImageOps; im = ImageOps.exif_transpose(Image.open(sys.argv[1])); im.thumbnail((420, 420)); im.convert("RGB").save(sys.argv[2], quality=80)' "$next" "$photos/small.tmp.jpeg" || true
    curl -s -m 30 -H "Expect:" -H "X-Key: walk-7" --data-binary @"$photos/small.tmp.jpeg" "http://127.0.0.1:18090/$token/small" | grep -q '"ok"' || fail "the small copy wasn't taken"
    rm -f "$photos/small.tmp.jpeg"
    sleep 3; shot album-landing
  fi
done
grep -c '"ok":true' "$OUT/album-sent.txt" | grep -qx "$all" || fail "not every picture was taken: $(grep -v '"ok":true' "$OUT/album-sent.txt" | head -n 2 | tr '\n' ' ')"
# (the same one again isn't kept twice, and what is no picture is refused)
o_send "$(ls "$photos"/*.jpg | head -n 1)" 0 | grep -q twice || fail "the same picture was kept twice"
echo "not a picture" > "$photos/no.txt"; o_send "$photos/no.txt" 0 | grep -q "can't read" || fail "a text file was taken for a picture"
# (a few words of one's own on four of them, as the phone's page sends them: they stand on their white edge by hand)
o_id() { sed -n "$(ls "$photos"/*.jpg | grep -n -- "-$1" | cut -d: -f1)p" "$OUT/album-sent.txt" | sed -nE 's/.*"id":"([^"]+)".*/\1/p'; }
o_words() { curl -s -m 30 -H "Expect:" -H "Content-Type: text/plain; charset=utf-8" -H "X-Photo: $(o_id "$1")" --data-binary "$2" "http://127.0.0.1:18090/$token/words" | grep -q '"ok"' || fail "the box didn't take the words for $1"; }
o_words 20880448 "Our second summer"
o_words 7328327 "Elias turns two"
o_words 11665168 "Nora, three months, at Långnäs"
o_words 5276057 "Dad, me and the sea"
sleep 4
shot album-landed
# The very bytes the phone sent, on the box
first=$(ls "$photos"/*.jpg | head -n 1)
adb shell run-as "$PKG" ls files/album 2>/dev/null | grep -q "$(md5sum "$first" | cut -c1-32)" && echo "kept byte for byte" || echo "::warning::the box's own file couldn't be compared"

# ---- The page: how it is shown ----
key DPAD_CENTER
sleep 25
shot album-view-mix
# (the mix by itself: what its view is of is told under the clock, and two minutes later it is of something else)
key MEDIA_PLAY_PAUSE
sleep 8
shot album-mix
sleep 125
shot album-mix-next
key BACK
sleep 3
for v in full day mosaic gallery prints sheet rivers lanterns; do
  p0=$(o_count Album "now $v")
  key DPAD_RIGHT
  o_wait Album "now $v" "$p0" 30
  sleep 14
  shot "album-view-$v"
  key MEDIA_PLAY_PAUSE
  # (the contact sheet as it lies, before the pencil has been round one and it comes up)
  # (and not in the middle of the page's own way out)
  [ "$v" = sheet ] && sleep 2 && shot album-sheet-whole
  # (not in the page: left alone so long it goes by itself)
  [ "$v" = prints ] && sleep 40
  sleep 6
  shot "album-$v"
  if [ "$v" = full ]; then
    # (on until somebody stands whole beside their own close part: every other upright one with the pixels for it)
    for _ in $(seq 1 26); do
      [ "$(o_count Album "whole beside its own")" -gt 0 ] && break
      key DPAD_RIGHT; sleep 4
    done
    if [ "$(o_count Album "whole beside its own")" -gt 0 ]; then sleep 3; shot album-full-near; else fail "no picture stood beside its own close part"; fi
  fi
  if [ "$v" = mosaic ] || [ "$v" = prints ]; then
    # (on to another, and back to what there was)
    key DPAD_RIGHT; sleep 5; key DPAD_LEFT; sleep 4
    shot "album-$v-back"
  fi
  key BACK
  sleep 3
done
key DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_LEFT
s0=$(o_count AlbumPage "screensaver mosaic")
key DPAD_CENTER
o_wait AlbumPage "screensaver mosaic" "$s0" 15 || fail "OK on a view didn't make it the screensaver"
sleep 14
shot album-view-chosen
# Left alone the view takes the whole screen, and the first press gives the page back
r0=$(o_count AlbumPage "resting")
o_page --es tab view --ei rest 12
o_wait AlbumPage "resting" "$r0" 60 || fail "left alone, the view never took the screen"
sleep 4
shot album-resting
r0=$(o_count AlbumPage "shelf")
key DPAD_LEFT
o_wait AlbumPage "shelf" "$r0" 10 || fail "a press didn't bring the page back"

# Watched: Play/Pause holds it still, and OK held takes the picture in front to what can be done with it
key MEDIA_PLAY_PAUSE
sleep 8
key MEDIA_PLAY_PAUSE
SHOT_NOW=1 shot album-held
sleep 3
adb shell input keyevent --longpress KEYCODE_DPAD_CENTER
o_wait AlbumPage "this one" 0 10 || fail "OK held while watching didn't take the picture in front"
sleep 8
shot album-this-one

# ---- Its pictures ----
o_page --es tab photos --ei rest 3000
sleep 16
shot album-pictures
quick DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_DOWN
sleep 12
shot album-pictures-second-row
quick DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_UP
sleep 12
shot album-pictures-further
# OK held: the picture by itself, and the one beside it
adb shell input keyevent --longpress KEYCODE_DPAD_CENTER
o_wait AlbumPage "looking at one" 0 10 || fail "OK held on a picture didn't show it by itself"
sleep 2
key DPAD_RIGHT
SHOT_NOW=1 shot album-look
sleep 1
key BACK
sleep 4
key DPAD_CENTER
sleep 3
shot album-picture-asked
p0=$(o_count AlbumPage "placing")
key DPAD_CENTER
o_wait AlbumPage "placing" "$p0" 10 || fail "Put on Home didn't show it behind Home"
sleep 6
shot album-placing
key DPAD_LEFT DPAD_LEFT DPAD_LEFT DPAD_DOWN DPAD_DOWN
adb shell input keyevent --longpress KEYCODE_DPAD_CENTER
sleep 5
shot album-placing-moved
w0=$(o_count Album "on Home:")
key DPAD_CENTER
o_wait Album "on Home:" "$w0" 60 || fail "the picture was never put on Home"
sleep 3
shot album-picture-worn
key DPAD_CENTER DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_CENTER
sleep 4
shot album-picture-out
key DPAD_CENTER
sleep 6
shot album-picture-back
o_page --es tab details
sleep 10
# (every day's own first, then what the mix goes through, how many at once, the frames, the pace)
key DPAD_RIGHT DPAD_CENTER
sleep 5
shot album-details-mix
key DPAD_CENTER DPAD_CENTER DPAD_RIGHT DPAD_CENTER
sleep 14
shot album-details-many
key DPAD_RIGHT DPAD_CENTER DPAD_CENTER
sleep 12
shot album-details-frames
key DPAD_RIGHT DPAD_CENTER
sleep 4
shot album-details
key BACK
sleep 14
shot home-own-photo
# (who's watching stands in the light of that picture)
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es panel profiles > /dev/null 2>&1
sleep 12
shot home-own-photo-who
key BACK
sleep 4
adb logcat -d -s PictureStill:I Album:I AlbumPage:I > "$OUT/album-log.txt" 2>&1

# Written on with the remote
o_page --es tab photos --es photo small
sleep 12
key DPAD_CENTER
sleep 2
key DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_LEFT DPAD_CENTER
o_wait OsName "open Write on it" 0 15 || fail "Write on it didn't open"
sleep 3
adb shell input text "sigrid on the step"
sleep 3
shot album-write
w0=$(o_count Album "words on")
adb shell input keyevent 66
o_wait Album "words on" "$w0" 10 || { fail "what was written was not kept"; key BACK; }
sleep 2
shot album-written

# One too small for the screen behind Home, at its real size
o_page --es tab photos --es photo small
sleep 12
key DPAD_CENTER
sleep 1
key DPAD_CENTER
sleep 6
shot album-placing-small
w0=$(o_count Album "on Home:")
key DPAD_CENTER
o_wait Album "on Home:" "$w0" 60 || true
key BACK
sleep 20
shot home-own-photo-small

# Two upright ones side by side over all of Home, the one chosen from this week two years ago
o_page --es tab photos --es photo pair
sleep 12
key DPAD_CENTER
sleep 2
key DPAD_RIGHT DPAD_CENTER
sleep 6
[ "$(o_count AlbumPage "side by side")" -gt 0 ] || fail "no two pictures could stand side by side on Home"
sleep 4
shot album-placing-pair
w0=$(o_count Album "on Home:")
key DPAD_CENTER
o_wait Album "on Home:" "$w0" 60 || true
key BACK
sleep 20
shot home-own-photo-pair

# The whole box dressed in one of them
o_page --es tab photos --es photo whole
sleep 12
key DPAD_CENTER
sleep 2
key DPAD_RIGHT
sleep 4
shot album-look-asked
l0=$(o_count AlbumPage "look made")
key DPAD_CENTER
o_wait AlbumPage "look made" "$l0" 60 || fail "no look was made of a picture"
key BACK
sleep 20
shot home-photo-look

# ---- The picker's own cards ----
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es panel themes:wallpaper > /dev/null 2>&1
sleep 14
shot themes-your-photo
key BACK
sleep 3
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es panel themes:screensaver > /dev/null 2>&1
sleep 14
shot themes-your-album
# (the large picture beside the card goes through the views)
sleep 4
shot themes-your-album-next
key BACK
sleep 3

# ---- The screensaver, and the arrows on it ----
adb shell am start -n "$PKG/com.lumera.app.dream.NeonDreamPreviewActivity" --es dream album > /dev/null 2>&1
sleep 25
shot album-saver
key DPAD_UP
SHOT_NOW=1 shot album-saver-view
sleep 15
shot album-saver-other
key DPAD_CENTER
sleep 6

# One the phone has sent, put on Home from the phone: also a moment after its page on the box was closed
o_page --ez add true
address2=""
for _ in $(seq 1 30); do
  ui_dump /sdcard/ui.xml > /dev/null 2>&1
  address2=$(adb shell cat /sdcard/ui.xml 2>/dev/null | grep -oE '[0-9.]+:80[89][0-9]/[A-Za-z0-9]+' | head -n 1)
  [ -n "$address2" ] && break; sleep 2
done
port=$(echo "$address2" | sed -E 's/.*:([0-9]+)\/.*/\1/'); token=${address2##*/}
adb forward tcp:18090 tcp:"${port:-8080}" > /dev/null
id=$(o_send "$first" 0 | sed -nE 's/.*"id":"([^"]+)".*/\1/p')
o_home() { curl -s -m 100 -X POST -H "Content-Length: 0" -H "X-Photo: $1" "http://127.0.0.1:18090/$token/home"; }
o_home "$id" | grep -q '"ok"' || fail "a picture couldn't be put on Home from the phone"
sleep 2
shot album-home-from-phone
key DPAD_CENTER
sleep 6
o_home "$id" | grep -q '"ok"' || fail "the phone was no longer answered once the page on the box was closed"
[ "$(curl -s -o /dev/null -w '%{http_code}' -m 20 -X POST -H "Content-Length: 0" -H "X-Photo: nobody" "http://127.0.0.1:18090/$token/home")" = 404 ] || fail "a picture that isn't there was put on Home"
adb logcat -d -s Album:I PlaneSurface:I NeonGlass:I AlbumPage:I AlbumUpload:W AndroidRuntime:E > "$OUT/album-log.txt" 2>&1
grep -q "FATAL" "$OUT/album-log.txt" && fail "the album crashed: $(grep -A3 FATAL "$OUT/album-log.txt" | head -n 4 | tr '\n' ' ')"
adb forward --remove tcp:18090 > /dev/null 2>&1
rm -rf "$photos"
