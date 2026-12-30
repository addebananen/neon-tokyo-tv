#!/usr/bin/env bash
# The scratch box the module's script tests run on (run.sh and versions.sh source this)
set -u
here="$(cd "$(dirname "$0")" && pwd)"
module="$here/../module"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
fails=0
ok() { echo "OK   $*"; }
bad() { echo "FAIL $*"; fails=$((fails + 1)); }
expect() { local what="$1"; shift; if "$@"; then ok "$what"; else bad "$what"; fi; }
has() { grep -q -- "$2" "$1" 2>/dev/null; }

# The scripts with their absolute paths moved into the scratch box (sed), run by a POSIX shell
# (dash here; mksh on the box) with a `wait` at the end so the background halves finish too
box() {
  local s="$1" out="$2"
  sed -e "s#/data/adb#$ROOT/data/adb#g" \
      -e "s#/data/local/tmp#$ROOT/data/local/tmp#g" \
      -e "s#/data/user/0#$ROOT/data/user/0#g" \
      -e "s#/proc/sys/kernel/random/boot_id#$ROOT/boot_id#g" \
      -e "s#/proc/uptime#$ROOT/uptime#g" \
      "$s" > "$out"
  echo wait >> "$out"
}

# Stand-ins: each logs its call to $ROOT/calls and answers from the scenario's files
stubs() {
  local bin="$ROOT/bin" t
  mkdir -p "$bin"
  for t in getprop setprop pm cmd am wm dumpsys logcat su sleep chown settings magisk svc; do
    cat > "$bin/$t" <<'STUB'
#!/usr/bin/env bash
t="$(basename "$0")"
echo "$t $*" >> "$ROOT/calls"
case "$t $*" in
  "getprop sys.boot_completed") echo 1 ;;
  "pm path com.neontokyo.os") [ -f "$ROOT/installed" ] && echo "package:$ROOT/app.apk" || exit 1 ;;
  "pm list packages -e") echo "package:com.ugoos.afr"; echo "package:com.ionitech.airscreen" ;;
  "cmd package compile"*) echo "Success" ;;
  "dumpsys activity activities") cat "$ROOT/top" 2>/dev/null ;;
  "dumpsys activity processes com.neontokyo.os") cat "$ROOT/processes" 2>/dev/null ;;
  "dumpsys package com.neontokyo.os")
    echo "Packages:"
    echo "    codePath=$([ -f "$ROOT/ver-system" ] && echo /data/app/x || echo /system/priv-app/NeonTokyoOS)"
    echo "    dataDir=$ROOT/data/user/0/com.neontokyo.os"
    echo "    versionCode=$(cat "$ROOT/ver" 2>/dev/null || echo 9000) minSdk=26 targetSdk=34"
    echo "    versionName=0.2.0-nt.$(( $(cat "$ROOT/ver" 2>/dev/null || echo 9000) / 10 ))"
    [ -f "$ROOT/ver-system" ] && { echo "Hidden system packages:"; echo "    versionCode=$(cat "$ROOT/ver-system") minSdk=26 targetSdk=34"; } ;;
  "pm install -r -d "*)
    if [ -f "$ROOT/no-install" ]; then echo "Failure [INSTALL_FAILED_INSUFFICIENT_STORAGE]"; exit 1; fi
    unzip -p "$4" v > "$ROOT/ver"; cp "$4" "$ROOT/app.apk"; echo Success
    # (the crashes in the log are the version's that has just been left)
    [ -f "$ROOT/crashes-then" ] && mv "$ROOT/crashes-then" "$ROOT/crashes" ;;
  "magisk --install-module "*) [ -f "$ROOT/no-magisk" ] && exit 1; echo "- Done" ;;
  "logcat -b crash -d") cat "$ROOT/crashes" 2>/dev/null ;;
  "logcat -b events -d") cat "$ROOT/anrs" 2>/dev/null ;;
  "wm size reset") rm -f "$ROOT/wm-size" ;;
  "settings get global wifi_p2p_device_name") cat "$ROOT/p2p-name" 2>/dev/null || echo null ;;
  "wm size") cat "$ROOT/wm-phys" 2>/dev/null || echo "Physical size: 3840x2160"; cat "$ROOT/wm-size" 2>/dev/null ;;
  "wm density") echo "Physical density: 240"; cat "$ROOT/wm-density" 2>/dev/null ;;
esac
exit 0
STUB
    chmod +x "$bin/$t"
  done
  # app_process (the Siri bridge): each run takes the next exit code from the list
  cat > "$bin/app_process" <<'STUB'
#!/usr/bin/env bash
echo "app_process $*" >> "$ROOT/calls"
c=$(head -n 1 "$ROOT/bridge-exits" 2>/dev/null); [ -n "$c" ] || c=4
sed -i 1d "$ROOT/bridge-exits" 2>/dev/null
exit "$c"
STUB
  chmod +x "$bin/app_process"
}

fresh() {
  ROOT="$work/$1"
  export ROOT
  rm -rf "$ROOT"; mkdir -p "$ROOT/data/adb/modules/neon-os" "$ROOT/data/adb/neon-os" "$ROOT/data/local/tmp" "$ROOT/data/user/0/com.neontokyo.os/files"
  : > "$ROOT/calls"
  echo "1f2e3d4c-boot" > "$ROOT/boot_id"
  echo "1234.56 5000.00" > "$ROOT/uptime"
  echo "apk" > "$ROOT/app.apk"
  touch "$ROOT/installed"
  stubs
  cp -r "$module/." "$ROOT/data/adb/modules/neon-os/"
  for f in post-fs-data.sh service.sh uninstall.sh siri-loop.sh action.sh; do box "$module/$f" "$ROOT/data/adb/modules/neon-os/$f"; done
  box "$module/../../../../app/src/os/assets/os/version.sh" "$ROOT/data/adb/neon-os/version.sh"
}
run() { PATH="$ROOT/bin:$PATH" timeout 30 sh "$ROOT/data/adb/modules/neon-os/$1" "${@:2}" > "$ROOT/out-$1.txt" 2>&1; }

