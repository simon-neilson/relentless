import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/gradient_text.dart';
import '../../ui/section_label.dart';
import '../shell/tab_page.dart';
import 'live_session.dart';
import 'rest_timer.dart';
import 'train_format.dart';
import 'training_providers.dart';

/// The Train tab (SPEC §7.4): the next session with its volume to beat, or the
/// session under way, then everything else training has.
class TrainScreen extends ConsumerWidget {
  const TrainScreen({super.key, this.links = const []});

  /// More of training: the builder, library, grid and reports.
  final List<TrainLink> links;

  Future<void> _start(
    BuildContext context,
    WidgetRef ref,
    NextSession next,
  ) async {
    final l10n = AppLocalizations.of(context);
    final router = GoRouter.of(context);
    final messenger = ScaffoldMessenger.of(context);
    try {
      final id = await ref
          .read(liveSessionProvider.notifier)
          .start(next.sessionTemplateId!, weekNo: next.weekNo);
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
    ref.listen(trainingSettingsProvider, (_, settings) {
      if (settings case AsyncData(:final value)) {
        ref.read(restSoundProvider.notifier).set(value.sound);
      }
    });
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);

    return TabPage(
      title: l10n.tabTrain,
      children: [
        switch (next) {
          AsyncData(:final value) when value.activeWorkoutId != null =>
            GlassCard(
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
                    onPressed: () => context.push(
                      AppRoutes.trainSession(value.activeWorkoutId!),
                    ),
                  ),
                ],
              ),
            ),
          AsyncData(:final value) when value.sessionTemplateId != null =>
            GlassCard(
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
                    Text(l10n.trainVolumeToBeat, style: muted),
                    GradientText(
                      '${TrainFormat.volume(value.volumeToBeat)} ${l10n.trainKg}',
                      style: TokenText.displayXL,
                    ),
                    const SizedBox(height: TokenSpace.s16),
                  ],
                  GradientButton(
                    label: l10n.trainStart(value.name ?? ''),
                    onPressed: () => _start(context, ref, value),
                  ),
                ],
              ),
            ),
          AsyncData(:final value) when value.blockComplete == true => GlassCard(
            hero: true,
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                SectionLabel(l10n.trainBlockCompleteLabel),
                const SizedBox(height: TokenSpace.s8),
                Text(
                  l10n.trainBlockCompleteBody(value.blockName ?? ''),
                  style: muted,
                ),
              ],
            ),
          ),
          AsyncData() => GlassCard(
            hero: true,
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                SectionLabel(l10n.trainNoBlock),
                const SizedBox(height: TokenSpace.s8),
                Text(l10n.trainNoBlockBody, style: muted),
              ],
            ),
          ),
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
        },
        if (links.isNotEmpty)
          GlassCard(
            padding: EdgeInsets.zero,
            child: Column(
              children: [
                for (final link in links)
                  ListTile(
                    minTileHeight: 56,
                    leading: Icon(link.icon),
                    title: Text(link.label(l10n)),
                    trailing: const Icon(LucideIcons.chevronRight),
                    onTap: () => context.push(link.path),
                  ),
              ],
            ),
          ),
      ],
    );
  }
}

/// A way into more of training from the Train tab.
class TrainLink {
  const TrainLink({
    required this.icon,
    required this.label,
    required this.path,
  });

  final IconData icon;
  final String Function(AppLocalizations) label;
  final String path;
}
