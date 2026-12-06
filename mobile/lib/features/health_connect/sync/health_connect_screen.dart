import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../../api/api_problem.dart';
import '../../../api/generated/relentless_api.dart';
import '../../../core/clock.dart';
import '../../../l10n/app_localizations.dart';
import '../../../theme/tokens.g.dart';
import '../../../ui/bottom_insets.dart';
import '../../../ui/error_message.dart';
import '../../../ui/glass_card.dart';
import '../../../ui/gradient_button.dart';
import '../../../ui/screen_background.dart';
import '../../../ui/section_label.dart';
import '../device_hub.dart';
import '../health_connect_gateway.dart';
import 'device_days.dart';
import 'device_override_sheet.dart';
import 'health_sync.dart';
import 'health_sync_controller.dart';
import '../../setup/setup_step.dart';
import '../../setup/setup_watch_card.dart';
import 'health_sync_source.dart';
import 'healthkit_channel.dart';
import 'session_writes.dart';
import 'quiet_types.dart';
import 'quiet_types_card.dart';
import 'sync_types.dart';
import '../../stats/whats_coming_in.dart';
import '../../../ui/slow_load_note.dart';

/// Whether this phone's hub is Apple Health: the same screen, in the iPhone's
/// words (FR-IOS-03).
bool _appleHealth(WidgetRef ref) =>
    ref.watch(deviceHubProvider) == DeviceHub.appleHealth;

final _availabilityProvider =
    FutureProvider.autoDispose<HealthConnectAvailability>(
      (ref) => ref.watch(healthSyncSourceProvider).availability(),
    );

/// Health Connect in Settings: connecting, with each data type and why
/// (FR-DEV-01); then sync status, Sync now, switching types on and off, and
/// disconnecting (FR-DEV-02, FR-DEV-07, FR-DEV-08).
class HealthConnectScreen extends ConsumerWidget {
  const HealthConnectScreen({super.key, this.onboarding = false});

  /// Onboarding's step 6 (SPEC §7.4): no way back, a title that says why,
  /// and Continue or Skip for now at the foot.
  final bool onboarding;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final sync = ref.watch(healthSyncProvider);
    final status = ref.watch(syncStatusProvider);
    final availability = ref.watch(_availabilityProvider);
    final apple = _appleHealth(ref);

    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          automaticallyImplyLeading: false,
          leading: onboarding
              ? null
              : IconButton(
                  icon: const Icon(LucideIcons.chevronLeft),
                  tooltip: MaterialLocalizations.of(context).backButtonTooltip,
                  onPressed: context.pop,
                ),
          title: Text(
            onboarding
                ? l10n.setupDevicesTitle
                : apple
                ? l10n.syncTitleApple
                : l10n.syncTitle,
          ),
        ),
        body: RefreshIndicator(
          onRefresh: () => ref.refresh(syncStatusProvider.future),
          child: ListView(
            padding: const EdgeInsets.fromLTRB(
              TokenLayout.screenPaddingX,
              TokenSpace.s8,
              TokenLayout.screenPaddingX,
              TokenSpace.s28,
            ).clearSystemBar(context),
            children: [
              Text(
                apple ? l10n.syncIntroApple : l10n.syncIntro,
                style: TokenText.body.copyWith(color: TokenColors.textMuted),
              ),
              const SizedBox(height: TokenSpace.s20),
              ..._body(context, ref, l10n, availability, status, sync, apple),
              if (onboarding) ...[
                const SetupWatchCard(),
                const SizedBox(height: TokenSpace.s16),
                Center(
                  child: TextButton(
                    key: const ValueKey('setupDevicesNext'),
                    onPressed: () =>
                        ref.read(setupStepProvider.notifier).devicesDone(),
                    child: Text(
                      sync.connected ? l10n.setupContinue : l10n.profileSkip,
                    ),
                  ),
                ),
              ],
            ],
          ),
        ),
      ),
    );
  }

  /// What the screen holds for Health Connect's (or Apple Health's) state.
  List<Widget> _body(
    BuildContext context,
    WidgetRef ref,
    AppLocalizations l10n,
    AsyncValue<HealthConnectAvailability> availability,
    AsyncValue<SyncStatus> status,
    HealthSyncState sync,
    bool apple,
  ) => switch (availability) {
    AsyncData(value: HealthConnectAvailability.available) => switch (status) {
      AsyncData(:final value) =>
        sync.connected
            ? _connected(context, ref, l10n, sync, value)
            : _notConnected(context, ref, l10n, value),
      AsyncError(:final error) => [
        ErrorMessage(ApiProblem.from(error).message(l10n)),
      ],
      _ => [const LoadingCentre()],
    },
    AsyncData() when apple => [
      GlassCard(child: Text(l10n.syncAppleUnavailable, style: TokenText.body)),
    ],
    AsyncData(:final value) => [
      GlassCard(
        child: Text(
          value == HealthConnectAvailability.needsUpdate
              ? l10n.hcNeedsUpdate
              : l10n.hcNotInstalled,
          style: TokenText.body,
        ),
      ),
      const SizedBox(height: TokenSpace.s16),
      GradientButton(
        label: l10n.hcInstall,
        onPressed: ref.read(healthConnectGatewayProvider).install,
      ),
    ],
    AsyncError() => [
      ErrorMessage(apple ? l10n.syncAppleUnavailable : l10n.syncRunUnavailable),
    ],
    _ => [const LoadingCentre()],
  };

  /// Each type that's on, and why it's wanted, then Connect.
  List<Widget> _notConnected(
    BuildContext context,
    WidgetRef ref,
    AppLocalizations l10n,
    SyncStatus status,
  ) {
    final wanted = _types(status).where((t) => t.$2.enabled == true).toList();
    return [
      SectionLabel(l10n.syncWhatAndWhy),
      const SizedBox(height: TokenSpace.s10),
      GlassCard(
        padding: EdgeInsets.zero,
        child: Column(
          children: [
            for (final (index, (type, _)) in wanted.indexed) ...[
              if (index > 0) const Divider(height: 1),
              ListTile(
                title: Text(type.label(l10n)),
                subtitle: Text(type.why(l10n)),
              ),
            ],
          ],
        ),
      ),
      const SizedBox(height: TokenSpace.s20),
      GradientButton(
        label: l10n.syncConnect,
        busy: ref.watch(healthSyncProvider).running,
        onPressed: () async {
          final ok = await ref.read(healthSyncProvider.notifier).connect([
            for (final (type, _) in wanted) type,
          ]);
          if (!ok && context.mounted) {
            ScaffoldMessenger.of(
              context,
            ).showSnackBar(SnackBar(content: Text(l10n.syncConnectDeclined)));
          }
        },
      ),
    ];
  }

  List<Widget> _connected(
    BuildContext context,
    WidgetRef ref,
    AppLocalizations l10n,
    HealthSyncState sync,
    SyncStatus status,
  ) {
    final now = ref.read(clockProvider)();
    final types = _types(status);
    final quiet = quietGroups(types);
    final ignored = [
      for (final entry in types)
        if (isIgnored(entry.$2)) entry,
    ];
    final lastRun = sync.lastRun;
    return [
      _lastSyncCard(l10n, status, sync, now),
      const SizedBox(height: TokenSpace.s16),
      GradientButton(
        label: l10n.syncNow,
        busy: sync.running,
        onPressed: () => ref.read(healthSyncProvider.notifier).syncNow(),
      ),
      if (sync.running) ...[
        const SizedBox(height: TokenSpace.s12),
        SyncProgressLine(progress: sync.progress),
      ] else if (lastRun != null && lastRun.timings.isNotEmpty) ...[
        const SizedBox(height: TokenSpace.s12),
        SyncTimings(run: lastRun),
      ],
      if (quiet.isNotEmpty) ...[
        const SizedBox(height: TokenSpace.s16),
        QuietTypesCard(groups: quiet),
      ],
      const SizedBox(height: TokenSpace.s24),
      const WhatsComingInCard(),
      const SizedBox(height: TokenSpace.s24),
      const _RecentDays(),
      const SizedBox(height: TokenSpace.s24),
      if (ignored.isNotEmpty) ...[
        IgnoredTypesCard(types: ignored),
        const SizedBox(height: TokenSpace.s24),
      ],
      SectionLabel(l10n.syncTypes),
      const SizedBox(height: TokenSpace.s10),
      GlassCard(
        padding: EdgeInsets.zero,
        child: Column(
          children: [
            for (final (index, (type, s)) in types.indexed) ...[
              if (index > 0) const Divider(height: 1),
              _TypeRow(type: type, status: s, now: now),
            ],
          ],
        ),
      ),
      ..._footer(context, ref, l10n),
    ];
  }

  Widget _lastSyncCard(
    AppLocalizations l10n,
    SyncStatus status,
    HealthSyncState sync,
    DateTime now,
  ) {
    final lastRun = sync.lastRun;
    return GlassCard(
      child: Row(
        children: [
          const Icon(LucideIcons.refreshCw),
          const SizedBox(width: TokenSpace.s12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  status.lastSyncedAt == null
                      ? l10n.syncNeverSynced
                      : l10n.syncLastSynced(
                          _when(status.lastSyncedAt!.toLocal(), now),
                        ),
                  style: TokenText.body,
                ),
                if (lastRun != null && !sync.running) ...[
                  const SizedBox(height: TokenSpace.s4),
                  Text(
                    switch (lastRun.outcome) {
                      SyncOutcome.done when lastRun.todayOnly =>
                        l10n.syncRunTodayDone,
                      SyncOutcome.done => l10n.syncRunDone(
                        lastRun.created,
                        lastRun.updated,
                      ),
                      SyncOutcome.failed => syncFailure(l10n, lastRun),
                      SyncOutcome.unavailable => l10n.syncRunUnavailable,
                    },
                    style: TokenText.caption.copyWith(
                      color: lastRun.outcome == SyncOutcome.done
                          ? TokenColors.textMuted
                          : TokenColors.statusWarning,
                    ),
                  ),
                  if (lastRun.failedTypes.isNotEmpty) ...[
                    const SizedBox(height: TokenSpace.s4),
                    Text(
                      l10n.syncCouldNotRead(
                        [
                          for (final key in lastRun.failedTypes)
                            SyncType.forKey(key)?.label(l10n) ?? key,
                        ].join(', '),
                      ),
                      style: TokenText.caption.copyWith(
                        color: TokenColors.statusWarning,
                      ),
                    ),
                  ],
                ],
              ],
            ),
          ),
        ],
      ),
    );
  }

  List<Widget> _footer(
    BuildContext context,
    WidgetRef ref,
    AppLocalizations l10n,
  ) => [
    if (_appleHealth(ref)) ...[
      const SizedBox(height: TokenSpace.s8),
      Text(
        l10n.syncAppleNoDataHelp,
        style: TokenText.caption.copyWith(color: TokenColors.textMuted),
      ),
    ],
    const SizedBox(height: TokenSpace.s24),
    // INTEGRATION(M10): writing finished sessions to Apple Health
    // (FR-DEV-13) once the iPhone has a writer; hidden until then.
    if (!_appleHealth(ref)) ...[
      const _WriteSessions(),
      const SizedBox(height: TokenSpace.s24),
    ],
    Center(
      child: TextButton.icon(
        onPressed: () => _disconnect(context, ref, l10n),
        icon: const Icon(LucideIcons.unlink, size: 18),
        label: Text(l10n.syncDisconnect),
      ),
    ),
    if (_appleHealth(ref))
      Center(
        child: TextButton.icon(
          onPressed: ref.read(healthKitChannelProvider).openHealthApp,
          icon: const Icon(LucideIcons.externalLink, size: 18),
          label: Text(l10n.syncOpenHealthApp),
        ),
      )
    else
      Center(
        child: TextButton.icon(
          onPressed: ref.read(healthConnectGatewayProvider).openSettings,
          icon: const Icon(LucideIcons.externalLink, size: 18),
          label: Text(l10n.hcOpenSettings),
        ),
      ),
  ];

  Future<void> _disconnect(
    BuildContext context,
    WidgetRef ref,
    AppLocalizations l10n,
  ) async {
    final deleteData = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(l10n.syncDisconnectTitle),
        content: Text(
          _appleHealth(ref)
              ? l10n.syncDisconnectBodyApple
              : l10n.syncDisconnectBody,
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context),
            child: Text(MaterialLocalizations.of(context).cancelButtonLabel),
          ),
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: Text(l10n.syncDisconnectKeep),
          ),
          TextButton(
            style: TextButton.styleFrom(
              foregroundColor: TokenColors.statusError,
            ),
            onPressed: () => Navigator.pop(context, true),
            child: Text(l10n.syncDisconnectDelete),
          ),
        ],
      ),
    );
    if (deleteData == null) return;
    try {
      await ref
          .read(healthSyncProvider.notifier)
          .disconnect(deleteData: deleteData);
      if (context.mounted) {
        ScaffoldMessenger.of(context)
            .showSnackBar(SnackBar(content: Text(l10n.syncDisconnected)));
      }
    } catch (error) {
      if (context.mounted) {
        ScaffoldMessenger.of(context).showSnackBar(
          SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
        );
      }
    }
  }

  /// The registry's types the app can read, in the server's order.
  static List<(SyncType, TypeStatus)> _types(SyncStatus status) => [
    for (final s in status.types)
      if (s.importable == true)
        if (SyncType.forKey(s.key ?? '') case final type?) (type, s),
  ];
}

/// The last week's device figures, with what's in effect after corrections;
/// tap a day to correct it (FR-HIST-04). Corrected days are marked.
class _RecentDays extends ConsumerWidget {
  const _RecentDays();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final days = ref.watch(recentDeviceDaysProvider);
    final number = NumberFormat.decimalPattern();
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        SectionLabel(l10n.syncRecentDays),
        const SizedBox(height: TokenSpace.s4),
        Text(
          l10n.syncRecentDaysHint,
          style: TokenText.caption.copyWith(color: TokenColors.textMuted),
        ),
        const SizedBox(height: TokenSpace.s10),
        switch (days) {
          AsyncData(value: final list) when list.isEmpty => const SizedBox(),
          AsyncData(value: final list) => GlassCard(
            padding: EdgeInsets.zero,
            child: Column(
              children: [
                for (final (index, day) in list.indexed) ...[
                  if (index > 0) const Divider(height: 1),
                  ListTile(
                    title: Text(
                      DateFormat('EEE d MMM').format(DateTime.parse(day.date)),
                    ),
                    subtitle: Text(
                      [
                        if (day.steps.value != null)
                          l10n.syncDaySteps(
                            number.format(day.steps.value!.round()),
                          ),
                        if (day.activeKcal.value != null)
                          l10n.syncDayActive(
                            number.format(day.activeKcal.value!.round()),
                          ),
                        if (day.steps.overridden == true ||
                            day.activeKcal.overridden == true)
                          l10n.syncDayAdjusted,
                      ].join(' · '),
                    ),
                    trailing: Icon(
                      day.steps.overridden == true ||
                              day.activeKcal.overridden == true
                          ? LucideIcons.pencilLine
                          : LucideIcons.chevronRight,
                    ),
                    onTap: () => DeviceOverrideSheet.show(context, day),
                  ),
                ],
              ],
            ),
          ),
          AsyncError(:final error) => ErrorMessage(
            ApiProblem.from(error).message(l10n),
          ),
          _ => const LoadingCentre(),
        },
      ],
    );
  }
}

/// Writing finished sessions to Health Connect (FR-DEV-13): off until turned
/// on, which asks for permission.
class _WriteSessions extends ConsumerWidget {
  const _WriteSessions();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final on = ref.watch(sessionWritesOnProvider);
    return GlassCard(
      padding: EdgeInsets.zero,
      child: SwitchListTile(
        key: const ValueKey('syncWriteSessions'),
        value: on,
        onChanged: (value) async {
          final done = await ref
              .read(sessionWritesOnProvider.notifier)
              .set(value);
          if (!done && context.mounted) {
            ScaffoldMessenger.of(context).showSnackBar(
              SnackBar(content: Text(l10n.syncWriteSessionsDeclined)),
            );
          }
        },
        secondary: const Icon(LucideIcons.dumbbell),
        title: Text(l10n.syncWriteSessions),
        subtitle: Text(l10n.syncWriteSessionsHint),
      ),
    );
  }
}

class _TypeRow extends ConsumerWidget {
  const _TypeRow({required this.type, required this.status, required this.now});

  final SyncType type;
  final TypeStatus status;
  final DateTime now;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final (icon, colour, words) = _state(l10n);
    return SwitchListTile(
      value: status.enabled == true,
      onChanged: (on) async {
        try {
          await ref.read(healthSyncProvider.notifier).setEnabled(type, on);
        } catch (error) {
          if (context.mounted) {
            ScaffoldMessenger.of(context).showSnackBar(
              SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
            );
          }
        }
      },
      secondary: Icon(icon, color: colour),
      title: Text(type.label(l10n)),
      subtitle: Text(_details(l10n, words)),
    );
  }

  /// An icon and words for each state, so colour is never the only signal.
  (IconData, Color, String) _state(AppLocalizations l10n) =>
      switch (status.health) {
        TypeStatusHealth.ok => (
          LucideIcons.circleCheck,
          TokenColors.accentLight,
          l10n.syncHealthOk,
        ),
        TypeStatusHealth.stale when status.ignored == true => (
          LucideIcons.bellOff,
          TokenColors.textMuted,
          l10n.syncHealthIgnored,
        ),
        TypeStatusHealth.stale => (
          LucideIcons.triangleAlert,
          TokenColors.statusWarning,
          l10n.syncHealthStale,
        ),
        TypeStatusHealth.waiting => (
          LucideIcons.circleDashed,
          TokenColors.textMuted,
          l10n.syncHealthWaiting,
        ),
        TypeStatusHealth.error => (
          LucideIcons.circleAlert,
          TokenColors.statusError,
          l10n.syncHealthError(status.lastError ?? ''),
        ),
        TypeStatusHealth.off => (
          LucideIcons.circleMinus,
          TokenColors.textMuted,
          l10n.syncHealthOff,
        ),
        _ => (
          LucideIcons.circleDashed,
          TokenColors.textMuted,
          l10n.syncHealthNoData,
        ),
      };

  String _details(AppLocalizations l10n, String words) {
    final count = status.count;
    return [
      words,
      if (count > 0) l10n.syncCounts(count, status.countLast7Days),
      if (status.lastArrivedAt case final at?)
        l10n.syncLastArrived(_when(at.toLocal(), now)),
      if (lastSource(status)?.name case final name?) l10n.syncFrom(name),
    ].join(' · ');
  }
}

/// "14:05" today, otherwise "28 Nov, 14:05": day first, month in words.
String _when(DateTime at, DateTime now) {
  final sameDay =
      at.year == now.year && at.month == now.month && at.day == now.day;
  return sameDay
      ? DateFormat('HH:mm').format(at)
      : DateFormat('d MMM, HH:mm').format(at);
}

/// What a failed sync was doing and why it stopped, in words.
String syncFailure(AppLocalizations l10n, SyncRun run) {
  final step = run.failedAt;
  if (step == null) return l10n.syncRunFailed;
  return l10n.syncFailedAt(
    switch (step) {
      SyncStep.starting => l10n.syncAtStarting,
      SyncStep.reading => l10n.syncAtReading,
      SyncStep.heartRate => l10n.syncAtHeartRate,
      SyncStep.dailyTotals => l10n.syncAtDailyTotals,
      SyncStep.sending => l10n.syncAtSending,
    },
    switch (run.reason) {
      'timed_out' => l10n.syncWhyTimedOut,
      'offline' => l10n.syncWhyOffline,
      'server' => l10n.syncWhyServer,
      'rate_limited' => l10n.syncWhyRateLimited,
      'not_permitted' => l10n.syncWhyNotPermitted,
      _ => l10n.syncWhyFailed,
    },
  );
}

/// The running sync's step, in words, over a bar that fills as the step's
/// parts are done (or moves on its own when the step has no count).
class SyncProgressLine extends StatelessWidget {
  const SyncProgressLine({super.key, required this.progress});

  final SyncProgress? progress;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final p = progress ?? const SyncProgress(SyncStep.starting);
    final type = p.type?.label(l10n) ?? '';
    final text = switch (p.step) {
      SyncStep.starting => l10n.syncStepStarting,
      SyncStep.reading => l10n.syncStepReading(type, p.done + 1, p.total),
      SyncStep.heartRate => l10n.syncStepHeartRate(p.done + 1, p.total),
      SyncStep.dailyTotals => l10n.syncStepDailyTotals(
        type,
        p.done + 1,
        p.total,
      ),
      SyncStep.sending => l10n.syncStepSending(p.done + 1, p.total),
    };
    return Semantics(
      liveRegion: true,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            text,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: TokenSpace.s8),
          ClipRRect(
            borderRadius: BorderRadius.circular(TokenRadius.chip),
            child: LinearProgressIndicator(
              value: p.fraction,
              minHeight: 4,
              backgroundColor: TokenColors.surfacePill,
              color: TokenColors.accentBlue,
            ),
          ),
        ],
      ),
    );
  }
}

/// How long each part of the last sync took, slowest first, for working out
/// what's slow (and for a screenshot). It shows no health values.
class SyncTimings extends StatelessWidget {
  const SyncTimings({super.key, required this.run});

  final SyncRun run;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final byWhat = <String, (int, Duration, int)>{};
    for (final t in run.timings) {
      final (calls, took, problems) = byWhat[t.what] ?? (0, Duration.zero, 0);
      byWhat[t.what] = (
        calls + 1,
        took + t.took,
        problems + (t.outcome == 'ok' ? 0 : 1),
      );
    }
    final rows = byWhat.entries.toList()
      ..sort((a, b) => b.value.$2.compareTo(a.value.$2));
    String seconds(Duration d) => (d.inMilliseconds / 1000).toStringAsFixed(1);
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    return GlassCard(
      padding: EdgeInsets.zero,
      child: ExpansionTile(
        shape: const Border(),
        collapsedShape: const Border(),
        title: Text(
          l10n.syncTimingsTitle(seconds(run.took)),
          style: TokenText.bodyS,
        ),
        childrenPadding: const EdgeInsets.fromLTRB(
          TokenSpace.s16,
          0,
          TokenSpace.s16,
          TokenSpace.s12,
        ),
        children: [
          for (final MapEntry(key: what, value: (calls, took, problems))
              in rows)
            Padding(
              padding: const EdgeInsets.only(top: TokenSpace.s4),
              child: Row(
                children: [
                  Expanded(
                    child: Text(
                      SyncType.forKey(what)?.label(l10n) ?? what,
                      style: muted,
                    ),
                  ),
                  Text(
                    problems == 0
                        ? l10n.syncTimingsRow(calls, seconds(took))
                        : l10n.syncTimingsRowProblems(
                            calls,
                            seconds(took),
                            problems,
                          ),
                    style: problems == 0
                        ? muted
                        : muted.copyWith(color: TokenColors.statusWarning),
                  ),
                ],
              ),
            ),
        ],
      ),
    );
  }
}
