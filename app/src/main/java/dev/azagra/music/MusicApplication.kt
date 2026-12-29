package dev.azagra.music

import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks2
import android.os.Bundle
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import dev.azagra.music.core.AppContainer
import dev.azagra.music.core.PowerPolicy
import dev.azagra.music.library.AudioThumbnailFetcher
import dev.azagra.music.library.LibraryCache
import dev.azagra.music.providers.SharedHttpClient
import dev.azagra.music.tools.ArtworkContentProvider
import dev.azagra.music.widget.WidgetProgressRenderer
import okio.Path.Companion.toOkioPath

class MusicApplication : Application(), SingletonImageLoader.Factory {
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

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { SharedHttpClient.client }))
                add(AudioThumbnailFetcher.Factory(this@MusicApplication))
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.25)
                    .build()
            }
            .crossfade(true)
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coil_cache").toOkioPath())
                    .maxSizeBytes(64L * 1024 * 1024)
                    .build()
            }
            .build()
    }
}
