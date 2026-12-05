import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_config.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import '../today/goals_data.dart';

/// After a section's text is saved, asks for changes to the goals it holds
/// (FR-CTX-06, D78). What's found waits on Today's To check, which reloads,
/// and a snackbar says how many wait, with a way there. A section that holds
/// no goals answers at once, and nothing is said.
Future<void> checkGoalsAfterSave(
  ProviderContainer providers,
  String sectionId, {
  required ScaffoldMessengerState messenger,
  required AppLocalizations l10n,
  required GoRouter router,
}) async {
  try {
    final found = await providers
        .read(apiProvider)
        .targets
        .postContextSectionsBySectionIdTargetsAfterSave(
          options: aiCall,
          sectionId: sectionId,
        );
    if (!(found.checked ?? false)) return;
    providers.read(goalsChangedProvider.notifier).changed();
    final waiting = found.waiting ?? 0;
    messenger
      ..hideCurrentSnackBar()
      ..showSnackBar(
        SnackBar(
          content: Text(
            waiting > 0
                ? l10n.goalChangesWaiting(waiting)
                : l10n.goalChangesNone,
          ),
          action: waiting > 0
              ? SnackBarAction(
                  label: l10n.goalChangesShow,
                  onPressed: () => router.go(AppRoutes.today),
                )
              : null,
        ),
      );
  } on Object catch (error) {
    messenger.showSnackBar(
      SnackBar(
        content: Text(
          l10n.goalChangesFailed(ApiProblem.from(error).message(l10n)),
        ),
      ),
    );
  }
}

/// One section's derived targets (FR-CTX-06), in every status.
final sectionTargetsProvider = FutureProvider.autoDispose
    .family<List<Target>, String>((ref, sectionId) async {
      final response = await ref
          .watch(apiProvider)
          .targets
          .getContextTargets(sectionId: sectionId);
      return response.targets ?? const [];
    }, retry: (_, _) => null);

extension TargetCopy on TargetStatus {
  String label(AppLocalizations l10n) => switch (this) {
    TargetStatus.proposed => l10n.targetProposed,
    TargetStatus.confirmed => l10n.targetConfirmed,
    TargetStatus.rejected => l10n.targetRejected,
    TargetStatus.retired => l10n.targetRetired,
  };

  IconData get icon => switch (this) {
    TargetStatus.confirmed => LucideIcons.circleCheck,
    TargetStatus.proposed => LucideIcons.sparkles,
    _ => LucideIcons.circleSlash,
  };
}

/// A section's targets in its reading view: what the coach suggested, to
/// confirm, edit or reject, and those confirmed. Only confirmed targets reach
/// the coach and your charts (FR-CTX-06).
class TargetsPanel extends ConsumerStatefulWidget {
  const TargetsPanel({
    super.key,
    required this.sectionId,
    required this.hasText,
  });

  final String sectionId;

  /// The section says something, so the coach can look for targets in it.
  final bool hasText;

  @override
  ConsumerState<TargetsPanel> createState() => _TargetsPanelState();
}

class _TargetsPanelState extends ConsumerState<TargetsPanel> {
  bool _suggesting = false;

  TargetsClient get _api => ref.read(apiProvider).targets;

  Future<void> _send(Future<void> Function() change) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    try {
      await change();
      ref.invalidate(sectionTargetsProvider(widget.sectionId));
      // A confirmed target is a goal, so Today and the goal pages reload.
      ref.read(goalsChangedProvider.notifier).changed();
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  Future<void> _suggest(int before) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    setState(() => _suggesting = true);
    await _send(() async {
      final response = await _api.postContextSectionsBySectionIdTargetsPropose(
        options: aiCall,
        sectionId: widget.sectionId,
      );
      if ((response.targets?.length ?? 0) <= before) {
        messenger.showSnackBar(SnackBar(content: Text(l10n.targetsNoneFound)));
      }
    });
    if (mounted) setState(() => _suggesting = false);
  }

  Future<void> _add() async {
    final made = await showDialog<_TargetFields>(
      context: context,
      builder: (_) => const _TargetDialog(),
    );
    if (made == null) return;
    await _send(
      () => _api.postContextSectionsBySectionIdTargets(
        sectionId: widget.sectionId,
        body: CreateTargetRequest(
          name: made.name,
          metric: made.metric,
          comparator: CreateTargetRequestComparator.fromJson(made.comparator),
          value: made.value,
          valueHigh: made.valueHigh,
          unit: made.unit,
          cadence: CreateTargetRequestCadence.fromJson(made.cadence),
          validTo: made.validTo,
        ),
      ),
    );
  }

  Future<void> _open(Target target) async {
    final l10n = AppLocalizations.of(context);
    final action = await showAppSheet<String>(
      context: context,
      isScrollControlled: true,
      builder: (context) => SafeArea(
        child: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Padding(
                padding: const EdgeInsets.all(TokenSpace.s18),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(target.summary ?? '', style: TokenText.title),
                    if ((target.rationale ?? '').isNotEmpty) ...[
                      const SizedBox(height: TokenSpace.s4),
                      Text(
                        target.rationale!,
                        style: TokenText.bodyS.copyWith(
                          color: TokenColors.textMuted,
                        ),
                      ),
                    ],
                  ],
                ),
              ),
              if (target.status != TargetStatus.confirmed)
                ListTile(
                  leading: const Icon(LucideIcons.circleCheck),
                  title: Text(l10n.targetConfirm),
                  onTap: () => Navigator.pop(context, 'confirm'),
                ),
              ListTile(
                leading: const Icon(LucideIcons.pencil),
                title: Text(l10n.targetEdit),
                onTap: () => Navigator.pop(context, 'edit'),
              ),
              if (target.status == TargetStatus.proposed)
                ListTile(
                  leading: const Icon(LucideIcons.x),
                  title: Text(l10n.targetReject),
                  onTap: () => Navigator.pop(context, 'reject'),
                ),
              if (target.status == TargetStatus.confirmed)
                ListTile(
                  leading: const Icon(LucideIcons.archive),
                  title: Text(l10n.targetRetire),
                  onTap: () => Navigator.pop(context, 'retire'),
                ),
              ListTile(
                leading: const Icon(LucideIcons.trash2),
                title: Text(l10n.targetDelete),
                onTap: () => Navigator.pop(context, 'delete'),
              ),
            ],
          ),
        ),
      ),
    );
    if (action == null || !mounted) return;
    final id = target.id!;
    final version = target.version ?? 1;
    Future<void> status(UpdateTargetRequestStatus status) => _send(
      () => _api.patchContextTargetsById(
        id: id,
        body: UpdateTargetRequest(expectedVersion: version, status: status),
      ),
    );
    switch (action) {
      case 'confirm':
        await status(UpdateTargetRequestStatus.confirmed);
      case 'reject':
        await status(UpdateTargetRequestStatus.rejected);
      case 'retire':
        await status(UpdateTargetRequestStatus.retired);
      case 'delete':
        await _send(() => _api.deleteContextTargetsById(id: id));
      case 'edit':
        final edited = await showDialog<_TargetFields>(
          context: context,
          builder: (_) => _TargetDialog(target: target),
        );
        if (edited == null) return;
        await _send(
          () => _api.patchContextTargetsById(
            id: id,
            body: UpdateTargetRequest(
              expectedVersion: version,
              name: edited.name,
              comparator: UpdateTargetRequestComparator.fromJson(
                edited.comparator,
              ),
              value: edited.value,
              valueHigh: edited.valueHigh,
              unit: edited.unit,
              cadence: UpdateTargetRequestCadence.fromJson(edited.cadence),
              validity: Validity(from: target.validFrom, to: edited.validTo),
              // Saving an edit to a suggestion confirms it.
              status: target.status == TargetStatus.proposed
                  ? UpdateTargetRequestStatus.confirmed
                  : null,
            ),
          ),
        );
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final targets = ref.watch(sectionTargetsProvider(widget.sectionId));
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    final shown = (targets.value ?? const <Target>[])
        .where(
          (t) =>
              t.status == TargetStatus.proposed ||
              t.status == TargetStatus.confirmed,
        )
        .toList();

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Row(
          children: [
            Expanded(child: SectionLabel(l10n.targetsHeading)),
            TextButton(onPressed: _add, child: Text(l10n.targetsAdd)),
          ],
        ),
        const SizedBox(height: TokenSpace.s4),
        if (targets.hasError)
          Text(ApiProblem.from(targets.error!).message(l10n), style: muted)
        else if (targets.value != null && shown.isEmpty)
          Text(l10n.targetsNone, style: muted),
        for (final target in shown) ...[
          _TargetCard(target: target, onTap: () => _open(target)),
          const SizedBox(height: TokenSpace.s8),
        ],
        if (widget.hasText)
          Align(
            alignment: Alignment.centerLeft,
            child: TextButton.icon(
              icon: _suggesting
                  ? const SizedBox.square(
                      dimension: 16,
                      child: CircularProgressIndicator(strokeWidth: 2),
                    )
                  : const Icon(LucideIcons.sparkles),
              label: Text(
                _suggesting ? l10n.targetsSuggesting : l10n.targetsSuggest,
              ),
              onPressed: _suggesting
                  ? null
                  : () => _suggest(targets.value?.length ?? 0),
            ),
          ),
      ],
    );
  }
}

class _TargetCard extends StatelessWidget {
  const _TargetCard({required this.target, required this.onTap});

  final Target target;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final status = target.status ?? TargetStatus.proposed;
    final confirmed = status == TargetStatus.confirmed;
    return GlassCard(
      padding: EdgeInsets.zero,
      child: InkWell(
        onTap: onTap,
        child: Padding(
          padding: const EdgeInsets.all(TokenSpace.s14),
          child: Row(
            children: [
              Icon(
                status.icon,
                size: 20,
                color: confirmed
                    ? TokenColors.accentLight
                    : TokenColors.textMuted,
              ),
              const SizedBox(width: TokenSpace.s12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(target.summary ?? '', style: TokenText.bodyS),
                    const SizedBox(height: TokenSpace.s4),
                    Text(
                      status.label(l10n),
                      style: TokenText.caption.copyWith(
                        color: TokenColors.textMuted,
                      ),
                    ),
                    if (target.sourceChanged ?? false) ...[
                      const SizedBox(height: TokenSpace.s4),
                      Text(
                        l10n.targetSourceChanged,
                        style: TokenText.caption.copyWith(
                          color: TokenColors.statusWarning,
                        ),
                      ),
                    ],
                  ],
                ),
              ),
              const Icon(LucideIcons.chevronRight, size: 18),
            ],
          ),
        ),
      ),
    );
  }
}

/// What the target dialog hands back. Comparator and cadence are the API's
/// values, such as `AT_LEAST` and `DAILY`.
class _TargetFields {
  const _TargetFields({
    required this.name,
    required this.metric,
    required this.comparator,
    required this.value,
    required this.valueHigh,
    required this.unit,
    required this.cadence,
    required this.validTo,
  });

  final String name;
  final String metric;
  final String comparator;
  final num value;
  final num? valueHigh;
  final String unit;
  final String cadence;
  final String? validTo;
}

/// Adds a target of your own, or edits one, in plain words: what you want to
/// change, the target and by when (FR-CTX-06).
class _TargetDialog extends StatefulWidget {
  const _TargetDialog({this.target});

  final Target? target;

  @override
  State<_TargetDialog> createState() => _TargetDialogState();
}

class _TargetDialogState extends State<_TargetDialog> {
  late final _name = TextEditingController(text: widget.target?.name);
  late final _value = TextEditingController(
    text: widget.target?.value?.toString(),
  );
  late final _high = TextEditingController(
    text: widget.target?.valueHigh?.toString(),
  );
  late final _unit = TextEditingController(text: widget.target?.unit);
  late String _comparator = widget.target?.comparator?.value ?? 'AT_LEAST';
  late String _cadence = widget.target?.cadence?.value ?? 'DAILY';
  late DateTime? _due = widget.target?.validTo == null
      ? null
      : DateTime.tryParse(widget.target!.validTo!);

  @override
  void dispose() {
    for (final c in [_name, _value, _high, _unit]) {
      c.dispose();
    }
    super.dispose();
  }

  static num? _number(TextEditingController c) =>
      num.tryParse(c.text.replaceAll(',', '').trim());

  /// A metric key from what the person typed, such as "Daily protein" →
  /// `daily_protein`.
  static String _key(String text) => text
      .toLowerCase()
      .replaceAll(RegExp('[^a-z0-9_.]+'), '_')
      .replaceAll(RegExp('^[^a-z]+'), '')
      .replaceAll(RegExp(r'_+$'), '');

  _TargetFields? get _fields {
    final name = _name.text.trim();
    final value = _number(_value);
    final high = _comparator == 'BETWEEN' ? _number(_high) : null;
    // The key is worked out from the name: the person never sees "metric".
    final metric = widget.target?.metric ?? _key(name);
    if (name.isEmpty || value == null || metric.isEmpty) return null;
    if (_comparator == 'BETWEEN' && (high == null || high < value)) return null;
    if (_cadence == 'BY_DATE' && _due == null) return null;
    return _TargetFields(
      name: name,
      metric: metric.length > 60 ? metric.substring(0, 60) : metric,
      comparator: _comparator,
      value: value,
      valueHigh: high,
      unit: _unit.text.trim(),
      cadence: _cadence,
      validTo: _cadence == 'BY_DATE' || widget.target?.validTo != null
          ? (_due == null ? null : DateFormat('yyyy-MM-dd').format(_due!))
          : null,
    );
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    void changed(String _) => setState(() {});
    return AlertDialog(
      title: Text(widget.target == null ? l10n.targetsAdd : l10n.targetEdit),
      content: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            TextField(
              controller: _name,
              onChanged: changed,
              textCapitalization: TextCapitalization.sentences,
              decoration: InputDecoration(labelText: l10n.targetName),
            ),
            DropdownButtonFormField<String>(
              initialValue: _comparator,
              decoration: InputDecoration(labelText: l10n.targetComparator),
              items: [
                DropdownMenuItem(
                  value: 'AT_LEAST',
                  child: Text(l10n.targetAtLeast),
                ),
                DropdownMenuItem(
                  value: 'AT_MOST',
                  child: Text(l10n.targetAtMost),
                ),
                DropdownMenuItem(value: 'EQUAL', child: Text(l10n.targetEqual)),
                DropdownMenuItem(
                  value: 'BETWEEN',
                  child: Text(l10n.targetBetween),
                ),
              ],
              onChanged: (v) => setState(() => _comparator = v ?? _comparator),
            ),
            TextField(
              controller: _value,
              onChanged: changed,
              keyboardType: const TextInputType.numberWithOptions(
                decimal: true,
                signed: true,
              ),
              decoration: InputDecoration(labelText: l10n.targetValue),
            ),
            if (_comparator == 'BETWEEN')
              TextField(
                controller: _high,
                onChanged: changed,
                keyboardType: const TextInputType.numberWithOptions(
                  decimal: true,
                  signed: true,
                ),
                decoration: InputDecoration(labelText: l10n.targetValueHigh),
              ),
            TextField(
              controller: _unit,
              onChanged: changed,
              decoration: InputDecoration(labelText: l10n.targetUnit),
            ),
            DropdownButtonFormField<String>(
              initialValue: _cadence,
              decoration: InputDecoration(labelText: l10n.targetCadence),
              items: [
                DropdownMenuItem(value: 'DAILY', child: Text(l10n.targetDaily)),
                DropdownMenuItem(
                  value: 'WEEKLY',
                  child: Text(l10n.targetWeekly),
                ),
                DropdownMenuItem(
                  value: 'BY_DATE',
                  child: Text(l10n.targetByDate),
                ),
                DropdownMenuItem(
                  value: 'ONGOING',
                  child: Text(l10n.targetOngoing),
                ),
              ],
              onChanged: (v) => setState(() => _cadence = v ?? _cadence),
            ),
            if (_cadence == 'BY_DATE') ...[
              const SizedBox(height: TokenSpace.s12),
              OutlinedButton.icon(
                icon: const Icon(LucideIcons.calendar),
                label: Text(
                  _due == null
                      ? l10n.targetDueDate
                      : DateFormat('d MMM yyyy').format(_due!),
                ),
                onPressed: () async {
                  final now = DateTime.now();
                  final picked = await showDatePicker(
                    context: context,
                    initialDate: _due ?? now,
                    firstDate: DateTime(now.year - 5),
                    lastDate: DateTime(now.year + 20),
                  );
                  if (picked != null) setState(() => _due = picked);
                },
              ),
            ],
          ],
        ),
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.pop(context),
          child: Text(l10n.cancel),
        ),
        TextButton(
          onPressed: _fields == null
              ? null
              : () => Navigator.pop(context, _fields),
          child: Text(l10n.targetSave),
        ),
      ],
    );
  }
}
