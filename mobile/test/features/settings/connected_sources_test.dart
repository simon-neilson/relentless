import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/settings/sources/connected_sources.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

// Connected sources (SPEC §4.21, FR-SRC-01, FR-SRC-02). Made-up sources.

Map<String, Object?> _source(
  String key,
  String name,
  String route, {
  List<String> platforms = const [],
  List<String> records = const ['SESSIONS'],
}) => {
  'key': key,
  'name': name,
  'route': route,
  'records': records,
  'coachSees': true,
  'platforms': platforms,
  'reads': 'What $name reads.',
  'why': 'Why $name is read.',
  'mapped': route == 'PHONE_RECORD' || route == 'API',
  'termsReadOn': null,
  'termsAllow': null,
  'connection': null,
};

void main() {
  testWidgets('each source says what it reads and why before anything is '
      'asked for, and nothing half-built is offered', (tester) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    backend.handlers['GET /api/v1/sources'] = (_) => FakeBackend.json(200, {
      'sources': [
        _source(
          'made_up_hub',
          'Made-up hub',
          'HUB',
          platforms: ['android'],
          records: ['SESSIONS', 'TOTALS'],
        ),
        _source('made_up_timer', 'Made-up timer', 'TIMER'),
        _source(
          'made_up_phone_record',
          'Made-up phone record',
          'PHONE_RECORD',
          platforms: ['android'],
        ),
        _source(
          'made_up_other_hub',
          'Made-up other hub',
          'HUB',
          platforms: ['ios'],
        ),
      ],
    });
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.settle();
    await tester.tap(find.text('Apps & devices'));
    await tester.settle();
    await tester.tapText('Connected sources');

    expect(find.byType(ConnectedSourcesScreen), findsOneWidget);
    expect(find.text('Made-up hub'), findsOneWidget);
    expect(find.text('Made-up timer'), findsOneWidget);
    expect(find.text('Built in'), findsOneWidget);
    // A route this app can't connect yet, and another phone's hub, are hidden.
    expect(find.text('Made-up phone record'), findsNothing);
    expect(find.text('Made-up other hub'), findsNothing);

    await tester.tap(find.text('Made-up hub'));
    await tester.settle();
    expect(find.byType(SourceScreen), findsOneWidget);
    expect(find.text('What Made-up hub reads.'), findsOneWidget);
    expect(find.text('Why Made-up hub is read.'), findsOneWidget);
    expect(find.textContaining('A total never becomes a session'), findsOne);
    expect(find.text('Open Made-up hub'), findsOneWidget);
  });
}
