import 'package:flutter/material.dart';

import '../colors.dart';

/// Shows the colour editor; resolves to the picked colour, or null when cancelled.
Future<Color?> showColorPicker(
  BuildContext context, {
  required String title,
  required Color initial,
  required Color defaultColor,
  List<Color> suggestions = const [],
}) =>
    showModalBottomSheet<Color>(
      context: context,
      isScrollControlled: true,
      showDragHandle: true,
      builder: (_) => _ColorSheet(title: title, initial: initial, defaultColor: defaultColor, suggestions: suggestions),
    );

class _ColorSheet extends StatefulWidget {
  const _ColorSheet({required this.title, required this.initial, required this.defaultColor, required this.suggestions});

  final String title;
  final Color initial;
  final Color defaultColor;
  final List<Color> suggestions;

  @override
  State<_ColorSheet> createState() => _ColorSheetState();
}

class _ColorSheetState extends State<_ColorSheet> {
  late HSVColor _hsv = HSVColor.fromColor(widget.initial);
  late final _hex = TextEditingController(text: toHexColor(widget.initial));

  Color get _color => _hsv.toColor();

  static const _palette = [
    Color(0xFFB85744), Color(0xFFE53935), Color(0xFFD81B60), Color(0xFF8E24AA), Color(0xFF5E35B1),
    Color(0xFF3949AB), Color(0xFF1E88E5), Color(0xFF00ACC1), Color(0xFF00897B), Color(0xFF43A047),
    Color(0xFFC0CA33), Color(0xFFFDD835), Color(0xFFFB8C00), Color(0xFF6D4C41), Color(0xFF757575),
    Color(0xFFFFFFFF), Color(0x35FFFFFF), Color(0xC1000000), Color(0xFF000000),
  ];

  void _set(HSVColor hsv) {
    setState(() => _hsv = hsv);
    final hex = toHexColor(hsv.toColor());
    if (_hex.text.toUpperCase() != hex) _hex.text = hex;
  }

  void _setColor(Color c) => _set(HSVColor.fromColor(c));

  @override
  void dispose() {
    _hex.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final swatches = {...widget.suggestions, widget.defaultColor, ..._palette}.toList();
    return Padding(
      padding: EdgeInsets.fromLTRB(20, 0, 20, 16 + MediaQuery.viewInsetsOf(context).bottom),
      child: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(widget.title, style: theme.textTheme.titleLarge),
            const SizedBox(height: 16),
            Row(
              children: [
                _Swatch(color: _color, size: 64),
                const SizedBox(width: 16),
                Expanded(
                  child: TextField(
                    key: const Key('hex'),
                    controller: _hex,
                    style: const TextStyle(fontFamily: 'JetBrainsMono', fontWeight: FontWeight.w700),
                    decoration: const InputDecoration(labelText: '#AARRGGBB', border: OutlineInputBorder()),
                    onChanged: (t) {
                      final c = parseHexColor(t);
                      if (c != null) setState(() => _hsv = HSVColor.fromColor(c));
                    },
                  ),
                ),
              ],
            ),
            const SizedBox(height: 12),
            _GradientSlider(
              label: 'Hue',
              value: _hsv.hue,
              max: 360,
              colors: [for (var h = 0; h <= 360; h += 60) HSVColor.fromAHSV(1, h.toDouble(), 1, 1).toColor()],
              onChanged: (v) => _set(_hsv.withHue(v)),
            ),
            _GradientSlider(
              label: 'Saturation',
              value: _hsv.saturation,
              colors: [_hsv.withSaturation(0).withAlpha(1).toColor(), _hsv.withSaturation(1).withAlpha(1).toColor()],
              onChanged: (v) => _set(_hsv.withSaturation(v)),
            ),
            _GradientSlider(
              label: 'Brightness',
              value: _hsv.value,
              colors: [Colors.black, _hsv.withValue(1).withAlpha(1).toColor()],
              onChanged: (v) => _set(_hsv.withValue(v)),
            ),
            _GradientSlider(
              label: 'Alpha',
              value: _hsv.alpha,
              colors: [_hsv.withAlpha(0).toColor(), _hsv.withAlpha(1).toColor()],
              checkered: true,
              onChanged: (v) => _set(_hsv.withAlpha(v)),
            ),
            const SizedBox(height: 8),
            Wrap(
              spacing: 8,
              runSpacing: 8,
              children: [
                for (final c in swatches)
                  InkWell(
                    customBorder: const CircleBorder(),
                    onTap: () => _setColor(c),
                    child: _Swatch(color: c, size: 36, selected: c.toARGB32() == _color.toARGB32()),
                  ),
              ],
            ),
            const SizedBox(height: 16),
            Row(
              children: [
                Flexible(
                  child: TextButton.icon(
                    onPressed: () => _setColor(widget.defaultColor),
                    icon: const Icon(Icons.restart_alt),
                    label: const Text('Default', overflow: TextOverflow.ellipsis),
                  ),
                ),
                const Spacer(),
                TextButton(onPressed: () => Navigator.pop(context), child: const Text('Cancel')),
                const SizedBox(width: 8),
                FilledButton(
                  key: const Key('apply'),
                  onPressed: () => Navigator.pop(context, _color),
                  child: const Text('Apply'),
                ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}

/// A colour circle drawn over a checkerboard, so transparency is visible.
class _Swatch extends StatelessWidget {
  const _Swatch({required this.color, required this.size, this.selected = false});

  final Color color;
  final double size;
  final bool selected;

  @override
  Widget build(BuildContext context) {
    final outline = Theme.of(context).colorScheme.outline;
    return Container(
      width: size,
      height: size,
      decoration: BoxDecoration(
        shape: BoxShape.circle,
        border: Border.all(color: selected ? Theme.of(context).colorScheme.primary : outline, width: selected ? 3 : 1),
      ),
      child: ClipOval(
        child: CustomPaint(painter: _CheckerPainter(), child: ColoredBox(color: color)),
      ),
    );
  }
}

class _CheckerPainter extends CustomPainter {
  @override
  void paint(Canvas canvas, Size size) {
    const cell = 6.0;
    final light = Paint()..color = const Color(0xFF9E9E9E);
    final dark = Paint()..color = const Color(0xFF616161);
    for (var y = 0.0; y < size.height; y += cell) {
      for (var x = 0.0; x < size.width; x += cell) {
        final odd = ((x / cell).floor() + (y / cell).floor()).isOdd;
        canvas.drawRect(Rect.fromLTWH(x, y, cell, cell), odd ? dark : light);
      }
    }
  }

  @override
  bool shouldRepaint(_CheckerPainter oldDelegate) => false;
}

class _GradientSlider extends StatelessWidget {
  const _GradientSlider({
    required this.label,
    required this.value,
    required this.colors,
    required this.onChanged,
    this.max = 1,
    this.checkered = false,
  });

  final String label;
  final double value;
  final double max;
  final List<Color> colors;
  final bool checkered;
  final ValueChanged<double> onChanged;

  static const _thumbInset = 12.0;

  @override
  Widget build(BuildContext context) {
    final track = Container(
      height: 14,
      decoration: BoxDecoration(borderRadius: BorderRadius.circular(7), gradient: LinearGradient(colors: colors)),
    );
    return Row(
      children: [
        SizedBox(width: 84, child: Text(label, style: Theme.of(context).textTheme.labelLarge)),
        Expanded(
          child: Stack(
            alignment: Alignment.center,
            children: [
              Padding(
                padding: const EdgeInsets.symmetric(horizontal: _thumbInset),
                child: checkered
                    ? ClipRRect(borderRadius: BorderRadius.circular(7), child: CustomPaint(painter: _CheckerPainter(), child: track))
                    : track,
              ),
              SliderTheme(
                data: SliderTheme.of(context).copyWith(
                  trackHeight: 0,
                  activeTrackColor: Colors.transparent,
                  inactiveTrackColor: Colors.transparent,
                  overlayShape: SliderComponentShape.noOverlay,
                ),
                child: Slider(
                  // Same inset as the gradient, so the thumb sits on the colour it picks.
                  padding: const EdgeInsets.symmetric(horizontal: _thumbInset),
                  semanticFormatterCallback: (v) => '$label ${(v / max * 100).round()}%',
                  value: value.clamp(0, max),
                  max: max,
                  onChanged: onChanged,
                ),
              ),
            ],
          ),
        ),
        SizedBox(
          width: 44,
          child: Text(
            max == 360 ? '${value.round()}°' : '${(value * 100).round()}',
            textAlign: TextAlign.end,
            style: const TextStyle(fontFamily: 'JetBrainsMono'),
          ),
        ),
      ],
    );
  }
}
