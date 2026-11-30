import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';

/// The open drafts: back-fills and imports waiting for review (§7.4 Log,
/// FR-BACK-03, FR-BACK-06).
final openDraftsProvider = FutureProvider.autoDispose<List<DraftSummary>>((
  ref,
) async {
  final response = await ref.watch(apiProvider).drafts.getDrafts();
  return [
    for (final draft in response.drafts ?? const <DraftSummary>[])
      if (draft.status == DraftSummaryStatus.open) draft,
  ];
}, retry: (_, _) => null);

/// Lists the open drafts; tapping one reviews it.
class DraftsScreen extends ConsumerWidget {
  const DraftsScreen({super.key});

  static final _created = DateFormat('d MMM');

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final drafts = ref.watch(openDraftsProvider);
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);

    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.draftsTitle),
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ).clearSystemBar(context),
          children: switch (drafts) {
            AsyncData(:final value) when value.isEmpty => [
              Text(
                l10n.draftsEmpty,
                style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
              ),
            ],
            AsyncData(:final value) => [
              GlassCard(
                padding: EdgeInsets.zero,
                child: Column(
                  children: [
                    for (final (index, draft) in value.indexed) ...[
                      if (index > 0) const Divider(height: 1),
                      ListTile(
                        leading: Icon(_icon(draft.origin)),
                        title: Text(draft.title ?? ''),
                        subtitle: Text(
                          [
                            l10n.draftsDays(draft.days ?? 0),
                            l10n.draftsItems(draft.items ?? 0),
                            if (draft.createdAt case final created?)
                              _created.format(created.toLocal()),
                          ].join(' · '),
                          style: muted,
                        ),
                        trailing: const Icon(LucideIcons.chevronRight),
                        onTap: () async {
                          await context.push(AppRoutes.logDraft(draft.id!));
                          ref.invalidate(openDraftsProvider);
                        },
                      ),
                    ],
                  ],
                ),
              ),
            ],
            AsyncError(:final error) when !drafts.isLoading => [
              ErrorMessage(ApiProblem.from(error).message(l10n)),
              Align(
                alignment: AlignmentDirectional.centerStart,
                child: TextButton(
                  onPressed: () => ref.invalidate(openDraftsProvider),
                  child: Text(l10n.tryAgain),
                ),
              ),
            ],
            _ => [const Center(child: CircularProgressIndicator())],
          },
        ),
      ),
    );
  }

  static IconData _icon(DraftSummaryOrigin? origin) => switch (origin) {
    DraftSummaryOrigin.import2 => LucideIcons.fileClock,
    DraftSummaryOrigin.photo => LucideIcons.camera,
    _ => LucideIcons.history,
  };
}
