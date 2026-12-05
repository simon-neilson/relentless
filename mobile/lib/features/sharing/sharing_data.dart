import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';

// Sharing with a manager, the person's side (SPEC §4.26, FR-SHR-03,
// FR-SHR-04). Nothing here is kept on the phone beyond what's on screen.

/// The person's Sharing, or null while the server doesn't offer sharing:
/// its switch is off, so nothing about sharing shows (FR-SHR-12).
final sharingProvider = FutureProvider.autoDispose<SharingResponse?>((
  ref,
) async {
  try {
    return await ref.watch(apiProvider).sharing.getMeShares();
  } on DioException catch (error) {
    if (error.response?.statusCode == 404) return null;
    rethrow;
  }
});

/// A manager's looks over the last 90 days, newest first (FR-SHR-04).
final sharingLooksProvider = FutureProvider.autoDispose
    .family<List<SharingLook>, String>((ref, id) async {
      final response = await ref
          .watch(apiProvider)
          .sharing
          .getMeSharesByIdViews(id: id);
      return response.looks ?? const [];
    });

/// What a manager sees, in words: each category, then body measurements.
String whatTheySee(AppLocalizations l10n, SharingEntry share) {
  final parts = [
    for (final category in share.categories ?? const <SharingCategory>[])
      category.name ?? '',
    if (share.body == true) l10n.sharingBody,
  ];
  return parts.isEmpty ? l10n.sharingNothing : parts.join(', ');
}

/// Whole days from one moment's day to another's, on the phone's calendar.
int _daysBetween(DateTime from, DateTime to) {
  final a = DateTime(from.year, from.month, from.day);
  final b = DateTime(to.year, to.month, to.day);
  return (b.difference(a).inHours / 24).round();
}

/// "Looked today", "Looked 3 days ago", or "Hasn't looked yet".
String lookedWords(AppLocalizations l10n, DateTime? at, DateTime now) {
  if (at == null) return l10n.sharingNotLookedYet;
  final days = _daysBetween(at.toLocal(), now);
  if (days <= 0) return l10n.sharingLookedToday;
  if (days == 1) return l10n.sharingLookedYesterday;
  return l10n.sharingLookedDaysAgo(days);
}

/// The page a manager looked at, by its name on their screens.
String lookedPage(AppLocalizations l10n, String? page) => switch (page) {
  'overview' => l10n.sharingPageOverview,
  'sessions' => l10n.sharingPageSessions,
  'session' => l10n.sharingPageSession,
  'exercises' => l10n.sharingPageExercises,
  'exercise' => l10n.sharingPageExercise,
  'plan' => l10n.sharingPagePlan,
  'body' => l10n.sharingPageBody,
  _ => page ?? '',
};

/// A code as typed: capitals, without spaces around it.
String tidyCode(String code) => code.trim().toUpperCase();
