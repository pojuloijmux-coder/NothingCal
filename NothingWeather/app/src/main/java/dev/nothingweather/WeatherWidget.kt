package dev.nothingweather

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.SizeF
import android.widget.RemoteViews
import androidx.work.*
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

class WeatherWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, manager: AppWidgetManager, ids: IntArray) {
        drawWidgets(c)
        schedule(c)
        val at = prefs(c).getLong("updated", 0L)
        if (weather(c) == null || System.currentTimeMillis() - at > 20 * 60_000L) request(c)
    }
    override fun onReceive(c: Context, intent: Intent) {
        super.onReceive(c, intent)
        if (intent.action == "dev.nothingweather.REFRESH") {
            val last = prefs(c).getLong("manual", 0L)
            if (System.currentTimeMillis() - last > 10_000) {
                prefs(c).edit().putLong("manual", System.currentTimeMillis()).apply()
                request(c)
            }
        }
    }
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, b: Bundle) { drawWidgets(c) }
    override fun onDisabled(c: Context) {
        WorkManager.getInstance(c).cancelUniqueWork("weather-periodic")
        WorkManager.getInstance(c).cancelUniqueWork("weather-refresh")
    }
}

internal fun schedule(c: Context) {
    val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    val work = PeriodicWorkRequestBuilder<WeatherWorker>(30, TimeUnit.MINUTES)
        .setConstraints(network).setInitialDelay(30, TimeUnit.MINUTES).build()
    WorkManager.getInstance(c).enqueueUniquePeriodicWork("weather-periodic", ExistingPeriodicWorkPolicy.KEEP, work)
}

internal fun request(c: Context, changed: Boolean = false) {
    prefs(c).edit().putLong("requested", System.currentTimeMillis()).apply()
    drawWidgets(c)
    val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    val task = OneTimeWorkRequestBuilder<WeatherWorker>().setConstraints(network)
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
    WorkManager.getInstance(c).enqueueUniqueWork("weather-refresh",
        if (changed) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, task)
}

class WeatherWorker(c: Context, parameters: WorkerParameters) : Worker(c, parameters) {
    override fun doWork(): Result {
        val c = applicationContext
        val location = placeKey(c)
        return try {
            val parts = location.split(',')
            val json = getJson("https://api.open-meteo.com/v1/forecast?latitude=${parts[0]}&longitude=${parts[1]}" +
                "&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m,is_day" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min&forecast_days=3&wind_speed_unit=ms&timezone=auto")
            json.getJSONObject("current").getDouble("temperature_2m")
            json.getJSONObject("current").getDouble("apparent_temperature")
            json.getJSONObject("daily").getJSONArray("time").getString(0)
            if (placeKey(c) == location && !isStopped) {
                prefs(c).edit().putString("data", json.toString()).putString("data_location", location)
                    .putLong("updated", System.currentTimeMillis()).remove("error").apply()
                drawWidgets(c)
            }
            Result.success()
        } catch (e: Exception) {
            if (placeKey(c) == location && !isStopped) {
                prefs(c).edit().putString("error", "НЕТ СВЯЗИ · ПОВТОРИМ ПОЗЖЕ").apply()
                drawWidgets(c)
            }
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }
}

internal fun drawWidgets(c: Context) {
    val manager = AppWidgetManager.getInstance(c)
    val ids = manager.getAppWidgetIds(ComponentName(c, WeatherWidget::class.java))
    if (ids.isEmpty()) return
    fun views(wide: Boolean, tall: Boolean = false): RemoteViews {
        val v = RemoteViews(c.packageName, R.layout.weather_widget)
        v.setImageViewBitmap(R.id.weather_image, WeatherArt.render(c, wide, tall))
        val current = weather(c)?.optJSONObject("current")
        val description = current?.let {
            "${prefs(c).getString("city", "Москва")}, ${it.optDouble("temperature_2m").roundToInt()} градусов, " +
                condition(it.optInt("weather_code")) + ", ощущения ${it.optDouble("apparent_temperature").roundToInt()} градусов. Нажмите для настроек."
        } ?: "Погода ещё не загружена. Нажмите для выбора города."
        v.setContentDescription(R.id.weather_image, description)
        val settings = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val refresh = PendingIntent.getBroadcast(c, 1, Intent(c, WeatherWidget::class.java)
            .setAction("dev.nothingweather.REFRESH"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        v.setOnClickPendingIntent(R.id.widget_root, settings)
        v.setOnClickPendingIntent(R.id.refresh_button, refresh)
        return v
    }
    manager.updateAppWidget(ids, RemoteViews(mapOf(
        SizeF(140f, 140f) to views(false), SizeF(280f, 140f) to views(true), SizeF(280f, 210f) to views(true, true))))
}
