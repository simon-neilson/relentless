import '../../l10n/app_localizations.dart';
import 'stats_format.dart';

/// An energy balance in words: "780 kcal deficit" or "120 kcal surplus".
///
/// Everywhere the app writes a balance, it's a number without a sign and the
/// word that says which way it goes, so a deficit never shows as −780 in one
/// place and 780 in another (app review, recommendation 2). Charts keep their
/// signed axis. A balance of zero, or none, reads as a deficit of 0, or the
/// missing dash.
String balanceInWords(AppLocalizations l10n, num? balance) {
  if (balance == null) return StatsFormat.missing;
  final amount = StatsFormat.whole(balance.abs());
  return balance > 0
      ? l10n.kcalSurplusAmount(amount)
      : l10n.kcalDeficitAmount(amount);
}
