# Tribe API Slugs Required for Sports Replays v3.0.0b1

This document lists all the Tribe API channel slugs/identifiers needed to activate full Sports Replays support for all 15 sports.

## Format

Tribe API uses channel slugs like `rugby-union-premiership` or similar identifiers. Each entry below shows:
- **Sport**: The sport category
- **League**: The specific league/competition
- **Example Format**: How the slug should be structured
- **Status**: ✅ Working or 🔧 Needs slug

---

## Rugby ✅ Working

Already configured via existing `LeagueSource.TRIBE` entries in `SportsLeagues`:

| League | Slug Format | Status |
|--------|------------|--------|
| Premiership | `rugby-union-premiership` | ✅ |
| Top 14 | `rugby-union-top-14` | ✅ |
| United Rugby Championship | `rugby-union-united-rugby-championship` | ✅ |
| Champions Cup | `rugby-union-european-champions-cup` | ✅ |
| Challenge Cup | `rugby-union-european-challenge-cup` | ✅ |
| Rugby League - Super League | `rugby-league-super-league` | ✅ |
| Rugby League - NRL | `rugby-league-nrl` | ✅ |

---

## Soccer 🔧 Needs Slugs

| League | Slug Format | Status |
|--------|------------|--------|
| Premier League | `soccer-premier-league` or `soccer-eng-1` | 🔧 NEED |
| La Liga | `soccer-la-liga` or `soccer-esp-1` | 🔧 NEED |
| Serie A | `soccer-serie-a` or `soccer-ita-1` | 🔧 NEED |
| Bundesliga | `soccer-bundesliga` or `soccer-ger-1` | 🔧 NEED |
| Ligue 1 | `soccer-ligue-1` or `soccer-fra-1` | 🔧 NEED |
| Champions League | `soccer-champions-league` | 🔧 NEED |

---

## NFL 🔧 Needs Slugs

| Division/Category | Slug Format | Status |
|--------|------------|--------|
| Regular Season | `nfl-regular-season` | 🔧 NEED |
| Playoffs | `nfl-playoffs` | 🔧 NEED |
| Super Bowl | `nfl-super-bowl` | 🔧 NEED |

---

## NBA 🔧 Needs Slugs

| Division/Category | Slug Format | Status |
|--------|------------|--------|
| Regular Season | `nba-regular-season` | 🔧 NEED |
| Playoffs | `nba-playoffs` | 🔧 NEED |
| Finals | `nba-finals` | 🔧 NEED |

---

## MLB 🔧 Needs Slugs

| Division/Category | Slug Format | Status |
|--------|------------|--------|
| Regular Season | `mlb-regular-season` | 🔧 NEED |
| Playoffs | `mlb-playoffs` | 🔧 NEED |
| World Series | `mlb-world-series` | 🔧 NEED |

---

## Cricket 🔧 Needs Slugs

| Format | Slug Format | Status |
|--------|------------|--------|
| Test Matches | `cricket-test` | 🔧 NEED |
| ODI (One Day International) | `cricket-odi` | 🔧 NEED |
| T20 International | `cricket-t20i` | 🔧 NEED |
| IPL (Indian Premier League) | `cricket-ipl` | 🔧 NEED |
| Big Bash League | `cricket-big-bash` | 🔧 NEED |
| County Cricket | `cricket-county` | 🔧 NEED |

---

## Hockey 🔧 Needs Slugs

| League/Category | Slug Format | Status |
|--------|------------|--------|
| NHL | `hockey-nhl` | 🔧 NEED |
| International | `hockey-international` | 🔧 NEED |
| Stanley Cup | `hockey-stanley-cup` | 🔧 NEED |

---

## UFC 🔧 Needs Slugs

| Weight Class | Slug Format | Status |
|--------|------------|--------|
| Heavyweight | `ufc-heavyweight` | 🔧 NEED |
| Light Heavyweight | `ufc-light-heavyweight` | 🔧 NEED |
| Middleweight | `ufc-middleweight` | 🔧 NEED |
| Welterweight | `ufc-welterweight` | 🔧 NEED |
| Lightweight | `ufc-lightweight` | 🔧 NEED |
| Featherweight | `ufc-featherweight` | 🔧 NEED |

---

## WWE 🔧 Needs Slugs

| Show/Category | Slug Format | Status |
|--------|------------|--------|
| Raw | `wwe-raw` | 🔧 NEED |
| SmackDown | `wwe-smackdown` | 🔧 NEED |
| NXT | `wwe-nxt` | 🔧 NEED |
| Premium Live Events | `wwe-premium-live-events` | 🔧 NEED |
| Miscellaneous | `wwe-other` | 🔧 NEED |

---

## Formula 1 🔧 Needs Slugs

| Category | Slug Format | Status |
|--------|------------|--------|
| Current Season | `formula1-current` or `f1-current-season` | 🔧 NEED |
| Classic Races | `formula1-classics` or `f1-archive` | 🔧 NEED |

---

## Formula 2 🔧 Needs Slugs

| Category | Slug Format | Status |
|--------|------------|--------|
| Current Season | `formula2-current` or `f2-current-season` | 🔧 NEED |
| Classic Races | `formula2-classics` or `f2-archive` | 🔧 NEED |

---

## MotoGP 🔧 Needs Slugs

| Category | Slug Format | Status |
|--------|------------|--------|
| MotoGP | `motogp-current` or `motogp` | 🔧 NEED |
| Moto2 | `moto2-current` or `moto2` | 🔧 NEED |
| Moto3 | `moto3-current` or `moto3` | 🔧 NEED |

---

## How to Provide the Slugs

Once you have the correct Tribe API channel identifiers, update `SportsReplaysApi.kt`:

```kotlin
private fun getTribeLeaguesForSport(sport: String): List<SportLeague> {
    return SportsLeagues.filter { league ->
        league.source == LeagueSource.TRIBE && when (sport.lowercase()) {
            // Rugby (already working)
            "rugby", "rugby_union" -> league.id.contains("rugby") && !league.id.contains("league")
            "rugby_league" -> league.id.contains("league")
            
            // Add like this for other sports:
            "soccer" -> league.espnLeague in listOf(
                "soccer-premier-league",
                "soccer-la-liga",
                "soccer-serie-a",
                "soccer-bundesliga",
                "soccer-ligue-1",
                "soccer-champions-league",
            )
            "nfl" -> league.espnLeague in listOf(
                "nfl-regular-season",
                "nfl-playoffs",
                "nfl-super-bowl",
            )
            // ... and so on for each sport
            
            else -> false
        }
    }
}
```

## Verification Steps

1. Verify each slug works with Tribe API endpoint:
   ```
   GET https://cdnapi.tribesportsapp.com/channel/{slug}
   ```

2. Confirm it returns match data:
   ```
   GET https://cdnapi.tribesportsapp.com/matches/search?customId={slug}&season={year}
   ```

3. Test parsing matches into replay format

---

## Notes

- Tribe API is the **unified source** for all sports in v3.0.0b1
- Other sports (non-rugby) are framework-ready, waiting for slugs
- Slugs may vary between Tribe API versions - verify exact format
- Each sport might need 2-10 league/category identifiers
- Once all slugs are provided, full Sports Replays support will be active

**Total slugs needed: ~50-60 identifiers across 11 sports**
