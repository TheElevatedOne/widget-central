import 'package:flutter/material.dart';

import 'src/bridge.dart';
import 'src/pages/home_page.dart';

void main() {
  // The bridge registers a method call handler, which needs the binding.
  WidgetsFlutterBinding.ensureInitialized();
  runApp(CentralApp(bridge: CentralBridge()));
}

/// Configuration app of Widget Central.
class CentralApp extends StatefulWidget {
  const CentralApp({super.key, required this.bridge});

  final CentralBridge bridge;

  @override
  State<CentralApp> createState() => _CentralAppState();
}

class _CentralAppState extends State<CentralApp> {
  /// The default accent until the widget reports the one in use.
  Color _accent = const Color(0xFFB85744);

  void _setAccent(Color c) {
    if (c.toARGB32() != _accent.toARGB32()) setState(() => _accent = c);
  }

  ThemeData _theme(Brightness brightness) => ThemeData(
        colorScheme: ColorScheme.fromSeed(seedColor: _accent.withValues(alpha: 1), brightness: brightness),
        useMaterial3: true,
      );

  @override
  Widget build(BuildContext context) => MaterialApp(
        title: 'Widget Central',
        debugShowCheckedModeBanner: false,
        themeMode: ThemeMode.system,
        theme: _theme(Brightness.light),
        darkTheme: _theme(Brightness.dark),
        home: HomePage(bridge: widget.bridge, onAccent: _setAccent),
      );
}
