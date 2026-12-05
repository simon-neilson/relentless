part of 'data_privacy_screen.dart';

// Data & privacy: deleting the account, confirmed by signing in again.

/// How the person confirms deleting their account (FR-DATA-03).
enum _Confirm { google, microsoft, apple, password }

/// Deleting the account asks the user to confirm who they are again
/// (FR-DATA-03): a fresh Google sign-in, a fresh Microsoft or Apple sign-in
/// through the browser for an account without Google (D59), or the password
/// for an account that isn't linked to any of them yet. Afterwards the phone
/// forgets the session, and the router goes to sign-in.
class _DeleteAccountDialog extends ConsumerStatefulWidget {
  const _DeleteAccountDialog();

  @override
  ConsumerState<_DeleteAccountDialog> createState() =>
      _DeleteAccountDialogState();
}

class _DeleteAccountDialogState extends ConsumerState<_DeleteAccountDialog> {
  final _password = TextEditingController();

  /// How the account confirms; null until the server says.
  _Confirm? _confirm;
  bool _busy = false;
  String? _error;

  @override
  void initState() {
    super.initState();
    _loadMethods();
  }

  Future<void> _loadMethods() async {
    try {
      final methods = await ref.read(apiProvider).auth.getAuthMethods();
      if (mounted) {
        setState(
          () => _confirm = methods.google == true
              ? _Confirm.google
              : methods.microsoft == true
              ? _Confirm.microsoft
              : methods.apple == true
              ? _Confirm.apple
              : _Confirm.password,
        );
      }
    } on Object catch (error) {
      if (mounted) {
        setState(
          () =>
              _error = ApiProblem.from(error)
                  .message(AppLocalizations.of(context)),
        );
      }
    }
  }

  @override
  void dispose() {
    _password.dispose();
    super.dispose();
  }

  Future<DeleteAccountRequest> _request(_Confirm confirm) async {
    switch (confirm) {
      case _Confirm.google:
        return DeleteAccountRequest(
          googleIdToken: await ref.read(googleIdTokensProvider).idToken(),
        );
      case _Confirm.apple
          when appleOnThisPhone(await ref.read(signInProvidersProvider.future)):
        // On an iPhone, a fresh sign-in through Apple's own sheet (FR-IOS-02).
        final apple = await ref.read(appleSignInProvider).credential();
        return DeleteAccountRequest(
          appleIdentityToken: apple.identityToken,
          appleNonce: apple.nonce,
        );
      case _Confirm.microsoft || _Confirm.apple:
        final ticket = await ref
            .read(browserSignInProvider)
            .ticket(
              confirm == _Confirm.microsoft
                  ? BrowserProvider.microsoft
                  : BrowserProvider.apple,
            );
        return DeleteAccountRequest(
          browserTicket: ticket.ticket,
          browserVerifier: ticket.verifier,
        );
      case _Confirm.password:
        return DeleteAccountRequest(password: _password.text);
    }
  }

  Future<void> _delete() async {
    final confirm = _confirm;
    if (confirm == null ||
        (confirm == _Confirm.password && _password.text.isEmpty)) {
      return;
    }
    final l10n = AppLocalizations.of(context);
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final body = await _request(confirm);
      await ref.read(apiProvider).privacy.deleteMe(body: body);
      if (mounted) Navigator.pop(context);
      await ref.read(sessionProvider.notifier).accountDeleted();
    } on GoogleSignInFailure catch (failure) {
      if (mounted) {
        setState(() {
          _error = googleFailureMessage(failure, l10n);
          _busy = false;
        });
      }
    } on BrowserSignInFailure catch (failure) {
      if (mounted) {
        setState(() {
          _error = browserFailureMessage(failure, l10n);
          _busy = false;
        });
      }
    } on Object catch (error) {
      if (mounted) {
        setState(() {
          _error = ApiProblem.from(error).message(l10n);
          _busy = false;
        });
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return AlertDialog(
      title: Text(l10n.privacyDeleteTitle),
      content: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(l10n.privacyDeleteWarning),
            const SizedBox(height: TokenSpace.s16),
            switch (_confirm) {
              _Confirm.google => Text(l10n.privacyDeleteWithGoogle),
              _Confirm.microsoft => Text(l10n.privacyDeleteWithMicrosoft),
              _Confirm.apple => Text(l10n.privacyDeleteWithApple),
              _Confirm.password => Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  Text(l10n.privacyDeleteWithPassword),
                  const SizedBox(height: TokenSpace.s12),
                  PasswordField(
                    controller: _password,
                    autofillHints: const [AutofillHints.password],
                    onSubmitted: (_) => _delete(),
                  ),
                ],
              ),
              null => const SizedBox.shrink(),
            },
            if (_error case final error?) ...[
              const SizedBox(height: TokenSpace.s12),
              ErrorMessage(error),
            ],
          ],
        ),
      ),
      actions: [
        TextButton(
          onPressed: _busy ? null : () => Navigator.pop(context),
          child: Text(l10n.privacyCancel),
        ),
        TextButton(
          style: TextButton.styleFrom(foregroundColor: TokenColors.statusError),
          onPressed: _busy || _confirm == null ? null : _delete,
          child: Text(l10n.privacyDeleteConfirm),
        ),
      ],
    );
  }
}
