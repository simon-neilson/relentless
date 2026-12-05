import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/brand_mark.dart';
import '../../ui/error_message.dart';
import '../../ui/gradient_button.dart';
import '../../ui/screen_background.dart';
import '../startup/splash_handover.dart';
import '../train/live_session.dart';
import 'app_update.dart';

/// Keeps the app up to date (SPEC §4.29): a strip across the top while a
/// newer build is ready (FR-UPD-03), and a screen over everything, the
/// sign-in screen too, while this build is too old to use (FR-UPD-04). The
/// screen never covers a session under way: it waits for it to end.
class AppUpdateGate extends ConsumerWidget {
  const AppUpdateGate({super.key, required this.child});

  final Widget child;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final update = ref.watch(appUpdateProvider);
    final splashDone = ref.watch(
      splashHandoverProvider.select((splash) => splash.finished),
    );
    final sessionUnderWay = ref.watch(
      liveSessionProvider.select((s) => s.view?['status'] == 'ACTIVE'),
    );
    final stopped = update.needed && splashDone && !sessionUnderWay;
    final strip = splashDone ? update.strip : null;
    Widget body = child;
    if (strip != null) body = _WithStrip(strip: strip, child: body);
    return Stack(
      children: [
        ExcludeSemantics(excluding: stopped, child: body),
        if (stopped) const Positioned.fill(child: UpdateNeededScreen()),
      ],
    );
  }
}

/// The strip and the app beneath it, which no longer pads for the status
/// bar the strip now sits under.
class _WithStrip extends ConsumerWidget {
  const _WithStrip({required this.strip, required this.child});

  final UpdateStrip strip;
  final Widget child;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final media = MediaQuery.of(context);
    return Column(
      children: [
        UpdateStripBar(strip: strip, topPadding: media.padding.top),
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

/// "A newer Relentless is ready", with Update and ✕ (FR-UPD-03).
class UpdateStripBar extends ConsumerWidget {
  const UpdateStripBar({super.key, required this.strip, this.topPadding = 0});

  final UpdateStrip strip;
  final double topPadding;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final text = switch (strip) {
      UpdateStrip.app => l10n.updateStripApp,
      UpdateStrip.watch => l10n.updateStripWatch,
      UpdateStrip.both => l10n.updateStripBoth,
      UpdateStrip.watchNeeded => l10n.updateStripWatchNeeded,
    };
    // Only the watch's is newer: Update downloads the watch app.
    final watchOnly =
        strip == UpdateStrip.watch || strip == UpdateStrip.watchNeeded;
    final controller = ref.read(appUpdateProvider.notifier);
    return Material(
      color: TokenColors.accentBlue.withValues(alpha: 0.16),
      child: Padding(
        padding: EdgeInsets.only(
          top: topPadding,
          left: TokenSpace.s16,
          right: TokenSpace.s4,
        ),
        child: Row(
          children: [
            const Icon(
              LucideIcons.download,
              size: 16,
              color: TokenColors.accentLight,
            ),
            const SizedBox(width: TokenSpace.s8),
            Expanded(
              child: Text(
                text,
                style: TokenText.caption.copyWith(
                  color: TokenColors.accentLight,
                  fontWeight: FontWeight.w600,
                ),
              ),
            ),
            TextButton(
              onPressed: () => unawaited(controller.download(watch: watchOnly)),
              child: Text(l10n.updateStripAction),
            ),
            Semantics(
              button: true,
              label: l10n.updateStripClose,
              excludeSemantics: true,
              child: InkResponse(
                onTap: () => unawaited(controller.dismiss()),
                radius: TokenSpace.s20,
                child: const Padding(
                  padding: EdgeInsets.all(TokenSpace.s12),
                  child: Icon(
                    LucideIcons.x,
                    size: 16,
                    color: TokenColors.textMuted,
                  ),
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// "Update Relentless to carry on" (FR-UPD-04): what's on the phone is kept,
/// and the update is a download and an install away.
class UpdateNeededScreen extends ConsumerStatefulWidget {
  const UpdateNeededScreen({super.key});

  @override
  ConsumerState<UpdateNeededScreen> createState() => _UpdateNeededScreenState();
}

class _UpdateNeededScreenState extends ConsumerState<UpdateNeededScreen> {
  bool _copied = false;
  bool _checked = false;

  Future<void> _download() async {
    final opened = await ref.read(appUpdateProvider.notifier).download();
    if (mounted) setState(() => _copied = !opened);
  }

  Future<void> _checkAgain() async {
    await ref.read(appUpdateProvider.notifier).check(byHand: true);
    if (mounted) setState(() => _checked = true);
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final update = ref.watch(appUpdateProvider);
    final String? note = update.failed
        ? l10n.updateCheckFailed
        : _copied
        ? l10n.updateLinkCopied
        : _checked && update.needed && !update.checking
        ? l10n.updateNeededStill
        : null;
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
                        LucideIcons.download,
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
                    l10n.updateNeededTitle,
                    style: TokenText.displayM,
                    textAlign: TextAlign.center,
                  ),
                ),
                const SizedBox(height: TokenSpace.s16),
                Text(
                  l10n.updateNeededBody,
                  style: TokenText.body,
                  textAlign: TextAlign.center,
                ),
                const SizedBox(height: TokenSpace.s12),
                Text(
                  l10n.updateNeededSteps,
                  style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
                  textAlign: TextAlign.center,
                ),
                const Spacer(),
                if (note != null) ...[
                  ErrorMessage(note),
                  const SizedBox(height: TokenSpace.s16),
                ],
                GradientButton(
                  label: l10n.updateNeededDownload,
                  onPressed: () => unawaited(_download()),
                ),
                const SizedBox(height: TokenSpace.s8),
                TextButton(
                  onPressed: update.checking
                      ? null
                      : () => unawaited(_checkAgain()),
                  child: Text(l10n.updateNeededCheckAgain),
                ),
                const SizedBox(height: TokenSpace.s20),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
