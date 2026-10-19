import 'package:flutter/material.dart';

import 'src/bridge.dart';
import 'src/pages/home_page.dart';

void main() {
  // The bridge registers a method call handler, which needs the binding.
  WidgetsFlutterBinding.ensureInitialized();
  runApp(CentralApp(bridge: CentralBridge()));
}

/// Configuration app for the Central widget (replaces the KWGT editor).
class CentralApp extends StatefulWidget {
  const CentralApp({super.key, required this.bridge});

  final CentralBridge bridge;

  @override
  State<CentralApp> createState() => _CentralAppState();
}

class _CentralAppState extends State<CentralApp> {
  /// The preset's default accent until the widget reports the real one.
  Color _accent = const Color(0xFFB85744);

  void _setAccent(Color c) {
    if (c.toARGB32() != _accent.toARGB32()) setState(() => _accent = c);
  }

  @override
  Widget build(BuildContext context) => MaterialApp(
        title: 'Central',
        debugShowCheckedModeBanner: false,
        themeMode: ThemeMode.dark,
        darkTheme: ThemeData(
          colorScheme: ColorScheme.fromSeed(seedColor: _accent.withValues(alpha: 1), brightness: Brightness.dark),
          useMaterial3: true,
        ),
        theme: ThemeData(colorScheme: ColorScheme.fromSeed(seedColor: _accent.withValues(alpha: 1)), useMaterial3: true),
        home: HomePage(bridge: widget.bridge, onAccent: _setAccent),
      );
}
