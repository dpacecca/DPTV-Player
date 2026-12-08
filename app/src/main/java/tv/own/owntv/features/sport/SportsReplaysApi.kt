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
 * Sports replays aggregator powered by Tribe API (cdnapi.tribesportsapp.com).
 * Fetches past match replays for rugby union, AFL, and other sports, organizing
 * by sport, league, date. Replays are cached for 24 hours.
 */
class SportsReplaysApi(
    private val client: OkHttpClient,
    private val tribeApi: TribeApi,
    context: Context,
) {
    private val appContext = context.applicationContext
    private val replayCache = mutableMapOf<String, Pair<Long, List<ReplayMatch>>>()

    data class ReplayMatch(
        val id: String = UUID.randomUUID().toString(),
        val title: String,
        val description: String = "",
        val sport: String, // e.g., "football", "tennis", "mma"
        val league: String? = null, // e.g., "Premier League"
        val homeTeam: String? = null,
        val awayTeam: String? = null,
        val date: Long, // epoch millis
        val duration: Int = 0, // minutes
        val sources: List<ReplaySource> = emptyList(),
        val thumbnail: String? = null,
        val quality: String = "720p", // 480p, 720p, 1080p
        val language: String = "en",
    )

    data class ReplaySource(
        val id: String,
        val name: String, // e.g., "DLHD", "YouTube", "Sport-Video"
        val url: String,
        val type: String = "stream", // "stream", "torrent", "magnet"
        val availability: String = "available", // "available", "expired", "geo-blocked"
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

        val replays = fetchFromTribeApi(sport, league, days)
            .sortedByDescending { it.date }

        replayCache[cacheKey] = System.currentTimeMillis() to replays
        replays
    }

    private suspend fun fetchFromTribeApi(
        sport: String,
        league: String?,
        days: Int,
    ): List<ReplayMatch> = withContext(Dispatchers.IO) {
        try {
            // Map sports to Tribe channel slugs
            val tribeLeagues = getTribeLeaguesForSport(sport)
            val replays = mutableListOf<ReplayMatch>()

            for (tribeLeague in tribeLeagues) {
                try {
                    // Fetch finished matches from Tribe API (these are replays)
                    val scoreboard = tribeApi.scoreboard(tribeLeague)

                    for (fixture in scoreboard.fixtures) {
                        // Only include finished matches as replays
                        if (fixture.state == FixtureState.FINISHED) {
                            replays.add(
                                ReplayMatch(
                                    title = "${fixture.home?.name} vs ${fixture.away?.name}",
                                    description = fixture.round ?: "",
                                    sport = sport,
                                    league = tribeLeague.name,
                                    homeTeam = fixture.home?.name,
                                    awayTeam = fixture.away?.name,
                                    date = fixture.dateMs,
                                    duration = 90, // Default match duration
                                    sources = listOf(
                                        ReplaySource(
                                            id = "tribe_${fixture.id}",
                                            name = "Tribe Sports",
                                            url = "tribe://replay/${fixture.id}",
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
                    // Source unavailable, continue with next league
                }
            }

            replays
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun getTribeLeaguesForSport(sport: String): List<SportLeague> {
        return SportsLeagues.filter { league ->
            // Only include Tribe-based leagues
            league.source == LeagueSource.TRIBE && when (sport.lowercase()) {
                "rugby", "rugby_union", "rugby-union" -> league.id.contains("rugby", ignoreCase = true)
                "rugby_league", "rugby-league" -> league.id.contains("league", ignoreCase = true)
                else -> false
            }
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
