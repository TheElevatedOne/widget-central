# Widget Central

![Static Badge](https://img.shields.io/badge/CLAUDE-VIBECODED?style=for-the-badge&logo=claude&label=VIBECODED&labelColor=%23333333&color=%23de7356)

One Android home screen widget for clock, status readouts, date, next alarm, music and weather, and an
app that changes nearly everything about it. It started as a rewrite of the **Kwgt Central** KWGT
preset and needs neither KWGT nor any other widget engine. Android 12 to 16.

<p>
  <img src="docs/launcher.png" width="250" alt="The widget on a home screen: clock with six status readouts, date, music player, weather and three buttons">
  <img src="docs/preview_central.png" width="250" alt="The widget with music playing and an alarm set">
  <img src="docs/preview_hidden.png" width="250" alt="The panels hidden with the eye button; only the eye stays, in the same place">
</p>

- **One widget instead of three.** Four panels (clock and status, date and alarm, music, weather) plus
  three buttons. Switch panels off or put them in another order; each panel is also a widget of its own.
- **69 settings on nine pages**, each with the widget drawn above it, so you see a change while you make it.
- **17 status modules**, up to 12 at once, three to a row: brightness, uptime, battery time, level,
  charge or discharge rate in mA, power in W, temperature and voltage, five volumes, memory, free
  storage, connection, time until the alarm.
- **Your player only.** **Music → Preferred music player**: choose one or several players and only
  they are shown; the buttons control only those, and a tap opens them. With none chosen any app that
  plays is shown.
- **Your apps on tap.** Choose what a tap on the clock, date, alarm, music and weather opens: the
  default, an app of your choice, the settings or nothing. It is the first row on the page of each
  panel, and all five are together under **Taps and vibration**.
- **It answers.** Every tap vibrates briefly (off, light, medium or strong).
- **No account, no key.** Weather comes from [Open-Meteo](https://open-meteo.com/); nothing else leaves the phone.

## List of Contents

- **[Widgets](#widgets)**
- **[The app](#the-app)**
- **[Install](#install)**
- **[Permissions](#permissions)**
- **[Building](#building)**
- **[How it works](#how-it-works)**
- **[Where it comes from](#where-it-comes-from)**
- **[Project layout](#project-layout)**
- **[Credits](#credits)**
- **[License](#license)**

## Widgets

| Widget | Contents |
|---|---|
| **Widget Central** | Everything: the panels you switched on, in your order, and the buttons |
| Clock and status | The clock and the status modules |
| Date and alarm | The date and the next alarm; the alarm changes colour as less sleep is left |
| Music | Cover, title, artist, album, position, length, progress, previous / play / next |
| Weather | Current weather: temperature, feels-like and up to six values |

Three buttons sit beside the weather or in a row of their own: **edit** opens the app, **refresh**
loads the weather, the **eye** hides the panels and shows them again. The eye does not move when it
is pressed.

<p>
  <img src="docs/variants.png" width="760" alt="Three looks made with the settings: twelve modules with battery readouts, square corners with other colours and a 24-hour alarm, and reordered panels in the system font with the buttons in a row">
</p>

## The app

Open it with its icon or the edit button on the widget. The first page shows the widget as it is
right now; below it are the pages of settings. Tap the picture to change what stands in for the wallpaper.

<p>
  <img src="docs/app.png" width="800" alt="The app: the list of pages, the Look page, the list of modules with switches and drag handles, and the page for taps">
</p>

| Page | What you set there |
|---|---|
| **Look** | Accent from the wallpaper or your own, panel background and its transparency, corner radius, border width, colour and opacity, line colour and thickness, text, digit and icon colours, font, button colours |
| **Layout** | Which panels are shown and in which order, the gap between them, the size the widget is fitted into |
| **Clock** | What a tap on the clock opens, 12 or 24 hours or as the phone is set, seconds, leading zero, size, ticking every second or every minute |
| **Status modules** | Which modules and in which order, text size, how the charge time is found, what counts as fast charging |
| **Date and alarm** | What a tap on the date and on the alarm opens, date format or your own pattern, size, the next alarm and its warning colours |
| **Music** | The preferred player (or any app that plays), what a tap opens, album line, progress bar, buttons |
| **Weather** | What a tap opens, phone location or a fixed place, refresh interval, units, which values |
| **Buttons** | Which of the three buttons, their order, where they sit |
| **Taps and vibration** | What a tap on each panel opens (the same rows as on the panels' pages), vibration strength |

A changed setting shows an arrow that puts its default back; a long press does the same. **⋮ → Copy
all settings** puts every change on the clipboard as text, **Paste settings** applies such a text,
so a look can be kept or passed on.

## Install

You need Android 12 or newer.

- **F-Droid.** The app is in my own F-Droid repository, not on f-droid.org. In the F-Droid app open
  **Settings → Repositories → +** and add the address shown at [droid.elevated.red](https://droid.elevated.red);
  Widget Central then installs and updates like any other F-Droid app.
- **APK.** Download `widget-central-<version>.apk` from the [releases](../../releases) and open it on the
  phone. It is the same file F-Droid installs, so the two update each other.

Versions before 0.0.1 were called Central or had the app id `ovh.elevated.central`. Android does not
update those: uninstall the old one and add the widget again.

Then open **Widget Central**, tap the add-to-home-screen button at the top and choose a widget, or
long-press the home screen → **Widgets** → **Widget Central**. Under **Access and background** allow
what you want to use (see below).

## Permissions

All of them are optional; the table says what you lose without each.

| Permission | What it is for |
|---|---|
| Notification access | Reading what is playing, and updating battery, volume, brightness and the clock at once without a notification. Without it the music panel asks for it. |
| Foreground service | Without notification access this keeps the clock ticking. It shows a silent notification (channel *Live clock*) that you can turn off. |
| Unrestricted battery use | Lets the clock restart after the system or the launcher stopped it. Recommended with Nova Launcher and on phones with strict battery savers. |
| Location, also in the background | Weather for where you are. Or enter a place on the **Weather** page. |
| Internet | Open-Meteo |
| Vibrate | The short vibration on tap |

## Building

- Flutter 3.47 or newer, JDK 17 or newer (21 recommended), Android SDK 36.

  ```sh
  flutter build apk --release     # build/app/outputs/flutter-apk/app-release.apk
  flutter run                     # build, install and open on a connected phone
  ```

- Tests:

  ```sh
  flutter test                                        # the app, against a fake native side
  cd android && ./gradlew :app:testDebugUnitTest      # the widget; pictures go to android/app/build/previews/
  ```

- `scripts/update-previews.sh` renders the pictures the launcher shows in its widget list.
- GitHub Actions (`.github/workflows/android.yml`) analyses, tests, builds and lints every push and
  uploads the APK and the rendered pictures.
- The release key: a release build is signed with the key named in
  `~/.android/widget-central/release.properties` (`storeFile`, `storePassword`, `keyAlias`,
  `keyPassword`) or, on GitHub, in the repository secrets `RELEASE_KEYSTORE_BASE64`
  (`base64 -w0 release.jks`), `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` and
  `RELEASE_KEY_PASSWORD`. Without either it is signed with the machine's debug key, and such a build
  does not install over a release.
- Releases: set the version in `pubspec.yaml` (`name+code`, the code is major × 10000 + minor × 100 +
  patch), add its section to `CHANGELOG.md`, push a tag (for example `git push origin 0.0.2`), then
  **Actions → Release → Run workflow** with that tag. The F-Droid repository picks the APK up from
  the release.

To test on an emulator see **[TESTING.md](TESTING.md)**.

## How it works

- **Drawn, not laid out.** `Render.kt` draws every panel with `Canvas` into an image, in the units of
  the original preset, scaled so the whole widget fits. The widget itself (`widget_canvas.xml`) only
  places these images and invisible tap areas over them. That is why every size, colour and order can
  be a setting, and why the look does not depend on the launcher.
- **Three kinds of update.** A full update sends all images and happens when something structural
  changes: size, settings, wallpaper colour, track, weather. Battery, volume and the music position
  send only the small image they are in. The clock sends the seconds each second and the hours and
  minutes once a minute.
- **Fit margin.** A widget only learns the size the launcher reports, and launchers can give less
  (Pixel Launcher reports 358 dp and gives 342 dp). The widget is fitted into 94 % of the reported
  size; change it under **Layout** if an edge is cut off or the widget looks small.
- **Charge time.** Android's own estimate is used unless it is more than four times away from what
  the widget measures (some fast chargers report nonsense). The widget measures from how fast the
  level moves once it has moved by 2 %, and before that from the charge counter and the current.
  Time left on battery is measured the same way; Android has no public estimate for it.
- **Charge current.** Phones disagree on the unit and the sign. The widget takes the direction from
  the charging state and works out the unit from the size of the numbers; set it by hand under
  **Status modules** if the mA or W module is wrong.

## Where it comes from

The default look is the KWGT preset *Kwgt Central*, version 17, rebuilt formula by formula and
checked against a phone screenshot of the preset (`RenderTest.phoneReference`).

<details>
<summary>How the preset maps to the app, and where it differs</summary>

| Kustom | App |
|---|---|
| Globals `bg_color`, `sep_bar`, `r_radius`, `r_stroke`, `ct_size`, `dt_size`, `opacity` | Settings with the same defaults |
| `accent = $si(wpcolor1)$` | `WallpaperColors.primaryColor`, or your own colour |
| `ce(c, sat, n)` / `ce(c, lum, n)` / `ce(a, b, n)` | `KColor.sat` / `lum` (HSV) / `mix` |
| `df(hh)`, `df(mm)`, `df(ss)`, `df(yy/MM/dd)` | Drawn in JetBrains Mono, the seconds every second |
| `si(system,screen_brightness)`, `si(volr)`, `si(vola)`, `mi(vol)`, `si(ringer)` | `Settings.System`, `AudioManager` |
| `bi(level)`, `bi(charging)`, `bi(fullempty)`, `bi(volt)*bi(current)` | `BatteryManager` and `BatteryEstimator` |
| `si(alarmon)`, `si(alarmd)`, `tf(si(alarmd), H)` | `AlarmManager.getNextAlarmClock()` |
| `mi(title/artist/album/cover/pos/len/state)` and the music actions | `MediaSessionManager` / `MediaController` |
| Flow `wJSON` (every 15 min, Open-Meteo) | `WeatherWorker` (WorkManager) with `LocationManager` and `Geocoder` |
| Tap actions (Clock, Calendar, Poweramp, AccuWeather) | The same apps when installed, else the system's default, or what you chose |
| KWGT's background service | `LiveUpdateService` (notification listener) or `ClockService` (foreground service) |

- **Wallpaper colour.** Kustom's exact pick is not documented; the app uses Android's primary
  wallpaper colour and lightens a very dark one so it stays readable (**Look**, 60 % by default).
- **Fast charging** (green battery time). Android has no public flag for it; charging with 15 W or
  more counts as fast (**Status modules**).
- **Edit button.** In the preset it started a Kustom flow that is not in the export. Here it opens the app.
- **Hidden mode.** The panels become invisible and keep their space; the eye stays where it was at 50 % opacity.
- **Brightness icon** thresholds divide by 176 while the text divides by 255, as in the preset.
- **Wind direction** uses the preset's list (`N, NNE, NE, NEE, …`); the index wraps at 360° where the preset overflowed.
- The progress bar is 306 × 9.5 units, measured from a screenshot (the export only gives the style
  size). Texts without a size use the default of 20 units.
- **Colours** agree with the phone once its screenshot is converted from Display P3 to sRGB.

</details>

## Project layout

```
lib/                     The app (Flutter)
  src/bridge.dart        Method channel to MainActivity.kt and the models of settings
  src/store.dart         Settings and status shared by the pages
  src/pages/             Home, a page of settings, Access
  src/widgets/           Setting rows, pickers (order, apps, tap action, colour), live preview
test/                    App tests
android/app/src/main/java/red/elevated/widgetcentral/
  Settings.kt          Every setting with its texts, range and default; the app's pages are built from it
  Render.kt            Draws the panels and says where the tap areas are
  Widgets.kt           Widget providers; full and partial updates, the clock tick
  DeviceState.kt       Battery, charge time estimate, volumes, brightness, alarm, music
  Formulas.kt          The preset's formulas (uptime, battery, icons, wind, alarm colour)
  KColor.kt            Colour editing
  Weather.kt           Open-Meteo, location, the WorkManager job
  LiveUpdater.kt       Live updates and the clock ticker
  LiveUpdateService.kt Notification listener hosting LiveUpdater
  ClockService.kt      Foreground service hosting it without notification access
  Receivers.kt         Buttons, taps, vibration, system events
  MainActivity.kt      Hosts the Flutter app and answers its calls
android/app/src/main/res/layout/widget_canvas.xml   The one layout: images and tap areas
android/app/src/test/    Formula, settings and drawing tests (Robolectric)
tools/svg2vd.py          Converts the preset's SVG icons to vector drawables
```

## Credits

- Icons are from the original preset (based on Material Symbols and Bootstrap Icons).
- Font: JetBrains Mono, SIL Open Font License 1.1 (`third_party/JetBrainsMono-OFL.txt`).
- Weather: [Open-Meteo](https://open-meteo.com/).

## License

GPL-3.0-or-later, see [LICENSE](LICENSE).
