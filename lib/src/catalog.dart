import 'package:flutter/material.dart';

/// Which tab a setting is shown on.
enum Section { globals, clock, weather }

/// Presentation of a setting (the values and defaults come from the native side).
class SettingInfo {
  const SettingInfo(this.section, this.title, this.description, this.icon, {this.kustom, this.unit = ''});

  final Section section;
  final String title;
  final String description;
  final IconData icon;

  /// Name of the global in the original KWGT preset, if it has one.
  final String? kustom;
  final String unit;
}

/// In the order of the preset's Globals list, then the app's own options.
const catalog = <String, SettingInfo>{
  'accent_from_wallpaper': SettingInfo(
    Section.globals, 'Accent from wallpaper', 'accent = \$si(wpcolor1)\$, the wallpaper\'s primary colour',
    Icons.wallpaper_outlined, kustom: 'accent'),
  'accent_color': SettingInfo(
    Section.globals, 'Accent colour', 'Used when the accent does not follow the wallpaper',
    Icons.palette_outlined, kustom: 'accent'),
  'bg_color': SettingInfo(
    Section.globals, 'Panel background', 'Fill of every panel', Icons.format_color_fill, kustom: 'bg_color'),
  'sep_bar': SettingInfo(
    Section.globals, 'Separators & bars', 'Separator lines, pills and the progress track', Icons.horizontal_rule,
    kustom: 'sep_bar'),
  'r_radius': SettingInfo(
    Section.globals, 'Corner radius', 'Panel corners, in preset units', Icons.rounded_corner, kustom: 'r_radius'),
  'r_stroke': SettingInfo(
    Section.globals, 'Border width', 'Panel outline, in preset units', Icons.border_style, kustom: 'r_stroke'),
  'ct_size': SettingInfo(
    Section.globals, 'Clock text size', 'hh:mm:ss', Icons.format_size, kustom: 'ct_size'),
  'dt_size': SettingInfo(
    Section.globals, 'Date text size', 'yy/MM/dd and the alarm', Icons.text_fields, kustom: 'dt_size'),
  'opacity': SettingInfo(
    Section.globals, 'Show panels', 'Same as the eye button on the widget', Icons.visibility_outlined,
    kustom: 'opacity'),
  'clock_24h': SettingInfo(
    Section.clock, '24-hour clock', 'The preset uses df(hh), a 12-hour clock', Icons.schedule),
  'live_clock': SettingInfo(
    Section.clock, 'Tick every second', 'Off: the clock is redrawn once a minute (saves battery)',
    Icons.timer_outlined),
  'fit_margin': SettingInfo(
    Section.clock, 'Fit margin', 'Share of the launcher-reported size the widget is fitted into. '
        'Lower it if the bottom row is cut off (some launchers report more space than they give).',
    Icons.fit_screen_outlined, unit: '%'),
  'use_device_location': SettingInfo(
    Section.weather, 'Use device location', 'Falls back to the manual location below without a fix',
    Icons.my_location),
  'manual_lat': SettingInfo(Section.weather, 'Latitude', 'Manual location, −90 … 90', Icons.south),
  'manual_lon': SettingInfo(Section.weather, 'Longitude', 'Manual location, −180 … 180', Icons.east),
  'manual_name': SettingInfo(
    Section.weather, 'Location name', 'Shown instead of the geocoded name', Icons.label_outline),
};
