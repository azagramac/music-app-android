package dev.azagra.music.library

import android.os.Environment
import java.io.File
import java.net.URLDecoder

/**
 * Single source of truth for the active local music root directory.
 *
 * Rules:
 * - If the user configured a custom folder (`musicFolderUri`), ONLY files inside that directory
 *   (and its subdirectories) are read.
 * - If the user has NOT configured a custom folder (`musicFolderUri == null/blank`), ONLY files
 *   inside the standard Android `Music` directory (`Environment.DIRECTORY_MUSIC`) and its
 *   subdirectories are read.
 */
object MusicFolderScope {

    fun resolveActiveRootFile(configuredFolderUri: String?): File {
        val defaultPrimaryRoot = Environment.getExternalStorageDirectory().absolutePath
        val defaultMusicDir = Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_MUSIC
        ).absolutePath
        return File(
            resolveActiveRootPath(
                configuredFolderUri = configuredFolderUri,
                defaultPrimaryRoot = defaultPrimaryRoot,
                defaultMusicDir = defaultMusicDir,
            )
        )
    }

    internal fun resolveActiveRootPath(
        configuredFolderUri: String?,
        defaultPrimaryRoot: String,
        defaultMusicDir: String,
    ): String {
        val raw = configuredFolderUri?.trim()
        if (raw.isNullOrEmpty()) {
            return normalizeDirectoryPath(defaultMusicDir)
        }

        if (raw.startsWith("/")) {
            return normalizeDirectoryPath(raw)
        }

        if (raw.startsWith("file://", ignoreCase = true)) {
            val filePath = decodeUrl(raw.substringAfter("file://"))
            if (filePath.isNotBlank()) {
                return normalizeDirectoryPath(filePath)
            }
        }

        // SAF tree/document URIs:
        // e.g. content://com.android.externalstorage.documents/tree/primary%3AMusic%2FHiRes
        // or   content://com.android.externalstorage.documents/tree/1234-5678%3AFlac
        val docSegment = extractSafDocumentId(raw)
        if (!docSegment.isNullOrBlank()) {
            val decoded = decodeUrl(docSegment)
            val colonIdx = decoded.indexOf(':')
            if (colonIdx > 0) {
                val volumeId = decoded.substring(0, colonIdx).trim()
                val relative = decoded.substring(colonIdx + 1).trim().trimStart('/')
                val normalizedPrimary = normalizeDirectoryPath(defaultPrimaryRoot)
                return when {
                    volumeId.equals("primary", ignoreCase = true) -> {
                        if (relative.isEmpty()) normalizedPrimary
                        else normalizeDirectoryPath("$normalizedPrimary/$relative")
                    }
                    volumeId.equals("home", ignoreCase = true) -> {
                        if (relative.isEmpty()) normalizeDirectoryPath("$normalizedPrimary/Documents")
                        else normalizeDirectoryPath("$normalizedPrimary/Documents/$relative")
                    }
                    else -> {
                        if (relative.isEmpty()) normalizeDirectoryPath("/storage/$volumeId")
                        else normalizeDirectoryPath("/storage/$volumeId/$relative")
                    }
                }
            } else if (decoded.startsWith("/")) {
                return normalizeDirectoryPath(decoded)
            }
        }

        return normalizeDirectoryPath(defaultMusicDir)
    }

    /**
     * Strict directory containment check.
     *
     * Prevents false positives like `/storage/emulated/0/Music2/song.mp3` matching
     * `/storage/emulated/0/Music`.
     */
    fun isPathAllowed(filePath: String?, activeRootPath: String): Boolean {
        if (filePath.isNullOrBlank()) return false
        val normalizedFile = normalizeDirectoryPath(filePath)
        val normalizedRoot = normalizeDirectoryPath(activeRootPath)
        if (normalizedRoot == "/") return normalizedFile.startsWith("/")
        return normalizedFile.equals(normalizedRoot, ignoreCase = true) ||
            normalizedFile.startsWith("$normalizedRoot/", ignoreCase = true)
    }

    internal fun normalizeDirectoryPath(path: String): String {
        val collapsed = path.trim().replace('\\', '/').replace(Regex("/+"), "/")
        return if (collapsed.length > 1) collapsed.trimEnd('/') else collapsed
    }

    private fun extractSafDocumentId(uriString: String): String? {
        val withoutQuery = uriString.substringBefore('?').substringBefore('#')
        val documentMarker = "/document/"
        val treeMarker = "/tree/"
        return when {
            withoutQuery.contains(documentMarker) ->
                withoutQuery.substringAfterLast(documentMarker).takeIf { it.isNotBlank() }
            withoutQuery.contains(treeMarker) ->
                withoutQuery.substringAfterLast(treeMarker).takeIf { it.isNotBlank() }
            else ->
                withoutQuery.substringAfterLast('/').takeIf { it.contains(":") || it.contains("%3A", ignoreCase = true) }
        }
    }

    private fun decodeUrl(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
}
