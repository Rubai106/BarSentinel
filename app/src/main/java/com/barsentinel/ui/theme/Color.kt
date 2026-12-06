package com.barsentinel.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Design tokens from the approved Home mockup (19 Nov 2026): Material 3
 * Expressive base, deep-navy data screens (Tide Guide / Moonlitt), glass
 * cards, warm gold accent (spec §11 palette: deep navy + warm gold,
 * no decorative gradients on surfaces — the only gradient is the gold
 * button fill and the shield artwork itself).
 *
 * Glass (Dec 2026, from the approved frosted-glass mockup): the surface
 * is ~13% white so the navy behind shows through, the border is bright
 * enough to read, and every card carries a [GlassHighlight] line along
 * its top inside edge — the light edge that makes the frost read as
 * glass instead of a flat dark card.
 */
val Navy900 = Color(0xFF081120)
val Navy800 = Color(0xFF0A1628)
val Navy700 = Color(0xFF0C1B33)
val Navy600 = Color(0xFF142036)
val Navy500 = Color(0xFF1E2E4A)

val Gold = Color(0xFFE8B95A)
val GoldDeep = Color(0xFFD9A441)
val GoldDarkText = Color(0xFF1A1206)

val TextPrimary = Color(0xFFF2F5FA)
val TextSecondary = Color(0xFFC6D0E0)
val TextMuted = Color(0xFF9AA8C0)
val TextFaint = Color(0xFF66788F)

val Success = Color(0xFF3ECF8E)
val Danger = Color(0xFFE5484D)
val DangerText = Color(0xFFFF8589)
val DangerMuted = Color(0xFFC98A8D)
val InfoBlue = Color(0xFF5B8DEF)
val AvatarViolet = Color(0xFF8B5CF6)

val GlassSurface = Color(0x21FFFFFF)
val GlassSurfaceStrong = Color(0xE0142036)
val GlassBorder = Color(0x47FFFFFF)
/** Bright top edge on a glass card: the light line that makes the frost read as glass. */
val GlassHighlight = Color(0x59FFFFFF)
val GoldGlass = Color(0x24E8B95A)
val GoldBorder = Color(0x59E8B95A)
val DangerGlass = Color(0x1FE5484D)
val DangerBorder = Color(0xA6E5484D)
