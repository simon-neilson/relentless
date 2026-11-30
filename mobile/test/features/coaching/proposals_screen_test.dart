import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/coaching/proposals_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import 'coach_fixtures.dart';

const _id = '9a0d1f00-0000-4000-8000-000000000001';

Map<String, Object?> _edit({int currentVersion = 3}) => {
  'id': _id,
  'sectionId': '5e0c7a10-0000-4000-8000-000000000001',
  'sectionType': 'goals_phases',
  'sectionTitle': 'Goals & phases',
  'baseVersion': 3,
  'currentVersion': currentVersion,
  'currentBodyMd': 'Phase one: get to 94 kg.\nNo alcohol on weeknights.',
  'proposedBodyMd':
      'Phase one is done.\nPhase two: get to 90 kg.\nNo alcohol on weeknights.',
  'reason': "You've reached phase one's target.",
  'status': 'PENDING',
  'sourceOutputId': null,
  'createdAt': '2026-11-29T20:00:00Z',
  'decidedAt': null,
};

void main() {
  Future<FakeBackend> openProposals(
    WidgetTester tester, {
    Map<String, Object?>? edit,
  }) async {
    final backend = FakeBackend();
    serveCoach(backend, today: todayBriefing(briefing: coachOutput()));
    final pending = [edit ?? _edit()];
    backend.handlers['GET /api/v1/context/proposals'] = (_) =>
        FakeBackend.json(200, {'proposals': pending});
    backend.handlers['POST /api/v1/context/proposals/$_id/accept'] = (_) {
      pending.clear();
      return FakeBackend.json(200, {..._edit(), 'status': 'ACCEPTED'});
    };
    backend.handlers['POST /api/v1/context/proposals/$_id/reject'] = (_) {
      pending.clear();
      return FakeBackend.json(200, {..._edit(), 'status': 'REJECTED'});
    };
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Coach, tab 5 of 5'));
    await tester.pumpAndSettle();
    expect(
      find.text(
        'Your coach has suggested a change to what it knows about you.',
      ),
      findsOneWidget,
    );
    await tester.tap(find.text('Review'));
    await tester.pumpAndSettle();
    expect(find.byType(ProposalsScreen), findsOneWidget);
    return backend;
  }

  Object? sentBody(FakeBackend backend) {
    final data = backend
        .sentTo('POST /api/v1/context/proposals/$_id/accept')
        .single
        .options
        .data;
    return data is String ? jsonDecode(data) : data;
  }

  testWidgets(
    'shows the change line by line, and accepting applies all of it (FR-CTX-08)',
    (tester) async {
      final backend = await openProposals(tester);

      expect(find.text("You've reached phase one's target."), findsOneWidget);
      expect(
        find.bySemanticsLabel('Removed: Phase one: get to 94 kg.'),
        findsOneWidget,
      );
      expect(
        find.bySemanticsLabel('Added: Phase two: get to 90 kg.'),
        findsOneWidget,
      );
      expect(find.text('No alcohol on weeknights.'), findsOneWidget);

      await tester.tap(find.text('Accept'));
      await tester.pumpAndSettle();

      expect((sentBody(backend)! as Map)['bodyMd'], isNull);
      expect(
        find.text('Saved as a new version of the section.'),
        findsOneWidget,
      );
      expect(find.textContaining('Nothing waiting'), findsOneWidget);
    },
  );

  testWidgets('each change can be left out on its own (FR-CTX-10)', (
    tester,
  ) async {
    final backend = await openProposals(tester);

    // Keep phase one's line: leave its removal out.
    await tester.tap(
      find.bySemanticsLabel('Removed: Phase one: get to 94 kg.'),
    );
    await tester.pumpAndSettle();
    await tester.tap(find.text('Accept the ticked changes'));
    await tester.pumpAndSettle();

    expect(
      (sentBody(backend)! as Map)['bodyMd'],
      'Phase one: get to 94 kg.\nPhase one is done.\nPhase two: get to 90 kg.\nNo alcohol on weeknights.',
    );
  });

  testWidgets('rejecting changes nothing', (tester) async {
    final backend = await openProposals(tester);

    await tester.tap(find.text('Reject'));
    await tester.pumpAndSettle();

    expect(
      backend.sentTo('POST /api/v1/context/proposals/$_id/reject'),
      hasLength(1),
    );
    expect(
      backend.sentTo('POST /api/v1/context/proposals/$_id/accept'),
      isEmpty,
    );
    expect(find.text('Left as it was.'), findsOneWidget);
  });

  testWidgets('a section changed since can only be rejected', (tester) async {
    await openProposals(tester, edit: _edit(currentVersion: 4));

    expect(
      find.textContaining("You've changed this section since"),
      findsOneWidget,
    );
    final accept = tester.widget<FilledButton>(find.byType(FilledButton));
    expect(accept.onPressed, isNull);
  });
}
