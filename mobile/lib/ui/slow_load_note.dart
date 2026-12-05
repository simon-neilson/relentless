import 'dart:async';

import 'package:material_ui/material_ui.dart';

import '../l10n/app_localizations.dart';
import '../theme/tokens.g.dart';

/// A line under a loading screen's placeholders that says what's happening
/// when it takes a while (NFR-UX-04). After a quiet spell the server and the
/// database are both asleep, so the first load can take several seconds:
/// rather than leave grey shapes with no word, it says it's waking the server,
/// and later that it's still on it. Nothing shows for a quick load.
class SlowLoadNote extends StatefulWidget {
  const SlowLoadNote({
    super.key,
    this.waking = const Duration(seconds: 2),
    this.still = const Duration(seconds: 8),
    this.centred = false,
  });

  /// Centred text with no spinner of its own, for under a spinner that's
  /// already showing ([LoadingCentre]).
  final bool centred;

  /// When the first line shows.
  final Duration waking;

  /// When it changes to say it's still loading.
  final Duration still;

  @override
  State<SlowLoadNote> createState() => _SlowLoadNoteState();
}

enum _Stage { quiet, waking, still }

class _SlowLoadNoteState extends State<SlowLoadNote> {
  _Stage _stage = _Stage.quiet;
  final List<Timer> _timers = [];

  @override
  void initState() {
    super.initState();
    _timers
      ..add(Timer(widget.waking, () => _to(_Stage.waking)))
      ..add(Timer(widget.still, () => _to(_Stage.still)));
  }

  void _to(_Stage stage) {
    if (mounted) setState(() => _stage = stage);
  }

  @override
  void dispose() {
    for (final timer in _timers) {
      timer.cancel();
    }
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final text = switch (_stage) {
      _Stage.quiet => null,
      _Stage.waking => l10n.slowLoadWaking,
      _Stage.still => l10n.slowLoadStill,
    };
    return AnimatedSwitcher(
      duration: const Duration(milliseconds: 250),
      child: text == null
          ? const SizedBox.shrink()
          : Padding(
              key: ValueKey(_stage),
              padding: const EdgeInsets.only(top: TokenSpace.s16),
              child: widget.centred
                  ? _line(text, TextAlign.center)
                  : Row(
                      children: [
                        const SizedBox.square(
                          dimension: TokenSpace.s16,
                          child: CircularProgressIndicator(strokeWidth: 2),
                        ),
                        const SizedBox(width: TokenSpace.s12),
                        Expanded(child: _line(text, TextAlign.start)),
                      ],
                    ),
            ),
    );
  }

  Widget _line(String text, TextAlign align) => Text(
    text,
    textAlign: align,
    style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
  );
}

/// A screen's or a panel's loading spinner, centred, with the [SlowLoadNote]
/// under it when the load takes a while. Where there's no room for the note,
/// such as a small card, it's the spinner alone.
class LoadingCentre extends StatelessWidget {
  const LoadingCentre({super.key});

  /// The height below which there's no room for the note.
  static const double _roomForNote = 160;

  @override
  Widget build(BuildContext context) => LayoutBuilder(
    builder: (context, constraints) => Center(
      child: constraints.maxHeight < _roomForNote
          ? const CircularProgressIndicator()
          : const Padding(
              padding: EdgeInsets.symmetric(horizontal: TokenSpace.s24),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                children: [
                  CircularProgressIndicator(),
                  SlowLoadNote(centred: true),
                ],
              ),
            ),
    ),
  );
}
