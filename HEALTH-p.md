# Neon Tokyo OS health pass

Android 12 emulator, Physical size: 1920x1080, density 320. Software GPU: frame times mean nothing here; start times, memory, threads, leaks, StrictMode and CPU behind other apps do.

## Starts (ms to the first frame, am start -W)

- Skia programs linked at a cold Home (first 20 s): 70 (shaders compiled: 210, trace lines: 166542)
- Home cold: 535 (cold) 533 (cold) 518 (cold) · Home from another app (running): 46 · Android's own settings cold on this runner: 463 829 768
- Film app first start: 154 · again (in memory, WARM): 88 · YouTube first start: 1194

- The remote answered (key to picture, on the emulator's software graphics):
  - OK down: 4 presses, half within 870 ms, 95 of 100 within 883, slowest 883 on MainActivity (its own work: half 0, 95 of 100 within 0), its frame begun: half 260, 95 of 100 within 472, nothing changed after 2 more (last on MainActivity), no button gave under 4
  - OK up: 2 presses, half within 676 ms, 95 of 100 within 676, slowest 676 on MainActivity (its own work: half 1, 95 of 100 within 1), its frame begun: half 171, 95 of 100 within 171
  - arrow: 107 presses, half within 699 ms, 95 of 100 within 5944, slowest 6855 on NeonHomeActivity (its own work: half 1, 95 of 100 within 7), its frame begun: half 173, 95 of 100 within 2306
  - Back: 77 presses, half within 571 ms, 95 of 100 within 4171, slowest 5844 on NeonHomeActivity (its own work: half 0, 95 of 100 within 5), its frame begun: half 290, 95 of 100 within 920 (5 more than were seen drawn)
  - 0 buttons gave under a press
- Films played in the soak: 6 of 6 · decoders the app held behind each round, on Home: 0, 0, 0, 0, 0, 0
## Memory and resources per round (after two full GCs)

| round | PSS MB | Java MB | native MB | graphics MB | threads | open files | activities | leaked |
|---|---|---|---|---|---|---|---|---|
| home | 223 | 10 | 67 | 0 | 76 | 237 | 1 | 0 |
| films | 292 | 16 | 112 | 0 | 161 | 318 | 2 | 0 |
| youtube | 400 | 23 | 165 | 0 | 196 | 498 | 3 | 0 |
| base | 409 | 20 | 155 | 0 | 160 | 491 | 3 | 0 |
| round1 | 419 | 20 | 154 | 0 | 131 | 548 | 2 | 0 |
| round2 | 410 | 21 | 134 | 0 | 119 | 576 | 2 | 0 |
| rebuilt | 410 | 21 | 133 | 0 | 113 | 568 | 2 | 0 |
| round3 | 403 | 22 | 119 | 0 | 115 | 623 | 2 | 0 |
| round4 | 413 | 22 | 125 | 0 | 118 | 635 | 2 | 0 |
| round5 | 420 | 23 | 126 | 0 | 123 | 629 | 2 | 0 |
| round6 | 420 | 23 | 119 | 0 | 115 | 617 | 2 | 0 |
| beforeguide | 409 | 31 | 152 | 0 | 134 | 673 | 3 | 0 |
| bigguide | 520 | 46 | 149 | 0 | 135 | 609 | 3 | 0 |
| guidegone | 370 | 24 | 93 | 0 | 100 | 433 | 1 | 0 |

Growth from round 2 to round 6: PSS 9 MB, Java 2 MB (from rounds 1-2's higher), threads -4, open files -3, pictures' buffers -3 (the least of the last two rounds against the most of rounds 2-3).
- PSS in kB at round2: code=183572 stack=3664 graphics=0 java-heap=22136 native-heap=170472 system=18605 total-pss=420305 private-other=21856 total-swap=0 shared=159160
- PSS in kB at round6: code=184032 stack=3308 graphics=0 java-heap=24928 native-heap=176896 system=18763 total-pss=429947 private-other=22020 total-swap=0 shared=159852
After every screen was rebuilt: Java 0 MB over the warmed-up level.

## Idle (CPU of one core, averaged over 60 s)

- Home settled: 0.9% · behind another app: 0.1% (threads then: 101)
- Home settled, by thread: RenderThread 0.7%, om.neontokyo.os 0.1%, DefaultExecutor 0.1%, neon-watchdog 0.0%, NeonGlass 0.0%
- Frames drawn by the app's windows in that minute: 4
- Bitmaps held at the end of the soak: Bitmaps: 197, 105.5 MB as ARGB_8888; 2 of 4 MB or more
  - 7.9 MB  1920x1080  <- androidx.compose.ui.graphics.AndroidImageBitmap.bitmap  <- static com.lumera.app.launcher.PaintingCache.home
  - 7.9 MB  1920x1080  <- androidx.compose.ui.graphics.AndroidImageBitmap.bitmap  <- java.util.LinkedHashMap$LinkedHashMapEntry.value  <- com.lumera.app.launcher.TideStills$pictures$1.head
- Behind another app, by thread: om.neontokyo.os 0.0%, neon-watchdog 0.0%
- The main thread was woken 7.8 times a second with Home settled, 1.8 behind another app (YouTube and the film app open behind it)
- The glass meanwhile: 6x first frame on the surface (relit true); 5x surface gone; 5x surface 1920x1080

## The relit film drawn smaller (what a slow chip gets)

- Half size, stretched: whole (brightness 64 against 59 at full size)

## Problems

- Keys held down and a guide of 15,000 channels: 13 holds; big guide: 15000 channels in 20 groups, ready in 1461 ms · Guide for 15000 channels, 135000 programmes, in 3325 ms, held in a channel: 2 asked for; Java 31 MB before, 46 with it, 23 after; freezes: 1 (0 in app code)
- Uncaught exceptions thrown by the probe (a thread's, a coroutine's on main and on IO, a queue's, a focus asked of nothing): 6 of 6 lines: lived through
- Focus asked of what isn't on the screen, in the walk: 0 place(s) 
- Crashes of the OS app: 0 · exceptions caught instead of a crash: 0 · ANRs of the OS app: 0 (in its own code: 0, waiting on the emulator's draw or idle: 0; all ANRs: 0, dialogs answered: 0) · main-thread freezes (> 5 s on the emulator): 4 (RenderThread in the dumps: drawing 4, other 1) · StrictMode kinds: 40

### StrictMode, most frequent (count, where: main = main thread, vm = leaks)

```
75x main DiskReadViolation VoiceModels.here:53 < VoiceLink.here:7 < Assist.warm:19 < GameMode.release:120
75x main DiskReadViolation VoiceModels.dir:7 < VoiceModels.here:5 < VoiceLink.here:7 < Assist.warm:19
12x main DiskReadViolation MetahubFallbackInterceptor.intercept:142 < NavDrawerKt$ProfileAvatarItem$1$2.invoke:69 < NavDrawerKt$ProfileAvatarItem$1$2.invoke:1 < NavDrawerKt.ProfileAvatarItem:700
6x main DiskReadViolation MetahubFallbackInterceptor.intercept:142 < NavDrawerKt.ProfileBadge:260 < MainActivity$onCreate$3$1$15$1$1.invoke:308 < MainActivity$onCreate$3$1$15$1$1.invoke:1
3x main DiskReadViolation ExoPlayerBackend.Content$lambda$18$lambda$17:12 < ExoPlayerBackend.$r8$lambda$BvG8ks2lW7srHuIBc1pu8p2WbSk:0 < ExoPlayerBackend$$ExternalSyntheticLambda9.invoke:23 < OsMultiviewKt$$ExternalSyntheticLambda7.invoke:303
3x main DiskReadViolation VoiceModels.here:53 < VoiceLink.here:7 < Assist$learn$1$3.invokeSuspend:23
3x main DiskReadViolation VoiceModels.dir:7 < VoiceModels.here:5 < VoiceLink.here:7 < Assist$learn$1$3.invokeSuspend:23
3x main DiskReadViolation OsVersions.updatedAt:13 < OsSettingsKt.rowsOf:17487 < OsSettingsKt.access$rowsOf:0 < OsSettingsKt$OsSettingsSheet$9$7$2$2$2$rowsFor$1.invoke:116
2x main DiskReadViolation MainActivity.splashEnabled:42 < MainActivity.splashEnabledAtLaunch:21 < MainActivity.onCreate:135
2x main DiskReadViolation RetroLibrary.whose:15 < RetroLibrary.lastGame:1 < HomeGamesKt.GamesTab:4002 < NeonHomeScreenKt$NeonHome$44$7$5$31$1.invoke:116
1x main DiskReadViolation AssistTimers.load:23 < Assist.attach:21 < IslandKeeper.start:4 < NeonOverlayService.connected:246
1x main DiskReadViolation OsSpoilers.load:48 < DetailsViewModel.loadSpoilers:15 < DetailsScreenKt$DetailsScreenBody$28$8$9$1.invokeSuspend:11
1x main DiskReadViolation ProfileConfigurationManager.prefs_delegate$lambda$0:6 < ProfileConfigurationManager.$r8$lambda$B3ZU5zhYIV-Se_Dmnjsia3Y3xkw:0 < ProfileConfigurationManager.getPrefs:2 < ProfileConfigurationManager.getLastActiveProfileId:0
1x main DiskReadViolation OsFilmColours.of:14 < OsFilmColoursKt$rememberFilmColours$1$1.invokeSuspend:142
1x main DiskReadViolation OsPrefsKt.prefsOf:24 < CcRounds.load:12 < ControlCenter.readRounds:55 < ControlCenter.openNow:120
1x main DiskReadViolation PhotoEvening.load:17 < PhotoEvening$Follow$1$1.invokeSuspend:44
1x main DiskReadViolation DreamVideo.exists:16 < OsThemesKt.dreamPicks:319 < OsThemesKt.picksOf:46 < OsThemesKt.nameOn:89
1x main DiskReadViolation PlayerPrefs.statsOn:13 < BasePlayerScaffoldKt.BasePlayerScaffold--BhPkwc:3450 < PlayerScreenKt.PlayerScreen:6073 < MainActivity$onCreate$3$1$15$1$1.invoke:469
1x main DiskReadViolation BrowsePrefs.sort:32 < GridViewScreenKt.GridViewScreen:762 < MainActivity$onCreate$3$1$15$1$1.invoke:253 < MainActivity$onCreate$3$1$15$1$1.invoke:1
1x main DiskReadViolation OsFilmPrints.words:4 < OsFilmPrints.there:20 < OsFilmPrintsKt.OsFilmPrintButton:197 < DetailsScreenKt$DetailsScreenBody$28$8$11$6$1$1.invoke:629
1x main DiskReadViolation PhotoEvening.load:24 < PhotoEvening$Follow$1$1.invokeSuspend:44
1x main DiskReadViolation JamNative.available_delegate$lambda$2:3 < JamNative.$r8$lambda$o6mOVs81MOAbVfpAPF59ieDKYiE:0 < Jam$$ExternalSyntheticLambda4.invoke:90 < JamNative.getAvailable:2
1x main DiskReadViolation OsCat.load:21 < OsSettingsKt.OsSettingsSheet:638 < NeonHomeScreenKt$NeonHome$44.invoke:265 < NeonHomeScreenKt$NeonHome$44.invoke:1
1x main DiskReadViolation BrowsePrefs.sort:14 < GridViewScreenKt.GridViewScreen:762 < MainActivity$onCreate$3$1$15$1$1.invoke:253 < MainActivity$onCreate$3$1$15$1$1.invoke:1
1x main DiskReadViolation Jam.init:46 < LumeraApplication.onCreate$lambda$6:2 < LumeraApplication.$r8$lambda$qm95TIlqHWLEuum-jCzXITT-FHw:0 < LumeraApplication$$ExternalSyntheticLambda1.run:7
```

First stack of each kind: health-strict.txt. Freezes: health-stalls.txt (Android's own dumps of the first ones, RenderThread included: health-stall-dumps.txt).
Threads by name per round: health-threads.txt, open files by kind: health-files.txt. The app's own journal: health-journal.txt.
