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
            val fixtures = fetchFixtures(league, leagueName)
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

    private suspend fun fetchFixtures(league: SportLeague, leagueName: String = ""): List<Fixture> = fixtureLock.withLock {
        val cached = fixtureCache[league.espnLeague]
        if (cached != null && System.currentTimeMillis() - cached.first < 5 * 60_000) {
            return@withLock cached.second
        }

        val leagueIds = league.espnLeague.split(",")
        val allFixtures = mutableListOf<Fixture>()

        for (leagueId in leagueIds) {
            val url = "$BASE$MATCHES_PATH?leagueId=${leagueId.trim()}"
            val request = Request.Builder()
                .url(url)
                .addHeader("x-rapidapi-key", API_KEY)
                .build()

            try {
                client.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val body = resp.body?.string() ?: return@use
                    val json = JSONObject(body)
                    val fixtures = json.optJSONArray("data") ?: JSONArray()
                    for (idx in 0 until fixtures.length()) {
                        fixtureFrom(fixtures.getJSONObject(idx), league, leagueName)?.let { allFixtures.add(it) }
                    }
                }
            } catch (e: Exception) {
                // Continue with next league
            }
        }

        val response = allFixtures.sortedByDescending { it.dateMs }
        fixtureCache[league.espnLeague] = System.currentTimeMillis() to response
        response
    }

    private suspend fun fetchStandings(league: SportLeague): List<LeagueTable> = standingsLock.withLock {
        val cached = standingsCache[league.espnLeague]
        if (cached != null && System.currentTimeMillis() - cached.first < 5 * 60_000) {
            return@withLock cached.second
        }

        val leagueIds = league.espnLeague.split(",")
        val allTables = mutableListOf<LeagueTable>()

        for (leagueId in leagueIds) {
            val url = "$BASE$STANDINGS_PATH?leagueId=${leagueId.trim()}&season=2026"
            val request = Request.Builder()
                .url(url)
                .addHeader("x-rapidapi-key", API_KEY)
                .build()

            try {
                client.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val body = resp.body?.string() ?: return@use
                    val json = JSONObject(body)
                    val standings = json.optJSONObject("data") ?: return@use
                    val groups = standings.optJSONArray("groups") ?: JSONArray()
                    for (idx in 0 until groups.length()) {
                        tableFrom(groups.getJSONObject(idx), league)?.let { allTables.add(it) }
                    }
                }
            } catch (e: Exception) {
                // Continue with next league
            }
        }

        standingsCache[league.espnLeague] = System.currentTimeMillis() to allTables
        allTables
    }

    private fun fixtureFrom(json: JSONObject, league: SportLeague, leagueName: String = ""): Fixture? {
        return try {
            val homeTeam = json.optJSONObject("homeTeam") ?: return null
            val awayTeam = json.optJSONObject("awayTeam") ?: return null

            val dateStr = json.optString("date", "")
            val dateMs = if (dateStr.isNotEmpty()) {
                try {
                    Instant.parse(dateStr).toEpochMilli()
                } catch (e: Exception) {
                    System.currentTimeMillis()
                }
            } else {
                System.currentTimeMillis()
            }

            val state = json.optJSONObject("state")
            val scoreStr = state?.optString("score", "") ?: ""
            val scores = scoreStr.split("-").map { it.trim() }
            val homeScore = scores.getOrNull(0) ?: ""
            val awayScore = scores.getOrNull(1) ?: ""
            val rawStatus = state?.optString("description", "UNKNOWN") ?: "UNKNOWN"

            val fixtureState = when (rawStatus.uppercase()) {
                "FIRST HALF", "SECOND HALF", "HALF TIME", "EXTRA TIME", "BREAK TIME", "PENALTIES" -> FixtureState.LIVE
                "FINISHED", "FINISHED AFTER EXTRA TIME" -> FixtureState.FINISHED
                "NOT STARTED", "TO BE ANNOUNCED", "POSTPONED" -> FixtureState.UPCOMING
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
                    abbreviation = homeTeam.optString("name", "").take(3).uppercase(),
                    logoUrl = homeTeam.optString("logo", ""),
                    colorHex = null,
                    score = homeScore.ifEmpty { null },
                    winner = false,
                    homeAway = "home"
                ),
                away = SportTeam(
                    id = awayTeam.optString("id", ""),
                    name = awayTeam.optString("name", ""),
                    abbreviation = awayTeam.optString("name", "").take(3).uppercase(),
                    logoUrl = awayTeam.optString("logo", ""),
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
                tournament = leagueName.ifEmpty { null },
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
