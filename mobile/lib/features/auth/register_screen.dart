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
import 'password_field.dart';
import 'session.dart';

/// Create an account with an invite code (FR-ACC-01). The timezone comes from
/// the phone. On success the router moves on to consent.
class RegisterScreen extends ConsumerStatefulWidget {
  const RegisterScreen({super.key});

  @override
  ConsumerState<RegisterScreen> createState() => _RegisterScreenState();
}

class _RegisterScreenState extends ConsumerState<RegisterScreen> {
  final _form = GlobalKey<FormState>();
  final _inviteCode = TextEditingController();
  final _email = TextEditingController();
  final _password = TextEditingController();
  final _preferredName = TextEditingController();
  bool _busy = false;
  ApiProblem? _problem;

  // The backend's limits (RegisterRequest in the OpenAPI spec).
  static const _minPassword = 12;
  static const _maxPassword = 128;

  @override
  void dispose() {
    for (final controller in [_inviteCode, _email, _password, _preferredName]) {
      controller.dispose();
    }
    super.dispose();
  }

  Future<void> _submit(String timezone) async {
    if (!_form.currentState!.validate()) return;
    setState(() {
      _busy = true;
      _problem = null;
    });
    final name = _preferredName.text.trim();
    try {
      await ref
          .read(sessionProvider.notifier)
          .register(
            inviteCode: _inviteCode.text.trim(),
            email: _email.text.trim(),
            password: _password.text,
            timezone: timezone,
            preferredName: name.isEmpty ? null : name,
          );
    } on ApiProblem catch (problem) {
      if (mounted) setState(() => _problem = problem);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    // UTC only if the phone won't say. It can be changed on the profile later.
    final timezone = ref.watch(deviceTimezoneProvider).value ?? 'UTC';
    final errors = _problem?.fieldErrors ?? const {};

    return FormPage(
      title: l10n.registerTitle,
      intro: l10n.registerIntro,
      children: [
        Form(
          key: _form,
          child: AutofillGroup(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                TextFormField(
                  controller: _inviteCode,
                  decoration: InputDecoration(
                    labelText: l10n.fieldInviteCode,
                    errorText: errors['inviteCode'],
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
                  controller: _email,
                  decoration: InputDecoration(
                    labelText: l10n.fieldEmail,
                    errorText: errors['email'],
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
                  autofillHints: const [AutofillHints.newPassword],
                  helperText: l10n.passwordHint,
                  errorText: errors['password'],
                  validator: (value) {
                    final length = (value ?? '').length;
                    return length < _minPassword || length > _maxPassword
                        ? l10n.validationPasswordLength
                        : null;
                  },
                ),
                const SizedBox(height: TokenSpace.s14),
                TextFormField(
                  controller: _preferredName,
                  decoration: InputDecoration(
                    labelText: l10n.fieldPreferredName,
                    helperText: l10n.fieldOptional,
                    errorText: errors['preferredName'],
                  ),
                  maxLength: 50,
                  textCapitalization: TextCapitalization.words,
                  autofillHints: const [AutofillHints.givenName],
                  textInputAction: TextInputAction.done,
                ),
                Text(
                  l10n.registerTimezone(timezone),
                  style: TokenText.caption.copyWith(
                    color: TokenColors.textMuted,
                  ),
                ),
                if (_problem case final problem?) ...[
                  const SizedBox(height: TokenSpace.s16),
                  ErrorMessage(problem.message(l10n)),
                ],
                const SizedBox(height: TokenSpace.s24),
                GradientButton(
                  label: l10n.registerButton,
                  busy: _busy,
                  onPressed: () => _submit(timezone),
                ),
                const SizedBox(height: TokenSpace.s8),
                TextButton(
                  onPressed: () => context.go(AppRoutes.signIn),
                  child: Text(l10n.registerHaveAccount),
                ),
              ],
            ),
          ),
        ),
      ],
    );
  }
}
