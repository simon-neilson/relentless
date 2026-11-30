import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/sync_pill.dart';

/// The layout every tab shares: a Display L title with the avatar that opens
/// Profile (SPEC §7.3), then the tab's content, scrolling.
class TabPage extends StatelessWidget {
  const TabPage({
    super.key,
    required this.title,
    required this.children,
    this.header,
  });

  final String title;
  final List<Widget> children;

  /// Shown in place of the title, beside the avatar, such as Today's day
  /// header (DESIGN.md §6, DayHeader).
  final Widget? header;

  @override
  Widget build(BuildContext context) {
    return SafeArea(
      bottom: false,
      child: ListView(
        // Pull to refresh works on short pages too.
        physics: const AlwaysScrollableScrollPhysics(),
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
                child:
                    header ??
                    Semantics(
                      container: true,
                      header: true,
                      child: Text(title, style: TokenText.displayL),
                    ),
              ),
              const _ProfileButton(),
            ],
          ),
          // Only while something waits to sync (NFR-UX-06).
          const Align(
            alignment: AlignmentDirectional.centerEnd,
            child: SyncPill(padding: EdgeInsets.only(top: TokenSpace.s8)),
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
