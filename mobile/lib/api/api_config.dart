import 'package:dio/dio.dart';

/// Where the API lives (SPEC §8.1).
///
/// Builds talk to the deployed API on Cloud Run unless told otherwise. To use
/// a backend running on this computer from the Android emulator:
///
///   flutter run --dart-define=API_BASE_URL=http://10.0.2.2:8081
abstract final class ApiConfig {
  static const baseUrl = String.fromEnvironment(
    'API_BASE_URL',
    defaultValue: 'https://relentless-api-t6hxkpnk5a-ts.a.run.app',
  );

  static const connectTimeout = Duration(seconds: 10);

  /// Generous, because the service scales to zero and the first call after a
  /// quiet spell waits for it to start.
  static const receiveTimeout = Duration(seconds: 30);

  /// For calls that wait on Claude, such as an interview step or reading an
  /// upload: the server allows up to three minutes for these.
  static const aiReceiveTimeout = Duration(minutes: 3);

  /// For a turn with the coach in Log: a message, photos or an answer. The
  /// server gives a turn up to its task's time limit (two minutes or more,
  /// as each user sets it), and Cloud Run ends any request at five minutes,
  /// so the app waits as long as that. Giving up sooner made a message the
  /// coach was still working on look as if it had failed.
  static const turnReceiveTimeout = Duration(minutes: 5);

  /// For opening a demo: one nobody has opened since an update is built on
  /// the spot, which can take a minute or two, and Cloud Run ends any request
  /// at five minutes.
  static const demoReceiveTimeout = Duration(minutes: 5);
}

/// Request options for a call that waits on Claude.
final aiCall = Options(receiveTimeout: ApiConfig.aiReceiveTimeout);
