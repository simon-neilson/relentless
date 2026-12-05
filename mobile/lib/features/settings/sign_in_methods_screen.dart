import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';
import '../auth/apple_sign_in.dart';
import '../auth/browser_failure_message.dart';
import '../auth/browser_sign_in.dart';
import '../auth/google_failure_message.dart';
import '../auth/google_id_tokens.dart';
import '../auth/google_link.dart';
import '../auth/provider_button.dart';

/// The ways the account signs in, as the server has them.
final signInMethodsProvider = FutureProvider.autoDispose<SignInMethods>(
  (ref) => ref.watch(apiProvider).auth.getAuthMethods(),
);

/// A way to sign in that can be linked.
enum SignInMethod { google, apple, microsoft }

/// Settings → Sign-in methods (FR-IOS-02): Google, Apple and Microsoft, each
/// Linked or with Link. Linking signs in with that account once, and from
/// then on it's a way in beside the others. It's how an Apple account that
/// hides its email (a private relay address, which never matches) joins the
/// account in use. Only ways the server offers show, and any already linked.
class SignInMethodsScreen extends ConsumerStatefulWidget {
  const SignInMethodsScreen({super.key});

  @override
  ConsumerState<SignInMethodsScreen> createState() =>
      _SignInMethodsScreenState();
}

class _SignInMethodsScreenState extends ConsumerState<SignInMethodsScreen> {
  /// The one being linked, so the others wait.
  SignInMethod? _linking;
  String? _error;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final methods = ref.watch(signInMethodsProvider);
    final providers = ref.watch(signInProvidersProvider).value;
    final googleOffered = ref.watch(googleIdTokensProvider).available;

    bool linked(SignInMethod method) => _linked(methods.value, method);
    bool offered(SignInMethod method) =>
        _offered(method, providers, googleOffered: googleOffered);
    final shown = [
      for (final method in SignInMethod.values)
        if (linked(method) || offered(method)) method,
    ];

    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.signInMethodsTitle),
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ).clearSystemBar(context),
          children: [
            Text(
              l10n.signInMethodsIntro,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
            const SizedBox(height: TokenSpace.s16),
            switch (methods) {
              AsyncValue(hasValue: true) => _methodsCard(
                shown,
                linked,
                offered,
              ),
              AsyncValue(:final error?) => ErrorMessage(
                ApiProblem.from(error).message(l10n),
              ),
              _ => const Center(
                child: Padding(
                  padding: EdgeInsets.all(TokenSpace.s24),
                  child: CircularProgressIndicator(),
                ),
              ),
            },
            if (_error case final error?) ...[
              const SizedBox(height: TokenSpace.s16),
              ErrorMessage(error),
            ],
          ],
        ),
      ),
    );
  }

  static bool _linked(SignInMethods? methods, SignInMethod method) =>
      switch (method) {
        SignInMethod.google => methods?.google ?? false,
        SignInMethod.apple => methods?.apple ?? false,
        SignInMethod.microsoft => methods?.microsoft ?? false,
      };

  static bool _offered(
    SignInMethod method,
    SignInProviders? providers, {
    required bool googleOffered,
  }) => switch (method) {
    SignInMethod.google => googleOffered,
    SignInMethod.apple => browserProviderAvailable(
      providers,
      BrowserProvider.apple,
    ),
    SignInMethod.microsoft => browserProviderAvailable(
      providers,
      BrowserProvider.microsoft,
    ),
  };

  Widget _methodsCard(
    List<SignInMethod> shown,
    bool Function(SignInMethod) linked,
    bool Function(SignInMethod) offered,
  ) => GlassCard(
    padding: EdgeInsets.zero,
    child: Column(
      children: [
        for (final (index, method) in shown.indexed) ...[
          if (index > 0) const Divider(height: 1),
          _MethodRow(
            method: method,
            linked: linked(method),
            busy: _linking == method,
            onLink: _linking == null && offered(method)
                ? () => _link(method)
                : null,
          ),
        ],
      ],
    ),
  );

  Future<void> _link(SignInMethod method) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    setState(() {
      _linking = method;
      _error = null;
    });
    try {
      await linkSignInMethod(ref, method);
      if (!mounted) return;
      ref.invalidate(signInMethodsProvider);
      messenger.showSnackBar(
        SnackBar(
          content: Text(l10n.signInMethodsLinkedDone(methodName(l10n, method))),
        ),
      );
    } on GoogleSignInFailure catch (failure) {
      if (failure != GoogleSignInFailure.canceled && mounted) {
        setState(() => _error = googleFailureMessage(failure, l10n));
      }
    } on BrowserSignInFailure catch (failure) {
      if (failure != BrowserSignInFailure.canceled && mounted) {
        setState(() => _error = browserFailureMessage(failure, l10n));
      }
    } on Object catch (error) {
      if (mounted) {
        setState(() => _error = ApiProblem.from(error).message(l10n));
      }
    } finally {
      if (mounted) setState(() => _linking = null);
    }
  }
}

/// Links [method] to the account in use: a fresh sign-in with it, sent to
/// the server. On an iPhone, Apple is through Apple's own sheet; elsewhere
/// through the browser (D59). Throws [GoogleSignInFailure],
/// [BrowserSignInFailure] or [ApiProblem].
Future<void> linkSignInMethod(WidgetRef ref, SignInMethod method) async {
  final auth = ref.read(apiProvider).auth;
  Future<void> call(Future<void> Function() send) async {
    try {
      await send();
    } on Object catch (error) {
      throw ApiProblem.from(error);
    }
  }

  switch (method) {
    case SignInMethod.google:
      await ref.read(googleLinkNeededProvider.notifier).link();
    case SignInMethod.apple
        when appleOnThisPhone(ref.read(signInProvidersProvider).value):
      final apple = await ref.read(appleSignInProvider).credential();
      await call(
        () => auth.postAuthAppleLink(
          body: AppleLinkRequest(
            identityToken: apple.identityToken,
            authorizationCode: apple.authorizationCode,
            nonce: apple.nonce,
          ),
        ),
      );
    case SignInMethod.apple || SignInMethod.microsoft:
      final ticket = await ref
          .read(browserSignInProvider)
          .ticket(
            method == SignInMethod.apple
                ? BrowserProvider.apple
                : BrowserProvider.microsoft,
          );
      await call(
        () => auth.postAuthBrowserLink(
          body: BrowserLinkRequest(
            ticket: ticket.ticket,
            verifier: ticket.verifier,
          ),
        ),
      );
  }
}

String methodName(AppLocalizations l10n, SignInMethod method) =>
    switch (method) {
      SignInMethod.google => l10n.signInMethodsGoogle,
      SignInMethod.apple => l10n.signInMethodsApple,
      SignInMethod.microsoft => l10n.signInMethodsMicrosoft,
    };

class _MethodRow extends StatelessWidget {
  const _MethodRow({
    required this.method,
    required this.linked,
    required this.busy,
    required this.onLink,
  });

  final SignInMethod method;
  final bool linked;
  final bool busy;

  /// Null when it can't be linked now.
  final VoidCallback? onLink;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return ListTile(
      leading: switch (method) {
        SignInMethod.google => const Icon(LucideIcons.mail),
        SignInMethod.apple => const ProviderMark(
          BrowserProvider.apple,
          size: 22,
        ),
        SignInMethod.microsoft => const ProviderMark(
          BrowserProvider.microsoft,
          size: 22,
        ),
      },
      title: Text(methodName(l10n, method)),
      subtitle: Text(
        linked ? l10n.signInMethodsLinked : l10n.signInMethodsNotLinked,
      ),
      trailing: linked
          ? const Icon(LucideIcons.circleCheck, color: TokenColors.statusGood)
          : busy
          ? const SizedBox.square(
              dimension: 20,
              child: CircularProgressIndicator(strokeWidth: 2),
            )
          : TextButton(onPressed: onLink, child: Text(l10n.signInMethodsLink)),
    );
  }
}
