import 'dart:typed_data';

import 'package:flutter_test/flutter_test.dart';
import 'package:image/image.dart' as img;
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/log/draft_screen.dart';
import 'package:relentless/features/log/photos.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_log_backend.dart';
import '../../helpers/fake_photos.dart';
import 'log_test_helpers.dart';

void main() {
  const assistantMessages =
      'POST /api/v1/conversations/${FakeLogBackend.conversationId}/messages';

  List<Json> started(FakeLogBackend log) => [
    for (final request in log.backend.sentTo('POST /api/v1/conversations'))
      request.body! as Json,
  ];

  group('photo logging (FR-FOOD-04)', () {
    testWidgets('photos and a description go to a photo conversation, and '
        'its items save straight away', (tester) async {
      final photos = FakePhotoPicker();
      final log = await openLog(tester, photos: photos);
      log.onPhotos = (_, _) => [
        log.question(
          'single_choice',
          'Was the burger mayo light or regular?',
          options: [('light', 'Light'), ('regular', 'Regular')],
        ),
      ];
      log.onAnswer = (_) => [
        log.logged([
          log.food('Chicken burger', kcal: 650),
          log.food('Chips, half', kcal: 220),
        ], summary: 'Logged a chicken burger and half the chips'),
        FakeLogBackend.text('Logged your lunch, 870 kcal.'),
      ];

      await tester.tap(find.byTooltip('Take a photo'));
      await tester.settle();
      expect(photos.picks.single.camera, isTrue);
      expect(find.bySemanticsLabel('Photo 1'), findsOneWidget);

      await tester.tap(find.byTooltip('Pick photos'));
      await tester.settle();
      expect(photos.picks.last, (camera: false, max: 3));
      await tester.say('ate about half the chips');

      expect(started(log).last, {'task': 'photo', 'fresh': true});
      final upload = log.photoUploads.single;
      expect(upload.photos, 2);
      expect(upload.text, 'ate about half the chips');
      expect(upload.types, everyElement('image/jpeg'));
      expect(log.backend.sentTo(assistantMessages), isEmpty);
      expect(find.text('LOGGING FROM A PHOTO'), findsOneWidget);

      // The question is answered in the photo conversation.
      await tester.tap(find.text('Light'));
      await tester.settle();
      expect(
        log.backend.sentTo(
          'POST /api/v1/conversations/${log.lastSide}/answers',
        ),
        hasLength(1),
      );

      // Saved, with Undo, and no review step (FR-FOOD-04). The photo's
      // message is processed: the question, the answer and the reply fold
      // into it.
      expect(find.byType(DraftScreen), findsNothing);
      expect(find.text('870 kcal'), findsOneWidget);
      expect(find.text('Light'), findsNothing);
      expect(find.text('Logged your lunch, 870 kcal.'), findsNothing);
      expect(find.widgetWithText(SnackBarAction, 'Undo'), findsOneWidget);
      expect(find.text('LOGGING FROM A PHOTO'), findsNothing);

      // Put the toast away, so it doesn't cover the message.
      ScaffoldMessenger.of(tester.element(find.byType(SnackBar)))
          .hideCurrentSnackBar();
      await tester.settle();
      await tester.openProcessed('ate about half the chips');
      expect(find.text('Chicken burger'), findsOneWidget);
      expect(
        find.text('Was the burger mayo light or regular?'),
        findsOneWidget,
      );
      expect(find.text('Light'), findsOneWidget);
      expect(find.text('Logged your lunch, 870 kcal.'), findsOneWidget);

      // Messages go to the assistant again.
      await tester.say('and a coffee');
      expect(log.backend.sentTo(assistantMessages), hasLength(1));
      expect(
        log.backend.requests.where((r) => r.key.contains('/undo')),
        isEmpty,
      );
    });

    testWidgets('a photo turn that fails leaves the photo conversation', (
      tester,
    ) async {
      final log = await openLog(tester);
      log.onPhotos = (_, _) => [
        FakeLogBackend.error('Sorry, something went wrong on my side.'),
      ];

      await tester.tap(find.byTooltip('Take a photo'));
      await tester.settle();
      await tester.say('lunch');

      expect(
        find.text('Sorry, something went wrong on my side.'),
        findsOneWidget,
      );
      expect(find.text('LOGGING FROM A PHOTO'), findsNothing);

      // Messages go to the assistant again.
      await tester.say('a coffee');
      expect(log.backend.sentTo(assistantMessages), hasLength(1));
    });

    testWidgets('a photo can be taken out before sending', (tester) async {
      final log = await openLog(tester);

      await tester.tap(find.byTooltip('Take a photo'));
      await tester.settle();
      await tester.tap(find.byTooltip('Remove photo'));
      await tester.settle();

      expect(find.bySemanticsLabel('Photo 1'), findsNothing);
      expect(log.photoUploads, isEmpty);
    });
  });

  group('back-fill (FR-BACK-03)', () {
    testWidgets('a hand-off carries on in the chat until the draft', (
      tester,
    ) async {
      late String draftId;
      final log = await openLog(
        tester,
        prepare: (log) => draftId = log.addDraft('Away in Orange', {
          '2026-11-21': [('Pub lunch', 900)],
        }),
      );
      log.onMessage = (_, _) => [
        FakeLogBackend.handoff('backfill', 'I was away 21–22 Nov, ate out'),
        FakeLogBackend.text("I'll help fill those days in."),
      ];
      log.onSideMessage = (task, text) => text.startsWith('I was away')
          ? [log.question('number', 'How many drinks a night?', unit: 'drinks')]
          : [FakeLogBackend.text('Noted.')];
      log.onAnswer = (_) => [
        FakeLogBackend.draftProposed(
          draftId,
          summary: 'Away in Orange: 1 item to review',
        ),
      ];

      await tester.say('I was away 21–22 Nov, ate out');

      expect(started(log).last, {'task': 'backfill', 'fresh': true});
      final side = log.lastSide;
      expect(
        (log.backend
                .sentTo('POST /api/v1/conversations/$side/messages')
                .single
                .body!
            as Json)['text'],
        'I was away 21–22 Nov, ate out',
      );
      expect(find.text('Filling in past days…'), findsOneWidget);
      expect(find.text('FILLING IN PAST DAYS'), findsOneWidget);
      expect(find.text('How many drinks a night?'), findsOneWidget);

      await tester.enterText(find.byType(TextField).first, '3');
      await tester.tap(find.widgetWithText(TextButton, 'Send'));
      await tester.settle();

      expect(find.byType(DraftScreen), findsOneWidget);
      expect(find.text('Pub lunch'), findsOneWidget);
      await tester.tap(find.byTooltip('Close'));
      await tester.settle();
      expect(find.text('FILLING IN PAST DAYS'), findsNothing);
      // The message that started it is processed, with the draft's state.
      expect(find.text('Away in Orange: 1 item to review'), findsOneWidget);

      // Review opens it again, and once it's saved the message says so.
      await tester.openProcessed('I was away 21–22 Nov, ate out');
      await tester.tap(find.text('Review'));
      await tester.settle();
      expect(find.byType(DraftScreen), findsOneWidget);
      await tester.tap(find.text('Save day').last);
      await tester.settle();
      await tester.tap(find.byTooltip('Close'));
      await tester.settle();
      expect(find.text('Away in Orange: 1 item to review'), findsNothing);
      expect(find.text('Away in Orange: saved'), findsOneWidget);
      expect(find.widgetWithText(TextButton, 'View'), findsOneWidget);
    });

    testWidgets('Stop goes back to the assistant', (tester) async {
      final log = await openLog(tester);
      log.onMessage = (_, _) => [
        FakeLogBackend.handoff('backfill', 'last weekend'),
      ];
      await tester.say('fill in last weekend');
      expect(find.text('FILLING IN PAST DAYS'), findsOneWidget);

      await tester.tap(find.text('Stop'));
      await tester.settle();
      await tester.say('a banana');

      expect(log.backend.sentTo(assistantMessages), hasLength(2));
    });
  });

  group('unlogged days (FR-BACK-07)', () {
    testWidgets('one day: the card logs to it, ready to say what happened', (
      tester,
    ) async {
      final log = await openLog(
        tester,
        prepare: (log) => log.gaps.addAll(['2026-11-24', '2026-11-20']),
      );

      expect(
        find.text(
          'Nothing logged on Tue 24 Nov. Tell me roughly what happened?',
        ),
        findsOneWidget,
      );
      await tester.tap(find.textContaining('Nothing logged on Tue 24 Nov'));
      await tester.settle();

      expect(
        find.bySemanticsLabel('Logging to Tue 24 Nov. Change the day'),
        findsOneWidget,
      );
      expect(
        tester.widget<TextField>(find.byType(TextField).last).controller!.text,
        'Roughly: ',
      );
      await tester.enterText(
        find.byType(TextField).last,
        'Roughly: a big roast',
      );
      await tester.pump();
      await tester.tap(find.byTooltip('Send').last);
      await tester.settle();
      expect(
        (log.backend.sentTo(assistantMessages).single.body! as Json)['screen'],
        {'screen': 'log', 'date': '2026-11-24'},
      );
    });

    testWidgets('a run of days starts a back-fill', (tester) async {
      final log = await openLog(
        tester,
        prepare: (log) =>
            log.gaps.addAll(['2026-11-27', '2026-11-26', '2026-11-25']),
      );

      expect(
        find.text(
          'Nothing logged from Wed 25 Nov to Fri 27 Nov. Tell me roughly what '
          'happened?',
        ),
        findsOneWidget,
      );
      await tester.tap(find.textContaining('Nothing logged from'));
      await tester.settle();

      expect(started(log).last, {'task': 'backfill', 'fresh': true});
      expect(find.text('FILLING IN PAST DAYS'), findsOneWidget);
      expect(
        tester.widget<TextField>(find.byType(TextField).last).controller!.text,
        'From Wed 25 Nov to Fri 27 Nov, ',
      );
    });

    testWidgets('the card can be put away', (tester) async {
      await openLog(tester, prepare: (log) => log.gaps.add('2026-11-24'));

      await tester.tap(find.byTooltip('Not now'));
      await tester.settle();

      expect(find.textContaining('Nothing logged on'), findsNothing);
    });
  });

  group('cleaning photos before they leave the phone (§9.2)', () {
    test('shrinks to 1,568 px, and drops EXIF and location', () {
      final original = img.Image(width: 3000, height: 2000)
        ..exif.gpsIfd['GPSLatitude'] = img.IfdValueRational(33, 1)
        ..exif.imageIfd['Make'] = img.IfdValueAscii('Phone');
      final bytes = Uint8List.fromList(img.encodeJpg(original));
      expect(img.decodeJpg(bytes)!.exif.isEmpty, isFalse);

      final cleaned = PhotoCleaner.clean(bytes);
      final decoded = img.decodeJpg(cleaned)!;

      expect(decoded.width, 1568);
      expect(decoded.height, 1045);
      expect(decoded.exif.isEmpty, isTrue);
    });

    test('keeps a small photo its size, the right way up', () {
      final original = img.Image(width: 400, height: 300)
        ..exif.imageIfd.orientation = 6;
      final cleaned = PhotoCleaner.clean(
        Uint8List.fromList(img.encodeJpg(original)),
      );
      final decoded = img.decodeJpg(cleaned)!;

      // Orientation 6 is a quarter turn, now in the pixels.
      expect((decoded.width, decoded.height), (300, 400));
      expect(decoded.exif.isEmpty, isTrue);
    });

    test('refuses something that isn\'t an image', () {
      expect(
        () => PhotoCleaner.clean(Uint8List.fromList([1, 2, 3])),
        throwsFormatException,
      );
    });
  });
}
