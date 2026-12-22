import 'dart:async';
import 'dart:typed_data';

import 'package:flutter/material.dart';

import '../bridge.dart';

/// The real widget, rendered natively with the current settings and device state (the same
/// code the home screen widget uses), refreshed every second so the clock ticks.
class WidgetPreview extends StatefulWidget {
  const WidgetPreview({super.key, required this.bridge, required this.kind, required this.revision});

  final CentralBridge bridge;
  final WidgetKind kind;

  /// Changes whenever a setting changed, to re-render immediately.
  final int revision;

  @override
  State<WidgetPreview> createState() => _WidgetPreviewState();
}

class _WidgetPreviewState extends State<WidgetPreview> {
  Uint8List? _png;
  Size? _size;
  bool _busy = false;
  Timer? _timer;

  @override
  void initState() {
    super.initState();
    _timer = Timer.periodic(const Duration(seconds: 1), (_) => _render());
  }

  @override
  void didUpdateWidget(WidgetPreview old) {
    super.didUpdateWidget(old);
    if (old.kind != widget.kind || old.revision != widget.revision) _render();
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  Future<void> _render() async {
    final size = _size;
    if (_busy || size == null || size.isEmpty || !mounted) return;
    _busy = true;
    try {
      final png = await widget.bridge.preview(widget.kind, size.width, size.height);
      if (mounted && png != null) setState(() => _png = png);
    } catch (_) {
      // Preview only; the next tick tries again.
    } finally {
      _busy = false;
    }
  }

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return ValueListenableBuilder<int>(
      valueListenable: previewBackdrop,
      builder: (context, backdrop, _) => Padding(
        padding: const EdgeInsets.fromLTRB(12, 4, 12, 4),
        child: Material(
          clipBehavior: Clip.antiAlias,
          borderRadius: BorderRadius.circular(24),
          child: InkWell(
            // A tap changes what stands in for the wallpaper, to judge colours and transparency.
            onTap: () => previewBackdrop.value = (backdrop + 1) % 3,
            child: Ink(
              decoration: BoxDecoration(gradient: _backdrop(scheme, backdrop)),
              child: Stack(
                children: [
                  Positioned.fill(
                    child: Padding(
                      padding: const EdgeInsets.all(14),
                      child: LayoutBuilder(
                        builder: (context, constraints) {
                          final size = Size(constraints.maxWidth, constraints.maxHeight);
                          if (size != _size) {
                            _size = size;
                            WidgetsBinding.instance.addPostFrameCallback((_) => _render());
                          }
                          return _png == null
                              ? const Center(child: CircularProgressIndicator())
                              : Image.memory(_png!, gaplessPlayback: true, fit: BoxFit.contain, semanticLabel: 'Widget preview');
                        },
                      ),
                    ),
                  ),
                  Positioned(
                    right: 8,
                    bottom: 6,
                    child: Icon(Icons.wallpaper, size: 16, color: (backdrop == 1 ? Colors.black : Colors.white).withValues(alpha: 0.45)),
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }

  /// What stands in for the wallpaper: 0 the accent's hue in mid tones, 1 light, 2 dark.
  static Gradient _backdrop(ColorScheme scheme, int kind) {
    final hue = HSLColor.fromColor(scheme.primary).hue;
    Color c(double shift, double saturation, double lightness) =>
        HSLColor.fromAHSL(1, (hue + shift) % 360, saturation, lightness).toColor();
    final colors = switch (kind) {
      1 => [c(0, 0.30, 0.86), c(40, 0.30, 0.74)],
      2 => [c(0, 0.25, 0.14), c(40, 0.25, 0.06)],
      _ => [c(0, 0.32, 0.46), c(40, 0.30, 0.28)],
    };
    return LinearGradient(begin: Alignment.topLeft, end: Alignment.bottomRight, colors: colors);
  }
}

/// Which stand-in wallpaper the previews use; shared, so every page shows the same one.
final previewBackdrop = ValueNotifier<int>(0);
