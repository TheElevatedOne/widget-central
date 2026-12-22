import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../bridge.dart';
import '../store.dart';
import '../widgets/preview.dart';
import 'access_page.dart';
import 'category_page.dart';

const categoryIcons = <String, IconData>{
  'LOOK': Icons.palette_outlined,
  'LAYOUT': Icons.dashboard_customize_outlined,
  'CLOCK': Icons.schedule,
  'STATS': Icons.speed,
  'DATE': Icons.event_outlined,
  'MUSIC': Icons.music_note_outlined,
  'WEATHER': Icons.cloud_outlined,
  'BUTTONS': Icons.smart_button_outlined,
  'TAPS': Icons.touch_app_outlined,
};

/// The widget as it looks right now, and below it the pages of settings to tap into.
class HomePage extends StatefulWidget {
  const HomePage({super.key, required this.bridge, this.onAccent});

  final CentralBridge bridge;

  /// Reports the widget's accent colour so the app theme can follow it.
  final ValueChanged<Color>? onAccent;

  @override
  State<HomePage> createState() => _HomePageState();
}

class _HomePageState extends State<HomePage> {
  late final Store _store = Store(widget.bridge);
  final _subscriptions = <StreamSubscription<Object?>>[];

  CentralBridge get _bridge => widget.bridge;

  @override
  void initState() {
    super.initState();
    _store.addListener(_changed);
    _subscriptions
      ..add(_bridge.resumed.listen((_) => _store.reload()))
      ..add(_bridge.pageRequests.listen(_openPage));
    _store.reload().then((_) async {
      final page = await _bridge.launchPage();
      if (page != null) _openPage(page);
    });
  }

  @override
  void dispose() {
    for (final s in _subscriptions) {
      s.cancel();
    }
    _store
      ..removeListener(_changed)
      ..dispose();
    super.dispose();
  }

  void _changed() {
    if (!mounted) return;
    setState(() {});
    final accent = _store.status.accent;
    if (accent != null) widget.onAccent?.call(Color(accent));
  }

  /// A tap on the widget can ask for a page: "permissions", or the id of a category.
  void _openPage(String page) {
    if (!mounted) return;
    if (page == 'permissions') {
      _openAccess();
      return;
    }
    for (final c in _store.categories) {
      if (c.id.toLowerCase() == page.toLowerCase()) {
        _openCategory(c);
        return;
      }
    }
  }

  void _openCategory(Topic c) {
    Navigator.of(context).push(MaterialPageRoute<void>(builder: (_) => CategoryPage(store: _store, category: c)));
  }

  void _openAccess() {
    Navigator.of(context).push(MaterialPageRoute<void>(builder: (_) => AccessScreen(store: _store)));
  }

  void _say(String text) {
    if (!mounted) return;
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text(text)));
  }

  Future<void> _pin(WidgetKind kind) async {
    final ok = _store.status.pinSupported && await _bridge.pinWidget(kind);
    if (!ok) _say('Long-press the home screen, choose Widgets, then Widget Central.');
  }

  Future<void> _resetAll() async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Reset everything?'),
        content: const Text('Every setting goes back to how the widget looks when it is first added.'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(context, false), child: const Text('Cancel')),
          FilledButton(onPressed: () => Navigator.pop(context, true), child: const Text('Reset')),
        ],
      ),
    );
    if (ok != true) return;
    await _bridge.resetAll();
    await _store.reload();
  }

  Future<void> _copy() async {
    await Clipboard.setData(ClipboardData(text: await _bridge.exportSettings()));
    _say('Settings copied. Paste them into a note or a message to keep them.');
  }

  Future<void> _paste() async {
    final text = (await Clipboard.getData(Clipboard.kTextPlain))?.text ?? '';
    final n = await _bridge.importSettings(text);
    await _store.reload();
    _say(n < 0 ? 'The clipboard does not hold copied settings.' : 'Settings pasted.');
  }

  String _accessSummary() {
    final s = _store.status;
    final missing = [
      if (!s.notificationAccess) 'notification access',
      if (!s.location) 'location',
      if (!s.batteryUnrestricted) 'background use',
    ];
    return missing.isEmpty ? 'Everything is allowed' : 'Not allowed: ${missing.join(', ')}';
  }

  @override
  Widget build(BuildContext context) {
    final height = MediaQuery.sizeOf(context).height;
    final scheme = Theme.of(context).colorScheme;
    final s = _store.status;
    final warn = !s.notificationAccess;
    return Scaffold(
      appBar: AppBar(
        title: const Text('Widget Central'),
        actions: [
          PopupMenuButton<WidgetKind>(
            tooltip: 'Add a widget to the home screen',
            icon: const Icon(Icons.add_to_home_screen),
            onSelected: _pin,
            itemBuilder: (_) => [
              for (final k in WidgetKind.values)
                PopupMenuItem(value: k, child: ListTile(title: Text(k.label), subtitle: Text(k.description))),
            ],
          ),
          PopupMenuButton<VoidCallback>(
            key: const Key('more'),
            onSelected: (f) => f(),
            itemBuilder: (_) => [
              PopupMenuItem(value: _copy, child: const Text('Copy all settings')),
              PopupMenuItem(value: _paste, child: const Text('Paste settings')),
              PopupMenuItem(value: _resetAll, child: const Text('Reset everything')),
            ],
          ),
        ],
      ),
      body: !_store.loaded
          ? const Center(child: CircularProgressIndicator())
          : ListView(
              children: [
                SizedBox(
                  height: (height * 0.44).clamp(260.0, 520.0),
                  child: WidgetPreview(bridge: _bridge, kind: WidgetKind.central, revision: _store.revision),
                ),
                const SizedBox(height: 8),
                for (final c in _store.categories)
                  ListTile(
                    key: Key('cat_${c.id}'),
                    leading: Icon(categoryIcons[c.id] ?? Icons.tune),
                    title: Text(c.title),
                    subtitle: Text(c.summary),
                    trailing: const Icon(Icons.chevron_right),
                    onTap: () => _openCategory(c),
                  ),
                ListTile(
                  key: const Key('cat_access'),
                  leading: Icon(warn ? Icons.error_outline : Icons.verified_user_outlined, color: warn ? scheme.error : null),
                  title: const Text('Access and background'),
                  subtitle: Text(_accessSummary()),
                  trailing: const Icon(Icons.chevron_right),
                  onTap: _openAccess,
                ),
                const SizedBox(height: 24),
              ],
            ),
    );
  }
}
