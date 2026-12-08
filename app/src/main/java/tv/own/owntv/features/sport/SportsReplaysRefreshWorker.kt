package tv.own.owntv.features.sport

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Background worker that refreshes sports replays hourly to keep cache fresh.
 * Pre-fetches replays for all configured sports so users see current content when opening Replays tab.
 */
class SportsReplaysRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params), KoinComponent {

    private val api: SportsReplaysApi by inject()
    private val prefs: SportsPrefs by inject()

    override suspend fun doWork(): Result {
        return try {
            val sportOrder = prefs.sportOrder.first()
            // Pre-fetch replays for all configured sports to refresh cache
            sportOrder.forEach { sport ->
                runCatching {
                    api.fetchReplays(sport, days = 7)
                }
            }
            Result.success()
        } catch (e: Exception) {
            // Don't fail the job on API errors; it will retry next hour
            Result.success()
        }
    }

    companion object {
        private const val WorkName = "sports-replays-refresh"

        fun ensure(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WorkName,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<SportsReplaysRefreshWorker>(1, TimeUnit.HOURS).build(),
            )
        }
    }
}
