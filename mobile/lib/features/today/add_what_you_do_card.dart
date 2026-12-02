import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/device_store.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/section_label.dart';
import '../shell/session_menu.dart';

/// Whether the Add what you do card was hidden on this phone.
final addWhatYouDoHiddenProvider = NotifierProvider<AddWhatYouDoHidden, bool>(
  AddWhatYouDoHidden.new,
);

class AddWhatYouDoHidden extends Notifier<bool> {
  @override
  bool build() =>
      ref.read(deviceStoreProvider).getBool(DeviceKeys.addWhatYouDoHidden) ??
      false;

  Future<void> hide() async {
    await ref
        .read(deviceStoreProvider)
        .setBool(DeviceKeys.addWhatYouDoHidden, true);
    state = true;
  }
}

/// Whether Add what you do shows: the menu has loaded with nothing in it,
/// and the card wasn't hidden.
final showAddWhatYouDoProvider = Provider.autoDispose<bool>((ref) {
  final menu = ref.watch(sessionMenuProvider).value;
  return menu != null &&
      (menu.categories ?? const []).isEmpty &&
      !ref.watch(addWhatYouDoHiddenProvider);
});

/// Add what you do (FR-TRN-46): on Today while no session category is in
/// the menu, so there's no button for one in the bar, until one is added or
/// the card is hidden.
class AddWhatYouDoCard extends ConsumerWidget {
  const AddWhatYouDoCard({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    if (!ref.watch(showAddWhatYouDoProvider)) return const SizedBox.shrink();
    final l10n = AppLocalizations.of(context);
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.menuAddWhatYouDo),
          const SizedBox(height: TokenSpace.s8),
          Text(
            l10n.menuAddWhatYouDoBody,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: TokenSpace.s16),
          GradientButton(
            label: l10n.menuAddWhatYouDoAction,
            onPressed: () => context.push(AppRoutes.settingsMenu),
          ),
          Center(
            child: TextButton(
              onPressed: ref.read(addWhatYouDoHiddenProvider.notifier).hide,
              child: Text(l10n.menuHideCard),
            ),
          ),
        ],
      ),
    );
  }
}
