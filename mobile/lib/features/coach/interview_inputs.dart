import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';

/// What the person has entered for one interview question, whatever its
/// type (FR-INT-02). It turns into the [AnswerRequest] the API wants, and
/// says when there's enough to send.
class AnswerDraft extends ChangeNotifier {
  AnswerDraft(this.question, {this.noneWords = 'None'}) {
    for (final controller in [text, number, numberHigh]) {
      controller.addListener(notifyListeners);
    }
    if (type == 'list') addRow();
  }

  final InterviewViewQuestion question;

  final text = TextEditingController();
  final number = TextEditingController();
  final numberHigh = TextEditingController();
  final choices = <String>{};
  final rows = <List<TextEditingController>>[];
  bool? yes;
  DateTime? date;
  DateTime? dateTo;

  /// For a list: the words sent when it's left empty, such as "None". An
  /// empty list is an answer, that there's nothing to list, so it covers the
  /// question's item as fully as a filled one (FR-INT-02).
  final String noneWords;

  static final _iso = DateFormat('yyyy-MM-dd');

  String get type => question.type ?? 'short_text';

  List<String> get fields => question.fields ?? const [];

  void toggle(String value) {
    if (type == 'single_choice') {
      choices
        ..clear()
        ..add(value);
    } else if (!choices.remove(value)) {
      choices.add(value);
    }
    notifyListeners();
  }

  void setYes(bool value) {
    yes = value;
    notifyListeners();
  }

  void setDate(DateTime? value, {bool end = false}) {
    if (end) {
      dateTo = value;
    } else {
      date = value;
    }
    notifyListeners();
  }

  void addRow() {
    final row = [
      for (final _ in fields.isEmpty ? const [''] : fields)
        TextEditingController()..addListener(notifyListeners),
    ];
    rows.add(row);
    notifyListeners();
  }

  void removeRow(int index) {
    for (final controller in rows.removeAt(index)) {
      controller.dispose();
    }
    notifyListeners();
  }

  static num? _number(TextEditingController controller) =>
      num.tryParse(controller.text.replaceAll(',', '').trim());

  List<String> get _rows => [
    for (final row in rows)
      if (row.any((c) => c.text.trim().isNotEmpty))
        row.map((c) => c.text.trim()).where((t) => t.isNotEmpty).join(' · '),
  ];

  /// The answer to send, or null while there isn't one yet.
  AnswerRequest? toRequest() {
    final id = question.id!;
    final detail = text.text.trim().isEmpty ? null : text.text.trim();
    return switch (type) {
      'single_choice' || 'multiple_choice' => _choiceRequest(id, detail),
      'yes_no' =>
        yes == null
            ? null
            : AnswerRequest(questionId: id, yes: yes, text: detail),
      'number' || 'range' => _numberRequest(id, detail),
      'date' || 'date_range' => _dateRequest(id, detail),
      'list' => _listRequest(id, detail),
      _ => detail == null ? null : AnswerRequest(questionId: id, text: detail),
    };
  }

  AnswerRequest? _choiceRequest(String id, String? detail) {
    if (choices.isEmpty && detail == null) return null;
    return AnswerRequest(
      questionId: id,
      choices: choices.isEmpty ? null : choices.toList(),
      text: detail,
    );
  }

  /// A number, or a range's low and high.
  AnswerRequest? _numberRequest(String id, String? detail) {
    final low = _number(number);
    if (low == null) return null;
    if (type == 'number') {
      return AnswerRequest(questionId: id, number: low, text: detail);
    }
    final high = _number(numberHigh);
    if (high == null) return null;
    return AnswerRequest(
      questionId: id,
      number: low,
      numberHigh: high,
      text: detail,
    );
  }

  /// A date, or a range of dates.
  AnswerRequest? _dateRequest(String id, String? detail) {
    final from = date;
    if (from == null) return null;
    if (type == 'date') {
      return AnswerRequest(
        questionId: id,
        date: _iso.format(from),
        text: detail,
      );
    }
    final to = dateTo;
    if (to == null) return null;
    return AnswerRequest(
      questionId: id,
      date: _iso.format(from),
      dateTo: _iso.format(to),
      text: detail,
    );
  }

  AnswerRequest _listRequest(String id, String? detail) {
    final rows = _rows;
    if (rows.isEmpty && detail == null) {
      return AnswerRequest(questionId: id, text: noneWords);
    }
    return AnswerRequest(
      questionId: id,
      rows: rows.isEmpty ? null : rows,
      text: detail,
    );
  }

  @override
  void dispose() {
    text.dispose();
    number.dispose();
    numberHigh.dispose();
    for (final row in rows) {
      for (final controller in row) {
        controller.dispose();
      }
    }
    super.dispose();
  }
}

/// The input best suited to a question (FR-INT-02): chips for choices, a
/// number with its unit, a range, dates, yes or no, text, or a list builder.
class QuestionInput extends StatelessWidget {
  const QuestionInput({super.key, required this.draft, this.enabled = true});

  final AnswerDraft draft;
  final bool enabled;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return ListenableBuilder(
      listenable: draft,
      builder: (context, _) => Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: switch (draft.type) {
          'single_choice' || 'multiple_choice' => [
            _choices(),
            const SizedBox(height: TokenSpace.s12),
            _text(l10n.interviewAddDetail),
          ],
          'yes_no' => [
            Wrap(
              spacing: TokenSpace.s8,
              children: [
                ChoiceChip(
                  label: Text(l10n.interviewYes),
                  selected: draft.yes == true,
                  onSelected: enabled ? (_) => draft.setYes(true) : null,
                ),
                ChoiceChip(
                  label: Text(l10n.interviewNo),
                  selected: draft.yes == false,
                  onSelected: enabled ? (_) => draft.setYes(false) : null,
                ),
              ],
            ),
            const SizedBox(height: TokenSpace.s12),
            _text(l10n.interviewAddDetail),
          ],
          'number' => [_number(draft.number, l10n.interviewYourAnswer)],
          'range' => [
            Row(
              children: [
                Expanded(child: _number(draft.number, l10n.interviewFrom)),
                const SizedBox(width: TokenSpace.s12),
                Expanded(child: _number(draft.numberHigh, l10n.interviewTo)),
              ],
            ),
          ],
          'date' => [_date(context, l10n.interviewPickDate, end: false)],
          'date_range' => [
            _date(context, l10n.interviewFrom, end: false),
            const SizedBox(height: TokenSpace.s8),
            _date(context, l10n.interviewTo, end: true),
          ],
          'list' => [
            Text(
              l10n.interviewListEmptyHint,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
            const SizedBox(height: TokenSpace.s12),
            ..._rows(l10n),
          ],
          'long_text' => [_text(l10n.interviewYourAnswer, lines: 5)],
          _ => [_text(l10n.interviewYourAnswer)],
        },
      ),
    );
  }

  Widget _choices() {
    return Wrap(
      spacing: TokenSpace.s8,
      runSpacing: TokenSpace.s8,
      children: [
        for (final option in draft.question.options ?? const <OptionView>[])
          if (draft.type == 'single_choice')
            ChoiceChip(
              label: Text(option.label ?? ''),
              selected: draft.choices.contains(option.value),
              onSelected: enabled ? (_) => draft.toggle(option.value!) : null,
            )
          else
            FilterChip(
              label: Text(option.label ?? ''),
              selected: draft.choices.contains(option.value),
              onSelected: enabled ? (_) => draft.toggle(option.value!) : null,
            ),
      ],
    );
  }

  Widget _text(String label, {int lines = 1}) {
    return TextField(
      controller: draft.text,
      enabled: enabled,
      minLines: lines,
      maxLines: lines == 1 ? 3 : 10,
      textCapitalization: TextCapitalization.sentences,
      decoration: InputDecoration(labelText: label),
    );
  }

  Widget _number(TextEditingController controller, String label) {
    final unit = draft.question.unit;
    return TextField(
      controller: controller,
      enabled: enabled,
      keyboardType: const TextInputType.numberWithOptions(
        decimal: true,
        signed: true,
      ),
      decoration: InputDecoration(
        labelText: label,
        suffixText: unit == null || unit.isEmpty ? null : unit,
      ),
    );
  }

  Widget _date(BuildContext context, String label, {required bool end}) {
    final value = end ? draft.dateTo : draft.date;
    final shown = value == null
        ? label
        : DateFormat('d MMM yyyy').format(value);
    return OutlinedButton.icon(
      icon: const Icon(LucideIcons.calendar),
      label: Text(shown),
      onPressed: !enabled
          ? null
          : () async {
              final now = DateTime.now();
              final picked = await showDatePicker(
                context: context,
                initialDate: value ?? now,
                firstDate: DateTime(now.year - 100),
                lastDate: DateTime(now.year + 20),
              );
              if (picked != null) draft.setDate(picked, end: end);
            },
    );
  }

  List<Widget> _rows(AppLocalizations l10n) {
    final fields = draft.fields;
    return [
      for (final (index, row) in draft.rows.indexed) ...[
        DecoratedBox(
          decoration: const BoxDecoration(
            color: TokenColors.surfacePill,
            borderRadius: BorderRadius.all(Radius.circular(TokenRadius.tile)),
          ),
          child: Padding(
            padding: const EdgeInsets.all(TokenSpace.s12),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                for (final (field, controller) in row.indexed)
                  TextField(
                    controller: controller,
                    enabled: enabled,
                    textCapitalization: TextCapitalization.sentences,
                    decoration: InputDecoration(
                      labelText: field < fields.length
                          ? fields[field]
                          : l10n.interviewYourAnswer,
                    ),
                  ),
                if (draft.rows.length > 1)
                  Align(
                    alignment: Alignment.centerRight,
                    child: TextButton(
                      onPressed: enabled ? () => draft.removeRow(index) : null,
                      child: Text(l10n.interviewRemoveRow),
                    ),
                  ),
              ],
            ),
          ),
        ),
        const SizedBox(height: TokenSpace.s8),
      ],
      Align(
        alignment: Alignment.centerLeft,
        child: TextButton.icon(
          icon: const Icon(LucideIcons.plus),
          label: Text(l10n.interviewAddRow),
          onPressed: enabled ? draft.addRow : null,
        ),
      ),
    ];
  }
}
