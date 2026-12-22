# AirPlay receiver (Neon Tokyo OS)

Screen sharing from an iPhone or iPad to Neon Tokyo OS, built into the box: the box is listed under
Screen Mirroring and AirPlay, with no app on either side. Only the OS edition (`-PntEdition=os`)
includes this module.

- From [jqssun/android-airplay-server](https://github.com/jqssun/android-airplay-server) (GPL-3.0,
  commit in `UPSTREAM`): its native bridge (`src/main/cpp`), service, renderers and mDNS code,
  without its app screens. It wraps [UxPlay](https://github.com/FDH2/UxPlay) (GPL-3.0), with
  libplist, OpenSSL (via openssl-cmake) and FFmpeg's ALAC/AAC decoders, fetched at fixed commits by
  `fetch.sh` before CMake runs.
- Neon Tokyo's changes: `AirPlayVideoPlayer` is an interface (the app plays AirPlay Video with its
  own ExoPlayer), `AirPlayService` has hooks for the app (`current`, `start`, `stop`,
  `videoPlayerFactory`, `launchIntent`, `dropSenders`), no local-network permission check (Android
  12 box), no download of videos, and its own notification words.
- UxPlay patch `0010-keep-serving-after-interrupted-select.patch` (ours): a signal to the process
  (Android dumps every thread's stack for an ANR or a bug report) no longer ends the receiver's
  network loops, which left the box listed but deaf until it was turned off and on.
- The app side: `app/src/os/java/com/lumera/app/os/share/` and the screen-sharing screen
  (`launcher/ScreenShareActivity.kt`).
