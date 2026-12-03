import 'dart:ui';

import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/stats/bmr_confidence.dart';
import 'package:relentless/l10n/app_localizations.dart';

void main() {
  final l10n = lookupAppLocalizations(const Locale('en'));

  test('resting burn is labelled on Today and Trends as on its sheet', () {
    expect(
      bmrConfidenceNote(l10n, confidence: 'STARTING', leaningOnPrior: true),
      'Starting figure',
    );
    expect(
      bmrConfidenceNote(l10n, confidence: 'EARLY', leaningOnPrior: false),
      'Early read',
    );
    expect(
      bmrConfidenceNote(l10n, confidence: 'FIRM', leaningOnPrior: false),
      isNull,
    );
  });

  test('the earlier method has no tiers, so it says what it leans on', () {
    expect(
      bmrConfidenceNote(l10n, confidence: null, leaningOnPrior: true),
      'Leaning on your starting estimate',
    );
    expect(
      bmrConfidenceNote(l10n, confidence: null, leaningOnPrior: false),
      isNull,
    );
  });
}
