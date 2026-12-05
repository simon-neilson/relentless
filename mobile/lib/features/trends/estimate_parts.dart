part of 'estimate_screen.dart';

// Estimate screen: the cards below the chart (muscle, what drives it, how sure,
// what it needs).

/// The input that stands for fat under the skin grew while the weight trend
/// held or fell, so part of a fall may be muscle (FR-MEAS-07).
class _MuscleCard extends StatelessWidget {
  const _MuscleCard({required this.equation, required this.change});

  final EstimateEquation equation;
  final EstimateResponseChange? change;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final grew = [...?change?.drivers]
        .where((d) => (d.inputChange ?? 0) > 0 && (d.contribution ?? 0) < 0);
    final input = grew.isEmpty ? '' : (grew.first.label ?? '').toLowerCase();
    return Container(
      padding: const EdgeInsets.all(TokenSpace.s14),
      decoration: BoxDecoration(
        color: TokenColors.statusWarning.withValues(alpha: 0.08),
        borderRadius: BorderRadius.circular(TokenRadius.card),
        border: Border.all(
          color: TokenColors.statusWarning.withValues(alpha: 0.5),
        ),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Icon(
            LucideIcons.triangleAlert,
            size: 18,
            color: TokenColors.statusWarning,
          ),
          const SizedBox(width: TokenSpace.s10),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  l10n.estimateMuscleTitle,
                  style: TokenText.bodyS.copyWith(fontWeight: FontWeight.w600),
                ),
                const SizedBox(height: TokenSpace.s4),
                Text(
                  l10n.estimateMuscleBody(
                    input,
                    (equation.label ?? '').toLowerCase(),
                  ),
                  style: TokenText.caption.copyWith(
                    color: TokenColors.textMuted,
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

/// What moved the estimate between the window's first and last estimate,
/// one bar per input.
class _Drivers extends StatelessWidget {
  const _Drivers({required this.change, required this.decimals});

  final EstimateResponseChange change;
  final int decimals;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final drivers = change.drivers ?? const <EstimateDriver>[];
    final biggest = drivers.fold<double>(
      0,
      (m, d) => math.max(m, (d.contribution ?? 0).abs().toDouble()),
    );
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.estimateDriversTitle(_date(change.from))),
          const SizedBox(height: TokenSpace.s8),
          for (final d in drivers)
            Padding(
              padding: const EdgeInsets.symmetric(vertical: TokenSpace.s8),
              child: Row(
                children: [
                  SizedBox(
                    width: 132,
                    child: Text(
                      '${d.label} ${_signed(d.inputChange ?? 0, 1)}',
                      style: TokenText.bodyS,
                    ),
                  ),
                  Expanded(
                    child: _DriverBar(
                      share: biggest == 0
                          ? 0
                          : (d.contribution ?? 0).toDouble() / biggest,
                    ),
                  ),
                  SizedBox(
                    width: 56,
                    child: Text(
                      _signed(d.contribution ?? 0, 1),
                      textAlign: TextAlign.end,
                      style: TokenText.bodyS.copyWith(
                        fontWeight: FontWeight.w600,
                        fontFeatures: const [FontFeature.tabularFigures()],
                      ),
                    ),
                  ),
                ],
              ),
            ),
        ],
      ),
    );
  }
}

/// A bar from the middle: left for a fall, right for a rise.
class _DriverBar extends StatelessWidget {
  const _DriverBar({required this.share});

  /// −1 to 1.
  final double share;

  @override
  Widget build(BuildContext context) => LayoutBuilder(
    builder: (context, constraints) {
      final half = constraints.maxWidth / 2;
      final width = half * share.abs().clamp(0, 1);
      return SizedBox(
        height: 12,
        child: Stack(
          children: [
            Positioned(
              left: half - 0.5,
              top: 0,
              bottom: 0,
              child: Container(width: 1, color: TokenColors.textMuted),
            ),
            Positioned(
              left: share < 0 ? half - width : half,
              top: 2,
              bottom: 2,
              child: Container(
                width: width,
                decoration: BoxDecoration(
                  color: TokenColors.accentLight,
                  borderRadius: BorderRadius.circular(4),
                ),
              ),
            ),
          ],
        ),
      );
    },
  );
}

/// The likely range on a line, with the reference lines and the estimate.
class _HowSure extends StatelessWidget {
  const _HowSure({
    required this.equation,
    required this.latest,
    required this.decimals,
  });

  final EstimateEquation equation;
  final EstimateResponseLatest latest;
  final int decimals;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final low = latest.low!.toDouble();
    final high = latest.high!.toDouble();
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.estimateHowSure),
          const SizedBox(height: TokenSpace.s10),
          Semantics(
            label: l10n.estimateLikely(
              _number(low, decimals),
              _number(high, decimals),
            ),
            child: SizedBox(
              height: 52,
              child: CustomPaint(
                size: Size.infinite,
                painter: _RangePainter(
                  low: low,
                  high: high,
                  value: (latest.value ?? 0).toDouble(),
                  lines: [
                    for (final l in equation.lines ?? const <EstimateLine>[])
                      (l.value ?? 0).toDouble(),
                  ],
                  decimals: decimals,
                ),
              ),
            ),
          ),
          if (equation.errorNote case final note?) ...[
            const SizedBox(height: TokenSpace.s8),
            Text(
              note,
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ],
        ],
      ),
    );
  }
}

/// What's missing for an estimate: the measurements and where to take them,
/// the profile facts, or taking them on the same day (FR-MEAS-07).
class _Needs extends StatelessWidget {
  const _Needs({required this.equation, required this.needs});

  final EstimateEquation equation;
  final EstimateNeeds? needs;

  /// The profile facts still to fill in, by name.
  List<String> _profile(AppLocalizations l10n) => [
    for (final field in needs?.profile ?? const <String>[])
      switch (field) {
        'sex' => l10n.estimateProfileSex,
        'dateOfBirth' => l10n.estimateProfileDob,
        'height' => l10n.estimateProfileHeight,
        _ => field,
      },
  ];

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final profile = _profile(l10n);
    final inputs = equation.inputs ?? const <EstimateInput>[];
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.estimateNeedsTitle),
          const SizedBox(height: TokenSpace.s8),
          Text(equation.about ?? '', style: TokenText.bodyS),
          if (needs?.underAge ?? false) ...[
            const SizedBox(height: TokenSpace.s10),
            Text(l10n.estimateNeedsUnderAge, style: TokenText.bodyS),
          ] else ...[
            if (inputs.isNotEmpty) ...[
              const SizedBox(height: TokenSpace.s12),
              Text(
                l10n.estimateNeedsMeasure,
                style: TokenText.bodyS.copyWith(fontWeight: FontWeight.w600),
              ),
              for (final input in inputs) _InputRow(input),
            ],
            if (needs?.noDayWithAll ?? false) ...[
              const SizedBox(height: TokenSpace.s10),
              Text(l10n.estimateNeedsSameDay, style: TokenText.bodyS),
            ],
            if (profile.isNotEmpty) ...[
              const SizedBox(height: TokenSpace.s10),
              Text(
                l10n.estimateNeedsProfile(profile.join(', ')),
                style: TokenText.bodyS,
              ),
            ],
            const SizedBox(height: TokenSpace.s12),
            OutlinedButton.icon(
              onPressed: () =>
                  context.go(AppRoutes.logStart(LogStart.measurement)),
              icon: const Icon(LucideIcons.ruler, size: 16),
              label: Text(l10n.estimateLogMeasurements),
            ),
          ],
        ],
      ),
    );
  }
}

/// A measurement to take: what it is, where on the body, and what for.
class _InputRow extends StatelessWidget {
  const _InputRow(this.input);

  final EstimateInput input;

  @override
  Widget build(BuildContext context) {
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    return Padding(
      padding: const EdgeInsets.only(top: TokenSpace.s10),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Icon(
            LucideIcons.ruler,
            size: 20,
            color: TokenColors.accentLight,
          ),
          const SizedBox(width: TokenSpace.s10),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  input.label ?? input.key ?? '',
                  style: TokenText.bodyS.copyWith(fontWeight: FontWeight.w600),
                ),
                if (input.site case final site?) Text(site, style: muted),
                if (input.purpose case final purpose?)
                  Text(purpose, style: muted),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
