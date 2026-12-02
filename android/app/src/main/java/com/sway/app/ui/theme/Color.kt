package com.sway.app.ui.theme

import androidx.compose.ui.graphics.Color

// Legacy static palette constants retained for unreferenced legacy sheet files
val BackgroundDark = Color(0xFF000000)
val SurfaceDark = Color(0xFF0A0A0A)
val SurfaceCard = Color(0xFF141414)
val SurfaceCardBorder = Color(0xFF262626)
val SurfaceElevated = Color(0xFF1C1C1E)

val AccentWhite = Color(0xFFFFFFFF)
val AccentOffWhite = Color(0xFFF4F4F5)
val AccentZinc = Color(0xFFA1A1AA)
val AccentGlow = Color(0x26FFFFFF)

val AccentIndigo = Color(0xFFFFFFFF)
val AccentIndigoBright = Color(0xFFFFFFFF)
val AccentIndigoGlow = Color(0x24FFFFFF)

val AccentEmerald = Color(0xFFFFFFFF)
val AccentRose = Color(0xFFE4E4E7)
val AccentAmber = Color(0xFFD4D4D8)

val TextPrimary = Color(0xFFFFFFFF)
val TextSecondary = Color(0xFFA1A1AA)
val TextMuted = Color(0xFF71717A)

val TrackpadBorder = Color(0xFF262626)
val TrackpadActiveBorder = Color(0xFFFFFFFF)
val TrackpadFill = Color(0xFF050505)
val KeyModifierActive = Color(0xFFFFFFFF)
val KeyModifierInactive = Color(0xFF161616)

data class SwayColors(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val card: Color,
    val cardBorder: Color,
    val elevated: Color,
    val primary: Color,
    val onPrimary: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val trackpadFill: Color,
    val trackpadBorder: Color,
    val keyInactive: Color,
    val keyActive: Color,
    val tintBlue: Color,
    val tintBlueIcon: Color,
    val tintMint: Color,
    val tintMintIcon: Color,
    val tintPurple: Color,
    val tintPurpleIcon: Color,
    val tintAmber: Color,
    val tintAmberIcon: Color,
    val tintRose: Color,
    val tintRoseIcon: Color,
    val dangerBg: Color,
    val dangerBorder: Color,
    val dangerText: Color
)

val DarkSwayColors = SwayColors(
    isDark = true,
    background = Color(0xFF000000),
    surface = Color(0xFF0D0E11),
    surfaceVariant = Color(0xFF16181D),
    card = Color(0xFF14161B),
    cardBorder = Color(0xFF262A33),
    elevated = Color(0xFF1E2028),
    primary = Color(0xFFFFFFFF),
    onPrimary = Color(0xFF0B0C0F),
    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFFA1A1AA),
    textMuted = Color(0xFF71717A),
    trackpadFill = Color(0xFF0B0C10),
    trackpadBorder = Color(0xFF262A33),
    keyInactive = Color(0xFF1A1C22),
    keyActive = Color(0xFFFFFFFF),
    tintBlue = Color(0xFF1A2538),
    tintBlueIcon = Color(0xFF6EA8FE),
    tintMint = Color(0xFF162C22),
    tintMintIcon = Color(0xFF4ADE80),
    tintPurple = Color(0xFF251D38),
    tintPurpleIcon = Color(0xFFC084FC),
    tintAmber = Color(0xFF332615),
    tintAmberIcon = Color(0xFFFBBF24),
    tintRose = Color(0xFF331B20),
    tintRoseIcon = Color(0xFFFB7185),
    dangerBg = Color(0xFF1E1214),
    dangerBorder = Color(0xFF4F2429),
    dangerText = Color(0xFFFF7B72)
)

val LightSwayColors = SwayColors(
    isDark = false,
    background = Color(0xFFF5F6FA),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFECEEF4),
    card = Color(0xFFFFFFFF),
    cardBorder = Color(0xFFE3E6EE),
    elevated = Color(0xFFF0F2F7),
    primary = Color(0xFF14161A),
    onPrimary = Color(0xFFFFFFFF),
    textPrimary = Color(0xFF14161A),
    textSecondary = Color(0xFF525866),
    textMuted = Color(0xFF8A919E),
    trackpadFill = Color(0xFFECEFF6),
    trackpadBorder = Color(0xFFD9DFEB),
    keyInactive = Color(0xFFFFFFFF),
    keyActive = Color(0xFF14161A),
    tintBlue = Color(0xFFE6F0FF),
    tintBlueIcon = Color(0xFF2563EB),
    tintMint = Color(0xFFE3F7EC),
    tintMintIcon = Color(0xFF059669),
    tintPurple = Color(0xFFF1E9FE),
    tintPurpleIcon = Color(0xFF7C3AED),
    tintAmber = Color(0xFFFFF4DC),
    tintAmberIcon = Color(0xFFD97706),
    tintRose = Color(0xFFFFEAEA),
    tintRoseIcon = Color(0xFFE11D48),
    dangerBg = Color(0xFFFFF0F0),
    dangerBorder = Color(0xFFFECACA),
    dangerText = Color(0xFFDC2626)
)
