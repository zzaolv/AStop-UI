package com.zeaolv.astop.ui.settings

import android.os.Build
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.zeaolv.astop.BuildConfig
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.components.ListRow
import com.zeaolv.astop.designsystem.glass.GlassSurface
import com.zeaolv.astop.designsystem.glass.LocalChromeBackdrop
import com.zeaolv.astop.designsystem.glass.LocalLayerBackdrop
import com.zeaolv.astop.designsystem.icon.generated.AStopIcons
import com.zeaolv.astop.designsystem.interaction.pressable
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Sizes
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.designsystem.theme.TileColors
import com.zeaolv.astop.designsystem.theme.tnum
import com.zeaolv.astop.sdk.LicenseState
import com.zeaolv.astop.ui.common.GroupCard
import com.zeaolv.astop.ui.common.PageList
import com.zeaolv.astop.ui.common.PageScaffold
import com.zeaolv.astop.ui.common.pageSideInsets
import com.zeaolv.astop.ui.nav.Routes
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive

@Composable
fun licenseSummary(l: LicenseState?): String =
    when {
        l == null -> stringResource(R.string.license_unknown)
        l.authorized && l.trial -> stringResource(R.string.license_trial)
        l.authorized -> stringResource(R.string.license_active)
        else -> stringResource(R.string.license_inactive)
    }

/** 对称平滑过渡曲线：上滑与下滑加速度完全对称，消除往返不均的顿挫感。 */
private fun symmetricSmoothstep(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

private fun smoothRange(edge0: Float, edge1: Float, x: Float): Float {
    if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
    return symmetricSmoothstep((x - edge0) / (edge1 - edge0))
}

/** 标志展开时的字号；收起后缩到一半，停在顶栏左侧。 */
private val WORDMARK_SIZE = 56.sp
private const val WORDMARK_COLLAPSED_SCALE = 0.5f

/** 吸附弹簧（临界阻尼无过冲抖动）。 */
private const val HERO_SNAP_STIFFNESS = 420f
private const val SNAP_DEADZONE_LOW = 0.06f
private const val SNAP_DEADZONE_HIGH = 0.94f

/**
 * 设置首页：首屏居中展示 `AStop` 字标、版本号与玻璃胶囊「检查更新」； 上滑时 `AStop` 缩至顶栏左侧并在右下角浮现 `2027`
 * 下标，「检查更新」胶囊平滑形变为右上角圆形玻璃图标按钮， 下滑过程完全对称流畅；所有动效均在绘制与布局阶段读取进度，滚动零重组。
 */
@Composable
fun SettingsHomeScreen(
    bottomInset: Dp,
    versionName: String = BuildConfig.VERSION_NAME,
    onNavigate: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    val reduced = AStopTheme.motion.reduced
    var heroPx by remember { mutableIntStateOf(0) }
    val rawProgress: () -> Float = {
        val h = heroPx
        when {
            listState.firstVisibleItemIndex > 0 -> 1f
            h <= 0 -> 0f
            else -> (listState.firstVisibleItemScrollOffset / h.toFloat()).coerceIn(0f, 1f)
        }
    }
    val progress: () -> Float = { symmetricSmoothstep(rawProgress()) }

    // 停在中间区间 [0.06, 0.94] 时以临界阻尼吸附至展开或收起，边缘轻拉不触发回弹抖动
    LaunchedEffect(listState, reduced) {
        snapshotFlow { listState.isScrollInProgress }
            .collect { scrolling ->
                if (scrolling) return@collect
                val h = heroPx
                if (h <= 0 || listState.firstVisibleItemIndex != 0) return@collect
                val offset = listState.firstVisibleItemScrollOffset
                val frac = offset / h.toFloat()
                if (frac <= SNAP_DEADZONE_LOW || frac >= SNAP_DEADZONE_HIGH) return@collect
                val delta =
                    if (frac < 0.5f) -offset.toFloat()
                    else if (listState.canScrollForward) (h - offset).toFloat() else return@collect
                try {
                    if (reduced) listState.scrollBy(delta)
                    else {
                        listState.animateScrollBy(
                            delta,
                            spring(dampingRatio = 1f, stiffness = HERO_SNAP_STIFFNESS),
                        )
                    }
                } catch (e: CancellationException) {
                    if (!currentCoroutineContext().isActive) throw e
                }
            }
    }

    PageScaffold(
        title = "",
        hosted = true,
        bottomInset = bottomInset,
        largeTitle = false,
        chromeOverlay = {
            SettingsMorphOverlay(
                progress = progress,
                onCheckUpdate = { onNavigate(Routes.UPDATES) },
            )
        },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val heroHeight =
                (maxHeight -
                        padding.calculateTopPadding() -
                        padding.calculateBottomPadding() -
                        Spacing.Sm)
                    .coerceAtLeast(240.dp)
            val compactHero =
                maxHeight - (padding.calculateTopPadding() - Sizes.TopBarHeight) <
                    HERO_COMPACT_HEIGHT
            SideEffect { heroPx = with(density) { heroHeight.roundToPx() } }
            val cardsModifier = Modifier.graphicsLayer {
                val c = smoothRange(0.18f, 0.74f, progress())
                alpha = c
                translationY = (1f - c) * 16.dp.toPx()
            }
            PageList(padding, state = listState) {
                item(key = "header", contentType = "header") {
                    SettingsHero(heroHeight, compactHero, progress, versionName)
                }
                item(key = "config", contentType = "card") { ConfigCard(cardsModifier, onNavigate) }
                item(key = "diag", contentType = "card") { DiagCard(cardsModifier, onNavigate) }
                item(key = "account", contentType = "card") {
                    AccountCard(cardsModifier, onNavigate)
                }
                item(key = "about", contentType = "card") { AboutCard(cardsModifier, onNavigate) }
                item(key = "filler", contentType = "filler") {
                    CardsFiller(heroHeight) { AllCards(Modifier, onNavigate) }
                }
            }
        }
    }
}

@Composable
private fun ConfigCard(modifier: Modifier, onNavigate: (String) -> Unit) {
    GroupCard(modifier, title = stringResource(R.string.settings_group_config)) {
        NavItem(
            R.string.settings_other_configs,
            R.string.settings_other_configs_sub,
            AStopIcons.palette.outline,
            TileColors.Purple,
        ) {
            onNavigate(Routes.APPEARANCE)
        }
        NavItem(R.string.settings_usage, null, AStopIcons.chart.outline, TileColors.Orange) {
            onNavigate(Routes.USAGE)
        }
    }
}

@Composable
private fun DiagCard(modifier: Modifier, onNavigate: (String) -> Unit) {
    GroupCard(modifier, title = stringResource(R.string.settings_group_diag)) {
        NavItem(R.string.settings_diagnostics, null, AStopIcons.bug.outline, TileColors.Red) {
            onNavigate(Routes.DIAGNOSTICS)
        }
        NavItem(R.string.settings_logs, null, AStopIcons.log.outline, TileColors.Sky) {
            onNavigate(Routes.LOGS)
        }
    }
}

@Composable
private fun AccountCard(modifier: Modifier, onNavigate: (String) -> Unit) {
    GroupCard(modifier, title = stringResource(R.string.settings_group_account)) {
        NavItem(R.string.settings_account_license, null, AStopIcons.user.outline, TileColors.Blue) {
            onNavigate(Routes.ACCOUNT_CENTER)
        }
        NavItem(R.string.settings_updates, null, AStopIcons.update.outline, TileColors.Green) {
            onNavigate(Routes.UPDATES)
        }
    }
}

@Composable
private fun AboutCard(modifier: Modifier, onNavigate: (String) -> Unit) {
    GroupCard(modifier) {
        NavItem(R.string.settings_about, null, AStopIcons.info.outline, TileColors.Gray) {
            onNavigate(Routes.ABOUT)
        }
    }
}

/** 全部卡片叠成一列，只用于 [CardsFiller] 量总高度。 */
@Composable
private fun AllCards(modifier: Modifier, onNavigate: (String) -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.CardGap)) {
        ConfigCard(Modifier, onNavigate)
        DiagCard(Modifier, onNavigate)
        AccountCard(Modifier, onNavigate)
        AboutCard(Modifier, onNavigate)
    }
}

@Composable
private fun CardsFiller(heroHeight: Dp, cards: @Composable () -> Unit) {
    SubcomposeLayout(Modifier.fillMaxWidth()) { constraints ->
        val width = constraints.maxWidth
        val cardsPx =
            subcompose("cards", cards).maxOfOrNull {
                it.measure(Constraints(maxWidth = width)).height
            } ?: 0
        val needed =
            heroHeight.roundToPx() -
                Spacing.Lg.roundToPx() -
                Spacing.CardGap.roundToPx() * 2 -
                cardsPx
        layout(width, needed.coerceAtLeast(0)) {}
    }
}

@Composable
private fun NavItem(
    title: Int,
    subtitle: Int?,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
) {
    ListRow(
        stringResource(title),
        subtitle = subtitle?.let { stringResource(it) },
        leadingIcon = icon,
        iconTint = tint,
        showChevron = true,
        onClick = onClick,
    )
}

/**
 * 顶栏形变覆盖层：同时承载
 * 1. `AStop` 字标（居中缩放滑向顶栏左侧）与右下角浮现的 `2027` 下标；
 * 2. 「检查更新」玻璃胶囊（平滑收拢为右上角 40 dp 圆形玻璃图标按钮，全程热区与视觉完全同步）。
 */
@Composable
private fun BoxScope.SettingsMorphOverlay(
    progress: () -> Float,
    onCheckUpdate: () -> Unit,
) {
    val colors = AStopTheme.colors
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val backdrop = LocalChromeBackdrop.current ?: LocalLayerBackdrop.current
    var wordmarkSize by remember { mutableStateOf(IntSize.Zero) }
    var yearSize by remember { mutableStateOf(IntSize.Zero) }
    var labelWidthPx by remember { mutableIntStateOf(0) }
    val checkUpdateDesc = stringResource(R.string.settings_check_update)
    val direction = LocalLayoutDirection.current
    val sides = pageSideInsets()
    val leftInset = sides.calculateLeftPadding(direction)
    val rightInset = sides.calculateRightPadding(direction)

    BoxWithConstraints(Modifier.matchParentSize()) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()
        val density = LocalDensity.current
        val leftPx = with(density) { leftInset.toPx() }
        val rightPx = with(density) { rightInset.toPx() }
        // 内容列的中线；字标与胶囊展开时居中于此
        val columnCenterX = leftPx + (widthPx - leftPx - rightPx) / 2f
        val barTopPx = with(density) { topInset.toPx() }
        // 矮窗口改用固定间距，避免字标、副标题与胶囊挤在一起
        val compact = maxHeight - topInset < HERO_COMPACT_HEIGHT
        val wordmarkCenterY =
            if (compact) barTopPx + with(density) { HERO_COMPACT_WORDMARK_Y.toPx() }
            else barTopPx + (heightPx - barTopPx) * HERO_WORDMARK_Y
        val updateCenterY =
            if (compact) barTopPx + with(density) { HERO_COMPACT_UPDATE_BTN_Y.toPx() }
            else barTopPx + (heightPx - barTopPx) * HERO_UPDATE_BTN_Y

        // 1. AStop 主字标
        Text(
            text = "AStop",
            style = AStopTheme.typography.display.copy(fontSize = WORDMARK_SIZE),
            color = colors.primary,
            maxLines = 1,
            modifier =
                Modifier.onSizeChanged { wordmarkSize = it }
                    .semantics { heading() }
                    .graphicsLayer {
                        val p = progress()
                        val w = wordmarkSize.width.toFloat()
                        val h = wordmarkSize.height.toFloat()
                        val barTop = topInset.toPx()
                        val barCenter = barTop + Sizes.TopBarHeight.toPx() / 2f
                        val expandedX = columnCenterX - w / 2f
                        val expandedY = wordmarkCenterY - h / 2f
                        val collapsedX = leftPx + (Spacing.PageHorizontal + Spacing.Xs).toPx()
                        val collapsedY = barCenter - h / 2f
                        transformOrigin = TransformOrigin(0f, 0.5f)
                        val sc = lerp(1f, WORDMARK_COLLAPSED_SCALE, p)
                        scaleX = sc
                        scaleY = sc
                        translationX = lerp(expandedX, collapsedX, p)
                        translationY = lerp(expandedY, collapsedY, p)
                    },
        )

        // 2. 上滑时在 AStop 右下角浮现的「2027」次方下标
        Text(
            text = "2027",
            style =
                AStopTheme.typography.label
                    .copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.2.sp,
                    )
                    .tnum(),
            color = colors.primary.copy(alpha = 0.82f),
            maxLines = 1,
            softWrap = false,
            modifier =
                Modifier.onSizeChanged { yearSize = it }
                    .graphicsLayer {
                        val p = progress()
                        val reveal = smoothRange(0.42f, 0.94f, p)
                        alpha = reveal
                        val w = wordmarkSize.width.toFloat()
                        val h = wordmarkSize.height.toFloat()
                        val yH = yearSize.height.toFloat()
                        val barTop = topInset.toPx()
                        val barCenter = barTop + Sizes.TopBarHeight.toPx() / 2f
                        val expandedX = columnCenterX - w / 2f
                        val expandedY = wordmarkCenterY - h / 2f
                        val collapsedX = leftPx + (Spacing.PageHorizontal + Spacing.Xs).toPx()
                        val collapsedY = barCenter - h / 2f
                        val sc = lerp(1f, WORDMARK_COLLAPSED_SCALE, p)
                        val curX = lerp(expandedX, collapsedX, p)
                        val curY = lerp(expandedY, collapsedY, p)
                        // transformOrigin(0f, 0.5f) 下视觉右缘 = curX + w * sc，底缘 = curY + h * (0.5 +
                        // 0.5 * sc)
                        val visualRight = curX + w * sc
                        val visualBottom = curY + h * (0.5f + 0.5f * sc)
                        translationX = visualRight + 2.dp.toPx() + (1f - reveal) * 6.dp.toPx()
                        translationY = visualBottom - yH - 3.dp.toPx() + (1f - reveal) * 4.dp.toPx()
                        val scYear = lerp(0.84f, 1f, reveal)
                        scaleX = scYear
                        scaleY = scYear
                        if (
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                                reveal > 0.01f &&
                                reveal < 0.96f
                        ) {
                            val blurPx = (1f - reveal) * 4.dp.toPx()
                            renderEffect =
                                if (blurPx > 0.5f) BlurEffect(blurPx, blurPx, TileMode.Decal)
                                else null
                        } else {
                            renderEffect = null
                        }
                    },
        )

        // 3. 「检查更新」玻璃胶囊 → 顶栏右上角圆形玻璃图标按钮（layout 阶段计算几何，点击热区与视觉完全同步）
        GlassSurface(
            modifier =
                Modifier.layout { measurable, _ ->
                        val p = progress()
                        val barTop = topInset.toPx()
                        val barCenter = barTop + Sizes.TopBarHeight.toPx() / 2f
                        val collapsedSize = 40.dp.toPx()
                        val expandedH = 44.dp.toPx()
                        val fallbackLabelW = 68.dp.toPx()
                        val measuredLabel =
                            if (labelWidthPx > 0) labelWidthPx.toFloat() else fallbackLabelW
                        val expandedW =
                            (20.dp.toPx() * 2f + 20.dp.toPx() + 8.dp.toPx() + measuredLabel)
                                .coerceAtLeast(136.dp.toPx())

                        // 宽度先收拢成圆，同步流畅移向右上角
                        val shapeP = smoothRange(0.08f, 0.78f, p)
                        val curW =
                            lerp(expandedW, collapsedSize, shapeP).roundToInt().coerceAtLeast(1)
                        val curH =
                            lerp(expandedH, collapsedSize, shapeP).roundToInt().coerceAtLeast(1)

                        val placeable = measurable.measure(Constraints.fixed(curW, curH))
                        val expandedCenterX = columnCenterX
                        val expandedCenterY = updateCenterY
                        val collapsedCenterX =
                            widthPx - rightPx - Spacing.PageHorizontal.toPx() - collapsedSize / 2f
                        val collapsedCenterY = barCenter

                        val cx = lerp(expandedCenterX, collapsedCenterX, p)
                        val cy = lerp(expandedCenterY, collapsedCenterY, p)
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            placeable.placeRelative(
                                x = (cx - curW / 2f).roundToInt(),
                                y = (cy - curH / 2f).roundToInt(),
                            )
                        }
                    }
                    .pressable(
                        onClick = onCheckUpdate,
                        role = Role.Button,
                        pressedScale = 0.94f,
                    )
                    .semantics { contentDescription = checkUpdateDesc },
            shape = Radii.full,
            backdrop = backdrop,
        ) {
            Box(
                modifier = Modifier.fillMaxSize().clipToBounds(),
                contentAlignment = Alignment.CenterStart,
            ) {
                // 更新图标：展开时位于胶囊左侧 20 dp，收起为圆钮时精确居中
                Icon(
                    imageVector = AStopIcons.update.outline,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier =
                        Modifier.size(20.dp).graphicsLayer {
                            val shapeP = smoothRange(0.08f, 0.78f, progress())
                            val iconPx = 20.dp.toPx()
                            val expandedLeft = 20.dp.toPx()
                            val collapsedLeft = (40.dp.toPx() - iconPx) / 2f
                            translationX = lerp(expandedLeft, collapsedLeft, shapeP)
                        },
                )
                // 「检查更新」文字：随胶囊收拢平滑淡出并微模糊
                Text(
                    text = checkUpdateDesc,
                    style = AStopTheme.typography.titleSmall,
                    color = colors.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    modifier =
                        Modifier.onSizeChanged { labelWidthPx = it.width }
                            .graphicsLayer {
                                val p = progress()
                                val textFade = 1f - smoothRange(0.04f, 0.44f, p)
                                alpha = textFade
                                translationX = 48.dp.toPx() - (1f - textFade) * 14.dp.toPx()
                                if (
                                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                                        textFade in 0.02f..0.96f
                                ) {
                                    val r = (1f - textFade) * 6.dp.toPx()
                                    renderEffect =
                                        if (r > 0.5f) BlurEffect(r, r, TileMode.Decal) else null
                                } else {
                                    renderEffect = null
                                }
                            },
                )
            }
        }
    }
}

/** 头部：占满首屏可视区；字标与检查更新胶囊均由顶栏形变层统一绘制，这里只承载版本副标题随滚动平滑淡出。 */
@Composable
private fun SettingsHero(
    height: Dp,
    compact: Boolean,
    progress: () -> Float,
    versionName: String,
) {
    val colors = AStopTheme.colors
    Box(Modifier.fillMaxWidth().height(height)) {
        val position =
            if (compact) {
                Modifier.align(Alignment.TopCenter).padding(top = HERO_COMPACT_SUBTITLE_TOP)
            } else {
                Modifier.align(BiasAlignment(0f, HERO_SUBTITLE_BIAS))
            }
        Text(
            text = stringResource(R.string.settings_header_subtitle, versionName),
            style = AStopTheme.typography.body,
            color = colors.onSurfaceVariant,
            modifier =
                position.graphicsLayer {
                    val p = progress()
                    val fade = 1f - smoothRange(0f, 0.42f, p)
                    alpha = fade
                    translationY = -p * 28.dp.toPx()
                    if (
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && p > 0.01f && fade > 0.01f
                    ) {
                        val r = (p * HERO_BLUR_MAX.toPx()).coerceAtLeast(0.5f)
                        renderEffect = BlurEffect(r, r, TileMode.Decal)
                    } else {
                        renderEffect = null
                    }
                },
        )
    }
}

/** 标志展开时中心所在的高度比例（黄金分割上部 ~0.35）。 */
private const val HERO_WORDMARK_Y = 0.35f

/** 「检查更新」胶囊展开时中心所在的高度比例（位于副标题下方，黄金比例节奏）。 */
private const val HERO_UPDATE_BTN_Y = 0.52f

/** 版本副标题在头部里的竖直位置（-1 顶，1 底）。 */
private const val HERO_SUBTITLE_BIAS = -0.10f

private val HERO_BLUR_MAX = 14.dp

/** 状态栏以下的高度小于该值（横屏等矮窗口）时，首屏改用下面的固定位置。 */
private val HERO_COMPACT_HEIGHT = 600.dp

/** 矮窗口：字标与胶囊中心距状态栏底部、副标题距头部顶部。 */
private val HERO_COMPACT_WORDMARK_Y = 96.dp
private val HERO_COMPACT_UPDATE_BTN_Y = 198.dp
private val HERO_COMPACT_SUBTITLE_TOP = 72.dp
