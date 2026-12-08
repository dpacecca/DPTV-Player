package tv.own.owntv.features.sport

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Sports replays hub: carousel of sports, reorderable, with filtering & playback. */
class SportsReplaysViewModel(
    private val api: SportsReplaysApi,
) : ViewModel() {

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

    // User's custom sport order (stored preference)
    private val _sportOrder = MutableStateFlow(defaultSports)
    val sportOrder: StateFlow<List<String>> = _sportOrder.asStateFlow()

    // Current sport filter
    private val _selectedSport = MutableStateFlow("soccer")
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

    // Search results
    private val _searchResults = MutableStateFlow<List<SportsReplaysApi.ReplayMatch>>(emptyList())
    val searchResults: StateFlow<List<SportsReplaysApi.ReplayMatch>> = _searchResults.asStateFlow()

    // Last fetch timestamp (for refresh indication)
    private val _lastFetchTime = MutableStateFlow<Long?>(null)
    val lastFetchTime: StateFlow<Long?> = _lastFetchTime.asStateFlow()

    // Customization dialog state
    private val _showCustomizeDialog = MutableStateFlow(false)
    val showCustomizeDialog: StateFlow<Boolean> = _showCustomizeDialog.asStateFlow()

    // Reorderable sports list during customization
    private val _customizeSportOrder = MutableStateFlow(defaultSports)
    val customizeSportOrder: StateFlow<List<String>> = _customizeSportOrder.asStateFlow()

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
        _customizeSportOrder.value = _sportOrder.value.toList()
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
        _sportOrder.value = _customizeSportOrder.value.toList()
        // TODO: Persist to SportsPrefs or DataStore
        closeCustomizeDialog()
    }

    fun resetSportOrder() {
        _customizeSportOrder.value = defaultSports.toList()
    }
}
