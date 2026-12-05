import 'dart:async';
import 'dart:convert';
import 'dart:math' as math;

import 'package:flutter/foundation.dart';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../settings/structure/setting_anchor.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../auth/browser_failure_message.dart';
import '../auth/browser_sign_in.dart';
import '../auth/demo_account.dart';
import '../auth/google_failure_message.dart';
import '../auth/google_id_tokens.dart';
import '../auth/password_field.dart';
import '../auth/session.dart';
import '../consent/consent_copy.dart';
import '../consent/consent_screen.dart';
import '../coach/context_sections.dart';
import '../coach/coverage.dart';
import '../consent/consents_complete.dart';
import '../consent/legal_document.dart';
import '../profile/profile_setup.dart';
import '../sharing/sharing_data.dart';
import '../log/day_data.dart';
import '../log/undo.dart';
import 'backfill_history.dart';
import 'profile_data_set.dart';
import 'share_file.dart';
import 'training_history_import.dart';
import '../auth/apple_sign_in.dart';

/// Data & privacy, from Profile (SPEC §9.4, §9.6): the consents on record, with
/// the two that can be withdrawn (FR-DATA-04); an export of everything
/// (FR-DATA-01); and deleting the account (FR-DATA-03).
class DataPrivacyScreen extends ConsumerStatefulWidget {
  const DataPrivacyScreen({super.key});

  @override
  ConsumerState<DataPrivacyScreen> createState() => _DataPrivacyScreenState();
}

class _DataPrivacyScreenState extends ConsumerState<DataPrivacyScreen> {
  static final _shownDate = DateFormat('d MMM yyyy');
  static final _fileDate = DateFormat('yyyy-MM-dd');

  bool _exporting = false;
  bool _savingDataSet = false;
  bool _loadingDataSet = false;
  bool _loadingHistory = false;

  /// Runs a change, and says why in a snackbar if it fails.
  Future<void> _attempt(Future<void> Function() change) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    try {
      await change();
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  /// Grants or withdraws one consent, once the user confirms in a dialog.
  Future<void> _decide(
    ConsentStatus consent,
    ConsentDecisionAction action, {
    required String title,
    required String body,
    required String confirm,
  }) async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(title),
        content: Text(body),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: Text(AppLocalizations.of(context).privacyCancel),
          ),
          TextButton(
            onPressed: () => Navigator.pop(context, true),
            child: Text(confirm),
          ),
        ],
      ),
    );
    if (confirmed != true) return;

    await _attempt(() async {
      final response = await ref
          .read(apiProvider)
          .consents
          .postMeConsents(
            body: RecordConsentsRequest(
              decisions: [
                ConsentDecision(
                  kind: ConsentDecisionKind.fromJson(consent.kind!.toJson()),
                  action: action,
                  version: action == ConsentDecisionAction.grant
                      ? consent.currentVersion
                      : null,
                ),
              ],
            ),
          );
      ref.invalidate(consentsProvider);
      // Without health-data consent the router goes back to the consent
      // screen. Without AI processing the app carries on (FR-DATA-04).
      await ref.read(consentsCompleteProvider.notifier).update(response);
    });
  }

  Future<void> _withdraw(ConsentStatus consent) {
    final l10n = AppLocalizations.of(context);
    final ai = consent.kind == ConsentStatusKind.aiProcessing;
    return _decide(
      consent,
      ConsentDecisionAction.withdraw,
      title: ai ? l10n.privacyWithdrawAiTitle : l10n.privacyWithdrawHealthTitle,
      body: ai ? l10n.privacyWithdrawAiBody : l10n.privacyWithdrawHealthBody,
      confirm: l10n.privacyWithdraw,
    );
  }

  /// Agreeing again shows what's being agreed to, as the consent screen does.
  Future<void> _agreeAgain(ConsentStatus consent) {
    final l10n = AppLocalizations.of(context);
    return _decide(
      consent,
      ConsentDecisionAction.grant,
      title: consent.kind!.title(l10n),
      body: consent.kind!.body(l10n),
      confirm: l10n.privacyAgree,
    );
  }

  Future<void> _export() async {
    setState(() => _exporting = true);
    await _attempt(() async {
      final bundle = await ref.read(apiProvider).privacy.postMeExport();
      final exportedAt = bundle.exportedAt ?? DateTime.now();
      await ref.read(shareFileProvider)(
        name: 'relentless-export-${_fileDate.format(exportedAt)}.json',
        mimeType: 'application/json',
        bytes: utf8.encode(
          const JsonEncoder.withIndent('  ').convert(bundle.toJson()),
        ),
      );
    });
    if (mounted) setState(() => _exporting = false);
  }

  /// Saves the profile data set to a file (temporary testing tool, O3).
  Future<void> _saveDataSet() async {
    setState(() => _savingDataSet = true);
    await _attempt(() async {
      final bytes = await ref.read(profileDataSetProvider).export();
      await ref.read(shareFileProvider)(
        name: 'relentless-dataset-${_fileDate.format(DateTime.now())}.json',
        mimeType: 'application/json',
        bytes: bytes,
      );
    });
    if (mounted) setState(() => _savingDataSet = false);
  }

  /// Loads a saved data set into this account, once the user confirms which
  /// account that is (temporary testing tool, O3).
  Future<void> _loadDataSet() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    String? email;
    try {
      email = (await ref.read(profileProvider.future)).email;
    } on Object {
      email = null;
    }
    if (!mounted) return;
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(l10n.dataSetLoadTitle),
        content: Text(
          l10n.dataSetLoadWarning(email ?? l10n.dataSetLoadThisAccount),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: Text(l10n.privacyCancel),
          ),
          TextButton(
            onPressed: () => Navigator.pop(context, true),
            child: Text(l10n.dataSetLoadConfirm),
          ),
        ],
      ),
    );
    if (confirmed != true) return;
    final file = await ref.read(chooseDataSetFileProvider)();
    if (file == null || !mounted) return;

    setState(() => _loadingDataSet = true);
    try {
      final result = await ref.read(profileDataSetProvider).load(file);
      ref
        ..invalidate(profileProvider)
        ..invalidate(contextSectionsProvider)
        ..invalidate(contextCoverageProvider);
      messenger.showSnackBar(
        SnackBar(
          content: Text(
            [
              l10n.dataSetLoaded(
                result.sections,
                result.interviews,
                result.targets,
              ),
              ...result.notes,
            ].join('\n'),
          ),
        ),
      );
    } on FormatException {
      messenger.showSnackBar(SnackBar(content: Text(l10n.dataSetNotAFile)));
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
    if (mounted) setState(() => _loadingDataSet = false);
  }

  /// Backfill history (FR-BACK-09): the dry run, then saved as one change
  /// with Undo.
  Future<void> _backfillHistory() async {
    final l10n = AppLocalizations.of(context);
    final result = await showBackfillHistory(context);
    if (result == null || !mounted) return;
    ref.read(entriesChangedProvider.notifier).changed();
    final days = {
      for (final entry in result.entries ?? const <Entry>[]) entry.occurredOn,
    }.length;
    showUndoToast(
      context,
      ref,
      message: l10n.backfillHistorySaved(days),
      changesetId: result.changesetId,
      seconds: result.undoSeconds ?? 10,
    );
  }

  /// Loads past training from a file (FR-TRN-26): a dry run first, to say
  /// what it adds, then the load, then the coach's burn estimates.
  Future<void> _loadTrainingHistory() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final file = await ref.read(chooseTrainingHistoryFileProvider)();
    if (file == null || !mounted) return;
    final imports = ref.read(trainingHistoryImportProvider);

    setState(() => _loadingHistory = true);
    try {
      final check = await imports.check(file);
      if (!mounted) return;
      if (check.sessionsAdded == 0 && check.lengthened == 0) {
        messenger.showSnackBar(
          SnackBar(content: Text(l10n.trainingHistoryNothing)),
        );
        return;
      }
      final confirmed = await showDialog<bool>(
        context: context,
        builder: (context) => AlertDialog(
          title: Text(l10n.trainingHistoryCheckTitle),
          content: Text(
            [
              l10n.trainingHistoryCheckBody(
                check.blocksAdded,
                check.sessionsAdded,
                check.setsAdded,
                check.exercisesYouHave,
                check.exercisesFromLibrary,
                check.exercisesNew,
              ),
              if (check.blocksAlreadyThere > 0)
                l10n.trainingHistoryAlreadyThere(check.blocksAlreadyThere),
              if (check.lengthened > 0)
                l10n.trainingHistoryLengthen(check.lengthened),
            ].join('\n\n'),
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(context, false),
              child: Text(l10n.privacyCancel),
            ),
            TextButton(
              onPressed: () => Navigator.pop(context, true),
              child: Text(l10n.trainingHistoryConfirm),
            ),
          ],
        ),
      );
      if (confirmed != true || !mounted) return;
      final load = ValueNotifier<_HistoryLoad>((
        checked: l10n.trainingHistoryChecked(
          check.blocksAdded,
          check.sessionsAdded,
          check.setsAdded,
        ),
        save: (state: _Stage.running, detail: '', value: null),
        burns: (state: _Stage.waiting, detail: '', value: null),
        saved: false,
        finished: false,
      ));
      var closed = false;
      unawaited(
        showDialog<void>(
          context: context,
          barrierDismissible: false,
          builder: (_) => _HistoryProgressDialog(load: load),
        ).whenComplete(() => closed = true),
      );
      void update({
        _StageView? save,
        _StageView? burns,
        bool? saved,
        bool? finished,
      }) => load.value = (
        checked: load.value.checked,
        save: save ?? load.value.save,
        burns: burns ?? load.value.burns,
        saved: saved ?? load.value.saved,
        finished: finished ?? load.value.finished,
      );
      final TrainingHistoryResult loaded;
      try {
        loaded = await imports.load(
          file,
          onBlock: (done, total, saving) => update(
            save: (
              state: _Stage.running,
              detail: saving == null
                  ? ''
                  : l10n.trainingHistorySaving(done + 1, total, saving),
              value: total == 0 ? null : done / total,
            ),
          ),
        );
      } on Object catch (error) {
        update(
          save: (
            state: _Stage.failed,
            detail: l10n.trainingHistorySaveFailed(
              ApiProblem.from(error).message(l10n),
            ),
            value: null,
          ),
          finished: true,
        );
        return;
      }
      // The server works out the burns, so they finish even if this is
      // closed; the panel follows along while it's open.
      var burnsTotal = loaded.burnsPending;
      update(
        save: (
          state: _Stage.done,
          detail: l10n.trainingHistorySaved(
            loaded.blocksAdded,
            loaded.sessionsAdded,
          ),
          value: 1,
        ),
        burns: (
          state: _Stage.running,
          detail: l10n.trainingHistoryBurning(0, burnsTotal),
          value: burnsTotal == 0 ? null : 0,
        ),
        saved: true,
      );
      // The tool is free again; the panel carries the burns.
      if (mounted) setState(() => _loadingHistory = false);
      var done = 0;
      final left = await imports.estimateBurns(
        stop: () => closed,
        onProgress: (remaining) {
          burnsTotal = math.max(burnsTotal, remaining);
          done = burnsTotal - remaining;
          update(
            burns: (
              state: _Stage.running,
              detail: l10n.trainingHistoryBurning(done, burnsTotal),
              value: burnsTotal == 0 ? null : done / burnsTotal,
            ),
          );
        },
      );
      if (closed) return;
      update(
        burns: (
          state: _Stage.done,
          detail: left == 0
              ? l10n.trainingHistoryBurnsDone(burnsTotal)
              : l10n.trainingHistoryBurnsLater(done, burnsTotal),
          value: burnsTotal == 0 ? 1 : done / burnsTotal,
        ),
        finished: true,
      );
      return;
    } on FormatException {
      messenger.showSnackBar(
        SnackBar(content: Text(l10n.trainingHistoryNotAFile)),
      );
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    } finally {
      if (mounted) setState(() => _loadingHistory = false);
    }
  }

  static Widget? _busy(bool busy) => busy
      ? const SizedBox.square(
          dimension: 20,
          child: CircularProgressIndicator(strokeWidth: 2),
        )
      : null;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final consents = ref.watch(consentsProvider);
    const gap = SizedBox(height: TokenLayout.cardGap);

    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.profileDataPrivacy),
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ).clearSystemBar(context),
          children: [
            SettingAnchor(
              id: 'privacy.consents',
              child: SectionLabel(l10n.privacyConsentsHeading),
            ),
            gap,
            ...switch (consents) {
              // The list stays up while it reloads after a change.
              AsyncValue(value: final response?) => [
                GlassCard(
                  padding: EdgeInsets.zero,
                  child: Column(
                    children: [
                      for (final (index, consent)
                          in (response.consents ?? const []).indexed) ...[
                        if (index > 0) const Divider(height: 1),
                        _consentRow(l10n, consent),
                      ],
                    ],
                  ),
                ),
              ],
              AsyncError(:final error) => [
                ErrorMessage(ApiProblem.from(error).message(l10n)),
                TextButton(
                  onPressed: () => ref.invalidate(consentsProvider),
                  child: Text(l10n.tryAgain),
                ),
              ],
              _ => [const Center(child: CircularProgressIndicator())],
            },
            // Sharing with a manager (FR-SHR-04), while the server offers it.
            // A demo account can't share (FR-SHR-12).
            if (!ref.watch(demoAccountProvider))
              if (ref.watch(sharingProvider).value case final sharing?) ...[
                const SizedBox(height: TokenSpace.s24),
                SectionLabel(l10n.sharingTitle),
                gap,
                GlassCard(
                  padding: EdgeInsets.zero,
                  child: ListTile(
                    leading: const Icon(LucideIcons.users),
                    title: Text(l10n.sharingTitle),
                    subtitle: Text(
                      (sharing.shares ?? const []).isEmpty
                          ? l10n.sharingTileNoOne
                          : l10n.sharingTileCount(sharing.shares!.length),
                    ),
                    trailing: const Icon(LucideIcons.chevronRight),
                    onTap: () => context.push(AppRoutes.sharing),
                  ),
                ),
              ],
            const SizedBox(height: TokenSpace.s24),
            SettingAnchor(
              id: 'privacy.export',
              child: SectionLabel(l10n.privacyYourDataHeading),
            ),
            gap,
            GlassCard(
              padding: EdgeInsets.zero,
              child: Column(
                children: [
                  ListTile(
                    leading: const Icon(LucideIcons.download),
                    title: Text(l10n.privacyExport),
                    subtitle: Text(l10n.privacyExportBody),
                    trailing: _exporting
                        ? const SizedBox.square(
                            dimension: 20,
                            child: CircularProgressIndicator(strokeWidth: 2),
                          )
                        : null,
                    onTap: _exporting ? null : _export,
                  ),
                  // A demo account is shared, so nobody can delete it
                  // (FR-ACC-12).
                  if (!ref.watch(demoAccountProvider)) ...[
                    const Divider(height: 1),
                    SettingAnchor(
                      id: 'privacy.delete',
                      child: ListTile(
                        leading: const Icon(LucideIcons.trash2),
                        title: Text(l10n.privacyDelete),
                        subtitle: Text(l10n.privacyDeleteBody),
                        iconColor: TokenColors.statusError,
                        textColor: TokenColors.statusError,
                        onTap: () => showDialog<void>(
                          context: context,
                          builder: (_) => const _DeleteAccountDialog(),
                        ),
                      ),
                    ),
                  ],
                ],
              ),
            ),
            // Loading files is closed to a demo account (FR-ACC-12).
            if (ref.watch(testingToolsProvider) &&
                !ref.watch(demoAccountProvider)) ...[
              const SizedBox(height: TokenSpace.s24),
              SettingAnchor(
                id: 'help.testingTools',
                child: SectionLabel(l10n.testingToolsHeading),
              ),
              gap,
              GlassCard(
                padding: EdgeInsets.zero,
                child: Column(
                  children: [
                    ListTile(
                      leading: const Icon(LucideIcons.save),
                      title: Text(l10n.dataSetSave),
                      subtitle: Text(l10n.dataSetSaveBody),
                      trailing: _busy(_savingDataSet),
                      onTap: _savingDataSet ? null : _saveDataSet,
                    ),
                    const Divider(height: 1),
                    ListTile(
                      leading: const Icon(LucideIcons.upload),
                      title: Text(l10n.dataSetLoad),
                      subtitle: Text(l10n.dataSetLoadBody),
                      trailing: _busy(_loadingDataSet),
                      onTap: _loadingDataSet ? null : _loadDataSet,
                    ),
                    const Divider(height: 1),
                    ListTile(
                      leading: const Icon(LucideIcons.dumbbell),
                      title: Text(l10n.trainingHistoryLoad),
                      subtitle: Text(l10n.trainingHistoryLoadBody),
                      trailing: _busy(_loadingHistory),
                      onTap: _loadingHistory ? null : _loadTrainingHistory,
                    ),
                    const Divider(height: 1),
                    ListTile(
                      leading: const Icon(LucideIcons.scale),
                      title: Text(l10n.backfillHistoryLoad),
                      subtitle: Text(l10n.backfillHistoryLoadBody),
                      onTap: _backfillHistory,
                    ),
                  ],
                ),
              ),
            ],
          ],
        ),
      ),
    );
  }

  Widget _consentRow(AppLocalizations l10n, ConsentStatus consent) {
    final status = switch (consent) {
      ConsentStatus(current: true, :final grantedAt?) =>
        l10n.privacyConsentAgreed(
          consent.grantedVersion ?? consent.currentVersion ?? 1,
          _shownDate.format(grantedAt.toLocal()),
        ),
      ConsentStatus(:final withdrawnAt?) => l10n.privacyConsentWithdrawn(
        _shownDate.format(withdrawnAt.toLocal()),
      ),
      _ => l10n.privacyConsentNotAgreed,
    };
    final withdrawable = ConsentRules.withdrawable.contains(consent.kind);

    return ListTile(
      title: Text(consent.kind!.title(l10n)),
      subtitle: Text(status),
      trailing: switch (consent.current) {
        // Terms and privacy can't be withdrawn, but can be read again.
        _ when hasLegalDocument(consent.kind) => TextButton(
          onPressed: () => showLegalDocument(context, consent.kind!),
          child: Text(l10n.legalRead),
        ),
        _ when !withdrawable => null,
        true => TextButton(
          onPressed: () => _withdraw(consent),
          child: Text(l10n.privacyWithdraw),
        ),
        _ => TextButton(
          onPressed: () => _agreeAgain(consent),
          child: Text(l10n.privacyAgreeAgain),
        ),
      },
    );
  }
}

/// How the person confirms deleting their account (FR-DATA-03).
enum _Confirm { google, microsoft, apple, password }

/// Deleting the account asks the user to confirm who they are again
/// (FR-DATA-03): a fresh Google sign-in, a fresh Microsoft or Apple sign-in
/// through the browser for an account without Google (D59), or the password
/// for an account that isn't linked to any of them yet. Afterwards the phone
/// forgets the session, and the router goes to sign-in.
class _DeleteAccountDialog extends ConsumerStatefulWidget {
  const _DeleteAccountDialog();

  @override
  ConsumerState<_DeleteAccountDialog> createState() =>
      _DeleteAccountDialogState();
}

class _DeleteAccountDialogState extends ConsumerState<_DeleteAccountDialog> {
  final _password = TextEditingController();

  /// How the account confirms; null until the server says.
  _Confirm? _confirm;
  bool _busy = false;
  String? _error;

  @override
  void initState() {
    super.initState();
    _loadMethods();
  }

  Future<void> _loadMethods() async {
    try {
      final methods = await ref.read(apiProvider).auth.getAuthMethods();
      if (mounted) {
        setState(
          () => _confirm = methods.google == true
              ? _Confirm.google
              : methods.microsoft == true
              ? _Confirm.microsoft
              : methods.apple == true
              ? _Confirm.apple
              : _Confirm.password,
        );
      }
    } on Object catch (error) {
      if (mounted) {
        setState(
          () =>
              _error = ApiProblem.from(error)
                  .message(AppLocalizations.of(context)),
        );
      }
    }
  }

  @override
  void dispose() {
    _password.dispose();
    super.dispose();
  }

  Future<DeleteAccountRequest> _request(_Confirm confirm) async {
    switch (confirm) {
      case _Confirm.google:
        return DeleteAccountRequest(
          googleIdToken: await ref.read(googleIdTokensProvider).idToken(),
        );
      case _Confirm.apple
          when appleOnThisPhone(await ref.read(signInProvidersProvider.future)):
        // On an iPhone, a fresh sign-in through Apple's own sheet (FR-IOS-02).
        final apple = await ref.read(appleSignInProvider).credential();
        return DeleteAccountRequest(
          appleIdentityToken: apple.identityToken,
          appleNonce: apple.nonce,
        );
      case _Confirm.microsoft || _Confirm.apple:
        final ticket = await ref
            .read(browserSignInProvider)
            .ticket(
              confirm == _Confirm.microsoft
                  ? BrowserProvider.microsoft
                  : BrowserProvider.apple,
            );
        return DeleteAccountRequest(
          browserTicket: ticket.ticket,
          browserVerifier: ticket.verifier,
        );
      case _Confirm.password:
        return DeleteAccountRequest(password: _password.text);
    }
  }

  Future<void> _delete() async {
    final confirm = _confirm;
    if (confirm == null ||
        (confirm == _Confirm.password && _password.text.isEmpty)) {
      return;
    }
    final l10n = AppLocalizations.of(context);
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final body = await _request(confirm);
      await ref.read(apiProvider).privacy.deleteMe(body: body);
      if (mounted) Navigator.pop(context);
      await ref.read(sessionProvider.notifier).accountDeleted();
    } on GoogleSignInFailure catch (failure) {
      if (mounted) {
        setState(() {
          _error = googleFailureMessage(failure, l10n);
          _busy = false;
        });
      }
    } on BrowserSignInFailure catch (failure) {
      if (mounted) {
        setState(() {
          _error = browserFailureMessage(failure, l10n);
          _busy = false;
        });
      }
    } on Object catch (error) {
      if (mounted) {
        setState(() {
          _error = ApiProblem.from(error).message(l10n);
          _busy = false;
        });
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return AlertDialog(
      title: Text(l10n.privacyDeleteTitle),
      content: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(l10n.privacyDeleteWarning),
            const SizedBox(height: TokenSpace.s16),
            switch (_confirm) {
              _Confirm.google => Text(l10n.privacyDeleteWithGoogle),
              _Confirm.microsoft => Text(l10n.privacyDeleteWithMicrosoft),
              _Confirm.apple => Text(l10n.privacyDeleteWithApple),
              _Confirm.password => Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  Text(l10n.privacyDeleteWithPassword),
                  const SizedBox(height: TokenSpace.s12),
                  PasswordField(
                    controller: _password,
                    autofillHints: const [AutofillHints.password],
                    onSubmitted: (_) => _delete(),
                  ),
                ],
              ),
              null => const SizedBox.shrink(),
            },
            if (_error case final error?) ...[
              const SizedBox(height: TokenSpace.s12),
              ErrorMessage(error),
            ],
          ],
        ),
      ),
      actions: [
        TextButton(
          onPressed: _busy ? null : () => Navigator.pop(context),
          child: Text(l10n.privacyCancel),
        ),
        TextButton(
          style: TextButton.styleFrom(foregroundColor: TokenColors.statusError),
          onPressed: _busy || _confirm == null ? null : _delete,
          child: Text(l10n.privacyDeleteConfirm),
        ),
      ],
    );
  }
}

enum _Stage { waiting, running, done, failed }

typedef _StageView = ({_Stage state, String detail, double? value});

/// Where loading training history has got: the check of the file, then saving
/// its blocks, then the coach's burns.
typedef _HistoryLoad = ({
  String checked,
  _StageView save,
  _StageView burns,
  bool saved,
  bool finished,
});

/// Stays up while training history loads (FR-TRN-26) and after, until it's
/// closed: each stage with its count and bar, and whether it finished or
/// failed. Nothing disappears on its own. Once the blocks are saved it can be
/// closed, since the server works out the burns without the app.
class _HistoryProgressDialog extends StatelessWidget {
  const _HistoryProgressDialog({required this.load});

  final ValueListenable<_HistoryLoad> load;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return ValueListenableBuilder(
      valueListenable: load,
      builder: (context, now, _) {
        final failed =
            now.save.state == _Stage.failed || now.burns.state == _Stage.failed;
        final closable = now.saved || now.finished;
        return PopScope(
          canPop: closable,
          child: AlertDialog(
            title: Text(
              !now.finished
                  ? l10n.trainingHistoryProgressTitle
                  : failed
                  ? l10n.trainingHistoryFailedTitle
                  : l10n.trainingHistoryDoneTitle,
            ),
            content: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                _StageRow(
                  number: 1,
                  title: l10n.trainingHistoryStageCheck,
                  stage: (state: _Stage.done, detail: now.checked, value: 1),
                ),
                const SizedBox(height: TokenSpace.s16),
                _StageRow(
                  number: 2,
                  title: l10n.trainingHistoryStageSave,
                  stage: now.save,
                ),
                const SizedBox(height: TokenSpace.s16),
                _StageRow(
                  number: 3,
                  title: l10n.trainingHistoryStageBurns,
                  stage: now.burns,
                ),
                if (!now.finished) ...[
                  const SizedBox(height: TokenSpace.s16),
                  Text(
                    now.saved
                        ? l10n.trainingHistoryBurnsOnServer
                        : l10n.trainingHistoryKeepOpen,
                    style: TokenText.bodyS.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
                ],
              ],
            ),
            actions: [
              if (closable)
                TextButton(
                  onPressed: () => Navigator.pop(context),
                  child: Text(l10n.trainingHistoryClose),
                ),
            ],
          ),
        );
      },
    );
  }
}

class _StageRow extends StatelessWidget {
  const _StageRow({
    required this.number,
    required this.title,
    required this.stage,
  });

  final int number;
  final String title;
  final _StageView stage;

  @override
  Widget build(BuildContext context) {
    final (icon, colour) = switch (stage.state) {
      _Stage.waiting => (LucideIcons.circle, TokenColors.textMuted),
      _Stage.running => (LucideIcons.loader, TokenColors.textPrimary),
      _Stage.done => (LucideIcons.circleCheck, TokenColors.accentLight),
      _Stage.failed => (LucideIcons.circleX, TokenColors.statusError),
    };
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Row(
          children: [
            Icon(icon, size: 18, color: colour),
            const SizedBox(width: TokenSpace.s8),
            Expanded(child: Text('$number. $title', style: TokenText.label)),
          ],
        ),
        if (stage.state == _Stage.running) ...[
          const SizedBox(height: TokenSpace.s8),
          LinearProgressIndicator(value: stage.value),
        ],
        if (stage.detail.isNotEmpty) ...[
          const SizedBox(height: TokenSpace.s4),
          Text(
            stage.detail,
            style: TokenText.bodyS.copyWith(
              color: stage.state == _Stage.failed
                  ? TokenColors.statusError
                  : TokenColors.textMuted,
            ),
          ),
        ],
      ],
    );
  }
}
