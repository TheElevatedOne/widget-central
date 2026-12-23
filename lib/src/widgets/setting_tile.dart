import 'package:flutter/material.dart';

import '../bridge.dart';
import '../colors.dart';
import '../store.dart';
import 'color_picker.dart';
import 'pickers.dart';

/// One row of a settings page. What a tap does depends on the type of the setting; a long press or
/// the arrow that appears on a changed setting puts its default back.
class SettingTile extends StatelessWidget {
  const SettingTile({
    super.key,
    required this.setting,
    required this.store,
    this.enabled = true,
    this.suggestions = const [],
  });

  final Setting setting;
  final Store store;
  final bool enabled;

  /// Extra colours offered in the colour picker (the accent in use).
  final List<Color> suggestions;

  Future<void> _set(BuildContext context, Object value) async {
    final ok = await store.change(setting, value);
    if (ok || !context.mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text('"${setting.title}" does not accept that.')));
  }

  @override
  Widget build(BuildContext context) {
    final s = setting;
    final scheme = Theme.of(context).colorScheme;
    // The summary of a tap describes its default: it is shown in the picker, beside that choice.
    final subtitle = s.summary.isEmpty || s.type == SettingType.action ? null : Text(s.summary);
    final reset = s.isDefault
        ? null
        : IconButton(
            tooltip: 'Back to the default',
            icon: const Icon(Icons.restart_alt),
            onPressed: enabled ? () => store.reset(s) : null,
          );

    switch (s.type) {
      case SettingType.bool:
        return ListTile(
          enabled: enabled,
          title: Text(s.title),
          subtitle: subtitle,
          onTap: () => _set(context, !(s.value as bool)),
          onLongPress: () => store.reset(s),
          trailing: Switch(value: s.value as bool, onChanged: enabled ? (v) => _set(context, v) : null),
        );
      case SettingType.int:
        return _IntTile(setting: s, enabled: enabled, reset: reset, onChanged: (v) => _set(context, v), onReset: () => store.reset(s));
      default:
    }

    final Widget trailingValue;
    if (s.type == SettingType.color) {
      final color = parseHexColor(s.value as String) ?? Colors.transparent;
      trailingValue = Container(
        width: 36,
        height: 36,
        decoration: BoxDecoration(
          color: color,
          shape: BoxShape.circle,
          border: Border.all(color: scheme.outline),
        ),
      );
    } else {
      trailingValue = ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 130),
        child: Text(
          _display(s),
          textAlign: TextAlign.end,
          maxLines: 2,
          overflow: TextOverflow.ellipsis,
          style: TextStyle(color: enabled ? scheme.primary : scheme.onSurface.withValues(alpha: 0.38)),
        ),
      );
    }
    return ListTile(
      enabled: enabled,
      title: Text(s.title),
      subtitle: subtitle,
      onTap: () => _edit(context),
      onLongPress: () => store.reset(s),
      trailing: Row(mainAxisSize: MainAxisSize.min, children: [?reset, trailingValue]),
    );
  }

  /// The value as the row shows it.
  static String _display(Setting s) {
    final v = s.value;
    switch (s.type) {
      case SettingType.choice:
        return s.labelOf(v as String);
      case SettingType.order:
        final n = s.list.length;
        return n == 0 ? 'None' : '$n of ${s.choices.length}';
      case SettingType.apps:
        final n = s.list.length;
        if (n == 0) return s.unset.isEmpty ? 'None chosen' : s.unset;
        return s.display ?? (n == 1 ? '1 app' : '$n apps');
      case SettingType.action:
        final a = v as String;
        if (a == 'none') return 'Nothing';
        if (a == 'settings') return 'Widget Central';
        if (a.startsWith('app:')) return s.display ?? a.substring(4);
        return s.unset.isEmpty ? 'Default' : s.unset;
      default:
        return (v is String && v.isEmpty) ? '—' : '$v${s.unit}';
    }
  }

  Future<void> _edit(BuildContext context) async {
    final s = setting;
    switch (s.type) {
      case SettingType.color:
        final picked = await showColorPicker(
          context,
          title: s.title,
          initial: parseHexColor(s.value as String) ?? Colors.white,
          defaultColor: parseHexColor(s.defaultValue as String) ?? Colors.white,
          suggestions: suggestions,
        );
        if (picked != null && context.mounted) await _set(context, toHexColor(picked));
      case SettingType.choice:
        final picked = await showChoicePicker(context, title: s.title, choices: s.choices, current: s.value as String);
        if (picked != null && context.mounted) await _set(context, picked);
      case SettingType.order:
        await Navigator.of(context).push(MaterialPageRoute<void>(builder: (_) => OrderPage(store: store, settingKey: s.key)));
      case SettingType.apps:
        final picked = await Navigator.of(context).push(MaterialPageRoute<List<String>>(
          builder: (_) => AppPickerPage(
            bridge: store.bridge,
            title: s.title,
            selected: s.list,
            multiple: true,
            mediaFirst: true,
            note: s.unset.isEmpty ? null : 'With none chosen: ${s.unset.toLowerCase()}.',
          ),
        ));
        if (picked != null && context.mounted) await _set(context, picked.join(','));
      case SettingType.action:
        final picked = await showActionPicker(context, store: store, setting: s);
        if (picked != null && context.mounted) await _set(context, picked);
      case SettingType.number || SettingType.text:
        final text = await _askText(context, s);
        if (text != null && context.mounted) await _set(context, text);
      case SettingType.bool || SettingType.int:
    }
  }

  Future<String?> _askText(BuildContext context, Setting s) {
    final controller = TextEditingController(text: s.value as String);
    return showDialog<String>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(s.title),
        content: TextField(
          key: const Key('text_field'),
          controller: controller,
          autofocus: true,
          keyboardType: s.type == SettingType.number
              ? const TextInputType.numberWithOptions(decimal: true, signed: true)
              : TextInputType.text,
          decoration: InputDecoration(helperText: s.summary.isEmpty ? null : s.summary, helperMaxLines: 3),
          onSubmitted: (v) => Navigator.pop(context, v),
        ),
        actions: [
          TextButton(onPressed: () => Navigator.pop(context), child: const Text('Cancel')),
          FilledButton(onPressed: () => Navigator.pop(context, controller.text), child: const Text('OK')),
        ],
      ),
    );
  }
}

/// A number with a slider right in the row: drag it and the preview follows when you let go.
class _IntTile extends StatefulWidget {
  const _IntTile({required this.setting, required this.enabled, required this.reset, required this.onChanged, required this.onReset});

  final Setting setting;
  final bool enabled;
  final Widget? reset;
  final ValueChanged<int> onChanged;
  final VoidCallback onReset;

  @override
  State<_IntTile> createState() => _IntTileState();
}

class _IntTileState extends State<_IntTile> {
  /// The value while the slider is dragged.
  double? _dragging;

  @override
  Widget build(BuildContext context) {
    final s = widget.setting;
    final scheme = Theme.of(context).colorScheme;
    final min = s.min ?? 0;
    final max = s.max ?? 100;
    final value = (_dragging ?? (s.value as int).toDouble()).clamp(min, max);
    return ListTile(
      enabled: widget.enabled,
      onLongPress: widget.onReset,
      title: Row(
        children: [
          Expanded(child: Text(s.title)),
          Text('${value.round()}${s.unit}', style: TextStyle(color: widget.enabled ? scheme.primary : null)),
        ],
      ),
      subtitle: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          if (s.summary.isNotEmpty) Text(s.summary),
          Row(
            children: [
              Expanded(
                child: Slider(
                  value: value.toDouble(),
                  min: min,
                  max: max,
                  // Tick marks only where there are few steps; the value is rounded either way.
                  divisions: (max - min) <= 20 ? (max - min).round().clamp(1, 20) : null,
                  onChanged: widget.enabled ? (v) => setState(() => _dragging = v) : null,
                  onChangeEnd: (v) {
                    setState(() => _dragging = null);
                    widget.onChanged(v.round());
                  },
                ),
              ),
              ?widget.reset,
            ],
          ),
        ],
      ),
    );
  }
}
