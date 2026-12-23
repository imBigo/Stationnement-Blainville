package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.domain.AppThemeMode
import com.example.domain.ParkingStatus

private val LightColors = lightColorScheme(
    primary = IceBluePrimaryLight,
    onPrimary = LightSurface,
    primaryContainer = IceBlueContainerLight,
    onPrimaryContainer = WinterNavy,
    secondary = ColorTokens.SecondaryLight,
    onSecondary = LightSurface,
    secondaryContainer = LightSurfaceVariant,
    onSecondaryContainer = LightOnSurface,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = ColorTokens.LightContainerLow,
    surfaceContainer = LightSurface,
    surfaceContainerHigh = LightSurfaceVariant,
    outline = LightOutline,
    outlineVariant = ColorTokens.LightOutlineVariant,
    error = ProhibitedLight.accent,
    errorContainer = ProhibitedLight.container,
    onErrorContainer = ProhibitedLight.onContainer,
)

private val OledDarkColors = darkColorScheme(
    primary = IceBluePrimaryDark,
    onPrimary = WinterNavy,
    primaryContainer = IceBlueContainerDark,
    onPrimaryContainer = DarkOnSurface,
    secondary = ColorTokens.SecondaryDark,
    onSecondary = OledBlack,
    secondaryContainer = OledSurfaceVariant,
    onSecondaryContainer = DarkOnSurface,
    background = OledBlack,
    onBackground = DarkOnSurface,
    surface = OledBlack,
    onSurface = DarkOnSurface,
    surfaceVariant = OledSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = OledBlack,
    surfaceContainerLow = OledSurface,
    surfaceContainer = OledSurfaceContainer,
    surfaceContainerHigh = OledSurfaceVariant,
    outline = DarkOutline,
    outlineVariant = ColorTokens.DarkOutlineVariant,
    error = ProhibitedDark.accent,
    errorContainer = ProhibitedDark.container,
    onErrorContainer = ProhibitedDark.onContainer,
)

private object ColorTokens {
    val SecondaryLight = androidx.compose.ui.graphics.Color(0xFF335577)
    val SecondaryDark = androidx.compose.ui.graphics.Color(0xFF9AC0E6)
    val LightContainerLow = androidx.compose.ui.graphics.Color(0xFFFBFCFE)
    val LightOutlineVariant = androidx.compose.ui.graphics.Color(0xFFE2E8F0)
    val DarkOutlineVariant = androidx.compose.ui.graphics.Color(0xFF222A38)
}

val LocalIsDarkTheme = staticCompositionLocalOf { false }

fun statusPaletteFor(status: ParkingStatus, isDark: Boolean): StatusPalette = when (status) {
    ParkingStatus.AUTHORIZED_EVEN,
    ParkingStatus.AUTHORIZED_ODD,
    -> if (isDark) AuthorizedDark else AuthorizedLight

    ParkingStatus.PARTIALLY_AUTHORIZED_EVEN,
    ParkingStatus.PARTIALLY_AUTHORIZED_ODD,
    -> if (isDark) PartialDark else PartialLight

    ParkingStatus.PROHIBITED -> if (isDark) ProhibitedDark else ProhibitedLight

    ParkingStatus.PENDING_PUBLICATION -> if (isDark) PendingDark else PendingLight

    ParkingStatus.OFF_SEASON -> if (isDark) OffSeasonDark else OffSeasonLight

    ParkingStatus.UNAVAILABLE -> if (isDark) UnavailableDark else UnavailableLight
}

fun historyHeatmapPaletteFor(isDark: Boolean): HistoryHeatmapPalette =
    if (isDark) HistoryHeatmapDark else HistoryHeatmapLight

@Composable
fun StationnementBlainvilleTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val isDark = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }

    val colorScheme = if (isDark) OledDarkColors else LightColors

    CompositionLocalProvider(LocalIsDarkTheme provides isDark) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            content = content,
        )
    }
}
