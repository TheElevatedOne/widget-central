import 'package:central/main.dart';
import 'package:central/src/bridge.dart';
import 'package:central/src/colors.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';

/// Stands in for MainActivity.kt: keeps settings in memory and records every call.
class FakeNative {
  FakeNative({Map<String, Object?>? status, this.launchPage}) : status = status ?? {};

  final calls = <MethodCall>[];
  final Map<String, Object?> status;
  final String? launchPage;

  final values = <String, Object>{};

  static const defaults = <String, List<Object?>>{
    // key: [type, default, min, max]
    'accent_from_wallpaper': ['BOOL', true, null, null],
    'accent_color': ['COLOR', '#FFB85744', null, null],
    'bg_color': ['COLOR', '#C1000000', null, null],
    'sep_bar': ['COLOR', '#35FFFFFF', null, null],
    'r_radius': ['INT', 40, 0.0, 50.0],
    'r_stroke': ['INT', 6, 0.0, 10.0],
    'ct_size': ['INT', 100, 40.0, 140.0],
    'dt_size': ['INT', 45, 20.0, 70.0],
    'clock_24h': ['BOOL', false, null, null],
    'opacity': ['BOOL', true, null, null],
    'fit_margin': ['INT', 94, 50.0, 100.0],
    'live_clock': ['BOOL', true, null, null],
    'use_device_location': ['BOOL', true, null, null],
    'manual_lat': ['NUMBER', '', -90.0, 90.0],
    'manual_lon': ['NUMBER', '', -180.0, 180.0],
    'manual_name': ['TEXT', '', null, null],
  };

  Future<Object?> handle(MethodCall call) async {
    calls.add(call);
    final args = call.arguments as Map<Object?, Object?>?;
    switch (call.method) {
      case 'getSettings':
        return [
          for (final e in defaults.entries)
            {
              'key': e.key,
              'type': e.value[0],
              'default': e.value[1],
              'value': values[e.key] ?? e.value[1],
              'min': e.value[2],
              'max': e.value[3],
            },
        ];
      case 'setSetting':
        values[args!['key']! as String] = args['value']!;
        return true;
      case 'resetSetting':
        values.remove(args!['key']);
        return null;
      case 'resetAll':
        values.clear();
        return null;
      case 'getStatus':
        return status;
      case 'getLaunchPage':
        return launchPage;
      case 'renderPreview':
        return null;
    }
    return null;
  }
}

Future<FakeNative> pumpApp(WidgetTester tester, {Map<String, Object?>? status, String? launchPage}) async {
  final native = FakeNative(status: status, launchPage: launchPage);
  const channel = MethodChannel(CentralBridge.channelName);
  tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(channel, native.handle);
  addTearDown(() => tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(channel, null));
  await tester.binding.setSurfaceSize(const Size(420, 2400));
  addTearDown(() => tester.binding.setSurfaceSize(null));
  await tester.pumpWidget(CentralApp(bridge: CentralBridge(channel: channel)));
  await tester.pump();
  await tester.pump(const Duration(milliseconds: 400));
  return native;
}

/// Removes the app so the preview's 1 s timer is cancelled before the test ends.
Future<void> unmount(WidgetTester tester) => tester.pumpWidget(const SizedBox());

void main() {
  group('colours', () {
    test('parse the formats KColor.parse accepts', () {
      expect(parseHexColor('#C1000000'), const Color(0xC1000000));
      expect(parseHexColor('b85744'), const Color(0xFFB85744));
      expect(parseHexColor('#12345'), isNull);
      expect(parseHexColor('#GG000000'), isNull);
    });

    test('format as #AARRGGBB', () {
      expect(toHexColor(const Color(0x35FFFFFF)), '#35FFFFFF');
      expect(toHexColor(const Color(0xFF0000AA)), '#FF0000AA');
    });
  });

  test('a setting is default regardless of hex case', () {
    final s = Setting.fromMap(const {'key': 'bg_color', 'type': 'COLOR', 'default': '#C1000000', 'value': '#c1000000'});
    expect(s.type, SettingType.color);
    expect(s.isDefault, isTrue);
    expect(s.withValue('#FF000000').isDefault, isFalse);
  });

  testWidgets('shows the preset globals with their defaults', (tester) async {
    await pumpApp(tester);
    expect(find.text('Panel background'), findsOneWidget);
    expect(find.text('bg_color'), findsOneWidget);
    expect(find.text('#C1000000'), findsOneWidget);
    expect(find.text('40'), findsOneWidget); // r_radius
    expect(find.byKey(const Key('modified')), findsNothing);
    await unmount(tester);
  });

  testWidgets('toggling a switch stores it and marks it modified', (tester) async {
    final native = await pumpApp(tester);
    await tester.tap(find.descendant(of: find.byKey(const Key('setting_opacity')), matching: find.byType(Switch)));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 100));

    final set = native.calls.lastWhere((c) => c.method == 'setSetting');
    expect(set.arguments, {'key': 'opacity', 'value': false});
    expect(find.byKey(const Key('modified')), findsOneWidget);

    // One-tap reset back to the preset default.
    await tester.tap(find.descendant(of: find.byKey(const Key('setting_opacity')), matching: find.byIcon(Icons.restart_alt)));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 100));
    expect(native.calls.last.method, isNot('setSetting'));
    expect(native.calls.any((c) => c.method == 'resetSetting' && (c.arguments as Map)['key'] == 'opacity'), isTrue);
    expect(find.byKey(const Key('modified')), findsNothing);
    await unmount(tester);
  });

  testWidgets('custom accent is disabled while it follows the wallpaper', (tester) async {
    await pumpApp(tester);
    final tile = tester.widget<ListTile>(
      find.descendant(of: find.byKey(const Key('setting_accent_color')), matching: find.byType(ListTile)),
    );
    expect(tile.enabled, isFalse);
    await unmount(tester);
  });

  testWidgets('number sheet edits a global', (tester) async {
    final native = await pumpApp(tester);
    await tester.tap(find.text('Corner radius'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 500)); // sheet animation
    await tester.tap(find.byIcon(Icons.add));
    await tester.pump();
    expect(find.text('41'), findsWidgets);
    await tester.tap(find.text('Apply'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 400));
    expect(native.values['r_radius'], 41);
    await unmount(tester);
  });

  testWidgets('reset all asks first, then resets', (tester) async {
    final native = await pumpApp(tester);
    native.values['r_stroke'] = 3;
    await tester.tap(find.byKey(const Key('reset_all')));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 300));
    expect(find.text('Reset everything?'), findsOneWidget);
    await tester.tap(find.widgetWithText(FilledButton, 'Reset'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 300));
    expect(native.calls.any((c) => c.method == 'resetAll'), isTrue);
    expect(native.values, isEmpty);
    await unmount(tester);
  });

  testWidgets('a widget tap can open the Access page; status is shown', (tester) async {
    final native = await pumpApp(
      tester,
      launchPage: 'permissions',
      status: {'notificationAccess': false, 'location': true, 'batteryUnrestricted': true, 'clockSource': 'service',
        'widgets': {'CENTRAL': 1}},
    );
    await tester.pump(const Duration(milliseconds: 600));
    expect(find.text('Clock is live'), findsOneWidget);
    expect(find.text('Granted'), findsNWidgets(2)); // location + battery
    await tester.tap(find.descendant(of: find.byKey(const Key('perm_notifications')), matching: find.text('Open settings')));
    await tester.pump();
    expect(native.calls.any((c) => c.method == 'openNotificationAccess'), isTrue);
    await unmount(tester);
  });

  testWidgets('warns when the clock cannot run', (tester) async {
    await pumpApp(tester, launchPage: 'permissions', status: {'clockSource': 'none', 'widgets': {'CENTRAL': 1}});
    await tester.pump(const Duration(milliseconds: 600));
    expect(find.text('Clock is not running'), findsOneWidget);
    await unmount(tester);
  });
}
