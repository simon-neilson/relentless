part of 'bmr_working.dart';

// Resting burn's working: the days that count.

/// The days the weight change is read over, one square each: counted, filled
/// in later, not logged, or left out, with the dates they run between. Drawn
/// only when they aren't all the same, with the server's words on what that
/// does.
class _DaysCard extends StatelessWidget {
  const _DaysCard({required this.b});

  final ExplanationBmr b;

  /// Each kind of day there is, with how many.
  List<_KeyItem> _key(AppLocalizations l10n, List<BmrDay> days) {
    int count(BmrDayKind kind) => days.where((d) => d.kind == kind).length;
    final logged = count(BmrDayKind.logged);
    final later = count(BmrDayKind.filledLater);
    final none = count(BmrDayKind.notLogged);
    final leftOut = count(BmrDayKind.leftOut);
    final open = count(BmrDayKind.open);
    // With an answer of their own, the filled squares are the days that count
    // in it. With none, they're only the days that are logged.
    final sum = b.equation?.resting != null;
    return [
      if (logged > 0)
        _KeyItem(
          _Mark.square,
          TokenColors.entryIn,
          sum ? l10n.workingKeyCounted(logged) : l10n.workingKeyLogged(logged),
        ),
      if (later > 0)
        _KeyItem(
          _Mark.dashedSquare,
          TokenColors.textMuted,
          (b.fromWeighIns ?? true)
              ? l10n.workingKeyLaterNotCounted(later)
              : l10n.workingKeyLater(later),
        ),
      if (none > 0)
        _KeyItem(
          _Mark.faintSquare,
          TokenColors.textMuted,
          l10n.workingKeyNotLogged(none),
        ),
      if (leftOut > 0)
        _KeyItem(
          _Mark.dotSquare,
          TokenColors.textMuted,
          l10n.workingKeyDaysLeftOut(leftOut),
        ),
      if (open > 0)
        _KeyItem(
          _Mark.faintSquare,
          TokenColors.textMuted,
          l10n.workingKeyOpen(open),
        ),
    ];
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final days = b.days ?? const <BmrDay>[];
    final title = b.daysTitle ?? '';
    final from = days.isEmpty ? null : days.first.date;
    final to = days.isEmpty ? null : days.last.date;
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(title),
          const SizedBox(height: TokenSpace.s10),
          ExcludeSemantics(child: _DaySquares(days: days)),
          if (from != null && to != null && from != to) ...[
            const SizedBox(height: TokenSpace.s4),
            Text(l10n.workingDayRun(_day(from), _day(to)), style: _muted),
          ],
          const SizedBox(height: TokenSpace.s8),
          // The key counts each kind, so no sentence has to.
          _KeyRow(_key(l10n, days)),
          for (final note in b.dayNotes ?? const <String>[]) ...[
            const SizedBox(height: TokenSpace.s8),
            Text(note, style: _muted),
          ],
        ],
      ),
    );
  }
}

class _DaySquares extends StatelessWidget {
  const _DaySquares({required this.days});

  final List<BmrDay> days;

  @override
  Widget build(BuildContext context) {
    final weekday = DateFormat('E', 'en_AU');
    final compact = days.length > 10;
    final squares = [
      for (final day in days)
        _DaySquare(
          kind: day.kind ?? BmrDayKind.notLogged,
          label: compact || day.date == null
              ? ''
              : weekday.format(ApiDate.parse(day.date!)).substring(0, 1),
        ),
    ];
    if (!compact) {
      return Row(
        children: [
          for (var i = 0; i < squares.length; i++) ...[
            if (i > 0) const SizedBox(width: 6),
            Expanded(child: squares[i]),
          ],
        ],
      );
    }
    return Wrap(
      spacing: 4,
      runSpacing: 4,
      children: [
        for (final s in squares) SizedBox(width: 18, height: 18, child: s),
      ],
    );
  }
}

class _DaySquare extends StatelessWidget {
  const _DaySquare({required this.kind, required this.label});

  final BmrDayKind kind;
  final String label;

  @override
  Widget build(BuildContext context) {
    final logged = kind == BmrDayKind.logged;
    final leftOut = kind == BmrDayKind.leftOut;
    final faint =
        kind == BmrDayKind.notLogged || kind == BmrDayKind.open || leftOut;
    final radius = label.isEmpty ? 5.0 : 8.0;
    return CustomPaint(
      painter: logged
          ? null
          : leftOut
          ? _CentreDotPainter(TokenColors.textMuted.withValues(alpha: 0.6))
          : _DashedBorderPainter(
              color: kind == BmrDayKind.filledLater
                  ? TokenColors.textMuted
                  : TokenColors.textMuted.withValues(alpha: 0.35),
              radius: radius,
            ),
      child: Container(
        height: label.isEmpty ? 18 : 30,
        decoration: BoxDecoration(
          color: logged ? TokenColors.entryIn.withValues(alpha: 0.3) : null,
          borderRadius: BorderRadius.circular(radius),
        ),
        alignment: Alignment.center,
        child: Text(
          // A day left out is a dot, with no letter over it.
          leftOut ? '' : label,
          style: TokenText.caption.copyWith(
            color: faint
                ? TokenColors.textMuted.withValues(alpha: 0.6)
                : TokenColors.textMuted,
          ),
        ),
      ),
    );
  }
}

class _DashedBorderPainter extends CustomPainter {
  _DashedBorderPainter({required this.color, required this.radius});

  final Color color;
  final double radius;

  @override
  void paint(Canvas canvas, Size size) {
    _dashedPath(
      canvas,
      Path()..addRRect(
        RRect.fromRectAndRadius(
          (Offset.zero & size).deflate(0.75),
          Radius.circular(radius),
        ),
      ),
      color,
      width: 1.5,
      dash: 3,
      gap: 3,
    );
  }

  @override
  bool shouldRepaint(_DashedBorderPainter old) =>
      old.color != color || old.radius != radius;
}

class _CentreDotPainter extends CustomPainter {
  _CentreDotPainter(this.color);

  final Color color;

  @override
  void paint(Canvas canvas, Size size) {
    canvas.drawCircle(size.center(Offset.zero), 1.8, Paint()..color = color);
  }

  @override
  bool shouldRepaint(_CentreDotPainter old) => old.color != color;
}
