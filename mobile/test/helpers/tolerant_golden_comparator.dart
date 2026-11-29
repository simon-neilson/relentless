import 'package:flutter/foundation.dart';
import 'package:flutter_test/flutter_test.dart';

/// Compares goldens like [LocalFileComparator], but lets a small share of
/// pixels differ.
///
/// Goldens are made on a Mac and checked on Linux in CI. The two platforms
/// anti-alias text slightly differently, which would otherwise fail every
/// golden that has text in it. Layout, colour and spacing changes still fail.
class TolerantGoldenComparator extends LocalFileComparator {
  TolerantGoldenComparator(super.testFile, {this.tolerance = 0.01});

  /// The share of pixels allowed to differ, from 0 to 1.
  final double tolerance;

  @override
  Future<bool> compare(Uint8List imageBytes, Uri golden) async {
    final result = await GoldenFileComparator.compareLists(
      imageBytes,
      await getGoldenBytes(golden),
    );
    try {
      if (result.passed || result.diffPercent <= tolerance) {
        if (!result.passed) {
          debugPrint(
            'Golden $golden differs by '
            '${(result.diffPercent * 100).toStringAsFixed(3)}%, within tolerance.',
          );
        }
        return true;
      }
      throw FlutterError(await generateFailureOutput(result, golden, basedir));
    } finally {
      result.dispose();
    }
  }
}
