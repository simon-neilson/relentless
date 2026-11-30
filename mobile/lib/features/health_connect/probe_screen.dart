import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import 'health_connect_gateway.dart';
import 'health_connect_probe.dart';
import 'probe_types.dart';

/// A test screen for M2 (SPEC §4.14, §13). It asks Health Connect for read
/// access to every candidate data type, then lists which ones the phone shares
/// and how far back each goes. Its results set the default data types.
class ProbeScreen extends ConsumerStatefulWidget {
  const ProbeScreen({super.key});

  @override
  ConsumerState<ProbeScreen> createState() => _ProbeScreenState();
}

class _ProbeScreenState extends ConsumerState<ProbeScreen> {
  HealthConnectAvailability? _availability;
  bool? _historyGranted;
  final _results = <ProbeResult>[];
  bool _running = false;
  String? _error;
  DateTime? _ranAt;

  /// How many types this app can already read, checked on opening, so a
  /// return visit doesn't look as if it was never connected.
  int? _granted;

  HealthConnectGateway get _gateway => ref.read(healthConnectGatewayProvider);
  DateTime Function() get _clock => ref.read(clockProvider);

  @override
  void initState() {
    super.initState();
    _checkAvailability();
  }

  Future<void> _checkAvailability() async {
    try {
      final availability = await _gateway.availability();
      if (mounted) setState(() => _availability = availability);
      if (availability == HealthConnectAvailability.available) {
        var granted = 0;
        for (final type in ProbeType.values) {
          if (await _gateway.canRead(type.healthType)) granted++;
        }
        if (mounted) setState(() => _granted = granted);
      }
    } on Object catch (error) {
      if (mounted) setState(() => _error = '$error');
    }
  }

  /// Asks for access, then probes every type.
  Future<void> _run() async {
    setState(() {
      _running = true;
      _error = null;
      _results.clear();
    });
    try {
      await _gateway.requestRead([
        for (final type in ProbeType.values) type.healthType,
      ]);
      if (await _gateway.historyAvailable() &&
          !await _gateway.historyGranted()) {
        await _gateway.requestHistory();
      }
      final historyGranted = await _gateway.historyGranted();
      if (mounted) setState(() => _historyGranted = historyGranted);

      final probe = HealthConnectProbe(_gateway, clock: _clock);
      await for (final result in probe.run()) {
        if (!mounted) return;
        setState(() => _results.add(result));
      }
      _ranAt = _clock();
    } on Object catch (error) {
      if (mounted) setState(() => _error = '$error');
    } finally {
      if (mounted) setState(() => _running = false);
    }
  }

  Future<void> _copy() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    await Clipboard.setData(
      ClipboardData(
        text: HealthConnectProbe.summary(
          _results,
          at: _ranAt ?? _clock(),
          historyGranted: _historyGranted ?? false,
        ),
      ),
    );
    messenger.showSnackBar(SnackBar(content: Text(l10n.hcCopied)));
  }

  int get _sharedCount =>
      _results.where((result) => result.status == ProbeStatus.hasData).length;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final finished = _results.isNotEmpty && !_running;

    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.hcProbeTitle),
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s28,
          ).clearSystemBar(context),
          children: [
            Text(
              l10n.hcProbeIntro,
              style: TokenText.body.copyWith(color: TokenColors.textMuted),
            ),
            const SizedBox(height: TokenSpace.s20),
            ..._actions(l10n, finished: finished),
            if (_error case final error?) ...[
              const SizedBox(height: TokenSpace.s16),
              ErrorMessage(l10n.hcFailed(error)),
            ],
            if (_results.isNotEmpty) ...[
              const SizedBox(height: TokenSpace.s24),
              SectionLabel(
                l10n.hcResults(_sharedCount, ProbeType.values.length),
              ),
              if (_historyGranted case final granted?) ...[
                const SizedBox(height: TokenSpace.s4),
                Text(
                  granted ? l10n.hcHistoryGranted : l10n.hcHistoryNotGranted,
                  style: TokenText.caption.copyWith(
                    color: TokenColors.textMuted,
                  ),
                ),
              ],
              const SizedBox(height: TokenSpace.s10),
              GlassCard(
                padding: EdgeInsets.zero,
                child: Column(
                  children: [
                    for (final (index, result) in _results.indexed) ...[
                      if (index > 0) const Divider(height: 1),
                      _ResultRow(result, now: _clock()),
                    ],
                  ],
                ),
              ),
            ],
          ],
        ),
      ),
    );
  }

  List<Widget> _actions(AppLocalizations l10n, {required bool finished}) {
    return switch (_availability) {
      null when _error == null => [
        const Center(child: CircularProgressIndicator()),
      ],
      null => const [],
      HealthConnectAvailability.notInstalled ||
      HealthConnectAvailability.needsUpdate => [
        GlassCard(
          child: Text(
            _availability == HealthConnectAvailability.needsUpdate
                ? l10n.hcNeedsUpdate
                : l10n.hcNotInstalled,
            style: TokenText.body,
          ),
        ),
        const SizedBox(height: TokenSpace.s16),
        GradientButton(label: l10n.hcInstall, onPressed: _gateway.install),
      ],
      HealthConnectAvailability.available => [
        if ((_granted ?? 0) > 0 && !finished) ...[
          Text(
            l10n.hcAlreadyGranted(_granted!, ProbeType.values.length),
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: TokenSpace.s12),
        ],
        GradientButton(
          label: finished || (_granted ?? 0) > 0 ? l10n.hcRunAgain : l10n.hcRun,
          busy: _running,
          onPressed: _run,
        ),
        const SizedBox(height: TokenSpace.s8),
        Wrap(
          alignment: WrapAlignment.center,
          children: [
            TextButton.icon(
              onPressed: _gateway.openSettings,
              icon: const Icon(LucideIcons.externalLink, size: 18),
              label: Text(l10n.hcOpenSettings),
            ),
            if (finished)
              TextButton.icon(
                onPressed: _copy,
                icon: const Icon(LucideIcons.copy, size: 18),
                label: Text(l10n.hcCopy),
              ),
          ],
        ),
      ],
    };
  }
}

class _ResultRow extends StatelessWidget {
  const _ResultRow(this.result, {required this.now});

  final ProbeResult result;
  final DateTime now;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    // An icon and words for each state, so colour is never the only signal.
    final (icon, colour) = switch (result.status) {
      ProbeStatus.hasData => (LucideIcons.circleCheck, TokenColors.accentLight),
      ProbeStatus.noData => (LucideIcons.circleDashed, TokenColors.textMuted),
      ProbeStatus.notShared => (LucideIcons.circleMinus, TokenColors.textMuted),
      ProbeStatus.failed => (LucideIcons.circleAlert, TokenColors.statusError),
    };
    return ListTile(
      leading: Icon(icon, color: colour),
      title: Text(result.type.label(l10n)),
      subtitle: Text(_details(l10n)),
      trailing: Text(
        result.type.onByDefault ? l10n.hcDefaultOn : l10n.hcDefaultOff,
        style: TokenText.caption.copyWith(color: TokenColors.textMuted),
      ),
    );
  }

  String _details(AppLocalizations l10n) {
    switch (result.status) {
      case ProbeStatus.notShared:
        return l10n.hcNotShared;
      case ProbeStatus.noData:
        return l10n.hcNoData;
      case ProbeStatus.failed:
        return l10n.hcFailed(result.error ?? '');
      case ProbeStatus.hasData:
        // Day first, month in words: unambiguous wherever you are.
        final date = DateFormat('d MMM yyyy');
        return [
          l10n.hcSince(
            date.format(result.oldest!),
            now.difference(result.oldest!).inDays,
          ),
          l10n.hcLatest(date.format(result.newest!)),
          l10n.hcLastWeek(result.lastWeek),
          if (result.sources.isNotEmpty)
            (result.sources.toList()..sort()).join(', '),
        ].join('\n');
    }
  }
}
