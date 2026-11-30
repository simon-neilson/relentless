import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/form_page.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../coach/context_sections.dart';
import 'setup_step.dart';

/// The section the essentials start with: what you want to change.
const goalsSectionType = 'goals_phases';

/// Onboarding's last step, Build your coach (SPEC §7.4 step 7, FR-ACC-05;
/// app review, recommendation 9). Rather than ten sections to find and
/// start, it offers one thing to do first, your goals, and says what comes
/// after and roughly how long it takes. Later leaves it to the Getting
/// started card on Today.
class SetupCoachScreen extends ConsumerWidget {
  const SetupCoachScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final sections = ref.watch(contextSectionsProvider).value;
    final goals = sections
        ?.where((s) => s.type == goalsSectionType)
        .firstOrNull;

    Future<void> start() async {
      final router = GoRouter.of(context);
      await ref.read(setupStepProvider.notifier).finish();
      // Today first, so Back from the interview lands there.
      router.go(AppRoutes.today);
      final id = goals?.id;
      await router.push(
        id == null ? AppRoutes.yourCoach : AppRoutes.coachInterview(id),
      );
    }

    return FormPage(
      title: l10n.setupCoachTitle,
      intro: l10n.setupCoachIntro,
      children: [
        GlassCard(
          padding: EdgeInsets.zero,
          child: Column(
            children: [
              for (final (index, (icon, title, body)) in [
                (
                  LucideIcons.target,
                  l10n.setupCoachGoals,
                  l10n.setupCoachGoalsBody,
                ),
                (
                  LucideIcons.messageCircle,
                  l10n.setupCoachStyle,
                  l10n.setupCoachStyleBody,
                ),
                (
                  LucideIcons.heartPulse,
                  l10n.setupCoachHealth,
                  l10n.setupCoachHealthBody,
                ),
              ].indexed) ...[
                if (index > 0) const Divider(height: 1),
                ListTile(
                  leading: Icon(icon),
                  title: Text(title),
                  subtitle: Text(body),
                ),
              ],
            ],
          ),
        ),
        const SizedBox(height: TokenSpace.s24),
        GradientButton(label: l10n.setupCoachStart, onPressed: start),
        const SizedBox(height: TokenSpace.s8),
        Center(
          child: TextButton(
            onPressed: () => ref.read(setupStepProvider.notifier).finish(),
            child: Text(l10n.setupCoachLater),
          ),
        ),
      ],
    );
  }
}
