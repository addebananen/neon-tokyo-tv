package com.lumera.app.data.update

import com.lumera.app.os.NeonOs
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import androidx.core.content.FileProvider
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import com.lumera.app.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

data class UpdateInfo(
    val versionName: String,
    val changelog: String,
    val apkUrl: String
)

sealed class UpdateState {
    data object Idle : UpdateState()
    data object Checking : UpdateState()
    data class UpdateAvailable(val info: UpdateInfo) : UpdateState()
    data object UpToDate : UpdateState()
    data class Downloading(val progress: Float, val downloadedMb: Float = 0f, val totalMb: Float = 0f) : UpdateState()
    /**
     * Downloaded and handed to Android; or with [waits] kept for the owner to say when, as something
     * was on ([why]: what keeps it still). [ready]: how much of it the installer has; it asks once it has it all.
     */
    data class ReadyToInstall(val file: File, val waits: Boolean = false, val why: String? = null, val ready: Float = 1f) : UpdateState()
    data class Error(val message: String) : UpdateState()
}

// GitHub Releases API response (only fields we need)
/** Neon Tokyo OS releases: tag os-v<version>, APK neon-tokyo-os-<version>.apk. */
private const val OS_TAG = "os-v"
private const val RECORDING = "A recording is under way. Update when it is done."
private const val OS_ASSET = "neon-tokyo-os"

private data class GitHubRelease(
    @SerializedName("tag_name") val tagName: String,
    @SerializedName("body") val body: String?,
    @SerializedName("assets") val assets: List<GitHubAsset>
)

private data class GitHubAsset(
    @SerializedName("browser_download_url") val downloadUrl: String,
    @SerializedName("name") val name: String
)

@Singleton
class AppUpdateManager @Inject constructor(
    private val okHttpClient: OkHttpClient,
    @ApplicationContext private val context: Context
) {
    private val prefs = context.getSharedPreferences("lumera_update_prefs", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state = _state.asStateFlow()

    val isPopupEnabled: Boolean
        get() = prefs.getBoolean(KEY_UPDATE_POPUP_ENABLED, true)

    fun setPopupEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_UPDATE_POPUP_ENABLED, enabled).apply()
    }

    private val gson = Gson()

    // A download goes on when the page that began it is closed, and is there again on the next one
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var download: Job? = null

    /** Cached release body from the last checkForUpdate, used for checksum extraction. */
    @Volatile
    private var lastReleaseBody: String? = null

    suspend fun checkForUpdate() {
        // (the film app looks as it opens: not over a download begun on Home)
        // (nor over one that is in and waits to be put on)
        if (download?.isActive == true || (_state.value as? UpdateState.ReadyToInstall)?.waits == true) return
        _state.value = UpdateState.Checking
        try {
            val release = withContext(Dispatchers.IO) { fetchLatestRelease() }
            if (release == null) {
                _state.value = UpdateState.UpToDate
                return
            }

            val remoteVersion = release.tagName.removePrefix("os-").removePrefix("v")
            val currentVersion = BuildConfig.VERSION_NAME

            if (isNewerVersion(remoteVersion, currentVersion)) {
                // Neon Tokyo OS takes only its own APK; the Google TV app never an OS one
                val apkAsset = release.assets.firstOrNull {
                    it.name.endsWith(".apk") && (if (NeonOs.box) it.name.startsWith(OS_ASSET) else !it.name.startsWith(OS_ASSET))
                }
                if (apkAsset != null) {
                    if (!isAllowedDownloadUrl(apkAsset.downloadUrl)) {
                        _state.value = UpdateState.Error("Update URL is not from a trusted source.")
                        return
                    }
                    lastReleaseBody = release.body
                    _state.value = UpdateState.UpdateAvailable(
                        UpdateInfo(
                            versionName = remoteVersion,
                            changelog = stripHashFromChangelog(release.body),
                            apkUrl = apkAsset.downloadUrl
                        )
                    )
                } else {
                    _state.value = UpdateState.Error("Release found but no APK attached.")
                }
            } else {
                _state.value = UpdateState.UpToDate
                // (what the last update left behind, well over a hundred megabytes)
                withContext(Dispatchers.IO) { runCatching { updateDir().deleteRecursively() } }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            if (_state.value is UpdateState.Checking) _state.value = UpdateState.Idle
            throw e
        } catch (e: Exception) {
            _state.value = UpdateState.Error(e.message ?: "Failed to check for updates.")
        }
    }

    /** Downloads the update and hands it to Android, one at a time; how it goes is in [state]. */
    @Synchronized
    fun downloadAndInstall(apkUrl: String) {
        if (download?.isActive == true) return
        download = scope.launch { fetchAndInstall(apkUrl) }
    }

    private suspend fun fetchAndInstall(apkUrl: String) {
        if (!isAllowedDownloadUrl(apkUrl)) {
            _state.value = UpdateState.Error("Download URL is not from a trusted source.")
            return
        }
        if (recording()) return
        _state.value = UpdateState.Downloading(0f)
        try {
            val apkFile = downloadApk(apkUrl)
            if (recording()) {
                apkFile.delete()
                return
            }
            // Neon Tokyo OS: an update that would stop a box with the module from booting is refused
            com.lumera.app.os.PrivappGuard.problem(context, apkFile)?.let { why ->
                apkFile.delete()
                _state.value = UpdateState.Error(why)
                return
            }
            // (copied into Android's installer here, off the main thread: the screen stood still
            // for the whole file)
            if (NeonOs.box && watching()) {
                // (Android's question came up over the film or the game begun while it downloaded:
                // the speed critic, round 18)
                _state.value = UpdateState.ReadyToInstall(apkFile, waits = true)
                android.util.Log.i("AppUpdate", "downloaded, kept until the owner installs it: something is on")
                com.lumera.app.os.OsNotices.add(context, com.lumera.app.launcher.Glyph.Update, "Update ready", "Downloaded. Install it from Updates on Home when it suits you")
                return
            }
            _state.value = UpdateState.ReadyToInstall(apkFile, ready = if (NeonOs.box) 0f else 1f)
            // (the box: this version and its data kept first, so there is a way back from the new one)
            com.lumera.app.os.OsVersions.beforeUpdate(context)?.let { why ->
                _state.value = UpdateState.ReadyToInstall(apkFile, waits = true, why = why)
                return
            }
            installApk(apkFile)
        } catch (e: Exception) {
            // (half an update is of no use, and it is well over a hundred megabytes)
            runCatching { updateDir().deleteRecursively() }
            _state.value = UpdateState.Error("Download failed: ${e.message}")
        }
    }

    /** Puts on the update that waited while something was on: the Updates page's button. */
    @Synchronized
    fun installWaiting() {
        val kept = (_state.value as? UpdateState.ReadyToInstall)?.takeIf { it.waits } ?: return
        val file = kept.file
        if (download?.isActive == true) return
        if (com.lumera.app.livetv.LiveRecordings.busy()) {
            // (it stays: said as an error, the update that had been fetched was forgotten)
            _state.value = kept.copy(why = RECORDING)
            return
        }
        _state.value = UpdateState.ReadyToInstall(file, ready = if (NeonOs.box) 0f else 1f)
        download = scope.launch {
            try {
                // (no room to keep this version is asked about once: the button pressed again goes on)
                com.lumera.app.os.OsVersions.beforeUpdate(context, anyway = kept.why != null && kept.why != RECORDING)?.let { why ->
                    _state.value = UpdateState.ReadyToInstall(file, waits = true, why = why)
                    return@launch
                }
                installApk(file)
            } catch (e: Exception) {
                runCatching { updateDir().deleteRecursively() }
                _state.value = UpdateState.Error("The update couldn't be installed: ${e.message}")
            }
        }
    }

    /** A film, a channel, a video, a game or another app is on the screen. */
    internal fun watching(): Boolean {
        val video = com.lumera.app.youtube.YtPlayback.state.value.let { it.video != null && !it.songMode }
        val service = com.lumera.app.overlay.NeonOverlayService
        return coversSomething(
            service.inFront, service.screenInFront, context.packageName,
            film = com.lumera.app.overlay.PlaybackSignal.current != null,
            channel = com.lumera.app.livetv.LiveOnScreen.players > 0,
            video = video
        )
    }

    /** A recording is under way: the update would end it halfway, so it waits, and says why. */
    private fun recording(): Boolean {
        if (!com.lumera.app.livetv.LiveRecordings.busy()) return false
        _state.value = UpdateState.Error(RECORDING)
        return true
    }

    fun resetState() {
        _state.value = UpdateState.Idle
    }

    /** Android put the update on, or it was turned down there: the next look starts over. */
    fun installEnded() {
        com.lumera.app.os.OsVersions.stayed()
        if (_state.value is UpdateState.ReadyToInstall) _state.value = UpdateState.Idle
    }

    private fun updateDir() = File(context.cacheDir, "updates")

    private fun fetchLatestRelease(): GitHubRelease? {
        // Neon Tokyo OS has its own channel: pre-releases tagged os-v..., which GitHub never
        // counts as "latest", so the Google TV app (which asks for latest) never sees them
        val url = if (NeonOs.box) "https://api.github.com/repos/${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}/releases?per_page=100"
        else "https://api.github.com/repos/${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}/releases/latest"
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            // Always checked again with its ETag: an unchanged answer is a 304, which is cheap and
            // does not count against GitHub's hourly limit
            .cacheControl(okhttp3.CacheControl.Builder().maxAge(0, java.util.concurrent.TimeUnit.SECONDS).build())
            .build()

        val body = okHttpClient.newCall(request).execute().use { response ->
            // (404: nothing published yet. Any other no is no answer, not "the newest version")
            if (response.code == 404) return null
            if (!response.isSuccessful) throw java.io.IOException("Couldn't look for updates (GitHub answered ${response.code}). Try again in a while.")
            response.body?.string() ?: return null
        }
        if (NeonOs.box) {
            return gson.fromJson(body, Array<GitHubRelease>::class.java).firstOrNull { it.tagName.startsWith(OS_TAG) }
        }
        // (never an OS version, should one ever stand as GitHub's latest: it is another app)
        return gson.fromJson(body, GitHubRelease::class.java)?.takeUnless { it.tagName.startsWith(OS_TAG) }
    }

    private fun downloadApk(apkUrl: String): File {
        // The APK goes straight to its file, never through the HTTP cache too
        val request = Request.Builder().url(apkUrl).cacheControl(okhttp3.CacheControl.Builder().noStore().build()).build()
        return okHttpClient.newCall(request).execute().use { downloadApk(it) }
    }

    private fun downloadApk(response: okhttp3.Response): File {
        if (!response.isSuccessful) throw Exception("HTTP ${response.code}")

        val updateDir = updateDir()
        updateDir.mkdirs()
        // (the file, Android's own copy of it and the app it makes: on a full box the download
        // filled the last of it and failed at the end with "write failed")
        val needs = (response.body?.contentLength() ?: 0L) * 3
        val room = updateDir.usableSpace
        if (needs > 0 && room in 1 until needs) throw Exception(com.lumera.app.os.osTv("the box needs ${(needs - room) / (1024 * 1024) + 1} MB more free room"))
        val apkFile = File(updateDir, "lumera-update.apk")

        val totalBytes = response.body?.contentLength() ?: -1L
        var downloadedBytes = 0L
        val digest = MessageDigest.getInstance("SHA-256")

        response.body?.byteStream()?.use { input ->
            apkFile.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                var bytesRead: Int
                var told = 0L
                while (input.read(buffer).also { bytesRead = it } != -1) {
                    output.write(buffer, 0, bytesRead)
                    digest.update(buffer, 0, bytesRead)
                    downloadedBytes += bytesRead
                    val now = System.nanoTime() / 1_000_000L
                    if (totalBytes > 0 && (now - told >= 100L || downloadedBytes == totalBytes)) {
                        told = now
                        _state.value = UpdateState.Downloading(
                            progress = downloadedBytes.toFloat() / totalBytes,
                            downloadedMb = downloadedBytes / (1024f * 1024f),
                            totalMb = totalBytes / (1024f * 1024f)
                        )
                    }
                }
            }
        }

        // Verify checksum if one was provided in the release notes
        val expectedHash = extractSha256FromBody(lastReleaseBody)
        if (expectedHash != null) {
            val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
            if (!actualHash.equals(expectedHash, ignoreCase = true)) {
                apkFile.delete()
                throw SecurityException("APK checksum mismatch — file may be tampered")
            }
        }

        return apkFile
    }

    /**
     * Installs through a PackageInstaller session, the way an app store does. Android 13 and later
     * mark an app handed to the system installer as a downloaded file as "restricted", and the TV
     * then refuses to switch its Accessibility service on; a session from the app itself is not.
     * The TV still asks the viewer to confirm. The old hand-over is kept for when a session fails.
     */
    private fun installApk(apkFile: File) {
        val installer = context.packageManager.packageInstaller
        // (a try that failed left its session behind, with the whole app in it)
        runCatching { installer.mySessions.filter { it.appPackageName == context.packageName }.forEach { runCatching { installer.abandonSession(it.sessionId) } } }
        var made = 0
        val viaSession = runCatching {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                .apply { setAppPackageName(context.packageName) }
            val id = installer.createSession(params)
            made = id
            installer.openSession(id).use { session ->
                apkFile.inputStream().use { input ->
                    session.openWrite("neon-tokyo.apk", 0, apkFile.length()).use { out ->
                        if (!NeonOs.box) input.copyTo(out) else {
                            // (its share said as it goes: the page said Android was asking for half a
                            // minute before it did, speed critic round 30)
                            val part = ByteArray(1 shl 18)
                            var done = 0L
                            var said = 0
                            while (true) {
                                val n = input.read(part)
                                if (n < 0) break
                                out.write(part, 0, n)
                                done += n
                                val now = (done * 50 / apkFile.length().coerceAtLeast(1L)).toInt()
                                if (now != said) { said = now; _state.value = UpdateState.ReadyToInstall(apkFile, ready = (now / 50f).coerceAtMost(0.98f)) }
                            }
                        }
                        session.fsync(out)
                    }
                }
                val done = PendingIntent.getBroadcast(
                    context, id,
                    Intent(context, UpdateInstallReceiver::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                )
                session.commit(done.intentSender)
                if (NeonOs.box) _state.value = UpdateState.ReadyToInstall(apkFile)
            }
        }.onFailure { if (made != 0) runCatching { installer.abandonSession(made) } }.isSuccess
        if (viaSession) {
            // (Android has its own copy now)
            apkFile.delete()
            return
        }

        if (NeonOs.box) _state.value = UpdateState.ReadyToInstall(apkFile)
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )

        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    companion object {
        private const val KEY_UPDATE_POPUP_ENABLED = "update_popup_enabled"

        /** Trusted domains for APK downloads. */
        private val ALLOWED_DOWNLOAD_HOSTS = setOf(
            "github.com",
            "objects.githubusercontent.com"
        )

        /** Validate that the download URL is from a trusted GitHub domain. */
        private fun isAllowedDownloadUrl(url: String): Boolean {
            val host = try {
                Uri.parse(url).host?.lowercase()
            } catch (_: Exception) {
                null
            } ?: return false
            return ALLOWED_DOWNLOAD_HOSTS.any { host == it || host.endsWith(".$it") }
        }

        /** Extract SHA-256 hash from release body. Expected format: `SHA-256: abcdef1234...` */
        private fun extractSha256FromBody(body: String?): String? {
            if (body == null) return null
            val regex = Regex("""SHA-256:\s*([a-fA-F0-9]{64})""")
            return regex.find(body)?.groupValues?.get(1)
        }

        /** Strip the SHA-256 line from the changelog shown to users. */
        private fun stripHashFromChangelog(body: String?): String {
            if (body == null) return "No changelog provided."
            return body.replace(Regex("""(?m)^SHA-256:\s*[a-fA-F0-9]{64}\s*$"""), "").trim()
                .ifEmpty { "No changelog provided." }
        }
    }
}

/**
 * Whether Android's install question would come up over something being watched or played: another
 * app or a game [front], or one of our own screens [screen] with its player up. A film left behind
 * Home isn't on the screen. With neither known (the accessibility service off) the players say.
 */
internal fun coversSomething(front: String?, screen: String?, own: String, film: Boolean, channel: Boolean, video: Boolean): Boolean = when {
    front != null && front != own -> true
    screen == null -> film || channel || video
    screen.endsWith("NeonHomeActivity") -> false
    screen.endsWith("YouTubeActivity") -> video
    screen.endsWith("ScreenShareActivity") -> true
    else -> film || channel
}
