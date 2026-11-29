import 'dart:typed_data';

import 'package:file_selector/file_selector.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

/// A file chosen to upload, read into memory. It's never written anywhere
/// on the phone, and the server doesn't keep it either (FR-INT-07).
typedef ChosenFile = ({String name, Uint8List bytes});

/// The largest file the API takes.
const maxUploadBytes = 10 * 1024 * 1024;

/// Opens the system file chooser for the types the coach can read. Null
/// when nothing was chosen. Tests replace it.
final chooseUploadFileProvider = Provider<Future<ChosenFile?> Function()>(
  (ref) => () async {
    final file = await openFile(
      acceptedTypeGroups: const [
        XTypeGroup(
          label: 'Documents',
          extensions: ['pdf', 'docx', 'md', 'markdown', 'txt'],
          mimeTypes: [
            'application/pdf',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'text/markdown',
            'text/plain',
          ],
        ),
      ],
    );
    if (file == null) return null;
    return (name: file.name, bytes: await file.readAsBytes());
  },
);

/// The media type the API wants for a file, from its name; null for a type
/// the coach can't read.
String? uploadMediaType(String fileName) {
  final dot = fileName.lastIndexOf('.');
  final extension = dot < 0 ? '' : fileName.substring(dot + 1).toLowerCase();
  return switch (extension) {
    'pdf' => 'application/pdf',
    'docx' =>
      'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
    'md' || 'markdown' => 'text/markdown',
    'txt' => 'text/plain',
    _ => null,
  };
}
