# Testing in the Android Studio emulator

This is a checklist for running Widget Central in an Android Studio Virtual Device (AVD). Most steps
can be run with `scripts/emulator-test.sh`.

## 1. Prepare the emulator

1. Open Android Studio (with the Flutter plugin) → **Open** → select this repository folder. Wait for the sync.
2. **Tools → Device Manager → Create Virtual Device**
   - Phone: *Pixel 7* or similar (1080 × 2400)
   - System image: **API 36 (Android 16), "Google Play"** or "Google APIs" (x86_64 or arm64 to match your machine).
     The app needs API 31 or newer and targets 36. Google images include the Clock app and Chrome, which the alarm and music tests use.
3. Start the AVD. Without a window: `emulator -avd NAME -no-window -gpu host`. With
   `-gpu swiftshader_indirect` emulator 37.2 crashed as soon as the app opened a page of settings.

## 2. Install

Use either of these:

- In Android Studio, select the `main.dart` run configuration and press **Run ▶**, or run `flutter run`. The configuration app opens.
- Or from a terminal: `./scripts/emulator-test.sh install`. This builds a release APK and runs `adb install -r`.
- Or without building: download the APK of the latest [release](../../releases), then drag it onto the
  emulator window or run `adb install -r widget-central-<version>.apk`.

## 3. Grant access and add the widget

```bash
./scripts/emulator-test.sh setup     # notification access, location, a GPS fix, first weather fetch
```

Or do it by hand in the app under **Access and background**: *Notification access* → enable
*Widget Central*, *Unrestricted battery use* → Allow, *Location* → allow.

To add the widget: in the app tap the add-to-home-screen button (top right) → **Widget Central**, or
long-press an empty spot on the home screen → **Widgets** → **Widget Central**. Make it as large as the
home screen allows (4 × 5 on a Pixel 7 emulator). You can also add the single-panel widgets (Clock and
status, Date and alarm, Music, Weather) to check them on their own.

## 4. Scenarios

Run `./scripts/emulator-test.sh scenarios`. It steps through the cases below and waits for Enter
between them so you can look at the widget. `./scripts/emulator-test.sh shot NAME` saves a screenshot to `screenshots/NAME.png`.

| # | What to do | Expected |
|---|---|---|
| 1 | Just watch | `hh:mm:ss` ticks every second, all text in JetBrains Mono. Hours follow the phone's 12/24 h setting unless **Clock → Hours** says otherwise; changing it there changes the widget at once. Colours: hh 70 % saturation, mm 50 %, ss 30 %, colons almost grey. The whole widget is visible, including the eye button |
| 2 | `dumpsys battery set level 42` + `unplug` | Battery icon `battery_3_dn`. Time left from the charge counter and current, then from the falling level once it moved by 2 % (`--` if the phone reports neither). The emulator's counter is tiny, so it shows seconds. |
| 3 | `adb emu power ac on`, `power status charging`, then raise `power capacity` by 1 every 20 s | Icon `battery_3_up`. After 2 % the time to full follows the measured rate (about 13 min from 62 %). |
| 4 | `adb emu power capacity 100` | Full battery icon and `Full` |
| 5 | Brightness: `settings put system screen_brightness 64` (mode 0) | `25%`, icon `brightness_1` (preset thresholds use /176). Auto mode (`screen_brightness_mode 1`) → auto icon |
| 6 | Media volume 0 / 5 / 10 / 15 (volume keys; `cmd media_session volume --set` is ignored by recent images) | Speaker icon 0/1/2/3 bars. Percentage = index ÷ max |
| 7 | Ringer: volume panel → vibrate / mute | Ring icon `ring_1` / `ring_0` |
| 8 | Alarm: set one ≥ 8 h ahead, then one < 6 h ahead | Date panel widens to 540, alarm shows `hh:mm AM/PM`. Colour is accent (≥ 8 h), orange mix (≥ 6 h) or red mix (< 6 h) |
| 9 | No alarm | Date panel shrinks to 280 and shows only `yy/MM/dd` |
| 10 | Music: in Chrome play any audio/video, or install a player | Title/artist/album, cover, position ticking each second, progress bar. Prev/play/next buttons control the player. Tap the panel → opens the player |
| 10b | **Music → Preferred music player**, choose another app than the one playing, then the playing one; leave the list with Done and with the back gesture | "No Music Playing" while the playing app is not chosen; its track once it is. The buttons and the tap only reach the chosen apps |
| 11 | Stop music / swipe the player away | "No Music Playing", music-note placeholder, `00:00` |
| 12 | Weather: `adb emu geo fix 17.1077 48.1486` then the ↻ button | Location name `Bratislava, SK` (geocoder), temperature, feels-like, rain/cloud/humidity/wind/gusts/direction |
| 13 | Eye button | Clock/Date/Music/Weather disappear and keep their space. Only the eye stays, at 50 % opacity and exactly where it was. Tap again → back |
| 14 | Pencil button | The app opens. Change radius/stroke/colours/sizes → preview and widget update immediately |
| 14b | Any button on the widget | A short vibration (`adb shell dumpsys vibrator_manager` lists it with `red.elevated.widgetcentral`) |
| 15 | Change wallpaper (accent from wallpaper on) | All accent colours follow the new wallpaper |
| 16 | Resize the widget | Everything scales together and keeps the proportions |
| 17 | Rotate to landscape | Re-scales to the landscape size |
| 18 | Taps: clock panel, date, alarm, weather | Clock app, calendar app (or the default), clock app, AccuWeather if installed, otherwise the app's Weather page |
| 18b | **Date and alarm → Tap on the date opens → An app I choose**, then **Nothing** (the same row is under **Taps and vibration**) | The date opens that app; with Nothing the tap does nothing |
| 19 | Revoke notification access and repeat 2 / 6 | `ClockService` takes over (silent *Live clock* notification): the clock still ticks and battery/volume still update. The music panel says "Tap to enable music (notification access)" and opens the app's Access tab |
| 20 | Without notification access: `adb shell dumpsys activity services red.elevated.widgetcentral` | `ClockService` is listed with `isForeground=true`. With access granted only `LiveUpdateService` is listed |
| 21 | App: every page | The preset's globals keep their defaults (panel background `#C1000000`, lines `#35FFFFFF`, corner radius 40, border width 6, clock size 100, date size 45). A changed row gets an arrow that puts its default back; **⋮ → Reset everything** restores all |
| 21b | **Status modules → Modules and their order** | Switch modules on and off and drag them; the picture above and the widget follow. A thirteenth is refused |
| 22 | Reboot the emulator (`adb reboot`) | After unlocking, the clock ticks again without opening the app |

Reset everything with `./scripts/emulator-test.sh reset`.

## 5. Without an emulator

`flutter test` runs the app tests (pages, every kind of setting, pickers, reset) against a fake
native side.

`cd android && ./gradlew :app:testDebugUnitTest` runs:

- `FormulasTest`: the Kustom formulas (uptime, battery, wind, media time, alarm colour, weather icons)
- `SettingsTest`: defaults are valid, invalid values are refused, copy and paste of settings, the charge time estimate
- `RenderTest`: the layout of the preset is kept, the 12/24 h choice, the eye and the button icons stay
  where they are, modules and panels can be switched and reordered, taps follow the settings, the
  layout applies as `RemoteViews`; it also renders all variants with Robolectric native graphics into
  `android/app/build/previews/`

## 6. Things worth reporting

- The bottom row cut off, or a large gap around the widget, in your launcher: note the launcher and the *Fit margin* value that works (**Layout**)
- Icons not showing in your launcher (some third-party launchers handle `RemoteViews` differently)
- A wrong charge rate or power: note the phone and what **Status modules → The phone reports current in** fixes it
- A charge time that is far off: note the phone, the charger and what **Charge time from** shows for each choice
- The clock stopping after the phone has been idle for a long time (OEM battery savers can kill the notification listener and the clock service; *Unrestricted battery use* should prevent it)
