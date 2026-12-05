import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/brand_mark.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/screen_background.dart';
import '../auth/session.dart';
import 'device_key.dart';
import 'key_unlock.dart';
import 'passkeys.dart';

/// Covers the app while a Private account's data is locked on this phone
/// (FR-KEY-04), until the phone has a copy of the key of its own (FR-KEY-05).
/// Whatever was open stays underneath and loads again once unlocked.
class KeyLockGate extends ConsumerWidget {
  const KeyLockGate({super.key, required this.child});

  final Widget child;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final covered =
        ref.watch(keyLockProvider) &&
        ref.watch(sessionProvider) == SessionStatus.signedIn;
    return Stack(
      children: [
        ExcludeSemantics(excluding: covered, child: child),
        if (covered)
          // A navigator of its own, so the screen's fields and dialogs work
          // over the app's.
          Positioned.fill(
            child: Navigator(
              onGenerateRoute: (_) => MaterialPageRoute<void>(
                builder: (_) => const UnlockKeyScreen(),
              ),
            ),
          ),
      ],
    );
  }
}

enum _Step { choose, approving, expired, recovery }

/// Whether to offer a passkey first on the unlock screen.
final _offersPasskeyProvider = FutureProvider.autoDispose<bool>((ref) async {
  try {
    return await ref.watch(keyUnlockerProvider).offersPasskey();
  } on Object {
    return false;
  }
});

/// The ways to unlock a new phone, in the spec's order (FR-KEY-05): a passkey
/// when the account has one, approving from another device, or the recovery
/// code.
class UnlockKeyScreen extends ConsumerStatefulWidget {
  const UnlockKeyScreen({super.key});

  /// How often the phone asks whether it was approved.
  static const pollEvery = Duration(seconds: 3);

  @override
  ConsumerState<UnlockKeyScreen> createState() => _UnlockKeyScreenState();
}

class _UnlockKeyScreenState extends ConsumerState<UnlockKeyScreen> {
  var _step = _Step.choose;
  PendingApproval? _pending;
  Timer? _poll;
  bool _busy = false;
  String? _error;
  final _code = TextEditingController();

  @override
  void dispose() {
    _poll?.cancel();
    _code.dispose();
    super.dispose();
  }

  KeyUnlocker get _unlocker => ref.read(keyUnlockerProvider);

  Future<void> _startApproval() async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final pending = await _unlocker.startApproval();
      if (!mounted) return;
      _poll?.cancel();
      _poll = Timer.periodic(UnlockKeyScreen.pollEvery, (_) => _collect());
      setState(() {
        _pending = pending;
        _step = _Step.approving;
      });
    } on Object catch (error) {
      if (mounted) setState(() => _error = _message(error));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _collect() async {
    final pending = _pending;
    if (pending == null) return;
    try {
      final outcome = await _unlocker.collect(pending);
      if (!mounted) return;
      if (outcome != ApprovalOutcome.waiting) _poll?.cancel();
      if (outcome == ApprovalOutcome.expired) {
        setState(() => _step = _Step.expired);
      }
    } on Object {
      // Asked again at the next tick: the phone may be offline for a moment.
    }
  }

  Future<void> _usePasskey() async {
    final l10n = AppLocalizations.of(context);
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await _unlocker.unlockWithPasskey();
    } on PasskeyCancelled {
      // Closed the prompt: the choices stay.
    } on NoMatchingPasskey {
      if (mounted) setState(() => _error = l10n.keyPasskeyNoMatch);
    } on NoPrf {
      if (mounted) setState(() => _error = l10n.keyPasskeyCantUnlock);
    } on Object catch (error) {
      if (mounted) {
        setState(
          () => _error = ApiProblem.from(error).status == 423
              ? l10n.keyPasskeyCantUnlock
              : _message(error),
        );
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _useRecoveryCode() async {
    final code = _code.text.trim();
    if (code.isEmpty) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await _unlocker.unlockWithRecoveryCode(code);
    } on NoRecoveryCode {
      if (mounted) {
        setState(() => _error = AppLocalizations.of(context).keyNoRecovery);
      }
    } on Object catch (error) {
      if (mounted) {
        final l10n = AppLocalizations.of(context);
        setState(
          () => _error = ApiProblem.from(error).status == 423
              ? l10n.keyRecoveryWrong
              : _message(error),
        );
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  String _message(Object error) =>
      ApiProblem.from(error).message(AppLocalizations.of(context));

  void _back() {
    _poll?.cancel();
    setState(() {
      _step = _Step.choose;
      _pending = null;
      _error = null;
    });
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        body: SafeArea(
          bottom: false,
          child: ListView(
            padding: const EdgeInsets.fromLTRB(
              TokenLayout.screenPaddingX,
              TokenSpace.s28,
              TokenLayout.screenPaddingX,
              TokenSpace.s24,
            ).clearSystemBar(context),
            children: [
              const Center(
                child: SizedBox.square(
                  dimension: 112,
                  child: Stack(
                    alignment: Alignment.center,
                    children: [
                      BrandRing(),
                      Icon(
                        LucideIcons.keyRound,
                        size: 36,
                        color: TokenColors.textPrimary,
                      ),
                    ],
                  ),
                ),
              ),
              const SizedBox(height: TokenSpace.s24),
              Semantics(
                header: true,
                child: Text(
                  l10n.keyUnlockTitle,
                  style: TokenText.displayM,
                  textAlign: TextAlign.center,
                ),
              ),
              const SizedBox(height: TokenSpace.s12),
              Text(
                l10n.keyUnlockBody,
                style: TokenText.body.copyWith(color: TokenColors.textMuted),
                textAlign: TextAlign.center,
              ),
              const SizedBox(height: TokenSpace.s28),
              ...switch (_step) {
                _Step.choose => _choose(l10n),
                _Step.approving => _approving(l10n),
                _Step.expired => _expired(l10n),
                _Step.recovery => _recovery(l10n),
              },
              if (_error != null) ...[
                const SizedBox(height: TokenSpace.s16),
                ErrorMessage(_error!),
              ],
            ],
          ),
        ),
      ),
    );
  }

  List<Widget> _choose(AppLocalizations l10n) => [
    if (ref.watch(_offersPasskeyProvider).value ?? false) ...[
      GradientButton(
        label: l10n.keyUsePasskey,
        busy: _busy,
        onPressed: _usePasskey,
      ),
      const SizedBox(height: TokenSpace.s12),
      OutlinedButton(
        onPressed: _busy ? null : _startApproval,
        child: Text(l10n.keyApproveFromOther),
      ),
    ] else
      GradientButton(
        label: l10n.keyApproveFromOther,
        busy: _busy,
        onPressed: _startApproval,
      ),
    const SizedBox(height: TokenSpace.s12),
    OutlinedButton(
      onPressed: _busy
          ? null
          : () => setState(() {
              _step = _Step.recovery;
              _error = null;
            }),
      child: Text(l10n.keyEnterRecovery),
    ),
    const SizedBox(height: TokenSpace.s24),
    Center(
      child: TextButton(
        onPressed: () => ref.read(sessionProvider.notifier).signOut(),
        child: Text(l10n.signOut),
      ),
    ),
  ];

  List<Widget> _approving(AppLocalizations l10n) => [
    GlassCard(
      child: Column(
        children: [
          Text(
            _pending!.code,
            style: TokenText.displayL.copyWith(letterSpacing: 8),
            semanticsLabel: _pending!.code.split('').join(' '),
          ),
          const SizedBox(height: TokenSpace.s12),
          Text(
            l10n.keyApproveHow,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            textAlign: TextAlign.center,
          ),
          const SizedBox(height: TokenSpace.s16),
          Row(
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              const SizedBox.square(
                dimension: 16,
                child: CircularProgressIndicator(strokeWidth: 2),
              ),
              const SizedBox(width: TokenSpace.s8),
              Text(l10n.keyApproveWaiting, style: TokenText.bodyS),
            ],
          ),
        ],
      ),
    ),
    const SizedBox(height: TokenSpace.s16),
    Center(
      child: TextButton(
        onPressed: _back,
        child: Text(MaterialLocalizations.of(context).cancelButtonLabel),
      ),
    ),
  ];

  List<Widget> _expired(AppLocalizations l10n) => [
    ErrorMessage(l10n.keyApproveExpired),
    const SizedBox(height: TokenSpace.s16),
    GradientButton(
      label: l10n.keyApproveAgain,
      busy: _busy,
      onPressed: _startApproval,
    ),
    const SizedBox(height: TokenSpace.s12),
    Center(
      child: TextButton(
        onPressed: _back,
        child: Text(MaterialLocalizations.of(context).backButtonTooltip),
      ),
    ),
  ];

  List<Widget> _recovery(AppLocalizations l10n) => [
    TextField(
      controller: _code,
      autofocus: true,
      autocorrect: false,
      enableSuggestions: false,
      textCapitalization: TextCapitalization.characters,
      inputFormatters: [
        FilteringTextInputFormatter.allow(RegExp('[A-Za-z0-9 -]')),
      ],
      decoration: InputDecoration(
        labelText: l10n.keyRecoveryField,
        hintText: 'XXXX-XXXX-…',
      ),
      onSubmitted: (_) => _useRecoveryCode(),
    ),
    const SizedBox(height: TokenSpace.s16),
    GradientButton(
      label: l10n.keyUnlock,
      busy: _busy,
      onPressed: _useRecoveryCode,
    ),
    const SizedBox(height: TokenSpace.s12),
    Center(
      child: TextButton(
        onPressed: _busy ? null : _back,
        child: Text(MaterialLocalizations.of(context).backButtonTooltip),
      ),
    ),
  ];
}
