part of 'block_coach_screen.dart';

// The review: the draft's sessions, groups and assumptions.

/// A card on the review: its label over its lines.
class _ReviewCard extends StatelessWidget {
  const _ReviewCard({
    required this.label,
    required this.lines,
    this.hero = false,
  });

  final String label;
  final List<Widget> lines;
  final bool hero;

  @override
  Widget build(BuildContext context) => GlassCard(
    hero: hero,
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        SectionLabel(label),
        const SizedBox(height: TokenSpace.s8),
        ...lines,
      ],
    ),
  );
}

/// One of the coach's choices: what it's about, the answer, and where it
/// came from. Tapping it changes it.
class _AssumptionRow extends StatelessWidget {
  const _AssumptionRow({required this.item, required this.onTap});

  final BlockInterviewItem item;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    final source = item.source ?? '';
    return Semantics(
      button: true,
      hint: l10n.blockCoachTapToChange,
      child: InkWell(
        onTap: onTap,
        child: ConstrainedBox(
          constraints: const BoxConstraints(
            minHeight: TokenLayout.minTouchTarget,
          ),
          child: Padding(
            padding: const EdgeInsets.symmetric(
              horizontal: TokenSpace.s18,
              vertical: TokenSpace.s10,
            ),
            child: Row(
              children: [
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(item.label ?? '', style: muted),
                      const SizedBox(height: 2),
                      Text(
                        item.answerText ?? '',
                        style: TokenText.bodyS.copyWith(
                          fontWeight: FontWeight.w600,
                        ),
                      ),
                      if (source.isNotEmpty || item.answered == true)
                        Text(
                          item.answered == true
                              ? l10n.blockCoachYourAnswer
                              : source,
                          style: muted.copyWith(
                            color: item.answered == true
                                ? TokenColors.accentLight
                                : TokenColors.textMuted,
                          ),
                        ),
                    ],
                  ),
                ),
                const Icon(
                  LucideIcons.pencil,
                  size: 16,
                  color: TokenColors.textMuted,
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// Where the questions are up to: one segment per question.
class _Segments extends StatelessWidget {
  const _Segments({required this.count, required this.at});

  final int count;
  final int at;

  @override
  Widget build(BuildContext context) {
    return ExcludeSemantics(
      child: Row(
        children: [
          for (var i = 0; i < count; i++) ...[
            if (i > 0) const SizedBox(width: TokenSpace.s4),
            Expanded(
              child: Container(
                height: 4,
                decoration: BoxDecoration(
                  color: i <= at
                      ? TokenColors.accentBlue
                      : TokenColors.surfaceTrack,
                  borderRadius: BorderRadius.circular(TokenRadius.pill),
                ),
              ),
            ),
          ],
        ],
      ),
    );
  }
}

/// A drafted session: its name, estimated length and exercises.
class _SessionCard extends StatelessWidget {
  const _SessionCard({required this.session});

  final BlockInterviewSession session;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(child: Text(session.name ?? '', style: TokenText.title)),
              Text(l10n.blockCoachMinutes(session.minutes ?? 0), style: muted),
            ],
          ),
          const SizedBox(height: TokenSpace.s8),
          for (final e in session.exercises ?? const <BlockInterviewExercise>[])
            Padding(
              padding: const EdgeInsets.symmetric(vertical: TokenSpace.s4),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text.rich(
                          TextSpan(
                            text: e.name ?? '',
                            children: [
                              if (e.isNew == true)
                                TextSpan(
                                  text: '  ${l10n.blockCoachNew}',
                                  style: muted.copyWith(
                                    color: TokenColors.accentLight,
                                  ),
                                ),
                            ],
                          ),
                          style: TokenText.bodyS,
                        ),
                        if ((e.note ?? '').isNotEmpty)
                          Text(e.note!, style: muted),
                      ],
                    ),
                  ),
                  const SizedBox(width: TokenSpace.s8),
                  Text(
                    _prescription(l10n, e),
                    style: muted,
                    textAlign: TextAlign.end,
                  ),
                ],
              ),
            ),
        ],
      ),
    );
  }
}

/// "3 × 8–12 · rest 2 min" for one drafted exercise.
String _prescription(AppLocalizations l10n, BlockInterviewExercise e) {
  final low = e.repMin ?? 0;
  final high = e.repMax ?? low;
  final reps = low == high ? '$low' : '$low–$high';
  final rest = e.restSeconds ?? 0;
  final restText = rest > 0 && rest % 60 == 0
      ? l10n.blockCoachRestMinutes(rest ~/ 60)
      : l10n.blockCoachRestSeconds(rest);
  return '${e.sets ?? 0} × $reps · $restText';
}

/// Weekly sets for a muscle group, against the last 4 weeks.
class _GroupRow extends StatelessWidget {
  const _GroupRow({required this.group});

  final BlockInterviewGroupSets group;

  static final _format = NumberFormat('0.#');

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    final sets = group.sets ?? 0;
    final last = group.lastWeeks;
    final diff = last == null ? null : sets - last;
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: TokenSpace.s4),
      child: Row(
        children: [
          Expanded(child: Text(group.name ?? '', style: TokenText.bodyS)),
          Text(
            _format.format(sets),
            style: TokenText.bodyS.copyWith(fontWeight: FontWeight.w600),
          ),
          SizedBox(
            width: 96,
            child: Text(
              last == null
                  ? l10n.blockCoachNoHistory
                  : l10n.blockCoachWas(_format.format(last)),
              style: muted.copyWith(
                color: diff == null || diff.abs() < 1
                    ? TokenColors.textMuted
                    : diff > 0
                    ? TokenColors.statusGood
                    : TokenColors.statusWarning,
              ),
              textAlign: TextAlign.end,
            ),
          ),
        ],
      ),
    );
  }
}
