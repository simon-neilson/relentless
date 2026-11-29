import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/gradient_button.dart';

/// A gym-block grid found in an import: its sessions and exercise names, and
/// a button that adds them to Train's exercise library (FR-TRN-02,
/// FR-BACK-06). The grid isn't logged, and its sets stay in the spreadsheet.
class GymGridCard extends ConsumerStatefulWidget {
  const GymGridCard({super.key, required this.importId, required this.sheet});

  final String importId;
  final SheetView sheet;

  @override
  ConsumerState<GymGridCard> createState() => _GymGridCardState();
}

class _GymGridCardState extends ConsumerState<GymGridCard> {
  bool _busy = false;
  ImportExercisesResponse? _added;
  String? _error;

  List<GridSession> get _sessions =>
      widget.sheet.sessions ?? const <GridSession>[];

  /// Distinct exercise names, as Train counts them.
  int get _exercises => {
    for (final session in _sessions)
      for (final name in session.exercises ?? const <String>[])
        name.toLowerCase(),
  }.length;

  Future<void> _add() async {
    final l10n = AppLocalizations.of(context);
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final added = await ref
          .read(apiProvider)
          .imports
          .postImportsByIdGymGrid(
            id: widget.importId,
            body: GymGridRequest(sheet: widget.sheet.name!),
          );
      if (mounted) setState(() => _added = added);
    } on Exception catch (error) {
      if (mounted) {
        setState(() => _error = ApiProblem.from(error).message(l10n));
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final added = _added;
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              const Icon(LucideIcons.dumbbell, size: 20),
              const SizedBox(width: TokenSpace.s10),
              Expanded(
                child: Text(
                  l10n.importGymTitle(widget.sheet.name ?? ''),
                  style: TokenText.title,
                ),
              ),
            ],
          ),
          const SizedBox(height: TokenSpace.s8),
          for (final session in _sessions)
            Padding(
              padding: const EdgeInsets.only(bottom: TokenSpace.s4),
              child: Text(
                '${session.name}: '
                '${(session.exercises ?? const []).join(', ')}',
                maxLines: 3,
                overflow: TextOverflow.ellipsis,
                style: TokenText.bodyS,
              ),
            ),
          const SizedBox(height: TokenSpace.s12),
          if (added == null)
            GradientButton(
              label: l10n.importGymAdd(_exercises),
              busy: _busy,
              onPressed: _add,
            )
          else ...[
            Text(
              l10n.importGymAdded((added.created ?? const []).length),
              style: TokenText.bodyS,
            ),
            if ((added.existing ?? const []).isNotEmpty &&
                (added.created ?? const []).isNotEmpty)
              Text(
                l10n.importGymExisting(added.existing!.length),
                style: TokenText.bodyS,
              ),
            if ((added.created ?? const []).isNotEmpty) ...[
              const SizedBox(height: TokenSpace.s4),
              Text(
                added.proposedByCoach == true
                    ? l10n.importGymReview
                    : l10n.importGymPlain,
                style: muted,
              ),
            ],
          ],
          if (_error case final error?) ...[
            const SizedBox(height: TokenSpace.s12),
            ErrorMessage(error),
          ],
        ],
      ),
    );
  }
}
