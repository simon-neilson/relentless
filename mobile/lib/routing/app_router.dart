import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../api/generated/relentless_api.dart';
import '../features/auth/demo_account.dart';
import '../features/goals/goal_screen.dart';
import '../features/body_photos/body_camera_screen.dart';
import '../features/body_photos/body_photo_compare_screen.dart';
import '../features/body_photos/body_photo_screen.dart';
import '../features/body_photos/body_photos_screen.dart';
import '../features/auth/google_link.dart';
import '../features/auth/link_google_screen.dart';
import '../features/auth/register_screen.dart';
import '../features/auth/session.dart';
import '../features/auth/sign_in_screen.dart';
import '../features/calculations/calculations_screen.dart';
import '../features/key/your_key_screen.dart';
import '../features/coach/section_editor_screen.dart';
import '../features/coach/interview_screen.dart';
import '../features/coach/section_history_screen.dart';
import '../features/coach/section_screen.dart';
import '../features/coach/upload_screen.dart';
import '../features/coach/your_coach_screen.dart';
import '../features/coaching/coach_routes.dart';
import '../features/coaching/usage_screen.dart';
import '../features/consent/consent_screen.dart';
import '../features/consent/consents_complete.dart';
import '../features/health_connect/probe_screen.dart';
import '../features/health_connect/sync/health_connect_screen.dart';
import '../features/log/day_history_screen.dart';
import '../features/log/day_screen.dart';
import '../features/log/draft_screen.dart';
import '../features/log/drafts_screen.dart';
import '../features/log/import_screen.dart';
import '../features/log/imports_screen.dart';
import '../features/log/library_screen.dart';
import '../features/log/log_screen.dart';
import '../features/log/measurement_types_screen.dart';
import '../features/log/universal_input.dart';
import '../features/privacy/data_privacy_screen.dart';
import '../features/profile/profile_details_screen.dart';
import '../features/profile/profile_screen.dart';
import '../features/profile/profile_setup.dart';
import '../features/settings/connection_health/connection_health_screen.dart';
import '../features/money/money_screen.dart';
import '../features/settings/own_ai/own_ai_screen.dart';
import '../features/settings/sign_in_methods_screen.dart';
import '../features/settings/signed_in_devices_screen.dart';
import '../features/settings/calendar/calendar_feeds.dart';
import '../features/settings/sources/app_usage_screens.dart';
import '../features/settings/sources/connected_sources.dart';
import '../features/settings/menu_settings_screen.dart';
import '../features/settings/watch_settings_screen.dart';
import '../features/settings/structure/category_screen.dart';
import '../features/settings/structure/every_setting_screen.dart';
import '../features/settings/structure/settings_search_screen.dart';
import '../features/sharing/add_code_screen.dart';
import '../features/sharing/manager_only.dart';
import '../features/sharing/people_screen.dart';
import '../features/sharing/person_screen.dart';
import '../features/sharing/sharing_screen.dart';
import '../features/shell/app_shell.dart';
import '../features/setup/setup_coach_screen.dart';
import '../features/setup/setup_kinds_screen.dart';
import '../features/setup/setup_step.dart';
import '../features/shell/app_tab.dart';
import '../features/shell/placeholder_tab.dart';
import '../features/startup/splash_screen.dart';
import '../features/today/edit_today_screen.dart';
import '../features/today/today_screen.dart';
import '../features/tour/tour_screen.dart';
import '../features/train/block_builder_screen.dart';
import '../features/train/clinician_plan.dart';
import '../features/train/block_coach_screen.dart';
import '../features/train/block_grid_screen.dart';
import '../features/train/exercise_edit_screen.dart';
import '../features/train/exercise_screen.dart';
import '../features/train/exercise_library_screen.dart';
import '../features/train/live_session_screen.dart';
import '../features/train/reports_screen.dart';
import '../features/train/session_summary_screen.dart';
import '../features/train/session_kinds_screen.dart';
import '../features/train/sessions_screen.dart';
import '../features/train/workout_app_import_screen.dart';
import '../features/train/train_screen.dart';
import '../features/tour/tour_seen.dart';
import '../features/trends/estimate_screen.dart';
import '../features/trends/metric_screen.dart';
import '../features/trends/trends_screen.dart';
import '../theme/tokens.g.dart';
import 'app_routes.dart';
import '../features/recap/recap_story_screen.dart';
import '../features/recap/recap_weeks_screen.dart';

/// The app's routes (SPEC §7.3, §7.4): the splash, onboarding, then the five
/// tabs, with Profile and Settings opening over them.
///
/// [_redirect] keeps people where they belong as their session and onboarding
/// change, so screens never decide where to go after signing in or out.
final routerProvider = Provider<GoRouter>((ref) {
  final changes = ValueNotifier(0);
  void changed(Object? _, Object? _) => changes.value++;
  ref
    ..listen(sessionProvider, changed)
    ..listen(googleLinkNeededProvider, changed)
    ..listen(consentsCompleteProvider, changed)
    ..listen(managerOnlyProvider, changed)
    ..listen(profileSetupDoneProvider, changed)
    ..listen<SetupStep?>(setupStepProvider, changed)
    ..listen(tourSeenProvider, changed);

  final router = GoRouter(
    initialLocation: AppRoutes.splash,
    refreshListenable: changes,
    // Lets the floating type-or-talk button hide under dialogs and sheets.
    observers: [QuickLogObserver()],
    redirect: (_, state) => _redirect(ref, state.matchedLocation),
    routes: [
      GoRoute(
        path: AppRoutes.splash,
        pageBuilder: (_, _) => const NoTransitionPage(child: SplashScreen()),
      ),
      GoRoute(
        path: AppRoutes.welcome,
        // The splash fades into the tour without a cut.
        pageBuilder: (_, state) => _fadeIn(state, const TourScreen()),
      ),
      GoRoute(
        path: AppRoutes.signIn,
        pageBuilder: (_, state) => _fadeIn(
          state,
          // From the tour's Try a demo first (FR-ACC-08).
          SignInScreen(demo: state.uri.queryParameters['demo'] == '1'),
        ),
      ),
      GoRoute(
        path: AppRoutes.register,
        pageBuilder: (_, state) => _fadeIn(state, const RegisterScreen()),
      ),
      GoRoute(
        path: AppRoutes.linkGoogle,
        pageBuilder: (_, state) => _fadeIn(state, const LinkGoogleScreen()),
      ),
      GoRoute(
        path: AppRoutes.consent,
        pageBuilder: (_, state) => _fadeIn(state, const ConsentScreen()),
      ),
      GoRoute(
        path: AppRoutes.profileSetup,
        pageBuilder: (_, state) =>
            _fadeIn(state, const ProfileDetailsScreen(onboarding: true)),
      ),
      GoRoute(
        path: AppRoutes.setupKinds,
        pageBuilder: (_, state) => _fadeIn(state, const SetupKindsScreen()),
      ),
      GoRoute(
        path: AppRoutes.setupDevices,
        pageBuilder: (_, state) =>
            _fadeIn(state, const HealthConnectScreen(onboarding: true)),
      ),
      GoRoute(
        path: AppRoutes.setupCoach,
        pageBuilder: (_, state) => _fadeIn(state, const SetupCoachScreen()),
      ),
      StatefulShellRoute.indexedStack(
        pageBuilder: (_, state, shell) =>
            _fadeIn(state, AppShell(shell: shell)),
        branches: [
          for (final tab in AppTab.values)
            StatefulShellBranch(
              observers: [QuickLogObserver()],
              routes: [
                if (tab == AppTab.coach)
                  coachRoute()
                else
                  GoRoute(
                    path: tab.path,
                    builder: (_, state) => switch (tab) {
                      AppTab.today => TodayScreen(
                        openGoal: state.uri.queryParameters['goal'],
                      ),
                      AppTab.log => LogScreen(
                        start: state.uri.queryParameters['start'],
                        habitGoal: state.uri.queryParameters['goal'],
                        habitName: state.uri.queryParameters['name'],
                      ),
                      AppTab.train => TrainScreen(
                        offerSession: state.uri.queryParameters['session'],
                        offerName: state.uri.queryParameters['name'],
                      ),
                      AppTab.trends => const TrendsScreen(),
                      AppTab.goals => const TrendsScreen(asGoals: true),
                      AppTab.people => const PeopleScreen(),
                      _ => PlaceholderTab(tab: tab),
                    },
                    routes: [
                      if (tab == AppTab.people) ...[
                        GoRoute(
                          path: ':shareId',
                          builder: (_, state) => PersonScreen(
                            shareId: state.pathParameters['shareId']!,
                          ),
                        ),
                        GoRoute(
                          path: ':shareId/sessions/:sessionId',
                          builder: (_, state) => PersonSessionScreen(
                            shareId: state.pathParameters['shareId']!,
                            sessionId: state.pathParameters['sessionId']!,
                          ),
                        ),
                        GoRoute(
                          path: ':shareId/exercises/:exerciseId',
                          builder: (_, state) => PersonExerciseScreen(
                            shareId: state.pathParameters['shareId']!,
                            exerciseId: state.pathParameters['exerciseId']!,
                          ),
                        ),
                      ],
                      if (tab == AppTab.trends)
                        GoRoute(
                          path: 'metric/:metric',
                          builder: (_, state) => MetricScreen(
                            metric: state.pathParameters['metric']!,
                          ),
                        ),
                      if (tab == AppTab.trends)
                        GoRoute(
                          path: 'estimate/:key',
                          builder: (_, state) => EstimateScreen(
                            estimateKey: state.pathParameters['key']!,
                          ),
                        ),
                    ],
                  ),
              ],
            ),
        ],
      ),
      GoRoute(
        path: AppRoutes.goal(':id'),
        builder: (_, state) => GoalScreen(goalId: state.pathParameters['id']!),
      ),
      GoRoute(
        path: AppRoutes.trainSession(':id'),
        builder: (_, state) =>
            LiveSessionScreen(workoutId: state.pathParameters['id']!),
      ),
      GoRoute(
        path: AppRoutes.trainSummary(':id'),
        builder: (_, state) =>
            SessionSummaryScreen(workoutId: state.pathParameters['id']!),
      ),
      GoRoute(
        path: AppRoutes.recap(),
        builder: (_, state) =>
            RecapStoryScreen(start: state.uri.queryParameters['start']),
      ),
      GoRoute(
        path: AppRoutes.recapWeeks,
        builder: (_, _) => const RecapWeeksScreen(),
      ),
      GoRoute(
        path: AppRoutes.editToday,
        builder: (_, state) => EditTodayScreen(
          atMetrics: state.uri.queryParameters['at'] == 'metrics',
        ),
      ),
      GoRoute(
        path: AppRoutes.trainSessions,
        builder: (_, _) => const SessionsScreen(),
      ),
      GoRoute(
        path: AppRoutes.trainKinds,
        builder: (_, _) => const SessionKindsScreen(),
      ),
      GoRoute(
        path: AppRoutes.trainImport,
        builder: (_, _) => const WorkoutAppImportScreen(),
      ),
      GoRoute(
        path: AppRoutes.trainPlanRecord(':id'),
        builder: (_, state) =>
            PlanRecordScreen(templateId: state.pathParameters['id']!),
      ),
      GoRoute(
        path: AppRoutes.trainSessionView(':id'),
        builder: (_, state) => SessionSummaryScreen(
          workoutId: state.pathParameters['id']!,
          fromList: true,
        ),
      ),
      GoRoute(
        path: AppRoutes.trainLibrary,
        builder: (_, _) => const ExerciseLibraryScreen(),
      ),
      // Before the :id route, so "new" isn't taken for an id.
      GoRoute(
        path: AppRoutes.trainExerciseNew,
        builder: (_, state) => ExerciseEditScreen(
          initialName: state.uri.queryParameters['name'],
          copyOfId: state.uri.queryParameters['copyOf'],
        ),
      ),
      GoRoute(
        path: '/training/exercises/:id/edit',
        builder: (_, state) =>
            ExerciseEditScreen(exerciseId: state.pathParameters['id']),
      ),
      GoRoute(
        path: '/training/exercises/:id',
        builder: (_, state) =>
            ExerciseScreen(exercise: state.pathParameters['id']!),
      ),
      GoRoute(
        path: AppRoutes.trainGrid,
        builder: (_, _) => const BlockGridScreen(),
      ),
      GoRoute(
        path: AppRoutes.trainReports,
        builder: (_, _) => const ReportsScreen(),
      ),
      GoRoute(
        path: AppRoutes.trainBlockNew,
        builder: (_, state) => BlockBuilderScreen(
          coachDraft: state.extra is BlockDraft
              ? state.extra! as BlockDraft
              : null,
        ),
      ),
      GoRoute(
        path: AppRoutes.trainBlockCoach(),
        builder: (_, state) =>
            BlockCoachScreen(fromBlockId: state.uri.queryParameters['from']),
      ),
      GoRoute(
        path: AppRoutes.trainBlock(':id'),
        builder: (_, state) =>
            BlockBuilderScreen(blockId: state.pathParameters['id']),
      ),
      GoRoute(
        path: AppRoutes.logDay(':date'),
        builder: (_, state) => DayScreen(date: _date(state)),
      ),
      GoRoute(
        path: AppRoutes.logDayHistory(':date'),
        builder: (_, state) => DayHistoryScreen(date: _date(state)),
      ),
      GoRoute(
        path: AppRoutes.logDrafts,
        builder: (_, _) => const DraftsScreen(),
      ),
      GoRoute(
        path: AppRoutes.logDraft(':id'),
        builder: (_, state) =>
            DraftScreen(draftId: state.pathParameters['id']!),
      ),
      GoRoute(
        path: AppRoutes.logImports,
        builder: (_, _) => const ImportsScreen(),
      ),
      GoRoute(
        path: AppRoutes.logImport(':id'),
        builder: (_, state) =>
            ImportScreen(importId: state.pathParameters['id']!),
      ),
      GoRoute(
        path: AppRoutes.logLibrary,
        builder: (_, _) => const LibraryScreen(),
      ),
      GoRoute(
        path: AppRoutes.logMeasurementTypes,
        builder: (_, _) => const MeasurementTypesScreen(),
      ),
      GoRoute(
        path: AppRoutes.bodyPhotos,
        builder: (_, _) => const BodyPhotosScreen(),
      ),
      GoRoute(
        path: AppRoutes.bodyPhotoCamera,
        builder: (_, _) => const BodyCameraScreen(),
      ),
      GoRoute(
        path: '${AppRoutes.bodyPhotos}/compare',
        builder: (_, state) => BodyPhotoCompareScreen(
          a: state.uri.queryParameters['a'] ?? '',
          b: state.uri.queryParameters['b'] ?? '',
        ),
      ),
      GoRoute(
        path: AppRoutes.bodyPhoto(':id'),
        builder: (_, state) => BodyPhotoScreen(id: state.pathParameters['id']!),
      ),
      GoRoute(
        path: AppRoutes.profile,
        builder: (_, _) => const ProfileScreen(),
      ),
      GoRoute(
        path: AppRoutes.profileDetails,
        builder: (_, _) => const ProfileDetailsScreen(onboarding: false),
      ),
      GoRoute(path: AppRoutes.usage, builder: (_, _) => const UsageScreen()),
      GoRoute(
        path: AppRoutes.dataPrivacy,
        builder: (_, _) => const DataPrivacyScreen(),
      ),
      GoRoute(
        path: AppRoutes.sharing,
        builder: (_, _) => const SharingScreen(),
      ),
      GoRoute(
        path: AppRoutes.shareLink,
        redirect: (_, state) =>
            AppRoutes.sharingAdd(state.pathParameters['code']),
      ),
      GoRoute(
        path: AppRoutes.sharingAdd(),
        builder: (_, state) =>
            AddCodeScreen(code: state.uri.queryParameters['code']),
      ),
      GoRoute(
        path: AppRoutes.yourCoach,
        builder: (_, _) => const YourCoachScreen(),
      ),
      GoRoute(
        path: AppRoutes.coachUploadNew,
        builder: (_, _) => const UploadScreen(),
      ),
      GoRoute(
        path: AppRoutes.coachUpload(':uploadId'),
        builder: (_, state) =>
            UploadScreen(uploadId: state.pathParameters['uploadId']),
      ),
      GoRoute(
        path: AppRoutes.coachSection(':id'),
        builder: (_, state) =>
            SectionScreen(sectionId: state.pathParameters['id']!),
      ),
      GoRoute(
        path: AppRoutes.coachSectionEdit(':id'),
        builder: (_, state) =>
            SectionEditorScreen(sectionId: state.pathParameters['id']!),
      ),
      GoRoute(
        path: '${AppRoutes.coachSection(':id')}/interview',
        builder: (_, state) => InterviewScreen(
          sectionId: state.pathParameters['id']!,
          itemKey: state.uri.queryParameters['item'],
        ),
      ),
      GoRoute(
        path: AppRoutes.coachSectionHistory(':id'),
        builder: (_, state) =>
            SectionHistoryScreen(sectionId: state.pathParameters['id']!),
      ),
      // The old Settings screen is now Profile's categories (FR-SET-10).
      GoRoute(path: AppRoutes.settings, redirect: (_, _) => AppRoutes.profile),
      GoRoute(
        path: AppRoutes.settingsCategory(':category'),
        builder: (_, state) => switch (SettingValueCategory.values
            .where((c) => c.name == state.pathParameters['category'])
            .firstOrNull) {
          final category? => SettingsCategoryScreen(category: category),
          null => const ProfileScreen(),
        },
      ),
      GoRoute(
        path: AppRoutes.settingsSearch,
        builder: (_, _) => const SettingsSearchScreen(),
      ),
      GoRoute(
        path: AppRoutes.everySetting,
        builder: (_, _) => const EverySettingScreen(),
      ),
      GoRoute(
        path: AppRoutes.healthConnect,
        builder: (_, _) => const HealthConnectScreen(),
      ),
      GoRoute(
        path: AppRoutes.settingsMenu,
        builder: (_, _) => const MenuSettingsScreen(),
      ),
      GoRoute(
        path: AppRoutes.watchSettings,
        builder: (_, _) => const WatchSettingsScreen(),
      ),
      GoRoute(
        path: AppRoutes.sources,
        builder: (_, _) => const ConnectedSourcesScreen(),
      ),
      GoRoute(
        path: '${AppRoutes.sources}/:key',
        builder: (_, state) =>
            SourceScreen(sourceKey: state.pathParameters['key']!),
      ),
      GoRoute(
        path: '${AppRoutes.sources}/:key/apps',
        builder: (_, state) =>
            AppUsageAppsScreen(sourceKey: state.pathParameters['key']!),
      ),
      GoRoute(
        path: AppRoutes.calendarFeeds,
        builder: (_, _) => const CalendarFeedsScreen(),
      ),
      GoRoute(
        path: AppRoutes.calendarFeedAdd,
        builder: (_, _) => const CalendarFeedFormScreen(),
      ),
      GoRoute(
        path: '${AppRoutes.calendarFeeds}/:id',
        builder: (_, state) =>
            CalendarFeedFormScreen(feedId: state.pathParameters['id']),
      ),
      GoRoute(
        path: AppRoutes.connectionHealth,
        builder: (_, _) => const ConnectionHealthScreen(),
      ),
      GoRoute(path: AppRoutes.ownAi, builder: (_, _) => const OwnAiScreen()),
      GoRoute(path: AppRoutes.money, builder: (_, _) => const MoneyScreen()),
      GoRoute(
        path: AppRoutes.yourKey,
        builder: (_, _) => const YourKeyScreen(),
      ),
      GoRoute(
        path: AppRoutes.signedInDevices,
        builder: (_, _) => const SignedInDevicesScreen(),
      ),
      GoRoute(
        path: AppRoutes.signInMethods,
        builder: (_, _) => const SignInMethodsScreen(),
      ),
      GoRoute(
        path: AppRoutes.calculations,
        builder: (_, _) => const CalculationsScreen(),
      ),
      GoRoute(
        path: AppRoutes.healthConnectProbe,
        builder: (_, _) => const ProbeScreen(),
      ),
      GoRoute(
        path: AppRoutes.tour,
        builder: (_, _) => const TourScreen(replay: true),
      ),
    ],
  );
  ref.onDispose(() {
    router.dispose();
    changes.dispose();
  });
  return router;
});

/// Where someone at [location] should be instead, if anywhere.
///
/// - Signed out: only the tour, sign-in and registration. The tour comes first
///   on a phone that hasn't seen it (FR-ACC-08).
/// - Signed in without every consent: only the consent screen (FR-ACC-03).
/// - Then, until it's saved or skipped: only the Quick profile (FR-ACC-04).
/// - Then, for someone who has just done the Quick profile: connecting
///   devices, then building the coach (SPEC §7.4, steps 6 and 7).
/// - Otherwise: anywhere but onboarding.
String? _redirect(Ref ref, String location) {
  if (location == AppRoutes.splash) return null;

  final signedIn = ref.read(sessionProvider) == SessionStatus.signedIn;
  if (!signedIn) {
    if (AppRoutes.signedOut.contains(location)) return null;
    return ref.read(tourSeenProvider) ? AppRoutes.signIn : AppRoutes.welcome;
  }

  final demo = ref.read(demoAccountProvider);
  if (ref.read(googleLinkNeededProvider) && !demo) {
    return location == AppRoutes.linkGoogle ? null : AppRoutes.linkGoogle;
  }

  if (!ref.read(consentsCompleteProvider)) {
    return location == AppRoutes.consent ? null : AppRoutes.consent;
  }

  // A manager here only for the people they look after skips their own
  // profile and setup, and has People, Profile and Settings (FR-SHR-01).
  if (ref.read(managerOnlyProvider)) {
    final allowed = AppRoutes.managerOnly.any(
      (place) => location == place || location.startsWith('$place/'),
    );
    return allowed ? null : AppRoutes.people;
  }

  if (!ref.read(profileSetupDoneProvider)) {
    return location == AppRoutes.profileSetup ? null : AppRoutes.profileSetup;
  }

  if (ref.read(setupStepProvider) case final step?) {
    final route = switch (step) {
      SetupStep.kinds => AppRoutes.setupKinds,
      SetupStep.devices => AppRoutes.setupDevices,
      SetupStep.coach => AppRoutes.setupCoach,
    };
    return location == route ? null : route;
  }

  if (AppRoutes.signedOut.contains(location) ||
      AppRoutes.onboarding.contains(location) ||
      location == AppRoutes.linkGoogle) {
    return AppRoutes.today;
  }
  if (demo && AppRoutes.notInDemo.any(location.startsWith)) {
    return AppRoutes.today;
  }
  return null;
}

/// The `:date` in a route, or today if it isn't a date.
DateTime _date(GoRouterState state) =>
    DateTime.tryParse(state.pathParameters['date'] ?? '') ?? DateTime.now();

Page<void> _fadeIn(GoRouterState state, Widget child) => CustomTransitionPage(
  key: state.pageKey,
  child: child,
  transitionDuration: TokenMotion.slow,
  transitionsBuilder: (_, animation, _, child) => FadeTransition(
    opacity: CurvedAnimation(parent: animation, curve: TokenMotion.ease),
    child: child,
  ),
);
