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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    data class ReadyToInstall(val file: File) : UpdateState()
    data class Error(val message: String) : UpdateState()
}

// GitHub Releases API response (only fields we need)
/** Neon Tokyo OS releases: tag os-v<version>, APK neon-tokyo-os-<version>.apk. */
private const val OS_TAG = "os-v"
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

    /** Cached release body from the last checkForUpdate, used for checksum extraction. */
    @Volatile
    private var lastReleaseBody: String? = null

    suspend fun checkForUpdate() {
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
                    it.name.endsWith(".apk") && (if (NeonOs.active) it.name.startsWith(OS_ASSET) else !it.name.startsWith(OS_ASSET))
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
            }
        } catch (e: Exception) {
            _state.value = UpdateState.Error(e.message ?: "Failed to check for updates.")
        }
    }

    suspend fun downloadAndInstall(apkUrl: String) {
        if (!isAllowedDownloadUrl(apkUrl)) {
            _state.value = UpdateState.Error("Download URL is not from a trusted source.")
            return
        }
        _state.value = UpdateState.Downloading(0f)
        try {
            val apkFile = withContext(Dispatchers.IO) { downloadApk(apkUrl) }
            // Neon Tokyo OS: an update that would stop a box with the module from booting is refused
            withContext(Dispatchers.IO) { com.lumera.app.os.PrivappGuard.problem(context, apkFile) }?.let { why ->
                apkFile.delete()
                _state.value = UpdateState.Error(why)
                return
            }
            _state.value = UpdateState.ReadyToInstall(apkFile)
            installApk(apkFile)
        } catch (e: Exception) {
            _state.value = UpdateState.Error("Download failed: ${e.message}")
        }
    }

    fun resetState() {
        _state.value = UpdateState.Idle
    }

    private fun fetchLatestRelease(): GitHubRelease? {
        // Neon Tokyo OS has its own channel: pre-releases tagged os-v..., which GitHub never
        // counts as "latest", so the Google TV app (which asks for latest) never sees them
        val url = if (NeonOs.active) "https://api.github.com/repos/${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}/releases?per_page=30"
        else "https://api.github.com/repos/${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}/releases/latest"
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            // Always checked again with its ETag: an unchanged answer is a 304, which is cheap and
            // does not count against GitHub's hourly limit
            .cacheControl(okhttp3.CacheControl.Builder().maxAge(0, java.util.concurrent.TimeUnit.SECONDS).build())
            .build()

        val response = okHttpClient.newCall(request).execute()
        if (!response.isSuccessful) return null

        val body = response.body?.string() ?: return null
        if (NeonOs.active) {
            return gson.fromJson(body, Array<GitHubRelease>::class.java).firstOrNull { it.tagName.startsWith(OS_TAG) }
        }
        return gson.fromJson(body, GitHubRelease::class.java)
    }

    private fun downloadApk(apkUrl: String): File {
        // The APK goes straight to its file, never through the HTTP cache too
        val request = Request.Builder().url(apkUrl).cacheControl(okhttp3.CacheControl.Builder().noStore().build()).build()
        val response = okHttpClient.newCall(request).execute()

        if (!response.isSuccessful) throw Exception("HTTP ${response.code}")

        val updateDir = File(context.cacheDir, "updates")
        updateDir.mkdirs()
        val apkFile = File(updateDir, "lumera-update.apk")

        val totalBytes = response.body?.contentLength() ?: -1L
        var downloadedBytes = 0L
        val digest = MessageDigest.getInstance("SHA-256")

        response.body?.byteStream()?.use { input ->
            apkFile.outputStream().use { output ->
                val buffer = ByteArray(8192)
                var bytesRead: Int
                while (input.read(buffer).also { bytesRead = it } != -1) {
                    output.write(buffer, 0, bytesRead)
                    digest.update(buffer, 0, bytesRead)
                    downloadedBytes += bytesRead
                    if (totalBytes > 0) {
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
        val viaSession = runCatching {
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                .apply { setAppPackageName(context.packageName) }
            val id = installer.createSession(params)
            installer.openSession(id).use { session ->
                apkFile.inputStream().use { input ->
                    session.openWrite("neon-tokyo.apk", 0, apkFile.length()).use { out ->
                        input.copyTo(out)
                        session.fsync(out)
                    }
                }
                val done = PendingIntent.getBroadcast(
                    context, id,
                    Intent(context, UpdateInstallReceiver::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                )
                session.commit(done.intentSender)
            }
        }.isSuccess
        if (viaSession) return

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
