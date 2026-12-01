import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';
import 'coach_data.dart';
import 'live_run.dart';

/// Ask anything (FR-COACH-05): the question, the answer streaming in, and
/// follow-ups that carry on the same conversation.
class AskScreen extends ConsumerStatefulWidget {
  const AskScreen({super.key, required this.question});

  final String question;

  @override
  ConsumerState<AskScreen> createState() => _AskScreenState();
}

class _Turn {
  _Turn(this.question, this.run, this.followUpOf);
  final String question;
  final Stream<CoachRun> run;
  final String? followUpOf;
  String? answerId;

  /// The answer is written, or the run stopped.
  bool finished = false;
}

class _AskScreenState extends ConsumerState<AskScreen> {
  final _turns = <_Turn>[];
  final _followUp = TextEditingController();

  @override
  void initState() {
    super.initState();
    _ask(widget.question);
  }

  @override
  void dispose() {
    _followUp.dispose();
    super.dispose();
  }

  void _ask(String question, {String? followUpOf}) {
    final streams = ref.read(coachStreamsProvider);
    late final _Turn turn;
    final run = follow(streams.ask(question, followUpOf: followUpOf))
        .map((state) {
          if (state.output?.id case final id?) turn.answerId = id;
          if (!state.running && !turn.finished) {
            turn.finished = true;
            // Lets the follow-up box send again.
            scheduleMicrotask(() {
              if (mounted) setState(() {});
            });
          }
          return state;
        })
        .asBroadcastStream();
    turn = _Turn(question, run, followUpOf);
    _turns.add(turn);
  }

  void _retry(_Turn turn) {
    setState(() {
      _turns.remove(turn);
      _ask(turn.question, followUpOf: turn.followUpOf);
    });
  }

  /// The last answer is still being written. A follow-up waits for it, so it
  /// carries on that answer rather than starting a question of its own.
  bool get _answering => _turns.lastOrNull?.finished == false;

  void _sendFollowUp() {
    final question = _followUp.text.trim();
    final last = _turns.lastOrNull;
    if (question.isEmpty || last == null || _answering) return;
    _followUp.clear();
    setState(() => _ask(question, followUpOf: last.answerId));
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          backgroundColor: Colors.transparent,
          title: Text(l10n.coachAskTitle),
        ),
        body: SafeArea(
          top: false,
          child: Column(
            children: [
              Expanded(
                child: ListView(
                  padding: const EdgeInsets.symmetric(
                    horizontal: TokenLayout.screenPaddingX,
                    vertical: TokenSpace.s12,
                  ),
                  children: [
                    for (final turn in _turns) ...[
                      _Question(turn.question),
                      const SizedBox(height: TokenSpace.s12),
                      GlassCard(
                        child: LiveRun(
                          key: ObjectKey(turn),
                          run: turn.run,
                          onRetry: () => _retry(turn),
                          onFinished: () =>
                              ref.invalidate(recentQuestionsProvider),
                        ),
                      ),
                      const SizedBox(height: TokenLayout.cardGap),
                    ],
                  ],
                ),
              ),
              Padding(
                padding: const EdgeInsets.fromLTRB(
                  TokenLayout.screenPaddingX,
                  0,
                  TokenLayout.screenPaddingX,
                  TokenSpace.s12,
                ),
                child: TextField(
                  controller: _followUp,
                  minLines: 1,
                  maxLines: 4,
                  maxLength: 2000,
                  textInputAction: TextInputAction.send,
                  onSubmitted: (_) => _sendFollowUp(),
                  decoration: InputDecoration(
                    hintText: l10n.coachFollowUpHint,
                    counterText: '',
                    suffixIcon: IconButton(
                      tooltip: l10n.coachAskSend,
                      icon: const Icon(LucideIcons.send),
                      onPressed: _answering ? null : _sendFollowUp,
                    ),
                  ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _Question extends StatelessWidget {
  const _Question(this.text);

  final String text;

  @override
  Widget build(BuildContext context) {
    return Align(
      alignment: Alignment.centerRight,
      child: Container(
        constraints: const BoxConstraints(maxWidth: 320),
        padding: const EdgeInsets.symmetric(
          horizontal: TokenSpace.s14,
          vertical: TokenSpace.s10,
        ),
        decoration: BoxDecoration(
          color: TokenColors.userBubbleFill,
          borderRadius: BorderRadius.circular(TokenRadius.tile),
          border: Border.all(
            color: TokenColors.userBubbleBorder,
            width: TokenColors.userBubbleBorderWidth,
          ),
        ),
        child: Text(text, style: TokenText.body),
      ),
    );
  }
}
