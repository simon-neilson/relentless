import 'dart:typed_data';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:share_plus/share_plus.dart';

/// Hands a file to Android's share sheet, where the user saves or sends it.
typedef ShareFile = Future<void> Function({
  required String name,
  required String mimeType,
  required Uint8List bytes,
});

/// Tests override this: there's no share sheet to open in a test.
final shareFileProvider = Provider<ShareFile>((ref) => _shareWithSheet);

Future<void> _shareWithSheet({
  required String name,
  required String mimeType,
  required Uint8List bytes,
}) async {
  // share_plus writes the bytes to the app's private cache to share them.
  await SharePlus.instance.share(
    ShareParams(
      files: [XFile.fromData(bytes, mimeType: mimeType)],
      fileNameOverrides: [name],
    ),
  );
}
