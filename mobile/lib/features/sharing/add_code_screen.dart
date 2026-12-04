import 'package:flutter/services.dart';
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
import '../../ui/screen_background.dart';
import 'sharing_choices.dart';
import 'scan_code_screen.dart';
import 'sharing_data.dart';

/// Add a code (FR-SHR-02, FR-SHR-03): enter a manager's code, see who is
/// asking and for what, then share or not. Nothing is shared, and the manager
/// is told nothing, until the person taps Share.
///
/// INTEGRATION(sharing): opening a code's link straight into this screen
/// waits for app links on the phone; the link opens the web for now.
class AddCodeScreen extends ConsumerStatefulWidget {
  const AddCodeScreen({super.key, this.code});

  /// A code to look up straight away.
  final String? code;

  @override
  ConsumerState<AddCodeScreen> createState() => _AddCodeScreenState();
}

class _AddCodeScreenState extends ConsumerState<AddCodeScreen> {
  late final _code = TextEditingController(text: widget.code ?? '');
  SharingPreview? _preview;
  Set<String> _chosen = {};
  bool _body = false;
  bool _busy = false;
  String? _problem;

  @override
  void initState() {
    super.initState();
    if ((widget.code ?? '').isNotEmpty) _look();
  }

  @override
  void dispose() {
    _code.dispose();
    super.dispose();
  }

  Future<void> _look() async {
    final code = tidyCode(_code.text);
    if (code.isEmpty) return;
    setState(() {
      _busy = true;
      _problem = null;
    });
    try {
      final preview = await ref
          .read(apiProvider)
          .sharing
          .postMeSharesPreview(body: SharingCodeRequest(code: code));
      if (!mounted) return;
      setState(() {
        _busy = false;
        _preview = preview;
        _chosen = {
          for (final c in preview.categories ?? const <SharingChoice>[])
            if (c.asked == true) ?c.id,
        };
        _body = preview.bodyAsked ?? false;
      });
    } on Object catch (error) {
      if (!mounted) return;
      setState(() {
        _busy = false;
        _problem = ApiProblem.from(error).message(AppLocalizations.of(context));
      });
    }
  }

  Future<void> _share() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    setState(() {
      _busy = true;
      _problem = null;
    });
    try {
      await ref
          .read(apiProvider)
          .sharing
          .postMeShares(
            body: SharingCreateRequest(
              code: tidyCode(_code.text),
              categoryIds: [..._chosen],
              body: _body,
            ),
          );
      ref.invalidate(sharingProvider);
      if (!mounted) return;
      messenger.showSnackBar(
        SnackBar(
          content: Text(
            l10n.sharingShared(_preview?.manager?.displayName ?? ''),
          ),
        ),
      );
      context.pop();
    } on Object catch (error) {
      if (!mounted) return;
      setState(() {
        _busy = false;
        _problem = ApiProblem.from(error).message(l10n);
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final preview = _preview;
    final asking = preview != null && preview.existingShareId == null;
    final nothing = _chosen.isEmpty && !_body;

    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.sharingAddCode),
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ),
          children: [
            if (preview == null) ..._enter(l10n),
            if (preview != null && !asking) ...[
              Text(
                l10n.sharingAlready(preview.manager?.displayName ?? ''),
                style: TokenText.body,
              ),
            ],
            if (asking) ..._ask(l10n, preview),
            if (_problem != null) ...[
              const SizedBox(height: TokenSpace.s12),
              ErrorMessage(_problem!),
            ],
          ],
        ),
        bottomNavigationBar: BottomActionBar(
          child: switch ((preview, asking)) {
            (null, _) => FilledButton(
              onPressed: _busy || tidyCode(_code.text).isEmpty ? null : _look,
              child: Text(l10n.sharingNext),
            ),
            (_, false) => FilledButton(
              onPressed: context.pop,
              child: Text(l10n.sharingDone),
            ),
            _ => Row(
              children: [
                Expanded(
                  child: OutlinedButton(
                    onPressed: _busy ? null : context.pop,
                    child: Text(l10n.sharingNotNow),
                  ),
                ),
                const SizedBox(width: TokenSpace.s12),
                Expanded(
                  child: FilledButton(
                    onPressed: _busy || nothing ? null : _share,
                    child: Text(l10n.sharingShare),
                  ),
                ),
              ],
            ),
          },
        ),
      ),
    );
  }

  List<Widget> _enter(AppLocalizations l10n) => [
    Text(
      l10n.sharingEnterAbout,
      style: TokenText.body.copyWith(color: TokenColors.textMuted),
    ),
    const SizedBox(height: TokenSpace.s16),
    TextField(
      controller: _code,
      autofocus: (widget.code ?? '').isEmpty,
      autocorrect: false,
      enableSuggestions: false,
      textCapitalization: TextCapitalization.characters,
      maxLength: 20,
      inputFormatters: [
        TextInputFormatter.withFunction(
          (_, value) => value.copyWith(text: value.text.toUpperCase()),
        ),
      ],
      decoration: InputDecoration(
        labelText: l10n.sharingCodeLabel,
        hintText: 'ABCD-EFGH-JKLM',
      ),
      onChanged: (_) => setState(() => _problem = null),
      onSubmitted: (_) => _look(),
    ),
    const SizedBox(height: TokenSpace.s8),
    OutlinedButton.icon(
      icon: const Icon(LucideIcons.scanLine),
      label: Text(l10n.sharingScan),
      onPressed: _busy ? null : _scan,
    ),
  ];

  /// Scans their QR, then looks the code up as if it were typed.
  Future<void> _scan() async {
    final code = await Navigator.of(
      context,
    ).push<String>(MaterialPageRoute(builder: (_) => const ScanCodeScreen()));
    if (code == null || !mounted) return;
    _code.text = code;
    await _look();
  }

  List<Widget> _ask(AppLocalizations l10n, SharingPreview preview) {
    final manager = preview.manager;
    final who = [
      manager?.displayName ?? '',
      if (manager?.title case final title? when title.isNotEmpty) title,
    ].join(' · ');
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    return [
      Text(l10n.sharingAsks(who), style: TokenText.title),
      const SizedBox(height: TokenSpace.s16),
      SharingChoices(
        areas: [
          for (final c in preview.categories ?? const <SharingChoice>[])
            if (c.id != null) (id: c.id!, name: c.name ?? '', icon: c.icon),
        ],
        chosen: _chosen,
        body: _body,
        onToggle: (id) => setState(() => _chosen = toggled(_chosen, id)),
        onBody: (on) => setState(() => _body = on),
      ),
      if ((preview.askedNotRecorded ?? const []).isNotEmpty) ...[
        const SizedBox(height: TokenSpace.s12),
        Text(
          l10n.sharingNotRecorded(preview.askedNotRecorded!.join(', ')),
          style: muted,
        ),
      ],
      const SizedBox(height: TokenSpace.s16),
      Text(l10n.sharingNeverShared, style: TokenText.bodyS),
    ];
  }
}
