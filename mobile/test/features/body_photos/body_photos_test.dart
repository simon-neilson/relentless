import 'dart:typed_data';

import 'package:flutter_test/flutter_test.dart';
import 'package:image/image.dart' as img;
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/body_photos/body_camera.dart';
import 'package:relentless/features/body_photos/body_camera_screen.dart';
import 'package:relentless/features/body_photos/body_photo_batch_screen.dart';
import 'package:relentless/features/body_photos/body_photo_result_screen.dart';
import 'package:relentless/features/body_photos/body_photos_data.dart';
import 'package:relentless/features/body_photos/body_photos_screen.dart';

import 'package:relentless/routing/app_routes.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_body_photos.dart';
import '../log/log_test_helpers.dart';

void main() {
  /// Opens Body photos from the Log tab's menu, with the body photo fakes.
  Future<FakeBodyPhotos> openBodyPhotos(
    WidgetTester tester, {
    void Function(FakeBodyPhotos photos)? prepare,
    FakeBodyCamera? camera,
    FakeBodyPhotoGallery? gallery,
  }) async {
    late FakeBodyPhotos photos;
    await openLog(
      tester,
      prepare: (log) {
        photos = FakeBodyPhotos(log.backend);
        prepare?.call(photos);
      },
      overrides: [
        bodyCameraProvider.overrideWithValue(() => camera ?? FakeBodyCamera()),
        bodyPhotoGalleryProvider.overrideWithValue(
          gallery ?? FakeBodyPhotoGallery(),
        ),
      ],
    );
    // Body photos are with Trends (app review, recommendation 15).
    await tester.goTo(AppRoutes.trends);
    await tester.settle();
    await tester.tapText('Body photos');
    return photos;
  }

  group('body photos (FR-PHOTO)', () {
    testWidgets('asks for consent where it is used, and shows the photos '
        'once agreed', (tester) async {
      final photos = await openBodyPhotos(tester);

      expect(find.byType(BodyPhotosScreen), findsOneWidget);
      expect(find.text('Before your first body photo'), findsOneWidget);
      expect(find.textContaining('never sent to anyone else'), findsOneWidget);

      await tester.tapText('Agree and continue');
      expect(photos.consented, isTrue);
      expect(
        photos.backend.sentTo('PUT /api/v1/body-photos/consent').single.body,
        {'version': 1},
      );
      expect(find.text('Take front and side'), findsOneWidget);
      expect(find.text('No Front photos yet.'), findsOneWidget);
    });

    testWidgets('takes the front, saves it, then moves on to the side', (
      tester,
    ) async {
      final camera = FakeBodyCamera();
      final photos = await openBodyPhotos(
        tester,
        camera: camera,
        prepare: (photos) => photos.consented = true,
      );

      await tester.tap(find.text('Take front and side'));
      await tester.settle();
      expect(find.byType(BodyCameraScreen), findsOneWidget);
      expect(camera.starts, [false]);

      // The timer starts at 10 s; one tap turns it off.
      expect(find.text('10 s'), findsOneWidget);
      await tester.tap(find.byTooltip('Timer'));
      await tester.pump();
      expect(find.text('No timer'), findsOneWidget);

      await tester.tap(find.bySemanticsLabel('Take photo'));
      await tester.settle();
      expect(photos.processed.single, (pose: 'FRONT', type: 'image/jpeg'));
      expect(find.byType(BodyPhotoResultScreen), findsOneWidget);
      expect(find.text('Front photo'), findsOneWidget);
      expect(find.text('Waist'), findsOneWidget);
      expect(find.text('thighs touching'), findsOneWidget);
      expect(find.text('Sun 29 Nov 2026'), findsOneWidget);

      await tester.tapOnResult('Save');
      expect(photos.saved.single, {
        'token': 'token-1',
        'occurredOn': '2026-11-29',
      });
      expect(find.byType(BodyCameraScreen), findsOneWidget);
      expect(find.text('Now the side'), findsOneWidget);

      await tester.tap(find.bySemanticsLabel('Take photo'));
      await tester.settle();
      expect(photos.processed.last.pose, 'SIDE');
      await tester.tapOnResult('Save');
      // The pair is done: back on Body photos.
      expect(find.byType(BodyCameraScreen), findsNothing);
      expect(find.byType(BodyPhotosScreen), findsOneWidget);
      expect(find.text('Side photo saved.'), findsOneWidget);
      expect(find.text('1 PHOTO'), findsOneWidget);
    });

    testWidgets('counts down with the timer before taking the photo', (
      tester,
    ) async {
      final camera = FakeBodyCamera();
      await openBodyPhotos(
        tester,
        camera: camera,
        prepare: (photos) => photos.consented = true,
      );
      await tester.tap(find.text('Take front and side'));
      await tester.settle();

      await tester.tap(find.bySemanticsLabel('Take photo'));
      await tester.pump();
      expect(find.text('10'), findsOneWidget);
      await tester.pump(const Duration(seconds: 3));
      expect(find.text('7'), findsOneWidget);
      expect(camera.taken, 0);
      await tester.pump(const Duration(seconds: 7));
      await tester.settle();
      expect(camera.taken, 1);
      expect(find.byType(BodyPhotoResultScreen), findsOneWidget);
    });

    testWidgets('a refused photo explains why, and nothing is saved', (
      tester,
    ) async {
      final photos = await openBodyPhotos(
        tester,
        prepare: (photos) => photos
          ..consented = true
          ..refusal = 'This looks like a side photo. Choose Side, or retake.',
      );
      await tester.tap(find.text('Take front and side'));
      await tester.settle();
      await tester.tap(find.byTooltip('Timer'));
      await tester.pump();
      await tester.tap(find.bySemanticsLabel('Take photo'));
      await tester.settle();

      expect(find.text("This photo can't be used"), findsOneWidget);
      expect(find.textContaining('looks like a side photo'), findsOneWidget);
      await tester.tap(find.text('Try again'));
      await tester.settle();
      expect(find.byType(BodyCameraScreen), findsOneWidget);
      expect(photos.saved, isEmpty);
    });

    testWidgets('Claude\'s advice makes Retake the main action, and the '
        'photo can still be saved', (tester) async {
      final photos = await openBodyPhotos(
        tester,
        prepare: (photos) => photos
          ..consented = true
          ..problems = ['Loose clothing hides your waist. Wear fitted.'],
      );
      await tester.tap(find.text('Take front and side'));
      await tester.settle();
      await tester.tap(find.byTooltip('Timer'));
      await tester.pump();
      await tester.tap(find.bySemanticsLabel('Take photo'));
      await tester.settle();

      expect(find.text('HARDER TO COMPARE'), findsOneWidget);
      expect(find.textContaining('Loose clothing'), findsOneWidget);
      expect(find.text('Save'), findsNothing);
      await tester.tapOnResult('Save anyway');
      expect(photos.saved, hasLength(1));
    });

    testWidgets('several gallery photos are added at once, each with the '
        'pose the server found, and saved with no confirmation', (
      tester,
    ) async {
      final gallery = FakeBodyPhotoGallery()
        ..count = 3
        ..takenOn = DateTime(2026, 3, 14);
      final photos = await openBodyPhotos(
        tester,
        gallery: gallery,
        prepare: (photos) {
          photos.consented = true;
          photos.addOutcomes.addAll(['FRONT', 'SIDE', 'NOT_WHOLE_BODY']);
        },
      );

      await tester.tap(find.text('From your gallery'));
      await tester.settle();

      expect(gallery.limits, [20]);
      expect(find.byType(BodyPhotoBatchScreen), findsOneWidget);
      expect(photos.added.map((a) => a.day), [
        '2026-03-14',
        '2026-03-14',
        '2026-03-14',
      ]);
      // A key for each photo, so a retry never saves one twice.
      expect(photos.added.map((a) => a.key).toSet(), hasLength(3));
      expect(photos.processed, isEmpty);
      expect(photos.saved, isEmpty);
      expect(find.text('Front · Sat 14 Mar 2026'), findsOneWidget);
      expect(find.text('Side · Sat 14 Mar 2026'), findsOneWidget);
      expect(find.text('Not added'), findsOneWidget);
      expect(find.text('Part of your body is out of frame.'), findsOneWidget);
      expect(find.text('2 added, 1 not added.'), findsOneWidget);

      // Removed afterwards, and brought back.
      await tester.tap(find.text('Remove').first);
      await tester.settle();
      expect(
        photos.backend.sentTo('DELETE /api/v1/body-photos/photo-1'),
        hasLength(1),
      );
      expect(find.text('Removed'), findsOneWidget);
      expect(find.text('1 added, 1 not added.'), findsOneWidget);
      await tester.tap(find.text('Undo'));
      await tester.settle();
      expect(find.text('Removed'), findsNothing);

      await tester.tap(find.text('Done'));
      await tester.settle();
      expect(find.byType(BodyPhotosScreen), findsOneWidget);
      expect(find.text('1 PHOTO'), findsOneWidget);
    });

    testWidgets('a photo whose pose cannot be told can be added with a '
        'chosen pose', (tester) async {
      final photos = await openBodyPhotos(
        tester,
        gallery: FakeBodyPhotoGallery()..takenOn = DateTime(2026, 3, 14),
        prepare: (photos) {
          photos.consented = true;
          photos.addOutcomes.add('UNCLEAR_POSE');
        },
      );
      await tester.tap(find.text('From your gallery'));
      await tester.settle();
      expect(
        find.text("We couldn't tell which way you're facing."),
        findsOneWidget,
      );

      await tester.tap(find.text('Add with a pose'));
      await tester.settle();
      expect(find.text('Which pose is it?'), findsOneWidget);
      await tester.tap(find.text('Side').last);
      await tester.pump();
      await tester.tap(find.text('Use this photo'));
      await tester.settle();
      expect(photos.processed.single.pose, 'SIDE');
      expect(find.text('Sat 14 Mar 2026'), findsOneWidget);
      await tester.tapOnResult('Save');
      expect(photos.saved.single['occurredOn'], '2026-03-14');
      expect(find.byType(BodyPhotoBatchScreen), findsOneWidget);
      expect(find.text('Added'), findsOneWidget);
      expect(find.text('1 added, 0 not added.'), findsOneWidget);
    });

    testWidgets('a gallery file that is not a photo is turned away', (
      tester,
    ) async {
      final photos = await openBodyPhotos(
        tester,
        gallery: FakeBodyPhotoGallery()..notAnImage = true,
        prepare: (photos) => photos.consented = true,
      );
      await tester.tap(find.text('From your gallery'));
      await tester.settle();
      expect(find.text("That file isn't a photo."), findsOneWidget);
      expect(photos.added, isEmpty);
    });

    testWidgets('the camera explains when it has no permission', (
      tester,
    ) async {
      await openBodyPhotos(
        tester,
        camera: FakeBodyCamera()
          ..unavailable = const BodyCameraUnavailable(permission: true),
        prepare: (photos) => photos.consented = true,
      );
      await tester.tap(find.text('Take front and side'));
      await tester.settle();
      expect(find.textContaining('needs the camera'), findsOneWidget);
    });

    testWidgets('photos of a pose open, compare, and delete with Undo', (
      tester,
    ) async {
      final photos = await openBodyPhotos(
        tester,
        prepare: (photos) => photos
          ..consented = true
          ..photos.addAll([
            photos.photo('p1', 'FRONT', '2026-10-01'),
            photos.photo('p2', 'FRONT', '2026-11-01'),
            photos.photo('p3', 'SIDE', '2026-11-01'),
          ]),
      );
      expect(find.text('2 PHOTOS'), findsOneWidget);
      await tester.tap(find.text('Side'));
      await tester.settle();
      expect(find.text('1 PHOTO'), findsOneWidget);
      await tester.tap(find.text('Front'));
      await tester.settle();

      await tester.tap(find.text('Compare'));
      await tester.pump();
      expect(find.text('Choose two photos to compare.'), findsOneWidget);
      await tester.tap(find.text('Thu 1 Oct 2026'));
      await tester.tap(find.text('Sun 1 Nov 2026'));
      await tester.pump();
      await tester.tapText('Compare');
      expect(
        photos.backend
            .sentTo('GET /api/v1/body-photos/compare')
            .single
            .options
            .queryParameters,
        {'a': 'p1', 'b': 'p2'},
      );
      // Fat and muscle first (FR-PHOTO-12), for the later photo against
      // the earlier one.
      expect(
        photos.backend.sentTo('POST /api/v1/body-photos/analysis').single.body,
        {'photoId': 'p2', 'comparedWith': 'p1'},
      );
      expect(find.text('Fat and muscle'.toUpperCase()), findsOneWidget);
      expect(find.text('Recomposition: less fat, more muscle'), findsOneWidget);
      expect(find.text('Fairly sure, 72 %'), findsOneWidget);
      expect(find.text('28 days apart'), findsOneWidget);
      expect(find.text('21–25 % → 18–22 %'), findsOneWidget);
      expect(find.text('−2.8 kg'), findsOneWidget);
      expect(find.text('+1.4 kg'), findsOneWidget);
      await tester.scrollUntilVisible(find.text('Abs and waist'), 200);
      expect(find.text('The waist and flanks have narrowed.'), findsOneWidget);
      await tester.scrollUntilVisible(find.text('Waist'), 200);
      expect(find.text('Waist'), findsOneWidget);
      expect(find.textContaining('3.1 ± 1.2 %'), findsOneWidget);
      expect(
        find.textContaining('Not in view in this pose: Back'),
        findsOneWidget,
      );
      expect(
        find.textContaining('Less certain because of lighting'),
        findsOneWidget,
      );
      await tester.tap(find.byTooltip('Back'));
      await tester.settle();

      await tester.tap(find.text('Cancel'));
      await tester.pump();
      await tester.tap(find.text('Sun 1 Nov 2026'));
      await tester.settle();
      expect(find.text('Front, Sun 1 Nov 2026'), findsOneWidget);
      await tester.tap(find.byTooltip('More'));
      await tester.settle();
      await tester.tap(find.text('Delete'));
      await tester.settle();
      expect(
        photos.backend.sentTo('DELETE /api/v1/body-photos/p2'),
        hasLength(1),
      );
      expect(find.text('Photo deleted.'), findsOneWidget);
      expect(find.widgetWithText(SnackBarAction, 'Undo'), findsOneWidget);
    });

    testWidgets('a photo on its own gets a body-fat range, and says why '
        'when fat and muscle can\'t be read', (tester) async {
      final photos = await openBodyPhotos(
        tester,
        prepare: (photos) => photos
          ..consented = true
          ..photos.add(photos.photo('p1', 'FRONT', '2026-11-01')),
      );
      await tester.tap(find.text('Sun 1 Nov 2026'));
      await tester.settle();

      expect(
        photos.backend.sentTo('POST /api/v1/body-photos/analysis').single.body,
        {'photoId': 'p1'},
      );
      expect(find.text('This photo'), findsOneWidget);
      expect(find.text('18–22 %'), findsOneWidget);
      // Nothing to compare with: no fat or muscle change, no kilograms.
      expect(find.text('Recomposition: less fat, more muscle'), findsNothing);
      expect(find.textContaining('kg'), findsNothing);

      await tester.tap(find.byTooltip('Back'));
      await tester.settle();
      photos.analysisStatus = 'OFF';
      await tester.tap(find.text('Sun 1 Nov 2026'));
      await tester.settle();
      expect(
        find.text('Fat and muscle analysis is turned off in AI settings.'),
        findsOneWidget,
      );
    });

    test('cleaning a gallery photo reads the day it was taken, then drops '
        'the EXIF', () {
      final photo = img.Image(width: 40, height: 30)
        ..clear(img.ColorRgb8(90, 90, 90));
      photo.exif.exifIfd['DateTimeOriginal'] = img.IfdValueAscii(
        '2026:03:14 07:30:00',
      );
      final cleaned = BodyPhotoCleaner.cleanWithDate(img.encodeJpg(photo));

      expect(cleaned.takenOn, DateTime(2026, 3, 14));
      final back = img.decodeJpg(cleaned.jpeg)!;
      expect(back.exif.isEmpty, isTrue);
      expect((back.width, back.height), (40, 30));
      expect(
        () => BodyPhotoCleaner.clean(Uint8List.fromList([1, 2, 3])),
        throwsFormatException,
      );
    });

    test('a gallery photo without a date inside takes it from its file '
        'name', () {
      final now = DateTime(2026, 12, 1, 21);

      expect(
        dayFromFileName('IMG_20251220_081500.jpg', now: now),
        DateTime(2025, 12, 20),
      );
      expect(
        dayFromFileName('PXL_20251220081500123.jpg', now: now),
        DateTime(2025, 12, 20),
      );
      expect(
        dayFromFileName('Screenshot_2025-12-20-08-15-00.png', now: now),
        DateTime(2025, 12, 20),
      );
      expect(dayFromFileName('photo.jpg', now: now), isNull);
      expect(dayFromFileName('IMG_20250231_0815.jpg', now: now), isNull);
      expect(dayFromFileName('IMG_20270101_0815.jpg', now: now), isNull);
    });

    test('a gallery photo keeps an old date, and a date after today (a '
        'camera clock set wrong) is left for the server to fill', () {
      img.ExifData exif(String value) =>
          img.ExifData()
            ..exifIfd['DateTimeOriginal'] = img.IfdValueAscii(value);
      final now = DateTime(2026, 12, 1, 21);

      expect(
        BodyPhotoCleaner.takenOnOf(exif('2025:12:20 08:00:00'), now: now),
        DateTime(2025, 12, 20),
      );
      expect(
        BodyPhotoCleaner.takenOnOf(exif('2026:12:02 08:00:00'), now: now),
        DateTime(2026, 12, 2),
      );
      expect(
        BodyPhotoCleaner.takenOnOf(exif('2027:03:01 08:00:00'), now: now),
        isNull,
      );
    });
  });
}

extension on WidgetTester {
  /// Scrolls the result screen until [text] shows, then taps it.
  Future<void> tapOnResult(String text) async {
    final target = find.text(text);
    await scrollUntilVisible(
      target,
      200,
      scrollable: find
          .descendant(
            of: find.byType(BodyPhotoResultScreen),
            matching: find.byType(Scrollable),
          )
          .first,
    );
    await pump();
    await tap(target);
    await settle();
  }
}
