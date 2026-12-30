#!/system/bin/sh
# Neon Tokyo OS: the box's earlier versions, and the way back to one of them. Runs as root: from
# the app (Settings › System › Earlier versions), from the module's service.sh when a version that
# has just been put on crashes over and over, and from Magisk's Action button on the module (the
# way back when Home itself can't be reached).
#
# Each version kept is a folder in /data/adb/neon-os/versions named by its version code:
#   app.apk      the whole app of that version
#   module.zip   its Magisk module, only for a version older than the module on the box
#   meta         code=, name=, at= (when it was kept or last left, in seconds)
#   schema.json  the film app's database as that version knows it (from the APK)
#   lumera_db    the database as it was when the box last left that version
#   prefs/       every setting as it was then
#   home.webp    a small picture of Home as it looked on that version
#
# What a version finds of the box's data is laid ready in the app's files/handover, with the
# version it is for; that version takes it as its process starts (OsHandover). The version being
# left never touches it, so the two can't trip over each other while the app is swapped.
pkg=com.neontokyo.os
state=/data/adb/neon-os
v=$state/versions
tmp=/data/local/tmp
KEEP=3
mkdir -p "$v"

log() { echo "$(date '+%F %T') version: $*" >> "$state/log"; }
size() { stat -c %s "$1" 2>/dev/null || echo 0; }
of() { sed -n "s/^$2=//p" "$v/$1/meta" 2>/dev/null | head -n 1; }
# (an updated system app is told of twice: the app in use first, the system's own copy after it)
dump() { dumpsys package "$pkg" 2>/dev/null; }
code_now() { dump | sed -n 's/^ *versionCode=\([0-9]*\).*/\1/p' | head -n 1; }
name_now() { dump | sed -n 's/^ *versionName=\(.*\)/\1/p' | head -n 1 | tr -d '\r'; }
# The version in the module (/system), 0 where the app is an ordinary one
code_system() {
  c="$(dump | sed -n '/^Hidden system packages:/,$ s/^ *versionCode=\([0-9]*\).*/\1/p' | head -n 1)"
  if [ -z "$c" ]; then dump | grep -q '^ *codePath=/system/' && c="$(code_now)"; fi
  echo "${c:-0}"
}
apk_now() { pm path "$pkg" 2>/dev/null | sed -n 's/^package://p' | head -n 1; }
data_dir() {
  d="$(dump | sed -n 's/^ *dataDir=//p' | head -n 1 | tr -d '\r')"
  echo "${d:-/data/user/0/$pkg}"
}
# SQLite's user version (the film app's own), four bytes in the file's header
db_version() {
  [ "$(size "$1")" -ge 100 ] || { echo 0; return; }
  set -- $(od -An -tu1 -j60 -N4 "$1")
  echo $(( (($1 * 256 + $2) * 256 + $3) * 256 + $4 ))
}
# What was just written in the app's own files made the app's
give() {
  data="$(data_dir)"
  chown -R "$(stat -c %u:%g "$data/files")" "$1" 2>/dev/null
  ctx="$(ls -Zd "$data/files" 2>/dev/null | awk '{ print $1 }')"
  case "$ctx" in *:*) chcon -R "$ctx" "$1" 2>/dev/null ;; esac
}
# What the version that starts next tells the owner: "<back|auto|failed> <from> <to>"
note() {
  n="$(data_dir)/files/version-note"
  echo "$*" > "$n" && give "$n"
}
# Home on the screen. Android brings it back by itself once an app was put on; it is asked for only
# where that hasn't happened, for a second ask on top of it reads as Home pressed twice (and opens
# the app switcher)
on_screen() { dumpsys activity activities 2>/dev/null | grep -m 1 -E 'mResumedActivity|ResumedActivity:' | grep -q "$pkg"; }
home() {
  h=0
  while [ "$h" -lt 5 ]; do on_screen && return 0; h=$((h + 1)); sleep 1; done
  am start -a android.intent.action.MAIN -c android.intent.category.HOME > /dev/null 2>&1
}
# A version on trial that died is started again, so a broken one is told within the minute: a
# crashed app stands dead behind "keeps stopping" until someone answers it (five minutes if nobody
# does), and Android stops bringing back a Home that died twice within a minute
nudge() {
  dumpsys activity processes "$pkg" 2>/dev/null | sed -n 's/^ *\*.*ProcessRecord{[0-9a-f]* \([0-9]*\):.*/\1/p; s/.*[cC]rashing=true.*/dead/p' | while read -r l; do
    if [ "$l" = dead ]; then [ -n "$p" ] && kill -9 "$p" 2>/dev/null; else p="$l"; fi
  done
  [ -n "$(pidof "$pkg")" ] || home
}
room() { df -k /data 2>/dev/null | tail -n 1 | awk '{ print $4 }'; }
# How many megabytes are missing for the version in use to be kept; 0 when it is kept, or fits
lacks() {
  a="$(apk_now)"; [ "$(size "$v/$(code_now)/app.apk")" = "$(size "$a")" ] && { echo 0; return; }
  need=$(( $(size "$a") / 1024 + 1048576 )); have="$(room)"
  if [ -n "$have" ] && [ "$have" -lt "$need" ]; then echo $(( (need - have) / 1024 + 1 )); else echo 0; fi
}

# The app in use kept whole, so there is a way back to it (once per version)
keep() {
  code="$(code_now)"; [ -n "$code" ] || return 1
  src="$(apk_now)"; d="$v/$code"
  mkdir -p "$d"
  if [ "$(size "$d/app.apk")" != "$(size "$src")" ]; then
    miss="$(lacks)"
    if [ "$miss" != 0 ]; then log "no room to keep $code ($miss MB missing)"; rm -rf "$d"; return 1; fi
    cp "$src" "$d/app.apk.part" && mv "$d/app.apk.part" "$d/app.apk" || { rm -rf "$d"; log "$code could not be kept"; return 1; }
    unzip -p "$d/app.apk" assets/db-schema.json > "$d/schema.json" 2>/dev/null || rm -f "$d/schema.json"
    printf 'code=%s\nname=%s\nat=%s\n' "$code" "$(name_now)" "$(date +%s)" > "$d/meta"
    log "$code ($(name_now)) kept"
  fi
  prune
}

# The box's data as it is while this version is left (the app has laid a whole copy of its
# database in files/leaving; the settings are files written whole)
leave() {
  keep || return 1
  data="$(data_dir)"; d="$v/$(code_now)"
  if [ -s "$data/files/leaving/lumera_db" ]; then
    cp "$data/files/leaving/lumera_db" "$d/lumera_db.part" && mv "$d/lumera_db.part" "$d/lumera_db"
  fi
  rm -rf "$data/files/leaving" "$d/prefs.part"
  cp -r "$data/shared_prefs" "$d/prefs.part" 2>/dev/null && rm -rf "$d/prefs" && mv "$d/prefs.part" "$d/prefs"
  sed -i "s/^at=.*/at=$(date +%s)/" "$d/meta"
}

# Only the newest few stay (about a quarter of a gigabyte each); the one in use and the one last
# left always do
prune() {
  now="$(code_now)"; last="$(cat "$state/last" 2>/dev/null)"; n=0
  for c in $(for m in "$v"/*/meta; do [ -f "$m" ] && echo "$(sed -n 's/^at=//p' "$m") $(sed -n 's/^code=//p' "$m")"; done | sort -rn | awk '{ print $2 }'); do
    [ "$c" = "$now" ] && continue
    n=$((n + 1))
    [ "$n" -gt "$KEEP" ] && [ "$c" != "$last" ] && rm -rf "${v:?}/$c" && log "$c no longer kept"
  done
  # (a copy cut short, by the power say)
  for d in "$v"/*; do [ -d "$d" ] && [ ! -f "$d/meta" ] && rm -rf "$d"; done
  return 0
}

# A version fetched from GitHub laid in its folder: put <code> <name> <app.apk | module.zip>
put() {
  d="$v/$1"; mkdir -p "$d"
  case "$3" in
    *.zip)
      cp "$3" "$d/module.zip" && unzip -p "$3" system/priv-app/NeonTokyoOS/NeonTokyoOS.apk > "$d/app.apk.part" && mv "$d/app.apk.part" "$d/app.apk" ;;
    *) cp "$3" "$d/app.apk.part" && mv "$d/app.apk.part" "$d/app.apk" ;;
  esac
  [ -s "$d/app.apk" ] || { rm -rf "$d"; echo "the version could not be saved"; return 1; }
  unzip -p "$d/app.apk" assets/db-schema.json > "$d/schema.json" 2>/dev/null || rm -f "$d/schema.json"
  printf 'code=%s\nname=%s\nat=%s\n' "$1" "$2" "$(date +%s)" > "$d/meta"
}

# now|<code>|<name>|<the module's code>, then kept|<code>|<name>|<at>|<its settings are kept: 1>|<module: 1>
list() {
  echo "now|$(code_now)|$(name_now)|$(code_system)"
  for m in "$v"/*/meta; do
    [ -f "$m" ] || continue
    d="${m%/meta}"; c="${d##*/}"
    [ -s "$d/app.apk" ] || continue
    echo "kept|$c|$(of "$c" name)|$(of "$c" at)|$([ -d "$d/prefs" ] && echo 1 || echo 0)|$([ -s "$d/module.zip" ] && echo 1 || echo 0)"
  done
}

# Puts version $1 on. $2: back (the owner asked) or auto (the version on the box didn't hold)
go() {
  to="$1"; why="${2:-back}"; d="$v/$to"; from="$(code_now)"
  data="$(data_dir)"
  if [ ! -s "$d/app.apk" ]; then log "$to is not kept, nothing done"; note "failed $from $to"; return 1; fi
  sys="$(code_system)"
  # (Android goes by the newer of the module's copy and the installed one at every boot: a version
  # older than the module needs its own module, or the next boot would undo it)
  if [ "$to" -lt "$sys" ] && [ ! -s "$d/module.zip" ]; then log "$to is older than the module ($sys) and has no module of its own"; note "failed $from $to"; return 1; fi
  log "$from -> $to ($why)"
  if [ "$why" = auto ]; then rm -f "$state/trial"; else echo "$from $to $(date +%s)" > "$state/trial"; fi
  if [ "$to" -lt "$sys" ]; then
    out="$(magisk --install-module "$d/module.zip" 2>&1)" || { log "module: $(echo "$out" | tail -n 2 | tr '\n' ' ')"; rm -f "$state/trial"; rm -rf "$data/files/handover"; note "failed $from $to"; return 1; }
  fi
  note "$why $from $to"
  cp "$d/app.apk" "$tmp/neon-version.apk" && chmod 644 "$tmp/neon-version.apk"
  out="$(pm install -r -d "$tmp/neon-version.apk" 2>&1)"
  rm -f "$tmp/neon-version.apk"
  if [ "$(code_now)" != "$to" ]; then
    log "Android kept $(code_now): $(echo "$out" | tail -n 1)"
    rm -f "$state/trial"; rm -rf "$data/files/handover"
    # (the older module laid ready for the next boot must not come up under the newer app)
    [ "$to" -lt "$sys" ] && rm -rf /data/adb/modules_update/neon_tokyo_os && rm -f /data/adb/modules/neon_tokyo_os/update
    note "failed $from $to"
    home
    return 1
  fi
  # (never back to one that was left because it didn't hold)
  [ "$why" = auto ] || echo "$from" > "$state/last"
  # (it crashed over and over: Android holds a crashing app back until it is asked for again)
  pm enable "$pkg/$pkg.NeonHome" > /dev/null 2>&1
  if [ "$to" -lt "$sys" ]; then
    log "restarting for the module of $to"
    sync
    svc power reboot || reboot
    return 0
  fi
  home
  log "on $to"
  prune
  [ "$why" = auto ] || watch
}

# What the version being gone to finds, made without the app (it crashes, or Home can't be
# reached): the database that version left behind, when the one on the box is a newer kind (which is
# put aside, for when the app is new again). $2 whole: all of it as it was left minutes ago, for a
# way back that didn't hold
hand_over() {
  data="$(data_dir)"; h="$data/files/handover"; d="$v/$1"
  rm -rf "$h"
  if [ "$2" = whole ]; then
    mkdir -p "$h"
    [ -s "$d/lumera_db" ] && cp "$d/lumera_db" "$h/lumera_db"
    [ -d "$d/prefs" ] && cp -r "$d/prefs" "$h/prefs"
    echo "$1" > "$h/for"; code_now > "$h/from"
    give "$h"
    return 0
  fi
  [ -s "$d/lumera_db" ] || return 0
  [ "$(db_version "$data/databases/lumera_db")" -gt "$(db_version "$d/lumera_db")" ] || return 0
  mkdir -p "$h" && cp "$d/lumera_db" "$h/lumera_db" && touch "$h/aside" && echo "$1" > "$h/for" && code_now > "$h/from"
  give "$h"
}

# How many times the app's process has died since the box started
crashes() {
  j=$(logcat -b crash -d 2>/dev/null | sed -n "s/.*Process: $pkg, PID: \([0-9]*\).*/\1/p" | sort -u | grep -c .)
  n=$(logcat -b crash -d 2>/dev/null | grep -c ">>> $pkg <<<")
  echo $((j + n))
}

# A version just put on is on trial for ten minutes: three crashes, and the box goes back to the
# one before by itself. (An update waits here first for the owner's yes in Android's own question)
watch() {
  [ -f "$state/trial" ] || return 0
  read -r from to when < "$state/trial"
  n=0
  while [ "$(code_now)" = "$from" ]; do
    [ -f "$state/trial" ] || return 0
    n=$((n + 1)); [ "$n" -ge 360 ] && { rm -f "$state/trial"; return 0; }
    sleep 5
  done
  now="$(code_now)"; before="$(crashes)"; n=0
  while [ "$n" -lt 60 ]; do
    [ -f "$state/trial" ] || return 0
    [ "$(code_now)" = "$now" ] || return 0
    if [ $(( $(crashes) - before )) -ge 3 ]; then undo; return; fi
    nudge
    n=$((n + 1))
    sleep 10
  done
  rm -f "$state/trial"
  log "$now has stood for ten minutes"
}

# Back to the version before the one on trial; no when there is none to go back to
# (the watch above and the module's boot guard may both see it: one does it, the other lets it)
undo() {
  mkdir "$state/undoing" 2>/dev/null || { [ "$(( $(date +%s) - $(stat -c %Y "$state/undoing" 2>/dev/null || echo 0) ))" -lt 300 ] && return 0; }
  put_back; r=$?
  rmdir "$state/undoing" 2>/dev/null
  return $r
}
put_back() {
  [ -f "$state/trial" ] || return 1
  read -r from to when < "$state/trial"
  [ "$(code_now)" != "$from" ] && [ -s "$v/$from/app.apk" ] || return 1
  log "$(code_now) keeps crashing: back to $from by itself"
  am force-stop "$pkg" > /dev/null 2>&1
  # (an update changed nothing by itself; a way back may have brought old settings and an old form)
  if [ "${to:-0}" != 0 ]; then hand_over "$from" whole; else hand_over "$from"; fi
  go "$from" auto
}

case "$1" in
  keep|leave|list|undo|watch|nudge|prune) "$1" ;;
  put) put "$2" "$3" "$4" ;;
  go) go "$2" ;;
  # An update is about to be put on over this version (Android asks the owner first)
  trial) echo "$(code_now) 0 $(date +%s)" > "$state/trial" ;;
  stayed) rm -f "$state/trial" ;;
  lacks) lacks ;;
  # The database version $2 left behind, laid in folder $3 for the app
  db) [ -s "$v/$2/lumera_db" ] && mkdir -p "$3" && cp "$v/$2/lumera_db" "$3/lumera_db" && give "$3" ;;
  # What is on the screen, as a file of the app's; and that picture, made small, kept with this version
  snap) screencap -p "$2" && give "$2" ;;
  picture) [ -f "$v/$(code_now)/meta" ] && cp "$2" "$v/$(code_now)/home.webp" ;;
  pictures) mkdir -p "$2" && for f in "$v"/*/home.webp; do [ -s "$f" ] && c="${f%/home.webp}" && cp "$f" "$2/${c##*/}.webp"; done; give "$2" ;;
  schema) cat "$v/$2/schema.json" ;;
  # The settings as they were when the box last left version $2, laid in folder $3 for the app
  prefs) mkdir -p "$3" && cp "$v/$2/prefs/"*.xml "$3/" && give "$3" ;;
  # The version used before this one (Magisk's Action button)
  previous)
    last="$(cat "$state/last" 2>/dev/null)"
    # (none written down, after an update: the one used most recently)
    if [ -z "$last" ] || [ "$last" = "$(code_now)" ] || [ ! -s "$v/$last/app.apk" ]; then
      last="$(for m in "$v"/*/meta; do [ -s "${m%/meta}/app.apk" ] && echo "$(sed -n 's/^at=//p' "$m") $(sed -n 's/^code=//p' "$m")"; done | sort -rn | awk -v now="$(code_now)" '$2 != now { print $2; exit }')"
    fi
    if [ -z "$last" ]; then echo "No earlier version is kept on this box."; exit 1; fi
    echo "Going back to $(of "$last" name) (from $(name_now)). Half a minute..."
    hand_over "$last"
    ( trap '' HUP; go "$last" > /dev/null 2>&1 & )
    # (until it is written down as well, so the button pressed again finds the way back)
    n=0; while { [ "$(code_now)" != "$last" ] || [ "$(cat "$state/last" 2>/dev/null)" = "$last" ]; } && [ "$n" -lt 60 ]; do n=$((n + 1)); sleep 2; done
    [ "$(code_now)" = "$last" ] && echo "Done: $(name_now)." || { echo "It did not go through, see /data/adb/neon-os/log."; exit 1; } ;;
  *) echo "usage: version.sh keep|leave|list|put|go|trial|stayed|watch|nudge|undo|previous|schema|prefs"; exit 2 ;;
esac
