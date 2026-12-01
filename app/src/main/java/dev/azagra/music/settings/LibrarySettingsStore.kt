package dev.azagra.music.settings

import android.content.SharedPreferences
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import dev.azagra.music.tools.Song

/**
 * Domain store for library scanning, hidden songs/folders, duration filter,
 * sorting, active provider, stats, AI visibility, backup URIs, and app version state.
 */
class LibrarySettingsStore(private val prefs: SharedPreferences) {

    // ─── Onboarding & Version Tracking ───

    var isFirstRun: Boolean
        get() = prefs.getBoolean("is_first_run", true)
        set(value) = prefs.edit().putBoolean("is_first_run", value).apply()

    var lastKnownVersionCode: Int
        get() = prefs.getInt("last_known_version_code", 0)
        set(value) = prefs.edit().putInt("last_known_version_code", value).apply()

    var lastKnownVersionName: String
        get() = prefs.getString("last_known_version_name", "") ?: ""
        set(value) = prefs.edit().putString("last_known_version_name", value).apply()

    // ─── Hidden Folders, Hidden Songs & Duration Filter ───

    private val _hiddenFolders = mutableStateOf(prefs.getStringSet("hidden_folders", emptySet()) ?: emptySet())
    var hiddenFolders: Set<String>
        get() = _hiddenFolders.value
        set(value) {
            _hiddenFolders.value = value
            prefs.edit().putStringSet("hidden_folders", value).apply()
        }

    private val _hiddenSongIds = mutableStateOf(prefs.getStringSet("hidden_song_ids", emptySet()) ?: emptySet())
    var hiddenSongIds: Set<String>
        get() = _hiddenSongIds.value
        set(value) {
            _hiddenSongIds.value = value
            prefs.edit().putStringSet("hidden_song_ids", value).apply()
        }

    private val _hiddenSongPaths = mutableStateOf(prefs.getStringSet("hidden_song_paths", emptySet()) ?: emptySet())
    var hiddenSongPaths: Set<String>
        get() = _hiddenSongPaths.value
        set(value) {
            _hiddenSongPaths.value = value
            prefs.edit().putStringSet("hidden_song_paths", value).apply()
        }

    fun hideSong(song: Song) {
        val ids = hiddenSongIds.toMutableSet()
        ids.add(song.id.toString())
        hiddenSongIds = ids

        if (song.path.isNotBlank()) {
            val paths = hiddenSongPaths.toMutableSet()
            paths.add(song.path)
            hiddenSongPaths = paths
        }
    }

    fun unhideSong(song: Song) {
        val ids = hiddenSongIds.toMutableSet()
        ids.remove(song.id.toString())
        hiddenSongIds = ids

        if (song.path.isNotBlank()) {
            val paths = hiddenSongPaths.toMutableSet()
            paths.remove(song.path)
            hiddenSongPaths = paths
        }
    }

    fun restoreAllHiddenSongs() {
        hiddenSongIds = emptySet()
        hiddenSongPaths = emptySet()
    }

    fun isSongHidden(song: Song): Boolean {
        if (hiddenSongIds.contains(song.id.toString())) return true
        if (song.path.isNotBlank() && hiddenSongPaths.contains(song.path)) return true
        return false
    }

    fun isSongHidden(songId: Long, songPath: String = ""): Boolean {
        if (hiddenSongIds.contains(songId.toString())) return true
        if (songPath.isNotBlank() && hiddenSongPaths.contains(songPath)) return true
        return false
    }

    private val _isFilterDurationEnabled = mutableStateOf(prefs.getBoolean("is_filter_duration_enabled", false))
    var isFilterDurationEnabled: Boolean
        get() = _isFilterDurationEnabled.value
        set(value) {
            _isFilterDurationEnabled.value = value
            prefs.edit().putBoolean("is_filter_duration_enabled", value).apply()
        }

    private val _filterMinDurationSeconds = mutableIntStateOf(prefs.getInt("filter_min_duration_seconds", 30))
    var filterMinDurationSeconds: Int
        get() = _filterMinDurationSeconds.intValue
        set(value) {
            _filterMinDurationSeconds.intValue = value
            prefs.edit().putInt("filter_min_duration_seconds", value).apply()
        }

    fun isSongFiltered(song: Song): Boolean {
        if (isSongHidden(song)) return true
        if (isFilterDurationEnabled && song.duration < filterMinDurationSeconds * 1000L) return true
        return false
    }

    fun isSongFiltered(songId: Long, songPath: String = "", duration: Long = 0L): Boolean {
        if (isSongHidden(songId, songPath)) return true
        if (isFilterDurationEnabled && duration > 0L && duration < filterMinDurationSeconds * 1000L) return true
        return false
    }

    var showWhatsappAudio: Boolean
        get() = !hiddenFolders.contains("WhatsApp Audio")
        set(value) {
            val folders = hiddenFolders.toMutableSet()
            if (value) folders.remove("WhatsApp Audio") else folders.add("WhatsApp Audio")
            hiddenFolders = folders
        }

    // ─── Providers & Folders ───

    var isSplitLocalDevicesEnabled: Boolean
        get() = prefs.getBoolean("is_split_local_devices_enabled", false)
        set(value) = prefs.edit().putBoolean("is_split_local_devices_enabled", value).apply()

    var activeProviderKey: String
        get() = prefs.getString("active_provider_key", "local:all") ?: "local:all"
        set(value) = prefs.edit().putString("active_provider_key", value).apply()

    var musicFolderUri: String?
        get() = prefs.getString("music_folder_uri", null)
        set(value) = prefs.edit().putString("music_folder_uri", value).apply()

    var isInitialFolderScanPending: Boolean
        get() = prefs.getBoolean("is_initial_folder_scan_pending", false)
        set(value) = prefs.edit().putBoolean("is_initial_folder_scan_pending", value).apply()

    var showAllFoldersOnStart: Boolean
        get() = prefs.getBoolean("show_all_folders_on_start", false)
        set(value) = prefs.edit().putBoolean("show_all_folders_on_start", value).apply()

    var folderHierarchyMode: Boolean
        get() = prefs.getBoolean("folder_hierarchy_mode", false)
        set(value) = prefs.edit().putBoolean("folder_hierarchy_mode", value).apply()

    // ─── Sorting ───

    var sortOption: String
        get() = prefs.getString("sort_option", "ALPHABETICAL") ?: "ALPHABETICAL"
        set(value) = prefs.edit().putString("sort_option", value).apply()

    var defaultAlbumSortOption: String
        get() = prefs.getString("default_album_sort_option", "TRACK_NUMBER") ?: "TRACK_NUMBER"
        set(value) = prefs.edit().putString("default_album_sort_option", value).apply()

    var defaultArtistSortOption: String
        get() = prefs.getString("default_artist_sort_option", "ALPHABETICAL") ?: "ALPHABETICAL"
        set(value) = prefs.edit().putString("default_artist_sort_option", value).apply()

    var defaultPlaylistSortOption: String
        get() = prefs.getString("default_playlist_sort_option", "CUSTOM") ?: "CUSTOM"
        set(value) = prefs.edit().putString("default_playlist_sort_option", value).apply()

    fun getSortOption(key: String): String {
        val defaultOpt = when {
            key.startsWith("album_") -> defaultAlbumSortOption
            key.startsWith("artist_") -> defaultArtistSortOption
            key.startsWith("playlist_") -> defaultPlaylistSortOption
            else -> sortOption
        }
        return prefs.getString("sort_option_$key", defaultOpt) ?: defaultOpt
    }

    fun setSortOption(key: String, option: String) {
        prefs.edit().putString("sort_option_$key", option).apply()
    }

    var isSortAscending: Boolean
        get() = prefs.getBoolean("is_sort_ascending", true)
        set(value) = prefs.edit().putBoolean("is_sort_ascending", value).apply()

    fun getIsSortAscending(key: String): Boolean {
        val defaultAscending = when {
            key.startsWith("album_") -> true
            else -> isSortAscending
        }
        return prefs.getBoolean("is_sort_ascending_$key", defaultAscending)
    }

    fun setIsSortAscending(key: String, ascending: Boolean) {
        prefs.edit().putBoolean("is_sort_ascending_$key", ascending).apply()
    }

    var isCaseSensitiveSort: Boolean
        get() = prefs.getBoolean("is_case_sensitive_sort", false)
        set(value) = prefs.edit().putBoolean("is_case_sensitive_sort", value).apply()

    fun getIsCaseSensitiveSort(key: String): Boolean {
        return prefs.getBoolean("is_case_sensitive_sort_$key", isCaseSensitiveSort)
    }

    fun setIsCaseSensitiveSort(key: String, caseSensitive: Boolean) {
        prefs.edit().putBoolean("is_case_sensitive_sort_$key", caseSensitive).apply()
    }

    // ─── Playback History, Stats, Backup & AI ───

    var lastPlayedSongId: Long
        get() = prefs.getLong("last_played_song_id", -1L)
        set(value) = prefs.edit().putLong("last_played_song_id", value).apply()

    var lastCategory: String
        get() = prefs.getString("last_category", "") ?: ""
        set(value) = prefs.edit().putString("last_category", value).apply()

    var activeCategory: String
        get() = prefs.getString("active_category", "") ?: ""
        set(value) = prefs.edit().putString("active_category", value).apply()

    var dailyListeningTime: Long
        get() = prefs.getLong("daily_listening_time", 0L)
        set(value) = prefs.edit().putLong("daily_listening_time", value).apply()

    var lastStatsResetTimestamp: Long
        get() = prefs.getLong("last_stats_reset_timestamp", 0L)
        set(value) = prefs.edit().putLong("last_stats_reset_timestamp", value).apply()

    var showBackupWarning: Boolean
        get() = prefs.getBoolean("show_backup_warning", true)
        set(value) = prefs.edit().putBoolean("show_backup_warning", value).apply()

    var isAutoSyncBackupEnabled: Boolean
        get() = prefs.getBoolean("auto_sync_backup_enabled", false)
        set(value) = prefs.edit().putBoolean("auto_sync_backup_enabled", value).apply()

    var autoSyncBackupUri: String?
        get() = prefs.getString("auto_sync_backup_uri", null)
        set(value) = prefs.edit().putString("auto_sync_backup_uri", value).apply()

    var showAiSection: Boolean
        get() = prefs.getBoolean("show_ai_section", true)
        set(value) = prefs.edit().putBoolean("show_ai_section", value).apply()
}
