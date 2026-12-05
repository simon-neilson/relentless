import 'package:dio/dio.dart';

import '../features/key/device_key.dart';

/// The header a request unlocks a Private account's data with (SPEC §8.5).
const keyHeader = 'X-Relentless-Key';

/// Adds this phone's copy of the key to calls that need sign-in, and reports
/// `423 Locked`, when the account is Private and this phone can't unlock it
/// (FR-KEY-04). The copy goes only to the API, over TLS, and is never logged.
class KeyInterceptor extends Interceptor {
  KeyInterceptor({required this._store, required this._onLocked});

  final DeviceKeyStore _store;
  final void Function() _onLocked;

  @override
  Future<void> onRequest(
    RequestOptions options,
    RequestInterceptorHandler handler,
  ) async {
    final security = options.extra['openapi.security'];
    if (security is List &&
        security.isNotEmpty &&
        !options.headers.containsKey(keyHeader)) {
      final copy = await _store.read();
      if (copy != null) options.headers[keyHeader] = copy;
    }
    handler.next(options);
  }

  @override
  void onError(DioException err, ErrorInterceptorHandler handler) {
    if (err.response?.statusCode == 423) _onLocked();
    handler.next(err);
  }
}
