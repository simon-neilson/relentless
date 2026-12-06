/// Route paths, in one place so screens never hard-code them.
abstract final class AppRoutes {
  static const splash = '/';

  // Signed out.
  static const welcome = '/welcome';
  static const signIn = '/sign-in';
  static const register = '/register';

  // Signed in: the one-time Google linking step for older accounts (FR-ACC-01).
  static const linkGoogle = '/link-google';

  // Signed in, before onboarding is done.
  static const consent = '/consent';
  static const profileSetup = '/profile-setup';

  // The tabs.
  static const today = '/today';
  static const log = '/log';
  static const train = '/train';
  static const trends = '/trends';
  static const goals = '/goals';

  /// People, a manager's section (FR-SHR-06): the list, a person's page, and
  /// a session or exercise of theirs.
  static const people = '/people';

  /// Where a manager-only account can go (FR-SHR-01): People, Profile and
  /// Settings, and a code's link.
  static const managerOnly = [people, profile, settings, '/share'];
  static String person(String shareId) => '$people/$shareId';
  static String personSession(String shareId, String sessionId) =>
      '$people/$shareId/sessions/$sessionId';
  static String personExercise(String shareId, String exerciseId) =>
      '$people/$shareId/exercises/$exerciseId';
  static const coach = '/coach';

  /// The Coach tab's screens (SPEC §4.9): a question, a review, an answer,
  /// and writing the weekly review.
  static String coachAsk(String question) =>
      Uri(path: '$coach/ask', queryParameters: {'q': question}).toString();
  static String coachReview(String id) => '$coach/reviews/$id';
  static String coachAnswer(String id) => '$coach/answers/$id';
  static const coachWeekly = '$coach/weekly';
  static const coachProposals = '$coach/proposals';

  /// Training (SPEC §7.4): a session under way, full screen, and its summary.
  static String trainSession(String id) => '/train-session/$id';
  static String trainSummary(String id) => '/train-summary/$id';

  /// The exercise library and the block builder (FR-TRN-01, FR-TRN-04).
  static const trainLibrary = '/training/exercises';
  static const trainExerciseNew = '/training/exercises/new';

  /// A new exercise, starting with this name.
  static String trainExerciseNewNamed(String name) =>
      '$trainExerciseNew?name=${Uri.encodeQueryComponent(name)}';

  /// A new exercise that starts as a copy of another one.
  static String trainExerciseCopyOf(String id) =>
      '$trainExerciseNew?copyOf=${Uri.encodeQueryComponent(id)}';

  /// An exercise's page (FR-TRN-47): its id, name or an alias.
  static String trainExercise(String exercise) =>
      '/training/exercises/${Uri.encodeComponent(exercise)}';

  /// An exercise's settings form.
  static String trainExerciseEdit(String id) => '/training/exercises/$id/edit';
  static const trainBlockNew = '/training/blocks/new';

  /// Building a block with the coach (FR-TRN-31), carrying on with the
  /// interview still open, or, [from] a block, starting one that builds on it.
  static String trainBlockCoach({String? from}) => from == null
      ? '/training/blocks/coach'
      : '/training/blocks/coach?from=$from';
  static String trainBlock(String id) => '/training/blocks/$id';

  /// Your sessions, filtered by date (FR-TRN-25).
  static const trainSessions = '/training/sessions';

  /// Bringing sessions in from another workout app's CSV export (FR-TRN-50).
  static const trainImport = '/training/import';

  /// A finished session opened from Sessions, to view and fix it.
  static String trainSessionView(String id) => '/training/sessions/$id';

  /// Your session categories and types (FR-TRN-39).
  static const trainKinds = '/training/kinds';

  /// The record of a clinician's plan for its review (FR-TRN-43).
  static String trainPlanRecord(String templateId) =>
      '/training/plan-record/$templateId';

  /// The block grid and reports (FR-TRN-16 to FR-TRN-19).
  static const trainGrid = '/training/grid';
  static const trainReports = '/training/reports';

  /// One exercise's history: its page, by id, name or an alias.
  static String trainExerciseHistory(String exercise) =>
      trainExercise(exercise);

  /// Edit Today: goals' order and which show, and the standard cards
  /// (FR-GOAL-06).
  static const editToday = '$today/edit';

  /// Your week (FR-COACH-11): the last week that has ended, or the week
  /// holding [start], told as a story, full screen.
  static String recap({String? start}) => start == null
      ? '/your-week'
      : Uri(path: '/your-week', queryParameters: {'start': start}).toString();

  /// Earlier weeks: every week with a story, newest first.
  static const recapWeeks = '/your-week/earlier';

  /// Edit Today, opened at the Metrics card's tiles (FR-TRD-09).
  static const editTodayMetrics = '$editToday?at=metrics';

  /// A goal's page, in the Goals layout (FR-GOAL-16).
  static String goal(String id) => '/goal/$id';

  /// One metric's chart, under Trends (FR-TRD-02).
  static String trendsMetric(String metric) => '$trends/metric/$metric';

  /// An estimate worked out from measurements, such as visceral fat, under
  /// Trends (FR-MEAS-06).
  static String trendsEstimate(String key) => '$trends/estimate/$key';

  /// One day of the log, and its history (FR-BACK-02, FR-HIST-02). Dates
  /// are written as the API writes them: 2026-11-29.
  static String logDay(String date) => '/log/day/$date';

  /// The Log tab, starting something: [LogStart.measurement] readies the
  /// composer for today's measurements, [LogStart.backfill] starts a
  /// back-fill of the recent unlogged days.
  static String logStart(String start) => '$log?start=$start';

  /// The Log tab with a habit goal ready to tick: tapping a reminder tied to
  /// it (FR-NOT-03).
  static String logHabit(String goalId, String name) => Uri(
    path: log,
    queryParameters: {'start': LogStart.habit, 'goal': goalId, 'name': name},
  ).toString();

  /// The Train tab offering to start a session of the block: tapping a
  /// reminder tied to it (FR-NOT-03).
  static String trainStartSession(String sessionTemplateId, String name) => Uri(
    path: train,
    queryParameters: {'session': sessionTemplateId, 'name': name},
  ).toString();

  /// Today with a goal's detail open: tapping a reminder tied to it.
  static String todayGoal(String goalId) =>
      Uri(path: today, queryParameters: {'goal': goalId}).toString();
  static String logDayHistory(String date) => '/log/day/$date/history';

  /// Drafts to review before saving: back-fills and imports (FR-BACK-03).
  static const logDrafts = '/log/drafts';
  static String logDraft(String id) => '$logDrafts/$id';

  /// Bulk back-load: choose a file, then one import from mapping to draft
  /// (FR-BACK-06).
  static const logImports = '/log/imports';
  static String logImport(String id) => '$logImports/$id';

  /// Your food and activity library, and your measurement types
  /// (FR-FOOD-05, FR-MEAS-04).
  static const logLibrary = '/log/library';
  static const logMeasurementTypes = '/log/measurement-types';

  /// Body photos (SPEC §4.17): every photo by pose, the in-app camera, one
  /// photo, and two compared.
  static const bodyPhotos = '/log/body-photos';
  static const bodyPhotoCamera = '$bodyPhotos/camera';
  static String bodyPhoto(String id) => '$bodyPhotos/$id';
  static String bodyPhotoCompare(String a, String b) => Uri(
    path: '$bodyPhotos/compare',
    queryParameters: {'a': a, 'b': b},
  ).toString();

  /// Profile and settings in one level (FR-SET-10): your name, Search
  /// settings, the categories and Sign out.
  static const profile = '/profile';

  /// One category of settings (FR-SET-10), by its name in the server's list
  /// (`details`, `coach` and so on), landing on a control when [at] names
  /// its anchor (FR-SET-08).
  static String settingsCategory(String category, {String? at}) => Uri(
    path: '$profile/settings/$category',
    queryParameters: at == null ? null : {'at': at},
  ).toString();

  /// Search settings, full screen (FR-SET-08).
  static const settingsSearch = '$profile/search';

  /// Help & advanced → Every setting: the advanced ones (FR-SET-09).
  static const everySetting = '$profile/every-setting';

  static const dataPrivacy = '/profile/data-privacy';

  /// Data & privacy → Sharing (FR-SHR-04), and Add a code, with a code to
  /// look up straight away (FR-SHR-02).
  static const sharing = '$dataPrivacy/sharing';

  /// A manager's code link, `/share/{code}` (FR-SHR-02): opened on the
  /// phone (Android App Links), it goes to Add a code with the code.
  static const shareLink = '/share/:code';
  static String sharingAdd([String? code]) => Uri(
    path: '$sharing/add',
    queryParameters: code == null ? null : {'code': code},
  ).toString();

  /// What the AI costs, by task, and the monthly budget (FR-AI-05, FR-SET-04).
  static const usage = '/profile/usage';

  /// The old Settings screen: now Profile, which holds every category
  /// (FR-SET-10).
  static const settings = '/settings';

  /// Settings → Menu: your session categories in the bottom bar
  /// (FR-TRN-46).
  static const settingsMenu = '/settings/menu';

  /// Settings → Watch (FR-WATCH-11).
  static const watchSettings = '/settings/watch';

  /// Advanced → Calculations (SPEC §5.8).
  static const calculations = '/settings/calculations';

  /// Your coach, from Profile (FR-CTX-10): every context section, then one.
  static const yourCoach = '/profile/coach';
  static String coachSection(String id) => '$yourCoach/$id';
  static String coachSectionEdit(String id) => '$yourCoach/$id/edit';
  static String coachSectionHistory(String id) => '$yourCoach/$id/history';

  /// The guided interview of a section, or of one item in it (FR-INT-02).
  static String coachInterview(String sectionId, {String? itemKey}) =>
      itemKey == null
      ? '$yourCoach/$sectionId/interview'
      : '$yourCoach/$sectionId/interview?item=${Uri.encodeQueryComponent(itemKey)}';

  /// Upload or paste to your coach, and review what it found (FR-INT-07).
  static const coachUploadNew = '$yourCoach/uploads/new';
  static String coachUpload(String id) => '$yourCoach/uploads/$id';

  /// The Quick profile again, from Profile (FR-ACC-04).
  static const profileDetails = '/profile/details';

  /// Health Connect: connecting, sync status and disconnecting (SPEC §4.14).
  static const healthConnect = '/settings/health-connect';

  /// Connected sources: where sessions come from without typing (FR-SRC-02).
  static const sources = '/settings/sources';
  static String source(String key) => '$sources/$key';
  static String sourceApps(String key) => '$sources/$key/apps';

  /// Calendar feeds: calendars whose dates show as Coming up (FR-SRC-08).
  static const calendarFeeds = '/settings/calendar-feeds';
  static const calendarFeedAdd = '$calendarFeeds/add';
  static String calendarFeed(String id) => '$calendarFeeds/$id';

  /// Connection health: the server, what's behind it, and sync (FR-SET-05).
  static const connectionHealth = '/settings/connection-health';

  /// The Money screen (FR-MON-12), once Money is on.
  static const money = '/money';

  /// Settings → AI → Your own AI (FR-OWN-11).
  static const ownAi = '/settings/own-ai';

  /// Settings → Your key: who can unlock the account's data (SPEC §4.23).
  static const yourKey = '/settings/your-key';

  /// The phones and browsers signed in to the account (FR-WEB-04).
  static const signedInDevices = '/settings/devices';

  /// Settings → Sign-in methods (FR-IOS-02).
  static const signInMethods = '/settings/sign-in-methods';

  /// The M2 Health Connect probe (SPEC §4.14).
  static const healthConnectProbe = '/health-connect-probe';

  /// The tour again, from Settings (FR-ACC-09).
  static const tour = '/tour';

  /// Sign-in with the demo profiles open, from the tour (FR-ACC-12).
  static const signInDemo = '$signIn?demo=1';

  /// Onboarding's last steps (SPEC §7.4): what you do, connect your
  /// devices, then build your coach.
  static const setupKinds = '/setup/kinds';
  static const setupDevices = '/setup/devices';
  static const setupCoach = '/setup/coach';

  /// Onboarding after sign-in, in order. Nobody goes back to these.
  static const onboarding = {
    consent,
    profileSetup,
    setupKinds,
    setupDevices,
    setupCoach,
  };

  /// The only routes someone who isn't signed in can see.
  static const signedOut = {welcome, signIn, register};

  /// What a demo account can't use (FR-ACC-12): linking a sign-in, connecting
  /// devices, sources or its own AI, taking in files or photos, and signing
  /// others out. A route that starts with one of these goes to Today.
  static const notInDemo = {
    linkGoogle,
    healthConnect,
    healthConnectProbe,
    sources,
    calendarFeeds,
    ownAi,
    signedInDevices,
    signInMethods,
    yourKey,
    bodyPhotos,
    logImports,
    coachUploadNew,
  };
}

/// What [AppRoutes.logStart] asks the Log tab to start.
abstract final class LogStart {
  static const measurement = 'measurement';
  static const backfill = 'backfill';

  /// The camera, for a photo to log, from Add's Photo (FR-NLI-11).
  static const photo = 'photo';

  /// A habit to tick, from a reminder of the user's own (FR-NOT-03).
  static const habit = 'habit';
}
