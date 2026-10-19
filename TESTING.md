# Testing in the Android Studio emulator

This is a checklist for running the app in an Android Studio Virtual Device (AVD) and checking it
against the original KWGT preset. Most steps can be run with `scripts/emulator-test.sh`.

## 1. Prepare the emulator

1. Open Android Studio → **Open** → select this repository folder. Wait for the Gradle sync.
2. **Tools → Device Manager → Create Virtual Device**
   - Phone: *Pixel 7* or similar (1080 × 2400)
   - System image: **API 35, "Google Play"** or "Google APIs" (x86_64 or arm64 to match your machine).
     The app needs API 31 or newer. Google images include the Clock app and Chrome, which the alarm and music tests use.
3. Start the AVD.

## 2. Install

Use either of these:

- In Android Studio, select the `app` run configuration and press **Run ▶**. The settings screen opens.
- Or from a terminal: `./scripts/emulator-test.sh install`. This builds and runs `adb install -r`.
- Or without building: drag **`dist/central-debug.apk`** onto the emulator window, or run `adb install -r dist/central-debug.apk`.
  This is a prebuilt debug APK of this commit.

## 3. Grant access and add the widget

```bash
./scripts/emulator-test.sh setup     # notification access, location, a GPS fix, first weather fetch
```

Or do it by hand in the app: tap **Notification access** → enable *Central*, then tap **Location** → allow.

To add the widget: long-press an empty spot on the home screen → **Widgets** → **Central** → drag
**Central (all panels)** onto the home screen and resize it to about 4 × 7 cells. You can also add the
single-panel widgets (Clock, Date & alarm, Music, Weather) to check them on their own.

## 4. Scenarios

Run `./scripts/emulator-test.sh scenarios`. It steps through the cases below and waits for Enter
between them so you can look at the widget. `./scripts/emulator-test.sh shot NAME` saves a screenshot to `screenshots/NAME.png`.

| # | What to do | Expected |
|---|---|---|
| 1 | Just watch | `hh:mm:ss` ticks every second. Hours are 12 h (`hh`) unless *24-hour clock* is on. Colours: hh 70 % saturation, mm 50 %, ss 30 %, colons almost grey |
| 2 | `dumpsys battery set level 42` + `unplug` | Battery icon `battery_3_dn`. Time shows `--` until a 1 % drop is seen (estimate). |
| 3 | `dumpsys battery set ac 1` + `set status 2` | Icon `battery_3_up`. Time to full when Android provides it. |
| 4 | `dumpsys battery set level 100` | Full battery icon |
| 5 | Brightness: `settings put system screen_brightness 64` (mode 0) | `25%`, icon `brightness_1` (preset thresholds use /176). Auto mode (`screen_brightness_mode 1`) → auto icon |
| 6 | Media volume 0 / 5 / 10 / 15 (`cmd media_session volume --stream 3 --set N`) | Speaker icon 0/1/2/3 bars. Percentage = index ÷ max |
| 7 | Ringer: volume panel → vibrate / mute | Ring icon `ring_1` / `ring_0` |
| 8 | Alarm: set one ≥ 8 h ahead, then one < 6 h ahead | Date panel widens to 540, alarm shows `hh:mm AM/PM`. Colour is accent (≥ 8 h), orange mix (≥ 6 h) or red mix (< 6 h) |
| 9 | No alarm | Date panel shrinks to 280 and shows only `yy/MM/dd` |
| 10 | Music: in Chrome play any audio/video (e.g. a YouTube video), or install a player | Title/artist/album, cover, position ticking each second, progress bar. Prev/play/next buttons control the player. Tap the panel → opens the player |
| 11 | Stop music / swipe the player away | "No Music Playing", music-note placeholder, `00:00` |
| 12 | Weather: `adb emu geo fix 17.1077 48.1486` then the ↻ button | Location name `Bratislava, SK` (geocoder), temperature, feels-like, rain/cloud/humidity/wind/gusts/direction |
| 13 | Eye button | Clock/Date/Music/Weather disappear and keep their space. Extra shrinks to the eye at 50 % alpha. Tap again → back |
| 14 | Pencil button | Settings open. Change radius/stroke/colours/sizes → widget updates immediately |
| 15 | Change wallpaper (accent from wallpaper on) | All accent colours follow the new wallpaper |
| 16 | Resize the widget | Everything scales together and keeps the proportions |
| 17 | Rotate to landscape | Re-scales to the landscape size |
| 18 | Taps: clock panel, date, alarm, weather | Clock app, calendar app (or the default), clock app, AccuWeather if installed, otherwise Settings |
| 19 | Revoke notification access and repeat 2 / 6 | Updates arrive only on taps, alarm/time changes and the 30-min refresh (this is expected). The music panel says "Tap to enable music (notification access)" and opens Settings |

Reset everything with `./scripts/emulator-test.sh reset`.

## 5. Without an emulator

`./gradlew testDebugUnitTest` runs:

- `FormulasTest`: the Kustom formulas (uptime, battery, wind, media time, alarm colour, weather icons)
- `RenderPreviewTest`: checks that the light partial update applies on top of a full layout, checks the no-access music hint, and renders all widget variants with Robolectric native graphics into `app/build/previews/*.png` (playing + alarm, stopped + no alarm, hidden, smaller size, each single panel)

## 6. Things worth reporting

- Fonts or icons not showing in your launcher (some third-party launchers handle `RemoteViews` differently)
- Battery current sign. Some devices report charging current as negative, which turns the time text red. The preset had the same behaviour.
- The widget not updating after the phone has been idle for a long time (OEM battery savers can kill the notification listener)
