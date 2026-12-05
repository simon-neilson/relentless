import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/form_page.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/session_icons.dart';
import '../money/money_data.dart';
import '../shell/session_menu.dart';
import '../train/session_kinds_providers.dart';
import 'setup_step.dart';

/// The menu that [ticked] type ids, in the order they were ticked, make
/// (FR-TRN-46): a category for each that has a ticked type, the main
/// type's first, then in the order of their first tick. Each category's
/// main type is its first ticked, and [main]'s category's is [main].
List<SessionMenuEntry> menuFromTicks(
  List<SessionCategoryView> categories,
  List<String> ticked,
  String? main,
) {
  String? categoryOf(String typeId) => kindOf(categories, typeId)?.category.id;
  final order = [?main, ...ticked];
  final entries = <String, String>{};
  for (final typeId in order) {
    final category = categoryOf(typeId);
    if (category != null) entries.putIfAbsent(category, () => typeId);
  }
  return [
    for (final MapEntry(:key, :value) in entries.entries)
      SessionMenuEntry(categoryId: key, mainTypeId: value),
  ];
}

/// Onboarding's What do you do? (SPEC §7.4 step 6, FR-TRN-46): every
/// category with its types to tick, nothing ticked for you. The first type
/// ticked is the main one. What's ticked becomes the menu, so each of its
/// categories gets a button in the bottom bar.
class SetupKindsScreen extends ConsumerStatefulWidget {
  const SetupKindsScreen({super.key});

  @override
  ConsumerState<SetupKindsScreen> createState() => _SetupKindsState();
}

class _SetupKindsState extends ConsumerState<SetupKindsScreen> {
  /// Type ids in the order they were ticked.
  final List<String> _ticked = [];
  String? _main;
  bool _saving = false;

  /// Turn Money on (FR-MON-01): its session category joins the menu.
  bool _money = false;

  void _toggle(String typeId) => setState(() {
    if (_ticked.remove(typeId)) {
      if (_main == typeId) _main = _ticked.firstOrNull;
    } else {
      _ticked.add(typeId);
      _main ??= typeId;
    }
  });

  Future<void> _save(List<SessionMenuEntry> entries) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    setState(() => _saving = true);
    try {
      if (_money) entries = [...entries, ...await _turnMoneyOn()];
      await ref.read(sessionMenuWritesProvider).arrange(entries);
      await ref.read(setupStepProvider.notifier).kindsDone();
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  /// Turns Money on, which adds its session category, and gives that
  /// category's menu entry.
  Future<List<SessionMenuEntry>> _turnMoneyOn() async {
    final api = ref.read(apiProvider);
    await api.money.putMoneySettings(
      body: const MoneySettingsRequest(enabled: true),
    );
    ref.invalidate(moneySettingsProvider);
    final all = await api.sessionCategories.getSessionCategories();
    ref.invalidate(sessionCatalogProvider);
    final money = (all.categories ?? const <SessionCategoryView>[])
        .where((c) => c.panel == moneyPanel && c.archived != true)
        .firstOrNull;
    final id = money?.id;
    if (money == null || id == null) return const [];
    final main = (money.types ?? const <SessionTypeView>[])
        .where((t) => t.archived != true)
        .firstOrNull;
    return [SessionMenuEntry(categoryId: id, mainTypeId: main?.id)];
  }

  /// Adds a type or a category of your own, and ticks it. With no
  /// [category], it's a new category with a type of the same name.
  Future<void> _addOwn(SessionCategoryView? category) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final name = await showAppSheet<String>(
      context: context,
      isScrollControlled: true,
      backgroundColor: TokenColors.bgBase,
      builder: (_) => _NameSheet(
        title: category == null
            ? l10n.setupKindsSomethingElse
            : l10n.setupKindsOwnIn(category.name ?? ''),
      ),
    );
    if (name == null || !mounted) return;
    final api = ref.read(apiProvider).sessionCategories;
    try {
      var categoryId = category?.id;
      if (categoryId == null) {
        final all = await api.postSessionCategories(
          body: SessionCategoryInput(
            name: name,
            burnsEnergy: false,
            exercise: false,
          ),
        );
        categoryId = (all.categories ?? const <SessionCategoryView>[])
            .where((c) => c.name == name && c.archived != true)
            .lastOrNull
            ?.id;
        if (categoryId == null) return;
      }
      final all = await api.postSessionCategoriesByCategoryIdTypes(
        categoryId: categoryId,
        body: SessionTypeInput(name: name),
      );
      ref.invalidate(sessionCatalogProvider);
      final added = (all.categories ?? const <SessionCategoryView>[])
          .where((c) => c.id == categoryId)
          .expand((c) => c.types ?? const <SessionTypeView>[])
          .where((t) => t.name == name && t.archived != true)
          .lastOrNull;
      if (added?.id case final id? when mounted && !_ticked.contains(id)) {
        _toggle(id);
      }
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final catalog = ref.watch(sessionCategoriesProvider);
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    return FormPage(
      title: l10n.setupKindsTitle,
      intro: l10n.setupKindsIntro,
      children: switch (catalog) {
        AsyncData(:final value) => [
          for (final category in liveCategories(value)) ...[
            GlassCard(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      Icon(
                        sessionIcon(category.icon),
                        size: 20,
                        color: TokenColors.accentLight,
                      ),
                      const SizedBox(width: TokenSpace.s8),
                      Flexible(
                        child: Text(
                          category.name ?? '',
                          style: TokenText.title,
                        ),
                      ),
                    ],
                  ),
                  if (category.description case final about?
                      when about.isNotEmpty) ...[
                    const SizedBox(height: TokenSpace.s4),
                    Text(about, style: muted),
                  ],
                  const SizedBox(height: TokenSpace.s12),
                  Wrap(
                    spacing: TokenSpace.s8,
                    runSpacing: TokenSpace.s8,
                    children: [
                      for (final type
                          in category.types ?? const <SessionTypeView>[])
                        if (type.archived != true)
                          FilterChip(
                            label: Text(
                              type.id == _main
                                  ? l10n.setupKindsMainChip(type.name ?? '')
                                  : type.name ?? '',
                            ),
                            selected: _ticked.contains(type.id),
                            onSelected: _saving
                                ? null
                                : (_) => _toggle(type.id!),
                          ),
                      ActionChip(
                        avatar: const Icon(LucideIcons.plus, size: 16),
                        label: Text(l10n.setupKindsYourOwn),
                        onPressed: _saving ? null : () => _addOwn(category),
                      ),
                    ],
                  ),
                ],
              ),
            ),
            const SizedBox(height: TokenSpace.s12),
          ],
          // Money sits beside the categories until it's turned on; then its
          // own category is listed above (FR-MON-01).
          if (ref.watch(moneyOfferedProvider) &&
              !value.any((c) => c.panel == moneyPanel)) ...[
            GlassCard(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      const Icon(
                        LucideIcons.wallet,
                        size: 20,
                        color: TokenColors.accentLight,
                      ),
                      const SizedBox(width: TokenSpace.s8),
                      Flexible(
                        child: Text(l10n.moneyTitle, style: TokenText.title),
                      ),
                    ],
                  ),
                  const SizedBox(height: TokenSpace.s4),
                  Text(l10n.moneySettingsOff, style: muted),
                  const SizedBox(height: TokenSpace.s12),
                  FilterChip(
                    key: const ValueKey('setupMoney'),
                    label: Text(l10n.moneySettingsSwitch),
                    selected: _money,
                    onSelected: _saving
                        ? null
                        : (on) => setState(() => _money = on),
                  ),
                ],
              ),
            ),
            const SizedBox(height: TokenSpace.s12),
          ],
          Align(
            alignment: Alignment.centerLeft,
            child: ActionChip(
              avatar: const Icon(LucideIcons.plus, size: 16),
              label: Text(l10n.setupKindsSomethingElse),
              onPressed: _saving ? null : () => _addOwn(null),
            ),
          ),
          if (_ticked.length > 1) ...[
            const SizedBox(height: TokenSpace.s16),
            ListTile(
              contentPadding: EdgeInsets.zero,
              leading: const Icon(LucideIcons.star),
              title: Text(
                l10n.menuMainType(kindOf(value, _main)?.type.name ?? ''),
              ),
              subtitle: Text(l10n.setupKindsMainNote, style: muted),
              trailing: TextButton(
                onPressed: _saving
                    ? null
                    : () async {
                        final picked = await showAppSheet<String>(
                          context: context,
                          backgroundColor: TokenColors.bgBase,
                          builder: (_) => _MainSheet(
                            kinds: [
                              for (final id in _ticked) ?kindOf(value, id),
                            ],
                            selected: _main,
                          ),
                        );
                        if (picked != null) setState(() => _main = picked);
                      },
                child: Text(l10n.setupKindsChangeMain),
              ),
            ),
          ],
          const SizedBox(height: TokenSpace.s24),
          GradientButton(
            label: l10n.setupKindsContinue,
            onPressed: _saving || (_ticked.isEmpty && !_money)
                ? null
                : () => _save(menuFromTicks(value, _ticked, _main)),
          ),
          const SizedBox(height: TokenSpace.s8),
          Center(
            child: TextButton(
              onPressed: _saving ? null : () => _save(const []),
              child: Text(l10n.setupKindsNone),
            ),
          ),
        ],
        AsyncError(:final error) => [
          ErrorMessage(ApiProblem.from(error).message(l10n)),
          TextButton(
            onPressed: () => ref.invalidate(sessionCatalogProvider),
            child: Text(l10n.tryAgain),
          ),
          TextButton(
            onPressed: () => ref.read(setupStepProvider.notifier).kindsDone(),
            child: Text(l10n.setupKindsNone),
          ),
        ],
        _ => [const Center(child: CircularProgressIndicator())],
      },
    );
  }
}

/// Which ticked type is the main one. Gives its id.
class _MainSheet extends StatelessWidget {
  const _MainSheet({required this.kinds, required this.selected});

  final List<SessionKind> kinds;
  final String? selected;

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
        Text(l10n.setupKindsChooseMain, style: TokenText.title),
        const SizedBox(height: TokenSpace.s8),
        for (final kind in kinds)
          ListTile(
            contentPadding: EdgeInsets.zero,
            leading: Icon(sessionIcon(kind.type.icon ?? kind.category.icon)),
            title: Text(kind.type.name ?? ''),
            subtitle: Text(kind.category.name ?? ''),
            trailing: kind.type.id == selected
                ? const Icon(LucideIcons.check, color: TokenColors.accentBlue)
                : null,
            onTap: () => Navigator.of(context).pop(kind.type.id),
          ),
      ],
    );
  }
}

/// Asks for a name. Gives it, trimmed, or null if dismissed.
class _NameSheet extends StatefulWidget {
  const _NameSheet({required this.title});

  final String title;

  @override
  State<_NameSheet> createState() => _NameSheetState();
}

class _NameSheetState extends State<_NameSheet> {
  final _name = TextEditingController();

  @override
  void dispose() {
    _name.dispose();
    super.dispose();
  }

  void _done() {
    final name = _name.text.trim();
    if (name.isNotEmpty) Navigator.of(context).pop(name);
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Padding(
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s20,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(widget.title, style: TokenText.title),
          const SizedBox(height: TokenSpace.s12),
          TextField(
            controller: _name,
            autofocus: true,
            maxLength: 60,
            textCapitalization: TextCapitalization.sentences,
            decoration: InputDecoration(labelText: l10n.setupKindsName),
            onSubmitted: (_) => _done(),
          ),
          const SizedBox(height: TokenSpace.s12),
          GradientButton(label: l10n.setupKindsAdd, onPressed: _done),
        ],
      ),
    );
  }
}
