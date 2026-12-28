package dev.azagra.music.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.azagra.music.R
import dev.azagra.music.data.Playlist
import dev.azagra.music.tools.Song
import dev.azagra.music.ui.data.Album
import dev.azagra.music.ui.screens.resume.ArtistAlbumsSection
import dev.azagra.music.ui.screens.resume.ArtistAlbumsSectionData
import dev.azagra.music.ui.screens.resume.ArtistItem
import dev.azagra.music.ui.screens.resume.GenreItem
import dev.azagra.music.ui.screens.resume.HeroSection
import dev.azagra.music.ui.screens.resume.PlaylistGridSection
import dev.azagra.music.ui.screens.resume.RecentlyAddedSection
import dev.azagra.music.ui.screens.resume.RecommendationSection
import dev.azagra.music.ui.screens.resume.TopArtistsSection
import dev.azagra.music.ui.screens.resume.TopGenresSection
import dev.azagra.music.ui.viewmodels.MusicViewModel

@Composable
fun HomeScreen(
    viewModel: MusicViewModel,
    allSongs: List<Song>,
    allPlaylists: List<Playlist>,
    bottomPadding: Dp,
    currentSong: Song?,
    isPlaying: Boolean,
    progressProvider: () -> Float = { 0f },
    hasBlurBackground: Boolean = false,
    isDarkTheme: Boolean = false,
    useCustomControlsColor: Boolean = false,
    controlsColorPalette: Int = 0,
    controlsIconStyle: Int = 0,
    isControlsFilled: Boolean = false,
    showBadgesOnMiniPlayer: Boolean = true,
    showIntegratedMiniPlayer: Boolean = true,
    onSongClick: (Song, List<Song>) -> Unit,
    onPlaylistClick: (Playlist) -> Unit,
    onArtistClick: (String) -> Unit,
    onAlbumClick: (Album) -> Unit = {},
    onGenreClick: (String) -> Unit,
    onSeeAllRecommendations: (() -> Unit)? = null,
    onExpandPlayer: () -> Unit,
    onPlayToggle: () -> Unit,
    onNext: () -> Unit = {},
    onPrevious: () -> Unit = {},
    onMiniCoverPositioned: ((Rect) -> Unit)? = null,
) {
    val sUnknownArtist = stringResource(R.string.unknown_artist)

    val fallbackTopArtistName = remember(allSongs, sUnknownArtist) {
        allSongs
            .filter {
                it.artist.isNotBlank() &&
                    !it.artist.equals("<unknown>", ignoreCase = true) &&
                    !it.artist.equals(sUnknownArtist, ignoreCase = true)
            }
            .groupingBy { it.artist.trim() }
            .eachCount()
            .maxByOrNull { it.value }?.key
    }

    val top3Songs = remember(viewModel.topSongStats, allSongs) {
        val byId = allSongs.associateBy { it.id }
        viewModel.topSongStats.mapNotNull { stat ->
            stat.id.removePrefix("SONG_").toLongOrNull()?.let { byId[it] }
        }.take(3)
    }

    val topSong = top3Songs.firstOrNull()

    val artistPlaysMap = remember(viewModel.topArtistStats, viewModel.topSongStats, allSongs, sUnknownArtist) {
        val map = mutableMapOf<String, Long>()
        val byId = allSongs.associateBy { it.id }
        for (stat in viewModel.topSongStats) {
            val sId = stat.id.removePrefix("SONG_").toLongOrNull()
            if (sId != null && stat.playCount > 0) {
                val art = byId[sId]?.artist?.trim()
                if (!art.isNullOrBlank() && !art.equals("<unknown>", ignoreCase = true) && !art.equals(sUnknownArtist, ignoreCase = true)) {
                    map[art] = (map[art] ?: 0L) + stat.playCount
                }
            }
        }
        for (stat in viewModel.topArtistStats) {
            val art = stat.id.removePrefix("ARTIST_").trim()
            if (art.isNotBlank() && !art.equals("<unknown>", ignoreCase = true) && !art.equals(sUnknownArtist, ignoreCase = true) && stat.playCount > 0) {
                map[art] = maxOf(map[art] ?: 0L, stat.playCount)
            }
        }
        map
    }

    val realTopArtistName = remember(artistPlaysMap, viewModel.topArtistStats, fallbackTopArtistName, sUnknownArtist) {
        artistPlaysMap.filter { it.value > 0 }.maxByOrNull { it.value }?.key
            ?: viewModel.topArtistStats.firstOrNull {
                val a = it.id.removePrefix("ARTIST_").trim()
                it.playCount > 0 && a.isNotBlank() && !a.equals("<unknown>", ignoreCase = true) && !a.equals(sUnknownArtist, ignoreCase = true)
            }?.id?.removePrefix("ARTIST_")?.trim()
            ?: fallbackTopArtistName
            ?: sUnknownArtist
    }

    val recommendations = remember(allSongs) {
        val topArtists = allSongs
            .groupingBy { it.artist.trim() }
            .eachCount()
            .toList()
            .sortedByDescending { it.second }
            .take(5)
            .map { it.first }
            .toSet()
        allSongs
            .filter { topArtists.contains(it.artist.trim()) }
            .distinctBy { it.id }
            .shuffled()
            .take(20)
    }

    val topPlaylists = remember(allPlaylists) {
        allPlaylists.take(10)
    }

    val topArtistsList = remember(allSongs, artistPlaysMap, sUnknownArtist) {
        allSongs
            .filter {
                it.artist.isNotBlank() &&
                    !it.artist.equals("<unknown>", ignoreCase = true) &&
                    !it.artist.equals(sUnknownArtist, ignoreCase = true)
            }
            .groupBy { it.artist.trim() }
            .entries
            .map { (artistName, songs) ->
                val playCount: Int = (artistPlaysMap[artistName] ?: songs.size.toLong()).toInt()
                val coverSong = songs.firstOrNull { !it.coverUrl.isNullOrEmpty() || it.albumArtUri != null } ?: songs.firstOrNull()
                val coverStr: String? = coverSong?.coverUrl ?: coverSong?.albumArtUri?.toString()
                ArtistItem(
                    name = artistName,
                    playCount = playCount,
                    coverUrl = coverStr,
                    songs = songs,
                )
            }
            .sortedByDescending { it.playCount }
    }

    val topGenresList = remember(allSongs) {
        allSongs.groupBy { song ->
            val g = song.genre?.trim()
            if (g.isNullOrEmpty() || g.equals("<unknown>", ignoreCase = true) || g.equals("unknown", ignoreCase = true)) {
                "Desconocido"
            } else {
                g
            }
        }.entries.map { (genreName, songs) ->
            val coverSong = songs.firstOrNull { !it.coverUrl.isNullOrEmpty() || it.albumArtUri != null } ?: songs.firstOrNull()
            val coverStr: String? = coverSong?.coverUrl ?: coverSong?.albumArtUri?.toString()
            GenreItem(
                name = genreName,
                songCount = songs.size,
                coverUrl = coverStr,
                songs = songs,
            )
        }.sortedByDescending { it.songCount }
    }

    val recentlyAdded = remember(allSongs) {
        allSongs.sortedByDescending { it.dateAdded }.take(10)
    }

    val topArtistSongs = remember(allSongs, realTopArtistName) {
        allSongs.filter { it.artist.trim().equals(realTopArtistName.trim(), ignoreCase = true) }
    }

    val topGenreStat = viewModel.topGenreStats.firstOrNull()
    val realTopGenreName = remember(topGenreStat, topGenresList) {
        topGenreStat?.id?.removePrefix("GENRE_") ?: (topGenresList.firstOrNull()?.name ?: "")
    }

    val topSongStat = viewModel.topSongStats.firstOrNull()
    val totalPlays = remember(viewModel.topSongStats) {
        viewModel.topSongStats.sumOf { it.playCount }
    }

    LaunchedEffect(allSongs) {
        if (allSongs.isNotEmpty() && viewModel.randomResumeArtistNames.isEmpty()) {
            viewModel.updateRandomResumeArtists(allSongs)
        }
    }

    val randomArtistSections = remember(viewModel.randomResumeArtistNames, allSongs) {
        viewModel.randomResumeArtistNames.mapNotNull { artistName ->
            val songs = allSongs.filter { it.artist.trim().equals(artistName.trim(), ignoreCase = true) }
            val albums = songs
                .filter { it.album.isNotBlank() && !it.album.equals("<unknown>", ignoreCase = true) && !it.album.equals("unknown", ignoreCase = true) }
                .groupBy { it.album.trim() }
                .map { (albumName, albumSongs) ->
                    Album(
                        id = albumName.hashCode().toLong(),
                        name = albumName,
                        artist = artistName,
                        albumArtUri = albumSongs.firstOrNull { it.albumArtUri != null }?.albumArtUri,
                        coverUrl = albumSongs.firstOrNull { !it.coverUrl.isNullOrEmpty() }?.coverUrl,
                        songs = albumSongs.sortedBy { it.title },
                    )
                }
                .sortedBy { it.name.lowercase(java.util.Locale.getDefault()) }
            if (albums.size > 3) {
                val coverSong = songs.firstOrNull { !it.coverUrl.isNullOrEmpty() || it.albumArtUri != null } ?: songs.firstOrNull()
                val coverUrl = coverSong?.coverUrl ?: coverSong?.albumArtUri?.toString()
                ArtistAlbumsSectionData(
                    artistName = artistName,
                    coverUrl = coverUrl,
                    albums = albums,
                )
            } else {
                null
            }
        }.take(3)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 6.dp, bottom = bottomPadding + 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "hero", contentType = "hero") {
            HeroSection(
                currentSong = currentSong,
                isPlaying = isPlaying,
                topArtist = realTopArtistName,
                topArtistSongs = topArtistSongs,
                topSong = topSong,
                topSongPlayCount = topSongStat?.playCount ?: 0L,
                topGenre = realTopGenreName,
                totalPlays = totalPlays,
                onArtistClick = onArtistClick,
                onSongClick = { song -> onSongClick(song, allSongs) },
                onGenreClick = onGenreClick,
                hasBlurBackground = false,
                isDarkTheme = isDarkTheme,
                useCustomControlsColor = useCustomControlsColor,
                controlsColorPalette = controlsColorPalette,
                controlsIconStyle = controlsIconStyle,
                isControlsFilled = isControlsFilled,
                showBadges = showBadgesOnMiniPlayer,
                showIntegratedMiniPlayer = showIntegratedMiniPlayer,
                progressProvider = progressProvider,
                onContinueListening = onExpandPlayer,
                onPlayToggle = onPlayToggle,
                onNext = onNext,
                onPrevious = onPrevious,
                onMiniCoverPositioned = onMiniCoverPositioned,
            )
        }

        if (recommendations.isNotEmpty()) {
            item(key = "recommendations", contentType = "recommendations") {
                RecommendationSection(
                    title = stringResource(R.string.resume_recommendations),
                    songs = recommendations,
                    hasBlurBackground = false,
                    isDarkTheme = isDarkTheme,
                    useCustomControlsColor = useCustomControlsColor,
                    controlsColorPalette = controlsColorPalette,
                    onSeeAllClick = onSeeAllRecommendations,
                    onSongClick = { song -> onSongClick(song, allSongs) },
                )
            }
        }

        if (topArtistsList.isNotEmpty()) {
            item(key = "popular_artists", contentType = "popular_artists") {
                TopArtistsSection(
                    artists = topArtistsList,
                    hasBlurBackground = false,
                    onArtistClick = onArtistClick,
                )
            }
        }

        if (randomArtistSections.isNotEmpty()) {
            items(
                items = randomArtistSections,
                key = { "artist_albums_${it.artistName}" },
                contentType = { "artist_albums" },
            ) { section ->
                ArtistAlbumsSection(
                    section = section,
                    currentSong = currentSong,
                    hasBlurBackground = false,
                    onArtistClick = onArtistClick,
                    onAlbumClick = onAlbumClick,
                )
            }
        }

        if (topPlaylists.isNotEmpty()) {
            item(key = "playlists", contentType = "playlists") {
                PlaylistGridSection(
                    viewModel = viewModel,
                    playlists = topPlaylists,
                    hasBlurBackground = false,
                    onPlaylistClick = onPlaylistClick,
                )
            }
        }

        if (topGenresList.isNotEmpty()) {
            item(key = "genres", contentType = "genres") {
                TopGenresSection(
                    genres = topGenresList,
                    hasBlurBackground = false,
                    onGenreClick = onGenreClick,
                )
            }
        }

        if (recentlyAdded.isNotEmpty()) {
            item(key = "recently_added", contentType = "recently_added") {
                RecentlyAddedSection(
                    songs = recentlyAdded,
                    hasBlurBackground = false,
                    onSongClick = { song -> onSongClick(song, allSongs) },
                )
            }
        }
    }
}

@Composable
@Deprecated("Use HomeScreen instead", ReplaceWith("HomeScreen(viewModel, allSongs, allPlaylists, bottomPadding, currentSong, isPlaying, progressProvider, hasBlurBackground, isDarkTheme, useCustomControlsColor, controlsColorPalette, controlsIconStyle, isControlsFilled, showBadgesOnMiniPlayer, showIntegratedMiniPlayer, onSongClick, onPlaylistClick, onArtistClick, onAlbumClick, onGenreClick, onSeeAllRecommendations, onExpandPlayer, onPlayToggle, onNext, onPrevious, onMiniCoverPositioned)"))
fun ResumeScreen(
    viewModel: MusicViewModel,
    allSongs: List<Song>,
    allPlaylists: List<Playlist>,
    bottomPadding: Dp,
    currentSong: Song?,
    isPlaying: Boolean,
    playbackProgress: Float = 0f,
    hasBlurBackground: Boolean = false,
    isDarkTheme: Boolean = false,
    useCustomControlsColor: Boolean = false,
    controlsColorPalette: Int = 0,
    onSongClick: (Song, List<Song>) -> Unit,
    onPlaylistClick: (Playlist) -> Unit,
    onArtistClick: (String) -> Unit,
    onAlbumClick: (Album) -> Unit = {},
    onGenreClick: (String) -> Unit,
    onExpandPlayer: () -> Unit,
    onPlayToggle: () -> Unit,
) = HomeScreen(
    viewModel = viewModel,
    allSongs = allSongs,
    allPlaylists = allPlaylists,
    bottomPadding = bottomPadding,
    currentSong = currentSong,
    isPlaying = isPlaying,
    progressProvider = { playbackProgress },
    hasBlurBackground = hasBlurBackground,
    isDarkTheme = isDarkTheme,
    useCustomControlsColor = useCustomControlsColor,
    controlsColorPalette = controlsColorPalette,
    onSongClick = onSongClick,
    onPlaylistClick = onPlaylistClick,
    onArtistClick = onArtistClick,
    onAlbumClick = onAlbumClick,
    onGenreClick = onGenreClick,
    onExpandPlayer = onExpandPlayer,
    onPlayToggle = onPlayToggle,
)
