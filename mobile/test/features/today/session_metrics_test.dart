import 'package:flutter/widgets.dart';

import '../../helpers/api_spec.dart';

import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/today/metric_tiles.dart';
import 'package:relentless/features/train/session_kinds_providers.dart';
import 'package:relentless/features/trends/trends_screen.dart';
import 'package:relentless/l10n/app_localizations.dart';

import '../../helpers/fake_backend.dart';

/// Session figures on Today and Trends come from your categories and types,
/// not from a list in the app (FR-GOAL-11, FR-TRD-09, FR-TRN-44).
void main() {
  late AppLocalizations l10n;
  setUpAll(() async {
    l10n = await AppLocalizations.delegate.load(const Locale('en'));
  });

  SessionCategoriesResponse catalog({bool archived = false}) {
    final json = FakeBackend.starterSessionCatalog();
    final categories = json['categories']! as List<Object?>;
    categories.add({
      'id': 'cat-new',
      'key': 'glimmering',
      'name': 'Glimmering',
      'archived': archived,
      'metrics': [
        {
          'metric': 'sessions.glimmering.count',
          'label': 'Glimmering sessions',
          'unit': 'sessions',
          'additive': true,
        },
      ],
      'types': <Object?>[],
    });
    return SessionCategoriesResponse.fromJson(
      apiJson(
        'SessionCategoriesResponse',
        apiJson('SessionCategoriesResponse', json),
      ),
    );
  }

  test("Today's list has each live category and type, named by the server", () {
    final metrics = todayMetricCatalog(l10n, const [], sessions: catalog());
    final sessions = [
      for (final m in metrics)
        if (m.group == MetricGroup.sessions) m.metric,
    ];
    expect(sessions, contains('sessions.workout.strength.days'));
    expect(sessions, contains('sessions.glimmering.count'));
    expect(
      metrics.firstWhere((m) => m.metric == 'sessions.glimmering.count').label,
      'Glimmering sessions',
    );
    // No fixed list: the older names aren't offered again.
    expect(sessions, isNot(contains('workouts.count')));
    expect(
      todayMetricCatalog(
        l10n,
        const [],
        sessions: catalog(archived: true),
      ).map((m) => m.metric),
      isNot(contains('sessions.glimmering.count')),
    );
  });

  test("Trends' charts list each category's count", () {
    final charts = chartMetrics(l10n, sessions: catalog());
    expect(
      charts.map((c) => c.$1),
      containsAll(['sessions.workout.count', 'sessions.glimmering.count']),
    );
    expect(charts.map((c) => c.$1), isNot(contains('workouts.count')));
  });

  test('older names count as what they mean', () {
    final c = catalog();
    expect(
      sessionMetricMeaning(c, 'gym.days'),
      'sessions.workout.strength.days',
    );
    expect(sessionMetricOf(c, 'gym.days')?.type?.name, 'Strength');
    expect(isSessionCount(c, 'workouts.count'), isTrue);
    expect(isSessionCount(c, 'sessions.workout.minutes'), isFalse);
  });
}
