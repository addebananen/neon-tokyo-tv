#!/system/bin/sh
# Boot-loop guard: three boots in a row that never reach the home screen switch the module off,
# so the box comes back as stock Ugoos on the fourth boot. service.sh clears the counter.
MODDIR=${0%/*}
state=/data/adb/neon-os
mkdir -p "$state"
count=$(cat "$state/boots" 2>/dev/null || echo 0)
count=$((count + 1))
echo "$count" > "$state/boots"
if [ "$count" -ge 3 ]; then
  touch "$MODDIR/disable"
  echo "0" > "$state/boots"
  echo "$(date) disabled after 3 failed boots" >> "$state/log"
fi
