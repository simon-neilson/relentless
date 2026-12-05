import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../../api/generated/relentless_api.dart';
import '../../../l10n/app_localizations.dart';
import '../../../routing/app_routes.dart';
import '../../../theme/tokens.g.dart';
import '../../../ui/bottom_insets.dart';
import '../../../ui/glass_card.dart';
import '../../../ui/screen_background.dart';
import '../../../ui/section_label.dart';
import '../../auth/session.dart';
import '../../health_connect/health_connect_gateway.dart';
import '../../health_connect/sync/health_sync_controller.dart';
import '../../health_connect/sync/quiet_types.dart';
import '../../health_connect/sync/quiet_types_card.dart';
import '../advanced_tools.dart';
import 'connection_health.dart';
import '../../health_connect/device_hub.dart';

part 'connection_health_rows.dart';

/// A row's status, in words with an icon (DESIGN `StatusChip`).
enum HealthStatus { working, slow, attention, down, off, offline, unknown }

/// The one thing a row can do about what it found.
enum HealthAction {
  connect,
  setUp,
  openUsage,
  reviewConsent,
  syncNow,
  seeWhich,
  signIn,

  /// Ignore the quiet data types until they're back (FR-DEV-07).
  ignoreQuiet,

  /// Stop warning that Health Connect can't read in the background.
  dontWarn,

  /// Warn about it again.
  warnAgain,

  /// Open Your own AI (FR-OWN-05).
  openOwnAi,
}

/// One row of the screen (DESIGN `HealthRow`).
class HealthLine {
  const HealthLine({
    required this.icon,
    required this.name,
    required this.status,
    required this.meaning,
    this.todo,
    this.action,
    this.secondAction,
  });

  final IconData icon;
  final String name;
  final HealthStatus status;

  /// What it means for you.
  final String meaning;

  /// What to do, when something's wrong.
  final String? todo;
  final HealthAction? action;

  /// A second, lesser thing to do, beside [action].
  final HealthAction? secondAction;
}

/// Settings → Connection health (FR-SET-05): whether the app can do its job
/// right now, service by service, in plain English.
class ConnectionHealthScreen extends ConsumerStatefulWidget {
  const ConnectionHealthScreen({super.key});

  @override
  ConsumerState<ConnectionHealthScreen> createState() =>
      _ConnectionHealthScreenState();
}

class _ConnectionHealthScreenState
    extends ConsumerState<ConnectionHealthScreen> {
  @override
  void initState() {
    super.initState();
    // The check runs as the screen opens.
    Future.microtask(() => ref.read(connectionHealthProvider.notifier).check());
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final health = ref.watch(connectionHealthProvider);
    final report = health.report;
    final sections = report == null
        ? null
        : healthSections(
            l10n,
            report,
            now: DateTime.now(),
            advanced: ref.watch(advancedToolsProvider),
            deviceData: ref.watch(deviceHubProvider) != null,
            appleHealth: ref.watch(deviceHubProvider) == DeviceHub.appleHealth,
          );

    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.healthTitle),
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ).clearSystemBar(context),
          children: [
            _Hero(
              running: health.running,
              report: report,
              summary: sections == null
                  ? null
                  : overallStatus(report!, sections),
            ),
            if (sections != null)
              for (final (label, lines) in sections) ...[
                const SizedBox(height: TokenSpace.s24),
                SectionLabel(label),
                const SizedBox(height: TokenSpace.s8),
                GlassCard(
                  padding: EdgeInsets.zero,
                  child: Column(
                    children: [
                      for (final (index, line) in lines.indexed) ...[
                        if (index > 0)
                          const Divider(
                            height: 1,
                            color: TokenColors.borderGlass,
                          ),
                        _HealthRow(line: line, onAction: _act),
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

  Future<void> _act(HealthAction action) async {
    switch (action) {
      case HealthAction.connect || HealthAction.setUp || HealthAction.seeWhich:
        await context.push(AppRoutes.healthConnect);
      case HealthAction.openUsage:
        await context.push(AppRoutes.usage);
      case HealthAction.openOwnAi:
        await context.push(AppRoutes.ownAi);
      case HealthAction.reviewConsent:
        await context.push(AppRoutes.dataPrivacy);
      case HealthAction.syncNow:
        await ref.read(healthSyncProvider.notifier).syncNow();
      case HealthAction.signIn:
        await ref.read(sessionProvider.notifier).signOut();
        return;
      case HealthAction.ignoreQuiet:
        final types = quietGroups(
          ref.read(connectionHealthProvider).report?.syncTypes ?? const [],
        ).expand((g) => g.types).map((e) => e.$1).toList();
        if (types.isEmpty) return;
        await ignoreQuietTypes(
          context,
          ref,
          types,
          then: () => ref.read(connectionHealthProvider.notifier).check(),
        );
        return;
      case HealthAction.dontWarn:
        await ref
            .read(connectionHealthProvider.notifier)
            .setBackgroundWarningOff(true);
        return;
      case HealthAction.warnAgain:
        await ref
            .read(connectionHealthProvider.notifier)
            .setBackgroundWarningOff(false);
        return;
    }
    if (mounted) await ref.read(connectionHealthProvider.notifier).check();
  }
}

/// The words for a status.
String statusWord(AppLocalizations l10n, HealthStatus status) =>
    switch (status) {
      HealthStatus.working => l10n.healthStatusWorking,
      HealthStatus.slow => l10n.healthStatusSlow,
      HealthStatus.attention => l10n.healthStatusAttention,
      HealthStatus.down => l10n.healthStatusDown,
      HealthStatus.off => l10n.healthStatusOff,
      HealthStatus.offline => l10n.healthStatusOffline,
      HealthStatus.unknown => l10n.healthStatusUnknown,
    };

/// The one line that sums up a check: offline, or the worst of the rows.
HealthStatus overallStatus(
  HealthReport report,
  List<(String, List<HealthLine>)> sections,
) {
  if (report.server.reach == Reach.offline) return HealthStatus.offline;
  final statuses = [
    for (final (_, lines) in sections) ...lines.map((l) => l.status),
  ];
  if (statuses.contains(HealthStatus.down)) return HealthStatus.down;
  if (statuses.contains(HealthStatus.attention) ||
      statuses.contains(HealthStatus.slow)) {
    return HealthStatus.attention;
  }
  return HealthStatus.working;
}

/// The hero's summary in words, also used by the Settings row.
String overallWords(AppLocalizations l10n, HealthStatus status) =>
    switch (status) {
      HealthStatus.offline => l10n.healthHeroOffline,
      HealthStatus.down => l10n.healthHeroDown,
      HealthStatus.attention || HealthStatus.slow => l10n.healthHeroAttention,
      _ => l10n.healthHeroWorking,
    };

/// A time of day, as the app writes them: 9:41 am.
String healthTime(DateTime at) =>
    DateFormat('h:mm a').format(at.toLocal()).toLowerCase();

/// "at 9:12 am" today, "on Sun 29 Nov at 9:12 am" before.
String healthWhen(AppLocalizations l10n, DateTime at, DateTime now) {
  final local = at.toLocal();
  final today = now.toLocal();
  final sameDay =
      local.year == today.year &&
      local.month == today.month &&
      local.day == today.day;
  return sameDay
      ? l10n.healthAtTime(healthTime(local))
      : l10n.healthOnDay(
          DateFormat('EEE d MMM').format(local),
          healthTime(local),
        );
}

class _Hero extends StatelessWidget {
  const _Hero({
    required this.running,
    required this.report,
    required this.summary,
  });

  final bool running;
  final HealthReport? report;
  final HealthStatus? summary;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final status = summary;
    final title = status == null
        ? l10n.healthHeroChecking
        : overallWords(l10n, status);
    final report = this.report;
    final ping = report?.server.medianMs;
    final checked = report == null
        ? null
        : ping == null
        ? l10n.healthCheckedAt(healthTime(report.checkedAt))
        : l10n.healthCheckedAtPing(healthTime(report.checkedAt), ping);

    return GlassCard(
      hero: true,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              if (status == null)
                const _Spinner()
              else
                Icon(_icon(status), color: _colour(status), size: 24),
              const SizedBox(width: TokenSpace.s12),
              Expanded(
                child: Text(
                  title,
                  style: TokenText.title,
                  semanticsLabel: title,
                ),
              ),
            ],
          ),
          if (checked != null) ...[
            const SizedBox(height: TokenSpace.s8),
            Text(
              checked,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
          ],
          const SizedBox(height: TokenSpace.s16),
          Consumer(
            builder: (context, ref, _) => OutlinedButton.icon(
              onPressed: running
                  ? null
                  : () => ref.read(connectionHealthProvider.notifier).check(),
              icon: running
                  ? const _Spinner()
                  : const Icon(LucideIcons.refreshCw, size: 18),
              label: Text(
                running ? l10n.healthChecking : l10n.healthCheckAgain,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _HealthRow extends StatelessWidget {
  const _HealthRow({required this.line, required this.onAction});

  final HealthLine line;
  final void Function(HealthAction action) onAction;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final action = line.action;
    final word = statusWord(l10n, line.status);
    return Padding(
      padding: const EdgeInsets.symmetric(
        horizontal: TokenSpace.s16,
        vertical: TokenSpace.s14,
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Icon(line.icon, size: 24, color: TokenColors.textMuted),
          const SizedBox(width: TokenSpace.s14),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                MergeSemantics(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Row(
                        children: [
                          Expanded(
                            child: Text(
                              line.name,
                              style: TokenText.body.copyWith(
                                fontWeight: FontWeight.w600,
                              ),
                            ),
                          ),
                          const SizedBox(width: TokenSpace.s8),
                          StatusChip(status: line.status, word: word),
                        ],
                      ),
                      const SizedBox(height: TokenSpace.s4),
                      Text(
                        line.meaning,
                        style: TokenText.bodyS.copyWith(
                          color: TokenColors.textMuted,
                          fontFeatures: const [FontFeature.tabularFigures()],
                        ),
                      ),
                      if (line.todo case final todo?) ...[
                        const SizedBox(height: TokenSpace.s4),
                        Text(todo, style: TokenText.bodyS),
                      ],
                    ],
                  ),
                ),
                if (action != null)
                  Wrap(
                    spacing: TokenSpace.s20,
                    children: [
                      for (final a in [action, ?line.secondAction])
                        TextButton(
                          style: TextButton.styleFrom(
                            foregroundColor: TokenColors.accentLight,
                            padding: EdgeInsets.zero,
                          ),
                          onPressed: () => onAction(a),
                          child: Text(_actionLabel(l10n, a)),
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

  static String _actionLabel(AppLocalizations l10n, HealthAction action) =>
      switch (action) {
        HealthAction.connect => l10n.healthActionConnect,
        HealthAction.setUp => l10n.healthActionSetUp,
        HealthAction.openUsage => l10n.healthActionOpenUsage,
        HealthAction.openOwnAi => l10n.healthActionOpenOwnAi,
        HealthAction.reviewConsent => l10n.healthActionReviewConsent,
        HealthAction.syncNow => l10n.healthActionSyncNow,
        HealthAction.seeWhich => l10n.healthActionSeeWhich,
        HealthAction.signIn => l10n.healthActionSignIn,
        HealthAction.ignoreQuiet => l10n.healthActionIgnore,
        HealthAction.dontWarn => l10n.healthActionDontWarn,
        HealthAction.warnAgain => l10n.healthActionWarnAgain,
      };
}

/// A status in words with an icon, never colour alone (DESIGN `StatusChip`).
/// Off, offline and not checked are neutral, as the offline queue's pill is.
class StatusChip extends StatelessWidget {
  const StatusChip({super.key, required this.status, required this.word});

  final HealthStatus status;
  final String word;

  @override
  Widget build(BuildContext context) {
    final colour = _colour(status);
    final neutral = colour == TokenColors.textMuted;
    return Container(
      padding: const EdgeInsets.symmetric(
        horizontal: TokenSpace.s8,
        vertical: TokenSpace.s4,
      ),
      decoration: neutral
          ? BoxDecoration(
              color: TokenColors.surfacePill,
              borderRadius: BorderRadius.circular(TokenRadius.chip),
              border: Border.all(color: TokenColors.borderGlass),
            )
          : null,
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Icon(_icon(status), size: 14, color: colour),
          const SizedBox(width: TokenSpace.s4),
          Text(
            word,
            style: TokenText.caption.copyWith(
              color: colour,
              fontWeight: FontWeight.w600,
            ),
          ),
        ],
      ),
    );
  }
}

IconData _icon(HealthStatus status) => switch (status) {
  HealthStatus.working => LucideIcons.check,
  HealthStatus.slow => LucideIcons.clock,
  HealthStatus.attention => LucideIcons.triangleAlert,
  HealthStatus.down => LucideIcons.circleX,
  HealthStatus.off => LucideIcons.circleSlash,
  HealthStatus.offline => LucideIcons.cloudOff,
  HealthStatus.unknown => LucideIcons.circleHelp,
};

Color _colour(HealthStatus status) => switch (status) {
  HealthStatus.working => TokenColors.accentLight,
  HealthStatus.slow || HealthStatus.attention => TokenColors.statusWarning,
  HealthStatus.down => TokenColors.statusError,
  HealthStatus.off ||
  HealthStatus.offline ||
  HealthStatus.unknown => TokenColors.textMuted,
};

class _Spinner extends StatelessWidget {
  const _Spinner();

  @override
  Widget build(BuildContext context) => const SizedBox.square(
    dimension: 14,
    child: CircularProgressIndicator(
      strokeWidth: 2,
      color: TokenColors.textMuted,
    ),
  );
}
