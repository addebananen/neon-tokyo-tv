# Neon Tokyo OS health pass

Android 12 emulator, Physical size: 1920x1080, density 320. Software GPU: frame times mean nothing here; start times, memory, threads, leaks, StrictMode and CPU behind other apps do.

## Starts (ms to the first frame, am start -W)

- Skia programs linked at a cold Home (first 20 s): 72 (shaders compiled: 216, trace lines: 203495)
- Home cold: 480 (cold) 411 (cold) 407 (cold) · Home from another app (running): 36 · Android's own settings cold on this runner: 496 1774 1149
- Film app first start: 138 · again (in memory, WARM): 150 · YouTube first start: 300

- The remote answered (key to picture, on the emulator's software graphics):
  - OK down: 10 presses, half within 42 ms, 95 of 100 within 675, slowest 675 on MainActivity (its own work: half 0, 95 of 100 within 0), its frame begun: half 20, 95 of 100 within 278, nothing changed after 2 more (last on MainActivity), no button gave under 5
  - OK up: 3 presses, half within 411 ms, 95 of 100 within 470, slowest 470 on MainActivity (its own work: half 1, 95 of 100 within 1), its frame begun: half 308, 95 of 100 within 340
  - arrow: 120 presses, half within 501 ms, 95 of 100 within 2513, slowest 3980 on NeonHomeActivity (its own work: half 1, 95 of 100 within 6), its frame begun: half 96, 95 of 100 within 724
  - Back: 77 presses, half within 481 ms, 95 of 100 within 2087, slowest 3158 on NeonHomeActivity (its own work: half 0, 95 of 100 within 8), its frame begun: half 237, 95 of 100 within 814 (5 more than were seen drawn)
  - 5 buttons gave under a press
- Films played in the soak: 6 of 6 · decoders the app held behind each round, on Home: 0, 0, 0, 0, 0, 0
## Memory and resources per round (after two full GCs)

| round | PSS MB | Java MB | native MB | graphics MB | threads | open files | activities | leaked |
|---|---|---|---|---|---|---|---|---|
| home | 175 | 8 | 64 | 0 | 70 | 240 | 1 | 0 |
| films | 247 | 10 | 125 | 0 | 113 | 326 | 2 | 0 |
| youtube | 357 | 14 | 155 | 0 | 148 | 533 | 3 | 0 |
| base | 355 | 14 | 150 | 0 | 148 | 535 | 3 | 0 |
| round1 | 374 | 20 | 148 | 0 | 126 | 607 | 2 | 0 |
| round2 | 379 | 21 | 148 | 0 | 118 | 615 | 2 | 0 |
| rebuilt | 389 | 28 | 147 | 0 | 121 | 652 | 2 | 0 |
| round3 | 365 | 21 | 125 | 0 | 116 | 656 | 2 | 0 |
| round4 | 382 | 21 | 140 | 0 | 120 | 681 | 2 | 0 |
| round5 | 383 | 21 | 137 | 0 | 119 | 640 | 2 | 0 |
| round6 | 393 | 22 | 143 | 0 | 118 | 645 | 2 | 0 |
| beforeguide | 394 | 30 | 196 | 0 | 127 | 760 | 3 | 0 |
| bigguide | 509 | 45 | 191 | 0 | 126 | 656 | 3 | 0 |
| guidegone | 322 | 23 | 83 | 0 | 96 | 455 | 1 | 0 |

Growth from round 2 to round 6: PSS 13 MB, Java 1 MB (from rounds 1-2's higher), threads 0, open files -13, pictures' buffers -6 (the least of the last two rounds against the most of rounds 2-3).
- PSS in kB at round2: code=163208 stack=3652 graphics=0 java-heap=21436 native-heap=159444 system=19364 total-pss=388604 private-other=21500 total-swap=0 shared=160840
- PSS in kB at round6: code=163596 stack=3320 graphics=0 java-heap=22984 native-heap=170880 system=19509 total-pss=401925 private-other=21636 total-swap=0 shared=161568
After every screen was rebuilt: Java 7 MB over the warmed-up level.

## Idle (CPU of one core, averaged over 60 s)

- Home settled: 0.7% · behind another app: 0.1% (threads then: 99)
- Home settled, by thread: RenderThread 0.4%, om.neontokyo.os 0.1%, NeonGlass 0.0%, DefaultExecutor 0.0%, neon-watchdog 0.0%
- Frames drawn by the app's windows in that minute: 4
- Bitmaps held at the end of the soak: Bitmaps: 213, 112.6 MB as ARGB_8888; 3 of 4 MB or more
  - 7.9 MB  1920x1080  <- androidx.compose.ui.graphics.AndroidImageBitmap.bitmap  <- static com.lumera.app.launcher.PaintingCache.home
  - 7.9 MB  1920x1080  <- androidx.compose.ui.graphics.AndroidImageBitmap.bitmap  <- java.util.LinkedHashMap$LinkedHashMapEntry.value  <- com.lumera.app.launcher.TideStills$pictures$1.tail
  - 7.9 MB  1920x1080  <- androidx.compose.ui.graphics.AndroidImageBitmap.bitmap  <- java.util.LinkedHashMap$LinkedHashMapEntry.value  <- com.lumera.app.launcher.TideStills$pictures$1.head
- Behind another app, by thread: om.neontokyo.os 0.0%, DefaultExecutor 0.0%
- The main thread was woken 8.7 times a second with Home settled, 1.8 behind another app (YouTube and the film app open behind it)
- The glass meanwhile: 5x surface gone; 5x surface 1920x1080; 5x first frame on the surface (relit true)

## The relit film drawn smaller (what a slow chip gets)

- Half size, stretched: whole (brightness 97 against 94 at full size)

## Problems

- Keys held down and a guide of 15,000 channels: 13 holds; big guide: 15000 channels in 20 groups, ready in 1124 ms · Guide for 15000 channels, 135000 programmes, in 2528 ms, held in a channel: 2 asked for; Java 29 MB before, 45 with it, 22 after; freezes: 0 (0 in app code)
- Uncaught exceptions thrown by the probe (a thread's, a coroutine's on main and on IO, a queue's, a focus asked of nothing): 6 of 6 lines: lived through
- Focus asked of what isn't on the screen, in the walk: 0 place(s) 
- Crashes of the OS app: 0 · exceptions caught instead of a crash: 0 · ANRs of the OS app: 0 (in its own code: 0, waiting on the emulator's draw or idle: 0; all ANRs: 0, dialogs answered: 0) · main-thread freezes (> 5 s on the emulator): 2 (RenderThread in the dumps: shader compile 2) · StrictMode kinds: 40

### StrictMode, most frequent (count, where: main = main thread, vm = leaks)

```
12x main DiskReadViolation JamSongUiKt$$ExternalSyntheticLambda7.invoke:1378
6x main DiskReadViolation DreamVideo.exists:7 < OsThemesKt.dreamPicks:319 < OsThemesKt.picksOf:46 < OsThemesKt.wornOn:90
6x main DiskReadViolation DreamVideo.exists:16 < OsThemesKt.dreamPicks:319 < OsThemesKt.picksOf:46 < OsThemesKt.wornOn:90
3x main DiskReadViolation ProfileScreenKt.OsNeonWordmark:56 < ProfileScreenKt.WelcomeView:532 < ProfileScreenKt$ProfileScreen$1$2.invoke:90 < ProfileScreenKt$ProfileScreen$1$2.invoke:1
3x main DiskReadViolation RoomPen.<init>:104 < OsRoomKt.OsRoom:1236 < OsSettingsKt$OsSettingsSheet$9$7$2$1$1$3.invoke:2 < OsSettingsKt$OsSettingsSheet$9$7$2$1$1$3.invoke:1
3x main DiskReadViolation ExoPlayerBackend.Content$lambda$14$lambda$13:12 < ExoPlayerBackend.$r8$lambda$SzZ-r9SAZpCx0UQ-5i5d638aoyY:0 < ExoPlayerBackend$$ExternalSyntheticLambda5.invoke:23 < OsMultiviewKt$$ExternalSyntheticLambda6.invoke:303
3x main DiskReadViolation ProfileScreenKt.OsNeonWordmarkSmall:100 < ProfileScreenKt.OsWizardNameStep:475 < ProfileScreenKt.WizardNameStep:120 < ProfileScreenKt$ProfileScreen$1$2.invoke:73
2x main DiskReadViolation RetroLibrary.lastGame:9 < HomeGamesKt.GamesTab:3990 < NeonHomeScreenKt$NeonHome$39$7$4$27$1.invoke:116 < NeonHomeScreenKt$NeonHome$39$7$4$27$1.invoke:1
2x main DiskReadViolation OsVersions.updatedAt:14 < OsSettingsKt.rowsOf:15605 < OsSettingsKt.access$rowsOf:0 < OsSettingsKt$OsSettingsSheet$9$7$2$2$2$rowsFor$1.invoke:109
2x main DiskReadViolation MainActivity.splashEnabled:42 < MainActivity.splashEnabledAtLaunch:21 < MainActivity.onCreate:113
2x main DiskReadViolation HourShow.on:9 < QuietShoalKt$HourSchool$2$1.invokeSuspend:34
1x main DiskReadViolation PlayerPrefs.statsOn:11 < BasePlayerScaffoldKt.BasePlayerScaffold-ZcfPVuE:3298 < PlayerScreenKt.PlayerScreen:5786 < MainActivity$onCreate$2$1$13$1$1.invoke:465
1x main DiskReadViolation OsFilmColours.of:13 < OsFilmColoursKt$rememberFilmColours$1$1.invokeSuspend:142
1x main DiskReadViolation ProfileConfigurationManager.prefs_delegate$lambda$0:6 < ProfileConfigurationManager.$r8$lambda$B3ZU5zhYIV-Se_Dmnjsia3Y3xkw:0 < ProfileConfigurationManager.getPrefs:2 < ProfileConfigurationManager.getLastActiveProfileId:0
1x main DiskReadViolation YtLocalLists.items:41 < YtLocalLists.nope:22 < YtLocalLists.without:10 < YtLocalLists.without:9
1x main DiskReadViolation OsSpoilers.load:47 < DetailsViewModel.loadSpoilers:15 < DetailsScreenKt$DetailsScreenBody$25$8$9$1.invokeSuspend:11
1x main DiskReadViolation BrowsePrefs.sort:30 < GridViewScreenKt.GridViewScreen:762 < MainActivity$onCreate$2$1$13$1$1.invoke:249 < MainActivity$onCreate$2$1$13$1$1.invoke:1
1x main DiskReadViolation LyricsFinder.init:20 < YouTubeActivity.onCreate:211
1x main DiskReadViolation YtGuest.wake:30 < YtEngine.begin:94 < YtEngine.init:16 < YtCast.start:36
1x main DiskReadViolation YtDropped.read:27 < YtDropped.init:20 < YouTubeActivity.onCreate:27
1x main DiskReadViolation YtGuest.prefs:15 < YtLocalLists.items:35 < YtLocalLists.nope:22 < YtLocalLists.without:10
1x main DiskReadViolation YtGuest.prefs:15 < YtPassed.read:31 < YtPassed.last:11 < YtModel.load$lambda$210:25
1x main DiskReadViolation LocalResume.load:31 < LocalResume.watching:1 < YtModel.localResume:11 < YtModel.access$localResume:0
1x main DiskReadViolation ChannelPictures.init:22 < YouTubeActivity.onCreate:82
1x main DiskReadViolation YtGuest.prefs:15 < YtSeries.all:25 < YtSeries.upNextAt:12 < HomeRows.withNext:62
```

First stack of each kind: health-strict.txt. Freezes: health-stalls.txt (Android's own dumps of the first ones, RenderThread included: health-stall-dumps.txt).
Threads by name per round: health-threads.txt, open files by kind: health-files.txt. The app's own journal: health-journal.txt.
