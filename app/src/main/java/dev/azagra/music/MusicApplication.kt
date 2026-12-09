package dev.azagra.music

import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks2
import android.os.Bundle
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import dev.azagra.music.core.AppContainer
import dev.azagra.music.core.PowerPolicy
import dev.azagra.music.library.LibraryCache
import dev.azagra.music.providers.SharedHttpClient
import dev.azagra.music.library.AudioThumbnailFetcher
import dev.azagra.music.tools.ArtworkContentProvider
import dev.azagra.music.widget.WidgetProgressRenderer

class MusicApplication : Application(), ImageLoaderFactory {
    val appContainer: AppContainer by lazy { AppContainer(this) }
    private var startedActivityCount = 0

    override fun onCreate() {
        super.onCreate()
        PowerPolicy.initialize(this)
        LibraryCache.preloadLocalAsync(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                startedActivityCount++
                PowerPolicy.setUiForeground(startedActivityCount > 0)
            }

            override fun onActivityStopped(activity: Activity) {
                startedActivityCount = (startedActivityCount - 1).coerceAtLeast(0)
                PowerPolicy.setUiForeground(startedActivityCount > 0)
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            WidgetProgressRenderer.clearCache()
            ArtworkContentProvider.clearNegativeCache()
        }
    }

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
