import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../train/session_kinds_providers.dart';
import '../trends/trends_data.dart';
import 'add_metric_sheet.dart';
import 'goals_data.dart';
import 'metric_tiles.dart';
import 'today_data.dart';

/// Edit Today (FR-GOAL-06): your goals in priority order, each shown on Today
/// or not, then Today's standard cards in order, each shown or hidden, then
/// the Metrics card's tiles, which can be added, removed and reordered
/// (FR-TRD-09). Drag to reorder. Each change is saved as it's made.
class EditTodayScreen extends ConsumerStatefulWidget {
  const EditTodayScreen({super.key, this.atMetrics = false});

  /// Opened from the Metrics card: scrolls to its tiles.
  final bool atMetrics;

  @override
  ConsumerState<EditTodayScreen> createState() => _EditTodayScreenState();
}

class _EditTodayScreenState extends ConsumerState<EditTodayScreen> {
  List<GoalPlace>? _goals;
  Map<String, String> _names = {};
  Map<String, String> _covers = {};
  List<TodayCard>? _cards;
  List<String>? _metrics;
  final _metricsKey = GlobalKey();
  bool _scrolled = false;

  void _seed(GoalsResponse? goals, TodayLayout? layout) {
    if (_goals == null && goals != null) _seedGoals(goals);
    if (_cards == null && layout != null) _cards = allTodayCards(layout);
    if (_metrics == null && layout != null) {
      _metrics = [...todayMetrics(layout)];
    }
  }

  void _seedGoals(GoalsResponse goals) {
    final list = goals.goals ?? const <GoalProgress>[];
    _goals = [
      for (final g in list)
        if (g.id != null) GoalPlace(id: g.id!, showOnToday: g.showOnToday),
    ];
    _names = {
      for (final g in list)
        if (g.id != null) g.id!: g.name ?? '',
    };
    _covers = {
      for (final g in list)
        if (g.coveredBy != null) g.coveredBy!: g.name ?? '',
    };
  }

  void _scrollToMetrics() {
    if (!widget.atMetrics || _scrolled || _metrics == null) return;
    _scrolled = true;
    WidgetsBinding.instance.addPostFrameCallback((_) {
      final target = _metricsKey.currentContext;
      if (target != null && target.mounted) {
        Scrollable.ensureVisible(target, alignment: 0.1);
      }
    });
  }

  Future<void> _addMetric() async {
    final l10n = AppLocalizations.of(context);
    final chosen = _metrics ?? const <String>[];
    if (chosen.length >= maxTodayMetrics) {
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text(l10n.editTodayMetricsFull(maxTodayMetrics))),
      );
      return;
    }
    final picked = await showAppSheet<String>(
      context: context,
      isScrollControlled: true,
      builder: (_) => AddMetricSheet(chosen: chosen),
    );
    if (picked == null || !mounted) return;
    setState(() => _metrics = [...chosen, picked]);
    await _save();
  }

  Future<void> _save() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    try {
      await saveTodayLayout(
        ref,
        goals: _goals ?? const [],
        cards: _cards ?? allTodayCards(null),
        metrics: _metrics ?? defaultTodayMetrics,
      );
    } on Object {
      messenger.showSnackBar(SnackBar(content: Text(l10n.editTodaySaveFailed)));
    }
  }

  String _cardName(AppLocalizations l10n, String key) => switch (key) {
    'energy' => l10n.todayCardEnergy,
    'budget' => l10n.todayCardBudget,
    'macros' => l10n.todayCardMacros,
    'metrics' => l10n.todayCardMetrics,
    'timeline' => l10n.todayCardTimeline,
    'coach' => l10n.todayCardCoach,
    'session' => l10n.todayCardSession,
    'recap' => l10n.todayCardRecap,
    _ => key,
  };

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final date = apiDate(ref.watch(currentDayProvider));
    final goals = ref.watch(goalsProvider(date));
    final layout = ref.watch(todayLayoutProvider);
    _seed(goals.value, layout.value);
    if (layout.hasError && _cards == null) _cards = allTodayCards(null);
    if (layout.hasError && _metrics == null) {
      _metrics = [...defaultTodayMetrics];
    }
    _scrollToMetrics();
    final goalPlaces = _goals ?? const <GoalPlace>[];
    final cards = _cards;
    final metrics = _metrics;

    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.editToday),
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ).clearSystemBar(context),
          children: [
            Text(
              l10n.editTodayHint,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
            const SizedBox(height: TokenLayout.cardGap),
            if (goalPlaces.isNotEmpty) ...[
              _goalsCard(l10n, goalPlaces),
              const SizedBox(height: TokenLayout.cardGap),
            ],
            if (cards != null) _cardsCard(l10n, cards),
            if (cards == null) const Center(child: CircularProgressIndicator()),
            if (metrics != null) ...[
              const SizedBox(height: TokenLayout.cardGap),
              _metricsCard(l10n, metrics, _metricNames(l10n)),
            ],
          ],
        ),
      ),
    );
  }

  /// Every metric's name, and tiles saved under an older name for a
  /// session figure.
  Map<String, String> _metricNames(AppLocalizations l10n) {
    final sessions = ref.watch(sessionCatalogProvider).value;
    return {
      for (final m in todayMetricCatalog(
        l10n,
        ref.watch(measurementTypesProvider).value ?? const [],
        sessions: sessions,
      ))
        m.metric: m.label,
      // A tile saved under an older name for a session figure.
      for (final alias
          in sessions?.olderMetrics ?? const <SessionMetricAlias>[])
        if (alias.metric != null) alias.metric!: alias.label ?? alias.metric!,
    };
  }

  Widget _handle(int index) => ReorderableDragStartListener(
    index: index,
    child: const SizedBox.square(
      dimension: TokenLayout.minTouchTarget,
      child: Icon(
        LucideIcons.gripVertical,
        size: 18,
        color: TokenColors.textMuted,
      ),
    ),
  );

  Widget _row(
    AppLocalizations l10n, {
    required Key key,
    required int index,
    required String name,
    String? note,
    required bool shown,
    required ValueChanged<bool> onShown,
  }) => Padding(
    key: key,
    padding: const EdgeInsets.only(bottom: TokenSpace.s4),
    child: Row(
      children: [
        _handle(index),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(name, style: TokenText.body),
              if (note != null)
                Text(
                  note,
                  style: TokenText.caption.copyWith(
                    color: TokenColors.textMuted,
                  ),
                ),
            ],
          ),
        ),
        Semantics(
          label: l10n.editTodayShow(name),
          child: Switch(value: shown, onChanged: onShown),
        ),
      ],
    ),
  );

  /// A list dragged to reorder; each move is saved.
  Widget _reorderable<T>(Key key, List<T> items, List<Widget> children) =>
      ReorderableListView(
        key: key,
        shrinkWrap: true,
        physics: const NeverScrollableScrollPhysics(),
        buildDefaultDragHandles: false,
        onReorderItem: (from, to) {
          setState(() {
            final item = items.removeAt(from);
            items.insert(to, item);
          });
          _save();
        },
        children: children,
      );

  Widget _goalsCard(AppLocalizations l10n, List<GoalPlace> goalPlaces) =>
      GlassCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            SectionLabel(l10n.editTodayGoals),
            const SizedBox(height: TokenSpace.s8),
            _reorderable(const ValueKey('editTodayGoals'), _goals!, [
              for (final (i, place) in goalPlaces.indexed)
                _row(
                  l10n,
                  key: ValueKey('editGoal-${place.id}'),
                  index: i,
                  name: _names[place.id] ?? '',
                  note: (place.showOnToday ?? true)
                      ? null
                      : l10n.editTodayHiddenGoal,
                  shown: place.showOnToday ?? true,
                  onShown: (shown) {
                    setState(
                      () => _goals![i] = GoalPlace(
                        id: place.id,
                        showOnToday: shown,
                      ),
                    );
                    _save();
                  },
                ),
            ]),
          ],
        ),
      );

  Widget _cardsCard(AppLocalizations l10n, List<TodayCard> cards) => GlassCard(
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        SectionLabel(l10n.editTodayCards),
        const SizedBox(height: TokenSpace.s8),
        _reorderable(const ValueKey('editTodayCards'), _cards!, [
          for (final (i, card) in cards.indexed)
            _row(
              l10n,
              key: ValueKey('editCard-${card.key}'),
              index: i,
              name: _cardName(l10n, card.key),
              note: _cardNote(l10n, card),
              shown: card.shown ?? true,
              onShown: (shown) {
                setState(
                  // Set by hand, so it stops following the
                  // food rule (FR-TRD-12).
                  () => _cards![i] = TodayCard(
                    key: card.key,
                    shown: shown,
                    auto: false,
                  ),
                );
                _save();
              },
            ),
        ]),
      ],
    ),
  );

  String? _cardNote(AppLocalizations l10n, TodayCard card) {
    final covers = _covers[card.key];
    if (covers != null) return l10n.editTodayCovers(covers);
    if (foodTodayCards.contains(card.key) && (card.auto ?? false)) {
      return l10n.editTodayFoodCardAuto;
    }
    return null;
  }

  Widget _metricsCard(
    AppLocalizations l10n,
    List<String> metrics,
    Map<String, String> names,
  ) => GlassCard(
    key: _metricsKey,
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        SectionLabel(l10n.editTodayMetrics),
        const SizedBox(height: TokenSpace.s4),
        Text(
          metrics.isEmpty
              ? l10n.editTodayMetricsEmpty
              : l10n.editTodayMetricsHint(maxTodayMetrics),
          style: TokenText.caption.copyWith(color: TokenColors.textMuted),
        ),
        const SizedBox(height: TokenSpace.s8),
        _reorderable(const ValueKey('editTodayMetrics'), _metrics!, [
          for (final (i, metric) in metrics.indexed)
            _metricRow(l10n, i, metric, names[metric] ?? metric),
        ]),
        const SizedBox(height: TokenSpace.s4),
        TextButton.icon(
          key: const ValueKey('addMetric'),
          onPressed: _addMetric,
          icon: const Icon(LucideIcons.plus, size: 16),
          label: Text(l10n.editTodayAddMetric),
        ),
      ],
    ),
  );

  Widget _metricRow(AppLocalizations l10n, int i, String metric, String name) =>
      Padding(
        key: ValueKey('editMetric-$metric'),
        padding: const EdgeInsets.only(bottom: TokenSpace.s4),
        child: Row(
          children: [
            _handle(i),
            Expanded(child: Text(name, style: TokenText.body)),
            IconButton(
              key: ValueKey('removeMetric-$metric'),
              tooltip: l10n.editTodayRemoveMetric(name),
              icon: const Icon(
                LucideIcons.x,
                size: 18,
                color: TokenColors.textMuted,
              ),
              onPressed: () {
                setState(() => _metrics!.removeAt(i));
                _save();
              },
            ),
          ],
        ),
      );
}
