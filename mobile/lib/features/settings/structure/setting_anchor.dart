import 'dart:async';

import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../../theme/tokens.g.dart';

/// Where a search result lands (FR-SET-08): a control on a screen, named by
/// an anchor. Opening the screen with `?at=<anchor>` scrolls to the control
/// and makes it glow for about 1.5 seconds, or shows a still edge when the
/// phone asks for reduced motion.
///
/// Every anchor in the search's places (settings_places.dart) and every
/// server setting's `home` must be on its screen: a test checks.
class SettingAnchor extends StatefulWidget {
  const SettingAnchor({super.key, required this.id, required this.child});

  /// The anchor's name, as `?at=` and the places list write it.
  final String id;
  final Widget child;

  /// The query parameter that names the anchor to land on.
  static const param = 'at';

  /// [location] with `?at=` [anchor] added.
  static String at(String location, String anchor) {
    final uri = Uri.parse(location);
    return uri
        .replace(queryParameters: {...uri.queryParameters, param: anchor})
        .toString();
  }

  /// The anchor this screen was opened at, or null.
  static String? landingOf(BuildContext context) {
    try {
      return GoRouterState.of(context).uri.queryParameters[param];
    } on GoError {
      // Not under the router, as in some widget tests.
      return null;
    }
  }

  @override
  State<SettingAnchor> createState() => _SettingAnchorState();
}

class _SettingAnchorState extends State<SettingAnchor>
    with SingleTickerProviderStateMixin {
  static const _glowFor = Duration(milliseconds: 1500);

  late final _glow = AnimationController(vsync: this, duration: _glowFor);
  bool _landed = false;
  bool _still = false;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_landed || SettingAnchor.landingOf(context) != widget.id) return;
    _landed = true;
    _still = MediaQuery.maybeDisableAnimationsOf(context) ?? false;
    WidgetsBinding.instance.addPostFrameCallback((_) => _land());
  }

  Future<void> _land() async {
    if (!mounted) return;
    await Scrollable.ensureVisible(
      context,
      alignment: 0.3,
      duration: _still ? Duration.zero : const Duration(milliseconds: 300),
    );
    if (!mounted) return;
    if (_still) {
      setState(() {});
    } else {
      unawaited(_glow.forward(from: 0));
    }
  }

  @override
  void dispose() {
    _glow.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    if (!_landed) return widget.child;
    if (_still) return _edge(1, widget.child);
    return AnimatedBuilder(
      animation: _glow,
      // Rises quickly, then fades over the rest of the 1.5 seconds.
      builder: (context, child) {
        final t = _glow.value;
        final strength = !_glow.isAnimating && t == 0
            ? 0.0
            : t < 0.15
            ? t / 0.15
            : 1 - (t - 0.15) / 0.85;
        return _edge(strength, child!);
      },
      child: widget.child,
    );
  }

  /// The glow, painted over the control so its own ink still shows.
  Widget _edge(double strength, Widget child) => DecoratedBox(
    key: ValueKey('anchor-glow-${widget.id}'),
    position: DecorationPosition.foreground,
    decoration: BoxDecoration(
      borderRadius: BorderRadius.circular(TokenRadius.tile),
      color: TokenColors.accentLight.withValues(alpha: 0.13 * strength),
      border: Border.all(
        color: TokenColors.accentLight.withValues(alpha: strength),
        width: 1.5,
      ),
    ),
    // Its own Material, so a list tile's ink still shows under the glow.
    child: Material(type: MaterialType.transparency, child: child),
  );
}
