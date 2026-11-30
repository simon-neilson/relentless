import 'package:camera/camera.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'body_photos_data.dart';

/// The in-app camera for body photos (FR-PHOTO-02), behind an interface so
/// widget tests use a fake. The app's own camera, not the phone's camera app,
/// so it can draw the pose outline and the ghost of the last photo.
abstract interface class BodyCamera {
  /// Opens a camera: the back one, or the front one when [front]. Throws
  /// [BodyCameraUnavailable] when there's none or permission was refused.
  Future<void> start({required bool front});

  /// Width over height of what [preview] shows, upright.
  double get aspectRatio;

  /// What the camera sees, upright.
  Widget preview();

  /// Takes a photo, ready to send (see [BodyPhotoCleaner]).
  Future<Uint8List> take();

  Future<void> stop();
}

/// The camera couldn't be opened.
class BodyCameraUnavailable implements Exception {
  const BodyCameraUnavailable({required this.permission});

  /// Permission was refused, rather than there being no camera.
  final bool permission;
}

final bodyCameraProvider = Provider<BodyCamera Function()>(
  (ref) => DeviceBodyCamera.new,
);

class DeviceBodyCamera implements BodyCamera {
  CameraController? _controller;

  @override
  Future<void> start({required bool front}) async {
    await stop();
    final List<CameraDescription> cameras;
    try {
      cameras = await availableCameras();
    } on CameraException {
      throw const BodyCameraUnavailable(permission: false);
    }
    if (cameras.isEmpty) throw const BodyCameraUnavailable(permission: false);
    final wanted = front ? CameraLensDirection.front : CameraLensDirection.back;
    final camera = cameras.firstWhere(
      (c) => c.lensDirection == wanted,
      orElse: () => cameras.first,
    );
    final controller = CameraController(
      camera,
      // The sharpest still the phone gives; it's shrunk to 2400 px after.
      ResolutionPreset.max,
      enableAudio: false,
      imageFormatGroup: ImageFormatGroup.jpeg,
    );
    try {
      await controller.initialize();
    } on CameraException catch (error) {
      await controller.dispose();
      throw BodyCameraUnavailable(
        permission: error.code.toLowerCase().contains('access'),
      );
    }
    _controller = controller;
  }

  @override
  double get aspectRatio {
    final controller = _controller;
    if (controller == null || !controller.value.isInitialized) return 3 / 4;
    // The plugin gives the sensor's landscape ratio; the phone is upright.
    final ratio = controller.value.aspectRatio;
    return ratio > 1 ? 1 / ratio : ratio;
  }

  @override
  Widget preview() {
    final controller = _controller;
    if (controller == null) return const SizedBox.shrink();
    return CameraPreview(controller);
  }

  @override
  Future<Uint8List> take() async {
    final controller = _controller;
    if (controller == null) {
      throw const BodyCameraUnavailable(permission: false);
    }
    final file = await controller.takePicture();
    return compute(BodyPhotoCleaner.clean, await file.readAsBytes());
  }

  @override
  Future<void> stop() async {
    final controller = _controller;
    _controller = null;
    await controller?.dispose();
  }
}
