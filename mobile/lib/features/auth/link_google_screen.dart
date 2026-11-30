import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import '../../ui/form_page.dart';
import '../../ui/gradient_button.dart';
import 'google_failure_message.dart';
import 'google_id_tokens.dart';
import 'google_link.dart';

/// The one-time step for an account made before Google sign-in: link it to a
/// Google account, keeping all its data (FR-ACC-01). The router shows this
/// while [googleLinkNeededProvider] is true, and moves on once it isn't.
class LinkGoogleScreen extends ConsumerStatefulWidget {
  const LinkGoogleScreen({super.key});

  @override
  ConsumerState<LinkGoogleScreen> createState() => _LinkGoogleScreenState();
}

class _LinkGoogleScreenState extends ConsumerState<LinkGoogleScreen> {
  bool _busy = false;
  String? _error;

  Future<void> _link() async {
    final l10n = AppLocalizations.of(context);
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await ref.read(googleLinkNeededProvider.notifier).link();
    } on GoogleSignInFailure catch (failure) {
      if (mounted) setState(() => _error = googleFailureMessage(failure, l10n));
    } on ApiProblem catch (problem) {
      if (mounted) setState(() => _error = problem.message(l10n));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return FormPage(
      title: l10n.linkGoogleTitle,
      intro: l10n.linkGoogleBody,
      children: [
        if (_error case final error?) ...[
          ErrorMessage(error),
          const SizedBox(height: TokenSpace.s16),
        ],
        GradientButton(
          label: l10n.linkGoogleButton,
          busy: _busy,
          onPressed: _link,
        ),
        const SizedBox(height: TokenSpace.s8),
        TextButton(
          onPressed: _busy
              ? null
              : () => ref.read(googleLinkNeededProvider.notifier).later(),
          child: Text(l10n.linkGoogleLater),
        ),
      ],
    );
  }
}
