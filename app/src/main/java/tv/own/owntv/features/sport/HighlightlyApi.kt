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
 * Highlightly rugby API (https://highlightly.net/rugby-api/documentation/) for rugby 7s fixtures,
 * scores and standings. Maps responses into the same [EspnApi.Scoreboard] models as ESPN and
 * SofaScore so the rail, board, details and matcher treat all sources uniformly.
 *
 * Rugby 7s World Series (men and women) and rugby league competitions not on ESPN or SofaScore
 * are sourced from Highlightly's public rugby API, providing comprehensive match details, live
 * scores, broadcasts, and team information.
 */
class HighlightlyApi(private val client: OkHttpClient, context: Context) {

    private val appContext = context.applicationContext
    private val venueSeparator: String by lazy { appContext.getString(R.string.sport_venue_separator) }

    private companion object {
        const val BASE = "https://api.highlightly.net/v1/rugby"
        const val FIXTURES_PATH = "/fixtures"
        const val STANDINGS_PATH = "/standings"
    }

    private val fixtureCache = HashMap<String, Pair<Long, List<Fixture>>>()
    private val standingsCache = HashMap<String, Pair<Long, List<LeagueTable>>>()
    private val fixtureLock = Mutex()
    private val standingsLock = Mutex()

    suspend fun scoreboard(league: SportLeague): EspnApi.Scoreboard = withContext(Dispatchers.IO) {
        try {
            val leagueName = appContext.getString(league.labelRes)
            val fixtures = fetchFixtures(league)
            EspnApi.Scoreboard(leagueName, fixtures)
        } catch (e: Exception) {
            throw e
        }
    }

    suspend fun standings(league: SportLeague): List<LeagueTable> = withContext(Dispatchers.IO) {
        fetchStandings(league)
    }

    suspend fun teams(league: SportLeague): List<TeamRef> = withContext(Dispatchers.IO) {
        scoreboard(league).fixtures.flatMap { listOfNotNull(it.home, it.away) }
            .distinctBy { it.id }
            .map { TeamRef(it.id, it.abbreviation, it.name, it.logoUrl) }
            .sortedBy { it.name.lowercase() }
    }

    private suspend fun fetchFixtures(league: SportLeague): List<Fixture> = fixtureLock.withLock {
        val cached = fixtureCache[league.espnLeague]
        if (cached != null && System.currentTimeMillis() - cached.first < 5 * 60_000) {
            return@withLock cached.second
        }

        val url = "$BASE$FIXTURES_PATH?competition=${league.espnLeague}"
        val request = Request.Builder().url(url).build()

        val response = try {
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList<Fixture>()
                val body = resp.body?.string() ?: return@use emptyList<Fixture>()
                val json = JSONObject(body)
                val fixtures = json.optJSONArray("fixtures") ?: JSONArray()
                (0 until fixtures.length()).mapNotNull { idx ->
                    fixtureFrom(fixtures.getJSONObject(idx), league)
                }
            }
        } catch (e: Exception) {
            emptyList()
        }

        fixtureCache[league.espnLeague] = System.currentTimeMillis() to response
        response
    }

    private suspend fun fetchStandings(league: SportLeague): List<LeagueTable> = standingsLock.withLock {
        val cached = standingsCache[league.espnLeague]
        if (cached != null && System.currentTimeMillis() - cached.first < 5 * 60_000) {
            return@withLock cached.second
        }

        val url = "$BASE$STANDINGS_PATH?competition=${league.espnLeague}"
        val request = Request.Builder().url(url).build()

        val response = try {
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList<LeagueTable>()
                val body = resp.body?.string() ?: return@use emptyList<LeagueTable>()
                val json = JSONObject(body)
                val groups = json.optJSONArray("standings") ?: JSONArray()
                (0 until groups.length()).mapNotNull { idx ->
                    tableFrom(groups.getJSONObject(idx), league)
                }
            }
        } catch (e: Exception) {
            emptyList()
        }

        standingsCache[league.espnLeague] = System.currentTimeMillis() to response
        response
    }

    private fun fixtureFrom(json: JSONObject, league: SportLeague): Fixture? {
        return try {
            val homeTeam = json.optJSONObject("homeTeam") ?: return null
            val awayTeam = json.optJSONObject("awayTeam") ?: return null

            val utcDate = json.optString("utcDate", "")
            val dateMs = if (utcDate.isNotEmpty()) {
                try {
                    Instant.parse(utcDate).toEpochMilli()
                } catch (e: Exception) {
                    System.currentTimeMillis()
                }
            } else {
                System.currentTimeMillis()
            }

            val score = json.optJSONObject("score")
            val homeScore = score?.optInt("home", -1) ?: -1
            val awayScore = score?.optInt("away", -1) ?: -1
            val status = json.optString("status", "UNKNOWN")

            Fixture(
                id = json.optString("id", UUID.randomUUID().toString()),
                dateMs = dateMs,
                home = Team(
                    id = homeTeam.optString("id", ""),
                    name = homeTeam.optString("name", ""),
                    abbreviation = homeTeam.optString("code", ""),
                    logoUrl = homeTeam.optString("crest", "")
                ),
                away = Team(
                    id = awayTeam.optString("id", ""),
                    name = awayTeam.optString("name", ""),
                    abbreviation = awayTeam.optString("code", ""),
                    logoUrl = awayTeam.optString("crest", "")
                ),
                homeGoals = homeScore,
                awayGoals = awayScore,
                status = status,
                venue = json.optJSONObject("venue")?.optString("name", "")?.let { listOf(it) }.orEmpty(),
                broadcasts = json.optJSONArray("broadcasts")?.let { bcast ->
                    (0 until bcast.length()).mapNotNull { idx ->
                        bcast.optJSONObject(idx)?.optString("broadcaster")
                    }
                } ?: emptyList(),
                entries = emptyList(),
            )
        } catch (e: Exception) {
            null
        }
    }

    private fun tableFrom(json: JSONObject, league: SportLeague): LeagueTable? {
        return try {
            val rows = json.optJSONArray("rows") ?: JSONArray()
            val entries = (0 until rows.length()).mapNotNull { idx ->
                val row = rows.optJSONObject(idx) ?: return@mapNotNull null
                LeagueTable.Entry(
                    team = Team(
                        id = row.optString("teamId", ""),
                        name = row.optString("teamName", ""),
                        abbreviation = row.optString("teamCode", ""),
                        logoUrl = row.optString("teamCrest", "")
                    ),
                    position = row.optInt("position", 0),
                    played = row.optInt("playedGames", 0),
                    won = row.optInt("won", 0),
                    drawn = row.optInt("draw", 0),
                    lost = row.optInt("lost", 0),
                    pointsFor = row.optInt("pointsFor", 0),
                    pointsAgainst = row.optInt("pointsAgainst", 0),
                    goalDifference = row.optInt("goalDifference", 0),
                    points = row.optInt("points", 0),
                )
            }

            LeagueTable(
                name = json.optString("type", "Standings"),
                columns = listOf(
                    appContext.getString(R.string.sport_table_played),
                    appContext.getString(R.string.sport_table_difference),
                    appContext.getString(R.string.sport_table_points),
                ),
                entries = entries,
            )
        } catch (e: Exception) {
            null
        }
    }
}
