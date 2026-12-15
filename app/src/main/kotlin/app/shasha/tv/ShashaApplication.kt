package app.shasha.tv

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import app.shasha.tv.data.work.RefreshScheduler
import javax.inject.Inject

@HiltAndroidApp
class ShashaApplication : Application(), Configuration.Provider, SingletonImageLoader.Factory {
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var http: OkHttpClient
    @Inject lateinit var watchNext: app.shasha.tv.platform.WatchNextPublisher
    @Inject lateinit var followMigration: app.shasha.tv.data.FollowMigration

    /**
     * Images (channel logos from the user's own playlists, decided for M5) go through the shared client.
     * Small memory cache for 1–2 GB boxes; Coil decodes each image at its slot size.
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { http })) }
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.10).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("images").toOkioPath()).maxSizeBytes(64L * 1024 * 1024).build() }
        .build()

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        RefreshScheduler.schedule(this)
        watchNext.start()
        followMigration.start()
    }
}
