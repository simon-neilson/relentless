import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/session_icons.dart';

/// One area a manager could see: a session category of the person's.
typedef SharingArea = ({String id, String name, String? icon});

/// What a manager sees, as one switch per area (FR-SHR-03): each of the
/// person's session categories, then body measurements.
class SharingChoices extends StatelessWidget {
  const SharingChoices({
    super.key,
    required this.areas,
    required this.chosen,
    required this.body,
    required this.onToggle,
    required this.onBody,
  });

  final List<SharingArea> areas;
  final Set<String> chosen;
  final bool body;
  final ValueChanged<String> onToggle;
  final ValueChanged<bool> onBody;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return GlassCard(
      padding: EdgeInsets.zero,
      child: Column(
        children: [
          for (final area in areas) ...[
            SwitchListTile(
              secondary: Icon(sessionIcon(area.icon)),
              title: Text(area.name),
              value: chosen.contains(area.id),
              onChanged: (_) => onToggle(area.id),
            ),
            const Divider(height: 1),
          ],
          SwitchListTile(
            secondary: const Icon(LucideIcons.ruler),
            title: Text(l10n.sharingBody),
            subtitle: Text(
              l10n.sharingBodyAbout,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
            value: body,
            onChanged: onBody,
          ),
        ],
      ),
    );
  }
}

/// [set] with [id] added, or taken out when it's there.
Set<String> toggled(Set<String> set, String id) {
  final next = {...set};
  if (!next.remove(id)) next.add(id);
  return next;
}
