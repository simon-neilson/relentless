import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';

/// The layout every tab shares: a Display L title with the avatar that opens
/// Profile (SPEC §7.3), then the tab's content, scrolling.
class TabPage extends StatelessWidget {
  const TabPage({super.key, required this.title, required this.children});

  final String title;
  final List<Widget> children;

  @override
  Widget build(BuildContext context) {
    return SafeArea(
      bottom: false,
      child: ListView(
        padding: const EdgeInsets.fromLTRB(
          TokenLayout.screenPaddingX,
          TokenLayout.screenPaddingTop,
          TokenLayout.screenPaddingX,
          TokenSpace.s24,
        ),
        children: [
          Row(
            children: [
              Expanded(
                child: Semantics(
                  container: true,
                  header: true,
                  child: Text(title, style: TokenText.displayL),
                ),
              ),
              const _ProfileButton(),
            ],
          ),
          const SizedBox(height: TokenLayout.cardGap),
          for (final child in children) ...[
            child,
            const SizedBox(height: TokenLayout.cardGap),
          ],
        ],
      ),
    );
  }
}

class _ProfileButton extends StatelessWidget {
  const _ProfileButton();

  @override
  Widget build(BuildContext context) {
    void open() => context.push(AppRoutes.profile);
    return Semantics(
      container: true,
      button: true,
      label: AppLocalizations.of(context).openProfile,
      onTap: open,
      excludeSemantics: true,
      child: InkResponse(
        onTap: open,
        radius: TokenLayout.minTouchTarget / 2,
        child: Container(
          width: TokenLayout.minTouchTarget,
          height: TokenLayout.minTouchTarget,
          decoration: BoxDecoration(
            color: TokenColors.surfacePill,
            shape: BoxShape.circle,
            border: Border.all(
              color: TokenColors.borderGlass,
              width: TokenColors.borderGlassWidth,
            ),
          ),
          child: const Icon(
            LucideIcons.userRound,
            size: 22,
            color: TokenColors.textPrimary,
          ),
        ),
      ),
    );
  }
}
