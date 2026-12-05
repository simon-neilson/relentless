import 'package:flutter_test/flutter_test.dart';

import '../helpers/api_spec.dart';

import 'package:relentless/api/generated/relentless_api.dart';

/// The backend writes empty fields as explicit nulls. The generated models
/// accept them only where its OpenAPI spec says a field can be null, so these
/// fail if a nullable field loses its `@Schema(nullable = true)`.
void main() {
  test('a profile with nothing filled in parses', () {
    final profile = ProfileResponse.fromJson(
      apiJson(
        'ProfileResponse',
        apiJson('ProfileResponse', {
          'id': '0b0f4e9c-1c5e-4c62-9d0e-3f1f8f0f6a11',
          'email': 'someone@example.test',
          'preferredName': null,
          'timezone': 'Australia/Sydney',
          'units': 'METRIC',
          'weekStart': 'MONDAY',
          'dob': null,
          'sex': null,
          'heightCm': null,
          'createdAt': '2026-11-01T00:00:00Z',
        }),
      ),
    );

    expect(profile.preferredName, isNull);
    expect(profile.dob, isNull);
    expect(profile.sex, isNull);
    expect(profile.heightCm, isNull);
    expect(profile.units, ProfileResponseUnits.metric);
  });

  test('a consent that was never given parses', () {
    final consent = ConsentStatus.fromJson(
      apiJson(
        'ConsentStatus',
        apiJson('ConsentStatus', {
          'kind': 'AI_PROCESSING',
          'currentVersion': 1,
          'grantedVersion': null,
          'grantedAt': null,
          'withdrawnAt': null,
          'current': false,
        }),
      ),
    );

    expect(consent.grantedVersion, isNull);
    expect(consent.grantedAt, isNull);
    expect(consent.withdrawnAt, isNull);
    expect(consent.current, isFalse);
  });

  test('a setting with no value or range parses', () {
    final setting = SettingValue.fromJson(
      apiJson(
        'SettingValue',
        apiJson('SettingValue', {
          'key': 'bmr.startKcal',
          'type': 'INTEGER',
          'value': null,
          'defaultValue': null,
          'overridden': false,
          'min': null,
          'max': null,
          'choices': <String>[],
          'nullable': true,
          'description': 'Your starting BMR, if you know it.',
        }),
      ),
    );

    expect(setting.value, isNull);
    expect(setting.min, isNull);
    expect(setting.max, isNull);
  });
}
