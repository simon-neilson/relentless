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
import '../../ui/session_icons.dart';
import '../shell/session_menu.dart';
import 'session_kinds_providers.dart';
import 'set_quantities.dart';

/// Your session categories and their types (FR-TRN-39): add, rename, edit,
/// move and archive them, and answer what the coach or Log proposed.
/// Archived ones keep their history and can come back.
class SessionKindsScreen extends ConsumerWidget {
  const SessionKindsScreen({super.key});

  /// Runs [call], refreshes the list and says [done], or what went wrong.
  static Future<bool> _run(
    BuildContext context,
    WidgetRef ref,
    Future<Object?> Function(SessionCategoriesClient api) call,
    String done,
  ) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    try {
      await call(ref.read(apiProvider).sessionCategories);
      // Adding a type puts its category in the menu (FR-TRN-46).
      ref
        ..invalidate(sessionCatalogProvider)
        ..invalidate(sessionProposalsProvider)
        ..invalidate(sessionMenuProvider);
      messenger.showSnackBar(SnackBar(content: Text(done)));
      return true;
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
      return false;
    }
  }

  Future<void> _addCategory(BuildContext context, WidgetRef ref) async {
    final l10n = AppLocalizations.of(context);
    final form = await showAppSheet<_CategoryValues>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      builder: (_) => const _CategoryForm(),
    );
    if (form == null || !context.mounted) return;
    await _run(
      context,
      ref,
      (api) => api.postSessionCategories(
        body: SessionCategoryInput(
          name: form.name,
          icon: form.icon,
          description: form.description,
          burnsEnergy: form.burnsEnergy,
          exercise: form.exercise,
          coachBrief: form.coachBrief,
          prompts: form.prompts,
        ),
      ),
      l10n.kindsSaved(form.name),
    );
  }

  Future<void> _editCategory(
    BuildContext context,
    WidgetRef ref,
    SessionCategoryView category,
  ) async {
    final l10n = AppLocalizations.of(context);
    final form = await showAppSheet<_CategoryValues>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      builder: (_) => _CategoryForm(category: category),
    );
    if (form == null || !context.mounted) return;
    await _run(
      context,
      ref,
      (api) => api.patchSessionCategoriesByCategoryId(
        categoryId: category.id!,
        body: UpdateSessionCategoryRequest(
          name: form.name,
          icon: form.icon,
          description: form.description ?? '',
          burnsEnergy: form.burnsEnergy,
          exercise: form.exercise,
          coachBrief: form.coachBrief ?? '',
          prompts: form.prompts,
        ),
      ),
      l10n.kindsSaved(form.name),
    );
  }

  Future<void> _archiveCategory(
    BuildContext context,
    WidgetRef ref,
    SessionCategoryView category, {
    required bool archived,
  }) {
    final l10n = AppLocalizations.of(context);
    final name = category.name ?? '';
    return _run(
      context,
      ref,
      (api) => api.patchSessionCategoriesByCategoryId(
        categoryId: category.id!,
        body: UpdateSessionCategoryRequest(archived: archived),
      ),
      archived ? l10n.kindsArchivedToast(name) : l10n.kindsRestoredToast(name),
    );
  }

  Future<void> _addType(
    BuildContext context,
    WidgetRef ref,
    SessionCategoryView category,
    List<SessionCategoryView> categories,
  ) async {
    final l10n = AppLocalizations.of(context);
    final form = await showAppSheet<_TypeValues>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      builder: (_) =>
          _TypeForm(category: category, categories: liveCategories(categories)),
    );
    if (form == null || !context.mounted) return;
    await _run(
      context,
      ref,
      (api) => api.postSessionCategoriesByCategoryIdTypes(
        categoryId: form.categoryId,
        body: SessionTypeInput(
          name: form.name,
          icon: form.icon,
          aliases: form.aliases,
          setRecords: form.records,
          burnsEnergy: form.ownSwitches ? form.burnsEnergy : null,
          exercise: form.ownSwitches ? form.exercise : null,
          prompts: form.ownSwitches ? form.prompts : null,
        ),
      ),
      l10n.kindsSaved(form.name),
    );
  }

  Future<void> _editType(
    BuildContext context,
    WidgetRef ref,
    SessionKind kind,
    List<SessionCategoryView> categories,
  ) async {
    final l10n = AppLocalizations.of(context);
    final form = await showAppSheet<_TypeValues>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      builder: (_) => _TypeForm(
        category: kind.category,
        categories: liveCategories(categories),
        type: kind.type,
      ),
    );
    if (form == null || !context.mounted) return;
    if (form.archive) {
      await _archiveType(context, ref, kind.type, archived: true);
      return;
    }
    await _run(
      context,
      ref,
      (api) => api.patchSessionCategoriesTypesByTypeId(
        typeId: kind.type.id!,
        body: UpdateSessionTypeRequest(
          name: form.name,
          icon: form.icon,
          aliases: form.aliases,
          setRecords: form.records,
          categoryId: form.categoryId == kind.category.id
              ? null
              : form.categoryId,
          followCategory: form.ownSwitches ? null : true,
          burnsEnergy: form.ownSwitches ? form.burnsEnergy : null,
          exercise: form.ownSwitches ? form.exercise : null,
          prompts: form.ownSwitches ? form.prompts : null,
        ),
      ),
      l10n.kindsSaved(form.name),
    );
  }

  Future<void> _archiveType(
    BuildContext context,
    WidgetRef ref,
    SessionTypeView type, {
    required bool archived,
  }) {
    final l10n = AppLocalizations.of(context);
    final name = type.name ?? '';
    return _run(
      context,
      ref,
      (api) => api.patchSessionCategoriesTypesByTypeId(
        typeId: type.id!,
        body: UpdateSessionTypeRequest(archived: archived),
      ),
      archived ? l10n.kindsArchivedToast(name) : l10n.kindsRestoredToast(name),
    );
  }

  Future<void> _answer(
    BuildContext context,
    WidgetRef ref,
    SessionProposalView proposal, {
    required bool accept,
  }) {
    final l10n = AppLocalizations.of(context);
    final name =
        proposal.type?.name ??
        proposal.category?.name ??
        kindOf(
          ref.read(sessionCategoriesProvider).value ?? const [],
          proposal.typeId,
        )?.type.name ??
        '';
    return _run(
      context,
      ref,
      (api) => accept
          ? api.postSessionCategoriesProposalsByProposalIdAccept(
              proposalId: proposal.id!,
            )
          : api.postSessionCategoriesProposalsByProposalIdReject(
              proposalId: proposal.id!,
            ),
      accept ? l10n.kindsAccepted(name) : l10n.kindsRejected,
    );
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final all = ref.watch(sessionCategoriesProvider);
    final proposals =
        ref.watch(sessionProposalsProvider).value ??
        const <SessionProposalView>[];
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.kindsTitle),
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ).clearSystemBar(context),
          children: [
            Text(
              l10n.kindsIntro,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
            const SizedBox(height: TokenSpace.s12),
            ...switch (all) {
              AsyncData(:final value) => [
                if (proposals.isNotEmpty) ...[
                  SectionLabel(l10n.kindsProposals),
                  const SizedBox(height: TokenSpace.s8),
                  for (final proposal in proposals) ...[
                    ProposalCard(
                      proposal: proposal,
                      categories: value,
                      onAccept: () =>
                          _answer(context, ref, proposal, accept: true),
                      onReject: () =>
                          _answer(context, ref, proposal, accept: false),
                    ),
                    const SizedBox(height: TokenLayout.cardGap),
                  ],
                  const SizedBox(height: TokenSpace.s8),
                ],
                Align(
                  alignment: AlignmentDirectional.centerStart,
                  child: OutlinedButton.icon(
                    onPressed: () => _addCategory(context, ref),
                    icon: const Icon(LucideIcons.plus),
                    label: Text(l10n.kindsAddCategory),
                  ),
                ),
                const SizedBox(height: TokenLayout.cardGap),
                for (final category in liveCategories(value)) ...[
                  _CategoryCard(
                    category: category,
                    onEdit: () => _editCategory(context, ref, category),
                    onArchive: () => _archiveCategory(
                      context,
                      ref,
                      category,
                      archived: true,
                    ),
                    onAddType: () => _addType(context, ref, category, value),
                    onType: (type) => _editType(context, ref, (
                      category: category,
                      type: type,
                    ), value),
                  ),
                  const SizedBox(height: TokenLayout.cardGap),
                ],
                ..._archived(context, ref, value),
              ],
              AsyncError(:final error) when !all.isLoading => [
                ErrorMessage(ApiProblem.from(error).message(l10n)),
                Align(
                  alignment: AlignmentDirectional.centerStart,
                  child: TextButton(
                    onPressed: () => ref.invalidate(sessionCatalogProvider),
                    child: Text(l10n.tryAgain),
                  ),
                ),
              ],
              _ => [const Center(child: CircularProgressIndicator())],
            },
          ],
        ),
      ),
    );
  }

  /// Archived categories, and archived types in live ones, to bring back.
  List<Widget> _archived(
    BuildContext context,
    WidgetRef ref,
    List<SessionCategoryView> categories,
  ) {
    final l10n = AppLocalizations.of(context);
    final rows = <Widget>[
      for (final category in categories)
        if (category.archived == true)
          _ArchivedRow(
            icon: category.icon,
            name: category.name ?? '',
            onRestore: () =>
                _archiveCategory(context, ref, category, archived: false),
          )
        else
          for (final type in category.types ?? const <SessionTypeView>[])
            if (type.archived == true)
              _ArchivedRow(
                icon: type.icon,
                name: type.name ?? '',
                detail: category.name,
                onRestore: () =>
                    _archiveType(context, ref, type, archived: false),
              ),
    ];
    if (rows.isEmpty) return const [];
    return [
      const SizedBox(height: TokenSpace.s8),
      SectionLabel(l10n.kindsArchived),
      const SizedBox(height: TokenSpace.s8),
      GlassCard(
        padding: EdgeInsets.zero,
        child: Column(
          children: [
            for (final (index, row) in rows.indexed) ...[
              if (index > 0) const Divider(height: 1),
              row,
            ],
          ],
        ),
      ),
    ];
  }
}

/// "Burns energy · Counts as exercise", or what applies.
String _switches(AppLocalizations l10n, bool? burns, bool? exercise) => [
  if (burns == true) l10n.kindsBurns,
  if (exercise == true) l10n.kindsExercise,
].join(' · ');

/// What a type's sets record, in a few words.
String _recordsText(AppLocalizations l10n, List<String>? records) => [
  for (final name in records ?? const <String>[])
    for (final q in SetQuantity.values)
      if (q.name == name.toLowerCase()) _recordLabel(l10n, q),
].join(', ');

String _recordLabel(AppLocalizations l10n, SetQuantity q) => switch (q) {
  SetQuantity.weight => l10n.kindsRecordWeight,
  SetQuantity.reps => l10n.kindsRecordReps,
  SetQuantity.time => l10n.kindsRecordTime,
  SetQuantity.distance => l10n.kindsRecordDistance,
  SetQuantity.count => l10n.kindsRecordCount,
  SetQuantity.number => l10n.kindsRecordNumber,
  SetQuantity.done => l10n.kindsRecordDone,
};

class _CategoryCard extends StatelessWidget {
  const _CategoryCard({
    required this.category,
    required this.onEdit,
    required this.onArchive,
    required this.onAddType,
    required this.onType,
  });

  final SessionCategoryView category;
  final VoidCallback onEdit;
  final VoidCallback onArchive;
  final VoidCallback onAddType;
  final ValueChanged<SessionTypeView> onType;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    final types = [
      for (final type in category.types ?? const <SessionTypeView>[])
        if (type.archived != true) type,
    ];
    final switches = _switches(l10n, category.burnsEnergy, category.exercise);
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Icon(sessionIcon(category.icon), color: TokenColors.accentBlue),
              const SizedBox(width: TokenSpace.s12),
              Expanded(
                child: Text(category.name ?? '', style: TokenText.title),
              ),
            ],
          ),
          if ((category.description ?? '').isNotEmpty) ...[
            const SizedBox(height: TokenSpace.s4),
            Text(category.description!, style: TokenText.bodyS),
          ],
          if (switches.isNotEmpty) ...[
            const SizedBox(height: TokenSpace.s4),
            Text(switches, style: muted),
          ],
          const SizedBox(height: TokenSpace.s8),
          if (types.isEmpty)
            Text(l10n.kindsNoTypes, style: muted)
          else
            for (final type in types)
              ListTile(
                contentPadding: EdgeInsets.zero,
                dense: true,
                leading: Icon(sessionIcon(type.icon ?? category.icon)),
                title: Text(type.name ?? ''),
                subtitle: Text(
                  [
                    _recordsText(l10n, type.setRecords),
                    if (type.ownSwitches == true)
                      _switches(l10n, type.burnsEnergy, type.exercise),
                  ].where((s) => s.isNotEmpty).join(' · '),
                ),
                trailing: const Icon(LucideIcons.chevronRight, size: 18),
                onTap: () => onType(type),
              ),
          Wrap(
            alignment: WrapAlignment.end,
            children: [
              TextButton(onPressed: onArchive, child: Text(l10n.kindsArchive)),
              TextButton(onPressed: onEdit, child: Text(l10n.kindsEdit)),
              TextButton(onPressed: onAddType, child: Text(l10n.kindsAddType)),
            ],
          ),
        ],
      ),
    );
  }
}

class _ArchivedRow extends StatelessWidget {
  const _ArchivedRow({
    required this.icon,
    required this.name,
    required this.onRestore,
    this.detail,
  });

  final String? icon;
  final String name;
  final String? detail;
  final VoidCallback onRestore;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return ListTile(
      leading: Icon(sessionIcon(icon)),
      title: Text(name),
      subtitle: detail == null ? null : Text(detail!),
      trailing: TextButton(
        onPressed: onRestore,
        child: Text(l10n.kindsRestore),
      ),
    );
  }
}

/// A category or type the coach or Log proposed. Nothing is saved until
/// you add it; the session it carries is one you said you did.
class ProposalCard extends StatelessWidget {
  const ProposalCard({
    super.key,
    required this.proposal,
    required this.categories,
    required this.onAccept,
    required this.onReject,
  });

  final SessionProposalView proposal;
  final List<SessionCategoryView> categories;
  final VoidCallback onAccept;
  final VoidCallback onReject;

  static final _day = DateFormat('d MMM');

  /// What it proposes: a new type, or a new category.
  String _title(AppLocalizations l10n) => proposal.type != null
      ? l10n.kindsProposalType(proposal.type!.name)
      : l10n.kindsProposalCategory(proposal.category?.name ?? '');

  /// For a new type, the category it goes in: a new one or one you have.
  String? _where(AppLocalizations l10n) {
    if (proposal.type == null) return null;
    if (proposal.category case final newCategory?) {
      return l10n.kindsProposalInNew(newCategory.name);
    }
    final existing = [
      for (final c in categories)
        if (c.key == proposal.categoryKey && c.archived != true) c,
    ].firstOrNull;
    return l10n.kindsProposalIn(existing?.name ?? '');
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    final type = proposal.type;
    final where = _where(l10n);
    final page = proposal.sessions != null || proposal.totals != null;
    final pageType = kindOf(categories, proposal.typeId)?.type;
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(
            proposal.source == 'ASSISTANT'
                ? l10n.kindsFromAssistant
                : l10n.kindsFromCoach,
            style: muted,
          ),
          const SizedBox(height: TokenSpace.s4),
          Row(
            children: [
              Icon(
                sessionIcon(
                  type?.icon ?? proposal.category?.icon ?? pageType?.icon,
                ),
                color: TokenColors.accentBlue,
              ),
              const SizedBox(width: TokenSpace.s12),
              Expanded(
                child: Text(
                  page
                      ? l10n.kindsProposalPage(pageType?.name ?? '')
                      : _title(l10n),
                  style: TokenText.title,
                ),
              ),
            ],
          ),
          if (where != null) ...[
            const SizedBox(height: TokenSpace.s4),
            Text(where, style: TokenText.bodyS),
          ],
          if (type != null && (type.setRecords ?? const []).isNotEmpty) ...[
            const SizedBox(height: TokenSpace.s4),
            Text(_recordsText(l10n, type.setRecords), style: muted),
          ],
          if ((proposal.reason ?? '').isNotEmpty) ...[
            const SizedBox(height: TokenSpace.s8),
            Text(proposal.reason!, style: TokenText.bodyS),
          ],
          if (page) ..._page(l10n, muted),
          ..._session(l10n),
          Wrap(
            alignment: WrapAlignment.end,
            children: [
              TextButton(onPressed: onReject, child: Text(l10n.kindsReject)),
              TextButton(onPressed: onAccept, child: Text(l10n.kindsAccept)),
            ],
          ),
        ],
      ),
    );
  }

  /// What a connected page brings: its sessions and its totals.
  List<Widget> _page(AppLocalizations l10n, TextStyle muted) => [
    const SizedBox(height: TokenSpace.s8),
    for (final s in proposal.sessions ?? const <ProposedSession>[])
      if (DateTime.tryParse(s.date) case final day?)
        Text(
          l10n.kindsProposalPageSession(s.minutes, _day.format(day)),
          style: TokenText.bodyS,
        ),
    // A figure the page shows is one of the type's totals, never a
    // session (FR-SRC-04).
    for (final t in proposal.totals ?? const <ProposedTotal>[])
      if (DateTime.tryParse(t.date) case final day?)
        Text(
          l10n.kindsProposalPageTotal(
            t.name ?? t.key,
            NumberFormat.decimalPattern().format(t.value),
            t.unit ?? '',
            _day.format(day),
          ),
          style: TokenText.bodyS,
        ),
    const SizedBox(height: TokenSpace.s4),
    Text(l10n.kindsProposalPageNote, style: muted),
  ];

  /// The session you said you did, which comes in with it.
  List<Widget> _session(AppLocalizations l10n) {
    final session = proposal.session;
    final sessionDay = DateTime.tryParse(session?.date ?? '');
    if (session == null || sessionDay == null) return const [];
    return [
      const SizedBox(height: TokenSpace.s8),
      Text(
        l10n.kindsProposalSession(session.minutes, _day.format(sessionDay)),
        style: TokenText.bodyS,
      ),
    ];
  }
}

/// What the category form gives back.
typedef _CategoryValues = ({
  String name,
  String? icon,
  String? description,
  bool burnsEnergy,
  bool exercise,
  String? coachBrief,
  List<SessionPromptInput> prompts,
});

/// A new category, or [category] to edit. Pops its values, or nothing.
class _CategoryForm extends StatefulWidget {
  const _CategoryForm({this.category});

  final SessionCategoryView? category;

  @override
  State<_CategoryForm> createState() => _CategoryFormState();
}

class _CategoryFormState extends State<_CategoryForm> {
  late final _name = TextEditingController(text: widget.category?.name ?? '');
  late final _description = TextEditingController(
    text: widget.category?.description ?? '',
  );
  late final _brief = TextEditingController(
    text: widget.category?.coachBrief ?? '',
  );
  late String? _icon = widget.category?.icon;
  late bool _burns = widget.category?.burnsEnergy ?? false;
  late bool _exercise = widget.category?.exercise ?? false;
  late final _prompts = PromptRows(widget.category?.prompts);
  String? _error;

  @override
  void dispose() {
    for (final field in [_name, _description, _brief]) {
      field.dispose();
    }
    _prompts.dispose();
    super.dispose();
  }

  void _save() {
    final name = _name.text.trim();
    if (name.isEmpty) {
      setState(() => _error = AppLocalizations.of(context).kindsNameNeeded);
      return;
    }
    String? text(TextEditingController c) =>
        c.text.trim().isEmpty ? null : c.text.trim();
    Navigator.of(context).pop<_CategoryValues>((
      name: name,
      icon: _icon,
      description: text(_description),
      burnsEnergy: _burns,
      exercise: _exercise,
      coachBrief: text(_brief),
      prompts: _prompts.values,
    ));
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final category = widget.category;
    return ListView(
      shrinkWrap: true,
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s20,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ),
      children: [
        Text(
          category == null
              ? l10n.kindsNewCategory
              : l10n.kindsEditTitle(category.name ?? ''),
          style: TokenText.title,
        ),
        const SizedBox(height: TokenSpace.s16),
        TextField(
          controller: _name,
          maxLength: 60,
          decoration: InputDecoration(labelText: l10n.kindsName),
        ),
        TextField(
          controller: _description,
          maxLength: 200,
          minLines: 1,
          maxLines: 3,
          decoration: InputDecoration(labelText: l10n.kindsDescription),
        ),
        SectionLabel(l10n.kindsIcon),
        const SizedBox(height: TokenSpace.s8),
        IconPicker(
          selected: _icon,
          onChanged: (icon) => setState(() => _icon = icon),
        ),
        const SizedBox(height: TokenSpace.s8),
        SwitchListTile(
          contentPadding: EdgeInsets.zero,
          value: _burns,
          onChanged: (on) => setState(() => _burns = on),
          title: Text(l10n.kindsBurns),
          subtitle: Text(l10n.kindsBurnsBody),
        ),
        SwitchListTile(
          contentPadding: EdgeInsets.zero,
          value: _exercise,
          onChanged: (on) => setState(() => _exercise = on),
          title: Text(l10n.kindsExercise),
          subtitle: Text(l10n.kindsExerciseBody),
        ),
        const SizedBox(height: TokenSpace.s8),
        TextField(
          controller: _brief,
          maxLength: 1000,
          minLines: 2,
          maxLines: 5,
          decoration: InputDecoration(
            labelText: l10n.kindsCoachBrief,
            hintText: l10n.kindsCoachBriefHint,
          ),
        ),
        PromptsEditor(rows: _prompts, onChanged: () => setState(() {})),
        if (_error case final error?) ...[
          ErrorMessage(error),
          const SizedBox(height: TokenSpace.s12),
        ],
        const SizedBox(height: TokenSpace.s8),
        GradientButton(label: l10n.kindsSave, onPressed: _save),
      ],
    );
  }
}

/// What the type form gives back.
typedef _TypeValues = ({
  bool archive,
  String name,
  String categoryId,
  String? icon,
  List<String> aliases,
  List<String> records,
  bool ownSwitches,
  bool burnsEnergy,
  bool exercise,
  List<SessionPromptInput> prompts,
});

/// A new type in [category], or [type] to edit. Pops its values, or nothing.
class _TypeForm extends StatefulWidget {
  const _TypeForm({
    required this.category,
    required this.categories,
    this.type,
  });

  final SessionCategoryView category;
  final List<SessionCategoryView> categories;
  final SessionTypeView? type;

  @override
  State<_TypeForm> createState() => _TypeFormState();
}

class _TypeFormState extends State<_TypeForm> {
  late final _name = TextEditingController(text: widget.type?.name ?? '');
  late final _aliases = TextEditingController(
    text: (widget.type?.aliases ?? const []).join(', '),
  );
  late String? _icon = widget.type?.icon;
  late String _categoryId = widget.category.id!;
  late final Set<SetQuantity> _records = {
    for (final name in widget.type?.setRecords ?? const <String>[])
      for (final q in SetQuantity.values)
        if (q.name == name.toLowerCase()) q,
  };
  late bool _own = widget.type?.ownSwitches ?? false;
  late bool _burns =
      widget.type?.burnsEnergy ?? widget.category.burnsEnergy ?? false;
  late bool _exercise =
      widget.type?.exercise ?? widget.category.exercise ?? false;
  late final _prompts = PromptRows(
    widget.type?.prompts ?? widget.category.prompts,
  );
  String? _error;

  @override
  void dispose() {
    _name.dispose();
    _aliases.dispose();
    _prompts.dispose();
    super.dispose();
  }

  /// Done stands alone; anything else leaves done.
  void _toggle(SetQuantity q, bool on) => setState(() {
    if (!on) {
      _records.remove(q);
    } else if (q == SetQuantity.done) {
      _records
        ..clear()
        ..add(q);
    } else {
      _records
        ..remove(SetQuantity.done)
        ..add(q);
    }
  });

  void _save() {
    if (_name.text.trim().isEmpty) {
      setState(() => _error = AppLocalizations.of(context).kindsNameNeeded);
      return;
    }
    Navigator.of(context).pop<_TypeValues>(_values(archive: false));
  }

  _TypeValues _values({required bool archive}) => (
    archive: archive,
    name: _name.text.trim(),
    categoryId: _categoryId,
    icon: _icon,
    aliases: [
      for (final alias in _aliases.text.split(','))
        if (alias.trim().isNotEmpty) alias.trim(),
    ],
    records: [
      for (final q in SetQuantity.values)
        if (_records.contains(q)) q.name.toUpperCase(),
    ],
    ownSwitches: _own,
    burnsEnergy: _burns,
    exercise: _exercise,
    prompts: _prompts.values,
  );

  /// What a set of this type records.
  List<Widget> _recordsSection(AppLocalizations l10n) => [
    SectionLabel(l10n.kindsRecords),
    const SizedBox(height: TokenSpace.s4),
    Text(
      l10n.kindsRecordsBody,
      style: TokenText.caption.copyWith(color: TokenColors.textMuted),
    ),
    const SizedBox(height: TokenSpace.s8),
    Wrap(
      spacing: TokenSpace.s8,
      runSpacing: TokenSpace.s8,
      children: [
        for (final q in SetQuantity.values)
          FilterChip(
            label: Text(_recordLabel(l10n, q)),
            selected: _records.contains(q),
            onSelected: (on) => _toggle(q, on),
          ),
      ],
    ),
  ];

  /// Whether it follows its category, or its own switches and prompts.
  List<Widget> _ownSwitches(AppLocalizations l10n) => [
    SwitchListTile(
      contentPadding: EdgeInsets.zero,
      value: !_own,
      onChanged: (follow) => setState(() => _own = !follow),
      title: Text(l10n.kindsFollowCategory),
      subtitle: Text(l10n.kindsFollowCategoryBody),
    ),
    if (_own) ...[
      SwitchListTile(
        contentPadding: EdgeInsets.zero,
        value: _burns,
        onChanged: (on) => setState(() => _burns = on),
        title: Text(l10n.kindsBurns),
        subtitle: Text(l10n.kindsBurnsBody),
      ),
      SwitchListTile(
        contentPadding: EdgeInsets.zero,
        value: _exercise,
        onChanged: (on) => setState(() => _exercise = on),
        title: Text(l10n.kindsExercise),
        subtitle: Text(l10n.kindsExerciseBody),
      ),
      PromptsEditor(rows: _prompts, onChanged: () => setState(() {})),
    ],
  ];

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final type = widget.type;
    return ListView(
      shrinkWrap: true,
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s20,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ),
      children: [
        Text(
          type == null
              ? l10n.kindsNewType(widget.category.name ?? '')
              : l10n.kindsEditTitle(type.name ?? ''),
          style: TokenText.title,
        ),
        const SizedBox(height: TokenSpace.s16),
        TextField(
          controller: _name,
          maxLength: 60,
          decoration: InputDecoration(labelText: l10n.kindsName),
        ),
        if (type != null && widget.categories.length > 1) ...[
          DropdownButtonFormField<String>(
            initialValue: _categoryId,
            decoration: InputDecoration(labelText: l10n.kindsCategory),
            items: [
              for (final c in widget.categories)
                DropdownMenuItem(value: c.id, child: Text(c.name ?? '')),
            ],
            onChanged: (id) => setState(() => _categoryId = id ?? _categoryId),
          ),
          const SizedBox(height: TokenSpace.s12),
        ],
        TextField(
          controller: _aliases,
          maxLength: 300,
          minLines: 1,
          maxLines: 2,
          decoration: InputDecoration(
            labelText: l10n.kindsAliases,
            hintText: l10n.kindsAliasesHint,
          ),
        ),
        SectionLabel(l10n.kindsIcon),
        const SizedBox(height: TokenSpace.s8),
        IconPicker(
          selected: _icon,
          onChanged: (icon) => setState(() => _icon = icon),
        ),
        const SizedBox(height: TokenSpace.s16),
        ..._recordsSection(l10n),
        const SizedBox(height: TokenSpace.s8),
        ..._ownSwitches(l10n),
        if (type != null)
          Align(
            alignment: AlignmentDirectional.centerStart,
            child: TextButton(
              onPressed: () =>
                  Navigator.of(context)
                      .pop<_TypeValues>(_values(archive: true)),
              child: Text(l10n.kindsArchive),
            ),
          ),
        if (_error case final error?) ...[
          ErrorMessage(error),
          const SizedBox(height: TokenSpace.s12),
        ],
        const SizedBox(height: TokenSpace.s8),
        GradientButton(label: l10n.kindsSave, onPressed: _save),
      ],
    );
  }
}

/// The curated icons, one to pick (FR-TRN-39), in a row that scrolls
/// sideways. Tapping the picked one clears it.
class IconPicker extends StatelessWidget {
  const IconPicker({
    super.key,
    required this.selected,
    required this.onChanged,
  });

  final String? selected;
  final ValueChanged<String?> onChanged;

  @override
  Widget build(BuildContext context) {
    return SingleChildScrollView(
      scrollDirection: Axis.horizontal,
      clipBehavior: Clip.none,
      child: Row(
        children: [
          for (final MapEntry(:key, :value) in sessionIcons.entries)
            IconButton(
              isSelected: key == selected,
              tooltip: key.replaceAll('-', ' '),
              icon: Icon(value),
              selectedIcon: Icon(value, color: TokenColors.accentBlue),
              style: IconButton.styleFrom(
                backgroundColor: key == selected
                    ? TokenColors.accentBlue.withValues(alpha: 0.16)
                    : null,
              ),
              onPressed: () => onChanged(key == selected ? null : key),
            ),
        ],
      ),
    );
  }
}

/// How often a prompt can come, in minutes.
const promptMinutes = [10, 15, 20, 25, 30, 45, 60, 90, 120];

/// The prompts a form edits: each line's text and how often.
class PromptRows {
  PromptRows(List<SessionCategoryPrompt>? start)
    : rows = [
        for (final p in start ?? const <SessionCategoryPrompt>[])
          (
            text: TextEditingController(text: p.text ?? ''),
            every: p.everyMinutes ?? 30,
          ),
      ];

  final List<({TextEditingController text, int every})> rows;

  /// The prompts with text, as the API takes them.
  List<SessionPromptInput> get values => [
    for (final row in rows)
      if (row.text.text.trim().isNotEmpty)
        SessionPromptInput(text: row.text.text.trim(), everyMinutes: row.every),
  ];

  void dispose() {
    for (final row in rows) {
      row.text.dispose();
    }
  }
}

/// Prompts while a session runs (FR-NOT-05): a line of text and how often,
/// each. Up to six. They're for comfort, not treatment.
class PromptsEditor extends StatelessWidget {
  const PromptsEditor({super.key, required this.rows, required this.onChanged});

  final PromptRows rows;
  final VoidCallback onChanged;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        const SizedBox(height: TokenSpace.s8),
        SectionLabel(l10n.kindsPrompts),
        const SizedBox(height: TokenSpace.s4),
        Text(
          l10n.kindsPromptsBody,
          style: TokenText.caption.copyWith(color: TokenColors.textMuted),
        ),
        for (final (index, row) in rows.rows.indexed)
          Padding(
            padding: const EdgeInsets.only(top: TokenSpace.s8),
            child: Row(
              children: [
                Expanded(
                  child: TextField(
                    controller: row.text,
                    maxLength: 200,
                    decoration: InputDecoration(
                      labelText: l10n.kindsPromptText,
                      counterText: '',
                    ),
                  ),
                ),
                const SizedBox(width: TokenSpace.s8),
                DropdownButton<int>(
                  value: promptMinutes.contains(row.every) ? row.every : null,
                  hint: Text(l10n.kindsPromptEvery(row.every)),
                  items: [
                    for (final m in promptMinutes)
                      DropdownMenuItem(
                        value: m,
                        child: Text(l10n.kindsPromptEvery(m)),
                      ),
                  ],
                  onChanged: (m) {
                    if (m == null) return;
                    rows.rows[index] = (text: row.text, every: m);
                    onChanged();
                  },
                ),
                IconButton(
                  tooltip: l10n.kindsPromptRemove,
                  icon: const Icon(LucideIcons.x, size: 18),
                  onPressed: () {
                    rows.rows.removeAt(index).text.dispose();
                    onChanged();
                  },
                ),
              ],
            ),
          ),
        if (rows.rows.length < 6)
          Align(
            alignment: AlignmentDirectional.centerStart,
            child: TextButton.icon(
              icon: const Icon(LucideIcons.plus, size: 18),
              label: Text(l10n.kindsPromptAdd),
              onPressed: () {
                rows.rows.add((text: TextEditingController(), every: 30));
                onChanged();
              },
            ),
          ),
      ],
    );
  }
}
