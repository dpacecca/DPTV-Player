package tv.own.owntv.features.sport

import android.content.Context
import java.time.Instant

/**
 * Sports Replays preferences: custom sport order, favorites, search history, recommendations.
 * Stored in SportsPrefs (same as sports hub settings).
 */
class SportsReplaysPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("sports_replays_prefs", Context.MODE_PRIVATE)

    // Custom sport ordering (comma-separated)
    var sportOrder: List<String>
        get() {
            val stored = prefs.getString("sport_order", "") ?: ""
            return if (stored.isEmpty()) emptyList() else stored.split(",")
        }
        set(value) {
            prefs.edit().putString("sport_order", value.joinToString(",")).apply()
        }

    // Favorite sports (comma-separated)
    var favoriteSports: Set<String>
        get() = prefs.getStringSet("favorite_sports", emptySet()) ?: emptySet()
        set(value) {
            prefs.edit().putStringSet("favorite_sports", value).apply()
        }

    // Most frequently watched sports (count-based)
    var watchedSportsCount: Map<String, Int>
        get() {
            val stored = prefs.getString("watched_sports_count", "{}") ?: "{}"
            return parseJson(stored) ?: emptyMap()
        }
        set(value) {
            prefs.edit().putString("watched_sports_count", toJson(value)).apply()
        }

    // Recent searches (comma-separated, limited to 20)
    var recentSearches: List<String>
        get() {
            val stored = prefs.getString("recent_searches", "") ?: ""
            return if (stored.isEmpty()) emptyList() else stored.split("||").take(20)
        }
        set(value) {
            prefs.edit().putString("recent_searches", value.take(20).joinToString("||")).apply()
        }

    fun addRecentSearch(query: String) {
        val current = recentSearches.toMutableList()
        current.remove(query)
        current.add(0, query)
        recentSearches = current.take(20)
    }

    fun clearRecentSearches() {
        prefs.edit().remove("recent_searches").apply()
    }

    // Last watched replay (for resume)
    var lastWatchedReplayId: String?
        get() = prefs.getString("last_watched_replay_id", null)
        set(value) {
            if (value == null) {
                prefs.edit().remove("last_watched_replay_id").apply()
            } else {
                prefs.edit().putString("last_watched_replay_id", value).apply()
            }
        }

    var lastWatchedSport: String?
        get() = prefs.getString("last_watched_sport", null)
        set(value) {
            if (value == null) {
                prefs.edit().remove("last_watched_sport").apply()
            } else {
                prefs.edit().putString("last_watched_sport", value).apply()
            }
        }

    // Clear all replays data (but keep sport order)
    fun clearReplaysHistory() {
        prefs.edit()
            .remove("favorite_sports")
            .remove("watched_sports_count")
            .remove("recent_searches")
            .remove("last_watched_replay_id")
            .remove("last_watched_sport")
            .apply()
    }

    private fun parseJson(json: String): Map<String, Int>? {
        return try {
            val map = mutableMapOf<String, Int>()
            json.removeSurrounding("{", "}")
                .split(",")
                .forEach { pair ->
                    val (key, value) = pair.split(":").map { it.trim().trim('"') }
                    map[key] = value.toIntOrNull() ?: 0
                }
            map
        } catch (e: Exception) {
            null
        }
    }

    private fun toJson(map: Map<String, Int>): String {
        return "{" + map.entries.joinToString(",") { (k, v) -> "\"$k\":$v" } + "}"
    }
}

/**
 * In-memory model for replay watch history and progress.
 * TODO: Persist to Room database if needed for long-term storage.
 */
data class ReplayHistory(
    val replayId: String,
    val sport: String,
    val title: String,
    val lastWatchedAt: Long = System.currentTimeMillis(),
    val progressMs: Long = 0, // Last watched position in milliseconds
    val durationMs: Long = 0,
    val watchCount: Int = 1, // How many times watched
)

data class ReplayFavorite(
    val replayId: String,
    val sport: String,
    val title: String,
    val addedAt: Long = System.currentTimeMillis(),
)

/**
 * Recommendation engine: suggests replays based on watch history.
 */
class ReplayRecommendationEngine {

    fun getRecommendations(
        watchHistory: List<ReplayHistory>,
        allReplays: List<SportsReplaysApi.ReplayMatch>,
        limit: Int = 10,
    ): List<SportsReplaysApi.ReplayMatch> {
        if (watchHistory.isEmpty() || allReplays.isEmpty()) {
            return allReplays.take(limit)
        }

        // Score based on:
        // 1. Same sport as recently watched (weight: 50)
        // 2. Similar league (weight: 30)
        // 3. Recent and highly rated (weight: 20)
        val recentSports = watchHistory.sortedByDescending { it.lastWatchedAt }
            .take(5)
            .map { it.sport }
            .toSet()

        return allReplays.map { replay ->
            val score = when {
                replay.sport in recentSports -> 50
                else -> 0
            } + (100 - (System.currentTimeMillis() - replay.date) / (24 * 60 * 60 * 1000)).toInt().coerceIn(0, 20)

            replay to score
        }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
    }

    fun getMostWatchedSports(watchHistory: List<ReplayHistory>): List<String> {
        return watchHistory
            .groupingBy { it.sport }
            .eachCount()
            .toList()
            .sortedByDescending { it.second }
            .map { it.first }
    }
}
