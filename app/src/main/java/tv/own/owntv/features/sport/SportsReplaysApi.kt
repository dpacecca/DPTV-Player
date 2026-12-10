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
 * Unified sports replays aggregator powered by MediaFusion Stremio addon.
 * Fetches past match replays for 15+ sports from MediaFusion:
 * - Team sports: Soccer, NFL, NBA, MLB, Cricket, Hockey
 * - Rugby: Rugby Union, Rugby League
 * - Combat sports: UFC, WWE
 * - Formula racing: F1, F2, MotoGP
 *
 * All sports query MediaFusion API. Replays cached for 24 hours.
 */
class SportsReplaysApi(
    private val client: OkHttpClient,
    private val mediaFusionApi: MediaFusionApi,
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
        val homeLogo: String? = null,
        val awayLogo: String? = null,
        val location: String? = null,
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

        val replays = mediaFusionApi.fetchReplays(sport)
            .let { allReplays ->
                if (league != null && league != appContext.getString(R.string.sport_replays_all_leagues)) {
                    allReplays.filter { it.league?.contains(league, ignoreCase = true) == true }
                } else {
                    allReplays
                }
            }
            .sortedByDescending { it.date }

        replayCache[cacheKey] = System.currentTimeMillis() to replays
        replays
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
