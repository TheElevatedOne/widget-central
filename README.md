# Central – the "Kwgt Central" widget as a native Android app

A Kustom-free rewrite of the **Kwgt Central** KWGT preset (clock, date/alarm, music, weather and quick
buttons). The widgets are plain Kotlin + `RemoteViews`; the configuration app (the KWGT editor's
replacement) is written in Flutter. No KWGT or KWGT Pro needed. Android 12 – 16 (targets API 36).

<p>
  <img src="docs/preview_central.png" width="300" alt="Central widget, rendered off-device">
  <img src="docs/preview_hidden.png" width="150" alt="Hidden mode (eye button)">
</p>

*(Previews are rendered by `RenderPreviewTest` with Robolectric at a fixed time, so they show 12:00:00 on 26/10/19.)*

## Widgets

| Widget | Contents |
|---|---|
| **Central (all panels)** | The full preset: Clock, Date/Alarm, Music, Weather + Extra buttons |
| Central – Clock | `hh:mm:ss`, brightness, uptime, battery time, media/ring/alarm volume |
| Central – Date & alarm | `yy/MM/dd` + next alarm (colour shows how many hours are left) |
| Central – Music | Cover, title/artist/album, position/length/progress, prev/play/next |
| Central – Weather | Open-Meteo current weather, same fields as the preset |

Everything is sized in the preset's own units and scaled to fit the widget, the way KWGT scales. The
layout is fitted into 94 % of the size the launcher reports (*Fit margin*, adjustable in the app), because
launchers can give a widget less space than they report: Pixel Launcher reports 358 dp and gives 342 dp,
which would cut off the bottom row.

All text is drawn in **JetBrains Mono**. Launchers inflate widgets with a restricted context in which
`TextView` ignores `android:fontFamily="@font/…"`, so the app draws every text into a bitmap itself
(`TextBitmaps.kt`), as KWGT does.

Updates come in three kinds. A **full** update redraws the panels and is only sent when something
structural changes: size, settings, wallpaper colour, alarm on/off, track, weather. Frequent changes
(battery, volume, brightness, uptime, alarm colour, play state, music position) are sent as light
**partial** updates. The **clock** is redrawn every second while the screen is on (`ClockTicker`), as a
partial update with three small bitmaps; the date only when it changes.

## How the preset maps to the app

| Kustom | App |
|---|---|
| Globals `bg_color`, `sep_bar`, `r_radius`, `r_stroke`, `ct_size`, `dt_size`, `opacity` | The Flutter app (pencil button or app icon), with the preset's defaults and a live preview |
| `accent = $si(wpcolor1)$` | `WallpaperColors.primaryColor`, or a custom colour |
| `ce(c, sat, n)` / `ce(c, lum, n)` / `ce(a, b, n)` | `KColor.sat` / `lum` (HSV) / `mix` |
| `df(hh)`, `df(mm)`, `df(ss)`, `df(yy/MM/dd)` | JetBrains Mono bitmaps, redrawn every second by `ClockTicker` |
| `si(system,screen_brightness)`, `si(volr)`, `si(vola)`, `mi(vol)`, `si(ringer)` | `Settings.System`, `AudioManager` |
| `bi(level)`, `bi(charging)`, `bi(fullempty)`, `bi(volt)*bi(current)` | `BatteryManager` (see the notes below) |
| `si(alarmon)`, `si(alarmd)`, `tf(si(alarmd), H)` | `AlarmManager.getNextAlarmClock()` |
| `mi(title/artist/album/cover/pos/len/state)` + music actions | `MediaSessionManager` / `MediaController` |
| Flow `wJSON` (cron every 15 min, Open-Meteo, `li(lat/lon/loc)`) | `WeatherWorker` (WorkManager, 15 min) + `LocationManager` + `Geocoder` |
| Flow `up2w` | Not needed; the parsed response is stored directly |
| Tap actions (Clock, Calendar, Poweramp, AccuWeather) | Same apps when installed, otherwise the system's default clock/calendar/music app |
| KWGT background service | `LiveUpdateService` (notification listener, no notification needed) or, without notification access, `ClockService` (foreground service) |

## Permissions

| Permission | Why |
|---|---|
| Notification access (`LiveUpdateService`) | Reading music sessions, instant updates (battery, volume, brightness, alarm, wallpaper colour, 1 s music progress) and the 1 s clock, without any notification. |
| Foreground service (`ClockService`, type `specialUse`) | Without notification access this service keeps the clock and the live values updating. It shows a silent, minimised notification (channel *Live clock*, can be turned off). |
| Ignore battery optimisations (asked in the app) | Android only lets an app start a foreground service from the background in some cases (boot, widget taps, the app open). With this exemption `ClockService` can also restart after the system or a launcher stopped it. |
| Location (+ "Allow all the time") | Weather for your current position. You can enter a manual latitude/longitude/name in Settings instead. |
| Internet | Open-Meteo |

## Build

- Flutter 3.47 or newer, JDK 17+ (21 recommended), Android SDK 36. Android Studio works too: open the repository root.
- `flutter build apk --release` → `build/app/outputs/flutter-apk/app-release.apk` (signed with the debug key).
  `flutter run` builds, installs and opens the app.
- `flutter test` runs the configuration app tests.
- `cd android && ./gradlew :app:testDebugUnitTest` runs the widget tests (Robolectric) and writes rendered PNGs to `android/app/build/previews/`.
- GitHub Actions (`.github/workflows/android.yml`) analyses, tests, builds and lints every push, and uploads the APK and the previews as artifacts.
- Releases: push a tag (e.g. `git push origin 0.1.0`), then **Actions → Release → Run workflow** with that tag
  (`.github/workflows/release.yml`). It tests, builds the APK (version name = tag) and publishes a GitHub
  release with the APK and its SHA-256. For a stable signing key add the repository secrets
  `RELEASE_KEYSTORE_BASE64` (`base64 -w0 release.jks`), `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` and
  `RELEASE_KEY_PASSWORD`; without them the APK is signed with a new debug key each run, so a release can't be
  installed over a previous one.
- minSdk 31 (Android 12): the widget uses the Android 12 `RemoteViews` sizing and tint APIs to scale like KWGT. targetSdk 36 (Android 16).

To test in the Android Studio emulator, see **[TESTING.md](TESTING.md)** and `scripts/emulator-test.sh`.

## Differences from the KWGT preset

These are deliberate, or are places where the preset or Android don't give an exact answer:

- **Time to empty.** Android has no public API for it. Time to full uses `BatteryManager.computeChargeTimeRemaining()`. Time to empty is estimated from the discharge rate since the last unplug, and shows `--` until the level has dropped by 1 %.
- **Fast charging** (green battery text). Android has no public "fast charging" flag, so it is assumed above 15 W (`Formulas.FAST_CHARGE_WATTS`).
- **`wpcolor1`.** Kustom's exact wallpaper-colour pick isn't documented. The app uses Android's primary wallpaper colour.
- **Edit button.** In the preset it triggered a Kustom flow (`FgdiBAzm`) that isn't in the export. Here it opens the configuration app.
- **Fit margin.** KWGT measures the real widget size. `RemoteViews` widgets only get the size the launcher reports, so the layout keeps a margin (94 % by default, see above).
- **Hidden mode** (eye button). The four panels become invisible and keep their space. The Extra panel shrinks to the eye button at 50 % alpha, as in the preset. The edit/refresh buttons are removed instead of left invisible.
- **Weather location.** No location is committed to the repo. Grant location or enter one in Settings. If the geocoder can't name the place, the coordinates are shown.
- **Brightness icon thresholds** divide by 176, while the text divides by 255, exactly as in the preset.
- **Wind direction** uses the preset's list (`N, NNE, NE, NEE, …`). The index wraps at 360°, where the preset would have overflowed.
- The progress bar is 306 × 9.5 units, measured from a device screenshot of the preset (the export only gives style_size/style_width). The default text size (20 units) is assumed for the four texts that have none. Uptime/battery values with one decimal always show the decimal (`3.0h`).
- The `Left Arrow`/`Right Arrow` layers were set to `REMOVE` in the preset, so they are not ported.
- **Checked against the phone.** `RenderPreviewTest.phoneReference` renders the state of a device screenshot of preset
  version 17 (2026-12-22). Layout and colours agree once the screenshot is converted from Display P3 to sRGB; read
  without that, every colour looks about 20 % less saturated than the formulas give.

## Project layout

```
lib/                     Flutter configuration app
  src/bridge.dart        Method channel to MainActivity.kt (settings, status, permissions, previews)
  src/catalog.dart       Labels of the settings (values and defaults come from Prefs.kt)
  src/pages/             Home (preview + Globals/Clock/Weather tabs) and Access (permissions)
  src/widgets/           Setting rows, colour picker, live preview
test/                    Flutter tests
android/app/src/main/java/ovh/elevated/central/
  MainActivity.kt      Hosts the Flutter app and answers its calls
  Prefs.kt             Settings with the preset's defaults (single source for the app)
  Formulas.kt          Kustom formulas (uptime, battery, icons, wind, alarm colour…)
  KColor.kt            ce() colour editing
  TextBitmaps.kt       JetBrains Mono text drawn into bitmaps
  WidgetRenderer.kt    Builds and scales the RemoteViews; tap targets
  Widgets.kt           AppWidgetProviders + update entry points (full, partial, clock tick)
  DeviceState.kt       Battery / audio / brightness / alarm / media snapshot
  LiveUpdater.kt       Live updates and the 1 s ClockTicker
  LiveUpdateService.kt Notification listener hosting LiveUpdater
  ClockService.kt      Foreground service hosting LiveUpdater without notification access
  Weather.kt           Open-Meteo client, location, WorkManager job
  Receivers.kt         Button actions, system events
android/app/src/main/res/layout/panel_*.xml   One layout per Kustom group
android/app/src/test/  Formula and rendering tests (Robolectric)
tools/svg2vd.py        Converts the preset's SVG icons to VectorDrawables
```

## Credits

- Icons are from the original preset (Material Symbols / Bootstrap Icons based).
- Font: JetBrains Mono, SIL Open Font License 1.1 (`third_party/JetBrainsMono-OFL.txt`).
- Weather: [Open-Meteo](https://open-meteo.com/).
