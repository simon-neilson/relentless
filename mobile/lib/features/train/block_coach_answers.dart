part of 'block_coach_screen.dart';

// The questions: an answer, its input, and the change and refine sheets.

/// What has been entered for one of the coach's choices or questions,
/// starting from the answer it has now.
class _ItemAnswer extends ChangeNotifier {
  _ItemAnswer(this.item) {
    final answer = item.answer;
    choices.addAll(answer?.choices ?? const <String>[]);
    yes = answer?.yes;
    if (answer?.number case final n?) {
      number.text = NumberFormat('0.##').format(n);
    }
    text.text = answer?.text ?? '';
    text.addListener(notifyListeners);
    number.addListener(notifyListeners);
  }

  final BlockInterviewItem item;
  final text = TextEditingController();
  final number = TextEditingController();
  final choices = <String>{};
  bool? yes;

  String get type => item.type ?? 'short_text';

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

  /// The answer to send, or null while there isn't a valid one.
  BlockInterviewAnswerRequest? toRequest() {
    final id = item.id!;
    final words = text.text.trim().isEmpty ? null : text.text.trim();
    switch (type) {
      case 'single_choice':
        if (choices.isEmpty && words == null) return null;
        return BlockInterviewAnswerRequest(
          itemId: id,
          choices: choices.toList(),
          text: words,
        );
      case 'multiple_choice':
        return BlockInterviewAnswerRequest(
          itemId: id,
          choices: choices.toList(),
          text: words,
        );
      case 'number':
        final value = num.tryParse(number.text.replaceAll(',', '').trim());
        if (value == null) return null;
        if (item.min case final min? when value < min) return null;
        if (item.max case final max? when value > max) return null;
        return BlockInterviewAnswerRequest(itemId: id, number: value);
      case 'yes_no':
        if (yes == null) return null;
        return BlockInterviewAnswerRequest(itemId: id, yes: yes);
      default:
        return BlockInterviewAnswerRequest(itemId: id, text: words ?? '');
    }
  }

  @override
  void dispose() {
    text.dispose();
    number.dispose();
    super.dispose();
  }
}

/// The input that suits a choice or question (FR-INT-02): chips, a number
/// with its unit, yes or no, or words.
class _ItemInput extends StatelessWidget {
  const _ItemInput({required this.answer, required this.enabled});

  final _ItemAnswer answer;
  final bool enabled;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return ListenableBuilder(
      listenable: answer,
      builder: (context, _) => Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: switch (answer.type) {
          'single_choice' || 'multiple_choice' => [
            _choices(),
            const SizedBox(height: TokenSpace.s12),
            _words(l10n.blockCoachTellCoach),
          ],
          'yes_no' => [_yesNo(l10n)],
          'number' => [_number(l10n)],
          _ => [_words(l10n.interviewYourAnswer)],
        },
      ),
    );
  }

  /// The options as chips: one to pick, or several.
  Widget _choices() {
    void Function(bool)? onSelected(BlockInterviewOption option) =>
        enabled ? (_) => answer.toggle(option.value!) : null;
    return Wrap(
      spacing: TokenSpace.s8,
      runSpacing: TokenSpace.s8,
      children: [
        for (final option
            in answer.item.options ?? const <BlockInterviewOption>[])
          if (answer.type == 'single_choice')
            ChoiceChip(
              label: Text(option.label ?? ''),
              selected: answer.choices.contains(option.value),
              onSelected: onSelected(option),
            )
          else
            FilterChip(
              label: Text(option.label ?? ''),
              selected: answer.choices.contains(option.value),
              onSelected: onSelected(option),
            ),
      ],
    );
  }

  Widget _yesNo(AppLocalizations l10n) => Wrap(
    spacing: TokenSpace.s8,
    children: [
      ChoiceChip(
        label: Text(l10n.interviewYes),
        selected: answer.yes == true,
        onSelected: enabled ? (_) => answer.setYes(true) : null,
      ),
      ChoiceChip(
        label: Text(l10n.interviewNo),
        selected: answer.yes == false,
        onSelected: enabled ? (_) => answer.setYes(false) : null,
      ),
    ],
  );

  Widget _number(AppLocalizations l10n) {
    final item = answer.item;
    return TextField(
      controller: answer.number,
      enabled: enabled,
      keyboardType: const TextInputType.numberWithOptions(decimal: true),
      decoration: InputDecoration(
        labelText: l10n.interviewYourAnswer,
        suffixText: (item.unit ?? '').isEmpty ? null : item.unit,
        helperText: item.min != null && item.max != null
            ? l10n.blockCoachRange(
                NumberFormat('0.##').format(item.min),
                NumberFormat('0.##').format(item.max),
              )
            : null,
      ),
    );
  }

  Widget _words(String label) => TextField(
    controller: answer.text,
    enabled: enabled,
    maxLength: 1000,
    minLines: 1,
    maxLines: 4,
    textCapitalization: TextCapitalization.sentences,
    decoration: InputDecoration(labelText: label, counterText: ''),
  );
}

/// Changes one of the coach's choices.
class _ChangeSheet extends StatefulWidget {
  const _ChangeSheet({required this.item});

  final BlockInterviewItem item;

  @override
  State<_ChangeSheet> createState() => _ChangeSheetState();
}

class _ChangeSheetState extends State<_ChangeSheet> {
  late final _answer = _ItemAnswer(widget.item);

  @override
  void dispose() {
    _answer.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final item = widget.item;
    return SingleChildScrollView(
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s16,
        TokenLayout.screenPaddingX,
        TokenSpace.s16,
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        mainAxisSize: MainAxisSize.min,
        children: [
          SectionLabel(item.label ?? ''),
          const SizedBox(height: TokenSpace.s8),
          Text(item.prompt ?? '', style: TokenText.title),
          if ((item.why ?? '').isNotEmpty) ...[
            const SizedBox(height: TokenSpace.s4),
            Text(
              item.why!,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
          ],
          const SizedBox(height: TokenSpace.s16),
          _ItemInput(answer: _answer, enabled: true),
          const SizedBox(height: TokenSpace.s16),
          ListenableBuilder(
            listenable: _answer,
            builder: (context, _) => GradientButton(
              label: l10n.blockCoachDone,
              onPressed: _answer.toRequest() == null
                  ? null
                  : () => Navigator.of(context).pop(_answer.toRequest()),
            ),
          ),
        ],
      ),
    );
  }
}

/// Asks what to change, in the person's words or from a suggestion.
class _RefineSheet extends StatefulWidget {
  const _RefineSheet();

  @override
  State<_RefineSheet> createState() => _RefineSheetState();
}

class _RefineSheetState extends State<_RefineSheet> {
  final _text = TextEditingController();
  bool _swap = false;

  @override
  void initState() {
    super.initState();
    _text.addListener(() => setState(() {}));
  }

  @override
  void dispose() {
    _text.dispose();
    super.dispose();
  }

  void _pick(String words, {bool swap = false}) {
    _text.text = words;
    _text.selection = TextSelection.collapsed(offset: words.length);
    setState(() => _swap = swap);
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final chips = [
      (l10n.blockCoachChipFewerDays, false),
      (l10n.blockCoachChipShorter, false),
      (l10n.blockCoachChipMore, false),
      (l10n.blockCoachChipSwap, true),
      (l10n.blockCoachChipEasier, false),
    ];
    return SingleChildScrollView(
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s16,
        TokenLayout.screenPaddingX,
        TokenSpace.s16,
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        mainAxisSize: MainAxisSize.min,
        children: [
          Text(l10n.blockCoachRefineTitle, style: TokenText.title),
          const SizedBox(height: TokenSpace.s4),
          Text(
            l10n.blockCoachRefineHint,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: TokenSpace.s12),
          Wrap(
            spacing: TokenSpace.s8,
            runSpacing: TokenSpace.s8,
            children: [
              for (final (label, swap) in chips)
                ActionChip(
                  label: Text(label),
                  onPressed: () => _pick(label, swap: swap),
                ),
            ],
          ),
          if (_swap) ...[
            const SizedBox(height: TokenSpace.s8),
            Text(
              l10n.blockCoachSwapHint,
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ],
          const SizedBox(height: TokenSpace.s12),
          TextField(
            controller: _text,
            autofocus: true,
            maxLength: 1000,
            minLines: 1,
            maxLines: 4,
            textCapitalization: TextCapitalization.sentences,
            decoration: InputDecoration(
              labelText: l10n.blockCoachRefineField,
              counterText: '',
            ),
          ),
          const SizedBox(height: TokenSpace.s16),
          GradientButton(
            label: l10n.blockCoachRefineSend,
            onPressed: _text.text.trim().isEmpty
                ? null
                : () => Navigator.of(context).pop(_text.text.trim()),
          ),
        ],
      ),
    );
  }
}
