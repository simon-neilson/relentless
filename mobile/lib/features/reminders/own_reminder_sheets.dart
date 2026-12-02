import 'dart:async';

import 'package:flutter/foundation.dart';

import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/gradient_button.dart';
import '../../ui/section_label.dart';
import '../log/log_date.dart';
import '../today/goals_data.dart';
import '../train/block_grid_screen.dart';
import 'own_reminders.dart';
import 'reminder_plan.dart';

/// [days] in a few words: "Every day", "Weekdays", "Weekends" or
/// "Mon, Wed, Fri".
String daysText(AppLocalizations l10n, Set<int> days) {
  if (days.length == 7) return l10n.reminderEveryDay;
  if (setEquals(days, const {1, 2, 3, 4, 5})) return l10n.reminderWeekdays;
  if (setEquals(days, const {6, 7})) return l10n.reminderWeekends;
  return [for (final day in (days.toList()..sort())) shortDay(day)].join(', ');
}

/// An ISO weekday's short name, Mon to Sun. 1 Jan 2024 was a Monday.
String shortDay(int weekday) =>
    DateFormat.E().format(DateTime(2024, 1, weekday));

/// [minuteOfDay] in the phone's 12 or 24-hour format.
String minuteText(BuildContext context, int minuteOfDay) =>
    _time(minuteOfDay).format(context);

TimeOfDay _time(int minuteOfDay) =>
    TimeOfDay(hour: minuteOfDay ~/ 60, minute: minuteOfDay % 60);

/// Adds a reminder of your own, or changes or removes [reminder]
/// (FR-NOT-03).
Future<void> showOwnReminderSheet(
  BuildContext context, {
  OwnReminder? reminder,
}) => showAppSheet<void>(
  context: context,
  isScrollControlled: true,
  builder: (_) => OwnReminderSheet(reminder: reminder),
);

class OwnReminderSheet extends ConsumerStatefulWidget {
  const OwnReminderSheet({super.key, this.reminder});

  /// Null for a new one.
  final OwnReminder? reminder;

  @override
  ConsumerState<OwnReminderSheet> createState() => _OwnReminderSheetState();
}

class _OwnReminderSheetState extends ConsumerState<OwnReminderSheet> {
  late final _name = TextEditingController(text: widget.reminder?.name ?? '');
  late Set<int> _days = {...?widget.reminder?.days};
  late int _minute = widget.reminder?.minuteOfDay ?? 18 * 60;
  late _Tie? _tie = switch (widget.reminder) {
    final r? when r.tied => _Tie(r.tie!, r.tieId!, r.tieName!),
    _ => null,
  };
  bool _busy = false;
  String? _problem;

  @override
  void initState() {
    super.initState();
    if (widget.reminder == null) _days = {1, 2, 3, 4, 5, 6, 7};
  }

  @override
  void dispose() {
    _name.dispose();
    super.dispose();
  }

  Future<void> _save() async {
    final l10n = AppLocalizations.of(context);
    final name = _name.text.trim();
    if (name.isEmpty) {
      return setState(() => _problem = l10n.reminderOwnNeedsName);
    }
    if (_days.isEmpty) {
      return setState(() => _problem = l10n.reminderOwnNeedsDay);
    }
    final tie = _tie;
    final reminder = OwnReminder(
      id: widget.reminder?.id ?? '',
      name: name,
      days: _days,
      minuteOfDay: _minute,
      tie: tie?.kind,
      tieId: tie?.id,
      tieName: tie?.name,
    );
    final controller = ref.read(ownRemindersProvider.notifier);
    await _run(
      () => widget.reminder == null
          ? controller.add(reminder)
          : controller.change(reminder),
    );
  }

  Future<void> _delete() => _run(
    () => ref.read(ownRemindersProvider.notifier).remove(widget.reminder!.id),
  );

  Future<void> _run(Future<void> Function() change) async {
    final l10n = AppLocalizations.of(context);
    setState(() {
      _busy = true;
      _problem = null;
    });
    try {
      await change();
      unawaited(HapticFeedback.lightImpact());
      if (mounted) Navigator.of(context).pop();
    } on Object catch (error) {
      if (mounted) {
        setState(() {
          _busy = false;
          _problem = ApiProblem.from(error).message(l10n);
        });
      }
    }
  }

  Future<void> _pickTime() async {
    final l10n = AppLocalizations.of(context);
    final chosen = await showTimePicker(
      context: context,
      initialTime: _time(_minute),
      helpText: l10n.reminderOwnTimeHelp,
    );
    if (chosen != null) {
      setState(() => _minute = chosen.hour * 60 + chosen.minute);
    }
  }

  Future<void> _pickTie() async {
    final picked = await showAppSheet<_TieChoice>(
      context: context,
      isScrollControlled: true,
      builder: (_) => const _TiePicker(),
    );
    if (picked != null) setState(() => _tie = picked.tie);
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    final tie = _tie;
    final problem = _problem;
    return ListView(
      shrinkWrap: true,
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s20,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ),
      children: [
        Text(
          widget.reminder == null ? l10n.reminderOwnNew : l10n.reminderOwnEdit,
          style: TokenText.title,
        ),
        const SizedBox(height: TokenSpace.s16),
        TextField(
          key: const ValueKey('ownReminder.name'),
          controller: _name,
          maxLength: 60,
          textCapitalization: TextCapitalization.sentences,
          decoration: InputDecoration(labelText: l10n.reminderOwnName),
        ),
        const SizedBox(height: TokenSpace.s8),
        Text(l10n.reminderOwnDays, style: muted),
        const SizedBox(height: TokenSpace.s4),
        _DayChips(
          days: _days,
          onChanged: (days) => setState(() => _days = days),
        ),
        const SizedBox(height: TokenSpace.s8),
        ListTile(
          key: const ValueKey('ownReminder.time'),
          contentPadding: EdgeInsets.zero,
          leading: const Icon(LucideIcons.clock),
          title: Text(l10n.reminderTime),
          trailing: Text(
            minuteText(context, _minute),
            style: TokenText.bodyS.copyWith(color: TokenColors.accentLight),
          ),
          onTap: _pickTime,
        ),
        ListTile(
          key: const ValueKey('ownReminder.tie'),
          contentPadding: EdgeInsets.zero,
          leading: Icon(switch (tie?.kind) {
            OwnReminderTie.habit => LucideIcons.circleCheck,
            OwnReminderTie.goal => LucideIcons.target,
            OwnReminderTie.session => LucideIcons.dumbbell,
            null => LucideIcons.house,
          }),
          title: Text(l10n.reminderOwnOpensLabel),
          subtitle:
              tie?.kind == OwnReminderTie.habit ||
                  tie?.kind == OwnReminderTie.session
              ? Text(l10n.reminderOwnSkips, style: muted)
              : null,
          trailing: ConstrainedBox(
            constraints: const BoxConstraints(maxWidth: 160),
            child: Text(
              tie?.name ?? l10n.reminderOwnOpensToday,
              overflow: TextOverflow.ellipsis,
              textAlign: TextAlign.end,
              style: TokenText.bodyS.copyWith(color: TokenColors.accentLight),
            ),
          ),
          onTap: _pickTie,
        ),
        if (problem != null) ...[
          const SizedBox(height: TokenSpace.s12),
          ErrorMessage(problem),
        ],
        const SizedBox(height: TokenSpace.s20),
        GradientButton(
          key: const ValueKey('ownReminder.save'),
          label: l10n.reminderOwnSave,
          busy: _busy,
          onPressed: _save,
        ),
        if (widget.reminder != null) ...[
          const SizedBox(height: TokenSpace.s8),
          TextButton.icon(
            onPressed: _busy ? null : _delete,
            icon: const Icon(
              LucideIcons.trash2,
              color: TokenColors.statusError,
            ),
            label: Text(
              l10n.reminderOwnDelete,
              style: const TextStyle(color: TokenColors.statusError),
            ),
          ),
        ],
      ],
    );
  }
}

/// The days of the week, Monday first, as chips to switch on and off.
class _DayChips extends StatelessWidget {
  const _DayChips({required this.days, required this.onChanged});

  final Set<int> days;
  final ValueChanged<Set<int>> onChanged;

  @override
  Widget build(BuildContext context) {
    return Wrap(
      spacing: TokenSpace.s4,
      runSpacing: TokenSpace.s4,
      children: [
        for (var day = 1; day <= 7; day++)
          FilterChip(
            key: ValueKey('day.$day'),
            label: Text(shortDay(day)),
            selected: days.contains(day),
            showCheckmark: false,
            onSelected: (on) =>
                onChanged(on ? {...days, day} : ({...days}..remove(day))),
          ),
      ],
    );
  }
}

@immutable
class _Tie {
  const _Tie(this.kind, this.id, this.name);

  final OwnReminderTie kind;
  final String id;
  final String name;
}

/// What the picker chose: a tie, or none for Today.
class _TieChoice {
  const _TieChoice(this.tie);

  final _Tie? tie;
}

/// What a reminder can open: Today, a habit to tick, a goal or a session of
/// the active block.
class _TiePicker extends ConsumerWidget {
  const _TiePicker();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final today = isoDate(todayBy(ref.watch(clockProvider)));
    final goals = ref.watch(goalsProvider(today)).value?.goals ?? const [];
    final sessions = ref.watch(blockGridProvider).value?.sessions ?? const [];
    final habits = [
      for (final goal in goals)
        if (goal.kind == GoalProgressKind.habit && goal.id != null) goal,
    ];
    final others = [
      for (final goal in goals)
        if (goal.kind != GoalProgressKind.habit && goal.id != null) goal,
    ];
    final named = [
      for (final s in sessions)
        if (s.sessionTemplateId != null) s,
    ];

    Widget option(IconData icon, String title, _Tie? tie) => ListTile(
      contentPadding: EdgeInsets.zero,
      leading: Icon(icon),
      title: Text(title),
      onTap: () => Navigator.of(context).pop(_TieChoice(tie)),
    );

    return ListView(
      shrinkWrap: true,
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s20,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ),
      children: [
        Text(l10n.reminderOwnPickTitle, style: TokenText.title),
        const SizedBox(height: TokenSpace.s8),
        option(LucideIcons.house, l10n.reminderOwnOpensToday, null),
        if (habits.isNotEmpty) ...[
          const SizedBox(height: TokenSpace.s12),
          SectionLabel(l10n.reminderOwnPickHabits),
          for (final goal in habits)
            option(
              LucideIcons.circleCheck,
              goal.name ?? '',
              _Tie(OwnReminderTie.habit, goal.id!, goal.name ?? ''),
            ),
        ],
        if (others.isNotEmpty) ...[
          const SizedBox(height: TokenSpace.s12),
          SectionLabel(l10n.reminderOwnPickGoals),
          for (final goal in others)
            option(
              LucideIcons.target,
              goal.name ?? '',
              _Tie(OwnReminderTie.goal, goal.id!, goal.name ?? ''),
            ),
        ],
        if (named.isNotEmpty) ...[
          const SizedBox(height: TokenSpace.s12),
          SectionLabel(l10n.reminderOwnPickSessions),
          for (final session in named)
            option(
              LucideIcons.dumbbell,
              session.name ?? '',
              _Tie(
                OwnReminderTie.session,
                session.sessionTemplateId!,
                session.name ?? '',
              ),
            ),
        ],
        if (goals.isEmpty && named.isEmpty) ...[
          const SizedBox(height: TokenSpace.s12),
          Text(
            l10n.reminderOwnPickNone,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
        ],
      ],
    );
  }
}

/// Adds a quiet period, or changes or removes the one at [index]
/// (FR-NOT-04).
Future<void> showQuietHoursSheet(BuildContext context, {int? index}) =>
    showAppSheet<void>(
      context: context,
      isScrollControlled: true,
      builder: (_) => QuietHoursSheet(index: index),
    );

class QuietHoursSheet extends ConsumerStatefulWidget {
  const QuietHoursSheet({super.key, this.index});

  /// Which of the quiet periods it changes; null for a new one.
  final int? index;

  @override
  ConsumerState<QuietHoursSheet> createState() => _QuietHoursSheetState();
}

class _QuietHoursSheetState extends ConsumerState<QuietHoursSheet> {
  late final QuietSpan? _was = switch (widget.index) {
    final i? => ref.read(ownRemindersProvider).quietHours.elementAtOrNull(i),
    null => null,
  };
  // Overnight, every day, until it's changed.
  late Set<int> _days = {...?_was?.days};
  late int _start = _was?.startMinute ?? 22 * 60;
  late int _end = _was?.endMinute ?? 7 * 60;
  bool _busy = false;
  String? _problem;

  @override
  void initState() {
    super.initState();
    if (_was == null) _days = {1, 2, 3, 4, 5, 6, 7};
  }

  Future<void> _save() async {
    final l10n = AppLocalizations.of(context);
    if (_days.isEmpty) {
      return setState(() => _problem = l10n.reminderOwnNeedsDay);
    }
    if (_start == _end) {
      return setState(() => _problem = l10n.reminderQuietSameTime);
    }
    final span = QuietSpan(days: _days, startMinute: _start, endMinute: _end);
    final all = [...ref.read(ownRemindersProvider).quietHours];
    if (widget.index case final i? when i < all.length) {
      all[i] = span;
    } else {
      all.add(span);
    }
    await _run(all);
  }

  Future<void> _delete() async {
    final all = [...ref.read(ownRemindersProvider).quietHours];
    if (widget.index case final i? when i < all.length) all.removeAt(i);
    await _run(all);
  }

  Future<void> _run(List<QuietSpan> all) async {
    final l10n = AppLocalizations.of(context);
    setState(() {
      _busy = true;
      _problem = null;
    });
    try {
      await ref.read(ownRemindersProvider.notifier).setQuietHours(all);
      unawaited(HapticFeedback.lightImpact());
      if (mounted) Navigator.of(context).pop();
    } on Object catch (error) {
      if (mounted) {
        setState(() {
          _busy = false;
          _problem = ApiProblem.from(error).message(l10n);
        });
      }
    }
  }

  Future<void> _pick({required bool start}) async {
    final l10n = AppLocalizations.of(context);
    final chosen = await showTimePicker(
      context: context,
      initialTime: _time(start ? _start : _end),
      helpText: start ? l10n.reminderQuietFromHelp : l10n.reminderQuietToHelp,
    );
    if (chosen == null) return;
    final minute = chosen.hour * 60 + chosen.minute;
    setState(() => start ? _start = minute : _end = minute);
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    final accent = TokenText.bodyS.copyWith(color: TokenColors.accentLight);
    final problem = _problem;
    return ListView(
      shrinkWrap: true,
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s20,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ),
      children: [
        Text(l10n.reminderQuietTitle, style: TokenText.title),
        const SizedBox(height: TokenSpace.s16),
        Text(l10n.reminderOwnDays, style: muted),
        const SizedBox(height: TokenSpace.s4),
        _DayChips(
          days: _days,
          onChanged: (days) => setState(() => _days = days),
        ),
        const SizedBox(height: TokenSpace.s8),
        ListTile(
          key: const ValueKey('quiet.from'),
          contentPadding: EdgeInsets.zero,
          leading: const Icon(LucideIcons.moon),
          title: Text(l10n.reminderQuietFrom),
          trailing: Text(minuteText(context, _start), style: accent),
          onTap: () => _pick(start: true),
        ),
        ListTile(
          key: const ValueKey('quiet.to'),
          contentPadding: EdgeInsets.zero,
          leading: const Icon(LucideIcons.sunrise),
          title: Text(l10n.reminderQuietTo),
          subtitle: _end < _start
              ? Text(l10n.reminderQuietOvernight, style: muted)
              : null,
          trailing: Text(minuteText(context, _end), style: accent),
          onTap: () => _pick(start: false),
        ),
        if (problem != null) ...[
          const SizedBox(height: TokenSpace.s12),
          ErrorMessage(problem),
        ],
        const SizedBox(height: TokenSpace.s20),
        GradientButton(
          key: const ValueKey('quiet.save'),
          label: l10n.reminderOwnSave,
          busy: _busy,
          onPressed: _save,
        ),
        if (_was != null) ...[
          const SizedBox(height: TokenSpace.s8),
          TextButton.icon(
            onPressed: _busy ? null : _delete,
            icon: const Icon(
              LucideIcons.trash2,
              color: TokenColors.statusError,
            ),
            label: Text(
              l10n.reminderQuietDelete,
              style: const TextStyle(color: TokenColors.statusError),
            ),
          ),
        ],
      ],
    );
  }
}
