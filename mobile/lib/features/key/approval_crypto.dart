import 'dart:convert';

import 'package:cryptography/cryptography.dart';

/// A new phone's key pair for being approved from another device (SPEC
/// FR-KEY-05, ADR 0011): the server seals this phone's own copy of the key to
/// its X25519 public key, so only this phone can open it. Made fresh for each
/// request and never kept.
///
/// Opens what the server's `ApprovalSeal` makes: the ephemeral public key (32
/// bytes), a 12-byte nonce, and AES-256-GCM ciphertext with its 16-byte tag,
/// under a key from HKDF-SHA256 over the shared secret, salted with both
/// public keys.
class ApprovalKeyPair {
  ApprovalKeyPair._(this._pair, this.publicKey);

  final SimpleKeyPair _pair;

  /// The raw 32-byte public key.
  final List<int> publicKey;

  static final _x25519 = X25519();
  static final _info = utf8.encode('relentless device approval v1');
  static const _keyBytes = 32;
  static const _nonceBytes = 12;
  static const _tagBytes = 16;

  static Future<ApprovalKeyPair> generate() async {
    final pair = await _x25519.newKeyPair();
    return ApprovalKeyPair._(pair, (await pair.extractPublicKey()).bytes);
  }

  /// From a raw 32-byte private key: for tests.
  static Future<ApprovalKeyPair> fromPrivateKey(List<int> privateKey) async {
    final pair = await _x25519.newKeyPairFromSeed(privateKey);
    return ApprovalKeyPair._(pair, (await pair.extractPublicKey()).bytes);
  }

  /// The public key as the API takes it: base64url, without padding.
  String get publicKeyBase64 => base64Url.encode(publicKey).replaceAll('=', '');

  /// Opens a sealed copy (base64url) into the header value it holds.
  Future<String> open(String sealedBase64) async {
    final sealed = base64Url.decode(base64Url.normalize(sealedBase64));
    if (sealed.length < _keyBytes + _nonceBytes + _tagBytes) {
      throw const FormatException('Too short to be a sealed copy');
    }
    final ephemeral = sealed.sublist(0, _keyBytes);
    final nonce = sealed.sublist(_keyBytes, _keyBytes + _nonceBytes);
    final cipherText = sealed.sublist(
      _keyBytes + _nonceBytes,
      sealed.length - _tagBytes,
    );
    final tag = sealed.sublist(sealed.length - _tagBytes);
    final shared = await _x25519.sharedSecretKey(
      keyPair: _pair,
      remotePublicKey: SimplePublicKey(ephemeral, type: KeyPairType.x25519),
    );
    final key = await Hkdf(hmac: Hmac.sha256(), outputLength: 32).deriveKey(
      secretKey: shared,
      nonce: [...ephemeral, ...publicKey],
      info: _info,
    );
    final opened = await AesGcm.with256bits().decrypt(
      SecretBox(cipherText, nonce: nonce, mac: Mac(tag)),
      secretKey: key,
    );
    return ascii.decode(opened);
  }
}
