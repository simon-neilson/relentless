import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/auth/sign_in_screen.dart';
import 'package:relentless/features/coach/section_editor_screen.dart';
import 'package:relentless/features/coach/section_screen.dart';
import 'package:relentless/features/profile/profile_screen.dart';
import 'package:relentless/ui/error_message.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

const _draftNotice = 'You have an unsaved draft of this section.';

void main() {
  /// Opens a section's reading view from Profile → Your coach.
  Future<FakeBackend> openSection(
    WidgetTester tester,
    String title, {
    FakeBackend? backend,
  }) async {
    final fake = await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Coach & AI'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('About you'));
    await tester.pumpAndSettle();
    await tester.tap(find.text(title));
    await tester.pumpAndSettle();
    expect(find.byType(SectionScreen), findsOneWidget);
    return fake;
  }

  Future<void> openEditor(WidgetTester tester) async {
    // A written section has the pencil; an empty one starts with the
    // interview, with writing it yourself the quieter link.
    final pencil = find.byTooltip('Edit');
    if (pencil.evaluate().isNotEmpty) {
      await tester.tap(pencil);
    } else {
      await tester.tap(find.text('Write it yourself'));
    }
    await tester.pumpAndSettle();
    expect(find.byType(SectionEditorScreen), findsOneWidget);
  }

  /// A backend whose user has written their goals but not made them active.
  FakeBackend withGoalsWritten() {
    final backend = FakeBackend();
    backend.sections[1]['bodyMd'] = 'Reach 92 kg by the end of June.';
    return backend;
  }

  /// The key of the request that changes the section at [index].
  String change(FakeBackend backend, int index) =>
      'PATCH /api/v1/context/sections/${backend.sections[index]['id']}';

  // Made when used: a semantics finder needs the test to be running.
  Finder body() => find.bySemanticsLabel('What your coach should know');
  final save = find.widgetWithText(TextButton, 'Save');

  String bodyText(WidgetTester tester) => tester
      .widget<TextField>(
        find.widgetWithText(TextField, 'What your coach should know'),
      )
      .controller!
      .text;

  group('editing (FR-CTX-03, FR-CTX-04)', () {
    testWidgets('writing a section and saving it makes a new version', (
      tester,
    ) async {
      final backend = await openSection(tester, 'Goals & phases');
      await openEditor(tester);

      // Nothing has changed yet, so there's nothing to save.
      expect(tester.widget<TextButton>(save).onPressed, isNull);

      await tester.enterText(body(), 'Reach 92 kg by the end of June.');
      await tester.pump();
      await tester.tap(save);
      await tester.pumpAndSettle();

      expect(backend.sentTo(change(backend, 1)).single.body, {
        'expectedVersion': 1,
        'title': 'Goals & phases',
        'bodyMd': 'Reach 92 kg by the end of June.',
      });
      expect(find.byType(SectionScreen), findsOneWidget);
      expect(find.text('Reach 92 kg by the end of June.'), findsOneWidget);
      expect(find.text('Saved as version 2'), findsOneWidget);
      expect(find.text(_draftNotice), findsNothing);
    });

    testWidgets('saving a section that holds goals says what changes wait', (
      tester,
    ) async {
      final fake = FakeBackend()
        ..goalChangesFound = 2
        ..targets.add({'id': 't-1', 'status': 'CONFIRMED', 'version': 1});
      fake.targets.first['sectionId'] = fake.sections[1]['id'];
      final backend = await openSection(
        tester,
        'Goals & phases',
        backend: fake,
      );
      await openEditor(tester);
      await tester.enterText(body(), 'Reach 93 kg by the end of June.');
      await tester.pump();
      await tester.tap(save);
      await tester.pumpAndSettle();
      // The snackbar saying it was saved gives way to what was found.
      await tester.pump(const Duration(seconds: 1));
      await tester.pumpAndSettle();

      final section = backend.sections[1]['id'];
      expect(
        backend.sentTo(
          'POST /api/v1/context/sections/$section/targets/after-save',
        ),
        hasLength(1),
      );
      expect(find.text('2 goal changes to confirm on Today'), findsOneWidget);
      expect(find.text('Show'), findsOneWidget);

      // It goes by itself rather than staying over the screen's actions.
      await tester.pump(const Duration(seconds: 5));
      await tester.pumpAndSettle();
      expect(find.text('2 goal changes to confirm on Today'), findsNothing);
    });

    testWidgets('the title can change too, but not to nothing', (tester) async {
      final backend = await openSection(tester, 'Goals & phases');
      await openEditor(tester);

      await tester.enterText(find.bySemanticsLabel('Title'), '   ');
      await tester.pump();
      expect(tester.widget<TextButton>(save).onPressed, isNull);

      await tester.enterText(find.bySemanticsLabel('Title'), 'Goals for 2027');
      await tester.pump();
      await tester.tap(save);
      await tester.pumpAndSettle();

      expect(
        (backend.sentTo(change(backend, 1)).single.body! as Map)['title'],
        'Goals for 2027',
      );
      expect(find.text('Goals for 2027'), findsOneWidget);
    });

    testWidgets('a save the server refuses says why and keeps the text', (
      tester,
    ) async {
      final backend = await openSection(tester, 'Goals & phases');
      // Someone saved this section from another phone in the meantime.
      backend.sections[1]['version'] = 2;
      await openEditor(tester);

      await tester.enterText(body(), 'Written on this phone.');
      await tester.pump();
      await tester.tap(save);
      await tester.pumpAndSettle();

      expect(find.byType(SectionEditorScreen), findsOneWidget);
      expect(find.byType(ErrorMessage), findsOneWidget);
      expect(
        find.text(
          'This section has changed since you opened it. Load it again.',
        ),
        findsOneWidget,
      );
      expect(bodyText(tester), 'Written on this phone.');
    });

    testWidgets('the formatting bar adds a heading and a table', (
      tester,
    ) async {
      await openSection(tester, 'Goals & phases');
      await openEditor(tester);

      await tester.enterText(body(), 'Phases');
      await tester.tap(find.byTooltip('Heading'));
      await tester.tap(find.byTooltip('Table'));
      await tester.pump();

      expect(
        bodyText(tester),
        '## Phases\n\n| Item | Detail |\n|---|---|\n|  |  |\n',
      );
      await tester.pump(const Duration(seconds: 1));
    });
  });

  group('drafts (FR-CTX-10)', () {
    testWidgets('what was typed survives leaving, and can be discarded', (
      tester,
    ) async {
      final backend = await openSection(tester, 'Goals & phases');
      await openEditor(tester);

      await tester.enterText(body(), 'Half a thought');
      // Straight back, before the pause that normally saves the draft.
      await tester.tap(find.byTooltip('Back'));
      await tester.settle();

      expect(find.text(_draftNotice), findsOneWidget);
      expect(backend.sentTo(change(backend, 1)), isEmpty);

      await tester.tap(find.widgetWithText(TextButton, 'Continue'));
      await tester.pumpAndSettle();

      expect(bodyText(tester), 'Half a thought');
      expect(find.text('This is your unsaved draft.'), findsOneWidget);

      await tester.tap(find.widgetWithText(TextButton, 'Discard'));
      await tester.settle();

      expect(bodyText(tester), isEmpty);
      expect(find.text('This is your unsaved draft.'), findsNothing);

      await tester.tap(find.byTooltip('Back'));
      await tester.settle();
      expect(find.text(_draftNotice), findsNothing);
    });

    testWidgets('a draft is kept after a pause in typing', (tester) async {
      await openSection(tester, 'Goals & phases');
      await openEditor(tester);

      await tester.enterText(body(), 'Half a thought');
      await tester.pump(const Duration(milliseconds: 500));
      await tester.settle();

      final stored = await const FlutterSecureStorage().readAll();
      expect(
        stored.entries.where((entry) => entry.key.startsWith('context.draft.')),
        hasLength(1),
      );
    });

    testWidgets('a draft of a section that has since changed says so', (
      tester,
    ) async {
      final backend = await openSection(tester, 'Goals & phases');
      await openEditor(tester);
      await tester.enterText(body(), 'Half a thought');
      await tester.tap(find.byTooltip('Back'));
      await tester.settle();
      // Back to the overview, where the list loads again with a newer version.
      await tester.tap(find.byTooltip('Back'));
      await tester.settle();
      backend.sections[1].addAll({'version': 4, 'bodyMd': 'Saved elsewhere.'});
      await tester.tap(find.byTooltip('Back'));
      await tester.settle();
      await tester.tap(find.text('About you'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Goals & phases'));
      await tester.pumpAndSettle();

      await tester.tap(find.widgetWithText(TextButton, 'Continue'));
      await tester.pumpAndSettle();

      expect(bodyText(tester), 'Half a thought');
      expect(
        find.textContaining('has changed since you started this draft'),
        findsOneWidget,
      );
    });

    testWidgets('signing out forgets drafts', (tester) async {
      await openSection(tester, 'Goals & phases');
      await openEditor(tester);
      await tester.enterText(body(), 'Half a thought');
      await tester.tap(find.byTooltip('Back'));
      await tester.settle();
      // Back through the section, Your coach and Coach & AI to Profile.
      for (var i = 0; i < 3; i++) {
        await tester.tap(find.byTooltip('Back'));
        await tester.settle();
      }
      expect(find.byType(ProfileScreen), findsOneWidget);
      await tester.tapText('Sign out');
      await tester.settle();

      expect(find.byType(SignInScreen), findsOneWidget);
      final stored = await const FlutterSecureStorage().readAll();
      expect(
        stored.keys.where((key) => key.startsWith('context.draft.')),
        isEmpty,
      );
    });
  });

  group('reading view', () {
    testWidgets('shows Markdown as formatted text', (tester) async {
      final backend = FakeBackend();
      backend.sections[1]['bodyMd'] =
          '## Targets\n\n'
          '- Reach **92 kg** by June\n'
          '- Keep my squat\n\n'
          '| Lift | Now |\n|---|---|\n| Squat | 140 kg |';
      await openSection(tester, 'Goals & phases', backend: backend);

      expect(find.text('Targets'), findsOneWidget);
      expect(find.text('Reach 92 kg by June'), findsOneWidget);
      expect(find.text('Keep my squat'), findsOneWidget);
      expect(find.text('Lift'), findsOneWidget);
      expect(find.text('140 kg'), findsOneWidget);
      // None of the Markdown's own marks are left showing.
      expect(find.textContaining('##'), findsNothing);
      expect(find.textContaining('**'), findsNothing);
      expect(find.textContaining('|'), findsNothing);
    });

    testWidgets('a written draft can be made active from the menu', (
      tester,
    ) async {
      final backend = await openSection(
        tester,
        'Goals & phases',
        backend: withGoalsWritten(),
      );
      expect(find.text('NOT IN USE'), findsOneWidget);
      expect(
        find.text('Your coach only uses sections marked In use.'),
        findsOne,
      );

      await tester.tap(find.byTooltip('More'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Start using').last);
      await tester.pumpAndSettle();

      expect(backend.sentTo(change(backend, 1)).single.body, {
        'expectedVersion': 1,
        'status': 'ACTIVE',
      });
      expect(find.text('IN USE'), findsOneWidget);
      expect(
        find.text('Your coach only uses sections marked In use.'),
        findsNothing,
      );
    });

    testWidgets('a written draft can be made active in one tap', (
      tester,
    ) async {
      final backend = await openSection(
        tester,
        'Goals & phases',
        backend: withGoalsWritten(),
      );

      await tester.tap(
        find.descendant(
          of: find.byType(SectionScreen),
          matching: find.widgetWithText(TextButton, 'Start using'),
        ),
      );
      await tester.pumpAndSettle();

      expect(backend.sentTo(change(backend, 1)).single.body, {
        'expectedVersion': 1,
        'status': 'ACTIVE',
      });
      expect(find.text('IN USE'), findsOneWidget);
      expect(
        find.text('Your coach is now using Goals & phases.'),
        findsOneWidget,
      );
    });

    testWidgets('a section can be cleared to build again, with the old text '
        'kept in History', (tester) async {
      final backend = await openSection(
        tester,
        'Goals & phases',
        backend: withGoalsWritten(),
      );
      final id = backend.sections[1]['id'];
      backend.handlers['POST /api/v1/context/sections/$id/clear'] = (_) {
        backend.sections[1].addAll({'bodyMd': '', 'version': 2});
        return FakeBackend.json(200, backend.sections[1]);
      };

      await tester.tap(find.byTooltip('More'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Clear and start again'));
      await tester.pumpAndSettle();
      expect(
        find.textContaining('The current text stays in History'),
        findsOne,
      );
      await tester.tap(find.widgetWithText(TextButton, 'Clear'));
      await tester.pumpAndSettle();

      expect(
        backend.sentTo('POST /api/v1/context/sections/$id/clear'),
        hasLength(1),
      );
      expect(find.text('Cleared. The old text is in History.'), findsOneWidget);
      expect(find.text('NOT STARTED'), findsOneWidget);
      expect(find.text('Let your coach interview you'), findsOneWidget);
    });

    testWidgets('an empty section cannot be made active, and says why', (
      tester,
    ) async {
      await openSection(tester, 'Goals & phases');

      await tester.tap(find.byTooltip('More'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Start using'));
      await tester.pumpAndSettle();

      expect(
        find.text('Write something before making the section active.'),
        findsOneWidget,
      );
      expect(find.text('NOT STARTED'), findsOneWidget);
    });

    testWidgets('says when a section is stored encrypted (SPEC §9.2)', (
      tester,
    ) async {
      await openSection(tester, 'Health & medical');
      expect(find.text('Stored encrypted'), findsOneWidget);

      await tester.tap(find.byTooltip('Back'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Goals & phases'));
      await tester.pumpAndSettle();
      expect(find.text('Stored encrypted'), findsNothing);
    });
  });
}
