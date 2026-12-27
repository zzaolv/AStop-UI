package com.zeaolv.astop.ui.nav

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.zeaolv.astop.R
import com.zeaolv.astop.designsystem.glass.GlassSurface
import com.zeaolv.astop.designsystem.interaction.pressable
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.designsystem.theme.Radii
import com.zeaolv.astop.designsystem.theme.Spacing
import com.zeaolv.astop.sdk.SetupState
import com.zeaolv.astop.ui.setup.heroIcon
import kotlinx.coroutines.delay

/** `CONNECTING` 持续这么久才显示横幅，避免冷启动或瞬时重连闪一下。 */
private const val CONNECTING_DEBOUNCE_MS = 1_500L

/** 横幅的语义色档位。 */
private enum class BannerTone {
    INFO,
    WARNING,
    DANGER,
}

/** 该状态是否需要横幅：`READY` / `DEGRADED` / `SECONDARY_USER` 不显示。 */
internal fun needsBanner(state: SetupState): Boolean =
    when (state) {
        SetupState.READY,
        SetupState.DEGRADED,
        SetupState.SECONDARY_USER -> false
        else -> true
    }

@StringRes
internal fun bannerText(state: SetupState): Int =
    when (state) {
        SetupState.CONNECTING -> R.string.status_banner_connecting
        SetupState.DAEMON_STOPPED -> R.string.status_banner_daemon_stopped
        SetupState.NO_ROOT -> R.string.status_banner_no_root
        SetupState.ROOT_DENIED -> R.string.status_banner_root_denied
        SetupState.UNSUPPORTED -> R.string.status_banner_unsupported
        SetupState.MODULE_MISSING -> R.string.status_banner_module_missing
        SetupState.MODULE_OUTDATED -> R.string.status_banner_module_outdated
        SetupState.MODULE_PENDING_REBOOT,
        SetupState.PROBE_PENDING_REBOOT -> R.string.status_banner_pending_reboot
        SetupState.DAEMON_UPDATING -> R.string.status_banner_daemon_updating
        SetupState.LSPOSED_MISSING -> R.string.status_banner_lsposed_missing
        SetupState.SCOPE_MISSING -> R.string.status_banner_scope_missing
        SetupState.CONTROLLER_OTHER -> R.string.status_banner_controller_other
        // 不显示横幅的状态：给一个占位，调用方不会读到
        SetupState.READY,
        SetupState.DEGRADED,
        SetupState.SECONDARY_USER -> R.string.status_banner_connecting
    }

private fun toneOf(state: SetupState): BannerTone =
    when (state) {
        SetupState.NO_ROOT,
        SetupState.ROOT_DENIED,
        SetupState.UNSUPPORTED,
        SetupState.DAEMON_STOPPED -> BannerTone.DANGER
        SetupState.CONNECTING,
        SetupState.MODULE_PENDING_REBOOT,
        SetupState.PROBE_PENDING_REBOOT,
        SetupState.DAEMON_UPDATING -> BannerTone.INFO
        else -> BannerTone.WARNING
    }

/** 正在进行中的状态，横幅里显示小转圈。 */
private fun isBusy(state: SetupState): Boolean =
    state == SetupState.CONNECTING || state == SetupState.DAEMON_UPDATING

@Immutable private data class BannerShown(val state: SetupState, val visible: Boolean)

/**
 * 顶部状态横幅（胶囊）：非就绪状态下悬浮在页面顶栏下方，点按打开修复弹层。
 *
 * `CONNECTING` 持续 [CONNECTING_DEBOUNCE_MS] 之后才出现且不可点；其他状态立即出现。 淡出期间沿用上一次的文案，避免文字闪变。
 */
@Composable
fun SetupStatusBanner(state: SetupState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shown by
        produceState(
            BannerShown(state, needsBanner(state) && state != SetupState.CONNECTING),
            state,
        ) {
            when {
                !needsBanner(state) -> value = value.copy(visible = false)
                state == SetupState.CONNECTING && !value.visible -> {
                    delay(CONNECTING_DEBOUNCE_MS)
                    value = BannerShown(state, true)
                }
                else -> value = BannerShown(state, true)
            }
        }
    val reduced = AStopTheme.motion.reduced
    val motion = AStopTheme.motion
    AnimatedVisibility(
        visible = shown.visible,
        modifier = modifier,
        enter =
            if (reduced) {
                fadeIn()
            } else {
                slideInVertically(motion.slow<IntOffset>()) { -it } + fadeIn(motion.slow())
            },
        exit =
            if (reduced) {
                fadeOut()
            } else {
                slideOutVertically(motion.slow<IntOffset>()) { -it } + fadeOut(motion.slow())
            },
    ) {
        BannerCapsule(shown.state, onClick)
    }
}

@Composable
private fun BannerCapsule(state: SetupState, onClick: () -> Unit) {
    val colors = AStopTheme.colors
    val tone: Color =
        when (toneOf(state)) {
            BannerTone.INFO -> colors.info
            BannerTone.WARNING -> colors.warning
            BannerTone.DANGER -> colors.danger
        }
    val text = stringResource(bannerText(state))
    val tapHint = stringResource(R.string.status_banner_tap_cd)
    val clickable = state != SetupState.CONNECTING
    val description = if (clickable) "$text，$tapHint" else text
    val base = Modifier.semantics {
        contentDescription = description
        liveRegion = LiveRegionMode.Polite
    }
    GlassSurface(
        modifier =
            if (clickable) {
                base.pressable(onClick = onClick, shape = Radii.full)
            } else {
                base
            },
        shape = Radii.full,
        tint = tone.copy(alpha = BANNER_TINT_ALPHA),
    ) {
        Row(
            Modifier.padding(horizontal = Spacing.Md, vertical = Spacing.Sm)
                .widthIn(max = BANNER_MAX_WIDTH),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = heroIcon(state),
                contentDescription = null,
                tint = tone,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.size(Spacing.Sm))
            Text(
                text = text,
                style = AStopTheme.typography.bodySmall,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (isBusy(state)) {
                Spacer(Modifier.size(Spacing.Sm))
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    color = tone,
                    strokeWidth = 2.dp,
                    trackColor = Color.Transparent,
                    strokeCap = StrokeCap.Round,
                )
            }
        }
    }
}

/** 横幅的语义色淡着色强度（低于玻璃的"软着色"阈值，文字仍用 onSurface）。 */
private const val BANNER_TINT_ALPHA = 0.18f

private val BANNER_MAX_WIDTH = 320.dp
