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
  String get profileSettings => 'Settings';

  @override
  String get profileDataPrivacy => 'Data & privacy';

  @override
  String get profileUsage => 'Usage';
}
