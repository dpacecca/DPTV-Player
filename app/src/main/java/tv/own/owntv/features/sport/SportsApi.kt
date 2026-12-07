package tv.own.owntv.features.sport

import tv.own.owntv.player.LiveDiagnosticsLog

/**
 * The one door Sport's data comes through (v2.5.0): each call goes to the league's own source
 * ([SportLeague.source]) — ESPN for nearly everything, Highlightly for rugby-specific coverage,
 * and Tribe for rugby union, rugby league, and AFL.
 * All sources answer in the same models, so [SportsViewModel] and everything after it stay source-blind.
 */
class SportsApi(
    private val espn: EspnApi,
    private val highlightly: HighlightlyApi,
    private val tribe: TribeApi,
    context: android.content.Context,
) {

    private val appContext = context.applicationContext

    /** A match's team sheets, from the source that set [Fixture.lineupMatchId]; null when unavailable. */
    suspend fun lineups(fixture: Fixture): Lineups? {
        val id = fixture.lineupMatchId ?: return null
        return tribe.lineups(id)
    }

    suspend fun scoreboard(league: SportLeague): EspnApi.Scoreboard = when (league.source) {
        LeagueSource.ESPN -> espnBoard(league)
        LeagueSource.HIGHLIGHTLY -> highlightly.scoreboard(league)
        LeagueSource.TRIBE -> tribe.scoreboard(league)
    }

    /**
     * One month of a league's games (v2.6.2, the calendar). ESPN answers a month at once;
     * other sources return their board's current state.
     */
    suspend fun month(league: SportLeague, month: java.time.YearMonth): EspnApi.Scoreboard = when {
        league.espnSport != CricketSport -> espn.scoreboard(league, month = month)
        else -> scoreboard(league)
    }



    /**
     * (DPTV v2.9.19) An ESPN league's board. ESPN's "current" scoreboard is one match day: for a
     * competition between rounds (rugby's Nations Championship, a league over an international break)
     * it holds only games already played, and nothing to come showed. When it has nothing after today,
     * this month and next are read too (ESPN answers a month at once) and joined to it.
     */
    private suspend fun espnBoard(league: SportLeague): EspnApi.Scoreboard {
        val current = espn.scoreboard(league)
        if (league.espnSport == CricketSport) return current
        val now = System.currentTimeMillis()
        if (!BoardRules.needsMonths(current.fixtures, now)) return current
        val thisMonth = java.time.YearMonth.now()
        val months = listOf(thisMonth, thisMonth.plusMonths(1)).mapNotNull { m ->
            runCatching { espn.scoreboard(league, month = m) }.getOrNull()
        }
        return current.copy(fixtures = BoardRules.join(current.fixtures, months.flatMap { it.fixtures }))
    }

    suspend fun standings(league: SportLeague): List<LeagueTable> = when (league.source) {
        LeagueSource.ESPN -> espn.standings(league)
        LeagueSource.HIGHLIGHTLY -> highlightly.standings(league)
        LeagueSource.TRIBE -> tribe.standings(league)
    }

    suspend fun teams(league: SportLeague): List<TeamRef> = when (league.source) {
        LeagueSource.ESPN -> espn.teams(league)
        LeagueSource.HIGHLIGHTLY -> highlightly.teams(league)
        LeagueSource.TRIBE -> tribe.teams(league)
    }

    private companion object {
        const val CricketSport = "cricket"

        /** A source failure, to logcat and to the Playback log page ("sport:" lines). */
        fun sportLog(message: String) {
            android.util.Log.w(LogTag, message)
            LiveDiagnosticsLog.event(LogPrefix + message)
        }

        const val LogTag = "SportsHub"
        const val LogPrefix = "sport: "
    }
}

/** (DPTV v2.9.19) When a league's board needs more than ESPN's current day, and how the parts join. */
internal object BoardRules {
    /** Nothing scheduled after [nowMs] on the board: the next games are on later days ESPN didn't send. */
    fun needsMonths(fixtures: List<Fixture>, nowMs: Long): Boolean = fixtures.none { it.dateMs > nowMs }

    /** [current] then [more], one per fixture id (the current board's copy kept: it is the freshest), by start. */
    fun join(current: List<Fixture>, more: List<Fixture>): List<Fixture> =
        (current + more).distinctBy { it.id }.sortedBy { it.dateMs }
}
