#!/usr/bin/env bash
# The YouTube player's stand-in for the OS passes (YouTube sends no video streams to cloud
# addresses, so every video showed "Can't play this video"): Adrian's own Ice Lake and Deep Blue
# films made into one 3:42 "video", with a storyboard sheet (5x5 pictures along it, as YouTube's
# own seek preview) and English subtitles. The OS app plays it in place of YouTube's streams when
# YouTubeActivity is opened with the `standin` extras (see os-motion.sh, part c); names, channel,
# up next and chapters stay YouTube's.
#   yt-standin.sh <out dir>   ->  standin.mp4, board.jpg, each.txt (ms per picture), standin.vtt
set -eu
OUT="$1"
RAW="$(dirname "$0")/../../app/src/main/res/raw"
mkdir -p "$OUT"
command -v ffmpeg > /dev/null || { sudo apt-get update -qq > /dev/null && sudo apt-get install -y -qq ffmpeg > /dev/null; }
# 960x540 at 30 fps (the 1080p emulator's decoder keeps up), a soft tone for sound
ffmpeg -hide_banner -loglevel error -y -i "$RAW/home_style_icelake.mp4" -i "$RAW/home_style_deepblue.mp4" \
  -f lavfi -i "sine=frequency=196:sample_rate=48000:duration=74" \
  -filter_complex "[0:v]scale=960:540,fps=30,setsar=1[a];[1:v]scale=960:540,fps=30,setsar=1[b];[a][b]concat=n=2:v=1:a=0[v]" \
  -map "[v]" -map 2:a -c:v libx264 -preset veryfast -crf 26 -g 60 -pix_fmt yuv420p -c:a aac -b:a 64k \
  -movflags +faststart "$OUT/one.mp4"
ffmpeg -hide_banner -loglevel error -y -stream_loop 2 -i "$OUT/one.mp4" -c copy -movflags +faststart "$OUT/standin.mp4"
rm -f "$OUT/one.mp4"
# An upright 20 s stand-in for Shorts (540x960: the middle of the Deep Blue film), looping as Shorts do
ffmpeg -hide_banner -loglevel error -y -i "$RAW/home_style_deepblue.mp4" -f lavfi -i "sine=frequency=262:sample_rate=48000:duration=20" \
  -t 20 -vf "scale=-2:960,crop=540:960,fps=30,setsar=1" -map 0:v -map 1:a -c:v libx264 -preset veryfast -crf 26 -g 60 -pix_fmt yuv420p \
  -c:a aac -b:a 64k -shortest -movflags +faststart "$OUT/short.mp4" || echo "::warning::no upright stand-in for Shorts"
# A song's stand-in, sound alone in WebM/Opus as YouTube Music's are: the film's length, silent for its
# first second and a half and its last three, so what is done with a song's ends is heard to be done
ffmpeg -hide_banner -loglevel error -y -f lavfi -i "sine=frequency=220:sample_rate=48000:duration=217.5" -f lavfi -i "sine=frequency=277:sample_rate=48000:duration=217.5" \
  -filter_complex "[0:a][1:a]amix=inputs=2,adelay=1500:all=1,apad=pad_dur=3,aformat=channel_layouts=stereo[s]" -map "[s]" \
  -c:a libopus -b:a 96k "$OUT/song.webm" || echo "::warning::no stand-in for songs"
dur=$(ffprobe -v error -show_entries format=duration -of csv=p=0 "$OUT/standin.mp4")
each=$(python3 -c "print(int(float('$dur') * 1000 / 25))")
echo "$each" > "$OUT/each.txt"
ffmpeg -hide_banner -loglevel error -y -i "$OUT/standin.mp4" -vf "fps=1000/$each,scale=160:90,tile=5x5" -frames:v 1 -q:v 4 "$OUT/board.jpg"
# English subtitles every few seconds, as a video's own would run
python3 - "$OUT/standin.vtt" "$dur" <<'PY'
import sys
out, dur = sys.argv[1], float(sys.argv[2])
lines = ["The ice came early this year.", "We walked out at sunrise, before the wind.",
         "Listen. You can hear the lake settle.", "Down here the light comes in sideways.",
         "She swims with the shoal every evening.", "Nobody else knows the way down."]
def ts(s): return "%02d:%02d:%02d.%03d" % (s // 3600, s % 3600 // 60, s % 60, (s - int(s)) * 1000)
with open(out, "w") as f:
    f.write("WEBVTT\n\n")
    t, i = 2.0, 0
    while t + 3.5 < dur:
        f.write("%s --> %s\n%s\n\n" % (ts(t), ts(t + 3.5), lines[i % len(lines)]))
        t += 5.0; i += 1
PY
ls -la "$OUT"
