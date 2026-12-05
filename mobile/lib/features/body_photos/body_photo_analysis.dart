import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import 'body_photo_widgets.dart';
import '../stats/body_units.dart';

/// The fat and muscle analysis of a photo against an earlier one of the same
/// pose, or of the photo on its own when the second id is null
/// (FR-PHOTO-12). The server keeps each reading, so asking again is free.
final bodyPhotoAnalysisProvider = FutureProvider.autoDispose
    .family<BodyPhotoAnalysisResult, (String, String?)>(
      (ref, ids) => ref
          .watch(apiProvider)
          .bodyPhotos
          .postBodyPhotosAnalysis(
            body: BodyPhotoAnalysisRequest(
              photoId: ids.$1,
              comparedWith: ids.$2,
            ),
          ),
      retry: (_, _) => null,
    );

/// Fat and muscle, compared between two photos (FR-PHOTO-12): the verdict
/// with its confidence, the body-fat ranges, fat and lean in kg when there's
/// a weight near both photos, and each region. Every confidence is already
/// capped by the photos' quality.
class BodyPhotoAnalysisCard extends ConsumerWidget {
  const BodyPhotoAnalysisCard({
    super.key,
    required this.photoId,
    this.comparedWith,
  });

  final String photoId;

  /// The other photo of the same pose; null to read [photoId] on its own.
  final String? comparedWith;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final key = (photoId, comparedWith);
    final async = ref.watch(bodyPhotoAnalysisProvider(key));
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.bodyPhotoAnalysisTitle),
          const SizedBox(height: TokenSpace.s8),
          switch (async) {
            AsyncData(:final value) when value.analysis != null => _Analysis(
              analysis: value.analysis!,
            ),
            AsyncData(:final value) => _Unavailable(
              message: _statusMessage(l10n, value.status),
              onRetry: value.status == 'FAILED'
                  ? () => ref.invalidate(bodyPhotoAnalysisProvider(key))
                  : null,
            ),
            AsyncError(:final error) when !async.isLoading => _Unavailable(
              message: ApiProblem.from(error).message(l10n),
              onRetry: () => ref.invalidate(bodyPhotoAnalysisProvider(key)),
            ),
            _ => _Reading(
              message: comparedWith == null
                  ? l10n.bodyPhotoAnalysisReadingOne
                  : l10n.bodyPhotoAnalysisReading,
            ),
          },
        ],
      ),
    );
  }

  static String _statusMessage(AppLocalizations l10n, String? status) =>
      switch (status) {
        'OFF' => l10n.bodyPhotoAnalysisOff,
        'NO_AI_CONSENT' => l10n.bodyPhotoAnalysisNoConsent,
        'PAUSED' => l10n.bodyPhotoAnalysisPaused,
        _ => l10n.bodyPhotoAnalysisFailed,
      };
}

class _Reading extends StatelessWidget {
  const _Reading({required this.message});

  final String message;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const LinearProgressIndicator(),
        const SizedBox(height: TokenSpace.s8),
        Text(
          message,
          style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
        ),
      ],
    );
  }
}

class _Unavailable extends StatelessWidget {
  const _Unavailable({required this.message, this.onRetry});

  final String message;
  final VoidCallback? onRetry;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          message,
          style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
        ),
        if (onRetry != null)
          Align(
            alignment: AlignmentDirectional.centerEnd,
            child: TextButton(
              onPressed: onRetry,
              child: Text(l10n.bodyPhotoAnalysisRetry),
            ),
          ),
      ],
    );
  }
}

class _Analysis extends ConsumerWidget {
  const _Analysis({required this.analysis});

  final BodyPhotoAnalysisResultAnalysis analysis;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final body = ref.watch(bodyWeightUnitProvider);
    final unit = body.symbol(AppLocalizations.of(context));
    final l10n = AppLocalizations.of(context);
    final pair = analysis.earlierOn != null;
    final regions = analysis.regions ?? const <BodyPhotoRegion>[];
    final visible = [
      for (final r in regions)
        if (r.visible ?? false) r,
    ];
    final hidden = [
      for (final r in regions)
        if (!(r.visible ?? false)) regionLabel(l10n, r.region),
    ];
    final limits = analysis.limits ?? const <String>[];
    final composition = analysis.composition;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          pair
              ? verdictLabel(l10n, analysis.verdict)
              : l10n.bodyPhotoVerdictSingle,
          style: TokenText.title,
        ),
        if (pair) ...[
          const SizedBox(height: TokenSpace.s4),
          Wrap(
            spacing: TokenSpace.s8,
            runSpacing: TokenSpace.s4,
            children: [
              _Pill(confidenceLabel(l10n, analysis.confidence ?? 0)),
              if (analysis.daysApart case final days?)
                _Pill(l10n.bodyPhotoDaysApart(days)),
            ],
          ),
        ],
        if ((analysis.summary ?? '').isNotEmpty) ...[
          const SizedBox(height: TokenSpace.s8),
          Text(analysis.summary!, style: TokenText.bodyS),
        ],
        const SizedBox(height: TokenSpace.s12),
        if (analysis.laterBodyFat case final later?)
          _Figure(
            label: l10n.bodyPhotoBodyFat,
            value: analysis.earlierBodyFat == null
                ? _range(l10n, later.low, later.high)
                : l10n.bodyPhotoBodyFatChange(
                    _range(
                      l10n,
                      analysis.earlierBodyFat!.low,
                      analysis.earlierBodyFat!.high,
                    ),
                    _range(l10n, later.low, later.high),
                  ),
          ),
        if (composition != null) ...[
          _Figure(
            label: l10n.bodyPhotoFatKg,
            value: l10n.bodyPhotoKgChange(
              _signed(BodyUnits.value(composition.fatChangeKg, 'kg', body)),
              unit,
            ),
          ),
          _Figure(
            label: l10n.bodyPhotoLeanKg,
            value: l10n.bodyPhotoKgChange(
              _signed(BodyUnits.value(composition.leanChangeKg, 'kg', body)),
              unit,
            ),
          ),
          _Figure(
            label: l10n.bodyPhotoWeightKg,
            value: l10n.bodyPhotoKgChange(
              _signed(BodyUnits.value(composition.weightChangeKg, 'kg', body)),
              unit,
            ),
            muted: true,
          ),
          Text(
            l10n.bodyPhotoKgPlusMinus(
              (BodyUnits.value(
                composition.plusMinusKg ?? 0,
                'kg',
                body,
              )!).toStringAsFixed(1),
              unit,
            ),
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
        ],
        const SizedBox(height: TokenSpace.s12),
        if (pair)
          Padding(
            padding: const EdgeInsets.only(bottom: TokenSpace.s4),
            child: Row(
              children: [
                const Expanded(child: SizedBox.shrink()),
                _HeaderCell(l10n.bodyPhotoRegionFat),
                _HeaderCell(l10n.bodyPhotoRegionMuscle),
              ],
            ),
          ),
        for (final region in visible) _RegionRow(region: region, pair: pair),
        if (hidden.isNotEmpty) ...[
          const SizedBox(height: TokenSpace.s4),
          Text(
            l10n.bodyPhotoNotVisible(hidden.join(', ')),
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
        ],
        if (limits.isNotEmpty) ...[
          const SizedBox(height: TokenSpace.s8),
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              const Icon(
                LucideIcons.info,
                size: 16,
                color: TokenColors.statusWarning,
              ),
              const SizedBox(width: TokenSpace.s8),
              Expanded(
                child: Text(
                  l10n.bodyPhotoLimits(
                    limits.map((l) => limitLabel(l10n, l)).join(', '),
                  ),
                  style: TokenText.caption.copyWith(
                    color: TokenColors.textMuted,
                  ),
                ),
              ),
            ],
          ),
        ],
        const SizedBox(height: TokenSpace.s8),
        Text(
          l10n.bodyPhotoAnalysedBy(
            photoDay(analysis.analysedAt?.toLocal().toIso8601String()),
          ),
          style: TokenText.caption.copyWith(color: TokenColors.textMuted),
        ),
      ],
    );
  }

  static String _range(AppLocalizations l10n, num? low, num? high) =>
      l10n.bodyPhotoBodyFatRange(_number(low), _number(high));

  static String _number(num? value) {
    final v = (value ?? 0).toDouble();
    return v == v.roundToDouble() ? v.toStringAsFixed(0) : v.toStringAsFixed(1);
  }

  static String _signed(num? value) {
    final v = (value ?? 0).toDouble();
    final sign = v > 0
        ? '+'
        : v < 0
        ? '−'
        : '';
    return '$sign${v.abs().toStringAsFixed(1)}';
  }
}

/// A region's name: shoulders, chest, arms, back, waist, hips or legs.
String regionLabel(AppLocalizations l10n, String? region) => switch (region) {
  'shoulders' => l10n.bodyPhotoRegionShoulders,
  'chest' => l10n.bodyPhotoRegionChest,
  'arms' => l10n.bodyPhotoRegionArms,
  'back' => l10n.bodyPhotoRegionBack,
  'waist' => l10n.bodyPhotoRegionWaist,
  'hips' => l10n.bodyPhotoRegionHips,
  'legs' => l10n.bodyPhotoRegionLegs,
  _ => region ?? '',
};

String verdictLabel(AppLocalizations l10n, String? verdict) =>
    switch (verdict) {
      'FAT_LOSS' => l10n.bodyPhotoVerdictFatLoss,
      'MUSCLE_GAIN' => l10n.bodyPhotoVerdictMuscleGain,
      'RECOMPOSITION' => l10n.bodyPhotoVerdictRecomposition,
      'FAT_GAIN' => l10n.bodyPhotoVerdictFatGain,
      'MUSCLE_LOSS' => l10n.bodyPhotoVerdictMuscleLoss,
      'FAT_AND_MUSCLE_LOSS' => l10n.bodyPhotoVerdictFatAndMuscleLoss,
      'FAT_AND_MUSCLE_GAIN' => l10n.bodyPhotoVerdictFatAndMuscleGain,
      _ => l10n.bodyPhotoVerdictNoClearChange,
    };

/// A confidence in words and percent: confident from 0.75, fairly sure from
/// 0.5, unsure below.
String confidenceLabel(AppLocalizations l10n, num confidence) {
  final percent = (confidence * 100).round();
  if (confidence >= 0.75) return l10n.bodyPhotoConfidenceHigh(percent);
  if (confidence >= 0.5) return l10n.bodyPhotoConfidenceMedium(percent);
  return l10n.bodyPhotoConfidenceLow(percent);
}

String limitLabel(AppLocalizations l10n, String limit) => switch (limit) {
  'POSE' => l10n.bodyPhotoLimitPose,
  'PARTLY_IN_FRAME' => l10n.bodyPhotoLimitPartlyInFrame,
  'CLOTHING' => l10n.bodyPhotoLimitClothing,
  'LIGHTING' => l10n.bodyPhotoLimitLighting,
  'STANCE' => l10n.bodyPhotoLimitStance,
  'CAMERA_ANGLE' => l10n.bodyPhotoLimitCameraAngle,
  'PUMP_OR_FLEX' => l10n.bodyPhotoLimitPumpOrFlex,
  _ => l10n.bodyPhotoLimitOther,
};

String _definitionLabel(AppLocalizations l10n, String? definition) =>
    switch (definition) {
      'LOW' => l10n.bodyPhotoDefinitionLow,
      'SOME' => l10n.bodyPhotoDefinitionSome,
      'CLEAR' => l10n.bodyPhotoDefinitionClear,
      'SHARP' => l10n.bodyPhotoDefinitionSharp,
      _ => '',
    };

class _Pill extends StatelessWidget {
  const _Pill(this.text);

  final String text;

  @override
  Widget build(BuildContext context) {
    return DecoratedBox(
      decoration: BoxDecoration(
        color: TokenColors.surfacePill,
        borderRadius: BorderRadius.circular(TokenRadius.pill),
      ),
      child: Padding(
        padding: const EdgeInsets.symmetric(
          horizontal: TokenSpace.s10,
          vertical: TokenSpace.s4,
        ),
        child: Text(
          text,
          style: TokenText.caption.copyWith(color: TokenColors.textPrimary),
        ),
      ),
    );
  }
}

class _Figure extends StatelessWidget {
  const _Figure({required this.label, required this.value, this.muted = false});

  final String label;
  final String value;
  final bool muted;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: TokenSpace.s4),
      child: Row(
        children: [
          Expanded(child: Text(label, style: TokenText.body)),
          Text(
            value,
            style: TokenText.body.copyWith(
              color: muted ? TokenColors.textMuted : TokenColors.textPrimary,
            ),
          ),
        ],
      ),
    );
  }
}

class _HeaderCell extends StatelessWidget {
  const _HeaderCell(this.text);

  final String text;

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      width: _RegionRow.cellWidth,
      child: Text(
        text.toUpperCase(),
        textAlign: TextAlign.center,
        style: TokenText.label.copyWith(color: TokenColors.textMuted),
      ),
    );
  }
}

/// One region: its name and definition, fat and muscle against the earlier
/// photo, the confidence, and what Claude saw.
class _RegionRow extends StatelessWidget {
  const _RegionRow({required this.region, required this.pair});

  static const cellWidth = 64.0;

  final BodyPhotoRegion region;
  final bool pair;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final definition = _definitionLabel(l10n, region.definition);
    final detail = [
      if (definition.isNotEmpty) definition,
      confidenceLabel(l10n, region.confidence ?? 0),
    ].join(' · ');
    return Semantics(
      container: true,
      child: Padding(
        padding: const EdgeInsets.symmetric(vertical: TokenSpace.s8),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        regionLabel(l10n, region.region),
                        style: TokenText.body,
                      ),
                      Text(
                        detail,
                        style: TokenText.caption.copyWith(
                          color: TokenColors.textMuted,
                        ),
                      ),
                    ],
                  ),
                ),
                if (pair) ...[
                  _Change(value: region.fat, of: l10n.bodyPhotoRegionFat),
                  _Change(value: region.muscle, of: l10n.bodyPhotoRegionMuscle),
                ],
              ],
            ),
            if ((region.note ?? '').isNotEmpty) ...[
              const SizedBox(height: TokenSpace.s4),
              Text(
                region.note!,
                style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
              ),
            ],
          ],
        ),
      ),
    );
  }
}

/// Less, same or more, as an arrow and a word. Neutral colours: whether
/// more muscle or less fat is the aim is the person's goal, not the app's.
class _Change extends StatelessWidget {
  const _Change({required this.value, required this.of});

  final String? value;

  /// Fat or muscle, for the screen reader.
  final String of;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final (icon, word, colour) = switch (value) {
      'LESS' => (
        LucideIcons.arrowDown,
        l10n.bodyPhotoLess,
        TokenColors.accentLight,
      ),
      'MORE' => (
        LucideIcons.arrowUp,
        l10n.bodyPhotoMore,
        TokenColors.accentLight,
      ),
      'SAME' => (LucideIcons.equal, l10n.bodyPhotoSame, TokenColors.textMuted),
      _ => (LucideIcons.minus, l10n.bodyPhotoUnknown, TokenColors.textMuted),
    };
    return SizedBox(
      width: _RegionRow.cellWidth,
      child: Semantics(
        label: '$of: $word',
        excludeSemantics: true,
        child: Column(
          children: [
            Icon(icon, size: 18, color: colour),
            Text(
              word,
              style: TokenText.caption.copyWith(color: colour),
              textAlign: TextAlign.center,
            ),
          ],
        ),
      ),
    );
  }
}
