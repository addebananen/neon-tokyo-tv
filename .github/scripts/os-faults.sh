# The OS app's own words of a fault it lived through (OsSurvive, OsHealth.guard), for every pass:
# sourced by os-4k.sh and os-motion.sh once the app is installed. Only the health pass counted them
# (the speed critic, round 13): a coroutine that failed in the player, in Live TV or in YouTube went
# through the other parts green. Followed from the start, as the steps clear the log as they go.
faults_follow() {
  (
    while :; do
      adb logcat -v threadtime -T 1 -s NeonHealth:W NeonFocus:I
      sleep 2
    done >> "$OUT/faults.txt" 2> /dev/null < /dev/null
  ) &
  FAULTS_PID=$!
}

# Fails the pass on each kind caught, once with its first line of the app's own code
faults_judge() {
  kill "$FAULTS_PID" 2> /dev/null
  local n
  n=$(grep -c "NeonHealth: CAUGHT in " "$OUT/faults.txt" 2> /dev/null || true)
  if [ "${n:-0}" -gt 0 ]; then
    fail "the OS lived through $n fault(s) nobody caught: $(grep -A 12 "NeonHealth: CAUGHT in " "$OUT/faults.txt" \
      | sed 's/.*NeonHealth: //' | grep -E "^CAUGHT in |Exception|Error|at com\.lumera\." | awk '!seen[$0]++' | head -n 6 | tr '\n' ' ' | cut -c1-700) (faults.txt)"
  fi
  n=$(grep "NeonHealth: focus asked of" "$OUT/faults.txt" 2> /dev/null | sed 's/.* at //' | sort -u)
  [ -n "$n" ] && echo "::warning::focus asked of what isn't on the screen, dropped: $(echo "$n" | head -n 5 | tr '\n' ' ')"
  return 0
}
