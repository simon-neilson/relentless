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
      'This deletes your account and all of its data for good. It can\'t be undone. Export your data first if you want a copy.\n\nEnter your password to confirm.';

  @override
  String get privacyDeleteConfirm => 'Delete account';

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
  String get tourCoachTitle => 'A coach built around you';

  @override
  String get tourCoachBody =>
      'Tell it your goals, your health, your training rules and how blunt you like it. You get a morning briefing, session reviews and a weekly review, on your terms.';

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
  String get passwordHint => '12 to 128 characters';

  @override
  String get showPassword => 'Show password';

  @override
  String get hidePassword => 'Hide password';

  @override
  String get validationEmail => 'Enter your email address';

  @override
  String get validationPassword => 'Enter your password';

  @override
  String get validationPasswordLength => 'Use 12 to 128 characters';

  @override
  String get validationInviteCode => 'Enter your invite code';

  @override
  String get signInTitle => 'Welcome back';

  @override
  String get signInButton => 'Sign in';

  @override
  String get signInCreateAccount => 'New here? Create an account';

  @override
  String get registerTitle => 'Create your account';

  @override
  String get registerIntro =>
      'Relentless is invite-only for now. Enter the code you were given.';

  @override
  String get registerButton => 'Create account';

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
      'Let reminders say what they\'re about, such as which measurement is due. Off keeps health details out of notifications.';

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
  String get coachSectionDraft => 'Draft';

  @override
  String get coachSectionActive => 'Active';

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
      'Tap the pencil to write this section. A guided interview that builds it with you arrives in a coming update.';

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
  String get coachTaskWeeklyReview => 'Weekly review';

  @override
  String get coachTaskAsk => 'Your questions';

  @override
  String get coachSectionEdit => 'Edit';

  @override
  String get coachSectionMoreActions => 'More';

  @override
  String get coachSectionMakeActive => 'Make active';

  @override
  String get coachSectionMakeDraft => 'Back to draft';

  @override
  String get coachSectionArchive => 'Archive';

  @override
  String get coachSectionActiveHint =>
      'Your coach only uses sections that are active. Make this one active from the menu when it\'s ready.';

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
  String get coverageItemCore => 'Core';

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
  String get coverageUseful => 'Useful';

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
    return '$covered of $total core';
  }

  @override
  String profileCoverage(int percent) {
    return '$percent% of your context covered';
  }

  @override
  String get trainActive => 'Active';

  @override
  String get trainAddSet => 'Add set';

  @override
  String get trainAllSetsDone => 'All sets done';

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
  String get trainFinishBody =>
      'Sets still to do are left out. You can edit the session afterwards.';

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
  String trainNowSuggested(String set) {
    return 'Now · suggested $set';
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
  String get trainSuggested => 'suggested';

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
  String trainOfflinePending(int count) {
    return 'Offline · $count to sync';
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
    return 'Set $number, to do, suggested $today. Tap to do it now.';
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
  String get trainCopiedFrom => 'Copied from your last block';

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
  String get trainRecordsLabel => 'Records';

  @override
  String get trainHeaviest => 'Heaviest';

  @override
  String get trainBestE1rm => 'Best est. 1RM';

  @override
  String get trainBestVolume => 'Most volume in a session';

  @override
  String get trainStalled => 'No new best for';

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
  String get trainSessionsDone => 'Sessions done';

  @override
  String get trainBlockVolumeLabel => 'Block volume';

  @override
  String get trainSessionsAcrossWeeks => 'Each session across the weeks';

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
  String trainMostRepsAt(String load) {
    return 'Most reps at $load kg';
  }

  @override
  String trainWeeksCount(int count) {
    return '$count weeks';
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
  String trainAgainstBlock(String block) {
    return 'Against $block';
  }

  @override
  String trainNoStalls(int weeks) {
    return 'Nothing has gone $weeks weeks without a new best.';
  }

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
}
