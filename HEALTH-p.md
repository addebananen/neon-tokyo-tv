# Neon Tokyo OS health pass

Android 12 emulator, Physical size: 1920x1080, density 320. Software GPU: frame times mean nothing here; start times, memory, threads, leaks, StrictMode and CPU behind other apps do.

## Starts (ms to the first frame, am start -W)

- Skia programs linked at a cold Home (first 20 s): 57 (shaders compiled: 171, trace lines: 134305)
- Home cold: 561 (cold) 468 (cold) 537 (cold) · Home from another app (running): 77 · Android's own settings cold on this runner: 545 577 592
- Film app first start: 304 · again (in memory, WARM): 314 · YouTube first start: 394

- The remote answered (key to picture, on the emulator's software graphics):
  - OK down: 10 presses, half within 54 ms, 95 of 100 within 1189, slowest 1189 on MainActivity (its own work: half 0, 95 of 100 within 1), its frame begun: half 22, 95 of 100 within 470, nothing changed after 2 more (last on MainActivity)
  - OK up: 3 presses, half within 805 ms, 95 of 100 within 1032, slowest 1032 on MainActivity (its own work: half 1, 95 of 100 within 2), its frame begun: half 224, 95 of 100 within 990
  - arrow: 120 presses, half within 758 ms, 95 of 100 within 3625, slowest 4288 on NeonHomeActivity (its own work: half 1, 95 of 100 within 11), its frame begun: half 105, 95 of 100 within 1433
  - Back: 71 presses, half within 742 ms, 95 of 100 within 3303, slowest 3884 on NeonHomeActivity (its own work: half 1, 95 of 100 within 21), its frame begun: half 311, 95 of 100 within 1317 (2 more than were seen drawn), nothing changed after 16 more (last on YouTubeActivity)
  - 5 buttons gave under a press
- Films played in the soak: 6 of 6 · decoders the app held behind each round, on Home: 0, 0, 0, 0, 0, 0
## Memory and resources per round (after two full GCs)

| round | PSS MB | Java MB | native MB | graphics MB | threads | open files | activities | leaked |
|---|---|---|---|---|---|---|---|---|
| home | 167 | 8 | 62 | 0 | 74 | 246 | 1 | 0 |
| films | 249 | 9 | 133 | 0 | 139 | 329 | 2 | 0 |
| youtube | 367 | 14 | 172 | 0 | 174 | 528 | 3 | 0 |
| base | 364 | 14 | 167 | 0 | 174 | 529 | 3 | 0 |
| round1 | 377 | 19 | 164 | 0 | 128 | 600 | 2 | 0 |
| round2 | 365 | 19 | 146 | 0 | 122 | 605 | 2 | 0 |
| rebuilt | 368 | 18 | 149 | 0 | 117 | 595 | 2 | 0 |
| round3 | 362 | 21 | 137 | 0 | 117 | 632 | 2 | 0 |
| round4 | 370 | 21 | 144 | 0 | 117 | 660 | 2 | 0 |
| round5 | 366 | 21 | 136 | 0 | 116 | 638 | 2 | 0 |
| round6 | 360 | 21 | 125 | 0 | 119 | 644 | 2 | 0 |
| beforeguide | 332 | 29 | 140 | 0 | 110 | 672 | 3 | 0 |
| bigguide | 462 | 44 | 135 | 0 | 110 | 614 | 3 | 0 |
| guidegone | 382 | 20 | 64 | 0 | 90 | 467 | 1 | 0 |

Growth from round 2 to round 6: PSS -5 MB, Java 2 MB (from rounds 1-2's higher), threads -6, open files -12, pictures' buffers 2 (the least of the last two rounds against the most of rounds 2-3).
- PSS in kB at round2: code=155892 stack=3816 graphics=0 java-heap=20132 native-heap=153324 system=19204 total-pss=373968 private-other=21600 total-swap=0 shared=160664
- PSS in kB at round6: code=156104 stack=3628 graphics=0 java-heap=22776 native-heap=145156 system=19272 total-pss=368508 private-other=21572 total-swap=0 shared=161180
After every screen was rebuilt: Java -1 MB over the warmed-up level.

## Idle (CPU of one core, averaged over 60 s)

- Home settled: 3.2% · behind another app: 0.1% (threads then: 100)
- Home settled, by thread: RenderThread 2.8%, om.neontokyo.os 0.2%, NeonGlass 0.1%, DefaultExecutor 0.0%, Binder:3272_2 0.0%
- Frames drawn by the app's windows in that minute: 6
- Bitmaps held at the end of the soak: Bitmaps: 212, 114.8 MB as ARGB_8888; 3 of 4 MB or more
  - 7.9 MB  1920x1080  <- androidx.compose.ui.graphics.AndroidImageBitmap.bitmap  <- static com.lumera.app.launcher.PaintingCache.home
  - 7.9 MB  1920x1080  <- androidx.compose.ui.graphics.AndroidImageBitmap.bitmap  <- java.util.LinkedHashMap$LinkedHashMapEntry.value  <- com.lumera.app.launcher.TideStills$pictures$1.tail
  - 7.9 MB  1920x1080  <- androidx.compose.ui.graphics.AndroidImageBitmap.bitmap  <- java.util.LinkedHashMap$LinkedHashMapEntry.value  <- com.lumera.app.launcher.TideStills$pictures$1.head
- Behind another app, by thread: om.neontokyo.os 0.0%, RxNewThreadSche 0.0%, OkHttp_TaskRunn 0.0%, DefaultExecutor 0.0%
- The main thread was woken 8.7 times a second with Home settled, 1.7 behind another app (YouTube and the film app open behind it)
- The glass meanwhile: 5x surface 1920x1080; 5x first frame on the surface (relit true); 4x surface gone

## The relit film drawn smaller (what a slow chip gets)

- Half size, stretched: whole (brightness 59 against 56 at full size)

## Problems

- Keys held down and a guide of 15,000 channels: 13 holds; big guide: 15000 channels in 20 groups, ready in 1274 ms · Guide for 15000 channels, 135000 programmes, in 3132 ms, held in a channel: 2 asked for; Java 28 MB before, 43 with it, 20 after; freezes: 0 (0 in app code)
- Uncaught exceptions thrown by the probe (a thread's, a coroutine's on main and on IO, a queue's, a focus asked of nothing): 6 of 6 lines: lived through
- Focus asked of what isn't on the screen, in the walk: 0 place(s) 
- Crashes of the OS app: 0 · exceptions caught instead of a crash: 0 · ANRs of the OS app: 0 (in its own code: 0, waiting on the emulator's draw or idle: 0; all ANRs: 0, dialogs answered: 0) · main-thread freezes (> 5 s on the emulator): 2 (RenderThread in the dumps: drawing 1, shader compile 1) · StrictMode kinds: 40

### StrictMode, most frequent (count, where: main = main thread, vm = leaks)

```
12x main DiskReadViolation DojoToneKt$$ExternalSyntheticLambda3.invoke:1415
3x main DiskReadViolation NeonStartScene.<init>:67 < NeonFilmStartKt.NeonFilmStart:375 < PlayerExtrasKt.StartCurtain-lVb_Clg:412 < BasePlayerScaffoldKt.BasePlayerScaffold-bJPUOxc:9450
3x main DiskReadViolation OsVersions.updatedAt:14 < OsSettingsKt.rowsOf:14064 < OsSettingsKt.access$rowsOf:0 < OsSettingsKt$OsSettingsSheet$7$6$2$2$2$rowsFor$1.invoke:102
3x main DiskReadViolation ProfileScreenKt.OsNeonWordmark:56 < ProfileScreenKt.WelcomeView:540 < ProfileScreenKt$ProfileScreen$1$2.invoke:90 < ProfileScreenKt$ProfileScreen$1$2.invoke:1
3x main DiskReadViolation ProfileScreenKt.OsNeonWordmarkSmall:100 < ProfileScreenKt.OsWizardNameStep:475 < ProfileScreenKt.WizardNameStep:122 < ProfileScreenKt$ProfileScreen$1$2.invoke:73
3x main DiskReadViolation ExoPlayerBackend.Content$lambda$14$lambda$13:12 < ExoPlayerBackend.$r8$lambda$SzZ-r9SAZpCx0UQ-5i5d638aoyY:0 < ExoPlayerBackend$$ExternalSyntheticLambda5.invoke:23 < OsMultiviewKt$$ExternalSyntheticLambda10.invoke:303
2x main DiskReadViolation MainActivity.splashEnabled:42 < MainActivity.splashEnabledAtLaunch:21 < MainActivity.onCreate:113
1x main DiskReadViolation ChannelPictures.init:21 < YouTubeActivity.onCreate:82
1x main DiskReadViolation OsSeriesTracks.describedFirst:9 < BasePlayerScaffoldKt.BasePlayerScaffold-bJPUOxc:2383 < PlayerScreenKt.PlayerScreen:5546 < MainActivity$onCreate$2$1$13$1$1.invoke:489
1x main DiskReadViolation ProfileConfigurationManager.prefs_delegate$lambda$0:6 < ProfileConfigurationManager.$r8$lambda$B3ZU5zhYIV-Se_Dmnjsia3Y3xkw:0 < ProfileConfigurationManager.getPrefs:2 < ProfileConfigurationManager.getLastActiveProfileId:0
1x main DiskReadViolation YtGuest.prefs:15 < YtPassed.read:29 < YtPassed.last:11 < YtModel.load$lambda$203:25
1x main DiskReadViolation ProfileConfigurationManager.getLastActiveProfileId:8 < MainActivity.splashEnabled:4 < MainActivity.splashEnabledAtLaunch:21 < MainActivity.onCreate:113
1x main DiskReadViolation LocalResume.load:30 < LocalResume.watching:1 < YtModel.localResume:11 < YtModel.access$localResume:0
1x main DiskReadViolation YtGuest.prefs:15 < YtLocalLists.items:34 < YtLocalLists.nope:22 < YtLocalLists.without:10
1x main DiskReadViolation GameThemes.on:21 < GameThemes.library:141 < HomeGamesKt$GamesTab$6$1$1.invokeSuspend:148
1x main DiskReadViolation PlayerPrefs.statsOn:13 < BasePlayerScaffoldKt.BasePlayerScaffold-bJPUOxc:3208 < PlayerScreenKt.PlayerScreen:5546 < MainActivity$onCreate$2$1$13$1$1.invoke:489
1x main DiskReadViolation YtEngine.begin:27 < YtEngine.init:16 < YtCast.start:36 < NeonHomeActivity.onResume$lambda$5:23
1x main DiskReadViolation PlayerPrefs.statsOn:20 < BasePlayerScaffoldKt.BasePlayerScaffold-bJPUOxc:3208 < PlayerScreenKt.PlayerScreen:5546 < MainActivity$onCreate$2$1$13$1$1.invoke:489
1x main DiskReadViolation YtGuest.prefs:15 < YtShelves.read:14 < YtShelves.tonight:41 < YtModel$osHomeFallback$1.invokeSuspend:91
1x main DiskReadViolation BrowsePrefs.sort:14 < GridViewScreenKt.GridViewScreen:765 < MainActivity$onCreate$2$1$13$1$1.invoke:244 < MainActivity$onCreate$2$1$13$1$1.invoke:1
1x main DiskReadViolation OsSeriesTracks.describedFirst:15 < BasePlayerScaffoldKt.BasePlayerScaffold-bJPUOxc:2383 < PlayerScreenKt.PlayerScreen:5546 < MainActivity$onCreate$2$1$13$1$1.invoke:489
1x main DiskReadViolation BrowsePrefs.sort:32 < GridViewScreenKt.GridViewScreen:765 < MainActivity$onCreate$2$1$13$1$1.invoke:244 < MainActivity$onCreate$2$1$13$1$1.invoke:1
1x main DiskReadViolation YtPassed.read:37 < YtPassed.last:11 < YtModel.load$lambda$203:25 < YtModel.$r8$lambda$IGQ52Up7DucUc2pTUGl3pqN3mpM:0
1x main DiskReadViolation SmartHomeRepository.<init>:52 < DaggerLumeraApplication_HiltComponents_SingletonC$SingletonCImpl$SwitchingProvider.get:148 < DaggerLumeraApplication_HiltComponents_SingletonC$ViewModelCImpl$SwitchingProvider.get:473 < MainActivityKt.rowsOf:69
1x main DiskReadViolation Jam.init:46 < LumeraApplication.onCreate$lambda$5:2 < LumeraApplication.$r8$lambda$XMsHjR3MEXBEerUvvRKihZCj0yo:0 < LumeraApplication$$ExternalSyntheticLambda0.run:7
```

First stack of each kind: health-strict.txt. Freezes: health-stalls.txt (Android's own dumps of the first ones, RenderThread included: health-stall-dumps.txt).
Threads by name per round: health-threads.txt, open files by kind: health-files.txt. The app's own journal: health-journal.txt.
