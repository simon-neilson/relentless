import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/section_label.dart';
import '../stats/metric_states.dart';
import '../train/session_kinds_providers.dart';
import '../trends/trends_data.dart';
import 'metric_tiles.dart';

/// The list Add a metric opens (FR-TRD-09, FR-MET-03): every metric not on
/// the card yet that has a source, by group, and the rest under Needs a
/// source with how to connect it. Picking one closes it with that metric;
/// picking one that needs a source opens where to connect it.
class AddMetricSheet extends ConsumerWidget {
  const AddMetricSheet({super.key, required this.chosen});

  /// The metrics already on the card, left out of the list.
  final List<String> chosen;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final types = ref.watch(measurementTypesProvider).value ?? const [];
    final sessions = ref.watch(sessionCatalogProvider).value;
    final candidates = [
      for (final m in todayMetricCatalog(l10n, types, sessions: sessions))
        if (!chosen.contains(m.metric)) m,
    ];
    // Which have a source; if that can't be checked, all of them are listed
    // as having one, so a failed check never buries one.
    final states = _statesOf(
      ref.watch(
        metricStatesProvider([for (final m in candidates) m.metric].join(',')),
      ),
    );
    final ready = candidates.isEmpty || states != null;
    final picker = _MetricPicker(
      context: context,
      l10n: l10n,
      states: states,
      hub: ref.watch(metricHubProvider),
    );

    return ConstrainedBox(
      constraints: BoxConstraints(
        maxHeight: MediaQuery.sizeOf(context).height * 0.8,
      ),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(
              TokenLayout.screenPaddingX,
              TokenSpace.s16,
              TokenLayout.screenPaddingX,
              0,
            ),
            child: Text(l10n.addMetricTitle, style: TokenText.displayM),
          ),
          if (!ready)
            const Padding(
              padding: EdgeInsets.all(TokenSpace.s24),
              child: Center(child: CircularProgressIndicator()),
            )
          else
            Flexible(
              child: ListView(
                key: const ValueKey('addMetricList'),
                shrinkWrap: true,
                padding: const EdgeInsets.fromLTRB(
                  TokenLayout.screenPaddingX,
                  0,
                  TokenLayout.screenPaddingX,
                  TokenSpace.s16,
                ),
                children: picker.children(candidates),
              ),
            ),
        ],
      ),
    );
  }

  /// Each candidate's state by metric, none when the check failed, or null
  /// while it runs.
  static Map<String, MetricStateView>? _statesOf(
    AsyncValue<MetricStates> checked,
  ) => switch (checked) {
    AsyncValue(:final value?) => {
      for (final s in value.states ?? const <MetricStateView>[])
        if (s.metric != null) s.metric!: s,
    },
    AsyncError() => const <String, MetricStateView>{},
    _ => null,
  };
}

/// The rows of Add a metric: those with a source by group, then those that
/// need one.
class _MetricPicker {
  const _MetricPicker({
    required this.context,
    required this.l10n,
    required this.states,
    required this.hub,
  });

  final BuildContext context;
  final AppLocalizations l10n;
  final Map<String, MetricStateView>? states;
  final String hub;

  bool _hasSource(TodayMetric m) => states?[m.metric]?.shown ?? true;

  List<Widget> children(List<TodayMetric> candidates) {
    final children = <Widget>[];
    for (final group in MetricGroup.values) {
      final inGroup = [
        for (final m in candidates)
          if (m.group == group && _hasSource(m)) m,
      ];
      if (inGroup.isEmpty) continue;
      children
        ..add(const SizedBox(height: TokenSpace.s12))
        ..add(SectionLabel(metricGroupName(l10n, group)))
        ..addAll([for (final m in inGroup) _row(m)]);
    }
    final needing = [
      for (final m in candidates)
        if (!_hasSource(m)) m,
    ];
    if (needing.isNotEmpty) {
      children
        ..add(const SizedBox(height: TokenSpace.s16))
        ..add(SectionLabel(l10n.addMetricNeedsSource))
        ..addAll([for (final m in needing) _row(m)]);
    }
    if (candidates.isEmpty) {
      children.add(
        Padding(
          padding: const EdgeInsets.only(top: TokenSpace.s12),
          child: Text(
            l10n.addMetricNone,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
        ),
      );
    }
    return children;
  }

  Widget _row(TodayMetric m) {
    final state = states?[m.metric];
    if (state != null && !state.shown) return _needsSource(m, state);
    return ListTile(
      key: ValueKey('pickMetric-${m.metric}'),
      contentPadding: EdgeInsets.zero,
      title: Text(m.label, style: TokenText.body),
      trailing: const Icon(
        LucideIcons.plus,
        size: 18,
        color: TokenColors.accentLight,
      ),
      onTap: () => Navigator.of(context).pop(m.metric),
    );
  }

  Widget _needsSource(TodayMetric m, MetricStateView state) => ListTile(
    key: ValueKey('pickMetric-${m.metric}'),
    contentPadding: EdgeInsets.zero,
    title: Text(
      m.label,
      style: TokenText.body.copyWith(color: TokenColors.textMuted),
    ),
    subtitle: Text(
      metricNoSourceLine(l10n, state, hub: hub),
      style: TokenText.caption.copyWith(color: TokenColors.textMuted),
    ),
    trailing: const Icon(
      LucideIcons.plugZap,
      size: 18,
      color: TokenColors.textMuted,
    ),
    onTap: () {
      final router = GoRouter.of(context);
      Navigator.of(context).pop();
      openMetricSource(router, state);
    },
  );
}
