import 'package:dio/dio.dart';

import '../features/auth/token_store.dart';
import 'generated/relentless_api.dart';

/// Adds the access token to calls that need one, and renews the tokens when
/// the access token has expired (FR-ACC-02).
///
/// Refresh tokens work once, and presenting a used one (after a short grace
/// for retries) ends the whole session on the server. So only one refresh
/// ever runs at a time here, and it first re-reads the stored tokens, in case
/// background sync renewed them. A call that needs a token while a refresh is
/// under way waits for it, then uses the new token.
///
/// Whether a call needs a token comes from the generated client, which puts
/// each operation's OpenAPI security requirements in `extra`.
class AuthInterceptor extends Interceptor {
  AuthInterceptor({
    required this._dio,
    required this._tokens,
    required this._onSessionEnded,
    DateTime Function() clock = DateTime.now,
  }) : _now = clock;

  final Dio _dio;
  final TokenStore _tokens;

  /// Called when the server refuses the refresh token.
  final void Function() _onSessionEnded;
  final DateTime Function() _now;

  /// The refresh under way, if any. Everyone waits for this one.
  Future<AuthTokens>? _refreshing;

  /// Renew a little early, so a token doesn't lapse while its call is on the way.
  static const _expiryMargin = Duration(seconds: 30);
  static const _retriedKey = 'relentless.auth.retried';

  @override
  Future<void> onRequest(
    RequestOptions options,
    RequestInterceptorHandler handler,
  ) async {
    if (!_needsToken(options)) return handler.next(options);
    try {
      var tokens = await _currentTokens();
      if (tokens == null) {
        return handler.reject(_signedOut(options));
      }
      if (!tokens.accessExpiresAt.isAfter(_now().add(_expiryMargin))) {
        tokens = await _refresh();
      }
      options.headers['Authorization'] = 'Bearer ${tokens.accessToken}';
      handler.next(options);
    } on DioException catch (error) {
      handler.reject(error);
    }
  }

  @override
  Future<void> onError(
    DioException err,
    ErrorInterceptorHandler handler,
  ) async {
    final options = err.requestOptions;
    final unauthorised = err.response?.statusCode == 401;
    if (!unauthorised ||
        !_needsToken(options) ||
        options.extra[_retriedKey] == true) {
      return handler.next(err);
    }
    try {
      var tokens = await _currentTokens();
      if (tokens == null) return handler.next(err);
      // Another call may have renewed the tokens while this one was out.
      final sentWith = options.headers['Authorization'];
      if (sentWith == 'Bearer ${tokens.accessToken}') {
        tokens = await _refresh(refused: tokens.accessToken);
      }
      final retry = options.copyWith(
        headers: {
          ...options.headers,
          'Authorization': 'Bearer ${tokens.accessToken}',
        },
        extra: {...options.extra, _retriedKey: true},
      );
      handler.resolve(await _dio.fetch<dynamic>(retry));
    } on DioException catch (refreshError) {
      handler.next(refreshError);
    }
  }

  bool _needsToken(RequestOptions options) {
    final security = options.extra['openapi.security'];
    return security is List && security.isNotEmpty;
  }

  Future<AuthTokens?> _currentTokens() => _refreshing ?? _tokens.read();

  /// [refused] is an access token the server just turned down, so it doesn't
  /// count as fresh even if it hasn't expired.
  Future<AuthTokens> _refresh({String? refused}) =>
      _refreshing ??= _renew(refused).whenComplete(() => _refreshing = null);

  Future<AuthTokens> _renew(String? refused) async {
    // Background sync, in another isolate, may have renewed them already. Its
    // new tokens are in storage, and the old refresh token in memory is spent.
    final stale = await _tokens.reload();
    if (stale == null) throw _signedOut(RequestOptions());
    if (stale.accessToken != refused &&
        stale.accessExpiresAt.isAfter(_now().add(_expiryMargin))) {
      return stale;
    }
    try {
      final response = await AuthClient(_dio).postAuthRefresh(
        body: RefreshTokenRequest(refreshToken: stale.refreshToken),
      );
      final renewed = AuthTokens.fromResponse(response, now: _now());
      await _tokens.write(renewed);
      return renewed;
    } on DioException catch (error) {
      // The server refused the refresh token: it has expired, was revoked, or
      // was used already. Only signing in again helps. Network errors keep the
      // tokens, so the next call can try again.
      if (error.response?.statusCode case 400 || 401) {
        await _tokens.clear();
        _onSessionEnded();
      }
      rethrow;
    }
  }

  DioException _signedOut(RequestOptions options) => DioException(
    requestOptions: options,
    type: DioExceptionType.cancel,
    message: 'Not signed in.',
  );
}
