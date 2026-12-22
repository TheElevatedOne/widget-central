import 'package:flutter/material.dart';

import '../bridge.dart';
import '../store.dart';
import '../widgets/preview.dart';
import '../widgets/setting_tile.dart';

/// One page of settings, with the part of the widget they change shown above them.
class CategoryPage extends StatelessWidget {
  const CategoryPage({super.key, required this.store, required this.category});

  final Store store;
  final Topic category;

  /// What is previewed, and how much of the screen height it gets.
  (WidgetKind, double) get _preview => switch (category.id) {
        'CLOCK' || 'STATS' => (WidgetKind.clock, 0.22),
        'DATE' => (WidgetKind.date, 0.12),
        'MUSIC' => (WidgetKind.music, 0.25),
        'WEATHER' => (WidgetKind.weather, 0.25),
        _ => (WidgetKind.central, 0.38),
      };

  @override
  Widget build(BuildContext context) {
    final height = MediaQuery.sizeOf(context).height;
    final (kind, share) = _preview;
    return Scaffold(
      appBar: AppBar(title: Text(category.title)),
      body: ListenableBuilder(
        listenable: store,
        builder: (context, _) {
          final mine = [
            for (final s in store.settings)
              if (s.cat == category.id) s,
          ];
          final accent = store.status.accent;
          final tiles = <Widget>[];
          String? section;
          for (final s in mine) {
            if (s.section.isNotEmpty && s.section != section) {
              tiles.add(_SectionHeader(s.section));
            }
            section = s.section;
            tiles.add(SettingTile(
              key: Key('setting_${s.key}'),
              setting: s,
              store: store,
              enabled: store.enabled(s),
              suggestions: [if (accent != null) Color(accent)],
            ));
          }
          if (category.id == 'WEATHER') tiles.add(_WeatherFooter(store: store));
          return Column(
            children: [
              SizedBox(
                height: (height * share).clamp(90.0, 460.0),
                child: WidgetPreview(bridge: store.bridge, kind: kind, revision: store.revision),
              ),
              Expanded(child: ListView(padding: const EdgeInsets.only(bottom: 24), children: tiles)),
            ],
          );
        },
      ),
    );
  }
}

class _SectionHeader extends StatelessWidget {
  const _SectionHeader(this.title);

  final String title;

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.fromLTRB(16, 20, 16, 4),
        child: Text(
          title,
          style: Theme.of(context).textTheme.titleSmall?.copyWith(color: Theme.of(context).colorScheme.primary),
        ),
      );
}

class _WeatherFooter extends StatelessWidget {
  const _WeatherFooter({required this.store});

  final Store store;

  static String _ago(DateTime t) {
    final d = DateTime.now().difference(t);
    if (d.inMinutes < 1) return 'just now';
    if (d.inHours < 1) return '${d.inMinutes} min ago';
    if (d.inDays < 1) return '${d.inHours} h ago';
    return '${d.inDays} d ago';
  }

  @override
  Widget build(BuildContext context) {
    final status = store.status;
    final updated = status.weatherUpdated;
    final text = updated == null
        ? 'Never loaded'
        : '${status.weatherLocation.isEmpty ? 'Weather' : status.weatherLocation}, loaded ${_ago(updated)}';
    return ListTile(
      leading: const Icon(Icons.cloud_sync_outlined),
      title: const Text('Load the weather now'),
      subtitle: Text(text),
      onTap: () async {
        await store.bridge.refreshWeather();
        if (!context.mounted) return;
        ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Loading the weather…')));
        // The request runs in WorkManager; read the result back a little later.
        Future.delayed(const Duration(seconds: 5), store.reload);
      },
    );
  }
}
