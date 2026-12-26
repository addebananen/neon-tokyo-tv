# Neon Tokyo OS health pass

Android 12 emulator, Physical size: 1920x1080, density 320. Software GPU: frame times mean nothing here; start times, memory, threads, leaks, StrictMode and CPU behind other apps do.

## Starts (ms to the first frame, am start -W)

- Skia programs linked at a cold Home (first 20 s): 59 (shaders compiled: 177, trace lines: 135120)
- Home cold: 861 (cold) 841 (cold) 770 (cold) · Home from another app (running): 42 · Android's own settings cold on this runner: 374 1857 442
- Film app first start: 2574 · again (in memory, WARM): 365 · YouTube first start: 327

- Films played in the soak: 6 of 6 · decoders the app held behind each round, on Home: 0, 0, 0, 0, 0, 0
## Memory and resources per round (after two full GCs)

| round | PSS MB | Java MB | native MB | graphics MB | threads | open files | activities | leaked |
|---|---|---|---|---|---|---|---|---|
| base | 318 | 26 | 173 | 0 | 176 | 557 | 3 | 0 |
| round1 | 301 | 31 | 135 | 0 | 116 | 585 | 2 | 0 |
| round2 | 296 | 31 | 123 | 0 | 114 | 620 | 2 | 0 |
| rebuilt | 299 | 32 | 121 | 0 | 113 | 615 | 3 | 0 |
| round3 | 278 | 33 | 94 | 0 | 112 | 637 | 2 | 0 |
| round4 | 312 | 33 | 127 | 0 | 116 | 672 | 2 | 0 |
| round5 | 296 | 32 | 105 | 0 | 111 | 662 | 2 | 0 |
| round6 | 294 | 33 | 95 | 0 | 109 | 645 | 2 | 0 |

Growth from round 2 to round 6: PSS -2 MB, Java 1 MB (from rounds 1-2's higher), threads -5, open files -14, pictures' buffers 9 (the least of the last two rounds against the most of rounds 2-3).
- PSS in kB at round2: code=73288 stack=3752 graphics=0 java-heap=32860 native-heap=144876 system=24796 total-pss=303388 private-other=23816 total-swap=0 shared=171848
- PSS in kB at round6: code=73276 stack=3088 graphics=0 java-heap=34788 native-heap=139604 system=26368 total-pss=301236 private-other=24112 total-swap=0 shared=175360
After every screen was rebuilt: Java 0 MB over the warmed-up level.

## Idle (CPU of one core, averaged over 60 s)

- Home settled: 0.7% · behind another app: 0.1% (threads then: 96)
- Home settled, by thread: RenderThread 0.5%, om.neontokyo.os 0.2%, DefaultExecutor 0.1%, NeonGlass 0.0%, airplay-server 0.0%
- Frames drawn by the app's windows in that minute: 4
- Bitmaps held at the end of the soak: Bitmaps: 213, 104.4 MB as ARGB_8888; 2 of 4 MB or more
  - 7.9 MB  1920x1080  <- androidx.compose.ui.graphics.AndroidImageBitmap.bitmap  <- java.util.LinkedHashMap$LinkedHashMapEntry.value  <- com.lumera.app.launcher.TideStills$pictures$1.head
  - 7.9 MB  1920x1080  <- androidx.compose.ui.graphics.AndroidImageBitmap.bitmap  <- static com.lumera.app.launcher.PaintingCache.home
- Behind another app, by thread: om.neontokyo.os 0.1%, neon-watchdog 0.0%
- The glass meanwhile: 4x surface gone; 4x surface 1920x1080; 4x first frame on the surface (relit true)

## The relit film drawn smaller (what a slow chip gets)

- Half size, stretched: whole (brightness 87 against 83 at full size)

## Problems

- Uncaught exceptions thrown by the probe (a thread's, a coroutine's on main and on IO, a queue's, a focus asked of nothing): 6 of 6 lines: lived through
- Focus asked of what isn't on the screen, in the walk: 0 place(s) 
- Crashes of the OS app: 0 · exceptions caught instead of a crash: 0 · ANRs of the OS app: 0 (in its own code: 0, waiting on the emulator's draw or idle: 0; all ANRs: 0, dialogs answered: 0) · main-thread freezes (> 5 s on the emulator): 1 (RenderThread in the dumps: shader compile 1) · StrictMode kinds: 39

### StrictMode, most frequent (count, where: main = main thread, vm = leaks)

```
12x main DiskReadViolation YtParty.overBefore:62 < YouTubeActivity$onCreate$13$1$5$1$16$1.invokeSuspend:28
6x main DiskReadViolation YtParty.overBefore:150 < YouTubeActivity$onCreate$13$1$5$1$16$1.invokeSuspend:28
2x main DiskReadViolation MainActivity.splashEnabled:42 < MainActivity.splashEnabledAtLaunch:21 < MainActivity.onCreate:113
1x main DiskReadViolation ChannelPictures.init:30 < YouTubeActivity.onCreate:77
1x main DiskReadViolation YtEngine.init:32 < YtCast.start:35 < NeonHomeActivity.onResume$lambda$5:23 < NeonHomeActivity.$r8$lambda$aB-iNNSUT3prJHbnF_we9ieXKlg:0
1x main DiskReadViolation MusicDiary.init:18 < YouTubeActivity.onCreate:22
1x main DiskReadViolation ProfileConfigurationManager.prefs_delegate$lambda$0:6 < ProfileConfigurationManager.$r8$lambda$B3ZU5zhYIV-Se_Dmnjsia3Y3xkw:0 < ProfileConfigurationManager.getPrefs:2 < ProfileConfigurationManager.getLastActiveProfileId:0
1x main DiskReadViolation YtSeries.all:29 < YtSeries.upNextAt:12 < HomeRows.withNext:62 < YtModel.localResume:117
1x main DiskReadViolation ProfileConfigurationManager.getLastActiveProfileId:8 < MainActivity.splashEnabled:4 < MainActivity.splashEnabledAtLaunch:21 < MainActivity.onCreate:113
1x main DiskReadViolation YtGuest.prefs:15 < YtSeries.all:23 < YtSeries.upNextAt:12 < HomeRows.withNext:62
1x main DiskReadViolation YtFollows.all:26 < YtModel$loadHomeExtras$1.invokeSuspend:464 < YtModel.loadHomeExtras:16 < YtModel.ensure:125
1x main DiskReadViolation YtGuest.prefs:15 < YtDropped.read:17 < YtDropped.init:20 < YouTubeActivity.onCreate:27
1x main DiskReadViolation LocalResume.load:30 < LocalResume.watching:1 < YtModel.localResume:11 < YtModel.access$localResume:0
1x main DiskReadViolation YtGuest.prefs:15 < YtLocalLists.items:34 < YtLocalLists.nope:22 < YtLocalLists.without:10
1x main DiskReadViolation YtGuest.prefs:15 < YtPassed.read:29 < YtPassed.last:11 < YtModel.load$lambda$187:25
1x main DiskReadViolation OsSeriesTracks.describedFirst:15 < BasePlayerScaffoldKt.BasePlayerScaffold-jXdEk9A:2277 < PlayerScreenKt.PlayerScreen:5601 < MainActivity$onCreate$2$1$13$1$1.invoke:450
1x main DiskReadViolation YtParty.overBefore:70 < YouTubeActivity$onCreate$13$1$5$1$16$1.invokeSuspend:28
1x main DiskReadViolation BrowsePrefs.profile:4 < BrowsePrefs.sort:18 < GridViewScreenKt.GridViewScreen:591 < MainActivity$onCreate$2$1$13$1$1.invoke:217
1x main DiskReadViolation YtParty.overBefore:156 < YouTubeActivity$onCreate$13$1$5$1$16$1.invokeSuspend:28
1x main DiskReadViolation OsSpoilers.load:49 < DetailsViewModel.loadSpoilers:15 < DetailsScreenKt$DetailsScreenBody$22$6$9$1.invokeSuspend:11
1x main DiskReadViolation LyricsFinder.init:20 < YouTubeActivity.onCreate:190
1x main DiskReadViolation YtGuest.prefs:15 < LocalResume.load:21 < LocalResume.watching:1 < YtModel.localResume:11
1x main DiskReadViolation YtEngine.init:43 < YtCast.start:35 < NeonHomeActivity.onResume$lambda$5:23 < NeonHomeActivity.$r8$lambda$aB-iNNSUT3prJHbnF_we9ieXKlg:0
1x main DiskReadViolation YtPassed.read:37 < YtPassed.last:11 < YtModel.load$lambda$187:25 < YtModel.$r8$lambda$GxVZlEqJzh5OsI97WsWdd_HPCaM:0
1x main DiskReadViolation YtGuest.prefs:15 < YtFollows.all:20 < YtModel$loadHomeExtras$1.invokeSuspend:464 < YtModel.loadHomeExtras:16
```

First stack of each kind: health-strict.txt. Freezes: health-stalls.txt (Android's own dumps of the first ones, RenderThread included: health-stall-dumps.txt).
Threads by name per round: health-threads.txt, open files by kind: health-files.txt. The app's own journal: health-journal.txt.
