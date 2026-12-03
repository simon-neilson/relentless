import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../ui/glass_card.dart';
import '../money/money_data.dart';

/// Settings → Money (FR-MON-01): turn Money on or off, and open it. Turning it
/// off hides it and keeps your records; deleting them is in Data & privacy.
class MoneySettingsCard extends ConsumerStatefulWidget {
  const MoneySettingsCard({super.key});

  @override
  ConsumerState<MoneySettingsCard> createState() => _MoneySettingsCardState();
}

class _MoneySettingsCardState extends ConsumerState<MoneySettingsCard> {
  bool _saving = false;

  Future<void> _set(bool on) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    setState(() => _saving = true);
    try {
      await ref
          .read(apiProvider)
          .money
          .putMoneySettings(body: MoneySettingsRequest(enabled: on));
      ref.invalidate(moneySettingsProvider);
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final on = ref.watch(moneyOnProvider);
    return GlassCard(
      padding: EdgeInsets.zero,
      child: Column(
        children: [
          SwitchListTile(
            value: on,
            onChanged: _saving ? null : _set,
            secondary: const Icon(LucideIcons.wallet),
            title: Text(l10n.moneySettingsSwitch),
            subtitle: Text(on ? l10n.moneySettingsOn : l10n.moneySettingsOff),
          ),
          if (on) ...[
            const Divider(height: 1),
            ListTile(
              leading: const Icon(LucideIcons.chartNoAxesColumn),
              title: Text(l10n.moneyOpen),
              trailing: const Icon(LucideIcons.chevronRight),
              onTap: () => context.push(AppRoutes.money),
            ),
          ],
        ],
      ),
    );
  }
}
