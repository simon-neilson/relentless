import '../../api/generated/relentless_api.dart';
import 'live_session.dart';
import 'weight_units.dart';

// The open set's figures, worked out from the session alone (no phone, no
// server): the reducer half of the live session, which LiveSessionController
// runs after each change it makes. Its effects (sending, the outbox) are in
// live_session.dart and training_outbox.dart.

/// [s] with the open set's figures filled in: a done set's as logged, a set
/// still to do from its plan, the suggestion, or the set before. With
/// [keepTouched], figures the person has already changed stay.
LiveSessionState withDraft(LiveSessionState s, {bool keepTouched = false}) {
  if (keepTouched && s.touched) return s;
  final keepRest = keepTouched && s.restTouched;
  final e = s.exercise;
  final setNo = s.currentSetNo;
  final row = e?.sets?.where((x) => x.setNo == setNo).firstOrNull;
  if (row == null) {
    return s.copyWith(clearDraft: true, touched: false, restTouched: false);
  }
  final earlier = e!.sets!
      .where((x) => x.done == true && (x.setNo ?? 0) < setNo!)
      .lastOrNull;
  final count = s.workout?.exercises?.length ?? 1;
  // A set still to do that was planned by hand shows its plan, as yours.
  final raw = (s.view?['exercises'] as List?)
      ?.cast<Map<String, Object?>>()
      .where((x) => x['id'] == e.id)
      .firstOrNull;
  final plan = row.done == true || raw == null
      ? null
      : s.plans.effective(raw, setNo!);
  final own = row.done == true ? null : s.plans.own(e.id!, setNo!);
  return s.copyWith(
    upNext: row.done == true
        ? null
        : (exercise: s.exerciseIndex.clamp(0, count - 1), setNo: setNo!),
    draftRest: keepRest ? s.draftRest : row.restSeconds ?? e.restSeconds ?? 90,
    draftRestOff: keepRest
        ? s.draftRestOff
        : row.restOff ?? e.restAfter == false,
    restTouched: keepRest,
    // Weights in the exercise's unit (FR-TRN-49): a done set as typed, or
    // converted when it was typed in the other unit.
    draftLoad: row.done == true
        ? amountIn(row.toJson(), unitOf(e))
        : suggestedLoad(row, unitOf(e)) ??
              (earlier == null ? null : amountIn(earlier.toJson(), unitOf(e))),
    draftReps: row.done == true
        ? row.reps
        : row.suggestion?.reps ?? earlier?.reps ?? e.repMin,
    // A time starts at zero for the timer, a distance or count from its
    // target or the set before; a number from the set before.
    newQuantities: true,
    draftSeconds: row.done == true ? row.durationSeconds : null,
    draftMeters: row.done == true
        ? row.distanceMeters
        : plan?.meters ?? earlier?.distanceMeters ?? e.targetMeters,
    draftCount: row.done == true
        ? row.count
        : plan?.count ?? earlier?.count ?? e.targetCount,
    draftValue: row.done == true ? row.value : plan?.value ?? earlier?.value,
    touched: own?.hasFigures ?? false,
    // A set still to do is a working set unless it's a warm-up planned
    // before them (FR-TRN-20).
    draftKind: row.kind?.value ?? 'WORKING',
    draftRpe: row.done == true ? row.rpe : null,
    clearRpe: row.done != true || row.rpe == null,
  );
}

/// The suggested weight for [row], in [unit]: the server gives it in the
/// exercise's unit, else in kg alone.
num? suggestedLoad(SetView row, WeightUnit unit) {
  final suggestion = row.suggestion;
  if (suggestion?.amount case final amount?) return amount;
  final kg = suggestion?.load;
  return kg == null ? null : (unit.fromKg(kg) * 100).round() / 100;
}
