package com.zeaolv.astop.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

val LocalAStopColors =
    staticCompositionLocalOf<AStopColors> {
        buildAStopColors(dark = false, pureBlack = false, accent = presetAccent("blue", false))
    }

val LocalAStopTypography = staticCompositionLocalOf { AStopTypography() }

val LocalMaterials = staticCompositionLocalOf { Materials.forTheme(dark = false) }

val LocalMotion = staticCompositionLocalOf { Motion() }

/** 当前卡片风格。 */
val LocalCardStyle = staticCompositionLocalOf { CardStyle.LiquidGlass }

/** Material 卡片风格的表面不透明度（0.1..1，默认 1）。 */
val LocalCardOpacity = staticCompositionLocalOf { 1f }

/** 当前外观设置。 */
val LocalAppearance = staticCompositionLocalOf { Appearance() }

/** 令牌访问入口：`AStopTheme.colors`、`AStopTheme.typography` 等。 */
object AStopTheme {
    val colors: AStopColors
        @Composable @ReadOnlyComposable get() = LocalAStopColors.current

    val typography: AStopTypography
        @Composable @ReadOnlyComposable get() = LocalAStopTypography.current

    val materials: Materials
        @Composable @ReadOnlyComposable get() = LocalMaterials.current

    val motion: Motion
        @Composable @ReadOnlyComposable get() = LocalMotion.current

    val cardStyle: CardStyle
        @Composable @ReadOnlyComposable get() = LocalCardStyle.current

    val cardOpacity: Float
        @Composable @ReadOnlyComposable get() = LocalCardOpacity.current

    val appearance: Appearance
        @Composable @ReadOnlyComposable get() = LocalAppearance.current
}

/**
 * AStop 主题，同时提供 Material 3 主题使系统组件与令牌一致。颜色方案与材质参数用 `remember` 缓存， 只随 [appearance]
 * 的主题模式、纯黑、强调色变化重算，不在每次重组时重算。页面背景取样层由 `AStopPage` 提供。
 */
@Composable
fun AStopTheme(appearance: Appearance = Appearance(), content: @Composable () -> Unit) {
    val dark =
        when (appearance.themeMode) {
            ThemeMode.System -> isSystemInDarkTheme()
            ThemeMode.Light -> false
            ThemeMode.Dark -> true
        }
    val context = LocalContext.current
    val media =
        appearance.background is BackgroundType.Image ||
            appearance.background is BackgroundType.Video
    val colors =
        remember(dark, appearance.pureBlack, appearance.accent, context, media) {
            val accent =
                when (val source = appearance.accent) {
                    AccentSource.Dynamic -> dynamicAccent(context, dark)
                    is AccentSource.Preset -> presetAccent(source.id, dark)
                    is AccentSource.Custom -> customAccent(source.argb, dark)
                }
            val palette = buildAStopColors(dark, appearance.pureBlack, accent)
            if (media) palette.copy(onSurfaceVariant = Color(Palette.mediaVariant(dark)))
            else palette
        }
    val materials =
        remember(dark, appearance.liquidStrength) {
            Materials.forTheme(dark, appearance.liquidStrength)
        }
    val typography = remember { AStopTypography() }
    val durationScale by rememberAnimatorDurationScale()
    val motion = remember(durationScale) { Motion(durationScale) }
    val colorScheme = remember(colors) { colors.toMaterialColorScheme() }
    val materialTypography = remember(typography) { typography.toMaterialTypography() }

    CompositionLocalProvider(
        LocalAStopColors provides colors,
        LocalAStopTypography provides typography,
        LocalMaterials provides materials,
        LocalMotion provides motion,
        LocalCardStyle provides appearance.cardStyle,
        LocalCardOpacity provides
            appearance.cardOpacity.coerceIn(
                AppearanceLimits.CARD_OPACITY_MIN,
                AppearanceLimits.CARD_OPACITY_MAX,
            ),
        LocalAppearance provides appearance,
        LocalContentColor provides colors.onSurface,
    ) {
        MaterialTheme(colorScheme = colorScheme, typography = materialTypography, content = content)
    }
}
