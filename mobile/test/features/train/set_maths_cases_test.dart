import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/train/overview_math.dart';

/// The offline overview's set maths (SPEC §5.6) against the cases the
/// server's tests run too (`testdata/set_maths.json`), so the figures on screen
/// don't change when the server answers (FR-TRN-15).
void main() {
  final cases =
      ((jsonDecode(File('../testdata/set_maths.json').readAsStringSync())
                  as Map<String, Object?>)['cases']!
              as List)
          .cast<Map<String, Object?>>();

  for (final c in cases) {
    test(c['name']! as String, () {
      final sets = (c['sets']! as List).cast<Map<String, Object?>>();
      var view = <String, Object?>{
        'id': 'w-1',
        'volume': 0,
        'setsDone': 0,
        'previousVolume': c['previousVolume'],
        'exercises': [
          {
            'id': 'e-1',
            'exerciseId': 'x-1',
            'restSeconds': 90,
            'volume': 0,
            'setsDone': 0,
            'plannedSets': sets.length,
            'sets': [
              for (final (i, set) in sets.indexed)
                {
                  'setNo': i + 1,
                  'done': false,
                  'notes': '',
                  if (set['last'] case final Map<String, Object?> last)
                    'last': {
                      'loadCounted': last['counted'],
                      'reps': last['reps'],
                    },
                },
            ],
          },
        ],
      };
      for (final (i, set) in sets.indexed) {
        view = OverviewMath.logSet(
          view,
          entryId: 'e-1',
          setNo: i + 1,
          setId: 's-$i',
          entered: set['counted']! as num,
          reps: set['reps']! as int,
          kind: set['kind']! as String,
          at: DateTime.utc(2026, 11, 28, 9, i),
        );
      }

      final expected = c['expected']! as Map<String, Object?>;
      // Kilos to the hundredth, as the server keeps them.
      Matcher kg(Object? figure) => closeTo(figure! as num, 0.006);
      expect(view['volume'], kg(expected['volume']));
      expect(view['setsDone'], expected['setsDone']);
      final exercise = (view['exercises']! as List).single as Map;
      final rows = (exercise['sets']! as List).cast<Map<String, Object?>>();
      final changes = expected['volumeChanges']! as List;
      for (final (i, change) in changes.indexed) {
        expect(
          rows[i]['volumeChange'],
          change == null ? isNull : kg(change),
          reason: 'set ${i + 1}',
        );
      }
      final pace = view['pace']! as Map<String, Object?>;
      final wanted = expected['pace']! as Map<String, Object?>;
      expect(pace['today'], kg(wanted['today']));
      expect(pace['last'], kg(wanted['last']));
      expect(pace['percent'], wanted['percent']);
      expect(view['beatPrevious'], expected['beatPrevious']);
    });
  }
}
