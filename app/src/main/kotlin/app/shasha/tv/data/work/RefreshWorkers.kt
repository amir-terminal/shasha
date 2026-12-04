package app.shasha.tv.data.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.shasha.core.service.SyncJob
import app.shasha.tv.data.SyncCoordinator
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/** Full refresh of every source (every 12 h). */
@HiltWorker
class SourceRefreshWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val sync: SyncCoordinator,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result { sync.start().join(); return Result.success() }
}

/** Guide-only refresh (daily). */
@HiltWorker
class GuideRefreshWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val sync: SyncCoordinator,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result { sync.start(setOf(SyncJob.GUIDE)).join(); return Result.success() }
}

/** Community channel logos (weekly, or when the channel list changes). */
@HiltWorker
class CommunityLogoWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val logos: app.shasha.tv.data.ChannelLogos,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = if (logos.refresh()) Result.success() else Result.retry()
}

object RefreshScheduler {
    private const val SOURCES = "refresh-sources"
    private const val GUIDE = "refresh-guide"

    fun schedule(context: Context) {
        val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val wm = WorkManager.getInstance(context)
        wm.enqueueUniquePeriodicWork(
            SOURCES, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SourceRefreshWorker>(12, TimeUnit.HOURS).setConstraints(network)
                .setInitialDelay(12, TimeUnit.HOURS).build(),
        )
        wm.enqueueUniquePeriodicWork(
            GUIDE, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<GuideRefreshWorker>(1, TimeUnit.DAYS).setConstraints(network)
                .setInitialDelay(1, TimeUnit.DAYS).build(),
        )
    }
}
