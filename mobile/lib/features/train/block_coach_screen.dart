import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_config.dart';
import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../../ui/task_progress.dart';
import 'library_providers.dart';

enum _Step { assumptions, question, review }

/// Building a block with the coach (FR-TRN-31 to FR-TRN-38).
///
/// It opens on "Here's what I'll go with", the choices the coach has already
/// made, each changeable with a tap. Then the few questions still open, one
/// at a time, each with an answer already picked, so Next accepts it. Build it
/// now is always there. The draft opens as a review: why this block, its
/// sessions with their estimated length, and weekly sets per muscle group
/// against the last 4 weeks. Use this block opens it in the builder, unsaved;
/// Keep refining asks for a change in your own words; Start over goes back to
/// the choices with your answers kept.
///
/// Opening it carries on with the interview still open, or starts one.
/// Pause, or leaving, keeps it.
class BlockCoachScreen extends ConsumerStatefulWidget {
  const BlockCoachScreen({super.key, this.fromBlockId});

  /// Build on this block, such as the one just finished. Starts a new
  /// interview even when one is open.
  final String? fromBlockId;

  @override
  ConsumerState<BlockCoachScreen> createState() => _BlockCoachScreenState();
}

class _BlockCoachScreenState extends ConsumerState<BlockCoachScreen> {
  BlockInterviewView? _view;

  /// Opening failed; nothing to show but this.
  Object? _error;

  /// The last draft or refinement failed, with the coach's reason.
  ApiProblem? _draftError;

  _Step _step = _Step.assumptions;
  int _question = 0;
  _ItemAnswer? _answer;

  /// A long task under way, such as drafting, in words; null when none is.
  String? _long;
  final _clock = Stopwatch();
  Timer? _tick;

  /// A quick call under way, such as saving an answer.
  bool _busy = false;

  TrainingClient get _api => ref.read(apiProvider).training;

  List<BlockInterviewItem> get _questions =>
      _view?.questions ?? const <BlockInterviewItem>[];

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) => _open());
  }

  @override
  void dispose() {
    _tick?.cancel();
    _answer?.dispose();
    super.dispose();
  }

  Future<void> _open() async {
    final l10n = AppLocalizations.of(context);
    final view = await _run(l10n.blockCoachStarting, () async {
      if (widget.fromBlockId == null) {
        final current = await _api.getBlockInterviewsCurrent();
        if (current.interview case final open?) {
          return BlockInterviewView.fromJson(open.toJson());
        }
      }
      return _api.postBlockInterviews(
        options: aiCall,
        body: StartBlockInterviewRequest(fromBlockId: widget.fromBlockId),
      );
    });
    if (view == null || !mounted) return;
    // Carry on where it was left: the review, the next question, or the start.
    if (view.draft != null) {
      setState(() => _step = _Step.review);
    } else if (_questions.any((q) => q.answered == true)) {
      final next = _questions.indexWhere((q) => q.id == view.nextQuestionId);
      _goTo(next < 0 ? _questions.length - 1 : next);
    }
  }

  /// Runs one call and shows the interview it returns. [long] says in words
  /// what a slow call is doing, and shows a progress bar meanwhile. A failure
  /// keeps the screen as it was, so the same thing can be tried again.
  Future<BlockInterviewView?> _run(
    String? long,
    Future<BlockInterviewView> Function() call, {
    bool draft = false,
  }) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    setState(() {
      _busy = true;
      _long = long;
      if (draft) _draftError = null;
    });
    if (long != null) {
      _clock
        ..reset()
        ..start();
      _tick = Timer.periodic(const Duration(seconds: 1), (_) {
        if (mounted) setState(() {});
      });
    }
    try {
      final view = await call();
      if (!mounted) return null;
      setState(() {
        _view = view;
        if (draft) _step = _Step.review;
      });
      return view;
    } on Object catch (error) {
      if (!mounted) return null;
      if (_view == null) {
        setState(() => _error = error);
      } else if (draft) {
        setState(() => _draftError = ApiProblem.from(error));
      } else {
        messenger.showSnackBar(
          SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
        );
      }
      return null;
    } finally {
      _tick?.cancel();
      _clock.stop();
      if (mounted) {
        setState(() {
          _busy = false;
          _long = null;
        });
      }
    }
  }

  /// Shows question [index], with its answer as it stands.
  void _goTo(int index) {
    _answer?.dispose();
    setState(() {
      _step = _Step.question;
      _question = index;
      _answer = _ItemAnswer(_questions[index]);
    });
  }

  /// After the choices: the first question, or straight to the draft.
  void _afterAssumptions() {
    if (_questions.isEmpty) {
      _build();
    } else {
      _goTo(0);
    }
  }

  Future<void> _next() async {
    final request = _answer?.toRequest();
    if (request == null) return;
    final view = await _run(
      null,
      () => _api.postBlockInterviewsByIdAnswer(id: _view!.id!, body: request),
    );
    if (view == null || !mounted) return;
    _skip();
  }

  /// On to the next question, leaving this one's answer as it is.
  void _skip() {
    if (_question + 1 < _questions.length) {
      _goTo(_question + 1);
    } else {
      _build();
    }
  }

  void _back() {
    if (_question > 0) {
      _goTo(_question - 1);
    } else {
      setState(() => _step = _Step.assumptions);
    }
  }

  /// Drafts the block now, with the defaults for anything not answered.
  Future<void> _build() async {
    final l10n = AppLocalizations.of(context);
    await _run(
      l10n.blockCoachDrafting,
      () => _api.postBlockInterviewsByIdDraft(id: _view!.id!, options: aiCall),
      draft: true,
    );
  }

  Future<void> _change(BlockInterviewItem item) async {
    final request = await showAppSheet<BlockInterviewAnswerRequest>(
      context: context,
      isScrollControlled: true,
      backgroundColor: TokenColors.bgBase,
      builder: (_) => _ChangeSheet(item: item),
    );
    if (request == null || !mounted) return;
    await _run(
      null,
      () => _api.postBlockInterviewsByIdAnswer(id: _view!.id!, body: request),
    );
  }

  Future<void> _refine() async {
    final l10n = AppLocalizations.of(context);
    final text = await showAppSheet<String>(
      context: context,
      isScrollControlled: true,
      backgroundColor: TokenColors.bgBase,
      builder: (_) => const _RefineSheet(),
    );
    if (text == null || !mounted) return;
    await _run(
      l10n.blockCoachRefining,
      () => _api.postBlockInterviewsByIdRefine(
        id: _view!.id!,
        options: aiCall,
        body: RefineBlockRequest(text: text),
      ),
      draft: true,
    );
  }

  Future<void> _undo() async {
    await _run(
      null,
      () => _api.postBlockInterviewsByIdUndo(id: _view!.id!),
      draft: true,
    );
  }

  /// Opens the draft in the builder, filled in and unsaved (FR-TRN-35).
  Future<void> _use() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final router = GoRouter.of(context);
    setState(() => _busy = true);
    try {
      final draft = await _api.postBlockInterviewsByIdUse(id: _view!.id!);
      // Starter exercises joined the library.
      ref.invalidate(exercisesProvider);
      unawaited(router.pushReplacement(AppRoutes.trainBlockNew, extra: draft));
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _discard() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final router = GoRouter.of(context);
    try {
      await _api.deleteBlockInterviewsById(id: _view!.id!);
      router.pop();
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final view = _view;
    final draft = view?.draft;
    final reviewing = _long == null && _step == _Step.review && draft != null;
    final bar = _long != null || view == null ? null : _actions(l10n);
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.x),
            tooltip: l10n.blockCoachPause,
            onPressed: context.pop,
          ),
          title: Text(l10n.blockCoachTitle),
          actions: [
            if (reviewing && view?.canUndo == true)
              TextButton.icon(
                icon: const Icon(LucideIcons.undo2, size: 16),
                label: Text(l10n.blockCoachUndo),
                onPressed: _busy ? null : _undo,
              ),
            if (view != null && _long == null)
              PopupMenuButton<VoidCallback>(
                icon: const Icon(LucideIcons.ellipsisVertical),
                tooltip: l10n.coachSectionMoreActions,
                onSelected: (action) => action(),
                itemBuilder: (_) => [
                  PopupMenuItem(
                    value: _discard,
                    child: Text(l10n.blockCoachDiscard),
                  ),
                ],
              ),
          ],
        ),
        body: Column(
          children: [
            Expanded(
              child: ListView(
                padding: bar == null
                    ? const EdgeInsets.fromLTRB(
                        TokenLayout.screenPaddingX,
                        TokenSpace.s8,
                        TokenLayout.screenPaddingX,
                        TokenSpace.s24,
                      ).clearSystemBar(context)
                    : const EdgeInsets.fromLTRB(
                        TokenLayout.screenPaddingX,
                        TokenSpace.s8,
                        TokenLayout.screenPaddingX,
                        TokenSpace.s16,
                      ),
                children: _content(l10n),
              ),
            ),
            ?bar,
          ],
        ),
      ),
    );
  }

  List<Widget> _content(AppLocalizations l10n) {
    final view = _view;
    if (_long case final label?) {
      return [
        GlassCard(
          hero: true,
          child: TaskProgress(
            status: TaskStatus(
              label: label,
              detail: l10n.blockCoachTakesAFewSeconds,
              elapsed: _clock.elapsed,
            ),
          ),
        ),
      ];
    }
    if (view == null) {
      return [
        if (_error != null) ...[
          ErrorMessage(ApiProblem.from(_error!).message(l10n)),
          TextButton(
            onPressed: () {
              setState(() => _error = null);
              _open();
            },
            child: Text(l10n.tryAgain),
          ),
        ] else
          const Padding(
            padding: EdgeInsets.all(TokenSpace.s24),
            child: Center(child: CircularProgressIndicator()),
          ),
      ];
    }
    if (_draftError case final problem?) {
      return [
        GlassCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              SectionLabel(l10n.blockCoachFailed),
              const SizedBox(height: TokenSpace.s8),
              ErrorMessage(problem.message(l10n)),
            ],
          ),
        ),
      ];
    }
    return switch (_step) {
      _Step.assumptions => _assumptions(l10n, view),
      _Step.question => _questionPage(l10n),
      _Step.review => _review(l10n, view),
    };
  }

  List<Widget> _assumptions(AppLocalizations l10n, BlockInterviewView view) {
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    return [
      if (view.fromBlockName case final name?) ...[
        Text(l10n.blockCoachBuildsOn(name), style: muted),
        const SizedBox(height: TokenSpace.s12),
      ],
      GlassCard(
        hero: true,
        padding: const EdgeInsets.symmetric(vertical: TokenSpace.s12),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Padding(
              padding: const EdgeInsets.symmetric(
                horizontal: TokenSpace.s18,
                vertical: TokenSpace.s4,
              ),
              child: SectionLabel(l10n.blockCoachGoWith),
            ),
            for (final item in view.assumptions ?? const <BlockInterviewItem>[])
              _AssumptionRow(
                item: item,
                onTap: _busy ? null : () => _change(item),
              ),
          ],
        ),
      ),
      const SizedBox(height: TokenSpace.s8),
      Text(l10n.blockCoachGoWithHint, style: muted),
    ];
  }

  List<Widget> _questionPage(AppLocalizations l10n) {
    final item = _questions[_question];
    final answer = _answer!;
    return [
      _Segments(count: _questions.length, at: _question),
      const SizedBox(height: TokenSpace.s8),
      Row(
        children: [
          Expanded(
            child: SectionLabel(
              l10n.blockCoachQuestionN(_question + 1, _questions.length),
            ),
          ),
          if (item.optional == true)
            Text(
              l10n.interviewOptional,
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
        ],
      ),
      const SizedBox(height: TokenSpace.s12),
      Text(item.prompt ?? '', style: TokenText.title),
      if ((item.why ?? '').isNotEmpty) ...[
        const SizedBox(height: TokenSpace.s8),
        Text(
          item.why!,
          style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
        ),
      ],
      const SizedBox(height: TokenSpace.s16),
      _ItemInput(answer: answer, enabled: !_busy),
    ];
  }

  List<Widget> _review(AppLocalizations l10n, BlockInterviewView view) {
    final draft = view.draft!;
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    final sessions = draft.sessions ?? const <BlockInterviewSession>[];
    final changed = draft.changed ?? const <String>[];
    final why = draft.why ?? const <String>[];
    final groups = draft.groups ?? const <BlockInterviewGroupSets>[];
    return [
      if (changed.isNotEmpty) ...[
        _changedCard(l10n, draft, changed, muted),
        const SizedBox(height: TokenLayout.cardGap),
      ],
      if ((draft.question ?? '').isNotEmpty) ...[
        _ReviewCard(
          label: l10n.blockCoachCoachAsks,
          lines: [Text(draft.question!, style: TokenText.bodyS)],
        ),
        const SizedBox(height: TokenLayout.cardGap),
      ],
      Text(draft.name ?? '', style: TokenText.displayM),
      const SizedBox(height: TokenSpace.s4),
      Text(
        l10n.blockCoachShape(draft.weeks ?? 4, sessions.length),
        style: muted,
      ),
      const SizedBox(height: TokenSpace.s16),
      if (why.isNotEmpty) ...[
        _ReviewCard(
          hero: true,
          label: l10n.blockCoachWhy,
          lines: [
            for (final line in why)
              Padding(
                padding: const EdgeInsets.only(bottom: TokenSpace.s4),
                child: Text(line, style: TokenText.bodyS),
              ),
          ],
        ),
        const SizedBox(height: TokenLayout.cardGap),
      ],
      for (final session in sessions) ...[
        _SessionCard(session: session),
        const SizedBox(height: TokenLayout.cardGap),
      ],
      if (groups.isNotEmpty) ...[
        const SizedBox(height: TokenSpace.s8),
        SectionLabel(l10n.blockCoachWeeklySets),
        const SizedBox(height: TokenSpace.s4),
        Text(l10n.blockCoachWeeklySetsHint, style: muted),
        const SizedBox(height: TokenSpace.s8),
        GlassCard(
          child: Column(
            children: [for (final g in groups) _GroupRow(group: g)],
          ),
        ),
      ],
    ];
  }

  /// What a refinement changed, under what you asked for.
  Widget _changedCard(
    AppLocalizations l10n,
    BlockInterviewViewDraft draft,
    List<String> changed,
    TextStyle muted,
  ) => GlassCard(
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        SectionLabel(l10n.blockCoachWhatChanged),
        if ((draft.request ?? '').isNotEmpty) ...[
          const SizedBox(height: TokenSpace.s4),
          Text('“${draft.request}”', style: muted),
        ],
        const SizedBox(height: TokenSpace.s8),
        for (final line in changed) Text(line, style: TokenText.bodyS),
      ],
    ),
  );

  /// The actions pinned at the bottom for the step on screen.
  Widget? _actions(AppLocalizations l10n) {
    final view = _view!;
    if (_draftError != null) return _errorActions(l10n, view);
    return switch (_step) {
      _Step.assumptions => _assumptionActions(l10n),
      _Step.question => _questionActions(l10n),
      _Step.review when view.draft == null => null,
      _Step.review => _reviewActions(l10n),
    };
  }

  Widget _errorActions(AppLocalizations l10n, BlockInterviewView view) =>
      BottomActionBar(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            GradientButton(
              label: view.draft == null
                  ? l10n.tryAgain
                  : l10n.blockCoachBackToBlock,
              busy: _busy,
              onPressed: view.draft == null ? _build : _closeError,
            ),
            TextButton(
              onPressed: _busy
                  ? null
                  : () => setState(() {
                      _draftError = null;
                      _step = _Step.assumptions;
                    }),
              child: Text(l10n.blockCoachStartOver),
            ),
          ],
        ),
      );

  Widget _assumptionActions(AppLocalizations l10n) => BottomActionBar(
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        GradientButton(
          label: _questions.isEmpty
              ? l10n.blockCoachBuildNow
              : l10n.blockCoachLooksRight,
          busy: _busy,
          onPressed: _afterAssumptions,
        ),
        if (_questions.isNotEmpty)
          TextButton(
            onPressed: _busy ? null : _build,
            child: Text(l10n.blockCoachBuildNow),
          ),
      ],
    ),
  );

  Widget _questionActions(AppLocalizations l10n) => BottomActionBar(
    child: ListenableBuilder(
      listenable: _answer!,
      builder: (context, _) => Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          GradientButton(
            label: l10n.interviewNext,
            busy: _busy,
            onPressed: _answer!.toRequest() == null ? null : _next,
          ),
          Wrap(
            alignment: WrapAlignment.center,
            spacing: TokenSpace.s4,
            children: [
              TextButton(
                onPressed: _busy ? null : _back,
                child: Text(l10n.interviewBack),
              ),
              if (_questions[_question].optional == true)
                TextButton(
                  onPressed: _busy ? null : _skip,
                  child: Text(l10n.blockCoachSkip),
                ),
              TextButton(
                onPressed: _busy ? null : _build,
                child: Text(l10n.blockCoachBuildNow),
              ),
              TextButton(
                onPressed: context.pop,
                child: Text(l10n.blockCoachPause),
              ),
            ],
          ),
        ],
      ),
    ),
  );

  Widget _reviewActions(AppLocalizations l10n) => BottomActionBar(
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        GradientButton(label: l10n.blockCoachUse, busy: _busy, onPressed: _use),
        Row(
          children: [
            Expanded(
              child: TextButton.icon(
                icon: const Icon(LucideIcons.messageSquare, size: 16),
                label: Text(l10n.blockCoachKeepRefining),
                onPressed: _busy ? null : _refine,
              ),
            ),
            Expanded(
              child: TextButton.icon(
                icon: const Icon(LucideIcons.rotateCcw, size: 16),
                label: Text(l10n.blockCoachStartOver),
                onPressed: _busy
                    ? null
                    : () => setState(() => _step = _Step.assumptions),
              ),
            ),
          ],
        ),
      ],
    ),
  );

  /// After a failed refinement: back to the version that's still there.
  void _closeError() => setState(() {
    _draftError = null;
    _step = _Step.review;
  });
}

/// A card on the review: its label over its lines.
class _ReviewCard extends StatelessWidget {
  const _ReviewCard({
    required this.label,
    required this.lines,
    this.hero = false,
  });

  final String label;
  final List<Widget> lines;
  final bool hero;

  @override
  Widget build(BuildContext context) => GlassCard(
    hero: hero,
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        SectionLabel(label),
        const SizedBox(height: TokenSpace.s8),
        ...lines,
      ],
    ),
  );
}

/// One of the coach's choices: what it's about, the answer, and where it
/// came from. Tapping it changes it.
class _AssumptionRow extends StatelessWidget {
  const _AssumptionRow({required this.item, required this.onTap});

  final BlockInterviewItem item;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    final source = item.source ?? '';
    return Semantics(
      button: true,
      hint: l10n.blockCoachTapToChange,
      child: InkWell(
        onTap: onTap,
        child: ConstrainedBox(
          constraints: const BoxConstraints(
            minHeight: TokenLayout.minTouchTarget,
          ),
          child: Padding(
            padding: const EdgeInsets.symmetric(
              horizontal: TokenSpace.s18,
              vertical: TokenSpace.s10,
            ),
            child: Row(
              children: [
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(item.label ?? '', style: muted),
                      const SizedBox(height: 2),
                      Text(
                        item.answerText ?? '',
                        style: TokenText.bodyS.copyWith(
                          fontWeight: FontWeight.w600,
                        ),
                      ),
                      if (source.isNotEmpty || item.answered == true)
                        Text(
                          item.answered == true
                              ? l10n.blockCoachYourAnswer
                              : source,
                          style: muted.copyWith(
                            color: item.answered == true
                                ? TokenColors.accentLight
                                : TokenColors.textMuted,
                          ),
                        ),
                    ],
                  ),
                ),
                const Icon(
                  LucideIcons.pencil,
                  size: 16,
                  color: TokenColors.textMuted,
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// Where the questions are up to: one segment per question.
class _Segments extends StatelessWidget {
  const _Segments({required this.count, required this.at});

  final int count;
  final int at;

  @override
  Widget build(BuildContext context) {
    return ExcludeSemantics(
      child: Row(
        children: [
          for (var i = 0; i < count; i++) ...[
            if (i > 0) const SizedBox(width: TokenSpace.s4),
            Expanded(
              child: Container(
                height: 4,
                decoration: BoxDecoration(
                  color: i <= at
                      ? TokenColors.accentBlue
                      : TokenColors.surfaceTrack,
                  borderRadius: BorderRadius.circular(TokenRadius.pill),
                ),
              ),
            ),
          ],
        ],
      ),
    );
  }
}

/// A drafted session: its name, estimated length and exercises.
class _SessionCard extends StatelessWidget {
  const _SessionCard({required this.session});

  final BlockInterviewSession session;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(child: Text(session.name ?? '', style: TokenText.title)),
              Text(l10n.blockCoachMinutes(session.minutes ?? 0), style: muted),
            ],
          ),
          const SizedBox(height: TokenSpace.s8),
          for (final e in session.exercises ?? const <BlockInterviewExercise>[])
            Padding(
              padding: const EdgeInsets.symmetric(vertical: TokenSpace.s4),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text.rich(
                          TextSpan(
                            text: e.name ?? '',
                            children: [
                              if (e.isNew == true)
                                TextSpan(
                                  text: '  ${l10n.blockCoachNew}',
                                  style: muted.copyWith(
                                    color: TokenColors.accentLight,
                                  ),
                                ),
                            ],
                          ),
                          style: TokenText.bodyS,
                        ),
                        if ((e.note ?? '').isNotEmpty)
                          Text(e.note!, style: muted),
                      ],
                    ),
                  ),
                  const SizedBox(width: TokenSpace.s8),
                  Text(
                    _prescription(l10n, e),
                    style: muted,
                    textAlign: TextAlign.end,
                  ),
                ],
              ),
            ),
        ],
      ),
    );
  }
}

/// "3 × 8–12 · rest 2 min" for one drafted exercise.
String _prescription(AppLocalizations l10n, BlockInterviewExercise e) {
  final low = e.repMin ?? 0;
  final high = e.repMax ?? low;
  final reps = low == high ? '$low' : '$low–$high';
  final rest = e.restSeconds ?? 0;
  final restText = rest > 0 && rest % 60 == 0
      ? l10n.blockCoachRestMinutes(rest ~/ 60)
      : l10n.blockCoachRestSeconds(rest);
  return '${e.sets ?? 0} × $reps · $restText';
}

/// Weekly sets for a muscle group, against the last 4 weeks.
class _GroupRow extends StatelessWidget {
  const _GroupRow({required this.group});

  final BlockInterviewGroupSets group;

  static final _format = NumberFormat('0.#');

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    final sets = group.sets ?? 0;
    final last = group.lastWeeks;
    final diff = last == null ? null : sets - last;
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: TokenSpace.s4),
      child: Row(
        children: [
          Expanded(child: Text(group.name ?? '', style: TokenText.bodyS)),
          Text(
            _format.format(sets),
            style: TokenText.bodyS.copyWith(fontWeight: FontWeight.w600),
          ),
          SizedBox(
            width: 96,
            child: Text(
              last == null
                  ? l10n.blockCoachNoHistory
                  : l10n.blockCoachWas(_format.format(last)),
              style: muted.copyWith(
                color: diff == null || diff.abs() < 1
                    ? TokenColors.textMuted
                    : diff > 0
                    ? TokenColors.statusGood
                    : TokenColors.statusWarning,
              ),
              textAlign: TextAlign.end,
            ),
          ),
        ],
      ),
    );
  }
}

/// What has been entered for one of the coach's choices or questions,
/// starting from the answer it has now.
class _ItemAnswer extends ChangeNotifier {
  _ItemAnswer(this.item) {
    final answer = item.answer;
    choices.addAll(answer?.choices ?? const <String>[]);
    yes = answer?.yes;
    if (answer?.number case final n?) {
      number.text = NumberFormat('0.##').format(n);
    }
    text.text = answer?.text ?? '';
    text.addListener(notifyListeners);
    number.addListener(notifyListeners);
  }

  final BlockInterviewItem item;
  final text = TextEditingController();
  final number = TextEditingController();
  final choices = <String>{};
  bool? yes;

  String get type => item.type ?? 'short_text';

  void toggle(String value) {
    if (type == 'single_choice') {
      choices
        ..clear()
        ..add(value);
    } else if (!choices.remove(value)) {
      choices.add(value);
    }
    notifyListeners();
  }

  void setYes(bool value) {
    yes = value;
    notifyListeners();
  }

  /// The answer to send, or null while there isn't a valid one.
  BlockInterviewAnswerRequest? toRequest() {
    final id = item.id!;
    final words = text.text.trim().isEmpty ? null : text.text.trim();
    switch (type) {
      case 'single_choice':
        if (choices.isEmpty && words == null) return null;
        return BlockInterviewAnswerRequest(
          itemId: id,
          choices: choices.toList(),
          text: words,
        );
      case 'multiple_choice':
        return BlockInterviewAnswerRequest(
          itemId: id,
          choices: choices.toList(),
          text: words,
        );
      case 'number':
        final value = num.tryParse(number.text.replaceAll(',', '').trim());
        if (value == null) return null;
        if (item.min case final min? when value < min) return null;
        if (item.max case final max? when value > max) return null;
        return BlockInterviewAnswerRequest(itemId: id, number: value);
      case 'yes_no':
        if (yes == null) return null;
        return BlockInterviewAnswerRequest(itemId: id, yes: yes);
      default:
        return BlockInterviewAnswerRequest(itemId: id, text: words ?? '');
    }
  }

  @override
  void dispose() {
    text.dispose();
    number.dispose();
    super.dispose();
  }
}

/// The input that suits a choice or question (FR-INT-02): chips, a number
/// with its unit, yes or no, or words.
class _ItemInput extends StatelessWidget {
  const _ItemInput({required this.answer, required this.enabled});

  final _ItemAnswer answer;
  final bool enabled;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return ListenableBuilder(
      listenable: answer,
      builder: (context, _) => Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: switch (answer.type) {
          'single_choice' || 'multiple_choice' => [
            _choices(),
            const SizedBox(height: TokenSpace.s12),
            _words(l10n.blockCoachTellCoach),
          ],
          'yes_no' => [_yesNo(l10n)],
          'number' => [_number(l10n)],
          _ => [_words(l10n.interviewYourAnswer)],
        },
      ),
    );
  }

  /// The options as chips: one to pick, or several.
  Widget _choices() {
    void Function(bool)? onSelected(BlockInterviewOption option) =>
        enabled ? (_) => answer.toggle(option.value!) : null;
    return Wrap(
      spacing: TokenSpace.s8,
      runSpacing: TokenSpace.s8,
      children: [
        for (final option
            in answer.item.options ?? const <BlockInterviewOption>[])
          if (answer.type == 'single_choice')
            ChoiceChip(
              label: Text(option.label ?? ''),
              selected: answer.choices.contains(option.value),
              onSelected: onSelected(option),
            )
          else
            FilterChip(
              label: Text(option.label ?? ''),
              selected: answer.choices.contains(option.value),
              onSelected: onSelected(option),
            ),
      ],
    );
  }

  Widget _yesNo(AppLocalizations l10n) => Wrap(
    spacing: TokenSpace.s8,
    children: [
      ChoiceChip(
        label: Text(l10n.interviewYes),
        selected: answer.yes == true,
        onSelected: enabled ? (_) => answer.setYes(true) : null,
      ),
      ChoiceChip(
        label: Text(l10n.interviewNo),
        selected: answer.yes == false,
        onSelected: enabled ? (_) => answer.setYes(false) : null,
      ),
    ],
  );

  Widget _number(AppLocalizations l10n) {
    final item = answer.item;
    return TextField(
      controller: answer.number,
      enabled: enabled,
      keyboardType: const TextInputType.numberWithOptions(decimal: true),
      decoration: InputDecoration(
        labelText: l10n.interviewYourAnswer,
        suffixText: (item.unit ?? '').isEmpty ? null : item.unit,
        helperText: item.min != null && item.max != null
            ? l10n.blockCoachRange(
                NumberFormat('0.##').format(item.min),
                NumberFormat('0.##').format(item.max),
              )
            : null,
      ),
    );
  }

  Widget _words(String label) => TextField(
    controller: answer.text,
    enabled: enabled,
    maxLength: 1000,
    minLines: 1,
    maxLines: 4,
    textCapitalization: TextCapitalization.sentences,
    decoration: InputDecoration(labelText: label, counterText: ''),
  );
}

/// Changes one of the coach's choices.
class _ChangeSheet extends StatefulWidget {
  const _ChangeSheet({required this.item});

  final BlockInterviewItem item;

  @override
  State<_ChangeSheet> createState() => _ChangeSheetState();
}

class _ChangeSheetState extends State<_ChangeSheet> {
  late final _answer = _ItemAnswer(widget.item);

  @override
  void dispose() {
    _answer.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final item = widget.item;
    return SingleChildScrollView(
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s16,
        TokenLayout.screenPaddingX,
        TokenSpace.s16,
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        mainAxisSize: MainAxisSize.min,
        children: [
          SectionLabel(item.label ?? ''),
          const SizedBox(height: TokenSpace.s8),
          Text(item.prompt ?? '', style: TokenText.title),
          if ((item.why ?? '').isNotEmpty) ...[
            const SizedBox(height: TokenSpace.s4),
            Text(
              item.why!,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
          ],
          const SizedBox(height: TokenSpace.s16),
          _ItemInput(answer: _answer, enabled: true),
          const SizedBox(height: TokenSpace.s16),
          ListenableBuilder(
            listenable: _answer,
            builder: (context, _) => GradientButton(
              label: l10n.blockCoachDone,
              onPressed: _answer.toRequest() == null
                  ? null
                  : () => Navigator.of(context).pop(_answer.toRequest()),
            ),
          ),
        ],
      ),
    );
  }
}

/// Asks what to change, in the person's words or from a suggestion.
class _RefineSheet extends StatefulWidget {
  const _RefineSheet();

  @override
  State<_RefineSheet> createState() => _RefineSheetState();
}

class _RefineSheetState extends State<_RefineSheet> {
  final _text = TextEditingController();
  bool _swap = false;

  @override
  void initState() {
    super.initState();
    _text.addListener(() => setState(() {}));
  }

  @override
  void dispose() {
    _text.dispose();
    super.dispose();
  }

  void _pick(String words, {bool swap = false}) {
    _text.text = words;
    _text.selection = TextSelection.collapsed(offset: words.length);
    setState(() => _swap = swap);
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final chips = [
      (l10n.blockCoachChipFewerDays, false),
      (l10n.blockCoachChipShorter, false),
      (l10n.blockCoachChipMore, false),
      (l10n.blockCoachChipSwap, true),
      (l10n.blockCoachChipEasier, false),
    ];
    return SingleChildScrollView(
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s16,
        TokenLayout.screenPaddingX,
        TokenSpace.s16,
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        mainAxisSize: MainAxisSize.min,
        children: [
          Text(l10n.blockCoachRefineTitle, style: TokenText.title),
          const SizedBox(height: TokenSpace.s4),
          Text(
            l10n.blockCoachRefineHint,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: TokenSpace.s12),
          Wrap(
            spacing: TokenSpace.s8,
            runSpacing: TokenSpace.s8,
            children: [
              for (final (label, swap) in chips)
                ActionChip(
                  label: Text(label),
                  onPressed: () => _pick(label, swap: swap),
                ),
            ],
          ),
          if (_swap) ...[
            const SizedBox(height: TokenSpace.s8),
            Text(
              l10n.blockCoachSwapHint,
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ],
          const SizedBox(height: TokenSpace.s12),
          TextField(
            controller: _text,
            autofocus: true,
            maxLength: 1000,
            minLines: 1,
            maxLines: 4,
            textCapitalization: TextCapitalization.sentences,
            decoration: InputDecoration(
              labelText: l10n.blockCoachRefineField,
              counterText: '',
            ),
          ),
          const SizedBox(height: TokenSpace.s16),
          GradientButton(
            label: l10n.blockCoachRefineSend,
            onPressed: _text.text.trim().isEmpty
                ? null
                : () => Navigator.of(context).pop(_text.text.trim()),
          ),
        ],
      ),
    );
  }
}
