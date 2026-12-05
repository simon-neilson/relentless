import 'dart:io';

import '../../helpers/api_spec.dart';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:intl/date_symbol_data_local.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/today/goals_card.dart';
import 'package:relentless/l10n/app_localizations.dart';

/// A characterization test for how a goal is going (FR-GOAL-05): every line of
/// the goal detail for each kind of goal (by a date, ahead or behind; ongoing,
/// heading the right way or not; weekly, measured or a habit; daily), compared
/// with a committed list. Made-up goals and figures.
///
/// When the detail changes on purpose, regenerate the list with
/// `flutter test test/features/today/goal_detail_test.dart --update-goldens`.
void main() {
  const listPath = 'test/features/today/goal_detail_lines.txt';

  setUpAll(() => initializeDateFormatting('en_AU'));

  final goals = <String, Map<String, Object?>>{
    'by a date, behind': {
      'name': 'Waist',
      'summary': 'Waist: 90 cm by 1 Sep',
      'cadence': 'BY_DATE',
      'kind': 'MEASURED',
      'status': 'BEHIND',
      'unit': 'cm',
      'start': 100,
      'startedOn': '2026-05-01',
      'target': 90,
      'value': 97,
      'expected': 96,
      'neededPerWeek': -0.5,
      'due': '2026-09-01',
      'history': ['ON_TRACK', 'BEHIND', 'BEHIND'],
      'metric': 'measurement.waist',
      'sectionId': 'section-1',
    },
    'by a date, with milestones, one reached and one passed by': {
      'name': 'Weight',
      'summary': 'Weight: 95 kg by 1 Jun',
      'cadence': 'BY_DATE',
      'kind': 'MEASURED',
      'status': 'ON_TRACK',
      'unit': 'kg',
      'start': 104,
      'startedOn': '2026-12-03',
      'target': 95,
      'value': 101.9,
      'expected': 102.1,
      'neededPerWeek': -0.4,
      'due': '2027-06-01',
      'metric': 'weight.trend',
      'sectionId': 'section-1',
      'milestones': {
        'count': 4,
        'reached': 1,
        'next': 3,
        'nextProgress': 0.2,
        'nextNeededPerWeek': -0.3,
        'toGo': 0.9,
        'plannedFrom': 104,
        'plannedOn': '2026-12-03',
        'items': [
          {
            'number': 1,
            'value': 102.5,
            'due': '2027-01-02',
            'state': 'REACHED',
            'reachedOn': '2026-12-28',
            'daysEarly': 5,
            'last': false,
          },
          {
            'number': 2,
            'value': 101.0,
            'due': '2027-02-01',
            'state': 'PASSED',
            'last': false,
          },
          {
            'number': 3,
            'value': 99.5,
            'due': '2027-03-03',
            'state': 'NEXT',
            'last': false,
          },
          {
            'number': 4,
            'value': 95,
            'due': '2027-06-01',
            'state': 'AHEAD',
            'last': true,
          },
        ],
      },
    },
    'by a date, long enough to break down': {
      'name': 'Waist',
      'cadence': 'BY_DATE',
      'kind': 'MEASURED',
      'status': 'ON_TRACK',
      'unit': 'cm',
      'start': 100,
      'target': 90,
      'value': 99,
      'expected': 99.5,
      'due': '2027-06-01',
      'canBreakDown': true,
      'sectionId': 'section-1',
    },
    'by a date, ahead, gaining': {
      'name': 'Squat',
      'summary': 'Lift 120 kg',
      'cadence': 'BY_DATE',
      'kind': 'MEASURED',
      'status': 'ON_TRACK',
      'unit': 'kg',
      'start': 100,
      'startedOn': '2026-05-01',
      'target': 120,
      'value': 112,
      'expected': 110,
    },
    'by a date, exactly on the pace line': {
      'name': 'Weight',
      'cadence': 'BY_DATE',
      'kind': 'MEASURED',
      'status': 'ON_TRACK',
      'unit': 'kg',
      'start': 90,
      'target': 80,
      'value': 85,
      'expected': 85,
    },
    'ongoing, heading the wrong way': {
      'name': 'Weight',
      'summary': 'Weight: keep going down',
      'cadence': 'ONGOING',
      'kind': 'MEASURED',
      'status': 'OFF_TRACK',
      'unit': 'kg',
      'start': 90,
      'startedOn': '2026-04-01',
      'recentChange': 0.4,
      'history': ['DONE', 'OFF_TRACK'],
      'metric': 'weight',
    },
    'ongoing, heading the right way, no start': {
      'name': 'Weight',
      'cadence': 'ONGOING',
      'kind': 'MEASURED',
      'status': 'ON_TRACK',
      'unit': 'kg',
      'recentChange': -0.6,
    },
    'weekly, measured': {
      'name': 'Steps',
      'cadence': 'WEEKLY',
      'kind': 'MEASURED',
      'status': 'TO_GO',
      'unit': 'steps',
      'periodFrom': '2026-06-15',
      'periodTo': '2026-06-21',
      'expected': 30000,
      'history': ['DONE', 'BEHIND', 'ON_TRACK', 'DONE'],
    },
    'weekly, a habit': {
      'name': 'Stretch',
      'cadence': 'WEEKLY',
      'kind': 'HABIT',
      'status': 'TO_GO',
      'periodFrom': '2026-06-15',
      'periodTo': '2026-06-21',
      'expected': 3,
    },
    'daily': {
      'name': 'Protein',
      'summary': 'Protein: at least 150 g a day',
      'cadence': 'DAILY',
      'kind': 'MEASURED',
      'status': 'DONE',
      'unit': 'g',
      'history': ['DONE', 'DONE', 'BEHIND', 'DONE', 'DONE', 'DONE', 'DONE'],
      'metric': 'nutrition.protein',
    },
  };

  testWidgets('every goal detail reads as the committed list says', (
    tester,
  ) async {
    final semantics = tester.ensureSemantics();
    final lines = StringBuffer();
    for (final MapEntry(key: name, value: json) in goals.entries) {
      await tester.pumpWidget(
        ProviderScope(
          child: MaterialApp(
            localizationsDelegates: AppLocalizations.localizationsDelegates,
            supportedLocales: AppLocalizations.supportedLocales,
            home: Scaffold(
              body: SingleChildScrollView(
                child: GoalDetail(
                  goal: GoalProgress.fromJson(apiJson('GoalProgress', json)),
                ),
              ),
            ),
          ),
        ),
      );
      lines.writeln('== $name');
      for (final text in tester.widgetList<Text>(find.byType(Text))) {
        lines.writeln(text.data);
      }
      for (final node
          in find
              .bySemanticsLabel(RegExp('.'))
              .evaluate()
              .map((e) => tester.getSemantics(find.byWidget(e.widget)))) {
        if (node.label.isNotEmpty) lines.writeln('spoken: ${node.label}');
      }
    }
    semantics.dispose();
    final file = File(listPath);
    if (autoUpdateGoldenFiles || !file.existsSync()) {
      file.writeAsStringSync(lines.toString());
    }
    expect(lines.toString(), file.readAsStringSync());
  });
}
