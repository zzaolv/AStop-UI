/*
 * AStop 下拉菜单与选择组件：有 [LiquidMorphHost] 且传入锚点时，默认采用水滴成球绽放（[LiquidMorphMode.DROPLET_BLOOM]）
 * 从触发控件平边滴落、空中聚球并瞬间展开为内容自适应圆角菜单；无宿主或无锚点时回退为样式化的 `DropdownMenu`。
 */
package com.zeaolv.astop.designsystem.components

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.zeaolv.astop.designsystem.glass.GlassCapabilities
import com.zeaolv.astop.designsystem.glass.LocalChromeBackdrop
import com.zeaolv.astop.designsystem.glass.LocalLayerBackdrop
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.interaction.PressIndication
import com.zeaolv.astop.designsystem.interaction.pressable
import com.zeaolv.astop.designsystem.morph.LiquidMorphAnchor
import com.zeaolv.astop.designsystem.morph.LiquidMorphEntry
import com.zeaolv.astop.designsystem.morph.LiquidMorphMode
import com.zeaolv.astop.designsystem.morph.LiquidMorphPresentation
import com.zeaolv.astop.designsystem.morph.LocalLiquidMorphController
import com.zeaolv.astop.designsystem.morph.RegisterLiquidMorphOverlay
import com.zeaolv.astop.designsystem.morph.liquidMorphAnchor
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.CardStyle
import com.zeaolv.astop.designsystem.theme.Radii
import java.util.UUID

private object MenuItemDefaults {
    val ContentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
    val Shape = Radii.small
    val MinHeight = 42.dp
}

/**
 * 液态玻璃下拉菜单。
 * - 传入 [anchor] 且界面树里装了 `LiquidMorphHost` 时：默认启用 [LiquidMorphMode.DROPLET_BLOOM] （从锚点平边拉丝滴落 →
 *   空中聚成水球 → 瞬间展开为圆角菜单，关闭时倒放收拢），宽高精准包裹内容；
 * - 否则（无锚点、无宿主如预览 / 截图测试）：液态玻璃风格且有取样源时用 `DropdownMenu` + 玻璃底， 其余用样式化的 M3 `DropdownMenu`。
 * - "移除动画"时形变直接显示 / 关闭。
 *
 * @param morphMode `null` 时默认采用 [LiquidMorphMode.DROPLET_BLOOM]。
 * @param matchAnchorWidth 菜单至少与锚点同宽（下拉选择框）。
 */
@Composable
fun GlassDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    scrollState: ScrollState = rememberScrollState(),
    properties: PopupProperties = PopupProperties(focusable = true),
    shape: Shape = GlassPopupDefaults.MenuShape,
    anchor: LiquidMorphAnchor? = null,
    matchAnchorWidth: Boolean = false,
    minWidth: Dp = 72.dp,
    maxWidth: Dp = 280.dp,
    morphMode: LiquidMorphMode? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = AStopTheme.colors
    val controller = LocalLiquidMorphController.current
    if (anchor != null && controller != null) {
        val resolvedMode = morphMode ?: LiquidMorphMode.DROPLET_BLOOM
        val entryId = remember { "menu_${UUID.randomUUID()}" }
        val onSurface = colors.onSurface
        RegisterLiquidMorphOverlay(
            entry =
                LiquidMorphEntry(
                    id = entryId,
                    visible = expanded,
                    presentation = LiquidMorphPresentation.MENU,
                    mode = resolvedMode,
                    anchor = anchor,
                    scrimAlpha = 0f,
                    targetCornerRadius = Radii.Md,
                    offset = offset,
                    matchAnchorWidth = matchAnchorWidth,
                    minWidth = minWidth,
                    maxWidth = maxWidth,
                    maxHeightFraction = 0.62f,
                    dismissOnClickOutside = properties.dismissOnClickOutside,
                    dismissOnBackPress = properties.dismissOnBackPress,
                    onDismissRequest = onDismissRequest,
                    content = {
                        CompositionLocalProvider(LocalContentColor provides onSurface) {
                            Column(
                                modifier =
                                    modifier
                                        .width(IntrinsicSize.Max)
                                        .verticalScroll(scrollState)
                                        .padding(vertical = 4.dp),
                                content = content,
                            )
                        }
                    },
                )
        )
        return
    }

    // 回退：无锚点或无宿主；对话框窗口里用实色底，不取样下层页面
    val backdrop = LocalChromeBackdrop.current ?: LocalLayerBackdrop.current
    val inDialog = LocalInDialogWindow.current
    val liquid = AStopTheme.cardStyle == CardStyle.LiquidGlass && backdrop != null && !inDialog
    if (liquid && backdrop != null) {
        val menuBackdrop = rememberLayerBackdrop()
        val containerColor = GlassPopupDefaults.containerColor()
        val shieldColor = GlassPopupDefaults.shieldColor()
        val popupBorderColor = GlassPopupDefaults.borderColor()
        val lensSupported = GlassCapabilities.lensSupported(Build.VERSION.SDK_INT)

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            offset = offset,
            scrollState = scrollState,
            properties = properties,
            shape = shape,
            containerColor = Color.Transparent,
            tonalElevation = 0.dp,
            shadowElevation = 8.dp,
            border = BorderStroke(1.dp, popupBorderColor),
            modifier =
                modifier.drawBackdrop(
                    backdrop = backdrop,
                    shape = { shape },
                    effects = {
                        vibrancy()
                        blur(16.dp.toPx())
                        if (lensSupported) {
                            lens(
                                refractionHeight = 12.dp.toPx(),
                                refractionAmount = 24.dp.toPx(),
                                depthEffect = true,
                                chromaticAberration = true,
                            )
                        }
                    },
                    highlight = { Highlight.Plain },
                    exportedBackdrop = menuBackdrop,
                    onDrawBehind = { drawRect(shieldColor) },
                    onDrawSurface = { drawRect(containerColor) },
                ),
        ) {
            CompositionLocalProvider(
                LocalLayerBackdrop provides menuBackdrop,
                LocalChromeBackdrop provides null,
            ) {
                content()
            }
        }
    } else {
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            offset = offset,
            scrollState = scrollState,
            properties = properties,
            shape = shape,
            // 对话框面板也是 surfaceContainerHigh，换底色并描边以区分层次
            containerColor = if (inDialog) colors.surface else colors.surfaceContainerHigh,
            border =
                if (inDialog) BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f))
                else null,
            modifier = modifier,
            content = content,
        )
    }
}

/**
 * 下拉菜单条目：按压高亮 + 触感反馈，语义 `Role.Button` + `selected`，最小高度 48 dp。
 *
 * @param isSelected 选中项（高亮底 + 读屏"已选择"）。
 */
@Composable
fun GlassDropdownMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    isSelected: Boolean = false,
    contentPadding: PaddingValues = MenuItemDefaults.ContentPadding,
) {
    val colors = AStopTheme.colors
    val containerColor = if (isSelected) colors.primary.copy(alpha = 0.12f) else Color.Transparent
    val contentColor = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.38f)

    CompositionLocalProvider(LocalContentColor provides contentColor) {
        ProvideTextStyle(AStopTheme.typography.body) {
            Row(
                modifier =
                    modifier
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                        .clip(MenuItemDefaults.Shape)
                        .background(containerColor)
                        .pressable(
                            onClick = onClick,
                            enabled = enabled,
                            role = Role.Button,
                            indication = PressIndication.Highlight,
                            shape = MenuItemDefaults.Shape,
                        )
                        .semantics { selected = isSelected }
                        .fillMaxWidth()
                        .heightIn(min = MenuItemDefaults.MinHeight)
                        .padding(contentPadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (leadingIcon != null) {
                    leadingIcon()
                    Spacer(Modifier.width(10.dp))
                }
                Box(modifier = Modifier.weight(1f, fill = false)) { text() }
                if (trailingIcon != null) {
                    Spacer(Modifier.width(10.dp))
                    trailingIcon()
                }
            }
        }
    }
}

/** 文字版菜单条目；[selected] 与 [isSelected] 任一为真即视为选中。单行不换行以保证弹框宽度紧凑匹配内容。 */
@Composable
fun GlassDropdownMenuItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    selected: Boolean = isSelected,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    contentPadding: PaddingValues = MenuItemDefaults.ContentPadding,
) {
    GlassDropdownMenuItem(
        text = {
            Text(
                text = text,
                style = AStopTheme.typography.body,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        },
        onClick = onClick,
        modifier = modifier,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        enabled = enabled,
        isSelected = selected || isSelected,
        contentPadding = contentPadding,
    )
}

/**
 * 选择触发胶囊：展示当前选项，点击后由调用方唤起菜单 / 选择弹窗，语义 `Role.DropdownList`。 传入 [morphAnchor]
 * 后，菜单展开时箭头随进度翻转，桥接期整个触发器（底壳 + 文字）被快照交给浮层重放，避免重影。
 */
@Composable
fun SelectionTrigger(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = AStopTheme.colors.onSurface.copy(alpha = 0.06f),
    contentColor: Color = AStopTheme.colors.onSurface.copy(alpha = 0.85f),
    borderColor: Color = AStopTheme.colors.outlineVariant.copy(alpha = 0.35f),
    enabled: Boolean = true,
    morphAnchor: LiquidMorphAnchor? = null,
) {
    val shape = Radii.small
    // 锚点修饰符在桥接期整体快照（底壳 + 文字），由浮层在融球玻璃之上原样重放
    val anchorModifier =
        if (morphAnchor != null) Modifier.liquidMorphAnchor(morphAnchor, cornerRadius = Radii.Sm)
        else Modifier

    Box(modifier = modifier.then(anchorModifier)) {
        Box(
            modifier =
                Modifier.matchParentSize()
                    .background(containerColor, shape)
                    .border(1.dp, borderColor, shape)
        )
        Row(
            modifier =
                Modifier.clip(shape)
                    .pressable(onClick = onClick, enabled = enabled, role = Role.DropdownList)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                style = AStopTheme.typography.label.copy(fontWeight = FontWeight.SemiBold),
                color = contentColor,
            )
            Icon(
                imageVector = AStopIcons.chevronDown.outline,
                contentDescription = null,
                modifier =
                    Modifier.size(16.dp).graphicsLayer {
                        // 箭头随菜单展开进度翻转（绘制阶段读取，不触发重组）
                        rotationZ = 180f * (morphAnchor?.morphProgress ?: 0f).coerceIn(0f, 1f)
                    },
                tint = contentColor,
            )
        }
    }
}
