#!/usr/bin/env bash
# Neon Tokyo OS as the box gets it: the app in /system/priv-app beside the Magisk module's own list
# of privileged permissions, on Android 12 with ro.control_privapp_permissions=enforce, and a boot.
# A privileged permission the app asks for and the list lacks stops system_server at every boot
# there (the speed critic, rounds 12 and 13: the list was built from the APK, but nothing showed
# that Android takes it). Usage: os-privboot.sh <app.apk> <module.zip> <out dir>
# (an emulator started with -writable-system, its image a userdebug one: adb root works)
set -u
APK=$1; ZIP=$2; OUT=$3
PKG=com.neontokyo.os
mkdir -p "$OUT"; : > "$OUT/FAILURES.txt"
log="$OUT/privboot.txt"; : > "$log"
say() { echo "$*" | tee -a "$log"; }
fail() { echo "FAIL: $*" | tee -a "$OUT/FAILURES.txt"; }
prop() { adb shell getprop "$1" 2>/dev/null | tr -d '\r'; }

# Waits for a whole boot after a reboot, $1 seconds at most
booted() {
  local until=$((SECONDS + $1))
  while [ $SECONDS -lt $until ]; do
    [ "$(timeout 10 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && return 0
    sleep 3
  done
  return 1
}
reboot_and_wait() {
  timeout 30 adb reboot
  # (gone before it is waited for, or the old boot's own "completed" is read)
  for _ in $(seq 1 30); do [ "$(adb get-state 2>/dev/null)" = device ] || break; sleep 1; done
  booted "$1"
}
rooted() { adb root > /dev/null 2>&1; sleep 3; timeout 60 adb wait-for-device; adb shell id 2>/dev/null | grep -q "uid=0"; }

booted 240 || { fail "the emulator never came up"; exit 1; }
rooted || { fail "no adb root on this image"; exit 1; }
adb shell avbctl disable-verification >> "$log" 2>&1 || true
adb disable-verity >> "$log" 2>&1 || true
adb remount >> "$log" 2>&1 || true
reboot_and_wait 300 || { fail "the emulator did not boot again with its system writable"; exit 1; }
rooted || true
adb remount 2>&1 | tee -a "$log"
adb shell 'touch /system/.neon && rm /system/.neon' || { fail "/system can't be written"; exit 1; }

# The module's files where Magisk lays them (the APK: the same app, its libraries left out, since the
# box's are arm64)
tmp=$(mktemp -d)
unzip -q "$ZIP" 'system/etc/permissions/*' -d "$tmp" || { fail "no permission list in the module"; exit 1; }
adb shell mkdir -p /system/priv-app/NeonTokyoOS
adb push "$APK" /system/priv-app/NeonTokyoOS/NeonTokyoOS.apk >> "$log" 2>&1
for f in "$tmp"/system/etc/permissions/*.xml; do adb push "$f" /system/etc/permissions/ >> "$log" 2>&1; done
adb shell 'chmod 755 /system/priv-app/NeonTokyoOS; chmod 644 /system/priv-app/NeonTokyoOS/NeonTokyoOS.apk /system/etc/permissions/privapp-permissions-neontokyo-os.xml; restorecon -R /system/priv-app/NeonTokyoOS /system/etc/permissions'

# Enforced, as on the box. (The later a partition's file is read, the more it says: product is last)
say "ro.control_privapp_permissions as the image has it: $(prop ro.control_privapp_permissions)"
if [ "$(prop ro.control_privapp_permissions)" != enforce ]; then
  for f in /product/etc/build.prop /product/build.prop /vendor/build.prop /system/build.prop; do
    adb shell "[ -f $f ] && sed -i '/^ro.control_privapp_permissions=/d' $f && echo 'ro.control_privapp_permissions=enforce' >> $f" && say "set in $f"
  done
fi
adb shell sync
adb logcat -c 2>/dev/null
if reboot_and_wait 420; then say "booted with Neon in priv-app"; else
  adb logcat -d -t 4000 2>/dev/null | tr -d '\r' | grep -iE "privapp|privileged permission|FATAL EXCEPTION IN SYSTEM|IllegalStateException" | head -n 20 | tee -a "$log"
  fail "Android 12 did not boot with Neon Tokyo OS as a privileged app"
  exit 1
fi
rooted || true
say "ro.control_privapp_permissions in force: $(prop ro.control_privapp_permissions)"
[ "$(prop ro.control_privapp_permissions)" = enforce ] || fail "the privileged boot ran without enforce (the property could not be set), so a permission missing from the list would not have stopped it as it stops the box"

adb logcat -d 2>/dev/null | tr -d '\r' | grep -iE "privapp-permissions|Privileged permission" | tee -a "$log" > "$OUT/privapp-log.txt"
grep "$PKG" "$OUT/privapp-log.txt" | head -n 3 > "$OUT/privapp-ours.txt"
[ -s "$OUT/privapp-ours.txt" ] && fail "privileged permissions missing from the module's list: $(tr '\n' ' ' < "$OUT/privapp-ours.txt" | cut -c1-600)"

adb shell dumpsys package "$PKG" 2>/dev/null | tr -d '\r' > "$OUT/package.txt"
grep -E "codePath=|privateFlags=|pkgFlags=" "$OUT/package.txt" | tee -a "$log"
grep -q "codePath=/system/priv-app/NeonTokyoOS" "$OUT/package.txt" || fail "Android did not take the app from /system/priv-app"
grep -q "PRIVILEGED" "$OUT/package.txt" || fail "the app is not a privileged one"
# What only a privileged app is given, and Neon asks for
sed -n '/install permissions:/,/^ *User /p' "$OUT/package.txt" | grep "granted=false" | head -n 10 | tee -a "$log"

# And it runs: Home comes up and stays
adb shell cmd package set-home-activity "$PKG/$PKG.NeonHome" >> "$log" 2>&1
adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME 2>&1 | tr -d '\r' | tee -a "$log"
sleep 45
p=$(adb shell pidof "$PKG" | tr -d '\r')
[ -n "$p" ] && say "running as pid $p" || fail "the app does not run from /system/priv-app"
adb logcat -d -b crash 2>/dev/null | tr -d '\r' > "$OUT/crashes.txt"
grep -q "Process: $PKG," "$OUT/crashes.txt" && fail "the app crashed as a privileged one: $(grep -A 3 "Process: $PKG," "$OUT/crashes.txt" | head -n 4 | tr '\n' ' ' | cut -c1-400)"
[ -s "$OUT/FAILURES.txt" ] && exit 1
echo "::notice::Neon Tokyo OS booted as a privileged app: enforce=$(prop ro.control_privapp_permissions), pid $p, lines about missing permissions: $(grep -c . "$OUT/privapp-log.txt")"
exit 0
