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
}
