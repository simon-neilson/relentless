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

  /// The Coach tab's screens (SPEC §4.9): a question, a review, an answer,
  /// and writing the weekly review.
  static String coachAsk(String question) =>
      Uri(path: '$coach/ask', queryParameters: {'q': question}).toString();
  static String coachReview(String id) => '$coach/reviews/$id';
  static String coachAnswer(String id) => '$coach/answers/$id';
  static const coachWeekly = '$coach/weekly';
  static const coachProposals = '$coach/proposals';

  static const profile = '/profile';
  static const dataPrivacy = '/profile/data-privacy';

  /// What the AI costs, by task, and the monthly budget (FR-AI-05, FR-SET-04).
  static const usage = '/profile/usage';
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
