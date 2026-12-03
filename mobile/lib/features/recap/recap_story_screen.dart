import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/gradient_button.dart';
import '../../ui/motion.dart';
import '../../ui/screen_background.dart';
import 'recap_cards.dart';
import 'recap_data.dart';
import 'recap_share.dart';

/// Your week (FR-COACH-11): a week told as a few full-screen cards. Tap the
/// right side for the next card and the left for the one before, hold to
/// pause, swipe down to close. Each card moves on by itself after the
/// week's `cardSeconds`, unless motion is reduced (NFR-UX-05).
class RecapStoryScreen extends ConsumerWidget {
  const RecapStoryScreen({super.key, this.start});

  /// Any day in the week; the last week that has ended when null.
  final String? start;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final recap = ref.watch(weekRecapProvider(start ?? ''));
    return Scaffold(
      backgroundColor: TokenColors.bgBase,
      body: ScreenBackground(
        child: SafeArea(
          bottom: false,
          child: switch (recap) {
            AsyncData(:final value) when value.hasStory ?? false => RecapStory(
              recap: value,
            ),
            AsyncData() => _Message(text: l10n.recapNoStory),
            AsyncError() => _Message(
              text: l10n.recapLoadError,
              onRetry: () => ref.invalidate(weekRecapProvider(start ?? '')),
            ),
            _ => const Center(child: CircularProgressIndicator()),
          },
        ),
      ),
    );
  }
}

class _Message extends StatelessWidget {
  const _Message({required this.text, this.onRetry});

  final String text;
  final VoidCallback? onRetry;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Column(
      children: [
        Align(
          alignment: Alignment.centerRight,
          child: IconButton(
            tooltip: l10n.recapClose,
            icon: const Icon(LucideIcons.x, color: TokenColors.textPrimary),
            onPressed: () => context.pop(),
          ),
        ),
        Expanded(
          child: Center(
            child: Padding(
              padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                children: [
                  Text(
                    text,
                    textAlign: TextAlign.center,
                    style: TokenText.body.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
                  if (onRetry != null)
                    TextButton(
                      onPressed: onRetry,
                      child: Text(l10n.recapRetry),
                    ),
                ],
              ),
            ),
          ),
        ),
      ],
    );
  }
}

/// The story itself, for a week that has one.
class RecapStory extends StatefulWidget {
  const RecapStory({super.key, required this.recap});

  final WeekRecap recap;

  @override
  State<RecapStory> createState() => _RecapStoryState();
}

class _RecapStoryState extends State<RecapStory>
    with SingleTickerProviderStateMixin {
  late final List<RecapCard> _cards = recapCards(widget.recap);
  late final AnimationController _timer = AnimationController(
    vsync: this,
    duration: Duration(seconds: widget.recap.cardSeconds ?? 7),
  )..addStatusListener(_onTimer);
  final _seen = <int>{};
  int _index = 0;
  bool _held = false;
  bool _started = false;

  bool get _last => _index == _cards.length - 1;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_started) return;
    _started = true;
    _start();
  }

  @override
  void dispose() {
    _timer.dispose();
    super.dispose();
  }

  void _onTimer(AnimationStatus status) {
    if (status == AnimationStatus.completed && !_last) _go(_index + 1);
  }

  /// Runs this card's timer, unless motion is reduced or it's the last.
  void _start() {
    _timer.stop();
    _timer.value = 0;
    if (reduceMotion(context) || _last || _held) return;
    _timer.forward();
  }

  void _go(int index) {
    if (index < 0 || index >= _cards.length) return;
    // A card seen once shows its final figures when it comes back.
    _seen.add(_index);
    setState(() => _index = index);
    _start();
    final card = _cards[index];
    if (!_seen.contains(index) &&
        card is RecapGoalCard &&
        recapWentWell(card.goal.status)) {
      Haptics.tick();
    }
  }

  void _hold(bool held) {
    _held = held;
    if (held) {
      _timer.stop();
    } else if (!reduceMotion(context) && !_last) {
      _timer.forward();
    }
  }

  /// Share for the card showing (FR-COACH-12). The story waits meanwhile.
  Future<void> _share() async {
    _hold(true);
    await showRecapShare(context, recap: widget.recap, index: _index);
    if (mounted) _hold(false);
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final card = _cards[_index];
    final reduced = reduceMotion(context);
    final soft = card.mood.motion == MotionMood.soft;
    final firstShow = !_seen.contains(_index);
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTapUp: (details) {
        final width = context.size?.width ?? 1;
        _go(details.localPosition.dx < width / 3 ? _index - 1 : _index + 1);
      },
      onLongPressStart: (_) => _hold(true),
      onLongPressEnd: (_) => _hold(false),
      onVerticalDragEnd: (details) {
        if ((details.primaryVelocity ?? 0) > 300) context.pop();
      },
      child: Stack(
        children: [
          // The glow behind the hero, tinted by the card's mood.
          Positioned.fill(
            child: AnimatedContainer(
              duration: reduced ? Duration.zero : TokenMotion.slow,
              decoration: BoxDecoration(
                gradient: RadialGradient(
                  center: const Alignment(-0.3, -0.35),
                  radius: 0.9,
                  colors: [
                    card.mood.glow.withValues(alpha: card.mood.glowAlpha),
                    card.mood.glow.withValues(alpha: 0),
                  ],
                ),
              ),
            ),
          ),
          Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Padding(
                padding: const EdgeInsets.fromLTRB(
                  TokenLayout.screenPaddingX,
                  TokenSpace.s8,
                  TokenSpace.s4,
                  0,
                ),
                child: Row(
                  children: [
                    Expanded(
                      child: _Bars(
                        count: _cards.length,
                        index: _index,
                        timer: _timer,
                      ),
                    ),
                    IconButton(
                      tooltip: l10n.recapShare,
                      icon: const Icon(
                        LucideIcons.share2,
                        color: TokenColors.textPrimary,
                      ),
                      onPressed: _share,
                    ),
                    IconButton(
                      tooltip: l10n.recapClose,
                      icon: const Icon(
                        LucideIcons.x,
                        color: TokenColors.textPrimary,
                      ),
                      onPressed: () => context.pop(),
                    ),
                  ],
                ),
              ),
              Expanded(
                child: Semantics(
                  label: l10n.recapCardOf(_index + 1, _cards.length),
                  container: true,
                  child: AnimatedSwitcher(
                    duration: reduced
                        ? Duration.zero
                        : soft
                        ? TokenMotion.slow * 2
                        : TokenMotion.base,
                    // Cards sit at the top, so the hero lands in the same place
                    // on each.
                    layoutBuilder: (current, previous) => Stack(
                      alignment: Alignment.topCenter,
                      children: [...previous, ?current],
                    ),
                    switchInCurve: soft
                        ? TokenMotion.ease
                        : TokenMotion.emphasized,
                    transitionBuilder: (child, animation) => FadeTransition(
                      opacity: animation,
                      child: reduced
                          ? child
                          : SlideTransition(
                              position: Tween(
                                begin: const Offset(0, 0.012),
                                end: Offset.zero,
                              ).animate(animation),
                              child: child,
                            ),
                    ),
                    child: SingleChildScrollView(
                      key: ValueKey(_index),
                      padding: const EdgeInsets.fromLTRB(
                        TokenLayout.screenPaddingX,
                        TokenSpace.s24,
                        TokenLayout.screenPaddingX,
                        TokenSpace.s24,
                      ).clearSystemBar(context),
                      child: MergeSemantics(
                        child: RecapCardView(
                          card: card,
                          recap: widget.recap,
                          play: firstShow,
                        ),
                      ),
                    ),
                  ),
                ),
              ),
              if (_last) _LastActions(recap: widget.recap),
            ],
          ),
          // Screen readers move with buttons rather than taps on the sides.
          Positioned(
            left: 0,
            top: 0,
            child: Semantics(
              button: true,
              label: l10n.recapPreviousCard,
              onTap: _index > 0 ? () => _go(_index - 1) : null,
              child: const SizedBox.square(dimension: 1),
            ),
          ),
          Positioned(
            right: 0,
            top: 0,
            child: Semantics(
              button: true,
              label: l10n.recapNextCard,
              onTap: _last ? null : () => _go(_index + 1),
              child: const SizedBox.square(dimension: 1),
            ),
          ),
        ],
      ),
    );
  }
}

/// The row of thin bars at the top: filled, filling, to come.
class _Bars extends StatelessWidget {
  const _Bars({required this.count, required this.index, required this.timer});

  final int count;
  final int index;
  final AnimationController timer;

  @override
  Widget build(BuildContext context) {
    return ExcludeSemantics(
      child: AnimatedBuilder(
        animation: timer,
        builder: (context, _) => Row(
          children: [
            for (var i = 0; i < count; i++) ...[
              if (i > 0) const SizedBox(width: TokenSpace.s4),
              Expanded(
                child: ClipRRect(
                  borderRadius: BorderRadius.circular(TokenRadius.pill),
                  child: LinearProgressIndicator(
                    minHeight: 3,
                    value: i < index
                        ? 1
                        : i > index
                        ? 0
                        : timer.value,
                    backgroundColor: TokenColors.surfaceTrack,
                    color: TokenColors.textPrimary,
                  ),
                ),
              ),
            ],
          ],
        ),
      ),
    );
  }
}

/// The last card's buttons: the coach's review, earlier weeks and done.
class _LastActions extends StatelessWidget {
  const _LastActions({required this.recap});

  final WeekRecap recap;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final noGoals = recap.next?.kind == RecapNextKind.setGoals;
    return BottomActionBar(
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          GradientButton(
            label: noGoals ? l10n.recapSetGoals : l10n.recapReadReview,
            onPressed: () => context.push(
              noGoals ? AppRoutes.yourCoach : AppRoutes.coachWeekly,
            ),
          ),
          const SizedBox(height: TokenSpace.s8),
          Row(
            children: [
              Expanded(
                child: TextButton(
                  onPressed: () => context.push(AppRoutes.recapWeeks),
                  child: Text(l10n.recapEarlierWeeks),
                ),
              ),
              Expanded(
                child: TextButton(
                  onPressed: () => context.pop(),
                  child: Text(l10n.recapDone),
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }
}
