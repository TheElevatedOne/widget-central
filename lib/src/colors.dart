import 'package:flutter/painting.dart';

/// `#RRGGBB` or `#AARRGGBB` (the leading `#` is optional), like `KColor.parse` in Kotlin.
Color? parseHexColor(String text) {
  var t = text.trim();
  if (t.startsWith('#')) t = t.substring(1);
  if (!RegExp(r'^([0-9a-fA-F]{6}|[0-9a-fA-F]{8})$').hasMatch(t)) return null;
  final v = int.parse(t, radix: 16);
  return Color(t.length == 6 ? 0xFF000000 | v : v);
}

/// `#AARRGGBB`, upper case, the format Kustom and the native side store.
String toHexColor(Color c) => '#${c.toARGB32().toRadixString(16).padLeft(8, '0').toUpperCase()}';
