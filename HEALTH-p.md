# Neon Tokyo OS health pass

Android 12 emulator, Physical size: 1920x1080, density 320. Software GPU: frame times mean nothing here; start times, memory, threads, leaks, StrictMode and CPU behind other apps do.

## Starts (ms to the first frame, am start -W)

- Skia programs linked at a cold Home (first 20 s): 67 (shaders compiled: 201, trace lines: 175698)
- Home cold: 565 (cold) 521 (cold) 528 (cold) · Home from another app (running): 39 · Android's own settings cold on this runner: 494 2037 645
- Film app first start: 1300 · again (in memory, WARM): 207 · YouTube first start: 1137

- The remote answered (key to picture, on the emulator's software graphics):
  - OK down: 5 presses, half within 646 ms, 95 of 100 within 873, slowest 873 on MainActivity (its own work: half 0, 95 of 100 within 1), its frame begun: half 39, 95 of 100 within 161, nothing changed after 1 more (last on MainActivity), no button gave under 5
  - OK up: 1 presses, half within 642 ms, 95 of 100 within 642, slowest 642 on MainActivity (its own work: half 0, 95 of 100 within 0), its frame begun: half 185, 95 of 100 within 185
  - arrow: 115 presses, half within 573 ms, 95 of 100 within 4548, slowest 5858 on NeonHomeActivity (its own work: half 1, 95 of 100 within 9), its frame begun: half 138, 95 of 100 within 1323
  - Back: 76 presses, half within 573 ms, 95 of 100 within 2432, slowest 3296 on NeonHomeActivity (its own work: half 0, 95 of 100 within 6), its frame begun: half 287, 95 of 100 within 750 (4 more than were seen drawn)
  - 0 buttons gave under a press
- Films played in the soak: 6 of 6 · decoders the app held behind each round, on Home: 0, 0, 0, 0, 0, 0
## Memory and resources per round (after two full GCs)

| round | PSS MB | Java MB | native MB | graphics MB | threads | open files | activities | leaked |
|---|---|---|---|---|---|---|---|---|
| home | 233 | 10 | 74 | 0 | 73 | 243 | 1 | 0 |
| films | 303 | 16 | 121 | 0 | 170 | 319 | 2 | 0 |
| youtube | 399 | 24 | 151 | 0 | 216 | 501 | 3 | 0 |
| base | 400 | 21 | 141 | 0 | 159 | 494 | 3 | 0 |
| round1 | 419 | 20 | 146 | 0 | 125 | 559 | 2 | 0 |
| round2 | 411 | 21 | 132 | 0 | 120 | 586 | 2 | 0 |
| rebuilt | 418 | 21 | 140 | 0 | 116 | 576 | 2 | 0 |
| round3 | 414 | 23 | 127 | 0 | 118 | 620 | 2 | 0 |
| round4 | 422 | 22 | 131 | 0 | 121 | 623 | 2 | 0 |
| round5 | 427 | 23 | 130 | 0 | 117 | 612 | 2 | 0 |
| round6 | 419 | 23 | 115 | 0 | 115 | 605 | 2 | 0 |
| beforeguide | 443 | 32 | 183 | 0 | 133 | 766 | 3 | 0 |
| bigguide | 486 | 48 | 177 | 0 | 134 | 694 | 3 | 0 |
| guidegone | 375 | 25 | 93 | 0 | 100 | 574 | 1 | 0 |

Growth from round 2 to round 6: PSS 8 MB, Java 2 MB (from rounds 1-2's higher), threads -5, open files -9, pictures' buffers -4 (the least of the last two rounds against the most of rounds 2-3).
- PSS in kB at round2: code=184912 stack=3564 graphics=0 java-heap=22396 native-heap=169960 system=18880 total-pss=420936 private-other=21224 total-swap=0 shared=159348
- PSS in kB at round6: code=185252 stack=3124 graphics=0 java-heap=24796 native-heap=175596 system=18856 total-pss=429324 private-other=21700 total-swap=0 shared=159936
After every screen was rebuilt: Java 0 MB over the warmed-up level.

## Idle (CPU of one core, averaged over 60 s)

- Home settled: 1.5% · behind another app: 0.1% (threads then: 102)
- Home settled, by thread: RenderThread 0.9%, om.neontokyo.os 0.3%, DefaultExecutor 0.1%, NeonGlass 0.1%, neon-watchdog 0.0%
- Frames drawn by the app's windows in that minute: 4
- Bitmaps held at the end of the soak: Bitmaps: 216, 113.8 MB as ARGB_8888; 3 of 4 MB or more
  - 7.9 MB  1920x1080  <- androidx.compose.ui.graphics.AndroidImageBitmap.bitmap  <- static com.lumera.app.launcher.PaintingCache.home
  - 7.9 MB  1920x1080  <- androidx.compose.ui.graphics.AndroidImageBitmap.bitmap  <- java.util.LinkedHashMap$LinkedHashMapEntry.value  <- com.lumera.app.launcher.TideStills$pictures$1.tail
  - 7.9 MB  1920x1080  <- androidx.compose.ui.graphics.AndroidImageBitmap.bitmap  <- java.util.LinkedHashMap$LinkedHashMapEntry.value  <- com.lumera.app.launcher.TideStills$pictures$1.head
- Behind another app, by thread: om.neontokyo.os 0.1%, neon-watchdog 0.0%, RxSchedulerPurg 0.0%, DefaultExecutor 0.0%
- The main thread was woken 8.6 times a second with Home settled, 1.7 behind another app (YouTube and the film app open behind it)
- The glass meanwhile: 5x first frame on the surface (relit true); 4x surface gone; 4x surface 1920x1080

## The relit film drawn smaller (what a slow chip gets)

- Half size, stretched: whole (brightness 98 against 92 at full size)

## Problems

- Keys held down and a guide of 15,000 channels: 13 holds; big guide: 15000 channels in 20 groups, ready in 1352 ms · Guide for 15000 channels, 135000 programmes, in 3236 ms, held in a channel: 2 asked for; Java 32 MB before, 47 with it, 24 after; freezes: 1 (0 in app code)
- Uncaught exceptions thrown by the probe (a thread's, a coroutine's on main and on IO, a queue's, a focus asked of nothing): 6 of 6 lines: lived through
- Focus asked of what isn't on the screen, in the walk: 0 place(s) 
- Crashes of the OS app: 0 · exceptions caught instead of a crash: 0 · ANRs of the OS app: 0 (in its own code: 0, waiting on the emulator's draw or idle: 0; all ANRs: 0, dialogs answered: 0) · main-thread freezes (> 5 s on the emulator): 4 (RenderThread in the dumps: shader compile 4) · StrictMode kinds: 40

### StrictMode, most frequent (count, where: main = main thread, vm = leaks)

```
76x main DiskReadViolation VoiceModels.here:53 < VoiceLink.here:7 < Assist.warm:19 < GameMode.release:166
76x main DiskReadViolation VoiceModels.dir:7 < VoiceModels.here:5 < VoiceLink.here:7 < Assist.warm:19
12x main DiskReadViolation MetahubFallbackInterceptor.intercept:142 < NavDrawerKt$ProfileAvatarItem$1$2.invoke:69 < NavDrawerKt$ProfileAvatarItem$1$2.invoke:1 < NavDrawerKt.ProfileAvatarItem:701
6x main DiskReadViolation MetahubFallbackInterceptor.intercept:142 < NavDrawerKt.ProfileBadge:260 < MainActivity$onCreate$3$1$15$1$1.invoke:308 < MainActivity$onCreate$3$1$15$1$1.invoke:1
4x main DiskReadViolation OsWelcome.resume:20 < NeonHomeActivity.onCreate:914
3x main DiskReadViolation ExoPlayerBackend.Content$lambda$18$lambda$17:12 < ExoPlayerBackend.$r8$lambda$BvG8ks2lW7srHuIBc1pu8p2WbSk:0 < ExoPlayerBackend$$ExternalSyntheticLambda9.invoke:23 < OsMultiviewKt$$ExternalSyntheticLambda7.invoke:303
3x main DiskReadViolation VoiceModels.here:53 < VoiceLink.here:7 < Assist$learn$1$3.invokeSuspend:23
3x main DiskReadViolation VoiceModels.dir:7 < VoiceModels.here:5 < VoiceLink.here:7 < Assist$learn$1$3.invokeSuspend:23
2x main DiskReadViolation MainActivity.splashEnabled:42 < MainActivity.splashEnabledAtLaunch:21 < MainActivity.onCreate:135
2x main DiskReadViolation RetroLibrary.whose:16 < RetroLibrary.lastGame:1 < HomeGamesKt.GamesTab:4001 < NeonHomeScreenKt$NeonHome$44$7$5$31$1.invoke:116
2x main DiskReadViolation OsVersions.updatedAt:14 < OsSettingsKt.rowsOf:17487 < OsSettingsKt.access$rowsOf:0 < OsSettingsKt$OsSettingsSheet$9$7$2$2$2$rowsFor$1.invoke:116
1x main DiskReadViolation AlbumUi$$ExternalSyntheticOutline0.m:9 < PlayerPrefs.statsOn:6 < BasePlayerScaffoldKt.BasePlayerScaffold--BhPkwc:3451 < PlayerScreenKt.PlayerScreen:5813
1x main DiskReadViolation AssistTimers.load:23 < Assist.attach:21 < IslandKeeper.start:4 < NeonOverlayService.connected:246
1x main DiskReadViolation ProfileConfigurationManager.prefs_delegate$lambda$0:6 < ProfileConfigurationManager.$r8$lambda$B3ZU5zhYIV-Se_Dmnjsia3Y3xkw:0 < ProfileConfigurationManager.getPrefs:2 < ProfileConfigurationManager.getLastActiveProfileId:0
1x main DiskReadViolation OsFilmColours.of:14 < OsFilmColoursKt$rememberFilmColours$1$1.invokeSuspend:142
1x main DiskReadViolation OsPrefsKt.prefsOf:24 < CcRounds.load:12 < ControlCenter.readRounds:55 < ControlCenter.openNow:120
1x main DiskReadViolation PhotoEvening.load:17 < PhotoEvening$Follow$1$1.invokeSuspend:44
1x main DiskReadViolation OsSeriesTracks.describedFirst:9 < BasePlayerScaffoldKt.BasePlayerScaffold--BhPkwc:2511 < PlayerScreenKt.PlayerScreen:5813 < MainActivity$onCreate$3$1$15$1$1.invoke:469
1x main DiskReadViolation DreamVideo.exists:16 < OsThemesKt.dreamPicks:319 < OsThemesKt.picksOf:46 < OsThemesKt.nameOn:89
1x main DiskReadViolation OsSpoilers.load:49 < DetailsViewModel.loadSpoilers:15 < DetailsScreenKt$DetailsScreenBody$28$8$9$1.invokeSuspend:11
1x main DiskReadViolation PhotoEvening.load:24 < PhotoEvening$Follow$1$1.invokeSuspend:44
1x main DiskReadViolation JamNative.available_delegate$lambda$2:3 < JamNative.$r8$lambda$o6mOVs81MOAbVfpAPF59ieDKYiE:0 < Jam$$ExternalSyntheticLambda4.invoke:90 < JamNative.getAvailable:2
1x main DiskReadViolation OsFilmPrints.words:4 < OsFilmPrints.there:20 < OsFilmPrintsKt.OsFilmPrintButton:197 < DetailsScreenKt$DetailsScreenBody$28$8$11$6$1$1.invoke:628
1x main DiskReadViolation Jam.init:46 < LumeraApplication.onCreate$lambda$6:2 < LumeraApplication.$r8$lambda$qm95TIlqHWLEuum-jCzXITT-FHw:0 < LumeraApplication$$ExternalSyntheticLambda1.run:7
1x main DiskReadViolation OsPrefsKt.prefsOf:24 < AssistTimers.load:16 < Assist.attach:21 < IslandKeeper.start:4
```

First stack of each kind: health-strict.txt. Freezes: health-stalls.txt (Android's own dumps of the first ones, RenderThread included: health-stall-dumps.txt).
Threads by name per round: health-threads.txt, open files by kind: health-files.txt. The app's own journal: health-journal.txt.
