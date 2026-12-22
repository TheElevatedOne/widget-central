package red.elevated.widgetcentral

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log

/**
 * Hosts the [LiveUpdater] (without music) when notification access is not granted, so the
 * JetBrains Mono clock still ticks every second and battery/volume/brightness still update live.
 * A foreground service is the only way to keep running in the background; its notification uses a
 * silent, minimised channel that can be turned off in the system settings.
 */
class ClockService : Service() {

    private var updater: LiveUpdater? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Always enter the foreground first: a service started with startForegroundService() that
        // stops without calling startForeground() crashes the app.
        try {
            startInForeground()
        } catch (e: Exception) {
            Log.w(TAG, "Could not enter the foreground", e)
            starting = false
            stopSelf()
            return START_NOT_STICKY
        }
        starting = false
        if (!shouldRun(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (updater == null) updater = LiveUpdater(this, withMedia = false).also { it.start() }
        running = true
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        updater?.stop()
        updater = null
        super.onDestroy()
    }

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.clock_channel), NotificationManager.IMPORTANCE_MIN).apply {
                description = getString(R.string.clock_channel_desc)
                setShowBadge(false)
            },
        )
        val open = PendingIntent.getActivity(
            this, 0, Intents.settings(this).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_clock_uptime_1)
            .setContentTitle(getString(R.string.clock_notification))
            .setContentText(getString(R.string.clock_notification_text))
            .setContentIntent(open)
            .setOngoing(true)
            .setShowWhen(false)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        private const val TAG = "ClockService"
        private const val CHANNEL = "live_clock"
        private const val NOTIFICATION_ID = 1

        /** True while the service runs in this process. */
        @Volatile
        var running = false
            private set

        /** True from asking the system to start the service until it has entered the foreground. */
        @Volatile
        private var starting = false

        /** Needed while a widget exists and the notification listener is not bound. */
        fun shouldRun(context: Context) = !LiveUpdateService.connected && Widgets.hasAny(context)

        /**
         * Starts or stops the service as needed. Starting from the background is only allowed in
         * some situations (boot, widget taps, the app in front, or the app exempt from battery
         * optimisation); otherwise this does nothing and the next allowed moment starts it.
         */
        fun ensure(context: Context) {
            val intent = Intent(context, ClockService::class.java)
            if (!shouldRun(context)) {
                // Stopping a service that was asked to start but has not entered the foreground yet
                // crashes the app ("did not then call startForeground"). It sees for itself in
                // onStartCommand that it is not needed and stops.
                if (!starting) context.stopService(intent)
                return
            }
            try {
                starting = true
                context.startForegroundService(intent)
            } catch (e: Exception) {
                starting = false
                val notAllowed = e is ForegroundServiceStartNotAllowedException
                Log.w(TAG, if (notAllowed) "Background start not allowed right now" else "Could not start", e)
            }
        }
    }
}
