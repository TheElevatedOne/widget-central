import 'dart:typed_data';

import 'package:flutter/material.dart';

import '../bridge.dart';
import '../store.dart';
import 'preview.dart';

/// One of several choices, in a dialog.
Future<String?> showChoicePicker(
  BuildContext context, {
  required String title,
  required List<Choice> choices,
  required String current,
}) =>
    showDialog<String>(
      context: context,
      builder: (context) => SimpleDialog(
        title: Text(title),
        children: [
          for (final c in choices)
            ListTile(
              key: Key('choice_${c.value}'),
              leading: Icon(c.value == current ? Icons.radio_button_checked : Icons.radio_button_unchecked),
              title: Text(c.label),
              onTap: () => Navigator.pop(context, c.value),
            ),
        ],
      ),
    );

/// What a tap on a panel does: the default, nothing, this app, or an app the user picks.
Future<String?> showActionPicker(BuildContext context, {required Store store, required Setting setting}) {
  final current = setting.value as String;
  return showDialog<String>(
    context: context,
    builder: (context) => SimpleDialog(
      title: Text(setting.title),
      children: [
        ListTile(
          key: const Key('action_default'),
          leading: Icon(current == 'default' ? Icons.radio_button_checked : Icons.radio_button_unchecked),
          title: Text(setting.unset.isEmpty ? 'Default' : setting.unset),
          subtitle: Text(setting.summary.isEmpty
              ? 'The default'
              : 'The default: ${setting.summary[0].toLowerCase()}${setting.summary.substring(1)}'),
          onTap: () => Navigator.pop(context, 'default'),
        ),
        ListTile(
          key: const Key('action_app'),
          leading: Icon(current.startsWith('app:') ? Icons.radio_button_checked : Icons.radio_button_unchecked),
          title: const Text('An app I choose'),
          subtitle: current.startsWith('app:') ? Text(setting.display ?? current.substring(4)) : null,
          onTap: () async {
            final picked = await Navigator.of(context).push(MaterialPageRoute<List<String>>(
              builder: (_) => AppPickerPage(
                bridge: store.bridge,
                title: setting.title,
                selected: [if (current.startsWith('app:')) current.substring(4)],
                mediaFirst: setting.key == 'tap_music',
              ),
            ));
            if (picked != null && picked.isNotEmpty && context.mounted) Navigator.pop(context, 'app:${picked.first}');
          },
        ),
        ListTile(
          key: const Key('action_settings'),
          leading: Icon(current == 'settings' ? Icons.radio_button_checked : Icons.radio_button_unchecked),
          title: const Text('Widget Central'),
          subtitle: const Text('Opens these settings'),
          onTap: () => Navigator.pop(context, 'settings'),
        ),
        ListTile(
          key: const Key('action_none'),
          leading: Icon(current == 'none' ? Icons.radio_button_checked : Icons.radio_button_unchecked),
          title: const Text('Nothing'),
          onTap: () => Navigator.pop(context, 'none'),
        ),
      ],
    ),
  );
}

/// Switches the entries of a list on and off and puts them in order (panels, modules, weather
/// values, buttons). Every change is stored at once, and the preview on top shows it.
class OrderPage extends StatelessWidget {
  const OrderPage({super.key, required this.store, required this.settingKey});

  final Store store;
  final String settingKey;

  (WidgetKind, double) get _preview => switch (settingKey) {
        'stats' => (WidgetKind.clock, 0.24),
        'wx_items' => (WidgetKind.weather, 0.25),
        _ => (WidgetKind.central, 0.36),
      };

  Future<void> _store(BuildContext context, Setting s, List<String> on) async {
    final max = s.maxItems;
    if (max != null && on.length > max) {
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(SnackBar(content: Text('At most $max can be on. Switch one off first.')));
      return;
    }
    await store.change(s, on.join(','));
  }

  @override
  Widget build(BuildContext context) {
    final height = MediaQuery.sizeOf(context).height;
    final (kind, share) = _preview;
    return ListenableBuilder(
      listenable: store,
      builder: (context, _) {
        final s = store[settingKey];
        if (s == null) return const Scaffold();
        final on = s.list;
        final off = [
          for (final c in s.choices)
            if (!on.contains(c.value)) c.value,
        ];
        final scheme = Theme.of(context).colorScheme;
        return Scaffold(
          appBar: AppBar(
            title: Text(s.title),
            actions: [
              if (!s.isDefault)
                IconButton(tooltip: 'Back to the default', icon: const Icon(Icons.restart_alt), onPressed: () => store.reset(s)),
            ],
          ),
          body: Column(
            children: [
              SizedBox(
                height: (height * share).clamp(90.0, 420.0),
                child: WidgetPreview(bridge: store.bridge, kind: kind, revision: store.revision),
              ),
              Expanded(
                child: ReorderableListView(
                  buildDefaultDragHandles: false,
                  padding: const EdgeInsets.only(bottom: 24),
                  onReorderItem: (from, to) {
                    final list = [...on];
                    list.insert(to, list.removeAt(from));
                    _store(context, s, list);
                  },
                  header: Padding(
                    padding: const EdgeInsets.fromLTRB(16, 12, 16, 4),
                    child: Text(
                      s.summary.isEmpty ? 'Drag the handle to change the order.' : '${s.summary}. Drag the handle to change the order.',
                      style: TextStyle(color: scheme.onSurfaceVariant),
                    ),
                  ),
                  footer: Column(
                    children: [
                      if (off.isNotEmpty) const Divider(),
                      for (final id in off)
                        ListTile(
                          key: Key('off_$id'),
                          leading: const SizedBox(width: 24),
                          title: Text(s.labelOf(id), style: TextStyle(color: scheme.onSurfaceVariant)),
                          trailing: Switch(value: false, onChanged: (_) => _store(context, s, [...on, id])),
                          onTap: () => _store(context, s, [...on, id]),
                        ),
                    ],
                  ),
                  children: [
                    for (var i = 0; i < on.length; i++)
                      ListTile(
                        key: Key('on_${on[i]}'),
                        leading: ReorderableDragStartListener(index: i, child: const Icon(Icons.drag_handle)),
                        title: Text(s.labelOf(on[i])),
                        trailing: Switch(
                          value: true,
                          onChanged: (_) => _store(context, s, [...on]..removeAt(i)),
                        ),
                      ),
                  ],
                ),
              ),
            ],
          ),
        );
      },
    );
  }
}

/// The installed apps, to choose one or several. Pops with the chosen package names.
class AppPickerPage extends StatefulWidget {
  const AppPickerPage({
    super.key,
    required this.bridge,
    required this.title,
    this.selected = const [],
    this.multiple = false,
    this.mediaFirst = false,
    this.note,
  });

  final CentralBridge bridge;
  final String title;
  final List<String> selected;
  final bool multiple;

  /// Music players on top, under a heading of their own.
  final bool mediaFirst;

  /// A line under the search box, such as what choosing none means.
  final String? note;

  @override
  State<AppPickerPage> createState() => _AppPickerPageState();
}

class _AppPickerPageState extends State<AppPickerPage> {
  List<AppInfo>? _apps;
  late final Set<String> _selected = {...widget.selected};
  final _icons = <String, Future<Uint8List?>>{};
  String _query = '';

  @override
  void initState() {
    super.initState();
    widget.bridge.apps().then((apps) {
      if (mounted) setState(() => _apps = apps);
    });
  }

  Future<Uint8List?> _icon(String package) => _icons.putIfAbsent(package, () => widget.bridge.appIcon(package));

  void _tap(AppInfo app) {
    if (!widget.multiple) {
      Navigator.pop(context, [app.package]);
      return;
    }
    setState(() => _selected.contains(app.package) ? _selected.remove(app.package) : _selected.add(app.package));
  }

  Widget _row(AppInfo app) => ListTile(
        key: Key('app_${app.package}'),
        leading: SizedBox(
          width: 40,
          height: 40,
          child: FutureBuilder<Uint8List?>(
            future: _icon(app.package),
            builder: (context, snap) =>
                snap.data == null ? const Icon(Icons.android) : Image.memory(snap.data!, gaplessPlayback: true),
          ),
        ),
        title: Text(app.label),
        subtitle: Text(app.package, maxLines: 1, overflow: TextOverflow.ellipsis),
        trailing: widget.multiple
            ? Checkbox(value: _selected.contains(app.package), onChanged: (_) => _tap(app))
            : (_selected.contains(app.package) ? const Icon(Icons.check) : null),
        onTap: () => _tap(app),
      );

  Widget _heading(String text) => Padding(
        padding: const EdgeInsets.fromLTRB(16, 16, 16, 4),
        child: Text(
          text,
          style: Theme.of(context).textTheme.titleSmall?.copyWith(color: Theme.of(context).colorScheme.primary),
        ),
      );

  @override
  Widget build(BuildContext context) {
    final apps = _apps;
    final q = _query.trim().toLowerCase();
    final shown = [
      for (final a in apps ?? const <AppInfo>[])
        if (q.isEmpty || a.label.toLowerCase().contains(q) || a.package.toLowerCase().contains(q)) a,
    ];
    final chosen = [
      for (final a in shown)
        if (widget.selected.contains(a.package)) a,
    ];
    final media = [
      for (final a in shown)
        if (widget.mediaFirst && a.media && !widget.selected.contains(a.package)) a,
    ];
    final rest = [
      for (final a in shown)
        if (!chosen.contains(a) && !media.contains(a)) a,
    ];
    // Ticking apps is the choice: going back keeps it, the same as Done.
    return PopScope<List<String>>(
      canPop: !widget.multiple,
      onPopInvokedWithResult: (didPop, _) {
        if (!didPop) Navigator.pop(context, _selected.toList());
      },
      child: _page(context, apps, shown, chosen, media, rest),
    );
  }

  Widget _page(BuildContext context, List<AppInfo>? apps, List<AppInfo> shown, List<AppInfo> chosen, List<AppInfo> media, List<AppInfo> rest) {
    return Scaffold(
      appBar: AppBar(
        title: Text(widget.title),
        actions: [
          if (widget.multiple)
            TextButton(
              key: const Key('apps_done'),
              onPressed: () => Navigator.pop(context, _selected.toList()),
              child: const Text('Done'),
            ),
        ],
      ),
      body: apps == null
          ? const Center(child: CircularProgressIndicator())
          : ListView(
              children: [
                Padding(
                  padding: const EdgeInsets.fromLTRB(16, 8, 16, 0),
                  child: TextField(
                    key: const Key('app_search'),
                    decoration: const InputDecoration(prefixIcon: Icon(Icons.search), hintText: 'Search'),
                    onChanged: (v) => setState(() => _query = v),
                  ),
                ),
                if (widget.note != null)
                  Padding(
                    padding: const EdgeInsets.fromLTRB(16, 12, 16, 0),
                    child: Text(widget.note!, style: Theme.of(context).textTheme.bodySmall),
                  ),
                if (chosen.isNotEmpty) _heading('Chosen'),
                for (final a in chosen) _row(a),
                if (media.isNotEmpty) _heading('Music players'),
                for (final a in media) _row(a),
                if (rest.isNotEmpty && (chosen.isNotEmpty || media.isNotEmpty)) _heading('Other apps'),
                for (final a in rest) _row(a),
                if (shown.isEmpty) const Padding(padding: EdgeInsets.all(24), child: Center(child: Text('No app found'))),
              ],
            ),
    );
  }
}
