import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import 'money_data.dart';

final _day = DateFormat('d MMM');

/// The app's own link a provider sends the person back to after consent
/// (FR-MON-17), with a state and a code.
const moneyFeedsReturnScheme = 'relentless';

/// Your bank feeds. Opening Money fetches any that are due (FR-MON-17), so
/// records arrive on their own; the month's figures refresh after.
final bankFeedsProvider = FutureProvider.autoDispose<BankFeedsResponse>((
  ref,
) async {
  final feeds = await ref
      .watch(apiProvider)
      .money
      .postMoneyFeedsSync(ifDue: true);
  if (_live(feeds)) {
    ref
      ..invalidate(moneySummaryProvider)
      ..invalidate(moneyRecordsProvider);
  }
  return feeds;
});

bool _live(BankFeedsResponse feeds) => (feeds.feeds ?? const []).any(
  (f) =>
      f.status == BankFeedViewStatus.active ||
      f.status == BankFeedViewStatus.expiring,
);

/// Pulling to refresh: fetches every feed now, then the figures.
Future<void> refreshBankFeeds(WidgetRef ref) async {
  try {
    await ref.read(apiProvider).money.postMoneyFeedsSync(ifDue: false);
  } on Object {
    // A feed that can't be reached keeps what arrived; the card says when
    // it last fetched.
  }
  ref.invalidate(bankFeedsProvider);
}

/// Connect your bank, or the feeds you have: when each last fetched, a
/// consent nearing its end, and disconnecting (FR-MON-17). Shows nothing
/// while feeds aren't offered to this person.
class MoneyFeedsCard extends ConsumerWidget {
  const MoneyFeedsCard({super.key});

  Future<void> _connect(BuildContext context, WidgetRef ref) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final api = ref.read(apiProvider).money;
    try {
      final started = await api.postMoneyFeedsConnect();
      final url = Uri.parse(started.url ?? '');
      if (url.scheme != moneyFeedsReturnScheme) {
        // INTEGRATION(money-feeds): open the provider's consent pages in the
        // browser and finish when its link back to the app arrives.
        messenger.showSnackBar(SnackBar(content: Text(l10n.moneyFeedsSoon)));
        return;
      }
      // The consent came straight back to the app (the sandbox bank).
      await api.postMoneyFeedsComplete(
        body: BankFeedCompleteRequest(
          state: url.queryParameters['state'] ?? '',
          code: url.queryParameters['code'] ?? '',
        ),
      );
      ref
        ..invalidate(bankFeedsProvider)
        ..invalidate(moneySummaryProvider)
        ..invalidate(moneyRecordsProvider);
      messenger.showSnackBar(SnackBar(content: Text(l10n.moneyFeedsConnected)));
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  Future<void> _disconnect(
    BuildContext context,
    WidgetRef ref,
    BankFeedView feed,
  ) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final keep = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(l10n.moneyFeedsDisconnectTitle),
        content: Text(l10n.moneyFeedsDisconnectBody),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(),
            child: Text(l10n.moneyFeedsCancel),
          ),
          TextButton(
            onPressed: () => Navigator.of(context).pop(false),
            child: Text(l10n.moneyFeedsDeleteRecords),
          ),
          TextButton(
            onPressed: () => Navigator.of(context).pop(true),
            child: Text(l10n.moneyFeedsKeepRecords),
          ),
        ],
      ),
    );
    if (keep == null || feed.id == null) return;
    try {
      await ref
          .read(apiProvider)
          .money
          .deleteMoneyFeedsById(id: feed.id!, keepRecords: keep);
      ref
        ..invalidate(bankFeedsProvider)
        ..invalidate(moneySummaryProvider)
        ..invalidate(moneyRecordsProvider);
      messenger.showSnackBar(
        SnackBar(content: Text(l10n.moneyFeedsDisconnected)),
      );
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final feeds = ref.watch(bankFeedsProvider).value;
    if (feeds == null) return const SizedBox.shrink();
    final shown = [
      for (final f in feeds.feeds ?? const <BankFeedView>[])
        if (f.status != BankFeedViewStatus.ended) f,
    ];
    if (shown.isEmpty && feeds.available != true) {
      return const SizedBox.shrink();
    }
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          for (final f in shown) ...[
            _FeedRow(feed: f, onDisconnect: () => _disconnect(context, ref, f)),
            const SizedBox(height: TokenSpace.s12),
          ],
          if (shown.isEmpty)
            Padding(
              padding: const EdgeInsets.only(bottom: TokenSpace.s8),
              child: Text(
                l10n.moneyFeedsAbout,
                style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
              ),
            ),
          if (feeds.available == true)
            TextButton.icon(
              onPressed: () => _connect(context, ref),
              icon: const Icon(LucideIcons.landmark),
              label: Text(
                shown.isEmpty ? l10n.moneyFeedsConnect : l10n.moneyFeedsAnother,
              ),
            ),
        ],
      ),
    );
  }
}

class _FeedRow extends StatelessWidget {
  const _FeedRow({required this.feed, required this.onDisconnect});

  final BankFeedView feed;
  final VoidCallback onDisconnect;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final names = [
      for (final a in feed.accounts ?? const <BankFeedAccountView>[])
        a.name ?? '',
    ].join(', ');
    final ends = DateTime.tryParse(feed.consentEndsOn ?? '');
    final synced = feed.lastSyncedAt?.toLocal();
    final line = switch (feed.status) {
      BankFeedViewStatus.failed => l10n.moneyFeedsFailed,
      BankFeedViewStatus.expiring when ends != null => l10n.moneyFeedsEnding(
        _day.format(ends),
      ),
      _ when synced != null => l10n.moneyFeedsSynced(
        DateFormat.jm().format(synced),
        _day.format(synced),
      ),
      _ => l10n.moneyFeedsNotYet,
    };
    final warn =
        feed.status == BankFeedViewStatus.failed ||
        feed.status == BankFeedViewStatus.expiring;
    return Row(
      children: [
        const Icon(LucideIcons.landmark),
        const SizedBox(width: TokenSpace.s12),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(names.isEmpty ? l10n.moneyFeedsBank : names),
              Text(
                line,
                style: TokenText.bodyS.copyWith(
                  color: warn
                      ? TokenColors.statusWarning
                      : TokenColors.textMuted,
                ),
              ),
            ],
          ),
        ),
        IconButton(
          tooltip: l10n.moneyFeedsDisconnect,
          onPressed: onDisconnect,
          icon: const Icon(LucideIcons.unlink),
        ),
      ],
    );
  }
}
