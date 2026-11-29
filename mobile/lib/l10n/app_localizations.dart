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

  /// No description provided for @trainActive.
  ///
  /// In en, this message translates to:
  /// **'Active'**
  String get trainActive;

  /// No description provided for @trainAddSet.
  ///
  /// In en, this message translates to:
  /// **'Add set'**
  String get trainAddSet;

  /// No description provided for @trainAllSetsDone.
  ///
  /// In en, this message translates to:
  /// **'All sets done'**
  String get trainAllSetsDone;

  /// No description provided for @trainBackToSession.
  ///
  /// In en, this message translates to:
  /// **'Back to the session'**
  String get trainBackToSession;

  /// No description provided for @trainBeatLastVolume.
  ///
  /// In en, this message translates to:
  /// **'Past last time’s volume'**
  String get trainBeatLastVolume;

  /// No description provided for @trainBeatLastWeek.
  ///
  /// In en, this message translates to:
  /// **'You beat last week’s volume'**
  String get trainBeatLastWeek;

  /// No description provided for @trainShortOfLastWeek.
  ///
  /// In en, this message translates to:
  /// **'Short of last week’s volume'**
  String get trainShortOfLastWeek;

  /// No description provided for @trainBlockComplete.
  ///
  /// In en, this message translates to:
  /// **'That was the last session of the block.'**
  String get trainBlockComplete;

  /// No description provided for @trainBlockCompleteLabel.
  ///
  /// In en, this message translates to:
  /// **'Block complete'**
  String get trainBlockCompleteLabel;

  /// No description provided for @trainBlockCompleteBody.
  ///
  /// In en, this message translates to:
  /// **'Every session of {block} is done. Copy it to start the next block.'**
  String trainBlockCompleteBody(String block);

  /// No description provided for @trainByExercise.
  ///
  /// In en, this message translates to:
  /// **'By exercise vs last time'**
  String get trainByExercise;

  /// No description provided for @trainColumnSet.
  ///
  /// In en, this message translates to:
  /// **'Set'**
  String get trainColumnSet;

  /// No description provided for @trainColumnLastWeek.
  ///
  /// In en, this message translates to:
  /// **'Last week'**
  String get trainColumnLastWeek;

  /// No description provided for @trainColumnToday.
  ///
  /// In en, this message translates to:
  /// **'Today'**
  String get trainColumnToday;

  /// No description provided for @trainColumnChange.
  ///
  /// In en, this message translates to:
  /// **'± kg'**
  String get trainColumnChange;

  /// No description provided for @trainDecreaseReps.
  ///
  /// In en, this message translates to:
  /// **'Decrease reps'**
  String get trainDecreaseReps;

  /// No description provided for @trainIncreaseReps.
  ///
  /// In en, this message translates to:
  /// **'Increase reps'**
  String get trainIncreaseReps;

  /// No description provided for @trainDecreaseWeight.
  ///
  /// In en, this message translates to:
  /// **'Decrease weight by {step} kg'**
  String trainDecreaseWeight(String step);

  /// No description provided for @trainIncreaseWeight.
  ///
  /// In en, this message translates to:
  /// **'Increase weight by {step} kg'**
  String trainIncreaseWeight(String step);

  /// No description provided for @trainDone.
  ///
  /// In en, this message translates to:
  /// **'Done'**
  String get trainDone;

  /// No description provided for @trainDropSet.
  ///
  /// In en, this message translates to:
  /// **'Drop set'**
  String get trainDropSet;

  /// No description provided for @trainWarmUp.
  ///
  /// In en, this message translates to:
  /// **'Warm-up'**
  String get trainWarmUp;

  /// No description provided for @trainWorkingSet.
  ///
  /// In en, this message translates to:
  /// **'Working'**
  String get trainWorkingSet;

  /// No description provided for @trainDuration.
  ///
  /// In en, this message translates to:
  /// **'Duration'**
  String get trainDuration;

  /// No description provided for @trainSets.
  ///
  /// In en, this message translates to:
  /// **'Sets'**
  String get trainSets;

  /// No description provided for @trainFinish.
  ///
  /// In en, this message translates to:
  /// **'Finish'**
  String get trainFinish;

  /// No description provided for @trainFinishTitle.
  ///
  /// In en, this message translates to:
  /// **'Finish this session?'**
  String get trainFinishTitle;

  /// No description provided for @trainFinishBody.
  ///
  /// In en, this message translates to:
  /// **'Sets still to do are left out. You can edit the session afterwards.'**
  String get trainFinishBody;

  /// No description provided for @trainKg.
  ///
  /// In en, this message translates to:
  /// **'kg'**
  String get trainKg;

  /// No description provided for @trainLogByVoice.
  ///
  /// In en, this message translates to:
  /// **'Log a set by voice'**
  String get trainLogByVoice;

  /// No description provided for @trainVoiceLater.
  ///
  /// In en, this message translates to:
  /// **'Logging sets by voice arrives with the type-or-talk bar.'**
  String get trainVoiceLater;

  /// No description provided for @trainMinimise.
  ///
  /// In en, this message translates to:
  /// **'Back to Train; the session keeps going'**
  String get trainMinimise;

  /// No description provided for @trainNext.
  ///
  /// In en, this message translates to:
  /// **'Next'**
  String get trainNext;

  /// No description provided for @trainPrevious.
  ///
  /// In en, this message translates to:
  /// **'Previous'**
  String get trainPrevious;

  /// No description provided for @trainSetN.
  ///
  /// In en, this message translates to:
  /// **'Set {number}'**
  String trainSetN(int number);

  /// No description provided for @trainNextSession.
  ///
  /// In en, this message translates to:
  /// **'Next session'**
  String get trainNextSession;

  /// No description provided for @trainNextUp.
  ///
  /// In en, this message translates to:
  /// **'Next up'**
  String get trainNextUp;

  /// No description provided for @trainNoBlock.
  ///
  /// In en, this message translates to:
  /// **'No block yet'**
  String get trainNoBlock;

  /// No description provided for @trainNoBlockBody.
  ///
  /// In en, this message translates to:
  /// **'Build a block of sessions to train from, or import your gym log.'**
  String get trainNoBlockBody;

  /// No description provided for @trainNoHistory.
  ///
  /// In en, this message translates to:
  /// **'No history yet'**
  String get trainNoHistory;

  /// No description provided for @trainNotificationTitle.
  ///
  /// In en, this message translates to:
  /// **'Relentless · Rest done'**
  String get trainNotificationTitle;

  /// No description provided for @trainNotificationBody.
  ///
  /// In en, this message translates to:
  /// **'Set {next} · {exercise}'**
  String trainNotificationBody(String next, String exercise);

  /// No description provided for @trainNow.
  ///
  /// In en, this message translates to:
  /// **'Now'**
  String get trainNow;

  /// No description provided for @trainNowSuggested.
  ///
  /// In en, this message translates to:
  /// **'Now · suggested {set}'**
  String trainNowSuggested(String set);

  /// No description provided for @trainReps.
  ///
  /// In en, this message translates to:
  /// **'reps'**
  String get trainReps;

  /// No description provided for @trainWeight.
  ///
  /// In en, this message translates to:
  /// **'Weight'**
  String get trainWeight;

  /// No description provided for @trainRestDone.
  ///
  /// In en, this message translates to:
  /// **'Rest done'**
  String get trainRestDone;

  /// No description provided for @trainRestDoneSemantics.
  ///
  /// In en, this message translates to:
  /// **'Rest done. Time for the next set.'**
  String get trainRestDoneSemantics;

  /// No description provided for @trainRestGo.
  ///
  /// In en, this message translates to:
  /// **'Go'**
  String get trainRestGo;

  /// No description provided for @trainRestLabel.
  ///
  /// In en, this message translates to:
  /// **'Rest'**
  String get trainRestLabel;

  /// No description provided for @trainRestMinus15.
  ///
  /// In en, this message translates to:
  /// **'−15 s'**
  String get trainRestMinus15;

  /// No description provided for @trainRestPlus15.
  ///
  /// In en, this message translates to:
  /// **'+15 s'**
  String get trainRestPlus15;

  /// No description provided for @trainRestPlus30.
  ///
  /// In en, this message translates to:
  /// **'+30 s'**
  String get trainRestPlus30;

  /// No description provided for @trainRestSkip.
  ///
  /// In en, this message translates to:
  /// **'Skip'**
  String get trainRestSkip;

  /// No description provided for @trainRestComplete.
  ///
  /// In en, this message translates to:
  /// **'{seconds} s complete'**
  String trainRestComplete(int seconds);

  /// No description provided for @trainRestSemantics.
  ///
  /// In en, this message translates to:
  /// **'Rest timer, {time} left. Tap for more time or to skip.'**
  String trainRestSemantics(String time);

  /// No description provided for @trainResume.
  ///
  /// In en, this message translates to:
  /// **'Back to the session'**
  String get trainResume;

  /// No description provided for @trainUnderWay.
  ///
  /// In en, this message translates to:
  /// **'Session under way'**
  String get trainUnderWay;

  /// No description provided for @trainUnderWayBody.
  ///
  /// In en, this message translates to:
  /// **'Pick up where you left off.'**
  String get trainUnderWayBody;

  /// No description provided for @trainSessionComplete.
  ///
  /// In en, this message translates to:
  /// **'Session complete'**
  String get trainSessionComplete;

  /// No description provided for @trainShare.
  ///
  /// In en, this message translates to:
  /// **'Share'**
  String get trainShare;

  /// No description provided for @trainStartNextSet.
  ///
  /// In en, this message translates to:
  /// **'Start the next set'**
  String get trainStartNextSet;

  /// No description provided for @trainSuggested.
  ///
  /// In en, this message translates to:
  /// **'suggested'**
  String get trainSuggested;

  /// No description provided for @trainTapToType.
  ///
  /// In en, this message translates to:
  /// **'Tap to type a number'**
  String get trainTapToType;

  /// No description provided for @trainUseNumber.
  ///
  /// In en, this message translates to:
  /// **'Use'**
  String get trainUseNumber;

  /// No description provided for @trainVolumeToBeat.
  ///
  /// In en, this message translates to:
  /// **'Volume to beat'**
  String get trainVolumeToBeat;

  /// No description provided for @trainRuleAsShown.
  ///
  /// In en, this message translates to:
  /// **'As shown'**
  String get trainRuleAsShown;

  /// No description provided for @trainRuleAsShownHint.
  ///
  /// In en, this message translates to:
  /// **'The weight on the stack, bar or plates'**
  String get trainRuleAsShownHint;

  /// No description provided for @trainRuleDumbbellPair.
  ///
  /// In en, this message translates to:
  /// **'Pair of dumbbells'**
  String get trainRuleDumbbellPair;

  /// No description provided for @trainRuleDumbbellPairHint.
  ///
  /// In en, this message translates to:
  /// **'Enter one dumbbell · 15 kg each counts 30 kg'**
  String get trainRuleDumbbellPairHint;

  /// No description provided for @trainRuleEachSide.
  ///
  /// In en, this message translates to:
  /// **'Each side, both sides'**
  String get trainRuleEachSide;

  /// No description provided for @trainRuleEachSideHint.
  ///
  /// In en, this message translates to:
  /// **'Enter one leg or arm · both are added together'**
  String get trainRuleEachSideHint;

  /// No description provided for @trainRuleBodyweightMinus.
  ///
  /// In en, this message translates to:
  /// **'Bodyweight minus assist'**
  String get trainRuleBodyweightMinus;

  /// No description provided for @trainRuleBodyweightMinusHint.
  ///
  /// In en, this message translates to:
  /// **'Enter the offset · e.g. offset pull-ups'**
  String get trainRuleBodyweightMinusHint;

  /// No description provided for @trainRuleBodyweightPlus.
  ///
  /// In en, this message translates to:
  /// **'Bodyweight plus added'**
  String get trainRuleBodyweightPlus;

  /// No description provided for @trainRuleBodyweightPlusHint.
  ///
  /// In en, this message translates to:
  /// **'Enter the belt or vest weight · e.g. weighted dips'**
  String get trainRuleBodyweightPlusHint;

  /// No description provided for @trainRuleBasePlus.
  ///
  /// In en, this message translates to:
  /// **'Fixed base plus added'**
  String get trainRuleBasePlus;

  /// No description provided for @trainRuleBasePlusHint.
  ///
  /// In en, this message translates to:
  /// **'e.g. hamstring bends, 50 kg base + what you add'**
  String get trainRuleBasePlusHint;

  /// No description provided for @trainUnitAsShown.
  ///
  /// In en, this message translates to:
  /// **'kg · as shown'**
  String get trainUnitAsShown;

  /// No description provided for @trainUnitEach.
  ///
  /// In en, this message translates to:
  /// **'kg each'**
  String get trainUnitEach;

  /// No description provided for @trainUnitEachSide.
  ///
  /// In en, this message translates to:
  /// **'kg each side'**
  String get trainUnitEachSide;

  /// No description provided for @trainUnitAssist.
  ///
  /// In en, this message translates to:
  /// **'kg assist'**
  String get trainUnitAssist;

  /// No description provided for @trainUnitAdded.
  ///
  /// In en, this message translates to:
  /// **'kg added'**
  String get trainUnitAdded;

  /// No description provided for @trainCounts.
  ///
  /// In en, this message translates to:
  /// **'{unit} · counts {load} kg'**
  String trainCounts(String unit, String load);

  /// No description provided for @trainAheadOfLast.
  ///
  /// In en, this message translates to:
  /// **'ahead of last {session} for the same sets ({volume} kg)'**
  String trainAheadOfLast(String session, String volume);

  /// No description provided for @trainBehindLast.
  ///
  /// In en, this message translates to:
  /// **'behind last {session} for the same sets ({volume} kg)'**
  String trainBehindLast(String session, String volume);

  /// No description provided for @trainBeatIt.
  ///
  /// In en, this message translates to:
  /// **'Beat it: last week {set}'**
  String trainBeatIt(String set);

  /// No description provided for @trainChipSemantics.
  ///
  /// In en, this message translates to:
  /// **'{exercise}, {done} of {planned} sets done'**
  String trainChipSemantics(String exercise, int done, int planned);

  /// No description provided for @trainCompleteSet.
  ///
  /// In en, this message translates to:
  /// **'Complete set {number}'**
  String trainCompleteSet(int number);

  /// No description provided for @trainKcal.
  ///
  /// In en, this message translates to:
  /// **'{kcal} kcal'**
  String trainKcal(int kcal);

  /// No description provided for @trainKcalFromWatch.
  ///
  /// In en, this message translates to:
  /// **'{kcal} active kcal added to today’s energy balance · from your watch'**
  String trainKcalFromWatch(int kcal);

  /// No description provided for @trainKcalLearned.
  ///
  /// In en, this message translates to:
  /// **'{kcal} active kcal added to today’s energy balance · estimated from your past sessions'**
  String trainKcalLearned(int kcal);

  /// No description provided for @trainKcalEstimated.
  ///
  /// In en, this message translates to:
  /// **'{kcal} active kcal added to today’s energy balance · estimated'**
  String trainKcalEstimated(int kcal);

  /// No description provided for @trainLastSession.
  ///
  /// In en, this message translates to:
  /// **'Last {session}: {volume} kg'**
  String trainLastSession(String session, String volume);

  /// No description provided for @trainLastSessionWeek.
  ///
  /// In en, this message translates to:
  /// **'Last {session} (week {week}): {volume} kg'**
  String trainLastSessionWeek(String session, int week, String volume);

  /// No description provided for @trainLastVolume.
  ///
  /// In en, this message translates to:
  /// **'last {volume} kg'**
  String trainLastVolume(String volume);

  /// No description provided for @trainLastWeekSets.
  ///
  /// In en, this message translates to:
  /// **'Last week: {sets}'**
  String trainLastWeekSets(String sets);

  /// No description provided for @trainMinutes.
  ///
  /// In en, this message translates to:
  /// **'{minutes} min'**
  String trainMinutes(int minutes);

  /// No description provided for @trainNextDetail.
  ///
  /// In en, this message translates to:
  /// **'{block} · {exercises} exercises · {sets} sets'**
  String trainNextDetail(String block, int exercises, int sets);

  /// No description provided for @trainOfLast.
  ///
  /// In en, this message translates to:
  /// **'/ {volume} kg last {session}'**
  String trainOfLast(String volume, String session);

  /// No description provided for @trainOfflinePending.
  ///
  /// In en, this message translates to:
  /// **'Offline · {count} to sync'**
  String trainOfflinePending(int count);

  /// No description provided for @trainProgressSemantics.
  ///
  /// In en, this message translates to:
  /// **'{percent}% of last time’s volume'**
  String trainProgressSemantics(int percent);

  /// No description provided for @trainRecordE1rm.
  ///
  /// In en, this message translates to:
  /// **'{exercise} · {set} · best est. 1RM {load} kg'**
  String trainRecordE1rm(String exercise, String set, String load);

  /// No description provided for @trainRecordExerciseVolume.
  ///
  /// In en, this message translates to:
  /// **'{exercise} · most volume in a session, {volume} kg'**
  String trainRecordExerciseVolume(String exercise, String volume);

  /// No description provided for @trainRecordHeaviest.
  ///
  /// In en, this message translates to:
  /// **'{exercise} · heaviest yet, {load} kg'**
  String trainRecordHeaviest(String exercise, String load);

  /// No description provided for @trainRecordReps.
  ///
  /// In en, this message translates to:
  /// **'{exercise} · {set} · most reps at {load} kg'**
  String trainRecordReps(String exercise, String set, String load);

  /// No description provided for @trainRecordSessionVolume.
  ///
  /// In en, this message translates to:
  /// **'{session} · most volume in a session, {volume} kg'**
  String trainRecordSessionVolume(String session, String volume);

  /// No description provided for @trainRecords.
  ///
  /// In en, this message translates to:
  /// **'Personal records · {count}'**
  String trainRecords(int count);

  /// No description provided for @trainRepRange.
  ///
  /// In en, this message translates to:
  /// **'{min}–{max} reps'**
  String trainRepRange(int min, int max);

  /// No description provided for @trainRestSeconds.
  ///
  /// In en, this message translates to:
  /// **'rest {seconds} s'**
  String trainRestSeconds(int seconds);

  /// No description provided for @trainSameSets.
  ///
  /// In en, this message translates to:
  /// **'{percent} same sets'**
  String trainSameSets(String percent);

  /// No description provided for @trainSessionTitle.
  ///
  /// In en, this message translates to:
  /// **'{session} · Week {week}'**
  String trainSessionTitle(String session, int week);

  /// No description provided for @trainWeekSession.
  ///
  /// In en, this message translates to:
  /// **'Week {week} · {session}'**
  String trainWeekSession(int week, String session);

  /// No description provided for @trainSetDoneSemantics.
  ///
  /// In en, this message translates to:
  /// **'Set {number} done, {today}. Last week {last}. Tap to change it.'**
  String trainSetDoneSemantics(int number, String today, String last);

  /// No description provided for @trainSetToDoSemantics.
  ///
  /// In en, this message translates to:
  /// **'Set {number}, to do, suggested {today}. Tap to do it now.'**
  String trainSetToDoSemantics(int number, String today);

  /// No description provided for @trainSetLabel.
  ///
  /// In en, this message translates to:
  /// **'Set {label}'**
  String trainSetLabel(String label);

  /// No description provided for @trainSetsOf.
  ///
  /// In en, this message translates to:
  /// **'{done} of {planned} sets'**
  String trainSetsOf(int done, int planned);

  /// No description provided for @trainStart.
  ///
  /// In en, this message translates to:
  /// **'Start {session}'**
  String trainStart(String session);

  /// No description provided for @trainUpNext.
  ///
  /// In en, this message translates to:
  /// **'Up next · {exercise}'**
  String trainUpNext(String exercise);

  /// No description provided for @trainAddExercise.
  ///
  /// In en, this message translates to:
  /// **'Add an exercise'**
  String get trainAddExercise;

  /// No description provided for @trainAddFromLibrary.
  ///
  /// In en, this message translates to:
  /// **'Add exercise from library'**
  String get trainAddFromLibrary;

  /// No description provided for @trainAddSession.
  ///
  /// In en, this message translates to:
  /// **'Add a session'**
  String get trainAddSession;

  /// No description provided for @trainBaseLoad.
  ///
  /// In en, this message translates to:
  /// **'Fixed base'**
  String get trainBaseLoad;

  /// No description provided for @trainBiggerStep.
  ///
  /// In en, this message translates to:
  /// **'Bigger step'**
  String get trainBiggerStep;

  /// No description provided for @trainSmallerStep.
  ///
  /// In en, this message translates to:
  /// **'Smaller step'**
  String get trainSmallerStep;

  /// No description provided for @trainBlockName.
  ///
  /// In en, this message translates to:
  /// **'Block name'**
  String get trainBlockName;

  /// No description provided for @trainBodyweightExample.
  ///
  /// In en, this message translates to:
  /// **'Counted at 100 kg bodyweight here; sets use your weigh-in for the day.'**
  String get trainBodyweightExample;

  /// No description provided for @trainBuildBlock.
  ///
  /// In en, this message translates to:
  /// **'Build a block'**
  String get trainBuildBlock;

  /// No description provided for @trainCheck.
  ///
  /// In en, this message translates to:
  /// **'Check'**
  String get trainCheck;

  /// No description provided for @trainCopiedFrom.
  ///
  /// In en, this message translates to:
  /// **'Copied from your last block'**
  String get trainCopiedFrom;

  /// No description provided for @trainCountsLabel.
  ///
  /// In en, this message translates to:
  /// **'counts'**
  String get trainCountsLabel;

  /// No description provided for @trainDefaultRest.
  ///
  /// In en, this message translates to:
  /// **'Default rest'**
  String get trainDefaultRest;

  /// No description provided for @trainDragToReorder.
  ///
  /// In en, this message translates to:
  /// **'Drag to reorder'**
  String get trainDragToReorder;

  /// No description provided for @trainDuplicateSession.
  ///
  /// In en, this message translates to:
  /// **'Duplicate this session'**
  String get trainDuplicateSession;

  /// No description provided for @trainEditBlock.
  ///
  /// In en, this message translates to:
  /// **'Edit block'**
  String get trainEditBlock;

  /// No description provided for @trainEditExercise.
  ///
  /// In en, this message translates to:
  /// **'Edit exercise'**
  String get trainEditExercise;

  /// No description provided for @trainEditThisBlock.
  ///
  /// In en, this message translates to:
  /// **'Edit this block'**
  String get trainEditThisBlock;

  /// No description provided for @trainCopyBlock.
  ///
  /// In en, this message translates to:
  /// **'Copy it for the next block'**
  String get trainCopyBlock;

  /// No description provided for @trainEquipment.
  ///
  /// In en, this message translates to:
  /// **'Equipment'**
  String get trainEquipment;

  /// No description provided for @trainEquipmentBarbell.
  ///
  /// In en, this message translates to:
  /// **'Barbell'**
  String get trainEquipmentBarbell;

  /// No description provided for @trainEquipmentBodyweight.
  ///
  /// In en, this message translates to:
  /// **'Bodyweight'**
  String get trainEquipmentBodyweight;

  /// No description provided for @trainEquipmentCable.
  ///
  /// In en, this message translates to:
  /// **'Cable'**
  String get trainEquipmentCable;

  /// No description provided for @trainEquipmentDumbbell.
  ///
  /// In en, this message translates to:
  /// **'Dumbbell'**
  String get trainEquipmentDumbbell;

  /// No description provided for @trainEquipmentMachine.
  ///
  /// In en, this message translates to:
  /// **'Machine'**
  String get trainEquipmentMachine;

  /// No description provided for @trainEquipmentOther.
  ///
  /// In en, this message translates to:
  /// **'Other'**
  String get trainEquipmentOther;

  /// No description provided for @trainEquipmentSmith.
  ///
  /// In en, this message translates to:
  /// **'Smith'**
  String get trainEquipmentSmith;

  /// No description provided for @trainExerciseName.
  ///
  /// In en, this message translates to:
  /// **'Name'**
  String get trainExerciseName;

  /// No description provided for @trainExercises.
  ///
  /// In en, this message translates to:
  /// **'Exercises'**
  String get trainExercises;

  /// No description provided for @trainFewerReps.
  ///
  /// In en, this message translates to:
  /// **'Fewer reps'**
  String get trainFewerReps;

  /// No description provided for @trainMoreReps.
  ///
  /// In en, this message translates to:
  /// **'More reps'**
  String get trainMoreReps;

  /// No description provided for @trainFewerSets.
  ///
  /// In en, this message translates to:
  /// **'Fewer sets'**
  String get trainFewerSets;

  /// No description provided for @trainMoreSets.
  ///
  /// In en, this message translates to:
  /// **'More sets'**
  String get trainMoreSets;

  /// No description provided for @trainFewerWeeks.
  ///
  /// In en, this message translates to:
  /// **'Fewer weeks'**
  String get trainFewerWeeks;

  /// No description provided for @trainMoreWeeks.
  ///
  /// In en, this message translates to:
  /// **'More weeks'**
  String get trainMoreWeeks;

  /// No description provided for @trainHowCounted.
  ///
  /// In en, this message translates to:
  /// **'How weight is counted'**
  String get trainHowCounted;

  /// No description provided for @trainHowSetLooks.
  ///
  /// In en, this message translates to:
  /// **'How a set will look'**
  String get trainHowSetLooks;

  /// No description provided for @trainLessRest.
  ///
  /// In en, this message translates to:
  /// **'Less rest'**
  String get trainLessRest;

  /// No description provided for @trainMoreRest.
  ///
  /// In en, this message translates to:
  /// **'More rest'**
  String get trainMoreRest;

  /// No description provided for @trainMuscles.
  ///
  /// In en, this message translates to:
  /// **'Muscles'**
  String get trainMuscles;

  /// No description provided for @trainMusclesHint.
  ///
  /// In en, this message translates to:
  /// **'Tap once for a muscle it mainly works, twice for one it also works, again to clear.'**
  String get trainMusclesHint;

  /// No description provided for @trainNameNeeded.
  ///
  /// In en, this message translates to:
  /// **'Give the exercise a name.'**
  String get trainNameNeeded;

  /// No description provided for @trainNewBlock.
  ///
  /// In en, this message translates to:
  /// **'New block'**
  String get trainNewBlock;

  /// No description provided for @trainNewBlockName.
  ///
  /// In en, this message translates to:
  /// **'New block'**
  String get trainNewBlockName;

  /// No description provided for @trainNewExercise.
  ///
  /// In en, this message translates to:
  /// **'New exercise'**
  String get trainNewExercise;

  /// No description provided for @trainNoExercises.
  ///
  /// In en, this message translates to:
  /// **'No exercises match.'**
  String get trainNoExercises;

  /// No description provided for @trainNoMuscles.
  ///
  /// In en, this message translates to:
  /// **'No muscles yet'**
  String get trainNoMuscles;

  /// No description provided for @trainNotes.
  ///
  /// In en, this message translates to:
  /// **'Notes'**
  String get trainNotes;

  /// No description provided for @trainPrimary.
  ///
  /// In en, this message translates to:
  /// **'main'**
  String get trainPrimary;

  /// No description provided for @trainSecondary.
  ///
  /// In en, this message translates to:
  /// **'also'**
  String get trainSecondary;

  /// No description provided for @trainRecountTitle.
  ///
  /// In en, this message translates to:
  /// **'Recount past sets?'**
  String get trainRecountTitle;

  /// No description provided for @trainRecountBody.
  ///
  /// In en, this message translates to:
  /// **'The weight rule has changed. Recount the sets you’ve already logged under the new rule, or keep them as they were counted?'**
  String get trainRecountBody;

  /// No description provided for @trainRecountNo.
  ///
  /// In en, this message translates to:
  /// **'Keep as counted'**
  String get trainRecountNo;

  /// No description provided for @trainRecountYes.
  ///
  /// In en, this message translates to:
  /// **'Recount'**
  String get trainRecountYes;

  /// No description provided for @trainRemove.
  ///
  /// In en, this message translates to:
  /// **'Remove'**
  String get trainRemove;

  /// No description provided for @trainRemoveTitle.
  ///
  /// In en, this message translates to:
  /// **'Remove this exercise?'**
  String get trainRemoveTitle;

  /// No description provided for @trainRemoveBody.
  ///
  /// In en, this message translates to:
  /// **'If you’ve logged it, it’s archived instead, so your history and reports stay as they are.'**
  String get trainRemoveBody;

  /// No description provided for @trainRemoveSession.
  ///
  /// In en, this message translates to:
  /// **'Remove this session'**
  String get trainRemoveSession;

  /// No description provided for @trainRenameSession.
  ///
  /// In en, this message translates to:
  /// **'Rename this session'**
  String get trainRenameSession;

  /// No description provided for @trainRepsFrom.
  ///
  /// In en, this message translates to:
  /// **'Reps from'**
  String get trainRepsFrom;

  /// No description provided for @trainRepsTo.
  ///
  /// In en, this message translates to:
  /// **'Reps to'**
  String get trainRepsTo;

  /// No description provided for @trainRest.
  ///
  /// In en, this message translates to:
  /// **'Rest'**
  String get trainRest;

  /// No description provided for @trainRestDefault.
  ///
  /// In en, this message translates to:
  /// **'the exercise’s rest'**
  String get trainRestDefault;

  /// No description provided for @trainReview.
  ///
  /// In en, this message translates to:
  /// **'Review'**
  String get trainReview;

  /// No description provided for @trainSaveExercise.
  ///
  /// In en, this message translates to:
  /// **'Save exercise'**
  String get trainSaveExercise;

  /// No description provided for @trainSearchExercises.
  ///
  /// In en, this message translates to:
  /// **'Search exercises'**
  String get trainSearchExercises;

  /// No description provided for @trainSeconds15.
  ///
  /// In en, this message translates to:
  /// **'15 s steps'**
  String get trainSeconds15;

  /// No description provided for @trainSetsRange.
  ///
  /// In en, this message translates to:
  /// **'Sets (1–6)'**
  String get trainSetsRange;

  /// No description provided for @trainSetsUnit.
  ///
  /// In en, this message translates to:
  /// **'sets'**
  String get trainSetsUnit;

  /// No description provided for @trainWeeks.
  ///
  /// In en, this message translates to:
  /// **'Weeks'**
  String get trainWeeks;

  /// No description provided for @trainWeeksUnit.
  ///
  /// In en, this message translates to:
  /// **'weeks'**
  String get trainWeeksUnit;

  /// No description provided for @trainWeightStep.
  ///
  /// In en, this message translates to:
  /// **'Weight step'**
  String get trainWeightStep;

  /// No description provided for @trainAllCount.
  ///
  /// In en, this message translates to:
  /// **'All · {count}'**
  String trainAllCount(int count);

  /// No description provided for @trainCountsAs.
  ///
  /// In en, this message translates to:
  /// **'Weight counts {rule}'**
  String trainCountsAs(String rule);

  /// No description provided for @trainItemSummary.
  ///
  /// In en, this message translates to:
  /// **'{sets} sets · {min}–{max} reps · rest {rest} s'**
  String trainItemSummary(int sets, int min, int max, int rest);

  /// No description provided for @trainSaveBlock.
  ///
  /// In en, this message translates to:
  /// **'Save block · {sessions} sessions × {weeks} weeks'**
  String trainSaveBlock(int sessions, int weeks);

  /// No description provided for @trainSessionN.
  ///
  /// In en, this message translates to:
  /// **'Session {number}'**
  String trainSessionN(int number);

  /// No description provided for @trainSessionOptions.
  ///
  /// In en, this message translates to:
  /// **'{session}: rename, duplicate or remove'**
  String trainSessionOptions(String session);

  /// No description provided for @trainStepKg.
  ///
  /// In en, this message translates to:
  /// **'step {step} kg'**
  String trainStepKg(String step);

  /// No description provided for @trainToReview.
  ///
  /// In en, this message translates to:
  /// **'{count} exercises are proposals. Check their muscles, rule and step once.'**
  String trainToReview(int count);

  /// No description provided for @trainBlockGrid.
  ///
  /// In en, this message translates to:
  /// **'Block grid'**
  String get trainBlockGrid;

  /// No description provided for @trainGridSubtitle.
  ///
  /// In en, this message translates to:
  /// **'Volume (kg) · % vs the previous week'**
  String get trainGridSubtitle;

  /// No description provided for @trainColumnExercise.
  ///
  /// In en, this message translates to:
  /// **'Exercise'**
  String get trainColumnExercise;

  /// No description provided for @trainBlockTotal.
  ///
  /// In en, this message translates to:
  /// **'Block total'**
  String get trainBlockTotal;

  /// No description provided for @trainNotDone.
  ///
  /// In en, this message translates to:
  /// **'not done'**
  String get trainNotDone;

  /// No description provided for @trainGridLegend.
  ///
  /// In en, this message translates to:
  /// **'▲ up on the previous week · ▼ down · week 1 compares with the last block. Scroll sideways for later weeks; tap a session for its exercises.'**
  String get trainGridLegend;

  /// No description provided for @trainReports.
  ///
  /// In en, this message translates to:
  /// **'Reports'**
  String get trainReports;

  /// No description provided for @trainByExerciseTab.
  ///
  /// In en, this message translates to:
  /// **'Exercise'**
  String get trainByExerciseTab;

  /// No description provided for @trainByMuscleTab.
  ///
  /// In en, this message translates to:
  /// **'Muscles'**
  String get trainByMuscleTab;

  /// No description provided for @trainBySessionTab.
  ///
  /// In en, this message translates to:
  /// **'Sessions'**
  String get trainBySessionTab;

  /// No description provided for @trainExercise.
  ///
  /// In en, this message translates to:
  /// **'Exercise'**
  String get trainExercise;

  /// No description provided for @trainOverTime.
  ///
  /// In en, this message translates to:
  /// **'Over time'**
  String get trainOverTime;

  /// No description provided for @trainE1rm.
  ///
  /// In en, this message translates to:
  /// **'Est. 1RM'**
  String get trainE1rm;

  /// No description provided for @trainVolume.
  ///
  /// In en, this message translates to:
  /// **'Volume'**
  String get trainVolume;

  /// No description provided for @trainRecordsLabel.
  ///
  /// In en, this message translates to:
  /// **'Records'**
  String get trainRecordsLabel;

  /// No description provided for @trainHeaviest.
  ///
  /// In en, this message translates to:
  /// **'Heaviest'**
  String get trainHeaviest;

  /// No description provided for @trainBestE1rm.
  ///
  /// In en, this message translates to:
  /// **'Best est. 1RM'**
  String get trainBestE1rm;

  /// No description provided for @trainBestVolume.
  ///
  /// In en, this message translates to:
  /// **'Most volume in a session'**
  String get trainBestVolume;

  /// No description provided for @trainStalled.
  ///
  /// In en, this message translates to:
  /// **'No new best for'**
  String get trainStalled;

  /// No description provided for @trainHistory.
  ///
  /// In en, this message translates to:
  /// **'History'**
  String get trainHistory;

  /// No description provided for @trainByGroup.
  ///
  /// In en, this message translates to:
  /// **'By group'**
  String get trainByGroup;

  /// No description provided for @trainByMuscle.
  ///
  /// In en, this message translates to:
  /// **'By muscle'**
  String get trainByMuscle;

  /// No description provided for @trainBodyMap.
  ///
  /// In en, this message translates to:
  /// **'Body map'**
  String get trainBodyMap;

  /// No description provided for @trainBodyMapEmpty.
  ///
  /// In en, this message translates to:
  /// **'Body map: no training in these weeks'**
  String get trainBodyMapEmpty;

  /// No description provided for @trainWeeklyAverage.
  ///
  /// In en, this message translates to:
  /// **'Weekly average'**
  String get trainWeeklyAverage;

  /// No description provided for @trainSessionsDone.
  ///
  /// In en, this message translates to:
  /// **'Sessions done'**
  String get trainSessionsDone;

  /// No description provided for @trainBlockVolumeLabel.
  ///
  /// In en, this message translates to:
  /// **'Block volume'**
  String get trainBlockVolumeLabel;

  /// No description provided for @trainSessionsAcrossWeeks.
  ///
  /// In en, this message translates to:
  /// **'Each session across the weeks'**
  String get trainSessionsAcrossWeeks;

  /// No description provided for @trainStalls.
  ///
  /// In en, this message translates to:
  /// **'Stalls'**
  String get trainStalls;

  /// No description provided for @trainWeekShort.
  ///
  /// In en, this message translates to:
  /// **'Wk {week}'**
  String trainWeekShort(int week);

  /// No description provided for @trainSessionsOf.
  ///
  /// In en, this message translates to:
  /// **'{done} of {planned}'**
  String trainSessionsOf(int done, int planned);

  /// No description provided for @trainBlockVolume.
  ///
  /// In en, this message translates to:
  /// **'Block volume so far: {volume} kg'**
  String trainBlockVolume(String volume);

  /// No description provided for @trainBlockAgainst.
  ///
  /// In en, this message translates to:
  /// **'Block volume {volume} kg against {previous} kg last block ({percent})'**
  String trainBlockAgainst(String volume, String previous, String percent);

  /// No description provided for @trainLiveProgress.
  ///
  /// In en, this message translates to:
  /// **'live · {percent}%'**
  String trainLiveProgress(int percent);

  /// No description provided for @trainChartSemantics.
  ///
  /// In en, this message translates to:
  /// **'Estimated one-rep max and volume over {count} sessions'**
  String trainChartSemantics(int count);

  /// No description provided for @trainMostRepsAt.
  ///
  /// In en, this message translates to:
  /// **'Most reps at {load} kg'**
  String trainMostRepsAt(String load);

  /// No description provided for @trainWeeksCount.
  ///
  /// In en, this message translates to:
  /// **'{count} weeks'**
  String trainWeeksCount(int count);

  /// No description provided for @trainBodyMapSemantics.
  ///
  /// In en, this message translates to:
  /// **'Body map. Most work: {muscles}'**
  String trainBodyMapSemantics(String muscles);

  /// No description provided for @trainSetsAndVolume.
  ///
  /// In en, this message translates to:
  /// **'{sets} sets · {volume} kg'**
  String trainSetsAndVolume(String sets, String volume);

  /// No description provided for @trainSecondaryNote.
  ///
  /// In en, this message translates to:
  /// **'Main muscles count fully; muscles it also works count {percent}%.'**
  String trainSecondaryNote(String percent);

  /// No description provided for @trainAgainstBlock.
  ///
  /// In en, this message translates to:
  /// **'Against {block}'**
  String trainAgainstBlock(String block);

  /// No description provided for @trainNoStalls.
  ///
  /// In en, this message translates to:
  /// **'Nothing has gone {weeks} weeks without a new best.'**
  String trainNoStalls(int weeks);

  /// No description provided for @trainRecentlyUsed.
  ///
  /// In en, this message translates to:
  /// **'In your blocks'**
  String get trainRecentlyUsed;

  /// No description provided for @trainMerge.
  ///
  /// In en, this message translates to:
  /// **'Merge into another'**
  String get trainMerge;

  /// No description provided for @trainMergeTitle.
  ///
  /// In en, this message translates to:
  /// **'Merge these exercises?'**
  String get trainMergeTitle;

  /// No description provided for @trainMergeInto.
  ///
  /// In en, this message translates to:
  /// **'Merge {exercise} into…'**
  String trainMergeInto(String exercise);

  /// No description provided for @trainMergeBody.
  ///
  /// In en, this message translates to:
  /// **'{from} becomes an alias of {into}, its history moves there, and it’s archived.'**
  String trainMergeBody(String from, String into);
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
