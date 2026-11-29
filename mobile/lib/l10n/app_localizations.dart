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

  /// No description provided for @profileYourDetails.
  ///
  /// In en, this message translates to:
  /// **'Your details'**
  String get profileYourDetails;

  /// No description provided for @privacyConsentsHeading.
  ///
  /// In en, this message translates to:
  /// **'Your consents'**
  String get privacyConsentsHeading;

  /// No description provided for @privacyConsentAgreed.
  ///
  /// In en, this message translates to:
  /// **'Version {version} · agreed {date}'**
  String privacyConsentAgreed(int version, String date);

  /// No description provided for @privacyConsentWithdrawn.
  ///
  /// In en, this message translates to:
  /// **'Withdrawn {date}'**
  String privacyConsentWithdrawn(String date);

  /// No description provided for @privacyConsentNotAgreed.
  ///
  /// In en, this message translates to:
  /// **'Not agreed'**
  String get privacyConsentNotAgreed;

  /// No description provided for @privacyWithdraw.
  ///
  /// In en, this message translates to:
  /// **'Withdraw'**
  String get privacyWithdraw;

  /// No description provided for @privacyAgreeAgain.
  ///
  /// In en, this message translates to:
  /// **'Agree again'**
  String get privacyAgreeAgain;

  /// No description provided for @privacyAgree.
  ///
  /// In en, this message translates to:
  /// **'Agree'**
  String get privacyAgree;

  /// No description provided for @privacyCancel.
  ///
  /// In en, this message translates to:
  /// **'Cancel'**
  String get privacyCancel;

  /// No description provided for @privacyWithdrawAiTitle.
  ///
  /// In en, this message translates to:
  /// **'Stop AI coaching?'**
  String get privacyWithdrawAiTitle;

  /// No description provided for @privacyWithdrawAiBody.
  ///
  /// In en, this message translates to:
  /// **'Relentless will stop sending anything to Anthropic, so your coach and the other AI features stop. Logging by hand and your charts keep working. You can agree again here at any time.'**
  String get privacyWithdrawAiBody;

  /// No description provided for @privacyWithdrawHealthTitle.
  ///
  /// In en, this message translates to:
  /// **'Stop storing health information?'**
  String get privacyWithdrawHealthTitle;

  /// No description provided for @privacyWithdrawHealthBody.
  ///
  /// In en, this message translates to:
  /// **'Relentless can\'t work without storing what you log, so it will ask you to agree again before you can carry on. What\'s already stored stays until you delete your account.'**
  String get privacyWithdrawHealthBody;

  /// No description provided for @privacyYourDataHeading.
  ///
  /// In en, this message translates to:
  /// **'Your data'**
  String get privacyYourDataHeading;

  /// No description provided for @privacyExport.
  ///
  /// In en, this message translates to:
  /// **'Export my data'**
  String get privacyExport;

  /// No description provided for @privacyExportBody.
  ///
  /// In en, this message translates to:
  /// **'A copy of everything Relentless holds about you, as a JSON file to save or send.'**
  String get privacyExportBody;

  /// No description provided for @privacyDelete.
  ///
  /// In en, this message translates to:
  /// **'Delete my account'**
  String get privacyDelete;

  /// No description provided for @privacyDeleteBody.
  ///
  /// In en, this message translates to:
  /// **'Removes your account and its data.'**
  String get privacyDeleteBody;

  /// No description provided for @privacyDeleteTitle.
  ///
  /// In en, this message translates to:
  /// **'Delete your account?'**
  String get privacyDeleteTitle;

  /// No description provided for @privacyDeleteWarning.
  ///
  /// In en, this message translates to:
  /// **'This deletes your account and all of its data for good. It can\'t be undone. Export your data first if you want a copy.\n\nEnter your password to confirm.'**
  String get privacyDeleteWarning;

  /// No description provided for @privacyDeleteConfirm.
  ///
  /// In en, this message translates to:
  /// **'Delete account'**
  String get privacyDeleteConfirm;

  /// No description provided for @profileSetupTitle.
  ///
  /// In en, this message translates to:
  /// **'About you'**
  String get profileSetupTitle;

  /// No description provided for @profileDetailsIntro.
  ///
  /// In en, this message translates to:
  /// **'Your coach uses these for its starting estimates. Leave out anything you\'d rather not give: you can add or change it later in Profile.'**
  String get profileDetailsIntro;

  /// No description provided for @profileUnits.
  ///
  /// In en, this message translates to:
  /// **'Units'**
  String get profileUnits;

  /// No description provided for @profileUnitsMetric.
  ///
  /// In en, this message translates to:
  /// **'Metric'**
  String get profileUnitsMetric;

  /// No description provided for @profileUnitsImperial.
  ///
  /// In en, this message translates to:
  /// **'Imperial'**
  String get profileUnitsImperial;

  /// No description provided for @profileDateOfBirth.
  ///
  /// In en, this message translates to:
  /// **'Date of birth'**
  String get profileDateOfBirth;

  /// No description provided for @profileSex.
  ///
  /// In en, this message translates to:
  /// **'Sex'**
  String get profileSex;

  /// No description provided for @profileSexFemale.
  ///
  /// In en, this message translates to:
  /// **'Female'**
  String get profileSexFemale;

  /// No description provided for @profileSexMale.
  ///
  /// In en, this message translates to:
  /// **'Male'**
  String get profileSexMale;

  /// No description provided for @profileSexHelp.
  ///
  /// In en, this message translates to:
  /// **'Used to estimate the energy you burn.'**
  String get profileSexHelp;

  /// No description provided for @profileHeight.
  ///
  /// In en, this message translates to:
  /// **'Height'**
  String get profileHeight;

  /// No description provided for @profileHeightCm.
  ///
  /// In en, this message translates to:
  /// **'Height (cm)'**
  String get profileHeightCm;

  /// No description provided for @profileHeightFeet.
  ///
  /// In en, this message translates to:
  /// **'Feet'**
  String get profileHeightFeet;

  /// No description provided for @profileHeightInches.
  ///
  /// In en, this message translates to:
  /// **'Inches'**
  String get profileHeightInches;

  /// No description provided for @profileHeightRangeMetric.
  ///
  /// In en, this message translates to:
  /// **'Enter a height between 50 and 272 cm'**
  String get profileHeightRangeMetric;

  /// No description provided for @profileHeightRangeImperial.
  ///
  /// In en, this message translates to:
  /// **'Enter a height between 1 ft 8 in and 8 ft 11 in'**
  String get profileHeightRangeImperial;

  /// No description provided for @profileSaveAndContinue.
  ///
  /// In en, this message translates to:
  /// **'Save and continue'**
  String get profileSaveAndContinue;

  /// No description provided for @profileSave.
  ///
  /// In en, this message translates to:
  /// **'Save'**
  String get profileSave;

  /// No description provided for @profileSkip.
  ///
  /// In en, this message translates to:
  /// **'Skip for now'**
  String get profileSkip;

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

  /// No description provided for @settingsReminders.
  ///
  /// In en, this message translates to:
  /// **'Reminders'**
  String get settingsReminders;

  /// No description provided for @reminderMorning.
  ///
  /// In en, this message translates to:
  /// **'Morning briefing'**
  String get reminderMorning;

  /// No description provided for @reminderMorningBody.
  ///
  /// In en, this message translates to:
  /// **'A reminder that opens today\'s briefing.'**
  String get reminderMorningBody;

  /// No description provided for @reminderEvening.
  ///
  /// In en, this message translates to:
  /// **'Evening nudge'**
  String get reminderEvening;

  /// No description provided for @reminderEveningBody.
  ///
  /// In en, this message translates to:
  /// **'A nudge to finish logging the day.'**
  String get reminderEveningBody;

  /// No description provided for @reminderTime.
  ///
  /// In en, this message translates to:
  /// **'Time'**
  String get reminderTime;

  /// No description provided for @reminderMorningTimeHelp.
  ///
  /// In en, this message translates to:
  /// **'Morning briefing reminder'**
  String get reminderMorningTimeHelp;

  /// No description provided for @reminderEveningTimeHelp.
  ///
  /// In en, this message translates to:
  /// **'Evening nudge'**
  String get reminderEveningTimeHelp;

  /// No description provided for @reminderLockScreenDetails.
  ///
  /// In en, this message translates to:
  /// **'Details on the lock screen'**
  String get reminderLockScreenDetails;

  /// No description provided for @reminderLockScreenDetailsBody.
  ///
  /// In en, this message translates to:
  /// **'Let reminders say what they\'re about, such as which measurement is due. Off keeps health details out of notifications.'**
  String get reminderLockScreenDetailsBody;

  /// No description provided for @reminderNotificationsOff.
  ///
  /// In en, this message translates to:
  /// **'Notifications are off'**
  String get reminderNotificationsOff;

  /// No description provided for @reminderNotificationsOffBody.
  ///
  /// In en, this message translates to:
  /// **'Reminders can\'t show until you allow notifications for Relentless.'**
  String get reminderNotificationsOffBody;

  /// No description provided for @reminderNotificationsAllow.
  ///
  /// In en, this message translates to:
  /// **'Allow'**
  String get reminderNotificationsAllow;

  /// No description provided for @reminderNotificationsDenied.
  ///
  /// In en, this message translates to:
  /// **'Notifications are still off. You can allow them in Android\'s settings.'**
  String get reminderNotificationsDenied;

  /// No description provided for @reminderOpenSettings.
  ///
  /// In en, this message translates to:
  /// **'Open settings'**
  String get reminderOpenSettings;

  /// No description provided for @reminderExact.
  ///
  /// In en, this message translates to:
  /// **'Reminders may run late'**
  String get reminderExact;

  /// No description provided for @reminderExactBody.
  ///
  /// In en, this message translates to:
  /// **'Android can hold them back a few minutes. Allow alarms and reminders for Relentless to get them on time.'**
  String get reminderExactBody;

  /// Notification title. Shown on the lock screen, so it must never mention health details (FR-NOT-02).
  ///
  /// In en, this message translates to:
  /// **'Your morning briefing'**
  String get reminderMorningNotificationTitle;

  /// No description provided for @reminderMorningNotificationBody.
  ///
  /// In en, this message translates to:
  /// **'Tap to open today\'s briefing.'**
  String get reminderMorningNotificationBody;

  /// The name of the notification category in Android's settings.
  ///
  /// In en, this message translates to:
  /// **'Morning briefing'**
  String get reminderMorningChannel;

  /// Notification title. Shown on the lock screen, so it must never mention health details (FR-NOT-02).
  ///
  /// In en, this message translates to:
  /// **'Finish today\'s log'**
  String get reminderEveningNotificationTitle;

  /// No description provided for @reminderEveningNotificationBody.
  ///
  /// In en, this message translates to:
  /// **'Add anything you haven\'t logged yet.'**
  String get reminderEveningNotificationBody;

  /// No description provided for @reminderEveningChannel.
  ///
  /// In en, this message translates to:
  /// **'Evening nudge'**
  String get reminderEveningChannel;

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

  /// No description provided for @profileHealthConnectProbe.
  ///
  /// In en, this message translates to:
  /// **'Health Connect probe'**
  String get profileHealthConnectProbe;

  /// No description provided for @profileHealthConnectProbeBody.
  ///
  /// In en, this message translates to:
  /// **'Which data types this phone shares'**
  String get profileHealthConnectProbeBody;

  /// No description provided for @hcProbeTitle.
  ///
  /// In en, this message translates to:
  /// **'Health Connect probe'**
  String get hcProbeTitle;

  /// No description provided for @hcProbeIntro.
  ///
  /// In en, this message translates to:
  /// **'Asks Health Connect for read access to every data type Relentless might use, then shows which ones this phone shares and how far back each goes. It reads only dates and app names, and nothing is stored or sent.'**
  String get hcProbeIntro;

  /// No description provided for @hcRun.
  ///
  /// In en, this message translates to:
  /// **'Ask for access and run'**
  String get hcRun;

  /// No description provided for @hcRunAgain.
  ///
  /// In en, this message translates to:
  /// **'Run again'**
  String get hcRunAgain;

  /// No description provided for @hcOpenSettings.
  ///
  /// In en, this message translates to:
  /// **'Open Health Connect'**
  String get hcOpenSettings;

  /// No description provided for @hcCopy.
  ///
  /// In en, this message translates to:
  /// **'Copy results'**
  String get hcCopy;

  /// No description provided for @hcCopied.
  ///
  /// In en, this message translates to:
  /// **'Results copied. They hold dates and app names only.'**
  String get hcCopied;

  /// No description provided for @hcInstall.
  ///
  /// In en, this message translates to:
  /// **'Get Health Connect'**
  String get hcInstall;

  /// No description provided for @hcNotInstalled.
  ///
  /// In en, this message translates to:
  /// **'Health Connect isn\'t on this phone. Get it from the Play Store, then come back.'**
  String get hcNotInstalled;

  /// No description provided for @hcNeedsUpdate.
  ///
  /// In en, this message translates to:
  /// **'Health Connect needs an update before Relentless can use it.'**
  String get hcNeedsUpdate;

  /// No description provided for @hcResults.
  ///
  /// In en, this message translates to:
  /// **'{shared} of {count} types have data'**
  String hcResults(int shared, int count);

  /// No description provided for @hcHistoryGranted.
  ///
  /// In en, this message translates to:
  /// **'History beyond 30 days: allowed'**
  String get hcHistoryGranted;

  /// No description provided for @hcHistoryNotGranted.
  ///
  /// In en, this message translates to:
  /// **'History beyond 30 days: not allowed, so only the last 30 days show'**
  String get hcHistoryNotGranted;

  /// No description provided for @hcNotShared.
  ///
  /// In en, this message translates to:
  /// **'Not shared'**
  String get hcNotShared;

  /// No description provided for @hcNoData.
  ///
  /// In en, this message translates to:
  /// **'Shared, but no records'**
  String get hcNoData;

  /// No description provided for @hcFailed.
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t read it: {error}'**
  String hcFailed(String error);

  /// The date of the oldest record, and how long ago that was.
  ///
  /// In en, this message translates to:
  /// **'Since {date} ({days, plural, =0{today} =1{1 day} other{{days} days}})'**
  String hcSince(String date, int days);

  /// No description provided for @hcLatest.
  ///
  /// In en, this message translates to:
  /// **'Latest {date}'**
  String hcLatest(String date);

  /// No description provided for @hcLastWeek.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =0{No records} =1{1 record} other{{count} records}} in the last 7 days'**
  String hcLastWeek(int count);

  /// No description provided for @hcDefaultOn.
  ///
  /// In en, this message translates to:
  /// **'Default on'**
  String get hcDefaultOn;

  /// No description provided for @hcDefaultOff.
  ///
  /// In en, this message translates to:
  /// **'Default off'**
  String get hcDefaultOff;

  /// No description provided for @hcSteps.
  ///
  /// In en, this message translates to:
  /// **'Steps'**
  String get hcSteps;

  /// No description provided for @hcExercise.
  ///
  /// In en, this message translates to:
  /// **'Exercise sessions'**
  String get hcExercise;

  /// No description provided for @hcActiveCalories.
  ///
  /// In en, this message translates to:
  /// **'Active calories'**
  String get hcActiveCalories;

  /// No description provided for @hcTotalCalories.
  ///
  /// In en, this message translates to:
  /// **'Total calories'**
  String get hcTotalCalories;

  /// No description provided for @hcDistance.
  ///
  /// In en, this message translates to:
  /// **'Distance'**
  String get hcDistance;

  /// No description provided for @hcFloors.
  ///
  /// In en, this message translates to:
  /// **'Floors climbed'**
  String get hcFloors;

  /// No description provided for @hcHeartRate.
  ///
  /// In en, this message translates to:
  /// **'Heart rate'**
  String get hcHeartRate;

  /// No description provided for @hcRestingHeartRate.
  ///
  /// In en, this message translates to:
  /// **'Resting heart rate'**
  String get hcRestingHeartRate;

  /// No description provided for @hcHeartRateVariability.
  ///
  /// In en, this message translates to:
  /// **'Heart rate variability'**
  String get hcHeartRateVariability;

  /// No description provided for @hcBloodPressure.
  ///
  /// In en, this message translates to:
  /// **'Blood pressure'**
  String get hcBloodPressure;

  /// No description provided for @hcOxygenSaturation.
  ///
  /// In en, this message translates to:
  /// **'Oxygen saturation'**
  String get hcOxygenSaturation;

  /// No description provided for @hcSleep.
  ///
  /// In en, this message translates to:
  /// **'Sleep'**
  String get hcSleep;

  /// No description provided for @hcWeight.
  ///
  /// In en, this message translates to:
  /// **'Weight'**
  String get hcWeight;

  /// No description provided for @hcBodyFat.
  ///
  /// In en, this message translates to:
  /// **'Body fat'**
  String get hcBodyFat;

  /// No description provided for @hcLeanMass.
  ///
  /// In en, this message translates to:
  /// **'Lean body mass'**
  String get hcLeanMass;

  /// No description provided for @hcBasalMetabolicRate.
  ///
  /// In en, this message translates to:
  /// **'Basal metabolic rate'**
  String get hcBasalMetabolicRate;

  /// No description provided for @hcRespiratoryRate.
  ///
  /// In en, this message translates to:
  /// **'Respiratory rate'**
  String get hcRespiratoryRate;

  /// No description provided for @hcBodyTemperature.
  ///
  /// In en, this message translates to:
  /// **'Body temperature'**
  String get hcBodyTemperature;

  /// No description provided for @hcVo2Max.
  ///
  /// In en, this message translates to:
  /// **'VO2 max'**
  String get hcVo2Max;

  /// No description provided for @hcBloodGlucose.
  ///
  /// In en, this message translates to:
  /// **'Blood glucose'**
  String get hcBloodGlucose;

  /// No description provided for @hcHydration.
  ///
  /// In en, this message translates to:
  /// **'Hydration'**
  String get hcHydration;

  /// No description provided for @coachIntro.
  ///
  /// In en, this message translates to:
  /// **'What your coach knows about you, one section at a time.'**
  String get coachIntro;

  /// No description provided for @coachSectionNotStarted.
  ///
  /// In en, this message translates to:
  /// **'Not started'**
  String get coachSectionNotStarted;

  /// No description provided for @coachSectionDraft.
  ///
  /// In en, this message translates to:
  /// **'Draft'**
  String get coachSectionDraft;

  /// No description provided for @coachSectionActive.
  ///
  /// In en, this message translates to:
  /// **'Active'**
  String get coachSectionActive;

  /// No description provided for @coachSectionArchived.
  ///
  /// In en, this message translates to:
  /// **'Archived'**
  String get coachSectionArchived;

  /// No description provided for @coachSectionUpdated.
  ///
  /// In en, this message translates to:
  /// **'Updated {date}'**
  String coachSectionUpdated(String date);

  /// No description provided for @coachSectionEmptyTitle.
  ///
  /// In en, this message translates to:
  /// **'Nothing here yet'**
  String get coachSectionEmptyTitle;

  /// No description provided for @coachSectionEmptyBody.
  ///
  /// In en, this message translates to:
  /// **'Tap the pencil to write this section. A guided interview that builds it with you arrives in a coming update.'**
  String get coachSectionEmptyBody;

  /// No description provided for @coachSectionCoversHeading.
  ///
  /// In en, this message translates to:
  /// **'What goes here'**
  String get coachSectionCoversHeading;

  /// No description provided for @coachSectionUsedForHeading.
  ///
  /// In en, this message translates to:
  /// **'Used for'**
  String get coachSectionUsedForHeading;

  /// No description provided for @coachSectionUsedForNone.
  ///
  /// In en, this message translates to:
  /// **'Nothing yet'**
  String get coachSectionUsedForNone;

  /// No description provided for @coachSectionDatesHeading.
  ///
  /// In en, this message translates to:
  /// **'Active dates'**
  String get coachSectionDatesHeading;

  /// No description provided for @coachSectionDatesAlways.
  ///
  /// In en, this message translates to:
  /// **'Always'**
  String get coachSectionDatesAlways;

  /// No description provided for @coachSectionDatesFrom.
  ///
  /// In en, this message translates to:
  /// **'From {from}'**
  String coachSectionDatesFrom(String from);

  /// No description provided for @coachSectionDatesUntil.
  ///
  /// In en, this message translates to:
  /// **'Until {to}'**
  String coachSectionDatesUntil(String to);

  /// No description provided for @coachSectionDatesRange.
  ///
  /// In en, this message translates to:
  /// **'{from} to {to}'**
  String coachSectionDatesRange(String from, String to);

  /// No description provided for @coachSectionMissing.
  ///
  /// In en, this message translates to:
  /// **'This section isn\'t available any more.'**
  String get coachSectionMissing;

  /// No description provided for @coachTaskAssistant.
  ///
  /// In en, this message translates to:
  /// **'Logging by chat or voice'**
  String get coachTaskAssistant;

  /// No description provided for @coachTaskPhoto.
  ///
  /// In en, this message translates to:
  /// **'Photo logging'**
  String get coachTaskPhoto;

  /// No description provided for @coachTaskBackfill.
  ///
  /// In en, this message translates to:
  /// **'Filling in past days'**
  String get coachTaskBackfill;

  /// No description provided for @coachTaskImportMap.
  ///
  /// In en, this message translates to:
  /// **'File imports'**
  String get coachTaskImportMap;

  /// No description provided for @coachTaskInterview.
  ///
  /// In en, this message translates to:
  /// **'Guided interview'**
  String get coachTaskInterview;

  /// No description provided for @coachTaskContextExtract.
  ///
  /// In en, this message translates to:
  /// **'Reading your uploads'**
  String get coachTaskContextExtract;

  /// No description provided for @coachTaskBriefing.
  ///
  /// In en, this message translates to:
  /// **'Daily briefing'**
  String get coachTaskBriefing;

  /// No description provided for @coachTaskSessionReview.
  ///
  /// In en, this message translates to:
  /// **'Session reviews'**
  String get coachTaskSessionReview;

  /// No description provided for @coachTaskWeeklyReview.
  ///
  /// In en, this message translates to:
  /// **'Weekly review'**
  String get coachTaskWeeklyReview;

  /// No description provided for @coachTaskAsk.
  ///
  /// In en, this message translates to:
  /// **'Your questions'**
  String get coachTaskAsk;

  /// No description provided for @coachSectionEdit.
  ///
  /// In en, this message translates to:
  /// **'Edit'**
  String get coachSectionEdit;

  /// No description provided for @coachSectionMoreActions.
  ///
  /// In en, this message translates to:
  /// **'More'**
  String get coachSectionMoreActions;

  /// No description provided for @coachSectionMakeActive.
  ///
  /// In en, this message translates to:
  /// **'Make active'**
  String get coachSectionMakeActive;

  /// No description provided for @coachSectionMakeDraft.
  ///
  /// In en, this message translates to:
  /// **'Back to draft'**
  String get coachSectionMakeDraft;

  /// No description provided for @coachSectionArchive.
  ///
  /// In en, this message translates to:
  /// **'Archive'**
  String get coachSectionArchive;

  /// No description provided for @coachSectionActiveHint.
  ///
  /// In en, this message translates to:
  /// **'Your coach only uses sections that are active. Make this one active from the menu when it\'s ready.'**
  String get coachSectionActiveHint;

  /// No description provided for @coachSectionEncrypted.
  ///
  /// In en, this message translates to:
  /// **'Stored encrypted'**
  String get coachSectionEncrypted;

  /// No description provided for @coachSectionDraftNotice.
  ///
  /// In en, this message translates to:
  /// **'You have an unsaved draft of this section.'**
  String get coachSectionDraftNotice;

  /// No description provided for @coachSectionContinueEditing.
  ///
  /// In en, this message translates to:
  /// **'Continue'**
  String get coachSectionContinueEditing;

  /// No description provided for @coachEditorTitle.
  ///
  /// In en, this message translates to:
  /// **'Edit section'**
  String get coachEditorTitle;

  /// No description provided for @coachEditorSave.
  ///
  /// In en, this message translates to:
  /// **'Save'**
  String get coachEditorSave;

  /// No description provided for @coachEditorSaved.
  ///
  /// In en, this message translates to:
  /// **'Saved as version {version}'**
  String coachEditorSaved(int version);

  /// No description provided for @coachEditorTitleLabel.
  ///
  /// In en, this message translates to:
  /// **'Title'**
  String get coachEditorTitleLabel;

  /// No description provided for @coachEditorBodyLabel.
  ///
  /// In en, this message translates to:
  /// **'What your coach should know'**
  String get coachEditorBodyLabel;

  /// No description provided for @coachEditorDraftRestored.
  ///
  /// In en, this message translates to:
  /// **'This is your unsaved draft.'**
  String get coachEditorDraftRestored;

  /// No description provided for @coachEditorDraftOutOfDate.
  ///
  /// In en, this message translates to:
  /// **'This section has changed since you started this draft. Saving replaces the newer text.'**
  String get coachEditorDraftOutOfDate;

  /// No description provided for @coachEditorDiscard.
  ///
  /// In en, this message translates to:
  /// **'Discard'**
  String get coachEditorDiscard;

  /// No description provided for @coachEditorHeading.
  ///
  /// In en, this message translates to:
  /// **'Heading'**
  String get coachEditorHeading;

  /// No description provided for @coachEditorBullets.
  ///
  /// In en, this message translates to:
  /// **'Bulleted list'**
  String get coachEditorBullets;

  /// No description provided for @coachEditorNumbers.
  ///
  /// In en, this message translates to:
  /// **'Numbered list'**
  String get coachEditorNumbers;

  /// No description provided for @coachEditorTable.
  ///
  /// In en, this message translates to:
  /// **'Table'**
  String get coachEditorTable;

  /// No description provided for @coachEditorDate.
  ///
  /// In en, this message translates to:
  /// **'Insert a date'**
  String get coachEditorDate;

  /// No description provided for @coachEditorTableFirst.
  ///
  /// In en, this message translates to:
  /// **'Item'**
  String get coachEditorTableFirst;

  /// No description provided for @coachEditorTableSecond.
  ///
  /// In en, this message translates to:
  /// **'Detail'**
  String get coachEditorTableSecond;

  /// No description provided for @coachSectionHistory.
  ///
  /// In en, this message translates to:
  /// **'History'**
  String get coachSectionHistory;

  /// No description provided for @coachHistoryTitle.
  ///
  /// In en, this message translates to:
  /// **'History'**
  String get coachHistoryTitle;

  /// No description provided for @coachHistoryVersion.
  ///
  /// In en, this message translates to:
  /// **'Version {version}'**
  String coachHistoryVersion(int version);

  /// No description provided for @coachHistoryCurrent.
  ///
  /// In en, this message translates to:
  /// **'Current'**
  String get coachHistoryCurrent;

  /// No description provided for @coachHistoryByYou.
  ///
  /// In en, this message translates to:
  /// **'You'**
  String get coachHistoryByYou;

  /// No description provided for @coachHistoryByCoach.
  ///
  /// In en, this message translates to:
  /// **'Your coach, approved by you'**
  String get coachHistoryByCoach;

  /// No description provided for @coachHistoryRestore.
  ///
  /// In en, this message translates to:
  /// **'Restore'**
  String get coachHistoryRestore;

  /// No description provided for @coachHistoryRestored.
  ///
  /// In en, this message translates to:
  /// **'Restored as version {version}'**
  String coachHistoryRestored(int version);

  /// No description provided for @coachHistoryFirst.
  ///
  /// In en, this message translates to:
  /// **'Where this section started.'**
  String get coachHistoryFirst;

  /// No description provided for @coachHistoryNoTextChange.
  ///
  /// In en, this message translates to:
  /// **'The text didn\'t change.'**
  String get coachHistoryNoTextChange;

  /// No description provided for @coachHistoryTitleChange.
  ///
  /// In en, this message translates to:
  /// **'Title: {before} → {after}'**
  String coachHistoryTitleChange(String before, String after);

  /// No description provided for @coachHistoryUnchanged.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 line unchanged} other{{count} lines unchanged}}'**
  String coachHistoryUnchanged(int count);

  /// No description provided for @coachHistoryAdded.
  ///
  /// In en, this message translates to:
  /// **'Added:'**
  String get coachHistoryAdded;

  /// No description provided for @coachHistoryRemoved.
  ///
  /// In en, this message translates to:
  /// **'Removed:'**
  String get coachHistoryRemoved;

  /// No description provided for @cancel.
  ///
  /// In en, this message translates to:
  /// **'Cancel'**
  String get cancel;

  /// No description provided for @coachAddSection.
  ///
  /// In en, this message translates to:
  /// **'Add a section of your own'**
  String get coachAddSection;

  /// No description provided for @coachAddSectionTitle.
  ///
  /// In en, this message translates to:
  /// **'New section'**
  String get coachAddSectionTitle;

  /// No description provided for @coachAddSectionAdd.
  ///
  /// In en, this message translates to:
  /// **'Add'**
  String get coachAddSectionAdd;

  /// No description provided for @coachSectionDelete.
  ///
  /// In en, this message translates to:
  /// **'Delete section'**
  String get coachSectionDelete;

  /// No description provided for @coachSectionDeleteBody.
  ///
  /// In en, this message translates to:
  /// **'This deletes “{title}” and its history for good.'**
  String coachSectionDeleteBody(String title);

  /// No description provided for @coachSectionDeleteConfirm.
  ///
  /// In en, this message translates to:
  /// **'Delete'**
  String get coachSectionDeleteConfirm;

  /// No description provided for @coachSectionChangeTasks.
  ///
  /// In en, this message translates to:
  /// **'Change tasks'**
  String get coachSectionChangeTasks;

  /// No description provided for @coachSectionChangeDates.
  ///
  /// In en, this message translates to:
  /// **'Change dates'**
  String get coachSectionChangeDates;

  /// No description provided for @coachDatesFrom.
  ///
  /// In en, this message translates to:
  /// **'First day'**
  String get coachDatesFrom;

  /// No description provided for @coachDatesTo.
  ///
  /// In en, this message translates to:
  /// **'Last day'**
  String get coachDatesTo;

  /// No description provided for @coachDatesNotSet.
  ///
  /// In en, this message translates to:
  /// **'Not set'**
  String get coachDatesNotSet;

  /// No description provided for @coachDatesPickFrom.
  ///
  /// In en, this message translates to:
  /// **'Choose the first day'**
  String get coachDatesPickFrom;

  /// No description provided for @coachDatesPickTo.
  ///
  /// In en, this message translates to:
  /// **'Choose the last day'**
  String get coachDatesPickTo;

  /// No description provided for @coachDatesClearFrom.
  ///
  /// In en, this message translates to:
  /// **'Clear the first day'**
  String get coachDatesClearFrom;

  /// No description provided for @coachDatesClearTo.
  ///
  /// In en, this message translates to:
  /// **'Clear the last day'**
  String get coachDatesClearTo;

  /// No description provided for @coachDatesOrder.
  ///
  /// In en, this message translates to:
  /// **'The first day is after the last day.'**
  String get coachDatesOrder;

  /// No description provided for @coverageHeading.
  ///
  /// In en, this message translates to:
  /// **'Checklist'**
  String get coverageHeading;

  /// No description provided for @coverageAddItem.
  ///
  /// In en, this message translates to:
  /// **'Add item'**
  String get coverageAddItem;

  /// No description provided for @coverageAddItemTitle.
  ///
  /// In en, this message translates to:
  /// **'Add a checklist item'**
  String get coverageAddItemTitle;

  /// No description provided for @coverageItemLabel.
  ///
  /// In en, this message translates to:
  /// **'What should this section cover?'**
  String get coverageItemLabel;

  /// No description provided for @coverageItemHint.
  ///
  /// In en, this message translates to:
  /// **'A hint for yourself and the interview (optional)'**
  String get coverageItemHint;

  /// No description provided for @coverageItemCore.
  ///
  /// In en, this message translates to:
  /// **'Core'**
  String get coverageItemCore;

  /// No description provided for @coverageItemCoreHint.
  ///
  /// In en, this message translates to:
  /// **'The section isn\'t complete without it'**
  String get coverageItemCoreHint;

  /// No description provided for @coverageNoItems.
  ///
  /// In en, this message translates to:
  /// **'This section has no checklist yet. Add the things it should cover.'**
  String get coverageNoItems;

  /// No description provided for @coverageCantLoad.
  ///
  /// In en, this message translates to:
  /// **'The checklist couldn\'t be loaded.'**
  String get coverageCantLoad;

  /// No description provided for @coverageCovered.
  ///
  /// In en, this message translates to:
  /// **'Covered'**
  String get coverageCovered;

  /// No description provided for @coveragePartial.
  ///
  /// In en, this message translates to:
  /// **'Partly covered'**
  String get coveragePartial;

  /// No description provided for @coverageSkipped.
  ///
  /// In en, this message translates to:
  /// **'Skipped'**
  String get coverageSkipped;

  /// No description provided for @coverageNotRelevant.
  ///
  /// In en, this message translates to:
  /// **'Not relevant'**
  String get coverageNotRelevant;

  /// No description provided for @coverageNotCovered.
  ///
  /// In en, this message translates to:
  /// **'Not yet covered'**
  String get coverageNotCovered;

  /// No description provided for @coverageCore1.
  ///
  /// In en, this message translates to:
  /// **'Core'**
  String get coverageCore1;

  /// No description provided for @coverageUseful.
  ///
  /// In en, this message translates to:
  /// **'Useful'**
  String get coverageUseful;

  /// No description provided for @coverageNote.
  ///
  /// In en, this message translates to:
  /// **'Note (optional)'**
  String get coverageNote;

  /// No description provided for @coverageSave.
  ///
  /// In en, this message translates to:
  /// **'Save'**
  String get coverageSave;

  /// No description provided for @coverageRemoveItem.
  ///
  /// In en, this message translates to:
  /// **'Remove item'**
  String get coverageRemoveItem;

  /// No description provided for @coverageDueForReview.
  ///
  /// In en, this message translates to:
  /// **'Due for review'**
  String get coverageDueForReview;

  /// No description provided for @coverageDueForReviewBody.
  ///
  /// In en, this message translates to:
  /// **'This section hasn\'t changed in over {days} days. Check it\'s still right, and update anything that has changed.'**
  String coverageDueForReviewBody(int days);

  /// No description provided for @coveragePercent.
  ///
  /// In en, this message translates to:
  /// **'{percent}% covered'**
  String coveragePercent(int percent);

  /// No description provided for @coverageCore.
  ///
  /// In en, this message translates to:
  /// **'{covered} of {total} core'**
  String coverageCore(int covered, int total);

  /// No description provided for @profileCoverage.
  ///
  /// In en, this message translates to:
  /// **'{percent}% of your context covered'**
  String profileCoverage(int percent);

  /// No description provided for @settingsDeviceData.
  ///
  /// In en, this message translates to:
  /// **'Device data'**
  String get settingsDeviceData;

  /// No description provided for @settingsHealthConnect.
  ///
  /// In en, this message translates to:
  /// **'Health Connect'**
  String get settingsHealthConnect;

  /// No description provided for @settingsHealthConnectOn.
  ///
  /// In en, this message translates to:
  /// **'Connected: steps, sleep, heart rate and more'**
  String get settingsHealthConnectOn;

  /// No description provided for @settingsHealthConnectOff.
  ///
  /// In en, this message translates to:
  /// **'Bring in watch and phone data'**
  String get settingsHealthConnectOff;

  /// No description provided for @syncTitle.
  ///
  /// In en, this message translates to:
  /// **'Health Connect'**
  String get syncTitle;

  /// No description provided for @syncIntro.
  ///
  /// In en, this message translates to:
  /// **'Relentless reads your watch and phone data from Health Connect, so most activity and vitals need no typing. It only reads, never writes, and you choose the types.'**
  String get syncIntro;

  /// No description provided for @syncWhatAndWhy.
  ///
  /// In en, this message translates to:
  /// **'What it reads, and why'**
  String get syncWhatAndWhy;

  /// No description provided for @syncConnect.
  ///
  /// In en, this message translates to:
  /// **'Connect Health Connect'**
  String get syncConnect;

  /// No description provided for @syncConnectDeclined.
  ///
  /// In en, this message translates to:
  /// **'Health Connect didn\'t give access. You can allow it in Health Connect\'s own settings.'**
  String get syncConnectDeclined;

  /// No description provided for @syncNow.
  ///
  /// In en, this message translates to:
  /// **'Sync now'**
  String get syncNow;

  /// No description provided for @syncLastSynced.
  ///
  /// In en, this message translates to:
  /// **'Last synced {when}'**
  String syncLastSynced(String when);

  /// No description provided for @syncNeverSynced.
  ///
  /// In en, this message translates to:
  /// **'Not synced yet'**
  String get syncNeverSynced;

  /// No description provided for @syncRunDone.
  ///
  /// In en, this message translates to:
  /// **'{created} new and {updated} changed in the last sync'**
  String syncRunDone(int created, int updated);

  /// No description provided for @syncRunFailed.
  ///
  /// In en, this message translates to:
  /// **'The last sync didn\'t finish. It\'ll try again.'**
  String get syncRunFailed;

  /// No description provided for @syncRunUnavailable.
  ///
  /// In en, this message translates to:
  /// **'Health Connect isn\'t available on this phone.'**
  String get syncRunUnavailable;

  /// No description provided for @syncStale.
  ///
  /// In en, this message translates to:
  /// **'{types} usually arrive but haven\'t lately. Check that the watch has synced with Samsung Health, and that Samsung Health still shares with Health Connect.'**
  String syncStale(String types);

  /// No description provided for @syncTypes.
  ///
  /// In en, this message translates to:
  /// **'Data types'**
  String get syncTypes;

  /// No description provided for @syncHealthOk.
  ///
  /// In en, this message translates to:
  /// **'Arriving'**
  String get syncHealthOk;

  /// No description provided for @syncHealthStale.
  ///
  /// In en, this message translates to:
  /// **'Not arriving lately'**
  String get syncHealthStale;

  /// No description provided for @syncHealthWaiting.
  ///
  /// In en, this message translates to:
  /// **'Waiting for an app to share it'**
  String get syncHealthWaiting;

  /// No description provided for @syncHealthNoData.
  ///
  /// In en, this message translates to:
  /// **'No data yet'**
  String get syncHealthNoData;

  /// No description provided for @syncHealthError.
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t read it ({code})'**
  String syncHealthError(String code);

  /// No description provided for @syncHealthOff.
  ///
  /// In en, this message translates to:
  /// **'Off'**
  String get syncHealthOff;

  /// No description provided for @syncCounts.
  ///
  /// In en, this message translates to:
  /// **'{count} synced, {recent} this week'**
  String syncCounts(int count, int recent);

  /// No description provided for @syncLastArrived.
  ///
  /// In en, this message translates to:
  /// **'latest {when}'**
  String syncLastArrived(String when);

  /// No description provided for @syncDisconnect.
  ///
  /// In en, this message translates to:
  /// **'Disconnect Health Connect'**
  String get syncDisconnect;

  /// No description provided for @syncDisconnectTitle.
  ///
  /// In en, this message translates to:
  /// **'Disconnect Health Connect?'**
  String get syncDisconnectTitle;

  /// No description provided for @syncDisconnectBody.
  ///
  /// In en, this message translates to:
  /// **'Relentless stops reading. Keep what has already come in, or delete it? Readings you typed yourself are always kept.'**
  String get syncDisconnectBody;

  /// No description provided for @syncDisconnectKeep.
  ///
  /// In en, this message translates to:
  /// **'Disconnect, keep the data'**
  String get syncDisconnectKeep;

  /// No description provided for @syncDisconnectDelete.
  ///
  /// In en, this message translates to:
  /// **'Disconnect and delete it'**
  String get syncDisconnectDelete;

  /// No description provided for @syncDisconnected.
  ///
  /// In en, this message translates to:
  /// **'Health Connect is disconnected.'**
  String get syncDisconnected;

  /// No description provided for @syncWhySteps.
  ///
  /// In en, this message translates to:
  /// **'Your daily steps, for activity and the energy model'**
  String get syncWhySteps;

  /// No description provided for @syncWhyExercise.
  ///
  /// In en, this message translates to:
  /// **'Workouts, matched to the sessions you log'**
  String get syncWhyExercise;

  /// No description provided for @syncWhyTotalCalories.
  ///
  /// In en, this message translates to:
  /// **'Calories burned, to work out active calories'**
  String get syncWhyTotalCalories;

  /// No description provided for @syncWhyActiveCalories.
  ///
  /// In en, this message translates to:
  /// **'Active calories, where an app shares them'**
  String get syncWhyActiveCalories;

  /// No description provided for @syncWhyDistance.
  ///
  /// In en, this message translates to:
  /// **'How far you walked or ran'**
  String get syncWhyDistance;

  /// No description provided for @syncWhyFloors.
  ///
  /// In en, this message translates to:
  /// **'Floors climbed'**
  String get syncWhyFloors;

  /// No description provided for @syncWhyHeartRate.
  ///
  /// In en, this message translates to:
  /// **'Daily heart rate, and heart rate in workouts'**
  String get syncWhyHeartRate;

  /// No description provided for @syncWhyRestingHeartRate.
  ///
  /// In en, this message translates to:
  /// **'Resting heart rate, a sign of fitness and recovery'**
  String get syncWhyRestingHeartRate;

  /// No description provided for @syncWhyHeartRateVariability.
  ///
  /// In en, this message translates to:
  /// **'Heart rate variability, for recovery'**
  String get syncWhyHeartRateVariability;

  /// No description provided for @syncWhyBloodPressure.
  ///
  /// In en, this message translates to:
  /// **'Blood pressure readings'**
  String get syncWhyBloodPressure;

  /// No description provided for @syncWhyOxygenSaturation.
  ///
  /// In en, this message translates to:
  /// **'Blood oxygen'**
  String get syncWhyOxygenSaturation;

  /// No description provided for @syncWhySleep.
  ///
  /// In en, this message translates to:
  /// **'Sleep and its stages'**
  String get syncWhySleep;

  /// No description provided for @syncWhyWeight.
  ///
  /// In en, this message translates to:
  /// **'Weigh-ins from a connected scale'**
  String get syncWhyWeight;

  /// No description provided for @syncWhyBodyFat.
  ///
  /// In en, this message translates to:
  /// **'Body fat from a connected scale'**
  String get syncWhyBodyFat;

  /// No description provided for @syncWhyBasalMetabolicRate.
  ///
  /// In en, this message translates to:
  /// **'Basal metabolic rate, to work out active calories'**
  String get syncWhyBasalMetabolicRate;

  /// No description provided for @syncWhyLeanMass.
  ///
  /// In en, this message translates to:
  /// **'Lean body mass from a connected scale'**
  String get syncWhyLeanMass;

  /// No description provided for @syncWhyRespiratoryRate.
  ///
  /// In en, this message translates to:
  /// **'Breathing rate'**
  String get syncWhyRespiratoryRate;

  /// No description provided for @syncWhyBodyTemperature.
  ///
  /// In en, this message translates to:
  /// **'Body temperature'**
  String get syncWhyBodyTemperature;

  /// No description provided for @syncWhyVo2Max.
  ///
  /// In en, this message translates to:
  /// **'VO2 max, an estimate of cardio fitness'**
  String get syncWhyVo2Max;

  /// No description provided for @syncWhyBloodGlucose.
  ///
  /// In en, this message translates to:
  /// **'Blood glucose readings'**
  String get syncWhyBloodGlucose;

  /// No description provided for @syncWhyHydration.
  ///
  /// In en, this message translates to:
  /// **'Water you log in other apps'**
  String get syncWhyHydration;

  /// No description provided for @syncRecentDays.
  ///
  /// In en, this message translates to:
  /// **'Recent days'**
  String get syncRecentDays;

  /// No description provided for @syncRecentDaysHint.
  ///
  /// In en, this message translates to:
  /// **'Tap a day to correct what the watch recorded. Corrections stay when it syncs again.'**
  String get syncRecentDaysHint;

  /// No description provided for @syncDaySteps.
  ///
  /// In en, this message translates to:
  /// **'{value} steps'**
  String syncDaySteps(String value);

  /// No description provided for @syncDayActive.
  ///
  /// In en, this message translates to:
  /// **'{value} active kcal'**
  String syncDayActive(String value);

  /// No description provided for @syncDayAdjusted.
  ///
  /// In en, this message translates to:
  /// **'adjusted'**
  String get syncDayAdjusted;

  /// No description provided for @adjustTitle.
  ///
  /// In en, this message translates to:
  /// **'Adjust {date}'**
  String adjustTitle(String date);

  /// No description provided for @adjustSteps.
  ///
  /// In en, this message translates to:
  /// **'Steps'**
  String get adjustSteps;

  /// No description provided for @adjustActiveKcal.
  ///
  /// In en, this message translates to:
  /// **'Active calories'**
  String get adjustActiveKcal;

  /// No description provided for @adjustInEffect.
  ///
  /// In en, this message translates to:
  /// **'In effect: {value}'**
  String adjustInEffect(String value);

  /// No description provided for @adjustFromWatch.
  ///
  /// In en, this message translates to:
  /// **'From the watch: {value}'**
  String adjustFromWatch(String value);

  /// No description provided for @adjustLogged.
  ///
  /// In en, this message translates to:
  /// **'Logged by hand: {value}'**
  String adjustLogged(String value);

  /// No description provided for @adjustNothing.
  ///
  /// In en, this message translates to:
  /// **'none'**
  String get adjustNothing;

  /// No description provided for @adjustModeReplace.
  ///
  /// In en, this message translates to:
  /// **'Replace'**
  String get adjustModeReplace;

  /// No description provided for @adjustModeAdd.
  ///
  /// In en, this message translates to:
  /// **'Add to it'**
  String get adjustModeAdd;

  /// No description provided for @adjustModeExclude.
  ///
  /// In en, this message translates to:
  /// **'Ignore the watch'**
  String get adjustModeExclude;

  /// No description provided for @adjustValue.
  ///
  /// In en, this message translates to:
  /// **'New value'**
  String get adjustValue;

  /// No description provided for @adjustAmount.
  ///
  /// In en, this message translates to:
  /// **'Amount to add'**
  String get adjustAmount;

  /// No description provided for @adjustReason.
  ///
  /// In en, this message translates to:
  /// **'Reason'**
  String get adjustReason;

  /// No description provided for @adjustReasonHint.
  ///
  /// In en, this message translates to:
  /// **'For example, the watch was in the golf bag'**
  String get adjustReasonHint;

  /// No description provided for @adjustSave.
  ///
  /// In en, this message translates to:
  /// **'Save'**
  String get adjustSave;

  /// No description provided for @adjustYours.
  ///
  /// In en, this message translates to:
  /// **'Your adjustments'**
  String get adjustYours;

  /// No description provided for @adjustRemove.
  ///
  /// In en, this message translates to:
  /// **'Remove'**
  String get adjustRemove;

  /// No description provided for @adjustReplaced.
  ///
  /// In en, this message translates to:
  /// **'Replaced with {value}: {reason}'**
  String adjustReplaced(String value, String reason);

  /// No description provided for @adjustAdded.
  ///
  /// In en, this message translates to:
  /// **'Added {value}: {reason}'**
  String adjustAdded(String value, String reason);

  /// No description provided for @adjustExcluded.
  ///
  /// In en, this message translates to:
  /// **'Watch value ignored: {reason}'**
  String adjustExcluded(String reason);

  /// No description provided for @adjustValueNeeded.
  ///
  /// In en, this message translates to:
  /// **'Enter a number'**
  String get adjustValueNeeded;

  /// No description provided for @adjustReasonNeeded.
  ///
  /// In en, this message translates to:
  /// **'Say why'**
  String get adjustReasonNeeded;

  /// No description provided for @adjustSaved.
  ///
  /// In en, this message translates to:
  /// **'Adjusted. It stays when the watch syncs again.'**
  String get adjustSaved;

  /// No description provided for @adjustRemoved.
  ///
  /// In en, this message translates to:
  /// **'Removed. The watch\'s value is back.'**
  String get adjustRemoved;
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
