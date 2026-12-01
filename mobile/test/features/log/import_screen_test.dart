import 'dart:async';
import 'dart:convert';
import 'dart:typed_data';

import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/log/draft_screen.dart';
import 'package:relentless/features/log/import_file.dart';
import 'package:relentless/features/log/import_mapping_sheet.dart';
import 'package:relentless/features/log/import_screen.dart';
import 'package:relentless/features/log/imports_screen.dart';
import 'package:relentless/features/log/request_progress.dart';
import 'package:relentless/ui/gradient_button.dart';
import 'package:relentless/ui/task_progress.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_import_backend.dart';
import '../../helpers/fake_log_backend.dart';
import 'log_test_helpers.dart';

void main() {
  late FakeImportBackend imports;

  ImportFile file(String name, [String content = 'Day,Energy\n']) =>
      (name: name, bytes: Uint8List.fromList(utf8.encode(content)));

  /// Opens Import a file from the Log tab's menu. Choosing a file picks
  /// [chosen]; the upload makes [upload].
  Future<FakeLogBackend> openImports(
    WidgetTester tester, {
    ImportFile? chosen,
    Json? upload,
    void Function(FakeImportBackend imports)? prepare,
  }) async {
    final log = await openLog(
      tester,
      prepare: (log) {
        imports = FakeImportBackend(log);
        if (upload != null) imports.nextUpload = upload;
        prepare?.call(imports);
      },
      overrides: [
        chooseImportFileProvider.overrideWithValue(() async => chosen),
      ],
    );
    await tester.tap(find.byTooltip('More'));
    await tester.settle();
    await tester.tap(find.text('Import a file'));
    await tester.settle();
    expect(find.byType(ImportsScreen), findsOneWidget);
    return log;
  }

  /// Chooses the file and waits for its import to open.
  Future<void> upload(WidgetTester tester) async {
    await tester.tap(find.text('Choose a file'));
    await tester.settle();
    expect(find.byType(ImportScreen), findsOneWidget);
  }

  /// Scrolls the import screen's list until [text] is built and visible. (The
  /// preview's sideways scroller is the screen's last Scrollable, so
  /// tapText won't do.)
  Future<void> scrollTo(WidgetTester tester, String text) async {
    await tester.scrollUntilVisible(
      find.text(text),
      120,
      scrollable: find
          .descendant(
            of: find.byType(ImportScreen),
            matching: find.byType(Scrollable),
          )
          .first,
    );
    await tester.pump();
  }

  /// Scrolls to [text] and taps it.
  Future<void> tapOnImport(WidgetTester tester, String text) async {
    await scrollTo(tester, text);
    await tester.tap(find.text(text));
    await tester.settle();
  }

  GradientButton button(WidgetTester tester, String label) =>
      tester.widget<GradientButton>(
        find.ancestor(
          of: find.text(label),
          matching: find.byType(GradientButton),
        ),
      );

  group('bulk back-load (FR-BACK-06)', () {
    testWidgets('the old Diet sheet is recognised and comes in as daily '
        'totals, then its draft is reviewed', (tester) async {
      await openImports(
        tester,
        chosen: file('Diet.xlsx'),
        upload: FakeImportBackend.dietSheet(),
      );
      await upload(tester);

      expect(imports.uploads.single.name, 'Diet.xlsx');
      expect(find.text('Diet.xlsx'), findsOneWidget);
      expect(find.text('Recognised as your old Diet sheet.'), findsOneWidget);
      expect(find.textContaining('is a gym-block grid'), findsOneWidget);
      expect(find.text('Activity: workout'), findsOneWidget);
      await scrollTo(tester, 'Run the import');
      expect(
        button(tester, 'Run the import').onPressed,
        isNull,
        reason: 'how the days come in has to be chosen first',
      );

      await tapOnImport(tester, 'Daily totals, notes kept');
      await tester.settle();
      final request = imports.mappingRequests.single;
      expect(request['mode'], 'DAILY_TOTALS');
      expect((request['mapping']! as Json)['dateColumn'], 'Date');

      await tapOnImport(tester, 'Run the import');
      await tester.settle();
      expect(
        find.text("The draft is ready. Check each day before it's saved."),
        findsOneWidget,
      );

      await tapOnImport(tester, 'Review the draft');
      await tester.settle();
      expect(find.byType(DraftScreen), findsOneWidget);
      expect(find.text('2,100 kcal'), findsWidgets);
    });

    testWidgets('Claude maps an unknown sheet, and itemising shows its cost '
        'before it runs', (tester) async {
      await openImports(tester, chosen: file('food.csv'));
      await upload(tester);

      expect(find.textContaining('Needs mapping'), findsOneWidget);
      expect(find.text('Food eaten'), findsOneWidget, reason: 'the preview');

      await tester.tap(find.text('Ask Claude to map it'));
      await tester.settle();
      expect(
        find.text(
          'Proposed by Claude. Check it against the preview before you run it.',
        ),
        findsOneWidget,
      );

      await tapOnImport(tester, 'Itemised by Claude');
      await tester.settle();
      expect(imports.mappingRequests.single['mode'], 'ITEMISED');
      expect(find.textContaining(r'About A$0.42 for 30 days.'), findsOneWidget);

      // tapOnImport settles for 1.2 s after the tap, within the first poll.
      await tapOnImport(tester, r'Run it, about A$0.42');
      expect(find.text('Step 1 of 2 · 0 of 30 days'), findsOneWidget);

      await tester.pump(ImportScreen.pollEvery);
      await tester.pump();
      expect(find.text('Step 1 of 2 · 15 of 30 days'), findsOneWidget);

      await tester.pump(ImportScreen.pollEvery);
      await tester.pump();
      expect(find.text('Review the draft'), findsOneWidget);
      expect(imports.backend.sentTo(_run(imports)), hasLength(1));
    });

    testWidgets('a sheet can be mapped by hand', (tester) async {
      await openImports(tester, chosen: file('food.csv'));
      await upload(tester);

      await tester.tap(find.text('Map it myself'));
      await tester.settle();
      expect(find.byType(ImportMappingSheet), findsOneWidget);

      final sheetList = find
          .descendant(
            of: find.byType(ImportMappingSheet),
            matching: find.byType(Scrollable),
          )
          .first;

      Future<void> save() async {
        await tester.scrollUntilVisible(
          find.text('Use this mapping'),
          200,
          scrollable: sheetList,
        );
        await tester.pump();
        await tester.tap(find.text('Use this mapping'));
        await tester.settle();
      }

      await save();
      expect(find.text('Choose the date column.'), findsOneWidget);

      Future<void> pick(String field, String column) async {
        // Back to the top of the form, then down to the field.
        await tester.drag(sheetList, const Offset(0, 3000));
        await tester.settle();
        final dropdown = find.ancestor(
          of: find.text(field),
          matching: find.byType(DropdownButtonFormField<String?>),
        );
        await tester.scrollUntilVisible(dropdown, 120, scrollable: sheetList);
        await tester.pump();
        await tester.tap(dropdown);
        await tester.settle();
        await tester.tap(find.text(column).last);
        await tester.settle();
      }

      await pick('Date', 'Day');
      await pick('Calories', 'Energy');
      await save();

      final request = imports.mappingRequests.single;
      final mapping = request['mapping']! as Json;
      expect(mapping['dateColumn'], 'Day');
      expect(mapping['kcal'], 'Energy');
      expect(mapping['notes'], isNull);
      expect(request['mode'], 'DAILY_TOTALS');
      expect(find.text('Mapped by you.'), findsOneWidget);
    });

    testWidgets('a file over 10 MB is refused before it is sent', (
      tester,
    ) async {
      await openImports(
        tester,
        chosen: (name: 'big.csv', bytes: Uint8List(maxImportBytes + 1)),
      );

      await tester.tap(find.text('Choose a file'));
      await tester.settle();

      expect(
        find.text('That file is over 10 MB. Split it, or export fewer rows.'),
        findsOneWidget,
      );
      expect(imports.uploads, isEmpty);
      expect(find.byType(ImportScreen), findsNothing);
    });

    testWidgets('a run the API refuses says why', (tester) async {
      await openImports(
        tester,
        chosen: file('Diet.xlsx'),
        upload: FakeImportBackend.dietSheet(),
        prepare: (imports) =>
            imports.runProblem = (429, 'This month’s AI budget is used up.'),
      );
      await upload(tester);
      await tapOnImport(tester, 'Itemised by Claude');
      await tester.settle();

      await tapOnImport(tester, r'Run it, about A$0.42');
      await tester.settle();

      expect(find.text('This month’s AI budget is used up.'), findsOneWidget);
      expect(find.text('Review the draft'), findsNothing);
    });

    testWidgets("a gym grid's exercises go to Train's library, once", (
      tester,
    ) async {
      await openImports(
        tester,
        chosen: file('Diet.xlsx'),
        upload: FakeImportBackend.dietSheet(),
      );
      await upload(tester);

      expect(find.text('Gym grid: Gym'), findsOneWidget);
      expect(
        find.text('Push: Machine decline press, Cable flies flat'),
        findsOneWidget,
      );
      await tapOnImport(tester, 'Add its 3 exercises to Train');

      expect(imports.gymGridRequests, ['Gym']);
      expect(
        find.text("Added 3 exercises to Train's library."),
        findsOneWidget,
      );
      expect(
        find.text(
          'The coach proposed muscles, equipment and weight steps for the new '
          'ones. Check them in Train.',
        ),
        findsOneWidget,
      );
      expect(find.text('Add its 3 exercises to Train'), findsNothing);
    });

    testWidgets('a saved import can be put back as it was before it '
        '(FR-HIST-03)', (tester) async {
      const first = 'c1000000-0000-4000-8000-000000000001';
      const second = 'c1000000-0000-4000-8000-000000000002';
      final log = await openImports(
        tester,
        prepare: (imports) {
          final draftId = imports.log.addDraft('Diet.xlsx', {
            '2026-03-02': [('Daily total', 2100)],
          });
          imports.log.drafts[draftId]!
            ..['status'] = 'COMMITTED'
            ..['changesets'] = [
              {'id': first, 'createdAt': '2026-11-29T02:00:00Z'},
              {'id': second, 'createdAt': '2026-11-29T02:05:00Z'},
            ];
          imports.log.revertChanges = [
            {
              'entityType': 'entry',
              'entityId': 'a0000000-0000-4000-8000-000000000001',
              'action': 'DELETED',
              'description': 'Daily total',
              'occurredOn': '2026-03-02',
            },
          ];
          imports.add(
            FakeImportBackend.dietSheet()
              ..['fileName'] = 'Diet.xlsx'
              ..['status'] = 'READY'
              ..['draftId'] = draftId,
          );
        },
      );
      await tester.tap(find.text('Diet.xlsx'));
      await tester.settle();

      await tapOnImport(tester, 'Put back as before this import');

      final dryRun =
          log.backend.sentTo('POST /api/v1/revert').single.body! as Json;
      expect(dryRun['dryRun'], true);
      expect(dryRun['scope'], {
        'kind': 'CHANGESETS',
        'changesetIds': [first, second],
      });
      expect(
        DateTime.parse(dryRun['at']! as String)
            .isAtSameMomentAs(DateTime.utc(2026, 11, 29, 1, 59, 59, 999)),
        isTrue,
        reason: 'just before the first batch',
      );
      expect(
        find.text('Put things back as they were before this import?'),
        findsOneWidget,
      );
      expect(find.text('Remove Daily total'), findsOneWidget);

      await tester.tap(find.text('Put it back'));
      await tester.settle();
      expect(find.text('Import put back'), findsOneWidget);
    });

    testWidgets('loading a sheet shows a bar and each step in plain words '
        '(NFR-UX-11)', (tester) async {
      final reply = Completer<void>();
      await openImports(
        tester,
        chosen: file('Workout.xlsx'),
        upload: FakeImportBackend.dietSheet(),
        prepare: (imports) {
          final upload = imports.backend.handlers['POST /api/v1/imports']!;
          imports.backend.slowHandlers['POST /api/v1/imports'] =
              (request) async {
                await reply.future;
                return upload(request);
              };
          imports.backend.prefixHandlers['GET /api/v1/progress/'] = (_) =>
              FakeBackend.json(200, {
                'stage': 'READING_FILE',
                'step': 1,
                'steps': 3,
                'done': 1,
                'total': 3,
                'detail': 'Diet',
                'finished': false,
              });
        },
      );

      await tester.tap(find.text('Choose a file'));
      await tester.pump();
      expect(find.text('Sending the file'), findsOneWidget);
      expect(find.textContaining('Keep the app open'), findsOneWidget);

      await tester.pump(RequestFollower.pollEvery);
      await tester.pump();
      expect(find.text('Reading the sheets'), findsOneWidget);
      expect(find.text('Step 2 of 4 · Sheet 2 of 3: Diet'), findsOneWidget);
      final sent = imports.backend.sentTo('POST /api/v1/imports').single;
      expect(sent.options.queryParameters['progress'], isA<String>());

      reply.complete();
      await tester.settle();
      expect(find.byType(ImportScreen), findsOneWidget);
      expect(imports.uploads.single.name, 'Workout.xlsx');
    });

    testWidgets('running daily totals shows a bar and each step in plain '
        'words (NFR-UX-11)', (tester) async {
      await openImports(
        tester,
        chosen: file('Diet.xlsx'),
        upload: FakeImportBackend.dietSheet(),
      );
      await upload(tester);
      await tapOnImport(tester, 'Daily totals, notes kept');

      final reply = Completer<void>();
      final run = imports.backend.handlers[_run(imports)]!;
      imports.backend.slowHandlers[_run(imports)] = (request) async {
        await reply.future;
        return run(request);
      };
      imports.backend.prefixHandlers['GET /api/v1/progress/'] = (_) =>
          FakeBackend.json(200, {
            'stage': 'BUILDING_DRAFT',
            'step': 3,
            'steps': 5,
            'done': 1200,
            'total': 1640,
            'detail': null,
            'finished': false,
          });

      // tapOnImport settles for 1.2 s after the tap, past the first poll.
      await tapOnImport(tester, 'Run the import');
      expect(find.text('Building the draft'), findsOneWidget);
      expect(find.text('Step 3 of 5 · Day 1,200 of 1,640'), findsOneWidget);

      reply.complete();
      await tester.settle();
      expect(find.byType(TaskProgress), findsNothing);
      expect(
        find.text("The draft is ready. Check each day before it's saved."),
        findsOneWidget,
      );
    });

    testWidgets('earlier imports are listed, and open where they left off', (
      tester,
    ) async {
      await openImports(
        tester,
        prepare: (imports) => imports.add(
          FakeImportBackend.dietSheet()..['fileName'] = 'Diet.xlsx',
        ),
      );

      expect(find.text('EARLIER IMPORTS'), findsOneWidget);
      expect(find.textContaining('Ready to run'), findsOneWidget);

      await tester.tap(find.text('Diet.xlsx'));
      await tester.settle();
      expect(find.byType(ImportScreen), findsOneWidget);
      expect(find.text('Recognised as your old Diet sheet.'), findsOneWidget);
    });
  });
}

String _run(FakeImportBackend imports) =>
    'POST /api/v1/imports/${imports.jobs.keys.single}/run';
