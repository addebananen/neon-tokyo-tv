#!/usr/bin/env bash
# Tests the Magisk module's boot scripts (post-fs-data.sh, service.sh, uninstall.sh, siri-loop.sh)
# on Linux, against stand-ins for Android's tools (getprop, pm, cmd, am, wm, dumpsys, logcat, su),
# in a scratch folder that stands in for /data and /proc. Each scenario is one boot of the box.
# CI: .github/workflows/sk3-scripts.yml. Run: tools/sk3/magisk/test/run.sh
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
  for t in getprop setprop pm cmd am wm dumpsys logcat su sleep chown settings; do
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
  "dumpsys package com.neontokyo.os") echo "    dataDir=$ROOT/data/user/0/com.neontokyo.os" ;;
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
  for f in post-fs-data.sh service.sh uninstall.sh siri-loop.sh; do box "$module/$f" "$ROOT/data/adb/modules/neon-os/$f"; done
}
run() { PATH="$ROOT/bin:$PATH" timeout 30 sh "$ROOT/data/adb/modules/neon-os/$1" "${@:2}" > "$ROOT/out-$1.txt" 2>&1; }

echo "== syntax"
for f in post-fs-data.sh service.sh uninstall.sh siri-loop.sh customize.sh; do
  expect "$f parses (sh -n)" sh -n "$module/$f"
done

echo "== 1. a good boot: Neon Home comes up"
fresh good
echo 1 > "$ROOT/data/adb/neon-os/boots"
run post-fs-data.sh
expect "post-fs-data counts the boot" [ "$(cat "$ROOT/data/adb/neon-os/boots")" = "2" ]
cp "$ROOT/boot_id" "$ROOT/data/user/0/com.neontokyo.os/files/home-ok"
echo "  mResumedActivity: ActivityRecord{1 u0 com.android.tv.settings/.MainSettings t1}" > "$ROOT/top"
run service.sh
expect "the boot counter is cleared once Home was on screen this boot" [ "$(cat "$ROOT/data/adb/neon-os/boots")" = "0" ]
expect "Neon Home set as Home" has "$ROOT/calls" "cmd package set-home-activity com.neontokyo.os/com.neontokyo.os.NeonHome"
expect "the HOME role given to the OS app" has "$ROOT/calls" "cmd role add-role-holder android.app.role.HOME com.neontokyo.os"
expect "Home brought up over the firmware's screen" has "$ROOT/calls" "am start -a android.intent.action.MAIN -c android.intent.category.HOME"
expect "the OS app compiled with speed" has "$ROOT/calls" "cmd package compile -m speed com.neontokyo.os"
expect "on the little cores, two threads" has "$ROOT/calls" "setprop dalvik.vm.dex2oat-cpu-set 0,1,2,3"
expect "the compile lock let go" [ ! -d "$ROOT/data/adb/neon-os/compiling" ]
expect "dex2oat's cores put back after it" bash -c "grep 'setprop dalvik.vm.dex2oat-cpu-set' '$ROOT/calls' | tail -n 1 | grep -vq '0,1,2,3'"
expect "the compiled version remembered" has "$ROOT/data/adb/neon-os/compiled" "$ROOT/app.apk"
expect "density 640 for a 2160p UI" has "$ROOT/calls" "wm density 640"
expect "the density set before Home is put on the screen (no rebuild of the first Home)" bash -c "awk '/wm density 640/ && !d { d = NR } /set-home-activity/ && !h { h = NR } /android.intent.category.HOME/ && !s { s = NR } END { exit !(d && h && s && d < h && d < s) }' '$ROOT/calls'"
expect "the Siri bridge started as the shell user" has "$ROOT/calls" "su 2000 -c"
expect "nothing disabled" bash -c "! grep -q 'pm disable' '$ROOT/calls'"

echo "== 2. the next boot: already compiled, Home already in front"
: > "$ROOT/calls"
echo "  mResumedActivity: ActivityRecord{1 u0 com.neontokyo.os/com.lumera.app.launcher.NeonHomeActivity t1}" > "$ROOT/top"
run service.sh
expect "not compiled again" bash -c "! grep -q 'cmd package compile' '$ROOT/calls'"
expect "Home not started again over itself" bash -c "! grep -q 'am start' '$ROOT/calls'"

echo "== 2b. an update in between, and a compile lock the last boot left behind"
: > "$ROOT/calls"
echo "apk 2" > "$ROOT/app.apk"; touch -d "@$(( $(date +%s) + 120 ))" "$ROOT/app.apk"
mkdir -p "$ROOT/data/adb/neon-os/compiling"
run service.sh
expect "the new version compiled" has "$ROOT/calls" "cmd package compile -m speed com.neontokyo.os"
expect "the stale lock gone" [ ! -d "$ROOT/data/adb/neon-os/compiling" ]

echo "== 3. Home crashes over and over"
fresh crashloop
echo 1 > "$ROOT/data/adb/neon-os/boots"
run post-fs-data.sh
printf 'Process: com.neontokyo.os, PID: 1\nProcess: com.neontokyo.os, PID: 2\nProcess: com.neontokyo.os, PID: 3\n' > "$ROOT/crashes"
run service.sh
expect "the boot is not counted as good" [ "$(cat "$ROOT/data/adb/neon-os/boots")" = "2" ]
expect "Neon Home switched off for this boot" has "$ROOT/calls" "pm disable com.neontokyo.os/com.neontokyo.os.NeonHome"
expect "the HOME role handed back" has "$ROOT/calls" "cmd role remove-role-holder android.app.role.HOME com.neontokyo.os"
expect "the log says why" has "$ROOT/data/adb/neon-os/log" "crashed 3 times (java 3, native 0"
expect "the crashing app stopped for this boot (no restart loop)" has "$ROOT/calls" "am force-stop com.neontokyo.os"
run post-fs-data.sh
expect "the third bad boot switches the module off" [ -f "$ROOT/data/adb/modules/neon-os/disable" ]
expect "and the counter starts over" [ "$(cat "$ROOT/data/adb/neon-os/boots")" = "0" ]

echo "== 4. Home never seen, but no crash (a box left on the firmware's screen)"
fresh quiet
echo 1 > "$ROOT/data/adb/neon-os/boots"
run service.sh
expect "counted as good after 10 minutes" [ "$(cat "$ROOT/data/adb/neon-os/boots")" = "0" ]
expect "the log says so" has "$ROOT/data/adb/neon-os/log" "not seen in 10 min"

echo "== 5. a home-ok mark from an earlier boot does not count"
fresh stale
echo 1 > "$ROOT/data/adb/neon-os/boots"
echo "an-older-boot" > "$ROOT/data/user/0/com.neontokyo.os/files/home-ok"
printf 'Process: com.neontokyo.os, PID: 1\nProcess: com.neontokyo.os, PID: 2\nProcess: com.neontokyo.os, PID: 3\n' > "$ROOT/crashes"
run service.sh
expect "an old mark is not this boot's" bash -c "grep -q 'crashed 3 times' '$ROOT/data/adb/neon-os/log'"

echo "== 5b. Home came up, then crashes over and over (native and Java crashes)"
fresh lateloop
echo 1 > "$ROOT/data/adb/neon-os/boots"
cp "$ROOT/boot_id" "$ROOT/data/user/0/com.neontokyo.os/files/home-ok"
printf '*** *** ***\npid: 1, tid: 1, name: RenderThread  >>> com.neontokyo.os <<<\n*** *** ***\npid: 2, tid: 2, name: neon  >>> com.neontokyo.os <<<\nProcess: com.neontokyo.os, PID: 3\n' > "$ROOT/crashes"
echo "12-22 10:00:00.000  1000  1000 I am_anr  : [0,3,com.neontokyo.os,952647236,Input dispatching timed out]" > "$ROOT/anrs"
run service.sh
expect "the boot itself counted as good" [ "$(cat "$ROOT/data/adb/neon-os/boots")" = "0" ]
expect "Home handed back for this boot after it came up" has "$ROOT/calls" "pm disable com.neontokyo.os/com.neontokyo.os.NeonHome"
expect "the log names the kinds (an ANR once up does not count)" has "$ROOT/data/adb/neon-os/log" "came up but then crashed 3 times (java 1, native 2, not answering 0)"
expect "stopped for this boot too" has "$ROOT/calls" "am force-stop com.neontokyo.os"

echo "== 5f. Home came up, and lived through three faults in its threads (each logged as a crash): kept"
fresh livedthrough
echo 1 > "$ROOT/data/adb/neon-os/boots"
cp "$ROOT/boot_id" "$ROOT/data/user/0/com.neontokyo.os/files/home-ok"
printf '12-22 10:00:00.000  7 9 E AndroidRuntime: Process: com.neontokyo.os, PID: 77\n12-22 10:03:00.000  7 9 E AndroidRuntime: Process: com.neontokyo.os, PID: 77\n12-22 10:05:00.000  7 9 E AndroidRuntime: Process: com.neontokyo.os, PID: 77\n12-22 10:05:00.000  8 9 E AndroidRuntime: Process: com.neontokyo.os, PID: 81\n' > "$ROOT/crashes"
run service.sh
expect "Home kept: one process three times is no crash loop" bash -c "! grep -q 'pm disable' '$ROOT/calls'"
expect "nothing stopped" bash -c "! grep -q 'am force-stop' '$ROOT/calls'"
: > "$ROOT/crashes"

echo "== 5e. Home came up, then did not answer three times (the first boot's compile): kept"
fresh lateanr
echo 1 > "$ROOT/data/adb/neon-os/boots"
cp "$ROOT/boot_id" "$ROOT/data/user/0/com.neontokyo.os/files/home-ok"
: > "$ROOT/crashes"
printf '12-22 10:00:00.000  1000  1000 I am_anr  : [0,3,com.neontokyo.os,952647236,Input dispatching timed out]\n12-22 10:01:00.000  1000  1000 I am_anr  : [0,3,com.neontokyo.os,952647236,Input dispatching timed out]\n12-22 10:02:00.000  1000  1000 I am_anr  : [0,3,com.neontokyo.os,952647236,Input dispatching timed out]\n' > "$ROOT/anrs"
run service.sh
expect "Home kept: ANRs once up are no crash loop" bash -c "! grep -q 'pm disable' '$ROOT/calls'"
expect "nothing stopped" bash -c "! grep -q 'am force-stop' '$ROOT/calls'"

echo "== 5c. Home came up and stays up: watched 10 minutes, nothing done"
fresh calm
echo 1 > "$ROOT/data/adb/neon-os/boots"
cp "$ROOT/boot_id" "$ROOT/data/user/0/com.neontokyo.os/files/home-ok"
printf 'Process: com.neontokyo.os, PID: 1\n' > "$ROOT/crashes"
run service.sh
expect "one crash is not a loop" bash -c "! grep -q 'pm disable' '$ROOT/calls'"
expect "came up, logged once" [ "$(grep -c 'came up' "$ROOT/data/adb/neon-os/log")" = "1" ]
expect "no 'not seen' line after it came up" bash -c "! grep -q 'not seen in 10 min' '$ROOT/data/adb/neon-os/log'"
expect "nothing stopped" bash -c "! grep -q 'am force-stop' '$ROOT/calls'"
expect "once up, the logs are read every 15 s" bash -c "grep -q '^sleep 15' '$ROOT/calls'"

echo "== 5d. a 4K UI asked for in config: set once, not again at every boot"
fresh ui4k
echo "ui4k=1" > "$ROOT/data/adb/neon-os/config"
run service.sh
expect "4K size and density set" bash -c "grep -q 'wm size 3840x2160' '$ROOT/calls' && grep -q 'wm density 640' '$ROOT/calls'"
: > "$ROOT/calls"
echo "Override size: 3840x2160" > "$ROOT/wm-size"
echo "Override density: 640" > "$ROOT/wm-density"
run service.sh
expect "already so: neither set again (each change rebuilds every screen)" bash -c "! grep -qE 'wm (size 3840x2160|density 640)' '$ROOT/calls'"

echo "== 5d2. a 4K UI asked for, but the box shows a 1080p framebuffer"
fresh ui4k-fb1080
echo "ui4k=1" > "$ROOT/data/adb/neon-os/config"
echo "Physical size: 1920x1080" > "$ROOT/wm-phys"
echo "Override size: 3840x2160" > "$ROOT/wm-size"
run service.sh
expect "no 4K size or density 640 put on a 1080p framebuffer" bash -c "! grep -qE 'wm (size 3840x2160|density 640)' '$ROOT/calls'"
expect "an earlier boot's 4K size taken back" bash -c "grep -q 'wm size reset' '$ROOT/calls'"
expect "said in the log" has "$ROOT/data/adb/neon-os/log" "framebuffer is 1920x1080"
rm -f "$ROOT/wm-phys"

echo "== 5f. the box's own AirPlay as the only receiver, and back"
fresh airplay
echo "airplay=neon" > "$ROOT/data/adb/neon-os/config"
run service.sh
expect "AirScreen off (one receiver on an iPhone's list)" has "$ROOT/calls" "pm disable-user --user 0 com.ionitech.airscreen"
expect "and remembered, to give it back" [ -f "$ROOT/data/adb/neon-os/airscreen-off" ]
: > "$ROOT/calls"
: > "$ROOT/data/adb/neon-os/config"
run service.sh
expect "switch gone: AirScreen back on" has "$ROOT/calls" "pm enable com.ionitech.airscreen"
expect "nothing left to give back" [ ! -f "$ROOT/data/adb/neon-os/airscreen-off" ]

echo "== 5h. Android phones see the box's receiver as Neon Tokyo, and back"
fresh miracast
echo "Android_1A2B" > "$ROOT/p2p-name"
echo "miracast=neon" > "$ROOT/data/adb/neon-os/config"
run service.sh
expect "the Wi-Fi Direct name set" has "$ROOT/calls" "settings put global wifi_p2p_device_name Neon Tokyo"
expect "the name it had read first and kept" has "$ROOT/data/adb/neon-os/p2p-name-was" "Android_1A2B"
echo "Neon Tokyo" > "$ROOT/p2p-name"; : > "$ROOT/calls"
run service.sh
expect "already so: not set again" bash -c "! grep -q 'settings put' '$ROOT/calls'"
expect "and the first name still kept" has "$ROOT/data/adb/neon-os/p2p-name-was" "Android_1A2B"
: > "$ROOT/calls"; : > "$ROOT/data/adb/neon-os/config"
run service.sh
expect "line gone: the old name given back" has "$ROOT/calls" "settings put global wifi_p2p_device_name Android_1A2B"
expect "nothing left to give back" [ ! -f "$ROOT/data/adb/neon-os/p2p-name-was" ]

echo "== 5g. no Siri Remote (siri=off): the bridge still runs for the phone's keys"
fresh nosiri
echo "siri=off" > "$ROOT/data/adb/neon-os/config"
run service.sh
expect "the bridge started with no remote, for the phone's keys only" has "$ROOT/calls" "neon-siri-loop.sh com.neontokyo.os keys"

echo "== 6. OS app missing"
fresh missing
rm -f "$ROOT/installed"
run service.sh
expect "Home left alone" has "$ROOT/data/adb/neon-os/log" "Home left alone"
expect "no Home change, no compile" bash -c "! grep -qE 'set-home-activity|cmd package compile' '$ROOT/calls'"

echo "== 7. the module removed"
fresh removed
touch "$ROOT/data/adb/neon-os/afr-off" "$ROOT/data/adb/neon-os/airscreen-off"
echo "Kitchen's box" > "$ROOT/data/adb/neon-os/p2p-name-was"
run uninstall.sh
undo="$ROOT/data/adb/service.d/neon-os-undo.sh"
expect "pm and wm wait for the booted system (nothing run at removal)" bash -c "! grep -qE '^(pm|wm|cmd) ' '$ROOT/calls'"
expect "a one-time undo script left in service.d" [ -x "$undo" ]
expect "the module's state removed" [ ! -d "$ROOT/data/adb/neon-os" ]
touch "$ROOT/data/local/tmp/neon-siri-loop.sh"
PATH="$ROOT/bin:$PATH" timeout 30 sh "$undo" > /dev/null 2>&1
expect "screen size and density reset" bash -c "grep -q 'wm size reset' '$ROOT/calls' && grep -q 'wm density reset' '$ROOT/calls'"
expect "an updated OS app left on /data gives the Home button back" has "$ROOT/calls" "pm disable com.neontokyo.os/com.neontokyo.os.NeonHome"
expect "Ugoos' AFR back on" has "$ROOT/calls" "pm enable com.ugoos.afr"
expect "AirScreen back on" has "$ROOT/calls" "pm enable com.ionitech.airscreen"
expect "the Wi-Fi Direct name given back, quote and all" has "$ROOT/calls" "settings put global wifi_p2p_device_name Kitchen's box"
expect "the Siri loop script removed" [ ! -f "$ROOT/data/local/tmp/neon-siri-loop.sh" ]
expect "the undo script removed itself" [ ! -f "$undo" ]

echo "== 8. the Siri bridge loop"
fresh siri
printf '1\n1\n1\n1\n1\n1\n1\n3\n' > "$ROOT/bridge-exits"
run siri-loop.sh com.neontokyo.os
expect "restarts after each crash and stops on exit 3 (already running)" [ "$(grep -c '^app_process' "$ROOT/calls")" = "8" ]
expect "waits longer after each quick failure, up to a minute" bash -c "grep '^sleep ' '$ROOT/calls' | tr '\n' ' ' | grep -q 'sleep 4 sleep 8 sleep 16 sleep 32 sleep 60 sleep 60'"
printf '4\n' > "$ROOT/bridge-exits"; : > "$ROOT/calls"
run siri-loop.sh com.neontokyo.os
expect "exit 4 (switched off in Neon's settings) ends it at once" [ "$(grep -c '^app_process' "$ROOT/calls")" = "1" ]
printf '4\n' > "$ROOT/bridge-exits"; : > "$ROOT/calls"
run siri-loop.sh com.neontokyo.os keys
expect "keys mode hands the bridge its word" bash -c "grep '^app_process' '$ROOT/calls' | grep -q 'SiriBridge com.neontokyo.os keys'"

echo
if [ "$fails" -gt 0 ]; then echo "$fails check(s) failed"; exit 1; fi
echo "Magisk module scripts: all checks passed"
