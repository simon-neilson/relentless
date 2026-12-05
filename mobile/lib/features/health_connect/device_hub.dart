import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../iphone/ios_preview.dart';

/// Where a phone's health data comes from (FR-DEV-12): Health Connect on
/// Android, Apple Health on iPhone.
enum DeviceHub { healthConnect, appleHealth }

/// The hub this phone syncs with, or null where it has none yet. Every way
/// into device data (connecting, sync status, sync on open, background sync,
/// writing sessions) checks this rather than the platform, so the iPhone app
/// shows none of Health Connect's screens (DESIGN IPHONE.md §1). Apple Health
/// is built but untested on a real iPhone, so it waits behind `ios.preview`.
final deviceHubProvider = Provider<DeviceHub?>(
  (ref) => switch (defaultTargetPlatform) {
    TargetPlatform.android => DeviceHub.healthConnect,
    TargetPlatform.iOS when ref.watch(iosPreviewProvider) =>
      DeviceHub.appleHealth,
    _ => null,
  },
);
