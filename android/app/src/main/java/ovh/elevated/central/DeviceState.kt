package ovh.elevated.central

import android.app.AlarmManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.os.SystemClock
import android.provider.Settings
import kotlin.math.roundToInt

/** Snapshot of everything the widget shows (the preset's `si()`, `bi()`, `mi()` values). */
data class DeviceState(
    val brightnessRaw: Int,
    val brightnessAuto: Boolean,
    val uptimeSeconds: Long,
    val batteryLevel: Int,
    val charging: Boolean,
    val batterySeconds: Long?,
    val batteryColor: Formulas.BatteryTextColor,
    val mediaVolume: Int,
    val ringVolume: Int,
    val alarmVolume: Int,
    val ringer: Formulas.Ringer,
    val nextAlarm: Long?,
    val media: MediaState,
)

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

    fun read(context: Context): DeviceState {
        val audio = context.getSystemService(AudioManager::class.java)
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
        val voltage = battery?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val current = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
            .takeIf { it != Long.MIN_VALUE } ?: 0L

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
            batteryLevel = level,
            charging = charging,
            batterySeconds = BatteryEstimator.secondsRemaining(context, bm, level, charging),
            batteryColor = Formulas.batteryTextColor(voltage, current, charging),
            mediaVolume = pct(AudioManager.STREAM_MUSIC),
            ringVolume = pct(AudioManager.STREAM_RING),
            alarmVolume = pct(AudioManager.STREAM_ALARM),
            ringer = ringer,
            nextAlarm = alarm,
            media = MediaReader.read(context),
        )
    }
}

/**
 * Time to full comes from Android ([BatteryManager.computeChargeTimeRemaining]).
 * Android has no public time-to-empty API, so it is estimated from the discharge rate
 * observed since the device was last unplugged.
 */
object BatteryEstimator {
    private const val KEY_START_TIME = "batt_start_time"
    private const val KEY_START_LEVEL = "batt_start_level"

    fun secondsRemaining(context: Context, bm: BatteryManager, level: Int, charging: Boolean): Long? {
        val sp = Prefs(context).sp
        if (charging) {
            sp.edit().remove(KEY_START_TIME).remove(KEY_START_LEVEL).apply()
            if (level >= 100) return 0
            val ms = bm.computeChargeTimeRemaining()
            return if (ms >= 0) ms / 1000 else null
        }
        val now = SystemClock.elapsedRealtime()
        val startTime = sp.getLong(KEY_START_TIME, -1)
        val startLevel = sp.getInt(KEY_START_LEVEL, -1)
        if (startTime < 0 || startTime > now || startLevel < level) {
            sp.edit().putLong(KEY_START_TIME, now).putInt(KEY_START_LEVEL, level).apply()
            return null
        }
        val dropped = startLevel - level
        if (dropped < 1) return null
        val secondsPerPercent = (now - startTime) / 1000.0 / dropped
        return (secondsPerPercent * level).toLong()
    }
}

object MediaReader {

    fun controller(context: Context): MediaController? {
        val msm = context.getSystemService(MediaSessionManager::class.java) ?: return null
        val sessions = try {
            msm.getActiveSessions(ComponentName(context, LiveUpdateService::class.java))
        } catch (e: SecurityException) {
            return null // notification access not granted
        }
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

    fun read(context: Context): MediaState {
        val c = controller(context) ?: return MediaState.NONE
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
