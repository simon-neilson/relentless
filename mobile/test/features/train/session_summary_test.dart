import 'dart:io';

import '../../helpers/api_spec.dart';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/coaching/coach_data.dart';
import 'package:relentless/features/train/session_summary_screen.dart';
import 'package:relentless/features/train/train_features.dart';
import 'package:relentless/features/train/training_providers.dart';
import 'package:relentless/l10n/app_localizations.dart';

import '../../helpers/fake_training.dart';

typedef Json = Map<String, Object?>;

/// A characterization test for the finished session (FR-TRN-13, FR-TRN-14,
/// FR-TRN-40): every line the summary shows, with the colour of each figure
/// against last time, for sessions that beat last time or fell short, led by
/// volume or by a headline total, just finished or opened from Sessions, and
/// still on the phone. Compared with a committed list. Made-up figures.
///
/// When the summary changes on purpose, regenerate the list with
/// `flutter test test/features/train/session_summary_test.dart --update-goldens`.
void main() {
  const listPath = 'test/features/train/session_summary_lines.txt';
  final quantities = TrainFeatures.quantities;
  tearDown(() => TrainFeatures.quantities = quantities);

  /// Push in week [week], finished at 8:05 in the morning, local time.
  Json session({
    int? week = 3,
    num volume = 5300,
    num? previous = 5000,
    bool beat = true,
    required Json summary,
  }) => pushWeek3()
    ..['status'] = 'FINISHED'
    ..['weekNo'] = week
    ..['startedAt'] = DateTime(2026, 12, 1, 7).toUtc().toIso8601String()
    ..['endedAt'] = DateTime(2026, 12, 1, 8, 5).toUtc().toIso8601String()
    ..['volume'] = volume
    ..['previousVolume'] = previous
    ..['beatPrevious'] = beat
    ..['summary'] = {
      'durationMinutes': 65,
      'sets': 4,
      'byExercise': [
        {
          'exerciseId': pushExercise(0)['exerciseId'],
          'name': 'Unilateral Bench Machine',
          'volume': 1403,
          'percentChange': -35.1,
        },
        {
          'exerciseId': pushExercise(1)['exerciseId'],
          'name': 'Incline press',
          'volume': 900,
          'percentChange': 4.2,
        },
        {
          'exerciseId': pushExercise(2)['exerciseId'],
          'name': 'Cable flies flat',
          'volume': 0,
        },
      ],
      'records': <Object?>[],
      ...summary,
    };

  final records = [
    {
      'kind': 'HEAVIEST_LOAD',
      'exerciseName': 'Unilateral Bench Machine',
      'value': 100,
    },
    {
      'kind': 'BEST_E1RM',
      'exerciseName': 'Unilateral Bench Machine',
      'value': 121.4,
      'setId': benchSetId(1),
    },
    {
      'kind': 'MOST_REPS_AT_LOAD',
      'exerciseName': 'Incline press',
      'value': 9,
      'atLoad': 40,
    },
    {'kind': 'EXERCISE_VOLUME', 'exerciseName': 'Incline press', 'value': 900},
    {'kind': 'SESSION_VOLUME', 'value': 5300},
  ];

  // (name, from the list, on the phone, quantities on, the session)
  final scenarios = <(String, bool, bool, bool, Json)>[
    (
      'from Sessions, beat last week, records, block complete',
      true,
      false,
      true,
      session(
        summary: {
          'percentChange': 6,
          'activeKcal': 312,
          'kcalSource': 'WATCH',
          'records': records,
          'blockComplete': true,
        },
      ),
    ),
    (
      'just finished on the phone, week 1, nothing to compare',
      false,
      true,
      true,
      session(week: 1, previous: null, beat: false, summary: {}),
    ),
    (
      'just finished, week 2, short of last week, coach burn',
      false,
      true,
      true,
      session(
        week: 2,
        volume: 4800,
        beat: false,
        summary: {
          'percentChange': -4,
          'activeKcal': 300,
          'kcalSource': 'COACH',
        },
      ),
    ),
    (
      'no week, learned burn',
      false,
      true,
      true,
      session(
        week: null,
        summary: {'activeKcal': 280, 'kcalSource': 'LEARNED'},
      ),
    ),
    (
      'just finished, estimated burn',
      false,
      true,
      true,
      session(summary: {'activeKcal': 250}),
    ),
    (
      'a headline where less is better, beaten, with distance',
      true,
      false,
      true,
      session(
        summary: {
          'headline': {
            'key': 'time',
            'name': 'Time',
            'value': 600,
            'previousValue': 660,
            'unit': 's',
            'better': 'LESS',
          },
          'quantities': {'meters': 5000, 'count': 12},
          'activeKcal': 400,
          'kcalSource': 'WATCH',
        },
      ),
    ),
    (
      'a headline where more is better, short, with a count',
      true,
      false,
      true,
      session(
        summary: {
          'headline': {
            'key': 'count',
            'name': 'Rounds',
            'value': 30,
            'previousValue': 40,
            'unit': 'rounds',
            'better': 'MORE',
          },
          'quantities': {'meters': 0, 'count': 30},
        },
      ),
    ),
    (
      'a headline with no direction, last time nothing',
      true,
      false,
      true,
      session(
        summary: {
          'headline': {
            'key': 'time',
            'name': 'Time',
            'value': 300,
            'previousValue': 0,
            'unit': 's',
          },
        },
      ),
    ),
    (
      'a headline where less is better, done in nothing',
      true,
      false,
      true,
      session(
        summary: {
          'headline': {
            'name': 'Time',
            'value': 0,
            'previousValue': 60,
            'unit': 's',
            'better': 'LESS',
          },
        },
      ),
    ),
    (
      'a headline with quantities off',
      true,
      false,
      false,
      session(
        summary: {
          'percentChange': 6,
          'headline': {
            'name': 'Time',
            'value': 600,
            'previousValue': 660,
            'unit': 's',
            'better': 'LESS',
          },
          'quantities': {'meters': 5000},
        },
      ),
    ),
  ];

  String spans(InlineSpan span) {
    final out = StringBuffer();
    span.visitChildren((child) {
      if (child case TextSpan(:final text?, :final style)) {
        out.write(text);
        if (style?.color case final colour?) {
          out.write(' [${colour.toARGB32().toRadixString(16)}]');
        }
        out.write(' | ');
      }
      return true;
    });
    return out.toString();
  }

  testWidgets('every line of each summary matches the list', (tester) async {
    tester.view.physicalSize = const Size(800, 6000);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    final lines = StringBuffer();
    for (final (name, fromList, onPhone, quantitiesOn, json) in scenarios) {
      TrainFeatures.quantities = quantitiesOn;
      final view = WorkoutView.fromJson(apiJson('WorkoutView', json));
      final id = view.id!;
      await tester.pumpWidget(
        ProviderScope(
          key: UniqueKey(),
          overrides: [
            workoutProvider(id).overrideWith((ref) async => view),
            finishedOnPhoneProvider(id).overrideWith((ref) => onPhone),
            sessionReviewProvider(id).overrideWith((ref) async => null),
          ],
          child: MaterialApp(
            localizationsDelegates: AppLocalizations.localizationsDelegates,
            supportedLocales: AppLocalizations.supportedLocales,
            home: SessionSummaryScreen(workoutId: id, fromList: fromList),
          ),
        ),
      );
      await tester.pumpAndSettle();
      lines.writeln('== $name');
      for (final text in tester.widgetList<Text>(find.byType(Text))) {
        lines.writeln(text.data ?? spans(text.textSpan!));
      }
      for (final bar in tester.widgetList(
        find.byWidgetPredicate((w) => '${w.runtimeType}' == '_TargetBar'),
      )) {
        lines.writeln(
          'bar: ${((bar as dynamic).share as double).toStringAsFixed(3)}',
        );
      }
      lines.writeln();
    }
    final actual = lines.toString();
    final file = File(listPath);
    if (autoUpdateGoldenFiles || !file.existsSync()) {
      file.writeAsStringSync(actual);
    }
    expect(actual, file.readAsStringSync());
  });
}
