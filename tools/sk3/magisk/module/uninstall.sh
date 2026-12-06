#!/system/bin/sh
# Magisk runs this when the module is removed: put Home and the display back to stock.
wm size reset; wm density reset
pm disable com.neontokyo.os/com.neontokyo.os.NeonHome > /dev/null 2>&1
[ -f /data/adb/neon-os/afr-off ] && pm enable com.ugoos.afr > /dev/null 2>&1
rm -rf /data/adb/neon-os
