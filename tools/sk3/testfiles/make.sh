#!/usr/bin/env bash
# Neon Tokyo OS test files for the SK3: our own patterns, made from scratch, so they can be shared.
# Each file plays a test card with a white bar sweeping across (judder and dropped frames show as a
# stutter) and its own name burned in. Writes the files and manifest.csv (what each should do) to $1.
#
# Needs: ffmpeg (libx264, libx265, libsvtav1 or libaom, libvpx), mkvtoolnix,
#        dovi_tool and hdr10plus_tool on PATH (cargo install dovi_tool hdr10plus_tool).
# Not made here, because only Dolby's/DTS' own encoders make them: Atmos (E-AC-3 JOC, TrueHD),
# DTS:X and Dolby Vision profile 5/7. Those come from your own files (README.md).
set -uo pipefail
out="$(realpath -m "${1:-testfiles}")"
mkdir -p "$out"; cd "$out"
work="$(mktemp -d)"
font=/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf
D=${DUR:-20}
echo "file,video,width,height,fps,hdr,audio,channels,passthrough" > manifest.csv
made() { echo "$1" >> manifest.csv; echo "made ${1%%,*} ($(du -h "${1%%,*}" | cut -f1))"; }
failed() { echo "FAILED: $*"; echo "$*" >> FAILED.txt; }

# The picture: SMPTE bars, a sweeping bar and the file's name, into the array S.
# $1 size, $2 rate (as a fraction), $3 label
src() {
  local size="$1" rate="$2" label="$3" w="${1%x*}"
  S=(-f lavfi -i "smptehdbars=s=$size:r=$rate:d=$D" -f lavfi -i "color=white:s=$((w / 48))x${1#*x}:r=$rate:d=$D"
     -filter_complex "[0:v][1:v]overlay=x='mod(t*$((w / 2))\,W)':y=0:shortest=1,drawtext=fontfile=$font:text='$label  %{n}':x=60:y=60:fontsize=$((w / 40)):fontcolor=white:box=1:boxcolor=black@0.6")
}
X265_SDR="-c:v libx265 -preset ultrafast -crf 26 -pix_fmt yuv420p"
HDR10_PARAMS="colorprim=bt2020:transfer=smpte2084:colormatrix=bt2020nc:master-display=G(13250,34500)B(7500,3000)R(34000,16000)WP(15635,16450)L(10000000,1):max-cll=1000,400:hdr10=1:hdr10-opt=1:repeat-headers=1"
X265_HDR10="-c:v libx265 -preset ultrafast -crf 24 -pix_fmt yuv420p10le -x265-params $HDR10_PARAMS -color_primaries bt2020 -color_trc smpte2084 -colorspace bt2020nc"

# 1. Frame rates: one HEVC 4K SDR file per rate; the box should switch the TV to the same rate
for r in 24000/1001:23.976 24:24 25:25 30000/1001:29.97 30:30 50:50 60000/1001:59.94 60:60; do
  frac="${r%%:*}"; name="${r##*:}"; f="fps-$name-hevc-2160p.mkv"
  src 3840x2160 "$frac" "$name fps"
  ffmpeg -nostdin -loglevel error -y "${S[@]}" $X265_SDR -an "$f" \
    && made "$f,hevc,3840,2160,$name,sdr,,," || failed "$f"
done

# 2. SDR H.264 1080p, the most common file there is
f=sdr-h264-1080p-23.976.mp4
src 1920x1080 24000/1001 "H.264 SDR"
ffmpeg -nostdin -loglevel error -y "${S[@]}" -c:v libx264 -preset veryfast -crf 20 -pix_fmt yuv420p -an "$f" \
  && made "$f,avc,1920,1080,23.976,sdr,,," || failed "$f"

# 3. HDR10 (static metadata), the base of the DV and HDR10+ files too
src 3840x2160 24000/1001 "HDR10"
ffmpeg -nostdin -loglevel error -y "${S[@]}" $X265_HDR10 -an -f hevc "$work/hdr10.hevc" || failed hdr10.hevc
f=hdr10-hevc-2160p-23.976.mkv
mkvmerge -q -o "$f" --default-duration 0:24000/1001p "$work/hdr10.hevc" && made "$f,hevc,3840,2160,23.976,hdr10,,," || failed "$f"

# 4. HLG (broadcast HDR), 50 Hz like European TV
f=hlg-hevc-2160p-50.mkv
src 3840x2160 50 "HLG"
ffmpeg -nostdin -loglevel error -y "${S[@]}" -c:v libx265 -preset ultrafast -crf 24 -pix_fmt yuv420p10le \
  -x265-params "colorprim=bt2020:transfer=arib-std-b67:colormatrix=bt2020nc:repeat-headers=1" \
  -color_primaries bt2020 -color_trc arib-std-b67 -colorspace bt2020nc -an "$f" \
  && made "$f,hevc,3840,2160,50,hlg,,," || failed "$f"

# 5. HDR10+: dynamic metadata for every frame, put into the HDR10 stream
frames=$(python3 -c "print(round($D*24000/1001))")
python3 - "$frames" > "$work/hdr10plus.json" <<'PY'
import json, sys
n = int(sys.argv[1])
scenes = [{
    "LuminanceParameters": {
        "AverageRGB": 1500 + (i % 240) * 10,
        "LuminanceDistributions": {"DistributionIndex": [1, 5, 10, 25, 50, 75, 90, 95, 99],
                                   "DistributionValues": [10, 50, 100, 300, 800, 2000, 5000, 7000, 9000]},
        "MaxScl": [9500, 9500, 9500]},
    "NumberOfWindows": 1,
    "TargetedSystemDisplayMaximumLuminance": 0,  # profile A
    "SceneFrameIndex": i, "SceneId": 0, "SequenceFrameIndex": i} for i in range(n)]
json.dump({"JSONInfo": {"HDR10plusProfile": "A", "Version": "1.0"}, "SceneInfo": scenes,
           "SceneInfoSummary": {"SceneFirstFrameIndex": [0], "SceneFrameNumbers": [n]},
           "ToolInfo": {"Tool": "neon-tokyo", "Version": "1"}}, sys.stdout)
PY
f=hdr10plus-hevc-2160p-23.976.mkv
if hdr10plus_tool inject -i "$work/hdr10.hevc" -j "$work/hdr10plus.json" -o "$work/hdr10plus.hevc"; then
  mkvmerge -q -o "$f" --default-duration 0:24000/1001p "$work/hdr10plus.hevc" && made "$f,hevc,3840,2160,23.976,hdr10+,,," || failed "$f"
else failed "$f (hdr10plus_tool)"; fi

# 6. Dolby Vision profile 8.1 (HDR10 base + RPU), in MKV and MP4 like a WEB-DL
cat > "$work/dv.json" <<JSON
{"cm_version": "V40", "profile": "8.1", "length": $frames,
 "level6": {"max_display_mastering_luminance": 1000, "min_display_mastering_luminance": 1,
            "max_content_light_level": 1000, "max_frame_average_light_level": 400}}
JSON
if dovi_tool generate -j "$work/dv.json" -o "$work/rpu.bin" && dovi_tool inject-rpu -i "$work/hdr10.hevc" --rpu-in "$work/rpu.bin" -o "$work/dv81.hevc"; then
  f=dv81-hevc-2160p-23.976.mkv
  mkvmerge -q -o "$f" --default-duration 0:24000/1001p "$work/dv81.hevc" && made "$f,hevc,3840,2160,23.976,dolby-vision,,," || failed "$f"
  f=dv81-hevc-2160p-23.976.mp4
  # the MKV carries the DV record; ffmpeg copies it into the MP4 as dvcC with the dvh1 tag
  ffmpeg -nostdin -loglevel error -y -i "${f%.mp4}.mkv" -c copy -tag:v dvh1 -strict unofficial "$f" \
    && made "$f,hevc,3840,2160,23.976,dolby-vision,,," || failed "$f"
else failed "dv81 (dovi_tool)"; fi

# 7. AV1 10-bit HDR10 at 59.94 (YouTube's 4K HDR), and VP9 profile 2 HDR10 (YouTube's older 4K HDR)
f=av1-hdr10-2160p-59.94.mkv
enc="-c:v libsvtav1 -preset 12 -crf 35 -svtav1-params enable-hdr=1"
ffmpeg -hide_banner -encoders 2>/dev/null | grep -q libsvtav1 || enc="-c:v libaom-av1 -cpu-used 8 -row-mt 1 -crf 35 -b:v 0"
src 3840x2160 60000/1001 "AV1 HDR10"
ffmpeg -nostdin -loglevel error -y "${S[@]}" $enc -pix_fmt yuv420p10le \
  -color_primaries bt2020 -color_trc smpte2084 -colorspace bt2020nc -an -t 10 "$f" \
  && made "$f,av1,3840,2160,59.94,hdr10,,," || failed "$f"
f=vp9-hdr10-2160p-60.webm
src 3840x2160 60 "VP9 HDR10"
ffmpeg -nostdin -loglevel error -y "${S[@]}" -c:v libvpx-vp9 -profile:v 2 -deadline realtime -cpu-used 8 -row-mt 1 -b:v 25M \
  -pix_fmt yuv420p10le -color_primaries bt2020 -color_trc smpte2084 -colorspace bt2020nc -an -t 10 "$f" \
  && made "$f,vp9,3840,2160,60,hdr10,,," || failed "$f"

# 7b. Stress: film grain everywhere, so the decoder gets UHD Blu-ray bitrates (80 Mbit/s HEVC HDR10
# at 23.976) and YouTube's heaviest (AV1 4K 59.94 at 40 Mbit/s). 0 dropped frames is the bar.
src 3840x2160 24000/1001 "80 Mbit HEVC HDR10"
S[${#S[@]}-1]="${S[${#S[@]}-1]},noise=alls=45:allf=t"
f=bitrate-80m-hevc-hdr10-2160p-23.976.mkv
ffmpeg -nostdin -loglevel error -y "${S[@]}" ${X265_HDR10/-crf 24/-b:v 80M -maxrate 100M -bufsize 100M} -an "$f" \
  && made "$f,hevc,3840,2160,23.976,hdr10,,," || failed "$f"
src 3840x2160 60000/1001 "40 Mbit AV1 4K60"
S[${#S[@]}-1]="${S[${#S[@]}-1]},noise=alls=30:allf=t"
f=bitrate-40m-av1-2160p-59.94.mkv
e2="${enc/-crf 35 -b:v 0/-b:v 40M}"; e2="${e2/-crf 35/-b:v 40M}"
ffmpeg -nostdin -loglevel error -y "${S[@]}" $e2 -pix_fmt yuv420p10le -an -t 10 "$f" \
  && made "$f,av1,3840,2160,59.94,sdr,,," || failed "$f"

# 8. Sound: each speaker in turn (front left first), under a still 1080p picture.
# passthrough = the box should send it packed to the soundbar/receiver, not decode it.
tone() { # $1 channels, $2 layout
  local e="" i
  for ((i = 0; i < $1; i++)); do e+="${e:+|}if(eq(mod(floor(t)\,$1)\,$i)\,0.5*sin(2*PI*(440+$i*110)*t)\,0)"; done
  echo "-f lavfi -i aevalsrc=$e:c=$2:s=48000:d=$D"
}
pic="-f lavfi -i smptehdbars=s=1920x1080:r=24:d=$D"
audio() { # name codec channels layout passthrough extra...
  local f="audio-$1.mkv" codec="$2" ch="$3" layout="$4" pass="$5"; shift 5
  ffmpeg -nostdin -loglevel error -y $pic $(tone "$ch" "$layout") -vf "drawtext=fontfile=$font:text='$f':x=60:y=60:fontsize=48:fontcolor=white" \
    -c:v libx264 -preset veryfast -crf 28 "$@" -shortest "$f" && made "$f,avc,1920,1080,24,sdr,$codec,$ch,$pass" || failed "$f"
}
audio ac3-5.1 ac3 6 5.1 true -c:a ac3 -b:a 640k
audio eac3-5.1 eac3 6 5.1 true -c:a eac3 -b:a 768k
audio eac3-7.1 eac3 8 7.1 true -c:a eac3 -b:a 1024k
audio dts-5.1 dts 6 5.1 true -strict -2 -c:a dca -b:a 1509k
audio truehd-5.1 truehd 6 5.1 true -strict -2 -c:a truehd
audio flac-7.1 flac 8 7.1 false -c:a flac
audio aac-stereo aac 2 stereo false -c:a aac -b:a 256k

rm -rf "$work"
echo; cat manifest.csv; [ -f FAILED.txt ] && { echo; echo "not made:"; cat FAILED.txt; }
exit 0
