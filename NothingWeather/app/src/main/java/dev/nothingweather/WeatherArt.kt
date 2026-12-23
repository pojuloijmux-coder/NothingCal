package dev.nothingweather

import android.content.Context
import android.graphics.*
import android.text.TextPaint
import android.text.TextUtils
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.*
import kotlin.math.*

/** Original dot-matrix artwork; no Nothing fonts or brand assets. */
internal object WeatherArt {
    private val glyphs = "0123456789-°".mapIndexed { index, ch ->
        ch to listOf(
            "14,17,19,21,25,17,14", "4,12,4,4,4,4,14", "14,17,1,2,4,8,31", "30,1,1,14,1,1,30",
            "2,6,10,18,31,2,2", "31,16,16,30,1,1,30", "14,16,16,30,17,17,14", "31,1,2,4,8,8,8",
            "14,17,17,14,17,17,14", "14,17,17,15,1,1,14", "0,0,0,31,0,0,0", "6,9,9,6,0,0,0"
        )[index].split(',').map { it.toInt() }
    }.toMap()
    private val white = Color.rgb(242, 240, 235)
    private val muted = Color.rgb(153, 153, 153)
    private val red = Color.rgb(230, 66, 56)

    fun render(context: Context, wide: Boolean, tall: Boolean = false): Bitmap {
        val width = if (wide) 360f else 180f
        val height = if (tall) 240f else 180f
        val bitmap = Bitmap.createBitmap((width * 1.5f).toInt(), (height * 1.5f).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(1.5f, 1.5f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.rgb(16, 16, 16)
        canvas.drawRoundRect(0f, 0f, width, height, 24f, 24f, p)
        p.color = Color.rgb(37, 37, 37)
        for (x in 0..(width.toInt() / 12)) for (y in 0..(height.toInt() / 12))
            canvas.drawCircle(x * 12f, y * 12f, .55f, p)
        val prefs = prefs(context)
        val json = weather(context)
        val now = json?.optJSONObject("current")
        text(canvas, prefs.getString("city", "Москва")!!.uppercase(Locale.getDefault()), 15f, 29f,
            if (wide) 12f else 11f, white, width - 77)
        p.color = red
        canvas.drawCircle(18f, 43f, 2.5f, p)
        text(canvas, "WEATHER / 01", 26f, 46f, 7.8f, muted, width - 50)
        val temperature = now?.optDouble("temperature_2m")?.takeIf { it.isFinite() }?.roundToInt()
        val degreeText = temperature?.let { "$it°" } ?: "--°"
        val cell = if (wide) 8f else min(6f, 150f / (degreeText.length * 6 - 1))
        dots(canvas, degreeText, 14f, if (wide) 60f else 58f, cell)
        val code = now?.optInt("weather_code", -1) ?: -1
        if (wide) {
            icon(canvas, code, now?.optInt("is_day", 1) != 0, 262f, 52f, 66f)
            text(canvas, condition(code), 16f, 132f, 11f, white, 325f)
            if (now != null) {
                val feels = now.optDouble("apparent_temperature").roundToInt()
                val wind = String.format(Locale.getDefault(), "%.1f", now.optDouble("wind_speed_10m"))
                text(canvas, "ОЩУЩАЕТСЯ $feels°  /  ВЕТЕР $wind М/С", 16f, 148f, 8.5f, muted, 328f)
            }
        } else {
            icon(canvas, code, now?.optInt("is_day", 1) != 0, 129f, 106f, 33f)
            text(canvas, if (now == null) "ОЖИДАЕМ ДАННЫЕ" else condition(code), 15f, 122f, 8.5f, white, 110f)
            text(canvas, now?.let { "ОЩУЩАЕТСЯ ${it.optDouble("apparent_temperature").roundToInt()}°" }
                ?: "НАЖМИТЕ ↻", 15f, 137f, 8f, muted, 110f)
        }
        val updated = prefs.getLong("updated", 0L)
        val stale = updated > 0 && System.currentTimeMillis() - updated > 90 * 60_000L
        val time = if (updated == 0L) "--:--" else SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(updated))
        val error = prefs.getString("error", null)
        val status = when {
            error != null -> "ОФЛАЙН · $time"
            now == null -> "ЗАГРУЗКА…"
            stale -> "СТАРЫЕ ДАННЫЕ · $time"
            else -> "ОБНОВЛЕНО $time"
        }
        if (wide && now != null) {
            if (tall) {
                val daily = json?.optJSONObject("daily")
                for (i in 0..2) {
                    val x = 16f + i * 112f
                    val label = if (i == 0) "СЕГОДНЯ" else if (i == 1) "ЗАВТРА" else "ПОСЛЕЗАВТРА"
                    text(canvas, label, x, 174f, 8f, muted, 105f)
                    val low = daily?.optJSONArray("temperature_2m_min")?.optDouble(i)?.takeIf { it.isFinite() }?.roundToInt()
                    val high = daily?.optJSONArray("temperature_2m_max")?.optDouble(i)?.takeIf { it.isFinite() }?.roundToInt()
                    val codeDay = daily?.optJSONArray("weather_code")?.optInt(i, -1) ?: -1
                    text(canvas, if (low == null || high == null) "--" else "$low…$high°", x, 198f, 12f, white, 72f)
                    icon(canvas, codeDay, true, x + 78f, 179f, 24f)
                }
            }
            val footerY = if (tall) 228f else 168f
            text(canvas, status, 16f, footerY, 8f, if (stale || error != null) red else muted, 166f)
            text(canvas, "OPEN-METEO / CC BY 4.0", 190f, footerY, 7f, muted, 157f)
        } else {
            text(canvas, status, 15f, 157f, 7f, if (stale || error != null) red else muted, width - 30)
            text(canvas, "OPEN-METEO · CC BY 4.0", 15f, 171f, 6.8f, muted, width - 30)
        }
        return bitmap
    }

    fun forecast(context: Context): String {
        val daily = weather(context)?.optJSONObject("daily") ?: return "Прогноз появится после загрузки погоды"
        return runCatching {
            (0..2).joinToString("\n") { i ->
                val day = LocalDate.parse(daily.getJSONArray("time").getString(i))
                val name = if (i == 0) "СЕГОДНЯ" else day.format(DateTimeFormatter.ofPattern("EEE dd.MM", Locale("ru"))).uppercase()
                "$name   ${daily.getJSONArray("temperature_2m_min").getDouble(i).roundToInt()}…" +
                    "${daily.getJSONArray("temperature_2m_max").getDouble(i).roundToInt()}°   " +
                    condition(daily.getJSONArray("weather_code").getInt(i))
            }
        }.getOrDefault("Прогноз временно недоступен")
    }

    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, max: Float) {
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color; textSize = size; typeface = Typeface.create("monospace", Typeface.NORMAL)
        }
        c.drawText(TextUtils.ellipsize(s, p, max, TextUtils.TruncateAt.END).toString(), x, y, p)
    }

    private fun dots(c: Canvas, s: String, left: Float, top: Float, cell: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = white }
        s.forEachIndexed { i, ch ->
            glyphs[ch]?.forEachIndexed { y, row ->
                for (x in 0..4) if (row and (16 shr x) != 0)
                    c.drawCircle(left + (i * 6 + x + .5f) * cell, top + (y + .5f) * cell, cell * .34f, p)
            }
        }
    }

    private fun icon(c: Canvas, code: Int, day: Boolean, left: Float, top: Float, size: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = white }
        val cloud = code in 2..3 || code in 51..99
        for (y in 0..12) for (x in 0..12) {
            val dx = x - 6f; val dy = y - 6f
            val r = sqrt(dx * dx + dy * dy)
            val sun = (r >= 2.6f && r <= 3.7f) || ((abs(dx) < .6f || abs(dy) < .6f || abs(abs(dx) - abs(dy)) < .5f) && r >= 5f && r <= 6.6f)
            val moon = r < 4.3f && hypot(dx - 2.3f, dy + 2f) > 4.2f
            val cloudDot = (x in 1..11 && y in 5..7) || ((x - 5f).pow(2) + (y - 4f).pow(2) < 9) ||
                ((x - 9f).pow(2) + (y - 5f).pow(2) < 6)
            val active = when {
                code < 0 -> (x == 6 && y in 2..7) || (x == 6 && y == 10)
                code == 0 || code == 1 -> if (day) sun else moon
                code == 45 || code == 48 -> y in listOf(3, 6, 9) && x in 1..11
                cloud -> cloudDot || when (code) {
                    in 95..99 -> (y in 8..9 && x in 6..7) || (y == 10 && x in 4..7) || (y == 11 && x == 5)
                    in 71..77, 85, 86 -> y in listOf(9, 11) && x in listOf(3, 6, 9)
                    in 51..67, in 80..82 -> y in 9..11 && (x + y) % 4 == 0 && x in 2..10
                    else -> false
                }
                else -> cloudDot
            }
            if (active) c.drawCircle(left + (x + .5f) * size / 13, top + (y + .5f) * size / 13, size / 13 * .34f, p)
        }
    }
}
