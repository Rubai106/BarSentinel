package com.barsentinel.ui.theme

import android.provider.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** True when Android's animator duration scale is turned off. */
val LocalReducedMotion = compositionLocalOf { false }

private val BentoScheme = lightColorScheme(
    primary = BentoTeal,
    onPrimary = Color.White,
    primaryContainer = BentoTealSoft,
    onPrimaryContainer = BentoTealDeep,
    secondary = BentoMustard,
    onSecondary = BentoMustardInk,
    secondaryContainer = BentoMustardSoft,
    onSecondaryContainer = BentoMustardInk,
    tertiary = BentoBrick,
    onTertiary = Color.White,
    tertiaryContainer = BentoBrickSoft,
    onTertiaryContainer = BentoBrick,
    background = BentoBackground,
    onBackground = BentoInk,
    surface = BentoSurface,
    onSurface = BentoInk,
    surfaceVariant = BentoSurfaceMuted,
    onSurfaceVariant = BentoSlate,
    outline = BentoBorder,
    outlineVariant = BentoBorder,
    error = BentoBrick,
    onError = Color.White,
    errorContainer = BentoBrickSoft,
    onErrorContainer = BentoBrick
)

@Composable
fun BarSentinelTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val reducedMotion = remember(context) {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) == 0f
    }
    CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
        MaterialTheme(
            colorScheme = BentoScheme,
            typography = BarSentinelTypography,
            shapes = BarSentinelShapes,
            content = content
        )
    }
}
