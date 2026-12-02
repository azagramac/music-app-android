package dev.azagra.music

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import dev.azagra.music.core.AppContainer
import dev.azagra.music.providers.SharedHttpClient
import dev.azagra.music.library.AudioThumbnailFetcher

class MusicApplication : Application(), ImageLoaderFactory {
    val appContainer: AppContainer by lazy { AppContainer(this) }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient { SharedHttpClient.client }
            .components {
                add(AudioThumbnailFetcher.Factory(this@MusicApplication))
            }
            .memoryCache {
                coil.memory.MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .crossfade(true)
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coil_cache"))
                    .maxSizeBytes(64L * 1024 * 1024)
                    .build()
            }
            .build()
    }
}
