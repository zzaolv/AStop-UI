package com.zeaolv.astop.ui.nav

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.R
import com.zeaolv.astop.data.AppContainer
import com.zeaolv.astop.data.AppEvent
import com.zeaolv.astop.designsystem.glass.GlassPerformanceProbe
import com.zeaolv.astop.designsystem.glass.GlassProbeContent
import com.zeaolv.astop.designsystem.morph.LiquidMorphHost
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.ui.common.BrandArt
import com.zeaolv.astop.ui.common.BrandBackdrop
import com.zeaolv.astop.ui.common.ConfirmDialog
import com.zeaolv.astop.ui.common.LightSystemBarIcons
import com.zeaolv.astop.ui.common.appViewModel
import com.zeaolv.astop.ui.common.findActivity
import com.zeaolv.astop.ui.onboarding.OnboardingRoute
import com.zeaolv.astop.ui.settings.URL_CHANGELOG
import kotlinx.coroutines.delay

/** 根界面：冷启动统一展示品牌首屏；首次启动在首屏遮罩之下完成 [GlassPerformanceProbe] 设备分级； `onboardingDone` 前显示首次引导，之后进入主导航。 */
@Composable
fun AStopRoot(container: AppContainer, onRecreate: () -> Unit) {
    val mainVm = appViewModel { MainViewModel(it.client, it.appearance, it.clock, it.updateChecks) }
    val state by mainVm.uiState.collectAsStateWithLifecycle()
    // 偏好未读出前展示统一品牌首屏，避免老用户冷启动白屏或闪跳引导页
    if (!state.prefs.loaded) {
        AStopBrandSplash()
        return
    }

    // 探测只在从未做过时执行
    if (!state.prefs.probeDone) {
        ProbeHost(onVerdict = { mainVm.completeProbe(it) })
        return
    }

    Box(Modifier.fillMaxSize()) {
        // 液态形变宿主：包住主导航与引导页，使下拉菜单 / 锚点弹窗可从触发控件流出
        LiquidMorphHost {
            if (state.showMain) {
                MainNav(container, onRecreate)
            } else {
                OnboardingRoute()
            }
        }

        BrandSplashOverlay(state.showMain)
    }

    if (state.askUsage) {
        ConfirmDialog(
            title = stringResource(R.string.setup_usage_title),
            text = stringResource(R.string.setup_usage_hint),
            confirmText = stringResource(R.string.usage_ask_yes),
            onConfirm = { mainVm.answerUsage(true) },
            onDismiss = { mainVm.answerUsage(false) },
        )
    }

    LifecycleStartEffect(state.showMain) {
        if (state.showMain) mainVm.checkUpdate()
        onStopOrDispose {}
    }
    state.update?.let { info ->
        val uriHandler = LocalUriHandler.current
        UpdateDialog(
            info,
            onUpdate = {
                mainVm.dismissUpdate()
                container.bus.emit(AppEvent.OpenUpdates)
            },
            onIgnore = mainVm::ignoreUpdate,
            onDismiss = mainVm::dismissUpdate,
            onOpenHistory = { runCatching { uriHandler.openUri(URL_CHANGELOG) } },
        )
    }
}

/** 只在冷启动直达主界面时展示。开始即标记，重建时不重复等待。 */
@Composable
internal fun BrandSplashOverlay(showMain: Boolean) {
    val motion = AStopTheme.motion
    var started by rememberSaveable { mutableStateOf(false) }
    var holding by remember { mutableStateOf(showMain && !started && !motion.reduced) }

    LaunchedEffect(motion.reduced) {
        started = true
        if (holding && !motion.reduced) delay(COLD_SPLASH_HOLD_MS)
        holding = false
    }

    AnimatedVisibility(
        visible = showMain && holding,
        exit =
            fadeOut(animationSpec = motion.slow()) +
                scaleOut(targetScale = 1.04f, animationSpec = motion.slow()),
    ) {
        AStopBrandSplash()
    }
}

/** 统一品牌启动首屏：完整插画，四周留白用模糊底图填满。 */
@Composable
internal fun AStopBrandSplash(modifier: Modifier = Modifier) {
    val motion = AStopTheme.motion
    val enter = remember { Animatable(if (motion.reduced) 1f else 0f) }

    LaunchedEffect(motion.reduced) {
        if (motion.reduced) enter.snapTo(1f) else enter.animateTo(1f, motion.springExpressive())
    }

    LightSystemBarIcons()
    Box(
        modifier =
            modifier.fillMaxSize().background(SplashBackground).pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            }
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = enter.value.coerceIn(0f, 1f) }) {
            BrandBackdrop()
            BrandArt(stringResource(R.string.app_name), Modifier.fillMaxSize())
        }
    }
}

/** 启动探测：遮罩（品牌启动画面）之下放一页 alpha≈0.01 的玻璃卡片负载，约 2 秒后给出建议。 */
@Composable
private fun ProbeHost(onVerdict: (com.zeaolv.astop.designsystem.theme.CardStyle?) -> Unit) {
    val context = LocalContext.current
    val window = remember(context) { context.findActivity()?.window }
    Box(Modifier.fillMaxSize()) {
        GlassProbeContent(Modifier.alpha(PROBE_ALPHA))
        AStopBrandSplash()
    }
    LaunchedEffect(window) {
        if (window == null) {
            onVerdict(null)
        } else {
            val verdict =
                GlassPerformanceProbe()
                    .measure(window, GlassPerformanceProbe.currentRefreshRate(context))
            onVerdict(verdict.recommended)
        }
    }
}

/** 与系统启动画面底色（themes.xml）一致。 */
private val SplashBackground = Color(0xFF20385E)
private const val PROBE_ALPHA = 0.01f
private const val COLD_SPLASH_HOLD_MS = 650L
