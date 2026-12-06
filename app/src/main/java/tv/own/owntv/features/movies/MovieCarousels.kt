@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

package tv.own.owntv.features.movies

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.clip
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.rememberCoroutineScope
import androidx.tv.material3.Text
import androidx.compose.runtime.Composable
import kotlinx.coroutines.launch
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.repository.SmartCategoriesRepository
import tv.own.owntv.features.shell.components.VodPosterArt
import tv.own.owntv.features.shell.components.vodRating
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.stage.StagePoster
import tv.own.owntv.ui.stage.StageSegmented
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/**
 * (DPTV v2.9.31) How a movie category's grid is ordered. [POPULAR] is "Featured": DPTV-Server's own order
 * (Trending by rank, New releases newest first, a genre by popularity, a decade newest first), the default.
 */
internal enum class SmartSort { POPULAR, ALPHA, RATING, RELEASE }

internal fun List<SmartCategoriesRepository.Film>.sortedFor(sort: SmartSort): List<SmartCategoriesRepository.Film> = when (sort) {
    SmartSort.POPULAR -> this
    SmartSort.ALPHA -> sortedBy { it.movie.name.lowercase() }
    SmartSort.RATING -> sortedWith(compareByDescending<SmartCategoriesRepository.Film> { it.rating ?: -1.0 }.thenBy { it.movie.name.lowercase() })
    SmartSort.RELEASE -> sortedWith(compareByDescending<SmartCategoriesRepository.Film> { it.release.orEmpty() }.thenBy { it.movie.name.lowercase() })
}

/** How many films a carousel shows before its View more tile. */
internal const val CarouselFilms = 10

/** Callbacks shared by the carousels and a category's grid. */
internal class MovieTileActions(
    val posterOf: (MovieEntity) -> String?,
    val progressOf: (MovieEntity) -> Float?,
    val watchedOf: (MovieEntity) -> Boolean,
    val onFocus: (MovieEntity) -> Unit,
    /** (v2.10.1) OK: the film's details page, with Play and the rest. */
    val onOpen: (SmartCategoriesRepository.Film) -> Unit,
    /** The film whose details were open, and the requester that brings focus back to its tile. */
    val restoreId: Long?,
    val restoreFocus: FocusRequester,
    val onMenu: (MovieEntity) -> Unit,
    /** ◀ at the start of a row: the categories sheet. */
    val onLeftEdge: () -> Unit,
)

/**
 * (DPTV v2.9.31) One carousel per DPTV-Server movie category: the category's own tile first (OK opens
 * the whole category), then its first [CarouselFilms] films, then View more (the whole category again). The focused film fills the
 * hero above, as browsing a category does. Across a row the focused poster stays in the middle; down
 * the rows, the focused row comes to the top.
 */
@Composable
internal fun MovieCarousels(
    categories: List<SmartCategoriesRepository.Category>,
    start: Dp,
    end: Dp,
    firstFocus: FocusRequester,
    actions: MovieTileActions,
    onViewMore: (SmartCategoriesRepository.Category) -> Unit,
    modifier: Modifier = Modifier,
) {
    val headerPx = with(LocalDensity.current) { 52.mpx.toPx() }
    val rowSpec = remember {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                offset - (containerSize - size) / 2f
        }
    }
    val columnSpec = remember(headerPx) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset - headerPx
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides columnSpec) {
        LazyColumn(
            modifier = modifier,
            contentPadding = PaddingValues(top = 6.mpx, bottom = 40.mpx),
            verticalArrangement = Arrangement.spacedBy(18.mpx),
        ) {
            itemsIndexed(categories, key = { _, c -> c.id }) { rowIndex, category ->
                Column(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(start = start, bottom = 12.mpx), verticalAlignment = Alignment.Bottom) {
                        Text(
                            category.name, style = stageText(24, 800), color = StageColors.Text,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "  ·  ${category.films.size}", style = stageText(18, 500), color = StageColors.Muted,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    CompositionLocalProvider(LocalBringIntoViewSpec provides rowSpec) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(20.mpx),
                            contentPadding = PaddingValues(start = start, end = end, top = 10.mpx, bottom = 14.mpx),
                            modifier = Modifier.fillMaxWidth().focusRestorer().focusGroup(),
                        ) {
                            // The category's own tile first: OK opens the whole category; ▶ browses its films.
                            item(key = "name") {
                                StagePoster(
                                    title = category.name,
                                    onClick = { onViewMore(category) },
                                    width = 160.mpx, height = 240.mpx,
                                    modifier = Modifier
                                        .then(if (rowIndex == 0) Modifier.focusRequester(firstFocus) else Modifier)
                                        .onPreviewKeyEvent { e ->
                                            e.type == KeyEventType.KeyDown && e.key == Key.DirectionLeft && run { actions.onLeftEdge(); true }
                                        },
                                ) { CategoryCover(category, category.films.firstOrNull()?.movie?.let(actions.posterOf)) }
                            }
                            itemsIndexed(category.films.take(CarouselFilms), key = { _, f -> f.movie.id }) { _, film ->
                                MovieTile(film = film, width = 160.mpx, height = 240.mpx, actions = actions)
                            }
                            // …and View more at the end, with the category's full count.
                            item(key = "more") {
                                StagePoster(
                                    title = stringResource(R.string.movies_view_more),
                                    onClick = { onViewMore(category) },
                                    width = 160.mpx, height = 240.mpx,
                                ) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            OwnTVIcon(OwnTVIcon.CHEVRON, StageColors.Text, Modifier.size(44.mpx))
                                            Spacer(Modifier.height(10.mpx))
                                            Text(
                                                category.films.size.toString(), style = stageText(20, 700), color = StageColors.Muted,
                                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** (DPTV v2.9.31) A whole movie category, after View more: its films in a grid, ordered by [sort]. */
@Composable
internal fun SmartCategoryGrid(
    category: SmartCategoriesRepository.Category,
    sort: SmartSort,
    onSort: (SmartSort) -> Unit,
    columns: Int,
    start: Dp,
    end: Dp,
    firstFocus: FocusRequester,
    actions: MovieTileActions,
    modifier: Modifier = Modifier,
) {
    val films = remember(category, sort) { category.films.sortedFor(sort) }
    val labels = listOf(
        stringResource(R.string.movies_sort_popular),
        stringResource(R.string.settings_sort_alpha),
        stringResource(R.string.settings_sort_rating),
        stringResource(R.string.movies_sort_release_date),
    )
    // For A-Z sorting: build letter -> index map for quick jumps
    val letterIndexMap = remember(films, sort) {
        if (sort == SmartSort.ALPHA) {
            val map = mutableMapOf<Char, Int>()
            films.forEachIndexed { idx, film ->
                val firstChar = film.movie.name.firstOrNull()?.let { c ->
                    if (c.isLetter()) c.uppercaseChar() else '#'
                } ?: '#'
                if (!map.containsKey(firstChar)) map[firstChar] = idx
            }
            map
        } else emptyMap()
    }
    val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()

    Column(modifier) {
        Row(Modifier.padding(start = start, end = end).fillMaxWidth().focusGroup(), verticalAlignment = Alignment.CenterVertically) {
            StageSegmented(
                options = labels,
                selected = sort.ordinal,
                onSelect = { i -> onSort(SmartSort.entries[i]) },
            )
        }
        Spacer(Modifier.height(14.mpx))
        Row(Modifier.fillMaxWidth().weight(1f)) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns.coerceAtLeast(1)),
                horizontalArrangement = Arrangement.spacedBy(26.mpx),
                verticalArrangement = Arrangement.spacedBy(30.mpx),
                contentPadding = PaddingValues(start = start, end = 0.mpx, top = 14.mpx, bottom = 24.mpx),
                state = gridState,
                modifier = Modifier.weight(1f),
            ) {
                itemsIndexed(films, key = { _, f -> f.movie.id }) { index, film ->
                    val scope = rememberCoroutineScope()
                    MovieTile(
                        film = film, width = 196.mpx, height = 294.mpx, actions = actions,
                        modifier = Modifier
                            .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier)
                            .onPreviewKeyEvent { e ->
                                when {
                                    // Up at top row -> scroll to sort menu
                                    e.type == KeyEventType.KeyDown && e.key == Key.DirectionUp &&
                                    index < columns.coerceAtLeast(1) -> {
                                        scope.launch {
                                            gridState.animateScrollToItem(0)
                                        }
                                        true
                                    }
                                    // Left at leftmost -> go back to categories
                                    index % columns.coerceAtLeast(1) == 0 && e.type == KeyEventType.KeyDown &&
                                    e.key == Key.DirectionLeft -> {
                                        actions.onLeftEdge()
                                        true
                                    }
                                    else -> false
                                }
                            },
                    )
                }
            }
            // A-Z jump menu when sorting alphabetically
            if (sort == SmartSort.ALPHA && letterIndexMap.isNotEmpty()) {
                AlphabetJumpMenu(
                    letterIndexMap = letterIndexMap,
                    gridState = gridState,
                    modifier = Modifier.padding(end = end, top = 14.mpx, bottom = 24.mpx),
                )
            }
        }
    }
}

@Composable
private fun AlphabetJumpMenu(
    letterIndexMap: Map<Char, Int>,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(20.mpx)
            .background(Color.Black.copy(alpha = 0.3f), androidx.compose.foundation.shape.RoundedCornerShape(8.mpx))
            .padding(4.mpx),
        verticalArrangement = Arrangement.spacedBy(2.mpx),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // # for numbers and non-alpha characters
        if (letterIndexMap.containsKey('#')) {
            Text(
                "#",
                style = stageText(10, 700),
                color = StageColors.Text,
                modifier = Modifier
                    .width(16.mpx)
                    .height(10.mpx)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(2.mpx))
                    .clickable {
                        val index = letterIndexMap['#'] ?: 0
                        scope.launch {
                            gridState.animateScrollToItem(index)
                        }
                    },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        for (letter in ('A'..'Z')) {
            if (letterIndexMap.containsKey(letter)) {
                Text(
                    letter.toString(),
                    style = stageText(10, 700),
                    color = StageColors.Text,
                    modifier = Modifier
                        .width(16.mpx)
                        .height(10.mpx)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(2.mpx))
                        .clickable {
                            val index = letterIndexMap[letter] ?: 0
                            scope.launch {
                                gridState.animateScrollToItem(index)
                            }
                        },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MovieTile(
    film: SmartCategoriesRepository.Film,
    width: Dp,
    height: Dp,
    actions: MovieTileActions,
    modifier: Modifier = Modifier,
) {
    val movie = film.movie
    StagePoster(
        title = movie.name,
        rating = film.rating?.takeIf { it > 0 }?.let(::vodRating),
        width = width, height = height,
        progress = actions.progressOf(movie),
        watched = actions.watchedOf(movie),
        onClick = { actions.onOpen(film) },
        onLongClick = { actions.onMenu(movie) },
        modifier = modifier
            .then(if (movie.id == actions.restoreId) Modifier.focusRequester(actions.restoreFocus) else Modifier)
            .onFocusChanged { if (it.isFocused) actions.onFocus(movie) }
            .onPreviewKeyEvent { e ->
                e.type == KeyEventType.KeyDown && e.key == Key.Menu && run { actions.onMenu(movie); true }
            },
    ) { VodPosterArt(actions.posterOf(movie), OwnTVIcon.MOVIES) }
}
