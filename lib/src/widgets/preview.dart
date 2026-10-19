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
    return LayoutBuilder(
      builder: (context, constraints) {
        final size = Size(constraints.maxWidth - 24, constraints.maxHeight - 24);
        if (size != _size) {
          _size = size;
          WidgetsBinding.instance.addPostFrameCallback((_) => _render());
        }
        return Container(
          decoration: BoxDecoration(
            // A stand-in wallpaper, so the translucent panel background reads like on the home screen.
            gradient: LinearGradient(
              begin: Alignment.topLeft,
              end: Alignment.bottomRight,
              colors: [scheme.primaryContainer, const Color(0xFF15171C), scheme.tertiaryContainer],
            ),
          ),
          padding: const EdgeInsets.all(12),
          child: _png == null
              ? const Center(child: CircularProgressIndicator())
              : Image.memory(_png!, gaplessPlayback: true, fit: BoxFit.contain, semanticLabel: 'Widget preview'),
        );
      },
    );
  }
}
