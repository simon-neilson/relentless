import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../startup/splash_handover.dart';
import '../../theme/tokens.g.dart';
import '../../ui/brand_mark.dart';
import '../../ui/error_message.dart';
import '../../ui/gradient_button.dart';
import '../../ui/screen_background.dart';
import 'app_lock.dart';

/// Covers the app while it's locked (FR-ACC-07), keeping whatever was open
/// underneath. Never over the splash: the lock waits for it to hand over.
class AppLockGate extends ConsumerWidget {
  const AppLockGate({super.key, required this.child});

  final Widget child;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final splashDone = ref.watch(
      splashHandoverProvider.select((splash) => splash.finished),
    );
    final covered = ref.watch(appLockProvider) && splashDone;
    return Stack(
      children: [
        ExcludeSemantics(excluding: covered, child: child),
        if (covered) const Positioned.fill(child: LockScreen()),
      ],
    );
  }
}

/// Nothing sensitive shows here (SPEC §9.3): just the mark and an Unlock button.
class LockScreen extends ConsumerStatefulWidget {
  const LockScreen({super.key});

  @override
  ConsumerState<LockScreen> createState() => _LockScreenState();
}

class _LockScreenState extends ConsumerState<LockScreen> {
  bool _failed = false;
  bool _asking = false;

  @override
  void initState() {
    super.initState();
    // Ask straight away; the button is there if that's cancelled.
    WidgetsBinding.instance.addPostFrameCallback((_) => _unlock());
  }

  Future<void> _unlock() async {
    if (_asking || !mounted) return;
    setState(() => _asking = true);
    final reason = AppLocalizations.of(context).lockReason;
    final unlocked = await ref.read(appLockProvider.notifier).unlock(reason);
    if (mounted) {
      setState(() {
        _asking = false;
        _failed = !unlocked;
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return ScreenBackground(
      child: Material(
        type: MaterialType.transparency,
        child: SafeArea(
          child: Padding(
            padding: const EdgeInsets.symmetric(
              horizontal: TokenLayout.screenPaddingX,
            ),
            child: Column(
              children: [
                const Spacer(),
                const SizedBox.square(
                  dimension: 132,
                  child: Stack(
                    alignment: Alignment.center,
                    children: [
                      BrandRing(),
                      Icon(
                        LucideIcons.lock,
                        size: 40,
                        color: TokenColors.textPrimary,
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: TokenSpace.s28),
                Semantics(
                  header: true,
                  child: Text(
                    l10n.lockTitle,
                    style: TokenText.displayM,
                    textAlign: TextAlign.center,
                  ),
                ),
                const Spacer(),
                if (_failed) ...[
                  ErrorMessage(l10n.lockFailed),
                  const SizedBox(height: TokenSpace.s16),
                ],
                GradientButton(
                  label: l10n.lockUnlock,
                  busy: _asking,
                  onPressed: _unlock,
                ),
                const SizedBox(height: TokenSpace.s28),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
