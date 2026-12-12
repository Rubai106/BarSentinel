package com.barsentinel.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Direction 46 — Bento.
 *
 * Bold flat colour-block tiles on a cool grey canvas. Deep teal carries
 * the focal tile and active navigation, mustard marks live/accent
 * states, brick and slate support secondary tiles, and saturated red is
 * reserved for SOS alone.
 */
val BentoBackground = Color(0xFFE8EAED)
val BentoSurface = Color(0xFFFFFFFF)
val BentoSurfaceMuted = Color(0xFFF1F5F9)
val BentoInk = Color(0xFF1E293B)
val BentoSlate = Color(0xFF334155)
val BentoMuted = Color(0xFF64748B)
val BentoFaint = Color(0xFF94A3B8)
val BentoBorder = Color(0xFFD7DEE8)

val BentoTeal = Color(0xFF0B5563)
val BentoTealDeep = Color(0xFF083F49)
val BentoTealSoft = Color(0xFFD7EBEE)

val BentoMustard = Color(0xFFE3A008)
val BentoMustardSoft = Color(0xFFF6E3B4)
val BentoMustardInk = Color(0xFF5C4300)

val BentoBrick = Color(0xFFB3402A)
val BentoBrickSoft = Color(0xFFF3D9D2)

val BentoSos = Color(0xFFD7261E)
val BentoSosDeep = Color(0xFFA81510)

/** Text and icons sitting on a coloured tile (teal, slate, brick). */
val BentoOnTile = Color.White
val BentoOnTileMuted = Color.White.copy(alpha = 0.85f)

/** Semantic text and state aliases used across screens. */
val TextPrimary = BentoInk
val TextSecondary = BentoSlate
val TextMuted = BentoMuted
val TextFaint = BentoFaint
val Success = BentoTeal
val Danger = BentoBrick
val DangerText = BentoBrick
val DangerMuted = BentoMuted
val DangerSoft = BentoBrickSoft
val DangerBorder = BentoBrick
val Info = BentoTeal
val AvatarAccent = BentoMustard
