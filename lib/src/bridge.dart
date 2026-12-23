import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

/// Type of a widget setting, as declared natively in `Settings.kt`.
///
/// [choice] stores one of the setting's choices; [order] the enabled choices in their order, comma
/// separated; [action] what a tap does (`default`, `none`, `settings` or `app:` and a package); [apps]
/// package names, comma separated.
enum SettingType { bool, int, color, number, text, choice, order, action, apps }

const _types = {
  'BOOL': SettingType.bool,
  'INT': SettingType.int,
  'COLOR': SettingType.color,
  'NUMBER': SettingType.number,
  'TEXT': SettingType.text,
  'ENUM': SettingType.choice,
  'ORDER': SettingType.order,
  'ACTION': SettingType.action,
  'APPS': SettingType.apps,
};

@immutable
class Choice {
  const Choice(this.value, this.label);
  final String value;
  final String label;
}

/// One editable setting: its value, its default and how the native side wants it shown.
@immutable
class Setting {
  const Setting({
    required this.key,
    required this.type,
    required this.defaultValue,
    required this.value,
    this.min,
    this.max,
    this.cat = '',
    this.section = '',
    this.title = '',
    this.summary = '',
    this.unit = '',
    this.choices = const [],
    this.needsKey,
    this.needsValue,
    this.maxItems,
    this.display,
    this.also,
    this.unset = '',
  });

  factory Setting.fromMap(Map<Object?, Object?> m) => Setting(
        key: m['key']! as String,
        type: _types[m['type']] ?? SettingType.text,
        defaultValue: m['default']!,
        value: m['value']!,
        min: (m['min'] as num?)?.toDouble(),
        max: (m['max'] as num?)?.toDouble(),
        cat: (m['cat'] as String?) ?? '',
        section: (m['section'] as String?) ?? '',
        title: (m['title'] as String?) ?? m['key']! as String,
        summary: (m['summary'] as String?) ?? '',
        unit: (m['unit'] as String?) ?? '',
        choices: [
          for (final c in (m['choices'] as List?) ?? const [])
            Choice((c as Map)['value']! as String, c['label']! as String),
        ],
        needsKey: m['needsKey'] as String?,
        needsValue: m['needsValue'] as String?,
        maxItems: (m['maxItems'] as num?)?.toInt(),
        display: m['display'] as String?,
        also: m['also'] as String?,
        unset: (m['unset'] as String?) ?? '',
      );

  final String key;
  final SettingType type;
  final Object defaultValue;
  final Object value;
  final double? min;
  final double? max;

  /// Id of the page it is on, the heading it is under, and its texts.
  final String cat;
  final String section;
  final String title;
  final String summary;
  final String unit;
  final List<Choice> choices;

  /// Only editable while the setting [needsKey] has the value [needsValue].
  final String? needsKey;
  final String? needsValue;
  final int? maxItems;

  /// The names of the chosen apps, when the value holds package names.
  final String? display;

  /// Id of a second page it is shown on: what a tap on a panel opens is on the
  /// page of all taps and on the page of that panel.
  final String? also;

  /// What the row says while no app is chosen, or while a tap keeps its default.
  final String unset;

  bool isOn(String page) => cat == page || also == page;

  bool get isDefault => _normalize(value) == _normalize(defaultValue);

  static Object _normalize(Object v) => v is String ? v.trim().toUpperCase() : v;

  /// The entries of an [SettingType.order] or [SettingType.apps] value.
  List<String> get list => [
        for (final e in (value as String).split(','))
          if (e.trim().isNotEmpty) e.trim(),
      ];

  String labelOf(String v) {
    for (final c in choices) {
      if (c.value == v) return c.label;
    }
    return v;
  }
}

/// A page of settings.
@immutable
class Topic {
  const Topic(this.id, this.title, this.summary);
  final String id;
  final String title;
  final String summary;
}

/// An installed app that can be opened; [media] marks music players.
@immutable
class AppInfo {
  const AppInfo(this.package, this.label, {this.media = false});
  final String package;
  final String label;
  final bool media;
}

/// Who keeps the widget clock ticking every second.
enum ClockSource { listener, service, none }

/// Permissions and background state shown on the Access page.
@immutable
class Status {
  const Status({
    this.notificationAccess = false,
    this.location = false,
    this.preciseLocation = false,
    this.backgroundLocation = false,
    this.batteryUnrestricted = false,
    this.clockSource = ClockSource.none,
    this.clockTicking = false,
    this.widgets = const {},
    this.weatherLocation = '',
    this.weatherUpdated,
    this.accent,
    this.pinSupported = false,
  });

  factory Status.fromMap(Map<Object?, Object?> m) {
    final updated = (m['weatherUpdated'] as num?)?.toInt() ?? 0;
    return Status(
      notificationAccess: m['notificationAccess'] == true,
      location: m['location'] == true,
      preciseLocation: m['preciseLocation'] == true,
      backgroundLocation: m['backgroundLocation'] == true,
      batteryUnrestricted: m['batteryUnrestricted'] == true,
      clockSource: ClockSource.values.asNameMap()[m['clockSource']] ?? ClockSource.none,
      clockTicking: m['clockTicking'] == true,
      widgets: {
        for (final e in ((m['widgets'] as Map?) ?? const {}).entries) e.key as String: (e.value as num).toInt(),
      },
      weatherLocation: (m['weatherLocation'] as String?) ?? '',
      weatherUpdated: updated > 0 ? DateTime.fromMillisecondsSinceEpoch(updated) : null,
      accent: (m['accent'] as num?)?.toInt(),
      pinSupported: m['pinSupported'] == true,
    );
  }

  final bool notificationAccess;
  final bool location;
  final bool preciseLocation;
  final bool backgroundLocation;
  final bool batteryUnrestricted;
  final ClockSource clockSource;
  final bool clockTicking;
  final Map<String, int> widgets;
  final String weatherLocation;
  final DateTime? weatherUpdated;

  /// Current accent colour (wallpaper or custom), ARGB.
  final int? accent;
  final bool pinSupported;

  int get widgetCount => widgets.values.fold(0, (a, b) => a + b);
}

/// The widget kinds, matching `WidgetKind` in Kotlin.
enum WidgetKind {
  central('Widget Central', 'Everything in one widget'),
  clock('Clock', 'Clock and status modules'),
  date('Date', 'Date and next alarm'),
  music('Music', 'Now playing'),
  weather('Weather', 'Open-Meteo');

  const WidgetKind(this.label, this.description);

  final String label;
  final String description;

  String get native => name.toUpperCase();
}

/// Calls into `MainActivity.kt` over a method channel.
class CentralBridge {
  CentralBridge({MethodChannel? channel}) : _channel = channel ?? const MethodChannel(channelName) {
    _channel.setMethodCallHandler((call) async {
      switch (call.method) {
        case 'resumed':
          _resumed.add(null);
        case 'openPage':
          _pages.add(call.arguments as String);
      }
      return null;
    });
  }

  static const channelName = 'red.elevated.widgetcentral/config';

  final MethodChannel _channel;
  final _resumed = StreamController<void>.broadcast();
  final _pages = StreamController<String>.broadcast();

  /// The activity came back to the front (e.g. from a system settings screen).
  Stream<void> get resumed => _resumed.stream;

  /// A widget tap asked for a specific page ("permissions", "weather").
  Stream<String> get pageRequests => _pages.stream;

  Future<List<Setting>> settings() async {
    final list = await _channel.invokeListMethod<Object?>('getSettings') ?? const [];
    return [for (final m in list) Setting.fromMap(m! as Map<Object?, Object?>)];
  }

  Future<List<Topic>> categories() async {
    final list = await _channel.invokeListMethod<Object?>('getCategories') ?? const [];
    return [
      for (final m in list.cast<Map<Object?, Object?>>())
        Topic(m['id']! as String, m['title']! as String, (m['summary'] as String?) ?? ''),
    ];
  }

  /// Every setting that differs from its default, as JSON.
  Future<String> exportSettings() async => await _channel.invokeMethod<String>('exportSettings') ?? '';

  /// Applies an export; returns how many settings were set, or -1 when [json] is not an export.
  Future<int> importSettings(String json) async =>
      await _channel.invokeMethod<int>('importSettings', {'json': json}) ?? -1;

  /// Apps with a launcher icon, music players marked.
  Future<List<AppInfo>> apps() async {
    final list = await _channel.invokeListMethod<Object?>('listApps') ?? const [];
    return [
      for (final m in list.cast<Map<Object?, Object?>>())
        AppInfo(m['package']! as String, m['label']! as String, media: m['media'] == true),
    ];
  }

  Future<Uint8List?> appIcon(String package) => _channel.invokeMethod<Uint8List>('appIcon', {'package': package});

  /// Stores [value]; returns false when the native side rejected it as invalid.
  Future<bool> set(String key, Object value) async =>
      await _channel.invokeMethod<bool>('setSetting', {'key': key, 'value': value}) ?? false;

  Future<void> reset(String key) => _channel.invokeMethod<void>('resetSetting', {'key': key});

  Future<void> resetAll() => _channel.invokeMethod<void>('resetAll');

  Future<Status> status() async =>
      Status.fromMap(await _channel.invokeMapMethod<Object?, Object?>('getStatus') ?? const {});

  Future<String?> launchPage() => _channel.invokeMethod<String>('getLaunchPage');

  /// PNG of [kind] rendered natively at [width] x [height] logical pixels.
  Future<Uint8List?> preview(WidgetKind kind, double width, double height) => _channel
      .invokeMethod<Uint8List>('renderPreview', {'kind': kind.native, 'width': width, 'height': height});

  Future<void> openNotificationAccess() => _channel.invokeMethod<void>('openNotificationAccess');

  Future<bool> requestLocation() async => await _channel.invokeMethod<bool>('requestLocation') ?? false;

  Future<bool> requestBackgroundLocation() async =>
      await _channel.invokeMethod<bool>('requestBackgroundLocation') ?? false;

  Future<void> requestBatteryExemption() => _channel.invokeMethod<void>('requestBatteryExemption');

  Future<void> openAppSettings() => _channel.invokeMethod<void>('openAppSettings');

  Future<void> refreshWeather() => _channel.invokeMethod<void>('refreshWeather');

  Future<bool> pinWidget(WidgetKind kind) async =>
      await _channel.invokeMethod<bool>('pinWidget', {'kind': kind.native}) ?? false;
}
