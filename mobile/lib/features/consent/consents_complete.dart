import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/device_store.dart';

/// Whether the signed-in user's consents let the app go on. Until they do,
/// the app shows only the consent screen.
///
/// That takes all four at their current versions (FR-ACC-03), with one
/// exception: someone who withdrew AI processing keeps the app, without its
/// AI features (FR-DATA-04). See [ConsentRules].
///
/// Kept on the phone too, so start-up can decide where to go without waiting
/// for the network.
final consentsCompleteProvider = NotifierProvider<ConsentsComplete, bool>(
  ConsentsComplete.new,
);

class ConsentsComplete extends Notifier<bool> {
  @override
  bool build() =>
      ref.read(deviceStoreProvider).getBool(DeviceKeys.consentsComplete) ??
      false;

  /// Asks the server.
  Future<void> refresh() async {
    await update(await ref.read(apiProvider).consents.getMeConsents());
  }

  /// Takes the server's answer to reading or changing the consents.
  Future<void> update(ConsentsResponse response) async {
    final complete = ConsentRules.allowApp(response);
    await ref
        .read(deviceStoreProvider)
        .setBool(DeviceKeys.consentsComplete, complete);
    state = complete;
  }

  /// On sign-out: the next person to sign in starts from their own answers.
  Future<void> forget() async {
    await ref.read(deviceStoreProvider).remove(DeviceKeys.consentsComplete);
    state = false;
  }
}

/// What the app makes of the user's consents.
abstract final class ConsentRules {
  /// The consents someone can withdraw and keep their account. The terms and
  /// the privacy notice end only when the account is deleted.
  static const withdrawable = {
    ConsentStatusKind.healthData,
    ConsentStatusKind.aiProcessing,
  };

  /// Whether [consent] is AI processing that the user withdrew. They chose to
  /// go without it, so it isn't asked for again as the others are (FR-DATA-04).
  static bool isAiOptOut(ConsentStatus consent) =>
      consent.kind == ConsentStatusKind.aiProcessing &&
      consent.current != true &&
      consent.withdrawnAt != null;

  /// Whether the app can go on. The server's `complete` means all four are
  /// current, which is stricter: it stays false after AI processing is
  /// withdrawn.
  static bool allowApp(ConsentsResponse response) {
    final consents = response.consents ?? const [];
    return consents.isNotEmpty &&
        consents.every(
          (consent) => consent.current == true || isAiOptOut(consent),
        );
  }
}
