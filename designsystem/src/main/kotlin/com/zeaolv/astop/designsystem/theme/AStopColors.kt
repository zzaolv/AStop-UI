package com.zeaolv.astop.designsystem.theme

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb

/**
 * 颜色令牌：颜色角色 + 语义色。语义色 `success / warning / danger / info / frozen`（冰蓝，专用于冻结状态） 在每套配色里作为文字画在自身 14%
 * 浅底（[SEMANTIC_TINT_ALPHA]）上时，对比度 ≥ 4.5:1。
 */
@Immutable
data class AStopColors(
    val isDark: Boolean,
    val background: Color,
    val onBackground: Color,
    val surface: Color,
    val surfaceContainerLow: Color,
    val surfaceContainer: Color,
    val surfaceContainerHigh: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val outline: Color,
    val outlineVariant: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val onDanger: Color,
    val info: Color,
    val frozen: Color,
    val scrim: Color,
    /** 流光背景光斑 A（强调色，已含峰值不透明度）。 */
    val ambientA: Color,
    /** 流光背景光斑 B（强调色色相 +55°，已含峰值不透明度）。 */
    val ambientB: Color,
    /** 流光背景光斑 C（强调色色相 −50°，已含峰值不透明度）。 */
    val ambientC: Color,
) {
    /** 语义色浅底：[color] 以 [SEMANTIC_TINT_ALPHA] 叠在当前表面上（徽章等）。 */
    fun tintOf(color: Color): Color = color.copy(alpha = SEMANTIC_TINT_ALPHA)

    /** 转成 Material 3 颜色方案，让系统组件（开关、输入框等）与设计令牌一致。 */
    fun toMaterialColorScheme(): ColorScheme {
        val base = if (isDark) darkColorScheme() else lightColorScheme()
        return base.copy(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = primary,
            onSecondary = onPrimary,
            secondaryContainer = primaryContainer,
            onSecondaryContainer = onPrimaryContainer,
            background = background,
            onBackground = onBackground,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceContainerHigh,
            onSurfaceVariant = onSurfaceVariant,
            surfaceContainerLowest = surface,
            surfaceContainerLow = surfaceContainerLow,
            surfaceContainer = surfaceContainer,
            surfaceContainerHigh = surfaceContainerHigh,
            surfaceContainerHighest = surfaceContainerHigh,
            outline = outline,
            outlineVariant = outlineVariant,
            error = danger,
            onError = onDanger,
            scrim = scrim,
        )
    }

    companion object {
        /** 语义色浅底的不透明度。 */
        const val SEMANTIC_TINT_ALPHA = 0.14f
    }
}

/** 预设强调色。`lightPrimary` 与白字、`darkPrimary` 与 [Contrast.bestOnColor] 的文字都满足 AA。 */
@Immutable data class AccentPreset(val id: String, val lightPrimary: Int, val darkPrimary: Int)

/** 预设色板，显示名由 App 资源按 id 提供。 */
object AccentPresets {
    const val DEFAULT_ID = "blue"

    val all: List<AccentPreset> =
        listOf(
            AccentPreset("blue", 0xFF2563D8.toInt(), 0xFF8AB4FF.toInt()),
            AccentPreset("teal", 0xFF00796B.toInt(), 0xFF4DD0C0.toInt()),
            AccentPreset("green", 0xFF2E7D32.toInt(), 0xFF7BD88F.toInt()),
            AccentPreset("orange", 0xFFB45309.toInt(), 0xFFFFB27A.toInt()),
            AccentPreset("pink", 0xFFC2185B.toInt(), 0xFFFF8FB5.toInt()),
            AccentPreset("purple", 0xFF7B3FE4.toInt(), 0xFFC0A0FF.toInt()),
        )

    /** 按 id 查找；未知 id 回退默认预设。 */
    fun find(id: String): AccentPreset = all.firstOrNull { it.id == id } ?: all.first()
}

/** 纯 `Int` 的基础色板，便于不依赖 Compose 的单元测试校验对比度。 */
internal object Palette {
    // 媒体背景的玻璃更通透，次要文字需要更高的对比度。
    fun mediaVariant(dark: Boolean): Int = if (dark) 0xFFD6DBE0.toInt() else 0xFF303337.toInt()

    // 浅色
    const val LIGHT_BACKGROUND = 0xFFF6F7F9.toInt()
    const val LIGHT_SURFACE = 0xFFFFFFFF.toInt()
    const val LIGHT_CONTAINER_LOW = 0xFFF1F3F5.toInt()
    const val LIGHT_CONTAINER = 0xFFEBEEF1.toInt()
    const val LIGHT_CONTAINER_HIGH = 0xFFE4E8EC.toInt()
    const val LIGHT_ON_SURFACE = 0xFF1A1C1E.toInt()
    const val LIGHT_ON_SURFACE_VARIANT = 0xFF4A4F55.toInt()
    const val LIGHT_OUTLINE = 0xFF7A8087.toInt()
    const val LIGHT_OUTLINE_VARIANT = 0xFFCBD0D5.toInt()
    const val LIGHT_SUCCESS = 0xFF176B2C.toInt()
    const val LIGHT_WARNING = 0xFF8A5100.toInt()
    const val LIGHT_DANGER = 0xFFB3261E.toInt()
    const val LIGHT_INFO = 0xFF0B57D0.toInt()
    const val LIGHT_FROZEN = 0xFF0A5F85.toInt()

    // 深色
    const val DARK_BACKGROUND = 0xFF111315.toInt()
    const val DARK_SURFACE = 0xFF181A1D.toInt()
    const val DARK_CONTAINER_LOW = 0xFF1D2023.toInt()
    const val DARK_CONTAINER = 0xFF23262A.toInt()
    const val DARK_CONTAINER_HIGH = 0xFF2B2F33.toInt()
    const val DARK_ON_SURFACE = 0xFFE3E5E8.toInt()
    const val DARK_ON_SURFACE_VARIANT = 0xFFB0B5BB.toInt()
    const val DARK_OUTLINE = 0xFF8A9096.toInt()
    const val DARK_OUTLINE_VARIANT = 0xFF3A3F44.toInt()
    const val DARK_SUCCESS = 0xFF6DD58C.toInt()
    const val DARK_WARNING = 0xFFFFB74D.toInt()
    const val DARK_DANGER = 0xFFFF8A80.toInt()
    const val DARK_INFO = 0xFF8AB4F8.toInt()
    const val DARK_FROZEN = 0xFF7CD0F5.toInt()

    // 纯黑（深色的变体，只替换背景与表面）
    const val BLACK_BACKGROUND = 0xFF000000.toInt()
    const val BLACK_SURFACE = 0xFF0A0A0A.toInt()
    const val BLACK_CONTAINER_LOW = 0xFF0F1011.toInt()
    const val BLACK_CONTAINER = 0xFF151719.toInt()
    const val BLACK_CONTAINER_HIGH = 0xFF1C1E21.toInt()

    // 流光背景光斑：色相偏移（度）与峰值不透明度（浅 / 深）
    const val AMBIENT_B_HUE = 55f
    const val AMBIENT_C_HUE = -50f
    const val AMBIENT_A_ALPHA_LIGHT = 0.26f
    const val AMBIENT_A_ALPHA_DARK = 0.24f
    const val AMBIENT_B_ALPHA_LIGHT = 0.18f
    const val AMBIENT_B_ALPHA_DARK = 0.18f
    const val AMBIENT_C_ALPHA_LIGHT = 0.16f
    const val AMBIENT_C_ALPHA_DARK = 0.16f
}

/** 色相旋转 [degrees] 度（可为负；HSV，保留 alpha、饱和度与明度），纯 `Int` 运算以便 JVM 单元测试。 */
internal fun shiftHueArgb(argb: Int, degrees: Float): Int {
    val r = ((argb shr 16) and 0xFF) / 255f
    val g = ((argb shr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val delta = max - min
    var hue =
        when {
            delta == 0f -> 0f
            max == r -> 60f * (((g - b) / delta) % 6f)
            max == g -> 60f * ((b - r) / delta + 2f)
            else -> 60f * ((r - g) / delta + 4f)
        }
    hue = ((hue + degrees) % 360f + 360f) % 360f
    val saturation = if (max == 0f) 0f else delta / max
    val c = max * saturation
    val x = c * (1f - kotlin.math.abs((hue / 60f) % 2f - 1f))
    val m = max - c
    val (r1, g1, b1) =
        when {
            hue < 60f -> Triple(c, x, 0f)
            hue < 120f -> Triple(x, c, 0f)
            hue < 180f -> Triple(0f, c, x)
            hue < 240f -> Triple(0f, x, c)
            hue < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
    fun ch(v: Float): Int = ((v + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
    return (argb and 0xFF000000.toInt()) or (ch(r1) shl 16) or (ch(g1) shl 8) or ch(b1)
}

internal fun Color.shiftHue(degrees: Float): Color = Color(shiftHueArgb(toArgb(), degrees))

/** 强调色（主色及其上的文字色）。 */
@Immutable internal data class Accent(val primary: Color, val onPrimary: Color)

internal fun presetAccent(id: String, dark: Boolean): Accent {
    val preset = AccentPresets.find(id)
    val primary = if (dark) preset.darkPrimary else preset.lightPrimary
    return Accent(Color(primary), Color(Contrast.bestOnColor(primary)))
}

internal fun customAccent(seed: Int, dark: Boolean): Accent {
    val primary = ColorMath.customAccentPrimary(seed, dark)
    return Accent(Color(primary), Color(Contrast.bestOnColor(primary)))
}

/** 动态强调色（Android 12+，minSdk 31 可直接调用）。 */
internal fun dynamicAccent(context: Context, dark: Boolean): Accent {
    val scheme = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    return Accent(scheme.primary, scheme.onPrimary)
}

/** 组装一套 [AStopColors]，只在外观变化时调用。 */
internal fun buildAStopColors(dark: Boolean, pureBlack: Boolean, accent: Accent): AStopColors {
    val black = dark && pureBlack
    val background: Int
    val surface: Int
    val low: Int
    val container: Int
    val high: Int
    when {
        black -> {
            background = Palette.BLACK_BACKGROUND
            surface = Palette.BLACK_SURFACE
            low = Palette.BLACK_CONTAINER_LOW
            container = Palette.BLACK_CONTAINER
            high = Palette.BLACK_CONTAINER_HIGH
        }
        dark -> {
            background = Palette.DARK_BACKGROUND
            surface = Palette.DARK_SURFACE
            low = Palette.DARK_CONTAINER_LOW
            container = Palette.DARK_CONTAINER
            high = Palette.DARK_CONTAINER_HIGH
        }
        else -> {
            background = Palette.LIGHT_BACKGROUND
            surface = Palette.LIGHT_SURFACE
            low = Palette.LIGHT_CONTAINER_LOW
            container = Palette.LIGHT_CONTAINER
            high = Palette.LIGHT_CONTAINER_HIGH
        }
    }
    val onSurface = if (dark) Palette.DARK_ON_SURFACE else Palette.LIGHT_ON_SURFACE
    val danger = if (dark) Palette.DARK_DANGER else Palette.LIGHT_DANGER
    return AStopColors(
        isDark = dark,
        background = Color(background),
        onBackground = Color(onSurface),
        surface = Color(surface),
        surfaceContainerLow = Color(low),
        surfaceContainer = Color(container),
        surfaceContainerHigh = Color(high),
        onSurface = Color(onSurface),
        onSurfaceVariant =
            Color(if (dark) Palette.DARK_ON_SURFACE_VARIANT else Palette.LIGHT_ON_SURFACE_VARIANT),
        outline = Color(if (dark) Palette.DARK_OUTLINE else Palette.LIGHT_OUTLINE),
        outlineVariant =
            Color(if (dark) Palette.DARK_OUTLINE_VARIANT else Palette.LIGHT_OUTLINE_VARIANT),
        primary = accent.primary,
        onPrimary = accent.onPrimary,
        primaryContainer = lerp(Color(surface), accent.primary, if (dark) 0.28f else 0.16f),
        onPrimaryContainer = Color(onSurface),
        success = Color(if (dark) Palette.DARK_SUCCESS else Palette.LIGHT_SUCCESS),
        warning = Color(if (dark) Palette.DARK_WARNING else Palette.LIGHT_WARNING),
        danger = Color(danger),
        onDanger = Color(Contrast.bestOnColor(danger)),
        info = Color(if (dark) Palette.DARK_INFO else Palette.LIGHT_INFO),
        frozen = Color(if (dark) Palette.DARK_FROZEN else Palette.LIGHT_FROZEN),
        scrim = Color(0xFF000000),
        ambientA =
            accent.primary.copy(
                alpha = if (dark) Palette.AMBIENT_A_ALPHA_DARK else Palette.AMBIENT_A_ALPHA_LIGHT
            ),
        ambientB =
            accent.primary
                .shiftHue(Palette.AMBIENT_B_HUE)
                .copy(
                    alpha =
                        if (dark) Palette.AMBIENT_B_ALPHA_DARK else Palette.AMBIENT_B_ALPHA_LIGHT
                ),
        ambientC =
            accent.primary
                .shiftHue(Palette.AMBIENT_C_HUE)
                .copy(
                    alpha =
                        if (dark) Palette.AMBIENT_C_ALPHA_DARK else Palette.AMBIENT_C_ALPHA_LIGHT
                ),
    )
}

/** 设置页彩色图标底块的颜色（上面放白色图标）。 */
object TileColors {
    val Blue = Color(0xFF2F7BF6)
    val Indigo = Color(0xFF5856D6)
    val Purple = Color(0xFF9B51E0)
    val Pink = Color(0xFFE8457A)
    val Red = Color(0xFFE5484D)
    val Orange = Color(0xFFF2994A)
    val Yellow = Color(0xFFE0A800)
    val Green = Color(0xFF30A46C)
    val Teal = Color(0xFF12A594)
    val Sky = Color(0xFF0EA5E9)
    val Gray = Color(0xFF8A8F98)
}
