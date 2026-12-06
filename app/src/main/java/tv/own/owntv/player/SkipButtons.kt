package tv.own.owntv.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVButton
import tv.own.owntv.ui.components.OwnTVButtonStyle
import tv.own.owntv.ui.theme.mpx

/** Skip intro/outro buttons for content with TheIntroDB segment data. */
@Composable
internal fun SkipButtons(
    hasIntro: Boolean = false,
    hasOutro: Boolean = false,
    onSkipIntro: () -> Unit = {},
    onSkipOutro: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (!hasIntro && !hasOutro) return

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.mpx),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (hasIntro) {
            OwnTVButton(
                stringResource(R.string.player_skip_intro),
                onClick = onSkipIntro,
                style = OwnTVButtonStyle.SECONDARY,
            )
        }
        if (hasOutro) {
            OwnTVButton(
                stringResource(R.string.player_skip_outro),
                onClick = onSkipOutro,
                style = OwnTVButtonStyle.SECONDARY,
            )
        }
    }
}
