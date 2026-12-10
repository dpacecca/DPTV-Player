package tv.own.owntv.features.sport

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * MediaFusion Sports Replays API integration.
 * Fetches sports replays from MediaFusion Stremio addon.
 * Base URL: https://mediafusion.fun/stremio/manifest.json
 */
class MediaFusionApi(private val client: OkHttpClient) {

    companion object {
        private const val BASE = "https://mediafusion.fun"
        private const val MANIFEST = "$BASE/stremio/manifest.json"
        private const val CATALOG = "$BASE/stremio/catalog"
    }

    suspend fun fetchReplays(sport: String): List<SportsReplaysApi.ReplayMatch> = withContext(Dispatchers.IO) {
        try {
            val catalogUrl = "$CATALOG/sports/$sport/replays.json"
            val request = Request.Builder().url(catalogUrl).build()
            val response = client.newCall(request).execute()

            if (!response.isSuccessful) return@withContext emptyList()

            val body = response.body?.string() ?: return@withContext emptyList()
            val json = JSONObject(body)
            val metas = json.optJSONArray("metas") ?: return@withContext emptyList()

            val replays = mutableListOf<SportsReplaysApi.ReplayMatch>()
            for (i in 0 until metas.length()) {
                val meta = metas.optJSONObject(i) ?: continue
                val replay = parseReplayMeta(meta, sport)
                if (replay != null) {
                    replays.add(replay)
                }
            }

            replays.sortedByDescending { it.date }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun parseReplayMeta(meta: JSONObject, sport: String): SportsReplaysApi.ReplayMatch? {
        try {
            val id = meta.optString("id", return null).takeIf { it.isNotBlank() } ?: return null
            val name = meta.optString("name", "")
            val description = meta.optString("description", "")
            val poster = meta.optString("poster", "")
            val logo = meta.optString("logo", "")

            val (homeTeam, awayTeam, date, location) = parseMatchInfo(name, description, sport)

            val source = SportsReplaysApi.ReplaySource(
                id = "mediafusion_$id",
                name = "MediaFusion",
                url = "mediafusion://replay/$id",
                type = "stream",
                availability = "available",
            )

            return SportsReplaysApi.ReplayMatch(
                id = id,
                title = name,
                description = description,
                sport = sport,
                league = extractLeague(description),
                homeTeam = homeTeam,
                awayTeam = awayTeam,
                homeLogo = poster.takeIf { it.isNotBlank() },
                awayLogo = poster.takeIf { it.isNotBlank() },
                location = location,
                date = date,
                duration = 0,
                sources = listOf(source),
                thumbnail = poster.takeIf { it.isNotBlank() },
                quality = "720p",
                language = "en",
            )
        } catch (e: Exception) {
            return null
        }
    }

    private fun parseMatchInfo(
        name: String,
        description: String,
        sport: String
    ): Tuple4<String?, String?, Long, String?> {
        val parts = name.split("-").map { it.trim() }

        var homeTeam: String? = null
        var awayTeam: String? = null
        var date = System.currentTimeMillis()
        var location: String? = null

        if (parts.isNotEmpty()) {
            val matchup = parts[0]
            if (matchup.contains("vs", ignoreCase = true)) {
                val teams = matchup.split(Regex("vs|v\\.", RegexOption.IGNORE_CASE))
                if (teams.size >= 2) {
                    homeTeam = teams[0].trim()
                    awayTeam = teams[1].trim()
                }
            }
        }

        try {
            val datePattern = Regex("""\d{4}-\d{2}-\d{2}""")
            datePattern.find(description)?.value?.let { dateStr ->
                val formatter = DateTimeFormatter.ISO_LOCAL_DATE
                val instant = java.time.LocalDate.parse(dateStr, formatter)
                    .atStartOfDay(java.time.ZoneId.systemDefault())
                    .toInstant()
                date = instant.toEpochMilli()
            }
        } catch (e: Exception) {
            // Keep default
        }

        return Tuple4(homeTeam, awayTeam, date, location)
    }

    private fun extractLeague(description: String): String? {
        val leagueParts = description.split("|", "-", ",")
        return leagueParts.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
    }

    data class Tuple4<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
