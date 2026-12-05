import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/train/overview_math.dart';

import '../../helpers/recorded.dart';

/// The phone's own copy of how a logged set changes a session overview
/// (OverviewMath, used offline and before the server answers) held to what
/// the server answered for the same sets (recorded.dart, scenario
/// `training`). Suggestions and set versions are left out: the phone waits
/// for the server's (D80).
void main() {
  /// [json] with times read as instants, numbers to two places (the phone
  /// adds in floating point, the server in decimals) and suggestions and
  /// versions left out, for comparing.
  Object? comparable(Object? json) => switch (json) {
    final Map<String, Object?> map => {
      for (final MapEntry(:key, :value) in map.entries)
        if (key != 'suggestion' && key != 'version')
          key: switch (value) {
            final String text
                when DateTime.tryParse(text) != null && text.contains('T') =>
              DateTime.parse(text).toUtc(),
            _ => comparable(value),
          },
    },
    final List<Object?> list => [for (final item in list) comparable(item)],
    final num number => (number * 100).round() / 100,
    _ => json,
  };

  test('logging a set changes the overview as the server does '
      '(FR-TRN-15, SPEC §5.6)', () {
    final training = Recorded('training');
    var view = training.response('POST /api/v1/workouts');
    for (var n = 0; n < 2; n++) {
      final exchange = training.exchange('POST /api/v1/workouts/', nth: n);
      final body = exchange.body! as Map<String, Object?>;
      final mine = OverviewMath.logSet(
        view,
        entryId: body['workoutExerciseId']! as String,
        setNo: body['setNo']! as int,
        setId: body['id']! as String,
        entered: num.parse(body['loadEntered']! as String),
        reps: body['reps'] as int?,
        kind: body['kind']! as String,
        rest: body['restSecondsActual'] as int?,
        at: DateTime.parse(body['completedAt']! as String),
      );
      expect(
        comparable(mine),
        comparable(exchange.response),
        reason: 'set ${body['setNo']}',
      );
      view = Recorded.copy(exchange.response)! as Map<String, Object?>;
    }
  });
}
