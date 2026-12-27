package com.zeaolv.astop.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.data.LocalAppContainer
import com.zeaolv.astop.designsystem.components.PrimaryButton
import com.zeaolv.astop.designsystem.components.SecondaryButton
import com.zeaolv.astop.designsystem.components.TextButton
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.LocalAppearance
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.designsystem.theme.ThemeMode
import com.zeaolv.astop.ui.common.AppPage
import com.zeaolv.astop.ui.common.BrandBackdrop
import com.zeaolv.astop.ui.common.LightSystemBarIcons
import com.zeaolv.astop.ui.common.MessageHost
import com.zeaolv.astop.ui.common.appViewModel
import com.zeaolv.astop.ui.common.pageSideInsets
import com.zeaolv.astop.ui.setup.SetupActionDialogs
import com.zeaolv.astop.ui.setup.SetupUiState
import com.zeaolv.astop.ui.setup.SetupViewModel
import com.zeaolv.astop.ui.setup.rememberSetupActionHandler
import kotlinx.coroutines.launch

/** 首次引导入口；最后一页点"开始使用"后由根界面切到主导航。 */
@Composable
fun OnboardingRoute() {
    val vm = appViewModel { SetupViewModel(it.client, it.appearance, it.bus) }
    val state by vm.uiState.collectAsStateWithLifecycle()
    val license by LocalAppContainer.current.client.license.state.collectAsStateWithLifecycle()
    OnboardingScreen(state, vm, licensed = license.authorized)
}

/** 横向 Pager（只由按钮驱动，禁止手势滑动）；当前页前进条件不满足时"下一步"左右摇晃；系统返回键回到上一页。 */
@Composable
internal fun OnboardingScreen(state: SetupUiState, vm: SetupViewModel, licensed: Boolean) {
    val pages = OnboardingPage.entries
    val pagerState = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val reduced = AStopTheme.motion.reduced
    val handler = rememberSetupActionHandler(vm)
    var agreed by rememberSaveable { mutableStateOf(false) }
    var shakeKey by remember { mutableIntStateOf(0) }

    val index = pagerState.currentPage
    val page = pages[index]
    val canAdvance = OnboardingRules.canAdvance(page, agreed, state.setup)

    fun goTo(target: Int) {
        scope.launch {
            if (reduced) pagerState.scrollToPage(target) else pagerState.animateScrollToPage(target)
        }
    }

    BackHandler(enabled = index > 0) { goTo(index - 1) }

    val onNext: () -> Unit = {
        when {
            !canAdvance -> shakeKey++
            page == OnboardingPage.Privacy -> {
                // 默认勾选也要落盘，否则进入主界面后会再问一次
                vm.setRecordUsage(state.recordUsage)
                goTo(index + 1)
            }
            page == OnboardingPage.Finish -> vm.completeOnboarding()
            else -> goTo(index + 1)
        }
    }

    val welcome = page == OnboardingPage.Welcome
    LightSystemBarIcons(welcome)
    // 欢迎页铺深色底图，跳过与底栏随之用深色配色
    val appearance = LocalAppearance.current
    val barAppearance = if (welcome) appearance.copy(themeMode = ThemeMode.Dark) else appearance

    val sides = pageSideInsets()
    AppPage {
        BrandBackdrop(
            Modifier.graphicsLayer {
                val offset = pagerState.currentPage + pagerState.currentPageOffsetFraction
                alpha = (1f - offset).coerceIn(0f, 1f)
            }
        )
        Column(Modifier.fillMaxSize().imePadding()) {
            // 右上角"跳过"；隐私页、环境页和最后一页不提供
            Box(
                Modifier.fillMaxWidth()
                    .statusBarsPadding()
                    .height(48.dp)
                    .padding(sides)
                    .padding(end = Spacing.Sm),
                contentAlignment = Alignment.CenterEnd,
            ) {
                OnboardingRules.skipTarget(page)?.let { target ->
                    AStopTheme(barAppearance) {
                        TextButton(
                            stringResource(R.string.onboarding_skip),
                            { goTo(target.ordinal) },
                        )
                    }
                }
            }
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f),
                userScrollEnabled = false,
                key = { it },
            ) { i ->
                when (pages[i]) {
                    OnboardingPage.Welcome -> WelcomePage()
                    OnboardingPage.Privacy ->
                        PrivacyPage(
                            recordUsage = state.recordUsage,
                            onRecordUsage = vm::setRecordUsage,
                            agreed = agreed,
                            onAgreed = { agreed = it },
                        )
                    OnboardingPage.Status -> StatusLegendPage()
                    OnboardingPage.Appearance -> AppearancePage()
                    OnboardingPage.Environment -> EnvironmentPage(state, handler)
                    OnboardingPage.License -> LicensePage()
                    OnboardingPage.Finish -> FinishPage(state.setup, state.recordUsage, licensed)
                }
            }
            AStopTheme(barAppearance) {
                BottomBar(
                    index = index,
                    total = pages.size,
                    nextLabel = nextLabel(page, state),
                    nextEnabled = canAdvance,
                    shakeKey = shakeKey,
                    onBack = { goTo(index - 1) },
                    onNext = onNext,
                )
            }
        }
        MessageHost(
            message = state.message,
            onDismiss = vm::messageShown,
            modifier =
                Modifier.align(Alignment.BottomCenter).padding(sides).padding(bottom = 128.dp),
        )
    }
    SetupActionDialogs(handler, vm)
}

@Composable
private fun nextLabel(page: OnboardingPage, state: SetupUiState): String =
    when {
        page == OnboardingPage.Finish -> stringResource(R.string.setup_title)
        page == OnboardingPage.Environment &&
            OnboardingRules.envNext(state.setup) == EnvNext.Later ->
            stringResource(R.string.onboarding_env_next_later)
        else -> stringResource(R.string.onboarding_next)
    }

@Composable
private fun BottomBar(
    index: Int,
    total: Int,
    nextLabel: String,
    nextEnabled: Boolean,
    shakeKey: Int,
    onBack: () -> Unit,
    onNext: () -> Unit,
) {
    val reduced = AStopTheme.motion.reduced
    val shake = remember { Animatable(0f) }
    val amplitude = with(LocalDensity.current) { SHAKE_DP.dp.toPx() }
    // 要求未满足时摇晃；减弱动效时不晃（页面上已有原因说明）
    LaunchedEffect(shakeKey) {
        if (shakeKey == 0 || reduced) return@LaunchedEffect
        repeat(3) {
            shake.animateTo(amplitude, tween(SHAKE_STEP_MS))
            shake.animateTo(-amplitude, tween(SHAKE_STEP_MS))
        }
        shake.animateTo(0f, tween(SHAKE_STEP_MS))
    }
    Column(
        Modifier.fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
            .padding(pageSideInsets())
            .padding(horizontal = Spacing.PageHorizontal, vertical = Spacing.Md),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.Md),
    ) {
        PageIndicator(index, total)
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.Md)) {
            if (index > 0) {
                SecondaryButton(
                    stringResource(R.string.onboarding_back),
                    onBack,
                    Modifier.widthIn(min = NAV_BUTTON_MIN_WIDTH),
                )
            }
            // 不用 enabled=false：禁用的按钮收不到点击，就晃不起来；这里只让它看起来变淡
            PrimaryButton(
                nextLabel,
                onNext,
                Modifier.widthIn(min = NAV_BUTTON_MIN_WIDTH)
                    .alpha(if (nextEnabled) 1f else DISABLED_ALPHA)
                    .graphicsLayer { translationX = shake.value },
            )
        }
    }
}

private val NAV_BUTTON_MIN_WIDTH = 128.dp

/** 当前页圆点用弹簧拉长成胶囊。 */
@Composable
private fun PageIndicator(current: Int, total: Int) {
    val colors = AStopTheme.colors
    val reduced = AStopTheme.motion.reduced
    val description = stringResource(R.string.ui_misc_setup_step_cd, current + 1, total)
    Row(
        Modifier.semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(total) { i ->
            val selected = i == current
            val width by
                animateDpAsState(
                    if (selected) 24.dp else 8.dp,
                    if (reduced) snap()
                    else spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow),
                    label = "dotWidth",
                )
            val color by
                animateColorAsState(
                    if (selected) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.3f),
                    if (reduced) snap() else spring(stiffness = Spring.StiffnessMedium),
                    label = "dotColor",
                )
            Box(Modifier.height(8.dp).width(width).clip(CircleShape).background(color))
        }
    }
}

private const val SHAKE_DP = 10f
private const val SHAKE_STEP_MS = 45
private const val DISABLED_ALPHA = 0.5f
