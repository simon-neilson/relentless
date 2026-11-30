import 'package:relentless/features/train/rest_alerts.dart';
import 'package:relentless/features/train/rest_buzz.dart';

/// Records what the phone was asked to do around the rest timer.
class FakeRestAlerts implements RestAlerts {
  final scheduled = <(DateTime, String, String)>[];
  final scheduledBuzz = <RestBuzz?>[];
  final finishedBuzz = <RestBuzz?>[];
  var cancelled = 0;
  var finishedCount = 0;
  bool? awake;

  @override
  Future<void> schedule(
    DateTime at, {
    required String title,
    required String body,
    required RestBuzz? buzz,
    required bool sound,
  }) async {
    scheduled.add((at, title, body));
    scheduledBuzz.add(buzz);
  }

  @override
  Future<void> cancel() async => cancelled++;

  @override
  Future<void> finished({required bool sound, required RestBuzz? buzz}) async {
    finishedCount++;
    finishedBuzz.add(buzz);
  }

  final previewed = <RestBuzz>[];

  @override
  Future<void> preview(RestBuzz buzz) async => previewed.add(buzz);

  @override
  Future<void> tick() async {}

  @override
  Future<void> keepAwake(bool on) async => awake = on;
}
