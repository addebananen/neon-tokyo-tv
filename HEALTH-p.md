# Neon Tokyo OS health pass

Android 12 emulator, Physical size: 1920x1080, density 320. Software GPU: frame times mean nothing here; start times, memory, threads, leaks, StrictMode and CPU behind other apps do.

## Starts (ms to the first frame, am start -W)

- Skia programs linked at a cold Home (first 20 s): 70 (shaders compiled: 210, trace lines: 178657)
- Home cold: 539 (cold) 531 (cold) 541 (cold) · Home from another app (running): 58 · Android's own settings cold on this runner: 548 859 560
- Film app first start: 223 · again (in memory, WARM): 61 · YouTube first start: 1263

- The remote answered (key to picture, on the emulator's software graphics):
  - OK down: 4 presses, half within 863 ms, 95 of 100 within 1068, slowest 1068 on MainActivity (its own work: half 0, 95 of 100 within 1), its frame begun: half 252, 95 of 100 within 454, nothing changed after 2 more (last on MainActivity), no button gave under 4
  - OK up: 2 presses, half within 770 ms, 95 of 100 within 770, slowest 770 on MainActivity (its own work: half 3, 95 of 100 within 3), its frame begun: half 260, 95 of 100 within 260
  - arrow: 116 presses, half within 851 ms, 95 of 100 within 5470, slowest 5835 on NeonHomeActivity (its own work: half 1, 95 of 100 within 11), its frame begun: half 219, 95 of 100 within 1928
  - Back: 77 presses, half within 718 ms, 95 of 100 within 4510, slowest 5081 on NeonHomeActivity (its own work: half 0, 95 of 100 within 7), its frame begun: half 333, 95 of 100 within 1312 (5 more than were seen drawn)
  - 0 buttons gave under a press
- Films played in the soak: 6 of 6 · decoders the app held behind each round, on Home: 0, 0, 0, 0, 0, 0
## Memory and resources per round (after two full GCs)

| round | PSS MB | Java MB | native MB | graphics MB | threads | open files | activities | leaked |
|---|---|---|---|---|---|---|---|---|
| home | 228 | 10 | 66 | 0 | 75 | 239 | 1 | 0 |
| films | 309 | 17 | 127 | 0 | 155 | 309 | 2 | 0 |
| youtube | 437 | 30 | 167 | 0 | 189 | 500 | 3 | 0 |
| base | 410 | 21 | 152 | 0 | 189 | 498 | 3 | 0 |
| round1 | 406 | 20 | 132 | 0 | 125 | 557 | 2 | 0 |
| round2 | 418 | 21 | 138 | 0 | 121 | 583 | 2 | 0 |
| rebuilt | 420 | 21 | 135 | 0 | 117 | 568 | 2 | 0 |
| round3 | 414 | 22 | 125 | 0 | 121 | 623 | 2 | 0 |
| round4 | 419 | 23 | 127 | 0 | 120 | 627 | 2 | 0 |
| round5 | 423 | 23 | 126 | 0 | 124 | 615 | 2 | 0 |
| round6 | 432 | 23 | 130 | 0 | 120 | 595 | 2 | 0 |
| beforeguide | 445 | 33 | 192 | 0 | 134 | 721 | 3 | 0 |
| bigguide | 494 | 48 | 187 | 0 | 135 | 649 | 3 | 0 |
| guidegone | 369 | 25 | 89 | 0 | 98 | 544 | 1 | 0 |

Growth from round 2 to round 6: PSS 4 MB, Java 2 MB (from rounds 1-2's higher), threads -1, open files -18, pictures' buffers -6 (the least of the last two rounds against the most of rounds 2-3).
- PSS in kB at round2: code=184172 stack=3696 graphics=0 java-heap=22564 native-heap=176720 system=18861 total-pss=427837 private-other=21824 total-swap=0 shared=158548
- PSS in kB at round6: code=185008 stack=3516 graphics=0 java-heap=24616 native-heap=188020 system=18980 total-pss=442172 private-other=22032 total-swap=0 shared=159560
After every screen was rebuilt: Java 0 MB over the warmed-up level.

## Idle (CPU of one core, averaged over 60 s)

- Home settled: 1.1% · behind another app: 0.1% (threads then: 101)
- Home settled, by thread: RenderThread 0.8%, om.neontokyo.os 0.2%, DefaultExecutor 0.1%, neon-watchdog 0.0%, RxSchedulerPurg 0.0%
- Frames drawn by the app's windows in that minute: 4
- Bitmaps held at the end of the soak: Bitmaps: 217, 113.8 MB as ARGB_8888; 3 of 4 MB or more
  - 7.9 MB  1920x1080  <- androidx.compose.ui.graphics.AndroidImageBitmap.bitmap  <- static com.lumera.app.launcher.PaintingCache.home
  - 7.9 MB  1920x1080  <- androidx.compose.ui.graphics.AndroidImageBitmap.bitmap  <- java.util.LinkedHashMap$LinkedHashMapEntry.value  <- com.lumera.app.launcher.TideStills$pictures$1.tail
  - 7.9 MB  1920x1080  <- androidx.compose.ui.graphics.AndroidImageBitmap.bitmap  <- java.util.LinkedHashMap$LinkedHashMapEntry.value  <- com.lumera.app.launcher.TideStills$pictures$1.head
- Behind another app, by thread: om.neontokyo.os 0.0%, airplay-server 0.0%, RxNewThreadSche 0.0%
- The main thread was woken 8.3 times a second with Home settled, 1.7 behind another app (YouTube and the film app open behind it)
- The glass meanwhile: 5x first frame on the surface (relit true); 4x surface gone; 4x surface 1920x1080

## The relit film drawn smaller (what a slow chip gets)

- Half size, stretched: whole (brightness 57 against 58 at full size)

## Problems

- Keys held down and a guide of 15,000 channels: 13 holds; big guide: 15000 channels in 20 groups, ready in 1105 ms · Guide for 15000 channels, 135000 programmes, in 3083 ms, held in a channel: 2 asked for; Java 32 MB before, 47 with it, 24 after; freezes: 2 (0 in app code)
- Uncaught exceptions thrown by the probe (a thread's, a coroutine's on main and on IO, a queue's, a focus asked of nothing): 6 of 6 lines: lived through
- Focus asked of what isn't on the screen, in the walk: 0 place(s) 
- Crashes of the OS app: 0 · exceptions caught instead of a crash: 0 · ANRs of the OS app: 0 (in its own code: 0, waiting on the emulator's draw or idle: 0; all ANRs: 0, dialogs answered: 0) · main-thread freezes (> 5 s on the emulator): 2 (RenderThread in the dumps: drawing 2) · StrictMode kinds: 40

### StrictMode, most frequent (count, where: main = main thread, vm = leaks)

```
78x main DiskReadViolation VoiceModels.here:53 < VoiceLink.here:7 < Assist.warm:19 < GameMode.release:166
78x main DiskReadViolation VoiceModels.dir:7 < VoiceModels.here:5 < VoiceLink.here:7 < Assist.warm:19
12x main DiskReadViolation MetahubFallbackInterceptor.intercept:142 < NavDrawerKt$ProfileAvatarItem$1$2.invoke:69 < NavDrawerKt$ProfileAvatarItem$1$2.invoke:1 < NavDrawerKt.ProfileAvatarItem:701
6x main DiskReadViolation MetahubFallbackInterceptor.intercept:142 < NavDrawerKt.ProfileBadge:272 < MainActivity$onCreate$3$1$15$1$1.invoke:308 < MainActivity$onCreate$3$1$15$1$1.invoke:1
4x main DiskReadViolation OsWelcome.resume:20 < NeonHomeActivity.onCreate:914
3x main DiskReadViolation ExoPlayerBackend.Content$lambda$18$lambda$17:12 < ExoPlayerBackend.$r8$lambda$BvG8ks2lW7srHuIBc1pu8p2WbSk:0 < ExoPlayerBackend$$ExternalSyntheticLambda9.invoke:23 < OsMultiviewKt$$ExternalSyntheticLambda7.invoke:303
3x main DiskReadViolation VoiceModels.here:53 < VoiceLink.here:7 < Assist$learn$1$3.invokeSuspend:23
3x main DiskReadViolation VoiceModels.dir:7 < VoiceModels.here:5 < VoiceLink.here:7 < Assist$learn$1$3.invokeSuspend:23
2x main DiskReadViolation MainActivity.splashEnabled:42 < MainActivity.splashEnabledAtLaunch:21 < MainActivity.onCreate:135
2x main DiskReadViolation RetroLibrary.whose:16 < RetroLibrary.lastGame:1 < HomeGamesKt.GamesTab:4022 < NeonHomeScreenKt$NeonHome$44$7$5$31$1.invoke:116
2x main DiskReadViolation OsVersions.updatedAt:14 < OsSettingsKt.rowsOf:17487 < OsSettingsKt.access$rowsOf:0 < OsSettingsKt$OsSettingsSheet$9$7$2$2$2$rowsFor$1.invoke:116
1x main DiskReadViolation OsPrefsKt.prefsOf:25 < AssistPrefs.voice:16 < IslandKeeper.look:183 < IslandKeeper.access$look:0
1x main DiskReadViolation AssistTimers.load:23 < Assist.attach:21 < IslandKeeper.start:4 < NeonOverlayService.connected:246
1x main DiskReadViolation ProfileConfigurationManager.prefs_delegate$lambda$0:6 < ProfileConfigurationManager.$r8$lambda$B3ZU5zhYIV-Se_Dmnjsia3Y3xkw:0 < ProfileConfigurationManager.getPrefs:2 < ProfileConfigurationManager.getLastActiveProfileId:0
1x main DiskReadViolation OsFilmColours.of:14 < OsFilmColoursKt$rememberFilmColours$1$1.invokeSuspend:142
1x main DiskReadViolation OsSeriesTracks.describedFirst:15 < BasePlayerScaffoldKt.BasePlayerScaffold--BhPkwc:2511 < PlayerScreenKt.PlayerScreen:6074 < MainActivity$onCreate$3$1$15$1$1.invoke:474
1x main DiskReadViolation DreamVideo.exists:16 < OsThemesKt.dreamPicks:319 < OsThemesKt.picksOf:46 < OsThemesKt.nameOn:89
1x main DiskReadViolation JamNative.available_delegate$lambda$2:3 < JamNative.$r8$lambda$o6mOVs81MOAbVfpAPF59ieDKYiE:0 < Jam$$ExternalSyntheticLambda4.invoke:90 < JamNative.getAvailable:2
1x main DiskReadViolation AlbumUi$$ExternalSyntheticOutline0.m:9 < PlayerPrefs.statsOn:6 < BasePlayerScaffoldKt.BasePlayerScaffold--BhPkwc:3451 < PlayerScreenKt.PlayerScreen:6074
1x main DiskReadViolation Jam.init:46 < LumeraApplication.onCreate$lambda$6:2 < LumeraApplication.$r8$lambda$qm95TIlqHWLEuum-jCzXITT-FHw:0 < LumeraApplication$$ExternalSyntheticLambda1.run:7
1x main DiskReadViolation ProfileAssets.getCustomAvatarFile:22 < ProfileAssets.getAvatarSource:11 < NavDrawerKt.ProfileAvatarItem:460 < NavDrawerKt.NavDrawer:1759
1x main DiskReadViolation OsCat.load:21 < OsSettingsKt.OsSettingsSheet:637 < NeonHomeScreenKt$NeonHome$44.invoke:267 < NeonHomeScreenKt$NeonHome$44.invoke:1
1x main DiskReadViolation OsSeriesTracks.describedFirst:9 < BasePlayerScaffoldKt.BasePlayerScaffold--BhPkwc:2511 < PlayerScreenKt.PlayerScreen:6074 < MainActivity$onCreate$3$1$15$1$1.invoke:474
1x main DiskReadViolation SmartHomeRepository.<init>:52 < DaggerLumeraApplication_HiltComponents_SingletonC$SingletonCImpl$SwitchingProvider.get:146 < DaggerLumeraApplication_HiltComponents_SingletonC$ViewModelCImpl$SwitchingProvider.get:519 < MainActivityKt.rowsOf:69
1x main DiskReadViolation OsPrefsKt.prefsOf:25 < CcRounds.load:12 < ControlCenter.readRounds:55 < ControlCenter.openNow:120
```

First stack of each kind: health-strict.txt. Freezes: health-stalls.txt (Android's own dumps of the first ones, RenderThread included: health-stall-dumps.txt).
Threads by name per round: health-threads.txt, open files by kind: health-files.txt. The app's own journal: health-journal.txt.
