// ignore: unused_import
import 'package:intl/intl.dart' as intl;

import 'app_localizations.dart';

// ignore_for_file: type=lint

/// The translations for English (`en`).
class AppLocalizationsEn extends AppLocalizations {
  AppLocalizationsEn([String locale = 'en']) : super(locale);

  @override
  String get appTitle => 'Relentless';

  @override
  String get splashSkipHint => 'skip the intro';

  @override
  String get tabToday => 'Today';

  @override
  String get tabLog => 'Log';

  @override
  String get tabTrain => 'Train';

  @override
  String get tabTrends => 'Trends';

  @override
  String get tabCoach => 'Coach';

  @override
  String tabSemantics(String label, int position, int count) {
    return '$label, tab $position of $count';
  }

  @override
  String get openProfile => 'Profile';

  @override
  String comingIn(String milestone) {
    return 'Coming in $milestone';
  }

  @override
  String get todayPlaceholder =>
      'Your energy ring, macros, timeline and watch metrics will live here.';

  @override
  String get logPlaceholder =>
      'Chat with your coach to log food, drink, activity and measurements, for any day.';

  @override
  String get trainPlaceholder =>
      'Your next session, live logging with the rest timer, and your training blocks.';

  @override
  String get trendsPlaceholder =>
      'Your body and energy chart, with the working behind every figure.';

  @override
  String get coachPlaceholder =>
      'Your morning briefing, weekly reviews, and anything you want to ask.';

  @override
  String get profileTitle => 'Profile';

  @override
  String get profileYourCoach => 'Your coach';

  @override
  String get profileDataPrivacy => 'Data & privacy';

  @override
  String get profileUsage => 'Usage';

  @override
  String get profileYourDetails => 'Your details';

  @override
  String get privacyConsentsHeading => 'Your consents';

  @override
  String privacyConsentAgreed(int version, String date) {
    return 'Version $version · agreed $date';
  }

  @override
  String privacyConsentWithdrawn(String date) {
    return 'Withdrawn $date';
  }

  @override
  String get privacyConsentNotAgreed => 'Not agreed';

  @override
  String get privacyWithdraw => 'Withdraw';

  @override
  String get privacyAgreeAgain => 'Agree again';

  @override
  String get privacyAgree => 'Agree';

  @override
  String get privacyCancel => 'Cancel';

  @override
  String get privacyWithdrawAiTitle => 'Stop AI coaching?';

  @override
  String get privacyWithdrawAiBody =>
      'Relentless will stop sending anything to Anthropic, so your coach and the other AI features stop. Logging by hand and your charts keep working. You can agree again here at any time.';

  @override
  String get privacyWithdrawHealthTitle => 'Stop storing health information?';

  @override
  String get privacyWithdrawHealthBody =>
      'Relentless can\'t work without storing what you log, so it will ask you to agree again before you can carry on. What\'s already stored stays until you delete your account.';

  @override
  String get privacyYourDataHeading => 'Your data';

  @override
  String get privacyExport => 'Export my data';

  @override
  String get privacyExportBody =>
      'A copy of everything Relentless holds about you, as a JSON file to save or send.';

  @override
  String get privacyDelete => 'Delete my account';

  @override
  String get privacyDeleteBody => 'Removes your account and its data.';

  @override
  String get privacyDeleteTitle => 'Delete your account?';

  @override
  String get privacyDeleteWarning =>
      'This deletes your account and all of its data for good. It can\'t be undone. Export your data first if you want a copy.';

  @override
  String get privacyDeleteWithGoogle =>
      'To confirm, pick your Google account again.';

  @override
  String get privacyDeleteWithPassword => 'Enter your password to confirm.';

  @override
  String get privacyDeleteConfirm => 'Delete account';

  @override
  String get testingToolsHeading => 'Testing tools';

  @override
  String get dataSetSave => 'Save my profile data set';

  @override
  String get dataSetSaveBody =>
      'Your profile, context sections, checklists, targets and interviews, as a file to keep and load again later. Temporary, for testing.';

  @override
  String get dataSetLoad => 'Load a profile data set';

  @override
  String get dataSetLoadBody =>
      'Loads a saved file into the account you\'re signed in to.';

  @override
  String get dataSetLoadTitle => 'Load into this account?';

  @override
  String dataSetLoadWarning(String email) {
    return 'This loads the file into $email. Each section in the file replaces this account\'s section of the same kind, as a new version, so what was there stays in its history.';
  }

  @override
  String get dataSetLoadThisAccount => 'the account you\'re signed in to';

  @override
  String get dataSetLoadConfirm => 'Choose file';

  @override
  String dataSetLoaded(int sections, int interviews, int targets) {
    return 'Data set loaded. Sections: $sections, interviews: $interviews, targets: $targets.';
  }

  @override
  String get dataSetNotAFile => 'That file isn\'t a Relentless data set.';

  @override
  String get trainingHistoryLoad => 'Load training history';

  @override
  String get trainingHistoryLoadBody =>
      'Past blocks, sessions and sets from a file. It shows what the file adds before anything is written.';

  @override
  String get trainingHistoryCheckTitle => 'Load this training history?';

  @override
  String trainingHistoryCheckBody(
    int blocks,
    int sessions,
    int sets,
    int have,
    int library,
    int fresh,
  ) {
    return 'Blocks: $blocks, sessions: $sessions, sets: $sets.\nExercises: $have you have, $library from the starter library, $fresh new to review.';
  }

  @override
  String trainingHistoryAlreadyThere(int count) {
    return 'Blocks you already have, left out: $count.';
  }

  @override
  String trainingHistoryLengthen(int count) {
    return 'Sessions already in Train given the file\'s session length: $count.';
  }

  @override
  String get trainingHistoryConfirm => 'Load';

  @override
  String get trainingHistoryNothing => 'There\'s nothing new in this file.';

  @override
  String trainingHistoryLoaded(int sessions) {
    return 'Training history loaded: $sessions sessions. The coach is estimating their burns.';
  }

  @override
  String get trainingHistoryProgressTitle => 'Loading training history';

  @override
  String get trainingHistoryKeepOpen =>
      'Keep the app open while the blocks save. If it stops, loading the same file again carries on where it left off.';

  @override
  String get trainingHistoryBurnsOnServer =>
      'Your blocks are saved. The coach works out the burns on the server, so you can close this, or the app, and they still finish.';

  @override
  String trainingHistorySaving(int done, int total, String name) {
    return 'Saving blocks $done of $total · $name';
  }

  @override
  String trainingHistoryBurning(int done, int total) {
    return '$done of $total sessions';
  }

  @override
  String get trainingHistoryDoneTitle => 'Training history loaded';

  @override
  String get trainingHistoryFailedTitle =>
      'Training history didn\'t finish loading';

  @override
  String get trainingHistoryStageCheck => 'Check the file';

  @override
  String get trainingHistoryStageSave => 'Save blocks and sessions';

  @override
  String get trainingHistoryStageBurns =>
      'Coach works out each session\'s burn';

  @override
  String get trainingHistoryClose => 'Close';

  @override
  String trainingHistoryChecked(int blocks, int sessions, int sets) {
    String _temp0 = intl.Intl.pluralLogic(
      blocks,
      locale: localeName,
      other: '$blocks blocks',
      one: '1 block',
    );
    String _temp1 = intl.Intl.pluralLogic(
      sessions,
      locale: localeName,
      other: '$sessions sessions',
      one: '1 session',
    );
    String _temp2 = intl.Intl.pluralLogic(
      sets,
      locale: localeName,
      other: '$sets sets',
      one: '1 set',
    );
    return '$_temp0, $_temp1, $_temp2 to add';
  }

  @override
  String trainingHistorySaved(int blocks, int sessions) {
    String _temp0 = intl.Intl.pluralLogic(
      blocks,
      locale: localeName,
      other: '$blocks blocks',
      one: '1 block',
    );
    String _temp1 = intl.Intl.pluralLogic(
      sessions,
      locale: localeName,
      other: '$sessions sessions',
      one: '1 session',
    );
    return 'Saved $_temp0 and $_temp1';
  }

  @override
  String trainingHistorySaveFailed(String message) {
    return 'Stopped: $message Blocks already saved stay saved. Load the same file again to carry on.';
  }

  @override
  String trainingHistoryBurnsLater(int done, int total) {
    return '$done of $total done. The coach has paused, so the rest are picked up the next time the app opens.';
  }

  @override
  String trainingHistoryBurnsDone(int count) {
    return 'The coach estimated the burns of $count sessions.';
  }

  @override
  String get trainingHistoryNotAFile => 'That file isn\'t a training history.';

  @override
  String get profileSetupTitle => 'About you';

  @override
  String get profileDetailsIntro =>
      'Your coach uses these for its starting estimates. Leave out anything you\'d rather not give: you can add or change it later in Profile.';

  @override
  String get profileUnits => 'Units';

  @override
  String get profileUnitsMetric => 'Metric';

  @override
  String get profileUnitsImperial => 'Imperial';

  @override
  String get profileDateOfBirth => 'Date of birth';

  @override
  String get profileSex => 'Sex';

  @override
  String get profileSexFemale => 'Female';

  @override
  String get profileSexMale => 'Male';

  @override
  String get profileSexHelp => 'Used to estimate the energy you burn.';

  @override
  String get profileHeight => 'Height';

  @override
  String get profileHeightCm => 'Height (cm)';

  @override
  String get profileHeightFeet => 'Feet';

  @override
  String get profileHeightInches => 'Inches';

  @override
  String get profileHeightRangeMetric => 'Enter a height between 50 and 272 cm';

  @override
  String get profileHeightRangeImperial =>
      'Enter a height between 1 ft 8 in and 8 ft 11 in';

  @override
  String get profileSaveAndContinue => 'Save and continue';

  @override
  String get profileSave => 'Save';

  @override
  String get profileSkip => 'Skip for now';

  @override
  String get errorOffline =>
      'Couldn\'t reach Relentless. Check your connection and try again.';

  @override
  String get errorUnexpected => 'Something went wrong. Try again.';

  @override
  String get tryAgain => 'Try again';

  @override
  String get tourSkip => 'Skip';

  @override
  String get tourNext => 'Next';

  @override
  String get tourBack => 'Back';

  @override
  String get tourDone => 'Done';

  @override
  String get tourGetStarted => 'Get started';

  @override
  String get tourHaveAccount => 'I already have an account';

  @override
  String get tourSignIn => 'Sign in';

  @override
  String tourStepOf(int step, int count) {
    return 'Step $step of $count';
  }

  @override
  String get tourWelcomeTitle => 'Welcome to Relentless';

  @override
  String get tourWelcomeBody =>
      'Your personal AI health coach. It keeps your numbers exact and coaches you the way you want to be coached.';

  @override
  String get tourLogTitle => 'Log it in seconds';

  @override
  String get tourLogBody =>
      'Just say or type what you had, like \"two flat whites and a banana\". Or snap a photo of your meal or the label, or tap a favourite.';

  @override
  String get tourNeverBlankTitle => 'Never a blank day';

  @override
  String get tourNeverBlankBody =>
      'Not sure of the details? The coach asks a quick question or makes a sensible estimate, and shows how sure it is. Missed a few days? Fill them in later.';

  @override
  String get tourTrainTitle => 'Train to beat last time';

  @override
  String get tourTrainBody =>
      'Every set sits next to last week\'s. Big + and − buttons, a rest timer that starts itself, and a bar that fills as you close in on last time\'s volume.';

  @override
  String get tourWatchTitle => 'Your watch does the rest';

  @override
  String get tourWatchBody =>
      'Connect Health Connect, and your steps, workouts, sleep and heart rate arrive on their own. If the watch missed something, just tell the coach.';

  @override
  String get tourNumbersTitle => 'Numbers you can trust';

  @override
  String get tourNumbersBody =>
      'The app does the maths, not the AI. Trend weight, energy balance and your daily burn come from tested formulas. Tap any number to see how it was worked out.';

  @override
  String get tourCoachTitle => 'Your coach interviews you';

  @override
  String get tourCoachBody =>
      'Relentless asks a few quick questions about your goals, health, training and how you like to be coached, then writes it up for your coach. Skip anything you like.';

  @override
  String get tourCoachSampleQuestion => 'How many days a week do you train?';

  @override
  String get tourCoachSampleItem => 'Training';

  @override
  String get tourPrivacyTitle => 'Your data stays yours';

  @override
  String get tourPrivacyBody =>
      'It\'s encrypted, never sold or used for ads, and you can export or delete it at any time. Nothing about your health is stored until you agree.';

  @override
  String get fieldEmail => 'Email';

  @override
  String get fieldPassword => 'Password';

  @override
  String get fieldInviteCode => 'Invite code';

  @override
  String get fieldPreferredName => 'What should your coach call you?';

  @override
  String get fieldOptional => 'Optional';

  @override
  String get showPassword => 'Show password';

  @override
  String get hidePassword => 'Hide password';

  @override
  String get validationEmail => 'Enter your email address';

  @override
  String get validationPassword => 'Enter your password';

  @override
  String get validationInviteCode => 'Enter your invite code';

  @override
  String get signInTitle => 'Welcome back';

  @override
  String get signInIntro => 'Sign in with your Google account.';

  @override
  String get signInGoogle => 'Continue with Google';

  @override
  String get signInButton => 'Sign in';

  @override
  String get signInCreateAccount => 'New here? Create an account';

  @override
  String get signInNeedsInvite => 'Create an account with an invite code';

  @override
  String get signInUsePassword =>
      'Made your account before Google sign-in? Use your password';

  @override
  String get signInPasswordIntro =>
      'Only for accounts made before Google sign-in. Afterwards you\'ll link your Google account once.';

  @override
  String get signInUseGoogle => 'Sign in with Google instead';

  @override
  String get googleNotConfigured =>
      'Google sign-in isn\'t set up in this build yet.';

  @override
  String get googleFailed =>
      'Google sign-in didn\'t work. Check your connection and try again.';

  @override
  String get linkGoogleTitle => 'Sign in with Google from now on';

  @override
  String get linkGoogleBody =>
      'Relentless now signs in with Google instead of a password. Link your Google account once and everything you\'ve logged stays with your account. After that, your password stops working and you sign in with Google.';

  @override
  String get linkGoogleButton => 'Link Google account';

  @override
  String get linkGoogleLater => 'Not now';

  @override
  String get registerTitle => 'Create your account';

  @override
  String get registerIntro =>
      'Relentless is invite-only for now. Enter the code you were given, then continue with your Google account.';

  @override
  String get registerButton => 'Continue with Google';

  @override
  String get registerHaveAccount => 'Already have an account? Sign in';

  @override
  String registerTimezone(String timezone) {
    return 'Timezone: $timezone';
  }

  @override
  String get consentTitle => 'Before we start';

  @override
  String get consentIntro =>
      'Relentless needs your agreement to these four things. Nothing about your health is stored until you agree.';

  @override
  String get consentTermsTitle => 'Terms of use';

  @override
  String get consentTermsBody =>
      'How Relentless works and the rules for using it. It\'s a coach, not a doctor: it never diagnoses or changes medication, and it defers to your clinicians.';

  @override
  String get consentPrivacyTitle => 'Privacy notice';

  @override
  String get consentPrivacyBody =>
      'What\'s collected and why, where it\'s kept, who processes it, and your right to export or delete it at any time.';

  @override
  String get consentHealthTitle => 'Store my health information';

  @override
  String get consentHealthBody =>
      'Your food, training, body measurements and watch data, encrypted and kept for you alone. Never sold or used for ads.';

  @override
  String get consentAiTitle => 'Use AI coaching from Anthropic';

  @override
  String get consentAiBody =>
      'To coach you, Relentless sends what each task needs to Claude, Anthropic\'s AI. Anthropic processes it outside Australia, in the United States.';

  @override
  String consentVersion(int version) {
    return 'Version $version';
  }

  @override
  String get legalRead => 'Read in full';

  @override
  String get legalNotLoaded => 'This document couldn\'t be opened. Try again.';

  @override
  String get legalClose => 'Close';

  @override
  String get consentAgree => 'Agree and continue';

  @override
  String get signOut => 'Sign out';

  @override
  String get lockTitle => 'Relentless is locked';

  @override
  String get lockUnlock => 'Unlock';

  @override
  String get lockReason => 'Unlock Relentless';

  @override
  String get lockFailed => 'Couldn\'t confirm it\'s you. Try again.';

  @override
  String get profileSettingsTitle => 'Settings';

  @override
  String get settingsAppLock => 'App lock';

  @override
  String get settingsAppLockBody =>
      'Ask for your fingerprint, face or screen lock when you come back to Relentless.';

  @override
  String get settingsAppLockUnavailable =>
      'Set up a fingerprint, face or screen lock on your phone to use app lock.';

  @override
  String get settingsLockAfter => 'Lock after';

  @override
  String get lockAfterImmediately => 'Immediately';

  @override
  String lockAfterMinutes(int minutes) {
    String _temp0 = intl.Intl.pluralLogic(
      minutes,
      locale: localeName,
      other: '$minutes minutes',
      one: '1 minute',
    );
    return '$_temp0';
  }

  @override
  String get settingsReminders => 'Reminders';

  @override
  String get reminderMorning => 'Morning briefing';

  @override
  String get reminderMorningBody => 'A reminder that opens today\'s briefing.';

  @override
  String get reminderEvening => 'Evening nudge';

  @override
  String get reminderEveningBody => 'A nudge to finish logging the day.';

  @override
  String get reminderTime => 'Time';

  @override
  String get reminderMorningTimeHelp => 'Morning briefing reminder';

  @override
  String get reminderEveningTimeHelp => 'Evening nudge';

  @override
  String get reminderLockScreenDetails => 'Details on the lock screen';

  @override
  String get reminderLockScreenDetailsBody =>
      'Let reminders say what they\'re about, such as which measurement is due, even on the lock screen. Off keeps health details out of notifications, and your own reminders\' names off the lock screen.';

  @override
  String get reminderNotificationsOff => 'Notifications are off';

  @override
  String get reminderNotificationsOffBody =>
      'Reminders can\'t show until you allow notifications for Relentless.';

  @override
  String get reminderNotificationsAllow => 'Allow';

  @override
  String get reminderNotificationsDenied =>
      'Notifications are still off. You can allow them in Android\'s settings.';

  @override
  String get reminderOpenSettings => 'Open settings';

  @override
  String get reminderExact => 'Reminders may run late';

  @override
  String get reminderExactBody =>
      'Android can hold them back a few minutes. Allow alarms and reminders for Relentless to get them on time.';

  @override
  String get reminderMorningNotificationTitle => 'Your morning briefing';

  @override
  String get reminderMorningNotificationBody =>
      'Tap to open today\'s briefing.';

  @override
  String get reminderMorningChannel => 'Morning briefing';

  @override
  String get reminderEveningNotificationTitle => 'Finish today\'s log';

  @override
  String get reminderEveningNotificationBody =>
      'Add anything you haven\'t logged yet.';

  @override
  String get reminderEveningChannel => 'Evening nudge';

  @override
  String get reminderMeasurements => 'Measurements';

  @override
  String get reminderMeasurementsBody =>
      'For the ones you take yourself. Ones a device syncs get no reminder.';

  @override
  String get reminderMeasurementsTimeHelp => 'Measurement reminder';

  @override
  String get reminderUnlogged => 'Days with nothing logged';

  @override
  String get reminderUnloggedBody =>
      'A prompt to tell your coach roughly what happened.';

  @override
  String get reminderUnloggedTimeHelp => 'Prompt for days with nothing logged';

  @override
  String get reminderMeasurementsNotificationTitle => 'Time to measure';

  @override
  String get reminderMeasurementsNotificationBody =>
      'Tap to log today\'s measurements.';

  @override
  String reminderMeasurementsNotificationDetails(String types) {
    return 'Due today: $types.';
  }

  @override
  String get reminderMeasurementsChannel => 'Measurements';

  @override
  String get reminderUnloggedNotificationTitle => 'Fill in recent days';

  @override
  String get reminderUnloggedNotificationBody =>
      'Tell your coach roughly what happened.';

  @override
  String reminderUnloggedNotificationDetails(int days) {
    String _temp0 = intl.Intl.pluralLogic(
      days,
      locale: localeName,
      other: '$days recent days have nothing logged.',
      one: 'A recent day has nothing logged.',
    );
    return '$_temp0 Tell your coach roughly what happened.';
  }

  @override
  String get reminderUnloggedChannel => 'Days with nothing logged';

  @override
  String get reminderOwnChannel => 'Your reminders';

  @override
  String get reminderOwnBody => 'A reminder you set.';

  @override
  String get reminderOwnHabitBody => 'Tap to tick it off.';

  @override
  String get reminderOwnSessionBody => 'Tap to start the session.';

  @override
  String get reminderOwnGoalBody => 'Tap to see how it\'s going.';

  @override
  String get reminderHeldChannel => 'Held in quiet hours';

  @override
  String get reminderHeldTitle => 'Quiet hours are over';

  @override
  String reminderHeldBody(String names) {
    return 'While it was quiet: $names.';
  }

  @override
  String get reminderOwnTitle => 'Your reminders';

  @override
  String get reminderOwnEmpty =>
      'Add your own, such as eye exercises at 6 pm on weekdays. You can also ask in Log: \"remind me to stretch at 7\".';

  @override
  String get reminderOwnAdd => 'Add a reminder';

  @override
  String reminderOwnFull(int count) {
    return '$count is the most. Remove one to add another.';
  }

  @override
  String reminderOwnWhen(String days, String time) {
    return '$days at $time';
  }

  @override
  String reminderOwnOpens(String name) {
    return 'Opens $name';
  }

  @override
  String get reminderOwnNew => 'New reminder';

  @override
  String get reminderOwnEdit => 'Edit reminder';

  @override
  String get reminderOwnName => 'What to remind you of';

  @override
  String get reminderOwnDays => 'Days';

  @override
  String get reminderOwnTimeHelp => 'Remind me at';

  @override
  String get reminderOwnOpensLabel => 'Tapping it opens';

  @override
  String get reminderOwnOpensToday => 'Today';

  @override
  String get reminderOwnPickTitle => 'What should it open?';

  @override
  String get reminderOwnPickHabits => 'A habit, ready to tick';

  @override
  String get reminderOwnPickGoals => 'A goal on Today';

  @override
  String get reminderOwnPickSessions => 'A session to start';

  @override
  String get reminderOwnPickNone =>
      'Nothing to link yet. Habits and goals come from Your coach, and sessions from your training block.';

  @override
  String get reminderOwnSkips => 'Not sent on a day it\'s already done.';

  @override
  String get reminderOwnSave => 'Save';

  @override
  String get reminderOwnDelete => 'Remove reminder';

  @override
  String get reminderOwnNeedsName => 'Give it a name.';

  @override
  String get reminderOwnNeedsDay => 'Pick at least one day.';

  @override
  String get reminderEveryDay => 'Every day';

  @override
  String get reminderWeekdays => 'Weekdays';

  @override
  String get reminderWeekends => 'Weekends';

  @override
  String get reminderQuietTitle => 'Quiet hours';

  @override
  String get reminderQuietIntro =>
      'No reminder arrives in quiet hours. Anything due waits until they end, then comes as one notification. The rest timer still sounds.';

  @override
  String get reminderQuietAdd => 'Add quiet hours';

  @override
  String reminderQuietRange(String start, String end) {
    return '$start to $end';
  }

  @override
  String get reminderQuietOvernight => 'Ends the next day';

  @override
  String get reminderQuietFrom => 'From';

  @override
  String get reminderQuietTo => 'To';

  @override
  String get reminderQuietFromHelp => 'Quiet from';

  @override
  String get reminderQuietToHelp => 'Quiet until';

  @override
  String get reminderQuietDelete => 'Remove quiet hours';

  @override
  String get reminderQuietSameTime =>
      'It has to end at a different time from when it starts.';

  @override
  String get logHabitReady => 'Tick it off for today?';

  @override
  String get logHabitTick => 'Tick it off';

  @override
  String logHabitTicked(String name) {
    return 'Ticked $name for today.';
  }

  @override
  String trainStartFromReminder(String session) {
    return 'Ready for $session?';
  }

  @override
  String get trainNotNow => 'Not now';

  @override
  String get settingsTour => 'Take the tour again';

  @override
  String get settingsAccount => 'Account';

  @override
  String get settingsSecurity => 'Security';

  @override
  String get profileHealthConnectProbe => 'Health Connect probe';

  @override
  String get profileHealthConnectProbeBody =>
      'Which data types this phone shares';

  @override
  String get hcProbeTitle => 'Health Connect probe';

  @override
  String get hcProbeIntro =>
      'Asks Health Connect for read access to every data type Relentless might use, then shows which ones this phone shares and how far back each goes. It reads only dates and app names, and nothing is stored or sent.';

  @override
  String get hcRun => 'Ask for access and run';

  @override
  String get hcRunAgain => 'Run again';

  @override
  String hcAlreadyGranted(int granted, int total) {
    return 'Already connected: Relentless can read $granted of $total types. Run it again to see what\'s shared.';
  }

  @override
  String get hcOpenSettings => 'Open Health Connect';

  @override
  String get hcCopy => 'Copy results';

  @override
  String get hcCopied => 'Results copied. They hold dates and app names only.';

  @override
  String get hcInstall => 'Get Health Connect';

  @override
  String get hcNotInstalled =>
      'Health Connect isn\'t on this phone. Get it from the Play Store, then come back.';

  @override
  String get hcNeedsUpdate =>
      'Health Connect needs an update before Relentless can use it.';

  @override
  String hcResults(int shared, int count) {
    return '$shared of $count types have data';
  }

  @override
  String get hcHistoryGranted => 'History beyond 30 days: allowed';

  @override
  String get hcHistoryNotGranted =>
      'History beyond 30 days: not allowed, so only the last 30 days show';

  @override
  String get hcNotShared => 'Not shared';

  @override
  String get hcNoData => 'Shared, but no records';

  @override
  String hcFailed(String error) {
    return 'Couldn\'t read it: $error';
  }

  @override
  String hcSince(String date, int days) {
    String _temp0 = intl.Intl.pluralLogic(
      days,
      locale: localeName,
      other: '$days days',
      one: '1 day',
      zero: 'today',
    );
    return 'Since $date ($_temp0)';
  }

  @override
  String hcLatest(String date) {
    return 'Latest $date';
  }

  @override
  String hcLastWeek(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count records',
      one: '1 record',
      zero: 'No records',
    );
    return '$_temp0 in the last 7 days';
  }

  @override
  String get hcDefaultOn => 'Default on';

  @override
  String get hcDefaultOff => 'Default off';

  @override
  String get hcSteps => 'Steps';

  @override
  String get hcExercise => 'Exercise sessions';

  @override
  String get hcActiveCalories => 'Active calories';

  @override
  String get hcTotalCalories => 'Total calories';

  @override
  String get hcDistance => 'Distance';

  @override
  String get hcFloors => 'Floors climbed';

  @override
  String get hcHeartRate => 'Heart rate';

  @override
  String get hcRestingHeartRate => 'Resting heart rate';

  @override
  String get hcHeartRateVariability => 'Heart rate variability';

  @override
  String get hcBloodPressure => 'Blood pressure';

  @override
  String get hcOxygenSaturation => 'Oxygen saturation';

  @override
  String get hcSleep => 'Sleep';

  @override
  String get hcWeight => 'Weight';

  @override
  String get hcBodyFat => 'Body fat';

  @override
  String get hcLeanMass => 'Lean body mass';

  @override
  String get hcBasalMetabolicRate => 'Basal metabolic rate';

  @override
  String get hcRespiratoryRate => 'Respiratory rate';

  @override
  String get hcBodyTemperature => 'Body temperature';

  @override
  String get hcVo2Max => 'VO2 max';

  @override
  String get hcBloodGlucose => 'Blood glucose';

  @override
  String get hcHydration => 'Hydration';

  @override
  String get coachIntro =>
      'What your coach knows about you, one section at a time.';

  @override
  String get coachSectionNotStarted => 'Not started';

  @override
  String get coachSectionDraft => 'Not in use';

  @override
  String get coachSectionActive => 'In use';

  @override
  String get coachSectionArchived => 'Archived';

  @override
  String coachSectionUpdated(String date) {
    return 'Updated $date';
  }

  @override
  String get coachSectionEmptyTitle => 'Nothing here yet';

  @override
  String get coachSectionEmptyBody =>
      'Let your coach interview you and write it, or write it yourself.';

  @override
  String get coachSectionWriteYourself => 'Write it yourself';

  @override
  String get coachSectionCoversHeading => 'What goes here';

  @override
  String get coachSectionUsedForHeading => 'Used for';

  @override
  String get coachSectionUsedForNone => 'Nothing yet';

  @override
  String get coachSectionDatesHeading => 'Active dates';

  @override
  String get coachSectionDatesAlways => 'Always';

  @override
  String coachSectionDatesFrom(String from) {
    return 'From $from';
  }

  @override
  String coachSectionDatesUntil(String to) {
    return 'Until $to';
  }

  @override
  String coachSectionDatesRange(String from, String to) {
    return '$from to $to';
  }

  @override
  String get coachSectionMissing => 'This section isn\'t available any more.';

  @override
  String get coachTaskAssistant => 'Logging by chat or voice';

  @override
  String get coachTaskPhoto => 'Photo logging';

  @override
  String get coachTaskNutritionist => 'Nutritionist';

  @override
  String get coachTaskBackfill => 'Filling in past days';

  @override
  String get coachTaskImportMap => 'File imports';

  @override
  String get coachTaskInterview => 'Guided interview';

  @override
  String get coachTaskContextExtract => 'Reading your uploads';

  @override
  String get coachTaskBriefing => 'Daily briefing';

  @override
  String get coachTaskSessionReview => 'Session reviews';

  @override
  String get coachTaskSessionBurn => 'Session burns';

  @override
  String get coachTaskWeeklyReview => 'Weekly review';

  @override
  String get coachTaskAsk => 'Your questions';

  @override
  String get coachSectionEdit => 'Edit';

  @override
  String get coachSectionMoreActions => 'More';

  @override
  String get coachSectionMakeActive => 'Start using';

  @override
  String get coachSectionMakeDraft => 'Stop using';

  @override
  String get coachSectionArchive => 'Archive';

  @override
  String get coachSectionActiveHint =>
      'Your coach only uses sections marked In use.';

  @override
  String coachSectionMadeActive(String title) {
    return 'Your coach is now using $title.';
  }

  @override
  String get coachSectionEncrypted => 'Stored encrypted';

  @override
  String get coachSectionDraftNotice =>
      'You have an unsaved draft of this section.';

  @override
  String get coachSectionContinueEditing => 'Continue';

  @override
  String get coachEditorTitle => 'Edit section';

  @override
  String get coachEditorSave => 'Save';

  @override
  String coachEditorSaved(int version) {
    return 'Saved as version $version';
  }

  @override
  String get coachEditorTitleLabel => 'Title';

  @override
  String get coachEditorBodyLabel => 'What your coach should know';

  @override
  String get coachEditorDraftRestored => 'This is your unsaved draft.';

  @override
  String get coachEditorDraftOutOfDate =>
      'This section has changed since you started this draft. Saving replaces the newer text.';

  @override
  String get coachEditorDiscard => 'Discard';

  @override
  String get coachEditorHeading => 'Heading';

  @override
  String get coachEditorBullets => 'Bulleted list';

  @override
  String get coachEditorNumbers => 'Numbered list';

  @override
  String get coachEditorTable => 'Table';

  @override
  String get coachEditorDate => 'Insert a date';

  @override
  String get coachEditorTableFirst => 'Item';

  @override
  String get coachEditorTableSecond => 'Detail';

  @override
  String get coachSectionHistory => 'History';

  @override
  String get coachHistoryTitle => 'History';

  @override
  String coachHistoryVersion(int version) {
    return 'Version $version';
  }

  @override
  String get coachHistoryCurrent => 'Current';

  @override
  String get coachHistoryByYou => 'You';

  @override
  String get coachHistoryByCoach => 'Your coach, approved by you';

  @override
  String get coachHistoryByInterview => 'From your interview';

  @override
  String get coachHistoryRestore => 'Restore';

  @override
  String coachHistoryRestored(int version) {
    return 'Restored as version $version';
  }

  @override
  String get coachHistoryFirst => 'Where this section started.';

  @override
  String get coachHistoryNoTextChange => 'The text didn\'t change.';

  @override
  String coachHistoryTitleChange(String before, String after) {
    return 'Title: $before → $after';
  }

  @override
  String coachHistoryUnchanged(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count lines unchanged',
      one: '1 line unchanged',
    );
    return '$_temp0';
  }

  @override
  String get coachHistoryAdded => 'Added:';

  @override
  String get coachHistoryRemoved => 'Removed:';

  @override
  String get cancel => 'Cancel';

  @override
  String get coachAddSection => 'Add a section of your own';

  @override
  String get coachAddSectionTitle => 'New section';

  @override
  String get coachAddSectionAdd => 'Add';

  @override
  String get coachSectionDelete => 'Delete section';

  @override
  String coachSectionDeleteBody(String title) {
    return 'This deletes “$title” and its history for good.';
  }

  @override
  String get coachSectionDeleteConfirm => 'Delete';

  @override
  String get coachSectionClear => 'Clear and start again';

  @override
  String coachSectionClearBody(String title) {
    return 'This empties “$title” and makes it a draft, ready for a fresh interview, and its checklist starts again. The current text stays in History, so you can bring it back.';
  }

  @override
  String get coachSectionClearConfirm => 'Clear';

  @override
  String get coachSectionCleared => 'Cleared. The old text is in History.';

  @override
  String get coachSectionChangeTasks => 'Change tasks';

  @override
  String get coachSectionChangeDates => 'Change dates';

  @override
  String get coachDatesFrom => 'First day';

  @override
  String get coachDatesTo => 'Last day';

  @override
  String get coachDatesNotSet => 'Not set';

  @override
  String get coachDatesPickFrom => 'Choose the first day';

  @override
  String get coachDatesPickTo => 'Choose the last day';

  @override
  String get coachDatesClearFrom => 'Clear the first day';

  @override
  String get coachDatesClearTo => 'Clear the last day';

  @override
  String get coachDatesOrder => 'The first day is after the last day.';

  @override
  String get coverageHeading => 'Checklist';

  @override
  String get coverageAddItem => 'Add item';

  @override
  String get coverageAddItemTitle => 'Add a checklist item';

  @override
  String get coverageItemLabel => 'What should this section cover?';

  @override
  String get coverageItemHint =>
      'A hint for yourself and the interview (optional)';

  @override
  String get coverageItemCore => 'Must-have';

  @override
  String get coverageItemCoreHint => 'The section isn\'t complete without it';

  @override
  String get coverageNoItems =>
      'This section has no checklist yet. Add the things it should cover.';

  @override
  String get coverageCantLoad => 'The checklist couldn\'t be loaded.';

  @override
  String get coverageCovered => 'Covered';

  @override
  String get coveragePartial => 'Partly covered';

  @override
  String get coverageSkipped => 'Skipped';

  @override
  String get coverageNotRelevant => 'Not relevant';

  @override
  String get coverageNotCovered => 'Not yet covered';

  @override
  String get coverageCore1 => 'Core';

  @override
  String get coverageUseful => 'Nice to have';

  @override
  String get coverageNote => 'Note (optional)';

  @override
  String get coverageSave => 'Save';

  @override
  String get coverageRemoveItem => 'Remove item';

  @override
  String get coverageDueForReview => 'Due for review';

  @override
  String coverageDueForReviewBody(int days) {
    return 'This section hasn\'t changed in over $days days. Check it\'s still right, and update anything that has changed.';
  }

  @override
  String coveragePercent(int percent) {
    return '$percent% covered';
  }

  @override
  String coverageCore(int covered, int total) {
    return '$covered of $total must-haves';
  }

  @override
  String profileCoverage(int percent) {
    return 'Your coach knows $percent% of what it needs';
  }

  @override
  String get trainActive => 'Active';

  @override
  String get trainAddSet => 'Add set';

  @override
  String get trainAllSetsDone => 'All sets done';

  @override
  String get trainDoAgain => 'Do again';

  @override
  String trainGoToExercise(String name) {
    return 'Next: $name';
  }

  @override
  String trainSaveSetN(int number) {
    return 'Save set $number';
  }

  @override
  String get trainSetSaved => 'Set saved';

  @override
  String get trainBackToSession => 'Back to the session';

  @override
  String get trainBeatLastVolume => 'Past last time’s volume';

  @override
  String get trainBeatLastWeek => 'You beat last week’s volume';

  @override
  String get trainShortOfLastWeek => 'Short of last week’s volume';

  @override
  String get trainBlockComplete => 'That was the last session of the block.';

  @override
  String get trainBlockCompleteLabel => 'Block complete';

  @override
  String trainBlockCompleteBody(String block) {
    return 'Every session of $block is done. Copy it to start the next block.';
  }

  @override
  String get trainByExercise => 'By exercise vs last time';

  @override
  String get trainColumnSet => 'Set';

  @override
  String get trainColumnLastWeek => 'Last week';

  @override
  String get trainColumnToday => 'Today';

  @override
  String get trainColumnChange => '± kg';

  @override
  String get trainDecreaseReps => 'Decrease reps';

  @override
  String get trainIncreaseReps => 'Increase reps';

  @override
  String trainDecreaseWeight(String step) {
    return 'Decrease weight by $step kg';
  }

  @override
  String trainIncreaseWeight(String step) {
    return 'Increase weight by $step kg';
  }

  @override
  String get trainDone => 'Done';

  @override
  String get trainDropSet => 'Drop set';

  @override
  String get trainWarmUp => 'Warm-up';

  @override
  String get trainWorkingSet => 'Working';

  @override
  String get trainDuration => 'Duration';

  @override
  String get trainSets => 'Sets';

  @override
  String get trainFinish => 'Finish';

  @override
  String get trainFinishTitle => 'Finish this session?';

  @override
  String trainFinishBody(int left) {
    String _temp0 = intl.Intl.pluralLogic(
      left,
      locale: localeName,
      other: '$left sets still to do are left out.',
      one: '1 set still to do is left out.',
    );
    return '$_temp0 You can edit the session afterwards.';
  }

  @override
  String trainFinishAllDone(int done) {
    return 'All $done sets are done.';
  }

  @override
  String get trainKg => 'kg';

  @override
  String get trainLogByVoice => 'Log a set by voice';

  @override
  String get trainVoiceLater =>
      'Logging sets by voice arrives with the type-or-talk bar.';

  @override
  String get trainMinimise => 'Back to Train; the session keeps going';

  @override
  String get trainNext => 'Next';

  @override
  String get trainPrevious => 'Previous';

  @override
  String trainSetN(int number) {
    return 'Set $number';
  }

  @override
  String get trainNextSession => 'Next session';

  @override
  String get trainChooseSession => 'Choose another session';

  @override
  String get trainChooseSessionTitle => 'Which session?';

  @override
  String get trainNextUp => 'Next up';

  @override
  String get trainNoBlock => 'No block yet';

  @override
  String get trainNoBlockBody =>
      'Build a block of sessions to train from, or import your gym log.';

  @override
  String get trainNoHistory => 'No history yet';

  @override
  String get trainNotificationTitle => 'Relentless · Rest done';

  @override
  String trainNotificationBody(String next, String exercise) {
    return 'Set $next · $exercise';
  }

  @override
  String get trainNow => 'Now';

  @override
  String trainBeatLastTimeReps(int reps, String volume) {
    String _temp0 = intl.Intl.pluralLogic(
      reps,
      locale: localeName,
      other: '$reps reps beat last time',
      one: '1 rep beats last time',
    );
    return '$_temp0 ($volume kg)';
  }

  @override
  String trainBeatLastTimeDone(String volume) {
    return 'Last time beaten ($volume kg). Every rep adds';
  }

  @override
  String trainNowSuggested(String set) {
    return 'Now · target $set';
  }

  @override
  String get trainReps => 'reps';

  @override
  String get trainWeight => 'Weight';

  @override
  String get trainRestDone => 'Rest done';

  @override
  String get trainRestDoneSemantics => 'Rest done. Time for the next set.';

  @override
  String get trainRestGo => 'Go';

  @override
  String get trainRestLabel => 'Rest';

  @override
  String get trainRestMinus15 => '−15 s';

  @override
  String get trainRestPlus15 => '+15 s';

  @override
  String get trainRestPlus30 => '+30 s';

  @override
  String get trainRestSkip => 'Skip';

  @override
  String trainRestComplete(int seconds) {
    return '$seconds s complete';
  }

  @override
  String trainRestSemantics(String time) {
    return 'Rest timer, $time left. Tap for more time or to skip.';
  }

  @override
  String get trainResume => 'Back to the session';

  @override
  String get trainUnderWay => 'Session under way';

  @override
  String get trainUnderWayBody => 'Pick up where you left off.';

  @override
  String get trainSessionComplete => 'Session complete';

  @override
  String get trainShare => 'Share';

  @override
  String get trainStartNextSet => 'Start the next set';

  @override
  String get trainSuggested => 'target';

  @override
  String get trainRestAfterSet => 'Rest after this set';

  @override
  String get trainTapToType => 'Tap to type a number';

  @override
  String get trainUseNumber => 'Use';

  @override
  String get trainVolumeToBeat => 'Volume to beat';

  @override
  String get trainRuleAsShown => 'As shown';

  @override
  String get trainRuleAsShownHint => 'The weight on the stack, bar or plates';

  @override
  String get trainRuleDumbbellPair => 'Pair of dumbbells';

  @override
  String get trainRuleDumbbellPairHint =>
      'Enter one dumbbell · 15 kg each counts 30 kg';

  @override
  String get trainRuleEachSide => 'Each side, both sides';

  @override
  String get trainRuleEachSideHint =>
      'Enter one leg or arm · both are added together';

  @override
  String get trainRuleBodyweightMinus => 'Bodyweight minus assist';

  @override
  String get trainRuleBodyweightMinusHint =>
      'Enter the offset · e.g. offset pull-ups';

  @override
  String get trainRuleBodyweightPlus => 'Bodyweight plus added';

  @override
  String get trainRuleBodyweightPlusHint =>
      'Enter the belt or vest weight · e.g. weighted dips';

  @override
  String get trainRuleBasePlus => 'Fixed base plus added';

  @override
  String get trainRuleBasePlusHint =>
      'e.g. hamstring bends, 50 kg base + what you add';

  @override
  String get trainUnitAsShown => 'kg · as shown';

  @override
  String get trainUnitEach => 'kg each';

  @override
  String get trainUnitEachSide => 'kg each side';

  @override
  String get trainUnitAssist => 'kg assist';

  @override
  String get trainUnitAdded => 'kg added';

  @override
  String trainCounts(String unit, String load) {
    return '$unit · counts $load kg';
  }

  @override
  String trainAheadOfLast(String session, String volume) {
    return 'ahead of last $session for the same sets ($volume kg)';
  }

  @override
  String trainBehindLast(String session, String volume) {
    return 'behind last $session for the same sets ($volume kg)';
  }

  @override
  String trainBeatIt(String set) {
    return 'Beat it: last week $set';
  }

  @override
  String trainChipDoneSemantics(String exercise, int done, String change) {
    return '$exercise, all $done sets done, $change on last time';
  }

  @override
  String trainSetFeedback(int number, String today, String last) {
    return 'Set $number · $today vs $last last time';
  }

  @override
  String trainSetFeedbackFirst(int number, String today) {
    return 'Set $number · $today · nothing to compare yet';
  }

  @override
  String trainChipSemantics(String exercise, int done, int planned) {
    return '$exercise, $done of $planned sets done';
  }

  @override
  String trainCompleteSet(int number) {
    return 'Complete set $number';
  }

  @override
  String trainKcal(int kcal) {
    return '$kcal kcal';
  }

  @override
  String trainKcalFromWatch(int kcal) {
    return '$kcal active kcal added to today’s energy balance · from your watch';
  }

  @override
  String trainKcalFromCoach(int kcal) {
    return '$kcal active kcal added to today’s energy balance · estimated by your coach from your sets';
  }

  @override
  String trainKcalLearned(int kcal) {
    return '$kcal active kcal added to today’s energy balance · estimated from your past sessions';
  }

  @override
  String trainKcalEstimated(int kcal) {
    return '$kcal active kcal added to today’s energy balance · estimated';
  }

  @override
  String trainLastSession(String session, String volume) {
    return 'Last $session: $volume kg';
  }

  @override
  String trainLastSessionWeek(String session, int week, String volume) {
    return 'Last $session (week $week): $volume kg';
  }

  @override
  String trainLastVolume(String volume) {
    return 'last $volume kg';
  }

  @override
  String trainLastWeekSets(String sets) {
    return 'Last week: $sets';
  }

  @override
  String trainMinutes(int minutes) {
    return '$minutes min';
  }

  @override
  String trainNextDetail(String block, int exercises, int sets) {
    return '$block · $exercises exercises · $sets sets';
  }

  @override
  String trainOfLast(String volume, String session) {
    return '/ $volume kg last $session';
  }

  @override
  String trainProgressSemantics(int percent) {
    return '$percent% of last time’s volume';
  }

  @override
  String trainRecordE1rm(String exercise, String set, String load) {
    return '$exercise · $set · best est. 1RM $load kg';
  }

  @override
  String trainRecordExerciseVolume(String exercise, String volume) {
    return '$exercise · most volume in a session, $volume kg';
  }

  @override
  String trainRecordHeaviest(String exercise, String load) {
    return '$exercise · heaviest yet, $load kg';
  }

  @override
  String trainRecordReps(String exercise, String set, String load) {
    return '$exercise · $set · most reps at $load kg';
  }

  @override
  String trainRecordSessionVolume(String session, String volume) {
    return '$session · most volume in a session, $volume kg';
  }

  @override
  String trainRecords(int count) {
    return 'Personal records · $count';
  }

  @override
  String trainRepRange(int min, int max) {
    return '$min–$max reps';
  }

  @override
  String trainRestSeconds(int seconds) {
    return 'rest $seconds s';
  }

  @override
  String trainSameSets(String percent) {
    return '$percent same sets';
  }

  @override
  String trainSessionTitle(String session, int week) {
    return '$session · Week $week';
  }

  @override
  String trainWeekSession(int week, String session) {
    return 'Week $week · $session';
  }

  @override
  String trainSetDoneSemantics(int number, String today, String last) {
    return 'Set $number done, $today. Last week $last. Tap to change it.';
  }

  @override
  String trainSetToDoSemantics(int number, String today) {
    return 'Set $number, to do, target $today. Tap to do it now.';
  }

  @override
  String trainSetLabel(String label) {
    return 'Set $label';
  }

  @override
  String trainSetsOf(int done, int planned) {
    return '$done of $planned sets';
  }

  @override
  String trainStart(String session) {
    return 'Start $session';
  }

  @override
  String trainUpNext(String exercise) {
    return 'Up next · $exercise';
  }

  @override
  String get trainAddExercise => 'Add an exercise';

  @override
  String get trainAddFromLibrary => 'Add exercise from library';

  @override
  String get trainStartFromSplit => 'Start from a split';

  @override
  String get trainStartFromSplitHint =>
      'Pick a standard split to fill in the sessions and exercises. You can change anything before you save.';

  @override
  String get trainStartFromScratch => 'Start from scratch';

  @override
  String get trainChooseDifferentSplit => 'Choose a different start';

  @override
  String trainSplitSessions(int count, String names) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count sessions',
      one: '1 session',
    );
    return '$_temp0 · $names';
  }

  @override
  String get trainAddsToLibrary => 'Adds it to your library';

  @override
  String trainAddNamedExercise(String name) {
    return 'Add “$name” as a new exercise';
  }

  @override
  String get trainAddNamedExerciseHint =>
      'Set its muscles, equipment and how the weight is counted';

  @override
  String get trainAddSession => 'Add a session';

  @override
  String get trainBaseLoad => 'Fixed base';

  @override
  String get trainBiggerStep => 'Bigger step';

  @override
  String get trainSmallerStep => 'Smaller step';

  @override
  String get trainBlockName => 'Block name';

  @override
  String get trainBodyweightExample =>
      'Counted at 100 kg bodyweight here; sets use your weigh-in for the day.';

  @override
  String get trainBuildBlock => 'Build a block';

  @override
  String get trainCheck => 'Check';

  @override
  String get trainCopiedFrom => 'Copied from another of your blocks';

  @override
  String trainCopiedFromBlock(String name) {
    return 'Copied from $name';
  }

  @override
  String get trainCopyAsNewBlock => 'Copy as new block';

  @override
  String get trainCopyOneOfYourBlocks => 'Copy one of your blocks';

  @override
  String get trainCopyOneOfYourBlocksHint =>
      'Run a block again with small changes. The copy keeps its sessions, exercises and sets, and starts fresh.';

  @override
  String trainBlockCardDetail(int weeks, String status) {
    String _temp0 = intl.Intl.pluralLogic(
      weeks,
      locale: localeName,
      other: '$weeks weeks',
      one: '1 week',
    );
    return '$_temp0 · $status';
  }

  @override
  String get trainBlockStatusRunning => 'running';

  @override
  String get trainBlockStatusPlanned => 'planned';

  @override
  String trainBlockStatusFinished(String date) {
    return 'finished $date';
  }

  @override
  String get trainStartNow => 'Start it now';

  @override
  String trainStartNowOn(String name) {
    return 'Ends $name today. Its logged sessions stay.';
  }

  @override
  String trainStartNowOff(String name) {
    return 'Saved as planned. $name carries on.';
  }

  @override
  String get trainCountsLabel => 'counts';

  @override
  String get trainDefaultRest => 'Default rest';

  @override
  String get trainDragToReorder => 'Drag to reorder';

  @override
  String get trainDuplicateSession => 'Duplicate this session';

  @override
  String get trainEditBlock => 'Edit block';

  @override
  String get trainEditExercise => 'Edit exercise';

  @override
  String get trainEditThisBlock => 'Edit this block';

  @override
  String get trainCopyBlock => 'Copy it for the next block';

  @override
  String get trainEquipment => 'Equipment';

  @override
  String get trainEquipmentBarbell => 'Barbell';

  @override
  String get trainEquipmentBodyweight => 'Bodyweight';

  @override
  String get trainEquipmentCable => 'Cable';

  @override
  String get trainEquipmentDumbbell => 'Dumbbell';

  @override
  String get trainEquipmentMachine => 'Machine';

  @override
  String get trainEquipmentOther => 'Other';

  @override
  String get trainEquipmentSmith => 'Smith';

  @override
  String get trainExerciseName => 'Name';

  @override
  String get trainExercises => 'Exercises';

  @override
  String get trainFewerReps => 'Fewer reps';

  @override
  String get trainMoreReps => 'More reps';

  @override
  String get trainFewerSets => 'Fewer sets';

  @override
  String get trainMoreSets => 'More sets';

  @override
  String get trainFewerWeeks => 'Fewer weeks';

  @override
  String get trainMoreWeeks => 'More weeks';

  @override
  String get trainHowCounted => 'How weight is counted';

  @override
  String get trainHowSetLooks => 'How a set will look';

  @override
  String get trainLessRest => 'Less rest';

  @override
  String get trainMoreRest => 'More rest';

  @override
  String get trainMuscles => 'Muscles';

  @override
  String get trainMusclesHint =>
      'Tap once for a muscle it mainly works, twice for one it also works, again to clear.';

  @override
  String get trainNameNeeded => 'Give the exercise a name.';

  @override
  String get trainNewBlock => 'New block';

  @override
  String get trainNewBlockName => 'New block';

  @override
  String get trainNewExercise => 'New exercise';

  @override
  String get trainNoExercises => 'No exercises match.';

  @override
  String get trainNoMuscles => 'No muscles yet';

  @override
  String get trainNotes => 'Notes';

  @override
  String get trainPrimary => 'main';

  @override
  String get trainSecondary => 'also';

  @override
  String get trainRecountTitle => 'Recount past sets?';

  @override
  String get trainRecountBody =>
      'The weight rule has changed. Recount the sets you’ve already logged under the new rule, or keep them as they were counted?';

  @override
  String get trainRecountNo => 'Keep as counted';

  @override
  String get trainRecountYes => 'Recount';

  @override
  String get trainRemove => 'Remove';

  @override
  String get trainRemoveTitle => 'Remove this exercise?';

  @override
  String get trainRemoveBody =>
      'If you’ve logged it, it’s archived instead, so your history and reports stay as they are.';

  @override
  String get trainRemoveSession => 'Remove this session';

  @override
  String get trainRenameSession => 'Rename this session';

  @override
  String get trainRepsFrom => 'Reps from';

  @override
  String get trainRepsTo => 'Reps to';

  @override
  String get trainRest => 'Rest';

  @override
  String get trainRestDefault => 'the exercise’s rest';

  @override
  String get trainReview => 'Review';

  @override
  String get trainSaveExercise => 'Save exercise';

  @override
  String get trainSearchExercises => 'Search exercises';

  @override
  String get trainSeconds15 => '15 s steps';

  @override
  String get trainSetsRange => 'Sets (1–6)';

  @override
  String get trainSetsUnit => 'sets';

  @override
  String get trainWeeks => 'Weeks';

  @override
  String get trainWeeksUnit => 'weeks';

  @override
  String get trainWeightStep => 'Weight step';

  @override
  String trainAllCount(int count) {
    return 'All · $count';
  }

  @override
  String trainExerciseCopyOf(String name) {
    return 'A copy of $name, with its muscles and settings. Give it its own name.';
  }

  @override
  String get trainCopyAsNew => 'Copy as new exercise';

  @override
  String trainCountsAs(String rule) {
    return 'Weight counts $rule';
  }

  @override
  String trainItemSummary(int sets, int min, int max, int rest) {
    return '$sets sets · $min–$max reps · rest $rest s';
  }

  @override
  String trainSaveBlock(int sessions, int weeks) {
    return 'Save block · $sessions sessions × $weeks weeks';
  }

  @override
  String trainSessionN(int number) {
    return 'Session $number';
  }

  @override
  String trainSessionOptions(String session) {
    return '$session: rename, duplicate or remove';
  }

  @override
  String trainStepKg(String step) {
    return 'step $step kg';
  }

  @override
  String trainToReview(int count) {
    return '$count exercises are proposals. Check their muscles, rule and step once.';
  }

  @override
  String get trainBlockGrid => 'Block grid';

  @override
  String get trainGridSubtitle => 'Volume (kg) · % vs the previous week';

  @override
  String get trainColumnExercise => 'Exercise';

  @override
  String get trainBlockTotal => 'Block total';

  @override
  String get trainNotDone => 'not done';

  @override
  String get trainGridLegend =>
      '▲ up on the previous week · ▼ down · week 1 compares with the last block. Scroll sideways for later weeks; tap a session for its exercises.';

  @override
  String get trainReports => 'Reports';

  @override
  String get trainByExerciseTab => 'Exercise';

  @override
  String get trainByMuscleTab => 'Muscles';

  @override
  String get trainBySessionTab => 'Sessions';

  @override
  String get trainExercise => 'Exercise';

  @override
  String get trainOverTime => 'Over time';

  @override
  String get trainE1rm => 'Est. 1RM';

  @override
  String get trainVolume => 'Volume';

  @override
  String get trainHeaviest => 'Heaviest';

  @override
  String get trainBestE1rm => 'Best est. 1RM';

  @override
  String get trainBestVolume => 'Most volume in a session';

  @override
  String get trainHistory => 'History';

  @override
  String get trainByGroup => 'By group';

  @override
  String get trainByMuscle => 'By muscle';

  @override
  String get trainBodyMap => 'Body map';

  @override
  String get trainBodyMapEmpty => 'Body map: no training in these weeks';

  @override
  String get trainWeeklyAverage => 'Weekly average';

  @override
  String get trainBlockVolumeLabel => 'Block volume';

  @override
  String get trainStalls => 'Stalls';

  @override
  String trainWeekShort(int week) {
    return 'Wk $week';
  }

  @override
  String trainSessionsOf(int done, int planned) {
    return '$done of $planned';
  }

  @override
  String trainBlockVolume(String volume) {
    return 'Block volume so far: $volume kg';
  }

  @override
  String trainBlockAgainst(String volume, String previous, String percent) {
    return 'Block volume $volume kg against $previous kg last block ($percent)';
  }

  @override
  String trainLiveProgress(int percent) {
    return 'live · $percent%';
  }

  @override
  String trainChartSemantics(int count) {
    return 'Estimated one-rep max and volume over $count sessions';
  }

  @override
  String trainBodyMapSemantics(String muscles) {
    return 'Body map. Most work: $muscles';
  }

  @override
  String trainSetsAndVolume(String sets, String volume) {
    return '$sets sets · $volume kg';
  }

  @override
  String trainSecondaryNote(String percent) {
    return 'Main muscles count fully; muscles it also works count $percent%.';
  }

  @override
  String trainNoStalls(int weeks) {
    return 'Nothing has gone $weeks weeks without a new best.';
  }

  @override
  String get trainThisBlock => 'This block';

  @override
  String trainBlockWeekOf(int week, int weeks) {
    return 'Week $week of $weeks';
  }

  @override
  String trainOfSessions(int planned) {
    return 'of $planned sessions';
  }

  @override
  String trainBlockPercentDone(int percent) {
    return '$percent% done';
  }

  @override
  String trainWeekSessions(int week, int done, int planned) {
    return 'Wk $week · $done/$planned';
  }

  @override
  String trainBlockProgressSemantics(
    int done,
    int planned,
    int week,
    int weeks,
  ) {
    return '$done of $planned sessions done, week $week of $weeks';
  }

  @override
  String get trainPerSession => 'Per session';

  @override
  String trainBlockSoFar(int percent, String block, String volume) {
    return 'So far $percent% of $block\'s $volume kg';
  }

  @override
  String trainAgainstBlockShort(String block) {
    return 'against $block';
  }

  @override
  String get trainSessionsByWeek => 'Sessions by week';

  @override
  String get trainSessionsByWeekNote =>
      'Volume in kg. ▲ ▼ compare with the same session the week before; week 1 with the last block.';

  @override
  String get trainWeekTotal => 'Total';

  @override
  String trainWeekNotDone(int week) {
    return 'week $week not done';
  }

  @override
  String trainWeekVolume(int week, String volume, String change) {
    return 'week $week $volume kg $change';
  }

  @override
  String get trainWeekToDo => 'to do';

  @override
  String get trainWeekMissed => 'missed';

  @override
  String get trainOpenBlockGrid => 'Open the block grid';

  @override
  String trainStallsNote(int weeks) {
    return 'No new best est. 1RM or volume for $weeks weeks or more. Longest first.';
  }

  @override
  String trainStallWeeks(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count weeks',
      one: '1 week',
    );
    return '$_temp0';
  }

  @override
  String get trainStallBest => 'Best';

  @override
  String get trainStallLatest => 'Latest';

  @override
  String trainStallSetDetail(String e1rm, String date) {
    return 'Est. 1RM $e1rm kg · $date';
  }

  @override
  String get trainStallTarget => 'Target to beat your best: ';

  @override
  String trainStallTargetSet(String load, int reps) {
    return '$load kg × $reps';
  }

  @override
  String get trainSeeHistory => 'See history';

  @override
  String get trainAskCoach => 'Ask the coach';

  @override
  String trainStallQuestion(
    String exercise,
    int weeks,
    String best,
    String latest,
  ) {
    return 'My $exercise hasn\'t had a new best for $weeks weeks. My best is $best and my latest is $latest. What should I try?';
  }

  @override
  String get trainImproving => 'New best in the latest week';

  @override
  String trainStalledFor(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'No new best for $count weeks',
      one: 'No new best for 1 week',
    );
    return '$_temp0';
  }

  @override
  String get trainMostRepsLabel => 'Most reps at a weight';

  @override
  String get trainShowBy => 'Show by';

  @override
  String get trainPeriod => 'Period';

  @override
  String trainWeeksShort(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count wks',
      one: '1 wk',
    );
    return '$_temp0';
  }

  @override
  String get trainWeeklyAverageNote =>
      'Sets and kg in an average week, busiest first.';

  @override
  String get trainRecentlyUsed => 'In your blocks';

  @override
  String get trainMerge => 'Merge into another';

  @override
  String get trainMergeTitle => 'Merge these exercises?';

  @override
  String trainMergeInto(String exercise) {
    return 'Merge $exercise into…';
  }

  @override
  String trainMergeBody(String from, String into) {
    return '$from becomes an alias of $into, its history moves there, and it’s archived.';
  }

  @override
  String get interviewStart => 'Interview me';

  @override
  String get interviewResume => 'Carry on with the interview';

  @override
  String get interviewCardTitle => 'Let your coach interview you';

  @override
  String get interviewCardBody =>
      'A few quick questions, one at a time, and skip anything you like. Your coach writes the section from your answers and saves it, and you can change it any time.';

  @override
  String get interviewCardBodyMore =>
      'Answer a few more questions to fill the gaps, or to bring it up to date.';

  @override
  String get interviewAboutItem => 'Interview me about this';

  @override
  String interviewTitle(String section) {
    return 'Interview: $section';
  }

  @override
  String interviewFocusTitle(String item) {
    return 'Just: $item';
  }

  @override
  String get interviewStarting =>
      'Your coach is getting the first question ready.';

  @override
  String get interviewThinking => 'Thinking about your answer';

  @override
  String get interviewNext => 'Next';

  @override
  String get interviewSkip => 'Skip this question';

  @override
  String get interviewNotRelevant => 'Not relevant';

  @override
  String get interviewEnough => 'That\'s enough';

  @override
  String get interviewBack => 'Back';

  @override
  String get interviewPause => 'Pause';

  @override
  String get interviewPaused => 'Paused. Pick it up any time from Your coach.';

  @override
  String get interviewDraftNow => 'Finish and save now';

  @override
  String get interviewDiscard => 'Throw this interview away';

  @override
  String get interviewFollowUp => 'Follow-up';

  @override
  String get interviewOptional => 'Optional';

  @override
  String interviewWhy(String why) {
    return 'Why: $why';
  }

  @override
  String get interviewYes => 'Yes';

  @override
  String get interviewNo => 'No';

  @override
  String get interviewAddDetail => 'Add detail (optional)';

  @override
  String get interviewYourAnswer => 'Your answer';

  @override
  String get interviewFrom => 'From';

  @override
  String get interviewTo => 'To';

  @override
  String get interviewPickDate => 'Pick a date';

  @override
  String get interviewAddRow => 'Add another';

  @override
  String get interviewRemoveRow => 'Remove';

  @override
  String get interviewListNone => 'None';

  @override
  String get interviewListEmptyHint =>
      'Nothing to list? Leave it empty and tap Next.';

  @override
  String get interviewDoneTitle => 'That\'s everything for now';

  @override
  String get interviewDoneBody =>
      'Your coach has what it needs, but saving the section didn\'t work. Try again.';

  @override
  String get interviewDraftIt => 'Save to my coach';

  @override
  String get interviewDrafting => 'Writing up your section and saving it';

  @override
  String get interviewReviewTitle => 'Check your draft';

  @override
  String get interviewReviewBody =>
      'Edit anything that isn\'t right. Nothing is saved until you tap Save.';

  @override
  String get interviewCovered => 'Covered';

  @override
  String get interviewMissing => 'Still missing';

  @override
  String get interviewTargets => 'Targets it suggests';

  @override
  String get interviewTargetsBody =>
      'Ticked targets are added for you to confirm.';

  @override
  String get interviewActivate => 'Use this section for coaching now';

  @override
  String get interviewSave => 'Save to section';

  @override
  String interviewSaved(String section) {
    return 'Saved to $section';
  }

  @override
  String interviewSavedTitle(String section) {
    return 'Saved to $section';
  }

  @override
  String get interviewSavedBody =>
      'Your coach is using it now. Read or change it any time from the section, and bring back an earlier version from its History.';

  @override
  String get interviewStillOpen => 'Still open';

  @override
  String get interviewStillOpenBody =>
      'Your coach stopped before covering these. Keep going to answer them now, or come back to them later.';

  @override
  String get interviewKeepGoing => 'Keep going';

  @override
  String get interviewDoneForNow => 'Done for now';

  @override
  String get interviewDone => 'Done';

  @override
  String interviewAnswered(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count answers so far',
      one: '1 answer so far',
    );
    return '$_temp0';
  }

  @override
  String get interviewOpenHeading => 'Interviews in progress';

  @override
  String get interviewPausedLabel => 'Paused';

  @override
  String get interviewReviewLabel => 'Draft ready';

  @override
  String get interviewActiveLabel => 'In progress';

  @override
  String get uploadAction => 'Upload or paste';

  @override
  String get uploadTitle => 'Upload to your coach';

  @override
  String get uploadIntro =>
      'Paste notes, or choose a plan or a letter. Your coach sorts it into your sections for you to check. Nothing changes in a section until you accept it, and what you upload isn\'t kept.';

  @override
  String get uploadPasteLabel => 'Paste text';

  @override
  String get uploadSend => 'Sort it into my sections';

  @override
  String get uploadReading => 'Reading it. This can take up to a minute.';

  @override
  String get uploadNothing =>
      'Your coach didn\'t find anything for your sections in that.';

  @override
  String uploadUnmapped(String what) {
    return 'Left out: $what';
  }

  @override
  String get uploadReviewTitle => 'What your coach found';

  @override
  String get uploadAppend => 'Add to the section';

  @override
  String get uploadReplace => 'Replace the section\'s text';

  @override
  String get uploadAccept => 'Accept';

  @override
  String get uploadDismiss => 'Leave out';

  @override
  String get uploadApplied => 'Added';

  @override
  String get uploadDismissed => 'Left out';

  @override
  String uploadCovers(String items) {
    return 'Covers: $items';
  }

  @override
  String get uploadFillGaps => 'Interview me about the gaps';

  @override
  String get uploadPending => 'Upload waiting for review';

  @override
  String get targetsHeading => 'Targets';

  @override
  String get targetsNone =>
      'No targets yet. Ask your coach which ones this section implies, or add your own.';

  @override
  String get targetsSuggest => 'Suggest targets';

  @override
  String get targetsSuggesting => 'Looking for targets';

  @override
  String get targetsNoneFound =>
      'Your coach found no new targets in this section.';

  @override
  String get targetsAdd => 'Add a target';

  @override
  String get targetProposed => 'Suggested';

  @override
  String get targetConfirmed => 'Confirmed';

  @override
  String get targetRejected => 'Rejected';

  @override
  String get targetRetired => 'Retired';

  @override
  String get targetSourceChanged =>
      'The section has changed since. Check this still fits.';

  @override
  String get targetConfirm => 'Confirm';

  @override
  String get targetReject => 'Reject';

  @override
  String get targetRetire => 'Retire';

  @override
  String get targetDelete => 'Delete';

  @override
  String get targetEdit => 'Edit';

  @override
  String get targetName => 'What do you want to change?';

  @override
  String get targetComparator => 'Aim';

  @override
  String get targetAtLeast => 'At least';

  @override
  String get targetAtMost => 'At most';

  @override
  String get targetEqual => 'Exactly';

  @override
  String get targetBetween => 'Between';

  @override
  String get targetValue => 'Target';

  @override
  String get targetValueHigh => 'Up to';

  @override
  String get targetUnit => 'Unit';

  @override
  String get targetCadence => 'How often';

  @override
  String get targetDaily => 'Every day';

  @override
  String get targetWeekly => 'Every week';

  @override
  String get targetByDate => 'By when';

  @override
  String get targetOngoing => 'Ongoing';

  @override
  String get targetDueDate => 'By when';

  @override
  String get targetSave => 'Save';

  @override
  String get targetHistory => 'History';

  @override
  String get refreshHeading => 'Worth a look';

  @override
  String get uploadChooseFile => 'Choose a file';

  @override
  String get uploadFileHint => 'PDF, Word, Markdown or text, up to 10 MB';

  @override
  String get uploadFileTooBig =>
      'That file is over 10 MB. Try a smaller one, or paste the part that matters.';

  @override
  String get uploadFileType => 'Choose a PDF, Word, Markdown or text file.';

  @override
  String get uploadOr => 'or';

  @override
  String get logToday => 'Today';

  @override
  String get logYesterday => 'Yesterday';

  @override
  String get logComposerHint => 'Tell me what you ate, drank or did';

  @override
  String get logSend => 'Send';

  @override
  String logDayChipSemantics(String day) {
    return 'Logging to $day. Change the day';
  }

  @override
  String get logPickDayHelp => 'Log to which day?';

  @override
  String get logCoachLabel => 'Coach';

  @override
  String get logWelcome =>
      'What did you have, or do? Tell me in your own words, like \"two flat whites and a banana\" or \"weight 101.4\". Tap the date to log another day.';

  @override
  String get logThinking => 'Working on it…';

  @override
  String get logHandoff => 'Passing this on…';

  @override
  String get logCoachError =>
      'Sorry, something went wrong there and nothing was saved. Try again in a moment.';

  @override
  String get logUndo => 'Undo';

  @override
  String get logUndone => 'Undone';

  @override
  String get logUndoneLabel => 'Undone';

  @override
  String logLoggedFavourite(String name) {
    return 'Logged $name';
  }

  @override
  String get logEntrySaved => 'Entry saved';

  @override
  String get logEntryDeleted => 'Entry deleted';

  @override
  String get logConflictTitle => 'Keep later changes?';

  @override
  String get logConflictBody =>
      'Some of these entries were changed again afterwards:';

  @override
  String get logConflictKeep => 'Keep them';

  @override
  String get logConflictDiscard => 'Undo them too';

  @override
  String logKcal(String kcal) {
    return '$kcal kcal';
  }

  @override
  String logKcalBurned(String kcal) {
    return '$kcal kcal burned';
  }

  @override
  String logSteps(String steps) {
    return '$steps steps';
  }

  @override
  String logMinutes(String minutes) {
    return '$minutes min';
  }

  @override
  String get logKcalUnit => 'kcal';

  @override
  String get logPrecise => 'Precise';

  @override
  String get logEstimated => 'Estimated';

  @override
  String get logReconstructed => 'Filled in later';

  @override
  String get logEditEntry => 'Edit entry';

  @override
  String get logDescription => 'What it was';

  @override
  String get logEnergy => 'Energy';

  @override
  String get logActiveEnergy => 'Active energy';

  @override
  String get logValue => 'Value';

  @override
  String get logDate => 'Date';

  @override
  String get logGymSessionNote =>
      'A gym session from Train. Changing its date or time moves the session, and deleting it deletes the session until you restore it.';

  @override
  String get logTime => 'Time';

  @override
  String get logNoTime => 'No time';

  @override
  String get logClearTime => 'Clear the time';

  @override
  String get logAssumptions => 'Assumed';

  @override
  String get logSave => 'Save';

  @override
  String get logDeleteEntry => 'Delete entry';

  @override
  String get logNoReply =>
      'This one didn\'t get a reply, so nothing from it was saved.';

  @override
  String get logRemoveFailed => 'Remove';

  @override
  String logClearFailed(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'Clear $count failed messages',
      one: 'Clear the failed message',
    );
    return '$_temp0';
  }

  @override
  String logMacroProtein(String grams) {
    return 'P $grams g';
  }

  @override
  String logMacroCarbs(String grams) {
    return 'C $grams g';
  }

  @override
  String logMacroFat(String grams) {
    return 'F $grams g';
  }

  @override
  String get logProcessedShowHint => 'Shows the details';

  @override
  String get logProcessedHideHint => 'Hides the details';

  @override
  String get logEditAction => 'Edit';

  @override
  String get logDeleteAction => 'Delete';

  @override
  String get logPickEntryToEdit => 'Which one?';

  @override
  String logDeleteProcessedTitle(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'Delete these $count entries?',
      one: 'Delete this entry?',
    );
    return '$_temp0';
  }

  @override
  String logEntriesDeleted(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count entries deleted',
      one: 'Entry deleted',
    );
    return '$_temp0';
  }

  @override
  String logDraftToReview(String title) {
    return '$title: to review';
  }

  @override
  String get logSkip => 'Skip';

  @override
  String get logSkipped => 'Skipped';

  @override
  String get logYes => 'Yes';

  @override
  String get logNo => 'No';

  @override
  String get logDone => 'Done';

  @override
  String get logPickDate => 'Pick a date';

  @override
  String get logPickDates => 'Pick the dates';

  @override
  String get logNumberHint => 'Number';

  @override
  String get logNumberNeeded => 'Enter a number';

  @override
  String logAtLeast(String min) {
    return 'At least $min';
  }

  @override
  String logAtMost(String max) {
    return 'At most $max';
  }

  @override
  String get logRangeBackwards =>
      'The first number can\'t be more than the second';

  @override
  String get logFrom => 'From';

  @override
  String get logTo => 'To';

  @override
  String get logSendAnswer => 'Send';

  @override
  String get logAnswerHint => 'Your answer';

  @override
  String get logConfirm => 'Confirm';

  @override
  String get logConfirmed => 'Confirmed';

  @override
  String get logCancelled => 'Cancelled';

  @override
  String logPreviewAddTo(String section) {
    return 'Add to $section:';
  }

  @override
  String logPreviewMore(int count) {
    return 'and $count more';
  }

  @override
  String get logActionAdded => 'Add';

  @override
  String get logActionChanged => 'Change';

  @override
  String get logActionRemoved => 'Remove';

  @override
  String get logActionRestored => 'Restore';

  @override
  String get logVoiceStart => 'Talk';

  @override
  String get logVoiceStop => 'Stop listening';

  @override
  String get logListening => 'Listening';

  @override
  String get logListeningHint => 'Go ahead, I\'m listening';

  @override
  String get logVoiceUnavailable =>
      'Relentless needs the microphone to hear you. Allow it in your phone\'s settings, or type instead.';

  @override
  String get logVoiceFailed =>
      'I didn\'t catch that. Try again, or type instead.';

  @override
  String logSeeDay(String day) {
    return 'Look at $day';
  }

  @override
  String get logSeeDayBody => 'Everything logged, with the day\'s totals';

  @override
  String logDayHistory(String day) {
    return 'History and undo for $day';
  }

  @override
  String get logDayHistoryBody =>
      'Every change made to the day, each one undoable';

  @override
  String get logAnotherDay => 'Log to a different day';

  @override
  String get logAnotherDayBody =>
      'Choose the day what you send next is saved to';

  @override
  String get historyAndUndo => 'History and undo';

  @override
  String get dayTitle => 'Day';

  @override
  String get dayPick => 'Pick a day';

  @override
  String get dayHistory => 'History';

  @override
  String get dayClose => 'Close the day';

  @override
  String get dayReopen => 'Reopen the day';

  @override
  String get dayClosedToast => 'Day closed';

  @override
  String get dayReopenedToast => 'Day reopened';

  @override
  String get dayPrevious => 'Day before';

  @override
  String get dayNext => 'Day after';

  @override
  String dayLogHere(String day) {
    return 'Log to $day';
  }

  @override
  String get dayTimeline => 'Timeline';

  @override
  String get entryClassIn => 'Calories in';

  @override
  String get entryClassOut => 'Calories out';

  @override
  String get entryClassEstimated => 'Estimated';

  @override
  String get entryClassOther => 'Other';

  @override
  String get entryKindMeal => 'food';

  @override
  String get entryKindSnack => 'snack';

  @override
  String get entryKindDrink => 'drink';

  @override
  String get entryKindAlcohol => 'alcohol';

  @override
  String get entryKindWorkout => 'workout';

  @override
  String get entryKindCardio => 'cardio';

  @override
  String get entryKindSteps => 'steps';

  @override
  String get entryKindActivity => 'activity';

  @override
  String get entryKindWeight => 'weight';

  @override
  String get entryKindWaist => 'waist';

  @override
  String get entryKindMeasurement => 'measurement';

  @override
  String get entryKindNote => 'note';

  @override
  String entryKindSemantics(String entryClass, String kind) {
    return '$entryClass, $kind';
  }

  @override
  String entryKindsMore(int count) {
    return '+$count';
  }

  @override
  String get dayFilterAll => 'All';

  @override
  String get dayFilterIn => 'In';

  @override
  String get dayFilterOut => 'Out';

  @override
  String get dayFilterEstimated => 'Estimated';

  @override
  String get dayFilterOther => 'Other';

  @override
  String dayFilterCount(String label, int count) {
    return '$label $count';
  }

  @override
  String get dayByTime => 'Show by time';

  @override
  String get dayByClass => 'Group by class';

  @override
  String dayGroupIn(String kcal) {
    return '$kcal kcal in';
  }

  @override
  String dayGroupOut(String kcal) {
    return '$kcal kcal out';
  }

  @override
  String dayGroupEstimated(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count estimated',
      one: '1 estimated',
    );
    return '$_temp0';
  }

  @override
  String dayGroupEntries(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count entries',
      one: '1 entry',
    );
    return '$_temp0';
  }

  @override
  String get dayNothingLogged => 'Nothing logged on this day yet.';

  @override
  String get dayDeleted => 'Deleted';

  @override
  String get dayRestore => 'Restore';

  @override
  String dayRestored(String name) {
    return 'Restored $name';
  }

  @override
  String get dayEaten => 'eaten';

  @override
  String get dayProtein => 'Protein';

  @override
  String get dayCarbs => 'Carbs';

  @override
  String get dayFat => 'Fat';

  @override
  String get dayActive => 'Active';

  @override
  String get daySteps => 'Steps';

  @override
  String dayGrams(String grams) {
    return '$grams g';
  }

  @override
  String get dayStatusOpen => 'Open';

  @override
  String get dayStatusClosed => 'Closed';

  @override
  String get dayStatusAutoClosed => 'Closed after the cut-off';

  @override
  String get dayStatusReconstructed => 'Filled in later';

  @override
  String get dayStatusUnlogged => 'Nothing logged';

  @override
  String historyTitle(String day) {
    return 'History, $day';
  }

  @override
  String get historyEmpty => 'No changes to this day yet.';

  @override
  String get historyRevert => 'Put this day back as it was at…';

  @override
  String get historyRevertPickTime => 'Back to how it was at';

  @override
  String get historyRevertNothing =>
      'Nothing to change: the day was already like this then.';

  @override
  String historyRevertTitle(String time) {
    return 'Put the day back as it was at $time?';
  }

  @override
  String get historyRevertApply => 'Put it back';

  @override
  String get historyReverted => 'Day put back';

  @override
  String get historyFromChat => 'From chat';

  @override
  String get historyFromForm => 'By hand';

  @override
  String get historyFromPhoto => 'From a photo';

  @override
  String get historyFromImport => 'From an import';

  @override
  String get historyFromBackfill => 'From a back-fill';

  @override
  String get historyFromEstimate => 'Backfilled estimate';

  @override
  String get historyFromSync => 'From your watch';

  @override
  String get historyFromCoach => 'From the coach';

  @override
  String get historyFromWorkout => 'From a workout';

  @override
  String get historyFromUndo => 'An undo';

  @override
  String get historyFromRevert => 'A put-back';

  @override
  String get logMore => 'More';

  @override
  String get draftsTitle => 'Drafts to review';

  @override
  String get draftsEmpty =>
      'Nothing waiting. When you fill in past days or import a file, the entries wait here for you to check before they\'re saved.';

  @override
  String draftsDays(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count days',
      one: '1 day',
    );
    return '$_temp0';
  }

  @override
  String draftsItems(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count items',
      one: '1 item',
    );
    return '$_temp0';
  }

  @override
  String get draftTitle => 'Draft';

  @override
  String get draftIntro =>
      'Check each day before it\'s saved. Leave out anything that\'s wrong, or tap an item to fix it.';

  @override
  String get draftProposal => 'Proposed';

  @override
  String get draftAccept => 'Accept';

  @override
  String get draftReject => 'Reject';

  @override
  String get draftAccepted => 'Accepted';

  @override
  String get draftRejected => 'Rejected';

  @override
  String get draftSaveDay => 'Save day';

  @override
  String get draftSaveAll => 'Save all days';

  @override
  String get draftDaySavedLabel => 'Saved';

  @override
  String draftDaySaved(String day) {
    return 'Saved $day';
  }

  @override
  String get draftSaved => 'Saved the draft';

  @override
  String get draftLeaveOut => 'Leave out';

  @override
  String get draftBringBack => 'Bring back';

  @override
  String get draftLeftOut => 'Left out';

  @override
  String get draftEditItem => 'Edit item';

  @override
  String get draftDiscard => 'Discard draft';

  @override
  String get draftDiscardTitle => 'Discard this draft?';

  @override
  String get draftDiscardBody =>
      'Days already saved stay saved. The rest is thrown away.';

  @override
  String get libraryTitle => 'Your library';

  @override
  String get libraryFoods => 'Foods';

  @override
  String get libraryMeals => 'Meals';

  @override
  String get libraryActivities => 'Activities';

  @override
  String get librarySuggestions => 'Suggestions';

  @override
  String get libraryAddFood => 'Add a food';

  @override
  String get libraryEditFood => 'Edit food';

  @override
  String get libraryAddMeal => 'Add a meal';

  @override
  String get libraryEditMeal => 'Edit meal';

  @override
  String get libraryAddActivity => 'Add an activity';

  @override
  String get libraryEditActivity => 'Edit activity';

  @override
  String get libraryNoFoods =>
      'No foods yet. Foods you save log with one tap, and scale to any amount without asking the coach.';

  @override
  String get libraryNoMeals =>
      'No meals yet. Save foods you eat together, like your usual breakfast, to log them in one tap.';

  @override
  String get libraryNoActivities =>
      'No activities yet. Save the things you do often, like a gym session or 18 holes, with their usual burn.';

  @override
  String get libraryNoSuggestions =>
      'Nothing to suggest yet. Things you log often show up here, ready to save.';

  @override
  String get librarySuggestionsIntro =>
      'You log these often. Save them to log with one tap next time.';

  @override
  String libraryTimes(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'Logged $count times',
      one: 'Logged once',
    );
    return '$_temp0';
  }

  @override
  String libraryTimesTogether(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'Eaten together $count times',
      one: 'Eaten together once',
    );
    return '$_temp0';
  }

  @override
  String get librarySave => 'Save';

  @override
  String get librarySaveMeal => 'Save as a meal';

  @override
  String libraryPer(String amount, String basis) {
    return '$amount per $basis';
  }

  @override
  String get libraryPer100g => '100 g';

  @override
  String get libraryPer100ml => '100 ml';

  @override
  String get libraryPerPiece => 'piece';

  @override
  String get libraryPerServing => 'serving';

  @override
  String get libraryPerSession => 'session';

  @override
  String get libraryPerHour => 'hour';

  @override
  String libraryMealItems(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count items',
      one: '1 item',
    );
    return '$_temp0';
  }

  @override
  String libraryLearned(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'learned from $count times',
      one: 'learned from 1 time',
    );
    return '$_temp0';
  }

  @override
  String get libraryName => 'Name';

  @override
  String get libraryNumbersPer => 'Numbers are per';

  @override
  String get libraryServingNote => 'What one serving is (optional)';

  @override
  String get libraryServingHint => 'Like \"1 cup, 250 ml\"';

  @override
  String get libraryNameAndKcal => 'Give it a name and its kcal.';

  @override
  String get libraryInTheMeal => 'In the meal';

  @override
  String libraryMealItem(int number) {
    return 'Item $number';
  }

  @override
  String get libraryAddItem => 'Add an item';

  @override
  String get libraryRemoveItem => 'Remove item';

  @override
  String get libraryMealNeeds => 'Give the meal a name and at least one item.';

  @override
  String get libraryActivityType => 'Type';

  @override
  String get libraryActivityTypeHint => 'Like walk, gym, golf or gardening';

  @override
  String get libraryTypicalBurn => 'Typical active energy';

  @override
  String get libraryTypicalMinutes => 'Typical length (optional)';

  @override
  String get libraryMinutesUnit => 'min';

  @override
  String get libraryArchive => 'Archive';

  @override
  String libraryArchiveTitle(String name) {
    return 'Archive $name?';
  }

  @override
  String get libraryArchiveBody =>
      'It leaves your library and your chips. What you\'ve already logged stays as it is.';

  @override
  String get measurementTitle => 'Measurement types';

  @override
  String get measurementIntro =>
      'Each measurement has a definition, so a number always means the same thing: what and where, how, when, and with what. The coach uses it to tell which one you mean.';

  @override
  String measurementVersion(int version) {
    return 'Version $version';
  }

  @override
  String get measurementNotConfirmed =>
      'Suggested. Check it matches how you measure, then confirm it or edit it.';

  @override
  String get measurementConfirm => 'Confirm';

  @override
  String get measurementEdit => 'Edit';

  @override
  String get measurementHistory => 'History';

  @override
  String measurementConfirmedToast(String name) {
    return '$name confirmed';
  }

  @override
  String measurementSavedVersion(int version) {
    return 'Saved as version $version';
  }

  @override
  String get measurementWhat => 'What and where';

  @override
  String get measurementHow => 'How';

  @override
  String get measurementWhen => 'When';

  @override
  String get measurementEquipment => 'Equipment';

  @override
  String get measurementWhatHint =>
      'Like \"around the belly, just below the navel\"';

  @override
  String get measurementHowHint =>
      'Like \"tape snug, after a relaxed breath out\"';

  @override
  String get measurementWhenHint => 'Like \"morning, before food or drink\"';

  @override
  String get measurementEquipmentHint => 'Like \"the same tape each time\"';

  @override
  String measurementEditTitle(String name) {
    return '$name: definition';
  }

  @override
  String get measurementEditBody =>
      'A changed definition starts a new version. Values you\'ve logged keep the version they were taken under, and charts mark the change.';

  @override
  String get measurementEquivalent => 'Compare with earlier values';

  @override
  String get measurementEquivalentBody =>
      'Turn on if only the wording changed, so values before and after can be compared.';

  @override
  String get measurementEquivalentShort => 'compares with the one before';

  @override
  String measurementHistoryTitle(String name) {
    return '$name: versions';
  }

  @override
  String get quickLogOpen => 'Tell the coach';

  @override
  String get quickLogTitle => 'Tell the coach';

  @override
  String get quickLogOpenInLog => 'Open in Log';

  @override
  String get logTakePhoto => 'Take a photo';

  @override
  String get logPickPhotos => 'Pick photos';

  @override
  String get logPhotoFailed => 'That photo couldn\'t be read. Try another.';

  @override
  String logPhotoNumber(int number) {
    return 'Photo $number';
  }

  @override
  String get logRemovePhoto => 'Remove photo';

  @override
  String logPhotosSemantics(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count photos',
      one: '1 photo',
    );
    return '$_temp0';
  }

  @override
  String get logReviewDraft => 'Review';

  @override
  String get logViewDraft => 'View';

  @override
  String logDraftSaved(String title) {
    return '$title: saved';
  }

  @override
  String logDraftDiscarded(String title) {
    return '$title: not saved';
  }

  @override
  String get logBackfilling => 'Filling in past days…';

  @override
  String get logBackfillBanner => 'Filling in past days';

  @override
  String get logPhotoBanner => 'Logging from a photo';

  @override
  String get logSideStop => 'Stop';

  @override
  String get draftReviewTitle => 'Check before saving';

  @override
  String gapsOneDay(String day) {
    return 'Nothing logged on $day. Tell me roughly what happened?';
  }

  @override
  String gapsDays(String from, String to) {
    return 'Nothing logged from $from to $to. Tell me roughly what happened?';
  }

  @override
  String get gapsDismiss => 'Not now';

  @override
  String backfillCardDays(String from, String to) {
    return 'No food logged from $from to $to.';
  }

  @override
  String backfillCardOneDay(String day) {
    return 'No food logged on $day.';
  }

  @override
  String backfillDeficit(String kcal) {
    return 'Your weight says a deficit of about $kcal kcal a day.';
  }

  @override
  String backfillSurplus(String kcal) {
    return 'Your weight says a surplus of about $kcal kcal a day.';
  }

  @override
  String get backfillEven => 'Your weight says you ate about what you burned.';

  @override
  String get backfillReview => 'Review estimate';

  @override
  String get backfillTellMe => 'Tell me instead';

  @override
  String get backfillTitle => 'Backfilled estimate';

  @override
  String backfillRange(String from, String to) {
    return '$from to $to';
  }

  @override
  String get backfillBalanceLabel => 'Daily balance';

  @override
  String get backfillPerDay => 'kcal/day';

  @override
  String get backfillCapped => 'Capped';

  @override
  String get backfillBmrLabel => 'Resting burn';

  @override
  String get backfillFoodLabel => 'Food estimated';

  @override
  String get backfillCovered => 'Covered by what\'s logged';

  @override
  String backfillActivityRecorded(String kcal) {
    return 'Recorded: $kcal kcal';
  }

  @override
  String backfillActivityUsual(String steps, String kcal) {
    return 'Usual: $steps steps · $kcal kcal';
  }

  @override
  String backfillActivityUsualKcal(String kcal) {
    return 'Usual: $kcal kcal';
  }

  @override
  String get backfillActivityNone => 'No activity recorded';

  @override
  String backfillLogged(String kcal) {
    return '$kcal kcal logged';
  }

  @override
  String backfillSave(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'Save $count days',
      one: 'Save 1 day',
    );
    return '$_temp0';
  }

  @override
  String backfillSaved(String range) {
    return 'Backfilled $range';
  }

  @override
  String get backfillHistoryLoad => 'Backfill history';

  @override
  String get backfillHistoryLoadBody =>
      'Fill every gap in your history from your weight. Shows a dry run first.';

  @override
  String get backfillHistoryTitle => 'Backfill history';

  @override
  String get backfillHistoryDryRun =>
      'A dry run: nothing is saved until you tap Save.';

  @override
  String get backfillHistoryNone =>
      'There are no gaps in your history that weigh-ins bound.';

  @override
  String get backfillHistoryGaps => 'Gaps';

  @override
  String get backfillHistoryDays => 'Days';

  @override
  String backfillHistoryGapLine(int count, String kcal) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count days · $kcal kcal',
      one: '1 day · $kcal kcal',
    );
    return '$_temp0';
  }

  @override
  String backfillHistorySaved(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'Backfilled $count days',
      one: 'Backfilled 1 day',
    );
    return '$_temp0';
  }

  @override
  String get gapsPrefill => 'Roughly: ';

  @override
  String get logMeasurementPrefill => 'Measurements today: ';

  @override
  String gapsRunPrefill(String from, String to) {
    return 'From $from to $to, ';
  }

  @override
  String get importCarbsExcludeSugar => 'Carbs leave sugar out';

  @override
  String get importCarbsExcludeSugarBody =>
      'Sugar is added to carbs, which in the app include it.';

  @override
  String get importsTitle => 'Import a file';

  @override
  String get importsIntro =>
      'Bring in past days from a CSV, an XLSX workbook or text such as diary notes, up to 10 MB. Your old Diet sheet is recognised as it is. Nothing is saved until you\'ve checked each day in the draft.';

  @override
  String get importsChoose => 'Choose a file';

  @override
  String get importsEarlier => 'Earlier imports';

  @override
  String get importChooseFailed =>
      'That file couldn\'t be opened. Try choosing it again.';

  @override
  String get importTooLarge =>
      'That file is over 10 MB. Split it, or export fewer rows.';

  @override
  String get importStatusNeedsMapping => 'Needs mapping';

  @override
  String get importStatusMapped => 'Ready to run';

  @override
  String get importStatusQueued => 'Waiting to start';

  @override
  String get importStatusRunning => 'Itemising';

  @override
  String get importStatusReady => 'Draft ready';

  @override
  String get importStatusFailed => 'Stopped';

  @override
  String get importTitle => 'Import';

  @override
  String importRows(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count rows',
      one: '1 row',
    );
    return '$_temp0';
  }

  @override
  String get importNeedsMapping =>
      'Which column is which? Claude can propose it from the headers and a few rows, or you can map it yourself.';

  @override
  String get importPropose => 'Ask Claude to map it';

  @override
  String get importMapMyself => 'Map it myself';

  @override
  String get importMappingSection => 'Mapping';

  @override
  String get importEditMapping => 'Change the mapping';

  @override
  String get importSourceDetected => 'Recognised as your old Diet sheet.';

  @override
  String get importSourceText =>
      'Each passage that starts with a date is read as that day\'s notes.';

  @override
  String get importSourceAi =>
      'Proposed by Claude. Check it against the preview before you run it.';

  @override
  String get importSourceUser => 'Mapped by you.';

  @override
  String get importFieldSheet => 'Sheet';

  @override
  String get importFieldDate => 'Date';

  @override
  String get importFieldDateFormat => 'Date format';

  @override
  String get importFieldDateFormatHint =>
      'Leave it blank to read dates day first.';

  @override
  String get importFieldKcal => 'Calories';

  @override
  String get importFieldProtein => 'Protein (g)';

  @override
  String get importFieldCarbs => 'Carbs (g)';

  @override
  String get importFieldFat => 'Fat (g)';

  @override
  String get importFieldSugar => 'Sugar (g)';

  @override
  String get importFieldFibre => 'Fibre (g)';

  @override
  String get importFieldAlcohol => 'Alcohol';

  @override
  String get importFieldAlcoholMark => 'Alcohol (a mark)';

  @override
  String get importFieldAlcoholDrinks => 'Alcohol (standard drinks)';

  @override
  String get importFieldNotes => 'Notes';

  @override
  String importFieldActivity(String type) {
    return 'Activity: $type';
  }

  @override
  String get importFieldProvenance => 'The numbers are';

  @override
  String get importProvenancePrecise => 'Precise: weighed or from labels';

  @override
  String get importProvenanceEstimated => 'Estimated at the time';

  @override
  String get importProvenanceReconstructed => 'Filled in later from memory';

  @override
  String get importModeSection => 'How the days come in';

  @override
  String get importModeTotals => 'Daily totals, notes kept';

  @override
  String get importModeTotalsHint =>
      'One entry a day from the sheet\'s numbers. No AI, so no cost.';

  @override
  String get importModeTotalsNeeds =>
      'Needs a calories, measurement or activity column.';

  @override
  String get importModeItemised => 'Itemised by Claude';

  @override
  String get importModeItemisedHint =>
      'Claude reads each day\'s notes and lists what was eaten and done.';

  @override
  String importModeItemisedCost(String cost, int days) {
    String _temp0 = intl.Intl.pluralLogic(
      days,
      locale: localeName,
      other: '$days days',
      one: '1 day',
    );
    return 'Claude reads each day\'s notes and lists what was eaten and done. About $cost for $_temp0.';
  }

  @override
  String get importModeItemisedNeeds =>
      'Needs a notes column for Claude to read.';

  @override
  String get importCostUnderACent => 'under 1c';

  @override
  String get importRun => 'Run the import';

  @override
  String importRunCosting(String cost) {
    return 'Run it, about $cost';
  }

  @override
  String get importQueued => 'Starting…';

  @override
  String importProgress(int done, int total) {
    return '$done of $total days';
  }

  @override
  String get importCarriesOn =>
      'You can leave this screen. The import carries on, and its draft waits under Drafts to review.';

  @override
  String get importReady =>
      'The draft is ready. Check each day before it\'s saved.';

  @override
  String get importNothingNew =>
      'Nothing new to import: every day in this file is already saved or waiting in a draft.';

  @override
  String get importReview => 'Review the draft';

  @override
  String taskStep(int step, int steps) {
    return 'Step $step of $steps';
  }

  @override
  String taskElapsed(int seconds) {
    return '$seconds s';
  }

  @override
  String taskPercent(int percent) {
    return '$percent%';
  }

  @override
  String get progressKeepOpen =>
      'A big file can take a minute. Keep the app open until it\'s done.';

  @override
  String get progressStarting => 'Starting…';

  @override
  String get progressSendingFile => 'Sending the file';

  @override
  String progressSentOf(String sent, String total) {
    return '$sent of $total';
  }

  @override
  String get progressReadingFile => 'Reading the sheets';

  @override
  String get progressFindingDays => 'Finding the days to bring in';

  @override
  String get progressSavingImport => 'Keeping the rows';

  @override
  String get progressReadingRows => 'Reading the rows';

  @override
  String get progressCheckingLogged => 'Checking what\'s already logged';

  @override
  String get progressBuildingDraft => 'Building the draft';

  @override
  String get progressFittingEntries => 'Fitting around what\'s already logged';

  @override
  String get progressSavingDraft => 'Saving the draft';

  @override
  String get progressSavingEntries => 'Saving your days';

  @override
  String get progressFinishing => 'Finishing up';

  @override
  String get progressItemising => 'Claude is reading each day\'s notes';

  @override
  String progressSheetOf(int sheet, int sheets) {
    return 'Sheet $sheet of $sheets';
  }

  @override
  String progressSheetNamed(int sheet, int sheets, String name) {
    return 'Sheet $sheet of $sheets: $name';
  }

  @override
  String progressDayOf(int day, int days) {
    final intl.NumberFormat dayNumberFormat = intl.NumberFormat.decimalPattern(
      localeName,
    );
    final String dayString = dayNumberFormat.format(day);
    final intl.NumberFormat daysNumberFormat = intl.NumberFormat.decimalPattern(
      localeName,
    );
    final String daysString = daysNumberFormat.format(days);

    return 'Day $dayString of $daysString';
  }

  @override
  String progressPartOf(int part, int parts) {
    return 'Part $part of $parts';
  }

  @override
  String progressEntriesOf(int saved, int entries) {
    final intl.NumberFormat savedNumberFormat =
        intl.NumberFormat.decimalPattern(localeName);
    final String savedString = savedNumberFormat.format(saved);
    final intl.NumberFormat entriesNumberFormat =
        intl.NumberFormat.decimalPattern(localeName);
    final String entriesString = entriesNumberFormat.format(entries);

    return '$savedString of $entriesString entries';
  }

  @override
  String get importPreviewSection => 'The first rows';

  @override
  String get importMappingTitle => 'Which column is which';

  @override
  String get importMappingBody =>
      'Pick the column for each thing the file holds. Leave the rest as none.';

  @override
  String get importMappingNeedsDate => 'Choose the date column.';

  @override
  String get importMappingBadActivity =>
      'An activity type is a word or two, such as workout or golf.';

  @override
  String get importColumnChoose => 'Choose a column';

  @override
  String get importColumnNone => 'None';

  @override
  String get importAlcoholMark => 'A mark';

  @override
  String get importAlcoholDrinks => 'Standard drinks';

  @override
  String get importMeasurementsSection => 'Measurements';

  @override
  String get importActivitiesSection => 'Activities';

  @override
  String get importFieldColumn => 'Column';

  @override
  String get importFieldMeasurement => 'Measurement';

  @override
  String get importFieldUnit => 'Unit';

  @override
  String get importFieldUnitHint =>
      'Only if it\'s not the measurement\'s own, such as lb.';

  @override
  String get importFieldActivityType => 'Activity type';

  @override
  String get importFieldActivityTypeHint =>
      'A mark in this column means the activity happened that day.';

  @override
  String get importAddMeasurement => 'Add a measurement column';

  @override
  String get importAddActivity => 'Add an activity column';

  @override
  String get importRemoveColumn => 'Take this column out';

  @override
  String get importMappingSave => 'Use this mapping';

  @override
  String importGymTitle(String sheet) {
    return 'Gym grid: $sheet';
  }

  @override
  String importGymAdd(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'Add its $count exercises to Train',
      one: 'Add its exercise to Train',
    );
    return '$_temp0';
  }

  @override
  String importGymAdded(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'Added $count exercises to Train\'s library.',
      one: 'Added 1 exercise to Train\'s library.',
      zero: 'Nothing new: every exercise was already in Train\'s library.',
    );
    return '$_temp0';
  }

  @override
  String importGymExisting(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count were already there.',
      one: '1 was already there.',
    );
    return '$_temp0';
  }

  @override
  String get importGymReview =>
      'The coach proposed muscles, equipment and weight steps for the new ones. Check them in Train.';

  @override
  String get importGymPlain =>
      'The new ones have plain defaults. Add their muscles and equipment in Train.';

  @override
  String get historyRange => 'Put a range of days back…';

  @override
  String get historyRangePickDays => 'Which days';

  @override
  String get historyRangePickWhen => 'Back to how they were on';

  @override
  String historyRangeTitle(String days, String when) {
    return 'Put $days back as they were at $when?';
  }

  @override
  String get historyRangeNothing =>
      'Nothing to change: those days were already like this then.';

  @override
  String get historyRangeReverted => 'Days put back';

  @override
  String get importPutBack => 'Put back as before this import';

  @override
  String get importPutBackHint =>
      'Takes out what this import saved. You\'ll see what changes first, and it can be undone.';

  @override
  String get importPutBackTitle =>
      'Put things back as they were before this import?';

  @override
  String get importPutBackNothing =>
      'Nothing to change: what this import saved is already gone.';

  @override
  String get importPutBackDone => 'Import put back';

  @override
  String get measurementAdd => 'Add a measurement type';

  @override
  String measurementAdded(String name) {
    return '$name added';
  }

  @override
  String get measurementArchive => 'Archive';

  @override
  String measurementArchivedToast(String name) {
    return '$name archived. Its values are kept.';
  }

  @override
  String get measurementArchived => 'Archived';

  @override
  String get measurementRestore => 'Bring back';

  @override
  String measurementRestoredToast(String name) {
    return '$name is back';
  }

  @override
  String get measurementNewTitle => 'A measurement type of your own';

  @override
  String get measurementNewBody =>
      'Give it a name and a unit, and say exactly how you measure it, so every value means the same thing.';

  @override
  String get measurementNewName => 'Name';

  @override
  String get measurementNewNameHint => 'Like \"Calf (left)\"';

  @override
  String get measurementNewUnit => 'Unit';

  @override
  String get measurementNewUnitHint =>
      'Like cm, kg or mmol/L. Leave it blank for text.';

  @override
  String get measurementKindNumber => 'A number';

  @override
  String get measurementKindPair => 'A pair';

  @override
  String get measurementKindText => 'Text';

  @override
  String get measurementNewAliases => 'Other words for it';

  @override
  String get measurementNewAliasesHint =>
      'Separated by commas, like \"calf, lower leg\"';

  @override
  String get measurementNewNeeds =>
      'Give it a name, and say what and where it\'s measured.';

  @override
  String get measurementNewSave => 'Add it';

  @override
  String get logMealSlot => 'Meal';

  @override
  String get logSlotBreakfast => 'Breakfast';

  @override
  String get logSlotLunch => 'Lunch';

  @override
  String get logSlotDinner => 'Dinner';

  @override
  String get logSlotSnack => 'Snack';

  @override
  String get logSlotDrink => 'Drink';

  @override
  String get todayLabel => 'Today';

  @override
  String get previousDay => 'Previous day';

  @override
  String get nextDay => 'Next day';

  @override
  String get eaten => 'Eaten';

  @override
  String get activeBurn => 'Active burn';

  @override
  String get estimatedBmrShort => 'Resting burn';

  @override
  String get burnSteps => 'Steps burn';

  @override
  String get burnWorkouts => 'Workouts';

  @override
  String get burnOther => 'Other';

  @override
  String get kcal => 'kcal';

  @override
  String get kg => 'kg';

  @override
  String get cm => 'cm';

  @override
  String get stepsUnit => 'steps';

  @override
  String get balanceCaption => 'kcal balance';

  @override
  String get balanceSoFar => 'kcal so far';

  @override
  String get balanceDeficitCaption => 'kcal deficit';

  @override
  String get balanceSurplusCaption => 'kcal surplus';

  @override
  String get balanceDeficitSoFar => 'kcal deficit so far';

  @override
  String get balanceSurplusSoFar => 'kcal surplus so far';

  @override
  String get chartBalance => 'Balance';

  @override
  String kcalDeficitAmount(String amount) {
    return '$amount kcal deficit';
  }

  @override
  String kcalSurplusAmount(String amount) {
    return '$amount kcal surplus';
  }

  @override
  String get balanceNone => 'No balance yet: nothing logged';

  @override
  String balanceSemantics(String amount, String kind) {
    return 'Energy balance $amount kcal $kind. Show the working';
  }

  @override
  String get deficit => 'Deficit';

  @override
  String get surplus => 'surplus';

  @override
  String get bmrLowConfidence => 'Low confidence';

  @override
  String get bmrLeaningOnStart => 'Leaning on your starting estimate';

  @override
  String smoothedDeficitLine(String amount) {
    return '14-day average: $amount a day';
  }

  @override
  String get smoothedDeficit => '14-day average';

  @override
  String get protein => 'Protein';

  @override
  String get carbs => 'Carbs';

  @override
  String get fat => 'Fat';

  @override
  String get fibre => 'Fibre';

  @override
  String ofTarget(String target) {
    return 'of $target g';
  }

  @override
  String get macroSoFar => 'So far';

  @override
  String get macroTarget => 'Day\'s target';

  @override
  String get macroToGo => 'To go';

  @override
  String get macroOver => 'Over by';

  @override
  String get macroNoTarget => 'None set';

  @override
  String macroPercentOfTarget(String percent) {
    return '$percent% of the day\'s target';
  }

  @override
  String macroBarSemantics(String macro, String amount) {
    return '$macro: $amount g eaten';
  }

  @override
  String macroBarSemanticsTarget(String macro, String amount, String target) {
    return '$macro: $amount g of $target g target';
  }

  @override
  String get weight => 'Weight';

  @override
  String get waist => 'Waist';

  @override
  String get steps => 'Steps';

  @override
  String bmrOfDay(String kcal) {
    return 'so far, of $kcal today';
  }

  @override
  String get stepsRefreshing => 'Refreshing…';

  @override
  String get stepsConnectHealthConnect =>
      'Health Connect isn\'t set up yet, so steps can\'t be refreshed.';

  @override
  String get stepsSetUp => 'Set up';

  @override
  String get stepsSyncDetails => 'Details';

  @override
  String get stepsSyncAlreadyRunning =>
      'A sync is already running. Steps will update when it finishes.';

  @override
  String get stepsNotPermitted =>
      'Relentless doesn\'t have permission to read steps in Health Connect.';

  @override
  String get stepsReadFailed =>
      'Health Connect couldn\'t give steps this time. Try again in a moment.';

  @override
  String get stepsSwitchedOff =>
      'Steps are switched off in Health Connect settings.';

  @override
  String trendNote(String value) {
    return 'trend $value';
  }

  @override
  String get timeline => 'Today\'s entries';

  @override
  String get timelineEmpty => 'Nothing logged yet.';

  @override
  String get timelineUnavailable => 'The day\'s entries couldn\'t be loaded.';

  @override
  String get provenancePrecise => 'Precise';

  @override
  String get provenanceEstimated => 'Estimated';

  @override
  String get provenanceReconstructed => 'Filled in later';

  @override
  String get periodLabel => 'Period';

  @override
  String get period7d => '7D';

  @override
  String get period30d => '30D';

  @override
  String get period90d => '90D';

  @override
  String get period1y => '1Y';

  @override
  String get periodAll => 'All';

  @override
  String get periodCustom => 'Choose dates';

  @override
  String get bodyAndEnergy => 'Body and energy';

  @override
  String get chartLeftUnit => 'kg · cm';

  @override
  String get startBmr => 'Starting estimate';

  @override
  String get newLow => 'New low';

  @override
  String chartSemantics(
    String weight,
    String weightChange,
    String waist,
    String waistChange,
    String deficit,
    String bmr,
  ) {
    return 'Body and energy chart. Weight trend $weight kg, $weightChange over the period. Waist trend $waist cm, $waistChange. Average day $deficit. Resting burn $bmr kcal.';
  }

  @override
  String coverageLine(String intake, String weight) {
    return 'Food logged on $intake of days, weight on $weight';
  }

  @override
  String get shadedNotLogged => 'shaded days weren\'t logged';

  @override
  String get reconstructedMarked => '◆ filled in later';

  @override
  String get pinchToZoom => 'pinch to zoom';

  @override
  String get weightTrend => 'Weight trend';

  @override
  String get waistTrend => 'Waist trend';

  @override
  String changeSince(String change, String date) {
    return '$change since $date';
  }

  @override
  String get moreCharts => 'More charts';

  @override
  String get trendsLoading => 'Loading your charts…';

  @override
  String get trendsSyncing =>
      'Syncing Health Connect. The charts update when it finishes.';

  @override
  String get noOtherChartsWithData =>
      'No other charts have data for this period.';

  @override
  String get metricIntake => 'Energy in';

  @override
  String get metricBalance => 'Energy balance';

  @override
  String get metricSleep => 'Sleep';

  @override
  String get metricHeart => 'Heart rate';

  @override
  String get metricWorkouts => 'Workouts';

  @override
  String get metricDrinking => 'Drinking days';

  @override
  String get metricMeals => 'Meals';

  @override
  String get metricActiveMinutes => 'Active minutes';

  @override
  String get metricActiveHours => 'Active hours';

  @override
  String get metricLongestStill => 'Longest without moving';

  @override
  String get metricRuns => 'Runs';

  @override
  String get metricRunDistance => 'Run distance';

  @override
  String get metricRunTime => 'Running time';

  @override
  String get metricLongestRun => 'Longest run';

  @override
  String get metricRunPace => 'Running pace';

  @override
  String get metricSport => 'Sport';

  @override
  String get unitPerKm => '/km';

  @override
  String get metricTrainingVolume => 'Training volume';

  @override
  String get metricNotAvailable =>
      'No data from this source yet. It will appear once it starts arriving.';

  @override
  String metricChartSemantics(String label, String latest, String change) {
    return '$label chart. Latest trend $latest, change $change.';
  }

  @override
  String metricCoverage(String coverage, int days) {
    return '$coverage of the period has data · $days days';
  }

  @override
  String get metricLatestTrend => 'Latest trend';

  @override
  String get metricChange => 'Change';

  @override
  String perWeekNote(String change) {
    return '$change a week';
  }

  @override
  String get metricLowest => 'Lowest';

  @override
  String get metricHighest => 'Highest';

  @override
  String get metricPerWeek => 'Per week';

  @override
  String get workingTitle => 'Show the working';

  @override
  String get workingFormula => 'Formula';

  @override
  String get workingWithYourNumbers => 'With your numbers';

  @override
  String get workingWindow => 'Window';

  @override
  String workingWindowRange(String from, String to, int days) {
    return '$from to $to, $days days';
  }

  @override
  String workingCoverage(String coverage, int days) {
    return 'Coverage $coverage · $days days counted';
  }

  @override
  String get workingNoData => 'No data behind this figure.';

  @override
  String get workingSteps => 'Every number in the formula';

  @override
  String get workingDays => 'Days and sources';

  @override
  String get workingSettings => 'Settings applied';

  @override
  String get workingNotSet => 'not set';

  @override
  String workingParams(String hash) {
    return 'Parameter set $hash';
  }

  @override
  String get workingCounted => 'counted';

  @override
  String get workingNotCounted => 'not counted';

  @override
  String workingDayIntake(String kcal) {
    return '$kcal in';
  }

  @override
  String workingDayActive(String kcal) {
    return '$kcal active';
  }

  @override
  String workingDayWeighIn(String kg) {
    return '$kg kg';
  }

  @override
  String get workingDayNothing => 'Nothing logged';

  @override
  String get newLowMarked => '○ latest new low';

  @override
  String get settingsAdvancedTools => 'Show advanced tools';

  @override
  String get settingsAdvancedToolsBody =>
      'Calculation settings, what the AI costs, model names and timings, and tools for testing. For checking how Relentless works.';

  @override
  String get settingsAdvanced => 'Advanced';

  @override
  String get calcTitle => 'Calculations';

  @override
  String get calcSettingsSubtitle =>
      'How trend weight, resting burn and your deficit are worked out';

  @override
  String get calcIntro =>
      'Every figure is worked out from your entries with these settings. Change any of them, preview the body and energy chart before and after, then save. Nothing changes until you do.';

  @override
  String get calcGroupDays => 'Days';

  @override
  String get calcGroupTrend => 'Trend weight';

  @override
  String get calcGroupBmr => 'Resting burn (BMR)';

  @override
  String get calcGroupEnergy => 'Energy balance';

  @override
  String get calcGroupActivity => 'Activity';

  @override
  String calcDefault(String value) {
    return 'default $value';
  }

  @override
  String get calcValue => 'Value';

  @override
  String calcRange(String min, String max) {
    return 'From $min to $max';
  }

  @override
  String get calcLeaveEmpty => 'Leave empty to unset';

  @override
  String get calcWholeNumber => 'Enter a whole number.';

  @override
  String get calcNumber => 'Enter a number.';

  @override
  String get calcUseDefault => 'Use default';

  @override
  String get calcDone => 'Done';

  @override
  String get calcPreview => 'Preview the change';

  @override
  String get calcPreviewAgain => 'Preview again';

  @override
  String get calcDiscard => 'Discard changes';

  @override
  String get calcNow => 'Now';

  @override
  String get calcWithChanges => 'With your changes';

  @override
  String get calcNew => 'New';

  @override
  String get calcSave => 'Save';

  @override
  String get calcSaveTitle => 'Save these settings';

  @override
  String get calcLabel => 'Name (optional)';

  @override
  String get calcLabelHelp =>
      'So you can find them again, such as \"Slower resting burn\"';

  @override
  String get calcSaved =>
      'Saved. Every figure is worked out again with the new settings.';

  @override
  String get calcHistory => 'Earlier settings';

  @override
  String get calcNoHistory =>
      'You haven\'t changed any calculation settings yet.';

  @override
  String get calcUnnamed => 'Unnamed settings';

  @override
  String calcLastUsed(String when) {
    return 'Last used $when';
  }

  @override
  String get calcInEffect => 'In effect';

  @override
  String get calcSwitchBack => 'Switch back';

  @override
  String get calcSwitchBackTitle => 'Switch back to these settings?';

  @override
  String get calcSwitchBackBody =>
      'Every figure will be worked out again with them. You can switch again at any time.';

  @override
  String get settingsTraining => 'Training';

  @override
  String get settingsRestVibrate => 'Vibrate when rest ends';

  @override
  String get settingsRestVibrateBody =>
      'Also when the phone is locked or the app is in the background';

  @override
  String get settingsRestBuzz => 'Buzz pattern';

  @override
  String get settingsRestBuzzHint => 'Tap one to feel it';

  @override
  String restBuzzName(String pattern) {
    String _temp0 = intl.Intl.selectLogic(pattern, {
      'twin': 'Double',
      'long': 'Long',
      'triple': 'Triple',
      'heartbeat': 'Heartbeat',
      'rising': 'Build-up',
      'other': 'Double',
    });
    return '$_temp0';
  }

  @override
  String restBuzzDescription(String pattern) {
    String _temp0 = intl.Intl.selectLogic(pattern, {
      'twin': 'Two firm pulses',
      'long': 'One long buzz',
      'triple': 'Three quick pulses',
      'heartbeat': 'Two quick, then one long',
      'rising': 'Three, each longer',
      'other': 'Two firm pulses',
    });
    return '$_temp0';
  }

  @override
  String get settingsDeviceData => 'Device data';

  @override
  String get settingsHealthConnect => 'Health Connect';

  @override
  String get settingsHealthConnectOn =>
      'Connected: steps, sleep, heart rate and more';

  @override
  String get settingsHealthConnectOff => 'Bring in watch and phone data';

  @override
  String get startedTitle => 'Getting started';

  @override
  String startedCount(int done, int total) {
    return '$done of $total done';
  }

  @override
  String get startedDevices => 'Connect your watch and phone';

  @override
  String get startedGoals => 'Tell your coach your goals';

  @override
  String get startedStyle => 'Choose how you\'re coached';

  @override
  String get startedFirstLog => 'Log something you ate';

  @override
  String get startedHide => 'Hide this';

  @override
  String get setupDevicesTitle => 'Connect your watch and phone';

  @override
  String get setupContinue => 'Continue';

  @override
  String get setupCoachTitle => 'Build your coach';

  @override
  String get setupCoachIntro =>
      'Your coach works from what you tell it. Start with your goals: about five minutes, one question at a time, and you can skip anything.';

  @override
  String get setupCoachGoals => 'Your goals';

  @override
  String get setupCoachGoalsBody =>
      'What you want to change, and by when. Start here.';

  @override
  String get setupCoachStyle => 'How you like to be coached';

  @override
  String get setupCoachStyleBody =>
      'Gentle or blunt, brief or detailed. Next, from Today.';

  @override
  String get setupCoachHealth => 'Your health';

  @override
  String get setupCoachHealthBody =>
      'Anything your coach should work around. When you\'re ready.';

  @override
  String get setupCoachStart => 'Start with your goals';

  @override
  String get setupCoachLater => 'I\'ll do it later';

  @override
  String get syncTitle => 'Health Connect';

  @override
  String get syncIntro =>
      'Relentless reads your watch and phone data from Health Connect, so most activity and vitals need no typing. It only reads, never writes, and you choose the types.';

  @override
  String get syncWhatAndWhy => 'What it reads, and why';

  @override
  String get syncConnect => 'Connect Health Connect';

  @override
  String get syncConnectDeclined =>
      'Health Connect didn\'t give access. You can allow it in Health Connect\'s own settings.';

  @override
  String get syncNow => 'Sync now';

  @override
  String syncLastSynced(String when) {
    return 'Last synced $when';
  }

  @override
  String get syncNeverSynced => 'Not synced yet';

  @override
  String syncRunDone(int created, int updated) {
    return '$created new and $updated changed in the last sync';
  }

  @override
  String get syncRunFailed => 'The last sync didn\'t finish. It\'ll try again.';

  @override
  String get syncRunUnavailable =>
      'Health Connect isn\'t available on this phone.';

  @override
  String get syncRunTodayDone => 'Today\'s totals refreshed';

  @override
  String syncTimingsTitle(String seconds) {
    return 'Last sync took $seconds s';
  }

  @override
  String syncTimingsRow(int calls, String seconds) {
    String _temp0 = intl.Intl.pluralLogic(
      calls,
      locale: localeName,
      other: 'calls',
      one: 'call',
    );
    return '$calls $_temp0, $seconds s';
  }

  @override
  String syncTimingsRowProblems(int calls, String seconds, int problems) {
    String _temp0 = intl.Intl.pluralLogic(
      calls,
      locale: localeName,
      other: 'calls',
      one: 'call',
    );
    return '$calls $_temp0, $seconds s, $problems failed or timed out';
  }

  @override
  String get syncStepStarting => 'Checking what to read…';

  @override
  String syncStepReading(String type, int done, int total) {
    return 'Reading $type ($done of $total)';
  }

  @override
  String syncStepHeartRate(int done, int total) {
    return 'Reading heart rate, day $done of $total';
  }

  @override
  String syncStepDailyTotals(String type, int done, int total) {
    return 'Adding up $type ($done of $total)';
  }

  @override
  String syncStepSending(int done, int total) {
    return 'Sending to Relentless ($done of $total)';
  }

  @override
  String syncFailedAt(String step, String reason) {
    return 'The last sync stopped while $step: $reason. Tap Sync now to try again.';
  }

  @override
  String get syncAtStarting => 'checking what to read';

  @override
  String get syncAtReading => 'reading from Health Connect';

  @override
  String get syncAtHeartRate => 'reading heart rate';

  @override
  String get syncAtDailyTotals => 'adding up daily totals';

  @override
  String get syncAtSending => 'sending to Relentless';

  @override
  String get syncWhyTimedOut => 'it took too long';

  @override
  String get syncWhyOffline => 'no connection';

  @override
  String get syncWhyServer => 'the server turned it down';

  @override
  String get syncWhyRateLimited => 'Health Connect asked it to slow down';

  @override
  String get syncWhyNotPermitted => 'a permission is missing';

  @override
  String get syncWhyFailed => 'something went wrong';

  @override
  String syncCouldNotRead(String types) {
    return 'Couldn\'t read: $types';
  }

  @override
  String quietReplaced(String types, String date, String newer, String older) {
    return '$types stopped on $date, and $newer now sends what $older used to, so it looks like it replaced $older.';
  }

  @override
  String quietFromSourceOne(String types, String date, String source) {
    return '$types hasn\'t come in since $date. It came from $source, so it looks like that hasn\'t been used or synced since.';
  }

  @override
  String quietFromSourceMany(String types, String date, String source) {
    return '$types stopped on $date. They came from $source, so it looks like it hasn\'t been used or synced since.';
  }

  @override
  String quietUnknownOne(String types, String date) {
    return '$types hasn\'t come in since $date.';
  }

  @override
  String quietUnknownMany(String types, String date) {
    return '$types haven\'t come in since $date.';
  }

  @override
  String listAnd(String rest, String last) {
    return '$rest and $last';
  }

  @override
  String get quietIgnoreAll => 'Ignore until it\'s back';

  @override
  String get quietIgnoreOne => 'Ignore';

  @override
  String quietIgnoreOneLabel(String type) {
    return 'Ignore $type until it\'s back';
  }

  @override
  String get quietHint =>
      'Ignoring stops the warning until the data comes back. If it stops again later, you\'ll be warned again.';

  @override
  String get quietIgnoredTitle => 'Ignored until they\'re back';

  @override
  String quietIgnoredSince(String date) {
    return 'Not since $date';
  }

  @override
  String get quietWarnAgain => 'Warn me again';

  @override
  String quietWarnAgainLabel(String type) {
    return 'Warn me again about $type';
  }

  @override
  String quietIgnoring(String types) {
    return 'Ignoring $types until they\'re back.';
  }

  @override
  String syncFrom(String source) {
    return 'from $source';
  }

  @override
  String get syncHealthIgnored => 'Not arriving · ignored until it\'s back';

  @override
  String get syncTypes => 'Data types';

  @override
  String get syncHealthOk => 'Arriving';

  @override
  String get syncHealthStale => 'Not arriving lately';

  @override
  String get syncHealthWaiting => 'Waiting for an app to share it';

  @override
  String get syncHealthNoData => 'No data yet';

  @override
  String syncHealthError(String code) {
    return 'Couldn\'t read it ($code)';
  }

  @override
  String get syncHealthOff => 'Off';

  @override
  String syncCounts(int count, int recent) {
    return '$count synced, $recent this week';
  }

  @override
  String syncLastArrived(String when) {
    return 'latest $when';
  }

  @override
  String get syncDisconnect => 'Disconnect Health Connect';

  @override
  String get syncDisconnectTitle => 'Disconnect Health Connect?';

  @override
  String get syncDisconnectBody =>
      'Relentless stops reading. Keep what has already come in, or delete it? Readings you typed yourself are always kept.';

  @override
  String get syncDisconnectKeep => 'Disconnect, keep the data';

  @override
  String get syncDisconnectDelete => 'Disconnect and delete it';

  @override
  String get syncDisconnected => 'Health Connect is disconnected.';

  @override
  String get syncWhySteps =>
      'Your daily steps, for activity and the energy model';

  @override
  String get syncWhyExercise => 'Workouts, matched to the sessions you log';

  @override
  String get syncWhyTotalCalories =>
      'Calories burned, to work out active calories';

  @override
  String get syncWhyActiveCalories =>
      'Active calories, where an app shares them';

  @override
  String get syncWhyDistance => 'How far you walked or ran';

  @override
  String get syncWhyFloors => 'Floors climbed';

  @override
  String get syncWhyHeartRate => 'Daily heart rate, and heart rate in workouts';

  @override
  String get syncWhyRestingHeartRate =>
      'Resting heart rate, a sign of fitness and recovery';

  @override
  String get syncWhyHeartRateVariability =>
      'Heart rate variability, for recovery';

  @override
  String get syncWhyBloodPressure => 'Blood pressure readings';

  @override
  String get syncWhyOxygenSaturation => 'Blood oxygen';

  @override
  String get syncWhySleep => 'Sleep and its stages';

  @override
  String get syncWhyWeight => 'Weigh-ins from a connected scale';

  @override
  String get syncWhyBodyFat => 'Body fat from a connected scale';

  @override
  String get syncWhyBasalMetabolicRate =>
      'Basal metabolic rate, to work out active calories';

  @override
  String get syncWhyLeanMass => 'Lean body mass from a connected scale';

  @override
  String get syncWhyRespiratoryRate => 'Breathing rate';

  @override
  String get syncWhyBodyTemperature => 'Body temperature';

  @override
  String get syncWhyVo2Max => 'VO2 max, an estimate of cardio fitness';

  @override
  String get syncWhyBloodGlucose => 'Blood glucose readings';

  @override
  String get syncWhyHydration => 'Water you log in other apps';

  @override
  String get syncRecentDays => 'Recent days';

  @override
  String get syncRecentDaysHint =>
      'Tap a day to correct what the watch recorded. Corrections stay when it syncs again.';

  @override
  String syncDaySteps(String value) {
    return '$value steps';
  }

  @override
  String syncDayActive(String value) {
    return '$value active kcal';
  }

  @override
  String get syncDayAdjusted => 'adjusted';

  @override
  String adjustTitle(String date) {
    return 'Adjust $date';
  }

  @override
  String get adjustSteps => 'Steps';

  @override
  String get adjustActiveKcal => 'Active calories';

  @override
  String adjustInEffect(String value) {
    return 'In effect: $value';
  }

  @override
  String adjustFromWatch(String value) {
    return 'From the watch: $value';
  }

  @override
  String adjustLogged(String value) {
    return 'Logged by hand: $value';
  }

  @override
  String get adjustNothing => 'none';

  @override
  String get adjustModeReplace => 'Replace';

  @override
  String get adjustModeAdd => 'Add to it';

  @override
  String get adjustModeExclude => 'Ignore the watch';

  @override
  String get adjustValue => 'New value';

  @override
  String get adjustAmount => 'Amount to add';

  @override
  String get adjustReason => 'Reason';

  @override
  String get adjustReasonHint => 'For example, the watch was in the golf bag';

  @override
  String get adjustSave => 'Save';

  @override
  String get adjustYours => 'Your adjustments';

  @override
  String get adjustRemove => 'Remove';

  @override
  String adjustReplaced(String value, String reason) {
    return 'Replaced with $value: $reason';
  }

  @override
  String adjustAdded(String value, String reason) {
    return 'Added $value: $reason';
  }

  @override
  String adjustExcluded(String reason) {
    return 'Watch value ignored: $reason';
  }

  @override
  String get adjustValueNeeded => 'Enter a number';

  @override
  String get adjustReasonNeeded => 'Say why';

  @override
  String get adjustSaved => 'Adjusted. It stays when the watch syncs again.';

  @override
  String get adjustRemoved => 'Removed. The watch\'s value is back.';

  @override
  String get coachBriefingTitle => 'Today\'s briefing';

  @override
  String get coachBriefingLoading => 'Getting today\'s briefing…';

  @override
  String get coachBriefingWriting => 'Your coach is writing today\'s briefing…';

  @override
  String get coachBriefingElsewhere =>
      'Your coach is still writing today\'s briefing.';

  @override
  String get coachBriefingFailed => 'Today\'s briefing couldn\'t be written.';

  @override
  String get coachRefresh => 'Refresh';

  @override
  String get coachWriteAgain => 'Write again';

  @override
  String get coachNeedsConsent =>
      'Your coach needs your agreement to AI processing before it can write anything.';

  @override
  String get coachOpenPrivacy => 'Open Data & privacy';

  @override
  String coachBudgetPaused(String date) {
    return 'This month\'s AI budget is used up, so your coach is paused until $date. You can raise the budget in Settings.';
  }

  @override
  String coachBudgetWarning(int percent) {
    return 'You\'ve used $percent% of this month\'s AI budget.';
  }

  @override
  String get coachAskTitle => 'Ask your coach';

  @override
  String get coachAskHint => 'Ask about your progress, food or training';

  @override
  String get coachFollowUpHint => 'Ask a follow-up';

  @override
  String get coachAskSend => 'Send';

  @override
  String get coachWeeklyTitle => 'Weekly review';

  @override
  String get coachWeeklyNone => 'No weekly review yet.';

  @override
  String get coachWeeklyWrite => 'Review last week';

  @override
  String coachWeekOf(String date) {
    return 'Week of $date';
  }

  @override
  String get coachReviewTitle => 'Review';

  @override
  String get coachRecentQuestions => 'Recent questions';

  @override
  String get coachPhaseThinking => 'Thinking…';

  @override
  String get coachPhaseData => 'Checking your data…';

  @override
  String get coachPhaseRevising => 'Double-checking the figures…';

  @override
  String get coachFailed => 'Your coach couldn\'t finish this. Try again.';

  @override
  String get coachBusy =>
      'Your coach is already writing this. Give it a moment.';

  @override
  String coachSources(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'Where the $count figures come from',
      one: 'Where the figure comes from',
    );
    return '$_temp0';
  }

  @override
  String coachUncited(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count figures here couldn\'t be checked against your data.',
      one: 'One figure here couldn\'t be checked against your data.',
    );
    return '$_temp0';
  }

  @override
  String get coachAlertUrgent => 'Get medical help';

  @override
  String get coachAlertSoon => 'See a doctor soon';

  @override
  String get coachChartBodyEnergy => 'Body and energy';

  @override
  String coachChartPeriod(String from, String to) {
    return '$from to $to';
  }

  @override
  String get coachChartOpenTrends => 'Open in Trends';

  @override
  String get coachStatsTitle => 'Where the figures come from';

  @override
  String get coachStatsMissing =>
      'The details of this figure aren\'t available.';

  @override
  String coachStatWindow(String from, String to) {
    return '$from to $to';
  }

  @override
  String coachStatCoverage(int percent) {
    return 'Data on $percent% of days';
  }

  @override
  String coachStatMix(int precise, int estimated, int reconstructed) {
    return '$precise% precise, $estimated% estimated, $reconstructed% filled in later';
  }

  @override
  String get usageBudgetTitle => 'This month\'s AI budget';

  @override
  String usageSpentOf(String spent, String limit) {
    return 'A\$$spent of A\$$limit';
  }

  @override
  String usagePercent(int percent) {
    return '$percent% of the budget used';
  }

  @override
  String usageResets(String date) {
    return 'Starts again on $date.';
  }

  @override
  String usagePaused(String date) {
    return 'Used up: AI features are paused until $date, or until you raise the budget.';
  }

  @override
  String get usageChangeBudget => 'Change budget';

  @override
  String get usageBudgetHelp => 'Between A\$0 and A\$1,000 a month';

  @override
  String get usageThisMonth => 'This month';

  @override
  String get usageLastMonth => 'Last month';

  @override
  String get usageAllTime => 'All time';

  @override
  String usageByTaskIn(String period) {
    return 'By task · $period';
  }

  @override
  String get usageNone => 'No AI use this month yet.';

  @override
  String get usageNoneThen => 'No AI use in this period.';

  @override
  String get usageHistoryTitle => 'By month';

  @override
  String usageHistoryLine(int calls, String saved) {
    String _temp0 = intl.Intl.pluralLogic(
      calls,
      locale: localeName,
      other: '$calls calls',
      one: '1 call',
    );
    return '$_temp0 · A\$$saved saved';
  }

  @override
  String get usageHistoryNote =>
      'The budget starts again each month. Your AI use is kept for 24 months, so earlier months stay here.';

  @override
  String usageSavedTitleIn(String period) {
    return 'Saved by reusing estimates · $period';
  }

  @override
  String get usageSavedFood => 'Food';

  @override
  String get usageSavedBurns => 'Gym session burns';

  @override
  String usageSavedAud(String amount) {
    return 'A\$$amount saved';
  }

  @override
  String usageSavedLine(int hits, int misses, int rate, String tokens) {
    return '$hits reused · $misses new · $rate% reused · $tokens tokens saved';
  }

  @override
  String get usageSavedNote =>
      'Reused means scaled from an earlier estimate instead of asking the AI again. Each reuse counts as one average call saved.';

  @override
  String get usageTotal => 'Total';

  @override
  String get usageEstimates => 'Costs are estimates from each call\'s tokens.';

  @override
  String get usageTaskFeedback => 'Reactions after logs';

  @override
  String usageTaskLine(int calls, String seconds, int escalated, int reused) {
    String _temp0 = intl.Intl.pluralLogic(
      calls,
      locale: localeName,
      other: '$calls calls',
      one: '1 call',
    );
    return '$_temp0 · $seconds s each · $escalated% escalated · $reused reused';
  }

  @override
  String get usageSave => 'Save';

  @override
  String get proposalsTitle => 'Suggested changes';

  @override
  String get proposalsNone =>
      'Nothing waiting. When your coach suggests a change to what it knows about you, it shows here.';

  @override
  String proposalsWaiting(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other:
          'Your coach has suggested $count changes to what it knows about you.',
      one: 'Your coach has suggested a change to what it knows about you.',
    );
    return '$_temp0';
  }

  @override
  String get proposalsReview => 'Review';

  @override
  String get proposalsReviewOne => 'Review the suggested change';

  @override
  String get proposalsAccept => 'Accept';

  @override
  String get proposalsAcceptSome => 'Accept the ticked changes';

  @override
  String get proposalsReject => 'Reject';

  @override
  String get proposalsAccepted => 'Saved as a new version of the section.';

  @override
  String get proposalsRejected => 'Left as it was.';

  @override
  String get proposalsStale =>
      'You\'ve changed this section since the coach suggested this, so it can only be rejected.';

  @override
  String proposalsAdded(String line) {
    return 'Added: $line';
  }

  @override
  String proposalsRemoved(String line) {
    return 'Removed: $line';
  }

  @override
  String get trainSessions => 'Sessions';

  @override
  String get trainRangeLabel => 'Date range';

  @override
  String get trainRangeThisWeek => 'This week';

  @override
  String get trainRangeLastWeek => 'Last week';

  @override
  String get trainRangeThisMonth => 'This month';

  @override
  String get trainRangeLastMonth => 'Last month';

  @override
  String get trainRangeLast90Days => 'Last 90 days';

  @override
  String get trainRangeThisYear => 'This year';

  @override
  String get trainRangeAll => 'All';

  @override
  String get trainRangePick => 'Pick dates';

  @override
  String trainSessionsCount(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count sessions',
      one: '1 session',
    );
    return '$_temp0';
  }

  @override
  String get trainTime => 'Time';

  @override
  String get trainKcalUnit => 'kcal';

  @override
  String get trainHoursUnit => 'h';

  @override
  String get trainMinutesUnit => 'min';

  @override
  String trainWeekOf(String date) {
    return 'Week of $date';
  }

  @override
  String trainWeekTotals(String sessions, String volume) {
    return '$sessions · $volume kg';
  }

  @override
  String get trainSessionsEmpty => 'No sessions in this range.';

  @override
  String get trainSessionsEmptyHint =>
      'Try a wider range, such as This year or All.';

  @override
  String get trainUnderWayShort => 'Under way';

  @override
  String trainSessionRowSemantics(
    String session,
    String day,
    String volume,
    String change,
  ) {
    return '$session, $day, $volume kg, $change';
  }

  @override
  String get trainEditSession => 'Edit session';

  @override
  String get trainSessionDeleted => 'Session deleted';

  @override
  String get trainDeleteSession => 'Delete session';

  @override
  String get trainDeleteSessionTitle => 'Delete this session?';

  @override
  String get trainDeleteSessionBody =>
      'This deletes the session and its sets for good.';

  @override
  String trainSetTitle(int setNo, String exercise) {
    return 'Set $setNo · $exercise';
  }

  @override
  String trainSetLastTime(String set) {
    return 'Last time: $set';
  }

  @override
  String trainEditSetSemantics(int setNo, String exercise, String set) {
    return 'Set $setNo of $exercise, $set. Edit';
  }

  @override
  String get trainSaveSet => 'Save';

  @override
  String get trainDeleteSet => 'Delete set';

  @override
  String get trainDeleteSetTitle => 'Delete this set?';

  @override
  String get trainDeleteSetBody =>
      'The session\'s volume, records and calories are worked out again without it.';

  @override
  String get syncQueuedWaiting => 'Saved on phone · sends when you\'re online';

  @override
  String get syncQueuedBehindQuestion =>
      'Saved on phone · sends after you answer above';

  @override
  String get syncQueuedSending => 'Sending…';

  @override
  String get syncQueuedExplain =>
      'This hasn\'t been sent yet. It\'s saved on this phone and sends by itself when you\'re back online. Then the coach logs it at the time you wrote it.';

  @override
  String get syncQueuedRemove => 'Remove it';

  @override
  String syncPillOffline(int count) {
    return 'Offline · $count on phone';
  }

  @override
  String syncPillSyncing(int count) {
    return 'Syncing $count';
  }

  @override
  String get syncPillSynced => 'Synced';

  @override
  String syncPillSemantics(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count items saved on this phone, waiting to sync',
      one: '1 item saved on this phone, waiting to sync',
    );
    return '$_temp0';
  }

  @override
  String get syncSheetTitleOffline => 'You\'re offline';

  @override
  String get syncSheetTitleSyncing => 'Syncing';

  @override
  String get syncSheetAllSynced => 'Everything\'s synced';

  @override
  String get syncSheetExplain =>
      'Everything here is saved on this phone. It sends by itself when you\'re back online, then the coach works out calories and burns.';

  @override
  String syncSheetPhotos(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count photos',
      one: '1 photo',
    );
    return '$_temp0';
  }

  @override
  String syncSheetWorkout(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count gym session changes',
      one: '1 gym session change',
    );
    return '$_temp0';
  }

  @override
  String get syncSheetWorkoutNote =>
      'Its start, sets and finish, sent in order';

  @override
  String get syncSheetSyncNow => 'Sync now';

  @override
  String logSynced(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count logs synced',
      one: '1 log synced',
    );
    return '$_temp0';
  }

  @override
  String todayWaitingToSync(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count logs waiting to sync. Totals update once they\'re in.',
      one: '1 log waiting to sync. Totals update once it\'s in.',
    );
    return '$_temp0';
  }

  @override
  String get trainSummaryOnPhone =>
      'Saved on phone. The burn and any records are worked out when you\'re back online.';

  @override
  String get trainKcalWhenOnline => 'When online';

  @override
  String get trainCoachReview => 'Coach\'s review';

  @override
  String get trainReviewWhenOnline =>
      'Your coach reviews this session once it\'s back online.';

  @override
  String get trainReviewAsk => 'Ask your coach to review it';

  @override
  String get settingsConnection => 'Connection';

  @override
  String get healthTitle => 'Connection health';

  @override
  String get healthSettingsSubtitle => 'Check the server, AI and sync';

  @override
  String healthSettingsLast(String summary, String time) {
    return '$summary · checked $time';
  }

  @override
  String get healthSectionPhone => 'Phone and server';

  @override
  String get healthSectionServer => 'Behind the server';

  @override
  String get healthSectionAi => 'AI helpers';

  @override
  String get healthSectionDevice => 'Device data';

  @override
  String get healthHeroWorking => 'Everything\'s working';

  @override
  String get healthHeroAttention => 'Something needs attention';

  @override
  String get healthHeroDown => 'Something isn\'t working';

  @override
  String get healthHeroOffline => 'You\'re offline';

  @override
  String get healthHeroChecking => 'Checking…';

  @override
  String healthCheckedAt(String time) {
    return 'Checked $time';
  }

  @override
  String healthCheckedAtPing(String time, int ms) {
    return 'Checked $time · server $ms ms';
  }

  @override
  String get healthCheckAgain => 'Check again';

  @override
  String get healthChecking => 'Checking…';

  @override
  String get healthStatusWorking => 'Working';

  @override
  String get healthStatusSlow => 'Slow';

  @override
  String get healthStatusAttention => 'Needs attention';

  @override
  String get healthStatusDown => 'Not working';

  @override
  String get healthStatusOff => 'Off';

  @override
  String get healthStatusOffline => 'Offline';

  @override
  String get healthStatusUnknown => 'Not checked';

  @override
  String get healthStatusChecking => 'Checking';

  @override
  String healthAtTime(String time) {
    return 'at $time';
  }

  @override
  String healthOnDay(String day, String time) {
    return 'on $day at $time';
  }

  @override
  String get healthConnection => 'Connection';

  @override
  String get healthSignIn => 'Sign-in';

  @override
  String get healthDatabase => 'Database';

  @override
  String get healthEncryption => 'Data encryption';

  @override
  String get healthAiService => 'AI service';

  @override
  String get healthCoach => 'Coach';

  @override
  String get healthNutritionist => 'Nutritionist';

  @override
  String get healthLogAssistant => 'Log assistant';

  @override
  String get healthAiBudget => 'AI budget';

  @override
  String get healthHealthConnect => 'Health Connect';

  @override
  String get healthBackgroundSync => 'Background sync';

  @override
  String get healthSavedOnPhone => 'Saved on phone';

  @override
  String get healthBackOnline => 'Checked when you\'re back online.';

  @override
  String get healthNoAnswer =>
      'Couldn\'t be checked, because the server didn\'t answer.';

  @override
  String get healthDatabaseNeeded =>
      'Couldn\'t be checked, because the database isn\'t working.';

  @override
  String get healthTryLater =>
      'This is on the server\'s side, so there\'s nothing to change on your phone. Try again in a few minutes.';

  @override
  String get healthServerSetup =>
      'This needs fixing in the server\'s setup, not on your phone.';

  @override
  String healthConnectionOk(int ms) {
    return 'Your phone reaches Relentless in $ms ms.';
  }

  @override
  String healthConnectionWokeUp(int ms, String seconds) {
    return 'Your phone reaches Relentless in $ms ms. The server was asleep and took $seconds s to wake up, which is normal after a quiet spell.';
  }

  @override
  String healthConnectionSlow(int ms) {
    return 'Your phone reaches Relentless, but slowly: $ms ms. Screens will take longer to load.';
  }

  @override
  String get healthConnectionSlowTodo =>
      'A stronger Wi-Fi or mobile signal helps.';

  @override
  String get healthConnectionOffline =>
      'Your phone can\'t reach Relentless right now.';

  @override
  String get healthConnectionOfflineTodo =>
      'Check Wi-Fi or mobile data. What you log is saved on your phone and sends when you\'re back online.';

  @override
  String get healthConnectionTrouble =>
      'Your phone is online, but Relentless didn\'t answer properly.';

  @override
  String get healthConnectionTroubleTodo =>
      'It\'s usually back within a few minutes. What you log is saved on your phone meanwhile.';

  @override
  String get healthSignInOk =>
      'You\'re signed in, so your data loads and saves.';

  @override
  String get healthSignInOut =>
      'Your sign-in has run out, so nothing can load or save.';

  @override
  String get healthSignInOutTodo => 'Sign in again.';

  @override
  String get healthDatabaseOkPlain => 'Where everything you log is kept.';

  @override
  String get healthDatabaseSlowPlain =>
      'Where everything you log is kept. It\'s answering slowly, so screens may take longer to load.';

  @override
  String healthHelperSlowPlain(String role) {
    return '$role It\'s answering slowly.';
  }

  @override
  String healthDatabaseOk(int ms) {
    return 'Where everything you log is kept. It answered in $ms ms.';
  }

  @override
  String healthDatabaseSlow(int ms) {
    return 'Where everything you log is kept. It\'s answering slowly ($ms ms), so screens may take longer to load.';
  }

  @override
  String get healthDatabaseDown =>
      'Where everything you log is kept. It isn\'t answering, so your data can\'t load or save on the server.';

  @override
  String healthEncryptionOk(int ms) {
    return 'Sensitive health notes are encrypted with a key held by Google Cloud. It answered in $ms ms.';
  }

  @override
  String healthEncryptionSlow(int ms) {
    return 'Sensitive health notes are encrypted with a key held by Google Cloud. It\'s answering slowly ($ms ms).';
  }

  @override
  String get healthEncryptionDown =>
      'Sensitive health notes can\'t be encrypted or read right now, so screens that show them may fail.';

  @override
  String get healthEncryptionMissing =>
      'The server has no encryption key set, so sensitive health notes can\'t be saved.';

  @override
  String healthAiServiceOk(int ms) {
    return 'Anthropic, which runs the AI behind your coach, answered in $ms ms.';
  }

  @override
  String healthAiServiceSlow(int ms) {
    return 'Anthropic is answering slowly ($ms ms), so AI replies may take longer.';
  }

  @override
  String get healthAiServiceMissing =>
      'The server has no Anthropic key, so AI features can\'t run. Logging still works.';

  @override
  String get healthAiServiceKeyRejected =>
      'Anthropic refused the server\'s key, so AI features can\'t run. Logging still works.';

  @override
  String get healthAiServiceKeyRejectedTodo =>
      'The key needs replacing in the server\'s setup.';

  @override
  String get healthAiServiceUnreachable =>
      'Anthropic isn\'t answering, so AI features can\'t run right now. Logging still works.';

  @override
  String get healthAiServiceBusy =>
      'Anthropic is busy right now, so AI replies may be slow or fail.';

  @override
  String get healthAiServiceFailed =>
      'Anthropic answered with an error, so AI features may fail.';

  @override
  String get healthCoachRole => 'Your daily briefing, reviews and answers.';

  @override
  String get healthNutritionistRole =>
      'Calories and macros for what you eat and drink.';

  @override
  String get healthLogAssistantRole =>
      'Reads what you type, say or photograph in Log.';

  @override
  String healthHelperOk(String role, String model, int ms) {
    return '$role Uses $model, which answered in $ms ms.';
  }

  @override
  String healthHelperSlow(String role, String model) {
    return '$role Uses $model, which is answering slowly.';
  }

  @override
  String healthHelperOff(String role) {
    return '$role Turned off in its AI settings.';
  }

  @override
  String healthHelperNoConsent(String role) {
    return '$role Off, because you withdrew consent to AI processing. Logging and charts still work.';
  }

  @override
  String healthHelperPaused(String role, String date) {
    return '$role Paused: this month\'s AI budget is used up. It starts again on $date.';
  }

  @override
  String healthHelperNoModel(String role, String model) {
    return '$role Its model, $model, isn\'t available from Anthropic.';
  }

  @override
  String get healthHelperNoModelTodo =>
      'The model this helper uses needs changing in the server\'s setup.';

  @override
  String healthHelperBusy(String role) {
    return '$role Anthropic is busy, so replies may be slow or fail.';
  }

  @override
  String healthHelperCantRun(String role) {
    return '$role Can\'t run right now. See AI service above.';
  }

  @override
  String healthBudgetOk(int percent) {
    return '$percent% of this month\'s AI budget used.';
  }

  @override
  String healthBudgetWarning(int percent, String date) {
    return '$percent% of this month\'s AI budget used. AI features pause at 100% until $date.';
  }

  @override
  String healthBudgetPaused(String date) {
    return 'This month\'s AI budget is used up, so AI features are paused until $date. Logging and charts still work.';
  }

  @override
  String get healthBudgetPausedTodo =>
      'Raise the budget in Usage to carry on now.';

  @override
  String get healthBudgetNoConsent =>
      'Off, because you withdrew consent to AI processing.';

  @override
  String get healthHcOk => 'Connected, and allowed to read in the background.';

  @override
  String get healthHcNoBackground =>
      'Connected, but not allowed to read in the background, so data only comes in when you open the app.';

  @override
  String get healthHcNoBackgroundOk =>
      'Connected. Data comes in when you open the app, since background reading is off.';

  @override
  String get healthHcNotConnected =>
      'Not connected. Connect it to bring in steps, sleep, heart rate and workouts from your watch and phone.';

  @override
  String get healthHcNotInstalled =>
      'Health Connect isn\'t on this phone, so watch and phone data can\'t come in.';

  @override
  String get healthHcNeedsUpdate =>
      'Health Connect needs an update before it can share data.';

  @override
  String get healthHcUnknown => 'Couldn\'t ask Health Connect on this phone.';

  @override
  String healthSyncOk(String when) {
    return 'The last sync reached the server $when.';
  }

  @override
  String get healthSyncNeedsHc => 'Starts once Health Connect is connected.';

  @override
  String get healthSyncNever =>
      'Health Connect is connected, but nothing has reached the server yet.';

  @override
  String healthSyncLate(String when) {
    return 'The last sync reached the server $when. Android may be holding background sync back to save battery.';
  }

  @override
  String get healthSyncLateTodo =>
      'Open the app now and then, or let Relentless run in the background in Android\'s battery settings.';

  @override
  String healthSyncError(String when) {
    return 'Some data failed to read on the last sync, $when.';
  }

  @override
  String get healthSyncErrorTodo =>
      'Health Connect\'s screen shows which data, and why.';

  @override
  String get healthSyncStale =>
      'Syncs arrive, but some data hasn\'t come in lately, for example when the watch hasn\'t synced to the phone.';

  @override
  String get healthSyncStaleTodo =>
      'If you\'ve stopped using a device, ignore its data until it\'s back.';

  @override
  String healthSyncIgnoring(String types) {
    return 'Ignoring $types until they\'re back.';
  }

  @override
  String get healthWaitingNone =>
      'Nothing waiting. Everything you\'ve logged has reached the server.';

  @override
  String healthWaitingOnline(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count items are waiting to send.',
      one: '1 item is waiting to send.',
    );
    return '$_temp0';
  }

  @override
  String healthWaitingOffline(int count) {
    return '$count on phone · sends when you\'re online.';
  }

  @override
  String get healthActionConnect => 'Connect';

  @override
  String get healthActionSetUp => 'Set up';

  @override
  String get healthActionOpenUsage => 'Open Usage';

  @override
  String get healthActionReviewConsent => 'Review consent';

  @override
  String get healthActionSyncNow => 'Sync now';

  @override
  String get healthActionSeeWhich => 'See which';

  @override
  String get healthActionSignIn => 'Sign in';

  @override
  String get healthActionIgnore => 'Ignore until it\'s back';

  @override
  String get healthActionDontWarn => 'Don\'t warn me';

  @override
  String get healthActionWarnAgain => 'Warn me again';

  @override
  String get bodyPhotosTitle => 'Body photos';

  @override
  String get bodyPhotosIntro =>
      'A front and side photo every few weeks shows what the scale and the logs can\'t. Only your body\'s outline and shape are kept, in grey, with no face or background.';

  @override
  String get bodyPhotoTakePair => 'Take front and side';

  @override
  String get bodyPhotoFromGallery => 'From your gallery';

  @override
  String get bodyPhotoHowTo => 'How to';

  @override
  String get bodyPhotoPose => 'Pose';

  @override
  String get bodyPhotoPoseFront => 'Front';

  @override
  String get bodyPhotoPoseSide => 'Side';

  @override
  String get bodyPhotoPoseBack => 'Back';

  @override
  String bodyPhotoNoneYet(String pose) {
    return 'No $pose photos yet.';
  }

  @override
  String bodyPhotoCount(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count photos',
      one: '1 photo',
    );
    return '$_temp0';
  }

  @override
  String get bodyPhotoCompare => 'Compare';

  @override
  String get bodyPhotoPickTwo => 'Choose two photos to compare.';

  @override
  String get bodyPhotoWithdrawTitle => 'Stop body photos';

  @override
  String get bodyPhotoWithdrawBody =>
      'This erases every body photo for good, with its figures. It can\'t be undone.';

  @override
  String get bodyPhotoWithdrawConfirm => 'Erase them all';

  @override
  String get bodyPhotoWithdrawn =>
      'Body photos are off, and every photo is erased.';

  @override
  String get bodyPhotoConsentTitle => 'Before your first body photo';

  @override
  String get bodyPhotoConsentWhy =>
      'Photos are the reality check: when the logs and the scale disagree with how your body is changing, your coach can tell.';

  @override
  String get bodyPhotoConsentKept =>
      'What\'s kept: your body\'s outline, shape, tone and definition, in grey. The background, your face and head, colour and fine detail such as moles and marks are removed.';

  @override
  String get bodyPhotoConsentOriginal =>
      'Your original photo is processed in memory on our server and discarded straight away. It\'s never stored, and never sent to anyone else.';

  @override
  String get bodyPhotoConsentClaude =>
      'Claude checks the processed photo, never the original, for things that make photos hard to compare, like loose clothing. Your coach can look at processed photos while you allow it in Settings.';

  @override
  String get bodyPhotoConsentStored =>
      'Processed photos and their figures are encrypted. They\'re hidden from screenshots and never saved to your phone.';

  @override
  String get bodyPhotoConsentTattoos =>
      'Heavily inked tattoos can still show faintly as shading.';

  @override
  String get bodyPhotoConsentWithdraw =>
      'You can stop at any time from Body photos. That erases every photo for good.';

  @override
  String get bodyPhotoConsentAgree => 'Agree and continue';

  @override
  String get bodyPhotoConsentNotNow => 'Not now';

  @override
  String get bodyPhotoClose => 'Close';

  @override
  String get bodyPhotoSwitchCamera => 'Switch camera';

  @override
  String get bodyPhotoTimer => 'Timer';

  @override
  String get bodyPhotoTimerOff => 'No timer';

  @override
  String bodyPhotoTimerSeconds(int seconds) {
    return '$seconds s';
  }

  @override
  String get bodyPhotoTake => 'Take photo';

  @override
  String get bodyPhotoCancelTimer => 'Stop the timer';

  @override
  String get bodyPhotoNowTheSide => 'Now the side';

  @override
  String get bodyPhotoProcessing => 'Processing your photo…';

  @override
  String get bodyPhotoCantUse => 'This photo can\'t be used';

  @override
  String get bodyPhotoTryAgain => 'Try again';

  @override
  String get bodyPhotoOk => 'OK';

  @override
  String get bodyPhotoCameraPermission =>
      'Relentless needs the camera for body photos. Allow it in your phone\'s settings, or choose a photo from your gallery.';

  @override
  String get bodyPhotoCameraFailed =>
      'The camera couldn\'t be opened. Try again, or choose a photo from your gallery.';

  @override
  String get bodyPhotoNotAnImage => 'That file isn\'t a photo.';

  @override
  String get bodyPhotoWhichPose => 'Which pose is it?';

  @override
  String get bodyPhotoUseThis => 'Use this photo';

  @override
  String get bodyPhotoGuideTitle => 'Keeping photos comparable';

  @override
  String get bodyPhotoGuideDistance =>
      'Prop the phone upright at about waist height, 2.5 to 3 m away, and use the timer.';

  @override
  String get bodyPhotoGuideSame => 'Use the same place and light each time.';

  @override
  String get bodyPhotoGuideClothing =>
      'Wear fitted clothing, such as underwear or swimwear.';

  @override
  String get bodyPhotoGuideFacing =>
      'Stand inside the outline: arms a little away from your body, feet hip-width apart.';

  @override
  String get bodyPhotoGuideSide =>
      'Side on, with your hands on your head so your arms stay clear of your waist.';

  @override
  String get bodyPhotoGuideBreath =>
      'Relax and take the photo after a normal breath out. Don\'t hold your stomach in.';

  @override
  String get bodyPhotoBatchTitle => 'Adding photos';

  @override
  String get bodyPhotoBatchIntro =>
      'Each photo is processed on our server, its pose found, then saved. Originals aren\'t kept.';

  @override
  String bodyPhotoBatchProgress(int current, int total) {
    return '$current of $total';
  }

  @override
  String bodyPhotoBatchSummary(int added, int notAdded) {
    String _temp0 = intl.Intl.pluralLogic(
      added,
      locale: localeName,
      other: '$added added',
      one: '1 added',
    );
    return '$_temp0, $notAdded not added.';
  }

  @override
  String get bodyPhotoBatchWaiting => 'Waiting';

  @override
  String get bodyPhotoBatchFinding => 'Finding your pose…';

  @override
  String get bodyPhotoBatchAdded => 'Added';

  @override
  String bodyPhotoBatchAddedAs(String pose, String day) {
    return '$pose · $day';
  }

  @override
  String get bodyPhotoBatchRemoved => 'Removed';

  @override
  String get bodyPhotoBatchRemove => 'Remove';

  @override
  String get bodyPhotoBatchNotAdded => 'Not added';

  @override
  String get bodyPhotoBatchChoosePose => 'Add with a pose';

  @override
  String get bodyPhotoBatchDone => 'Done';

  @override
  String bodyPhotoSaved(String pose) {
    return '$pose photo saved.';
  }

  @override
  String bodyPhotoResultTitle(String pose) {
    return '$pose photo';
  }

  @override
  String get bodyPhotoProcessedLabel => 'Your processed photo';

  @override
  String get bodyPhotoKeptNote =>
      'This is all that\'s kept. The original is already discarded.';

  @override
  String get bodyPhotoProblemsTitle => 'Harder to compare';

  @override
  String get bodyPhotoSinceLast => 'Since the last photo';

  @override
  String get bodyPhotoFigures => 'Figures, as a share of your height';

  @override
  String get bodyPhotoChangeDate => 'Change date';

  @override
  String get bodyPhotoNote => 'Note';

  @override
  String get bodyPhotoSave => 'Save';

  @override
  String get bodyPhotoSaveAnyway => 'Save anyway';

  @override
  String get bodyPhotoRetake => 'Retake';

  @override
  String bodyPhotoTitle(String pose, String day) {
    return '$pose, $day';
  }

  @override
  String bodyPhotoImageLabel(String pose, String day) {
    return '$pose body photo, $day';
  }

  @override
  String get bodyPhotoErased => 'Erased';

  @override
  String get bodyPhotoEdit => 'Edit';

  @override
  String get bodyPhotoEdited => 'Photo updated.';

  @override
  String get bodyPhotoDelete => 'Delete';

  @override
  String get bodyPhotoDeleted => 'Photo deleted.';

  @override
  String get bodyPhotoDeletedNote =>
      'Deleted. Its image is erased for good after 30 days unless you restore it.';

  @override
  String get bodyPhotoRestore => 'Restore';

  @override
  String get bodyPhotoRestored => 'Photo restored.';

  @override
  String get bodyPhotoEraseTitle => 'Delete for good';

  @override
  String get bodyPhotoEraseBody =>
      'The image and its figures are erased now and can\'t be restored.';

  @override
  String get bodyPhotoEraseConfirm => 'Delete for good';

  @override
  String get bodyPhotoErasedToast => 'Photo erased for good.';

  @override
  String get bodyPhotoCircumferences => 'Circumferences';

  @override
  String bodyPhotoCalibrated(int pairs) {
    String _temp0 = intl.Intl.pluralLogic(
      pairs,
      locale: localeName,
      other: 'from $pairs tapes',
      one: 'from 1 tape',
    );
    return '$_temp0';
  }

  @override
  String get bodyPhotoFromHeight => 'from height';

  @override
  String bodyPhotoCm(String cm, String plusMinus) {
    return '$cm ± $plusMinus cm';
  }

  @override
  String bodyPhotoRatio(String percent, String plusMinus) {
    return '$percent ± $plusMinus %';
  }

  @override
  String bodyPhotoChange(String percent, String plusMinus) {
    return '$percent ± $plusMinus %';
  }

  @override
  String get bodyPhotoRealChange =>
      'A real change: bigger than the uncertainty';

  @override
  String get bodyPhotoAnalysisTitle => 'Fat and muscle';

  @override
  String get bodyPhotoAnalysisReading =>
      'Reading fat and muscle from both photos. This takes about half a minute.';

  @override
  String get bodyPhotoAnalysisReadingOne =>
      'Reading fat and muscle from this photo. This takes about half a minute.';

  @override
  String get bodyPhotoAnalysisOff =>
      'Fat and muscle analysis is turned off in AI settings.';

  @override
  String get bodyPhotoAnalysisNoConsent =>
      'Fat and muscle analysis needs your consent to AI processing.';

  @override
  String get bodyPhotoAnalysisPaused =>
      'AI is paused for this month\'s budget, so fat and muscle can\'t be read now.';

  @override
  String get bodyPhotoAnalysisFailed =>
      'Fat and muscle couldn\'t be read this time.';

  @override
  String get bodyPhotoAnalysisRetry => 'Try again';

  @override
  String get bodyPhotoVerdictFatLoss => 'Fat loss';

  @override
  String get bodyPhotoVerdictMuscleGain => 'Muscle gain';

  @override
  String get bodyPhotoVerdictRecomposition =>
      'Recomposition: less fat, more muscle';

  @override
  String get bodyPhotoVerdictFatGain => 'Fat gain';

  @override
  String get bodyPhotoVerdictMuscleLoss => 'Muscle loss';

  @override
  String get bodyPhotoVerdictFatAndMuscleLoss => 'Less fat and less muscle';

  @override
  String get bodyPhotoVerdictFatAndMuscleGain => 'More fat and more muscle';

  @override
  String get bodyPhotoVerdictNoClearChange => 'No clear change';

  @override
  String get bodyPhotoVerdictSingle => 'This photo';

  @override
  String bodyPhotoConfidenceHigh(int percent) {
    return 'Confident, $percent %';
  }

  @override
  String bodyPhotoConfidenceMedium(int percent) {
    return 'Fairly sure, $percent %';
  }

  @override
  String bodyPhotoConfidenceLow(int percent) {
    return 'Unsure, $percent %';
  }

  @override
  String get bodyPhotoBodyFat => 'Body fat';

  @override
  String bodyPhotoBodyFatRange(String low, String high) {
    return '$low–$high %';
  }

  @override
  String bodyPhotoBodyFatChange(String earlier, String later) {
    return '$earlier → $later';
  }

  @override
  String get bodyPhotoFatKg => 'Fat';

  @override
  String get bodyPhotoLeanKg => 'Lean';

  @override
  String get bodyPhotoWeightKg => 'Weight';

  @override
  String bodyPhotoKgChange(String kg) {
    return '$kg kg';
  }

  @override
  String bodyPhotoKgPlusMinus(String kg) {
    return '± $kg kg, from the body-fat ranges and your weight near each photo';
  }

  @override
  String bodyPhotoDaysApart(int days) {
    String _temp0 = intl.Intl.pluralLogic(
      days,
      locale: localeName,
      other: '$days days apart',
      one: '1 day apart',
    );
    return '$_temp0';
  }

  @override
  String get bodyPhotoRegionShoulders => 'Shoulders';

  @override
  String get bodyPhotoRegionChest => 'Chest';

  @override
  String get bodyPhotoRegionArms => 'Arms';

  @override
  String get bodyPhotoRegionBack => 'Back';

  @override
  String get bodyPhotoRegionWaist => 'Abs and waist';

  @override
  String get bodyPhotoRegionHips => 'Hips and glutes';

  @override
  String get bodyPhotoRegionLegs => 'Legs';

  @override
  String get bodyPhotoRegionFat => 'Fat';

  @override
  String get bodyPhotoRegionMuscle => 'Muscle';

  @override
  String get bodyPhotoLess => 'Less';

  @override
  String get bodyPhotoSame => 'Same';

  @override
  String get bodyPhotoMore => 'More';

  @override
  String get bodyPhotoUnknown => 'Can\'t tell';

  @override
  String get bodyPhotoDefinitionLow => 'Little definition';

  @override
  String get bodyPhotoDefinitionSome => 'Some definition';

  @override
  String get bodyPhotoDefinitionClear => 'Clear definition';

  @override
  String get bodyPhotoDefinitionSharp => 'Sharp definition';

  @override
  String bodyPhotoNotVisible(String regions) {
    return 'Not in view in this pose: $regions';
  }

  @override
  String bodyPhotoLimits(String limits) {
    return 'Less certain because of $limits.';
  }

  @override
  String get bodyPhotoLimitPose => 'a half-turned pose';

  @override
  String get bodyPhotoLimitPartlyInFrame => 'the head or feet out of frame';

  @override
  String get bodyPhotoLimitClothing => 'clothing';

  @override
  String get bodyPhotoLimitLighting => 'lighting';

  @override
  String get bodyPhotoLimitStance => 'stance';

  @override
  String get bodyPhotoLimitCameraAngle => 'the camera angle';

  @override
  String get bodyPhotoLimitPumpOrFlex => 'a flexed or pumped look';

  @override
  String get bodyPhotoLimitOther => 'something else in the photo';

  @override
  String bodyPhotoAnalysedBy(String day) {
    return 'Read by Claude from the processed images on $day. A best estimate, not a scan.';
  }

  @override
  String get bodyPhotoLevelNeck => 'Neck';

  @override
  String get bodyPhotoLevelShoulders => 'Shoulders';

  @override
  String get bodyPhotoLevelChest => 'Chest';

  @override
  String get bodyPhotoLevelUpperArm => 'Upper arm';

  @override
  String get bodyPhotoLevelWaist => 'Waist';

  @override
  String get bodyPhotoLevelHips => 'Hips';

  @override
  String get bodyPhotoLevelThigh => 'Thigh';

  @override
  String get bodyPhotoExcludedArms => 'arms in the way';

  @override
  String get bodyPhotoExcludedThighs => 'thighs touching';

  @override
  String get bodyPhotoExcludedOther => 'not measured';

  @override
  String get bodyPhotoChangeTitle => 'Change';

  @override
  String get bodyPhotoNoChanges => 'No figures measured in both.';

  @override
  String get bodyPhotoOverlay => 'Overlay';

  @override
  String get bodyPhotoSideBySide => 'Side by side';

  @override
  String get bodyPhotoOverlayMix => 'Earlier to later';

  @override
  String get budgetTitle => 'Calories left';

  @override
  String get budgetOnTrack => 'On track';

  @override
  String get budgetBehind => 'Behind target';

  @override
  String get budgetOver => 'Over budget';

  @override
  String get budgetKcalLeft => 'kcal left';

  @override
  String get budgetKcalUnder => 'kcal under budget';

  @override
  String get budgetKcalOver => 'kcal over budget';

  @override
  String budgetLine(String budget, String eaten) {
    return 'Budget $budget kcal · eaten $eaten kcal';
  }

  @override
  String budgetTargetDeficit(String deficit) {
    return 'Target deficit $deficit kcal';
  }

  @override
  String budgetFromLimit(String limit) {
    return 'Your daily limit is $limit kcal';
  }

  @override
  String budgetOnCourseDeficit(String amount) {
    return 'on course for a $amount kcal deficit';
  }

  @override
  String budgetOnCourseSurplus(String amount) {
    return 'on course for a $amount kcal surplus';
  }

  @override
  String budgetDayDeficit(String amount) {
    return 'the day\'s deficit was $amount kcal';
  }

  @override
  String budgetDaySurplus(String amount) {
    return 'the day\'s surplus was $amount kcal';
  }

  @override
  String get budgetBurn => 'Burn: resting burn + active';

  @override
  String get budgetBurnSoFar => 'Burn: today\'s resting burn + active so far';

  @override
  String get budgetLessTarget => 'Target deficit';

  @override
  String get budgetLessImplied => 'Deficit your limit leaves';

  @override
  String get budgetBudget => 'Budget';

  @override
  String get budgetLeft => 'Left';

  @override
  String get budgetRisesNote =>
      'Your budget rises as you move: it counts your active burn so far, from steps, workouts and your watch.';

  @override
  String get holdLevel => 'level';

  @override
  String holdOverLevelAmount(String amount) {
    return '$amount kcal over level';
  }

  @override
  String holdUnderLevelAmount(String amount) {
    return '$amount kcal under level';
  }

  @override
  String get holdOverLevel => 'over level';

  @override
  String get holdUnderLevel => 'under level';

  @override
  String get budgetHolding => 'Holding steady';

  @override
  String budgetOnCourseLevel(String level) {
    return 'on course to finish $level';
  }

  @override
  String budgetDayLevel(String level) {
    return 'the day finished $level';
  }

  @override
  String get budgetHoldingBehind => 'A little over';

  @override
  String get budgetHoldingNote =>
      'You\'re holding steady, so your budget is the day\'s whole burn.';

  @override
  String get budgetLimitBelowBurn => 'Your limit under your burn';

  @override
  String get balanceUnderLevelCaption => 'kcal under level';

  @override
  String get balanceOverLevelCaption => 'kcal over level';

  @override
  String get balanceUnderLevelSoFar => 'kcal under level so far';

  @override
  String get balanceOverLevelSoFar => 'kcal over level so far';

  @override
  String get balanceLevelCaption => 'kcal, level';

  @override
  String get balanceLevelSoFar => 'kcal, level so far';

  @override
  String get smoothedLevelLine => '14-day average: level';

  @override
  String get budgetNoTarget =>
      'Set a target deficit with your coach to see how many calories are left in today\'s budget.';

  @override
  String get budgetSetTarget => 'Set a target';

  @override
  String budgetSemanticsLeft(String amount, String budget, String status) {
    return 'Calories left: $amount kcal of a $budget kcal budget. $status.';
  }

  @override
  String budgetSemanticsOver(String amount, String budget, String status) {
    return 'Calories: $amount kcal over a $budget kcal budget. $status.';
  }

  @override
  String get goalsTitle => 'Your goals';

  @override
  String goalsOnTrack(int count, int total) {
    return '$count of $total on track';
  }

  @override
  String get goalsEmpty =>
      'Set your goals with your coach, and Today shows how each one is going.';

  @override
  String get goalsSetUp => 'Set your goals';

  @override
  String get goalStatusDone => 'Done';

  @override
  String get goalStatusOnTrack => 'On track';

  @override
  String get goalStatusBehind => 'Behind';

  @override
  String get goalStatusOffTrack => 'Off track';

  @override
  String get goalStatusToGo => 'To go';

  @override
  String get goalStatusTooEarly => 'Too early';

  @override
  String get goalStatusNoData => 'No data';

  @override
  String get goalTick => 'Tick';

  @override
  String get goalTicked => 'Done';

  @override
  String goalTickA11y(String name) {
    return 'Tick $name off for this day';
  }

  @override
  String goalUntickA11y(String name) {
    return 'Untick $name for this day';
  }

  @override
  String get goalTickFailed => 'Couldn\'t save that. Try again.';

  @override
  String goalFigureDay(String value, String target, String unit) {
    return '$value of $target $unit';
  }

  @override
  String goalFigureWeek(String value, String target, String unit) {
    return '$value of $target $unit this week';
  }

  @override
  String goalFigureByDate(String value, String unit, String percent) {
    return '$value $unit now · $percent of the way';
  }

  @override
  String goalFigureOngoing(String value, String unit) {
    return '$value $unit, last 7 days';
  }

  @override
  String get goalFigureNoData => 'Nothing to go on yet';

  @override
  String get goalFigureNoWeighIn => 'No weigh-in in the last 7 days';

  @override
  String get goalFigureNoReading => 'No reading in the last 7 days';

  @override
  String goalFigureFewWeighIns(String value, String unit) {
    return '$value $unit · too few weigh-ins to see the trend';
  }

  @override
  String goalFigureFewReadings(String value, String unit) {
    return '$value $unit · too few readings to see the trend';
  }

  @override
  String get goalFigureNotMeasured => 'The app can\'t measure this yet';

  @override
  String goalHabitTicked(int count) {
    return 'Ticked · $count-day streak';
  }

  @override
  String get goalHabitNotYet => 'Not ticked yet';

  @override
  String get goalHabitMissed => 'Not ticked';

  @override
  String goalHabitWeek(int count, String target) {
    return '$count of $target days this week';
  }

  @override
  String get goalStarted => 'Started';

  @override
  String get goalPaceToday => 'Pace line today';

  @override
  String goalAhead(String amount) {
    return '$amount ahead';
  }

  @override
  String goalBehindBy(String amount) {
    return '$amount behind';
  }

  @override
  String get goalNeeded => 'Needed from here';

  @override
  String goalPerWeek(String amount) {
    return '$amount a week';
  }

  @override
  String goalDue(String date) {
    return 'Due $date';
  }

  @override
  String get goalPeriod => 'Period';

  @override
  String get goalPace => 'Pace so far';

  @override
  String goalLastDays(int count) {
    return 'Last $count days';
  }

  @override
  String goalLastWeeks(int count) {
    return 'Last $count weeks';
  }

  @override
  String get goalTarget => 'Target';

  @override
  String get goalLastTwoWeeks => 'Last 2 weeks';

  @override
  String get goalNoDateHint =>
      'No date set, so it\'s judged by which way it\'s heading. Give it a date in Edit goal to judge it by pace.';

  @override
  String get goalSeeTrends => 'See in Trends';

  @override
  String goalHistoryA11y(int done, int count) {
    return '$done of $count on track';
  }

  @override
  String get editToday => 'Edit Today';

  @override
  String get editTodayHint =>
      'Drag to reorder. Your goals\' order is their priority.';

  @override
  String get editTodayGoals => 'Your goals';

  @override
  String get editTodayCards => 'Standard cards';

  @override
  String editTodayShow(String name) {
    return 'Show $name on Today';
  }

  @override
  String get editTodayHiddenGoal => 'Hidden from Today, still tracked';

  @override
  String get editTodaySaveFailed => 'Couldn\'t save the layout. Try again.';

  @override
  String get todayCardEnergy => 'Energy ring';

  @override
  String get todayCardBudget => 'Calories left';

  @override
  String get todayCardMacros => 'Protein';

  @override
  String get todayCardMetrics => 'Metrics';

  @override
  String get todayCardTimeline => 'Timeline';

  @override
  String get todayCardCoach => 'A line from your coach';

  @override
  String get todayCardSession => 'Next gym session';

  @override
  String get todayMetricsEdit => 'Choose metrics';

  @override
  String todayMetricsAverage(String value) {
    return '7-day avg $value';
  }

  @override
  String todayMetricsPerWeek(String value) {
    return '$value a week';
  }

  @override
  String todayMetricsActiveWeek(String value, String target) {
    return '$value of $target a week';
  }

  @override
  String get editTodayMetrics => 'Metrics';

  @override
  String editTodayMetricsHint(int max) {
    return 'The tiles on the Metrics card, up to $max. Drag to reorder.';
  }

  @override
  String get editTodayMetricsEmpty =>
      'No metrics, so the card is hidden. Add one to show it.';

  @override
  String get editTodayAddMetric => 'Add a metric';

  @override
  String editTodayRemoveMetric(String name) {
    return 'Remove $name';
  }

  @override
  String editTodayMetricsFull(int max) {
    return 'The card holds $max. Remove one to add another.';
  }

  @override
  String get addMetricTitle => 'Add a metric';

  @override
  String get addMetricNoRecent => 'No recent data';

  @override
  String get addMetricNoRecentNote => 'Nothing in the last 30 days yet';

  @override
  String get addMetricNone => 'Every metric is already on the card.';

  @override
  String get metricGroupBody => 'Body';

  @override
  String get metricGroupActivity => 'Activity';

  @override
  String get metricGroupFood => 'Food and drink';

  @override
  String get metricGroupEnergy => 'Energy';

  @override
  String get metricGroupSleep => 'Sleep';

  @override
  String get metricGroupHeart => 'Heart';

  @override
  String get metricActiveBurn => 'Active burn';

  @override
  String get metricSugar => 'Sugar';

  @override
  String get metricAlcohol => 'Alcohol';

  @override
  String get metricRestingBurn => 'Resting burn';

  @override
  String get metricEnergyOut => 'Energy out';

  @override
  String get metricTimeInBed => 'Time in bed';

  @override
  String get metricDeepSleep => 'Deep sleep';

  @override
  String get metricLightSleep => 'Light sleep';

  @override
  String get metricRemSleep => 'REM sleep';

  @override
  String get metricAwake => 'Awake';

  @override
  String get metricHeartAvg => 'Average heart rate';

  @override
  String get metricHeartMin => 'Lowest heart rate';

  @override
  String get metricHeartMax => 'Highest heart rate';

  @override
  String get stdDrinks => 'std drinks';

  @override
  String get coachLineTitle => 'Your coach';

  @override
  String get coachLineLoading => 'Checking for today\'s briefing…';

  @override
  String get coachLineHeading => 'Today\'s briefing';

  @override
  String get coachLineAlertHeading => 'A health note for you';

  @override
  String get coachLineOpen =>
      'Not written yet. Your coach writes it when you open Coach.';

  @override
  String get coachLineAlert =>
      'Your coach has spotted something worth a look today.';

  @override
  String get coachLinePaused => 'Your coach is paused for now.';

  @override
  String get coachLineWritten => 'Your coach has written today\'s briefing.';

  @override
  String get coachLineRead => 'Read today\'s briefing';

  @override
  String get coachLineReadAlert => 'Read it in Coach';

  @override
  String get coachLineGoToCoach => 'Open Coach';

  @override
  String get coachLinePausedWhy => 'See why in Coach';

  @override
  String get coachLineUnavailable =>
      'Couldn\'t check for today\'s briefing just now.';

  @override
  String get vitalsResting => 'Resting heart rate';

  @override
  String get bpm => 'bpm';

  @override
  String get nextSessionLabel => 'Next session';

  @override
  String get nextSessionTitle => 'Your next workout';

  @override
  String get nextSessionUnderWay => 'Under way. Tap to carry on.';

  @override
  String get nextSessionReady => 'Ready when you are.';

  @override
  String nextSessionToBeat(String volume) {
    return '$volume kg to beat';
  }

  @override
  String get nextSessionNone =>
      'Nothing planned. Your watch workouts count on their own.';

  @override
  String editTodayCovers(String name) {
    return 'Shows your goal: $name';
  }

  @override
  String trendsGoalsHitDays(int count, int total) {
    return '$count of $total days on track';
  }

  @override
  String trendsGoalsHitWeeks(int count, int total) {
    return '$count of $total weeks on track';
  }

  @override
  String trendsGoalsHitPeriods(int count, int total) {
    return '$count of $total on track';
  }

  @override
  String trendsGoalsStreak(int count) {
    return '$count-day streak';
  }

  @override
  String trendsGoalsA11y(String name, String status, String hits) {
    return '$name: $status. $hits';
  }

  @override
  String get goalEdit => 'Edit goal';

  @override
  String get goalsEdit => 'Edit your goals';

  @override
  String get logAskCoachNotice =>
      'That sounds like a question for your coach. Log records what you eat, drink and do, and your coach answers questions.';

  @override
  String get logAskCoach => 'Ask your coach';

  @override
  String get askOrLogTitle => 'Log this?';

  @override
  String get askOrLogBody =>
      'This reads like something to record. Log records what you eat, drink and do, and your coach answers questions.';

  @override
  String get askOrLogLog => 'Log it';

  @override
  String get askOrLogAsk => 'Ask your coach about it';

  @override
  String get trainQuickWorkout => 'Quick workout';

  @override
  String get trainQuickWorkoutBody =>
      'No plan needed. Start now and add exercises as you go.';

  @override
  String get trainQuickWorkoutStart => 'Start a workout';

  @override
  String get trainQuickWorkoutName => 'Workout';

  @override
  String get trainWatchCounts =>
      'Workouts your watch records, such as runs, walks and classes, count on their own once your phone syncs. Start one here when you want to log sets.';

  @override
  String get trainAddToSession => 'Add an exercise';

  @override
  String get trainAddToSessionShort => 'Exercise';

  @override
  String get trainFirstExerciseTitle => 'What are you doing first?';

  @override
  String get trainFirstExerciseBody =>
      'Pick an exercise from your library. Add more as you go. Each one only goes in this workout.';

  @override
  String get close => 'Close';

  @override
  String termHelpLabel(String term) {
    return '$term. Tap to see what it means';
  }

  @override
  String get termBlock => 'What\'s a block?';

  @override
  String get termBlockMeaning =>
      'A block is a run of weeks that follows one plan, such as four weeks of the same sessions with the weights going up a little each week. When it ends, you start the next one, often by copying it.';

  @override
  String get termVolumeMeaning =>
      'Volume is everything you lifted in a session added up: weight times reps, for every set. Beating it means you did a bit more work than last time.';

  @override
  String get termE1rmMeaning =>
      'Est. 1RM is the most you could probably lift once, worked out from a set of several reps. It lets you compare a heavy set of 3 with a lighter set of 10, so you can see strength going up without testing a true maximum.';

  @override
  String get workingYourNumbers => 'Your numbers';

  @override
  String get workingHow => 'How it\'s worked out';

  @override
  String get workingBreakdown => 'What it\'s made of';

  @override
  String get workingPartNotCounted => 'Not counted';

  @override
  String get logShortcutMeasurements => 'Measurements';

  @override
  String get trendsBodyPhotosBody =>
      'See how your shape is changing, side by side';

  @override
  String get gymAttendance => 'Gym attendance';

  @override
  String get gymDaysAWeek => 'days a week';

  @override
  String get gymAverageFullWeeks => 'Average, full weeks';

  @override
  String get gymThisWeekSoFar => 'This week so far';

  @override
  String gymDays(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: 'days',
      one: 'day',
    );
    return '$_temp0';
  }

  @override
  String gymOfGoal(int count, int goal) {
    return '$count of $goal';
  }

  @override
  String gymGoalLine(int goal) {
    return 'Goal $goal';
  }

  @override
  String gymGoalHit(int goal, int count, int total) {
    return 'Dashed line: goal of $goal, hit $count of $total weeks';
  }

  @override
  String get gymOneADay => 'Train sessions and watch gym workouts, once a day';

  @override
  String gymAverageA11y(String average) {
    return 'Average $average days a week';
  }

  @override
  String gymThisWeekA11y(int count) {
    String _temp0 = intl.Intl.pluralLogic(
      count,
      locale: localeName,
      other: '$count days',
      one: '1 day',
    );
    return '$_temp0 this week so far';
  }

  @override
  String gymThisWeekGoalA11y(int count, int goal) {
    return '$count of $goal days this week so far';
  }

  @override
  String gymGoalHitA11y(int goal, int count, int total) {
    return 'Goal of $goal reached $count of $total weeks';
  }

  @override
  String get blockCoachCardTitle => 'Build it with the coach';

  @override
  String get blockCoachCardBody =>
      'A few quick questions, then a block to review';

  @override
  String get blockCoachNextOne => 'Build the next one with the coach';

  @override
  String get blockCoachBuiltWith => 'Built with the coach';

  @override
  String get blockCoachTitle => 'Build with the coach';

  @override
  String get blockCoachStarting => 'Reading your goals and training';

  @override
  String get blockCoachDrafting => 'Building your block';

  @override
  String get blockCoachRefining => 'Making the change';

  @override
  String get blockCoachTakesAFewSeconds => 'Takes a few seconds';

  @override
  String blockCoachBuildsOn(String name) {
    return 'Builds on $name';
  }

  @override
  String get blockCoachGoWith => 'Here\'s what I\'ll go with';

  @override
  String get blockCoachGoWithHint => 'Tap a line to change it.';

  @override
  String get blockCoachTapToChange => 'Tap to change';

  @override
  String get blockCoachYourAnswer => 'Your answer';

  @override
  String get blockCoachLooksRight => 'Looks right';

  @override
  String get blockCoachBuildNow => 'Build it now';

  @override
  String get blockCoachPause => 'Pause';

  @override
  String get blockCoachSkip => 'Skip';

  @override
  String get blockCoachDone => 'Done';

  @override
  String get blockCoachTellCoach => 'Or tell the coach';

  @override
  String blockCoachRange(String min, String max) {
    return 'From $min to $max';
  }

  @override
  String blockCoachQuestionN(int n, int total) {
    return 'Question $n of $total';
  }

  @override
  String get blockCoachFailed => 'The coach couldn\'t build this block';

  @override
  String get blockCoachBackToBlock => 'Back to the block';

  @override
  String get blockCoachWhatChanged => 'What changed';

  @override
  String get blockCoachCoachAsks => 'The coach asks';

  @override
  String blockCoachShape(int weeks, int sessions) {
    String _temp0 = intl.Intl.pluralLogic(
      weeks,
      locale: localeName,
      other: '$weeks weeks',
      one: '1 week',
    );
    String _temp1 = intl.Intl.pluralLogic(
      sessions,
      locale: localeName,
      other: '$sessions sessions',
      one: '1 session',
    );
    return '$_temp0 · $_temp1 a week';
  }

  @override
  String get blockCoachWhy => 'Why this block';

  @override
  String blockCoachMinutes(int minutes) {
    return 'about $minutes min';
  }

  @override
  String get blockCoachNew => 'new';

  @override
  String blockCoachRestMinutes(int minutes) {
    return 'rest $minutes min';
  }

  @override
  String blockCoachRestSeconds(int seconds) {
    return 'rest $seconds s';
  }

  @override
  String get blockCoachWeeklySets => 'Weekly sets by muscle group';

  @override
  String get blockCoachWeeklySetsHint =>
      'Against your weekly average over the last 4 weeks';

  @override
  String blockCoachWas(String sets) {
    return 'was $sets';
  }

  @override
  String get blockCoachNoHistory => 'none logged';

  @override
  String get blockCoachUse => 'Use this block';

  @override
  String get blockCoachKeepRefining => 'Keep refining';

  @override
  String get blockCoachStartOver => 'Start over';

  @override
  String get blockCoachUndo => 'Undo';

  @override
  String get blockCoachDiscard => 'Discard this interview';

  @override
  String get blockCoachRefineTitle => 'What would you change?';

  @override
  String get blockCoachRefineHint =>
      'Say it in your own words, or start from a suggestion.';

  @override
  String get blockCoachRefineField => 'What to change';

  @override
  String get blockCoachRefineSend => 'Change it';

  @override
  String get blockCoachChipFewerDays => 'Fewer days';

  @override
  String get blockCoachChipShorter => 'Shorter sessions';

  @override
  String get blockCoachChipMore => 'More of my priority muscles';

  @override
  String get blockCoachChipSwap => 'Swap an exercise';

  @override
  String get blockCoachChipEasier => 'Easier first week';

  @override
  String get blockCoachSwapHint =>
      'Swapping one exercise is quicker in the builder, after Use this block.';

  @override
  String get coachTaskBlockInterview => 'Block interviews';

  @override
  String get coachTaskBlockDraft => 'Block drafts';
}
