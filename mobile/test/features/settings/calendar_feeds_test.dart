import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart' show ValueKey;
import 'package:relentless/features/settings/calendar/calendar_feeds.dart';
import 'package:relentless/features/today/coming_up_card.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

// Calendar feeds and Coming up (SPEC FR-SRC-08). A made-up calendar.

Map<String, Object?> _feed() => {
  'id': 'feed-1',
  'name': 'School',
  'host': 'example.test',
  'categoryId': null,
  'leaveOutRepeats': true,
  'onlyWords': <String>[],
  'leaveOutWords': <String>[],
  'status': 'OK',
  'lastReadAt': '2026-12-03T05:00:00Z',
  'lastError': null,
  'itemCount': 1,
};

void main() {
  testWidgets('a calendar is added from Connected sources, read first, and '
      'says it never makes sessions', (tester) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    final feeds = <Map<String, Object?>>[];
    backend.handlers['GET /api/v1/sources'] = (_) =>
        FakeBackend.json(200, {'sources': <Object>[]});
    backend.handlers['GET /api/v1/calendar-feeds'] = (_) =>
        FakeBackend.json(200, {'feeds': feeds, 'maxFeeds': 10});
    backend.handlers['POST /api/v1/calendar-feeds'] = (request) {
      final body = request.body! as Map<String, Object?>;
      expect(body['link'], 'webcal://example.test/made-up.ics');
      expect(body['name'], 'School');
      expect(body['leaveOutRepeats'], true);
      feeds.add(_feed());
      return FakeBackend.json(200, {'feeds': feeds, 'maxFeeds': 10});
    };
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.settle();
    await tester.tap(find.text('Apps & devices'));
    await tester.settle();
    await tester.tapText('Connected sources');
    await tester.tapText('Calendar feeds');

    expect(find.byType(CalendarFeedsScreen), findsOneWidget);
    expect(
      find.textContaining('Nothing on a calendar becomes a session'),
      findsOneWidget,
    );
    await tester.tapText('Add a calendar');
    expect(find.byType(CalendarFeedFormScreen), findsOneWidget);
    await tester.enterText(
      find.byKey(const ValueKey('calendarFeed.link')),
      'webcal://example.test/made-up.ics',
    );
    await tester.enterText(
      find.byKey(const ValueKey('calendarFeed.name')),
      'School',
    );
    await tester.settle();
    await tester.tapText('Read and add');

    expect(find.byType(CalendarFeedsScreen), findsOneWidget);
    expect(find.text('School'), findsOneWidget);
    expect(find.textContaining('1 item coming up'), findsOneWidget);
  });

  testWidgets('Today shows what is coming up, and an item can be hidden', (
    tester,
  ) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    var hidden = false;
    backend.handlers['GET /api/v1/coming-up'] = (_) => FakeBackend.json(200, {
      'items': [
        if (!hidden)
          {
            'id': 'item-1',
            'feedId': 'feed-1',
            'feedName': 'School',
            'categoryId': null,
            'title': 'Maths test',
            'day': '2026-12-08',
            'at': null,
            'hidden': false,
          },
      ],
      'hasFeeds': true,
      'failingFeeds': 0,
    });
    backend.handlers['PUT /api/v1/coming-up/item-1/hidden'] = (_) {
      hidden = true;
      return FakeBackend.json(204, <String, Object?>{});
    };
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();

    await tester.scrollUntilVisible(find.text('Maths test'), 200);
    expect(find.byType(ComingUpCard), findsOneWidget);
    expect(find.textContaining('Tue 8 Dec'), findsOneWidget);
    await tester.tap(find.byKey(const ValueKey('comingUp-item-1-hide')));
    await tester.settle();
    expect(find.text('Maths test'), findsNothing);
  });
}
