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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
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

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SportsReplaysScreen(
    viewModel: SportsReplaysViewModel,
    onReplaySelected: (SportsReplaysApi.ReplayMatch) -> Unit,
) {
    val selectedSport by viewModel.selectedSport.collectAsState()
    val selectedLeague by viewModel.selectedLeague.collectAsState()
    val replaysState by viewModel.replaysState.collectAsState()
    val lastFetchTime by viewModel.lastFetchTime.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.loadReplays()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F0F0F))
            .padding(24.dp),
    ) {
        // Header: Title + Refresh button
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
            }
        }

        // Sport selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(viewModel.availableSports) { sport ->
                    SportButton(
                        label = sport.capitalize(),
                        selected = sport == selectedSport,
                        onClick = { viewModel.setSport(sport) },
                    )
                }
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
                                    onClick = { onReplaySelected(replay) },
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
    val focusRequester = remember { FocusRequester() }

    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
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
