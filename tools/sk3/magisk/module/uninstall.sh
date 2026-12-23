#!/system/bin/sh
# Magisk runs this when the module is removed, early in the boot (post-fs-data), before Android's
# own services are up: `wm` and `pm` can't work yet. So it leaves a one-time script in Magisk's
# service.d that puts Home and the display back once the box has booted, then deletes itself.
undo=/data/adb/service.d/neon-os-undo.sh
mkdir -p /data/adb/service.d
afr=""
[ -f /data/adb/neon-os/afr-off ] && afr="pm enable com.ugoos.afr > /dev/null 2>&1"
airscreen=""
[ -f /data/adb/neon-os/airscreen-off ] && airscreen="pm enable com.ionitech.airscreen > /dev/null 2>&1"
cat > "$undo" <<UNDO
#!/system/bin/sh
# Neon Tokyo OS was removed: the box back as it was (runs once, then deletes itself)
until [ "\$(getprop sys.boot_completed)" = "1" ]; do sleep 2; done
sleep 5
wm size reset
wm density reset
pkg=com.neontokyo.os
# An update of the OS app installed over the system copy stays on /data as an ordinary app:
# it keeps its data but no longer answers the Home button
if pm path "\$pkg" > /dev/null 2>&1; then
  pm disable "\$pkg/\$pkg.NeonHome" > /dev/null 2>&1
  cmd role remove-role-holder android.app.role.HOME "\$pkg" > /dev/null 2>&1
fi
$afr
$airscreen
rm -f /data/local/tmp/neon-siri-loop.sh
rm -f "\$0"
UNDO
chmod 755 "$undo"
rm -rf /data/adb/neon-os
