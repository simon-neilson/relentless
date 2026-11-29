import 'package:flutter/widgets.dart';

import '../theme/tokens.g.dart';

/// The `bg.screen` gradient behind every full screen: a soft glow at the top
/// fading into deep midnight.
class ScreenBackground extends StatelessWidget {
  const ScreenBackground({super.key, required this.child});

  final Widget child;

  @override
  Widget build(BuildContext context) {
    return DecoratedBox(
      decoration: const BoxDecoration(gradient: TokenGradients.screen),
      child: child,
    );
  }
}
