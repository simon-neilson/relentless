import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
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
import '../../../ui/screen_background.dart';
import '../../../ui/section_label.dart';
import 'own_ai.dart';
import 'own_ai_form.dart';

/// Settings → AI → Your own AI (FR-OWN-11): which AI runs the coach, and
/// connecting, checking, changing or disconnecting the person's own.
class OwnAiScreen extends ConsumerStatefulWidget {
  const OwnAiScreen({super.key});

  @override
  ConsumerState<OwnAiScreen> createState() => _OwnAiScreenState();
}

class _OwnAiScreenState extends ConsumerState<OwnAiScreen> {
  /// Changing a saved connection.
  bool _changing = false;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final status = ref.watch(ownAiStatusProvider);

    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.ownAiTitle),
        ),
        body: switch (status) {
          AsyncData(value: final s) when s.enabled != true => _Message(
            l10n.ownAiUnavailable,
          ),
          AsyncData(value: final s) when s.connection == null || _changing =>
            OwnAiForm(
              status: s,
              onConnected: () {
                setState(() => _changing = false);
                ref.invalidate(ownAiStatusProvider);
                ScaffoldMessenger.of(context)
                    .showSnackBar(SnackBar(content: Text(l10n.ownAiConnected)));
              },
              // Nothing saved: back to Settings, or to the saved connection.
              onCancel: s.connection == null
                  ? context.pop
                  : () => setState(() => _changing = false),
              onCancelTooLate: () {
                setState(() => _changing = false);
                ref.invalidate(ownAiStatusProvider);
                ScaffoldMessenger.of(context).showSnackBar(
                  SnackBar(content: Text(l10n.ownAiCancelTooLate)),
                );
              },
            ),
          AsyncData(value: final s) => _Connected(
            status: s,
            connection: s.connection!,
            onChange: () => setState(() => _changing = true),
          ),
          AsyncError(:final error) => _Message(
            ApiProblem.from(error).message(l10n),
            retry: () => ref.invalidate(ownAiStatusProvider),
          ),
          _ => const Center(child: CircularProgressIndicator()),
        },
      ),
    );
  }
}

class _Message extends StatelessWidget {
  const _Message(this.text, {this.retry});

  final String text;
  final VoidCallback? retry;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return ListView(
      padding: const EdgeInsets.all(TokenLayout.screenPaddingX)
          .clearSystemBar(context),
      children: [
        ErrorMessage(text),
        if (retry != null) ...[
          const SizedBox(height: TokenSpace.s12),
          TextButton(onPressed: retry, child: Text(l10n.tryAgain)),
        ],
      ],
    );
  }
}

/// A saved connection: what runs the coach, what each model can do, what
/// runs where, and Check again, Change and Disconnect.
class _Connected extends ConsumerStatefulWidget {
  const _Connected({
    required this.status,
    required this.connection,
    required this.onChange,
  });

  final OwnAiStatus status;
  final OwnAiStatusConnection connection;
  final VoidCallback onChange;

  @override
  ConsumerState<_Connected> createState() => _ConnectedState();
}

class _ConnectedState extends ConsumerState<_Connected> {
  bool _checking = false;
  bool _disconnecting = false;
  String? _error;

  Future<void> _checkAgain() async {
    final l10n = AppLocalizations.of(context);
    setState(() {
      _checking = true;
      _error = null;
    });
    try {
      await ref.read(apiProvider).ownAi.postAiOwnCheck();
      ref.invalidate(ownAiStatusProvider);
    } on Object catch (error) {
      if (mounted) {
        setState(() => _error = ApiProblem.from(error).message(l10n));
      }
    } finally {
      if (mounted) setState(() => _checking = false);
    }
  }

  Future<void> _disconnect() async {
    final l10n = AppLocalizations.of(context);
    final provider = widget.connection.providerLabel ?? '';
    final sure =
        await showDialog<bool>(
          context: context,
          builder: (context) => AlertDialog(
            title: Text(l10n.ownAiDisconnectTitle(provider)),
            content: Text(l10n.ownAiDisconnectBody),
            actions: [
              TextButton(
                onPressed: () => Navigator.of(context).pop(false),
                child: Text(
                  MaterialLocalizations.of(context).cancelButtonLabel,
                ),
              ),
              TextButton(
                onPressed: () => Navigator.of(context).pop(true),
                child: Text(l10n.ownAiDisconnect),
              ),
            ],
          ),
        ) ??
        false;
    if (!sure || !mounted) return;
    setState(() {
      _disconnecting = true;
      _error = null;
    });
    try {
      await ref.read(apiProvider).ownAi.deleteAiOwn();
      ref.invalidate(ownAiStatusProvider);
    } on Object catch (error) {
      if (mounted) {
        setState(() => _error = ApiProblem.from(error).message(l10n));
      }
    } finally {
      if (mounted) setState(() => _disconnecting = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final c = widget.connection;
    final label = c.providerLabel ?? c.provider ?? '';
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    final readsDocuments =
        (widget.status.providers ?? const [])
            .where((p) => p.id == c.provider)
            .firstOrNull
            ?.documents ??
        false;
    final busy = _checking || _disconnecting;

    return ListView(
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s8,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ).clearSystemBar(context),
      children: [
        SectionLabel(l10n.ownAiRunsNow),
        const SizedBox(height: TokenSpace.s8),
        GlassCard(
          padding: EdgeInsets.zero,
          child: ListTile(
            leading: const Icon(LucideIcons.sparkles),
            title: Text(l10n.ownAiRunsOn(label)),
            subtitle: Text(_lastCalls(l10n, c)),
          ),
        ),
        const SizedBox(height: TokenSpace.s24),
        SectionLabel(l10n.ownAiAbilities),
        const SizedBox(height: TokenSpace.s8),
        GlassCard(
          padding: EdgeInsets.zero,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              for (final (i, tier) in OwnAiTier.values.indexed) ...[
                if (i > 0) const Divider(height: 1),
                _TierAbilities(
                  tier: tier,
                  model: c.models?.model(tier) ?? '',
                  abilities: c.checks?.of(tier),
                ),
              ],
              Padding(
                padding: const EdgeInsets.fromLTRB(
                  TokenSpace.s16,
                  0,
                  TokenSpace.s16,
                  TokenSpace.s12,
                ),
                child: Text(
                  c.checkedAt == null
                      ? l10n.ownAiNeverChecked
                      : l10n.ownAiCheckedAt(_when(c.checkedAt!)),
                  style: muted,
                ),
              ),
            ],
          ),
        ),
        const SizedBox(height: TokenSpace.s8),
        Align(
          alignment: Alignment.centerLeft,
          child: TextButton.icon(
            key: const ValueKey('ownAi.checkAgain'),
            onPressed: busy ? null : _checkAgain,
            icon: _checking
                ? const SizedBox.square(
                    dimension: 16,
                    child: CircularProgressIndicator(strokeWidth: 2),
                  )
                : const Icon(LucideIcons.refreshCw, size: 18),
            label: Text(l10n.ownAiCheckAgain),
          ),
        ),
        const SizedBox(height: TokenSpace.s16),
        SectionLabel(l10n.ownAiWhereTitle),
        const SizedBox(height: TokenSpace.s8),
        GlassCard(
          padding: EdgeInsets.zero,
          child: Column(
            children: [
              for (final (i, (need, features)) in featureGroups(
                l10n,
              ).indexed) ...[
                if (i > 0) const Divider(height: 1),
                ListTile(
                  title: Text(features),
                  subtitle: Text(
                    whereWords(
                      l10n,
                      whereItRuns(
                        need,
                        c,
                        providerReadsDocuments: readsDocuments,
                      ),
                      label,
                    ),
                  ),
                ),
              ],
            ],
          ),
        ),
        const SizedBox(height: TokenSpace.s8),
        Text(
          c.whenUnable == OwnAiConnectionWhenUnable.off
              ? l10n.ownAiWhenUnableOffBody
              : l10n.ownAiWhenUnableRelentlessBody,
          style: muted,
        ),
        if (_error case final error?) ...[
          const SizedBox(height: TokenSpace.s16),
          ErrorMessage(error),
        ],
        const SizedBox(height: TokenSpace.s24),
        GlassCard(
          padding: EdgeInsets.zero,
          child: Column(
            children: [
              ListTile(
                leading: const Icon(LucideIcons.pencil),
                title: Text(l10n.ownAiChange),
                subtitle: Text(l10n.ownAiChangeBody),
                trailing: const Icon(LucideIcons.chevronRight),
                enabled: !busy,
                onTap: widget.onChange,
              ),
              const Divider(height: 1),
              ListTile(
                key: const ValueKey('ownAi.disconnect'),
                leading: const Icon(LucideIcons.unplug),
                title: Text(l10n.ownAiDisconnect),
                subtitle: Text(l10n.ownAiDisconnectHint),
                enabled: !busy,
                onTap: _disconnect,
              ),
            ],
          ),
        ),
      ],
    );
  }

  String _lastCalls(AppLocalizations l10n, OwnAiStatusConnection c) {
    final ok = c.lastOkAt;
    final failed = c.lastFailureAt;
    final key = c.keyLast4 == null ? null : l10n.ownAiKeyEnding(c.keyLast4!);
    final calls = switch ((ok, failed)) {
      (null, null) => l10n.ownAiNoCallsYet,
      (final ok?, final failed?) when failed.isAfter(ok) =>
        l10n.ownAiLastFailed(_when(failed), failureWords(l10n, c.lastFailure)),
      (final ok?, _) => l10n.ownAiLastWorked(_when(ok)),
      (null, final failed?) => l10n.ownAiLastFailed(
        _when(failed),
        failureWords(l10n, c.lastFailure),
      ),
    };
    return key == null ? calls : '$key · $calls';
  }
}

/// Why the last call failed, in words (FR-OWN-05).
String failureWords(
  AppLocalizations l10n,
  OwnAiConnectionLastFailure? reason,
) => switch (reason) {
  OwnAiConnectionLastFailure.keyRefused => l10n.ownAiFailureKey,
  OwnAiConnectionLastFailure.notAllowed => l10n.ownAiFailureNotAllowed,
  OwnAiConnectionLastFailure.unknownModel => l10n.ownAiFailureModel,
  OwnAiConnectionLastFailure.rateLimited => l10n.ownAiFailureBusy,
  OwnAiConnectionLastFailure.timeout => l10n.ownAiFailureTimeout,
  OwnAiConnectionLastFailure.badAddress => l10n.ownAiFailureAddress,
  OwnAiConnectionLastFailure.unavailable => l10n.ownAiFailureUnavailable,
  _ => l10n.ownAiFailureOther,
};

String _when(DateTime at) => DateFormat('d MMM, HH:mm').format(at.toLocal());

/// One tier's model and what its check showed, in words (FR-OWN-03).
class _TierAbilities extends StatelessWidget {
  const _TierAbilities({
    required this.tier,
    required this.model,
    required this.abilities,
  });

  final OwnAiTier tier;
  final String model;
  final OwnAiModelAbilities? abilities;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final a = abilities;
    return Padding(
      padding: const EdgeInsets.all(TokenSpace.s16),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(tierName(l10n, tier), style: TokenText.label),
          const SizedBox(height: TokenSpace.s4),
          Text(model, style: TokenText.body),
          const SizedBox(height: TokenSpace.s8),
          Wrap(
            spacing: TokenSpace.s12,
            runSpacing: TokenSpace.s4,
            children: [
              _Ability(l10n.ownAiCanAnswer, a?.answers ?? false),
              _Ability(l10n.ownAiCanUseData, a?.tools ?? false),
              _Ability(l10n.ownAiCanReadPhotos, a?.images ?? false),
              _Ability(l10n.ownAiCanStructure, a?.structured ?? false),
            ],
          ),
        ],
      ),
    );
  }
}

/// An ability with a tick or a cross, and the words, so colour isn't the
/// only signal.
class _Ability extends StatelessWidget {
  const _Ability(this.name, this.can);

  final String name;
  final bool can;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Semantics(
      label: can ? l10n.ownAiCan(name) : l10n.ownAiCant(name),
      excludeSemantics: true,
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Icon(
            can ? LucideIcons.check : LucideIcons.x,
            size: 16,
            color: can ? TokenColors.statusGood : TokenColors.textMuted,
          ),
          const SizedBox(width: TokenSpace.s4),
          Text(
            name,
            style: TokenText.bodyS.copyWith(
              color: can ? TokenColors.textPrimary : TokenColors.textMuted,
              decoration: can ? null : TextDecoration.lineThrough,
            ),
          ),
        ],
      ),
    );
  }
}
