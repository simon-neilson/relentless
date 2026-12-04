import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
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
Future<void> showSomethingOff(BuildContext context) {
  return showAppSheet<void>(
    context: context,
    isScrollControlled: true,
    backgroundColor: TokenColors.bgBase,
    builder: (_) => const SomethingOffSheet(),
  );
}

class SomethingOffSheet extends ConsumerStatefulWidget {
  const SomethingOffSheet({super.key});

  @override
  ConsumerState<SomethingOffSheet> createState() => _SomethingOffSheetState();
}

class _SomethingOffSheetState extends ConsumerState<SomethingOffSheet> {
  final _words = TextEditingController();
  bool _sending = false;
  String? _error;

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
      await ref
          .read(apiProvider)
          .problems
          .postMeSomethingOff(
            body: SomethingOffRequest(
              build: buildLabel(),
              screen: _screen,
              words: _words.text.trim(),
            ),
          );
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
    return SingleChildScrollView(
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Padding(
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
                  l10n.somethingOffBody,
                  style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
                ),
                const SizedBox(height: TokenSpace.s16),
                TextField(
                  controller: _words,
                  autofocus: true,
                  minLines: 3,
                  maxLines: 6,
                  maxLength: 2000,
                  textCapitalization: TextCapitalization.sentences,
                  decoration: InputDecoration(hintText: l10n.somethingOffHint),
                ),
                if (error != null) ...[
                  const SizedBox(height: TokenSpace.s8),
                  ErrorMessage(error),
                ],
              ],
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
      ),
    );
  }
}
