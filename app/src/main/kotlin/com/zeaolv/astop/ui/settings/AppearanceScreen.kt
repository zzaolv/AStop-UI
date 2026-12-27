package com.zeaolv.astop.ui.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppLanguage
import com.zeaolv.astop.designsystem.components.AStopDialog
import com.zeaolv.astop.designsystem.components.IconTile
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.components.SectionHeader
import com.zeaolv.astop.designsystem.components.SegmentedControl
import com.zeaolv.astop.designsystem.components.SelectionItem
import com.zeaolv.astop.designsystem.components.SwitchRow
import com.zeaolv.astop.designsystem.components.TextButton
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.AccentPresets
import com.zeaolv.astop.designsystem.theme.AccentSource
import com.zeaolv.astop.designsystem.theme.AppearanceLimits
import com.zeaolv.astop.designsystem.theme.BackgroundType
import com.zeaolv.astop.designsystem.theme.CardStyle
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.designsystem.theme.StatusTextStyle
import com.zeaolv.astop.designsystem.theme.ThemeMode
import com.zeaolv.astop.designsystem.theme.TileColors
import com.zeaolv.astop.ui.common.BodyText
import com.zeaolv.astop.ui.common.CardBody
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.SliderRow
import kotlin.math.roundToInt

@StringRes
private fun accentNameRes(id: String): Int =
    when (id) {
        "blue" -> R.string.accent_blue
        "teal" -> R.string.accent_teal
        "green" -> R.string.accent_green
        "orange" -> R.string.accent_orange
        "pink" -> R.string.accent_pink
        else -> R.string.accent_purple
    }

/**
 * 常规与语言、外观与个性化；语言逻辑见 [LanguageViewModel]，外观项见 [AppearanceViewModel]（液态强度仅液态玻璃风格显示，卡片不透明度仅 Material
 * 风格显示）。
 *
 * @param onRecreate 语言切换后需重建 Activity（Android 12）时调用。
 */
@Composable
fun AppearanceScreen(
    vm: AppearanceViewModel,
    languageVm: LanguageViewModel,
    onBack: () -> Unit,
    onRecreate: () -> Unit,
) {
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val language by languageVm.current.collectAsStateWithLifecycle()
    val a = prefs.appearance
    val context = LocalContext.current
    val dark = AStopTheme.colors.isDark
    var languageOpen by remember { mutableStateOf(false) }
    var colorPickerOpen by remember { mutableStateOf(false) }
    val currentPrimary = AStopTheme.colors.primary.toArgb()

    // 壁纸 / 视频选择：保留持久读权限，重启后仍可读
    val persist: (android.net.Uri?, (String) -> Unit) -> Unit = { uri, apply ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            apply(uri.toString())
        }
    }
    val pickImage =
        rememberLauncherForActivityResult(PickVisualMedia()) {
            persist(it, vm::setBackgroundImage)
        }
    val pickVideo =
        rememberLauncherForActivityResult(PickVisualMedia()) {
            persist(it, vm::setBackgroundVideo)
        }

    val chooseImage = { pickImage.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
    val chooseVideo = { pickVideo.launch(PickVisualMediaRequest(PickVisualMedia.VideoOnly)) }

    PageScaffold(stringResource(R.string.settings_other_configs), onBack = onBack) { padding ->
        PageList(padding) {
            item(key = "general", contentType = "card") {
                GroupCard(title = stringResource(R.string.settings_group_general)) {
                    ListRow(
                        stringResource(R.string.settings_language_title),
                        subtitle = languageName(language),
                        leadingIcon = AStopIcons.language.outline,
                        iconTint = TileColors.Indigo,
                        showChevron = true,
                        onClick = { languageOpen = true },
                    )
                }
            }
            item(key = "appearance-header", contentType = "header") {
                SectionHeader(stringResource(R.string.settings_group_appearance))
            }
            item(key = "theme", contentType = "card") {
                GroupCard(title = stringResource(R.string.appearance_theme)) {
                    ThemeCards(a.themeMode, vm::setThemeMode)
                    // 浅色模式没有"表面提亮"，纯黑开关只在可能进入深色时显示
                    if (a.themeMode != ThemeMode.Light) {
                        SwitchRow(
                            stringResource(R.string.appearance_pure_black),
                            a.pureBlack,
                            vm::setPureBlack,
                            leadingIcon = AStopIcons.moon.outline,
                            iconTint = TileColors.Indigo,
                        )
                    }
                }
            }
            item(key = "accent", contentType = "card") {
                GroupCard(title = stringResource(R.string.settings_theme_colors)) {
                    AccentSection(
                        a.accent,
                        dark,
                        vm::setAccent,
                        onCustomClick = { colorPickerOpen = true },
                    )
                }
            }
            item(key = "card-style", contentType = "card") {
                Column {
                    GroupCard(title = stringResource(R.string.appearance_card_style)) {
                        CardBody {
                            val styles =
                                listOf(
                                    CardStyle.LiquidGlass to R.string.card_liquid_glass,
                                    CardStyle.Glass to R.string.card_glass,
                                    CardStyle.Material to R.string.card_material,
                                )
                            SegmentedControl(
                                options = styles.map { stringResource(it.second) },
                                selectedIndex =
                                    styles
                                        .indexOfFirst { it.first == a.cardStyle }
                                        .coerceAtLeast(0),
                                onSelect = { vm.setCardStyle(styles[it].first) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        when (a.cardStyle) {
                            CardStyle.LiquidGlass ->
                                SliderRow(
                                    stringResource(R.string.appearance_liquid_strength),
                                    a.liquidStrength,
                                    AppearanceLimits.LIQUID_MIN..AppearanceLimits.LIQUID_MAX,
                                    percentLabel(a.liquidStrength),
                                    vm::setLiquidStrength,
                                    steps = LIQUID_STEPS,
                                    onDraft = vm::setLiquidStrength,
                                )
                            CardStyle.Material ->
                                SliderRow(
                                    stringResource(R.string.appearance_card_opacity),
                                    a.cardOpacity,
                                    AppearanceLimits.CARD_OPACITY_MIN..AppearanceLimits
                                            .CARD_OPACITY_MAX,
                                    percentLabel(a.cardOpacity),
                                    vm::setCardOpacity,
                                    steps = CARD_OPACITY_STEPS,
                                    onDraft = vm::setCardOpacity,
                                )
                            CardStyle.Glass -> Unit
                        }
                    }
                }
            }
            item(key = "background", contentType = "card") {
                GroupCard(title = stringResource(R.string.appearance_background)) {
                    CardBody {
                        val kind =
                            when (a.background) {
                                BackgroundType.Ambient -> 0
                                BackgroundType.Solid -> 1
                                is BackgroundType.Image -> 2
                                is BackgroundType.Video -> 3
                            }
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
                            BackgroundOption(
                                R.string.bg_ambient,
                                AStopIcons.palette.outline,
                                TileColors.Purple,
                                kind == 0,
                                vm::setBackgroundAmbient,
                                Modifier.weight(1f),
                            )
                            BackgroundOption(
                                R.string.bg_solid,
                                AStopIcons.themeMode.outline,
                                TileColors.Gray,
                                kind == 1,
                                vm::setBackgroundSolid,
                                Modifier.weight(1f),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
                            BackgroundOption(
                                R.string.bg_image,
                                AStopIcons.image.outline,
                                TileColors.Green,
                                kind == 2,
                                chooseImage,
                                Modifier.weight(1f),
                            )
                            BackgroundOption(
                                R.string.bg_video,
                                AStopIcons.video.outline,
                                TileColors.Orange,
                                kind == 3,
                                chooseVideo,
                                Modifier.weight(1f),
                            )
                        }
                    }
                    when (val b = a.background) {
                        BackgroundType.Ambient,
                        BackgroundType.Solid -> Unit
                        is BackgroundType.Image ->
                            BackgroundControls(
                                b.opacity,
                                b.blurDp,
                                vm,
                                onPick = chooseImage,
                            )
                        is BackgroundType.Video -> {
                            BackgroundControls(
                                b.opacity,
                                b.blurDp,
                                vm,
                                onPick = chooseVideo,
                            )
                            CardBody {
                                BodyText(
                                    stringResource(R.string.video_battery_hint),
                                    color = AStopTheme.colors.warning,
                                )
                            }
                        }
                    }
                }
            }
            item(key = "status-text", contentType = "card") {
                GroupCard(title = stringResource(R.string.appearance_status_text)) {
                    CardBody {
                        SegmentedControl(
                            options =
                                listOf(
                                    stringResource(R.string.status_text_standard),
                                    stringResource(R.string.status_text_playful),
                                ),
                            selectedIndex =
                                if (a.statusTextStyle == StatusTextStyle.Standard) 0 else 1,
                            onSelect = {
                                vm.setStatusText(
                                    if (it == 0) StatusTextStyle.Standard
                                    else StatusTextStyle.Playful
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
    if (colorPickerOpen) {
        ColorPickerDialog(
            initialColor = (a.accent as? AccentSource.Custom)?.argb ?: currentPrimary,
            onDismiss = { colorPickerOpen = false },
            onConfirm = {
                colorPickerOpen = false
                vm.setCustomAccent(it)
            },
        )
    }
    if (languageOpen) {
        LanguageDialog(
            current = language,
            onSelect = { lang ->
                languageOpen = false
                if (languageVm.select(lang)) onRecreate()
            },
            onDismiss = { languageOpen = false },
        )
    }
}

/** 跟随系统 / 浅色 / 深色三张卡，选中时淡底 + 描边。 */
@Composable
private fun ThemeCards(current: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.Lg, vertical = Spacing.Sm),
        horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
    ) {
        ThemeCard(
            R.string.theme_system,
            AStopIcons.themeMode.outline,
            current == ThemeMode.System,
            { onSelect(ThemeMode.System) },
            Modifier.weight(1f),
        )
        ThemeCard(
            R.string.theme_light,
            AStopIcons.star.outline,
            current == ThemeMode.Light,
            { onSelect(ThemeMode.Light) },
            Modifier.weight(1f),
        )
        ThemeCard(
            R.string.theme_dark,
            AStopIcons.moon.outline,
            current == ThemeMode.Dark,
            { onSelect(ThemeMode.Dark) },
            Modifier.weight(1f),
        )
    }
}

@Composable
private fun ThemeCard(
    @StringRes label: Int,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AStopTheme.colors
    val shape = Radii.medium
    Column(
        modifier
            .clip(shape)
            .background(
                if (selected) colors.primary.copy(alpha = 0.14f)
                else colors.onSurface.copy(alpha = 0.05f)
            )
            .border(
                1.dp,
                if (selected) colors.primary.copy(alpha = 0.6f)
                else colors.outlineVariant.copy(alpha = 0.2f),
                shape,
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = Spacing.Md),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (selected) colors.primary else colors.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Text(
            stringResource(label),
            style =
                AStopTheme.typography.bodySmall.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                ),
            color = colors.onSurface,
        )
    }
}

/** 系统动态取色（莫奈）一行 + 预设色板（每行 3 个）+ "自定义"项（选中时显示该色）。 */
@Composable
private fun AccentSection(
    current: AccentSource,
    dark: Boolean,
    onSelect: (AccentSource) -> Unit,
    onCustomClick: () -> Unit,
) {
    val monet =
        Brush.linearGradient(listOf(Color(0xFF42A5F5), Color(0xFF39FF14), Color(0xFFFF8C00)))
    ListRow(
        stringResource(R.string.settings_accent_monet_title),
        leading = { Box(Modifier.size(28.dp).background(monet, CircleShape)) },
        trailing = {
            if (current == AccentSource.Dynamic) {
                Icon(
                    AStopIcons.check.outline,
                    contentDescription = null,
                    tint = AStopTheme.colors.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        },
        onClick = { onSelect(AccentSource.Dynamic) },
    )
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.Lg, vertical = Spacing.Sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.Sm),
    ) {
        AccentPresets.all.chunked(ACCENT_COLUMNS).forEach { rowItems ->
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
                rowItems.forEach { p ->
                    val argb = if (dark) p.darkPrimary else p.lightPrimary
                    PresetTile(
                        color = Color(argb),
                        label = stringResource(accentNameRes(p.id)),
                        selected = (current as? AccentSource.Preset)?.id == p.id,
                        onClick = { onSelect(AccentSource.Preset(p.id)) },
                        modifier = Modifier.weight(1f),
                    )
                }
                // 补位，让最后一行的色块与上面等宽
                repeat(ACCENT_COLUMNS - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        // 自定义项独占最后一行的第一格；种子色不是预设时选中并显示该色
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
            val custom = current as? AccentSource.Custom
            PresetTile(
                color = custom?.let { Color(it.argb) } ?: AStopTheme.colors.primary,
                label = stringResource(R.string.settings_accent_custom),
                selected = custom != null,
                onClick = onCustomClick,
                modifier = Modifier.weight(1f),
                brush = if (custom == null) CUSTOM_SWEEP else null,
            )
            repeat(ACCENT_COLUMNS - 1) { Spacer(Modifier.weight(1f)) }
        }
    }
}

private val CUSTOM_SWEEP =
    Brush.sweepGradient(
        listOf(
            Color(0xFFFF4D4D),
            Color(0xFFFFD84D),
            Color(0xFF4DFF6A),
            Color(0xFF4DD7FF),
            Color(0xFF6A4DFF),
            Color(0xFFFF4DD7),
            Color(0xFFFF4D4D),
        )
    )

/** 液态强度 0..2 分 19 档（步长 0.1）；卡片不透明度 0.1..1 分 17 档（步长 0.05）。 */
private const val LIQUID_STEPS = 19
private const val CARD_OPACITY_STEPS = 17

private fun percentLabel(v: Float): String = "${(v * 100f).roundToInt()}%"

private const val ACCENT_COLUMNS = 3

/** 选中时用该色描边与淡底，并加粗名称、显示对勾（不只靠颜色）。 */
@Composable
private fun PresetTile(
    color: Color,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    brush: Brush? = null,
) {
    val colors = AStopTheme.colors
    val shape = Radii.medium
    Row(
        modifier
            .heightIn(min = 54.dp)
            .clip(shape)
            .background(if (selected) color.copy(alpha = 0.16f) else Color.Transparent)
            .border(
                if (selected) 1.5.dp else 1.dp,
                if (selected) color else colors.outlineVariant.copy(alpha = 0.3f),
                shape,
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = Spacing.Md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
    ) {
        Box(
            Modifier.size(16.dp)
                .then(
                    if (brush != null) Modifier.background(brush, CircleShape)
                    else Modifier.background(color, CircleShape)
                )
                .border(0.5.dp, colors.outline, CircleShape)
        )
        Text(
            label,
            style =
                AStopTheme.typography.bodySmall.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                ),
            color = colors.onSurface,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                AStopIcons.check.outline,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun LanguageDialog(
    current: AppLanguage,
    onSelect: (AppLanguage) -> Unit,
    onDismiss: () -> Unit,
) {
    AStopDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.settings_language_dialog_title),
        confirmButton = { TextButton(stringResource(R.string.action_dismiss), onDismiss) },
        text = {
            Column(
                Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.Sm),
            ) {
                AppLanguage.entries.forEach { lang ->
                    SelectionItem(
                        title = languageName(lang),
                        selected = lang == current,
                        onClick = { onSelect(lang) },
                    )
                }
            }
        },
    )
}

@Composable
private fun BackgroundOption(
    @StringRes label: Int,
    icon: ImageVector,
    tint: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SelectionItem(
        title = stringResource(label),
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        leading = { IconTile(icon, tint, size = 32.dp, iconSize = 18.dp) },
    )
}

@Composable
private fun BackgroundControls(
    opacity: Float,
    blur: Float,
    vm: AppearanceViewModel,
    onPick: () -> Unit,
) {
    ListRow(
        stringResource(R.string.bg_choose_again),
        leadingIcon = AStopIcons.image.outline,
        iconTint = TileColors.Green,
        showChevron = true,
        onClick = onPick,
    )
    SliderRow(
        stringResource(R.string.bg_opacity),
        opacity,
        0.1f..1f,
        "${(opacity * 100).toInt()}%",
        vm::setOpacity,
    )
    SliderRow(stringResource(R.string.bg_blur), blur, 0f..40f, "${blur.toInt()} dp", vm::setBlur)
}

/** Android 13+ 用 `LocaleManager`，12 用应用内 `Configuration` 覆盖。 */
@Composable
fun LanguageScreen(vm: LanguageViewModel, onBack: () -> Unit, onRecreate: () -> Unit) {
    val current by vm.current.collectAsStateWithLifecycle()
    PageScaffold(stringResource(R.string.settings_language), onBack = onBack) { padding ->
        PageList(padding) {
            item(key = "card-5", contentType = "card") {
                GroupCard {
                    CardBody {
                        AppLanguage.entries.forEach { lang ->
                            SelectionItem(
                                title = languageName(lang),
                                selected = lang == current,
                                onClick = { if (vm.select(lang)) onRecreate() },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 语言自称，不随界面语言变化（便于用户找回）；"跟随系统"走资源。 */
@Composable
private fun languageName(lang: AppLanguage): String =
    when (lang) {
        AppLanguage.System -> stringResource(R.string.language_system)
        AppLanguage.SimplifiedChinese -> "简体中文"
        AppLanguage.English -> "English"
        AppLanguage.TraditionalChinese -> "繁體中文"
        AppLanguage.Japanese -> "日本語"
        AppLanguage.Korean -> "한국어"
    }
