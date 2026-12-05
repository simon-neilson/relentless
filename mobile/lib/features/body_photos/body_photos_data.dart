import 'package:dio/dio.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:image/image.dart' as img;
import 'package:image_picker/image_picker.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';

/// The poses a body photo can be (FR-PHOTO-02). Front and side are the pair a
/// session takes; back is optional.
enum BodyPose {
  front('FRONT'),
  side('SIDE'),
  back('BACK');

  const BodyPose(this.value);

  /// As the API writes it.
  final String value;

  /// Front and back face the camera: they give widths, side gives depths.
  bool get facing => this != side;

  static BodyPose of(String? value) =>
      values.firstWhere((p) => p.value == value, orElse: () => front);
}

/// Whether you've agreed to body photos (FR-PHOTO-01). Separate from the
/// first-run consents, and asked for where it's used.
final bodyPhotoConsentProvider =
    FutureProvider.autoDispose<BodyPhotoConsentView>(
      (ref) => ref.watch(apiProvider).bodyPhotos.getBodyPhotosConsent(),
      retry: (_, _) => null,
    );

/// Every body photo, oldest first, from the earliest date the server takes.
final bodyPhotosProvider = FutureProvider.autoDispose<List<BodyPhotoView>>((
  ref,
) async {
  final response = await ref
      .watch(apiProvider)
      .bodyPhotos
      .getBodyPhotos(from: '1900-01-01', to: '2100-12-31');
  return response.photos ?? const <BodyPhotoView>[];
}, retry: (_, _) => null);

/// The body photos of one day, for the day view.
final bodyPhotosOnDayProvider = FutureProvider.autoDispose
    .family<List<BodyPhotoView>, String>((ref, day) async {
      final response = await ref
          .watch(apiProvider)
          .bodyPhotos
          .getBodyPhotos(from: day, to: day);
      return response.photos ?? const <BodyPhotoView>[];
    }, retry: (_, _) => null);

/// One photo with its figures, changes and circumferences.
final bodyPhotoProvider = FutureProvider.autoDispose
    .family<BodyPhotoView, String>(
      (ref, id) => ref.watch(apiProvider).bodyPhotos.getBodyPhotosById(id: id),
      retry: (_, _) => null,
    );

/// A photo's processed image, a PNG. Kept while something shows it, never
/// written to the phone's storage (FR-PHOTO-09).
final bodyPhotoImageProvider = FutureProvider.autoDispose
    .family<Uint8List, String>((ref, id) async {
      final bytes = await ref
          .watch(apiProvider)
          .bodyPhotos
          .getBodyPhotosByIdImage(id: id);
      return Uint8List.fromList(bytes);
    }, retry: (_, _) => null);

/// Sends a photo to be processed (FR-PHOTO-03). Throws as the API does: a 422
/// explains why the photo can't be used.
Future<BodyPhotoPreview> processBodyPhoto(
  RelentlessApi api,
  Uint8List jpeg,
  BodyPose pose,
) {
  return api.bodyPhotos.postBodyPhotosProcess(
    body: FormData.fromMap({
      'photo': MultipartFile.fromBytes(
        jpeg,
        filename: 'photo.jpg',
        contentType: DioMediaType('image', 'jpeg'),
      ),
      'pose': pose.value,
    }),
  );
}

/// Adds a gallery photo in one step (FR-PHOTO-11): the server finds its
/// pose, processes it and saves it. Throws as the API does: a 422 explains
/// why the photo can't be used, with UNCLEAR_POSE when the pose can't be told.
Future<BodyPhotoAdded> addBodyPhoto(
  RelentlessApi api,
  GalleryPhoto photo, {
  required String idempotencyKey,
}) {
  return api.bodyPhotos.postBodyPhotosAdd(
    idempotencyKey: idempotencyKey,
    body: FormData.fromMap({
      'photo': MultipartFile.fromBytes(
        photo.jpeg,
        filename: 'photo.jpg',
        contentType: DioMediaType('image', 'jpeg'),
      ),
      if (photo.takenOn case final day?) 'occurredOn': apiDay(day),
    }),
  );
}

/// A photo from the gallery, ready to send, and the day it was taken when
/// the photo says.
typedef GalleryPhoto = ({Uint8List jpeg, DateTime? takenOn});

/// One chosen photo, read and cleaned only when it's its turn, so a long
/// list doesn't sit in memory. Throws [FormatException] if it isn't an image.
typedef GalleryPick = Future<GalleryPhoto> Function();

/// The gallery, behind an interface so widget tests use a fake.
abstract interface class BodyPhotoGallery {
  /// Up to [limit] photos, in the order chosen; empty when the person
  /// changed their mind.
  Future<List<GalleryPick>> pickMany({required int limit});
}

/// The most photos added in one go (FR-PHOTO-11).
const bodyPhotoBatchLimit = 20;

final bodyPhotoGalleryProvider = Provider<BodyPhotoGallery>(
  (ref) => DeviceBodyPhotoGallery(),
);

class DeviceBodyPhotoGallery implements BodyPhotoGallery {
  final _picker = ImagePicker();

  @override
  Future<List<GalleryPick>> pickMany({required int limit}) async {
    // Full metadata, so the date it was taken can be read; it's all removed
    // before the photo leaves the phone.
    // On iPhone a quality makes the picker hand HEIC photos back as JPEG,
    // keeping their metadata (FR-IOS-06); Android's come back untouched.
    final files = await _picker.pickMultiImage(
      limit: limit,
      imageQuality: defaultTargetPlatform == TargetPlatform.iOS ? 100 : null,
    );
    return [
      for (final file in files.take(limit))
        () async {
          final photo = await compute(
            BodyPhotoCleaner.cleanWithDate,
            await file.readAsBytes(),
          );
          // No date inside the photo: the file's name often has one.
          return photo.takenOn != null
              ? photo
              : (jpeg: photo.jpeg, takenOn: dayFromFileName(file.name));
        },
    ];
  }
}

/// Gets a body photo ready to leave the phone (§9.2): turned the right way
/// up, shrunk to [maxEdge] on its long edge, re-encoded as a JPEG with
/// nothing but the pixels. Larger than food photos, since the server places
/// the body's edges to a fraction of a pixel.
abstract final class BodyPhotoCleaner {
  static const maxEdge = 2400;
  static const quality = 90;

  /// Throws [FormatException] if [bytes] isn't an image.
  static Uint8List clean(Uint8List bytes) => cleanWithDate(bytes).jpeg;

  /// As [clean], with the date the photo says it was taken (EXIF
  /// DateTimeOriginal), read before the EXIF is dropped.
  static GalleryPhoto cleanWithDate(Uint8List bytes) {
    final decoded = img.decodeImage(bytes);
    if (decoded == null) throw const FormatException('Not an image.');
    final takenOn = takenOnOf(decoded.exif);
    var image = img.bakeOrientation(decoded);
    final long = image.width > image.height ? image.width : image.height;
    if (long > maxEdge) {
      image = image.width >= image.height
          ? img.copyResize(image, width: maxEdge)
          : img.copyResize(image, height: maxEdge);
    }
    image.exif = img.ExifData();
    image.iccProfile = null;
    return (jpeg: img.encodeJpg(image, quality: quality), takenOn: takenOn);
  }

  /// "2026:03:14 07:30:00" as a day, or null. A date after today (a camera
  /// with its clock wrong) is ignored too, since the server refuses it.
  @visibleForTesting
  static DateTime? takenOnOf(img.ExifData exif, {DateTime? now}) {
    final day = _takenOn(exif);
    final today = now ?? DateTime.now();
    if (day == null) return null;
    return day.isAfter(DateTime(today.year, today.month, today.day + 1))
        ? null
        : day;
  }

  static DateTime? _takenOn(img.ExifData exif) {
    final value =
        exif.exifIfd['DateTimeOriginal']?.toString() ??
        exif.imageIfd['DateTime']?.toString();
    if (value == null) return null;
    final match = RegExp(r'^(\d{4}):(\d{2}):(\d{2})').firstMatch(value.trim());
    if (match == null) return null;
    final year = int.parse(match.group(1)!);
    final month = int.parse(match.group(2)!);
    final day = int.parse(match.group(3)!);
    if (year < 1990 || month < 1 || month > 12 || day < 1 || day > 31) {
      return null;
    }
    return DateTime(year, month, day);
  }
}

/// The day in a photo's file name, as cameras and phones write it:
/// IMG_20251220_081500.jpg, PXL_20251220_081500123.jpg, Screenshot_2025-12-20,
/// signal-2025-12-20-081500. Null when there isn't a real day in it, or it's
/// after tomorrow.
DateTime? dayFromFileName(String name, {DateTime? now}) {
  final match = RegExp(r'(?<!\d)((?:19|20)\d\d)[-_.]?(\d\d)[-_.]?(\d\d)')
      .firstMatch(name);
  if (match == null) return null;
  final year = int.parse(match.group(1)!);
  final month = int.parse(match.group(2)!);
  final day = int.parse(match.group(3)!);
  if (year < 1990 || month < 1 || month > 12 || day < 1 || day > 31) {
    return null;
  }
  final date = DateTime(year, month, day);
  // DateTime rolls 31 February into March: that isn't a real day.
  if (date.month != month) return null;
  final today = now ?? DateTime.now();
  if (date.isAfter(DateTime(today.year, today.month, today.day + 1))) {
    return null;
  }
  return date;
}

/// The API's date, 2026-11-29.
String apiDay(DateTime day) =>
    '${day.year.toString().padLeft(4, '0')}-'
    '${day.month.toString().padLeft(2, '0')}-'
    '${day.day.toString().padLeft(2, '0')}';
