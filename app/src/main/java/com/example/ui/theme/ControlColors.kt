package com.example.ui.theme

import androidx.compose.material3.SwitchColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Use opaque neutrals so the thumb stays distinct on both black and elevated surfaces.
@Composable
internal fun SwitchColors.withDarkContrast(): SwitchColors {
    if (!LocalIsDarkTheme.current) return this
    return copy(
        uncheckedThumbColor = Color(0xFFD2DCEC),
        uncheckedTrackColor = Color(0xFF253041),
        uncheckedBorderColor = Color(0xFF728197),
        // A dependent switch may remain checked while its parent is off.
        disabledCheckedThumbColor = DarkOnSurfaceVariant,
        disabledCheckedTrackColor = Color(0xFF354051),
        disabledCheckedBorderColor = Color(0xFF586981),
        disabledUncheckedThumbColor = Color(0xFF96A5B9),
        disabledUncheckedTrackColor = OledSurfaceVariant,
        disabledUncheckedBorderColor = Color(0xFF586981),
    )
}
