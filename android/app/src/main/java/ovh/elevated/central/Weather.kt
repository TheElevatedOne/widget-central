package ovh.elevated.central

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/** Parsed `current` block of the Open-Meteo response (the preset's `wJSON` global). */
data class WeatherNow(
    val temperature: Double,
    val apparent: Double,
    val humidity: String,
    val isDay: Boolean,
    val precipitation: String,
    val code: Int,
    val cloudCover: String,
    val windSpeed: String,
    val windDirection: Double,
    val windDirectionText: String,
    val gusts: String,
) {
    val tempText get() = "${temperature.roundToInt()}°C"
    val apparentText get() = "(${apparent.roundToInt()}°C)"

    companion object {
        /** Values are printed exactly as the API returns them, like Kustom's `tc(json, ...)`. */
        fun parse(json: String): WeatherNow? = runCatching {
            val o = JSONObject(json)
            WeatherNow(
                temperature = o.getDouble("temperature_2m"),
                apparent = o.getDouble("apparent_temperature"),
                humidity = o.getString("relative_humidity_2m"),
                isDay = o.getInt("is_day") == 1,
                precipitation = o.getString("precipitation"),
                code = o.getInt("weather_code"),
                cloudCover = o.getString("cloud_cover"),
                windSpeed = o.getString("wind_speed_10m"),
                windDirection = o.getDouble("wind_direction_10m"),
                windDirectionText = o.getString("wind_direction_10m"),
                gusts = o.getString("wind_gusts_10m"),
            )
        }.getOrNull()
    }
}

object WeatherStore {
    private const val KEY_JSON = "weather_json"
    private const val KEY_LOC_NAME = "weather_loc_name"
    private const val KEY_UPDATED = "weather_updated"

    fun json(context: Context): String? = Prefs(context).sp.getString(KEY_JSON, null)
    fun current(context: Context): WeatherNow? = json(context)?.let(WeatherNow::parse)
    fun locationName(context: Context): String = Prefs(context).sp.getString(KEY_LOC_NAME, "").orEmpty()
    fun lastUpdated(context: Context): Long = Prefs(context).sp.getLong(KEY_UPDATED, 0)

    fun save(context: Context, json: String, locName: String) {
        Prefs(context).sp.edit()
            .putString(KEY_JSON, json)
            .putString(KEY_LOC_NAME, locName)
            .putLong(KEY_UPDATED, System.currentTimeMillis())
            .apply()
    }
}

object WeatherRepository {
    private const val TAG = "Weather"

    /** Same query as the preset's `wJSON` flow. */
    fun url(lat: Double, lon: Double): String =
        "https://api.open-meteo.com/v1/forecast?latitude=" + fmt(lat) + "&longitude=" + fmt(lon) +
            "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,precipitation," +
            "weather_code,cloud_cover,wind_speed_10m,wind_direction_10m,wind_gusts_10m" +
            "&timezone=auto&forecast_days=1"

    private fun fmt(v: Double) = String.format(Locale.US, "%.4f", v)

    enum class Result { OK, NO_LOCATION, NETWORK_ERROR }

    /** Fetches and stores the current weather. */
    suspend fun refresh(context: Context): Result = withContext(Dispatchers.IO) {
        val prefs = Prefs(context)
        var lat = prefs.manualLat
        var lon = prefs.manualLon
        var name = prefs.manualName
        if (prefs.useDeviceLocation) {
            val loc = deviceLocation(context)
            if (loc != null) {
                lat = loc.latitude
                lon = loc.longitude
                // A manual name would label the wrong place here; fall back to coordinates instead.
                name = placeName(context, loc).orEmpty()
            }
        }
        if (lat == null || lon == null) {
            Log.w(TAG, "No location available (grant location or set it manually)")
            return@withContext Result.NO_LOCATION
        }
        if (name.isEmpty()) name = String.format(Locale.US, "%.2f, %.2f", lat, lon)
        try {
            val conn = URL(url(lat, lon)).openConnection() as HttpURLConnection
            conn.connectTimeout = 15_000
            conn.readTimeout = 15_000
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                Log.w(TAG, "Open-Meteo HTTP ${conn.responseCode}")
                return@withContext Result.NETWORK_ERROR
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val current = JSONObject(body).getJSONObject("current").toString()
            WeatherStore.save(context, current, name)
            Result.OK
        } catch (e: Exception) {
            Log.w(TAG, "Weather request failed", e)
            Result.NETWORK_ERROR
        }
    }

    private fun hasLocationPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private suspend fun deviceLocation(context: Context): Location? {
        if (!hasLocationPermission(context)) return null
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        val providers = lm.getProviders(true)
        // Fused/network first (fast, no GPS). If they give nothing (e.g. location accuracy off,
        // no Google location services, or an emulator geo fix), try GPS and the rest in turn.
        val order = listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
        val candidates = order.filter { it in providers } +
            providers.filter { it !in order && it != LocationManager.PASSIVE_PROVIDER }
        var current: Location? = null
        for (provider in candidates) {
            current = withTimeoutOrNull(15_000) {
                suspendCancellableCoroutine { cont ->
                    val signal = CancellationSignal()
                    cont.invokeOnCancellation { signal.cancel() }
                    runCatching {
                        lm.getCurrentLocation(provider, signal, context.mainExecutor) { cont.resume(it) }
                    }.onFailure { cont.resume(null) }
                }
            }
            if (current != null) break
        }
        return current ?: providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
    }

    /** `$li(loc)$, $tc(up,li(ccode))$` */
    @Suppress("DEPRECATION")
    private fun placeName(context: Context, loc: Location): String? = runCatching {
        if (!Geocoder.isPresent()) return null
        val a = Geocoder(context, Locale.getDefault()).getFromLocation(loc.latitude, loc.longitude, 1)
            ?.firstOrNull() ?: return null
        val city = a.locality ?: a.subAdminArea ?: a.adminArea ?: return null
        listOfNotNull(city, a.countryCode?.uppercase()).joinToString(", ")
    }.getOrNull()
}

class WeatherWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val result = WeatherRepository.refresh(applicationContext)
        Widgets.updateAll(applicationContext)
        // Retrying cannot help without a location; network errors get two retries.
        return if (result == WeatherRepository.Result.NETWORK_ERROR && runAttemptCount < 2) Result.retry()
        else Result.success()
    }

    companion object {
        private const val PERIODIC = "weather_periodic"
        private const val NOW = "weather_now"

        private val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        // The preset refreshed on a "every 15 minutes" cron; 15 min is also WorkManager's minimum.
        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<WeatherWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun refreshNow(context: Context) {
            val req = OneTimeWorkRequestBuilder<WeatherWorker>().setConstraints(constraints).build()
            WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, req)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
        }
    }
}
