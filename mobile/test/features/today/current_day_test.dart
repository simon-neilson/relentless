import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/core/clock.dart';
import 'package:relentless/features/log/log_date.dart';
import 'package:relentless/features/today/today_data.dart';

/// Today by the cut-off rule moves on when the day ends, for an app left open
/// overnight (SPEC §5.1).
void main() {
  late DateTime now;
  late ProviderContainer container;

  setUp(() {
    // 10 pm on Monday 30 November 2026.
    now = DateTime(2026, 11, 30, 22);
    container = ProviderContainer(
      overrides: [
        clockProvider.overrideWithValue(() => now),
        cutoffHourProvider.overrideWith((ref) async => 3),
      ],
    );
    addTearDown(container.dispose);
  });

  Future<void> loaded() => container.read(cutoffHourProvider.future);

  test('moves on to the new day once the day has ended', () async {
    container.listen(currentDayProvider, (_, _) {});
    await loaded();
    expect(container.read(currentDayProvider), DateTime(2026, 11, 30));

    // After midnight, before the cut-off hour, it's still Monday.
    now = DateTime(2026, 12, 1, 1, 30);
    container.read(currentDayProvider.notifier).check();
    expect(container.read(currentDayProvider), DateTime(2026, 11, 30));

    now = DateTime(2026, 12, 1, 6, 56);
    container.read(currentDayProvider.notifier).check();
    expect(container.read(currentDayProvider), DateTime(2026, 12, 1));
  });

  test('the Log tab logs to the new day once the day has ended', () async {
    container.listen(logDateProvider, (_, _) {});
    await loaded();
    expect(container.read(logDateProvider), DateTime(2026, 11, 30));

    now = DateTime(2026, 12, 1, 6, 56);
    container.read(currentDayProvider.notifier).check();
    expect(container.read(logDateProvider), DateTime(2026, 12, 1));
  });

  test('a day picked on the date chip stays when the day ends', () async {
    container.listen(logDateProvider, (_, _) {});
    await loaded();
    container.read(logDateProvider.notifier).set(DateTime(2026, 11, 28, 9));
    expect(container.read(logDateProvider), DateTime(2026, 11, 28));

    now = DateTime(2026, 12, 1, 6, 56);
    container.read(currentDayProvider.notifier).check();
    expect(container.read(logDateProvider), DateTime(2026, 11, 28));

    container.read(logDateProvider.notifier).reset();
    expect(container.read(logDateProvider), DateTime(2026, 12, 1));
  });

  test('picking today follows today again', () async {
    container.listen(logDateProvider, (_, _) {});
    await loaded();
    container.read(logDateProvider.notifier).set(DateTime(2026, 11, 30));

    now = DateTime(2026, 12, 1, 6, 56);
    container.read(currentDayProvider.notifier).check();
    expect(container.read(logDateProvider), DateTime(2026, 12, 1));
  });
}
