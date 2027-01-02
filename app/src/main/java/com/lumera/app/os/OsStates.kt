package com.lumera.app.os

/**
 * Neon Tokyo OS: the app-wide objects that hold Compose state and are written by workers (a match
 * read in, a recording, a notice, a cover), made on the main thread as the process starts, before
 * anything is drawn. One of them first touched by a worker while a screen was being composed ended
 * the process Home lives in: "Reading a state that was created after the snapshot was taken" (the
 * Games tab, CI run 52708183155). A new object of the kind belongs in this list.
 */
internal object OsStates {
    /** How many there are (counted, so none is dropped as unused). */
    fun make(): Int {
        val began = android.os.SystemClock.elapsedRealtimeNanos()
        return made().also { android.util.Log.i("NeonHealth", "shared states: $it made in ${(android.os.SystemClock.elapsedRealtimeNanos() - began) / 1000} us") }
    }

    private fun made(): Int {
        val all = listOf<Any>(
            // Home, its Today row and what it says
            com.lumera.app.launcher.HomeToday, com.lumera.app.launcher.TodayExtra, com.lumera.app.launcher.HomeBoard, com.lumera.app.launcher.WaterLine, com.lumera.app.launcher.SleepTide, com.lumera.app.control.CcRounds, com.lumera.app.launcher.HomeExtraApps,
            com.lumera.app.launcher.OsMyLooks, com.lumera.app.launcher.OsPhotoLooks, com.lumera.app.launcher.PhotoEvening, com.lumera.app.launcher.LookSign, com.lumera.app.launcher.OsCat, com.lumera.app.launcher.QuietClock, com.lumera.app.launcher.PictureStill,
            // (read or loaded as Home's first frame is composed, and by the overlay's and the phone's workers: how
            // the tiles move ended the process so in CI run 53155773551)
            com.lumera.app.launcher.HomeMotion, com.lumera.app.launcher.HomeSheets, com.lumera.app.launcher.HomeBackTo, com.lumera.app.launcher.HomePanelAsk, com.lumera.app.launcher.OffGrid,
            com.lumera.app.launcher.HomeDoorKeys, com.lumera.app.launcher.HomeRowKept, com.lumera.app.launcher.TideVeil, com.lumera.app.launcher.OsDayNight, com.lumera.app.control.CcShown, com.lumera.app.ui.motion.NeonMotion, com.lumera.app.ui.motion.OsLookLight,
            com.lumera.app.launcher.HomeGamesHook, com.lumera.app.launcher.AppLeave, com.lumera.app.overlay.OsBanners,
            OsNotices, OsAppLooks, OsAccess, OsRest,
            // the film app and live TV
            com.lumera.app.livetv.OsLiveScore, com.lumera.app.livetv.OsMatchTickets, com.lumera.app.livetv.OsTeams, com.lumera.app.livetv.LiveRecordings,
            com.lumera.app.livetv.LiveReminders, OsComingSoon, com.lumera.app.ui.watchlist.OsTellHere, com.lumera.app.ui.home.OsHomeSeasons, com.lumera.app.ui.home.OsFolds,
            com.lumera.app.ui.details.OsSpoilers, com.lumera.app.remote_input.phone.RemoteSearch,
            com.lumera.app.ui.search.OsSearchAirs,
            // YouTube
            com.lumera.app.youtube.YtChannelNews, com.lumera.app.youtube.ui.YtPicture, com.lumera.app.youtube.ui.YtAmbient,
            // the Control Center
            com.lumera.app.control.CcExtra, com.lumera.app.control.CcLayout,
        )
        if (!NeonOs.box) return all.size
        // (every other one of the kind, by where it lives: run 1113 ended on one that a worker made as Home
        // came up, and any of them could be the next. OsStatesTest says which is missing)
        val more = listOf<Any>(
            com.lumera.app.assist.Assist, com.lumera.app.assist.AssistTimers, com.lumera.app.assist.Calendars, com.lumera.app.assist.Island, com.lumera.app.assist.PcLink,
            com.lumera.app.control.CcShown,
            com.lumera.app.dojo.DojoProgress, com.lumera.app.dojo.DojoSongs, com.lumera.app.dojo.LetRing,
            com.lumera.app.jam.Jam, com.lumera.app.jam.JamEcho, com.lumera.app.jam.JamRoots, com.lumera.app.jam.JamSongHud, com.lumera.app.jam.MyAxe, com.lumera.app.jam.TheirBass,
            com.lumera.app.launcher.HomeAmbient, com.lumera.app.launcher.HomeBackTo, com.lumera.app.launcher.BesideRows, com.lumera.app.launcher.HomeDoorKeys, com.lumera.app.launcher.HomeEdge, com.lumera.app.launcher.HomeMotion, com.lumera.app.launcher.HomeSheets, com.lumera.app.launcher.HomePanelAsk, com.lumera.app.launcher.OsSetUndo, com.lumera.app.launcher.OsSetFind, com.lumera.app.launcher.OsThemePreview, com.lumera.app.launcher.OsDayNight, com.lumera.app.launcher.OsWelcome, com.lumera.app.launcher.OsGuide, com.lumera.app.launcher.WelcomeLookShown, com.lumera.app.launcher.SubSheet, com.lumera.app.launcher.PadTestGuide, com.lumera.app.launcher.PhotoArrival, com.lumera.app.launcher.PhotoTable, com.lumera.app.launcher.HourShow, com.lumera.app.launcher.TideVeil,
            com.lumera.app.launcher.glass.GlassWeather, com.lumera.app.launcher.glass.NeonGlass,
            OsPlayerPreview,
            com.lumera.app.ui.AppAway,
            com.lumera.app.ui.components.PosterFlight,
            com.lumera.app.ui.details.OsPageTop, com.lumera.app.ui.details.OsPlayerOnScreen,
            com.lumera.app.ui.home.OsOnTvFocus,
            com.lumera.app.ui.motion.NeonMotion, com.lumera.app.ui.motion.OsLookLight,
            com.lumera.app.ui.navigation.OsRailDim,
            com.lumera.app.ui.player.os.NeonStartAhead, com.lumera.app.ui.player.os.OsFilmWords, com.lumera.app.ui.player.os.OsMini,
            com.lumera.app.ui.watchlist.OsMorningStub,
            com.lumera.app.youtube.YtLists,
            com.lumera.app.youtube.ui.YtFlight, com.lumera.app.youtube.ui.YtDoor, com.lumera.app.youtube.ui.YtFocusSpot, com.lumera.app.youtube.ui.QueueCarry, com.lumera.app.youtube.ui.YtRestLook, com.lumera.app.youtube.ui.RestSleeve,
            com.lumera.app.overlay.GameBar,
        )
        OsGames.states()
        return all.size + more.size + listOf<Any>(com.lumera.app.jam.JamSong, com.lumera.app.jam.JamSongs, com.lumera.app.jam.JamKnock, com.lumera.app.jam.Drummer, com.lumera.app.launcher.glass.DeepBlueTide, OsVersions, GameFaces, GameSeal, RetroLeft, com.lumera.app.launcher.CaptureUse, com.lumera.app.launcher.LastKept, com.lumera.app.launcher.CaptureShapes).size
    }
}
