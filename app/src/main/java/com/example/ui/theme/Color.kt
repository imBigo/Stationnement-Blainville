package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Brand & Neutral Palette (Nordic Winter / Google Pixel Inspired)
val WinterNavy = Color(0xFF0F2942)
val IceBluePrimaryLight = Color(0xFF175CD3)
val IceBluePrimaryDark = Color(0xFF8AB4F8)
val IceBlueContainerLight = Color(0xFFDCEBFF)
val IceBlueContainerDark = Color(0xFF122C4F)

val LightBackground = Color(0xFFF5F7FB)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFE7EDF6)
val LightOnSurface = Color(0xFF101828)
val LightOnSurfaceVariant = Color(0xFF475467)
val LightOutline = Color(0xFFD0D9E6)

// OLED-friendly True Black & Elevated Charcoal Surfaces
val OledBlack = Color(0xFF000000)
val OledSurface = Color(0xFF0B0E14)
val OledSurfaceContainer = Color(0xFF131822)
val OledSurfaceVariant = Color(0xFF1D2432)
val DarkOnSurface = Color(0xFFF2F5FA)
val DarkOnSurfaceVariant = Color(0xFFA6B2C5)
val DarkOutline = Color(0xFF2D3748)

// Semantic Status Palettes (High Contrast Light & Dark)
data class StatusPalette(
    val container: Color,
    val onContainer: Color,
    val accent: Color,
    val badgeContainer: Color,
    val onBadge: Color,
    val border: Color,
)

// Green — Authorized
val AuthorizedLight = StatusPalette(
    container = Color(0xFFE6F6EC),
    onContainer = Color(0xFF073B21),
    accent = Color(0xFF137333),
    badgeContainer = Color(0xFF137333),
    onBadge = Color(0xFFFFFFFF),
    border = Color(0xFFA8DFBE),
)
val AuthorizedDark = StatusPalette(
    container = Color(0xFF0B2918),
    onContainer = Color(0xFFD7F7E3),
    accent = Color(0xFF6DD58C),
    badgeContainer = Color(0xFF196B37),
    onBadge = Color(0xFFE8FCEF),
    border = Color(0xFF1E5C34),
)

// Amber — Partially Authorized
val PartialLight = StatusPalette(
    container = Color(0xFFFFF4DC),
    onContainer = Color(0xFF472B00),
    accent = Color(0xFFB45309),
    badgeContainer = Color(0xFFB45309),
    onBadge = Color(0xFFFFFFFF),
    border = Color(0xFFF5D08A),
)
val PartialDark = StatusPalette(
    container = Color(0xFF2E1E05),
    onContainer = Color(0xFFFFEBC2),
    accent = Color(0xFFFBBF24),
    badgeContainer = Color(0xFF8C4A08),
    onBadge = Color(0xFFFFF7E6),
    border = Color(0xFF6B430C),
)

// Red — Prohibited
val ProhibitedLight = StatusPalette(
    container = Color(0xFFFDECEC),
    onContainer = Color(0xFF5A0B0B),
    accent = Color(0xFFC5221F),
    badgeContainer = Color(0xFFC5221F),
    onBadge = Color(0xFFFFFFFF),
    border = Color(0xFFF6B8B8),
)
val ProhibitedDark = StatusPalette(
    container = Color(0xFF310D0D),
    onContainer = Color(0xFFFFDADA),
    accent = Color(0xFFF28B82),
    badgeContainer = Color(0xFF9E1C1A),
    onBadge = Color(0xFFFFECEC),
    border = Color(0xFF6E2221),
)

// Blue — Pending Publication
val PendingLight = StatusPalette(
    container = Color(0xFFE6F0FF),
    onContainer = Color(0xFF0B2B5C),
    accent = Color(0xFF1A56DB),
    badgeContainer = Color(0xFF1A56DB),
    onBadge = Color(0xFFFFFFFF),
    border = Color(0xFFB3D0FA),
)
val PendingDark = StatusPalette(
    container = Color(0xFF0D1F3C),
    onContainer = Color(0xFFD6E6FF),
    accent = Color(0xFF7FB3FF),
    badgeContainer = Color(0xFF1B4585),
    onBadge = Color(0xFFEAF3FF),
    border = Color(0xFF24487D),
)

// Neutral Gray — Unavailable
val UnavailableLight = StatusPalette(
    container = Color(0xFFECEFF3),
    onContainer = Color(0xFF222934),
    accent = Color(0xFF526071),
    badgeContainer = Color(0xFF526071),
    onBadge = Color(0xFFFFFFFF),
    border = Color(0xFFCBD4DF),
)
val UnavailableDark = StatusPalette(
    container = Color(0xFF1A1E26),
    onContainer = Color(0xFFE2E7F0),
    accent = Color(0xFF9AA5B4),
    badgeContainer = Color(0xFF394250),
    onBadge = Color(0xFFF2F5FA),
    border = Color(0xFF323A47),
)

// Cool Slate — Off Season
val OffSeasonLight = StatusPalette(
    container = Color(0xFFE9F1F6),
    onContainer = Color(0xFF142F43),
    accent = Color(0xFF2F5E7E),
    badgeContainer = Color(0xFF2F5E7E),
    onBadge = Color(0xFFFFFFFF),
    border = Color(0xFFBFD4E3),
)
val OffSeasonDark = StatusPalette(
    container = Color(0xFF101C26),
    onContainer = Color(0xFFD9E9F4),
    accent = Color(0xFF81B3D4),
    badgeContainer = Color(0xFF214259),
    onBadge = Color(0xFFEBF5FC),
    border = Color(0xFF244054),
)

// History Heatmap & Status-Tinted List Row Palettes
data class HistoryHeatmapPalette(
    val authorizedBg: Color,
    val authorizedText: Color,
    val authorizedIndicator: Color,
    val prohibitedBg: Color,
    val prohibitedText: Color,
    val prohibitedIcon: Color,
    val partialBg: Color,
    val partialText: Color,
    val partialIcon: Color,
    val listProhibitedBg: Color,
    val listPartialBg: Color,
)

val HistoryHeatmapLight = HistoryHeatmapPalette(
    authorizedBg = Color(0xFFEEF7F1),
    authorizedText = Color(0xFF124124),
    authorizedIndicator = Color(0xFF1E8742),
    prohibitedBg = Color(0xFFFAD4D4),
    prohibitedText = Color(0xFF8C0F0F),
    prohibitedIcon = Color(0xFFC5221F),
    partialBg = Color(0xFFFFE6B3),
    partialText = Color(0xFF6B3300),
    partialIcon = Color(0xFFB45309),
    listProhibitedBg = Color(0xFFFDE7E7),
    listPartialBg = Color(0xFFFFF2D6),
)

val HistoryHeatmapDark = HistoryHeatmapPalette(
    authorizedBg = Color(0xFF0A2115),
    authorizedText = Color(0xFFD9EDE0),
    authorizedIndicator = Color(0xFF56C277),
    prohibitedBg = Color(0xFF5E1417),
    prohibitedText = Color(0xFFFFB8B3),
    prohibitedIcon = Color(0xFFFF867E),
    partialBg = Color(0xFF4A3107),
    partialText = Color(0xFFFFDF8A),
    partialIcon = Color(0xFFFBBF24),
    listProhibitedBg = Color(0xFF3A0F12),
    listPartialBg = Color(0xFF332206),
)
