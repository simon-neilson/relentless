import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';
import 'conversation.dart';
import 'entry_view.dart';
import 'log_date.dart';

/// How a question was answered: [shown] in words for the chat, and one of
/// [value], [skipped] or [confirmed] for the API.
typedef QuestionAnswer = ({
  String shown,
  Object? value,
  bool? skipped,
  bool? confirmed,
});

/// A question from the coach as native controls, not text (NFR-UX-02,
/// FR-NLI-06): quick-answer pills for choices, a number field with its unit,
/// yes or no, a date picker, or a text field. A confirmation shows what will
/// change, with Confirm and Cancel. Once answered, only the question stays.
class QuestionCard extends StatelessWidget {
  const QuestionCard({
    super.key,
    required this.question,
    required this.open,
    required this.onAnswer,
  });

  final CoachQuestion question;

  /// Whether it can still be answered.
  final bool open;

  final ValueChanged<QuestionAnswer> onAnswer;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final why = question.why;
    final confirm = question.type == QuestionType.confirm;
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(
            question.prompt,
            style: TokenText.bodyS.copyWith(
              fontWeight: FontWeight.w600,
              color: open ? TokenColors.textPrimary : TokenColors.textMuted,
            ),
          ),
          if (why != null && why.isNotEmpty && (open || confirm)) ...[
            const SizedBox(height: TokenSpace.s4),
            Text(
              why,
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ],
          if (confirm) ...[
            const SizedBox(height: TokenSpace.s10),
            _Preview(question.preview),
          ],
          if (open) ...[
            const SizedBox(height: TokenSpace.s12),
            _Controls(question: question, onAnswer: onAnswer),
            if (question.allowSkip && !confirm)
              Align(
                alignment: AlignmentDirectional.centerEnd,
                child: TextButton(
                  onPressed: () => onAnswer((
                    shown: l10n.logSkipped,
                    value: null,
                    skipped: true,
                    confirmed: null,
                  )),
                  child: Text(l10n.logSkip),
                ),
              ),
          ],
        ],
      ),
    );
  }
}

/// The controls for the question's type.
class _Controls extends StatelessWidget {
  const _Controls({required this.question, required this.onAnswer});

  final CoachQuestion question;
  final ValueChanged<QuestionAnswer> onAnswer;

  void _value(String shown, Object? value) =>
      onAnswer((shown: shown, value: value, skipped: null, confirmed: null));

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return switch (question.type) {
      QuestionType.singleChoice => Wrap(
        spacing: TokenSpace.s8,
        runSpacing: TokenSpace.s8,
        children: [
          for (final option in question.options)
            QuickAnswer(
              label: option.label,
              onTap: () => _value(option.label, option.value),
            ),
        ],
      ),
      QuestionType.multipleChoice => _MultipleChoice(
        options: question.options,
        onDone: (chosen) => _value(
          chosen.map((option) => option.label).join(', '),
          [for (final option in chosen) option.value],
        ),
      ),
      QuestionType.yesNo => Wrap(
        spacing: TokenSpace.s8,
        children: [
          QuickAnswer(
            label: l10n.logYes,
            onTap: () => _value(l10n.logYes, true),
          ),
          QuickAnswer(
            label: l10n.logNo,
            onTap: () => _value(l10n.logNo, false),
          ),
        ],
      ),
      QuestionType.number => _NumberAnswer(
        question: question,
        onAnswer: _value,
      ),
      QuestionType.range => _RangeAnswer(question: question, onAnswer: _value),
      QuestionType.date => Align(
        alignment: AlignmentDirectional.centerStart,
        child: QuickAnswer(
          label: l10n.logPickDate,
          onTap: () async {
            final now = DateTime.now();
            final picked = await showDatePicker(
              context: context,
              initialDate: now,
              firstDate: DateTime(now.year - 5),
              lastDate: DateTime(now.year + 1, 12, 31),
            );
            if (picked != null) {
              _value(
                DateFormat('EEE d MMM yyyy').format(picked),
                isoDate(picked),
              );
            }
          },
        ),
      ),
      QuestionType.dateRange => Align(
        alignment: AlignmentDirectional.centerStart,
        child: QuickAnswer(
          label: l10n.logPickDates,
          onTap: () async {
            final now = DateTime.now();
            final picked = await showDateRangePicker(
              context: context,
              firstDate: DateTime(now.year - 5),
              lastDate: DateTime(now.year + 1, 12, 31),
            );
            if (picked != null) {
              final shown = DateFormat('d MMM yyyy');
              _value(
                '${shown.format(picked.start)} – ${shown.format(picked.end)}',
                {'from': isoDate(picked.start), 'to': isoDate(picked.end)},
              );
            }
          },
        ),
      ),
      QuestionType.shortText || QuestionType.longText => _TextAnswer(
        long: question.type == QuestionType.longText,
        onAnswer: (text) => _value(text, text),
      ),
      QuestionType.confirm => Row(
        children: [
          Expanded(
            child: OutlinedButton(
              onPressed: () => onAnswer((
                shown: l10n.logCancelled,
                value: null,
                skipped: null,
                confirmed: false,
              )),
              child: Text(MaterialLocalizations.of(context).cancelButtonLabel),
            ),
          ),
          const SizedBox(width: TokenSpace.s12),
          Expanded(
            child: GradientButton(
              label: l10n.logConfirm,
              onPressed: () => onAnswer((
                shown: l10n.logConfirmed,
                value: null,
                skipped: null,
                confirmed: true,
              )),
            ),
          ),
        ],
      ),
    };
  }
}

/// A 40 px pill for a quick answer (DESIGN.md §6, QuickAnswers).
class QuickAnswer extends StatelessWidget {
  const QuickAnswer({
    super.key,
    required this.label,
    required this.onTap,
    this.selected = false,
  });

  final String label;
  final VoidCallback? onTap;
  final bool selected;

  @override
  Widget build(BuildContext context) {
    const shape = StadiumBorder();
    return Semantics(
      button: true,
      selected: selected,
      child: Material(
        type: MaterialType.transparency,
        child: InkWell(
          customBorder: shape,
          onTap: onTap,
          child: Container(
            constraints: const BoxConstraints(
              minHeight: TokenLayout.minTouchTarget,
            ),
            padding: const EdgeInsets.symmetric(horizontal: TokenSpace.s16),
            decoration: ShapeDecoration(
              shape: StadiumBorder(
                side: BorderSide(
                  color: selected
                      ? TokenColors.accentLight
                      : TokenColors.borderGlass,
                ),
              ),
              color: selected
                  ? TokenColors.userBubbleFill
                  : TokenColors.surfacePill,
            ),
            child: Row(
              mainAxisSize: MainAxisSize.min,
              children: [Flexible(child: Text(label, style: TokenText.bodyS))],
            ),
          ),
        ),
      ),
    );
  }
}

class _MultipleChoice extends StatefulWidget {
  const _MultipleChoice({required this.options, required this.onDone});

  final List<({String value, String label})> options;
  final ValueChanged<List<({String value, String label})>> onDone;

  @override
  State<_MultipleChoice> createState() => _MultipleChoiceState();
}

class _MultipleChoiceState extends State<_MultipleChoice> {
  final _chosen = <String>{};

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Wrap(
          spacing: TokenSpace.s8,
          runSpacing: TokenSpace.s8,
          children: [
            for (final option in widget.options)
              QuickAnswer(
                label: option.label,
                selected: _chosen.contains(option.value),
                onTap: () => setState(() {
                  if (!_chosen.remove(option.value)) _chosen.add(option.value);
                }),
              ),
          ],
        ),
        const SizedBox(height: TokenSpace.s8),
        TextButton(
          onPressed: _chosen.isEmpty
              ? null
              : () => widget.onDone([
                  for (final option in widget.options)
                    if (_chosen.contains(option.value)) option,
                ]),
          child: Text(l10n.logDone),
        ),
      ],
    );
  }
}

/// A number in the question's unit, checked against its min and max.
class _NumberAnswer extends StatefulWidget {
  const _NumberAnswer({required this.question, required this.onAnswer});

  final CoachQuestion question;
  final void Function(String shown, Object? value) onAnswer;

  @override
  State<_NumberAnswer> createState() => _NumberAnswerState();
}

class _NumberAnswerState extends State<_NumberAnswer> {
  final _field = TextEditingController();
  String? _error;

  @override
  void dispose() {
    _field.dispose();
    super.dispose();
  }

  void _submit() {
    final l10n = AppLocalizations.of(context);
    final value = num.tryParse(_field.text.trim());
    final error = _check(l10n, widget.question, value);
    setState(() => _error = error);
    if (error != null || value == null) return;
    final unit = widget.question.unit;
    widget.onAnswer(
      unit == null ? shownNumber(value) : '${shownNumber(value)} $unit',
      value,
    );
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Expanded(
          child: TextField(
            controller: _field,
            keyboardType: const TextInputType.numberWithOptions(
              decimal: true,
              signed: true,
            ),
            onSubmitted: (_) => _submit(),
            decoration: InputDecoration(
              hintText: l10n.logNumberHint,
              suffixText: widget.question.unit,
              errorText: _error,
            ),
          ),
        ),
        const SizedBox(width: TokenSpace.s8),
        TextButton(onPressed: _submit, child: Text(l10n.logSendAnswer)),
      ],
    );
  }
}

/// From and to, in the question's unit.
class _RangeAnswer extends StatefulWidget {
  const _RangeAnswer({required this.question, required this.onAnswer});

  final CoachQuestion question;
  final void Function(String shown, Object? value) onAnswer;

  @override
  State<_RangeAnswer> createState() => _RangeAnswerState();
}

class _RangeAnswerState extends State<_RangeAnswer> {
  final _from = TextEditingController();
  final _to = TextEditingController();
  String? _error;

  @override
  void dispose() {
    _from.dispose();
    _to.dispose();
    super.dispose();
  }

  void _submit() {
    final l10n = AppLocalizations.of(context);
    final from = num.tryParse(_from.text.trim());
    final to = num.tryParse(_to.text.trim());
    var error =
        _check(l10n, widget.question, from) ??
        _check(l10n, widget.question, to);
    if (error == null && from! > to!) error = l10n.logRangeBackwards;
    setState(() => _error = error);
    if (error != null) return;
    final unit = widget.question.unit;
    final shown = '${shownNumber(from!)}–${shownNumber(to!)}';
    widget.onAnswer(unit == null ? shown : '$shown $unit', {
      'from': from,
      'to': to,
    });
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    InputDecoration decoration(String label) =>
        InputDecoration(labelText: label, suffixText: widget.question.unit);
    const keyboard = TextInputType.numberWithOptions(decimal: true);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Row(
          children: [
            Expanded(
              child: TextField(
                controller: _from,
                keyboardType: keyboard,
                decoration: decoration(l10n.logFrom),
              ),
            ),
            const SizedBox(width: TokenSpace.s12),
            Expanded(
              child: TextField(
                controller: _to,
                keyboardType: keyboard,
                decoration: decoration(l10n.logTo),
              ),
            ),
          ],
        ),
        if (_error case final error?) ...[
          const SizedBox(height: TokenSpace.s4),
          Text(
            error,
            style: TokenText.caption.copyWith(color: TokenColors.statusError),
          ),
        ],
        Align(
          alignment: AlignmentDirectional.centerEnd,
          child: TextButton(
            onPressed: _submit,
            child: Text(l10n.logSendAnswer),
          ),
        ),
      ],
    );
  }
}

String? _check(AppLocalizations l10n, CoachQuestion question, num? value) {
  if (value == null) return l10n.logNumberNeeded;
  final min = question.min;
  final max = question.max;
  if (min != null && value < min) return l10n.logAtLeast(shownNumber(min));
  if (max != null && value > max) return l10n.logAtMost(shownNumber(max));
  return null;
}

class _TextAnswer extends StatefulWidget {
  const _TextAnswer({required this.long, required this.onAnswer});

  final bool long;
  final ValueChanged<String> onAnswer;

  @override
  State<_TextAnswer> createState() => _TextAnswerState();
}

class _TextAnswerState extends State<_TextAnswer> {
  final _field = TextEditingController();

  @override
  void dispose() {
    _field.dispose();
    super.dispose();
  }

  void _submit() {
    final text = _field.text.trim();
    if (text.isNotEmpty) widget.onAnswer(text);
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Row(
      crossAxisAlignment: CrossAxisAlignment.end,
      children: [
        Expanded(
          child: TextField(
            controller: _field,
            minLines: widget.long ? 3 : 1,
            maxLines: widget.long ? 6 : 1,
            maxLength: widget.long ? 4000 : 300,
            textInputAction: widget.long
                ? TextInputAction.newline
                : TextInputAction.send,
            onSubmitted: widget.long ? null : (_) => _submit(),
            decoration: InputDecoration(hintText: l10n.logAnswerHint),
          ),
        ),
        const SizedBox(width: TokenSpace.s8),
        TextButton(onPressed: _submit, child: Text(l10n.logSendAnswer)),
      ],
    );
  }
}

/// What a confirmation will change, as the tool described it: a list of
/// changes for a revert, the text for a context addition, or the settings.
class _Preview extends StatelessWidget {
  const _Preview(this.preview);

  final Object? preview;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    final lines = <String>[];
    switch (preview) {
      case {'changes': final List<Object?> changes}:
        for (final change in changes.whereType<Map<String, Object?>>()) {
          lines.add(
            '${_action(l10n, change['action'])} ${change['description'] ?? ''}'
                .trim(),
          );
        }
      case {'section': final String section, 'addition': final String text}:
        lines.add(l10n.logPreviewAddTo(section));
        lines.add(text);
      case final Map<String, Object?> map:
        for (final MapEntry(:key, :value) in map.entries) {
          lines.add('$key: $value');
        }
      case final String text:
        lines.add(text);
    }
    if (lines.isEmpty) return const SizedBox.shrink();
    return Container(
      padding: const EdgeInsets.all(TokenSpace.s12),
      decoration: BoxDecoration(
        color: TokenColors.surfacePill,
        borderRadius: BorderRadius.circular(TokenRadius.tile),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          for (final line in lines.take(30)) Text(line, style: muted),
          if (lines.length > 30)
            Text(l10n.logPreviewMore(lines.length - 30), style: muted),
        ],
      ),
    );
  }

  static String _action(AppLocalizations l10n, Object? action) =>
      switch (action) {
        'CREATED' => l10n.logActionAdded,
        'CHANGED' => l10n.logActionChanged,
        'DELETED' => l10n.logActionRemoved,
        'RESTORED' => l10n.logActionRestored,
        _ => '',
      };
}
