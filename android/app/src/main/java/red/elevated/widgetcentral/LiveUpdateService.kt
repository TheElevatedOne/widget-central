package red.elevated.widgetcentral

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService

/**
 * Android keeps a notification listener bound while the user has granted "notification access",
 * which also is what allows reading media sessions. While connected it hosts the [LiveUpdater]
 * (with music) and [ClockService] is not needed.
 */
class LiveUpdateService : NotificationListenerService() {

    private var updater: LiveUpdater? = null

    override fun onListenerConnected() {
        connected = true
        updater = LiveUpdater(this, withMedia = true).also { it.start() }
        ClockService.ensure(this)
    }

    override fun onListenerDisconnected() {
        connected = false
        updater?.stop()
        updater = null
        // Without the listener the clock still has to tick.
        ClockService.ensure(this)
        // Ask to be bound again (e.g. after the process was killed); fails if access was revoked.
        runCatching { requestRebind(ComponentName(this, LiveUpdateService::class.java)) }
    }

    override fun onDestroy() {
        if (connected) onListenerDisconnected()
        super.onDestroy()
    }

    companion object {
        /** True while the listener is bound in this process. */
        @Volatile
        var connected = false
            private set

        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
            val me = ComponentName(context, LiveUpdateService::class.java)
            return flat.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}
