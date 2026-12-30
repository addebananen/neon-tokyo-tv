# ui_dump <file on the emulator>: the screen's elements, written there as `uiautomator dump` writes
# them (UiDump.java says why not that one). Sourced by every walk once the emulator is up: the tool
# is built and sent over at once, since the watcher in the background asks for it too. Should it
# not build or not answer, the old way stands in.
UIDUMP=""
uidump_build() {
  local sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}" build tools jar
  build=$(mktemp -d)
  tools=$(ls -d "$sdk"/build-tools/* 2>/dev/null | sort -V | tail -1)
  jar=$(ls "$sdk"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1)
  javac -nowarn -source 8 -target 8 -cp "$jar" -d "$build" "$(dirname "${BASH_SOURCE[0]}")/UiDump.java" 2> "$build/log" &&
    "$tools/d8" --min-api 26 --lib "$jar" --output "$build" "$build"/*.class 2>> "$build/log" &&
    adb push "$build/classes.dex" /data/local/tmp/uidump.dex > /dev/null &&
    adb shell "CLASSPATH=/data/local/tmp/uidump.dex app_process /system/bin UiDump /sdcard/uidump-try.xml" >> "$build/log" 2>&1 &&
    { UIDUMP=1; rm -rf "$build"; return 0; }
  echo "::warning::the quick look at the screen (UiDump) did not work here, uiautomator stands in: $(grep -v '^Note\|^warning' "$build/log" | head -n 5 | tr '\n' ' ' | cut -c1-400)"
}
uidump_build
# One at a time: two at once and the second is turned away ("already registered", the speed critic,
# round 7). The last dump is taken away first, so a look that failed is never read as the one now
ui_dump() {
  local t r
  [ -n "${CLOCK:-}" ] && [ -z "${CLOCK_OFF:-}" ] && t=$(_clock_at)
  if [ -n "$UIDUMP" ]; then
    flock -w 25 /tmp/neon-uidump.lock timeout 20 adb shell "rm -f $1; CLASSPATH=/data/local/tmp/uidump.dex app_process /system/bin UiDump $1"
  else
    flock -w 25 /tmp/neon-uidump.lock timeout 25 adb shell "rm -f $1; timeout 20 uiautomator dump $1"
  fi
  r=$?
  [ -n "${t:-}" ] && _clock_note dump "$t"
  return $r
}
# words_of <file on the emulator>: the words of a look, on one line, for a step that missed some
words_of() { timeout 10 adb shell cat "$1" 2>/dev/null | grep -oE '(text|content-desc)="[^"]+"' | sed 's/^[a-z-]*="//; s/"$//' | awk '!seen[$0]++' | head -40 | tr '\n' '|' | cut -c1-500; }
# missed <where>: a step did not see the words it looked for. What the quick look says is in front,
# and what uiautomator says at the same moment: whether it was the page or the look that was wrong
missed() {
  echo "missed at $1, the quick look says: $(ui_dump /sdcard/ui-a.xml 2>&1 | tr '\n' ' ' | cut -c1-200) $(words_of /sdcard/ui-a.xml)"
  timeout 25 adb shell "rm -f /sdcard/ui-b.xml; timeout 20 uiautomator dump /sdcard/ui-b.xml" > /dev/null 2>&1
  echo "missed at $1, uiautomator says: $(words_of /sdcard/ui-b.xml)"
  echo "missed at $1, the app's last words: $(adb logcat -d -t 400 2>/dev/null | grep -E " Neon[A-Za-z]*[ :]| HandoffOpen" | tail -n 8 | cut -c34-170 | tr '\n' '|')"
}
