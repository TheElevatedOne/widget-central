import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

/// Type of a widget setting, as declared natively in `Prefs.kt`.
enum SettingType { bool, int, color, number, text }

/// One editable setting with its current value and the preset's default.
@immutable
class Setting {
  const Setting({
    required this.key,
    required this.type,
    required this.defaultValue,
    required this.value,
    this.min,
    this.max,
  });

  factory Setting.fromMap(Map<Object?, Object?> m) => Setting(
        key: m['key']! as String,
        type: SettingType.values.byName((m['type']! as String).toLowerCase()),
        defaultValue: m['default']!,
        value: m['value']!,
        min: (m['min'] as num?)?.toDouble(),
        max: (m['max'] as num?)?.toDouble(),
      );

  final String key;
  final SettingType type;
  final Object defaultValue;
  final Object value;
  final double? min;
  final double? max;

  bool get isDefault => _normalize(value) == _normalize(defaultValue);

  static Object _normalize(Object v) => v is String ? v.trim().toUpperCase() : v;

  Setting withValue(Object v) =>
      Setting(key: key, type: type, defaultValue: defaultValue, value: v, min: min, max: max);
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
  central('Central', 'All panels'),
  clock('Clock', 'Clock & stats'),
  date('Date', 'Date & alarm'),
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

  static const channelName = 'ovh.elevated.central/config';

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
