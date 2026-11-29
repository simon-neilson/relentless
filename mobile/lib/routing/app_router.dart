import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../features/profile/profile_screen.dart';
import '../features/shell/app_shell.dart';
import '../features/shell/app_tab.dart';
import '../features/shell/placeholder_tab.dart';
import '../features/startup/splash_screen.dart';
import '../theme/tokens.g.dart';
import 'app_routes.dart';

/// The app's routes (SPEC §7.3): the splash, then the five tabs, with Profile
/// opening over them.
final routerProvider = Provider<GoRouter>((ref) {
  final router = GoRouter(
    initialLocation: AppRoutes.splash,
    routes: [
      GoRoute(
        path: AppRoutes.splash,
        pageBuilder: (_, _) => const NoTransitionPage(child: SplashScreen()),
      ),
      StatefulShellRoute.indexedStack(
        // The app fades in over the end of the splash.
        pageBuilder: (_, state, shell) =>
            _fadeIn(state, AppShell(shell: shell)),
        branches: [
          for (final tab in AppTab.values)
            StatefulShellBranch(
              routes: [
                GoRoute(
                  path: tab.path,
                  builder: (_, _) => PlaceholderTab(tab: tab),
                ),
              ],
            ),
        ],
      ),
      GoRoute(
        path: AppRoutes.profile,
        builder: (_, _) => const ProfileScreen(),
      ),
    ],
  );
  ref.onDispose(router.dispose);
  return router;
});

Page<void> _fadeIn(GoRouterState state, Widget child) => CustomTransitionPage(
  key: state.pageKey,
  child: child,
  transitionDuration: TokenMotion.slow,
  transitionsBuilder: (_, animation, _, child) => FadeTransition(
    opacity: CurvedAnimation(parent: animation, curve: TokenMotion.ease),
    child: child,
  ),
);
