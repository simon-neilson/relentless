import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import '../../ui/form_page.dart';
import '../../ui/gradient_button.dart';
import 'password_field.dart';
import 'session.dart';

/// Sign in with email and password (FR-ACC-01). On success the router moves
/// on by itself: to consent if it's outstanding, otherwise to Today.
class SignInScreen extends ConsumerStatefulWidget {
  const SignInScreen({super.key});

  @override
  ConsumerState<SignInScreen> createState() => _SignInScreenState();
}

class _SignInScreenState extends ConsumerState<SignInScreen> {
  final _form = GlobalKey<FormState>();
  final _email = TextEditingController();
  final _password = TextEditingController();
  bool _busy = false;
  ApiProblem? _problem;

  @override
  void dispose() {
    _email.dispose();
    _password.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    if (!_form.currentState!.validate()) return;
    setState(() {
      _busy = true;
      _problem = null;
    });
    try {
      await ref
          .read(sessionProvider.notifier)
          .signIn(email: _email.text.trim(), password: _password.text);
    } on ApiProblem catch (problem) {
      if (mounted) setState(() => _problem = problem);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return FormPage(
      title: l10n.signInTitle,
      children: [
        Form(
          key: _form,
          child: AutofillGroup(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                TextFormField(
                  controller: _email,
                  decoration: InputDecoration(
                    labelText: l10n.fieldEmail,
                    errorText: _problem?.fieldErrors['email'],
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
                  errorText: _problem?.fieldErrors['password'],
                  validator: (value) =>
                      (value ?? '').isEmpty ? l10n.validationPassword : null,
                  onSubmitted: (_) => _submit(),
                ),
                if (_problem case final problem?) ...[
                  const SizedBox(height: TokenSpace.s16),
                  ErrorMessage(problem.message(l10n)),
                ],
                const SizedBox(height: TokenSpace.s24),
                GradientButton(
                  label: l10n.signInButton,
                  busy: _busy,
                  onPressed: _submit,
                ),
                const SizedBox(height: TokenSpace.s8),
                TextButton(
                  onPressed: () => context.go(AppRoutes.register),
                  child: Text(l10n.signInCreateAccount),
                ),
              ],
            ),
          ),
        ),
      ],
    );
  }
}
