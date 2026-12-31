package dev.azagra.music.ui.activities

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.azagra.music.BuildConfig
import dev.azagra.music.R
import dev.azagra.music.core.AppUpdateManager
import dev.azagra.music.core.GitHubReleaseInfo
import dev.azagra.music.core.ManualOtaCheckOutcome
import dev.azagra.music.core.ManualOtaStatus
import dev.azagra.music.core.OtaVersion
import dev.azagra.music.core.runSafeUnit
import dev.azagra.music.tools.PlaybackManager
import dev.azagra.music.tools.SettingsManager
import dev.azagra.music.tools.Song
import dev.azagra.music.ui.components.AppBlurBackdrop
import dev.azagra.music.ui.components.rememberBlurSheetColors
import dev.azagra.music.ui.sheets.AppUpdateAvailableSheet
import dev.azagra.music.ui.theme.MusicTheme
import dev.azagra.music.ui.theme.quicksand
import dev.azagra.music.ui.utils.bounceClick
import kotlinx.coroutines.launch

@Immutable
private data class OpenSourceLibraryInfo(
    val name: String,
    val artifact: String,
    val version: String,
    val license: String,
    val icon: ImageVector,
    val url: String,
)

private fun buildOpenSourceLibraries(): List<OpenSourceLibraryInfo> = listOfNotNull(
    OpenSourceLibraryInfo(
        name = "Kotlin",
        artifact = "org.jetbrains.kotlin:kotlin-stdlib",
        version = BuildConfig.LIB_KOTLIN_VERSION,
        license = "Apache-2.0",
        icon = Icons.Default.Code,
        url = "https://kotlinlang.org/",
    ),
    OpenSourceLibraryInfo(
        name = "Kotlinx Coroutines",
        artifact = "org.jetbrains.kotlinx:kotlinx-coroutines-android",
        version = BuildConfig.LIB_COROUTINES_VERSION,
        license = "Apache-2.0",
        icon = Icons.Default.Sync,
        url = "https://github.com/Kotlin/kotlinx.coroutines",
    ),
    OpenSourceLibraryInfo(
        name = "Jetpack Compose",
        artifact = "androidx.compose:compose-bom",
        version = BuildConfig.LIB_COMPOSE_BOM_VERSION,
        license = "Apache-2.0",
        icon = Icons.Default.Widgets,
        url = "https://developer.android.com/jetpack/compose",
    ),
    OpenSourceLibraryInfo(
        name = "Material 3 Expressive",
        artifact = "androidx.compose.material3:material3",
        version = BuildConfig.LIB_MATERIAL3_VERSION,
        license = "Apache-2.0",
        icon = Icons.Default.Layers,
        url = "https://m3.material.io/",
    ),
    OpenSourceLibraryInfo(
        name = "AndroidX Media3 (ExoPlayer)",
        artifact = "androidx.media3:media3-exoplayer",
        version = BuildConfig.LIB_MEDIA3_VERSION,
        license = "Apache-2.0",
        icon = Icons.Default.LibraryMusic,
        url = "https://github.com/androidx/media",
    ),
    OpenSourceLibraryInfo(
        name = "NextLib Media3 Extension",
        artifact = "io.github.anilbeesetti:nextlib-media3ext",
        version = BuildConfig.LIB_NEXTLIB_VERSION,
        license = "GPL-3.0",
        icon = Icons.Default.GraphicEq,
        url = "https://github.com/anilbeesetti/nextlib",
    ),
    OpenSourceLibraryInfo(
        name = "FFmpeg",
        artifact = "org.ffmpeg:ffmpeg",
        version = BuildConfig.LIB_FFMPEG_VERSION,
        license = "GPL-3.0",
        icon = Icons.Default.Audiotrack,
        url = "https://ffmpeg.org/",
    ),
    OpenSourceLibraryInfo(
        name = "AndroidX Room 3",
        artifact = "androidx.room3:room3-runtime",
        version = BuildConfig.LIB_ROOM_VERSION,
        license = "Apache-2.0",
        icon = Icons.Default.Storage,
        url = "https://developer.android.com/training/data-storage/room",
    ),
    OpenSourceLibraryInfo(
        name = "OkHttp",
        artifact = "com.squareup.okhttp3:okhttp",
        version = BuildConfig.LIB_OKHTTP_VERSION,
        license = "Apache-2.0",
        icon = Icons.Default.CloudQueue,
        url = "https://square.github.io/okhttp/",
    ),
    OpenSourceLibraryInfo(
        name = "Coil",
        artifact = "io.coil-kt.coil3:coil-compose",
        version = BuildConfig.LIB_COIL_VERSION,
        license = "Apache-2.0",
        icon = Icons.Default.Image,
        url = "https://github.com/coil-kt/coil",
    ),
    OpenSourceLibraryInfo(
        name = "AndroidX Core KTX",
        artifact = "androidx.core:core-ktx",
        version = BuildConfig.LIB_CORE_KTX_VERSION,
        license = "Apache-2.0",
        icon = Icons.Default.Layers,
        url = "https://developer.android.com/jetpack/androidx/releases/core",
    ),
    OpenSourceLibraryInfo(
        name = "AndroidX Activity Compose",
        artifact = "androidx.activity:activity-compose",
        version = BuildConfig.LIB_ACTIVITY_COMPOSE_VERSION,
        license = "Apache-2.0",
        icon = Icons.Default.Widgets,
        url = "https://developer.android.com/jetpack/androidx/releases/activity",
    ),
    OpenSourceLibraryInfo(
        name = "AndroidX Lifecycle",
        artifact = "androidx.lifecycle:lifecycle-runtime-ktx",
        version = BuildConfig.LIB_LIFECYCLE_VERSION,
        license = "Apache-2.0",
        icon = Icons.Default.Memory,
        url = "https://developer.android.com/topic/libraries/architecture/lifecycle",
    ),
    OpenSourceLibraryInfo(
        name = "AndroidX AppCompat",
        artifact = "androidx.appcompat:appcompat",
        version = BuildConfig.LIB_APPCOMPAT_VERSION,
        license = "Apache-2.0",
        icon = Icons.Default.Layers,
        url = "https://developer.android.com/jetpack/androidx/releases/appcompat",
    ),
    OpenSourceLibraryInfo(
        name = "AndroidX Media",
        artifact = "androidx.media:media",
        version = BuildConfig.LIB_MEDIA_VERSION,
        license = "Apache-2.0",
        icon = Icons.Default.Audiotrack,
        url = "https://developer.android.com/jetpack/androidx/releases/media",
    ),
    OpenSourceLibraryInfo(
        name = "AndroidX Biometric",
        artifact = "androidx.biometric:biometric",
        version = BuildConfig.LIB_BIOMETRIC_VERSION,
        license = "Apache-2.0",
        icon = Icons.Default.Security,
        url = "https://developer.android.com/jetpack/androidx/releases/biometric",
    ),
    OpenSourceLibraryInfo(
        name = "AndroidX DocumentFile",
        artifact = "androidx.documentfile:documentfile",
        version = BuildConfig.LIB_DOCUMENTFILE_VERSION,
        license = "Apache-2.0",
        icon = Icons.Default.Storage,
        url = "https://developer.android.com/jetpack/androidx/releases/documentfile",
    ),
    OpenSourceLibraryInfo(
        name = "AndroidX ProfileInstaller",
        artifact = "androidx.profileinstaller:profileinstaller",
        version = BuildConfig.LIB_PROFILEINSTALLER_VERSION,
        license = "Apache-2.0",
        icon = Icons.Default.Speed,
        url = "https://developer.android.com/topic/performance/baselineprofiles",
    ),
    if (BuildConfig.HAS_NOTHING_GLYPH) {
        OpenSourceLibraryInfo(
            name = "Nothing Glyph Matrix SDK",
            artifact = "com.nothing.ketchum:glyph-matrix-sdk",
            version = BuildConfig.LIB_NOTHING_GLYPH_VERSION,
            license = "Nothing SDK",
            icon = Icons.Default.Lightbulb,
            url = "https://github.com/Nothing-Developer-Programme/Glyph-Developer-Kit",
        )
    } else {
        null
    },
    OpenSourceLibraryInfo(
        name = "TagLib (Android)",
        artifact = "io.github.kyant0:taglib",
        version = BuildConfig.LIB_TAGLIB_VERSION,
        license = "Apache-2.0",
        icon = Icons.Default.Audiotrack,
        url = "https://github.com/Kyant0/taglib",
    ),
    OpenSourceLibraryInfo(
        name = "Jaudiotagger",
        artifact = "net.jthink:jaudiotagger",
        version = BuildConfig.LIB_JAUDIOTAGGER_VERSION,
        license = "LGPL-2.1",
        icon = Icons.Default.Audiotrack,
        url = "https://www.jthink.net/jaudiotagger/",
    ),
    OpenSourceLibraryInfo(
        name = "Gson",
        artifact = "com.google.code.gson:gson",
        version = BuildConfig.LIB_GSON_VERSION,
        license = "Apache-2.0",
        icon = Icons.Default.DataObject,
        url = "https://github.com/google/gson",
    ),
    OpenSourceLibraryInfo(
        name = "Core Library Desugaring",
        artifact = "com.android.tools:desugar_jdk_libs_nio",
        version = BuildConfig.LIB_DESUGAR_VERSION,
        license = "GPL-2.0-CE",
        icon = Icons.Default.Code,
        url = "https://developer.android.com/studio/write/java8-support",
    ),
    OpenSourceLibraryInfo(
        name = "Quicksand Font",
        artifact = "google-fonts:quicksand",
        version = "3.004",
        license = "OFL-1.1",
        icon = Icons.Default.FontDownload,
        url = "https://fonts.google.com/specimen/Quicksand",
    ),
)

class AboutActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settingsManager = SettingsManager.getInstance(this)
        enableEdgeToEdge()
        setContent {
            var themeMode by remember { mutableIntStateOf(settingsManager.themeMode) }
            val systemInDarkTheme = isSystemInDarkTheme()
            val targetDarkTheme = when (themeMode) {
                1 -> false
                2 -> true
                else -> systemInDarkTheme
            }
            var useCustomColors by remember { mutableStateOf(settingsManager.useCustomColors) }
            var customColorPalette by remember { mutableIntStateOf(settingsManager.customColorPalette) }
            var useAmoledPitchBlack by remember { mutableStateOf(settingsManager.useAmoledPitchBlack) }

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        themeMode = settingsManager.themeMode
                        useCustomColors = settingsManager.useCustomColors
                        customColorPalette = settingsManager.customColorPalette
                        useAmoledPitchBlack = settingsManager.useAmoledPitchBlack
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            MusicTheme(
                darkTheme = targetDarkTheme,
                useCustomColors = useCustomColors,
                customColorPalette = customColorPalette,
                useAmoledPitchBlack = useAmoledPitchBlack
            ) {
                AboutScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AboutScreen() {
    val context = LocalContext.current
    val resources = LocalResources.current
    val settingsManager = remember { SettingsManager.getInstance(context) }
    val playbackManager = remember { PlaybackManager.getInstance(context) }
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()

    val currentSong = playbackManager.currentSong
    val isDarkTheme = when (settingsManager.themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    val hasBlurBackground = settingsManager.isBlurEnabled &&
        ((isDarkTheme && settingsManager.isBlurDarkMode) || (!isDarkTheme && settingsManager.isBlurLightMode))

    val scrollState = rememberScrollState()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    var showDonateDialog by remember { mutableStateOf(false) }
    var manualOtaStatus by remember { mutableStateOf(ManualOtaStatus.IDLE) }
    var availableRelease by remember { mutableStateOf<GitHubReleaseInfo?>(null) }

    val libraries = remember { buildOpenSourceLibraries() }
    val isPreRelease = remember {
        OtaVersion.parse(BuildConfig.VERSION_NAME)?.isPreRelease == true
    }

    val cardBg = if (hasBlurBackground) {
        if (isDarkTheme) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.22f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val iconBg = if (hasBlurBackground) {
        Color.White.copy(alpha = 0.15f)
    } else {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    }
    val iconTint = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.primary
    val headlineColor = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.onSurface
    val supportingColor = if (hasBlurBackground) {
        Color.White.copy(alpha = 0.75f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    if (showDonateDialog) {
        DonateDialog(
            onDismiss = { showDonateDialog = false },
            hasBlurBackground = hasBlurBackground,
            isDarkTheme = isDarkTheme,
            currentSong = currentSong,
        )
    }

    availableRelease?.let { release ->
        AppUpdateAvailableSheet(
            release = release,
            onDismiss = { availableRelease = null },
            onSkipVersion = {
                AppUpdateManager.skipVersion(context, release.tagName)
                availableRelease = null
            }
        )
    }

    AppBlurBackdrop(
        hasBlurBackground = hasBlurBackground,
        isDarkTheme = isDarkTheme,
        currentSong = currentSong
    ) {
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            containerColor = if (hasBlurBackground && currentSong != null) {
                Color.Transparent
            } else {
                MaterialTheme.colorScheme.background
            },
            topBar = {
                LargeTopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.about),
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.headlineLarge,
                            color = if (hasBlurBackground && currentSong != null) {
                                Color.White
                            } else {
                                MaterialTheme.colorScheme.onBackground
                            }
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = { (context as? android.app.Activity)?.finish() },
                            modifier = Modifier.bounceClick()
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (hasBlurBackground && currentSong != null) {
                                    Color.White.copy(alpha = 0.15f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = stringResource(R.string.cd_back),
                                        tint = if (hasBlurBackground && currentSong != null) {
                                            Color.White
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                }
                                context.startActivity(intent)
                            },
                            modifier = Modifier.bounceClick()
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (hasBlurBackground && currentSong != null) {
                                    Color.White.copy(alpha = 0.15f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.Info,
                                        contentDescription = stringResource(R.string.about),
                                        tint = if (hasBlurBackground && currentSong != null) {
                                            Color.White
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                            }
                        }
                    },
                    scrollBehavior = scrollBehavior,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = if (hasBlurBackground && currentSong != null) {
                            Color.Transparent
                        } else {
                            MaterialTheme.colorScheme.background
                        },
                        scrolledContainerColor = if (hasBlurBackground && currentSong != null) {
                            Color.Transparent
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        titleContentColor = if (hasBlurBackground && currentSong != null) {
                            Color.White
                        } else {
                            MaterialTheme.colorScheme.onBackground
                        }
                    )
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 1. Hero Identity Card (Material 3 Expressive)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    shape = RoundedCornerShape(28.dp),
                    color = cardBg,
                    tonalElevation = 0.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(116.dp)
                        ) {
                            val infiniteTransition = rememberInfiniteTransition(label = "about_logo_rotation")
                            val rotation by infiniteTransition.animateFloat(
                                initialValue = 0f,
                                targetValue = 360f,
                                animationSpec = infiniteRepeatable(
                                    animation = tween(durationMillis = 14000, easing = LinearEasing),
                                    repeatMode = RepeatMode.Restart
                                ),
                                label = "diamond_rotation"
                            )

                            Icon(
                                painter = painterResource(id = R.drawable.ic_logo_diamonds),
                                contentDescription = null,
                                tint = if (hasBlurBackground) {
                                    Color.White.copy(alpha = 0.35f)
                                } else {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .rotate(rotation)
                            )
                            Icon(
                                painter = painterResource(id = R.drawable.ic_logo_note),
                                contentDescription = null,
                                tint = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(116.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = stringResource(R.string.app_name),
                            fontFamily = quicksand,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.headlineMedium,
                            color = headlineColor
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Version + Channel + License pills
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (hasBlurBackground) {
                                    Color.White.copy(alpha = 0.18f)
                                } else {
                                    MaterialTheme.colorScheme.primaryContainer
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Info,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = if (hasBlurBackground) {
                                            Color.White
                                        } else {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        }
                                    )
                                    Text(
                                        text = "v${BuildConfig.VERSION_NAME.removePrefix("v")}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.Bold,
                                        color = if (hasBlurBackground) {
                                            Color.White
                                        } else {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        }
                                    )
                                }
                            }

                            Surface(
                                shape = CircleShape,
                                color = if (hasBlurBackground) {
                                    Color.White.copy(alpha = 0.14f)
                                } else if (isPreRelease) {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.secondaryContainer
                                }
                            ) {
                                val pillTint = when {
                                    hasBlurBackground -> Color.White
                                    isPreRelease -> MaterialTheme.colorScheme.onTertiaryContainer
                                    else -> MaterialTheme.colorScheme.onSecondaryContainer
                                }
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isPreRelease) Icons.Default.Science else Icons.Default.Verified,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = pillTint
                                    )
                                    Text(
                                        text = stringResource(
                                            if (isPreRelease) {
                                                R.string.app_update_channel_prerelease
                                            } else {
                                                R.string.app_update_channel_stable
                                            }
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = pillTint
                                    )
                                }
                            }

                            Surface(
                                shape = CircleShape,
                                color = if (hasBlurBackground) {
                                    Color.White.copy(alpha = 0.12f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Code,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = headlineColor
                                    )
                                    Text(
                                        text = "GPL-3.0",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = headlineColor
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = stringResource(R.string.about_app_tagline),
                            style = MaterialTheme.typography.bodySmall,
                            color = supportingColor,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(18.dp))

                        // GitHub & Donate Action Buttons
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = {
                                    runSafeUnit("AboutActivity", "openGitHubRepo") {
                                        uriHandler.openUri("https://github.com/azagramac/music-app-android")
                                    }
                                },
                                modifier = Modifier
                                    .height(44.dp)
                                    .bounceClick(),
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.primary,
                                    contentColor = if (hasBlurBackground) Color.Black else MaterialTheme.colorScheme.onPrimary
                                )
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_github),
                                    contentDescription = "GitHub",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "GitHub",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }

                            FilledTonalButton(
                                onClick = { showDonateDialog = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .bounceClick(),
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Favorite,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                dev.azagra.music.ui.components.ResponsiveText(
                                    text = stringResource(R.string.donate_title),
                                    targetTextSize = MaterialTheme.typography.labelLarge.fontSize,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                // 2. Integrated OTA Update Check Card (full flavor only; excluded from FOSS / F-Droid)
                if (BuildConfig.HAS_IN_APP_UPDATER) {
                    Spacer(modifier = Modifier.height(12.dp))
                    val isChecking = manualOtaStatus == ManualOtaStatus.CHECKING
                    val statusSubtitle = when (manualOtaStatus) {
                        ManualOtaStatus.IDLE -> stringResource(R.string.app_update_check_desc)
                        ManualOtaStatus.CHECKING -> stringResource(R.string.app_update_checking)
                        ManualOtaStatus.UP_TO_DATE -> stringResource(R.string.app_update_up_to_date)
                        ManualOtaStatus.ERROR -> stringResource(R.string.app_update_check_error)
                    }
                    val leadingIcon = when (manualOtaStatus) {
                        ManualOtaStatus.UP_TO_DATE -> Icons.Default.CheckCircle
                        ManualOtaStatus.ERROR -> Icons.Default.ErrorOutline
                        else -> Icons.Default.CloudDownload
                    }

                    Surface(
                        onClick = {
                            if (!isChecking) {
                                manualOtaStatus = ManualOtaStatus.CHECKING
                                scope.launch {
                                    when (val outcome = AppUpdateManager.checkNow(context)) {
                                        is ManualOtaCheckOutcome.UpdateAvailable -> {
                                            manualOtaStatus = ManualOtaStatus.IDLE
                                            availableRelease = outcome.release
                                        }
                                        is ManualOtaCheckOutcome.UpToDate -> {
                                            manualOtaStatus = ManualOtaStatus.UP_TO_DATE
                                            Toast.makeText(
                                                context,
                                                resources.getString(R.string.app_update_up_to_date),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                        is ManualOtaCheckOutcome.Error -> {
                                            manualOtaStatus = ManualOtaStatus.ERROR
                                            Toast.makeText(
                                                context,
                                                resources.getString(R.string.app_update_check_error),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                        is ManualOtaCheckOutcome.Disabled -> {
                                            manualOtaStatus = ManualOtaStatus.IDLE
                                        }
                                    }
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .bounceClick()
                            .clip(RoundedCornerShape(24.dp)),
                        shape = RoundedCornerShape(24.dp),
                        color = cardBg,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = iconBg,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (isChecking) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.2.dp,
                                            color = iconTint
                                        )
                                    } else {
                                        Icon(
                                            imageVector = leadingIcon,
                                            contentDescription = null,
                                            tint = when (manualOtaStatus) {
                                                ManualOtaStatus.ERROR -> MaterialTheme.colorScheme.error
                                                else -> iconTint
                                            },
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.width(14.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.app_update_check_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = headlineColor
                                )
                                Text(
                                    text = statusSubtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = when (manualOtaStatus) {
                                        ManualOtaStatus.UP_TO_DATE -> iconTint
                                        ManualOtaStatus.ERROR -> MaterialTheme.colorScheme.error
                                        else -> supportingColor
                                    }
                                )
                            }

                            Icon(
                                imageVector = Icons.Default.Sync,
                                contentDescription = null,
                                tint = supportingColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 3. Author / Maintainer Section (Jose L. Azagra - @azagramac)
                SettingsSection(title = stringResource(R.string.author)) {
                    Surface(
                        onClick = {
                            runSafeUnit("AboutActivity", "openAuthorGitHub") {
                                uriHandler.openUri("https://github.com/azagramac")
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 1.dp)
                            .bounceClick()
                            .clip(RoundedCornerShape(24.dp)),
                        shape = RoundedCornerShape(24.dp),
                        color = cardBg,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = iconBg,
                                modifier = Modifier.size(46.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Person,
                                        contentDescription = stringResource(R.string.author_name),
                                        tint = iconTint,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(14.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Jose L. Azagra (@azagramac)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = headlineColor
                                )

                                Spacer(modifier = Modifier.height(3.dp))

                                Text(
                                    text = stringResource(R.string.author_maintainer_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = supportingColor
                                )
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = null,
                                tint = supportingColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 4. Audio Engine & Architecture Highlights
                SettingsSection(title = stringResource(R.string.about_architecture_section)) {
                    SettingsPreferenceItem(
                        headlineText = stringResource(R.string.about_feat_engine_title),
                        supportingText = stringResource(R.string.about_feat_engine_desc),
                        icon = Icons.Default.HighQuality,
                        position = SectionPosition.FIRST,
                        onClick = null
                    )
                    SettingsPreferenceItem(
                        headlineText = stringResource(R.string.about_feat_dsp_title),
                        supportingText = stringResource(R.string.about_feat_dsp_desc),
                        icon = Icons.Default.Equalizer,
                        position = SectionPosition.MIDDLE,
                        onClick = null
                    )
                    SettingsPreferenceItem(
                        headlineText = stringResource(R.string.about_feat_ffmpeg_title),
                        supportingText = stringResource(R.string.about_feat_ffmpeg_desc),
                        icon = Icons.Default.GraphicEq,
                        position = SectionPosition.MIDDLE,
                        onClick = null
                    )
                    SettingsPreferenceItem(
                        headlineText = stringResource(R.string.about_feat_ecosystem_title),
                        supportingText = stringResource(R.string.about_feat_ecosystem_desc),
                        icon = Icons.Default.BluetoothAudio,
                        position = SectionPosition.LAST,
                        onClick = null
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                // 5. Open Source Licenses with Exact Version Used (aligned with androidtv-launcher)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.open_source_licenses_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (hasBlurBackground) Color.White else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "GPL-3.0 • ${libraries.size}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = supportingColor
                    )
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    libraries.forEachIndexed { index, lib ->
                        val shape = when {
                            libraries.size == 1 -> RoundedCornerShape(24.dp)
                            index == 0 -> RoundedCornerShape(
                                topStart = 24.dp,
                                topEnd = 24.dp,
                                bottomStart = 6.dp,
                                bottomEnd = 6.dp
                            )
                            index == libraries.lastIndex -> RoundedCornerShape(
                                topStart = 6.dp,
                                topEnd = 6.dp,
                                bottomStart = 24.dp,
                                bottomEnd = 24.dp
                            )
                            else -> RoundedCornerShape(6.dp)
                        }

                        OpenSourceLicenseRow(
                            lib = lib,
                            shape = shape,
                            cardBg = cardBg,
                            iconBg = iconBg,
                            iconTint = iconTint,
                            headlineColor = headlineColor,
                            supportingColor = supportingColor,
                            hasBlurBackground = hasBlurBackground,
                            onClick = {
                                runSafeUnit("AboutActivity", "openLibraryUrl") {
                                    uriHandler.openUri(lib.url)
                                }
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Discreet single-line open-source attribution footnote
                Text(
                    text = stringResource(R.string.about_upstream_footnote),
                    style = MaterialTheme.typography.labelSmall,
                    color = supportingColor.copy(alpha = 0.72f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                )

                Spacer(modifier = Modifier.height(28.dp))
            }
        }
    }
}

@Composable
private fun OpenSourceLicenseRow(
    lib: OpenSourceLibraryInfo,
    shape: RoundedCornerShape,
    cardBg: Color,
    iconBg: Color,
    iconTint: Color,
    headlineColor: Color,
    supportingColor: Color,
    hasBlurBackground: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = shape,
        color = cardBg,
        modifier = Modifier
            .fillMaxWidth()
            .bounceClick()
            .clip(shape)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = iconBg,
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = lib.icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = lib.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = headlineColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${lib.artifact} • ${lib.license}",
                    style = MaterialTheme.typography.labelSmall,
                    color = supportingColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Surface(
                shape = CircleShape,
                color = if (hasBlurBackground) {
                    Color.White.copy(alpha = 0.16f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
                border = BorderStroke(
                    width = 1.dp,
                    color = if (hasBlurBackground) {
                        Color.White.copy(alpha = 0.25f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                    }
                )
            ) {
                Text(
                    text = "v${lib.version}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold,
                    color = headlineColor,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
fun DonateDialog(
    onDismiss: () -> Unit,
    hasBlurBackground: Boolean = false,
    isDarkTheme: Boolean = false,
    currentSong: Song? = null
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val uriHandler = LocalUriHandler.current
    val song = currentSong ?: remember { PlaybackManager.getInstance(context).currentSong }
    val blurColors = rememberBlurSheetColors(song)
    var showTron by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AppBlurBackdrop(
            hasBlurBackground = blurColors.hasBlur,
            isDarkTheme = blurColors.isDark,
            currentSong = song,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .widthIn(max = 420.dp),
            shape = RoundedCornerShape(28.dp),
            isSheet = true
        ) {
            Surface(
                color = Color.Transparent,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (blurColors.hasBlur) {
                            blurColors.primaryTint.copy(alpha = 0.2f)
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        },
                        modifier = Modifier.size(56.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Favorite,
                                contentDescription = null,
                                tint = if (blurColors.hasBlur) {
                                    blurColors.primaryTint
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = stringResource(R.string.donate_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        fontFamily = quicksand,
                        color = blurColors.textColor,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = stringResource(R.string.donate_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = blurColors.textSecondaryColor,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(20.dp))

                    // PayPal Option Card
                    Surface(
                        onClick = { uriHandler.openUri("https://paypal.me/AzagraMac") },
                        shape = RoundedCornerShape(20.dp),
                        color = if (blurColors.hasBlur) {
                            blurColors.itemContainerColor
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .bounceClick()
                            .clip(RoundedCornerShape(20.dp))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (blurColors.hasBlur) {
                                    blurColors.primaryTint.copy(alpha = 0.2f)
                                } else {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                },
                                modifier = Modifier.size(42.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.LocalCafe,
                                        contentDescription = null,
                                        tint = blurColors.primaryTint,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(14.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.paypal),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = blurColors.textColor
                                )
                                Text(
                                    text = "paypal.me/AzagraMac",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = blurColors.textSecondaryColor
                                )
                            }

                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = null,
                                tint = blurColors.textSecondaryColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Tron Option Card (Expandable)
                    Surface(
                        onClick = { showTron = !showTron },
                        shape = RoundedCornerShape(20.dp),
                        color = if (blurColors.hasBlur) {
                            blurColors.itemContainerColor
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .bounceClick()
                            .clip(RoundedCornerShape(20.dp))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (blurColors.hasBlur) {
                                        blurColors.primaryTint.copy(alpha = 0.2f)
                                    } else {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                    },
                                    modifier = Modifier.size(42.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Filled.MonetizationOn,
                                            contentDescription = null,
                                            tint = blurColors.primaryTint,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(14.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.tron),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = blurColors.textColor
                                    )
                                    Text(
                                        text = "TRX Crypto",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = blurColors.textSecondaryColor
                                    )
                                }

                                Icon(
                                    imageVector = if (showTron) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = null,
                                    tint = blurColors.textSecondaryColor,
                                    modifier = Modifier.size(24.dp)
                                )
                            }

                            AnimatedVisibility(
                                visible = showTron,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 12.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (blurColors.hasBlur) {
                                            if (blurColors.isDark) {
                                                Color.White.copy(alpha = 0.08f)
                                            } else {
                                                Color.Black.copy(alpha = 0.05f)
                                            }
                                        } else {
                                            MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = stringResource(R.string.tron_address),
                                                style = MaterialTheme.typography.bodySmall,
                                                fontFamily = FontFamily.Monospace,
                                                color = blurColors.textColor,
                                                modifier = Modifier.weight(1f),
                                                maxLines = 3,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            IconButton(
                                                onClick = {
                                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                    val clip = ClipData.newPlainText(
                                                        "Tron Address",
                                                        resources.getString(R.string.tron_address)
                                                    )
                                                    clipboard.setPrimaryClip(clip)
                                                    Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
                                                },
                                                modifier = Modifier.bounceClick()
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.ContentCopy,
                                                    contentDescription = stringResource(R.string.copied),
                                                    tint = blurColors.primaryTint
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    Button(
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .bounceClick(),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (blurColors.hasBlur) {
                                blurColors.itemContainerColor
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            contentColor = blurColors.textColor
                        ),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.cancel),
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}
