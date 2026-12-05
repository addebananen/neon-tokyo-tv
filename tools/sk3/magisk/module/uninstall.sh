#!/system/bin/sh
# Magisk runs this when the module is removed: put Home and the display back to stock.
wm size reset; wm density reset
pm disable com.neontokyo.tv/com.neontokyo.tv.NeonHome > /dev/null 2>&1
rm -rf /data/adb/neon-os
