package dev.nothingweather

import android.content.Context
import android.graphics.*
import android.text.TextPaint
import android.text.TextUtils
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.Date
import kotlin.math.*

/** Original artwork. All geometry and type are rendered at double resolution. */
internal object WeatherArt {
    private val ink = Color.rgb(244, 243, 238)
    private val muted = Color.rgb(169, 170, 174)
    private val red = Color.rgb(238, 68, 57)
    private val font = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val glyphs: Map<Char, List<Int>> = "0123456789-°".mapIndexed { i, ch ->
        ch to listOf("14,17,19,21,25,17,14", "4,12,4,4,4,4,14", "14,17,1,2,4,8,31",
            "30,1,1,14,1,1,30", "2,6,10,18,31,2,2", "31,16,16,30,1,1,30",
            "14,16,16,30,17,17,14", "31,1,2,4,8,8,8", "14,17,17,14,17,17,14",
            "14,17,17,15,1,1,14", "0,0,0,31,0,0,0", "6,9,9,6,0,0,0")[i].split(',').map { it.toInt() }
    }.toMap()

    fun render(context: Context, wide: Boolean, tall: Boolean = false): Bitmap {
        val w = if (wide) 360f else 180f
        val h = if (tall) 240f else 180f
        val out = Bitmap.createBitmap((w * 2).toInt(), (h * 2).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.scale(2f, 2f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, w, h, Color.rgb(26, 27, 29), Color.rgb(10, 11, 12), Shader.TileMode.CLAMP)
        c.drawRoundRect(1f, 1f, w - 1, h - 1, 24f, 24f, p)
        p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = .7f; p.color = Color.rgb(62, 63, 66)
        c.drawRoundRect(1f, 1f, w - 1, h - 1, 24f, 24f, p)
        p.style = Paint.Style.FILL
        val pref = prefs(context)
        val json = weather(context)
        val now = json?.optJSONObject("current")
        val code = now?.optInt("weather_code", -1) ?: -1
        val day = (now?.optInt("is_day", 1) ?: 1) != 0
        p.color = red
        c.drawCircle(18f, 25f, 3f, p)
        text(c, pref.getString("city", "Москва").orEmpty(), 28f, 30f, 14f, ink, w - 92)
        val temp = now?.optDouble("temperature_2m")?.takeIf { it.isFinite() }?.roundToInt()
        val value = temp?.let { "$it°" } ?: "--°"
        val cell = min(if (wide) 8.4f else 6.1f, (if (wide) 202f else 147f) / (value.length * 6 - 1))
        dots(c, value, 16f, if (wide) 50f else 46f, cell)
        if (wide) {
            icon(c, code, day, 257f, 43f, 79f)
            text(c, if (now == null) "Загрузка погоды" else readable(code), 17f, 126f, 16f, ink, 324f)
            text(c, now?.let {
                "Ощущается ${it.optDouble("apparent_temperature").roundToInt()}°   ·   Ветер ${String.format(Locale.getDefault(), "%.1f", it.optDouble("wind_speed_10m"))} м/с"
            } ?: "Подключитесь к интернету", 17f, 147f, 12f, muted, 326f)
        } else {
            icon(c, code, day, 122f, 103f, 42f)
            text(c, if (now == null) "Загрузка…" else readable(code), 16f, 115f, 12f, ink, 103f)
            text(c, now?.let { "Ощущается ${it.optDouble("apparent_temperature").roundToInt()}°" }
                ?: "Ждём данные", 16f, 134f, 10.5f, muted, 106f)
        }
        if (tall && wide) {
            rule(c, 17f, 158f, 343f)
            val daily = json?.optJSONObject("daily")
            for (i in 0..2) {
                val x = 17f + i * 110f
                text(c, listOf("Сегодня", "Завтра", "Послезавтра")[i], x, 176f, 10f, muted, 103f)
                val low = daily?.optJSONArray("temperature_2m_min")?.optDouble(i)?.takeIf { it.isFinite() }?.roundToInt()
                val high = daily?.optJSONArray("temperature_2m_max")?.optDouble(i)?.takeIf { it.isFinite() }?.roundToInt()
                text(c, if (low == null || high == null) "—" else "$high° / $low°", x, 199f, 13f, ink, 78f)
                icon(c, daily?.optJSONArray("weather_code")?.optInt(i, -1) ?: -1, true, x + 78f, 180f, 25f)
            }
        }
        val at = pref.getLong("updated", 0L)
        val stale = at > 0 && System.currentTimeMillis() - at > 90 * 60_000L
        val failed = pref.getString("error", null) != null
        val time = if (at == 0L) "" else SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(at))
        val status = when {
            failed -> "Офлайн · $time"
            now == null -> "Ожидаем обновления"
            stale -> "Устарело · $time"
            else -> "Обновлено $time"
        }
        val footer = h - 13f
        if (wide) {
            if (!tall) rule(c, 17f, 155f, w - 17)
            text(c, status, 17f, footer, 10f, if (failed || stale) red else muted, 166f)
            text(c, "Open-Meteo · CC BY 4.0", 204f, footer, 9f, muted, 142f)
        } else {
            rule(c, 16f, 145f, 164f)
            text(c, status, 16f, 158f, 9f, if (failed || stale) red else muted, 148f)
            text(c, "Open-Meteo · CC BY 4.0", 16f, 172f, 8f, muted, 148f)
        }
        return out
    }

    private fun readable(code: Int) = condition(code).lowercase(Locale("ru")).replaceFirstChar { it.titlecase(Locale("ru")) }

    fun forecast(context: Context): String {
        val daily = weather(context)?.optJSONObject("daily") ?: return "Прогноз появится после загрузки погоды"
        return runCatching {
            (0..2).joinToString("\n\n") { i ->
                val date = LocalDate.parse(daily.getJSONArray("time").getString(i))
                val name = if (i == 0) "Сегодня" else date.format(DateTimeFormatter.ofPattern("EEE, dd.MM", Locale("ru")))
                "$name   ${daily.getJSONArray("temperature_2m_max").getDouble(i).roundToInt()}° / ${daily.getJSONArray("temperature_2m_min").getDouble(i).roundToInt()}°\n" +
                    readable(daily.getJSONArray("weather_code").getInt(i))
            }
        }.getOrDefault("Прогноз временно недоступен")
    }

    private fun rule(c: Canvas, x: Float, y: Float, right: Float) {
        c.drawLine(x, y, right, y, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(55, 56, 59); strokeWidth = .6f })
    }

    private fun text(c: Canvas, value: String, x: Float, y: Float, size: Float, color: Int, width: Float) {
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            this.color = color; textSize = size; typeface = font
        }
        c.drawText(TextUtils.ellipsize(value, p, width, TextUtils.TruncateAt.END).toString(), x, y, p)
    }

    private fun dots(c: Canvas, value: String, left: Float, top: Float, cell: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink }
        value.forEachIndexed { i, ch ->
            glyphs[ch]?.forEachIndexed { y, row ->
                for (x in 0..4) if ((row and (16 shr x)) != 0)
                    c.drawCircle(left + (i * 6 + x + .5f) * cell, top + (y + .5f) * cell, cell * .35f, p)
            }
        }
    }

    /** Resolution-independent weather geometry with consistent round strokes. */
    private fun icon(c: Canvas, code: Int, day: Boolean, x: Float, y: Float, size: Float) {
        c.save(); c.translate(x, y); c.scale(size / 64f, size / 64f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink; style = Paint.Style.STROKE; strokeWidth = 2.5f
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        fun sun(cx: Float, cy: Float, r: Float) {
            c.drawCircle(cx, cy, r, p)
            for (i in 0..7) {
                val a = i * Math.PI / 4
                c.drawLine(cx + cos(a).toFloat() * (r + 5), cy + sin(a).toFloat() * (r + 5),
                    cx + cos(a).toFloat() * (r + 9), cy + sin(a).toFloat() * (r + 9), p)
            }
        }
        fun cloud() {
            val path = Path().apply {
                moveTo(16f, 45f)
                cubicTo(3f, 45f, 3f, 28f, 16f, 27f)
                cubicTo(17f, 10f, 40f, 8f, 45f, 27f)
                cubicTo(60f, 25f, 64f, 45f, 49f, 45f)
                close()
            }
            p.style = Paint.Style.FILL; p.color = Color.rgb(24, 25, 27); c.drawPath(path, p)
            p.style = Paint.Style.STROKE; p.color = ink; c.drawPath(path, p)
        }
        when {
            code < 0 -> { c.drawCircle(32f, 30f, 17f, p); c.drawLine(32f, 20f, 32f, 31f, p); c.drawPoint(32f, 39f, p) }
            code <= 1 -> if (day) sun(32f, 31f, 12f) else {
                c.drawPath(Path().apply {
                    moveTo(41f, 12f); cubicTo(12f, 7f, 8f, 49f, 37f, 51f)
                    cubicTo(46f, 51f, 53f, 44f, 54f, 38f)
                    cubicTo(34f, 46f, 24f, 22f, 41f, 12f); close()
                }, p)
                p.color = red; c.drawPoint(51f, 17f, p)
            }
            code == 2 -> { p.color = muted; sun(43f, 18f, 8f); p.color = ink; cloud() }
            code == 45 || code == 48 -> {
                for (i in 0..2) c.drawLine(10f + i * 3, 21f + i * 12, 54f - i * 3, 21f + i * 12, p)
            }
            else -> {
                cloud()
                when (code) {
                    in 95..99 -> {
                        p.color = red
                        c.drawPath(Path().apply { moveTo(35f, 43f); lineTo(26f, 54f); lineTo(35f, 54f); lineTo(30f, 62f) }, p)
                    }
                    in 71..77, 85, 86 -> for (i in 0..2) {
                        val cx = 20f + i * 12
                        c.drawLine(cx, 51f, cx, 59f, p)
                        c.drawLine(cx - 3.5f, 53f, cx + 3.5f, 57f, p)
                        c.drawLine(cx - 3.5f, 57f, cx + 3.5f, 53f, p)
                    }
                    in 51..67, in 80..82 -> {
                        for (i in 0..2) c.drawLine(23f + i * 12, 51f, 19f + i * 12, 59f, p)
                    }
                }
            }
        }
        c.restore()
    }
}
