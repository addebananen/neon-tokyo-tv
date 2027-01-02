# Neon Tokyo OS health pass

Android 12 emulator, Physical size: 1920x1080, density 320. Software GPU: frame times mean nothing here; start times, memory, threads, leaks, StrictMode and CPU behind other apps do.

## Starts (ms to the first frame, am start -W)

- Skia programs linked at a cold Home (first 20 s): 67 (shaders compiled: 201, trace lines: 171265)
- Home cold: 716 (cold) 576 (cold) 504 (cold) · Home from another app (running): 34 · Android's own settings cold on this runner: 792 3735 657
- Film app first start: 124 · again (in memory, WARM): 72 · YouTube first start: 1731

- The remote answered (key to picture, on the emulator's software graphics):
  - OK down: 3 presses, half within 907 ms, 95 of 100 within 1700, slowest 1700 on MainActivity (its own work: half 0, 95 of 100 within 0), its frame begun: half 336, 95 of 100 within 390, nothing changed after 3 more (last on MainActivity), no button gave under 3
  - OK up: 3 presses, half within 1307 ms, 95 of 100 within 1421, slowest 1421 on MainActivity (its own work: half 1, 95 of 100 within 2), its frame begun: half 594, 95 of 100 within 617
  - arrow: 109 presses, half within 1602 ms, 95 of 100 within 7502, slowest 9862 on NeonHomeActivity (its own work: half 1, 95 of 100 within 8), its frame begun: half 389, 95 of 100 within 2713
  - Back: 77 presses, half within 1016 ms, 95 of 100 within 5838, slowest 7601 on NeonHomeActivity (its own work: half 0, 95 of 100 within 6), its frame begun: half 443, 95 of 100 within 2265 (4 more than were seen drawn)
  - 0 buttons gave under a press
- Films played in the soak: 6 of 6 · decoders the app held behind each round, on Home: 0, 0, 0, 0, 0, 0
## Memory and resources per round (after two full GCs)

| round | PSS MB | Java MB | native MB | graphics MB | threads | open files | activities | leaked |
|---|---|---|---|---|---|---|---|---|
| home | 231 | 10 | 66 | 0 | 76 | 238 | 1 | 0 |
| films | 312 | 17 | 128 | 0 | 172 | 314 | 2 | 0 |
| youtube | 439 | 30 | 170 | 0 | 164 | 495 | 3 | 0 |
| base | 419 | 21 | 154 | 0 | 149 | 503 | 3 | 0 |
| round1 | 388 | 21 | 107 | 0 | 126 | 532 | 2 | 0 |
| round2 | 421 | 21 | 139 | 0 | 122 | 594 | 2 | 0 |
| rebuilt | 421 | 21 | 138 | 0 | 117 | 579 | 2 | 0 |
| round3 | 406 | 23 | 115 | 0 | 119 | 615 | 2 | 0 |
| round4 | 434 | 23 | 144 | 0 | 121 | 623 | 2 | 0 |
| round5 | 435 | 23 | 141 | 0 | 119 | 619 | 2 | 0 |
| round6 | 438 | 25 | 138 | 0 | 132 | 611 | 2 | 0 |
| beforeguide | 414 | 32 | 164 | 0 | 128 | 702 | 3 | 0 |
| bigguide | 485 | 47 | 160 | 0 | 128 | 630 | 3 | 0 |
| guidegone | 543 | 48 | 145 | 0 | 99 | 472 | 1 | 0 |

Growth from round 2 to round 6: PSS 13 MB, Java 3 MB (from rounds 1-2's higher), threads -3, open files -15, pictures' buffers -1 (the least of the last two rounds against the most of rounds 2-3).
- PSS in kB at round2: code=185116 stack=3720 graphics=0 java-heap=22732 native-heap=178636 system=19077 total-pss=431157 private-other=21876 total-swap=0 shared=160824
- PSS in kB at round6: code=185328 stack=4172 graphics=0 java-heap=25704 native-heap=192636 system=19151 total-pss=448883 private-other=21892 total-swap=0 shared=161436
After every screen was rebuilt: Java 0 MB over the warmed-up level.

## Idle (CPU of one core, averaged over 60 s)

- Home settled: 0.9% · behind another app: 0.1% (threads then: 102)
- Home settled, by thread: RenderThread 0.7%, om.neontokyo.os 0.2%, DefaultExecutor 0.0%, neon-watchdog 0.0%, RxSchedulerPurg 0.0%
- Frames drawn by the app's windows in that minute: 4
- Bitmaps held at the end of the soak: Bitmaps: 222, 102.8 MB as ARGB_8888; 2 of 4 MB or more
  - 7.9 MB  1920x1080  <- androidx.compose.ui.graphics.AndroidImageBitmap.bitmap  <- static com.lumera.app.launcher.PaintingCache.home
  - 7.9 MB  1920x1080  <- androidx.compose.ui.graphics.AndroidImageBitmap.bitmap  <- java.util.LinkedHashMap$LinkedHashMapEntry.value  <- com.lumera.app.launcher.TideStills$pictures$1.head
- Behind another app, by thread: om.neontokyo.os 0.0%, neon-watchdog 0.0%
- The main thread was woken 8.2 times a second with Home settled, 1.7 behind another app (YouTube and the film app open behind it)
- The glass meanwhile: 4x first frame on the surface (relit true); 3x surface gone; 3x surface 1920x1080

## The relit film drawn smaller (what a slow chip gets)

- Half size, stretched: whole (brightness 94 against 88 at full size)

## Problems

- Keys held down and a guide of 15,000 channels: 13 holds; big guide: 15000 channels in 20 groups, ready in 2002 ms · Guide for 15000 channels, 135000 programmes, in 4650 ms, held in a channel: 4 asked for; Java 32 MB before, 47 with it, 47 after; freezes: 3 (0 in app code)
- Uncaught exceptions thrown by the probe (a thread's, a coroutine's on main and on IO, a queue's, a focus asked of nothing): 6 of 6 lines: lived through
- Focus asked of what isn't on the screen, in the walk: 0 place(s) 
- Crashes of the OS app: 0 · exceptions caught instead of a crash: 0 · ANRs of the OS app: 2 (in its own code: 0, waiting on the emulator's draw or idle: 2; all ANRs: 2, dialogs answered: 2) · main-thread freezes (> 5 s on the emulator): 14 (RenderThread in the dumps: drawing 3, other 2, shader compile 1) · StrictMode kinds: 40

### StrictMode, most frequent (count, where: main = main thread, vm = leaks)

```
78x main DiskReadViolation VoiceModels.dir:7 < VoiceModels.here:5 < VoiceLink.here:7 < Assist.warm:32
77x main DiskReadViolation VoiceModels.here:53 < VoiceLink.here:7 < Assist.warm:32 < GameMode.release:166
12x main DiskReadViolation MetahubFallbackInterceptor.intercept:142 < NavDrawerKt$ProfileAvatarItem$1$2.invoke:69 < NavDrawerKt$ProfileAvatarItem$1$2.invoke:1 < NavDrawerKt.ProfileAvatarItem:701
6x main DiskReadViolation MetahubFallbackInterceptor.intercept:142 < NavDrawerKt.ProfileBadge:272 < MainActivity$onCreate$3$1$15$1$1.invoke:308 < MainActivity$onCreate$3$1$15$1$1.invoke:1
4x main DiskReadViolation OsWelcome.resume:20 < NeonHomeActivity.onCreate:914
3x main DiskReadViolation ExoPlayerBackend.Content$lambda$18$lambda$17:12 < ExoPlayerBackend.$r8$lambda$BvG8ks2lW7srHuIBc1pu8p2WbSk:0 < ExoPlayerBackend$$ExternalSyntheticLambda9.invoke:23 < OsMultiviewKt$$ExternalSyntheticLambda7.invoke:303
2x main DiskReadViolation MainActivity.splashEnabled:42 < MainActivity.splashEnabledAtLaunch:21 < MainActivity.onCreate:135
2x main DiskReadViolation OsVersions.updatedAt:14 < OsSettingsKt.rowsOf:17488 < OsSettingsKt.access$rowsOf:0 < OsSettingsKt$OsSettingsSheet$9$7$2$2$2$rowsFor$1.invoke:116
2x main DiskWriteViolation VoiceModels.dir:7 < VoiceModels.here:5 < VoiceLink.here:7 < Assist.warm:32
2x main DiskReadViolation RetroLibrary.whose:16 < RetroLibrary.lastGame:1 < HomeGamesKt.GamesTab:4001 < NeonHomeScreenKt$NeonHome$44$7$5$33$1.invoke:116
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
