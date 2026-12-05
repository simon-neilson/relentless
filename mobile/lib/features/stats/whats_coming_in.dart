import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import '../health_connect/sync/health_sync_controller.dart';
import '../health_connect/sync/sync_types.dart';
import 'metric_states.dart';

/// How many of the key metrics have arrived, of those the person tracks
/// (FR-MET-05, FR-ACC-11). Late ones have arrived; I don't track this ones
/// aren't counted.
({int arrived, int total}) keyMetricsCount(MetricStates states) {
  var arrived = 0;
  var total = 0;
  for (final s in states.states ?? const <MetricStateView>[]) {
    if (s.notTracked ?? false) continue;
    total++;
    if (s.shown) arrived++;
  }
  return (arrived: arrived, total: total);
}

/// What's coming in (FR-MET-05, FR-ACC-10): each key metric with a tick, or
/// what's missing and its one fix, and I don't track this. On the Health
/// Connect screen, which setup's Connect step is too.
class WhatsComingInCard extends ConsumerWidget {
  const WhatsComingInCard({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final states = ref.watch(keyMetricsProvider).value;
    final list = states?.states ?? const <MetricStateView>[];
    if (list.isEmpty) return const SizedBox.shrink();
    final count = keyMetricsCount(states!);
    final hub = ref.watch(metricHubProvider);
    return Column(
      key: const ValueKey('whatsComingIn'),
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Row(
          children: [
            Expanded(child: SectionLabel(l10n.whatsComingInTitle)),
            Text(
              l10n.whatsComingInCount(count.arrived, count.total),
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ],
        ),
        const SizedBox(height: TokenSpace.s10),
        GlassCard(
          padding: EdgeInsets.zero,
          child: Column(
            children: [
              for (final (index, view) in list.indexed) ...[
                if (index > 0)
                  const Divider(height: 1, color: TokenColors.borderGlass),
                _KeyMetricRow(view: view, hub: hub),
              ],
            ],
          ),
        ),
        const SizedBox(height: TokenSpace.s8),
        Text(
          l10n.whatsComingInHint(hub),
          style: TokenText.caption.copyWith(color: TokenColors.textMuted),
        ),
      ],
    );
  }
}

class _KeyMetricRow extends ConsumerStatefulWidget {
  const _KeyMetricRow({required this.view, required this.hub});

  final MetricStateView view;
  final String hub;

  @override
  ConsumerState<_KeyMetricRow> createState() => _KeyMetricRowState();
}

class _KeyMetricRowState extends ConsumerState<_KeyMetricRow> {
  bool _busy = false;

  MetricStateView get view => widget.view;

  Future<void> _run(Future<void> Function() action) async {
    setState(() => _busy = true);
    try {
      await action();
      ref.read(metricChoicesChangedProvider.notifier).changed();
    } on Object {
      // The row stays as it was; pulling down tries again.
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _notTracked(bool value) => _run(
    () => ref
        .read(apiProvider)
        .metricStates
        .putMetricsByMetricNotTracked(
          metric: view.metric!,
          body: NotTrackedRequest(notTracked: value),
        ),
  );

  List<SyncType> get _types => [
    for (final t in view.types ?? const <FeedingType>[])
      ?SyncType.forKey(t.key ?? ''),
  ];

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final name = view.label ?? view.metric ?? '';
    final notTracked = view.notTracked ?? false;
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    final sync = ref.read(healthSyncProvider.notifier);
    final router = GoRouter.of(context);

    final (Widget icon, String line) = switch (view.state) {
      _ when notTracked => (
        const Icon(LucideIcons.circleMinus, color: TokenColors.textMuted),
        l10n.whatsComingInNotTracked,
      ),
      MetricStateViewState.comingIn => (
        const Icon(LucideIcons.circleCheck, color: TokenColors.accentLight),
        metricSourceLine(l10n, view, hub: widget.hub),
      ),
      MetricStateViewState.late2 => (
        MetricLateBadge(
          size: 22,
          onTap: () => showMetricStateSheet(context, view, hub: widget.hub),
        ),
        metricLateLine(l10n, view, hub: widget.hub),
      ),
      _ => (
        const Icon(LucideIcons.circleDashed, color: TokenColors.textMuted),
        metricNoSourceLine(l10n, view, hub: widget.hub),
      ),
    };

    // The one fix for one that isn't coming in.
    final (String, Future<void> Function())? fix = notTracked
        ? null
        : switch (view.cause) {
            _ when view.state == MetricStateViewState.comingIn => null,
            MetricStateViewCause.ignored => (
              l10n.whatsComingInStopIgnoring,
              () => ref
                  .read(apiProvider)
                  .metricStates
                  .deleteMetricsIgnoredByMetric(metric: view.metric!),
            ),
            MetricStateViewCause.notAllowed ||
            MetricStateViewCause.switchedOff ||
            MetricStateViewCause.never when _types.isNotEmpty => (
              l10n.metricAllowIn(widget.hub),
              () => sync.allow(_types),
            ),
            MetricStateViewCause.notLogged || MetricStateViewCause.never
                when view.logged ?? false =>
              (l10n.metricLogIt, () async => router.go(AppRoutes.log)),
            _ when _types.isNotEmpty => (l10n.syncNow, () => sync.syncNow()),
            _ => null,
          };

    return Padding(
      key: ValueKey('keyMetric-${view.metric}'),
      padding: const EdgeInsets.fromLTRB(
        TokenSpace.s16,
        TokenSpace.s10,
        TokenSpace.s8,
        TokenSpace.s10,
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SizedBox(width: 24, child: Center(child: icon)),
          const SizedBox(width: TokenSpace.s12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  name,
                  style: TokenText.body.copyWith(
                    color: notTracked ? TokenColors.textMuted : null,
                  ),
                ),
                Text(line, style: muted),
                if (fix != null || view.state != MetricStateViewState.comingIn)
                  Wrap(
                    spacing: TokenSpace.s4,
                    children: [
                      if (fix != null)
                        TextButton(
                          key: ValueKey('keyMetricFix-${view.metric}'),
                          style: TextButton.styleFrom(
                            foregroundColor: TokenColors.accentLight,
                            padding: EdgeInsets.zero,
                            visualDensity: VisualDensity.compact,
                          ),
                          onPressed: _busy ? null : () => _run(fix.$2),
                          child: Text(fix.$1),
                        ),
                      if (view.state != MetricStateViewState.comingIn)
                        TextButton(
                          key: ValueKey('keyMetricNotTracked-${view.metric}'),
                          style: TextButton.styleFrom(
                            foregroundColor: TokenColors.textMuted,
                            padding: const EdgeInsets.symmetric(
                              horizontal: TokenSpace.s8,
                            ),
                            visualDensity: VisualDensity.compact,
                          ),
                          onPressed: _busy
                              ? null
                              : () => _notTracked(!notTracked),
                          child: Text(
                            notTracked
                                ? l10n.whatsComingInTrackIt
                                : l10n.whatsComingInDontTrack,
                          ),
                        ),
                    ],
                  ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
