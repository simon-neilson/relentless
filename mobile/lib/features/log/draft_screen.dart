import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../../ui/task_progress.dart';
import 'day_data.dart';
import 'entry_view.dart';
import 'log_date.dart';
import 'log_settings.dart';
import 'request_progress.dart';
import 'undo.dart';

/// Reviews a draft day by day before saving it (§7.4 Log, FR-BACK-03,
/// FR-BACK-06): each day with its kcal, and items you can leave out, bring
/// back or edit; proposals to accept or reject; then save a day or all of
/// them, with Undo.
class DraftScreen extends ConsumerStatefulWidget {
  const DraftScreen({super.key, required this.draftId, this.embedded = false});

  final String draftId;

  /// Shown inside another screen, such as the chat after a photo, so it has
  /// no app bar of its own.
  final bool embedded;

  @override
  ConsumerState<DraftScreen> createState() => _DraftScreenState();
}

class _DraftScreenState extends ConsumerState<DraftScreen> {
  DraftView? _draft;
  Object? _error;
  bool _busy = false;

  /// While days are saved: the server's side of it.
  RequestFollower? _follower;

  DraftsClient get _drafts => ref.read(apiProvider).drafts;

  @override
  void dispose() {
    _follower?.stop();
    super.dispose();
  }

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    setState(() => _error = null);
    try {
      final draft = await _drafts.getDraftsById(id: widget.draftId);
      if (mounted) setState(() => _draft = draft);
    } on Object catch (error) {
      if (mounted) setState(() => _error = error);
    }
  }

  /// Sends a change and shows the draft as it comes back.
  Future<void> _update(UpdateDraftRequest change) async {
    await _run(() async {
      final draft = await _drafts.patchDraftsById(
        id: widget.draftId,
        body: change,
      );
      if (mounted) setState(() => _draft = draft);
    });
  }

  Future<void> _run(Future<void> Function() change) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    setState(() => _busy = true);
    try {
      await change();
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _item(DraftItemView item, DraftItemChangeOp op) => _update(
    UpdateDraftRequest(
      items: [DraftItemChange(op: op, id: item.id)],
    ),
  );

  Future<void> _edit(DraftItemView item) async {
    final entry = item.entry;
    final changed = await showAppSheet<Map<String, Object?>>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      builder: (_) => _DraftItemSheet(entry: entry),
    );
    if (changed == null) return;
    await _update(
      UpdateDraftRequest(
        items: [
          DraftItemChange(
            op: DraftItemChangeOp.update,
            id: item.id,
            entry: DraftItemChangeEntry.fromJson(changed),
          ),
        ],
      ),
    );
  }

  Future<void> _decide(
    DraftProposal proposal,
    DraftProposalDecisionStatus status,
  ) => _update(
    UpdateDraftRequest(
      proposalDecisions: [
        DraftProposalDecision(id: proposal.id, status: status),
      ],
    ),
  );

  /// Saves the [dates], or every day when null.
  Future<void> _commit(List<String>? dates) async {
    final l10n = AppLocalizations.of(context);
    final follower = RequestFollower(
      ref.read(apiProvider).progress,
      onChange: () {
        if (mounted) setState(() {});
      },
    )..start();
    setState(() => _follower = follower);
    await _run(() async {
      final DraftCommitResult result;
      try {
        result = await _drafts.postDraftsByIdCommit(
          id: widget.draftId,
          body: DraftCommitRequest(dates: dates),
          progress: follower.token,
        );
      } finally {
        follower.stop();
        if (mounted) setState(() => _follower = null);
      }
      ref.read(entriesChangedProvider.notifier).changed();
      if (!mounted) return;
      setState(() => _draft = result.draft);
      showUndoToast(
        context,
        ref,
        message: dates?.length == 1
            ? l10n.draftDaySaved(_shownDay(dates!.single))
            : l10n.draftSaved,
        changesetId: result.changesetId,
        seconds: (ref.read(logSettingsProvider).value ?? const LogSettings())
            .undoSeconds,
      );
    });
  }

  Future<void> _discard() async {
    final l10n = AppLocalizations.of(context);
    final sure = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(l10n.draftDiscardTitle),
        content: Text(l10n.draftDiscardBody),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(false),
            child: Text(MaterialLocalizations.of(context).cancelButtonLabel),
          ),
          TextButton(
            onPressed: () => Navigator.of(context).pop(true),
            child: Text(l10n.draftDiscard),
          ),
        ],
      ),
    );
    if (sure != true || !mounted) return;
    await _run(() async {
      await _drafts.deleteDraftsById(id: widget.draftId);
      if (mounted && !widget.embedded) context.pop();
    });
  }

  static String _shownDay(String date) =>
      DateFormat('EEE d MMM').format(parseIsoDate(date));

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final draft = _draft;
    final body = draft == null
        ? (_error == null
              ? const Center(child: CircularProgressIndicator())
              : ListView(
                  padding: const EdgeInsets.all(TokenLayout.screenPaddingX)
                      .clearSystemBar(context),
                  children: [
                    ErrorMessage(ApiProblem.from(_error!).message(l10n)),
                    TextButton(onPressed: _load, child: Text(l10n.tryAgain)),
                  ],
                ))
        : _review(l10n, draft);
    if (widget.embedded) return body;

    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(draft?.title ?? l10n.draftTitle),
          actions: [
            if (draft?.status == DraftViewStatus.open)
              IconButton(
                icon: const Icon(LucideIcons.trash2),
                tooltip: l10n.draftDiscard,
                onPressed: _busy ? null : _discard,
              ),
          ],
        ),
        body: body,
      ),
    );
  }

  Widget _review(AppLocalizations l10n, DraftView draft) {
    final days = draft.days;
    final proposals = draft.proposals;
    final open = draft.status == DraftViewStatus.open;
    final anyLeft = days.any((day) => day.committed != true);
    return Column(
      children: [
        Expanded(
          child: ListView(
            shrinkWrap: widget.embedded,
            padding: const EdgeInsets.fromLTRB(
              TokenLayout.screenPaddingX,
              TokenSpace.s8,
              TokenLayout.screenPaddingX,
              TokenSpace.s24,
            ),
            children: [
              Text(
                l10n.draftIntro,
                style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
              ),
              const SizedBox(height: TokenLayout.cardGap),
              for (final proposal in proposals) ...[
                _ProposalCard(
                  proposal: proposal,
                  onDecide: open && !_busy
                      ? (status) => _decide(proposal, status)
                      : null,
                ),
                const SizedBox(height: TokenLayout.cardGap),
              ],
              for (final day in days) ...[
                _DayCard(
                  day: day,
                  enabled: open && !_busy,
                  onExclude: (item) => _item(item, DraftItemChangeOp.exclude),
                  onInclude: (item) => _item(item, DraftItemChangeOp.include),
                  onEdit: _edit,
                  onCommit: () => _commit([day.date]),
                ),
                const SizedBox(height: TokenLayout.cardGap),
              ],
            ],
          ),
        ),
        if (open && anyLeft)
          BottomActionBar(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                if (_follower case final follower?) ...[
                  TaskProgress(
                    status: requestStatus(
                      l10n,
                      follower.latest,
                      waiting: l10n.progressSavingEntries,
                      serverSteps: 2,
                      elapsed: follower.elapsed,
                    ),
                  ),
                  const SizedBox(height: TokenSpace.s12),
                ],
                GradientButton(
                  label: days.length == 1
                      ? l10n.draftSaveDay
                      : l10n.draftSaveAll,
                  busy: _busy,
                  onPressed: () => _commit(null),
                ),
              ],
            ),
          ),
      ],
    );
  }
}

/// One day of the draft: its date and kcal, its items, and Save day.
class _DayCard extends StatelessWidget {
  const _DayCard({
    required this.day,
    required this.enabled,
    required this.onExclude,
    required this.onInclude,
    required this.onEdit,
    required this.onCommit,
  });

  final DraftDay day;
  final bool enabled;
  final ValueChanged<DraftItemView> onExclude;
  final ValueChanged<DraftItemView> onInclude;
  final ValueChanged<DraftItemView> onEdit;
  final VoidCallback onCommit;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final date = parseIsoDate(day.date);
    final committed = day.committed == true;
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    return GlassCard(
      padding: const EdgeInsets.fromLTRB(
        TokenSpace.s16,
        TokenSpace.s14,
        TokenSpace.s8,
        TokenSpace.s8,
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      DateFormat('EEEE d MMM').format(date),
                      style: TokenText.title,
                    ),
                    Text(
                      l10n.logKcal(shownNumber((day.kcal).round())),
                      style: muted,
                    ),
                  ],
                ),
              ),
              if (committed)
                Padding(
                  padding: const EdgeInsets.only(right: TokenSpace.s8),
                  child: SectionLabel(
                    l10n.draftDaySavedLabel,
                    color: TokenColors.accentLight,
                  ),
                )
              else
                TextButton(
                  onPressed: enabled ? onCommit : null,
                  child: Text(l10n.draftSaveDay),
                ),
            ],
          ),
          const SizedBox(height: TokenSpace.s4),
          for (final item in day.items)
            _ItemRow(
              item: item,
              enabled: enabled && !committed,
              onExclude: () => onExclude(item),
              onInclude: () => onInclude(item),
              onEdit: () => onEdit(item),
            ),
        ],
      ),
    );
  }
}

class _ItemRow extends StatelessWidget {
  const _ItemRow({
    required this.item,
    required this.enabled,
    required this.onExclude,
    required this.onInclude,
    required this.onEdit,
  });

  final DraftItemView item;
  final bool enabled;
  final VoidCallback onExclude;
  final VoidCallback onInclude;
  final VoidCallback onEdit;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final entry = entryOfDraft(item.entry);
    final excluded = item.status == DraftItemViewStatus.excluded;
    final saved = item.status == DraftItemViewStatus.committed;
    final note = item.note;
    return Opacity(
      opacity: excluded ? 0.5 : 1,
      child: Row(
        children: [
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                EntryRow(entry: entry, onTap: enabled ? onEdit : null),
                if (excluded)
                  Text(
                    l10n.draftLeftOut,
                    style: TokenText.caption.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
                if (note != null && note.isNotEmpty && !excluded)
                  Padding(
                    padding: const EdgeInsets.only(
                      left: 32,
                      bottom: TokenSpace.s4,
                    ),
                    child: Text(
                      note,
                      style: TokenText.caption.copyWith(
                        color: TokenColors.textMuted,
                      ),
                    ),
                  ),
              ],
            ),
          ),
          if (saved)
            const Padding(
              padding: EdgeInsets.all(TokenSpace.s12),
              child: Icon(
                LucideIcons.check,
                size: 18,
                color: TokenColors.accentLight,
              ),
            )
          else if (excluded)
            IconButton(
              tooltip: l10n.draftBringBack,
              icon: const Icon(LucideIcons.undo2),
              onPressed: enabled ? onInclude : null,
            )
          else
            IconButton(
              tooltip: l10n.draftLeaveOut,
              icon: const Icon(LucideIcons.x),
              onPressed: enabled ? onExclude : null,
            ),
        ],
      ),
    );
  }
}

/// Something proposed with the draft, such as the trip for Events
/// (FR-BACK-05), with Accept and Reject.
class _ProposalCard extends StatelessWidget {
  const _ProposalCard({required this.proposal, required this.onDecide});

  final DraftProposal proposal;
  final ValueChanged<DraftProposalDecisionStatus>? onDecide;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    final dates = [proposal.validFrom, proposal.validTo]
        .whereType<String>()
        .map((date) => DateFormat('d MMM').format(parseIsoDate(date)));
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.draftProposal),
          const SizedBox(height: TokenSpace.s8),
          Text(proposal.title, style: TokenText.title),
          if (dates.isNotEmpty) Text(dates.join(' – '), style: muted),
          const SizedBox(height: TokenSpace.s8),
          Text(proposal.body, style: TokenText.bodyS),
          const SizedBox(height: TokenSpace.s10),
          switch (proposal.status) {
            DraftProposalStatus.accepted => SectionLabel(
              l10n.draftAccepted,
              color: TokenColors.accentLight,
            ),
            DraftProposalStatus.rejected => SectionLabel(l10n.draftRejected),
            _ => Row(
              mainAxisAlignment: MainAxisAlignment.end,
              children: [
                TextButton(
                  onPressed: onDecide == null
                      ? null
                      : () => onDecide!(DraftProposalDecisionStatus.rejected),
                  child: Text(l10n.draftReject),
                ),
                TextButton(
                  onPressed: onDecide == null
                      ? null
                      : () => onDecide!(DraftProposalDecisionStatus.accepted),
                  child: Text(l10n.draftAccept),
                ),
              ],
            ),
          },
        ],
      ),
    );
  }
}

/// Edits a draft item's description and amount. Pops the changed entry as
/// JSON, or nothing.
class _DraftItemSheet extends StatefulWidget {
  const _DraftItemSheet({required this.entry});

  final EntryInput entry;

  @override
  State<_DraftItemSheet> createState() => _DraftItemSheetState();
}

class _DraftItemSheetState extends State<_DraftItemSheet> {
  late final _description = TextEditingController(
    text: widget.entry.description ?? '',
  );
  late final _amount = TextEditingController(text: _amountText());

  /// The field the amount lives in: food kcal, activity kcal, or a value.
  (String, String) get _field => switch (widget.entry.kind) {
    EntryInputKind.food => ('food', 'kcal'),
    EntryInputKind.activity => ('activity', 'activeKcal'),
    EntryInputKind.measurement => ('measurement', 'value'),
  };

  String _amountText() {
    final (group, key) = _field;
    final value = (widget.entry.toJson()[group] as Map?)?[key] as num?;
    return value == null ? '' : shownNumber(value).replaceAll(',', '');
  }

  @override
  void dispose() {
    _description.dispose();
    _amount.dispose();
    super.dispose();
  }

  void _save() {
    final json = widget.entry.toJson();
    final description = _description.text.trim();
    if (description.isNotEmpty) json['description'] = description;
    final amount = num.tryParse(_amount.text.trim());
    if (amount != null) {
      final (group, key) = _field;
      json[group] = {...?(json[group] as Map<String, Object?>?), key: amount};
    }
    Navigator.of(context).pop(json);
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return ListView(
      shrinkWrap: true,
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s20,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ),
      children: [
        Text(l10n.draftEditItem, style: TokenText.title),
        const SizedBox(height: TokenSpace.s16),
        TextField(
          controller: _description,
          maxLength: 200,
          decoration: InputDecoration(labelText: l10n.logDescription),
        ),
        const SizedBox(height: TokenSpace.s8),
        TextField(
          controller: _amount,
          keyboardType: const TextInputType.numberWithOptions(decimal: true),
          decoration: InputDecoration(
            labelText: widget.entry.kind == EntryInputKind.measurement
                ? l10n.logValue
                : l10n.logEnergy,
            suffixText: widget.entry.kind == EntryInputKind.measurement
                ? null
                : l10n.logKcalUnit,
          ),
        ),
        const SizedBox(height: TokenSpace.s20),
        GradientButton(label: l10n.logSave, onPressed: _save),
      ],
    );
  }
}

/// A drafted item as an entry, so it shows in the same row as a saved one.
///
/// It isn't saved yet, so the fields only a saved entry has are plain: no id,
/// not deleted or left out, from a back-fill. A measurement's label is its
/// type until it's saved and the server names it.
Entry entryOfDraft(EntryInput input) {
  final json = input.toJson();
  return Entry.fromJson({
    ...json,
    'id': '',
    'createdAt': DateTime.now().toUtc().toIso8601String(),
    'deleted': false,
    'excluded': false,
    'source': EntrySource.backfill.toJson(),
    'assumptions': json['assumptions'] ?? const <String>[],
    'description': json['description'] ?? '',
    'occurredOn': json['occurredOn'] ?? '',
    if (json['activity'] case final Map<String, Object?> activity)
      'activity': {...activity, 'type': activity['type'] ?? ''},
    if (json['measurement'] case final Map<String, Object?> measurement)
      'measurement': {
        ...measurement,
        'definitionVersion': 0,
        'label': measurement['typeKey'] ?? '',
        'typeKey': measurement['typeKey'] ?? '',
        'unit': measurement['unit'] ?? '',
        'valueKind': switch (measurement) {
          {'value2': final Object _} => 'PAIR',
          {'value': null, 'text': final Object _} => 'TEXT',
          _ => 'NUMBER',
        },
      },
  });
}
