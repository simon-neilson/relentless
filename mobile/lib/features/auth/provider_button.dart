import 'package:flutter/foundation.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import 'browser_sign_in.dart';

/// Whether Apple goes above Google: on an iPhone, where Apple's guidelines
/// want Sign in with Apple given at least equal standing (FR-IOS-02).
bool appleFirst(List<BrowserProvider> offered, {TargetPlatform? platform}) =>
    (platform ?? defaultTargetPlatform) == TargetPlatform.iOS &&
    offered.contains(BrowserProvider.apple);

/// "Continue with Microsoft" or "Continue with Apple", with the provider's own
/// mark as its sign-in guidelines ask (D59). A quieter, outlined pill below
/// the screen's one gradient action.
class ProviderButton extends StatelessWidget {
  const ProviderButton({
    super.key,
    required this.provider,
    required this.onPressed,
    this.label,
  });

  final BrowserProvider provider;

  /// Null disables the button.
  final VoidCallback? onPressed;

  /// Instead of "Continue with …".
  final String? label;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return OutlinedButton.icon(
      onPressed: onPressed,
      style: OutlinedButton.styleFrom(
        minimumSize: const Size.fromHeight(TokenLayout.minTouchTarget + 4),
        shape: const StadiumBorder(),
        foregroundColor: TokenColors.textPrimary,
        side: const BorderSide(color: TokenColors.borderGlass),
        textStyle: TokenText.body.copyWith(fontWeight: FontWeight.w600),
      ),
      icon: ProviderMark(provider),
      label: Text(
        label ??
            switch (provider) {
              BrowserProvider.microsoft => l10n.signInMicrosoft,
              BrowserProvider.apple => l10n.signInApple,
            },
      ),
    );
  }
}

/// The provider's own mark, at [size].
class ProviderMark extends StatelessWidget {
  const ProviderMark(this.provider, {super.key, this.size = 18});

  final BrowserProvider provider;
  final double size;

  @override
  Widget build(BuildContext context) => SizedBox.square(
    dimension: size,
    child: switch (provider) {
      BrowserProvider.microsoft => const _MicrosoftMark(),
      BrowserProvider.apple => const _AppleMark(),
    },
  );
}

/// Microsoft's four squares. Its colours are its logo, not the app's palette,
/// so they're the one place colours are written out.
class _MicrosoftMark extends StatelessWidget {
  const _MicrosoftMark();

  @override
  Widget build(BuildContext context) =>
      CustomPaint(painter: _MicrosoftPainter());
}

class _MicrosoftPainter extends CustomPainter {
  static const _colours = [
    Color(0xFFF25022),
    Color(0xFF7FBA00),
    Color(0xFF00A4EF),
    Color(0xFFFFB900),
  ];

  @override
  void paint(Canvas canvas, Size size) {
    final unit = size.shortestSide / 21;
    for (final (index, colour) in _colours.indexed) {
      final x = (index % 2) * 11 * unit;
      final y = (index ~/ 2) * 11 * unit;
      canvas.drawRect(
        Rect.fromLTWH(x, y, 10 * unit, 10 * unit),
        Paint()..color = colour,
      );
    }
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}

/// Apple's mark, in the button's text colour.
class _AppleMark extends StatelessWidget {
  const _AppleMark();

  @override
  Widget build(BuildContext context) => CustomPaint(
    painter: _ApplePainter(
      IconTheme.of(context).color ?? TokenColors.textPrimary,
    ),
  );
}

class _ApplePainter extends CustomPainter {
  _ApplePainter(this.colour);

  final Color colour;

  /// The mark on a 24-unit square, as relative cubic curves.
  static const _path =
      'M12.152 6.896c-.948 0-2.415-1.078-3.96-1.04-2.04.027-3.91 1.183-4.961 3.014-2.117 3.675-.546 9.103 1.519 12.09 1.013 1.454 2.208 3.09 3.792 3.039 1.52-.065 2.09-.987 3.935-.987 1.831 0 2.35.987 3.96.948 1.637-.026 2.676-1.48 3.676-2.948 1.156-1.688 1.636-3.325 1.662-3.415-.039-.013-3.182-1.221-3.22-4.857-.026-3.04 2.48-4.494 2.597-4.559-1.429-2.09-3.623-2.324-4.39-2.376-2-.156-3.675 1.09-4.61 1.09z'
      'M15.53 3.83c.843-1.012 1.4-2.427 1.245-3.83-1.207.052-2.662.805-3.532 1.818-.78.896-1.454 2.338-1.273 3.714 1.338.104 2.715-.688 3.559-1.701z';

  @override
  void paint(Canvas canvas, Size size) {
    canvas.scale(size.shortestSide / 24);
    canvas.drawPath(parseMarkPath(_path), Paint()..color = colour);
  }

  @override
  bool shouldRepaint(covariant _ApplePainter oldDelegate) =>
      oldDelegate.colour != colour;
}

/// Reads the little of SVG path syntax the mark uses: absolute moves (M),
/// relative cubic curves (c) and closes (z).
@visibleForTesting
Path parseMarkPath(String data) {
  final path = Path();
  final tokens = RegExp(r'[MmCcZz]|-?(?:\d+\.?\d*|\.\d+)')
      .allMatches(data)
      .map((m) => m.group(0)!)
      .toList();
  var x = 0.0;
  var y = 0.0;
  var command = 'M';
  var i = 0;
  double next() => double.parse(tokens[i++]);
  while (i < tokens.length) {
    if (RegExp(r'^[MmCcZz]$').hasMatch(tokens[i])) {
      command = tokens[i++];
      if (command == 'z' || command == 'Z') {
        path.close();
        continue;
      }
    }
    switch (command) {
      case 'M':
        x = next();
        y = next();
        path.moveTo(x, y);
      case 'c':
        final x1 = x + next(), y1 = y + next();
        final x2 = x + next(), y2 = y + next();
        final ex = x + next(), ey = y + next();
        path.cubicTo(x1, y1, x2, y2, ex, ey);
        x = ex;
        y = ey;
      default:
        throw FormatException('Unsupported path command $command');
    }
  }
  return path;
}
