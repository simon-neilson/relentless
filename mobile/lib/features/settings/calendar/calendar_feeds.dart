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
import '../../train/session_kinds_providers.dart';

/// Your calendar feeds (SPEC FR-SRC-08): calendars you subscribe to by their
/// iCal link, whose dates show as Coming up.
final calendarFeedsProvider = FutureProvider.autoDispose<CalendarFeedsResponse>(
  (ref) async => ref.watch(apiProvider).calendarFeeds.getCalendarFeeds(),
);

/// What's coming up over the next week, read on opening Today. A feed not read
/// for a while is read first, on the server.
final comingUpProvider = FutureProvider.autoDispose<ComingUpResponse>(
  (ref) async => ref.watch(apiProvider).calendarFeeds.getComingUp(days: 7),
);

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

/// Why a feed's last read failed, in the person's words.
String calendarFeedError(AppLocalizations l10n, String? code) => switch (code) {
  'NOT_FOUND' => l10n.calendarErrorNotFound,
  'UNREACHABLE' || 'TIMEOUT' => l10n.calendarErrorUnreachable,
  'NOT_A_CALENDAR' => l10n.calendarErrorNotACalendar,
  'TOO_BIG' => l10n.calendarErrorTooBig,
  _ => l10n.calendarErrorRefused,
};

/// One line on where a feed stands.
String calendarFeedStatus(AppLocalizations l10n, CalendarFeedView feed) {
  if (feed.status == CalendarFeedViewStatus.failing) {
    return calendarFeedError(l10n, feed.lastError);
  }
  final read = feed.lastReadAt;
  return l10n.calendarFeedStatus(
    feed.host ?? '',
    read == null ? '' : DateFormat('d MMM, HH:mm').format(read.toLocal()),
    feed.itemCount ?? 0,
  );
}

/// Settings → Sources → Calendar feeds: what's read and why first
/// (FR-SRC-02), then each calendar and Add a calendar.
class CalendarFeedsScreen extends ConsumerWidget {
  const CalendarFeedsScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final feeds = ref.watch(calendarFeedsProvider);
    final muted = TokenText.body.copyWith(color: TokenColors.textMuted);
    return _page(context, l10n.calendarFeedsTitle, switch (feeds) {
      AsyncData(:final value) => ListView(
        padding: _padding(context),
        children: [
          SectionLabel(l10n.sourceReads),
          const SizedBox(height: TokenSpace.s8),
          Text(l10n.calendarFeedsReads, style: TokenText.body),
          const SizedBox(height: TokenSpace.s16),
          SectionLabel(l10n.sourceWhy),
          const SizedBox(height: TokenSpace.s8),
          Text(l10n.calendarFeedsWhy, style: TokenText.body),
          const SizedBox(height: TokenSpace.s8),
          Text(l10n.calendarFeedsNeverSessions, style: muted),
          const SizedBox(height: TokenSpace.s8),
          Text(l10n.calendarFeedsOwnLink, style: muted),
          const SizedBox(height: TokenSpace.s16),
          if (value.feeds?.isNotEmpty ?? false) ...[
            GlassCard(
              padding: EdgeInsets.zero,
              child: Column(
                children: [
                  for (final feed in value.feeds!)
                    ListTile(
                      key: ValueKey('calendarFeed-${feed.id}'),
                      leading: Icon(
                        feed.status == CalendarFeedViewStatus.failing
                            ? LucideIcons.calendarX
                            : LucideIcons.calendarDays,
                      ),
                      title: Text(feed.name ?? ''),
                      subtitle: Text(calendarFeedStatus(l10n, feed)),
                      trailing: const Icon(LucideIcons.chevronRight),
                      onTap: () =>
                          context.push(AppRoutes.calendarFeed(feed.id ?? '')),
                    ),
                ],
              ),
            ),
            const SizedBox(height: TokenSpace.s16),
          ],
          if ((value.feeds?.length ?? 0) < (value.maxFeeds ?? 10))
            GradientButton(
              key: const ValueKey('calendarFeeds.add'),
              label: l10n.calendarFeedAdd,
              onPressed: () => context.push(AppRoutes.calendarFeedAdd),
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

/// Adding a calendar, or changing one: its link (when adding), a name, the
/// category it relates to, and which of its items come in. A new calendar is
/// read before it's saved, so a link that doesn't work says why at once.
class CalendarFeedFormScreen extends ConsumerStatefulWidget {
  const CalendarFeedFormScreen({super.key, this.feedId});

  /// The feed being changed; null to add one.
  final String? feedId;

  @override
  ConsumerState<CalendarFeedFormScreen> createState() =>
      _CalendarFeedFormScreenState();
}

class _CalendarFeedFormScreenState
    extends ConsumerState<CalendarFeedFormScreen> {
  final _name = TextEditingController();
  final _link = TextEditingController();
  final _only = TextEditingController();
  final _leaveOut = TextEditingController();
  String? _categoryId;
  bool _leaveOutRepeats = true;
  bool _busy = false;
  bool _loaded = false;
  String? _error;

  @override
  void dispose() {
    _name.dispose();
    _link.dispose();
    _only.dispose();
    _leaveOut.dispose();
    super.dispose();
  }

  static List<String> _words(String text) => [
    for (final w in text.split(','))
      if (w.trim().isNotEmpty) w.trim(),
  ];

  void _fill(CalendarFeedView feed) {
    if (_loaded) return;
    _loaded = true;
    _name.text = feed.name ?? '';
    _categoryId = feed.categoryId;
    _leaveOutRepeats = feed.leaveOutRepeats ?? true;
    _only.text = (feed.onlyWords ?? const []).join(', ');
    _leaveOut.text = (feed.leaveOutWords ?? const []).join(', ');
  }

  Future<void> _run(Future<void> Function() work) async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await work();
      ref
        ..invalidate(calendarFeedsProvider)
        ..invalidate(comingUpProvider);
      if (mounted) context.pop();
    } catch (e) {
      if (mounted) {
        setState(
          () =>
              _error = ApiProblem.from(e).message(AppLocalizations.of(context)),
        );
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _save() {
    final api = ref.read(apiProvider).calendarFeeds;
    final id = widget.feedId;
    return _run(() async {
      if (id == null) {
        await api.postCalendarFeeds(
          body: AddCalendarFeedRequest(
            name: _name.text.trim(),
            link: _link.text.trim(),
            categoryId: _categoryId,
            leaveOutRepeats: _leaveOutRepeats,
            onlyWords: _words(_only.text),
            leaveOutWords: _words(_leaveOut.text),
          ),
        );
      } else {
        await api.putCalendarFeedsById(
          id: id,
          body: UpdateCalendarFeedRequest(
            name: _name.text.trim(),
            categoryId: _categoryId,
            leaveOutRepeats: _leaveOutRepeats,
            onlyWords: _words(_only.text),
            leaveOutWords: _words(_leaveOut.text),
          ),
        );
      }
    });
  }

  Future<void> _remove() => _run(() async {
    await ref
        .read(apiProvider)
        .calendarFeeds
        .deleteCalendarFeedsById(id: widget.feedId!);
  });

  Future<void> _readNow() => _run(() async {
    await ref
        .read(apiProvider)
        .calendarFeeds
        .postCalendarFeedsByIdRead(id: widget.feedId!);
  });

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final adding = widget.feedId == null;
    final feed = adding
        ? null
        : ref
              .watch(calendarFeedsProvider)
              .value
              ?.feeds
              ?.where((f) => f.id == widget.feedId)
              .firstOrNull;
    if (feed != null) _fill(feed);
    final categories = ref.watch(sessionCategoriesProvider).value ?? const [];
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    final ready =
        !_busy &&
        _name.text.trim().isNotEmpty &&
        (!adding || _link.text.trim().isNotEmpty);
    return _page(
      context,
      adding ? l10n.calendarFeedAdd : (feed?.name ?? l10n.calendarFeedsTitle),
      ListView(
        padding: _padding(context),
        children: [
          if (feed != null) ...[
            Text(calendarFeedStatus(l10n, feed), style: muted),
            const SizedBox(height: TokenSpace.s16),
          ],
          GlassCard(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                if (adding) ...[
                  TextField(
                    key: const ValueKey('calendarFeed.link'),
                    controller: _link,
                    keyboardType: TextInputType.url,
                    autocorrect: false,
                    enableSuggestions: false,
                    onChanged: (_) => setState(() {}),
                    decoration: InputDecoration(
                      labelText: l10n.calendarFeedLink,
                      hintText: 'webcal:// or https://',
                    ),
                  ),
                  const SizedBox(height: TokenSpace.s8),
                  Text(l10n.calendarFeedLinkHint, style: muted),
                  const SizedBox(height: TokenSpace.s16),
                ],
                TextField(
                  key: const ValueKey('calendarFeed.name'),
                  controller: _name,
                  maxLength: 60,
                  onChanged: (_) => setState(() {}),
                  decoration: InputDecoration(
                    labelText: l10n.calendarFeedName,
                    hintText: l10n.calendarFeedNameHint,
                  ),
                ),
                const SizedBox(height: TokenSpace.s8),
                DropdownButtonFormField<String?>(
                  key: const ValueKey('calendarFeed.category'),
                  initialValue: categories.any((c) => c.id == _categoryId)
                      ? _categoryId
                      : null,
                  decoration: InputDecoration(
                    labelText: l10n.calendarFeedCategory,
                  ),
                  items: [
                    DropdownMenuItem(
                      value: null,
                      child: Text(l10n.calendarFeedNoCategory),
                    ),
                    for (final c in categories)
                      DropdownMenuItem(value: c.id, child: Text(c.name ?? '')),
                  ],
                  onChanged: (v) => setState(() => _categoryId = v),
                ),
              ],
            ),
          ),
          const SizedBox(height: TokenSpace.s16),
          SectionLabel(l10n.calendarFeedWhatComesIn),
          const SizedBox(height: TokenSpace.s8),
          GlassCard(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                SwitchListTile(
                  key: const ValueKey('calendarFeed.repeats'),
                  contentPadding: EdgeInsets.zero,
                  value: _leaveOutRepeats,
                  title: Text(l10n.calendarFeedLeaveOutRepeats),
                  subtitle: Text(l10n.calendarFeedLeaveOutRepeatsHint),
                  onChanged: (v) => setState(() => _leaveOutRepeats = v),
                ),
                TextField(
                  key: const ValueKey('calendarFeed.only'),
                  controller: _only,
                  decoration: InputDecoration(
                    labelText: l10n.calendarFeedOnlyWords,
                    hintText: l10n.calendarFeedOnlyWordsHint,
                  ),
                ),
                const SizedBox(height: TokenSpace.s8),
                TextField(
                  key: const ValueKey('calendarFeed.leaveOut'),
                  controller: _leaveOut,
                  decoration: InputDecoration(
                    labelText: l10n.calendarFeedLeaveOutWords,
                    hintText: l10n.calendarFeedWordsHint,
                  ),
                ),
              ],
            ),
          ),
          if (_error case final error?) ...[
            const SizedBox(height: TokenSpace.s16),
            ErrorMessage(error),
          ],
          const SizedBox(height: TokenSpace.s24),
          GradientButton(
            key: const ValueKey('calendarFeed.save'),
            label: adding ? l10n.calendarFeedReadAndAdd : l10n.calendarFeedSave,
            busy: _busy,
            onPressed: ready ? _save : null,
          ),
          if (!adding) ...[
            const SizedBox(height: TokenSpace.s8),
            Center(
              child: TextButton(
                key: const ValueKey('calendarFeed.readNow'),
                onPressed: _busy ? null : _readNow,
                child: Text(l10n.calendarFeedReadNow),
              ),
            ),
            Center(
              child: TextButton(
                key: const ValueKey('calendarFeed.remove'),
                onPressed: _busy ? null : _remove,
                child: Text(l10n.calendarFeedRemove),
              ),
            ),
            Text(l10n.calendarFeedRemoveHint, style: muted),
          ],
        ],
      ),
    );
  }
}
