package app.shasha.tv.ui.screens.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.shasha.core.sports.Game
import app.shasha.core.sports.GameStatus
import app.shasha.tv.R
import app.shasha.tv.ui.screens.vod.PulseDot
import app.shasha.tv.ui.screens.vod.gameClock
import app.shasha.tv.ui.screens.vod.tone
import app.shasha.tv.ui.theme.BodyFamily
import app.shasha.tv.ui.theme.DisplayFamily
import app.shasha.tv.ui.theme.ShashaColors
import app.shasha.tv.ui.theme.Tokens
import kotlinx.coroutines.delay

/**
 * 05-05 score bug: "■ RIV 2 – 1 NOR ■ 67′" over the video, for the game the viewer chose on Home. It stays
 * whatever channel is playing, so zapping between the channels that show the game keeps the score in view.
 * A goal lights it up for a few seconds.
 */
@Composable
fun ScoreBug(game: Game, kickoff: String, modifier: Modifier = Modifier) {
    val score = "${game.homeScore ?: 0} – ${game.awayScore ?: 0}"
    var flash by remember { mutableStateOf(false) }
    var last by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(game.id, score) {
        if (last != null && last != score && game.status == GameStatus.LIVE) { flash = true; delay(FLASH_MS); flash = false }
        last = score
    }
    val bg by animateColorAsState(if (flash) ShashaColors.Live else ShashaColors.VideoChip, tween(Tokens.Motion.PanelMs), label = "bug")
    val clock = gameClock(game, kickoff)
    val desc = stringResource(R.string.game_score_desc, game.home.name, (game.homeScore ?: 0).toString(), game.away.name, (game.awayScore ?: 0).toString(), clock)
    Row(
        modifier.background(bg, RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 4.dp)
            .semantics { contentDescription = desc; liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Swatch(game.home.tone())
        val scoreText = if (game.status == GameStatus.SCHEDULED) "–" else score
        Text("${game.home.short} $scoreText ${game.away.short}", color = ShashaColors.TextPrimary,
            style = TextStyle(fontFamily = DisplayFamily, fontWeight = FontWeight.Bold, fontSize = 9.sp))
        Swatch(game.away.tone())
        if (game.status == GameStatus.LIVE) PulseDot(4.dp, if (flash) ShashaColors.OnLive else ShashaColors.Live)
        Text(clock, color = when {
            flash -> ShashaColors.OnLive
            game.status == GameStatus.LIVE -> ShashaColors.Live
            else -> ShashaColors.TextSecondary
        }, style = TextStyle(fontFamily = BodyFamily, fontWeight = FontWeight.Bold, fontSize = 9.sp))
    }
}

@Composable
private fun Swatch(c: androidx.compose.ui.graphics.Color) = Box(Modifier.size(6.dp).background(c, RoundedCornerShape(1.5.dp)))

private const val FLASH_MS = 4_000L
