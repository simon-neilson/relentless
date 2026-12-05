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

part 'data_privacy_delete.dart';
part 'data_privacy_history.dart';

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
      final confirmed = await _confirmTrainingHistory(l10n, check);
      if (confirmed != true || !mounted) return;
      await _runTrainingHistory(l10n, imports, file, check);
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

  /// What the dry run found, for the person to confirm before the load.
  Future<bool?> _confirmTrainingHistory(
    AppLocalizations l10n,
    TrainingHistoryResult check,
  ) => showDialog<bool>(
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

  /// The load itself, in its progress panel: the blocks saved, then the
  /// burns followed while the panel is open.
  Future<void> _runTrainingHistory(
    AppLocalizations l10n,
    TrainingHistoryImportApi imports,
    Uint8List file,
    TrainingHistoryResult check,
  ) async {
    final run = _HistoryRun(
      l10n,
      l10n.trainingHistoryChecked(
        check.blocksAdded,
        check.sessionsAdded,
        check.setsAdded,
      ),
    );
    unawaited(
      showDialog<void>(
        context: context,
        barrierDismissible: false,
        builder: (_) => _HistoryProgressDialog(load: run.load),
      ).whenComplete(() => run.closed = true),
    );
    final TrainingHistoryResult loaded;
    try {
      loaded = await imports.load(file, onBlock: run.saving);
    } on Object catch (error) {
      run.saveFailed(error);
      return;
    }
    // The server works out the burns, so they finish even if this is
    // closed; the panel follows along while it's open.
    run.saved(loaded);
    // The tool is free again; the panel carries the burns.
    if (mounted) setState(() => _loadingHistory = false);
    final left = await imports.estimateBurns(
      stop: () => run.closed,
      onProgress: run.burning,
    );
    if (run.closed) return;
    run.burnsFinished(left);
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
    final demo = ref.watch(demoAccountProvider);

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
            ..._consents(l10n),
            // Sharing with a manager (FR-SHR-04), while the server offers it.
            // A demo account can't share (FR-SHR-12).
            if (!demo)
              if (ref.watch(sharingProvider).value case final sharing?)
                ..._sharing(l10n, sharing),
            const SizedBox(height: TokenSpace.s24),
            ..._yourData(l10n, demo: demo),
            // Loading files is closed to a demo account (FR-ACC-12).
            if (ref.watch(testingToolsProvider) && !demo) ...[
              const SizedBox(height: TokenSpace.s24),
              ..._testingTools(l10n),
            ],
          ],
        ),
      ),
    );
  }

  static const _gap = SizedBox(height: TokenLayout.cardGap);

  List<Widget> _consents(AppLocalizations l10n) => [
    SettingAnchor(
      id: 'privacy.consents',
      child: SectionLabel(l10n.privacyConsentsHeading),
    ),
    _gap,
    ...switch (ref.watch(consentsProvider)) {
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
  ];

  List<Widget> _sharing(AppLocalizations l10n, SharingResponse sharing) => [
    const SizedBox(height: TokenSpace.s24),
    SectionLabel(l10n.sharingTitle),
    _gap,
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
  ];

  List<Widget> _yourData(AppLocalizations l10n, {required bool demo}) => [
    SettingAnchor(
      id: 'privacy.export',
      child: SectionLabel(l10n.privacyYourDataHeading),
    ),
    _gap,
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
          if (!demo) ...[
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
  ];

  List<Widget> _testingTools(AppLocalizations l10n) => [
    SettingAnchor(
      id: 'help.testingTools',
      child: SectionLabel(l10n.testingToolsHeading),
    ),
    _gap,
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
  ];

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
