# Neon Tokyo OS health pass

Android 12 emulator, Physical size: 1920x1080, density 320. Software GPU: frame times mean nothing here; start times, memory, threads, leaks, StrictMode and CPU behind other apps do.

## Starts (ms to the first frame, am start -W)

- Skia programs linked at a cold Home (first 20 s): 57 (shaders compiled: 171, trace lines: 115497)
- Home cold: 540 (cold) 466 (cold) 558 (cold) · Home from another app (running): 56 · Android's own settings cold on this runner: 609 622 604
- Film app first start: 123 · again (in memory, WARM): 453 · YouTube first start: 475

- Films played in the soak: 6 of 6 · decoders the app held behind each round, on Home: 0, 0, 0, 0, 0, 0
## Memory and resources per round (after two full GCs)

| round | PSS MB | Java MB | native MB | graphics MB | threads | open files | activities | leaked |
|---|---|---|---|---|---|---|---|---|
| home | 158 | 7 | 53 | 0 | 73 | 243 | 1 | 0 |
| films | 239 | 9 | 122 | 0 | 129 | 343 | 2 | 0 |
| youtube | 346 | 13 | 154 | 0 | 163 | 539 | 3 | 0 |
| base | 334 | 14 | 140 | 0 | 138 | 538 | 3 | 0 |
| round1 | 307 | 18 | 95 | 0 | 114 | 593 | 2 | 0 |
| round2 | 341 | 18 | 128 | 0 | 112 | 642 | 2 | 0 |
| rebuilt | 347 | 25 | 126 | 0 | 114 | 638 | 2 | 0 |
| round3 | 328 | 19 | 108 | 0 | 111 | 649 | 2 | 0 |
| round4 | 343 | 19 | 120 | 0 | 115 | 671 | 2 | 0 |
| round5 | 342 | 19 | 117 | 0 | 113 | 678 | 2 | 0 |
| round6 | 355 | 19 | 129 | 0 | 110 | 675 | 2 | 0 |

Growth from round 2 to round 6: PSS 14 MB, Java 1 MB (from rounds 1-2's higher), threads -2, open files -6, pictures' buffers 13 (the least of the last two rounds against the most of rounds 2-3).
- PSS in kB at round2: code=149800 stack=3552 graphics=0 java-heap=19152 native-heap=136324 system=19712 total-pss=348976 private-other=20436 total-swap=0 shared=161344
- PSS in kB at round6: code=149980 stack=3060 graphics=0 java-heap=20524 native-heap=149576 system=19639 total-pss=363683 private-other=20904 total-swap=0 shared=161652
After every screen was rebuilt: Java 6 MB over the warmed-up level.

## Idle (CPU of one core, averaged over 60 s)

- Home settled: 0.7% · behind another app: 0.1% (threads then: 96)
- Home settled, by thread: RenderThread 0.4%, om.neontokyo.os 0.2%, DefaultExecutor 0.1%, NeonGlass 0.0%, www.youtube.com 0.0%
- Frames drawn by the app's windows in that minute: 4
- Bitmaps held at the end of the soak: Bitmaps: 218, 104.3 MB as ARGB_8888; 2 of 4 MB or more
  - 7.9 MB  1920x1080  <- androidx.compose.ui.graphics.AndroidImageBitmap.bitmap  <- static com.lumera.app.launcher.PaintingCache.home
  - 7.9 MB  1920x1080  <- androidx.compose.ui.graphics.AndroidImageBitmap.bitmap  <- java.util.LinkedHashMap$LinkedHashMapEntry.value  <- com.lumera.app.launcher.TideStills$pictures$1.head
- Behind another app, by thread: om.neontokyo.os 0.0%, neon-watchdog 0.0%
- The main thread was woken 7.5 times a second with Home settled, 1.7 behind another app (YouTube and the film app open behind it)
- The glass meanwhile: 5x first frame on the surface (relit true); 4x surface gone; 4x surface 1920x1080

## The relit film drawn smaller (what a slow chip gets)

- Half size, stretched: whole (brightness 83 against 83 at full size)

## Problems

- Uncaught exceptions thrown by the probe (a thread's, a coroutine's on main and on IO, a queue's, a focus asked of nothing): 6 of 6 lines: lived through
- Focus asked of what isn't on the screen, in the walk: 0 place(s) 
- Crashes of the OS app: 0 · exceptions caught instead of a crash: 0 · ANRs of the OS app: 0 (in its own code: 0, waiting on the emulator's draw or idle: 0; all ANRs: 0, dialogs answered: 0) · main-thread freezes (> 5 s on the emulator): 2 (RenderThread in the dumps: shader compile 1, waiting for a buffer 1) · StrictMode kinds: 40

### StrictMode, most frequent (count, where: main = main thread, vm = leaks)

```
12x main DiskReadViolation SmartHome$$ExternalSyntheticLambda1.invoke:1326
6x main DiskReadViolation ProfileScreenKt.OsNeonWordmark:56 < ProfileScreenKt.WelcomeView:540 < ProfileScreenKt$ProfileScreen$1$2.invoke:90 < ProfileScreenKt$ProfileScreen$1$2.invoke:1
3x main DiskReadViolation ProfileScreenKt.OsNeonWordmarkSmall:100 < ProfileScreenKt.OsWizardNameStep:475 < ProfileScreenKt.WizardNameStep:122 < ProfileScreenKt$ProfileScreen$1$2.invoke:73
3x main DiskReadViolation NeonStartScene.<init>:67 < NeonFilmStartKt.NeonFilmStart:375 < PlayerExtrasKt.StartCurtain-lVb_Clg:412 < BasePlayerScaffoldKt.BasePlayerScaffold-jXdEk9A:9381
3x main DiskReadViolation ExoPlayerBackend.Content$lambda$14$lambda$13:12 < ExoPlayerBackend.$r8$lambda$SzZ-r9SAZpCx0UQ-5i5d638aoyY:0 < ExoPlayerBackend$$ExternalSyntheticLambda5.invoke:23 < OsMultiviewKt$$ExternalSyntheticLambda7.invoke:303
2x main DiskReadViolation MainActivity.splashEnabled:42 < MainActivity.splashEnabledAtLaunch:21 < MainActivity.onCreate:113
1x main DiskReadViolation ChannelPictures.init:30 < YouTubeActivity.onCreate:77
1x main DiskReadViolation MusicDiary.init:18 < YouTubeActivity.onCreate:22
1x main DiskReadViolation OsSeriesTracks.describedFirst:9 < BasePlayerScaffoldKt.BasePlayerScaffold-jXdEk9A:2277 < PlayerScreenKt.PlayerScreen:5666 < MainActivity$onCreate$2$1$13$1$1.invoke:450
1x main DiskReadViolation ProfileConfigurationManager.prefs_delegate$lambda$0:6 < ProfileConfigurationManager.$r8$lambda$B3ZU5zhYIV-Se_Dmnjsia3Y3xkw:0 < ProfileConfigurationManager.getPrefs:2 < ProfileConfigurationManager.getLastActiveProfileId:0
1x main DiskReadViolation YtSeries.all:29 < YtSeries.upNextAt:12 < HomeRows.withNext:62 < YtModel.localResume:117
1x main DiskReadViolation ProfileConfigurationManager.getLastActiveProfileId:8 < MainActivity.splashEnabled:4 < MainActivity.splashEnabledAtLaunch:21 < MainActivity.onCreate:113
1x main DiskReadViolation YtGuest.prefs:15 < YtSeries.all:23 < YtSeries.upNextAt:12 < HomeRows.withNext:62
1x main DiskReadViolation YtFollows.all:26 < YtModel$loadHomeExtras$1.invokeSuspend:464 < YtModel.loadHomeExtras:16 < YtModel.ensure:125
1x main DiskReadViolation YtGuest.prefs:15 < YtDropped.read:17 < YtDropped.init:20 < YouTubeActivity.onCreate:27
1x main DiskReadViolation LocalResume.load:30 < LocalResume.watching:1 < YtModel.localResume:11 < YtModel.access$localResume:0
1x main DiskReadViolation YtGuest.prefs:15 < YtLocalLists.items:34 < YtLocalLists.nope:22 < YtLocalLists.without:10
1x main DiskReadViolation YtPassed.read:37 < YtPassed.last:11 < YtModel.load$lambda$174:25 < YtModel.$r8$lambda$3CfWCG5KMnGZtBqAY5pQODwbiEE:0
1x main DiskReadViolation YtGuest.wake:29 < YtEngine.begin:93 < YtEngine.init:16 < YtCast.start:36
1x main DiskReadViolation YtEngine.begin:27 < YtEngine.init:16 < YtCast.start:36 < NeonHomeActivity.onResume$lambda$5:23
1x main DiskReadViolation YtGuest.wake:23 < YtEngine.begin:93 < YtEngine.init:16 < YtCast.start:36
1x main DiskReadViolation LyricsFinder.init:20 < YouTubeActivity.onCreate:197
1x main DiskReadViolation PlayerPrefs.statsOn:13 < BasePlayerScaffoldKt.BasePlayerScaffold-jXdEk9A:3093 < PlayerScreenKt.PlayerScreen:5666 < MainActivity$onCreate$2$1$13$1$1.invoke:450
1x main DiskReadViolation BrowsePrefs.profile:4 < BrowsePrefs.sort:18 < GridViewScreenKt.GridViewScreen:591 < MainActivity$onCreate$2$1$13$1$1.invoke:217
1x main DiskReadViolation PlayerPrefs.statsOn:20 < BasePlayerScaffoldKt.BasePlayerScaffold-jXdEk9A:3093 < PlayerScreenKt.PlayerScreen:5666 < MainActivity$onCreate$2$1$13$1$1.invoke:450
```

First stack of each kind: health-strict.txt. Freezes: health-stalls.txt (Android's own dumps of the first ones, RenderThread included: health-stall-dumps.txt).
Threads by name per round: health-threads.txt, open files by kind: health-files.txt. The app's own journal: health-journal.txt.
