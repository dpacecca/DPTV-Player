package tv.own.owntv.features.sport

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.koin.androidx.compose.koinViewModel
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.stage.StageSurface
import tv.own.owntv.ui.stage.StageFocus
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.stageText
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.features.sport.Crest
import tv.own.owntv.features.sport.SportsChip
import androidx.compose.foundation.shape.RoundedCornerShape

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SportsReplaysScreen(
    onPlayReplay: (String) -> Unit = {},
    onChildFocused: () -> Unit = {},
    onBack: () -> Unit = {},
    active: Boolean = true,
    previewEnabled: Boolean = true,
    restoreFocus: Boolean = false,
    onRestored: () -> Unit = {},
    onContentScrolled: (Boolean) -> Unit = {},
    contentStart: Dp = 150.mpx,
    modifier: Modifier = Modifier,
) {
    val viewModel: SportsReplaysViewModel = koinViewModel()
    val sportOrder by viewModel.sportOrder.collectAsState()
    val selectedSport by viewModel.selectedSport.collectAsState()
    val selectedLeague by viewModel.selectedLeague.collectAsState()
    val replaysState by viewModel.replaysState.collectAsState()
    val lastFetchTime by viewModel.lastFetchTime.collectAsState()
    val showCustomizeDialog by viewModel.showCustomizeDialog.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.loadReplays()
    }

    if (showCustomizeDialog) {
        SportsCustomizeDialog(viewModel)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StageColors.Ink)
            .padding(24.dp)
            .trapAllFocusExit()
            .focusGroup(),
    ) {
        // Header: Back button + Title + Refresh + Customize buttons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.focusable(),
                ) {
                    Icon(
                        Icons.Default.Menu,
                        contentDescription = stringResource(R.string.common_menu),
                        tint = StageColors.ControlFill,
                    )
                }

                IconButton(
                    onClick = onBack,
                    modifier = Modifier.focusable(),
                ) {
                    Icon(
                        Icons.Default.ArrowBack,
                        contentDescription = stringResource(R.string.common_back),
                        tint = StageColors.ControlFill,
                    )
                }

                Text(
                    stringResource(R.string.common_nav_sport_replays),
                    style = stageText(32f, 700),
                    color = StageColors.ControlFill,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (lastFetchTime != null) {
                    Text(
                        stringResource(R.string.sport_updated) + formatTime(lastFetchTime!!),
                        style = TextStyle(
                            fontSize = 12.sp,
                            color = Color(0xFF999999),
                        ),
                        modifier = Modifier.padding(end = 12.dp),
                    )
                }

                IconButton(
                    onClick = { viewModel.refreshReplays() },
                    modifier = Modifier.focusable(),
                ) {
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = stringResource(R.string.common_refresh),
                        tint = StageColors.ControlFill,
                    )
                }

                IconButton(
                    onClick = { viewModel.openCustomizeDialog() },
                    modifier = Modifier.focusable(),
                ) {
                    Icon(
                        Icons.Default.Settings,
                        contentDescription = stringResource(R.string.sport_customize),
                        tint = StageColors.ControlFill,
                    )
                }
            }
        }

        // Sports Carousel (Horizontal scrolling)
        Text(
            stringResource(R.string.sport_my_sports),
            style = TextStyle(
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            ),
            modifier = Modifier.padding(bottom = 8.dp),
        )

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.mpx),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp)
                .focusGroup(),
        ) {
            items(sportOrder) { sport ->
                SportsChip(
                    text = sport.capitalize(),
                    on = sport == selectedSport,
                    onClick = { viewModel.setSport(sport) },
                )
            }
        }

        // League selector (if applicable)
        val leagues = viewModel.getLeaguesForSport(selectedSport)
        if (leagues.size > 1) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.mpx),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp)
                    .focusGroup(),
            ) {
                item {
                    SportsChip(
                        text = stringResource(R.string.common_all),
                        on = selectedLeague == null,
                        onClick = { viewModel.setLeague(null) },
                    )
                }
                items(leagues) { league ->
                    SportsChip(
                        text = league,
                        on = league == selectedLeague,
                        onClick = { viewModel.setLeague(league) },
                    )
                }
            }
        }

        // Replays list
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(StageColors.Ink)
                .trapAllFocusExit()
                .focusGroup(),
        ) {
            when (val state = replaysState) {
                is SportsReplaysViewModel.ReplaysState.Loading -> {
                    Text(
                        stringResource(R.string.sport_loading_replays),
                        modifier = Modifier.align(Alignment.Center),
                        color = StageColors.Muted,
                    )
                }

                is SportsReplaysViewModel.ReplaysState.Content -> {
                    if (state.replays.isEmpty()) {
                        Text(
                            stringResource(R.string.sport_no_replays),
                            modifier = Modifier.align(Alignment.Center),
                            color = StageColors.Muted,
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .focusGroup(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            userScrollEnabled = true,
                        ) {
                            items(state.replays.filter { it.sources.isNotEmpty() }) { replay ->
                                ReplayCard(
                                    replay = replay,
                                    onClick = {
                                        replay.sources.firstOrNull()?.let { source ->
                                            onPlayReplay(source.url)
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                is SportsReplaysViewModel.ReplaysState.Error -> {
                    Text(
                        stringResource(R.string.sport_load_failed),
                        modifier = Modifier.align(Alignment.Center),
                        color = StageColors.Danger,
                    )
                }

                is SportsReplaysViewModel.ReplaysState.Idle -> {
                    Text(
                        stringResource(R.string.sport_select_sport),
                        modifier = Modifier.align(Alignment.Center),
                        color = StageColors.Muted,
                    )
                }
            }
        }
    }
}

@Composable
fun ReplayCard(
    replay: SportsReplaysApi.ReplayMatch,
    onClick: () -> Unit,
) {
    val r = 20.mpx
    StageSurface(
        onClick = onClick,
        radius = r,
        focusStyle = StageFocus.FX,
        contentAlignment = Alignment.TopStart,
        modifier = Modifier
            .fillMaxWidth()
            .height(200.mpx),
        idle = Modifier
            .background(StageColors.Ink.copy(alpha = 0.045f), RoundedCornerShape(r)),
    ) { _ ->
        Column(Modifier.fillMaxSize().padding(horizontal = 20.mpx, vertical = 16.mpx)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val day = formatDateOnly(replay.date)
                Text(day, style = stageText(16.5f, 600), color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(formatTimeOnly(replay.date), style = stageText(17, 800), maxLines = 1, overflow = TextOverflow.Ellipsis, color = StageColors.Muted)
            }

            if (replay.homeTeam != null && replay.awayTeam != null) {
                Spacer(Modifier.height(12.mpx))
                Row(horizontalArrangement = Arrangement.spacedBy(13.mpx), verticalAlignment = Alignment.CenterVertically) {
                    Crest(replay.homeLogo, replay.homeTeam, 42)
                    Text(replay.homeTeam, style = stageText(21, 700), color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }

                Spacer(Modifier.height(12.mpx))
                Row(horizontalArrangement = Arrangement.spacedBy(13.mpx), verticalAlignment = Alignment.CenterVertically) {
                    Crest(replay.awayLogo, replay.awayTeam, 42)
                    Text(replay.awayTeam, style = stageText(21, 700), color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
            } else {
                Spacer(Modifier.height(12.mpx))
                Text(cleanTitle(replay.title), style = stageText(21, 700), color = StageColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }

            Spacer(Modifier.weight(1f))
            if (replay.location != null) {
                Text(replay.location, style = stageText(16.5f, 600), color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SportsCustomizeDialog(viewModel: SportsReplaysViewModel) {
    val customOrder by viewModel.customizeSportOrder.collectAsState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.8f)),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.8f)
                .background(Color(0xFF1A1A1A))
                .border(2.dp, Color(0xFF00D084)),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
            ) {
                Text(
                    "Customize Sports Order",
                    style = TextStyle(
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF00D084),
                    ),
                    modifier = Modifier.padding(bottom = 16.dp),
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(customOrder) { sport ->
                        SportOrderItem(
                            sport = sport,
                            onMoveUp = { viewModel.moveSportUp(sport) },
                            onMoveDown = { viewModel.moveSportDown(sport) },
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = { viewModel.resetSportOrder() },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Reset")
                    }

                    Button(
                        onClick = { viewModel.closeCustomizeDialog() },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Cancel")
                    }

                    Button(
                        onClick = { viewModel.saveCustomOrder() },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Save")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SportOrderItem(
    sport: String,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF2A2A2A))
            .border(1.dp, Color(0xFF333333)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                sport.capitalize(),
                style = TextStyle(
                    fontSize = 14.sp,
                    color = Color.White,
                ),
                modifier = Modifier.weight(1f),
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onMoveUp,
                    modifier = Modifier
                        .background(Color(0xFF0F2A1F))
                        .border(1.dp, Color(0xFF00D084)),
                ) {
                    Text("▲", color = Color(0xFF00D084), fontSize = 10.sp)
                }

                Button(
                    onClick = onMoveDown,
                    modifier = Modifier
                        .background(Color(0xFF0F2A1F))
                        .border(1.dp, Color(0xFF00D084)),
                ) {
                    Text("▼", color = Color(0xFF00D084), fontSize = 10.sp)
                }
            }
        }
    }
}

private fun formatDate(epochMillis: Long): String {
    val instant = Instant.ofEpochMilli(epochMillis)
    val formatter = DateTimeFormatter.ofPattern("MMM d, yyyy").withLocale(Locale.getDefault())
    return instant.atZone(java.time.ZoneId.systemDefault()).format(formatter)
}

private fun formatDateOnly(epochMillis: Long): String {
    val instant = Instant.ofEpochMilli(epochMillis)
    val formatter = DateTimeFormatter.ofPattern("MMM d").withLocale(Locale.getDefault())
    return instant.atZone(java.time.ZoneId.systemDefault()).format(formatter)
}

private fun formatTimeOnly(epochMillis: Long): String {
    val instant = Instant.ofEpochMilli(epochMillis)
    val formatter = DateTimeFormatter.ofPattern("HH:mm").withLocale(Locale.getDefault())
    return instant.atZone(java.time.ZoneId.systemDefault()).format(formatter)
}

private fun formatTime(epochMillis: Long): String {
    val instant = Instant.ofEpochMilli(epochMillis)
    val formatter = DateTimeFormatter.ofPattern("HH:mm").withLocale(Locale.getDefault())
    return instant.atZone(java.time.ZoneId.systemDefault()).format(formatter)
}

private fun String.capitalize(): String {
    return this.replace("_", " ")
        .split(" ")
        .joinToString(" ") { word ->
            word.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
        }
}

private fun cleanTitle(title: String): String {
    var clean = title.replace("_", " ")
        .replace(Regex("""\[.*?\]"""), "")
        .replace(Regex("""\(.*?\)"""), "")
        .trim()
    clean = clean.split(" ")
        .joinToString(" ") { word ->
            word.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
        }
    return clean.trim().ifEmpty { title }
}
