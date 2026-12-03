import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../api/api_providers.dart';
import '../../../api/generated/relentless_api.dart';
import '../../../l10n/app_localizations.dart';

/// Your own AI (SPEC §4.24): whether it can be connected here, the providers,
/// and the person's connection.
final ownAiStatusProvider = FutureProvider.autoDispose<OwnAiStatus>(
  (ref) => ref.watch(apiProvider).ownAi.getAiOwn(),
);

/// Whether Settings offers Your own AI: only when the server's switch is on
/// (FR-OWN-11). Hidden while loading or if the server can't say.
final ownAiOfferedProvider = Provider.autoDispose<bool>(
  (ref) => ref.watch(ownAiStatusProvider).value?.enabled ?? false,
);

/// The three tiers a connection names a model for (FR-OWN-02).
enum OwnAiTier { quick, everyday, strongest }

extension OwnAiModelsTiers on OwnAiModels {
  String model(OwnAiTier tier) => switch (tier) {
    OwnAiTier.quick => quick,
    OwnAiTier.everyday => everyday,
    OwnAiTier.strongest => strongest,
  };
}

extension OwnAiChecksTiers on OwnAiConnectionChecks {
  OwnAiModelAbilities? of(OwnAiTier tier) => switch (tier) {
    OwnAiTier.quick => quick,
    OwnAiTier.everyday => everyday,
    OwnAiTier.strongest => strongest,
  };
}

String tierName(AppLocalizations l10n, OwnAiTier tier) => switch (tier) {
  OwnAiTier.quick => l10n.ownAiTierQuick,
  OwnAiTier.everyday => l10n.ownAiTierEveryday,
  OwnAiTier.strongest => l10n.ownAiTierStrongest,
};

String tierUse(AppLocalizations l10n, OwnAiTier tier) => switch (tier) {
  OwnAiTier.quick => l10n.ownAiTierQuickUse,
  OwnAiTier.everyday => l10n.ownAiTierEverydayUse,
  OwnAiTier.strongest => l10n.ownAiTierStrongestUse,
};

/// What a group of features needs from a model (FR-OWN-04).
enum OwnAiNeed { nothingSpecial, tools, images, documents }

/// Where a group of features runs.
enum OwnAiWhere {
  /// On the person's own AI.
  yours,

  /// Some on theirs, some not: one tier's model can and another can't.
  partly,

  /// On Relentless's AI, under the monthly budget.
  relentless,

  /// Not at all: the person chose to turn them off.
  off,
}

/// Where features with [need] run on [connection] (FR-OWN-04). A need is met
/// by a tier's model when its check showed it; the server decides each
/// request by its tier, so a need met by some tiers and not others runs
/// partly on each.
OwnAiWhere whereItRuns(
  OwnAiNeed need,
  OwnAiStatusConnection connection, {
  required bool providerReadsDocuments,
}) {
  final fallback = connection.whenUnable == OwnAiConnectionWhenUnable.off
      ? OwnAiWhere.off
      : OwnAiWhere.relentless;
  final checks = connection.checks;
  bool can(OwnAiModelAbilities? a) =>
      (a?.answers ?? false) &&
      switch (need) {
        OwnAiNeed.nothingSpecial => true,
        OwnAiNeed.tools => a?.tools ?? false,
        OwnAiNeed.images => a?.images ?? false,
        OwnAiNeed.documents => providerReadsDocuments,
      };
  if (checks == null) return fallback;
  final met = [for (final tier in OwnAiTier.values) can(checks.of(tier))];
  if (met.every((m) => m)) return OwnAiWhere.yours;
  if (met.any((m) => m)) return OwnAiWhere.partly;
  return fallback;
}

/// The features, grouped by what they need (FR-OWN-04).
List<(OwnAiNeed, String)> featureGroups(AppLocalizations l10n) => [
  (OwnAiNeed.tools, l10n.ownAiFeaturesTools),
  (OwnAiNeed.images, l10n.ownAiFeaturesImages),
  (OwnAiNeed.documents, l10n.ownAiFeaturesDocuments),
  (OwnAiNeed.nothingSpecial, l10n.ownAiFeaturesOther),
];

String whereWords(AppLocalizations l10n, OwnAiWhere where, String provider) =>
    switch (where) {
      OwnAiWhere.yours => l10n.ownAiWhereYours(provider),
      OwnAiWhere.partly => l10n.ownAiWherePartly(provider),
      OwnAiWhere.relentless => l10n.ownAiWhereRelentless,
      OwnAiWhere.off => l10n.ownAiWhereOff,
    };
