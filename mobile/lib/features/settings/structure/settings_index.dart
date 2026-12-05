import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../../api/generated/relentless_api.dart';
import '../../../l10n/app_localizations.dart';
import '../../../routing/app_routes.dart';
import 'catalog_settings.dart';
import 'setting_sheet.dart';
import 'settings_places.dart';
import 'settings_search.dart';

/// One of your own things that has settings, by its own name (FR-SET-08):
/// a session category, connected source, calendar feed, reminder you made
/// or person you share with. Each kind is a list; a new kind joins by adding
/// its list.
@immutable
class OwnThing {
  const OwnThing({
    required this.id,
    required this.icon,
    required this.name,
    required this.place,
    required this.location,
  });

  final String id;
  final IconData icon;
  final String name;
  final String place;
  final String location;
}

/// The anchor a More row has on its category's page (FR-SET-09).
String moreAnchor(String key) => 'setting.$key';

/// Everything Search settings can find, for this person now (FR-SET-08):
/// the categories, the phone's places, every server setting, your own
/// things and the known answers. Places hidden by the device, a demo
/// account or what's offered are left out; places the person can reach with
/// one change are kept, with why.
List<SettingsEntry> buildSettingsIndex({
  required AppLocalizations l10n,
  required SettingsReach reach,
  required List<SettingValue> settings,
  List<OwnThing> own = const [],
  required VoidCallback turnOnAdvanced,
  required void Function(String location) go,
}) {
  final index = _SettingsIndex(
    l10n: l10n,
    reach: reach,
    turnOnAdvanced: turnOnAdvanced,
    go: go,
  );
  final phone = [
    for (final s in settings)
      if (onPhone(s) && s.key != null && s.category != null) s,
  ];
  final homes = {
    for (final s in phone)
      if (s.home != null) s.home,
  };
  return [
    ...index.categories(),
    ...index.places(homes),
    for (final s in phone) ?index.setting(s),
    for (final thing in own)
      SettingsEntry(
        id: thing.id,
        icon: thing.icon,
        name: thing.name,
        place: thing.place,
        location: thing.location,
      ),
    for (final (id, icon, name, also, answer) in settingAnswers)
      SettingsEntry(
        id: id,
        icon: icon,
        name: name(l10n),
        also: alsoWords(also(l10n)),
        place: l10n.settingsCatHelp,
        answer: answer(l10n),
      ),
  ];
}

/// Builds the index's entries for one person's reach.
class _SettingsIndex {
  const _SettingsIndex({
    required this.l10n,
    required this.reach,
    required this.turnOnAdvanced,
    required this.go,
  });

  final AppLocalizations l10n;
  final SettingsReach reach;
  final VoidCallback turnOnAdvanced;
  final void Function(String location) go;

  String _categoryTitle(SettingValueCategory c) => categoryDef(c).title(l10n);
  bool _categoryShown(SettingValueCategory c) => categoryDef(c).shownFor(reach);

  /// Why a place can't be reached now, and the one change that fixes it.
  Unreachable? _unreachable(PlaceNeed need) => switch (need) {
    PlaceNeed.none => null,
    PlaceNeed.advanced when !reach.advanced => Unreachable(
      l10n.settingsWhyAdvanced,
      fixLabel: l10n.settingsFixTurnOn,
      fix: turnOnAdvanced,
    ),
    PlaceNeed.appLock when !reach.appLockOn => Unreachable(
      l10n.settingsWhyAppLockOff,
      fixLabel: l10n.settingsFixShowMe,
      fix: () => go(placeAt('appLock')!.location),
    ),
    PlaceNeed.watch when !reach.watchShown => Unreachable(
      l10n.settingsWhyWatch,
      fixLabel: l10n.settingsFixShowMe,
      fix: () => go(
        categoryDef(SettingValueCategory.devices)
            .route(at: moreAnchor('watch.enabled')),
      ),
    ),
    _ => null,
  };

  String _placeOf(SettingPlace place) {
    final category = _categoryTitle(place.category);
    final section = place.section?.call(l10n);
    return section == null ? category : '$category › $section';
  }

  List<SettingsEntry> categories() => [
    for (final category in settingsCategories)
      if (category.shownFor(reach))
        SettingsEntry(
          id: 'category.${category.id.name}',
          icon: category.icon,
          name: category.title(l10n),
          place: l10n.profileTitle,
          location: category.route(),
        ),
  ];

  /// The phone's places, less those a server setting calls home.
  List<SettingsEntry> places(Set<String?> homes) => [
    for (final place in settingPlaces)
      if (!place.hiddenFor(reach) &&
          _categoryShown(place.category) &&
          !homes.contains(place.anchor))
        SettingsEntry(
          id: 'place.${place.anchor}',
          icon: place.icon,
          name: place.name(l10n),
          also: alsoWords(place.also(l10n)),
          place: _placeOf(place),
          description: place.description?.call(l10n),
          location: place.location,
          unreachable: _unreachable(place.need),
        ),
  ];

  /// A server setting: at its home place, in its category's More, or under
  /// Every setting; null when it's hidden.
  SettingsEntry? setting(SettingValue s) {
    if (!_categoryShown(s.category!)) return null;
    if (s.home case final home?) {
      final place = placeAt(home);
      if (place == null || place.hiddenFor(reach)) return null;
      return _entry(
        s,
        icon: place.icon,
        place: _placeOf(place),
        location: place.location,
        unreachable: _unreachable(place.need),
      );
    }
    if (everyday(s)) {
      return _entry(
        s,
        place: '${_categoryTitle(s.category!)} › ${l10n.settingsMore}',
        location: categoryDef(s.category!).route(at: moreAnchor(s.key!)),
      );
    }
    return SettingsEntry(
      id: 'setting.${s.key}',
      icon: LucideIcons.slidersHorizontal,
      name: s.title ?? s.key!,
      also: s.also ?? const [],
      place:
          '${_categoryTitle(SettingValueCategory.help)} › '
          '${l10n.settingsEverySetting}',
      description: plainDescription(s.description),
      settingKey: s.key,
      value: settingValueText(l10n, s, s.value),
      everyday: false,
      unreachable: _unreachable(PlaceNeed.advanced),
    );
  }

  SettingsEntry _entry(
    SettingValue s, {
    IconData icon = LucideIcons.slidersHorizontal,
    required String place,
    required String location,
    Unreachable? unreachable,
  }) => SettingsEntry(
    id: 'setting.${s.key}',
    icon: icon,
    name: s.title ?? s.key!,
    also: s.also ?? const [],
    place: place,
    description: plainDescription(s.description),
    location: location,
    value: settingValueText(l10n, s, s.value),
    unreachable: unreachable,
  );
}

/// Your own things, as found: session categories, sources, calendar feeds,
/// your reminders and people you share with (FR-SET-08).
List<OwnThing> ownThings({
  required AppLocalizations l10n,
  List<SessionCategoryView> categories = const [],
  List<SourceView> sources = const [],
  List<CalendarFeedView> feeds = const [],
  List<(String id, String name)> reminders = const [],
  List<SharingEntry> shares = const [],
}) => [
  for (final c in categories)
    if (c.name != null && c.id != null)
      OwnThing(
        id: 'own.category.${c.id}',
        icon: LucideIcons.shapes,
        name: c.name!,
        place: '${l10n.settingsCatTraining} › ${l10n.settingsPlaceSession}',
        location: AppRoutes.trainKinds,
      ),
  for (final s in sources)
    if (s.name != null && s.key != null)
      OwnThing(
        id: 'own.source.${s.key}',
        icon: LucideIcons.plug,
        name: s.name!,
        place: '${l10n.settingsCatDevices} › ${l10n.settingsPlaceSource}',
        location: AppRoutes.source(s.key!),
      ),
  for (final f in feeds)
    if (f.name != null && f.id != null)
      OwnThing(
        id: 'own.feed.${f.id}',
        icon: LucideIcons.calendarRange,
        name: f.name!,
        place: '${l10n.settingsCatDevices} › ${l10n.settingsPlaceFeed}',
        location: AppRoutes.calendarFeed(f.id!),
      ),
  for (final (id, name) in reminders)
    OwnThing(
      id: 'own.reminder.$id',
      icon: LucideIcons.bellPlus,
      name: name,
      place: '${l10n.settingsCatNotifications} › ${l10n.settingsPlaceReminder}',
      location: placeAt('reminders.own')!.location,
    ),
  for (final share in shares)
    if (share.manager?.displayName case final name? when share.id != null)
      OwnThing(
        id: 'own.person.${share.id}',
        icon: LucideIcons.users,
        name: name,
        place: '${l10n.settingsCatPrivacy} › ${l10n.settingsPlacePerson}',
        location: placeAt('sharing')!.location,
      ),
];
