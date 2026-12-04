import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_config.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';

// People, the manager's section (SPEC §4.26, FR-SHR-06). Everything here is
// in memory only: nothing of another person's is kept on the phone beyond
// what's on screen (FR-SHR-07), so none of it goes through the view cache.

/// The signed-in manager's profile, or null for anyone who isn't one, and
/// while sharing is switched off.
final managerProvider = FutureProvider<ManagerProfileResponse?>((ref) async {
  try {
    return await ref.watch(apiProvider).people.getMeManager();
  } on DioException catch (error) {
    if (error.response?.statusCode == 404) return null;
    rethrow;
  }
});

/// Whether the account is a manager, so the bar shows People.
final isManagerProvider = Provider<bool>(
  (ref) => ref.watch(managerProvider).value != null,
);

/// Everyone sharing with the manager, their code and who joined with it.
final peopleProvider = FutureProvider.autoDispose<PeopleResponse>(
  (ref) => ref.watch(apiProvider).people.getPeople(),
);

/// The session categories a code can ask for, by starter key.
final askOptionsProvider = FutureProvider.autoDispose<List<PeopleAsk>>((
  ref,
) async {
  final response = await ref.watch(apiProvider).people.getPeopleCodeOptions();
  return response.categories ?? const [];
});

/// How the list is ordered (FR-SHR-06).
enum PeopleSort { recent, longest, name }

/// People in the chosen order: the most recent session first, the longest
/// since a session first, or A to Z. Anyone no longer sharing goes last.
List<PersonSummary> sortPeople(List<PersonSummary> people, PeopleSort sort) {
  String last(PersonSummary p) => p.lastSession?.day ?? '';
  int byName(PersonSummary a, PersonSummary b) =>
      (a.name ?? '').toLowerCase().compareTo((b.name ?? '').toLowerCase());
  int order(PersonSummary a, PersonSummary b) => switch (sort) {
    PeopleSort.name => byName(a, b),
    PeopleSort.longest => _or(last(a).compareTo(last(b)), () => byName(a, b)),
    PeopleSort.recent => _or(last(b).compareTo(last(a)), () => byName(a, b)),
  };
  int ended(PersonSummary p) => p.endedAt == null ? 0 : 1;
  return [...people]
    ..sort((a, b) => _or(ended(a) - ended(b), () => order(a, b)));
}

int _or(int first, int Function() then) => first != 0 ? first : then();

/// The last session in kind words (FR-SHR-06, D56): "Today", "Yesterday",
/// "Last session 9 days ago". Never "missed" or "slipping".
String lastSessionWords(AppLocalizations l10n, String? day, DateTime now) {
  final date = day == null ? null : DateTime.tryParse(day);
  if (date == null) return l10n.peopleNoSessions;
  final today = DateTime(now.year, now.month, now.day);
  final days = (today.difference(date).inHours / 24).round();
  if (days <= 0) return l10n.peopleToday;
  if (days == 1) return l10n.peopleYesterday;
  return l10n.peopleDaysAgo(days);
}

/// "3 of 4" against a shared weekly goal, or "3 this week" without one.
String weekWords(AppLocalizations l10n, int sessions, int? target) =>
    target != null && target > 0
    ? l10n.peopleWeekOf(sessions, target)
    : l10n.peopleWeekCount(sessions);

/// The link a code is shared as: it opens Sharing with the code filled in.
String codeLink(String code, {String origin = ApiConfig.baseUrl}) {
  final base = origin.endsWith('/')
      ? origin.substring(0, origin.length - 1)
      : origin;
  return '$base/share/${Uri.encodeComponent(code)}';
}
