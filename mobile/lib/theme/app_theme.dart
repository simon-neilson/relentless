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
      inputDecorationTheme: InputDecorationTheme(
        filled: true,
        fillColor: TokenColors.surfacePill,
        contentPadding: const EdgeInsets.symmetric(
          horizontal: TokenSpace.s16,
          vertical: TokenSpace.s16,
        ),
        labelStyle: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
        floatingLabelStyle: TokenText.bodyS.copyWith(
          color: TokenColors.accentLight,
        ),
        hintStyle: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
        helperStyle: TokenText.caption.copyWith(color: TokenColors.textMuted),
        errorStyle: TokenText.caption.copyWith(color: TokenColors.statusError),
        border: _inputBorder(TokenColors.borderGlass),
        enabledBorder: _inputBorder(TokenColors.borderGlass),
        focusedBorder: _inputBorder(TokenColors.accentLight),
        errorBorder: _inputBorder(TokenColors.statusError),
        focusedErrorBorder: _inputBorder(TokenColors.statusError),
      ),
      textSelectionTheme: const TextSelectionThemeData(
        cursorColor: TokenColors.accentLight,
        selectionColor: TokenColors.userBubbleFill,
        selectionHandleColor: TokenColors.accentLight,
      ),
      textButtonTheme: TextButtonThemeData(
        style: TextButton.styleFrom(
          foregroundColor: TokenColors.accentLight,
          textStyle: TokenText.bodyS.copyWith(fontWeight: FontWeight.w600),
          minimumSize: const Size.square(TokenLayout.minTouchTarget),
        ),
      ),
      checkboxTheme: CheckboxThemeData(
        fillColor: WidgetStateProperty.resolveWith(
          (states) => states.contains(WidgetState.selected)
              ? TokenColors.accentBlue
              : Colors.transparent,
        ),
        checkColor: const WidgetStatePropertyAll(TokenColors.textPrimary),
        side: const BorderSide(color: TokenColors.textMuted, width: 1.5),
      ),
      switchTheme: SwitchThemeData(
        thumbColor: WidgetStateProperty.resolveWith(
          (states) => states.contains(WidgetState.selected)
              ? TokenColors.textPrimary
              : TokenColors.textMuted,
        ),
        trackColor: WidgetStateProperty.resolveWith(
          (states) => states.contains(WidgetState.selected)
              ? TokenColors.accentBlue
              : TokenColors.surfaceTrack,
        ),
        trackOutlineColor: const WidgetStatePropertyAll(
          TokenColors.borderGlass,
        ),
      ),
      listTileTheme: ListTileThemeData(
        iconColor: TokenColors.textMuted,
        titleTextStyle: TokenText.title.copyWith(
          color: TokenColors.textPrimary,
        ),
        subtitleTextStyle: TokenText.bodyS.copyWith(
          color: TokenColors.textMuted,
        ),
      ),
      snackBarTheme: SnackBarThemeData(
        backgroundColor: TokenColors.bgGlow,
        contentTextStyle: TokenText.bodyS.copyWith(
          color: TokenColors.textPrimary,
        ),
        behavior: SnackBarBehavior.floating,
      ),
      bottomSheetTheme: const BottomSheetThemeData(
        backgroundColor: TokenColors.bgBase,
        showDragHandle: true,
      ),
      // Depth comes from glass and glow, not shadows (DESIGN.md §3).
      shadowColor: Colors.transparent,
      splashFactory: InkRipple.splashFactory,
    );
  }

  static OutlineInputBorder _inputBorder(Color colour) => OutlineInputBorder(
    borderRadius: const BorderRadius.all(Radius.circular(TokenRadius.tile)),
    borderSide: BorderSide(color: colour, width: TokenColors.borderGlassWidth),
  );
}
