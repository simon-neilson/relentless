import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../../api/api_problem.dart';
import '../../../api/api_providers.dart';
import '../../../api/generated/relentless_api.dart';
import '../../../l10n/app_localizations.dart';
import '../../../theme/tokens.g.dart';
import '../../../ui/bottom_insets.dart';
import '../../../ui/error_message.dart';
import '../../../ui/glass_card.dart';
import '../../../ui/gradient_button.dart';
import '../../../ui/section_label.dart';
import '../../train/training_ids.dart';
import 'own_ai.dart';

/// Connecting your own AI, or changing it (FR-OWN-11): choose a provider,
/// paste the key (or the address and an optional key), name the three
/// models, choose what happens to what it can't do, consent, then test and
/// connect. Nothing is saved until the models pass the check (FR-OWN-03).
class OwnAiForm extends ConsumerStatefulWidget {
  const OwnAiForm({
    super.key,
    required this.status,
    required this.onConnected,
    required this.onCancel,
    required this.onCancelTooLate,
  });

  final OwnAiStatus status;

  /// Called once the connection is saved.
  final VoidCallback onConnected;

  /// Cancel, at any step: nothing is saved. While the check runs, it stops
  /// the attempt first.
  final VoidCallback onCancel;

  /// Cancel came after the check had passed and saved the connection.
  final VoidCallback onCancelTooLate;

  @override
  ConsumerState<OwnAiForm> createState() => _OwnAiFormState();
}

class _OwnAiFormState extends ConsumerState<OwnAiForm> {
  final _key = TextEditingController();
  final _address = TextEditingController();
  final _models = {
    for (final tier in OwnAiTier.values) tier: TextEditingController(),
  };

  String? _providerId;
  OwnAiConnectRequestWhenUnable _whenUnable =
      OwnAiConnectRequestWhenUnable.relentless;
  bool _agreed = false;
  bool _busy = false;
  bool _cancelling = false;

  /// The attempt running, so Cancel can stop it; null once it's cancelled.
  String? _attempt;
  bool _listing = false;
  String? _error;

  /// The provider's model list for the key given, once fetched.
  List<String>? _listed;

  OwnAiStatusConnection? get _saved => widget.status.connection;

  List<OwnAiProvider> get _providers => widget.status.providers ?? const [];

  OwnAiProvider? get _provider =>
      _providers.where((p) => p.id == _providerId).firstOrNull;

  /// The saved key still applies: same provider, and one was saved.
  bool get _keepsSavedKey =>
      _saved != null &&
      _saved!.provider == _providerId &&
      _saved!.keyLast4 != null;

  @override
  void initState() {
    super.initState();
    final saved = _saved;
    if (saved != null) {
      _providerId = saved.provider;
      _address.text = saved.baseUrl ?? '';
      for (final tier in OwnAiTier.values) {
        _models[tier]!.text = saved.models?.model(tier) ?? '';
      }
      if (saved.whenUnable == OwnAiConnectionWhenUnable.off) {
        _whenUnable = OwnAiConnectRequestWhenUnable.off;
      }
    }
    for (final c in [_key, _address, ..._models.values]) {
      c.addListener(_changed);
    }
  }

  void _changed() => setState(() => _error = null);

  @override
  void dispose() {
    for (final c in [_key, _address, ..._models.values]) {
      c.dispose();
    }
    super.dispose();
  }

  void _choose(OwnAiProvider provider) {
    if (provider.id == _providerId) return;
    setState(() {
      _providerId = provider.id;
      _listed = null;
      _error = null;
      // A new provider is a new consent (FR-OWN-08).
      _agreed = false;
      _key.clear();
      _address.clear();
      for (final tier in OwnAiTier.values) {
        _models[tier]!.text = provider.suggested?.model(tier) ?? '';
      }
    });
  }

  bool get _ready {
    final p = _provider;
    if (p == null || !_agreed || _busy) return false;
    if (p.needsAddress == true && _address.text.trim().isEmpty) return false;
    if (p.keyRequired == true && _key.text.trim().isEmpty && !_keepsSavedKey) {
      return false;
    }
    return _models.values.every((c) => c.text.trim().isNotEmpty);
  }

  String? get _keyOrNull {
    final key = _key.text.trim();
    return key.isEmpty ? null : key;
  }

  String? get _addressOrNull {
    final address = _address.text.trim();
    return _provider?.needsAddress == true && address.isNotEmpty
        ? address
        : null;
  }

  Future<void> _connect() async {
    final l10n = AppLocalizations.of(context);
    final attempt = TrainingIds.next();
    setState(() {
      _attempt = attempt;
      _busy = true;
      _error = null;
    });
    try {
      await ref
          .read(apiProvider)
          .ownAi
          .putAiOwn(
            body: OwnAiConnectRequest(
              provider: _providerId!,
              baseUrl: _addressOrNull,
              apiKey: _keyOrNull,
              models: OwnAiModels(
                quick: _models[OwnAiTier.quick]!.text.trim(),
                everyday: _models[OwnAiTier.everyday]!.text.trim(),
                strongest: _models[OwnAiTier.strongest]!.text.trim(),
              ),
              whenUnable: _whenUnable,
              consentVersion: widget.status.consentVersion ?? 1,
              attemptId: attempt,
            ),
          );
      if (_attempt != attempt) return;
      _key.clear();
      if (mounted) widget.onConnected();
    } on Object catch (error) {
      if (mounted && _attempt == attempt) {
        setState(() => _error = ApiProblem.from(error).message(l10n));
      }
    } finally {
      if (mounted && _attempt == attempt) {
        setState(() {
          _attempt = null;
          _busy = false;
        });
      }
    }
  }

  /// Cancel at any step. While the check runs, the attempt is stopped first,
  /// so it never saves; if it had saved already, the connection is shown.
  Future<void> _cancel() async {
    final attempt = _attempt;
    if (attempt == null) {
      widget.onCancel();
      return;
    }
    final l10n = AppLocalizations.of(context);
    setState(() {
      _attempt = null;
      _cancelling = true;
    });
    try {
      await ref
          .read(apiProvider)
          .ownAi
          .postAiOwnAttemptsByAttemptIdCancel(attemptId: attempt);
      if (mounted) widget.onCancel();
    } on Object catch (error) {
      if (!mounted) return;
      final problem = ApiProblem.from(error);
      if (problem.status == 409) {
        widget.onCancelTooLate();
        return;
      }
      setState(() {
        _attempt = attempt;
        _error = problem.message(l10n);
      });
    } finally {
      if (mounted) setState(() => _cancelling = false);
    }
  }

  /// The provider's models for the key given, to pick from (FR-OWN-02).
  Future<void> _pick(OwnAiTier tier) async {
    final l10n = AppLocalizations.of(context);
    var listed = _listed;
    if (listed == null) {
      setState(() => _listing = true);
      try {
        listed =
            (await ref
                    .read(apiProvider)
                    .ownAi
                    .postAiOwnModels(
                      body: OwnAiModelsRequest(
                        provider: _providerId!,
                        baseUrl: _addressOrNull,
                        apiKey: _keyOrNull,
                      ),
                    ))
                .models ??
            const [];
        if (!mounted) return;
        setState(() => _listed = listed);
      } on Object catch (error) {
        if (mounted) {
          setState(() => _error = ApiProblem.from(error).message(l10n));
        }
        return;
      } finally {
        if (mounted) setState(() => _listing = false);
      }
    }
    if (!mounted) return;
    if (listed.isEmpty) {
      setState(() => _error = l10n.ownAiNoModelList);
      return;
    }
    final current = _models[tier]!.text.trim();
    final chosen = await showAppSheet<String>(
      context: context,
      isScrollControlled: true,
      builder: (context) => ListView(
        shrinkWrap: true,
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(
              TokenSpace.s20,
              TokenSpace.s16,
              TokenSpace.s20,
              TokenSpace.s8,
            ),
            child: Text(
              l10n.ownAiPickModel(tierName(l10n, tier)),
              style: TokenText.title,
            ),
          ),
          for (final model in listed!)
            ListTile(
              title: Text(model),
              selected: model == current,
              trailing: model == current
                  ? const Icon(
                      LucideIcons.check,
                      color: TokenColors.accentLight,
                    )
                  : null,
              onTap: () => Navigator.of(context).pop(model),
            ),
        ],
      ),
    );
    if (chosen != null) _models[tier]!.text = chosen;
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final provider = _provider;
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    final saved = _saved;

    return ListView(
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s8,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ).clearSystemBar(context),
      children: [
        Text(l10n.ownAiIntro, style: muted),
        const SizedBox(height: TokenSpace.s24),
        SectionLabel(l10n.ownAiStepProvider),
        const SizedBox(height: TokenSpace.s8),
        GlassCard(
          padding: EdgeInsets.zero,
          child: Column(
            children: [
              for (final (i, p) in _providers.indexed) ...[
                if (i > 0) const Divider(height: 1),
                ListTile(
                  key: ValueKey('ownAi.provider.${p.id}'),
                  title: Text(p.label ?? p.id ?? ''),
                  subtitle: Text(
                    p.needsAddress == true
                        ? l10n.ownAiSelfHostedHint
                        : l10n.ownAiFamily(p.family ?? ''),
                  ),
                  selected: p.id == _providerId,
                  trailing: p.id == _providerId
                      ? const Icon(
                          LucideIcons.check,
                          color: TokenColors.accentLight,
                        )
                      : null,
                  onTap: () => _choose(p),
                ),
              ],
            ],
          ),
        ),
        if (provider != null) ...[
          const SizedBox(height: TokenSpace.s24),
          SectionLabel(
            provider.needsAddress == true
                ? l10n.ownAiStepAddress
                : l10n.ownAiStepKey,
          ),
          const SizedBox(height: TokenSpace.s8),
          GlassCard(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                if (provider.needsAddress == true) ...[
                  TextField(
                    key: const ValueKey('ownAi.address'),
                    controller: _address,
                    keyboardType: TextInputType.url,
                    autocorrect: false,
                    decoration: InputDecoration(
                      labelText: l10n.ownAiAddress,
                      hintText: 'https://',
                    ),
                  ),
                  const SizedBox(height: TokenSpace.s8),
                  Text(l10n.ownAiAddressHint, style: muted),
                  const SizedBox(height: TokenSpace.s16),
                ],
                TextField(
                  key: const ValueKey('ownAi.key'),
                  controller: _key,
                  obscureText: true,
                  autocorrect: false,
                  enableSuggestions: false,
                  decoration: InputDecoration(
                    labelText: provider.keyRequired == true
                        ? l10n.ownAiKey
                        : l10n.ownAiKeyOptional,
                    helperText: _keepsSavedKey
                        ? l10n.ownAiKeyKeep(saved!.keyLast4!)
                        : null,
                    helperMaxLines: 2,
                  ),
                ),
                const SizedBox(height: TokenSpace.s8),
                Text(l10n.ownAiKeySafe, style: muted),
                if (provider.keyUrl case final url?) ...[
                  const SizedBox(height: TokenSpace.s8),
                  _KeyUrl(url: url),
                ],
              ],
            ),
          ),
          const SizedBox(height: TokenSpace.s24),
          SectionLabel(l10n.ownAiStepModels),
          const SizedBox(height: TokenSpace.s8),
          GlassCard(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(l10n.ownAiModelsIntro, style: muted),
                for (final tier in OwnAiTier.values) ...[
                  const SizedBox(height: TokenSpace.s12),
                  TextField(
                    key: ValueKey('ownAi.model.${tier.name}'),
                    controller: _models[tier],
                    autocorrect: false,
                    decoration: InputDecoration(
                      labelText: tierName(l10n, tier),
                      helperText: tierUse(l10n, tier),
                      helperMaxLines: 2,
                      suffixIcon: IconButton(
                        tooltip: l10n.ownAiChooseModel,
                        icon: _listing
                            ? const SizedBox.square(
                                dimension: 18,
                                child: CircularProgressIndicator(
                                  strokeWidth: 2,
                                ),
                              )
                            : const Icon(LucideIcons.list),
                        onPressed: _listing || _busy ? null : () => _pick(tier),
                      ),
                    ),
                  ),
                ],
              ],
            ),
          ),
          const SizedBox(height: TokenSpace.s24),
          SectionLabel(l10n.ownAiStepWhenUnable),
          const SizedBox(height: TokenSpace.s8),
          GlassCard(
            padding: EdgeInsets.zero,
            child: RadioGroup<OwnAiConnectRequestWhenUnable>(
              groupValue: _whenUnable,
              onChanged: (value) {
                if (value != null) setState(() => _whenUnable = value);
              },
              child: Column(
                children: [
                  RadioListTile<OwnAiConnectRequestWhenUnable>(
                    value: OwnAiConnectRequestWhenUnable.relentless,
                    title: Text(l10n.ownAiWhenUnableRelentless),
                    subtitle: Text(l10n.ownAiWhenUnableRelentlessBody),
                  ),
                  const Divider(height: 1),
                  RadioListTile<OwnAiConnectRequestWhenUnable>(
                    value: OwnAiConnectRequestWhenUnable.off,
                    title: Text(l10n.ownAiWhenUnableOff),
                    subtitle: Text(l10n.ownAiWhenUnableOffBody),
                  ),
                ],
              ),
            ),
          ),
          const SizedBox(height: TokenSpace.s24),
          SectionLabel(l10n.ownAiStepConsent),
          const SizedBox(height: TokenSpace.s8),
          GlassCard(
            padding: EdgeInsets.zero,
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Padding(
                  padding: const EdgeInsets.fromLTRB(
                    TokenSpace.s16,
                    TokenSpace.s16,
                    TokenSpace.s16,
                    0,
                  ),
                  child: Text(
                    l10n.ownAiConsentBody(provider.label ?? ''),
                    style: TokenText.bodyS,
                  ),
                ),
                CheckboxListTile(
                  key: const ValueKey('ownAi.agree'),
                  value: _agreed,
                  onChanged: (on) => setState(() => _agreed = on ?? false),
                  title: Text(l10n.ownAiConsentAgree(provider.label ?? '')),
                  controlAffinity: ListTileControlAffinity.leading,
                ),
              ],
            ),
          ),
          if (_error case final error?) ...[
            const SizedBox(height: TokenSpace.s16),
            ErrorMessage(error),
          ],
          const SizedBox(height: TokenSpace.s24),
          if (_busy) ...[
            Text(l10n.ownAiChecking, style: muted, textAlign: TextAlign.center),
            const SizedBox(height: TokenSpace.s12),
          ],
          GradientButton(
            label: l10n.ownAiTestAndConnect,
            busy: _busy,
            onPressed: _ready ? _connect : null,
          ),
        ],
        const SizedBox(height: TokenSpace.s8),
        Center(
          child: TextButton(
            key: const ValueKey('ownAi.cancel'),
            onPressed: _cancelling ? null : _cancel,
            child: Text(MaterialLocalizations.of(context).cancelButtonLabel),
          ),
        ),
      ],
    );
  }
}

/// Where to make a key, with a copy button: the app opens no browser.
class _KeyUrl extends StatelessWidget {
  const _KeyUrl({required this.url});

  final String url;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Row(
      children: [
        Expanded(
          child: Text(
            l10n.ownAiKeyWhere(url),
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
        ),
        IconButton(
          tooltip: l10n.ownAiCopyAddress,
          icon: const Icon(LucideIcons.copy, size: 18),
          onPressed: () async {
            await Clipboard.setData(ClipboardData(text: url));
            if (!context.mounted) return;
            ScaffoldMessenger.of(context)
                .showSnackBar(SnackBar(content: Text(l10n.ownAiCopied)));
          },
        ),
      ],
    );
  }
}
