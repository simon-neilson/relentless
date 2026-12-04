import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/core/view_cache.dart';

void main() {
  late Directory base;
  final now = DateTime(2026, 12, 4, 9);

  setUp(() => base = Directory.systemTemp.createTempSync('view_cache_test'));
  tearDown(() => base.deleteSync(recursive: true));

  File put(String name, {required int daysOld, int bytes = 10}) {
    final dir = Directory('${base.path}/view-cache')..createSync();
    return File('${dir.path}/$name.json')
      ..writeAsStringSync('x' * bytes)
      ..setLastModifiedSync(now.subtract(Duration(days: daysOld)));
  }

  FileViewCache cache({int maxBytes = 1000}) =>
      FileViewCache(base: () async => base, now: () => now, maxBytes: maxBytes);

  test('copies not written for 14 days go on first use', () async {
    final stale = put('today.entries.2026-11-01', daysOld: 30);
    final fresh = put('today.entries.2026-12-03', daysOld: 1);

    expect(await cache().read('anything'), isNull);

    expect(stale.existsSync(), isFalse);
    expect(fresh.existsSync(), isTrue);
  });

  test('the oldest go while the folder is over its cap', () async {
    final oldest = put('a', daysOld: 5, bytes: 400);
    final middle = put('b', daysOld: 3, bytes: 400);
    final newest = put('c', daysOld: 1, bytes: 400);

    await cache().read('c');

    expect(oldest.existsSync(), isFalse);
    expect(middle.existsSync(), isTrue);
    expect(newest.existsSync(), isTrue);
  });

  test('reads and writes still work after pruning', () async {
    put('old', daysOld: 20);
    final c = cache();
    await c.write('today.layout', '{"cards":[]}');

    expect(await cache().read('today.layout'), '{"cards":[]}');
  });
}
