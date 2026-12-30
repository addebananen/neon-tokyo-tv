# Neon Tokyo OS install step (Magisk sources this with $MODPATH set).
SKIPUNZIP=0

ui_print "- Neon Tokyo OS"
model="$(getprop ro.product.model)"
case "$(getprop ro.board.platform)$(getprop ro.product.board)" in
  *rk3588*|*rk30sdk*) ;;
  *) ui_print "! Built for the Ugoos SK3 (RK3588). This is '$model'."; abort "! Not installed." ;;
esac
[ "$API" -eq 31 ] || ui_print "! Expected Android 12 (API 31), found API $API. Continuing, test carefully."

# Hide Ugoos apps listed in bloat.txt (Magisk overlays an empty dir; files on the box are untouched)
n=0
while read -r path; do
  case "$path" in ''|'#'*) continue ;; esac
  if [ -d "$path" ]; then
    mkdir -p "$MODPATH$path" && touch "$MODPATH$path/.replace" && n=$((n + 1))
  fi
done < "$MODPATH/bloat.txt"
ui_print "- $n stock apps hidden (see bloat.txt)"

# Deep Blue boot animation, in the size of the box's framebuffer (bootanimation doesn't scale)
phys="$(wm size 2>/dev/null | sed -n 's/^Physical size: //p')"
if [ -d "$MODPATH/bootanim" ]; then
  case "${phys#*x}" in 2160) pick=2160 ;; *) pick=1080 ;; esac
  if [ -f "$MODPATH/bootanim/$pick.zip" ]; then
    mkdir -p "$MODPATH/system/media"
    cp "$MODPATH/bootanim/$pick.zip" "$MODPATH/system/media/bootanimation.zip"
    ui_print "- Deep Blue boot animation (${pick}p, screen $phys)"
  fi
  rm -rf "$MODPATH/bootanim"
fi

set_perm_recursive "$MODPATH" 0 0 0755 0644
set_perm "$MODPATH/service.sh" 0 0 0755
set_perm "$MODPATH/post-fs-data.sh" 0 0 0755
set_perm "$MODPATH/action.sh" 0 0 0755
set_perm "$MODPATH/version.sh" 0 0 0755
mkdir -p /data/adb/neon-os
# (the way back to an earlier version; the app puts its own newer copy over it)
cp "$MODPATH/version.sh" /data/adb/neon-os/version.sh && chmod 755 /data/adb/neon-os/version.sh
ui_print "- Done. Reboot. Remove the module in Magisk to undo everything."
