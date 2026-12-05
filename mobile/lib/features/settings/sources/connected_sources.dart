import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../../api/api_problem.dart';
import '../../../api/api_providers.dart';
import '../../../api/generated/relentless_api.dart';
import '../../../l10n/app_localizations.dart';
import '../../../routing/app_routes.dart';
import '../../../theme/tokens.g.dart';
import '../../../ui/bottom_insets.dart';
import '../../../ui/error_message.dart';
import '../../../ui/glass_card.dart';
import '../../../ui/gradient_button.dart';
import '../../../ui/screen_background.dart';
import '../../../ui/section_label.dart';
import '../../health_connect/sync/health_sync_controller.dart';
import 'app_usage.dart';
import 'app_usage_screens.dart';

/// Every source in the registry (SPEC §4.21, FR-SRC-01), from the server.
final sourcesProvider = FutureProvider.autoDispose<List<SourceView>>(
  (ref) async =>
      (await ref.watch(apiProvider).sources.getSources()).sources ?? const [],
);

/// The routes this app can show a source for. A route that isn't here yet is
/// hidden, so no screen offers something half-built.
const _shownRoutes = {
  SourceViewRoute.hub,
  SourceViewRoute.timer,
  SourceViewRoute.sharedPage,
};

String get _platform =>
    defaultTargetPlatform == TargetPlatform.iOS ? 'ios' : 'android';

/// The sources this phone can show: its platform's, on routes it supports,
/// and the phone's record of app time when [appUsage] is switched on.
List<SourceView> shownSources(
  List<SourceView> all, {
  bool appUsage = false,
}) => [
  for (final s in all)
    if ((_shownRoutes.contains(s.route) ||
            (appUsage && s.key == appUsageSource)) &&
        ((s.platforms ?? const []).isEmpty || s.platforms!.contains(_platform)))
      s,
];

/// One line on where a source stands.
String sourceStatus(
  AppLocalizations l10n,
  SourceView source, {
  required bool hubConnected,
}) {
  switch (source.route) {
    case SourceViewRoute.timer:
    case SourceViewRoute.sharedPage:
      return l10n.sourceBuiltIn;
    case SourceViewRoute.hub:
      return hubConnected ? l10n.sourceConnected : l10n.sourceNotConnected;
    default:
      final connection = source.connection;
      if (connection == null) return l10n.sourceNotConnected;
      if (connection.status == SourceConnectionViewStatus.failing) {
        return l10n.sourceFailing;
      }
      final synced = connection.lastSyncedAt;
      return synced == null
          ? l10n.sourceConnected
          : l10n.sourceLastSynced(
              DateFormat('d MMM, HH:mm').format(synced.toLocal()),
            );
  }
}

IconData _icon(SourceViewRoute? route) => switch (route) {
  SourceViewRoute.hub => LucideIcons.heartPulse,
  SourceViewRoute.timer => LucideIcons.timer,
  SourceViewRoute.phoneRecord => LucideIcons.smartphone,
  SourceViewRoute.sharedPage => LucideIcons.image,
  SourceViewRoute.file => LucideIcons.fileText,
  _ => LucideIcons.plug,
};

Widget _page(BuildContext context, String title, Widget body) =>
    ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(title),
        ),
        body: body,
      ),
    );

EdgeInsets _padding(BuildContext context) => const EdgeInsets.fromLTRB(
  TokenLayout.screenPaddingX,
  TokenSpace.s8,
  TokenLayout.screenPaddingX,
  TokenSpace.s24,
).clearSystemBar(context);

/// Settings → Connected sources: each source, and where it stands (FR-SRC-02).
class ConnectedSourcesScreen extends ConsumerWidget {
  const ConnectedSourcesScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final sources = ref.watch(sourcesProvider);
    final hubConnected = ref.watch(healthSyncProvider).connected;
    return _page(context, l10n.sourcesTitle, switch (sources) {
      AsyncData(:final value) => ListView(
        padding: _padding(context),
        children: [
          Text(
            l10n.sourcesIntro,
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: TokenSpace.s16),
          GlassCard(
            padding: EdgeInsets.zero,
            child: Column(
              children: [
                for (final s in shownSources(
                  value,
                  appUsage: ref.watch(phoneAppUsageEnabledProvider),
                ))
                  ListTile(
                    leading: Icon(_icon(s.route)),
                    title: Text(s.name ?? ''),
                    subtitle: Text(
                      sourceStatus(l10n, s, hubConnected: hubConnected),
                    ),
                    trailing: const Icon(LucideIcons.chevronRight),
                    onTap: () => context.push(AppRoutes.source(s.key ?? '')),
                  ),
              ],
            ),
          ),
          const SizedBox(height: TokenSpace.s16),
          // Calendars bring dates, not sessions, so they sit apart from the
          // registry's sources (FR-SRC-08).
          GlassCard(
            padding: EdgeInsets.zero,
            child: ListTile(
              key: const ValueKey('sources.calendarFeeds'),
              leading: const Icon(LucideIcons.calendarDays),
              title: Text(l10n.calendarFeedsTitle),
              subtitle: Text(l10n.calendarFeedsSubtitle),
              trailing: const Icon(LucideIcons.chevronRight),
              onTap: () => context.push(AppRoutes.calendarFeeds),
            ),
          ),
        ],
      ),
      AsyncError(:final error) => Center(
        child: ErrorMessage(ApiProblem.from(error).message(l10n)),
      ),
      _ => const Center(child: CircularProgressIndicator()),
    });
  }
}

/// One source: what is read and why, before anything is asked for
/// (FR-SRC-02), then how to connect it.
class SourceScreen extends ConsumerWidget {
  const SourceScreen({super.key, required this.sourceKey});

  final String sourceKey;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final sources = ref.watch(sourcesProvider);
    final source = switch (sources) {
      AsyncData(:final value) =>
        value.where((s) => s.key == sourceKey).firstOrNull,
      _ => null,
    };
    final muted = TokenText.body.copyWith(color: TokenColors.textMuted);
    return _page(context, source?.name ?? l10n.sourcesTitle, switch (sources) {
      AsyncData() when source != null => ListView(
        padding: _padding(context),
        children: [
          SectionLabel(l10n.sourceReads),
          const SizedBox(height: TokenSpace.s8),
          Text(source.reads ?? '', style: TokenText.body),
          const SizedBox(height: TokenSpace.s16),
          SectionLabel(l10n.sourceWhy),
          const SizedBox(height: TokenSpace.s8),
          Text(source.why ?? '', style: TokenText.body),
          const SizedBox(height: TokenSpace.s16),
          SectionLabel(l10n.sourceRecords),
          const SizedBox(height: TokenSpace.s8),
          Text(_records(l10n, source), style: muted),
          const SizedBox(height: TokenSpace.s8),
          Text(
            source.coachSees ?? false
                ? l10n.sourceCoachSees
                : l10n.sourceCoachDoesntSee,
            style: muted,
          ),
          if (source.termsReadOn != null) ...[
            const SizedBox(height: TokenSpace.s8),
            Text(
              l10n.sourceTerms(
                DateFormat('d MMM y')
                    .format(DateTime.parse(source.termsReadOn!)),
                source.termsAllow ?? '',
              ),
              style: muted,
            ),
          ],
          const SizedBox(height: TokenSpace.s24),
          ..._action(context, l10n, source),
        ],
      ),
      AsyncData() => Center(child: Text(l10n.sourceNotHere)),
      AsyncError(:final error) => Center(
        child: ErrorMessage(ApiProblem.from(error).message(l10n)),
      ),
      _ => const Center(child: CircularProgressIndicator()),
    });
  }

  static String _records(AppLocalizations l10n, SourceView source) {
    final records = source.records ?? const [];
    final sessions = records.contains('SESSIONS');
    final totals = records.contains('TOTALS');
    if (sessions && totals) return l10n.sourceRecordsBoth;
    return totals ? l10n.sourceRecordsTotals : l10n.sourceRecordsSessions;
  }

  static List<Widget> _action(
    BuildContext context,
    AppLocalizations l10n,
    SourceView source,
  ) => switch (source.route) {
    SourceViewRoute.hub => [
      GradientButton(
        label: l10n.sourceOpen(source.name ?? ''),
        onPressed: () => context.push(AppRoutes.healthConnect),
      ),
    ],
    SourceViewRoute.timer => [Text(l10n.sourceTimerHow, style: TokenText.body)],
    SourceViewRoute.sharedPage => [
      Text(l10n.sourceSharedPageHow, style: TokenText.body),
    ],
    SourceViewRoute.phoneRecord when source.key == appUsageSource => [
      AppUsagePanel(source: source),
    ],
    _ => [Text(l10n.sourceNotHere, style: TokenText.body)],
  };
}
