import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/section_label.dart';
import '../../ui/session_icons.dart';
import 'session_kinds_providers.dart';

/// Asks which of your session types something is (FR-TRN-39), with
/// [selected] ticked. Gives the picked type's id, or null if dismissed.
Future<String?> pickSessionType(BuildContext context, {String? selected}) =>
    showAppSheet<String>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      builder: (_) => _SessionTypeSheet(selected: selected),
    );

class _SessionTypeSheet extends ConsumerWidget {
  const _SessionTypeSheet({this.selected});

  final String? selected;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final categories = ref.watch(sessionCategoriesProvider);
    return ListView(
      shrinkWrap: true,
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s20,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ),
      children: [
        Text(l10n.kindsSessionType, style: TokenText.title),
        const SizedBox(height: TokenSpace.s12),
        ...switch (categories) {
          AsyncData(:final value) => [
            for (final category in value)
              if (category.archived != true &&
                  (category.types ?? const []).any(
                    (t) => t.archived != true,
                  )) ...[
                SectionLabel(category.name ?? ''),
                for (final type in category.types ?? const <SessionTypeView>[])
                  if (type.archived != true)
                    ListTile(
                      contentPadding: EdgeInsets.zero,
                      leading: Icon(sessionIcon(type.icon ?? category.icon)),
                      title: Text(type.name ?? ''),
                      trailing: type.id == selected
                          ? const Icon(
                              LucideIcons.check,
                              color: TokenColors.accentBlue,
                            )
                          : null,
                      selected: type.id == selected,
                      onTap: () => Navigator.of(context).pop(type.id),
                    ),
                const SizedBox(height: TokenSpace.s8),
              ],
          ],
          AsyncError(:final error) => [
            ErrorMessage(ApiProblem.from(error).message(l10n)),
          ],
          _ => [const Center(child: CircularProgressIndicator())],
        },
      ],
    );
  }
}
