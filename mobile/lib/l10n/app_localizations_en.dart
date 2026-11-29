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
  String get settingsTour => 'Take the tour again';

  @override
  String get settingsAccount => 'Account';

  @override
  String get settingsSecurity => 'Security';
}
