package dev.nothingweather

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.content.Context
import android.widget.*
import java.net.URLEncoder
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private var searchVersion = 0
    private lateinit var results: LinearLayout
    private lateinit var status: TextView
    private lateinit var preview: ImageView
    private lateinit var forecast: TextView
    private lateinit var cityLabel: TextView
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private val updatePreview = object : Runnable {
        override fun run() {
            if (!isDestroyed && ::preview.isInitialized) {
                preview.setImageBitmap(WeatherArt.render(this@MainActivity, true))
                forecast.text = WeatherArt.forecast(this@MainActivity)
                preview.postDelayed(this, 5000)
            }
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        setResult(RESULT_CANCELED)
        val scroll = ScrollView(this).apply { setBackgroundColor(Color.rgb(8, 8, 8)); isFillViewport = true }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(24), dp(22), dp(24))
        }
        scroll.addView(box)
        scroll.setOnApplyWindowInsetsListener { _, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
            box.setPadding(dp(22) + bars.left, dp(24) + bars.top, dp(22) + bars.right, dp(24) + bars.bottom)
            insets
        }
        setContentView(scroll)
        scroll.requestApplyInsets()
        fun label(text: String, size: Float, color: Int = Color.WHITE) = TextView(this).apply {
            this.text = text; textSize = size; setTextColor(color)
            typeface = Typeface.create("monospace", Typeface.NORMAL)
            setPadding(0, dp(10), 0, dp(10)); box.addView(this)
        }
        label("NOTHING\nWEATHER / 01", 28f)
        label("НЕОФИЦИАЛЬНЫЙ КОНЦЕПТ · DOT MATRIX", 10f, Color.GRAY)
        preview = ImageView(this).apply {
            adjustViewBounds = true
            contentDescription = "Предпросмотр погодного виджета"
            setImageBitmap(WeatherArt.render(this@MainActivity, true))
        }
        box.addView(preview, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12); bottomMargin = dp(12) })
        cityLabel = label("ГОРОД / ${prefs(this).getString("city", "Москва")}", 16f)
        val query = EditText(this).apply {
            hint = "Введите город, например Казань"
            setTextColor(Color.WHITE); setHintTextColor(Color.GRAY); textSize = 16f
            isSingleLine = true
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = GradientDrawable().apply { setColor(Color.rgb(25, 25, 25)); cornerRadius = dp(12).toFloat() }
        }
        box.addView(query)
        val search = button("НАЙТИ ГОРОД")
        box.addView(search)
        status = label("Выберите город в результатах поиска.\nОдин город для всех экземпляров виджета.", 12f, Color.LTGRAY)
        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(results)
        search.setOnClickListener {
            val term = query.text.toString().trim()
            if (term.length < 2 || term.length > 100) {
                status.text = "Введите от 2 до 100 символов"; return@setOnClickListener
            }
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(query.windowToken, 0)
            val version = ++searchVersion
            status.text = "ИЩЕМ…"; results.removeAllViews(); search.isEnabled = false
            executor.execute {
                val found = runCatching {
                    val url = "https://geocoding-api.open-meteo.com/v1/search?name=" +
                        URLEncoder.encode(term, "UTF-8") + "&count=6&language=ru&format=json"
                    val list = getJson(url).optJSONArray("results")
                    (0 until (list?.length() ?: 0)).map { list!!.getJSONObject(it) }
                }
                runOnUiThread {
                    if (isDestroyed || version != searchVersion) return@runOnUiThread
                    search.isEnabled = true
                    found.fold(onSuccess = { cities ->
                        status.text = if (cities.isEmpty()) "Ничего не найдено. Попробуйте другое название." else "ВЫБЕРИТЕ ГОРОД:"
                        cities.forEach { city ->
                            val name = city.getString("name")
                            val region = city.optString("admin1")
                            val country = city.optString("country")
                            results.addView(button(listOf(name, region, country).filter { it.isNotBlank() }.distinct().joinToString(", "), false).apply {
                                setOnClickListener {
                                    val location = "${city.getDouble("latitude")},${city.getDouble("longitude")}"
                                    val changed = location != placeKey(this@MainActivity)
                                    prefs(this@MainActivity).edit().putString("city", name).putString("location", location)
                                        .remove("error").apply()
                                    cityLabel.text = "ГОРОД / $name"
                                    results.removeAllViews(); status.text = "Город сохранён. Загружаем погоду…"
                                    request(this@MainActivity, changed)
                                    preview.setImageBitmap(WeatherArt.render(this@MainActivity, true))
                                }
                            })
                        }
                    }, onFailure = { status.text = "Не удалось выполнить поиск. Проверьте интернет и повторите." })
                }
            }
        }
        box.addView(button("ОБНОВИТЬ ПОГОДУ").apply {
            setOnClickListener { request(this@MainActivity); status.text = "Обновление запрошено. Без сети будет выполнено позже." }
        })
        label("ПРОГНОЗ / 3 ДНЯ", 14f)
        forecast = label(WeatherArt.forecast(this), 12f, Color.LTGRAY)
        box.addView(button(if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) "ДОБАВИТЬ ВИДЖЕТ" else "ДОБАВИТЬ НА РАБОЧИЙ СТОЛ").apply {
            setOnClickListener {
                drawWidgets(this@MainActivity)
                schedule(this@MainActivity)
                request(this@MainActivity)
                val manager = AppWidgetManager.getInstance(this@MainActivity)
                if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)); finish()
                } else if (manager.isRequestPinAppWidgetSupported) {
                    manager.requestPinAppWidget(android.content.ComponentName(this@MainActivity, WeatherWidget::class.java), null, null)
                } else {
                    Toast.makeText(this@MainActivity, "Зажмите рабочий стол → Виджеты → Nothing Weather", Toast.LENGTH_LONG).show()
                }
            }
        })
        label("Автообновление примерно раз в 30 минут. Android может откладывать его для экономии батареи.\nНажатие на фон виджета — настройки; красная кнопка — обновление.", 11f, Color.GRAY)
        box.addView(button("ДАННЫЕ: OPEN-METEO · CC BY 4.0", false).apply {
            setOnClickListener { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://open-meteo.com/"))) } }
        })
        request(this)
    }

    override fun onResume() { super.onResume(); if (::preview.isInitialized) preview.post(updatePreview) }
    override fun onPause() { if (::preview.isInitialized) preview.removeCallbacks(updatePreview); super.onPause() }
    override fun onDestroy() { searchVersion++; executor.shutdownNow(); super.onDestroy() }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun button(text: String, accent: Boolean = true) = Button(this).apply {
        this.text = text; isAllCaps = false; textSize = 12f
        setTextColor(Color.WHITE); minHeight = dp(48)
        typeface = Typeface.create("monospace", Typeface.NORMAL)
        backgroundTintList = android.content.res.ColorStateList.valueOf(if (accent) Color.rgb(180, 40, 35) else Color.rgb(35, 35, 35))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
    }
}
