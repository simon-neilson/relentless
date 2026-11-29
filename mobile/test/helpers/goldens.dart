import 'dart:io';

/// Golden images are rendered and checked on Linux, as CI runs them. Other
/// platforms anti-alias text slightly differently, so they skip golden tests.
/// See README.md, "Tests and checks", for how to update them.
final bool skipGoldens = !Platform.isLinux;
