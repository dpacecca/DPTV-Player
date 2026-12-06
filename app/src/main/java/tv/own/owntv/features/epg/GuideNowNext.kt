package tv.own.owntv.features.epg

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.Text
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.ui.format.SystemTimeFormatter
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/** Guide card showing current now/next programme information for a channel. */
@Composable
internal fun GuideNowNextCard(
    now: EpgProgrammeEntity?,
    next: EpgProgrammeEntity?,
    timeFormatter: SystemTimeFormatter,
    modifier: Modifier = Modifier,
) {
    if (now == null) return

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(8.mpx)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "NOW",
                    style = stageText(12, 700),
                    color = StageColors.Danger,
                    modifier = Modifier.width(32.mpx),
                )
                Spacer(Modifier.width(8.mpx))
                Text(
                    now.title,
                    style = stageText(14, 600),
                    color = StageColors.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.mpx))
                Text(
                    timeFormatter.time(now.startMs / 1000),
                    style = stageText(11, 500),
                    color = StageColors.Muted,
                )
            }
            if (next != null) {
                Spacer(Modifier.height(6.mpx))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "NEXT",
                        style = stageText(11, 600),
                        color = StageColors.Muted,
                        modifier = Modifier.width(32.mpx),
                    )
                    Spacer(Modifier.width(8.mpx))
                    Text(
                        next.title,
                        style = stageText(13, 500),
                        color = StageColors.Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.mpx))
                    Text(
                        timeFormatter.time(next.startMs / 1000),
                        style = stageText(10, 400),
                        color = StageColors.Muted,
                    )
                }
            }
        }
    }
}
