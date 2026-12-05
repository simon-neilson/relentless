import 'dart:async';

import 'package:material_ui/material_ui.dart';

import '../core/problems/problem_reporter.dart';

/// Reports [child] as stuck if it's still showing after [after] (SPEC
/// FR-ADM-15): wrap progress bars and "working" banners in it, so one left up
/// after the work ended reaches the owner. [what] names it in the report, such
/// as `log side banner`; never anything the person typed.
class StuckWatch extends StatefulWidget {
  const StuckWatch({
    super.key,
    required this.what,
    required this.child,
    this.after = const Duration(minutes: 2),
  });

  final String what;
  final Widget child;
  final Duration after;

  @override
  State<StuckWatch> createState() => _StuckWatchState();
}

class _StuckWatchState extends State<StuckWatch> {
  Timer? _timer;

  @override
  void initState() {
    super.initState();
    _timer = Timer(
      widget.after,
      () => ProblemReporter.report(
        ProblemKind.stuck,
        message:
            '${widget.what} still showing after ${widget.after.inSeconds} s',
      ),
    );
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => widget.child;
}
