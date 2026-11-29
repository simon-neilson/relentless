import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_timezone/flutter_timezone.dart';

/// The phone's IANA timezone, such as Australia/Sydney. Registration sends it,
/// because days are counted in the user's own timezone (SPEC §5.1).
final deviceTimezoneProvider = FutureProvider<String>(
  (ref) async => (await FlutterTimezone.getLocalTimezone()).identifier,
);
