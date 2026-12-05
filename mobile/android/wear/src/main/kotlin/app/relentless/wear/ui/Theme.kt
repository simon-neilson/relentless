package app.relentless.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.colorResource
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import app.relentless.wear.R

/**
 * Midnight Glass on the watch: the colours from docs/design/tokens.json, which
 * tool/generate_design_tokens.dart writes to res/values/tokens_colors.xml for the phone and the
 * watch alike. A target is in the target colour, as on the phone (FR-TRN-09).
 */
@Composable
fun RelentlessTheme(content: @Composable () -> Unit) {
    val text = colorResource(R.color.text_primary)
    val muted = colorResource(R.color.text_muted)
    val colors = ColorScheme(
        primary = colorResource(R.color.accent_light),
        onPrimary = colorResource(R.color.text_on_gradient),
        primaryContainer = colorResource(R.color.accent_blue),
        onPrimaryContainer = text,
        tertiary = colorResource(R.color.text_target),
        background = colorResource(R.color.bg_deep),
        onBackground = text,
        surfaceContainerLow = colorResource(R.color.bg_base),
        surfaceContainer = colorResource(R.color.bg_glow),
        surfaceContainerHigh = colorResource(R.color.bg_glow),
        onSurface = text,
        onSurfaceVariant = muted,
        outline = colorResource(R.color.border_glass),
        error = colorResource(R.color.status_error),
    )
    MaterialTheme(colorScheme = colors, content = content)
}
