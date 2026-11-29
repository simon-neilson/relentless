import 'package:flutter/widgets.dart';

import '../theme/tokens.g.dart';

/// Text filled with the brand gradient, running left to right.
///
/// Only for large or bold text: the wordmark, hero numbers and trend deltas
/// (DESIGN.md §1, rules for the gradient).
class GradientText extends StatelessWidget {
  const GradientText(this.text, {super.key, required this.style});

  final String text;
  final TextStyle style;

  @override
  Widget build(BuildContext context) {
    return ShaderMask(
      blendMode: BlendMode.srcIn,
      shaderCallback: TokenGradients.brand.createShader,
      child: Text(text, style: style),
    );
  }
}
