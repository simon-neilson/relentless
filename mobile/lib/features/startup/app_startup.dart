import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../routing/app_routes.dart';
import '../auth/session.dart';
import '../consent/consents_complete.dart';
import '../lock/app_lock.dart';
import '../lock/app_lock_settings.dart';
import '../profile/profile_setup.dart';
import '../reminders/reminders.dart';
import '../shell/goals_layout.dart';
import '../train/auto_adjust.dart';
import '../train/effort.dart';
import '../train/watch_link.dart';
import '../iphone/ios_preview.dart';

/// The work the app does while the splash plays, and where to go after it.
///
/// The splash waits for this as well as its own animation, so start-up work
/// hides behind the animation instead of adding to it (NFR-UX-07). The router
/// then sends people to the tour, sign-in, consent or the Quick profile if
/// they need them.
final appStartupProvider = FutureProvider<String>((ref) async {
  wakeApi(ref.read(dioProvider));

  final session = ref.read(sessionProvider.notifier);
  await session.restore();
  final reminders = ref.read(remindersProvider);
  if (ref.read(sessionProvider) != SessionStatus.signedIn) {
    // Nobody is signed in any more: cancel what was scheduled.
    reminders.refresh().ignore();
    return AppRoutes.today;
  }

  // Locks now; the lock screen shows once the splash hands over.
  await ref.read(appLockProvider.notifier).lockIfEnabled();
  reminders.refresh().ignore();

  // Check onboarding with the server. When the phone's copy already says
  // it's done, route with that and let the check finish behind: the router
  // follows if the answer changes, so a server that's still waking up
  // doesn't hold the splash. Otherwise wait a little for the server, as
  // someone mid-onboarding should land on the right step.
  Future<void> check(Future<void> refresh, {required bool known}) {
    final quiet = refresh.catchError((_) {});
    return known
        ? Future<void>.value()
        : quiet.timeout(const Duration(seconds: 3), onTimeout: () {});
  }

  final consented = ref.read(consentsCompleteProvider);
  final profiled = ref.read(profileSetupDoneProvider);
  await Future.wait([
    check(
      ref.read(consentsCompleteProvider.notifier).refresh(),
      known: consented,
    ),
    check(
      ref.read(profileSetupDoneProvider.notifier).refresh(),
      known: profiled,
    ),
  ]);
  ref.read(appLockSettingsProvider.notifier).sync().ignore();
  ref.read(goalsLayoutProvider.notifier).sync().catchError((_) {}).ignore();
  ref.read(effortScaleProvider.notifier).sync().catchError((_) {}).ignore();
  ref.read(autoAdjustProvider.notifier).sync().catchError((_) {}).ignore();
  ref.read(watchEnabledProvider.notifier).sync().catchError((_) {}).ignore();
  ref.read(iosPreviewProvider.notifier).sync().catchError((_) {}).ignore();

  // Opened from a reminder: go where it points (FR-NOT-01).
  return await reminders.launchRoute() ?? AppRoutes.today;
});
