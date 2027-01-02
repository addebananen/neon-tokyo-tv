# Neon Tokyo OS 4K pass, part h: Home's Control Center with Now Playing, and other apps'
# notifications as banners and in the Control Center (the Home & Control Center thread's own part).
# os-4k.sh sources this for part h after its setup (the emulator at 3840x2160 and density 640, the
# app installed, the log cleared); its helpers (shot, glass_caught_up, fail) and $OUT/$PKG are set.
# (every start holds the sea at its plain night: New Year's fireworks took the software emulator 15
# to 50 s behind, and shots showed the step before, run 1040; the looks themselves are part a3's)
step=150
h_log="$OUT/home-cc.txt"
: > "$h_log"
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tide night > /dev/null 2>&1
sleep 14
shot h-home

# The notification listener (Now Playing reads the players' media sessions through it, and other
# apps' notifications come through it): on the box the OS app turns it on itself, as a priv-app
# may; here the shell does
adb shell cmd notification allow_listener "$PKG/com.lumera.app.launcher.NowPlayingListener" >> "$h_log" 2>&1
adb shell settings put secure enabled_accessibility_services "$PKG/com.lumera.app.overlay.NeonOverlayService"
adb shell settings put secure accessibility_enabled 1
for _ in $(seq 1 30); do adb logcat -d -s NeonOverlay:I | grep -q Connected && break; sleep 1; done
sleep 3

H_DEVICES="AirPods Pro,Erika AirPods,JBL Flip 6"
# hcc <page> [what plays: music|video] [the button in focus]: the Control Center opened fresh by
# broadcast (keys from adb never reach an accessibility filter), with the same stand-in headphones
hcc() { adb shell am broadcast -a com.neontokyo.tv.OVERLAY --es show "$1" --es devices "'$H_DEVICES'" ${2:+--es nowplaying "$2"} ${3:+--es focus "$3"} > /dev/null 2>&1; }
hoff() { adb shell am broadcast -a com.neontokyo.tv.OVERLAY --es show off > /dev/null 2>&1; sleep 3; }
# The remote inside the open Control Center, by broadcast
hkey() { local k; for k in "$@"; do adb shell am broadcast -a com.neontokyo.tv.OVERLAY --es show control:key --es key "$k" > /dev/null 2>&1; sleep 1; done; }
h_drawn() { adb logcat -d -s ControlCenter:I | grep -c "drawn"; }
# Until the panel says it was drawn after <count> (at most 20 s), then <s> more for the software GPU
h_wait() { local _; for _ in $(seq 1 40); do [ "$(h_drawn)" -gt "$1" ] && break; sleep 0.5; done; sleep "${2:-8}"; glass_caught_up 20 > /dev/null || true; }
# Plain screencaps (a uiautomator dump takes Accessibility over and drops the overlay service)
# (never the system's "isn't responding" dialog: run 51263086107 caught it over the YouTube shelf;
# the watcher answers it with Wait, so the shot waits for it to go, and takes itself again if it
# came up meanwhile)
h_calm() { local w; for w in $(seq 1 15); do anr_up || return 0; sleep 2; done; }
h_shot() {
  step=$((step + 1))
  local f; f="$OUT/$(printf "%02d-%s" "$step" "$1").png"
  anr_up && { h_calm; sleep 3; }
  adb exec-out screencap -p > "$f"
  if anr_up; then h_calm; sleep 3; adb exec-out screencap -p > "$f"; echo "step $1 (again, after the system's dialog)"; else echo "step $1"; fi
}
h_open() { local d0; d0=$(h_drawn); hcc "$@"; H_ARGS=("$@"); H_AT=$(date +%s); h_wait "$d0" 10; }
# The Control Center puts itself away after 45 s with no key (IDLE_MS), as it should; the software
# GPU's waits and a 4K screencap can use them all before the walk's first key (run 51421703349:
# 50 s after the video page opened, OK and Sound output met Home). Opened again, quickly, when
# the next key would come within 10 s of that close. (On an emulator set for slow hardware, x3
# here, the close waits as many times longer, OsHealth.patience: run 749's keys took over 45 s
# each and met Home)
h_idle=45; case "${tm:-}" in [2-9]) h_idle=$((45 * tm)) ;; esac
h_fresh() { local d0; [ $(( $(date +%s) - ${H_AT:-0} )) -lt $((h_idle - 10)) ] && return 0; echo "the Control Center opened again: $(( $(date +%s) - H_AT )) s since it opened, its idle close is $h_idle s"; d0=$(h_drawn); hcc "${H_ARGS[@]}"; H_AT=$(date +%s); for _ in $(seq 1 40); do [ "$(h_drawn)" -gt "$d0" ] && break; sleep 0.5; done; sleep 3; }

# (in two pieces: h1 the Control Center, notifications and the switcher, h2 the shelves and the
# widgets on Home. Together they took 41 minutes, and on a slow machine more than the hour a part has)
if piece h1; then
# One opening that is not shot (the first one in part c said it was drawn yet showed Home alone)
d0=$(h_drawn); hcc control:main; h_wait "$d0" 4; hoff

# Now Playing: a song heads the Control Center as a wide tile (cover, title, who and where, time)
h_open control:main music
h_shot cc-now-music
hoff
# A video (YouTube's 16:9 picture), the tile in focus
h_open control:main video NowPlaying
h_shot cc-now-video-focus
hoff
# Its own page: the cover large, the time line, the buttons (a song skips, a long video steps 10 s)
h_open control:playing music
h_shot cc-playing-music
hoff
h_open control:playing video
h_shot cc-playing-video
# OK on play/pause pauses it (the stand-in pauses as a real player would)
h_fresh
hkey DPAD_CENTER; sleep 4
h_shot cc-playing-video-paused
# Down to "Sound output", OK: the Sound page; Back comes back to Now Playing on that row
h_fresh
hkey DPAD_DOWN DPAD_DOWN; sleep 3
h_shot cc-playing-sound-focus
# (the shot alone can outlast the idle close here, run 752: opened again, the row found again)
h_at0=$H_AT; h_fresh; [ "$H_AT" = "$h_at0" ] || { hkey DPAD_DOWN DPAD_DOWN; sleep 3; }
hkey DPAD_CENTER; sleep 6
h_shot cc-playing-sound-page
hkey BACK; sleep 5
h_shot cc-playing-back
hoff
# Up from the buttons gives the time line the focus (it grows, its place gets a knob); Right
# steps 10 s ahead each time, as tvOS's scrubber does
h_open control:playing video
hkey DPAD_UP; sleep 6
h_shot cc-playing-scrub
hkey DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT; sleep 3
h_shot cc-playing-scrubbed
hoff
# The app's own buttons flank the transport (YouTube Music's shuffle and like here): Right twice
# from play/pause onto the like, OK sends it to the app (the stand-in fills its heart)
h_open control:playing music
hkey DPAD_RIGHT DPAD_RIGHT DPAD_CENTER; sleep 3
h_shot cc-playing-liked
# Down onto the song's "Up next" line, OK: the app's queue; Down, OK: that song plays and the page
# of what plays comes back
hkey DPAD_LEFT DPAD_LEFT DPAD_DOWN; sleep 2
hkey DPAD_CENTER; sleep 5
h_shot cc-playing-queue
hkey DPAD_DOWN DPAD_CENTER; sleep 5
h_shot cc-playing-queued
hoff
# (the whole walk's lines: its last 16 alone lost the first play/pause and Sound output once the
# merged code logged a few more lines on the way, run 51412771373)
adb logcat -d -s ControlCenter:I | grep -E "now playing|open " | tail -n 120 >> "$h_log"
grep -q "now playing: Scrub" "$h_log" || fail "Now Playing: Up never gave the time line the focus"
grep -q "now playing: seek ahead" "$h_log" || fail "Now Playing: Right on the time line never stepped ahead"
grep -q "now playing: Like" "$h_log" || fail "Now Playing: OK on the app's own like button did nothing"
grep -q "now playing: queue Last Train to Odaiba" "$h_log" || fail "Now Playing: a song picked from Up next did not play"
grep -q "now playing: Play" "$h_log" || fail "Now Playing: OK on play/pause did nothing"
grep -q "now playing: Sound" "$h_log" || fail "Now Playing: OK on Sound output did nothing"

# Other apps' notifications: one comes as the box's own banner with the app's icon, and every one
# stays in the Control Center's notifications (the shell posts them here, so the app is "Shell")
adb shell am broadcast -a com.neontokyo.tv.OVERLAY --es show banner:hold --es ms 25000 > /dev/null 2>&1
b0=$(adb logcat -d -s OsBanner:I | grep -c "drawn")
adb shell "cmd notification post -t 'Download finished' nt-dl 'Dune: Part Two is ready to watch offline'" >> "$h_log" 2>&1
for _ in $(seq 1 50); do [ "$(adb logcat -d -s OsBanner:I | grep -c "drawn")" -gt "$b0" ] && break; sleep 0.5; done
sleep 5
h_shot banner-app
adb logcat -d -s OsAppNotices:I | tail -n 4 >> "$h_log"
adb logcat -d -s OsAppNotices:I | grep -q "kept from com.android.shell" || fail "an app's notification never reached the notices ($(adb shell cmd notification list 2>/dev/null | tr -d '\r' | tr '\n' ' ' | cut -c1-200))"
sleep 22
adb shell "cmd notification post -t 'New episode' nt-ep 'The Bear: season 4 is out now, all ten episodes in 4K with Dolby Atmos'" >> "$h_log" 2>&1
sleep 4
# (then one of the box's own: headphones connecting; their notice opens the Sound page)
adb shell am broadcast -a com.neontokyo.tv.OVERLAY --es show banner --es devices "'AirPods Pro'" > /dev/null 2>&1
sleep 27
adb shell am broadcast -a com.neontokyo.tv.OVERLAY --es show banner:hold --es ms 0 > /dev/null 2>&1
h_open control:main
h_shot cc-main-with-notices
hoff
h_open control:notices
h_shot cc-notices-apps
# OK on the headphones (behind the two nobody has read, since h17): the Sound page
h_fresh
hkey DPAD_DOWN; sleep 2; hkey DPAD_DOWN; sleep 2
hkey DPAD_CENTER; sleep 6
h_shot cc-notice-opened
hoff
adb logcat -d -s ControlCenter:I | grep "notice " | tail -n 4 >> "$h_log"
grep -q "notice AirPods Pro -> Sound" "$h_log" || fail "notifications: OK on the headphones' notice did not open the Sound page"
adb logcat -d -s OsAppNotices:I | tail -n 8 >> "$h_log"
adb shell cmd notification list >> "$h_log" 2>&1

# A notice's own buttons: Right from a notice into them; OK on Clear takes just that one away
h_open control:notices
# (the first is the newest one to read, "New episode")
sleep 6
# (an app's notice in focus: its app's name and time over the title, all its words under it)
h_shot cc-notice-focused
# (Right: Open first, as the row's arrow said; Right again onto Clear)
hkey DPAD_RIGHT
sleep 3
h_shot cc-notice-chips
hkey DPAD_RIGHT
sleep 2
hkey DPAD_CENTER; sleep 3
# (its place says "Notification cleared" with Undo while the focus stays on it; OK brings it back)
h_shot cc-notice-cleared
hkey DPAD_CENTER; sleep 3
h_shot cc-notice-undone
hoff
adb logcat -d -s ControlCenter:I | grep "notice cleared\|notice restored" | tail -n 2 >> "$h_log"
grep -q "notice cleared New episode" "$h_log" || fail "notifications: Clear on a notice did not take it away"
grep -q "notice restored New episode" "$h_log" || fail "notifications: Undo did not bring the cleared notice back"

# Under the notices, each app's banners on or off: the shell's turned off, its next one comes in
# quietly (kept in the list, no banner)
h_open control:notices
hkey DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN
sleep 3
h_shot cc-notices-banners
hkey DPAD_CENTER; sleep 3
h_shot cc-notices-banners-off
hoff
adb logcat -d -s ControlCenter:I | grep "banners " | tail -n 2 >> "$h_log"
grep -q "banners off for com.android.shell" "$h_log" || fail "notifications: the app's banner switch did not turn its banners off"
adb shell "cmd notification post -t 'Quiet one' nt-q 'This one comes in without a banner'" >> "$h_log" 2>&1
sleep 6
adb logcat -d -s OsAppNotices:I | grep "Quiet one" | tail -n 1 >> "$h_log"
if adb logcat -d -s OsAppNotices:I | grep "kept from com.android.shell: Quiet one" | grep -q "(banner)"; then
  fail "notifications: an app with its banners off still showed one"
fi

# Clear all can be taken back: the top of the list says what went, with Undo, the focus on it
# (Down to the foot, the last app's switch, then Up onto Clear all)
h_open control:notices
hkey DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_UP
sleep 2
hkey DPAD_CENTER; sleep 4
h_shot cc-notices-cleared-all
hkey DPAD_CENTER; sleep 4
h_shot cc-notices-restored-all
hoff
adb logcat -d -s ControlCenter:I | grep "notices cleared\|notices restored" | tail -n 2 >> "$h_log"
grep -q "notices cleared" "$h_log" || fail "notifications: Clear all did not clear them"
grep -q "notices restored" "$h_log" || fail "notifications: Undo did not bring back what Clear all took"

# A picked output answers on the page itself: the tick and "Connecting..." at the press, then it is
# there (the stand-ins take 14 s, so the shot catches them on their way once the software GPU has drawn it); the front page's large tile says it too
h_open control:audio
hkey DPAD_DOWN DPAD_CENTER
sleep 6
h_shot cc-sound-connecting
sleep 16
h_shot cc-sound-connected
hkey BACK; sleep 3
h_shot cc-sound-tile
hoff
# The round buttons are one's own: OK held picks one up, Up and Down turn it, Left and Right move it
h_open control:main "" motion
sleep 3; h_shot cc-round-tip
hkey HOLD; sleep 2
h_shot cc-round-held
hkey DPAD_DOWN; sleep 2
h_shot cc-round-turned
hkey DPAD_LEFT DPAD_LEFT; sleep 1
h_shot cc-round-moved
hkey DPAD_CENTER; sleep 2
h_shot cc-round-done
adb logcat -d -s ControlCenter:I | grep "round button" | tail -n 4 >> "$h_log"
grep -q "round buttons .*Themes,AirPlay\|round buttons .*Themes,Inputs" "$h_log" || fail "Control Center: a round button could not be changed and moved"
# (Back with one in the hand: it was never moved)
r0=$(adb logcat -d -s ControlCenter:I | grep "round buttons" | tail -n 1 | sed 's/.*round buttons //')
hkey HOLD; sleep 2; hkey DPAD_RIGHT; sleep 1; hkey BACK; sleep 2
r1=$(adb logcat -d -s ControlCenter:I | grep "round buttons" | tail -n 1 | sed 's/.*round buttons //')
echo "round buttons before $r0, after Back $r1" >> "$h_log"
[ "$r0" = "$r1" ] || fail "Control Center: Back did not put a round button back"
hoff
adb logcat -d -s ControlCenter:I | grep "sound: " | tail -n 2 >> "$h_log"
grep -q "sound: bt:.* done" "$h_log" || fail "Sound output: OK on a pair of headphones did not move the sound there"

adb shell settings delete secure enabled_accessibility_services > /dev/null 2>&1
key BACK; sleep 4

# The app switcher: what plays is said beside its card's name (a stand-in video playing in the
# OS's own YouTube, whose card is the newest)
# h_switcher: until the switcher says its cards are on screen (a cold start on the 4K emulator
# took over 18 s: run 51066155817 shot Home), then a few seconds for the stack to settle
h_switcher() { local _; for _ in $(seq 1 80); do [ "$(adb logcat -d -s AppSwitcher:I | grep -c "shown")" -gt "$1" ] && break; sleep 0.5; done; sleep 5; }
adb shell am force-stop "$PKG"
sw0=$(adb logcat -d -s AppSwitcher:I | grep -c "shown")
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es switcher "com.android.tv.settings,com.android.vending,neon.youtube" --es nowplaying video > /dev/null 2>&1
h_switcher "$sw0"
shot switcher-playing
# Right past the last app: the hour for bed, and OK has the box turn off then
key DPAD_RIGHT; sleep 7
shot switcher-bed
key DPAD_CENTER; sleep 4
shot switcher-bed-set
adb logcat -d -s AppSwitcher:I | grep -q "the last station, off at" || echo "::warning::OK at the switcher's last station never set the box to turn off"
key DPAD_LEFT; sleep 6
# (the stack slides on the slow emulator for a few seconds: h2 caught it half way)
key DPAD_LEFT; sleep 7
shot switcher-side
key BACK; sleep 3

# An app inside Neon Tokyo (the bass thread's Dojo registers itself; a stand-in here): its own tile
# after the four on Home, a place in All apps, and a card of its own in the app switcher
adb shell am force-stop "$PKG"
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tide night --es extra demo > /dev/null 2>&1
sleep 16
shot home-extra
key DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT; sleep 3
shot home-extra-focus
key DPAD_UP; sleep 2; key DPAD_RIGHT; sleep 5
shot all-apps-extra
adb logcat -d -s HomeExtraApps:I | tail -n 2 >> "$h_log"
adb logcat -d -s HomeExtraApps:I | grep -q "stand-in registered" || echo "::warning::the stand-in app inside Neon Tokyo never registered"
adb shell am force-stop "$PKG"
sw0=$(adb logcat -d -s AppSwitcher:I | grep -c "shown")
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tide night --es extra demo --es switcher "com.android.tv.settings,neon.dojo" > /dev/null 2>&1
h_switcher "$sw0"
shot switcher-extra
key BACK; sleep 3

fi

if piece h2; then
if [ "$PART" = h2 ]; then step=185; adb shell settings delete secure enabled_accessibility_services > /dev/null 2>&1; fi
# The YouTube tile's Top Shelf: with the remote brought onto the YouTube tile, Home's picture
# becomes YouTube's (four of Blender's open films stand in for a feed here)
adb shell am force-stop "$PKG"
yt0=$(adb logcat -d -s TopShelf:I | grep -c "showing")
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tide night --es shelf youtube > /dev/null 2>&1
sleep 16
# (Left more than once: run 51255346954's system dialog took a key and left the focus on YT Music)
key DPAD_RIGHT; sleep 2; key DPAD_LEFT DPAD_LEFT
for _ in $(seq 1 60); do [ "$(adb logcat -d -s TopShelf:I | grep -c "showing")" -gt "$yt0" ] && break; sleep 0.5; done
# (h9's shot, 2 s on, still had the bare home picture: the shelf's picture fades in over the
# emulator's slow frames)
sleep 5
h_shot yt-shelf
# (the next title comes 7 s on, in a slow dissolve)
yt1=$(adb logcat -d -s TopShelf:I | grep -c "showing")
for _ in $(seq 1 40); do [ "$(adb logcat -d -s TopShelf:I | grep -c "showing")" -gt "$yt1" ] && break; sleep 0.5; done
sleep 2
h_shot yt-shelf-next
# Back onto YT Music: the home picture comes back
key DPAD_RIGHT; sleep 4
h_shot yt-shelf-gone
adb logcat -d -s TopShelf:I | grep "showing" | tail -n 4 >> "$h_log"
[ "$(adb logcat -d -s TopShelf:I | grep -c "showing")" -gt "$yt0" ] || echo "::warning::the YouTube tile's Top Shelf never showed a video"
# Back onto the YouTube tile, and the remote's play key: the video its shelf shows plays in the
# OS's own YouTube (OK on the tile still opens the app)
# (with the overlay service on, as on the box: it holds the picture over the opening; run 1090 had it off)
con0=$(adb logcat -d -s NeonOverlay:I | grep -c Connected)
adb shell settings put secure enabled_accessibility_services "$PKG/com.lumera.app.overlay.NeonOverlayService"
adb shell settings put secure accessibility_enabled 1
for _ in $(seq 1 40); do [ "$(adb logcat -d -s NeonOverlay:I | grep -c Connected)" -gt "$con0" ] && break; sleep 0.5; done
yt2=$(adb logcat -d -s TopShelf:I | grep -c "showing")
key DPAD_LEFT
for _ in $(seq 1 40); do [ "$(adb logcat -d -s TopShelf:I | grep -c "showing")" -gt "$yt2" ] && break; sleep 0.5; done
sleep 2
# (run 534's slow emulator let one play key go unanswered, the shelf still showing; run 745's main
# waited 72 s for one frame of the emulator's just here: up to a minute for the answer, twice)
yt_played() {
  for _ in $(seq 1 60); do adb logcat -d -s TopShelf:I | grep -q "TopShelf: play " && return 0; sleep 1; done
  return 1
}
key MEDIA_PLAY_PAUSE
if ! yt_played; then
  echo "play key: no answer in a minute, pressed again" >> "$h_log"
  key MEDIA_PLAY_PAUSE; yt_played
fi
# (from the press until YouTube has drawn, Home's picture stands over it: 4k-189 was bare night
# under Android's own bars for more than ten seconds)
# (and pressed again while it opens, as someone does who sees nothing new: it is one and the same)
key MEDIA_PLAY_PAUSE
sleep 1
h_shot yt-shelf-held
for _ in $(seq 1 30); do adb logcat -d -s OpeningHold:I | grep -q "lifted" && break; sleep 0.5; done
adb logcat -d -s OpeningHold:* | grep -E "held|lifted|could not" | tail -n 4 | tee -a "$h_log"
adb logcat -d -s OpeningHold:I | grep -q "held: " || echo "::warning::YouTube from Home's shelf opened with nothing held over it"
adb logcat -d -s OpeningHold:I | grep -q "lifted after [0-9]* ms: YouTubeActivity drew" || echo "::warning::Home's picture was not lifted by YouTube's own first frame"
adb logcat -d -s OpeningHold:I NeonWay:I | grep -E "pressed again|first frame|seen after" | tail -n 4 | tee -a "$h_log"
adb logcat -d -s NeonWay:I | grep -q "YouTubeActivity: first frame" || echo "::warning::nothing said how long after the press YouTube's first frame came"
sleep 8
h_shot yt-shelf-play
adb logcat -d -s TopShelf:I | grep "play " | tail -n 1 >> "$h_log"
if [ "$(adb logcat -d -s TopShelf:I | grep -c "showing")" -gt "$yt0" ]; then
  adb logcat -d -s TopShelf:I | grep -q "TopShelf: play " || fail "the YouTube shelf: the play key did not play the video it showed"
fi
key BACK; sleep 3
adb shell settings delete secure enabled_accessibility_services > /dev/null 2>&1

# YouTube Music's Top Shelf: the tile in focus (a song's cover and light, stand-ins here)
adb shell am force-stop "$PKG"
mu0=$(adb logcat -d -s TopShelf:I MusicShelf:I | grep -c "showing")
adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tide night --es shelf music > /dev/null 2>&1
sleep 16
key DPAD_RIGHT; sleep 2; key DPAD_LEFT DPAD_LEFT; sleep 2; key DPAD_RIGHT
for _ in $(seq 1 30); do [ "$(adb logcat -d -s TopShelf:I MusicShelf:I | grep -c "showing")" -gt "$mu0" ] && break; sleep 0.5; done
sleep 7
h_shot music-shelf

# The widgets on Home: chosen, moved, sized, taken away and put back with the remote alone
b_home() { # <board>: that board (stand-ins for a family's own), the focus on the apps
  adb shell am force-stop "$PKG"; sleep 1
  adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es tide night > /dev/null 2>&1; sleep 12
  adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es os_board "$1" > /dev/null 2>&1
  local _; for _ in $(seq 1 60); do adb logcat -d -s OsCiHooks:I | grep -q "board $1:" && break; sleep 0.5; done
  # (run 962 shot each board before the emulator had drawn it: it is a dozen seconds behind here,
  # and run 1071 a board whose widgets still waited for the old ones' places)
  sleep 24
}
b_said() { adb logcat -d -s HomeBoard:I | grep -c "$1"; }
b_until() { local _; for _ in $(seq 1 40); do [ "$(b_said "$1")" -gt "$2" ] && return 0; sleep 0.5; done; echo "::warning::the widgets never said \"$1\""; return 1; }
b_up() { local n; n=$(b_said "up, "); key DPAD_DOWN; b_until "up, " "$n"; sleep 12; }
# OK held on a widget: its tools. (Runs 1077 and 1086: the emulator answered the hold 13 and 19 s
# late and as a plain OK, which opened Tonight's page, and everything after it went wrong: then
# what Android did with the keys is written down, that page is closed and OK held once more)
b_hold() {
  local n; n=$(b_said "tools for")
  adb shell input keyevent --longpress DPAD_CENTER; b_until "tools for" "$n" && return 0
  { echo "== a hold that came through as a press"; adb logcat -d -s InputDispatcher:V | tail -n 12; } >> "$h_log" 2>&1
  key BACK; sleep 24
  adb shell input keyevent --longpress DPAD_CENTER; b_until "tools for" "$n"
}
b_home family
h_shot board-family-rest
b_up
h_shot board-family
b_hold; sleep 9
h_shot board-tools
key DPAD_CENTER; sleep 3; key DPAD_RIGHT; sleep 9
h_shot board-moving
key DPAD_CENTER; sleep 2; key DPAD_RIGHT; sleep 3; key DPAD_DOWN; sleep 9
h_shot board-sized
key DPAD_RIGHT; sleep 2; key DPAD_RIGHT; sleep 3; key DPAD_CENTER; sleep 9
h_shot board-removed
key DPAD_CENTER; sleep 3; key BACK; sleep 3
adb logcat -d -s HomeBoard:I | tail -n 12 >> "$h_log"
grep -q "tool Move" "$h_log" || fail "widgets: Move did nothing"
grep -q "tool Remove" "$h_log" || fail "widgets: Remove did nothing"
grep -q "tool Undo" "$h_log" || fail "widgets: a widget taken away could not be put back"
b_home evening; b_up; sleep 12
h_shot board-evening
# (OK on Tonight: what there is time for before bed; the moon turned earlier, then a film past it)
b_ok_evening() { local n; n=$(b_said "evening,"); key DPAD_CENTER; b_until "evening," "$n"; sleep 14; }
b_home evening; b_up; b_ok_evening
h_shot evening-page
key DPAD_RIGHT; sleep 6
h_shot evening-next
key DPAD_UP DPAD_UP DPAD_UP DPAD_UP; sleep 6
h_shot evening-earlier
key BACK; sleep 3
# A note written to whoever is on Home waits there, first in line, until it is read
b_home mail; sleep 14
h_shot board-mail-tile
# (read and answered on its own page; "On my way" goes back to whoever wrote it)
b_up; n=$(b_said "mail from"); key DPAD_CENTER; b_until "mail from" "$n"; sleep 24
h_shot mail-page
key DPAD_RIGHT; sleep 3; n=$(b_said "answered"); key DPAD_CENTER; b_until "answered" "$n"; sleep 16
# (what was sent stands where the note was for a moment)
h_shot mail-sent
sleep 26
h_shot mail-answered
b_home morning; b_up; sleep 8
h_shot board-morning
b_home days; b_up; sleep 12
h_shot board-days
# A new profile's own: out of sight, one press down; its gallery and a countdown of one's own
b_home default; sleep 14
h_shot board-new-rest
b_up
h_shot board-new
# (OK on a city: the day here and there, and an hour the box says when it comes)
n=$(b_said "hours,"); key DPAD_RIGHT; sleep 4; key DPAD_CENTER; b_until "hours," "$n"; sleep 24
h_shot city-hours
key DPAD_RIGHT; sleep 1; key DPAD_RIGHT; sleep 2; key DPAD_CENTER; sleep 7
h_shot city-hours-set
# (once more: every week, and Up turns the day)
key DPAD_CENTER; sleep 3; key DPAD_UP; sleep 7
h_shot city-hours-weekly
key BACK; sleep 3
h_shot board-city-look
sleep 10
h_shot board-city-call
# (the plus opens the gallery, and OK held there makes the whole board from three questions)
n=$(b_said "gallery,"); key DPAD_DOWN; sleep 3; key DPAD_CENTER; b_until "gallery," "$n"; sleep 6
n=$(b_said "start,"); adb shell input keyevent --longpress DPAD_CENTER; b_until "start," "$n"; sleep 24
h_shot start-page
key DPAD_UP; sleep 2; key DPAD_CENTER; sleep 2; key DPAD_UP; sleep 2; key DPAD_CENTER; sleep 2; key DPAD_UP; sleep 9
h_shot start-answered
n=$(b_said "started anew"); key DPAD_CENTER; sleep 2; key DPAD_CENTER; b_until "started anew" "$n"; sleep 26
h_shot board-made
# (who it is that lives there: one press on a name that lies ready)
n=$(adb logcat -d -s OsName:I | grep -c "done "); key DPAD_CENTER
for _ in $(seq 1 30); do [ "$(adb logcat -d -s OsName:I | grep -c "done ")" -gt "$n" ] && break; sleep 0.5; done; sleep 14
h_shot board-made-named
adb logcat -d -s HomeBoard:I | tail -n 20 >> "$h_log"
grep -q "call Tokyo" "$h_log" || fail "widgets: no reminder could be set on a city"
grep -q "started anew" "$h_log" || fail "widgets: the three questions made no board"
# (then one at a time, from the gallery: the first row's tools, Add a widget)
b_home default; b_up; sleep 14
b_hold; sleep 4
key DPAD_RIGHT; sleep 1; key DPAD_RIGHT; sleep 1; key DPAD_RIGHT; sleep 2
n=$(b_said "gallery,"); key DPAD_CENTER; b_until "gallery," "$n"; sleep 24
h_shot board-gallery
key DPAD_RIGHT; sleep 9
h_shot board-gallery-photo
key DPAD_RIGHT DPAD_RIGHT; sleep 5
h_shot board-gallery-next
key DPAD_LEFT DPAD_LEFT DPAD_LEFT; sleep 4
key DPAD_CENTER; sleep 16
h_shot board-countdown-name
key BACK; sleep 9
h_shot board-countdown
# (Back would leave the board as it was: on to a dial, and OK puts it up)
key DPAD_RIGHT; sleep 2; n=$(b_said "added countdown"); key DPAD_CENTER; b_until "added countdown" "$n"; sleep 16
h_shot board-new-with-countdown
adb logcat -d -s HomeBoard:I | tail -n 12 >> "$h_log"
grep -q "added countdown" "$h_log" || fail "widgets: a countdown could not be added from the gallery"
# (the network gone: the town's windows and the apps that need it go dark, and come on again with it)
b_home family; b_up; sleep 10
n=$(adb logcat -d -s NeonHome:I | grep -c "offline line")
adb shell svc wifi disable; adb shell svc data disable
for _ in $(seq 1 60); do [ "$(adb logcat -d -s NeonHome:I | grep -c "offline line")" -gt "$n" ] && break; sleep 0.5; done; sleep 9
h_shot board-off-grid
key DPAD_UP; sleep 7
h_shot home-off-grid
adb shell svc wifi enable; adb shell svc data enable; sleep 14
h_shot home-on-grid
# The week as houses at night, its page, and a Home made from it; then a box lived with for a week
b_home week; sleep 12
h_shot week-rest
b_up; sleep 10
h_shot week-large
n=$(b_said "week,"); key DPAD_CENTER; b_until "week," "$n"; sleep 20
h_shot week-page
# (up to one day's own house: what it went to, name by name)
n=$(b_said "week, day"); key DPAD_LEFT; sleep 3; key DPAD_CENTER; b_until "week, day" "$n"; sleep 14
h_shot week-day
# (and down among its names: the windows one of them lit shine alone)
key DPAD_LEFT; sleep 5; key DPAD_DOWN; sleep 9
h_shot week-day-before
key BACK; sleep 8
key DPAD_LEFT; sleep 4; key DPAD_DOWN; sleep 5
h_shot week-page-make
n=$(b_said "started anew"); key DPAD_CENTER; b_until "started anew" "$n"; sleep 26
h_shot week-made
b_home lived; sleep 12
h_shot week-lived
adb logcat -d -s HomeBoard:I | tail -n 12 >> "$h_log"
grep -q "lived in" "$h_log" || fail "widgets: a week of use made no board of its own"
# The remote's volume on Home: the water rises behind the tiles
vol() { adb shell am broadcast -a com.neontokyo.tv.OVERLAY --es show "volume:$1" > /dev/null 2>&1; }
# (each force-stop takes the overlay service down, and the volume comes through it)
a0=$(adb logcat -d -s NeonOverlay:I | grep -c Connected)
adb shell settings delete secure enabled_accessibility_services > /dev/null; sleep 1
adb shell settings put secure enabled_accessibility_services "$PKG/com.lumera.app.overlay.NeonOverlayService"
adb shell settings put secure accessibility_enabled 1
for _ in $(seq 1 40); do [ "$(adb logcat -d -s NeonOverlay:I | grep -c Connected)" -gt "$a0" ] && break; sleep 1; done; sleep 4
adb shell cmd media_session volume --stream 3 --set 5 > /dev/null 2>&1
vol up; sleep 1; vol up; sleep 7
h_shot home-volume
sleep 4; for _ in 1 2 3 4 5 6 7 8 9; do vol up; done; sleep 7
h_shot home-volume-high
sleep 4; vol mute; sleep 7
h_shot home-volume-muted
vol mute; sleep 4
# (the sleep timer as the tide on Home: high with all of it left, low near its end)
tide() { adb shell am start -n "$PKG/com.lumera.app.launcher.NeonHomeActivity" --es os_sleep "$1" > /dev/null 2>&1; }
# (half of it gone, and a press first, or Home has gone over to its quiet clock)
key DPAD_RIGHT; sleep 1; tide 45/90; sleep 14; key DPAD_LEFT; sleep 9
h_shot home-sleep-tide
adb logcat -d -s OsCiHooks:I | grep "sleep in" | tail -n 2 >> "$h_log"
grep -q "sleep in 45: true" "$h_log" || fail "Home: the sleep timer could not be set"
tide 0; sleep 6
adb logcat -d -s WaterLine:I NeonOverlay:I | grep -i "volume" | tail -n 16 >> "$h_log"
grep -q "WaterLine.*volume [1-9]" "$h_log" || fail "Home: the volume did not raise the water"
# (OK held on an app's tile: another app in its place; Home is blurred light behind it, no word of it to read)
b_home default
adb shell input keyevent --longpress DPAD_CENTER; sleep 14
h_shot home-change-tile
key DPAD_RIGHT; sleep 1; key DPAD_RIGHT; sleep 6
h_shot home-change-tile-next
key DPAD_DOWN; sleep 5
h_shot home-change-tile-more
adb logcat -d -s HomeBoard:I | grep -q "tile page" || fail "Home: no page to put another app on a tile"
key BACK; sleep 3

fi

# --- shared
echo "--- Home and Control Center ---"; cat "$h_log"
