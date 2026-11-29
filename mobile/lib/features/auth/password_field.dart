import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';

/// A password input with a show or hide button.
class PasswordField extends StatefulWidget {
  const PasswordField({
    super.key,
    required this.controller,
    required this.autofillHints,
    this.helperText,
    this.errorText,
    this.validator,
    this.onSubmitted,
  });

  final TextEditingController controller;

  /// [AutofillHints.password] to sign in, [AutofillHints.newPassword] to register.
  final List<String> autofillHints;
  final String? helperText;

  /// An error from the server, shown until the next submit.
  final String? errorText;
  final FormFieldValidator<String>? validator;
  final ValueChanged<String>? onSubmitted;

  @override
  State<PasswordField> createState() => _PasswordFieldState();
}

class _PasswordFieldState extends State<PasswordField> {
  bool _visible = false;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return TextFormField(
      controller: widget.controller,
      obscureText: !_visible,
      autocorrect: false,
      enableSuggestions: false,
      autofillHints: widget.autofillHints,
      textInputAction: TextInputAction.done,
      onFieldSubmitted: widget.onSubmitted,
      validator: widget.validator,
      decoration: InputDecoration(
        labelText: l10n.fieldPassword,
        helperText: widget.helperText,
        errorText: widget.errorText,
        suffixIcon: IconButton(
          tooltip: _visible ? l10n.hidePassword : l10n.showPassword,
          icon: Icon(_visible ? LucideIcons.eyeOff : LucideIcons.eye),
          onPressed: () => setState(() => _visible = !_visible),
        ),
      ),
    );
  }
}
