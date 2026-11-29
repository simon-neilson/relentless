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
      'Tap the pencil to write this section, or let your coach interview you and draft it.';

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
  String get interviewStart => 'Interview me';

  @override
  String get interviewResume => 'Carry on with the interview';

  @override
  String get interviewCardTitle => 'Build this with your coach';

  @override
  String get interviewCardBody =>
      'A few quick questions, one at a time. Your coach drafts the section from your answers, and nothing changes until you approve it.';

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
  String get interviewSkip => 'Skip';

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
  String get interviewDraftNow => 'Draft the section now';

  @override
  String get interviewDiscard => 'Throw this interview away';

  @override
  String get interviewFollowUp => 'Follow-up';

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
  String get interviewDoneTitle => 'That\'s everything for now';

  @override
  String get interviewDoneBody =>
      'Your coach has what it needs. Next it drafts the section for you to check.';

  @override
  String get interviewDraftIt => 'Draft my section';

  @override
  String get interviewDrafting => 'Drafting your section';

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
  String get targetName => 'Name';

  @override
  String get targetMetric => 'What\'s measured';

  @override
  String get targetComparator => 'Rule';

  @override
  String get targetAtLeast => 'At least';

  @override
  String get targetAtMost => 'At most';

  @override
  String get targetEqual => 'Exactly';

  @override
  String get targetBetween => 'Between';

  @override
  String get targetValue => 'Value';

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
  String get targetByDate => 'By a date';

  @override
  String get targetOngoing => 'Ongoing';

  @override
  String get targetDueDate => 'Due date';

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
}
