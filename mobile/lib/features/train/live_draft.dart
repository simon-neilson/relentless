import '../../api/generated/relentless_api.dart';
import 'live_state.dart';
import 'set_plans.dart';
import 'weight_units.dart';

// The open set's figures, worked out from the session alone (no phone, no
// server): part of the reducer half of the live session (live_changes.dart),
// which LiveSessionController runs after each change it makes. Its effects
// (sending, the outbox) are in live_session.dart and training_outbox.dart.

/// [s] with the open set's figures filled in: a done set's as logged, a set
/// still to do from its plan, the suggestion, or the set before. With
/// [keepTouched], figures the person has already changed stay.
LiveSessionState withDraft(LiveSessionState s, {bool keepTouched = false}) {
  if (keepTouched && s.touched) return s;
  final e = s.exercise;
  final setNo = s.currentSetNo;
  final row = e?.sets?.where((x) => x.setNo == setNo).firstOrNull;
  if (e == null || setNo == null || row == null) {
    return s.copyWith(draft: s.draft.cleared());
  }
  final done = row.done == true;
  final figures = done
      ? _logged(row, e, s.draft)
      : _toDo(s, row, e, setNo, s.draft);
  final keepRest = keepTouched && s.restTouched;
  final count = s.workout?.exercises?.length ?? 1;
  return s.copyWith(
    upNext: done
        ? null
        : (exercise: s.exerciseIndex.clamp(0, count - 1), setNo: setNo),
    draft: keepRest ? figures.restFrom(s.draft) : figures,
  );
}

/// The figures of [row], a set already logged, as logged. A weight shows in
/// the exercise's unit (FR-TRN-49): as typed, or converted when it was typed
/// in the other unit. Weight and reps the set lacks stay as [was].
SetDraft _logged(SetView row, ExerciseView e, SetDraft was) => SetDraft(
  load: amountIn(row.toJson(), unitOf(e)) ?? was.load,
  reps: row.reps ?? was.reps,
  seconds: row.durationSeconds,
  meters: row.distanceMeters,
  count: row.count,
  value: row.value,
  rest: _rest(row, e),
  restOff: _restOff(row, e),
  kind: row.kind?.value ?? 'WORKING',
  rpe: row.rpe,
);

/// The figures of [row], a set still to do: its plan when it was changed by
/// hand, else its suggestion, else the set before it. A time starts at zero
/// for the timer, a distance or count from its target or the set before; a
/// number from the set before. Weight and reps with none of those stay as
/// [was].
SetDraft _toDo(
  LiveSessionState s,
  SetView row,
  ExerciseView e,
  int setNo,
  SetDraft was,
) {
  final earlier = e.sets!
      .where((x) => x.done == true && (x.setNo ?? 0) < setNo)
      .lastOrNull;
  final plan = _plan(s, e, setNo);
  final own = s.plans.own(e.id!, setNo);
  return SetDraft(
    load:
        suggestedLoad(row, unitOf(e)) ??
        _earlierLoad(earlier, unitOf(e)) ??
        was.load,
    reps: row.suggestion?.reps ?? earlier?.reps ?? e.repMin ?? was.reps,
    meters: plan?.meters ?? earlier?.distanceMeters ?? e.targetMeters,
    count: plan?.count ?? earlier?.count ?? e.targetCount,
    value: plan?.value ?? earlier?.value,
    rest: _rest(row, e),
    restOff: _restOff(row, e),
    touched: own?.hasFigures ?? false,
    // A set still to do is a working set unless it's a warm-up planned
    // before them (FR-TRN-20).
    kind: row.kind?.value ?? 'WORKING',
  );
}

/// What set [setNo] of [e] is planned at by hand, own or carried forward.
PlannedSet? _plan(LiveSessionState s, ExerciseView e, int setNo) {
  final raw = (s.view?['exercises'] as List?)
      ?.cast<Map<String, Object?>>()
      .where((x) => x['id'] == e.id)
      .firstOrNull;
  return raw == null ? null : s.plans.effective(raw, setNo);
}

num? _earlierLoad(SetView? earlier, WeightUnit unit) =>
    earlier == null ? null : amountIn(earlier.toJson(), unit);

int _rest(SetView row, ExerciseView e) =>
    row.restSeconds ?? e.restSeconds ?? 90;

bool _restOff(SetView row, ExerciseView e) =>
    row.restOff ?? e.restAfter == false;

/// The suggested weight for [row], in [unit]: the server gives it in the
/// exercise's unit, else in kg alone.
num? suggestedLoad(SetView row, WeightUnit unit) {
  final suggestion = row.suggestion;
  if (suggestion?.amount case final amount?) return amount;
  final kg = suggestion?.load;
  return kg == null ? null : (unit.fromKg(kg) * 100).round() / 100;
}
