import 'package:dio/dio.dart';

import '../../../api/generated/relentless_api.dart';

/// The sync endpoints (SPEC §8.5), behind an interface so the engine can be
/// tested without HTTP.
abstract interface class SyncBackend {
  Future<SyncStatus> status();
  Future<SyncBatchResponse> send(SyncBatchRequest batch);
}

/// The sync endpoints for one hub (FR-DEV-12): Health Connect on Android,
/// Apple Health on iPhone. Health Connect leaves the hub out, as phones on
/// older builds do, so Android's calls are the same as before.
class ApiSyncBackend implements SyncBackend {
  ApiSyncBackend(this._api, [this._hub = SyncHub.healthConnect]);

  final RelentlessApi _api;
  final SyncHub _hub;

  bool get _appleHealth => _hub == SyncHub.appleHealth;

  /// Null for Health Connect: the server's default.
  SyncHub? get _query => _appleHealth ? _hub : null;

  @override
  Future<SyncStatus> status() => _api.deviceSync.getSyncStatus(hub: _query);

  /// The server checks each record against what it has, so a batch can take
  /// longer than an ordinary request's 30 seconds.
  static const sendTimeout = Duration(minutes: 2);

  @override
  Future<SyncBatchResponse> send(SyncBatchRequest batch) {
    final options = Options(receiveTimeout: sendTimeout);
    return _appleHealth
        ? _api.deviceSync.postSyncHealthkit(body: batch, options: options)
        : _api.deviceSync.postSyncHealthConnect(body: batch, options: options);
  }

  Future<SyncStatus> setEnabled(String key, bool enabled) =>
      _api.deviceSync.patchSyncTypesByKey(
        key: key,
        hub: _query,
        body: UpdateSyncTypeRequest(enabled: enabled),
      );

  /// Stops warning about quiet types until their data is back (FR-DEV-07).
  Future<SyncStatus> ignoreQuiet(List<String> keys) =>
      _api.deviceSync.postSyncIgnored(
        hub: _query,
        body: IgnoreQuietTypesRequest(types: keys),
      );

  /// Warns about a quiet type again.
  Future<SyncStatus> stopIgnoring(String key) =>
      _api.deviceSync.deleteSyncIgnoredByKey(key: key, hub: _query);

  Future<void> disconnect({required bool deleteData}) => _appleHealth
      ? _api.deviceSync.deleteSyncHealthkit(deleteData: deleteData)
      : _api.deviceSync.deleteSyncHealthConnect(deleteData: deleteData);
}
