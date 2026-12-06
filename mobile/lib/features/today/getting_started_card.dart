import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../core/device_store.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import '../auth/demo_account.dart';
import '../coach/context_sections.dart';
import '../health_connect/sync/health_sync_controller.dart';
import '../log/day_data.dart';
import '../setup/lifts_in_menu.dart';
import '../setup/setup_coach_screen.dart';
import '../stats/metric_states.dart';
import '../stats/whats_coming_in.dart';
import 'goals_data.dart';
import '../health_connect/device_hub.dart';

/// The section that holds how you like to be coached.
const _styleSectionType = 'coach_persona';

/// Whether the Getting started card is still wanted on this phone (app
/// review, recommendation 10). It starts with onboarding's last steps, so
/// only someone new sees it, and goes once every step is done or it's
/// hidden.
final gettingStartedProvider = NotifierProvider<GettingStarted, bool>(
  GettingStarted.new,
);

class GettingStarted extends Notifier<bool> {
  @override
  bool build() {
    // Anything logged anywhere counts as the first log.
    ref.listen(entriesChangedProvider, (_, _) => loggedSomething());
    return ref.read(deviceStoreProvider).getBool(DeviceKeys.gettingStarted) ??
        false;
  }

  /// Whether something has been logged since the card started.
  bool get logged =>
      ref.read(deviceStoreProvider).getBool(DeviceKeys.gettingStartedLogged) ??
      false;

  /// Whether Bring in your past workouts has been opened since the card
  /// started: with nothing to bring in, seeing it is enough (D81).
  bool get importOpened =>
      ref.read(deviceStoreProvider).getBool(DeviceKeys.gettingStartedImport) ??
      false;

  Future<void> openedImport() async {
    if (!state || importOpened) return;
    await ref
        .read(deviceStoreProvider)
        .setBool(DeviceKeys.gettingStartedImport, true);
    ref.notifyListeners();
  }

  /// Onboarding's last steps began: the card shows until it's done.
  Future<void> begin() async {
    await ref
        .read(deviceStoreProvider)
        .setBool(DeviceKeys.gettingStarted, true);
    state = true;
  }

  Future<void> loggedSomething() async {
    if (!state || logged) return;
    await ref
        .read(deviceStoreProvider)
        .setBool(DeviceKeys.gettingStartedLogged, true);
    ref.notifyListeners();
  }

  /// Every step done, or hidden.
  Future<void> end() async {
    final store = ref.read(deviceStoreProvider);
    await store.remove(DeviceKeys.gettingStarted);
    await store.remove(DeviceKeys.gettingStartedLogged);
    await store.remove(DeviceKeys.gettingStartedImport);
    state = false;
  }
}

/// One step of the card: its words, whether it's done, and where it goes.
typedef GettingStartedStep = ({
  IconData icon,
  String title,
  bool done,
  String route,
});

/// The steps, in order: devices, goals, bringing in past workouts only
/// while something in the menu records sets of weight and reps ([lifts],
/// D81), coaching style, and a first log only while food is part of how
/// the person uses the app ([foodInUse], FR-ACC-11, FR-TRD-12). Nobody is
/// asked to log food to finish setting up.
/// Devices only on a phone with a health hub ([devices]): an iPhone has none
/// yet.
List<GettingStartedStep> gettingStartedSteps(
  AppLocalizations l10n, {
  required bool connected,
  bool devices = true,
  required List<Section> sections,
  required bool logged,
  bool lifts = false,
  bool importOpened = false,
  bool foodInUse = false,
  ({int arrived, int total})? keyMetrics,
}) {
  Section? of(String type) => sections.where((s) => s.type == type).firstOrNull;
  bool started(Section? s) => s != null && !s.isEmpty;
  String interview(Section? s) =>
      s?.id == null ? AppRoutes.yourCoach : AppRoutes.coachInterview(s!.id!);
  final goals = of(goalsSectionType);
  final style = of(_styleSectionType);
  return [
    if (devices)
      (
        icon: LucideIcons.watch,
        title: l10n.startedDevices,
        done: connected,
        route: AppRoutes.healthConnect,
      ),
    // Once connected, until each key metric arrives or is marked I don't
    // track this (FR-MET-05). Not known yet counts as not done.
    if (devices && connected && (keyMetrics == null || keyMetrics.total > 0))
      (
        icon: LucideIcons.activity,
        title: keyMetrics == null
            ? l10n.startedKeyMetricsPlain
            : l10n.startedKeyMetrics(keyMetrics.arrived, keyMetrics.total),
        done: keyMetrics != null && keyMetrics.arrived >= keyMetrics.total,
        route: AppRoutes.healthConnect,
      ),
    (
      icon: LucideIcons.target,
      title: l10n.startedGoals,
      done: started(goals),
      route: interview(goals),
    ),
    if (lifts)
      (
        icon: LucideIcons.fileUp,
        title: l10n.startedImport,
        done: importOpened,
        route: AppRoutes.trainImport,
      ),
    (
      icon: LucideIcons.messageCircle,
      title: l10n.startedStyle,
      done: started(style),
      route: interview(style),
    ),
    if (foodInUse)
      (
        icon: LucideIcons.utensils,
        title: l10n.startedFirstLog,
        done: logged,
        route: AppRoutes.log,
      ),
  ];
}

/// Getting started, at the top of Today until devices, goals, coaching style
/// and, for someone who logs food, a first log are done (app review, recommendation 10). Each open step
/// is one tap from where it's done. Null when it isn't wanted.
class GettingStartedCard extends ConsumerWidget {
  const GettingStartedCard({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    // A demo account is set up already, and connects nothing (FR-ACC-12).
    if (!ref.watch(gettingStartedProvider) || ref.watch(demoAccountProvider)) {
      return const SizedBox.shrink();
    }
    final l10n = AppLocalizations.of(context);
    final sections = ref.watch(contextSectionsProvider).value;
    if (sections == null) return const SizedBox.shrink();
    final connected = ref.watch(healthSyncProvider.select((s) => s.connected));
    final keyStates = connected ? ref.watch(keyMetricsProvider).value : null;
    final steps = gettingStartedSteps(
      l10n,
      connected: connected,
      devices: ref.watch(deviceHubProvider) != null,
      keyMetrics: keyStates == null ? null : keyMetricsCount(keyStates),
      sections: sections,
      logged: ref.read(gettingStartedProvider.notifier).logged,
      lifts: ref.watch(liftsInMenuProvider),
      importOpened: ref.read(gettingStartedProvider.notifier).importOpened,
      foodInUse: ref.watch(todayLayoutProvider).value?.foodInUse ?? false,
    );
    final done = steps.where((s) => s.done).length;
    if (done == steps.length) {
      // Finished: the card goes for good.
      Future.microtask(ref.read(gettingStartedProvider.notifier).end);
      return const SizedBox.shrink();
    }
    return GlassCard(
      padding: const EdgeInsets.fromLTRB(0, TokenSpace.s16, 0, TokenSpace.s8),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: TokenSpace.s20),
            child: Row(
              children: [
                Expanded(child: SectionLabel(l10n.startedTitle)),
                Text(
                  l10n.startedCount(done, steps.length),
                  style: TokenText.caption.copyWith(
                    color: TokenColors.textMuted,
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: TokenSpace.s4),
          for (final step in steps)
            ListTile(
              enabled: !step.done,
              leading: Icon(
                step.done ? LucideIcons.circleCheck : step.icon,
                color: step.done ? TokenColors.accentLight : null,
              ),
              title: Text(
                step.title,
                style: step.done
                    ? TokenText.bodyS.copyWith(
                        color: TokenColors.textMuted,
                        decoration: TextDecoration.lineThrough,
                      )
                    : null,
              ),
              trailing: step.done
                  ? null
                  : const Icon(LucideIcons.chevronRight, size: 18),
              onTap: step.done
                  ? null
                  : () => step.route == AppRoutes.log
                        ? context.go(step.route)
                        : context.push(step.route),
            ),
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: TokenSpace.s8),
            child: TextButton(
              onPressed: ref.read(gettingStartedProvider.notifier).end,
              child: Text(l10n.startedHide),
            ),
          ),
        ],
      ),
    );
  }
}
