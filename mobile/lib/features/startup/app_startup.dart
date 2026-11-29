import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../routing/app_routes.dart';
import '../auth/session.dart';
import '../consent/consents_complete.dart';
import '../lock/app_lock.dart';
import '../lock/app_lock_settings.dart';

/// The work the app does while the splash plays, and where to go after it.
///
/// The splash waits for this as well as its own animation, so start-up work
/// hides behind the animation instead of adding to it (NFR-UX-07). The router
/// then sends people to the tour, sign-in or consent if they need them.
final appStartupProvider = FutureProvider<String>((ref) async {
  wakeApi(ref.read(dioProvider));

  final session = ref.read(sessionProvider.notifier);
  await session.restore();
  if (ref.read(sessionProvider) != SessionStatus.signedIn) {
    return AppRoutes.today;
  }

  // Locks now; the lock screen shows once the splash hands over.
  await ref.read(appLockProvider.notifier).lockIfEnabled();

  // Check onboarding with the server, but don't hold the splash for long:
  // the copy on the phone is good enough to route with.
  await ref
      .read(consentsCompleteProvider.notifier)
      .refresh()
      .timeout(const Duration(seconds: 3))
      .catchError((_) {});
  ref.read(appLockSettingsProvider.notifier).sync().ignore();

  return AppRoutes.today;
});
