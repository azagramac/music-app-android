package dev.azagra.music.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import androidx.core.content.edit
import androidx.core.net.toUri
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.azagra.music.BuildConfig
import dev.azagra.music.providers.SharedHttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

@Immutable
data class OtaVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preReleaseKind: String? = null,
    val preReleaseNumber: Int? = null,
    val raw: String,
) : Comparable<OtaVersion> {

    val isPreRelease: Boolean get() = preReleaseKind != null

    val displayTag: String
        get() = if (raw.startsWith("v", ignoreCase = true)) "v${raw.drop(1)}" else "v$raw"

    /**
     * Protects against `INSTALL_FAILED_VERSION_DOWNGRADE` when switching from a pre-release
     * (`v2.4.1-testing.5`, versionCode 28) to an older stable (`v2.4.0`, versionCode 27),
     * while allowing graduation to `v2.4.1` stable (versionCode 28) or newer.
     */
    fun hasAtLeastBaseOf(other: OtaVersion): Boolean {
        if (major != other.major) return major > other.major
        if (minor != other.minor) return minor > other.minor
        return patch >= other.patch
    }

    override fun compareTo(other: OtaVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)
        if (isPreRelease != other.isPreRelease) return if (isPreRelease) -1 else 1
        if (!isPreRelease) return 0
        val kindCmp = preReleaseRank(preReleaseKind).compareTo(preReleaseRank(other.preReleaseKind))
        val numCmp = (preReleaseNumber ?: 0).compareTo(other.preReleaseNumber ?: 0)
        // Within the same channel or when build numbers increase across CI runs, compare rank then number;
        // for CI testing/develop tags, run number increases monotonically so number takes precedence when both are CI tags.
        val bothCi = isCiChannel(preReleaseKind) && isCiChannel(other.preReleaseKind)
        if (bothCi && numCmp != 0) return numCmp
        if (kindCmp != 0) return kindCmp
        return numCmp
    }

    companion object {
        private val SEMVER_REGEX = Regex(
            """^[vV]?(\d+)\.(\d+)\.(\d+)(?:-(develop|testing|beta|alpha|rc)(?:[.-]?(\d+))?)?(?:\+.*)?$""",
            RegexOption.IGNORE_CASE,
        )

        private fun isCiChannel(kind: String?): Boolean =
            kind.equals("testing", ignoreCase = true) || kind.equals("develop", ignoreCase = true)

        private fun preReleaseRank(kind: String?): Int = when (kind?.lowercase(Locale.ROOT)) {
            "alpha" -> 1
            "beta" -> 2
            "rc" -> 3
            "testing" -> 4
            "develop" -> 5
            else -> 0
        }

        fun parse(raw: String): OtaVersion? {
            val trimmed = raw.trim()
            val match = SEMVER_REGEX.matchEntire(trimmed) ?: return null
            val major = match.groupValues[1].toIntOrNull() ?: return null
            val minor = match.groupValues[2].toIntOrNull() ?: return null
            val patch = match.groupValues[3].toIntOrNull() ?: return null
            val kind = match.groupValues[4].takeIf { it.isNotBlank() }?.lowercase(Locale.ROOT)
            val num = match.groupValues[5].takeIf { it.isNotBlank() }?.toIntOrNull()
            return OtaVersion(
                major = major,
                minor = minor,
                patch = patch,
                preReleaseKind = kind,
                preReleaseNumber = num,
                raw = trimmed.removePrefix("v").removePrefix("V"),
            )
        }
    }
}

@Immutable
data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
)

@Immutable
data class GitHubReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseTitle: String,
    val changelogLines: List<String>,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val apkFileName: String?,
    val apkSizeBytes: Long,
    val sha256DownloadUrl: String? = null,
    val isPrerelease: Boolean = false,
    val version: OtaVersion? = OtaVersion.parse(tagName),
    val stableSwitchOption: GitHubReleaseInfo? = null,
)

/**
 * Flat state persisted in `filesDir/.version` with NAND write-avoidance:
 * skips disk writes when only `checked_at_ms` changes.
 */
data class OtaVersionFileState(
    val installedVersion: String,
    val checkedAtMs: Long,
    val updateAvailable: Boolean,
    val remoteVersion: String,
    val dismissed: Boolean,
    val dismissedAtMs: Long,
) {
    fun serialize(): String = buildString {
        append("installed_version=").append(installedVersion).append('\n')
        append("checked_at_ms=").append(checkedAtMs).append('\n')
        append("update_available=").append(updateAvailable).append('\n')
        append("remote_version=").append(remoteVersion).append('\n')
        append("dismissed=").append(dismissed).append('\n')
        append("dismissed_at_ms=").append(dismissedAtMs).append('\n')
    }

    companion object {
        const val DISMISS_DURATION_MS = 48L * 60L * 60L * 1000L

        fun parse(text: String): OtaVersionFileState? {
            val map = HashMap<String, String>()
            text.lineSequence().forEach { line ->
                val idx = line.indexOf('=')
                if (idx > 0) {
                    map[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
                }
            }
            val installed = map["installed_version"] ?: return null
            return OtaVersionFileState(
                installedVersion = installed,
                checkedAtMs = map["checked_at_ms"]?.toLongOrNull() ?: 0L,
                updateAvailable = map["update_available"].equals("true", ignoreCase = true),
                remoteVersion = map["remote_version"].orEmpty(),
                dismissed = map["dismissed"].equals("true", ignoreCase = true),
                dismissedAtMs = map["dismissed_at_ms"]?.toLongOrNull() ?: 0L,
            )
        }

        fun shouldShowDialog(
            existing: OtaVersionFileState?,
            installedVersion: String,
            remoteVersion: String,
            nowMs: Long,
            dismissDurationMs: Long = DISMISS_DURATION_MS,
        ): Boolean {
            if (existing == null) return true
            if (existing.installedVersion != installedVersion) return true
            if (!existing.dismissed) return true
            if (existing.remoteVersion != remoteVersion) return true
            val elapsed = nowMs - existing.dismissedAtMs
            return elapsed < 0L || elapsed >= dismissDurationMs
        }

        fun hasSignificantChange(
            previous: OtaVersionFileState?,
            next: OtaVersionFileState,
        ): Boolean {
            if (previous == null) return true
            return previous.installedVersion != next.installedVersion ||
                previous.updateAvailable != next.updateAvailable ||
                previous.remoteVersion != next.remoteVersion ||
                previous.dismissed != next.dismissed
        }
    }
}

/** Pure channel-aware selector for Stable vs Pre-release OTA updates with anti-downgrade guard. */
object OtaReleaseSelector {

    fun select(
        installed: OtaVersion,
        releases: List<GitHubReleaseInfo>,
    ): GitHubReleaseInfo? {
        val valid = releases.filter { !it.apkDownloadUrl.isNullOrBlank() && it.version != null }
        if (valid.isEmpty()) return null

        val latestStable = valid
            .filter { !it.isPrerelease && it.version?.isPreRelease == false }
            .maxByOrNull { it.version!! }

        if (!installed.isPreRelease) {
            val candidate = latestStable ?: return null
            val candidateVer = candidate.version ?: return null
            return if (candidateVer > installed && candidateVer.hasAtLeastBaseOf(installed)) {
                candidate.copy(stableSwitchOption = null)
            } else {
                null
            }
        }

        // Pre-release channel: offer newer pre-release + optional non-downgrade switch to Stable
        val nextPreRelease = valid
            .filter { it.isPrerelease || it.version?.isPreRelease == true }
            .filter {
                val v = it.version ?: return@filter false
                v > installed && v.hasAtLeastBaseOf(installed)
            }
            .maxByOrNull { it.version!! }

        val nonDowngradeStable = latestStable?.takeIf {
            val v = it.version ?: return@takeIf false
            v.hasAtLeastBaseOf(installed)
        }

        return when {
            nextPreRelease != null -> nextPreRelease.copy(
                stableSwitchOption = nonDowngradeStable?.copy(stableSwitchOption = null),
            )
            nonDowngradeStable != null && nonDowngradeStable.version!! > installed ->
                nonDowngradeStable.copy(stableSwitchOption = null)
            else -> null
        }
    }
}

sealed interface ManualOtaCheckOutcome {
    data class UpdateAvailable(val release: GitHubReleaseInfo) : ManualOtaCheckOutcome
    data object UpToDate : ManualOtaCheckOutcome
    data class Error(val message: String) : ManualOtaCheckOutcome
    data object Disabled : ManualOtaCheckOutcome
}

enum class ManualOtaStatus {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    ERROR,
}

sealed interface OtaInstallResult {
    data object Launched : OtaInstallResult
    data object PermissionRequired : OtaInstallResult
    data class Failed(val reason: String) : OtaInstallResult
}

sealed interface UpdateDownloadState {
    data object Idle : UpdateDownloadState
    data class Downloading(val percent: Int, val downloadedBytes: Long, val totalBytes: Long) : UpdateDownloadState
    data object Verifying : UpdateDownloadState
    data class ReadyToInstall(val apkFile: File) : UpdateDownloadState
    data class PermissionNeeded(val apkFile: File) : UpdateDownloadState
    data class Error(val message: String) : UpdateDownloadState
}

/**
 * Channel-aware GitHub Releases OTA updater (`azagramac/music-app-android`):
 * - Supports both Stable and Pre-release (`-develop`, `-testing`, `-beta`, `-rc`) channels
 *   plus non-downgrade graduation/switching to Stable.
 * - Strictly disabled in the `foss` (F-Droid) flavor via [BuildConfig.HAS_IN_APP_UPDATER].
 * - NAND-friendly `.version` state file with 48 h snooze and per-session guard.
 * - Atomic `.tmp` download with streaming SHA-256 verification against `.apk.sha256` release assets
 *   and automatic residual APK cleanup.
 */
object AppUpdateManager {
    private const val TAG = "AppUpdateManager"
    const val RELEASES_API_URL = "https://api.github.com/repos/azagramac/music-app-android/releases/latest"
    const val RELEASES_LIST_API_URL = "https://api.github.com/repos/azagramac/music-app-android/releases?per_page=15"
    const val RELEASES_PAGE_URL = "https://github.com/azagramac/music-app-android/releases"

    private const val PREFS_NAME = "music_app_updates"
    private const val KEY_SKIPPED_TAG = "skipped_tag"
    private const val VERSION_STATE_FILENAME = ".version"
    private const val UPDATES_DIR_NAME = "updates"
    private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    private const val AUTO_CHECK_DELAY_MS = 4_000L
    private const val DOWNLOAD_BUFFER_BYTES = 65_536
    private const val PROGRESS_EMIT_STEP_BYTES = 65_536L

    private val checkedThisSession = AtomicBoolean(false)

    /**
     * Deletes leftover `.apk` and `.tmp` files from `cacheDir/updates/` to reclaim storage.
     */
    suspend fun cleanupResidualApks(context: Context): Unit = withContext(Dispatchers.IO) {
        runSafeUnit(TAG, "cleanupResidualApks") {
            val dir = File(context.applicationContext.cacheDir, UPDATES_DIR_NAME)
            if (dir.exists()) {
                dir.listFiles()?.forEach { file ->
                    runSafeUnit(TAG, "deleteResidualApk") { file.delete() }
                }
            }
        }
    }

    /**
     * Automatic or forced OTA check returning the selected [GitHubReleaseInfo] if an update should be shown.
     */
    suspend fun checkForUpdate(
        context: Context,
        force: Boolean = false,
    ): GitHubReleaseInfo? = withContext(Dispatchers.IO) {
        if (!BuildConfig.HAS_IN_APP_UPDATER) return@withContext null
        val appContext = context.applicationContext

        if (!force) {
            if (!checkedThisSession.compareAndSet(false, true)) return@withContext null
            cleanupResidualApks(appContext)
            delay(AUTO_CHECK_DELAY_MS)
        }

        when (val outcome = performCheckInternal(appContext, isManual = force)) {
            is ManualOtaCheckOutcome.UpdateAvailable -> outcome.release
            else -> null
        }
    }

    /**
     * Explicit manual check triggered from About or Settings (`force = true`),
     * returning rich status ([ManualOtaCheckOutcome.UpdateAvailable], [ManualOtaCheckOutcome.UpToDate], or [ManualOtaCheckOutcome.Error]).
     */
    suspend fun checkNow(context: Context): ManualOtaCheckOutcome = withContext(Dispatchers.IO) {
        if (!BuildConfig.HAS_IN_APP_UPDATER) return@withContext ManualOtaCheckOutcome.Disabled
        checkedThisSession.set(true)
        performCheckInternal(context.applicationContext, isManual = true)
    }

    private fun performCheckInternal(
        appContext: Context,
        isManual: Boolean,
    ): ManualOtaCheckOutcome {
        val installedRaw = BuildConfig.VERSION_NAME
        val installedVersion = OtaVersion.parse(installedRaw)
        val includePreReleases = installedVersion?.isPreRelease == true
        val now = System.currentTimeMillis()
        val prevState = readVersionState(appContext)

        val releases = fetchReleases(includePreReleases, BuildConfig.FLAVOR)
            ?: return ManualOtaCheckOutcome.Error("GitHub API unreachable")

        val selected: GitHubReleaseInfo? = if (installedVersion != null) {
            OtaReleaseSelector.select(installedVersion, releases)
        } else {
            releases.firstOrNull { !it.isPrerelease && isNewerVersion(it.versionName, installedRaw) }
        }

        if (selected == null) {
            val nextState = OtaVersionFileState(
                installedVersion = installedRaw,
                checkedAtMs = now,
                updateAvailable = false,
                remoteVersion = "",
                dismissed = false,
                dismissedAtMs = 0L,
            )
            writeVersionStateIfChanged(appContext, prevState, nextState)
            return ManualOtaCheckOutcome.UpToDate
        }

        val remoteVerKey = selected.version?.raw ?: selected.versionName
        val sameDismissed = prevState != null &&
            prevState.installedVersion == installedRaw &&
            prevState.remoteVersion == remoteVerKey &&
            prevState.dismissed

        val nextState = OtaVersionFileState(
            installedVersion = installedRaw,
            checkedAtMs = now,
            updateAvailable = true,
            remoteVersion = remoteVerKey,
            dismissed = if (isManual) false else sameDismissed,
            dismissedAtMs = if (!isManual && sameDismissed) prevState.dismissedAtMs else 0L,
        )
        writeVersionStateIfChanged(appContext, prevState, nextState)

        if (!isManual) {
            val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (prefs.getString(KEY_SKIPPED_TAG, null) == selected.tagName) {
                return ManualOtaCheckOutcome.UpToDate
            }
            if (!OtaVersionFileState.shouldShowDialog(
                    existing = prevState,
                    installedVersion = installedRaw,
                    remoteVersion = remoteVerKey,
                    nowMs = now,
                )
            ) {
                return ManualOtaCheckOutcome.UpToDate
            }
        }

        return ManualOtaCheckOutcome.UpdateAvailable(selected)
    }

    /**
     * Snoozes automatic update prompts for [tagName] for 48 hours ("Later").
     */
    fun dismissUpdate(context: Context, release: GitHubReleaseInfo) {
        val appContext = context.applicationContext
        val now = System.currentTimeMillis()
        val prev = readVersionState(appContext)
        val remoteVerKey = release.version?.raw ?: release.versionName
        val next = OtaVersionFileState(
            installedVersion = BuildConfig.VERSION_NAME,
            checkedAtMs = prev?.checkedAtMs ?: now,
            updateAvailable = true,
            remoteVersion = remoteVerKey,
            dismissed = true,
            dismissedAtMs = now,
        )
        writeVersionStateIfChanged(appContext, prev, next)
    }

    /**
     * Permanently skips automatic notifications for [tagName] until a newer tag is released
     * or the user runs a manual update check.
     */
    fun skipVersion(context: Context, tagName: String) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit { putString(KEY_SKIPPED_TAG, tagName) }
    }

    /**
     * Atomically downloads the release APK into `cacheDir/updates/$safeName.tmp`,
     * verifies byte count and optional `.apk.sha256` digest while streaming,
     * and renames to `$safeName`.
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
        val appContext = context.applicationContext
        val updatesDir = File(appContext.cacheDir, UPDATES_DIR_NAME).apply { mkdirs() }
        updatesDir.listFiles()?.forEach { old ->
            runSafeUnit(TAG, "deleteOldApk") { old.delete() }
        }

        val safeName = (release.apkFileName ?: "Music-${release.versionName}.apk")
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
        val tmpFile = File(updatesDir, "$safeName.tmp")
        val finalFile = File(updatesDir, safeName)

        onState(UpdateDownloadState.Downloading(0, 0L, release.apkSizeBytes))

        val expectedSha256 = release.sha256DownloadUrl?.let { fetchExpectedSha256(it) }

        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/octet-stream")
            .header("User-Agent", "MusicApp-Android/${BuildConfig.VERSION_NAME}")
            .get()
            .build()

        try {
            val digest = if (expectedSha256 != null) MessageDigest.getInstance("SHA-256") else null

            SharedHttpClient.client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("HTTP ${response.code}")
                }
                val body = response.body
                val contentLen = body.contentLength()
                val totalBytes = when {
                    contentLen > 0L -> contentLen
                    release.apkSizeBytes > 0L -> release.apkSizeBytes
                    else -> 0L
                }
                var downloaded = 0L
                var lastReportedBytes = -PROGRESS_EMIT_STEP_BYTES
                var lastReportedPct = -1

                body.byteStream().use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            digest?.update(buffer, 0, read)
                            downloaded += read

                            val pct = if (totalBytes > 0L) {
                                ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            } else {
                                0
                            }
                            if (pct != lastReportedPct || downloaded - lastReportedBytes >= PROGRESS_EMIT_STEP_BYTES) {
                                lastReportedPct = pct
                                lastReportedBytes = downloaded
                                onState(UpdateDownloadState.Downloading(pct, downloaded, totalBytes))
                            }
                        }
                        output.flush()
                        runSafeUnit(TAG, "fsyncApk") { output.fd.sync() }
                    }
                }

                if (downloaded <= 0L || (contentLen > 0L && downloaded != contentLen)) {
                    throw IllegalStateException("Incomplete APK download ($downloaded / $contentLen bytes)")
                }
            }

            if (digest != null && expectedSha256 != null) {
                onState(UpdateDownloadState.Verifying)
                val actualSha256 = digest.digest().joinToString("") { "%02x".format(it) }
                if (!verifySha256Match(expectedSha256, actualSha256)) {
                    throw SecurityException("SHA-256 checksum mismatch")
                }
            }

            if (finalFile.exists()) finalFile.delete()
            if (!tmpFile.renameTo(finalFile)) {
                tmpFile.copyTo(finalFile, overwrite = true)
                tmpFile.delete()
            }

            onState(UpdateDownloadState.ReadyToInstall(finalFile))
            finalFile
        } catch (ce: CancellationException) {
            runSafeUnit(TAG, "deleteCancelledTmpApk") { tmpFile.delete() }
            throw ce
        } catch (err: Exception) {
            runSafeUnit(TAG, "deleteFailedTmpApk") { tmpFile.delete() }
            runSafeUnit(TAG, "deleteFailedFinalApk") { finalFile.delete() }
            Log.w(TAG, "APK download failed: ${err.message}")
            onState(UpdateDownloadState.Error(err.message ?: "Download failed"))
            null
        }
    }

    /**
     * Launches Android's system package installer for [apkFile] with unknown-sources check
     * and safe Settings fallback.
     */
    fun launchInstaller(context: Context, apkFile: File): OtaInstallResult {
        if (!apkFile.exists()) {
            return OtaInstallResult.Failed("APK file missing")
        }
        val pm = context.packageManager
        if (!pm.canRequestPackageInstalls()) {
            val pkgUri = "package:${context.packageName}".toUri()
            val opened = runCatching {
                val unknownSources = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, pkgUri)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (unknownSources.resolveActivity(pm) != null) {
                    context.startActivity(unknownSources)
                    true
                } else {
                    false
                }
            }.getOrDefault(false)

            if (!opened) {
                runSafeUnit(TAG, "openAppDetailsFallback") {
                    val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(details)
                }
            }
            return OtaInstallResult.PermissionRequired
        }

        return runCatching {
            val contentUri: Uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile,
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, APK_MIME_TYPE)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
            OtaInstallResult.Launched
        }.getOrElse { err ->
            Log.w(TAG, "Package installer launch failed: ${err.message}")
            OtaInstallResult.Failed(err.message ?: err.javaClass.simpleName)
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File): Boolean =
        launchInstaller(context, apkFile) is OtaInstallResult.Launched

    private fun fetchReleases(includePreReleases: Boolean, flavor: String): List<GitHubReleaseInfo>? {
        val url = if (includePreReleases) RELEASES_LIST_API_URL else RELEASES_API_URL
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "MusicApp-Android/${BuildConfig.VERSION_NAME}")
            .get()
            .build()

        return runCatching {
            SharedHttpClient.client.newCall(request).execute().use { response ->
                if (response.code == 404) return@use emptyList()
                if (!response.isSuccessful) return@use null
                val body = response.body.string()
                if (includePreReleases) {
                    parseReleasesListJson(body, flavor)
                } else {
                    listOfNotNull(parseReleaseJson(body, flavor, allowPrerelease = false))
                }
            }
        }.onFailure {
            Log.d(TAG, "GitHub release check failed: ${it.message}")
        }.getOrNull()
    }

    private fun fetchExpectedSha256(sha256Url: String): String? {
        val request = Request.Builder()
            .url(sha256Url)
            .header("User-Agent", "MusicApp-Android/${BuildConfig.VERSION_NAME}")
            .get()
            .build()
        return runCatching {
            SharedHttpClient.client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                parseSha256Text(response.body.string())
            }
        }.getOrNull()
    }

    fun parseSha256Text(content: String): String? {
        val token = content.trim()
            .lineSequence()
            .firstOrNull { it.isNotBlank() }
            ?.trim()
            ?.split(Regex("\\s+"))
            ?.firstOrNull()
            ?.lowercase(Locale.ROOT)
            ?: return null
        return token.takeIf { it.length == 64 && it.all { ch -> ch in '0'..'9' || ch in 'a'..'f' } }
    }

    fun verifySha256Match(expectedHex: String, actualHex: String): Boolean {
        val cleanExpected = parseSha256Text(expectedHex) ?: return false
        val cleanActual = parseSha256Text(actualHex) ?: return false
        return MessageDigest.isEqual(
            cleanExpected.toByteArray(Charsets.US_ASCII),
            cleanActual.toByteArray(Charsets.US_ASCII),
        )
    }

    /**
     * Pure parser for a single GitHub release JSON object (unit-testable).
     */
    fun parseReleaseJson(
        json: String,
        flavor: String = "full",
        allowPrerelease: Boolean = false,
    ): GitHubReleaseInfo? {
        val element = runCatching { JsonParser.parseString(json) }.getOrNull() ?: return null
        if (!element.isJsonObject) return null
        return parseReleaseObject(element.asJsonObject, flavor, allowPrerelease)
    }

    /**
     * Pure parser for GitHub `/releases` JSON array including pre-releases (unit-testable).
     */
    fun parseReleasesListJson(
        json: String,
        flavor: String = "full",
    ): List<GitHubReleaseInfo> {
        val element = runCatching { JsonParser.parseString(json) }.getOrNull() ?: return emptyList()
        if (!element.isJsonArray) return emptyList()
        return buildList {
            for (item: JsonElement in element.asJsonArray) {
                if (item.isJsonObject) {
                    parseReleaseObject(item.asJsonObject, flavor, allowPrerelease = true)?.let(::add)
                }
            }
        }
    }

    private fun parseReleaseObject(
        root: JsonObject,
        flavor: String,
        allowPrerelease: Boolean,
    ): GitHubReleaseInfo? {
        if (root.get("draft")?.takeIf { !it.isJsonNull }?.asBoolean == true) return null
        val tagName = root.get("tag_name")?.takeIf { !it.isJsonNull }?.asString?.trim()
            ?.takeIf { it.isNotBlank() } ?: return null
        val parsedVersion = OtaVersion.parse(tagName)
        val isPre = (root.get("prerelease")?.takeIf { !it.isJsonNull }?.asBoolean == true) ||
            (parsedVersion?.isPreRelease == true)
        if (isPre && !allowPrerelease) return null

        val versionName = tagName.removePrefix("v").removePrefix("V")
        val releaseTitle = root.get("name")?.takeIf { !it.isJsonNull }?.asString?.trim()
            ?.takeIf { it.isNotBlank() } ?: tagName
        val body = root.get("body")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        val htmlUrl = root.get("html_url")?.takeIf { !it.isJsonNull }?.asString
            ?.takeIf { it.isNotBlank() } ?: RELEASES_PAGE_URL

        val assets = ArrayList<ReleaseAsset>()
        root.getAsJsonArray("assets")?.forEach { el ->
            if (!el.isJsonObject) return@forEach
            val obj = el.asJsonObject
            val name = obj.get("name")?.takeIf { !it.isJsonNull }?.asString ?: return@forEach
            val dlUrl = obj.get("browser_download_url")?.takeIf { !it.isJsonNull }?.asString ?: return@forEach
            val size = obj.get("size")?.takeIf { !it.isJsonNull }?.asLong ?: 0L
            assets.add(ReleaseAsset(name = name, downloadUrl = dlUrl, sizeBytes = size))
        }
        val selectedApk = selectApkAsset(assets, flavor)
        val selectedSha256 = selectSha256Asset(assets, selectedApk?.name)

        return GitHubReleaseInfo(
            tagName = tagName,
            versionName = versionName,
            releaseTitle = releaseTitle,
            changelogLines = parseReleaseChangelog(body),
            htmlUrl = htmlUrl,
            apkDownloadUrl = selectedApk?.downloadUrl,
            apkFileName = selectedApk?.name,
            apkSizeBytes = selectedApk?.sizeBytes ?: 0L,
            sha256DownloadUrl = selectedSha256?.downloadUrl,
            isPrerelease = isPre,
            version = parsedVersion,
        )
    }

    /**
     * Selects the matching `.apk` asset for [flavor] (`full` or `foss`), ignoring `.apk.sha256` and `debug` APKs.
     */
    fun selectApkAsset(assets: List<ReleaseAsset>, flavor: String): ReleaseAsset? {
        val apks = assets.filter {
            it.name.endsWith(".apk", ignoreCase = true) &&
                !it.name.contains("debug", ignoreCase = true)
        }.ifEmpty {
            assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
        }
        if (apks.isEmpty()) return null
        val flavorLower = flavor.lowercase(Locale.ROOT)
        if (flavorLower == "foss" || flavorLower == "fdroid") {
            return apks.firstOrNull {
                val n = it.name.lowercase(Locale.ROOT)
                n.contains("fdroid") || n.contains("foss")
            } ?: apks.first()
        }
        return apks.firstOrNull { it.name.lowercase(Locale.ROOT).contains(flavorLower) }
            ?: apks.firstOrNull {
                val n = it.name.lowercase(Locale.ROOT)
                !n.contains("foss") && !n.contains("fdroid")
            }
            ?: apks.first()
    }

    /**
     * Finds the companion `<apkFileName>.sha256` checksum asset published by CI.
     */
    fun selectSha256Asset(assets: List<ReleaseAsset>, apkFileName: String?): ReleaseAsset? {
        if (apkFileName.isNullOrBlank()) return null
        val expectedName = "$apkFileName.sha256"
        return assets.firstOrNull { it.name.equals(expectedName, ignoreCase = true) }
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
                    !line.startsWith("---") &&
                    !line.startsWith("**Full Changelog**", ignoreCase = true) &&
                    !line.startsWith("Full Changelog:", ignoreCase = true)
            }
            .map { line ->
                line.removePrefix("- ")
                    .removePrefix("* ")
                    .removePrefix("• ")
                    .replace("**", "")
                    .replace("`", "")
                    .trim()
            }
            .filter { it.isNotBlank() }
            .take(16)
    }

    /**
     * Semantic version comparison supporting both stable and pre-release SemVer tags.
     */
    fun isNewerVersion(remoteVersion: String, currentVersion: String): Boolean {
        val parsedRemote = OtaVersion.parse(remoteVersion)
        val parsedCurrent = OtaVersion.parse(currentVersion)
        if (parsedRemote != null && parsedCurrent != null) {
            return parsedRemote > parsedCurrent
        }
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

    private fun readVersionState(appContext: Context): OtaVersionFileState? = runCatching {
        val file = File(appContext.filesDir, VERSION_STATE_FILENAME)
        if (!file.exists()) return null
        OtaVersionFileState.parse(file.readText())
    }.getOrNull()

    private fun writeVersionStateIfChanged(
        appContext: Context,
        previous: OtaVersionFileState?,
        next: OtaVersionFileState,
    ) {
        if (!OtaVersionFileState.hasSignificantChange(previous, next)) return
        runSafeUnit(TAG, "writeVersionState") {
            val file = File(appContext.filesDir, VERSION_STATE_FILENAME)
            val tmp = File(appContext.filesDir, "$VERSION_STATE_FILENAME.tmp")
            val serialized = next.serialize()
            tmp.writeText(serialized)
            if (!tmp.renameTo(file)) {
                file.writeText(serialized)
                tmp.delete()
            }
        }
    }
}
