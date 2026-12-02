import 'package:flutter/foundation.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/api_providers.dart';
import 'package:relentless/features/auth/token_store.dart';

void main() {
  test('every call says which client it comes from (SPEC §8.5)', () {
    final dio = buildDio(
      tokens: TokenStore(const FlutterSecureStorage()),
      onSessionEnded: () {},
    );

    expect(dio.options.headers[clientHeader], startsWith('android/'));
    expect(clientId(platform: TargetPlatform.iOS), startsWith('ios/'));
    expect(clientId(platform: TargetPlatform.android), 'android/dev');
  });
}
