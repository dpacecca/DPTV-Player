package tv.own.owntv.features.sport

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Sports replays hub: carousel, search, history, favorites, recommendations. */
class SportsReplaysViewModel(
    app: Application,
    private val api: SportsReplaysApi,
    private val sportsPrefs: SportsPrefs,
) : AndroidViewModel(app) {
    private val replaysPrefs = SportsReplaysPrefs(app)
    private val recommendationEngine = ReplayRecommendationEngine()
    private val _watchHistoryMutable = mutableListOf<ReplayHistory>()

    sealed interface ReplaysState {
        data object Idle : ReplaysState
        data object Loading : ReplaysState
        data class Content(val replays: List<SportsReplaysApi.ReplayMatch>) : ReplaysState
        data object Error : ReplaysState
    }

    // Available sports (default order: most popular first)
    private val defaultSports = listOf(
        "soccer",
        "nfl",
        "nba",
        "mlb",
        "cricket",
        "hockey",
        "rugby_union",
        "rugby_league",
        "formula1",
        "motogp",
        "formula2",
        "ufc",
        "wwe",
    )

    // User's custom sport order (shared with Live Sports Hub via SportsPrefs)
    val sportOrder: StateFlow<List<String>> = sportsPrefs.sportOrder
        .map { sportGroupNames ->
            if (sportGroupNames.isEmpty()) defaultSports
            else {
                val grouped = sportGroupNames.mapNotNull { name ->
                    mapSportGroupNameToReplayName(name)
                }
                grouped.ifEmpty { defaultSports }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), defaultSports)

    // Current sport filter
    private val _selectedSport = MutableStateFlow(replaysPrefs.lastWatchedSport ?: "soccer")
    val selectedSport: StateFlow<String> = _selectedSport.asStateFlow()

    // Current league filter
    private val _selectedLeague = MutableStateFlow<String?>(null)
    val selectedLeague: StateFlow<String?> = _selectedLeague.asStateFlow()

    // Replays for current filters
    private val _replaysState = MutableStateFlow<ReplaysState>(ReplaysState.Idle)
    val replaysState: StateFlow<ReplaysState> = _replaysState.asStateFlow()

    // Search query
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    // Search results (filtered by team/player name)
    private val _searchResults = MutableStateFlow<List<SportsReplaysApi.ReplayMatch>>(emptyList())
    val searchResults: StateFlow<List<SportsReplaysApi.ReplayMatch>> = _searchResults.asStateFlow()

    // Recent searches
    private val _recentSearches = MutableStateFlow(replaysPrefs.recentSearches)
    val recentSearches: StateFlow<List<String>> = _recentSearches.asStateFlow()

    // Replay history (recently watched)
    private val _watchHistory = MutableStateFlow<List<ReplayHistory>>(_watchHistoryMutable.toList())
    val watchHistory: StateFlow<List<ReplayHistory>> = _watchHistory.asStateFlow()

    // Favorite replays
    private val _favoriteReplays = MutableStateFlow<Set<String>>(replaysPrefs.favoriteSports)
    val favoriteReplays: StateFlow<Set<String>> = _favoriteReplays.asStateFlow()

    // Recommended replays (based on watch history)
    private val _recommendedReplays = MutableStateFlow<List<SportsReplaysApi.ReplayMatch>>(emptyList())
    val recommendedReplays: StateFlow<List<SportsReplaysApi.ReplayMatch>> = _recommendedReplays.asStateFlow()

    // Most watched sports (for carousel ranking)
    private val _mostWatchedSports = MutableStateFlow<List<String>>(emptyList())
    val mostWatchedSports: StateFlow<List<String>> = _mostWatchedSports.asStateFlow()

    // Last fetch timestamp (for refresh indication)
    private val _lastFetchTime = MutableStateFlow<Long?>(null)
    val lastFetchTime: StateFlow<Long?> = _lastFetchTime.asStateFlow()

    // Customization dialog state
    private val _showCustomizeDialog = MutableStateFlow(false)
    val showCustomizeDialog: StateFlow<Boolean> = _showCustomizeDialog.asStateFlow()

    // Reorderable sports list during customization
    private val _customizeSportOrder = MutableStateFlow(defaultSports)
    val customizeSportOrder: StateFlow<List<String>> = _customizeSportOrder.asStateFlow()

    // Current replay being watched (for progress tracking)
    private val _currentReplay = MutableStateFlow<SportsReplaysApi.ReplayMatch?>(null)
    val currentReplay: StateFlow<SportsReplaysApi.ReplayMatch?> = _currentReplay.asStateFlow()

    private val _watchProgress = MutableStateFlow(0L) // in milliseconds
    val watchProgress: StateFlow<Long> = _watchProgress.asStateFlow()

    // Available sports
    val availableSports: List<String> get() = defaultSports

    // Available leagues per sport
    fun getLeaguesForSport(sport: String): List<String> {
        return when (sport) {
            // Rugby
            "rugby_union" -> listOf("All", "Premiership", "Top 14", "United Rugby Championship", "Champions Cup", "Challenge Cup", "World Rugby")
            "rugby_league" -> listOf("All", "Super League", "NRL", "World Series")
            // Combat Sports
            "ufc" -> listOf("All", "Heavyweight", "Light Heavyweight", "Middleweight", "Welterweight", "Lightweight", "Featherweight")
            "wwe" -> listOf("All", "Raw", "SmackDown", "NXT", "Premium Live Events")
            // Formula Racing
            "formula1" -> listOf("All", "Formula 1 World Championship", "Current Season", "Classic Races")
            "formula2" -> listOf("All", "Current Season", "Classic Races")
            "motogp" -> listOf("All", "MotoGP", "Moto2", "Moto3", "Current Season")
            // Team Sports
            "soccer" -> listOf("All", "Premier League", "La Liga", "Serie A", "Bundesliga", "Ligue 1", "Champions League", "Europa League", "World Cup", "Euro")
            "nfl" -> listOf("All", "NFL Regular Season", "NFL Playoffs", "Super Bowl")
            "nba" -> listOf("All", "NBA Regular Season", "NBA Playoffs", "NBA Finals")
            "mlb" -> listOf("All", "MLB Regular Season", "MLB Playoffs", "World Series")
            "cricket" -> listOf("All", "Test", "ODI", "T20I", "IPL", "Big Bash", "County Cricket")
            "hockey" -> listOf("All", "NHL", "International", "Stanley Cup")
            else -> listOf("All")
        }
    }

    fun setSport(sport: String) {
        _selectedSport.value = sport
        _selectedLeague.value = null
        loadReplays()
    }

    fun setLeague(league: String?) {
        _selectedLeague.value = if (league == "All") null else league
        loadReplays()
    }

    fun loadReplays() {
        viewModelScope.launch {
            _replaysState.value = ReplaysState.Loading
            try {
                val replays = api.fetchReplays(
                    sport = _selectedSport.value,
                    league = _selectedLeague.value,
                    days = 7,
                )
                _replaysState.value = ReplaysState.Content(replays)
                _lastFetchTime.value = System.currentTimeMillis()
            } catch (e: Exception) {
                _replaysState.value = ReplaysState.Error
            }
        }
    }

    fun search(query: String) {
        _searchQuery.value = query
        viewModelScope.launch {
            if (query.isBlank()) {
                _searchResults.value = emptyList()
            } else {
                val results = api.searchReplays(query)
                _searchResults.value = results
            }
        }
    }

    fun clearSearch() {
        _searchQuery.value = ""
        _searchResults.value = emptyList()
    }

    fun refreshReplays() {
        api.clearCache()
        loadReplays()
    }

    // --- Sport customization / reordering ---

    fun openCustomizeDialog() {
        _customizeSportOrder.value = sportOrder.value.toList()
        _showCustomizeDialog.value = true
    }

    fun closeCustomizeDialog() {
        _showCustomizeDialog.value = false
    }

    fun moveSportUp(sport: String) {
        val current = _customizeSportOrder.value.toMutableList()
        val idx = current.indexOf(sport)
        if (idx > 0) {
            val temp = current[idx - 1]
            current[idx - 1] = current[idx]
            current[idx] = temp
            _customizeSportOrder.value = current
        }
    }

    fun moveSportDown(sport: String) {
        val current = _customizeSportOrder.value.toMutableList()
        val idx = current.indexOf(sport)
        if (idx < current.size - 1) {
            val temp = current[idx + 1]
            current[idx + 1] = current[idx]
            current[idx] = temp
            _customizeSportOrder.value = current
        }
    }

    fun saveCustomOrder() {
        val newOrder = _customizeSportOrder.value.toList()
        viewModelScope.launch {
            sportsPrefs.setSportOrder(mapSportNamesToGroups(newOrder).map { it.name })
        }
        closeCustomizeDialog()
    }

    fun resetSportOrder() {
        _customizeSportOrder.value = defaultSports.toList()
    }

    // --- Watch history & progress tracking ---

    fun startWatching(replay: SportsReplaysApi.ReplayMatch) {
        _currentReplay.value = replay
        _watchProgress.value = 0
        replaysPrefs.lastWatchedReplayId = replay.id
        replaysPrefs.lastWatchedSport = replay.sport
    }

    fun updateWatchProgress(progressMs: Long) {
        _watchProgress.value = progressMs
    }

    fun finishWatching() {
        val replay = _currentReplay.value ?: return
        val duration = (replay.duration * 60 * 1000).toLong()

        // Add to watch history
        val existing = _watchHistoryMutable.find { it.replayId == replay.id }
        if (existing != null) {
            _watchHistoryMutable.remove(existing)
            _watchHistoryMutable.add(0, existing.copy(
                lastWatchedAt = System.currentTimeMillis(),
                watchCount = existing.watchCount + 1,
                progressMs = _watchProgress.value,
            ))
        } else {
            _watchHistoryMutable.add(0, ReplayHistory(
                replayId = replay.id,
                sport = replay.sport,
                title = replay.title,
                lastWatchedAt = System.currentTimeMillis(),
                progressMs = _watchProgress.value,
                durationMs = duration,
                watchCount = 1,
            ))
        }

        // Update watched sports count for recommendations
        val counts = replaysPrefs.watchedSportsCount.toMutableMap()
        counts[replay.sport] = (counts[replay.sport] ?: 0) + 1
        replaysPrefs.watchedSportsCount = counts

        // Update most watched sports
        _mostWatchedSports.value = recommendationEngine.getMostWatchedSports(_watchHistoryMutable)
        _watchHistory.value = _watchHistoryMutable.toList()

        _currentReplay.value = null
        _watchProgress.value = 0
    }

    fun toggleFavorite(replayId: String) {
        val current = _favoriteReplays.value.toMutableSet()
        if (current.contains(replayId)) {
            current.remove(replayId)
        } else {
            current.add(replayId)
        }
        _favoriteReplays.value = current
        replaysPrefs.favoriteSports = current
    }

    fun isFavorite(replayId: String): Boolean {
        return _favoriteReplays.value.contains(replayId)
    }

    fun resumeLastReplay(): ReplayHistory? {
        return _watchHistoryMutable.firstOrNull { it.replayId == replaysPrefs.lastWatchedReplayId }
    }

    // --- Search functionality ---

    fun searchByTeamOrPlayer(query: String) {
        _searchQuery.value = query
        replaysPrefs.addRecentSearch(query)
        _recentSearches.value = replaysPrefs.recentSearches

        viewModelScope.launch {
            if (query.isBlank()) {
                _searchResults.value = emptyList()
            } else {
                val results = api.searchReplays(query)
                _searchResults.value = results
            }
        }
    }

    fun clearSearch() {
        _searchQuery.value = ""
        _searchResults.value = emptyList()
    }

    fun clearRecentSearches() {
        replaysPrefs.clearRecentSearches()
        _recentSearches.value = emptyList()
    }

    // --- Recommendations ---

    fun loadRecommendations(allReplays: List<SportsReplaysApi.ReplayMatch>) {
        viewModelScope.launch {
            val recommendations = recommendationEngine.getRecommendations(
                watchHistory = _watchHistoryMutable,
                allReplays = allReplays,
                limit = 10,
            )
            _recommendedReplays.value = recommendations
        }
    }

    // --- Persistence helpers ---

    private fun loadSportOrder(): List<String> {
        return sportOrder.value
    }

    private fun mapSportGroupNameToReplayName(groupName: String): String? {
        return when (groupName.uppercase()) {
            "SOCCER" -> "soccer"
            "AMERICAN_FOOTBALL" -> "nfl"
            "BASKETBALL" -> "nba"
            "BASEBALL" -> "mlb"
            "CRICKET" -> "cricket"
            "ICE_HOCKEY" -> "hockey"
            "RUGBY_UNION" -> "rugby_union"
            "RUGBY_LEAGUE" -> "rugby_league"
            "MOTORSPORT" -> "formula1"
            "MMA" -> "ufc"
            "OTHER" -> "wwe"
            else -> null
        }
    }

    private fun mapSportNamesToGroups(sportNames: List<String>): List<SportGroup> {
        return sportNames.mapNotNull { name ->
            when (name) {
                "soccer" -> SportGroup.SOCCER
                "nfl" -> SportGroup.AMERICAN_FOOTBALL
                "nba" -> SportGroup.BASKETBALL
                "mlb" -> SportGroup.BASEBALL
                "cricket" -> SportGroup.CRICKET
                "hockey" -> SportGroup.ICE_HOCKEY
                "rugby_union" -> SportGroup.RUGBY_UNION
                "rugby_league" -> SportGroup.RUGBY_LEAGUE
                "formula1", "formula2" -> SportGroup.MOTORSPORT
                "motogp" -> SportGroup.MOTORSPORT
                "ufc" -> SportGroup.MMA
                "wwe" -> SportGroup.OTHER
                else -> null
            }
        }.distinct()
    }

    override fun onCleared() {
        super.onCleared()
        // Sport order is managed via SportsPrefs, no need to save here
    }

    fun clearAllHistory() {
        _watchHistoryMutable.clear()
        _watchHistory.value = emptyList()
        _recommendedReplays.value = emptyList()
        replaysPrefs.clearReplaysHistory()
    }
}
