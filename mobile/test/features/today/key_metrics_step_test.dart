import 'package:flutter_test/flutter_test.dart';

import '../../helpers/api_spec.dart';

import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/stats/whats_coming_in.dart';
import 'package:relentless/features/today/getting_started_card.dart';
import 'package:relentless/l10n/app_localizations_en.dart';

/// Getting started's key metrics step (FR-MET-05, FR-ACC-11), with made-up
/// states.
void main() {
  final l10n = AppLocalizationsEn();

  MetricStateView view(String state, {bool notTracked = false}) =>
      MetricStateView.fromJson(
        apiJson(
          'MetricStateView',
          apiJson('MetricStateView', {
            'state': state,
            'notTracked': notTracked,
          }),
        ),
      );

  test('counts late ones as arrived and leaves out I don\'t track this', () {
    final count = keyMetricsCount(
      MetricStates(
        hub: SyncHub.healthConnect,
        today: '',
        states: [
          view('COMING_IN'),
          view('LATE'),
          view('NO_SOURCE'),
          view('NO_SOURCE', notTracked: true),
        ],
      ),
    );
    expect(count, (arrived: 2, total: 3));
  });

  test('the step shows once connected, and is done when all have come in', () {
    List<GettingStartedStep> steps(({int arrived, int total})? key) =>
        gettingStartedSteps(
          l10n,
          connected: true,
          sections: const [],
          logged: false,
          keyMetrics: key,
        );

    expect(
      steps((arrived: 4, total: 6))[1].title,
      'Key metrics coming in, 4 of 6',
    );
    expect(steps((arrived: 4, total: 6))[1].done, isFalse);
    expect(steps((arrived: 6, total: 6))[1].done, isTrue);
    // Not known yet: shown, and not done, so the card doesn't end early.
    expect(steps(null)[1].done, isFalse);
    expect(
      gettingStartedSteps(
        l10n,
        connected: false,
        sections: const [],
        logged: false,
      ).map((s) => s.title),
      isNot(contains('Key metrics coming in')),
    );
  });
}
