import 'dart:convert';

import 'package:cryptography/cryptography.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/key/approval_crypto.dart';

void main() {
  test('opens a copy the server sealed to this phone', () async {
    // Made by the server's ApprovalSeal for a made-up copy.
    final pair = await ApprovalKeyPair.fromPrivateKey(
      base64Url.decode(
        base64Url.normalize('5OROHDsCgpFGJngDv7cb71ptvBsMihkoHDrQxIsP2E0'),
      ),
    );
    expect(pair.publicKeyBase64, '3E5WplsAuDd-Yf8cIRyERxNFgsK3JU1HajcWLN8GPl0');

    final header = await pair.open(
      'OYKQUIYgXAjSo-PVXyeWnYZK3kzKTmwtsxIVxOeMixg6vUQNYXNh1DpuxUCFcAIvPErK-RO1R'
      '-KZvuf5dGzIqU4efuSOlNTlQuJHjAWeDkgzfp9y7GqpiQI4sAqhquygtA1eiDbE-kXmND3bGW'
      'QExrfmoQyZxHTd',
    );

    expect(
      header,
      '00000000-0000-4000-8000-000000000001.c2VjcmV0LWZvci1hLXRlc3Q',
    );
  });

  test('another phone can\'t open it', () async {
    final other = await ApprovalKeyPair.generate();
    expect(
      () => other.open(
        'OYKQUIYgXAjSo-PVXyeWnYZK3kzKTmwtsxIVxOeMixg6vUQNYXNh1DpuxUCFcAIvPErK-RO1'
        'R-KZvuf5dGzIqU4efuSOlNTlQuJHjAWeDkgzfp9y7GqpiQI4sAqhquygtA1eiDbE-kXmND3'
        'bGWQExrfmoQyZxHTd',
      ),
      throwsA(isA<SecretBoxAuthenticationError>()),
    );
  });
}
