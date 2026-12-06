# SK3 test files (Neon Tokyo OS)

Our own test patterns, made from scratch by `make.sh` in CI and put on the GitHub pre-release
`sk3-testfiles`. Each file shows SMPTE colour bars, a white bar that sweeps across (a stutter in its
motion is judder or a dropped frame) and its own name with a frame counter.

| Files | What the box should do |
|---|---|
| `fps-23.976 … fps-60` (HEVC 4K) | Switch the TV to the same rate (23.976 → 23.976 Hz, 25 → 50 Hz if there is no 25, …) and back to 60 Hz after |
| `sdr-h264-1080p-23.976` | Hardware H.264, 23.976 Hz |
| `hdr10-hevc-2160p` | HDR10 on the TV |
| `hdr10plus-hevc-2160p` | HDR10+ on the TV (owners say the SK3 may fall back to HDR10) |
| `hlg-hevc-2160p-50` | HLG at 50 Hz |
| `dv81-hevc-2160p` (.mkv and .mp4) | Dolby Vision on the TV, never above 60 Hz |
| `av1-hdr10-2160p-59.94`, `vp9-hdr10-2160p-60` | Hardware AV1 / VP9 profile 2, like YouTube's 4K HDR |
| `bitrate-80m-hevc-hdr10`, `bitrate-40m-av1` | Film grain at UHD Blu-ray and heavy YouTube bitrates: 0 dropped frames |
| `audio-*` | Each speaker in turn, front left first. AC-3, E-AC-3, DTS and TrueHD go out packed to the soundbar/receiver (passthrough); FLAC and AAC are decoded |

## Not made here

Only Dolby's and DTS' own encoders make these, so use your own files for them (a UHD Blu-ray remux
or a WEB-DL you own) and drop them in the same folder; the script plays them too:

- Dolby Atmos (E-AC-3 JOC, TrueHD Atmos), DTS:X
- Dolby Vision profile 5 (streaming) and profile 7 (UHD Blu-ray, with its enhancement layer)

## Measuring

On the PC, with Neon Tokyo OS on the box and a profile picked once:

```powershell
.\sk3-measure.ps1 -Box 192.168.1.50
```

It downloads the files once to `%USERPROFILE%\NeonTV\testfiles`, plays each in Neon's own player
for 20 s and writes a table to `%USERPROFILE%\NeonTV\measure-<time>\`: the TV mode it switched to,
the decoder, HDR, sound passthrough, dropped frames, and whether the mode went back to 60 Hz.
