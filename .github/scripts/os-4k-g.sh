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
key DPAD_DOWN; sleep 10
shot street
key DPAD_RIGHT; sleep 8
shot street-next
key DPAD_CENTER; sleep 14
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
# Its options' mark, then its music in focus and opened
key DPAD_RIGHT; sleep 1; key DPAD_RIGHT; sleep 3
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
g_open "Mario Kart 64" channel-n64; key BACK; sleep 3
g_open "Tobu Tobu Girl" channel-handheld; key BACK; sleep 3
g_open "Midnight Expressway" channel-no-art; key BACK; sleep 3
g_open "Hades II" channel-pc; key BACK; sleep 3
g_open "Cyberpunk 2077" channel-pc-2; key BACK; sleep 3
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
g_wait "stands again" "$s0" 60 || fail "a game that didn't open left the channel dark"
sleep 4; shot channel-did-not-open
s0=$(g_said "stands again"); key DPAD_CENTER; sleep 1; key BACK
g_wait "stands again" "$s0" 40 || fail "Back while a game starts did nothing"
adb logcat -d -s GameChannel:I | grep -q "start left\|start called off" || echo "::warning::Back came too late to call the start off"
sleep 2; key BACK; sleep 3
adb logcat -d -s GameChannel:V GameThemes:V AllGames:I RetroLibrary:I HomeVeil:I > "$OUT/game-channel.txt" 2>&1
grep -q "AllGames.*play " "$OUT/game-channel.txt" || echo "::warning::Start in a channel never started the game"
grep -q "GameThemes.*playing " "$OUT/game-channel.txt" || echo "::warning::no theme ever played in a channel"
grep "GameChannel\|GameThemes" "$OUT/game-channel.txt" | tail -n 60
