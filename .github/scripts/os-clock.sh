# Where a walk's time goes, sourced by os-4k.sh, os-motion.sh and os-health.sh before anything
# else: every pause and every word to the emulator is timed, and the walk ends with one table of
# it (clock.txt, and the job's log). A walk that has grown slow says there which step to look at,
# and how much of its time is only waiting.
CLOCK=$(mktemp)
_clock_at() { local n=$EPOCHREALTIME; n=${n/[.,]/}; echo "${n}"; }
_clock_note() { echo "$1 $(( $(_clock_at) - $2 ))" >> "$CLOCK"; }
sleep() {
  [ -n "${CLOCK_OFF:-}" ] && { command sleep "$@"; return; }
  local t r; t=$(_clock_at); command sleep "$@"; r=$?; _clock_note sleep "$t"; return $r
}
adb() {
  [ -n "${CLOCK_OFF:-}" ] && { command adb "$@"; return; }
  local t r k="$1"; t=$(_clock_at)
  case "$*" in
    *"input keyevent"*|*"input tap"*) k=keys ;;
    *screencap*) k=picture ;;
    *HoldKey*) k=held-key ;;
    *dumpsys*) k=dumpsys ;;
    *logcat*) k=logcat ;;
    *"am start"*|*"am broadcast"*) k=am ;;
    shell*) k=shell ;;
  esac
  command adb "$@"; r=$?; _clock_note "$k" "$t"; return $r
}
# (a word given a time limit goes round the function above: timed here)
timeout() {
  [ -n "${CLOCK_OFF:-}" ] && { command timeout "$@"; return; }
  local t r k=limited; t=$(_clock_at)
  case "$*" in *"input keyevent"*) k=keys ;; *dumpsys*) k=dumpsys ;; *screencap*) k=picture ;; esac
  command timeout "$@"; r=$?; _clock_note "$k" "$t"; return $r
}
CLOCK_FROM=$(_clock_at)
# clock_told <file>: the table, longest first
clock_told() {
  local all=$(( $(_clock_at) - CLOCK_FROM ))
  { echo "the walk took $((all / 1000000)) s; of them (kind, seconds, times):"
    awk '{ s[$1] += $2; n[$1]++ } END { for (k in s) printf "%s %.0f %d\n", k, s[k] / 1e6, n[k] }' "$CLOCK" | sort -k2 -rn | awk '{ printf "  %-9s %5d s  %5d x\n", $1, $2, $3 }'
  } | tee "$1"
  rm -f "$CLOCK"
}
