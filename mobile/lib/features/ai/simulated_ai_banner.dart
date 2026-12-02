import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_providers.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../auth/session.dart';

/// Whether Claude is simulated in the API this app talks to, as it is
/// everywhere but production (TEST-STRATEGY §4.2). Asked once per sign-in. If
/// the API can't be reached, it's taken as real: the banner is a warning, not
/// a feature.
final aiSimulatedProvider = FutureProvider<bool>((ref) async {
  if (ref.watch(sessionProvider) != SessionStatus.signedIn) return false;
  try {
    final status = await ref.watch(apiProvider).aiSettings.getAiStatus();
    return status.simulated ?? false;
  } catch (_) {
    return false;
  }
});

/// A strip across the top of every screen when Claude is simulated, so no
/// one takes a canned answer for the coach's.
class SimulatedAiBanner extends ConsumerWidget {
  const SimulatedAiBanner({super.key, required this.child, this.simulated});

  final Widget child;

  /// Overrides [aiSimulatedProvider], for tests.
  final bool? simulated;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final show = simulated ?? ref.watch(aiSimulatedProvider).value ?? false;
    if (!show) return child;
    final media = MediaQuery.of(context);
    final text = AppLocalizations.of(context).simulatedAiBanner;
    return Column(
      children: [
        Semantics(
          container: true,
          label: text,
          excludeSemantics: true,
          child: Container(
            width: double.infinity,
            padding: EdgeInsets.only(
              top: media.padding.top + TokenSpace.s4,
              bottom: TokenSpace.s4,
              left: TokenSpace.s16,
              right: TokenSpace.s16,
            ),
            color: TokenColors.statusWarning.withValues(alpha: 0.16),
            child: Text(
              text,
              textAlign: TextAlign.center,
              style: TokenText.caption.copyWith(
                color: TokenColors.statusWarning,
                fontWeight: FontWeight.w600,
                decoration: TextDecoration.none,
              ),
            ),
          ),
        ),
        Expanded(
          child: MediaQuery.removePadding(
            context: context,
            removeTop: true,
            child: child,
          ),
        ),
      ],
    );
  }
}
