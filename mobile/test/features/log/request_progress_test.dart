import 'dart:math';

import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/log/request_progress.dart';
import 'package:relentless/l10n/app_localizations_en.dart';

void main() {
  final l10n = AppLocalizationsEn();

  group('following a long request (NFR-UX-11)', () {
    test('a token is a version 4 UUID, new each time', () {
      final token = newProgressToken(Random(1));
      expect(
        token,
        matches(
          RegExp(
            r'^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-'
            r'[0-9a-f]{12}$',
          ),
        ),
      );
      expect(newProgressToken(), isNot(newProgressToken()));
    });

    test('with nothing from the server yet, it waits at its first step', () {
      final status = requestStatus(
        l10n,
        null,
        waiting: 'Reading the sheets',
        serverSteps: 3,
        before: 1,
      );
      expect(status.label, 'Reading the sheets');
      expect(status.step, 2);
      expect(status.steps, 4);
      expect(status.fraction, 0.25);
    });

    test('the bar counts whole steps and the work within this one', () {
      const progress = RequestProgress(
        stage: RequestProgressStage.buildingDraft,
        step: 3,
        steps: 5,
        done: 50,
        total: 100,
        finished: false,
      );
      final status = requestStatus(l10n, progress, waiting: '', serverSteps: 5);
      expect(status.label, 'Building the draft');
      expect(status.detail, 'Day 50 of 100');
      expect(status.fraction, closeTo(2.5 / 5, 1e-9));
    });

    test('a step that can\'t be counted has no count, and finished is '
        'full', () {
      const progress = RequestProgress(
        stage: RequestProgressStage.checkingLogged,
        step: 2,
        steps: 5,
        done: 0,
        total: 0,
        finished: true,
      );
      final status = requestStatus(l10n, progress, waiting: '', serverSteps: 5);
      expect(status.label, "Checking what's already logged");
      expect(status.detail, isNull);
      expect(status.fraction, closeTo(2 / 5, 1e-9));
    });

    test('a single draft part isn\'t counted, several are', () {
      RequestProgress saving(int total) => RequestProgress(
        stage: RequestProgressStage.savingDraft,
        step: 5,
        steps: 5,
        done: 0,
        total: total,
        finished: false,
      );
      String? detail(int total) => requestStatus(
        l10n,
        saving(total),
        waiting: '',
        serverSteps: 5,
      ).detail;
      expect(detail(1), isNull);
      expect(detail(3), 'Part 1 of 3');
    });
  });
}
