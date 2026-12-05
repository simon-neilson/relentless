import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/device_store.dart';
import '../../../l10n/app_localizations.dart';
import '../../../theme/tokens.g.dart';
import '../../../ui/bottom_insets.dart';
import '../../../ui/glass_card.dart';
import '../../../ui/screen_background.dart';
import '../../../ui/section_label.dart';
import '../../problems/something_off_sheet.dart';
import '../../reminders/own_reminders.dart';
import '../../sharing/sharing_data.dart';
import '../../train/session_kinds_providers.dart';
import '../advanced_tools.dart';
import '../calendar/calendar_feeds.dart';
import '../sources/connected_sources.dart';
import 'catalog_settings.dart';
import 'setting_sheet.dart';
import 'settings_index.dart';
import 'settings_places.dart';
import 'settings_search.dart';

/// The last few picks, kept on the phone as ids only (FR-SET-08).
const _recentCount = 5;

/// What the empty field suggests, by entry id, when they're there.
const _suggested = [
  'place.details.gymWeight',
  'place.restVibrate',
  'place.healthConnect',
  'place.privacy.export',
];

/// Search settings, full screen with the keyboard up (FR-SET-08). It runs on
/// the phone: what's typed is never sent, logged or put in an error report,
/// unless the person sends it with Tell us.
class SettingsSearchScreen extends ConsumerStatefulWidget {
  const SettingsSearchScreen({super.key});

  @override
  ConsumerState<SettingsSearchScreen> createState() =>
      _SettingsSearchScreenState();
}

class _SettingsSearchScreenState extends ConsumerState<SettingsSearchScreen> {
  final _query = TextEditingController();

  @override
  void initState() {
    super.initState();
    _query.addListener(() => setState(() {}));
  }

  @override
  void dispose() {
    _query.dispose();
    super.dispose();
  }

  List<SettingsEntry> _index(AppLocalizations l10n) {
    final reach = SettingsReach.watch(ref);
    final own = ref.watch(ownRemindersProvider);
    return buildSettingsIndex(
      l10n: l10n,
      reach: reach,
      settings: ref.watch(catalogSettingsProvider).value ?? const [],
      own: ownThings(
        l10n: l10n,
        categories: ref.watch(sessionCategoriesProvider).value ?? const [],
        sources: reach.demo
            ? const []
            : ref.watch(sourcesProvider).value ?? const [],
        feeds: reach.demo
            ? const []
            : ref.watch(calendarFeedsProvider).value?.feeds ?? const [],
        reminders: [for (final r in own.reminders) (r.id, r.name)],
        shares: reach.demo
            ? const []
            : ref.watch(sharingProvider).value?.shares ?? const [],
      ),
      turnOnAdvanced: () => ref.read(advancedToolsProvider.notifier).set(true),
      go: (location) => context.push(location),
    );
  }

  List<String> get _recent =>
      ref
          .read(deviceStoreProvider)
          .getStringList(DeviceKeys.settingsSearchRecent) ??
      const [];

  Future<void> _remember(String id) => ref
      .read(deviceStoreProvider)
      .setStringList(
        DeviceKeys.settingsSearchRecent,
        [id, ..._recent.where((r) => r != id)].take(_recentCount).toList(),
      );

  Future<void> _open(SettingsEntry entry) async {
    await _remember(entry.id);
    if (!mounted) return;
    if (entry.answer case final answer?) {
      await showAppSheet<void>(
        context: context,
        builder: (context) => SafeArea(
          child: Padding(
            padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Text(entry.name, style: TokenText.title),
                const SizedBox(height: TokenSpace.s8),
                Text(answer, style: TokenText.body),
              ],
            ),
          ),
        ),
      );
      return;
    }
    if (entry.settingKey case final key?) {
      final setting = (ref.read(catalogSettingsProvider).value ?? const [])
          .where((s) => s.key == key)
          .firstOrNull;
      if (setting != null) await showSettingSheet(context, setting);
      return;
    }
    // Back returns here with the words kept.
    if (entry.location case final location?) await context.push(location);
    if (mounted) setState(() {});
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final index = _index(l10n);
    final query = _query.text.trim();
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          titleSpacing: 0,
          title: TextField(
            key: const ValueKey('settingsSearchInput'),
            controller: _query,
            autofocus: true,
            textInputAction: TextInputAction.search,
            decoration: InputDecoration(
              hintText: l10n.settingsSearch,
              border: InputBorder.none,
              enabledBorder: InputBorder.none,
              focusedBorder: InputBorder.none,
              filled: false,
              suffixIcon: query.isEmpty
                  ? null
                  : IconButton(
                      icon: const Icon(LucideIcons.x),
                      tooltip: MaterialLocalizations.of(context)
                          .deleteButtonTooltip,
                      onPressed: _query.clear,
                    ),
            ),
          ),
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ).clearSystemBar(context),
          keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.onDrag,
          children: query.isEmpty
              ? _empty(l10n, index)
              : _results(l10n, index, query),
        ),
      ),
    );
  }

  List<Widget> _empty(AppLocalizations l10n, List<SettingsEntry> index) {
    final byId = {for (final e in index) e.id: e};
    final recent = [for (final id in _recent) ?byId[id]];
    final suggested = [
      for (final id in _suggested)
        if (byId[id] case final entry? when !recent.contains(entry)) entry,
    ];
    return [
      if (recent.isNotEmpty) ...[
        SectionLabel(l10n.settingsSearchRecent),
        const SizedBox(height: TokenSpace.s8),
        _card([
          for (final e in recent) _row(l10n, SettingsHit(e, 0, const [])),
        ]),
        const SizedBox(height: TokenSpace.s24),
      ],
      if (suggested.isNotEmpty) ...[
        SectionLabel(l10n.settingsSearchTry),
        const SizedBox(height: TokenSpace.s8),
        _card([
          for (final e in suggested) _row(l10n, SettingsHit(e, 0, const [])),
        ]),
        const SizedBox(height: TokenSpace.s16),
      ],
      Text(
        l10n.settingsSearchOnPhone,
        textAlign: TextAlign.center,
        style: TokenText.caption.copyWith(color: TokenColors.textMuted),
      ),
    ];
  }

  List<Widget> _results(
    AppLocalizations l10n,
    List<SettingsEntry> index,
    String query,
  ) {
    final hits = searchSettings(index, query);
    if (hits.isEmpty) {
      return [
        const SizedBox(height: TokenSpace.s24),
        Text(
          l10n.settingsSearchNothing(query),
          textAlign: TextAlign.center,
          style: TokenText.body,
        ),
        const SizedBox(height: TokenSpace.s12),
        Center(
          child: TextButton.icon(
            icon: const Icon(LucideIcons.messageSquareWarning),
            label: Text(l10n.settingsSearchTellUs),
            onPressed: () => showSomethingOff(
              context,
              initialText: l10n.settingsSearchToldUs(query),
            ),
          ),
        ),
      ];
    }
    final reachable = hits.where((h) => h.entry.reachable).toList();
    final unreachable = hits.where((h) => !h.entry.reachable).toList();
    return [
      if (reachable.isNotEmpty)
        _card([for (final h in reachable) _row(l10n, h)]),
      if (unreachable.isNotEmpty) ...[
        const SizedBox(height: TokenSpace.s24),
        SectionLabel(l10n.settingsSearchUnavailable),
        const SizedBox(height: TokenSpace.s8),
        _card([for (final h in unreachable) _row(l10n, h)]),
      ],
    ];
  }

  Widget _card(List<Widget> rows) => GlassCard(
    padding: EdgeInsets.zero,
    child: Column(
      children: [
        for (final (i, row) in rows.indexed) ...[
          if (i > 0) const Divider(height: 1),
          row,
        ],
      ],
    ),
  );

  Widget _row(AppLocalizations l10n, SettingsHit hit) {
    final entry = hit.entry;
    final why = entry.unreachable;
    final place = [
      entry.place,
      if (hit.alsoWord case final word?) l10n.settingsSearchAlsoCalled(word),
      ?why?.why,
    ].join(' · ');
    final tile = ListTile(
      key: ValueKey('result.${entry.id}'),
      leading: Icon(entry.icon),
      title: _marked(entry.name, hit.marks),
      subtitle: Text(place, maxLines: 2, overflow: TextOverflow.ellipsis),
      trailing: switch ((why, entry.value)) {
        (Unreachable(:final fix?, :final fixLabel?), _) => TextButton(
          onPressed: () {
            fix();
            setState(() {});
          },
          child: Text(fixLabel),
        ),
        (null, final value?) => ConstrainedBox(
          constraints: const BoxConstraints(maxWidth: 110),
          child: Text(
            value,
            textAlign: TextAlign.end,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: TokenText.bodyS.copyWith(color: TokenColors.accentLight),
          ),
        ),
        _ => null,
      },
      onTap: why == null ? () => _open(entry) : null,
    );
    return why == null ? tile : Opacity(opacity: 0.55, child: tile);
  }

  Widget _marked(String name, List<(int, int)> marks) {
    if (marks.isEmpty) return Text(name);
    final spans = <TextSpan>[];
    var at = 0;
    for (final (start, end) in marks) {
      if (start < at) continue;
      if (start > at) spans.add(TextSpan(text: name.substring(at, start)));
      spans.add(
        TextSpan(
          text: name.substring(start, end),
          style: const TextStyle(
            fontWeight: FontWeight.w700,
            color: TokenColors.accentLight,
          ),
        ),
      );
      at = end;
    }
    if (at < name.length) spans.add(TextSpan(text: name.substring(at)));
    return Text.rich(TextSpan(children: spans));
  }
}
