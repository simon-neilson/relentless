part of 'bmr_working.dart';

// Resting burn's working: the one equation.

class _EquationCard extends StatelessWidget {
  const _EquationCard({required this.b});

  final ExplanationBmr b;

  @override
  Widget build(BuildContext context) {
    final equation = b.equation!;
    final known = equation.known ?? false;
    final caption = equation.caption ?? '';
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          BmrEquationHeading(b: b),
          if (known) ...[
            const SizedBox(height: TokenSpace.s12),
            BmrEquationRow(b: b),
          ],
          if (caption.isNotEmpty) ...[
            const SizedBox(height: TokenSpace.s12),
            Text(caption, style: _muted),
          ],
          if (equation.weightLine case final line?) ...[
            const SizedBox(height: TokenSpace.s4),
            Text(line, style: _muted),
          ],
        ],
      ),
    );
  }
}

/// What the equation's tiles are of, and their unit: every tile is in kcal a
/// day, said once.
class BmrEquationHeading extends StatelessWidget {
  const BmrEquationHeading({super.key, required this.b});

  final ExplanationBmr b;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final equation = b.equation;
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Expanded(child: SectionLabel(equation?.heading ?? '')),
        if (equation?.known ?? false) ...[
          const SizedBox(width: TokenSpace.s8),
          Text(
            l10n.workingPerDay,
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
        ],
      ],
    );
  }
}

/// The one equation resting burn is solved from, as tiles: eaten − (resting +
/// active) = weight change, for an average day. Resting and active sit
/// together as what was burned, and resting, the one that isn't measured, is
/// the tile that stands out, named for the days it's worked out over so it
/// isn't taken for the day's resting burn. Shown on the sheet and at the top
/// of Ask about this figure (FR-TRD-11).
class BmrEquationRow extends ConsumerWidget {
  const BmrEquationRow({super.key, required this.b});

  final ExplanationBmr b;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    // The server gives the weights in the body-weight unit (FR-MEAS-02).
    final weightUnit = ref.watch(bodyWeightUnitProvider).symbol(l10n);
    final e = b.equation!;
    EquationTerm term(
      String? value,
      String label,
      Color color, {
      String? sub,
    }) => EquationTerm(
      value ?? '?',
      label,
      value == null ? _unknown : color,
      sub: value == null ? null : sub,
    );
    final eaten = term(
      e.eaten == null ? null : _kcal(e.eaten),
      l10n.workingTermEaten,
      TokenColors.entryIn,
    );
    final resting = term(
      e.resting == null ? null : _kcal(e.resting),
      e.restingLabel ?? l10n.workingTermResting,
      _doubted(b) ? TokenColors.statusWarning : TokenColors.accentLight,
    );
    final active = term(
      e.active == null ? null : _kcal(e.active),
      l10n.workingTermActive,
      TokenColors.entryOut,
    );
    final change = term(
      e.weightChange == null
          ? null
          : StatsFormat.change(e.weightChange, places: 0),
      l10n.workingTermWeightChange,
      TokenColors.chartWeight,
      // The tile is in kcal a day like the rest; the kilos it stands for sit
      // under it, so nobody has to wonder what the number is of.
      sub: b.weightChange == null
          ? null
          : l10n.workingTermKg(
              StatsFormat.change(b.weightChange, places: 2),
              weightUnit,
            ),
    );
    return Semantics(
      label: l10n.workingBmrEquationLabel(
        eaten.value,
        resting.value,
        active.value,
        change.value,
      ),
      excludeSemantics: true,
      child: IntrinsicHeight(
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Expanded(flex: 10, child: _TermTile(term: eaten)),
            const _Operator('−'),
            Expanded(
              flex: 26,
              child: _Burned(
                resting: resting,
                active: active,
                restingFilled: e.resting != null,
              ),
            ),
            const _Operator('='),
            Expanded(flex: 10, child: _TermTile(term: change)),
          ],
        ),
      ),
    );
  }

  /// A term with nothing to put in it yet.
  static final _unknown = TokenColors.textMuted.withValues(alpha: 0.7);
}

/// What was burned, as a named bracket round resting and active. The
/// bracket is given no total: what these days put resting at isn't the
/// figure the app goes by, so their sum would be a number of nothing.
class _Burned extends StatelessWidget {
  const _Burned({
    required this.resting,
    required this.active,
    required this.restingFilled,
  });

  final EquationTerm resting;
  final EquationTerm active;
  final bool restingFilled;

  @override
  Widget build(BuildContext context) => Container(
    padding: const EdgeInsets.fromLTRB(6, 4, 6, 6),
    decoration: BoxDecoration(
      borderRadius: BorderRadius.circular(TokenRadius.chip + 4),
      border: Border.all(color: TokenColors.borderGlass),
    ),
    child: Column(
      children: [
        Text(
          AppLocalizations.of(context).workingTermBurned,
          style: TokenText.caption.copyWith(color: TokenColors.textMuted),
        ),
        const SizedBox(height: TokenSpace.s4),
        Expanded(
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Expanded(
                flex: 6,
                child: _TermTile(term: resting, filled: restingFilled),
              ),
              const _Operator('+'),
              Expanded(flex: 5, child: _TermTile(term: active)),
            ],
          ),
        ),
      ],
    ),
  );
}

/// One tile of an [EquationRow]: its value, its label and its colour, and
/// under the label, where it helps, the same thing in another unit.
class EquationTerm {
  const EquationTerm(this.value, this.label, this.color, {this.sub});

  final String value;
  final String label;
  final Color color;
  final String? sub;
}

/// An equation as tiles, such as steps + workouts = active burn.
class EquationRow extends StatelessWidget {
  const EquationRow({
    super.key,
    required this.terms,
    required this.operators,
    required this.result,
    required this.warning,
  });

  final List<EquationTerm> terms;
  final List<String> operators;
  final EquationTerm result;
  final bool warning;

  @override
  Widget build(BuildContext context) {
    final children = <Widget>[];
    for (var i = 0; i < terms.length; i++) {
      children.add(Expanded(child: _TermTile(term: terms[i])));
      children.add(_Operator(i < operators.length ? operators[i] : '='));
    }
    children.removeLast();
    children.add(const _Operator('='));
    children.add(Expanded(child: _TermTile(term: result, filled: true)));
    return Semantics(
      label: [
        for (var i = 0; i < terms.length; i++)
          '${i == 0 ? '' : '${operators[i - 1] == '+' ? 'plus' : 'minus'} '}${terms[i].value} ${terms[i].label}',
        'equals ${result.value} ${result.label}',
      ].join(', '),
      excludeSemantics: true,
      child: IntrinsicHeight(
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: children,
        ),
      ),
    );
  }
}

class _Operator extends StatelessWidget {
  const _Operator(this.text);

  final String text;

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      width: 14,
      child: Center(
        child: Text(
          text,
          style: TokenText.title.copyWith(color: TokenColors.textMuted),
        ),
      ),
    );
  }
}

class _TermTile extends StatelessWidget {
  const _TermTile({required this.term, this.filled = false});

  final EquationTerm term;
  final bool filled;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(
        vertical: TokenSpace.s8,
        horizontal: TokenSpace.s4,
      ),
      decoration: BoxDecoration(
        color: filled
            ? term.color.withValues(alpha: 0.12)
            : TokenColors.surfacePill,
        borderRadius: BorderRadius.circular(TokenRadius.chip),
        border: Border.all(
          color: term.color.withValues(alpha: filled ? 0.9 : 0.5),
        ),
      ),
      child: Column(
        mainAxisAlignment: MainAxisAlignment.center,
        children: [
          FittedBox(
            fit: BoxFit.scaleDown,
            child: Text(
              term.value,
              style: TokenText.title.copyWith(color: term.color),
            ),
          ),
          Text(
            term.label,
            textAlign: TextAlign.center,
            style: TokenText.caption.copyWith(
              color: TokenColors.textMuted,
              height: 1.2,
            ),
          ),
          if (term.sub case final sub?)
            FittedBox(
              fit: BoxFit.scaleDown,
              child: Text(
                sub,
                style: TokenText.caption.copyWith(
                  color: TokenColors.textMuted,
                  height: 1.4,
                ),
              ),
            ),
        ],
      ),
    );
  }
}
