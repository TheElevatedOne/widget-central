package red.elevated.widgetcentral

import android.annotation.SuppressLint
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
import androidx.core.content.ContextCompat

/**
 * Replaces KWGT's background service: listens for every value the widget shows and pushes
 * updates immediately, and runs the [ClockTicker]. Hosted by [LiveUpdateService] (notification
 * access, which also allows reading media sessions) or, without access, by [ClockService].
 */
class LiveUpdater(private val context: Context, private val withMedia: Boolean) {

    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private val controllers = mutableListOf<MediaController>()

    private val fullUpdate = Runnable { Widgets.updateAll(context) }
    private val progressTick = object : Runnable {
        override fun run() {
            Widgets.updateProgress(context)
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
            if (intent.action == Intent.ACTION_SCREEN_ON || intent.action == Intent.ACTION_SCREEN_OFF) {
                scheduleTick()
                ClockTicker.refresh(context)
            }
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

    fun start() {
        if (running) return
        running = true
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
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, settingsObserver)

        if (withMedia) {
            val msm = context.getSystemService(MediaSessionManager::class.java)
            val component = ComponentName(context, LiveUpdateService::class.java)
            runCatching {
                msm.addOnActiveSessionsChangedListener(sessionsListener, component, handler)
                watchControllers(msm.getActiveSessions(component))
            }
        }
        runCatching { WallpaperManager.getInstance(context).addOnColorsChangedListener(wallpaperListener, handler) }

        requestUpdate()
        scheduleTick()
        ClockTicker.attach(context)
    }

    fun stop() {
        if (!running) return
        running = false
        handler.removeCallbacksAndMessages(null)
        runCatching { context.unregisterReceiver(receiver) }
        context.contentResolver.unregisterContentObserver(settingsObserver)
        if (withMedia) {
            runCatching {
                context.getSystemService(MediaSessionManager::class.java).removeOnActiveSessionsChangedListener(sessionsListener)
            }
        }
        runCatching { WallpaperManager.getInstance(context).removeOnColorsChangedListener(wallpaperListener) }
        watchControllers(emptyList())
        ClockTicker.detach(context)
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
        if (!running) return
        val playing = controllers.any { it.playbackState?.state == PlaybackState.STATE_PLAYING }
        val screenOn = context.getSystemService(PowerManager::class.java).isInteractive
        if (playing && screenOn && Widgets.hasMusic(context)) handler.postDelayed(progressTick, 1000)
    }

    companion object {
        /** Not in the public SDK, but broadcast by AudioService on every volume change. */
        private const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"
    }
}

/**
 * Redraws the clock digits every second (every minute with [Prefs.liveClock] off) while the
 * screen is on and at least one [LiveUpdater] is running. The ticks are aligned to the system
 * clock's second boundary.
 */
object ClockTicker {
    private val handler = Handler(Looper.getMainLooper())
    private var hosts = 0

    /** Always the application context, so nothing short-lived is kept alive. */
    @SuppressLint("StaticFieldLeak")
    private var app: Context? = null

    private val tick = object : Runnable {
        override fun run() {
            val ctx = app ?: return
            Widgets.tickClock(ctx)
            schedule(ctx)
        }
    }

    fun attach(context: Context) {
        hosts++
        app = context.applicationContext
        refresh(context)
    }

    fun detach(context: Context) {
        hosts = (hosts - 1).coerceAtLeast(0)
        refresh(context)
    }

    /** Starts, restarts (e.g. after the screen turns on or a setting changed) or stops ticking. */
    fun refresh(context: Context) {
        handler.removeCallbacks(tick)
        val screenOn = context.getSystemService(PowerManager::class.java).isInteractive
        if (hosts > 0 && screenOn && Widgets.hasClock(context)) {
            app = context.applicationContext
            handler.post(tick)
        }
    }

    val isTicking get() = hosts > 0 && handler.hasCallbacks(tick)

    private fun schedule(context: Context) {
        val now = System.currentTimeMillis()
        val prefs = Prefs(context)
        val period = if (prefs.liveClock && prefs.value(S.CLOCK_SECONDS) as Boolean) 1_000L else 60_000L
        // A few ms after the boundary so the formatted time has already changed.
        handler.postDelayed(tick, period - now % period + 15)
    }
}
