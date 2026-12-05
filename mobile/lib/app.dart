import 'package:flutter_localizations/flutter_localizations.dart'
    show GlobalWidgetsLocalizations;
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import 'api/api_providers.dart';
import 'core/build_info.dart';
import 'features/ai/simulated_ai_banner.dart';
import 'features/auth/demo_banner.dart';
import 'features/key/unlock_key_screen.dart';
import 'features/lock/lock_screen.dart';
import 'features/problems/problem_providers.dart';
import 'features/problems/something_off_tab.dart';
import 'features/reminders/reminders.dart';
import 'features/train/watch_link.dart';
import 'features/update/update_gate.dart';
import 'l10n/app_localizations.dart';
import 'routing/app_router.dart';
import 'theme/app_theme.dart';
import 'ui/bottom_insets.dart';

class RelentlessApp extends ConsumerWidget {
  const RelentlessApp({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final router = ref.watch(routerProvider);
    // Kept alive and listening for as long as the app runs (FR-NOT-01).
    ref.watch(remindersProvider);
    // Reports every problem the app meets, for as long as it runs (FR-ADM-15).
    ref.watch(problemReporterProvider);
    // Wakes the server when the app comes back to the front (NFR-PERF-03).
    ref.watch(apiWakerProvider);
    // The link to the watch app, while `watch.enabled` is on (SPEC §8.9).
    ref.watch(watchLinkProvider);
    return MaterialApp.router(
      onGenerateTitle: (context) => AppLocalizations.of(context).appTitle,
      theme: AppTheme.dark(),
      themeMode: ThemeMode.dark,
      routerConfig: router,
      // The build label sits over everything, the lock screen too, so every
      // screenshot shows which build it's from (temporary, see BuildInfo).
      // The simulated-AI strip does too, so no test screen passes for prod,
      // and the demo strip says a demo account is shared (FR-ACC-12).
      // A keyboard inset left behind after the keyboard has gone would cut
      // every screen short, so it only counts while typing. Something's off
      // sits under the locks, so it never shows over them (FR-ADM-16).
      builder: (context, child) => KeyboardInsetGuard(
        child: BuildLabel(
          // Over everything but the build label: a strip while a newer
          // build is ready, a screen while this one is too old (§4.29).
          child: AppUpdateGate(
            child: SimulatedAiBanner(
              child: DemoBanner(
                child: AppLockGate(
                  child: KeyLockGate(
                    child: SomethingOffAnywhere(child: child!),
                  ),
                ),
              ),
            ),
          ),
        ),
      ),
      localizationsDelegates: const [
        AppLocalizations.delegate,
        GlobalMaterialLocalizations.delegate,
        GlobalWidgetsLocalizations.delegate,
      ],
      supportedLocales: AppLocalizations.supportedLocales,
      debugShowCheckedModeBanner: false,
    );
  }
}
