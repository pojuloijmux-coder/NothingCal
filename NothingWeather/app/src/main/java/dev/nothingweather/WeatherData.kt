package dev.nothingweather

import android.content.Context
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

internal fun prefs(c: Context) = c.getSharedPreferences("weather_v1", Context.MODE_PRIVATE)
internal fun placeKey(c: Context) = prefs(c).getString("location", "55.7558,37.6173")!!
internal fun weather(c: Context): JSONObject? = runCatching {
    val p = prefs(c)
    if (p.getString("data_location", "") != placeKey(c)) null
    else JSONObject(p.getString("data", "")!!)
}.getOrNull()

internal fun getJson(address: String): JSONObject {
    val connection = URL(address).openConnection() as HttpURLConnection
    return try {
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        connection.setRequestProperty("Accept", "application/json")
        if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
        val text = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        JSONObject(text)
    } finally { connection.disconnect() }
}

internal fun condition(code: Int): String = when (code) {
    0 -> "ЯСНО"
    1 -> "ПОЧТИ ЯСНО"
    2 -> "ПЕРЕМЕННАЯ ОБЛАЧНОСТЬ"
    3 -> "ПАСМУРНО"
    45, 48 -> "ТУМАН"
    51, 53, 55 -> "МОРОСЬ"
    56, 57 -> "ЛЕДЯНАЯ МОРОСЬ"
    61, 63, 65 -> "ДОЖДЬ"
    66, 67 -> "ЛЕДЯНОЙ ДОЖДЬ"
    71, 73, 75 -> "СНЕГ"
    77 -> "СНЕЖНАЯ КРУПА"
    80, 81, 82 -> "ЛИВЕНЬ"
    85, 86 -> "СНЕГОПАД"
    95 -> "ГРОЗА"
    96, 99 -> "ГРОЗА С ГРАДОМ"
    else -> "НЕТ ОПИСАНИЯ"
}
