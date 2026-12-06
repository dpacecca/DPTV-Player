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
        const val BASE = "https://rugby.highlightly.net"
        const val MATCHES_PATH = "/matches"
        const val STANDINGS_PATH = "/standings"
        const val API_KEY = "11c80f19-4d37-4f3a-84e3-b8d2f725fb71"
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

        val url = "$BASE$MATCHES_PATH?leagueId=${league.espnLeague}"
        val request = Request.Builder()
            .url(url)
            .addHeader("X-API-Key", API_KEY)
            .build()

        val response = try {
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList<Fixture>()
                val body = resp.body?.string() ?: return@use emptyList<Fixture>()
                val json = JSONObject(body)
                val fixtures = json.optJSONArray("data") ?: JSONArray()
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

        val url = "$BASE$STANDINGS_PATH?leagueId=${league.espnLeague}&season=2026"
        val request = Request.Builder()
            .url(url)
            .addHeader("X-API-Key", API_KEY)
            .build()

        val response = try {
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList<LeagueTable>()
                val body = resp.body?.string() ?: return@use emptyList<LeagueTable>()
                val json = JSONObject(body)
                val standings = json.optJSONObject("data") ?: return@use emptyList<LeagueTable>()
                val groups = standings.optJSONArray("groups") ?: JSONArray()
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
            val homeScore = score?.optString("home", "") ?: ""
            val awayScore = score?.optString("away", "") ?: ""
            val rawStatus = json.optString("status", "UNKNOWN")

            val fixtureState = when (rawStatus.uppercase()) {
                "LIVE" -> FixtureState.LIVE
                "FINISHED", "COMPLETED" -> FixtureState.FINISHED
                else -> FixtureState.UPCOMING
            }

            val statusLine = if (fixtureState == FixtureState.UPCOMING) {
                java.time.format.DateTimeFormatter.ofPattern("HH:mm")
                    .withZone(java.time.ZoneId.systemDefault())
                    .format(Instant.ofEpochMilli(dateMs))
            } else if (homeScore.isNotEmpty() && awayScore.isNotEmpty()) {
                "$homeScore - $awayScore"
            } else {
                rawStatus
            }

            Fixture(
                id = json.optString("id", UUID.randomUUID().toString()),
                leagueId = league.id,
                dateMs = dateMs,
                state = fixtureState,
                statusLine = statusLine,
                home = SportTeam(
                    id = homeTeam.optString("id", ""),
                    name = homeTeam.optString("name", ""),
                    abbreviation = homeTeam.optString("code", ""),
                    logoUrl = homeTeam.optString("crest", ""),
                    colorHex = null,
                    score = homeScore.ifEmpty { null },
                    winner = false,
                    homeAway = "home"
                ),
                away = SportTeam(
                    id = awayTeam.optString("id", ""),
                    name = awayTeam.optString("name", ""),
                    abbreviation = awayTeam.optString("code", ""),
                    logoUrl = awayTeam.optString("crest", ""),
                    colorHex = null,
                    score = awayScore.ifEmpty { null },
                    winner = false,
                    homeAway = "away"
                ),
                broadcasts = json.optJSONArray("broadcasts")?.let { bcast ->
                    (0 until bcast.length()).mapNotNull { idx ->
                        bcast.optJSONObject(idx)?.optString("broadcaster")
                    }
                } ?: emptyList(),
                channelHints = emptyList(),
                venue = json.optJSONObject("venue")?.optString("name", "") ?: "",
                round = null,
                week = null,
                note = null,
            )
        } catch (e: Exception) {
            null
        }
    }

    private fun tableFrom(json: JSONObject, league: SportLeague): LeagueTable? {
        return try {
            val rowsArray = json.optJSONArray("rows") ?: JSONArray()
            val rows = (0 until rowsArray.length()).mapNotNull { idx ->
                val row = rowsArray.optJSONObject(idx) ?: return@mapNotNull null
                val position = row.optInt("position", 0)
                val played = row.optInt("playedGames", 0)
                val pointsFor = row.optInt("pointsFor", 0)
                val pointsAgainst = row.optInt("pointsAgainst", 0)
                StandingRow(
                    rank = position.toString(),
                    teamName = row.optString("teamName", ""),
                    teamAbbrev = row.optString("teamCode", ""),
                    logoUrl = row.optString("teamCrest", ""),
                    stats = listOf(
                        played.toString(),
                        "$pointsFor-$pointsAgainst",
                        row.optInt("points", 0).toString()
                    )
                )
            }

            LeagueTable(
                leagueId = league.id,
                groupName = json.optString("type"),
                columns = listOf(
                    appContext.getString(R.string.sport_table_played),
                    appContext.getString(R.string.sport_table_difference),
                    appContext.getString(R.string.sport_table_points),
                ),
                rows = rows,
            )
        } catch (e: Exception) {
            null
        }
    }
}
