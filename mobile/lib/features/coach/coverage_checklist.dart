import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import 'coach_features.dart';
import 'coverage.dart';

/// A section's coverage checklist in its reading view (FR-INT-01, FR-INT-05):
/// each item with its status in an icon and in words. Tapping an item sets its
/// status and note; items of your own can be added and removed.
///
/// The guided interview sets statuses as it goes, and an item can be
/// interviewed on its own from its sheet (FR-INT-09).
class CoverageChecklist extends ConsumerWidget {
  const CoverageChecklist({super.key, required this.sectionId});

  final String sectionId;

  /// Runs a change, reloads coverage, and says why in a snackbar if it fails.
  static Future<void> _send(
    BuildContext context,
    WidgetRef ref,
    Future<void> Function(ContextClient api) change,
  ) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    try {
      await change(ref.read(apiProvider).context);
      ref.invalidate(contextCoverageProvider);
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  Future<void> _open(
    BuildContext context,
    WidgetRef ref,
    CoverageItem item,
  ) async {
    final choice = await showModalBottomSheet<_ItemChoice>(
      context: context,
      isScrollControlled: true,
      builder: (_) => _ItemSheet(item: item),
    );
    if (choice == null || !context.mounted) return;
    if (choice.interview) {
      await context.push(
        AppRoutes.coachInterview(sectionId, itemKey: item.key),
      );
      return;
    }
    await _send(
      context,
      ref,
      (api) => choice.remove
          ? api.deleteContextCoverageBySectionIdItemsByItemKey(
              sectionId: sectionId,
              itemKey: item.key!,
            )
          : api.putContextCoverageBySectionIdItemsByItemKey(
              sectionId: sectionId,
              itemKey: item.key!,
              body: SetCoverageItemRequest(
                status: SetCoverageItemRequestStatus.fromJson(
                  choice.status.value,
                ),
                note: choice.note,
              ),
            ),
    );
  }

  Future<void> _add(BuildContext context, WidgetRef ref) async {
    final added = await showDialog<AddCoverageItemRequest>(
      context: context,
      builder: (_) => const _AddItem(),
    );
    if (added == null || !context.mounted) return;
    await _send(
      context,
      ref,
      (api) => api.postContextCoverageBySectionIdItems(
        sectionId: sectionId,
        body: added,
      ),
    );
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final coverage = ref.watch(contextCoverageProvider);
    final section = coverageOf(coverage, sectionId);
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);

    if (section == null) {
      return switch (coverage) {
        AsyncError() when !coverage.isLoading => Row(
          children: [
            Expanded(child: Text(l10n.coverageCantLoad, style: muted)),
            TextButton(
              onPressed: () => ref.invalidate(contextCoverageProvider),
              child: Text(l10n.tryAgain),
            ),
          ],
        ),
        _ => const SizedBox.shrink(),
      };
    }
    final items = section.items ?? const [];

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Row(
          children: [
            Expanded(child: SectionLabel(l10n.coverageHeading)),
            TextButton(
              onPressed: () => _add(context, ref),
              child: Text(l10n.coverageAddItem),
            ),
          ],
        ),
        CoverageMeter(section),
        const SizedBox(height: TokenSpace.s10),
        if (items.isEmpty)
          Text(l10n.coverageNoItems, style: muted)
        else
          GlassCard(
            padding: EdgeInsets.zero,
            child: Column(
              children: [
                for (final (index, item) in items.indexed) ...[
                  if (index > 0) const Divider(height: 1),
                  _ItemRow(item: item, onTap: () => _open(context, ref, item)),
                ],
              ],
            ),
          ),
      ],
    );
  }
}

/// One checklist item: a status icon, the label, and in words its importance,
/// its status and any note.
class _ItemRow extends StatelessWidget {
  const _ItemRow({required this.item, required this.onTap});

  final CoverageItem item;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final status = item.status ?? CoverageItemStatus.notCovered;
    final note = item.note ?? '';
    final done = status == CoverageItemStatus.notRelevant;
    final details = [
      item.importance == CoverageItemImportance.core
          ? l10n.coverageCore1
          : l10n.coverageUseful,
      status.label(l10n),
    ].join(' · ');

    return ListTile(
      onTap: onTap,
      leading: Icon(status.icon, color: status.color),
      title: Text(
        item.label ?? '',
        style: TokenText.bodyS.copyWith(
          color: done ? TokenColors.textMuted : TokenColors.textPrimary,
        ),
      ),
      subtitle: Text(
        note.isEmpty ? details : '$details\n$note',
        style: TokenText.caption.copyWith(color: TokenColors.textMuted),
      ),
    );
  }
}

/// What the user chose in the item sheet.
typedef _ItemChoice = ({
  CoverageItemStatus status,
  String note,
  bool remove,
  bool interview,
});

/// Sets an item's status and note, or removes an item of the user's own.
class _ItemSheet extends StatefulWidget {
  const _ItemSheet({required this.item});

  final CoverageItem item;

  @override
  State<_ItemSheet> createState() => _ItemSheetState();
}

class _ItemSheetState extends State<_ItemSheet> {
  late CoverageItemStatus _status =
      widget.item.status ?? CoverageItemStatus.notCovered;
  late final _note = TextEditingController(text: widget.item.note ?? '');

  static const _choices = [
    CoverageItemStatus.covered,
    CoverageItemStatus.partial,
    CoverageItemStatus.skipped,
    CoverageItemStatus.notRelevant,
    CoverageItemStatus.notCovered,
  ];

  @override
  void dispose() {
    _note.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final item = widget.item;
    final hint = item.hint ?? '';
    final cleared = _status == CoverageItemStatus.notCovered;

    return SafeArea(
      child: Padding(
        padding: EdgeInsets.fromLTRB(
          TokenLayout.screenPaddingX,
          TokenSpace.s16,
          TokenLayout.screenPaddingX,
          TokenSpace.s16 + MediaQuery.viewInsetsOf(context).bottom,
        ),
        child: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(item.label ?? '', style: TokenText.title),
              if (hint.isNotEmpty) ...[
                const SizedBox(height: TokenSpace.s4),
                Text(
                  hint,
                  style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
                ),
              ],
              if (CoachFeatures.interview)
                Align(
                  alignment: Alignment.centerLeft,
                  child: TextButton.icon(
                    icon: const Icon(LucideIcons.messagesSquare),
                    label: Text(l10n.interviewAboutItem),
                    onPressed: () => Navigator.pop<_ItemChoice>(context, (
                      status: _status,
                      note: '',
                      remove: false,
                      interview: true,
                    )),
                  ),
                ),
              const SizedBox(height: TokenSpace.s12),
              RadioGroup<CoverageItemStatus>(
                groupValue: _status,
                onChanged: (status) => setState(() => _status = status!),
                child: Column(
                  children: [
                    for (final status in _choices)
                      RadioListTile<CoverageItemStatus>(
                        value: status,
                        contentPadding: EdgeInsets.zero,
                        title: Text(status.label(l10n)),
                        secondary: Icon(status.icon, color: status.color),
                      ),
                  ],
                ),
              ),
              TextField(
                controller: _note,
                enabled: !cleared,
                maxLength: 500,
                minLines: 1,
                maxLines: 4,
                textCapitalization: TextCapitalization.sentences,
                decoration: InputDecoration(labelText: l10n.coverageNote),
              ),
              const SizedBox(height: TokenSpace.s8),
              Row(
                children: [
                  if (item.custom ?? false)
                    TextButton(
                      onPressed: () => Navigator.pop<_ItemChoice>(context, (
                        status: _status,
                        note: '',
                        remove: true,
                        interview: false,
                      )),
                      child: Text(l10n.coverageRemoveItem),
                    ),
                  const Spacer(),
                  TextButton(
                    onPressed: () => Navigator.pop(context),
                    child: Text(l10n.cancel),
                  ),
                  FilledButton(
                    onPressed: () => Navigator.pop<_ItemChoice>(context, (
                      status: _status,
                      note: cleared ? '' : _note.text.trim(),
                      remove: false,
                      interview: false,
                    )),
                    child: Text(l10n.coverageSave),
                  ),
                ],
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// Asks for a checklist item of the user's own: a label, an optional hint,
/// and whether it's core or useful.
class _AddItem extends StatefulWidget {
  const _AddItem();

  @override
  State<_AddItem> createState() => _AddItemState();
}

class _AddItemState extends State<_AddItem> {
  final _label = TextEditingController();
  final _hint = TextEditingController();
  var _core = false;

  @override
  void dispose() {
    _label.dispose();
    _hint.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final label = _label.text.trim();
    return AlertDialog(
      title: Text(l10n.coverageAddItemTitle),
      content: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          TextField(
            controller: _label,
            autofocus: true,
            maxLength: 120,
            textCapitalization: TextCapitalization.sentences,
            onChanged: (_) => setState(() {}),
            decoration: InputDecoration(
              labelText: l10n.coverageItemLabel,
              counterText: '',
            ),
          ),
          TextField(
            controller: _hint,
            maxLength: 300,
            textCapitalization: TextCapitalization.sentences,
            decoration: InputDecoration(
              labelText: l10n.coverageItemHint,
              counterText: '',
            ),
          ),
          const SizedBox(height: TokenSpace.s8),
          SwitchListTile(
            value: _core,
            contentPadding: EdgeInsets.zero,
            title: Text(l10n.coverageItemCore),
            subtitle: Text(l10n.coverageItemCoreHint),
            onChanged: (core) => setState(() => _core = core),
          ),
        ],
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.pop(context),
          child: Text(l10n.cancel),
        ),
        TextButton(
          onPressed: label.isEmpty
              ? null
              : () => Navigator.pop(
                  context,
                  AddCoverageItemRequest(
                    label: label,
                    hint: _hint.text.trim(),
                    importance: _core
                        ? AddCoverageItemRequestImportance.core
                        : AddCoverageItemRequestImportance.useful,
                  ),
                ),
          child: Text(l10n.coachAddSectionAdd),
        ),
      ],
    );
  }
}
