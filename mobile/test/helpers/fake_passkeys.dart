import 'package:relentless/features/key/passkeys.dart';

/// What the made-up passkey makes for the salt: "made-up-prf-output".
const _madeUpPrfOutput = 'bWFkZS11cC1wcmYtb3V0cHV0';

/// The phone's passkeys for tests: one made-up passkey, or none.
class FakePasskeys implements Passkeys {
  FakePasskeys({
    this.credentialId = 'bWFkZS11cC1jcmVkZW50aWFs',
    this.secret = _madeUpPrfOutput,
    this.hasPrf = true,
    this.isAvailable = true,
  });

  final String credentialId;
  final String secret;
  final bool hasPrf;
  final bool isAvailable;

  /// The credential ids each request asked for.
  final asked = <List<String>>[];

  /// The accounts passkeys were made for.
  final made = <({String accountId, String name})>[];

  @override
  Future<bool> available() async => isAvailable;

  @override
  Future<PasskeySecret> make({
    required String accountId,
    required String name,
  }) async {
    made.add((accountId: accountId, name: name));
    if (!hasPrf) throw const NoPrf();
    return PasskeySecret(credentialId: credentialId, secret: secret);
  }

  @override
  Future<PasskeySecret> ask(List<String> credentialIds) async {
    asked.add(credentialIds);
    if (!hasPrf) throw const NoPrf();
    return PasskeySecret(credentialId: credentialId, secret: secret);
  }
}
