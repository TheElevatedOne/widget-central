package red.elevated.widgetcentral

import android.app.ActivityManager
import android.app.AlarmManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
import kotlin.math.abs
import kotlin.math.roundToInt

/** Snapshot of everything the widget shows (the preset's `si()`, `bi()`, `mi()` values and more). */
data class DeviceState(
    val brightnessRaw: Int,
    val brightnessAuto: Boolean,
    val uptimeSeconds: Long,
    val battery: BatteryState,
    val mediaVolume: Int,
    val ringVolume: Int,
    val alarmVolume: Int,
    val ringer: Formulas.Ringer,
    val nextAlarm: Long?,
    val media: MediaState,
    val notifVolume: Int = 0,
    val callVolume: Int = 0,
    val ramUsedPercent: Int = 0,
    val storageFreeBytes: Long = 0,
    val network: String = "Off",
)

/**
 * [milliAmps] is positive while charging and negative while discharging, whatever sign and unit the
 * phone's driver uses. Null when the phone does not report a current.
 */
data class BatteryState(
    val level: Int,
    val charging: Boolean,
    /** Time to full while charging, else time left. Null when unknown. */
    val seconds: Long?,
    val milliAmps: Int? = null,
    val milliVolts: Int = 0,
    val tenthsCelsius: Int = 0,
) {
    val watts: Double? get() = milliAmps?.let { it / 1000.0 * milliVolts / 1000.0 }
}

data class MediaState(
    val state: State,
    val title: String,
    val artist: String,
    val album: String,
    val art: Bitmap?,
    val positionMs: Long,
    val lengthMs: Long,
    val packageName: String?,
) {
    enum class State { PLAYING, PAUSED, STOPPED }

    val stopped get() = state == State.STOPPED

    companion object {
        val NONE = MediaState(State.STOPPED, "", "", "", null, 0, 0, null)
    }
}

object DeviceStateReader {
    fun read(context: Context, cfg: Config): DeviceState {
        val audio = context.getSystemService(AudioManager::class.java)
        val resolver = context.contentResolver
        val brightness = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 0)
        val auto = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) ==
            Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC

        fun pct(stream: Int): Int {
            val max = audio.getStreamMaxVolume(stream)
            return if (max <= 0) 0 else (audio.getStreamVolume(stream) * 100f / max).roundToInt()
        }

        val ringer = when (audio.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> Formulas.Ringer.NORMAL
            AudioManager.RINGER_MODE_VIBRATE -> Formulas.Ringer.VIBRATE
            else -> Formulas.Ringer.SILENT
        }
        val alarm = context.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime

        return DeviceState(
            brightnessRaw = brightness,
            brightnessAuto = auto,
            uptimeSeconds = SystemClock.elapsedRealtime() / 1000,
            battery = BatteryReader.read(context, cfg),
            mediaVolume = pct(AudioManager.STREAM_MUSIC),
            ringVolume = pct(AudioManager.STREAM_RING),
            alarmVolume = pct(AudioManager.STREAM_ALARM),
            ringer = ringer,
            nextAlarm = alarm,
            media = MediaReader.read(context, cfg),
            notifVolume = pct(AudioManager.STREAM_NOTIFICATION),
            callVolume = pct(AudioManager.STREAM_VOICE_CALL),
            ramUsedPercent = ramUsedPercent(context),
            storageFreeBytes = runCatching { StatFs(Environment.getDataDirectory().path).availableBytes }.getOrDefault(0L),
            network = network(context),
        )
    }

    private fun ramUsedPercent(context: Context): Int {
        val info = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(info)
        return if (info.totalMem <= 0) 0 else ((info.totalMem - info.availMem) * 100.0 / info.totalMem).roundToInt()
    }

    private fun network(context: Context): String = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "Off"
        when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WiFi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cell"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Eth"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) -> "BT"
            else -> "On"
        }
    }.getOrDefault("Off")
}

object BatteryReader {
    private const val KEY_RAW_MAX = "batt_raw_max"

    fun read(context: Context, cfg: Config): BatteryState {
        val bm = context.getSystemService(BatteryManager::class.java)
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.let {
            val l = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val s = it.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            if (l >= 0 && s > 0) (l * 100f / s).roundToInt() else null
        } ?: bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val status = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val plugged = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val charging = plugged && status != BatteryManager.BATTERY_STATUS_DISCHARGING
        val raw = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
            .takeIf { it != Long.MIN_VALUE && it != 0L && abs(it) < 100_000_000L }
        val microAmps = raw?.let { microAmps(context, it, cfg.str(S.CURRENT_UNIT)) }
        val counter = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER).takeIf { it > 0 }
        val system = if (charging) bm.computeChargeTimeRemaining().takeIf { it >= 0 }?.div(1000) else null
        return BatteryState(
            level = level,
            charging = charging,
            seconds = BatteryEstimator.secondsRemaining(
                Prefs(context).sp, SystemClock.elapsedRealtime(), level, charging, microAmps, counter, system,
                cfg.str(S.BATTERY_TIME_SOURCE),
            ),
            // The sign differs between phones (many report charging as negative): take the direction from the status.
            milliAmps = microAmps?.let { ((if (charging) it else -it) / 1000).toInt() },
            milliVolts = battery?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0,
            tenthsCelsius = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0,
        )
    }

    /**
     * The magnitude of the current in microamps. Android says CURRENT_NOW is in microamps, but some
     * phones report milliamps. A phone that ever reported more than 30000 cannot mean milliamps
     * (30 A), so the largest value seen decides.
     */
    private fun microAmps(context: Context, raw: Long, unit: String): Long {
        val mag = abs(raw)
        return when (unit) {
            "ua" -> mag
            "ma" -> mag * 1000
            else -> {
                val sp = Prefs(context).sp
                val max = sp.getLong(KEY_RAW_MAX, 0)
                if (mag > max) sp.edit().putLong(KEY_RAW_MAX, mag).apply()
                if (maxOf(max, mag) >= 30_000) mag else mag * 1000
            }
        }
    }
}

/**
 * Time to full and time left. Android only estimates the time to full
 * ([BatteryManager.computeChargeTimeRemaining]), and on some phones with their own fast charging
 * that estimate is far off. So the widget also measures: how fast the level moved since the charger
 * was plugged in or pulled, and, until the level has moved, the charge counter over the current.
 */
object BatteryEstimator {
    private const val KEY_START_TIME = "batt_start_time"
    private const val KEY_START_LEVEL = "batt_start_level"
    private const val KEY_START_CHARGING = "batt_start_charging"
    private const val DAY = 86_400L

    fun secondsRemaining(
        sp: SharedPreferences, nowMs: Long, level: Int, charging: Boolean,
        microAmps: Long?, counterMicroAmpHours: Int?, systemSeconds: Long?, source: String,
    ): Long? {
        if (charging && level >= 100) return 0
        val measured = byRate(sp, nowMs, level, charging) ?: byCounter(level, charging, microAmps, counterMicroAmpHours)
        if (!charging) return measured
        val system = systemSeconds?.takeIf { it in 1..DAY }
        return when (source) {
            "system" -> system
            "measured" -> measured ?: system
            else -> when {
                system == null -> measured
                measured == null -> system
                // More than four times apart: Android's number is the one that is wrong on such phones.
                system > measured * 4 || system < measured / 4 -> measured
                else -> system
            }
        }
    }

    /** From the level change since the current charge or discharge began; needs a change of 2 %. */
    private fun byRate(sp: SharedPreferences, nowMs: Long, level: Int, charging: Boolean): Long? {
        val startTime = sp.getLong(KEY_START_TIME, -1)
        val startLevel = sp.getInt(KEY_START_LEVEL, -1)
        val startCharging = sp.getBoolean(KEY_START_CHARGING, false)
        val wrongWay = if (charging) startLevel > level else startLevel < level
        if (startTime < 0 || startTime > nowMs || startCharging != charging || wrongWay) {
            sp.edit().putLong(KEY_START_TIME, nowMs).putInt(KEY_START_LEVEL, level).putBoolean(KEY_START_CHARGING, charging).apply()
            return null
        }
        val moved = abs(level - startLevel)
        if (moved < 2) return null
        val secondsPerPercent = (nowMs - startTime) / 1000.0 / moved
        return (secondsPerPercent * (if (charging) 100 - level else level)).toLong().takeIf { it in 0..30 * DAY }
    }

    /** From the charge counter and the current. Charging slows down near the end, hence the 15 %. */
    private fun byCounter(level: Int, charging: Boolean, microAmps: Long?, counter: Int?): Long? {
        if (microAmps == null || microAmps < 1000 || counter == null || level !in 1..100) return null
        val hours = if (charging) (counter * 100.0 / level - counter) / microAmps * 1.15 else counter.toDouble() / microAmps
        return (hours * 3600).toLong().takeIf { it in 0..30 * DAY }
    }
}

object MediaReader {

    /** The session to show and control; with preferred players chosen every other app is ignored. */
    fun controller(context: Context, cfg: Config): MediaController? {
        val msm = context.getSystemService(MediaSessionManager::class.java) ?: return null
        val all = try {
            msm.getActiveSessions(ComponentName(context, LiveUpdateService::class.java))
        } catch (e: SecurityException) {
            return null // notification access not granted
        }
        val sessions = if (onlySelected(cfg)) cfg.list(S.MEDIA_APPS).let { apps -> all.filter { it.packageName in apps } } else all
        // Idle system sessions (e.g. Bluetooth audio in STATE_ERROR) carry empty metadata; skip
        // them so the panel shows "No Music Playing" instead of a blank paused track.
        return sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: sessions.firstOrNull { it.playbackState?.state != PlaybackState.STATE_ERROR && hasTitle(it) }
    }

    private fun hasTitle(c: MediaController): Boolean {
        val meta = c.metadata ?: return false
        return !meta.getString(MediaMetadata.METADATA_KEY_TITLE).isNullOrBlank() ||
            !meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE).isNullOrBlank()
    }

    /** Whether preferred players are chosen: then only they are shown and controlled. */
    fun onlySelected(cfg: Config) = cfg.list(S.MEDIA_APPS).isNotEmpty()

    fun read(context: Context, cfg: Config): MediaState {
        val c = controller(context, cfg) ?: return MediaState.NONE
        val meta = c.metadata
        val pb = c.playbackState
        val state = when (pb?.state) {
            PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING,
            PlaybackState.STATE_FAST_FORWARDING, PlaybackState.STATE_REWINDING -> MediaState.State.PLAYING
            PlaybackState.STATE_PAUSED, PlaybackState.STATE_SKIPPING_TO_NEXT,
            PlaybackState.STATE_SKIPPING_TO_PREVIOUS, PlaybackState.STATE_CONNECTING -> MediaState.State.PAUSED
            else -> if (meta != null) MediaState.State.PAUSED else MediaState.State.STOPPED
        }
        if (meta == null && state == MediaState.State.STOPPED) return MediaState.NONE
        return MediaState(
            state = state,
            title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE).orEmpty(),
            artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST).orEmpty(),
            album = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty(),
            art = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON),
            positionMs = position(pb),
            lengthMs = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0) ?: 0,
            packageName = c.packageName,
        )
    }

    fun position(pb: PlaybackState?): Long {
        pb ?: return 0
        if (pb.state != PlaybackState.STATE_PLAYING) return pb.position
        val delta = SystemClock.elapsedRealtime() - pb.lastPositionUpdateTime
        return pb.position + (delta * pb.playbackSpeed).toLong()
    }
}
