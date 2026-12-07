package tv.own.owntv.features.sport

import android.content.Context
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.json.JSONArray
import tv.own.owntv.R

/**
 * Tribe Sports API (cdnapi.tribesportsapp.com) for rugby union, rugby league, and AFL fixtures.
 * Scrapes comprehensive tournament data and live match details with current fixture information.
 * Maps responses into the same [EspnApi.Scoreboard] models as ESPN and SofaScore.
 */
class TribeApi(private val client: OkHttpClient, context: Context) {

    private val appContext = context.applicationContext
    private val venueSeparator: String by lazy { appContext.getString(R.string.sport_venue_separator) }

    private companion object {
        const val BASE = "https://cdnapi.tribesportsapp.com" // technical: API endpoint
        const val MATCH_PATH = "/match" // technical: API path
        const val TOURNAMENT_PATH = "/tournaments" // technical: API path
    }

    private val fixtureCache = HashMap<String, Pair<Long, List<Fixture>>>()
    private val fixtureLock = Mutex()

    suspend fun scoreboard(league: SportLeague): EspnApi.Scoreboard = withContext(Dispatchers.IO) {
        try {
            val leagueName = appContext.getString(league.labelRes)
            val fixtures = fetchFixtures(league, leagueName)
            EspnApi.Scoreboard(leagueName, fixtures)
        } catch (e: Exception) {
            throw e
        }
    }

    suspend fun standings(league: SportLeague): List<LeagueTable> = withContext(Dispatchers.IO) {
        emptyList()
    }

    suspend fun teams(league: SportLeague): List<TeamRef> = withContext(Dispatchers.IO) {
        scoreboard(league).fixtures.flatMap { listOfNotNull(it.home, it.away) }
            .distinctBy { it.id }
            .map { TeamRef(it.id, it.abbreviation, it.name, it.logoUrl) }
            .sortedBy { it.name.lowercase() }
    }

    private suspend fun fetchFixtures(league: SportLeague, leagueName: String = ""): List<Fixture> = fixtureLock.withLock {
        val cached = fixtureCache[league.espnLeague]
        if (cached != null && System.currentTimeMillis() - cached.first < 5 * 60_000) {
            return@withLock cached.second
        }

        val leagueIds = league.espnLeague.split(",").map { it.trim() }
        val allFixtures = mutableListOf<Fixture>()

        for (leagueId in leagueIds) {
            try {
                val url = "$BASE$MATCH_PATH/$leagueId"
                val request = Request.Builder()
                    .url(url)
                    .build()

                val fixtures = client.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList<Fixture>()
                    val body = resp.body?.string() ?: return@use emptyList<Fixture>()

                    // Handle both single object and array responses
                    if (body.trim().startsWith("[")) {
                        val jsonArray = JSONArray(body)
                        (0 until jsonArray.length()).mapNotNull { idx ->
                            fixtureFrom(jsonArray.getJSONObject(idx), league, leagueName)
                        }
                    } else {
                        val jsonObj = JSONObject(body)
                        // If it's a single tournament object with matches
                        jsonObj.optJSONArray("matches")?.let { matches ->
                            (0 until matches.length()).mapNotNull { idx ->
                                fixtureFrom(matches.getJSONObject(idx), league, leagueName)
                            }
                        } ?: emptyList()
                    }
                }
                allFixtures.addAll(fixtures)
            } catch (e: Exception) {
                // Continue with next league ID on error
            }
        }

        val response = allFixtures.sortedByDescending { it.dateMs }
        fixtureCache[league.espnLeague] = System.currentTimeMillis() to response
        return@withLock response
    }

    private fun fixtureFrom(json: JSONObject, league: SportLeague, leagueName: String = ""): Fixture? {
        return try {
            val home = json.optJSONObject("home") ?: return null
            val away = json.optJSONObject("away") ?: return null

            val scheduled = json.optString("scheduled", "")
            val dateMs = if (scheduled.isNotEmpty()) {
                try {
                    Instant.parse(scheduled).toEpochMilli()
                } catch (e: Exception) {
                    System.currentTimeMillis()
                }
            } else {
                System.currentTimeMillis()
            }

            val status = json.optString("status", "")
            val ended = json.optBoolean("ended", false)

            val homeScore = json.optString("homeScore", "").ifEmpty { null }
            val awayScore = json.optString("awayScore", "").ifEmpty { null }

            val fixtureState = when {
                ended -> FixtureState.FINISHED
                status.uppercase() in listOf("LIVE", "STARTED") -> FixtureState.LIVE
                else -> FixtureState.UPCOMING
            }

            val statusLine = when {
                fixtureState == FixtureState.UPCOMING -> {
                    java.time.format.DateTimeFormatter.ofPattern("HH:mm")
                        .withZone(java.time.ZoneId.systemDefault())
                        .format(Instant.ofEpochMilli(dateMs))
                }
                homeScore != null && awayScore != null -> "$homeScore - $awayScore"
                else -> status
            }

            val homeName = home.optString("name", "")
            val awayName = away.optString("name", "")

            Fixture(
                id = json.optString("customId", UUID.randomUUID().toString()),
                leagueId = league.id,
                dateMs = dateMs,
                state = fixtureState,
                statusLine = statusLine,
                home = SportTeam(
                    id = home.optString("customId", ""),
                    name = homeName,
                    abbreviation = homeName.take(3).uppercase(),
                    logoUrl = home.optJSONObject("logo")?.optString("url", ""),
                    colorHex = null,
                    score = homeScore,
                    winner = false,
                    homeAway = "home"
                ),
                away = SportTeam(
                    id = away.optString("customId", ""),
                    name = awayName,
                    abbreviation = awayName.take(3).uppercase(),
                    logoUrl = away.optJSONObject("logo")?.optString("url", ""),
                    colorHex = null,
                    score = awayScore,
                    winner = false,
                    homeAway = "away"
                ),
                broadcasts = emptyList(),
                channelHints = emptyList(),
                venue = json.optJSONObject("venue")?.optString("name", "") ?: "",
                round = json.optInt("round", 0).let { if (it > 0) it.toString() else null },
                week = null,
                note = null,
                tournament = leagueName.ifEmpty { null },
            )
        } catch (e: Exception) {
            null
        }
    }
}
