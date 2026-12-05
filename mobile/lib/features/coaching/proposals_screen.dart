import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../coach/context_sections.dart' show contextSectionsProvider;
import '../coach/line_diff.dart';
import '../../ui/slow_load_note.dart';

/// Changes the coach has suggested to your context, waiting for you (FR-CTX-08).
final pendingEditsProvider = FutureProvider.autoDispose<List<ContextEdit>>((
  ref,
) async {
  final response = await ref
      .watch(apiProvider)
      .proposals
      .getContextProposals(status: GetApiV1ContextProposalsStatus.pending);
  return response.proposals;
}, retry: (_, _) => null);

/// Each suggested change as one column of lines, removed marked − and added
/// marked + (D23). Every change can be kept or left out on its own (FR-CTX-10);
/// nothing changes until you accept.
class ProposalsScreen extends ConsumerWidget {
  const ProposalsScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final edits = ref.watch(pendingEditsProvider);
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          backgroundColor: Colors.transparent,
          title: Text(l10n.proposalsTitle),
        ),
        body: SafeArea(
          top: false,
          child: ListView(
            padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
            children: switch (edits) {
              AsyncData(:final value) when value.isEmpty => [
                Text(
                  l10n.proposalsNone,
                  style: TokenText.body.copyWith(color: TokenColors.textMuted),
                ),
              ],
              AsyncData(:final value) => [
                for (final edit in value) ...[
                  _EditCard(key: ValueKey(edit.id), edit: edit),
                  const SizedBox(height: TokenLayout.cardGap),
                ],
              ],
              AsyncError(:final error) => [
                ErrorMessage(ApiProblem.from(error).message(l10n)),
                TextButton(
                  onPressed: () => ref.invalidate(pendingEditsProvider),
                  child: Text(l10n.tryAgain),
                ),
              ],
              _ => [const LoadingCentre()],
            },
          ),
        ),
      ),
    );
  }
}

class _EditCard extends ConsumerStatefulWidget {
  const _EditCard({super.key, required this.edit});

  final ContextEdit edit;

  @override
  ConsumerState<_EditCard> createState() => _EditCardState();
}

class _EditCardState extends ConsumerState<_EditCard> {
  late final List<DiffLine> _lines = diffLines(
    widget.edit.currentBodyMd ?? '',
    widget.edit.proposedBodyMd ?? '',
  );

  /// The changed lines the user has left out, by position.
  final _leftOut = <int>{};
  bool _busy = false;

  /// The text with only the changes the user kept: a removal left out keeps
  /// its line, an addition left out drops it.
  String _keptText() => [
    for (final (index, line) in _lines.indexed)
      if (line.kind == DiffKind.same ||
          (line.kind == DiffKind.added && !_leftOut.contains(index)) ||
          (line.kind == DiffKind.removed && _leftOut.contains(index)))
        line.text,
  ].join('\n');

  Future<void> _decide({required bool accept}) async {
    final l10n = AppLocalizations.of(context);
    final proposals = ref.read(apiProvider).proposals;
    final id = widget.edit.id!;
    setState(() => _busy = true);
    try {
      if (accept) {
        await proposals.postContextProposalsByIdAccept(
          id: id,
          body: AcceptEditRequest(
            bodyMd: _leftOut.isEmpty ? null : _keptText(),
          ),
        );
      } else {
        await proposals.postContextProposalsByIdReject(id: id);
      }
      ref.invalidate(pendingEditsProvider);
      ref.invalidate(contextSectionsProvider);
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(
            accept ? l10n.proposalsAccepted : l10n.proposalsRejected,
          ),
        ),
      );
    } on Object catch (error) {
      if (!mounted) return;
      setState(() => _busy = false);
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final edit = widget.edit;
    final stale = edit.currentVersion != edit.baseVersion;
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          SectionLabel(edit.sectionTitle ?? ''),
          const SizedBox(height: TokenSpace.s8),
          Text(edit.reason ?? '', style: TokenText.body),
          if (stale) ...[
            const SizedBox(height: TokenSpace.s8),
            ErrorMessage(l10n.proposalsStale),
          ],
          const SizedBox(height: TokenSpace.s12),
          for (final (index, line) in _lines.indexed)
            if (line.kind == DiffKind.same)
              _Line(text: line.text, sign: ' ')
            else
              CheckboxListTile(
                contentPadding: EdgeInsets.zero,
                dense: true,
                controlAffinity: ListTileControlAffinity.leading,
                value: !_leftOut.contains(index),
                onChanged: _busy
                    ? null
                    : (keep) => setState(
                        () => keep == true
                            ? _leftOut.remove(index)
                            : _leftOut.add(index),
                      ),
                title: _Line(
                  text: line.text,
                  sign: line.kind == DiffKind.added ? '+' : '−',
                  semanticLabel: line.kind == DiffKind.added
                      ? l10n.proposalsAdded(line.text)
                      : l10n.proposalsRemoved(line.text),
                ),
              ),
          const SizedBox(height: TokenSpace.s12),
          Row(
            mainAxisAlignment: MainAxisAlignment.end,
            children: [
              TextButton(
                onPressed: _busy ? null : () => _decide(accept: false),
                child: Text(l10n.proposalsReject),
              ),
              const SizedBox(width: TokenSpace.s8),
              FilledButton(
                onPressed: _busy || stale ? null : () => _decide(accept: true),
                child: Text(
                  _leftOut.isEmpty
                      ? l10n.proposalsAccept
                      : l10n.proposalsAcceptSome,
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }
}

class _Line extends StatelessWidget {
  const _Line({required this.text, required this.sign, this.semanticLabel});

  final String text;
  final String sign;
  final String? semanticLabel;

  @override
  Widget build(BuildContext context) {
    final changed = sign != ' ';
    return Semantics(
      label: semanticLabel,
      excludeSemantics: semanticLabel != null,
      child: Padding(
        padding: const EdgeInsets.symmetric(vertical: 2),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            SizedBox(
              width: TokenSpace.s16,
              child: Text(
                sign,
                style: TokenText.body.copyWith(
                  color: sign == '+'
                      ? TokenColors.accentLight
                      : TokenColors.textMuted,
                ),
              ),
            ),
            Expanded(
              child: Text(
                text.isEmpty ? ' ' : text,
                style: TokenText.bodyS.copyWith(
                  color: changed
                      ? TokenColors.textPrimary
                      : TokenColors.textMuted,
                  decoration: sign == '−' ? TextDecoration.lineThrough : null,
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
