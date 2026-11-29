/// Route paths, in one place so screens never hard-code them.
abstract final class AppRoutes {
  static const splash = '/';

  // Signed out.
  static const welcome = '/welcome';
  static const signIn = '/sign-in';
  static const register = '/register';

  // Signed in, before onboarding is done.
  static const consent = '/consent';
  static const profileSetup = '/profile-setup';

  // The tabs.
  static const today = '/today';
  static const log = '/log';
  static const train = '/train';
  static const trends = '/trends';
  static const coach = '/coach';

  /// Training (SPEC §7.4): a session under way, full screen, and its summary.
  static String trainSession(String id) => '/train-session/$id';
  static String trainSummary(String id) => '/train-summary/$id';

  /// The exercise library and the block builder (FR-TRN-01, FR-TRN-04).
  static const trainLibrary = '/training/exercises';
  static const trainExerciseNew = '/training/exercises/new';
  static String trainExercise(String id) => '/training/exercises/$id';
  static const trainBlockNew = '/training/blocks/new';
  static String trainBlock(String id) => '/training/blocks/$id';

  /// The block grid and reports (FR-TRN-16 to FR-TRN-19).
  static const trainGrid = '/training/grid';
  static const trainReports = '/training/reports';

  static const profile = '/profile';
  static const dataPrivacy = '/profile/data-privacy';
  static const settings = '/settings';

  /// Your coach, from Profile (FR-CTX-10): every context section, then one.
  static const yourCoach = '/profile/coach';
  static String coachSection(String id) => '$yourCoach/$id';
  static String coachSectionEdit(String id) => '$yourCoach/$id/edit';
  static String coachSectionHistory(String id) => '$yourCoach/$id/history';

  /// The Quick profile again, from Profile (FR-ACC-04).
  static const profileDetails = '/profile/details';

  /// The M2 Health Connect probe (SPEC §4.14).
  static const healthConnectProbe = '/health-connect-probe';

  /// The tour again, from Settings (FR-ACC-09).
  static const tour = '/tour';

  /// Onboarding after sign-in, in order. Nobody goes back to these.
  static const onboarding = {consent, profileSetup};

  /// The only routes someone who isn't signed in can see.
  static const signedOut = {welcome, signIn, register};
}
