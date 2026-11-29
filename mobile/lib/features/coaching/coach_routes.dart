import 'package:go_router/go_router.dart';

import '../../routing/app_routes.dart';
import 'ask_screen.dart';
import 'coach_data.dart';
import 'coach_screen.dart';
import 'output_screen.dart';
import 'proposals_screen.dart';

/// The Coach tab and the screens it opens, which keep the bottom bar.
GoRoute coachRoute() => GoRoute(
  path: AppRoutes.coach,
  builder: (_, _) => const CoachScreen(),
  routes: [
    GoRoute(
      path: 'ask',
      builder: (_, state) =>
          AskScreen(question: state.uri.queryParameters['q'] ?? ''),
    ),
    GoRoute(
      path: 'reviews/:id',
      builder: (_, state) => OutputScreen(
        kind: OutputKind.review,
        id: state.pathParameters['id']!,
      ),
    ),
    GoRoute(
      path: 'answers/:id',
      builder: (_, state) => OutputScreen(
        kind: OutputKind.answer,
        id: state.pathParameters['id']!,
      ),
    ),
    GoRoute(path: 'weekly', builder: (_, _) => const WeeklyReviewScreen()),
    GoRoute(path: 'proposals', builder: (_, _) => const ProposalsScreen()),
  ],
);
