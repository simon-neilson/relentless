import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../stats/stats_format.dart';

/// A session category's panel that shows the Money screen above its
/// sessions (FR-MON-13).
const moneyPanel = 'money';

/// Your money settings (SPEC §4.25), or null when the server doesn't offer
/// Money yet: its switch is off, so nothing about money shows (FR-MON-01).
final moneySettingsProvider = FutureProvider.autoDispose<MoneySettingsView?>((
  ref,
) async {
  try {
    return await ref.watch(apiProvider).money.getMoneySettings();
  } on DioException catch (error) {
    if (error.response?.statusCode == 404) return null;
    rethrow;
  }
});

/// Whether the server offers Money, so Settings can show its switch.
final moneyOfferedProvider = Provider.autoDispose<bool>(
  (ref) => ref.watch(moneySettingsProvider).value != null,
);

/// Whether the person has turned Money on (FR-MON-01).
final moneyOnProvider = Provider.autoDispose<bool>(
  (ref) => ref.watch(moneySettingsProvider).value?.enabled ?? false,
);

/// This money month on the Money screen (FR-MON-12).
final moneySummaryProvider = FutureProvider.autoDispose<MoneySummaryResponse>(
  (ref) => ref.watch(apiProvider).money.getMoneySummary(),
);

/// Your categories, to name a record's and to choose one for a typed record.
final moneyCategoriesProvider =
    FutureProvider.autoDispose<List<MoneyCategoryView>>((ref) async {
      final response = await ref.watch(apiProvider).money.getMoneyCategories();
      return response.categories ?? const [];
    });

/// Your budgets (FR-MON-11), to change the one the Money screen shows.
final moneyBudgetsProvider = FutureProvider.autoDispose<List<MoneyBudgetView>>((
  ref,
) async {
  final response = await ref.watch(apiProvider).money.getMoneyBudgets();
  return response.budgets ?? const [];
});

/// How many days of records the Money screen lists.
const moneyRecordDays = 30;

/// The last [moneyRecordDays] days of records, newest first.
final moneyRecordsProvider =
    FutureProvider.autoDispose<List<MoneyTransactionView>>((ref) async {
      final today = ref.watch(clockProvider)();
      final response = await ref
          .watch(apiProvider)
          .money
          .getMoneyTransactions(
            from: ApiDate.of(
              today.subtract(const Duration(days: moneyRecordDays)),
            ),
            to: ApiDate.of(today),
          );
      return response.transactions ?? const [];
    });

final _whole = NumberFormat.currency(
  locale: 'en_AU',
  symbol: r'$',
  decimalDigits: 0,
);
final _exact = NumberFormat.currency(
  locale: 'en_AU',
  symbol: r'$',
  decimalDigits: 2,
);

/// Whole dollars, such as $1,840, for figures and bars.
String moneyWhole(num? cents) =>
    cents == null ? StatsFormat.missing : _minus(_whole.format(cents / 100));

/// Dollars and cents, such as −$18.40, for a record.
String moneyExact(num? cents) =>
    cents == null ? StatsFormat.missing : _minus(_exact.format(cents / 100));

/// A true minus sign, as the rest of the app shows one.
String _minus(String text) => text.replaceFirst('-', '\u2212');

/// Cents from what was typed, such as "18.40" or "\$1,200"; null when it
/// isn't an amount.
int? moneyCents(String text) {
  final cleaned = text.replaceAll(RegExp(r'[\s$,]'), '');
  if (!RegExp(r'^\d+(\.\d{1,2})?$').hasMatch(cleaned)) return null;
  final cents = (double.parse(cleaned) * 100).round();
  return cents > 0 ? cents : null;
}
