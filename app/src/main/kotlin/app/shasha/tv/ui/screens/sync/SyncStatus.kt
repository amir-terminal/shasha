package app.shasha.tv.ui.screens.sync

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.shasha.core.service.JobProgress
import app.shasha.core.service.JobState
import app.shasha.core.service.SyncJob
import app.shasha.core.service.SyncSnapshot
import app.shasha.tv.R
import app.shasha.tv.data.SyncCoordinator
import app.shasha.tv.data.db.ShashaDatabase
import app.shasha.tv.data.db.SourceEntity
import app.shasha.tv.platform.AppSettings
import app.shasha.tv.platform.SettingsRepo
import app.shasha.tv.ui.theme.ShashaColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** What "All set" (01-10) counts. */
data class SetupSummary(
    val sources: Int = 0,
    val channels: Int = 0,
    val titles: Int = 0,
    val addons: Int = 0,
    val profiles: Int = 0,
    val teams: Int = 0,
)

/** Sync progress and totals for Building your TV, All set and Launch & sync. */
@HiltViewModel
class SyncStatusViewModel @Inject constructor(
    private val sync: SyncCoordinator,
    db: ShashaDatabase,
    settings: SettingsRepo,
) : ViewModel() {
    val snapshot: StateFlow<SyncSnapshot?> = sync.state
    val running: StateFlow<Boolean> = sync.running
    val settings: StateFlow<AppSettings?> = settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val sources: StateFlow<List<SourceEntity>> = db.sources().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val summary: StateFlow<SetupSummary> = combine(
        db.sources().observeCount(), db.channels().observeTotal(), db.vod().observeTotal(), db.addons().observeCount(),
        combine(db.profiles().observeCount(), db.teams().observeCount()) { p, t -> p to t },
    ) { s, c, v, a, (p, t) -> SetupSummary(s, c, v, a, p, t) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SetupSummary())

    fun start() { sync.start() }
}

/** Row label for a sync job. */
@Composable
fun jobTitle(job: SyncJob): String = stringResource(
    when (job) {
        SyncJob.LIVE -> R.string.job_live
        SyncJob.VOD -> R.string.job_vod
        SyncJob.GUIDE -> R.string.job_guide
        SyncJob.ADDONS -> R.string.job_addons
        SyncJob.CHOICES -> R.string.job_choices
        SyncJob.SPORTS -> R.string.job_sports
        SyncJob.DEAD_CHECK -> R.string.job_dead
    },
)

/** Visual state of one job row: status text, colour, bar fill and whether it is finished. */
data class JobUi(val status: String, val color: Color, val fill: Float, val done: Boolean, val failed: Boolean, val running: Boolean)

@Composable
fun jobUi(p: JobProgress?, nightlyDeadCheck: Boolean): JobUi {
    val job = p?.job
    val state = p?.state ?: JobState.PENDING
    val n = p?.count ?: 0
    return when (state) {
        JobState.PENDING -> JobUi(stringResource(R.string.job_waiting), ShashaColors.TextFaint, 0f, done = false, failed = false, running = false)
        JobState.RUNNING -> JobUi(
            if (n > 0 && job == SyncJob.LIVE) pluralStringResource(R.plurals.job_found, n, n) else stringResource(R.string.job_working),
            ShashaColors.Accent, .55f, done = false, failed = false, running = true,
        )
        JobState.FAILED -> JobUi(stringResource(R.string.job_failed), ShashaColors.Warning, 1f, done = true, failed = true, running = false)
        JobState.SKIPPED -> JobUi(
            when (job) {
                SyncJob.SPORTS -> stringResource(R.string.job_sports_later)
                SyncJob.DEAD_CHECK -> stringResource(if (nightlyDeadCheck) R.string.job_dead_tonight else R.string.job_off)
                else -> stringResource(R.string.job_nothing)
            },
            ShashaColors.Success, 1f, done = true, failed = false, running = false,
        )
        JobState.DONE -> {
            val text = when (job) {
                SyncJob.LIVE -> pluralStringResource(R.plurals.job_found, n, n)
                SyncJob.VOD -> pluralStringResource(R.plurals.count_titles, n, n)
                SyncJob.GUIDE -> pluralStringResource(R.plurals.job_programmes, n, n)
                SyncJob.ADDONS -> pluralStringResource(R.plurals.job_installed, n, n)
                SyncJob.CHOICES -> if (n == 0) stringResource(R.string.job_nothing_hidden) else pluralStringResource(R.plurals.job_tidied, n, n)
                else -> stringResource(R.string.job_done)
            }
            val failed = p?.failedSources.orEmpty()
            JobUi(
                if (failed.isEmpty()) text else text + " · " + pluralStringResource(R.plurals.job_sources_failed, failed.size, failed.size),
                if (failed.isEmpty()) ShashaColors.Success else ShashaColors.Warning, 1f, done = true, failed = false, running = false,
            )
        }
    }
}
