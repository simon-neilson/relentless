import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';

/// Today's briefing and whether the coach can run (FR-COACH-01). The screens
/// have a Try again button, so Riverpod doesn't retry by itself.
final todayBriefingProvider = FutureProvider.autoDispose<TodayBriefing>(
  (ref) => ref.watch(apiProvider).coach.getBriefingsToday(),
  retry: (_, _) => null,
);

/// The latest weekly reviews, newest first (FR-COACH-04).
final weeklyReviewsProvider =
    FutureProvider.autoDispose<List<CoachOutputSummary>>((ref) async {
      final response = await ref
          .watch(apiProvider)
          .coach
          .getReviews(task: 'weekly_review', limit: 5);
      return response.outputs ?? const [];
    }, retry: (_, _) => null);

/// The latest questions and answers, newest first (FR-COACH-05).
final recentQuestionsProvider =
    FutureProvider.autoDispose<List<CoachOutputSummary>>((ref) async {
      final response = await ref
          .watch(apiProvider)
          .coach
          .getCoachQuestions(limit: 5);
      return response.outputs ?? const [];
    }, retry: (_, _) => null);

/// Which kind of output an id belongs to, for fetching it.
enum OutputKind { briefing, review, answer }

/// One stored output, by kind and id.
final coachOutputProvider = FutureProvider.autoDispose
    .family<CoachOutput, (OutputKind, String)>((ref, key) {
      final coach = ref.watch(apiProvider).coach;
      final (kind, id) = key;
      return switch (kind) {
        OutputKind.briefing => coach.getBriefingsById(id: id),
        OutputKind.review => coach.getReviewsById(id: id),
        OutputKind.answer => coach.getCoachQuestionsById(id: id),
      };
    }, retry: (_, _) => null);

/// The briefing in today's answer, as an ordinary output.
CoachOutput? briefingOf(TodayBriefing today) => today.briefing == null
    ? null
    : CoachOutput.fromJson(today.briefing!.toJson());
