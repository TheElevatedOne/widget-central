import 'package:flutter/foundation.dart';

import 'bridge.dart';

/// The settings and the widget's state, read from the native side and shared by every page.
class Store extends ChangeNotifier {
  Store(this.bridge);

  final CentralBridge bridge;

  List<Setting> settings = const [];
  List<Topic> categories = const [];
  Status status = const Status();
  bool loaded = false;

  /// Goes up whenever something changed, so the preview is drawn again at once.
  int revision = 0;

  Future<void> reload() async {
    final results = await Future.wait([bridge.settings(), bridge.categories(), bridge.status()]);
    settings = results[0] as List<Setting>;
    categories = results[1] as List<Topic>;
    status = results[2] as Status;
    loaded = true;
    revision++;
    notifyListeners();
  }

  Setting? operator [](String key) {
    for (final s in settings) {
      if (s.key == key) return s;
    }
    return null;
  }

  /// A setting that depends on another one is only editable while that one has the right value.
  bool enabled(Setting s) {
    final dep = s.needsKey == null ? null : this[s.needsKey!];
    return dep == null || '${dep.value}' == s.needsValue;
  }

  /// Stores [value]; false when the native side refused it as invalid.
  Future<bool> change(Setting s, Object value) async {
    final ok = await bridge.set(s.key, value);
    if (ok) await reload();
    return ok;
  }

  Future<void> reset(Setting s) async {
    await bridge.reset(s.key);
    await reload();
  }
}
