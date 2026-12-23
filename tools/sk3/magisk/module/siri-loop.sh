#!/system/bin/sh
# The Siri Remote bridge as the shell user (started by service.sh). Finds the APK again each time
# (an app update moves it) and restarts the bridge after a crash: 2 s at first, then longer after
# each quick failure, up to a minute (a bridge that can't start doesn't spin every 2 s all day);
# a run that lasted a minute or more counts as healthy again. Exit 3 (already running) and 4
# (stopped in Neon's settings) end it. The log (neon-siri.log beside it) is kept under 256 KB.
# A second word "keys" runs it with no remote: only the phone's keys and typing (siri=off).
pkg="$1"
mode="$2"
log=/data/local/tmp/neon-siri.log
wait=2
while :; do
  start=$(cut -d. -f1 /proc/uptime)
  CLASSPATH=$(pm path "$pkg" | head -n 1 | cut -d: -f2) app_process /system/bin com.lumera.app.siri.SiriBridge "$pkg" $mode
  c=$?
  { [ $c -eq 3 ] || [ $c -eq 4 ]; } && break
  ran=$(( $(cut -d. -f1 /proc/uptime) - start ))
  if [ "$ran" -ge 60 ]; then wait=2; else wait=$((wait * 2)); [ "$wait" -gt 60 ] && wait=60; fi
  [ "$(stat -c %s "$log" 2>/dev/null || echo 0)" -gt 262144 ] && : > "$log"
  echo "$(date '+%F %T') bridge exited $c after ${ran}s, again in ${wait}s"
  sleep "$wait"
done
