import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import '../settings/calendar/calendar_feeds.dart';
import '../stats/stats_format.dart';

/// Coming up on Today (FR-SRC-08): the next week's dates from your calendar
/// feeds, at most three with See all. They're dates, never sessions: nothing
/// is logged for one, and one passing changes nothing (FR-TRN-45). With no
/// feeds, or nothing coming up, the card isn't there.
class ComingUpCard extends ConsumerStatefulWidget {
  const ComingUpCard({super.key});

  @override
  ConsumerState<ComingUpCard> createState() => _ComingUpCardState();
}

class _ComingUpCardState extends ConsumerState<ComingUpCard> {
  static const _shown = 3;
  static final _day = DateFormat('EEE d MMM', 'en_AU');
  static final _time = DateFormat('HH:mm', 'en_AU');
  bool _all = false;

  Future<void> _hide(ComingUpItemView item) async {
    await ref
        .read(apiProvider)
        .calendarFeeds
        .putComingUpByIdHidden(
          id: item.id ?? '',
          body: const HideComingUpRequest(hidden: true),
        );
    ref.invalidate(comingUpProvider);
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final items =
        ref.watch(comingUpProvider).value?.items ?? const <ComingUpItemView>[];
    if (items.isEmpty) return const SizedBox.shrink();
    final shown = _all ? items : items.take(_shown).toList();
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    return GlassCard(
      child: Column(
        key: const ValueKey('comingUp'),
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.comingUpTitle),
          for (final item in shown)
            Padding(
              key: ValueKey('comingUp-${item.id}'),
              padding: const EdgeInsets.only(top: TokenSpace.s10),
              child: Row(
                children: [
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(item.title ?? '', style: TokenText.bodyS),
                        Text(
                          [
                            if (item.day case final day?)
                              _day.format(ApiDate.parse(day)),
                            if (item.at case final at?)
                              _time.format(at.toLocal()),
                            item.feedName ?? '',
                          ].join(' · '),
                          style: muted,
                        ),
                      ],
                    ),
                  ),
                  IconButton(
                    key: ValueKey('comingUp-${item.id}-hide'),
                    icon: const Icon(LucideIcons.eyeOff, size: 18),
                    tooltip: l10n.comingUpHide,
                    onPressed: () => _hide(item),
                  ),
                ],
              ),
            ),
          if (!_all && items.length > _shown)
            TextButton(
              key: const ValueKey('comingUpSeeAll'),
              onPressed: () => setState(() => _all = true),
              child: Text(l10n.comingUpSeeAll(items.length)),
            ),
        ],
      ),
    );
  }
}
