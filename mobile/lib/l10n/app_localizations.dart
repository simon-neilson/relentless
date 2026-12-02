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
  /// **'This deletes your account and all of its data for good. It can\'t be undone. Export your data first if you want a copy.'**
  String get privacyDeleteWarning;

  /// No description provided for @privacyDeleteWithGoogle.
  ///
  /// In en, this message translates to:
  /// **'To confirm, pick your Google account again.'**
  String get privacyDeleteWithGoogle;

  /// No description provided for @privacyDeleteWithPassword.
  ///
  /// In en, this message translates to:
  /// **'Enter your password to confirm.'**
  String get privacyDeleteWithPassword;

  /// No description provided for @privacyDeleteConfirm.
  ///
  /// In en, this message translates to:
  /// **'Delete account'**
  String get privacyDeleteConfirm;

  /// No description provided for @testingToolsHeading.
  ///
  /// In en, this message translates to:
  /// **'Testing tools'**
  String get testingToolsHeading;

  /// No description provided for @dataSetSave.
  ///
  /// In en, this message translates to:
  /// **'Save my profile data set'**
  String get dataSetSave;

  /// No description provided for @dataSetSaveBody.
  ///
  /// In en, this message translates to:
  /// **'Your profile, context sections, checklists, targets and interviews, as a file to keep and load again later. Temporary, for testing.'**
  String get dataSetSaveBody;

  /// No description provided for @dataSetLoad.
  ///
  /// In en, this message translates to:
  /// **'Load a profile data set'**
  String get dataSetLoad;

  /// No description provided for @dataSetLoadBody.
  ///
  /// In en, this message translates to:
  /// **'Loads a saved file into the account you\'re signed in to.'**
  String get dataSetLoadBody;

  /// No description provided for @dataSetLoadTitle.
  ///
  /// In en, this message translates to:
  /// **'Load into this account?'**
  String get dataSetLoadTitle;

  /// No description provided for @dataSetLoadWarning.
  ///
  /// In en, this message translates to:
  /// **'This loads the file into {email}. Each section in the file replaces this account\'s section of the same kind, as a new version, so what was there stays in its history.'**
  String dataSetLoadWarning(String email);

  /// No description provided for @dataSetLoadThisAccount.
  ///
  /// In en, this message translates to:
  /// **'the account you\'re signed in to'**
  String get dataSetLoadThisAccount;

  /// No description provided for @dataSetLoadConfirm.
  ///
  /// In en, this message translates to:
  /// **'Choose file'**
  String get dataSetLoadConfirm;

  /// No description provided for @dataSetLoaded.
  ///
  /// In en, this message translates to:
  /// **'Data set loaded. Sections: {sections}, interviews: {interviews}, targets: {targets}.'**
  String dataSetLoaded(int sections, int interviews, int targets);

  /// No description provided for @dataSetNotAFile.
  ///
  /// In en, this message translates to:
  /// **'That file isn\'t a Relentless data set.'**
  String get dataSetNotAFile;

  /// No description provided for @trainingHistoryLoad.
  ///
  /// In en, this message translates to:
  /// **'Load training history'**
  String get trainingHistoryLoad;

  /// No description provided for @trainingHistoryLoadBody.
  ///
  /// In en, this message translates to:
  /// **'Past blocks, sessions and sets from a file. It shows what the file adds before anything is written.'**
  String get trainingHistoryLoadBody;

  /// No description provided for @trainingHistoryCheckTitle.
  ///
  /// In en, this message translates to:
  /// **'Load this training history?'**
  String get trainingHistoryCheckTitle;

  /// No description provided for @trainingHistoryCheckBody.
  ///
  /// In en, this message translates to:
  /// **'Blocks: {blocks}, sessions: {sessions}, sets: {sets}.\nExercises: {have} you have, {library} from the starter library, {fresh} new to review.'**
  String trainingHistoryCheckBody(
    int blocks,
    int sessions,
    int sets,
    int have,
    int library,
    int fresh,
  );

  /// No description provided for @trainingHistoryAlreadyThere.
  ///
  /// In en, this message translates to:
  /// **'Blocks you already have, left out: {count}.'**
  String trainingHistoryAlreadyThere(int count);

  /// No description provided for @trainingHistoryLengthen.
  ///
  /// In en, this message translates to:
  /// **'Sessions already in Train given the file\'s session length: {count}.'**
  String trainingHistoryLengthen(int count);

  /// No description provided for @trainingHistoryConfirm.
  ///
  /// In en, this message translates to:
  /// **'Load'**
  String get trainingHistoryConfirm;

  /// No description provided for @trainingHistoryNothing.
  ///
  /// In en, this message translates to:
  /// **'There\'s nothing new in this file.'**
  String get trainingHistoryNothing;

  /// No description provided for @trainingHistoryLoaded.
  ///
  /// In en, this message translates to:
  /// **'Training history loaded: {sessions} sessions. The coach is estimating their burns.'**
  String trainingHistoryLoaded(int sessions);

  /// No description provided for @trainingHistoryProgressTitle.
  ///
  /// In en, this message translates to:
  /// **'Loading training history'**
  String get trainingHistoryProgressTitle;

  /// No description provided for @trainingHistoryKeepOpen.
  ///
  /// In en, this message translates to:
  /// **'Keep the app open while the blocks save. If it stops, loading the same file again carries on where it left off.'**
  String get trainingHistoryKeepOpen;

  /// No description provided for @trainingHistoryBurnsOnServer.
  ///
  /// In en, this message translates to:
  /// **'Your blocks are saved. The coach works out the burns on the server, so you can close this, or the app, and they still finish.'**
  String get trainingHistoryBurnsOnServer;

  /// No description provided for @trainingHistorySaving.
  ///
  /// In en, this message translates to:
  /// **'Saving blocks {done} of {total} · {name}'**
  String trainingHistorySaving(int done, int total, String name);

  /// No description provided for @trainingHistoryBurning.
  ///
  /// In en, this message translates to:
  /// **'{done} of {total} sessions'**
  String trainingHistoryBurning(int done, int total);

  /// No description provided for @trainingHistoryDoneTitle.
  ///
  /// In en, this message translates to:
  /// **'Training history loaded'**
  String get trainingHistoryDoneTitle;

  /// No description provided for @trainingHistoryFailedTitle.
  ///
  /// In en, this message translates to:
  /// **'Training history didn\'t finish loading'**
  String get trainingHistoryFailedTitle;

  /// No description provided for @trainingHistoryStageCheck.
  ///
  /// In en, this message translates to:
  /// **'Check the file'**
  String get trainingHistoryStageCheck;

  /// No description provided for @trainingHistoryStageSave.
  ///
  /// In en, this message translates to:
  /// **'Save blocks and sessions'**
  String get trainingHistoryStageSave;

  /// No description provided for @trainingHistoryStageBurns.
  ///
  /// In en, this message translates to:
  /// **'Coach works out each session\'s burn'**
  String get trainingHistoryStageBurns;

  /// No description provided for @trainingHistoryClose.
  ///
  /// In en, this message translates to:
  /// **'Close'**
  String get trainingHistoryClose;

  /// No description provided for @trainingHistoryChecked.
  ///
  /// In en, this message translates to:
  /// **'{blocks, plural, =1{1 block} other{{blocks} blocks}}, {sessions, plural, =1{1 session} other{{sessions} sessions}}, {sets, plural, =1{1 set} other{{sets} sets}} to add'**
  String trainingHistoryChecked(int blocks, int sessions, int sets);

  /// No description provided for @trainingHistorySaved.
  ///
  /// In en, this message translates to:
  /// **'Saved {blocks, plural, =1{1 block} other{{blocks} blocks}} and {sessions, plural, =1{1 session} other{{sessions} sessions}}'**
  String trainingHistorySaved(int blocks, int sessions);

  /// No description provided for @trainingHistorySaveFailed.
  ///
  /// In en, this message translates to:
  /// **'Stopped: {message} Blocks already saved stay saved. Load the same file again to carry on.'**
  String trainingHistorySaveFailed(String message);

  /// No description provided for @trainingHistoryBurnsLater.
  ///
  /// In en, this message translates to:
  /// **'{done} of {total} done. The coach has paused, so the rest are picked up the next time the app opens.'**
  String trainingHistoryBurnsLater(int done, int total);

  /// No description provided for @trainingHistoryBurnsDone.
  ///
  /// In en, this message translates to:
  /// **'The coach estimated the burns of {count} sessions.'**
  String trainingHistoryBurnsDone(int count);

  /// No description provided for @trainingHistoryNotAFile.
  ///
  /// In en, this message translates to:
  /// **'That file isn\'t a training history.'**
  String get trainingHistoryNotAFile;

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
  /// **'Your coach interviews you'**
  String get tourCoachTitle;

  /// No description provided for @tourCoachBody.
  ///
  /// In en, this message translates to:
  /// **'Relentless asks a few quick questions about your goals, health, training and how you like to be coached, then writes it up for your coach. Skip anything you like.'**
  String get tourCoachBody;

  /// No description provided for @tourCoachSampleQuestion.
  ///
  /// In en, this message translates to:
  /// **'How many days a week do you train?'**
  String get tourCoachSampleQuestion;

  /// No description provided for @tourCoachSampleItem.
  ///
  /// In en, this message translates to:
  /// **'Training'**
  String get tourCoachSampleItem;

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

  /// No description provided for @signInIntro.
  ///
  /// In en, this message translates to:
  /// **'Sign in with your Google account.'**
  String get signInIntro;

  /// No description provided for @signInGoogle.
  ///
  /// In en, this message translates to:
  /// **'Continue with Google'**
  String get signInGoogle;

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

  /// No description provided for @signInNeedsInvite.
  ///
  /// In en, this message translates to:
  /// **'Create an account with an invite code'**
  String get signInNeedsInvite;

  /// No description provided for @signInUsePassword.
  ///
  /// In en, this message translates to:
  /// **'Made your account before Google sign-in? Use your password'**
  String get signInUsePassword;

  /// No description provided for @signInPasswordIntro.
  ///
  /// In en, this message translates to:
  /// **'Only for accounts made before Google sign-in. Afterwards you\'ll link your Google account once.'**
  String get signInPasswordIntro;

  /// No description provided for @signInUseGoogle.
  ///
  /// In en, this message translates to:
  /// **'Sign in with Google instead'**
  String get signInUseGoogle;

  /// No description provided for @googleNotConfigured.
  ///
  /// In en, this message translates to:
  /// **'Google sign-in isn\'t set up in this build yet.'**
  String get googleNotConfigured;

  /// No description provided for @googleFailed.
  ///
  /// In en, this message translates to:
  /// **'Google sign-in didn\'t work. Check your connection and try again.'**
  String get googleFailed;

  /// No description provided for @linkGoogleTitle.
  ///
  /// In en, this message translates to:
  /// **'Sign in with Google from now on'**
  String get linkGoogleTitle;

  /// No description provided for @linkGoogleBody.
  ///
  /// In en, this message translates to:
  /// **'Relentless now signs in with Google instead of a password. Link your Google account once and everything you\'ve logged stays with your account. After that, your password stops working and you sign in with Google.'**
  String get linkGoogleBody;

  /// No description provided for @linkGoogleButton.
  ///
  /// In en, this message translates to:
  /// **'Link Google account'**
  String get linkGoogleButton;

  /// No description provided for @linkGoogleLater.
  ///
  /// In en, this message translates to:
  /// **'Not now'**
  String get linkGoogleLater;

  /// No description provided for @registerTitle.
  ///
  /// In en, this message translates to:
  /// **'Create your account'**
  String get registerTitle;

  /// No description provided for @registerIntro.
  ///
  /// In en, this message translates to:
  /// **'Relentless is invite-only for now. Enter the code you were given, then continue with your Google account.'**
  String get registerIntro;

  /// No description provided for @registerButton.
  ///
  /// In en, this message translates to:
  /// **'Continue with Google'**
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

  /// Opens the full terms or privacy notice from the consent screen.
  ///
  /// In en, this message translates to:
  /// **'Read in full'**
  String get legalRead;

  /// No description provided for @legalNotLoaded.
  ///
  /// In en, this message translates to:
  /// **'This document couldn\'t be opened. Try again.'**
  String get legalNotLoaded;

  /// No description provided for @legalClose.
  ///
  /// In en, this message translates to:
  /// **'Close'**
  String get legalClose;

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
  /// **'Let reminders say what they\'re about, such as which measurement is due, even on the lock screen. Off keeps health details out of notifications, and your own reminders\' names off the lock screen.'**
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

  /// No description provided for @reminderMeasurements.
  ///
  /// In en, this message translates to:
  /// **'Measurements'**
  String get reminderMeasurements;

  /// No description provided for @reminderMeasurementsBody.
  ///
  /// In en, this message translates to:
  /// **'For the ones you take yourself. Ones a device syncs get no reminder.'**
  String get reminderMeasurementsBody;

  /// No description provided for @reminderMeasurementsTimeHelp.
  ///
  /// In en, this message translates to:
  /// **'Measurement reminder'**
  String get reminderMeasurementsTimeHelp;

  /// No description provided for @reminderUnlogged.
  ///
  /// In en, this message translates to:
  /// **'Days with nothing logged'**
  String get reminderUnlogged;

  /// No description provided for @reminderUnloggedBody.
  ///
  /// In en, this message translates to:
  /// **'A prompt to tell your coach roughly what happened.'**
  String get reminderUnloggedBody;

  /// No description provided for @reminderUnloggedTimeHelp.
  ///
  /// In en, this message translates to:
  /// **'Prompt for days with nothing logged'**
  String get reminderUnloggedTimeHelp;

  /// Notification title. Shown on the lock screen, so it must never mention health details (FR-NOT-02).
  ///
  /// In en, this message translates to:
  /// **'Time to measure'**
  String get reminderMeasurementsNotificationTitle;

  /// No description provided for @reminderMeasurementsNotificationBody.
  ///
  /// In en, this message translates to:
  /// **'Tap to log today\'s measurements.'**
  String get reminderMeasurementsNotificationBody;

  /// Only used when the user has allowed details in notifications.
  ///
  /// In en, this message translates to:
  /// **'Due today: {types}.'**
  String reminderMeasurementsNotificationDetails(String types);

  /// No description provided for @reminderMeasurementsChannel.
  ///
  /// In en, this message translates to:
  /// **'Measurements'**
  String get reminderMeasurementsChannel;

  /// Notification title. Shown on the lock screen, so it must never mention health details (FR-NOT-02).
  ///
  /// In en, this message translates to:
  /// **'Fill in recent days'**
  String get reminderUnloggedNotificationTitle;

  /// No description provided for @reminderUnloggedNotificationBody.
  ///
  /// In en, this message translates to:
  /// **'Tell your coach roughly what happened.'**
  String get reminderUnloggedNotificationBody;

  /// Only used when the user has allowed details in notifications.
  ///
  /// In en, this message translates to:
  /// **'{days, plural, =1{A recent day has nothing logged.} other{{days} recent days have nothing logged.}} Tell your coach roughly what happened.'**
  String reminderUnloggedNotificationDetails(int days);

  /// No description provided for @reminderUnloggedChannel.
  ///
  /// In en, this message translates to:
  /// **'Days with nothing logged'**
  String get reminderUnloggedChannel;

  /// No description provided for @reminderOwnChannel.
  ///
  /// In en, this message translates to:
  /// **'Your reminders'**
  String get reminderOwnChannel;

  /// No description provided for @reminderOwnBody.
  ///
  /// In en, this message translates to:
  /// **'A reminder you set.'**
  String get reminderOwnBody;

  /// No description provided for @reminderOwnHabitBody.
  ///
  /// In en, this message translates to:
  /// **'Tap to tick it off.'**
  String get reminderOwnHabitBody;

  /// No description provided for @reminderOwnSessionBody.
  ///
  /// In en, this message translates to:
  /// **'Tap to start the session.'**
  String get reminderOwnSessionBody;

  /// No description provided for @reminderOwnGoalBody.
  ///
  /// In en, this message translates to:
  /// **'Tap to see how it\'s going.'**
  String get reminderOwnGoalBody;

  /// No description provided for @reminderHeldChannel.
  ///
  /// In en, this message translates to:
  /// **'Held in quiet hours'**
  String get reminderHeldChannel;

  /// No description provided for @reminderHeldTitle.
  ///
  /// In en, this message translates to:
  /// **'Quiet hours are over'**
  String get reminderHeldTitle;

  /// One notification for every reminder that came due in quiet hours (FR-NOT-04). Hidden on a locked screen unless the user allows details.
  ///
  /// In en, this message translates to:
  /// **'While it was quiet: {names}.'**
  String reminderHeldBody(String names);

  /// No description provided for @reminderOwnTitle.
  ///
  /// In en, this message translates to:
  /// **'Your reminders'**
  String get reminderOwnTitle;

  /// No description provided for @reminderOwnEmpty.
  ///
  /// In en, this message translates to:
  /// **'Add your own, such as eye exercises at 6 pm on weekdays. You can also ask in Log: \"remind me to stretch at 7\".'**
  String get reminderOwnEmpty;

  /// No description provided for @reminderOwnAdd.
  ///
  /// In en, this message translates to:
  /// **'Add a reminder'**
  String get reminderOwnAdd;

  /// No description provided for @reminderOwnFull.
  ///
  /// In en, this message translates to:
  /// **'{count} is the most. Remove one to add another.'**
  String reminderOwnFull(int count);

  /// No description provided for @reminderOwnWhen.
  ///
  /// In en, this message translates to:
  /// **'{days} at {time}'**
  String reminderOwnWhen(String days, String time);

  /// No description provided for @reminderOwnOpens.
  ///
  /// In en, this message translates to:
  /// **'Opens {name}'**
  String reminderOwnOpens(String name);

  /// No description provided for @reminderOwnNew.
  ///
  /// In en, this message translates to:
  /// **'New reminder'**
  String get reminderOwnNew;

  /// No description provided for @reminderOwnEdit.
  ///
  /// In en, this message translates to:
  /// **'Edit reminder'**
  String get reminderOwnEdit;

  /// No description provided for @reminderOwnName.
  ///
  /// In en, this message translates to:
  /// **'What to remind you of'**
  String get reminderOwnName;

  /// No description provided for @reminderOwnDays.
  ///
  /// In en, this message translates to:
  /// **'Days'**
  String get reminderOwnDays;

  /// No description provided for @reminderOwnTimeHelp.
  ///
  /// In en, this message translates to:
  /// **'Remind me at'**
  String get reminderOwnTimeHelp;

  /// No description provided for @reminderOwnOpensLabel.
  ///
  /// In en, this message translates to:
  /// **'Tapping it opens'**
  String get reminderOwnOpensLabel;

  /// No description provided for @reminderOwnOpensToday.
  ///
  /// In en, this message translates to:
  /// **'Today'**
  String get reminderOwnOpensToday;

  /// No description provided for @reminderOwnPickTitle.
  ///
  /// In en, this message translates to:
  /// **'What should it open?'**
  String get reminderOwnPickTitle;

  /// No description provided for @reminderOwnPickHabits.
  ///
  /// In en, this message translates to:
  /// **'A habit, ready to tick'**
  String get reminderOwnPickHabits;

  /// No description provided for @reminderOwnPickGoals.
  ///
  /// In en, this message translates to:
  /// **'A goal on Today'**
  String get reminderOwnPickGoals;

  /// No description provided for @reminderOwnPickSessions.
  ///
  /// In en, this message translates to:
  /// **'A session to start'**
  String get reminderOwnPickSessions;

  /// No description provided for @reminderOwnPickNone.
  ///
  /// In en, this message translates to:
  /// **'Nothing to link yet. Habits and goals come from Your coach, and sessions from your training block.'**
  String get reminderOwnPickNone;

  /// No description provided for @reminderOwnSkips.
  ///
  /// In en, this message translates to:
  /// **'Not sent on a day it\'s already done.'**
  String get reminderOwnSkips;

  /// No description provided for @reminderOwnSave.
  ///
  /// In en, this message translates to:
  /// **'Save'**
  String get reminderOwnSave;

  /// No description provided for @reminderOwnDelete.
  ///
  /// In en, this message translates to:
  /// **'Remove reminder'**
  String get reminderOwnDelete;

  /// No description provided for @reminderOwnNeedsName.
  ///
  /// In en, this message translates to:
  /// **'Give it a name.'**
  String get reminderOwnNeedsName;

  /// No description provided for @reminderOwnNeedsDay.
  ///
  /// In en, this message translates to:
  /// **'Pick at least one day.'**
  String get reminderOwnNeedsDay;

  /// No description provided for @reminderEveryDay.
  ///
  /// In en, this message translates to:
  /// **'Every day'**
  String get reminderEveryDay;

  /// No description provided for @reminderWeekdays.
  ///
  /// In en, this message translates to:
  /// **'Weekdays'**
  String get reminderWeekdays;

  /// No description provided for @reminderWeekends.
  ///
  /// In en, this message translates to:
  /// **'Weekends'**
  String get reminderWeekends;

  /// No description provided for @reminderQuietTitle.
  ///
  /// In en, this message translates to:
  /// **'Quiet hours'**
  String get reminderQuietTitle;

  /// No description provided for @reminderQuietIntro.
  ///
  /// In en, this message translates to:
  /// **'No reminder arrives in quiet hours. Anything due waits until they end, then comes as one notification. The rest timer still sounds.'**
  String get reminderQuietIntro;

  /// No description provided for @reminderQuietAdd.
  ///
  /// In en, this message translates to:
  /// **'Add quiet hours'**
  String get reminderQuietAdd;

  /// No description provided for @reminderQuietRange.
  ///
  /// In en, this message translates to:
  /// **'{start} to {end}'**
  String reminderQuietRange(String start, String end);

  /// No description provided for @reminderQuietOvernight.
  ///
  /// In en, this message translates to:
  /// **'Ends the next day'**
  String get reminderQuietOvernight;

  /// No description provided for @reminderQuietFrom.
  ///
  /// In en, this message translates to:
  /// **'From'**
  String get reminderQuietFrom;

  /// No description provided for @reminderQuietTo.
  ///
  /// In en, this message translates to:
  /// **'To'**
  String get reminderQuietTo;

  /// No description provided for @reminderQuietFromHelp.
  ///
  /// In en, this message translates to:
  /// **'Quiet from'**
  String get reminderQuietFromHelp;

  /// No description provided for @reminderQuietToHelp.
  ///
  /// In en, this message translates to:
  /// **'Quiet until'**
  String get reminderQuietToHelp;

  /// No description provided for @reminderQuietDelete.
  ///
  /// In en, this message translates to:
  /// **'Remove quiet hours'**
  String get reminderQuietDelete;

  /// No description provided for @reminderQuietSameTime.
  ///
  /// In en, this message translates to:
  /// **'It has to end at a different time from when it starts.'**
  String get reminderQuietSameTime;

  /// No description provided for @logHabitReady.
  ///
  /// In en, this message translates to:
  /// **'Tick it off for today?'**
  String get logHabitReady;

  /// No description provided for @logHabitTick.
  ///
  /// In en, this message translates to:
  /// **'Tick it off'**
  String get logHabitTick;

  /// No description provided for @logHabitTicked.
  ///
  /// In en, this message translates to:
  /// **'Ticked {name} for today.'**
  String logHabitTicked(String name);

  /// No description provided for @trainStartFromReminder.
  ///
  /// In en, this message translates to:
  /// **'Ready for {session}?'**
  String trainStartFromReminder(String session);

  /// No description provided for @trainNotNow.
  ///
  /// In en, this message translates to:
  /// **'Not now'**
  String get trainNotNow;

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

  /// No description provided for @hcAlreadyGranted.
  ///
  /// In en, this message translates to:
  /// **'Already connected: Relentless can read {granted} of {total} types. Run it again to see what\'s shared.'**
  String hcAlreadyGranted(int granted, int total);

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
  /// **'Not in use'**
  String get coachSectionDraft;

  /// No description provided for @coachSectionActive.
  ///
  /// In en, this message translates to:
  /// **'In use'**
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
  /// **'Let your coach interview you and write it, or write it yourself.'**
  String get coachSectionEmptyBody;

  /// No description provided for @coachSectionWriteYourself.
  ///
  /// In en, this message translates to:
  /// **'Write it yourself'**
  String get coachSectionWriteYourself;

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

  /// No description provided for @coachTaskNutritionist.
  ///
  /// In en, this message translates to:
  /// **'Nutritionist'**
  String get coachTaskNutritionist;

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

  /// No description provided for @coachTaskSessionBurn.
  ///
  /// In en, this message translates to:
  /// **'Session burns'**
  String get coachTaskSessionBurn;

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
  /// **'Start using'**
  String get coachSectionMakeActive;

  /// No description provided for @coachSectionMakeDraft.
  ///
  /// In en, this message translates to:
  /// **'Stop using'**
  String get coachSectionMakeDraft;

  /// No description provided for @coachSectionArchive.
  ///
  /// In en, this message translates to:
  /// **'Archive'**
  String get coachSectionArchive;

  /// No description provided for @coachSectionActiveHint.
  ///
  /// In en, this message translates to:
  /// **'Your coach only uses sections marked In use.'**
  String get coachSectionActiveHint;

  /// No description provided for @coachSectionMadeActive.
  ///
  /// In en, this message translates to:
  /// **'Your coach is now using {title}.'**
  String coachSectionMadeActive(String title);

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

  /// No description provided for @coachHistoryByInterview.
  ///
  /// In en, this message translates to:
  /// **'From your interview'**
  String get coachHistoryByInterview;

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

  /// No description provided for @coachSectionClear.
  ///
  /// In en, this message translates to:
  /// **'Clear and start again'**
  String get coachSectionClear;

  /// No description provided for @coachSectionClearBody.
  ///
  /// In en, this message translates to:
  /// **'This empties “{title}” and makes it a draft, ready for a fresh interview, and its checklist starts again. The current text stays in History, so you can bring it back.'**
  String coachSectionClearBody(String title);

  /// No description provided for @coachSectionClearConfirm.
  ///
  /// In en, this message translates to:
  /// **'Clear'**
  String get coachSectionClearConfirm;

  /// No description provided for @coachSectionCleared.
  ///
  /// In en, this message translates to:
  /// **'Cleared. The old text is in History.'**
  String get coachSectionCleared;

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
  /// **'Must-have'**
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
  /// **'Nice to have'**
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
  /// **'{covered} of {total} must-haves'**
  String coverageCore(int covered, int total);

  /// No description provided for @profileCoverage.
  ///
  /// In en, this message translates to:
  /// **'Your coach knows {percent}% of what it needs'**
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

  /// No description provided for @trainDoAgain.
  ///
  /// In en, this message translates to:
  /// **'Do again'**
  String get trainDoAgain;

  /// No description provided for @trainGoToExercise.
  ///
  /// In en, this message translates to:
  /// **'Next: {name}'**
  String trainGoToExercise(String name);

  /// No description provided for @trainSaveSetN.
  ///
  /// In en, this message translates to:
  /// **'Save set {number}'**
  String trainSaveSetN(int number);

  /// No description provided for @trainSetSaved.
  ///
  /// In en, this message translates to:
  /// **'Set saved'**
  String get trainSetSaved;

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
  /// **'{left, plural, =1{1 set still to do is left out.} other{{left} sets still to do are left out.}} You can edit the session afterwards.'**
  String trainFinishBody(int left);

  /// No description provided for @trainFinishAllDone.
  ///
  /// In en, this message translates to:
  /// **'All {done} sets are done.'**
  String trainFinishAllDone(int done);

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

  /// No description provided for @trainChooseSession.
  ///
  /// In en, this message translates to:
  /// **'Choose another session'**
  String get trainChooseSession;

  /// No description provided for @trainChooseSessionTitle.
  ///
  /// In en, this message translates to:
  /// **'Which session?'**
  String get trainChooseSessionTitle;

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

  /// On the last set of an exercise: the fewest reps at this weight that take the exercise past last time's volume (FR-TRN-30).
  ///
  /// In en, this message translates to:
  /// **'{reps, plural, =1{1 rep beats last time} other{{reps} reps beat last time}} ({volume} kg)'**
  String trainBeatLastTimeReps(int reps, String volume);

  /// On the last set of an exercise, when today's sets have already passed last time's volume (FR-TRN-30).
  ///
  /// In en, this message translates to:
  /// **'Last time beaten ({volume} kg). Every rep adds'**
  String trainBeatLastTimeDone(String volume);

  /// No description provided for @trainNowSuggested.
  ///
  /// In en, this message translates to:
  /// **'Now · target {set}'**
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
  /// **'target'**
  String get trainSuggested;

  /// No description provided for @trainRestAfterSet.
  ///
  /// In en, this message translates to:
  /// **'Rest after this set'**
  String get trainRestAfterSet;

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

  /// No description provided for @trainChipDoneSemantics.
  ///
  /// In en, this message translates to:
  /// **'{exercise}, all {done} sets done, {change} on last time'**
  String trainChipDoneSemantics(String exercise, int done, String change);

  /// No description provided for @trainSetFeedback.
  ///
  /// In en, this message translates to:
  /// **'Set {number} · {today} vs {last} last time'**
  String trainSetFeedback(int number, String today, String last);

  /// No description provided for @trainSetFeedbackFirst.
  ///
  /// In en, this message translates to:
  /// **'Set {number} · {today} · nothing to compare yet'**
  String trainSetFeedbackFirst(int number, String today);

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

  /// No description provided for @trainKcalFromCoach.
  ///
  /// In en, this message translates to:
  /// **'{kcal} active kcal added to today’s energy balance · estimated by your coach from your sets'**
  String trainKcalFromCoach(int kcal);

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
  /// **'Set {number}, to do, target {today}. Tap to do it now.'**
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

  /// No description provided for @trainStartFromSplit.
  ///
  /// In en, this message translates to:
  /// **'Start from a split'**
  String get trainStartFromSplit;

  /// No description provided for @trainStartFromSplitHint.
  ///
  /// In en, this message translates to:
  /// **'Pick a standard split to fill in the sessions and exercises. You can change anything before you save.'**
  String get trainStartFromSplitHint;

  /// No description provided for @trainStartFromScratch.
  ///
  /// In en, this message translates to:
  /// **'Start from scratch'**
  String get trainStartFromScratch;

  /// No description provided for @trainChooseDifferentSplit.
  ///
  /// In en, this message translates to:
  /// **'Choose a different start'**
  String get trainChooseDifferentSplit;

  /// No description provided for @trainSplitSessions.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 session} other{{count} sessions}} · {names}'**
  String trainSplitSessions(int count, String names);

  /// No description provided for @trainAddsToLibrary.
  ///
  /// In en, this message translates to:
  /// **'Adds it to your library'**
  String get trainAddsToLibrary;

  /// No description provided for @trainAddNamedExercise.
  ///
  /// In en, this message translates to:
  /// **'Add “{name}” as a new exercise'**
  String trainAddNamedExercise(String name);

  /// No description provided for @trainAddNamedExerciseHint.
  ///
  /// In en, this message translates to:
  /// **'Set its muscles, equipment and how the weight is counted'**
  String get trainAddNamedExerciseHint;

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
  /// **'Copied from another of your blocks'**
  String get trainCopiedFrom;

  /// No description provided for @trainCopiedFromBlock.
  ///
  /// In en, this message translates to:
  /// **'Copied from {name}'**
  String trainCopiedFromBlock(String name);

  /// No description provided for @trainCopyAsNewBlock.
  ///
  /// In en, this message translates to:
  /// **'Copy as new block'**
  String get trainCopyAsNewBlock;

  /// No description provided for @trainCopyOneOfYourBlocks.
  ///
  /// In en, this message translates to:
  /// **'Copy one of your blocks'**
  String get trainCopyOneOfYourBlocks;

  /// No description provided for @trainCopyOneOfYourBlocksHint.
  ///
  /// In en, this message translates to:
  /// **'Run a block again with small changes. The copy keeps its sessions, exercises and sets, and starts fresh.'**
  String get trainCopyOneOfYourBlocksHint;

  /// No description provided for @trainBlockCardDetail.
  ///
  /// In en, this message translates to:
  /// **'{weeks, plural, =1{1 week} other{{weeks} weeks}} · {status}'**
  String trainBlockCardDetail(int weeks, String status);

  /// No description provided for @trainBlockStatusRunning.
  ///
  /// In en, this message translates to:
  /// **'running'**
  String get trainBlockStatusRunning;

  /// No description provided for @trainBlockStatusPlanned.
  ///
  /// In en, this message translates to:
  /// **'planned'**
  String get trainBlockStatusPlanned;

  /// No description provided for @trainBlockStatusFinished.
  ///
  /// In en, this message translates to:
  /// **'finished {date}'**
  String trainBlockStatusFinished(String date);

  /// No description provided for @trainStartNow.
  ///
  /// In en, this message translates to:
  /// **'Start it now'**
  String get trainStartNow;

  /// No description provided for @trainStartNowOn.
  ///
  /// In en, this message translates to:
  /// **'Ends {name} today. Its logged sessions stay.'**
  String trainStartNowOn(String name);

  /// No description provided for @trainStartNowOff.
  ///
  /// In en, this message translates to:
  /// **'Saved as planned. {name} carries on.'**
  String trainStartNowOff(String name);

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

  /// No description provided for @trainExerciseCopyOf.
  ///
  /// In en, this message translates to:
  /// **'A copy of {name}, with its muscles and settings. Give it its own name.'**
  String trainExerciseCopyOf(String name);

  /// No description provided for @trainCopyAsNew.
  ///
  /// In en, this message translates to:
  /// **'Copy as new exercise'**
  String get trainCopyAsNew;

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

  /// No description provided for @trainBlockVolumeLabel.
  ///
  /// In en, this message translates to:
  /// **'Block volume'**
  String get trainBlockVolumeLabel;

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

  /// No description provided for @trainNoStalls.
  ///
  /// In en, this message translates to:
  /// **'Nothing has gone {weeks} weeks without a new best.'**
  String trainNoStalls(int weeks);

  /// No description provided for @trainThisBlock.
  ///
  /// In en, this message translates to:
  /// **'This block'**
  String get trainThisBlock;

  /// No description provided for @trainBlockWeekOf.
  ///
  /// In en, this message translates to:
  /// **'Week {week} of {weeks}'**
  String trainBlockWeekOf(int week, int weeks);

  /// No description provided for @trainOfSessions.
  ///
  /// In en, this message translates to:
  /// **'of {planned} sessions'**
  String trainOfSessions(int planned);

  /// No description provided for @trainBlockPercentDone.
  ///
  /// In en, this message translates to:
  /// **'{percent}% done'**
  String trainBlockPercentDone(int percent);

  /// No description provided for @trainWeekSessions.
  ///
  /// In en, this message translates to:
  /// **'Wk {week} · {done}/{planned}'**
  String trainWeekSessions(int week, int done, int planned);

  /// No description provided for @trainBlockProgressSemantics.
  ///
  /// In en, this message translates to:
  /// **'{done} of {planned} sessions done, week {week} of {weeks}'**
  String trainBlockProgressSemantics(
    int done,
    int planned,
    int week,
    int weeks,
  );

  /// No description provided for @trainPerSession.
  ///
  /// In en, this message translates to:
  /// **'Per session'**
  String get trainPerSession;

  /// No description provided for @trainBlockSoFar.
  ///
  /// In en, this message translates to:
  /// **'So far {percent}% of {block}\'s {volume} kg'**
  String trainBlockSoFar(int percent, String block, String volume);

  /// No description provided for @trainAgainstBlockShort.
  ///
  /// In en, this message translates to:
  /// **'against {block}'**
  String trainAgainstBlockShort(String block);

  /// No description provided for @trainSessionsByWeek.
  ///
  /// In en, this message translates to:
  /// **'Sessions by week'**
  String get trainSessionsByWeek;

  /// No description provided for @trainSessionsByWeekNote.
  ///
  /// In en, this message translates to:
  /// **'Volume in kg. ▲ ▼ compare with the same session the week before; week 1 with the last block.'**
  String get trainSessionsByWeekNote;

  /// No description provided for @trainWeekTotal.
  ///
  /// In en, this message translates to:
  /// **'Total'**
  String get trainWeekTotal;

  /// No description provided for @trainWeekNotDone.
  ///
  /// In en, this message translates to:
  /// **'week {week} not done'**
  String trainWeekNotDone(int week);

  /// No description provided for @trainWeekVolume.
  ///
  /// In en, this message translates to:
  /// **'week {week} {volume} kg {change}'**
  String trainWeekVolume(int week, String volume, String change);

  /// No description provided for @trainWeekToDo.
  ///
  /// In en, this message translates to:
  /// **'to do'**
  String get trainWeekToDo;

  /// No description provided for @trainWeekMissed.
  ///
  /// In en, this message translates to:
  /// **'missed'**
  String get trainWeekMissed;

  /// No description provided for @trainOpenBlockGrid.
  ///
  /// In en, this message translates to:
  /// **'Open the block grid'**
  String get trainOpenBlockGrid;

  /// No description provided for @trainStallsNote.
  ///
  /// In en, this message translates to:
  /// **'No new best est. 1RM or volume for {weeks} weeks or more. Longest first.'**
  String trainStallsNote(int weeks);

  /// No description provided for @trainStallWeeks.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 week} other{{count} weeks}}'**
  String trainStallWeeks(int count);

  /// No description provided for @trainStallBest.
  ///
  /// In en, this message translates to:
  /// **'Best'**
  String get trainStallBest;

  /// No description provided for @trainStallLatest.
  ///
  /// In en, this message translates to:
  /// **'Latest'**
  String get trainStallLatest;

  /// No description provided for @trainStallSetDetail.
  ///
  /// In en, this message translates to:
  /// **'Est. 1RM {e1rm} kg · {date}'**
  String trainStallSetDetail(String e1rm, String date);

  /// No description provided for @trainStallTarget.
  ///
  /// In en, this message translates to:
  /// **'Target to beat your best: '**
  String get trainStallTarget;

  /// No description provided for @trainStallTargetSet.
  ///
  /// In en, this message translates to:
  /// **'{load} kg × {reps}'**
  String trainStallTargetSet(String load, int reps);

  /// No description provided for @trainSeeHistory.
  ///
  /// In en, this message translates to:
  /// **'See history'**
  String get trainSeeHistory;

  /// No description provided for @trainAskCoach.
  ///
  /// In en, this message translates to:
  /// **'Ask the coach'**
  String get trainAskCoach;

  /// No description provided for @trainStallQuestion.
  ///
  /// In en, this message translates to:
  /// **'My {exercise} hasn\'t had a new best for {weeks} weeks. My best is {best} and my latest is {latest}. What should I try?'**
  String trainStallQuestion(
    String exercise,
    int weeks,
    String best,
    String latest,
  );

  /// No description provided for @trainImproving.
  ///
  /// In en, this message translates to:
  /// **'New best in the latest week'**
  String get trainImproving;

  /// No description provided for @trainStalledFor.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{No new best for 1 week} other{No new best for {count} weeks}}'**
  String trainStalledFor(int count);

  /// No description provided for @trainMostRepsLabel.
  ///
  /// In en, this message translates to:
  /// **'Most reps at a weight'**
  String get trainMostRepsLabel;

  /// No description provided for @trainShowBy.
  ///
  /// In en, this message translates to:
  /// **'Show by'**
  String get trainShowBy;

  /// No description provided for @trainPeriod.
  ///
  /// In en, this message translates to:
  /// **'Period'**
  String get trainPeriod;

  /// No description provided for @trainWeeksShort.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 wk} other{{count} wks}}'**
  String trainWeeksShort(int count);

  /// No description provided for @trainWeeklyAverageNote.
  ///
  /// In en, this message translates to:
  /// **'Sets and kg in an average week, busiest first.'**
  String get trainWeeklyAverageNote;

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

  /// No description provided for @interviewStart.
  ///
  /// In en, this message translates to:
  /// **'Interview me'**
  String get interviewStart;

  /// No description provided for @interviewResume.
  ///
  /// In en, this message translates to:
  /// **'Carry on with the interview'**
  String get interviewResume;

  /// No description provided for @interviewCardTitle.
  ///
  /// In en, this message translates to:
  /// **'Let your coach interview you'**
  String get interviewCardTitle;

  /// No description provided for @interviewCardBody.
  ///
  /// In en, this message translates to:
  /// **'A few quick questions, one at a time, and skip anything you like. Your coach writes the section from your answers and saves it, and you can change it any time.'**
  String get interviewCardBody;

  /// No description provided for @interviewCardBodyMore.
  ///
  /// In en, this message translates to:
  /// **'Answer a few more questions to fill the gaps, or to bring it up to date.'**
  String get interviewCardBodyMore;

  /// No description provided for @interviewAboutItem.
  ///
  /// In en, this message translates to:
  /// **'Interview me about this'**
  String get interviewAboutItem;

  /// No description provided for @interviewTitle.
  ///
  /// In en, this message translates to:
  /// **'Interview: {section}'**
  String interviewTitle(String section);

  /// No description provided for @interviewFocusTitle.
  ///
  /// In en, this message translates to:
  /// **'Just: {item}'**
  String interviewFocusTitle(String item);

  /// No description provided for @interviewStarting.
  ///
  /// In en, this message translates to:
  /// **'Your coach is getting the first question ready.'**
  String get interviewStarting;

  /// No description provided for @interviewThinking.
  ///
  /// In en, this message translates to:
  /// **'Thinking about your answer'**
  String get interviewThinking;

  /// No description provided for @interviewNext.
  ///
  /// In en, this message translates to:
  /// **'Next'**
  String get interviewNext;

  /// No description provided for @interviewSkip.
  ///
  /// In en, this message translates to:
  /// **'Skip this question'**
  String get interviewSkip;

  /// No description provided for @interviewNotRelevant.
  ///
  /// In en, this message translates to:
  /// **'Not relevant'**
  String get interviewNotRelevant;

  /// No description provided for @interviewEnough.
  ///
  /// In en, this message translates to:
  /// **'That\'s enough'**
  String get interviewEnough;

  /// No description provided for @interviewBack.
  ///
  /// In en, this message translates to:
  /// **'Back'**
  String get interviewBack;

  /// No description provided for @interviewPause.
  ///
  /// In en, this message translates to:
  /// **'Pause'**
  String get interviewPause;

  /// No description provided for @interviewPaused.
  ///
  /// In en, this message translates to:
  /// **'Paused. Pick it up any time from Your coach.'**
  String get interviewPaused;

  /// No description provided for @interviewDraftNow.
  ///
  /// In en, this message translates to:
  /// **'Finish and save now'**
  String get interviewDraftNow;

  /// No description provided for @interviewDiscard.
  ///
  /// In en, this message translates to:
  /// **'Throw this interview away'**
  String get interviewDiscard;

  /// No description provided for @interviewFollowUp.
  ///
  /// In en, this message translates to:
  /// **'Follow-up'**
  String get interviewFollowUp;

  /// No description provided for @interviewOptional.
  ///
  /// In en, this message translates to:
  /// **'Optional'**
  String get interviewOptional;

  /// No description provided for @interviewWhy.
  ///
  /// In en, this message translates to:
  /// **'Why: {why}'**
  String interviewWhy(String why);

  /// No description provided for @interviewYes.
  ///
  /// In en, this message translates to:
  /// **'Yes'**
  String get interviewYes;

  /// No description provided for @interviewNo.
  ///
  /// In en, this message translates to:
  /// **'No'**
  String get interviewNo;

  /// No description provided for @interviewAddDetail.
  ///
  /// In en, this message translates to:
  /// **'Add detail (optional)'**
  String get interviewAddDetail;

  /// No description provided for @interviewYourAnswer.
  ///
  /// In en, this message translates to:
  /// **'Your answer'**
  String get interviewYourAnswer;

  /// No description provided for @interviewFrom.
  ///
  /// In en, this message translates to:
  /// **'From'**
  String get interviewFrom;

  /// No description provided for @interviewTo.
  ///
  /// In en, this message translates to:
  /// **'To'**
  String get interviewTo;

  /// No description provided for @interviewPickDate.
  ///
  /// In en, this message translates to:
  /// **'Pick a date'**
  String get interviewPickDate;

  /// No description provided for @interviewAddRow.
  ///
  /// In en, this message translates to:
  /// **'Add another'**
  String get interviewAddRow;

  /// No description provided for @interviewRemoveRow.
  ///
  /// In en, this message translates to:
  /// **'Remove'**
  String get interviewRemoveRow;

  /// No description provided for @interviewListNone.
  ///
  /// In en, this message translates to:
  /// **'None'**
  String get interviewListNone;

  /// No description provided for @interviewListEmptyHint.
  ///
  /// In en, this message translates to:
  /// **'Nothing to list? Leave it empty and tap Next.'**
  String get interviewListEmptyHint;

  /// No description provided for @interviewDoneTitle.
  ///
  /// In en, this message translates to:
  /// **'That\'s everything for now'**
  String get interviewDoneTitle;

  /// No description provided for @interviewDoneBody.
  ///
  /// In en, this message translates to:
  /// **'Your coach has what it needs, but saving the section didn\'t work. Try again.'**
  String get interviewDoneBody;

  /// No description provided for @interviewDraftIt.
  ///
  /// In en, this message translates to:
  /// **'Save to my coach'**
  String get interviewDraftIt;

  /// No description provided for @interviewDrafting.
  ///
  /// In en, this message translates to:
  /// **'Writing up your section and saving it'**
  String get interviewDrafting;

  /// No description provided for @interviewReviewTitle.
  ///
  /// In en, this message translates to:
  /// **'Check your draft'**
  String get interviewReviewTitle;

  /// No description provided for @interviewReviewBody.
  ///
  /// In en, this message translates to:
  /// **'Edit anything that isn\'t right. Nothing is saved until you tap Save.'**
  String get interviewReviewBody;

  /// No description provided for @interviewCovered.
  ///
  /// In en, this message translates to:
  /// **'Covered'**
  String get interviewCovered;

  /// No description provided for @interviewMissing.
  ///
  /// In en, this message translates to:
  /// **'Still missing'**
  String get interviewMissing;

  /// No description provided for @interviewTargets.
  ///
  /// In en, this message translates to:
  /// **'Targets it suggests'**
  String get interviewTargets;

  /// No description provided for @interviewTargetsBody.
  ///
  /// In en, this message translates to:
  /// **'Ticked targets are added for you to confirm.'**
  String get interviewTargetsBody;

  /// No description provided for @interviewActivate.
  ///
  /// In en, this message translates to:
  /// **'Use this section for coaching now'**
  String get interviewActivate;

  /// No description provided for @interviewSave.
  ///
  /// In en, this message translates to:
  /// **'Save to section'**
  String get interviewSave;

  /// No description provided for @interviewSaved.
  ///
  /// In en, this message translates to:
  /// **'Saved to {section}'**
  String interviewSaved(String section);

  /// No description provided for @interviewSavedTitle.
  ///
  /// In en, this message translates to:
  /// **'Saved to {section}'**
  String interviewSavedTitle(String section);

  /// No description provided for @interviewSavedBody.
  ///
  /// In en, this message translates to:
  /// **'Your coach is using it now. Read or change it any time from the section, and bring back an earlier version from its History.'**
  String get interviewSavedBody;

  /// No description provided for @interviewStillOpen.
  ///
  /// In en, this message translates to:
  /// **'Still open'**
  String get interviewStillOpen;

  /// No description provided for @interviewStillOpenBody.
  ///
  /// In en, this message translates to:
  /// **'Your coach stopped before covering these. Keep going to answer them now, or come back to them later.'**
  String get interviewStillOpenBody;

  /// No description provided for @interviewKeepGoing.
  ///
  /// In en, this message translates to:
  /// **'Keep going'**
  String get interviewKeepGoing;

  /// No description provided for @interviewDoneForNow.
  ///
  /// In en, this message translates to:
  /// **'Done for now'**
  String get interviewDoneForNow;

  /// No description provided for @interviewDone.
  ///
  /// In en, this message translates to:
  /// **'Done'**
  String get interviewDone;

  /// No description provided for @interviewAnswered.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 answer so far} other{{count} answers so far}}'**
  String interviewAnswered(int count);

  /// No description provided for @interviewOpenHeading.
  ///
  /// In en, this message translates to:
  /// **'Interviews in progress'**
  String get interviewOpenHeading;

  /// No description provided for @interviewPausedLabel.
  ///
  /// In en, this message translates to:
  /// **'Paused'**
  String get interviewPausedLabel;

  /// No description provided for @interviewReviewLabel.
  ///
  /// In en, this message translates to:
  /// **'Draft ready'**
  String get interviewReviewLabel;

  /// No description provided for @interviewActiveLabel.
  ///
  /// In en, this message translates to:
  /// **'In progress'**
  String get interviewActiveLabel;

  /// No description provided for @uploadAction.
  ///
  /// In en, this message translates to:
  /// **'Upload or paste'**
  String get uploadAction;

  /// No description provided for @uploadTitle.
  ///
  /// In en, this message translates to:
  /// **'Upload to your coach'**
  String get uploadTitle;

  /// No description provided for @uploadIntro.
  ///
  /// In en, this message translates to:
  /// **'Paste notes, or choose a plan or a letter. Your coach sorts it into your sections for you to check. Nothing changes in a section until you accept it, and what you upload isn\'t kept.'**
  String get uploadIntro;

  /// No description provided for @uploadPasteLabel.
  ///
  /// In en, this message translates to:
  /// **'Paste text'**
  String get uploadPasteLabel;

  /// No description provided for @uploadSend.
  ///
  /// In en, this message translates to:
  /// **'Sort it into my sections'**
  String get uploadSend;

  /// No description provided for @uploadReading.
  ///
  /// In en, this message translates to:
  /// **'Reading it. This can take up to a minute.'**
  String get uploadReading;

  /// No description provided for @uploadNothing.
  ///
  /// In en, this message translates to:
  /// **'Your coach didn\'t find anything for your sections in that.'**
  String get uploadNothing;

  /// No description provided for @uploadUnmapped.
  ///
  /// In en, this message translates to:
  /// **'Left out: {what}'**
  String uploadUnmapped(String what);

  /// No description provided for @uploadReviewTitle.
  ///
  /// In en, this message translates to:
  /// **'What your coach found'**
  String get uploadReviewTitle;

  /// No description provided for @uploadAppend.
  ///
  /// In en, this message translates to:
  /// **'Add to the section'**
  String get uploadAppend;

  /// No description provided for @uploadReplace.
  ///
  /// In en, this message translates to:
  /// **'Replace the section\'s text'**
  String get uploadReplace;

  /// No description provided for @uploadAccept.
  ///
  /// In en, this message translates to:
  /// **'Accept'**
  String get uploadAccept;

  /// No description provided for @uploadDismiss.
  ///
  /// In en, this message translates to:
  /// **'Leave out'**
  String get uploadDismiss;

  /// No description provided for @uploadApplied.
  ///
  /// In en, this message translates to:
  /// **'Added'**
  String get uploadApplied;

  /// No description provided for @uploadDismissed.
  ///
  /// In en, this message translates to:
  /// **'Left out'**
  String get uploadDismissed;

  /// No description provided for @uploadCovers.
  ///
  /// In en, this message translates to:
  /// **'Covers: {items}'**
  String uploadCovers(String items);

  /// No description provided for @uploadFillGaps.
  ///
  /// In en, this message translates to:
  /// **'Interview me about the gaps'**
  String get uploadFillGaps;

  /// No description provided for @uploadPending.
  ///
  /// In en, this message translates to:
  /// **'Upload waiting for review'**
  String get uploadPending;

  /// No description provided for @targetsHeading.
  ///
  /// In en, this message translates to:
  /// **'Targets'**
  String get targetsHeading;

  /// No description provided for @targetsNone.
  ///
  /// In en, this message translates to:
  /// **'No targets yet. Ask your coach which ones this section implies, or add your own.'**
  String get targetsNone;

  /// No description provided for @targetsSuggest.
  ///
  /// In en, this message translates to:
  /// **'Suggest targets'**
  String get targetsSuggest;

  /// No description provided for @targetsSuggesting.
  ///
  /// In en, this message translates to:
  /// **'Looking for targets'**
  String get targetsSuggesting;

  /// No description provided for @targetsNoneFound.
  ///
  /// In en, this message translates to:
  /// **'Your coach found no new targets in this section.'**
  String get targetsNoneFound;

  /// No description provided for @targetsAdd.
  ///
  /// In en, this message translates to:
  /// **'Add a target'**
  String get targetsAdd;

  /// No description provided for @targetProposed.
  ///
  /// In en, this message translates to:
  /// **'Suggested'**
  String get targetProposed;

  /// No description provided for @targetConfirmed.
  ///
  /// In en, this message translates to:
  /// **'Confirmed'**
  String get targetConfirmed;

  /// No description provided for @targetRejected.
  ///
  /// In en, this message translates to:
  /// **'Rejected'**
  String get targetRejected;

  /// No description provided for @targetRetired.
  ///
  /// In en, this message translates to:
  /// **'Retired'**
  String get targetRetired;

  /// No description provided for @targetSourceChanged.
  ///
  /// In en, this message translates to:
  /// **'The section has changed since. Check this still fits.'**
  String get targetSourceChanged;

  /// No description provided for @targetConfirm.
  ///
  /// In en, this message translates to:
  /// **'Confirm'**
  String get targetConfirm;

  /// No description provided for @targetReject.
  ///
  /// In en, this message translates to:
  /// **'Reject'**
  String get targetReject;

  /// No description provided for @targetRetire.
  ///
  /// In en, this message translates to:
  /// **'Retire'**
  String get targetRetire;

  /// No description provided for @targetDelete.
  ///
  /// In en, this message translates to:
  /// **'Delete'**
  String get targetDelete;

  /// No description provided for @targetEdit.
  ///
  /// In en, this message translates to:
  /// **'Edit'**
  String get targetEdit;

  /// No description provided for @targetName.
  ///
  /// In en, this message translates to:
  /// **'What do you want to change?'**
  String get targetName;

  /// No description provided for @targetComparator.
  ///
  /// In en, this message translates to:
  /// **'Aim'**
  String get targetComparator;

  /// No description provided for @targetAtLeast.
  ///
  /// In en, this message translates to:
  /// **'At least'**
  String get targetAtLeast;

  /// No description provided for @targetAtMost.
  ///
  /// In en, this message translates to:
  /// **'At most'**
  String get targetAtMost;

  /// No description provided for @targetEqual.
  ///
  /// In en, this message translates to:
  /// **'Exactly'**
  String get targetEqual;

  /// No description provided for @targetBetween.
  ///
  /// In en, this message translates to:
  /// **'Between'**
  String get targetBetween;

  /// No description provided for @targetValue.
  ///
  /// In en, this message translates to:
  /// **'Target'**
  String get targetValue;

  /// No description provided for @targetValueHigh.
  ///
  /// In en, this message translates to:
  /// **'Up to'**
  String get targetValueHigh;

  /// No description provided for @targetUnit.
  ///
  /// In en, this message translates to:
  /// **'Unit'**
  String get targetUnit;

  /// No description provided for @targetCadence.
  ///
  /// In en, this message translates to:
  /// **'How often'**
  String get targetCadence;

  /// No description provided for @targetDaily.
  ///
  /// In en, this message translates to:
  /// **'Every day'**
  String get targetDaily;

  /// No description provided for @targetWeekly.
  ///
  /// In en, this message translates to:
  /// **'Every week'**
  String get targetWeekly;

  /// No description provided for @targetByDate.
  ///
  /// In en, this message translates to:
  /// **'By when'**
  String get targetByDate;

  /// No description provided for @targetOngoing.
  ///
  /// In en, this message translates to:
  /// **'Ongoing'**
  String get targetOngoing;

  /// No description provided for @targetDueDate.
  ///
  /// In en, this message translates to:
  /// **'By when'**
  String get targetDueDate;

  /// No description provided for @targetSave.
  ///
  /// In en, this message translates to:
  /// **'Save'**
  String get targetSave;

  /// No description provided for @targetHistory.
  ///
  /// In en, this message translates to:
  /// **'History'**
  String get targetHistory;

  /// No description provided for @refreshHeading.
  ///
  /// In en, this message translates to:
  /// **'Worth a look'**
  String get refreshHeading;

  /// No description provided for @uploadChooseFile.
  ///
  /// In en, this message translates to:
  /// **'Choose a file'**
  String get uploadChooseFile;

  /// No description provided for @uploadFileHint.
  ///
  /// In en, this message translates to:
  /// **'PDF, Word, Markdown or text, up to 10 MB'**
  String get uploadFileHint;

  /// No description provided for @uploadFileTooBig.
  ///
  /// In en, this message translates to:
  /// **'That file is over 10 MB. Try a smaller one, or paste the part that matters.'**
  String get uploadFileTooBig;

  /// No description provided for @uploadFileType.
  ///
  /// In en, this message translates to:
  /// **'Choose a PDF, Word, Markdown or text file.'**
  String get uploadFileType;

  /// No description provided for @uploadOr.
  ///
  /// In en, this message translates to:
  /// **'or'**
  String get uploadOr;

  /// No description provided for @logToday.
  ///
  /// In en, this message translates to:
  /// **'Today'**
  String get logToday;

  /// No description provided for @logYesterday.
  ///
  /// In en, this message translates to:
  /// **'Yesterday'**
  String get logYesterday;

  /// No description provided for @logComposerHint.
  ///
  /// In en, this message translates to:
  /// **'Tell me what you ate, drank or did'**
  String get logComposerHint;

  /// No description provided for @logSend.
  ///
  /// In en, this message translates to:
  /// **'Send'**
  String get logSend;

  /// No description provided for @logDayChipSemantics.
  ///
  /// In en, this message translates to:
  /// **'Logging to {day}. Change the day'**
  String logDayChipSemantics(String day);

  /// No description provided for @logPickDayHelp.
  ///
  /// In en, this message translates to:
  /// **'Log to which day?'**
  String get logPickDayHelp;

  /// No description provided for @logCoachLabel.
  ///
  /// In en, this message translates to:
  /// **'Coach'**
  String get logCoachLabel;

  /// No description provided for @logWelcome.
  ///
  /// In en, this message translates to:
  /// **'What did you have, or do? Tell me in your own words, like \"two flat whites and a banana\" or \"weight 101.4\". Tap the date to log another day.'**
  String get logWelcome;

  /// No description provided for @logThinking.
  ///
  /// In en, this message translates to:
  /// **'Working on it…'**
  String get logThinking;

  /// No description provided for @logHandoff.
  ///
  /// In en, this message translates to:
  /// **'Passing this on…'**
  String get logHandoff;

  /// No description provided for @logCoachError.
  ///
  /// In en, this message translates to:
  /// **'Sorry, something went wrong there and nothing was saved. Try again in a moment.'**
  String get logCoachError;

  /// No description provided for @logUndo.
  ///
  /// In en, this message translates to:
  /// **'Undo'**
  String get logUndo;

  /// No description provided for @logUndone.
  ///
  /// In en, this message translates to:
  /// **'Undone'**
  String get logUndone;

  /// No description provided for @logUndoneLabel.
  ///
  /// In en, this message translates to:
  /// **'Undone'**
  String get logUndoneLabel;

  /// No description provided for @logLoggedFavourite.
  ///
  /// In en, this message translates to:
  /// **'Logged {name}'**
  String logLoggedFavourite(String name);

  /// No description provided for @logEntrySaved.
  ///
  /// In en, this message translates to:
  /// **'Entry saved'**
  String get logEntrySaved;

  /// No description provided for @logEntryDeleted.
  ///
  /// In en, this message translates to:
  /// **'Entry deleted'**
  String get logEntryDeleted;

  /// No description provided for @logConflictTitle.
  ///
  /// In en, this message translates to:
  /// **'Keep later changes?'**
  String get logConflictTitle;

  /// No description provided for @logConflictBody.
  ///
  /// In en, this message translates to:
  /// **'Some of these entries were changed again afterwards:'**
  String get logConflictBody;

  /// No description provided for @logConflictKeep.
  ///
  /// In en, this message translates to:
  /// **'Keep them'**
  String get logConflictKeep;

  /// No description provided for @logConflictDiscard.
  ///
  /// In en, this message translates to:
  /// **'Undo them too'**
  String get logConflictDiscard;

  /// No description provided for @logKcal.
  ///
  /// In en, this message translates to:
  /// **'{kcal} kcal'**
  String logKcal(String kcal);

  /// No description provided for @logKcalBurned.
  ///
  /// In en, this message translates to:
  /// **'{kcal} kcal burned'**
  String logKcalBurned(String kcal);

  /// No description provided for @logSteps.
  ///
  /// In en, this message translates to:
  /// **'{steps} steps'**
  String logSteps(String steps);

  /// No description provided for @logMinutes.
  ///
  /// In en, this message translates to:
  /// **'{minutes} min'**
  String logMinutes(String minutes);

  /// No description provided for @logKcalUnit.
  ///
  /// In en, this message translates to:
  /// **'kcal'**
  String get logKcalUnit;

  /// No description provided for @logPrecise.
  ///
  /// In en, this message translates to:
  /// **'Precise'**
  String get logPrecise;

  /// No description provided for @logEstimated.
  ///
  /// In en, this message translates to:
  /// **'Estimated'**
  String get logEstimated;

  /// No description provided for @logReconstructed.
  ///
  /// In en, this message translates to:
  /// **'Filled in later'**
  String get logReconstructed;

  /// No description provided for @logEditEntry.
  ///
  /// In en, this message translates to:
  /// **'Edit entry'**
  String get logEditEntry;

  /// No description provided for @logDescription.
  ///
  /// In en, this message translates to:
  /// **'What it was'**
  String get logDescription;

  /// No description provided for @logEnergy.
  ///
  /// In en, this message translates to:
  /// **'Energy'**
  String get logEnergy;

  /// No description provided for @logActiveEnergy.
  ///
  /// In en, this message translates to:
  /// **'Active energy'**
  String get logActiveEnergy;

  /// No description provided for @logValue.
  ///
  /// In en, this message translates to:
  /// **'Value'**
  String get logValue;

  /// No description provided for @logDate.
  ///
  /// In en, this message translates to:
  /// **'Date'**
  String get logDate;

  /// No description provided for @logGymSessionNote.
  ///
  /// In en, this message translates to:
  /// **'A gym session from Train. Changing its date or time moves the session, and deleting it deletes the session until you restore it.'**
  String get logGymSessionNote;

  /// No description provided for @logTime.
  ///
  /// In en, this message translates to:
  /// **'Time'**
  String get logTime;

  /// No description provided for @logNoTime.
  ///
  /// In en, this message translates to:
  /// **'No time'**
  String get logNoTime;

  /// No description provided for @logClearTime.
  ///
  /// In en, this message translates to:
  /// **'Clear the time'**
  String get logClearTime;

  /// No description provided for @logAssumptions.
  ///
  /// In en, this message translates to:
  /// **'Assumed'**
  String get logAssumptions;

  /// No description provided for @logSave.
  ///
  /// In en, this message translates to:
  /// **'Save'**
  String get logSave;

  /// No description provided for @logDeleteEntry.
  ///
  /// In en, this message translates to:
  /// **'Delete entry'**
  String get logDeleteEntry;

  /// No description provided for @logNoReply.
  ///
  /// In en, this message translates to:
  /// **'This one didn\'t get a reply, so nothing from it was saved.'**
  String get logNoReply;

  /// No description provided for @logRemoveFailed.
  ///
  /// In en, this message translates to:
  /// **'Remove'**
  String get logRemoveFailed;

  /// No description provided for @logClearFailed.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{Clear the failed message} other{Clear {count} failed messages}}'**
  String logClearFailed(int count);

  /// Protein in a processed message's summary line.
  ///
  /// In en, this message translates to:
  /// **'P {grams} g'**
  String logMacroProtein(String grams);

  /// Carbohydrate in a processed message's summary line.
  ///
  /// In en, this message translates to:
  /// **'C {grams} g'**
  String logMacroCarbs(String grams);

  /// Fat in a processed message's summary line.
  ///
  /// In en, this message translates to:
  /// **'F {grams} g'**
  String logMacroFat(String grams);

  /// No description provided for @logProcessedShowHint.
  ///
  /// In en, this message translates to:
  /// **'Shows the details'**
  String get logProcessedShowHint;

  /// No description provided for @logProcessedHideHint.
  ///
  /// In en, this message translates to:
  /// **'Hides the details'**
  String get logProcessedHideHint;

  /// No description provided for @logEditAction.
  ///
  /// In en, this message translates to:
  /// **'Edit'**
  String get logEditAction;

  /// No description provided for @logDeleteAction.
  ///
  /// In en, this message translates to:
  /// **'Delete'**
  String get logDeleteAction;

  /// No description provided for @logPickEntryToEdit.
  ///
  /// In en, this message translates to:
  /// **'Which one?'**
  String get logPickEntryToEdit;

  /// No description provided for @logDeleteProcessedTitle.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{Delete this entry?} other{Delete these {count} entries?}}'**
  String logDeleteProcessedTitle(int count);

  /// No description provided for @logEntriesDeleted.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{Entry deleted} other{{count} entries deleted}}'**
  String logEntriesDeleted(int count);

  /// No description provided for @logDraftToReview.
  ///
  /// In en, this message translates to:
  /// **'{title}: to review'**
  String logDraftToReview(String title);

  /// No description provided for @logSkip.
  ///
  /// In en, this message translates to:
  /// **'Skip'**
  String get logSkip;

  /// No description provided for @logSkipped.
  ///
  /// In en, this message translates to:
  /// **'Skipped'**
  String get logSkipped;

  /// No description provided for @logYes.
  ///
  /// In en, this message translates to:
  /// **'Yes'**
  String get logYes;

  /// No description provided for @logNo.
  ///
  /// In en, this message translates to:
  /// **'No'**
  String get logNo;

  /// No description provided for @logDone.
  ///
  /// In en, this message translates to:
  /// **'Done'**
  String get logDone;

  /// No description provided for @logPickDate.
  ///
  /// In en, this message translates to:
  /// **'Pick a date'**
  String get logPickDate;

  /// No description provided for @logPickDates.
  ///
  /// In en, this message translates to:
  /// **'Pick the dates'**
  String get logPickDates;

  /// No description provided for @logNumberHint.
  ///
  /// In en, this message translates to:
  /// **'Number'**
  String get logNumberHint;

  /// No description provided for @logNumberNeeded.
  ///
  /// In en, this message translates to:
  /// **'Enter a number'**
  String get logNumberNeeded;

  /// No description provided for @logAtLeast.
  ///
  /// In en, this message translates to:
  /// **'At least {min}'**
  String logAtLeast(String min);

  /// No description provided for @logAtMost.
  ///
  /// In en, this message translates to:
  /// **'At most {max}'**
  String logAtMost(String max);

  /// No description provided for @logRangeBackwards.
  ///
  /// In en, this message translates to:
  /// **'The first number can\'t be more than the second'**
  String get logRangeBackwards;

  /// No description provided for @logFrom.
  ///
  /// In en, this message translates to:
  /// **'From'**
  String get logFrom;

  /// No description provided for @logTo.
  ///
  /// In en, this message translates to:
  /// **'To'**
  String get logTo;

  /// No description provided for @logSendAnswer.
  ///
  /// In en, this message translates to:
  /// **'Send'**
  String get logSendAnswer;

  /// No description provided for @logAnswerHint.
  ///
  /// In en, this message translates to:
  /// **'Your answer'**
  String get logAnswerHint;

  /// No description provided for @logConfirm.
  ///
  /// In en, this message translates to:
  /// **'Confirm'**
  String get logConfirm;

  /// No description provided for @logConfirmed.
  ///
  /// In en, this message translates to:
  /// **'Confirmed'**
  String get logConfirmed;

  /// No description provided for @logCancelled.
  ///
  /// In en, this message translates to:
  /// **'Cancelled'**
  String get logCancelled;

  /// No description provided for @logPreviewAddTo.
  ///
  /// In en, this message translates to:
  /// **'Add to {section}:'**
  String logPreviewAddTo(String section);

  /// No description provided for @logPreviewMore.
  ///
  /// In en, this message translates to:
  /// **'and {count} more'**
  String logPreviewMore(int count);

  /// No description provided for @logActionAdded.
  ///
  /// In en, this message translates to:
  /// **'Add'**
  String get logActionAdded;

  /// No description provided for @logActionChanged.
  ///
  /// In en, this message translates to:
  /// **'Change'**
  String get logActionChanged;

  /// No description provided for @logActionRemoved.
  ///
  /// In en, this message translates to:
  /// **'Remove'**
  String get logActionRemoved;

  /// No description provided for @logActionRestored.
  ///
  /// In en, this message translates to:
  /// **'Restore'**
  String get logActionRestored;

  /// No description provided for @logVoiceStart.
  ///
  /// In en, this message translates to:
  /// **'Talk'**
  String get logVoiceStart;

  /// No description provided for @logVoiceStop.
  ///
  /// In en, this message translates to:
  /// **'Stop listening'**
  String get logVoiceStop;

  /// No description provided for @logListening.
  ///
  /// In en, this message translates to:
  /// **'Listening'**
  String get logListening;

  /// No description provided for @logListeningHint.
  ///
  /// In en, this message translates to:
  /// **'Go ahead, I\'m listening'**
  String get logListeningHint;

  /// No description provided for @logVoiceUnavailable.
  ///
  /// In en, this message translates to:
  /// **'Relentless needs the microphone to hear you. Allow it in your phone\'s settings, or type instead.'**
  String get logVoiceUnavailable;

  /// No description provided for @logVoiceFailed.
  ///
  /// In en, this message translates to:
  /// **'I didn\'t catch that. Try again, or type instead.'**
  String get logVoiceFailed;

  /// No description provided for @logSeeDay.
  ///
  /// In en, this message translates to:
  /// **'Look at {day}'**
  String logSeeDay(String day);

  /// No description provided for @logSeeDayBody.
  ///
  /// In en, this message translates to:
  /// **'Everything logged, with the day\'s totals'**
  String get logSeeDayBody;

  /// No description provided for @logDayHistory.
  ///
  /// In en, this message translates to:
  /// **'History and undo for {day}'**
  String logDayHistory(String day);

  /// No description provided for @logDayHistoryBody.
  ///
  /// In en, this message translates to:
  /// **'Every change made to the day, each one undoable'**
  String get logDayHistoryBody;

  /// No description provided for @logAnotherDay.
  ///
  /// In en, this message translates to:
  /// **'Log to a different day'**
  String get logAnotherDay;

  /// No description provided for @logAnotherDayBody.
  ///
  /// In en, this message translates to:
  /// **'Choose the day what you send next is saved to'**
  String get logAnotherDayBody;

  /// Opens a day's history, where each change can be undone (FR-HIST-02). On Today and the Log tab.
  ///
  /// In en, this message translates to:
  /// **'History and undo'**
  String get historyAndUndo;

  /// No description provided for @dayTitle.
  ///
  /// In en, this message translates to:
  /// **'Day'**
  String get dayTitle;

  /// No description provided for @dayPick.
  ///
  /// In en, this message translates to:
  /// **'Pick a day'**
  String get dayPick;

  /// No description provided for @dayHistory.
  ///
  /// In en, this message translates to:
  /// **'History'**
  String get dayHistory;

  /// No description provided for @dayClose.
  ///
  /// In en, this message translates to:
  /// **'Close the day'**
  String get dayClose;

  /// No description provided for @dayReopen.
  ///
  /// In en, this message translates to:
  /// **'Reopen the day'**
  String get dayReopen;

  /// No description provided for @dayClosedToast.
  ///
  /// In en, this message translates to:
  /// **'Day closed'**
  String get dayClosedToast;

  /// No description provided for @dayReopenedToast.
  ///
  /// In en, this message translates to:
  /// **'Day reopened'**
  String get dayReopenedToast;

  /// No description provided for @dayPrevious.
  ///
  /// In en, this message translates to:
  /// **'Day before'**
  String get dayPrevious;

  /// No description provided for @dayNext.
  ///
  /// In en, this message translates to:
  /// **'Day after'**
  String get dayNext;

  /// No description provided for @dayLogHere.
  ///
  /// In en, this message translates to:
  /// **'Log to {day}'**
  String dayLogHere(String day);

  /// No description provided for @dayTimeline.
  ///
  /// In en, this message translates to:
  /// **'Timeline'**
  String get dayTimeline;

  /// No description provided for @entryClassIn.
  ///
  /// In en, this message translates to:
  /// **'Calories in'**
  String get entryClassIn;

  /// No description provided for @entryClassOut.
  ///
  /// In en, this message translates to:
  /// **'Calories out'**
  String get entryClassOut;

  /// No description provided for @entryClassEstimated.
  ///
  /// In en, this message translates to:
  /// **'Estimated'**
  String get entryClassEstimated;

  /// No description provided for @entryClassOther.
  ///
  /// In en, this message translates to:
  /// **'Other'**
  String get entryClassOther;

  /// No description provided for @entryKindMeal.
  ///
  /// In en, this message translates to:
  /// **'food'**
  String get entryKindMeal;

  /// No description provided for @entryKindSnack.
  ///
  /// In en, this message translates to:
  /// **'snack'**
  String get entryKindSnack;

  /// No description provided for @entryKindDrink.
  ///
  /// In en, this message translates to:
  /// **'drink'**
  String get entryKindDrink;

  /// No description provided for @entryKindAlcohol.
  ///
  /// In en, this message translates to:
  /// **'alcohol'**
  String get entryKindAlcohol;

  /// No description provided for @entryKindWorkout.
  ///
  /// In en, this message translates to:
  /// **'workout'**
  String get entryKindWorkout;

  /// No description provided for @entryKindCardio.
  ///
  /// In en, this message translates to:
  /// **'cardio'**
  String get entryKindCardio;

  /// No description provided for @entryKindSteps.
  ///
  /// In en, this message translates to:
  /// **'steps'**
  String get entryKindSteps;

  /// No description provided for @entryKindActivity.
  ///
  /// In en, this message translates to:
  /// **'activity'**
  String get entryKindActivity;

  /// No description provided for @entryKindWeight.
  ///
  /// In en, this message translates to:
  /// **'weight'**
  String get entryKindWeight;

  /// No description provided for @entryKindWaist.
  ///
  /// In en, this message translates to:
  /// **'waist'**
  String get entryKindWaist;

  /// No description provided for @entryKindMeasurement.
  ///
  /// In en, this message translates to:
  /// **'measurement'**
  String get entryKindMeasurement;

  /// No description provided for @entryKindNote.
  ///
  /// In en, this message translates to:
  /// **'note'**
  String get entryKindNote;

  /// No description provided for @entryKindSemantics.
  ///
  /// In en, this message translates to:
  /// **'{entryClass}, {kind}'**
  String entryKindSemantics(String entryClass, String kind);

  /// No description provided for @entryKindsMore.
  ///
  /// In en, this message translates to:
  /// **'+{count}'**
  String entryKindsMore(int count);

  /// No description provided for @dayFilterAll.
  ///
  /// In en, this message translates to:
  /// **'All'**
  String get dayFilterAll;

  /// No description provided for @dayFilterIn.
  ///
  /// In en, this message translates to:
  /// **'In'**
  String get dayFilterIn;

  /// No description provided for @dayFilterOut.
  ///
  /// In en, this message translates to:
  /// **'Out'**
  String get dayFilterOut;

  /// No description provided for @dayFilterEstimated.
  ///
  /// In en, this message translates to:
  /// **'Estimated'**
  String get dayFilterEstimated;

  /// No description provided for @dayFilterOther.
  ///
  /// In en, this message translates to:
  /// **'Other'**
  String get dayFilterOther;

  /// No description provided for @dayFilterCount.
  ///
  /// In en, this message translates to:
  /// **'{label} {count}'**
  String dayFilterCount(String label, int count);

  /// No description provided for @dayByTime.
  ///
  /// In en, this message translates to:
  /// **'Show by time'**
  String get dayByTime;

  /// No description provided for @dayByClass.
  ///
  /// In en, this message translates to:
  /// **'Group by class'**
  String get dayByClass;

  /// No description provided for @dayGroupIn.
  ///
  /// In en, this message translates to:
  /// **'{kcal} kcal in'**
  String dayGroupIn(String kcal);

  /// No description provided for @dayGroupOut.
  ///
  /// In en, this message translates to:
  /// **'{kcal} kcal out'**
  String dayGroupOut(String kcal);

  /// No description provided for @dayGroupEstimated.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 estimated} other{{count} estimated}}'**
  String dayGroupEstimated(int count);

  /// No description provided for @dayGroupEntries.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 entry} other{{count} entries}}'**
  String dayGroupEntries(int count);

  /// No description provided for @dayNothingLogged.
  ///
  /// In en, this message translates to:
  /// **'Nothing logged on this day yet.'**
  String get dayNothingLogged;

  /// No description provided for @dayDeleted.
  ///
  /// In en, this message translates to:
  /// **'Deleted'**
  String get dayDeleted;

  /// No description provided for @dayRestore.
  ///
  /// In en, this message translates to:
  /// **'Restore'**
  String get dayRestore;

  /// No description provided for @dayRestored.
  ///
  /// In en, this message translates to:
  /// **'Restored {name}'**
  String dayRestored(String name);

  /// No description provided for @dayEaten.
  ///
  /// In en, this message translates to:
  /// **'eaten'**
  String get dayEaten;

  /// No description provided for @dayProtein.
  ///
  /// In en, this message translates to:
  /// **'Protein'**
  String get dayProtein;

  /// No description provided for @dayCarbs.
  ///
  /// In en, this message translates to:
  /// **'Carbs'**
  String get dayCarbs;

  /// No description provided for @dayFat.
  ///
  /// In en, this message translates to:
  /// **'Fat'**
  String get dayFat;

  /// No description provided for @dayActive.
  ///
  /// In en, this message translates to:
  /// **'Active'**
  String get dayActive;

  /// No description provided for @daySteps.
  ///
  /// In en, this message translates to:
  /// **'Steps'**
  String get daySteps;

  /// No description provided for @dayGrams.
  ///
  /// In en, this message translates to:
  /// **'{grams} g'**
  String dayGrams(String grams);

  /// No description provided for @dayStatusOpen.
  ///
  /// In en, this message translates to:
  /// **'Open'**
  String get dayStatusOpen;

  /// No description provided for @dayStatusClosed.
  ///
  /// In en, this message translates to:
  /// **'Closed'**
  String get dayStatusClosed;

  /// No description provided for @dayStatusAutoClosed.
  ///
  /// In en, this message translates to:
  /// **'Closed after the cut-off'**
  String get dayStatusAutoClosed;

  /// No description provided for @dayStatusReconstructed.
  ///
  /// In en, this message translates to:
  /// **'Filled in later'**
  String get dayStatusReconstructed;

  /// No description provided for @dayStatusUnlogged.
  ///
  /// In en, this message translates to:
  /// **'Nothing logged'**
  String get dayStatusUnlogged;

  /// No description provided for @historyTitle.
  ///
  /// In en, this message translates to:
  /// **'History, {day}'**
  String historyTitle(String day);

  /// No description provided for @historyEmpty.
  ///
  /// In en, this message translates to:
  /// **'No changes to this day yet.'**
  String get historyEmpty;

  /// No description provided for @historyRevert.
  ///
  /// In en, this message translates to:
  /// **'Put this day back as it was at…'**
  String get historyRevert;

  /// No description provided for @historyRevertPickTime.
  ///
  /// In en, this message translates to:
  /// **'Back to how it was at'**
  String get historyRevertPickTime;

  /// No description provided for @historyRevertNothing.
  ///
  /// In en, this message translates to:
  /// **'Nothing to change: the day was already like this then.'**
  String get historyRevertNothing;

  /// No description provided for @historyRevertTitle.
  ///
  /// In en, this message translates to:
  /// **'Put the day back as it was at {time}?'**
  String historyRevertTitle(String time);

  /// No description provided for @historyRevertApply.
  ///
  /// In en, this message translates to:
  /// **'Put it back'**
  String get historyRevertApply;

  /// No description provided for @historyReverted.
  ///
  /// In en, this message translates to:
  /// **'Day put back'**
  String get historyReverted;

  /// No description provided for @historyFromChat.
  ///
  /// In en, this message translates to:
  /// **'From chat'**
  String get historyFromChat;

  /// No description provided for @historyFromForm.
  ///
  /// In en, this message translates to:
  /// **'By hand'**
  String get historyFromForm;

  /// No description provided for @historyFromPhoto.
  ///
  /// In en, this message translates to:
  /// **'From a photo'**
  String get historyFromPhoto;

  /// No description provided for @historyFromImport.
  ///
  /// In en, this message translates to:
  /// **'From an import'**
  String get historyFromImport;

  /// No description provided for @historyFromBackfill.
  ///
  /// In en, this message translates to:
  /// **'From a back-fill'**
  String get historyFromBackfill;

  /// No description provided for @historyFromEstimate.
  ///
  /// In en, this message translates to:
  /// **'Backfilled estimate'**
  String get historyFromEstimate;

  /// No description provided for @historyFromSync.
  ///
  /// In en, this message translates to:
  /// **'From your watch'**
  String get historyFromSync;

  /// No description provided for @historyFromCoach.
  ///
  /// In en, this message translates to:
  /// **'From the coach'**
  String get historyFromCoach;

  /// No description provided for @historyFromWorkout.
  ///
  /// In en, this message translates to:
  /// **'From a workout'**
  String get historyFromWorkout;

  /// No description provided for @historyFromUndo.
  ///
  /// In en, this message translates to:
  /// **'An undo'**
  String get historyFromUndo;

  /// No description provided for @historyFromRevert.
  ///
  /// In en, this message translates to:
  /// **'A put-back'**
  String get historyFromRevert;

  /// No description provided for @logMore.
  ///
  /// In en, this message translates to:
  /// **'More'**
  String get logMore;

  /// No description provided for @draftsTitle.
  ///
  /// In en, this message translates to:
  /// **'Drafts to review'**
  String get draftsTitle;

  /// No description provided for @draftsEmpty.
  ///
  /// In en, this message translates to:
  /// **'Nothing waiting. When you fill in past days or import a file, the entries wait here for you to check before they\'re saved.'**
  String get draftsEmpty;

  /// No description provided for @draftsDays.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 day} other{{count} days}}'**
  String draftsDays(int count);

  /// No description provided for @draftsItems.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 item} other{{count} items}}'**
  String draftsItems(int count);

  /// No description provided for @draftTitle.
  ///
  /// In en, this message translates to:
  /// **'Draft'**
  String get draftTitle;

  /// No description provided for @draftIntro.
  ///
  /// In en, this message translates to:
  /// **'Check each day before it\'s saved. Leave out anything that\'s wrong, or tap an item to fix it.'**
  String get draftIntro;

  /// No description provided for @draftProposal.
  ///
  /// In en, this message translates to:
  /// **'Proposed'**
  String get draftProposal;

  /// No description provided for @draftAccept.
  ///
  /// In en, this message translates to:
  /// **'Accept'**
  String get draftAccept;

  /// No description provided for @draftReject.
  ///
  /// In en, this message translates to:
  /// **'Reject'**
  String get draftReject;

  /// No description provided for @draftAccepted.
  ///
  /// In en, this message translates to:
  /// **'Accepted'**
  String get draftAccepted;

  /// No description provided for @draftRejected.
  ///
  /// In en, this message translates to:
  /// **'Rejected'**
  String get draftRejected;

  /// No description provided for @draftSaveDay.
  ///
  /// In en, this message translates to:
  /// **'Save day'**
  String get draftSaveDay;

  /// No description provided for @draftSaveAll.
  ///
  /// In en, this message translates to:
  /// **'Save all days'**
  String get draftSaveAll;

  /// No description provided for @draftDaySavedLabel.
  ///
  /// In en, this message translates to:
  /// **'Saved'**
  String get draftDaySavedLabel;

  /// No description provided for @draftDaySaved.
  ///
  /// In en, this message translates to:
  /// **'Saved {day}'**
  String draftDaySaved(String day);

  /// No description provided for @draftSaved.
  ///
  /// In en, this message translates to:
  /// **'Saved the draft'**
  String get draftSaved;

  /// No description provided for @draftLeaveOut.
  ///
  /// In en, this message translates to:
  /// **'Leave out'**
  String get draftLeaveOut;

  /// No description provided for @draftBringBack.
  ///
  /// In en, this message translates to:
  /// **'Bring back'**
  String get draftBringBack;

  /// No description provided for @draftLeftOut.
  ///
  /// In en, this message translates to:
  /// **'Left out'**
  String get draftLeftOut;

  /// No description provided for @draftEditItem.
  ///
  /// In en, this message translates to:
  /// **'Edit item'**
  String get draftEditItem;

  /// No description provided for @draftDiscard.
  ///
  /// In en, this message translates to:
  /// **'Discard draft'**
  String get draftDiscard;

  /// No description provided for @draftDiscardTitle.
  ///
  /// In en, this message translates to:
  /// **'Discard this draft?'**
  String get draftDiscardTitle;

  /// No description provided for @draftDiscardBody.
  ///
  /// In en, this message translates to:
  /// **'Days already saved stay saved. The rest is thrown away.'**
  String get draftDiscardBody;

  /// No description provided for @libraryTitle.
  ///
  /// In en, this message translates to:
  /// **'Your library'**
  String get libraryTitle;

  /// No description provided for @libraryFoods.
  ///
  /// In en, this message translates to:
  /// **'Foods'**
  String get libraryFoods;

  /// No description provided for @libraryMeals.
  ///
  /// In en, this message translates to:
  /// **'Meals'**
  String get libraryMeals;

  /// No description provided for @libraryActivities.
  ///
  /// In en, this message translates to:
  /// **'Activities'**
  String get libraryActivities;

  /// No description provided for @librarySuggestions.
  ///
  /// In en, this message translates to:
  /// **'Suggestions'**
  String get librarySuggestions;

  /// No description provided for @libraryAddFood.
  ///
  /// In en, this message translates to:
  /// **'Add a food'**
  String get libraryAddFood;

  /// No description provided for @libraryEditFood.
  ///
  /// In en, this message translates to:
  /// **'Edit food'**
  String get libraryEditFood;

  /// No description provided for @libraryAddMeal.
  ///
  /// In en, this message translates to:
  /// **'Add a meal'**
  String get libraryAddMeal;

  /// No description provided for @libraryEditMeal.
  ///
  /// In en, this message translates to:
  /// **'Edit meal'**
  String get libraryEditMeal;

  /// No description provided for @libraryAddActivity.
  ///
  /// In en, this message translates to:
  /// **'Add an activity'**
  String get libraryAddActivity;

  /// No description provided for @libraryEditActivity.
  ///
  /// In en, this message translates to:
  /// **'Edit activity'**
  String get libraryEditActivity;

  /// No description provided for @libraryNoFoods.
  ///
  /// In en, this message translates to:
  /// **'No foods yet. Foods you save log with one tap, and scale to any amount without asking the coach.'**
  String get libraryNoFoods;

  /// No description provided for @libraryNoMeals.
  ///
  /// In en, this message translates to:
  /// **'No meals yet. Save foods you eat together, like your usual breakfast, to log them in one tap.'**
  String get libraryNoMeals;

  /// No description provided for @libraryNoActivities.
  ///
  /// In en, this message translates to:
  /// **'No activities yet. Save the things you do often, like a gym session or 18 holes, with their usual burn.'**
  String get libraryNoActivities;

  /// No description provided for @libraryNoSuggestions.
  ///
  /// In en, this message translates to:
  /// **'Nothing to suggest yet. Things you log often show up here, ready to save.'**
  String get libraryNoSuggestions;

  /// No description provided for @librarySuggestionsIntro.
  ///
  /// In en, this message translates to:
  /// **'You log these often. Save them to log with one tap next time.'**
  String get librarySuggestionsIntro;

  /// No description provided for @libraryTimes.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{Logged once} other{Logged {count} times}}'**
  String libraryTimes(int count);

  /// No description provided for @libraryTimesTogether.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{Eaten together once} other{Eaten together {count} times}}'**
  String libraryTimesTogether(int count);

  /// No description provided for @librarySave.
  ///
  /// In en, this message translates to:
  /// **'Save'**
  String get librarySave;

  /// No description provided for @librarySaveMeal.
  ///
  /// In en, this message translates to:
  /// **'Save as a meal'**
  String get librarySaveMeal;

  /// No description provided for @libraryPer.
  ///
  /// In en, this message translates to:
  /// **'{amount} per {basis}'**
  String libraryPer(String amount, String basis);

  /// No description provided for @libraryPer100g.
  ///
  /// In en, this message translates to:
  /// **'100 g'**
  String get libraryPer100g;

  /// No description provided for @libraryPer100ml.
  ///
  /// In en, this message translates to:
  /// **'100 ml'**
  String get libraryPer100ml;

  /// No description provided for @libraryPerPiece.
  ///
  /// In en, this message translates to:
  /// **'piece'**
  String get libraryPerPiece;

  /// No description provided for @libraryPerServing.
  ///
  /// In en, this message translates to:
  /// **'serving'**
  String get libraryPerServing;

  /// No description provided for @libraryPerSession.
  ///
  /// In en, this message translates to:
  /// **'session'**
  String get libraryPerSession;

  /// No description provided for @libraryPerHour.
  ///
  /// In en, this message translates to:
  /// **'hour'**
  String get libraryPerHour;

  /// No description provided for @libraryMealItems.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 item} other{{count} items}}'**
  String libraryMealItems(int count);

  /// No description provided for @libraryLearned.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{learned from 1 time} other{learned from {count} times}}'**
  String libraryLearned(int count);

  /// No description provided for @libraryName.
  ///
  /// In en, this message translates to:
  /// **'Name'**
  String get libraryName;

  /// No description provided for @libraryNumbersPer.
  ///
  /// In en, this message translates to:
  /// **'Numbers are per'**
  String get libraryNumbersPer;

  /// No description provided for @libraryServingNote.
  ///
  /// In en, this message translates to:
  /// **'What one serving is (optional)'**
  String get libraryServingNote;

  /// No description provided for @libraryServingHint.
  ///
  /// In en, this message translates to:
  /// **'Like \"1 cup, 250 ml\"'**
  String get libraryServingHint;

  /// No description provided for @libraryNameAndKcal.
  ///
  /// In en, this message translates to:
  /// **'Give it a name and its kcal.'**
  String get libraryNameAndKcal;

  /// No description provided for @libraryInTheMeal.
  ///
  /// In en, this message translates to:
  /// **'In the meal'**
  String get libraryInTheMeal;

  /// No description provided for @libraryMealItem.
  ///
  /// In en, this message translates to:
  /// **'Item {number}'**
  String libraryMealItem(int number);

  /// No description provided for @libraryAddItem.
  ///
  /// In en, this message translates to:
  /// **'Add an item'**
  String get libraryAddItem;

  /// No description provided for @libraryRemoveItem.
  ///
  /// In en, this message translates to:
  /// **'Remove item'**
  String get libraryRemoveItem;

  /// No description provided for @libraryMealNeeds.
  ///
  /// In en, this message translates to:
  /// **'Give the meal a name and at least one item.'**
  String get libraryMealNeeds;

  /// No description provided for @libraryActivityType.
  ///
  /// In en, this message translates to:
  /// **'Type'**
  String get libraryActivityType;

  /// No description provided for @libraryActivityTypeHint.
  ///
  /// In en, this message translates to:
  /// **'Like walk, gym, golf or gardening'**
  String get libraryActivityTypeHint;

  /// No description provided for @libraryTypicalBurn.
  ///
  /// In en, this message translates to:
  /// **'Typical active energy'**
  String get libraryTypicalBurn;

  /// No description provided for @libraryTypicalMinutes.
  ///
  /// In en, this message translates to:
  /// **'Typical length (optional)'**
  String get libraryTypicalMinutes;

  /// No description provided for @libraryMinutesUnit.
  ///
  /// In en, this message translates to:
  /// **'min'**
  String get libraryMinutesUnit;

  /// No description provided for @libraryArchive.
  ///
  /// In en, this message translates to:
  /// **'Archive'**
  String get libraryArchive;

  /// No description provided for @libraryArchiveTitle.
  ///
  /// In en, this message translates to:
  /// **'Archive {name}?'**
  String libraryArchiveTitle(String name);

  /// No description provided for @libraryArchiveBody.
  ///
  /// In en, this message translates to:
  /// **'It leaves your library and your chips. What you\'ve already logged stays as it is.'**
  String get libraryArchiveBody;

  /// No description provided for @measurementTitle.
  ///
  /// In en, this message translates to:
  /// **'Measurement types'**
  String get measurementTitle;

  /// No description provided for @measurementIntro.
  ///
  /// In en, this message translates to:
  /// **'Each measurement has a definition, so a number always means the same thing: what and where, how, when, and with what. The coach uses it to tell which one you mean.'**
  String get measurementIntro;

  /// No description provided for @measurementVersion.
  ///
  /// In en, this message translates to:
  /// **'Version {version}'**
  String measurementVersion(int version);

  /// No description provided for @measurementNotConfirmed.
  ///
  /// In en, this message translates to:
  /// **'Suggested. Check it matches how you measure, then confirm it or edit it.'**
  String get measurementNotConfirmed;

  /// No description provided for @measurementConfirm.
  ///
  /// In en, this message translates to:
  /// **'Confirm'**
  String get measurementConfirm;

  /// No description provided for @measurementEdit.
  ///
  /// In en, this message translates to:
  /// **'Edit'**
  String get measurementEdit;

  /// No description provided for @measurementHistory.
  ///
  /// In en, this message translates to:
  /// **'History'**
  String get measurementHistory;

  /// No description provided for @measurementConfirmedToast.
  ///
  /// In en, this message translates to:
  /// **'{name} confirmed'**
  String measurementConfirmedToast(String name);

  /// No description provided for @measurementSavedVersion.
  ///
  /// In en, this message translates to:
  /// **'Saved as version {version}'**
  String measurementSavedVersion(int version);

  /// No description provided for @measurementWhat.
  ///
  /// In en, this message translates to:
  /// **'What and where'**
  String get measurementWhat;

  /// No description provided for @measurementHow.
  ///
  /// In en, this message translates to:
  /// **'How'**
  String get measurementHow;

  /// No description provided for @measurementWhen.
  ///
  /// In en, this message translates to:
  /// **'When'**
  String get measurementWhen;

  /// No description provided for @measurementEquipment.
  ///
  /// In en, this message translates to:
  /// **'Equipment'**
  String get measurementEquipment;

  /// No description provided for @measurementWhatHint.
  ///
  /// In en, this message translates to:
  /// **'Like \"around the belly, just below the navel\"'**
  String get measurementWhatHint;

  /// No description provided for @measurementHowHint.
  ///
  /// In en, this message translates to:
  /// **'Like \"tape snug, after a relaxed breath out\"'**
  String get measurementHowHint;

  /// No description provided for @measurementWhenHint.
  ///
  /// In en, this message translates to:
  /// **'Like \"morning, before food or drink\"'**
  String get measurementWhenHint;

  /// No description provided for @measurementEquipmentHint.
  ///
  /// In en, this message translates to:
  /// **'Like \"the same tape each time\"'**
  String get measurementEquipmentHint;

  /// No description provided for @measurementEditTitle.
  ///
  /// In en, this message translates to:
  /// **'{name}: definition'**
  String measurementEditTitle(String name);

  /// No description provided for @measurementEditBody.
  ///
  /// In en, this message translates to:
  /// **'A changed definition starts a new version. Values you\'ve logged keep the version they were taken under, and charts mark the change.'**
  String get measurementEditBody;

  /// No description provided for @measurementEquivalent.
  ///
  /// In en, this message translates to:
  /// **'Compare with earlier values'**
  String get measurementEquivalent;

  /// No description provided for @measurementEquivalentBody.
  ///
  /// In en, this message translates to:
  /// **'Turn on if only the wording changed, so values before and after can be compared.'**
  String get measurementEquivalentBody;

  /// No description provided for @measurementEquivalentShort.
  ///
  /// In en, this message translates to:
  /// **'compares with the one before'**
  String get measurementEquivalentShort;

  /// No description provided for @measurementHistoryTitle.
  ///
  /// In en, this message translates to:
  /// **'{name}: versions'**
  String measurementHistoryTitle(String name);

  /// No description provided for @quickLogOpen.
  ///
  /// In en, this message translates to:
  /// **'Tell the coach'**
  String get quickLogOpen;

  /// No description provided for @quickLogTitle.
  ///
  /// In en, this message translates to:
  /// **'Tell the coach'**
  String get quickLogTitle;

  /// No description provided for @quickLogOpenInLog.
  ///
  /// In en, this message translates to:
  /// **'Open in Log'**
  String get quickLogOpenInLog;

  /// No description provided for @logTakePhoto.
  ///
  /// In en, this message translates to:
  /// **'Take a photo'**
  String get logTakePhoto;

  /// No description provided for @logPickPhotos.
  ///
  /// In en, this message translates to:
  /// **'Pick photos'**
  String get logPickPhotos;

  /// No description provided for @logPhotoFailed.
  ///
  /// In en, this message translates to:
  /// **'That photo couldn\'t be read. Try another.'**
  String get logPhotoFailed;

  /// No description provided for @logPhotoNumber.
  ///
  /// In en, this message translates to:
  /// **'Photo {number}'**
  String logPhotoNumber(int number);

  /// No description provided for @logRemovePhoto.
  ///
  /// In en, this message translates to:
  /// **'Remove photo'**
  String get logRemovePhoto;

  /// No description provided for @logPhotosSemantics.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 photo} other{{count} photos}}'**
  String logPhotosSemantics(int count);

  /// No description provided for @logReviewDraft.
  ///
  /// In en, this message translates to:
  /// **'Review'**
  String get logReviewDraft;

  /// No description provided for @logViewDraft.
  ///
  /// In en, this message translates to:
  /// **'View'**
  String get logViewDraft;

  /// No description provided for @logDraftSaved.
  ///
  /// In en, this message translates to:
  /// **'{title}: saved'**
  String logDraftSaved(String title);

  /// No description provided for @logDraftDiscarded.
  ///
  /// In en, this message translates to:
  /// **'{title}: not saved'**
  String logDraftDiscarded(String title);

  /// No description provided for @logBackfilling.
  ///
  /// In en, this message translates to:
  /// **'Filling in past days…'**
  String get logBackfilling;

  /// No description provided for @logBackfillBanner.
  ///
  /// In en, this message translates to:
  /// **'Filling in past days'**
  String get logBackfillBanner;

  /// No description provided for @logPhotoBanner.
  ///
  /// In en, this message translates to:
  /// **'Logging from a photo'**
  String get logPhotoBanner;

  /// No description provided for @logSideStop.
  ///
  /// In en, this message translates to:
  /// **'Stop'**
  String get logSideStop;

  /// No description provided for @draftReviewTitle.
  ///
  /// In en, this message translates to:
  /// **'Check before saving'**
  String get draftReviewTitle;

  /// No description provided for @gapsOneDay.
  ///
  /// In en, this message translates to:
  /// **'Nothing logged on {day}. Tell me roughly what happened?'**
  String gapsOneDay(String day);

  /// No description provided for @gapsDays.
  ///
  /// In en, this message translates to:
  /// **'Nothing logged from {from} to {to}. Tell me roughly what happened?'**
  String gapsDays(String from, String to);

  /// No description provided for @gapsDismiss.
  ///
  /// In en, this message translates to:
  /// **'Not now'**
  String get gapsDismiss;

  /// No description provided for @backfillCardDays.
  ///
  /// In en, this message translates to:
  /// **'No food logged from {from} to {to}.'**
  String backfillCardDays(String from, String to);

  /// No description provided for @backfillCardOneDay.
  ///
  /// In en, this message translates to:
  /// **'No food logged on {day}.'**
  String backfillCardOneDay(String day);

  /// No description provided for @backfillDeficit.
  ///
  /// In en, this message translates to:
  /// **'Your weight says a deficit of about {kcal} kcal a day.'**
  String backfillDeficit(String kcal);

  /// No description provided for @backfillSurplus.
  ///
  /// In en, this message translates to:
  /// **'Your weight says a surplus of about {kcal} kcal a day.'**
  String backfillSurplus(String kcal);

  /// No description provided for @backfillEven.
  ///
  /// In en, this message translates to:
  /// **'Your weight says you ate about what you burned.'**
  String get backfillEven;

  /// No description provided for @backfillReview.
  ///
  /// In en, this message translates to:
  /// **'Review estimate'**
  String get backfillReview;

  /// No description provided for @backfillTellMe.
  ///
  /// In en, this message translates to:
  /// **'Tell me instead'**
  String get backfillTellMe;

  /// No description provided for @backfillTitle.
  ///
  /// In en, this message translates to:
  /// **'Backfilled estimate'**
  String get backfillTitle;

  /// No description provided for @backfillRange.
  ///
  /// In en, this message translates to:
  /// **'{from} to {to}'**
  String backfillRange(String from, String to);

  /// No description provided for @backfillBalanceLabel.
  ///
  /// In en, this message translates to:
  /// **'Daily balance'**
  String get backfillBalanceLabel;

  /// No description provided for @backfillPerDay.
  ///
  /// In en, this message translates to:
  /// **'kcal/day'**
  String get backfillPerDay;

  /// No description provided for @backfillCapped.
  ///
  /// In en, this message translates to:
  /// **'Capped'**
  String get backfillCapped;

  /// No description provided for @backfillBmrLabel.
  ///
  /// In en, this message translates to:
  /// **'Resting burn'**
  String get backfillBmrLabel;

  /// No description provided for @backfillFoodLabel.
  ///
  /// In en, this message translates to:
  /// **'Food estimated'**
  String get backfillFoodLabel;

  /// No description provided for @backfillCovered.
  ///
  /// In en, this message translates to:
  /// **'Covered by what\'s logged'**
  String get backfillCovered;

  /// No description provided for @backfillActivityRecorded.
  ///
  /// In en, this message translates to:
  /// **'Recorded: {kcal} kcal'**
  String backfillActivityRecorded(String kcal);

  /// No description provided for @backfillActivityUsual.
  ///
  /// In en, this message translates to:
  /// **'Usual: {steps} steps · {kcal} kcal'**
  String backfillActivityUsual(String steps, String kcal);

  /// No description provided for @backfillActivityUsualKcal.
  ///
  /// In en, this message translates to:
  /// **'Usual: {kcal} kcal'**
  String backfillActivityUsualKcal(String kcal);

  /// No description provided for @backfillActivityNone.
  ///
  /// In en, this message translates to:
  /// **'No activity recorded'**
  String get backfillActivityNone;

  /// No description provided for @backfillLogged.
  ///
  /// In en, this message translates to:
  /// **'{kcal} kcal logged'**
  String backfillLogged(String kcal);

  /// No description provided for @backfillSave.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{Save 1 day} other{Save {count} days}}'**
  String backfillSave(int count);

  /// No description provided for @backfillSaved.
  ///
  /// In en, this message translates to:
  /// **'Backfilled {range}'**
  String backfillSaved(String range);

  /// Testing tools row that opens the whole-history backfill dry run (FR-BACK-09).
  ///
  /// In en, this message translates to:
  /// **'Backfill history'**
  String get backfillHistoryLoad;

  /// No description provided for @backfillHistoryLoadBody.
  ///
  /// In en, this message translates to:
  /// **'Fill every gap in your history from your weight. Shows a dry run first.'**
  String get backfillHistoryLoadBody;

  /// No description provided for @backfillHistoryTitle.
  ///
  /// In en, this message translates to:
  /// **'Backfill history'**
  String get backfillHistoryTitle;

  /// No description provided for @backfillHistoryDryRun.
  ///
  /// In en, this message translates to:
  /// **'A dry run: nothing is saved until you tap Save.'**
  String get backfillHistoryDryRun;

  /// No description provided for @backfillHistoryNone.
  ///
  /// In en, this message translates to:
  /// **'There are no gaps in your history that weigh-ins bound.'**
  String get backfillHistoryNone;

  /// No description provided for @backfillHistoryGaps.
  ///
  /// In en, this message translates to:
  /// **'Gaps'**
  String get backfillHistoryGaps;

  /// No description provided for @backfillHistoryDays.
  ///
  /// In en, this message translates to:
  /// **'Days'**
  String get backfillHistoryDays;

  /// No description provided for @backfillHistoryGapLine.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 day · {kcal} kcal} other{{count} days · {kcal} kcal}}'**
  String backfillHistoryGapLine(int count, String kcal);

  /// No description provided for @backfillHistorySaved.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{Backfilled 1 day} other{Backfilled {count} days}}'**
  String backfillHistorySaved(int count);

  /// No description provided for @gapsPrefill.
  ///
  /// In en, this message translates to:
  /// **'Roughly: '**
  String get gapsPrefill;

  /// No description provided for @logMeasurementPrefill.
  ///
  /// In en, this message translates to:
  /// **'Measurements today: '**
  String get logMeasurementPrefill;

  /// No description provided for @gapsRunPrefill.
  ///
  /// In en, this message translates to:
  /// **'From {from} to {to}, '**
  String gapsRunPrefill(String from, String to);

  /// No description provided for @importCarbsExcludeSugar.
  ///
  /// In en, this message translates to:
  /// **'Carbs leave sugar out'**
  String get importCarbsExcludeSugar;

  /// No description provided for @importCarbsExcludeSugarBody.
  ///
  /// In en, this message translates to:
  /// **'Sugar is added to carbs, which in the app include it.'**
  String get importCarbsExcludeSugarBody;

  /// No description provided for @importsTitle.
  ///
  /// In en, this message translates to:
  /// **'Import a file'**
  String get importsTitle;

  /// No description provided for @importsIntro.
  ///
  /// In en, this message translates to:
  /// **'Bring in past days from a CSV, an XLSX workbook or text such as diary notes, up to 10 MB. Your old Diet sheet is recognised as it is. Nothing is saved until you\'ve checked each day in the draft.'**
  String get importsIntro;

  /// No description provided for @importsChoose.
  ///
  /// In en, this message translates to:
  /// **'Choose a file'**
  String get importsChoose;

  /// No description provided for @importsEarlier.
  ///
  /// In en, this message translates to:
  /// **'Earlier imports'**
  String get importsEarlier;

  /// No description provided for @importChooseFailed.
  ///
  /// In en, this message translates to:
  /// **'That file couldn\'t be opened. Try choosing it again.'**
  String get importChooseFailed;

  /// No description provided for @importTooLarge.
  ///
  /// In en, this message translates to:
  /// **'That file is over 10 MB. Split it, or export fewer rows.'**
  String get importTooLarge;

  /// No description provided for @importStatusNeedsMapping.
  ///
  /// In en, this message translates to:
  /// **'Needs mapping'**
  String get importStatusNeedsMapping;

  /// No description provided for @importStatusMapped.
  ///
  /// In en, this message translates to:
  /// **'Ready to run'**
  String get importStatusMapped;

  /// No description provided for @importStatusQueued.
  ///
  /// In en, this message translates to:
  /// **'Waiting to start'**
  String get importStatusQueued;

  /// No description provided for @importStatusRunning.
  ///
  /// In en, this message translates to:
  /// **'Itemising'**
  String get importStatusRunning;

  /// No description provided for @importStatusReady.
  ///
  /// In en, this message translates to:
  /// **'Draft ready'**
  String get importStatusReady;

  /// No description provided for @importStatusFailed.
  ///
  /// In en, this message translates to:
  /// **'Stopped'**
  String get importStatusFailed;

  /// No description provided for @importTitle.
  ///
  /// In en, this message translates to:
  /// **'Import'**
  String get importTitle;

  /// No description provided for @importRows.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 row} other{{count} rows}}'**
  String importRows(int count);

  /// No description provided for @importNeedsMapping.
  ///
  /// In en, this message translates to:
  /// **'Which column is which? Claude can propose it from the headers and a few rows, or you can map it yourself.'**
  String get importNeedsMapping;

  /// No description provided for @importPropose.
  ///
  /// In en, this message translates to:
  /// **'Ask Claude to map it'**
  String get importPropose;

  /// No description provided for @importMapMyself.
  ///
  /// In en, this message translates to:
  /// **'Map it myself'**
  String get importMapMyself;

  /// No description provided for @importMappingSection.
  ///
  /// In en, this message translates to:
  /// **'Mapping'**
  String get importMappingSection;

  /// No description provided for @importEditMapping.
  ///
  /// In en, this message translates to:
  /// **'Change the mapping'**
  String get importEditMapping;

  /// No description provided for @importSourceDetected.
  ///
  /// In en, this message translates to:
  /// **'Recognised as your old Diet sheet.'**
  String get importSourceDetected;

  /// No description provided for @importSourceText.
  ///
  /// In en, this message translates to:
  /// **'Each passage that starts with a date is read as that day\'s notes.'**
  String get importSourceText;

  /// No description provided for @importSourceAi.
  ///
  /// In en, this message translates to:
  /// **'Proposed by Claude. Check it against the preview before you run it.'**
  String get importSourceAi;

  /// No description provided for @importSourceUser.
  ///
  /// In en, this message translates to:
  /// **'Mapped by you.'**
  String get importSourceUser;

  /// No description provided for @importFieldSheet.
  ///
  /// In en, this message translates to:
  /// **'Sheet'**
  String get importFieldSheet;

  /// No description provided for @importFieldDate.
  ///
  /// In en, this message translates to:
  /// **'Date'**
  String get importFieldDate;

  /// No description provided for @importFieldDateFormat.
  ///
  /// In en, this message translates to:
  /// **'Date format'**
  String get importFieldDateFormat;

  /// No description provided for @importFieldDateFormatHint.
  ///
  /// In en, this message translates to:
  /// **'Leave it blank to read dates day first.'**
  String get importFieldDateFormatHint;

  /// No description provided for @importFieldKcal.
  ///
  /// In en, this message translates to:
  /// **'Calories'**
  String get importFieldKcal;

  /// No description provided for @importFieldProtein.
  ///
  /// In en, this message translates to:
  /// **'Protein (g)'**
  String get importFieldProtein;

  /// No description provided for @importFieldCarbs.
  ///
  /// In en, this message translates to:
  /// **'Carbs (g)'**
  String get importFieldCarbs;

  /// No description provided for @importFieldFat.
  ///
  /// In en, this message translates to:
  /// **'Fat (g)'**
  String get importFieldFat;

  /// No description provided for @importFieldSugar.
  ///
  /// In en, this message translates to:
  /// **'Sugar (g)'**
  String get importFieldSugar;

  /// No description provided for @importFieldFibre.
  ///
  /// In en, this message translates to:
  /// **'Fibre (g)'**
  String get importFieldFibre;

  /// No description provided for @importFieldAlcohol.
  ///
  /// In en, this message translates to:
  /// **'Alcohol'**
  String get importFieldAlcohol;

  /// No description provided for @importFieldAlcoholMark.
  ///
  /// In en, this message translates to:
  /// **'Alcohol (a mark)'**
  String get importFieldAlcoholMark;

  /// No description provided for @importFieldAlcoholDrinks.
  ///
  /// In en, this message translates to:
  /// **'Alcohol (standard drinks)'**
  String get importFieldAlcoholDrinks;

  /// No description provided for @importFieldNotes.
  ///
  /// In en, this message translates to:
  /// **'Notes'**
  String get importFieldNotes;

  /// No description provided for @importFieldActivity.
  ///
  /// In en, this message translates to:
  /// **'Activity: {type}'**
  String importFieldActivity(String type);

  /// No description provided for @importFieldProvenance.
  ///
  /// In en, this message translates to:
  /// **'The numbers are'**
  String get importFieldProvenance;

  /// No description provided for @importProvenancePrecise.
  ///
  /// In en, this message translates to:
  /// **'Precise: weighed or from labels'**
  String get importProvenancePrecise;

  /// No description provided for @importProvenanceEstimated.
  ///
  /// In en, this message translates to:
  /// **'Estimated at the time'**
  String get importProvenanceEstimated;

  /// No description provided for @importProvenanceReconstructed.
  ///
  /// In en, this message translates to:
  /// **'Filled in later from memory'**
  String get importProvenanceReconstructed;

  /// No description provided for @importModeSection.
  ///
  /// In en, this message translates to:
  /// **'How the days come in'**
  String get importModeSection;

  /// No description provided for @importModeTotals.
  ///
  /// In en, this message translates to:
  /// **'Daily totals, notes kept'**
  String get importModeTotals;

  /// No description provided for @importModeTotalsHint.
  ///
  /// In en, this message translates to:
  /// **'One entry a day from the sheet\'s numbers. No AI, so no cost.'**
  String get importModeTotalsHint;

  /// No description provided for @importModeTotalsNeeds.
  ///
  /// In en, this message translates to:
  /// **'Needs a calories, measurement or activity column.'**
  String get importModeTotalsNeeds;

  /// No description provided for @importModeItemised.
  ///
  /// In en, this message translates to:
  /// **'Itemised by Claude'**
  String get importModeItemised;

  /// No description provided for @importModeItemisedHint.
  ///
  /// In en, this message translates to:
  /// **'Claude reads each day\'s notes and lists what was eaten and done.'**
  String get importModeItemisedHint;

  /// No description provided for @importModeItemisedCost.
  ///
  /// In en, this message translates to:
  /// **'Claude reads each day\'s notes and lists what was eaten and done. About {cost} for {days, plural, =1{1 day} other{{days} days}}.'**
  String importModeItemisedCost(String cost, int days);

  /// No description provided for @importModeItemisedNeeds.
  ///
  /// In en, this message translates to:
  /// **'Needs a notes column for Claude to read.'**
  String get importModeItemisedNeeds;

  /// No description provided for @importCostUnderACent.
  ///
  /// In en, this message translates to:
  /// **'under 1c'**
  String get importCostUnderACent;

  /// No description provided for @importRun.
  ///
  /// In en, this message translates to:
  /// **'Run the import'**
  String get importRun;

  /// No description provided for @importRunCosting.
  ///
  /// In en, this message translates to:
  /// **'Run it, about {cost}'**
  String importRunCosting(String cost);

  /// No description provided for @importQueued.
  ///
  /// In en, this message translates to:
  /// **'Starting…'**
  String get importQueued;

  /// No description provided for @importProgress.
  ///
  /// In en, this message translates to:
  /// **'{done} of {total} days'**
  String importProgress(int done, int total);

  /// No description provided for @importCarriesOn.
  ///
  /// In en, this message translates to:
  /// **'You can leave this screen. The import carries on, and its draft waits under Drafts to review.'**
  String get importCarriesOn;

  /// No description provided for @importReady.
  ///
  /// In en, this message translates to:
  /// **'The draft is ready. Check each day before it\'s saved.'**
  String get importReady;

  /// No description provided for @importNothingNew.
  ///
  /// In en, this message translates to:
  /// **'Nothing new to import: every day in this file is already saved or waiting in a draft.'**
  String get importNothingNew;

  /// No description provided for @importReview.
  ///
  /// In en, this message translates to:
  /// **'Review the draft'**
  String get importReview;

  /// No description provided for @taskStep.
  ///
  /// In en, this message translates to:
  /// **'Step {step} of {steps}'**
  String taskStep(int step, int steps);

  /// No description provided for @taskElapsed.
  ///
  /// In en, this message translates to:
  /// **'{seconds} s'**
  String taskElapsed(int seconds);

  /// No description provided for @taskPercent.
  ///
  /// In en, this message translates to:
  /// **'{percent}%'**
  String taskPercent(int percent);

  /// No description provided for @progressKeepOpen.
  ///
  /// In en, this message translates to:
  /// **'A big file can take a minute. Keep the app open until it\'s done.'**
  String get progressKeepOpen;

  /// No description provided for @progressStarting.
  ///
  /// In en, this message translates to:
  /// **'Starting…'**
  String get progressStarting;

  /// No description provided for @progressSendingFile.
  ///
  /// In en, this message translates to:
  /// **'Sending the file'**
  String get progressSendingFile;

  /// No description provided for @progressSentOf.
  ///
  /// In en, this message translates to:
  /// **'{sent} of {total}'**
  String progressSentOf(String sent, String total);

  /// No description provided for @progressReadingFile.
  ///
  /// In en, this message translates to:
  /// **'Reading the sheets'**
  String get progressReadingFile;

  /// No description provided for @progressFindingDays.
  ///
  /// In en, this message translates to:
  /// **'Finding the days to bring in'**
  String get progressFindingDays;

  /// No description provided for @progressSavingImport.
  ///
  /// In en, this message translates to:
  /// **'Keeping the rows'**
  String get progressSavingImport;

  /// No description provided for @progressReadingRows.
  ///
  /// In en, this message translates to:
  /// **'Reading the rows'**
  String get progressReadingRows;

  /// No description provided for @progressCheckingLogged.
  ///
  /// In en, this message translates to:
  /// **'Checking what\'s already logged'**
  String get progressCheckingLogged;

  /// No description provided for @progressBuildingDraft.
  ///
  /// In en, this message translates to:
  /// **'Building the draft'**
  String get progressBuildingDraft;

  /// No description provided for @progressFittingEntries.
  ///
  /// In en, this message translates to:
  /// **'Fitting around what\'s already logged'**
  String get progressFittingEntries;

  /// No description provided for @progressSavingDraft.
  ///
  /// In en, this message translates to:
  /// **'Saving the draft'**
  String get progressSavingDraft;

  /// No description provided for @progressSavingEntries.
  ///
  /// In en, this message translates to:
  /// **'Saving your days'**
  String get progressSavingEntries;

  /// No description provided for @progressFinishing.
  ///
  /// In en, this message translates to:
  /// **'Finishing up'**
  String get progressFinishing;

  /// No description provided for @progressItemising.
  ///
  /// In en, this message translates to:
  /// **'Claude is reading each day\'s notes'**
  String get progressItemising;

  /// No description provided for @progressSheetOf.
  ///
  /// In en, this message translates to:
  /// **'Sheet {sheet} of {sheets}'**
  String progressSheetOf(int sheet, int sheets);

  /// No description provided for @progressSheetNamed.
  ///
  /// In en, this message translates to:
  /// **'Sheet {sheet} of {sheets}: {name}'**
  String progressSheetNamed(int sheet, int sheets, String name);

  /// No description provided for @progressDayOf.
  ///
  /// In en, this message translates to:
  /// **'Day {day} of {days}'**
  String progressDayOf(int day, int days);

  /// No description provided for @progressPartOf.
  ///
  /// In en, this message translates to:
  /// **'Part {part} of {parts}'**
  String progressPartOf(int part, int parts);

  /// No description provided for @progressEntriesOf.
  ///
  /// In en, this message translates to:
  /// **'{saved} of {entries} entries'**
  String progressEntriesOf(int saved, int entries);

  /// No description provided for @importPreviewSection.
  ///
  /// In en, this message translates to:
  /// **'The first rows'**
  String get importPreviewSection;

  /// No description provided for @importMappingTitle.
  ///
  /// In en, this message translates to:
  /// **'Which column is which'**
  String get importMappingTitle;

  /// No description provided for @importMappingBody.
  ///
  /// In en, this message translates to:
  /// **'Pick the column for each thing the file holds. Leave the rest as none.'**
  String get importMappingBody;

  /// No description provided for @importMappingNeedsDate.
  ///
  /// In en, this message translates to:
  /// **'Choose the date column.'**
  String get importMappingNeedsDate;

  /// No description provided for @importMappingBadActivity.
  ///
  /// In en, this message translates to:
  /// **'An activity type is a word or two, such as workout or golf.'**
  String get importMappingBadActivity;

  /// No description provided for @importColumnChoose.
  ///
  /// In en, this message translates to:
  /// **'Choose a column'**
  String get importColumnChoose;

  /// No description provided for @importColumnNone.
  ///
  /// In en, this message translates to:
  /// **'None'**
  String get importColumnNone;

  /// No description provided for @importAlcoholMark.
  ///
  /// In en, this message translates to:
  /// **'A mark'**
  String get importAlcoholMark;

  /// No description provided for @importAlcoholDrinks.
  ///
  /// In en, this message translates to:
  /// **'Standard drinks'**
  String get importAlcoholDrinks;

  /// No description provided for @importMeasurementsSection.
  ///
  /// In en, this message translates to:
  /// **'Measurements'**
  String get importMeasurementsSection;

  /// No description provided for @importActivitiesSection.
  ///
  /// In en, this message translates to:
  /// **'Activities'**
  String get importActivitiesSection;

  /// No description provided for @importFieldColumn.
  ///
  /// In en, this message translates to:
  /// **'Column'**
  String get importFieldColumn;

  /// No description provided for @importFieldMeasurement.
  ///
  /// In en, this message translates to:
  /// **'Measurement'**
  String get importFieldMeasurement;

  /// No description provided for @importFieldUnit.
  ///
  /// In en, this message translates to:
  /// **'Unit'**
  String get importFieldUnit;

  /// No description provided for @importFieldUnitHint.
  ///
  /// In en, this message translates to:
  /// **'Only if it\'s not the measurement\'s own, such as lb.'**
  String get importFieldUnitHint;

  /// No description provided for @importFieldActivityType.
  ///
  /// In en, this message translates to:
  /// **'Activity type'**
  String get importFieldActivityType;

  /// No description provided for @importFieldActivityTypeHint.
  ///
  /// In en, this message translates to:
  /// **'A mark in this column means the activity happened that day.'**
  String get importFieldActivityTypeHint;

  /// No description provided for @importAddMeasurement.
  ///
  /// In en, this message translates to:
  /// **'Add a measurement column'**
  String get importAddMeasurement;

  /// No description provided for @importAddActivity.
  ///
  /// In en, this message translates to:
  /// **'Add an activity column'**
  String get importAddActivity;

  /// No description provided for @importRemoveColumn.
  ///
  /// In en, this message translates to:
  /// **'Take this column out'**
  String get importRemoveColumn;

  /// No description provided for @importMappingSave.
  ///
  /// In en, this message translates to:
  /// **'Use this mapping'**
  String get importMappingSave;

  /// No description provided for @importGymTitle.
  ///
  /// In en, this message translates to:
  /// **'Gym grid: {sheet}'**
  String importGymTitle(String sheet);

  /// No description provided for @importGymAdd.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{Add its exercise to Train} other{Add its {count} exercises to Train}}'**
  String importGymAdd(int count);

  /// No description provided for @importGymAdded.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =0{Nothing new: every exercise was already in Train\'s library.} =1{Added 1 exercise to Train\'s library.} other{Added {count} exercises to Train\'s library.}}'**
  String importGymAdded(int count);

  /// No description provided for @importGymExisting.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 was already there.} other{{count} were already there.}}'**
  String importGymExisting(int count);

  /// No description provided for @importGymReview.
  ///
  /// In en, this message translates to:
  /// **'The coach proposed muscles, equipment and weight steps for the new ones. Check them in Train.'**
  String get importGymReview;

  /// No description provided for @importGymPlain.
  ///
  /// In en, this message translates to:
  /// **'The new ones have plain defaults. Add their muscles and equipment in Train.'**
  String get importGymPlain;

  /// No description provided for @historyRange.
  ///
  /// In en, this message translates to:
  /// **'Put a range of days back…'**
  String get historyRange;

  /// No description provided for @historyRangePickDays.
  ///
  /// In en, this message translates to:
  /// **'Which days'**
  String get historyRangePickDays;

  /// No description provided for @historyRangePickWhen.
  ///
  /// In en, this message translates to:
  /// **'Back to how they were on'**
  String get historyRangePickWhen;

  /// No description provided for @historyRangeTitle.
  ///
  /// In en, this message translates to:
  /// **'Put {days} back as they were at {when}?'**
  String historyRangeTitle(String days, String when);

  /// No description provided for @historyRangeNothing.
  ///
  /// In en, this message translates to:
  /// **'Nothing to change: those days were already like this then.'**
  String get historyRangeNothing;

  /// No description provided for @historyRangeReverted.
  ///
  /// In en, this message translates to:
  /// **'Days put back'**
  String get historyRangeReverted;

  /// No description provided for @importPutBack.
  ///
  /// In en, this message translates to:
  /// **'Put back as before this import'**
  String get importPutBack;

  /// No description provided for @importPutBackHint.
  ///
  /// In en, this message translates to:
  /// **'Takes out what this import saved. You\'ll see what changes first, and it can be undone.'**
  String get importPutBackHint;

  /// No description provided for @importPutBackTitle.
  ///
  /// In en, this message translates to:
  /// **'Put things back as they were before this import?'**
  String get importPutBackTitle;

  /// No description provided for @importPutBackNothing.
  ///
  /// In en, this message translates to:
  /// **'Nothing to change: what this import saved is already gone.'**
  String get importPutBackNothing;

  /// No description provided for @importPutBackDone.
  ///
  /// In en, this message translates to:
  /// **'Import put back'**
  String get importPutBackDone;

  /// No description provided for @measurementAdd.
  ///
  /// In en, this message translates to:
  /// **'Add a measurement type'**
  String get measurementAdd;

  /// No description provided for @measurementAdded.
  ///
  /// In en, this message translates to:
  /// **'{name} added'**
  String measurementAdded(String name);

  /// No description provided for @measurementArchive.
  ///
  /// In en, this message translates to:
  /// **'Archive'**
  String get measurementArchive;

  /// No description provided for @measurementArchivedToast.
  ///
  /// In en, this message translates to:
  /// **'{name} archived. Its values are kept.'**
  String measurementArchivedToast(String name);

  /// No description provided for @measurementArchived.
  ///
  /// In en, this message translates to:
  /// **'Archived'**
  String get measurementArchived;

  /// No description provided for @measurementRestore.
  ///
  /// In en, this message translates to:
  /// **'Bring back'**
  String get measurementRestore;

  /// No description provided for @measurementRestoredToast.
  ///
  /// In en, this message translates to:
  /// **'{name} is back'**
  String measurementRestoredToast(String name);

  /// No description provided for @measurementNewTitle.
  ///
  /// In en, this message translates to:
  /// **'A measurement type of your own'**
  String get measurementNewTitle;

  /// No description provided for @measurementNewBody.
  ///
  /// In en, this message translates to:
  /// **'Give it a name and a unit, and say exactly how you measure it, so every value means the same thing.'**
  String get measurementNewBody;

  /// No description provided for @measurementNewName.
  ///
  /// In en, this message translates to:
  /// **'Name'**
  String get measurementNewName;

  /// No description provided for @measurementNewNameHint.
  ///
  /// In en, this message translates to:
  /// **'Like \"Calf (left)\"'**
  String get measurementNewNameHint;

  /// No description provided for @measurementNewUnit.
  ///
  /// In en, this message translates to:
  /// **'Unit'**
  String get measurementNewUnit;

  /// No description provided for @measurementNewUnitHint.
  ///
  /// In en, this message translates to:
  /// **'Like cm, kg or mmol/L. Leave it blank for text.'**
  String get measurementNewUnitHint;

  /// No description provided for @measurementKindNumber.
  ///
  /// In en, this message translates to:
  /// **'A number'**
  String get measurementKindNumber;

  /// No description provided for @measurementKindPair.
  ///
  /// In en, this message translates to:
  /// **'A pair'**
  String get measurementKindPair;

  /// No description provided for @measurementKindText.
  ///
  /// In en, this message translates to:
  /// **'Text'**
  String get measurementKindText;

  /// No description provided for @measurementNewAliases.
  ///
  /// In en, this message translates to:
  /// **'Other words for it'**
  String get measurementNewAliases;

  /// No description provided for @measurementNewAliasesHint.
  ///
  /// In en, this message translates to:
  /// **'Separated by commas, like \"calf, lower leg\"'**
  String get measurementNewAliasesHint;

  /// No description provided for @measurementNewNeeds.
  ///
  /// In en, this message translates to:
  /// **'Give it a name, and say what and where it\'s measured.'**
  String get measurementNewNeeds;

  /// No description provided for @measurementNewSave.
  ///
  /// In en, this message translates to:
  /// **'Add it'**
  String get measurementNewSave;

  /// No description provided for @logMealSlot.
  ///
  /// In en, this message translates to:
  /// **'Meal'**
  String get logMealSlot;

  /// No description provided for @logSlotBreakfast.
  ///
  /// In en, this message translates to:
  /// **'Breakfast'**
  String get logSlotBreakfast;

  /// No description provided for @logSlotLunch.
  ///
  /// In en, this message translates to:
  /// **'Lunch'**
  String get logSlotLunch;

  /// No description provided for @logSlotDinner.
  ///
  /// In en, this message translates to:
  /// **'Dinner'**
  String get logSlotDinner;

  /// No description provided for @logSlotSnack.
  ///
  /// In en, this message translates to:
  /// **'Snack'**
  String get logSlotSnack;

  /// No description provided for @logSlotDrink.
  ///
  /// In en, this message translates to:
  /// **'Drink'**
  String get logSlotDrink;

  /// Above the date on Today, when it shows today.
  ///
  /// In en, this message translates to:
  /// **'Today'**
  String get todayLabel;

  /// Screen-reader label for the back-a-day button on Today.
  ///
  /// In en, this message translates to:
  /// **'Previous day'**
  String get previousDay;

  /// Screen-reader label for the forward-a-day button on Today.
  ///
  /// In en, this message translates to:
  /// **'Next day'**
  String get nextDay;

  /// Energy in, on Today's energy card.
  ///
  /// In en, this message translates to:
  /// **'Eaten'**
  String get eaten;

  /// Active calories, on Today's energy card.
  ///
  /// In en, this message translates to:
  /// **'Active burn'**
  String get activeBurn;

  /// Short label for Estimated BMR (SPEC §5.3).
  ///
  /// In en, this message translates to:
  /// **'Resting burn'**
  String get estimatedBmrShort;

  /// Active burn from all the day's steps, on Today's energy card (§5.4): one of the four categories a day's burn is shared out between.
  ///
  /// In en, this message translates to:
  /// **'Steps burn'**
  String get burnSteps;

  /// Active burn from gym sessions and other workouts, on Today's energy card (§5.4).
  ///
  /// In en, this message translates to:
  /// **'Workouts'**
  String get burnWorkouts;

  /// Active burn from other activities, and what the devices measured beyond the rest, on Today's energy card (§5.4).
  ///
  /// In en, this message translates to:
  /// **'Other'**
  String get burnOther;

  /// The unit for energy.
  ///
  /// In en, this message translates to:
  /// **'kcal'**
  String get kcal;

  /// Kilograms.
  ///
  /// In en, this message translates to:
  /// **'kg'**
  String get kg;

  /// Centimetres.
  ///
  /// In en, this message translates to:
  /// **'cm'**
  String get cm;

  /// After a number of steps.
  ///
  /// In en, this message translates to:
  /// **'steps'**
  String get stepsUnit;

  /// Under the balance in the energy ring.
  ///
  /// In en, this message translates to:
  /// **'kcal balance'**
  String get balanceCaption;

  /// Under the balance in the energy ring while the day is still open.
  ///
  /// In en, this message translates to:
  /// **'kcal so far'**
  String get balanceSoFar;

  /// Under the balance in the energy ring when more is burnt than eaten. The number above it has no sign.
  ///
  /// In en, this message translates to:
  /// **'kcal deficit'**
  String get balanceDeficitCaption;

  /// Under the balance in the energy ring when more is eaten than burnt.
  ///
  /// In en, this message translates to:
  /// **'kcal surplus'**
  String get balanceSurplusCaption;

  /// Under the balance in the energy ring while the day is still open, in deficit.
  ///
  /// In en, this message translates to:
  /// **'kcal deficit so far'**
  String get balanceDeficitSoFar;

  /// Under the balance in the energy ring while the day is still open, in surplus.
  ///
  /// In en, this message translates to:
  /// **'kcal surplus so far'**
  String get balanceSurplusSoFar;

  /// The body and energy chart's line for the daily energy balance: below 0 is a deficit, above 0 a surplus.
  ///
  /// In en, this message translates to:
  /// **'Balance'**
  String get chartBalance;

  /// A deficit, always written as a number without a sign and the word deficit (app review, recommendation 2).
  ///
  /// In en, this message translates to:
  /// **'{amount} kcal deficit'**
  String kcalDeficitAmount(String amount);

  /// A surplus, written as a number without a sign and the word surplus.
  ///
  /// In en, this message translates to:
  /// **'{amount} kcal surplus'**
  String kcalSurplusAmount(String amount);

  /// Screen-reader label for the energy ring with no balance.
  ///
  /// In en, this message translates to:
  /// **'No balance yet: nothing logged'**
  String get balanceNone;

  /// Screen-reader label for the energy ring.
  ///
  /// In en, this message translates to:
  /// **'Energy balance {amount} kcal {kind}. Show the working'**
  String balanceSemantics(String amount, String kind);

  /// A negative energy balance; also a chart line.
  ///
  /// In en, this message translates to:
  /// **'Deficit'**
  String get deficit;

  /// A positive energy balance.
  ///
  /// In en, this message translates to:
  /// **'surplus'**
  String get surplus;

  /// Estimated BMR is outside its plausible band (SPEC §5.3).
  ///
  /// In en, this message translates to:
  /// **'Low confidence'**
  String get bmrLowConfidence;

  /// Estimated BMR blends in the starting estimate because data is sparse (FR-TRD-06).
  ///
  /// In en, this message translates to:
  /// **'Leaning on your starting estimate'**
  String get bmrLeaningOnStart;

  /// The smoothed balance on Today's energy card. amount is kcalDeficitAmount or kcalSurplusAmount.
  ///
  /// In en, this message translates to:
  /// **'14-day average: {amount} a day'**
  String smoothedDeficitLine(String amount);

  /// The rolling mean of daily balance (SPEC §5.4).
  ///
  /// In en, this message translates to:
  /// **'14-day average'**
  String get smoothedDeficit;

  /// Macro.
  ///
  /// In en, this message translates to:
  /// **'Protein'**
  String get protein;

  /// Macro.
  ///
  /// In en, this message translates to:
  /// **'Carbs'**
  String get carbs;

  /// Macro.
  ///
  /// In en, this message translates to:
  /// **'Fat'**
  String get fat;

  /// Macro.
  ///
  /// In en, this message translates to:
  /// **'Fibre'**
  String get fibre;

  /// After a macro amount, its derived target.
  ///
  /// In en, this message translates to:
  /// **'of {target} g'**
  String ofTarget(String target);

  /// Today's macro breakdown, opened by tapping the bar: the amount eaten so far today.
  ///
  /// In en, this message translates to:
  /// **'So far'**
  String get macroSoFar;

  /// Today's macro breakdown: the day's target.
  ///
  /// In en, this message translates to:
  /// **'Day\'s target'**
  String get macroTarget;

  /// Today's macro breakdown: how much is left to reach the target.
  ///
  /// In en, this message translates to:
  /// **'To go'**
  String get macroToGo;

  /// Today's macro breakdown, in place of To go once the target is passed.
  ///
  /// In en, this message translates to:
  /// **'Over by'**
  String get macroOver;

  /// Today's macro breakdown: there is no target for this macro.
  ///
  /// In en, this message translates to:
  /// **'None set'**
  String get macroNoTarget;

  /// Today's macro breakdown: how far through the target the day is.
  ///
  /// In en, this message translates to:
  /// **'{percent}% of the day\'s target'**
  String macroPercentOfTarget(String percent);

  /// Screen reader label for a macro bar with no target.
  ///
  /// In en, this message translates to:
  /// **'{macro}: {amount} g eaten'**
  String macroBarSemantics(String macro, String amount);

  /// Screen reader label for a macro bar with a target.
  ///
  /// In en, this message translates to:
  /// **'{macro}: {amount} g of {target} g target'**
  String macroBarSemanticsTarget(String macro, String amount, String target);

  /// Measurement and chart line.
  ///
  /// In en, this message translates to:
  /// **'Weight'**
  String get weight;

  /// Measurement and chart line.
  ///
  /// In en, this message translates to:
  /// **'Waist'**
  String get waist;

  /// Daily steps.
  ///
  /// In en, this message translates to:
  /// **'Steps'**
  String get steps;

  /// Under Est. BMR on Today while the day is open: the BMR burnt so far is shown, and this is the whole day's.
  ///
  /// In en, this message translates to:
  /// **'so far, of {kcal} today'**
  String bmrOfDay(String kcal);

  /// Under the step count on Today while Health Connect is read again.
  ///
  /// In en, this message translates to:
  /// **'Refreshing…'**
  String get stepsRefreshing;

  /// No description provided for @stepsConnectHealthConnect.
  ///
  /// In en, this message translates to:
  /// **'Health Connect isn\'t set up yet, so steps can\'t be refreshed.'**
  String get stepsConnectHealthConnect;

  /// No description provided for @stepsSetUp.
  ///
  /// In en, this message translates to:
  /// **'Set up'**
  String get stepsSetUp;

  /// No description provided for @stepsSyncDetails.
  ///
  /// In en, this message translates to:
  /// **'Details'**
  String get stepsSyncDetails;

  /// No description provided for @stepsSyncAlreadyRunning.
  ///
  /// In en, this message translates to:
  /// **'A sync is already running. Steps will update when it finishes.'**
  String get stepsSyncAlreadyRunning;

  /// No description provided for @stepsNotPermitted.
  ///
  /// In en, this message translates to:
  /// **'Relentless doesn\'t have permission to read steps in Health Connect.'**
  String get stepsNotPermitted;

  /// No description provided for @stepsReadFailed.
  ///
  /// In en, this message translates to:
  /// **'Health Connect couldn\'t give steps this time. Try again in a moment.'**
  String get stepsReadFailed;

  /// No description provided for @stepsSwitchedOff.
  ///
  /// In en, this message translates to:
  /// **'Steps are switched off in Health Connect settings.'**
  String get stepsSwitchedOff;

  /// Under a measurement, its trend.
  ///
  /// In en, this message translates to:
  /// **'trend {value}'**
  String trendNote(String value);

  /// Label over the day's timeline of entries.
  ///
  /// In en, this message translates to:
  /// **'Today\'s entries'**
  String get timeline;

  /// The timeline when the day has no entries.
  ///
  /// In en, this message translates to:
  /// **'Nothing logged yet.'**
  String get timelineEmpty;

  /// The timeline when entries can't be loaded.
  ///
  /// In en, this message translates to:
  /// **'The day\'s entries couldn\'t be loaded.'**
  String get timelineUnavailable;

  /// Provenance: weighed, measured or from a device.
  ///
  /// In en, this message translates to:
  /// **'Precise'**
  String get provenancePrecise;

  /// Provenance: from a description or photo.
  ///
  /// In en, this message translates to:
  /// **'Estimated'**
  String get provenanceEstimated;

  /// Provenance: back-filled from recall.
  ///
  /// In en, this message translates to:
  /// **'Filled in later'**
  String get provenanceReconstructed;

  /// Screen-reader label for the chart period picker.
  ///
  /// In en, this message translates to:
  /// **'Period'**
  String get periodLabel;

  /// Seven days.
  ///
  /// In en, this message translates to:
  /// **'7D'**
  String get period7d;

  /// Thirty days.
  ///
  /// In en, this message translates to:
  /// **'30D'**
  String get period30d;

  /// Ninety days.
  ///
  /// In en, this message translates to:
  /// **'90D'**
  String get period90d;

  /// One year.
  ///
  /// In en, this message translates to:
  /// **'1Y'**
  String get period1y;

  /// All time.
  ///
  /// In en, this message translates to:
  /// **'All'**
  String get periodAll;

  /// Button for a custom chart period.
  ///
  /// In en, this message translates to:
  /// **'Choose dates'**
  String get periodCustom;

  /// Title of the main Trends chart (FR-TRD-05).
  ///
  /// In en, this message translates to:
  /// **'Body and energy'**
  String get bodyAndEnergy;

  /// Units of the chart's left axis.
  ///
  /// In en, this message translates to:
  /// **'kg · cm'**
  String get chartLeftUnit;

  /// The reference line for the starting estimate.
  ///
  /// In en, this message translates to:
  /// **'Starting estimate'**
  String get startBmr;

  /// Next to the latest new low on a chart (FR-TRD-04).
  ///
  /// In en, this message translates to:
  /// **'New low'**
  String get newLow;

  /// Screen-reader summary of the chart.
  ///
  /// In en, this message translates to:
  /// **'Body and energy chart. Weight trend {weight} kg, {weightChange} over the period. Waist trend {waist} cm, {waistChange}. Average day {deficit}. Resting burn {bmr} kcal.'**
  String chartSemantics(
    String weight,
    String weightChange,
    String waist,
    String waistChange,
    String deficit,
    String bmr,
  );

  /// How much of the period has data (FR-TRD-03).
  ///
  /// In en, this message translates to:
  /// **'Food logged on {intake} of days, weight on {weight}'**
  String coverageLine(String intake, String weight);

  /// Explains the chart's shading.
  ///
  /// In en, this message translates to:
  /// **'shaded days weren\'t logged'**
  String get shadedNotLogged;

  /// Explains the chart's reconstructed-day markers.
  ///
  /// In en, this message translates to:
  /// **'◆ filled in later'**
  String get reconstructedMarked;

  /// Tells you the chart zooms.
  ///
  /// In en, this message translates to:
  /// **'pinch to zoom'**
  String get pinchToZoom;

  /// Headline under the chart.
  ///
  /// In en, this message translates to:
  /// **'Weight trend'**
  String get weightTrend;

  /// Headline under the chart.
  ///
  /// In en, this message translates to:
  /// **'Waist trend'**
  String get waistTrend;

  /// A trend's change over the period.
  ///
  /// In en, this message translates to:
  /// **'{change} since {date}'**
  String changeSince(String change, String date);

  /// Label over the list of other charts.
  ///
  /// In en, this message translates to:
  /// **'More charts'**
  String get moreCharts;

  /// Shown on Trends while a chart is loading.
  ///
  /// In en, this message translates to:
  /// **'Loading your charts…'**
  String get trendsLoading;

  /// Shown on Trends while a Health Connect sync is running.
  ///
  /// In en, this message translates to:
  /// **'Syncing Health Connect. The charts update when it finishes.'**
  String get trendsSyncing;

  /// Shown under More charts when none of them has data in the chosen period.
  ///
  /// In en, this message translates to:
  /// **'No other charts have data for this period.'**
  String get noOtherChartsWithData;

  /// Chart of daily intake.
  ///
  /// In en, this message translates to:
  /// **'Energy in'**
  String get metricIntake;

  /// Chart of daily balance.
  ///
  /// In en, this message translates to:
  /// **'Energy balance'**
  String get metricBalance;

  /// Chart of sleep duration.
  ///
  /// In en, this message translates to:
  /// **'Sleep'**
  String get metricSleep;

  /// Chart of daily heart rate.
  ///
  /// In en, this message translates to:
  /// **'Heart rate'**
  String get metricHeart;

  /// How often you work out.
  ///
  /// In en, this message translates to:
  /// **'Workouts'**
  String get metricWorkouts;

  /// How often you drink.
  ///
  /// In en, this message translates to:
  /// **'Drinking days'**
  String get metricDrinking;

  /// How many of breakfast, lunch and dinner you logged in a day (FR-GOAL-12).
  ///
  /// In en, this message translates to:
  /// **'Meals'**
  String get metricMeals;

  /// Minutes of workouts and walks (FR-ACT-06).
  ///
  /// In en, this message translates to:
  /// **'Active minutes'**
  String get metricActiveMinutes;

  /// Hours of the day with some walking about (FR-ACT-06).
  ///
  /// In en, this message translates to:
  /// **'Active hours'**
  String get metricActiveHours;

  /// The longest spell in a waking day without moving about (FR-ACT-06).
  ///
  /// In en, this message translates to:
  /// **'Longest without moving'**
  String get metricLongestStill;

  /// How many runs (FR-ACT-06).
  ///
  /// In en, this message translates to:
  /// **'Runs'**
  String get metricRuns;

  /// How far you ran (FR-ACT-06).
  ///
  /// In en, this message translates to:
  /// **'Run distance'**
  String get metricRunDistance;

  /// How long you ran for (FR-ACT-06).
  ///
  /// In en, this message translates to:
  /// **'Running time'**
  String get metricRunTime;

  /// Your longest run's distance (FR-ACT-06).
  ///
  /// In en, this message translates to:
  /// **'Longest run'**
  String get metricLongestRun;

  /// Average running pace, minutes per km (FR-ACT-06).
  ///
  /// In en, this message translates to:
  /// **'Running pace'**
  String get metricRunPace;

  /// Minutes of sport, such as soccer (FR-ACT-06).
  ///
  /// In en, this message translates to:
  /// **'Sport'**
  String get metricSport;

  /// After a running pace such as 5:42: per kilometre.
  ///
  /// In en, this message translates to:
  /// **'/km'**
  String get unitPerKm;

  /// Chart of training volume.
  ///
  /// In en, this message translates to:
  /// **'Training volume'**
  String get metricTrainingVolume;

  /// A metric whose source isn't connected or built yet.
  ///
  /// In en, this message translates to:
  /// **'No data from this source yet. It will appear once it starts arriving.'**
  String get metricNotAvailable;

  /// Screen-reader summary of a metric chart.
  ///
  /// In en, this message translates to:
  /// **'{label} chart. Latest trend {latest}, change {change}.'**
  String metricChartSemantics(String label, String latest, String change);

  /// Coverage of a metric chart (FR-TRD-03).
  ///
  /// In en, this message translates to:
  /// **'{coverage} of the period has data · {days} days'**
  String metricCoverage(String coverage, int days);

  /// Metric tile.
  ///
  /// In en, this message translates to:
  /// **'Latest trend'**
  String get metricLatestTrend;

  /// Metric tile.
  ///
  /// In en, this message translates to:
  /// **'Change'**
  String get metricChange;

  /// Under a change, its weekly slope.
  ///
  /// In en, this message translates to:
  /// **'{change} a week'**
  String perWeekNote(String change);

  /// Metric tile.
  ///
  /// In en, this message translates to:
  /// **'Lowest'**
  String get metricLowest;

  /// Metric tile.
  ///
  /// In en, this message translates to:
  /// **'Highest'**
  String get metricHighest;

  /// How many times a week, on average.
  ///
  /// In en, this message translates to:
  /// **'Per week'**
  String get metricPerWeek;

  /// Title of the Show the working panel (FR-TRD-06).
  ///
  /// In en, this message translates to:
  /// **'Show the working'**
  String get workingTitle;

  /// Section of the panel.
  ///
  /// In en, this message translates to:
  /// **'Formula'**
  String get workingFormula;

  /// Section of the panel: the formula filled in.
  ///
  /// In en, this message translates to:
  /// **'With your numbers'**
  String get workingWithYourNumbers;

  /// Section of the panel: the days the figure used.
  ///
  /// In en, this message translates to:
  /// **'Window'**
  String get workingWindow;

  /// The figure's window.
  ///
  /// In en, this message translates to:
  /// **'{from} to {to}, {days} days'**
  String workingWindowRange(String from, String to, int days);

  /// How much data was behind the figure.
  ///
  /// In en, this message translates to:
  /// **'Coverage {coverage} · {days} days counted'**
  String workingCoverage(String coverage, int days);

  /// The provenance mix when there's no data.
  ///
  /// In en, this message translates to:
  /// **'No data behind this figure.'**
  String get workingNoData;

  /// Section of the panel.
  ///
  /// In en, this message translates to:
  /// **'Every number in the formula'**
  String get workingSteps;

  /// Section of the panel: the days that went in.
  ///
  /// In en, this message translates to:
  /// **'Days and sources'**
  String get workingDays;

  /// Section of the panel: the engine settings used.
  ///
  /// In en, this message translates to:
  /// **'Settings applied'**
  String get workingSettings;

  /// A setting with no value, such as bmr.startKcal.
  ///
  /// In en, this message translates to:
  /// **'not set'**
  String get workingNotSet;

  /// The engine parameter set the figure used (FR-ENG-04).
  ///
  /// In en, this message translates to:
  /// **'Parameter set {hash}'**
  String workingParams(String hash);

  /// A day that went into the figure.
  ///
  /// In en, this message translates to:
  /// **'counted'**
  String get workingCounted;

  /// A day that didn't go into the figure.
  ///
  /// In en, this message translates to:
  /// **'not counted'**
  String get workingNotCounted;

  /// A day's intake in kcal.
  ///
  /// In en, this message translates to:
  /// **'{kcal} in'**
  String workingDayIntake(String kcal);

  /// A day's active kcal.
  ///
  /// In en, this message translates to:
  /// **'{kcal} active'**
  String workingDayActive(String kcal);

  /// A day's weigh-in.
  ///
  /// In en, this message translates to:
  /// **'{kg} kg'**
  String workingDayWeighIn(String kg);

  /// A day with nothing logged.
  ///
  /// In en, this message translates to:
  /// **'Nothing logged'**
  String get workingDayNothing;

  /// Explains the ring around the latest new low on the chart (FR-TRD-04).
  ///
  /// In en, this message translates to:
  /// **'○ latest new low'**
  String get newLowMarked;

  /// Settings → Advanced switch for the owner's tools (app review, recommendation 6).
  ///
  /// In en, this message translates to:
  /// **'Show advanced tools'**
  String get settingsAdvancedTools;

  /// No description provided for @settingsAdvancedToolsBody.
  ///
  /// In en, this message translates to:
  /// **'Calculation settings, what the AI costs, model names and timings, and tools for testing. For checking how Relentless works.'**
  String get settingsAdvancedToolsBody;

  /// Settings section for engine settings (FR-SET-02).
  ///
  /// In en, this message translates to:
  /// **'Advanced'**
  String get settingsAdvanced;

  /// Advanced → Calculations (SPEC §5.8).
  ///
  /// In en, this message translates to:
  /// **'Calculations'**
  String get calcTitle;

  /// Under Calculations in Settings.
  ///
  /// In en, this message translates to:
  /// **'How trend weight, resting burn and your deficit are worked out'**
  String get calcSettingsSubtitle;

  /// At the top of Calculations.
  ///
  /// In en, this message translates to:
  /// **'Every figure is worked out from your entries with these settings. Change any of them, preview the body and energy chart before and after, then save. Nothing changes until you do.'**
  String get calcIntro;

  /// Group of engine settings.
  ///
  /// In en, this message translates to:
  /// **'Days'**
  String get calcGroupDays;

  /// Group of engine settings.
  ///
  /// In en, this message translates to:
  /// **'Trend weight'**
  String get calcGroupTrend;

  /// Group of engine settings.
  ///
  /// In en, this message translates to:
  /// **'Resting burn (BMR)'**
  String get calcGroupBmr;

  /// Group of engine settings.
  ///
  /// In en, this message translates to:
  /// **'Energy balance'**
  String get calcGroupEnergy;

  /// Group of engine settings.
  ///
  /// In en, this message translates to:
  /// **'Activity'**
  String get calcGroupActivity;

  /// A setting's default.
  ///
  /// In en, this message translates to:
  /// **'default {value}'**
  String calcDefault(String value);

  /// Label of the number field when editing a setting.
  ///
  /// In en, this message translates to:
  /// **'Value'**
  String get calcValue;

  /// A setting's allowed range.
  ///
  /// In en, this message translates to:
  /// **'From {min} to {max}'**
  String calcRange(String min, String max);

  /// Hint for a setting that can be unset, such as bmr.startKcal.
  ///
  /// In en, this message translates to:
  /// **'Leave empty to unset'**
  String get calcLeaveEmpty;

  /// Validation message.
  ///
  /// In en, this message translates to:
  /// **'Enter a whole number.'**
  String get calcWholeNumber;

  /// Validation message.
  ///
  /// In en, this message translates to:
  /// **'Enter a number.'**
  String get calcNumber;

  /// Button: put a setting back to its default.
  ///
  /// In en, this message translates to:
  /// **'Use default'**
  String get calcUseDefault;

  /// Button: keep the edited value.
  ///
  /// In en, this message translates to:
  /// **'Done'**
  String get calcDone;

  /// Button: preview the chart with the changes (FR-ENG-02).
  ///
  /// In en, this message translates to:
  /// **'Preview the change'**
  String get calcPreview;

  /// Button: preview again after changing the period.
  ///
  /// In en, this message translates to:
  /// **'Preview again'**
  String get calcPreviewAgain;

  /// Button: drop the unsaved changes.
  ///
  /// In en, this message translates to:
  /// **'Discard changes'**
  String get calcDiscard;

  /// The chart with the settings in effect.
  ///
  /// In en, this message translates to:
  /// **'Now'**
  String get calcNow;

  /// The chart with the proposed settings.
  ///
  /// In en, this message translates to:
  /// **'With your changes'**
  String get calcWithChanges;

  /// Column of figures with the proposed settings.
  ///
  /// In en, this message translates to:
  /// **'New'**
  String get calcNew;

  /// Button: save the changed settings.
  ///
  /// In en, this message translates to:
  /// **'Save'**
  String get calcSave;

  /// Title of the dialog that names a parameter set.
  ///
  /// In en, this message translates to:
  /// **'Save these settings'**
  String get calcSaveTitle;

  /// Label of the field naming a parameter set.
  ///
  /// In en, this message translates to:
  /// **'Name (optional)'**
  String get calcLabel;

  /// Helper text when naming a parameter set.
  ///
  /// In en, this message translates to:
  /// **'So you can find them again, such as \"Slower resting burn\"'**
  String get calcLabelHelp;

  /// Snackbar after saving or switching settings (FR-ENG-03).
  ///
  /// In en, this message translates to:
  /// **'Saved. Every figure is worked out again with the new settings.'**
  String get calcSaved;

  /// Section listing earlier parameter sets (FR-ENG-04).
  ///
  /// In en, this message translates to:
  /// **'Earlier settings'**
  String get calcHistory;

  /// When there are no earlier parameter sets.
  ///
  /// In en, this message translates to:
  /// **'You haven\'t changed any calculation settings yet.'**
  String get calcNoHistory;

  /// An earlier parameter set without a name.
  ///
  /// In en, this message translates to:
  /// **'Unnamed settings'**
  String get calcUnnamed;

  /// When a parameter set was last in effect.
  ///
  /// In en, this message translates to:
  /// **'Last used {when}'**
  String calcLastUsed(String when);

  /// The parameter set in effect now.
  ///
  /// In en, this message translates to:
  /// **'In effect'**
  String get calcInEffect;

  /// Button: bring an earlier parameter set back.
  ///
  /// In en, this message translates to:
  /// **'Switch back'**
  String get calcSwitchBack;

  /// Confirm switching parameter sets.
  ///
  /// In en, this message translates to:
  /// **'Switch back to these settings?'**
  String get calcSwitchBackTitle;

  /// Confirm switching parameter sets.
  ///
  /// In en, this message translates to:
  /// **'Every figure will be worked out again with them. You can switch again at any time.'**
  String get calcSwitchBackBody;

  /// No description provided for @settingsTraining.
  ///
  /// In en, this message translates to:
  /// **'Training'**
  String get settingsTraining;

  /// No description provided for @settingsRestVibrate.
  ///
  /// In en, this message translates to:
  /// **'Vibrate when rest ends'**
  String get settingsRestVibrate;

  /// No description provided for @settingsRestVibrateBody.
  ///
  /// In en, this message translates to:
  /// **'Also when the phone is locked or the app is in the background'**
  String get settingsRestVibrateBody;

  /// No description provided for @settingsRestBuzz.
  ///
  /// In en, this message translates to:
  /// **'Buzz pattern'**
  String get settingsRestBuzz;

  /// No description provided for @settingsRestBuzzHint.
  ///
  /// In en, this message translates to:
  /// **'Tap one to feel it'**
  String get settingsRestBuzzHint;

  /// A rest timer vibration pattern (FR-TRN-10).
  ///
  /// In en, this message translates to:
  /// **'{pattern, select, twin{Double} long{Long} triple{Triple} heartbeat{Heartbeat} rising{Build-up} other{Double}}'**
  String restBuzzName(String pattern);

  /// No description provided for @restBuzzDescription.
  ///
  /// In en, this message translates to:
  /// **'{pattern, select, twin{Two firm pulses} long{One long buzz} triple{Three quick pulses} heartbeat{Two quick, then one long} rising{Three, each longer} other{Two firm pulses}}'**
  String restBuzzDescription(String pattern);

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

  /// No description provided for @startedTitle.
  ///
  /// In en, this message translates to:
  /// **'Getting started'**
  String get startedTitle;

  /// No description provided for @startedCount.
  ///
  /// In en, this message translates to:
  /// **'{done} of {total} done'**
  String startedCount(int done, int total);

  /// No description provided for @startedDevices.
  ///
  /// In en, this message translates to:
  /// **'Connect your watch and phone'**
  String get startedDevices;

  /// No description provided for @startedGoals.
  ///
  /// In en, this message translates to:
  /// **'Tell your coach your goals'**
  String get startedGoals;

  /// No description provided for @startedStyle.
  ///
  /// In en, this message translates to:
  /// **'Choose how you\'re coached'**
  String get startedStyle;

  /// No description provided for @startedFirstLog.
  ///
  /// In en, this message translates to:
  /// **'Log something you ate'**
  String get startedFirstLog;

  /// No description provided for @startedHide.
  ///
  /// In en, this message translates to:
  /// **'Hide this'**
  String get startedHide;

  /// Onboarding step 6 (SPEC §7.4): the Health Connect screen's title during onboarding.
  ///
  /// In en, this message translates to:
  /// **'Connect your watch and phone'**
  String get setupDevicesTitle;

  /// No description provided for @setupContinue.
  ///
  /// In en, this message translates to:
  /// **'Continue'**
  String get setupContinue;

  /// No description provided for @setupCoachTitle.
  ///
  /// In en, this message translates to:
  /// **'Build your coach'**
  String get setupCoachTitle;

  /// No description provided for @setupCoachIntro.
  ///
  /// In en, this message translates to:
  /// **'Your coach works from what you tell it. Start with your goals: about five minutes, one question at a time, and you can skip anything.'**
  String get setupCoachIntro;

  /// No description provided for @setupCoachGoals.
  ///
  /// In en, this message translates to:
  /// **'Your goals'**
  String get setupCoachGoals;

  /// No description provided for @setupCoachGoalsBody.
  ///
  /// In en, this message translates to:
  /// **'What you want to change, and by when. Start here.'**
  String get setupCoachGoalsBody;

  /// No description provided for @setupCoachStyle.
  ///
  /// In en, this message translates to:
  /// **'How you like to be coached'**
  String get setupCoachStyle;

  /// No description provided for @setupCoachStyleBody.
  ///
  /// In en, this message translates to:
  /// **'Gentle or blunt, brief or detailed. Next, from Today.'**
  String get setupCoachStyleBody;

  /// No description provided for @setupCoachHealth.
  ///
  /// In en, this message translates to:
  /// **'Your health'**
  String get setupCoachHealth;

  /// No description provided for @setupCoachHealthBody.
  ///
  /// In en, this message translates to:
  /// **'Anything your coach should work around. When you\'re ready.'**
  String get setupCoachHealthBody;

  /// No description provided for @setupCoachStart.
  ///
  /// In en, this message translates to:
  /// **'Start with your goals'**
  String get setupCoachStart;

  /// No description provided for @setupCoachLater.
  ///
  /// In en, this message translates to:
  /// **'I\'ll do it later'**
  String get setupCoachLater;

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

  /// No description provided for @syncRunTodayDone.
  ///
  /// In en, this message translates to:
  /// **'Today\'s totals refreshed'**
  String get syncRunTodayDone;

  /// No description provided for @syncTimingsTitle.
  ///
  /// In en, this message translates to:
  /// **'Last sync took {seconds} s'**
  String syncTimingsTitle(String seconds);

  /// No description provided for @syncTimingsRow.
  ///
  /// In en, this message translates to:
  /// **'{calls} {calls, plural, =1{call} other{calls}}, {seconds} s'**
  String syncTimingsRow(int calls, String seconds);

  /// No description provided for @syncTimingsRowProblems.
  ///
  /// In en, this message translates to:
  /// **'{calls} {calls, plural, =1{call} other{calls}}, {seconds} s, {problems} failed or timed out'**
  String syncTimingsRowProblems(int calls, String seconds, int problems);

  /// No description provided for @syncStepStarting.
  ///
  /// In en, this message translates to:
  /// **'Checking what to read…'**
  String get syncStepStarting;

  /// No description provided for @syncStepReading.
  ///
  /// In en, this message translates to:
  /// **'Reading {type} ({done} of {total})'**
  String syncStepReading(String type, int done, int total);

  /// No description provided for @syncStepHeartRate.
  ///
  /// In en, this message translates to:
  /// **'Reading heart rate, day {done} of {total}'**
  String syncStepHeartRate(int done, int total);

  /// No description provided for @syncStepDailyTotals.
  ///
  /// In en, this message translates to:
  /// **'Adding up {type} ({done} of {total})'**
  String syncStepDailyTotals(String type, int done, int total);

  /// No description provided for @syncStepSending.
  ///
  /// In en, this message translates to:
  /// **'Sending to Relentless ({done} of {total})'**
  String syncStepSending(int done, int total);

  /// No description provided for @syncFailedAt.
  ///
  /// In en, this message translates to:
  /// **'The last sync stopped while {step}: {reason}. Tap Sync now to try again.'**
  String syncFailedAt(String step, String reason);

  /// No description provided for @syncAtStarting.
  ///
  /// In en, this message translates to:
  /// **'checking what to read'**
  String get syncAtStarting;

  /// No description provided for @syncAtReading.
  ///
  /// In en, this message translates to:
  /// **'reading from Health Connect'**
  String get syncAtReading;

  /// No description provided for @syncAtHeartRate.
  ///
  /// In en, this message translates to:
  /// **'reading heart rate'**
  String get syncAtHeartRate;

  /// No description provided for @syncAtDailyTotals.
  ///
  /// In en, this message translates to:
  /// **'adding up daily totals'**
  String get syncAtDailyTotals;

  /// No description provided for @syncAtSending.
  ///
  /// In en, this message translates to:
  /// **'sending to Relentless'**
  String get syncAtSending;

  /// No description provided for @syncWhyTimedOut.
  ///
  /// In en, this message translates to:
  /// **'it took too long'**
  String get syncWhyTimedOut;

  /// No description provided for @syncWhyOffline.
  ///
  /// In en, this message translates to:
  /// **'no connection'**
  String get syncWhyOffline;

  /// No description provided for @syncWhyServer.
  ///
  /// In en, this message translates to:
  /// **'the server turned it down'**
  String get syncWhyServer;

  /// No description provided for @syncWhyRateLimited.
  ///
  /// In en, this message translates to:
  /// **'Health Connect asked it to slow down'**
  String get syncWhyRateLimited;

  /// No description provided for @syncWhyNotPermitted.
  ///
  /// In en, this message translates to:
  /// **'a permission is missing'**
  String get syncWhyNotPermitted;

  /// No description provided for @syncWhyFailed.
  ///
  /// In en, this message translates to:
  /// **'something went wrong'**
  String get syncWhyFailed;

  /// No description provided for @syncCouldNotRead.
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t read: {types}'**
  String syncCouldNotRead(String types);

  /// No description provided for @quietReplaced.
  ///
  /// In en, this message translates to:
  /// **'{types} stopped on {date}, and {newer} now sends what {older} used to, so it looks like it replaced {older}.'**
  String quietReplaced(String types, String date, String newer, String older);

  /// No description provided for @quietFromSourceOne.
  ///
  /// In en, this message translates to:
  /// **'{types} hasn\'t come in since {date}. It came from {source}, so it looks like that hasn\'t been used or synced since.'**
  String quietFromSourceOne(String types, String date, String source);

  /// No description provided for @quietFromSourceMany.
  ///
  /// In en, this message translates to:
  /// **'{types} stopped on {date}. They came from {source}, so it looks like it hasn\'t been used or synced since.'**
  String quietFromSourceMany(String types, String date, String source);

  /// No description provided for @quietUnknownOne.
  ///
  /// In en, this message translates to:
  /// **'{types} hasn\'t come in since {date}.'**
  String quietUnknownOne(String types, String date);

  /// No description provided for @quietUnknownMany.
  ///
  /// In en, this message translates to:
  /// **'{types} haven\'t come in since {date}.'**
  String quietUnknownMany(String types, String date);

  /// No description provided for @listAnd.
  ///
  /// In en, this message translates to:
  /// **'{rest} and {last}'**
  String listAnd(String rest, String last);

  /// No description provided for @quietIgnoreAll.
  ///
  /// In en, this message translates to:
  /// **'Ignore until it\'s back'**
  String get quietIgnoreAll;

  /// No description provided for @quietIgnoreOne.
  ///
  /// In en, this message translates to:
  /// **'Ignore'**
  String get quietIgnoreOne;

  /// No description provided for @quietIgnoreOneLabel.
  ///
  /// In en, this message translates to:
  /// **'Ignore {type} until it\'s back'**
  String quietIgnoreOneLabel(String type);

  /// No description provided for @quietHint.
  ///
  /// In en, this message translates to:
  /// **'Ignoring stops the warning until the data comes back. If it stops again later, you\'ll be warned again.'**
  String get quietHint;

  /// No description provided for @quietIgnoredTitle.
  ///
  /// In en, this message translates to:
  /// **'Ignored until they\'re back'**
  String get quietIgnoredTitle;

  /// No description provided for @quietIgnoredSince.
  ///
  /// In en, this message translates to:
  /// **'Not since {date}'**
  String quietIgnoredSince(String date);

  /// No description provided for @quietWarnAgain.
  ///
  /// In en, this message translates to:
  /// **'Warn me again'**
  String get quietWarnAgain;

  /// No description provided for @quietWarnAgainLabel.
  ///
  /// In en, this message translates to:
  /// **'Warn me again about {type}'**
  String quietWarnAgainLabel(String type);

  /// No description provided for @quietIgnoring.
  ///
  /// In en, this message translates to:
  /// **'Ignoring {types} until they\'re back.'**
  String quietIgnoring(String types);

  /// No description provided for @syncFrom.
  ///
  /// In en, this message translates to:
  /// **'from {source}'**
  String syncFrom(String source);

  /// No description provided for @syncHealthIgnored.
  ///
  /// In en, this message translates to:
  /// **'Not arriving · ignored until it\'s back'**
  String get syncHealthIgnored;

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

  /// No description provided for @coachBriefingTitle.
  ///
  /// In en, this message translates to:
  /// **'Today\'s briefing'**
  String get coachBriefingTitle;

  /// No description provided for @coachBriefingLoading.
  ///
  /// In en, this message translates to:
  /// **'Getting today\'s briefing…'**
  String get coachBriefingLoading;

  /// No description provided for @coachBriefingWriting.
  ///
  /// In en, this message translates to:
  /// **'Your coach is writing today\'s briefing…'**
  String get coachBriefingWriting;

  /// No description provided for @coachBriefingElsewhere.
  ///
  /// In en, this message translates to:
  /// **'Your coach is still writing today\'s briefing.'**
  String get coachBriefingElsewhere;

  /// No description provided for @coachBriefingFailed.
  ///
  /// In en, this message translates to:
  /// **'Today\'s briefing couldn\'t be written.'**
  String get coachBriefingFailed;

  /// No description provided for @coachRefresh.
  ///
  /// In en, this message translates to:
  /// **'Refresh'**
  String get coachRefresh;

  /// No description provided for @coachWriteAgain.
  ///
  /// In en, this message translates to:
  /// **'Write again'**
  String get coachWriteAgain;

  /// No description provided for @coachNeedsConsent.
  ///
  /// In en, this message translates to:
  /// **'Your coach needs your agreement to AI processing before it can write anything.'**
  String get coachNeedsConsent;

  /// No description provided for @coachOpenPrivacy.
  ///
  /// In en, this message translates to:
  /// **'Open Data & privacy'**
  String get coachOpenPrivacy;

  /// No description provided for @coachBudgetPaused.
  ///
  /// In en, this message translates to:
  /// **'This month\'s AI budget is used up, so your coach is paused until {date}. You can raise the budget in Settings.'**
  String coachBudgetPaused(String date);

  /// No description provided for @coachBudgetWarning.
  ///
  /// In en, this message translates to:
  /// **'You\'ve used {percent}% of this month\'s AI budget.'**
  String coachBudgetWarning(int percent);

  /// No description provided for @coachAskTitle.
  ///
  /// In en, this message translates to:
  /// **'Ask your coach'**
  String get coachAskTitle;

  /// No description provided for @coachAskHint.
  ///
  /// In en, this message translates to:
  /// **'Ask about your progress, food or training'**
  String get coachAskHint;

  /// No description provided for @coachFollowUpHint.
  ///
  /// In en, this message translates to:
  /// **'Ask a follow-up'**
  String get coachFollowUpHint;

  /// No description provided for @coachAskSend.
  ///
  /// In en, this message translates to:
  /// **'Send'**
  String get coachAskSend;

  /// No description provided for @coachWeeklyTitle.
  ///
  /// In en, this message translates to:
  /// **'Weekly review'**
  String get coachWeeklyTitle;

  /// No description provided for @coachWeeklyNone.
  ///
  /// In en, this message translates to:
  /// **'No weekly review yet.'**
  String get coachWeeklyNone;

  /// No description provided for @coachWeeklyWrite.
  ///
  /// In en, this message translates to:
  /// **'Review last week'**
  String get coachWeeklyWrite;

  /// No description provided for @coachWeekOf.
  ///
  /// In en, this message translates to:
  /// **'Week of {date}'**
  String coachWeekOf(String date);

  /// No description provided for @coachReviewTitle.
  ///
  /// In en, this message translates to:
  /// **'Review'**
  String get coachReviewTitle;

  /// No description provided for @coachRecentQuestions.
  ///
  /// In en, this message translates to:
  /// **'Recent questions'**
  String get coachRecentQuestions;

  /// No description provided for @coachPhaseThinking.
  ///
  /// In en, this message translates to:
  /// **'Thinking…'**
  String get coachPhaseThinking;

  /// No description provided for @coachPhaseData.
  ///
  /// In en, this message translates to:
  /// **'Checking your data…'**
  String get coachPhaseData;

  /// No description provided for @coachPhaseRevising.
  ///
  /// In en, this message translates to:
  /// **'Double-checking the figures…'**
  String get coachPhaseRevising;

  /// No description provided for @coachFailed.
  ///
  /// In en, this message translates to:
  /// **'Your coach couldn\'t finish this. Try again.'**
  String get coachFailed;

  /// No description provided for @coachBusy.
  ///
  /// In en, this message translates to:
  /// **'Your coach is already writing this. Give it a moment.'**
  String get coachBusy;

  /// No description provided for @coachSources.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{Where the figure comes from} other{Where the {count} figures come from}}'**
  String coachSources(int count);

  /// No description provided for @coachUncited.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{One figure here couldn\'t be checked against your data.} other{{count} figures here couldn\'t be checked against your data.}}'**
  String coachUncited(int count);

  /// No description provided for @coachAlertUrgent.
  ///
  /// In en, this message translates to:
  /// **'Get medical help'**
  String get coachAlertUrgent;

  /// No description provided for @coachAlertSoon.
  ///
  /// In en, this message translates to:
  /// **'See a doctor soon'**
  String get coachAlertSoon;

  /// No description provided for @coachChartBodyEnergy.
  ///
  /// In en, this message translates to:
  /// **'Body and energy'**
  String get coachChartBodyEnergy;

  /// No description provided for @coachChartPeriod.
  ///
  /// In en, this message translates to:
  /// **'{from} to {to}'**
  String coachChartPeriod(String from, String to);

  /// No description provided for @coachChartOpenTrends.
  ///
  /// In en, this message translates to:
  /// **'Open in Trends'**
  String get coachChartOpenTrends;

  /// No description provided for @coachStatsTitle.
  ///
  /// In en, this message translates to:
  /// **'Where the figures come from'**
  String get coachStatsTitle;

  /// No description provided for @coachStatsMissing.
  ///
  /// In en, this message translates to:
  /// **'The details of this figure aren\'t available.'**
  String get coachStatsMissing;

  /// No description provided for @coachStatWindow.
  ///
  /// In en, this message translates to:
  /// **'{from} to {to}'**
  String coachStatWindow(String from, String to);

  /// No description provided for @coachStatCoverage.
  ///
  /// In en, this message translates to:
  /// **'Data on {percent}% of days'**
  String coachStatCoverage(int percent);

  /// No description provided for @coachStatMix.
  ///
  /// In en, this message translates to:
  /// **'{precise}% precise, {estimated}% estimated, {reconstructed}% filled in later'**
  String coachStatMix(int precise, int estimated, int reconstructed);

  /// No description provided for @usageBudgetTitle.
  ///
  /// In en, this message translates to:
  /// **'This month\'s AI budget'**
  String get usageBudgetTitle;

  /// No description provided for @usageSpentOf.
  ///
  /// In en, this message translates to:
  /// **'A\${spent} of A\${limit}'**
  String usageSpentOf(String spent, String limit);

  /// No description provided for @usagePercent.
  ///
  /// In en, this message translates to:
  /// **'{percent}% of the budget used'**
  String usagePercent(int percent);

  /// No description provided for @usageResets.
  ///
  /// In en, this message translates to:
  /// **'Starts again on {date}.'**
  String usageResets(String date);

  /// No description provided for @usagePaused.
  ///
  /// In en, this message translates to:
  /// **'Used up: AI features are paused until {date}, or until you raise the budget.'**
  String usagePaused(String date);

  /// No description provided for @usageChangeBudget.
  ///
  /// In en, this message translates to:
  /// **'Change budget'**
  String get usageChangeBudget;

  /// No description provided for @usageBudgetHelp.
  ///
  /// In en, this message translates to:
  /// **'Between A\$0 and A\$1,000 a month'**
  String get usageBudgetHelp;

  /// No description provided for @usageThisMonth.
  ///
  /// In en, this message translates to:
  /// **'This month'**
  String get usageThisMonth;

  /// No description provided for @usageLastMonth.
  ///
  /// In en, this message translates to:
  /// **'Last month'**
  String get usageLastMonth;

  /// No description provided for @usageAllTime.
  ///
  /// In en, this message translates to:
  /// **'All time'**
  String get usageAllTime;

  /// No description provided for @usageByTaskIn.
  ///
  /// In en, this message translates to:
  /// **'By task · {period}'**
  String usageByTaskIn(String period);

  /// No description provided for @usageNone.
  ///
  /// In en, this message translates to:
  /// **'No AI use this month yet.'**
  String get usageNone;

  /// No description provided for @usageNoneThen.
  ///
  /// In en, this message translates to:
  /// **'No AI use in this period.'**
  String get usageNoneThen;

  /// No description provided for @usageHistoryTitle.
  ///
  /// In en, this message translates to:
  /// **'By month'**
  String get usageHistoryTitle;

  /// No description provided for @usageHistoryLine.
  ///
  /// In en, this message translates to:
  /// **'{calls, plural, =1{1 call} other{{calls} calls}} · A\${saved} saved'**
  String usageHistoryLine(int calls, String saved);

  /// No description provided for @usageHistoryNote.
  ///
  /// In en, this message translates to:
  /// **'The budget starts again each month. Your AI use is kept for 24 months, so earlier months stay here.'**
  String get usageHistoryNote;

  /// No description provided for @usageSavedTitleIn.
  ///
  /// In en, this message translates to:
  /// **'Saved by reusing estimates · {period}'**
  String usageSavedTitleIn(String period);

  /// No description provided for @usageSavedFood.
  ///
  /// In en, this message translates to:
  /// **'Food'**
  String get usageSavedFood;

  /// No description provided for @usageSavedBurns.
  ///
  /// In en, this message translates to:
  /// **'Gym session burns'**
  String get usageSavedBurns;

  /// No description provided for @usageSavedAud.
  ///
  /// In en, this message translates to:
  /// **'A\${amount} saved'**
  String usageSavedAud(String amount);

  /// No description provided for @usageSavedLine.
  ///
  /// In en, this message translates to:
  /// **'{hits} reused · {misses} new · {rate}% reused · {tokens} tokens saved'**
  String usageSavedLine(int hits, int misses, int rate, String tokens);

  /// No description provided for @usageSavedNote.
  ///
  /// In en, this message translates to:
  /// **'Reused means scaled from an earlier estimate instead of asking the AI again. Each reuse counts as one average call saved.'**
  String get usageSavedNote;

  /// No description provided for @usageTotal.
  ///
  /// In en, this message translates to:
  /// **'Total'**
  String get usageTotal;

  /// No description provided for @usageEstimates.
  ///
  /// In en, this message translates to:
  /// **'Costs are estimates from each call\'s tokens.'**
  String get usageEstimates;

  /// No description provided for @usageTaskFeedback.
  ///
  /// In en, this message translates to:
  /// **'Reactions after logs'**
  String get usageTaskFeedback;

  /// No description provided for @usageTaskLine.
  ///
  /// In en, this message translates to:
  /// **'{calls, plural, =1{1 call} other{{calls} calls}} · {seconds} s each · {escalated}% escalated · {reused} reused'**
  String usageTaskLine(int calls, String seconds, int escalated, int reused);

  /// No description provided for @usageSave.
  ///
  /// In en, this message translates to:
  /// **'Save'**
  String get usageSave;

  /// No description provided for @proposalsTitle.
  ///
  /// In en, this message translates to:
  /// **'Suggested changes'**
  String get proposalsTitle;

  /// No description provided for @proposalsNone.
  ///
  /// In en, this message translates to:
  /// **'Nothing waiting. When your coach suggests a change to what it knows about you, it shows here.'**
  String get proposalsNone;

  /// No description provided for @proposalsWaiting.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{Your coach has suggested a change to what it knows about you.} other{Your coach has suggested {count} changes to what it knows about you.}}'**
  String proposalsWaiting(int count);

  /// No description provided for @proposalsReview.
  ///
  /// In en, this message translates to:
  /// **'Review'**
  String get proposalsReview;

  /// No description provided for @proposalsReviewOne.
  ///
  /// In en, this message translates to:
  /// **'Review the suggested change'**
  String get proposalsReviewOne;

  /// No description provided for @proposalsAccept.
  ///
  /// In en, this message translates to:
  /// **'Accept'**
  String get proposalsAccept;

  /// No description provided for @proposalsAcceptSome.
  ///
  /// In en, this message translates to:
  /// **'Accept the ticked changes'**
  String get proposalsAcceptSome;

  /// No description provided for @proposalsReject.
  ///
  /// In en, this message translates to:
  /// **'Reject'**
  String get proposalsReject;

  /// No description provided for @proposalsAccepted.
  ///
  /// In en, this message translates to:
  /// **'Saved as a new version of the section.'**
  String get proposalsAccepted;

  /// No description provided for @proposalsRejected.
  ///
  /// In en, this message translates to:
  /// **'Left as it was.'**
  String get proposalsRejected;

  /// No description provided for @proposalsStale.
  ///
  /// In en, this message translates to:
  /// **'You\'ve changed this section since the coach suggested this, so it can only be rejected.'**
  String get proposalsStale;

  /// No description provided for @proposalsAdded.
  ///
  /// In en, this message translates to:
  /// **'Added: {line}'**
  String proposalsAdded(String line);

  /// No description provided for @proposalsRemoved.
  ///
  /// In en, this message translates to:
  /// **'Removed: {line}'**
  String proposalsRemoved(String line);

  /// No description provided for @trainSessions.
  ///
  /// In en, this message translates to:
  /// **'Sessions'**
  String get trainSessions;

  /// No description provided for @trainRangeLabel.
  ///
  /// In en, this message translates to:
  /// **'Date range'**
  String get trainRangeLabel;

  /// No description provided for @trainRangeThisWeek.
  ///
  /// In en, this message translates to:
  /// **'This week'**
  String get trainRangeThisWeek;

  /// No description provided for @trainRangeLastWeek.
  ///
  /// In en, this message translates to:
  /// **'Last week'**
  String get trainRangeLastWeek;

  /// No description provided for @trainRangeThisMonth.
  ///
  /// In en, this message translates to:
  /// **'This month'**
  String get trainRangeThisMonth;

  /// No description provided for @trainRangeLastMonth.
  ///
  /// In en, this message translates to:
  /// **'Last month'**
  String get trainRangeLastMonth;

  /// No description provided for @trainRangeLast90Days.
  ///
  /// In en, this message translates to:
  /// **'Last 90 days'**
  String get trainRangeLast90Days;

  /// No description provided for @trainRangeThisYear.
  ///
  /// In en, this message translates to:
  /// **'This year'**
  String get trainRangeThisYear;

  /// No description provided for @trainRangeAll.
  ///
  /// In en, this message translates to:
  /// **'All'**
  String get trainRangeAll;

  /// No description provided for @trainRangePick.
  ///
  /// In en, this message translates to:
  /// **'Pick dates'**
  String get trainRangePick;

  /// No description provided for @trainSessionsCount.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 session} other{{count} sessions}}'**
  String trainSessionsCount(int count);

  /// No description provided for @trainTime.
  ///
  /// In en, this message translates to:
  /// **'Time'**
  String get trainTime;

  /// No description provided for @trainKcalUnit.
  ///
  /// In en, this message translates to:
  /// **'kcal'**
  String get trainKcalUnit;

  /// No description provided for @trainHoursUnit.
  ///
  /// In en, this message translates to:
  /// **'h'**
  String get trainHoursUnit;

  /// No description provided for @trainMinutesUnit.
  ///
  /// In en, this message translates to:
  /// **'min'**
  String get trainMinutesUnit;

  /// No description provided for @trainWeekOf.
  ///
  /// In en, this message translates to:
  /// **'Week of {date}'**
  String trainWeekOf(String date);

  /// No description provided for @trainWeekTotals.
  ///
  /// In en, this message translates to:
  /// **'{sessions} · {volume} kg'**
  String trainWeekTotals(String sessions, String volume);

  /// No description provided for @trainSessionsEmpty.
  ///
  /// In en, this message translates to:
  /// **'No sessions in this range.'**
  String get trainSessionsEmpty;

  /// No description provided for @trainSessionsEmptyHint.
  ///
  /// In en, this message translates to:
  /// **'Try a wider range, such as This year or All.'**
  String get trainSessionsEmptyHint;

  /// No description provided for @trainUnderWayShort.
  ///
  /// In en, this message translates to:
  /// **'Under way'**
  String get trainUnderWayShort;

  /// No description provided for @trainSessionRowSemantics.
  ///
  /// In en, this message translates to:
  /// **'{session}, {day}, {volume} kg, {change}'**
  String trainSessionRowSemantics(
    String session,
    String day,
    String volume,
    String change,
  );

  /// No description provided for @trainEditSession.
  ///
  /// In en, this message translates to:
  /// **'Edit session'**
  String get trainEditSession;

  /// No description provided for @trainSessionDeleted.
  ///
  /// In en, this message translates to:
  /// **'Session deleted'**
  String get trainSessionDeleted;

  /// No description provided for @trainDeleteSession.
  ///
  /// In en, this message translates to:
  /// **'Delete session'**
  String get trainDeleteSession;

  /// No description provided for @trainDeleteSessionTitle.
  ///
  /// In en, this message translates to:
  /// **'Delete this session?'**
  String get trainDeleteSessionTitle;

  /// No description provided for @trainDeleteSessionBody.
  ///
  /// In en, this message translates to:
  /// **'This deletes the session and its sets for good.'**
  String get trainDeleteSessionBody;

  /// No description provided for @trainSetTitle.
  ///
  /// In en, this message translates to:
  /// **'Set {setNo} · {exercise}'**
  String trainSetTitle(int setNo, String exercise);

  /// No description provided for @trainSetLastTime.
  ///
  /// In en, this message translates to:
  /// **'Last time: {set}'**
  String trainSetLastTime(String set);

  /// No description provided for @trainEditSetSemantics.
  ///
  /// In en, this message translates to:
  /// **'Set {setNo} of {exercise}, {set}. Edit'**
  String trainEditSetSemantics(int setNo, String exercise, String set);

  /// No description provided for @trainSaveSet.
  ///
  /// In en, this message translates to:
  /// **'Save'**
  String get trainSaveSet;

  /// No description provided for @trainDeleteSet.
  ///
  /// In en, this message translates to:
  /// **'Delete set'**
  String get trainDeleteSet;

  /// No description provided for @trainDeleteSetTitle.
  ///
  /// In en, this message translates to:
  /// **'Delete this set?'**
  String get trainDeleteSetTitle;

  /// No description provided for @trainDeleteSetBody.
  ///
  /// In en, this message translates to:
  /// **'The session\'s volume, records and calories are worked out again without it.'**
  String get trainDeleteSetBody;

  /// No description provided for @syncQueuedWaiting.
  ///
  /// In en, this message translates to:
  /// **'Saved on phone · sends when you\'re online'**
  String get syncQueuedWaiting;

  /// No description provided for @syncQueuedBehindQuestion.
  ///
  /// In en, this message translates to:
  /// **'Saved on phone · sends after you answer above'**
  String get syncQueuedBehindQuestion;

  /// No description provided for @syncQueuedSending.
  ///
  /// In en, this message translates to:
  /// **'Sending…'**
  String get syncQueuedSending;

  /// No description provided for @syncQueuedExplain.
  ///
  /// In en, this message translates to:
  /// **'This hasn\'t been sent yet. It\'s saved on this phone and sends by itself when you\'re back online. Then the coach logs it at the time you wrote it.'**
  String get syncQueuedExplain;

  /// No description provided for @syncQueuedRemove.
  ///
  /// In en, this message translates to:
  /// **'Remove it'**
  String get syncQueuedRemove;

  /// No description provided for @syncPillOffline.
  ///
  /// In en, this message translates to:
  /// **'Offline · {count} on phone'**
  String syncPillOffline(int count);

  /// No description provided for @syncPillSyncing.
  ///
  /// In en, this message translates to:
  /// **'Syncing {count}'**
  String syncPillSyncing(int count);

  /// No description provided for @syncPillSynced.
  ///
  /// In en, this message translates to:
  /// **'Synced'**
  String get syncPillSynced;

  /// No description provided for @syncPillSemantics.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 item saved on this phone, waiting to sync} other{{count} items saved on this phone, waiting to sync}}'**
  String syncPillSemantics(int count);

  /// No description provided for @syncSheetTitleOffline.
  ///
  /// In en, this message translates to:
  /// **'You\'re offline'**
  String get syncSheetTitleOffline;

  /// No description provided for @syncSheetTitleSyncing.
  ///
  /// In en, this message translates to:
  /// **'Syncing'**
  String get syncSheetTitleSyncing;

  /// No description provided for @syncSheetAllSynced.
  ///
  /// In en, this message translates to:
  /// **'Everything\'s synced'**
  String get syncSheetAllSynced;

  /// No description provided for @syncSheetExplain.
  ///
  /// In en, this message translates to:
  /// **'Everything here is saved on this phone. It sends by itself when you\'re back online, then the coach works out calories and burns.'**
  String get syncSheetExplain;

  /// No description provided for @syncSheetPhotos.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 photo} other{{count} photos}}'**
  String syncSheetPhotos(int count);

  /// No description provided for @syncSheetWorkout.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 gym session change} other{{count} gym session changes}}'**
  String syncSheetWorkout(int count);

  /// No description provided for @syncSheetWorkoutNote.
  ///
  /// In en, this message translates to:
  /// **'Its start, sets and finish, sent in order'**
  String get syncSheetWorkoutNote;

  /// No description provided for @syncSheetSyncNow.
  ///
  /// In en, this message translates to:
  /// **'Sync now'**
  String get syncSheetSyncNow;

  /// No description provided for @logSynced.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 log synced} other{{count} logs synced}}'**
  String logSynced(int count);

  /// No description provided for @todayWaitingToSync.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 log waiting to sync. Totals update once it\'s in.} other{{count} logs waiting to sync. Totals update once they\'re in.}}'**
  String todayWaitingToSync(int count);

  /// No description provided for @trainSummaryOnPhone.
  ///
  /// In en, this message translates to:
  /// **'Saved on phone. The burn and any records are worked out when you\'re back online.'**
  String get trainSummaryOnPhone;

  /// No description provided for @trainKcalWhenOnline.
  ///
  /// In en, this message translates to:
  /// **'When online'**
  String get trainKcalWhenOnline;

  /// Label of the coach's review card on a finished session's summary (FR-COACH-03).
  ///
  /// In en, this message translates to:
  /// **'Coach\'s review'**
  String get trainCoachReview;

  /// No description provided for @trainReviewWhenOnline.
  ///
  /// In en, this message translates to:
  /// **'Your coach reviews this session once it\'s back online.'**
  String get trainReviewWhenOnline;

  /// Button on an older session's summary with no review yet: asks the coach to write one.
  ///
  /// In en, this message translates to:
  /// **'Ask your coach to review it'**
  String get trainReviewAsk;

  /// Settings section for the connection health check (FR-SET-05).
  ///
  /// In en, this message translates to:
  /// **'Connection'**
  String get settingsConnection;

  /// No description provided for @healthTitle.
  ///
  /// In en, this message translates to:
  /// **'Connection health'**
  String get healthTitle;

  /// No description provided for @healthSettingsSubtitle.
  ///
  /// In en, this message translates to:
  /// **'Check the server, AI and sync'**
  String get healthSettingsSubtitle;

  /// No description provided for @healthSettingsLast.
  ///
  /// In en, this message translates to:
  /// **'{summary} · checked {time}'**
  String healthSettingsLast(String summary, String time);

  /// No description provided for @healthSectionPhone.
  ///
  /// In en, this message translates to:
  /// **'Phone and server'**
  String get healthSectionPhone;

  /// No description provided for @healthSectionServer.
  ///
  /// In en, this message translates to:
  /// **'Behind the server'**
  String get healthSectionServer;

  /// No description provided for @healthSectionAi.
  ///
  /// In en, this message translates to:
  /// **'AI helpers'**
  String get healthSectionAi;

  /// No description provided for @healthSectionDevice.
  ///
  /// In en, this message translates to:
  /// **'Device data'**
  String get healthSectionDevice;

  /// No description provided for @healthHeroWorking.
  ///
  /// In en, this message translates to:
  /// **'Everything\'s working'**
  String get healthHeroWorking;

  /// No description provided for @healthHeroAttention.
  ///
  /// In en, this message translates to:
  /// **'Something needs attention'**
  String get healthHeroAttention;

  /// No description provided for @healthHeroDown.
  ///
  /// In en, this message translates to:
  /// **'Something isn\'t working'**
  String get healthHeroDown;

  /// No description provided for @healthHeroOffline.
  ///
  /// In en, this message translates to:
  /// **'You\'re offline'**
  String get healthHeroOffline;

  /// No description provided for @healthHeroChecking.
  ///
  /// In en, this message translates to:
  /// **'Checking…'**
  String get healthHeroChecking;

  /// No description provided for @healthCheckedAt.
  ///
  /// In en, this message translates to:
  /// **'Checked {time}'**
  String healthCheckedAt(String time);

  /// No description provided for @healthCheckedAtPing.
  ///
  /// In en, this message translates to:
  /// **'Checked {time} · server {ms} ms'**
  String healthCheckedAtPing(String time, int ms);

  /// No description provided for @healthCheckAgain.
  ///
  /// In en, this message translates to:
  /// **'Check again'**
  String get healthCheckAgain;

  /// No description provided for @healthChecking.
  ///
  /// In en, this message translates to:
  /// **'Checking…'**
  String get healthChecking;

  /// No description provided for @healthStatusWorking.
  ///
  /// In en, this message translates to:
  /// **'Working'**
  String get healthStatusWorking;

  /// No description provided for @healthStatusSlow.
  ///
  /// In en, this message translates to:
  /// **'Slow'**
  String get healthStatusSlow;

  /// No description provided for @healthStatusAttention.
  ///
  /// In en, this message translates to:
  /// **'Needs attention'**
  String get healthStatusAttention;

  /// No description provided for @healthStatusDown.
  ///
  /// In en, this message translates to:
  /// **'Not working'**
  String get healthStatusDown;

  /// No description provided for @healthStatusOff.
  ///
  /// In en, this message translates to:
  /// **'Off'**
  String get healthStatusOff;

  /// No description provided for @healthStatusOffline.
  ///
  /// In en, this message translates to:
  /// **'Offline'**
  String get healthStatusOffline;

  /// No description provided for @healthStatusUnknown.
  ///
  /// In en, this message translates to:
  /// **'Not checked'**
  String get healthStatusUnknown;

  /// No description provided for @healthStatusChecking.
  ///
  /// In en, this message translates to:
  /// **'Checking'**
  String get healthStatusChecking;

  /// No description provided for @healthAtTime.
  ///
  /// In en, this message translates to:
  /// **'at {time}'**
  String healthAtTime(String time);

  /// No description provided for @healthOnDay.
  ///
  /// In en, this message translates to:
  /// **'on {day} at {time}'**
  String healthOnDay(String day, String time);

  /// No description provided for @healthConnection.
  ///
  /// In en, this message translates to:
  /// **'Connection'**
  String get healthConnection;

  /// No description provided for @healthSignIn.
  ///
  /// In en, this message translates to:
  /// **'Sign-in'**
  String get healthSignIn;

  /// No description provided for @healthDatabase.
  ///
  /// In en, this message translates to:
  /// **'Database'**
  String get healthDatabase;

  /// No description provided for @healthEncryption.
  ///
  /// In en, this message translates to:
  /// **'Data encryption'**
  String get healthEncryption;

  /// No description provided for @healthAiService.
  ///
  /// In en, this message translates to:
  /// **'AI service'**
  String get healthAiService;

  /// No description provided for @healthCoach.
  ///
  /// In en, this message translates to:
  /// **'Coach'**
  String get healthCoach;

  /// No description provided for @healthNutritionist.
  ///
  /// In en, this message translates to:
  /// **'Nutritionist'**
  String get healthNutritionist;

  /// No description provided for @healthLogAssistant.
  ///
  /// In en, this message translates to:
  /// **'Log assistant'**
  String get healthLogAssistant;

  /// No description provided for @healthAiBudget.
  ///
  /// In en, this message translates to:
  /// **'AI budget'**
  String get healthAiBudget;

  /// No description provided for @healthHealthConnect.
  ///
  /// In en, this message translates to:
  /// **'Health Connect'**
  String get healthHealthConnect;

  /// No description provided for @healthBackgroundSync.
  ///
  /// In en, this message translates to:
  /// **'Background sync'**
  String get healthBackgroundSync;

  /// No description provided for @healthSavedOnPhone.
  ///
  /// In en, this message translates to:
  /// **'Saved on phone'**
  String get healthSavedOnPhone;

  /// No description provided for @healthBackOnline.
  ///
  /// In en, this message translates to:
  /// **'Checked when you\'re back online.'**
  String get healthBackOnline;

  /// No description provided for @healthNoAnswer.
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t be checked, because the server didn\'t answer.'**
  String get healthNoAnswer;

  /// No description provided for @healthDatabaseNeeded.
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t be checked, because the database isn\'t working.'**
  String get healthDatabaseNeeded;

  /// No description provided for @healthTryLater.
  ///
  /// In en, this message translates to:
  /// **'This is on the server\'s side, so there\'s nothing to change on your phone. Try again in a few minutes.'**
  String get healthTryLater;

  /// No description provided for @healthServerSetup.
  ///
  /// In en, this message translates to:
  /// **'This needs fixing in the server\'s setup, not on your phone.'**
  String get healthServerSetup;

  /// No description provided for @healthConnectionOk.
  ///
  /// In en, this message translates to:
  /// **'Your phone reaches Relentless in {ms} ms.'**
  String healthConnectionOk(int ms);

  /// No description provided for @healthConnectionWokeUp.
  ///
  /// In en, this message translates to:
  /// **'Your phone reaches Relentless in {ms} ms. The server was asleep and took {seconds} s to wake up, which is normal after a quiet spell.'**
  String healthConnectionWokeUp(int ms, String seconds);

  /// No description provided for @healthConnectionSlow.
  ///
  /// In en, this message translates to:
  /// **'Your phone reaches Relentless, but slowly: {ms} ms. Screens will take longer to load.'**
  String healthConnectionSlow(int ms);

  /// No description provided for @healthConnectionSlowTodo.
  ///
  /// In en, this message translates to:
  /// **'A stronger Wi-Fi or mobile signal helps.'**
  String get healthConnectionSlowTodo;

  /// No description provided for @healthConnectionOffline.
  ///
  /// In en, this message translates to:
  /// **'Your phone can\'t reach Relentless right now.'**
  String get healthConnectionOffline;

  /// No description provided for @healthConnectionOfflineTodo.
  ///
  /// In en, this message translates to:
  /// **'Check Wi-Fi or mobile data. What you log is saved on your phone and sends when you\'re back online.'**
  String get healthConnectionOfflineTodo;

  /// No description provided for @healthConnectionTrouble.
  ///
  /// In en, this message translates to:
  /// **'Your phone is online, but Relentless didn\'t answer properly.'**
  String get healthConnectionTrouble;

  /// No description provided for @healthConnectionTroubleTodo.
  ///
  /// In en, this message translates to:
  /// **'It\'s usually back within a few minutes. What you log is saved on your phone meanwhile.'**
  String get healthConnectionTroubleTodo;

  /// No description provided for @healthSignInOk.
  ///
  /// In en, this message translates to:
  /// **'You\'re signed in, so your data loads and saves.'**
  String get healthSignInOk;

  /// No description provided for @healthSignInOut.
  ///
  /// In en, this message translates to:
  /// **'Your sign-in has run out, so nothing can load or save.'**
  String get healthSignInOut;

  /// No description provided for @healthSignInOutTodo.
  ///
  /// In en, this message translates to:
  /// **'Sign in again.'**
  String get healthSignInOutTodo;

  /// Connection health, database working, without advanced tools: no timing.
  ///
  /// In en, this message translates to:
  /// **'Where everything you log is kept.'**
  String get healthDatabaseOkPlain;

  /// No description provided for @healthDatabaseSlowPlain.
  ///
  /// In en, this message translates to:
  /// **'Where everything you log is kept. It\'s answering slowly, so screens may take longer to load.'**
  String get healthDatabaseSlowPlain;

  /// No description provided for @healthHelperSlowPlain.
  ///
  /// In en, this message translates to:
  /// **'{role} It\'s answering slowly.'**
  String healthHelperSlowPlain(String role);

  /// No description provided for @healthDatabaseOk.
  ///
  /// In en, this message translates to:
  /// **'Where everything you log is kept. It answered in {ms} ms.'**
  String healthDatabaseOk(int ms);

  /// No description provided for @healthDatabaseSlow.
  ///
  /// In en, this message translates to:
  /// **'Where everything you log is kept. It\'s answering slowly ({ms} ms), so screens may take longer to load.'**
  String healthDatabaseSlow(int ms);

  /// No description provided for @healthDatabaseDown.
  ///
  /// In en, this message translates to:
  /// **'Where everything you log is kept. It isn\'t answering, so your data can\'t load or save on the server.'**
  String get healthDatabaseDown;

  /// No description provided for @healthEncryptionOk.
  ///
  /// In en, this message translates to:
  /// **'Sensitive health notes are encrypted with a key held by Google Cloud. It answered in {ms} ms.'**
  String healthEncryptionOk(int ms);

  /// No description provided for @healthEncryptionSlow.
  ///
  /// In en, this message translates to:
  /// **'Sensitive health notes are encrypted with a key held by Google Cloud. It\'s answering slowly ({ms} ms).'**
  String healthEncryptionSlow(int ms);

  /// No description provided for @healthEncryptionDown.
  ///
  /// In en, this message translates to:
  /// **'Sensitive health notes can\'t be encrypted or read right now, so screens that show them may fail.'**
  String get healthEncryptionDown;

  /// No description provided for @healthEncryptionMissing.
  ///
  /// In en, this message translates to:
  /// **'The server has no encryption key set, so sensitive health notes can\'t be saved.'**
  String get healthEncryptionMissing;

  /// No description provided for @healthAiServiceOk.
  ///
  /// In en, this message translates to:
  /// **'Anthropic, which runs the AI behind your coach, answered in {ms} ms.'**
  String healthAiServiceOk(int ms);

  /// No description provided for @healthAiServiceSlow.
  ///
  /// In en, this message translates to:
  /// **'Anthropic is answering slowly ({ms} ms), so AI replies may take longer.'**
  String healthAiServiceSlow(int ms);

  /// No description provided for @healthAiServiceMissing.
  ///
  /// In en, this message translates to:
  /// **'The server has no Anthropic key, so AI features can\'t run. Logging still works.'**
  String get healthAiServiceMissing;

  /// No description provided for @healthAiServiceKeyRejected.
  ///
  /// In en, this message translates to:
  /// **'Anthropic refused the server\'s key, so AI features can\'t run. Logging still works.'**
  String get healthAiServiceKeyRejected;

  /// No description provided for @healthAiServiceKeyRejectedTodo.
  ///
  /// In en, this message translates to:
  /// **'The key needs replacing in the server\'s setup.'**
  String get healthAiServiceKeyRejectedTodo;

  /// No description provided for @healthAiServiceUnreachable.
  ///
  /// In en, this message translates to:
  /// **'Anthropic isn\'t answering, so AI features can\'t run right now. Logging still works.'**
  String get healthAiServiceUnreachable;

  /// No description provided for @healthAiServiceBusy.
  ///
  /// In en, this message translates to:
  /// **'Anthropic is busy right now, so AI replies may be slow or fail.'**
  String get healthAiServiceBusy;

  /// No description provided for @healthAiServiceFailed.
  ///
  /// In en, this message translates to:
  /// **'Anthropic answered with an error, so AI features may fail.'**
  String get healthAiServiceFailed;

  /// No description provided for @healthCoachRole.
  ///
  /// In en, this message translates to:
  /// **'Your daily briefing, reviews and answers.'**
  String get healthCoachRole;

  /// No description provided for @healthNutritionistRole.
  ///
  /// In en, this message translates to:
  /// **'Calories and macros for what you eat and drink.'**
  String get healthNutritionistRole;

  /// No description provided for @healthLogAssistantRole.
  ///
  /// In en, this message translates to:
  /// **'Reads what you type, say or photograph in Log.'**
  String get healthLogAssistantRole;

  /// No description provided for @healthHelperOk.
  ///
  /// In en, this message translates to:
  /// **'{role} Uses {model}, which answered in {ms} ms.'**
  String healthHelperOk(String role, String model, int ms);

  /// No description provided for @healthHelperSlow.
  ///
  /// In en, this message translates to:
  /// **'{role} Uses {model}, which is answering slowly.'**
  String healthHelperSlow(String role, String model);

  /// No description provided for @healthHelperOff.
  ///
  /// In en, this message translates to:
  /// **'{role} Turned off in its AI settings.'**
  String healthHelperOff(String role);

  /// No description provided for @healthHelperNoConsent.
  ///
  /// In en, this message translates to:
  /// **'{role} Off, because you withdrew consent to AI processing. Logging and charts still work.'**
  String healthHelperNoConsent(String role);

  /// No description provided for @healthHelperPaused.
  ///
  /// In en, this message translates to:
  /// **'{role} Paused: this month\'s AI budget is used up. It starts again on {date}.'**
  String healthHelperPaused(String role, String date);

  /// No description provided for @healthHelperNoModel.
  ///
  /// In en, this message translates to:
  /// **'{role} Its model, {model}, isn\'t available from Anthropic.'**
  String healthHelperNoModel(String role, String model);

  /// No description provided for @healthHelperNoModelTodo.
  ///
  /// In en, this message translates to:
  /// **'The model this helper uses needs changing in the server\'s setup.'**
  String get healthHelperNoModelTodo;

  /// No description provided for @healthHelperBusy.
  ///
  /// In en, this message translates to:
  /// **'{role} Anthropic is busy, so replies may be slow or fail.'**
  String healthHelperBusy(String role);

  /// No description provided for @healthHelperCantRun.
  ///
  /// In en, this message translates to:
  /// **'{role} Can\'t run right now. See AI service above.'**
  String healthHelperCantRun(String role);

  /// No description provided for @healthBudgetOk.
  ///
  /// In en, this message translates to:
  /// **'{percent}% of this month\'s AI budget used.'**
  String healthBudgetOk(int percent);

  /// No description provided for @healthBudgetWarning.
  ///
  /// In en, this message translates to:
  /// **'{percent}% of this month\'s AI budget used. AI features pause at 100% until {date}.'**
  String healthBudgetWarning(int percent, String date);

  /// No description provided for @healthBudgetPaused.
  ///
  /// In en, this message translates to:
  /// **'This month\'s AI budget is used up, so AI features are paused until {date}. Logging and charts still work.'**
  String healthBudgetPaused(String date);

  /// No description provided for @healthBudgetPausedTodo.
  ///
  /// In en, this message translates to:
  /// **'Raise the budget in Usage to carry on now.'**
  String get healthBudgetPausedTodo;

  /// No description provided for @healthBudgetNoConsent.
  ///
  /// In en, this message translates to:
  /// **'Off, because you withdrew consent to AI processing.'**
  String get healthBudgetNoConsent;

  /// No description provided for @healthHcOk.
  ///
  /// In en, this message translates to:
  /// **'Connected, and allowed to read in the background.'**
  String get healthHcOk;

  /// No description provided for @healthHcNoBackground.
  ///
  /// In en, this message translates to:
  /// **'Connected, but not allowed to read in the background, so data only comes in when you open the app.'**
  String get healthHcNoBackground;

  /// No description provided for @healthHcNoBackgroundOk.
  ///
  /// In en, this message translates to:
  /// **'Connected. Data comes in when you open the app, since background reading is off.'**
  String get healthHcNoBackgroundOk;

  /// No description provided for @healthHcNotConnected.
  ///
  /// In en, this message translates to:
  /// **'Not connected. Connect it to bring in steps, sleep, heart rate and workouts from your watch and phone.'**
  String get healthHcNotConnected;

  /// No description provided for @healthHcNotInstalled.
  ///
  /// In en, this message translates to:
  /// **'Health Connect isn\'t on this phone, so watch and phone data can\'t come in.'**
  String get healthHcNotInstalled;

  /// No description provided for @healthHcNeedsUpdate.
  ///
  /// In en, this message translates to:
  /// **'Health Connect needs an update before it can share data.'**
  String get healthHcNeedsUpdate;

  /// No description provided for @healthHcUnknown.
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t ask Health Connect on this phone.'**
  String get healthHcUnknown;

  /// No description provided for @healthSyncOk.
  ///
  /// In en, this message translates to:
  /// **'The last sync reached the server {when}.'**
  String healthSyncOk(String when);

  /// No description provided for @healthSyncNeedsHc.
  ///
  /// In en, this message translates to:
  /// **'Starts once Health Connect is connected.'**
  String get healthSyncNeedsHc;

  /// No description provided for @healthSyncNever.
  ///
  /// In en, this message translates to:
  /// **'Health Connect is connected, but nothing has reached the server yet.'**
  String get healthSyncNever;

  /// No description provided for @healthSyncLate.
  ///
  /// In en, this message translates to:
  /// **'The last sync reached the server {when}. Android may be holding background sync back to save battery.'**
  String healthSyncLate(String when);

  /// No description provided for @healthSyncLateTodo.
  ///
  /// In en, this message translates to:
  /// **'Open the app now and then, or let Relentless run in the background in Android\'s battery settings.'**
  String get healthSyncLateTodo;

  /// No description provided for @healthSyncError.
  ///
  /// In en, this message translates to:
  /// **'Some data failed to read on the last sync, {when}.'**
  String healthSyncError(String when);

  /// No description provided for @healthSyncErrorTodo.
  ///
  /// In en, this message translates to:
  /// **'Health Connect\'s screen shows which data, and why.'**
  String get healthSyncErrorTodo;

  /// No description provided for @healthSyncStale.
  ///
  /// In en, this message translates to:
  /// **'Syncs arrive, but some data hasn\'t come in lately, for example when the watch hasn\'t synced to the phone.'**
  String get healthSyncStale;

  /// No description provided for @healthSyncStaleTodo.
  ///
  /// In en, this message translates to:
  /// **'If you\'ve stopped using a device, ignore its data until it\'s back.'**
  String get healthSyncStaleTodo;

  /// No description provided for @healthSyncIgnoring.
  ///
  /// In en, this message translates to:
  /// **'Ignoring {types} until they\'re back.'**
  String healthSyncIgnoring(String types);

  /// No description provided for @healthWaitingNone.
  ///
  /// In en, this message translates to:
  /// **'Nothing waiting. Everything you\'ve logged has reached the server.'**
  String get healthWaitingNone;

  /// No description provided for @healthWaitingOnline.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 item is waiting to send.} other{{count} items are waiting to send.}}'**
  String healthWaitingOnline(int count);

  /// No description provided for @healthWaitingOffline.
  ///
  /// In en, this message translates to:
  /// **'{count} on phone · sends when you\'re online.'**
  String healthWaitingOffline(int count);

  /// No description provided for @healthActionConnect.
  ///
  /// In en, this message translates to:
  /// **'Connect'**
  String get healthActionConnect;

  /// No description provided for @healthActionSetUp.
  ///
  /// In en, this message translates to:
  /// **'Set up'**
  String get healthActionSetUp;

  /// No description provided for @healthActionOpenUsage.
  ///
  /// In en, this message translates to:
  /// **'Open Usage'**
  String get healthActionOpenUsage;

  /// No description provided for @healthActionReviewConsent.
  ///
  /// In en, this message translates to:
  /// **'Review consent'**
  String get healthActionReviewConsent;

  /// No description provided for @healthActionSyncNow.
  ///
  /// In en, this message translates to:
  /// **'Sync now'**
  String get healthActionSyncNow;

  /// No description provided for @healthActionSeeWhich.
  ///
  /// In en, this message translates to:
  /// **'See which'**
  String get healthActionSeeWhich;

  /// No description provided for @healthActionSignIn.
  ///
  /// In en, this message translates to:
  /// **'Sign in'**
  String get healthActionSignIn;

  /// No description provided for @healthActionIgnore.
  ///
  /// In en, this message translates to:
  /// **'Ignore until it\'s back'**
  String get healthActionIgnore;

  /// No description provided for @healthActionDontWarn.
  ///
  /// In en, this message translates to:
  /// **'Don\'t warn me'**
  String get healthActionDontWarn;

  /// No description provided for @healthActionWarnAgain.
  ///
  /// In en, this message translates to:
  /// **'Warn me again'**
  String get healthActionWarnAgain;

  /// No description provided for @bodyPhotosTitle.
  ///
  /// In en, this message translates to:
  /// **'Body photos'**
  String get bodyPhotosTitle;

  /// No description provided for @bodyPhotosIntro.
  ///
  /// In en, this message translates to:
  /// **'A front and side photo every few weeks shows what the scale and the logs can\'t. Only your body\'s outline and shape are kept, in grey, with no face or background.'**
  String get bodyPhotosIntro;

  /// No description provided for @bodyPhotoTakePair.
  ///
  /// In en, this message translates to:
  /// **'Take front and side'**
  String get bodyPhotoTakePair;

  /// No description provided for @bodyPhotoFromGallery.
  ///
  /// In en, this message translates to:
  /// **'From your gallery'**
  String get bodyPhotoFromGallery;

  /// No description provided for @bodyPhotoHowTo.
  ///
  /// In en, this message translates to:
  /// **'How to'**
  String get bodyPhotoHowTo;

  /// No description provided for @bodyPhotoPose.
  ///
  /// In en, this message translates to:
  /// **'Pose'**
  String get bodyPhotoPose;

  /// No description provided for @bodyPhotoPoseFront.
  ///
  /// In en, this message translates to:
  /// **'Front'**
  String get bodyPhotoPoseFront;

  /// No description provided for @bodyPhotoPoseSide.
  ///
  /// In en, this message translates to:
  /// **'Side'**
  String get bodyPhotoPoseSide;

  /// No description provided for @bodyPhotoPoseBack.
  ///
  /// In en, this message translates to:
  /// **'Back'**
  String get bodyPhotoPoseBack;

  /// No description provided for @bodyPhotoNoneYet.
  ///
  /// In en, this message translates to:
  /// **'No {pose} photos yet.'**
  String bodyPhotoNoneYet(String pose);

  /// No description provided for @bodyPhotoCount.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 photo} other{{count} photos}}'**
  String bodyPhotoCount(int count);

  /// No description provided for @bodyPhotoCompare.
  ///
  /// In en, this message translates to:
  /// **'Compare'**
  String get bodyPhotoCompare;

  /// No description provided for @bodyPhotoPickTwo.
  ///
  /// In en, this message translates to:
  /// **'Choose two photos to compare.'**
  String get bodyPhotoPickTwo;

  /// No description provided for @bodyPhotoWithdrawTitle.
  ///
  /// In en, this message translates to:
  /// **'Stop body photos'**
  String get bodyPhotoWithdrawTitle;

  /// No description provided for @bodyPhotoWithdrawBody.
  ///
  /// In en, this message translates to:
  /// **'This erases every body photo for good, with its figures. It can\'t be undone.'**
  String get bodyPhotoWithdrawBody;

  /// No description provided for @bodyPhotoWithdrawConfirm.
  ///
  /// In en, this message translates to:
  /// **'Erase them all'**
  String get bodyPhotoWithdrawConfirm;

  /// No description provided for @bodyPhotoWithdrawn.
  ///
  /// In en, this message translates to:
  /// **'Body photos are off, and every photo is erased.'**
  String get bodyPhotoWithdrawn;

  /// No description provided for @bodyPhotoConsentTitle.
  ///
  /// In en, this message translates to:
  /// **'Before your first body photo'**
  String get bodyPhotoConsentTitle;

  /// No description provided for @bodyPhotoConsentWhy.
  ///
  /// In en, this message translates to:
  /// **'Photos are the reality check: when the logs and the scale disagree with how your body is changing, your coach can tell.'**
  String get bodyPhotoConsentWhy;

  /// No description provided for @bodyPhotoConsentKept.
  ///
  /// In en, this message translates to:
  /// **'What\'s kept: your body\'s outline, shape, tone and definition, in grey. The background, your face and head, colour and fine detail such as moles and marks are removed.'**
  String get bodyPhotoConsentKept;

  /// No description provided for @bodyPhotoConsentOriginal.
  ///
  /// In en, this message translates to:
  /// **'Your original photo is processed in memory on our server and discarded straight away. It\'s never stored, and never sent to anyone else.'**
  String get bodyPhotoConsentOriginal;

  /// No description provided for @bodyPhotoConsentClaude.
  ///
  /// In en, this message translates to:
  /// **'Claude checks the processed photo, never the original, for things that make photos hard to compare, like loose clothing. Your coach can look at processed photos while you allow it in Settings.'**
  String get bodyPhotoConsentClaude;

  /// No description provided for @bodyPhotoConsentStored.
  ///
  /// In en, this message translates to:
  /// **'Processed photos and their figures are encrypted. They\'re hidden from screenshots and never saved to your phone.'**
  String get bodyPhotoConsentStored;

  /// No description provided for @bodyPhotoConsentTattoos.
  ///
  /// In en, this message translates to:
  /// **'Heavily inked tattoos can still show faintly as shading.'**
  String get bodyPhotoConsentTattoos;

  /// No description provided for @bodyPhotoConsentWithdraw.
  ///
  /// In en, this message translates to:
  /// **'You can stop at any time from Body photos. That erases every photo for good.'**
  String get bodyPhotoConsentWithdraw;

  /// No description provided for @bodyPhotoConsentAgree.
  ///
  /// In en, this message translates to:
  /// **'Agree and continue'**
  String get bodyPhotoConsentAgree;

  /// No description provided for @bodyPhotoConsentNotNow.
  ///
  /// In en, this message translates to:
  /// **'Not now'**
  String get bodyPhotoConsentNotNow;

  /// No description provided for @bodyPhotoClose.
  ///
  /// In en, this message translates to:
  /// **'Close'**
  String get bodyPhotoClose;

  /// No description provided for @bodyPhotoSwitchCamera.
  ///
  /// In en, this message translates to:
  /// **'Switch camera'**
  String get bodyPhotoSwitchCamera;

  /// No description provided for @bodyPhotoTimer.
  ///
  /// In en, this message translates to:
  /// **'Timer'**
  String get bodyPhotoTimer;

  /// No description provided for @bodyPhotoTimerOff.
  ///
  /// In en, this message translates to:
  /// **'No timer'**
  String get bodyPhotoTimerOff;

  /// No description provided for @bodyPhotoTimerSeconds.
  ///
  /// In en, this message translates to:
  /// **'{seconds} s'**
  String bodyPhotoTimerSeconds(int seconds);

  /// No description provided for @bodyPhotoTake.
  ///
  /// In en, this message translates to:
  /// **'Take photo'**
  String get bodyPhotoTake;

  /// No description provided for @bodyPhotoCancelTimer.
  ///
  /// In en, this message translates to:
  /// **'Stop the timer'**
  String get bodyPhotoCancelTimer;

  /// No description provided for @bodyPhotoNowTheSide.
  ///
  /// In en, this message translates to:
  /// **'Now the side'**
  String get bodyPhotoNowTheSide;

  /// No description provided for @bodyPhotoProcessing.
  ///
  /// In en, this message translates to:
  /// **'Processing your photo…'**
  String get bodyPhotoProcessing;

  /// No description provided for @bodyPhotoCantUse.
  ///
  /// In en, this message translates to:
  /// **'This photo can\'t be used'**
  String get bodyPhotoCantUse;

  /// No description provided for @bodyPhotoTryAgain.
  ///
  /// In en, this message translates to:
  /// **'Try again'**
  String get bodyPhotoTryAgain;

  /// No description provided for @bodyPhotoOk.
  ///
  /// In en, this message translates to:
  /// **'OK'**
  String get bodyPhotoOk;

  /// No description provided for @bodyPhotoCameraPermission.
  ///
  /// In en, this message translates to:
  /// **'Relentless needs the camera for body photos. Allow it in your phone\'s settings, or choose a photo from your gallery.'**
  String get bodyPhotoCameraPermission;

  /// No description provided for @bodyPhotoCameraFailed.
  ///
  /// In en, this message translates to:
  /// **'The camera couldn\'t be opened. Try again, or choose a photo from your gallery.'**
  String get bodyPhotoCameraFailed;

  /// No description provided for @bodyPhotoNotAnImage.
  ///
  /// In en, this message translates to:
  /// **'That file isn\'t a photo.'**
  String get bodyPhotoNotAnImage;

  /// No description provided for @bodyPhotoWhichPose.
  ///
  /// In en, this message translates to:
  /// **'Which pose is it?'**
  String get bodyPhotoWhichPose;

  /// No description provided for @bodyPhotoUseThis.
  ///
  /// In en, this message translates to:
  /// **'Use this photo'**
  String get bodyPhotoUseThis;

  /// No description provided for @bodyPhotoGuideTitle.
  ///
  /// In en, this message translates to:
  /// **'Keeping photos comparable'**
  String get bodyPhotoGuideTitle;

  /// No description provided for @bodyPhotoGuideDistance.
  ///
  /// In en, this message translates to:
  /// **'Prop the phone upright at about waist height, 2.5 to 3 m away, and use the timer.'**
  String get bodyPhotoGuideDistance;

  /// No description provided for @bodyPhotoGuideSame.
  ///
  /// In en, this message translates to:
  /// **'Use the same place and light each time.'**
  String get bodyPhotoGuideSame;

  /// No description provided for @bodyPhotoGuideClothing.
  ///
  /// In en, this message translates to:
  /// **'Wear fitted clothing, such as underwear or swimwear.'**
  String get bodyPhotoGuideClothing;

  /// No description provided for @bodyPhotoGuideFacing.
  ///
  /// In en, this message translates to:
  /// **'Stand inside the outline: arms a little away from your body, feet hip-width apart.'**
  String get bodyPhotoGuideFacing;

  /// No description provided for @bodyPhotoGuideSide.
  ///
  /// In en, this message translates to:
  /// **'Side on, with your hands on your head so your arms stay clear of your waist.'**
  String get bodyPhotoGuideSide;

  /// No description provided for @bodyPhotoGuideBreath.
  ///
  /// In en, this message translates to:
  /// **'Relax and take the photo after a normal breath out. Don\'t hold your stomach in.'**
  String get bodyPhotoGuideBreath;

  /// No description provided for @bodyPhotoBatchTitle.
  ///
  /// In en, this message translates to:
  /// **'Adding photos'**
  String get bodyPhotoBatchTitle;

  /// No description provided for @bodyPhotoBatchIntro.
  ///
  /// In en, this message translates to:
  /// **'Each photo is processed on our server, its pose found, then saved. Originals aren\'t kept.'**
  String get bodyPhotoBatchIntro;

  /// No description provided for @bodyPhotoBatchProgress.
  ///
  /// In en, this message translates to:
  /// **'{current} of {total}'**
  String bodyPhotoBatchProgress(int current, int total);

  /// No description provided for @bodyPhotoBatchSummary.
  ///
  /// In en, this message translates to:
  /// **'{added, plural, =1{1 added} other{{added} added}}, {notAdded} not added.'**
  String bodyPhotoBatchSummary(int added, int notAdded);

  /// No description provided for @bodyPhotoBatchWaiting.
  ///
  /// In en, this message translates to:
  /// **'Waiting'**
  String get bodyPhotoBatchWaiting;

  /// No description provided for @bodyPhotoBatchFinding.
  ///
  /// In en, this message translates to:
  /// **'Finding your pose…'**
  String get bodyPhotoBatchFinding;

  /// No description provided for @bodyPhotoBatchAdded.
  ///
  /// In en, this message translates to:
  /// **'Added'**
  String get bodyPhotoBatchAdded;

  /// No description provided for @bodyPhotoBatchAddedAs.
  ///
  /// In en, this message translates to:
  /// **'{pose} · {day}'**
  String bodyPhotoBatchAddedAs(String pose, String day);

  /// No description provided for @bodyPhotoBatchRemoved.
  ///
  /// In en, this message translates to:
  /// **'Removed'**
  String get bodyPhotoBatchRemoved;

  /// No description provided for @bodyPhotoBatchRemove.
  ///
  /// In en, this message translates to:
  /// **'Remove'**
  String get bodyPhotoBatchRemove;

  /// No description provided for @bodyPhotoBatchNotAdded.
  ///
  /// In en, this message translates to:
  /// **'Not added'**
  String get bodyPhotoBatchNotAdded;

  /// No description provided for @bodyPhotoBatchChoosePose.
  ///
  /// In en, this message translates to:
  /// **'Add with a pose'**
  String get bodyPhotoBatchChoosePose;

  /// No description provided for @bodyPhotoBatchDone.
  ///
  /// In en, this message translates to:
  /// **'Done'**
  String get bodyPhotoBatchDone;

  /// No description provided for @bodyPhotoSaved.
  ///
  /// In en, this message translates to:
  /// **'{pose} photo saved.'**
  String bodyPhotoSaved(String pose);

  /// No description provided for @bodyPhotoResultTitle.
  ///
  /// In en, this message translates to:
  /// **'{pose} photo'**
  String bodyPhotoResultTitle(String pose);

  /// No description provided for @bodyPhotoProcessedLabel.
  ///
  /// In en, this message translates to:
  /// **'Your processed photo'**
  String get bodyPhotoProcessedLabel;

  /// No description provided for @bodyPhotoKeptNote.
  ///
  /// In en, this message translates to:
  /// **'This is all that\'s kept. The original is already discarded.'**
  String get bodyPhotoKeptNote;

  /// No description provided for @bodyPhotoProblemsTitle.
  ///
  /// In en, this message translates to:
  /// **'Harder to compare'**
  String get bodyPhotoProblemsTitle;

  /// No description provided for @bodyPhotoSinceLast.
  ///
  /// In en, this message translates to:
  /// **'Since the last photo'**
  String get bodyPhotoSinceLast;

  /// No description provided for @bodyPhotoFigures.
  ///
  /// In en, this message translates to:
  /// **'Figures, as a share of your height'**
  String get bodyPhotoFigures;

  /// No description provided for @bodyPhotoChangeDate.
  ///
  /// In en, this message translates to:
  /// **'Change date'**
  String get bodyPhotoChangeDate;

  /// No description provided for @bodyPhotoNote.
  ///
  /// In en, this message translates to:
  /// **'Note'**
  String get bodyPhotoNote;

  /// No description provided for @bodyPhotoSave.
  ///
  /// In en, this message translates to:
  /// **'Save'**
  String get bodyPhotoSave;

  /// No description provided for @bodyPhotoSaveAnyway.
  ///
  /// In en, this message translates to:
  /// **'Save anyway'**
  String get bodyPhotoSaveAnyway;

  /// No description provided for @bodyPhotoRetake.
  ///
  /// In en, this message translates to:
  /// **'Retake'**
  String get bodyPhotoRetake;

  /// No description provided for @bodyPhotoTitle.
  ///
  /// In en, this message translates to:
  /// **'{pose}, {day}'**
  String bodyPhotoTitle(String pose, String day);

  /// No description provided for @bodyPhotoImageLabel.
  ///
  /// In en, this message translates to:
  /// **'{pose} body photo, {day}'**
  String bodyPhotoImageLabel(String pose, String day);

  /// No description provided for @bodyPhotoErased.
  ///
  /// In en, this message translates to:
  /// **'Erased'**
  String get bodyPhotoErased;

  /// No description provided for @bodyPhotoEdit.
  ///
  /// In en, this message translates to:
  /// **'Edit'**
  String get bodyPhotoEdit;

  /// No description provided for @bodyPhotoEdited.
  ///
  /// In en, this message translates to:
  /// **'Photo updated.'**
  String get bodyPhotoEdited;

  /// No description provided for @bodyPhotoDelete.
  ///
  /// In en, this message translates to:
  /// **'Delete'**
  String get bodyPhotoDelete;

  /// No description provided for @bodyPhotoDeleted.
  ///
  /// In en, this message translates to:
  /// **'Photo deleted.'**
  String get bodyPhotoDeleted;

  /// No description provided for @bodyPhotoDeletedNote.
  ///
  /// In en, this message translates to:
  /// **'Deleted. Its image is erased for good after 30 days unless you restore it.'**
  String get bodyPhotoDeletedNote;

  /// No description provided for @bodyPhotoRestore.
  ///
  /// In en, this message translates to:
  /// **'Restore'**
  String get bodyPhotoRestore;

  /// No description provided for @bodyPhotoRestored.
  ///
  /// In en, this message translates to:
  /// **'Photo restored.'**
  String get bodyPhotoRestored;

  /// No description provided for @bodyPhotoEraseTitle.
  ///
  /// In en, this message translates to:
  /// **'Delete for good'**
  String get bodyPhotoEraseTitle;

  /// No description provided for @bodyPhotoEraseBody.
  ///
  /// In en, this message translates to:
  /// **'The image and its figures are erased now and can\'t be restored.'**
  String get bodyPhotoEraseBody;

  /// No description provided for @bodyPhotoEraseConfirm.
  ///
  /// In en, this message translates to:
  /// **'Delete for good'**
  String get bodyPhotoEraseConfirm;

  /// No description provided for @bodyPhotoErasedToast.
  ///
  /// In en, this message translates to:
  /// **'Photo erased for good.'**
  String get bodyPhotoErasedToast;

  /// No description provided for @bodyPhotoCircumferences.
  ///
  /// In en, this message translates to:
  /// **'Circumferences'**
  String get bodyPhotoCircumferences;

  /// No description provided for @bodyPhotoCalibrated.
  ///
  /// In en, this message translates to:
  /// **'{pairs, plural, =1{from 1 tape} other{from {pairs} tapes}}'**
  String bodyPhotoCalibrated(int pairs);

  /// No description provided for @bodyPhotoFromHeight.
  ///
  /// In en, this message translates to:
  /// **'from height'**
  String get bodyPhotoFromHeight;

  /// No description provided for @bodyPhotoCm.
  ///
  /// In en, this message translates to:
  /// **'{cm} ± {plusMinus} cm'**
  String bodyPhotoCm(String cm, String plusMinus);

  /// No description provided for @bodyPhotoRatio.
  ///
  /// In en, this message translates to:
  /// **'{percent} ± {plusMinus} %'**
  String bodyPhotoRatio(String percent, String plusMinus);

  /// No description provided for @bodyPhotoChange.
  ///
  /// In en, this message translates to:
  /// **'{percent} ± {plusMinus} %'**
  String bodyPhotoChange(String percent, String plusMinus);

  /// No description provided for @bodyPhotoRealChange.
  ///
  /// In en, this message translates to:
  /// **'A real change: bigger than the uncertainty'**
  String get bodyPhotoRealChange;

  /// No description provided for @bodyPhotoAnalysisTitle.
  ///
  /// In en, this message translates to:
  /// **'Fat and muscle'**
  String get bodyPhotoAnalysisTitle;

  /// No description provided for @bodyPhotoAnalysisReading.
  ///
  /// In en, this message translates to:
  /// **'Reading fat and muscle from both photos. This takes about half a minute.'**
  String get bodyPhotoAnalysisReading;

  /// No description provided for @bodyPhotoAnalysisReadingOne.
  ///
  /// In en, this message translates to:
  /// **'Reading fat and muscle from this photo. This takes about half a minute.'**
  String get bodyPhotoAnalysisReadingOne;

  /// No description provided for @bodyPhotoAnalysisOff.
  ///
  /// In en, this message translates to:
  /// **'Fat and muscle analysis is turned off in AI settings.'**
  String get bodyPhotoAnalysisOff;

  /// No description provided for @bodyPhotoAnalysisNoConsent.
  ///
  /// In en, this message translates to:
  /// **'Fat and muscle analysis needs your consent to AI processing.'**
  String get bodyPhotoAnalysisNoConsent;

  /// No description provided for @bodyPhotoAnalysisPaused.
  ///
  /// In en, this message translates to:
  /// **'AI is paused for this month\'s budget, so fat and muscle can\'t be read now.'**
  String get bodyPhotoAnalysisPaused;

  /// No description provided for @bodyPhotoAnalysisFailed.
  ///
  /// In en, this message translates to:
  /// **'Fat and muscle couldn\'t be read this time.'**
  String get bodyPhotoAnalysisFailed;

  /// No description provided for @bodyPhotoAnalysisRetry.
  ///
  /// In en, this message translates to:
  /// **'Try again'**
  String get bodyPhotoAnalysisRetry;

  /// No description provided for @bodyPhotoVerdictFatLoss.
  ///
  /// In en, this message translates to:
  /// **'Fat loss'**
  String get bodyPhotoVerdictFatLoss;

  /// No description provided for @bodyPhotoVerdictMuscleGain.
  ///
  /// In en, this message translates to:
  /// **'Muscle gain'**
  String get bodyPhotoVerdictMuscleGain;

  /// No description provided for @bodyPhotoVerdictRecomposition.
  ///
  /// In en, this message translates to:
  /// **'Recomposition: less fat, more muscle'**
  String get bodyPhotoVerdictRecomposition;

  /// No description provided for @bodyPhotoVerdictFatGain.
  ///
  /// In en, this message translates to:
  /// **'Fat gain'**
  String get bodyPhotoVerdictFatGain;

  /// No description provided for @bodyPhotoVerdictMuscleLoss.
  ///
  /// In en, this message translates to:
  /// **'Muscle loss'**
  String get bodyPhotoVerdictMuscleLoss;

  /// No description provided for @bodyPhotoVerdictFatAndMuscleLoss.
  ///
  /// In en, this message translates to:
  /// **'Less fat and less muscle'**
  String get bodyPhotoVerdictFatAndMuscleLoss;

  /// No description provided for @bodyPhotoVerdictFatAndMuscleGain.
  ///
  /// In en, this message translates to:
  /// **'More fat and more muscle'**
  String get bodyPhotoVerdictFatAndMuscleGain;

  /// No description provided for @bodyPhotoVerdictNoClearChange.
  ///
  /// In en, this message translates to:
  /// **'No clear change'**
  String get bodyPhotoVerdictNoClearChange;

  /// No description provided for @bodyPhotoVerdictSingle.
  ///
  /// In en, this message translates to:
  /// **'This photo'**
  String get bodyPhotoVerdictSingle;

  /// No description provided for @bodyPhotoConfidenceHigh.
  ///
  /// In en, this message translates to:
  /// **'Confident, {percent} %'**
  String bodyPhotoConfidenceHigh(int percent);

  /// No description provided for @bodyPhotoConfidenceMedium.
  ///
  /// In en, this message translates to:
  /// **'Fairly sure, {percent} %'**
  String bodyPhotoConfidenceMedium(int percent);

  /// No description provided for @bodyPhotoConfidenceLow.
  ///
  /// In en, this message translates to:
  /// **'Unsure, {percent} %'**
  String bodyPhotoConfidenceLow(int percent);

  /// No description provided for @bodyPhotoBodyFat.
  ///
  /// In en, this message translates to:
  /// **'Body fat'**
  String get bodyPhotoBodyFat;

  /// No description provided for @bodyPhotoBodyFatRange.
  ///
  /// In en, this message translates to:
  /// **'{low}–{high} %'**
  String bodyPhotoBodyFatRange(String low, String high);

  /// No description provided for @bodyPhotoBodyFatChange.
  ///
  /// In en, this message translates to:
  /// **'{earlier} → {later}'**
  String bodyPhotoBodyFatChange(String earlier, String later);

  /// No description provided for @bodyPhotoFatKg.
  ///
  /// In en, this message translates to:
  /// **'Fat'**
  String get bodyPhotoFatKg;

  /// No description provided for @bodyPhotoLeanKg.
  ///
  /// In en, this message translates to:
  /// **'Lean'**
  String get bodyPhotoLeanKg;

  /// No description provided for @bodyPhotoWeightKg.
  ///
  /// In en, this message translates to:
  /// **'Weight'**
  String get bodyPhotoWeightKg;

  /// No description provided for @bodyPhotoKgChange.
  ///
  /// In en, this message translates to:
  /// **'{kg} kg'**
  String bodyPhotoKgChange(String kg);

  /// No description provided for @bodyPhotoKgPlusMinus.
  ///
  /// In en, this message translates to:
  /// **'± {kg} kg, from the body-fat ranges and your weight near each photo'**
  String bodyPhotoKgPlusMinus(String kg);

  /// No description provided for @bodyPhotoDaysApart.
  ///
  /// In en, this message translates to:
  /// **'{days, plural, =1{1 day apart} other{{days} days apart}}'**
  String bodyPhotoDaysApart(int days);

  /// No description provided for @bodyPhotoRegionShoulders.
  ///
  /// In en, this message translates to:
  /// **'Shoulders'**
  String get bodyPhotoRegionShoulders;

  /// No description provided for @bodyPhotoRegionChest.
  ///
  /// In en, this message translates to:
  /// **'Chest'**
  String get bodyPhotoRegionChest;

  /// No description provided for @bodyPhotoRegionArms.
  ///
  /// In en, this message translates to:
  /// **'Arms'**
  String get bodyPhotoRegionArms;

  /// No description provided for @bodyPhotoRegionBack.
  ///
  /// In en, this message translates to:
  /// **'Back'**
  String get bodyPhotoRegionBack;

  /// No description provided for @bodyPhotoRegionWaist.
  ///
  /// In en, this message translates to:
  /// **'Abs and waist'**
  String get bodyPhotoRegionWaist;

  /// No description provided for @bodyPhotoRegionHips.
  ///
  /// In en, this message translates to:
  /// **'Hips and glutes'**
  String get bodyPhotoRegionHips;

  /// No description provided for @bodyPhotoRegionLegs.
  ///
  /// In en, this message translates to:
  /// **'Legs'**
  String get bodyPhotoRegionLegs;

  /// No description provided for @bodyPhotoRegionFat.
  ///
  /// In en, this message translates to:
  /// **'Fat'**
  String get bodyPhotoRegionFat;

  /// No description provided for @bodyPhotoRegionMuscle.
  ///
  /// In en, this message translates to:
  /// **'Muscle'**
  String get bodyPhotoRegionMuscle;

  /// No description provided for @bodyPhotoLess.
  ///
  /// In en, this message translates to:
  /// **'Less'**
  String get bodyPhotoLess;

  /// No description provided for @bodyPhotoSame.
  ///
  /// In en, this message translates to:
  /// **'Same'**
  String get bodyPhotoSame;

  /// No description provided for @bodyPhotoMore.
  ///
  /// In en, this message translates to:
  /// **'More'**
  String get bodyPhotoMore;

  /// No description provided for @bodyPhotoUnknown.
  ///
  /// In en, this message translates to:
  /// **'Can\'t tell'**
  String get bodyPhotoUnknown;

  /// No description provided for @bodyPhotoDefinitionLow.
  ///
  /// In en, this message translates to:
  /// **'Little definition'**
  String get bodyPhotoDefinitionLow;

  /// No description provided for @bodyPhotoDefinitionSome.
  ///
  /// In en, this message translates to:
  /// **'Some definition'**
  String get bodyPhotoDefinitionSome;

  /// No description provided for @bodyPhotoDefinitionClear.
  ///
  /// In en, this message translates to:
  /// **'Clear definition'**
  String get bodyPhotoDefinitionClear;

  /// No description provided for @bodyPhotoDefinitionSharp.
  ///
  /// In en, this message translates to:
  /// **'Sharp definition'**
  String get bodyPhotoDefinitionSharp;

  /// No description provided for @bodyPhotoNotVisible.
  ///
  /// In en, this message translates to:
  /// **'Not in view in this pose: {regions}'**
  String bodyPhotoNotVisible(String regions);

  /// No description provided for @bodyPhotoLimits.
  ///
  /// In en, this message translates to:
  /// **'Less certain because of {limits}.'**
  String bodyPhotoLimits(String limits);

  /// No description provided for @bodyPhotoLimitPose.
  ///
  /// In en, this message translates to:
  /// **'a half-turned pose'**
  String get bodyPhotoLimitPose;

  /// No description provided for @bodyPhotoLimitPartlyInFrame.
  ///
  /// In en, this message translates to:
  /// **'the head or feet out of frame'**
  String get bodyPhotoLimitPartlyInFrame;

  /// No description provided for @bodyPhotoLimitClothing.
  ///
  /// In en, this message translates to:
  /// **'clothing'**
  String get bodyPhotoLimitClothing;

  /// No description provided for @bodyPhotoLimitLighting.
  ///
  /// In en, this message translates to:
  /// **'lighting'**
  String get bodyPhotoLimitLighting;

  /// No description provided for @bodyPhotoLimitStance.
  ///
  /// In en, this message translates to:
  /// **'stance'**
  String get bodyPhotoLimitStance;

  /// No description provided for @bodyPhotoLimitCameraAngle.
  ///
  /// In en, this message translates to:
  /// **'the camera angle'**
  String get bodyPhotoLimitCameraAngle;

  /// No description provided for @bodyPhotoLimitPumpOrFlex.
  ///
  /// In en, this message translates to:
  /// **'a flexed or pumped look'**
  String get bodyPhotoLimitPumpOrFlex;

  /// No description provided for @bodyPhotoLimitOther.
  ///
  /// In en, this message translates to:
  /// **'something else in the photo'**
  String get bodyPhotoLimitOther;

  /// No description provided for @bodyPhotoAnalysedBy.
  ///
  /// In en, this message translates to:
  /// **'Read by Claude from the processed images on {day}. A best estimate, not a scan.'**
  String bodyPhotoAnalysedBy(String day);

  /// No description provided for @bodyPhotoLevelNeck.
  ///
  /// In en, this message translates to:
  /// **'Neck'**
  String get bodyPhotoLevelNeck;

  /// No description provided for @bodyPhotoLevelShoulders.
  ///
  /// In en, this message translates to:
  /// **'Shoulders'**
  String get bodyPhotoLevelShoulders;

  /// No description provided for @bodyPhotoLevelChest.
  ///
  /// In en, this message translates to:
  /// **'Chest'**
  String get bodyPhotoLevelChest;

  /// No description provided for @bodyPhotoLevelUpperArm.
  ///
  /// In en, this message translates to:
  /// **'Upper arm'**
  String get bodyPhotoLevelUpperArm;

  /// No description provided for @bodyPhotoLevelWaist.
  ///
  /// In en, this message translates to:
  /// **'Waist'**
  String get bodyPhotoLevelWaist;

  /// No description provided for @bodyPhotoLevelHips.
  ///
  /// In en, this message translates to:
  /// **'Hips'**
  String get bodyPhotoLevelHips;

  /// No description provided for @bodyPhotoLevelThigh.
  ///
  /// In en, this message translates to:
  /// **'Thigh'**
  String get bodyPhotoLevelThigh;

  /// No description provided for @bodyPhotoExcludedArms.
  ///
  /// In en, this message translates to:
  /// **'arms in the way'**
  String get bodyPhotoExcludedArms;

  /// No description provided for @bodyPhotoExcludedThighs.
  ///
  /// In en, this message translates to:
  /// **'thighs touching'**
  String get bodyPhotoExcludedThighs;

  /// No description provided for @bodyPhotoExcludedOther.
  ///
  /// In en, this message translates to:
  /// **'not measured'**
  String get bodyPhotoExcludedOther;

  /// No description provided for @bodyPhotoChangeTitle.
  ///
  /// In en, this message translates to:
  /// **'Change'**
  String get bodyPhotoChangeTitle;

  /// No description provided for @bodyPhotoNoChanges.
  ///
  /// In en, this message translates to:
  /// **'No figures measured in both.'**
  String get bodyPhotoNoChanges;

  /// No description provided for @bodyPhotoOverlay.
  ///
  /// In en, this message translates to:
  /// **'Overlay'**
  String get bodyPhotoOverlay;

  /// No description provided for @bodyPhotoSideBySide.
  ///
  /// In en, this message translates to:
  /// **'Side by side'**
  String get bodyPhotoSideBySide;

  /// No description provided for @bodyPhotoOverlayMix.
  ///
  /// In en, this message translates to:
  /// **'Earlier to later'**
  String get bodyPhotoOverlayMix;

  /// Today's budget card (FR-TRD-07): its heading.
  ///
  /// In en, this message translates to:
  /// **'Calories left'**
  String get budgetTitle;

  /// Budget card status: eaten no more than the budget, so the target deficit or better.
  ///
  /// In en, this message translates to:
  /// **'On track'**
  String get budgetOnTrack;

  /// Budget card status: over the budget, but still in a smaller deficit than the target.
  ///
  /// In en, this message translates to:
  /// **'Behind target'**
  String get budgetBehind;

  /// Budget card status: over the budget by the whole target deficit or more.
  ///
  /// In en, this message translates to:
  /// **'Over budget'**
  String get budgetOver;

  /// Budget card: after the kcal still left in today's budget.
  ///
  /// In en, this message translates to:
  /// **'kcal left'**
  String get budgetKcalLeft;

  /// Budget card on a past day: after how far under the budget the day finished.
  ///
  /// In en, this message translates to:
  /// **'kcal under budget'**
  String get budgetKcalUnder;

  /// Budget card: after how far over the budget the day is.
  ///
  /// In en, this message translates to:
  /// **'kcal over budget'**
  String get budgetKcalOver;

  /// Budget card: the day's budget and what's been eaten.
  ///
  /// In en, this message translates to:
  /// **'Budget {budget} kcal · eaten {eaten} kcal'**
  String budgetLine(String budget, String eaten);

  /// Budget card: the target deficit from your coach's targets.
  ///
  /// In en, this message translates to:
  /// **'Target deficit {deficit} kcal'**
  String budgetTargetDeficit(String deficit);

  /// Budget card, when the budget is a daily calorie limit rather than a target deficit.
  ///
  /// In en, this message translates to:
  /// **'Your daily limit is {limit} kcal'**
  String budgetFromLimit(String limit);

  /// Budget card on an open day: the deficit if nothing more is eaten.
  ///
  /// In en, this message translates to:
  /// **'on course for a {amount} kcal deficit'**
  String budgetOnCourseDeficit(String amount);

  /// Budget card on an open day: the surplus if nothing more is eaten.
  ///
  /// In en, this message translates to:
  /// **'on course for a {amount} kcal surplus'**
  String budgetOnCourseSurplus(String amount);

  /// Budget card on a past day: the day's deficit.
  ///
  /// In en, this message translates to:
  /// **'the day\'s deficit was {amount} kcal'**
  String budgetDayDeficit(String amount);

  /// Budget card on a past day: the day's surplus.
  ///
  /// In en, this message translates to:
  /// **'the day\'s surplus was {amount} kcal'**
  String budgetDaySurplus(String amount);

  /// Budget card breakdown: the day's whole burn.
  ///
  /// In en, this message translates to:
  /// **'Burn: resting burn + active'**
  String get budgetBurn;

  /// Budget card breakdown on an open day: the whole day's Estimated BMR plus active burn so far.
  ///
  /// In en, this message translates to:
  /// **'Burn: today\'s resting burn + active so far'**
  String get budgetBurnSoFar;

  /// Budget card breakdown: the target deficit taken off the burn.
  ///
  /// In en, this message translates to:
  /// **'Target deficit'**
  String get budgetLessTarget;

  /// Budget card breakdown with a daily limit: the deficit the limit implies.
  ///
  /// In en, this message translates to:
  /// **'Deficit your limit leaves'**
  String get budgetLessImplied;

  /// Budget card breakdown: the day's budget.
  ///
  /// In en, this message translates to:
  /// **'Budget'**
  String get budgetBudget;

  /// Budget card breakdown: what's left of the budget.
  ///
  /// In en, this message translates to:
  /// **'Left'**
  String get budgetLeft;

  /// Budget card breakdown on an open day.
  ///
  /// In en, this message translates to:
  /// **'Your budget rises as you move: it counts your active burn so far, from steps, workouts and your watch.'**
  String get budgetRisesNote;

  /// Holding steady (NFR-UX-12): a balance of zero, to the nearest kcal, for someone holding their weight.
  ///
  /// In en, this message translates to:
  /// **'level'**
  String get holdLevel;

  /// Holding steady (NFR-UX-12): a surplus, as a number without a sign. Never called a surplus or a deficit for someone holding their weight.
  ///
  /// In en, this message translates to:
  /// **'{amount} kcal over level'**
  String holdOverLevelAmount(String amount);

  /// Holding steady (NFR-UX-12): a deficit, as a number without a sign. Never called a deficit for someone holding their weight.
  ///
  /// In en, this message translates to:
  /// **'{amount} kcal under level'**
  String holdUnderLevelAmount(String amount);

  /// Holding steady: which way the energy balance goes, for the energy ring's screen-reader label.
  ///
  /// In en, this message translates to:
  /// **'over level'**
  String get holdOverLevel;

  /// Holding steady: which way the energy balance goes, for the energy ring's screen-reader label.
  ///
  /// In en, this message translates to:
  /// **'under level'**
  String get holdUnderLevel;

  /// Budget card, in place of a target deficit of zero or for a goal to hold a weight (NFR-UX-12).
  ///
  /// In en, this message translates to:
  /// **'Holding steady'**
  String get budgetHolding;

  /// Budget card on an open day, holding steady: where the day ends if nothing more is eaten. level is holdLevel, holdOverLevelAmount or holdUnderLevelAmount.
  ///
  /// In en, this message translates to:
  /// **'on course to finish {level}'**
  String budgetOnCourseLevel(String level);

  /// Budget card on a past day, holding steady: where the day ended. level is holdLevel, holdOverLevelAmount or holdUnderLevelAmount.
  ///
  /// In en, this message translates to:
  /// **'the day finished {level}'**
  String budgetDayLevel(String level);

  /// Budget card status while holding steady: over the budget, but by less than a tenth of the day's burn.
  ///
  /// In en, this message translates to:
  /// **'A little over'**
  String get budgetHoldingBehind;

  /// Budget card breakdown, holding steady with a target deficit of zero: why no deficit is taken off.
  ///
  /// In en, this message translates to:
  /// **'You\'re holding steady, so your budget is the day\'s whole burn.'**
  String get budgetHoldingNote;

  /// Budget card breakdown with a daily limit, holding steady: how far the limit sits under the burn. Not called a deficit.
  ///
  /// In en, this message translates to:
  /// **'Your limit under your burn'**
  String get budgetLimitBelowBurn;

  /// Under the balance in the energy ring, holding steady, in deficit (NFR-UX-12).
  ///
  /// In en, this message translates to:
  /// **'kcal under level'**
  String get balanceUnderLevelCaption;

  /// Under the balance in the energy ring, holding steady, in surplus.
  ///
  /// In en, this message translates to:
  /// **'kcal over level'**
  String get balanceOverLevelCaption;

  /// Under the balance in the energy ring, holding steady, while the day is still open, in deficit.
  ///
  /// In en, this message translates to:
  /// **'kcal under level so far'**
  String get balanceUnderLevelSoFar;

  /// Under the balance in the energy ring, holding steady, while the day is still open, in surplus.
  ///
  /// In en, this message translates to:
  /// **'kcal over level so far'**
  String get balanceOverLevelSoFar;

  /// Under a balance of zero in the energy ring, holding steady.
  ///
  /// In en, this message translates to:
  /// **'kcal, level'**
  String get balanceLevelCaption;

  /// Under a balance of zero in the energy ring, holding steady, while the day is still open.
  ///
  /// In en, this message translates to:
  /// **'kcal, level so far'**
  String get balanceLevelSoFar;

  /// The smoothed balance on Today's energy card, holding steady, when it is zero to the nearest kcal.
  ///
  /// In en, this message translates to:
  /// **'14-day average: level'**
  String get smoothedLevelLine;

  /// Budget card with no target deficit or calorie limit.
  ///
  /// In en, this message translates to:
  /// **'Set a target deficit with your coach to see how many calories are left in today\'s budget.'**
  String get budgetNoTarget;

  /// Budget card with no target: opens Your coach.
  ///
  /// In en, this message translates to:
  /// **'Set a target'**
  String get budgetSetTarget;

  /// Screen-reader label for the budget card while under budget.
  ///
  /// In en, this message translates to:
  /// **'Calories left: {amount} kcal of a {budget} kcal budget. {status}.'**
  String budgetSemanticsLeft(String amount, String budget, String status);

  /// Screen-reader label for the budget card when over budget.
  ///
  /// In en, this message translates to:
  /// **'Calories: {amount} kcal over a {budget} kcal budget. {status}.'**
  String budgetSemanticsOver(String amount, String budget, String status);

  /// Today: the heading of the goals card (FR-GOAL-05).
  ///
  /// In en, this message translates to:
  /// **'Your goals'**
  String get goalsTitle;

  /// Today goals card: how many goals are on track or done.
  ///
  /// In en, this message translates to:
  /// **'{count} of {total} on track'**
  String goalsOnTrack(int count, int total);

  /// Today goals card with no goals yet.
  ///
  /// In en, this message translates to:
  /// **'Set your goals with your coach, and Today shows how each one is going.'**
  String get goalsEmpty;

  /// Button on the empty goals card: opens the Goals section of Your coach.
  ///
  /// In en, this message translates to:
  /// **'Set your goals'**
  String get goalsSetUp;

  /// Goal status: reached for the period.
  ///
  /// In en, this message translates to:
  /// **'Done'**
  String get goalStatusDone;

  /// Goal status.
  ///
  /// In en, this message translates to:
  /// **'On track'**
  String get goalStatusOnTrack;

  /// Goal status.
  ///
  /// In en, this message translates to:
  /// **'Behind'**
  String get goalStatusBehind;

  /// Goal status.
  ///
  /// In en, this message translates to:
  /// **'Off track'**
  String get goalStatusOffTrack;

  /// Goal status: the day or week is still open, not reached yet.
  ///
  /// In en, this message translates to:
  /// **'To go'**
  String get goalStatusToGo;

  /// Goal status: not enough time or data yet to judge.
  ///
  /// In en, this message translates to:
  /// **'Too early'**
  String get goalStatusTooEarly;

  /// Goal status: nothing to judge it on.
  ///
  /// In en, this message translates to:
  /// **'No data'**
  String get goalStatusNoData;

  /// Habit goal button: tick it off for the shown day.
  ///
  /// In en, this message translates to:
  /// **'Tick'**
  String get goalTick;

  /// Habit goal button once ticked; tapping unticks.
  ///
  /// In en, this message translates to:
  /// **'Done'**
  String get goalTicked;

  /// Screen reader label for a habit's tick button.
  ///
  /// In en, this message translates to:
  /// **'Tick {name} off for this day'**
  String goalTickA11y(String name);

  /// Screen reader label for a ticked habit's button.
  ///
  /// In en, this message translates to:
  /// **'Untick {name} for this day'**
  String goalUntickA11y(String name);

  /// Snack bar when ticking a habit fails.
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t save that. Try again.'**
  String get goalTickFailed;

  /// A daily goal's figure, such as 142 of 200 g.
  ///
  /// In en, this message translates to:
  /// **'{value} of {target} {unit}'**
  String goalFigureDay(String value, String target, String unit);

  /// A weekly goal's figure.
  ///
  /// In en, this message translates to:
  /// **'{value} of {target} {unit} this week'**
  String goalFigureWeek(String value, String target, String unit);

  /// A by-date goal's figure: the latest trend and how far along.
  ///
  /// In en, this message translates to:
  /// **'{value} {unit} now · {percent} of the way'**
  String goalFigureByDate(String value, String unit, String percent);

  /// An ongoing goal's figure: the 7-day mean.
  ///
  /// In en, this message translates to:
  /// **'{value} {unit}, last 7 days'**
  String goalFigureOngoing(String value, String unit);

  /// A goal's figure with no data.
  ///
  /// In en, this message translates to:
  /// **'Nothing to go on yet'**
  String get goalFigureNoData;

  /// A weight goal with no weigh-in in its period: the trend between weigh-ins isn't judged.
  ///
  /// In en, this message translates to:
  /// **'No weigh-in in the last 7 days'**
  String get goalFigureNoWeighIn;

  /// A level goal, such as waist, with no reading in its period.
  ///
  /// In en, this message translates to:
  /// **'No reading in the last 7 days'**
  String get goalFigureNoReading;

  /// An ongoing weight goal with too few weigh-ins to tell which way it's heading.
  ///
  /// In en, this message translates to:
  /// **'{value} {unit} · too few weigh-ins to see the trend'**
  String goalFigureFewWeighIns(String value, String unit);

  /// An ongoing level goal with too few readings to tell which way it's heading.
  ///
  /// In en, this message translates to:
  /// **'{value} {unit} · too few readings to see the trend'**
  String goalFigureFewReadings(String value, String unit);

  /// A goal with no figure the app collects.
  ///
  /// In en, this message translates to:
  /// **'The app can\'t measure this yet'**
  String get goalFigureNotMeasured;

  /// A daily habit ticked on the day.
  ///
  /// In en, this message translates to:
  /// **'Ticked · {count}-day streak'**
  String goalHabitTicked(int count);

  /// A daily habit not ticked on an open day.
  ///
  /// In en, this message translates to:
  /// **'Not ticked yet'**
  String get goalHabitNotYet;

  /// A daily habit not ticked on a past day.
  ///
  /// In en, this message translates to:
  /// **'Not ticked'**
  String get goalHabitMissed;

  /// A weekly habit's figure.
  ///
  /// In en, this message translates to:
  /// **'{count} of {target} days this week'**
  String goalHabitWeek(int count, String target);

  /// Opened goal: the starting figure.
  ///
  /// In en, this message translates to:
  /// **'Started'**
  String get goalStarted;

  /// Opened goal: where a by-date goal should be by now.
  ///
  /// In en, this message translates to:
  /// **'Pace line today'**
  String get goalPaceToday;

  /// Opened goal: ahead of the pace line.
  ///
  /// In en, this message translates to:
  /// **'{amount} ahead'**
  String goalAhead(String amount);

  /// Opened goal: behind the pace line.
  ///
  /// In en, this message translates to:
  /// **'{amount} behind'**
  String goalBehindBy(String amount);

  /// Opened goal: the change a week still needed.
  ///
  /// In en, this message translates to:
  /// **'Needed from here'**
  String get goalNeeded;

  /// Opened goal: a change a week.
  ///
  /// In en, this message translates to:
  /// **'{amount} a week'**
  String goalPerWeek(String amount);

  /// Opened goal: the due date.
  ///
  /// In en, this message translates to:
  /// **'Due {date}'**
  String goalDue(String date);

  /// Opened goal: the dates the figure covers.
  ///
  /// In en, this message translates to:
  /// **'Period'**
  String get goalPeriod;

  /// Opened goal: where a weekly goal should be by now.
  ///
  /// In en, this message translates to:
  /// **'Pace so far'**
  String get goalPace;

  /// Opened goal: the label for the dots of the days before.
  ///
  /// In en, this message translates to:
  /// **'Last {count} days'**
  String goalLastDays(int count);

  /// Opened goal: the label for the dots of the weeks before.
  ///
  /// In en, this message translates to:
  /// **'Last {count} weeks'**
  String goalLastWeeks(int count);

  /// Opened goal: what the goal aims for.
  ///
  /// In en, this message translates to:
  /// **'Target'**
  String get goalTarget;

  /// Opened goal: how an ongoing level has moved, last 7 days against 2 weeks before.
  ///
  /// In en, this message translates to:
  /// **'Last 2 weeks'**
  String get goalLastTwoWeeks;

  /// Opened goal: an ongoing level goal outside its target.
  ///
  /// In en, this message translates to:
  /// **'No date set, so it\'s judged by which way it\'s heading. Give it a date in Edit goal to judge it by pace.'**
  String get goalNoDateHint;

  /// Opened goal: opens its chart.
  ///
  /// In en, this message translates to:
  /// **'See in Trends'**
  String get goalSeeTrends;

  /// Screen reader label for the history dots.
  ///
  /// In en, this message translates to:
  /// **'{done} of {count} on track'**
  String goalHistoryA11y(int done, int count);

  /// Button and screen title: choose and order what Today shows (FR-GOAL-06).
  ///
  /// In en, this message translates to:
  /// **'Edit Today'**
  String get editToday;

  /// Edit Today: the hint under the title.
  ///
  /// In en, this message translates to:
  /// **'Drag to reorder. Your goals\' order is their priority.'**
  String get editTodayHint;

  /// Edit Today: the goals list heading.
  ///
  /// In en, this message translates to:
  /// **'Your goals'**
  String get editTodayGoals;

  /// Edit Today: the standard cards list heading.
  ///
  /// In en, this message translates to:
  /// **'Standard cards'**
  String get editTodayCards;

  /// Screen reader label for a switch on Edit Today.
  ///
  /// In en, this message translates to:
  /// **'Show {name} on Today'**
  String editTodayShow(String name);

  /// Edit Today: a goal switched off.
  ///
  /// In en, this message translates to:
  /// **'Hidden from Today, still tracked'**
  String get editTodayHiddenGoal;

  /// Snack bar when saving Edit Today fails.
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t save the layout. Try again.'**
  String get editTodaySaveFailed;

  /// Edit Today: the energy card.
  ///
  /// In en, this message translates to:
  /// **'Energy ring'**
  String get todayCardEnergy;

  /// Edit Today: the calories left card.
  ///
  /// In en, this message translates to:
  /// **'Calories left'**
  String get todayCardBudget;

  /// Edit Today: the macros card, which shows protein.
  ///
  /// In en, this message translates to:
  /// **'Protein'**
  String get todayCardMacros;

  /// Edit Today and Today: the card of metric tiles you choose (FR-TRD-09).
  ///
  /// In en, this message translates to:
  /// **'Metrics'**
  String get todayCardMetrics;

  /// Edit Today: the day's entries.
  ///
  /// In en, this message translates to:
  /// **'Timeline'**
  String get todayCardTimeline;

  /// No description provided for @todayCardCoach.
  ///
  /// In en, this message translates to:
  /// **'A line from your coach'**
  String get todayCardCoach;

  /// No description provided for @todayCardSession.
  ///
  /// In en, this message translates to:
  /// **'Next gym session'**
  String get todayCardSession;

  /// Tooltip on the Metrics card's edit button on Today.
  ///
  /// In en, this message translates to:
  /// **'Choose metrics'**
  String get todayMetricsEdit;

  /// A metric tile's note: the mean over the 7 days to the shown day.
  ///
  /// In en, this message translates to:
  /// **'7-day avg {value}'**
  String todayMetricsAverage(String value);

  /// The workouts tile's note: how many a week, over the last 7 days.
  ///
  /// In en, this message translates to:
  /// **'{value} a week'**
  String todayMetricsPerWeek(String value);

  /// The active minutes tile's note: minutes over the last 7 days, against the weekly figure (150 by default).
  ///
  /// In en, this message translates to:
  /// **'{value} of {target} a week'**
  String todayMetricsActiveWeek(String value, String target);

  /// Edit Today: the heading over the Metrics card's tiles.
  ///
  /// In en, this message translates to:
  /// **'Metrics'**
  String get editTodayMetrics;

  /// No description provided for @editTodayMetricsHint.
  ///
  /// In en, this message translates to:
  /// **'The tiles on the Metrics card, up to {max}. Drag to reorder.'**
  String editTodayMetricsHint(int max);

  /// No description provided for @editTodayMetricsEmpty.
  ///
  /// In en, this message translates to:
  /// **'No metrics, so the card is hidden. Add one to show it.'**
  String get editTodayMetricsEmpty;

  /// No description provided for @editTodayAddMetric.
  ///
  /// In en, this message translates to:
  /// **'Add a metric'**
  String get editTodayAddMetric;

  /// Screen reader label and tooltip for a tile's remove button.
  ///
  /// In en, this message translates to:
  /// **'Remove {name}'**
  String editTodayRemoveMetric(String name);

  /// No description provided for @editTodayMetricsFull.
  ///
  /// In en, this message translates to:
  /// **'The card holds {max}. Remove one to add another.'**
  String editTodayMetricsFull(int max);

  /// No description provided for @addMetricTitle.
  ///
  /// In en, this message translates to:
  /// **'Add a metric'**
  String get addMetricTitle;

  /// No description provided for @addMetricNoRecent.
  ///
  /// In en, this message translates to:
  /// **'No recent data'**
  String get addMetricNoRecent;

  /// No description provided for @addMetricNoRecentNote.
  ///
  /// In en, this message translates to:
  /// **'Nothing in the last 30 days yet'**
  String get addMetricNoRecentNote;

  /// No description provided for @addMetricNone.
  ///
  /// In en, this message translates to:
  /// **'Every metric is already on the card.'**
  String get addMetricNone;

  /// No description provided for @metricGroupBody.
  ///
  /// In en, this message translates to:
  /// **'Body'**
  String get metricGroupBody;

  /// No description provided for @metricGroupActivity.
  ///
  /// In en, this message translates to:
  /// **'Activity'**
  String get metricGroupActivity;

  /// No description provided for @metricGroupFood.
  ///
  /// In en, this message translates to:
  /// **'Food and drink'**
  String get metricGroupFood;

  /// No description provided for @metricGroupEnergy.
  ///
  /// In en, this message translates to:
  /// **'Energy'**
  String get metricGroupEnergy;

  /// No description provided for @metricGroupSleep.
  ///
  /// In en, this message translates to:
  /// **'Sleep'**
  String get metricGroupSleep;

  /// No description provided for @metricGroupHeart.
  ///
  /// In en, this message translates to:
  /// **'Heart'**
  String get metricGroupHeart;

  /// No description provided for @metricActiveBurn.
  ///
  /// In en, this message translates to:
  /// **'Active burn'**
  String get metricActiveBurn;

  /// No description provided for @metricSugar.
  ///
  /// In en, this message translates to:
  /// **'Sugar'**
  String get metricSugar;

  /// No description provided for @metricAlcohol.
  ///
  /// In en, this message translates to:
  /// **'Alcohol'**
  String get metricAlcohol;

  /// No description provided for @metricRestingBurn.
  ///
  /// In en, this message translates to:
  /// **'Resting burn'**
  String get metricRestingBurn;

  /// No description provided for @metricEnergyOut.
  ///
  /// In en, this message translates to:
  /// **'Energy out'**
  String get metricEnergyOut;

  /// No description provided for @metricTimeInBed.
  ///
  /// In en, this message translates to:
  /// **'Time in bed'**
  String get metricTimeInBed;

  /// No description provided for @metricDeepSleep.
  ///
  /// In en, this message translates to:
  /// **'Deep sleep'**
  String get metricDeepSleep;

  /// No description provided for @metricLightSleep.
  ///
  /// In en, this message translates to:
  /// **'Light sleep'**
  String get metricLightSleep;

  /// No description provided for @metricRemSleep.
  ///
  /// In en, this message translates to:
  /// **'REM sleep'**
  String get metricRemSleep;

  /// No description provided for @metricAwake.
  ///
  /// In en, this message translates to:
  /// **'Awake'**
  String get metricAwake;

  /// No description provided for @metricHeartAvg.
  ///
  /// In en, this message translates to:
  /// **'Average heart rate'**
  String get metricHeartAvg;

  /// No description provided for @metricHeartMin.
  ///
  /// In en, this message translates to:
  /// **'Lowest heart rate'**
  String get metricHeartMin;

  /// No description provided for @metricHeartMax.
  ///
  /// In en, this message translates to:
  /// **'Highest heart rate'**
  String get metricHeartMax;

  /// No description provided for @stdDrinks.
  ///
  /// In en, this message translates to:
  /// **'std drinks'**
  String get stdDrinks;

  /// No description provided for @coachLineTitle.
  ///
  /// In en, this message translates to:
  /// **'Your coach'**
  String get coachLineTitle;

  /// No description provided for @coachLineLoading.
  ///
  /// In en, this message translates to:
  /// **'Checking for today\'s briefing…'**
  String get coachLineLoading;

  /// No description provided for @coachLineHeading.
  ///
  /// In en, this message translates to:
  /// **'Today\'s briefing'**
  String get coachLineHeading;

  /// No description provided for @coachLineAlertHeading.
  ///
  /// In en, this message translates to:
  /// **'A health note for you'**
  String get coachLineAlertHeading;

  /// No description provided for @coachLineOpen.
  ///
  /// In en, this message translates to:
  /// **'Not written yet. Your coach writes it when you open Coach.'**
  String get coachLineOpen;

  /// No description provided for @coachLineAlert.
  ///
  /// In en, this message translates to:
  /// **'Your coach has spotted something worth a look today.'**
  String get coachLineAlert;

  /// No description provided for @coachLinePaused.
  ///
  /// In en, this message translates to:
  /// **'Your coach is paused for now.'**
  String get coachLinePaused;

  /// No description provided for @coachLineWritten.
  ///
  /// In en, this message translates to:
  /// **'Your coach has written today\'s briefing.'**
  String get coachLineWritten;

  /// No description provided for @coachLineRead.
  ///
  /// In en, this message translates to:
  /// **'Read today\'s briefing'**
  String get coachLineRead;

  /// No description provided for @coachLineReadAlert.
  ///
  /// In en, this message translates to:
  /// **'Read it in Coach'**
  String get coachLineReadAlert;

  /// No description provided for @coachLineGoToCoach.
  ///
  /// In en, this message translates to:
  /// **'Open Coach'**
  String get coachLineGoToCoach;

  /// No description provided for @coachLinePausedWhy.
  ///
  /// In en, this message translates to:
  /// **'See why in Coach'**
  String get coachLinePausedWhy;

  /// No description provided for @coachLineUnavailable.
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t check for today\'s briefing just now.'**
  String get coachLineUnavailable;

  /// No description provided for @vitalsResting.
  ///
  /// In en, this message translates to:
  /// **'Resting heart rate'**
  String get vitalsResting;

  /// Beats per minute, after a heart rate.
  ///
  /// In en, this message translates to:
  /// **'bpm'**
  String get bpm;

  /// No description provided for @nextSessionLabel.
  ///
  /// In en, this message translates to:
  /// **'Next session'**
  String get nextSessionLabel;

  /// No description provided for @nextSessionTitle.
  ///
  /// In en, this message translates to:
  /// **'Your next workout'**
  String get nextSessionTitle;

  /// No description provided for @nextSessionUnderWay.
  ///
  /// In en, this message translates to:
  /// **'Under way. Tap to carry on.'**
  String get nextSessionUnderWay;

  /// No description provided for @nextSessionReady.
  ///
  /// In en, this message translates to:
  /// **'Ready when you are.'**
  String get nextSessionReady;

  /// No description provided for @nextSessionToBeat.
  ///
  /// In en, this message translates to:
  /// **'{volume} kg to beat'**
  String nextSessionToBeat(String volume);

  /// No description provided for @nextSessionNone.
  ///
  /// In en, this message translates to:
  /// **'Nothing planned. Your watch workouts count on their own.'**
  String get nextSessionNone;

  /// Edit Today: a standard card that shows a goal.
  ///
  /// In en, this message translates to:
  /// **'Shows your goal: {name}'**
  String editTodayCovers(String name);

  /// Trends' Goals section (FR-GOAL-08).
  ///
  /// In en, this message translates to:
  /// **'{count} of {total} days on track'**
  String trendsGoalsHitDays(int count, int total);

  /// Trends' Goals section (FR-GOAL-08).
  ///
  /// In en, this message translates to:
  /// **'{count} of {total} weeks on track'**
  String trendsGoalsHitWeeks(int count, int total);

  /// Trends' Goals section (FR-GOAL-08).
  ///
  /// In en, this message translates to:
  /// **'{count} of {total} on track'**
  String trendsGoalsHitPeriods(int count, int total);

  /// Trends' Goals section (FR-GOAL-08).
  ///
  /// In en, this message translates to:
  /// **'{count}-day streak'**
  String trendsGoalsStreak(int count);

  /// Trends' Goals section (FR-GOAL-08).
  ///
  /// In en, this message translates to:
  /// **'{name}: {status}. {hits}'**
  String trendsGoalsA11y(String name, String status, String hits);

  /// Opens the goal where it was set, in Your coach.
  ///
  /// In en, this message translates to:
  /// **'Edit goal'**
  String get goalEdit;

  /// Tooltip on Your goals' edit button: opens the goals in Your coach.
  ///
  /// In en, this message translates to:
  /// **'Edit your goals'**
  String get goalsEdit;

  /// No description provided for @logAskCoachNotice.
  ///
  /// In en, this message translates to:
  /// **'That sounds like a question for your coach. Log records what you eat, drink and do, and your coach answers questions.'**
  String get logAskCoachNotice;

  /// No description provided for @logAskCoach.
  ///
  /// In en, this message translates to:
  /// **'Ask your coach'**
  String get logAskCoach;

  /// No description provided for @askOrLogTitle.
  ///
  /// In en, this message translates to:
  /// **'Log this?'**
  String get askOrLogTitle;

  /// No description provided for @askOrLogBody.
  ///
  /// In en, this message translates to:
  /// **'This reads like something to record. Log records what you eat, drink and do, and your coach answers questions.'**
  String get askOrLogBody;

  /// No description provided for @askOrLogLog.
  ///
  /// In en, this message translates to:
  /// **'Log it'**
  String get askOrLogLog;

  /// No description provided for @askOrLogAsk.
  ///
  /// In en, this message translates to:
  /// **'Ask your coach about it'**
  String get askOrLogAsk;

  /// No description provided for @trainQuickWorkout.
  ///
  /// In en, this message translates to:
  /// **'Quick workout'**
  String get trainQuickWorkout;

  /// No description provided for @trainQuickWorkoutBody.
  ///
  /// In en, this message translates to:
  /// **'No plan needed. Start now and add exercises as you go.'**
  String get trainQuickWorkoutBody;

  /// No description provided for @trainQuickWorkoutStart.
  ///
  /// In en, this message translates to:
  /// **'Start a workout'**
  String get trainQuickWorkoutStart;

  /// No description provided for @trainQuickWorkoutName.
  ///
  /// In en, this message translates to:
  /// **'Workout'**
  String get trainQuickWorkoutName;

  /// No description provided for @trainWatchCounts.
  ///
  /// In en, this message translates to:
  /// **'Workouts your watch records, such as runs, walks and classes, count on their own once your phone syncs. Start one here when you want to log sets.'**
  String get trainWatchCounts;

  /// No description provided for @trainAddToSession.
  ///
  /// In en, this message translates to:
  /// **'Add an exercise'**
  String get trainAddToSession;

  /// No description provided for @trainAddToSessionShort.
  ///
  /// In en, this message translates to:
  /// **'Exercise'**
  String get trainAddToSessionShort;

  /// No description provided for @trainFirstExerciseTitle.
  ///
  /// In en, this message translates to:
  /// **'What are you doing first?'**
  String get trainFirstExerciseTitle;

  /// No description provided for @trainFirstExerciseBody.
  ///
  /// In en, this message translates to:
  /// **'Pick an exercise from your library. Add more as you go. Each one only goes in this workout.'**
  String get trainFirstExerciseBody;

  /// No description provided for @close.
  ///
  /// In en, this message translates to:
  /// **'Close'**
  String get close;

  /// Screen-reader label for a term with a tap-to-explain sheet (NFR-UX-10).
  ///
  /// In en, this message translates to:
  /// **'{term}. Tap to see what it means'**
  String termHelpLabel(String term);

  /// No description provided for @termBlock.
  ///
  /// In en, this message translates to:
  /// **'What\'s a block?'**
  String get termBlock;

  /// No description provided for @termBlockMeaning.
  ///
  /// In en, this message translates to:
  /// **'A block is a run of weeks that follows one plan, such as four weeks of the same sessions with the weights going up a little each week. When it ends, you start the next one, often by copying it.'**
  String get termBlockMeaning;

  /// No description provided for @termVolumeMeaning.
  ///
  /// In en, this message translates to:
  /// **'Volume is everything you lifted in a session added up: weight times reps, for every set. Beating it means you did a bit more work than last time.'**
  String get termVolumeMeaning;

  /// No description provided for @termE1rmMeaning.
  ///
  /// In en, this message translates to:
  /// **'Est. 1RM is the most you could probably lift once, worked out from a set of several reps. It lets you compare a heavy set of 3 with a lighter set of 10, so you can see strength going up without testing a true maximum.'**
  String get termE1rmMeaning;

  /// No description provided for @workingYourNumbers.
  ///
  /// In en, this message translates to:
  /// **'Your numbers'**
  String get workingYourNumbers;

  /// No description provided for @workingHow.
  ///
  /// In en, this message translates to:
  /// **'How it\'s worked out'**
  String get workingHow;

  /// No description provided for @workingBreakdown.
  ///
  /// In en, this message translates to:
  /// **'What it\'s made of'**
  String get workingBreakdown;

  /// No description provided for @workingPartNotCounted.
  ///
  /// In en, this message translates to:
  /// **'Not counted'**
  String get workingPartNotCounted;

  /// No description provided for @logShortcutMeasurements.
  ///
  /// In en, this message translates to:
  /// **'Measurements'**
  String get logShortcutMeasurements;

  /// No description provided for @trendsBodyPhotosBody.
  ///
  /// In en, this message translates to:
  /// **'See how your shape is changing, side by side'**
  String get trendsBodyPhotosBody;

  /// Gym attendance on Trends (FR-TRN-29).
  ///
  /// In en, this message translates to:
  /// **'Gym attendance'**
  String get gymAttendance;

  /// Gym attendance on Trends (FR-TRN-29).
  ///
  /// In en, this message translates to:
  /// **'days a week'**
  String get gymDaysAWeek;

  /// Gym attendance on Trends (FR-TRN-29).
  ///
  /// In en, this message translates to:
  /// **'Average, full weeks'**
  String get gymAverageFullWeeks;

  /// Gym attendance on Trends (FR-TRN-29).
  ///
  /// In en, this message translates to:
  /// **'This week so far'**
  String get gymThisWeekSoFar;

  /// Gym attendance on Trends (FR-TRN-29).
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{day} other{days}}'**
  String gymDays(int count);

  /// Gym attendance on Trends (FR-TRN-29).
  ///
  /// In en, this message translates to:
  /// **'{count} of {goal}'**
  String gymOfGoal(int count, int goal);

  /// Gym attendance on Trends (FR-TRN-29).
  ///
  /// In en, this message translates to:
  /// **'Goal {goal}'**
  String gymGoalLine(int goal);

  /// Gym attendance on Trends (FR-TRN-29).
  ///
  /// In en, this message translates to:
  /// **'Dashed line: goal of {goal}, hit {count} of {total} weeks'**
  String gymGoalHit(int goal, int count, int total);

  /// Gym attendance on Trends (FR-TRN-29).
  ///
  /// In en, this message translates to:
  /// **'Train sessions and watch gym workouts, once a day'**
  String get gymOneADay;

  /// Gym attendance on Trends (FR-TRN-29).
  ///
  /// In en, this message translates to:
  /// **'Average {average} days a week'**
  String gymAverageA11y(String average);

  /// Gym attendance on Trends (FR-TRN-29).
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 day} other{{count} days}} this week so far'**
  String gymThisWeekA11y(int count);

  /// Gym attendance on Trends (FR-TRN-29).
  ///
  /// In en, this message translates to:
  /// **'{count} of {goal} days this week so far'**
  String gymThisWeekGoalA11y(int count, int goal);

  /// Gym attendance on Trends (FR-TRN-29).
  ///
  /// In en, this message translates to:
  /// **'Goal of {goal} reached {count} of {total} weeks'**
  String gymGoalHitA11y(int goal, int count, int total);

  /// No description provided for @blockCoachCardTitle.
  ///
  /// In en, this message translates to:
  /// **'Build it with the coach'**
  String get blockCoachCardTitle;

  /// No description provided for @blockCoachCardBody.
  ///
  /// In en, this message translates to:
  /// **'A few quick questions, then a block to review'**
  String get blockCoachCardBody;

  /// No description provided for @blockCoachNextOne.
  ///
  /// In en, this message translates to:
  /// **'Build the next one with the coach'**
  String get blockCoachNextOne;

  /// No description provided for @blockCoachBuiltWith.
  ///
  /// In en, this message translates to:
  /// **'Built with the coach'**
  String get blockCoachBuiltWith;

  /// No description provided for @blockCoachTitle.
  ///
  /// In en, this message translates to:
  /// **'Build with the coach'**
  String get blockCoachTitle;

  /// No description provided for @blockCoachStarting.
  ///
  /// In en, this message translates to:
  /// **'Reading your goals and training'**
  String get blockCoachStarting;

  /// No description provided for @blockCoachDrafting.
  ///
  /// In en, this message translates to:
  /// **'Building your block'**
  String get blockCoachDrafting;

  /// No description provided for @blockCoachRefining.
  ///
  /// In en, this message translates to:
  /// **'Making the change'**
  String get blockCoachRefining;

  /// No description provided for @blockCoachTakesAFewSeconds.
  ///
  /// In en, this message translates to:
  /// **'Takes a few seconds'**
  String get blockCoachTakesAFewSeconds;

  /// No description provided for @blockCoachBuildsOn.
  ///
  /// In en, this message translates to:
  /// **'Builds on {name}'**
  String blockCoachBuildsOn(String name);

  /// No description provided for @blockCoachGoWith.
  ///
  /// In en, this message translates to:
  /// **'Here\'s what I\'ll go with'**
  String get blockCoachGoWith;

  /// No description provided for @blockCoachGoWithHint.
  ///
  /// In en, this message translates to:
  /// **'Tap a line to change it.'**
  String get blockCoachGoWithHint;

  /// No description provided for @blockCoachTapToChange.
  ///
  /// In en, this message translates to:
  /// **'Tap to change'**
  String get blockCoachTapToChange;

  /// No description provided for @blockCoachYourAnswer.
  ///
  /// In en, this message translates to:
  /// **'Your answer'**
  String get blockCoachYourAnswer;

  /// No description provided for @blockCoachLooksRight.
  ///
  /// In en, this message translates to:
  /// **'Looks right'**
  String get blockCoachLooksRight;

  /// No description provided for @blockCoachBuildNow.
  ///
  /// In en, this message translates to:
  /// **'Build it now'**
  String get blockCoachBuildNow;

  /// No description provided for @blockCoachPause.
  ///
  /// In en, this message translates to:
  /// **'Pause'**
  String get blockCoachPause;

  /// No description provided for @blockCoachSkip.
  ///
  /// In en, this message translates to:
  /// **'Skip'**
  String get blockCoachSkip;

  /// No description provided for @blockCoachDone.
  ///
  /// In en, this message translates to:
  /// **'Done'**
  String get blockCoachDone;

  /// No description provided for @blockCoachTellCoach.
  ///
  /// In en, this message translates to:
  /// **'Or tell the coach'**
  String get blockCoachTellCoach;

  /// No description provided for @blockCoachRange.
  ///
  /// In en, this message translates to:
  /// **'From {min} to {max}'**
  String blockCoachRange(String min, String max);

  /// No description provided for @blockCoachQuestionN.
  ///
  /// In en, this message translates to:
  /// **'Question {n} of {total}'**
  String blockCoachQuestionN(int n, int total);

  /// No description provided for @blockCoachFailed.
  ///
  /// In en, this message translates to:
  /// **'The coach couldn\'t build this block'**
  String get blockCoachFailed;

  /// No description provided for @blockCoachBackToBlock.
  ///
  /// In en, this message translates to:
  /// **'Back to the block'**
  String get blockCoachBackToBlock;

  /// No description provided for @blockCoachWhatChanged.
  ///
  /// In en, this message translates to:
  /// **'What changed'**
  String get blockCoachWhatChanged;

  /// No description provided for @blockCoachCoachAsks.
  ///
  /// In en, this message translates to:
  /// **'The coach asks'**
  String get blockCoachCoachAsks;

  /// No description provided for @blockCoachShape.
  ///
  /// In en, this message translates to:
  /// **'{weeks, plural, =1{1 week} other{{weeks} weeks}} · {sessions, plural, =1{1 session} other{{sessions} sessions}} a week'**
  String blockCoachShape(int weeks, int sessions);

  /// No description provided for @blockCoachWhy.
  ///
  /// In en, this message translates to:
  /// **'Why this block'**
  String get blockCoachWhy;

  /// No description provided for @blockCoachMinutes.
  ///
  /// In en, this message translates to:
  /// **'about {minutes} min'**
  String blockCoachMinutes(int minutes);

  /// No description provided for @blockCoachNew.
  ///
  /// In en, this message translates to:
  /// **'new'**
  String get blockCoachNew;

  /// No description provided for @blockCoachRestMinutes.
  ///
  /// In en, this message translates to:
  /// **'rest {minutes} min'**
  String blockCoachRestMinutes(int minutes);

  /// No description provided for @blockCoachRestSeconds.
  ///
  /// In en, this message translates to:
  /// **'rest {seconds} s'**
  String blockCoachRestSeconds(int seconds);

  /// No description provided for @blockCoachWeeklySets.
  ///
  /// In en, this message translates to:
  /// **'Weekly sets by muscle group'**
  String get blockCoachWeeklySets;

  /// No description provided for @blockCoachWeeklySetsHint.
  ///
  /// In en, this message translates to:
  /// **'Against your weekly average over the last 4 weeks'**
  String get blockCoachWeeklySetsHint;

  /// No description provided for @blockCoachWas.
  ///
  /// In en, this message translates to:
  /// **'was {sets}'**
  String blockCoachWas(String sets);

  /// No description provided for @blockCoachNoHistory.
  ///
  /// In en, this message translates to:
  /// **'none logged'**
  String get blockCoachNoHistory;

  /// No description provided for @blockCoachUse.
  ///
  /// In en, this message translates to:
  /// **'Use this block'**
  String get blockCoachUse;

  /// No description provided for @blockCoachKeepRefining.
  ///
  /// In en, this message translates to:
  /// **'Keep refining'**
  String get blockCoachKeepRefining;

  /// No description provided for @blockCoachStartOver.
  ///
  /// In en, this message translates to:
  /// **'Start over'**
  String get blockCoachStartOver;

  /// No description provided for @blockCoachUndo.
  ///
  /// In en, this message translates to:
  /// **'Undo'**
  String get blockCoachUndo;

  /// No description provided for @blockCoachDiscard.
  ///
  /// In en, this message translates to:
  /// **'Discard this interview'**
  String get blockCoachDiscard;

  /// No description provided for @blockCoachRefineTitle.
  ///
  /// In en, this message translates to:
  /// **'What would you change?'**
  String get blockCoachRefineTitle;

  /// No description provided for @blockCoachRefineHint.
  ///
  /// In en, this message translates to:
  /// **'Say it in your own words, or start from a suggestion.'**
  String get blockCoachRefineHint;

  /// No description provided for @blockCoachRefineField.
  ///
  /// In en, this message translates to:
  /// **'What to change'**
  String get blockCoachRefineField;

  /// No description provided for @blockCoachRefineSend.
  ///
  /// In en, this message translates to:
  /// **'Change it'**
  String get blockCoachRefineSend;

  /// No description provided for @blockCoachChipFewerDays.
  ///
  /// In en, this message translates to:
  /// **'Fewer days'**
  String get blockCoachChipFewerDays;

  /// No description provided for @blockCoachChipShorter.
  ///
  /// In en, this message translates to:
  /// **'Shorter sessions'**
  String get blockCoachChipShorter;

  /// No description provided for @blockCoachChipMore.
  ///
  /// In en, this message translates to:
  /// **'More of my priority muscles'**
  String get blockCoachChipMore;

  /// No description provided for @blockCoachChipSwap.
  ///
  /// In en, this message translates to:
  /// **'Swap an exercise'**
  String get blockCoachChipSwap;

  /// No description provided for @blockCoachChipEasier.
  ///
  /// In en, this message translates to:
  /// **'Easier first week'**
  String get blockCoachChipEasier;

  /// No description provided for @blockCoachSwapHint.
  ///
  /// In en, this message translates to:
  /// **'Swapping one exercise is quicker in the builder, after Use this block.'**
  String get blockCoachSwapHint;

  /// No description provided for @coachTaskBlockInterview.
  ///
  /// In en, this message translates to:
  /// **'Block interviews'**
  String get coachTaskBlockInterview;

  /// No description provided for @coachTaskBlockDraft.
  ///
  /// In en, this message translates to:
  /// **'Block drafts'**
  String get coachTaskBlockDraft;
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
