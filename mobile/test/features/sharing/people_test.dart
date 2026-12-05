import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart'
    show Scrollable, Semantics, TextField;
import 'package:qr_flutter/qr_flutter.dart';
import 'package:relentless/core/clock.dart';
import 'package:relentless/features/sharing/people_data.dart';
import 'package:relentless/features/shell/app_shell.dart';
import 'package:relentless/ui/bottom_nav.dart';
import 'package:relentless/features/sharing/people_screen.dart';
import 'package:relentless/features/sharing/person_screen.dart';
import 'package:relentless/features/sharing/scan_code_screen.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/l10n/app_localizations_en.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

import 'package:dio/dio.dart' show ResponseBody;

/// People, a manager's section on the phone (SPEC §4.26, FR-SHR-06). Made-up
/// people and figures.
void main() {
  final l10n = AppLocalizationsEn();
  final today = clockProvider.overrideWithValue(
    () => DateTime(2026, 12, 10, 12),
  );

  PersonSummary person(String name, String? day, {bool ended = false}) =>
      PersonSummary(
        newSinceLook: false,
        privateAccount: false,
        recordsThisWeek: 0,
        sessionsThisWeek: 0,
        shares: const [],
        since: DateTime.utc(2026),
        shareId: name,
        name: name,
        lastSession: day == null
            ? null
            : PersonSummaryLastSession(day: day, name: 'Push'),
        endedAt: ended ? DateTime.utc(2026, 12) : null,
      );

  group('in words and order', () {
    final now = DateTime(2026, 12, 10, 12);

    test('speaks kindly of a gap, never of a miss (D56)', () {
      expect(lastSessionWords(l10n, '2026-12-10', now), 'Today');
      expect(lastSessionWords(l10n, '2026-12-09', now), 'Yesterday');
      expect(
        lastSessionWords(l10n, '2026-12-01', now),
        'Last session 9 days ago',
      );
      expect(lastSessionWords(l10n, null, now), 'No sessions yet');
    });

    test('counts the week against a shared goal when there is one', () {
      expect(weekWords(l10n, 3, 4), '3 of 4 this week');
      expect(weekWords(l10n, 3, null), '3 this week');
    });

    test('sorts by recent, longest since or name, ended shares last', () {
      final people = [
        person('Bo', '2026-12-08'),
        person('Al', '2026-12-01'),
        person('Cy', '2026-12-09', ended: true),
        person('Di', '2026-12-09'),
      ];
      List<String?> names(PeopleSort sort) => [
        for (final p in sortPeople(people, sort)) p.name,
      ];
      expect(names(PeopleSort.recent), ['Di', 'Bo', 'Al', 'Cy']);
      expect(names(PeopleSort.longest), ['Al', 'Bo', 'Di', 'Cy']);
      expect(names(PeopleSort.name), ['Al', 'Bo', 'Di', 'Cy']);
    });

    test('reads the code from a scanned link or a bare code', () {
      expect(
        codeFromScan('https://example.test/share/7KQ2-M9XD-4TPA'),
        '7KQ2-M9XD-4TPA',
      );
      expect(codeFromScan(' 7kq2-m9xd-4tpa '), '7KQ2-M9XD-4TPA');
      expect(codeFromScan('https://example.test/somewhere'), isNull);
      expect(codeFromScan('not a code!'), isNull);
      expect(codeFromScan(null), isNull);
    });

    test('shows a set as typed, in the unit it was typed in (FR-TRN-49)', () {
      const measures = ['WEIGHT', 'REPS'];
      expect(
        setFigures(
          l10n,
          measures,
          const PersonSet(
            kind: PersonSetKind.warmup,
            setNo: 0,
            loadEntered: 61.23,
            reps: 8,
            enteredAmount: 135,
            enteredUnit: PersonSetEnteredUnit.lb,
          ),
          null,
        ),
        '135 lb × 8',
      );
      // Sets from before units were kept are kg.
      expect(
        setFigures(
          l10n,
          measures,
          const PersonSet(
            kind: PersonSetKind.warmup,
            setNo: 0,
            loadEntered: 60,
            reps: 5,
          ),
          null,
        ),
        '60 kg × 5',
      );
    });

    test('puts the manager’s own label after the name', () {
      expect(
        personTitle(
          PersonSummary(
            newSinceLook: false,
            privateAccount: false,
            recordsThisWeek: 0,
            sessionsThisWeek: 0,
            shareId: '',
            shares: [],
            since: DateTime.utc(2026),
            name: 'Riley',
            label: 'Tuesday 6am',
          ),
        ),
        'Riley · Tuesday 6am',
      );
      expect(
        personTitle(
          PersonSummary(
            newSinceLook: false,
            privateAccount: false,
            recordsThisWeek: 0,
            sessionsThisWeek: 0,
            shareId: '',
            shares: [],
            since: DateTime.utc(2026),
            name: 'Riley',
          ),
        ),
        'Riley',
      );
    });

    test('makes a link that opens Sharing with the code', () {
      expect(
        codeLink('7KQ2-M9XD-4TPA', origin: 'https://example.test/'),
        'https://example.test/share/7KQ2-M9XD-4TPA',
      );
    });
  });

  void serveManager(FakeBackend backend, {bool managerOnly = false}) {
    final handlers = backend.handlers;
    var only = managerOnly;
    Map<String, Object?> profile() => {
      'displayName': 'Sam Coach',
      'title': 'Personal trainer',
      'termsAccepted': true,
      'termsVersion': 1,
      'titleSuggestions': ['Personal trainer', 'Physio'],
      'managerOnly': only,
    };
    handlers['GET /api/v1/me/manager'] = (_) =>
        FakeBackend.json(200, profile());
    handlers['PUT /api/v1/me/manager/only'] = (request) {
      only = (request.body! as Map)['managerOnly'] as bool;
      return FakeBackend.json(200, profile());
    };
    handlers['PATCH /api/v1/people/p1'] = (_) =>
        ResponseBody.fromString('', 204);
    handlers['GET /api/v1/people/p1/sessions'] = (_) => FakeBackend.json(200, {
      'from': '2026-09-17',
      'to': '2026-12-10',
      'weightUnit': 'LB',
      'sessions': [
        {
          'id': 's1',
          'day': '2026-12-01',
          'name': 'Push',
          'volume': 1000,
          'bodyweightLeftOut': false,
        },
      ],
    });
    handlers['GET /api/v1/people'] = (_) => FakeBackend.json(200, {
      'joined': 2,
      'code': {
        'code': '7KQ2-M9XD-4TPA',
        'categories': [
          {'key': 'workout', 'name': 'Workout'},
        ],
        'body': false,
        'joined': 2,
      },
      'people': [
        {
          'shareId': 'p1',
          'name': 'Riley',
          'label': 'Tuesday 6am',
          'since': '2026-11-01T00:00:00Z',
          'shares': ['Workout'],
          'privateAccount': false,
          'endedAt': null,
          'lastViewedAt': null,
          'lastSession': {
            'day': '2026-12-01',
            'name': 'Push',
            'startedAt': null,
          },
          'sessionsThisWeek': 0,
          'weeklyTarget': 3,
          'recordsThisWeek': 0,
          'newSinceLook': true,
        },
      ],
    });
    handlers['GET /api/v1/people/p1/overview'] = (_) => FakeBackend.json(200, {
      'weekStart': '2026-12-07',
      'today': '2026-12-10',
      'thisWeek': const <Object>[],
      'weeks': [
        {'weekStart': '2026-11-30', 'sessions': 2},
      ],
      'weeklyTarget': 3,
      'goals': [
        {
          'id': 'g1',
          'name': 'Train three times a week',
          'value': 2,
          'target': 3,
          'unit': 'sessions',
          'progress': 0.67,
          'status': 'BEHIND',
        },
      ],
      'records': const <Object>[],
      'block': null,
    });
  }

  testWidgets('a manager has People in the bar, with the list and a '
      'person’s page', (tester) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    serveManager(backend);
    await tester.pumpApp(backend: backend, overrides: [today]);
    await tester.skipSplash();

    await tester.tap(find.bySemanticsLabel(RegExp('^People')));
    await tester.settle();
    expect(find.byType(PeopleScreen), findsOneWidget);
    expect(find.text('Riley · Tuesday 6am'), findsOneWidget);
    expect(find.textContaining('Last session 9 days ago · Push'), findsOne);
    expect(find.textContaining('0 of 3 this week'), findsOne);
    expect(
      find.byWidgetPredicate(
        (w) => w is Semantics && w.properties.label == 'New since you looked',
      ),
      findsOne,
    );

    await tester.scrollUntilVisible(
      find.byType(QrImageView),
      300,
      scrollable: find.byType(Scrollable).first,
    );
    expect(find.byType(QrImageView), findsOneWidget);
    await tester.scrollUntilVisible(
      find.text('Riley · Tuesday 6am'),
      -300,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.tap(find.text('Riley · Tuesday 6am'));
    await tester.settle();
    expect(find.byType(PersonScreen), findsOneWidget);
    expect(find.text('Train three times a week'), findsOneWidget);
    expect(find.text('Behind'), findsOneWidget);
    expect(backend.sentTo('GET /api/v1/people/p1/overview'), hasLength(1));

    // Volumes in the unit the person lifts in (FR-TRN-49).
    await tester.tap(find.text('Sessions'));
    await tester.settle();
    expect(find.textContaining('2,205 lb'), findsWidgets);

    // The manager's own label, which only they see (FR-SHR-06).
    await tester.tap(find.byTooltip('Your label'));
    await tester.settle();
    await tester.enterText(find.byType(TextField), 'Mornings');
    await tester.tap(find.text('Save'));
    await tester.settle();
    expect(backend.sentTo('PATCH /api/v1/people/p1').single.body, {
      'label': 'Mornings',
    });
  });

  testWidgets('a manager here only for their people skips their own health '
      'consents and opens on People, without the bar', (tester) async {
    tester.usePhoneScreen();
    final backend = FakeBackend(
      consentsComplete: false,
      profileComplete: false,
    );
    serveManager(backend);
    await tester.pumpApp(
      backend: backend,
      consentsComplete: false,
      profileComplete: false,
      overrides: [today],
    );
    await tester.skipSplash();

    expect(find.text('Store my health information'), findsOneWidget);
    await tester.tap(find.text('I’m here for the people I look after'));
    await tester.settle();
    expect(find.text('Store my health information'), findsNothing);
    await tester.tap(find.text('Terms of use'));
    await tester.tap(find.text('Privacy notice'));
    await tester.settle();
    await tester.tap(find.text('Agree and continue'));
    await tester.settle();

    expect(backend.sentTo('PUT /api/v1/me/manager/only'), hasLength(1));
    expect(find.byType(PeopleScreen), findsOneWidget);
    expect(find.byType(AppShell), findsOneWidget);
    expect(find.byType(BottomNav), findsNothing);
  });

  testWidgets('someone who isn’t a manager has no People', (tester) async {
    tester.usePhoneScreen();
    await tester.pumpApp(overrides: [today]);
    await tester.skipSplash();
    expect(find.bySemanticsLabel(RegExp('^People')), findsNothing);
  });
}
