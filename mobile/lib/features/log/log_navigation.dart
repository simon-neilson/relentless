import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../routing/app_routes.dart';
import 'conversation.dart';
import 'log_date.dart';
import 'log_features.dart';

/// Opens the screen the coach asked for (FR-NLI-02), if the app has it.
/// Tabs are switched to; other screens open over the Log tab. Screens that
/// aren't built yet are ignored.
void openCoachScreen(BuildContext context, CoachNavigation navigation) {
  final tab = switch (navigation.screen) {
    'today' => AppRoutes.today,
    'train' => AppRoutes.train,
    'trends' || 'chart' => AppRoutes.trends,
    'coach' => AppRoutes.coach,
    _ => null,
  };
  if (tab != null) {
    context.go(tab);
    return;
  }
  final route = coachScreenRoute(navigation);
  if (route != null) context.push(route);
}

/// The route a `navigate` to a screen other than a tab opens, or null if the
/// app doesn't have it.
@visibleForTesting
String? coachScreenRoute(CoachNavigation navigation) {
  final date = navigation.params['date'] ?? isoDate(DateTime.now());
  return switch (navigation.screen) {
    'settings' => AppRoutes.settings,
    'your_coach' => AppRoutes.yourCoach,
    'day' when LogFeatures.dayView => AppRoutes.logDay(date),
    'history' when LogFeatures.dayView => AppRoutes.logDayHistory(date),
    'drafts' when LogFeatures.drafts => switch (navigation.params['id']) {
      final id? => AppRoutes.logDraft(id),
      null => AppRoutes.logDrafts,
    },
    'library' when LogFeatures.library => AppRoutes.logLibrary,
    'measurement_types' when LogFeatures.library =>
      AppRoutes.logMeasurementTypes,
    'usage' => AppRoutes.usage,
    'exercise_history' => switch (navigation.params['exercise']) {
      final exercise? when exercise.isNotEmpty =>
        AppRoutes.trainExerciseHistory(exercise),
      _ => AppRoutes.trainLibrary,
    },
    _ => null,
  };
}
