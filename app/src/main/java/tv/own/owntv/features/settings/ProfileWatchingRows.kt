package tv.own.owntv.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.stage.StageSettingRow
import tv.own.owntv.ui.stage.SettingValue

/** Watch history settings in Settings › Watching & recording. */
@Composable
internal fun ProfileWatchingRows(
    vm: SettingsViewModel = koinViewModel(),
) {
    val trackWatchHistory by vm.trackWatchHistory.collectAsStateWithLifecycle(initial = true)

    StageSettingRow(
        icon = OwnTVIcon.HISTORY,
        title = stringResource(R.string.settings_track_watch_history),
        desc = stringResource(R.string.settings_track_watch_history_description),
        value = SettingValue.Switch(trackWatchHistory),
        onClick = { vm.setTrackWatchHistory(!trackWatchHistory) },
    )
}
