import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../../api/api_problem.dart';
import '../../../l10n/app_localizations.dart';
import '../../../theme/tokens.g.dart';
import '../../../ui/glass_card.dart';
import '../../../ui/section_label.dart';
import 'health_sync_controller.dart';
import 'quiet_types.dart';
import 'sync_types.dart';

/// Ignores [types] until they're back, with an Undo toast (FR-DEV-07).
Future<void> ignoreQuietTypes(
  BuildContext context,
  WidgetRef ref,
  List<SyncType> types, {
  VoidCallback? then,
}) async {
  final l10n = AppLocalizations.of(context);
  final messenger = ScaffoldMessenger.of(context);
  final controller = ref.read(healthSyncProvider.notifier);
  try {
    await controller.ignoreQuiet(types);
  } catch (error) {
    messenger.showSnackBar(
      SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
    );
    return;
  }
  then?.call();
  messenger.showSnackBar(
    SnackBar(
      content: Text(
        l10n.quietIgnoring(
          joinNames(l10n, [for (final t in types) t.label(l10n)]),
        ),
      ),
      persist: false,
      action: SnackBarAction(
        label: l10n.logUndo,
        onPressed: () async {
          await controller.stopIgnoring(types);
          then?.call();
        },
      ),
    ),
  );
}

/// The types that have stopped arriving, grouped by the device they came
/// from, each with what probably happened and Ignore until it's back
/// (FR-DEV-07, DESIGN "Quiet types").
class QuietTypesCard extends ConsumerWidget {
  const QuietTypesCard({super.key, required this.groups});

  final List<QuietGroup> groups;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          for (final (index, group) in groups.indexed) ...[
            if (index > 0)
              const Padding(
                padding: EdgeInsets.symmetric(vertical: TokenSpace.s12),
                child: Divider(height: 1, color: TokenColors.borderGlass),
              ),
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Icon(
                  LucideIcons.triangleAlert,
                  color: TokenColors.statusWarning,
                ),
                const SizedBox(width: TokenSpace.s12),
                Expanded(
                  child: Text(group.insight(l10n), style: TokenText.bodyS),
                ),
              ],
            ),
            if (group.types.length > 1)
              for (final (type, _) in group.types)
                Padding(
                  padding: const EdgeInsetsDirectional.only(
                    start: TokenSpace.s24 + TokenSpace.s12,
                  ),
                  child: Row(
                    children: [
                      Expanded(
                        child: Text(
                          type.label(l10n),
                          style: TokenText.bodyS.copyWith(
                            color: TokenColors.textMuted,
                          ),
                        ),
                      ),
                      Semantics(
                        label: l10n.quietIgnoreOneLabel(type.label(l10n)),
                        excludeSemantics: true,
                        button: true,
                        child: TextButton(
                          style: TextButton.styleFrom(
                            foregroundColor: TokenColors.accentLight,
                          ),
                          onPressed: () =>
                              ignoreQuietTypes(context, ref, [type]),
                          child: Text(l10n.quietIgnoreOne),
                        ),
                      ),
                    ],
                  ),
                ),
            const SizedBox(height: TokenSpace.s8),
            Padding(
              padding: const EdgeInsetsDirectional.only(
                start: TokenSpace.s24 + TokenSpace.s12,
              ),
              child: OutlinedButton.icon(
                onPressed: () => ignoreQuietTypes(context, ref, [
                  for (final (type, _) in group.types) type,
                ]),
                icon: const Icon(LucideIcons.bellOff, size: 18),
                label: Text(l10n.quietIgnoreAll),
              ),
            ),
          ],
          const SizedBox(height: TokenSpace.s12),
          Text(
            l10n.quietHint,
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
        ],
      ),
    );
  }
}

/// The types the user is ignoring until they're back, each with Warn me
/// again (FR-DEV-07).
class IgnoredTypesCard extends ConsumerWidget {
  const IgnoredTypesCard({super.key, required this.types});

  final List<TypeAndStatus> types;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        SectionLabel(l10n.quietIgnoredTitle),
        const SizedBox(height: TokenSpace.s10),
        GlassCard(
          padding: EdgeInsets.zero,
          child: Column(
            children: [
              for (final (index, (type, status)) in types.indexed) ...[
                if (index > 0)
                  const Divider(height: 1, color: TokenColors.borderGlass),
                Padding(
                  padding: const EdgeInsets.symmetric(
                    horizontal: TokenSpace.s16,
                    vertical: TokenSpace.s8,
                  ),
                  child: Row(
                    children: [
                      const Icon(
                        LucideIcons.bellOff,
                        color: TokenColors.textMuted,
                      ),
                      const SizedBox(width: TokenSpace.s12),
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(type.label(l10n), style: TokenText.body),
                            Text(
                              [
                                if (status.lastArrivedAt case final at?)
                                  l10n.quietIgnoredSince(
                                    DateFormat('d MMM').format(at.toLocal()),
                                  ),
                                if (lastSource(status)?.name case final name?)
                                  l10n.syncFrom(name),
                              ].join(' · '),
                              style: TokenText.caption.copyWith(
                                color: TokenColors.textMuted,
                              ),
                            ),
                          ],
                        ),
                      ),
                      Semantics(
                        label: l10n.quietWarnAgainLabel(type.label(l10n)),
                        excludeSemantics: true,
                        button: true,
                        child: TextButton(
                          style: TextButton.styleFrom(
                            foregroundColor: TokenColors.accentLight,
                          ),
                          onPressed: () => ref
                              .read(healthSyncProvider.notifier)
                              .stopIgnoring([type]),
                          child: Text(l10n.quietWarnAgain),
                        ),
                      ),
                    ],
                  ),
                ),
              ],
            ],
          ),
        ),
      ],
    );
  }
}
