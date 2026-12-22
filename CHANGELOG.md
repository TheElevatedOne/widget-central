# Changelog

## 0.0.1

The first version in the F-Droid repository at droid.elevated.red.

- **One widget for everything**: clock with status modules, date and next alarm, music, weather and three
  buttons, drawn by the app itself. Each panel is also a widget of its own.
- **69 settings on nine pages**, with the widget shown above every page: colours, transparency, borders,
  corners, line thickness, font, panel and button order, sizes.
- **Clock**: 12 or 24 hours or as the phone is set, seconds, leading zero.
- **17 status modules**, up to 12 at once, in any order: brightness, uptime, battery time, level, charge or
  discharge rate in mA, power, temperature and voltage, five volumes, memory, free storage, connection,
  time until the alarm.
- **Music** from any player or only from the apps you choose; the buttons then control only those.
- **Taps**: choose which app a tap on the clock, date, alarm, music and weather opens. Every tap vibrates.
- **Charge time** is measured by the widget when Android's estimate is far off, as with some fast chargers.
- **Weather**: phone location or a fixed place, units, refresh interval, ten values to choose from.
- Settings can be copied to the clipboard and pasted back.
- The app id is now `red.elevated.widgetcentral`. Android sees a new app: it does not update an older
  Central or Widget Central (`ovh.elevated.central`), so uninstall that one and add the widget again.
- Release APKs are signed with the project's own key, so from this version on every release installs over
  the one before.
