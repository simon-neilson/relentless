import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/gradient_button.dart';
import '../../ui/screen_background.dart';
import 'tour_seen.dart';
import 'tour_steps.dart';

/// The welcome tour (FR-ACC-08), and its replay from Settings (FR-ACC-09).
///
/// Nothing advances on its own: swipe, or tap Next and Back. Skip ends it at
/// once. It's all bundled, makes no network calls and collects nothing, so it
/// can run before consent.
class TourScreen extends ConsumerStatefulWidget {
  const TourScreen({super.key, this.replay = false});

  /// Replaying from Settings: the last step's buttons become Done, which goes
  /// back to where you were.
  final bool replay;

  @override
  ConsumerState<TourScreen> createState() => _TourScreenState();
}

class _TourScreenState extends ConsumerState<TourScreen> {
  final _pages = PageController();
  final _steps = TourStep.shown;
  int _index = 0;

  bool get _isFirst => _index == 0;
  bool get _isLast => _index == _steps.length - 1;

  @override
  void dispose() {
    _pages.dispose();
    super.dispose();
  }

  void _goTo(int index) {
    final duration = MediaQuery.disableAnimationsOf(context)
        ? Duration.zero
        : TokenMotion.slow;
    if (duration == Duration.zero) {
      _pages.jumpToPage(index);
    } else {
      _pages.animateToPage(index, duration: duration, curve: TokenMotion.ease);
    }
  }

  /// Ends the tour and goes to [route], or back to Settings when replaying.
  Future<void> _finish(String route) async {
    if (widget.replay) {
      context.pop();
      return;
    }
    await ref.read(tourSeenProvider.notifier).markSeen();
    if (mounted) context.go(route);
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return PopScope(
      // System back goes to the previous step.
      canPop: _isFirst,
      onPopInvokedWithResult: (didPop, _) {
        if (!didPop) _goTo(_index - 1);
      },
      child: ScreenBackground(
        child: Scaffold(
          backgroundColor: Colors.transparent,
          body: SafeArea(
            child: Column(
              children: [
                Align(
                  alignment: Alignment.centerRight,
                  child: Padding(
                    padding: const EdgeInsets.only(
                      right: TokenSpace.s8,
                      top: TokenSpace.s4,
                    ),
                    child: TextButton(
                      onPressed: () => _finish(AppRoutes.register),
                      child: Text(l10n.tourSkip),
                    ),
                  ),
                ),
                Expanded(
                  child: PageView(
                    controller: _pages,
                    onPageChanged: (index) => setState(() => _index = index),
                    children: [
                      for (final step in _steps) _StepPage(step: step),
                    ],
                  ),
                ),
                _Dots(count: _steps.length, index: _index),
                Padding(
                  padding: const EdgeInsets.fromLTRB(
                    TokenLayout.screenPaddingX,
                    TokenSpace.s20,
                    TokenLayout.screenPaddingX,
                    TokenSpace.s16,
                  ),
                  child: _isLast ? _lastStepActions(l10n) : _stepActions(l10n),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }

  Widget _stepActions(AppLocalizations l10n) {
    final next = GradientButton(
      label: l10n.tourNext,
      onPressed: () => _goTo(_index + 1),
    );
    return Column(
      children: [
        if (_isFirst)
          next
        else
          Row(
            children: [
              TextButton(
                onPressed: () => _goTo(_index - 1),
                child: Text(l10n.tourBack),
              ),
              const SizedBox(width: TokenSpace.s12),
              Expanded(child: next),
            ],
          ),
        if (_isFirst && !widget.replay)
          TextButton(
            onPressed: () => _finish(AppRoutes.signIn),
            child: Text(l10n.tourSignIn),
          )
        else
          const SizedBox(height: TokenLayout.minTouchTarget),
      ],
    );
  }

  Widget _lastStepActions(AppLocalizations l10n) {
    return Column(
      children: [
        if (widget.replay)
          GradientButton(
            label: l10n.tourDone,
            onPressed: () => _finish(AppRoutes.today),
          )
        else
          GradientButton(
            label: l10n.tourGetStarted,
            onPressed: () => _finish(AppRoutes.register),
          ),
        Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: [
            if (!_isFirst)
              TextButton(
                onPressed: () => _goTo(_index - 1),
                child: Text(l10n.tourBack),
              ),
            if (!widget.replay)
              Flexible(
                child: TextButton(
                  onPressed: () => _finish(AppRoutes.signIn),
                  child: Text(l10n.tourHaveAccount, textAlign: TextAlign.end),
                ),
              )
            else
              const SizedBox(height: TokenLayout.minTouchTarget),
          ],
        ),
        if (!widget.replay)
          TextButton(
            onPressed: () => _finish(AppRoutes.signInDemo),
            child: Text(l10n.tourTryDemo),
          ),
      ],
    );
  }
}

class _StepPage extends StatelessWidget {
  const _StepPage({required this.step});

  final TourStep step;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    // Centred in the space there is. Text scales with the system size, and
    // scrolls rather than clipping.
    return LayoutBuilder(
      builder: (context, constraints) => SingleChildScrollView(
        padding: const EdgeInsets.symmetric(
          horizontal: TokenLayout.screenPaddingX,
        ),
        child: ConstrainedBox(
          constraints: BoxConstraints(minHeight: constraints.maxHeight),
          child: Column(
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              SizedBox(height: 260, child: Center(child: step.animation())),
              const SizedBox(height: TokenSpace.s28),
              Semantics(
                header: true,
                child: Text(
                  step.title(l10n),
                  textAlign: TextAlign.center,
                  style: TokenText.displayL,
                ),
              ),
              const SizedBox(height: TokenSpace.s12),
              Text(
                step.body(l10n),
                textAlign: TextAlign.center,
                style: TokenText.body.copyWith(color: TokenColors.textMuted),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// Where you are in the tour. Screen readers hear "Step 1 of 2".
class _Dots extends StatelessWidget {
  const _Dots({required this.count, required this.index});

  final int count;
  final int index;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      label: AppLocalizations.of(context).tourStepOf(index + 1, count),
      excludeSemantics: true,
      child: Row(
        mainAxisAlignment: MainAxisAlignment.center,
        children: [
          for (var i = 0; i < count; i++)
            AnimatedContainer(
              duration: TokenMotion.base,
              curve: TokenMotion.ease,
              margin: const EdgeInsets.symmetric(horizontal: TokenSpace.s4),
              width: i == index ? 18 : 6,
              height: 6,
              decoration: BoxDecoration(
                borderRadius: BorderRadius.circular(TokenRadius.pill),
                gradient: i == index ? TokenGradients.brand : null,
                color: i == index ? null : TokenColors.surfaceTrack,
              ),
            ),
        ],
      ),
    );
  }
}
