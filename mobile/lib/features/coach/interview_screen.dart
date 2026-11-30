import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_config.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import 'context_sections.dart';
import 'coverage.dart';
import 'interview_inputs.dart';
import 'interviews.dart';
import 'targets.dart';

/// The guided interview of one section, or of one item in it (FR-INT-02 to
/// FR-INT-09). One question at a time, with the input that suits it, and
/// coverage filling in as it goes (FR-INT-05). Skip, Not relevant, That's
/// enough, Back and Pause are always there (FR-INT-04). At the end the coach
/// drafts the section, and nothing is saved until the person approves it
/// (FR-INT-06).
///
/// Opening it starts the interview, or carries on with the open one.
class InterviewScreen extends ConsumerStatefulWidget {
  const InterviewScreen({super.key, required this.sectionId, this.itemKey});

  final String sectionId;

  /// Re-interview only this checklist item (FR-INT-09).
  final String? itemKey;

  @override
  ConsumerState<InterviewScreen> createState() => _InterviewScreenState();
}

class _InterviewScreenState extends ConsumerState<InterviewScreen> {
  InterviewView? _interview;
  Object? _error;
  bool _busy = false;
  AnswerDraft? _draft;

  // The review step's own state.
  final _body = TextEditingController();
  bool _activate = true;
  Set<int> _keep = {};

  InterviewClient get _api => ref.read(apiProvider).interview;

  @override
  void initState() {
    super.initState();
    _body.addListener(() {
      if (_interview?.status == InterviewViewStatus.review) setState(() {});
    });
    _run(
      () => _api.postContextSectionsBySectionIdInterview(
        options: aiCall,
        sectionId: widget.sectionId,
        body: StartInterviewRequest(itemKey: widget.itemKey),
      ),
    );
  }

  @override
  void dispose() {
    _draft?.dispose();
    _body.dispose();
    super.dispose();
  }

  /// Runs one call and shows what comes back. A failure keeps the screen as
  /// it was, so the same answer can be sent again.
  Future<void> _run(Future<InterviewView> Function() call) async {
    setState(() => _busy = true);
    try {
      final interview = await call();
      if (!mounted) return;
      _show(interview);
    } on Object catch (error) {
      if (!mounted) return;
      setState(() {
        _busy = false;
        if (_interview == null) {
          _error = error;
        }
      });
      if (_interview != null) {
        final l10n = AppLocalizations.of(context);
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
        );
      }
    }
  }

  void _show(InterviewView interview) {
    final question = interview.question;
    final questionChanged = question?.id != _draft?.question.id;
    if (questionChanged) {
      _draft?.dispose();
      _draft = question == null ? null : AnswerDraft(question);
    }
    final draft = interview.draft;
    if (interview.status == InterviewViewStatus.review &&
        _interview?.status != InterviewViewStatus.review &&
        draft != null) {
      _body.text = draft.bodyMd ?? '';
      _keep = {
        for (final t in draft.targets ?? const <DraftTarget>[]) t.position!,
      };
    }
    setState(() {
      _interview = interview;
      _busy = false;
      _error = null;
    });
    // The section's checklist on the other screens moves with the interview.
    ref.invalidate(contextCoverageProvider);
    ref.invalidate(openInterviewsProvider);
  }

  Future<void> _control(ControlRequestControl control) => _run(
    () => _api.postContextInterviewsByIdControl(
      options: aiCall,
      id: _interview!.id!,
      body: ControlRequest(control: control, questionId: _draft?.question.id),
    ),
  );

  Future<void> _answer() async {
    final answer = _draft?.toRequest();
    if (answer == null) return;
    await _run(
      () => _api.postContextInterviewsByIdAnswer(
        options: aiCall,
        id: _interview!.id!,
        body: answer,
      ),
    );
  }

  Future<void> _finish() => _run(
    () => _api.postContextInterviewsByIdFinish(
      options: aiCall,
      id: _interview!.id!,
    ),
  );

  Future<void> _pause() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final router = GoRouter.of(context);
    if (_interview?.status == InterviewViewStatus.active) {
      await _control(ControlRequestControl.pause);
    }
    messenger.showSnackBar(SnackBar(content: Text(l10n.interviewPaused)));
    router.pop();
  }

  Future<void> _discard() async {
    final router = GoRouter.of(context);
    await _api.deleteContextInterviewsById(id: _interview!.id!);
    ref.invalidate(openInterviewsProvider);
    router.pop();
  }

  Future<void> _approve() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final router = GoRouter.of(context);
    setState(() => _busy = true);
    try {
      final interview = await _api.postContextInterviewsByIdApprove(
        id: _interview!.id!,
        body: ApproveRequest(
          bodyMd: _body.text,
          activate: _activate,
          targets: _keep.toList()..sort(),
        ),
      );
      ref
        ..invalidate(contextSectionsProvider)
        ..invalidate(contextCoverageProvider)
        ..invalidate(openInterviewsProvider)
        ..invalidate(sectionTargetsProvider(widget.sectionId));
      messenger.showSnackBar(
        SnackBar(
          content: Text(l10n.interviewSaved(interview.sectionTitle ?? '')),
        ),
      );
      router.pop();
    } on Object catch (error) {
      if (!mounted) return;
      setState(() => _busy = false);
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final interview = _interview;
    final open =
        interview != null &&
        interview.status != InterviewViewStatus.finished &&
        interview.status != InterviewViewStatus.abandoned;

    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(
            interview == null
                ? ''
                : l10n.interviewTitle(interview.sectionTitle ?? ''),
          ),
          actions: [
            if (open) ...[
              IconButton(
                icon: const Icon(LucideIcons.pause),
                tooltip: l10n.interviewPause,
                onPressed: _busy ? null : _pause,
              ),
              PopupMenuButton<VoidCallback>(
                icon: const Icon(LucideIcons.ellipsisVertical),
                tooltip: l10n.coachSectionMoreActions,
                onSelected: (action) => action(),
                itemBuilder: (_) => [
                  if (interview.status != InterviewViewStatus.review)
                    PopupMenuItem(
                      value: _finish,
                      child: Text(l10n.interviewDraftNow),
                    ),
                  PopupMenuItem(
                    value: _discard,
                    child: Text(l10n.interviewDiscard),
                  ),
                ],
              ),
            ],
          ],
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ),
          children: [
            if (interview == null && _error != null) ...[
              ErrorMessage(ApiProblem.from(_error!).message(l10n)),
              TextButton(
                onPressed: () => context.pop(),
                child: Text(
                  MaterialLocalizations.of(context).backButtonTooltip,
                ),
              ),
            ] else if (interview == null)
              _Waiting(l10n.interviewStarting)
            else
              ..._content(l10n, interview),
          ],
        ),
      ),
    );
  }

  List<Widget> _content(AppLocalizations l10n, InterviewView interview) {
    final coverage = interview.coverage;
    final answered = (interview.turns ?? const <TurnView>[])
        .where((t) => t.kind == TurnViewKind.answered)
        .length;
    final header = [
      if (interview.focusItemKey != null)
        Padding(
          padding: const EdgeInsets.only(bottom: TokenSpace.s8),
          child: SectionLabel(
            l10n.interviewFocusTitle(
              _labelOf(coverage, interview.focusItemKey!) ?? '',
            ),
          ),
        ),
      if (coverage != null) CoverageMeter(coverage),
      const SizedBox(height: TokenSpace.s4),
      Text(
        l10n.interviewAnswered(answered),
        style: TokenText.caption.copyWith(color: TokenColors.textMuted),
      ),
      const SizedBox(height: TokenSpace.s16),
    ];

    if (interview.status == InterviewViewStatus.review) {
      return [...header, ..._review(l10n, interview)];
    }
    final message = interview.message ?? '';
    final question = interview.question;
    final draft = _draft;
    return [
      ...header,
      if (message.isNotEmpty) ...[
        _CoachSays(message),
        const SizedBox(height: TokenSpace.s12),
      ],
      if (interview.status == InterviewViewStatus.paused) ...[
        Text(l10n.interviewPaused, style: TokenText.bodyS),
        const SizedBox(height: TokenSpace.s16),
        GradientButton(
          label: l10n.interviewResume,
          busy: _busy,
          onPressed: () => _control(ControlRequestControl.resume),
        ),
      ] else if (question != null && draft != null) ...[
        GlassCard(
          hero: true,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              if (question.itemLabel != null)
                SectionLabel(
                  question.followUp ?? false
                      ? '${question.itemLabel} · ${l10n.interviewFollowUp}'
                      : question.itemLabel!,
                ),
              const SizedBox(height: TokenSpace.s8),
              Text(question.prompt ?? '', style: TokenText.title),
              if ((question.why ?? '').isNotEmpty) ...[
                const SizedBox(height: TokenSpace.s4),
                Text(
                  l10n.interviewWhy(question.why!),
                  style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
                ),
              ],
              const SizedBox(height: TokenSpace.s16),
              QuestionInput(
                key: ValueKey(question.id),
                draft: draft,
                enabled: !_busy,
              ),
            ],
          ),
        ),
        const SizedBox(height: TokenSpace.s16),
        ListenableBuilder(
          listenable: draft,
          builder: (_, _) => GradientButton(
            label: _busy ? l10n.interviewThinking : l10n.interviewNext,
            busy: _busy,
            onPressed: draft.toRequest() == null ? null : _answer,
          ),
        ),
        const SizedBox(height: TokenSpace.s8),
        _Controls(
          busy: _busy,
          canGoBack: interview.canGoBack ?? false,
          hasItem: question.itemKey != null,
          onControl: _control,
        ),
      ] else ...[
        GlassCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(l10n.interviewDoneTitle, style: TokenText.title),
              const SizedBox(height: TokenSpace.s4),
              Text(
                l10n.interviewDoneBody,
                style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
              ),
            ],
          ),
        ),
        const SizedBox(height: TokenSpace.s16),
        GradientButton(
          label: _busy ? l10n.interviewDrafting : l10n.interviewDraftIt,
          busy: _busy,
          onPressed: _finish,
        ),
        if (interview.canGoBack ?? false)
          TextButton(
            onPressed: _busy
                ? null
                : () => _control(ControlRequestControl.back),
            child: Text(l10n.interviewBack),
          ),
      ],
    ];
  }

  List<Widget> _review(AppLocalizations l10n, InterviewView interview) {
    final draft = interview.draft!;
    final targets = draft.targets ?? const <DraftTarget>[];
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    return [
      Text(l10n.interviewReviewTitle, style: TokenText.title),
      const SizedBox(height: TokenSpace.s4),
      Text(l10n.interviewReviewBody, style: muted),
      const SizedBox(height: TokenSpace.s16),
      GlassCard(
        child: TextField(
          controller: _body,
          minLines: 8,
          maxLines: null,
          textCapitalization: TextCapitalization.sentences,
          decoration: InputDecoration(labelText: l10n.coachEditorBodyLabel),
        ),
      ),
      const SizedBox(height: TokenSpace.s16),
      if ((draft.covered ?? '').isNotEmpty) ...[
        SectionLabel(l10n.interviewCovered),
        const SizedBox(height: TokenSpace.s4),
        Text(draft.covered!, style: TokenText.bodyS),
        const SizedBox(height: TokenSpace.s12),
      ],
      if ((draft.missing ?? '').isNotEmpty) ...[
        SectionLabel(l10n.interviewMissing),
        const SizedBox(height: TokenSpace.s4),
        Text(draft.missing!, style: TokenText.bodyS),
        const SizedBox(height: TokenSpace.s12),
      ],
      if (targets.isNotEmpty) ...[
        SectionLabel(l10n.interviewTargets),
        const SizedBox(height: TokenSpace.s4),
        Text(l10n.interviewTargetsBody, style: muted),
        for (final target in targets)
          CheckboxListTile(
            contentPadding: EdgeInsets.zero,
            value: _keep.contains(target.position),
            onChanged: _busy
                ? null
                : (on) => setState(() {
                    if (on ?? false) {
                      _keep.add(target.position!);
                    } else {
                      _keep.remove(target.position);
                    }
                  }),
            title: Text(target.summary ?? '', style: TokenText.bodyS),
            subtitle: (target.rationale ?? '').isEmpty
                ? null
                : Text(target.rationale!, style: muted),
          ),
        const SizedBox(height: TokenSpace.s12),
      ],
      SwitchListTile(
        contentPadding: EdgeInsets.zero,
        value: _activate,
        onChanged: _busy ? null : (on) => setState(() => _activate = on),
        title: Text(l10n.interviewActivate, style: TokenText.bodyS),
      ),
      const SizedBox(height: TokenSpace.s16),
      GradientButton(
        label: l10n.interviewSave,
        busy: _busy,
        onPressed: _body.text.trim().isEmpty && _activate ? null : _approve,
      ),
      TextButton(
        onPressed: _busy ? null : () => _control(ControlRequestControl.back),
        child: Text(l10n.interviewBack),
      ),
    ];
  }

  static String? _labelOf(SectionCoverage? coverage, String key) =>
      coverage?.items?.where((item) => item.key == key).firstOrNull?.label;
}

/// Back, Skip, Not relevant and That's enough, under every question
/// (FR-INT-04). Pause is in the app bar.
class _Controls extends StatelessWidget {
  const _Controls({
    required this.busy,
    required this.canGoBack,
    required this.hasItem,
    required this.onControl,
  });

  final bool busy;
  final bool canGoBack;
  final bool hasItem;
  final ValueChanged<ControlRequestControl> onControl;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    VoidCallback? send(ControlRequestControl control) =>
        busy ? null : () => onControl(control);
    return Wrap(
      alignment: WrapAlignment.center,
      spacing: TokenSpace.s4,
      children: [
        if (canGoBack)
          TextButton.icon(
            icon: const Icon(LucideIcons.undo2),
            label: Text(l10n.interviewBack),
            onPressed: send(ControlRequestControl.back),
          ),
        TextButton(
          onPressed: send(ControlRequestControl.skip),
          child: Text(l10n.interviewSkip),
        ),
        TextButton(
          onPressed: send(ControlRequestControl.notRelevant),
          child: Text(l10n.interviewNotRelevant),
        ),
        // That's enough ends the question's checklist item, so it needs one.
        if (hasItem)
          TextButton(
            onPressed: send(ControlRequestControl.enough),
            child: Text(l10n.interviewEnough),
          ),
      ],
    );
  }
}

/// The coach's short words before the question: an acknowledgement, or why
/// it won't go there during intake.
class _CoachSays extends StatelessWidget {
  const _CoachSays(this.text);

  final String text;

  @override
  Widget build(BuildContext context) {
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const Icon(
          LucideIcons.sparkles,
          size: 18,
          color: TokenColors.accentLight,
        ),
        const SizedBox(width: TokenSpace.s8),
        Expanded(child: Text(text, style: TokenText.bodyS)),
      ],
    );
  }
}

class _Waiting extends StatelessWidget {
  const _Waiting(this.text);

  final String text;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(top: TokenSpace.s28),
      child: Column(
        children: [
          const CircularProgressIndicator(),
          const SizedBox(height: TokenSpace.s16),
          Text(
            text,
            textAlign: TextAlign.center,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
        ],
      ),
    );
  }
}
