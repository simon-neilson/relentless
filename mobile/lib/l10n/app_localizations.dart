import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:intl/intl.dart' as intl;

import 'app_localizations_en.dart';

// ignore_for_file: type=lint

/// Callers can lookup localized strings with an instance of AppLocalizations
/// returned by `AppLocalizations.of(context)`.
///
/// Applications need to include `AppLocalizations.delegate()` in their app's
/// `localizationDelegates` list, and the locales they support in the app's
/// `supportedLocales` list. For example:
///
/// ```dart
/// import 'l10n/app_localizations.dart';
///
/// return MaterialApp(
///   localizationsDelegates: AppLocalizations.localizationsDelegates,
///   supportedLocales: AppLocalizations.supportedLocales,
///   home: MyApplicationHome(),
/// );
/// ```
///
/// ## Update pubspec.yaml
///
/// Please make sure to update your pubspec.yaml to include the following
/// packages:
///
/// ```yaml
/// dependencies:
///   # Internationalization support.
///   flutter_localizations:
///     sdk: flutter
///   intl: any # Use the pinned version from flutter_localizations
///
///   # Rest of dependencies
/// ```
///
/// ## iOS Applications
///
/// iOS applications define key application metadata, including supported
/// locales, in an Info.plist file that is built into the application bundle.
/// To configure the locales supported by your app, you’ll need to edit this
/// file.
///
/// First, open your project’s ios/Runner.xcworkspace Xcode workspace file.
/// Then, in the Project Navigator, open the Info.plist file under the Runner
/// project’s Runner folder.
///
/// Next, select the Information Property List item, select Add Item from the
/// Editor menu, then select Localizations from the pop-up menu.
///
/// Select and expand the newly-created Localizations item then, for each
/// locale your application supports, add a new item and select the locale
/// you wish to add from the pop-up menu in the Value field. This list should
/// be consistent with the languages listed in the AppLocalizations.supportedLocales
/// property.
abstract class AppLocalizations {
  AppLocalizations(String locale)
    : localeName = intl.Intl.canonicalizedLocale(locale.toString());

  final String localeName;

  static AppLocalizations of(BuildContext context) {
    return Localizations.of<AppLocalizations>(context, AppLocalizations)!;
  }

  static const LocalizationsDelegate<AppLocalizations> delegate =
      _AppLocalizationsDelegate();

  /// A list of this localizations delegate along with the default localizations
  /// delegates.
  ///
  /// Returns a list of localizations delegates containing this delegate along with
  /// GlobalMaterialLocalizations.delegate, GlobalCupertinoLocalizations.delegate,
  /// and GlobalWidgetsLocalizations.delegate.
  ///
  /// Additional delegates can be added by appending to this list in
  /// MaterialApp. This list does not have to be used at all if a custom list
  /// of delegates is preferred or required.
  static const List<LocalizationsDelegate<dynamic>> localizationsDelegates =
      <LocalizationsDelegate<dynamic>>[
        delegate,
        GlobalMaterialLocalizations.delegate,
        GlobalCupertinoLocalizations.delegate,
        GlobalWidgetsLocalizations.delegate,
      ];

  /// A list of this localizations delegate's supported locales.
  static const List<Locale> supportedLocales = <Locale>[Locale('en')];

  /// The app's name. Not translated.
  ///
  /// In en, this message translates to:
  /// **'Relentless'**
  String get appTitle;

  /// Screen-reader hint on the splash: tapping anywhere skips it.
  ///
  /// In en, this message translates to:
  /// **'skip the intro'**
  String get splashSkipHint;

  /// No description provided for @tabToday.
  ///
  /// In en, this message translates to:
  /// **'Today'**
  String get tabToday;

  /// No description provided for @tabLog.
  ///
  /// In en, this message translates to:
  /// **'Log'**
  String get tabLog;

  /// No description provided for @tabTrain.
  ///
  /// In en, this message translates to:
  /// **'Train'**
  String get tabTrain;

  /// No description provided for @tabTrends.
  ///
  /// In en, this message translates to:
  /// **'Trends'**
  String get tabTrends;

  /// No description provided for @tabCoach.
  ///
  /// In en, this message translates to:
  /// **'Coach'**
  String get tabCoach;

  /// Screen-reader label for a bottom-bar tab.
  ///
  /// In en, this message translates to:
  /// **'{label}, tab {position} of {count}'**
  String tabSemantics(String label, int position, int count);

  /// Screen-reader label for the avatar button that opens Profile.
  ///
  /// In en, this message translates to:
  /// **'Profile'**
  String get openProfile;

  /// Label on a placeholder card. The milestone is a code such as M6.
  ///
  /// In en, this message translates to:
  /// **'Coming in {milestone}'**
  String comingIn(String milestone);

  /// No description provided for @todayPlaceholder.
  ///
  /// In en, this message translates to:
  /// **'Your energy ring, macros, timeline and watch metrics will live here.'**
  String get todayPlaceholder;

  /// No description provided for @logPlaceholder.
  ///
  /// In en, this message translates to:
  /// **'Chat with your coach to log food, drink, activity and measurements, for any day.'**
  String get logPlaceholder;

  /// No description provided for @trainPlaceholder.
  ///
  /// In en, this message translates to:
  /// **'Your next session, live logging with the rest timer, and your training blocks.'**
  String get trainPlaceholder;

  /// No description provided for @trendsPlaceholder.
  ///
  /// In en, this message translates to:
  /// **'Your body and energy chart, with the working behind every figure.'**
  String get trendsPlaceholder;

  /// No description provided for @coachPlaceholder.
  ///
  /// In en, this message translates to:
  /// **'Your morning briefing, weekly reviews, and anything you want to ask.'**
  String get coachPlaceholder;

  /// No description provided for @profileTitle.
  ///
  /// In en, this message translates to:
  /// **'Profile'**
  String get profileTitle;

  /// No description provided for @profileYourCoach.
  ///
  /// In en, this message translates to:
  /// **'Your coach'**
  String get profileYourCoach;

  /// No description provided for @profileDataPrivacy.
  ///
  /// In en, this message translates to:
  /// **'Data & privacy'**
  String get profileDataPrivacy;

  /// No description provided for @profileUsage.
  ///
  /// In en, this message translates to:
  /// **'Usage'**
  String get profileUsage;

  /// No description provided for @errorOffline.
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t reach Relentless. Check your connection and try again.'**
  String get errorOffline;

  /// No description provided for @errorUnexpected.
  ///
  /// In en, this message translates to:
  /// **'Something went wrong. Try again.'**
  String get errorUnexpected;

  /// No description provided for @tryAgain.
  ///
  /// In en, this message translates to:
  /// **'Try again'**
  String get tryAgain;

  /// No description provided for @tourSkip.
  ///
  /// In en, this message translates to:
  /// **'Skip'**
  String get tourSkip;

  /// No description provided for @tourNext.
  ///
  /// In en, this message translates to:
  /// **'Next'**
  String get tourNext;

  /// No description provided for @tourBack.
  ///
  /// In en, this message translates to:
  /// **'Back'**
  String get tourBack;

  /// No description provided for @tourDone.
  ///
  /// In en, this message translates to:
  /// **'Done'**
  String get tourDone;

  /// No description provided for @tourGetStarted.
  ///
  /// In en, this message translates to:
  /// **'Get started'**
  String get tourGetStarted;

  /// No description provided for @tourHaveAccount.
  ///
  /// In en, this message translates to:
  /// **'I already have an account'**
  String get tourHaveAccount;

  /// No description provided for @tourSignIn.
  ///
  /// In en, this message translates to:
  /// **'Sign in'**
  String get tourSignIn;

  /// Screen-reader label for the tour dots.
  ///
  /// In en, this message translates to:
  /// **'Step {step} of {count}'**
  String tourStepOf(int step, int count);

  /// No description provided for @tourWelcomeTitle.
  ///
  /// In en, this message translates to:
  /// **'Welcome to Relentless'**
  String get tourWelcomeTitle;

  /// No description provided for @tourWelcomeBody.
  ///
  /// In en, this message translates to:
  /// **'Your personal AI health coach. It keeps your numbers exact and coaches you the way you want to be coached.'**
  String get tourWelcomeBody;

  /// No description provided for @tourLogTitle.
  ///
  /// In en, this message translates to:
  /// **'Log it in seconds'**
  String get tourLogTitle;

  /// No description provided for @tourLogBody.
  ///
  /// In en, this message translates to:
  /// **'Just say or type what you had, like \"two flat whites and a banana\". Or snap a photo of your meal or the label, or tap a favourite.'**
  String get tourLogBody;

  /// No description provided for @tourNeverBlankTitle.
  ///
  /// In en, this message translates to:
  /// **'Never a blank day'**
  String get tourNeverBlankTitle;

  /// No description provided for @tourNeverBlankBody.
  ///
  /// In en, this message translates to:
  /// **'Not sure of the details? The coach asks a quick question or makes a sensible estimate, and shows how sure it is. Missed a few days? Fill them in later.'**
  String get tourNeverBlankBody;

  /// No description provided for @tourTrainTitle.
  ///
  /// In en, this message translates to:
  /// **'Train to beat last time'**
  String get tourTrainTitle;

  /// No description provided for @tourTrainBody.
  ///
  /// In en, this message translates to:
  /// **'Every set sits next to last week\'s. Big + and − buttons, a rest timer that starts itself, and a bar that fills as you close in on last time\'s volume.'**
  String get tourTrainBody;

  /// No description provided for @tourWatchTitle.
  ///
  /// In en, this message translates to:
  /// **'Your watch does the rest'**
  String get tourWatchTitle;

  /// No description provided for @tourWatchBody.
  ///
  /// In en, this message translates to:
  /// **'Connect Health Connect, and your steps, workouts, sleep and heart rate arrive on their own. If the watch missed something, just tell the coach.'**
  String get tourWatchBody;

  /// No description provided for @tourNumbersTitle.
  ///
  /// In en, this message translates to:
  /// **'Numbers you can trust'**
  String get tourNumbersTitle;

  /// No description provided for @tourNumbersBody.
  ///
  /// In en, this message translates to:
  /// **'The app does the maths, not the AI. Trend weight, energy balance and your daily burn come from tested formulas. Tap any number to see how it was worked out.'**
  String get tourNumbersBody;

  /// No description provided for @tourCoachTitle.
  ///
  /// In en, this message translates to:
  /// **'A coach built around you'**
  String get tourCoachTitle;

  /// No description provided for @tourCoachBody.
  ///
  /// In en, this message translates to:
  /// **'Tell it your goals, your health, your training rules and how blunt you like it. You get a morning briefing, session reviews and a weekly review, on your terms.'**
  String get tourCoachBody;

  /// No description provided for @tourPrivacyTitle.
  ///
  /// In en, this message translates to:
  /// **'Your data stays yours'**
  String get tourPrivacyTitle;

  /// No description provided for @tourPrivacyBody.
  ///
  /// In en, this message translates to:
  /// **'It\'s encrypted, never sold or used for ads, and you can export or delete it at any time. Nothing about your health is stored until you agree.'**
  String get tourPrivacyBody;

  /// No description provided for @fieldEmail.
  ///
  /// In en, this message translates to:
  /// **'Email'**
  String get fieldEmail;

  /// No description provided for @fieldPassword.
  ///
  /// In en, this message translates to:
  /// **'Password'**
  String get fieldPassword;

  /// No description provided for @fieldInviteCode.
  ///
  /// In en, this message translates to:
  /// **'Invite code'**
  String get fieldInviteCode;

  /// No description provided for @fieldPreferredName.
  ///
  /// In en, this message translates to:
  /// **'What should your coach call you?'**
  String get fieldPreferredName;

  /// No description provided for @fieldOptional.
  ///
  /// In en, this message translates to:
  /// **'Optional'**
  String get fieldOptional;

  /// No description provided for @passwordHint.
  ///
  /// In en, this message translates to:
  /// **'12 to 128 characters'**
  String get passwordHint;

  /// No description provided for @showPassword.
  ///
  /// In en, this message translates to:
  /// **'Show password'**
  String get showPassword;

  /// No description provided for @hidePassword.
  ///
  /// In en, this message translates to:
  /// **'Hide password'**
  String get hidePassword;

  /// No description provided for @validationEmail.
  ///
  /// In en, this message translates to:
  /// **'Enter your email address'**
  String get validationEmail;

  /// No description provided for @validationPassword.
  ///
  /// In en, this message translates to:
  /// **'Enter your password'**
  String get validationPassword;

  /// No description provided for @validationPasswordLength.
  ///
  /// In en, this message translates to:
  /// **'Use 12 to 128 characters'**
  String get validationPasswordLength;

  /// No description provided for @validationInviteCode.
  ///
  /// In en, this message translates to:
  /// **'Enter your invite code'**
  String get validationInviteCode;

  /// No description provided for @signInTitle.
  ///
  /// In en, this message translates to:
  /// **'Welcome back'**
  String get signInTitle;

  /// No description provided for @signInButton.
  ///
  /// In en, this message translates to:
  /// **'Sign in'**
  String get signInButton;

  /// No description provided for @signInCreateAccount.
  ///
  /// In en, this message translates to:
  /// **'New here? Create an account'**
  String get signInCreateAccount;

  /// No description provided for @registerTitle.
  ///
  /// In en, this message translates to:
  /// **'Create your account'**
  String get registerTitle;

  /// No description provided for @registerIntro.
  ///
  /// In en, this message translates to:
  /// **'Relentless is invite-only for now. Enter the code you were given.'**
  String get registerIntro;

  /// No description provided for @registerButton.
  ///
  /// In en, this message translates to:
  /// **'Create account'**
  String get registerButton;

  /// No description provided for @registerHaveAccount.
  ///
  /// In en, this message translates to:
  /// **'Already have an account? Sign in'**
  String get registerHaveAccount;

  /// Shown under the form. The timezone is an IANA name such as Australia/Sydney.
  ///
  /// In en, this message translates to:
  /// **'Timezone: {timezone}'**
  String registerTimezone(String timezone);

  /// No description provided for @consentTitle.
  ///
  /// In en, this message translates to:
  /// **'Before we start'**
  String get consentTitle;

  /// No description provided for @consentIntro.
  ///
  /// In en, this message translates to:
  /// **'Relentless needs your agreement to these four things. Nothing about your health is stored until you agree.'**
  String get consentIntro;

  /// No description provided for @consentTermsTitle.
  ///
  /// In en, this message translates to:
  /// **'Terms of use'**
  String get consentTermsTitle;

  /// No description provided for @consentTermsBody.
  ///
  /// In en, this message translates to:
  /// **'How Relentless works and the rules for using it. It\'s a coach, not a doctor: it never diagnoses or changes medication, and it defers to your clinicians.'**
  String get consentTermsBody;

  /// No description provided for @consentPrivacyTitle.
  ///
  /// In en, this message translates to:
  /// **'Privacy notice'**
  String get consentPrivacyTitle;

  /// No description provided for @consentPrivacyBody.
  ///
  /// In en, this message translates to:
  /// **'What\'s collected and why, where it\'s kept, who processes it, and your right to export or delete it at any time.'**
  String get consentPrivacyBody;

  /// No description provided for @consentHealthTitle.
  ///
  /// In en, this message translates to:
  /// **'Store my health information'**
  String get consentHealthTitle;

  /// No description provided for @consentHealthBody.
  ///
  /// In en, this message translates to:
  /// **'Your food, training, body measurements and watch data, encrypted and kept for you alone. Never sold or used for ads.'**
  String get consentHealthBody;

  /// No description provided for @consentAiTitle.
  ///
  /// In en, this message translates to:
  /// **'Use AI coaching from Anthropic'**
  String get consentAiTitle;

  /// No description provided for @consentAiBody.
  ///
  /// In en, this message translates to:
  /// **'To coach you, Relentless sends what each task needs to Claude, Anthropic\'s AI. Anthropic processes it outside Australia, in the United States.'**
  String get consentAiBody;

  /// No description provided for @consentVersion.
  ///
  /// In en, this message translates to:
  /// **'Version {version}'**
  String consentVersion(int version);

  /// No description provided for @consentAgree.
  ///
  /// In en, this message translates to:
  /// **'Agree and continue'**
  String get consentAgree;

  /// No description provided for @signOut.
  ///
  /// In en, this message translates to:
  /// **'Sign out'**
  String get signOut;

  /// No description provided for @lockTitle.
  ///
  /// In en, this message translates to:
  /// **'Relentless is locked'**
  String get lockTitle;

  /// No description provided for @lockUnlock.
  ///
  /// In en, this message translates to:
  /// **'Unlock'**
  String get lockUnlock;

  /// Shown in the system fingerprint or face prompt.
  ///
  /// In en, this message translates to:
  /// **'Unlock Relentless'**
  String get lockReason;

  /// No description provided for @lockFailed.
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t confirm it\'s you. Try again.'**
  String get lockFailed;

  /// No description provided for @profileSettingsTitle.
  ///
  /// In en, this message translates to:
  /// **'Settings'**
  String get profileSettingsTitle;

  /// No description provided for @settingsAppLock.
  ///
  /// In en, this message translates to:
  /// **'App lock'**
  String get settingsAppLock;

  /// No description provided for @settingsAppLockBody.
  ///
  /// In en, this message translates to:
  /// **'Ask for your fingerprint, face or screen lock when you come back to Relentless.'**
  String get settingsAppLockBody;

  /// No description provided for @settingsAppLockUnavailable.
  ///
  /// In en, this message translates to:
  /// **'Set up a fingerprint, face or screen lock on your phone to use app lock.'**
  String get settingsAppLockUnavailable;

  /// No description provided for @settingsLockAfter.
  ///
  /// In en, this message translates to:
  /// **'Lock after'**
  String get settingsLockAfter;

  /// No description provided for @lockAfterImmediately.
  ///
  /// In en, this message translates to:
  /// **'Immediately'**
  String get lockAfterImmediately;

  /// No description provided for @lockAfterMinutes.
  ///
  /// In en, this message translates to:
  /// **'{minutes, plural, =1{1 minute} other{{minutes} minutes}}'**
  String lockAfterMinutes(int minutes);

  /// No description provided for @settingsTour.
  ///
  /// In en, this message translates to:
  /// **'Take the tour again'**
  String get settingsTour;

  /// No description provided for @settingsAccount.
  ///
  /// In en, this message translates to:
  /// **'Account'**
  String get settingsAccount;

  /// No description provided for @settingsSecurity.
  ///
  /// In en, this message translates to:
  /// **'Security'**
  String get settingsSecurity;
}

class _AppLocalizationsDelegate
    extends LocalizationsDelegate<AppLocalizations> {
  const _AppLocalizationsDelegate();

  @override
  Future<AppLocalizations> load(Locale locale) {
    return SynchronousFuture<AppLocalizations>(lookupAppLocalizations(locale));
  }

  @override
  bool isSupported(Locale locale) =>
      <String>['en'].contains(locale.languageCode);

  @override
  bool shouldReload(_AppLocalizationsDelegate old) => false;
}

AppLocalizations lookupAppLocalizations(Locale locale) {
  // Lookup logic when only language code is specified.
  switch (locale.languageCode) {
    case 'en':
      return AppLocalizationsEn();
  }

  throw FlutterError(
    'AppLocalizations.delegate failed to load unsupported locale "$locale". This is likely '
    'an issue with the localizations generation tool. Please file an issue '
    'on GitHub with a reproducible sample app and the gen-l10n configuration '
    'that was used.',
  );
}
