import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

import 'tokens.g.dart';

/// The Midnight Glass theme (DESIGN.md), built from the generated design tokens.
///
/// Material widgets pick their colours and text from here. The app's own
/// components (in `lib/ui/`) use the tokens directly.
abstract final class AppTheme {
  /// Dark is the primary theme (SPEC §7.1). There is no light theme yet.
  static ThemeData dark() {
    const colorScheme = ColorScheme.dark(
      primary: TokenColors.accentBlue,
      onPrimary: TokenColors.textPrimary,
      secondary: TokenColors.accentLight,
      onSecondary: TokenColors.textOnGradient,
      surface: TokenColors.bgBase,
      onSurface: TokenColors.textPrimary,
      onSurfaceVariant: TokenColors.textMuted,
      surfaceContainerHighest: TokenColors.bgGlow,
      outline: TokenColors.borderGlass,
      outlineVariant: TokenColors.borderGlass,
      error: TokenColors.statusError,
      onError: TokenColors.textOnGradient,
    );

    final textTheme =
        const TextTheme(
          displayLarge: TokenText.displayXL,
          displayMedium: TokenText.displayL,
          displaySmall: TokenText.displayM,
          headlineLarge: TokenText.displayXL,
          headlineMedium: TokenText.displayL,
          headlineSmall: TokenText.displayM,
          titleLarge: TokenText.title,
          titleMedium: TokenText.title,
          titleSmall: TokenText.bodyS,
          bodyLarge: TokenText.body,
          bodyMedium: TokenText.bodyS,
          bodySmall: TokenText.caption,
          labelLarge: TokenText.bodyS,
          labelMedium: TokenText.label,
          labelSmall: TokenText.caption,
        ).apply(
          bodyColor: TokenColors.textPrimary,
          displayColor: TokenColors.textPrimary,
        );

    return ThemeData(
      brightness: Brightness.dark,
      colorScheme: colorScheme,
      fontFamily: TokenFonts.body,
      textTheme: textTheme,
      scaffoldBackgroundColor: TokenColors.bgBase,
      iconTheme: const IconThemeData(color: TokenColors.textPrimary, size: 24),
      appBarTheme: AppBarTheme(
        backgroundColor: Colors.transparent,
        foregroundColor: TokenColors.textPrimary,
        elevation: 0,
        scrolledUnderElevation: 0,
        centerTitle: false,
        titleTextStyle: textTheme.titleLarge,
        systemOverlayStyle: SystemUiOverlayStyle.light,
      ),
      dividerTheme: const DividerThemeData(
        color: TokenColors.borderGlass,
        thickness: TokenColors.borderGlassWidth,
      ),
      // Depth comes from glass and glow, not shadows (DESIGN.md §3).
      shadowColor: Colors.transparent,
      splashFactory: InkRipple.splashFactory,
    );
  }
}
