# Neon Tokyo OS health pass

Android 12 emulator, Physical size: 1920x1080, density 320. Software GPU: frame times mean nothing here; start times, memory, threads, leaks, StrictMode and CPU behind other apps do.

## Starts (ms to the first frame, am start -W)

- Skia programs linked at a cold Home (first 20 s): 70 (shaders compiled: 210, trace lines: 152785)
- Home cold: 657 (cold) 549 (cold) 516 (cold) · Home from another app (running): 39 · Android's own settings cold on this runner: 630 3442 722
- Film app first start: 257 · again (in memory, WARM): 260 · YouTube first start: 418

- The remote answered (key to picture, on the emulator's software graphics):
  - OK down: 10 presses, half within 51 ms, 95 of 100 within 1148, slowest 1148 on MainActivity (its own work: half 0, 95 of 100 within 7), its frame begun: half 27, 95 of 100 within 362, nothing changed after 2 more (last on MainActivity), no button gave under 5
  - OK up: 3 presses, half within 700 ms, 95 of 100 within 764, slowest 764 on MainActivity (its own work: half 2, 95 of 100 within 7), its frame begun: half 390, 95 of 100 within 404
  - arrow: 112 presses, half within 794 ms, 95 of 100 within 5635, slowest 6915 on NeonHomeActivity (its own work: half 1, 95 of 100 within 6), its frame begun: half 202, 95 of 100 within 1742
  - Back: 76 presses, half within 696 ms, 95 of 100 within 4242, slowest 6787 on NeonHomeActivity (its own work: half 0, 95 of 100 within 8), its frame begun: half 292, 95 of 100 within 1104 (4 more than were seen drawn)
  - 5 buttons gave under a press
- Films played in the soak: 6 of 6 · decoders the app held behind each round, on Home: 0, 0, 0, 0, 0, 0
## Memory and resources per round (after two full GCs)

| round | PSS MB | Java MB | native MB | graphics MB | threads | open files | activities | leaked |
|---|---|---|---|---|---|---|---|---|
| home | 173 | 8 | 56 | 0 | 72 | 236 | 1 | 0 |
| films | 254 | 10 | 126 | 0 | 140 | 322 | 2 | 0 |
| youtube | 350 | 15 | 159 | 0 | 173 | 501 | 3 | 0 |
| base | 364 | 14 | 154 | 0 | 173 | 497 | 3 | 0 |
| round1 | 377 | 19 | 147 | 0 | 121 | 556 | 2 | 0 |
| round2 | 368 | 20 | 130 | 0 | 112 | 609 | 2 | 0 |
| rebuilt | 368 | 19 | 129 | 0 | 113 | 594 | 2 | 0 |
| round3 | 359 | 21 | 113 | 0 | 115 | 608 | 2 | 0 |
| round4 | 385 | 21 | 139 | 0 | 119 | 627 | 2 | 0 |
| round5 | 382 | 21 | 129 | 0 | 116 | 627 | 2 | 0 |
| round6 | 379 | 22 | 121 | 0 | 114 | 599 | 2 | 0 |
| beforeguide | 376 | 32 | 156 | 0 | 137 | 761 | 3 | 0 |
| bigguide | 483 | 48 | 151 | 0 | 138 | 685 | 3 | 0 |
| guidegone | 330 | 40 | 65 | 0 | 94 | 507 | 1 | 0 |

Growth from round 2 to round 6: PSS 11 MB, Java 2 MB (from rounds 1-2's higher), threads -1, open files -11, pictures' buffers -3 (the least of the last two rounds against the most of rounds 2-3).
- PSS in kB at round2: code=168196 stack=3352 graphics=0 java-heap=20908 native-heap=142624 system=19611 total-pss=376967 private-other=22276 total-swap=0 shared=161108
- PSS in kB at round6: code=168448 stack=3352 graphics=0 java-heap=23104 native-heap=151592 system=19618 total-pss=388358 private-other=22244 total-swap=0 shared=161536
After every screen was rebuilt: Java 0 MB over the warmed-up level.

## Idle (CPU of one core, averaged over 60 s)

- Home settled: 0.7% · behind another app: 0.1% (threads then: 99)
- Home settled, by thread: RenderThread 0.4%, om.neontokyo.os 0.1%, DefaultExecutor 0.0%, RxNewThreadSche 0.0%, NeonGlass 0.0%
- Frames drawn by the app's windows in that minute: 3
- Bitmaps held at the end of the soak: Bitmaps: 192, 105.7 MB as ARGB_8888; 2 of 4 MB or more
  - 7.9 MB  1920x1080  <- androidx.compose.ui.graphics.AndroidImageBitmap.bitmap  <- static com.lumera.app.launcher.PaintingCache.home
  - 7.9 MB  1920x1080  <- androidx.compose.ui.graphics.AndroidImageBitmap.bitmap  <- java.util.LinkedHashMap$LinkedHashMapEntry.value  <- com.lumera.app.launcher.TideStills$pictures$1.head
- Behind another app, by thread: neon-watchdog 0.0%, om.neontokyo.os 0.0%, airplay-server 0.0%
- The main thread was woken 7.7 times a second with Home settled, 1.8 behind another app (YouTube and the film app open behind it)
- The glass meanwhile: 5x first frame on the surface (relit true); 4x surface gone; 4x surface 1920x1080

## The relit film drawn smaller (what a slow chip gets)

- Half size, stretched: whole (brightness 92 against 87 at full size)

## Problems

- Keys held down and a guide of 15,000 channels: 13 holds; big guide: 15000 channels in 20 groups, ready in 1064 ms · Guide for 15000 channels, 135000 programmes, in 3416 ms, held in a channel: 2 asked for; Java 32 MB before, 47 with it, 39 after; freezes: 0 (0 in app code)
- Uncaught exceptions thrown by the probe (a thread's, a coroutine's on main and on IO, a queue's, a focus asked of nothing): 6 of 6 lines: lived through
- Focus asked of what isn't on the screen, in the walk: 0 place(s) 
- Crashes of the OS app: 0 · exceptions caught instead of a crash: 0 · ANRs of the OS app: 0 (in its own code: 0, waiting on the emulator's draw or idle: 0; all ANRs: 0, dialogs answered: 0) · main-thread freezes (> 5 s on the emulator): 7 (RenderThread in the dumps: drawing 3, shader compile 3, waiting for a buffer 1) · StrictMode kinds: 40

### StrictMode, most frequent (count, where: main = main thread, vm = leaks)

```
9x main DiskReadViolation JamSongUiKt$$ExternalSyntheticLambda8.invoke:1396
3x main DiskReadViolation JamSongUiKt$$ExternalSyntheticLambda8.invoke:1396 < YtBrowseKt.YtRail$lambda$94$lambda$93:45 < YtBrowseKt.$r8$lambda$AfykKbovy40Id3bGs8er5S4kHPE:0 < YtBrowseKt$$ExternalSyntheticLambda41.invoke:65
3x main DiskReadViolation ProfileScreenKt.OsNeonWordmark:56 < ProfileScreenKt.WelcomeView:532 < ProfileScreenKt$ProfileScreen$1$2.invoke:90 < ProfileScreenKt$ProfileScreen$1$2.invoke:1
3x main DiskReadViolation OsVersions.updatedAt:14 < OsSettingsKt.rowsOf:17071 < OsSettingsKt.access$rowsOf:0 < OsSettingsKt$OsSettingsSheet$9$7$2$2$2$rowsFor$1.invoke:109
3x main DiskReadViolation RoomPen.<init>:104 < OsRoomKt.OsRoom:1391 < OsSettingsKt$OsSettingsSheet$9$7$2$1$1$3.invoke:2 < OsSettingsKt$OsSettingsSheet$9$7$2$1$1$3.invoke:1
3x main DiskReadViolation ExoPlayerBackend.Content$lambda$14$lambda$13:12 < ExoPlayerBackend.$r8$lambda$SzZ-r9SAZpCx0UQ-5i5d638aoyY:0 < ExoPlayerBackend$$ExternalSyntheticLambda6.invoke:23 < OsMultiviewKt$$ExternalSyntheticLambda7.invoke:303
3x main DiskReadViolation ProfileScreenKt.OsNeonWordmarkSmall:100 < ProfileScreenKt.OsWizardNameStep:475 < ProfileScreenKt.WizardNameStep:120 < ProfileScreenKt$ProfileScreen$1$2.invoke:73
2x main DiskReadViolation RetroLibrary.whose:16 < RetroLibrary.lastGame:1 < HomeGamesKt.GamesTab:4001 < NeonHomeScreenKt$NeonHome$42$7$5$29$1.invoke:116
2x main DiskReadViolation MainActivity.splashEnabled:42 < MainActivity.splashEnabledAtLaunch:21 < MainActivity.onCreate:113
1x main DiskReadViolation OsStamps.of:14 < DetailsScreenKt$DetailsScreenBody$27$8$11$6$1$1.invoke:246 < DetailsScreenKt$DetailsScreenBody$27$8$11$6$1$1.invoke:1 < JamPanelKt$$ExternalSyntheticLambda33.invoke:386
1x main DiskReadViolation OsFilmColours.of:13 < OsFilmColoursKt$rememberFilmColours$1$1.invokeSuspend:142
1x main DiskReadViolation AlbumUi$$ExternalSyntheticOutline0.m:11 < PlayerPrefs.statsOn:5 < BasePlayerScaffoldKt.BasePlayerScaffold--BhPkwc:3369 < PlayerScreenKt.PlayerScreen:6068
1x main DiskReadViolation ProfileConfigurationManager.prefs_delegate$lambda$0:6 < ProfileConfigurationManager.$r8$lambda$B3ZU5zhYIV-Se_Dmnjsia3Y3xkw:0 < ProfileConfigurationManager.getPrefs:2 < ProfileConfigurationManager.getLastActiveProfileId:0
1x main DiskReadViolation OsSeriesTracks.describedFirst:14 < BasePlayerScaffoldKt.BasePlayerScaffold--BhPkwc:2511 < PlayerScreenKt.PlayerScreen:6068 < MainActivity$onCreate$2$1$13$1$1.invoke:465
1x main DiskReadViolation ProfileConfigurationManager.getLastActiveProfileId:8 < MainActivity.splashEnabled:4 < MainActivity.splashEnabledAtLaunch:21 < MainActivity.onCreate:113
1x main DiskReadViolation YtFollows.all:27 < YtModel$loadHomeExtras$1.invokeSuspend:609 < YtModel.loadHomeExtras:16 < YtModel.ensure:146
1x main DiskReadViolation YtLocalLists.items:41 < YtLocalLists.nope:22 < YtLocalLists.without:10 < YtLocalLists.without:9
1x main DiskReadViolation DreamVideo.exists:16 < OsThemesKt.dreamPicks:319 < OsThemesKt.picksOf:46 < OsThemesKt.nameOn:89
1x main DiskReadViolation LyricsFinder.init:20 < YouTubeActivity.onCreate:216
1x main DiskReadViolation OsCat.load:21 < OsSettingsKt.OsSettingsSheet:611 < NeonHomeScreenKt$NeonHome$42.invoke:266 < NeonHomeScreenKt$NeonHome$42.invoke:1
1x main DiskReadViolation OsSpoilers.load:21 < DetailsViewModel.loadSpoilers:15 < DetailsScreenKt$DetailsScreenBody$27$8$9$1.invokeSuspend:11
1x main DiskReadViolation YtGuest.wake:30 < YtEngine.begin:94 < YtEngine.init:16 < YtCast.start:36
1x main DiskReadViolation YtGuest.prefs:15 < YtMine.prefs:9 < YtMine.page:20 < YtBrowseKt.FeedScreen:1140
1x main DiskReadViolation YtDropped.read:27 < YtDropped.init:20 < YouTubeActivity.onCreate:27
1x main DiskReadViolation YtGuest.prefs:15 < YtLocalLists.items:35 < YtLocalLists.nope:22 < YtLocalLists.without:10
```

First stack of each kind: health-strict.txt. Freezes: health-stalls.txt (Android's own dumps of the first ones, RenderThread included: health-stall-dumps.txt).
Threads by name per round: health-threads.txt, open files by kind: health-files.txt. The app's own journal: health-journal.txt.
