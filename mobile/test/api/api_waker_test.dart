import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/api_providers.dart';

void main() {
  test('wakes the server on resume only once five minutes have passed', () {
    var now = DateTime(2026, 12, 4, 9);
    var wakes = 0;
    final waker = ApiWaker(wake: () => wakes++, now: () => now);

    // Start-up has just woken it: a quick look at another app needs no poke.
    now = now.add(const Duration(minutes: 2));
    waker.resumed();
    expect(wakes, 0);

    now = now.add(const Duration(minutes: 4));
    waker.resumed();
    expect(wakes, 1);

    now = now.add(const Duration(minutes: 1));
    waker.resumed();
    expect(wakes, 1);

    now = now.add(const Duration(minutes: 30));
    waker.resumed();
    expect(wakes, 2);
  });
}
