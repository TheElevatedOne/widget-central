package red.elevated.widgetcentral

import android.os.Vibrator
import android.os.VibrationEffect
import android.os.VibrationAttributes
import android.os.Bundle
import android.os.Build
import android.media.AudioAttributes
import android.app.ActivityManager
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent

/** Handles the widget buttons (media controls, refresh, hide/show). */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Widget taps may start a foreground service: restart the clock service if it was killed.
        ClockService.ensure(context)
        when (intent.action) {
            ACTION_PLAY_PAUSE, ACTION_NEXT, ACTION_PREVIOUS -> {
                Haptics.tap(context)
                media(context, intent.action!!)
            }
            ACTION_REFRESH -> {
                Haptics.tap(context)
                // The preset's refresh button triggers the wJSON (weather) flow.
                WeatherWorker.refreshNow(context)
                Widgets.updateAll(context, forceFull = true)
                return
            }
            ACTION_TOGGLE_PANELS -> {
                Haptics.tap(context)
                val prefs = Prefs(context)
                prefs.panelsVisible = !prefs.panelsVisible
                Widgets.updateAll(context)
                return
            }
            else -> return
        }
        // Give the player a moment to publish its new state when the live service is not running.
        val pending = goAsync()
        Handler(Looper.getMainLooper()).postDelayed({
            Widgets.updateAll(context)
            pending.finish()
        }, 600)
    }

    private fun media(context: Context, action: String) {
        val cfg = Prefs(context).config()
        val controller = MediaReader.controller(context, cfg)
        if (controller != null) {
            val controls = controller.transportControls
            when (action) {
                ACTION_PLAY_PAUSE ->
                    if (controller.playbackState?.state == PlaybackState.STATE_PLAYING) controls.pause() else controls.play()
                ACTION_NEXT -> controls.skipToNext()
                ACTION_PREVIOUS -> controls.skipToPrevious()
            }
            return
        }
        // No session visible (no notification access or nothing playing): send a media key.
        val code = when (action) {
            ACTION_NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
            ACTION_PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        val t = SystemClock.uptimeMillis()
        val events = listOf(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0), KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0))
        if (MediaReader.onlySelected(cfg)) {
            // Android would give the key to whichever app played last. Only the chosen apps may get it.
            val pkg = cfg.list(S.MEDIA_APPS).firstOrNull() ?: return
            for (e in events) {
                runCatching { context.sendBroadcast(Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(pkg).putExtra(Intent.EXTRA_KEY_EVENT, e)) }
            }
            return
        }
        val audio = context.getSystemService(AudioManager::class.java)
        events.forEach(audio::dispatchMediaKeyEvent)
    }

    companion object {
        const val ACTION_PLAY_PAUSE = "red.elevated.widgetcentral.PLAY_PAUSE"
        const val ACTION_NEXT = "red.elevated.widgetcentral.NEXT"
        const val ACTION_PREVIOUS = "red.elevated.widgetcentral.PREVIOUS"
        const val ACTION_REFRESH = "red.elevated.widgetcentral.REFRESH"
        const val ACTION_TOGGLE_PANELS = "red.elevated.widgetcentral.TOGGLE_PANELS"
    }
}

/** The short vibration that answers a tap on the widget, like the one KWGT gives. */
object Haptics {
    fun tap(context: Context) {
        val level = Prefs(context).value(S.HAPTICS) as String
        if (level == "off") return
        runCatching {
            val vibrator = context.getSystemService(Vibrator::class.java) ?: return
            if (!vibrator.hasVibrator()) return
            val predefined = when (level) {
                "light" -> VibrationEffect.EFFECT_TICK
                "strong" -> VibrationEffect.EFFECT_HEAVY_CLICK
                else -> VibrationEffect.EFFECT_CLICK
            }
            val effect = if (vibrator.areAllEffectsSupported(predefined) == Vibrator.VIBRATION_EFFECT_SUPPORT_YES) {
                VibrationEffect.createPredefined(predefined)
            } else when (level) {
                "light" -> VibrationEffect.createOneShot(12, 90)
                "strong" -> VibrationEffect.createOneShot(35, 255)
                else -> VibrationEffect.createOneShot(20, 170)
            }
            // Android drops "touch" vibrations of apps in the background. A widget tap is handled in
            // the background unless one of the services runs, and "hardware feedback" is allowed there.
            val info = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
            val foreground = info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
            val usage = if (foreground) VibrationAttributes.USAGE_TOUCH else VibrationAttributes.USAGE_HARDWARE_FEEDBACK
            if (Build.VERSION.SDK_INT >= 33) {
                vibrator.vibrate(effect, VibrationAttributes.Builder().setUsage(usage).build())
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build())
            }
        }
    }
}

/**
 * Passes a tap on to the app it opens. It shows nothing and is gone at once; it exists so that such
 * a tap can vibrate (see [Widgets]).
 */
class TapActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Haptics.tap(this)
        val target: Intent? = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(EXTRA_TARGET, Intent::class.java)
        else @Suppress("DEPRECATION") intent.getParcelableExtra(EXTRA_TARGET)
        if (target != null) runCatching { startActivity(target) }
        finish()
    }

    companion object {
        const val EXTRA_TARGET = "target"
    }
}

/** System broadcasts that may still be declared in the manifest (alarm, time, locale, boot). */
class SystemEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            if (Widgets.hasAny(context)) WeatherWorker.schedule(context)
            ClockService.ensure(context)
        }
        // Time zone / locale changes affect formats, so redraw everything.
        Widgets.updateAll(context, forceFull = true)
    }
}
