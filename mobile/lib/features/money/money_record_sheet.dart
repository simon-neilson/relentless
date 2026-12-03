import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/gradient_button.dart';
import '../stats/stats_format.dart';
import 'money_data.dart';

/// A record typed by hand (FR-MON-04): money out or in, from one of your
/// accounts, on a day that has happened. The category is optional: your rules
/// and the starter words place it when it's left out (FR-MON-05).
class MoneyRecordSheet extends ConsumerStatefulWidget {
  const MoneyRecordSheet({super.key, required this.accounts});

  final List<MoneyAccountView> accounts;

  @override
  ConsumerState<MoneyRecordSheet> createState() => _MoneyRecordSheetState();
}

class _MoneyRecordSheetState extends ConsumerState<MoneyRecordSheet> {
  final _amount = TextEditingController();
  final _description = TextEditingController();
  late String? _account = _firstAccount();
  var _out = true;
  late var _day = DateUtils.dateOnly(ref.read(clockProvider)());
  String? _category;
  String? _error;

  String? _firstAccount() {
    final byHand = widget.accounts.where((a) => a.keptByHand == true);
    return (byHand.isNotEmpty ? byHand.first : widget.accounts.firstOrNull)?.id;
  }

  @override
  void dispose() {
    _amount.dispose();
    _description.dispose();
    super.dispose();
  }

  Future<void> _pickDay() async {
    final now = DateUtils.dateOnly(ref.read(clockProvider)());
    final picked = await showDatePicker(
      context: context,
      initialDate: _day,
      firstDate: now.subtract(const Duration(days: 400)),
      lastDate: now,
    );
    if (picked != null) setState(() => _day = picked);
  }

  void _save() {
    final l10n = AppLocalizations.of(context);
    final cents = moneyCents(_amount.text);
    final description = _description.text.trim();
    if (_account == null || cents == null || description.isEmpty) {
      setState(() => _error = l10n.moneyRecordNeeds);
      return;
    }
    Navigator.of(context).pop(
      MoneyTransactionRequest(
        accountId: _account,
        amountCents: _out ? -cents : cents,
        occurredOn: ApiDate.of(_day),
        description: description,
        categoryId: _category,
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final categories =
        ref.watch(moneyCategoriesProvider).value ?? const <MoneyCategoryView>[];
    final wanted = _out ? 'SPENDING' : 'INCOME';
    final choices = [
      for (final c in categories)
        if (c.archived != true && c.kind == wanted) c,
    ];
    return ListView(
      shrinkWrap: true,
      padding: EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s20,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ),
      children: [
        Text(l10n.moneyRecordTitle, style: TokenText.title),
        const SizedBox(height: TokenSpace.s16),
        if (widget.accounts.isEmpty)
          Text(
            l10n.moneyNoAccounts,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          )
        else ...[
          DropdownButtonFormField<String>(
            initialValue: _account,
            decoration: InputDecoration(labelText: l10n.moneyRecordAccount),
            items: [
              for (final a in widget.accounts)
                DropdownMenuItem(value: a.id, child: Text(a.name ?? '')),
            ],
            onChanged: (value) => setState(() => _account = value),
          ),
          const SizedBox(height: TokenSpace.s12),
          SegmentedButton<bool>(
            segments: [
              ButtonSegment(value: true, label: Text(l10n.moneyRecordOut)),
              ButtonSegment(value: false, label: Text(l10n.moneyRecordIn)),
            ],
            selected: {_out},
            onSelectionChanged: (chosen) => setState(() {
              _out = chosen.single;
              _category = null;
            }),
          ),
          const SizedBox(height: TokenSpace.s12),
          TextField(
            controller: _amount,
            keyboardType: const TextInputType.numberWithOptions(decimal: true),
            decoration: InputDecoration(
              labelText: l10n.moneyRecordAmount,
              prefixText: r'$',
            ),
          ),
          const SizedBox(height: TokenSpace.s12),
          TextField(
            controller: _description,
            maxLength: 200,
            decoration: InputDecoration(
              labelText: l10n.moneyRecordDescription,
              hintText: l10n.moneyRecordDescriptionHint,
            ),
          ),
          DropdownButtonFormField<String?>(
            initialValue: _category,
            decoration: InputDecoration(labelText: l10n.moneyRecordCategory),
            items: [
              DropdownMenuItem(
                value: null,
                child: Text(l10n.moneyRecordCategoryAuto),
              ),
              for (final c in choices)
                DropdownMenuItem(value: c.id, child: Text(c.name ?? '')),
            ],
            onChanged: (value) => setState(() => _category = value),
          ),
          const SizedBox(height: TokenSpace.s12),
          ListTile(
            contentPadding: EdgeInsets.zero,
            title: Text(l10n.moneyRecordDay),
            trailing: Text(
              MaterialLocalizations.of(context).formatMediumDate(_day),
            ),
            onTap: _pickDay,
          ),
          if (_error != null) ...[
            const SizedBox(height: TokenSpace.s8),
            Text(
              _error!,
              style: TokenText.bodyS.copyWith(color: TokenColors.statusError),
            ),
          ],
          const SizedBox(height: TokenSpace.s16),
          GradientButton(label: l10n.moneyRecordSave, onPressed: _save),
        ],
      ],
    );
  }
}
