import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:path_provider/path_provider.dart';

import '../../core/device_store.dart';
import 'favourites.dart';

/// What a queued log is: words for the coach, photos, or a favourite tapped.
enum QueuedKind { message, photos, favourite }

/// Something logged while the phone couldn't reach Relentless, kept on the
/// phone until it can be sent (NFR-UX-06). [id] is made on the phone and goes
/// with it, so sending it twice logs it once.
class QueuedLog {
  const QueuedLog({
    required this.id,
    required this.kind,
    required this.saidAt,
    required this.logDate,
    this.text,
    this.photoCount = 0,
    this.favourite,
    this.screen,
  });

  factory QueuedLog.fromJson(Map<String, Object?> json) => QueuedLog(
    id: json['id']! as String,
    kind: QueuedKind.values.byName(json['kind']! as String),
    saidAt: DateTime.parse(json['saidAt']! as String),
    logDate: json['logDate']! as String,
    text: json['text'] as String?,
    photoCount: json['photoCount'] as int? ?? 0,
    favourite: switch (json['favourite']) {
      {
            'kind': final String kind,
            'id': final String id,
            'name': final String name,
          } &&
          final Map<Object?, Object?> fav =>
        Favourite(
          FavouriteKind.values.byName(kind),
          id,
          name,
          measure: switch (fav['measure']) {
            final String measure => FoodMeasure.values.asNameMap()[measure],
            _ => null,
          },
          amount: fav['amount'] as num?,
          serveSize: fav['serveSize'] as num?,
          serveNote: fav['serveNote'] as String?,
          inServes: fav['inServes'] as bool? ?? false,
          unit: fav['unit'] as String?,
        ),
      _ => null,
    },
    screen: (json['screen'] as Map?)?.cast<String, Object?>(),
  );

  final String id;
  final QueuedKind kind;

  /// When it was written, taken or tapped.
  final DateTime saidAt;

  /// The Log's day when it was written, as yyyy-MM-dd.
  final String logDate;

  /// The words, for a message or with photos.
  final String? text;

  /// How many photos are kept for it in the [QueuedPhotoStore].
  final int photoCount;
  final Favourite? favourite;

  /// What was on screen when it was written (FR-NLI-04).
  final Map<String, Object?>? screen;

  Map<String, Object?> toJson() => {
    'id': id,
    'kind': kind.name,
    'saidAt': saidAt.toUtc().toIso8601String(),
    'logDate': logDate,
    'text': ?text,
    if (photoCount > 0) 'photoCount': photoCount,
    if (favourite case final favourite?)
      'favourite': {
        'kind': favourite.kind.name,
        'id': favourite.id,
        'name': favourite.name,
        'measure': ?favourite.measure?.name,
        'amount': ?favourite.amount,
        'serveSize': ?favourite.serveSize,
        'serveNote': ?favourite.serveNote,
        if (favourite.inServes) 'inServes': true,
        'unit': ?favourite.unit,
      },
    'screen': ?screen,
  };
}

/// The logs waiting to be sent, oldest first, as kept on the phone, and the
/// one on its way. Sending is the Log chat's job ([LogChatController]); this
/// keeps the list, so it's there after the app closes and the sync pill can
/// count it without opening the chat.
class LogQueueState {
  const LogQueueState({this.items = const [], this.sendingId});

  final List<QueuedLog> items;

  /// The one being sent now, if any.
  final String? sendingId;

  bool get isEmpty => items.isEmpty;
}

final logQueueProvider = NotifierProvider<LogQueue, LogQueueState>(
  LogQueue.new,
);

class LogQueue extends Notifier<LogQueueState> {
  @override
  LogQueueState build() {
    final raw = ref.read(deviceStoreProvider).getString(DeviceKeys.logQueue);
    if (raw == null) return const LogQueueState();
    try {
      return LogQueueState(
        items: [
          for (final item in jsonDecode(raw) as List)
            QueuedLog.fromJson((item as Map).cast<String, Object?>()),
        ],
      );
    } on Object {
      return const LogQueueState();
    }
  }

  /// Adds [log] at the end, with its photos kept on the phone. [first] puts
  /// it at the front instead: one that was on its way when it didn't get
  /// through goes before anything said after it.
  Future<void> add(
    QueuedLog log, {
    List<Uint8List> photos = const [],
    bool first = false,
  }) async {
    if (photos.isNotEmpty) {
      await ref.read(queuedPhotoStoreProvider).put(log.id, photos);
    }
    final rest = [
      for (final item in state.items)
        if (item.id != log.id) item,
    ];
    _save(first ? [log, ...rest] : [...rest, log]);
  }

  /// Takes [id] out of the queue: it was sent, or removed. Its photos go too.
  void remove(String id) {
    if (!state.items.any((item) => item.id == id)) return;
    _save([
      for (final item in state.items)
        if (item.id != id) item,
    ], sendingId: state.sendingId == id ? null : state.sendingId);
    unawaited(ref.read(queuedPhotoStoreProvider).delete(id));
  }

  /// Marks [id] as on its way, or nothing as on its way.
  void sending(String? id) =>
      state = LogQueueState(items: state.items, sendingId: id);

  Future<List<Uint8List>> photos(QueuedLog log) =>
      ref.read(queuedPhotoStoreProvider).get(log.id, log.photoCount);

  void _save(List<QueuedLog> items, {String? sendingId}) {
    state = LogQueueState(
      items: items,
      sendingId: sendingId ?? state.sendingId,
    );
    final store = ref.read(deviceStoreProvider);
    unawaited(
      items.isEmpty
          ? store.remove(DeviceKeys.logQueue)
          : store.setString(
              DeviceKeys.logQueue,
              jsonEncode([for (final item in items) item.toJson()]),
            ),
    );
  }
}

/// Where queued photos are kept until they're sent: files in the app's own
/// folder, not the preferences, since they're large.
abstract interface class QueuedPhotoStore {
  Future<void> put(String id, List<Uint8List> photos);
  Future<List<Uint8List>> get(String id, int count);
  Future<void> delete(String id);

  /// Forgets every queued photo: another account signed in.
  Future<void> clear();
}

final queuedPhotoStoreProvider = Provider<QueuedPhotoStore>(
  (ref) => FileQueuedPhotoStore(),
);

class FileQueuedPhotoStore implements QueuedPhotoStore {
  Future<Directory> _folder() async {
    final base = await getApplicationSupportDirectory();
    return Directory('${base.path}/queued-photos').create(recursive: true);
  }

  Future<File> _file(String id, int index) async =>
      File('${(await _folder()).path}/$id-$index.jpg');

  @override
  Future<void> put(String id, List<Uint8List> photos) async {
    for (final (index, photo) in photos.indexed) {
      await (await _file(id, index)).writeAsBytes(photo, flush: true);
    }
  }

  @override
  Future<List<Uint8List>> get(String id, int count) async => [
    for (var index = 0; index < count; index++)
      if (await _file(id, index) case final file when file.existsSync())
        await file.readAsBytes(),
  ];

  @override
  Future<void> delete(String id) async {
    try {
      for (var index = 0; index < 4; index++) {
        final file = await _file(id, index);
        if (file.existsSync()) await file.delete();
      }
    } on Object {
      // Left behind; harmless.
    }
  }

  @override
  Future<void> clear() async {
    try {
      final folder = await _folder();
      if (folder.existsSync()) await folder.delete(recursive: true);
    } on Object {
      // Left behind; never sent, as the queue that named them is gone.
    }
  }
}

/// Keeps queued photos in memory, for tests.
class MemoryQueuedPhotoStore implements QueuedPhotoStore {
  final kept = <String, List<Uint8List>>{};

  @override
  Future<void> put(String id, List<Uint8List> photos) async =>
      kept[id] = photos;

  @override
  Future<List<Uint8List>> get(String id, int count) async =>
      kept[id] ?? const [];

  @override
  Future<void> delete(String id) async => kept.remove(id);

  @override
  Future<void> clear() async => kept.clear();
}
