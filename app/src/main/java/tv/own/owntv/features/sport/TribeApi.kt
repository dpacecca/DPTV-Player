package tv.own.owntv.features.sport

import android.content.Context
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/**
 * Tribe Sports API (cdnapi.tribesportsapp.com) for rugby union and AFL fixtures.
 *
 * [SportLeague.espnLeague] holds one or more comma-separated Tribe channel slugs
 * (e.g. `rugby-union-french-pro-d2`). Per slug:
 *  1. `GET /channel/{slug}` → tournament group; its `season` field is the current season year.
 *  2. `GET /matches/search?customId={slug}&season={year}` → JSON array of every match of that season.
 *
 * Maps responses into the same [EspnApi.Scoreboard] models as ESPN and SofaScore.
 */
class TribeApi(private val client: OkHttpClient, context: Context) {

    private val appContext = context.applicationContext

    private companion object {
        const val BASE = "https://cdnapi.tribesportsapp.com" // technical: API endpoint
        const val CHANNEL_PATH = "/channel/" // technical: API path
        const val SEARCH_PATH = "/matches/search" // technical: API path
        const val MATCH_PATH = "/match/" // technical: API path
        const val FIXTURE_TTL_MS = 5 * 60_000L
        const val SEASON_TTL_MS = 12 * 60 * 60_000L
    }

    private val fixtureCache = HashMap<String, Pair<Long, List<Fixture>>>()
    private val seasonCache = HashMap<String, Pair<Long, Int>>()
    private val fixtureLock = Mutex()
    private val timeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm") // technical: time pattern
        .withZone(ZoneId.systemDefault())

    suspend fun scoreboard(league: SportLeague): EspnApi.Scoreboard = withContext(Dispatchers.IO) {
        val leagueName = appContext.getString(league.labelRes)
        EspnApi.Scoreboard(leagueName, fetchFixtures(league, leagueName))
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

    private suspend fun fetchFixtures(league: SportLeague, leagueName: String): List<Fixture> = fixtureLock.withLock {
        val now = System.currentTimeMillis()
        fixtureCache[league.espnLeague]?.let { (at, list) ->
            if (now - at < FIXTURE_TTL_MS) return@withLock list
        }

        val slugs = league.espnLeague.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val all = mutableListOf<Fixture>()
        var anySuccess = false
        for (slug in slugs) {
            val season = currentSeason(slug) ?: continue
            val matches = searchMatches(slug, season) ?: continue
            anySuccess = true
            for (i in 0 until matches.length()) {
                matches.optJSONObject(i)?.let { fixtureFrom(it, league, leagueName) }?.let(all::add)
            }
        }

        val result = all.distinctBy { it.id }.sortedBy { it.dateMs }
        // Do not cache a total failure, so the next refresh retries instead of showing nothing for 5 min.
        if (anySuccess) fixtureCache[league.espnLeague] = now to result
        result
    }

    /** The channel's current season year, e.g. 2026 for the 2026-27 French Pro D2. */
    private fun currentSeason(slug: String): Int? {
        val now = System.currentTimeMillis()
        seasonCache[slug]?.let { (at, year) -> if (now - at < SEASON_TTL_MS) return year }
        val json = getJson(BASE + CHANNEL_PATH + slug) as? JSONObject ?: return seasonCache[slug]?.second
        val year = json.optInt("season", 0).takeIf { it > 0 } ?: return null
        seasonCache[slug] = now to year
        return year
    }

    private fun searchMatches(slug: String, season: Int): JSONArray? {
        val url = (BASE + SEARCH_PATH).toHttpUrl().newBuilder()
            .addQueryParameter("customId", slug) // technical: query key
            .addQueryParameter("season", season.toString()) // technical: query key
            .build()
            .toString()
        return getJson(url) as? JSONArray
    }

    private fun getJson(url: String): Any? = try {
        client.newCall(Request.Builder().url(url).build()).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val body = resp.body?.string()?.trim().orEmpty()
            when {
                body.startsWith("[") -> JSONArray(body)
                body.startsWith("{") -> JSONObject(body)
                else -> null
            }
        }
    } catch (e: Exception) {
        null
    }

    private fun fixtureFrom(json: JSONObject, league: SportLeague, leagueName: String): Fixture? {
        val home = json.optJSONObject("home") ?: return null
        val away = json.optJSONObject("away") ?: return null
        val id = json.optString("customId").ifEmpty { return null }

        val scheduled = json.optString("adjustedScheduled").ifEmpty { json.optString("scheduled") }
        val dateMs = runCatching { Instant.parse(scheduled).toEpochMilli() }.getOrNull() ?: return null

        val status = json.optString("status").lowercase()
        val ended = json.optBoolean("ended", false)
        val started = json.optBoolean("started", false)
        val state = when {
            ended || status == "closed" || status == "complete" || status == "ended" -> FixtureState.FINISHED
            started || status == "live" || status == "inprogress" || status == "halftime" -> FixtureState.LIVE
            else -> FixtureState.UPCOMING
        }

        val homeScore = json.scoreOrNull("homeScore")
        val awayScore = json.scoreOrNull("awayScore")
        val hs = homeScore?.toIntOrNull()
        val aws = awayScore?.toIntOrNull()
        val finished = state == FixtureState.FINISHED

        val statusLine = when {
            status == "postponed" || status == "cancelled" || status == "canceled" -> status
            state == FixtureState.UPCOMING -> timeFormat.format(Instant.ofEpochMilli(dateMs))
            homeScore != null && awayScore != null -> "$homeScore - $awayScore"
            else -> status
        }

        return Fixture(
            id = id,
            leagueId = league.id,
            dateMs = dateMs,
            state = state,
            statusLine = statusLine,
            home = teamFrom(home, homeScore, finished && hs != null && aws != null && hs > aws, "home"),
            away = teamFrom(away, awayScore, finished && hs != null && aws != null && aws > hs, "away"),
            broadcasts = emptyList(),
            channelHints = emptyList(),
            venue = null,
            lineupMatchId = id,
            // Sevens/cup matches carry a stage label ("Pool A", "SF"); league matches a round number.
            round = json.optString("heading").ifEmpty { json.optString("roundName") }.ifEmpty { null },
            roundNumber = json.optInt("round", 0).takeIf { it > 0 },
            tournament = json.optJSONObject("tournamentGroup")?.optString("name")?.ifEmpty { null }
                ?: leagueName.ifEmpty { null },
        )
    }

    /**
     * Team sheets from `GET /match/{customId}`: `lineups[]` per team (`teamCId`; entries `pid`,
     * `j` = shirt number, `s` = starter) and `players[]` for names. Empty sheets until announced;
     * null when the request fails.
     */
    suspend fun lineups(matchId: String): Lineups? = withContext(Dispatchers.IO) {
        val json = getJson(BASE + MATCH_PATH + matchId) as? JSONObject ?: return@withContext null
        val names = HashMap<String, String>()
        json.optJSONArray("players")?.let { arr ->
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                val name = listOf(p.optString("firstName"), p.optString("lastName"))
                    .filter { it.isNotBlank() }.joinToString(" ")
                if (name.isNotEmpty()) names[p.optString("customId")] = name
            }
        }
        val sheets = HashMap<String, TeamLineup>()
        json.optJSONArray("lineups")?.let { arr ->
            for (i in 0 until arr.length()) {
                val team = arr.optJSONObject(i) ?: continue
                val entries = team.optJSONArray("lineup") ?: continue
                val starters = mutableListOf<LineupPlayer>()
                val bench = mutableListOf<LineupPlayer>()
                for (k in 0 until entries.length()) {
                    val e = entries.optJSONObject(k) ?: continue
                    val name = names[e.optString("pid")] ?: continue
                    val player = LineupPlayer(number = e.optInt("j", 0).takeIf { it > 0 }, name = name, position = null)
                    if (e.optBoolean("s", false)) starters += player else bench += player
                }
                sheets[team.optString("teamCId")] = TeamLineup(
                    starters.sortedBy { it.number ?: Int.MAX_VALUE },
                    bench.sortedBy { it.number ?: Int.MAX_VALUE },
                )
            }
        }
        val empty = TeamLineup(emptyList(), emptyList())
        Lineups(
            home = sheets[json.optString("homeCId")] ?: empty,
            away = sheets[json.optString("awayCId")] ?: empty,
        )
    }

    private fun teamFrom(team: JSONObject, score: String?, winner: Boolean, side: String): SportTeam {
        val name = team.optString("name")
        return SportTeam(
            id = team.optString("customId"),
            name = name,
            abbreviation = team.optString("alias").ifEmpty { name.take(3).uppercase() },
            logoUrl = team.optJSONObject("logo")?.optString("url")?.ifEmpty { null },
            colorHex = null,
            score = score,
            winner = winner,
            homeAway = side,
        )
    }

    private fun JSONObject.scoreOrNull(key: String): String? =
        if (has(key) && !isNull(key)) optInt(key, -1).takeIf { it >= 0 }?.toString() else null
}
