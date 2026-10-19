# Central – the "Kwgt Central" widget as a native Android app

A Kustom-free rewrite of the **Kwgt Central** KWGT preset (clock, date/alarm, music, weather and quick
buttons). Plain Kotlin + `RemoteViews` app widgets. No KWGT or KWGT Pro needed.

<p>
  <img src="docs/preview_central.png" width="300" alt="Central widget, rendered off-device">
  <img src="docs/preview_hidden.png" width="150" alt="Hidden mode (eye button)">
</p>

*(Previews are rendered by `RenderPreviewTest` with Robolectric. The test clock is frozen, so they show 12:00:00 and 70/01/01.)*

## Widgets

| Widget | Contents |
|---|---|
| **Central (all panels)** | The full preset: Clock, Date/Alarm, Music, Weather + Extra buttons |
| Central – Clock | `hh:mm:ss`, brightness, uptime, battery time, media/ring/alarm volume |
| Central – Date & alarm | `yy/MM/dd` + next alarm (colour shows how many hours are left) |
| Central – Music | Cover, title/artist/album, position/length/progress, prev/play/next |
| Central – Weather | Open-Meteo current weather, same fields as the preset |

Everything is sized in the preset's own units and scaled to fit the widget, the way KWGT scales.

Updates come in two kinds. A **full** update redraws the panels and is only sent when something
structural changes: size, settings, wallpaper colour, alarm on/off, track, weather. Frequent changes
(battery, volume, brightness, uptime, alarm colour, play state, music position) are sent as light
**partial** updates without bitmaps. The clock itself is a `TextClock`, so it ticks without any updates.

## How the preset maps to the app

| Kustom | App |
|---|---|
| Globals `bg_color`, `sep_bar`, `r_radius`, `r_stroke`, `ct_size`, `dt_size`, `opacity` | Settings (pencil button or app icon) |
| `accent = $si(wpcolor1)$` | `WallpaperColors.primaryColor`, or a custom colour |
| `ce(c, sat, n)` / `ce(c, lum, n)` / `ce(a, b, n)` | `KColor.sat` / `lum` (HSV) / `mix` |
| `df(hh)`, `df(mm)`, `df(ss)`, `df(yy/MM/dd)` | `TextClock`, so it ticks every second without any service |
| `si(system,screen_brightness)`, `si(volr)`, `si(vola)`, `mi(vol)`, `si(ringer)` | `Settings.System`, `AudioManager` |
| `bi(level)`, `bi(charging)`, `bi(fullempty)`, `bi(volt)*bi(current)` | `BatteryManager` (see the notes below) |
| `si(alarmon)`, `si(alarmd)`, `tf(si(alarmd), H)` | `AlarmManager.getNextAlarmClock()` |
| `mi(title/artist/album/cover/pos/len/state)` + music actions | `MediaSessionManager` / `MediaController` |
| Flow `wJSON` (cron every 15 min, Open-Meteo, `li(lat/lon/loc)`) | `WeatherWorker` (WorkManager, 15 min) + `LocationManager` + `Geocoder` |
| Flow `up2w` | Not needed; the parsed response is stored directly |
| Tap actions (Clock, Calendar, Poweramp, AccuWeather) | Same apps when installed, otherwise the system's default clock/calendar/music app |
| KWGT background service | `LiveUpdateService` (a notification listener, so no persistent notification is needed) |

## Permissions

| Permission | Why |
|---|---|
| Notification access (`LiveUpdateService`) | Reading music sessions and getting instant updates (battery, volume, brightness, alarm, wallpaper colour, 1 s music progress). Without it the widget still works, but it only refreshes every 30 min, on taps and on alarm/time changes. |
| Location (+ "Allow all the time") | Weather for your current position. You can enter a manual latitude/longitude/name in Settings instead. |
| Internet | Open-Meteo |

## Build

- Android Studio (Ladybug or newer) or the command line, with JDK 17+.
- `./gradlew assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`
- `./gradlew testDebugUnitTest` runs the formula tests and writes rendered PNGs to `app/build/previews/`.
- GitHub Actions (`.github/workflows/android.yml`) builds, tests and lints every push, and uploads the APK and the previews as artifacts.
- minSdk 31 (Android 12): the widget uses the Android 12 `RemoteViews` sizing and tint APIs to scale like KWGT.

To test in the Android Studio emulator, see **[TESTING.md](TESTING.md)** and `scripts/emulator-test.sh`.

## Differences from the KWGT preset

These are deliberate, or are places where the preset or Android don't give an exact answer:

- **Time to empty.** Android has no public API for it. Time to full uses `BatteryManager.computeChargeTimeRemaining()`. Time to empty is estimated from the discharge rate since the last unplug, and shows `--` until the level has dropped by 1 %.
- **Fast charging** (green battery text). Android has no public "fast charging" flag, so it is assumed above 15 W (`Formulas.FAST_CHARGE_WATTS`).
- **`wpcolor1`.** Kustom's exact wallpaper-colour pick isn't documented. The app uses Android's primary wallpaper colour.
- **Edit button.** In the preset it triggered a Kustom flow (`FgdiBAzm`) that isn't in the export. Here it opens Settings.
- **Hidden mode** (eye button). The four panels become invisible and keep their space. The Extra panel shrinks to the eye button at 50 % alpha, as in the preset. The edit/refresh buttons are removed instead of left invisible.
- **Weather location.** No location is committed to the repo. Grant location or enter one in Settings. If the geocoder can't name the place, the coordinates are shown.
- **Brightness icon thresholds** divide by 176, while the text divides by 255, exactly as in the preset.
- **Wind direction** uses the preset's list (`N, NNE, NE, NEE, …`). The index wraps at 360°, where the preset would have overflowed.
- The progress bar is 306 × 9.5 units, measured from a device screenshot of the preset (the export only gives style_size/style_width). The default text size (20 units) is assumed for the four texts that have none. Uptime/battery values with one decimal always show the decimal (`3.0h`).
- The `Left Arrow`/`Right Arrow` layers were set to `REMOVE` in the preset, so they are not ported.

## Project layout

```
app/src/main/java/ovh/elevated/central/
  Formulas.kt          Kustom formulas (uptime, battery, icons, wind, alarm colour…)
  KColor.kt            ce() colour editing
  WidgetRenderer.kt    Builds and scales the RemoteViews; tap targets
  Widgets.kt           AppWidgetProviders + update entry points
  DeviceState.kt       Battery / audio / brightness / alarm / media snapshot
  LiveUpdateService.kt Live updates (notification listener)
  Weather.kt           Open-Meteo client, location, WorkManager job
  Receivers.kt         Button actions, system events
  SettingsActivity.kt  Settings (replaces the KWGT editor)
app/src/main/res/layout/panel_*.xml   One layout per Kustom group
tools/svg2vd.py                       Converts the preset's SVG icons to VectorDrawables
```

## Credits

- Icons are from the original preset (Material Symbols / Bootstrap Icons based).
- Font: JetBrains Mono, SIL Open Font License 1.1 (`third_party/JetBrainsMono-OFL.txt`).
- Weather: [Open-Meteo](https://open-meteo.com/).
