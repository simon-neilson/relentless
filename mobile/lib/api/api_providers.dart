import 'package:dio/dio.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../core/build_info.dart';
import '../core/clock.dart';
import '../core/sync/connection.dart';
import '../features/auth/session.dart';
import '../features/auth/token_store.dart';
import '../features/key/device_key.dart';
import 'api_config.dart';
import 'auth_interceptor.dart';
import 'generated/relentless_api.dart';
import 'key_interceptor.dart';
import 'problem_interceptor.dart';
import 'retry_interceptor.dart';
import '../core/secure_storage.dart';

final tokenStoreProvider = Provider<TokenStore>(
  (ref) => TokenStore(secureStorage),
);

/// The one Dio instance every API call goes through.
final dioProvider = Provider<Dio>((ref) {
  final dio = buildDio(
    tokens: ref.watch(tokenStoreProvider),
    onSessionEnded: () => ref.read(sessionProvider.notifier).ended(),
    keys: ref.watch(deviceKeyStoreProvider),
    onLocked: () => ref.read(keyLockProvider.notifier).locked(),
  );
  withReachability(ref, dio);
  // A read that got no answer goes once more before anything sees it (D82).
  dio.interceptors.insert(0, RetryOnceInterceptor(dio: dio));
  // Every failed request is a problem the owner should see (FR-ADM-15).
  dio.interceptors.add(ProblemInterceptor());
  ref.onDispose(dio.close);
  return dio;
});

/// Has every call through [dio] say whether the server can be reached
/// ([onlineProvider], NFR-UX-06).
Dio withReachability(Ref ref, Dio dio) {
  dio.interceptors.insert(
    0,
    ReachabilityInterceptor(
      onReached: () => ref.read(onlineProvider.notifier).reached(),
      onUnreachable: () => ref.read(onlineProvider.notifier).unreachable(),
    ),
  );
  return dio;
}

/// Options for a call made straight through Dio rather than the generated
/// client. They mark it as needing the access token, as the generated client
/// does, so [AuthInterceptor] adds it. Without them the call goes out signed
/// out, and the server answers 401.
final securedOptions = Options(
  extra: const {
    'openapi.security': [
      {'bearer': <String>[]},
    ],
  },
);

/// Sent with every request, so the server can say which client was used
/// (SPEC §8.5). Informational only: the server never trusts it for access.
const clientHeader = 'X-Relentless-Client';

/// `android/<version>` or `ios/<version>`.
String clientId({TargetPlatform? platform}) {
  final os = (platform ?? defaultTargetPlatform) == TargetPlatform.iOS
      ? 'ios'
      : 'android';
  return '$os/${BuildInfo.version.isEmpty ? 'dev' : BuildInfo.version}';
}

/// Sets up Dio for the API. Tests pass a fake [adapter] in place of the network.
///
/// With [keys], calls that need sign-in carry this phone's copy of the key, and
/// a `423 Locked` answer calls [onLocked] (FR-KEY-04).
Dio buildDio({
  required TokenStore tokens,
  required void Function() onSessionEnded,
  DeviceKeyStore? keys,
  void Function()? onLocked,
  HttpClientAdapter? adapter,
}) {
  final dio = Dio(
    BaseOptions(
      baseUrl: ApiConfig.baseUrl,
      connectTimeout: ApiConfig.connectTimeout,
      receiveTimeout: ApiConfig.receiveTimeout,
      headers: {clientHeader: clientId()},
    ),
  );
  if (adapter != null) dio.httpClientAdapter = adapter;
  dio.interceptors.add(
    AuthInterceptor(dio: dio, tokens: tokens, onSessionEnded: onSessionEnded),
  );
  if (keys != null) {
    dio.interceptors.add(
      KeyInterceptor(store: keys, onLocked: onLocked ?? () {}),
    );
  }
  return dio;
}

/// The generated API client (SPEC §8.2), one property per area: `auth`, `me`,
/// `consents`, `settings` and `privacy`.
final apiProvider = Provider<RelentlessApi>(
  (ref) => RelentlessApi(ref.watch(dioProvider)),
);

/// Pokes the API so a scaled-to-zero service starts while the splash plays
/// (NFR-UX-07). Nothing waits for the answer.
void wakeApi(Dio dio) {
  dio.get<void>('/actuator/health').ignore();
}

/// Pokes the API again when the app comes back to the front after a while,
/// so a server that went to sleep meanwhile starts while the screen shows the
/// phone's copy, rather than when the person next taps something
/// (NFR-PERF-03). Start-up does its own poke ([wakeApi]), so this one only
/// listens for the app coming back. Kept alive for as long as the app runs.
final apiWakerProvider = Provider<ApiWaker>((ref) {
  final waker = ApiWaker(
    wake: () => wakeApi(ref.read(dioProvider)),
    now: ref.read(clockProvider),
  );
  final lifecycle = AppLifecycleListener(onResume: waker.resumed);
  ref.onDispose(lifecycle.dispose);
  return waker;
});

/// Wakes the API on resume, at most once per [gap]: the server stays up for
/// some minutes after a call, so a quick look at another app needs no poke.
class ApiWaker {
  ApiWaker({required this._wake, required this._now}) {
    _last = _now();
  }

  final void Function() _wake;
  final DateTime Function() _now;

  /// When it was last poked. Start-up has just done so.
  late DateTime _last;

  static const gap = Duration(minutes: 5);

  void resumed() {
    final now = _now();
    if (now.difference(_last) < gap) return;
    _last = now;
    _wake();
  }
}
