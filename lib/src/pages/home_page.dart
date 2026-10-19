import 'dart:async';

import 'package:flutter/material.dart';

import '../bridge.dart';
import '../catalog.dart';
import '../widgets/preview.dart';
import '../widgets/setting_tile.dart';
import 'access_page.dart';

/// Like the KWGT editor: the live widget on top, its globals and options in tabs below.
class HomePage extends StatefulWidget {
  const HomePage({super.key, required this.bridge, this.onAccent});

  final CentralBridge bridge;

  /// Reports the widget's accent colour so the app theme can follow it.
  final ValueChanged<Color>? onAccent;

  @override
  State<HomePage> createState() => _HomePageState();
}

class _HomePageState extends State<HomePage> with SingleTickerProviderStateMixin {
  static const _tabs = ['Globals', 'Clock', 'Weather', 'Access'];

  late final TabController _tabController = TabController(length: _tabs.length, vsync: this);
  final _subscriptions = <StreamSubscription<Object?>>[];

  List<Setting> _settings = const [];
  Status _status = const Status();
  WidgetKind _kind = WidgetKind.central;
  int _revision = 0;
  bool _loaded = false;

  CentralBridge get _bridge => widget.bridge;

  @override
  void initState() {
    super.initState();
    _subscriptions
      ..add(_bridge.resumed.listen((_) => _reload()))
      ..add(_bridge.pageRequests.listen(_openPage));
    _reload();
    _bridge.launchPage().then((p) {
      if (p != null) _openPage(p);
    });
  }

  @override
  void dispose() {
    for (final s in _subscriptions) {
      s.cancel();
    }
    _tabController.dispose();
    super.dispose();
  }

  void _openPage(String page) {
    final index = switch (page) {
      'permissions' => 3,
      'weather' => 2,
      'clock' => 1,
      _ => 0,
    };
    _tabController.animateTo(index);
  }

  Future<void> _reload() async {
    final results = await Future.wait([_bridge.settings(), _bridge.status()]);
    if (!mounted) return;
    setState(() {
      _settings = results[0] as List<Setting>;
      _status = results[1] as Status;
      _loaded = true;
      _revision++;
    });
    final accent = _status.accent;
    if (accent != null) widget.onAccent?.call(Color(accent));
  }

  Setting? _setting(String key) {
    for (final s in _settings) {
      if (s.key == key) return s;
    }
    return null;
  }

  Future<void> _change(Setting s, Object value) async {
    final ok = await _bridge.set(s.key, value);
    if (!mounted) return;
    if (!ok) {
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text('Invalid value for ${catalog[s.key]?.title}')));
      return;
    }
    await _reload();
  }

  Future<void> _reset(Setting s) async {
    await _bridge.reset(s.key);
    await _reload();
  }

  Future<void> _resetAll() async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Reset everything?'),
        content: const Text('All settings go back to the defaults of the Kwgt Central preset.'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(context, false), child: const Text('Cancel')),
          FilledButton(onPressed: () => Navigator.pop(context, true), child: const Text('Reset')),
        ],
      ),
    );
    if (ok != true) return;
    await _bridge.resetAll();
    await _reload();
  }

  Future<void> _pin(WidgetKind kind) async {
    final ok = _status.pinSupported && await _bridge.pinWidget(kind);
    if (!mounted || ok) return;
    ScaffoldMessenger.of(context).showSnackBar(const SnackBar(
      content: Text('Long-press the home screen → Widgets → Central to add it.'),
    ));
  }

  List<Widget> _tiles(Section section) {
    final accentFromWallpaper = _setting('accent_from_wallpaper')?.value == true;
    final deviceLocation = _setting('use_device_location')?.value == true;
    final accent = _status.accent;
    return [
      for (final s in _settings)
        if (catalog[s.key]?.section == section)
          SettingTile(
            key: Key('setting_${s.key}'),
            setting: s,
            info: catalog[s.key]!,
            enabled: !(s.key == 'accent_color' && accentFromWallpaper),
            suggestions: [if (accent != null) Color(accent)],
            onChanged: (v) => _change(s, v),
            onReset: () => _reset(s),
          ),
      if (section == Section.weather) _weatherFooter(deviceLocation),
    ];
  }

  Widget _weatherFooter(bool deviceLocation) {
    final updated = _status.weatherUpdated;
    final text = updated == null
        ? 'Never updated'
        : '${_status.weatherLocation.isEmpty ? 'Weather' : _status.weatherLocation} · updated ${_ago(updated)}';
    return ListTile(
      leading: const Icon(Icons.cloud_sync_outlined),
      title: const Text('Refresh weather now'),
      subtitle: Text(text),
      trailing: deviceLocation && !_status.location
          ? TextButton(onPressed: () => _tabController.animateTo(3), child: const Text('Grant location'))
          : null,
      onTap: () async {
        await _bridge.refreshWeather();
        if (!mounted) return;
        ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Refreshing weather…')));
        // The fetch runs in WorkManager; read the result back a little later.
        Future.delayed(const Duration(seconds: 5), _reload);
      },
    );
  }

  static String _ago(DateTime t) {
    final d = DateTime.now().difference(t);
    if (d.inMinutes < 1) return 'just now';
    if (d.inHours < 1) return '${d.inMinutes} min ago';
    if (d.inDays < 1) return '${d.inHours} h ago';
    return '${d.inDays} d ago';
  }

  @override
  Widget build(BuildContext context) {
    final height = MediaQuery.sizeOf(context).height;
    return Scaffold(
      appBar: AppBar(
        title: const Text('Central'),
        actions: [
          PopupMenuButton<WidgetKind>(
            tooltip: 'Add widget',
            icon: const Icon(Icons.add_to_home_screen),
            onSelected: _pin,
            itemBuilder: (_) => [
              for (final k in WidgetKind.values)
                PopupMenuItem(value: k, child: ListTile(title: Text(k.label), subtitle: Text(k.description))),
            ],
          ),
          IconButton(
            key: const Key('reset_all'),
            tooltip: 'Reset all to defaults',
            icon: const Icon(Icons.settings_backup_restore),
            onPressed: _loaded ? _resetAll : null,
          ),
        ],
      ),
      body: Column(
        children: [
          SizedBox(
            height: (height * 0.36).clamp(220, 420),
            child: WidgetPreview(bridge: _bridge, kind: _kind, revision: _revision),
          ),
          SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            padding: const EdgeInsets.fromLTRB(12, 8, 12, 0),
            child: Row(
              children: [
                for (final k in WidgetKind.values)
                  Padding(
                    padding: const EdgeInsets.only(right: 8),
                    child: ChoiceChip(
                      label: Text(k.label),
                      selected: k == _kind,
                      onSelected: (_) => setState(() => _kind = k),
                    ),
                  ),
              ],
            ),
          ),
          TabBar(controller: _tabController, tabs: [for (final t in _tabs) Tab(text: t)]),
          Expanded(
            child: !_loaded
                ? const Center(child: CircularProgressIndicator())
                : TabBarView(
                    controller: _tabController,
                    children: [
                      ListView(children: _tiles(Section.globals)),
                      ListView(children: _tiles(Section.clock)),
                      ListView(children: _tiles(Section.weather)),
                      AccessPage(bridge: _bridge, status: _status, onChanged: _reload),
                    ],
                  ),
          ),
        ],
      ),
    );
  }
}
