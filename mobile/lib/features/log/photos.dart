import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:image/image.dart' as img;
import 'package:image_picker/image_picker.dart';

/// Photos of a meal or a label for the coach (FR-FOOD-04). Behind an
/// interface so widget tests use a fake.
abstract interface class PhotoPicker {
  /// Takes one photo with the camera, or picks up to [max] from the gallery.
  /// Each comes back ready to send: at most [PhotoCleaner.maxEdge] on its
  /// long edge, a compressed JPEG, with no EXIF or location. Empty when the
  /// person changed their mind.
  Future<List<Uint8List>> pick({required bool camera, int max = 4});
}

final photoPickerProvider = Provider<PhotoPicker>((ref) => DevicePhotoPicker());

/// The phone's camera and gallery, through `image_picker`. Android's own
/// camera app takes the photo, so the app needs no camera permission.
class DevicePhotoPicker implements PhotoPicker {
  final _picker = ImagePicker();

  @override
  Future<List<Uint8List>> pick({required bool camera, int max = 4}) async {
    // The picker shrinks them first, which saves decoding a 12 MP original.
    const edge = PhotoCleaner.maxEdge * 1.0;
    final files = camera
        ? [
            ?await _picker.pickImage(
              source: ImageSource.camera,
              maxWidth: edge,
              maxHeight: edge,
              imageQuality: 90,
              requestFullMetadata: false,
            ),
          ]
        : await _picker.pickMultiImage(
            limit: max,
            maxWidth: edge,
            maxHeight: edge,
            imageQuality: 90,
            requestFullMetadata: false,
          );
    final cleaned = <Uint8List>[];
    for (final file in files.take(max)) {
      // The picker keeps EXIF, location included, so it's taken out here.
      cleaned.add(await compute(PhotoCleaner.clean, await file.readAsBytes()));
    }
    return cleaned;
  }
}

/// Gets a photo ready to leave the phone (§9.2): turned the right way up,
/// shrunk to [maxEdge] on its long edge, re-encoded as a JPEG with nothing
/// but the pixels. The server re-encodes it too.
abstract final class PhotoCleaner {
  static const maxEdge = 1568;
  static const quality = 82;

  /// Throws [FormatException] if [bytes] isn't an image.
  static Uint8List clean(Uint8List bytes) {
    final decoded = img.decodeImage(bytes);
    if (decoded == null) throw const FormatException('Not an image.');
    // Apply the EXIF orientation to the pixels, then drop the EXIF.
    var image = img.bakeOrientation(decoded);
    final long = image.width > image.height ? image.width : image.height;
    if (long > maxEdge) {
      image = image.width >= image.height
          ? img.copyResize(image, width: maxEdge)
          : img.copyResize(image, height: maxEdge);
    }
    image.exif = img.ExifData();
    image.iccProfile = null;
    return img.encodeJpg(image, quality: quality);
  }
}
