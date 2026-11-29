import 'dart:typed_data';

import 'package:file_selector/file_selector.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

/// A file chosen to import, read into memory. It's never written anywhere on
/// the phone, and the server keeps only its rows (FR-BACK-06).
typedef ImportFile = ({String name, Uint8List bytes});

/// The largest file the import API takes.
const maxImportBytes = 10 * 1024 * 1024;

/// Opens the system file chooser for the files the importer reads: CSV, an
/// XLSX workbook, or text such as diary notes or a chat export. Null when
/// nothing was chosen. Tests replace it.
final chooseImportFileProvider = Provider<Future<ImportFile?> Function()>(
  (ref) => () async {
    final file = await openFile(
      acceptedTypeGroups: const [
        XTypeGroup(
          label: 'Spreadsheets and notes',
          extensions: ['csv', 'xlsx', 'txt', 'text', 'md'],
          mimeTypes: [
            'text/csv',
            'text/comma-separated-values',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'text/plain',
            'text/markdown',
          ],
        ),
      ],
    );
    if (file == null) return null;
    return (name: file.name, bytes: await file.readAsBytes());
  },
);
