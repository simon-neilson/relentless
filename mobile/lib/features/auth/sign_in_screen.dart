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
import 'demo_sheet.dart';
import 'google_failure_message.dart';
import 'google_id_tokens.dart';
import 'password_field.dart';
import 'provider_button.dart';
import 'session.dart';

/// Sign in with Google (FR-ACC-01), and with Microsoft or Apple through the
/// browser once the server has them set up (D59). An account made before
/// Google sign-in can still sign in with its password until it's linked. On success the router
/// moves on by itself: to linking, consent or Today.
class SignInScreen extends ConsumerStatefulWidget {
  const SignInScreen({super.key, this.demo = false});

  /// Opens with the demo profiles showing, from the tour (FR-ACC-08).
  final bool demo;

  @override
  ConsumerState<SignInScreen> createState() => _SignInScreenState();
}

class _SignInScreenState extends ConsumerState<SignInScreen> {
  final _form = GlobalKey<FormState>();

  @override
  void initState() {
    super.initState();
    if (widget.demo) {
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted) showDemoSheet(context, timezone: _timezone);
      });
    }
  }

  final _email = TextEditingController();
  final _password = TextEditingController();
  bool _withPassword = false;
  bool _busy = false;
  String? _error;
  bool _needsInvite = false;
  Map<String, String> _fieldErrors = const {};

  @override
  void dispose() {
    _email.dispose();
    _password.dispose();
    super.dispose();
  }

  Future<void> _run(Future<void> Function() signIn) async {
    final l10n = AppLocalizations.of(context);
    setState(() {
      _busy = true;
      _error = null;
      _needsInvite = false;
      _fieldErrors = const {};
    });
    try {
      await signIn();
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
          _needsInvite = SessionController.needsInvite(problem);
          _fieldErrors = problem.fieldErrors;
        });
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _google() async {
    final timezone = await _timezone();
    await _run(
      () => ref
          .read(sessionProvider.notifier)
          .signInWithGoogle(timezone: timezone),
    );
  }

  Future<void> _browser(BrowserProvider provider) async {
    final timezone = await _timezone();
    await _run(
      () => ref
          .read(sessionProvider.notifier)
          .signInWithBrowser(provider, timezone: timezone),
    );
  }

  Future<void> _submitPassword() async {
    if (!_form.currentState!.validate()) return;
    await _run(
      () => ref
          .read(sessionProvider.notifier)
          .signIn(email: _email.text.trim(), password: _password.text),
    );
  }

  /// UTC only if the phone won't say. It can be changed on the profile later.
  Future<String> _timezone() async {
    try {
      return await ref.read(deviceTimezoneProvider.future);
    } on Object {
      return 'UTC';
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final google = ref.watch(googleIdTokensProvider);
    final providers = ref.watch(signInProvidersProvider).value;
    final others = [
      for (final provider in BrowserProvider.values)
        if (browserProviderAvailable(providers, provider)) provider,
    ];
    return FormPage(
      title: l10n.signInTitle,
      intro: _withPassword
          ? l10n.signInPasswordIntro
          : others.isEmpty
          ? l10n.signInIntro
          : l10n.signInIntroAny,
      children: [
        if (_withPassword)
          _passwordForm(l10n)
        else ...[
          if (appleFirst(others)) ...[
            ProviderButton(
              provider: BrowserProvider.apple,
              onPressed: _busy ? null : () => _browser(BrowserProvider.apple),
            ),
            const SizedBox(height: TokenSpace.s12),
          ],
          GradientButton(
            label: l10n.signInGoogle,
            busy: _busy,
            onPressed: google.available ? _google : null,
          ),
          for (final provider in others)
            if (!appleFirst(others) || provider != BrowserProvider.apple) ...[
              const SizedBox(height: TokenSpace.s12),
              ProviderButton(
                provider: provider,
                onPressed: _busy ? null : () => _browser(provider),
              ),
            ],
        ],
        if (!google.available && !_withPassword) ...[
          const SizedBox(height: TokenSpace.s16),
          ErrorMessage(l10n.googleNotConfigured),
        ],
        if (_error case final error?) ...[
          const SizedBox(height: TokenSpace.s16),
          ErrorMessage(error),
        ],
        if (_needsInvite) ...[
          const SizedBox(height: TokenSpace.s8),
          TextButton(
            onPressed: () => context.go(AppRoutes.register),
            child: Text(l10n.signInNeedsInvite),
          ),
        ],
        if (!_withPassword) ...[
          const SizedBox(height: TokenSpace.s8),
          TextButton(
            onPressed: _busy
                ? null
                : () => showDemoSheet(context, timezone: _timezone),
            child: Text(l10n.signInTryDemo),
          ),
        ],
        const SizedBox(height: TokenSpace.s8),
        if (!_needsInvite)
          TextButton(
            onPressed: () => context.go(AppRoutes.register),
            child: Text(l10n.signInCreateAccount),
          ),
        // The old password is only for an account made before Google
        // sign-in, so it's offered once Google finds no account (app review,
        // recommendation 6).
        if (_withPassword || _needsInvite)
          TextButton(
            onPressed: () => setState(() {
              _withPassword = !_withPassword;
              _error = null;
              _needsInvite = false;
            }),
            child: Text(
              _withPassword ? l10n.signInUseGoogle : l10n.signInUsePassword,
            ),
          ),
      ],
    );
  }

  Widget _passwordForm(AppLocalizations l10n) => Form(
    key: _form,
    child: AutofillGroup(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          TextFormField(
            controller: _email,
            decoration: InputDecoration(
              labelText: l10n.fieldEmail,
              errorText: _fieldErrors['email'],
            ),
            keyboardType: TextInputType.emailAddress,
            autofillHints: const [AutofillHints.email],
            textInputAction: TextInputAction.next,
            validator: (value) =>
                (value ?? '').contains('@') ? null : l10n.validationEmail,
          ),
          const SizedBox(height: TokenSpace.s14),
          PasswordField(
            controller: _password,
            autofillHints: const [AutofillHints.password],
            errorText: _fieldErrors['password'],
            validator: (value) =>
                (value ?? '').isEmpty ? l10n.validationPassword : null,
            onSubmitted: (_) => _submitPassword(),
          ),
          const SizedBox(height: TokenSpace.s24),
          GradientButton(
            label: l10n.signInButton,
            busy: _busy,
            onPressed: _submitPassword,
          ),
        ],
      ),
    ),
  );
}
