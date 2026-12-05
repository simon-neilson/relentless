import 'dart:convert';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import '../../core/secure_storage.dart';

/// What someone has typed into a section but not saved (FR-CTX-10: "drafts
/// that survive leaving the screen").
class SectionDraft {
  const SectionDraft({
    required this.title,
    required this.body,
    required this.baseVersion,
  });

  factory SectionDraft.fromJson(Map<String, dynamic> json) => SectionDraft(
    title: json['title'] as String,
    body: json['body'] as String,
    baseVersion: json['baseVersion'] as int,
  );

  final String title;
  final String body;

  /// The version of the section the draft was started from.
  final int baseVersion;

  Map<String, dynamic> toJson() => {
    'title': title,
    'body': body,
    'baseVersion': baseVersion,
  };
}

/// Keeps drafts on the phone, in the platform's secure storage: a draft can
/// hold health information, so it gets the same protection as the tokens
/// (SPEC §8.2, §9.3). Signing out clears them.
class SectionDraftStore {
  SectionDraftStore(this._storage);

  final FlutterSecureStorage _storage;

  static const _prefix = 'context.draft.';

  Future<SectionDraft?> read(String sectionId) async {
    final stored = await _storage.read(key: '$_prefix$sectionId');
    if (stored == null) return null;
    return SectionDraft.fromJson(jsonDecode(stored) as Map<String, dynamic>);
  }

  Future<void> write(String sectionId, SectionDraft draft) =>
      _storage.write(key: '$_prefix$sectionId', value: jsonEncode(draft));

  Future<void> clear(String sectionId) =>
      _storage.delete(key: '$_prefix$sectionId');

  /// Forgets every draft, leaving the rest of secure storage alone.
  Future<void> clearAll() async {
    final everything = await _storage.readAll();
    // A list first: deleting can change the map that's being read.
    final drafts = [
      for (final key in everything.keys)
        if (key.startsWith(_prefix)) key,
    ];
    for (final key in drafts) {
      await _storage.delete(key: key);
    }
  }
}

final sectionDraftStoreProvider = Provider<SectionDraftStore>(
  (ref) => SectionDraftStore(secureStorage),
);

/// The unsaved draft of one section, if there is one.
final sectionDraftProvider = FutureProvider.autoDispose
    .family<SectionDraft?, String>(
      (ref, sectionId) => ref.watch(sectionDraftStoreProvider).read(sectionId),
    );
