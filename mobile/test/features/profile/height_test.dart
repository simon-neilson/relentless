import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/profile/height.dart';

void main() {
  test('converts centimetres to feet and whole inches', () {
    expect(Height.toFeetAndInches(178), (feet: 5, inches: 10));
    expect(Height.toFeetAndInches(170.5), (feet: 5, inches: 7));
    // 182.9 cm is 72.0 inches: six feet, not five feet twelve.
    expect(Height.toFeetAndInches(182.9), (feet: 6, inches: 0));
  });

  test('converts feet and inches to centimetres, to one decimal place', () {
    expect(Height.fromFeetAndInches(feet: 5, inches: 10), 177.8);
    expect(Height.fromFeetAndInches(feet: 6, inches: 0), 182.9);
  });

  test('the range in feet and inches matches the range in centimetres', () {
    bool allowed(int feet, int inches) =>
        Height.inRange(Height.fromFeetAndInches(feet: feet, inches: inches));

    expect(allowed(1, 7), isFalse);
    expect(allowed(1, 8), isTrue);
    expect(allowed(8, 11), isTrue);
    expect(allowed(9, 0), isFalse);
  });
}
