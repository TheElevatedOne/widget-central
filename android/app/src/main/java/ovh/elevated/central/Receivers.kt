package ovh.elevated.central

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
            ACTION_PLAY_PAUSE, ACTION_NEXT, ACTION_PREVIOUS -> media(context, intent.action!!)
            ACTION_REFRESH -> {
                // The preset's refresh button triggers the wJSON (weather) flow.
                WeatherWorker.refreshNow(context)
                Widgets.updateAll(context)
                return
            }
            ACTION_TOGGLE_PANELS -> {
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
        val controller = MediaReader.controller(context)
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
        val audio = context.getSystemService(AudioManager::class.java)
        val t = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0))
    }

    companion object {
        const val ACTION_PLAY_PAUSE = "ovh.elevated.central.PLAY_PAUSE"
        const val ACTION_NEXT = "ovh.elevated.central.NEXT"
        const val ACTION_PREVIOUS = "ovh.elevated.central.PREVIOUS"
        const val ACTION_REFRESH = "ovh.elevated.central.REFRESH"
        const val ACTION_TOGGLE_PANELS = "ovh.elevated.central.TOGGLE_PANELS"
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
