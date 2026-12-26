# Neon Tokyo OS health pass

Android 12 emulator, Physical size: 1920x1080, density 320. Software GPU: frame times mean nothing here; start times, memory, threads, leaks, StrictMode and CPU behind other apps do.

## Starts (ms to the first frame, am start -W)

- Home cold: 660 (cold) 540 (cold) 520 (cold) · Home from another app (running): 54
- Film app first start: 1314 · again (in memory, WARM): 330 · YouTube first start: 320

## Memory and resources per round (after two full GCs)

| round | PSS MB | Java MB | native MB | graphics MB | threads | open files | activities | leaked |
|---|---|---|---|---|---|---|---|---|
| base | 505 | 20 | 175 | 0 | 119 | 426 | 3 | 0 |
| round1 | 518 | 24 | 175 | 0 | 113 | 429 | 2 | 0 |
| round2 | 496 | 24 | 147 | 0 | 95 | 423 | 2 | 0 |
| rebuilt | 483 | 18 | 136 | 0 | 100 | 412 | 2 | 0 |
| round3 | 484 | 23 | 127 | 0 | 96 | 405 | 2 | 0 |
| round4 | 486 | 24 | 122 | 0 | 93 | 404 | 2 | 0 |
| round5 | 483 | 20 | 117 | 0 | 94 | 405 | 2 | 0 |
| round6 | 483 | 20 | 111 | 0 | 93 | 405 | 2 | 0 |

Growth from round 2 to round 6: PSS -13 MB, Java -4 MB (from rounds 1-2's higher), threads -2, open files -18.
After every screen was rebuilt: Java -6 MB over the warmed-up level.

## Idle (CPU of one core, averaged over 60 s)

- Home settled: 0.3% · behind another app: 0.1% (threads then: 84)
- Google TV app: the interface 0.3% of 15.5%; the rest, 15.2%, is the Home film on the video plane (the emulator decodes it in software, the TV in its own chip)
- Home settled, by thread: HwBinder:2994_1 12.3%, ExoPlayer:Playb 1.7%, MediaCodec_loop 0.7%, ExoPlayer:Media 0.2%, CodecLooper 0.1%
- Frames drawn by the app's windows in that minute: 1
- Bitmaps held at the end of the soak: Bitmaps: 88, 125.1 MB as ARGB_8888; 10 of 4 MB or more
  - 14.1 MB  1920x1920  <- sun.misc.Cleaner.referent  <- sun.misc.Cleaner.next  <- sun.misc.Cleaner.next  <- sun.misc.Cleaner.next  <- sun.misc.Cleaner.next
  - 14.0 MB  1916x1920  <- sun.misc.Cleaner.referent  <- sun.misc.Cleaner.next  <- sun.misc.Cleaner.next  <- sun.misc.Cleaner.next  <- sun.misc.Cleaner.next
  - 14.0 MB  1920x1914  <- sun.misc.Cleaner.referent  <- sun.misc.Cleaner.next  <- sun.misc.Cleaner.next  <- sun.misc.Cleaner.next  <- sun.misc.Cleaner.next
  - 12.4 MB  1919x1695  <- sun.misc.Cleaner.referent  <- sun.misc.Cleaner.next  <- sun.misc.Cleaner.next  <- sun.misc.Cleaner.next  <- sun.misc.Cleaner.next
  - 7.9 MB  1920x1080  <- sun.misc.Cleaner.referent  <- sun.misc.Cleaner.prev  <- sun.misc.Cleaner.prev  <- sun.misc.Cleaner.prev  <- sun.misc.Cleaner.prev
  - 7.9 MB  1920x1080  <- sun.misc.Cleaner.referent  <- sun.misc.Cleaner.prev  <- sun.misc.Cleaner.prev  <- sun.misc.Cleaner.prev  <- sun.misc.Cleaner.prev
- Behind another app, by thread: om.neontokyo.tv 0.0%, neon-watchdog 0.0%
- The glass meanwhile: said nothing

## The relit film drawn smaller (what a slow chip gets)

- Half size, stretched: not checked: the relight was off (or the glass didn't come up) in the time given

## Problems

- Crashes of the OS app: 0 · exceptions caught instead of a crash: 0 · ANRs of the OS app: 0 (in its own code: 0, waiting on the emulator's draw or idle: 0; all ANRs: 0, dialogs answered: 0) · main-thread freezes (> 5 s on the emulator): 0 · StrictMode kinds: 23

### StrictMode, most frequent (count, where: main = main thread, vm = leaks)

```
4x main DiskReadViolation ShizukuBridge.isEnabled:9 < SiriBootReceiver$Companion.tryStart:20 < NeonHomeActivity.onCreate:297
4x main DiskReadViolation MainActivity.splashEnabledAtLaunch:4 < MainActivity.onCreate:111
2x main DiskReadViolation PhoneRemote.prefs:3 < PhoneRemote.isOn:5 < OsSettingsKt.rowsOf:14333 < OsSettingsKt.access$rowsOf:0
1x main DiskReadViolation ProfileConfigurationManager.prefs_delegate$lambda$0:5 < ProfileConfigurationManager.a:0 < ProfileConfigurationManager.getPrefs:2 < ProfileConfigurationManager.getLastActiveProfileId:0
1x main DiskReadViolation LocalResume.load:17 < LocalResume.watching:1 < LocalResume.watching$default:6 < YtModel.localResume:14
1x main DiskReadViolation YtLocalLists.items:33 < YtLocalLists.nope:23 < YtModel$loadHomeExtras$1$shorts$1.invokeSuspend:62
1x main DiskReadViolation DisplayPrefs.prefs:7 < DisplayPrefs.uiPick:5 < OsSettingsKt.pictureName:16 < OsSettingsKt.rowsOf:279
1x main DiskReadViolation RecentApps.list:25 < RecentApps.seen:21 < MainActivity.onPause:20
1x main DiskReadViolation MusicListens.disliked:19 < YtLocalLists.nope:72 < YtModel$loadHomeExtras$1$shorts$1.invokeSuspend:62
1x main DiskReadViolation PlaybackTrackSelectionStore.<init>:11 < DaggerLumeraApplication_HiltComponents_SingletonC$SingletonCImpl$SwitchingProvider.get:677 < DaggerLumeraApplication_HiltComponents_SingletonC$ActivityCImpl.injectMainActivity2:21 < DaggerLumeraApplication_HiltComponents_SingletonC$ActivityCImpl.injectMainActivity:0
1x main DiskReadViolation ProfileConfigurationManager.getLastActiveProfileId:7 < MainActivity.splashEnabled:4 < MainActivity.splashEnabledAtLaunch:17 < MainActivity.onCreate:111
1x main DiskReadViolation YtEngine.init:21 < YouTubeActivity.onCreate:125
1x main DiskReadViolation CoverArt.init:16 < YouTubeActivity.onCreate:133
1x main DiskReadViolation SourceSelectionStore.<init>:12 < DaggerLumeraApplication_HiltComponents_SingletonC$SingletonCImpl$SwitchingProvider.get:693 < DaggerLumeraApplication_HiltComponents_SingletonC$ActivityCImpl.injectMainActivity2:6 < DaggerLumeraApplication_HiltComponents_SingletonC$ActivityCImpl.injectMainActivity:0
1x main DiskReadViolation DisplayPrefs.uiPick:14 < OsSettingsKt.pictureName:16 < OsSettingsKt.rowsOf:279 < OsSettingsKt.access$rowsOf:0
1x main DiskReadViolation ChannelPictures.init:25 < YouTubeActivity.onCreate:37
1x main DiskReadViolation YtFollows.all:19 < YtModel$loadHomeExtras$1.invokeSuspend:323 < YtModel.loadHomeExtras:16 < YtModel.ensure:145
1x main DiskReadViolation YtLocalLists.items:39 < YtLocalLists.nope:23 < YtModel$loadHomeExtras$1$shorts$1.invokeSuspend:62
1x main DiskReadViolation LocalResume.load:30 < LocalResume.watching:1 < LocalResume.watching$default:6 < YtModel.localResume:14
1x main DiskReadViolation YtFollows.all:25 < YtModel$loadHomeExtras$1.invokeSuspend:323 < YtModel.loadHomeExtras:16 < YtModel.ensure:145
1x main DiskReadViolation RecentApps.prefs:7 < RecentApps.list:18 < RecentApps.seen:21 < MainActivity.onPause:20
1x main DiskReadViolation MusicListens.disliked:25 < YtLocalLists.nope:72 < YtModel$loadHomeExtras$1$shorts$1.invokeSuspend:62
1x main DiskReadViolation ChannelPictures.init:34 < YouTubeActivity.onCreate:37
```

First stack of each kind: health-strict.txt. Freezes: health-stalls.txt (Android's own dumps of the first ones, RenderThread included: health-stall-dumps.txt).
Threads by name per round: health-threads.txt. The app's own journal: health-journal.txt.
