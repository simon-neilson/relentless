import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../core/device_timezone.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import '../../ui/form_page.dart';
import '../../ui/gradient_button.dart';
import 'browser_failure_message.dart';
import 'browser_sign_in.dart';
import 'google_failure_message.dart';
import 'google_id_tokens.dart';
import 'provider_button.dart';
import 'session.dart';

/// Create an account with an invite code and a Google account (FR-ACC-01), or
/// a Microsoft or Apple account once the server has them set up (D59). The
/// email comes from that account and the timezone from the phone. On success the
/// router moves on to consent.
class RegisterScreen extends ConsumerStatefulWidget {
  const RegisterScreen({super.key});

  @override
  ConsumerState<RegisterScreen> createState() => _RegisterScreenState();
}

class _RegisterScreenState extends ConsumerState<RegisterScreen> {
  final _form = GlobalKey<FormState>();
  final _inviteCode = TextEditingController();
  final _preferredName = TextEditingController();
  bool _busy = false;
  String? _error;
  Map<String, String> _fieldErrors = const {};

  @override
  void dispose() {
    _inviteCode.dispose();
    _preferredName.dispose();
    super.dispose();
  }

  /// With Google, or with [provider] through the browser.
  Future<void> _submit(String timezone, [BrowserProvider? provider]) async {
    if (!_form.currentState!.validate()) return;
    final l10n = AppLocalizations.of(context);
    setState(() {
      _busy = true;
      _error = null;
      _fieldErrors = const {};
    });
    final name = _preferredName.text.trim();
    final session = ref.read(sessionProvider.notifier);
    try {
      if (provider == null) {
        await session.signInWithGoogle(
          inviteCode: _inviteCode.text.trim(),
          timezone: timezone,
          preferredName: name.isEmpty ? null : name,
        );
      } else {
        await session.signInWithBrowser(
          provider,
          inviteCode: _inviteCode.text.trim(),
          timezone: timezone,
          preferredName: name.isEmpty ? null : name,
        );
      }
    } on GoogleSignInFailure catch (failure) {
      if (mounted) setState(() => _error = googleFailureMessage(failure, l10n));
    } on BrowserSignInFailure catch (failure) {
      if (mounted) {
        setState(() => _error = browserFailureMessage(failure, l10n));
      }
    } on ApiProblem catch (problem) {
      if (mounted) {
        setState(() {
          _error = problem.message(l10n);
          _fieldErrors = problem.fieldErrors;
        });
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    // UTC only if the phone won't say. It can be changed on the profile later.
    final timezone = ref.watch(deviceTimezoneProvider).value ?? 'UTC';
    final available = ref.watch(googleIdTokensProvider).available;
    final providers = ref.watch(signInProvidersProvider).value;
    final others = [
      for (final provider in BrowserProvider.values)
        if (browserProviderAvailable(providers, provider)) provider,
    ];

    return FormPage(
      title: l10n.registerTitle,
      intro: others.isEmpty ? l10n.registerIntro : l10n.registerIntroAny,
      children: [
        Form(
          key: _form,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              TextFormField(
                controller: _inviteCode,
                decoration: InputDecoration(
                  labelText: l10n.fieldInviteCode,
                  errorText: _fieldErrors['inviteCode'],
                ),
                textCapitalization: TextCapitalization.characters,
                autocorrect: false,
                textInputAction: TextInputAction.next,
                validator: (value) => (value ?? '').trim().isEmpty
                    ? l10n.validationInviteCode
                    : null,
              ),
              const SizedBox(height: TokenSpace.s14),
              TextFormField(
                controller: _preferredName,
                decoration: InputDecoration(
                  labelText: l10n.fieldPreferredName,
                  helperText: l10n.fieldOptional,
                  errorText: _fieldErrors['preferredName'],
                ),
                maxLength: 50,
                textCapitalization: TextCapitalization.words,
                autofillHints: const [AutofillHints.givenName],
                textInputAction: TextInputAction.done,
              ),
              Text(
                l10n.registerTimezone(timezone),
                style: TokenText.caption.copyWith(color: TokenColors.textMuted),
              ),
              if (!available) ...[
                const SizedBox(height: TokenSpace.s16),
                ErrorMessage(l10n.googleNotConfigured),
              ],
              if (_error case final error?) ...[
                const SizedBox(height: TokenSpace.s16),
                ErrorMessage(error),
              ],
              const SizedBox(height: TokenSpace.s24),
              if (appleFirst(others)) ...[
                ProviderButton(
                  provider: BrowserProvider.apple,
                  onPressed: _busy
                      ? null
                      : () => _submit(timezone, BrowserProvider.apple),
                ),
                const SizedBox(height: TokenSpace.s12),
              ],
              GradientButton(
                label: l10n.registerButton,
                busy: _busy,
                onPressed: available ? () => _submit(timezone) : null,
              ),
              for (final provider in others)
                if (!appleFirst(others) ||
                    provider != BrowserProvider.apple) ...[
                  const SizedBox(height: TokenSpace.s12),
                  ProviderButton(
                    provider: provider,
                    onPressed: _busy ? null : () => _submit(timezone, provider),
                  ),
                ],
              const SizedBox(height: TokenSpace.s8),
              TextButton(
                onPressed: () => context.go(AppRoutes.signIn),
                child: Text(l10n.registerHaveAccount),
              ),
            ],
          ),
        ),
      ],
    );
  }
}
