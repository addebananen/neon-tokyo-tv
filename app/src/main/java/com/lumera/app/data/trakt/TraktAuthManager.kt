package com.lumera.app.data.trakt

import android.content.Context
import android.util.Log
import com.lumera.app.BuildConfig
import com.lumera.app.data.model.trakt.TraktDeviceCodeResponse
import com.lumera.app.data.model.trakt.TraktTokenResponse
import com.lumera.app.data.profile.ProfileConfigurationManager
import com.lumera.app.data.remote.TraktApiService
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

sealed class DeviceAuthState {
    data object Idle : DeviceAuthState()
    data class WaitingForUser(val userCode: String, val verificationUrl: String) : DeviceAuthState()
    data object Success : DeviceAuthState()
    data class Error(val message: String) : DeviceAuthState()
    data object Expired : DeviceAuthState()
}

@Singleton
class TraktAuthManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val traktApi: TraktApiService,
    private val profileConfigurationManager: ProfileConfigurationManager
) {
    companion object {
        private const val TAG = "TraktAuthManager"
        private const val PREFS_NAME = "trakt_auth"
        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_REFRESH_TOKEN = "refresh_token"
        private const val KEY_EXPIRES_AT = "expires_at"
        private const val KEY_LIST_SEEN = "watchlist_seen"
        private const val KEY_LIST_TO_REMOVE = "watchlist_to_remove"
        private const val REFRESH_AGAIN_MS = 30_000L
    }

    private val prefs by lazy { com.lumera.app.data.SecureStore.open(context, PREFS_NAME) }

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected

    private val _authState = MutableStateFlow<DeviceAuthState>(DeviceAuthState.Idle)
    val authState: StateFlow<DeviceAuthState> = _authState

    private fun activeProfileId(): Int = profileConfigurationManager.getLastActiveProfileId() ?: 1

    private fun profileKey(key: String, profileId: Int = activeProfileId()) = "${key}_$profileId"

    init {
        // Neon Tokyo OS: the encrypted store (a Keystore call and Tink's setup, a write on the
        // first run) is opened on a thread of its own, not on the main thread as the film app
        // starts; isConnected turns true when it is read, and the sync starts on that change
        if (com.lumera.app.os.NeonOs.active) {
            kotlin.concurrent.thread(name = "trakt-auth-open", isDaemon = true) {
                runCatching {
                    migrateGlobalTokensToProfile()
                    _isConnected.value = getAccessToken() != null
                }.onFailure { Log.w(TAG, "auth store not read", it) }
            }
        } else {
            migrateGlobalTokensToProfile()
            _isConnected.value = getAccessToken() != null
        }
    }

    /** One-time migration: move tokens saved without a profile suffix to the active profile. */
    private fun migrateGlobalTokensToProfile() {
        val globalToken = prefs.getString(KEY_ACCESS_TOKEN, null) ?: return
        val globalRefresh = prefs.getString(KEY_REFRESH_TOKEN, null)
        val globalExpiry = prefs.getLong(KEY_EXPIRES_AT, 0L)
        val pid = activeProfileId()

        prefs.edit()
            .putString(profileKey(KEY_ACCESS_TOKEN, pid), globalToken)
            .apply {
                if (globalRefresh != null) putString(profileKey(KEY_REFRESH_TOKEN, pid), globalRefresh)
                putLong(profileKey(KEY_EXPIRES_AT, pid), globalExpiry)
            }
            // Remove old global keys
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_EXPIRES_AT)
            .apply()

        Log.i(TAG, "Migrated Trakt tokens to profile $pid")
    }

    /** Refresh connection state for the current profile (call after profile switch). */
    fun refreshConnectionState() {
        _isConnected.value = getAccessToken() != null
    }

    // ── Token Storage (per-profile) ──

    private fun saveTokens(response: TraktTokenResponse, forProfile: Int? = null) {
        val pid = forProfile ?: activeProfileId()
        prefs.edit()
            .putString(profileKey(KEY_ACCESS_TOKEN, pid), response.accessToken)
            .putString(profileKey(KEY_REFRESH_TOKEN, pid), response.refreshToken)
            .putLong(profileKey(KEY_EXPIRES_AT, pid), response.createdAt + response.expiresIn)
            .apply()
        if (pid == activeProfileId()) _isConnected.value = true
    }

    /** Whose each token handed out is: a request may meet its refusal when another profile is in use. */
    private val tokenOf = java.util.concurrent.ConcurrentHashMap<String, Int>()

    fun getAccessToken(): String? {
        val pid = activeProfileId()
        val token = prefs.getString(profileKey(KEY_ACCESS_TOKEN, pid), null) ?: return null
        tokenOf[token] = pid
        // Proactive expiry check: flag as needing refresh if within 60 seconds of expiry
        val expiresAt = prefs.getLong(profileKey(KEY_EXPIRES_AT, pid), 0L)
        needsRefresh = expiresAt > 0 && System.currentTimeMillis() / 1000 >= expiresAt - 60
        if (needsRefresh) Log.d(TAG, "Token expired or expiring soon, needs refresh")
        return token
    }

    /** True if the token is expired or about to expire. Checked by the interceptor. */
    @Volatile var needsRefresh = false
        private set

    private fun clearTokens(pid: Int = activeProfileId()) {
        prefs.edit()
            .remove(profileKey(KEY_ACCESS_TOKEN, pid))
            .remove(profileKey(KEY_REFRESH_TOKEN, pid))
            .remove(profileKey(KEY_EXPIRES_AT, pid))
            .remove(profileKey(KEY_LIST_SEEN, pid))
            .remove(profileKey(KEY_LIST_TO_REMOVE, pid))
            .apply()
        if (pid == activeProfileId()) _isConnected.value = false
    }

    /** Clear tokens for a specific profile (e.g., when deleting the profile). */
    fun clearTokensForProfile(profileId: Int) {
        prefs.edit()
            .remove(profileKey(KEY_ACCESS_TOKEN, profileId))
            .remove(profileKey(KEY_REFRESH_TOKEN, profileId))
            .remove(profileKey(KEY_EXPIRES_AT, profileId))
            .remove(profileKey(KEY_LIST_SEEN, profileId))
            .remove(profileKey(KEY_LIST_TO_REMOVE, profileId))
            .apply()
    }

    // ── The watchlist's own memory (gone with the tokens: another account has another list) ──

    /** The titles that were on this profile's Trakt watchlist at the last sync. */
    var listSeen: Set<String>
        get() = prefs.getStringSet(profileKey(KEY_LIST_SEEN), null).orEmpty().toSet()
        set(ids) = prefs.edit().putStringSet(profileKey(KEY_LIST_SEEN), ids).apply()

    /** "type|id" of the titles taken off the list here that Trakt has not been told of yet. */
    val listToRemove: Set<String>
        get() = prefs.getStringSet(profileKey(KEY_LIST_TO_REMOVE), null).orEmpty().toSet()

    @Synchronized
    fun changeListToRemove(change: (Set<String>) -> Set<String>) {
        val before = listToRemove
        val after = change(before)
        if (after != before) prefs.edit().putStringSet(profileKey(KEY_LIST_TO_REMOVE), after).apply()
    }

    // ── Device Code Auth Flow ──

    // Trakt apps created since Oct 2026 get no client secret (the device code proves possession),
    // and Trakt rejects an empty one, so only send it when the build carries one
    private fun withClientSecret(vararg fields: Pair<String, String>): Map<String, String> =
        if (BuildConfig.TRAKT_CLIENT_SECRET.isBlank()) mapOf(*fields)
        else mapOf(*fields, "client_secret" to BuildConfig.TRAKT_CLIENT_SECRET)

    /**
     * [forProfile]: the profile the link is for when it isn't the one in use (Neon Tokyo OS: a
     * profile just made on the welcome, before anyone has picked it).
     */
    suspend fun startDeviceAuth(forProfile: Int? = null) {
        _authState.value = DeviceAuthState.Idle
        try {
            val response = traktApi.getDeviceCode(
                mapOf("client_id" to BuildConfig.TRAKT_CLIENT_ID)
            )
            val body = response.body()
            if (!response.isSuccessful || body == null) {
                _authState.value = DeviceAuthState.Error("Failed to get device code")
                return
            }

            _authState.value = DeviceAuthState.WaitingForUser(
                userCode = body.userCode,
                verificationUrl = body.verificationUrl
            )

            pollForToken(body, forProfile)
        } catch (e: kotlinx.coroutines.CancellationException) {
            // (left, or asked for anew: no failure, and it stood as one the next time the page opened)
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Device auth failed", e)
            _authState.value = DeviceAuthState.Error(e.message ?: "Unknown error")
        }
    }

    private suspend fun pollForToken(deviceCode: TraktDeviceCodeResponse, forProfile: Int? = null) {
        val deadline = System.currentTimeMillis() + (deviceCode.expiresIn * 1000L)
        var interval = deviceCode.interval * 1000L

        while (System.currentTimeMillis() < deadline) {
            delay(interval)

            try {
                val response = traktApi.pollToken(
                    withClientSecret(
                        "code" to deviceCode.deviceCode,
                        "client_id" to BuildConfig.TRAKT_CLIENT_ID
                    )
                )

                when (response.code()) {
                    200 -> {
                        val tokenBody = response.body()
                        if (tokenBody != null) {
                            saveTokens(tokenBody, forProfile)
                            _authState.value = DeviceAuthState.Success
                            return
                        }
                    }
                    400 -> { /* Pending — keep polling */ }
                    404 -> { _authState.value = DeviceAuthState.Error("Invalid device code"); return }
                    409 -> { _authState.value = DeviceAuthState.Error("Code already used"); return }
                    410 -> { _authState.value = DeviceAuthState.Expired; return }
                    418 -> { _authState.value = DeviceAuthState.Error("Authorization denied"); return }
                    429 -> { interval += 1000L }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Poll attempt failed: ${e.message}")
            }
        }

        _authState.value = DeviceAuthState.Expired
    }

    // ── Token Refresh ──

    private val refreshing = kotlinx.coroutines.sync.Mutex()
    private val refreshFailedAt = java.util.concurrent.ConcurrentHashMap<Int, Long>()

    /**
     * A new access token in place of [stale] (the one a request went out with), or null if there is
     * none to be had. Called by TraktAuthInterceptor. One refresh at a time: a refresh token is good
     * for one, and two requests that met an old token together both spent it. The second was told
     * no, and that signed the profile out of Trakt.
     */
    suspend fun refreshAccessToken(stale: String): String? = refreshing.withLock {
        // (the profile whose token it was: with another one chosen in the meantime its request went
        // out again as the other's, and the two lists ran together)
        val pid = tokenOf[stale] ?: activeProfileId()
        // (whoever waited here finds the token the one before it fetched)
        val now = prefs.getString(profileKey(KEY_ACCESS_TOKEN, pid), null) ?: return@withLock null
        if (now != stale) return@withLock now
        // (one that could not be reached is left alone for a while, not asked by every request)
        refreshFailedAt[pid]?.let { if (android.os.SystemClock.elapsedRealtime() - it < REFRESH_AGAIN_MS) return@withLock null }
        fetchAccessToken(pid).also {
            if (it == null) refreshFailedAt[pid] = android.os.SystemClock.elapsedRealtime()
            else { refreshFailedAt.remove(pid); tokenOf.remove(stale) }
        }
    }

    private suspend fun fetchAccessToken(profileId: Int): String? {
        val refreshToken = prefs.getString(profileKey(KEY_REFRESH_TOKEN, profileId), null) ?: return null
        return try {
            val response = traktApi.refreshToken(
                withClientSecret(
                    "refresh_token" to refreshToken,
                    "client_id" to BuildConfig.TRAKT_CLIENT_ID,
                    "grant_type" to "refresh_token"
                )
            )
            val body = response.body()
            if (response.isSuccessful && body != null) {
                // (to the profile that asked: another may be in use by the time it comes)
                saveTokens(body, profileId)
                needsRefresh = false
                Log.i(TAG, "Token refreshed successfully")
                body.accessToken
            } else {
                Log.w(TAG, "Token refresh failed: ${response.code()}")
                if (response.code() == 401 || response.code() == 403) {
                    // Refresh token is also invalid — user needs to re-authenticate
                    clearTokens(profileId)
                }
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Token refresh error", e)
            null
        }
    }

    // ── Disconnect ──

    suspend fun disconnect() {
        val token = getAccessToken()
        if (token != null) {
            try {
                traktApi.revokeToken(
                    withClientSecret(
                        "token" to token,
                        "client_id" to BuildConfig.TRAKT_CLIENT_ID
                    )
                )
            } catch (e: Exception) {
                Log.w(TAG, "Token revocation failed: ${e.message}")
            }
        }
        clearTokens()
        _authState.value = DeviceAuthState.Idle
    }

    fun resetAuthState() {
        _authState.value = DeviceAuthState.Idle
    }
}
