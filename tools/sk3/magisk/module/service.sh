#!/system/bin/sh
# Runs after boot. Clears the boot-loop counter and makes Neon Home the Home screen.
MODDIR=${0%/*}
state=/data/adb/neon-os
log() { echo "$(date '+%F %T') $*" >> "$state/log"; }

until [ "$(getprop sys.boot_completed)" = "1" ]; do sleep 1; done
sleep 5
echo 0 > "$state/boots"

pkg=com.neontokyo.tv
if pm path "$pkg" > /dev/null 2>&1; then
  pm enable "$pkg/$pkg.NeonHome" > /dev/null 2>&1
  cmd package set-home-activity "$pkg/$pkg.NeonHome" > /dev/null 2>&1 && log "home -> Neon Home"
  cmd role add-role-holder android.app.role.HOME "$pkg" > /dev/null 2>&1
else
  log "Neon Tokyo missing, Home left alone"
fi

# Optional switches, one per line in /data/adb/neon-os/config (written by Neon's settings later):
#   ui4k=1   -> 3840x2160 UI at density 640 (only after the box shows a 4K framebuffer)
if grep -q '^ui4k=1' "$state/config" 2>/dev/null; then
  wm size 3840x2160 && wm density 640 && log "ui 4K density 640"
fi
