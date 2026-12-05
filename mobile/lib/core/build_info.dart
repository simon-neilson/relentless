import 'package:flutter/widgets.dart';

import '../theme/tokens.g.dart';

/// Which build this is, passed in at build time by `tool/build_phone_apk.sh`.
///
/// TEMPORARY: while the owner tests phone builds from screenshots, every
/// screen shows a tiny [BuildLabel] with these, so a screenshot says which
/// build it came from. To switch it off, set `SHOW_BUILD_LABEL=false` in the
/// build script (one line). To remove it, see mobile/README.md, "Build label".
abstract final class BuildInfo {
  /// The one switch for the label. Off unless the build script turns it on,
  /// so `flutter run` and the tests don't show it.
  static const showLabel = bool.fromEnvironment('SHOW_BUILD_LABEL');

  /// versionName+versionCode, such as `0.1.0+29411234`.
  static const version = String.fromEnvironment('BUILD_VERSION');

  /// The versionCode in [version], or null in a build without one, such as
  /// `flutter run` and the tests. Every published build has one: minutes
  /// since 1970, so a later build's is larger (SPEC FR-UPD-01).
  static int? get buildNumber => buildNumberOf(version);

  /// The versionName in [version], such as `0.1.0`, or null without one.
  static String? get versionName {
    final plus = version.indexOf('+');
    final name = plus < 0 ? version : version.substring(0, plus);
    return name.isEmpty ? null : name;
  }

  static int? buildNumberOf(String version) {
    final plus = version.indexOf('+');
    if (plus < 0) return null;
    final build = int.tryParse(version.substring(plus + 1));
    return build != null && build > 0 ? build : null;
  }

  /// The short commit SHA, with `+dirty` if the checkout had uncommitted changes.
  static const commit = String.fromEnvironment('BUILD_COMMIT');

  /// When the build started, in UTC, such as `2026-11-30 02:55Z`.
  static const time = String.fromEnvironment('BUILD_TIME');

  /// The label's text, from whichever parts were passed in: the version and
  /// commit on one line, the time under them. Two short lines keep it in the
  /// corner, clear of the gesture bar in the middle.
  static String get label => [
    [version, commit].where((part) => part.isNotEmpty).join(' '),
    time,
  ].where((line) => line.isNotEmpty).join('\n');
}

/// A faint, tiny build label in the bottom-right corner of every screen, over
/// the system navigation area, where the app has no controls. It's sized to be
/// read from a full-resolution screenshot, not at a glance. It takes no taps
/// and screen readers skip it. See [BuildInfo].
class BuildLabel extends StatelessWidget {
  const BuildLabel({super.key, required this.child, this.text});

  final Widget child;

  /// What to show. Defaults to [BuildInfo.label], and to nothing at all when
  /// [BuildInfo.showLabel] is off.
  final String? text;

  /// Small enough not to get in the way: about 20 pixels tall on a phone's
  /// screenshot.
  static const double _fontSize = 7;

  @override
  Widget build(BuildContext context) {
    final label = text ?? (BuildInfo.showLabel ? BuildInfo.label : '');
    if (label.isEmpty) return child;
    return Stack(
      textDirection: TextDirection.ltr,
      fit: StackFit.passthrough,
      children: [
        child,
        Positioned(
          right: TokenSpace.s4,
          bottom: 2,
          child: IgnorePointer(
            child: ExcludeSemantics(
              child: Text(
                label,
                textDirection: TextDirection.ltr,
                textScaler: TextScaler.noScaling,
                textAlign: TextAlign.right,
                style: TokenText.caption.copyWith(
                  fontSize: _fontSize,
                  height: 1,
                  color: TokenColors.textMuted.withValues(alpha: 0.6),
                  decoration: TextDecoration.none,
                ),
              ),
            ),
          ),
        ),
      ],
    );
  }
}
