import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../lock/device_auth.dart';
import 'key_unlock.dart';
import 'passkeys.dart';

/// Whether this phone can make a passkey.
final _passkeysAvailableProvider = FutureProvider.autoDispose<bool>(
  (ref) => ref.watch(passkeysProvider).available(),
);

/// The id of this phone's copy, to mark it in the list.
final _thisCopyProvider = FutureProvider.autoDispose<String?>(
  (ref) => ref.watch(keyUnlockerProvider).thisCopyId(),
);

/// Settings → Your key (SPEC §4.23): who can unlock the account's data, every
/// copy of its key, approving a new device, a new recovery code, and going
/// Private or back to Standard (FR-KEY-02, FR-KEY-03, FR-KEY-05, FR-KEY-09).
class YourKeyScreen extends ConsumerStatefulWidget {
  const YourKeyScreen({super.key});

  @override
  ConsumerState<YourKeyScreen> createState() => _YourKeyScreenState();
}

class _YourKeyScreenState extends ConsumerState<YourKeyScreen> {
  bool _busy = false;

  KeyUnlocker get _keys => ref.read(keyUnlockerProvider);

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final status = ref.watch(keyStatusProvider);
    final thisCopy = ref.watch(_thisCopyProvider).value;
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.keyTitle),
        ),
        body: RefreshIndicator(
          onRefresh: () => ref.refresh(keyStatusProvider.future),
          child: ListView(
            padding: const EdgeInsets.fromLTRB(
              TokenLayout.screenPaddingX,
              TokenSpace.s8,
              TokenLayout.screenPaddingX,
              TokenSpace.s24,
            ).clearSystemBar(context),
            children: switch (status) {
              AsyncValue(:final value?) => _content(l10n, value, thisCopy),
              AsyncValue(:final error?) => [
                ErrorMessage(ApiProblem.from(error).message(l10n)),
              ],
              _ => const [
                Center(
                  child: Padding(
                    padding: EdgeInsets.all(TokenSpace.s24),
                    child: CircularProgressIndicator(),
                  ),
                ),
              ],
            },
          ),
        ),
      ),
    );
  }

  List<Widget> _content(
    AppLocalizations l10n,
    KeyStatusResponse status,
    String? thisCopy,
  ) {
    final private = status.custody == KeyStatusResponseCustody.private;
    final copies = status.copies ?? const <KeyCopyView>[];
    return [
      _custody(l10n, private: private),
      const SizedBox(height: TokenSpace.s24),
      SectionLabel(l10n.keyCopies),
      const SizedBox(height: TokenSpace.s8),
      GlassCard(
        padding: EdgeInsets.zero,
        child: Column(
          children: [
            for (final (index, copy) in copies.indexed) ...[
              if (index > 0) const Divider(height: 1),
              _CopyRow(
                copy: copy,
                thisPhone: copy.id != null && copy.id == thisCopy,
                busy: _busy,
                onRemove: () => _remove(copy),
              ),
            ],
          ],
        ),
      ),
      const SizedBox(height: TokenSpace.s24),
      _tools(l10n, private: private),
      const SizedBox(height: TokenSpace.s24),
      if (!private && status.privateOffered == true)
        GradientButton(
          label: l10n.keyGoPrivate,
          busy: _busy,
          onPressed: _goPrivate,
        ),
      if (private)
        OutlinedButton(
          onPressed: _busy ? null : _goStandard,
          child: Text(l10n.keyGoStandard),
        ),
    ];
  }

  /// Which custody the key is in, and what that means.
  static Widget _custody(AppLocalizations l10n, {required bool private}) =>
      GlassCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                Icon(
                  private ? LucideIcons.shieldCheck : LucideIcons.shield,
                  color: TokenColors.accentLight,
                ),
                const SizedBox(width: TokenSpace.s12),
                Text(
                  private ? l10n.keyPrivate : l10n.keyStandard,
                  style: TokenText.title,
                ),
              ],
            ),
            const SizedBox(height: TokenSpace.s8),
            Text(
              private ? l10n.keyPrivateBody : l10n.keyStandardBody,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
          ],
        ),
      );

  /// Approving a device, adding a passkey and a new recovery code.
  Widget _tools(AppLocalizations l10n, {required bool private}) => GlassCard(
    padding: EdgeInsets.zero,
    child: Column(
      children: [
        if (private) ...[
          ListTile(
            leading: const Icon(LucideIcons.smartphoneNfc),
            title: Text(l10n.keyApproveDevice),
            subtitle: Text(l10n.keyApproveDeviceSubtitle),
            enabled: !_busy,
            onTap: _approveDevice,
          ),
          const Divider(height: 1),
        ],
        if (ref.watch(_passkeysAvailableProvider).value ?? false) ...[
          ListTile(
            leading: const Icon(LucideIcons.keyRound),
            title: Text(l10n.keyAddPasskey),
            subtitle: Text(l10n.keyAddPasskeySubtitle),
            enabled: !_busy,
            onTap: _addPasskey,
          ),
          const Divider(height: 1),
        ],
        ListTile(
          leading: const Icon(LucideIcons.fileKey),
          title: Text(l10n.keyNewRecovery),
          subtitle: Text(l10n.keyNewRecoverySubtitle),
          enabled: !_busy,
          onTap: _newRecoveryCode,
        ),
      ],
    ),
  );

  /// Runs [work] with the buttons waiting, then reloads the copies. A
  /// failure shows as a message.
  Future<void> _run(Future<void> Function() work) async {
    final messenger = ScaffoldMessenger.of(context);
    final l10n = AppLocalizations.of(context);
    setState(() => _busy = true);
    try {
      await work();
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    } finally {
      if (mounted) {
        setState(() => _busy = false);
        ref.invalidate(keyStatusProvider);
        ref.invalidate(_thisCopyProvider);
      }
    }
  }

  /// The phone's biometric or screen lock, before custody changes
  /// (FR-KEY-02). A phone with neither goes ahead.
  Future<bool> _confirmItsYou() async {
    final auth = ref.read(deviceAuthProvider);
    if (!await auth.isAvailable()) return true;
    if (!mounted) return false;
    return auth.authenticate(AppLocalizations.of(context).keyAuthReason);
  }

  Future<bool> _ask(String title, String body, String yes) async {
    final sure = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(title),
        content: SingleChildScrollView(child: Text(body)),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(false),
            child: Text(MaterialLocalizations.of(context).cancelButtonLabel),
          ),
          TextButton(
            onPressed: () => Navigator.of(context).pop(true),
            child: Text(yes),
          ),
        ],
      ),
    );
    return sure == true;
  }

  Future<void> _remove(KeyCopyView copy) async {
    final l10n = AppLocalizations.of(context);
    if (!await _ask(
      l10n.keyRemoveTitle(_copyName(l10n, copy)),
      l10n.keyRemoveBody,
      l10n.keyRemove,
    )) {
      return;
    }
    await _run(() => _keys.remove(copy.id!));
  }

  Future<void> _approveDevice() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final code = await showDialog<String>(
      context: context,
      builder: (_) => const _ApproveDialog(),
    );
    if (code == null) return;
    await _run(() async {
      final approved = await _keys.approve(code);
      messenger.showSnackBar(
        SnackBar(
          content: Text(approved ? l10n.keyApproved : l10n.keyApproveNoMatch),
        ),
      );
    });
  }

  Future<void> _addPasskey() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    await _run(() async {
      try {
        await _keys.addPasskey();
        messenger.showSnackBar(SnackBar(content: Text(l10n.keyPasskeyAdded)));
      } on PasskeyCancelled {
        // Closed the prompt: nothing to say.
      } on NoPrf {
        messenger.showSnackBar(SnackBar(content: Text(l10n.keyPasskeyNoPrf)));
      }
    });
  }

  Future<void> _newRecoveryCode() async {
    final l10n = AppLocalizations.of(context);
    if (!await _ask(
      l10n.keyNewRecoveryTitle,
      l10n.keyNewRecoveryBody,
      l10n.keyNewRecoveryMake,
    )) {
      return;
    }
    await _run(() async {
      final code = await _keys.newRecoveryCode();
      if (!mounted) return;
      await showDialog<bool>(
        context: context,
        barrierDismissible: false,
        builder: (_) => _RecoveryCodeDialog(code: code, checkBack: false),
      );
    });
  }

  /// Turning on Private (FR-KEY-02, FR-KEY-09): what it costs first, then the
  /// biometric, this phone's own copy, a recovery code with four of its
  /// characters typed back, and only then Relentless's copy is erased.
  Future<void> _goPrivate() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    if (!await _ask(
      l10n.keyGoPrivateTitle,
      l10n.keyGoPrivateBody,
      l10n.keyContinue,
    )) {
      return;
    }
    if (!await _confirmItsYou()) return;
    await _run(() async {
      if (!await _keys.hasCopy()) await _keys.addThisDevice();
      final code = await _keys.newRecoveryCode();
      if (!mounted) return;
      final saved = await showDialog<bool>(
        context: context,
        barrierDismissible: false,
        builder: (_) => _RecoveryCodeDialog(code: code, checkBack: true),
      );
      if (saved != true) return;
      await _keys.goPrivate();
      messenger.showSnackBar(SnackBar(content: Text(l10n.keyNowPrivate)));
    });
  }

  Future<void> _goStandard() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    if (!await _ask(
      l10n.keyGoStandardTitle,
      l10n.keyStandardBody,
      l10n.keyGoStandard,
    )) {
      return;
    }
    if (!await _confirmItsYou()) return;
    await _run(() async {
      await _keys.goStandard();
      messenger.showSnackBar(SnackBar(content: Text(l10n.keyNowStandard)));
    });
  }
}

String _copyName(AppLocalizations l10n, KeyCopyView copy) =>
    switch (copy.kind) {
      KeyCopyViewKind.kms => l10n.keyCopyRelentless,
      KeyCopyViewKind.recovery => l10n.keyCopyRecovery,
      KeyCopyViewKind.passkey => copy.label ?? l10n.keyCopyPasskey,
      _ => copy.label ?? l10n.keyCopyDevice,
    };

class _CopyRow extends StatelessWidget {
  const _CopyRow({
    required this.copy,
    required this.thisPhone,
    required this.busy,
    required this.onRemove,
  });

  final KeyCopyView copy;
  final bool thisPhone;
  final bool busy;
  final VoidCallback onRemove;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final name = _copyName(l10n, copy);
    final format = DateFormat('d MMM yyyy');
    final line = [
      if (copy.createdAt case final at?)
        l10n.keyCopyAdded(format.format(at.toLocal())),
      if (copy.lastUsedAt case final at?)
        l10n.keyCopyUsed(format.format(at.toLocal())),
    ].join(' · ');
    return ListTile(
      leading: Icon(switch (copy.kind) {
        KeyCopyViewKind.kms => LucideIcons.server,
        KeyCopyViewKind.recovery => LucideIcons.fileKey,
        KeyCopyViewKind.passkey => LucideIcons.keyRound,
        _ => LucideIcons.smartphone,
      }),
      title: Text(name),
      subtitle: line.isEmpty ? null : Text(line),
      trailing: switch ((copy.kind, thisPhone)) {
        // Relentless's own copy goes only by going Private.
        (KeyCopyViewKind.kms, _) => null,
        (_, true) => Text(
          l10n.devicesThisOne,
          style: TokenText.bodyS.copyWith(color: TokenColors.statusGood),
        ),
        _ => TextButton(
          onPressed: busy ? null : onRemove,
          child: Text(
            l10n.keyRemove,
            semanticsLabel: l10n.keyRemoveTitle(name),
          ),
        ),
      },
    );
  }
}

/// Asks for the six digits a new device shows (FR-KEY-05).
class _ApproveDialog extends StatefulWidget {
  const _ApproveDialog();

  @override
  State<_ApproveDialog> createState() => _ApproveDialogState();
}

class _ApproveDialogState extends State<_ApproveDialog> {
  final _code = TextEditingController();

  @override
  void dispose() {
    _code.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return AlertDialog(
      title: Text(l10n.keyApproveDevice),
      content: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(l10n.keyApproveDeviceBody),
          const SizedBox(height: TokenSpace.s12),
          TextField(
            controller: _code,
            autofocus: true,
            keyboardType: TextInputType.number,
            maxLength: 6,
            inputFormatters: [FilteringTextInputFormatter.digitsOnly],
            decoration: InputDecoration(labelText: l10n.keyApproveCode),
            onChanged: (_) => setState(() {}),
          ),
        ],
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.of(context).pop(),
          child: Text(MaterialLocalizations.of(context).cancelButtonLabel),
        ),
        TextButton(
          onPressed: _code.text.length == 6
              ? () => Navigator.of(context).pop(_code.text)
              : null,
          child: Text(l10n.keyApprove),
        ),
      ],
    );
  }
}

/// A new recovery code, shown once (FR-KEY-03). Before going Private it asks
/// for its last four characters back, so it was really kept.
class _RecoveryCodeDialog extends StatefulWidget {
  const _RecoveryCodeDialog({required this.code, required this.checkBack});

  final String code;
  final bool checkBack;

  @override
  State<_RecoveryCodeDialog> createState() => _RecoveryCodeDialogState();
}

class _RecoveryCodeDialogState extends State<_RecoveryCodeDialog> {
  final _back = TextEditingController();

  @override
  void dispose() {
    _back.dispose();
    super.dispose();
  }

  bool get _matches {
    final plain = widget.code.replaceAll(RegExp('[^A-Za-z0-9]'), '');
    return _back.text.trim().toUpperCase() ==
        plain.substring(plain.length - 4).toUpperCase();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return AlertDialog(
      title: Text(l10n.keyRecoveryTitle),
      content: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(l10n.keyRecoveryBody),
            const SizedBox(height: TokenSpace.s16),
            SelectableText(
              widget.code,
              style: TokenText.title.copyWith(letterSpacing: 1.5),
            ),
            Align(
              alignment: AlignmentDirectional.centerStart,
              child: TextButton.icon(
                onPressed: () =>
                    Clipboard.setData(ClipboardData(text: widget.code)),
                icon: const Icon(LucideIcons.copy, size: 18),
                label: Text(l10n.keyRecoveryCopy),
              ),
            ),
            if (widget.checkBack) ...[
              const SizedBox(height: TokenSpace.s8),
              TextField(
                controller: _back,
                autocorrect: false,
                enableSuggestions: false,
                maxLength: 4,
                textCapitalization: TextCapitalization.characters,
                decoration: InputDecoration(
                  labelText: l10n.keyRecoveryCheckBack,
                ),
                onChanged: (_) => setState(() {}),
              ),
            ],
          ],
        ),
      ),
      actions: [
        if (widget.checkBack)
          TextButton(
            onPressed: () => Navigator.of(context).pop(false),
            child: Text(MaterialLocalizations.of(context).cancelButtonLabel),
          ),
        TextButton(
          onPressed: !widget.checkBack || _matches
              ? () => Navigator.of(context).pop(true)
              : null,
          child: Text(widget.checkBack ? l10n.keyGoPrivate : l10n.keySaved),
        ),
      ],
    );
  }
}
