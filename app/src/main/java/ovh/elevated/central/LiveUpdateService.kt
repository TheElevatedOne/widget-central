package ovh.elevated.central

import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.core.content.ContextCompat

/**
 * Replaces KWGT's background service. Android keeps a notification listener bound while the user
 * has granted "notification access", which also is what allows reading media sessions. While
 * connected it listens for every value the widget shows and pushes updates immediately.
 */
class LiveUpdateService : NotificationListenerService() {

    private val handler = Handler(Looper.getMainLooper())
    private var connected = false
    private val controllers = mutableListOf<MediaController>()

    private val fullUpdate = Runnable { Widgets.updateAll(this) }
    private val progressTick = object : Runnable {
        override fun run() {
            Widgets.updateProgress(this@LiveUpdateService)
            scheduleTick()
        }
    }

    private fun requestUpdate() {
        handler.removeCallbacks(fullUpdate)
        handler.postDelayed(fullUpdate, 250)
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            requestUpdate()
            if (intent.action == Intent.ACTION_SCREEN_ON || intent.action == Intent.ACTION_SCREEN_OFF) scheduleTick()
        }
    }

    private val settingsObserver = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) = requestUpdate()
    }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = requestUpdate()
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            requestUpdate()
            scheduleTick()
        }
        override fun onSessionDestroyed() = requestUpdate()
    }

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        watchControllers(list.orEmpty())
        requestUpdate()
    }

    private val wallpaperListener = WallpaperManager.OnColorsChangedListener { _, _ -> requestUpdate() }

    override fun onListenerConnected() {
        connected = true
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_TIME_TICK) // uptime, battery time and alarm colour per minute
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(VOLUME_CHANGED_ACTION)
            addAction(android.app.AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED)
        }
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, settingsObserver)

        val msm = getSystemService(MediaSessionManager::class.java)
        val component = ComponentName(this, LiveUpdateService::class.java)
        runCatching {
            msm.addOnActiveSessionsChangedListener(sessionsListener, component, handler)
            watchControllers(msm.getActiveSessions(component))
        }
        runCatching { WallpaperManager.getInstance(this).addOnColorsChangedListener(wallpaperListener, handler) }

        requestUpdate()
        scheduleTick()
    }

    override fun onListenerDisconnected() {
        connected = false
        handler.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(receiver) }
        contentResolver.unregisterContentObserver(settingsObserver)
        runCatching { getSystemService(MediaSessionManager::class.java).removeOnActiveSessionsChangedListener(sessionsListener) }
        runCatching { WallpaperManager.getInstance(this).removeOnColorsChangedListener(wallpaperListener) }
        watchControllers(emptyList())
        // Ask to be bound again (e.g. after the process was killed); fails if access was revoked.
        runCatching { requestRebind(ComponentName(this, LiveUpdateService::class.java)) }
    }

    private fun watchControllers(list: List<MediaController>) {
        controllers.forEach { it.unregisterCallback(controllerCallback) }
        controllers.clear()
        list.forEach {
            it.registerCallback(controllerCallback, handler)
            controllers += it
        }
    }

    /** Ticks the music position every second while something plays and the screen is on. */
    private fun scheduleTick() {
        handler.removeCallbacks(progressTick)
        if (!connected) return
        val playing = controllers.any { it.playbackState?.state == PlaybackState.STATE_PLAYING }
        val screenOn = getSystemService(PowerManager::class.java).isInteractive
        if (playing && screenOn && Widgets.hasMusic(this)) handler.postDelayed(progressTick, 1000)
    }

    companion object {
        /** Not in the public SDK, but broadcast by AudioService on every volume change. */
        private const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"

        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
            val me = ComponentName(context, LiveUpdateService::class.java)
            return flat.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}
