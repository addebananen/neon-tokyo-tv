package com.lumera.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lumera.app.data.local.AddonDao
import com.lumera.app.data.model.ProfileEntity
import com.lumera.app.data.profile.ProfileConfigurationManager
import com.lumera.app.data.trakt.TraktAuthManager
import com.lumera.app.data.trakt.TraktSyncManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    private val dao: AddonDao,
    private val profileConfigurationManager: ProfileConfigurationManager,
    private val traktAuthManager: TraktAuthManager,
    private val traktSyncManager: TraktSyncManager,
    private val stremioWatchSync: com.lumera.app.handoff.StremioWatchSync
) : ViewModel() {

    private val _activeProfile = MutableStateFlow<ProfileEntity?>(null)
    val activeProfile: StateFlow<ProfileEntity?> = _activeProfile

    private var profileJob: Job? = null
    private var traktSyncJob: Job? = null
    private var traktConnectionJob: Job? = null
    private var loginJob: Job? = null
    private var stremioSyncJob: Job? = null
    private var resumeSyncJob: Job? = null

    companion object {
        private const val TRAKT_POLL_INTERVAL_MS = 30_000L // 30 seconds
        private const val STREMIO_POLL_INTERVAL_MS = 120_000L
        // Behind Neon Home or another app: Home's Continue watching still gets what changed
        // elsewhere, just without a request every half minute while the app is out of sight
        private const val TRAKT_POLL_AWAY_MS = 300_000L
        private const val STREMIO_POLL_AWAY_MS = 600_000L
        private const val STREMIO_PUSH_GAP_MS = 30_000L
        private const val STREMIO_PUSH_DELAY_MS = 5_000L
    }

    // Call this when user clicks a profile
    fun login(id: Int) {
        val previousLogin = loginJob
        loginJob = viewModelScope.launch {
            previousLogin?.cancelAndJoin()
            // The last profile's Trakt sync must be done before anything is saved as the new one's
            stopTraktSync()

            profileConfigurationManager.activateProfile(id)
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { profileConfigurationManager.finishStarterCatalog() }
            }

            profileJob?.cancel()
            profileJob = viewModelScope.launch {
                dao.getProfileFlow(id).collect { profile ->
                    _activeProfile.value = profile
                }
            }

            startStremioWatchSync()

            // Refresh Trakt connection for this profile and start periodic sync
            traktAuthManager.refreshConnectionState()
            traktSyncManager.resetActivityState()
            startTraktPeriodicSync()

            // Watch for Trakt connection changes (e.g. user connects after login)
            traktConnectionJob = viewModelScope.launch {
                traktAuthManager.isConnected.collect { connected ->
                    if (connected && traktSyncJob?.isActive != true) {
                        startTraktPeriodicSync()
                    } else if (!connected) {
                        traktSyncJob?.cancel()
                    }
                }
            }
        }
    }

    /**
     * Continue watching kept the same as the Stremio account's (for the profile it belongs to):
     * now, a few seconds after each change here, and every two minutes for changes elsewhere.
     */
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    private fun startStremioWatchSync() {
        stremioSyncJob?.cancel()
        stremioSyncJob = viewModelScope.launch(Dispatchers.IO) {
            // (it does nothing for a profile the account isn't kept with; asked each time, so an
            // account linked, or given to this profile, later on is kept too)
            stremioWatchSync.sync()
            launch {
                dao.getLastWatchedAt()
                    .drop(1)
                    .debounce(STREMIO_PUSH_DELAY_MS)
                    // the player saves progress every 10 s: one push per half minute at most while watching
                    .conflate()
                    .collect {
                        stremioWatchSync.pushChanges()
                        delay(STREMIO_PUSH_GAP_MS)
                    }
            }
            var watching = 0
            while (isActive) {
                delay(if (inFront) STREMIO_POLL_INTERVAL_MS else STREMIO_POLL_AWAY_MS)
                // (what changed on the phone can wait while a film plays here: every fifth time)
                if (com.lumera.app.overlay.PlaybackSignal.current?.playing == true && ++watching % 5 != 0) continue
                // (Neon Tokyo OS: not while the screen is off)
                if (com.lumera.app.os.OsScreen.off()) continue
                stremioWatchSync.sync()
            }
        }
    }

    /** Whether Neon Tokyo itself is on screen; Home shares the process, so the loops keep running. */
    @Volatile private var inFront = true

    fun onStopped() {
        inFront = false
    }

    /** The app came back to the front: what was watched on the phone meanwhile comes in now. */
    fun onResumed() {
        val wasAway = !inFront
        inFront = true
        if (wasAway && traktAuthManager.isConnected.value) {
            resumeSyncJob?.cancel()
            resumeSyncJob = viewModelScope.launch(Dispatchers.IO) { runCatching { traktSyncManager.checkAndSync() } }
        }
        viewModelScope.launch(Dispatchers.IO) {
            if (stremioWatchSync.appliesNow()) stremioWatchSync.sync()
        }
    }

    private suspend fun stopTraktSync() {
        // (Stremio's saves by the profile's id and isn't waited for: on a slow network its request
        // held the profile just chosen for as long as it took to give up)
        stremioSyncJob?.cancel()
        // (the one begun as the app came back too: on "Who's watching?" the next profile is chosen
        // within its seconds, and got the last one's lists)
        resumeSyncJob?.cancelAndJoin()
        traktConnectionJob?.cancelAndJoin()
        traktSyncJob?.cancelAndJoin()
    }

    private fun startTraktPeriodicSync() {
        traktSyncJob?.cancel()
        if (!traktAuthManager.isConnected.value) return

        traktSyncJob = viewModelScope.launch(Dispatchers.IO) {
            // Immediate full sync on login; what was watched here before Trakt was linked goes up first
            traktSyncManager.pushLocalHistory()
            // (all three lists, as nothing is known of any yet; the check below then asks for a
            // list only once it has changed, not for all of them again half a minute later)
            traktSyncManager.resetActivityState()
            traktSyncManager.checkAndSync()

            // Then lightweight activity check every 30 seconds —
            // only triggers a full sync when Trakt detects changes
            while (isActive) {
                delay(if (inFront) TRAKT_POLL_INTERVAL_MS else TRAKT_POLL_AWAY_MS)
                if (com.lumera.app.os.OsScreen.off()) continue
                traktSyncManager.checkAndSync()
            }
        }
    }

    fun logout() {
        val previousLogin = loginJob
        loginJob = viewModelScope.launch {
            previousLogin?.cancelAndJoin()
            stopTraktSync()
            profileJob?.cancel()
            profileConfigurationManager.deactivateProfile()
            _activeProfile.value = null
        }
    }
}
