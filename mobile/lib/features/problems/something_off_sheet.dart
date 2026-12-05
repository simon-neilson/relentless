import 'dart:async';
import 'dart:typed_data';

import 'package:dio/dio.dart' show DioMediaType, FormData, MultipartFile;
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/problems/problem_text.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_router.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/gradient_button.dart';
import 'problem_providers.dart';

/// Something's off? (SPEC FR-ADM-16): what happened, in the person's words if
/// they want, sent to the owner with the screen and build. The problems the
/// app met just before go first, so the owner sees them with the note.
///
/// A [screenshot] of the screen they were on goes too, if they keep it: the
/// form shows it, opens it full size, and lets them take it out.
Future<void> showSomethingOff(
  BuildContext context, {
  Uint8List? screenshot,
  String? initialText,
}) {
  return showAppSheet<void>(
    context: context,
    isScrollControlled: true,
    backgroundColor: TokenColors.bgBase,
    builder: (_) =>
        SomethingOffSheet(screenshot: screenshot, initialText: initialText),
  );
}

class SomethingOffSheet extends ConsumerStatefulWidget {
  const SomethingOffSheet({super.key, this.screenshot, this.initialText});

  /// A PNG of the screen they were on, or null when there's none.
  final Uint8List? screenshot;

  /// Words to start the note with, such as what a settings search looked
  /// for (FR-SET-08). The person can change them before sending.
  final String? initialText;

  @override
  ConsumerState<SomethingOffSheet> createState() => _SomethingOffSheetState();
}

class _SomethingOffSheetState extends ConsumerState<SomethingOffSheet> {
  late final _words = TextEditingController(text: widget.initialText);
  bool _sending = false;
  String? _error;

  /// Whether the screenshot goes with it: until they take it out.
  bool _keepScreenshot = true;

  Uint8List? get _screenshot => _keepScreenshot ? widget.screenshot : null;

  /// Where they were before the sheet opened: the screen under it.
  late final String _screen = _currentScreen();

  String _currentScreen() {
    try {
      return ProblemText.route(
        ref.read(routerProvider).routeInformationProvider.value.uri.path,
      );
    } on Object {
      return '';
    }
  }

  @override
  void dispose() {
    _words.dispose();
    super.dispose();
  }

  Future<void> _send() async {
    final l10n = AppLocalizations.of(context);
    final navigator = Navigator.of(context);
    final messenger = ScaffoldMessenger.of(context);
    setState(() {
      _sending = true;
      _error = null;
    });
    try {
      await ref.read(problemReporterProvider).flush();
      final problems = ref.read(apiProvider).problems;
      final words = _words.text.trim();
      if (_screenshot case final png?) {
        await problems.postMeSomethingOffWithScreenshot(
          body: FormData.fromMap({
            'screenshot': MultipartFile.fromBytes(
              png,
              filename: 'screen.png',
              contentType: DioMediaType('image', 'png'),
            ),
            'build': buildLabel(),
            'screen': _screen,
            'words': words,
          }),
        );
      } else {
        await problems.postMeSomethingOff(
          body: SomethingOffRequest(
            build: buildLabel(),
            screen: _screen,
            words: words,
          ),
        );
      }
      navigator.pop();
      messenger.showSnackBar(SnackBar(content: Text(l10n.somethingOffSent)));
    } on Object catch (error) {
      if (!mounted) return;
      setState(() {
        _sending = false;
        _error = ApiProblem.from(error).message(l10n);
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final error = _error;
    // showAppSheet keeps it clear of the keyboard and the navigation bar.
    // The form scrolls and Send stays pinned under it, so the keyboard can't
    // push Send out of sight.
    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Flexible(
          child: SingleChildScrollView(
            child: Padding(
              padding: const EdgeInsets.fromLTRB(
                TokenLayout.screenPaddingX,
                TokenSpace.s20,
                TokenLayout.screenPaddingX,
                0,
              ),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(l10n.somethingOffTitle, style: TokenText.title),
                  const SizedBox(height: TokenSpace.s8),
                  Text(
                    _screenshot == null
                        ? l10n.somethingOffBody
                        : l10n.somethingOffBodyWithScreenshot,
                    style: TokenText.bodyS.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
                  if (widget.screenshot case final png?) ...[
                    const SizedBox(height: TokenSpace.s12),
                    _keepScreenshot
                        ? _ScreenshotPreview(
                            png: png,
                            onRemove: () =>
                                setState(() => _keepScreenshot = false),
                          )
                        : Row(
                            children: [
                              Expanded(
                                child: Text(
                                  l10n.somethingOffScreenshotRemoved,
                                  style: TokenText.bodyS.copyWith(
                                    color: TokenColors.textMuted,
                                  ),
                                ),
                              ),
                              TextButton(
                                onPressed: () =>
                                    setState(() => _keepScreenshot = true),
                                child: Text(l10n.somethingOffScreenshotPutBack),
                              ),
                            ],
                          ),
                  ],
                  const SizedBox(height: TokenSpace.s16),
                  TextField(
                    controller: _words,
                    // With a picture to check first, the keyboard waits.
                    autofocus: widget.screenshot == null,
                    minLines: 3,
                    maxLines: 6,
                    maxLength: 2000,
                    textCapitalization: TextCapitalization.sentences,
                    decoration: InputDecoration(
                      hintText: l10n.somethingOffHint,
                    ),
                  ),
                  if (error != null) ...[
                    const SizedBox(height: TokenSpace.s8),
                    ErrorMessage(error),
                  ],
                ],
              ),
            ),
          ),
        ),
        BottomActionBar(
          child: GradientButton(
            label: l10n.somethingOffSend,
            busy: _sending,
            onPressed: _sending ? null : () => unawaited(_send()),
          ),
        ),
      ],
    );
  }
}

/// The screenshot that goes with the note: small, with what happens to it,
/// a tap to see it full size, and Take it out.
class _ScreenshotPreview extends StatelessWidget {
  const _ScreenshotPreview({required this.png, required this.onRemove});

  final Uint8List png;
  final VoidCallback onRemove;

  /// Tall enough to make out the screen, short enough to leave the form.
  static const _height = TokenSpace.s24 * 6;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Semantics(
          button: true,
          label: l10n.somethingOffScreenshotOpen,
          excludeSemantics: true,
          child: GestureDetector(
            key: const ValueKey('something-off-screenshot'),
            onTap: () => unawaited(_showFull(context)),
            child: ClipRRect(
              borderRadius: BorderRadius.circular(TokenRadius.chip),
              child: DecoratedBox(
                position: DecorationPosition.foreground,
                decoration: BoxDecoration(
                  border: Border.all(
                    color: TokenColors.borderGlass,
                    width: TokenColors.borderGlassWidth,
                  ),
                  borderRadius: BorderRadius.circular(TokenRadius.chip),
                ),
                child: Image.memory(
                  png,
                  height: _height,
                  fit: BoxFit.contain,
                  gaplessPlayback: true,
                ),
              ),
            ),
          ),
        ),
        const SizedBox(width: TokenSpace.s12),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                l10n.somethingOffScreenshotNote,
                style: TokenText.caption.copyWith(color: TokenColors.textMuted),
              ),
              const SizedBox(height: TokenSpace.s8),
              TextButton.icon(
                onPressed: onRemove,
                icon: const Icon(LucideIcons.x, size: TokenSpace.s16),
                label: Text(l10n.somethingOffScreenshotRemove),
              ),
            ],
          ),
        ),
      ],
    );
  }

  Future<void> _showFull(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return showDialog<void>(
      context: context,
      builder: (context) => Dialog(
        backgroundColor: TokenColors.bgDeep,
        insetPadding: const EdgeInsets.all(TokenSpace.s16),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Flexible(
              child: InteractiveViewer(
                maxScale: 4,
                child: Image.memory(png, fit: BoxFit.contain),
              ),
            ),
            Align(
              alignment: Alignment.centerRight,
              child: TextButton(
                onPressed: () => Navigator.of(context).pop(),
                child: Text(l10n.somethingOffScreenshotClose),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
