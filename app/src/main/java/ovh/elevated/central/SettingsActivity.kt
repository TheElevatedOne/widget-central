package ovh.elevated.central

import android.Manifest
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.text.format.DateUtils
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.preference.EditTextPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat

/** Replaces the KWGT editor: the preset's globals as regular settings. */
class SettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(android.R.id.content, SettingsFragment())
                .commit()
        }
    }
}

class SettingsFragment : PreferenceFragmentCompat(), SharedPreferences.OnSharedPreferenceChangeListener {

    private val locationPermission = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        refreshSummaries()
        WeatherWorker.refreshNow(requireContext())
    }

    private val backgroundLocationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { refreshSummaries() }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.preferences, rootKey)

        for (key in listOf(Prefs.KEY_BG_COLOR, Prefs.KEY_SEP_COLOR, Prefs.KEY_ACCENT_COLOR)) {
            findPreference<EditTextPreference>(key)?.apply {
                summaryProvider = EditTextPreference.SimpleSummaryProvider.getInstance()
                setOnPreferenceChangeListener { _, value -> KColor.parse(value as String) != null }
            }
        }
        for (key in listOf(Prefs.KEY_MANUAL_LAT, Prefs.KEY_MANUAL_LON, Prefs.KEY_MANUAL_NAME)) {
            findPreference<EditTextPreference>(key)?.summaryProvider = EditTextPreference.SimpleSummaryProvider.getInstance()
        }
        for (key in listOf(Prefs.KEY_MANUAL_LAT, Prefs.KEY_MANUAL_LON)) {
            findPreference<EditTextPreference>(key)?.setOnBindEditTextListener {
                it.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or
                    InputType.TYPE_NUMBER_FLAG_SIGNED
            }
        }
        findPreference<EditTextPreference>(Prefs.KEY_MANUAL_LAT)?.setOnPreferenceChangeListener { _, v ->
            (v as String).isBlank() || v.trim().toDoubleOrNull()?.let { it in -90.0..90.0 } == true
        }
        findPreference<EditTextPreference>(Prefs.KEY_MANUAL_LON)?.setOnPreferenceChangeListener { _, v ->
            (v as String).isBlank() || v.trim().toDoubleOrNull()?.let { it in -180.0..180.0 } == true
        }

        click("perm_notifications") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        click("perm_location") {
            locationPermission.launch(
                arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION),
            )
        }
        click("perm_background_location") {
            backgroundLocationPermission.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
        click("refresh_weather") {
            WeatherWorker.refreshNow(requireContext())
            it.summary = getString(R.string.pref_refresh_requested)
        }
    }

    private fun click(key: String, action: (Preference) -> Unit) {
        findPreference<Preference>(key)?.setOnPreferenceClickListener { action(it); true }
    }

    override fun onResume() {
        super.onResume()
        preferenceManager.sharedPreferences?.registerOnSharedPreferenceChangeListener(this)
        refreshSummaries()
    }

    override fun onPause() {
        preferenceManager.sharedPreferences?.unregisterOnSharedPreferenceChangeListener(this)
        super.onPause()
    }

    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
        val ctx = context ?: return
        // Internal bookkeeping (battery estimate, cached weather) is stored in the same file.
        if (key == null || key.startsWith("batt_")) return
        if (key.startsWith("weather_")) {
            refreshSummaries()
            return
        }
        Widgets.updateAll(ctx)
        if (key in listOf(Prefs.KEY_USE_DEVICE_LOCATION, Prefs.KEY_MANUAL_LAT, Prefs.KEY_MANUAL_LON, Prefs.KEY_MANUAL_NAME)) {
            WeatherWorker.refreshNow(ctx)
        }
        refreshSummaries()
    }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(requireContext(), permission) == PackageManager.PERMISSION_GRANTED

    private fun refreshSummaries() {
        val ctx = context ?: return
        findPreference<Preference>("perm_notifications")?.summary = getString(
            if (LiveUpdateService.isEnabled(ctx)) R.string.perm_granted else R.string.perm_notifications_summary,
        )
        findPreference<Preference>("perm_location")?.summary = getString(
            if (granted(Manifest.permission.ACCESS_COARSE_LOCATION)) R.string.perm_granted else R.string.perm_location_summary,
        )
        findPreference<Preference>("perm_background_location")?.apply {
            isEnabled = granted(Manifest.permission.ACCESS_COARSE_LOCATION)
            summary = getString(
                if (granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION)) R.string.perm_granted
                else R.string.perm_background_location_summary,
            )
        }
        val updated = WeatherStore.lastUpdated(ctx)
        findPreference<Preference>("refresh_weather")?.summary = if (updated == 0L) {
            getString(R.string.pref_weather_never)
        } else {
            getString(
                R.string.pref_weather_last,
                WeatherStore.locationName(ctx),
                DateUtils.getRelativeTimeSpanString(updated),
            )
        }
    }
}
