package app.shasha.tv.ui.screens.sources

import android.content.res.Resources
import app.shasha.core.model.SourceTestResult
import app.shasha.tv.R
import app.shasha.tv.ui.screens.onboarding.TestUi
import java.text.DateFormat
import java.util.Date

/** What "Test connection" shows, shared by onboarding (01-03) and Sources (07-01). Never contains a link. */
fun describeTest(res: Resources, r: SourceTestResult): TestUi = when (r) {
    is SourceTestResult.Ok -> {
        val s = r.summary
        val parts = buildList {
            s.addonName?.let { add(it) }
            s.liveChannels?.let { add(res.getQuantityString(R.plurals.count_channels, it, it)) }
            s.movies?.takeIf { it > 0 }?.let { add(res.getQuantityString(R.plurals.count_titles, it, it)) }
            s.guideChannels?.let { add(res.getQuantityString(R.plurals.count_guide_channels, it, it)) }
            s.account?.expiresAtSec?.let { add(res.getString(R.string.ob_test_expires, DateFormat.getDateInstance().format(Date(it * 1000)))) }
        }
        TestUi.Ok(res.getString(R.string.ob_test_ok) + if (parts.isEmpty()) "" else " · " + parts.joinToString(" · "))
    }
    is SourceTestResult.AuthFailed -> TestUi.Failed(res.getString(R.string.ob_test_auth))
    is SourceTestResult.Unreachable -> TestUi.Failed(res.getString(R.string.ob_test_unreachable))
    is SourceTestResult.Invalid -> TestUi.Failed(res.getString(R.string.ob_test_invalid))
}
