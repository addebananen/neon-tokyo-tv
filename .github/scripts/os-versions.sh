#!/usr/bin/env bash
# The way back to an earlier version of Neon Tokyo OS, for real on Android 12 with the app in
# /system/priv-app as the module puts it: an update, back from Settings with the remote, forward
# again, an update that dies at every start (the box must come back by itself), and a version older
# than the module. The box's root is Magisk's; here a stand-in su talks to a root shell.
# Usage: os-versions.sh <folder with older.apk old.apk new.apk broken.apk> <module.zip> <out dir>
# (codes: older = N-20, old = N-10, new = N, broken = N+10; an emulator with -writable-system)
set -u
IN=$1; ZIP=$2; OUT=$3
PKG=com.neontokyo.os
OLDER=$(cat "$IN/older.code"); OLD=$(cat "$IN/old.code"); NEW=$(cat "$IN/new.code"); BAD=$(cat "$IN/broken.code")
mkdir -p "$OUT"; : > "$OUT/FAILURES.txt"
log="$OUT/versions.txt"; : > "$log"
say() { echo "$(date +%T) $*" | tee -a "$log"; }
fail() { echo "FAIL: $*" | tee -a "$OUT/FAILURES.txt"; }
sh_() { timeout "${T:-60}" adb shell "$@" 2>&1 | tr -d '\r'; }
code() { sh_ dumpsys package "$PKG" | sed -n 's/^ *versionCode=\([0-9]*\).*/\1/p' | head -n 1; }
V() { T=120 sh_ "sh /data/adb/neon-os/version.sh $*"; }
shot() { adb exec-out screencap -p > "$OUT/$1.png"; say "shot $1"; }
until_code() { local i; for i in $(seq 1 "$(($2 / 3))"); do [ "$(code)" = "$1" ] && return 0; sleep 3; done; return 1; }
count() { adb logcat -d -s "$1:I" 2>/dev/null | grep -c "$2" || true; }
until_log() { local i; for i in $(seq 1 "$4"); do [ "$(count "$1" "$2")" -gt "$3" ] && return 0; sleep 1; done; return 1; }

booted() {
  local until=$((SECONDS + $1))
  while [ $SECONDS -lt $until ]; do
    [ "$(timeout 10 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && return 0
    sleep 3
  done
  return 1
}
gone() { for _ in $(seq 1 40); do [ "$(adb get-state 2>/dev/null)" = device ] || return 0; sleep 1; done; return 1; }
rooted() { adb root > /dev/null 2>&1; sleep 3; timeout 60 adb wait-for-device; sh_ id | grep -q "uid=0"; }
reboot_and_wait() { timeout 30 adb reboot; gone; booted "$1" && rooted; }

booted 240 || { fail "the emulator never came up"; exit 1; }
rooted || { fail "no adb root"; exit 1; }
adb shell avbctl disable-verification >> "$log" 2>&1 || true
adb disable-verity >> "$log" 2>&1 || true
adb remount >> "$log" 2>&1 || true
reboot_and_wait 300 || { fail "no second boot"; exit 1; }
adb remount >> "$log" 2>&1
adb shell 'touch /system/.neon && rm /system/.neon' || { fail "/system can't be written"; exit 1; }

# The box as the module makes it, with the old version in it
tmp=$(mktemp -d)
unzip -q "$ZIP" 'system/etc/permissions/*' version.sh -d "$tmp" || { fail "the module lacks its version.sh or permission list"; exit 1; }
adb shell mkdir -p /system/priv-app/NeonTokyoOS /data/adb/neon-os
adb push "$IN/old.apk" /system/priv-app/NeonTokyoOS/NeonTokyoOS.apk >> "$log" 2>&1
for f in "$tmp"/system/etc/permissions/*.xml; do adb push "$f" /system/etc/permissions/ >> "$log" 2>&1; done
adb push "$tmp/version.sh" /data/adb/neon-os/version.sh >> "$log" 2>&1
# su for the app: its words go to a root shell listening here, which marks what came from stderr
cat > "$tmp/su" <<'SU'
#!/system/bin/sh
nc 127.0.0.1 4555 | while IFS= read -r l; do case "$l" in "@E "*) echo "${l#@E }" >&2 ;; *) echo "$l" ;; esac; done
SU
cat > "$tmp/rootd.sh" <<'SU'
{ sh 2>&1 1>&3 | while IFS= read -r l; do echo "@E $l"; done; } 3>&1
SU
# Magisk's installer: the module's app laid in the system, for the next start
cat > "$tmp/magisk" <<'SU'
#!/system/bin/sh
[ "$1" = --install-module ] || exit 1
unzip -p "$2" system/priv-app/NeonTokyoOS/NeonTokyoOS.apk > /system/priv-app/NeonTokyoOS/new && mv /system/priv-app/NeonTokyoOS/new /system/priv-app/NeonTokyoOS/NeonTokyoOS.apk && chmod 644 /system/priv-app/NeonTokyoOS/NeonTokyoOS.apk && echo "- Done"
SU
# (/system/bin, as Magisk's own: an app may not look inside /system/xbin; the image's su stays there)
adb push "$tmp/su" /system/bin/su >> "$log" 2>&1
adb push "$tmp/magisk" /system/bin/magisk >> "$log" 2>&1
adb push "$tmp/rootd.sh" /data/local/tmp/rootd.sh >> "$log" 2>&1
adb shell 'chmod 755 /system/priv-app/NeonTokyoOS /system/bin/su /system/bin/magisk; chmod 644 /system/priv-app/NeonTokyoOS/NeonTokyoOS.apk /system/etc/permissions/privapp-permissions-neontokyo-os.xml; restorecon -R /system/priv-app/NeonTokyoOS /system/etc/permissions; sync'
root_on() {
  adb shell setenforce 0
  adb shell 'setsid nc -s 127.0.0.1 -p 4555 -L sh /data/local/tmp/rootd.sh > /dev/null 2>&1 < /dev/null &'
  sleep 1
  # (asked as the app would: its own user, not root's)
  local ask; ask="/system/xbin/su $(sh_ stat -c %u "/data/user/0/$PKG") sh -c 'id; echo id | /system/bin/su' 2>&1"
  sh_ "$ask" | tail -n 1 | grep -q "uid=0" || fail "the stand-in su gives the app no root: $(sh_ "$ask" | tr '\n' ' ' | head -c 300)"
}
reboot_and_wait 420 || { fail "no boot with the app in the system"; exit 1; }
# (the system can be written again after a start, for the stand-in magisk)
adb remount >> "$log" 2>&1
root_on
# Neon Home answers the Home button, as the module's service.sh makes it at every start
stock=$(sh_ cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -n 1)
adb shell pm enable "$PKG/$PKG.NeonHome" >> "$log" 2>&1
case "${stock%%/*}" in ""|android|"$PKG") ;; *) adb shell pm disable-user --user 0 "${stock%%/*}" >> "$log" 2>&1 ;; esac
[ "$(code)" = "$OLD" ] || { fail "the system's app is $(code), not $OLD"; exit 1; }
say "on $OLD, from the system"

home() { adb shell cmd package set-home-activity "$PKG/$PKG.NeonHome" >> "$log" 2>&1; adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME > /dev/null 2>&1; }
adb shell settings put global window_animation_scale 0; adb shell settings put global transition_animation_scale 0
for p in WRITE_SECURE_SETTINGS; do adb shell pm grant "$PKG" android.permission.$p > /dev/null 2>&1; done
# (Android starts it by itself as the stock launcher goes; asked for on top, it opens the app switcher)
sleep 15; home; sleep 10
resolved=$(sh_ cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -n 1)
[ "${resolved%%/*}" = "$PKG" ] || { fail "Home is $resolved, not Neon Home"; exit 1; }
# Home's picture kept with the version: root given (the page asks), then Home left alone
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es panel "settings:versions" > /dev/null 2>&1; sleep 8
for _ in 1 2 3; do adb shell input keyevent BACK; sleep 2; done
until_log OsVersions "home's picture kept" 0 150 || { fail "Home's picture was not kept"; adb exec-out screencap -p > "$OUT/00-no-picture.png"; }
adb shell am start -n "$PKG/com.lumera.app.MainActivity" > /dev/null 2>&1; sleep 25
DB=/data/user/0/$PKG/databases/lumera_db
sh_ "ls $DB" | grep -q "lumera_db$" || { fail "the film app made no database"; exit 1; }
SQL() { sh_ "sqlite3 $DB \"$1\""; }
# Something watched, on the old version
adb shell am force-stop "$PKG"
SQL "INSERT INTO watch_history (id, title, position, duration, lastWatched, type, watched, scrobbled, profileId) VALUES ('tt-before', 'Tokyo Nights', 1200000, 5400000, 1767000000000, 'movie', 0, 0, 1)" | tee -a "$log"
[ "$(SQL "SELECT count(*) FROM watch_history WHERE id = 'tt-before'")" = 1 ] || fail "the test's film could not be written in the history"

# (as the app writes it down before an update)
P=/data/user/0/$PKG/shared_prefs/neon_os_versions.xml
sh_ "o=\$(stat -c %u:%g $P); sed -i 's#</map>#<long name=\"updating\" value=\"$OLD\" /></map>#' $P; chown \$o $P; restorecon $P; tail -c 120 $P" | tee -a "$log"

# 1. The update, as the app does it: this version kept, the update on trial
say "== 1. an update"
V leave >> "$log"; V trial >> "$log"
adb shell 'setsid sh /data/adb/neon-os/version.sh watch > /dev/null 2>&1 < /dev/null &'
adb install -r "$IN/new.apk" >> "$log" 2>&1
[ "$(code)" = "$NEW" ] || { fail "the update did not go on: $(tail -n 2 "$log")"; exit 1; }
V list | tee -a "$log" | grep -q "^kept|$OLD|" || fail "the version before the update was not kept"
V "schema $OLD" | head -c 300 | tee -a "$log" | grep -q '"version"' || fail "the APK has no db-schema.json"
# (the old version's database made one version older than it is, so the way back has to rewrite it)
has=$(V "schema $OLD" | grep -o '"version": *[0-9]*' | head -n 1 | grep -o '[0-9]*$')
sh_ "sed -i 's/\"version\": *$has/\"version\": $((has - 1))/' /data/adb/neon-os/versions/$OLD/schema.json"
SQL "INSERT INTO watch_history (id, title, position, duration, lastWatched, type, watched, scrobbled, profileId) VALUES ('tt-since', 'Since the update', 60000, 5400000, 1767100000000, 'movie', 0, 0, 1)" | tee -a "$log"

# 2. Back, with the remote: Settings › System › Earlier versions, OK, OK
say "== 2. back with the remote"
# (the emulator links Settings' shaders in software for longer than Android waits, run 928: its "isn't
# responding" stood over the list and took the keys; answered with Wait, as someone at the TV would)
calm() {
  local b
  for _ in 1 2 3 4 5 6; do
    adb shell dumpsys window windows 2>/dev/null | grep -q "Application Not Responding" || return 0
    adb shell uiautomator dump /sdcard/anr.xml > /dev/null 2>&1
    b=$(adb shell cat /sdcard/anr.xml 2>/dev/null | grep -o 'text="Wait"[^>]*bounds="[^"]*"' | grep -o '\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]' | head -n 1)
    [ -n "$b" ] && { set -- $(echo "$b" | sed 's/\]\[/ /; s/[][]//g; s/,/ /g'); adb shell input tap $((($1 + $3) / 2)) $((($2 + $4) / 2)); echo "answered Wait"; }
    sleep 6
  done
}
key() { calm; adb shell input keyevent "$1"; sleep "${2:-3}"; }
page() { # the page open with version $1 in focus
  local n; n=$(count OsSettings "in focus version:$1")
  adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es panel "settings:versions" > /dev/null 2>&1
  until_log OsSettings "in focus version:" "$n" 60 || true
  calm
  until_log OsVersions "list: " "${2:-0}" 40 || fail "the list of versions was never read"
  sleep 4; calm
  until_log OsSettings "in focus version:" "$n" 30 || true
}
adb logcat -c 2>/dev/null
# (Android brings Home back itself after the update; asked for within the second, it reads as Home pressed twice)
sleep 10; home; sleep 5
# (the overlay the box says things on, for the words as a version has been gone back to)
adb shell settings put secure enabled_accessibility_services "$PKG/com.lumera.app.overlay.NeonOverlayService"; adb shell settings put secure accessibility_enabled 1
sleep 10
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es panel settings > /dev/null 2>&1; sleep 6
shot 00-settings-after-an-update
for _ in 1 2; do adb shell input keyevent BACK; sleep 2; done
page "$OLD"
shot 01-earlier-versions
adb logcat -d -s OsVersions:* NeonRoot:* | tail -n 8 | tee -a "$log"
adb logcat -d -s OsSettings:I | grep -q "in focus version:$OLD" || fail "the version before isn't in focus on its page"
key DPAD_CENTER 4
shot 02-how-to-go-back
[ -n "$(sh_ ls "/data/user/0/$PKG/files/versions-home/$OLD.webp" | grep -v "No such")" ] || fail "the older version's picture is not there for the list"
n0=$(count OsVersions "back to")
key DPAD_CENTER 0.4
shot 03-going-back
until_log OsVersions "back to" "$n0" 15 || fail "OK on Go back did nothing"
t0=$SECONDS
until_code "$OLD" 180 || fail "the box never went back to $OLD: $(sh_ tail -n 4 /data/adb/neon-os/log | tr '\n' ' ')"
say "back on $(code) after $((SECONDS - t0)) s"
for _ in $(seq 1 45); do [ "$(count OsVersions "arrived: back")" -gt 0 ] && break; sleep 1; done
# (while what it says of it stands on the screen)
sleep 5
shot 04-back-on-the-old-one
adb logcat -d -s OsVersions:* | tail -n 8 | tee -a "$log"
adb logcat -d -s OsVersions:I | grep -q "hand-over: database $((has - 1))" || fail "the database was not handed over in the older form"
adb logcat -d -s OsVersions:I | grep -q "arrived: back $NEW -> $OLD" || fail "the old version did not say it is back"
# The film app opens it, and what was watched since the update is there
adb shell am start -n "$PKG/com.lumera.app.MainActivity" > /dev/null 2>&1; sleep 25
[ "$(SQL "SELECT count(*) FROM watch_history WHERE id IN ('tt-before', 'tt-since')")" = 2 ] || fail "the history did not come along: $(SQL "SELECT id FROM watch_history" | tr '\n' ' ')"
[ "$(SQL "PRAGMA user_version")" = "$has" ] || fail "the old version did not take the database up: $(SQL "PRAGMA user_version")"
adb logcat -d -b crash | grep -A 6 "Process: $PKG" | head -n 20 > "$OUT/crashes-back.txt"
[ -s "$OUT/crashes-back.txt" ] && fail "crashed after going back: $(tr '\n' ' ' < "$OUT/crashes-back.txt" | cut -c1-400)"

# 3. Forward again, the same way
say "== 3. forward again"
home; sleep 6
n1=$(count OsVersions "list: ")
page "$NEW" "$n1"
# (the published versions stand below the one in use, and the focus with them: up to the newer one)
at() { adb logcat -d -s OsSettings:I | grep -o "in focus version:[0-9]*" | tail -n 1 | cut -d: -f2; }
for _ in 1 2 3; do [ "$(at)" = "$NEW" ] && break; key DPAD_UP 2; done
[ "$(at)" = "$NEW" ] || fail "the newer version could not be reached in the list: focus on $(at)"
shot 05-the-newer-one-in-the-list
key DPAD_CENTER 4; key DPAD_CENTER 1
until_code "$NEW" 180 || fail "the box never went forward to $NEW: $(sh_ tail -n 4 /data/adb/neon-os/log | tr '\n' ' ')"
sleep 20
[ "$(SQL "SELECT count(*) FROM watch_history WHERE id IN ('tt-before', 'tt-since')")" = 2 ] || fail "the history was lost on the way forward"

# 4. An update that dies at every start
say "== 4. a broken update"
V leave >> "$log"; V trial >> "$log"
adb shell 'setsid sh /data/adb/neon-os/version.sh watch > /dev/null 2>&1 < /dev/null &'
sleep 2
adb logcat -c 2>/dev/null; adb logcat -b crash -c 2>/dev/null
adb install -r "$IN/broken.apk" >> "$log" 2>&1
[ "$(code)" = "$BAD" ] || fail "the broken version did not go on"
adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME > /dev/null 2>&1
t0=$SECONDS
if until_code "$NEW" 150; then say "back by itself after $((SECONDS - t0)) s"; else fail "a version that dies at every start was not left by itself: $(sh_ tail -n 4 /data/adb/neon-os/log | tr '\n' ' ')"; fi
for _ in $(seq 1 30); do [ "$(count OsVersions "arrived: auto")" -gt 0 ] && break; sleep 2; done
# (as it says so: round 63's critic saw a Home that said nothing. The words stand 7 s from when they
# are drawn, and a shot 8 s after the arrival came before them in run 961, after them in run 969)
until_log OsBanner "drawn Back on" 0 60 || fail "Home did not say that it went back by itself"
shot 06-back-by-itself
[ "$(count OsVersions "arrived: auto $BAD -> $NEW")" -gt 0 ] || fail "Home did not come back after the broken version"

# 5. Older than the module: its own module goes on, and the box starts again
say "== 5. older than the module"
mkdir -p "$tmp/m/system/priv-app/NeonTokyoOS"; cp "$IN/older.apk" "$tmp/m/system/priv-app/NeonTokyoOS/NeonTokyoOS.apk"
(cd "$tmp/m" && zip -q -0 -r "$tmp/m.zip" .)
adb push "$tmp/m.zip" /data/local/tmp/m.zip >> "$log" 2>&1
V "put $OLDER 0.2.0-nt.$((OLDER / 10)) /data/local/tmp/m.zip" | tee -a "$log"
adb shell "setsid sh /data/adb/neon-os/version.sh go $OLDER > /dev/null 2>&1 < /dev/null &"
if for _ in $(seq 1 60); do [ "$(adb get-state 2>/dev/null)" = device ] || break; sleep 2; done; [ "$(adb get-state 2>/dev/null)" != device ]; then
  booted 420 && rooted || fail "no boot after the older module"
else fail "the box did not start again for the older module: $(sh_ tail -n 4 /data/adb/neon-os/log | tr '\n' ' ')"; fi
[ "$(code)" = "$OLDER" ] || fail "after the restart the box is on $(code), not $OLDER"
home; sleep 30
shot 07-older-than-the-module
[ -n "$(sh_ pidof "$PKG")" ] || fail "the older version does not run after the restart"
sh_ cat /data/adb/neon-os/log > "$OUT/box-log.txt"; cat "$OUT/box-log.txt"
[ -s "$OUT/FAILURES.txt" ] && exit 1
echo "::notice::back, forward, away from a broken update and past the module: all as they should"
exit 0
