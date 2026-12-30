package dev.azagra.music.ui.activities
import dev.azagra.music.core.ChangelogManager
import dev.azagra.music.tools.MusicService
import dev.azagra.music.library.SongResolver
import dev.azagra.music.tools.toArtwork
import android.Manifest
import dev.azagra.music.core.runSafeUnit
import android.content.ContentUris
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.net.Uri
import android.widget.Toast
import android.app.Activity
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.IntentSenderRequest
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.azagra.music.ui.viewmodels.MusicViewModel
import dev.azagra.music.data.Playlist
import dev.azagra.music.tools.*
import dev.azagra.music.ui.components.FastScrollbar
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import dev.azagra.music.R
import dev.azagra.music.ui.theme.getControlsPrimaryColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.animation.Crossfade
import androidx.compose.animation.graphics.ExperimentalAnimationGraphicsApi
import androidx.compose.animation.graphics.res.animatedVectorResource
import androidx.compose.animation.graphics.res.rememberAnimatedVectorPainter
import androidx.compose.animation.graphics.vector.AnimatedImageVector
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import dev.azagra.music.ui.components.SongGridItem
import dev.azagra.music.ui.components.HeaderSurface
import dev.azagra.music.ui.components.rememberBlurSheetColors
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.zIndex
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistAddCheck
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.collectAsState
import dev.azagra.music.library.CategoryCoverManager
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.PopupProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import coil3.compose.AsyncImage

import dev.azagra.music.library.MusicProvider
import dev.azagra.music.tools.PlaybackManager
import dev.azagra.music.tools.SettingsManager
import dev.azagra.music.tools.Song
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import dev.azagra.music.library.MetadataManager
import dev.azagra.music.ui.theme.MusicTheme
import dev.azagra.music.ui.theme.nextAppThemeState
import dev.azagra.music.ui.utils.*
import dev.azagra.music.ui.components.*
import dev.azagra.music.ui.player.*
import dev.azagra.music.ui.sheets.*
import dev.azagra.music.ui.screens.OnboardingScreen
import dev.azagra.music.ui.data.*
import dev.azagra.music.ui.playlist.*
import dev.azagra.music.ui.search.*
import dev.azagra.music.ui.screens.*
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.crossfade
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : AppCompatActivity() {
    companion object {
        const val ACTION_VIEW_PLAYLISTS = "dev.azagra.music.ACTION_VIEW_PLAYLISTS"
        const val EXTRA_EXPAND_PLAYER = "dev.azagra.music.EXTRA_EXPAND_PLAYER"
        const val EXTRA_OPEN_ADD_TO_PLAYLIST = "dev.azagra.music.EXTRA_OPEN_ADD_TO_PLAYLIST"
        const val EXTRA_OPEN_AUDIO_OUTPUT = "dev.azagra.music.EXTRA_OPEN_AUDIO_OUTPUT"
        internal val pendingOpenAddToPlaylist = mutableStateOf(false)
    }

    private var shortcutFolder = mutableStateOf<String?>(null)
    private var pendingExpandPlayer = mutableStateOf(false)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun openCastOrAudioOutputPicker() {
        val openedCast = runCatching {
            val castIntent = Intent(android.provider.Settings.ACTION_CAST_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (castIntent.resolveActivity(packageManager) != null) {
                startActivity(castIntent)
                true
            } else {
                false
            }
        }.getOrDefault(false)

        if (!openedCast) {
            runSafeUnit("MainActivity", "openAudioSettingsFallback") {
                startActivity(Intent(this, AudioSettingsActivity::class.java))
            }
        }
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == ACTION_VIEW_PLAYLISTS) {
            shortcutFolder.value = "PLAYLISTS"
        }
        if (intent?.getBooleanExtra(EXTRA_EXPAND_PLAYER, false) == true) {
            pendingExpandPlayer.value = true
        }
        if (intent?.getBooleanExtra(EXTRA_OPEN_ADD_TO_PLAYLIST, false) == true) {
            pendingOpenAddToPlaylist.value = true
        }
        if (intent?.getBooleanExtra(EXTRA_OPEN_AUDIO_OUTPUT, false) == true) {
            intent.removeExtra(EXTRA_OPEN_AUDIO_OUTPUT)
            openCastOrAudioOutputPicker()
        }
        if (intent?.action == Intent.ACTION_VIEW) {
            val uri = intent.data ?: intent.clipData?.let { if (it.itemCount > 0) it.getItemAt(0).uri else null }
            if (uri != null) {
                runSafeUnit("MainActivity", "grantUriPermission") {
                    grantUriPermission(packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runSafeUnit("MainActivity", "takePersistableUriPermission") {
                    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                lifecycleScope.launch(Dispatchers.IO) {
                    try {
                        val song = SongResolver.resolveSongFromUri(this@MainActivity, uri)
                        if (song != null) {
                            val resolved = SongResolver.resolvePlaybackQueue(this@MainActivity, song)
                            withContext(Dispatchers.Main) {
                                PlaybackManager.getInstance(this@MainActivity).play(
                                    resolved.song,
                                    resolved.queue,
                                    resolved.playlistId,
                                    playlistName = resolved.playlistName,
                                    category = resolved.playlistName
                                )
                                pendingExpandPlayer.value = true
                            }
                        }
                    } catch (e: Throwable) {
                        e.printStackTrace()
                    }
                }
            }
        }
    }

    private fun requestHighRefreshRateDisplayMode() {
        val currentDisplay = display ?: return
        val supportedModes = currentDisplay.supportedModes ?: return
        val activeMode = currentDisplay.mode ?: return
        val bestMode = supportedModes
            .filter {
                it.physicalWidth == activeMode.physicalWidth &&
                    it.physicalHeight == activeMode.physicalHeight
            }
            .maxByOrNull { it.refreshRate }
            ?: return
        val lp = window.attributes
        if (lp.preferredDisplayModeId != bestMode.modeId) {
            lp.preferredDisplayModeId = bestMode.modeId
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                lp.preferredRefreshRate = bestMode.refreshRate
            }
            window.attributes = lp
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            window.frameRateBoostOnTouchEnabled = true
            window.decorView.requestedFrameRate = bestMode.refreshRate
        }
    }

    override fun onResume() {
        super.onResume()
        requestHighRefreshRateDisplayMode()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestHighRefreshRateDisplayMode()
        handleIntent(intent)
        val settingsManager = SettingsManager.getInstance(this)
        val initialPlaybackManager = PlaybackManager.getInstance(this)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
        setContent {
            val context = LocalContext.current
            val resources = LocalResources.current
            val settingsManager = SettingsManager.getInstance(context)
            val musicViewModel: MusicViewModel = viewModel()
            val playbackManager = remember { initialPlaybackManager }

            // Stable Tab IDs
            val TAB_HOME = "HOME"
            val TAB_RESUME = "HOME"
            val TAB_MIXES = "MIXES"
            val TAB_ALL = "ALL"
            val TAB_FAVORITES = "FAVORITES"
            val TAB_ALBUMS = "ALBUMS"
            val TAB_ARTISTS = "ARTISTS"
            val TAB_PLAYLISTS = "PLAYLISTS"
            val TAB_FOLDERS = "FOLDERS"

            // LIFTED STRINGS
            val sTabHome = stringResource(R.string.tab_home)
            val sTabResume = sTabHome
            val sTabMixes = stringResource(R.string.tab_mixes)
            val sTabAll = stringResource(R.string.tab_all)
            val sTabFavorites = stringResource(R.string.tab_favorites)
            val sTabFolders = stringResource(R.string.tab_folders)
            val sTabAlbums = stringResource(R.string.tab_albums_real)
            val sTabArtists = stringResource(R.string.tab_artists)
            val sTabPlaylists = stringResource(R.string.playlists)

            // LIFTED STATES & LOGIC
            var showOnboarding by remember { mutableStateOf(settingsManager.isFirstRun) }
            var useCustomColors by remember { mutableStateOf(settingsManager.useCustomColors) }
            var customColorPalette by remember { mutableIntStateOf(settingsManager.customColorPalette) }
            var useAmoledPitchBlack by remember { mutableStateOf(settingsManager.useAmoledPitchBlack) }
            var isSectionCustomizationEnabled by remember { mutableStateOf(settingsManager.isSectionCustomizationEnabled) }
            var hiddenSectionTabs by remember { mutableStateOf(settingsManager.hiddenSectionTabs) }
            var showAiSection by remember { mutableStateOf(settingsManager.showAiSection) }
            var keepScreenOn by remember { mutableStateOf(settingsManager.keepScreenOn) }
            var isFullscreenModeEnabled by remember { mutableStateOf(settingsManager.isFullscreenModeEnabled) }

            LaunchedEffect(keepScreenOn) {
                if (keepScreenOn) {
                    window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            LaunchedEffect(isFullscreenModeEnabled) {
                val controller = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                if (isFullscreenModeEnabled) {
                    controller.systemBarsBehavior =
                        androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    controller.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                } else {
                    controller.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                }
            }

            LaunchedEffect(musicViewModel.providerError) {
                musicViewModel.providerError?.let { err ->
                    Toast.makeText(context, resources.getString(R.string.connection_failed, err), Toast.LENGTH_LONG).show()
                    musicViewModel.dismissProviderError()
                }
            }

            if (showOnboarding) {
                MusicTheme(
                    darkTheme = isSystemInDarkTheme(),
                    useCustomColors = useCustomColors,
                    customColorPalette = customColorPalette,
                    useAmoledPitchBlack = useAmoledPitchBlack
                ) {
                    OnboardingScreen(onStartClick = {
                        settingsManager.isFirstRun = false
                        settingsManager.lastKnownVersionCode = dev.azagra.music.BuildConfig.VERSION_CODE
                        settingsManager.lastKnownVersionName = dev.azagra.music.BuildConfig.VERSION_NAME
                        showOnboarding = false
                    })
                }
                return@setContent
            }

            val rawAllSongs = remember(
                musicViewModel.filteredSongs,
                settingsManager.hiddenSongIds,
                settingsManager.hiddenSongPaths,
                settingsManager.isFilterDurationEnabled,
                settingsManager.filterMinDurationSeconds
            ) {
                musicViewModel.filteredSongs
            }
            val initialFolder = remember {
                val savedDefault = settingsManager.defaultSectionTab
                val resolved = if (savedDefault == "RESUME") "HOME" else savedDefault
                if (resolved.isNotEmpty()) resolved else TAB_HOME
            }
            var selectedFolder by rememberSaveable { mutableStateOf(initialFolder) }
            var defaultSectionTab by remember {
                val def = settingsManager.defaultSectionTab
                mutableStateOf(if (def == "RESUME") "HOME" else def)
            }
            
            // Handle Shortcut Navigation
            LaunchedEffect(shortcutFolder.value) {
                shortcutFolder.value?.let {
                    selectedFolder = it
                    shortcutFolder.value = null
                }
            }
            
            var showFolderSheet by remember { mutableStateOf(false) }
            val hiddenFolders = remember { mutableStateOf(settingsManager.hiddenFolders) }
            
            // Sync hidden folders when songs update (e.g. initial scan)
            LaunchedEffect(rawAllSongs) {
                hiddenFolders.value = settingsManager.hiddenFolders
            }

            // Restore playback state once songs are loaded
            LaunchedEffect(musicViewModel.allSongs) {
                if (musicViewModel.allSongs.isNotEmpty()) {
                    try {
                        if (!playbackManager.stateRestored && !playbackManager.isPlaying && playbackManager.currentSong == null) {
                            playbackManager.restorePlaybackState(musicViewModel.allSongs)
                        } else if (playbackManager.activePlaylist.size <= 1 && playbackManager.currentSong != null && !playbackManager.isPlaying) {
                            playbackManager.restorePlaybackState(musicViewModel.allSongs)
                        }
                    } catch (e: Exception) {
                        android.util.Log.e("MainActivity", "Failed to restore playback state in LaunchedEffect", e)
                    }
                }
            }

            // Sync favorite status from external sources (notification, system media)
            LaunchedEffect(Unit) {
                playbackManager.favoriteChanged.collect { (songId, isFavorite) ->
                    musicViewModel.syncFavoriteStatusInMemory(songId, isFavorite)
                }
            }
            
            val currentSong = playbackManager.currentSong
            val isPlaying = playbackManager.isPlaying
            var isPlayerExpanded by rememberSaveable { mutableStateOf(pendingExpandPlayer.value) }
            val playbackProgressState = remember { mutableFloatStateOf(playbackManager.getProgress()) }

            LaunchedEffect(pendingExpandPlayer.value) {
                if (pendingExpandPlayer.value) {
                    isPlayerExpanded = true
                    pendingExpandPlayer.value = false
                }
            }

            var coverShape by remember { mutableIntStateOf(settingsManager.coverShape) }
            var coverScale by remember { mutableFloatStateOf(settingsManager.coverScale) }
            var coverSpin by remember { mutableStateOf(settingsManager.coverSpin) }
            var coverVinylEffect by remember { mutableStateOf(settingsManager.coverVinylEffect) }

            var controlsIconStyle by remember { mutableIntStateOf(settingsManager.controlsIconStyle) }
            var isControlsFilled by remember { mutableStateOf(settingsManager.isControlsFilled) }
            var useCustomControlsColor by remember { mutableStateOf(settingsManager.useCustomControlsColor) }
            var controlsColorPalette by remember { mutableIntStateOf(settingsManager.controlsColorPalette) }
            var isPlayerGradientBackgroundEnabled by remember { mutableStateOf(settingsManager.isPlayerGradientBackgroundEnabled) }

            LaunchedEffect(currentSong, isPlayerExpanded) {
                if (currentSong == null && isPlayerExpanded) {
                    isPlayerExpanded = false
                }
            }

            // Permissions logic lifted
            val essentialPermissions = remember {
                listOf(Manifest.permission.READ_MEDIA_AUDIO)
            }

            var hasPermission by remember {
                mutableStateOf(essentialPermissions.all { 
                    ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED 
                })
            }

            val launcher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) { permissions ->
                val granted = essentialPermissions.all { permissions[it] == true }
                hasPermission = granted
                if (granted) musicViewModel.loadSongs()
                else Toast.makeText(context, resources.getString(R.string.permission_required), Toast.LENGTH_SHORT).show()
            }

            val recordAudioLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                if (granted) {
                    playbackManager.startVisualizer()
                }
            }

            LaunchedEffect(hasPermission) {
                if (hasPermission) {
                    musicViewModel.loadSongs()
                } else {
                    launcher.launch(essentialPermissions.toTypedArray())
                }
            }

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_PAUSE) {
                        playbackManager.savePlaybackState()
                    }
                    if (event == Lifecycle.Event.ON_RESUME) {
                        useCustomColors = settingsManager.useCustomColors
                        customColorPalette = settingsManager.customColorPalette
                        useAmoledPitchBlack = settingsManager.useAmoledPitchBlack
                        coverShape = settingsManager.coverShape
                        coverScale = settingsManager.coverScale
                        coverSpin = settingsManager.coverSpin
                        coverVinylEffect = settingsManager.coverVinylEffect
                        controlsIconStyle = settingsManager.controlsIconStyle
                        isControlsFilled = settingsManager.isControlsFilled
                        useCustomControlsColor = settingsManager.useCustomControlsColor
                        controlsColorPalette = settingsManager.controlsColorPalette
                        isPlayerGradientBackgroundEnabled = settingsManager.isPlayerGradientBackgroundEnabled
                        isSectionCustomizationEnabled = settingsManager.isSectionCustomizationEnabled
                        hiddenSectionTabs = settingsManager.hiddenSectionTabs
                        showAiSection = settingsManager.showAiSection
                        keepScreenOn = settingsManager.keepScreenOn
                        isFullscreenModeEnabled = settingsManager.isFullscreenModeEnabled
                        if (hasPermission) {
                            musicViewModel.loadSongs()
                            musicViewModel.loadPlaylists()
                        }
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            // Sync Progress only while Activity is visible (STARTED) so screen-off / background
            // playback does not wake the main thread every 500 ms or trigger Compose recompositions.
            LaunchedEffect(isPlaying, lifecycleOwner) {
                if (isPlaying) {
                    lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                        var saveCounter = 0
                        while (isPlaying) {
                            playbackProgressState.floatValue = playbackManager.getProgress()
                            saveCounter++
                            if (saveCounter >= 60) { // Save position every ~30 s while visible
                                saveCounter = 0
                                playbackManager.savePlaybackState(wasPlaying = true)
                            }
                            kotlinx.coroutines.delay(500)
                        }
                    }
                } else {
                    // Only reset progress when the queue actually ended, not on user pause
                    if (playbackManager.isQueueFinished) {
                        playbackProgressState.floatValue = 0f
                    }
                }
            }
            // Sync Visualizer when permission or playback state changes
            LaunchedEffect(isPlaying, isPlayerExpanded) {
                val hasAudioPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                val visualizerNeeded = playbackManager.isMiniPlayerVisualizerEnabled || (isPlayerExpanded && playbackManager.isFullPlayerVisualizerEnabled)
                if (hasAudioPermission && isPlaying && visualizerNeeded) {
                    playbackManager.startVisualizer()
                } else if (!isPlaying || !visualizerNeeded) {
                    playbackManager.stopVisualizer()
                }
            }

            // Derivations (Reactive)
            val allFolders = remember(rawAllSongs) {
                rawAllSongs.map { it.folderName }.distinct().sorted()
            }
            val allAlbumsList = remember(rawAllSongs) {
                rawAllSongs.map { it.album }.distinct().sorted()
            }
            val visibleFolders = remember(allFolders, hiddenFolders.value) {
                allFolders.filter { !hiddenFolders.value.contains(it) }
            }
            val folders = remember(visibleFolders, rawAllSongs, sTabPlaylists, isSectionCustomizationEnabled, hiddenSectionTabs, showAiSection, defaultSectionTab) {
                val hasFavorites = rawAllSongs.any { it.isFavorite }
                val base = mutableListOf("HOME")
                if (showAiSection) base.add("MIXES")
                base.add("ALL")
                base.add("PLAYLISTS")
                if (hasFavorites) base.add("FAVORITES")
                base.add("ALBUMS")
                base.add("ARTISTS")
                base.add("GENRES")
                if (visibleFolders.isNotEmpty()) base.add("FOLDERS")
                if (isSectionCustomizationEnabled) {
                    base.removeAll(hiddenSectionTabs)
                    if ("HOME" !in base && defaultSectionTab != "HOME" && defaultSectionTab != "RESUME") base.add(0, "HOME")
                }
                val effectiveDefault = if (defaultSectionTab == "RESUME") "HOME" else defaultSectionTab
                if (effectiveDefault.isNotEmpty() && effectiveDefault in base) {
                    base.remove(effectiveDefault)
                    base.add(0, effectiveDefault)
                }
                base
            }
            LaunchedEffect(folders) {
                if (selectedFolder !in folders && selectedFolder.isNotEmpty()) {
                    selectedFolder = folders.firstOrNull() ?: TAB_HOME
                }
            }
            val visibleSongs = remember(rawAllSongs, hiddenFolders.value) {
                rawAllSongs.filter { !hiddenFolders.value.contains(it.folderName) }
            }
            val filteredSongs = remember(visibleSongs, selectedFolder) {
                when (selectedFolder) {
                    TAB_HOME, "RESUME", TAB_MIXES, TAB_ALL, TAB_ALBUMS, TAB_ARTISTS, "GENRES" -> visibleSongs
                    TAB_FAVORITES -> visibleSongs.filter { it.isFavorite }
                    else -> visibleSongs.filter { it.folderName == selectedFolder }
                }
            }

            // Theme State (No animation)
            var themeMode by remember { mutableIntStateOf(settingsManager.themeMode) }
            val systemInDarkTheme = isSystemInDarkTheme()
            val targetDarkTheme = when (themeMode) {
                1 -> false // Light
                2 -> true  // Dark
                else -> systemInDarkTheme // Auto
            }

            MusicTheme(
                darkTheme = targetDarkTheme,
                useCustomColors = useCustomColors,
                customColorPalette = customColorPalette,
                useAmoledPitchBlack = useAmoledPitchBlack
            ) {
                MainScreen(
                    themeMode = themeMode,
                    useAmoledPitchBlack = useAmoledPitchBlack,
                    onThemeModeChange = {
                        val (nextMode, nextAmoled) = nextAppThemeState(themeMode, useAmoledPitchBlack)
                        themeMode = nextMode
                        useAmoledPitchBlack = nextAmoled
                        settingsManager.themeMode = nextMode
                        settingsManager.useAmoledPitchBlack = nextAmoled
                    },
                    rawAllSongs = rawAllSongs,
                    filteredSongs = filteredSongs,
                    folders = folders,
                    isSectionCustomizationEnabled = isSectionCustomizationEnabled,
                    allFolders = allFolders,
                    allAlbums = allAlbumsList,
                    selectedFolder = selectedFolder,
                    onSelectedFolderChange = { selectedFolder = it },
                    defaultSectionTab = defaultSectionTab,
                    onDefaultSectionTabChange = { newTab ->
                        defaultSectionTab = newTab
                        settingsManager.defaultSectionTab = newTab
                    },
                    showFolderSheet = showFolderSheet,
                    onShowFolderSheetChange = { showFolderSheet = it },
                    hiddenFolders = hiddenFolders,
                    currentSong = currentSong,
                    onCurrentSongChange = { /* reactive */ },
                    isPlaying = isPlaying,
                    onIsPlayingChange = { /* reactive */ },
                    isPlayerExpanded = isPlayerExpanded,
                    onIsPlayerExpandedChange = { isPlayerExpanded = it },
                    progressProvider = { playbackProgressState.floatValue },
                    onPlaybackProgressChange = { playbackProgressState.floatValue = it },
                    hasPermission = hasPermission,
                    playbackManager = playbackManager,
                    onRefreshSongs = { musicViewModel.refreshLibrary() },
                    musicViewModel = musicViewModel,
                    settingsManager = settingsManager,
                    coverShape = coverShape,
                    coverScale = coverScale,
                    coverSpin = coverSpin,
                    coverVinylEffect = coverVinylEffect,
                    controlsIconStyle = controlsIconStyle,
                    isControlsFilled = isControlsFilled,
                    useCustomControlsColor = useCustomControlsColor,
                    controlsColorPalette = controlsColorPalette,
                    isPlayerGradientBackgroundEnabled = isPlayerGradientBackgroundEnabled,
                    onRequestAudioPermission = { recordAudioLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                )

            }
        }
    }

    override fun onDestroy() {
        val settingsManager = SettingsManager.getInstance(this)
        if (settingsManager.stopOnTaskRemoved && isFinishing) {
            val pm = PlaybackManager.getInstance(this)
            pm.pause()
            val intent = Intent(this, MusicService::class.java).apply {
                action = MusicService.ACTION_DISMISS
            }
            startService(intent)
        }
        super.onDestroy()
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MainScreen(
    themeMode: Int,
    useAmoledPitchBlack: Boolean,
    onThemeModeChange: () -> Unit,
    rawAllSongs: List<Song>,
    filteredSongs: List<Song>,
    folders: List<String>,
    isSectionCustomizationEnabled: Boolean,
    allFolders: List<String>,
    allAlbums: List<String>,
    selectedFolder: String,
    onSelectedFolderChange: (String) -> Unit,
    defaultSectionTab: String = "",
    onDefaultSectionTabChange: (String) -> Unit = {},
    showFolderSheet: Boolean,
    onShowFolderSheetChange: (Boolean) -> Unit,
    hiddenFolders: MutableState<Set<String>>,
    currentSong: Song?,
    onCurrentSongChange: (Song?) -> Unit,
    isPlaying: Boolean,
    onIsPlayingChange: (Boolean) -> Unit,
    isPlayerExpanded: Boolean,
    onIsPlayerExpandedChange: (Boolean) -> Unit,
    progressProvider: () -> Float,
    onPlaybackProgressChange: (Float) -> Unit,
    hasPermission: Boolean,
    playbackManager: PlaybackManager,
    onRefreshSongs: () -> Unit,
    musicViewModel: dev.azagra.music.ui.viewmodels.MusicViewModel,
    settingsManager: SettingsManager,
    coverShape: Int,
    coverScale: Float,
    coverSpin: Boolean,
    coverVinylEffect: Boolean,
    controlsIconStyle: Int,
    isControlsFilled: Boolean,
    useCustomControlsColor: Boolean,
    controlsColorPalette: Int,
    isPlayerGradientBackgroundEnabled: Boolean = false,
    onRequestAudioPermission: () -> Unit
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val activeRouteState = rememberActiveAudioRouteState(playbackManager)
    var showAudioRouteSheet by remember { mutableStateOf(false) }
    var activeNavTab by rememberSaveable { mutableStateOf("HOME") }
    var selectedPlaylist by remember { mutableStateOf<dev.azagra.music.data.Playlist?>(null) }
    var selectedAlbum by remember { mutableStateOf<Album?>(null) }
    var selectedFolderItem by remember { mutableStateOf<String?>(null) }
    val isDetailOpen = selectedPlaylist != null || selectedAlbum != null || selectedFolderItem != null
    val bottomPadding = if (currentSong != null && (activeNavTab != "HOME" || isDetailOpen)) {
        bottomInset + 172.dp
    } else {
        bottomInset + 96.dp
    }
    var miniCoverBounds by remember { mutableStateOf<Rect?>(null) }
    val playerExpansionFraction = remember { Animatable(if (isPlayerExpanded) 1f else 0f) }

    LaunchedEffect(isPlayerExpanded) {
        val target = if (isPlayerExpanded) 1f else 0f
        if (playerExpansionFraction.targetValue != target) {
            val spec = if (target == 1f) {
                tween<Float>(durationMillis = 380, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))
            } else {
                tween<Float>(durationMillis = 320, easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f))
            }
            playerExpansionFraction.animateTo(
                targetValue = target,
                animationSpec = spec
            )
        }
    }
    val isBitrateOnPlayer = remember { mutableStateOf(settingsManager.isBitrateOnPlayer) }
    val stopOnTaskRemovedSetting = remember { mutableStateOf(settingsManager.stopOnTaskRemoved) }
    val mainLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(mainLifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isBitrateOnPlayer.value = settingsManager.isBitrateOnPlayer
                stopOnTaskRemovedSetting.value = settingsManager.stopOnTaskRemoved
            }
        }
        mainLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { mainLifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isFullPlayerVisible by remember {
        derivedStateOf { isPlayerExpanded || playerExpansionFraction.value > 0.001f }
    }
    val expansionProgressProvider: () -> Float = remember(playerExpansionFraction) {
        { playerExpansionFraction.value }
    }
    val sTabHome = stringResource(R.string.tab_home)
    val sTabResume = sTabHome
    val sTabMixes = stringResource(R.string.tab_mixes)
    val sTabAll = stringResource(R.string.tab_all)
    val sTabFavorites = stringResource(R.string.tab_favorites)
    val sTabFolders = stringResource(R.string.tab_folders)
    val sTabAlbums = stringResource(R.string.tab_albums_real)
    val sTabArtists = stringResource(R.string.tab_artists)
    val sTabGenres = stringResource(R.string.tab_genres)
    val sTabPlaylists = stringResource(R.string.playlists)

    val visibleFolders = remember(allFolders, hiddenFolders.value) {
        allFolders.filter { !hiddenFolders.value.contains(it) }
    }

    var editingSong by remember { mutableStateOf<Song?>(null) }
    var showEditSheet by remember { mutableStateOf(false) }
    var optionsSong by remember { mutableStateOf<Song?>(null) }
    var showOptionsSheet by remember { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }
    var showSectionMenuSheet by remember { mutableStateOf(false) }
    var showMainAddToPlaylistDialog by remember { mutableStateOf(false) }
    LaunchedEffect(MainActivity.pendingOpenAddToPlaylist.value) {
        if (MainActivity.pendingOpenAddToPlaylist.value) {
            showMainAddToPlaylistDialog = true
            MainActivity.pendingOpenAddToPlaylist.value = false
        }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    var showDeleteDialog by remember { mutableStateOf(false) }
    var songToDelete by remember { mutableStateOf<Song?>(null) }
    var pendingDeleteSong by remember { mutableStateOf<Song?>(null) }
    val deleteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val song = pendingDeleteSong
        if (song != null) {
            if (result.resultCode == Activity.RESULT_OK) {
                playbackManager.removeFromQueue(song.id)
                musicViewModel.confirmDeleteAfterPermission(song) {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(
                            message = resources.getString(R.string.song_deleted),
                            duration = SnackbarDuration.Short
                        )
                    }
                }
            } else {
                musicViewModel.undoDeleteSong(song)
            }
        }
        pendingDeleteSong = null
    }
    var showHideDialog by remember { mutableStateOf(false) }
    var songToHide by remember { mutableStateOf<Song?>(null) }
    var undoSecondsRemaining by remember { mutableIntStateOf(0) }
    var undoProgress by remember { mutableFloatStateOf(1f) }
    
    val currentVersionCode = dev.azagra.music.BuildConfig.VERSION_CODE
    val currentVersionName = dev.azagra.music.BuildConfig.VERSION_NAME
    val lastVersionCode = settingsManager.lastKnownVersionCode
    val lastVersionName = settingsManager.lastKnownVersionName

    var showUpdateSheet by remember {
        mutableStateOf(!settingsManager.isFirstRun && lastVersionCode < currentVersionCode)
    }

    val updateChangelog = remember(currentVersionCode) {
        dev.azagra.music.core.ChangelogManager.getChangelog(context, currentVersionCode)
    }
    var availableGitHubRelease by remember { mutableStateOf<dev.azagra.music.core.GitHubReleaseInfo?>(null) }

    LaunchedEffect(showUpdateSheet) {
        if (!showUpdateSheet && dev.azagra.music.BuildConfig.HAS_IN_APP_UPDATER) {
            availableGitHubRelease = dev.azagra.music.core.AppUpdateManager.checkForUpdate(context, force = false)
        }
    }
    
    val isDarkThemeMini = when (themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    val hasBlurBackgroundMini = false
    val listActiveControlsColor = if (useCustomControlsColor) getControlsPrimaryColor(useCustomControlsColor, controlsColorPalette, isDarkThemeMini) else null

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    
    var showMenu by remember { mutableStateOf(false) }
    var isAlbumView by remember { mutableStateOf(settingsManager.albumBrowseMode) }
    var folderHierarchyMode by remember { mutableStateOf(settingsManager.folderHierarchyMode) }
    var tracksViewStyle by remember { mutableIntStateOf(settingsManager.tracksViewStyle) }
    var showSectionHeaders by remember { mutableStateOf(settingsManager.showSectionHeaders) }
    val categoryCoverUpdates by CategoryCoverManager.updates.collectAsStateWithLifecycle()

    val libraryFolders = remember(folders) {
        folders.filter { it != "HOME" && it != "RESUME" }.ifEmpty { listOf("ALL") }
    }
    val pagerState = rememberPagerState(
        pageCount = { libraryFolders.size },
        initialPage = (libraryFolders.indexOf(selectedFolder).coerceAtLeast(0))
    )

    val currentActiveFolder = libraryFolders.getOrNull(pagerState.currentPage) ?: libraryFolders.first()
    var isPagerProgrammaticScroll by remember { mutableStateOf(false) }

    LaunchedEffect(selectedFolder, libraryFolders) {
        if (selectedFolder == "HOME" || selectedFolder == "RESUME") return@LaunchedEffect
        val target = libraryFolders.indexOf(selectedFolder)
        if (target >= 0 && pagerState.currentPage != target) {
            isPagerProgrammaticScroll = true
            pagerState.scrollToPage(target)
            isPagerProgrammaticScroll = false
        }
    }

    LaunchedEffect(pagerState.currentPage, activeNavTab) {
        if (!isPagerProgrammaticScroll && activeNavTab == "LIBRARY") {
            val currentTarget = libraryFolders.getOrNull(pagerState.currentPage)
            if (currentTarget != null && currentTarget != selectedFolder) {
                onSelectedFolderChange(currentTarget)
            }
        }
    }

    val visibleSongs = remember(rawAllSongs, hiddenFolders.value) {
        rawAllSongs.filter { !hiddenFolders.value.contains(it.folderName) }
    }

    val contextId = remember(selectedFolder) {
        when (selectedFolder) {
            "HOME", "RESUME", "ALL", "ALBUMS", "ARTISTS", "GENRES" -> -100L
            "FAVORITES" -> -200L
            else -> selectedFolder.hashCode().toLong()
        }
    }
    val currentSortKey = remember(selectedFolder, selectedPlaylist, selectedAlbum, selectedFolderItem, isAlbumView) {
        when {
            selectedPlaylist != null -> "playlist_${selectedPlaylist?.id}"
            selectedAlbum != null -> {
                if (isAlbumView) "album_${selectedAlbum?.name}"
                else if (selectedFolder == "GENRES") "genre_${selectedAlbum?.name}"
                else "artist_${selectedAlbum?.name}"
            }
            selectedFolderItem != null -> "folder_item_$selectedFolderItem"
            else -> "folder_$selectedFolder"
        }
    }
    val activeContextId = remember(selectedFolder, selectedPlaylist, selectedAlbum, selectedFolderItem) {
        when {
            selectedPlaylist != null -> selectedPlaylist?.id ?: -1L
            selectedAlbum != null -> selectedAlbum?.id ?: -1L
            selectedFolderItem != null -> selectedFolderItem?.hashCode()?.toLong() ?: -1L
            else -> contextId
        }
    }
    var activeSortOption by remember(currentSortKey) {
        mutableStateOf(settingsManager.getSortOption(currentSortKey))
    }
    var activeIsSortAscending by remember(currentSortKey) {
        mutableStateOf(settingsManager.getIsSortAscending(currentSortKey))
    }
    var activeIsCaseSensitive by remember(currentSortKey) {
        mutableStateOf(settingsManager.getIsCaseSensitiveSort(currentSortKey))
    }
    val sortedSongs = remember(filteredSongs, activeSortOption, activeIsSortAscending, activeIsCaseSensitive) {
        playbackManager.getSortedList(filteredSongs, activeSortOption, activeIsSortAscending, activeIsCaseSensitive)
    }

    data class FolderEntry(val name: String, val depth: Int, val isVirtual: Boolean)

    val folderSortOption = if (selectedFolder == "FOLDERS") activeSortOption else settingsManager.getSortOption("folder_FOLDERS")
    val folderSortAscending = if (selectedFolder == "FOLDERS") activeIsSortAscending else settingsManager.getIsSortAscending("folder_FOLDERS")
    val folderCaseSensitive = if (selectedFolder == "FOLDERS") activeIsCaseSensitive else settingsManager.getIsCaseSensitiveSort("folder_FOLDERS")

    val hierarchyEntries = remember(visibleFolders, rawAllSongs, folderHierarchyMode, folderSortOption, folderSortAscending, folderCaseSensitive) {
        val folderComparator: Comparator<String> = when (folderSortOption) {
            "TRACK_COUNT" -> compareBy { folder -> rawAllSongs.count { it.folderName == folder } }
            else -> if (folderCaseSensitive) compareBy { it } else compareBy { it.lowercase(java.util.Locale.getDefault()) }
        }
        val comparator = if (folderSortAscending) folderComparator else folderComparator.reversed()

        if (!folderHierarchyMode) {
            visibleFolders.sortedWith(comparator).map { FolderEntry(it, 0, false) }
        } else {
            val dirMap = visibleFolders.mapNotNull { folder ->
                rawAllSongs.firstOrNull { it.folderName == folder }
                    ?.let { folder to it.path.substringBeforeLast("/") }
            }.toMap()

            val songDirDepths = dirMap.values.map { it.count { c -> c == '/' } }
            val minDepth = if (songDirDepths.isEmpty()) 0 else songDirDepths.min()

            val virtualParents = mutableMapOf<String, String>()
            for ((folder, dir) in dirMap) {
                val depth = dir.count { c -> c == '/' }
                val parentPath = dir.substringBeforeLast("/")
                val parentName = parentPath.substringAfterLast("/")
                if (parentName !in visibleFolders && depth > minDepth) {
                    virtualParents[parentName] = parentPath
                }
            }

            val allNames = dirMap.keys + virtualParents.keys

            val childrenMap = mutableMapOf<String, MutableList<String>>()
            val roots = mutableListOf<String>()

            for ((folder, dir) in dirMap) {
                val parentDir = dir.substringBeforeLast("/")
                val parentName = parentDir.substringAfterLast("/")
                if (parentName in allNames) {
                    childrenMap.getOrPut(parentName) { mutableListOf() }.add(folder)
                } else {
                    roots.add(folder)
                }
            }

            for ((parentName, parentPath) in virtualParents) {
                val grandParentDir = parentPath.substringBeforeLast("/")
                val grandParentName = grandParentDir.substringAfterLast("/")
                if (grandParentName in allNames) {
                    childrenMap.getOrPut(grandParentName) { mutableListOf() }.add(parentName)
                } else {
                    roots.add(parentName)
                }
            }

            val entries = mutableListOf<FolderEntry>()
            fun addEntry(name: String, depth: Int) {
                val isVirtual = name !in visibleFolders
                entries.add(FolderEntry(name, depth, isVirtual))
                childrenMap[name]?.sortedWith(comparator)?.forEach { addEntry(it, depth + 1) }
            }
            roots.sortedWith(comparator).forEach { addEntry(it, 0) }
            visibleFolders.filter { it !in dirMap }.sortedWith(comparator).forEach {
                entries.add(FolderEntry(it, 0, false))
            }
            entries
        }
    }

    val albumSortOption = if (selectedFolder == "ALBUMS") activeSortOption else settingsManager.getSortOption("folder_ALBUMS")
    val albumSortAscending = if (selectedFolder == "ALBUMS") activeIsSortAscending else settingsManager.getIsSortAscending("folder_ALBUMS")
    val albumCaseSensitive = if (selectedFolder == "ALBUMS") activeIsCaseSensitive else settingsManager.getIsCaseSensitiveSort("folder_ALBUMS")

    val albumsList = remember(rawAllSongs, hiddenFolders.value, albumSortOption, albumSortAscending, albumCaseSensitive) {
        val base = rawAllSongs.filter { !hiddenFolders.value.contains(it.folderName) }
            .groupBy { it.album }
            .map { (albumName, songs) ->
                Album(
                    id = albumName.hashCode().toLong(),
                    name = albumName,
                    artist = songs.first().artist,
                    albumArtUri = songs.first().albumArtUri,
                    coverUrl = songs.first().coverUrl,
                    songs = songs.sortedBy { it.title }
                )
            }
        val comparator: Comparator<Album> = when (albumSortOption) {
            "ARTIST" -> if (albumCaseSensitive) compareBy { it.artist } else compareBy { it.artist.lowercase(java.util.Locale.getDefault()) }
            "TRACK_COUNT" -> compareBy { it.songs.size }
            "DATE_ADDED" -> compareBy { it.songs.maxOfOrNull { s -> s.dateAdded } ?: 0L }
            "DURATION" -> compareBy { it.songs.sumOf { s -> s.duration } }
            else -> if (albumCaseSensitive) compareBy { it.name } else compareBy { it.name.lowercase(java.util.Locale.getDefault()) }
        }
        if (albumSortAscending) base.sortedWith(comparator) else base.sortedWith(comparator.reversed())
    }

    val artistSortOption = if (selectedFolder == "ARTISTS") activeSortOption else settingsManager.getSortOption("folder_ARTISTS")
    val artistSortAscending = if (selectedFolder == "ARTISTS") activeIsSortAscending else settingsManager.getIsSortAscending("folder_ARTISTS")
    val artistCaseSensitive = if (selectedFolder == "ARTISTS") activeIsCaseSensitive else settingsManager.getIsCaseSensitiveSort("folder_ARTISTS")

    val artistsList = remember(rawAllSongs, hiddenFolders.value, artistSortOption, artistSortAscending, artistCaseSensitive) {
        val base = rawAllSongs.filter { !hiddenFolders.value.contains(it.folderName) }
            .groupBy { it.artist }
            .map { (artistName, songs) -> 
                Album(
                    id = artistName.hashCode().toLong(),
                    name = artistName, 
                    artist = "", 
                    albumArtUri = songs.first().albumArtUri, 
                    coverUrl = songs.first().coverUrl, 
                    songs = songs.sortedWith(compareBy({ it.album }, { it.title }))
                ) 
            }
        val comparator: Comparator<Album> = when (artistSortOption) {
            "TRACK_COUNT" -> compareBy { it.songs.size }
            "ALBUM_COUNT" -> compareBy { it.songs.map { s -> s.album }.distinct().size }
            else -> if (artistCaseSensitive) compareBy { it.name } else compareBy { it.name.lowercase(java.util.Locale.getDefault()) }
        }
        if (artistSortAscending) base.sortedWith(comparator) else base.sortedWith(comparator.reversed())
    }

    val genreSortOption = if (selectedFolder == "GENRES") activeSortOption else settingsManager.getSortOption("folder_GENRES")
    val genreSortAscending = if (selectedFolder == "GENRES") activeIsSortAscending else settingsManager.getIsSortAscending("folder_GENRES")
    val genreCaseSensitive = if (selectedFolder == "GENRES") activeIsCaseSensitive else settingsManager.getIsCaseSensitiveSort("folder_GENRES")

    val genresList = remember(rawAllSongs, hiddenFolders.value, genreSortOption, genreSortAscending, genreCaseSensitive) {
        val base = rawAllSongs.filter { !hiddenFolders.value.contains(it.folderName) }
            .groupBy {
                val g = it.genre?.trim()
                if (g.isNullOrEmpty() || g.equals("<unknown>", ignoreCase = true) || g.equals("unknown", ignoreCase = true)) {
                    "Desconocido"
                } else {
                    g
                }
            }
            .map { (genreName, songs) ->
                Album(
                    id = genreName.hashCode().toLong(),
                    name = genreName,
                    artist = "",
                    albumArtUri = songs.firstOrNull { it.albumArtUri != null }?.albumArtUri,
                    coverUrl = songs.firstOrNull { it.coverUrl != null }?.coverUrl,
                    songs = songs.sortedWith(compareBy({ it.album }, { it.title }))
                )
            }
        val comparator: Comparator<Album> = when (genreSortOption) {
            "TRACK_COUNT" -> compareBy { it.songs.size }
            else -> if (genreCaseSensitive) {
                compareBy { if (it.name == "Desconocido") "\uffff" else it.name }
            } else {
                compareBy { if (it.name == "Desconocido") "\uffff" else it.name.lowercase(java.util.Locale.getDefault()) }
            }
        }
        if (genreSortAscending) base.sortedWith(comparator) else base.sortedWith(comparator.reversed())
    }

    LaunchedEffect(selectedFolder) {
        if (selectedFolder.isNotEmpty()) {
            settingsManager.lastCategory = selectedFolder
        }
    }

    LaunchedEffect(folders) {
        if (selectedFolder !in folders && selectedFolder.isNotEmpty()) {
            onSelectedFolderChange("HOME")
        }
        if (isSectionCustomizationEnabled && playbackManager.activeCategory != null && playbackManager.activeCategory !in folders) {
            playbackManager.stopAndClearQueue()
        }
    }



    if (selectedAlbum != null) {
        BackHandler {
            selectedAlbum = null
        }
    }
    
    if (selectedPlaylist != null) {
        BackHandler {
            selectedPlaylist = null
        }
    }

    if (selectedFolderItem != null) {
        BackHandler {
            selectedFolderItem = null
        }
    }

    val vibrator = LocalContext.current.getSystemService(android.os.Vibrator::class.java)

    val playNext = {
        if (settingsManager.isHapticVibrationEnabled) {
            vibrator?.triggerLightVibration()
        }
        playbackManager.playNextFromService()
        onCurrentSongChange(playbackManager.currentSong)
        onIsPlayingChange(playbackManager.isPlaying)
    }

    val playPrevious = {
        if (settingsManager.isHapticVibrationEnabled) {
            vibrator?.triggerLightVibration()
        }
        playbackManager.playPreviousFromService()
        onCurrentSongChange(playbackManager.currentSong)
        onIsPlayingChange(playbackManager.isPlaying)
    }

    var showSearchScreen by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val scrollToCurrentTrigger = remember { mutableIntStateOf(0) }

        Scaffold(
            snackbarHost = { 
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter) // Restored to standard position
                        .padding(bottom = if (currentSong != null && !isPlayerExpanded) 80.dp else 0.dp)
                ) { data ->
                    Surface(
                        modifier = Modifier
                            .padding(12.dp)
                            .fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surfaceColorAtElevation(4.dp),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        shape = RoundedCornerShape(16.dp),
                        tonalElevation = 4.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .padding(vertical = 8.dp, horizontal = 12.dp)
                                .fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // Countdown
                            if (undoSecondsRemaining > 0) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    CircularProgressIndicator(
                                        progress = { undoProgress },
                                        modifier = Modifier.fillMaxSize(),
                                        color = MaterialTheme.colorScheme.primary,
                                        strokeWidth = 2.dp,
                                        trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                                    )
                                    Text(
                                        text = undoSecondsRemaining.toString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                
                                Spacer(modifier = Modifier.width(12.dp))
                            }
                            
                            // Message
                            Text(
                                text = data.visuals.message,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            
                            // Action
                            data.visuals.actionLabel?.let { label ->
                                TextButton(
                                    onClick = { data.performAction() },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    modifier = Modifier.height(32.dp) // Match countdown height for balance
                                ) {
                                    Text(
                                        text = label, 
                                        fontWeight = FontWeight.Bold, 
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                val colorScheme = MaterialTheme.colorScheme
                val activePrimary = if (useCustomControlsColor) {
                    getControlsPrimaryColor(useCustomControlsColor, controlsColorPalette, isDarkThemeMini)
                } else {
                    colorScheme.primary
                }
                val emblemBg = activePrimary
                val emblemTint = colorScheme.onPrimary
                val isAmoledActive = themeMode == 2 && useAmoledPitchBlack

                TopAppBar(
                    title = {
                        val customTitle by settingsManager.customTitleFlow.collectAsStateWithLifecycle()
                        val appDefaultTitle = if (customTitle.isEmpty()) stringResource(R.string.app_name) else customTitle

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            ExpressiveScallopLogo(
                                isPlaying = isPlaying,
                                containerColor = emblemBg,
                                noteTint = emblemTint,
                                modifier = Modifier.padding(end = 12.dp)
                            )
                            Text(
                                text = appDefaultTitle,
                                style = MaterialTheme.typography.headlineMedium,
                                color = colorScheme.onSurface,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    scrollBehavior = scrollBehavior,
                    actions = {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(end = 12.dp)
                        ) {
                            AudioOutputRouteButton(
                                routeState = activeRouteState,
                                onClick = { showAudioRouteSheet = true },
                                size = 42.dp,
                                customActiveColor = if (useCustomControlsColor) activePrimary else null
                            )

                            Surface(
                                onClick = onThemeModeChange,
                                shape = CircleShape,
                                color = colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .size(42.dp)
                                    .bounceClick(scaleDown = 0.92f)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = when {
                                            isAmoledActive -> Icons.Filled.NightsStay
                                            themeMode == 1 -> Icons.Outlined.LightMode
                                            themeMode == 2 -> Icons.Outlined.DarkMode
                                            else -> Icons.Outlined.BrightnessAuto
                                        },
                                        contentDescription = when {
                                            isAmoledActive -> stringResource(R.string.theme_amoled)
                                            themeMode == 1 -> stringResource(R.string.theme_light)
                                            themeMode == 2 -> stringResource(R.string.theme_dark)
                                            else -> stringResource(R.string.theme_auto)
                                        },
                                        tint = if (isAmoledActive) activePrimary else colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            Surface(
                                onClick = {
                                    context.startActivity(Intent(context, SettingsActivity::class.java))
                                },
                                shape = CircleShape,
                                color = colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .size(42.dp)
                                    .bounceClick(scaleDown = 0.92f)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Outlined.Settings,
                                        contentDescription = stringResource(R.string.settings),
                                        tint = colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = colorScheme.background,
                        scrolledContainerColor = colorScheme.surfaceContainerLow,
                        titleContentColor = colorScheme.onSurface
                    )
                )
            }
        ) { innerPadding ->
            AnimatedContent(
                targetState = activeNavTab,
                transitionSpec = {
                    fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding()),
                label = "mainNavTabTransition"
            ) { navTab ->
                when (navTab) {
                    "HOME" -> {
                        dev.azagra.music.ui.screens.HomeScreen(
                            viewModel = musicViewModel,
                            allSongs = visibleSongs,
                            allPlaylists = musicViewModel.playlists,
                            bottomPadding = bottomPadding,
                            currentSong = currentSong,
                            isPlaying = isPlaying,
                            progressProvider = progressProvider,
                            hasBlurBackground = false,
                            isDarkTheme = isDarkThemeMini,
                            useCustomControlsColor = useCustomControlsColor,
                            controlsColorPalette = controlsColorPalette,
                            controlsIconStyle = controlsIconStyle,
                            isControlsFilled = isControlsFilled,
                            showBadgesOnMiniPlayer = isBitrateOnPlayer.value,
                            showIntegratedMiniPlayer = true,
                            onSongClick = { song, listContext ->
                                onCurrentSongChange(song)
                                playbackManager.play(song, listContext, -100L, category = "ALL", shuffleMode = playbackManager.isShuffle)
                                onIsPlayingChange(true)
                            },
                            onPlaylistClick = { playlist ->
                                selectedPlaylist = playlist
                            },
                            onArtistClick = { artistName ->
                                val artistSongs = visibleSongs.filter { it.artist.trim().equals(artistName.trim(), ignoreCase = true) }
                                val artistAlbum = Album(
                                    id = artistName.hashCode().toLong(),
                                    name = artistName,
                                    artist = "",
                                    albumArtUri = artistSongs.firstOrNull()?.albumArtUri,
                                    coverUrl = artistSongs.firstOrNull()?.coverUrl,
                                    songs = artistSongs.sortedBy { it.title }
                                )
                                selectedAlbum = artistAlbum
                                isAlbumView = false
                                onSelectedFolderChange("ARTISTS")
                            },
                            onAlbumClick = { album ->
                                selectedAlbum = album
                                isAlbumView = true
                            },
                            onGenreClick = { genreName ->
                                val genreSongs = if (genreName == "Desconocido") {
                                    visibleSongs.filter {
                                        val g = it.genre?.trim()
                                        g.isNullOrEmpty() || g.equals("<unknown>", ignoreCase = true) || g.equals("unknown", ignoreCase = true)
                                    }
                                } else {
                                    visibleSongs.filter { it.genre?.trim() == genreName }
                                }
                                val genreAlbum = Album(
                                    id = genreName.hashCode().toLong(),
                                    name = genreName,
                                    artist = "",
                                    albumArtUri = genreSongs.firstOrNull()?.albumArtUri,
                                    coverUrl = genreSongs.firstOrNull()?.coverUrl,
                                    songs = genreSongs.sortedBy { it.title }
                                )
                                selectedAlbum = genreAlbum
                                isAlbumView = false
                                onSelectedFolderChange("GENRES")
                            },
                            onSeeAllRecommendations = {
                                onSelectedFolderChange("ALL")
                                activeNavTab = "LIBRARY"
                            },
                            onExpandPlayer = { onIsPlayerExpandedChange(true) },
                            onPlayToggle = {
                                if (settingsManager.isHapticVibrationEnabled) {
                                    vibrator?.triggerLightVibration()
                                }
                                if (isPlaying) playbackManager.pause() else playbackManager.resume()
                                onIsPlayingChange(!isPlaying)
                            },
                            onNext = playNext,
                            onPrevious = playPrevious,
                            onMiniCoverPositioned = { bounds -> if (playerExpansionFraction.value <= 0.05f) miniCoverBounds = bounds }
                        )
                    }
                    "SEARCH" -> {
                        SearchScreen(
                            viewModel = musicViewModel,
                            allFolders = visibleFolders,
                            onDismiss = { activeNavTab = "HOME" },
                            onSongClick = { song, queue, category, parentId ->
                                val useAllContext = parentId == -300L
                                playbackManager.play(song, queue, playlistId = if (useAllContext) -100L else parentId, category = if (useAllContext) "ALL" else category)
                                onCurrentSongChange(song)
                                onIsPlayingChange(true)
                                onSelectedFolderChange(if (useAllContext) "ALL" else category)
                            },
                            onPlayAll = { matchedSongs, shuffleOn ->
                                playbackManager.play(matchedSongs.first(), matchedSongs, playlistId = -300L, category = "ALL", shuffleMode = shuffleOn)
                                onCurrentSongChange(matchedSongs.first())
                                onIsPlayingChange(true)
                            },
                            onNavigateToAlbum = { album ->
                                selectedAlbum = album
                                isAlbumView = true
                                onSelectedFolderChange("ALBUMS")
                            },
                            onNavigateToPlaylist = { playlist ->
                                selectedPlaylist = playlist
                                onSelectedFolderChange("PLAYLISTS")
                            },
                            onNavigateToFolder = { folder ->
                                onSelectedFolderChange("FOLDERS")
                                selectedFolderItem = folder
                            },
                            onOptionsClick = { song ->
                                optionsSong = song
                                showOptionsSheet = true
                            },
                            onFavoriteClick = { song ->
                                playbackManager.toggleFavorite(song)?.let { updated ->
                                    musicViewModel.syncFavoriteStatusInMemory(updated.id, updated.isFavorite)
                                }
                            },
                            currentlyPlayingId = currentSong?.id,
                            activeCategory = playbackManager.activeCategory,
                            activePlaylistId = playbackManager.activePlaylistId,
                            isEmbeddedInNav = true,
                            bottomPadding = bottomPadding
                        )
                    }
                    else -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            // Library category filter pills
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                items(
                                    items = libraryFolders,
                                    key = { it },
                                    contentType = { "library_chip" }
                                ) { libFolder ->
                                    val isSelected = currentActiveFolder == libFolder
                                    val chipLabel = when (libFolder) {
                                        "MIXES" -> sTabMixes
                                        "ALL" -> sTabAll
                                        "FAVORITES" -> sTabFavorites
                                        "ALBUMS" -> sTabAlbums
                                        "ARTISTS" -> sTabArtists
                                        "GENRES" -> sTabGenres
                                        "PLAYLISTS" -> sTabPlaylists
                                        "FOLDERS" -> sTabFolders
                                        else -> libFolder
                                    }
                                    Surface(
                                        onClick = {
                                            onSelectedFolderChange(libFolder)
                                            val idx = libraryFolders.indexOf(libFolder)
                                            if (idx >= 0) {
                                                coroutineScope.launch { pagerState.animateScrollToPage(idx) }
                                            }
                                        },
                                        shape = CircleShape,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier.height(38.dp).bounceClick(0.94f)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 16.dp)
                                        ) {
                                            Text(
                                                text = chipLabel,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                                item(key = "library_sections_menu", contentType = "library_chip_action") {
                                    Surface(
                                        onClick = { showSectionMenuSheet = true },
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier.size(38.dp).bounceClick(0.92f)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.Tune,
                                                contentDescription = stringResource(R.string.sections_title),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            HorizontalPager(
                                state = pagerState,
                                modifier = Modifier.weight(1f),
                                beyondViewportPageCount = 1
                            ) { pageIndex ->
                                val folder = libraryFolders.getOrElse(pageIndex) { "ALL" }

                    val pageFilteredSongs = remember(visibleSongs, folder) {
                        when (folder) {
                            "HOME", "RESUME", "MIXES", "ALL", "ALBUMS", "FOLDERS" -> visibleSongs
                            "ARTISTS" -> visibleSongs
                            "GENRES" -> visibleSongs
                            "FAVORITES" -> visibleSongs.filter { it.isFavorite }
                            "PLAYLISTS" -> emptyList()
                            else -> visibleSongs.filter { it.folderName == folder }
                        }
                    }

                    val pageSortedSongs = remember(pageFilteredSongs, activeSortOption, activeIsSortAscending) {
                        playbackManager.getSortedList(pageFilteredSongs, activeSortOption, activeIsSortAscending)
                    }

                    val pageContextId = remember(folder) {
                        when (folder) {
                            "HOME", "RESUME", "MIXES", "ALL", "ALBUMS", "FOLDERS" -> -100L
                            "FAVORITES" -> -200L
                            else -> folder.hashCode().toLong()
                        }
                    }

                    val pageCurrentScreen = remember(folder, pageFilteredSongs.isEmpty()) {
                        when {
                            folder == "HOME" || folder == "RESUME" -> "HOME"
                            folder == "MIXES" -> "MIXES"
                            folder == "ALBUMS" -> "ALBUM_GRID"
                            folder == "ARTISTS" -> "ARTIST_GRID"
                            folder == "GENRES" -> "GENRE_GRID"
                            folder == "FOLDERS" -> "FOLDER_GRID"
                            folder == "PLAYLISTS" -> "PLAYLIST_GRID"
                            pageFilteredSongs.isEmpty() -> "EMPTY"
                            else -> "LIST"
                        }
                    }

                    val pageMainListState = remember(folder) { LazyListState() }

                    when (pageCurrentScreen) {

                        "HOME", "RESUME" -> {
                            dev.azagra.music.ui.screens.HomeScreen(
                                viewModel = musicViewModel,
                                allSongs = pageFilteredSongs,
                                allPlaylists = musicViewModel.playlists,
                                bottomPadding = bottomPadding,
                                currentSong = currentSong,
                                isPlaying = isPlaying,
                                progressProvider = progressProvider,
                                hasBlurBackground = false,
                                isDarkTheme = isDarkThemeMini,
                                useCustomControlsColor = useCustomControlsColor,
                                controlsColorPalette = controlsColorPalette,
                                controlsIconStyle = controlsIconStyle,
                                isControlsFilled = isControlsFilled,
                                showBadgesOnMiniPlayer = isBitrateOnPlayer.value,
                                showIntegratedMiniPlayer = true,
                                onSongClick = { song, listContext ->
                                    onCurrentSongChange(song)
                                    playbackManager.play(song, listContext, -100L, category = "ALL", shuffleMode = playbackManager.isShuffle)
                                    onIsPlayingChange(true)
                                },
                                onPlaylistClick = { playlist ->
                                    selectedPlaylist = playlist
                                },
                                onArtistClick = { artistName ->
                                    val artistSongs = visibleSongs.filter { it.artist.trim().equals(artistName.trim(), ignoreCase = true) }
                                    val artistAlbum = Album(
                                        id = artistName.hashCode().toLong(),
                                        name = artistName,
                                        artist = "",
                                        albumArtUri = artistSongs.firstOrNull()?.albumArtUri,
                                        coverUrl = artistSongs.firstOrNull()?.coverUrl,
                                        songs = artistSongs.sortedBy { it.title }
                                    )
                                    selectedAlbum = artistAlbum
                                    isAlbumView = false
                                    onSelectedFolderChange("ARTISTS")
                                },
                                onAlbumClick = { album ->
                                    selectedAlbum = album
                                    isAlbumView = true
                                },
                                onGenreClick = { genreName ->
                                    val genreSongs = if (genreName == "Desconocido") {
                                        visibleSongs.filter {
                                            val g = it.genre?.trim()
                                            g.isNullOrEmpty() || g.equals("<unknown>", ignoreCase = true) || g.equals("unknown", ignoreCase = true)
                                        }
                                    } else {
                                        visibleSongs.filter { it.genre?.trim() == genreName }
                                    }
                                    val genreAlbum = Album(
                                        id = genreName.hashCode().toLong(),
                                        name = genreName,
                                        artist = "",
                                        albumArtUri = genreSongs.firstOrNull()?.albumArtUri,
                                        coverUrl = genreSongs.firstOrNull()?.coverUrl,
                                        songs = genreSongs.sortedBy { it.title }
                                    )
                                    selectedAlbum = genreAlbum
                                    isAlbumView = false
                                    onSelectedFolderChange("GENRES")
                                },
                                onSeeAllRecommendations = {
                                    onSelectedFolderChange("ALL")
                                },
                                onExpandPlayer = { onIsPlayerExpandedChange(true) },
                                onPlayToggle = {
                                    if (settingsManager.isHapticVibrationEnabled) {
                                        vibrator?.triggerLightVibration()
                                    }
                                    if (isPlaying) playbackManager.pause() else playbackManager.resume()
                                    onIsPlayingChange(!isPlaying)
                                },
                                onNext = playNext,
                                onPrevious = playPrevious,
                                onMiniCoverPositioned = { bounds -> if (playerExpansionFraction.value <= 0.05f) miniCoverBounds = bounds }
                            )
                        }
                        "MIXES" -> {
                            dev.azagra.music.ui.screens.ai.AiMixesScreen(
                                allSongs = visibleSongs,
                                playbackManager = playbackManager,
                                viewModel = musicViewModel,
                                hasBlurBackground = hasBlurBackgroundMini,
                                isDarkTheme = isDarkThemeMini,
                                bottomPadding = bottomPadding
                            )
                        }
                        "ALBUM_GRID" -> {
                            var viewStyle by remember { mutableIntStateOf(settingsManager.albumViewStyle) }
                            
                            Column(modifier = Modifier.fillMaxSize()) {
                                AnimatedVisibility(
                                    visible = showSectionHeaders,
                                    enter = expandVertically() + fadeIn(),
                                    exit = shrinkVertically() + fadeOut()
                                ) {
                                    HeaderSurface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                        hasBlurBackground = hasBlurBackgroundMini && currentSong != null
                                    ) {
                                        AlbumsListHeader(
                                            albumCount = albumsList.size,
                                            viewStyle = viewStyle,
                                            onToggleViewStyle = {
                                                val newStyle = if (viewStyle == 0) 1 else 0
                                                viewStyle = newStyle
                                                settingsManager.albumViewStyle = newStyle
                                            },
                                            isAlbumView = true,
                                            hasBlurBackground = hasBlurBackgroundMini && currentSong != null,
                                            isDarkTheme = isDarkThemeMini,
                                            isSortActive = activeSortOption != "ALPHABETICAL" || !activeIsSortAscending,
                                            onSortClick = { showSortSheet = true },
                                            useCustomControlsColor = useCustomControlsColor,
                                            controlsColorPalette = controlsColorPalette,
                                            onToggleAlbumView = null
                                        )
                                    }
                                }
                                
                                Box(modifier = Modifier.weight(1f)) {
                                    if (viewStyle == 0) {
                                        AlbumGrid(
                                            albums = albumsList,
                                            onAlbumClick = { selectedAlbum = it; isAlbumView = true },
                                            bottomPadding = bottomPadding,
                                            hasBlurBackground = hasBlurBackgroundMini && currentSong != null,
                                            isDarkTheme = isDarkThemeMini,
                                            customActiveColor = listActiveControlsColor,
                                            activePlaylistId = currentSong?.album?.hashCode()?.toLong(),
                                            category = "ALBUMS"
                                        )
                                    } else {
                                        AlbumStackedCarousel(
                                            albums = albumsList,
                                            onAlbumClick = { selectedAlbum = it; isAlbumView = true },
                                            bottomPadding = bottomPadding,
                                            hasBlurBackground = hasBlurBackgroundMini && currentSong != null,
                                            activePlaylistId = currentSong?.album?.hashCode()?.toLong()
                                        )
                                    }
                                }
                            }
                        }
                        "ARTIST_GRID" -> {
                            var viewStyle by remember { mutableIntStateOf(settingsManager.albumViewStyle) }
                            
                            Column(modifier = Modifier.fillMaxSize()) {
                                AnimatedVisibility(
                                    visible = showSectionHeaders,
                                    enter = expandVertically() + fadeIn(),
                                    exit = shrinkVertically() + fadeOut()
                                ) {
                                    HeaderSurface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                        hasBlurBackground = hasBlurBackgroundMini && currentSong != null
                                    ) {
                                        AlbumsListHeader(
                                            albumCount = artistsList.size,
                                            viewStyle = viewStyle,
                                            onToggleViewStyle = {
                                                val newStyle = if (viewStyle == 0) 1 else 0
                                                viewStyle = newStyle
                                                settingsManager.albumViewStyle = newStyle
                                            },
                                            isAlbumView = false,
                                            hasBlurBackground = hasBlurBackgroundMini && currentSong != null,
                                            isDarkTheme = isDarkThemeMini,
                                            isSortActive = activeSortOption != "ALPHABETICAL" || !activeIsSortAscending,
                                            onSortClick = { showSortSheet = true },
                                            useCustomControlsColor = useCustomControlsColor,
                                            controlsColorPalette = controlsColorPalette,
                                            onToggleAlbumView = null
                                        )
                                    }
                                }
                                
                                Box(modifier = Modifier.weight(1f)) {
                                    if (viewStyle == 0) {
                                        AlbumGrid(
                                            albums = artistsList,
                                            onAlbumClick = { selectedAlbum = it; isAlbumView = false },
                                            bottomPadding = bottomPadding,
                                            hasBlurBackground = hasBlurBackgroundMini && currentSong != null,
                                            isDarkTheme = isDarkThemeMini,
                                            customActiveColor = listActiveControlsColor,
                                            activePlaylistId = currentSong?.artist?.hashCode()?.toLong(),
                                            category = "ARTISTS"
                                        )
                                    } else {
                                        AlbumStackedCarousel(
                                            albums = artistsList,
                                            onAlbumClick = { selectedAlbum = it; isAlbumView = false },
                                            bottomPadding = bottomPadding,
                                            hasBlurBackground = hasBlurBackgroundMini && currentSong != null,
                                            activePlaylistId = currentSong?.artist?.hashCode()?.toLong()
                                        )
                                    }
                                }
                            }
                        }
                        "GENRE_GRID" -> {
                            var viewStyle by remember { mutableIntStateOf(settingsManager.albumViewStyle) }
                            
                            Column(modifier = Modifier.fillMaxSize()) {
                                AnimatedVisibility(
                                    visible = showSectionHeaders,
                                    enter = expandVertically() + fadeIn(),
                                    exit = shrinkVertically() + fadeOut()
                                ) {
                                    HeaderSurface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                        hasBlurBackground = hasBlurBackgroundMini && currentSong != null
                                    ) {
                                        AlbumsListHeader(
                                            albumCount = genresList.size,
                                            viewStyle = viewStyle,
                                            onToggleViewStyle = {
                                                val newStyle = if (viewStyle == 0) 1 else 0
                                                viewStyle = newStyle
                                                settingsManager.albumViewStyle = newStyle
                                            },
                                            isAlbumView = false,
                                            hasBlurBackground = hasBlurBackgroundMini && currentSong != null,
                                            isDarkTheme = isDarkThemeMini,
                                            isSortActive = activeSortOption != "ALPHABETICAL" || !activeIsSortAscending,
                                            onSortClick = { showSortSheet = true },
                                            useCustomControlsColor = useCustomControlsColor,
                                            controlsColorPalette = controlsColorPalette,
                                            onToggleAlbumView = null,
                                            title = sTabGenres,
                                            icon = Icons.Default.Category
                                        )
                                    }
                                }
                                
                                Box(modifier = Modifier.weight(1f)) {
                                    if (viewStyle == 0) {
                                        AlbumGrid(
                                            albums = genresList,
                                            onAlbumClick = { selectedAlbum = it; isAlbumView = false },
                                            bottomPadding = bottomPadding,
                                            hasBlurBackground = hasBlurBackgroundMini && currentSong != null,
                                            isDarkTheme = isDarkThemeMini,
                                            customActiveColor = listActiveControlsColor,
                                            activePlaylistId = null,
                                            category = "GENRES"
                                        )
                                    } else {
                                        AlbumStackedCarousel(
                                            albums = genresList,
                                            onAlbumClick = { selectedAlbum = it; isAlbumView = false },
                                            bottomPadding = bottomPadding,
                                            hasBlurBackground = hasBlurBackgroundMini && currentSong != null,
                                            activePlaylistId = null
                                        )
                                    }
                                }
                            }
                        }
                        "PLAYLIST_GRID" -> {
                            PlaylistListScreen(
                                viewModel = musicViewModel,
                                onPlaylistClick = { selectedPlaylist = it },
                                onPlayPlaylist = { playlist ->
                                    musicViewModel.getSongsForPlaylist(playlist.id) { songs ->
                                        if (songs.isNotEmpty()) {
                                            playbackManager.play(songs[0], songs, playlist.id, playlist.name, category = "PLAYLISTS")
                                            onCurrentSongChange(songs[0])
                                            onIsPlayingChange(true)
                                        }
                                    }
                                },
                                onDeletePlaylist = { playlist ->
                                    val isActive = playbackManager.activePlaylistId == playlist.id
                                    musicViewModel.deletePlaylist(playlist) {
                                        playbackManager.checkPlaylistStatus()
                                        if (isActive) {
                                            if (musicViewModel.allSongs.isNotEmpty()) {
                                                playbackManager.play(currentSong ?: musicViewModel.allSongs[0], musicViewModel.allSongs, -100L, category = "ALL", shuffleMode = playbackManager.isShuffle)
                                            }
                                        }
                                    }
                                },
                                bottomPadding = bottomPadding,
                                hasBlurBackground = hasBlurBackgroundMini,
                                isSortActive = activeSortOption != "ALPHABETICAL" || !activeIsSortAscending,
                                onSortClick = { showSortSheet = true },
                                useCustomControlsColor = useCustomControlsColor,
                                controlsColorPalette = controlsColorPalette,
                                showSectionHeader = showSectionHeaders
                            )
                        }
                        "FOLDER_GRID" -> {
                            val folderIconBg = if (hasBlurBackgroundMini) Color.White.copy(alpha = 0.18f) else MaterialTheme.colorScheme.secondaryContainer
                            val folderIconTint = if (hasBlurBackgroundMini) Color.White else MaterialTheme.colorScheme.primary
                            val folderTitleColor = if (hasBlurBackgroundMini) Color.White else MaterialTheme.colorScheme.onSurface
                            val folderCountColor = if (hasBlurBackgroundMini) Color.White.copy(alpha = 0.80f) else MaterialTheme.colorScheme.onSurfaceVariant
                            val folderActionInactiveBg = if (hasBlurBackgroundMini) Color.White.copy(alpha = 0.18f) else MaterialTheme.colorScheme.secondaryContainer
                            val folderActionInactiveTint = if (hasBlurBackgroundMini) Color.White else MaterialTheme.colorScheme.onSecondaryContainer
                            val activeControlsPrimary = getControlsPrimaryColor(useCustomControlsColor, controlsColorPalette)
                            val folderActionActiveBg = if (useCustomControlsColor) activeControlsPrimary else if (hasBlurBackgroundMini) Color.White.copy(alpha = 0.35f) else MaterialTheme.colorScheme.primary
                            val folderActionActiveTint = if (folderActionActiveBg.luminance() > 0.45f) {
                                MaterialTheme.colorScheme.onPrimary.takeIf { it.luminance() < 0.4f } ?: Color(0xFF141316)
                            } else {
                                MaterialTheme.colorScheme.onPrimary.takeIf { it.luminance() > 0.6f } ?: Color.White
                            }

                            Column(modifier = Modifier.fillMaxSize()) {
                                AnimatedVisibility(
                                    visible = showSectionHeaders,
                                    enter = expandVertically() + fadeIn(),
                                    exit = shrinkVertically() + fadeOut()
                                ) {
                                    HeaderSurface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                        hasBlurBackground = hasBlurBackgroundMini
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = folderIconBg,
                                                modifier = Modifier.height(44.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 14.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Default.Folder,
                                                        contentDescription = null,
                                                        tint = folderIconTint,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                    Text(
                                                        text = visibleFolders.size.toString(),
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = folderCountColor
                                                    )
                                                }
                                            }

                                            val isFolderSortActive = activeSortOption != "ALPHABETICAL" || !activeIsSortAscending
                                            Surface(
                                                onClick = { showSortSheet = true },
                                                shape = RoundedCornerShape(14.dp),
                                                color = if (isFolderSortActive) folderActionActiveBg else folderActionInactiveBg,
                                                modifier = Modifier.size(44.dp).bounceClick()
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = if (isFolderSortActive) Icons.Default.Schedule else Icons.Default.SortByAlpha,
                                                        contentDescription = stringResource(R.string.sort_options_title),
                                                        tint = if (isFolderSortActive) folderActionActiveTint else folderActionInactiveTint,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }

                                            Surface(
                                                onClick = {
                                                    folderHierarchyMode = !folderHierarchyMode
                                                    settingsManager.folderHierarchyMode = folderHierarchyMode
                                                },
                                                shape = RoundedCornerShape(14.dp),
                                                color = if (folderHierarchyMode) folderActionActiveBg else folderActionInactiveBg,
                                                modifier = Modifier.size(44.dp).bounceClick()
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        if (folderHierarchyMode) Icons.AutoMirrored.Filled.List else Icons.Default.Folder,
                                                        contentDescription = null,
                                                        tint = if (folderHierarchyMode) folderActionActiveTint else folderActionInactiveTint,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }

                                            Surface(
                                                onClick = { onShowFolderSheetChange(true) },
                                                shape = RoundedCornerShape(14.dp),
                                                color = folderActionInactiveBg,
                                                modifier = Modifier.size(44.dp).bounceClick()
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        Icons.Default.FilterList,
                                                        contentDescription = null,
                                                        tint = folderActionInactiveTint,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                val parentFolders = remember(hierarchyEntries) {
                                    hierarchyEntries.filterIndexed { index, entry ->
                                        index + 1 < hierarchyEntries.size && hierarchyEntries[index + 1].depth > entry.depth
                                    }.map { it.name }.toSet()
                                }

                                var expandedFolders by remember { mutableStateOf<Set<String>>(emptySet()) }

                                val filteredHierarchy = remember(hierarchyEntries, expandedFolders) {
                                    val result = mutableListOf<FolderEntry>()
                                    var i = 0
                                    while (i < hierarchyEntries.size) {
                                        val entry = hierarchyEntries[i]
                                        result.add(entry)
                                        val nextIdx = i + 1
                                        if (nextIdx < hierarchyEntries.size && hierarchyEntries[nextIdx].depth > entry.depth) {
                                            if (entry.name !in expandedFolders) {
                                                while (i + 1 < hierarchyEntries.size && hierarchyEntries[i + 1].depth > entry.depth) {
                                                    i++
                                                }
                                            }
                                        }
                                        i++
                                    }
                                    result
                                }

                                val folderDirMap = remember(visibleFolders, rawAllSongs) {
                                    visibleFolders.mapNotNull { folder ->
                                        rawAllSongs.firstOrNull { it.folderName == folder }
                                            ?.let { folder to it.path.substringBeforeLast("/") }
                                    }.toMap()
                                }

                                val isFolderCategory = playbackManager.activeCategory == "FOLDERS"
                                val playingFolderName = remember(playbackManager.activePlaylistId, visibleFolders) {
                                    if (playbackManager.activeCategory == "FOLDERS" && playbackManager.activePlaylistId != null) {
                                        visibleFolders.firstOrNull { it.hashCode().toLong() == playbackManager.activePlaylistId }
                                    } else null
                                }

                                val ancestorNames = remember(playingFolderName, folderDirMap) {
                                    val playingDir = playingFolderName?.let { folderDirMap[it] } ?: return@remember emptySet()
                                    folderDirMap.filter { (name, dir) ->
                                        name != playingFolderName && playingDir.startsWith(dir + "/")
                                    }.keys
                                }

                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(bottom = bottomPadding + 16.dp)
                                ) {
                                    if (folderHierarchyMode) {
                                        itemsIndexed(filteredHierarchy) { index, entry ->
                                            val songCount = visibleSongs.count { it.folderName == entry.name }
                                            val hasChildren = entry.name in parentFolders
                                            val isPlaying = isFolderCategory && playbackManager.activePlaylistId == entry.name.hashCode().toLong()
                                            val isAncestor = entry.name in ancestorNames
                                            val folderTitleColor = if (hasBlurBackgroundMini) Color.White else MaterialTheme.colorScheme.onSurface
                                            val folderSubColor = if (hasBlurBackgroundMini) Color.White.copy(alpha = 0.75f) else MaterialTheme.colorScheme.onSurfaceVariant
                                            val folderIconBg = if (hasBlurBackgroundMini) Color.White.copy(alpha = 0.18f) else (if (entry.isVirtual) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.secondaryContainer)
                                            val folderIconTint = if (hasBlurBackgroundMini) Color.White else (if (entry.isVirtual) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSecondaryContainer)

                                            ListItem(
                                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                                supportingContent = {
                                                    if (!entry.isVirtual) {
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            Icon(Icons.Default.MusicNote, null, modifier = Modifier.size(14.dp), tint = folderSubColor)
                                                            Spacer(modifier = Modifier.width(4.dp))
                                                            Text("$songCount", style = MaterialTheme.typography.bodySmall, color = folderSubColor)
                                                        }
                                                    }
                                                },
                                                leadingContent = {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Surface(
                                                            shape = CircleShape,
                                                            color = folderIconBg,
                                                            modifier = Modifier.size(56.dp)
                                                        ) {
                                                            Box(contentAlignment = Alignment.Center) {
                                                                Icon(
                                                                    Icons.Default.Folder,
                                                                    contentDescription = null,
                                                                    tint = folderIconTint,
                                                                    modifier = Modifier.size(24.dp)
                                                                )
                                                            }
                                                        }
                                                        if (isPlaying) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .align(Alignment.BottomEnd)
                                                                    .size(14.dp)
                                                                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                                                                    .border(2.dp, if (hasBlurBackgroundMini) Color.Transparent else MaterialTheme.colorScheme.surface, CircleShape)
                                                            )
                                                        }
                                                    }
                                                },
                                                trailingContent = {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        if (isAncestor) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .size(8.dp)
                                                                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                                                            )
                                                            Spacer(Modifier.width(4.dp))
                                                        }
                                                        if (hasChildren) {
                                                            IconButton(onClick = {
                                                                expandedFolders = if (entry.name in expandedFolders) {
                                                                    expandedFolders - entry.name
                                                                } else {
                                                                    expandedFolders + entry.name
                                                                }
                                                            }) {
                                                                Icon(
                                                                    if (entry.name in expandedFolders) Icons.Default.ArrowDropDown else Icons.AutoMirrored.Filled.ArrowRight,
                                                                    contentDescription = null,
                                                                    tint = folderSubColor
                                                                )
                                                            }
                                                        }
                                                    }
                                                },
                                                modifier = Modifier
                                                    .padding(start = (entry.depth * 24).dp)
                                                    .then(
                                                        if (entry.isVirtual) Modifier else Modifier.clickable { selectedFolderItem = entry.name }
                                                    )
                                            ) {
                                                Text(entry.name, fontWeight = FontWeight.SemiBold, color = folderTitleColor)
                                            }
                                        }
                                    } else {
                                        itemsIndexed(hierarchyEntries) { index, entry ->
                                            val songCount = visibleSongs.count { it.folderName == entry.name }
                                            val isPlaying = isFolderCategory && playbackManager.activePlaylistId == entry.name.hashCode().toLong()
                                            val folderTitleColor = if (hasBlurBackgroundMini) Color.White else MaterialTheme.colorScheme.onSurface
                                            val folderSubColor = if (hasBlurBackgroundMini) Color.White.copy(alpha = 0.75f) else MaterialTheme.colorScheme.onSurfaceVariant
                                            val folderIconBg = if (hasBlurBackgroundMini) Color.White.copy(alpha = 0.18f) else MaterialTheme.colorScheme.secondaryContainer
                                            val folderIconTint = if (hasBlurBackgroundMini) Color.White else MaterialTheme.colorScheme.onSecondaryContainer

                                            ListItem(
                                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                                supportingContent = {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Icon(Icons.Default.MusicNote, null, modifier = Modifier.size(14.dp), tint = folderSubColor)
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text("$songCount", style = MaterialTheme.typography.bodySmall, color = folderSubColor)
                                                    }
                                                },
                                                leadingContent = {
                                                    val folderCustomCovers = remember(entry.name, categoryCoverUpdates) {
                                                        CategoryCoverManager.getCustomCovers(context, "FOLDERS", entry.name)
                                                    }
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Surface(shape = CircleShape, color = folderIconBg, modifier = Modifier.size(56.dp)) {
                                                            if (folderCustomCovers.isNotEmpty()) {
                                                                AsyncImage(
                                                                    model = folderCustomCovers.first(),
                                                                    contentDescription = null,
                                                                    contentScale = ContentScale.Crop,
                                                                    modifier = Modifier.fillMaxSize().clip(CircleShape)
                                                                )
                                                            } else {
                                                                Box(contentAlignment = Alignment.Center) {
                                                                    Icon(Icons.Default.Folder, contentDescription = null, tint = folderIconTint, modifier = Modifier.size(24.dp))
                                                                }
                                                            }
                                                        }
                                                        if (isPlaying) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .align(Alignment.BottomEnd)
                                                                    .size(14.dp)
                                                                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                                                                    .border(2.dp, if (hasBlurBackgroundMini) Color.Transparent else MaterialTheme.colorScheme.surface, CircleShape)
                                                            )
                                                        }
                                                    }
                                                },
                                                modifier = Modifier
                                                    .padding(start = (entry.depth * 24).dp)
                                                    .clickable { selectedFolderItem = entry.name }
                                            ) {
                                                Text(entry.name, fontWeight = FontWeight.SemiBold, color = folderTitleColor)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        "EMPTY" -> {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        Icons.Default.MusicNote,
                                        contentDescription = null,
                                        modifier = Modifier.size(64.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Text(
                                        text = if (hasPermission) stringResource(R.string.no_music_available) else stringResource(R.string.permission_required),
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                }
                            }
                        }
                        "LIST" -> {
                            val isCurrentListPlaying = playbackManager.activePlaylistId == pageContextId && playbackManager.activeCategory == folder
                            var localShuffleState by remember(pageContextId) { mutableStateOf(settingsManager.getPlaylistShuffle(pageContextId)) }
                            val isShuffleActive = if (folder == "ALL" || isCurrentListPlaying) playbackManager.isShuffle else localShuffleState
                            val hasHeader = folder == "ALL" || folder == "FAVORITES" || (!listOf("HOME", "RESUME", "ALBUMS", "PLAYLISTS").contains(folder))
                            val isGridMode = folder == "ALL" && tracksViewStyle == 1
                            val pageMainGridState = remember(folder) { LazyGridState() }

                            Column(modifier = Modifier.fillMaxSize()) {
                                if (hasHeader) {
                                    AnimatedVisibility(
                                        visible = showSectionHeaders,
                                        enter = expandVertically() + fadeIn(),
                                        exit = shrinkVertically() + fadeOut()
                                    ) {
                                        HeaderSurface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 8.dp),
                                            hasBlurBackground = hasBlurBackgroundMini
                                        ) {
                                            SongsListHeader(
                                                songs = pageSortedSongs,
                                                folderName = folder,
                                                isShuffleActive = isShuffleActive,
                                                isCurrentListPlaying = isCurrentListPlaying,
                                                isSortActive = activeSortOption != "ALPHABETICAL" || !activeIsSortAscending,
                                                hasBlurBackground = hasBlurBackgroundMini,
                                                isDarkTheme = isDarkThemeMini,
                                                useCustomControlsColor = useCustomControlsColor,
                                                controlsColorPalette = controlsColorPalette,
                                                onSortClick = { showSortSheet = true },
                                                onPlayClick = {
                                                    if (settingsManager.isHapticVibrationEnabled) {
                                                        vibrator?.triggerLightVibration()
                                                    }
                                                    if (isCurrentListPlaying) {
                                                        if (isPlaying) playbackManager.pause() else playbackManager.resume()
                                                        onIsPlayingChange(!isPlaying)
                                                    } else if (pageSortedSongs.isNotEmpty()) {
                                                        val songToPlay = if (isShuffleActive) pageSortedSongs.random() else pageSortedSongs[0]
                                                        onCurrentSongChange(songToPlay)
                                                        playbackManager.play(songToPlay, pageSortedSongs, pageContextId, category = folder, shuffleMode = isShuffleActive)
                                                        onIsPlayingChange(true)
                                                    }
                                                },
                                                onShuffleClick = {
                                                    if (isCurrentListPlaying || folder == "ALL") {
                                                        playbackManager.toggleShuffle()
                                                        localShuffleState = playbackManager.isShuffle
                                                    } else {
                                                        localShuffleState = !localShuffleState
                                                        settingsManager.setPlaylistShuffle(pageContextId, localShuffleState)
                                                    }
                                                },
                                                isGridLayout = isGridMode,
                                                onToggleLayout = if (folder == "ALL") {
                                                    {
                                                        val newMode = if (isGridMode) 0 else 1
                                                        tracksViewStyle = newMode
                                                        settingsManager.tracksViewStyle = newMode
                                                    }
                                                } else null
                                            )
                                        }
                                    }
                                }

                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    if (isGridMode) {
                                        LazyVerticalGrid(
                                            state = pageMainGridState,
                                            columns = GridCells.Fixed(2),
                                            modifier = Modifier.fillMaxSize(),
                                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomPadding + 16.dp),
                                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                                            verticalArrangement = Arrangement.spacedBy(16.dp)
                                        ) {
                                            itemsIndexed(
                                                pageSortedSongs,
                                                key = { _, it -> it.id },
                                                contentType = { _, _ -> "song_grid_item" }
                                            ) { index, song ->
                                                SongGridItem(
                                                    song = song,
                                                    currentlyPlaying = playbackManager.currentSong?.id == song.id && playbackManager.activePlaylistId == pageContextId,
                                                    isPlaying = isPlaying,
                                                    hasBlurBackground = hasBlurBackgroundMini,
                                                    useCustomControlsColor = useCustomControlsColor,
                                                    controlsColorPalette = controlsColorPalette,
                                                    onClick = {
                                                        if (playbackManager.currentSong?.id != song.id || playbackManager.activePlaylistId != pageContextId) {
                                                            onCurrentSongChange(song)
                                                            playbackManager.play(song, pageSortedSongs, pageContextId, category = folder, shuffleMode = isShuffleActive)
                                                            onIsPlayingChange(true)
                                                        }
                                                    },
                                                    onOptionsClick = {
                                                        optionsSong = song
                                                        showOptionsSheet = true
                                                    },
                                                    onFavoriteClick = { s ->
                                                        playbackManager.toggleFavorite(s)?.let { updated ->
                                                            musicViewModel.syncFavoriteStatusInMemory(updated.id, updated.isFavorite)
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                    } else {
                                        LazyColumn(
                                            state = pageMainListState,
                                            modifier = Modifier.fillMaxSize(),
                                            contentPadding = PaddingValues(bottom = bottomPadding)
                                        ) {
                                            itemsIndexed(
                                                pageSortedSongs,
                                                key = { _, it -> it.id },
                                                contentType = { _, _ -> "song_item" }
                                            ) { index, song ->
                                                val isFirst = index == 0
                                                val isLast = index == pageSortedSongs.lastIndex
                                                SongItem(
                                                    isFirst = isFirst,
                                                    isLast = isLast,
                                                    song = song,
                                                    currentlyPlaying = playbackManager.currentSong?.id == song.id && playbackManager.activePlaylistId == pageContextId,
                                                    isPlaying = isPlaying,
                                                    hasBlurBackground = hasBlurBackgroundMini,
                                                    useCustomControlsColor = useCustomControlsColor,
                                                    controlsColorPalette = controlsColorPalette,
                                                    onClick = {
                                                        if (playbackManager.currentSong?.id != song.id || playbackManager.activePlaylistId != pageContextId) {
                                                            onCurrentSongChange(song)
                                                            playbackManager.play(song, pageSortedSongs, pageContextId, category = folder, shuffleMode = isShuffleActive)
                                                            onIsPlayingChange(true)
                                                        }
                                                    },
                                                    onOptionsClick = {
                                                        optionsSong = song
                                                        showOptionsSheet = true
                                                    },
                                                    onFavoriteClick = { s ->
                                                        playbackManager.toggleFavorite(s)?.let { updated ->
                                                            musicViewModel.syncFavoriteStatusInMemory(updated.id, updated.isFavorite)
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    val targetIndex = remember(pageSortedSongs, playbackManager.currentSong, pageContextId, playbackManager.activePlaylistId) {
                                        val cs = playbackManager.currentSong
                                        if (cs != null && playbackManager.activePlaylistId == pageContextId) {
                                            pageSortedSongs.indexOfFirst { it.id == cs.id }
                                        } else -1
                                    }

                                    LaunchedEffect(scrollToCurrentTrigger.intValue) {
                                        if (targetIndex != -1 && scrollToCurrentTrigger.intValue > 0) {
                                            if (isGridMode) {
                                                pageMainGridState.fastSmoothScrollToItem(targetIndex)
                                            } else {
                                                pageMainListState.fastSmoothScrollToItem(targetIndex)
                                            }
                                            scrollToCurrentTrigger.intValue = 0
                                        }
                                    }

                                    if (!isGridMode) {
                                        FastScrollbar(
                                            listState = pageMainListState,
                                            items = pageSortedSongs,
                                            headerItemCount = 0,
                                            itemKeyOrLetter = { if (activeSortOption == "ALPHABETICAL") it.title else "" },
                                            hasBlurBackground = hasBlurBackgroundMini && currentSong != null,
                                            useCustomControlsColor = useCustomControlsColor,
                                            controlsColorPalette = controlsColorPalette,
                                            modifier = Modifier
                                                .align(Alignment.CenterEnd)
                                                .padding(bottom = bottomPadding)
                                        )
                                    }

                                    val isScrollToTopVisible = if (isGridMode) {
                                        rememberScrollToTopVisibility(pageMainGridState, settingsManager.isScrollToTopEnabled)
                                    } else {
                                        rememberScrollToTopVisibility(pageMainListState, settingsManager.isScrollToTopEnabled)
                                    }

                                    ScrollToTopPill(
                                        visible = isScrollToTopVisible.value,
                                        onClick = {
                                            coroutineScope.launch {
                                                if (isGridMode) {
                                                    pageMainGridState.fastSmoothScrollToItem(0)
                                                } else {
                                                    pageMainListState.fastSmoothScrollToItem(0)
                                                }
                                            }
                                        },
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .padding(bottom = bottomPadding + 14.dp),
                                        hasBlurBackground = hasBlurBackgroundMini && currentSong != null,
                                        isDarkTheme = isDarkThemeMini,
                                        customActiveColor = listActiveControlsColor
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        }
        }
        }

        if (showFolderSheet) {
            val blurColors = rememberBlurSheetColors(currentSong)
            val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
            ModalBottomSheet(
                onDismissRequest = { onShowFolderSheetChange(false) },
                sheetState = sheetState,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                containerColor = blurColors.containerColor,
                dragHandle = null,
                scrimColor = if (blurColors.hasBlur && !blurColors.isDark) Color.Black.copy(alpha = 0.14f) else BottomSheetDefaults.ScrimColor,
                contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
            ) {
                AppBlurBackdrop(
                    hasBlurBackground = blurColors.hasBlur,
                    isDarkTheme = blurColors.isDark,
                    currentSong = currentSong,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    isSheet = true
                ) {
                    Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp)) {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            BottomSheetDefaults.DragHandle(
                                color = if (blurColors.hasBlur) Color.White.copy(alpha = 0.5f) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FolderFilterContent(
                            allFolders = allFolders,
                            hiddenFolders = hiddenFolders,
                            selectedFolder = selectedFolder,
                            onSelectedFolderChange = onSelectedFolderChange
                        )
                    }
                }
            }
        }

        // dev.azagra.music.data.Playlist Detail Overlay
        AnimatedVisibility(
            visible = selectedPlaylist != null,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it }),
            modifier = Modifier.fillMaxSize()
        ) {
            var lastPlaylist by remember { mutableStateOf(selectedPlaylist) }
            if (selectedPlaylist != null) {
                lastPlaylist = selectedPlaylist
            }
            
            val playlistSongs = remember(lastPlaylist, musicViewModel.allSongs, musicViewModel.playlistMappings) {
                lastPlaylist?.let {
                    musicViewModel.getSongsForPlaylistSync(it.id)
                } ?: emptyList()
            }
            
            lastPlaylist?.let { playListRender ->
                val currentRenderPlaylist = musicViewModel.playlists.find { it.id == playListRender.id } ?: playListRender
                PlaylistDetailView(
                    playlist = currentRenderPlaylist,
                    songs = playlistSongs,
                    sortOption = activeSortOption,
                    isSortAscending = activeIsSortAscending,
                    onBack = { selectedPlaylist = null },
                    onSongClick = { song, sortedList ->
                        playbackManager.play(song, sortedList, playListRender.id, playListRender.name, category = "PLAYLISTS")
                        onCurrentSongChange(song)
                        onIsPlayingChange(true)
                    },
                    onOptionsClick = { song ->
                        optionsSong = song
                        showOptionsSheet = true
                    },
                    onSortClick = { showSortSheet = true },
                    currentlyPlayingId = if (playbackManager.activePlaylistId == playListRender.id) currentSong?.id else null,
                    bottomPadding = bottomPadding,
                    viewModel = musicViewModel,
                    onFavoriteClick = { song ->
                        playbackManager.toggleFavorite(song)?.let { updated ->
                            musicViewModel.syncFavoriteStatusInMemory(updated.id, updated.isFavorite)
                        }
                    },
                    scrollToCurrentTrigger = scrollToCurrentTrigger,
                    hasBlurBackground = hasBlurBackgroundMini,
                    isDarkTheme = isDarkThemeMini,
                    useCustomControlsColor = useCustomControlsColor,
                    controlsColorPalette = controlsColorPalette
                )
            }
        }

        // Album Detail Overlay
        AnimatedVisibility(
            visible = selectedAlbum != null,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it }),
            modifier = Modifier.fillMaxSize()
        ) {
            var lastAlbum by remember { mutableStateOf(selectedAlbum) }
            if (selectedAlbum != null) {
                lastAlbum = selectedAlbum
            }
            
            lastAlbum?.let { albumRender ->
                val albumSongs = remember(albumRender.name, visibleSongs, selectedFolder, isAlbumView) {
                    when (selectedFolder) {
                        "GENRES" -> {
                            if (albumRender.name == "Desconocido") {
                                visibleSongs.filter {
                                    val g = it.genre?.trim()
                                    g.isNullOrEmpty() || g.equals("<unknown>", ignoreCase = true) || g.equals("unknown", ignoreCase = true)
                                }
                            } else {
                                visibleSongs.filter { it.genre?.trim().equals(albumRender.name.trim(), ignoreCase = true) }
                            }
                        }
                        "ARTISTS" -> visibleSongs.filter { it.artist.trim().equals(albumRender.name.trim(), ignoreCase = true) }
                        "ALBUMS" -> {
                            if (!isAlbumView && albumRender.artist.isEmpty()) {
                                visibleSongs.filter { it.artist.trim().equals(albumRender.name.trim(), ignoreCase = true) }
                            } else {
                                visibleSongs.filter { it.album == albumRender.name }
                            }
                        }
                        else -> {
                            if (isAlbumView) {
                                val matches = visibleSongs.filter {
                                    it.album == albumRender.name && (albumRender.artist.isEmpty() || it.artist.trim().equals(albumRender.artist.trim(), ignoreCase = true))
                                }
                                if (matches.isNotEmpty()) matches else visibleSongs.filter { it.album == albumRender.name }
                            } else {
                                visibleSongs.filter { it.artist.trim().equals(albumRender.name.trim(), ignoreCase = true) }
                            }
                        }
                    }
                }
                val songsToDisplay = if (albumSongs.isNotEmpty()) albumSongs else albumRender.songs
                val currentCategory = if (selectedFolder == "GENRES") "GENRES" else if (selectedFolder == "ARTISTS") "ARTISTS" else "ALBUMS"
                AlbumDetailView(
                    album = albumRender,
                    songs = songsToDisplay,
                    sortOption = activeSortOption,
                    isSortAscending = activeIsSortAscending,
                    onBack = { selectedAlbum = null },
                    onSongClick = { song, sortedList ->
                        playbackManager.play(song, sortedList, albumRender.id, category = currentCategory)
                        onCurrentSongChange(song)
                        onIsPlayingChange(true)
                    },
                    onOptionsClick = { song ->
                        optionsSong = song
                        showOptionsSheet = true
                    },
                    onSortClick = { showSortSheet = true },
                    currentlyPlayingId = if (playbackManager.activePlaylistId == albumRender.id) currentSong?.id else null,
                    bottomPadding = bottomPadding,
                    onFavoriteClick = { song ->
                        playbackManager.toggleFavorite(song)?.let { updated ->
                            musicViewModel.syncFavoriteStatusInMemory(updated.id, updated.isFavorite)
                        }
                    },
                    scrollToCurrentTrigger = scrollToCurrentTrigger,
                    hasBlurBackground = hasBlurBackgroundMini,
                    isDarkTheme = isDarkThemeMini,
                    useCustomControlsColor = useCustomControlsColor,
                    controlsColorPalette = controlsColorPalette,
                    isArtistView = currentCategory == "ARTISTS" || (!isAlbumView && albumRender.artist.isEmpty() && selectedFolder != "GENRES"),
                    category = currentCategory
                )
            }
        }

        // dev.azagra.music.data.Folder Detail Overlay
        AnimatedVisibility(
            visible = selectedFolderItem != null,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it }),
            modifier = Modifier.fillMaxSize()
        ) {
            var lastFolder by remember { mutableStateOf(selectedFolderItem) }
            if (selectedFolderItem != null) {
                lastFolder = selectedFolderItem
            }

            lastFolder?.let { folderName ->
                val folderSongs = remember(folderName, visibleSongs) {
                    visibleSongs.filter { it.folderName == folderName }
                }
                FolderDetailView(
                    folderName = folderName,
                    songs = folderSongs,
                    sortOption = activeSortOption,
                    isSortAscending = activeIsSortAscending,
                    onBack = { selectedFolderItem = null },
                    onSongClick = { song, sortedList ->
                        playbackManager.play(song, sortedList, folderName.hashCode().toLong(), category = "FOLDERS")
                        onCurrentSongChange(song)
                        onIsPlayingChange(true)
                    },
                    onOptionsClick = { song ->
                        optionsSong = song
                        showOptionsSheet = true
                    },
                    onSortClick = { showSortSheet = true },
                    currentlyPlayingId = if (playbackManager.activePlaylistId == folderName.hashCode().toLong()) currentSong?.id else null,
                    bottomPadding = bottomPadding,
                    onFavoriteClick = { song ->
                        playbackManager.toggleFavorite(song)?.let { updated ->
                            musicViewModel.syncFavoriteStatusInMemory(updated.id, updated.isFavorite)
                        }
                    },
                    scrollToCurrentTrigger = scrollToCurrentTrigger,
                    hasBlurBackground = hasBlurBackgroundMini,
                    isDarkTheme = isDarkThemeMini,
                    useCustomControlsColor = useCustomControlsColor,
                    controlsColorPalette = controlsColorPalette
                )
            }
        }

        val isBottomNavVisible by remember {
            derivedStateOf { playerExpansionFraction.value < 0.999f }
        }
        if (isBottomNavVisible) {
            val showFloatingMiniPlayer = currentSong != null && (activeNavTab != "HOME" || isDetailOpen)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = (1f - (playerExpansionFraction.value * 3.2f)).coerceIn(0f, 1f)
                    },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AnimatedVisibility(
                    visible = showFloatingMiniPlayer,
                    enter = fadeIn(tween(200)) + slideInVertically(
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                        initialOffsetY = { it / 2 }
                    ),
                    exit = fadeOut(tween(150)) + slideOutVertically(
                        animationSpec = tween(180),
                        targetOffsetY = { it / 2 }
                    )
                ) {
                    val song = currentSong
                    if (song != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .padding(bottom = 8.dp)
                        ) {
                            MiniPlayer(
                                song = song,
                                isPlaying = isPlaying,
                                progressProvider = progressProvider,
                                showWaveform = false,
                                visualizerData = remember { FloatArray(0) },
                                currentOutputIcon = activeRouteState.kind.toIcon(),
                                coverShape = coverShape,
                                coverScale = coverScale,
                                coverSpin = coverSpin,
                                coverVinylEffect = coverVinylEffect,
                                controlsIconStyle = controlsIconStyle,
                                isControlsFilled = isControlsFilled,
                                useCustomControlsColor = useCustomControlsColor,
                                controlsColorPalette = controlsColorPalette,
                                shape = RoundedCornerShape(24.dp),
                                hasBlurBackground = false,
                                isDarkTheme = isDarkThemeMini,
                                onTogglePlay = {
                                    if (settingsManager.isHapticVibrationEnabled) {
                                        vibrator?.triggerLightVibration()
                                    }
                                    if (isPlaying) playbackManager.pause() else playbackManager.resume()
                                    onIsPlayingChange(!isPlaying)
                                },
                                onExpand = { onIsPlayerExpandedChange(true) },
                                onPrevious = playPrevious,
                                onNext = playNext,
                                onSearchClick = { activeNavTab = "SEARCH" },
                                onScrollToCurrent = null,
                                onMinimize = { onIsPlayerExpandedChange(true) },
                                onCoverPositioned = { bounds -> if (playerExpansionFraction.value <= 0.05f) miniCoverBounds = bounds }
                            )
                        }
                    }
                }

                ExpressiveBottomNavBar(
                    activeTab = activeNavTab,
                    homeLabel = sTabHome,
                    searchLabel = stringResource(R.string.search),
                    libraryLabel = stringResource(R.string.nav_library),
                    onSelectTab = { target ->
                        if (settingsManager.isHapticVibrationEnabled) {
                            vibrator?.triggerLightVibration()
                        }
                        if (selectedAlbum != null) selectedAlbum = null
                        if (selectedPlaylist != null) selectedPlaylist = null
                        if (selectedFolderItem != null) selectedFolderItem = null
                        if (target == "LIBRARY" && (selectedFolder == "HOME" || selectedFolder == "RESUME")) {
                            onSelectedFolderChange(libraryFolders.firstOrNull() ?: "ALL")
                        }
                        activeNavTab = target
                    },
                    useCustomControlsColor = useCustomControlsColor,
                    controlsColorPalette = controlsColorPalette,
                    isDarkTheme = isDarkThemeMini,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = bottomInset + 10.dp)
                )
            }
        }

        // Full Player
        if (isFullPlayerVisible && currentSong != null) {
            FullPlayer(
                song = currentSong,
                isPlaying = isPlaying,
                progress = 0f,
                progressProvider = progressProvider,
                onProgressChange = { newProgress -> 
                    onPlaybackProgressChange(newProgress)
                    playbackManager.seekTo(newProgress)
                },
                onTogglePlay = { 
                    if (settingsManager.isHapticVibrationEnabled) {
                        vibrator?.triggerLightVibration()
                    }
                    if (isPlaying) playbackManager.pause() else playbackManager.resume()
                    onIsPlayingChange(!isPlaying)
                },
                onMinimize = { onIsPlayerExpandedChange(false) },
                onNext = playNext,
                onPrevious = playPrevious,
                onRefreshSongs = onRefreshSongs,
                onSyncFavorite = { songId, isFav -> musicViewModel.syncFavoriteStatusInMemory(songId, isFav) },
                showWaveform = playbackManager.isFullPlayerVisualizerEnabled,
                onToggleWaveform = {}, // Not used anymore as we have settings sheet
                coverShape = coverShape,
                coverScale = coverScale,
                coverSpin = coverSpin,
                coverVinylEffect = coverVinylEffect,
                controlsIconStyle = controlsIconStyle,
                isControlsFilled = isControlsFilled,
                useCustomControlsColor = useCustomControlsColor,
                controlsColorPalette = controlsColorPalette,
                isPlayerGradientBackgroundEnabled = isPlayerGradientBackgroundEnabled,
                onShowLyrics = {
                    val intent = Intent(context, LyricsActivity::class.java)
                    context.startActivity(intent)
                },
                onRequestAudioPermission = onRequestAudioPermission,
                onArtistClick = { artistName ->
                    val artistSongs = visibleSongs.filter { it.artist.trim().equals(artistName.trim(), ignoreCase = true) }
                    val artistAlbum = Album(
                        id = artistName.hashCode().toLong(),
                        name = artistName,
                        artist = "",
                        albumArtUri = artistSongs.firstOrNull()?.albumArtUri,
                        coverUrl = artistSongs.firstOrNull()?.coverUrl,
                        songs = artistSongs.sortedBy { it.title }
                    )
                    selectedAlbum = artistAlbum
                    isAlbumView = false
                    onIsPlayerExpandedChange(false)
                    onSelectedFolderChange("ARTISTS")
                },
                onAlbumClick = { albumName ->
                    val matchedAlbum = albumsList.firstOrNull { it.name.trim().equals(albumName.trim(), ignoreCase = true) }
                        ?: run {
                            val albumSongs = visibleSongs.filter { it.album.trim().equals(albumName.trim(), ignoreCase = true) }
                            Album(
                                id = albumName.hashCode().toLong(),
                                name = albumName,
                                artist = albumSongs.firstOrNull()?.artist ?: "",
                                albumArtUri = albumSongs.firstOrNull()?.albumArtUri,
                                coverUrl = albumSongs.firstOrNull()?.coverUrl,
                                songs = albumSongs.sortedBy { it.title }
                            )
                        }
                    selectedAlbum = matchedAlbum
                    isAlbumView = true
                    onIsPlayerExpandedChange(false)
                    onSelectedFolderChange("ALBUMS")
                },
                expansionFraction = 1f,
                expansionFractionProvider = expansionProgressProvider,
                miniCoverBounds = miniCoverBounds
            )
        }
    }

    if (isFullPlayerVisible) {
        BackHandler {
            onIsPlayerExpandedChange(false)
        }
    }

    val shouldStopOnClose = stopOnTaskRemovedSetting.value
    BackHandler(enabled = !isPlayerExpanded && selectedAlbum == null && selectedPlaylist == null && selectedFolderItem == null && !showSearchScreen && shouldStopOnClose) {
        val pm = PlaybackManager.getInstance(context)
        pm.pause()
        val intent = Intent(context, MusicService::class.java).apply {
            action = MusicService.ACTION_DISMISS
        }
        context.startService(intent)
        (context as? Activity)?.finishAffinity()
    }

    // Search Screen Overlay
    AnimatedVisibility(
        visible = showSearchScreen,
        enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 }),
        modifier = Modifier.fillMaxSize()
    ) {
        SearchScreen(
            viewModel = musicViewModel,
            allFolders = visibleFolders,
            onDismiss = { showSearchScreen = false },
            onSongClick = { song, queue, category, parentId ->
                val useAllContext = parentId == -300L
                playbackManager.play(song, queue, playlistId = if (useAllContext) -100L else parentId, category = if (useAllContext) "ALL" else category)
                onCurrentSongChange(song)
                onIsPlayingChange(true)
                onSelectedFolderChange(if (useAllContext) "ALL" else category)
                showSearchScreen = false
            },
            onPlayAll = { matchedSongs, shuffleOn ->
                playbackManager.play(matchedSongs.first(), matchedSongs, playlistId = -300L, category = "ALL", shuffleMode = shuffleOn)
                onCurrentSongChange(matchedSongs.first())
                onIsPlayingChange(true)
                onSelectedFolderChange("HOME")
                showSearchScreen = false
            },
            onNavigateToAlbum = { album ->
                selectedAlbum = album
                isAlbumView = true
                showSearchScreen = false
                onSelectedFolderChange("ALBUMS")
            },
            onNavigateToPlaylist = { playlist ->
                selectedPlaylist = playlist
                showSearchScreen = false
                onSelectedFolderChange("PLAYLISTS")
            },
            onNavigateToFolder = { folder ->
                onSelectedFolderChange("FOLDERS")
                selectedFolderItem = folder
                showSearchScreen = false
            },
            onOptionsClick = { song ->
                optionsSong = song
                showOptionsSheet = true
            },
            onFavoriteClick = { song ->
                playbackManager.toggleFavorite(song)?.let { updated ->
                    musicViewModel.syncFavoriteStatusInMemory(updated.id, updated.isFavorite)
                }
            },
            currentlyPlayingId = currentSong?.id,
            activeCategory = playbackManager.activeCategory,
            activePlaylistId = playbackManager.activePlaylistId
        )
    }
    var pendingMetadataRetry by remember { mutableStateOf<(() -> Unit)?>(null) }
    val metadataWriteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val retry = pendingMetadataRetry
        pendingMetadataRetry = null
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            retry?.invoke()
        } else {
            Toast.makeText(context, resources.getString(R.string.edit_metadata_write_denied), Toast.LENGTH_SHORT).show()
        }
    }

    if (showEditSheet) {
        editingSong?.let { song ->
            EditSongBottomSheet(
                song = song,
                onDismiss = { showEditSheet = false },
                onRestore = {
                    musicViewModel.restoreOriginalMetadata(
                        song = song,
                        onSuccess = {
                            val updatedSong = musicViewModel.allSongs.find { it.id == song.id }
                            if (updatedSong != null && currentSong?.id == song.id) {
                                playbackManager.updateSongMetadata(updatedSong)
                                onCurrentSongChange(updatedSong)
                            }
                            Toast.makeText(context, resources.getString(R.string.info_restored), Toast.LENGTH_SHORT).show()
                            showEditSheet = false
                        }
                    )
                },
                onSave = { updatedTitle, updatedArtist, updatedAlbum, updatedGenre, updatedCoverUri ->
                    fun performSave() {
                        musicViewModel.updateMetadata(
                            song = song,
                            title = updatedTitle,
                            artist = updatedArtist,
                            album = updatedAlbum,
                            genre = updatedGenre,
                            coverUri = updatedCoverUri,
                            onSuccess = { updatedSong ->
                                if (currentSong?.id == song.id) {
                                    playbackManager.updateSongMetadata(updatedSong)
                                    onCurrentSongChange(updatedSong)
                                } else {
                                    playbackManager.updateSongMetadata(updatedSong)
                                }
                                Toast.makeText(context, resources.getString(R.string.info_updated), Toast.LENGTH_SHORT).show()
                                showEditSheet = false
                            },
                            onNeedsWritePermission = { intentSender ->
                                pendingMetadataRetry = { performSave() }
                                metadataWriteLauncher.launch(
                                    androidx.activity.result.IntentSenderRequest.Builder(intentSender).build()
                                )
                            },
                            onUnsupportedFormat = {
                                Toast.makeText(context, resources.getString(R.string.edit_metadata_unsupported_format), Toast.LENGTH_LONG).show()
                            },
                            onError = {
                                Toast.makeText(context, resources.getString(R.string.edit_metadata_write_failed), Toast.LENGTH_LONG).show()
                            },
                        )
                    }
                    performSave()
                }
            )
        }
    }

    val currentOptionsSong = optionsSong
    if (showOptionsSheet && currentOptionsSong != null) {
        SongOptionsBottomSheet(
            song = currentOptionsSong,
            onDismiss = { showOptionsSheet = false },
            onAddToPlaylistClick = { showMainAddToPlaylistDialog = true },
            onEditMetadataClick = {
                if (dev.azagra.music.library.EditableAudioFormats.canEditSong(currentOptionsSong)) {
                    editingSong = currentOptionsSong
                    showEditSheet = true
                } else {
                    Toast.makeText(context, resources.getString(R.string.edit_metadata_unsupported_format), Toast.LENGTH_LONG).show()
                }
            },
            onDeleteClick = {
                songToDelete = optionsSong
                showDeleteDialog = true
            },
            onHideClick = {
                songToHide = optionsSong
                showHideDialog = true
            }
        )
    }

    if (showSortSheet) {
        val sectionOptions = when {
            selectedPlaylist != null || selectedAlbum != null || selectedFolderItem != null -> null
            selectedFolder == "ALBUMS" -> listOf(
                "ALPHABETICAL" to R.string.sort_alphabetical,
                "ARTIST" to R.string.sort_artist,
                "TRACK_COUNT" to R.string.sort_track_count,
                "DATE_ADDED" to R.string.sort_date_added,
                "DURATION" to R.string.sort_duration
            )
            selectedFolder == "ARTISTS" -> listOf(
                "ALPHABETICAL" to R.string.sort_alphabetical,
                "TRACK_COUNT" to R.string.sort_track_count,
                "ALBUM_COUNT" to R.string.sort_album_count
            )
            selectedFolder == "GENRES" -> listOf(
                "ALPHABETICAL" to R.string.sort_alphabetical,
                "TRACK_COUNT" to R.string.sort_track_count
            )
            selectedFolder == "PLAYLISTS" -> listOf(
                "ALPHABETICAL" to R.string.sort_alphabetical,
                "DATE_ADDED" to R.string.sort_date_added,
                "TRACK_COUNT" to R.string.sort_track_count
            )
            selectedFolder == "FOLDERS" -> listOf(
                "ALPHABETICAL" to R.string.sort_alphabetical,
                "TRACK_COUNT" to R.string.sort_track_count
            )
            else -> null
        }

        SortBottomSheet(
            sortOption = activeSortOption,
            isSortAscending = activeIsSortAscending,
            isCaseSensitive = activeIsCaseSensitive,
            allowCustomOrder = selectedPlaylist != null,
            availableOptions = sectionOptions,
            onSortSettingsChange = { option, ascending, caseSensitive ->
                activeSortOption = option
                activeIsSortAscending = ascending
                activeIsCaseSensitive = caseSensitive
                settingsManager.setSortOption(currentSortKey, option)
                settingsManager.setIsSortAscending(currentSortKey, ascending)
                settingsManager.setIsCaseSensitiveSort(currentSortKey, caseSensitive)
                if (playbackManager.activePlaylistId == activeContextId) {
                    playbackManager.setSortSettings(option, ascending)
                }
            },
            onDismiss = { showSortSheet = false }
        )
    }

    val deleteTargetSong = songToDelete
    if (showDeleteDialog && deleteTargetSong != null) {
        val targetSong = deleteTargetSong
        val blurColors = rememberBlurSheetColors(targetSong)

        Dialog(
            onDismissRequest = { showDeleteDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            AppBlurBackdrop(
                hasBlurBackground = blurColors.hasBlur,
                isDarkTheme = blurColors.isDark,
                currentSong = targetSong,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .widthIn(max = 400.dp),
                shape = RoundedCornerShape(28.dp),
                isSheet = true
            ) {
                Surface(
                    color = if (blurColors.hasBlur) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.delete_song),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = blurColors.textColor
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = stringResource(R.string.delete_song_warning),
                            style = MaterialTheme.typography.bodyMedium,
                            color = blurColors.textSecondaryColor
                        )
                        Spacer(modifier = Modifier.height(24.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = { showDeleteDialog = false },
                                modifier = Modifier.bounceClick()
                            ) {
                                Text(
                                    text = stringResource(R.string.cancel),
                                    color = blurColors.textSecondaryColor
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            TextButton(
                                onClick = {
                                    val song = targetSong
                                    showDeleteDialog = false
                                    
                                    // If current song is deleted, skip to next (respect pause state)
                                    if (currentSong?.id == song.id) {
                                        playbackManager.playNextFromService(startPlayback = isPlaying)
                                    }
                                    
                                    musicViewModel.prepareDeleteSong(song)
                                    musicViewModel.deleteSong(
                                        song = song,
                                        onNeedsIntentSender = { intentSender ->
                                            pendingDeleteSong = song
                                            deleteLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                                        },
                                        onDeleted = {
                                            playbackManager.removeFromQueue(song.id)
                                            coroutineScope.launch {
                                                snackbarHostState.showSnackbar(
                                                    message = resources.getString(R.string.song_deleted),
                                                    duration = SnackbarDuration.Short
                                                )
                                            }
                                        }
                                    )
                                },
                                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier.bounceClick()
                            ) {
                                Text(stringResource(R.string.delete), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }

    val hideTargetSong = songToHide
    if (showHideDialog && hideTargetSong != null) {
        val targetSong = hideTargetSong
        val blurColors = rememberBlurSheetColors(targetSong)

        Dialog(
            onDismissRequest = { showHideDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            AppBlurBackdrop(
                hasBlurBackground = blurColors.hasBlur,
                isDarkTheme = blurColors.isDark,
                currentSong = targetSong,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .widthIn(max = 400.dp),
                shape = RoundedCornerShape(28.dp),
                isSheet = true
            ) {
                Surface(
                    color = if (blurColors.hasBlur) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.hide_from_library),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = blurColors.textColor
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = stringResource(R.string.hide_song_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = blurColors.textSecondaryColor
                        )
                        Spacer(modifier = Modifier.height(24.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = { showHideDialog = false },
                                modifier = Modifier.bounceClick()
                            ) {
                                Text(
                                    text = stringResource(R.string.cancel),
                                    color = blurColors.textSecondaryColor
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            TextButton(
                                onClick = {
                                    val song = targetSong
                                    showHideDialog = false

                                    if (currentSong?.id == song.id) {
                                        playbackManager.playNextFromService(startPlayback = isPlaying)
                                    }
                                    playbackManager.removeFromQueue(song.id)
                                    settingsManager.hideSong(song)
                                    Toast.makeText(context, resources.getString(R.string.song_hidden_success), Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.bounceClick()
                            ) {
                                Text(
                                    text = stringResource(R.string.hide),
                                    fontWeight = FontWeight.Bold,
                                    color = blurColors.primaryTint
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val addPlaylistSong = optionsSong
    if (showMainAddToPlaylistDialog && addPlaylistSong != null) {
        AddToPlaylistDialog(
            song = addPlaylistSong,
            viewModel = musicViewModel,
            playbackManager = playbackManager,
            onDismiss = { showMainAddToPlaylistDialog = false }
        )
    }

    if (showSectionMenuSheet) {
        val blurColors = rememberBlurSheetColors(currentSong)
        ModalBottomSheet(
            onDismissRequest = { showSectionMenuSheet = false },
            containerColor = blurColors.containerColor,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = null,
            scrimColor = if (blurColors.hasBlur && !blurColors.isDark) Color.Black.copy(alpha = 0.14f) else BottomSheetDefaults.ScrimColor,
            contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
        ) {
            AppBlurBackdrop(
                hasBlurBackground = blurColors.hasBlur,
                isDarkTheme = blurColors.isDark,
                currentSong = currentSong,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                isSheet = true
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        BottomSheetDefaults.DragHandle(
                            color = if (blurColors.hasBlur) Color.White.copy(alpha = 0.5f) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = stringResource(R.string.sections_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = blurColors.textColor,
                        modifier = Modifier.padding(start = 8.dp, bottom = 16.dp)
                    )

                    folders.forEach { folder ->
                        val isSelected = selectedFolder == folder
                        val isDefaultSection = defaultSectionTab == folder
                        val label = when (folder) {
                            "HOME", "RESUME" -> sTabHome
                            "MIXES" -> sTabMixes
                            "ALL" -> sTabAll
                            "FAVORITES" -> sTabFavorites
                            "ALBUMS" -> sTabAlbums
                            "ARTISTS" -> sTabArtists
                            "GENRES" -> sTabGenres
                            "PLAYLISTS" -> sTabPlaylists
                            "FOLDERS" -> sTabFolders
                            else -> folder
                        }

                        Surface(
                            onClick = {
                                onSelectedFolderChange(folder)
                                showSectionMenuSheet = false
                            },
                            shape = RoundedCornerShape(20.dp),
                            color = if (isSelected) (if (blurColors.hasBlur) blurColors.primaryTint.copy(alpha = 0.25f) else MaterialTheme.colorScheme.primaryContainer) else blurColors.itemContainerColor,
                            border = if (isSelected) BorderStroke(1.dp, blurColors.primaryTint.copy(alpha = 0.5f)) else blurColors.itemBorderColor?.let { BorderStroke(1.dp, it) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .bounceClick()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (isSelected) blurColors.primaryTint else (if (blurColors.hasBlur) blurColors.textColor.copy(alpha = 0.1f) else MaterialTheme.colorScheme.surfaceContainerHigh),
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        val iconTint = if (isSelected) (if (blurColors.hasBlur && blurColors.isDark) Color.Black else MaterialTheme.colorScheme.onPrimary) else blurColors.textSecondaryColor
                                        when (folder) {
                                            "HOME", "RESUME" -> Icon(Icons.Default.Home, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
                                            "MIXES" -> Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
                                            "ALL" -> Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
                                            "ALBUMS" -> Icon(Icons.Default.Album, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
                                            "ARTISTS" -> Icon(Icons.Default.Person, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
                                            "GENRES" -> Icon(Icons.Default.Category, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
                                            "PLAYLISTS" -> Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
                                            "FOLDERS" -> Icon(Icons.Default.Folder, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
                                            "FAVORITES" -> Icon(Icons.Default.FavoriteBorder, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
                                            else -> Icon(Icons.Default.Folder, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.width(16.dp))
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) (if (blurColors.hasBlur) blurColors.textColor else MaterialTheme.colorScheme.onPrimaryContainer) else blurColors.textColor,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        if (settingsManager.isHapticVibrationEnabled) {
                                            vibrator?.triggerLightVibration()
                                        }
                                        if (isDefaultSection) {
                                            onDefaultSectionTabChange("")
                                        } else {
                                            onDefaultSectionTabChange(folder)
                                            onSelectedFolderChange(folder)
                                        }
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isDefaultSection) Icons.Default.Bookmark else Icons.Outlined.BookmarkBorder,
                                        contentDescription = if (isDefaultSection) "Restaurar estado predeterminado" else "Definir como sección favorita al abrir",
                                        tint = if (isDefaultSection) blurColors.primaryTint else (if (blurColors.hasBlur) Color.White.copy(alpha = 0.55f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)),
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                if (isSelected) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = blurColors.primaryTint,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }

    if (showAudioRouteSheet) {
        AudioOutputSelectorSheet(
            playbackManager = playbackManager,
            routeState = activeRouteState,
            onDismiss = { showAudioRouteSheet = false }
        )
    }

    if (showUpdateSheet) {
        UpdateChangelogSheet(
            previousVersionName = lastVersionName,
            currentVersionName = currentVersionName,
            changelogItems = updateChangelog,
            onDismiss = {
                settingsManager.lastKnownVersionCode = currentVersionCode
                settingsManager.lastKnownVersionName = currentVersionName
                showUpdateSheet = false
            }
        )
    } else {
        availableGitHubRelease?.let { release ->
            AppUpdateAvailableSheet(
                release = release,
                onDismiss = { availableGitHubRelease = null },
                onSkipVersion = {
                    dev.azagra.music.core.AppUpdateManager.skipVersion(context, release.tagName)
                    availableGitHubRelease = null
                }
            )
        }
    }
}

@Composable
private fun ExpressiveScallopLogo(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    noteTint: Color = MaterialTheme.colorScheme.onPrimary
) {
    val rotation = remember { Animatable(0f) }
    val logoLifecycle = LocalLifecycleOwner.current
    val scallopShape = remember { MaterialExpressiveScallopShape(lobes = 8, amplitude = 0.085f) }

    LaunchedEffect(isPlaying, logoLifecycle) {
        if (!isPlaying) {
            rotation.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
            return@LaunchedEffect
        }
        logoLifecycle.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                rotation.animateTo(
                    targetValue = rotation.value + 360f,
                    animationSpec = tween(durationMillis = 12000, easing = LinearEasing)
                )
                if (rotation.value >= 3600f) {
                    rotation.snapTo(rotation.value % 360f)
                }
            }
        }
    }

    Box(
        modifier = modifier.size(40.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    rotationZ = rotation.value
                }
                .drawWithCache {
                    val outline = scallopShape.createOutline(size, layoutDirection, this)
                    val path = (outline as Outline.Generic).path
                    onDrawBehind {
                        drawPath(path = path, color = containerColor)
                    }
                }
        )
        Icon(
            painter = painterResource(id = R.drawable.ic_logo_note),
            contentDescription = null,
            tint = noteTint,
            modifier = Modifier.size(28.dp)
        )
    }
}

@Composable
fun ExpressiveBottomNavBar(
    activeTab: String,
    homeLabel: String,
    searchLabel: String,
    libraryLabel: String,
    onSelectTab: (String) -> Unit,
    modifier: Modifier = Modifier,
    useCustomControlsColor: Boolean = false,
    controlsColorPalette: Int = 0,
    isDarkTheme: Boolean = false,
) {
    val colorScheme = MaterialTheme.colorScheme
    val activePrimary = if (useCustomControlsColor) {
        getControlsPrimaryColor(useCustomControlsColor, controlsColorPalette, isDarkTheme)
    } else {
        colorScheme.primary
    }
    val onActivePrimary = if (useCustomControlsColor) {
        if (activePrimary.luminance() > 0.45f) Color(0xFF141316) else Color.White
    } else {
        colorScheme.onPrimary
    }

    val items = remember(homeLabel, searchLabel, libraryLabel) {
        listOf(
            Triple("HOME", homeLabel, Icons.Filled.Home to Icons.Outlined.Home),
            Triple("SEARCH", searchLabel, Icons.Filled.Search to Icons.Outlined.Search),
            Triple("LIBRARY", libraryLabel, Icons.Filled.LibraryMusic to Icons.Outlined.LibraryMusic),
        )
    }

    Surface(
        shape = RoundedCornerShape(36.dp),
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.22f)),
        tonalElevation = 3.dp,
        modifier = modifier.height(72.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { (id, label, icons) ->
                val isSelected = activeTab == id
                val indicatorScale by animateFloatAsState(
                    targetValue = if (isSelected) 1f else 0.94f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                    label = "navItemScale_$id",
                )
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) activePrimary else Color.Transparent,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "navItemBg_$id",
                )
                val contentColor by animateColorAsState(
                    targetValue = if (isSelected) onActivePrimary else colorScheme.onSurfaceVariant,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "navItemTint_$id",
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .graphicsLayer {
                            scaleX = indicatorScale
                            scaleY = indicatorScale
                        }
                        .clip(RoundedCornerShape(30.dp))
                        .background(bgColor)
                        .bounceClick(scaleDown = 0.94f)
                        .clickable { onSelectTab(id) },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = if (isSelected) icons.first else icons.second,
                            contentDescription = label,
                            tint = contentColor,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun UnifiedHeaderPill(
    selectedFolder: String,
    folders: List<String>,
    onSelectedFolderChange: (String) -> Unit,
    showSectionMenuSheet: () -> Unit,
    showSearchScreen: () -> Unit,
    playbackManager: PlaybackManager,
    sTabMixes: String,
    sTabAll: String,
    sTabFavorites: String,
    sTabAlbums: String,
    sTabArtists: String,
    sTabGenres: String,
    sTabPlaylists: String,
    sTabFolders: String,
    modifier: Modifier = Modifier,
    song: Song? = null,
    hasBlurBackground: Boolean = false,
    isDarkTheme: Boolean = false,
    useCustomControlsColor: Boolean = false,
    controlsColorPalette: Int = 0,
    showSearchText: Boolean = true,
    sTabHome: String = "",
    sTabResume: String = sTabHome
) {
    val context = LocalContext.current
    val activePrimary = getControlsPrimaryColor(useCustomControlsColor, controlsColorPalette)
    val surfaceColor = MaterialTheme.colorScheme.surface
    val luma = surfaceColor.red * 0.299f + surfaceColor.green * 0.587f + surfaceColor.blue * 0.114f
    val isDark = if (hasBlurBackground) isDarkTheme else luma < 0.5f

    val outerPillColor = if (hasBlurBackground) {
        MaterialTheme.colorScheme.surface
    } else if (isDark) {
        MaterialTheme.colorScheme.surfaceContainerHighest
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }

    val selectedBg = if (useCustomControlsColor) {
        activePrimary
    } else if (hasBlurBackground) {
        if (isDark) Color.White.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.35f)
    } else if (isDark) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.primary
    }

    val onSelected = if (hasBlurBackground) {
        Color.White
    } else if (useCustomControlsColor) {
        if (selectedBg.luminance() > 0.45f) Color(0xFF141316) else Color.White
    } else if (isDark) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onPrimary
    }

    val searchTextColor = if (hasBlurBackground) {
        Color.White.copy(alpha = 0.85f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    val searchIconBg = if (useCustomControlsColor) {
        activePrimary.copy(alpha = 0.25f)
    } else if (hasBlurBackground) {
        Color.White.copy(alpha = 0.2f)
    } else {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    }

    val searchIconTint = if (useCustomControlsColor) {
        activePrimary
    } else if (hasBlurBackground) {
        Color.White
    } else {
        MaterialTheme.colorScheme.primary
    }

    val entranceNudge = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        entranceNudge.animateTo(
            targetValue = 28f,
            animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing)
        )
        entranceNudge.animateTo(
            targetValue = 0f,
            animationSpec = spring(dampingRatio = 0.5f, stiffness = 300f)
        )
    }

    val sectionPillScale = remember { Animatable(1f) }
    LaunchedEffect(selectedFolder) {
        sectionPillScale.snapTo(0.88f)
        sectionPillScale.animateTo(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.45f, stiffness = 350f)
        )
    }

    Surface(
        shape = RoundedCornerShape(35.dp),
        color = outerPillColor,
        tonalElevation = if (hasBlurBackground) 0.dp else 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .height(70.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (hasBlurBackground) {
                if (song != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .blur(80.dp)
                            .alpha(if (isDark) 0.2f else 0.35f)
                    ) {
                        val pillBlurRequest = remember(song.id, song.coverUrl) {
                            ImageRequest.Builder(context)
                                .data(song.coverUrl ?: song.uri)
                                .crossfade(true)
                                .build()
                        }
                        AsyncImage(
                            model = pillBlurRequest,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    }
                    if (!isDark) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.28f))
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(if (isDark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.06f))
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // LEFT SIDE: Active Section Pill
                val activeLabel = when(selectedFolder) {
                    "HOME", "RESUME" -> if (sTabHome.isNotBlank()) sTabHome else sTabResume
                    "MIXES" -> sTabMixes
                    "ALL" -> sTabAll
                    "FAVORITES" -> sTabFavorites
                    "ALBUMS" -> sTabAlbums
                    "ARTISTS" -> sTabArtists
                    "GENRES" -> sTabGenres
                    "PLAYLISTS" -> sTabPlaylists
                    "FOLDERS" -> sTabFolders
                    else -> selectedFolder
                }

                val isCurrentContext = playbackManager.activeCategory == selectedFolder && playbackManager.currentSong != null && playbackManager.activePlaylistId != -300L

                Surface(
                    onClick = { showSectionMenuSheet() },
                    shape = RoundedCornerShape(35.dp),
                    color = selectedBg,
                    modifier = Modifier
                        .fillMaxHeight()
                        .graphicsLayer {
                            translationX = entranceNudge.value
                            scaleX = sectionPillScale.value
                            scaleY = sectionPillScale.value
                        }
                        .bounceClick()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.size(30.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            when (selectedFolder) {
                                "HOME", "RESUME" -> Icon(Icons.Default.Home, contentDescription = activeLabel, tint = onSelected, modifier = Modifier.size(22.dp))
                                "MIXES" -> Icon(Icons.Default.AutoAwesome, contentDescription = activeLabel, tint = onSelected, modifier = Modifier.size(22.dp))
                                "ALL" -> Icon(Icons.Default.LibraryMusic, contentDescription = activeLabel, tint = onSelected, modifier = Modifier.size(22.dp))
                                "ALBUMS" -> Icon(Icons.Default.Album, contentDescription = activeLabel, tint = onSelected, modifier = Modifier.size(22.dp))
                                "ARTISTS" -> Icon(Icons.Default.Person, contentDescription = activeLabel, tint = onSelected, modifier = Modifier.size(22.dp))
                                "GENRES" -> Icon(Icons.Default.Category, contentDescription = activeLabel, tint = onSelected, modifier = Modifier.size(22.dp))
                                "PLAYLISTS" -> Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = activeLabel, tint = onSelected, modifier = Modifier.size(22.dp))
                                "FOLDERS" -> Icon(Icons.Default.Folder, contentDescription = activeLabel, tint = onSelected, modifier = Modifier.size(22.dp))
                                "FAVORITES" -> Icon(Icons.Default.FavoriteBorder, contentDescription = activeLabel, tint = onSelected, modifier = Modifier.size(22.dp))
                                else -> Icon(Icons.Default.Folder, contentDescription = activeLabel, tint = onSelected, modifier = Modifier.size(22.dp))
                            }
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        AnimatedContent(
                            targetState = activeLabel,
                            transitionSpec = {
                                fadeIn(animationSpec = tween(200)) + slideInHorizontally { it / 2 } togetherWith
                                    fadeOut(animationSpec = tween(150)) + slideOutHorizontally { -it / 2 }
                            },
                            label = "section_label"
                        ) { label ->
                            Text(
                                text = label,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = onSelected
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = onSelected.copy(alpha = 0.8f),
                            modifier = Modifier.size(20.dp)
                        )
                        if (isCurrentContext) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .background(onSelected, CircleShape)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                // RIGHT SIDE: Search Bar (Text + Icon)
                Row(
                    modifier = Modifier
                        .bounceClick()
                        .clip(RoundedCornerShape(26.dp))
                        .clickable { showSearchScreen() }
                        .padding(
                            start = if (showSearchText) 12.dp else 6.dp,
                            end = if (showSearchText) 10.dp else 6.dp,
                            top = 6.dp,
                            bottom = 6.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AnimatedVisibility(
                        visible = showSearchText,
                        enter = fadeIn(tween(200)) + expandHorizontally(),
                        exit = fadeOut(tween(150)) + shrinkHorizontally()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.search),
                                color = searchTextColor,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = searchIconBg,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = stringResource(R.string.search),
                                tint = searchIconTint,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}



