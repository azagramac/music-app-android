@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package dev.azagra.music.playback

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.media3.common.HeartRating
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Rating
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import dev.azagra.music.R
import dev.azagra.music.data.MusicDatabase
import dev.azagra.music.providers.ProvidersManager
import dev.azagra.music.providers.RemoteLibraryRepository
import dev.azagra.music.tools.ArtworkContentProvider
import dev.azagra.music.library.CharsetUtils
import dev.azagra.music.library.LibraryCache
import dev.azagra.music.library.MusicProvider
import dev.azagra.music.tools.MusicService
import dev.azagra.music.tools.PlaybackManager
import dev.azagra.music.tools.SettingsManager
import dev.azagra.music.tools.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Delegate extracted from [MusicService] owning the Android Auto & MediaLibrarySession
 * browse tree, voice search normalization, car quality badges, and custom session commands.
 */
@OptIn(UnstableApi::class, ExperimentalCoroutinesApi::class)
@Suppress("DEPRECATION")
internal class AndroidAutoBrowseDelegate(
    context: Context,
    private val serviceScope: CoroutineScope,
    private val connectedCarControllers: MutableSet<String>,
    private val isAndroidAutoConnected: () -> Boolean,
    private val getCurrentSong: () -> Song?,
    private val isPlaying: () -> Boolean,
    private val onApplySmartRoutingAndCarMode: () -> Unit,
    private val onScheduleAutoResumeIfEligible: (String) -> Unit,
    private val onShowNotification: (Song, Boolean) -> Unit,
    private val onUpdatePlaybackState: () -> Unit,
    private val onBuildCustomLayout: () -> ImmutableList<CommandButton>,
    private val onHandleMediaKeyEvent: (KeyEvent) -> Boolean,
) {
    private val appContext: Context = context.applicationContext
    private val settingsManager: SettingsManager by lazy { SettingsManager.getInstance(appContext) }

    private val autoSearchCache = LinkedHashMap<String, List<MediaItem>>(16, 0.75f, true)

    private data class DerivedAutoCacheKey(
        val libraryVersion: Long,
        val activeRemoteId: String?,
        val hiddenFolders: Set<String>,
        val volumeFilter: String?,
    )

    private class DerivedAutoIndex(
        val key: DerivedAutoCacheKey,
        val allSongs: List<Song>,
        val songsById: Map<Long, Song>,
        val sortedByDateDesc: List<Song>,
        val folders: List<Pair<String, List<Song>>>,
        val foldersMap: Map<String, List<Song>>,
        val albums: List<Pair<String, List<Song>>>,
        val albumsMap: Map<String, List<Song>>,
        val artists: List<Pair<String, List<Song>>>,
        val artistsMap: Map<String, List<Song>>,
        val genres: List<Pair<String, List<Song>>>,
        val genresMap: Map<String, List<Song>>,
    )

    @Volatile private var derivedIndex: DerivedAutoIndex? = null

    fun clearDerivedCache() {
        derivedIndex = null
        synchronized(autoSearchCache) { autoSearchCache.clear() }
    }

    private suspend fun getOrBuildDerivedIndex(): Pair<DerivedAutoIndex, Boolean> = withContext(Dispatchers.IO) {
        val providersManager = ProvidersManager.getInstance(appContext)
        val activeRemote = providersManager.getActiveRemoteProvider()
        val hiddenFolders = settingsManager.hiddenFolders
        val volumeFilter = providersManager.getActiveLocalVolume()
        val cacheKey = DerivedAutoCacheKey(
            libraryVersion = LibraryCache.globalVersion(),
            activeRemoteId = activeRemote?.id,
            hiddenFolders = hiddenFolders,
            volumeFilter = volumeFilter,
        )
        derivedIndex?.takeIf { it.key == cacheKey }?.let { return@withContext it to true }

        val songs = loadAndroidAutoSongs()
        val updatedKey = cacheKey.copy(libraryVersion = LibraryCache.globalVersion())
        val byId = HashMap<Long, Song>(songs.size * 2)
        for (s in songs) byId[s.id] = s

        val byDateDesc = songs.sortedByDescending { it.dateAdded }

        val songTrackOrder = Comparator<Song> { a, b ->
            val d = a.discNumber.compareTo(b.discNumber)
            if (d != 0) return@Comparator d
            val t = a.trackNumber.compareTo(b.trackNumber)
            if (t != 0) return@Comparator t
            String.CASE_INSENSITIVE_ORDER.compare(a.title, b.title)
        }
        val artistSongOrder = Comparator<Song> { a, b ->
            val alb = String.CASE_INSENSITIVE_ORDER.compare(a.album, b.album)
            if (alb != 0) return@Comparator alb
            songTrackOrder.compare(a, b)
        }

        val foldersGrouped = songs
            .filter { it.folderName.isNotBlank() }
            .groupBy { it.folderName.trim() }
            .mapValues { (_, v) -> v.sortedWith(songTrackOrder) }
        val foldersSorted = foldersGrouped.entries
            .sortedWith { a, b -> String.CASE_INSENSITIVE_ORDER.compare(a.key, b.key) }
            .map { it.key to it.value }
        val foldersLookup = foldersGrouped.mapKeys { it.key.lowercase() }

        val albumsGrouped = songs
            .filter { it.album.isNotBlank() }
            .groupBy { it.album.trim() }
            .mapValues { (_, v) -> v.sortedWith(songTrackOrder) }
        val albumsSorted = albumsGrouped.entries
            .sortedWith { a, b -> String.CASE_INSENSITIVE_ORDER.compare(a.key, b.key) }
            .map { it.key to it.value }
        val albumsLookup = albumsGrouped.mapKeys { it.key.lowercase() }

        val artistsGrouped = songs
            .filter { it.artist.isNotBlank() }
            .groupBy { it.artist.trim() }
            .mapValues { (_, v) -> v.sortedWith(artistSongOrder) }
        val artistsSorted = artistsGrouped.entries
            .sortedWith { a, b -> String.CASE_INSENSITIVE_ORDER.compare(a.key, b.key) }
            .map { it.key to it.value }
        val artistsLookup = artistsGrouped.mapKeys { it.key.lowercase() }

        val genresGrouped = songs
            .mapNotNull { s -> s.genre?.trim()?.takeIf { it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) }?.let { it to s } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, v) -> v.sortedWith { a, b -> String.CASE_INSENSITIVE_ORDER.compare(a.title, b.title) } }
        val genresSorted = genresGrouped.entries
            .sortedWith { a, b -> String.CASE_INSENSITIVE_ORDER.compare(a.key, b.key) }
            .map { it.key to it.value }
        val genresLookup = genresGrouped.mapKeys { it.key.lowercase() }

        val built = DerivedAutoIndex(
            key = updatedKey,
            allSongs = songs,
            songsById = byId,
            sortedByDateDesc = byDateDesc,
            folders = foldersSorted,
            foldersMap = foldersLookup,
            albums = albumsSorted,
            albumsMap = albumsLookup,
            artists = artistsSorted,
            artistsMap = artistsLookup,
            genres = genresSorted,
            genresMap = genresLookup,
        )
        derivedIndex = built
        built to false
    }

    private fun <T> Deferred<T>.asListenableFuture(): ListenableFuture<T> {
        val settable = SettableFuture.create<T>()
        serviceScope.launch {
            try {
                settable.set(await())
            } catch (e: Throwable) {
                settable.setException(e)
            }
        }
        return settable
    }

    private fun createBrowsableItem(
        mediaId: String,
        title: String,
        mediaType: Int = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
        subtitle: String? = null,
        artworkUri: Uri? = null,
    ): MediaItem {
        return MediaItem.Builder()
            .setMediaId(mediaId)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .apply {
                        if (!subtitle.isNullOrBlank()) setSubtitle(subtitle)
                        if (artworkUri != null) setArtworkUri(artworkUri)
                    }
                    .setMediaType(mediaType)
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .build()
            )
            .build()
    }

    private fun androidAutoArtworkUri(song: Song?): Uri? {
        if (song == null) return null
        ArtworkContentProvider.registerSong(song)
        return ArtworkContentProvider.uriForSong(song.id)
    }

    private fun isCarBrowser(
        session: MediaSession,
        browser: MediaSession.ControllerInfo,
    ): Boolean = isAndroidAutoConnected() ||
        session.isAutoCompanionController(browser) ||
        session.isAutomotiveController(browser) ||
        MusicService.isAndroidAutoPackage(browser.packageName)

    private fun createPlayableItem(
        song: Song,
        mediaId: String = "song_${song.id}",
        includeQualityBadge: Boolean = isAndroidAutoConnected(),
    ): MediaItem {
        val artworkUri = androidAutoArtworkUri(song)
        val badge = if (includeQualityBadge) {
            MusicService.resolveAndroidAutoQualityBadge(
                song = song,
                settings = settingsManager,
                detailed = false,
            )
        } else {
            null
        }
        val subtitle = MusicService.formatAndroidAutoSubtitleWithBadge(song.artist, badge)
        return MediaItem.Builder()
            .setMediaId(mediaId)
            .setUri(song.uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(song.title)
                    .setArtist(song.artist)
                    .setSubtitle(subtitle)
                    .setAlbumTitle(song.album)
                    .apply {
                        if (!song.genre.isNullOrBlank()) setGenre(song.genre)
                        if (song.trackNumber > 0) setTrackNumber(song.trackNumber)
                        if (song.discNumber > 0) setDiscNumber(song.discNumber)
                        if (artworkUri != null) setArtworkUri(artworkUri)
                        setUserRating(HeartRating(song.isFavorite))
                    }
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .build()
            )
            .build()
    }

    private suspend fun loadAndroidAutoSongs(): List<Song> = withContext(Dispatchers.IO) {
        val providersManager = ProvidersManager.getInstance(appContext)
        val activeRemote = providersManager.getActiveRemoteProvider()
        if (activeRemote != null) {
            val cachedRemote = RemoteLibraryRepository.getCachedRemoteSongs(appContext, activeRemote.id)
            if (cachedRemote.isNotEmpty()) {
                ArtworkContentProvider.registerSongs(cachedRemote)
                return@withContext cachedRemote
            }
            val syncedRemote = withTimeoutOrNull(4000L) {
                RemoteLibraryRepository.syncRemoteSongs(appContext, activeRemote).getOrDefault(emptyList())
            } ?: emptyList()
            ArtworkContentProvider.registerSongs(syncedRemote)
            return@withContext syncedRemote
        }
        val provider = MusicProvider(appContext)
        val hiddenFolders = settingsManager.hiddenFolders
        val volumeFilter = providersManager.getActiveLocalVolume()
        var songs = provider.getCachedSongs()
        if (songs.isEmpty()) {
            songs = provider.syncSongs()
        }
        val filtered = songs.filter {
            !hiddenFolders.contains(it.folderName) &&
                (volumeFilter == null || it.storageVolume == volumeFilter)
        }
        ArtworkContentProvider.registerSongs(filtered)
        filtered
    }

    private fun <T> paginate(list: List<T>, page: Int, pageSize: Int): List<T> {
        if (pageSize <= 0 || pageSize == Int.MAX_VALUE) return list
        val safePage = page.coerceAtLeast(0)
        val fromIndex = safePage * pageSize
        if (fromIndex >= list.size) return emptyList()
        val toIndex = (fromIndex + pageSize).coerceAtMost(list.size)
        return list.subList(fromIndex, toIndex)
    }

    private fun handlePlayMediaId(mediaId: String) {
        serviceScope.launch(Dispatchers.IO) {
            val playbackManager = PlaybackManager.getInstance(appContext)
            val db = MusicDatabase.getDatabase(appContext)
            val allSongs = loadAndroidAutoSongs()

            var targetSong: Song? = null
            var queue: List<Song> = emptyList()
            var playlistId: Long? = -100L
            var playlistName: String? = null
            var category: String = "ALL"
            var shuffleMode: Boolean? = null

            when {
                mediaId.startsWith("song_favs_") -> {
                    val songId = mediaId.substringAfter("song_favs_").toLongOrNull() ?: return@launch
                    val favSongs = allSongs.filter { it.isFavorite }
                    targetSong = favSongs.find { it.id == songId } ?: return@launch
                    queue = favSongs
                    playlistId = -200L
                    category = "FAVORITES"
                }
                mediaId.startsWith("song_recents_") -> {
                    val songId = mediaId.substringAfter("song_recents_").toLongOrNull() ?: return@launch
                    val recents = (playbackManager.recentlyPlayed + allSongs.sortedByDescending { it.dateAdded }).distinctBy { it.id }.take(50)
                    targetSong = recents.find { it.id == songId } ?: allSongs.find { it.id == songId } ?: return@launch
                    queue = recents
                    playlistId = -300L
                    category = "RECENTS"
                }
                mediaId.startsWith("song_mostplayed_") -> {
                    val songId = mediaId.substringAfter("song_mostplayed_").toLongOrNull() ?: return@launch
                    val topIds = db.playbackStatsDao().getTopByCountFlow("SONG", 50).first()
                        .mapNotNull { it.id.removePrefix("SONG_").toLongOrNull() }
                    val topSongs = topIds.mapNotNull { id -> allSongs.find { it.id == id } }
                    targetSong = topSongs.find { it.id == songId } ?: allSongs.find { it.id == songId } ?: return@launch
                    queue = topSongs.ifEmpty { allSongs }
                    playlistId = -301L
                    category = "MOST_PLAYED"
                }
                mediaId.startsWith("song_folder_") -> {
                    val body = mediaId.removePrefix("song_folder_")
                    val encodedFolder = body.substringBeforeLast("_")
                    val songId = body.substringAfterLast("_").toLongOrNull() ?: return@launch
                    val folderName = Uri.decode(encodedFolder)
                    val folderSongs = allSongs
                        .filter { it.folderName.equals(folderName, ignoreCase = true) }
                        .sortedWith(compareBy<Song>({ it.discNumber }, { it.trackNumber }, { it.title.lowercase() }))
                    targetSong = folderSongs.find { it.id == songId } ?: return@launch
                    queue = folderSongs
                    playlistId = folderName.hashCode().toLong()
                    playlistName = folderName
                    category = "FOLDERS"
                }
                mediaId.startsWith("song_remote_") -> {
                    val body = mediaId.removePrefix("song_remote_")
                    val encodedProviderId = body.substringBeforeLast("_")
                    val songId = body.substringAfterLast("_").toLongOrNull() ?: return@launch
                    val providerId = Uri.decode(encodedProviderId)
                    val provider = ProvidersManager.getInstance(appContext).providers.value.firstOrNull { it.id == providerId }
                    val remoteSongs = if (provider != null) {
                        RemoteLibraryRepository.getCachedRemoteSongs(appContext, provider.id).ifEmpty {
                            withTimeoutOrNull(4000L) {
                                RemoteLibraryRepository.syncRemoteSongs(appContext, provider).getOrDefault(emptyList())
                            } ?: emptyList()
                        }
                    } else emptyList()
                    targetSong = remoteSongs.find { it.id == songId } ?: return@launch
                    queue = remoteSongs
                    playlistId = providerId.hashCode().toLong()
                    playlistName = provider?.name
                    category = "REMOTE"
                }
                mediaId.startsWith("song_album_") -> {
                    val body = mediaId.removePrefix("song_album_")
                    val encodedAlbum = body.substringBeforeLast("_")
                    val songId = body.substringAfterLast("_").toLongOrNull() ?: return@launch
                    val albumName = Uri.decode(encodedAlbum)
                    val albumSongs = allSongs
                        .filter { it.album.equals(albumName, ignoreCase = true) }
                        .sortedWith(compareBy<Song>({ it.discNumber }, { it.trackNumber }, { it.title.lowercase() }))
                    targetSong = albumSongs.find { it.id == songId } ?: return@launch
                    queue = albumSongs
                    playlistId = targetSong.albumId
                    playlistName = albumName
                    category = "ALBUMS"
                }
                mediaId.startsWith("song_artist_") -> {
                    val body = mediaId.removePrefix("song_artist_")
                    val encodedArtist = body.substringBeforeLast("_")
                    val songId = body.substringAfterLast("_").toLongOrNull() ?: return@launch
                    val artistName = Uri.decode(encodedArtist)
                    val artistSongs = allSongs
                        .filter { it.artist.equals(artistName, ignoreCase = true) || (it.albumArtist?.equals(artistName, ignoreCase = true) == true) }
                        .sortedWith(compareBy<Song>({ it.album.lowercase() }, { it.discNumber }, { it.trackNumber }, { it.title.lowercase() }))
                    targetSong = artistSongs.find { it.id == songId } ?: return@launch
                    queue = artistSongs
                    playlistId = artistName.hashCode().toLong()
                    playlistName = artistName
                    category = "ARTISTS"
                }
                mediaId.startsWith("song_genre_") -> {
                    val body = mediaId.removePrefix("song_genre_")
                    val encodedGenre = body.substringBeforeLast("_")
                    val songId = body.substringAfterLast("_").toLongOrNull() ?: return@launch
                    val genreName = Uri.decode(encodedGenre)
                    val genreSongs = allSongs
                        .filter { it.genre?.equals(genreName, ignoreCase = true) == true }
                        .sortedBy { it.title.lowercase() }
                    targetSong = genreSongs.find { it.id == songId } ?: return@launch
                    queue = genreSongs
                    playlistId = genreName.hashCode().toLong()
                    playlistName = genreName
                    category = "GENRES"
                }
                mediaId.startsWith("song_playlist_") -> {
                    val parts = mediaId.removePrefix("song_playlist_").split("_")
                    if (parts.size < 2) return@launch
                    val pId = parts[0].toLongOrNull() ?: return@launch
                    val songId = parts[1].toLongOrNull() ?: return@launch
                    val songIds = db.playlistDao().getSongIdsForPlaylist(pId)
                    val playlistSongs = songIds.mapNotNull { id -> allSongs.find { it.id == id } }
                    targetSong = playlistSongs.find { it.id == songId } ?: return@launch
                    queue = playlistSongs
                    playlistId = pId
                    category = "PLAYLISTS"
                }
                else -> {
                    val songId = MusicService.extractSongIdFromMediaId(mediaId) ?: return@launch
                    targetSong = allSongs.find { it.id == songId } ?: return@launch
                    queue = allSongs
                    playlistId = -100L
                    category = "ALL"
                    shuffleMode = playbackManager.isShuffle
                }
            }

            val songToPlay = targetSong
            withContext(Dispatchers.Main) {
                playbackManager.play(
                    song = songToPlay,
                    playlist = queue,
                    playlistId = playlistId,
                    playlistName = playlistName,
                    category = category,
                    shuffleMode = shuffleMode,
                )
            }
        }
    }

    private fun handleVoiceSearchPlayback(query: String) {
        serviceScope.launch(Dispatchers.IO) {
            val playbackManager = PlaybackManager.getInstance(appContext)
            val allSongs = loadAndroidAutoSongs()
            if (allSongs.isEmpty()) return@launch
            val q = MusicService.normalizeVoiceQuery(query)
            if (q.isEmpty()) {
                val song = allSongs.random()
                withContext(Dispatchers.Main) {
                    playbackManager.play(song, allSongs, -100L, category = "ALL")
                }
                return@launch
            }
            val db = MusicDatabase.getDatabase(appContext)
            val matchedPlaylist = db.playlistDao().getAllPlaylists()
                .firstOrNull { CharsetUtils.normalizeForSearch(it.name).contains(q) }
            if (matchedPlaylist != null) {
                val plSongs = db.playlistDao().getSongIdsForPlaylist(matchedPlaylist.id)
                    .mapNotNull { id -> allSongs.find { it.id == id } }
                if (plSongs.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        playbackManager.play(plSongs.first(), plSongs, matchedPlaylist.id, playlistName = matchedPlaylist.name, category = "PLAYLISTS")
                    }
                    return@launch
                }
            }

            val directSongMatches = allSongs.filter { CharsetUtils.normalizeForSearch(it.title).contains(q) }
            val albumMatches = allSongs.filter { CharsetUtils.normalizeForSearch(it.album).contains(q) }
            val artistMatches = allSongs.filter {
                CharsetUtils.normalizeForSearch(it.artist).contains(q) ||
                    (it.albumArtist?.let { aa -> CharsetUtils.normalizeForSearch(aa).contains(q) } == true)
            }
            val genreMatches = allSongs.filter { it.genre?.let { g -> CharsetUtils.normalizeForSearch(g).contains(q) } == true }
            val folderMatches = allSongs.filter { CharsetUtils.normalizeForSearch(it.folderName).contains(q) }

            withContext(Dispatchers.Main) {
                when {
                    directSongMatches.isNotEmpty() -> {
                        val target = directSongMatches.first()
                        playbackManager.play(target, directSongMatches + allSongs.filterNot { it in directSongMatches }, -100L, category = "ALL")
                    }
                    albumMatches.isNotEmpty() -> {
                        val sorted = albumMatches.sortedWith(compareBy<Song>({ it.discNumber }, { it.trackNumber }))
                        playbackManager.play(sorted.first(), sorted, sorted.first().albumId, playlistName = sorted.first().album, category = "ALBUMS")
                    }
                    artistMatches.isNotEmpty() -> {
                        playbackManager.play(artistMatches.first(), artistMatches, artistMatches.first().artist.hashCode().toLong(), playlistName = artistMatches.first().artist, category = "ARTISTS")
                    }
                    genreMatches.isNotEmpty() -> {
                        playbackManager.play(genreMatches.first(), genreMatches, (genreMatches.first().genre ?: q).hashCode().toLong(), playlistName = genreMatches.first().genre, category = "GENRES")
                    }
                    folderMatches.isNotEmpty() -> {
                        playbackManager.play(folderMatches.first(), folderMatches, folderMatches.first().folderName.hashCode().toLong(), playlistName = folderMatches.first().folderName, category = "FOLDERS")
                    }
                    else -> {
                        val song = allSongs.first()
                        playbackManager.play(song, allSongs, -100L, category = "ALL")
                    }
                }
            }
        }
    }

    val sessionCallback: MediaLibrarySession.Callback = object : MediaLibrarySession.Callback {
        private fun buildLibraryRootParams(requestParams: LibraryParams?): LibraryParams {
            val extras = Bundle(requestParams?.extras ?: Bundle.EMPTY).apply {
                putBoolean("android.media.browse.SEARCH_SUPPORTED", true)
                putBoolean("android.media.browse.CONTENT_STYLE_SUPPORTED", true)
                putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", 1)
                putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", 1)
            }
            return LibraryParams.Builder()
                .setExtras(extras)
                .setRecent(requestParams?.isRecent == true)
                .setOffline(requestParams?.isOffline == true)
                .setSuggested(requestParams?.isSuggested == true)
                .build()
        }

        private fun createStaticBrowseItemOrNull(mediaId: String): MediaItem? = when (mediaId) {
            "root" -> createBrowsableItem("root", appContext.getString(R.string.app_name), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            "recent_root" -> createBrowsableItem("recent_root", appContext.getString(R.string.auto_recents), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            "recents" -> createBrowsableItem("recents", appContext.getString(R.string.auto_recents), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            "all_songs" -> createBrowsableItem("all_songs", appContext.getString(R.string.tab_songs), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            "library" -> createBrowsableItem("library", appContext.getString(R.string.auto_library), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            "albums" -> createBrowsableItem("albums", appContext.getString(R.string.tab_albums_real), MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS)
            "artists" -> createBrowsableItem("artists", appContext.getString(R.string.tab_artists), MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS)
            "genres" -> createBrowsableItem("genres", appContext.getString(R.string.tab_genres), MediaMetadata.MEDIA_TYPE_FOLDER_GENRES)
            "folders" -> createBrowsableItem("folders", appContext.getString(R.string.auto_folders), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            "most_played" -> createBrowsableItem("most_played", appContext.getString(R.string.auto_most_played), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            "favorites" -> createBrowsableItem("favorites", appContext.getString(R.string.tab_favorites), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            "playlists" -> createBrowsableItem("playlists", appContext.getString(R.string.playlists), MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS)
            "remote_servers" -> createBrowsableItem("remote_servers", appContext.getString(R.string.auto_remote_servers), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            else -> null
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val isRecent = params?.isRecent == true
            val rootItem = if (isRecent) {
                createBrowsableItem(
                    mediaId = "recent_root",
                    title = appContext.getString(R.string.auto_recents),
                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
                )
            } else {
                createBrowsableItem(
                    mediaId = "root",
                    title = appContext.getString(R.string.app_name),
                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
                )
            }
            return Futures.immediateFuture(LibraryResult.ofItem(rootItem, buildLibraryRootParams(params)))
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> {
            createStaticBrowseItemOrNull(mediaId)?.let { staticItem ->
                return Futures.immediateFuture(LibraryResult.ofItem(staticItem, null))
            }
            val isAaBrowser = isCarBrowser(session, browser)
            return serviceScope.async(Dispatchers.IO) {
                val allSongs = loadAndroidAutoSongs()
                val db = MusicDatabase.getDatabase(appContext)
                val item = when {
                    mediaId.startsWith("folder_") -> {
                        val name = Uri.decode(mediaId.removePrefix("folder_"))
                        val firstSong = allSongs.firstOrNull { it.folderName.equals(name, ignoreCase = true) }
                        createBrowsableItem(
                            mediaId = mediaId,
                            title = name,
                            mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
                            artworkUri = androidAutoArtworkUri(firstSong),
                        )
                    }
                    mediaId.startsWith("remote_") -> {
                        val providerId = Uri.decode(mediaId.removePrefix("remote_"))
                        val provider = ProvidersManager.getInstance(appContext).providers.value.firstOrNull { it.id == providerId }
                        val firstRemote = if (provider != null) {
                            RemoteLibraryRepository.getCachedRemoteSongs(appContext, provider.id).firstOrNull()
                        } else null
                        createBrowsableItem(
                            mediaId = mediaId,
                            title = provider?.name ?: providerId,
                            mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
                            artworkUri = androidAutoArtworkUri(firstRemote),
                        )
                    }
                    mediaId.startsWith("album_") -> {
                        val name = Uri.decode(mediaId.removePrefix("album_"))
                        val firstSong = allSongs.firstOrNull { it.album.equals(name, ignoreCase = true) }
                        createBrowsableItem(
                            mediaId = mediaId,
                            title = name,
                            mediaType = MediaMetadata.MEDIA_TYPE_ALBUM,
                            subtitle = firstSong?.artist,
                            artworkUri = androidAutoArtworkUri(firstSong),
                        )
                    }
                    mediaId.startsWith("artist_") -> {
                        val name = Uri.decode(mediaId.removePrefix("artist_"))
                        val firstSong = allSongs.firstOrNull { it.artist.equals(name, ignoreCase = true) }
                        createBrowsableItem(
                            mediaId = mediaId,
                            title = name,
                            mediaType = MediaMetadata.MEDIA_TYPE_ARTIST,
                            artworkUri = androidAutoArtworkUri(firstSong),
                        )
                    }
                    mediaId.startsWith("genre_") -> {
                        val name = Uri.decode(mediaId.removePrefix("genre_"))
                        val firstSong = allSongs.firstOrNull { it.genre?.equals(name, ignoreCase = true) == true }
                        createBrowsableItem(
                            mediaId = mediaId,
                            title = name,
                            mediaType = MediaMetadata.MEDIA_TYPE_GENRE,
                            artworkUri = androidAutoArtworkUri(firstSong),
                        )
                    }
                    mediaId.startsWith("playlist_") -> {
                        val id = mediaId.removePrefix("playlist_").toLongOrNull()
                        val pl = id?.let { db.playlistDao().getAllPlaylists().find { p -> p.id == it } }
                        pl?.let {
                            val firstPlSongId = db.playlistDao().getSongIdsForPlaylist(it.id).firstOrNull()
                            val firstPlSong = firstPlSongId?.let { sId -> allSongs.find { s -> s.id == sId } }
                            createBrowsableItem(
                                mediaId = mediaId,
                                title = it.name,
                                mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST,
                                artworkUri = androidAutoArtworkUri(firstPlSong),
                            )
                        }
                    }
                    else -> {
                        val songId = MusicService.extractSongIdFromMediaId(mediaId)
                        songId?.let { id -> allSongs.find { it.id == id } }?.let { createPlayableItem(it, mediaId, isAaBrowser) }
                    }
                }
                if (item != null) {
                    LibraryResult.ofItem(item, null)
                } else {
                    LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
                }
            }.asListenableFuture()
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            if (parentId == "root") {
                val rootTabs = listOf(
                    createBrowsableItem("recents", appContext.getString(R.string.auto_recents), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                    createBrowsableItem("all_songs", appContext.getString(R.string.tab_songs), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                    createBrowsableItem("library", appContext.getString(R.string.auto_library), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                    createBrowsableItem("playlists", appContext.getString(R.string.playlists), MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                )
                return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(paginate(rootTabs, page, pageSize)), params))
            }
            if (parentId == "library") {
                val libraryFolders = buildList {
                    add(createBrowsableItem("albums", appContext.getString(R.string.tab_albums_real), MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS))
                    add(createBrowsableItem("artists", appContext.getString(R.string.tab_artists), MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS))
                    add(createBrowsableItem("genres", appContext.getString(R.string.tab_genres), MediaMetadata.MEDIA_TYPE_FOLDER_GENRES))
                    add(createBrowsableItem("folders", appContext.getString(R.string.auto_folders), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED))
                    add(createBrowsableItem("most_played", appContext.getString(R.string.auto_most_played), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED))
                    if (ProvidersManager.getInstance(appContext).providers.value.isNotEmpty()) {
                        add(createBrowsableItem("remote_servers", appContext.getString(R.string.auto_remote_servers), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED))
                    }
                }
                return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(paginate(libraryFolders, page, pageSize)), params))
            }

            val isAaBrowser = isCarBrowser(session, browser)
            return serviceScope.async(Dispatchers.IO) {
                val startElapsed = android.os.SystemClock.elapsedRealtime()
                val mediaItems = mutableListOf<MediaItem>()
                val db = MusicDatabase.getDatabase(appContext)
                var cacheHit = false

                try {
                    val (index, wasHit) = getOrBuildDerivedIndex()
                    cacheHit = wasHit
                    val allSongs = index.allSongs
                    when {
                        parentId == "recent_root" -> {
                            val pm = PlaybackManager.getInstance(appContext)
                            val saved = pm.playbackStateSaver.restore()?.savedSong
                            val recentCandidates = (listOfNotNull(pm.currentSong, saved) + pm.recentlyPlayed + index.sortedByDateDesc.take(20))
                                .distinctBy { it.id }
                                .take(10)
                            for (song in recentCandidates) {
                                mediaItems.add(createPlayableItem(song, "song_recents_${song.id}", isAaBrowser))
                            }
                        }
                        parentId == "recents" -> {
                            val pm = PlaybackManager.getInstance(appContext)
                            val recents = (pm.recentlyPlayed + index.sortedByDateDesc.take(60))
                                .distinctBy { it.id }
                                .take(50)
                            for (song in recents) {
                                mediaItems.add(createPlayableItem(song, "song_recents_${song.id}", isAaBrowser))
                            }
                        }
                        parentId == "most_played" -> {
                            val topIds = db.playbackStatsDao().getTopByCountFlow("SONG", 50).first()
                                .mapNotNull { it.id.removePrefix("SONG_").toLongOrNull() }
                            val topSongs = topIds.mapNotNull { id -> index.songsById[id] }
                            for (song in topSongs) {
                                mediaItems.add(createPlayableItem(song, "song_mostplayed_${song.id}", isAaBrowser))
                            }
                        }
                        parentId == "folders" -> {
                            for ((folderName, folderSongs) in index.folders) {
                                val first = folderSongs.firstOrNull()
                                mediaItems.add(
                                    createBrowsableItem(
                                        mediaId = "folder_${Uri.encode(folderName)}",
                                        title = folderName,
                                        mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
                                        subtitle = appContext.getString(R.string.songs_count_format, folderSongs.size),
                                        artworkUri = androidAutoArtworkUri(first),
                                    )
                                )
                            }
                        }
                        parentId.startsWith("folder_") -> {
                            val folderName = Uri.decode(parentId.removePrefix("folder_"))
                            val enc = Uri.encode(folderName)
                            val folderSongs = index.foldersMap[folderName.trim().lowercase()].orEmpty()
                            for (song in folderSongs) {
                                mediaItems.add(createPlayableItem(song, "song_folder_${enc}_${song.id}", isAaBrowser))
                            }
                        }
                        parentId == "remote_servers" -> {
                            val providers = ProvidersManager.getInstance(appContext).providers.value
                            for (provider in providers) {
                                val cachedRemote = RemoteLibraryRepository.getCachedRemoteSongs(appContext, provider.id)
                                ArtworkContentProvider.registerSongs(cachedRemote)
                                mediaItems.add(
                                    createBrowsableItem(
                                        mediaId = "remote_${Uri.encode(provider.id)}",
                                        title = provider.name,
                                        mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
                                        subtitle = provider.type.name,
                                        artworkUri = androidAutoArtworkUri(cachedRemote.firstOrNull()),
                                    )
                                )
                            }
                        }
                        parentId.startsWith("remote_") -> {
                            val providerId = Uri.decode(parentId.removePrefix("remote_"))
                            val enc = Uri.encode(providerId)
                            val provider = ProvidersManager.getInstance(appContext).providers.value.firstOrNull { it.id == providerId }
                            if (provider != null) {
                                val remoteSongs = RemoteLibraryRepository.getCachedRemoteSongs(appContext, provider.id)
                                    .ifEmpty {
                                        RemoteLibraryRepository.syncRemoteSongs(appContext, provider).getOrDefault(emptyList())
                                    }
                                    .sortedWith(compareBy<Song>({ it.album.lowercase() }, { it.discNumber }, { it.trackNumber }, { it.title.lowercase() }))
                                ArtworkContentProvider.registerSongs(remoteSongs)
                                for (song in remoteSongs) {
                                    mediaItems.add(createPlayableItem(song, "song_remote_${enc}_${song.id}", isAaBrowser))
                                }
                            }
                        }
                        parentId == "all_songs" -> {
                            for (song in allSongs) {
                                mediaItems.add(createPlayableItem(song, "song_allsongs_${song.id}", isAaBrowser))
                            }
                        }
                        parentId == "albums" -> {
                            for ((albumName, albumSongs) in index.albums) {
                                val first = albumSongs.firstOrNull()
                                mediaItems.add(
                                    createBrowsableItem(
                                        mediaId = "album_${Uri.encode(albumName)}",
                                        title = albumName,
                                        mediaType = MediaMetadata.MEDIA_TYPE_ALBUM,
                                        subtitle = first?.artist,
                                        artworkUri = androidAutoArtworkUri(first),
                                    )
                                )
                            }
                        }
                        parentId.startsWith("album_") -> {
                            val albumName = Uri.decode(parentId.removePrefix("album_"))
                            val enc = Uri.encode(albumName)
                            val albumSongs = index.albumsMap[albumName.trim().lowercase()].orEmpty()
                            for (song in albumSongs) {
                                mediaItems.add(createPlayableItem(song, "song_album_${enc}_${song.id}", isAaBrowser))
                            }
                        }
                        parentId == "artists" -> {
                            for ((artistName, artistSongs) in index.artists) {
                                val first = artistSongs.firstOrNull()
                                mediaItems.add(
                                    createBrowsableItem(
                                        mediaId = "artist_${Uri.encode(artistName)}",
                                        title = artistName,
                                        mediaType = MediaMetadata.MEDIA_TYPE_ARTIST,
                                        subtitle = appContext.getString(R.string.songs_count_format, artistSongs.size),
                                        artworkUri = androidAutoArtworkUri(first),
                                    )
                                )
                            }
                        }
                        parentId.startsWith("artist_") -> {
                            val artistName = Uri.decode(parentId.removePrefix("artist_"))
                            val enc = Uri.encode(artistName)
                            val artistSongs = index.artistsMap[artistName.trim().lowercase()].orEmpty()
                            for (song in artistSongs) {
                                mediaItems.add(createPlayableItem(song, "song_artist_${enc}_${song.id}", isAaBrowser))
                            }
                        }
                        parentId == "genres" -> {
                            for ((genreName, genreSongs) in index.genres) {
                                val first = genreSongs.firstOrNull()
                                mediaItems.add(
                                    createBrowsableItem(
                                        mediaId = "genre_${Uri.encode(genreName)}",
                                        title = genreName,
                                        mediaType = MediaMetadata.MEDIA_TYPE_GENRE,
                                        subtitle = appContext.getString(R.string.songs_count_format, genreSongs.size),
                                        artworkUri = androidAutoArtworkUri(first),
                                    )
                                )
                            }
                        }
                        parentId.startsWith("genre_") -> {
                            val genreName = Uri.decode(parentId.removePrefix("genre_"))
                            val enc = Uri.encode(genreName)
                            val genreSongs = index.genresMap[genreName.trim().lowercase()].orEmpty()
                            for (song in genreSongs) {
                                mediaItems.add(createPlayableItem(song, "song_genre_${enc}_${song.id}", isAaBrowser))
                            }
                        }
                        parentId == "favorites" -> {
                            val songs = allSongs.filter { it.isFavorite }
                            for (song in songs) {
                                mediaItems.add(createPlayableItem(song, "song_favs_${song.id}", isAaBrowser))
                            }
                        }
                        parentId == "playlists" -> {
                            val favSong = allSongs.firstOrNull { it.isFavorite }
                            mediaItems.add(
                                createBrowsableItem(
                                    mediaId = "favorites",
                                    title = appContext.getString(R.string.tab_favorites),
                                    mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
                                    artworkUri = androidAutoArtworkUri(favSong),
                                )
                            )
                            val playlists = db.playlistDao().getAllPlaylists()
                            for (playlist in playlists) {
                                val firstPlSongId = db.playlistDao().getSongIdsForPlaylist(playlist.id).firstOrNull()
                                val firstPlSong = firstPlSongId?.let { id -> index.songsById[id] }
                                mediaItems.add(
                                    createBrowsableItem(
                                        mediaId = "playlist_${playlist.id}",
                                        title = playlist.name,
                                        mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST,
                                        artworkUri = androidAutoArtworkUri(firstPlSong),
                                    )
                                )
                            }
                        }
                        parentId.startsWith("playlist_") -> {
                            val playlistId = parentId.removePrefix("playlist_").toLongOrNull()
                            if (playlistId != null) {
                                val songIds = db.playlistDao().getSongIdsForPlaylist(playlistId)
                                val playlistSongs = songIds.mapNotNull { id -> index.songsById[id] }
                                for (song in playlistSongs) {
                                    mediaItems.add(createPlayableItem(song, "song_playlist_${playlistId}_${song.id}", isAaBrowser))
                                }
                            }
                        }
                    }
                } catch (e: Throwable) {
                    e.printStackTrace()
                }
                val paged = paginate(mediaItems, page, pageSize)
                val elapsedMs = android.os.SystemClock.elapsedRealtime() - startElapsed
                Log.d("AndroidAutoBrowse", "onGetChildren($parentId, page=$page) -> ${paged.size}/${mediaItems.size} items in ${elapsedMs}ms (cacheHit=$cacheHit)")
                LibraryResult.ofItemList(ImmutableList.copyOf(paged), params)
            }.asListenableFuture()
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> {
            val isAaBrowser = isCarBrowser(session, browser)
            val cacheKey = "$isAaBrowser:$query"
            return serviceScope.async(Dispatchers.IO) {
                val results = buildSearchResults(query, isAaBrowser)
                synchronized(autoSearchCache) {
                    if (autoSearchCache.size > 16) {
                        autoSearchCache.remove(autoSearchCache.keys.first())
                    }
                    autoSearchCache[cacheKey] = results
                }
                session.notifySearchResultChanged(browser, query, results.size, params)
                LibraryResult.ofVoid(params)
            }.asListenableFuture()
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val isAaBrowser = isCarBrowser(session, browser)
            val cacheKey = "$isAaBrowser:$query"
            return serviceScope.async(Dispatchers.IO) {
                val cached = synchronized(autoSearchCache) { autoSearchCache[cacheKey] }
                val allResults = cached ?: buildSearchResults(query, isAaBrowser)
                val paged = paginate(allResults, page, pageSize)
                LibraryResult.ofItemList(ImmutableList.copyOf(paged), params)
            }.asListenableFuture()
        }

        private suspend fun buildSearchResults(query: String, includeQualityBadge: Boolean): List<MediaItem> {
            val allSongs = loadAndroidAutoSongs()
            val q = MusicService.normalizeVoiceQuery(query)
            if (q.isEmpty()) return emptyList()
            val out = mutableListOf<MediaItem>()

            allSongs.filter {
                CharsetUtils.normalizeForSearch(it.title).contains(q) ||
                    CharsetUtils.normalizeForSearch(it.artist).contains(q) ||
                    (it.albumArtist?.let { aa -> CharsetUtils.normalizeForSearch(aa).contains(q) } == true) ||
                    CharsetUtils.normalizeForSearch(it.album).contains(q) ||
                    (it.genre?.let { g -> CharsetUtils.normalizeForSearch(g).contains(q) } == true) ||
                    CharsetUtils.normalizeForSearch(it.folderName).contains(q)
            }.take(50).forEach { song ->
                out.add(createPlayableItem(song, "song_search_${song.id}", includeQualityBadge))
            }

            allSongs.map { it.album.trim() }
                .distinctBy { it.lowercase() }
                .filter { it.isNotBlank() && CharsetUtils.normalizeForSearch(it).contains(q) }
                .take(15)
                .forEach { albumName ->
                    val first = allSongs.firstOrNull { it.album.trim().equals(albumName, ignoreCase = true) }
                    out.add(
                        createBrowsableItem(
                            mediaId = "album_${Uri.encode(albumName)}",
                            title = albumName,
                            mediaType = MediaMetadata.MEDIA_TYPE_ALBUM,
                            subtitle = first?.artist,
                            artworkUri = androidAutoArtworkUri(first),
                        )
                    )
                }

            allSongs.map { it.artist.trim() }
                .distinctBy { it.lowercase() }
                .filter { it.isNotBlank() && CharsetUtils.normalizeForSearch(it).contains(q) }
                .take(15)
                .forEach { artistName ->
                    val first = allSongs.firstOrNull { it.artist.trim().equals(artistName, ignoreCase = true) }
                    out.add(
                        createBrowsableItem(
                            mediaId = "artist_${Uri.encode(artistName)}",
                            title = artistName,
                            mediaType = MediaMetadata.MEDIA_TYPE_ARTIST,
                            artworkUri = androidAutoArtworkUri(first),
                        )
                    )
                }
            return out
        }

        override fun onSetMediaItems(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val targetItem = mediaItems.getOrNull(startIndex) ?: mediaItems.firstOrNull()
            val searchQuery = targetItem?.requestMetadata?.searchQuery
            if (!searchQuery.isNullOrBlank()) {
                handleVoiceSearchPlayback(searchQuery)
            } else if (targetItem != null && targetItem.mediaId.isNotBlank()) {
                handlePlayMediaId(targetItem.mediaId)
            }
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs)
            )
        }

        override fun onAddMediaItems(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> {
            val targetItem = mediaItems.firstOrNull()
            val searchQuery = targetItem?.requestMetadata?.searchQuery
            if (!searchQuery.isNullOrBlank()) {
                handleVoiceSearchPlayback(searchQuery)
            } else if (targetItem != null && targetItem.mediaId.isNotBlank()) {
                handlePlayMediaId(targetItem.mediaId)
            }
            return Futures.immediateFuture(mediaItems)
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            return serviceScope.async(Dispatchers.IO) {
                val pm = PlaybackManager.getInstance(appContext)
                val allSongs = loadAndroidAutoSongs()
                if (!pm.stateRestored && pm.currentSong == null) {
                    withContext(Dispatchers.Main) {
                        pm.restorePlaybackState(allSongs)
                    }
                }
                val saved = pm.playbackStateSaver.restore()
                val queue = if (pm.activePlaylist.isNotEmpty()) {
                    pm.activePlaylist
                } else {
                    val savedIds = saved?.queueIds.orEmpty()
                    val resolved = savedIds.mapNotNull { id -> allSongs.find { it.id == id } }
                    if (resolved.isNotEmpty()) resolved else listOfNotNull(pm.currentSong ?: saved?.savedSong ?: allSongs.firstOrNull())
                }
                val targetSong = pm.currentSong ?: saved?.savedSong ?: queue.firstOrNull()
                val startIdx = if (targetSong != null) queue.indexOfFirst { it.id == targetSong.id }.coerceAtLeast(0) else 0
                val startPos = saved?.playbackPositionMs?.coerceAtLeast(0L) ?: 0L
                val isAaController = isCarBrowser(mediaSession, controller)
                val items = queue.map { createPlayableItem(it, includeQualityBadge = isAaController) }
                if (isForPlayback && targetSong != null) {
                    withContext(Dispatchers.Main) {
                        pm.play(targetSong, queue, saved?.playlistId, playlistName = saved?.playlistName, category = saved?.playlistCategory)
                    }
                }
                MediaSession.MediaItemsWithStartPosition(items, startIdx, startPos)
            }.asListenableFuture()
        }

        override fun onSetRating(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            rating: Rating,
        ): ListenableFuture<SessionResult> {
            return handleRatingChange(mediaId = null, rating = rating)
        }

        override fun onSetRating(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaId: String,
            rating: Rating,
        ): ListenableFuture<SessionResult> {
            return handleRatingChange(mediaId = mediaId, rating = rating)
        }

        private fun handleRatingChange(mediaId: String?, rating: Rating): ListenableFuture<SessionResult> {
            val heart = (rating as? HeartRating)?.isHeart ?: return Futures.immediateFuture(
                SessionResult(SessionError.ERROR_NOT_SUPPORTED)
            )
            return serviceScope.async {
                val pm = PlaybackManager.getInstance(appContext)
                val targetId = mediaId?.let { MusicService.extractSongIdFromMediaId(it) }
                val allSongs = loadAndroidAutoSongs()
                val targetSong = if (targetId != null) {
                    allSongs.find { it.id == targetId } ?: pm.currentSong
                } else {
                    pm.currentSong
                }
                if (targetSong != null && targetSong.isFavorite != heart) {
                    withContext(Dispatchers.Main) {
                        pm.toggleFavorite(targetSong) { updated ->
                            MusicProvider(appContext).updateSongInCache(updated)
                            onShowNotification(updated, isPlaying())
                            onUpdatePlaybackState()
                        }
                    }
                }
                SessionResult(SessionResult.RESULT_SUCCESS)
            }.asListenableFuture()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            val pm = PlaybackManager.getInstance(appContext)
            when (customCommand.customAction) {
                MusicService.ACTION_SHUFFLE -> {
                    pm.toggleShuffle()
                    getCurrentSong()?.let { onShowNotification(it, isPlaying()) }
                    onUpdatePlaybackState()
                }
                MusicService.ACTION_FAVORITE -> {
                    pm.toggleFavorite(onFavoriteToggled = { updatedSong ->
                        val provider = MusicProvider(appContext)
                        provider.updateSongInCache(updatedSong)
                        onShowNotification(updatedSong, isPlaying())
                        onUpdatePlaybackState()
                    })
                }
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onMediaButtonEvent(
            session: MediaSession,
            controllerInfo: MediaSession.ControllerInfo,
            intent: Intent
        ): Boolean {
            val keyEvent = androidx.core.content.IntentCompat.getParcelableExtra(
                intent,
                Intent.EXTRA_KEY_EVENT,
                KeyEvent::class.java
            )
            if (keyEvent != null && onHandleMediaKeyEvent(keyEvent)) {
                return true
            }
            return super.onMediaButtonEvent(session, controllerInfo, intent)
        }

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val isCarController = session.isAutoCompanionController(controller) ||
                session.isAutomotiveController(controller) ||
                MusicService.isAndroidAutoPackage(controller.packageName)
            val isSystemOrAuto = session.isMediaNotificationController(controller) || isCarController
            if (!MusicService.isAllowedController(
                    ownPackage = appContext.packageName,
                    callerPackage = controller.packageName,
                    isTrusted = controller.isTrusted,
                    isSystemOrAutoController = isSystemOrAuto,
                )
            ) {
                Log.w("MusicService", "Rejected unauthorized MediaSession controller: ${controller.packageName} (uid=${controller.uid})")
                return MediaSession.ConnectionResult.reject()
            }
            if (isCarController) {
                val controllerKey = "${controller.packageName}:${controller.uid}:${controller.hashCode()}"
                if (connectedCarControllers.add(controllerKey)) {
                    Handler(Looper.getMainLooper()).post {
                        onApplySmartRoutingAndCarMode()
                        if (settingsManager.isAutoResumeAndroidAutoEnabled) {
                            onScheduleAutoResumeIfEligible("Android Auto connected")
                        }
                    }
                }
            }
            val sessionCommands = MusicService.buildAndroidAutoSessionCommands()
            val customLayout = onBuildCustomLayout()
            val playerCommands = MusicService.buildAndroidAutoPlayerCommands()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                .setAvailableSessionCommands(sessionCommands)
                .setAvailablePlayerCommands(playerCommands)
                .setCustomLayout(customLayout)
                .setMediaButtonPreferences(customLayout)
                .build()
        }

        override fun onDisconnected(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ) {
            val isCarController = session.isAutoCompanionController(controller) ||
                session.isAutomotiveController(controller) ||
                MusicService.isAndroidAutoPackage(controller.packageName)
            if (isCarController) {
                val controllerKey = "${controller.packageName}:${controller.uid}:${controller.hashCode()}"
                if (connectedCarControllers.remove(controllerKey)) {
                    Handler(Looper.getMainLooper()).post { onApplySmartRoutingAndCarMode() }
                }
            }
            super.onDisconnected(session, controller)
        }
    }
}
