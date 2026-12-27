package com.zeaolv.astop.designsystem.components

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.zeaolv.astop.designsystem.glass.BackgroundKind
import com.zeaolv.astop.designsystem.glass.GlassCapabilities
import com.zeaolv.astop.designsystem.glass.LocalBackgroundKind
import com.zeaolv.astop.designsystem.glass.LocalChromeBackdrop
import com.zeaolv.astop.designsystem.glass.LocalLayerBackdrop
import com.zeaolv.astop.designsystem.glass.interactive.DampedDragAnimation
import com.zeaolv.astop.designsystem.glass.interactive.InteractiveHighlight
import com.zeaolv.astop.designsystem.glass.interactive.inspectDragGestures
import com.zeaolv.astop.designsystem.icon.AStopIcon
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.CardStyle
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Sizes
import com.zeaolv.astop.designsystem.theme.Spacing
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * 顶栏滚动状态：内容滚到顶栏下面的程度，供 [GlassTopBar] 在绘制阶段读取（`graphicsLayer {}`），滚动时不重组顶栏。 列表调用 [Track]
 * 后，内容没滚动时顶栏背景透明，一滑到顶栏下就淡入；没有 [Track] 时 [tracking] 为 `false`，背景始终显示。
 */
@Stable
class TopBarScrollState {
    var tracking: Boolean by mutableStateOf(false)
        internal set

    private var progress by mutableFloatStateOf(0f)

    /** 0 = 内容在顶栏下沿之下，1 = 已有内容滚到顶栏下面。 */
    val scrolledFraction: Float
        get() = progress

    internal fun update(value: Float) {
        progress = value.coerceIn(0f, 1f)
    }
}

@Composable fun rememberTopBarScrollState(): TopBarScrollState = remember { TopBarScrollState() }

/**
 * 跟踪列表滚动：`firstVisibleItemIndex > 0` 时为 1，否则为 `偏移 / 16dp`。进入组合时标记
 * [TopBarScrollState.tracking]，离开时复位。
 */
@Composable
fun TopBarScrollState.Track(listState: LazyListState) {
    val state = this
    val rampPx = with(LocalDensity.current) { SCROLL_RAMP.toPx() }
    DisposableEffect(state) {
        state.tracking = true
        onDispose {
            state.tracking = false
            state.update(0f)
        }
    }
    LaunchedEffect(state, listState, rampPx) {
        snapshotFlow {
            if (listState.firstVisibleItemIndex > 0) 1f
            else listState.firstVisibleItemScrollOffset / rampPx
        }
            .collect { state.update(it) }
    }
}

/** 顶栏背景从透明到完全显示所需的滚动距离。 */
private val SCROLL_RAMP = 16.dp

/** 顶栏标题样式。 */
enum class TopBarTitleStyle {
    /** 居中的小标题（子页面）。 */
    Centered,

    /** 左对齐的大标题（主标签页），位置与第一张卡片左缘对齐。 */
    Large,
}

private val TopBarBlur = 14.dp

/** 大标题左缘相对顶栏内边距的缩进：与页面卡片左缘（页面边距 + 标题内缩）对齐。 */
private val LargeTitleInset: Dp = Spacing.PageHorizontal + Spacing.Xs - Spacing.Sm

/** 顶栏背景着色的不透明度（`background` 色）。 */
private const val TOP_BAR_TINT_ALPHA = 0.84f

/**
 * 玻璃顶栏：延伸到状态栏之下的全宽玻璃，从 [LocalChromeBackdrop]（无则 [LocalLayerBackdrop]）取样， vibrancy + 模糊 +
 * `background` 着色，矩形不用透镜，下边缘用竖向渐变遮罩渐隐。 无取样源或 Material 风格时退化为接近不透明的背景色。
 *
 * 标题固定显示，不随列表滚动；有 [scrollState] 且在跟踪时，背景随内容滚到顶栏下淡入（绘制阶段读取，不重组），否则始终可见。
 *
 * @param title 为空时不显示标题。
 * @param navigationIcon 左侧导航按钮，如 [BackButton]。
 * @param actions 右侧操作按钮（建议 `GlassIconButton`）。
 * @param scrollState 列表滚动状态；不跟踪的页面传 `null`。
 * @param titleStyle 标题样式：子页面居中小标题，主标签页左对齐大标题。
 * @param contentInsets 标题与按钮的左右内缩（对齐内容列），玻璃背景仍铺满整宽。
 */
@Composable
fun GlassTopBar(
    title: String,
    modifier: Modifier = Modifier,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    scrollState: TopBarScrollState? = null,
    titleStyle: TopBarTitleStyle = TopBarTitleStyle.Centered,
    contentInsets: PaddingValues = PaddingValues(0.dp),
) {
    val colors = AStopTheme.colors
    val backdrop: Backdrop? = LocalChromeBackdrop.current ?: LocalLayerBackdrop.current
    val style = AStopTheme.cardStyle
    val sampled = backdrop != null && style != CardStyle.Material
    val background = colors.background
    // 壁纸上即使列表在顶部，标题和状态栏也需要衬底。
    val media = LocalBackgroundKind.current == BackgroundKind.Media
    val fadeState = if (media) null else scrollState
    val tintAlpha = if (media) 0.9f else TOP_BAR_TINT_ALPHA
    val density = LocalDensity.current
    val blurPx = with(density) { TopBarBlur.toPx() }

    // 先模糊再提饱和：已有 renderEffect 时 blur 会外扩取样区，顶栏贴屏幕边，外扩的透明像素
    // 会让左 / 右 / 上边缘发白，露出内缩的"毛玻璃矩形"；先 blur（Clamp 边缘、不外扩）可避免。
    val effects: com.kyant.backdrop.BackdropEffectScope.() -> Unit =
        remember(blurPx) {
            {
                blur(blurPx)
                vibrancy()
            }
        }
    val shapeProvider = remember { { RectangleShape } }
    val onDrawSurface: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit =
        remember(background, tintAlpha) { { drawRect(background.copy(alpha = tintAlpha)) } }
    val fade = remember {
        Brush.verticalGradient(0f to Color.Black, 0.94f to Color.Black, 1f to Color.Transparent)
    }

    Box(modifier = modifier.fillMaxWidth()) {
        val backgroundModifier =
            Modifier.matchParentSize()
                .graphicsLayer {
                    val a =
                        if (fadeState != null && fadeState.tracking) {
                            fadeState.scrolledFraction
                        } else {
                            1f
                        }
                    alpha = a
                    compositingStrategy =
                        if (a > 0.001f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                }
                .drawWithContent {
                    if (
                        fadeState != null &&
                            fadeState.tracking &&
                            fadeState.scrolledFraction <= 0.001f
                    ) {
                        return@drawWithContent
                    }
                    drawContent()
                    drawRect(fade, blendMode = BlendMode.DstIn)
                }
        if (sampled && backdrop != null) {
            Box(
                backgroundModifier.drawBackdrop(
                    backdrop = backdrop,
                    shape = shapeProvider,
                    effects = effects,
                    highlight = null,
                    shadow = null,
                    onDrawSurface = onDrawSurface,
                )
            )
        } else {
            Box(backgroundModifier.background(background.copy(alpha = 0.92f)))
        }

        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .statusBarsPadding()
                    .height(Sizes.TopBarHeight)
                    .padding(contentInsets)
                    .padding(horizontal = Spacing.Sm)
        ) {
            if (title.isNotEmpty()) {
                when (titleStyle) {
                    TopBarTitleStyle.Centered ->
                        Text(
                            text = title,
                            style = AStopTheme.typography.barTitle,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier =
                                Modifier.align(Alignment.Center)
                                    .padding(horizontal = 56.dp)
                                    .semantics { heading() },
                        )
                    TopBarTitleStyle.Large ->
                        Text(
                            text = title,
                            style = AStopTheme.typography.largeTitle,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier =
                                Modifier.align(Alignment.CenterStart)
                                    .padding(
                                        start = LargeTitleInset,
                                        end = if (navigationIcon != null) 56.dp else 104.dp,
                                    )
                                    .semantics { heading() },
                        )
                }
            }
            if (navigationIcon != null) {
                Box(Modifier.align(Alignment.CenterStart)) { navigationIcon() }
            }
            Row(
                modifier = Modifier.align(Alignment.CenterEnd),
                horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
        }
    }
}

/**
 * 底栏的一项。
 *
 * @param icon 未选中用 Outline，选中用 Filled。
 * @param label 标签文字，始终显示，不只靠图标。
 */
@Immutable data class BottomBarItem(val icon: AStopIcon, val label: String)

private const val BOTTOM_BAR_WIDTH_FRACTION = 0.85f

object GlassBottomBarDefaults {
    val Height: Dp = 52.dp

    /** 底栏与屏幕底部（导航栏之上）的间距，由宿主放置底栏时使用。 */
    val BottomGap: Dp = 28.dp

    /** 页面内容为底栏预留的底部留白（不含系统导航栏）。 */
    val ContentInset: Dp = Height + BottomGap + 12.dp
}

/**
 * 玻璃底栏，改编自 Kyant0/AndroidLiquidGlass catalog（Apache-2.0）。
 *
 * 结构（自下而上）：
 * 1. 胶囊底板：从 [LocalChromeBackdrop]（无则 [LocalLayerBackdrop]）取样，并 `layerBackdrop` 导出给水滴指示器；
 *    按压时整栏弹性放大，拖动时整栏随手偏移 4 dp；
 * 2. 水滴指示器：取样 `combined(底板层, 图标层)`，按压时出现透镜 / 高光 / 阴影，随速度形变；
 * 3. 图标文字层：导出为 `tabsBackdrop`，供水滴折射；
 * 4. 全域手势层：点按切换、拖动吸附、触感反馈。
 *
 * 无取样源时退化为实心胶囊；非液态玻璃风格不带透镜。手势层会吃掉触摸，所以每个 Tab 自带 `Role.Tab`、`selected`、点击语义与描述。
 *
 * 宽度为父容器的 85%（不超过 [Sizes.BottomBarMaxWidth]），高度
 * [GlassBottomBarDefaults.Height]；系统栏与底边距由宿主处理（底部居中，距底 [GlassBottomBarDefaults.BottomGap] + 导航栏）。
 *
 * @param selectedIndex 当前选中项。
 * @param onSelect 用户切换 Tab（点按或拖动吸附）。
 * @param position 连续位置（如 Pager 的 `currentPage + currentPageOffsetFraction`），在 `snapshotFlow`
 *   内读取；`null` 时跟随 [selectedIndex]。
 */
@Composable
fun GlassBottomBar(
    items: List<BottomBarItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    position: (() -> Float)? = null,
) {
    val colors = AStopTheme.colors
    val dark = colors.isDark
    val coroutineScope = rememberCoroutineScope()
    val reduced = AStopTheme.motion.reduced
    val count = items.size.coerceAtLeast(1)

    val source: Backdrop? = LocalChromeBackdrop.current ?: LocalLayerBackdrop.current
    val style = AStopTheme.cardStyle
    val plan =
        remember(style, source != null) {
            GlassCapabilities.plan(style, Build.VERSION.SDK_INT, source != null)
        }
    val sampled = source != null && plan.style != CardStyle.Material
    val lensOn = sampled && plan.lens
    val spec = AStopTheme.materials.of(plan.style)
    val mediaBackground = LocalBackgroundKind.current == BackgroundKind.Media
    val baseTint = if (mediaBackground) spec.mediaTintAlpha else spec.tintAlpha
    val surfaceColor = colors.surface.copy(alpha = baseTint)
    val solidColor = if (dark) colors.surfaceContainerHigh else colors.surface
    val primaryColor = colors.primary
    val selectedContentColor = colors.onPrimaryContainer
    val unselectedContentColor = colors.onSurfaceVariant
    val typography = AStopTheme.typography

    val bottomBarBackdrop = rememberLayerBackdrop()
    val tabsBackdrop = rememberLayerBackdrop()

    val currentSelected by rememberUpdatedState(selectedIndex)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentPosition by rememberUpdatedState(position)

    BoxWithConstraints(
        // 先限父宽再按比例填充，结果为 min(父宽 × 比例, 上限)
        modifier =
            modifier
                .height(GlassBottomBarDefaults.Height)
                .widthIn(max = Sizes.BottomBarMaxWidth / BOTTOM_BAR_WIDTH_FRACTION)
                .fillMaxWidth(BOTTOM_BAR_WIDTH_FRACTION),
        contentAlignment = Alignment.CenterStart,
    ) {
        val density = LocalDensity.current
        val maxWidthPx = constraints.maxWidth.toFloat()
        val tabWidth = maxWidthPx / count
        var isDragging by remember { mutableStateOf(false) }
        var isTabAnimating by remember { mutableStateOf(false) }

        val offsetAnimation = remember { Animatable(0f) }
        val panelOffset by
            remember(density, maxWidthPx) {
                derivedStateOf {
                    val fraction = (offsetAnimation.value / maxWidthPx).coerceIn(-1f, 1f)
                    with(density) { 4.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction)) }
                }
            }

        val dampedDragAnimation =
            remember(count) {
                DampedDragAnimation(
                    animationScope = coroutineScope,
                    initialValue = currentSelected.toFloat().coerceIn(0f, (count - 1).toFloat()),
                    valueRange = 0f..(count - 1).toFloat().coerceAtLeast(0.0001f),
                    visibilityThreshold = 0.001f,
                    initialScale = 1f,
                    pressedScale = 78f / 56f,
                    onDragStarted = {},
                    onDragStopped = {},
                    onDrag = { _, _ -> },
                )
            }

        // 动画到目标 Tab；"移除动画"时直接到位
        fun settleTo(index: Int) {
            if (reduced) {
                dampedDragAnimation.snapTo(index.toFloat())
                dampedDragAnimation.release()
                isTabAnimating = false
            } else {
                dampedDragAnimation.animateToValue(index.toFloat()) { isTabAnimating = false }
            }
        }

        LaunchedEffect(dampedDragAnimation) {
            snapshotFlow { currentPosition?.invoke() ?: currentSelected.toFloat() }
                .collectLatest { target ->
                    if (
                        !isDragging &&
                            !isTabAnimating &&
                            abs(dampedDragAnimation.targetValue - target) > 0.001f
                    ) {
                        dampedDragAnimation.snapTo(target)
                    }
                }
        }

        val haptic = LocalHapticFeedback.current
        LaunchedEffect(Unit) {
            var first = true
            snapshotFlow { currentSelected }
                .collect {
                    if (first) first = false
                    else haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
        }

        val interactiveHighlight =
            remember(coroutineScope, tabWidth) {
                InteractiveHighlight(
                    animationScope = coroutineScope,
                    position = { size, _ ->
                        Offset(
                            (dampedDragAnimation.value + 0.5f) * tabWidth + panelOffset,
                            size.height / 2f,
                        )
                    },
                )
            }

        val capsule = Radii.full
        val shapeProvider = remember { { capsule } }
        val combinedIndicatorBackdrop = rememberCombinedBackdrop(bottomBarBackdrop, tabsBackdrop)
        val baseEffects: com.kyant.backdrop.BackdropEffectScope.() -> Unit =
            remember(lensOn) {
                {
                    vibrancy()
                    blur(16.dp.toPx())
                    if (lensOn) lens(12.dp.toPx(), 12.dp.toPx())
                }
            }
        val baseLayerBlock: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit =
            remember(dampedDragAnimation) {
                {
                    val progress = dampedDragAnimation.pressProgress
                    val scale = lerp(1f, 1f + 16.dp.toPx() / size.width, progress)
                    scaleX = scale
                    scaleY = scale
                }
            }
        val baseSurfaceDraw: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit =
            remember(surfaceColor) { { drawRect(surfaceColor) } }
        val indicatorEffects: com.kyant.backdrop.BackdropEffectScope.() -> Unit =
            remember(lensOn, dampedDragAnimation) {
                {
                    val progress = dampedDragAnimation.pressProgress
                    if (lensOn && progress > 0) {
                        lens(
                            12.dp.toPx() * progress,
                            12.dp.toPx() * progress,
                            chromaticAberration = true,
                        )
                    }
                }
            }
        val indicatorLayerBlock: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit =
            remember(dampedDragAnimation) {
                {
                    scaleX = dampedDragAnimation.scaleX
                    scaleY = dampedDragAnimation.scaleY
                    val velocity = dampedDragAnimation.velocity / 10f
                    scaleX /= 1f - (velocity * 0.75f).coerceIn(-0.25f, 0.25f)
                    scaleY *= 1f - (velocity * 0.25f).coerceIn(-0.25f, 0.25f)
                }
            }
        val indicatorSurfaceDraw: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit =
            remember(primaryColor, dampedDragAnimation) {
                {
                    val alpha = lerp(0.28f, 0.45f, dampedDragAnimation.pressProgress)
                    drawRect(primaryColor.copy(alpha = alpha))
                }
            }

        // 1. 底板
        val baseModifier =
            Modifier.graphicsLayer { translationX = panelOffset }.layerBackdrop(bottomBarBackdrop)
        if (sampled && source != null) {
            Box(
                modifier =
                    baseModifier
                        .drawBackdrop(
                            backdrop = source,
                            shape = shapeProvider,
                            effects = baseEffects,
                            layerBlock = baseLayerBlock,
                            onDrawSurface = baseSurfaceDraw,
                        )
                        .then(interactiveHighlight.modifier)
                        .fillMaxSize()
            )
        } else {
            Box(
                modifier =
                    baseModifier
                        .graphicsLayer(baseLayerBlock)
                        .background(solidColor, capsule)
                        .border(0.8.dp, colors.outlineVariant.copy(alpha = 0.6f), capsule)
                        .fillMaxSize()
            )
        }

        // 2. 水滴指示器
        Box(
            modifier =
                Modifier.graphicsLayer {
                        translationX = dampedDragAnimation.value * tabWidth + panelOffset
                    }
                    .drawBackdrop(
                        backdrop = combinedIndicatorBackdrop,
                        shape = shapeProvider,
                        highlight = {
                            if (dampedDragAnimation.pressProgress > 0) {
                                Highlight.Default.copy(alpha = dampedDragAnimation.pressProgress)
                            } else {
                                null
                            }
                        },
                        shadow = { Shadow(alpha = dampedDragAnimation.pressProgress) },
                        innerShadow = {
                            InnerShadow(
                                radius = 8.dp * dampedDragAnimation.pressProgress,
                                alpha = dampedDragAnimation.pressProgress,
                            )
                        },
                        effects = indicatorEffects,
                        layerBlock = indicatorLayerBlock,
                        onDrawSurface = indicatorSurfaceDraw,
                    )
                    .border(0.8.dp, primaryColor.copy(alpha = 0.55f), capsule)
                    .fillMaxHeight()
                    .fillMaxWidth(1f / count)
        )

        // 3. 图标文字层
        Row(
            modifier =
                Modifier.graphicsLayer { translationX = panelOffset }
                    .layerBackdrop(tabsBackdrop)
                    .fillMaxSize()
                    .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, item ->
                Column(
                    modifier =
                        Modifier.fillMaxHeight()
                            .weight(1f)
                            .semantics(mergeDescendants = true) {
                                role = Role.Tab
                                selected = index == currentSelected
                                contentDescription = item.label
                                onClick {
                                    currentOnSelect(index)
                                    true
                                }
                            }
                            .graphicsLayer {
                                val distance = abs(dampedDragAnimation.value - index)
                                val activeProgress = (1f - distance).coerceIn(0f, 1f)
                                val scale =
                                    lerp(
                                        1f,
                                        1.08f,
                                        activeProgress * dampedDragAnimation.pressProgress,
                                    )
                                scaleX = scale
                                scaleY = scale
                            },
                    verticalArrangement = Arrangement.spacedBy(1.5.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // 选中态随水滴距离连续交叉淡入（只在绘制阶段读进度），避免越过中点时图标瞬间变成实心深色
                    val selectedAlpha: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit =
                        {
                            alpha = tabSelectedWeight(dampedDragAnimation.value, index)
                        }
                    val unselectedAlpha:
                        androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit =
                        {
                            alpha = 1f - tabSelectedWeight(dampedDragAnimation.value, index)
                        }
                    Box(modifier = Modifier.size(21.dp)) {
                        Icon(
                            imageVector = item.icon.outline,
                            contentDescription = null,
                            tint = unselectedContentColor,
                            modifier = Modifier.matchParentSize().graphicsLayer(unselectedAlpha),
                        )
                        Icon(
                            imageVector = item.icon.filled,
                            contentDescription = null,
                            tint = selectedContentColor,
                            modifier = Modifier.matchParentSize().graphicsLayer(selectedAlpha),
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.clearAndSetSemantics {},
                    ) {
                        Text(
                            text = item.label,
                            color = unselectedContentColor,
                            style = typography.label,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.graphicsLayer(unselectedAlpha),
                        )
                        Text(
                            text = item.label,
                            color = selectedContentColor,
                            style = typography.label,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.graphicsLayer(selectedAlpha),
                        )
                    }
                }
            }
        }

        val touchSlopPx = with(density) { 16.dp.toPx() }

        // 4. 全域手势层
        Box(
            modifier =
                Modifier.fillMaxSize().pointerInput(tabWidth, count) {
                    var hasMoved = false
                    var touchDownX = 0f
                    var totalDragDistance = 0f
                    var currentDragValue = dampedDragAnimation.value
                    fun finishPanel() {
                        coroutineScope.launch {
                            offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f))
                        }
                    }
                    inspectDragGestures(
                        onDragStart = { down ->
                            isDragging = true
                            hasMoved = false
                            touchDownX = down.position.x
                            totalDragDistance = 0f
                            currentDragValue = dampedDragAnimation.value
                            dampedDragAnimation.press()
                        },
                        onDragEnd = {
                            isDragging = false
                            dampedDragAnimation.release()
                            finishPanel()
                            if (!hasMoved) {
                                val clicked = (touchDownX / tabWidth).toInt().coerceIn(0, count - 1)
                                if (currentSelected != clicked) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    isTabAnimating = true
                                    settleTo(clicked)
                                    currentOnSelect(clicked)
                                } else {
                                    // 点击当前项：水滴原地按压弹性微动。
                                    dampedDragAnimation.press()
                                    dampedDragAnimation.release()
                                }
                            } else {
                                val target = currentDragValue.roundToInt().coerceIn(0, count - 1)
                                if (currentSelected != target) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    isTabAnimating = true
                                    currentOnSelect(target)
                                }
                                settleTo(target)
                            }
                        },
                        onDragCancel = {
                            isDragging = false
                            dampedDragAnimation.release()
                            finishPanel()
                            val target =
                                if (!hasMoved) {
                                    (touchDownX / tabWidth).toInt().coerceIn(0, count - 1)
                                } else {
                                    currentDragValue.roundToInt().coerceIn(0, count - 1)
                                }
                            if (!hasMoved && currentSelected != target) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentOnSelect(target)
                            }
                            settleTo(target)
                        },
                    ) { _, dragAmount ->
                        if (dragAmount.x != 0f) {
                            coroutineScope.launch {
                                offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x)
                            }
                            totalDragDistance += abs(dragAmount.x)
                            if (totalDragDistance > touchSlopPx) hasMoved = true
                            if (hasMoved) {
                                val delta = dragAmount.x / tabWidth
                                currentDragValue =
                                    (currentDragValue + delta).coerceIn(0f, (count - 1).toFloat())
                                dampedDragAnimation.updateValue(currentDragValue)
                            }
                        }
                    }
                }
        )
    }
}

/** Tab 的选中权重：水滴中心正对时为 1，偏离一个 Tab 宽时为 0，中间平滑过渡。 */
private fun tabSelectedWeight(position: Float, index: Int): Float {
    val t = (1f - abs(position - index)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** 顶栏 `navigationIcon` 的常用实现：回退箭头玻璃圆形按钮。 */
@Composable
fun BackButton(contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    GlassIconButton(
        icon = AStopIcons.back.outline,
        contentDescription = contentDescription,
        onClick = onClick,
        modifier = modifier,
    )
}
