import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/section_label.dart';
import '../../ui/session_icons.dart';
import '../train/session_kinds_providers.dart';
import 'session_menu.dart';

/// More, in the bottom bar (FR-TRN-46): the categories in the menu that
/// don't keep a button, then those that aren't in it, to put in, then
/// adding a category and arranging the menu. [open] shows a category.
Future<void> showMenuMore(
  BuildContext context, {
  required List<SessionMenuItem> rest,
  required void Function(String categoryId) open,
}) => showAppSheet<void>(
  context: context,
  isScrollControlled: true,
  backgroundColor: TokenColors.bgBase,
  builder: (_) => _MoreSheet(rest: rest, open: open),
);

class _MoreSheet extends ConsumerWidget {
  const _MoreSheet({required this.rest, required this.open});

  final List<SessionMenuItem> rest;
  final void Function(String categoryId) open;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final items = ref.watch(sessionMenuItemsProvider);
    final inMenu = {for (final item in items) item.categoryId};
    final outside = [
      for (final category in liveCategories(
        ref.watch(sessionCategoriesProvider).value ?? const [],
      ))
        if (!inMenu.contains(category.id)) category,
    ];
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);

    Future<void> putIn(SessionCategoryView category) async {
      final navigator = Navigator.of(context);
      final messenger = ScaffoldMessenger.of(context);
      try {
        await ref.read(sessionMenuWritesProvider).arrange([
          ...SessionMenuWrites.entriesOf(items),
          SessionMenuEntry(categoryId: category.id!),
        ]);
        navigator.pop();
        open(category.id!);
      } on Object catch (error) {
        messenger.showSnackBar(
          SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
        );
      }
    }

    return ListView(
      shrinkWrap: true,
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s20,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ),
      children: [
        Text(l10n.menuMore, style: TokenText.title),
        const SizedBox(height: TokenSpace.s8),
        for (final item in rest)
          ListTile(
            contentPadding: EdgeInsets.zero,
            leading: Icon(sessionIcon(item.icon)),
            title: Text(item.name ?? ''),
            subtitle: item.mainTypeName == null
                ? null
                : Text(l10n.menuMainType(item.mainTypeName!), style: muted),
            trailing: const Icon(LucideIcons.chevronRight),
            onTap: () {
              Navigator.of(context).pop();
              open(item.categoryId!);
            },
          ),
        if (outside.isNotEmpty) ...[
          const SizedBox(height: TokenSpace.s12),
          SectionLabel(l10n.menuPutIn),
          for (final category in outside)
            ListTile(
              contentPadding: EdgeInsets.zero,
              leading: Icon(sessionIcon(category.icon)),
              title: Text(category.name ?? ''),
              trailing: Icon(
                LucideIcons.plus,
                semanticLabel: l10n.menuPutInNamed(category.name ?? ''),
              ),
              onTap: () => putIn(category),
            ),
        ],
        const Divider(height: TokenSpace.s24),
        ListTile(
          contentPadding: EdgeInsets.zero,
          leading: const Icon(LucideIcons.squarePlus),
          title: Text(l10n.menuAddCategory),
          onTap: () {
            final router = GoRouter.of(context);
            Navigator.of(context).pop();
            router.push(AppRoutes.trainKinds);
          },
        ),
        ListTile(
          contentPadding: EdgeInsets.zero,
          leading: const Icon(LucideIcons.arrowUpDown),
          title: Text(l10n.menuArrange),
          onTap: () {
            final router = GoRouter.of(context);
            Navigator.of(context).pop();
            router.push(AppRoutes.settingsMenu);
          },
        ),
      ],
    );
  }
}
