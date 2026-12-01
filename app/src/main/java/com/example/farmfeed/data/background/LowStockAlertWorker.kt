package com.example.farmfeed.data.background

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.farmfeed.R
import com.example.farmfeed.data.remote.SupabaseClientProvider
import com.example.farmfeed.data.repository.SupabaseFarmfeedRepository
import com.example.farmfeed.domain.model.Ingredient
import com.example.farmfeed.domain.usecase.CalculateFeedStockDays
import com.example.farmfeed.domain.usecase.FeedStockForecast
import kotlinx.coroutines.CancellationException
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** Loads current farm state and posts a notification when a feed first crosses the saved threshold. */
class LowStockAlertWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        return try {
            val userId = inputData.getString(LowStockAlertSchedule.USER_ID_KEY)
                ?: return Result.failure()
            val repository = SupabaseFarmfeedRepository(SupabaseClientProvider.client, userId)
            repository.initialize()
            val forecasts = CalculateFeedStockDays.calculate(
                repository.ingredients.value,
                repository.history.value,
                repository.lowStockThresholdDays.value,
                repository.animals.value
            )
            LowStockNotificationPublisher(applicationContext).publishNewCrossings(
                repository.ingredients.value,
                forecasts,
                repository.lowStockThresholdDays.value
            )
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            Result.retry()
        }
    }
}

object LowStockAlertSchedule {
    const val USER_ID_KEY = "farmfeed_user_id"
    private const val PERIODIC_WORK = "farmfeed_daily_low_stock_alerts"
    private const val FIRST_CHECK_WORK = "farmfeed_low_stock_first_check"

    fun enable(context: Context, userId: String) {
        val data = Data.Builder().putString(USER_ID_KEY, userId).build()
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val firstCheck = OneTimeWorkRequestBuilder<LowStockAlertWorker>()
            .setInputData(data)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            FIRST_CHECK_WORK,
            ExistingWorkPolicy.KEEP,
            firstCheck
        )
        val dailyCheck = PeriodicWorkRequestBuilder<LowStockAlertWorker>(1, TimeUnit.DAYS)
            .setInputData(data)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            dailyCheck
        )
    }

    fun disable(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(FIRST_CHECK_WORK)
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_WORK)
    }
}

object LowStockAlertState {
    fun clear(context: Context) {
        context.getSharedPreferences("farmfeed_low_stock_alert_state", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }
}

private class LowStockNotificationPublisher(private val context: Context) {
    fun publishNewCrossings(ingredients: List<Ingredient>, forecasts: List<FeedStockForecast>, thresholdDays: Int) {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Pantry stock alerts", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Alerts when a feed's remaining stock falls below your chosen days threshold."
                }
            )
        }

        val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        val today = LocalDate.now().toString()
        val forecastById = forecasts.associateBy { it.ingredientId }
        ingredients.forEach { ingredient ->
            val forecast = forecastById[ingredient.id] ?: return@forEach
            val wasLow = preferences.getBoolean(lowKey(ingredient.id), false)
            val isLow = forecast.isRunningLow
            if (isLow && !wasLow && preferences.getString(notifiedDateKey(ingredient.id), null) != today) {
                notify(ingredient, forecast.daysRemaining ?: 0.0, thresholdDays)
                preferences.edit().putString(notifiedDateKey(ingredient.id), today).apply()
            }
            preferences.edit().putBoolean(lowKey(ingredient.id), isLow).apply()
        }
    }

    private fun notify(ingredient: Ingredient, daysRemaining: Double, thresholdDays: Int) {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val pendingIntent = launchIntent?.let {
            PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("${ingredient.name} is running low")
            .setContentText("About ${"%.1f".format(daysRemaining)} days left · your warning is $thresholdDays days.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("About ${"%.1f".format(daysRemaining)} days of ${ingredient.unit.shortLabel} stock remain at the current saved feeding rate."))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .apply { if (pendingIntent != null) setContentIntent(pendingIntent) }
            .build()
        NotificationManagerCompat.from(context).notify(ingredient.id.hashCode(), notification)
    }

    private fun lowKey(id: String) = "low_status_$id"
    private fun notifiedDateKey(id: String) = "notified_date_$id"

    private companion object {
        const val CHANNEL_ID = "farmfeed_low_stock"
        const val PREFERENCES_NAME = "farmfeed_low_stock_alert_state"
    }
}
