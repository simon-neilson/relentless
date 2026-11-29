import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import 'app_tab.dart';
import 'tab_page.dart';

/// Stands in for a tab until its milestone builds it.
class PlaceholderTab extends StatelessWidget {
  const PlaceholderTab({super.key, required this.tab});

  final AppTab tab;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return TabPage(
      title: tab.label(l10n),
      children: [
        GlassCard(
          hero: true,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              SectionLabel(l10n.comingIn(tab.milestone)),
              const SizedBox(height: TokenSpace.s8),
              Text(
                tab.placeholder(l10n),
                style: TokenText.body.copyWith(color: TokenColors.textMuted),
              ),
            ],
          ),
        ),
      ],
    );
  }
}
