import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:path_provider/path_provider.dart';

import '../api/api_problem.dart';

/// The last copy of what screens showed, kept on the phone, so a screen opens
/// on it at once and refreshes behind it, and stays readable offline
/// (NFR-UX-04, NFR-UX-06). Only API responses go here, never anything typed;
/// it's cleared on signing out.
abstract interface class ViewCache {
  Future<String?> read(String key);
  Future<void> write(String key, String json);

  /// Forgets the copy for [key]: what it showed is gone from the server.
  Future<void> remove(String key);
  Future<void> clear();
}

final viewCacheProvider = Provider<ViewCache>((ref) => FileViewCache());

/// Shows the phone's copy for [key] straight away, if there is one, then
/// the server's from [fetch], which it keeps for next time. If the server
/// can't be had, the phone's copy stays up; with no copy, the error shows.
/// If the server says what it showed is gone (D80), the copy is forgotten,
/// so it isn't offered again.
Stream<T> cachedThenFresh<T>(
  Ref ref,
  String key, {
  required Future<T> Function() fetch,
  required Object? Function(T value) encode,
  required T Function(Object? json) decode,
}) async* {
  final cache = ref.read(viewCacheProvider);
  T? kept;
  try {
    final raw = await cache.read(key);
    if (raw != null) kept = decode(jsonDecode(raw));
  } on Object {
    kept = null;
  }
  if (kept != null) yield kept;
  final T fresh;
  try {
    fresh = await fetch();
  } on Object catch (error) {
    if (ApiProblem.from(error).queued == QueuedAnswer.gone) {
      unawaited(cache.remove(key));
    }
    if (kept == null) rethrow;
    return;
  }
  unawaited(cache.write(key, jsonEncode(encode(fresh))));
  yield fresh;
}

/// One file per key in the app's own folder, with what's been read or
/// written this run held in memory. Failures are ignored: a cache is a
/// nicety.
///
/// Many keys carry a date or an id (a day's entries, a goal's page on a
/// day, a coach output), so the folder would grow for as long as someone
/// stays signed in. The first use in a run prunes it: copies not written for
/// [keepFor] go, then the oldest until the folder is under [maxBytes]. A
/// screen in use is written each time it refreshes, so it stays.
class FileViewCache implements ViewCache {
  FileViewCache({
    Future<Directory> Function()? base,
    DateTime Function()? now,
    this.keepFor = const Duration(days: 14),
    this.maxBytes = 10 * 1024 * 1024,
  }) : _base = base ?? getApplicationSupportDirectory,
       _now = now ?? DateTime.now;

  final Future<Directory> Function() _base;
  final DateTime Function() _now;
  final Duration keepFor;
  final int maxBytes;
  final _memory = <String, String>{};
  Future<Directory>? _folder;

  Future<Directory> _dir() => _folder ??= () async {
    final base = await _base();
    final dir = await Directory('${base.path}/view-cache')
        .create(recursive: true);
    await prune(dir);
    return dir;
  }();

  /// Drops stale copies, then the oldest while the folder is over
  /// [maxBytes]. Errors leave what's there.
  @visibleForTesting
  Future<void> prune(Directory dir) async {
    try {
      final cutoff = _now().subtract(keepFor);
      final kept = <(File, DateTime, int)>[];
      for (final entity in dir.listSync()) {
        if (entity is! File) continue;
        final stat = entity.statSync();
        if (stat.modified.isBefore(cutoff)) {
          entity.deleteSync();
        } else {
          kept.add((entity, stat.modified, stat.size));
        }
      }
      var total = kept.fold<int>(0, (sum, f) => sum + f.$3);
      if (total <= maxBytes) return;
      kept.sort((a, b) => a.$2.compareTo(b.$2));
      for (final (file, _, size) in kept) {
        if (total <= maxBytes) break;
        file.deleteSync();
        total -= size;
      }
    } on Object {
      // A cache is a nicety: leave it.
    }
  }

  Future<File> _file(String key) async {
    final name = key.replaceAll(RegExp('[^A-Za-z0-9._-]'), '_');
    return File('${(await _dir()).path}/$name.json');
  }

  @override
  Future<String?> read(String key) async {
    if (_memory[key] case final kept?) return kept;
    try {
      final file = await _file(key);
      if (!file.existsSync()) return null;
      return _memory[key] = await file.readAsString();
    } on Object {
      return null;
    }
  }

  @override
  Future<void> write(String key, String json) async {
    _memory[key] = json;
    try {
      await (await _file(key)).writeAsString(json, flush: true);
    } on Object {
      // Kept in memory for this run only.
    }
  }

  @override
  Future<void> remove(String key) async {
    _memory.remove(key);
    try {
      final file = await _file(key);
      if (file.existsSync()) await file.delete();
    } on Object {
      // Gone already.
    }
  }

  @override
  Future<void> clear() async {
    _memory.clear();
    try {
      final dir = await _dir();
      if (dir.existsSync()) await dir.delete(recursive: true);
      _folder = null;
    } on Object {
      // Nothing to clear.
    }
  }
}

/// Keeps copies in memory only, for tests.
class MemoryViewCache implements ViewCache {
  final kept = <String, String>{};

  @override
  Future<String?> read(String key) async => kept[key];

  @override
  Future<void> write(String key, String json) async => kept[key] = json;

  @override
  Future<void> remove(String key) async => kept.remove(key);

  @override
  Future<void> clear() async => kept.clear();
}
