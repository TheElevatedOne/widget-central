import 'package:flutter/material.dart';

import '../bridge.dart';
import '../store.dart';

/// [AccessPage] as a screen of its own.
class AccessScreen extends StatelessWidget {
  const AccessScreen({super.key, required this.store});

  final Store store;

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: const Text('Access and background')),
        body: ListenableBuilder(
          listenable: store,
          builder: (context, _) => AccessPage(bridge: store.bridge, status: store.status, onChanged: store.reload),
        ),
      );
}

/// Permissions and what keeps the widget running in the background.
class AccessPage extends StatelessWidget {
  const AccessPage({super.key, required this.bridge, required this.status, required this.onChanged});

  final CentralBridge bridge;
  final Status status;

  /// Called after a permission request so the status is read again.
  final VoidCallback onChanged;

  @override
  Widget build(BuildContext context) {
    final s = status;
    return ListView(
      padding: const EdgeInsets.only(bottom: 24),
      children: [
        _ClockCard(status: s),
        _PermissionTile(
          key: const Key('perm_notifications'),
          icon: Icons.notifications_active_outlined,
          title: 'Notification access',
          description: 'Music info and controls, and instant updates of battery, volume, brightness and alarm. '
              'Also keeps the clock ticking without a notification.',
          granted: s.notificationAccess,
          action: 'Open settings',
          onTap: bridge.openNotificationAccess,
        ),
        _PermissionTile(
          key: const Key('perm_battery'),
          icon: Icons.battery_saver_outlined,
          title: 'Unrestricted battery use',
          description: 'Lets the clock service restart in the background after the system or a launcher '
              'stopped it. Recommended with Nova and on phones with aggressive battery savers.',
          granted: s.batteryUnrestricted,
          action: 'Allow',
          onTap: bridge.requestBatteryExemption,
        ),
        _PermissionTile(
          key: const Key('perm_location'),
          icon: Icons.location_on_outlined,
          title: 'Location',
          description: 'Weather for where you are. You can enter a manual location on the Weather page instead.',
          granted: s.location,
          action: 'Grant',
          onTap: () async {
            await bridge.requestLocation();
            onChanged();
          },
        ),
        _PermissionTile(
          key: const Key('perm_background_location'),
          icon: Icons.share_location_outlined,
          title: 'Location in the background',
          description: 'Lets the 15-minute weather refresh follow you while the app is closed. '
              'Choose "Allow all the time".',
          granted: s.backgroundLocation,
          enabled: s.location,
          action: 'Grant',
          onTap: () async {
            final ok = await bridge.requestBackgroundLocation();
            if (!ok) await bridge.openAppSettings();
            onChanged();
          },
        ),
      ],
    );
  }
}

class _ClockCard extends StatelessWidget {
  const _ClockCard({required this.status});

  final Status status;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final (icon, title, text, ok) = switch (status.clockSource) {
      ClockSource.listener => (
          Icons.check_circle,
          'Clock is live',
          'Redrawn by the notification listener, no notification needed.',
          true,
        ),
      ClockSource.service => (
          Icons.check_circle,
          'Clock is live',
          'Redrawn by the background clock service. Its notification can be turned off in the system settings, '
              'or grant notification access to remove it.',
          true,
        ),
      ClockSource.none => (
          Icons.error_outline,
          status.widgetCount == 0 ? 'No widget on the home screen' : 'Clock is not running',
          status.widgetCount == 0
              ? 'Add a widget; the clock starts with it.'
              : 'Grant notification access or unrestricted battery use below so it can run in the background.',
          false,
        ),
    };
    return Card(
      margin: const EdgeInsets.fromLTRB(16, 16, 16, 8),
      color: ok ? scheme.primaryContainer : scheme.errorContainer,
      child: ListTile(
        leading: Icon(icon, color: ok ? scheme.onPrimaryContainer : scheme.onErrorContainer),
        title: Text(title),
        subtitle: Text(text),
      ),
    );
  }
}

class _PermissionTile extends StatelessWidget {
  const _PermissionTile({
    super.key,
    required this.icon,
    required this.title,
    required this.description,
    required this.granted,
    required this.action,
    required this.onTap,
    this.enabled = true,
  });

  final IconData icon;
  final String title;
  final String description;
  final bool granted;
  final String action;
  final VoidCallback onTap;
  final bool enabled;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return ListTile(
      enabled: enabled,
      leading: Icon(icon),
      title: Text(title),
      subtitle: Text(description),
      isThreeLine: true,
      trailing: granted
          ? Chip(
              avatar: Icon(Icons.check, size: 18, color: scheme.primary),
              label: const Text('Granted'),
              visualDensity: VisualDensity.compact,
            )
          : FilledButton.tonal(onPressed: enabled ? onTap : null, child: Text(action)),
      onTap: granted && enabled ? onTap : null,
    );
  }
}
