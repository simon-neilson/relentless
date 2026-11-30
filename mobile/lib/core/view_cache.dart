import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:path_provider/path_provider.dart';

/// The last copy of what screens showed, kept on the phone, so a screen opens
/// on it at once and refreshes behind it, and stays readable offline
/// (NFR-UX-04, NFR-UX-06). Only API responses go here, never anything typed;
/// it's cleared on signing out.
abstract interface class ViewCache {
  Future<String?> read(String key);
  Future<void> write(String key, String json);
  Future<void> clear();
}

final viewCacheProvider = Provider<ViewCache>((ref) => FileViewCache());

/// Shows the phone's copy for [key] straight away, if there is one, then
/// the server's from [fetch], which it keeps for next time. If the server
/// can't be had, the phone's copy stays up; with no copy, the error shows.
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
  } on Object {
    if (kept == null) rethrow;
    return;
  }
  unawaited(cache.write(key, jsonEncode(encode(fresh))));
  yield fresh;
}

/// One file per key in the app's own folder, with what's been read or
/// written this run held in memory. Failures are ignored: a cache is a
/// nicety.
class FileViewCache implements ViewCache {
  final _memory = <String, String>{};
  Future<Directory>? _folder;

  Future<Directory> _dir() => _folder ??= () async {
    final base = await getApplicationSupportDirectory();
    return Directory('${base.path}/view-cache').create(recursive: true);
  }();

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
  Future<void> clear() async => kept.clear();
}
