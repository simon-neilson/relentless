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
import 'goals_data.dart';
import 'today_data.dart';

/// Edit Today (FR-GOAL-06): your goals in priority order, each shown on Today
/// or not, then Today's standard cards in order, each shown or hidden. Drag
/// to reorder. Each change is saved as it's made.
class EditTodayScreen extends ConsumerStatefulWidget {
  const EditTodayScreen({super.key});

  @override
  ConsumerState<EditTodayScreen> createState() => _EditTodayScreenState();
}

class _EditTodayScreenState extends ConsumerState<EditTodayScreen> {
  List<GoalPlace>? _goals;
  Map<String, String> _names = {};
  Map<String, String> _covers = {};
  List<TodayCard>? _cards;

  void _seed(GoalsResponse? goals, TodayLayout? layout) {
    if (_goals == null && goals != null) {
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
    if (_cards == null && layout != null) _cards = allTodayCards(layout);
  }

  Future<void> _save() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    try {
      await saveTodayLayout(
        ref,
        goals: _goals ?? const [],
        cards: _cards ?? allTodayCards(null),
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
    'vitals' => l10n.todayCardVitals,
    'session' => l10n.todayCardSession,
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
    final goalPlaces = _goals ?? const <GoalPlace>[];
    final cards = _cards;

    Widget handle(int index) => ReorderableDragStartListener(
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

    Widget row({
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
          handle(index),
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
              GlassCard(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    SectionLabel(l10n.editTodayGoals),
                    const SizedBox(height: TokenSpace.s8),
                    ReorderableListView(
                      key: const ValueKey('editTodayGoals'),
                      shrinkWrap: true,
                      physics: const NeverScrollableScrollPhysics(),
                      buildDefaultDragHandles: false,
                      onReorderItem: (from, to) {
                        setState(() {
                          final item = _goals!.removeAt(from);
                          _goals!.insert(to, item);
                        });
                        _save();
                      },
                      children: [
                        for (final (i, place) in goalPlaces.indexed)
                          row(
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
                      ],
                    ),
                  ],
                ),
              ),
              const SizedBox(height: TokenLayout.cardGap),
            ],
            if (cards != null)
              GlassCard(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    SectionLabel(l10n.editTodayCards),
                    const SizedBox(height: TokenSpace.s8),
                    ReorderableListView(
                      key: const ValueKey('editTodayCards'),
                      shrinkWrap: true,
                      physics: const NeverScrollableScrollPhysics(),
                      buildDefaultDragHandles: false,
                      onReorderItem: (from, to) {
                        setState(() {
                          final item = _cards!.removeAt(from);
                          _cards!.insert(to, item);
                        });
                        _save();
                      },
                      children: [
                        for (final (i, card) in cards.indexed)
                          row(
                            key: ValueKey('editCard-${card.key}'),
                            index: i,
                            name: _cardName(l10n, card.key),
                            note: _covers[card.key] == null
                                ? null
                                : l10n.editTodayCovers(_covers[card.key]!),
                            shown: card.shown ?? true,
                            onShown: (shown) {
                              setState(
                                () => _cards![i] = TodayCard(
                                  key: card.key,
                                  shown: shown,
                                ),
                              );
                              _save();
                            },
                          ),
                      ],
                    ),
                  ],
                ),
              ),
            if (cards == null) const Center(child: CircularProgressIndicator()),
          ],
        ),
      ),
    );
  }
}
