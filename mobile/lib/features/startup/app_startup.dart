import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../routing/app_routes.dart';

/// The work the app does while the splash plays, and where to go after it.
///
/// The splash waits for this as well as its own animation, so start-up work
/// hides behind the animation instead of adding to it (NFR-UX-07). Sign-in,
/// the welcome tour and waking the API add their steps here.
final appStartupProvider = FutureProvider<String>((ref) async {
  return AppRoutes.today;
});
