part of 'data_privacy_screen.dart';

// Data & privacy: the panel that follows a load of training history.

enum _Stage { waiting, running, done, failed }

typedef _StageView = ({_Stage state, String detail, double? value});

/// Where loading training history has got: the check of the file, then saving
/// its blocks, then the coach's burns.
typedef _HistoryLoad = ({
  String checked,
  _StageView save,
  _StageView burns,
  bool saved,
  bool finished,
});

/// Stays up while training history loads (FR-TRN-26) and after, until it's
/// closed: each stage with its count and bar, and whether it finished or
/// failed. Nothing disappears on its own. Once the blocks are saved it can be
/// closed, since the server works out the burns without the app.
class _HistoryProgressDialog extends StatelessWidget {
  const _HistoryProgressDialog({required this.load});

  final ValueListenable<_HistoryLoad> load;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return ValueListenableBuilder(
      valueListenable: load,
      builder: (context, now, _) {
        final failed =
            now.save.state == _Stage.failed || now.burns.state == _Stage.failed;
        final closable = now.saved || now.finished;
        return PopScope(
          canPop: closable,
          child: AlertDialog(
            title: Text(
              !now.finished
                  ? l10n.trainingHistoryProgressTitle
                  : failed
                  ? l10n.trainingHistoryFailedTitle
                  : l10n.trainingHistoryDoneTitle,
            ),
            content: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                _StageRow(
                  number: 1,
                  title: l10n.trainingHistoryStageCheck,
                  stage: (state: _Stage.done, detail: now.checked, value: 1),
                ),
                const SizedBox(height: TokenSpace.s16),
                _StageRow(
                  number: 2,
                  title: l10n.trainingHistoryStageSave,
                  stage: now.save,
                ),
                const SizedBox(height: TokenSpace.s16),
                _StageRow(
                  number: 3,
                  title: l10n.trainingHistoryStageBurns,
                  stage: now.burns,
                ),
                if (!now.finished) ...[
                  const SizedBox(height: TokenSpace.s16),
                  Text(
                    now.saved
                        ? l10n.trainingHistoryBurnsOnServer
                        : l10n.trainingHistoryKeepOpen,
                    style: TokenText.bodyS.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
                ],
              ],
            ),
            actions: [
              if (closable)
                TextButton(
                  onPressed: () => Navigator.pop(context),
                  child: Text(l10n.trainingHistoryClose),
                ),
            ],
          ),
        );
      },
    );
  }
}

class _StageRow extends StatelessWidget {
  const _StageRow({
    required this.number,
    required this.title,
    required this.stage,
  });

  final int number;
  final String title;
  final _StageView stage;

  @override
  Widget build(BuildContext context) {
    final (icon, colour) = switch (stage.state) {
      _Stage.waiting => (LucideIcons.circle, TokenColors.textMuted),
      _Stage.running => (LucideIcons.loader, TokenColors.textPrimary),
      _Stage.done => (LucideIcons.circleCheck, TokenColors.accentLight),
      _Stage.failed => (LucideIcons.circleX, TokenColors.statusError),
    };
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Row(
          children: [
            Icon(icon, size: 18, color: colour),
            const SizedBox(width: TokenSpace.s8),
            Expanded(child: Text('$number. $title', style: TokenText.label)),
          ],
        ),
        if (stage.state == _Stage.running) ...[
          const SizedBox(height: TokenSpace.s8),
          LinearProgressIndicator(value: stage.value),
        ],
        if (stage.detail.isNotEmpty) ...[
          const SizedBox(height: TokenSpace.s4),
          Text(
            stage.detail,
            style: TokenText.bodyS.copyWith(
              color: stage.state == _Stage.failed
                  ? TokenColors.statusError
                  : TokenColors.textMuted,
            ),
          ),
        ],
      ],
    );
  }
}

/// One load of training history, as its progress panel shows it: each change
/// to a stage goes through here.
class _HistoryRun {
  _HistoryRun(this.l10n, String checked)
    : load = ValueNotifier<_HistoryLoad>((
        checked: checked,
        save: (state: _Stage.running, detail: '', value: null),
        burns: (state: _Stage.waiting, detail: '', value: null),
        saved: false,
        finished: false,
      ));

  final AppLocalizations l10n;
  final ValueNotifier<_HistoryLoad> load;

  /// Whether the panel was closed.
  bool closed = false;

  int _burnsTotal = 0;
  int _burnsDone = 0;

  void _update({
    _StageView? save,
    _StageView? burns,
    bool? saved,
    bool? finished,
  }) => load.value = (
    checked: load.value.checked,
    save: save ?? load.value.save,
    burns: burns ?? load.value.burns,
    saved: saved ?? load.value.saved,
    finished: finished ?? load.value.finished,
  );

  void saving(int done, int total, String? saving) => _update(
    save: (
      state: _Stage.running,
      detail: saving == null
          ? ''
          : l10n.trainingHistorySaving(done + 1, total, saving),
      value: total == 0 ? null : done / total,
    ),
  );

  void saveFailed(Object error) => _update(
    save: (
      state: _Stage.failed,
      detail: l10n.trainingHistorySaveFailed(
        ApiProblem.from(error).message(l10n),
      ),
      value: null,
    ),
    finished: true,
  );

  void saved(TrainingHistoryResult loaded) {
    _burnsTotal = loaded.burnsPending;
    _update(
      save: (
        state: _Stage.done,
        detail: l10n.trainingHistorySaved(
          loaded.blocksAdded,
          loaded.sessionsAdded,
        ),
        value: 1,
      ),
      burns: (
        state: _Stage.running,
        detail: l10n.trainingHistoryBurning(0, _burnsTotal),
        value: _burnsTotal == 0 ? null : 0,
      ),
      saved: true,
    );
  }

  void burning(int remaining) {
    _burnsTotal = math.max(_burnsTotal, remaining);
    _burnsDone = _burnsTotal - remaining;
    _update(
      burns: (
        state: _Stage.running,
        detail: l10n.trainingHistoryBurning(_burnsDone, _burnsTotal),
        value: _burnsTotal == 0 ? null : _burnsDone / _burnsTotal,
      ),
    );
  }

  /// [left] is how many burns the server still has to work out.
  void burnsFinished(int? left) => _update(
    burns: (
      state: _Stage.done,
      detail: left == 0
          ? l10n.trainingHistoryBurnsDone(_burnsTotal)
          : l10n.trainingHistoryBurnsLater(_burnsDone, _burnsTotal),
      value: _burnsTotal == 0 ? 1 : _burnsDone / _burnsTotal,
    ),
    finished: true,
  );
}
