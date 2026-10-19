# Testing in the Android Studio emulator

This is a checklist for running the app in an Android Studio Virtual Device (AVD) and checking it
against the original KWGT preset. Most steps can be run with `scripts/emulator-test.sh`.

## 1. Prepare the emulator

1. Open Android Studio (with the Flutter plugin) → **Open** → select this repository folder. Wait for the sync.
2. **Tools → Device Manager → Create Virtual Device**
   - Phone: *Pixel 7* or similar (1080 × 2400)
   - System image: **API 36 (Android 16), "Google Play"** or "Google APIs" (x86_64 or arm64 to match your machine).
     The app needs API 31 or newer and targets 36. Google images include the Clock app and Chrome, which the alarm and music tests use.
3. Start the AVD.

## 2. Install

Use either of these:

- In Android Studio, select the `main.dart` run configuration and press **Run ▶**, or run `flutter run`. The configuration app opens.
- Or from a terminal: `./scripts/emulator-test.sh install`. This builds a release APK and runs `adb install -r`.
- Or without building: drag **`dist/central.apk`** onto the emulator window, or run `adb install -r dist/central.apk`.
  This is a prebuilt release APK of this commit (signed with the debug key).

## 3. Grant access and add the widget

```bash
./scripts/emulator-test.sh setup     # notification access, location, a GPS fix, first weather fetch
```

Or do it by hand in the app's **Access** tab: *Notification access* → enable *Central*, *Unrestricted
battery use* → Allow, *Location* → allow.

To add the widget: in the app tap the add-to-home-screen button (top right) → **Central**, or long-press an
empty spot on the home screen → **Widgets** → **Central** → drag **Central (all panels)** onto the home
screen. Make it as large as the home screen allows (4 × 5 on a Pixel 7 emulator). You can also add the
single-panel widgets (Clock, Date & alarm, Music, Weather) to check them on their own.

## 4. Scenarios

Run `./scripts/emulator-test.sh scenarios`. It steps through the cases below and waits for Enter
between them so you can look at the widget. `./scripts/emulator-test.sh shot NAME` saves a screenshot to `screenshots/NAME.png`.

| # | What to do | Expected |
|---|---|---|
| 1 | Just watch | `hh:mm:ss` ticks every second, all text in JetBrains Mono. Hours are 12 h (`hh`) unless *24-hour clock* is on. Colours: hh 70 % saturation, mm 50 %, ss 30 %, colons almost grey. The whole widget is visible, including the eye button |
| 2 | `dumpsys battery set level 42` + `unplug` | Battery icon `battery_3_dn`. Time shows `--` until a 1 % drop is seen (estimate). |
| 3 | `dumpsys battery set ac 1` + `set status 2` | Icon `battery_3_up`. Time to full when Android provides it. |
| 4 | `dumpsys battery set level 100` | Full battery icon |
| 5 | Brightness: `settings put system screen_brightness 64` (mode 0) | `25%`, icon `brightness_1` (preset thresholds use /176). Auto mode (`screen_brightness_mode 1`) → auto icon |
| 6 | Media volume 0 / 5 / 10 / 15 (volume keys; `cmd media_session volume --set` is ignored by recent images) | Speaker icon 0/1/2/3 bars. Percentage = index ÷ max |
| 7 | Ringer: volume panel → vibrate / mute | Ring icon `ring_1` / `ring_0` |
| 8 | Alarm: set one ≥ 8 h ahead, then one < 6 h ahead | Date panel widens to 540, alarm shows `hh:mm AM/PM`. Colour is accent (≥ 8 h), orange mix (≥ 6 h) or red mix (< 6 h) |
| 9 | No alarm | Date panel shrinks to 280 and shows only `yy/MM/dd` |
| 10 | Music: in Chrome play any audio/video (e.g. a YouTube video), or install a player | Title/artist/album, cover, position ticking each second, progress bar. Prev/play/next buttons control the player. Tap the panel → opens the player |
| 11 | Stop music / swipe the player away | "No Music Playing", music-note placeholder, `00:00` |
| 12 | Weather: `adb emu geo fix 17.1077 48.1486` then the ↻ button | Location name `Bratislava, SK` (geocoder), temperature, feels-like, rain/cloud/humidity/wind/gusts/direction |
| 13 | Eye button | Clock/Date/Music/Weather disappear and keep their space. Extra shrinks to the eye at 50 % alpha. Tap again → back |
| 14 | Pencil button | The configuration app opens. Change radius/stroke/colours/sizes → preview and widget update immediately |
| 15 | Change wallpaper (accent from wallpaper on) | All accent colours follow the new wallpaper |
| 16 | Resize the widget | Everything scales together and keeps the proportions |
| 17 | Rotate to landscape | Re-scales to the landscape size |
| 18 | Taps: clock panel, date, alarm, weather | Clock app, calendar app (or the default), clock app, AccuWeather if installed, otherwise the app's Weather tab |
| 19 | Revoke notification access and repeat 2 / 6 | `ClockService` takes over (silent *Live clock* notification): the clock still ticks and battery/volume still update. The music panel says "Tap to enable music (notification access)" and opens the app's Access tab |
| 20 | Without notification access: `adb shell dumpsys activity services ovh.elevated.central` | `ClockService` is listed with `isForeground=true`. With access granted only `LiveUpdateService` is listed |
| 21 | App: Globals tab | Every preset global with its default (`bg_color #C1000000`, `sep_bar #35FFFFFF`, `r_radius 40`, `r_stroke 6`, `ct_size 100`, `dt_size 45`). Changed rows get a dot and a reset button; the reset-all button restores everything |
| 22 | Reboot the emulator (`adb reboot`) | After unlocking, the clock ticks again without opening the app |

Reset everything with `./scripts/emulator-test.sh reset`.

## 5. Without an emulator

`flutter test` runs the configuration app tests (settings list, editing, reset, Access page) against a fake
native side.

`cd android && ./gradlew :app:testDebugUnitTest` runs:

- `FormulasTest`: the Kustom formulas (uptime, battery, wind, media time, alarm colour, weather icons)
- `RenderPreviewTest`: checks that the light partial update and the 1 s clock update apply on top of a full layout, the fit margin, the no-access music hint, and renders all widget variants with Robolectric native graphics into `android/app/build/previews/*.png` (playing + alarm, stopped + no alarm, hidden, smaller size, each single panel)

## 6. Things worth reporting

- The bottom row cut off, or a large gap around the widget, in your launcher: note the launcher and the *Fit margin* value that works (Clock tab)
- Icons not showing in your launcher (some third-party launchers handle `RemoteViews` differently)
- Battery current sign. Some devices report charging current as negative, which turns the time text red. The preset had the same behaviour.
- The clock stopping after the phone has been idle for a long time (OEM battery savers can kill the notification listener and the clock service; *Unrestricted battery use* should prevent it)
