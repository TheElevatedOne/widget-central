import 'package:flutter/material.dart';

import '../bridge.dart';
import '../catalog.dart';
import '../colors.dart';
import 'color_picker.dart';

const _mono = TextStyle(fontFamily: 'JetBrainsMono', fontWeight: FontWeight.w700);

/// One row of the settings list, KWGT "Globals" style: the type on the left, the value on the
/// right, a dot when it differs from the preset default and a one-tap reset.
class SettingTile extends StatelessWidget {
  const SettingTile({
    super.key,
    required this.setting,
    required this.info,
    required this.onChanged,
    required this.onReset,
    this.enabled = true,
    this.suggestions = const [],
  });

  final Setting setting;
  final SettingInfo info;
  final ValueChanged<Object> onChanged;
  final VoidCallback onReset;
  final bool enabled;

  /// Extra colours offered in the colour picker (e.g. the wallpaper accent).
  final List<Color> suggestions;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final s = setting;
    final title = Row(
      children: [
        Flexible(child: Text(info.title, overflow: TextOverflow.ellipsis)),
        if (!s.isDefault) ...[
          const SizedBox(width: 6),
          Container(
            key: const Key('modified'),
            width: 7,
            height: 7,
            decoration: BoxDecoration(color: scheme.primary, shape: BoxShape.circle),
          ),
        ],
      ],
    );
    final subtitle = Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        if (info.kustom != null)
          Text(info.kustom!, style: _mono.copyWith(fontSize: 12, color: scheme.primary)),
        Text(info.description),
      ],
    );
    final reset = s.isDefault
        ? null
        : IconButton(
            tooltip: 'Reset to ${_display(s.defaultValue)}',
            icon: const Icon(Icons.restart_alt),
            onPressed: enabled ? onReset : null,
          );

    if (s.type == SettingType.bool) {
      return ListTile(
        enabled: enabled,
        leading: _Leading(icon: info.icon),
        title: title,
        subtitle: subtitle,
        isThreeLine: info.kustom != null,
        onTap: () => onChanged(!(s.value as bool)),
        onLongPress: onReset,
        trailing: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            ?reset,
            Switch(value: s.value as bool, onChanged: enabled ? (v) => onChanged(v) : null),
          ],
        ),
      );
    }

    return ListTile(
      enabled: enabled,
      leading: s.type == SettingType.color
          ? _Leading(color: parseHexColor(s.value as String))
          : _Leading(icon: info.icon),
      title: title,
      subtitle: subtitle,
      isThreeLine: info.kustom != null,
      onTap: () => _edit(context),
      onLongPress: onReset,
      trailing: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          ?reset,
          ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 120),
            child: Text(
              _display(s.value, unit: info.unit),
              style: _mono.copyWith(color: enabled ? scheme.onSurface : scheme.onSurface.withValues(alpha: 0.38)),
              overflow: TextOverflow.ellipsis,
            ),
          ),
        ],
      ),
    );
  }

  String _display(Object v, {String unit = ''}) {
    if (v is String && v.isEmpty) return '—';
    if (v is bool) return v ? 'on' : 'off';
    return '$v$unit';
  }

  Future<void> _edit(BuildContext context) async {
    final s = setting;
    switch (s.type) {
      case SettingType.color:
        final picked = await showColorPicker(
          context,
          title: info.title,
          initial: parseHexColor(s.value as String) ?? Colors.white,
          defaultColor: parseHexColor(s.defaultValue as String) ?? Colors.white,
          suggestions: suggestions,
        );
        if (picked != null) onChanged(toHexColor(picked));
      case SettingType.int:
        final v = await showModalBottomSheet<int>(
          context: context,
          showDragHandle: true,
          builder: (_) => _NumberSheet(setting: s, info: info),
        );
        if (v != null) onChanged(v);
      case SettingType.number:
      case SettingType.text:
        final v = await showDialog<String>(context: context, builder: (_) => _TextDialog(setting: s, info: info));
        if (v != null) onChanged(v);
      case SettingType.bool:
        break;
    }
  }
}

class _Leading extends StatelessWidget {
  const _Leading({this.icon, this.color});

  final IconData? icon;
  final Color? color;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Container(
      width: 40,
      height: 40,
      decoration: BoxDecoration(
        color: color ?? scheme.secondaryContainer,
        borderRadius: BorderRadius.circular(10),
        border: color == null ? null : Border.all(color: scheme.outline),
      ),
      child: icon == null ? null : Icon(icon, color: scheme.onSecondaryContainer, size: 22),
    );
  }
}

/// Slider plus -/+ for whole numbers, with the preset default one tap away.
class _NumberSheet extends StatefulWidget {
  const _NumberSheet({required this.setting, required this.info});

  final Setting setting;
  final SettingInfo info;

  @override
  State<_NumberSheet> createState() => _NumberSheetState();
}

class _NumberSheetState extends State<_NumberSheet> {
  late int _v = widget.setting.value as int;

  int get _min => (widget.setting.min ?? 0).round();
  int get _max => (widget.setting.max ?? 100).round();

  void _set(int v) => setState(() => _v = v.clamp(_min, _max));

  @override
  Widget build(BuildContext context) {
    final def = widget.setting.defaultValue as int;
    return Padding(
      padding: const EdgeInsets.fromLTRB(20, 0, 20, 20),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(widget.info.title, style: Theme.of(context).textTheme.titleLarge),
          if (widget.info.kustom != null) Text(widget.info.kustom!, style: _mono),
          const SizedBox(height: 12),
          Row(
            children: [
              IconButton.filledTonal(onPressed: () => _set(_v - 1), icon: const Icon(Icons.remove)),
              Expanded(
                child: Text(
                  '$_v${widget.info.unit}',
                  key: const Key('number'),
                  textAlign: TextAlign.center,
                  style: _mono.copyWith(fontSize: 32),
                ),
              ),
              IconButton.filledTonal(onPressed: () => _set(_v + 1), icon: const Icon(Icons.add)),
            ],
          ),
          Slider(
            value: _v.toDouble(),
            min: _min.toDouble(),
            max: _max.toDouble(),
            divisions: _max - _min,
            label: '$_v',
            onChanged: (d) => _set(d.round()),
          ),
          Row(
            children: [
              Flexible(
                child: TextButton.icon(
                  onPressed: () => _set(def),
                  icon: const Icon(Icons.restart_alt),
                  label: Text('Default $def${widget.info.unit}', overflow: TextOverflow.ellipsis),
                ),
              ),
              const Spacer(),
              TextButton(onPressed: () => Navigator.pop(context), child: const Text('Cancel')),
              const SizedBox(width: 8),
              FilledButton(onPressed: () => Navigator.pop(context, _v), child: const Text('Apply')),
            ],
          ),
        ],
      ),
    );
  }
}

class _TextDialog extends StatefulWidget {
  const _TextDialog({required this.setting, required this.info});

  final Setting setting;
  final SettingInfo info;

  @override
  State<_TextDialog> createState() => _TextDialogState();
}

class _TextDialogState extends State<_TextDialog> {
  late final _c = TextEditingController(text: widget.setting.value as String);
  String? _error;

  bool get _numeric => widget.setting.type == SettingType.number;

  String? _validate(String t) {
    if (!_numeric || t.trim().isEmpty) return null;
    final v = double.tryParse(t.trim());
    final min = widget.setting.min, max = widget.setting.max;
    if (v == null) return 'Not a number';
    if ((min != null && v < min) || (max != null && v > max)) return 'Must be between ${min ?? '…'} and ${max ?? '…'}';
    return null;
  }

  @override
  void dispose() {
    _c.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => AlertDialog(
        title: Text(widget.info.title),
        content: TextField(
          controller: _c,
          autofocus: true,
          keyboardType: _numeric ? const TextInputType.numberWithOptions(signed: true, decimal: true) : null,
          decoration: InputDecoration(helperText: widget.info.description, helperMaxLines: 2, errorText: _error),
          onChanged: (t) => setState(() => _error = _validate(t)),
        ),
        actions: [
          TextButton(onPressed: () => Navigator.pop(context, ''), child: const Text('Clear')),
          TextButton(onPressed: () => Navigator.pop(context), child: const Text('Cancel')),
          FilledButton(
            onPressed: _error == null ? () => Navigator.pop(context, _c.text.trim()) : null,
            child: const Text('Save'),
          ),
        ],
      );
}
