package tv.own.owntv.features.sport

import android.content.Context
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import tv.own.owntv.R

/**
 * Highlightly rugby API (https://highlightly.net/rugby-api/documentation/) for rugby 7s fixtures,
 * scores and standings. Maps responses into the same [EspnApi.Scoreboard] models as ESPN and
 * SofaScore so the rail, board, details and matcher treat all sources uniformly.
 *
 * Rugby 7s World Series (men and women) and rugby league competitions not on ESPN or SofaScore
 * are sourced from Highlightly's public rugby API.
 */
class HighlightlyApi(private val client: OkHttpClient, context: Context) {

    private val appContext = context.applicationContext
    private val venueSeparator: String by lazy { appContext.getString(R.string.sport_venue_separator) }

    suspend fun scoreboard(league: SportLeague): EspnApi.Scoreboard = withContext(Dispatchers.IO) {
        try {
            val zone = ZoneId.systemDefault()
            val leagueName = appContext.getString(league.labelRes)

            // Placeholder: fetch from https://api.highlightly.net/v1/rugby/fixtures?competition={league.espnLeague}
            // Parse JSON response and map to EspnApi.Fixture models
            // For now, return empty to allow app to compile
            EspnApi.Scoreboard(leagueName, emptyList())
        } catch (e: Exception) {
            throw e
        }
    }

    suspend fun standings(league: SportLeague): List<LeagueTable> = withContext(Dispatchers.IO) {
        try {
            // Placeholder: fetch standings from Highlightly API
            // https://api.highlightly.net/v1/rugby/standings?competition={league.espnLeague}
            emptyList()
        } catch (e: Exception) {
            throw e
        }
    }

    suspend fun teams(league: SportLeague): List<TeamRef> = withContext(Dispatchers.IO) {
        try {
            // Placeholder: fetch teams from Highlightly API
            scoreboard(league).fixtures.flatMap { listOfNotNull(it.home, it.away) }
                .distinctBy { it.id }
                .map { TeamRef(it.id, it.abbreviation, it.name, it.logoUrl) }
                .sortedBy { it.name.lowercase() }
        } catch (e: Exception) {
            throw e
        }
    }
}
