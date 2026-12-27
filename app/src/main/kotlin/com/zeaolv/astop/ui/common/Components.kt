package com.zeaolv.astop.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeaolv.astop.R
import com.zeaolv.astop.data.LocalAppInfo
import com.zeaolv.astop.designsystem.components.AStopCheckbox
import com.zeaolv.astop.designsystem.components.AStopDialog
import com.zeaolv.astop.designsystem.components.AStopSlider
import com.zeaolv.astop.designsystem.components.BackButton
import com.zeaolv.astop.designsystem.components.DangerButton
import com.zeaolv.astop.designsystem.components.EmptyState
import com.zeaolv.astop.designsystem.components.GlassDropdownMenu
import com.zeaolv.astop.designsystem.components.GlassDropdownMenuItem
import com.zeaolv.astop.designsystem.components.GlassTopBar
import com.zeaolv.astop.designsystem.components.HelpBadge
import com.zeaolv.astop.designsystem.components.IconTile
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.components.LoadingState
import com.zeaolv.astop.designsystem.components.PrimaryButton
import com.zeaolv.astop.designsystem.components.SectionLabel
import com.zeaolv.astop.designsystem.components.SelectionItem
import com.zeaolv.astop.designsystem.components.TextButton
import com.zeaolv.astop.designsystem.components.TopBarScrollState
import com.zeaolv.astop.designsystem.components.TopBarTitleStyle
import com.zeaolv.astop.designsystem.components.Track
import com.zeaolv.astop.designsystem.components.rememberTopBarScrollState
import com.zeaolv.astop.designsystem.glass.AStopCard
import com.zeaolv.astop.designsystem.glass.AStopPage
import com.zeaolv.astop.designsystem.glass.GlassChromeLayer
import com.zeaolv.astop.designsystem.glass.GlassSurface
import com.zeaolv.astop.designsystem.glass.ScrollDegradationTracker
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.morph.LocalLiquidMorphController
import com.zeaolv.astop.designsystem.morph.liquidMorphAnchor
import com.zeaolv.astop.designsystem.morph.rememberLiquidMorphAnchor
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.CardDensity
import com.zeaolv.astop.designsystem.theme.LocalCardDensity
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Sizes
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.designsystem.theme.tnum
import com.zeaolv.astop.sdk.AppKey
import kotlinx.coroutines.delay

@Composable
fun AppPage(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    AStopPage(
        modifier = modifier,
        mediaBackground = { type, mod -> MediaBackground(type, mod) },
        content = content,
    )
}

/** 由 [PageScaffold] 提供，[PageList] 读取后把列表滚动报给顶栏（背景随内容滚到顶栏下淡入）。 */
private val LocalTopBarScroll = compositionLocalOf<TopBarScrollState?> { null }

/** 页面左右留白：避让挖孔与侧边导航栏，宽窗口下再把内容列限制在 [Sizes.ContentMaxWidth] 内并居中。手机竖屏为 0。 */
@Composable
fun pageSideInsets(): PaddingValues {
    val direction = LocalLayoutDirection.current
    val safe = WindowInsets.safeDrawing.asPaddingValues()
    val windowWidth =
        with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val start = safe.calculateStartPadding(direction)
    val end = safe.calculateEndPadding(direction)
    val gap = ((windowWidth - start - end - Sizes.ContentMaxWidth) / 2).coerceAtLeast(0.dp)
    return PaddingValues(start = start + gap, end = end + gap)
}

/**
 * 统一页面骨架：玻璃顶栏悬浮在内容之上；内容放 `GlassChromeLayer` 的内容槽，顶栏与提示放 chrome 槽，顶栏才能取样滚到它下面的卡片。
 *
 * @param hosted 为 true 表示已在外层 [AppPage]（Tab 容器）中，不再创建取样层。
 * @param bottomInset 额外的底部留白（如悬浮底栏的高度）。
 * @param largeTitle 没有返回键时，为 true 用左对齐大标题（主标签页），否则居中小标题；标题都固定在顶栏，不随列表滚动。 [title] 为空时不显示标题。
 * @param bottomBar 悬浮在内容之上的底部栏（同在 chrome 槽），自行处理对齐与导航栏 / 输入法留白，高度由调用方计入 [bottomInset]。
 * @param chromeOverlay 画在顶栏之上的全屏层（如设置页随滚动停靠到顶栏左侧的标志），不拦截触摸时由调用方保证。
 */
@Composable
fun PageScaffold(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    message: UiMessage? = null,
    onMessageDismiss: () -> Unit = {},
    hosted: Boolean = false,
    bottomInset: Dp = 0.dp,
    largeTitle: Boolean = true,
    bottomBar: @Composable BoxScope.() -> Unit = {},
    chromeOverlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val page: @Composable () -> Unit = {
        val top =
            WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + Sizes.TopBarHeight
        val bottom =
            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + bottomInset
        val direction = LocalLayoutDirection.current
        val sides = pageSideInsets()
        val start = sides.calculateStartPadding(direction)
        val end = sides.calculateEndPadding(direction)
        val scrollState = rememberTopBarScrollState()
        GlassChromeLayer(
            modifier = Modifier.fillMaxSize(),
            content = {
                CompositionLocalProvider(LocalTopBarScroll provides scrollState) {
                    content(PaddingValues(start = start, top = top, end = end, bottom = bottom))
                }
            },
            chrome = {
                GlassTopBar(
                    title = title,
                    modifier = Modifier.align(Alignment.TopCenter),
                    navigationIcon =
                        onBack?.let { back ->
                            { BackButton(stringResource(R.string.action_back), back) }
                        },
                    actions = actions,
                    scrollState = scrollState,
                    titleStyle =
                        if (onBack == null && largeTitle) TopBarTitleStyle.Large
                        else TopBarTitleStyle.Centered,
                    contentInsets = sides,
                )
                chromeOverlay()
                bottomBar()
                MessageHost(
                    message = message,
                    onDismiss = onMessageDismiss,
                    modifier =
                        Modifier.align(Alignment.BottomCenter)
                            .padding(sides)
                            .padding(bottom = bottom + Spacing.Sm + Spacing.Lg),
                )
            },
        )
    }
    if (hosted) {
        Box(modifier.fillMaxSize()) { page() }
    } else {
        AppPage(modifier) { page() }
    }
}

/** 页面主体列表：接入滚动降级，稳定 key 由调用方在 `item(key=)` 给出；在 [PageScaffold] 里时把滚动报给顶栏。 */
@Composable
fun PageList(
    padding: PaddingValues,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    cardGap: Dp = Spacing.CardGap,
    content: LazyListScope.() -> Unit,
) {
    val topBarScroll = LocalTopBarScroll.current
    ScrollDegradationTracker(state)
    val direction = LocalLayoutDirection.current
    topBarScroll?.Track(state)
    LazyColumn(
        state = state,
        modifier = modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                start = Spacing.PageHorizontal + padding.calculateStartPadding(direction),
                end = Spacing.PageHorizontal + padding.calculateEndPadding(direction),
                top = padding.calculateTopPadding() + Spacing.Sm,
                bottom = padding.calculateBottomPadding() + Spacing.Lg,
            ),
        verticalArrangement = Arrangement.spacedBy(cardGap),
    ) {
        content()
    }
}

/** 一组行放进同一张卡片；可选分区标题画在卡片外（[help] 为标题的"?"角标说明），卡片整体可按压。 */
@Composable
fun GroupCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    onClick: (() -> Unit)? = null,
    help: String? = null,
    shape: Shape = Radii.card,
    density: CardDensity = LocalCardDensity.current,
    content: @Composable ColumnScope.() -> Unit,
) {
    CompositionLocalProvider(LocalCardDensity provides density) {
        Column(modifier.fillMaxWidth()) {
            if (title != null) SectionLabel(title, help = help)
            AStopCard(
                modifier = Modifier.fillMaxWidth(),
                shape = shape,
                onClick = onClick,
                contentPadding =
                    PaddingValues(
                        vertical = if (density == CardDensity.Compact) Spacing.Xs else Spacing.Sm
                    ),
            ) {
                content()
            }
        }
    }
}

@Composable
fun CardBody(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val compact = LocalCardDensity.current == CardDensity.Compact
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(
                    horizontal =
                        if (compact) Spacing.CardPaddingCompactHorizontal
                        else Spacing.CardPaddingHorizontal,
                    vertical = if (compact) 6.dp else Spacing.Sm,
                ),
        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else Spacing.Sm),
        content = content,
    )
}

/** 卡片底部的操作：按钮宽度随文字，靠右排成一行，主按钮放最后；放不下时换行。 */
@Composable
fun CardActions(modifier: Modifier = Modifier, content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.Sm, Alignment.End),
        content = content,
    )
}

@Composable
fun BodyText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = AStopTheme.colors.onSurfaceVariant,
) {
    Text(text = text, style = AStopTheme.typography.body, color = color, modifier = modifier)
}

/** "标题：数值"只读行，感知 [LocalCardDensity]：标准模式宽松清晰，紧凑模式下行高 38 dp、等宽单行不换行。 */
@Composable
fun InfoRow(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    help: String? = null,
) {
    val compact = LocalCardDensity.current == CardDensity.Compact
    val valueStyle =
        if (compact) AStopTheme.typography.bodySmall.copy(fontSize = 13.sp).tnum()
        else AStopTheme.typography.body.tnum()
    ListRow(
        title = title,
        subtitle = subtitle,
        help = help,
        modifier = modifier,
        trailing = {
            Text(
                text = value,
                style = valueStyle,
                color = AStopTheme.colors.onSurfaceVariant,
                textAlign = TextAlign.End,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = INFO_VALUE_MAX_WIDTH),
            )
        },
    )
}

private val INFO_VALUE_MAX_WIDTH = 220.dp

@Composable
fun LoadingBox(modifier: Modifier = Modifier) {
    LoadingState(modifier)
}

@Composable
fun EmptyHint(text: String, modifier: Modifier = Modifier) {
    EmptyState(title = text, modifier = modifier)
}

/** 带图标的提示卡，状态不只靠颜色；语义色只用于图标底块与 8% 淡着色，正文始终用 `onSurface` 保证对比度。 */
@Composable
fun NoticeCard(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = AStopIcons.info.outline,
    tint: Color = AStopTheme.colors.info,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    GlassSurface(modifier = modifier.fillMaxWidth(), shape = Radii.card) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .background(tint.copy(alpha = NOTICE_TINT_ALPHA))
                    .padding(Spacing.CardPadding),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
        ) {
            IconTile(icon = icon, tint = tint)
            Column(Modifier.weight(1f)) {
                Text(
                    text = text,
                    style = AStopTheme.typography.body,
                    color = AStopTheme.colors.onSurface,
                    modifier = Modifier.padding(top = Spacing.Xs),
                )
                if (actionText != null && onAction != null) {
                    TextButton(actionText, onAction, Modifier.align(Alignment.End))
                }
            }
        }
    }
}

private const val NOTICE_TINT_ALPHA = 0.08f

/** 底部玻璃胶囊提示：4.5 秒后自动关闭，读屏按礼貌模式朗读；入场弹簧上滑 + 淡入，系统"移除动画"时直接显示 / 消失。 */
@Composable
fun MessageHost(message: UiMessage?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val last = remember { mutableStateOf<UiMessage?>(null) }
    if (message != null) last.value = message
    LaunchedEffect(message) {
        if (message != null) {
            delay(MESSAGE_DURATION_MS)
            onDismiss()
        }
    }
    val reduced = AStopTheme.motion.reduced
    AnimatedVisibility(
        visible = message != null,
        modifier = modifier,
        enter =
            if (reduced) {
                EnterTransition.None
            } else {
                fadeIn() +
                    slideInVertically(
                        animationSpec = spring<IntOffset>(dampingRatio = 0.7f, stiffness = 400f)
                    ) {
                        it
                    }
            },
        exit =
            if (reduced) {
                ExitTransition.None
            } else {
                fadeOut() + slideOutVertically { it / 2 }
            },
    ) {
        val shown = last.value
        if (shown != null) {
            GlassSurface(
                modifier =
                    Modifier.padding(horizontal = Spacing.Lg).fillMaxWidth().semantics {
                        liveRegion = LiveRegionMode.Polite
                    },
                shape = Radii.full,
            ) {
                Row(
                    Modifier.padding(start = Spacing.Xl, end = Spacing.Sm)
                        .heightIn(min = Sizes.MinTouch),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = shown.text(),
                        style = AStopTheme.typography.bodySmall,
                        color = AStopTheme.colors.onSurface,
                        modifier = Modifier.weight(1f).padding(vertical = Spacing.Sm),
                    )
                    TextButton(
                        text = stringResource(R.string.action_dismiss),
                        onClick = onDismiss,
                        compact = true,
                    )
                }
            }
        }
    }
}

private const val MESSAGE_DURATION_MS = 4_500L

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    danger: Boolean = false,
    extra: (@Composable () -> Unit)? = null,
) {
    AStopDialog(
        onDismissRequest = onDismiss,
        title = title,
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(Spacing.Sm),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text,
                    style = AStopTheme.typography.body.copy(textAlign = TextAlign.Center),
                    color = AStopTheme.colors.onSurfaceVariant,
                )
                extra?.invoke()
            }
        },
        confirmButton = {
            if (danger) DangerButton(confirmText, onConfirm)
            else PrimaryButton(confirmText, onConfirm)
        },
        dismissButton = { TextButton(stringResource(R.string.action_cancel), onDismiss) },
    )
}

@Composable
fun <T> ChoiceDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    AStopDialog(
        onDismissRequest = onDismiss,
        title = title,
        text = {
            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .heightIn(max = CHOICE_DIALOG_MAX_HEIGHT)
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.Xs + 2.dp),
            ) {
                options.forEach { (value, label) ->
                    SelectionItem(
                        title = label,
                        selected = value == selected,
                        onClick = {
                            onSelect(value)
                            onDismiss()
                        },
                    )
                }
            }
        },
        confirmButton = { TextButton(stringResource(R.string.action_cancel), onDismiss) },
    )
}

private val CHOICE_DIALOG_MAX_HEIGHT = 360.dp

private const val CHOICE_MENU_MAX_OPTIONS = 6

/** 单选行：选项不超过 6 个时弹 [GlassDropdownMenu]（有液态形变宿主时从当前值流出），否则用 [ChoiceDialog]。 */
@Composable
fun <T> ChoiceRow(
    title: String,
    value: T,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    iconTint: Color? = null,
    help: String? = null,
) {
    var open by remember { mutableStateOf(false) }
    val anchor = rememberLiquidMorphAnchor()
    val useMenu = options.size <= CHOICE_MENU_MAX_OPTIONS
    // 对话框里没有形变宿主，箭头自己翻转
    val hosted = LocalLiquidMorphController.current != null
    val arrowTurn by
        animateFloatAsState(
            targetValue = if (open && useMenu && !hosted) 1f else 0f,
            animationSpec = tween(if (AStopTheme.motion.reduced) 0 else 160),
            label = "choiceArrow",
        )
    val label = options.firstOrNull { it.first == value }?.second.orEmpty()
    ListRow(
        title = title,
        subtitle = subtitle,
        help = help,
        leadingIcon = leadingIcon,
        iconTint = iconTint,
        modifier = modifier,
        enabled = enabled,
        onClick = { open = true },
        trailing = {
            Box {
                Row(
                    modifier =
                        if (useMenu) Modifier.liquidMorphAnchor(anchor, cornerRadius = Radii.Sm)
                        else Modifier,
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
                ) {
                    val compact = LocalCardDensity.current == CardDensity.Compact
                    Crossfade(
                        targetState = label,
                        animationSpec = tween(if (AStopTheme.motion.reduced) 0 else 160),
                        label = "choiceLabel",
                    ) { currentLabel ->
                        Text(
                            text = currentLabel,
                            style =
                                if (compact) AStopTheme.typography.bodySmall.copy(fontSize = 13.sp)
                                else AStopTheme.typography.body,
                            color = AStopTheme.colors.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = AStopIcons.chevronDown.outline,
                        contentDescription = null,
                        tint = AStopTheme.colors.onSurfaceVariant,
                        modifier =
                            Modifier.size(if (compact) Sizes.IconSmall else Sizes.IconMedium)
                                .graphicsLayer {
                                    rotationZ = 180f * maxOf(anchor.morphProgress, arrowTurn)
                                },
                    )
                }
                if (useMenu) {
                    GlassDropdownMenu(
                        expanded = open,
                        onDismissRequest = { open = false },
                        anchor = anchor,
                    ) {
                        options.forEach { (optionValue, optionLabel) ->
                            GlassDropdownMenuItem(
                                text = optionLabel,
                                isSelected = optionValue == value,
                                onClick = {
                                    open = false
                                    onSelect(optionValue)
                                },
                            )
                        }
                    }
                }
            }
        },
    )
    if (open && !useMenu) {
        ChoiceDialog(
            title = title,
            options = options,
            selected = value,
            onSelect = onSelect,
            onDismiss = { open = false },
        )
    }
}

@Composable
fun CheckRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
    help: String? = null,
) {
    ListRow(
        title = title,
        subtitle = subtitle,
        help = help,
        enabled = enabled,
        modifier =
            modifier.toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = onCheckedChange,
            ),
        trailing = { AStopCheckbox(checked = checked, onCheckedChange = null, enabled = enabled) },
    )
}

/** 拖动期间只更新本地草稿，松手才回调 [onCommit]（避免每个中间值都写入守护进程）。 */
@Composable
fun SliderRow(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueLabel: String,
    onCommit: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    steps: Int = 0,
    onDraft: ((Float) -> Unit)? = null,
    help: String? = null,
) {
    var draft by remember(value) { mutableFloatStateOf(value) }
    Column(modifier.fillMaxWidth().padding(horizontal = Spacing.Lg, vertical = Spacing.Xs)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    title,
                    style = AStopTheme.typography.titleSmall,
                    color = AStopTheme.colors.onSurface,
                )
                if (help != null) HelpBadge(title, help)
            }
            Spacer(Modifier.weight(1f))
            Text(
                valueLabel,
                style = AStopTheme.typography.body.tnum(),
                color = AStopTheme.colors.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
            )
        }
        AStopSlider(
            value = draft,
            onValueChange = {
                draft = it
                onDraft?.invoke(it)
            },
            modifier = Modifier.fillMaxWidth(),
            valueRange = range,
            steps = steps,
            enabled = enabled,
            onValueChangeFinished = { onCommit(draft) },
        )
    }
}

/** 应用图标（[key] 的用户决定是否取分身图标）；先显示缓存，后台按尺寸档解码后 150 ms 淡入。 */
@Composable
fun AppIcon(
    key: AppKey,
    size: Dp,
    modifier: Modifier = Modifier,
    shape: Shape = Radii.icon(size),
) {
    AppIcon(key.packageName, size, modifier, shape, userId = key.userId)
}

/** 应用图标；[userId] 为 null 时取本用户。先显示缓存（可能是别的尺寸档），后台解码后 150 ms 淡入。 */
@Composable
fun AppIcon(
    packageName: String,
    size: Dp,
    modifier: Modifier = Modifier,
    shape: Shape = Radii.icon(size),
    userId: Int? = null,
    fadeIn: Boolean = true,
) {
    val info = LocalAppInfo.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val exact =
        remember(info, packageName, userId, px) { info.cachedIconExact(packageName, userId, px) }
    if (exact != null) {
        Box(modifier.size(size).clip(shape), contentAlignment = Alignment.Center) {
            AppIconImage(exact)
        }
        return
    }
    val reduced = AStopTheme.motion.reduced
    val initial =
        remember(info, packageName, userId, px) {
            if (userId == null) info.cachedIcon(packageName, px)
            else info.cachedIcon(packageName, userId, px)
        }
    val bitmap: ImageBitmap? by
        produceState(initial, info, packageName, userId, px) {
            val loaded =
                if (userId == null) info.icon(packageName, px)
                else info.icon(packageName, userId, px)
            if (loaded != null) value = loaded
        }
    Box(modifier.size(size).clip(shape), contentAlignment = Alignment.Center) {
        if (!fadeIn || reduced || initial != null) {
            val b = bitmap
            if (b != null) AppIconImage(b) else AppIconFallback(packageName)
        } else {
            Crossfade(
                targetState = bitmap,
                animationSpec = tween(ICON_FADE_MS),
                label = "appIcon",
            ) { b ->
                if (b != null) AppIconImage(b) else AppIconFallback(packageName)
            }
        }
    }
}

@Composable
private fun AppIconImage(bitmap: ImageBitmap) {
    Image(
        bitmap = bitmap,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        filterQuality = FilterQuality.High,
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
private fun AppIconFallback(packageName: String) {
    Box(
        Modifier.fillMaxSize().background(AStopTheme.colors.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = packageName.firstOrNull { it.isLetter() }?.uppercase().orEmpty(),
            style = AStopTheme.typography.label,
            color = AStopTheme.colors.onSurfaceVariant,
        )
    }
}

private const val ICON_FADE_MS = 150

/** 先显示缓存或包名，后台取到后更新。 */
@Composable
fun rememberAppLabel(packageName: String): String {
    val info = LocalAppInfo.current
    val cached = info.cachedLabel(packageName)
    if (cached != null) return cached
    val label by
        produceState(packageName, info, packageName) {
            value = info.label(packageName)
        }
    return label
}
