import 'dart:convert';
import 'dart:math';

import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import 'approval_crypto.dart';
import 'device_key.dart';
import 'passkeys.dart';

/// The account's key: its custody and copies (SPEC §4.23).
final keyStatusProvider = FutureProvider.autoDispose<KeyStatusResponse>(
  (ref) => ref.watch(apiProvider).yourKey.getMeKey(),
);

/// What this phone is listed as among the key's copies.
String thisDeviceLabel({TargetPlatform? platform}) =>
    (platform ?? defaultTargetPlatform) == TargetPlatform.iOS
    ? 'iPhone'
    : 'Android phone';

/// A request to be approved from another device, as this phone shows it.
class PendingApproval {
  PendingApproval(this.id, this.code, this.expiresAt, this._pair);

  final String id;

  /// Six digits, to type on the device that's unlocked.
  final String code;
  final DateTime expiresAt;
  final ApprovalKeyPair _pair;
}

/// How a request to be approved stands when the phone asks again.
enum ApprovalOutcome { waiting, approved, expired }

/// Gets this phone a copy of a Private account's key (FR-KEY-05), and makes
/// and removes the person's copies from Your key (FR-KEY-03).
///
/// A copy's header value (`<copy id>.<secret>`) is kept in [DeviceKeyStore]
/// and never shown or logged.
class KeyUnlocker {
  KeyUnlocker(this._ref);

  final Ref _ref;
  final _random = Random.secure();

  YourKeyClient get _api => _ref.read(apiProvider).yourKey;
  DeviceKeyStore get _store => _ref.read(deviceKeyStoreProvider);

  /// Asks to be approved from another device: makes a key pair that only
  /// this phone holds, and gets the code to type there.
  Future<PendingApproval> startApproval() async {
    final pair = await ApprovalKeyPair.generate();
    final started = await _api.postMeKeyApprovals(
      body: StartKeyApprovalRequest(
        label: thisDeviceLabel(),
        publicKey: pair.publicKeyBase64,
      ),
    );
    return PendingApproval(
      started.id!,
      started.code!,
      started.expiresAt!,
      pair,
    );
  }

  /// Asks whether [pending] was approved. Once it was, opens and keeps this
  /// phone's own copy, and the phone is unlocked.
  Future<ApprovalOutcome> collect(PendingApproval pending) async {
    final view = await _api.getMeKeyApprovalsById(id: pending.id);
    switch (view.status) {
      case KeyApprovalViewStatus.approved when view.sealedCopy != null:
        final copy = await pending._pair.open(view.sealedCopy!);
        await _store.write(copy);
        _unlocked();
        return ApprovalOutcome.approved;
      case KeyApprovalViewStatus.expired:
        return ApprovalOutcome.expired;
      default:
        return DateTime.now().isAfter(pending.expiresAt)
            ? ApprovalOutcome.expired
            : ApprovalOutcome.waiting;
    }
  }

  /// Unlocks with the recovery code, then adds this phone's own copy, so the
  /// code is never kept on the phone. Throws as the API does when the code
  /// doesn't open the key (`423`).
  Future<void> unlockWithRecoveryCode(String code) async {
    final status = await _api.getMeKey();
    final recovery = status.copies
        ?.where((copy) => copy.kind == KeyCopyViewKind.recovery)
        .firstOrNull;
    if (recovery?.id == null) throw const NoRecoveryCode();
    _store.useForNow('${recovery!.id}.${recoverySecret(code)}');
    try {
      await addThisDevice();
    } finally {
      _store.dropForNow();
    }
    _unlocked();
  }

  /// The account's passkey copies, which a passkey can open (FR-KEY-03).
  Future<List<KeyCopyView>> passkeyCopies() async {
    final status = await _api.getMeKey();
    return [
      for (final copy in status.copies ?? const <KeyCopyView>[])
        if (copy.kind == KeyCopyViewKind.passkey &&
            copy.id != null &&
            copy.credentialId != null)
          copy,
    ];
  }

  /// Whether to offer a passkey first: the account has a passkey copy and
  /// this phone can use passkeys.
  Future<bool> offersPasskey() async =>
      (await passkeyCopies()).isNotEmpty &&
      await _ref.read(passkeysProvider).available();

  /// Unlocks with one of the account's passkeys, then adds this phone's own
  /// copy, as the recovery code does. Throws [PasskeyCancelled] when the
  /// person closes the prompt, [NoPrf] when the passkey can't make the
  /// secret, and [NoMatchingPasskey] when the one chosen holds no copy.
  Future<void> unlockWithPasskey() async {
    final copies = await passkeyCopies();
    final used = await _ref.read(passkeysProvider).ask([
      for (final copy in copies) copy.credentialId!,
    ]);
    final copy = copies
        .where((c) => _sameId(c.credentialId!, used.credentialId))
        .firstOrNull;
    if (copy == null) throw const NoMatchingPasskey();
    _store.useForNow('${copy.id}.${used.secret}');
    try {
      await addThisDevice();
    } finally {
      _store.dropForNow();
    }
    _unlocked();
  }

  /// Makes a passkey and adds its copy of the key (FR-KEY-03). In Private
  /// the request has to be unlocked already.
  Future<void> addPasskey() async {
    final me = await _ref.read(apiProvider).me.getMe();
    final made = await _ref
        .read(passkeysProvider)
        .make(accountId: me.id!, name: me.email ?? 'Relentless');
    await _api.postMeKeyCopies(
      body: AddKeyCopyRequest(
        kind: AddKeyCopyRequestKind.passkey,
        label: 'Passkey',
        secret: made.secret,
        credentialId: made.credentialId,
      ),
    );
  }

  /// Adds this phone's own copy and keeps it, replacing any it had. In
  /// Private the request has to be unlocked already.
  Future<void> addThisDevice() async {
    final secret = _base64Url(
      List.generate(32, (_) => _random.nextInt(256), growable: false),
    );
    final copy = await _api.postMeKeyCopies(
      body: AddKeyCopyRequest(
        kind: AddKeyCopyRequestKind.device,
        label: thisDeviceLabel(),
        secret: secret,
      ),
    );
    await _store.write('${copy.id}.$secret');
  }

  /// Whether this phone holds a copy.
  Future<bool> hasCopy() async => (await _store.read()) != null;

  /// The id of this phone's copy, to mark it in the list.
  Future<String?> thisCopyId() async {
    final copy = await _store.read();
    return copy?.substring(0, copy.indexOf('.'));
  }

  /// Approves a new device by the code it shows (FR-KEY-05). False when no
  /// waiting device shows it.
  Future<bool> approve(String code) async {
    try {
      await _api.postMeKeyApprovalsApprove(body: ApproveKeyRequest(code: code));
      return true;
    } on Object catch (error) {
      if (ApiProblem.from(error).status == 404) return false;
      rethrow;
    }
  }

  /// Removes a copy. Removing this phone's own makes it forget it too.
  Future<void> remove(String copyId) async {
    await _api.deleteMeKeyCopiesById(id: copyId);
    if (await thisCopyId() == copyId) await _store.clear();
  }

  /// A new recovery code, shown once. The old one stops working.
  Future<String> newRecoveryCode() async =>
      (await _api.postMeKeyRecoveryCode()).code!;

  /// Goes Private (FR-KEY-02): after this phone has a copy of its own and a
  /// recovery code was made, Relentless's copy is erased.
  Future<KeyStatusResponse> goPrivate() => _api.postMeKeyPrivate();

  /// Back to Standard: Relentless keeps a copy again.
  Future<KeyStatusResponse> goStandard() => _api.postMeKeyStandard();

  void _unlocked() {
    _ref.read(keyLockProvider.notifier).unlocked();
    // Every screen asks again, now with the key.
    _ref.invalidate(dioProvider);
  }
}

/// The secret a recovery code stands for, as the server takes it: its letters
/// and digits, upper case, without the dashes or spaces it's written with,
/// then base64url.
String recoverySecret(String code) => _base64Url(
  ascii.encode(code.replaceAll(RegExp('[^A-Za-z0-9]'), '').toUpperCase()),
);

String _base64Url(List<int> bytes) =>
    base64Url.encode(bytes).replaceAll('=', '');

bool _sameId(String a, String b) =>
    a.replaceAll('=', '') == b.replaceAll('=', '');

/// The passkey chosen holds no copy of this account's key.
class NoMatchingPasskey implements Exception {
  const NoMatchingPasskey();
}

/// The account has no recovery code to unlock with.
class NoRecoveryCode implements Exception {
  const NoRecoveryCode();
}

final keyUnlockerProvider = Provider<KeyUnlocker>(KeyUnlocker.new);
