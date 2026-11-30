import 'dart:convert';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_config.dart';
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
import 'coach_features.dart';
import 'context_sections.dart';
import 'coverage.dart';
import 'interviews.dart';
import 'upload_files.dart';

/// Upload to your coach (FR-INT-07): paste notes, a plan or a letter, and the
/// coach sorts it into your sections. Each proposal can be edited, added to
/// its section or used instead of what it says, or left out. Then the
/// interview can ask about what's still missing.
///
/// With [uploadId], it opens an upload already waiting for review.
class UploadScreen extends ConsumerStatefulWidget {
  const UploadScreen({super.key, this.uploadId});

  final String? uploadId;

  @override
  ConsumerState<UploadScreen> createState() => _UploadScreenState();
}

class _UploadScreenState extends ConsumerState<UploadScreen> {
  final _text = TextEditingController();
  UploadView? _upload;
  Object? _error;
  bool _busy = false;
  final _bodies = <int, TextEditingController>{};
  final _modes = <int, ApplyRequestMode>{};

  UploadsClient get _api => ref.read(apiProvider).uploads;

  @override
  void initState() {
    super.initState();
    _text.addListener(() => setState(() {}));
    if (widget.uploadId case final id?) {
      _run(() => _api.getContextUploadsById(id: id));
    }
  }

  @override
  void dispose() {
    _text.dispose();
    for (final controller in _bodies.values) {
      controller.dispose();
    }
    super.dispose();
  }

  Future<void> _run(Future<UploadView> Function() call) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    setState(() => _busy = true);
    try {
      final upload = await call();
      if (!mounted) return;
      setState(() {
        _upload = upload;
        _busy = false;
        _error = null;
      });
      ref
        ..invalidate(openUploadsProvider)
        ..invalidate(contextSectionsProvider)
        ..invalidate(contextCoverageProvider);
    } on Object catch (error) {
      if (!mounted) return;
      setState(() {
        _busy = false;
        _error = _upload == null && widget.uploadId != null ? error : null;
      });
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  /// Lets the person choose a PDF, Word, Markdown or text file, and sends it.
  Future<void> _chooseFile() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    void say(String message) =>
        messenger.showSnackBar(SnackBar(content: Text(message)));
    final ChosenFile? file;
    try {
      file = await ref.read(chooseUploadFileProvider)();
    } on Object catch (error) {
      say(ApiProblem.from(error).message(l10n));
      return;
    }
    if (file == null || !mounted) return;
    final mediaType = uploadMediaType(file.name);
    if (mediaType == null) return say(l10n.uploadFileType);
    if (file.bytes.length > maxUploadBytes) return say(l10n.uploadFileTooBig);
    await _run(
      () => _api.postContextUploads(
        options: aiCall,
        body: UploadRequest(
          contentBase64: base64Encode(file!.bytes),
          mediaType: mediaType,
          fileName: file.name,
        ),
      ),
    );
  }

  TextEditingController _bodyOf(ProposalView proposal) => _bodies.putIfAbsent(
    proposal.position!,
    () => TextEditingController(text: proposal.bodyMd),
  );

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final upload = _upload;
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
            upload == null ? l10n.uploadTitle : l10n.uploadReviewTitle,
          ),
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ).clearSystemBar(context),
          children: [
            if (_error != null)
              ErrorMessage(ApiProblem.from(_error!).message(l10n))
            else if (upload == null && widget.uploadId != null)
              const Center(child: CircularProgressIndicator())
            else if (upload == null)
              ..._paste(l10n)
            else
              ..._review(l10n, upload),
          ],
        ),
      ),
    );
  }

  List<Widget> _paste(AppLocalizations l10n) {
    return [
      Text(
        l10n.uploadIntro,
        style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
      ),
      const SizedBox(height: TokenSpace.s16),
      GlassCard(
        child: TextField(
          controller: _text,
          enabled: !_busy,
          minLines: 10,
          maxLines: null,
          maxLength: 100000,
          textCapitalization: TextCapitalization.sentences,
          decoration: InputDecoration(labelText: l10n.uploadPasteLabel),
        ),
      ),
      const SizedBox(height: TokenSpace.s16),
      GradientButton(
        label: l10n.uploadSend,
        busy: _busy,
        onPressed: _text.text.trim().isEmpty
            ? null
            : () => _run(
                () => _api.postContextUploads(
                  options: aiCall,
                  body: UploadRequest(text: _text.text),
                ),
              ),
      ),
      if (_busy) ...[
        const SizedBox(height: TokenSpace.s12),
        Text(
          l10n.uploadReading,
          textAlign: TextAlign.center,
          style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
        ),
      ],
      if (CoachFeatures.uploadFiles) ...[
        const SizedBox(height: TokenSpace.s16),
        Text(
          l10n.uploadOr,
          textAlign: TextAlign.center,
          style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
        ),
        const SizedBox(height: TokenSpace.s8),
        OutlinedButton.icon(
          icon: const Icon(LucideIcons.fileUp),
          label: Text(l10n.uploadChooseFile),
          onPressed: _busy ? null : _chooseFile,
        ),
        const SizedBox(height: TokenSpace.s4),
        Text(
          l10n.uploadFileHint,
          textAlign: TextAlign.center,
          style: TokenText.caption.copyWith(color: TokenColors.textMuted),
        ),
      ],
    ];
  }

  List<Widget> _review(AppLocalizations l10n, UploadView upload) {
    final proposals = upload.proposals ?? const <ProposalView>[];
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    return [
      if (proposals.isEmpty) Text(l10n.uploadNothing, style: TokenText.bodyS),
      if ((upload.unmapped ?? '').isNotEmpty) ...[
        Text(l10n.uploadUnmapped(upload.unmapped!), style: muted),
        const SizedBox(height: TokenSpace.s16),
      ],
      for (final proposal in proposals) ...[
        _proposal(l10n, upload, proposal),
        const SizedBox(height: TokenSpace.s12),
      ],
    ];
  }

  Widget _proposal(AppLocalizations l10n, UploadView upload, ProposalView p) {
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    final position = p.position!;
    final pending = p.decision == ProposalViewDecision.pending;
    final hasText = p.sectionHasText ?? false;
    final mode =
        _modes[position] ??
        (hasText ? ApplyRequestMode.append : ApplyRequestMode.replace);
    final items = (p.items ?? const <ProposedItem>[])
        .map((i) => i.label ?? '')
        .join(', ');

    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          SectionLabel(p.sectionTitle ?? ''),
          if ((p.summary ?? '').isNotEmpty) ...[
            const SizedBox(height: TokenSpace.s4),
            Text(p.summary!, style: muted),
          ],
          if (items.isNotEmpty) ...[
            const SizedBox(height: TokenSpace.s4),
            Text(l10n.uploadCovers(items), style: muted),
          ],
          const SizedBox(height: TokenSpace.s12),
          if (pending) ...[
            TextField(
              controller: _bodyOf(p),
              enabled: !_busy,
              minLines: 3,
              maxLines: null,
              textCapitalization: TextCapitalization.sentences,
            ),
            if (hasText) ...[
              const SizedBox(height: TokenSpace.s8),
              Wrap(
                spacing: TokenSpace.s8,
                children: [
                  ChoiceChip(
                    label: Text(l10n.uploadAppend),
                    selected: mode == ApplyRequestMode.append,
                    onSelected: (_) => setState(
                      () => _modes[position] = ApplyRequestMode.append,
                    ),
                  ),
                  ChoiceChip(
                    label: Text(l10n.uploadReplace),
                    selected: mode == ApplyRequestMode.replace,
                    onSelected: (_) => setState(
                      () => _modes[position] = ApplyRequestMode.replace,
                    ),
                  ),
                ],
              ),
            ],
            const SizedBox(height: TokenSpace.s8),
            Row(
              mainAxisAlignment: MainAxisAlignment.end,
              children: [
                TextButton(
                  onPressed: _busy
                      ? null
                      : () => _run(
                          () => _api
                              .postContextUploadsByIdProposalsByPositionDismiss(
                                id: upload.id!,
                                position: position,
                              ),
                        ),
                  child: Text(l10n.uploadDismiss),
                ),
                const SizedBox(width: TokenSpace.s8),
                FilledButton(
                  onPressed: _busy
                      ? null
                      : () => _run(
                          () => _api
                              .postContextUploadsByIdProposalsByPositionApply(
                                id: upload.id!,
                                position: position,
                                body: ApplyRequest(
                                  bodyMd: _bodyOf(p).text,
                                  mode: mode,
                                  activate: false,
                                ),
                              ),
                        ),
                  child: Text(l10n.uploadAccept),
                ),
              ],
            ),
          ] else ...[
            Row(
              children: [
                Icon(
                  p.decision == ProposalViewDecision.applied
                      ? LucideIcons.circleCheck
                      : LucideIcons.circleSlash,
                  size: 18,
                  color: TokenColors.textMuted,
                ),
                const SizedBox(width: TokenSpace.s8),
                Expanded(
                  child: Text(
                    p.decision == ProposalViewDecision.applied
                        ? l10n.uploadApplied
                        : l10n.uploadDismissed,
                    style: muted,
                  ),
                ),
                if (p.decision == ProposalViewDecision.applied &&
                    CoachFeatures.interview)
                  TextButton(
                    onPressed: () =>
                        context.push(AppRoutes.coachInterview(p.sectionId!)),
                    child: Text(l10n.uploadFillGaps),
                  ),
              ],
            ),
          ],
        ],
      ),
    );
  }
}
