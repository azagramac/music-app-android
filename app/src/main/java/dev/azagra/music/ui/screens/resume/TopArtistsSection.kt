package dev.azagra.music.ui.screens.resume

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import dev.azagra.music.R
import dev.azagra.music.tools.Song
import dev.azagra.music.ui.components.SongCoverImage
import dev.azagra.music.ui.utils.bounceClick

data class ArtistItem(
    val name: String,
    val playCount: Int,
    val coverUrl: String?,
    val songs: List<Song>,
)

@Composable
fun TopArtistsSection(
    artists: List<ArtistItem>,
    hasBlurBackground: Boolean = false,
    onArtistClick: (String) -> Unit,
) {
    if (artists.isEmpty()) return

    Column(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(
            title = stringResource(R.string.home_popular_artists),
            hasBlurBackground = false,
        )
        Spacer(modifier = Modifier.height(10.dp))
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(horizontal = 16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            items(
                items = artists,
                key = { it.name },
                contentType = { "popular_artist" },
            ) { artist ->
                ArtistCircleCard(
                    artist = artist,
                    onClick = { onArtistClick(artist.name) },
                )
            }
        }
    }
}

@Composable
private fun ArtistCircleCard(
    artist: ArtistItem,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme

    val imageRequest = remember(artist.name, artist.coverUrl, context) {
        artist.coverUrl?.let {
            ImageRequest.Builder(context)
                .data(it)
                .size(240, 240)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .build()
        }
    }

    Column(
        modifier = Modifier
            .width(104.dp)
            .bounceClick(scaleDown = 0.94f)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = CircleShape,
            color = colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.22f)),
            modifier = Modifier.size(98.dp),
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                SongCoverImage(
                    coverUrl = imageRequest,
                    contentDescription = artist.name,
                    modifier = Modifier.fillMaxSize(),
                    shape = CircleShape,
                    contentScale = ContentScale.Crop,
                    backgroundColor = colorScheme.surfaceContainerHigh,
                    iconColor = colorScheme.onSurfaceVariant,
                    iconScale = 0.62f,
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = artist.name,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
