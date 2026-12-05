import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/gradient_text.dart';
import '../../ui/section_label.dart';
import '../../ui/term_help.dart';
import '../../ui/bottom_insets.dart';
import '../money/money_data.dart';
import '../money/money_screen.dart';
import '../reminders/reminder_offer.dart';
import '../shell/session_menu.dart';
import '../shell/tab_page.dart';
import 'block_grid_screen.dart';
import 'live_session.dart';
import 'rest_timer.dart';
import 'session_kinds_providers.dart';
import 'session_type_picker.dart';
import 'training_providers.dart';
import 'weight_units.dart';

/// Whether a category's live types record weight and reps, so blocks, the
/// grid and reports apply; true until the category is known. The server sends
/// what a set records in lower case ("weight", "reps"); any case reads the
/// same.
bool usesBlocks(SessionCategoryView? category) =>
    category == null ||
    (category.types ?? const <SessionTypeView>[]).any((t) {
      if (t.archived == true) return false;
      final records = {
        for (final r in t.setRecords ?? const <String>[]) r.toLowerCase(),
      };
      return records.contains('weight') && records.contains('reps');
    });

/// A session category's screen (SPEC §7.4, FR-TRN-46), opened from its
/// button in the bar: the next session with its volume to beat, or the
/// session under way, then everything else training has. The block parts
/// show where the category's types record weight and reps; a quick session
/// starts as the category's main type.
class TrainScreen extends ConsumerWidget {
  const TrainScreen({super.key, this.offerSession, this.offerName});

  /// A session of the block to offer to start, and its name: a reminder tied
  /// to it was tapped (FR-NOT-03).
  final String? offerSession;
  final String? offerName;

  /// The screens that have made their offer: each route builds a new one.
  static final _offered = Expando<bool>();

  /// Offers to start [offerSession], once, then goes back to the plain tab
  /// so the next reminder offers it again.
  Future<void> _offer(BuildContext context, WidgetRef ref) async {
    final id = offerSession;
    if (id == null) return;
    final l10n = AppLocalizations.of(context);
    final name = offerName ?? '';
    context.go(AppRoutes.train);
    final active = ref.read(nextSessionProvider).value?.activeWorkoutId;
    if (active != null) {
      // A session is already under way: that's where to go.
      unawaited(context.push(AppRoutes.trainSession(active)));
      return;
    }
    final start = await showReminderOffer(
      context,
      title: l10n.trainStartFromReminder(name),
      body: l10n.reminderOwnSessionBody,
      action: l10n.trainStart(name),
    );
    if (start && context.mounted) await _start(context, ref, id, null);
  }

  /// Starts the next block as a copy of this one (FR-TRN-06), and opens it.
  Future<void> _copy(
    BuildContext context,
    WidgetRef ref,
    String blockId,
  ) async {
    final l10n = AppLocalizations.of(context);
    final router = GoRouter.of(context);
    final messenger = ScaffoldMessenger.of(context);
    try {
      final copy = await ref
          .read(dioProvider)
          .post<Map<String, Object?>>(
            '/api/v1/blocks/$blockId/copy',
            data: <String, Object?>{},
          );
      await ref
          .read(dioProvider)
          .post<Object?>('/api/v1/blocks/${copy.data!['id']}/activate');
      ref.invalidate(nextSessionProvider);
      unawaited(router.push(AppRoutes.trainBlock(copy.data!['id']! as String)));
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  Future<void> _start(
    BuildContext context,
    WidgetRef ref,
    String sessionTemplateId,
    int? weekNo,
  ) async {
    final l10n = AppLocalizations.of(context);
    final router = GoRouter.of(context);
    final messenger = ScaffoldMessenger.of(context);
    try {
      final id = await ref
          .read(liveSessionProvider.notifier)
          .start(sessionTemplateId, weekNo: weekNo);
      ref.invalidate(nextSessionProvider);
      unawaited(router.push(AppRoutes.trainSession(id)));
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  /// A session with no plan, in one tap (FR-TRN-28): of the type [typeId]
  /// and called [name] when there is one, else a workout.
  Future<void> _startFree(
    BuildContext context,
    WidgetRef ref, {
    String? name,
    String? typeId,
  }) async {
    final l10n = AppLocalizations.of(context);
    final router = GoRouter.of(context);
    final messenger = ScaffoldMessenger.of(context);
    try {
      final id = await ref
          .read(liveSessionProvider.notifier)
          .startFree(name ?? l10n.trainQuickWorkoutName, sessionTypeId: typeId);
      ref.invalidate(nextSessionProvider);
      unawaited(router.push(AppRoutes.trainSession(id)));
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final next = ref.watch(nextSessionProvider);
    if (offerSession != null && _offered[this] != true) {
      _offered[this] = true;
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (context.mounted) unawaited(_offer(context, ref));
      });
    }
    ref.listen(trainingSettingsProvider, (_, settings) {
      if (settings case AsyncData(:final value)) {
        ref.read(restSoundProvider.notifier).set(value.sound);
      }
    });
    final item = ref.watch(shownMenuItemProvider);
    final catalog = ref.watch(sessionCategoriesProvider).value;
    final category = catalog
        ?.where((c) => c.id == item?.categoryId)
        .firstOrNull;
    // Blocks, the grid and reports are for types whose exercises record
    // weight and reps. Until the category is known, they show as before.
    final blocks = usesBlocks(category);
    final under = next.value?.activeWorkoutId;

    if (!blocks) return _simple(context, ref, l10n, item, category, under);

    return TabPage(
      title: item?.name ?? l10n.tabTrain,
      children: [
        _next(context, ref, l10n, next),
        if (next case AsyncData(:final value)
            when value.activeWorkoutId == null)
          _QuickWorkout(
            item: item,
            onStart: (name, typeId) =>
                _startFree(context, ref, name: name, typeId: typeId),
          ),
        _blockLinks(context, ref, l10n, next.value?.blockId),
      ],
    );
  }

  /// A category without blocks: start a session, or see the one under way,
  /// and its sessions and types.
  Widget _simple(
    BuildContext context,
    WidgetRef ref,
    AppLocalizations l10n,
    SessionMenuItem? item,
    SessionCategoryView? category,
    String? under,
  ) => TabPage(
    title: item?.name ?? l10n.tabTrain,
    children: [
      // A category can show a screen above its sessions (FR-MON-13).
      if (category?.panel == moneyPanel) const MoneyPanel(),
      if (under != null)
        _UnderWay(workoutId: under)
      else
        _StartSession(
          item: item!,
          onStart: (typeId, name) =>
              _startFree(context, ref, name: name, typeId: typeId),
        ),
      GlassCard(
        padding: EdgeInsets.zero,
        child: Column(
          children: [
            _Link(
              LucideIcons.calendarDays,
              l10n.trainSessions,
              () => context.push(AppRoutes.trainSessions),
            ),
            _Link(
              LucideIcons.shapes,
              l10n.kindsTitle,
              () => context.push(AppRoutes.trainKinds),
            ),
          ],
        ),
      ),
    ],
  );

  /// The session under way, the next one in the block, or what to do with
  /// no block.
  Widget _next(
    BuildContext context,
    WidgetRef ref,
    AppLocalizations l10n,
    AsyncValue<NextSession> next,
  ) => switch (next) {
    AsyncData(:final value) when value.activeWorkoutId != null => _UnderWay(
      workoutId: value.activeWorkoutId!,
    ),
    AsyncData(:final value) when value.sessionTemplateId != null =>
      _NextSession(
        next: value,
        onStart: (templateId) => _start(context, ref, templateId, value.weekNo),
      ),
    AsyncData(:final value) when value.blockComplete == true => _BlockComplete(
      next: value,
      onCopy: () => _copy(context, ref, value.blockId!),
    ),
    AsyncData() => const _NoBlock(),
    AsyncError(:final error) => Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        ErrorMessage(ApiProblem.from(error).message(l10n)),
        TextButton(
          onPressed: () => ref.invalidate(nextSessionProvider),
          child: Text(l10n.tryAgain),
        ),
      ],
    ),
    _ => const Center(child: CircularProgressIndicator()),
  };

  /// Sessions, the block and its grid, reports, exercises and types.
  Widget _blockLinks(
    BuildContext context,
    WidgetRef ref,
    AppLocalizations l10n,
    String? blockId,
  ) => GlassCard(
    padding: EdgeInsets.zero,
    child: Column(
      children: [
        _Link(
          LucideIcons.calendarDays,
          l10n.trainSessions,
          () => context.push(AppRoutes.trainSessions),
        ),
        if (blockId != null)
          _Link(LucideIcons.layoutGrid, l10n.trainEditThisBlock, () async {
            await context.push(AppRoutes.trainBlock(blockId));
            ref.invalidate(nextSessionProvider);
          }),
        _Link(LucideIcons.squarePlus, l10n.trainNewBlock, () async {
          await context.push(AppRoutes.trainBlockNew);
          ref.invalidate(nextSessionProvider);
        }),
        _Link(
          LucideIcons.table,
          l10n.trainBlockGrid,
          () => context.push(AppRoutes.trainGrid),
        ),
        _Link(
          LucideIcons.chartLine,
          l10n.trainReports,
          () => context.push(AppRoutes.trainReports),
        ),
        _Link(
          LucideIcons.dumbbell,
          l10n.trainExercises,
          () => context.push(AppRoutes.trainLibrary),
        ),
        _Link(
          LucideIcons.shapes,
          l10n.kindsTitle,
          () => context.push(AppRoutes.trainKinds),
        ),
      ],
    ),
  );
}

/// Start a session (FR-TRN-46): one of the category's main type, or another
/// type picked first. With no type in the category yet, where to add one.
class _StartSession extends ConsumerWidget {
  const _StartSession({required this.item, required this.onStart});

  final SessionMenuItem item;
  final void Function(String typeId, String name) onStart;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    final mainId = item.mainTypeId;
    final mainName = item.mainTypeName ?? '';
    return GlassCard(
      hero: true,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.menuStartSession),
          const SizedBox(height: TokenSpace.s8),
          if (mainId == null) ...[
            Text(l10n.menuNoTypes(item.name ?? ''), style: muted),
            const SizedBox(height: TokenSpace.s16),
            GradientButton(
              label: l10n.menuAddType,
              onPressed: () => context.push(AppRoutes.trainKinds),
            ),
          ] else ...[
            Text(l10n.menuStartSessionBody(mainName), style: muted),
            const SizedBox(height: TokenSpace.s16),
            GradientButton(
              key: const ValueKey('menuStartMain'),
              label: l10n.trainStart(mainName),
              onPressed: () => onStart(mainId, mainName),
            ),
            Center(
              child: TextButton(
                onPressed: () async {
                  final picked = await pickSessionType(
                    context,
                    selected: mainId,
                  );
                  if (picked == null || !context.mounted) return;
                  final kind = kindOf(
                    ref.read(sessionCategoriesProvider).value ?? const [],
                    picked,
                  );
                  onStart(picked, kind?.type.name ?? mainName);
                },
                child: Text(l10n.menuPickType),
              ),
            ),
          ],
        ],
      ),
    );
  }
}

/// The active block's sessions, to start any of them (FR-TRN-07). Returns
/// the session template picked.
class _SessionPicker extends ConsumerWidget {
  const _SessionPicker({required this.nextId});

  final String nextId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final grid = ref.watch(blockGridProvider);
    return Padding(
      padding: const EdgeInsets.all(TokenSpace.s20),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(l10n.trainChooseSessionTitle, style: TokenText.title),
          const SizedBox(height: TokenSpace.s8),
          switch (grid) {
            AsyncData(:final value) => Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                for (final s in value.sessions ?? const <BlockGridSession>[])
                  if (s.sessionTemplateId != null)
                    ListTile(
                      contentPadding: EdgeInsets.zero,
                      title: Text(s.name ?? ''),
                      subtitle: s.sessionTemplateId == nextId
                          ? Text(
                              l10n.trainNextSession,
                              style: TokenText.caption.copyWith(
                                color: TokenColors.accentLight,
                              ),
                            )
                          : null,
                      trailing: const Icon(LucideIcons.play, size: 18),
                      onTap: () =>
                          Navigator.of(context).pop(s.sessionTemplateId),
                    ),
              ],
            ),
            AsyncError(:final error) => Text(
              ApiProblem.from(error).message(l10n),
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
            _ => const Padding(
              padding: EdgeInsets.all(TokenSpace.s16),
              child: Center(child: CircularProgressIndicator()),
            ),
          },
        ],
      ),
    );
  }
}

class _Link extends StatelessWidget {
  const _Link(this.icon, this.label, this.onTap);

  final IconData icon;
  final String label;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) => ListTile(
    minTileHeight: 56,
    leading: Icon(icon),
    title: Text(label),
    trailing: const Icon(LucideIcons.chevronRight),
    onTap: onTap,
  );
}

/// A session already under way: back to it.
class _UnderWay extends StatelessWidget {
  const _UnderWay({required this.workoutId});

  final String workoutId;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    return GlassCard(
      hero: true,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.trainUnderWay),
          const SizedBox(height: TokenSpace.s8),
          Text(l10n.trainUnderWayBody, style: muted),
          const SizedBox(height: TokenSpace.s16),
          GradientButton(
            label: l10n.trainResume,
            onPressed: () => context.push(AppRoutes.trainSession(workoutId)),
          ),
        ],
      ),
    );
  }
}

/// The block's next session, with the volume to beat, and any other session
/// of the block or the last one again (FR-TRN-07).
class _NextSession extends ConsumerWidget {
  const _NextSession({required this.next, required this.onStart});

  final NextSession next;

  /// Starts the session template with this id.
  final Future<void> Function(String templateId) onStart;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    final value = next;
    return GlassCard(
      hero: true,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.trainNextSession),
          const SizedBox(height: TokenSpace.s4),
          Text(
            l10n.trainSessionTitle(value.name ?? '', value.weekNo ?? 1),
            style: TokenText.displayM,
          ),
          Text(
            l10n.trainNextDetail(
              value.blockName ?? '',
              value.exercises ?? 0,
              value.sets ?? 0,
            ),
            style: muted,
          ),
          const SizedBox(height: TokenSpace.s16),
          if (value.volumeToBeat != null) ...[
            TermHelp(
              term: l10n.trainVolumeToBeat,
              meaning: l10n.termVolumeMeaning,
              style: muted,
            ),
            GradientText(
              '${WeightFormat.volume(value.volumeToBeat, ref.watch(gymWeightUnitProvider))} '
              '${ref.watch(gymWeightUnitProvider).symbol(l10n)}',
              style: TokenText.displayXL,
            ),
            const SizedBox(height: TokenSpace.s16),
          ],
          GradientButton(
            label: l10n.trainStart(value.name ?? ''),
            onPressed: () => onStart(value.sessionTemplateId!),
          ),
          // Any session of the block, or the last one again, not
          // only the next (FR-TRN-07).
          Center(
            child: TextButton(
              key: const ValueKey('trainChooseSession'),
              onPressed: () async {
                final picked = await showAppSheet<String>(
                  context: context,
                  backgroundColor: TokenColors.bgBase,
                  builder: (_) =>
                      _SessionPicker(nextId: value.sessionTemplateId!),
                );
                if (picked != null && context.mounted) await onStart(picked);
              },
              child: Text(l10n.trainChooseSession),
            ),
          ),
        ],
      ),
    );
  }
}

/// The block is done: copy it as the next one, or plan the next with the
/// coach (FR-TRN-06).
class _BlockComplete extends ConsumerWidget {
  const _BlockComplete({required this.next, required this.onCopy});

  final NextSession next;
  final VoidCallback onCopy;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    return GlassCard(
      hero: true,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.trainBlockCompleteLabel),
          const SizedBox(height: TokenSpace.s8),
          Text(l10n.trainBlockCompleteBody(next.blockName ?? ''), style: muted),
          const SizedBox(height: TokenSpace.s16),
          GradientButton(label: l10n.trainCopyBlock, onPressed: onCopy),
          const SizedBox(height: TokenSpace.s8),
          OutlinedButton.icon(
            icon: const Icon(LucideIcons.sparkles),
            label: Text(l10n.blockCoachNextOne),
            style: OutlinedButton.styleFrom(
              minimumSize: const Size.fromHeight(TokenLayout.minTouchTarget),
            ),
            onPressed: () async {
              await context.push(AppRoutes.trainBlockCoach(from: next.blockId));
              ref.invalidate(nextSessionProvider);
            },
          ),
        ],
      ),
    );
  }
}

/// No block yet: plan one with the coach, or build one.
class _NoBlock extends ConsumerWidget {
  const _NoBlock();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    return GlassCard(
      hero: true,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.trainNoBlock),
          const SizedBox(height: TokenSpace.s8),
          Text(l10n.trainNoBlockBody, style: muted),
          const SizedBox(height: TokenSpace.s8),
          TermHelp(
            term: l10n.termBlock,
            meaning: l10n.termBlockMeaning,
            style: muted,
          ),
          const SizedBox(height: TokenSpace.s16),
          GradientButton(
            label: l10n.blockCoachCardTitle,
            onPressed: () async {
              await context.push(AppRoutes.trainBlockCoach());
              ref.invalidate(nextSessionProvider);
            },
          ),
          const SizedBox(height: TokenSpace.s8),
          OutlinedButton(
            style: OutlinedButton.styleFrom(
              minimumSize: const Size.fromHeight(TokenLayout.minTouchTarget),
            ),
            onPressed: () async {
              await context.push(AppRoutes.trainBlockNew);
              ref.invalidate(nextSessionProvider);
            },
            child: Text(l10n.trainBuildBlock),
          ),
        ],
      ),
    );
  }
}

/// A session with no plan (FR-TRN-28), of the menu item's main type or any
/// other (FR-TRN-46).
class _QuickWorkout extends ConsumerWidget {
  const _QuickWorkout({required this.item, required this.onStart});

  final SessionMenuItem? item;

  /// Starts a session called this, of this type; either may be null.
  final Future<void> Function(String? name, String? typeId) onStart;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.trainQuickWorkout),
          const SizedBox(height: TokenSpace.s8),
          Text(l10n.trainQuickWorkoutBody, style: muted),
          const SizedBox(height: TokenSpace.s12),
          OutlinedButton.icon(
            key: const ValueKey('trainQuickWorkout'),
            onPressed: () => onStart(item?.mainTypeName, item?.mainTypeId),
            icon: const Icon(LucideIcons.play, size: 16),
            label: Text(l10n.trainQuickWorkoutStart),
          ),
          // Any other type, such as a run or a sport, without a plan
          // (FR-TRN-46): it gets the screen its type records.
          TextButton(
            key: const ValueKey('trainQuickPickType'),
            onPressed: () async {
              final picked = await pickSessionType(
                context,
                selected: item?.mainTypeId,
              );
              if (picked == null || !context.mounted) return;
              final kind = kindOf(
                ref.read(sessionCategoriesProvider).value ?? const [],
                picked,
              );
              await onStart(kind?.type.name, picked);
            },
            child: Text(l10n.menuPickType),
          ),
          const SizedBox(height: TokenSpace.s12),
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              const Icon(
                LucideIcons.watch,
                size: 16,
                color: TokenColors.textMuted,
              ),
              const SizedBox(width: TokenSpace.s8),
              Expanded(child: Text(l10n.trainWatchCounts, style: muted)),
            ],
          ),
        ],
      ),
    );
  }
}
