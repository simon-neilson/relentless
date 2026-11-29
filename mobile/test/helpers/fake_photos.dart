import 'dart:typed_data';

import 'package:relentless/features/log/photos.dart';

/// Stands in for the camera and gallery: each pick returns [next], a tiny
/// stand-in for a cleaned JPEG each.
class FakePhotoPicker implements PhotoPicker {
  /// How many photos the next pick returns; 0 acts as if they cancelled.
  int next = 1;

  final picks = <({bool camera, int max})>[];

  @override
  Future<List<Uint8List>> pick({required bool camera, int max = 4}) async {
    picks.add((camera: camera, max: max));
    return [
      for (var i = 0; i < next && i < max; i++)
        Uint8List.fromList([0xFF, 0xD8, i, 0xFF, 0xD9]),
    ];
  }
}
