# Neon Tokyo OS health pass

Android 12 emulator, Physical size: 1920x1080, density 320. Software GPU: frame times mean nothing here; start times, memory, threads, leaks, StrictMode and CPU behind other apps do.

## Starts (ms to the first frame, am start -W)

- Skia programs linked at a cold Home (first 20 s): 72 (shaders compiled: 216, trace lines: 197165)
- Home cold: 601 (cold) 534 (cold) 610 (cold) · Home from another app (running): 44 · Android's own settings cold on this runner: 662 2458 1902
- Film app first start: 210 · again (in memory, WARM): 67 · YouTube first start: 1763

- The remote answered (key to picture, on the emulator's software graphics):
  - OK down: 2 presses, half within 973 ms, 95 of 100 within 973, slowest 973 on MainActivity (its own work: half 0, 95 of 100 within 0), its frame begun: half 852, 95 of 100 within 852, nothing changed after 4 more (last on MainActivity), no button gave under 2
  - OK up: 4 presses, half within 1544 ms, 95 of 100 within 1604, slowest 1604 on MainActivity (its own work: half 5, 95 of 100 within 7), its frame begun: half 742, 95 of 100 within 889
  - arrow: 112 presses, half within 2282 ms, 95 of 100 within 7052, slowest 10236 on NeonHomeActivity (its own work: half 1, 95 of 100 within 8), its frame begun: half 556, 95 of 100 within 4078
  - Back: 73 presses, half within 881 ms, 95 of 100 within 2417, slowest 7819 on NeonHomeActivity (its own work: half 0, 95 of 100 within 5), its frame begun: half 396, 95 of 100 within 1720 (5 more than were seen drawn)
  - 0 buttons gave under a press
- Films played in the soak: 6 of 6 · decoders the app held behind each round, on Home: 0, 0, 0, 0, 0, 0
## Memory and resources per round (after two full GCs)

| round | PSS MB | Java MB | native MB | graphics MB | threads | open files | activities | leaked |
|---|---|---|---|---|---|---|---|---|
| home | 270 | 10 | 67 | 0 | 74 | 241 | 1 | 0 |
| films | 287 | 17 | 106 | 0 | 142 | 320 | 2 | 0 |
| youtube | 393 | 25 | 156 | 0 | 166 | 505 | 3 | 0 |
| base | 413 | 21 | 155 | 0 | 166 | 510 | 3 | 0 |
| round1 | 387 | 21 | 114 | 0 | 121 | 559 | 2 | 0 |
| round2 | 410 | 21 | 135 | 0 | 119 | 588 | 2 | 0 |
| rebuilt | 412 | 21 | 133 | 0 | 116 | 575 | 2 | 0 |
| round3 | 422 | 23 | 142 | 0 | 120 | 597 | 2 | 0 |
| round4 | 410 | 23 | 125 | 0 | 113 | 585 | 2 | 0 |
| round5 | 420 | 23 | 129 | 0 | 118 | 618 | 2 | 0 |
| round6 | 407 | 24 | 109 | 0 | 124 | 640 | 2 | 0 |
| beforeguide | 422 | 34 | 165 | 0 | 134 | 720 | 3 | 0 |
| bigguide | 472 | 49 | 160 | 0 | 135 | 666 | 3 | 0 |
| guidegone | 377 | 31 | 99 | 0 | 98 | 514 | 1 | 0 |

Growth from round 2 to round 6: PSS -3 MB, Java 3 MB (from rounds 1-2's higher), threads -2, open files 1, pictures' buffers 4 (the least of the last two rounds against the most of rounds 2-3).
- PSS in kB at round2: code=186288 stack=3536 graphics=0 java-heap=22472 native-heap=167356 system=18740 total-pss=420196 private-other=21804 total-swap=0 shared=160272
- PSS in kB at round6: code=186412 stack=3748 graphics=0 java-heap=25680 native-heap=160436 system=18873 total-pss=416953 private-other=21804 total-swap=0 shared=161088
After every screen was rebuilt: Java 0 MB over the warmed-up level.

## Idle (CPU of one core, averaged over 60 s)

- Home settled: 1.4% · behind another app: 0.1% (threads then: 103)
- Home settled, by thread: RenderThread 1.1%, om.neontokyo.os 0.1%, RxNewThreadSche 0.0%, DefaultExecutor 0.0%, neon-watchdog 0.0%
- Frames drawn by the app's windows in that minute: 4
- Bitmaps held at the end of the soak: Bitmaps: 240, 104.2 MB as ARGB_8888; 2 of 4 MB or more
  - 7.9 MB  1920x1080  <- androidx.compose.ui.graphics.AndroidImageBitmap.bitmap  <- static com.lumera.app.launcher.PaintingCache.home
  - 7.9 MB  1920x1080  <- androidx.compose.ui.graphics.AndroidImageBitmap.bitmap  <- java.util.LinkedHashMap$LinkedHashMapEntry.value  <- com.lumera.app.launcher.TideStills$pictures$1.head
- Behind another app, by thread: om.neontokyo.os 0.0%, airplay-server 0.0%, RxSchedulerPurg 0.0%
- The main thread was woken 7.8 times a second with Home settled, 1.8 behind another app (YouTube and the film app open behind it)
- The glass meanwhile: 4x surface 1920x1080; 4x first frame on the surface (relit true); 3x surface gone

## The relit film drawn smaller (what a slow chip gets)

- Half size, stretched: whole (brightness 92 against 87 at full size)

## Problems

- Keys held down and a guide of 15,000 channels: 13 holds; big guide: 15000 channels in 20 groups, ready in 1820 ms · Guide for 15000 channels, 135000 programmes, in 4563 ms, held in a channel: 6 asked for; Java 33 MB before, 48 with it, 30 after; freezes: 5 (0 in app code)
- Uncaught exceptions thrown by the probe (a thread's, a coroutine's on main and on IO, a queue's, a focus asked of nothing): 6 of 6 lines: lived through
- Focus asked of what isn't on the screen, in the walk: 0 place(s) 
- Crashes of the OS app: 0 · exceptions caught instead of a crash: 0 · ANRs of the OS app: 1 (in its own code: 0, waiting on the emulator's draw or idle: 1; all ANRs: 4, dialogs answered: 6) · main-thread freezes (> 5 s on the emulator): 19 (RenderThread in the dumps: drawing 2, other 1, shader compile 3, waiting for a buffer 1) · StrictMode kinds: 40

### StrictMode, most frequent (count, where: main = main thread, vm = leaks)

```
77x main DiskReadViolation VoiceModels.dir:7 < VoiceModels.here:5 < VoiceLink.here:7 < Assist.warm:32
76x main DiskReadViolation VoiceModels.here:53 < VoiceLink.here:7 < Assist.warm:32 < GameMode.release:166
12x main DiskReadViolation MetahubFallbackInterceptor.intercept:142 < NavDrawerKt$ProfileAvatarItem$1$2.invoke:69 < NavDrawerKt$ProfileAvatarItem$1$2.invoke:1 < NavDrawerKt.ProfileAvatarItem:701
6x main DiskReadViolation MetahubFallbackInterceptor.intercept:142 < NavDrawerKt.ProfileBadge:272 < MainActivity$onCreate$3$1$15$1$1.invoke:308 < MainActivity$onCreate$3$1$15$1$1.invoke:1
4x main DiskReadViolation OsWelcome.resume:20 < NeonHomeActivity.onCreate:914
3x main DiskReadViolation ExoPlayerBackend.Content$lambda$18$lambda$17:12 < ExoPlayerBackend.$r8$lambda$BvG8ks2lW7srHuIBc1pu8p2WbSk:0 < ExoPlayerBackend$$ExternalSyntheticLambda9.invoke:23 < OsMultiviewKt$$ExternalSyntheticLambda7.invoke:303
2x main DiskReadViolation MainActivity.splashEnabled:42 < MainActivity.splashEnabledAtLaunch:21 < MainActivity.onCreate:135
2x main DiskWriteViolation VoiceModels.dir:7 < VoiceModels.here:5 < VoiceLink.here:7 < Assist.warm:32
2x main DiskReadViolation RetroLibrary.whose:16 < RetroLibrary.lastGame:1 < HomeGamesKt.GamesTab:4002 < NeonHomeScreenKt$NeonHome$45$7$5$33$1.invoke:116
2x main DiskReadViolation OsVersions.updatedAt:14 < OsSettingsKt.rowsOf:17665 < OsSettingsKt.access$rowsOf:0 < OsSettingsKt$OsSettingsSheet$9$7$2$2$2$rowsFor$1.invoke:116
1x main DiskReadViolation OsPrefsKt.prefsOf:25 < AssistPrefs.voice:16 < IslandKeeper.look:183 < IslandKeeper.access$look:0
1x main DiskReadViolation AssistTimers.load:23 < Assist.attach:21 < IslandKeeper.start:4 < NeonOverlayService.connected:246
1x main DiskReadViolation ProfileConfigurationManager.prefs_delegate$lambda$0:6 < ProfileConfigurationManager.$r8$lambda$B3ZU5zhYIV-Se_Dmnjsia3Y3xkw:0 < ProfileConfigurationManager.getPrefs:2 < ProfileConfigurationManager.getLastActiveProfileId:0
1x main DiskReadViolation OsFilmColours.of:14 < OsFilmColoursKt$rememberFilmColours$1$1.invokeSuspend:142
1x main DiskReadViolation DreamVideo.exists:16 < OsThemesKt.dreamPicks:319 < OsThemesKt.picksOf:46 < OsThemesKt.nameOn:89
1x main DiskReadViolation OsSeriesTracks.describedFirst:9 < BasePlayerScaffoldKt.BasePlayerScaffold--BhPkwc:2510 < PlayerScreenKt.PlayerScreen:5812 < MainActivity$onCreate$3$1$15$1$1.invoke:474
1x main DiskReadViolation JamNative.available_delegate$lambda$2:3 < JamNative.$r8$lambda$o6mOVs81MOAbVfpAPF59ieDKYiE:0 < Jam$$ExternalSyntheticLambda4.invoke:90 < JamNative.getAvailable:2
1x main DiskReadViolation Jam.init:46 < LumeraApplication.onCreate$lambda$6:2 < LumeraApplication.$r8$lambda$qm95TIlqHWLEuum-jCzXITT-FHw:0 < LumeraApplication$$ExternalSyntheticLambda1.run:7
1x main DiskReadViolation ProfileAssets.getCustomAvatarFile:22 < ProfileAssets.getAvatarSource:11 < NavDrawerKt.ProfileAvatarItem:460 < NavDrawerKt.NavDrawer:1759
1x main DiskReadViolation PlayerPrefs.statsOn:13 < BasePlayerScaffoldKt.BasePlayerScaffold--BhPkwc:3452 < PlayerScreenKt.PlayerScreen:5812 < MainActivity$onCreate$3$1$15$1$1.invoke:474
1x main DiskReadViolation SmartHomeRepository.<init>:52 < DaggerLumeraApplication_HiltComponents_SingletonC$SingletonCImpl$SwitchingProvider.get:146 < DaggerLumeraApplication_HiltComponents_SingletonC$ViewModelCImpl$SwitchingProvider.get:519 < MainActivityKt.rowsOf:69
1x main DiskReadViolation OsPrefsKt.prefsOf:25 < CcRounds.load:12 < ControlCenter.readRounds:55 < ControlCenter.openNow:120
1x main DiskReadViolation CcRounds.load:21 < ControlCenter.readRounds:55 < ControlCenter.openNow:120 < ControlCenter.arrive:24
1x main DiskReadViolation OsFilmPrints.words:13 < OsFilmPrints.there:20 < OsFilmPrintsKt.OsFilmPrintButton:197 < DetailsScreenKt$DetailsScreenBody$29$8$11$6$1$1.invoke:633
1x main DiskReadViolation OsFilmPrints.words:4 < OsFilmPrints.there:20 < OsFilmPrintsKt.OsFilmPrintButton:197 < DetailsScreenKt$DetailsScreenBody$29$8$11$6$1$1.invoke:633
```

First stack of each kind: health-strict.txt. Freezes: health-stalls.txt (Android's own dumps of the first ones, RenderThread included: health-stall-dumps.txt).
Threads by name per round: health-threads.txt, open files by kind: health-files.txt. The app's own journal: health-journal.txt.
