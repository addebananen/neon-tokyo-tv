#!/usr/bin/env bash
# Tests the box's way back to an earlier version (version.sh, with service.sh's guard and Magisk's
# Action button) on the same scratch box as run.sh: an update kept, one that crashes, going back and
# forward, a version older than the module, and what can't be done.
. "$(cd "$(dirname "$0")" && pwd)/lib.sh"

# ---- earlier versions (version.sh): fake versions of the app, each a zip that says its code, and a
# database that is only SQLite's header with its version in it
apk() { # <file> <code> [schema version]
  local d; d=$(mktemp -d); mkdir -p "$d/assets"
  printf '%s' "$2" > "$d/v"; printf '{"database":{"version":%s}}' "${3:-46}" > "$d/assets/db-schema.json"
  rm -f "$1"; (cd "$d" && zip -q -r "$1" .); rm -rf "$d"
}
db() { # <file> <version> <word>
  python3 -c "import sys,struct; b=bytearray(200); b[60:64]=struct.pack('>I',int(sys.argv[2])); b[150:150+len(sys.argv[3])]=sys.argv[3].encode(); open(sys.argv[1],'wb').write(b)" "$@"
}
V() { PATH="$ROOT/bin:$PATH" timeout 60 sh "$ROOT/data/adb/neon-os/version.sh" "$@" > "$ROOT/out-version.txt" 2>&1; }
versions() { # a box on 9130 that was updated from 9100, whose module is 9000
  fresh "$1"
  # (a wait is short, not nothing: the button waits for a change made beside it)
  printf '#!/bin/sh\nexec /bin/sleep 0.03\n' > "$ROOT/bin/sleep"
  S="$ROOT/data/adb/neon-os"; D="$ROOT/data/user/0/com.neontokyo.os"
  mkdir -p "$D/databases" "$D/shared_prefs"
  echo "<map>old look</map>" > "$D/shared_prefs/neon_home.xml"
  echo 9000 > "$ROOT/ver-system"
  echo 9100 > "$ROOT/ver"; apk "$ROOT/app.apk" 9100 45; db "$D/databases/lumera_db" 45 then
  mkdir -p "$D/files/leaving"; db "$D/files/leaving/lumera_db" 45 then
  V leave; V trial
  echo 9130 > "$ROOT/ver"; apk "$ROOT/app.apk" 9130 46; db "$D/databases/lumera_db" 46 now
  echo "<map>new look</map>" > "$D/shared_prefs/neon_home.xml"
  : > "$ROOT/calls"
}

echo "== 9. an update: the version before it is kept with its data"
versions kept
expect "the app kept" [ -s "$S/versions/9100/app.apk" ]
expect "its name written down" has "$S/versions/9100/meta" "name=0.2.0-nt.910"
expect "its database's form kept" has "$S/versions/9100/schema.json" '"version":45'
expect "the database as it was kept" has "$S/versions/9100/lumera_db" "then"
expect "the settings as they were kept" has "$S/versions/9100/prefs/neon_home.xml" "old look"
V keep; V list
expect "the list says what is on the box, and the module's version" has "$ROOT/out-version.txt" "now|9130|0.2.0-nt.913|9000"
expect "and what is kept" bash -c "grep -qE '^kept\|9100\|0.2.0-nt.910\|[0-9]+\|1\|0' '$ROOT/out-version.txt'"

mkdir -p "$ROOT/hand"
V prefs 9100 "$ROOT/hand/prefs"
expect "the settings from then laid out for the app" has "$ROOT/hand/prefs/neon_home.xml" "old look"

echo "== 9b. the update holds: ten minutes, no crashes, no longer on trial"
versions holds
V watch
expect "the trial is over" [ ! -f "$S/trial" ]
expect "still on it" [ "$(cat "$ROOT/ver")" = 9130 ]

echo "== 9c. the update crashes over and over: the box goes back by itself, its data with it"
versions crashes
# (three crashes that come after the watch began: the first look at the log finds none)
cat > "$ROOT/bin/logcat" <<'STUB'
#!/usr/bin/env bash
[ "$(cat "$ROOT/ver")" = 9130 ] || exit 0
n=$(( $(cat "$ROOT/looks" 2>/dev/null || echo 0) + 1 )); echo "$n" > "$ROOT/looks"
[ "$n" -gt 2 ] && printf 'Process: com.neontokyo.os, PID: 1\nProcess: com.neontokyo.os, PID: 2\nProcess: com.neontokyo.os, PID: 3\n'
exit 0
STUB
V watch
expect "back on the version before" [ "$(cat "$ROOT/ver")" = 9100 ]
expect "its own database laid ready (the new one is a newer kind)" has "$D/files/handover/lumera_db" "then"
expect "marked for that version alone" [ "$(cat "$D/files/handover/for" 2>/dev/null)" = 9100 ]
expect "the app is told why" [ "$(cat "$D/files/version-note")" = "auto 9130 9100" ]
expect "Home brought up" has "$ROOT/calls" "am start -a android.intent.action.MAIN -c android.intent.category.HOME"
expect "not on trial again (no going to and fro)" [ ! -f "$S/trial" ]

echo "== 9d. the same, found by the boot guard after a restart"
versions bootcrash
echo 1 > "$S/boots"
printf 'Process: com.neontokyo.os, PID: 1\nProcess: com.neontokyo.os, PID: 2\nProcess: com.neontokyo.os, PID: 3\n' > "$ROOT/crashes"
run service.sh
expect "back on the version before" [ "$(cat "$ROOT/ver")" = 9100 ]
expect "Home not handed to the firmware's launcher" bash -c "! grep -q 'pm disable com.neontokyo.os' '$ROOT/calls'"
expect "the boot counted as good" [ "$(cat "$S/boots")" = 0 ]

echo "== 9d2. a crashed version stands dead behind Android's question: it is started again at once"
versions dead
/bin/sleep 60 & alive=$!
/bin/sleep 60 & dead=$!
printf '  *APP* UID 10085 ProcessRecord{1a2b3c %s:com.neontokyo.os:side/u0a85}\n    pid=%s\n  *APP* UID 10085 ProcessRecord{4d5e6f %s:com.neontokyo.os/u0a85}\n     mCrashing=true [com.android.server.am.AppErrorDialog@1]\n' "$alive" "$alive" "$dead" > "$ROOT/processes"
V nudge
/bin/sleep 0.2
expect "the dead one ended" bash -c "! kill -0 $dead 2>/dev/null"
expect "the other left alone" kill -0 "$alive"
kill "$alive" 2>/dev/null
expect "Home asked for again" has "$ROOT/calls" "am start -a android.intent.action.MAIN -c android.intent.category.HOME"
echo "  mResumedActivity: ActivityRecord{1 u0 com.neontokyo.os/.NeonHome t1}" > "$ROOT/top"; : > "$ROOT/calls"
V go 9100
expect "Home not asked for when Android has brought it back (twice opens the app switcher)" bash -c "! grep -q '^am start' '$ROOT/calls'"

echo "== 9e. the owner goes back, and forward again"
versions back
rm -f "$S/trial"; V leave
V go 9100
expect "on the earlier version" [ "$(cat "$ROOT/ver")" = 9100 ]
expect "the app is told" [ "$(cat "$D/files/version-note")" = "back 9130 9100" ]
expect "no restart of the box" bash -c "! grep -q '^svc power reboot' '$ROOT/calls'"
expect "the one left is kept, to go forward again" [ -s "$S/versions/9130/app.apk" ]
V previous
expect "Magisk's Action button: forward again" [ "$(cat "$ROOT/ver")" = 9130 ]
expect "the database not swapped on the way forward (the app takes it up itself)" [ ! -f "$D/files/handover/lumera_db" ]
run action.sh
expect "and pressed once more: back" [ "$(cat "$ROOT/ver")" = 9100 ]

echo "== 9e2. a way back that doesn't hold: all as it was when it was left"
versions unheld
rm -f "$S/trial"; mkdir -p "$D/files/leaving"; db "$D/files/leaving/lumera_db" 46 mine
V leave
echo 9100 > "$ROOT/ver"; echo "9130 9100 1" > "$S/trial"
echo "<map>old look</map>" > "$D/shared_prefs/neon_home.xml"; db "$D/databases/lumera_db" 45 older
V undo
expect "on the newer one again" [ "$(cat "$ROOT/ver")" = 9130 ]
expect "its database, though the box's is the older kind" has "$D/files/handover/lumera_db" "mine"
expect "its settings" has "$D/files/handover/prefs/neon_home.xml" "new look"

echo "== 9e3. Magisk's button after an update that was turned down, and with nothing written down"
versions turned
V trial; V stayed; rm -f "$S/last"
run action.sh
expect "the version used most recently" [ "$(cat "$ROOT/ver")" = 9100 ]
expect "the newer database put aside, not thrown away" [ -f "$D/files/handover/aside" ]

echo "== 9e4. a version put on long after the boot is not the boot guard's"
versions later
rm -f "$S/trial"; echo 1 > "$S/boots"
cat > "$ROOT/bin/logcat" <<'STUB'
#!/usr/bin/env bash
[ -f "$S/trial" ] || { echo "9100 9130 5" > "$S/trial"; }
[ "$2" = crash ] && printf 'Process: com.neontokyo.os, PID: 1\nProcess: com.neontokyo.os, PID: 2\nProcess: com.neontokyo.os, PID: 3\n'
exit 0
STUB
export S; run service.sh
expect "left to its own watch" [ "$(cat "$ROOT/ver")" = 9130 ]
expect "and still on trial" [ -f "$S/trial" ]

echo "== 9e5. no room to keep this version"
versions full
rm -rf "$S/versions/9130"
printf '#!/bin/sh\necho "Filesystem 1K-blocks Used Available Use%% Mounted"; echo "x 1 1 524288 1%% /data"\n' > "$ROOT/bin/df"; chmod +x "$ROOT/bin/df"
V lacks
expect "how much is missing" [ "$(cat "$ROOT/out-version.txt")" = 513 ]
V keep
expect "nothing half kept" [ ! -d "$S/versions/9130" ]
rm "$ROOT/bin/df"; V lacks
expect "none missing with room" [ "$(cat "$ROOT/out-version.txt")" = 0 ]

echo "== 9e6. a picture of Home with each version"
versions picture
V keep; echo webp > "$ROOT/p.webp"; V picture "$ROOT/p.webp"; V pictures "$ROOT/pics"
expect "kept with the version in use, laid out for the app by its code" has "$ROOT/pics/9130.webp" webp

echo "== 9f. older than the module: its own module goes on too, and the box restarts"
versions module
rm -f "$S/trial"
d="$(mktemp -d)"; mkdir -p "$d/system/priv-app/NeonTokyoOS"; apk "$d/system/priv-app/NeonTokyoOS/NeonTokyoOS.apk" 8900 44
(cd "$d" && zip -q -r "$ROOT/m.zip" .)
V put 8900 0.2.0-nt.890 "$ROOT/m.zip"
expect "the app taken out of the module" has "$S/versions/8900/schema.json" '"version":44'
V go 8900
expect "on it" [ "$(cat "$ROOT/ver")" = 8900 ]
expect "its module installed" has "$ROOT/calls" "magisk --install-module $S/versions/8900/module.zip"
expect "the box restarted for it" has "$ROOT/calls" "svc power reboot"

echo "== 9g. what can't be done changes nothing"
versions refused
rm -f "$S/trial"; mkdir -p "$D/files/handover"; echo 9100 > "$D/files/handover/for"
touch "$ROOT/no-install"
V go 9100
expect "Android refused it: still on the version" [ "$(cat "$ROOT/ver")" = 9130 ]
expect "nothing left lying to be taken later" [ ! -d "$D/files/handover" ]
expect "and said" [ "$(cat "$D/files/version-note")" = "failed 9130 9100" ]
expect "no trial left" [ ! -f "$S/trial" ]
rm -f "$ROOT/no-install"
V go 8000
expect "one that isn't kept: nothing done" [ "$(cat "$ROOT/ver")" = 9130 ]

echo "== 9h. only the newest few stay"
versions many
rm -f "$S/trial"; echo 9100 > "$S/last"
for c in 9140 9150 9160 9170 9180; do echo "$c" > "$ROOT/ver"; apk "$ROOT/app.apk" "$c"; V leave; sed -i "s/^at=.*/at=1${c}00000/" "$S/versions/$c/meta"; done
V prune
expect "three beside the one in use and the one last left" [ "$(ls "$S/versions" | tr '\n' ' ')" = "9100 9150 9160 9170 9180 " ]

echo
if [ "$fails" -gt 0 ]; then echo "$fails check(s) failed"; exit 1; fi
echo "Magisk module scripts: all checks passed"
