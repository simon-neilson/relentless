part of 'block_builder_screen.dart';

// A new block's first page: the coach, your blocks and the splits.

extension _Chooser on _BlockBuilderScreenState {
  /// The splits a new block can start from, and starting from scratch.
  Widget _chooser(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final templates = ref.watch(splitTemplatesProvider);
    final yours = ref.watch(blocksProvider).value ?? const <BlockItem>[];
    final muted = TokenText.caption.copyWith(
      fontSize: 12,
      color: TokenColors.textMuted,
    );
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        body: SafeArea(
          child: ListView(
            padding: const EdgeInsets.fromLTRB(16, 12, 16, 24),
            children: [
              Row(
                children: [
                  IconButton(
                    icon: const Icon(LucideIcons.x),
                    tooltip: MaterialLocalizations.of(context)
                        .closeButtonTooltip,
                    onPressed: context.pop,
                  ),
                  const SizedBox(width: 4),
                  Expanded(
                    child: Text(
                      l10n.trainNewBlock,
                      style: TokenText.displayL.copyWith(fontSize: 22),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 12),
              _CoachCard(
                onTap: _drafting == null
                    ? () => context.pushReplacement(AppRoutes.trainBlockCoach())
                    : null,
              ),
              const SizedBox(height: 16),
              if (yours.isNotEmpty) ...[
                ..._yourBlocks(l10n, yours, muted),
                const SizedBox(height: 12),
              ],
              ..._splits(l10n, templates, muted),
              const SizedBox(height: 8),
              OutlinedButton.icon(
                icon: const Icon(LucideIcons.plus),
                label: Text(l10n.trainStartFromScratch),
                style: OutlinedButton.styleFrom(
                  minimumSize: const Size.fromHeight(
                    TokenLayout.minTouchTarget,
                  ),
                ),
                onPressed: _drafting == null ? _startFromScratch : null,
              ),
            ],
          ),
        ),
      ),
    );
  }

  /// Your blocks, each to copy.
  List<Widget> _yourBlocks(
    AppLocalizations l10n,
    List<BlockItem> yours,
    TextStyle muted,
  ) => [
    SectionLabel(l10n.trainCopyOneOfYourBlocks),
    const SizedBox(height: 4),
    Text(l10n.trainCopyOneOfYourBlocksHint, style: muted),
    const SizedBox(height: 12),
    for (final b in yours)
      _StartCard(
        title: b.name ?? '',
        sessions: [
          for (final s in b.sessions ?? const <SessionItem>[]) s.name ?? '',
        ],
        note: l10n.trainBlockCardDetail(b.weeks ?? 4, _statusText(b, l10n)),
        busy: false,
        onTap: _drafting == null ? () => _copyFrom(b) : null,
      ),
  ];

  /// The splits a new block can start from.
  List<Widget> _splits(
    AppLocalizations l10n,
    AsyncValue<List<SplitTemplateItem>> templates,
    TextStyle muted,
  ) => [
    SectionLabel(l10n.trainStartFromSplit),
    const SizedBox(height: 4),
    Text(l10n.trainStartFromSplitHint, style: muted),
    const SizedBox(height: 12),
    ...switch (templates) {
      AsyncData(:final value) => [
        for (final t in value)
          _StartCard(
            title: t.name ?? '',
            sessions: [
              for (final s in t.sessions ?? const <SplitTemplateSession>[])
                s.name ?? '',
            ],
            note: t.description,
            busy: _drafting == t.key,
            onTap: _drafting == null ? () => _startFrom(t) : null,
          ),
      ],
      AsyncError(:final error) => [
        ErrorMessage(ApiProblem.from(error).message(l10n)),
        TextButton(
          onPressed: () => ref.invalidate(splitTemplatesProvider),
          child: Text(l10n.tryAgain),
        ),
      ],
      _ => [
        const Padding(
          padding: EdgeInsets.all(24),
          child: Center(child: CircularProgressIndicator()),
        ),
      ],
    },
  ];

  /// "running", "planned" or "finished 12 Oct".
  static String _statusText(BlockItem block, AppLocalizations l10n) =>
      switch (block.status) {
        BlockItemStatus.active => l10n.trainBlockStatusRunning,
        BlockItemStatus.completed =>
          l10n
              .trainBlockStatusFinished(
                block.endedAt == null
                    ? ''
                    : DateFormat('d MMM').format(block.endedAt!.toLocal()),
              )
              .trim(),
        _ => l10n.trainBlockStatusPlanned,
      };
}
