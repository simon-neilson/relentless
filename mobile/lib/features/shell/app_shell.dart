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
import '../sharing/manager_only.dart';
import '../sharing/people_data.dart';
import '../log/universal_input.dart';
import '../today/today_data.dart' show KeepDayCurrent;
import '../train/rest_done_view.dart';
import '../train/rest_pill.dart';
import '../train/session_burns.dart';
import 'app_tab.dart';
import 'goals_layout.dart';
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
///
/// In the Goals layout (D51) it's Today, Goals, ＋, your categories and
/// Coach. ＋ opens the quick log over any screen (FR-NLI-11) and shows as
/// current while the full Log chat is open; Goals does while a chart from
/// Everything else is.
class AppShell extends ConsumerWidget {
  const AppShell({super.key, required this.shell});

  final StatefulNavigationShell shell;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    // A manager has People in the bar, counted in its six (FR-SHR-06).
    final manager = ref.watch(isManagerProvider);
    // A manager here only for their people has People alone, with Profile
    // from the avatar, and nothing of their own to sync (FR-SHR-01).
    if (ref.watch(managerOnlyProvider)) {
      return ScreenBackground(
        child: Scaffold(backgroundColor: Colors.transparent, body: shell),
      );
    }
    final categories = _categorySlots(
      context,
      ref,
      l10n,
      slots: manager ? 1 : 2,
    );
    final slots = ref.watch(goalsLayoutProvider)
        ? <_Slot>[
            _tab(l10n, AppTab.today),
            (
              icon: AppTab.goals.icon,
              label: AppTab.goals.label(l10n),
              active:
                  shell.currentIndex == AppTab.goals.index ||
                  shell.currentIndex == AppTab.trends.index,
              onTap: () => shell.goBranch(
                AppTab.goals.index,
                initialLocation: shell.currentIndex == AppTab.goals.index,
              ),
            ),
            (
              icon: LucideIcons.plus,
              label: l10n.tabAdd,
              active: shell.currentIndex == AppTab.log.index,
              onTap: () => openQuickLog(context, ref),
            ),
            ...categories,
            _tab(l10n, AppTab.coach),
            if (manager) _tab(l10n, AppTab.people),
          ]
        : <_Slot>[
            _tab(l10n, AppTab.today),
            _tab(l10n, AppTab.log),
            ...categories,
            _tab(l10n, AppTab.trends),
            _tab(l10n, AppTab.coach),
            if (manager) _tab(l10n, AppTab.people),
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
        bottomNavigationBar: _bar(l10n, slots),
      ),
    );
  }

  _Slot _tab(AppLocalizations l10n, AppTab tab) => (
    icon: tab.icon,
    label: tab.label(l10n),
    active: shell.currentIndex == tab.index,
    // Tapping the current tab again goes back to its first screen.
    onTap: () => shell.goBranch(
      tab.index,
      initialLocation: tab.index == shell.currentIndex,
    ),
  );

  /// A button for each category in the menu that has one, then More for the
  /// rest.
  List<_Slot> _categorySlots(
    BuildContext context,
    WidgetRef ref,
    AppLocalizations l10n, {
    required int slots,
  }) {
    final split = splitMenu(ref.watch(sessionMenuItemsProvider), slots: slots);
    final onSessions = shell.currentIndex == AppTab.train.index;
    final shown = ref.watch(shownMenuItemProvider)?.categoryId;

    // A category's screen starts fresh when it's another category's, or when
    // its button is tapped again.
    void open(String categoryId) {
      ref.read(trainCategoryProvider.notifier).show(categoryId);
      shell.goBranch(
        AppTab.train.index,
        initialLocation: onSessions || shown != categoryId,
      );
    }

    return [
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
    ];
  }

  static Widget _bar(AppLocalizations l10n, List<_Slot> slots) => BottomNav(
    currentIndex: slots.indexWhere((slot) => slot.active),
    onSelected: (index) => slots[index].onTap(),
    items: [
      for (final (index, slot) in slots.indexed)
        BottomNavItem(
          icon: slot.icon,
          label: slot.label,
          semanticLabel: l10n.tabSemantics(slot.label, index + 1, slots.length),
        ),
    ],
  );
}
