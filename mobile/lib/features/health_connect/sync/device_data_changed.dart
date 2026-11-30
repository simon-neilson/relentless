import 'package:flutter_riverpod/flutter_riverpod.dart';

/// Counts the syncs that changed what's stored, such as the first sync of a
/// year of watch data. Charts and figures built from synced data watch it, so
/// they reload once a sync has finished rather than showing what was there
/// before it.
final deviceDataChangedProvider = NotifierProvider<DeviceDataChanged, int>(
  DeviceDataChanged.new,
);

class DeviceDataChanged extends Notifier<int> {
  @override
  int build() => 0;

  void changed() => state++;
}
