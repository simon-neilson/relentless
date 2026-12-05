// GENERATED CODE. Do not edit by hand.
// Source: docs/design/tokens.json (Midnight Glass 1.1.0).
// Regenerate with: dart run tool/generate_design_tokens.dart

import 'package:flutter/animation.dart';
import 'package:flutter/painting.dart';

import 'elliptical_gradient_transform.dart';

/// Colours (`color`). Translucent tokens carry their opacity in the alpha channel.
abstract final class TokenColors {
  /// `bg.base`: #070D22
  static const Color bgBase = Color(0xFF070D22);

  /// `bg.deep`: #03060F
  static const Color bgDeep = Color(0xFF03060F);

  /// `bg.glow`: #13275A
  static const Color bgGlow = Color(0xFF13275A);

  /// `surface.glass`: #FFFFFF at 5%
  static const Color surfaceGlass = Color(0x0DFFFFFF);

  /// `surface.glass.blur`
  static const double surfaceGlassBlur = 18;

  /// `surface.pill`: #FFFFFF at 7%
  static const Color surfacePill = Color(0x12FFFFFF);

  /// `surface.track`: #FFFFFF at 9%
  static const Color surfaceTrack = Color(0x17FFFFFF);

  /// `surface.inset`: #FFFFFF at 6%
  static const Color surfaceInset = Color(0x0FFFFFFF);

  /// `surface.faint`: #FFFFFF at 4%
  static const Color surfaceFaint = Color(0x0AFFFFFF);

  /// `surface.bar`: #0C1634 at 92%
  static const Color surfaceBar = Color(0xEB0C1634);

  /// `border.glass`: #A0BEFF at 16%
  static const Color borderGlass = Color(0x29A0BEFF);

  /// `border.glass.width`
  static const double borderGlassWidth = 1;

  /// `border.faint`: #A0BEFF at 12%
  static const Color borderFaint = Color(0x1FA0BEFF);

  /// `selected.fill`: #2E6BFF at 10%
  static const Color selectedFill = Color(0x1A2E6BFF);

  /// `selected.fillStrong`: #2E6BFF at 22%
  static const Color selectedFillStrong = Color(0x382E6BFF);

  /// `selected.border`: #7FB2FF at 55%
  static const Color selectedBorder = Color(0x8C7FB2FF);

  /// `selected.borderStrong`: #7FB2FF at 60%
  static const Color selectedBorderStrong = Color(0x997FB2FF);

  /// `selected.line`: #7FB2FF at 35%
  static const Color selectedLine = Color(0x597FB2FF);

  /// `selected.glow`: #7FB2FF at 67%
  static const Color selectedGlow = Color(0xAB7FB2FF);

  /// `userBubble.fill`: #2E6BFF at 24%
  static const Color userBubbleFill = Color(0x3D2E6BFF);

  /// `userBubble.border`: #7FB2FF at 35%
  static const Color userBubbleBorder = Color(0x597FB2FF);

  /// `userBubble.border.width`
  static const double userBubbleBorderWidth = 1;

  /// `text.primary`: #F3F6FF
  static const Color textPrimary = Color(0xFFF3F6FF);

  /// `text.muted`: #A3AFCC
  static const Color textMuted = Color(0xFFA3AFCC);

  /// `text.faint`: #A3AFCC at 45%
  static const Color textFaint = Color(0x73A3AFCC);

  /// `text.target`: #C3A6FF
  static const Color textTarget = Color(0xFFC3A6FF);

  /// `text.onGradient`: #061233
  static const Color textOnGradient = Color(0xFF061233);

  /// `accent.blue`: #2E6BFF
  static const Color accentBlue = Color(0xFF2E6BFF);

  /// `accent.light`: #7FB2FF
  static const Color accentLight = Color(0xFF7FB2FF);

  /// `status.warning`: #F5B94A
  static const Color statusWarning = Color(0xFFF5B94A);

  /// `status.error`: #FF6B7A
  static const Color statusError = Color(0xFFFF6B7A);

  /// `status.good`: #5FD99B
  static const Color statusGood = Color(0xFF5FD99B);

  /// `status.behind`: #FF9A3D
  static const Color statusBehind = Color(0xFFFF9A3D);

  /// `entry.in`: #FFB38A
  static const Color entryIn = Color(0xFFFFB38A);

  /// `entry.out`: #5CCFE6
  static const Color entryOut = Color(0xFF5CCFE6);

  /// `entry.estimated`: #A3AFCC
  static const Color entryEstimated = Color(0xFFA3AFCC);

  /// `chart.weight`: #F3F6FF
  static const Color chartWeight = Color(0xFFF3F6FF);

  /// `chart.waist`: #2E6BFF
  static const Color chartWaist = Color(0xFF2E6BFF);

  /// `chart.deficit`: #7FB2FF
  static const Color chartDeficit = Color(0xFF7FB2FF);

  /// `chart.bmr`: #A3AFCC
  static const Color chartBmr = Color(0xFFA3AFCC);

  /// `chart.reference`: #A3AFCC at 50%
  static const Color chartReference = Color(0x80A3AFCC);

  /// `chart.grid`: #FFFFFF at 6%
  static const Color chartGrid = Color(0x0FFFFFFF);
}

/// Gradients (`gradient`).
abstract final class TokenGradients {
  /// `gradient.brand` colours.
  static const List<Color> brandColors = [
    Color(0xFF2E6BFF),
    Color(0xFF7FB2FF),
    Color(0xFFFFFFFF),
  ];

  /// `gradient.brand` stop positions.
  static const List<double> brandStops = [0, 0.55, 1];

  /// The brand gradient, running left to right. Rotate it with `begin` and `end` for other directions.
  static const LinearGradient brand = LinearGradient(
    colors: brandColors,
    stops: brandStops,
  );

  /// `gradient.screen`: the background of every full screen, an ellipse 120% wide and 70% tall centred at (50%, -10%).
  static const RadialGradient screen = RadialGradient(
    center: Alignment(0, -1.2),
    radius: 0.5,
    colors: [Color(0xFF13275A), Color(0xFF070D22), Color(0xFF03060F)],
    stops: [0, 0.55, 1],
    transform: EllipticalGradientTransform(
      center: Offset(0.5, -0.1),
      radiusX: 1.2,
      radiusY: 0.7,
      baseRadius: 0.5,
    ),
  );
}

/// Font families (`font`), as declared in pubspec.yaml.
abstract final class TokenFonts {
  static const String display = 'Space Grotesk';
  static const String body = 'Inter';
}

/// Text styles (`type`). Colour comes from the theme. Every style uses tabular figures.
abstract final class TokenText {
  /// `type.wordmark`: display 30 / 700, in capitals (see [wordmarkUppercase]).
  static const TextStyle wordmark = TextStyle(
    fontFamily: TokenFonts.display,
    fontSize: 30,
    fontWeight: FontWeight.w700,
    letterSpacing: 4.2,
    fontFeatures: [FontFeature.tabularFigures()],
  );

  /// Show [wordmark] text in capitals.
  static const bool wordmarkUppercase = true;

  /// `type.displayHero`: display 52 / 700.
  static const TextStyle displayHero = TextStyle(
    fontFamily: TokenFonts.display,
    fontSize: 52,
    fontWeight: FontWeight.w700,
    letterSpacing: -1.56,
    fontFeatures: [FontFeature.tabularFigures()],
  );

  /// `type.displayXL`: display 34 / 700.
  static const TextStyle displayXL = TextStyle(
    fontFamily: TokenFonts.display,
    fontSize: 34,
    fontWeight: FontWeight.w700,
    fontFeatures: [FontFeature.tabularFigures()],
  );

  /// `type.displayL`: display 28 / 600.
  static const TextStyle displayL = TextStyle(
    fontFamily: TokenFonts.display,
    fontSize: 28,
    fontWeight: FontWeight.w600,
    fontFeatures: [FontFeature.tabularFigures()],
  );

  /// `type.displayM`: display 20 / 600.
  static const TextStyle displayM = TextStyle(
    fontFamily: TokenFonts.display,
    fontSize: 20,
    fontWeight: FontWeight.w600,
    fontFeatures: [FontFeature.tabularFigures()],
  );

  /// `type.title`: display 17 / 600.
  static const TextStyle title = TextStyle(
    fontFamily: TokenFonts.display,
    fontSize: 17,
    fontWeight: FontWeight.w600,
    fontFeatures: [FontFeature.tabularFigures()],
  );

  /// `type.body`: body 15 / 400.
  static const TextStyle body = TextStyle(
    fontFamily: TokenFonts.body,
    fontSize: 15,
    fontWeight: FontWeight.w400,
    height: 1.45,
    fontFeatures: [FontFeature.tabularFigures()],
  );

  /// `type.bodyS`: body 14 / 400.
  static const TextStyle bodyS = TextStyle(
    fontFamily: TokenFonts.body,
    fontSize: 14,
    fontWeight: FontWeight.w400,
    fontFeatures: [FontFeature.tabularFigures()],
  );

  /// `type.label`: body 12 / 600, in capitals (see [labelUppercase]).
  static const TextStyle label = TextStyle(
    fontFamily: TokenFonts.body,
    fontSize: 12,
    fontWeight: FontWeight.w600,
    letterSpacing: 0.96,
    fontFeatures: [FontFeature.tabularFigures()],
  );

  /// Show [label] text in capitals.
  static const bool labelUppercase = true;

  /// `type.caption`: body 11 / 400.
  static const TextStyle caption = TextStyle(
    fontFamily: TokenFonts.body,
    fontSize: 11,
    fontWeight: FontWeight.w400,
    fontFeatures: [FontFeature.tabularFigures()],
  );
}

/// Corner radii (`radius`).
abstract final class TokenRadius {
  static const double card = 22;
  static const double tile = 16;
  static const double chip = 12;
  static const double pill = 999;
}

/// The spacing scale (`space`).
abstract final class TokenSpace {
  static const double s4 = 4;
  static const double s8 = 8;
  static const double s10 = 10;
  static const double s12 = 12;
  static const double s14 = 14;
  static const double s16 = 16;
  static const double s18 = 18;
  static const double s20 = 20;
  static const double s24 = 24;
  static const double s28 = 28;
}

/// Layout (`layout`).
abstract final class TokenLayout {
  static const double screenPaddingX = 20;
  static const double screenPaddingTop = 22;
  static const double cardGap = 14;
  static const double minTouchTarget = 44;
}

/// Soft glows (`glow`), used instead of drop shadows.
abstract final class TokenGlow {
  /// `glow.card`: #4078FF at 18%, 40 px blur.
  static const BoxShadow card = BoxShadow(
    color: Color(0x2E4078FF),
    blurRadius: 40,
  );

  /// `glow.action`: #508CFF at 55%, 24 px blur.
  static const BoxShadow action = BoxShadow(
    color: Color(0x8C508CFF),
    blurRadius: 24,
  );

  /// `glow.bar`: #4078FF at 30%, 24 px blur.
  static const BoxShadow bar = BoxShadow(
    color: Color(0x4D4078FF),
    blurRadius: 24,
  );
}

/// Durations and easing (`motion`).
abstract final class TokenMotion {
  /// Presses and toggles.
  static const Duration fast = Duration(milliseconds: 150);

  /// Cards appearing, sheet changes.
  static const Duration base = Duration(milliseconds: 250);

  /// Screen transitions, chart redraws.
  static const Duration slow = Duration(milliseconds: 400);

  /// Unhurried changes: a goal slipping, a missed day (motion by mood).
  static const Duration soft = Duration(milliseconds: 600);

  /// A chart drawing in, a hero figure counting to its value.
  static const Duration reveal = Duration(milliseconds: 700);

  /// The gap between cards rising in, one after another.
  static const Duration stagger = Duration(milliseconds: 40);

  /// The standard easing curve.
  static const Cubic ease = Cubic(0.2, 0.7, 0.2, 1);

  /// Fast out, long settle: wins, fills and draw-ins. Never overshoots.
  static const Cubic emphasized = Cubic(0.16, 1, 0.3, 1);
}

/// The splash timeline (`splash`, DESIGN.md §5).
abstract final class TokenSplash {
  static const Duration total = Duration(milliseconds: 1400);
  static const Duration bloomStart = Duration(milliseconds: 0);
  static const Duration bloomDuration = Duration(milliseconds: 1400);
  static const Duration ringDrawStart = Duration(milliseconds: 150);
  static const Duration ringDrawDuration = Duration(milliseconds: 1300);
  static const double ringDrawEndFraction = 0.83;
  static const Duration wordmarkRiseStart = Duration(milliseconds: 550);
  static const Duration wordmarkRiseDuration = Duration(milliseconds: 700);
  static const double wordmarkRiseOffsetPx = 10;
  static const Duration sweepStart = Duration(milliseconds: 250);
  static const Duration sweepDuration = Duration(milliseconds: 1500);
  static const double sweepOpacity = 0.12;
}
