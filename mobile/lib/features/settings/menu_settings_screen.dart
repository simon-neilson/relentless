import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import 'structure/setting_anchor.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../../ui/session_icons.dart';
import '../shell/goals_layout.dart';
import '../shell/session_menu.dart';
import '../train/session_kinds_providers.dart';

/// Settings → Menu (FR-TRN-46): which session categories are in the bottom
/// bar, their order, and each one's main type. Every change is saved as it's
/// made.
class MenuSettingsScreen extends ConsumerStatefulWidget {
  const MenuSettingsScreen({super.key});

  @override
  ConsumerState<MenuSettingsScreen> createState() => _MenuSettingsState();
}

class _MenuSettingsState extends ConsumerState<MenuSettingsScreen> {
  bool _saving = false;

  Future<void> _save(List<SessionMenuEntry> entries) async {
    if (_saving) return;
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    setState(() => _saving = true);
    try {
      await ref.read(sessionMenuWritesProvider).arrange(entries);
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  Future<void> _chooseMain(
    List<SessionMenuItem> items,
    int index,
    SessionCategoryView? category,
  ) async {
    final types = [
      for (final type in category?.types ?? const <SessionTypeView>[])
        if (type.archived != true) type,
    ];
    if (types.isEmpty) return;
    final picked = await showAppSheet<String>(
      context: context,
      isScrollControlled: true,
      backgroundColor: TokenColors.bgBase,
      builder: (context) => _MainTypeSheet(
        title: AppLocalizations.of(context)
            .menuChooseMain(items[index].name ?? ''),
        types: types,
        categoryIcon: category?.icon,
        selected: items[index].mainTypeId,
      ),
    );
    if (picked == null || picked == items[index].mainTypeId) return;
    final entries = SessionMenuWrites.entriesOf(items);
    entries[index] = SessionMenuEntry(
      categoryId: entries[index].categoryId,
      mainTypeId: picked,
    );
    await _save(entries);
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final menu = ref.watch(sessionMenuProvider);
    final categories = liveCategories(
      ref.watch(sessionCategoriesProvider).value ?? const [],
    );
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.menuSettingsTitle),
        ),
        body: switch (menu) {
          AsyncData(:final value) => () {
            final items = value.categories ?? const <SessionMenuItem>[];
            final inMenu = {for (final item in items) item.categoryId};
            final outside = [
              for (final category in categories)
                if (!inMenu.contains(category.id)) category,
            ];
            SessionCategoryView? categoryOf(SessionMenuItem item) =>
                categories.where((c) => c.id == item.categoryId).firstOrNull;
            return ListView(
              padding: const EdgeInsets.fromLTRB(
                TokenLayout.screenPaddingX,
                TokenSpace.s8,
                TokenLayout.screenPaddingX,
                TokenSpace.s24,
              ).clearSystemBar(context),
              children: [
                Text(l10n.menuSettingsIntro, style: muted),
                const SizedBox(height: TokenSpace.s16),
                const _GoalsLayoutSwitch(),
                const SizedBox(height: TokenSpace.s16),
                SectionLabel(l10n.menuInTheMenu),
                if (items.isEmpty)
                  Padding(
                    padding: const EdgeInsets.symmetric(
                      vertical: TokenSpace.s8,
                    ),
                    child: Text(l10n.menuEmpty, style: muted),
                  )
                else
                  GlassCard(
                    padding: EdgeInsets.zero,
                    child: Column(
                      children: [
                        for (final (index, item) in items.indexed)
                          ListTile(
                            key: ValueKey('menu-${item.categoryId}'),
                            leading: Icon(sessionIcon(item.icon)),
                            title: Text(item.name ?? ''),
                            subtitle: Text(
                              [
                                if (item.mainTypeName case final main?)
                                  l10n.menuMainType(main),
                                if (index == 0 && items.length > 2)
                                  l10n.menuKeepsButton,
                              ].join(' · '),
                              style: muted,
                            ),
                            onTap: _saving
                                ? null
                                : () => _chooseMain(
                                    items,
                                    index,
                                    categoryOf(item),
                                  ),
                            trailing: Row(
                              mainAxisSize: MainAxisSize.min,
                              children: [
                                if (index > 0)
                                  IconButton(
                                    icon: const Icon(LucideIcons.arrowUp),
                                    tooltip: l10n.menuMoveUp(item.name ?? ''),
                                    onPressed: _saving
                                        ? null
                                        : () {
                                            final entries =
                                                SessionMenuWrites.entriesOf(
                                                  items,
                                                );
                                            final moved = entries.removeAt(
                                              index,
                                            );
                                            entries.insert(index - 1, moved);
                                            _save(entries);
                                          },
                                  ),
                                IconButton(
                                  icon: const Icon(LucideIcons.circleMinus),
                                  tooltip: l10n.menuTakeOut(item.name ?? ''),
                                  onPressed: _saving
                                      ? null
                                      : () => _save(
                                          SessionMenuWrites.entriesOf(items)
                                            ..removeAt(index),
                                        ),
                                ),
                              ],
                            ),
                          ),
                      ],
                    ),
                  ),
                if (outside.isNotEmpty) ...[
                  const SizedBox(height: TokenSpace.s16),
                  SectionLabel(l10n.menuNotIn),
                  GlassCard(
                    padding: EdgeInsets.zero,
                    child: Column(
                      children: [
                        for (final category in outside)
                          ListTile(
                            leading: Icon(sessionIcon(category.icon)),
                            title: Text(category.name ?? ''),
                            trailing: IconButton(
                              icon: const Icon(LucideIcons.circlePlus),
                              tooltip: l10n.menuPutInNamed(category.name ?? ''),
                              onPressed: _saving
                                  ? null
                                  : () => _save([
                                      ...SessionMenuWrites.entriesOf(items),
                                      SessionMenuEntry(
                                        categoryId: category.id!,
                                      ),
                                    ]),
                            ),
                          ),
                      ],
                    ),
                  ),
                ],
              ],
            );
          }(),
          AsyncError(:final error) => Center(
            child: ErrorMessage(ApiProblem.from(error).message(l10n)),
          ),
          _ => const Center(child: CircularProgressIndicator()),
        },
      ),
    );
  }
}

/// The types of one category, to choose its main type. Gives the type's id.
class _MainTypeSheet extends StatelessWidget {
  const _MainTypeSheet({
    required this.title,
    required this.types,
    required this.categoryIcon,
    required this.selected,
  });

  final String title;
  final List<SessionTypeView> types;
  final String? categoryIcon;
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
        Text(title, style: TokenText.title),
        const SizedBox(height: TokenSpace.s4),
        Text(
          l10n.menuMainTypeNote,
          style: TokenText.caption.copyWith(color: TokenColors.textMuted),
        ),
        const SizedBox(height: TokenSpace.s8),
        for (final type in types)
          ListTile(
            contentPadding: EdgeInsets.zero,
            leading: Icon(sessionIcon(type.icon ?? categoryIcon)),
            title: Text(type.name ?? ''),
            trailing: type.id == selected
                ? const Icon(LucideIcons.check, color: TokenColors.accentBlue)
                : null,
            onTap: () => Navigator.of(context).pop(type.id),
          ),
      ],
    );
  }
}

/// Goals layout (D51), while it's behind a switch: the account's own setting,
/// so it follows them to the web and a new phone.
class _GoalsLayoutSwitch extends ConsumerWidget {
  const _GoalsLayoutSwitch();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    return SettingAnchor(
      id: 'goalsLayout',
      child: GlassCard(
        padding: EdgeInsets.zero,
        child: SwitchListTile(
          key: const ValueKey('goalsLayoutSwitch'),
          title: Text(l10n.menuGoalsLayout),
          subtitle: Text(
            l10n.menuGoalsLayoutBody,
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
          value: ref.watch(goalsLayoutProvider),
          onChanged: (on) async {
            final messenger = ScaffoldMessenger.of(context);
            try {
              await ref.read(goalsLayoutProvider.notifier).set(on);
            } on Object catch (error) {
              messenger.showSnackBar(
                SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
              );
            }
          },
        ),
      ),
    );
  }
}
