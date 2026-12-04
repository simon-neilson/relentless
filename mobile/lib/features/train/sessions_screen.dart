import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../../ui/session_icons.dart';
import '../../ui/stat_line.dart';
import '../log/day_data.dart';
import '../log/log_date.dart';
import '../log/log_settings.dart';
import '../log/undo.dart';
import '../profile/profile_setup.dart';
import 'session_kinds_providers.dart';
import 'session_range.dart';
import 'session_summary_screen.dart';
import 'train_format.dart';
import 'weight_units.dart';

/// The sessions between two days, both included, newest first, with any
/// session under way first. Null days mean no limit (FR-TRN-25).
///
/// A change to the Log's entries, such as undoing a session's delete, reads
/// them again.
final sessionsProvider = FutureProvider.autoDispose
    .family<List<WorkoutItem>, ({String? from, String? to})>((ref, days) async {
      ref.watch(entriesChangedProvider);
      final response = await ref
          .watch(apiProvider)
          .training
          .getWorkouts(from: days.from, to: days.to);
      return response.workouts ?? const [];
    }, retry: (_, _) => null);

/// Train → Sessions (FR-TRN-25): your sessions filtered by date and
/// category (FR-TRN-39), each opening its summary to view and edit it.
class SessionsScreen extends ConsumerStatefulWidget {
  const SessionsScreen({super.key});

  @override
  ConsumerState<SessionsScreen> createState() => _SessionsScreenState();
}

class _SessionsScreenState extends ConsumerState<SessionsScreen> {
  SessionRange _range = SessionRange.thisMonth;
  DateTimeRange? _picked;

  /// The category shown (FR-TRN-39); null for every one.
  String? _category;

  int get _weekStart {
    final start = ref.watch(profileProvider).value?.weekStart;
    return start == null
        ? DateTime.monday
        : ProfileResponseWeekStart.values.indexOf(start) + 1;
  }

  /// Opens a session: the live one, or a finished one's summary to view and
  /// fix it. Coming back reads the list again, and a delete offers Undo.
  Future<void> _open(WorkoutItem session) async {
    final l10n = AppLocalizations.of(context);
    if (session.status?.value == 'ACTIVE') {
      await context.push(AppRoutes.trainSession(session.id!));
    } else {
      final result = await context.push<Object?>(
        AppRoutes.trainSessionView(session.id!),
      );
      if (result is SessionDeleted && mounted) {
        showUndoToast(
          context,
          ref,
          message: l10n.trainSessionDeleted,
          changesetId: result.edit?.result.changesetId,
          seconds:
              result.edit?.result.undoSeconds ??
              (ref.read(logSettingsProvider).value ?? const LogSettings())
                  .undoSeconds,
        );
      }
    }
    ref.invalidate(sessionsProvider);
  }

  Future<void> _pick() async {
    final today = todayBy(ref.read(clockProvider));
    final picked = await showDateRangePicker(
      context: context,
      firstDate: DateTime(today.year - 10),
      lastDate: today,
      initialDateRange: _picked,
    );
    if (picked == null) return;
    setState(() {
      _range = SessionRange.custom;
      _picked = picked;
    });
  }

  String _label(AppLocalizations l10n, SessionRange range) => switch (range) {
    SessionRange.thisWeek => l10n.trainRangeThisWeek,
    SessionRange.lastWeek => l10n.trainRangeLastWeek,
    SessionRange.thisMonth => l10n.trainRangeThisMonth,
    SessionRange.lastMonth => l10n.trainRangeLastMonth,
    SessionRange.last90Days => l10n.trainRangeLast90Days,
    SessionRange.thisYear => l10n.trainRangeThisYear,
    SessionRange.all => l10n.trainRangeAll,
    SessionRange.custom => switch (_picked) {
      final p? => _span(p),
      null => l10n.trainRangePick,
    },
  };

  /// "2 – 15 Nov", "28 Oct – 3 Nov", "Dec 2025 – Jan 2026".
  static String _span(DateTimeRange range) {
    final start = range.start;
    final end = range.end;
    if (start.year != end.year) {
      return '${DateFormat('d MMM y').format(start)} – '
          '${DateFormat('d MMM y').format(end)}';
    }
    if (start.month != end.month) {
      return '${DateFormat('d MMM').format(start)} – '
          '${DateFormat('d MMM').format(end)}';
    }
    return '${start.day} – ${DateFormat('d MMM').format(end)}';
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final today = todayBy(ref.watch(clockProvider));
    final weekStart = _weekStart;
    final days = sessionDays(
      _range,
      today,
      weekStart: weekStart,
      picked: _picked,
    );
    final key = (
      from: days == null ? null : isoDate(days.start),
      to: days == null ? null : isoDate(days.end),
    );
    final sessions = ref.watch(sessionsProvider(key));
    final includesToday = days == null || !days.end.isBefore(today);
    final catalog = ref.watch(sessionCategoriesProvider);
    final categories = catalog.value ?? const <SessionCategoryView>[];
    final shown = liveCategories(categories);
    bool inCategory(WorkoutItem s) =>
        _category == null ||
        kindOf(categories, s.sessionTypeId)?.category.id == _category;

    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.trainSessions),
          actions: [
            IconButton(
              key: const ValueKey('trainImport'),
              icon: const Icon(LucideIcons.fileUp),
              tooltip: l10n.trainImportTitle,
              onPressed: () => context.push(AppRoutes.trainImport),
            ),
          ],
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s4,
            TokenLayout.screenPaddingX,
            TokenSpace.s28,
          ).clearSystemBar(context),
          children: [
            Semantics(
              container: true,
              label: l10n.trainRangeLabel,
              child: SingleChildScrollView(
                scrollDirection: Axis.horizontal,
                clipBehavior: Clip.none,
                child: Row(
                  children: [
                    for (final range in SessionRange.values)
                      Padding(
                        padding: const EdgeInsets.only(right: 6),
                        child: FilterChip(
                          avatar: range == SessionRange.custom
                              ? const Icon(LucideIcons.calendarRange, size: 16)
                              : null,
                          label: Text(_label(l10n, range)),
                          selected: _range == range,
                          showCheckmark: false,
                          onSelected: (_) => range == SessionRange.custom
                              ? _pick()
                              : setState(() => _range = range),
                        ),
                      ),
                  ],
                ),
              ),
            ),
            if (shown.length > 1) ...[
              const SizedBox(height: TokenSpace.s8),
              SingleChildScrollView(
                scrollDirection: Axis.horizontal,
                clipBehavior: Clip.none,
                child: Row(
                  children: [
                    for (final category in [null, ...shown])
                      Padding(
                        padding: const EdgeInsets.only(right: 6),
                        child: FilterChip(
                          avatar: category == null
                              ? null
                              : Icon(sessionIcon(category.icon), size: 16),
                          label: Text(
                            category?.name ?? l10n.kindsAllCategories,
                          ),
                          selected: _category == category?.id,
                          showCheckmark: false,
                          onSelected: (_) =>
                              setState(() => _category = category?.id),
                        ),
                      ),
                  ],
                ),
              ),
            ],
            const SizedBox(height: TokenSpace.s12),
            ...switch (sessions) {
              AsyncData(:final value) => _list(
                context,
                [
                  for (final s in value)
                    if ((s.status?.value != 'ACTIVE' || includesToday) &&
                        inCategory(s))
                      s,
                ],
                weekStart,
                // Volume in kg is for sessions that record weight, or have
                // some (FR-TRN-40); until your types load, every one shows it.
                (s) =>
                    (s.volume ?? 0) > 0 ||
                    (sessionRecordsWeight(catalog, s.sessionTypeId) ?? true),
              ),
              AsyncError(:final error) => [
                ErrorMessage(ApiProblem.from(error).message(l10n)),
                TextButton(
                  onPressed: () => ref.invalidate(sessionsProvider(key)),
                  child: Text(l10n.tryAgain),
                ),
              ],
              _ => const [
                Padding(
                  padding: EdgeInsets.all(TokenSpace.s24),
                  child: Center(child: CircularProgressIndicator()),
                ),
              ],
            },
          ],
        ),
      ),
    );
  }

  List<Widget> _list(
    BuildContext context,
    List<WorkoutItem> sessions,
    int weekStart,
    bool Function(WorkoutItem) weights,
  ) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    if (sessions.isEmpty) {
      return [
        const SizedBox(height: TokenSpace.s24),
        Text(l10n.trainSessionsEmpty, style: muted),
        const SizedBox(height: TokenSpace.s4),
        Text(l10n.trainSessionsEmptyHint, style: muted),
      ];
    }
    final finished = [
      for (final s in sessions)
        if (s.status?.value != 'ACTIVE') s,
    ];
    final volume = finished.fold<num>(0, (sum, s) => sum + (s.volume ?? 0));
    final anyWeights = sessions.any(weights);
    final kcal = finished.fold<int>(0, (sum, s) => sum + (s.activeKcal ?? 0));
    final minutes = finished.fold<int>(0, (sum, s) => sum + _minutes(s));

    // Grouped by week, newest first, as the list already comes.
    final weeks = <DateTime, List<WorkoutItem>>{};
    for (final s in sessions) {
      final day = parseIsoDate(s.occurredOn!);
      weeks.putIfAbsent(weekOf(day, weekStart: weekStart), () => []).add(s);
    }

    return [
      GlassCard(
        hero: true,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              l10n.trainSessionsCount(finished.length),
              style: TokenText.displayM,
            ),
            const SizedBox(height: TokenSpace.s12),
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                if (anyWeights)
                  Expanded(
                    child: StatLine(
                      label: l10n.trainVolume,
                      value: WeightFormat.volume(
                        volume,
                        ref.watch(gymWeightUnitProvider),
                      ),
                      unit: ref.watch(gymWeightUnitProvider).symbol(l10n),
                    ),
                  ),
                Expanded(
                  child: minutes < 60
                      ? StatLine(
                          label: l10n.trainTime,
                          value: '$minutes',
                          unit: l10n.trainMinutesUnit,
                        )
                      : StatLine(
                          label: l10n.trainTime,
                          value:
                              '${minutes ~/ 60}:'
                              '${(minutes % 60).toString().padLeft(2, '0')}',
                          unit: l10n.trainHoursUnit,
                        ),
                ),
                Expanded(
                  child: StatLine(
                    label: l10n.trainActive,
                    value: TrainFormat.volume(kcal),
                    unit: l10n.trainKcalUnit,
                  ),
                ),
              ],
            ),
          ],
        ),
      ),
      for (final MapEntry(key: week, value: inWeek) in weeks.entries) ...[
        const SizedBox(height: TokenSpace.s12),
        GlassCard(
          padding: EdgeInsets.zero,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Padding(
                padding: const EdgeInsets.fromLTRB(16, 14, 16, 6),
                child: Row(
                  children: [
                    Expanded(
                      child: SectionLabel(
                        l10n.trainWeekOf(DateFormat('d MMM').format(week)),
                      ),
                    ),
                    Text(
                      inWeek.any(weights)
                          ? l10n.trainWeekTotals(
                              l10n.trainSessionsCount(
                                inWeek
                                    .where((s) => s.status?.value != 'ACTIVE')
                                    .length,
                              ),
                              WeightFormat.volume(
                                inWeek.fold<num>(
                                  0,
                                  (sum, s) => sum + (s.volume ?? 0),
                                ),
                                ref.watch(gymWeightUnitProvider),
                              ),
                              ref.watch(gymWeightUnitProvider).symbol(l10n),
                            )
                          : l10n.trainWeekTotalsTime(
                              l10n.trainSessionsCount(
                                inWeek
                                    .where((s) => s.status?.value != 'ACTIVE')
                                    .length,
                              ),
                              l10n.trainMinutes(
                                inWeek.fold<int>(
                                  0,
                                  (sum, s) => sum + _minutes(s),
                                ),
                              ),
                            ),
                      style: TokenText.caption.copyWith(
                        color: TokenColors.textMuted,
                      ),
                    ),
                  ],
                ),
              ),
              for (final (i, s) in inWeek.indexed) ...[
                if (i > 0)
                  const Divider(
                    height: 1,
                    thickness: TokenColors.borderGlassWidth,
                    color: TokenColors.borderGlass,
                  ),
                SessionRow(
                  session: s,
                  weights: weights(s),
                  onTap: () => _open(s),
                ),
              ],
              const SizedBox(height: 6),
            ],
          ),
        ),
      ],
    ];
  }
}

int _minutes(WorkoutItem s) {
  final start = s.startedAt;
  final end = s.endedAt;
  if (start == null || end == null) return 0;
  final minutes = end.difference(start).inMinutes;
  return minutes < 0 ? 0 : minutes;
}

/// One session in the list (DESIGN.md §6 `SessionRow`): the day, the name and
/// week, the time, length and burn, and the volume against last time. A
/// session that records no weight shows its minutes there instead.
class SessionRow extends ConsumerWidget {
  const SessionRow({
    super.key,
    required this.session,
    required this.onTap,
    this.weights = true,
  });

  final WorkoutItem session;
  final VoidCallback onTap;
  final bool weights;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    // Volumes show in the gym-weights default (FR-TRN-49).
    final unit = ref.watch(gymWeightUnitProvider);
    final s = session;
    final active = s.status?.value == 'ACTIVE';
    final day = parseIsoDate(s.occurredOn!);
    final started = s.startedAt?.toLocal();
    final title = s.weekNo == null
        ? s.name ?? ''
        : l10n.trainSessionTitle(s.name ?? '', s.weekNo!);
    final detail = [
      if (started != null) DateFormat('h:mm a').format(started).toLowerCase(),
      if (!active && weights) l10n.trainMinutes(_minutes(s)),
      if (s.activeKcal != null) l10n.trainKcal(s.activeKcal!),
    ].join(' · ');
    final previous = s.previousVolume;
    final change =
        !weights || previous == null || previous == 0 || s.volume == null
        ? null
        : (s.volume! - previous) / previous * 100;
    // The figure on the right: the volume, or the minutes.
    final figure = weights
        ? '${WeightFormat.volume(s.volume, unit)} ${unit.symbol(l10n)}'
        : active
        ? ''
        : l10n.trainMinutes(_minutes(s));
    final changeText = active
        ? l10n.trainUnderWayShort
        : change == null
        ? null
        : TrainFormat.percent(change);
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);

    return Semantics(
      button: true,
      excludeSemantics: true,
      label: weights
          ? l10n.trainSessionRowSemantics(
              title,
              DateFormat('EEEE d MMMM').format(day),
              WeightFormat.volume(s.volume, unit),
              changeText ?? '',
              unit.symbol(l10n),
            )
          : l10n.trainSessionRowTimedSemantics(
              title,
              DateFormat('EEEE d MMMM').format(day),
              figure,
              changeText ?? '',
            ),
      child: InkWell(
        onTap: onTap,
        child: ConstrainedBox(
          constraints: const BoxConstraints(minHeight: 64),
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 10),
            child: Row(
              children: [
                SizedBox(
                  width: 40,
                  child: Column(
                    children: [
                      Text(
                        DateFormat('EEE').format(day).toUpperCase(),
                        style: TokenText.label.copyWith(
                          color: TokenColors.textMuted,
                        ),
                      ),
                      Text('${day.day}', style: TokenText.title),
                    ],
                  ),
                ),
                const SizedBox(width: 12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        title,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: TokenText.bodyS.copyWith(
                          fontWeight: FontWeight.w600,
                        ),
                      ),
                      Text(detail, style: muted),
                    ],
                  ),
                ),
                const SizedBox(width: 8),
                Column(
                  crossAxisAlignment: CrossAxisAlignment.end,
                  children: [
                    Text(
                      figure,
                      style: TokenText.bodyS.copyWith(
                        fontFeatures: const [FontFeature.tabularFigures()],
                      ),
                    ),
                    if (changeText != null)
                      Text(
                        changeText,
                        style: TokenText.caption.copyWith(
                          fontWeight: FontWeight.w700,
                          color: active || (change ?? 0) >= 0
                              ? TokenColors.accentLight
                              : TokenColors.statusWarning,
                        ),
                      ),
                  ],
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
