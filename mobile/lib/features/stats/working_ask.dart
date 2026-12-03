import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../coaching/live_run.dart';
import 'bmr_working.dart';
import 'show_working.dart';
import 'stats_format.dart' show StatsFormat;
import 'working_preview.dart';

/// The bar pinned at the bottom of a Show the working sheet (FR-TRD-11).
class AskAboutFigureBar extends StatelessWidget {
  const AskAboutFigureBar({super.key, required this.query});

  final WorkingQuery query;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return BottomActionBar(
      child: Material(
        color: TokenColors.surfaceGlass,
        borderRadius: BorderRadius.circular(TokenRadius.pill),
        child: InkWell(
          borderRadius: BorderRadius.circular(TokenRadius.pill),
          onTap: () => openWorkingAsk(context, query),
          child: Padding(
            padding: const EdgeInsets.symmetric(
              horizontal: TokenSpace.s16,
              vertical: TokenSpace.s12,
            ),
            child: Row(
              children: [
                const Icon(
                  LucideIcons.sparkles,
                  size: 18,
                  color: TokenColors.accentLight,
                ),
                const SizedBox(width: TokenSpace.s10),
                Expanded(
                  child: Text(
                    l10n.workingAskBar,
                    style: TokenText.body.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// Opens Ask about this figure over the sheet.
Future<void> openWorkingAsk(BuildContext context, WorkingQuery query) {
  return Navigator.of(context, rootNavigator: true).push<void>(
    MaterialPageRoute(
      fullscreenDialog: true,
      builder: (_) => WorkingAskScreen(query: query),
    ),
  );
}

/// Ask about this figure (FR-TRD-11): the figure and its equation at the top,
/// a few suggested questions, and a conversation with the coach about it. The
/// coach answers from the figure's working, its settings' ranges and what the
/// calculation can't tell, and offers a change only as a Preview button.
class WorkingAskScreen extends ConsumerStatefulWidget {
  const WorkingAskScreen({super.key, required this.query});

  final WorkingQuery query;

  @override
  ConsumerState<WorkingAskScreen> createState() => _WorkingAskScreenState();
}

class _Turn {
  _Turn(this.question, this.run, this.followUpOf);
  final String question;
  final Stream<CoachRun> run;
  final String? followUpOf;
  String? answerId;
  bool finished = false;
}

class _WorkingAskScreenState extends ConsumerState<WorkingAskScreen> {
  final _turns = <_Turn>[];
  final _input = TextEditingController();

  @override
  void dispose() {
    _input.dispose();
    super.dispose();
  }

  bool get _answering => _turns.lastOrNull?.finished == false;

  void _ask(Explanation e, String question, {String? followUpOf}) {
    final streams = ref.read(coachStreamsProvider);
    late final _Turn turn;
    final run =
        follow(
          streams.askAboutWorking(
            figure: e.figure ?? widget.query.figure,
            date: e.date ?? widget.query.date,
            question: question,
            followUpOf: followUpOf,
          ),
        ).map((state) {
          if (state.output?.id case final id?) turn.answerId = id;
          if (!state.running && !turn.finished) {
            turn.finished = true;
            scheduleMicrotask(() {
              if (mounted) setState(() {});
            });
          }
          return state;
        }).asBroadcastStream();
    turn = _Turn(question, run, followUpOf);
    _turns.add(turn);
  }

  void _send(Explanation e, [String? text]) {
    final question = (text ?? _input.text).trim();
    if (question.isEmpty || _answering) return;
    _input.clear();
    setState(() => _ask(e, question, followUpOf: _turns.lastOrNull?.answerId));
  }

  void _retry(Explanation e, _Turn turn) {
    setState(() {
      _turns.remove(turn);
      _ask(e, turn.question, followUpOf: turn.followUpOf);
    });
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final explanation = ref.watch(explanationProvider(widget.query));
    final e = explanation.value;
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          backgroundColor: Colors.transparent,
          title: Text(l10n.workingAskTitle),
        ),
        body: SafeArea(
          top: false,
          child: e == null
              ? const Center(child: CircularProgressIndicator())
              : Column(
                  children: [
                    Expanded(
                      child: ListView(
                        padding: const EdgeInsets.symmetric(
                          horizontal: TokenLayout.screenPaddingX,
                          vertical: TokenSpace.s12,
                        ),
                        children: [
                          _FigureHeader(e),
                          const SizedBox(height: TokenLayout.cardGap),
                          if (_turns.isEmpty)
                            _Suggested(
                              questions: [
                                l10n.workingAskWhy,
                                l10n.workingAskSteadier,
                                l10n.workingAskCantTell,
                              ],
                              onAsk: (q) => _send(e, q),
                            ),
                          for (final turn in _turns) ...[
                            _Question(turn.question),
                            const SizedBox(height: TokenSpace.s12),
                            GlassCard(
                              child: LiveRun(
                                key: ObjectKey(turn),
                                run: turn.run,
                                onRetry: () => _retry(e, turn),
                                previewBuilder: (preview) => _PreviewButton(
                                  explanation: e,
                                  preview: preview,
                                ),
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
                        controller: _input,
                        minLines: 1,
                        maxLines: 4,
                        maxLength: 2000,
                        textInputAction: TextInputAction.send,
                        onSubmitted: (_) => _send(e),
                        decoration: InputDecoration(
                          hintText: _turns.isEmpty
                              ? l10n.workingAskHint
                              : l10n.coachFollowUpHint,
                          counterText: '',
                          suffixIcon: IconButton(
                            tooltip: l10n.coachAskSend,
                            icon: const Icon(LucideIcons.send),
                            onPressed: _answering ? null : () => _send(e),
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

/// The figure and its equation, so the conversation starts from what's on the
/// sheet.
class _FigureHeader extends StatelessWidget {
  const _FigureHeader(this.e);

  final Explanation e;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final b = e.bmr;
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            e.label ?? '',
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: TokenSpace.s4),
          Text.rich(
            TextSpan(
              text: StatsFormat.inUnit(e.value, e.unit),
              children: [
                if (e.unit != null)
                  TextSpan(
                    text: ' ${b != null ? l10n.workingPerDay : e.unit}',
                    style: TokenText.caption.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
              ],
            ),
            style: TokenText.title,
          ),
          // As on the sheet: how sure the figure is, then the sum behind it,
          // named as the days it's an average of.
          if (b != null) ...[
            const SizedBox(height: TokenSpace.s4),
            BmrConfidenceLine(b: b),
          ],
          const SizedBox(height: TokenSpace.s12),
          if (b != null && b.observed != null) ...[
            SectionLabel(BmrEquation.heading(l10n, b)),
            const SizedBox(height: TokenSpace.s8),
            BmrEquation(b: b),
          ] else
            Text(
              e.summary ?? '',
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
          const SizedBox(height: TokenSpace.s10),
          Text(
            l10n.workingAskBounds,
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
        ],
      ),
    );
  }
}

class _Suggested extends StatelessWidget {
  const _Suggested({required this.questions, required this.onAsk});

  final List<String> questions;
  final ValueChanged<String> onAsk;

  @override
  Widget build(BuildContext context) {
    return Wrap(
      spacing: TokenSpace.s8,
      runSpacing: TokenSpace.s8,
      children: [
        for (final q in questions)
          ActionChip(label: Text(q), onPressed: () => onAsk(q)),
      ],
    );
  }
}

/// A change the coach offers: opens the preview with it filled in, and never
/// applies it (FR-ENG-02).
class _PreviewButton extends StatelessWidget {
  const _PreviewButton({required this.explanation, required this.preview});

  final Explanation explanation;
  final PreviewMarker preview;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final value = settingValueText(l10n, preview.key, preview.value);
    return Align(
      alignment: Alignment.centerLeft,
      child: OutlinedButton.icon(
        icon: const Icon(LucideIcons.eye, size: 18),
        label: Text(l10n.workingAskPreview(preview.name, value)),
        onPressed: () => openWorkingPreview(
          context,
          figure: explanation.figure ?? '',
          date: explanation.date,
          change: (
            key: preview.key,
            name: preview.name,
            value: preview.value,
            current: preview.current,
            fromCoach: true,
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
