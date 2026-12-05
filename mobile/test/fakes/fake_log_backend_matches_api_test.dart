import 'dart:convert';

import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';

import '../helpers/fake_backend.dart';
import '../helpers/fake_log_backend.dart';
import '../helpers/recorded.dart';

/// The Log fake held to the real API: what the backend recorded for a
/// made-up account's Log (recorded.dart, scenario "log") is done again with
/// FakeLogBackend, which has to answer as the API did. When the API changes,
/// the recording changes, and this fails until the fake follows.
///
/// Left out of the comparison: ids (each side makes its own, so they are
/// paired instead), who made an entry or a change (the coach in the app's
/// tests, a form in the recording) and the meal a food lands in (from the
/// person's clock).
void main() {
  const ignored = {'source', 'mealSlot', 'origin'};
  bool isId(String key) => key == 'id' || key.endsWith('Id') || key == 'undoes';

  Object? comparable(Object? json) => switch (json) {
    final Map<String, Object?> map => {
      for (final MapEntry(:key, :value) in map.entries)
        if (!ignored.contains(key))
          key: isId(key) && value != null ? '<id>' : comparable(value),
    },
    final List<Object?> list => [for (final item in list) comparable(item)],
    final num n => n.toDouble(),
    _ => json,
  };

  test(
    'entries logged, changed, deleted and back, undone, days closed, '
    'and chips tapped, as the API answers (FR-LOG, FR-HIST-03, D76)',
    () async {
      final api = Recorded('log');
      final backend = FakeBackend();
      final log = FakeLogBackend(backend)
        ..serveDays(DateTime(2026, 11, 28), DateTime(2026, 11, 29));
      // The API's ids, by the fake's for the same thing.
      final ids = <String, String>{};

      void pair(Object? fromApi, Object? fromFake) {
        switch ((fromApi, fromFake)) {
          case (final Map<String, Object?> a, final Map<String, Object?> f):
            for (final MapEntry(:key, :value) in a.entries) {
              if (isId(key) && value is String && f[key] is String) {
                ids[value] = f[key]! as String;
              } else {
                pair(value, f[key]);
              }
            }
          case (final List<Object?> a, final List<Object?> f)
              when a.length == f.length:
            for (var i = 0; i < a.length; i++) {
              pair(a[i], f[i]);
            }
        }
      }

      void same(Object? fromFake, Object? fromApi, String what) {
        expect(comparable(fromFake), comparable(fromApi), reason: what);
        pair(fromApi, fromFake);
      }

      /// Sends the recorded request for [key] to the fake, with its ids, and
      /// checks the answer is the API's.
      Future<void> replay(String key, {int nth = 0}) async {
        final exchange = api.exchange(key, nth: nth);
        var path = exchange.path;
        ids.forEach(
          (fromApi, fromFake) => path = path.replaceAll(fromApi, fromFake),
        );
        final uri = Uri.parse(path);
        final answer = await backend.fetch(
          RequestOptions(
            method: exchange.method,
            path: uri.path,
            queryParameters: uri.queryParameters,
            data: exchange.body,
            headers: {'Authorization': 'Bearer access'},
          ),
          null,
          null,
        );
        final text = await utf8.decodeStream(answer.stream);
        final what =
            '${exchange.method} ${exchange.path} ${exchange.body ?? ''}';
        expect(answer.statusCode, exchange.status, reason: what);
        same(text.isEmpty ? null : jsonDecode(text), exchange.response, what);
      }

      const day = 'GET /api/v1/days/2026-11-29';
      await replay(day);

      // Food, a measurement and an activity logged at once.
      final logged = api.response('POST /api/v1/entries');
      final made = [
        log.food('Flat white', kcal: 120, protein: 6, carbs: 9, fat: 6),
        log.measurement(
          'waist',
          'Waist at navel',
          88.5,
          'cm',
          time: '07:30:00',
        ),
        log.activity('Walk', type: 'walk', durationMin: 30, activeKcal: 140),
      ];
      same(made, logged['entries'], 'the entries logged');
      final changeset =
          (log.logged(made)['applied']! as Map)['changesetId']! as String;
      ids[logged['changesetId']! as String] = changeset;
      // What the form called it, as the coach would give its own words.
      log.changesetDescriptions[changeset] =
          api.response('GET /api/v1/changesets/')['description']! as String;

      // Changed, deleted and brought back.
      await replay('GET /api/v1/entries/');
      await replay('PATCH /api/v1/entries/');
      await replay('PATCH /api/v1/entries/', nth: 1);
      await replay('DELETE /api/v1/entries/');
      await replay('POST /api/v1/entries/');
      // A delete undone brings the entry back.
      await replay('DELETE /api/v1/entries/', nth: 1);
      await replay('POST /api/v1/changesets/');
      await replay(day, nth: 1);

      // Undoing the log over later changes asks first, then drops them.
      log.conflicted.add(changeset);
      await replay('POST /api/v1/changesets/', nth: 1);
      await replay('POST /api/v1/changesets/', nth: 2);
      await replay(day, nth: 2);

      await replay('POST /api/v1/days/2026-11-29/close');
      await replay('POST /api/v1/days/2026-11-29/reopen');

      // A chip: tapped twice, set to 3, and logged on another day.
      final banana = api.response('POST /api/v1/library/foods');
      log.addFoodChip('Banana', kcal: 105, carbs: 27, basis: 'PER_PIECE');
      same(log.chipFoods.single, {...banana, 'useCount': 3}, 'the chip');
      await replay('POST /api/v1/library/foods/');
      await replay('POST /api/v1/library/foods/', nth: 1);
      await replay('PUT /api/v1/library/foods/');
      await replay('GET /api/v1/library/foods/day');
      await replay('POST /api/v1/library/foods/', nth: 2);
      await replay(day, nth: 3);

      // Library foods and measurement types carry the API's fields.
      log.serveLibrary();
      await replay('POST /api/v1/library/foods');
      final type = log.addMeasurementType('waist', 'Waist at navel', 'cm');
      final apiType =
          (api.response('GET /api/v1/measurement-types')['types']! as List)
                  .first
              as Map<String, Object?>;
      expect(type.keys.toSet(), apiType.keys.toSet());
    },
  );
}
