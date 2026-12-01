import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/view_cache.dart';

/// Today's briefing and whether the coach can run (FR-COACH-01). The screens
/// have a Try again button, so Riverpod doesn't retry by itself.
///
/// Each of these opens on the copy kept on the phone, then refreshes
/// (NFR-UX-04).
final todayBriefingProvider = StreamProvider.autoDispose<TodayBriefing>((ref) {
  final coach = ref.watch(apiProvider).coach;
  return cachedThenFresh(
    ref,
    'coach.today',
    fetch: coach.getBriefingsToday,
    encode: (value) => value.toJson(),
    decode: (json) => TodayBriefing.fromJson(_map(json)),
  );
}, retry: (_, _) => null);

Map<String, Object?> _map(Object? json) => (json! as Map).cast();

List<CoachOutputSummary> _summaries(Object? json) => [
  for (final item in json! as List) CoachOutputSummary.fromJson(_map(item)),
];

Object? _summariesJson(List<CoachOutputSummary> value) => [
  for (final item in value) item.toJson(),
];

/// The latest weekly reviews, newest first (FR-COACH-04).
final weeklyReviewsProvider =
    StreamProvider.autoDispose<List<CoachOutputSummary>>((ref) {
      final coach = ref.watch(apiProvider).coach;
      return cachedThenFresh(
        ref,
        'coach.reviews',
        fetch: () async =>
            (await coach.getReviews(task: 'weekly_review', limit: 5)).outputs ??
            const [],
        encode: _summariesJson,
        decode: _summaries,
      );
    }, retry: (_, _) => null);

/// The coach's review of one gym session, or null if it hasn't written one
/// (FR-COACH-03). Looked up for a session opened from Sessions, so an old
/// session's review shows without asking the coach again.
final sessionReviewProvider = FutureProvider.autoDispose
    .family<CoachOutput?, String>((ref, sessionId) async {
      final coach = ref.watch(apiProvider).coach;
      final found =
          (await coach.getReviews(
            task: 'session_review',
            sessionId: sessionId,
            limit: 1,
          )).outputs ??
          const [];
      final id = found.firstOrNull?.id;
      return id == null ? null : coach.getReviewsById(id: id);
    }, retry: (_, _) => null);

/// The latest questions and answers, newest first (FR-COACH-05).
final recentQuestionsProvider =
    StreamProvider.autoDispose<List<CoachOutputSummary>>((ref) {
      final coach = ref.watch(apiProvider).coach;
      return cachedThenFresh(
        ref,
        'coach.questions',
        fetch: () async =>
            (await coach.getCoachQuestions(limit: 5)).outputs ?? const [],
        encode: _summariesJson,
        decode: _summaries,
      );
    }, retry: (_, _) => null);

/// Which kind of output an id belongs to, for fetching it.
enum OutputKind { briefing, review, answer }

/// One stored output, by kind and id.
final coachOutputProvider = StreamProvider.autoDispose
    .family<CoachOutput, (OutputKind, String)>((ref, key) {
      final coach = ref.watch(apiProvider).coach;
      final (kind, id) = key;
      return cachedThenFresh(
        ref,
        'coach.output.${kind.name}.$id',
        fetch: () => switch (kind) {
          OutputKind.briefing => coach.getBriefingsById(id: id),
          OutputKind.review => coach.getReviewsById(id: id),
          OutputKind.answer => coach.getCoachQuestionsById(id: id),
        },
        encode: (value) => value.toJson(),
        decode: (json) => CoachOutput.fromJson(_map(json)),
      );
    }, retry: (_, _) => null);

/// The briefing in today's answer, as an ordinary output.
CoachOutput? briefingOf(TodayBriefing today) => today.briefing == null
    ? null
    : CoachOutput.fromJson(today.briefing!.toJson());
