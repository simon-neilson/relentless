import '../../l10n/app_localizations.dart';

/// How far resting burn can be leaned on, as a short note under the figure on
/// Today and Trends, in the words its Show the working sheet uses (SPEC §5.3):
/// a starting figure or an early read, and nothing for a firm one. For the
/// earlier method, which has no such tiers, that it's leaning on the starting
/// estimate.
///
/// [confidence] is the API's value: `STARTING`, `EARLY`, `FIRM` or null.
String? bmrConfidenceNote(
  AppLocalizations l10n, {
  required String? confidence,
  required bool leaningOnPrior,
}) => switch (confidence) {
  'STARTING' => l10n.bmrStartingFigure,
  'EARLY' => l10n.bmrEarlyRead,
  'FIRM' => null,
  _ => leaningOnPrior ? l10n.bmrLeaningOnStart : null,
};
