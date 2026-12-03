import 'dart:typed_data';
import 'dart:ui' as ui;

import 'package:flutter/rendering.dart' show RenderRepaintBoundary;
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/brand_mark.dart';
import '../../ui/gradient_button.dart';
import '../privacy/share_file.dart';
import 'recap_cards.dart';
import 'recap_data.dart';

/// Sharing a card of Your week as an image (FR-COACH-12). The image is made
/// on the phone and handed to the share sheet; nothing goes to the server.
/// It carries the card's figures, the week's dates and the app's name, and
/// nothing else: no account name or photo, and no button. Names are hidden by
/// default, so a goal or session kind shows as what it is ("Weekly goal").

/// The week with every goal's name swapped for its kind, and the person's
/// session categories and types for plain numbers.
WeekRecap recapWithoutNames(AppLocalizations l10n, WeekRecap recap) {
  final json = recap.toJson();
  final labels = <String, String>{};
  final used = <String, int>{};
  final goals = [
    for (final goal in recap.goals ?? const <RecapGoal>[])
      () {
        final kind = goalKindLabel(l10n, goal.kind, goal.cadence);
        final n = used.update(kind, (v) => v + 1, ifAbsent: () => 1);
        final label = n == 1 ? kind : l10n.recapKindNumbered(kind, n);
        if (goal.id != null) labels[goal.id!] = label;
        return {...goal.toJson(), 'name': label};
      }(),
  ];
  String goalLabel(String? id) => labels[id] ?? l10n.recapKindDaily;
  final sessions = recap.sessions;
  return WeekRecap.fromJson({
    ...json,
    'goals': goals,
    'moments': [
      for (final m in recap.moments ?? const <RecapMoment>[])
        {...m.toJson(), 'name': goalLabel(m.goalId)},
    ],
    if (recap.next case final next?)
      'next': {
        ...next.toJson(),
        if (next.name != null) 'name': goalLabel(next.goalId),
      },
    if (sessions != null)
      'sessions': {
        ...sessions.toJson(),
        'categories': [
          for (final (i, c)
              in (sessions.categories ?? const <RecapCategory>[]).indexed)
            {
              ...c.toJson(),
              'key': 'kind-${i + 1}',
              'name': l10n.recapShareSessionKind(i + 1),
              'types': [
                for (final (j, t) in (c.types ?? const <RecapType>[]).indexed)
                  {
                    ...t.toJson(),
                    'key': 'type-${j + 1}',
                    'name': l10n.recapShareSessionType(j + 1),
                  },
              ],
            },
        ],
      },
  });
}

/// A goal's kind in words, in place of its name.
String goalKindLabel(
  AppLocalizations l10n,
  RecapGoalKind? kind,
  RecapGoalCadence? cadence,
) {
  if (kind == RecapGoalKind.habit) return l10n.recapKindHabit;
  return switch (cadence) {
    RecapGoalCadence.weekly => l10n.recapKindWeekly,
    RecapGoalCadence.monthly => l10n.recapKindMonthly,
    RecapGoalCadence.byDate => l10n.recapKindByDate,
    RecapGoalCadence.ongoing => l10n.recapKindOngoing,
    _ => l10n.recapKindDaily,
  };
}

/// Opens Share for the card at [index]: a preview, Hide names, then the
/// phone's share sheet.
Future<void> showRecapShare(
  BuildContext context, {
  required WeekRecap recap,
  required int index,
}) {
  return showDialog<void>(
    context: context,
    builder: (_) => RecapShareDialog(recap: recap, index: index),
  );
}

class RecapShareDialog extends ConsumerStatefulWidget {
  const RecapShareDialog({super.key, required this.recap, required this.index});

  final WeekRecap recap;
  final int index;

  @override
  ConsumerState<RecapShareDialog> createState() => _RecapShareDialogState();
}

class _RecapShareDialogState extends ConsumerState<RecapShareDialog> {
  final _image = GlobalKey();
  bool _hideNames = true;
  bool _busy = false;
  bool _failed = false;

  /// The image's size in logical pixels; it's rendered at 3×.
  static const _size = Size(360, 450);

  Future<void> _share() async {
    setState(() {
      _busy = true;
      _failed = false;
    });
    try {
      final boundary =
          _image.currentContext!.findRenderObject()! as RenderRepaintBoundary;
      final image = await boundary.toImage(pixelRatio: 3);
      final data = await image.toByteData(format: ui.ImageByteFormat.png);
      image.dispose();
      if (data == null) throw StateError('No image');
      await ref.read(shareFileProvider)(
        name: 'your-week-${widget.recap.weekStart ?? ''}.png',
        mimeType: 'image/png',
        bytes: Uint8List.view(data.buffer),
      );
      if (mounted) Navigator.of(context).pop();
    } catch (_) {
      if (mounted) setState(() => _failed = true);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final recap = _hideNames
        ? recapWithoutNames(l10n, widget.recap)
        : widget.recap;
    final cards = recapCards(recap);
    final card = cards[widget.index.clamp(0, cards.length - 1)];
    return Dialog(
      backgroundColor: TokenColors.bgBase,
      insetPadding: const EdgeInsets.all(TokenSpace.s16),
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(TokenRadius.card),
        side: const BorderSide(color: TokenColors.borderGlass),
      ),
      child: SingleChildScrollView(
        padding: const EdgeInsets.all(TokenSpace.s18),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(
              l10n.recapShareTitle,
              style: TokenText.title.copyWith(color: TokenColors.textPrimary),
            ),
            const SizedBox(height: TokenSpace.s12),
            ClipRRect(
              borderRadius: BorderRadius.circular(TokenRadius.tile),
              child: AspectRatio(
                aspectRatio: _size.width / _size.height,
                child: FittedBox(
                  child: RepaintBoundary(
                    key: _image,
                    child: SizedBox.fromSize(
                      size: _size,
                      child: RecapShareImage(card: card, recap: recap),
                    ),
                  ),
                ),
              ),
            ),
            const SizedBox(height: TokenSpace.s8),
            SwitchListTile(
              contentPadding: EdgeInsets.zero,
              title: Text(
                l10n.recapShareHideNames,
                style: TokenText.body.copyWith(color: TokenColors.textPrimary),
              ),
              subtitle: Text(
                l10n.recapShareHideNamesNote,
                style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
              ),
              value: _hideNames,
              onChanged: (v) => setState(() => _hideNames = v),
            ),
            const SizedBox(height: TokenSpace.s8),
            GradientButton(
              label: l10n.recapShareButton,
              busy: _busy,
              onPressed: _share,
            ),
            if (_failed) ...[
              const SizedBox(height: TokenSpace.s8),
              Text(
                l10n.recapShareFailed,
                style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
              ),
            ],
            const SizedBox(height: TokenSpace.s8),
            Text(
              l10n.recapShareLocal,
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ],
        ),
      ),
    );
  }
}

/// The image itself: the card on the screen's background with its mood's
/// glow, the week's dates and the app's name, and nothing else.
class RecapShareImage extends StatelessWidget {
  const RecapShareImage({super.key, required this.card, required this.recap});

  final RecapCard card;
  final WeekRecap recap;

  @override
  Widget build(BuildContext context) {
    return DecoratedBox(
      decoration: const BoxDecoration(gradient: TokenGradients.screen),
      child: DecoratedBox(
        decoration: BoxDecoration(
          gradient: RadialGradient(
            center: const Alignment(-0.3, -0.4),
            radius: 0.9,
            colors: [
              card.mood.glow.withValues(alpha: card.mood.glowAlpha),
              card.mood.glow.withValues(alpha: 0),
            ],
          ),
        ),
        child: Padding(
          padding: const EdgeInsets.all(TokenSpace.s24),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Expanded(
                child: FittedBox(
                  fit: BoxFit.scaleDown,
                  alignment: Alignment.topLeft,
                  child: SizedBox(
                    width: 312,
                    child: RecapCardView(
                      card: card,
                      recap: recap,
                      play: false,
                      forImage: true,
                    ),
                  ),
                ),
              ),
              const SizedBox(height: TokenSpace.s12),
              Row(
                children: [
                  Text(
                    recapDates(recap.weekStart, recap.weekEnd),
                    style: TokenText.caption.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
                  const Spacer(),
                  const SizedBox(
                    height: 14,
                    child: FittedBox(child: Wordmark()),
                  ),
                ],
              ),
            ],
          ),
        ),
      ),
    );
  }
}
