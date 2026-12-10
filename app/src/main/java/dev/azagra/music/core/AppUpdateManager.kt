package dev.azagra.music.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import androidx.core.content.edit
import androidx.core.net.toUri
import com.google.gson.JsonParser
import dev.azagra.music.BuildConfig
import dev.azagra.music.providers.SharedHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
)

data class GitHubReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseTitle: String,
    val changelogLines: List<String>,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val apkFileName: String?,
    val apkSizeBytes: Long,
)

sealed interface UpdateDownloadState {
    data object Idle : UpdateDownloadState
    data class Downloading(val percent: Int, val downloadedBytes: Long, val totalBytes: Long) : UpdateDownloadState
    data class ReadyToInstall(val apkFile: File) : UpdateDownloadState
    data class PermissionNeeded(val apkFile: File) : UpdateDownloadState
    data class Error(val message: String) : UpdateDownloadState
}

/**
 * Checks GitHub Releases (`azagramac/music-app-android`) for newer versions, parses release notes,
 * and downloads + hands off the APK to Android's package installer ONLY when the user explicitly
 * accepts.
 */
object AppUpdateManager {
    private const val TAG = "AppUpdateManager"
    const val RELEASES_API_URL = "https://api.github.com/repos/azagramac/music-app-android/releases/latest"
    const val RELEASES_PAGE_URL = "https://github.com/azagramac/music-app-android/releases"
    private const val PREFS_NAME = "music_app_updates"
    private const val KEY_LAST_CHECK_MS = "last_check_ms"
    private const val KEY_SKIPPED_TAG = "skipped_tag"
    private const val AUTO_CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L // 12 hours

    /**
     * Checks GitHub Releases for a newer version than [BuildConfig.VERSION_NAME].
     * Returns `null` when up to date, offline, throttled, or skipped by the user.
     */
    suspend fun checkForUpdate(
        context: Context,
        force: Boolean = false,
    ): GitHubReleaseInfo? = withContext(Dispatchers.IO) {
        if (!BuildConfig.HAS_IN_APP_UPDATER) return@withContext null
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!force) {
            val lastCheck = prefs.getLong(KEY_LAST_CHECK_MS, 0L)
            if (now - lastCheck < AUTO_CHECK_INTERVAL_MS) return@withContext null
        }

        val request = Request.Builder()
            .url(RELEASES_API_URL)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "MusicApp-Android/${BuildConfig.VERSION_NAME}")
            .get()
            .build()

        val release = runCatching {
            SharedHttpClient.client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body.string()
                parseReleaseJson(body, BuildConfig.FLAVOR)
            }
        }.onFailure {
            Log.d(TAG, "GitHub release check failed: ${it.message}")
        }.getOrNull() ?: return@withContext null

        prefs.edit { putLong(KEY_LAST_CHECK_MS, now) }

        if (!isNewerVersion(release.versionName, BuildConfig.VERSION_NAME)) {
            return@withContext null
        }
        if (!force && prefs.getString(KEY_SKIPPED_TAG, null) == release.tagName) {
            return@withContext null
        }
        release
    }

    fun skipVersion(context: Context, tagName: String) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit { putString(KEY_SKIPPED_TAG, tagName) }
    }

    /**
     * Downloads the release APK into `cacheDir/updates/` while streaming progress updates.
     */
    suspend fun downloadApk(
        context: Context,
        release: GitHubReleaseInfo,
        onState: (UpdateDownloadState) -> Unit,
    ): File? = withContext(Dispatchers.IO) {
        val url = release.apkDownloadUrl ?: run {
            onState(UpdateDownloadState.Error("No APK asset found in release"))
            return@withContext null
        }
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Clean previous APKs
        updatesDir.listFiles()?.forEach { old -> runCatching { old.delete() } }

        val safeName = (release.apkFileName ?: "Music-${release.versionName}.apk")
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
        val outFile = File(updatesDir, safeName)

        onState(UpdateDownloadState.Downloading(0, 0L, release.apkSizeBytes))

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "MusicApp-Android/${BuildConfig.VERSION_NAME}")
            .get()
            .build()

        return@withContext runCatching {
            SharedHttpClient.client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("HTTP ${response.code}")
                }
                val body = response.body
                val totalBytes = body.contentLength().takeIf { it > 0L } ?: release.apkSizeBytes
                var downloaded = 0L
                var lastReportedPct = -1

                body.byteStream().use { input ->
                    FileOutputStream(outFile).use { output ->
                        val buffer = ByteArray(16_384)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val pct = if (totalBytes > 0L) {
                                ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            } else {
                                0
                            }
                            if (pct != lastReportedPct) {
                                lastReportedPct = pct
                                onState(UpdateDownloadState.Downloading(pct, downloaded, totalBytes))
                            }
                        }
                    }
                }
            }
            onState(UpdateDownloadState.ReadyToInstall(outFile))
            outFile
        }.onFailure { err ->
            runCatching { outFile.delete() }
            Log.w(TAG, "APK download failed: ${err.message}")
            onState(UpdateDownloadState.Error(err.message ?: "Download failed"))
        }.getOrNull()
    }

    /**
     * Triggers Android's system package installer confirmation dialog for [apkFile].
     * If "Install unknown apps" is not yet granted for this app, opens the system toggle screen
     * and returns `false` so the user can tap Install again after enabling it.
     */
    fun launchApkInstaller(context: Context, apkFile: File): Boolean {
        if (!apkFile.exists()) return false
        if (!context.packageManager.canRequestPackageInstalls()) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                "package:${context.packageName}".toUri(),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(settingsIntent)
            return false
        }
        val contentUri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
        return true
    }

    /**
     * Pure parser for GitHub `/releases/latest` JSON payload (unit-testable).
     */
    fun parseReleaseJson(json: String, flavor: String = "full"): GitHubReleaseInfo? {
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull() ?: return null
        if (root.get("draft")?.asBoolean == true || root.get("prerelease")?.asBoolean == true) {
            return null
        }
        val tagName = root.get("tag_name")?.asString?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val versionName = tagName.removePrefix("v").removePrefix("V")
        val releaseTitle = root.get("name")?.asString?.trim()?.takeIf { it.isNotBlank() } ?: tagName
        val body = root.get("body")?.asString.orEmpty()
        val htmlUrl = root.get("html_url")?.asString?.takeIf { it.isNotBlank() } ?: RELEASES_PAGE_URL

        val assets = ArrayList<ReleaseAsset>()
        root.getAsJsonArray("assets")?.forEach { el ->
            val obj = el.asJsonObject
            val name = obj.get("name")?.asString ?: return@forEach
            val dlUrl = obj.get("browser_download_url")?.asString ?: return@forEach
            val size = obj.get("size")?.asLong ?: 0L
            assets.add(ReleaseAsset(name = name, downloadUrl = dlUrl, sizeBytes = size))
        }
        val selectedApk = selectApkAsset(assets, flavor)

        return GitHubReleaseInfo(
            tagName = tagName,
            versionName = versionName,
            releaseTitle = releaseTitle,
            changelogLines = parseReleaseChangelog(body),
            htmlUrl = htmlUrl,
            apkDownloadUrl = selectedApk?.downloadUrl,
            apkFileName = selectedApk?.name,
            apkSizeBytes = selectedApk?.sizeBytes ?: 0L,
        )
    }

    /**
     * Selects the matching `.apk` asset for [flavor] (`full` or `foss`), falling back to the first `.apk`.
     */
    fun selectApkAsset(assets: List<ReleaseAsset>, flavor: String): ReleaseAsset? {
        val apks = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
        if (apks.isEmpty()) return null
        val flavorLower = flavor.lowercase()
        if (flavorLower == "foss" || flavorLower == "fdroid") {
            return apks.firstOrNull {
                val n = it.name.lowercase()
                n.contains("fdroid") || n.contains("foss")
            } ?: apks.first()
        }
        return apks.firstOrNull { it.name.lowercase().contains(flavorLower) }
            ?: apks.firstOrNull {
                val n = it.name.lowercase()
                !n.contains("foss") && !n.contains("fdroid")
            }
            ?: apks.first()
    }

    /**
     * Extracts clean human-readable improvement items from a GitHub release markdown body.
     */
    fun parseReleaseChangelog(body: String): List<String> {
        if (body.isBlank()) return emptyList()
        return body.lines()
            .map { it.trim() }
            .filter { line ->
                line.isNotBlank() &&
                    !line.startsWith("#") &&
                    !line.startsWith("```") &&
                    !line.startsWith("---")
            }
            .map { line ->
                line.removePrefix("- ")
                    .removePrefix("* ")
                    .removePrefix("• ")
                    .replace("**", "")
                    .trim()
            }
            .filter { it.isNotBlank() }
            .take(16)
    }

    /**
     * Semantic version comparison: returns `true` iff [remoteVersion] is strictly newer than [currentVersion].
     */
    fun isNewerVersion(remoteVersion: String, currentVersion: String): Boolean {
        val remoteParts = parseVersionParts(remoteVersion)
        val currentParts = parseVersionParts(currentVersion)
        if (remoteParts.isEmpty() || currentParts.isEmpty()) return false
        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }

    private fun parseVersionParts(version: String): List<Int> {
        val core = version.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
        return core.split('.').mapNotNull { it.toIntOrNull() }
    }
}
