import 'dart:math' as math;

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../../ui/segmented.dart';
import '../../ui/stat_line.dart';
import 'body_map.dart';
import 'report_widgets.dart';
import 'set_edit_sheet.dart';
import 'train_format.dart';
import 'weight_units.dart';

part 'reports_session_tab.dart';
part 'reports_stalls.dart';

final _muscleReportProvider = FutureProvider.autoDispose
    .family<MuscleReport, (String, int)>(
      (ref, args) => ref
          .watch(apiProvider)
          .training
          .getTrainingReportsMuscles(by: args.$1, weeks: args.$2),
      retry: (_, _) => null,
    );

final _sessionReportProvider = FutureProvider.autoDispose<SessionReport>(
  (ref) =>
      ref.watch(apiProvider).training.getTrainingReportsSessions(stallWeeks: 3),
  retry: (_, _) => null,
);

/// Training reports (FR-TRN-18, FR-TRN-19): by muscle or group with the
/// body map, and by session and block. An exercise's history is its own page
/// (FR-TRN-47).
class ReportsScreen extends StatefulWidget {
  const ReportsScreen({super.key});

  @override
  State<ReportsScreen> createState() => _ReportsScreenState();
}

class _ReportsScreenState extends State<ReportsScreen>
    with SingleTickerProviderStateMixin {
  late final _tabs = TabController(length: 2, vsync: this);

  @override
  void dispose() {
    _tabs.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.trainReports),
          bottom: TabBar(
            controller: _tabs,
            tabs: [
              Tab(text: l10n.trainByMuscleTab),
              Tab(text: l10n.trainBySessionTab),
            ],
          ),
        ),
        body: TabBarView(
          controller: _tabs,
          children: [
            const _MuscleTab(),
            _SessionTab(
              onShowExercise: (id) => context.push(AppRoutes.trainExercise(id)),
            ),
          ],
        ),
      ),
    );
  }
}

Widget _async<T>(
  BuildContext context,
  AsyncValue<T> value,
  VoidCallback retry,
  Widget Function(T) data,
) {
  final l10n = AppLocalizations.of(context);
  return switch (value) {
    AsyncData(:final value) => data(value),
    AsyncError(:final error) => Padding(
      padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
      child: Column(
        children: [
          ErrorMessage(ApiProblem.from(error).message(l10n)),
          TextButton(onPressed: retry, child: Text(l10n.tryAgain)),
        ],
      ),
    ),
    _ => const Center(child: CircularProgressIndicator()),
  };
}

EdgeInsets _listPadding(BuildContext context) => const EdgeInsets.fromLTRB(
  TokenSpace.s16,
  TokenSpace.s16,
  TokenSpace.s16,
  TokenSpace.s24,
).clearSystemBar(context);

const _gap = SizedBox(height: TokenLayout.cardGap);

final _day = DateFormat('d MMM');

String _date(String? iso) =>
    iso == null ? '' : _day.format(DateTime.parse(iso));

// --- By muscle and group (FR-TRN-18) ---

class _MuscleTab extends ConsumerStatefulWidget {
  const _MuscleTab();

  @override
  ConsumerState<_MuscleTab> createState() => _MuscleTabState();
}

class _MuscleTabState extends ConsumerState<_MuscleTab> {
  String _by = 'group';
  int _weeks = 4;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muscles = ref.watch(_muscleReportProvider(('muscle', _weeks)));
    final shown = _by == 'muscle'
        ? muscles
        : ref.watch(_muscleReportProvider(('group', _weeks)));
    return ListView(
      padding: _listPadding(context),
      children: [
        Segmented<String>(
          segments: [
            ('group', l10n.trainByGroup),
            ('muscle', l10n.trainByMuscle),
          ],
          selected: _by,
          onSelected: (v) => setState(() => _by = v),
          semanticLabel: l10n.trainShowBy,
        ),
        const SizedBox(height: TokenSpace.s8),
        Segmented<int>(
          segments: [
            for (final w in [1, 4, 8, 12]) (w, l10n.trainWeeksShort(w)),
          ],
          selected: _weeks,
          onSelected: (w) => setState(() => _weeks = w),
          semanticLabel: l10n.trainPeriod,
        ),
        const SizedBox(height: TokenSpace.s12),
        _async(
          context,
          muscles,
          () => ref.invalidate(_muscleReportProvider),
          (m) => _bodyMap(l10n, m),
        ),
        _gap,
        _async(
          context,
          shown,
          () => ref.invalidate(_muscleReportProvider),
          (m) => _weeklyAverage(l10n, m),
        ),
      ],
    );
  }

  /// The body map, shaded by how much each muscle was worked.
  Widget _bodyMap(AppLocalizations l10n, MuscleReport m) {
    final shades = {
      for (final s in m.bodyMap ?? const <BodyMapShade>[])
        s.muscleKey ?? '': (s.intensity ?? 0).toDouble(),
    };
    final busiest = (m.rows ?? const <MuscleRow>[])
        .where((r) => (r.averageWeeklyVolume ?? 0) > 0)
        .map((r) => r.name)
        .take(3)
        .join(', ');
    return ReportCard(
      label: l10n.trainBodyMap,
      hero: true,
      children: [
        BodyMap(
          intensity: shades,
          semanticsLabel: busiest.isEmpty
              ? l10n.trainBodyMapEmpty
              : l10n.trainBodyMapSemantics(busiest),
        ),
      ],
    );
  }

  /// Sets and volume a week for each muscle worked in the period, busiest
  /// first.
  Widget _weeklyAverage(AppLocalizations l10n, MuscleReport m) {
    final unit = ref.watch(gymWeightUnitProvider);
    // Only muscles worked in the period.
    final rows =
        (m.rows ?? const <MuscleRow>[])
            .where(
              (r) =>
                  (r.averageWeeklySets ?? 0) > 0 ||
                  (r.averageWeeklyVolume ?? 0) > 0,
            )
            .toList()
          ..sort(
            (a, b) => (b.averageWeeklyVolume ?? 0).compareTo(
              a.averageWeeklyVolume ?? 0,
            ),
          );
    final top = rows.isEmpty
        ? 0.0
        : (rows.first.averageWeeklyVolume ?? 0).toDouble();
    return ReportCard(
      label: l10n.trainWeeklyAverage,
      note: l10n.trainWeeklyAverageNote(unit.symbol(l10n)),
      children: [
        if (rows.isEmpty) Text(l10n.trainNoHistory, style: reportMuted),
        for (final r in rows)
          Padding(
            padding: const EdgeInsets.symmetric(vertical: 6),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Row(
                  children: [
                    Expanded(
                      child: Text(
                        r.name ?? '',
                        style: TokenText.bodyS.copyWith(fontSize: 13),
                      ),
                    ),
                    Text(
                      l10n.trainSetsAndVolume(
                        TrainFormat.load(r.averageWeeklySets),
                        WeightFormat.volume(r.averageWeeklyVolume, unit),
                        unit.symbol(l10n),
                      ),
                      style: reportFigure,
                    ),
                  ],
                ),
                const SizedBox(height: 6),
                ShareBar(
                  top == 0 ? 0 : (r.averageWeeklyVolume ?? 0).toDouble() / top,
                  height: 6,
                ),
              ],
            ),
          ),
        const SizedBox(height: TokenSpace.s8),
        Text(
          l10n.trainSecondaryNote(
            TrainFormat.load((m.secondaryWeight ?? 0.5) * 100),
          ),
          style: reportMuted,
        ),
      ],
    );
  }
}

// --- By session and block (FR-TRN-19) ---

class _SessionTab extends ConsumerWidget {
  const _SessionTab({required this.onShowExercise});

  final ValueChanged<String> onShowExercise;

  @override
  Widget build(BuildContext context, WidgetRef ref) => _async(
    context,
    ref.watch(_sessionReportProvider),
    () => ref.invalidate(_sessionReportProvider),
    (r) {
      final all = r.sessions ?? const <SessionSeries>[];
      final weeks = all.fold(0, (n, s) => math.max(n, s.weeks?.length ?? 0));
      // The latest week with anything done: this week, near enough.
      var current = 1;
      for (final s in all) {
        for (final w in s.weeks ?? const <SeriesWeek>[]) {
          if (w.volume != null && (w.week ?? 0) > current) current = w.week!;
        }
      }
      return ListView(
        padding: _listPadding(context),
        children: [
          _BlockCard(report: r, weeks: weeks, current: current),
          _gap,
          _SessionWeeksCard(sessions: all, weeks: weeks, current: current),
          _gap,
          _StallsCard(report: r, onShowExercise: onShowExercise),
        ],
      );
    },
  );
}
