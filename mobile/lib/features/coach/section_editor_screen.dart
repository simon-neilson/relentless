import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';
import 'context_sections.dart';
import 'markdown_editing.dart';
import 'section_drafts.dart';
import 'targets.dart';

/// Writing a context section (FR-CTX-03, FR-CTX-10 editing): its title and its
/// text as Markdown, with a bar for headings, lists, tables and dates. The
/// keyboard's own microphone does the dictation.
///
/// What's typed is kept on the phone as a draft as it's typed, so it survives
/// leaving the screen. Save sends it to the server as a new version of the
/// section (FR-CTX-04) and clears the draft.
class SectionEditorScreen extends ConsumerStatefulWidget {
  const SectionEditorScreen({super.key, required this.sectionId});

  final String sectionId;

  @override
  ConsumerState<SectionEditorScreen> createState() =>
      _SectionEditorScreenState();
}

class _SectionEditorScreenState extends ConsumerState<SectionEditorScreen> {
  static const _maxTitle = 80;
  static const _maxBody = 20000;
  static const _draftDelay = Duration(milliseconds: 400);
  static final _insertedDate = DateFormat('d MMM yyyy');

  final _title = TextEditingController();
  final _body = TextEditingController();
  late final SectionDraftStore _drafts = ref.read(sectionDraftStoreProvider);

  /// Outlives this screen, unlike `ref`: a draft kept while the screen closes
  /// can still tell the reading view underneath.
  late final ProviderContainer _providers = ProviderScope.containerOf(
    context,
    listen: false,
  );
  Timer? _draftTimer;

  /// The section as the server has it. Null until it has loaded.
  Section? _section;

  /// The fields were filled from a draft, not from the saved section.
  bool _fromDraft = false;

  /// The section has changed on the server since the draft was started.
  bool _draftOutOfDate = false;

  bool _busy = false;
  bool _saved = false;
  ApiProblem? _problem;

  @override
  void initState() {
    super.initState();
    _providers;
    // Fills the fields once, when the section first arrives. Later reloads
    // must not overwrite what's being typed.
    ref.listenManual(contextSectionsProvider, (_, sections) {
      if (sections case AsyncData(:final value) when _section == null) {
        _start(value);
      }
    }, fireImmediately: true);
  }

  Future<void> _start(List<Section> sections) async {
    final section = sections
        .where((section) => section.id == widget.sectionId)
        .firstOrNull;
    if (section == null) return;
    final draft = await _drafts.read(widget.sectionId);
    if (!mounted || _section != null) return;
    setState(() {
      _section = section;
      _title.text = draft?.title ?? section.title ?? '';
      _body.text = draft?.body ?? section.bodyMd ?? '';
      _fromDraft = draft != null;
      _draftOutOfDate = draft != null && draft.baseVersion != section.version;
    });
    _title.addListener(_changed);
    _body.addListener(_changed);
  }

  @override
  void dispose() {
    // Leaving mid-pause: keep what was typed.
    if (_draftTimer?.isActive ?? false) {
      _draftTimer!.cancel();
      if (!_saved) _keepDraft().ignore();
    }
    _title.dispose();
    _body.dispose();
    super.dispose();
  }

  /// What's in the fields differs from the saved section.
  bool get _dirty =>
      _title.text.trim() != (_section?.title ?? '') ||
      _body.text != (_section?.bodyMd ?? '');

  void _changed() {
    setState(() => _problem = null);
    _draftTimer?.cancel();
    _draftTimer = Timer(_draftDelay, () => _keepDraft().ignore());
  }

  /// Keeps the fields as a draft, or clears the draft once they match the
  /// saved section again, then tells whoever shows the draft. Safe to call as
  /// the screen closes: everything it needs is read before the first wait.
  Future<void> _keepDraft() async {
    final sectionId = widget.sectionId;
    final draft = _dirty
        ? SectionDraft(
            title: _title.text,
            body: _body.text,
            baseVersion: _section?.version ?? 1,
          )
        : null;
    if (draft == null) {
      await _drafts.clear(sectionId);
    } else {
      await _drafts.write(sectionId, draft);
    }
    _providers.invalidate(sectionDraftProvider(sectionId));
  }

  Future<void> _discardDraft() async {
    final section = _section!;
    _title.text = section.title ?? '';
    _body.text = section.bodyMd ?? '';
    _draftTimer?.cancel();
    await _keepDraft();
    if (!mounted) return;
    setState(() {
      _fromDraft = false;
      _draftOutOfDate = false;
    });
  }

  Future<void> _save() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final router = GoRouter.of(context);
    setState(() {
      _busy = true;
      _problem = null;
    });
    _draftTimer?.cancel();
    try {
      final saved = await ref
          .read(apiProvider)
          .context
          .patchContextSectionsById(
            id: widget.sectionId,
            body: UpdateSectionRequest(
              // Saving an out-of-date draft replaces the newer text, as the
              // notice on the screen says.
              expectedVersion: _section!.version ?? 1,
              title: _title.text.trim(),
              bodyMd: _body.text,
            ),
          );
      _saved = true;
      await _drafts.clear(widget.sectionId);
      ref.invalidate(sectionDraftProvider(widget.sectionId));
      ref.invalidate(contextSectionsProvider);
      messenger.showSnackBar(
        SnackBar(content: Text(l10n.coachEditorSaved(saved.version ?? 0))),
      );
      router.pop();
      // Then look for changes to the goals the section holds (D78). It takes
      // a few seconds, so it runs once the editor has closed, says what it
      // found, and Today reloads.
      if (_body.text != (_section!.bodyMd ?? '')) {
        unawaited(
          checkGoalsAfterSave(
            _providers,
            widget.sectionId,
            messenger: messenger,
            l10n: l10n,
            router: router,
          ),
        );
      }
    } on Object catch (error) {
      if (!mounted) return;
      setState(() {
        _busy = false;
        _problem = ApiProblem.from(error);
      });
    }
  }

  void _format(TextEditingValue Function(TextEditingValue value) edit) {
    _body.value = edit(_body.value);
  }

  Future<void> _insertDate() async {
    final today = DateUtils.dateOnly(ref.read(clockProvider)());
    final picked = await showDatePicker(
      context: context,
      initialDate: today,
      firstDate: DateTime(today.year - 100),
      lastDate: DateTime(today.year + 20),
    );
    if (picked == null) return;
    _format((value) => insertText(value, _insertedDate.format(picked)));
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final sections = ref.watch(contextSectionsProvider);
    final section = _section;
    final canSave =
        section != null && _dirty && _title.text.trim().isNotEmpty && !_busy;

    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.coachEditorTitle),
          actions: [
            if (_busy)
              const Padding(
                padding: EdgeInsets.symmetric(horizontal: TokenSpace.s16),
                child: SizedBox.square(
                  dimension: 20,
                  child: CircularProgressIndicator(strokeWidth: 2),
                ),
              )
            else
              TextButton(
                onPressed: canSave ? _save : null,
                child: Text(l10n.coachEditorSave),
              ),
          ],
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ).clearSystemBar(context),
          children: switch (sections) {
            _ when section != null => _fields(l10n, section),
            // The section is there, and its fields fill in once any saved
            // draft has been read.
            AsyncData(:final value)
                when value.any((s) => s.id == widget.sectionId) =>
              [const Center(child: CircularProgressIndicator())],
            AsyncData() => [ErrorMessage(l10n.coachSectionMissing)],
            AsyncError(:final error) => [
              ErrorMessage(ApiProblem.from(error).message(l10n)),
              TextButton(
                onPressed: () => ref.invalidate(contextSectionsProvider),
                child: Text(l10n.tryAgain),
              ),
            ],
            _ => [const Center(child: CircularProgressIndicator())],
          },
        ),
      ),
    );
  }

  List<Widget> _fields(AppLocalizations l10n, Section section) {
    return [
      if (_fromDraft) ...[
        GlassCard(
          padding: const EdgeInsets.fromLTRB(
            TokenSpace.s18,
            TokenSpace.s12,
            TokenSpace.s8,
            TokenSpace.s12,
          ),
          child: Row(
            children: [
              Expanded(
                child: Text(
                  _draftOutOfDate
                      ? l10n.coachEditorDraftOutOfDate
                      : l10n.coachEditorDraftRestored,
                  style: TokenText.bodyS,
                ),
              ),
              TextButton(
                onPressed: _busy ? null : _discardDraft,
                child: Text(l10n.coachEditorDiscard),
              ),
            ],
          ),
        ),
        const SizedBox(height: TokenSpace.s16),
      ],
      TextField(
        controller: _title,
        enabled: !_busy,
        maxLength: _maxTitle,
        textCapitalization: TextCapitalization.sentences,
        textInputAction: TextInputAction.next,
        decoration: InputDecoration(
          labelText: l10n.coachEditorTitleLabel,
          counterText: '',
        ),
      ),
      const SizedBox(height: TokenSpace.s12),
      _FormatBar(
        enabled: !_busy,
        onHeading: () => _format((value) => prefixLine(value, '## ')),
        onBullets: () => _format((value) => prefixLine(value, '- ')),
        onNumbers: () => _format((value) => prefixLine(value, '1. ')),
        onTable: () => _format(
          (value) => insertBlock(
            value,
            '| ${l10n.coachEditorTableFirst} | ${l10n.coachEditorTableSecond} |\n'
            '|---|---|\n'
            '|  |  |',
          ),
        ),
        onDate: _insertDate,
      ),
      TextField(
        controller: _body,
        enabled: !_busy,
        maxLength: _maxBody,
        minLines: 10,
        maxLines: null,
        keyboardType: TextInputType.multiline,
        textCapitalization: TextCapitalization.sentences,
        decoration: InputDecoration(
          labelText: l10n.coachEditorBodyLabel,
          helperText: section.covers,
          helperMaxLines: 3,
          alignLabelWithHint: true,
          counterText: '',
        ),
      ),
      if (_problem case final problem?) ...[
        const SizedBox(height: TokenSpace.s16),
        ErrorMessage(problem.message(l10n)),
      ],
    ];
  }
}

/// Buttons that add Markdown to the text: a heading, a bulleted or numbered
/// list, a table, a date.
class _FormatBar extends StatelessWidget {
  const _FormatBar({
    required this.enabled,
    required this.onHeading,
    required this.onBullets,
    required this.onNumbers,
    required this.onTable,
    required this.onDate,
  });

  final bool enabled;
  final VoidCallback onHeading;
  final VoidCallback onBullets;
  final VoidCallback onNumbers;
  final VoidCallback onTable;
  final VoidCallback onDate;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final buttons = [
      (LucideIcons.heading, l10n.coachEditorHeading, onHeading),
      (LucideIcons.list, l10n.coachEditorBullets, onBullets),
      (LucideIcons.listOrdered, l10n.coachEditorNumbers, onNumbers),
      (LucideIcons.table, l10n.coachEditorTable, onTable),
      (LucideIcons.calendarPlus, l10n.coachEditorDate, onDate),
    ];
    return Row(
      children: [
        for (final (icon, tooltip, onPressed) in buttons)
          IconButton(
            icon: Icon(icon),
            tooltip: tooltip,
            onPressed: enabled ? onPressed : null,
          ),
      ],
    );
  }
}
