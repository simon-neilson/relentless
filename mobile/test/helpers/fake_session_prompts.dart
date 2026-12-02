import 'package:relentless/features/train/session_prompts.dart';

/// Records the prompts a running session set (FR-NOT-05).
class FakeSessionPrompts implements SessionPrompts {
  final scheduled = <({List<DuePrompt> due, String title})>[];
  var cancelled = 0;

  @override
  Future<void> schedule(List<DuePrompt> due, {required String title}) async =>
      scheduled.add((due: due, title: title));

  @override
  Future<void> cancel() async => cancelled++;
}
