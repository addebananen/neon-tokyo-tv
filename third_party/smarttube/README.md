# SmartTube's YouTube engine

Neon Tokyo's YouTube mode (`app/src/main/java/com/lumera/app/youtube`) runs on the engine of
[SmartTube](https://github.com/yuliskov/SmartTube) by Yuriy Liskov: sign-in with a TV code,
YouTube's own feeds, stream formats, SponsorBlock. Only the engine is used; every screen is Neon
Tokyo's own.

| Folder | Upstream | Path there |
| --- | --- | --- |
| `youtubeapi/src/main` | [MediaServiceCore](https://github.com/yuliskov/MediaServiceCore) | `youtubeapi/src/main` |
| `mediaserviceinterfaces/src/main` | MediaServiceCore | `mediaserviceinterfaces/src/main` |
| `sharedutils/src/main` | [SharedModules](https://github.com/yuliskov/SharedModules) | `sharedutils/src/main` |
| `commons-io/src/main` | SharedModules | `commons-io-2.8.0/src/main` |

The upstream commits in use are in `UPSTREAM`. The source is unchanged except for:

- each module's `AndroidManifest.xml` (no `package`, which AGP 8 refuses; no `usb.host` feature),
- `sharedutils/.../okhttp/OkHttpCommons.java`: the debug-only OkHttpProfiler left out,
- `youtubeapi/.../lounge/LoungeService.java`: `setScreenName()`, the name phones see for the screen
  (`tools/smarttube-lounge-name.py`),
- every Kotlin file gets `@file:Suppress("DEPRECATION_ERROR")` (`tools/smarttube-okhttp4.py`): the engine
  is written for OkHttp 3, whose calls OkHttp 4 still has but marks as errors for Kotlin.

The build files (`build.gradle.kts`) and `consumer-rules.pro` are ours.

**Updating:** `tools/sync-smarttube.sh` fetches the latest upstream, copies it in and re-applies the
changes above. The nightly workflow `.github/workflows/smarttube-sync.yml` runs it and opens a pull
request to `dev` when SmartTube changed; the usual build and TV test decide whether it goes on.

License: GPL-3.0 (`LICENSE`), the same as Neon Tokyo.
