import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import 'set_quantities.dart';
import 'set_timer_notice.dart';
import 'stepper_field.dart';
import 'train_format.dart';

/// The controls for a set's quantities other than weight and reps
/// (FR-TRN-40): a timer, a distance, a counter and a number field. Each shows
/// only when the exercise records it. A set that records only that it was
/// done needs none: the dock's button logs it.
class QuantityControls extends StatelessWidget {
  const QuantityControls({
    super.key,
    required this.quantities,
    required this.seconds,
    required this.meters,
    required this.count,
    required this.value,
    required this.onSeconds,
    required this.onMeters,
    required this.onCount,
    required this.onValue,
    this.unit,
    this.targetSeconds,
    this.suggested = false,
    this.timerWords,
    this.onTimerFinish,
  });

  final Set<SetQuantity> quantities;
  final int? seconds;
  final num? meters;
  final int? count;
  final num? value;
  final ValueChanged<int> onSeconds;
  final ValueChanged<num> onMeters;
  final ValueChanged<int> onCount;
  final ValueChanged<num> onValue;

  /// The unit of the number, such as points; null for none.
  final String? unit;

  /// When set, the timer counts down from it; otherwise it counts up.
  final int? targetSeconds;
  final bool suggested;

  /// What the timer's notification says, and what its finish does.
  final SetTimerWords? timerWords;
  final VoidCallback? onTimerFinish;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final rows = <Widget>[
      if (quantities.contains(SetQuantity.time))
        SetTimerField(
          seconds: seconds,
          targetSeconds: targetSeconds,
          onChanged: onSeconds,
          words: timerWords,
          onFinish: onTimerFinish,
        ),
      if (quantities.contains(SetQuantity.distance))
        StepperField(
          value: meters == null ? '–' : '${meters!.round()}',
          unit: l10n.trainMetres,
          decimal: false,
          suggested: suggested,
          semanticsLabel: l10n.trainDistance,
          decreaseLabel: l10n.trainDecreaseDistance,
          increaseLabel: l10n.trainIncreaseDistance,
          onStep: (d) => onMeters(((meters ?? 0) + d * 100).clamp(0, 1000000)),
          onTyped: onMeters,
        ),
      if (quantities.contains(SetQuantity.count))
        StepperField(
          value: '${count ?? '–'}',
          unit: l10n.trainCount,
          decimal: false,
          suggested: suggested,
          semanticsLabel: l10n.trainCount,
          decreaseLabel: l10n.trainDecreaseCount,
          increaseLabel: l10n.trainIncreaseCount,
          onStep: (d) => onCount(((count ?? 0) + d).clamp(0, 100000)),
          onTyped: (n) => onCount(n.round()),
        ),
      if (quantities.contains(SetQuantity.number))
        StepperField(
          value: value == null ? '–' : TrainFormat.load(value),
          unit: unit ?? l10n.trainNumber,
          suggested: suggested,
          semanticsLabel: l10n.trainNumber,
          decreaseLabel: l10n.trainDecreaseNumber,
          increaseLabel: l10n.trainIncreaseNumber,
          onStep: (d) => onValue((value ?? 0) + d),
          onTyped: onValue,
        ),
    ];
    return Column(
      children: [
        for (final row in rows)
          Padding(padding: const EdgeInsets.only(top: 8), child: row),
      ],
    );
  }
}

/// A set's time (FR-TRN-40): a timer that counts up, or down from the
/// set's target, with start, pause and reset. A tap on the time types it.
///
/// It runs on the clock, not on ticks, so it keeps going with the app
/// closed. With [words], it shows in the notification bar while it runs,
/// with pause and finish there too (FR-TRN-42); finish stops it and calls
/// [onFinish].
class SetTimerField extends ConsumerStatefulWidget {
  const SetTimerField({
    super.key,
    required this.seconds,
    required this.onChanged,
    this.targetSeconds,
    this.words,
    this.onFinish,
  });

  /// The time so far, or null before it starts.
  final int? seconds;
  final int? targetSeconds;
  final ValueChanged<int> onChanged;

  /// What its notification says; null for none.
  final SetTimerWords? words;

  /// Logs the set, when finish is pressed on the notification.
  final VoidCallback? onFinish;

  @override
  ConsumerState<SetTimerField> createState() => _SetTimerFieldState();
}

class _SetTimerFieldState extends ConsumerState<SetTimerField> {
  Timer? _ticker;

  /// When it was last started, and the time it had then.
  DateTime? _since;
  int _base = 0;

  /// Whether its notification is showing.
  bool _noticed = false;
  StreamSubscription<SetTimerAction>? _actions;
  late final SetTimerNotice _notice = ref.read(setTimerNoticeProvider);

  // Kept for the widget's life: the dialog still reads it as it closes.
  final _typed = TextEditingController();

  bool get _running => _since != null;

  DateTime _now() => ref.read(clockProvider)();

  int get _elapsed => _since == null
      ? widget.seconds ?? 0
      : _base + _now().difference(_since!).inSeconds;

  @override
  void initState() {
    super.initState();
    if (widget.words != null) {
      _actions = _notice.actions.listen(_onAction);
    }
  }

  void _onAction(SetTimerAction action) {
    if (!mounted) return;
    switch (action) {
      case SetTimerAction.pause:
        if (_running) _toggle();
      case SetTimerAction.resume:
        if (!_running) _toggle();
      case SetTimerAction.finish:
        _stop();
        _clearNotice();
        widget.onFinish?.call();
    }
  }

  void _toggle() {
    if (_running) {
      _stop();
    } else {
      _base = widget.seconds ?? 0;
      _ticker = Timer.periodic(const Duration(seconds: 1), (_) => _tick());
      setState(() => _since = _now());
    }
    _showNotice();
  }

  void _tick() => widget.onChanged(_elapsed);

  /// Stops the clock, keeping the time it reached.
  void _stop() {
    if (!_running) return;
    final reached = _elapsed;
    _ticker?.cancel();
    _ticker = null;
    setState(() => _since = null);
    widget.onChanged(reached);
  }

  void _reset() {
    _ticker?.cancel();
    _ticker = null;
    setState(() => _since = null);
    widget.onChanged(0);
    _clearNotice();
  }

  void _showNotice() {
    final words = widget.words;
    if (words == null) return;
    _noticed = true;
    unawaited(
      _notice.show(
        words: words,
        seconds: _elapsed,
        since: _since,
        target: widget.targetSeconds,
      ),
    );
  }

  void _clearNotice() {
    if (!_noticed) return;
    _noticed = false;
    unawaited(_notice.clear());
  }

  @override
  void dispose() {
    _ticker?.cancel();
    unawaited(_actions?.cancel());
    _clearNotice();
    _typed.dispose();
    super.dispose();
  }

  Future<void> _type() async {
    final l10n = AppLocalizations.of(context);
    final controller = _typed
      ..text = widget.seconds == null ? '' : '${widget.seconds}';
    final typed = await showDialog<int>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(l10n.trainTimeSeconds),
        content: TextField(
          controller: controller,
          autofocus: true,
          keyboardType: TextInputType.number,
          onSubmitted: (t) => Navigator.of(context).pop(int.tryParse(t)),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(),
            child: Text(l10n.cancel),
          ),
          TextButton(
            onPressed: () =>
                Navigator.of(context).pop(int.tryParse(controller.text)),
            child: Text(l10n.trainUseNumber),
          ),
        ],
      ),
    );
    if (typed == null || typed < 0) return;
    if (_running) {
      _base = typed;
      _since = _now();
    }
    widget.onChanged(typed);
    if (_noticed) _showNotice();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final done = widget.seconds ?? 0;
    final target = widget.targetSeconds;
    final shown = target == null ? done : target - done;
    final over = target != null && done >= target;
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(TokenRadius.pill),
        border: Border.all(color: TokenColors.borderGlass),
        color: TokenColors.surfacePill,
      ),
      child: Row(
        children: [
          Expanded(
            child: Semantics(
              label: l10n.trainTime,
              button: true,
              child: InkWell(
                onTap: _type,
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      TrainFormat.clock(Duration(seconds: shown.abs())),
                      style: TokenText.title.copyWith(
                        color: over ? TokenColors.textTarget : null,
                        fontFeatures: const [FontFeature.tabularFigures()],
                      ),
                    ),
                    Text(
                      target == null
                          ? l10n.trainTimeUp
                          : l10n.trainTimeDown(
                              TrainFormat.clock(Duration(seconds: target)),
                            ),
                      style: TokenText.caption.copyWith(
                        color: TokenColors.textMuted,
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ),
          IconButton(
            tooltip: l10n.trainTimerReset,
            onPressed: done == 0 && !_running ? null : _reset,
            icon: const Icon(LucideIcons.rotateCcw, size: 18),
          ),
          IconButton.filledTonal(
            tooltip: _running ? l10n.trainTimerPause : l10n.trainTimerStart,
            onPressed: _toggle,
            icon: Icon(
              _running ? LucideIcons.pause : LucideIcons.play,
              size: 20,
            ),
          ),
        ],
      ),
    );
  }
}
