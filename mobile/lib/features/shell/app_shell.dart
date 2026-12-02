import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/sync/sync_status.dart';
import '../../l10n/app_localizations.dart';
import '../../ui/bottom_nav.dart';
import '../../ui/screen_background.dart';
import '../../ui/session_icons.dart';
import '../health_connect/sync/health_sync_on_open.dart';
import '../settings/sources/app_usage.dart';
import '../log/universal_input.dart';
import '../today/today_data.dart' show KeepDayCurrent;
import '../train/rest_done_view.dart';
import '../train/rest_pill.dart';
import '../train/session_burns.dart';
import 'app_tab.dart';
import 'menu_more_sheet.dart';
import 'session_menu.dart';

/// One button in the bottom bar.
typedef _Slot = ({
  IconData icon,
  String label,
  bool active,
  VoidCallback onTap,
});

/// The signed-in app: the tabs over one shared background, with the bottom bar.
///
/// Each tab keeps its own navigation stack and scroll position
/// ([StatefulShellRoute.indexedStack]). The bar is Today, Log, your session
/// categories, Trends and Coach (SPEC §7.3, FR-TRN-46): each category in
/// your menu opens the session screen for it, and with three or more, the
/// first keeps a button and More holds the rest.
class AppShell extends ConsumerWidget {
  const AppShell({super.key, required this.shell});

  final StatefulNavigationShell shell;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final split = splitMenu(ref.watch(sessionMenuItemsProvider));
    final onSessions = shell.currentIndex == AppTab.train.index;
    final shown = ref.watch(shownMenuItemProvider)?.categoryId;

    _Slot tab(AppTab tab) => (
      icon: tab.icon,
      label: tab.label(l10n),
      active: shell.currentIndex == tab.index,
      // Tapping the current tab again goes back to its first screen.
      onTap: () => shell.goBranch(
        tab.index,
        initialLocation: tab.index == shell.currentIndex,
      ),
    );

    // A category's screen starts fresh when it's another category's, or when
    // its button is tapped again.
    void open(String categoryId) {
      ref.read(trainCategoryProvider.notifier).show(categoryId);
      shell.goBranch(
        AppTab.train.index,
        initialLocation: onSessions || shown != categoryId,
      );
    }

    final slots = <_Slot>[
      tab(AppTab.today),
      tab(AppTab.log),
      for (final item in split.buttons)
        (
          icon: sessionIcon(item.icon),
          label: item.name ?? '',
          active: onSessions && shown == item.categoryId,
          onTap: () => open(item.categoryId!),
        ),
      if (split.more.isNotEmpty)
        (
          icon: LucideIcons.ellipsis,
          label: l10n.menuMore,
          active:
              onSessions && split.more.any((item) => item.categoryId == shown),
          onTap: () => showMenuMore(context, rest: split.more, open: open),
        ),
      tab(AppTab.trends),
      tab(AppTab.coach),
    ];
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
          currentIndex: slots.indexWhere((slot) => slot.active),
          onSelected: (index) => slots[index].onTap(),
          items: [
            for (final (index, slot) in slots.indexed)
              BottomNavItem(
                icon: slot.icon,
                label: slot.label,
                semanticLabel: l10n.tabSemantics(
                  slot.label,
                  index + 1,
                  slots.length,
                ),
              ),
          ],
        ),
      ),
    );
  }
}
