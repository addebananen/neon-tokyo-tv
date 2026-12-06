#!/system/bin/sh
# Runs after boot. Clears the boot-loop counter and makes Neon Home the Home screen.
MODDIR=${0%/*}
state=/data/adb/neon-os
log() { echo "$(date '+%F %T') $*" >> "$state/log"; }

until [ "$(getprop sys.boot_completed)" = "1" ]; do sleep 1; done
sleep 5
echo 0 > "$state/boots"

pkg=com.neontokyo.os
if pm path "$pkg" > /dev/null 2>&1; then
  pm enable "$pkg/$pkg.NeonHome" > /dev/null 2>&1
  cmd package set-home-activity "$pkg/$pkg.NeonHome" > /dev/null 2>&1 && log "home -> Neon Home"
  cmd role add-role-holder android.app.role.HOME "$pkg" > /dev/null 2>&1
else
  log "Neon Tokyo missing, Home left alone"
fi

# Neon is laid out for 960x540 dp, like Google TV (1080p at density 320). Ugoos ships density 240,
# which would shrink every screen, so match the UI size: 1080p -> 320, 2160p -> 640. Use the size the
# UI really gets: a TV framework cap (config_maxUiWidth) or a forced size shows up as "Override size",
# and density 640 on a 1080p-capped UI would make everything twice too big.
phys="$(wm size | sed -n 's/^Override size: //p')"
[ -n "$phys" ] || phys="$(wm size | sed -n 's/^Physical size: //p')"
h="${phys#*x}"
case "$h" in
  2160) want=640 ;;
  1080) want=320 ;;
  *) want="" ;;
esac
if [ -n "$want" ] && ! grep -q '^density=stock' "$state/config" 2>/dev/null; then
  [ "$(wm density | sed -n 's/^Override density: //p')" = "$want" ] || { wm density "$want" && log "density $want for $phys"; }
fi

# Optional switches, one per line in /data/adb/neon-os/config (Neon's settings will write them):
#   ui4k=1         -> 3840x2160 UI at density 640 (only once the box shows a 4K framebuffer)
#   density=stock  -> leave Ugoos' density alone
#   afr=neon       -> Neon owns the HDMI mode: Ugoos' AFR service off (it sticks on 24 Hz after DV);
#                     without it Ugoos' AFR switches and Neon only takes the mode back after a film
if grep -q '^ui4k=1' "$state/config" 2>/dev/null; then
  wm size 3840x2160 && wm density 640 && log "ui 4K density 640"
fi
afr=com.ugoos.afr
if grep -q '^afr=neon' "$state/config" 2>/dev/null; then
  pm list packages -e | grep -q "package:$afr\$" && pm disable "$afr" > /dev/null 2>&1 && touch "$state/afr-off" && log "ugoos afr off, neon owns hdmi mode"
elif [ -f "$state/afr-off" ]; then
  pm enable "$afr" > /dev/null 2>&1 && rm -f "$state/afr-off" && log "ugoos afr back on"
fi

# Siri Remote: the bridge runs as the shell user from boot, no Shizuku and no PC. The loop finds
# the APK again each time (an app update moves it) and restarts the bridge 2 s after a crash;
# exit 3 (already running) and 4 (stopped in Neon's settings) end it. siri=off in config skips it.
if pm path "$pkg" > /dev/null 2>&1 && ! grep -q '^siri=off' "$state/config" 2>/dev/null; then
  su 2000 -c "cd /data/local/tmp; setsid sh -c 'while :; do CLASSPATH=\$(pm path $pkg | head -1 | cut -d: -f2) app_process /system/bin com.lumera.app.siri.SiriBridge $pkg; c=\$?; [ \$c -eq 3 ] || [ \$c -eq 4 ] && break; echo bridge exited \$c, restarting; sleep 2; done' > /data/local/tmp/neon-siri.log 2>&1 < /dev/null &" \
    && log "siri bridge started (shell user)"
fi
