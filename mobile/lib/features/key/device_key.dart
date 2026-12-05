import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import '../../core/secure_storage.dart';

/// This phone's copy of the account's key (SPEC FR-KEY-03, FR-KEY-04), as
/// its `X-Relentless-Key` header carries it: `<copy id>.<secret>`. Kept in
/// secure storage, as the sign-in tokens are, so background sync can use it.
///
/// While the phone unlocks with the recovery code, that copy is held in
/// memory only ([useForNow]) until the phone has a copy of its own: a recovery
/// code is never written to the phone.
class DeviceKeyStore {
  DeviceKeyStore(this._storage);

  final FlutterSecureStorage _storage;
  static const _key = 'key.copy';

  String? _copy;
  String? _forNow;
  bool _loaded = false;

  /// The header value to send, if this phone holds a copy.
  Future<String?> read() async {
    if (_forNow != null) return _forNow;
    if (!_loaded) {
      _copy = await _storage.read(key: _key);
      _loaded = true;
    }
    return _copy;
  }

  /// Keeps this phone's own copy.
  Future<void> write(String copy) async {
    _forNow = null;
    _copy = copy;
    _loaded = true;
    await _storage.write(key: _key, value: copy);
  }

  /// Sends [copy] until [write] or [clear], without keeping it.
  void useForNow(String copy) => _forNow = copy;

  /// Stops sending what [useForNow] gave.
  void dropForNow() => _forNow = null;

  /// Forgets every copy: on signing out, or when the server no longer takes it.
  Future<void> clear() async {
    _forNow = null;
    _copy = null;
    _loaded = true;
    await _storage.delete(key: _key);
  }
}

final deviceKeyStoreProvider = Provider<DeviceKeyStore>(
  (ref) => DeviceKeyStore(secureStorage),
);

/// Whether the server answered `423 Locked`: the account is Private and this
/// phone holds no working copy of its key (FR-KEY-04). The app then asks the
/// person to unlock (FR-KEY-05).
class KeyLock extends Notifier<bool> {
  @override
  bool build() => false;

  void locked() => state = true;

  void unlocked() => state = false;
}

final keyLockProvider = NotifierProvider<KeyLock, bool>(KeyLock.new);
