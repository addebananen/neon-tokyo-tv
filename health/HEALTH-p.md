# Neon Tokyo OS health pass

Android 12 emulator, Physical size: 1920x1080, density 320. Software GPU: frame times mean nothing here; start times, memory, threads, leaks, StrictMode and CPU behind other apps do.

## Starts (ms to the first frame, am start -W)

- Skia programs linked at a cold Home (first 20 s): 63 (shaders compiled: 189, trace lines: 163093)
- Home cold: 666 (cold) 547 (cold) 673 (cold) · Home from another app (running): 46 · Android's own settings cold on this runner: 554 873 708
- Film app first start: 363 · again (in memory, WARM): 326 · YouTube first start: 446

- The remote answered (key to picture, on the emulator's software graphics):
  - OK down: 11 presses, half within 91 ms, 95 of 100 within 672, slowest 672 on MainActivity (its own work: half 1, 95 of 100 within 2), its frame begun: half 22, 95 of 100 within 280, nothing changed after 1 more (last on MainActivity)
  - OK up: 2 presses, half within 741 ms, 95 of 100 within 741, slowest 741 on MainActivity (its own work: half 0, 95 of 100 within 0), its frame begun: half 474, 95 of 100 within 474
  - arrow: 126 presses, half within 516 ms, 95 of 100 within 1801, slowest 3894 on NeonHomeActivity (its own work: half 1, 95 of 100 within 12), its frame begun: half 117, 95 of 100 within 710
  - Back: 71 presses, half within 697 ms, 95 of 100 within 1441, slowest 1902 on NeonHomeActivity (its own work: half 1, 95 of 100 within 8), its frame begun: half 333, 95 of 100 within 792 (3 more than were seen drawn), nothing changed after 15 more (last on NeonHomeActivity)
  - 5 buttons gave under a press
- Films played in the soak: 0 of 6 · decoders the app held behind each round, on Home: 1, 1, 1, 1, 1, 1
## Memory and resources per round (after two full GCs)

| round | PSS MB | Java MB | native MB | graphics MB | threads | open files | activities | leaked |
|---|---|---|---|---|---|---|---|---|
| home | 107 | 16 | 49 | 0 | 90 | 211 | 1 | 0 |
| films | 171 | 9 | 118 | 0 | 124 | 259 | 2 | 0 |
| youtube | 490 | 17 | 159 | 0 | 168 | 470 | 3 | 0 |
| base | 482 | 22 | 153 | 0 | 173 | 495 | 3 | 0 |
| round1 | 490 | 31 | 141 | 0 | 131 | 589 | 2 | 0 |
| round2 | 485 | 30 | 129 | 0 | 133 | 548 | 2 | 0 |
| rebuilt | 491 | 26 | 137 | 0 | 119 | 613 | 2 | 0 |
| round3 | 496 | 26 | 135 | 0 | 128 | 640 | 2 | 0 |
| round4 | 505 | 32 | 132 | 0 | 126 | 657 | 2 | 0 |
| round5 | 500 | 29 | 122 | 0 | 128 | 655 | 2 | 0 |
| round6 | 492 | 35 | 100 | 0 | 126 | 639 | 2 | 0 |

Growth from round 2 to round 6: PSS 6 MB, Java 4 MB (from rounds 1-2's higher), threads -7, open files -1, pictures' buffers 1 (the least of the last two rounds against the most of rounds 2-3).
- PSS in kB at round2: code=86008 stack=4100 graphics=0 java-heap=30936 native-heap=146828 system=25849 total-pss=496373 private-other=202652 total-swap=0 shared=162476
- PSS in kB at round6: code=86300 stack=4096 graphics=0 java-heap=36656 native-heap=145852 system=27421 total-pss=503445 private-other=203120 total-swap=0 shared=167424
After every screen was rebuilt: Java -4 MB over the warmed-up level.

## Idle (CPU of one core, averaged over 60 s)

- Home settled: 0.7% · behind another app: 0.1% (threads then: 95)
- Google TV app: the interface 0.7% of 15.5%; the rest, 14.8%, is the Home film on the video plane (the emulator decodes it in software, the TV in its own chip)
- Home settled, by thread: HwBinder:3486_1 12.3%, ExoPlayer:Playb 1.5%, MediaCodec_loop 0.7%, RenderThread 0.5%, ExoPlayer:Media 0.2%
- Frames drawn by the app's windows in that minute: 2
- Bitmaps held at the end of the soak: Bitmaps: 218, 123.8 MB as ARGB_8888; 5 of 4 MB or more
  - 7.9 MB  1920x1080  <- A0.g.a  <- java.util.LinkedHashMap$LinkedHashMapEntry.value  <- com.lumera.app.launcher.PaintingCache$pictures$1.tail
  - 7.9 MB  1920x1080  <- A0.g.a  <- java.util.LinkedHashMap$LinkedHashMapEntry.value  <- com.lumera.app.launcher.PaintingCache$pictures$1.head
  - 7.9 MB  1920x1080  <- A0.g.a  <- static com.lumera.app.launcher.PaintingCache.home
  - 7.9 MB  1920x1080  <- A0.g.a  <- java.util.LinkedHashMap$LinkedHashMapEntry.value  <- com.lumera.app.launcher.TideStills$pictures$1.tail
  - 7.9 MB  1920x1080  <- A0.g.a  <- java.util.LinkedHashMap$LinkedHashMapEntry.value  <- com.lumera.app.launcher.TideStills$pictures$1.head
- Behind another app, by thread: om.neontokyo.tv 0.0%, neon-watchdog 0.0%
- The main thread was woken 3.4 times a second with Home settled, 1.1 behind another app (YouTube and the film app open behind it)
- The glass meanwhile: said nothing

## The relit film drawn smaller (what a slow chip gets)

- Half size, stretched: not checked: the relight was off (or the glass didn't come up) in the time given

## Problems

- Uncaught exceptions thrown by the probe (a thread's, a coroutine's on main and on IO, a queue's, a focus asked of nothing): not run
- Focus asked of what isn't on the screen, in the walk: 0 place(s) 
- Crashes of the OS app: 0 · exceptions caught instead of a crash: 0 · ANRs of the OS app: 0 (in its own code: 0, waiting on the emulator's draw or idle: 0; all ANRs: 0, dialogs answered: 0) · main-thread freezes (> 5 s on the emulator): 0 · StrictMode kinds: 37

### StrictMode, most frequent (count, where: main = main thread, vm = leaks)

```
4x main DiskReadViolation ShizukuBridge.isEnabled:9 < SiriBootReceiver$Companion.tryStart:20 < NeonHomeActivity.onCreate:318
2x main DiskReadViolation MainActivity.splashEnabled:42 < MainActivity.splashEnabledAtLaunch:21 < MainActivity.onCreate:113
2x main DiskReadViolation PhoneRemote.prefs:3 < PhoneRemote.isOn:5 < OsSettingsKt.rowsOf:14557 < OsSettingsKt.access$rowsOf:0
1x main DiskReadViolation YtGuest.prefs:15 < YtPassed.read:29 < YtPassed.last:16 < YtModel.load$lambda$203:25
1x main DiskReadViolation DisplayPrefs.prefs:7 < DisplayPrefs.uiPick:5 < OsSettingsKt.pictureName:16 < OsSettingsKt.rowsOf:366
1x main DiskReadViolation ProfileConfigurationManager.prefs_delegate$lambda$0:6 < ProfileConfigurationManager.a:0 < a.invoke:586 < ProfileConfigurationManager.getPrefs:2
1x main DiskReadViolation ChannelPictures.init:34 < YouTubeActivity.onCreate:82
1x main DiskReadViolation YtEngine.begin:88 < YtEngine.init:16 < YtEngine.init$default:5 < YouTubeActivity.onCreate:179
1x main DiskReadViolation YtFollows.all:26 < YtModel$loadHomeExtras$1.invokeSuspend:488 < YtModel.loadHomeExtras:16 < YtModel.ensure:125
1x main DiskReadViolation YtLocalLists.items:40 < YtLocalLists.nope:23 < YtLocalLists.without:10 < YtLocalLists.without:9
1x main DiskReadViolation MusicDiary.init:21 < YouTubeActivity.onCreate:22
1x main DiskReadViolation BrowsePrefs.sort:29 < GridViewScreenKt.GridViewScreen:761 < MainActivity$onCreate$2$1$13$1$1.invoke:244 < MainActivity$onCreate$2$1$13$1$1.invoke:1
1x main DiskReadViolation YtDropped.read:25 < YtDropped.init:24 < YouTubeActivity.onCreate:27
1x main DiskReadViolation YtShelves.read:21 < YtShelves.tonight:38 < YtModel$osHomeFallback$1.invokeSuspend:91
1x main DiskReadViolation YtGuest.prefs:15 < YtSeries.all:23 < YtSeries.upNextAt:12 < HomeRows.withNext:66
1x main DiskReadViolation YtGuest.wake:28 < YouTubeActivity.onCreate:2
1x main DiskReadViolation OsSpoilers.load:47 < DetailsViewModel.loadSpoilers:18 < DetailsScreenKt$DetailsScreenBody$24$7$9$1.invokeSuspend:11
1x main DiskReadViolation DisplayPrefs.uiPick:14 < OsSettingsKt.pictureName:16 < OsSettingsKt.rowsOf:366 < OsSettingsKt.access$rowsOf:0
1x main DiskReadViolation YtGuest.prefs:15 < YtLocalLists.items:34 < YtLocalLists.nope:23 < YtLocalLists.without:10
1x main DiskReadViolation YtGuest.wake:34 < YouTubeActivity.onCreate:2
1x main DiskReadViolation YtPassed.read:37 < YtPassed.last:16 < YtModel.load$lambda$203:25 < YtModel.m:0
1x main DiskReadViolation YtEngine.begin:41 < YtEngine.init:16 < YtEngine.init$default:5 < YouTubeActivity.onCreate:179
1x main DiskReadViolation YtGuest.prefs:15 < YtShelves.read:14 < YtShelves.tonight:38 < YtModel$osHomeFallback$1.invokeSuspend:91
1x main DiskReadViolation OsComingSoon.load:20 < DetailsScreenKt$DetailsScreenBody$24$7$11$4$1$1$2$12$8$1.invokeSuspend:13
1x main DiskReadViolation YtSeries.all:29 < YtSeries.upNextAt:12 < HomeRows.withNext:66 < YtModel.localResume:123
```

First stack of each kind: health-strict.txt. Freezes: health-stalls.txt (Android's own dumps of the first ones, RenderThread included: health-stall-dumps.txt).
Threads by name per round: health-threads.txt, open files by kind: health-files.txt. The app's own journal: health-journal.txt.
