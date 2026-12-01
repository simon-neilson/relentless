import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter/widgets.dart';
import 'package:image/image.dart' as img;
import 'package:relentless/features/body_photos/body_camera.dart';
import 'package:relentless/features/body_photos/body_photos_data.dart';

import 'fake_backend.dart';

typedef Json = Map<String, Object?>;

/// The body photo endpoints (FR-PHOTO) on top of a [FakeBackend]. Images are
/// tiny synthetic grey squares, never a photo of anyone.
class FakeBodyPhotos {
  FakeBodyPhotos(this.backend) {
    const root = '/api/v1/body-photos';
    backend.handlers.addAll({
      'GET $root/consent': (_) => FakeBackend.json(200, _consent()),
      'PUT $root/consent': (request) {
        consented = true;
        return FakeBackend.json(200, _consent());
      },
      'DELETE $root/consent': (_) {
        consented = false;
        photos.clear();
        return FakeBackend.json(200, _consent());
      },
      'POST $root/process': (request) {
        final form = request.options.data as FormData;
        final pose = form.fields.firstWhere((f) => f.key == 'pose').value;
        final file = form.files.firstWhere((f) => f.key == 'photo').value;
        processed.add((pose: pose, type: '${file.contentType}'));
        if (refusal != null) {
          return FakeBackend.problem(422, refusal!);
        }
        return FakeBackend.json(200, {
          'token': 'token-${processed.length}',
          'pose': pose,
          'image': base64Png,
          'frame': _frame,
          'levels': [
            {'level': 'waist', 'ratio': 0.162, 'plusMinus': 0.004},
            {'level': 'thigh', 'excluded': 'THIGHS_TOUCHING'},
          ],
          'changes': <Object?>[],
          'checked': true,
          'problems': [
            for (final advice in problems) {'code': 'OTHER', 'advice': advice},
          ],
        });
      },
      'POST $root/add': (request) {
        final form = request.options.data as FormData;
        final day = form.fields
            .where((f) => f.key == 'occurredOn')
            .firstOrNull
            ?.value;
        added.add((
          day: day,
          key: request.options.headers['Idempotency-Key'] as String?,
        ));
        final outcome = addOutcomes.isEmpty ? 'FRONT' : addOutcomes.removeAt(0);
        if (!const {'FRONT', 'SIDE', 'BACK'}.contains(outcome)) {
          return FakeBackend.json(422, {
            'detail': outcome == 'UNCLEAR_POSE'
                ? "We couldn't tell which way you're facing."
                : 'Part of your body is out of frame.',
            'reason': outcome,
          });
        }
        photos.add(
          photo('photo-${photos.length + 1}', outcome, day ?? '2026-11-29'),
        );
        return FakeBackend.json(201, {
          'changesetId': 'changeset-add-${photos.length}',
          'photo': photos.last,
          'checked': true,
          'problems': [
            for (final advice in problems) {'code': 'OTHER', 'advice': advice},
          ],
          'undoSeconds': 10,
        });
      },
      'POST $root': (request) {
        final body = request.body! as Json;
        saved.add(body);
        final pose = processed.last.pose;
        photos.add(
          photo(
            'photo-${photos.length + 1}',
            pose,
            body['occurredOn']! as String,
            note: body['note'] as String?,
          ),
        );
        return FakeBackend.json(201, photos.last);
      },
      'GET $root': (request) {
        final query = request.options.queryParameters;
        final from = query['from'] as String;
        final to = query['to'] as String;
        // As the server: any span, as long as it runs forwards.
        if (to.compareTo(from) < 0) {
          return FakeBackend.problem(400, 'The range ends before it starts.');
        }
        return FakeBackend.json(200, {
          'photos': [
            for (final photo in photos)
              if ((photo['occurredOn']! as String).compareTo(from) >= 0 &&
                  (photo['occurredOn']! as String).compareTo(to) <= 0)
                photo,
          ],
        });
      },
      'POST $root/analysis': (request) {
        final body = request.body! as Json;
        final photoId = body['photoId']! as String;
        final comparedWith = body['comparedWith'] as String?;
        analysed.add((photoId: photoId, comparedWith: comparedWith));
        return FakeBackend.json(200, {
          'status': analysisStatus,
          'photoId': photoId,
          'comparedWith': comparedWith,
          'analysis': analysisStatus == 'READY'
              ? analysis(single: comparedWith == null)
              : null,
        });
      },
      'GET $root/compare': (request) {
        final query = request.options.queryParameters;
        final a = photos.firstWhere((p) => p['id'] == query['a']);
        final b = photos.firstWhere((p) => p['id'] == query['b']);
        return FakeBackend.json(200, {
          'earlier': a,
          'later': b,
          'changes': [
            {'level': 'waist', 'percent': -3.1, 'plusMinus': 1.2, 'real': true},
          ],
        });
      },
    });
    backend.prefixHandlers['DELETE $root/'] = (request) {
      final id = request.options.path.substring('$root/'.length);
      final photo = photos.firstWhere((p) => p['id'] == id)..['deleted'] = true;
      return FakeBackend.json(200, {
        'photo': photo,
        'changesetId': 'changeset-1',
        'undoSeconds': 10,
      });
    };
    backend.prefixHandlers['POST $root/'] = (request) {
      final rest = request.options.path.substring('$root/'.length);
      final id = rest.substring(0, rest.indexOf('/'));
      final photo = photos.firstWhere((p) => p['id'] == id)
        ..['deleted'] = false;
      return FakeBackend.json(200, {
        'photo': photo,
        'changesetId': 'changeset-2',
        'undoSeconds': 10,
      });
    };
    backend.prefixHandlers['GET $root/'] = (request) {
      final rest = request.options.path.substring('$root/'.length);
      if (rest.endsWith('/image')) {
        return ResponseBody.fromBytes(
          png,
          200,
          headers: {
            Headers.contentTypeHeader: ['image/png'],
          },
        );
      }
      final found = photos.where((p) => p['id'] == rest).firstOrNull;
      return found == null
          ? FakeBackend.problem(404, 'Not found.')
          : FakeBackend.json(200, found);
    };
  }

  final FakeBackend backend;

  /// Whether the body photo consent is given.
  bool consented = false;

  /// Saved photos, oldest first, as `GET /api/v1/body-photos` returns them.
  final photos = <Json>[];

  /// Each photo sent to be processed: its pose and content type.
  final processed = <({String pose, String type})>[];

  /// Each photo added in one step: its day and idempotency key.
  final added = <({String? day, String? key})>[];

  /// What each next add does: a pose it's found as, or a refusal reason
  /// such as UNCLEAR_POSE. Front when empty.
  final addOutcomes = <String>[];

  /// Each save request's body.
  final saved = <Json>[];

  /// Advice the next processed photo comes back with.
  List<String> problems = const [];

  /// When set, processing refuses the photo with this reason, as a 422.
  String? refusal;

  /// Fat and muscle analyses asked for (FR-PHOTO-12).
  final analysed = <({String photoId, String? comparedWith})>[];

  /// READY, OFF, NO_AI_CONSENT, PAUSED or FAILED.
  String analysisStatus = 'READY';

  /// A made-up fat and muscle analysis: recomposition over four weeks, or
  /// one photo on its own.
  Json analysis({bool single = false}) => {
    'pose': 'FRONT',
    'earlierOn': single ? null : '2026-11-01',
    'laterOn': '2026-11-29',
    'daysApart': single ? null : 28,
    'regions': [
      _region(
        'shoulders',
        'SAME',
        'MORE',
        'CLEAR',
        0.7,
        'The delts look rounder.',
      ),
      _region(
        'chest',
        'LESS',
        'SAME',
        'SOME',
        0.6,
        'The lower chest is flatter.',
      ),
      _region(
        'arms',
        'SAME',
        'MORE',
        'CLEAR',
        0.65,
        'The upper arms are fuller.',
      ),
      {
        'region': 'back',
        'visible': false,
        'fat': 'UNKNOWN',
        'muscle': 'UNKNOWN',
        'definition': 'UNKNOWN',
        'confidence': 0,
        'note': '',
      },
      _region(
        'waist',
        'LESS',
        'SAME',
        'SOME',
        0.85,
        'The waist and flanks have narrowed.',
      ),
      _region(
        'hips',
        'LESS',
        'SAME',
        'SOME',
        0.6,
        'The hips are a little narrower.',
      ),
      _region('legs', 'SAME', 'SAME', 'SOME', 0.45, 'Little change.'),
    ],
    'earlierBodyFat': single
        ? null
        : {'low': 21, 'high': 25, 'confidence': 0.6},
    'laterBodyFat': {'low': 18, 'high': 22, 'confidence': 0.6},
    'verdict': single ? 'NO_CLEAR_CHANGE' : 'RECOMPOSITION',
    'confidence': single ? 0 : 0.72,
    'summary':
        'The waist has narrowed while the shoulders and arms look fuller, '
        'with weight down a little.',
    'composition': single
        ? null
        : {
            'earlierWeightKg': 84.0,
            'laterWeightKg': 82.6,
            'weightChangeKg': -1.4,
            'fatChangeKg': -2.8,
            'leanChangeKg': 1.4,
            'plusMinusKg': 1.7,
          },
    'qualityCap': 0.9,
    'limits': ['LIGHTING'],
    'analysedAt': '2026-11-29T02:00:00Z',
    'reused': false,
  };

  static Json _region(
    String region,
    String fat,
    String muscle,
    String definition,
    double confidence,
    String note,
  ) => {
    'region': region,
    'visible': true,
    'fat': fat,
    'muscle': muscle,
    'definition': definition,
    'confidence': confidence,
    'note': note,
  };

  /// A saved photo of [pose] on [day], 2026-11-29.
  Json photo(String id, String pose, String day, {String? note}) => {
    'id': id,
    'pose': pose,
    'occurredOn': day,
    'time': null,
    'note': note,
    'frame': _frame,
    'levels': [
      {'level': 'waist', 'ratio': 0.162, 'plusMinus': 0.004},
    ],
    'changes': <Object?>[],
    'circumferences': <Object?>[],
    'comparedWith': null,
    'deleted': false,
    'purged': false,
    'createdAt': '2026-11-29T01:00:00Z',
  };

  Json _consent() => {
    'current': consented,
    'currentVersion': 1,
    'grantedVersion': consented ? 1 : null,
  };

  static const _frame = {
    'a': 0.3,
    'b': 0.0,
    'c': 0.0,
    'd': 0.3,
    'e': 0.0,
    'f': 0.0,
    'width': 720,
    'height': 960,
    'sourceWidth': 2400,
    'sourceHeight': 3200,
  };

  /// A 3×4 grey and alpha PNG.
  static final Uint8List png = img.encodePng(
    img.Image(width: 3, height: 4, numChannels: 2)
      ..clear(img.ColorUint8.rgba(128, 128, 128, 255)),
  );

  static final String base64Png = base64Encode(png);
}

/// A camera that opens straight away and takes a tiny stand-in JPEG.
class FakeBodyCamera implements BodyCamera {
  /// When set, opening the camera throws it.
  BodyCameraUnavailable? unavailable;

  final starts = <bool>[];
  int taken = 0;

  @override
  Future<void> start({required bool front}) async {
    starts.add(front);
    if (unavailable case final error?) throw error;
  }

  @override
  double get aspectRatio => 3 / 4;

  @override
  Widget preview() => const ColoredBox(color: Color(0xFF202020));

  @override
  Future<Uint8List> take() async {
    taken++;
    return Uint8List.fromList([0xFF, 0xD8, taken, 0xFF, 0xD9]);
  }

  @override
  Future<void> stop() async {}
}

/// A gallery that returns [count] cleaned stand-in JPEGs, taken on
/// [takenOn]; when [notAnImage] is set, the first one isn't a photo.
class FakeBodyPhotoGallery implements BodyPhotoGallery {
  int count = 1;
  DateTime? takenOn;
  bool notAnImage = false;

  /// The limit each pick asked for.
  final limits = <int>[];

  @override
  Future<List<GalleryPick>> pickMany({required int limit}) async {
    limits.add(limit);
    return [
      for (var i = 0; i < count; i++)
        () async {
          if (notAnImage && i == 0) {
            throw const FormatException('Not an image.');
          }
          return (
            jpeg: Uint8List.fromList([0xFF, 0xD8, i, 0xFF, 0xD9]),
            takenOn: takenOn,
          );
        },
    ];
  }
}
