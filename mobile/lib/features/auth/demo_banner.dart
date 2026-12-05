import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import 'demo_account.dart';
import 'session.dart';

/// A strip across the top of every screen in a demo account (FR-ACC-12): the
/// person is made up and everyone who opens it shares it.
class DemoBanner extends ConsumerWidget {
  const DemoBanner({super.key, required this.child, this.demo});

  final Widget child;

  /// Overrides [demoAccountProvider], for tests.
  final bool? demo;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final show =
        demo ??
        (ref.watch(demoAccountProvider) &&
            ref.watch(sessionProvider) == SessionStatus.signedIn);
    if (!show) return child;
    final media = MediaQuery.of(context);
    final text = AppLocalizations.of(context).demoBanner;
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
            color: TokenColors.accentBlue.withValues(alpha: 0.16),
            child: Text(
              text,
              textAlign: TextAlign.center,
              style: TokenText.caption.copyWith(
                color: TokenColors.accentLight,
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
