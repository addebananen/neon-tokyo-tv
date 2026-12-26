# Neon Tokyo OS health pass

Android 12 emulator, Physical size: 1920x1080, density 320. Software GPU: frame times mean nothing here; start times, memory, threads, leaks, StrictMode and CPU behind other apps do.

## Starts (ms to the first frame, am start -W)

- Skia programs linked at a cold Home (first 20 s): 59 (shaders compiled: 177, trace lines: 154477)
- Home cold: 1266 (cold) 1057 (cold) 1105 (cold) · Home from another app (running): 96 · Android's own settings cold on this runner: 589 775 601
- Film app first start: 2774 · again (in memory, WARM): 334 · YouTube first start: 592

- Films played in the soak: 6 of 6 · decoders the app held behind each round, on Home: 0, 0, 0, 0, 0, 0
## Memory and resources per round (after two full GCs)

| round | PSS MB | Java MB | native MB | graphics MB | threads | open files | activities | leaked |
|---|---|---|---|---|---|---|---|---|
| base | 285 | 26 | 138 | 0 | 174 | 538 | 3 | 0 |
| round1 | 281 | 31 | 117 | 0 | 115 | 591 | 2 | 0 |
| round2 | 290 | 31 | 121 | 0 | 114 | 644 | 2 | 0 |
| rebuilt | 292 | 32 | 120 | 0 | 115 | 637 | 3 | 0 |
| round3 | 288 | 32 | 110 | 0 | 115 | 669 | 2 | 0 |
| round4 | 288 | 33 | 106 | 0 | 112 | 677 | 2 | 0 |
| round5 | 306 | 33 | 122 | 0 | 118 | 675 | 2 | 0 |
| round6 | 294 | 33 | 104 | 0 | 109 | 673 | 2 | 0 |

Growth from round 2 to round 6: PSS 3 MB, Java 1 MB (from rounds 1-2's higher), threads -6, open files -9, pictures' buffers 2 (the least of the last two rounds against the most of rounds 2-3).
- PSS in kB at round2: code=73280 stack=3700 graphics=0 java-heap=32636 native-heap=138720 system=24637 total-pss=296957 private-other=23984 total-swap=0 shared=171668
- PSS in kB at round6: code=73212 stack=3220 graphics=0 java-heap=34584 native-heap=139088 system=26595 total-pss=300895 private-other=24196 total-swap=0 shared=175836
After every screen was rebuilt: Java 0 MB over the warmed-up level.

## Idle (CPU of one core, averaged over 60 s)

- Home settled: 0.9% · behind another app: 0.1% (threads then: 94)
- Home settled, by thread: RenderThread 0.8%, om.neontokyo.os 0.3%, DefaultExecutor 0.1%, RxSchedulerPurg 0.0%, NeonGlass 0.0%
- Frames drawn by the app's windows in that minute: 5
- Bitmaps held at the end of the soak: Bitmaps: 218, 104.2 MB as ARGB_8888; 2 of 4 MB or more
  - 7.9 MB  1920x1080  <- androidx.compose.ui.graphics.AndroidImageBitmap.bitmap  <- static com.lumera.app.launcher.PaintingCache.home
  - 7.9 MB  1920x1080  <- androidx.compose.ui.graphics.AndroidImageBitmap.bitmap  <- java.util.LinkedHashMap$LinkedHashMapEntry.value  <- com.lumera.app.launcher.TideStills$pictures$1.head
- Behind another app, by thread: om.neontokyo.os 0.1%, www.youtube.com 0.0%, neon-watchdog 0.0%, airplay-server 0.0%, RxNewThreadSche 0.0%
- The glass meanwhile: 4x surface gone; 4x surface 1920x1080; 4x first frame on the surface (relit true)

## The relit film drawn smaller (what a slow chip gets)

- Half size, stretched: whole (brightness 87 against 83 at full size)

## Problems

- Uncaught exceptions thrown by the probe (a thread's, a coroutine's on main and on IO, a queue's, a focus asked of nothing): 6 of 6 lines: lived through
- Focus asked of what isn't on the screen, in the walk: 0 place(s) 
- Crashes of the OS app: 0 · exceptions caught instead of a crash: 0 · ANRs of the OS app: 0 (in its own code: 0, waiting on the emulator's draw or idle: 0; all ANRs: 0, dialogs answered: 0) · main-thread freezes (> 5 s on the emulator): 1 (RenderThread in the dumps: shader compile 1) · StrictMode kinds: 39

### StrictMode, most frequent (count, where: main = main thread, vm = leaks)

```
12x main DiskReadViolation YtParty.overBefore:62 < YouTubeActivity$onCreate$13$1$4$1$16$1.invokeSuspend:28
6x main DiskReadViolation YtParty.overBefore:150 < YouTubeActivity$onCreate$13$1$4$1$16$1.invokeSuspend:28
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
1x main DiskReadViolation YtParty.overBefore:156 < YouTubeActivity$onCreate$13$1$4$1$16$1.invokeSuspend:28
1x main DiskReadViolation YtParty.overBefore:70 < YouTubeActivity$onCreate$13$1$4$1$16$1.invokeSuspend:28
1x main DiskReadViolation YtGuest.prefs:15 < YtLocalLists.items:34 < YtLocalLists.nope:22 < YtLocalLists.without:10
1x main DiskReadViolation YtPassed.read:37 < YtPassed.last:11 < YtModel.load$lambda$174:25 < YtModel.$r8$lambda$3CfWCG5KMnGZtBqAY5pQODwbiEE:0
1x main DiskReadViolation OsSeriesTracks.describedFirst:15 < BasePlayerScaffoldKt.BasePlayerScaffold-jXdEk9A:2277 < PlayerScreenKt.PlayerScreen:5601 < MainActivity$onCreate$2$1$13$1$1.invoke:450
1x main DiskReadViolation BrowsePrefs.profile:4 < BrowsePrefs.sort:18 < GridViewScreenKt.GridViewScreen:591 < MainActivity$onCreate$2$1$13$1$1.invoke:217
1x main DiskReadViolation OsSpoilers.load:49 < DetailsViewModel.loadSpoilers:15 < DetailsScreenKt$DetailsScreenBody$22$6$9$1.invokeSuspend:11
1x main DiskReadViolation LyricsFinder.init:20 < YouTubeActivity.onCreate:190
1x main DiskReadViolation YtGuest.prefs:15 < LocalResume.load:21 < LocalResume.watching:1 < YtModel.localResume:11
1x main DiskReadViolation YtEngine.init:43 < YtCast.start:35 < NeonHomeActivity.onResume$lambda$5:23 < NeonHomeActivity.$r8$lambda$aB-iNNSUT3prJHbnF_we9ieXKlg:0
1x main DiskReadViolation YtGuest.prefs:15 < YtPassed.read:29 < YtPassed.last:11 < YtModel.load$lambda$174:25
1x main DiskReadViolation YtGuest.prefs:15 < YtFollows.all:20 < YtModel$loadHomeExtras$1.invokeSuspend:464 < YtModel.loadHomeExtras:16
```

First stack of each kind: health-strict.txt. Freezes: health-stalls.txt (Android's own dumps of the first ones, RenderThread included: health-stall-dumps.txt).
Threads by name per round: health-threads.txt, open files by kind: health-files.txt. The app's own journal: health-journal.txt.
