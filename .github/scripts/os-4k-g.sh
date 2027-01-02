# Neon Tokyo OS 4K pass, part g: a game's channel (the games thread's own part): pressing a game grows
# its tile into a screen of its own with the game's main theme. os-4k.sh sources this for part g after
# its setup; its helpers (shot, key, glass_caught_up, fail) and $OUT/$PKG are set.
step=200
HOME_AT="$PKG/com.lumera.app.launcher.NeonHomeActivity"
g_said() { adb logcat -d -s GameChannel:I | grep -c "$1"; }
g_wait() { local i; for i in $(seq 1 "${3:-60}"); do [ "$(g_said "$1")" -gt "$2" ] && return 0; sleep 0.5; done; echo "::warning::the channel never said \"$1\""; return 1; }
adb shell am start -n "$HOME_AT" > /dev/null 2>&1
sleep 12
adb shell am start -n "$HOME_AT" --es tab games --es games demo > /dev/null 2>&1
sleep 10

# The street on the tab: a neon sign for each console, the one in focus lit; OK opens its games
# (first of all, the focus where the tab puts it: after the channels it stood rows further down, and
# the run of 1ef8e6ea photographed the controllers)
# (the sign says when it is lit: the press went before the tab was drawn, and an unlit one was shot)
said() { adb logcat -d -s "$1:I" | grep -cE "$2"; }
said_after() { local _; for _ in $(seq 1 "${4:-60}"); do [ "$(said "$1" "$2")" -gt "$3" ] && return 0; sleep 0.5; done; echo "::warning::$1 never said \"$2\""; return 1; }
# (all its rows first: one that came in after the press took the focus back up)
sleep 14
# (run 1207: the system itself hung as the tab was asked for, and the whole street was Home: asked for again)
for n in 1 2 3 4 5; do
  [ "$n" = 3 ] && { adb shell am start -n "$HOME_AT" --es tab games --es games demo > /dev/null 2>&1; sleep 20; }
  s0=$(said HomeGames "sign lit"); key DPAD_DOWN
  said_after HomeGames "sign lit" "$s0" 30 && break
done
sleep 12
shot street
s0=$(said HomeGames "sign lit"); key DPAD_RIGHT; said_after HomeGames "sign lit" "$s0" 40; sleep 10
shot street-next
key DPAD_CENTER; SHOT_NOW=1 shot street-flight; sleep 14
shot street-open
key BACK; sleep 8

# Which theme is found for each of these, for real, over the emulator's network: said in the log,
# read by a person after the run (the right music for the right game is the point of it)
THEMES="Super Mario World@SNES;Mario Kart 64@N64;The Legend of Zelda: Ocarina of Time@N64;The Legend of Zelda: A Link to the Past@SNES;Super Mario 64@N64;Pokemon Red@Game Boy;Tetris@Game Boy;Sonic the Hedgehog 2@Mega Drive;Donkey Kong Country@SNES;Final Fantasy VII@PlayStation;Super Mario Galaxy@Wii;Wii Sports@Wii;Mario Kart Wii@Wii;Super Smash Bros. Melee@GameCube;Halo: Combat Evolved;Halo 3;Elden Ring;Hades II;Cyberpunk 2077;Baldur's Gate 3;Hollow Knight;Forza Horizon 5;It Takes Two;Rocket League;Minecraft;The Witcher 3: Wild Hunt;Red Dead Redemption 2;Grand Theft Auto V;The Elder Scrolls V: Skyrim;Stardew Valley;Tobu Tobu Girl@GB Color;Starlight Arcade@SNES;Pokemon - Red Version@Game Boy;Donkey Kong Country 2 - Diddy's Kong Quest@SNES;Super Mario World 2 - Yoshi's Island@SNES;Castlevania III - Dracula's Curse@NES;Super Mario Bros.@NES;Metroid Prime@GameCube"
adb shell am start -n "$HOME_AT" --es tab games --es games demo --es themes "'$(printf '%s' "$THEMES" | sed "s/'/'\\\\''/g")'" > /dev/null 2>&1
for _ in $(seq 1 420); do adb logcat -d -s GameThemes:I | grep -q "probe done" && break; sleep 0.5; done
adb logcat -d -s GameThemes:V > "$OUT/game-themes.txt" 2>&1
grep "probe done" "$OUT/game-themes.txt" || echo "::warning::the themes' probe never finished"

# YouTube gives the CI's machines no streams, so a sound made here stands in for every theme: a beat
# of plain tones, to prove the playing, the light that moves with it and the box's own copy
python3 - <<'PY' \
  && adb push /tmp/theme.m4a /data/local/tmp/theme.m4a && adb shell chmod 644 /data/local/tmp/theme.m4a || echo "::warning::no stand-in sound"
import math, struct, wave
r = 44100
w = wave.open("/tmp/theme.m4a", "wb"); w.setnchannels(1); w.setsampwidth(2); w.setframerate(r)
w.writeframes(b"".join(struct.pack("<h", int(16000 * math.sin(2 * math.pi * (220 + 110 * (int(i / r * 2) % 4)) * i / r) * math.exp(-4 * ((i / r) % 0.5)))) for i in range(40 * r)))
w.close()
PY

# g_open <title> <shot>: that game's channel over the tab, with its pictures and its theme there
g_open() {
  local s0 p0 _; s0=$(g_said "showing "); p0=$(adb logcat -d -s GameThemes:I | grep -c "playing ")
  adb shell am start -n "$HOME_AT" --es tab games --es games demo --es channel "'$(printf '%s' "$1" | sed "s/'/'\\\\''/g")'" ${3:-} > /dev/null 2>&1
  g_wait "showing " "$s0" 80
  for _ in $(seq 1 80); do [ "$(adb logcat -d -s GameThemes:I | grep -c "playing ")" -gt "$p0" ] && break; adb logcat -d -s GameChannel:I | tail -n 4 | grep -q "music None\|music Failed" && break; sleep 0.5; done
  sleep 5
  shot "$2"
}
# The way in, held at two places: the tile's edges a neon tube, the screen growing in them
for h in 0.3 0.72; do
  h0=$(g_said "held")
  adb shell am start -n "$HOME_AT" --es tab games --es games demo --es channel "'Super Mario World'" --ef channelat "$h" > /dev/null 2>&1
  g_wait "held" "$h0" 60; sleep 7
  shot "channel-in-${h#0.}"
  key BACK; sleep 4
done
g_open "Super Mario World" channel-classic
# Its options beside the game's own screen, then its music (Start, Saves, Options, Music)
o0=$(g_said "options of"); key DPAD_RIGHT; sleep 1; key DPAD_RIGHT; sleep 2; key DPAD_CENTER
g_wait "options of" "$o0" 40 || fail "a game's options never opened"
sleep 12; shot channel-options
key DPAD_DOWN; sleep 1; key DPAD_DOWN; sleep 3; shot channel-options-down
key BACK; sleep 3; key DPAD_RIGHT; sleep 3
shot channel-music-focus
key DPAD_CENTER; sleep 5
shot channel-music
key DPAD_DOWN; sleep 2; key DPAD_CENTER; sleep 6
shot channel-music-chosen
key BACK; sleep 3
# The next game: R1
s0=$(g_said "showing "); key BUTTON_R1; g_wait "showing " "$s0" 60; sleep 8
shot channel-next
# Back sinks it into its tile: the tab again, the focus where it was
c0=$(g_said "closed"); key BACK; g_wait "closed" "$c0" 40; sleep 18
shot channel-back
# A game's saves: its channel says when it was left, the list shows each on the game's own screen,
# and OK starts it there (held halfway: that very picture grows out over everything)
g_open "Super Mario World" channel-left --ef\ channellift\ 0.42
m0=$(g_said "moments of"); key DPAD_RIGHT; sleep 2
shot channel-saves-focus
key DPAD_CENTER; g_wait "moments of" "$m0" 60 || fail "a game's saves never opened"
sleep 8
shot channel-saves
key DPAD_DOWN; sleep 2; key DPAD_DOWN; sleep 8
shot channel-saves-other
s0=$(g_said "lifted"); key DPAD_CENTER; g_wait "lifted" "$s0" 40; sleep 5
SHOT_NOW=1 shot channel-saves-start
adb logcat -d -s RetroLibrary:I GameChannel:I | grep -q "at slot\|moment [0-9-]" || fail "OK on a save never started it there"
sleep 16; key BACK; sleep 3
# "From the beginning" shows the game's title screen (the last row; Up from Start goes nowhere)
m0=$(g_said "moments of")
g_open "Super Mario World" channel-left-again
key DPAD_RIGHT; sleep 2; key DPAD_CENTER; g_wait "moments of" "$m0" 60
for _ in $(seq 1 12); do key DPAD_DOWN; sleep 0.5; done; sleep 8
# (the list's foot: the game's own save day by day, three of them, with "From the beginning" over it)
shot channel-saves-days
key DPAD_UP; sleep 0.5; key DPAD_UP; sleep 0.5; key DPAD_UP; sleep 8
shot channel-saves-beginning
key BACK; sleep 2; key BACK; sleep 3
# The same game left by another of the household last: mine begins of its own, theirs is a small screen
# beside the buttons and under Saves
g_open "Super Mario World" channel-theirs "--es leftby Super\\ Mario\\ World"
m0=$(g_said "moments of"); key DPAD_RIGHT; sleep 2; key DPAD_CENTER; g_wait "moments of" "$m0" 60; sleep 8
shot channel-theirs-saves
key BACK; sleep 3; for _ in 1 2 3 4; do key DPAD_RIGHT; sleep 1; done; sleep 6
shot channel-their-turn
key DPAD_CENTER; sleep 6
[ "$(g_said "Emma's turn")" -gt 0 ] || fail "OK on somebody else's screen never made it their turn"
sleep 6; key BACK; sleep 3
# (just come, never started: in its film, which its first start tears off; held halfway)
g_open "Mario Kart 64" channel-n64 "--ef filmat 0.66"
s0=$(g_said "film held"); key DPAD_CENTER; g_wait "film held" "$s0" 40 || fail "a new game's film never came off"
sleep 2; SHOT_NOW=1 shot channel-film-off
sleep 26; key BACK; sleep 3
g_open "Tobu Tobu Girl" channel-handheld; key BACK; sleep 3
g_open "Midnight Expressway" channel-no-art; key BACK; sleep 3
g_open "Hades II" channel-pc; key BACK; sleep 3
g_open "Cyberpunk 2077" channel-pc-2; key BACK; sleep 3
# Its PC asleep: woken in the channel, which stands in the dark meanwhile; Back calls it off. One that
# wakes starts the game by itself
s0=$(g_said "showing ")
adb shell am start -n "$HOME_AT" --es tab games --es games demo --es channel "'Hades II'" --ef pcsleeps 75 > /dev/null 2>&1
g_wait "showing " "$s0" 80; sleep 4
w0=$(g_said "waking Gaming PC"); key DPAD_CENTER; g_wait "waking Gaming PC" "$w0" 40 || fail "a sleeping PC was never woken"
sleep 14; shot channel-pc-waking
w0=$(g_said "waking called off"); key BACK; g_wait "waking called off" "$w0" 30 || fail "Back never called the waking off"
sleep 4; key BACK; sleep 3
s0=$(g_said "showing "); p0=$(adb logcat -d -s AllGames:I PcLibrary:I | grep -c "play Hades II")
adb shell am start -n "$HOME_AT" --es tab games --es games demo --es channel "'Hades II'" --ef pcsleeps 5 > /dev/null 2>&1
g_wait "showing " "$s0" 80; sleep 4; key DPAD_CENTER; sleep 22
[ "$(adb logcat -d -s AllGames:I PcLibrary:I | grep -c "play Hades II")" -gt "$p0" ] || fail "the game never started once its PC was awake"
# From the game view, as the owner does it: OK on a cover, then OK again starts the game at once
f0=$(adb logcat -d -s AllGames:I | grep -c "in focus")
adb shell am start -n "$HOME_AT" --es tab games --es games demo --es allgames all > /dev/null 2>&1
for _ in $(seq 1 60); do [ "$(adb logcat -d -s AllGames:I | grep -c "in focus")" -gt "$f0" ] && break; sleep 0.5; done
sleep 8
s0=$(g_said "showing "); key DPAD_CENTER; g_wait "showing " "$s0" 80; sleep 6
shot channel-from-cover
key BACK; sleep 3
# The start itself, held halfway: the game's light over everything
s0=$(g_said "showing ")
adb shell am start -n "$HOME_AT" --es tab games --es games demo --es channel "'Super Mario World'" --ef channellift 0.42 > /dev/null 2>&1
g_wait "showing " "$s0" 80; sleep 4
s0=$(g_said "lifted"); key DPAD_CENTER; g_wait "lifted" "$s0" 30; sleep 5
SHOT_NOW=1 shot channel-start
sleep 16
# (somebody else's turn: their face crosses to the middle as the box becomes theirs)
s0=$(g_said "showing ")
adb shell am start -n "$HOME_AT" --es tab games --es games demo --es channel "'Super Mario World'" --es leftby "'Super Mario World'" --ef channellift 0.36 > /dev/null 2>&1
g_wait "showing " "$s0" 80; sleep 4
for _ in 1 2 3 4 5; do key DPAD_RIGHT; sleep 1; done
s0=$(g_said "lifted"); key DPAD_CENTER; g_wait "lifted" "$s0" 30; sleep 5
SHOT_NOW=1 shot channel-turn-face
sleep 16
# (a PC game's: the night behind the words gone, its art whole)
s0=$(g_said "showing ")
adb shell am start -n "$HOME_AT" --es tab games --es games demo --es channel "'Cyberpunk 2077'" --ef channellift 0.5 > /dev/null 2>&1
g_wait "showing " "$s0" 80; sleep 4
s0=$(g_said "lifted"); key DPAD_CENTER; g_wait "lifted" "$s0" 30; sleep 5
SHOT_NOW=1 shot channel-start-pc
sleep 16
# A game that never comes (its PC asleep, its player gone): the channel is back with its words and
# buttons by itself, never a black screen; and Back while it is waited for calls it off
s0=$(g_said "showing ")
adb shell am start -n "$HOME_AT" --es tab games --es games demo --es channel "'Cyberpunk 2077'" --ez channelfails true > /dev/null 2>&1
g_wait "showing " "$s0" 80; sleep 4
s0=$(g_said "stands again"); key DPAD_CENTER
g_wait "stands again" "$s0" 130 || fail "a game that didn't open left the channel dark"
sleep 4; shot channel-did-not-open
s0=$(g_said "stands again"); key DPAD_CENTER; sleep 1; key BACK
g_wait "stands again" "$s0" 40 || fail "Back while a game starts did nothing"
adb logcat -d -s GameChannel:I | grep -q "start left\|start called off" || echo "::warning::Back came too late to call the start off"
sleep 2; key BACK; sleep 3
# The captures: a new one comes out like a print in a darkroom, held a third of the way
h0=$(said HomeCaptures "hung ")
adb shell am start -n "$HOME_AT" --es tab games --es games demo --ei democaptures 24 --ef developat 0.4 > /dev/null 2>&1
said_after HomeCaptures "hung " "$h0" 90; sleep 8
for _ in $(seq 1 8); do [ "$(said HomeCaptures "developing held")" -gt 0 ] && break; key DPAD_DOWN; sleep 4; done
sleep 6
SHOT_NOW=1 shot captures-developing
for _ in $(seq 1 100); do [ "$(said HomeCaptures "developed")" -gt 0 ] && break; sleep 0.5; done
sleep 6
shot captures-row
# All of them on the wall, then further down it
w0=$(said HomeCaptures "wall of")
adb shell am start -n "$HOME_AT" --es tab games --es games demo --es capturewall 1 > /dev/null 2>&1
said_after HomeCaptures "wall of" "$w0" 80; sleep 14
shot capture-wall
key DPAD_DOWN; sleep 2; key DPAD_DOWN; sleep 2; key DPAD_DOWN; sleep 8
shot capture-wall-down
key DPAD_UP; sleep 2; key DPAD_UP; sleep 2; key DPAD_UP; sleep 4
# One of them up close; then on Home and in the album, each said as it is done
v0=$(said HomeCaptures "shown [0-9]+$"); key DPAD_CENTER
said_after HomeCaptures "shown [0-9]+$" "$v0" 60; sleep 6
shot capture-view
n0=$(adb logcat -d -s HomeCaptures:I | grep -oE "open [0-9]+ from the wall" | tail -1 | grep -oE "[0-9]+")
u0=$(said CaptureUse "on Home"); key DPAD_DOWN; sleep 2; key DPAD_CENTER
said_after CaptureUse "on Home" "$u0" 60 || fail "a capture was never put on Home"
u0=$(said CaptureUse "in the album"); key DPAD_DOWN; sleep 2; key DPAD_DOWN; sleep 2; key DPAD_CENTER
said_after CaptureUse "in the album" "$u0" 60 || fail "a capture never came into the album"
sleep 5
shot capture-view-kept
key BACK; sleep 4
shot capture-wall-back
key BACK; sleep 3
adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME -n "$HOME_AT" > /dev/null 2>&1
sleep 25
shot capture-on-home
# (and off again: what stood there before is back)
w0=$(said HomeCaptures "wall of"); v0=$(said HomeCaptures "shown [0-9]+$")
adb shell am start -n "$HOME_AT" --es tab games --es games demo --es capturewall 1 > /dev/null 2>&1
said_after HomeCaptures "wall of" "$w0" 80; sleep 6
# (the same one: the wall opens at its first)
for _ in $(seq 2 "${n0:-1}"); do key DPAD_RIGHT; sleep 2; done
key DPAD_CENTER; said_after HomeCaptures "shown [0-9]+$" "$v0" 60; sleep 3
u0=$(said CaptureUse "off Home"); key DPAD_DOWN; sleep 2; key DPAD_CENTER
said_after CaptureUse "off Home" "$u0" 60 || fail "a capture never went off Home"
# (its game's picture, lent and given back)
u0=$(said GameFaces "of one's own"); key DPAD_DOWN; sleep 2; key DPAD_CENTER
said_after GameFaces "of one's own" "$u0" 60 || fail "a capture never became its game's picture"
u0=$(said GameFaces "own picture again|as it was before"); key DPAD_CENTER
said_after GameFaces "own picture again|as it was before" "$u0" 60 || fail "a game never got its picture back"
key BACK; sleep 2; key BACK; sleep 3
# The street with something seen from each console behind its glass
adb shell am start -n "$HOME_AT" --es tab games --es games demo > /dev/null 2>&1; sleep 8
for _ in 1 2 3 4 5 6 7; do key DPAD_UP; sleep 1; done
for _ in 1 2 3 4; do
  s0=$(said HomeGames "sign lit"); key DPAD_DOWN
  said_after HomeGames "sign lit" "$s0" 16 && break
done
sleep 10
shot street-remembers
# The game view with a short first row: the wall goes on after it
f0=$(said AllGames "in focus")
adb shell am start -n "$HOME_AT" --es tab games --es games demo --es allgames all > /dev/null 2>&1
said_after AllGames "in focus" "$f0" 60; sleep 12
shot games-view-wall
key BACK; sleep 3
# A picture of one's own on a game: tried on, put on, and the game's screen wearing it
o0=$(said GamePictures "open ")
adb shell am start -n "$HOME_AT" --es tab games --es games demo --es gamepictures "'Super Mario World'" > /dev/null 2>&1
said_after GamePictures "open " "$o0" 80; sleep 10
shot game-picture
key DPAD_RIGHT; sleep 2; key DPAD_RIGHT; sleep 6
shot game-picture-try
key DPAD_CENTER; sleep 6
key DPAD_UP; sleep 2; key DPAD_RIGHT; sleep 8
shot game-picture-cover
key BACK; sleep 4
g_open "Super Mario World" channel-own-picture; key BACK; sleep 3
# A game with an evening of captures: its last three on the wall
g_open "Nova the Squirrel" channel-last-evening; key BACK; sleep 3
# The controller running low: dusk along the screen's foot
d0=$(g_said "dusk"); g_open "Super Mario World" channel-dusk "--ei padlevel 9"
[ "$(g_said "dusk")" -gt "$d0" ] || fail "a controller at 9 % never brought the dusk"
key BACK; sleep 3
# (a PC game's start once its art stands alone: its name stays, and where it starts)
s0=$(g_said "showing ")
adb shell am start -n "$HOME_AT" --es tab games --es games demo --es channel "'Hades II'" --ef channellift 0.8 > /dev/null 2>&1
g_wait "showing " "$s0" 80; sleep 4
s0=$(g_said "lifted"); key DPAD_CENTER; g_wait "lifted" "$s0" 30; sleep 5
SHOT_NOW=1 shot channel-start-pc-said
sleep 16
# The game's own picture held over its player's black start, until the player draws
s0=$(g_said "showing "); h0=$(said GameHold "held"); d0=$(said GameHold "stands after"); l0=$(said GameHold "lifted after")
adb shell am start -n "$HOME_AT" --es tab games --es games demo --es channel "'Super Mario World'" --ef holdfor 24 > /dev/null 2>&1
g_wait "showing " "$s0" 80; sleep 4; key DPAD_CENTER
said_after GameHold "held" "$h0" 60 || fail "a game's picture never stood over its start"
# (its window is drawn by the same thread that puts the channel away: seconds on the emulator)
said_after GameHold "stands after" "$d0" 40 || fail "a game's picture was held and never drawn"
sleep 3; SHOT_NOW=1 shot game-held
said_after GameHold "lifted after" "$l0" 60 || fail "a game's picture never left its game"
sleep 4; key BACK; sleep 3
# Left alone, the room plays itself: last evening's pictures on the large screen; a press brings it back
s0=$(g_said "showing "); r0=$(g_said "plays itself")
adb shell am start -n "$HOME_AT" --es tab games --es games demo --es channel "'Nova the Squirrel'" --ef reelafter 5 > /dev/null 2>&1
g_wait "showing " "$s0" 80
g_wait "plays itself" "$r0" 80 || fail "the room never played itself"
g_wait "reel stands" 0 40; sleep 7; SHOT_NOW=1 shot channel-reel
r0=$(g_said "the room again"); key DPAD_RIGHT; g_wait "the room again" "$r0" 30 || fail "a press never brought the room back"
sleep 5; shot channel-reel-back
key BACK; sleep 3
# Every save on a phone: the sheet, a copy taken as a phone's browser would, and one put back with a
# game the box lacks and an older save of one it has (the box's own toybox runs the real scripts)
s0=$(g_said "showing "); h0=$(said RetroBags "here:")
adb shell am start -n "$HOME_AT" --es tab games --es games demo --es channel "'Super Mario World'" --es savesaway 1 > /dev/null 2>&1
said_after RetroBags "here:" "$h0" 80 || fail "the saves were never counted"
sleep 12; shot saves-away
away_url=$(adb logcat -d -s RetroBags:I | grep -o "open http://[^ ]*" | tail -n 1 | sed 's/^open //; s/#.*//')
if [ -n "$away_url" ]; then
  away_port=$(echo "$away_url" | sed -E 's#http://[^:]+:([0-9]+)/.*#\1#'); away_at="http://127.0.0.1:$away_port/$(echo "$away_url" | sed -E 's#http://[^/]+/##')"
  adb forward "tcp:$away_port" "tcp:$away_port" > /dev/null
  { curl -s "$away_at/saves"; echo; curl -s -D - -o /tmp/saves.zip "$away_at/saves.zip"; python3 -m zipfile -l /tmp/saves.zip; } > "$OUT/saves-away.txt" 2>&1
  python3 - <<'PY' >> "$OUT/saves-away.txt" 2>&1 || true
import zipfile
a = zipfile.ZipFile('/tmp/saves.zip'); b = zipfile.ZipFile('/tmp/back.zip', 'w', zipfile.ZIP_DEFLATED)
for i in a.infolist():
    b.writestr(i, b'an older one' if i.filename in ('SNES/Super Mario World.srm', 'PSP/PPSSPP/PSP/SAVEDATA/DEMO1/DATA.BIN') else a.read(i))
b.writestr('GBA/Pocket Demo.srm', b'x' * 900); b.close()
PY
  said_after RetroBags "sheet: A copy is on" 0 30 || fail "a copy taken was never said"
  sleep 3; curl -s -X POST --data-binary @/tmp/back.zip "$away_at/putback" >> "$OUT/saves-away.txt"
  grep -q "1 game put back" "$OUT/saves-away.txt" && grep -q "1 older save set" "$OUT/saves-away.txt" && grep -q "1.*differs from the box" "$OUT/saves-away.txt" || fail "saves put back from a file were not what they should be"
  said_after RetroBags "games=5" 0 40; sleep 8; shot saves-away-back
  curl -s -X POST -d '' "$away_at/change" >> "$OUT/saves-away.txt"; curl -s -X POST -d '' "$away_at/change?undo=1" >> "$OUT/saves-away.txt"
  grep -q "own are kept" "$OUT/saves-away.txt" && grep -q "own are back" "$OUT/saves-away.txt" || fail "a save changed for the file's was not, or not back again"
  adb forward --remove "tcp:$away_port" > /dev/null 2>&1
  cat "$OUT/saves-away.txt"
fi
# A stick in the box: switched on it keeps a copy at once, read back; and back from it here on the TV
s0=$(said RetroStick "kept on"); key DPAD_UP; sleep 1; key DPAD_CENTER
said_after RetroStick "kept on" "$s0" 120 || fail "no copy of the saves came on the stick"
sleep 9; shot saves-stick
s0=$(said RetroStick "sheet:"); key DPAD_DOWN; sleep 2
# (the days on it, the newest first, and a copy from a box before this one beside them)
adb shell "run-as $PKG sh -c 'cd files/stick-demo/*/ && cp Saves*.zip \"Saves 2026-12-28 (box 0b1e, 61 games).zip\"'" || adb shell "su 0 sh -c 'cd /data/data/$PKG/files/stick-demo/*/ && cp Saves*.zip \"Saves 2026-12-28 (box 0b1e, 61 games).zip\"'"
# (and this game's own gone from the box since: it is the one that comes back)
adb shell "run-as $PKG sh -c 'rm -f cache/saves/demo/SNES/Super*'" || adb shell "su 0 sh -c 'rm -f /data/data/$PKG/cache/saves/demo/SNES/Super*'"
sleep 6; d0=$(said RetroStick "days:"); key DPAD_CENTER
said_after RetroStick "days:" "$d0" 30 || fail "the days on the stick were never shown"
sleep 4; shot saves-stick-days
# (that day's games: all of it, or one of them alone)
d0=$(said RetroStick "in it:"); key DPAD_CENTER
said_after RetroStick "in it:" "$d0" 40 || fail "what is in the day's copy was never read"
sleep 5; shot saves-stick-games
key DPAD_DOWN; sleep 2; key DPAD_CENTER
said_after RetroStick "sheet:" "$s0" 120 || fail "the stick's copy was never put back"
adb logcat -d -s RetroStick:I | grep "sheet:" | tail -n 1 | grep -q "already as it was\|is back\|set under" || fail "one game alone was never put back from the stick"
sleep 6; shot saves-stick-back
# (on from it: that game's channel with its saves beside it)
key DPAD_CENTER; sleep 8; shot saves-stick-onward; key BACK; sleep 2
adb logcat -d -s RetroStick:V | tail -n 20
adb logcat -d -s RetroBags:V RetroStick:V GameHold:V >> "$OUT/saves-away.txt" 2>&1
key BACK; sleep 2; key BACK; sleep 3
adb logcat -d -s HomeCaptures:I CaptureUse:V GamePictures:V GameFaces:V HomeGames:I > "$OUT/game-captures.txt" 2>&1
tail -n 60 "$OUT/game-captures.txt"
adb logcat -d -s GameChannel:V GameThemes:V AllGames:I RetroLibrary:I HomeVeil:I > "$OUT/game-channel.txt" 2>&1
grep -q "AllGames.*play " "$OUT/game-channel.txt" || echo "::warning::Start in a channel never started the game"
grep -q "GameThemes.*playing " "$OUT/game-channel.txt" || echo "::warning::no theme ever played in a channel"
grep "GameChannel\|GameThemes" "$OUT/game-channel.txt" | tail -n 60
