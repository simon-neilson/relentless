part of 'block_builder_screen.dart';

// The builder's pieces: start cards, heading, weeks and session chips.

/// "Build it with the coach", the first way to start a new block
/// (FR-TRN-31).
class _CoachCard extends StatelessWidget {
  const _CoachCard({required this.onTap});

  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Semantics(
      button: true,
      child: GestureDetector(
        onTap: onTap,
        child: GlassCard(
          hero: true,
          child: Row(
            children: [
              const Icon(LucideIcons.sparkles, color: TokenColors.accentLight),
              const SizedBox(width: TokenSpace.s12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(l10n.blockCoachCardTitle, style: TokenText.title),
                    const SizedBox(height: TokenSpace.s4),
                    Text(
                      l10n.blockCoachCardBody,
                      style: TokenText.bodyS.copyWith(
                        color: TokenColors.textMuted,
                      ),
                    ),
                  ],
                ),
              ),
              const Icon(
                LucideIcons.chevronRight,
                color: TokenColors.textMuted,
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// Something a new block can start from (the `SplitCard`): a split, or one of
/// your blocks to copy. Its name, its sessions, and a muted note.
class _StartCard extends StatelessWidget {
  const _StartCard({
    required this.title,
    required this.sessions,
    required this.note,
    required this.busy,
    this.onTap,
  });

  final String title;
  final List<String> sessions;
  final String? note;
  final bool busy;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.caption.copyWith(
      fontSize: 12,
      color: TokenColors.textMuted,
    );
    return Padding(
      padding: const EdgeInsets.only(bottom: 8),
      child: Material(
        color: TokenColors.surfaceGlass,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(TokenRadius.tile),
          side: const BorderSide(color: TokenColors.borderGlass),
        ),
        child: InkWell(
          borderRadius: BorderRadius.circular(TokenRadius.tile),
          onTap: onTap,
          child: Padding(
            padding: const EdgeInsets.all(14),
            child: Row(
              children: [
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        title,
                        style: TokenText.bodyS.copyWith(
                          fontWeight: FontWeight.w600,
                        ),
                      ),
                      const SizedBox(height: 2),
                      Text(
                        l10n.trainSplitSessions(
                          sessions.length,
                          sessions.join(', '),
                        ),
                        style: muted.copyWith(color: TokenColors.accentLight),
                      ),
                      if (note case final d? when d.isNotEmpty) ...[
                        const SizedBox(height: 4),
                        Text(d, style: muted),
                      ],
                    ],
                  ),
                ),
                const SizedBox(width: 8),
                if (busy)
                  const SizedBox.square(
                    dimension: 20,
                    child: CircularProgressIndicator(strokeWidth: 2),
                  )
                else
                  const Icon(LucideIcons.chevronRight, size: 18),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// On a new block while another is running: start it now, ending that one,
/// or save it as planned (FR-TRN-24).
class _StartNowSwitch extends StatelessWidget {
  const _StartNowSwitch({
    required this.value,
    required this.runningName,
    required this.onChanged,
  });

  final bool value;
  final String runningName;
  final ValueChanged<bool> onChanged;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Material(
      color: TokenColors.surfaceGlass,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(TokenRadius.tile),
        side: const BorderSide(color: TokenColors.borderGlass),
      ),
      child: SwitchListTile(
        value: value,
        onChanged: onChanged,
        title: Text(
          l10n.trainStartNow,
          style: TokenText.bodyS.copyWith(fontWeight: FontWeight.w600),
        ),
        subtitle: Text(
          value
              ? l10n.trainStartNowOn(runningName)
              : l10n.trainStartNowOff(runningName),
          style: TokenText.caption.copyWith(
            fontSize: 12,
            color: TokenColors.textMuted,
          ),
        ),
      ),
    );
  }
}

/// Renames a session. It owns its text controller, so the controller outlives
/// the dialog's closing animation.
class _RenameDialog extends StatefulWidget {
  const _RenameDialog({required this.initial});

  final String initial;

  @override
  State<_RenameDialog> createState() => _RenameDialogState();
}

class _RenameDialogState extends State<_RenameDialog> {
  late final _controller = TextEditingController(text: widget.initial);

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return AlertDialog(
      title: Text(l10n.trainRenameSession),
      content: TextField(
        controller: _controller,
        autofocus: true,
        maxLength: 40,
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.pop(context),
          child: Text(l10n.cancel),
        ),
        TextButton(
          onPressed: () => Navigator.pop(context, _controller.text.trim()),
          child: Text(l10n.trainUseNumber),
        ),
      ],
    );
  }
}

/// The builder's title, where the block came from, and the link to start
/// from something else or to copy it as a new block.
class _Heading extends StatelessWidget {
  const _Heading({
    required this.title,
    required this.notes,
    required this.link,
    required this.onLink,
  });

  final String title;
  final List<String> notes;
  final String link;
  final VoidCallback onLink;

  @override
  Widget build(BuildContext context) {
    final muted = TokenText.caption.copyWith(
      fontSize: 12,
      color: TokenColors.textMuted,
    );
    return Row(
      children: [
        IconButton(
          icon: const Icon(LucideIcons.x),
          tooltip: MaterialLocalizations.of(context).closeButtonTooltip,
          onPressed: context.pop,
        ),
        const SizedBox(width: 4),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(title, style: TokenText.displayL.copyWith(fontSize: 22)),
              for (final note in notes) Text(note, style: muted),
              GestureDetector(
                onTap: onLink,
                child: Text(
                  link,
                  style: muted.copyWith(color: TokenColors.accentLight),
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}

/// How many weeks the block runs, 1 to 12.
class _WeeksRow extends StatelessWidget {
  const _WeeksRow({required this.weeks, required this.onChanged});

  final int weeks;
  final void Function(int weeks) onChanged;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Row(
      children: [
        Expanded(
          child: Text(
            l10n.trainWeeks,
            style: TokenText.bodyS.copyWith(fontWeight: FontWeight.w600),
          ),
        ),
        SizedBox(
          width: 170,
          child: StepperField(
            value: '$weeks',
            unit: l10n.trainWeeksUnit,
            decimal: false,
            semanticsLabel: l10n.trainWeeks,
            decreaseLabel: l10n.trainFewerWeeks,
            increaseLabel: l10n.trainMoreWeeks,
            onStep: (d) => onChanged((weeks + d).clamp(1, 12)),
            onTyped: (n) => onChanged(n.round().clamp(1, 12)),
          ),
        ),
      ],
    );
  }
}

/// The block's sessions as chips, a long press opening a session's menu,
/// and a button to add one while there's room.
class _SessionChips extends StatelessWidget {
  const _SessionChips({
    required this.names,
    required this.selected,
    required this.onSelected,
    required this.onMenu,
    required this.onAdd,
  });

  final List<String> names;
  final int selected;
  final void Function(int index) onSelected;
  final void Function(int index) onMenu;

  /// Null once the block has as many sessions as it can.
  final VoidCallback? onAdd;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return SizedBox(
      height: TokenLayout.minTouchTarget,
      child: ListView(
        scrollDirection: Axis.horizontal,
        children: [
          for (final (i, name) in names.indexed)
            Padding(
              padding: const EdgeInsets.only(right: 6),
              child: GestureDetector(
                onLongPress: () => onMenu(i),
                child: ChoiceChip(
                  label: Text(name),
                  selected: i == selected,
                  onSelected: (_) => onSelected(i),
                ),
              ),
            ),
          if (onAdd case final add?)
            IconButton(
              icon: const Icon(LucideIcons.plus),
              tooltip: l10n.trainAddSession,
              onPressed: add,
            ),
        ],
      ),
    );
  }
}
