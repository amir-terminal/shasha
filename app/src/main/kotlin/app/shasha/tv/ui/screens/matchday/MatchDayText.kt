package app.shasha.tv.ui.screens.matchday

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import app.shasha.core.sports.Game
import app.shasha.core.sports.MomentOutcome
import app.shasha.core.sports.SwitchTrigger
import app.shasha.tv.R
import app.shasha.tv.playback.MatchDayLog
import app.shasha.tv.ui.theme.ShashaColors

/** "67′", "00′" for a kick-off. */
fun momentMinute(log: MatchDayLog): String = if (log.moment.trigger == SwitchTrigger.KICK_OFF) "00′" else "${log.moment.minute}′"

/** "GOAL · Valley Rovers", "Kick-off · Lakeside vs Old Town". */
@Composable
fun momentTitle(log: MatchDayLog): String {
    val g = log.game
    val team = teamName(g, log.moment.teamId)
    return when (log.moment.trigger) {
        SwitchTrigger.GOAL -> stringResource(R.string.md_ev_goal, team)
        SwitchTrigger.PENALTY -> stringResource(R.string.md_ev_penalty, team)
        SwitchTrigger.RED_CARD -> stringResource(R.string.md_ev_red, team)
        SwitchTrigger.KICK_OFF -> stringResource(R.string.md_ev_kickoff, g.home.name, g.away.name)
        SwitchTrigger.CLOSE_FINISH -> stringResource(R.string.md_ev_close, g.home.name, g.homeScore ?: 0, g.awayScore ?: 0, g.away.name)
    }
}

private fun teamName(g: Game, id: String?) = when (id) {
    g.away.id -> g.away.name
    else -> g.home.name
}

/** What Match day did: "Switched to 210 for 38 s, then back", "Alert only". */
@Composable
fun outcomeText(log: MatchDayLog): String = when (log.outcome) {
    MomentOutcome.SWITCH -> log.backAfterS?.let { stringResource(R.string.md_out_switched_back, log.channel.orEmpty(), it) }
        ?: stringResource(R.string.md_out_switched, log.channel.orEmpty())
    MomentOutcome.WATCHING -> stringResource(R.string.md_out_watching)
    MomentOutcome.ALERT, MomentOutcome.NOT_WATCHING -> stringResource(if (log.noChannel) R.string.md_out_no_channel else R.string.md_out_alert)
    MomentOutcome.STAY_CLOSE_FINISH -> stringResource(R.string.md_out_close)
    MomentOutcome.TOO_SOON -> stringResource(R.string.md_out_too_soon)
    MomentOutcome.TOO_LATE -> stringResource(R.string.md_out_too_late)
}

/** Goals in green, red cards in red, the rest grey (as on the board). */
fun momentColor(t: SwitchTrigger): Color = when (t) {
    SwitchTrigger.GOAL, SwitchTrigger.PENALTY -> ShashaColors.MatchDayGreen
    SwitchTrigger.RED_CARD -> ShashaColors.MatchDayRed
    else -> ShashaColors.SportsChannel
}
