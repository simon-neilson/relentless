import 'dart:convert';

import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import '../../api/generated/relentless_api.dart';

/// The access and refresh tokens for the signed-in user (FR-ACC-02).
class AuthTokens {
  const AuthTokens({
    required this.accessToken,
    required this.accessExpiresAt,
    required this.refreshToken,
    required this.refreshExpiresAt,
  });

  factory AuthTokens.fromResponse(
    TokenResponse response, {
    required DateTime now,
  }) => AuthTokens(
    accessToken: response.accessToken!,
    accessExpiresAt: now.add(Duration(seconds: response.expiresIn!)),
    refreshToken: response.refreshToken!,
    refreshExpiresAt: now.add(
      Duration(seconds: response.refreshTokenExpiresIn!),
    ),
  );

  factory AuthTokens.fromJson(Map<String, dynamic> json) => AuthTokens(
    accessToken: json['accessToken'] as String,
    accessExpiresAt: DateTime.parse(json['accessExpiresAt'] as String),
    refreshToken: json['refreshToken'] as String,
    refreshExpiresAt: DateTime.parse(json['refreshExpiresAt'] as String),
  );

  final String accessToken;
  final DateTime accessExpiresAt;
  final String refreshToken;
  final DateTime refreshExpiresAt;

  Map<String, dynamic> toJson() => {
    'accessToken': accessToken,
    'accessExpiresAt': accessExpiresAt.toIso8601String(),
    'refreshToken': refreshToken,
    'refreshExpiresAt': refreshExpiresAt.toIso8601String(),
  };
}

/// Keeps the tokens in the platform's secure storage (SPEC §8.2, §9.3): the
/// Android Keystore encrypts them. They're also held in memory once read, so
/// re-read them with [reload] before renewing.
///
/// Both tokens are written as one entry, so a refresh can never leave a new
/// access token next to an old refresh token.
class TokenStore {
  TokenStore(this._storage);

  final FlutterSecureStorage _storage;
  static const _key = 'auth.tokens';

  AuthTokens? _tokens;
  bool _loaded = false;

  Future<AuthTokens?> read() async {
    if (!_loaded) {
      final stored = await _storage.read(key: _key);
      _tokens = stored == null
          ? null
          : AuthTokens.fromJson(jsonDecode(stored) as Map<String, dynamic>);
      _loaded = true;
    }
    return _tokens;
  }

  /// Reads the stored tokens again, ignoring the copy in memory. Background
  /// sync runs in another isolate with its own store, and may have renewed
  /// the tokens since this one last looked.
  Future<AuthTokens?> reload() {
    _loaded = false;
    return read();
  }

  Future<void> write(AuthTokens tokens) async {
    _tokens = tokens;
    _loaded = true;
    await _storage.write(key: _key, value: jsonEncode(tokens.toJson()));
  }

  Future<void> clear() async {
    _tokens = null;
    _loaded = true;
    await _storage.delete(key: _key);
  }
}
