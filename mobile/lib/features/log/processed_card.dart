import 'package:flutter/foundation.dart' show Uint8List;
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/markdown_text.dart';
import '../train/weight_units.dart';
import 'entry_class.dart';
import 'entry_view.dart';

/// What a message saved, in one line: the food's energy and macros, then
/// anything else's amount, like "430 kcal · P 5 g · C 40 g · F 28 g" or
/// "101.4 kg". Empty when there's nothing to sum.
String macroSummary(
  AppLocalizations l10n,
  List<Entry> entries, {
  WeightUnit body = WeightUnit.kg,
}) {
  num? kcal, protein, carbs, fat;
  num? add(num? total, num? value) =>
      value == null ? total : (total ?? 0) + value;
  final others = <String>[];
  for (final entry in entries) {
    if (entry.kind == EntryKind.food) {
      final food = entry.food;
      kcal = add(kcal, food?.kcal);
      protein = add(protein, food?.proteinG);
      carbs = add(carbs, food?.carbsG);
      fat = add(fat, food?.fatG);
    } else {
      final amount = entryAmount(l10n, entry, body: body);
      if (amount.isNotEmpty) others.add(amount);
    }
  }
  String grams(num value) => shownNumber(value.round());
  return [
    if (kcal != null) l10n.logKcal(grams(kcal)),
    if (protein != null) l10n.logMacroProtein(grams(protein)),
    if (carbs != null) l10n.logMacroCarbs(grams(carbs)),
    if (fat != null) l10n.logMacroFat(grams(fat)),
    ...others,
  ].join(' · ');
}

/// Where a processed message stands.
enum ProcessedStatus {
  /// Saved: the summary is what was saved.
  saved,

  /// A draft waiting for review.
  draft,

  /// Everything it saved was undone.
  undone,

  /// Everything it saved has been deleted since.
  deleted,

  /// Its draft was discarded.
  discarded,
}

/// A message the coach processed (§7.4 Log, DESIGN.md §6 ProcessedMessage):
/// the person's own words in their bubble, marked up with a tick and what
/// was saved. The coach's explanation, the entries and the actions are
/// folded inside; tapping the bubble opens and closes them.
class ProcessedCard extends StatefulWidget {
  const ProcessedCard({
    super.key,
    required this.text,
    required this.status,
    required this.summary,
    required this.entries,
    required this.notes,
    this.answered = const [],
    this.photos = const [],
    this.photoCount = 0,
    this.drafts = const [],
    this.onEdit,
    this.onDelete,
    this.onUndo,
  });

  /// What the person said, if they said anything.
  final String? text;

  /// The photos sent with it, while the app still has them.
  final List<Uint8List> photos;

  /// How many photos were sent, when there are none to show.
  final int photoCount;

  final ProcessedStatus status;

  /// The one line under the person's words: the macros, or the draft's state.
  final String summary;

  /// Everything saved from it, deleted ones included; only the others show.
  final List<Entry> entries;

  /// The coach's explanation.
  final List<String> notes;

  /// The coach's questions on the way, with the answers.
  final List<({String question, String answer})> answered;

  /// Drafts proposed from it, each with its button: Review or View.
  final List<({String label, String action, VoidCallback onTap})> drafts;

  /// Opens one entry to edit. Null when there's nothing to edit.
  final ValueChanged<Entry>? onEdit;

  /// Deletes what it saved. Null when there's nothing to delete.
  final VoidCallback? onDelete;

  /// Undoes what it saved. Null when there's nothing to undo.
  final VoidCallback? onUndo;

  @override
  State<ProcessedCard> createState() => _ProcessedCardState();
}

class _ProcessedCardState extends State<ProcessedCard> {
  bool _open = false;

  List<Entry> get _live => [
    for (final entry in widget.entries)
      if (entry.deleted != true) entry,
  ];

  Future<void> _edit() async {
    final live = _live;
    final onEdit = widget.onEdit;
    if (onEdit == null || live.isEmpty) return;
    if (live.length == 1) return onEdit(live.single);
    // A toast from the last save would sit over the list.
    ScaffoldMessenger.of(context).hideCurrentSnackBar();
    final picked = await showAppSheet<Entry>(
      context: context,
      useSafeArea: true,
      builder: (context) => _PickEntry(entries: live),
    );
    if (picked != null) onEdit(picked);
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final widget = this.widget;
    final text = widget.text;
    final shownText = text != null && text.isNotEmpty
        ? text
        : widget.photoCount > 0
        ? l10n.logPhotosSemantics(widget.photoCount)
        : '';
    final faded =
        widget.status == ProcessedStatus.undone ||
        widget.status == ProcessedStatus.deleted ||
        widget.status == ProcessedStatus.discarded;
    final (icon, line) = switch (widget.status) {
      ProcessedStatus.saved => (LucideIcons.circleCheck, widget.summary),
      ProcessedStatus.draft => (LucideIcons.listChecks, widget.summary),
      ProcessedStatus.undone => (LucideIcons.undo2, l10n.logUndoneLabel),
      ProcessedStatus.deleted => (LucideIcons.trash2, l10n.dayDeleted),
      ProcessedStatus.discarded => (LucideIcons.circleMinus, widget.summary),
    };
    final hasActions =
        widget.onEdit != null ||
        widget.onDelete != null ||
        widget.onUndo != null ||
        widget.drafts.isNotEmpty;
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);

    final header = Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        if (widget.photos.isNotEmpty) ...[
          Wrap(
            spacing: TokenSpace.s8,
            runSpacing: TokenSpace.s8,
            children: [
              for (final photo in widget.photos)
                ClipRRect(
                  borderRadius: BorderRadius.circular(TokenRadius.chip),
                  child: Image.memory(
                    photo,
                    width: 64,
                    height: 64,
                    fit: BoxFit.cover,
                    excludeFromSemantics: true,
                    errorBuilder: (_, _, _) => Container(
                      width: 64,
                      height: 64,
                      color: TokenColors.surfacePill,
                      child: const Icon(LucideIcons.image),
                    ),
                  ),
                ),
            ],
          ),
          const SizedBox(height: TokenSpace.s8),
        ],
        if (shownText.isNotEmpty) Text(shownText, style: TokenText.body),
        const SizedBox(height: TokenSpace.s8),
        Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            if (widget.status == ProcessedStatus.saved && _live.isNotEmpty)
              _KindChips(entries: _live)
            else
              Icon(
                icon,
                size: 16,
                color: faded ? TokenColors.textMuted : TokenColors.accentLight,
              ),
            const SizedBox(width: TokenSpace.s8),
            Expanded(
              child: Text(
                line,
                style: TokenText.caption.copyWith(
                  fontWeight: FontWeight.w600,
                  color: faded
                      ? TokenColors.textMuted
                      : TokenColors.textPrimary,
                  fontFeatures: const [FontFeature.tabularFigures()],
                ),
              ),
            ),
            const SizedBox(width: TokenSpace.s4),
            Icon(
              _open ? LucideIcons.chevronUp : LucideIcons.chevronDown,
              size: 16,
              color: TokenColors.textMuted,
            ),
          ],
        ),
      ],
    );

    final details = Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        const SizedBox(height: TokenSpace.s10),
        const Divider(height: 1, color: TokenColors.borderGlass),
        for (final note in widget.notes) ...[
          const SizedBox(height: TokenSpace.s10),
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              const Icon(
                LucideIcons.sparkles,
                size: 14,
                color: TokenColors.accentLight,
              ),
              const SizedBox(width: TokenSpace.s8),
              Expanded(child: MarkdownText(note)),
            ],
          ),
        ],
        for (final (:question, :answer) in widget.answered) ...[
          const SizedBox(height: TokenSpace.s10),
          Text(question, style: muted),
          const SizedBox(height: TokenSpace.s4),
          Text(answer, style: TokenText.bodyS),
        ],
        if (_live.isNotEmpty) ...[
          const SizedBox(height: TokenSpace.s4),
          for (final entry in _live)
            EntryRow(
              entry: entry,
              onTap: widget.onEdit == null ? null : () => widget.onEdit!(entry),
            ),
        ],
        for (final draft in widget.drafts)
          Row(
            children: [
              Expanded(child: Text(draft.label, style: muted)),
              TextButton(onPressed: draft.onTap, child: Text(draft.action)),
            ],
          ),
        if (hasActions) ...[
          const SizedBox(height: TokenSpace.s8),
          Wrap(
            spacing: TokenSpace.s8,
            runSpacing: TokenSpace.s8,
            children: [
              if (widget.onEdit != null && _live.isNotEmpty)
                _ActionPill(
                  icon: LucideIcons.pencil,
                  label: l10n.logEditAction,
                  onTap: _edit,
                ),
              if (widget.onDelete != null && _live.isNotEmpty)
                _ActionPill(
                  icon: LucideIcons.trash2,
                  label: l10n.logDeleteAction,
                  onTap: widget.onDelete!,
                ),
              if (widget.onUndo case final onUndo?)
                _ActionPill(
                  icon: LucideIcons.undo2,
                  label: l10n.logUndo,
                  onTap: onUndo,
                ),
            ],
          ),
        ],
      ],
    );

    return Align(
      alignment: AlignmentDirectional.centerEnd,
      child: ConstrainedBox(
        constraints: BoxConstraints(
          maxWidth: MediaQuery.sizeOf(context).width * (_open ? 0.9 : 0.8),
        ),
        child: Container(
          decoration: BoxDecoration(
            color: TokenColors.userBubbleFill,
            border: Border.all(
              color: TokenColors.userBubbleBorder,
              width: TokenColors.userBubbleBorderWidth,
            ),
            borderRadius: const BorderRadius.only(
              topLeft: Radius.circular(TokenRadius.tile),
              topRight: Radius.circular(TokenRadius.tile),
              bottomLeft: Radius.circular(TokenRadius.tile),
              bottomRight: Radius.circular(TokenSpace.s4),
            ),
          ),
          child: Material(
            type: MaterialType.transparency,
            child: AnimatedSize(
              duration: MediaQuery.of(context).disableAnimations
                  ? Duration.zero
                  : TokenMotion.base,
              curve: TokenMotion.ease,
              alignment: Alignment.topCenter,
              child: Padding(
                padding: const EdgeInsets.symmetric(
                  horizontal: TokenSpace.s14,
                  vertical: TokenSpace.s10,
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Semantics(
                      button: true,
                      expanded: _open,
                      label: [
                        shownText,
                        if (widget.status == ProcessedStatus.saved)
                          ..._kindLabels(l10n, _live),
                        line,
                      ].where((part) => part.isNotEmpty).join('. '),
                      hint: _open
                          ? l10n.logProcessedHideHint
                          : l10n.logProcessedShowHint,
                      excludeSemantics: true,
                      child: InkWell(
                        onTap: () => setState(() => _open = !_open),
                        borderRadius: BorderRadius.circular(TokenRadius.chip),
                        child: ConstrainedBox(
                          constraints: const BoxConstraints(
                            minHeight: TokenLayout.minTouchTarget,
                          ),
                          child: header,
                        ),
                      ),
                    ),
                    if (_open) details,
                  ],
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}

/// A small pill button inside a processed message: Edit, Delete or Undo.
class _ActionPill extends StatelessWidget {
  const _ActionPill({
    required this.icon,
    required this.label,
    required this.onTap,
  });

  final IconData icon;
  final String label;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      button: true,
      label: label,
      excludeSemantics: true,
      child: InkWell(
        onTap: onTap,
        customBorder: const StadiumBorder(),
        child: ConstrainedBox(
          constraints: const BoxConstraints(
            minHeight: TokenLayout.minTouchTarget,
          ),
          child: Center(
            widthFactor: 1,
            child: Container(
              padding: const EdgeInsets.symmetric(
                horizontal: TokenSpace.s12,
                vertical: TokenSpace.s8,
              ),
              decoration: ShapeDecoration(
                color: TokenColors.surfacePill,
                shape: StadiumBorder(
                  side: BorderSide(color: TokenColors.borderGlass),
                ),
              ),
              child: Row(
                mainAxisSize: MainAxisSize.min,
                children: [
                  Icon(icon, size: 14),
                  const SizedBox(width: TokenSpace.s4),
                  Text(label, style: TokenText.caption),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}

/// Picks which of a message's entries to edit.
class _PickEntry extends StatelessWidget {
  const _PickEntry({required this.entries});

  final List<Entry> entries;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return SafeArea(
      child: Padding(
        padding: const EdgeInsets.fromLTRB(
          TokenLayout.screenPaddingX,
          TokenSpace.s16,
          TokenLayout.screenPaddingX,
          TokenSpace.s16,
        ),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(l10n.logPickEntryToEdit, style: TokenText.title),
            const SizedBox(height: TokenSpace.s8),
            Flexible(
              child: ListView(
                shrinkWrap: true,
                children: [
                  for (final entry in entries)
                    EntryRow(
                      entry: entry,
                      onTap: () => Navigator.of(context).pop(entry),
                    ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// The distinct classes and kinds in [entries], as screen readers hear them.
List<String> _kindLabels(AppLocalizations l10n, List<Entry> entries) =>
    {for (final entry in entries) entryKindSemantics(l10n, entry)}.toList();

/// The kinds a message saved, as small chips in front of its summary
/// (NFR-UX-09): up to three, then "+2".
class _KindChips extends StatelessWidget {
  const _KindChips({required this.entries});

  final List<Entry> entries;

  static const _shown = 3;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final seen = <(EntryClass, IconData)>{};
    final chips = <Entry>[
      for (final entry in entries)
        if (seen.add((entryClassOf(entry), entryIconOf(entry)))) entry,
    ];
    final more = chips.length - _shown;
    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        for (final entry in chips.take(_shown))
          Padding(
            padding: const EdgeInsetsDirectional.only(end: TokenSpace.s4),
            child: EntryKindChip(entry: entry, size: 20),
          ),
        if (more > 0)
          Padding(
            padding: const EdgeInsetsDirectional.only(end: TokenSpace.s4),
            child: Text(
              l10n.entryKindsMore(more),
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ),
      ],
    );
  }
}
