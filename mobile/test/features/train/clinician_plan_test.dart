import 'dart:async';

import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/train/clinician_plan.dart';
import 'package:relentless/routing/app_routes.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_training.dart';

// A clinician's plan (FR-TRN-43). Made-up names, dates and figures.

const _templateId = 'f0000000-0000-4000-8000-000000000001';

Map<String, Object?> _record() => {
  'name': 'Push',
  'plan': {
    'setBy': 'A made-up physio',
    'setOn': '2026-11-20',
    'reviewOn': '2026-12-18',
  },
  'since': '2026-11-20',
  'planned': [
    {
      'id': 'te-1',
      'ord': 0,
      'exerciseId': 'ex-1',
      'exerciseName': 'Made-up hold',
      'weightRule': 'AS_SHOWN',
      'weightStep': 1,
      'sets': 3,
      'repMin': 8,
      'repMax': 12,
      'restSeconds': 30,
      'restIsDefault': false,
      'supersetWithNext': false,
      'notes': '',
      'targetSeconds': 45,
    },
  ],
  'sessions': [pushWeek3()],
};

void main() {
  testWidgets('a session in the builder can be marked as a clinician\'s plan', (
    tester,
  ) async {
    tester.usePhoneScreen();
    final backend = FakeBackend()..serveLibrary();
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.text('Workout').last);
    await tester.settle();
    await tester.tap(find.text('Build a block'));
    await tester.settle();
    await tester.tapText('Start from scratch');
    await tester.tapText('Add exercise from library');
    await tester.tap(find.text('Unilateral Bench Machine').last);
    await tester.settle();

    await tester.tapText('Session 1: rename, duplicate or remove');
    await tester.tap(find.text("A clinician's plan"));
    await tester.settle();
    await tester.enterText(
      find.widgetWithText(TextField, 'Who set it'),
      'A made-up physio',
    );
    await tester.pump();
    await tester.tap(find.text('Save').last);
    await tester.settle();
    expect(find.text('Set by A made-up physio'), findsOneWidget);
    expect(
      find.text(
        'Only you change it. The coach follows it and never proposes a change.',
      ),
      findsOneWidget,
    );

    await tester.tapText('Save block · 1 sessions × 4 weeks');
    await tester.settle();
    final saved =
        backend.requests.lastWhere((r) => r.key == 'POST /api/v1/blocks').body!
            as Map;
    final session = (saved['sessions'] as List).single as Map;
    expect(session['clinicianPlan'], {'setBy': 'A made-up physio'});
  });

  testWidgets('the record shows the plan and what was done since it was set', (
    tester,
  ) async {
    tester.usePhoneScreen();
    final backend = FakeBackend()..serveTraining();
    backend.handlers['GET /api/v1/session-templates/$_templateId/record'] = (
      _,
    ) => FakeBackend.json(200, _record());
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    unawaited(
      GoRouter.of(tester.element(find.text('Today').last))
          .push(AppRoutes.trainPlanRecord(_templateId)),
    );
    await tester.settle();

    expect(find.byType(PlanRecordScreen), findsOneWidget);
    expect(find.text('Set by A made-up physio'), findsOneWidget);
    expect(find.text('Next review 18 Dec 2026'), findsOneWidget);
    expect(find.text('Made-up hold'), findsOneWidget);
    expect(find.text('3 × 0:45 · rest 30 s'), findsOneWidget);
    expect(find.text('DONE SINCE 20 NOV 2026: 1 SESSION'), findsOneWidget);
    expect(find.text('29 Nov 2026'), findsOneWidget);
  });
}
