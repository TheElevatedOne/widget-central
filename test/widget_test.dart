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

  /// A few settings of every type, described the way `MainActivity.describe` does.
  static final settings = <Map<String, Object?>>[
    {'key': 'accent_from_wallpaper', 'type': 'BOOL', 'default': true, 'cat': 'LOOK', 'section': 'Accent', 'title': 'Accent from wallpaper'},
    {
      'key': 'accent_color', 'type': 'COLOR', 'default': '#FFB85744', 'cat': 'LOOK', 'section': 'Accent', 'title': 'Accent colour',
      'needsKey': 'accent_from_wallpaper', 'needsValue': 'false',
    },
    {'key': 'r_radius', 'type': 'INT', 'default': 40, 'min': 0.0, 'max': 80.0, 'cat': 'LOOK', 'section': 'Panels', 'title': 'Corner radius'},
    {
      'key': 'tap_clock', 'type': 'ACTION', 'default': 'default', 'cat': 'TAPS', 'also': 'CLOCK', 'section': 'Tap',
      'title': 'Tap on the clock opens', 'unset': 'Clock app',
    },
    {
      'key': 'clock_format', 'type': 'ENUM', 'default': 'system', 'cat': 'CLOCK', 'title': 'Hours',
      'choices': [
        {'value': 'system', 'label': 'As the phone is set'},
        {'value': '24', 'label': '24 hours'},
        {'value': '12', 'label': '12 hours'},
      ],
    },
    {'key': 'clock_seconds', 'type': 'BOOL', 'default': true, 'cat': 'CLOCK', 'title': 'Seconds'},
    {
      'key': 'stats', 'type': 'ORDER', 'default': 'brightness,uptime', 'cat': 'STATS', 'title': 'Modules', 'maxItems': 3,
      'summary': 'Three to a row',
      'choices': [
        {'value': 'brightness', 'label': 'Screen brightness'},
        {'value': 'uptime', 'label': 'Time since restart'},
        {'value': 'ram', 'label': 'Memory in use'},
        {'value': 'storage', 'label': 'Free storage'},
      ],
    },
    {
      'key': 'media_apps', 'type': 'APPS', 'default': '', 'cat': 'MUSIC', 'section': 'Player', 'title': 'Preferred music player',
      'summary': 'Only the players chosen here are shown', 'unset': 'Any app that plays',
    },
    {
      'key': 'tap_music', 'type': 'ACTION', 'default': 'default', 'cat': 'TAPS', 'also': 'MUSIC', 'section': 'Tap',
      'title': 'Tap on the music panel opens', 'unset': 'The player', 'summary': 'The app that plays, else your preferred player',
    },
    {'key': 'manual_name', 'type': 'TEXT', 'default': '', 'cat': 'WEATHER', 'section': 'Place', 'title': 'Name of the place'},
  ];

  static const categories = [
    {'id': 'LOOK', 'title': 'Look', 'summary': 'Colours, borders, corners'},
    {'id': 'CLOCK', 'title': 'Clock', 'summary': '12 or 24 hours'},
    {'id': 'STATS', 'title': 'Status modules', 'summary': 'The readouts under the clock'},
    {'id': 'MUSIC', 'title': 'Music', 'summary': 'Which players are shown'},
    {'id': 'WEATHER', 'title': 'Weather', 'summary': 'Location, units'},
    {'id': 'TAPS', 'title': 'Taps and vibration', 'summary': 'What opens when you tap'},
  ];

  Future<Object?> handle(MethodCall call) async {
    calls.add(call);
    final args = call.arguments as Map<Object?, Object?>?;
    switch (call.method) {
      case 'getSettings':
        return [
          for (final s in settings) {...s, 'value': values[s['key']] ?? s['default']},
        ];
      case 'getCategories':
        return categories;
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
      case 'listApps':
        return [
          {'package': 'com.example.browser', 'label': 'Browser', 'media': false},
          {'package': 'com.maxmpz.audioplayer', 'label': 'Poweramp', 'media': true},
        ];
      case 'exportSettings':
        return '{"app":"widget-central"}';
      case 'importSettings':
        return args!['json'] == '{"app":"widget-central"}' ? 0 : -1;
      case 'appIcon':
      case 'renderPreview':
        return null;
    }
    return null;
  }

  MethodCall? last(String method) {
    for (final c in calls.reversed) {
      if (c.method == method) return c;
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
  await settle(tester);
  return native;
}

/// The preview redraws every second, so `pumpAndSettle` would never return.
Future<void> settle(WidgetTester tester) async {
  await tester.pump();
  await tester.pump(const Duration(milliseconds: 400));
  await tester.pump(const Duration(milliseconds: 400));
}

/// Taps a setting on its title (its middle can be the reset button of a changed setting).
Future<void> tapSetting(WidgetTester tester, String key) async {
  await tester.tapAt(tester.getTopLeft(find.byKey(Key('setting_$key'))) + const Offset(48, 24));
  await settle(tester);
}

Future<void> open(WidgetTester tester, String category) async {
  await tester.tap(find.byKey(Key('cat_$category')));
  await settle(tester);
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

  test('a setting is read with its texts, choices and list', () {
    final s = Setting.fromMap(const {
      'key': 'stats', 'type': 'ORDER', 'default': 'a,b', 'value': 'b, a', 'cat': 'STATS', 'title': 'Modules', 'maxItems': 3,
      'choices': [
        {'value': 'a', 'label': 'First'},
        {'value': 'b', 'label': 'Second'},
      ],
    });
    expect(s.type, SettingType.order);
    expect(s.list, ['b', 'a']);
    expect(s.labelOf('b'), 'Second');
    expect(s.isDefault, isFalse);
    final c = Setting.fromMap(const {'key': 'bg_color', 'type': 'COLOR', 'default': '#C1000000', 'value': '#c1000000'});
    expect(c.isDefault, isTrue);
  });

  testWidgets('the home page lists the pages of settings', (tester) async {
    await pumpApp(tester, status: {'notificationAccess': true, 'location': true, 'batteryUnrestricted': true});
    expect(find.text('Widget Central'), findsOneWidget);
    for (final c in FakeNative.categories) {
      expect(find.text(c['title']!), findsOneWidget);
    }
    expect(find.text('Everything is allowed'), findsOneWidget);
    await unmount(tester);
  });

  testWidgets('missing access is named on the home page', (tester) async {
    await pumpApp(tester, status: {'location': true});
    expect(find.text('Not allowed: notification access, background use'), findsOneWidget);
    await unmount(tester);
  });

  testWidgets('the clock can be set to 24 hours', (tester) async {
    final native = await pumpApp(tester);
    await open(tester, 'CLOCK');
    expect(find.text('As the phone is set'), findsOneWidget);
    await tapSetting(tester, 'clock_format');
    await tester.tap(find.byKey(const Key('choice_24')));
    await settle(tester);
    expect(native.last('setSetting')!.arguments, {'key': 'clock_format', 'value': '24'});
    expect(find.text('24 hours'), findsOneWidget);
    await unmount(tester);
  });

  testWidgets('a switch stores at once and the changed setting can be reset', (tester) async {
    final native = await pumpApp(tester);
    await open(tester, 'CLOCK');
    await tapSetting(tester, 'clock_seconds');
    expect(native.values['clock_seconds'], false);
    await tester.longPress(find.byKey(const Key('setting_clock_seconds')));
    await settle(tester);
    expect(native.values.containsKey('clock_seconds'), isFalse);
    await unmount(tester);
  });

  testWidgets('a setting that depends on another is greyed out until that one allows it', (tester) async {
    final native = await pumpApp(tester);
    await open(tester, 'LOOK');
    ListTile tile() => tester.widget<ListTile>(
        find.descendant(of: find.byKey(const Key('setting_accent_color')), matching: find.byType(ListTile)));
    expect(tile().enabled, isFalse);
    await tapSetting(tester, 'accent_from_wallpaper');
    expect(native.values['accent_from_wallpaper'], false);
    expect(tile().enabled, isTrue);
    await unmount(tester);
  });

  testWidgets('modules are switched on and off and limited in number', (tester) async {
    final native = await pumpApp(tester);
    await open(tester, 'STATS');
    expect(find.text('2 of 4'), findsOneWidget);
    await tapSetting(tester, 'stats');
    await tester.tap(find.byKey(const Key('off_ram')));
    await settle(tester);
    expect(native.values['stats'], 'brightness,uptime,ram');
    // a fourth is refused: three at most
    await tester.tap(find.byKey(const Key('off_storage')));
    await settle(tester);
    expect(native.values['stats'], 'brightness,uptime,ram');
    expect(find.textContaining('At most 3'), findsOneWidget);
    // switching the first one off
    await tester.tap(find.descendant(of: find.byKey(const Key('on_brightness')), matching: find.byType(Switch)));
    await settle(tester);
    expect(native.values['stats'], 'uptime,ram');
    await unmount(tester);
  });

  testWidgets('the preferred music player is the first row of the music page, chosen from the installed apps', (tester) async {
    final native = await pumpApp(tester);
    await open(tester, 'MUSIC');
    // One row that can always be tapped, saying what holds while nothing is chosen.
    expect(find.text('Preferred music player'), findsOneWidget);
    expect(find.text('Any app that plays'), findsOneWidget);
    expect(tester.widget<ListTile>(find.descendant(of: find.byKey(const Key('setting_media_apps')), matching: find.byType(ListTile))).enabled, isTrue);
    expect(tester.getTopLeft(find.byKey(const Key('setting_media_apps'))).dy, lessThan(tester.getTopLeft(find.byKey(const Key('setting_tap_music'))).dy));
    await tapSetting(tester, 'media_apps');
    expect(find.text('Music players'), findsOneWidget);
    expect(find.text('With none chosen: any app that plays.'), findsOneWidget);
    expect(tester.getTopLeft(find.text('Poweramp')).dy, lessThan(tester.getTopLeft(find.text('Browser')).dy));
    await tester.tap(find.byKey(const Key('app_com.maxmpz.audioplayer')));
    await settle(tester);
    await tester.tap(find.byKey(const Key('apps_done')));
    await settle(tester);
    expect(native.values['media_apps'], 'com.maxmpz.audioplayer');
    expect(find.text('1 app'), findsOneWidget);
    await unmount(tester);
  });

  testWidgets('going back from the list of apps keeps what was ticked', (tester) async {
    final native = await pumpApp(tester);
    await open(tester, 'MUSIC');
    await tapSetting(tester, 'media_apps');
    await tester.tap(find.byKey(const Key('app_com.maxmpz.audioplayer')));
    await settle(tester);
    await tester.pageBack();
    await settle(tester);
    expect(native.values['media_apps'], 'com.maxmpz.audioplayer');
    expect(find.text('Preferred music player'), findsOneWidget);
    await unmount(tester);
  });

  testWidgets('what a tap opens is on the page of its panel and on the page of all taps', (tester) async {
    final native = await pumpApp(tester);
    await open(tester, 'CLOCK');
    expect(find.text('Tap on the clock opens'), findsOneWidget);
    expect(find.text('Clock app'), findsOneWidget);
    expect(find.byKey(const Key('setting_tap_music')), findsNothing);
    // It is the first row of the page, above the clock's own settings.
    expect(tester.getTopLeft(find.byKey(const Key('setting_tap_clock'))).dy, lessThan(tester.getTopLeft(find.byKey(const Key('setting_clock_format'))).dy));
    await tapSetting(tester, 'tap_clock');
    expect(find.text('The default'), findsOneWidget);
    await tester.tap(find.byKey(const Key('action_app')));
    await settle(tester);
    await tester.tap(find.byKey(const Key('app_com.example.browser')));
    await settle(tester);
    expect(native.values['tap_clock'], 'app:com.example.browser');
    await tester.pageBack();
    await settle(tester);
    await open(tester, 'MUSIC');
    expect(find.text('Tap on the music panel opens'), findsOneWidget);
    expect(find.text('The player'), findsOneWidget);
    expect(find.byKey(const Key('setting_tap_clock')), findsNothing);
    await tapSetting(tester, 'tap_music');
    expect(find.text('The default: the app that plays, else your preferred player'), findsOneWidget);
    await tester.tap(find.byKey(const Key('action_default')));
    await settle(tester);
    await tester.pageBack();
    await settle(tester);
    await open(tester, 'TAPS');
    expect(find.byKey(const Key('setting_tap_clock')), findsOneWidget);
    expect(find.byKey(const Key('setting_tap_music')), findsOneWidget);
    await unmount(tester);
  });

  testWidgets('a tap can be given an app of its own, or nothing', (tester) async {
    final native = await pumpApp(tester);
    await open(tester, 'TAPS');
    await tapSetting(tester, 'tap_clock');
    await tester.tap(find.byKey(const Key('action_app')));
    await settle(tester);
    await tester.tap(find.byKey(const Key('app_com.maxmpz.audioplayer')));
    await settle(tester);
    expect(native.values['tap_clock'], 'app:com.maxmpz.audioplayer');
    await tapSetting(tester, 'tap_clock');
    await tester.tap(find.byKey(const Key('action_none')));
    await settle(tester);
    expect(native.values['tap_clock'], 'none');
    expect(find.text('Nothing'), findsOneWidget);
    await unmount(tester);
  });

  testWidgets('text is typed into a dialog', (tester) async {
    final native = await pumpApp(tester);
    await open(tester, 'WEATHER');
    await tapSetting(tester, 'manual_name');
    await tester.enterText(find.byKey(const Key('text_field')), 'Home');
    await tester.tap(find.text('OK'));
    await settle(tester);
    expect(native.values['manual_name'], 'Home');
    await unmount(tester);
  });

  testWidgets('a widget tap can open a page directly', (tester) async {
    await pumpApp(tester, launchPage: 'weather');
    expect(find.text('Load the weather now'), findsOneWidget);
    await unmount(tester);
  });

  testWidgets('reset everything asks first', (tester) async {
    final native = await pumpApp(tester);
    native.values['r_radius'] = 0;
    await tester.tap(find.byKey(const Key('more')));
    await settle(tester);
    await tester.tap(find.text('Reset everything'));
    await settle(tester);
    expect(native.last('resetAll'), isNull);
    await tester.tap(find.text('Reset'));
    await settle(tester);
    expect(native.last('resetAll'), isNotNull);
    await unmount(tester);
  });
}
