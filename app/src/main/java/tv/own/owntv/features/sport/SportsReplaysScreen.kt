package tv.own.owntv.features.sport

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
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
import tv.own.owntv.ui.theme.mpx

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SportsReplaysScreen(
    onChildFocused: () -> Unit = {},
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
            .background(Color(0xFF0F0F0F))
            .padding(24.dp),
    ) {
        // Header: Title + Refresh + Customize buttons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Sports Replays",
                style = TextStyle(
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF00D084),
                ),
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (lastFetchTime != null) {
                    Text(
                        "Updated: ${formatTime(lastFetchTime!!)}",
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
                        contentDescription = "Refresh",
                        tint = Color(0xFF00D084),
                    )
                }

                IconButton(
                    onClick = { viewModel.openCustomizeDialog() },
                    modifier = Modifier.focusable(),
                ) {
                    Icon(
                        Icons.Default.Settings,
                        contentDescription = "Customize Sports Order",
                        tint = Color(0xFF00D084),
                    )
                }
            }
        }

        // Sports Carousel (Horizontal scrolling)
        Text(
            "My Sports",
            style = TextStyle(
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            ),
            modifier = Modifier.padding(bottom = 8.dp),
        )

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
        ) {
            items(sportOrder) { sport ->
                SportCarouselItem(
                    sport = sport,
                    selected = sport == selectedSport,
                    onClick = { viewModel.setSport(sport) },
                )
            }
        }

        // League selector (if applicable)
        val leagues = viewModel.getLeaguesForSport(selectedSport)
        if (leagues.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(leagues) { league ->
                        SportButton(
                            label = league,
                            selected = league == (selectedLeague ?: "All"),
                            onClick = { viewModel.setLeague(league) },
                        )
                    }
                }
            }
        }

        // Replays list
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF1A1A1A))
                .border(1.dp, Color(0xFF333333)),
        ) {
            when (val state = replaysState) {
                is SportsReplaysViewModel.ReplaysState.Loading -> {
                    Text(
                        "Loading replays...",
                        modifier = Modifier.align(Alignment.Center),
                        color = Color(0xFF999999),
                    )
                }

                is SportsReplaysViewModel.ReplaysState.Content -> {
                    if (state.replays.isEmpty()) {
                        Text(
                            "No replays available",
                            modifier = Modifier.align(Alignment.Center),
                            color = Color(0xFF999999),
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            userScrollEnabled = true,
                        ) {
                            items(state.replays) { replay ->
                                ReplayCard(
                                    replay = replay,
                                    onClick = { /* TODO: Handle replay selection */ },
                                )
                            }
                        }
                    }
                }

                is SportsReplaysViewModel.ReplaysState.Error -> {
                    Text(
                        "Failed to load replays",
                        modifier = Modifier.align(Alignment.Center),
                        color = Color.Red,
                    )
                }

                is SportsReplaysViewModel.ReplaysState.Idle -> {
                    Text(
                        "Select a sport",
                        modifier = Modifier.align(Alignment.Center),
                        color = Color(0xFF999999),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SportCarouselItem(
    sport: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        modifier = Modifier
            .focusable()
            .onFocusChanged { focused = it.isFocused }
            .border(
                2.dp,
                when {
                    selected -> Color(0xFF00D084)
                    focused -> Color(0xFF666666)
                    else -> Color(0xFF333333)
                },
            ),
    ) {
        Text(
            sport.capitalize(),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            color = if (selected) Color(0xFF00D084) else Color.White,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SportButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        modifier = Modifier
            .focusable()
            .onFocusChanged { focused = it.isFocused }
            .border(
                2.dp,
                if (selected) Color(0xFF00D084) else if (focused) Color(0xFF666666) else Color(0xFF333333),
            ),
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            color = if (selected) Color(0xFF00D084) else Color.White,
            fontSize = 12.sp,
        )
    }
}

@Composable
fun ReplayCard(
    replay: SportsReplaysApi.ReplayMatch,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .focusable()
            .onFocusChanged { focused = it.isFocused }
            .background(if (focused) Color(0xFF2A2A2A) else Color(0xFF1A1A1A))
            .border(1.dp, if (focused) Color(0xFF00D084) else Color(0xFF333333))
            .padding(12.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        replay.title,
                        style = TextStyle(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (focused) Color(0xFF00D084) else Color.White,
                        ),
                    )

                    if (replay.homeTeam != null && replay.awayTeam != null) {
                        Text(
                            "${replay.homeTeam} vs ${replay.awayTeam}",
                            style = TextStyle(
                                fontSize = 12.sp,
                                color = Color(0xFF999999),
                            ),
                        )
                    }

                    if (replay.league != null) {
                        Text(
                            replay.league,
                            style = TextStyle(
                                fontSize = 11.sp,
                                color = Color(0xFF666666),
                            ),
                        )
                    }
                }

                Column(
                    horizontalAlignment = Alignment.End,
                ) {
                    Text(
                        formatDate(replay.date),
                        style = TextStyle(
                            fontSize = 12.sp,
                            color = Color(0xFF999999),
                        ),
                    )

                    Text(
                        "${replay.duration} min • ${replay.quality}",
                        style = TextStyle(
                            fontSize = 11.sp,
                            color = Color(0xFF666666),
                        ),
                    )
                }
            }

            // Source buttons
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                replay.sources.forEach { source ->
                    Text(
                        source.name,
                        style = TextStyle(
                            fontSize = 10.sp,
                            color = Color(0xFF00D084),
                        ),
                        modifier = Modifier
                            .background(Color(0xFF0F2A1F))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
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
