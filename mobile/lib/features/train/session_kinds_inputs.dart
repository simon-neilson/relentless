part of 'session_kinds_screen.dart';

// Inputs the forms share: the icon picker and the prompts editor.

/// The curated icons, one to pick (FR-TRN-39), in a row that scrolls
/// sideways. Tapping the picked one clears it.
class IconPicker extends StatelessWidget {
  const IconPicker({
    super.key,
    required this.selected,
    required this.onChanged,
  });

  final String? selected;
  final ValueChanged<String?> onChanged;

  @override
  Widget build(BuildContext context) {
    return SingleChildScrollView(
      scrollDirection: Axis.horizontal,
      clipBehavior: Clip.none,
      child: Row(
        children: [
          for (final MapEntry(:key, :value) in sessionIcons.entries)
            IconButton(
              isSelected: key == selected,
              tooltip: key.replaceAll('-', ' '),
              icon: Icon(value),
              selectedIcon: Icon(value, color: TokenColors.accentBlue),
              style: IconButton.styleFrom(
                backgroundColor: key == selected
                    ? TokenColors.accentBlue.withValues(alpha: 0.16)
                    : null,
              ),
              onPressed: () => onChanged(key == selected ? null : key),
            ),
        ],
      ),
    );
  }
}

/// How often a prompt can come, in minutes.
const promptMinutes = [10, 15, 20, 25, 30, 45, 60, 90, 120];

/// The prompts a form edits: each line's text and how often.
class PromptRows {
  PromptRows(List<SessionCategoryPrompt>? start)
    : rows = [
        for (final p in start ?? const <SessionCategoryPrompt>[])
          (
            text: TextEditingController(text: p.text ?? ''),
            every: p.everyMinutes ?? 30,
          ),
      ];

  final List<({TextEditingController text, int every})> rows;

  /// The prompts with text, as the API takes them.
  List<SessionPromptInput> get values => [
    for (final row in rows)
      if (row.text.text.trim().isNotEmpty)
        SessionPromptInput(text: row.text.text.trim(), everyMinutes: row.every),
  ];

  void dispose() {
    for (final row in rows) {
      row.text.dispose();
    }
  }
}

/// Prompts while a session runs (FR-NOT-05): a line of text and how often,
/// each. Up to six. They're for comfort, not treatment.
class PromptsEditor extends StatelessWidget {
  const PromptsEditor({super.key, required this.rows, required this.onChanged});

  final PromptRows rows;
  final VoidCallback onChanged;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        const SizedBox(height: TokenSpace.s8),
        SectionLabel(l10n.kindsPrompts),
        const SizedBox(height: TokenSpace.s4),
        Text(
          l10n.kindsPromptsBody,
          style: TokenText.caption.copyWith(color: TokenColors.textMuted),
        ),
        for (final (index, row) in rows.rows.indexed)
          Padding(
            padding: const EdgeInsets.only(top: TokenSpace.s8),
            child: Row(
              children: [
                Expanded(
                  child: TextField(
                    controller: row.text,
                    maxLength: 200,
                    decoration: InputDecoration(
                      labelText: l10n.kindsPromptText,
                      counterText: '',
                    ),
                  ),
                ),
                const SizedBox(width: TokenSpace.s8),
                DropdownButton<int>(
                  value: promptMinutes.contains(row.every) ? row.every : null,
                  hint: Text(l10n.kindsPromptEvery(row.every)),
                  items: [
                    for (final m in promptMinutes)
                      DropdownMenuItem(
                        value: m,
                        child: Text(l10n.kindsPromptEvery(m)),
                      ),
                  ],
                  onChanged: (m) {
                    if (m == null) return;
                    rows.rows[index] = (text: row.text, every: m);
                    onChanged();
                  },
                ),
                IconButton(
                  tooltip: l10n.kindsPromptRemove,
                  icon: const Icon(LucideIcons.x, size: 18),
                  onPressed: () {
                    rows.rows.removeAt(index).text.dispose();
                    onChanged();
                  },
                ),
              ],
            ),
          ),
        if (rows.rows.length < 6)
          Align(
            alignment: AlignmentDirectional.centerStart,
            child: TextButton.icon(
              icon: const Icon(LucideIcons.plus, size: 18),
              label: Text(l10n.kindsPromptAdd),
              onPressed: () {
                rows.rows.add((text: TextEditingController(), every: 30));
                onChanged();
              },
            ),
          ),
      ],
    );
  }
}
