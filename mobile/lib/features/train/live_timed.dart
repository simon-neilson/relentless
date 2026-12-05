import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_text.dart';
import '../../ui/section_label.dart';
import '../../ui/session_icons.dart';
import 'session_kinds_providers.dart';

/// The running time of a session whose type records no weight (FR-TRN-40),
/// with its type and category: what it is and how long it has run, which
/// is what it records. The live screen rebuilds it every second.
class TimedClockCard extends ConsumerWidget {
  const TimedClockCard({super.key, required this.workout, this.kind});

  final WorkoutView workout;

  /// Its type and category, once known.
  final SessionKind? kind;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final started = workout.startedAt;
    final now = ref.read(clockProvider)();
    final elapsed = started == null ? Duration.zero : now.difference(started);
    final label = [
      ?kind?.type.name,
      ?kind?.category.name,
    ].where((s) => s.isNotEmpty).join(' · ');
    final time = clockOf(elapsed);
    return GlassCard(
      hero: true,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          if (kind case final kind?)
            Row(
              children: [
                Icon(
                  sessionIcon(kind.type.icon ?? kind.category.icon),
                  size: 16,
                  color: TokenColors.accentLight,
                ),
                const SizedBox(width: TokenSpace.s8),
                Expanded(child: SectionLabel(label)),
              ],
            ),
          const SizedBox(height: TokenSpace.s8),
          Semantics(
            label: l10n.trainElapsedSemantics(time),
            excludeSemantics: true,
            child: GradientText(
              time,
              style: TokenText.displayXL.copyWith(
                fontFeatures: const [FontFeature.tabularFigures()],
              ),
            ),
          ),
          const SizedBox(height: TokenSpace.s4),
          Text(
            l10n.trainTimedHint,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
        ],
      ),
    );
  }

  /// "4:07", or "1:04:07" past the hour.
  static String clockOf(Duration d) {
    final seconds = d.inSeconds < 0 ? 0 : d.inSeconds;
    final h = seconds ~/ 3600;
    final m = (seconds % 3600) ~/ 60;
    final s = (seconds % 60).toString().padLeft(2, '0');
    return h > 0 ? '$h:${m.toString().padLeft(2, '0')}:$s' : '$m:$s';
  }
}

/// The session's notes while it runs: what it was spent on, or anything to
/// remember. Each change goes to [onChanged] once typing stops, or when the
/// field is left.
class SessionNotesCard extends StatefulWidget {
  const SessionNotesCard({
    super.key,
    required this.notes,
    required this.onChanged,
  });

  final String notes;
  final void Function(String notes) onChanged;

  @override
  State<SessionNotesCard> createState() => _SessionNotesCardState();
}

class _SessionNotesCardState extends State<SessionNotesCard> {
  late final _text = TextEditingController(text: widget.notes);
  final _focus = FocusNode();
  Timer? _wait;

  @override
  void initState() {
    super.initState();
    _focus.addListener(() {
      if (!_focus.hasFocus) _send();
    });
  }

  @override
  void dispose() {
    _send();
    _text.dispose();
    _focus.dispose();
    super.dispose();
  }

  void _changed(String _) {
    _wait?.cancel();
    _wait = Timer(const Duration(milliseconds: 800), _send);
  }

  void _send() {
    if (_wait == null) return;
    _wait!.cancel();
    _wait = null;
    widget.onChanged(_text.text.trim());
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          SectionLabel(l10n.trainNotes),
          const SizedBox(height: TokenSpace.s8),
          TextField(
            key: const ValueKey('trainSessionNotes'),
            controller: _text,
            focusNode: _focus,
            minLines: 3,
            maxLines: 8,
            maxLength: 1000,
            textCapitalization: TextCapitalization.sentences,
            decoration: InputDecoration(hintText: l10n.trainTimedNotesHint),
            onChanged: _changed,
            onTapOutside: (_) => _focus.unfocus(),
          ),
        ],
      ),
    );
  }
}
