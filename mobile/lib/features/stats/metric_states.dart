import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/view_cache.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../health_connect/sync/device_data_changed.dart';
import '../health_connect/sync/health_sync_controller.dart';
import '../health_connect/sync/quiet_types.dart';
import '../health_connect/sync/sync_types.dart';
import '../log/day_data.dart';

/// Where each metric comes from, and whether it's arriving (SPEC §4.28): the
/// server works out each metric's state once, and every screen reads it.

/// Bumped when the person ignores a metric or marks one I don't track this,
/// so every list of states reloads.
final metricChoicesChangedProvider =
    NotifierProvider<MetricChoicesChanged, int>(MetricChoicesChanged.new);

class MetricChoicesChanged extends Notifier<int> {
  @override
  int build() => 0;

  void changed() => state++;
}

/// The states of [metrics], joined with commas so the key compares by value.
/// Opens on the copy kept on the phone (NFR-UX-04).
final metricStatesProvider = StreamProvider.autoDispose
    .family<MetricStates, String>((ref, metrics) {
      ref
        ..watch(entriesChangedProvider)
        ..watch(deviceDataChangedProvider)
        ..watch(metricChoicesChangedProvider);
      final client = ref.watch(apiProvider).metricStates;
      return cachedThenFresh(
        ref,
        'metrics.states.$metrics',
        fetch: () => client.getMetricsStates(metrics: metrics.split(',')),
        encode: (value) => value.toJson(),
        decode: (json) => MetricStates.fromJson((json! as Map).cast()),
      );
    }, retry: (_, _) => null);

/// The person's key metrics and what's coming in (FR-MET-05).
final keyMetricsProvider = StreamProvider.autoDispose<MetricStates>((ref) {
  ref
    ..watch(entriesChangedProvider)
    ..watch(deviceDataChangedProvider)
    ..watch(metricChoicesChangedProvider);
  final client = ref.watch(apiProvider).metricStates;
  return cachedThenFresh(
    ref,
    'metrics.key',
    fetch: client.getMetricsKey,
    encode: (value) => value.toJson(),
    decode: (json) => MetricStates.fromJson((json! as Map).cast()),
  );
}, retry: (_, _) => null);

/// The states of [metrics] by metric, or null until they're known. A failed
/// check gives null too, so nothing is hidden because of it.
Map<String, MetricStateView>? statesOf(WidgetRef ref, List<String> metrics) {
  if (metrics.isEmpty) return const {};
  final states = ref.watch(metricStatesProvider(metrics.join(','))).value;
  if (states == null) return null;
  return {
    for (final s in states.states ?? const <MetricStateView>[])
      if (s.metric != null) s.metric!: s,
  };
}

extension MetricStateViewShown on MetricStateView {
  /// Coming in or Late: shown and used. No source and Ignored are hidden.
  bool get shown =>
      state == MetricStateViewState.comingIn ||
      state == MetricStateViewState.late2;

  bool get isLate => state == MetricStateViewState.late2;

  /// A figure outside the metric's plausible range (FR-MET-06).
  bool looksWrong(num? value) =>
      value != null &&
      ((plausibleMin != null && value < plausibleMin!) ||
          (plausibleMax != null && value > plausibleMax!));
}

/// Whether to show [metric], given its state: unknown states show, so a
/// failed check never hides a figure.
bool showMetric(Map<String, MetricStateView>? states, String metric) =>
    states?[metric]?.shown ?? true;

String _day(String? date) =>
    date == null ? '' : DateFormat('d MMM').format(DateTime.parse(date));

/// The hub this phone reads from, as screens name it: Apple Health on an
/// iPhone, Health Connect on Android.
final metricHubProvider = Provider<String>(
  (ref) => defaultTargetPlatform == TargetPlatform.iOS
      ? 'Apple Health'
      : 'Health Connect',
);

/// Where a metric's figures come from, in a line, for its page and its sheet
/// (Simon, 5 Dec 2026): the device or app that sent the newest, the hub, your
/// own logging, or the figures it's worked out from.
String metricSourceLine(
  AppLocalizations l10n,
  MetricStateView view, {
  String hub = 'Health Connect',
  Map<String, String> labels = const {},
}) {
  final from = view.from ?? const <String>[];
  if (from.isNotEmpty) {
    return l10n.metricSourceCalculated(
      [for (final m in from) labels[m] ?? m].join(', '),
    );
  }
  final device = view.lastDevice == null || view.lastDevice!.trim().isEmpty
      ? null
      : deviceName(view.lastDevice!);
  final app = view.lastApp == null || view.lastApp!.trim().isEmpty
      ? null
      : appName(view.lastApp!);
  final logged = view.logged ?? false;
  final fromDevices = (view.types ?? const []).isNotEmpty;
  final who = device ?? app;
  if (fromDevices && who != null) {
    return logged
        ? l10n.metricSourceDeviceOrLogged(who, hub)
        : l10n.metricSourceDevice(who, hub);
  }
  if (fromDevices) {
    return logged
        ? l10n.metricSourceHubOrLogged(hub)
        : l10n.metricSourceHub(hub);
  }
  if (logged) return l10n.metricSourceLogged;
  return l10n.metricSourceRecorded;
}

/// The names of the types that feed [view], as Health Connect lists them.
String metricTypeNames(AppLocalizations l10n, MetricStateView view) => [
  for (final t in view.types ?? const <FeedingType>[])
    SyncType.forKey(t.key ?? '')?.label(l10n) ?? t.key ?? '',
].where((n) => n.isNotEmpty).toSet().join(', ');

/// Why a metric with no source isn't coming in, and how it would
/// (FR-MET-03, FR-MET-05): one line for Needs a source and What's coming in.
String metricNoSourceLine(
  AppLocalizations l10n,
  MetricStateView view, {
  String hub = 'Health Connect',
}) {
  final types = metricTypeNames(l10n, view);
  final logged = view.logged ?? false;
  return switch (view.cause) {
    MetricStateViewCause.ignored => l10n.metricIgnoredLine,
    MetricStateViewCause.switchedOff => l10n.metricSwitchedOffLine(types),
    MetricStateViewCause.notAllowed => l10n.metricAllowLine(types, hub),
    MetricStateViewCause.gone => l10n.metricGoneLine(_day(view.lastOn)),
    MetricStateViewCause.inputs => l10n.metricInputsLine,
    MetricStateViewCause.notInUse => l10n.metricNotInUseLine,
    _ when types.isNotEmpty && logged => l10n.metricNeverDeviceOrLogLine(hub),
    _ when types.isNotEmpty => l10n.metricNeverDeviceLine(hub),
    _ when logged => l10n.metricNeverLoggedLine,
    _ => view.about ?? l10n.metricNeverLoggedLine,
  };
}

/// Where a metric with no source gets one: Health Connect for one a device
/// sends, the Log for one you log, and Health Connect otherwise.
void openMetricSource(GoRouter router, MetricStateView view) {
  if ((view.types ?? const []).isEmpty && (view.logged ?? false)) {
    router.go(AppRoutes.log);
  } else {
    router.push(AppRoutes.healthConnect);
  }
}

/// The one line that says what's wrong with a Late metric (FR-MET-04).
String metricLateLine(
  AppLocalizations l10n,
  MetricStateView view, {
  String hub = 'Health Connect',
}) {
  final name = view.label ?? view.metric ?? '';
  final last = _day(view.lastOn);
  final device = view.lastDevice == null || view.lastDevice!.trim().isEmpty
      ? null
      : deviceName(view.lastDevice!);
  final who =
      device ??
      (view.lastApp == null || view.lastApp!.trim().isEmpty
          ? null
          : appName(view.lastApp!));
  return switch (view.cause) {
    MetricStateViewCause.phoneNotSynced => l10n.metricLatePhone(name),
    MetricStateViewCause.readFailed => l10n.metricLateReadFailed(name, hub),
    MetricStateViewCause.notAllowed => l10n.metricLateNotAllowed(name, hub),
    MetricStateViewCause.notLogged => l10n.metricLateNotLogged(name, last),
    _ when who != null => l10n.metricLateStopped(name, last, who),
    _ => l10n.metricLateSince(name, last),
  };
}

/// The (!) beside a figure that's Late or looks wrong (FR-MET-04). Tapping it
/// opens [onTap], usually [showMetricStateSheet].
class MetricLateBadge extends StatelessWidget {
  const MetricLateBadge({super.key, required this.onTap, this.size = 20});

  final VoidCallback onTap;
  final double size;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Semantics(
      button: true,
      label: l10n.metricLateBadge,
      child: InkResponse(
        onTap: onTap,
        radius: size,
        child: Container(
          width: size,
          height: size,
          alignment: Alignment.center,
          decoration: BoxDecoration(
            shape: BoxShape.circle,
            color: TokenColors.statusBehind.withValues(alpha: 0.16),
            border: Border.all(
              color: TokenColors.statusBehind.withValues(alpha: 0.6),
            ),
          ),
          child: Text(
            '!',
            style: TokenText.caption.copyWith(
              color: TokenColors.statusBehind,
              fontWeight: FontWeight.w800,
              height: 1,
            ),
          ),
        ),
      ),
    );
  }
}

/// What's wrong with a Late metric, or one whose figure looks wrong, and the
/// one fix for it (FR-MET-04, FR-MET-06).
Future<void> showMetricStateSheet(
  BuildContext context,
  MetricStateView view, {
  String hub = 'Health Connect',
  num? wrongValue,
  String? wrongFigure,
}) => showAppSheet<void>(
  context: context,
  isScrollControlled: true,
  builder: (_) => _MetricStateSheet(
    view: view,
    hub: hub,
    wrongValue: wrongValue,
    wrongFigure: wrongFigure,
  ),
);

class _MetricStateSheet extends ConsumerStatefulWidget {
  const _MetricStateSheet({
    required this.view,
    required this.hub,
    this.wrongValue,
    this.wrongFigure,
  });

  final MetricStateView view;
  final String hub;
  final num? wrongValue;
  final String? wrongFigure;

  @override
  ConsumerState<_MetricStateSheet> createState() => _MetricStateSheetState();
}

class _MetricStateSheetState extends ConsumerState<_MetricStateSheet> {
  bool _busy = false;

  MetricStateView get view => widget.view;

  Future<void> _run(Future<void> Function() action) async {
    setState(() => _busy = true);
    try {
      await action();
    } finally {
      if (mounted) {
        setState(() => _busy = false);
        Navigator.of(context).pop();
      }
    }
  }

  List<SyncType> get _types => [
    for (final t in view.types ?? const <FeedingType>[])
      ?SyncType.forKey(t.key ?? ''),
  ];

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final name = view.label ?? view.metric ?? '';
    final wrong = widget.wrongValue != null;
    final connected = ref.watch(healthSyncProvider).connected;
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    final sync = ref.read(healthSyncProvider.notifier);

    final (String label, Future<void> Function())? fix = wrong
        ? (
            l10n.metricSeeWhere,
            () async => context.push(AppRoutes.trendsMetric(view.metric!)),
          )
        : switch (view.cause) {
            MetricStateViewCause.notAllowed when _types.isNotEmpty => (
              l10n.metricAllowIn(widget.hub),
              () => sync.allow(_types),
            ),
            MetricStateViewCause.notLogged => (
              l10n.metricLogIt,
              () async => context.go(AppRoutes.log),
            ),
            _ when !connected && _types.isNotEmpty => (
              l10n.metricOpenHub(widget.hub),
              () async => context.push(AppRoutes.healthConnect),
            ),
            _ when _types.isNotEmpty => (
              l10n.syncNow,
              () async => sync.syncNow(),
            ),
            _ => null,
          };

    return SafeArea(
      child: Padding(
        padding: const EdgeInsets.fromLTRB(
          TokenLayout.screenPaddingX,
          TokenSpace.s16,
          TokenLayout.screenPaddingX,
          0,
        ),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Row(
              children: [
                MetricLateBadge(onTap: () {}, size: 26),
                const SizedBox(width: TokenSpace.s10),
                Expanded(
                  child: Text(
                    wrong
                        ? l10n.metricLooksWrongTitle(name)
                        : l10n.metricLateTitle(name),
                    style: TokenText.title,
                  ),
                ),
              ],
            ),
            const SizedBox(height: TokenSpace.s12),
            Text(
              wrong
                  ? l10n.metricLooksWrongLine(
                      widget.wrongFigure ?? '${widget.wrongValue}',
                      name,
                    )
                  : metricLateLine(l10n, view, hub: widget.hub),
              style: TokenText.body,
            ),
            const SizedBox(height: TokenSpace.s10),
            Text(metricSourceLine(l10n, view, hub: widget.hub), style: muted),
            if (!wrong) ...[
              const SizedBox(height: TokenSpace.s10),
              Text(l10n.metricLateMeans, style: muted),
              if (view.hiddenOn != null) ...[
                const SizedBox(height: TokenSpace.s10),
                Text(
                  l10n.metricLateHiddenOn(_day(view.hiddenOn)),
                  style: muted,
                ),
              ],
            ],
            BottomActionBar(
              padding: const EdgeInsets.only(
                top: TokenSpace.s16,
                bottom: TokenSpace.s12,
              ),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  if (fix != null)
                    FilledButton(
                      key: const ValueKey('metricFix'),
                      onPressed: _busy ? null : () => _run(fix.$2),
                      child: Text(fix.$1),
                    ),
                  if (!wrong) ...[
                    const SizedBox(height: TokenSpace.s8),
                    OutlinedButton(
                      key: const ValueKey('metricIgnore'),
                      onPressed: _busy
                          ? null
                          : () => _run(() async {
                              await ref
                                  .read(apiProvider)
                                  .metricStates
                                  .postMetricsIgnored(
                                    body: IgnoreMetricRequest(
                                      metric: view.metric!,
                                    ),
                                  );
                              ref
                                  .read(metricChoicesChangedProvider.notifier)
                                  .changed();
                            }),
                      child: Text(l10n.metricIgnore),
                    ),
                  ],
                  // INTEGRATION(metrics): Leave it out (FR-MET-06) needs an
                  // override that keeps one reading or day out of goals, the
                  // coach and averages; until then See where it came from
                  // opens its page.
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}
