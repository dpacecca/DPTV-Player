package tv.own.owntv.features.sport

import android.content.Context
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import tv.own.owntv.R

/**
 * Unified sports replays aggregator powered by Tribe API (cdnapi.tribesportsapp.com).
 * Fetches past match replays for 15+ sports using Tribe as the single source:
 * - Team sports: Soccer, NFL, NBA, MLB, Cricket, Hockey
 * - Rugby: Rugby Union, Rugby League
 * - Combat sports: UFC, WWE
 * - Formula racing: F1, F2, MotoGP
 *
 * All sports query Tribe API channels/slugs. Replays cached for 24 hours.
 */
class SportsReplaysApi(
    private val client: OkHttpClient,
    private val tribeApi: TribeApi,
    private val highlightlyApi: HighlightlyApi,
    context: Context,
) {
    private val appContext = context.applicationContext
    private val replayCache = mutableMapOf<String, Pair<Long, List<ReplayMatch>>>()

    data class ReplayMatch(
        val id: String = UUID.randomUUID().toString(),
        val title: String,
        val description: String = "",
        val sport: String,
        val league: String? = null,
        val homeTeam: String? = null,
        val awayTeam: String? = null,
        val date: Long,
        val duration: Int = 0,
        val sources: List<ReplaySource> = emptyList(),
        val thumbnail: String? = null,
        val quality: String = "720p",
        val language: String = "en",
    )

    data class ReplaySource(
        val id: String,
        val name: String,
        val url: String,
        val type: String = "stream",
        val availability: String = "available",
    )

    // Public API: fetch replays by sport from Tribe API
    suspend fun fetchReplays(
        sport: String,
        league: String? = null,
        days: Int = 7,
    ): List<ReplayMatch> = withContext(Dispatchers.IO) {
        val cacheKey = "$sport:$league"
        val cached = replayCache[cacheKey]
        if (cached != null && System.currentTimeMillis() - cached.first < 24 * 60 * 60_000) {
            return@withContext cached.second
        }

        val replays = fetchTribeReplays(sport, league, days)
            .sortedByDescending { it.date }

        replayCache[cacheKey] = System.currentTimeMillis() to replays
        replays
    }

    private suspend fun fetchTribeReplays(
        sport: String,
        league: String?,
        days: Int,
    ): List<ReplayMatch> = withContext(Dispatchers.IO) {
        try {
            val tribeLeagues = getTribeLeaguesForSport(sport)
            val replays = mutableListOf<ReplayMatch>()

            for (tribeLeague in tribeLeagues) {
                try {
                    val scoreboard = when (tribeLeague.source) {
                        LeagueSource.TRIBE -> tribeApi.scoreboard(tribeLeague)
                        LeagueSource.HIGHLIGHTLY -> highlightlyApi.scoreboard(tribeLeague)
                        LeagueSource.ESPN -> tribeApi.scoreboard(tribeLeague) // Fallback to Tribe
                    }

                    for (fixture in scoreboard.fixtures) {
                        if (fixture.state == FixtureState.FINISHED) {
                            val sourceName = when (tribeLeague.source) {
                                LeagueSource.TRIBE -> "Tribe Sports"
                                LeagueSource.HIGHLIGHTLY -> "Highlightly"
                                LeagueSource.ESPN -> "ESPN"
                            }
                            replays.add(
                                ReplayMatch(
                                    title = "${fixture.home?.name} vs ${fixture.away?.name}",
                                    description = fixture.round ?: fixture.tournament ?: "",
                                    sport = sport,
                                    league = tribeLeague.espnLeague,
                                    homeTeam = fixture.home?.name,
                                    awayTeam = fixture.away?.name,
                                    date = fixture.dateMs,
                                    duration = getDefaultDurationForSport(sport),
                                    sources = listOf(
                                        ReplaySource(
                                            id = "${tribeLeague.source.name.lowercase()}_${fixture.id}",
                                            name = sourceName,
                                            url = "${tribeLeague.source.name.lowercase()}://replay/${fixture.id}",
                                            type = "stream",
                                            availability = "available",
                                        ),
                                    ),
                                    thumbnail = fixture.home?.logoUrl,
                                    quality = "720p",
                                    language = "en",
                                ),
                            )
                        }
                    }
                } catch (e: Exception) {
                    // Continue to next league if one fails
                }
            }

            replays.distinctBy { "${it.title}:${it.date}" }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * Map all sports to Tribe API leagues/channels or ESPN as fallback.
     * Tribe API: Rugby, Soccer, NFL, NBA, MLB, Cricket
     * ESPN: Hockey, UFC, WWE, Formula 1, Formula 2, MotoGP (not on Tribe)
     */
    private fun getTribeLeaguesForSport(sport: String): List<SportLeague> {
        return SportsLeagues.filter { league ->
            when (sport.lowercase()) {
                // Rugby sports (Tribe API)
                "rugby", "rugby_union", "rugby-union" -> {
                    league.source == LeagueSource.TRIBE &&
                    league.id.contains("rugby", ignoreCase = true) &&
                    !league.id.contains("league", ignoreCase = true)
                }
                "rugby_league", "rugby-league" -> {
                    league.source == LeagueSource.TRIBE &&
                    league.id.contains("league", ignoreCase = true)
                }

                // Rugby 7s (Highlightly API)
                "rugby7s", "rugby_7s", "rugby-7s" -> {
                    league.source == LeagueSource.HIGHLIGHTLY &&
                    league.id.contains("7s", ignoreCase = true)
                }

                // Soccer / Football (Tribe API)
                "soccer", "football" -> {
                    league.source == LeagueSource.TRIBE &&
                    league.espnLeague in listOf(
                        "football-english-premier-league",
                        "football-spanish-la-liga",
                        "football-italian-serie-a",
                        "football-german-bundesliga",
                        "football-french-ligue-1",
                        "football-uefa-champions-league",
                    )
                }

                // American Football / NFL (Tribe API)
                "nfl", "american_football" -> {
                    league.source == LeagueSource.TRIBE &&
                    league.espnLeague == "american-football-nfl"
                }

                // Basketball / NBA (Tribe API)
                "nba", "basketball" -> {
                    league.source == LeagueSource.TRIBE &&
                    league.espnLeague == "basketball-nba"
                }

                // Baseball / MLB (Tribe API)
                "mlb", "baseball" -> {
                    league.source == LeagueSource.TRIBE &&
                    league.espnLeague == "baseball-mlb"
                }

                // Cricket (Tribe API)
                "cricket" -> {
                    league.source == LeagueSource.TRIBE &&
                    league.espnLeague in listOf(
                        "cricket-international-mens-cricket",
                        "cricket-australian-big-bash",
                        "cricket-indian-premier-league",
                    )
                }

                // ESPN-sourced sports (not on Tribe API)
                "hockey", "nhl", "ice_hockey" -> {
                    league.source == LeagueSource.ESPN &&
                    league.espnLeague.contains("hockey", ignoreCase = true)
                }
                "ufc" -> {
                    league.source == LeagueSource.ESPN &&
                    league.espnLeague.contains("ufc", ignoreCase = true)
                }
                "wwe" -> {
                    league.source == LeagueSource.ESPN &&
                    league.espnLeague.contains("wwe", ignoreCase = true)
                }
                "formula1", "f1" -> {
                    league.source == LeagueSource.ESPN &&
                    league.espnLeague.contains("formula", ignoreCase = true) &&
                    league.espnLeague.contains("1", ignoreCase = true)
                }
                "formula2", "f2" -> {
                    league.source == LeagueSource.ESPN &&
                    league.espnLeague.contains("formula", ignoreCase = true) &&
                    league.espnLeague.contains("2", ignoreCase = true)
                }
                "motogp", "moto_gp" -> {
                    league.source == LeagueSource.ESPN &&
                    league.espnLeague.contains("motogp", ignoreCase = true)
                }

                else -> false
            }
        }
    }

    /**
     * Default match duration in minutes for each sport.
     * Used when Tribe API doesn't provide explicit duration.
     */
    private fun getDefaultDurationForSport(sport: String): Int {
        return when (sport.lowercase()) {
            "rugby", "rugby_union", "rugby-union", "rugby_league", "rugby-league" -> 90
            "nfl", "american_football" -> 180
            "nba", "basketball" -> 150
            "mlb", "baseball" -> 180
            "soccer", "football" -> 95
            "cricket" -> 300
            "hockey", "nhl", "ice_hockey" -> 150
            "ufc" -> 150
            "wwe" -> 180
            "formula1", "f1" -> 150
            "formula2", "f2" -> 120
            "motogp", "moto_gp" -> 120
            else -> 120
        }
    }

    // Search replays by team or keywords
    suspend fun searchReplays(query: String): List<ReplayMatch> = withContext(Dispatchers.IO) {
        // In production, this would search all cached replays or hit an API
        emptyList()
    }

    fun clearCache() {
        replayCache.clear()
    }
}
