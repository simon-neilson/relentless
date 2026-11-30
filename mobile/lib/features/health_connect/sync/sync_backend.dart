import 'package:dio/dio.dart';

import '../../../api/generated/relentless_api.dart';

/// The sync endpoints (SPEC §8.5), behind an interface so the engine can be
/// tested without HTTP.
abstract interface class SyncBackend {
  Future<SyncStatus> status();
  Future<SyncBatchResponse> send(SyncBatchRequest batch);
}

class ApiSyncBackend implements SyncBackend {
  ApiSyncBackend(this._api);

  final RelentlessApi _api;

  @override
  Future<SyncStatus> status() => _api.deviceSync.getSyncStatus();

  /// The server checks each record against what it has, so a batch can take
  /// longer than an ordinary request's 30 seconds.
  static const sendTimeout = Duration(minutes: 2);

  @override
  Future<SyncBatchResponse> send(SyncBatchRequest batch) =>
      _api.deviceSync.postSyncHealthConnect(
        body: batch,
        options: Options(receiveTimeout: sendTimeout),
      );

  Future<SyncStatus> setEnabled(String key, bool enabled) =>
      _api.deviceSync.patchSyncTypesByKey(
        key: key,
        body: UpdateSyncTypeRequest(enabled: enabled),
      );

  Future<void> disconnect({required bool deleteData}) =>
      _api.deviceSync.deleteSyncHealthConnect(deleteData: deleteData);
}
