import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/sync/sync_status.dart';
import '../../l10n/app_localizations.dart';
import '../../ui/bottom_nav.dart';
import '../../ui/screen_background.dart';
import '../health_connect/sync/health_sync_on_open.dart';
import '../settings/sources/app_usage.dart';
import '../log/universal_input.dart';
import '../today/today_data.dart' show KeepDayCurrent;
import '../train/rest_done_view.dart';
import '../train/rest_pill.dart';
import '../train/session_burns.dart';
import 'app_tab.dart';

/// The signed-in app: the tabs over one shared background, with the bottom bar.
///
/// Each tab keeps its own navigation stack and scroll position
/// ([StatefulShellRoute.indexedStack]).
class AppShell extends StatelessWidget {
  const AppShell({super.key, required this.shell});

  final StatefulNavigationShell shell;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    const tabs = AppTab.values;
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        // The rest timer floats over every tab, and "Go" covers them when rest
        // ends (FR-TRN-10).
        body: Stack(
          children: [
            KeepDayCurrent(
              child: HealthSyncOnOpen(
                child: AppUsageSyncOnOpen(
                  child: SessionBurnsOnOpen(
                    child: SyncOnOpen(child: UniversalInput(child: shell)),
                  ),
                ),
              ),
            ),
            const FloatingRestPill(),
            const RestDoneOverlay(),
          ],
        ),
        bottomNavigationBar: BottomNav(
          currentIndex: shell.currentIndex,
          // Tapping the current tab again goes back to its first screen.
          onSelected: (index) => shell.goBranch(
            index,
            initialLocation: index == shell.currentIndex,
          ),
          items: [
            for (final tab in tabs)
              BottomNavItem(
                icon: tab.icon,
                label: tab.label(l10n),
                semanticLabel: l10n.tabSemantics(
                  tab.label(l10n),
                  tab.index + 1,
                  tabs.length,
                ),
              ),
          ],
        ),
      ),
    );
  }
}
