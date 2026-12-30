#!/system/bin/sh
# Runs after boot. Clears the boot-loop counter and makes Neon Home the Home screen.
MODDIR=${0%/*}
state=/data/adb/neon-os
log() { echo "$(date '+%F %T') $*" >> "$state/log"; }
# (the log kept to its last 400 lines)
[ "$(stat -c %s "$state/log" 2>/dev/null || echo 0)" -gt 131072 ] && { tail -n 400 "$state/log" > "$state/log.new" && mv "$state/log.new" "$state/log"; }

until [ "$(getprop sys.boot_completed)" = "1" ]; do sleep 1; done
sleep 5

# The UI's size and density first, before Neon Home is put on the screen: set after it, the first
# boot's first Home was rebuilt at once, a second glass and a second read of the film's depth
# (the speed critic, round 9). The switches (ui4k=1, density=stock) are described below.
# (only when not so already: each change rebuilds every screen, Home's included; the 4K size
# first, so the density below reads it and finds 640 already)
# (and only on a 4K framebuffer: on a 1080p one a 4K UI is drawn at four times the pixels and
# scaled down, every frame; an earlier boot's 4K size is taken back there, the speed critic, round 10)
if grep -q '^ui4k=1' "$state/config" 2>/dev/null; then
  fb="$(wm size | sed -n 's/^Physical size: //p')"
  if [ "$fb" = "3840x2160" ]; then
    [ "$(wm size | sed -n 's/^Override size: //p')" = "3840x2160" ] || { wm size 3840x2160 && log "ui 4K"; }
    [ "$(wm density | sed -n 's/^Override density: //p')" = "640" ] || { wm density 640 && log "ui 4K density 640"; }
  else
    log "ui 4K asked, but the framebuffer is ${fb:-not told}: the UI keeps its own size"
    [ "$(wm size | sed -n 's/^Override size: //p')" = "3840x2160" ] && wm size reset && log "ui 4K size taken back for the ${fb:-unknown} framebuffer"
  fi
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


pkg=com.neontokyo.os
if pm path "$pkg" > /dev/null 2>&1; then
  pm enable "$pkg/$pkg.NeonHome" > /dev/null 2>&1
  cmd package set-home-activity "$pkg/$pkg.NeonHome" > /dev/null 2>&1 && log "home -> Neon Home"
  cmd role add-role-holder android.app.role.HOME "$pkg" > /dev/null 2>&1
else
  log "Neon Tokyo missing, Home left alone"
fi

# Neon Home on the screen now (first boot after the install, or after a boot that gave Home to
# the box's own launcher): the system started that launcher before the alias was on
top="$(dumpsys activity activities 2>/dev/null | grep -m 1 -E 'mResumedActivity|ResumedActivity:')"
case "$top" in
  *"$pkg"*) ;;
  *launcher3*|*Launcher3*|*tv.settings*|*ugoos*|*Ugoos*|"") am start -a android.intent.action.MAIN -c android.intent.category.HOME > /dev/null 2>&1 && log "Home brought up over: ${top##* }" ;;
esac

# Boot guard, second half: a boot counts as good once Neon Home has really been on the screen
# (the app writes this boot's id in its files the first time Home comes up), or after 10 minutes
# in which it never crashed. A Home that crashes over and over (3 crashes, from 90 s on: Java,
# native, or not answering before it ever came up) is not a good boot: the box's own launcher takes the Home
# button for this boot, so the box stays usable, and the counter stays: three such boots in a row
# switch the module off. The watch goes on for the whole 10 minutes after Home came up as well: a
# Home that crashes over and over once up gets the same hand-back (the boot itself was good).
(
  data="$(dumpsys package "$pkg" 2>/dev/null | sed -n 's/^ *dataDir=//p' | head -n 1)"
  [ -n "$data" ] || data="/data/user/0/$pkg"
  boot="$(cat /proc/sys/kernel/random/boot_id)"
  waited=0
  up=""
  # A version put on just before this boot is on trial; one put on later has its own watch
  # (version.sh), and this one leaves it alone
  trial="$(cat "$state/trial" 2>/dev/null)"
  on_trial() { [ -n "$trial" ] && [ "$(cat "$state/trial" 2>/dev/null)" = "$trial" ]; }
  while [ "$waited" -lt 600 ]; do
    if [ -z "$up" ] && [ "$(cat "$data/files/home-ok" 2>/dev/null)" = "$boot" ]; then
      up=$waited
      echo 0 > "$state/boots"
      log "Neon Home came up (${waited}s after the checks began)"
    fi
    # (by process, not by line: a fault in a thread the box lives through is logged as a crash too,
    # and three of those in one Home that never went away are no loop)
    java=$(logcat -b crash -d 2>/dev/null | sed -n "s/.*Process: $pkg, PID: \([0-9]*\).*/\1/p" | sort -u | grep -c .)
    native=$(logcat -b crash -d 2>/dev/null | grep -c ">>> $pkg <<<")
    anr=$(logcat -b events -d 2>/dev/null | grep "am_anr" | grep -c "$pkg")
    # (a Home that came up and then did not answer for a while counts only its crashes: its first
    # minutes share the box with the speed compile below, and a Wait answered is no loop)
    [ -n "$up" ] && anr=0
    crashes=$((java + native + anr))
    # A version put on just before this boot (an update, or an earlier one gone back to) is on
    # trial: when it is the one crashing, the version before it comes back instead
    if [ "$crashes" -ge 3 ] && on_trial && sh "$state/version.sh" undo; then
      echo 0 > "$state/boots"
      log "the version on trial crashed $crashes times (java $java, native $native): the one before it is back"
      exit 0
    fi
    # (one that died is started again at once rather than when "keeps stopping" is answered)
    on_trial && sh "$state/version.sh" nudge > /dev/null 2>&1
    if [ "$waited" -ge 90 ] && [ "$crashes" -ge 3 ]; then
      pm disable "$pkg/$pkg.NeonHome" > /dev/null 2>&1
      cmd role remove-role-holder android.app.role.HOME "$pkg" > /dev/null 2>&1
      # Stopped for this boot: its overlay service and boot receivers started the crashing process
      # again and again, with "keeps stopping" over the box's own launcher. The next boot's Home
      # start (above) lifts the stop, and the app turns its overlay back on by itself.
      am force-stop "$pkg" > /dev/null 2>&1
      am start -a android.intent.action.MAIN -c android.intent.category.HOME > /dev/null 2>&1
      if [ -n "$up" ]; then
        log "Neon Home came up but then crashed $crashes times (java $java, native $native, not answering $anr): the box's own launcher has Home for this boot"
      else
        log "Neon Home crashed $crashes times (java $java, native $native, not answering $anr) and never came up: the box's own launcher has Home for this boot (boots=$(cat "$state/boots"))"
      fi
      exit 0
    fi
    # (every 5 s until Home is up, then every 15 s: three log reads a turn for ten minutes)
    step=5
    [ -n "$up" ] && step=15
    sleep "$step"
    waited=$((waited + step))
  done
  # (ten minutes without a crash loop: a version on trial has passed it)
  on_trial && rm -f "$state/trial"
  [ -n "$up" ] && exit 0
  echo 0 > "$state/boots"
  log "Neon Home not seen in 10 min, but no crash: boot counted as good"
) &

# Compiled ahead of time once per installed version: a system app otherwise only gets 'verify'
# and runs interpreted/JIT until the nightly maintenance, which a box that never sleeps may never
# run. 'speed' (everything, as AOSP does for SystemUI and the launcher): Home is the whole TV.
# After an in-app update the APK's path or time changes, so it is compiled again at the next
# boot (and by the app itself, where root is already granted).
# One compile at a time: the app asks for one itself after an in-app update (SpeedCompile), and the
# two ran side by side on all eight cores as the film started (the speed critic, round 6). A lock
# left by the last boot is stale by now. On the little cores (RK3588: 0-3 are the Cortex-A55s),
# two threads: Home and the film keep the big ones. No -f: a version already compiled is skipped.
(
  rmdir "$state/compiling" 2>/dev/null
  sleep 60
  apk="$(pm path "$pkg" 2>/dev/null | head -n 1 | cut -d: -f2)"
  [ -n "$apk" ] || exit 0
  id="$apk $(stat -c %Y "$apk" 2>/dev/null)"
  [ "$(cat "$state/compiled" 2>/dev/null)" = "$id" ] && exit 0
  mkdir "$state/compiling" 2>/dev/null || { log "compile left to the app's own, already running"; exit 0; }
  th="$(getprop dalvik.vm.dex2oat-threads)"; cs="$(getprop dalvik.vm.dex2oat-cpu-set)"
  # (put back however this ends)
  trap 'setprop dalvik.vm.dex2oat-threads "$th"; setprop dalvik.vm.dex2oat-cpu-set "$cs"; rmdir "$state/compiling" 2>/dev/null' EXIT HUP INT TERM
  setprop dalvik.vm.dex2oat-threads 2; setprop dalvik.vm.dex2oat-cpu-set 0,1,2,3
  out="$(cmd package compile -m speed "$pkg" 2>&1 | tail -n 1)"
  log "compiled $pkg (speed, little cores): $out"
  case "$out" in *Success*) echo "$id" > "$state/compiled" ;; esac
) &

# Optional switches, one per line in /data/adb/neon-os/config (Neon's settings will write them):
#   ui4k=1         -> 3840x2160 UI at density 640 (only once the box shows a 4K framebuffer; set at the top)
#   density=stock  -> leave Ugoos' density alone (at the top)
#   airplay=neon   -> the box's own AirPlay is the only one: the preinstalled AirScreen app off, so an
#                     iPhone's Screen Mirroring lists one receiver and port 7000 stays free
#   miracast=neon  -> an Android phone's Smart View lists the box's own receiver as "Neon Tokyo" (the
#                     Wi-Fi Direct name; the name it had is read first and given back without the line)
#   afr=neon       -> Neon owns the HDMI mode: Ugoos' AFR service off (it sticks on 24 Hz after DV);
#                     without it Ugoos' AFR switches and Neon only takes the mode back after a film
afr=com.ugoos.afr
if grep -q '^afr=neon' "$state/config" 2>/dev/null; then
  pm list packages -e | grep -q "package:$afr\$" && pm disable "$afr" > /dev/null 2>&1 && touch "$state/afr-off" && log "ugoos afr off, neon owns hdmi mode"
elif [ -f "$state/afr-off" ]; then
  pm enable "$afr" > /dev/null 2>&1 && rm -f "$state/afr-off" && log "ugoos afr back on"
fi
airscreen=com.ionitech.airscreen
if grep -q '^airplay=neon' "$state/config" 2>/dev/null; then
  pm list packages -e | grep -q "package:$airscreen\$" && pm disable-user --user 0 "$airscreen" > /dev/null 2>&1 && touch "$state/airscreen-off" && log "airscreen off, neon's own airplay is the receiver"
elif [ -f "$state/airscreen-off" ]; then
  pm enable "$airscreen" > /dev/null 2>&1 && rm -f "$state/airscreen-off" && log "airscreen back on"
fi
if grep -q '^miracast=neon' "$state/config" 2>/dev/null; then
  was=$(settings get global wifi_p2p_device_name 2>/dev/null)
  if [ "$was" != "Neon Tokyo" ]; then
    [ -f "$state/p2p-name-was" ] || printf '%s\n' "$was" > "$state/p2p-name-was"
    settings put global wifi_p2p_device_name "Neon Tokyo" && log "wi-fi direct name Neon Tokyo (was $was)"
  fi
elif [ -f "$state/p2p-name-was" ]; then
  was=$(cat "$state/p2p-name-was")
  if [ -z "$was" ] || [ "$was" = "null" ]; then settings delete global wifi_p2p_device_name > /dev/null 2>&1
  else settings put global wifi_p2p_device_name "$was"; fi
  rm -f "$state/p2p-name-was" && log "wi-fi direct name given back"
fi

# Siri Remote: the bridge runs as the shell user from boot, no Shizuku and no PC. The loop finds
# the APK again each time (an app update moves it) and restarts the bridge 2 s after a crash;
# exit 3 (already running) and 4 (stopped in Neon's settings) end it. siri=off in config starts it
# with no remote ("keys"): no Bluetooth, only the phone's arrows and typing in every app.
# (siri-loop.sh: waits longer after each quick failure, up to a minute, and keeps its log small)
if pm path "$pkg" > /dev/null 2>&1; then
  mode=""; grep -q '^siri=off' "$state/config" 2>/dev/null && mode="keys"
  cp "$MODDIR/siri-loop.sh" /data/local/tmp/neon-siri-loop.sh && chown 2000:2000 /data/local/tmp/neon-siri-loop.sh && chmod 755 /data/local/tmp/neon-siri-loop.sh
  su 2000 -c "cd /data/local/tmp; setsid sh /data/local/tmp/neon-siri-loop.sh $pkg $mode >> /data/local/tmp/neon-siri.log 2>&1 < /dev/null &" \
    && log "siri bridge started (shell user${mode:+, phone keys only})"
fi
