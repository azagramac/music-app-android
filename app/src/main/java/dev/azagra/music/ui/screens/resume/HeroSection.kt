package dev.azagra.music.ui.screens.resume

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.graphics.ExperimentalAnimationGraphicsApi
import androidx.compose.animation.graphics.res.animatedVectorResource
import androidx.compose.animation.graphics.res.rememberAnimatedVectorPainter
import androidx.compose.animation.graphics.vector.AnimatedImageVector
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toPath
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import dev.azagra.music.R
import dev.azagra.music.tools.Song
import dev.azagra.music.ui.components.SongCoverImage
import dev.azagra.music.ui.player.ScallopPlayPauseButtonWithProgress
import dev.azagra.music.ui.player.rememberArtworkPalette
import dev.azagra.music.ui.theme.getControlsPrimaryColor
import dev.azagra.music.ui.utils.bounceClick
import dev.azagra.music.ui.utils.songSwipeGestures
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HeroSection(
    currentSong: Song?,
    isPlaying: Boolean,
    topArtist: String,
    topArtistSongs: List<Song> = emptyList(),
    topSong: Song? = null,
    topSongPlayCount: Long = 0L,
    topGenre: String = "",
    totalPlays: Long = 0L,
    onArtistClick: ((String) -> Unit)? = null,
    onSongClick: ((Song) -> Unit)? = null,
    onGenreClick: ((String) -> Unit)? = null,
    hasBlurBackground: Boolean = false,
    isDarkTheme: Boolean = false,
    useCustomControlsColor: Boolean = false,
    controlsColorPalette: Int = 0,
    controlsIconStyle: Int = 0,
    isControlsFilled: Boolean = false,
    showBadges: Boolean = true,
    showIntegratedMiniPlayer: Boolean = true,
    progressProvider: () -> Float = { 0f },
    onContinueListening: () -> Unit,
    onPlayToggle: () -> Unit,
    onNext: () -> Unit = {},
    onPrevious: () -> Unit = {},
    onMiniCoverPositioned: ((Rect) -> Unit)? = null,
) {
    val colorScheme = MaterialTheme.colorScheme
    val effectiveIsDark = colorScheme.surface.luminance() < 0.5f

    val firstArtistCover = remember(topArtist, topArtistSongs) {
        topArtistSongs.firstOrNull { !it.coverUrl.isNullOrEmpty() || it.albumArtUri != null }
            ?.let { it.coverUrl ?: it.albumArtUri }
    }
    val heroPalette = rememberArtworkPalette(
        artworkKey = topArtist.takeIf { it.isNotBlank() },
        artworkModel = firstArtistCover,
        isDarkTheme = effectiveIsDark,
    )
    val tintPrimary by animateColorAsState(
        targetValue = heroPalette.primary,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "heroTintPrimary",
    )
    val tintSecondary by animateColorAsState(
        targetValue = heroPalette.secondary,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "heroTintSecondary",
    )
    val tintAlpha = if (effectiveIsDark) 0.24f else 0.14f
    val cardShape = RoundedCornerShape(28.dp)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Top Artist / Summary Hero Card
        Surface(
            shape = cardShape,
            color = colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.26f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(194.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val radial1 = Brush.radialGradient(
                            colors = listOf(tintSecondary.copy(alpha = tintAlpha), Color.Transparent),
                            center = Offset(size.width * 0.88f, size.height * 0.78f),
                            radius = size.width * 0.72f,
                        )
                        val radial2 = Brush.radialGradient(
                            colors = listOf(tintPrimary.copy(alpha = tintAlpha * 0.75f), Color.Transparent),
                            center = Offset(size.width * 0.12f, size.height * 0.18f),
                            radius = size.width * 0.65f,
                        )
                        onDrawBehind {
                            drawRect(brush = radial2)
                            drawRect(brush = radial1)
                        }
                    }
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            ) {
                TopStatsCardContent(
                    topArtist = topArtist,
                    topArtistSongs = topArtistSongs,
                    topSong = topSong,
                    topSongPlayCount = topSongPlayCount,
                    topGenre = topGenre,
                    totalPlays = totalPlays,
                    onArtistClick = onArtistClick,
                    onSongClick = onSongClick,
                    onGenreClick = onGenreClick,
                )
            }
        }

        if (showIntegratedMiniPlayer && currentSong != null) {
            IntegratedMiniPlayerCard(
                song = currentSong,
                isPlaying = isPlaying,
                progressProvider = progressProvider,
                isDarkTheme = effectiveIsDark,
                useCustomControlsColor = useCustomControlsColor,
                controlsColorPalette = controlsColorPalette,
                controlsIconStyle = controlsIconStyle,
                isControlsFilled = isControlsFilled,
                showBadges = showBadges,
                onClick = onContinueListening,
                onPlayToggle = onPlayToggle,
                onNext = onNext,
                onPrevious = onPrevious,
                onCoverPositioned = onMiniCoverPositioned,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private class MorphOutlineShape(
    private val morph: Morph,
    private val progress: Float,
    private val reusablePath: Path,
    private val reusableMatrix: Matrix,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        reusablePath.reset()
        morph.toPath(progress, reusablePath, 0)

        val scale = minOf(size.width, size.height) * 0.94f
        reusableMatrix.reset()
        reusableMatrix.scale(scale, scale)
        reusablePath.transform(reusableMatrix)

        val pathBounds = reusablePath.getBounds()
        val dx = (size.width / 2f) - pathBounds.center.x
        val dy = (size.height / 2f) - pathBounds.center.y
        reusablePath.translate(Offset(dx, dy))

        return Outline.Generic(reusablePath)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MorphOutlineShape) return false
        return morph === other.morph && progress == other.progress
    }

    override fun hashCode(): Int {
        var result = System.identityHashCode(morph)
        result = 31 * result + progress.hashCode()
        return result
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private object ExpressiveMorphCache {
    private val expressivePolygons: List<RoundedPolygon> by lazy {
        listOf(
            MaterialShapes.Cookie9Sided,
            MaterialShapes.Flower,
            MaterialShapes.Clover4Leaf,
            MaterialShapes.SoftBurst,
            MaterialShapes.Pill,
            MaterialShapes.Sunny,
            MaterialShapes.Cookie4Sided,
            MaterialShapes.Oval,
        ).map { it.normalized() }
    }

    @Volatile
    private var cachedMorphSequence: List<Morph>? = null

    suspend fun getMorphSequence(): List<Morph> {
        cachedMorphSequence?.let { return it }
        return withContext(Dispatchers.Default) {
            cachedMorphSequence ?: run {
                val polygons = expressivePolygons
                val sequence = polygons.indices.map { i ->
                    Morph(polygons[i], polygons[(i + 1) % polygons.size])
                }
                cachedMorphSequence = sequence
                sequence
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AnimatedTopArtistCover(
    topArtist: String,
    topArtistSongs: List<Song>,
    onClick: (() -> Unit)?,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colorScheme = MaterialTheme.colorScheme
    val defaultShape = MaterialShapes.Cookie9Sided.toShape()
    var morphSequence by remember { mutableStateOf<List<Morph>?>(null) }

    LaunchedEffect(Unit) {
        morphSequence = ExpressiveMorphCache.getMorphSequence()
    }

    val artistCoverObjects = remember(topArtist, topArtistSongs) {
        if (topArtist.isBlank()) return@remember emptyList()
        topArtistSongs
            .filter { !it.coverUrl.isNullOrEmpty() || it.albumArtUri != null }
            .mapNotNull { it.coverUrl ?: it.albumArtUri }
            .distinct()
    }

    val animProgress = remember(topArtist) { Animatable(0f) }
    val numCovers = artistCoverObjects.size
    val numMorphs = morphSequence?.size ?: 0

    LaunchedEffect(topArtist, numMorphs, numCovers, lifecycleOwner) {
        if (numMorphs == 0) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                delay(4000L)
                animProgress.animateTo(
                    targetValue = animProgress.value + 1f,
                    animationSpec = tween(
                        durationMillis = 1050,
                        easing = FastOutSlowInEasing,
                    ),
                )
                if (animProgress.value >= 1000f) {
                    val cycleLength = if (numCovers > 0) numMorphs * numCovers else numMorphs
                    animProgress.snapTo(animProgress.value % cycleLength)
                }
            }
        }
    }

    val reusablePath = remember { Path() }
    val reusableMatrix = remember { Matrix() }

    val currentStep by remember { derivedStateOf { animProgress.value.toInt() } }
    val isCrossfading by remember {
        derivedStateOf {
            val t = animProgress.value
            (t - t.toInt()) > 0.001f
        }
    }

    val currentCover = if (numCovers > 0) artistCoverObjects[currentStep % numCovers] else null
    val nextCover = if (numCovers > 0) artistCoverObjects[(currentStep + 1) % numCovers] else null

    val currentRequest = remember(currentCover, context) {
        currentCover?.let {
            ImageRequest.Builder(context)
                .data(it)
                .size(420, 420)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .build()
        }
    }
    val nextRequest = remember(nextCover, context) {
        nextCover?.let {
            ImageRequest.Builder(context)
                .data(it)
                .size(420, 420)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .build()
        }
    }

    Box(
        modifier = Modifier
            .size(132.dp)
            .bounceClick(scaleDown = 0.94f)
            .graphicsLayer {
                val total = animProgress.value
                val step = total.toInt()
                val prog = (total - step).coerceIn(0f, 1f)
                val pulseScale = if (prog > 0.001f) 1f - 0.035f * sin(prog * PI.toFloat()) else 1f
                scaleX = pulseScale
                scaleY = pulseScale
                val sequence = morphSequence
                shape = if (sequence != null && sequence.isNotEmpty()) {
                    MorphOutlineShape(
                        morph = sequence[step % sequence.size],
                        progress = prog,
                        reusablePath = reusablePath,
                        reusableMatrix = reusableMatrix,
                    )
                } else {
                    defaultShape
                }
                clip = true
            }
            .background(colorScheme.surfaceContainerHigh)
            .clickable(enabled = onClick != null) {
                onClick?.invoke()
            },
        contentAlignment = Alignment.Center,
    ) {
        if (currentRequest != null) {
            SongCoverImage(
                coverUrl = currentRequest,
                shape = RectangleShape,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                backgroundColor = colorScheme.surfaceContainerHigh,
                iconColor = colorScheme.onSurfaceVariant,
            )
        }
        if (nextRequest != null && nextCover != currentCover && isCrossfading) {
            SongCoverImage(
                coverUrl = nextRequest,
                shape = RectangleShape,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val total = animProgress.value
                        alpha = (total - total.toInt()).coerceIn(0f, 1f)
                    },
                contentScale = ContentScale.Crop,
                backgroundColor = colorScheme.surfaceContainerHigh,
                iconColor = colorScheme.onSurfaceVariant,
            )
        }
        if (currentRequest == null && nextRequest == null) {
            Icon(
                imageVector = Icons.Default.Person,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                tint = colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TopStatsCardContent(
    topArtist: String,
    topArtistSongs: List<Song>,
    topSong: Song?,
    topSongPlayCount: Long,
    topGenre: String,
    totalPlays: Long,
    onArtistClick: ((String) -> Unit)?,
    onSongClick: ((Song) -> Unit)?,
    onGenreClick: ((String) -> Unit)?,
) {
    val colorScheme = MaterialTheme.colorScheme
    val labelColor = colorScheme.onSurfaceVariant

    Row(
        modifier = Modifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left side: Stats hierarchy matching validated Expressive mockup
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // 1. Top Artist
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = onArtistClick != null) {
                        onArtistClick?.invoke(topArtist)
                    },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                        tint = labelColor,
                    )
                    Text(
                        text = stringResource(R.string.card_top_artist).uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = labelColor,
                        fontSize = 10.sp,
                        letterSpacing = 0.7.sp,
                        maxLines = 1,
                    )
                }
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = topArtist,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee(),
                )
                val songsCountStr = if (topArtistSongs.isNotEmpty()) {
                    stringResource(R.string.card_artist_songs, topArtistSongs.size)
                } else if (totalPlays > 0) {
                    stringResource(R.string.card_plays_count, totalPlays)
                } else {
                    ""
                }
                if (songsCountStr.isNotEmpty()) {
                    Text(
                        text = songsCountStr,
                        style = MaterialTheme.typography.bodySmall,
                        color = labelColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // 2. Most Played Song
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = topSong != null && onSongClick != null) {
                        topSong?.let { onSongClick?.invoke(it) }
                    },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayCircle,
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                        tint = labelColor,
                    )
                    val topSongHeader = if (topSongPlayCount > 0) {
                        "${stringResource(R.string.card_top_song).uppercase()} • $topSongPlayCount"
                    } else {
                        stringResource(R.string.card_top_song).uppercase()
                    }
                    Text(
                        text = topSongHeader,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = labelColor,
                        fontSize = 10.sp,
                        letterSpacing = 0.6.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = topSong?.title ?: stringResource(R.string.card_no_plays),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // 3. Favorite Genre
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = topGenre.isNotBlank() && onGenreClick != null) {
                        onGenreClick?.invoke(topGenre)
                    },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Category,
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                        tint = labelColor,
                    )
                    Text(
                        text = stringResource(R.string.card_top_genre).uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = labelColor,
                        fontSize = 10.sp,
                        letterSpacing = 0.7.sp,
                        maxLines = 1,
                    )
                }
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = topGenre.ifBlank { stringResource(R.string.unknown_genre) },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        // Right side: Organic morphing Expressive cover art
        AnimatedTopArtistCover(
            topArtist = topArtist,
            topArtistSongs = topArtistSongs,
            onClick = if (onArtistClick != null) { { onArtistClick.invoke(topArtist) } } else null,
        )
    }
}

@Composable
private fun IntegratedMiniPlayerCard(
    song: Song,
    isPlaying: Boolean,
    progressProvider: () -> Float,
    isDarkTheme: Boolean,
    useCustomControlsColor: Boolean,
    controlsColorPalette: Int,
    controlsIconStyle: Int,
    isControlsFilled: Boolean,
    showBadges: Boolean,
    onClick: () -> Unit,
    onPlayToggle: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onCoverPositioned: ((Rect) -> Unit)?,
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val activePrimary = if (useCustomControlsColor) {
        getControlsPrimaryColor(useCustomControlsColor, controlsColorPalette, isDarkTheme)
    } else {
        colorScheme.primary
    }

    val coverRequest = remember(song.id, song.coverUrl, song.albumArtUri, context) {
        ImageRequest.Builder(context)
            .data(song.coverUrl ?: song.albumArtUri ?: song.uri)
            .size(168, 168)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .build()
    }

    val cardShape = RoundedCornerShape(20.dp)

    Surface(
        shape = cardShape,
        color = colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.24f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .songSwipeGestures(
                enabled = true,
                onNext = onNext,
                onPrevious = onPrevious,
            )
            .bounceClick(scaleDown = 0.98f)
            .clip(cardShape)
            .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            SongCoverImage(
                coverUrl = coverRequest,
                contentDescription = song.title,
                shape = RoundedCornerShape(14.dp),
                backgroundColor = colorScheme.surfaceContainerHigh,
                iconColor = colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(56.dp)
                    .onGloballyPositioned { coords ->
                        val bounds = coords.boundsInRoot()
                        if (bounds.width > 0 && bounds.height > 0) {
                            onCoverPositioned?.invoke(bounds)
                        }
                    },
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            ScallopPlayPauseButtonWithProgress(
                isPlaying = isPlaying,
                progress = 0f,
                progressProvider = progressProvider,
                onClick = onPlayToggle,
                hasBlurBackground = false,
                useCustomControlsColor = useCustomControlsColor,
                activePrimary = activePrimary,
                modifier = Modifier.size(48.dp),
                size = 48.dp,
            )
        }
    }
}

@Composable
fun MicroWaveProgressBar(
    progressProvider: () -> Float,
    isPlaying: Boolean,
    activeColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var phase by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isPlaying, lifecycleOwner) {
        if (!isPlaying) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var lastNanos = withFrameNanos { it }
            while (isActive) {
                withFrameNanos { nanos ->
                    val dt = (nanos - lastNanos) / 1_000_000_000f
                    lastNanos = nanos
                    phase = (phase + dt * 4.5f) % (2f * PI.toFloat())
                }
            }
        }
    }

    val wavePath = remember { Path() }

    Spacer(
        modifier = modifier
            .graphicsLayer()
            .drawWithCache {
            val w = size.width
            val h = size.height
            val centerY = h / 2f
            val strokeWidth = 2.2.dp.toPx()
            val wavelength = 24.dp.toPx()
            val freq = (2f * PI.toFloat()) / wavelength
            val step = 3.dp.toPx()
            val waveStroke = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            val trackStart = Offset(0f, centerY)
            val trackEnd = Offset(w, centerY)
            val baseAmplitude = h * 0.32f

            onDrawBehind {
                val progress = progressProvider().coerceIn(0f, 1f)
                val activeEnd = (w * progress).coerceIn(0f, w)

                drawLine(
                    color = trackColor,
                    start = trackStart,
                    end = trackEnd,
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round,
                )

                if (activeEnd > 1f) {
                    val amplitude = if (isPlaying) baseAmplitude else 0f
                    wavePath.reset()
                    var x = 0f
                    wavePath.moveTo(0f, centerY + amplitude * sin(phase))
                    while (x < activeEnd) {
                        x = (x + step).coerceAtMost(activeEnd)
                        val y = centerY + amplitude * sin(x * freq - phase)
                        wavePath.lineTo(x, y)
                    }
                    drawPath(
                        path = wavePath,
                        color = activeColor,
                        style = waveStroke,
                    )
                }
            }
        }
    )
}
