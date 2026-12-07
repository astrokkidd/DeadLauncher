package com.astrokkidd.deadlauncher.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Weather(
    val tempC: Double,
    val code: Int,
    val windKmh: Double,
    val humidity: Int,
    val maxC: Double,
    val minC: Double,
    val fetchedAt: Long,
    val lat: Double,
    val lon: Double,
)

data class WeatherState(
    val data: Weather? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

data class Place(val name: String, val region: String?, val country: String?, val lat: Double, val lon: Double) {
    val display: String get() = listOfNotNull(name, region, country).distinct().joinToString(", ")
}

/** Weather from Open-Meteo (free, no API key). The last reading is cached so the home screen never starts blank. */
class WeatherRepository(context: Context) {
    private val prefs = context.getSharedPreferences("weather_cache", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private val _state = MutableStateFlow(WeatherState(data = loadCache()))
    val state: StateFlow<WeatherState> = _state.asStateFlow()

    suspend fun refresh(lat: Double, lon: Double, force: Boolean = false) = mutex.withLock {
        val current = _state.value.data
        val fresh = current != null && current.lat == lat && current.lon == lon &&
            System.currentTimeMillis() - current.fetchedAt < STALE_MS
        if (fresh && !force) return@withLock
        _state.update { it.copy(loading = true, error = null) }
        try {
            val w = withContext(Dispatchers.IO) { fetch(lat, lon) }
            saveCache(w)
            _state.value = WeatherState(data = w)
        } catch (e: Exception) {
            // Keep stale data if the coordinates still match; drop it if the location changed.
            _state.update {
                WeatherState(
                    data = it.data?.takeIf { d -> d.lat == lat && d.lon == lon },
                    error = "LINK FAILURE",
                )
            }
        }
    }

    suspend fun search(query: String): List<Place> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val json = JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?name=$q&count=6&language=en&format=json"))
        val results = json.optJSONArray("results") ?: return@withContext emptyList()
        (0 until results.length()).map { i ->
            val r = results.getJSONObject(i)
            Place(
                name = r.getString("name"),
                region = r.optString("admin1").ifBlank { null },
                country = r.optString("country").ifBlank { null },
                lat = r.getDouble("latitude"),
                lon = r.getDouble("longitude"),
            )
        }
    }

    private fun fetch(lat: Double, lon: Double): Weather {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m" +
            "&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1"
        val json = JSONObject(get(url))
        val cur = json.getJSONObject("current")
        val daily = json.getJSONObject("daily")
        return Weather(
            tempC = cur.getDouble("temperature_2m"),
            code = cur.getInt("weather_code"),
            windKmh = cur.getDouble("wind_speed_10m"),
            humidity = cur.optInt("relative_humidity_2m"),
            maxC = daily.getJSONArray("temperature_2m_max").getDouble(0),
            minC = daily.getJSONArray("temperature_2m_min").getDouble(0),
            fetchedAt = System.currentTimeMillis(),
            lat = lat,
            lon = lon,
        )
    }

    private fun get(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun saveCache(w: Weather) = prefs.edit {
        putString(
            "last",
            JSONObject()
                .put("t", w.tempC).put("c", w.code).put("w", w.windKmh).put("h", w.humidity)
                .put("max", w.maxC).put("min", w.minC).put("at", w.fetchedAt)
                .put("lat", w.lat).put("lon", w.lon)
                .toString(),
        )
    }

    private fun loadCache(): Weather? = runCatching {
        val o = JSONObject(prefs.getString("last", null) ?: return null)
        Weather(
            o.getDouble("t"), o.getInt("c"), o.getDouble("w"), o.getInt("h"),
            o.getDouble("max"), o.getDouble("min"), o.getLong("at"), o.getDouble("lat"), o.getDouble("lon"),
        )
    }.getOrNull()

    private companion object {
        const val STALE_MS = 30 * 60_000L
    }
}

/** WMO weather interpretation codes → terminal-friendly text + 3-line ASCII art. */
object WeatherCodes {
    fun describe(code: Int): String = when (code) {
        0 -> "CLEAR"
        1 -> "MAINLY CLEAR"
        2 -> "PARTLY CLOUDY"
        3 -> "OVERCAST"
        45, 48 -> "FOG"
        51, 53, 55 -> "DRIZZLE"
        56, 57 -> "FREEZING DRIZZLE"
        61, 63, 65 -> "RAIN"
        66, 67 -> "FREEZING RAIN"
        71, 73, 75, 77 -> "SNOW"
        80, 81, 82 -> "SHOWERS"
        85, 86 -> "SNOW SHOWERS"
        95 -> "THUNDERSTORM"
        96, 99 -> "STORM + HAIL"
        else -> "UNKNOWN"
    }

    fun art(code: Int): List<String> = when (code) {
        0, 1 -> listOf("  \\ | /  ", " -- O -- ", "  / | \\  ")
        2 -> listOf(" \\ .--.  ", "-( (    ).", " (___.__)")
        3 -> listOf("   .--.  ", " .(    ). ", "(___.__)_)")
        45, 48 -> listOf(" _ - _ - ", "  _ - _ -", " _ - _ - ")
        71, 73, 75, 77, 85, 86 -> listOf("  .(  ). ", " (___.__)", "  * * * *")
        95, 96, 99 -> listOf("  .(  ). ", " (___.__)", "   /_ /_ ")
        in 51..67, in 80..82 -> listOf("  .(  ). ", " (___.__)", "  ' ' ' '")
        else -> listOf("  .---.  ", "  | ? |  ", "  '---'  ")
    }
}
