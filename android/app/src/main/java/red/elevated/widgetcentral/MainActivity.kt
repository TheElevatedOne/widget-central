package red.elevated.widgetcentral

import kotlin.concurrent.thread
import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import java.io.ByteArrayOutputStream

/**
 * Hosts the Flutter configuration app (replaces the KWGT editor) and answers its calls on
 * [CHANNEL]. All settings live in [Prefs]; the Dart side only reads and writes them through here.
 */
class MainActivity : FlutterActivity() {

    private var channel: MethodChannel? = null
    private var pendingPermission: MethodChannel.Result? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        channel = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, CHANNEL).also {
            it.setMethodCallHandler(::handle)
        }
    }

    override fun onResume() {
        super.onResume()
        // The app is in front, so the clock service may be started (it can't always be from the background).
        ClockService.ensure(this)
        channel?.invokeMethod("resumed", null)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_PAGE)?.let { channel?.invokeMethod("openPage", it) }
    }

    private fun handle(call: MethodCall, result: MethodChannel.Result) {
        val prefs = Prefs(this)
        when (call.method) {
            "getSettings" -> result.success(S.ALL.map { s -> describe(s, prefs) })
            "getCategories" -> result.success(Cat.entries.map { mapOf("id" to it.name, "title" to it.title, "summary" to it.summary) })
            "setSetting" -> {
                val s = S.setting(call.argument<String>("key").orEmpty())
                    ?: return result.error("unknown_key", "No setting ${call.argument<String>("key")}", null)
                val ok = prefs.set(s, call.argument<Any>("value"))
                if (ok) settingChanged(setOf(s.key))
                result.success(ok)
            }
            "resetSetting" -> {
                val s = S.setting(call.argument<String>("key").orEmpty())
                    ?: return result.error("unknown_key", "No setting ${call.argument<String>("key")}", null)
                prefs.reset(s)
                settingChanged(setOf(s.key))
                result.success(null)
            }
            "resetAll" -> {
                S.ALL.forEach(prefs::reset)
                settingChanged(S.ALL.map { it.key }.toSet())
                result.success(null)
            }
            "exportSettings" -> result.success(prefs.export())
            "importSettings" -> {
                val n = prefs.import(call.argument<String>("json").orEmpty())
                if (n >= 0) settingChanged(S.ALL.map { it.key }.toSet())
                result.success(n)
            }
            "listApps" -> thread {
                val apps = runCatching { launchableApps() }.getOrDefault(emptyList())
                runOnUiThread { result.success(apps) }
            }
            "appIcon" -> thread {
                val png = runCatching { appIcon(call.argument<String>("package").orEmpty()) }.getOrNull()
                runOnUiThread { result.success(png) }
            }
            "getStatus" -> result.success(status())
            "getLaunchPage" -> result.success(intent?.getStringExtra(EXTRA_PAGE))
            "renderPreview" -> {
                val kind = WidgetKind.valueOf(call.argument<String>("kind") ?: "CENTRAL")
                val d = resources.displayMetrics.density
                val w = (call.argument<Number>("width")?.toFloat() ?: 360f) * d
                val h = (call.argument<Number>("height")?.toFloat() ?: 640f) * d
                val bmp = Widgets.preview(this, kind, w.toInt(), h.toInt())
                val out = ByteArrayOutputStream()
                bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                result.success(out.toByteArray())
            }
            "openNotificationAccess" -> {
                val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(
                        Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                        ComponentName(this, LiveUpdateService::class.java).flattenToString(),
                    )
                start(detail) || start(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                result.success(null)
            }
            "requestLocation" -> requestPermission(
                arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION), result,
            )
            "requestBackgroundLocation" -> requestPermission(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), result)
            "requestBatteryExemption" -> {
                @Suppress("BatteryLife") // the widget clock needs to restart its service from the background
                val ok = start(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) ||
                    start(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                result.success(ok)
            }
            "openAppSettings" -> {
                start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                result.success(null)
            }
            "refreshWeather" -> {
                WeatherWorker.refreshNow(this)
                result.success(null)
            }
            "pinWidget" -> {
                val kind = WidgetKind.valueOf(call.argument<String>("kind") ?: "CENTRAL")
                val manager = AppWidgetManager.getInstance(this)
                result.success(
                    manager.isRequestPinAppWidgetSupported &&
                        manager.requestPinAppWidget(ComponentName(this, kind.provider), null, null),
                )
            }
            else -> result.notImplemented()
        }
    }

    private fun settingChanged(keys: Set<String>) {
        Widgets.updateAll(this, forceFull = true)
        if (keys.any { it in S.WEATHER_KEYS }) WeatherWorker.refreshNow(this)
        if (S.WX_INTERVAL.key in keys && Widgets.hasAny(this)) WeatherWorker.schedule(this, replace = true)
        if (S.LIVE_CLOCK.key in keys || S.CLOCK_SECONDS.key in keys) ClockTicker.refresh(this)
    }

    /** A setting with everything the Dart side needs to show and edit it. */
    private fun describe(s: Setting, prefs: Prefs): Map<String, Any?> = mapOf(
        "key" to s.key, "type" to s.type.name, "default" to s.default, "value" to prefs.value(s),
        "min" to s.min.takeIf { it.isFinite() }, "max" to s.max.takeIf { it.isFinite() },
        "cat" to s.cat.name, "section" to s.section, "title" to s.title, "summary" to s.summary, "unit" to s.unit,
        "choices" to s.choices.map { mapOf("value" to it.value, "label" to it.label) },
        "needsKey" to s.needs?.first, "needsValue" to s.needs?.second,
        "maxItems" to s.maxItems.takeIf { it != Int.MAX_VALUE },
        "also" to s.also?.name, "unset" to s.unset,
        "display" to display(s, prefs.value(s)),
    )

    /** Chosen apps by their names, for the row of the setting. */
    private fun display(s: Setting, value: Any): String? = when (s.type) {
        Setting.Type.ACTION -> (value as String).takeIf { it.startsWith("app:") }?.let { appLabel(it.substring(4)) }
        Setting.Type.APPS -> (value as String).split(',').filter { it.isNotBlank() }.takeIf { it.isNotEmpty() }?.joinToString(", ", transform = ::appLabel)
        else -> null
    }

    private fun appLabel(pkg: String): String =
        runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)

    /** Every app with a launcher icon; "media" marks the ones that can play music in the background. */
    private fun launchableApps(): List<Map<String, Any?>> {
        val pm = packageManager
        val media = pm.queryIntentServices(Intent("android.media.browse.MediaBrowserService"), 0).map { it.serviceInfo.packageName }.toSet()
        val playing = runCatching {
            getSystemService(android.media.session.MediaSessionManager::class.java)
                .getActiveSessions(ComponentName(this, LiveUpdateService::class.java)).map { it.packageName }
        }.getOrDefault(emptyList()).toSet()
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.packageName }.distinct().filter { it != packageName }
            .map { pkg ->
                mapOf("package" to pkg, "label" to appLabel(pkg), "media" to (pkg in media || pkg in playing))
            }
            .sortedBy { (it["label"] as String).lowercase() }
    }

    private fun appIcon(pkg: String): ByteArray {
        val d = packageManager.getApplicationIcon(pkg)
        val size = 96
        val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, size, size)
        d.draw(android.graphics.Canvas(bmp))
        return ByteArrayOutputStream().also { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun status(): Map<String, Any?> {
        val manager = AppWidgetManager.getInstance(this)
        val widgets = WidgetKind.entries.associate { kind ->
            kind.name to manager.getAppWidgetIds(ComponentName(this, kind.provider)).size
        }
        val clock = when {
            LiveUpdateService.connected -> "listener"
            ClockService.running -> "service"
            else -> "none"
        }
        return mapOf(
            "notificationAccess" to LiveUpdateService.isEnabled(this),
            "location" to granted(Manifest.permission.ACCESS_COARSE_LOCATION),
            "preciseLocation" to granted(Manifest.permission.ACCESS_FINE_LOCATION),
            "backgroundLocation" to granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION),
            "batteryUnrestricted" to getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName),
            "clockSource" to clock,
            "clockTicking" to ClockTicker.isTicking,
            "widgets" to widgets,
            "weatherLocation" to WeatherStore.locationName(this),
            "weatherUpdated" to WeatherStore.lastUpdated(this),
            "accent" to Prefs(this).config().accent,
            "pinSupported" to manager.isRequestPinAppWidgetSupported,
        )
    }

    private fun start(intent: Intent): Boolean = try {
        startActivity(intent)
        true
    } catch (_: Exception) {
        false
    }

    private fun requestPermission(permissions: Array<String>, result: MethodChannel.Result) {
        if (permissions.all(::granted)) return result.success(true)
        pendingPermission?.success(false)
        pendingPermission = result
        requestPermissions(permissions, REQUEST_PERMISSION)
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_PERMISSION) return
        val ok = grantResults.isNotEmpty() && grantResults.any { it == PackageManager.PERMISSION_GRANTED }
        pendingPermission?.success(ok)
        pendingPermission = null
        if (ok) WeatherWorker.refreshNow(this)
    }

    companion object {
        const val CHANNEL = "red.elevated.widgetcentral/config"
        const val EXTRA_PAGE = "page"
        private const val REQUEST_PERMISSION = 7
    }
}
