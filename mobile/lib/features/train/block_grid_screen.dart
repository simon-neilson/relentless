import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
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
import '../../ui/screen_background.dart';
import 'train_format.dart';
import 'weight_units.dart';

final blockGridProvider = FutureProvider.autoDispose<BlockGrid>(
  (ref) => ref.watch(apiProvider).training.getTrainingBlockGrid(),
  retry: (_, _) => null,
);

/// The block grid, like the spreadsheet (FR-TRN-16): weeks across, sessions
/// and their exercises down, each cell's volume and % change against the
/// previous week shaded by colour, with week and block totals. The first
/// column stays put while the weeks scroll; tap a session for its exercises.
class BlockGridScreen extends ConsumerStatefulWidget {
  const BlockGridScreen({super.key});

  @override
  ConsumerState<BlockGridScreen> createState() => _BlockGridScreenState();
}

class _BlockGridScreenState extends ConsumerState<BlockGridScreen> {
  final _open = <String>{};
  bool _first = true;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final grid = ref.watch(blockGridProvider);
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.trainBlockGrid),
        ),
        body: switch (grid) {
          AsyncData(:final value) => _table(context, value),
          AsyncError(:final error) => Padding(
            padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
            child: Column(
              children: [
                ErrorMessage(ApiProblem.from(error).message(l10n)),
                TextButton(
                  onPressed: () => ref.invalidate(blockGridProvider),
                  child: Text(l10n.tryAgain),
                ),
              ],
            ),
          ),
          _ => const Center(child: CircularProgressIndicator()),
        },
      ),
    );
  }

  /// Volumes show in the gym-weights default (FR-TRN-49).
  WeightUnit get _unit => ref.watch(gymWeightUnitProvider);

  Widget _table(BuildContext context, BlockGrid grid) {
    final l10n = AppLocalizations.of(context);
    final unit = _unit;
    final weeks = grid.weeks ?? 0;
    final sessions = grid.sessions ?? const <BlockGridSession>[];
    if (_first && sessions.isNotEmpty) {
      _open.add(sessions.first.sessionTemplateId ?? '');
      _first = false;
    }
    final rows = <_Row>[];
    for (final s in sessions) {
      final open = _open.contains(s.sessionTemplateId);
      rows.add(_Row.session(s, open));
      if (open) {
        for (final e in s.exercises ?? const <GridExercise>[]) {
          rows.add(_Row.exercise(e));
        }
      }
    }
    final muted = TokenText.caption.copyWith(
      fontSize: 12,
      color: TokenColors.textMuted,
    );
    return ListView(
      padding: const EdgeInsets.fromLTRB(12, 4, 12, 24).clearSystemBar(context),
      children: [
        Text(grid.name ?? '', style: TokenText.title),
        Text(l10n.trainGridSubtitle(unit.symbol(l10n)), style: muted),
        const SizedBox(height: 10),
        Container(
          decoration: BoxDecoration(
            color: TokenColors.surfaceGlass,
            borderRadius: BorderRadius.circular(TokenRadius.tile),
            border: Border.all(color: TokenColors.borderGlass),
          ),
          clipBehavior: Clip.antiAlias,
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              // The fixed first column.
              SizedBox(
                width: 150,
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    _HeadCell(l10n.trainColumnExercise),
                    for (final r in rows)
                      _NameCell(
                        row: r,
                        onTap: r.session == null
                            ? _openExercise(context, r.exercise!)
                            : () => setState(() {
                                final id = r.session!.sessionTemplateId ?? '';
                                _open.contains(id)
                                    ? _open.remove(id)
                                    : _open.add(id);
                              }),
                      ),
                    _NameCell.total(
                      l10n.trainBlockTotal,
                      '${grid.sessionsDone ?? 0} / ${grid.sessionsPlanned ?? 0}',
                    ),
                  ],
                ),
              ),
              Expanded(
                child: SingleChildScrollView(
                  scrollDirection: Axis.horizontal,
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Row(
                        children: [
                          for (var w = 1; w <= weeks; w++)
                            _HeadCell(l10n.trainWeekShort(w), width: 92),
                        ],
                      ),
                      for (final r in rows)
                        Row(
                          children: [
                            for (var w = 1; w <= weeks; w++)
                              r.session != null
                                  ? _sessionCell(context, r.session!, w)
                                  : _exerciseCell(context, r.exercise!, w),
                          ],
                        ),
                      Row(
                        children: [
                          for (final week
                              in grid.weekTotals ?? const <GridWeek>[])
                            _ValueCell(
                              volume: week.volume,
                              unit: unit,
                              percent: week.percentChange,
                              note: l10n.trainSessionsOf(
                                week.sessionsDone ?? 0,
                                week.sessionsPlanned ?? 0,
                              ),
                              bold: true,
                            ),
                        ],
                      ),
                    ],
                  ),
                ),
              ),
            ],
          ),
        ),
        const SizedBox(height: 12),
        Text(
          grid.previousBlockVolume == null
              ? l10n.trainBlockVolume(
                  WeightFormat.volume(grid.blockVolume, unit),
                  unit.symbol(l10n),
                )
              : l10n.trainBlockAgainst(
                  WeightFormat.volume(grid.blockVolume, unit),
                  WeightFormat.volume(grid.previousBlockVolume, unit),
                  TrainFormat.percent(grid.blockPercentChange),
                  unit.symbol(l10n),
                ),
          style: TokenText.bodyS,
        ),
        const SizedBox(height: 6),
        Text(l10n.trainGridLegend, style: muted),
      ],
    );
  }

  Widget _sessionCell(BuildContext context, BlockGridSession s, int week) {
    final l10n = AppLocalizations.of(context);
    final cell = (s.cells ?? const <GridCell>[])
        .where((c) => c.week == week)
        .firstOrNull;
    final live = cell?.status?.value == 'LIVE';
    return _ValueCell(
      volume: cell?.volume,
      unit: _unit,
      percent: live ? null : cell?.percentChange,
      note: live
          ? l10n.trainLiveProgress(((cell?.progress ?? 0) * 100).round())
          : cell?.volume == null
          ? l10n.trainNotDone
          : null,
      bold: true,
    );
  }

  Widget _exerciseCell(BuildContext context, GridExercise e, int week) {
    final cell = (e.cells ?? const <GridExerciseCell>[])
        .where((c) => c.week == week)
        .firstOrNull;
    final l10n = AppLocalizations.of(context);
    final unit = _unit;
    // Each set as typed, with its unit when that isn't the default's.
    final sets = (cell?.sets ?? const <GridSet>[])
        .map((s) {
          final typed = typedOf(s.toJson());
          return TrainFormat.set(
            typed.amount,
            s.reps,
            unit: typed.unit == unit ? null : typed.unit.symbol(l10n),
          );
        })
        .join(', ');
    return _ValueCell(
      volume: cell?.volume,
      unit: unit,
      percent: cell?.percentChange,
      note: sets.isEmpty ? null : sets,
      onTap: _openExercise(context, e),
    );
  }

  /// An exercise's row and its weeks open its page, where every set can be
  /// changed (FR-TRN-47, FR-TRN-48).
  VoidCallback? _openExercise(BuildContext context, GridExercise e) =>
      e.exerciseId == null
      ? null
      : () => context.push(AppRoutes.trainExercise(e.exerciseId!));
}

class _Row {
  _Row.session(BlockGridSession this.session, this.open) : exercise = null;
  _Row.exercise(GridExercise this.exercise) : session = null, open = false;

  final BlockGridSession? session;
  final GridExercise? exercise;
  final bool open;
}

const _rowHeight = 56.0;

class _HeadCell extends StatelessWidget {
  const _HeadCell(this.text, {this.width});

  final String text;
  final double? width;

  @override
  Widget build(BuildContext context) => Container(
    width: width,
    height: 34,
    alignment: Alignment.centerLeft,
    padding: const EdgeInsets.symmetric(horizontal: 10),
    child: Text(
      text.toUpperCase(),
      style: TokenText.label.copyWith(
        fontSize: 10.5,
        color: TokenColors.textMuted,
      ),
    ),
  );
}

class _NameCell extends StatelessWidget {
  const _NameCell({required this.row, this.onTap}) : label = null, note = null;
  const _NameCell.total(String this.label, String this.note)
    : row = null,
      onTap = null;

  final _Row? row;
  final String? label;
  final String? note;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    final session = row?.session;
    final text = label ?? session?.name ?? row?.exercise?.name ?? '';
    final strong = session != null || label != null;
    return InkWell(
      onTap: onTap,
      child: Container(
        height: _rowHeight,
        padding: EdgeInsets.only(
          left: session != null || label != null ? 10 : 22,
          right: 6,
        ),
        decoration: const BoxDecoration(
          border: Border(top: BorderSide(color: TokenColors.surfaceInset)),
        ),
        child: Row(
          children: [
            if (session != null)
              Icon(
                row!.open ? LucideIcons.chevronDown : LucideIcons.chevronRight,
                size: 14,
              ),
            if (session != null) const SizedBox(width: 4),
            Expanded(
              child: Column(
                mainAxisAlignment: MainAxisAlignment.center,
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    text,
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: TokenText.bodyS.copyWith(
                      fontSize: 12.5,
                      fontWeight: strong ? FontWeight.w600 : FontWeight.w400,
                    ),
                  ),
                  if (note != null)
                    Text(
                      note!,
                      style: TokenText.caption.copyWith(
                        fontSize: 11,
                        color: TokenColors.textMuted,
                      ),
                    ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// A volume with its change, shaded: blue up, amber down, with ▲ and ▼ so
/// colour is never the only signal.
class _ValueCell extends StatelessWidget {
  const _ValueCell({
    this.volume,
    required this.unit,
    this.percent,
    this.note,
    this.bold = false,
    this.onTap,
  });

  /// In kg, shown in [unit].
  final num? volume;
  final WeightUnit unit;
  final num? percent;
  final String? note;
  final bool bold;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    final up = (percent ?? 0) > 0;
    final down = (percent ?? 0) < 0;
    final shade = percent == null
        ? Colors.transparent
        : up
        ? TokenColors.accentBlue.withValues(
            alpha: (0.08 + (percent!.abs() / 100)).clamp(0.08, 0.35).toDouble(),
          )
        : down
        ? TokenColors.statusWarning.withValues(
            alpha: (0.06 + (percent!.abs() / 120)).clamp(0.06, 0.28).toDouble(),
          )
        : Colors.transparent;
    final cell = Container(
      width: 92,
      height: _rowHeight,
      padding: const EdgeInsets.symmetric(horizontal: 8),
      decoration: BoxDecoration(
        color: shade,
        border: const Border(top: BorderSide(color: TokenColors.surfaceInset)),
      ),
      child: Column(
        mainAxisAlignment: MainAxisAlignment.center,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            volume == null ? '–' : WeightFormat.volume(volume, unit),
            style: TokenText.bodyS.copyWith(
              fontSize: 13,
              fontWeight: bold ? FontWeight.w600 : FontWeight.w400,
            ),
          ),
          if (percent != null)
            Text(
              '${up
                      ? '▲'
                      : down
                      ? '▼'
                      : ''} ${TrainFormat.percent(percent).replaceFirst('+', '').replaceFirst('−', '')}'
                  .trim(),
              style: TokenText.caption.copyWith(
                fontSize: 11,
                fontWeight: FontWeight.w600,
                color: up
                    ? TokenColors.accentLight
                    : down
                    ? TokenColors.statusWarning
                    : TokenColors.textMuted,
              ),
            )
          else if (note != null)
            Text(
              note!,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: TokenText.caption.copyWith(
                fontSize: 10.5,
                color: TokenColors.textMuted,
              ),
            ),
        ],
      ),
    );
    return onTap == null ? cell : InkWell(onTap: onTap, child: cell);
  }
}
